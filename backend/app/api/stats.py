"""« Mon année en cuisine » : ce qui a été cuisiné, d'après le journal."""

import uuid
from collections import Counter, defaultdict
from datetime import date, datetime, timedelta, timezone

from fastapi import APIRouter, Depends, Query
from pydantic import BaseModel
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from ..deps import current_user
from ..database import get_db
from ..models.cook_log import CookLog
from ..models.recipe import ExtractionStatus, Recipe
from ..models.user import User
from ..services import translation_service

router = APIRouter(prefix="/stats", tags=["stats"])

TOP = 5
FORGOTTEN_AFTER = timedelta(days=182)
FORGOTTEN_SHOWN = 12


class DayOut(BaseModel):
    date: date
    count: int
    titles: list[str]


class RecipeLine(BaseModel):
    recipe_id: uuid.UUID
    # Titre dans la langue du compte.
    title: str
    thumbnail_url: str | None = None
    rating: int | None = None
    count: int = 0
    added_on: date | None = None


class CategoryOut(BaseModel):
    category: str | None
    count: int


class YearOut(BaseModel):
    year: int
    # Années qui ont au moins un plat, plus celle demandée.
    years: list[int]
    dishes: int
    recipes: int
    # Recettes cuisinées pour la première fois cette année-là.
    discovered: int
    average_rating: float | None = None
    days: list[DayOut]
    top: list[RecipeLine]
    categories: list[CategoryOut]
    # Ajoutées il y a plus de six mois, jamais cuisinées (toutes années).
    forgotten: list[RecipeLine]
    forgotten_total: int


@router.get("/year", response_model=YearOut)
async def my_year(
    year: int = Query(ge=2000, le=2100),
    db: AsyncSession = Depends(get_db), user: User = Depends(current_user),
):
    rows = (await db.execute(
        select(CookLog, Recipe).join(Recipe, Recipe.id == CookLog.recipe_id)
        .where(CookLog.owner_id == user.id).order_by(CookLog.cooked_on, CookLog.created_at)
    )).all()

    def line(recipe: Recipe, count: int = 0) -> RecipeLine:
        return RecipeLine(recipe_id=recipe.id, title=title(recipe), thumbnail_url=recipe.thumbnail_url,
                          rating=recipe.rating, count=count, added_on=recipe.created_at.date())

    def title(recipe: Recipe) -> str:
        translation = translation_service.cached_translation(recipe, user.language) if user.language != "fr" else None
        return (translation or {}).get("title") or recipe.title

    recipes, first, counts, categories, ratings = {}, {}, Counter(), Counter(), []
    days: dict[date, list[str]] = defaultdict(list)
    for log, recipe in rows:
        first.setdefault(recipe.id, log.cooked_on.year)
        if log.cooked_on.year != year:
            continue
        recipes[recipe.id] = recipe
        counts[recipe.id] += 1
        categories[recipe.category] += 1
        days[log.cooked_on].append(title(recipe))
        if log.rating:
            ratings.append(log.rating)

    forgotten = (
        Recipe.owner_id == user.id, Recipe.status == ExtractionStatus.done, Recipe.cooked_count == 0,
        Recipe.created_at < datetime.now(timezone.utc) - FORGOTTEN_AFTER,
    )
    old = (await db.execute(select(Recipe).where(*forgotten).order_by(Recipe.created_at).limit(FORGOTTEN_SHOWN))).scalars()

    return YearOut(
        year=year, years=sorted({log.cooked_on.year for log, _ in rows} | {year}, reverse=True),
        dishes=sum(counts.values()), recipes=len(recipes), discovered=sum(first[i] == year for i in recipes),
        average_rating=round(sum(ratings) / len(ratings), 1) if ratings else None,
        days=[DayOut(date=d, count=len(t), titles=t) for d, t in days.items()],
        # À égalité : la mieux notée, puis l'ordre alphabétique.
        top=[line(recipes[i], n) for i, n in sorted(
            counts.items(), key=lambda c: (-c[1], -(recipes[c[0]].rating or 0), recipes[c[0]].title.lower()))[:TOP]],
        categories=[CategoryOut(category=c, count=n) for c, n in sorted(categories.items(), key=lambda c: (-c[1], c[0] or "~"))],
        forgotten=[line(r) for r in old],
        forgotten_total=await db.scalar(select(func.count()).select_from(Recipe).where(*forgotten)),
    )
