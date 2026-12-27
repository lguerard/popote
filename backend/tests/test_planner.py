"""Bilan nutritionnel du planning et idées pour les jours libres."""

from datetime import date
from types import SimpleNamespace

import pytest
from banc import essai

from app.services import planner

LUNDI = date(2026, 3, 2)
SAMEDI = date(2026, 3, 7)


def _recette(title, *noms, **kw):
    return SimpleNamespace(**{
        "id": title, "title": title, "ingredients": [{"name": n} for n in noms], "category": "plat", "prep_time": 10,
        "cook_time": 10, "rating": None, "cook_again": None, "is_favorite": False, "cooked_count": 1,
        "last_cooked_at": None, "nutrition": None, **kw,
    })


def _titres(recettes, slots=((LUNDI, "dîner"),), **kw):
    return [p["recipe"].title for p in planner.suggest(recettes, list(slots), today=LUNDI, **kw)]


def test_summary_counts_one_portion_per_meal_and_says_what_is_missing():
    curry = planner.nutrition_of(_recette("Curry", nutrition={"calories": "420 kcal", "proteins": 16.4, "carbs": 48}))
    soupe = planner.nutrition_of(_recette("Soupe", nutrition={"calories": 180, "proteins": 5}))
    assert planner.nutrition_of(_recette("Vide", nutrition={"calories": 0})) is None and planner.nutrition_of(None) is None
    bilan = planner.summarize([(SAMEDI, curry), (LUNDI, curry), (LUNDI, soupe), (SAMEDI, None)])
    assert [(d["date"], d["calories"], d["proteins"], d["meals"], d["missing"]) for d in bilan["days"]] == [
        (LUNDI, 600, 21, 2, 0), (SAMEDI, 420, 16, 2, 1)]
    # Le samedi, à moitié connu, ne compte pas dans la moyenne.
    assert bilan["average"]["calories"] == 600 and bilan["average_days"] == 1
    assert planner.summarize([]) == {"days": [], "average": None, "average_days": 0}


def test_time_limit_applies_on_weekdays_only():
    long, court = _recette("A long", prep_time=30, cook_time=60), _recette("B court")
    slots = [(LUNDI, "dîner"), (SAMEDI, "dîner")]
    assert _titres([long, court], slots, max_weekday_minutes=30) == ["B court", "A long"]
    assert _titres([long], slots, max_weekday_minutes=30) == ["A long"]  # lundi reste libre


@pytest.mark.parametrize("ecartee", [
    {"category": "dessert"}, {"cook_again": False}, {"rating": 2},
])
def test_unsuitable_recipes_are_never_proposed(ecartee):
    assert _titres([_recette("A", **ecartee)]) == []


def test_preferences():
    a, b = _recette("A", "riz"), _recette("B", "courgettes", "feta")
    assert _titres([a, b]) == ["A"]
    # Ingrédients communs avec la semaine, frigo, à consommer vite.
    assert _titres([a, b], planned=[_recette("Gratin", "courgette", "crème")]) == ["B"]
    assert _titres([a, b], pantry=[("feta", False)]) == ["B"]
    assert _titres([a, _recette("B", "feta", rating=5)], pantry=[("riz", True)]) == ["A"]
    # Cuisinée la semaine dernière : derrière les autres.
    assert _titres([_recette("A", last_cooked_at=date(2026, 2, 26), rating=5), b]) == ["B"]
    assert _titres([a, _recette("Z", cooked_count=0)], never_cooked=True) == ["Z"]
    assert _titres([a, b], exclude={"A"}) == ["B"]
    # Prévue la semaine voisine : seulement faute de mieux.
    assert _titres([a, b], recent={"A"}) == ["B"] and _titres([a], recent={"A"}) == ["A"]
    # Jamais deux fois la même dans la semaine.
    assert _titres([a], [(LUNDI, "dîner"), (SAMEDI, "dîner")]) == ["A"]


def test_routes():
    async def scenario(b):
        nutri = {"calories": 420, "proteins": 16, "carbs": 48, "fat": 18, "fiber": 12}
        curry = await b.recette("Curry", ["épinards", "riz"], category="plat", nutrition=nutri)
        await b.recette("Tarte aux épinards", ["épinards"], category="plat", prep_time=20, cook_time=20)
        await b.recette("Secret", ["riz"], nom="bob", category="plat")
        await b.alice("POST", "/meal-plans", json={"date": "2026-03-02", "meal_type": "dîner", "recipe_id": curry})

        semaine = {"date_from": "2026-03-02", "date_to": "2026-03-04"}
        bilan = await b.alice("GET", "/meal-plans/nutrition", params=semaine)
        assert bilan["days"] == [{"date": "2026-03-02", "meals": 1, "missing": 0, **nutri}] and bilan["average"] == nutri
        assert (await b.bob("GET", "/meal-plans/nutrition", params=semaine))["days"] == []

        idees = await b.alice("POST", "/meal-plans/suggest", json=semaine)
        assert [(i["date"], i["display_title"], i["shares"], i["total_time"], i["never_cooked"]) for i in idees] == [
            ("2026-03-03", "Tarte aux épinards", ["épinards"], 40, True)]
        assert await b.alice("POST", "/meal-plans/suggest", json={**semaine, "exclude": [idees[0]["recipe_id"]]}) == []
        # Proposer n'enregistre rien.
        assert len(await b.alice("GET", "/meal-plans", params=semaine)) == 1
        await b.alice("GET", "/meal-plans/nutrition", params={"date_from": "2026-01-01", "date_to": "2027-01-01"}, statut=400)

    essai(["meal_plan"], scenario)
