"""Choix du modèle qui peint les illustrations, pour toute l'installation.

Le choix fait ici prime sur IMAGE_GEN_MODEL (.env) : il est envoyé au service
imagegen avec chaque image, sans redémarrer de conteneur.
"""

import logging

import httpx
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import update
from sqlalchemy.ext.asyncio import AsyncSession

from ..config import settings
from ..database import get_db
from ..deps import current_admin, current_user
from ..models.app_setting import AppSetting
from ..models.recipe import Recipe
from ..models.user import User

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/image-model", tags=["image-model"])

_KEY = "image_model"


class ImageModel(BaseModel):
    id: str
    name: str
    size_gb: float  # à télécharger la première fois
    recommended: bool = False


# Les modèles réglés dans imagegen/app.py (_PRESETS).
MODELS = [
    ImageModel(id="black-forest-labs/FLUX.2-klein-4B", name="FLUX.2 klein", size_gb=16, recommended=True),
    ImageModel(id="stabilityai/stable-diffusion-xl-base-1.0", name="SDXL 1.0", size_gb=7),
    ImageModel(id="stabilityai/sdxl-turbo", name="SDXL Turbo", size_gb=7),
    ImageModel(id="stabilityai/sd-turbo", name="SD Turbo", size_gb=2.6),
]


class ImageModelOut(BaseModel):
    model: str | None  # None : service d'images injoignable et rien de choisi
    options: list[ImageModel]
    downloading: bool
    available: bool  # le service d'images répond
    can_change: bool


class ImageModelIn(BaseModel):
    model: str


async def chosen_image_model(db: AsyncSession) -> str | None:
    """Modèle choisi dans les réglages, ou None pour celui du .env."""
    row = await db.get(AppSetting, _KEY)
    return row.value if row else None


async def _imagegen(method: str, path: str, **kwargs) -> dict | None:
    try:
        async with httpx.AsyncClient(timeout=5) as client:
            resp = await client.request(method, f"{settings.imagegen_base_url}{path}", **kwargs)
            resp.raise_for_status()
            return resp.json()
    except Exception as e:
        logger.warning("Service d'images injoignable (%s) : %s", path, e)
        return None


async def _status(db: AsyncSession, user: User) -> ImageModelOut:
    health = await _imagegen("GET", "/health")
    model = await chosen_image_model(db) or (health or {}).get("default_model")
    options = list(MODELS)
    if model and model not in {m.id for m in MODELS}:
        # Modèle libre écrit dans le .env : affiché tel quel.
        options.append(ImageModel(id=model, name=model, size_gb=0))
    return ImageModelOut(
        model=model, options=options, available=health is not None,
        downloading=model in ((health or {}).get("downloading") or []),
        can_change=user.is_admin,
    )


@router.get("", response_model=ImageModelOut)
async def get_image_model(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    return await _status(db, user)


@router.put("", response_model=ImageModelOut)
async def set_image_model(
    data: ImageModelIn, db: AsyncSession = Depends(get_db), user: User = Depends(current_admin),
):
    before = await _status(db, user)
    if data.model not in {m.id for m in before.options}:
        raise HTTPException(400, "Modèle d'images inconnu.")
    if data.model != before.model:
        await db.merge(AppSetting(key=_KEY, value=data.model))
        # Les illustrations de l'ancien modèle redeviennent « à refaire » ;
        # rien n'est regénéré sans le demander.
        await db.execute(
            update(Recipe).where(Recipe.thumbnail_style_version.is_not(None)).values(thumbnail_style_version=0)
        )
        await db.commit()
    await _imagegen("POST", "/download", json={"model": data.model})
    return await _status(db, user)
