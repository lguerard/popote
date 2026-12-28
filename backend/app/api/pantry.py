import uuid

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import delete
from sqlalchemy.ext.asyncio import AsyncSession

from ..database import get_db
from ..deps import current_user
from ..models.pantry import PantryItem
from ..models.user import User
from ..services.pantry import MAX_ITEMS, add_to_pantry, list_pantry

router = APIRouter(prefix="/pantry", tags=["pantry"])


class PantryItemOut(BaseModel):
    id: uuid.UUID
    name: str
    use_soon: bool = False

    model_config = {"from_attributes": True}


class PantryIn(BaseModel):
    names: list[str] = Field(..., max_length=MAX_ITEMS)


class PantryPatch(BaseModel):
    use_soon: bool


@router.get("", response_model=list[PantryItemOut])
async def get_pantry(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    return await list_pantry(db, user.id)


@router.post("", response_model=list[PantryItemOut])
async def add_items(data: PantryIn, db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    """Ajoute des ingrédients (ceux déjà présents sont ignorés) et renvoie tout le frigo."""
    await add_to_pantry(db, user.id, data.names)
    await db.commit()
    return await list_pantry(db, user.id)


async def _owned(db: AsyncSession, item_id: uuid.UUID, user: User) -> PantryItem:
    row = await db.get(PantryItem, item_id)
    if not row or row.owner_id != user.id:
        raise HTTPException(404, "Ingrédient introuvable")
    return row


@router.patch("/{item_id}", response_model=PantryItemOut)
async def update_item(
    item_id: uuid.UUID, data: PantryPatch,
    db: AsyncSession = Depends(get_db), user: User = Depends(current_user),
):
    row = await _owned(db, item_id, user)
    row.use_soon = data.use_soon
    await db.commit()
    return row


@router.delete("/{item_id}", status_code=204)
async def delete_item(
    item_id: uuid.UUID, db: AsyncSession = Depends(get_db), user: User = Depends(current_user),
):
    await db.delete(await _owned(db, item_id, user))
    await db.commit()


@router.delete("", status_code=204)
async def clear_pantry(db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    await db.execute(delete(PantryItem).where(PantryItem.owner_id == user.id))
    await db.commit()
