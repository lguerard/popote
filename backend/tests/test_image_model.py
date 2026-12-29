"""Choix du modèle d'images dans les réglages (api/image_model.py)."""

import pytest

pytest.importorskip("fastapi")

from banc import essai  # noqa: E402

KLEIN = "black-forest-labs/FLUX.2-klein-4B"
SDXL = "stabilityai/stable-diffusion-xl-base-1.0"


def _faux_imagegen(monkeypatch, health):
    from app.api import image_model

    appels = []

    async def repond(method, path, **kw):
        appels.append((path, kw.get("json")))
        return health if path == "/health" else {}

    monkeypatch.setattr(image_model, "_imagegen", repond)
    return appels


async def _admin(b, nom):
    from app.models.user import User

    async with b.sessions() as db:
        (await db.get(User, b.ids[nom])).is_admin = True
        await db.commit()


def test_admin_changes_the_image_model(monkeypatch):
    from app.api import image_model
    from app.services import image_service

    health = {"default_model": "stabilityai/sdxl-turbo", "downloading": [KLEIN]}
    appels = _faux_imagegen(monkeypatch, health)
    recus = []

    async def peint(*args, model=None, **kw):
        recus.append(model)
        raise RuntimeError("pas d'image dans ce test")

    monkeypatch.setattr(image_service, "generate_recipe_image", peint)

    async def scenario(b):
        import app.database as base

        monkeypatch.setattr(base, "AsyncSessionLocal", b.sessions)
        await _admin(b, "alice")
        await b.recette("Tarte", nom="bob", thumbnail_style_version=image_service.THUMBNAIL_STYLE_VERSION)

        # Rien de choisi : celui du .env, et chaque image part sans modèle imposé.
        etat = await b.alice("GET", "/image-model")
        assert etat["model"] == "stabilityai/sdxl-turbo" and etat["can_change"] and not etat["downloading"]
        assert [m["id"] for m in etat["options"] if m["recommended"]] == [KLEIN]
        rid = await b.recette("Curry")
        await b.alice("POST", f"/recipes/{rid}/thumbnail/generate", statut=202)

        etat = await b.alice("PUT", "/image-model", json={"model": KLEIN})
        assert etat["model"] == KLEIN and etat["downloading"]
        assert ("/download", {"model": KLEIN}) in appels
        # Les illustrations déjà faites, chez tout le monde, redeviennent à refaire.
        assert (await b.bob("GET", "/recipes/thumbnails/status"))["eligible"] == 1
        await b.alice("POST", f"/recipes/{rid}/thumbnail/generate", statut=202)
        assert recus == [None, KLEIN]

        await b.alice("PUT", "/image-model", json={"model": "inconnu/modele"}, statut=400)
        assert not (await b.bob("GET", "/image-model"))["can_change"]
        await b.bob("PUT", "/image-model", json={"model": SDXL}, statut=403)
        async with b.sessions() as db:
            assert await image_model.chosen_image_model(db) == KLEIN

    essai(["image_model", "recipes"], scenario)


def test_choosing_the_same_model_keeps_illustrations(monkeypatch):
    from app.services import image_service

    _faux_imagegen(monkeypatch, {"default_model": KLEIN, "downloading": []})

    async def scenario(b):
        await _admin(b, "alice")
        await b.recette("Tarte", thumbnail_style_version=image_service.THUMBNAIL_STYLE_VERSION)
        await b.alice("PUT", "/image-model", json={"model": KLEIN})
        assert (await b.alice("GET", "/recipes/thumbnails/status"))["up_to_date"] == 1

    essai(["image_model", "recipes"], scenario)


def test_model_choice_survives_a_stopped_image_service(monkeypatch):
    _faux_imagegen(monkeypatch, None)

    async def scenario(b):
        await _admin(b, "alice")
        etat = await b.alice("GET", "/image-model")
        assert etat["model"] is None and not etat["available"]
        assert (await b.alice("PUT", "/image-model", json={"model": SDXL}))["model"] == SDXL

    essai(["image_model"], scenario)
