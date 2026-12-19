"""Analyse nutritionnelle automatique (services/nutrition_auto.py).

Faux modèle et base SQLite en mémoire (ou Postgres avec
POPOTE_TEST_DATABASE_URL) : on vérifie quelles recettes sont analysées,
dans quel ordre, et qu'une valeur existante n'est jamais écrasée.
"""

import asyncio
import os
import uuid

import pytest
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.compiler import compiles

from app.config import settings
from app.database import Base
from app.models.recipe import ExtractionStatus, Recipe
from app.models.user import User
from app.services import nutrition_auto

PG_URL = os.environ.get("POPOTE_TEST_DATABASE_URL")


@compiles(JSONB, "sqlite")
def _jsonb_on_sqlite(type_, compiler, **kw):
    return "JSON"


ING = [{"quantity": "200", "unit": "g", "name": "riz"}]


class FakeModel:
    """Remplace analyze_nutrition : note les appels, renvoie des calories."""

    def __init__(self, fail_on=(), during=None):
        self.calls = []
        self.fail_on = set(fail_on)
        self.during = during  # coroutine lancée pendant « l'appel au modèle »

    async def __call__(self, title, ingredients, servings):
        self.calls.append(title)
        if self.during:
            await self.during(title)
        if title in self.fail_on:
            raise RuntimeError("modèle indisponible")
        return {"calories": 400 + len(self.calls), "proteins": 20, "carbs": 50, "fat": 10, "fiber": 3}


class Env:
    def __init__(self):
        from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

        if PG_URL:
            self.engine = create_async_engine(PG_URL)
        else:
            pytest.importorskip("aiosqlite")
            from sqlalchemy.pool import StaticPool

            self.engine = create_async_engine(
                "sqlite+aiosqlite://", poolclass=StaticPool, connect_args={"check_same_thread": False},
            )
        self.sessions = async_sessionmaker(self.engine, expire_on_commit=False)
        self.owner = uuid.uuid4()
        self.ids = {}

    async def setup(self, recipes):
        async with self.engine.begin() as conn:
            await conn.run_sync(Base.metadata.drop_all)
            await conn.run_sync(Base.metadata.create_all)
        async with self.sessions() as db:
            db.add(User(id=self.owner, email="a@ex.fr", display_name="A", password_hash="x", status="approved"))
            await db.flush()
            for title, kw in recipes:
                rid = uuid.uuid4()
                self.ids[title] = rid
                db.add(Recipe(id=rid, owner_id=self.owner, title=title, steps=[], tags=[],
                              **{"status": ExtractionStatus.done, "ingredients": ING, **kw}))
            await db.commit()

    async def get(self, title) -> Recipe:
        async with self.sessions() as db:
            return await db.get(Recipe, self.ids[title])

    async def set(self, title, **values):
        async with self.sessions() as db:
            recipe = await db.get(Recipe, self.ids[title])
            for key, value in values.items():
                setattr(recipe, key, value)
            await db.commit()


def run(recipes, scenario, model=None, monkeypatch=None, enabled=True):
    async def main():
        env = Env()
        await env.setup(recipes)
        fake = model or FakeModel()
        nutrition_auto.configure(session_factory=env.sessions, analyze=fake)
        try:
            return await scenario(env, fake)
        finally:
            await nutrition_auto.stop()
            nutrition_auto.configure()
            await env.engine.dispose()
    monkeypatch.setattr(settings, "auto_nutrition", enabled)
    return asyncio.run(main())


def test_has_nutrition_needs_positive_calories():
    assert nutrition_auto.has_nutrition({"calories": 350})
    assert nutrition_auto.has_nutrition({"calories": "350 kcal"})
    assert not nutrition_auto.has_nutrition({"calories": 0})
    assert not nutrition_auto.has_nutrition({"calories": None, "proteins": 10})
    assert not nutrition_auto.has_nutrition(None)


def test_startup_analyzes_only_finished_recipes_without_values(monkeypatch):
    recipes = [
        ("Riz cantonais", {}),
        ("Déjà estimé", {"nutrition": {"calories": 300, "proteins": 1}}),
        ("Zéro", {"nutrition": {"calories": 0}}),
        ("Sans ingrédients", {"ingredients": []}),
        ("En cours", {"status": ExtractionStatus.failed}),
    ]

    async def scenario(env, model):
        async with env.sessions() as db:
            queued = await nutrition_auto.schedule_missing(db)
        await nutrition_auto.idle()
        return queued, model.calls, {t: (await env.get(t)).nutrition for t, _ in recipes}

    queued, calls, nutrition = run(recipes, scenario, monkeypatch=monkeypatch)
    assert queued == 2
    assert sorted(calls) == ["Riz cantonais", "Zéro"]
    assert nutrition["Riz cantonais"]["calories"] > 0
    assert nutrition["Zéro"]["calories"] > 0
    assert nutrition["Déjà estimé"] == {"calories": 300, "proteins": 1}  # jamais écrasé
    assert nutrition["Sans ingrédients"] is None
    assert nutrition_auto.pending_count() == 0


def test_new_recipes_go_before_the_backlog(monkeypatch):
    recipes = [("Ancienne 1", {}), ("Ancienne 2", {}), ("Nouvelle", {})]

    async def scenario(env, model):
        nutrition_auto.schedule(env.ids["Ancienne 1"], nutrition_auto.PRIORITY_BACKLOG)
        nutrition_auto.schedule(env.ids["Ancienne 2"], nutrition_auto.PRIORITY_BACKLOG)
        nutrition_auto.schedule(env.ids["Nouvelle"])  # ajoutée avant que le worker démarre
        again = nutrition_auto.schedule(env.ids["Nouvelle"])  # déjà en file
        await nutrition_auto.idle()
        return again, model.calls

    again, calls = run(recipes, scenario, monkeypatch=monkeypatch)
    assert again is False
    assert calls == ["Nouvelle", "Ancienne 1", "Ancienne 2"]


def test_waits_while_an_extraction_is_running(monkeypatch):
    monkeypatch.setattr(nutrition_auto, "BUSY_RETRY_SECONDS", 0.05)
    recipes = [("Gratin", {}), ("Extraction", {"status": ExtractionStatus.processing, "ingredients": []})]

    async def scenario(env, model):
        nutrition_auto.schedule(env.ids["Gratin"])
        await asyncio.sleep(0.3)
        during = list(model.calls)
        await env.set("Extraction", status=ExtractionStatus.done)
        await nutrition_auto.idle()
        return during, model.calls

    during, after = run(recipes, scenario, monkeypatch=monkeypatch)
    assert during == []
    assert after == ["Gratin"]


def test_a_failure_is_not_retried_until_restart_and_does_not_stop_the_queue(monkeypatch):
    recipes = [("Illisible", {}), ("Lisible", {})]

    async def scenario(env, model):
        nutrition_auto.schedule(env.ids["Illisible"])
        nutrition_auto.schedule(env.ids["Lisible"])
        await nutrition_auto.idle()
        retried = nutrition_auto.schedule(env.ids["Illisible"])
        return retried, model.calls, (await env.get("Illisible")).nutrition, (await env.get("Lisible")).nutrition

    retried, calls, bad, good = run(recipes, scenario, FakeModel(fail_on={"Illisible"}), monkeypatch)
    assert calls == ["Illisible", "Lisible"]
    assert retried is False
    assert bad is None and good["calories"] > 0


def test_a_recipe_changed_during_the_analysis_is_left_alone(monkeypatch):
    recipes = [("Curry", {}), ("Soupe", {})]
    env_ref = {}

    async def edit_meanwhile(title):
        if title == "Curry":  # ingrédients modifiés pendant l'appel au modèle
            await env_ref["env"].set("Curry", ingredients=ING + [{"name": "lait de coco"}])
        if title == "Soupe":  # analysée à la main entre-temps
            await env_ref["env"].set("Soupe", nutrition={"calories": 123})

    async def scenario(env, model):
        env_ref["env"] = env
        nutrition_auto.schedule(env.ids["Curry"])
        nutrition_auto.schedule(env.ids["Soupe"])
        await nutrition_auto.idle()
        return (await env.get("Curry")).nutrition, (await env.get("Soupe")).nutrition

    curry, soupe = run(recipes, scenario, FakeModel(during=edit_meanwhile), monkeypatch)
    assert curry is None  # sera reprise au prochain enregistrement ou démarrage
    assert soupe == {"calories": 123}


def test_disabled_does_nothing(monkeypatch):
    async def scenario(env, model):
        async with env.sessions() as db:
            queued = await nutrition_auto.schedule_missing(db)
        added = nutrition_auto.schedule(env.ids["Riz"])
        await nutrition_auto.idle()
        return queued, added, model.calls

    assert run([("Riz", {})], scenario, monkeypatch=monkeypatch, enabled=False) == (0, False, [])


def test_saving_a_recipe_without_values_schedules_it(monkeypatch):
    """Les routes de l'appli mettent en file ce qu'il faut, et rien d'autre."""
    pytest.importorskip("fastapi")
    httpx = pytest.importorskip("httpx")
    from fastapi import FastAPI

    from app.api import recipes as recipes_api
    from app.core.security import create_token
    from app.database import get_db

    scheduled = []
    monkeypatch.setattr(recipes_api.nutrition_auto, "schedule", lambda rid, *a: scheduled.append(rid) or True)

    async def nothing(*a, **k):
        return None

    monkeypatch.setattr(recipes_api.achievement_service, "on_recipe_added", nothing)
    monkeypatch.setattr(recipes_api.sharing, "auto_share", nothing)

    async def scenario(env, model):
        async def _db():
            async with env.sessions() as session:
                yield session

        app = FastAPI()
        app.include_router(recipes_api.router, prefix="/api")
        app.dependency_overrides[get_db] = _db
        headers = {"Authorization": f"Bearer {create_token(env.owner)}"}
        async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://p") as c:
            created = (await c.post("/api/recipes", json={"title": "Pâtes", "ingredients": ING},
                                    headers=headers)).json()
            after_create = list(scheduled)
            await c.put(f"/api/recipes/{env.ids['Estimé']}", json={"title": "Estimé (renommé)"}, headers=headers)
            after_rename = list(scheduled)
            await c.put(f"/api/recipes/{env.ids['Estimé']}", json={"nutrition": None}, headers=headers)
            after_clear = list(scheduled)
        return created, after_create, after_rename, after_clear

    created, after_create, after_rename, after_clear = run(
        [("Estimé", {"nutrition": {"calories": 500}})], scenario, monkeypatch=monkeypatch,
    )
    new_id = uuid.UUID(created["id"])
    assert after_create == [new_id]
    assert after_rename == [new_id]  # valeurs présentes : rien à refaire
    assert len(after_clear) == 2  # valeurs effacées : ré-estimées
