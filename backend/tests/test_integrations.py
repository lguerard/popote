"""Jeton de lecture et API au format Mealie lue par NutriTrace.

Les requêtes reproduisent celles de NutriTrace (src/lib/mealieApi.js) :
GET <adresse>/api/recipes?queryFilter=name LIKE "%texte%"&perPage=10&page=1,
puis GET <adresse>/api/recipes/<slug>, avec « Authorization: Bearer <jeton> ».
Base SQLite en mémoire (ou Postgres avec POPOTE_TEST_DATABASE_URL).
"""

import asyncio
import os
import uuid
from datetime import datetime, timedelta, timezone
from urllib.parse import quote

import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")

import httpx  # noqa: E402
from fastapi import FastAPI  # noqa: E402
from sqlalchemy.dialects.postgresql import JSONB  # noqa: E402
from sqlalchemy.ext.compiler import compiles  # noqa: E402

from app.core.security import create_token, hash_api_token  # noqa: E402
from app.database import Base, get_db  # noqa: E402
from app.models.recipe import ExtractionStatus, Recipe  # noqa: E402
from app.models.user import User  # noqa: E402

PG_URL = os.environ.get("POPOTE_TEST_DATABASE_URL")
BASE = "/api/mealie"  # l'adresse Mealie saisie dans NutriTrace, sans l'hôte


@compiles(JSONB, "sqlite")
def _jsonb_on_sqlite(type_, compiler, **kw):
    return "JSON"


def _nutri(kcal, **more):
    return {"calories": kcal, "proteins": 25.5, "carbs": 40, "fat": 12.3, "fiber": None, **more}


class Env:
    def __init__(self):
        from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

        if PG_URL:
            self.engine = create_async_engine(PG_URL)
        else:
            pytest.importorskip("aiosqlite")
            from sqlalchemy.pool import StaticPool

            self.engine = create_async_engine(
                "sqlite+aiosqlite://", poolclass=StaticPool,
                connect_args={"check_same_thread": False},
            )
        self.sessions = async_sessionmaker(self.engine, expire_on_commit=False)
        self.alice, self.bob, self.carol = uuid.uuid4(), uuid.uuid4(), uuid.uuid4()
        self.ids = {}

    async def setup(self):
        from app.api.integrations import mealie_router, router

        async with self.engine.begin() as conn:
            await conn.run_sync(Base.metadata.drop_all)
            await conn.run_sync(Base.metadata.create_all)
        async with self.sessions() as db:
            for uid, name, status in ((self.alice, "Alice", "approved"), (self.bob, "Bob", "approved"),
                                      (self.carol, "Carol", "pending")):
                db.add(User(id=uid, email=f"{name.lower()}@ex.fr", display_name=name,
                            password_hash="x", status=status))
            await db.flush()
            for key, owner, title, nutrition, extra in (
                ("creme", self.alice, "Crème brûlée", _nutri(320), {"thumbnail_url": "/media/thumbnails/c.webp",
                                                                     "category": "dessert", "servings": 4}),
                ("oeufs", self.alice, "Œufs cocotte", _nutri("210 kcal"), {"source_url": "https://ex.fr/oeufs"}),
                ("curry", self.alice, "Curry de poulet", _nutri(540.04), {"servings": 1}),
                ("vide", self.alice, "Salade sans estimation", None, {}),
                ("zero", self.alice, "Eau citronnée", _nutri(0), {}),
                ("bob", self.bob, "Curry secret de Bob", _nutri(600), {"thumbnail_url": "/media/thumbnails/b.webp"}),
            ):
                rid = uuid.uuid4()
                self.ids[key] = rid
                db.add(Recipe(id=rid, owner_id=owner, title=title, status=ExtractionStatus.done,
                              ingredients=[], steps=[], tags=[], nutrition=nutrition, **extra))
            db.add(Recipe(owner_id=self.alice, title="Crème en cours", status=ExtractionStatus.processing,
                          ingredients=[], steps=[], tags=[], nutrition=_nutri(100)))
            await db.commit()

        async def _db():
            async with self.sessions() as session:
                yield session

        app = FastAPI()
        app.include_router(router, prefix="/api")
        app.include_router(mealie_router, prefix="/api")
        app.dependency_overrides[get_db] = _db
        self.client = httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://popote")

    async def close(self):
        await self.client.aclose()
        await self.engine.dispose()

    def session_headers(self, user_id):
        return {"Authorization": f"Bearer {create_token(user_id)}"}

    async def new_token(self, user_id) -> str:
        r = await self.client.post("/api/integrations/token", headers=self.session_headers(user_id))
        assert r.status_code == 201, r.text
        return r.json()["token"]

    async def user(self, user_id) -> User:
        async with self.sessions() as db:
            return await db.get(User, user_id)


def run(fn):
    async def main():
        env = Env()
        await env.setup()
        try:
            return await fn(env)
        finally:
            await env.close()
    return asyncio.run(main())


def bearer(token):
    return {"Authorization": f"Bearer {token}"}


def nt_search(text, page=1, per_page=10):
    """URL exacte de la recherche de NutriTrace (Mealie.searchWithMeta)."""
    query_filter = quote(f'name LIKE "%{text}%"', safe="")  # encodeURIComponent
    return f"{BASE}/api/recipes?queryFilter={query_filter}&perPage={per_page}&page={page}"


def test_token_is_shown_once_and_only_its_hash_is_stored():
    async def scenario(env):
        r = await env.client.get("/api/integrations", headers=env.session_headers(env.alice))
        before = r.json()
        token = await env.new_token(env.alice)
        after = (await env.client.get("/api/integrations", headers=env.session_headers(env.alice))).json()
        return before, token, after, await env.user(env.alice)

    before, token, after, user = run(scenario)
    assert before["token"] is None
    # Crème, Œufs, Curry visibles ; sans estimation et 0 kcal non (en cours : ignorée).
    assert before["recipes_with_nutrition"] == 3
    assert before["recipes_without_nutrition"] == 2
    assert token.startswith("popote_") and len(token) > 40
    assert after["token"]["hint"] == token[-4:]
    assert "token" not in after["token"]  # jamais réaffiché
    assert user.api_token_hash == hash_api_token(token) != token


def test_replacing_or_revoking_the_token_cuts_the_old_one():
    async def scenario(env):
        first = await env.new_token(env.alice)
        ok_first = (await env.client.get(f"{BASE}/api/recipes", headers=bearer(first))).status_code
        second = await env.new_token(env.alice)
        after_replace = [
            (await env.client.get(f"{BASE}/api/recipes", headers=bearer(t))).status_code for t in (first, second)
        ]
        await env.client.delete("/api/integrations/token", headers=env.session_headers(env.alice))
        after_revoke = (await env.client.get(f"{BASE}/api/recipes", headers=bearer(second))).status_code
        info = (await env.client.get("/api/integrations", headers=env.session_headers(env.alice))).json()
        return ok_first, after_replace, after_revoke, info

    ok_first, after_replace, after_revoke, info = run(scenario)
    assert ok_first == 200
    assert after_replace == [401, 200]
    assert after_revoke == 401
    assert info["token"] is None


def test_tokens_do_not_cross_over():
    """Le jeton de session n'ouvre pas l'API Mealie, ni le jeton de lecture le reste."""
    async def scenario(env):
        token = await env.new_token(env.alice)
        return (
            (await env.client.get(f"{BASE}/api/recipes", headers=env.session_headers(env.alice))).status_code,
            (await env.client.get("/api/integrations", headers=bearer(token))).status_code,
            (await env.client.get(f"{BASE}/api/recipes")).status_code,
            (await env.client.get(f"{BASE}/api/recipes", headers=bearer("popote_invente"))).status_code,
        )

    assert run(scenario) == (401, 401, 401, 401)


def test_pending_account_cannot_read():
    async def scenario(env):
        async with env.sessions() as db:
            carol = await db.get(User, env.carol)
            carol.api_token_hash = hash_api_token("popote_carol")
            await db.commit()
        return (await env.client.get(f"{BASE}/api/recipes", headers=bearer("popote_carol"))).status_code

    assert run(scenario) == 403


def test_list_has_only_own_finished_recipes_with_calories_sorted_by_name():
    async def scenario(env):
        token = await env.new_token(env.alice)
        r = await env.client.get(f"{BASE}/api/recipes?perPage=1&page=1", headers=bearer(token))  # test de NutriTrace
        full = await env.client.get(f"{BASE}/api/recipes", headers=bearer(token))
        return r.json(), full.json()

    probe, full = run(scenario)
    assert probe["total"] == 3 and probe["total_pages"] == 3 and len(probe["items"]) == 1
    assert [i["name"] for i in full["items"]] == ["Crème brûlée", "Curry de poulet", "Œufs cocotte"]
    creme = full["items"][0]
    assert creme["slug"] == creme["id"]
    assert creme["recipeCategory"] == [{"name": "Dessert"}]


def test_search_as_nutritrace_sends_it_ignores_case_and_accents():
    async def scenario(env):
        token = await env.new_token(env.alice)
        out = {}
        for text in ("creme", "OEUF", "curry", "bob", 'a"b'):
            out[text] = (await env.client.get(nt_search(text), headers=bearer(token))).json()
        out["search"] = (await env.client.get(f"{BASE}/api/recipes?search=brûl", headers=bearer(token))).json()
        out["bad"] = (await env.client.get(f"{BASE}/api/recipes?queryFilter=slug%3D%22x%22",
                                           headers=bearer(token))).status_code
        return out

    out = run(scenario)
    names = {k: [i["name"] for i in v["items"]] for k, v in out.items() if isinstance(v, dict)}
    assert names["creme"] == ["Crème brûlée"]
    assert names["OEUF"] == ["Œufs cocotte"]
    assert names["curry"] == ["Curry de poulet"]  # pas celui de Bob
    assert names["bob"] == [] and names['a"b'] == []
    assert names["search"] == ["Crème brûlée"]
    assert out["bad"] == 400


def test_pagination_matches_what_nutritrace_expects():
    async def scenario(env):
        token = await env.new_token(env.alice)
        pages = [(await env.client.get(nt_search("", page=p, per_page=2), headers=bearer(token))).json()
                 for p in (1, 2, 3)]
        return pages

    p1, p2, p3 = run(scenario)
    assert (p1["total"], p1["total_pages"]) == (3, 2)
    assert len(p1["items"]) == 2 and len(p2["items"]) == 1 and p3["items"] == []


def test_detail_gives_per_serving_values_in_mealie_fields():
    async def scenario(env):
        token = await env.new_token(env.alice)
        get = lambda key: env.client.get(f"{BASE}/api/recipes/{env.ids[key]}", headers=bearer(token))  # noqa: E731
        return {
            "creme": (await get("creme")).json(),
            "oeufs": (await get("oeufs")).json(),
            "curry": (await get("curry")).json(),
            "bob": (await get("bob")).status_code,
            "vide": (await get("vide")).status_code,
            "zero": (await get("zero")).status_code,
            "slug": (await env.client.get(f"{BASE}/api/recipes/pas-un-uuid", headers=bearer(token))).status_code,
        }

    out = run(scenario)
    creme = out["creme"]
    assert creme["nutrition"] == {
        "calories": "320", "proteinContent": "25.5", "carbohydrateContent": "40", "fatContent": "12.3",
    }
    assert creme["recipeServings"] == 4 and creme["recipeYield"] == "4 portions"
    assert creme["orgURL"] is None
    assert out["oeufs"]["nutrition"]["calories"] == "210"  # « 210 kcal » relu en nombre
    assert out["oeufs"]["orgURL"] == "https://ex.fr/oeufs"
    assert out["curry"]["nutrition"]["calories"] == "540"
    assert out["curry"]["recipeYield"] == "1 portion"
    assert (out["bob"], out["vide"], out["zero"], out["slug"]) == (404, 404, 404, 404)
    # Ce que NutriTrace en fait (mapRecipe : parseFloat(n.calories) || 0…).
    assert float(creme["nutrition"]["calories"]) == 320.0


def test_image_redirects_only_while_the_owner_has_a_token():
    async def scenario(env):
        url = f"{BASE}/api/media/recipes/{env.ids['creme']}/images/original.webp"
        before = (await env.client.get(url)).status_code
        await env.new_token(env.alice)
        during = await env.client.get(url)
        no_thumb = (await env.client.get(
            f"{BASE}/api/media/recipes/{env.ids['curry']}/images/original.webp")).status_code
        await env.client.delete("/api/integrations/token", headers=env.session_headers(env.alice))
        after = (await env.client.get(url)).status_code
        return before, during, no_thumb, after

    before, during, no_thumb, after = run(scenario)
    assert before == 404
    assert during.status_code == 302 and during.headers["location"] == "/media/thumbnails/c.webp"
    assert no_thumb == 404 and after == 404


def test_last_use_is_recorded_without_writing_on_every_search():
    async def scenario(env):
        token = await env.new_token(env.alice)
        fresh = (await env.user(env.alice)).api_token_used_at
        await env.client.get(f"{BASE}/api/recipes", headers=bearer(token))
        first = (await env.user(env.alice)).api_token_used_at
        await env.client.get(nt_search("cr"), headers=bearer(token))
        second = (await env.user(env.alice)).api_token_used_at
        async with env.sessions() as db:  # dernière utilisation il y a une heure
            user = await db.get(User, env.alice)
            user.api_token_used_at = datetime.now(timezone.utc) - timedelta(hours=1)
            await db.commit()
        await env.client.get(f"{BASE}/api/recipes", headers=bearer(token))
        third = (await env.user(env.alice)).api_token_used_at
        return fresh, first, second, third

    fresh, first, second, third = run(scenario)
    assert fresh is None and first is not None
    assert second == first
    naive = lambda d: d.replace(tzinfo=None)  # noqa: E731
    assert naive(third) > naive(first) - timedelta(minutes=1)
