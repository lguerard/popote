"""Banc d'essai de l'API : base SQLite en mémoire (ou Postgres avec
POPOTE_TEST_DATABASE_URL) et deux comptes, Alice et Bob."""

import asyncio
import os
import uuid

import pytest
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.compiler import compiles

PG_URL = os.environ.get("POPOTE_TEST_DATABASE_URL")


@compiles(JSONB, "sqlite")
def _jsonb_on_sqlite(type_, compiler, **kw):
    return "JSON"


class Banc:
    """`await banc.alice("GET", "/pantry")` : une requête au nom d'Alice."""

    async def ouvrir(self, *routers):
        import httpx
        from fastapi import FastAPI
        from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
        from sqlalchemy.pool import StaticPool

        from app.core.security import create_token
        from app.database import Base, get_db
        from app.models.user import User

        self.engine = create_async_engine(PG_URL) if PG_URL else create_async_engine(
            "sqlite+aiosqlite://", poolclass=StaticPool, connect_args={"check_same_thread": False},
        )
        self.sessions = async_sessionmaker(self.engine, expire_on_commit=False)
        self.ids = {"alice": uuid.uuid4(), "bob": uuid.uuid4()}
        async with self.engine.begin() as conn:
            await conn.run_sync(Base.metadata.drop_all)
            await conn.run_sync(Base.metadata.create_all)
        async with self.sessions() as db:
            db.add_all(User(id=uid, email=f"{nom}@ex.fr", display_name=nom.title(), password_hash="x", status="approved")
                       for nom, uid in self.ids.items())
            await db.commit()

        async def _db():
            async with self.sessions() as session:
                yield session

        app = FastAPI()
        for router in routers:
            app.include_router(router, prefix="/api")
        app.dependency_overrides[get_db] = _db
        self.client = httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://popote")
        self._jetons = {nom: create_token(uid) for nom, uid in self.ids.items()}

    async def fermer(self):
        await self.client.aclose()
        await self.engine.dispose()

    async def requete(self, nom, methode, chemin, statut=None, **kw):
        r = await self.client.request(
            methode, "/api" + chemin, headers={"Authorization": f"Bearer {self._jetons[nom]}"}, **kw)
        if statut:
            assert r.status_code == statut, r.text
        else:
            assert r.is_success, r.text
        return r.json() if r.content else None

    def alice(self, methode, chemin, **kw):
        return self.requete("alice", methode, chemin, **kw)

    def bob(self, methode, chemin, **kw):
        return self.requete("bob", methode, chemin, **kw)

    async def ajouter(self, *lignes):
        async with self.sessions() as db:
            db.add_all(lignes)
            await db.commit()

    async def recette(self, titre, ingredients=(), nom="alice", **kw):
        """`ingredients` : des noms, ou des (quantité, unité, nom)."""
        from app.models.recipe import ExtractionStatus, Recipe

        rid = uuid.uuid4()
        lignes = [{"quantity": None, "unit": None, "name": i} if isinstance(i, str)
                  else dict(zip(("quantity", "unit", "name"), i)) for i in ingredients]
        await self.ajouter(Recipe(**{
            "id": rid, "owner_id": self.ids[nom], "title": titre, "status": ExtractionStatus.done,
            "ingredients": lignes, "steps": [], "tags": [], **kw,
        }))
        return str(rid)


def essai(routers, scenario):
    """Joue `scenario(banc)` sur une base neuve. `routers` : modules de app.api."""
    for module in ("fastapi", "httpx", "aiosqlite"):
        pytest.importorskip(module)
    import importlib

    async def jouer():
        banc = Banc()
        await banc.ouvrir(*(importlib.import_module(f"app.api.{r}").router for r in routers))
        try:
            await scenario(banc)
        finally:
            await banc.fermer()

    asyncio.run(jouer())
