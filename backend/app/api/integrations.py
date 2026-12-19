"""Recettes lues par une autre appli (NutriTrace) avec un jeton de lecture.

NutriTrace sait importer des recettes depuis Mealie : il lit
``<adresse>/api/recipes`` avec un jeton Bearer, et garde chaque recette
comme un aliment « 1 portion » avec ses valeurs nutritionnelles. Popote
répond ici à ces quelques requêtes, au même format, sous ``/api/mealie`` :
dans NutriTrace, l'adresse Mealie à saisir est donc ``https://<popote>/api/mealie``.

Deux routeurs :

- ``router`` (``/api/integrations``) : la page « Applis connectées », avec la
  session habituelle, crée, remplace ou révoque le jeton de lecture.
- ``mealie_router`` (``/api/mealie/api``) : ce que NutriTrace appelle, avec
  le jeton de lecture. Lecture seule, et seulement les recettes qui ont des
  valeurs nutritionnelles : sans elles, NutriTrace les compterait à 0 kcal.
"""

import re
import uuid
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from fastapi.responses import RedirectResponse
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from ..core.security import hash_api_token, new_api_token
from ..database import get_db
from ..deps import current_user
from ..models.recipe import ExtractionStatus, Recipe
from ..models.user import User, UserStatus
from ..services import nutrition_auto
from ..services.nutrition_service import _number
from .recipes import _fold_text

router = APIRouter(prefix="/integrations", tags=["integrations"])
mealie_router = APIRouter(prefix="/mealie/api", tags=["integrations"])

# Champs nutritionnels de Popote (par portion) → noms schema.org de Mealie,
# ceux que NutriTrace lit (src/lib/mealieApi.js, mapRecipe).
_MEALIE_NUTRITION = {
    "calories": "calories",
    "proteins": "proteinContent",
    "carbs": "carbohydrateContent",
    "fat": "fatContent",
    "fiber": "fiberContent",
}

# « Dernière utilisation » affichée dans la page : inutile d'écrire en base
# à chaque recherche de NutriTrace (une par frappe).
_USED_AT_PRECISION = timedelta(minutes=5)


# ---------------------------------------------------------------------------
# Page « Applis connectées » (session habituelle)
# ---------------------------------------------------------------------------

class TokenInfo(BaseModel):
    hint: str
    created_at: datetime
    used_at: datetime | None = None


class IntegrationsOut(BaseModel):
    token: TokenInfo | None = None
    # Recettes que NutriTrace voit (avec calories), et celles qui
    # n'apparaîtront qu'une fois leurs valeurs estimées.
    recipes_with_nutrition: int
    recipes_without_nutrition: int
    # Analyse automatique (services/nutrition_auto.py) : active, et combien
    # de recettes du compte attendent leur estimation.
    auto_analysis: bool
    analysis_pending: int


class NewTokenOut(TokenInfo):
    # Montré une seule fois : seule l'empreinte reste en base.
    token: str


def _token_info(user: User) -> TokenInfo | None:
    if not user.api_token_hash or not user.api_token_created_at:
        return None
    return TokenInfo(
        hint=user.api_token_hint or "",
        created_at=user.api_token_created_at,
        used_at=user.api_token_used_at,
    )


def kcal(nutrition) -> float | None:
    """Calories par portion d'une recette, ou None si inconnues ou nulles."""
    if not nutrition_auto.has_nutrition(nutrition):
        return None
    return _number(nutrition.get("calories"))


async def _done_recipes(db: AsyncSession, user_id) -> list[Recipe]:
    return (await db.execute(
        select(Recipe)
        .where(Recipe.owner_id == user_id, Recipe.status == ExtractionStatus.done)
    )).scalars().all()


@router.get("", response_model=IntegrationsOut)
async def integrations(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    recipes = await _done_recipes(db, user.id)
    with_nutrition = sum(1 for r in recipes if kcal(r.nutrition))
    return IntegrationsOut(
        token=_token_info(user),
        recipes_with_nutrition=with_nutrition,
        recipes_without_nutrition=len(recipes) - with_nutrition,
        auto_analysis=nutrition_auto.enabled(),
        analysis_pending=sum(1 for r in recipes if nutrition_auto.is_pending(r.id) and not kcal(r.nutrition)),
    )


@router.post("/token", response_model=NewTokenOut, status_code=201)
async def create_token(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    """Crée le jeton de lecture, ou le remplace : l'ancien cesse de marcher."""
    token, digest = new_api_token()
    user.api_token_hash = digest
    user.api_token_hint = token[-4:]
    user.api_token_created_at = datetime.now(timezone.utc)
    user.api_token_used_at = None
    await db.commit()
    return NewTokenOut(token=token, hint=user.api_token_hint, created_at=user.api_token_created_at)


@router.delete("/token", status_code=204)
async def revoke_token(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    user.api_token_hash = None
    user.api_token_hint = None
    user.api_token_created_at = None
    user.api_token_used_at = None
    await db.commit()


# ---------------------------------------------------------------------------
# API au format Mealie (jeton de lecture)
# ---------------------------------------------------------------------------

async def token_user(request: Request, db: AsyncSession = Depends(get_db)) -> User:
    """Compte du jeton de lecture porté par l'en-tête Authorization, ou 401.

    Le jeton de session ne passe pas ici, ni le jeton de lecture ailleurs :
    une appli connectée lit les recettes, rien d'autre.
    """
    scheme, _, token = request.headers.get("Authorization", "").partition(" ")
    token = token.strip()
    if scheme.lower() != "bearer" or not token:
        raise HTTPException(401, "Jeton de lecture requis")
    user = (await db.execute(
        select(User).where(User.api_token_hash == hash_api_token(token))
    )).scalar_one_or_none()
    if user is None:
        raise HTTPException(401, "Jeton de lecture invalide ou révoqué")
    if user.status != UserStatus.approved.value:
        raise HTTPException(403, "Compte en attente de validation ou refusé")
    now = datetime.now(timezone.utc)
    last = user.api_token_used_at
    if last is not None and last.tzinfo is None:  # SQLite rend des dates naïves
        last = last.replace(tzinfo=timezone.utc)
    if last is None or now - last > _USED_AT_PRECISION:
        user.api_token_used_at = now
        await db.commit()
    return user


# NutriTrace cherche avec queryFilter=name LIKE "%<texte>%" (le texte tel que
# tapé, guillemets compris : d'où le .* gourmand entre les deux %).
_NAME_FILTER = re.compile(r'^\s*name\s+LIKE\s+"%(.*)%"\s*$', re.IGNORECASE | re.DOTALL)


def search_term(query_filter: str | None, search: str | None) -> str | None:
    """Texte cherché, depuis queryFilter (NutriTrace) ou search (API Mealie).

    Lève ValueError pour un autre filtre : répondre toute la bibliothèque à
    un filtre qu'on ne comprend pas ferait croire qu'il a été appliqué.
    """
    if query_filter and query_filter.strip():
        match = _NAME_FILTER.match(query_filter)
        if not match:
            raise ValueError("Seul le filtre name LIKE \"%…%\" est pris en charge")
        return match.group(1).strip() or None
    return search.strip() if search and search.strip() else None


def _matches(recipe: Recipe, term: str | None) -> bool:
    # Même pliage que la recherche de l'appli : « creme brulee » trouve
    # « Crème brûlée », « oeuf » trouve « Œufs cocotte ».
    return term is None or _fold_text(term).casefold() in _fold_text(recipe.title).casefold()


def _category(recipe: Recipe) -> list[dict]:
    return [{"name": recipe.category.capitalize()}] if recipe.category else []


def summary(recipe: Recipe) -> dict:
    """Ligne de la liste, avec les champs que NutriTrace affiche."""
    return {
        "id": str(recipe.id),
        # NutriTrace rouvre la fiche par son slug : l'identifiant suffit,
        # et ne change pas quand on renomme la recette.
        "slug": str(recipe.id),
        "name": recipe.title,
        "description": recipe.description or "",
        "recipeCategory": _category(recipe),
        "recipeServings": recipe.servings or 1,
    }


def detail(recipe: Recipe) -> dict:
    """Fiche complète : valeurs nutritionnelles PAR PORTION, en texte comme Mealie."""
    nutrition = {}
    for ours, theirs in _MEALIE_NUTRITION.items():
        value = _number((recipe.nutrition or {}).get(ours))
        if value is not None:
            nutrition[theirs] = f"{value:g}"
    servings = recipe.servings or 1
    return {
        **summary(recipe),
        "orgURL": recipe.source_url or None,
        "recipeYield": f"{servings} portion{'s' if servings > 1 else ''}",
        "nutrition": nutrition,
    }


@mealie_router.get("/recipes")
async def mealie_recipes(
    page: int = Query(1, ge=1),
    per_page: int = Query(50, ge=1, le=100, alias="perPage"),
    query_filter: str | None = Query(None, alias="queryFilter"),
    search: str | None = Query(None),
    db: AsyncSession = Depends(get_db),
    user: User = Depends(token_user),
):
    try:
        term = search_term(query_filter, search)
    except ValueError as e:
        raise HTTPException(400, str(e))
    # Bibliothèque d'une personne (quelques centaines de recettes) : filtrer
    # en Python garde le même pliage des accents que l'appli, sans SQL propre
    # à Postgres pour lire les calories dans le JSON.
    recipes = sorted(
        (r for r in await _done_recipes(db, user.id) if kcal(r.nutrition) and _matches(r, term)),
        key=lambda r: _fold_text(r.title).casefold(),
    )
    total = len(recipes)
    start = (page - 1) * per_page
    return {
        "page": page,
        "per_page": per_page,
        "total": total,
        "total_pages": max(1, -(-total // per_page)),
        "items": [summary(r) for r in recipes[start:start + per_page]],
    }


async def _readable_recipe(db: AsyncSession, slug: str) -> Recipe | None:
    try:
        recipe_id = uuid.UUID(slug)
    except ValueError:
        return None
    recipe = await db.get(Recipe, recipe_id)
    if recipe is None or recipe.status != ExtractionStatus.done:
        return None
    return recipe


@mealie_router.get("/recipes/{slug}")
async def mealie_recipe(
    slug: str, db: AsyncSession = Depends(get_db), user: User = Depends(token_user),
):
    recipe = await _readable_recipe(db, slug)
    # Une recette d'un autre compte répond comme une recette inexistante.
    if recipe is None or recipe.owner_id != user.id or not kcal(recipe.nutrition):
        raise HTTPException(404, "Recette introuvable")
    return detail(recipe)


@mealie_router.get("/media/recipes/{slug}/images/original.webp")
async def mealie_image(slug: str, db: AsyncSession = Depends(get_db)):
    """Vignette de la recette, chargée directement par le navigateur.

    Une balise <img> n'envoie pas de jeton : la vignette est servie à qui
    connaît l'identifiant de la recette (aléatoire, 122 bits, que seul un
    porteur du jeton voit), comme les fichiers de /media le sont déjà par
    leur nom. Seulement si son compte a un jeton de lecture actif.
    """
    recipe = await _readable_recipe(db, slug)
    owner = await db.get(User, recipe.owner_id) if recipe and recipe.owner_id else None
    if (
        recipe is None or not recipe.thumbnail_url or owner is None
        or not owner.api_token_hash or owner.status != UserStatus.approved.value
    ):
        raise HTTPException(404, "Pas d'image")
    url = recipe.thumbnail_url
    if not (url.startswith("/media/") or url.startswith("https://") or url.startswith("http://")):
        raise HTTPException(404, "Pas d'image")
    return RedirectResponse(url, status_code=302)
