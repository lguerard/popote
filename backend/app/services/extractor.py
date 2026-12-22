import asyncio
import logging
import re
import time
from typing import Awaitable, Callable

from .video_service import post_images_text, video_to_text
from .web_scraper import scrape_url
from .llm_service import extract_recipe_with_llm, reconstruct_recipe_with_llm, target_language
from .extraction_steps import error_text
from . import recipe_finder, recipe_parsing, social, translation_service
from ..models.recipe import SourceType

logger = logging.getLogger(__name__)

ProgressCallback = Callable[[str], Awaitable[None]]


async def _noop_progress(_message: str) -> None:
    pass

VIDEO_DOMAINS = re.compile(
    r"(youtube\.com|youtu\.be|tiktok\.com|instagram\.com|twitter\.com|x\.com|"
    r"dailymotion\.com|vimeo\.com|twitch\.tv|facebook\.com|reddit\.com|clips\.twitch)",
    re.IGNORECASE,
)

URL_PATTERN = re.compile(r"^https?://\S+$", re.IGNORECASE)
_URL_IN_TEXT = re.compile(r"https?://[^\s<>\"']+", re.IGNORECASE)
# « marmiton.org/recettes/… », « www.x.fr » : une adresse tapée ou copiée
# sans https:// partait au LLM comme du texte (aucune recette trouvée).
_TLDS = r"(?:com|fr|org|net|be|ch|ca|it|es|de|uk|eu|io|co|tv|me|lu|nl|pt|us|info|blog|app|gl|ly)"
_BARE_URL = re.compile(
    rf"^(?:www\.)?(?:[a-z0-9-]+\.)+{_TLDS}(?::\d+)?(?:[/?#]\S*)?$", re.IGNORECASE,
)
_BARE_URL_IN_TEXT = re.compile(
    rf"(?<![@\w.])(?:www\.)?(?:[a-z0-9-]+\.)+{_TLDS}/[^\s<>\"']*", re.IGNORECASE,
)
# Au-delà, le texte partagé est probablement la recette elle-même (copiée
# depuis une page) et l'URL qu'il contient n'est qu'une mention de source.
_SHARED_TEXT_MAX_CHARS = 400


def resolve_input(input_text: str) -> str:
    """L'URL à extraire quand l'entrée est un texte de partage qui en contient une.

    Le bouton « Partager » d'Instagram, TikTok ou d'un navigateur envoie
    souvent « Regarde cette recette ! https://… » plutôt que l'URL seule :
    traité comme du texte, le LLM ne trouvait évidemment aucune recette.
    Un texte long qui contient déjà ingrédients et étapes reste du texte.
    """
    text = input_text.strip()
    if URL_PATTERN.match(text):
        return text
    if len(text) > _SHARED_TEXT_MAX_CHARS:
        return text
    if _BARE_URL.match(text):
        return "https://" + text
    match = _URL_IN_TEXT.search(text) or _BARE_URL_IN_TEXT.search(text)
    if not match or recipe_parsing.has_full_recipe(text):
        return text
    url = match.group(0).rstrip(".,;:!?)]}»")
    return url if URL_PATTERN.match(url) else "https://" + url


MAX_BATCH_LINKS = 50


def links_in(text: str) -> list[str]:
    """Liens d'un texte collé (un par ligne, ou mélangés à du texte), dans
    l'ordre et sans doublon : l'import de plusieurs recettes d'un coup."""
    found: list[tuple[int, str]] = []
    for pattern in (_URL_IN_TEXT, _BARE_URL_IN_TEXT):
        for match in pattern.finditer(text or ""):
            # Un lien sans https:// déjà couvert par le lien complet qui le contient.
            if any(start <= match.start() < start + len(url) for start, url in found):
                continue
            found.append((match.start(), match.group(0)))
    for line in (text or "").splitlines():  # « marmiton.org » seul sur sa ligne
        bare = line.strip()
        if _BARE_URL.match(bare) and not any(bare in url for _, url in found):
            found.append(((text or "").find(bare), bare))
    links: list[str] = []
    for _, raw in sorted(found):
        url = raw.rstrip(".,;:!?)]}»")
        url = url if URL_PATTERN.match(url) else "https://" + url
        if url not in links:
            links.append(url)
    return links


def detect_source_type(input_text: str) -> SourceType:
    input_text = input_text.strip()
    if not URL_PATTERN.match(input_text):
        return SourceType.text
    if VIDEO_DOMAINS.search(input_text):
        return SourceType.video
    return SourceType.web


async def extract(
    input_text: str, db=None, on_progress: ProgressCallback | None = None, owner_id=None,
    target_lang: str = "fr",
) -> dict:
    """
    Returns dict with recipe fields + source_type + thumbnail_url.
    Raises on unrecoverable error. Pass db session (and owner_id) for
    duplicate detection. on_progress, if given, is awaited with a short
    human-readable message before each slow step.
    target_lang : langue de RÉDACTION de la recette (users.language du
    compte). Une recette lue telle quelle sur un site (données structurées)
    écrite dans l'autre langue est traduite par l'IA (in_account_language).
    Le champ "language" reste la langue d'origine de la source.
    """
    progress = on_progress or _noop_progress
    target_lang = target_language(target_lang)
    source = resolve_input(input_text)
    source_type = detect_source_type(source)
    thumbnail_url = None
    recipe_data = None
    raw_text = source
    started = time.monotonic()

    page = None
    video_failed = False
    if source_type == SourceType.video:
        await progress("Lecture des informations de la vidéo…")
        try:
            raw_text, thumbnail_url = await video_to_text(source, progress)
        except Exception as exc:
            video_failed = True
            # Instagram qui exige une connexion, post photo, tweet ou post
            # Reddit sans vidéo, vérification anti-robot de YouTube… : la
            # légende du post (lue sans compte) ou la page elle-même
            # contiennent souvent la recette.
            logger.warning("Vidéo illisible (%s), repli sur la légende/la page : %s", error_text(exc), source)
            await progress("Vidéo illisible, lecture de la légende du post…")
            caption, caption_thumb = await social.post_caption(source)
            if caption:
                raw_text, thumbnail_url = f"Légende de la publication :\n{caption}", caption_thumb
            else:
                await progress("Vidéo illisible, lecture de la page…")
                page = await _scrape(source, video_error=exc)
        else:
            if not recipe_parsing.has_full_recipe(raw_text):
                # yt-dlp a lu la vidéo mais sans la légende complète (Instagram
                # la tronque ou la cache sans connexion) : on la complète.
                caption, caption_thumb = await social.post_caption(source)
                if caption and caption[:80] not in raw_text:
                    raw_text = f"{raw_text}\n\nLégende de la publication :\n{caption}".strip()
                    thumbnail_url = thumbnail_url or caption_thumb
    elif source_type == SourceType.web:
        await progress("Chargement de la page web…")
        page = await _scrape(source)
    if page is not None:
        thumbnail_url = page.thumbnail or thumbnail_url
        raw_text = page.text
        if page.structured_recipe:
            # Recette publiée en données structurées par le site : lue telle
            # quelle, sans LLM — quelques secondes au lieu d'une ou deux
            # minutes, et rien d'inventé ni de mal recopié.
            await progress("Lecture de la recette publiée par le site…")
            recipe_data = await in_account_language(page.structured_recipe, target_lang, progress)
    if recipe_data is None and _is_photo_post(source, video_failed) and not recipe_parsing.has_full_recipe(raw_text):
        # Carrousel Instagram, mode photo TikTok : la recette est souvent
        # écrite sur les images elles-mêmes.
        await progress("Lecture du texte écrit sur les images du post…")
        slides = await asyncio.to_thread(post_images_text, source)
        if slides:
            raw_text = f"{raw_text}\n\nTexte écrit sur les images du post :\n{slides}".strip()
    if recipe_data is None and source_type != SourceType.web and recipe_finder.candidate_links(raw_text, source):
        # La description renvoie souvent à la recette complète sur le blog
        # de l'auteur : quantités exactes publiées, plutôt que devinées.
        await progress("Lecture de la recette complète liée dans la description…")
        linked = await recipe_finder.linked_recipe(raw_text, exclude=source)
        if linked:
            recipe_data, link, image = linked
            # Traduite AVANT d'ajouter la note, déjà dans la langue du compte.
            recipe_data = await in_account_language(recipe_data, target_lang, progress)
            _add_note(recipe_data, _linked_note(_domain(link), target_lang))
            thumbnail_url = thumbnail_url or image
    fetched = time.monotonic()

    used_llm = recipe_data is None
    if used_llm:
        if not raw_text.strip():
            raise ValueError("Aucun contenu exploitable n'a pu être récupéré depuis cette source.")
        await progress("Analyse de la recette par l'IA…")
        recipe_data = await extract_recipe_with_llm(raw_text, target_lang)
        if "error" in recipe_data:
            salvaged = _ingredients_only(raw_text, target_lang) if source_type != SourceType.text else None
            if salvaged:
                # L'IA n'a rien reconnu, mais le texte liste clairement des
                # ingrédients : on les garde tels quels plutôt que d'échouer.
                logger.info("IA sans recette pour %s : %d ingrédients relevés tels quels",
                            source, len(salvaged["ingredients"]))
                recipe_data = salvaged
            elif source_type != SourceType.text:
                # Un lien donne SA recette, jamais une autre : rien n'est
                # inventé ni cherché ailleurs quand il n'en contient pas.
                logger.info("Pas de recette dans %s ; texte lu : %.800s", source, raw_text)
                raise ValueError(
                    "Ce lien ne contient pas de recette détaillée (ni dans la vidéo, ni dans sa "
                    "légende ou sa page). Si elle est ailleurs (commentaire, lien en bio…), "
                    f"copiez-la et collez-la dans Popote. Popote a lu : {sources_read(raw_text)}."
                )
            else:
                # Texte sans recette (nom de plat tapé seul…) : l'IA en propose une.
                recipe_data, _ = await recipe_for_dish(raw_text, progress, target_lang)
                if "error" in recipe_data:
                    raise ValueError(
                        "Aucune recette ni aucun plat reconnaissable dans ce contenu."
                    )
        # Filet de sécurité : le texte source est parfois dans une autre
        # langue que celle demandée au modèle (sous-titres/transcription
        # auto-détectés par Whisper dans une langue différente de la
        # légende, par ex.), et un petit modèle ne suit pas toujours à la
        # lettre « rédige en français » quand son entrée ne l'est pas déjà.
        # On vérifie la langue du résultat et on corrige si besoin, plutôt
        # que de faire confiance à l'instruction seule.
        recipe_data = await in_account_language(recipe_data, target_lang, progress)
    logger.info(
        "extraction %s (%s) : récupération %.1fs, analyse %.1fs%s",
        source[:80], source_type.value, fetched - started, time.monotonic() - fetched,
        "" if used_llm else " (sans LLM)",
    )

    recipe_data["source_url"] = source if source_type != SourceType.text else None
    recipe_data["source_type"] = source_type
    recipe_data["thumbnail_url"] = recipe_data.get("thumbnail_url") or thumbnail_url

    if db and recipe_data.get("title"):
        await progress("Vérification des doublons…")
        similar = await _find_similar(recipe_data["title"], db, owner_id)
        if similar:
            recipe_data["similar_recipe_id"] = similar

    return recipe_data


_INGREDIENTS_ONLY_DESCRIPTIONS = {
    "fr": "Ingrédients relevés tels quels dans la publication ; les étapes sont à voir dans la vidéo.",
    "en": "Ingredients copied as-is from the post; the steps are shown in the video.",
}


def _linked_note(domain: str, target_lang: str = "fr") -> str:
    if target_lang == "en":
        return f"Full recipe published on {domain}."
    return f"Recette complète publiée sur {domain}."


async def in_account_language(
    recipe: dict, target_lang: str, progress: ProgressCallback = _noop_progress,
) -> dict:
    """La recette lue telle quelle sur un site, dans la langue du compte.

    Les données structurées sont reprises sans LLM tant qu'elles sont déjà
    dans la langue du compte (le cas courant : aucun appel en plus). Écrites
    dans l'autre langue (blog anglais lié par une vidéo française…), elles
    sont traduites : seuls les textes changent, quantités, ordre et
    structure restent ceux du site (translation_service.merge_translation).
    Si la traduction échoue, la recette est gardée telle quelle : juste,
    mais dans la langue du site, plutôt qu'une extraction en échec.
    """
    source_lang = translation_service.scraped_source_language(recipe, target_lang)
    if source_lang is None:
        return _with_units(recipe, target_lang)
    await progress("Traduction de la recette par l'IA…")
    content = {field: recipe.get(field) for field in translation_service.CONTENT_FIELDS}
    try:
        translated = await translation_service.translate_recipe_content(
            **content, target_lang=target_lang, source_lang=source_lang,
        )
    except Exception as exc:
        logger.warning(
            "Traduction %s → %s de la recette « %s » échouée, gardée telle quelle : %s",
            source_lang, target_lang, recipe.get("title"), error_text(exc),
        )
        return recipe
    return _with_units({**recipe, **translated}, target_lang)


def _with_units(recipe: dict, target_lang: str) -> dict:
    if target_lang != "en" or not recipe.get("ingredients"):
        return recipe
    return {**recipe, "ingredients": recipe_parsing.units_in_language(recipe["ingredients"], target_lang)}


def _ingredients_only(text: str, target_lang: str = "fr") -> dict | None:
    """Recette réduite aux ingrédients écrits dans le texte, sans IA."""
    ingredients = recipe_parsing.ingredients_from_text(text)
    if not ingredients:
        return None
    title_match = re.search(r"^Titre de la vidéo : (.+)$", text, re.MULTILINE)
    caption = _SOURCE_HEADER.split(text)[-1] if _SOURCE_HEADER.search(text) else text
    first_line = next((line for line in caption.splitlines() if line.strip()), "")
    title = recipe_parsing.clean_text(re.sub(r"#\S+", "", title_match.group(1) if title_match else first_line))
    title = title.strip(" :-–") [:120] or "Recette"
    return {
        "title": title,
        "description": _INGREDIENTS_ONLY_DESCRIPTIONS.get(target_lang, _INGREDIENTS_ONLY_DESCRIPTIONS["fr"]),
        "language": "fr",
        "category": recipe_parsing.guess_category(None, title),
        "ingredients": ingredients,
        "steps": [],
        "tags": [],
    }


_SOURCE_LABELS = {
    "Titre de la vidéo": "le titre",
    "Transcription de la vidéo": "l'audio",
    "Légende de la publication": "la légende",
    "Texte affiché à l'écran pendant la vidéo": "le texte à l'écran",
    "Texte écrit sur les images du post": "le texte des images",
}
_SOURCE_HEADER = re.compile(rf"^({'|'.join(map(re.escape, _SOURCE_LABELS))}) :", re.MULTILINE)


def sources_read(text: str) -> str:
    """Ce que Popote a pu lire, pour un message d'échec qui dit pourquoi :
    « la légende (230 caractères), l'audio (rien) »."""
    parts = _SOURCE_HEADER.split(text or "")
    if len(parts) == 1:
        size = len(text.strip()) if text else 0
        return f"le texte de la page ({size} caractères)" if size else "rien"
    found = []
    for header, body in zip(parts[1::2], parts[2::2]):
        size = len(body.strip())
        found.append(f"{_SOURCE_LABELS[header]} ({size} caractères)" if size else f"{_SOURCE_LABELS[header]} (vide)")
    return ", ".join(found)


def _is_photo_post(url: str, video_failed: bool) -> bool:
    """Post Instagram/TikTok qui peut être fait d'images : post (pas reel)
    Instagram, mode photo TikTok, ou post dont la vidéo n'a pas pu être lue."""
    if not (social.instagram_shortcode(url) or social.is_tiktok(url)):
        return False
    return video_failed or bool(re.search(r"instagram\.com/(?:[\w.]+/)?p/|tiktok\.com/.*/photo/", url, re.I))


def _domain(url: str) -> str:
    host = recipe_finder._host(url)
    return host[4:] if host.startswith("www.") else host


def _add_note(recipe: dict, note: str) -> None:
    description = recipe.get("description")
    recipe["description"] = f"{note} {description}" if description else note


async def recipe_for_dish(
    text: str, progress: ProgressCallback | None = None, target_lang: str = "fr",
) -> tuple[dict, str | None]:
    """(recette, image) pour une entrée SANS lien qui évoque un plat sans en
    donner la recette (nom de plat tapé, photo d'un plat) : l'IA en propose
    une, marquée « à vérifier ». Jamais utilisé pour un lien.
    {"error": …} si aucun plat n'est reconnaissable.
    """
    progress = progress or _noop_progress
    await progress("Pas de recette détaillée : l'IA en propose une…")
    return await reconstruct_recipe_with_llm(text, target_lang), None


async def _scrape(url: str, video_error: Exception | None = None):
    """La page, ou une erreur compréhensible (pas la trace de Chromium)."""
    try:
        return await scrape_url(url)
    except Exception as exc:
        logger.warning("Page inaccessible : %s", url, exc_info=True)
        reason = error_text(video_error or exc).splitlines()[0][:200]
        raise ValueError(f"Impossible de lire ce lien ({reason}).") from exc


async def _find_similar(title: str, db, owner_id=None) -> str | None:
    from sqlalchemy import or_, select
    from ..models.recipe import ExtractionStatus, Recipe
    words = [w for w in title.lower().split() if len(w) > 3]
    if not words:
        return None
    conditions = [Recipe.title.ilike(f"%{w}%") for w in words[:3]]
    q = (
        select(Recipe.id, Recipe.title)
        .where(or_(*conditions))
        .where(Recipe.status == ExtractionStatus.done)
        # Seulement parmi SES recettes : le lien « recette similaire » vers
        # celle d'un autre compte donnait une 404 (et révélait son existence).
        .where(Recipe.owner_id == owner_id)
        .limit(5)
    )
    rows = (await db.execute(q)).all()
    for row_id, row_title in rows:
        overlap = sum(1 for w in words if w in row_title.lower())
        if overlap >= max(2, len(words) // 2):
            return str(row_id)
    return None
