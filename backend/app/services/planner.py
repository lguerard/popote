"""Planning : bilan nutritionnel et idées pour les jours libres.

Logique pure (ni base, ni réseau, ni modèle) : des règles simples, donc des
propositions explicables et immédiates.
"""

from datetime import date, timedelta

from . import grocery
from .nutrition_service import _number
from .recipe_parsing import as_list

NUTRIENTS = ("calories", "proteins", "carbs", "fat", "fiber")

# Ce qui convient à chaque repas ; une recette sans catégorie convient partout.
_CATEGORIES = {
    "petit-déjeuner": {"petit-déjeuner"},
    "déjeuner": {"plat", "soupe", "entrée"},
    "dîner": {"plat", "soupe"},
    "snack": {"snack", "dessert"},
}
# Cuisinée il y a moins longtemps, une recette passe derrière les autres.
RECENT_DAYS = 14


def nutrition_of(recipe) -> dict | None:
    """Valeurs d'une portion, ou None si les calories ne sont pas connues."""
    raw = getattr(recipe, "nutrition", None)
    if not isinstance(raw, dict) or not _number(raw.get("calories")):
        return None
    return {key: _number(raw.get(key)) for key in NUTRIENTS}


def summarize(meals: list[tuple[date, dict | None]]) -> dict:
    """Totaux par jour, pour une personne qui prend une portion de chaque repas.

    La moyenne ne compte que les jours dont chaque repas a ses valeurs :
    un jour à moitié connu la tirerait vers le bas.
    """
    days: dict[date, dict] = {}
    for day, values in meals:
        row = days.setdefault(day, {"date": day, "meals": 0, "missing": 0, **dict.fromkeys(NUTRIENTS, 0.0)})
        row["meals"] += 1
        if values is None:
            row["missing"] += 1
            continue
        for key in NUTRIENTS:
            row[key] += values[key] or 0
    rows = [{**row, **{k: round(row[k]) for k in NUTRIENTS}} for _, row in sorted(days.items())]
    known = [row for row in rows if not row["missing"]]
    average = {k: round(sum(r[k] for r in known) / len(known)) for k in NUTRIENTS} if known else None
    return {"days": rows, "average": average, "average_days": len(known)}


def total_time(recipe) -> int | None:
    return ((recipe.prep_time or 0) + (recipe.cook_time or 0)) or None


def _ingredients(recipe) -> dict[str, str]:
    """{clé: nom} des ingrédients principaux (hors sel, poivre, huile, eau)."""
    found = {}
    for ing in as_list(recipe.ingredients):
        name = str(ing.get("name") or "").strip() if isinstance(ing, dict) else ""
        if name and not grocery.is_staple(name):
            found.setdefault(grocery.ingredient_key(name), name)
    found.pop("", None)
    return found


def suggest(
    recipes: list, slots: list[tuple[date, str]], *, planned: list = (), pantry: list[tuple[str, bool]] = (),
    max_weekday_minutes: int | None = None, never_cooked: bool = False, exclude: set = frozenset(),
    recent: set = frozenset(), today: date,
) -> list[dict]:
    """Une recette par repas libre.

    Parameters
    ----------
    slots : list of (jour, repas)
        Les repas à remplir.
    planned : list of Recipe
        Recettes déjà prévues : jamais reproposées, et leurs ingrédients
        donnent la préférence aux recettes qui les partagent.
    pantry : list of (nom, à consommer vite)
    recent : set
        Prévues les jours voisins : proposées seulement faute de mieux.
    max_weekday_minutes : int or None
        Temps total maximum du lundi au vendredi.

    Returns
    -------
    list of dict
        ``{"date", "meal_type", "recipe", "shares", "uses_soon"}`` ; un repas
        sans recette qui convienne est absent.
    """
    details = {r.id: _ingredients(r) for r in recipes}
    used = {r.id for r in planned} | set(exclude)
    shared_pool: dict[str, str] = {}
    for recipe in planned:
        shared_pool.update(_ingredients(recipe))

    def soon(recipe) -> list[str]:
        return [name for name, urgent in pantry if urgent and any(grocery.owns(i, [name]) for i in details[recipe.id].values())]

    def fits(recipe, day: date, meal: str) -> bool:
        if recipe.id in used or recipe.cook_again is False or (recipe.rating or 5) <= 2:
            return False
        if recipe.category and recipe.category not in _CATEGORIES[meal]:
            return False
        if never_cooked and recipe.cooked_count:
            return False
        minutes = total_time(recipe)
        return not (max_weekday_minutes and day.weekday() < 5 and minutes and minutes > max_weekday_minutes)

    def score(recipe, day: date) -> float:
        names = list(details[recipe.id].values())
        points = 3 * len(soon(recipe))
        points += min(3, len(details[recipe.id].keys() & shared_pool.keys()))
        if names:
            points += 2 * sum(grocery.owns(n, [p for p, _ in pantry]) for n in names) / len(names)
        points += {5: 1.5, 4: 1}.get(recipe.rating or 0, 0) + (1 if recipe.cook_again else 0) + (0.5 if recipe.is_favorite else 0)
        points += 0.5 if not recipe.cooked_count else 0
        if recipe.id in recent or (recipe.last_cooked_at and today - recipe.last_cooked_at < timedelta(days=RECENT_DAYS)):
            points -= 5
        if total_time(recipe) is None and max_weekday_minutes and day.weekday() < 5:
            points -= 1  # temps inconnu : peut-être trop long
        return points

    proposals = []
    for day, meal in slots:
        candidates = [r for r in recipes if fits(r, day, meal)]
        if not candidates:
            continue
        # À égalité : la moins récemment cuisinée, puis l'ordre alphabétique.
        best = min(candidates, key=lambda r: (-score(r, day), r.last_cooked_at or date.min, r.title.lower()))
        shares = [name for key, name in details[best.id].items() if key in shared_pool]
        proposals.append({"date": day, "meal_type": meal, "recipe": best, "shares": shares[:3], "uses_soon": soon(best)})
        used.add(best.id)
        shared_pool.update(details[best.id])
    return proposals
