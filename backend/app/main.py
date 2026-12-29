import logging
import os
from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from .config import settings
from .database import init_db, AsyncSessionLocal
from .api.auth import router as auth_router
from .api.passkeys import router as passkeys_router
from .api.recipes import (
    router as recipes_router, sweep_stuck_reextractions, sweep_stuck_thumbnails,
)
from .api.image_model import router as image_model_router
from .api.collections import router as collections_router
from .api.public import router as public_router
from .api.extract import router as extract_router, sweep_stuck_extractions
from .api.shopping import router as shopping_router
from .api.pantry import router as pantry_router
from .api.stats import router as stats_router
from .api.meal_plan import router as meal_plan_router
from .api.achievements import router as achievements_router
from .api.sharing import router as sharing_router
from .api.backup import router as backup_router
from .api.assistant import router as assistant_router
from .api.integrations import mealie_router, router as integrations_router
from .services.llm_service import ensure_model_available
from .services.achievement_service import init_achievements
from .services import nutrition_auto
from .services.web_scraper import close_browser


# Sans configuration, Python n'affiche que les avertissements : toutes les
# traces INFO du backend (durée de chaque étape d'extraction, source utilisée
# pour une vidéo…) disparaissaient des logs Docker. Les loggers d'uvicorn
# ont leurs propres handlers et ne sont pas dupliqués.
logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")
# Une ligne par requête HTTP sortante : du bruit.
logging.getLogger("httpx").setLevel(logging.WARNING)


# Valeurs historiques du depot et de docker-compose : elles ne doivent
# jamais servir en production.
_CLES_FAIBLES = {"changeme", "changeme-in-production", "secret", "popote"}


def _verifier_secret_key() -> None:
    """Refuse de demarrer avec une cle de signature devinable.

    Le jeton de session est signe avec SECRET_KEY. Une cle laissee a sa
    valeur par defaut, ou trop courte, laisse n'importe qui fabriquer un
    jeton valide et lire les donnees de tous les comptes. Un demarrage
    qui echoue en expliquant quoi faire vaut mieux qu'une instance
    ouverte que personne ne remarque.
    """
    cle = settings.secret_key.strip()
    if cle.lower() in _CLES_FAIBLES or len(cle) < 32:
        raise RuntimeError(
            "SECRET_KEY absente, trop courte (32 caracteres minimum) ou laissee a "
            "sa valeur par defaut : les jetons de session seraient falsifiables. "
            "Genere-en une et mets-la dans popote/.env :\n"
            "    python3 -c \"import secrets; print(secrets.token_urlsafe(48))\""
        )


@asynccontextmanager
async def lifespan(app: FastAPI):
    _verifier_secret_key()
    if settings.allow_signup:
        # Visible dans `docker compose logs backend` : une instance
        # publique laissee ouverte se remarque a chaque redemarrage.
        logging.getLogger("popote").warning(
            "ALLOW_SIGNUP=true : n'importe qui peut DEMANDER un compte. "
            "Aucune demande n'est accordee sans validation d'un "
            "administrateur, mais mets false si tu n'en attends plus."
        )
    await init_db()
    async with AsyncSessionLocal() as db:
        await init_achievements(db)
        n_interrompues = await sweep_stuck_extractions(db)
        if n_interrompues:
            logging.getLogger("popote").info(
                "%d extraction(s) laissée(s) 'processing' par un redémarrage précédent "
                "marquée(s) en échec", n_interrompues,
            )
        n_vignettes = await sweep_stuck_thumbnails(db)
        if n_vignettes:
            logging.getLogger("popote").info(
                "%d génération(s) de vignette laissée(s) en cours par un redémarrage "
                "précédent marquée(s) en échec", n_vignettes,
            )
        await sweep_stuck_reextractions(db)
    await ensure_model_available()
    # Après les balayages ci-dessus : une extraction laissée « en cours »
    # par un arrêt brutal bloquerait sinon l'analyse automatique.
    async with AsyncSessionLocal() as db:
        n_analyses = await nutrition_auto.schedule_missing(db)
    if n_analyses:
        logging.getLogger("popote").info(
            "%d recette(s) sans valeurs nutritionnelles : estimation automatique en "
            "arrière-plan (AUTO_NUTRITION=false pour la désactiver)", n_analyses,
        )
    yield
    await nutrition_auto.stop()
    await close_browser()


app = FastAPI(title="Popote", lifespan=lifespan)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

# Vignettes uploadees/generees (backend/app/services/image_service.py).
# Distinct du prefixe /api : ce sont des fichiers statiques, pas une route API.
os.makedirs(settings.media_dir, exist_ok=True)
app.mount("/media", StaticFiles(directory=settings.media_dir), name="media")

app.include_router(auth_router, prefix="/api")
app.include_router(passkeys_router, prefix="/api")
app.include_router(recipes_router, prefix="/api")
app.include_router(extract_router, prefix="/api")
app.include_router(shopping_router, prefix="/api")
app.include_router(pantry_router, prefix="/api")
app.include_router(meal_plan_router, prefix="/api")
app.include_router(achievements_router, prefix="/api")
app.include_router(collections_router, prefix="/api")
app.include_router(image_model_router, prefix="/api")
app.include_router(public_router, prefix="/api")
app.include_router(sharing_router, prefix="/api")
app.include_router(backup_router, prefix="/api")
app.include_router(assistant_router, prefix="/api")
app.include_router(stats_router, prefix="/api")
app.include_router(integrations_router, prefix="/api")
# NutriTrace lit les recettes comme chez Mealie : adresse <popote>/api/mealie
app.include_router(mealie_router, prefix="/api")


@app.get("/api/health")
async def health():
    return {"status": "ok"}
