"""Inscription du premier compte, limite d'essais de connexion, unités en anglais."""

import httpx
import pytest

from app.core.login_guard import MAX_ATTEMPTS, WINDOW_SECONDS, LoginGuard
from app.services import recipe_parsing
from test_assistant import PG_URL, run


# ---------------------------------------------------------------------------
# Limite d'essais
# ---------------------------------------------------------------------------

def _guard():
    now = [0.0]
    return LoginGuard(clock=lambda: now[0]), now


def test_login_is_blocked_after_too_many_attempts_then_released():
    guard, now = _guard()
    assert [guard.attempt("a@b.fr") for _ in range(MAX_ATTEMPTS)] == [None] * MAX_ATTEMPTS
    assert guard.attempt("a@b.fr") == WINDOW_SECONDS
    assert guard.attempt("autre@b.fr") is None
    now[0] = 60
    # Un essai refusé ne prolonge pas l'attente.
    assert guard.attempt("a@b.fr") == WINDOW_SECONDS - 60
    now[0] = WINDOW_SECONDS
    assert guard.attempt("a@b.fr") is None


def test_a_successful_login_resets_the_count():
    guard, _ = _guard()
    for _ in range(MAX_ATTEMPTS - 1):
        guard.attempt("a@b.fr")
    guard.success("a@b.fr")
    assert [guard.attempt("a@b.fr") for _ in range(MAX_ATTEMPTS)] == [None] * MAX_ATTEMPTS


def test_tracked_addresses_are_bounded(monkeypatch):
    monkeypatch.setattr("app.core.login_guard.MAX_TRACKED", 3)
    guard, _ = _guard()
    for i in range(10):
        guard.attempt(f"{i}@b.fr")
    assert len(guard._attempts) == 3


# ---------------------------------------------------------------------------
# Unités
# ---------------------------------------------------------------------------

def test_units_follow_the_writing_language():
    items = [{"quantity": "2", "unit": "c. à s.", "name": "oil"}, {"quantity": "1", "unit": None, "name": "egg"},
             {"quantity": "200", "unit": "g", "name": "flour"}, "salt"]
    assert [i["unit"] for i in recipe_parsing.units_in_language(items, "en")[:3]] == ["tbsp", None, "g"]
    assert recipe_parsing.units_in_language(items, "fr") == items
    assert items[0]["unit"] == "c. à s."


@pytest.mark.parametrize("fr,en", [("c. à s.", "tbsp"), ("c. à c.", "tsp"), ("tasse", "cup"), ("tasse", "cups")])
def test_shopping_list_still_merges_french_and_english_units(fr, en):
    assert recipe_parsing.canonical_unit(en) == recipe_parsing.canonical_unit(fr)


# ---------------------------------------------------------------------------
# Routes (FastAPI absent de la CI : testées en local seulement)
# ---------------------------------------------------------------------------

def _app(db, monkeypatch, *, allow_signup=False):
    pytest.importorskip("fastapi")
    pytest.importorskip("bcrypt")
    pytest.importorskip("jwt")
    from fastapi import FastAPI

    from app.api import auth as route
    from app.database import get_db

    async def session():
        async with db.sessions() as s:
            yield s

    monkeypatch.setattr(route.settings, "allow_signup", allow_signup)
    monkeypatch.setattr(route, "guard", LoginGuard())
    app = FastAPI()
    app.include_router(route.router)
    app.dependency_overrides[get_db] = session
    return httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://t")


ACCOUNT = {"email": "premier@b.fr", "password": "motdepasse", "display_name": "Premier"}


# Reprise des recettes sans propriétaire : SQL brut avec un UUID, que SQLite refuse.
@pytest.mark.skipif(not PG_URL, reason="POPOTE_TEST_DATABASE_URL non défini")
def test_first_account_registers_even_when_signup_is_closed(monkeypatch):
    async def scenario(db):
        from sqlalchemy import delete

        from app.models.user import User

        async with db.sessions() as s:
            await s.execute(delete(User))
            await s.commit()
        async with _app(db, monkeypatch) as client:
            first = await client.post("/auth/register", json=ACCOUNT)
            second = await client.post("/auth/register", json={**ACCOUNT, "email": "second@b.fr"})
            login = await client.post("/auth/login", json=ACCOUNT)
        return first, second, login

    first, second, login = run(scenario)
    assert first.status_code == 201 and first.json()["status"] == "approved"
    assert second.status_code == 403
    assert login.status_code == 200 and login.json()["user"]["is_admin"]


def test_login_answers_429_even_with_the_right_password(monkeypatch):
    async def scenario(db):
        async with _app(db, monkeypatch, allow_signup=True) as client:
            await client.post("/auth/register", json=ACCOUNT)
            wrong = [
                (await client.post("/auth/login", json={**ACCOUNT, "password": "mauvais-mdp"})).status_code
                for _ in range(MAX_ATTEMPTS)
            ]
            return wrong, await client.post("/auth/login", json=ACCOUNT)

    wrong, blocked = run(scenario)
    assert wrong == [401] * MAX_ATTEMPTS
    assert blocked.status_code == 429 and int(blocked.headers["retry-after"]) > 0
