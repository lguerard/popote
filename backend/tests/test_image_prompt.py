import asyncio
import base64
import json
import uuid

import httpx
import pytest

from app.services import image_service, llm_service


def test_prompt_puts_visual_description_before_style():
    prompt = image_service.build_prompt(
        "A glass cup of dark chocolate mousse dusted with cocoa powder.",
        "Mousse au chocolat", "dessert", [],
    )
    assert prompt.startswith("A glass cup of dark chocolate mousse dusted with cocoa powder. ")
    assert "gouache" in prompt
    assert "watercolor" in prompt
    assert "stock photo" in image_service.NEGATIVE_PROMPT


def test_fallback_prompt_is_short_and_in_english_structure():
    prompt = image_service.build_prompt(
        None, "Poulet basquaise", "plat",
        [{"name": n} for n in ["poulet", "poivrons", "tomates", "oignons", "ail", "piment"]],
    )
    assert prompt.startswith("Poulet basquaise, a main course with poulet, poivrons, tomates, oignons, served")
    assert "piment" not in prompt


def test_clean_image_description():
    raw = 'Here is the prompt: "A rustic bowl of creamy pumpkin soup, swirled with cream."\n'
    assert llm_service.clean_image_description(raw) == (
        "A rustic bowl of creamy pumpkin soup, swirled with cream."
    )
    long = " ".join(["word"] * 80)
    assert len(llm_service.clean_image_description(long).split()) == 45


def test_image_description_input_uses_last_steps_for_plating():
    text = llm_service.image_description_input(
        "Tiramisu", None, "dessert",
        [{"name": "mascarpone"}, {"name": "café"}],
        [{"order": 1, "text": "Battre les œufs."}, {"order": 2, "text": "Tremper les biscuits."},
         {"order": 3, "text": "Monter en couches."}, {"order": 4, "text": "Saupoudrer de cacao et servir en verrines."}],
    )
    assert "Ingrédients : mascarpone, café" in text
    assert "servir en verrines" in text
    assert "Battre les œufs" not in text


def test_parse_dish_inspection_handles_fences_and_enforces_clean_rule():
    raw = '```json\n{"shows_dish": false, "clean_composition": true, "description": "A bowl of steaming ramen."}\n```'
    insp = llm_service.parse_dish_inspection(raw)
    assert insp.shows_dish is False
    assert insp.clean_composition is False
    assert insp.description == "A bowl of steaming ramen."


def test_generation_without_source_image_uses_clean_txt2img(monkeypatch):
    calls = []

    async def fake_describe(*args):
        calls.append("describe")
        return "A rustic plate of ratatouille topped with basil"

    async def fake_unload():
        calls.append("unload")

    def handler(request: httpx.Request) -> httpx.Response:
        calls.append("imagegen")
        body = json.loads(request.content)
        assert body["prompt"].startswith("A rustic plate of ratatouille topped with basil. ")
        assert "centered 3/4 view" in body["prompt"]
        assert "image_base64" not in body
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "describe_dish_for_image", fake_describe)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    image = asyncio.run(image_service.generate_recipe_image(
        "Ratatouille", None, "plat", [], [], source_image=None,
    ))
    assert image == b"PNG"
    assert calls == ["describe", "unload", "imagegen"]


def test_generation_uses_img2img_only_for_clean_dish_photo(monkeypatch):
    calls = []

    async def fake_inspect(*args):
        calls.append("inspect")
        return llm_service.DishImageInspection(
            shows_dish=True,
            clean_composition=True,
            description="A ceramic bowl of ratatouille topped with fresh basil",
        )

    async def fake_unload():
        calls.append("unload")

    def handler(request: httpx.Request) -> httpx.Response:
        calls.append("imagegen")
        body = json.loads(request.content)
        assert body["prompt"].startswith("A ceramic bowl of ratatouille topped with fresh basil. ")
        assert base64.b64decode(body["image_base64"]) == b"CLEAN_DISH_JPEG"
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", fake_inspect)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    image = asyncio.run(image_service.generate_recipe_image(
        "Ratatouille", None, "plat", [], [], source_image=b"CLEAN_DISH_JPEG",
    ))
    assert image == b"PNG"
    assert calls == ["inspect", "unload", "imagegen"]


@pytest.mark.parametrize("shows_dish,desc", [
    (True, "A bowl of creamy mushroom risotto with parmesan shavings"),
    (False, "A golden quiche lorraine slice on a white ceramic plate"),
])
def test_generation_uses_clean_txt2img_for_messy_or_non_dish_photo(monkeypatch, shows_dish, desc):
    async def fake_inspect(*args):
        return llm_service.DishImageInspection(
            shows_dish=shows_dish,
            clean_composition=False,
            description=desc,
        )

    async def fake_unload():
        pass

    payloads = []

    def handler(request: httpx.Request) -> httpx.Response:
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", fake_inspect)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Plat", None, "plat", [], [], source_image=b"SELFIE_OR_CLUTTERED",
    ))
    assert len(payloads) == 1
    assert "image_base64" not in payloads[0]
    assert payloads[0]["prompt"].startswith(desc + ". ")


def test_generation_falls_back_to_clean_txt2img_when_vision_and_llm_fail(monkeypatch):
    async def failing_inspect(*args):
        raise httpx.ConnectError("vision unavailable")

    async def failing_describe(*args):
        raise httpx.ConnectError("ollama down")

    async def fake_unload():
        pass

    payloads = []

    def handler(request):
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", failing_inspect)
    monkeypatch.setattr(llm_service, "describe_dish_for_image", failing_describe)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Crêpes", None, "dessert", [{"name": "farine"}], source_image=b"UNVERIFIED_PHOTO",
    ))
    assert "image_base64" not in payloads[0]
    assert payloads[0]["prompt"].startswith("Crêpes, a dessert with farine, served on a plate")


def test_load_source_image_reads_local_and_persists_external(monkeypatch, tmp_path):
    _serve_image(monkeypatch, tmp_path)
    local_url = image_service.save_thumbnail_bytes("r1", b"LOCAL_BYTES", "png")

    data, preserved, newly_saved = asyncio.run(image_service.load_source_image("r1", local_url))
    assert data == b"LOCAL_BYTES"
    assert preserved == local_url
    assert newly_saved is False

    ext_data, ext_saved_url, ext_newly_saved = asyncio.run(
        image_service.load_source_image("r1", "https://cdn.example/dish.jpg")
    )
    assert ext_data == b"JPEG"
    assert ext_saved_url.startswith("/media/recipes/r1-") and ext_saved_url.endswith(".jpg")
    assert ext_newly_saved is True
    assert (tmp_path / ext_saved_url.removeprefix("/media/")).read_bytes() == b"JPEG"


class _Recipe:
    def __init__(self, thumbnail_url, original_thumbnail_url=None):
        self.id = "r1"
        self.thumbnail_url = thumbnail_url
        self.original_thumbnail_url = original_thumbnail_url


def _serve_image(monkeypatch, tmp_path, content_type="image/jpeg", status=200):
    monkeypatch.setattr(image_service.settings, "media_dir", str(tmp_path))
    real_client = httpx.AsyncClient

    def handler(request):
        return httpx.Response(status, content=b"JPEG", headers={"content-type": content_type})

    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )


def test_reextraction_keeps_a_user_image_unless_asked(monkeypatch, tmp_path):
    _serve_image(monkeypatch, tmp_path)
    old = image_service.save_thumbnail_bytes("r1", b"old", "png")
    orig = image_service.save_thumbnail_bytes("r1", b"orig", "jpg")
    recipe = _Recipe(old, original_thumbnail_url=orig)
    asyncio.run(image_service.apply_source_image(recipe, "https://cdn.example/a.jpg", replace=False))
    assert recipe.thumbnail_url == old
    assert recipe.original_thumbnail_url == orig

    asyncio.run(image_service.apply_source_image(recipe, "https://cdn.example/a.jpg", replace=True))
    assert recipe.thumbnail_url.startswith("/media/recipes/r1-") and recipe.thumbnail_url.endswith(".jpg")
    assert recipe.original_thumbnail_url is None
    assert (tmp_path / recipe.thumbnail_url.removeprefix("/media/")).read_bytes() == b"JPEG"
    assert not (tmp_path / old.removeprefix("/media/")).exists()
    assert not (tmp_path / orig.removeprefix("/media/")).exists()


def test_reextraction_stores_expiring_source_images_locally(monkeypatch, tmp_path):
    _serve_image(monkeypatch, tmp_path)
    recipe = _Recipe("https://scontent.cdninstagram.com/old.jpg?oe=expired")
    asyncio.run(image_service.apply_source_image(recipe, "https://scontent.cdninstagram.com/new.jpg", replace=False))
    assert recipe.thumbnail_url.startswith("/media/recipes/")


def test_reextraction_falls_back_to_the_link_when_download_fails(monkeypatch, tmp_path):
    _serve_image(monkeypatch, tmp_path, content_type="text/html")
    recipe = _Recipe(None)
    asyncio.run(image_service.apply_source_image(recipe, "https://exemple.fr/img", replace=True))
    assert recipe.thumbnail_url == "https://exemple.fr/img"

    asyncio.run(image_service.apply_source_image(recipe, None, replace=True))
    assert recipe.thumbnail_url == "https://exemple.fr/img"


def test_thumbnail_generate_regenerate_restore_and_upload_api(monkeypatch, tmp_path):
    pytest.importorskip("fastapi")
    pytest.importorskip("aiosqlite")

    from fastapi import FastAPI
    from sqlalchemy.dialects.postgresql import JSONB
    from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
    from sqlalchemy.ext.compiler import compiles
    from sqlalchemy.pool import StaticPool

    from app import database as db_mod
    from app.api import recipes as recipes_api
    from app.api.auth import current_user
    from app.database import Base, get_db
    from app.models.recipe import ExtractionStatus, Recipe
    from app.models.user import User

    @compiles(JSONB, "sqlite")
    def _jsonb_on_sqlite(type_, compiler, **kw):
        return "JSON"

    monkeypatch.setattr(image_service.settings, "media_dir", str(tmp_path))

    seen_sources = []
    gen_counter = [0]

    async def fake_generate(title, description, category, ingredients=None, steps=None, *, source_image, strength=None):
        seen_sources.append(source_image)
        gen_counter[0] += 1
        return f"GEN_PNG_{gen_counter[0]}".encode()

    monkeypatch.setattr(image_service, "generate_recipe_image", fake_generate)

    async def run():
        engine = create_async_engine(
            "sqlite+aiosqlite://", poolclass=StaticPool,
            connect_args={"check_same_thread": False},
        )
        sessions = async_sessionmaker(engine, expire_on_commit=False)
        monkeypatch.setattr(db_mod, "AsyncSessionLocal", sessions)

        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)

        uid = uuid.uuid4()
        r_no_photo_id = uuid.uuid4()
        r_photo_id = uuid.uuid4()
        orig_url = image_service.save_thumbnail_bytes(r_photo_id, b"ORIGINAL_PHOTO", "jpg")

        async with sessions() as db:
            user = User(id=uid, email="chef@ex.fr", display_name="Chef", password_hash="x", status="approved")
            db.add(user)
            db.add(Recipe(
                id=r_no_photo_id, owner_id=uid, title="Sans photo",
                status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
            ))
            db.add(Recipe(
                id=r_photo_id, owner_id=uid, title="Avec photo",
                status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                thumbnail_url=orig_url,
            ))
            await db.commit()
            await db.refresh(user)

        async def _db():
            async with sessions() as s:
                yield s

        app = FastAPI()
        app.include_router(recipes_api.router, prefix="/api")
        app.dependency_overrides[get_db] = _db
        app.dependency_overrides[current_user] = lambda: user

        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
            # 1. Allowed without a photo (clean dish illustration from recipe)
            res = await client.post(f"/api/recipes/{r_no_photo_id}/thumbnail/generate")
            assert res.status_code == 202
            rec_np = (await client.get(f"/api/recipes/{r_no_photo_id}")).json()
            assert rec_np["thumbnail_url"] is not None
            assert rec_np["original_thumbnail_url"] is None
            assert rec_np["thumbnail_style_version"] == image_service.THUMBNAIL_STYLE_VERSION
            assert seen_sources == [None]
            seen_sources.clear()
            gen_counter[0] = 0

            # 2. Restore refused when no original exists
            res = await client.post(f"/api/recipes/{r_photo_id}/thumbnail/restore")
            assert res.status_code == 400

            # 3. First generation uses original photo and preserves it
            res = await client.post(f"/api/recipes/{r_photo_id}/thumbnail/generate")
            assert res.status_code == 202
            rec = (await client.get(f"/api/recipes/{r_photo_id}")).json()
            assert rec["original_thumbnail_url"] == orig_url
            first_gen = rec["thumbnail_url"]
            assert first_gen != orig_url
            assert seen_sources == [b"ORIGINAL_PHOTO"]
            assert (tmp_path / orig_url.removeprefix("/media/")).is_file()
            assert (tmp_path / first_gen.removeprefix("/media/")).read_bytes() == b"GEN_PNG_1"

            # 4. Regenerating uses original_thumbnail_url (NOT first_gen) and deletes first_gen
            res = await client.post(f"/api/recipes/{r_photo_id}/thumbnail/generate")
            assert res.status_code == 202
            rec2 = (await client.get(f"/api/recipes/{r_photo_id}")).json()
            second_gen = rec2["thumbnail_url"]
            assert rec2["original_thumbnail_url"] == orig_url
            assert second_gen != first_gen and second_gen != orig_url
            assert seen_sources == [b"ORIGINAL_PHOTO", b"ORIGINAL_PHOTO"]
            assert not (tmp_path / first_gen.removeprefix("/media/")).exists()
            assert (tmp_path / second_gen.removeprefix("/media/")).read_bytes() == b"GEN_PNG_2"

            # 5. Restore puts original back, clears original_thumbnail_url, deletes second_gen
            res = await client.post(f"/api/recipes/{r_photo_id}/thumbnail/restore")
            assert res.status_code == 200
            restored = res.json()
            assert restored["thumbnail_url"] == orig_url
            assert restored["original_thumbnail_url"] is None
            assert not (tmp_path / second_gen.removeprefix("/media/")).exists()
            assert (tmp_path / orig_url.removeprefix("/media/")).is_file()

            # 6. Upload after generating clears original_thumbnail_url and deletes both old files
            res = await client.post(f"/api/recipes/{r_photo_id}/thumbnail/generate")
            assert res.status_code == 202
            rec3 = (await client.get(f"/api/recipes/{r_photo_id}")).json()
            third_gen = rec3["thumbnail_url"]
            assert rec3["original_thumbnail_url"] == orig_url

            res = await client.post(
                f"/api/recipes/{r_photo_id}/thumbnail",
                files={"file": ("new.png", b"NEW_UPLOAD", "image/png")},
            )
            assert res.status_code == 200
            uploaded = res.json()
            assert uploaded["original_thumbnail_url"] is None
            assert uploaded["thumbnail_url"] not in (orig_url, third_gen)
            assert not (tmp_path / orig_url.removeprefix("/media/")).exists()
            assert not (tmp_path / third_gen.removeprefix("/media/")).exists()

        await engine.dispose()

    asyncio.run(run())


def test_bulk_thumbnail_regenerate_skips_latest_version_and_includes_v2_and_no_photo(monkeypatch, tmp_path):
    pytest.importorskip("fastapi")
    pytest.importorskip("aiosqlite")

    from fastapi import FastAPI
    from sqlalchemy.dialects.postgresql import JSONB
    from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
    from sqlalchemy.ext.compiler import compiles
    from sqlalchemy.pool import StaticPool

    from app import database as db_mod
    from app.api import recipes as recipes_api
    from app.api.auth import current_user
    from app.database import Base, get_db
    from app.models.recipe import ExtractionStatus, Recipe
    from app.models.user import User

    @compiles(JSONB, "sqlite")
    def _jsonb_on_sqlite(type_, compiler, **kw):
        return "JSON"

    monkeypatch.setattr(image_service.settings, "media_dir", str(tmp_path))
    generated_titles = []

    async def fake_generate(title, description, category, ingredients=None, steps=None, *, source_image=None, strength=None):
        generated_titles.append(title)
        return f"BULK_PNG_{title}".encode()

    monkeypatch.setattr(image_service, "generate_recipe_image", fake_generate)

    async def run():
        engine = create_async_engine(
            "sqlite+aiosqlite://", poolclass=StaticPool,
            connect_args={"check_same_thread": False},
        )
        sessions = async_sessionmaker(engine, expire_on_commit=False)
        monkeypatch.setattr(db_mod, "AsyncSessionLocal", sessions)

        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)

        uid = uuid.uuid4()
        r_plain_id = uuid.uuid4()
        r_old_id = uuid.uuid4()
        r_latest_id = uuid.uuid4()
        r_no_photo_id = uuid.uuid4()

        plain_url = image_service.save_thumbnail_bytes(r_plain_id, b"PLAIN_PHOTO", "jpg")
        old_orig_url = image_service.save_thumbnail_bytes(r_old_id, b"OLD_ORIG", "jpg")
        old_gen_url = image_service.save_thumbnail_bytes(r_old_id, b"OLD_GEN", "png")
        latest_orig_url = image_service.save_thumbnail_bytes(r_latest_id, b"LATEST_ORIG", "jpg")
        latest_gen_url = image_service.save_thumbnail_bytes(r_latest_id, b"LATEST_GEN", "png")

        async with sessions() as db:
            user = User(id=uid, email="chef2@ex.fr", display_name="Chef 2", password_hash="x", status="approved")
            db.add(user)
            db.add_all([
                Recipe(
                    id=r_plain_id, owner_id=uid, title="Photo brute",
                    status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                    thumbnail_url=plain_url,
                ),
                Recipe(
                    id=r_old_id, owner_id=uid, title="Ancien style v2",
                    status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                    thumbnail_url=old_gen_url, original_thumbnail_url=old_orig_url,
                    thumbnail_style_version=2,
                ),
                Recipe(
                    id=r_latest_id, owner_id=uid, title="Déjà à jour v3",
                    status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                    thumbnail_url=latest_gen_url, original_thumbnail_url=latest_orig_url,
                    thumbnail_style_version=image_service.THUMBNAIL_STYLE_VERSION,
                ),
                Recipe(
                    id=r_no_photo_id, owner_id=uid, title="Sans photo",
                    status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                ),
            ])
            await db.commit()
            await db.refresh(user)

        async def _db():
            async with sessions() as s:
                yield s

        app = FastAPI()
        app.include_router(recipes_api.router, prefix="/api")
        app.dependency_overrides[get_db] = _db
        app.dependency_overrides[current_user] = lambda: user

        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
            # 1. Initial status: raw photo + v2 + no-photo are all eligible for v3
            st = (await client.get("/api/recipes/thumbnails/status")).json()
            assert st == {
                "style_version": image_service.THUMBNAIL_STYLE_VERSION,
                "eligible": 3,
                "up_to_date": 1,
                "without_photo": 1,
                "generating": 0,
                "queued": 0,
            }

            # 2. Bulk regenerate skips only v3 recipes
            res = await client.post("/api/recipes/thumbnails/regenerate-all")
            assert res.status_code == 202
            assert res.json()["queued"] == 3
            assert set(generated_titles) == {"Photo brute", "Ancien style v2", "Sans photo"}

            rec_plain = (await client.get(f"/api/recipes/{r_plain_id}")).json()
            rec_old = (await client.get(f"/api/recipes/{r_old_id}")).json()
            rec_latest = (await client.get(f"/api/recipes/{r_latest_id}")).json()
            rec_np = (await client.get(f"/api/recipes/{r_no_photo_id}")).json()
            assert rec_plain["thumbnail_style_version"] == image_service.THUMBNAIL_STYLE_VERSION
            assert rec_plain["original_thumbnail_url"] == plain_url
            assert rec_old["thumbnail_style_version"] == image_service.THUMBNAIL_STYLE_VERSION
            assert rec_old["original_thumbnail_url"] == old_orig_url
            assert rec_np["thumbnail_style_version"] == image_service.THUMBNAIL_STYLE_VERSION
            assert rec_np["original_thumbnail_url"] is None
            assert rec_latest["thumbnail_url"] == latest_gen_url

            # 3. Status after bulk run
            st2 = (await client.get("/api/recipes/thumbnails/status")).json()
            assert st2["eligible"] == 0
            assert st2["up_to_date"] == 4
            assert st2["without_photo"] == 0
            assert st2["generating"] == 0

            # 4. Calling again does nothing
            generated_titles.clear()
            res2 = await client.post("/api/recipes/thumbnails/regenerate-all")
            assert res2.status_code == 202
            assert res2.json()["queued"] == 0
            assert generated_titles == []

            # 5. Restoring original clears style version so it becomes eligible again
            rest = await client.post(f"/api/recipes/{r_plain_id}/thumbnail/restore")
            assert rest.status_code == 200
            assert rest.json()["thumbnail_style_version"] is None
            st3 = (await client.get("/api/recipes/thumbnails/status")).json()
            assert st3["eligible"] == 1
            assert st3["up_to_date"] == 3

        await engine.dispose()

    asyncio.run(run())


