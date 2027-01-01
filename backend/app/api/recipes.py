import asyncio
import logging
import secrets
from datetime import date
from uuid import UUID
from weakref import WeakKeyDictionary
from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query, UploadFile, File
from sqlalchemy import func, select, or_, update
from sqlalchemy.ext.asyncio import AsyncSession

logger = logging.getLogger(__name__)
from ..database import get_db
from ..deps import current_user
from ..models.cook_log import CookLog
from ..models.user import User
from ..models.recipe import Recipe, ExtractionStatus
from ..schemas.recipe import (
    BulkThumbnailStatusOut, CookedIn, CookLogOut, NutritionOut, PantryMatch, PantryRequest,
    RecipeCreate, RecipeOut, RecipeUpdate, TagCountOut,
)
from .image_model import chosen_image_model
from ..services.pantry import list_pantry
from ..services import (
    achievement_service, grocery, image_service, nutrition_auto, sharing, translation_service,
)
from ..services.extraction_steps import error_text

router = APIRouter(prefix="/recipes", tags=["recipes"])

# jpeg/png/webp uniquement : ce que <input type="file" accept="image/*">
# produit en pratique, et ce que les navigateurs affichent tous nativement.
_ALLOWED_IMAGE_TYPES = {"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}
_MAX_UPLOAD_BYTES = 8 * 1024 * 1024
# Genereux : couvre le tout premier appel, qui doit en plus telecharger le
# modele (~2 Go) avant de generer quoi que ce soit. Tourne en arriere-plan
# (voir generate_thumbnail/_run_thumbnail_generation) donc rien n'attend
# cette duree sur une connexion HTTP — un appel synchrone plus tot a fini
# par depasser les delais de nginx/Cloudflare et casser la reponse.
_THUMBNAIL_GENERATION_TIMEOUT_SECONDS = 600
# Une seule génération img2img à la fois par boucle d'événements pour éviter
# de saturer la VRAM du GPU lorsque plusieurs images sont lancées en lot.
_THUMBNAIL_LOCKS: WeakKeyDictionary = WeakKeyDictionary()


def _thumbnail_lock() -> asyncio.Lock:
    loop = asyncio.get_running_loop()
    lock = _THUMBNAIL_LOCKS.get(loop)
    if lock is None:
        lock = asyncio.Lock()
        _THUMBNAIL_LOCKS[loop] = lock
    return lock

async def _owned_recipe(db: AsyncSession, recipe_id: UUID, user: User) -> Recipe:
    """Recupere une recette appartenant a l'utilisateur courant.

    Leve 404 -- et non 403 -- sur la recette de quelqu'un d'autre : un 403
    confirmerait son existence a qui essaie des identifiants au hasard.

    Parameters
    ----------
    db : AsyncSession
        Session courante.
    recipe_id : UUID
        Identifiant demande.
    user : User
        Utilisateur authentifie.

    Returns
    -------
    Recipe
        La recette, garantie appartenir a `user`.
    """
    recipe = await db.get(Recipe, recipe_id)
    if not recipe or recipe.owner_id != user.id:
        raise HTTPException(404, "Recette introuvable")
    return recipe


def recipe_out(
    recipe: Recipe, user: User, translation: dict | None = None, pending: bool | None = None,
) -> RecipeOut:
    """RecipeOut avec la traduction d'affichage de la langue du compte.

    Sans `translation`, seule une traduction deja en cache et a jour est
    servie : aucun appel au modele (listes, reponses aux modifications).
    Le favori, la note ou l'avis ne changent pas le contenu, la traduction
    reste donc affichee apres eux sans etre refaite.

    Parameters
    ----------
    recipe : Recipe
        Recette en base (jamais modifiee ici).
    user : User
        Compte qui lit : sa langue decide de la traduction.
    translation : dict, optional
        Traduction deja obtenue (GET d'une fiche).
    pending : bool, optional
        Traduction en cours ; par defaut, d'apres les taches en cours.
    """
    out = RecipeOut.model_validate(recipe)
    lang = getattr(user, "language", None)
    if translation is None:
        translation = translation_service.cached_translation(recipe, lang)
    if pending is None:
        pending = translation is None and translation_service.is_pending(recipe.id, lang)
    return out.model_copy(update={
        "translation": translation, "translation_pending": pending,
        "nutrition_pending": (
            nutrition_auto.is_pending(recipe.id) and not nutrition_auto.has_nutrition(recipe.nutrition)
        ),
    })


def _apply_update(recipe: Recipe, data: RecipeUpdate) -> None:
    """Applique une mise a jour partielle a une recette.

    Les valeurs nutritionnelles ne sont PAS effacees ici, meme quand les
    ingredients ou les portions changent : le recalcul est declenche a la
    main depuis la fiche ("Recalculer"), ce qui laisse le choix plutot que
    de faire disparaitre une analyse a chaque sauvegarde.

    Parameters
    ----------
    recipe : Recipe
        Recette en base, modifiee sur place.
    data : RecipeUpdate
        Champs envoyes par le client.
    """
    # exclude_unset (pas exclude_none) : un null explicite efface le champ
    for field, value in data.model_dump(exclude_unset=True).items():
        setattr(recipe, field, value)


# Recherche insensible aux accents sans l'extension `unaccent` (a creer en
# superutilisateur sur certaines installations, et pas IMMUTABLE) :
# translate() est natif. Chaque lettre accentuee a sa lettre de base au
# meme rang ; œ/æ, qui deviennent deux lettres, passent par replace().
_ACCENTED = "àáâãäåçèéêëìíîïñòóôõöùúûüýÿÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝŸ"
_UNACCENTED = "aaaaaaceeeeiiiinooooouuuuyyAAAAAACEEEEIIIINOOOOOUUUUYY"
_LIGATURES = (("œ", "oe"), ("Œ", "OE"), ("æ", "ae"), ("Æ", "AE"))
_FOLD_TABLE = str.maketrans(_ACCENTED, _UNACCENTED)


def _fold_text(text: str) -> str:
    """Le texte cherche, plie comme `_fold_sql` plie les colonnes."""
    for ligature, letters in _LIGATURES:
        text = text.replace(ligature, letters)
    return text.translate(_FOLD_TABLE)


def _fold_sql(expr):
    """Expression SQL sans accents ni ligatures (la casse reste : ILIKE s'en charge)."""
    for ligature, letters in _LIGATURES:
        expr = func.replace(expr, ligature, letters)
    return func.translate(expr, _ACCENTED, _UNACCENTED)


def _search_clause(search: str):
    """Recherche libre : titre, description ou l'un des tags, a la casse et
    aux accents pres (« veget » trouve le tag « végétarien »).

    Les tags sont un tableau JSONB : un EXISTS correle deplie le tableau de
    la recette (jsonb_array_elements_text) et teste chaque tag a part. Un
    ILIKE sur le JSON en texte (tags::text) trouverait aussi des morceaux
    de syntaxe (guillemets, virgules) a cheval sur deux tags.
    """
    pattern = f"%{_fold_text(search)}%"
    # FROM jsonb_array_elements_text(recipes.tags) AS tag(value), correle a recipes
    tag = (
        func.jsonb_array_elements_text(Recipe.tags)
        .table_valued("value")
        .render_derived(name="tag")
    )
    tag_matches = select(1).select_from(tag).where(_fold_sql(tag.c.value).ilike(pattern)).exists()
    return or_(
        _fold_sql(Recipe.title).ilike(pattern),
        _fold_sql(Recipe.description).ilike(pattern),
        tag_matches,
    )


@router.get("", response_model=list[RecipeOut])
async def list_recipes(
    search: str | None = Query(None),
    tag: str | None = Query(None),
    category: str | None = Query(None),
    source_type: str | None = Query(None),
    max_time: int | None = Query(None, description="Temps total max en minutes"),
    favorites_only: bool = Query(False),
    never_cooked: bool = Query(False, description="Seulement les recettes jamais cuisinées"),
    cook_again: bool = Query(False, description="Seulement celles marquées « à refaire »"),
    shared: bool = Query(False, description="Seulement celles reçues d'un autre compte"),
    sort: str = Query("recent", pattern="^(recent|rating|last_cooked|most_cooked|title)$"),
    page: int = Query(1, ge=1),
    limit: int = Query(20, ge=1, le=1000),
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    # Extractions en cours/échouées suivies via /tasks/{id}, pas la collection
    order = {
        "recent": (Recipe.created_at.desc(),),
        "rating": (Recipe.rating.desc().nulls_last(), Recipe.created_at.desc()),
        "last_cooked": (Recipe.last_cooked_at.desc().nulls_last(), Recipe.created_at.desc()),
        "most_cooked": (Recipe.cooked_count.desc(), Recipe.created_at.desc()),
        "title": (func.lower(Recipe.title),),
    }[sort]
    q = (
        select(Recipe)
        .where(Recipe.owner_id == user.id)
        .where(Recipe.status == ExtractionStatus.done)
        .order_by(*order)
    )
    if search:
        q = q.where(_search_clause(search))
    if favorites_only:
        q = q.where(Recipe.is_favorite.is_(True))
    if never_cooked:
        q = q.where(Recipe.cooked_count == 0)
    if cook_again:
        q = q.where(Recipe.cook_again.is_(True))
    if shared:
        q = q.where(Recipe.shared_by_name.is_not(None))
    if tag:
        q = q.where(Recipe.tags.contains([tag]))
    if category:
        q = q.where(Recipe.category == category)
    if source_type:
        q = q.where(Recipe.source_type == source_type)
    if max_time:
        # COALESCE : sinon un prep_time ou cook_time NULL (frequent sur les
        # recettes manuelles simples, ex: pas de vraie "cuisson") propage sa
        # nullite a toute la somme en SQL, et la recette sort du filtre
        # meme quand le temps rempli, a lui seul, est bien sous le seuil.
        total_time = func.coalesce(Recipe.prep_time, 0) + func.coalesce(Recipe.cook_time, 0)
        q = q.where(total_time <= max_time)
    q = q.offset((page - 1) * limit).limit(limit)
    recipes = (await db.execute(q)).scalars().all()
    # Jamais d'appel au modele en attendant : une liste de 50 recettes ferait
    # 50 traductions. Les traductions deja en cache sont servies, et
    # quelques recettes de la page sont traduites en arriere-plan (bornees,
    # voir schedule_background) pour les prochains chargements.
    translation_service.schedule_background(recipes, user.language)
    return [recipe_out(r, user) for r in recipes]


@router.post("/what-to-cook", response_model=list[PantryMatch])
async def what_to_cook(
    req: PantryRequest,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """« Qu'est-ce que je cuisine ? » : ses recettes classées selon le frigo."""
    pantry = await list_pantry(db, user.id)
    ingredients = req.ingredients or [p.name for p in pantry]
    given = {i.lower() for i in ingredients}
    rows = (await db.execute(
        select(Recipe)
        .where(Recipe.owner_id == user.id, Recipe.status == ExtractionStatus.done)
    )).scalars().all()
    by_id = {str(r.id): r for r in rows}
    ranked = grocery.rank_by_pantry(
        [{"id": str(r.id), "ingredients": r.ingredients or []} for r in rows],
        ingredients,
        assume_staples=req.assume_staples,
        soon=[p.name for p in pantry if p.use_soon and p.name.lower() in given],
    )
    if req.max_missing is not None:
        ranked = [r for r in ranked if len(r["missing"]) <= req.max_missing]
    return [
        PantryMatch(
            recipe=recipe_out(by_id[r["recipe"]["id"]], user),
            matched=r["matched"], missing=r["missing"], coverage=r["coverage"], use_soon=r["use_soon"],
        )
        for r in ranked[:60]
    ]


async def _bulk_thumbnail_status(
    db: AsyncSession, owner_id: UUID, queued: int = 0,
) -> BulkThumbnailStatusOut:
    rows = (await db.execute(
        select(
            Recipe.thumbnail_url,
            Recipe.original_thumbnail_url,
            Recipe.thumbnail_style_version,
            Recipe.thumbnail_generating,
        ).where(Recipe.owner_id == owner_id, Recipe.status == ExtractionStatus.done)
    )).all()
    latest = image_service.THUMBNAIL_STYLE_VERSION
    eligible = 0
    up_to_date = 0
    without_photo = 0
    generating = 0
    for thumb, orig, version, is_gen in rows:
        if not (orig or thumb):
            without_photo += 1
        if is_gen:
            generating += 1
        elif version == latest:
            up_to_date += 1
        else:
            eligible += 1
    return BulkThumbnailStatusOut(
        style_version=latest,
        eligible=eligible,
        up_to_date=up_to_date,
        without_photo=without_photo,
        generating=generating,
        queued=queued,
    )


@router.get("/thumbnails/status", response_model=BulkThumbnailStatusOut)
async def get_bulk_thumbnail_status(
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Compte les recettes à réanalyser, déjà à jour, sans photo et en cours."""
    return await _bulk_thumbnail_status(db, user.id)


@router.post("/thumbnails/regenerate-all", response_model=BulkThumbnailStatusOut, status_code=202)
async def regenerate_all_thumbnails(
    background_tasks: BackgroundTasks,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Regénère séquentiellement toutes les vignettes pas encore au dernier style."""
    latest = image_service.THUMBNAIL_STYLE_VERSION
    rows = (await db.execute(
        select(Recipe)
        .where(
            Recipe.owner_id == user.id,
            Recipe.status == ExtractionStatus.done,
            Recipe.thumbnail_generating.is_(False),
            or_(Recipe.thumbnail_style_version.is_(None), Recipe.thumbnail_style_version < latest),
        )
        .order_by(Recipe.created_at.desc())
    )).scalars().all()
    recipe_ids = [r.id for r in rows]
    for recipe in rows:
        recipe.thumbnail_generating = True
        recipe.thumbnail_error = None
    if recipe_ids:
        await db.commit()
        background_tasks.add_task(_run_bulk_thumbnail_generation, recipe_ids)
    return await _bulk_thumbnail_status(db, user.id, queued=len(recipe_ids))


@router.post("", response_model=RecipeOut, status_code=201)
async def create_recipe(
    data: RecipeCreate,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = Recipe(**data.model_dump(), owner_id=user.id)
    db.add(recipe)
    await db.commit()
    await db.refresh(recipe)
    await achievement_service.on_recipe_added(db, recipe.source_type or "manual")
    await sharing.auto_share(db, recipe)
    nutrition_auto.schedule(recipe.id)
    return recipe_out(recipe, user)


@router.get("/tags", response_model=list[TagCountOut])
async def list_tags(
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Liste les tags du compte avec le nombre de recettes par tag."""
    rows = (await db.execute(
        select(Recipe.tags)
        .where(Recipe.owner_id == user.id, Recipe.status == ExtractionStatus.done)
    )).scalars().all()
    counts: dict[str, int] = {}
    forms: dict[str, dict[str, int]] = {}
    for tags in rows:
        seen_in_recipe: set[str] = set()
        for raw in tags or []:
            tag = " ".join(str(raw).split()).strip(" #.,;")
            if not tag:
                continue
            key = tag.lower()
            forms.setdefault(key, {})
            forms[key][tag] = forms[key].get(tag, 0) + 1
            if key not in seen_in_recipe:
                seen_in_recipe.add(key)
                counts[key] = counts.get(key, 0) + 1
    out = []
    for key, count in counts.items():
        canonical = max(forms[key].items(), key=lambda kv: (kv[1], kv[0] == key))[0]
        out.append(TagCountOut(tag=canonical, count=count))
    out.sort(key=lambda item: (-item.count, item.tag.lower()))
    return out


@router.get("/{recipe_id}", response_model=RecipeOut)
async def get_recipe(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    # Traduction d'affichage dans `translation`, a cote de l'original
    # inchange : cette meme reponse alimente le formulaire d'edition.
    translation, pending = await translation_service.translation_for_display(recipe, user.language)
    return recipe_out(recipe, user, translation, pending)


@router.put("/{recipe_id}", response_model=RecipeOut)
async def update_recipe(
    recipe_id: UUID,
    data: RecipeUpdate,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    old_notes = recipe.notes
    _apply_update(recipe, data)
    await db.commit()
    await db.refresh(recipe)
    if recipe.notes and recipe.notes != old_notes:
        await achievement_service.on_notes_saved(db)
    # Valeurs effacées, ou ingrédients ajoutés à une recette qui n'en avait
    # pas : estimées en arrière-plan. Jamais remplacées si elles existent.
    if nutrition_auto.needs_analysis(recipe):
        nutrition_auto.schedule(recipe.id)
    return recipe_out(recipe, user)


@router.patch("/{recipe_id}", response_model=RecipeOut)
async def patch_recipe(
    recipe_id: UUID,
    data: RecipeUpdate,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    old_notes = recipe.notes
    _apply_update(recipe, data)
    await db.commit()
    await db.refresh(recipe)
    if recipe.notes and recipe.notes != old_notes:
        await achievement_service.on_notes_saved(db)
    # Valeurs effacées, ou ingrédients ajoutés à une recette qui n'en avait
    # pas : estimées en arrière-plan. Jamais remplacées si elles existent.
    if nutrition_auto.needs_analysis(recipe):
        nutrition_auto.schedule(recipe.id)
    return recipe_out(recipe, user)


@router.delete("/{recipe_id}", status_code=204)
async def delete_recipe(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    await db.delete(recipe)
    await db.commit()


@router.post("/{recipe_id}/favorite", response_model=RecipeOut)
async def toggle_favorite(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    recipe.is_favorite = not recipe.is_favorite
    await db.commit()
    await db.refresh(recipe)
    if recipe.is_favorite:
        await achievement_service.on_favorite_toggled(db)
    return recipe_out(recipe, user)


@router.post("/{recipe_id}/thumbnail", response_model=RecipeOut)
async def upload_thumbnail(
    recipe_id: UUID,
    file: UploadFile = File(...),
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    ext = _ALLOWED_IMAGE_TYPES.get(file.content_type)
    if not ext:
        raise HTTPException(400, "Image requise (JPEG, PNG ou WEBP)")
    data = await file.read()
    if len(data) > _MAX_UPLOAD_BYTES:
        raise HTTPException(400, "Image trop volumineuse (8 Mo maximum)")

    old_thumb = recipe.thumbnail_url
    old_orig = recipe.original_thumbnail_url
    image_service.delete_local_thumbnail(old_thumb)
    if old_orig and old_orig != old_thumb:
        image_service.delete_local_thumbnail(old_orig)
    recipe.thumbnail_url = image_service.save_thumbnail_bytes(recipe.id, data, ext)
    recipe.original_thumbnail_url = None
    recipe.thumbnail_style_version = None
    recipe.thumbnail_error = None
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


_MISSING_BASE_PHOTO_MSG = (
    "Ajoutez d'abord une photo du plat pour générer une illustration basée dessus."
)


@router.post("/{recipe_id}/thumbnail/generate", response_model=RecipeOut, status_code=202)
async def generate_thumbnail(
    recipe_id: UUID,
    background_tasks: BackgroundTasks,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Lance la génération d'une illustration propre du plat en arrière-plan.

    Si une image existe, le modèle de vision vérifie d'abord qu'elle montre
    le plat fini proprement avant d'utiliser img2img ; sinon (visage, texte,
    absence de photo ou lien expiré), imagegen peint le plat depuis la recette.
    """
    recipe = await _owned_recipe(db, recipe_id, user)
    recipe.thumbnail_generating = True
    recipe.thumbnail_error = None
    await db.commit()
    await db.refresh(recipe)
    background_tasks.add_task(_run_thumbnail_generation, recipe.id)
    return recipe_out(recipe, user)


@router.post("/{recipe_id}/thumbnail/restore", response_model=RecipeOut)
async def restore_thumbnail(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Restaure la photo d'origine et supprime l'illustration générée."""
    recipe = await _owned_recipe(db, recipe_id, user)
    if recipe.thumbnail_generating:
        raise HTTPException(409, "Génération en cours, réessayez dans un instant.")
    if not recipe.original_thumbnail_url:
        raise HTTPException(400, "Aucune image d'origine à restaurer.")
    if recipe.thumbnail_url != recipe.original_thumbnail_url:
        image_service.delete_local_thumbnail(recipe.thumbnail_url)
    recipe.thumbnail_url = recipe.original_thumbnail_url
    recipe.original_thumbnail_url = None
    recipe.thumbnail_style_version = None
    recipe.thumbnail_error = None
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


@router.delete("/{recipe_id}/thumbnail", response_model=RecipeOut)
async def delete_thumbnail(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Supprime l'image de la recette (et son éventuelle photo d'origine)."""
    recipe = await _owned_recipe(db, recipe_id, user)
    if recipe.thumbnail_generating:
        raise HTTPException(409, "Génération en cours, réessayez dans un instant.")
    old_thumb = recipe.thumbnail_url
    old_orig = recipe.original_thumbnail_url
    image_service.delete_local_thumbnail(old_thumb)
    if old_orig and old_orig != old_thumb:
        image_service.delete_local_thumbnail(old_orig)
    recipe.thumbnail_url = None
    recipe.original_thumbnail_url = None
    recipe.thumbnail_style_version = None
    recipe.thumbnail_error = None
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


async def _run_bulk_thumbnail_generation(recipe_ids: list[UUID]) -> None:
    for recipe_id in recipe_ids:
        await _run_thumbnail_generation(recipe_id)


async def _run_thumbnail_generation(recipe_id: UUID):
    from ..database import AsyncSessionLocal

    async with _thumbnail_lock():
        async with AsyncSessionLocal() as db:
            recipe = await db.get(Recipe, recipe_id)
            if not recipe:
                return
            base_url = recipe.original_thumbnail_url or recipe.thumbnail_url
            source_bytes: bytes | None = None
            preserved_original: str | None = recipe.original_thumbnail_url
            saved_new_original: str | None = None
            try:
                if base_url:
                    try:
                        source_bytes, preserved_original, newly_saved = await image_service.load_source_image(
                            recipe.id, base_url,
                        )
                        if newly_saved:
                            saved_new_original = preserved_original
                    except Exception:
                        logger.warning(
                            "Image source illisible pour %s (%s), génération propre depuis la recette",
                            recipe.id, base_url, exc_info=True,
                        )
                        source_bytes = None
                image_bytes = await asyncio.wait_for(
                    image_service.generate_recipe_image(
                        recipe.title, recipe.description, recipe.category,
                        recipe.ingredients, recipe.steps,
                        source_image=source_bytes,
                        source_url=recipe.source_url,
                        source_type=recipe.source_type.value if recipe.source_type else None,
                        model=await chosen_image_model(db),
                    ),
                    timeout=_THUMBNAIL_GENERATION_TIMEOUT_SECONDS,
                )
                new_url = image_service.save_thumbnail_bytes(recipe.id, image_bytes, "png")
                # Ne jamais supprimer la photo d'origine lors du remplacement.
                if recipe.thumbnail_url and recipe.thumbnail_url != preserved_original:
                    image_service.delete_local_thumbnail(recipe.thumbnail_url)
                if preserved_original:
                    recipe.original_thumbnail_url = preserved_original
                recipe.thumbnail_url = new_url
                recipe.thumbnail_style_version = image_service.THUMBNAIL_STYLE_VERSION
                recipe.thumbnail_generating = False
                recipe.thumbnail_error = None
                await db.commit()
            except TimeoutError:
                # wait_for annule la coroutine en plein vol, potentiellement
                # en pleine requete sur `db` : la session doit etre nettoyee
                # avant de pouvoir s'en resservir (meme lecon que pour
                # l'extraction de recette, voir api/extract.py).
                if saved_new_original:
                    image_service.delete_local_thumbnail(saved_new_original)
                await db.rollback()
                recipe.thumbnail_generating = False
                recipe.thumbnail_error = (
                    f"Génération trop longue (plus de {_THUMBNAIL_GENERATION_TIMEOUT_SECONDS // 60} minutes)."
                )
                await db.commit()
            except Exception as e:
                if saved_new_original:
                    image_service.delete_local_thumbnail(saved_new_original)
                await db.rollback()
                recipe.thumbnail_generating = False
                recipe.thumbnail_error = error_text(e)
                await db.commit()


async def sweep_stuck_thumbnails(db: AsyncSession) -> int:
    """Marque en échec les générations laissées 'en cours' par un redémarrage.

    Meme raisonnement que sweep_stuck_extractions dans api/extract.py :
    une tache de fond ne survit pas a un redemarrage du processus, donc
    toute recette encore thumbnail_generating=true au demarrage est
    forcement un reste d'un ancien processus, jamais une tache en cours.
    """
    result = await db.execute(
        update(Recipe)
        .where(Recipe.thumbnail_generating.is_(True))
        .values(
            thumbnail_generating=False,
            thumbnail_error="Génération interrompue par un redémarrage du serveur.",
        )
    )
    await db.commit()
    return result.rowcount


@router.post("/{recipe_id}/nutrition", response_model=NutritionOut)
async def analyze_nutrition(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    from ..services.nutrition_service import analyze_nutrition as _analyze
    nutrition = await _analyze(recipe.title, recipe.ingredients or [], recipe.servings)
    recipe.nutrition = nutrition
    await db.commit()
    await achievement_service.on_nutrition_analyzed(db)
    return nutrition


# ---------------------------------------------------------------------------
# Historique « cuisinée le… »
# ---------------------------------------------------------------------------

async def _refresh_cook_stats(db: AsyncSession, recipe: Recipe) -> None:
    count, last = (await db.execute(
        select(func.count(), func.max(CookLog.cooked_on)).where(CookLog.recipe_id == recipe.id)
    )).one()
    recipe.cooked_count = count
    recipe.last_cooked_at = last


@router.post("/{recipe_id}/cooked", response_model=RecipeOut, status_code=201)
async def mark_cooked(
    recipe_id: UUID,
    data: CookedIn,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    db.add(CookLog(
        owner_id=user.id, recipe_id=recipe.id, cooked_on=data.cooked_on or date.today(),
        rating=data.rating, comment=(data.comment or "").strip() or None,
    ))
    await db.flush()
    await _refresh_cook_stats(db, recipe)
    if data.rating:
        recipe.rating = data.rating
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


@router.get("/{recipe_id}/history", response_model=list[CookLogOut])
async def cook_history(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    return (await db.execute(
        select(CookLog).where(CookLog.recipe_id == recipe.id)
        .order_by(CookLog.cooked_on.desc(), CookLog.created_at.desc())
    )).scalars().all()


@router.delete("/{recipe_id}/history/{log_id}", response_model=RecipeOut)
async def delete_cook_log(
    recipe_id: UUID,
    log_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    log = await db.get(CookLog, log_id)
    if not log or log.recipe_id != recipe.id:
        raise HTTPException(404, "Entrée introuvable")
    await db.delete(log)
    await db.flush()
    await _refresh_cook_stats(db, recipe)
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


# ---------------------------------------------------------------------------
# Partage par lien public
# ---------------------------------------------------------------------------

@router.post("/{recipe_id}/share", response_model=RecipeOut)
async def share_recipe(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    recipe = await _owned_recipe(db, recipe_id, user)
    if not recipe.share_token:
        recipe.share_token = secrets.token_urlsafe(16)
        await db.commit()
        await db.refresh(recipe)
    return recipe_out(recipe, user)


@router.delete("/{recipe_id}/share", response_model=RecipeOut)
async def unshare_recipe(
    recipe_id: UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Révoque le lien : l'ancien jeton cesse aussitôt de fonctionner."""
    recipe = await _owned_recipe(db, recipe_id, user)
    recipe.share_token = None
    await db.commit()
    await db.refresh(recipe)
    return recipe_out(recipe, user)


# ---------------------------------------------------------------------------
# Réextraction depuis la source
# ---------------------------------------------------------------------------

# Ce qu'une réextraction remplace. Jamais les notes, favoris, avis ni
# historique : ils sont à l'utilisateur, pas à la source. Ni
# similar_recipe_id : la recherche de doublons trouverait la recette
# elle-même.
_REEXTRACTED_FIELDS = (
    "title", "description", "language", "servings", "prep_time", "cook_time",
    "ingredients", "steps", "tags", "category",
)


@router.post("/{recipe_id}/reextract", response_model=RecipeOut, status_code=202)
async def reextract_recipe(
    recipe_id: UUID,
    background_tasks: BackgroundTasks,
    replace_image: bool = Query(
        False, description="Remplacer aussi l'image actuelle par celle de la source",
    ),
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    """Relance l'extraction sur l'URL d'origine et met la recette à jour sur place.

    La recette reste visible pendant ce temps (statut inchangé) ; le client
    suit ``reextracting`` / ``progress_message`` via GET /recipes/{id}.
    """
    recipe = await _owned_recipe(db, recipe_id, user)
    if not recipe.source_url:
        raise HTTPException(400, "Cette recette n'a pas de source à réextraire")
    if recipe.reextracting:
        return recipe_out(recipe, user)
    recipe.reextracting = True
    recipe.error_msg = None
    recipe.progress_message = "En attente…"
    await db.commit()
    await db.refresh(recipe)
    background_tasks.add_task(_run_reextraction, recipe.id, replace_image, user.language)
    return recipe_out(recipe, user)


async def _run_reextraction(recipe_id: UUID, replace_image: bool = False, target_lang: str = "fr"):
    from ..database import AsyncSessionLocal
    from ..services.extractor import extract
    from ..services.extraction_steps import EXTRACTION_TIMEOUT_SECONDS, StepTracker, error_text

    async with AsyncSessionLocal() as db:
        recipe = await db.get(Recipe, recipe_id)
        if not recipe:
            return
        steps = StepTracker(f"réextraction {(recipe.source_url or '')[:80]}")

        async def report_progress(message: str) -> None:
            steps.record(message)
            recipe.progress_message = message
            await db.commit()

        try:
            data = await asyncio.wait_for(
                extract(recipe.source_url, on_progress=report_progress, target_lang=target_lang),
                timeout=EXTRACTION_TIMEOUT_SECONDS,
            )
            steps.record("terminé")
            for field in _REEXTRACTED_FIELDS:
                if data.get(field) not in (None, "", []):
                    setattr(recipe, field, data[field])
            await image_service.apply_source_image(recipe, data.get("thumbnail_url"), replace_image)
            recipe.error_msg = None
            recipe.reextracting = False
            recipe.progress_message = None
            # Dans le try : si la base refuse une valeur, la recette ne doit
            # pas rester « en cours de réextraction » jusqu'au redémarrage.
            await db.commit()
            nutrition_auto.schedule(recipe.id)
            return
        except TimeoutError:
            await db.rollback()
            from ..services.llm_service import offload_hint
            recipe.error_msg = steps.timeout_message(
                "Réextraction", "la recette n'a pas été modifiée.", offload_hint(),
            )
        except Exception as e:
            await db.rollback()
            recipe.error_msg = f"Réextraction échouée, la recette n'a pas été modifiée : {error_text(e)}"
        recipe.reextracting = False
        recipe.progress_message = None
        await db.commit()


async def sweep_stuck_reextractions(db: AsyncSession) -> int:
    """Même principe que sweep_stuck_thumbnails, pour les réextractions."""
    result = await db.execute(
        update(Recipe)
        .where(Recipe.reextracting.is_(True))
        .values(
            reextracting=False,
            progress_message=None,
            error_msg="Réextraction interrompue par un redémarrage du serveur.",
        )
    )
    await db.commit()
    return result.rowcount
