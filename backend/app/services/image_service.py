"""Vignette de recette : upload manuel, ou génération IA de secours.

La génération appelle le micro-service `imagegen` (voir imagegen/README.md)
plutôt que de charger torch/diffusers ici : ce sont de grosses dépendances
avec leur propre runtime CUDA, isolées dans leur propre conteneur pour ne
jamais entrer en conflit avec les roues CUDA épinglées pour Whisper dans
CE conteneur.
"""

import asyncio
import base64
import logging
import uuid
from pathlib import Path

import httpx

from ..config import settings

logger = logging.getLogger(__name__)

THUMBNAIL_SUBDIR = "recipes"


def _thumbnail_dir() -> Path:
    path = Path(settings.media_dir) / THUMBNAIL_SUBDIR
    path.mkdir(parents=True, exist_ok=True)
    return path


def save_thumbnail_bytes(recipe_id, image_bytes: bytes, ext: str) -> str:
    """Écrit l'image sur disque et retourne l'URL publique (servie par /media)."""
    # Suffixe aleatoire : un nouvel upload sur la meme recette doit avoir
    # une URL differente, sinon le navigateur garde l'ancienne image en
    # cache et l'utilisateur ne voit jamais le changement.
    filename = f"{recipe_id}-{uuid.uuid4().hex[:8]}.{ext}"
    (_thumbnail_dir() / filename).write_bytes(image_bytes)
    return f"/media/{THUMBNAIL_SUBDIR}/{filename}"


_DOWNLOAD_TYPES = {"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}
_MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024


async def download_image(url: str) -> tuple[bytes, str]:
    """(contenu, extension) d'une image distante (vignette de la source).

    Lève si ce n'est pas une image JPEG/PNG/WEBP de taille raisonnable.
    """
    headers = {"User-Agent": "Mozilla/5.0 (compatible; Popote/1.0)"}
    async with httpx.AsyncClient(timeout=20, follow_redirects=True, headers=headers) as client:
        resp = await client.get(url)
        resp.raise_for_status()
    content_type = resp.headers.get("content-type", "").split(";")[0].strip().lower()
    ext = _DOWNLOAD_TYPES.get(content_type)
    if not ext:
        raise ValueError(f"Type d'image non géré : {content_type or 'inconnu'}")
    if len(resp.content) > _MAX_DOWNLOAD_BYTES:
        raise ValueError("Image trop volumineuse")
    return resp.content, ext


async def load_source_image(recipe_id, url: str) -> tuple[bytes, str, bool]:
    """Charge la vraie photo du plat : (octets, url_locale_conservée, nouvellement_sauvée).

    Une image externe est téléchargée et stockée localement afin qu'elle ne
    puisse pas expirer (liens signés Instagram/TikTok) et reste restaurable.
    """
    prefix = f"/media/{THUMBNAIL_SUBDIR}/"
    if url.startswith(prefix):
        path = Path(settings.media_dir) / url.removeprefix("/media/")
        if not path.is_file():
            raise ValueError("L'image d'origine est introuvable sur le serveur.")
        return path.read_bytes(), url, False
    data, ext = await download_image(url)
    local_url = save_thumbnail_bytes(recipe_id, data, ext)
    return data, local_url, True


async def apply_source_image(recipe, source_url: str | None, replace: bool) -> None:
    """Met à jour l'image d'une recette après une réextraction.

    Sans ``replace``, une image importée ou générée par l'utilisateur
    (/media/…) prime sur celle de la source. Sinon l'image de la source est
    téléchargée et stockée ici : les liens d'Instagram/TikTok sont signés
    et expirent au bout de quelques jours (image cassée ensuite). Si le
    téléchargement échoue, le lien direct sert de repli.
    """
    if not source_url:
        return
    current = recipe.thumbnail_url or ""
    if current.startswith(f"/media/{THUMBNAIL_SUBDIR}/") and not replace:
        return
    try:
        data, ext = await download_image(source_url)
        recipe.thumbnail_url = save_thumbnail_bytes(recipe.id, data, ext)
    except Exception:
        logger.warning("Image de la source non téléchargeable : %s", source_url, exc_info=True)
        recipe.thumbnail_url = source_url
    if recipe.thumbnail_url != current:
        delete_local_thumbnail(current)
        old_orig = getattr(recipe, "original_thumbnail_url", None)
        if old_orig and old_orig != current and old_orig != recipe.thumbnail_url:
            delete_local_thumbnail(old_orig)
        if hasattr(recipe, "original_thumbnail_url"):
            recipe.original_thumbnail_url = None
        if hasattr(recipe, "thumbnail_style_version"):
            recipe.thumbnail_style_version = None


def copy_local_thumbnail(thumbnail_url: str | None, new_recipe_id) -> str | None:
    """Image d'une recette copiée vers un autre compte.

    Un fichier local est dupliqué : partagé, il serait supprimé chez l'un
    dès que l'autre change son image ou supprime sa recette. Une URL
    externe est simplement reprise.
    """
    if not thumbnail_url or not thumbnail_url.startswith(f"/media/{THUMBNAIL_SUBDIR}/"):
        return thumbnail_url
    source = Path(settings.media_dir) / thumbnail_url.removeprefix("/media/")
    try:
        data = source.read_bytes()
    except OSError:
        logger.warning("Image introuvable, copie sans image : %s", source)
        return None
    return save_thumbnail_bytes(new_recipe_id, data, source.suffix.lstrip(".") or "jpg")


def delete_local_thumbnail(thumbnail_url: str | None) -> None:
    """Supprime l'ancien fichier local, sans jamais toucher une URL externe.

    Une recette extraite d'une page web ou d'une vidéo a une thumbnail_url
    qui pointe vers le site source (og:image, vignette YouTube...) : ça ne
    vit pas sur ce disque et ça ne doit pas être touché.
    """
    if not thumbnail_url or not thumbnail_url.startswith(f"/media/{THUMBNAIL_SUBDIR}/"):
        return
    path = Path(settings.media_dir) / thumbnail_url.removeprefix("/media/")
    path.unlink(missing_ok=True)


# Le modele d'image comprend surtout l'anglais : garder les mots-cles de
# categorie tels quels (en francais, comme stockes en base) donnait des
# images generiques qui ignoraient completement le type de plat.
_CATEGORY_EN = {
    "petit-déjeuner": "breakfast",
    "entrée": "starter",
    "plat": "main course",
    "dessert": "dessert",
    "snack": "snack",
    "boisson": "drink",
    "sauce": "sauce",
    "apéritif": "appetizer",
    "soupe": "soup",
}

# Version courante du style d'illustration (v5 : la photo du plat, même
# encombrée, est repeinte sur consigne par FLUX.2 klein).
# L'incrémenter rend les anciennes vignettes éligibles à la réanalyse en lot.
THUMBNAIL_STYLE_VERSION = 5

# Style placé EN TÊTE pour rester dans les 77 tokens CLIP et empêcher le
# biais photoréaliste du modèle de prendre le dessus sur l'illustration peinte.
_STYLE_PREFIX = "French cookbook gouache and watercolor food illustration of"
_STYLE_SUFFIX = (
    "centered 3/4 view on a clean warm cream tabletop, "
    "delicate sepia ink outlines, hand-painted brushwork, soft natural light"
)

NEGATIVE_PROMPT = (
    "photograph, photo, photorealistic, realistic, camera, 3d render, cgi, plastic, "
    "stock photo, text, watermark, logo, hands, people, face, blurry, deformed, "
    "extra garnishes, border, frame"
)


def _lowercase_leading_article(text: str) -> str:
    for article in ("A ", "An ", "The "):
        if text.startswith(article):
            return article.lower() + text[len(article):]
    return text


def build_prompt(
    visual: str | None, title: str, category: str | None, ingredients: list[dict] | None,
) -> str:
    """Prompt final : style illustration peinte en tête + sujet concret du plat."""
    if visual:
        cleaned = _lowercase_leading_article(visual.strip().rstrip("."))
        return f"{_STYLE_PREFIX} {cleaned}, {_STYLE_SUFFIX}"
    category_en = _CATEGORY_EN.get((category or "").lower(), "dish")
    names = [
        ing["name"] for ing in (ingredients or [])[:4]
        if isinstance(ing, dict) and ing.get("name")
    ]
    subject = f"{title}, a {category_en}"
    if names:
        subject += " with " + ", ".join(names)
    return f"{_STYLE_PREFIX} {subject}, served on a plate, {_STYLE_SUFFIX}"


def _imagegen_error(resp: httpx.Response) -> str:
    """Le message d'imagegen (modèle en téléchargement…), affiché tel quel dans l'appli."""
    try:
        detail = resp.json().get("detail")
    except Exception:
        detail = None
    return detail if isinstance(detail, str) else f"Le service d'images a répondu {resp.status_code}."


def build_edit_prompt(visual: str | None, title: str) -> str:
    """Consigne pour un modèle qui repeint la photo (FLUX.2 klein).

    La photo fait foi : la description ne sert qu'à dire au modèle où est le
    plat, pour qu'il sache quoi garder et quoi effacer.
    """
    dish = _lowercase_leading_article((visual or title).strip().rstrip("."))
    return (
        "Repaint this photo as a French cookbook gouache and watercolor illustration, "
        "with visible brushwork, delicate sepia ink outlines and rich colors true to the photo. "
        "Keep exactly the same dish: same food, same shapes, colors, arrangement, portions and tableware. "
        f"The dish is {dish}. Do not add any food or garnish. "
        "Remove any text, logo, hands, people, cutlery, bottles and background objects. "
        "Plain warm cream tabletop background, soft natural light."
    )


async def generate_recipe_image(
    title: str, description: str | None, category: str | None,
    ingredients: list[dict] | None = None, steps: list | None = None,
    *, source_image: bytes | None = None, strength: float | None = None,
    source_url: str | None = None, source_type: str | None = None,
    model: str | None = None,
) -> bytes:
    """Demande une illustration propre du plat au service imagegen.

    1. Si une image source existe, le modèle de vision vérifie qu'elle montre
       réellement le plat fini. Cadrage propre : tous les modèles en partent
       (image_base64). Encombré : seul un modèle qui édite sur consigne s'en
       sert (reference_base64), les autres peignent depuis la description.
    2. Sinon, pour une recette vidéo avec URL, extrait quelques frames (début
       et fin) et laisse le modèle de vision choisir la meilleure vue du plat.
    3. En dernier recours, décrit le plat strictement à partir de la recette
       et génère une illustration propre (txt2img).
    """
    from . import llm_service, video_service

    visual = None
    use_img2img = False
    img2img_source: bytes | None = None
    # Photo du vrai plat, mais encombrée (texte, mains, décor).
    reference: bytes | None = None
    mode = "txt2img-from-recipe"

    if source_image:
        try:
            inspection = await llm_service.inspect_dish_image(
                source_image, title, description, category, ingredients, steps,
            )
            visual = inspection.description or None
            if inspection.shows_dish and inspection.clean_composition:
                use_img2img = True
                img2img_source = source_image
                mode = "img2img"
            elif inspection.shows_dish:
                reference = source_image
                mode = "txt2img-from-photo-description"
            else:
                mode = "txt2img-from-recipe"
        except Exception:
            logger.warning(
                "Inspection vision indisponible pour « %s », repli txt2img propre",
                title, exc_info=True,
            )

    # Une couverture encombrée montre déjà le plat, mais une image plus nette
    # peut se trouver dans la vidéo.
    if not use_img2img and source_type == "video" and source_url:
        frames: list[bytes] = []
        try:
            frames = await asyncio.to_thread(video_service.extract_dish_frames, source_url)
        except Exception:
            logger.warning(
                "Extraction de frames vidéo indisponible pour « %s »", title, exc_info=True,
            )
        if frames:
            try:
                pick = await llm_service.pick_best_video_dish_frame(
                    frames, title, description, category, ingredients, steps,
                )
                if pick.frame_index is not None:
                    visual = pick.description or visual
                    if pick.clean_composition:
                        img2img_source = frames[pick.frame_index]
                        use_img2img = True
                        mode = "img2img-from-video-frame"
                    else:
                        reference = reference or frames[pick.frame_index]
                        mode = "txt2img-from-video-description"
                elif not visual and pick.description:
                    visual = pick.description
            except Exception:
                logger.warning(
                    "Sélection de frame vidéo indisponible pour « %s »", title, exc_info=True,
                )

    if not visual:
        try:
            visual = await llm_service.describe_dish_for_image(
                title, description, category, ingredients, steps,
            )
        except Exception:
            logger.warning("Description visuelle du plat indisponible, prompt de secours", exc_info=True)

    prompt = build_prompt(visual, title, category, ingredients)
    logger.info("Génération d'image (%s) pour « %s » : %s", mode, title, prompt)

    if settings.image_gen_free_gpu:
        try:
            await llm_service.unload_ollama_model()
        except Exception:
            logger.warning("Impossible de libérer le GPU d'Ollama", exc_info=True)

    payload: dict = {
        "prompt": prompt,
        "negative_prompt": NEGATIVE_PROMPT,
    }
    if model:
        payload["model"] = model
    if reference and not use_img2img:
        payload["reference_base64"] = base64.b64encode(reference).decode("ascii")
    if use_img2img or reference:
        payload["edit_prompt"] = build_edit_prompt(visual, title)
    if use_img2img and img2img_source:
        payload["image_base64"] = base64.b64encode(img2img_source).decode("ascii")
        if strength is not None:
            payload["strength"] = strength

    # Aligné sur _THUMBNAIL_GENERATION_TIMEOUT_SECONDS côté appelant (recipes.py) :
    # laisser le temps au premier appel de télécharger le modèle.
    async with httpx.AsyncClient(timeout=600) as client:
        resp = await client.post(
            f"{settings.imagegen_base_url}/generate",
            json=payload,
        )
        if resp.is_error:
            raise RuntimeError(_imagegen_error(resp))
        return resp.content
