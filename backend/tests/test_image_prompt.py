import asyncio
import base64
import json
import uuid

import httpx
import pytest

from app.services import image_service, llm_service, video_service


def test_prompt_puts_gouache_style_first_and_blocks_photos():
    prompt = image_service.build_prompt(
        "A glass cup of dark chocolate mousse dusted with cocoa powder.",
        "Mousse au chocolat", "dessert", [],
    )
    assert prompt.startswith(image_service._STYLE_PREFIX + " a glass cup of dark chocolate mousse")
    assert "gouache" in prompt
    assert "watercolor" in prompt
    assert "photograph" in image_service.NEGATIVE_PROMPT
    assert "photorealistic" in image_service.NEGATIVE_PROMPT
    assert "stock photo" in image_service.NEGATIVE_PROMPT


def test_fallback_prompt_is_short_and_in_english_structure():
    prompt = image_service.build_prompt(
        None, "Poulet basquaise", "plat",
        [{"name": n} for n in ["poulet", "poivrons", "tomates", "oignons", "ail", "piment"]],
    )
    assert prompt.startswith(
        f"{image_service._STYLE_PREFIX} Poulet basquaise, a main course with poulet, poivrons, tomates, oignons, served"
    )
    assert "piment" not in prompt


def test_clean_image_description():
    raw = 'Here is the prompt: "A rustic bowl of creamy pumpkin soup, swirled with cream."\n'
    assert llm_service.clean_image_description(raw) == (
        "A rustic bowl of creamy pumpkin soup, swirled with cream."
    )
    long = " ".join(["word"] * 80)
    assert len(llm_service.clean_image_description(long).split()) == 38


def test_image_description_input_includes_quantities_notes_section_and_steps():
    text = llm_service.image_description_input(
        "Welsh", None, "plat",
        [
            {"quantity": "200", "unit": "g", "name": "cheddar", "notes": "râpé", "section": "Sauce"},
            {"quantity": "10", "unit": "cl", "name": "bière brune"},
        ],
        [
            {"order": 1, "text": "Faire fondre le cheddar dans la bière."},
            {"order": 2, "text": "Verser sur le pain grillé et le jambon."},
            {"order": 3, "text": "Passer au four pour gratiner et déposer un œuf au plat."},
        ],
    )
    assert "[Sauce] 200 g cheddar (râpé)" in text
    assert "10 cl bière brune" in text
    assert "Faire fondre le cheddar dans la bière." in text
    assert "Passer au four pour gratiner" in text


def test_image_description_input_keeps_head_and_tail_when_steps_are_long():
    steps = [
        {"text": f"Étape {i} " + ("préparation détaillée " * 8)}
        for i in range(1, 12)
    ]
    text = llm_service.image_description_input("Plat long", None, "plat", [], steps)
    assert "Étape 1 " in text
    assert " ... " in text
    assert steps[-1]["text"][-20:] in text


def test_parse_dish_inspection_handles_fences_and_enforces_clean_rule():
    raw = '```json\n{"shows_dish": false, "clean_composition": true, "description": "A bowl of steaming ramen."}\n```'
    insp = llm_service.parse_dish_inspection(raw)
    assert insp.shows_dish is False
    assert insp.clean_composition is False
    assert insp.description == "A bowl of steaming ramen."


def test_parse_video_frame_pick_converts_index_and_bounds():
    raw = '```json\n{"best_index": 3, "clean_composition": true, "description": "A golden gratin dish."}\n```'
    pick = llm_service.parse_video_frame_pick(raw, frame_count=5)
    assert pick.frame_index == 2
    assert pick.clean_composition is True
    assert pick.description == "A golden gratin dish."

    zero = llm_service.parse_video_frame_pick(
        '{"best_index": 0, "clean_composition": true, "description": "From recipe."}',
        frame_count=5,
    )
    assert zero.frame_index is None
    assert zero.clean_composition is False

    oob = llm_service.parse_video_frame_pick(
        '{"best_index": 9, "clean_composition": true, "description": "Too high."}',
        frame_count=3,
    )
    assert oob.frame_index is None
    assert oob.clean_composition is False

    bad_bool = llm_service.parse_video_frame_pick(
        '{"best_index": true, "clean_composition": true, "description": "Bool."}',
        frame_count=3,
    )
    assert bad_bool.frame_index is None
    assert bad_bool.clean_composition is False


def test_dish_frame_timestamps():
    assert video_service._dish_frame_timestamps(None) == []
    assert video_service._dish_frame_timestamps(0) == []
    short = video_service._dish_frame_timestamps(3.0, max_frames=4)
    assert 1 <= len(short) <= 4
    assert all(0.2 <= t <= 2.9 for t in short)
    standard = video_service._dish_frame_timestamps(60.0, max_frames=5)
    assert len(standard) == 5
    assert standard[0] < 5.0
    assert standard[-1] > 50.0
    assert standard == sorted(set(standard))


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
        assert body["prompt"].startswith(
            f"{image_service._STYLE_PREFIX} a rustic plate of ratatouille topped with basil, "
        )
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

    def fail_extract(*args, **kwargs):
        raise AssertionError("extract_dish_frames ne doit pas être appelé si la couverture est propre")

    async def fake_unload():
        calls.append("unload")

    def handler(request: httpx.Request) -> httpx.Response:
        calls.append("imagegen")
        body = json.loads(request.content)
        assert body["prompt"].startswith(
            f"{image_service._STYLE_PREFIX} a ceramic bowl of ratatouille topped with fresh basil, "
        )
        assert base64.b64decode(body["image_base64"]) == b"CLEAN_DISH_JPEG"
        assert "reference_base64" not in body
        assert "The dish is a ceramic bowl of ratatouille topped with fresh basil." in body["edit_prompt"]
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", fake_inspect)
    monkeypatch.setattr(video_service, "extract_dish_frames", fail_extract)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    image = asyncio.run(image_service.generate_recipe_image(
        "Ratatouille", None, "plat", [], [],
        source_image=b"CLEAN_DISH_JPEG",
        source_url="https://example.com/reel",
        source_type="video",
    ))
    assert image == b"PNG"
    assert calls == ["inspect", "unload", "imagegen"]


def test_generation_picks_clean_video_frame_when_cover_rejected(monkeypatch):
    async def fake_inspect(*args):
        return llm_service.DishImageInspection(
            shows_dish=False,
            clean_composition=False,
            description="Fallback from cover",
        )

    def fake_extract(url):
        assert url == "https://example.com/welsh"
        return [b"FRAME_0", b"FRAME_1", b"FRAME_2"]

    async def fake_pick(frames, *args):
        assert frames == [b"FRAME_0", b"FRAME_1", b"FRAME_2"]
        return llm_service.VideoFramePick(
            frame_index=1,
            clean_composition=True,
            description="Bubbling melted golden cheddar sauce over toast in a baking dish",
        )

    async def fake_unload():
        pass

    payloads = []

    def handler(request: httpx.Request) -> httpx.Response:
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", fake_inspect)
    monkeypatch.setattr(video_service, "extract_dish_frames", fake_extract)
    monkeypatch.setattr(llm_service, "pick_best_video_dish_frame", fake_pick)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Welsh", None, "plat", [], [],
        source_image=b"FACE_COVER",
        source_url="https://example.com/welsh",
        source_type="video",
    ))
    assert len(payloads) == 1
    assert base64.b64decode(payloads[0]["image_base64"]) == b"FRAME_1"
    assert payloads[0]["prompt"].startswith(
        f"{image_service._STYLE_PREFIX} Bubbling melted golden cheddar sauce over toast in a baking dish, "
    )


def test_generation_uses_video_frame_description_in_txt2img_when_not_clean(monkeypatch):
    def fake_extract(url):
        return [b"FRAME_0"]

    async def fake_pick(frames, *args):
        return llm_service.VideoFramePick(
            frame_index=0,
            clean_composition=False,
            description="Scored golden king oyster mushroom medallions on a plate",
        )

    async def fake_unload():
        pass

    payloads = []

    def handler(request: httpx.Request) -> httpx.Response:
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(video_service, "extract_dish_frames", fake_extract)
    monkeypatch.setattr(llm_service, "pick_best_video_dish_frame", fake_pick)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Coquilles Saint-Jacques végétales", None, "plat", [], [],
        source_image=None,
        source_url="https://example.com/scallops",
        source_type="video",
    ))
    assert base64.b64decode(payloads[0]["reference_base64"]) == b"FRAME_0"
    assert "image_base64" not in payloads[0]
    assert payloads[0]["prompt"].startswith(
        f"{image_service._STYLE_PREFIX} Scored golden king oyster mushroom medallions on a plate, "
    )


def test_clean_video_frame_wins_over_cluttered_cover(monkeypatch):
    async def fake_inspect(*args):
        return llm_service.DishImageInspection(True, False, "A burger next to a bottle")

    async def fake_pick(frames, *args):
        return llm_service.VideoFramePick(0, True, "A cheeseburger on a white plate")

    async def fake_unload():
        pass

    payloads = []

    def handler(request: httpx.Request) -> httpx.Response:
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "inspect_dish_image", fake_inspect)
    monkeypatch.setattr(video_service, "extract_dish_frames", lambda url: [b"FRAME_0"])
    monkeypatch.setattr(llm_service, "pick_best_video_dish_frame", fake_pick)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Burger", None, "plat", [], [], source_image=b"COVER",
        source_url="https://example.com/burger", source_type="video",
    ))
    assert base64.b64decode(payloads[0]["image_base64"]) == b"FRAME_0"
    assert "reference_base64" not in payloads[0]


@pytest.mark.parametrize("response,message", [
    (httpx.Response(503, json={"detail": "Le modèle se télécharge encore"}), "se télécharge encore"),
    (httpx.Response(502, text="<html>"), "a répondu 502"),
])
def test_imagegen_failure_is_explained(monkeypatch, response, message):
    async def fake(*args):
        return "A plate of crepes"

    real_client = httpx.AsyncClient
    monkeypatch.setattr(llm_service, "describe_dish_for_image", fake)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(lambda r: response), **kw),
    )
    with pytest.raises(RuntimeError, match=message):
        asyncio.run(image_service.generate_recipe_image("Crêpes", None, "dessert", [], []))


@pytest.mark.parametrize("extract_impl", [
    lambda url: [],
    lambda url: (_ for _ in ()).throw(RuntimeError("yt-dlp down")),
])
def test_generation_falls_back_cleanly_when_video_extraction_fails(monkeypatch, extract_impl):
    async def fake_describe(*args):
        return "Dark chocolate cream in a small glass cup"

    async def fake_unload():
        pass

    payloads = []

    def handler(request: httpx.Request) -> httpx.Response:
        payloads.append(json.loads(request.content))
        return httpx.Response(200, content=b"PNG")

    real_client = httpx.AsyncClient
    monkeypatch.setattr(video_service, "extract_dish_frames", extract_impl)
    monkeypatch.setattr(llm_service, "describe_dish_for_image", fake_describe)
    monkeypatch.setattr(llm_service, "unload_ollama_model", fake_unload)
    monkeypatch.setattr(
        image_service.httpx, "AsyncClient",
        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw),
    )
    asyncio.run(image_service.generate_recipe_image(
        "Crème au chocolat noir", None, "dessert", [], [],
        source_image=None,
        source_url="https://example.com/choc",
        source_type="video",
    ))
    assert "image_base64" not in payloads[0]
    assert payloads[0]["prompt"].startswith(
        f"{image_service._STYLE_PREFIX} Dark chocolate cream in a small glass cup, "
    )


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
    # Encombrée, la photo du vrai plat sert quand même de modèle à FLUX.2 klein ;
    # un visage ou un écran titre, jamais.
    if shows_dish:
        assert base64.b64decode(payloads[0]["reference_base64"]) == b"SELFIE_OR_CLUTTERED"
        assert "Keep exactly the same dish" in payloads[0]["edit_prompt"]
        assert "creamy mushroom risotto" in payloads[0]["edit_prompt"]
    else:
        assert "reference_base64" not in payloads[0] and "edit_prompt" not in payloads[0]
    expected_desc = desc[0].lower() + desc[1:]
    assert payloads[0]["prompt"].startswith(f"{image_service._STYLE_PREFIX} {expected_desc}, ")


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
    assert payloads[0]["prompt"].startswith(
        f"{image_service._STYLE_PREFIX} Crêpes, a dessert with farine, served on a plate"
    )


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

    async def fake_generate(title, description, category, ingredients=None, steps=None, *, source_image, strength=None, source_url=None, source_type=None, model=None):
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

    async def fake_generate(title, description, category, ingredients=None, steps=None, *, source_image=None, strength=None, source_url=None, source_type=None, model=None):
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


def test_delete_thumbnail_removes_files_and_clears_fields(monkeypatch, tmp_path):
    pytest.importorskip("fastapi")
    pytest.importorskip("aiosqlite")

    from fastapi import FastAPI
    from sqlalchemy.dialects.postgresql import JSONB
    from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
    from sqlalchemy.ext.compiler import compiles
    from sqlalchemy.pool import StaticPool

    from app.api import recipes as recipes_api
    from app.api.auth import current_user
    from app.database import Base, get_db
    from app.models.recipe import ExtractionStatus, Recipe
    from app.models.user import User

    @compiles(JSONB, "sqlite")
    def _jsonb_on_sqlite(type_, compiler, **kw):
        return "JSON"

    monkeypatch.setattr(image_service.settings, "media_dir", str(tmp_path))

    async def run():
        engine = create_async_engine(
            "sqlite+aiosqlite://", poolclass=StaticPool,
            connect_args={"check_same_thread": False},
        )
        sessions = async_sessionmaker(engine, expire_on_commit=False)

        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)

        uid = uuid.uuid4()
        r_id = uuid.uuid4()
        r_busy_id = uuid.uuid4()
        thumb_url = image_service.save_thumbnail_bytes(r_id, b"GEN_IMG", "png")
        orig_url = image_service.save_thumbnail_bytes(r_id, b"ORIG_IMG", "jpg")
        thumb_path = tmp_path / thumb_url.removeprefix("/media/")
        orig_path = tmp_path / orig_url.removeprefix("/media/")
        assert thumb_path.exists() and orig_path.exists()

        async with sessions() as db:
            user = User(id=uid, email="chef@ex.fr", display_name="Chef", password_hash="x", status="approved")
            db.add(user)
            db.add(Recipe(
                id=r_id, owner_id=uid, title="Recette illustrée",
                status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                thumbnail_url=thumb_url,
                original_thumbnail_url=orig_url,
                thumbnail_style_version=image_service.THUMBNAIL_STYLE_VERSION,
                thumbnail_error="Ancienne erreur",
            ))
            db.add(Recipe(
                id=r_busy_id, owner_id=uid, title="En cours",
                status=ExtractionStatus.done, ingredients=[], steps=[], tags=[],
                thumbnail_url="/media/busy.png",
                thumbnail_generating=True,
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
            res = await client.delete(f"/api/recipes/{r_id}/thumbnail")
            assert res.status_code == 200
            body = res.json()
            assert body["thumbnail_url"] is None
            assert body["original_thumbnail_url"] is None
            assert body["thumbnail_style_version"] is None
            assert body["thumbnail_error"] is None
            assert not thumb_path.exists()
            assert not orig_path.exists()

            busy = await client.delete(f"/api/recipes/{r_busy_id}/thumbnail")
            assert busy.status_code == 409

        await engine.dispose()

    asyncio.run(run())


def test_extract_text_recipe_triggers_thumbnail_generation_when_requested(monkeypatch):
    pytest.importorskip("fastapi")
    pytest.importorskip("aiosqlite")

    from sqlalchemy.dialects.postgresql import JSONB
    from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
    from sqlalchemy.ext.compiler import compiles
    from sqlalchemy.pool import StaticPool

    from app import database as db_mod
    from app.api import extract as extract_api
    from app.api import recipes as recipes_api
    from app.database import Base
    from app.models.recipe import ExtractionStatus, Recipe, SourceType
    from app.models.user import User
    from app.services import nutrition_auto, sharing

    @compiles(JSONB, "sqlite")
    def _jsonb_on_sqlite(type_, compiler, **kw):
        return "JSON"

    triggered: list[uuid.UUID] = []

    async def fake_extract(text, db=None, on_progress=None, owner_id=None, target_lang="fr"):
        return {
            "title": "Pâtes au citron",
            "source_type": SourceType.text,
            "ingredients": [{"name": "pâtes"}, {"name": "citron"}],
            "steps": [{"order": 1, "text": "Cuire les pâtes."}],
            "tags": [],
        }

    async def fake_apply_source_image(recipe, url, replace=False):
        return None

    async def fake_auto_share(db, recipe):
        return None

    async def fake_run_thumb(recipe_id):
        triggered.append(recipe_id)

    monkeypatch.setattr(extract_api, "extract", fake_extract)
    monkeypatch.setattr(image_service, "apply_source_image", fake_apply_source_image)
    monkeypatch.setattr(sharing, "auto_share", fake_auto_share)
    monkeypatch.setattr(nutrition_auto, "schedule", lambda *a, **kw: False)
    monkeypatch.setattr(recipes_api, "_run_thumbnail_generation", fake_run_thumb)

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
        r_without_id = uuid.uuid4()
        r_with_id = uuid.uuid4()
        async with sessions() as db:
            db.add(User(id=uid, email="chef@ex.fr", display_name="Chef", password_hash="x", status="approved"))
            db.add(Recipe(id=r_without_id, owner_id=uid, title="En attente", status=ExtractionStatus.pending, ingredients=[], steps=[], tags=[]))
            db.add(Recipe(id=r_with_id, owner_id=uid, title="En attente", status=ExtractionStatus.pending, ingredients=[], steps=[], tags=[]))
            await db.commit()

        await extract_api._run_extraction(r_without_id, "Pâtes au citron...", "fr", generate_image=False)
        await asyncio.sleep(0)
        assert triggered == []
        async with sessions() as db:
            rec_without = await db.get(Recipe, r_without_id)
            assert rec_without.thumbnail_generating is False

        await extract_api._run_extraction(r_with_id, "Pâtes au citron...", "fr", generate_image=True)
        await asyncio.sleep(0)
        assert triggered == [r_with_id]
        async with sessions() as db:
            rec_with = await db.get(Recipe, r_with_id)
            assert rec_with.thumbnail_generating is True
            assert rec_with.thumbnail_error is None

        await engine.dispose()

    asyncio.run(run())




