"""Micro-service de génération d'image, isolé du backend.

Torch + diffusers sont de grosses dépendances avec leur propre runtime CUDA
embarqué : les garder dans un conteneur à part évite tout conflit avec les
roues nvidia-cublas/nvidia-cudnn épinglées pour ctranslate2 (Whisper) côté
backend. Le modèle n'est chargé qu'à la demande puis libéré immédiatement
après chaque génération (voir _generate_sync) : sur un GPU de 10 Go déjà en
grande partie occupé par le modèle Ollama gardé en mémoire 24h, le garder
résident en permanence dépasserait le budget VRAM disponible.
"""

import asyncio
import base64
import gc
import io
import logging
import math
import os
import threading

import torch
from diffusers import (
    AutoPipelineForImage2Image,
    AutoPipelineForText2Image,
    DiffusionPipeline,
    DPMSolverMultistepScheduler,
    Flux2KleinPipeline,
)
from fastapi import FastAPI, HTTPException
from fastapi.responses import Response
from PIL import Image, ImageOps
from pydantic import BaseModel

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("imagegen")

MODEL_ID = os.environ.get("IMAGE_GEN_MODEL") or "black-forest-labs/FLUX.2-klein-4B"
REQUESTED_DEVICE = os.environ.get("IMAGE_GEN_DEVICE", "cuda")

# FLUX.2 klein REPEINT une photo sur consigne (« garde ce plat, enlève le
# texte ») au lieu de la flouter puis d'inventer les détails comme le fait
# l'image-à-image de SDXL : c'est lui qui rend un plat reconnaissable.
EDITS_PHOTOS = "flux.2-klein" in MODEL_ID.lower()

# Réglages propres à chaque modèle. Les modèles « turbo » sont distillés
# pour quelques pas SANS guidance (guidance_scale=0, le prompt négatif est
# alors ignoré) : une config classique (24 pas, guidance 7.5) les fait sortir
# de leur plage d'entraînement. SDXL 1.0 et les autres modèles classiques
# veulent l'inverse. Surchargeables par IMAGE_GEN_STEPS / _GUIDANCE / _SIZE / _STRENGTH.
_PRESETS = {
    "black-forest-labs/FLUX.2-klein-4B": {"steps": 4, "guidance": 1.0, "size": 768, "strength": 0.0},
    "stabilityai/sd-turbo": {"steps": 4, "guidance": 0.0, "size": 512, "strength": 0.65},
    "stabilityai/sdxl-turbo": {"steps": 4, "guidance": 0.0, "size": 512, "strength": 0.65},
    "stabilityai/stable-diffusion-xl-base-1.0": {"steps": 24, "guidance": 7.5, "size": 768, "strength": 0.58},
}
_DEFAULT_PRESET = {"steps": 25, "guidance": 7.0, "size": 768, "strength": 0.58}


def _setting(name: str, default, cast):
    raw = os.environ.get(f"IMAGE_GEN_{name.upper()}", "").strip()
    return cast(raw) if raw else default


PRESET = _PRESETS.get(MODEL_ID, _DEFAULT_PRESET)
STEPS = _setting("steps", PRESET["steps"], int)
GUIDANCE = _setting("guidance", PRESET["guidance"], float)
SIZE = _setting("size", PRESET["size"], int)
IMG2IMG_STRENGTH = _setting("strength", PRESET["strength"], float)

app = FastAPI(title="Popote Image Generator")


class GenerateRequest(BaseModel):
    prompt: str
    negative_prompt: str | None = None
    width: int | None = None
    height: int | None = None
    # Photo propre du plat : tous les modèles en partent.
    image_base64: str | None = None
    # Photo du plat encombrée (texte, mains, bouteilles) : seul un modèle qui
    # édite sur consigne sait s'en servir, les autres peignent depuis `prompt`.
    reference_base64: str | None = None
    # Consigne d'édition, pour ces mêmes modèles.
    edit_prompt: str | None = None
    strength: float | None = None


def _open_photo(image_base64: str) -> Image.Image:
    img = Image.open(io.BytesIO(base64.b64decode(image_base64)))
    return ImageOps.exif_transpose(img).convert("RGB")


def _decode_init_image(image_base64: str, width: int, height: int) -> Image.Image:
    return ImageOps.fit(_open_photo(image_base64), (width, height), method=Image.Resampling.LANCZOS)


def _load_pipeline(device: str, *, img2img: bool = False):
    dtype = torch.float16 if device == "cuda" else torch.float32
    kwargs = {"torch_dtype": dtype, "use_safetensors": True}
    if device == "cuda":
        kwargs["variant"] = "fp16"
    cls = AutoPipelineForImage2Image if img2img else AutoPipelineForText2Image
    try:
        pipe = cls.from_pretrained(MODEL_ID, **kwargs)
    except ValueError:
        if "variant" not in kwargs:
            raise
        kwargs.pop("variant")
        pipe = cls.from_pretrained(MODEL_ID, **kwargs)
    if GUIDANCE > 1.0:
        try:
            pipe.scheduler = DPMSolverMultistepScheduler.from_config(
                pipe.scheduler.config, use_karras_sigmas=True,
            )
        except Exception:
            logger.warning("Scheduler DPM++ 2M Karras indisponible, conservation du scheduler par défaut.", exc_info=True)
    if device == "cuda":
        # Offload module par module CPU/GPU : garde le pic VRAM (~5,5 Go)
        # largement sous les 10 Go de la carte pour SDXL 1.0.
        pipe.enable_model_cpu_offload()
        if hasattr(pipe, "enable_vae_tiling"):
            pipe.enable_vae_tiling()
    else:
        pipe = pipe.to(device)
    return pipe


def _png(image: Image.Image) -> bytes:
    buf = io.BytesIO()
    image.save(buf, format="PNG")
    return buf.getvalue()


def _free_gpu() -> None:
    gc.collect()
    if torch.cuda.is_available():
        torch.cuda.empty_cache()


# Couches de l'encodeur de texte lues par FLUX.2 klein : la dernière est la
# 27e sur 36, inutile de charger les suivantes sur le GPU (2 Go de moins).
_KLEIN_TEXT_LAYERS = 28


def _encode_klein_prompt(prompt: str, device: str) -> torch.Tensor:
    pipe = Flux2KleinPipeline.from_pretrained(
        MODEL_ID, transformer=None, vae=None, torch_dtype=torch.bfloat16,
    )
    encoder = pipe.text_encoder.model
    encoder.layers = encoder.layers[:_KLEIN_TEXT_LAYERS]
    encoder.config.num_hidden_layers = len(encoder.layers)
    pipe.text_encoder.to(device)
    with torch.no_grad():
        embeds, _ = pipe.encode_prompt(prompt, device=device)
    return embeds.cpu()


def _generate_klein(req: GenerateRequest, device: str) -> Image.Image:
    """Encodeur de texte puis modèle d'image, l'un APRÈS l'autre.

    Chacun pèse environ 8 Go : les charger à tour de rôle tient sur un GPU de
    10 Go, et dans la mémoire vive d'un petit serveur.
    """
    width, height = req.width or SIZE, req.height or SIZE
    photo = req.image_base64 or req.reference_base64
    prompt = (req.edit_prompt if photo else None) or req.prompt
    # La consigne est prête avant de charger quoi que ce soit : une photo
    # illisible échoue tout de suite.
    image = _decode_init_image(photo, width, height) if photo else None

    try:
        embeds = _encode_klein_prompt(prompt, device)
    except torch.cuda.OutOfMemoryError:
        logger.warning("Encodeur de texte trop gros pour la VRAM libre — encodage sur CPU.")
        embeds = None
    if embeds is None:
        _free_gpu()
        embeds = _encode_klein_prompt(prompt, "cpu")
    _free_gpu()

    def paint(low_vram: bool) -> Image.Image:
        pipe = Flux2KleinPipeline.from_pretrained(
            MODEL_ID, text_encoder=None, tokenizer=None, torch_dtype=torch.bfloat16,
        )
        if low_vram:
            pipe.enable_sequential_cpu_offload()
        else:
            pipe.to(device)
        return pipe(
            image=image, prompt_embeds=embeds.to(device), width=width, height=height,
            num_inference_steps=STEPS, guidance_scale=GUIDANCE,
        ).images[0]

    try:
        result = paint(low_vram=False)
    except torch.cuda.OutOfMemoryError:
        logger.warning("VRAM insuffisante pour le modèle entier — couche par couche (plus lent).")
        result = None
    if result is None:
        _free_gpu()
        result = paint(low_vram=True)
    logger.info("Image %s sur %s (%s, %d pas)", "repeinte" if photo else "peinte", device, MODEL_ID, STEPS)
    return result


def _generate_sync(req: GenerateRequest) -> bytes:
    device = REQUESTED_DEVICE if (REQUESTED_DEVICE != "cuda" or torch.cuda.is_available()) else "cpu"
    if device != REQUESTED_DEVICE:
        logger.warning("CUDA demandé mais indisponible — bascule sur CPU (très lent).")

    if EDITS_PHOTOS:
        try:
            return _png(_generate_klein(req, device))
        finally:
            _free_gpu()

    width = req.width or SIZE
    height = req.height or SIZE
    use_img2img = bool(req.image_base64)
    init_image = _decode_init_image(req.image_base64, width, height) if use_img2img else None

    try:
        pipe = _load_pipeline(device, img2img=use_img2img)
    except Exception:
        if device != "cuda":
            raise
        # VRAM déjà prise par Ollama, driver absent du conteneur, etc. :
        # repli CPU plutôt que de faire échouer toute la génération.
        logger.exception("Échec du chargement du modèle sur GPU — repli sur CPU.")
        device = "cpu"
        pipe = _load_pipeline(device, img2img=use_img2img)

    try:
        neg = req.negative_prompt if GUIDANCE > 1 else None
        if use_img2img:
            strength = max(0.05, min(0.95, req.strength if req.strength is not None else IMG2IMG_STRENGTH))
            # Pour les modèles turbo distillés (<= 8 pas ou sans guidance),
            # on compense int(steps * strength) afin de conserver leurs pas
            # effectifs. Pour SDXL 1.0 classique, diffusers exécute
            # naturellement int(STEPS * strength) pas de débruitage.
            if STEPS <= 8 or GUIDANCE <= 1.0:
                steps = max(STEPS, math.ceil(STEPS / strength))
            else:
                steps = STEPS
            image = pipe(
                prompt=req.prompt,
                image=init_image,
                strength=strength,
                negative_prompt=neg,
                num_inference_steps=steps,
                guidance_scale=GUIDANCE,
            ).images[0]
            logger.info("Image générée (img2img, strength=%.2f) sur %s (%s, %d pas)", strength, device, MODEL_ID, steps)
        else:
            image = pipe(
                prompt=req.prompt,
                negative_prompt=neg,
                num_inference_steps=STEPS,
                guidance_scale=GUIDANCE,
                width=width,
                height=height,
            ).images[0]
            logger.info("Image générée sur %s (%s, %d pas)", device, MODEL_ID, STEPS)
    finally:
        # Jamais gardé entre deux images : rendu tout de suite au GPU
        # partagé (Ollama, Whisper, autres services), rechargé à la demande.
        del pipe
        _free_gpu()

    return _png(image)


# Une génération à la fois : deux pipelines chargés en même temps ne
# tiennent pas sur 10 Go et feraient échouer les deux (repli CPU très lent).
_generation_lock = asyncio.Lock()

# Le modèle (16 Go pour FLUX.2 klein) se télécharge au démarrage et non à la
# première image : elle dépassait sinon le délai du backend et échouait.
_download_running = threading.Event()


def _download_model() -> None:
    try:
        logger.info("Vérification du modèle %s (téléchargé au premier démarrage)", MODEL_ID)
        kwargs = {} if EDITS_PHOTOS or REQUESTED_DEVICE != "cuda" else {"variant": "fp16"}
        try:
            DiffusionPipeline.download(MODEL_ID, use_safetensors=True, **kwargs)
        except ValueError:
            DiffusionPipeline.download(MODEL_ID, use_safetensors=True)
        logger.info("Modèle %s prêt", MODEL_ID)
    except Exception:
        # La première génération réessaiera et dira ce qui ne va pas.
        logger.warning("Modèle non téléchargé au démarrage", exc_info=True)
    finally:
        _download_running.clear()


@app.on_event("startup")
def _start_download() -> None:
    _download_running.set()
    threading.Thread(target=_download_model, daemon=True).start()


@app.post("/generate")
async def generate(req: GenerateRequest):
    if _download_running.is_set():
        raise HTTPException(
            503, "Le modèle d'images se télécharge encore (plusieurs Go) : réessayez dans quelques minutes.",
        )
    try:
        async with _generation_lock:
            image_bytes = await asyncio.to_thread(_generate_sync, req)
    except Exception as e:
        logger.exception("Échec de la génération d'image")
        raise HTTPException(500, f"Échec de la génération d'image : {e}")
    return Response(content=image_bytes, media_type="image/png")


@app.get("/health")
async def health():
    return {
        "status": "ok", "model": MODEL_ID, "steps": STEPS, "guidance": GUIDANCE,
        "size": SIZE, "img2img": True, "strength": IMG2IMG_STRENGTH,
        "edits_photos": EDITS_PHOTOS, "downloading": _download_running.is_set(),
        "cuda_available": torch.cuda.is_available(),
    }
