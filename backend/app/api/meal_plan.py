import uuid
from datetime import date, timedelta
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import select, func
from sqlalchemy.ext.asyncio import AsyncSession
from ..database import get_db
from ..deps import current_user
from ..models.user import User
from ..models.meal_plan import MealPlan, MealType
from ..models.recipe import ExtractionStatus, Recipe
from ..services import achievement_service, planner, translation_service
from ..services.pantry import list_pantry

router = APIRouter(prefix="/meal-plans", tags=["meal-plan"])

# Bilan et propositions : quelques semaines au plus.
MAX_SPAN = timedelta(days=31)


class MealPlanCreate(BaseModel):
    date: date
    meal_type: MealType
    recipe_id: uuid.UUID
    recipe_title: str | None = None
    recipe_thumbnail: str | None = None


class MealPlanOut(BaseModel):
    id: uuid.UUID
    date: date
    meal_type: MealType
    recipe_id: uuid.UUID
    recipe_title: str | None = None
    recipe_thumbnail: str | None = None

    model_config = {"from_attributes": True}


@router.get("", response_model=list[MealPlanOut])
async def list_meal_plans(
    date_from: date | None = None,
    date_to: date | None = None,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    q = (
        select(MealPlan)
        .where(MealPlan.owner_id == user.id)
        .order_by(MealPlan.date, MealPlan.meal_type)
    )
    if date_from:
        q = q.where(MealPlan.date >= date_from)
    if date_to:
        q = q.where(MealPlan.date <= date_to)
    plans = (await db.execute(q)).scalars().all()
    return await _display_titles(db, plans, user)


async def _display_titles(db: AsyncSession, plans: list[MealPlan], user: User) -> list:
    """Titre affiche dans la langue du compte (traduction deja en cache).

    recipe_title est une copie prise a l'ajout au planning, en francais :
    seule la reponse est traduite, jamais la ligne en base.
    """
    lang = getattr(user, "language", None)
    if lang not in translation_service.SUPPORTED_LANGUAGES or not plans:
        return plans
    ids = {p.recipe_id for p in plans}
    recipes = (await db.execute(
        select(Recipe).where(Recipe.id.in_(ids), Recipe.owner_id == user.id)
    )).scalars().all()
    titles = {}
    for recipe in recipes:
        translation = translation_service.cached_translation(recipe, lang)
        if translation and translation.get("title"):
            titles[recipe.id] = translation["title"]
    return [
        MealPlanOut.model_validate(p).model_copy(update={"recipe_title": titles[p.recipe_id]})
        if p.recipe_id in titles else p
        for p in plans
    ]


class DayNutrition(BaseModel):
    date: date
    meals: int
    # Repas dont la recette n'a pas de valeurs nutritionnelles.
    missing: int
    calories: int
    proteins: int
    carbs: int
    fat: int
    fiber: int


class AverageNutrition(BaseModel):
    calories: int
    proteins: int
    carbs: int
    fat: int
    fiber: int


class NutritionSummary(BaseModel):
    days: list[DayNutrition]
    average: AverageNutrition | None = None
    average_days: int = 0


async def _planned(db: AsyncSession, user: User, date_from: date, date_to: date) -> list[MealPlan]:
    if not timedelta(0) <= date_to - date_from <= MAX_SPAN:
        raise HTTPException(400, "Période invalide")
    return (await db.execute(
        select(MealPlan).where(MealPlan.owner_id == user.id, MealPlan.date >= date_from, MealPlan.date <= date_to)
    )).scalars().all()


@router.get("/nutrition", response_model=NutritionSummary)
async def nutrition_summary(
    date_from: date, date_to: date,
    db: AsyncSession = Depends(get_db), user: User = Depends(current_user),
):
    """Bilan par jour pour une personne : une portion de chaque repas prévu."""
    plans = await _planned(db, user, date_from, date_to)
    recipes = {r.id: r for r in (await db.execute(
        select(Recipe).where(Recipe.id.in_({p.recipe_id for p in plans}), Recipe.owner_id == user.id)
    )).scalars()}
    return planner.summarize([(p.date, planner.nutrition_of(recipes.get(p.recipe_id))) for p in plans])


class SuggestIn(BaseModel):
    date_from: date
    date_to: date
    meal_types: list[MealType] = Field([MealType.dinner], min_length=1)
    max_weekday_minutes: int | None = Field(None, ge=5, le=600)
    never_cooked: bool = False
    # Recettes déjà proposées et refusées (« une autre idée »).
    exclude: list[uuid.UUID] = Field([], max_length=500)


class SuggestionOut(BaseModel):
    date: date
    meal_type: MealType
    recipe_id: uuid.UUID
    recipe_title: str
    # Titre dans la langue du compte, pour l'affichage.
    display_title: str
    recipe_thumbnail: str | None = None
    total_time: int | None = None
    never_cooked: bool = False
    # Ingrédients communs avec le reste de la semaine.
    shares: list[str] = []
    # Ingrédients du frigo à consommer vite qu'elle utilise.
    uses_soon: list[str] = []


@router.post("/suggest", response_model=list[SuggestionOut])
async def suggest_meals(data: SuggestIn, db: AsyncSession = Depends(get_db), user: User = Depends(current_user)):
    """Propose une recette pour chaque repas libre. N'enregistre rien."""
    plans = await _planned(db, user, data.date_from, data.date_to)
    taken = {(p.date, p.meal_type) for p in plans}
    days = [data.date_from + timedelta(days=i) for i in range((data.date_to - data.date_from).days + 1)]
    slots = [(d, m.value) for d in days for m in dict.fromkeys(data.meal_types) if (d, m) not in taken]
    if not slots:
        return []
    recipes = (await db.execute(
        select(Recipe).where(Recipe.owner_id == user.id, Recipe.status == ExtractionStatus.done)
    )).scalars().all()
    # Les repas des jours voisins comptent aussi : le même plat passe derrière.
    around = {p.recipe_id for p in (await db.execute(select(MealPlan).where(
        MealPlan.owner_id == user.id,
        MealPlan.date >= data.date_from - timedelta(days=7), MealPlan.date <= data.date_to + timedelta(days=7),
    ))).scalars()}
    found = planner.suggest(
        recipes, slots,
        planned=[r for r in recipes if r.id in {p.recipe_id for p in plans}],
        pantry=[(p.name, p.use_soon) for p in await list_pantry(db, user.id)],
        max_weekday_minutes=data.max_weekday_minutes, never_cooked=data.never_cooked,
        exclude=set(data.exclude), recent=around, today=data.date_from,
    )

    def title(recipe: Recipe) -> str:
        translation = translation_service.cached_translation(recipe, user.language) if user.language != "fr" else None
        return (translation or {}).get("title") or recipe.title

    return [
        SuggestionOut(
            date=s["date"], meal_type=s["meal_type"], recipe_id=s["recipe"].id, recipe_title=s["recipe"].title,
            display_title=title(s["recipe"]), recipe_thumbnail=s["recipe"].thumbnail_url,
            total_time=planner.total_time(s["recipe"]), never_cooked=not s["recipe"].cooked_count,
            shares=s["shares"], uses_soon=s["uses_soon"],
        )
        for s in found
    ]


@router.post("", response_model=MealPlanOut, status_code=201)
async def create_meal_plan(
    data: MealPlanCreate,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    # Auto-fill recipe info if not provided
    if not data.recipe_title:
        recipe = await db.get(Recipe, data.recipe_id)
        # Une recette qui n'est pas la sienne ne renseigne rien : le repas
        # est cree tel quel plutot que de reveler un titre d'autrui.
        if recipe and recipe.owner_id == user.id:
            data = data.model_copy(update={
                "recipe_title": recipe.title,
                "recipe_thumbnail": recipe.thumbnail_url,
            })
    plan = MealPlan(**data.model_dump(), owner_id=user.id)
    db.add(plan)
    await db.commit()
    await db.refresh(plan)
    # "Semaine Complète" = 28 repas dans LA semaine du repas ajouté (lun-dim)
    week_start = data.date - timedelta(days=data.date.weekday())
    week_end = week_start + timedelta(days=6)
    week_count = (await db.execute(
        select(func.count()).select_from(MealPlan)
        .where(MealPlan.owner_id == user.id,
               MealPlan.date >= week_start, MealPlan.date <= week_end)
    )).scalar_one()
    await achievement_service.on_meal_plan_created(db, week_count)
    return plan


@router.delete("/{plan_id}", status_code=204)
async def delete_meal_plan(
    plan_id: uuid.UUID,
    db: AsyncSession = Depends(get_db),
    user: User = Depends(current_user),
):
    plan = await db.get(MealPlan, plan_id)
    if not plan or plan.owner_id != user.id:
        # 404 et non 403 : ne pas confirmer l'existence de l'entree.
        raise HTTPException(404, "Entrée introuvable")
    await db.delete(plan)
    await db.commit()
