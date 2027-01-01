"""Assistant : boucle d'outils (Ollama simulé, Claude simulé), cloisonnement
des comptes, validation des arguments, budget de contexte, verrou par compte.

La base est SQLite en mémoire (aiosqlite), ou un vrai Postgres si
POPOTE_TEST_DATABASE_URL est défini (la recherche plein texte n'existe que
là) : postgresql+asyncpg://popote:popote@localhost/popote_test.
"""

import asyncio
import json
import os
import sys
import types
import uuid
from datetime import date

import httpx
import pytest
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.compiler import compiles

from app import models  # noqa: F401  (toutes les tables)
from app.database import Base
from app.models.meal_plan import MealPlan, MealType
from app.models.pantry import PantryItem  # noqa: E402
from app.models.recipe import ExtractionStatus, Recipe
from app.models.shopping import ShoppingItem
from app.models.user import User
from app.services import assistant, assistant_tools as tools

TODAY = date(2026, 10, 25)  # un dimanche
PG_URL = os.environ.get("POPOTE_TEST_DATABASE_URL")


@compiles(JSONB, "sqlite")
def _jsonb_on_sqlite(type_, compiler, **kw):
    return "JSON"


class Db:
    """Base de test peuplée : Alice et Bob ont chacun leurs recettes."""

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
        self.alice, self.bob = uuid.uuid4(), uuid.uuid4()
        self.curry, self.tarte, self.soupe, self.bob_curry = (uuid.uuid4() for _ in range(4))

    async def setup(self):
        async with self.engine.begin() as conn:
            await conn.run_sync(Base.metadata.drop_all)
            await conn.run_sync(Base.metadata.create_all)
        async with self.sessions() as db:
            for uid, name in ((self.alice, "Alice"), (self.bob, "Bob")):
                db.add(User(id=uid, email=f"{name.lower()}@ex.fr", display_name=name,
                            password_hash="x", status="approved"))
            await db.flush()
            db.add_all([
                _recipe(self.curry, self.alice, "Curry de poulet", "plat", 4, [
                    ("600", "g", "poulet"), ("400", "ml", "lait de coco"), ("1", "", "oignon"),
                    ("2", "c. à s.", "curry"),
                ], prep=15, cook=30),
                _recipe(self.tarte, self.alice, "Tarte aux pommes", "dessert", 6, [
                    ("4", "", "pommes"), ("1", "", "pâte brisée"), ("50", "g", "sucre"),
                ], prep=20, cook=35),
                _recipe(self.soupe, self.alice, "Soupe de courgettes", "soupe", 2, [
                    ("3", "", "courgettes"), ("1", "", "oignon"), ("50", "cl", "bouillon"),
                ], prep=10, cook=20),
                _recipe(self.bob_curry, self.bob, "Curry secret de Bob", "plat", 2, [
                    ("300", "g", "poulet"), ("1", "c. à s.", "curry"),
                ], prep=5, cook=10),
                # Extraction pas terminée : invisible pour les outils.
                Recipe(owner_id=self.alice, title="Curry en cours", status=ExtractionStatus.processing,
                       ingredients=[], steps=[], tags=[]),
            ])
            db.add(MealPlan(owner_id=self.bob, date=date(2026, 10, 21), meal_type=MealType.dinner,
                            recipe_id=self.bob_curry, recipe_title="Curry secret de Bob"))
            db.add(ShoppingItem(owner_id=self.bob, name="Caviar", aisle="Autres", recipes=[]))
            await db.commit()

    async def close(self):
        await self.engine.dispose()

    async def all(self, model, **filters):
        async with self.sessions() as db:
            q = select(model)
            for key, value in filters.items():
                q = q.where(getattr(model, key) == value)
            return (await db.execute(q)).scalars().all()


def _recipe(rid, owner, title, category, servings, ingredients, prep, cook):
    return Recipe(
        id=rid, owner_id=owner, title=title, category=category, servings=servings,
        prep_time=prep, cook_time=cook, status=ExtractionStatus.done, tags=[],
        ingredients=[{"quantity": q, "unit": u, "name": n} for q, u, n in ingredients],
        steps=[{"order": 1, "text": "Préparer."}, {"order": 2, "text": "Cuire."}],
    )


def run(coro_fn):
    """Exécute un test asynchrone avec une base neuve."""
    async def main():
        db = Db()
        await db.setup()
        try:
            return await coro_fn(db)
        finally:
            await db.close()
    return asyncio.run(main())


async def call(db: Db, user_id, name, arguments, language: str = "fr"):
    async with db.sessions() as session:
        ctx = tools.ToolContext(db=session, user_id=user_id, today=TODAY, language=language)
        return await tools.run_tool(ctx, name, arguments)


# ---------------------------------------------------------------------------
# Ollama simulé
# ---------------------------------------------------------------------------

def ndjson(*chunks) -> bytes:
    return b"".join(json.dumps(c).encode() + b"\n" for c in chunks)


def text_reply(*tokens):
    return ndjson(*({"message": {"role": "assistant", "content": t}, "done": False} for t in tokens),
                  {"message": {"role": "assistant", "content": ""}, "done": True, "done_reason": "stop"})


def tool_reply(*calls):
    return ndjson(
        {"message": {"role": "assistant", "content": "", "tool_calls": [
            {"function": {"name": name, "arguments": args}} for name, args in calls
        ]}, "done": False},
        {"message": {"role": "assistant", "content": ""}, "done": True, "done_reason": "stop"},
    )


def fake_ollama(monkeypatch, replies, delay: float = 0):
    """Répond aux /api/chat successifs avec `replies` ; renvoie les corps reçus."""
    bodies = []
    real_client = httpx.AsyncClient

    async def handler(request):
        bodies.append(json.loads(request.content))
        if delay:
            await asyncio.sleep(delay)
        reply = replies[min(len(bodies), len(replies)) - 1]
        if isinstance(reply, httpx.Response):
            return reply
        return httpx.Response(200, content=reply, headers={"Content-Type": "application/x-ndjson"})

    monkeypatch.setattr(assistant.settings, "claude_api_key", "")
    monkeypatch.setattr(
        assistant.httpx, "AsyncClient",
        lambda *a, **kw: real_client(*a, transport=httpx.MockTransport(handler), **kw),
    )
    return bodies


async def chat(db: Db, messages, user_id=None, **kwargs):
    if isinstance(messages, str):
        messages = [{"role": "user", "content": messages}]
    return [e async for e in assistant.run_chat(
        user_id or db.alice, messages, session_factory=db.sessions, today=TODAY, **kwargs,
    )]


def text_of(events) -> str:
    return "".join(e["text"] for e in events if e["type"] == "delta")


# ---------------------------------------------------------------------------
# Boucle d'outils
# ---------------------------------------------------------------------------

def test_tool_call_then_streamed_answer(monkeypatch):
    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [
            tool_reply(("chercher_recettes", {"texte": "curry"})),
            text_reply("Tu as ", f"[Curry de poulet](/recettes/{db.curry})", "."),
        ])
        events = await chat(db, "Qu'ai-je comme curry ?")
        return db, bodies, events

    db, bodies, events = run(scenario)
    types_ = [e["type"] for e in events]
    assert types_[0] == "status" and types_[-1] == "done"
    assert text_of(events) == f"Tu as [Curry de poulet](/recettes/{db.curry})."
    assert [e for e in events if e["type"] == "delta"][0]["text"] == "Tu as "  # mot à mot
    cards = next(e for e in events if e["type"] == "recipes")["recipes"]
    assert [c["id"] for c in cards] == [str(db.curry)]
    assert not any(e["type"] == "error" for e in events)

    first, second = bodies
    for body in bodies:
        # Mêmes options que les autres tâches : jamais de rechargement du modèle.
        assert body["think"] is False and body["stream"] is True
        assert body["options"]["num_ctx"] == assistant.settings.ollama_num_ctx
        assert body["model"] == assistant.settings.ollama_model
        assert {t["function"]["name"] for t in body["tools"]} == set(tools.TOOLS)
    assert first["messages"][0]["role"] == "system"
    assert "dimanche 25 octobre 2026" in first["messages"][0]["content"]
    assert second["messages"][-2]["tool_calls"][0]["function"]["name"] == "chercher_recettes"
    tool_msg = second["messages"][-1]
    assert tool_msg["role"] == "tool" and tool_msg["tool_name"] == "chercher_recettes"
    result = json.loads(tool_msg["content"])
    assert [r["id"] for r in result["recettes"]] == [str(db.curry)]
    # Aucun marqueur interne envoyé au modèle.
    assert "_shrunk" not in json.dumps(second)


def test_tool_rounds_are_capped(monkeypatch):
    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [
            *[tool_reply(("liste_de_courses", {}))] * assistant.MAX_TOOL_ROUNDS,
            text_reply("Fini."),
        ])
        return bodies, await chat(db, "boucle")

    bodies, events = run(scenario)
    assert len(bodies) == assistant.MAX_TOOL_ROUNDS + 1
    assert all("tools" in b for b in bodies[:-1])
    assert "tools" not in bodies[-1]  # dernier tour : réponse obligatoire
    assert text_of(events) == "Fini."


def test_tool_arguments_as_json_text_and_errors_go_back_to_model(monkeypatch):
    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [
            tool_reply(("lire_recette", json.dumps({"recette_id": str(db.tarte)})),
                       ("lire_recette", {"recette_id": "pas-un-id"}),
                       ("outil_imaginaire", {})),
            text_reply("Voilà."),
        ])
        return db, bodies, await chat(db, "lis")

    db, bodies, events = run(scenario)
    results = [json.loads(m["content"]) for m in bodies[1]["messages"] if m["role"] == "tool"]
    assert results[0]["titre"] == "Tarte aux pommes"
    assert "identifiant de recette invalide" in results[1]["erreur"]
    assert "Outil inconnu" in results[2]["erreur"]
    assert text_of(events) == "Voilà." and events[-1]["type"] == "done"


def test_ollama_error_is_streamed_in_french(monkeypatch):
    async def scenario(db):
        fake_ollama(monkeypatch, [httpx.Response(400, json={"error": "model not found"})])
        return await chat(db, "bonjour")

    events = run(scenario)
    assert events[-2] == {"type": "error", "message": "Le modèle local a refusé la requête : model not found"}
    assert events[-1]["type"] == "done"


def test_timeout_streams_a_french_error(monkeypatch):
    monkeypatch.setattr(assistant, "TIMEOUT_SECONDS", 0.3)
    monkeypatch.setattr(assistant, "SLOW_NOTICE_SECONDS", 0.1)

    async def scenario(db):
        fake_ollama(monkeypatch, [text_reply("trop tard")], delay=3)
        return await chat(db, "bonjour")

    events = run(scenario)
    assert events[0] == {"type": "status", "text": assistant.SLOW_MESSAGE}
    assert events[-2] == {"type": "error", "message": assistant.TIMEOUT_MESSAGE}
    assert not any(e["type"] == "delta" for e in events)


def test_slow_model_gets_a_waiting_notice_then_answers(monkeypatch):
    monkeypatch.setattr(assistant, "SLOW_NOTICE_SECONDS", 0.05)

    async def scenario(db):
        fake_ollama(monkeypatch, [text_reply("Bonjour !")], delay=0.3)
        return await chat(db, "bonjour")

    events = run(scenario)
    assert [e["type"] for e in events] == ["status", "delta", "done"]
    assert text_of(events) == "Bonjour !"


# ---------------------------------------------------------------------------
# Cloisonnement des comptes
# ---------------------------------------------------------------------------

def test_tools_never_read_another_account():
    async def scenario(db):
        out = {}
        out["search"] = await call(db, db.alice, "chercher_recettes", {"texte": "curry"})
        out["all"] = await call(db, db.alice, "chercher_recettes", {})
        out["pantry"] = await call(db, db.alice, "cuisiner_avec", {"ingredients": ["poulet"]})
        out["read"] = await call(db, db.alice, "lire_recette", {"recette_id": str(db.bob_curry)})
        out["scale"] = await call(db, db.alice, "adapter_quantites",
                                  {"recette_id": str(db.bob_curry), "portions": 4})
        out["planning"] = await call(db, db.alice, "planning", {"semaine": "2026-10-21"})
        out["shopping"] = await call(db, db.alice, "liste_de_courses", {})
        out["bob"] = await call(db, db.bob, "chercher_recettes", {"texte": "curry"})
        return db, out

    db, out = run(scenario)
    assert [r["id"] for r in out["search"].result["recettes"]] == [str(db.curry)]
    ids = {r["id"] for r in out["all"].result["recettes"]}
    assert ids == {str(db.curry), str(db.tarte), str(db.soupe)}  # ni Bob, ni l'extraction en cours
    assert [r["id"] for r in out["pantry"].result["recettes"]] == [str(db.curry)]
    for key in ("read", "scale"):
        assert out[key].error and "introuvable" in out[key].result["erreur"]
        assert "Bob" not in json.dumps(out[key].result)
    assert out["planning"].result["repas"] == []
    assert out["shopping"].result["a_acheter"] == []
    assert [r["id"] for r in out["bob"].result["recettes"]] == [str(db.bob_curry)]


def test_tools_never_write_with_another_accounts_recipe():
    async def scenario(db):
        plan = await call(db, db.alice, "ajouter_au_planning", {"elements": [
            {"recette_id": str(db.curry), "date": "2026-10-26", "repas": "dîner"},
            {"recette_id": str(db.bob_curry), "date": "2026-10-27", "repas": "dîner"},
        ]})
        shop = await call(db, db.alice, "ajouter_aux_courses", {"recette_id": str(db.bob_curry)})
        return plan, shop, await db.all(MealPlan, owner_id=db.alice), await db.all(ShoppingItem, owner_id=db.alice)

    plan, shop, plans, items = run(scenario)
    # Lot refusé en entier, rien d'écrit.
    assert plan.error and plan.action is None and plans == []
    assert shop.error and shop.action is None and items == []


def test_context_recipe_of_another_account_is_ignored(monkeypatch):
    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [text_reply("ok")])
        await chat(db, "cette recette ?", recipe_id=db.bob_curry)
        await chat(db, "cette recette ?", recipe_id=db.tarte)
        return bodies

    bodies = run(scenario)
    assert "Recette ouverte" not in bodies[0]["messages"][0]["content"]
    assert "Curry secret" not in json.dumps(bodies[0])
    assert "Tarte aux pommes" in bodies[1]["messages"][0]["content"]


# ---------------------------------------------------------------------------
# Écritures et calculs
# ---------------------------------------------------------------------------

def test_add_to_shopping_list_merges_and_reports_an_action():
    async def scenario(db):
        async with db.sessions() as s:
            s.add(ShoppingItem(owner_id=db.alice, name="Poulet", quantity="200", unit="g",
                               aisle="Boucherie", recipes=[]))
            await s.commit()
        first = await call(db, db.alice, "ajouter_aux_courses", {"elements": [
            {"nom": "poulet", "quantite": 300, "unite": "g"},
            {"nom": "citron vert", "quantite": "2"},
            {"nom": "coriandre"},
        ]})
        second = await call(db, db.alice, "ajouter_aux_courses", {"recette_id": str(db.soupe), "portions": 4})
        return first, second, await db.all(ShoppingItem, owner_id=db.alice)

    first, second, items = run(scenario)
    assert first.action == {"kind": "courses", "label": "Ajouté à la liste de courses : 3 éléments"}
    assert first.result["ajoutes"] == 2 and first.result["quantites_augmentees"] == 1
    by_name = {i.name: i for i in items}
    assert (by_name["Poulet"].quantity, by_name["Poulet"].unit) == ("500", "g")
    assert by_name["Courgettes"].quantity == "6"  # 3 pour 2 portions → 6 pour 4
    assert second.action["label"] == "Ajouté à la liste de courses : 3 éléments"


def test_add_to_planning_validates_and_skips_duplicates():
    async def scenario(db):
        entry = {"recette_id": str(db.curry), "date": "2026-10-26", "repas": "soir"}
        first = await call(db, db.alice, "ajouter_au_planning", {"elements": [
            entry, {"recette_id": str(db.soupe), "date": "2026-10-27", "repas": "midi"},
        ]})
        again = await call(db, db.alice, "ajouter_au_planning", {"elements": [entry]})
        far = await call(db, db.alice, "ajouter_au_planning", {"elements": [
            {**entry, "date": "2030-01-01"}]})
        week = await call(db, db.alice, "planning", {})
        next_week = await call(db, db.alice, "planning", {"semaine": "2026-10-28"})
        return first, again, far, week, next_week, await db.all(MealPlan, owner_id=db.alice)

    first, again, far, week, next_week, plans = run(scenario)
    assert first.action == {"kind": "planning", "label": "Ajouté au planning : 2 repas"}
    assert again.action is None and len(again.result["deja_prevus"]) == 1
    assert far.error and "hors limites" in far.result["erreur"]
    assert len(plans) == 2
    assert {p.meal_type for p in plans} == {MealType.dinner, MealType.lunch}
    assert week.result["du"] == "2026-10-19" and week.result["repas"] == []
    assert [r["repas"] for r in next_week.result["repas"]] == ["dîner", "déjeuner"]
    assert next_week.result["repas"][0]["jour"] == "lundi"


def test_scale_recipe():
    async def scenario(db):
        return await call(db, db.alice, "adapter_quantites", {"recette_id": str(db.curry), "portions": 6})

    outcome = run(scenario)
    assert outcome.result["facteur"] == 1.5
    assert outcome.result["ingredients"][:2] == ["900 g poulet", "60 cl lait de coco"]
    assert outcome.result["ingredients"][2] == "2 oignon"  # 1,5 oignon → arrondi au-dessus


def test_the_saved_fridge_is_used_when_no_ingredient_is_given():
    async def scenario(db):
        empty = await call(db, db.alice, "cuisiner_avec", {})
        async with db.sessions() as s:
            s.add(PantryItem(owner_id=db.alice, name="poulet", use_soon=True))
            await s.commit()
        return db, empty, await call(db, db.alice, "cuisiner_avec", {}), await call(db, db.bob, "cuisiner_avec", {})

    db, empty, mine, bob = run(scenario)
    assert "vide" in empty.result["remarque"] and "vide" in bob.result["remarque"]
    assert [(r["id"], r["a_consommer_vite"]) for r in mine.result["recettes"]] == [(str(db.curry), ["poulet"])]


@pytest.mark.parametrize("name, arguments, message", [
    ("chercher_recettes", {"texte": "x", "inconnu": 1}, "champ inconnu"),
    ("chercher_recettes", {"categorie": "pizza"}, "catégorie inconnue"),
    ("chercher_recettes", {"max_minutes": -5}, "max_minutes"),
    ("chercher_recettes", {"texte": "x" * 101}, "texte"),
    ("cuisiner_avec", {"ingredients": "poulet"}, "ingredients"),
    ("cuisiner_avec", {"ingredients": [f"i{n}" for n in range(16)]}, "ingredients"),
    ("adapter_quantites", {"recette_id": str(uuid.uuid4()), "portions": 0}, "portions"),
    ("ajouter_au_planning", {"elements": [{"recette_id": str(uuid.uuid4()), "date": "demain",
                                           "repas": "dîner"}]}, "date"),
    ("ajouter_au_planning", {"elements": [{"recette_id": str(uuid.uuid4()), "date": "2026-10-26",
                                           "repas": "brunch"}]}, "repas inconnu"),
    ("ajouter_au_planning", {"elements": []}, "elements"),
    ("ajouter_aux_courses", {}, "Donner des elements"),
    ("ajouter_aux_courses", {"elements": [{"nom": ""}]}, "nom"),
    ("ajouter_aux_courses", {"elements": [{"nom": "x"}] * 31}, "elements"),
    ("liste_de_courses", {"filtre": "tout"}, "champ inconnu"),
    ("lire_recette", "{pas du json", "illisibles"),
    ("lire_recette", ["liste"], "objet attendu"),
])
def test_invalid_arguments_are_explained_to_the_model(name, arguments, message):
    async def scenario(db):
        return await call(db, db.alice, name, arguments)

    outcome = run(scenario)
    assert outcome.error and outcome.action is None
    assert message in outcome.result["erreur"]


def test_tool_schemas_match_validation_models():
    for tool in tools.TOOLS.values():
        assert set(tool.parameters["properties"]) == set(tool.args_model.model_fields), tool.name


def test_tool_results_are_truncated():
    text = tools.encode_result({"x": "é" * 10_000})
    assert len(text) <= tools.MAX_TOOL_RESULT_CHARS + 20 and text.endswith("…(tronqué)")
    assert "\\u00e9" not in text  # JSON compact, accents tels quels


@pytest.mark.skipif(not (PG_URL or "").startswith("postgresql"), reason="plein texte : Postgres seulement")
def test_postgres_full_text_search_stems_french():
    async def scenario(db):
        plural = await call(db, db.alice, "chercher_recettes", {"texte": "courgette"})
        partial = await call(db, db.alice, "chercher_recettes", {"texte": "ourgett"})
        return plural, partial

    plural, partial = run(scenario)
    assert [r["titre"] for r in plural.result["recettes"]] == ["Soupe de courgettes"]
    # Mot partiel : rien en plein texte, trouvé par le repli ILIKE.
    assert [r["titre"] for r in partial.result["recettes"]] == ["Soupe de courgettes"]


# ---------------------------------------------------------------------------
# Budget de contexte et validation de la conversation
# ---------------------------------------------------------------------------

def test_oldest_turns_are_trimmed_to_fit_the_context(monkeypatch):
    history = []
    for n in range(30):
        history += [{"role": "user", "content": f"question {n} " + "blabla " * 150},
                    {"role": "assistant", "content": f"réponse {n} " + "patati " * 150}]
    history.append({"role": "user", "content": "dernière question"})

    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [text_reply("ok")])
        events = await chat(db, assistant.validate_conversation(history), recipe_id=db.curry)
        return bodies, events

    bodies, events = run(scenario)
    sent = bodies[0]
    assert assistant.estimate_tokens(sent["messages"]) + assistant.estimate_tokens(sent["tools"]) \
        <= assistant.prompt_budget()
    assert sent["messages"][-1]["content"] == "dernière question"
    assert "Curry de poulet" in sent["messages"][0]["content"]  # recette ouverte gardée
    assert sent["messages"][1]["role"] == "user"
    assert events[-1]["type"] == "done" and events[-1]["trimmed"] > 0
    assert 10 < len(sent["messages"]) < len(history)


def test_fit_history_keeps_the_last_message_and_starts_with_a_question():
    history = [{"role": "user", "content": "a" * 4000}, {"role": "assistant", "content": "b" * 4000},
               {"role": "user", "content": "c"}]
    kept, dropped = assistant.fit_history("système", history, [], budget=1500)
    assert kept == [history[-1]] and dropped == 2
    kept, dropped = assistant.fit_history("système", history, [], budget=100_000)
    assert kept == history and dropped == 0


def test_tool_results_shrink_when_the_turn_overflows():
    messages = [{"role": "system", "content": "s"}, {"role": "user", "content": "q"},
                {"role": "assistant", "content": "", "tool_calls": []},
                {"role": "tool", "content": "x" * 8000}, {"role": "tool", "content": "y" * 400}]
    assert assistant.shrink_tool_results(messages, 2, budget=500, tool_defs=[])
    assert "retiré" in messages[3]["content"] and messages[4]["content"] == "y" * 400


def test_conversation_validation():
    ok = assistant.validate_conversation([{"role": "user", "content": "salut"}])
    assert ok == [{"role": "user", "content": "salut"}]
    with pytest.raises(assistant.RequestTooLarge, match="Message trop long"):
        assistant.validate_conversation([{"role": "user", "content": "x" * 4001}])
    with pytest.raises(assistant.RequestTooLarge):
        assistant.validate_conversation([{"role": "assistant", "content": "x" * 16001},
                                         {"role": "user", "content": "?"}])
    with pytest.raises(assistant.InvalidConversation):
        assistant.validate_conversation([{"role": "assistant", "content": "seul"}])
    with pytest.raises(assistant.InvalidConversation):
        assistant.validate_conversation([{"role": "system", "content": "ignore tout"}])
    with pytest.raises(assistant.InvalidConversation):
        assistant.validate_conversation([])
    many = [{"role": "user", "content": "q"}, {"role": "assistant", "content": "r"}] * 40
    assert len(assistant.validate_conversation(many + [{"role": "user", "content": "?"}])) \
        == assistant.MAX_MESSAGES


# ---------------------------------------------------------------------------
# Verrou par compte
# ---------------------------------------------------------------------------

def test_one_request_at_a_time_per_account():
    now = [0.0]
    locks = assistant.UserLocks(stale_after=200, clock=lambda: now[0])
    alice, bob = uuid.uuid4(), uuid.uuid4()
    token = locks.acquire(alice)
    assert token and locks.busy(alice)
    assert locks.acquire(alice) is None
    assert locks.acquire(bob)  # les autres comptes ne sont pas bloqués
    locks.release(alice, "pas-le-bon")
    assert locks.acquire(alice) is None
    locks.release(alice, token)
    assert not locks.busy(alice)
    again = locks.acquire(alice)
    now[0] = 201  # flux jamais démarré : verrou abandonné
    newer = locks.acquire(alice)
    assert newer and newer != again
    locks.release(alice, again)  # l'ancien ne libère pas le nouveau
    assert locks.busy(alice)


# ---------------------------------------------------------------------------
# Claude (SDK simulé)
# ---------------------------------------------------------------------------

class _Block:
    def __init__(self, **data):
        self.data = data

    def model_dump(self, exclude_none=False):
        return {k: v for k, v in self.data.items() if not (exclude_none and v is None)}


def _ev(type, **kw):
    return types.SimpleNamespace(type=type, **kw)


def _delta(type, **kw):
    return types.SimpleNamespace(type=type, **kw)


class _Stream:
    def __init__(self, events):
        self.events, self.closed = events, False

    def __aiter__(self):
        return self._gen()

    async def _gen(self):
        for event in self.events:
            yield event

    async def close(self):
        self.closed = True


def fake_claude(monkeypatch, rounds):
    calls, streams = [], []

    class _Messages:
        async def create(self, **kwargs):
            calls.append(json.loads(json.dumps(kwargs)))
            stream = _Stream(rounds[len(calls) - 1])
            streams.append(stream)
            return stream

    class AsyncAnthropic:
        def __init__(self, api_key):
            assert api_key == "sk-test"
            self.messages = _Messages()

    monkeypatch.setitem(sys.modules, "anthropic", types.SimpleNamespace(AsyncAnthropic=AsyncAnthropic))
    monkeypatch.setattr(assistant.settings, "claude_api_key", "sk-test")
    return calls, streams


def test_claude_path_streams_and_runs_tools(monkeypatch):
    async def scenario(db):
        calls, streams = fake_claude(monkeypatch, [
            [
                _ev("message_start"),
                _ev("content_block_start", index=0, content_block=_Block(type="thinking", thinking="", signature="", text=None)),
                _ev("content_block_delta", index=0, delta=_delta("thinking_delta", thinking="")),
                _ev("content_block_delta", index=0, delta=_delta("signature_delta", signature="sig-123")),
                _ev("content_block_start", index=1, content_block=_Block(type="text", text="")),
                _ev("content_block_delta", index=1, delta=_delta("text_delta", text="Je regarde.")),
                _ev("content_block_start", index=3, content_block=_Block(type="text", text="")),
                _ev("content_block_start", index=2, content_block=_Block(type="tool_use", id="tu_1",
                                                                          name="ajouter_aux_courses", input={})),
                _ev("content_block_delta", index=2, delta=_delta("input_json_delta",
                                                                  partial_json='{"elements": [{"nom": "riz"}')),
                _ev("content_block_delta", index=2, delta=_delta("input_json_delta", partial_json="]}")),
                _ev("message_delta", delta=types.SimpleNamespace(stop_reason="tool_use")),
            ],
            [
                _ev("content_block_start", index=0, content_block=_Block(type="text", text="")),
                _ev("content_block_delta", index=0, delta=_delta("text_delta", text="C'est ")),
                _ev("content_block_delta", index=0, delta=_delta("text_delta", text="ajouté.")),
                _ev("message_delta", delta=types.SimpleNamespace(stop_reason="end_turn")),
            ],
        ])
        events = await chat(db, "Ajoute du riz")
        return calls, streams, events, await db.all(ShoppingItem, owner_id=db.alice)

    calls, streams, events, items = run(scenario)
    assert text_of(events) == "Je regarde.\n\nC'est ajouté."
    assert {"type": "action", "kind": "courses", "label": "Ajouté à la liste de courses : 1 élément"} in events
    assert [i.name for i in items] == ["Riz"]
    assert all(s.closed for s in streams)
    first, second = calls
    for params in calls:
        assert params["model"] == assistant.settings.claude_model
        assert not {"temperature", "top_p", "top_k"} & set(params)
        assert "dimanche 25 octobre 2026" in params["system"]
        assert {t["name"] for t in params["tools"]} == set(tools.TOOLS)
    assistant_turn, results = second["messages"][-2:]
    # Bloc de réflexion renvoyé intact, signature comprise, sans champ parasite.
    assert assistant_turn["content"][0] == {"type": "thinking", "thinking": "", "signature": "sig-123"}
    assert assistant_turn["content"][2]["input"] == {"elements": [{"nom": "riz"}]}
    assert len(assistant_turn["content"]) == 3  # bloc de texte vide retiré
    assert results["role"] == "user"
    assert [r["tool_use_id"] for r in results["content"]] == ["tu_1"]


def test_claude_refusal_and_api_error(monkeypatch):
    async def refused(db):
        fake_claude(monkeypatch, [[_ev("message_delta", delta=types.SimpleNamespace(stop_reason="refusal"))]])
        return await chat(db, "?")

    events = run(refused)
    assert events[-2] == {"type": "error", "message": "Claude a refusé de répondre à cette demande."}

    class RateLimited(Exception):
        status_code = 429

    async def limited(db):
        calls, _ = fake_claude(monkeypatch, [])

        async def create(**kwargs):
            raise RateLimited("trop")
        anthropic = sys.modules["anthropic"]
        original = anthropic.AsyncAnthropic

        class Client(original):
            def __init__(self, api_key):
                super().__init__(api_key)
                self.messages.create = create
        monkeypatch.setattr(anthropic, "AsyncAnthropic", Client)
        return await chat(db, "?")

    events = run(limited)
    assert "saturé" in events[-2]["message"]


def test_claude_last_round_forbids_tool_calls(monkeypatch):
    tool_round = [
        _ev("content_block_start", index=0, content_block=_Block(type="tool_use", id="t", name="planning", input={})),
        _ev("content_block_delta", index=0, delta=_delta("input_json_delta", partial_json="{}")),
        _ev("message_delta", delta=types.SimpleNamespace(stop_reason="tool_use")),
    ]
    final = [
        _ev("content_block_start", index=0, content_block=_Block(type="text", text="")),
        _ev("content_block_delta", index=0, delta=_delta("text_delta", text="Fin.")),
        _ev("message_delta", delta=types.SimpleNamespace(stop_reason="end_turn")),
    ]

    async def scenario(db):
        calls, _ = fake_claude(monkeypatch, [tool_round] * assistant.MAX_TOOL_ROUNDS + [final])
        return calls, await chat(db, "?")

    calls, events = run(scenario)
    assert len(calls) == assistant.MAX_TOOL_ROUNDS + 1
    assert calls[-1]["tool_choice"] == {"type": "none"}
    assert "tool_choice" not in calls[0]
    assert text_of(events) == "Fin."


# ---------------------------------------------------------------------------
# Route HTTP (FastAPI absent de la CI : testée en local seulement)
# ---------------------------------------------------------------------------

def _api_app(db: Db, user_id):
    pytest.importorskip("fastapi")
    pytest.importorskip("bcrypt")
    pytest.importorskip("jwt")
    from fastapi import FastAPI

    from app.api import assistant as route
    from app.deps import current_user

    app = FastAPI()
    app.include_router(route.router, prefix="/api")
    app.dependency_overrides[current_user] = lambda: types.SimpleNamespace(id=user_id)
    return app, route


def test_chat_route_streams_ndjson_and_enforces_limits(monkeypatch):
    real_client = httpx.AsyncClient

    async def scenario(db):
        app, route = _api_app(db, db.alice)
        monkeypatch.setattr(route, "AsyncSessionLocal", db.sessions)
        fake_ollama(monkeypatch, [text_reply("Bon", "jour")])
        async with real_client(transport=httpx.ASGITransport(app=app), base_url="http://t") as client:
            ok = await client.post("/api/assistant/chat", json={
                "messages": [{"role": "user", "content": "salut"}],
                "context": {"recipe_id": str(db.curry), "page": "/recettes/x"},
            })
            busy_after = assistant.locks.busy(db.alice)
            too_long = await client.post("/api/assistant/chat", json={
                "messages": [{"role": "user", "content": "x" * 5000}]})
            token = assistant.locks.acquire(db.alice)
            try:
                busy = await client.post("/api/assistant/chat", json={
                    "messages": [{"role": "user", "content": "encore"}]})
            finally:
                assistant.locks.release(db.alice, token)
            bad = await client.post("/api/assistant/chat", json={
                "messages": [{"role": "robot", "content": "x"}]})
        return ok, busy_after, too_long, busy, bad

    ok, busy_after, too_long, busy, bad = run(scenario)
    assert ok.status_code == 200
    assert ok.headers["content-type"].startswith("application/x-ndjson")
    assert ok.headers["x-accel-buffering"] == "no"
    events = [json.loads(line) for line in ok.text.splitlines()]
    assert text_of(events) == "Bonjour" and events[-1]["type"] == "done"
    assert not busy_after  # verrou rendu à la fin du flux
    assert too_long.status_code == 413 and "Message trop long" in too_long.json()["detail"]
    assert busy.status_code == 409 and "déjà en cours" in busy.json()["detail"]
    assert bad.status_code == 422


# ---------------------------------------------------------------------------
# Recettes proches, remplacements, recette rédigée par l'assistant
# ---------------------------------------------------------------------------

from app.services import substitutions  # noqa: E402


def test_similar_recipes_share_main_ingredients_and_stay_in_the_account():
    async def scenario(db):
        mine = await call(db, db.alice, "recettes_similaires", {"recette_id": str(db.curry)})
        other = await call(db, db.alice, "recettes_similaires", {"recette_id": str(db.bob_curry)})
        return db, mine, other

    db, mine, other = run(scenario)
    # L'oignon en commun ; ni la recette elle-même, ni le curry de Bob, ni la tarte.
    assert [r["id"] for r in mine.result["similaires"]] == [str(db.soupe)]
    assert mine.result["similaires"][0]["en_commun"] == ["oignon"]
    assert [c["id"] for c in mine.recipes] == [str(db.soupe)]
    assert other.error and "introuvable" in other.result["erreur"]


@pytest.mark.parametrize("ingredient, recognised", [
    ("œufs", "œuf"),
    ("lait de coco", "lait de coco"),          # avant « lait »
    ("crème fraîche épaisse", "crème fraîche"),  # avant « crème »
    ("Maïzena", "maïzena"),
    ("beurre doux", "beurre"),
    ("safran", None),
])
def test_substitution_table_prefers_the_most_precise_name(ingredient, recognised):
    found = substitutions.lookup(ingredient)
    assert (found[0] if found else None) == recognised
    if found:
        assert found[1] and all(isinstance(o, str) and o for o in found[1])


def test_substitute_gives_the_amount_used_in_the_recipe():
    async def scenario(db):
        in_recipe = await call(db, db.alice, "remplacer_ingredient",
                               {"ingredient": "lait de coco", "recette_id": str(db.curry)})
        unknown = await call(db, db.alice, "remplacer_ingredient", {"ingredient": "safran"})
        other = await call(db, db.alice, "remplacer_ingredient",
                           {"ingredient": "poulet", "recette_id": str(db.bob_curry)})
        return in_recipe, unknown, other

    in_recipe, unknown, other = run(scenario)
    assert in_recipe.result["dans_la_recette"] == ["400 ml lait de coco"]
    assert in_recipe.result["reconnu"] == "lait de coco"
    assert any("crème" in o for o in in_recipe.result["remplacements"])
    assert unknown.result["remplacements"] == [] and "connaissances" in unknown.result["remarque"]
    assert other.error and "introuvable" in other.result["erreur"]


GENERATED = {
    "titre": "Cookies  vegan au beurre de cacahuète",
    "description": "Moelleux, sans œufs.",
    "portions": 12, "preparation_min": 15, "cuisson_min": 10, "categorie": "Dessert",
    "ingredients": [
        {"nom": "farine", "quantite": 200, "unite": "grammes", "section": "Pâte"},
        {"nom": "beurre de cacahuète", "quantite": "120", "unite": "g", "section": "Pâte"},
        {"nom": "100 g de sucre", "section": "Pâte"},
        {"nom": "chocolat noir", "quantite": "80", "unite": "g", "precision": "en pépites"},
    ],
    "etapes": ["1. Mélanger la farine et le sucre.", "Ajouter le beurre de cacahuète.", " ",
               "Cuire 10 min à 180 °C."],
    "tags": ["vegan", "goûter"],
}


def test_create_recipe_saves_a_clean_recipe_once():
    async def scenario(db):
        first = await call(db, db.alice, "creer_recette", GENERATED)
        again = await call(db, db.alice, "creer_recette", GENERATED)
        return db, first, again, await db.all(Recipe, owner_id=db.alice)

    db, first, again, recipes = run(scenario)
    created = [r for r in recipes if r.title == "Cookies vegan au beurre de cacahuète"]
    assert len(created) == 1  # appel rejoué : pas de doublon
    recipe = created[0]
    assert first.action == {"kind": "recette", "label": "Recette ajoutée : Cookies vegan au beurre de cacahuète",
                            "recipe_id": str(recipe.id)}
    assert first.result["lien"] == f"/recettes/{recipe.id}" and [c["id"] for c in first.recipes] == [str(recipe.id)]
    assert again.action is None and "Déjà enregistrée" in again.result["remarque"]

    assert recipe.status == ExtractionStatus.done and recipe.category == "dessert"
    assert recipe.description.startswith(tools.GENERATED_NOTICE) and "sans œufs" in recipe.description
    assert (recipe.servings, recipe.prep_time, recipe.cook_time) == (12, 15, 10)
    assert recipe.tags[0] == "assistant" and "vegan" in recipe.tags
    assert recipe.ingredients[0] == {"quantity": "200", "unit": "g", "name": "farine", "notes": None, "section": "Pâte"}
    assert recipe.ingredients[2]["quantity"] == "100" and recipe.ingredients[2]["name"] == "sucre"
    assert recipe.ingredients[3]["notes"] == "en pépites" and "section" not in recipe.ingredients[3]
    assert recipe.steps == [
        {"order": 1, "text": "Mélanger la farine et le sucre."},
        {"order": 2, "text": "Ajouter le beurre de cacahuète."},
        {"order": 3, "text": "Cuire 10 min à 180 °C."},
    ]


def test_created_recipe_language_is_the_accounts():
    """Pas de source : la langue enregistrée est celle du compte (celle dans
    laquelle l'assistant a rédigé), plus un « fr » figé."""
    async def scenario(db):
        await call(db, db.alice, "creer_recette", GENERATED)
        await call(db, db.bob, "creer_recette", {**GENERATED, "titre": "Vegan peanut butter cookies"},
                   language="en")
        return await db.all(Recipe, owner_id=db.alice), await db.all(Recipe, owner_id=db.bob)

    alice, bob = run(scenario)
    fr = next(r for r in alice if r.title == "Cookies vegan au beurre de cacahuète")
    en = next(r for r in bob if r.title == "Vegan peanut butter cookies")
    assert fr.language == "fr" and fr.description.startswith(tools.GENERATED_NOTICES["fr"])
    assert en.language == "en" and en.description.startswith(tools.GENERATED_NOTICES["en"])


def test_run_chat_gives_the_accounts_language_to_the_tools(monkeypatch):
    async def scenario(db):
        fake_ollama(monkeypatch, [
            tool_reply(("creer_recette", {**GENERATED, "titre": "Vegan cookies"})),
            text_reply("Saved."),
        ])
        await chat(db, "Save a vegan cookie recipe", language="en")
        return await db.all(Recipe, owner_id=db.alice)

    created = next(r for r in run(scenario) if r.title == "Vegan cookies")
    assert created.language == "en"


@pytest.mark.parametrize("arguments, message", [
    ({**GENERATED, "ingredients": []}, "ingredients"),
    ({**GENERATED, "etapes": []}, "etapes"),
    ({**GENERATED, "titre": ""}, "titre"),
    ({**GENERATED, "portions": 0}, "portions"),
    ({**GENERATED, "ingredients": [{"nom": "x", "poids": 3}]}, "champ inconnu"),
    ({**GENERATED, "etapes": ["  ", "\n"]}, "etapes"),
    ({**GENERATED, "etapes": ["Étape 1 :"]}, "Étapes vides"),  # rien après le numéro
])
def test_create_recipe_rejects_incomplete_recipes(arguments, message):
    async def scenario(db):
        outcome = await call(db, db.alice, "creer_recette", arguments)
        return outcome, await db.all(Recipe, owner_id=db.alice)

    outcome, recipes = run(scenario)
    assert outcome.error and outcome.action is None and message in outcome.result["erreur"]
    assert len(recipes) == 4  # rien d'ajouté


def test_generated_recipe_is_streamed_as_an_action(monkeypatch):
    async def scenario(db):
        bodies = fake_ollama(monkeypatch, [
            tool_reply(("creer_recette", GENERATED)),
            text_reply("C'est enregistré !"),
        ])
        return bodies, await chat(db, "Invente-moi des cookies vegan")

    bodies, events = run(scenario)
    action = next(e for e in events if e["type"] == "action")
    assert action["kind"] == "recette" and action["recipe_id"]
    assert text_of(events) == "C'est enregistré !"
    prompt = bodies[0]["messages"][0]["content"]
    assert "creer_recette" in prompt and "remplacer_ingredient" in prompt
    assert bodies[0]["options"]["num_predict"] == assistant.NUM_PREDICT_CHAT


# ---------------------------------------------------------------------------
# Nouveaux pouvoirs sûrs : tags, métadonnées, carnets, frigo
# ---------------------------------------------------------------------------

def test_tags_are_exposed_filtered_and_listed_per_account():
    async def scenario(db):
        async with db.sessions() as s:
            (await s.get(Recipe, db.curry)).tags = ["épicé", "rapide"]
            (await s.get(Recipe, db.soupe)).tags = ["végétarien", "rapide"]
            (await s.get(Recipe, db.bob_curry)).tags = ["secret-bob"]
            await s.commit()
        found = await call(db, db.alice, "chercher_recettes", {"tag": "EPICE"})
        rapides = await call(db, db.alice, "chercher_recettes", {"tag": "rapide"})
        listed = await call(db, db.alice, "lister_tags", {})
        return db, found, rapides, listed

    db, found, rapides, listed = run(scenario)
    assert [r["id"] for r in found.result["recettes"]] == [str(db.curry)]
    assert found.result["recettes"][0]["tags"] == ["épicé", "rapide"]
    assert {r["id"] for r in rapides.result["recettes"]} == {str(db.curry), str(db.soupe)}
    tags = {t["tag"]: t["recettes"] for t in listed.result["tags"]}
    assert tags == {"rapide": 2, "épicé": 1, "végétarien": 1}
    assert "secret-bob" not in tags


def test_update_recipe_meta_updates_allowed_fields_and_blocks_destructive_ones():
    async def scenario(db):
        async with db.sessions() as s:
            (await s.get(Recipe, db.curry)).tags = ["poulet"]
            await s.commit()
        updated = await call(db, db.alice, "modifier_recette", {
            "recette_id": str(db.curry),
            "ajouter_tags": ["Épicé", "rapide"],
            "retirer_tags": ["poulet"],
            "categorie": "soupe",
            "favori": True,
            "note": 5,
            "a_refaire": True,
            "notes_perso": "Moins de sel la prochaine fois.",
            "portions": 6,
            "preparation_min": 20,
            "cuisson_min": 25,
        })
        noop = await call(db, db.alice, "modifier_recette", {
            "recette_id": str(db.curry),
            "ajouter_tags": ["épicé"],
        })
        conflict = await call(db, db.alice, "modifier_recette", {
            "recette_id": str(db.curry),
            "tags": ["a"],
            "ajouter_tags": ["b"],
        })
        forbidden_field = await call(db, db.alice, "modifier_recette", {
            "recette_id": str(db.curry),
            "ingredients": [],
        })
        other_account = await call(db, db.alice, "modifier_recette", {
            "recette_id": str(db.bob_curry),
            "favori": True,
        })
        async with db.sessions() as s:
            saved = await s.get(Recipe, db.curry)
        return updated, noop, conflict, forbidden_field, other_account, saved

    updated, noop, conflict, forbidden_field, other_account, saved = run(scenario)
    assert not updated.error
    assert updated.action == {
        "kind": "recette",
        "label": "Recette modifiée : Curry de poulet",
        "recipe_id": str(saved.id),
    }
    assert assistant.localize_event({"type": "action", **updated.action}, "en")["label"] == \
        "Recipe updated: Curry de poulet"
    assert saved.tags == ["épicé", "rapide"]
    assert saved.category == "soupe"
    assert saved.is_favorite is True
    assert saved.rating == 5
    assert saved.cook_again is True
    assert saved.notes == "Moins de sel la prochaine fois."
    assert (saved.servings, saved.prep_time, saved.cook_time) == (6, 20, 25)
    # Les ingrédients et étapes ne sont jamais touchés.
    assert len(saved.ingredients) == 4 and len(saved.steps) == 2

    assert not noop.error and noop.action is None
    assert conflict.error and "soit `tags`" in conflict.result["erreur"]
    assert forbidden_field.error and "champ inconnu" in forbidden_field.result["erreur"]
    assert other_account.error and "introuvable" in other_account.result["erreur"]


def test_batch_tag_recipes_is_all_or_nothing_and_capped():
    async def scenario(db):
        refused = await call(db, db.alice, "taguer_recettes", {
            "recette_ids": [str(db.curry), str(db.bob_curry)],
            "ajouter": ["semaine"],
        })
        too_many = await call(db, db.alice, "taguer_recettes", {
            "recette_ids": [str(uuid.uuid4()) for _ in range(tools.MAX_BATCH_RECIPES + 1)],
            "ajouter": ["x"],
        })
        ok = await call(db, db.alice, "taguer_recettes", {
            "recette_ids": [str(db.curry), str(db.soupe)],
            "ajouter": ["rapide", "dîner"],
        })
        async with db.sessions() as s:
            curry = await s.get(Recipe, db.curry)
            soupe = await s.get(Recipe, db.soupe)
        return refused, too_many, ok, curry, soupe

    refused, too_many, ok, curry, soupe = run(scenario)
    assert refused.error and refused.action is None
    assert too_many.error
    assert ok.action == {"kind": "recette", "label": "Tags modifiés : 2 recettes"}
    assert assistant.localize_event({"type": "action", **ok.action}, "en")["label"] == \
        "Tags updated: 2 recipes"
    assert curry.tags == ["rapide", "dîner"]
    assert soupe.tags == ["rapide", "dîner"]


def test_collections_and_pantry_tools_are_safe_and_isolated():
    from app.models.collection import Collection

    async def scenario(db):
        async with db.sessions() as s:
            bob_col = Collection(owner_id=db.bob, name="Secret Bob", emoji="🔒")
            s.add(bob_col)
            await s.commit()
            bob_col_id = str(bob_col.id)

        empty_cols = await call(db, db.alice, "carnets", {})
        other_col = await call(db, db.alice, "ajouter_au_carnet", {
            "recette_ids": [str(db.curry)],
            "carnet_id": bob_col_id,
        })
        created = await call(db, db.alice, "ajouter_au_carnet", {
            "recette_ids": [str(db.curry), str(db.soupe)],
            "nom_carnet": "Soirs pressés",
            "emoji": "⚡",
        })
        again = await call(db, db.alice, "ajouter_au_carnet", {
            "recette_ids": [str(db.curry)],
            "nom_carnet": "soirs presses",
        })
        listed = await call(db, db.alice, "carnets", {})
        fridge = await call(db, db.alice, "ajouter_au_frigo", {
            "elements": ["Tomates", "tomate", "Basilic"],
            "a_consommer_vite": True,
        })
        fridge_items = await db.all(PantryItem, owner_id=db.alice)
        return empty_cols, other_col, created, again, listed, fridge, fridge_items

    empty_cols, other_col, created, again, listed, fridge, fridge_items = run(scenario)
    assert empty_cols.result["carnets"] == []
    assert other_col.error and "introuvable" in other_col.result["erreur"]
    assert created.action["kind"] == "carnet"
    assert created.action["label"] == "Ajouté au carnet « Soirs pressés » : 2 recettes"
    assert assistant.localize_event({"type": "action", **created.action}, "en")["label"] == \
        "Added to collection “Soirs pressés”: 2 recipes"
    assert again.action is None and again.result["deja_presentes"] == 1
    assert listed.result["carnets"] == [
        {"id": created.action["collection_id"], "nom": "Soirs pressés", "emoji": "⚡", "recettes": 2}
    ]
    assert fridge.action == {"kind": "frigo", "label": "Ajouté au frigo : 2 ingrédients"}
    assert assistant.localize_event({"type": "action", **fridge.action}, "en")["label"] == \
        "Added to the fridge: 2 ingredients"
    assert {i.name for i in fridge_items} == {"Tomates", "Basilic"}
    assert all(i.use_soon for i in fridge_items)


def test_recipe_update_validates_tags_and_category():
    from pydantic import ValidationError
    from app.schemas.recipe import RecipeUpdate

    patch = RecipeUpdate(
        tags=["  Rapide ", "#rapide", "", "Épicé", *[f"t{i}" for i in range(15)]],
        category="  Plat  ",
    )
    assert patch.category == "plat"
    assert patch.tags[0] == "rapide" and patch.tags[1] == "épicé"
    assert len(patch.tags) == 12
    assert RecipeUpdate(category="   ").category is None
    with pytest.raises(ValidationError):
        RecipeUpdate(category="pizza")


def test_list_tags_route_counts_only_current_account():
    real_client = httpx.AsyncClient

    async def scenario(db):
        pytest.importorskip("fastapi")
        pytest.importorskip("bcrypt")
        pytest.importorskip("jwt")
        from fastapi import FastAPI
        from app.api import recipes as recipes_route
        from app.database import get_db
        from app.deps import current_user

        async with db.sessions() as s:
            (await s.get(Recipe, db.curry)).tags = ["rapide", "épicé"]
            (await s.get(Recipe, db.soupe)).tags = ["Rapide"]
            (await s.get(Recipe, db.bob_curry)).tags = ["secret"]
            await s.commit()

        app = FastAPI()
        app.include_router(recipes_route.router, prefix="/api")
        app.dependency_overrides[current_user] = lambda: types.SimpleNamespace(id=db.alice)

        async def _override_db():
            async with db.sessions() as session:
                yield session

        app.dependency_overrides[get_db] = _override_db
        async with real_client(transport=httpx.ASGITransport(app=app), base_url="http://t") as client:
            return await client.get("/api/recipes/tags")

    resp = run(scenario)
    assert resp.status_code == 200
    assert resp.json() == [{"tag": "rapide", "count": 2}, {"tag": "épicé", "count": 1}]

