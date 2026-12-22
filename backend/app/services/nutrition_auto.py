"""Analyse nutritionnelle automatique des recettes, en arrière-plan.

Sans valeurs nutritionnelles, une recette n'apparaît pas dans NutriTrace
(api/integrations.py) et sa fiche reste sans repères. Plutôt que d'attendre
un clic sur « Analyser », Popote les estime tout seul :

- au démarrage, pour toutes les recettes terminées qui n'en ont pas ;
- dès qu'une recette est ajoutée (extraction, photo, saisie, restauration)
  ou enregistrée sans valeurs.

Une seule analyse à la fois, dans une file en mémoire, et jamais pendant
qu'une extraction tourne : l'extraction attend la personne, l'analyse
non, et le modèle (un seul GPU) est partagé. Une valeur déjà présente
n'est jamais remplacée : « Recalculer » reste un geste manuel (voir
_apply_update dans api/recipes.py). Désactivable avec AUTO_NUTRITION=false.
"""

import asyncio
import logging
import uuid

from sqlalchemy import or_, select

from ..config import settings
from ..models.recipe import ExtractionStatus, Recipe

logger = logging.getLogger("popote.nutrition")

# Recettes ajoutées à l'instant avant le rattrapage du démarrage.
PRIORITY_NEW = 0
PRIORITY_BACKLOG = 1

# Une extraction en cours : on repasse voir dans ce délai.
BUSY_RETRY_SECONDS = 15
# Une analyse qui traîne ne bloque pas toute la file.
ANALYSIS_TIMEOUT_SECONDS = 180

_queue: asyncio.PriorityQueue | None = None
_queued: set[uuid.UUID] = set()
# Échecs de ce démarrage : pas de nouvel essai avant le prochain, sinon une
# recette que le modèle ne sait pas lire repasserait à chaque enregistrement.
_failed: set[uuid.UUID] = set()
_counter = 0  # départage les priorités égales : premier arrivé, premier servi
_worker: asyncio.Task | None = None
# Remplacements pour les tests (base de test, faux modèle) : voir configure().
_overrides: dict = {"session_factory": None, "analyze": None}


def has_nutrition(nutrition) -> bool:
    """Des calories par portion, positives : ce que NutriTrace exige."""
    from .nutrition_service import _number

    return isinstance(nutrition, dict) and bool(_number(nutrition.get("calories")))


def needs_analysis(recipe: Recipe) -> bool:
    return (
        recipe.status == ExtractionStatus.done
        and not has_nutrition(recipe.nutrition)
        and any((ing or {}).get("name") for ing in (recipe.ingredients or []) if isinstance(ing, dict))
    )


def enabled() -> bool:
    return settings.auto_nutrition


def pending_count() -> int:
    return len(_queued)


def is_pending(recipe_id: uuid.UUID) -> bool:
    return recipe_id in _queued


def schedule(recipe_id: uuid.UUID | None, priority: int = PRIORITY_NEW) -> bool:
    """Met la recette dans la file (sans effet si elle y est déjà).

    Appelé après l'enregistrement d'une recette : le worker relit la recette
    et ne fait rien si elle a déjà des valeurs, ce qui évite à l'appelant de
    savoir s'il en faut. Renvoie True si la recette a été ajoutée.
    """
    global _counter, _queue
    if not enabled() or recipe_id is None or recipe_id in _queued or recipe_id in _failed:
        return False
    try:
        asyncio.get_running_loop()
    except RuntimeError:  # hors boucle (script, test synchrone) : rien à faire
        return False
    if _queue is None:
        _queue = asyncio.PriorityQueue()
    _counter += 1
    _queued.add(recipe_id)
    _queue.put_nowait((priority, _counter, recipe_id))
    _ensure_worker()
    return True


def _ensure_worker() -> None:
    global _worker
    if _worker is None or _worker.done():
        _worker = asyncio.create_task(_run_worker())


def _session_factory():
    if _overrides["session_factory"] is not None:
        return _overrides["session_factory"]
    from ..database import AsyncSessionLocal
    return AsyncSessionLocal


async def extraction_running(db) -> bool:
    """Une extraction ou une réextraction occupe le modèle en ce moment."""
    busy = (await db.execute(
        select(Recipe.id).where(or_(
            Recipe.status.in_((ExtractionStatus.pending, ExtractionStatus.processing)),
            Recipe.reextracting.is_(True),
        )).limit(1)
    )).first()
    return busy is not None


async def analyze_one(recipe_id: uuid.UUID, *, session_factory=None, analyze=None) -> bool:
    """Estime et enregistre les valeurs d'une recette. True si enregistrées.

    `analyze` remplace l'appel au modèle dans les tests. Les succès ne sont
    pas comptés pour le succès « Nutritionniste » : il récompense un geste.
    """
    if analyze is None:
        analyze = _overrides["analyze"]
    if analyze is None:
        from .nutrition_service import analyze_nutrition as analyze
    async with (session_factory or _session_factory())() as db:
        recipe = await db.get(Recipe, recipe_id)
        if recipe is None or not needs_analysis(recipe):
            return False
        title, ingredients, servings = recipe.title, list(recipe.ingredients or []), recipe.servings
    # Session fermée pendant l'appel au modèle (jusqu'à plusieurs dizaines de
    # secondes) : pas de connexion Postgres gardée pour rien.
    nutrition = await asyncio.wait_for(analyze(title, ingredients, servings), ANALYSIS_TIMEOUT_SECONDS)
    async with (session_factory or _session_factory())() as db:
        recipe = await db.get(Recipe, recipe_id)
        # Modifiée entre-temps (analysée à la main, ingrédients changés,
        # supprimée) : l'estimation ne correspond plus, on n'écrase rien.
        if (
            recipe is None or not needs_analysis(recipe)
            or recipe.title != title or list(recipe.ingredients or []) != ingredients
            or recipe.servings != servings
        ):
            return False
        if not has_nutrition(nutrition):
            raise ValueError("Estimation sans calories")
        recipe.nutrition = nutrition
        await db.commit()
        return True


async def _run_worker() -> None:
    factory = _session_factory()
    while _queue is not None and not _queue.empty():
        priority, counter, recipe_id = await _queue.get()
        try:
            async with factory() as db:
                busy = await extraction_running(db)
            if busy:
                # Remise en file à la même place, après une pause.
                _queue.put_nowait((priority, counter, recipe_id))
                await asyncio.sleep(BUSY_RETRY_SECONDS)
                continue
            if await analyze_one(recipe_id, session_factory=factory):
                logger.info("Valeurs nutritionnelles estimées pour %s (%d en attente)",
                            recipe_id, len(_queued) - 1)
            _queued.discard(recipe_id)
        except asyncio.CancelledError:
            raise
        except Exception:
            _queued.discard(recipe_id)
            _failed.add(recipe_id)
            logger.warning("Analyse nutritionnelle automatique impossible pour %s", recipe_id, exc_info=True)


async def schedule_missing(db) -> int:
    """Met en file toutes les recettes terminées sans valeurs (démarrage)."""
    if not enabled():
        return 0
    recipes = (await db.execute(
        select(Recipe).where(Recipe.status == ExtractionStatus.done).order_by(Recipe.created_at.desc())
    )).scalars().all()
    return sum(1 for r in recipes if needs_analysis(r) and schedule(r.id, PRIORITY_BACKLOG))


async def stop() -> None:
    """Arrêt du serveur : le worker s'interrompt (la file est en mémoire,
    le prochain démarrage la reconstruit)."""
    global _worker
    if _worker is not None and not _worker.done():
        _worker.cancel()
        try:
            await _worker
        except (asyncio.CancelledError, Exception):
            pass
    _worker = None


async def idle() -> None:
    """Attend que la file soit vide (tests)."""
    while _worker is not None and not _worker.done():
        await asyncio.sleep(0.01)


def configure(*, session_factory=None, analyze=None) -> None:
    """Pour les tests : file vide, aucun échec mémorisé, base et modèle remplacés."""
    global _queue, _worker, _counter
    _queue, _worker, _counter = None, None, 0
    _queued.clear()
    _failed.clear()
    _overrides.update(session_factory=session_factory, analyze=analyze)
