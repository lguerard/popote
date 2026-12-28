"""Contenu du frigo d'un compte : lecture et ajout, sans FastAPI."""

import uuid

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from ..models.pantry import PantryItem
from . import grocery

# Au-delà, ce n'est plus un frigo (et chaque recherche compare tout à tout).
MAX_ITEMS = 300


async def list_pantry(db: AsyncSession, owner_id: uuid.UUID) -> list[PantryItem]:
    """À consommer vite d'abord, puis par ordre alphabétique."""
    rows = (await db.execute(select(PantryItem).where(PantryItem.owner_id == owner_id))).scalars().all()
    return sorted(rows, key=lambda r: (not r.use_soon, r.name.lower()))


async def add_to_pantry(db: AsyncSession, owner_id: uuid.UUID, names: list[str]) -> list[PantryItem]:
    """Ajoute ce qui n'y est pas déjà (« Tomates » ≈ « tomate »). Ne valide pas la session."""
    rows = await list_pantry(db, owner_id)
    known = {grocery.ingredient_key(r.name) or r.name.lower() for r in rows}
    added = []
    for name in names:
        name = " ".join(name.split())[:100]
        key = grocery.ingredient_key(name) or name.lower()
        if not key or key in known or len(rows) + len(added) >= MAX_ITEMS:
            continue
        known.add(key)
        added.append(PantryItem(owner_id=owner_id, name=name, use_soon=False))
    db.add_all(added)
    return added
