from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession
from sqlalchemy.orm import DeclarativeBase
from .config import settings

engine = create_async_engine(settings.database_url, echo=False)
AsyncSessionLocal = async_sessionmaker(engine, expire_on_commit=False)


class Base(DeclarativeBase):
    pass


async def get_db() -> AsyncSession:
    async with AsyncSessionLocal() as session:
        yield session


# create_all() ne cree que les tables ABSENTES : il n'ajoute jamais une
# colonne a une table qui existe deja. Une instance deployee avant les
# comptes utilisateurs garderait donc des tables sans owner_id, et chaque
# requete echouerait sur une colonne inconnue. Ces instructions sont
# idempotentes et rattrapent ce cas precis, sans imposer Alembic a un
# projet qui ne l'a jamais utilise.
_MIGRATIONS = (
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS owner_id UUID"
    " REFERENCES users(id) ON DELETE CASCADE",
    "ALTER TABLE meal_plans ADD COLUMN IF NOT EXISTS owner_id UUID"
    " REFERENCES users(id) ON DELETE CASCADE",
    "CREATE INDEX IF NOT EXISTS ix_recipes_owner_id ON recipes (owner_id)",
    "CREATE INDEX IF NOT EXISTS ix_meal_plans_owner_id ON meal_plans (owner_id)",
    # Validation des inscriptions. Les comptes anterieurs sont approuves
    # d'office : ils existaient avant qu'il y ait quoi que ce soit a
    # valider, les refuser reviendrait a fermer la porte a l'occupant.
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS status VARCHAR(20)"
    " NOT NULL DEFAULT 'approved'",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS is_admin BOOLEAN"
    " NOT NULL DEFAULT false",
    "CREATE INDEX IF NOT EXISTS ix_users_status ON users (status)",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS status_changed_at"
    " TIMESTAMPTZ NOT NULL DEFAULT now()",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS progress_message TEXT",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS thumbnail_generating BOOLEAN"
    " NOT NULL DEFAULT false",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS thumbnail_error TEXT",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS original_thumbnail_url TEXT",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS thumbnail_style_version INTEGER",
    "UPDATE recipes SET thumbnail_style_version = 2"
    " WHERE original_thumbnail_url IS NOT NULL AND thumbnail_style_version IS NULL",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS reextracting BOOLEAN"
    " NOT NULL DEFAULT false",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS rating INTEGER",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS cook_again BOOLEAN",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS cooked_count INTEGER"
    " NOT NULL DEFAULT 0",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS last_cooked_at DATE",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS share_token VARCHAR(64)",
    "CREATE UNIQUE INDEX IF NOT EXISTS ix_recipes_share_token ON recipes (share_token)",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS shopping_share_token VARCHAR(64)",
    "CREATE UNIQUE INDEX IF NOT EXISTS ix_users_shopping_share_token"
    " ON users (shopping_share_token)",
    # Partage de recettes entre comptes (services/sharing.py).
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS shared_by_id UUID"
    " REFERENCES users(id) ON DELETE SET NULL",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS shared_by_name VARCHAR(100)",
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS origin_recipe_id UUID",
    "CREATE INDEX IF NOT EXISTS ix_recipes_owner_origin ON recipes (owner_id, origin_recipe_id)",
    # Langue de l'interface web. Les comptes existants restent en francais :
    # c'etait la seule langue disponible quand ils ont ete crees.
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS language VARCHAR(5)"
    " NOT NULL DEFAULT 'fr'",
    # Traductions du contenu des recettes, mises en cache pour les comptes
    # en anglais (services/translation_service.py).
    "ALTER TABLE recipes ADD COLUMN IF NOT EXISTS translations JSONB",
    # Jeton de lecture pour une autre appli (api/integrations.py).
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS api_token_hash VARCHAR(64)",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS api_token_hint VARCHAR(8)",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS api_token_created_at TIMESTAMPTZ",
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS api_token_used_at TIMESTAMPTZ",
    "CREATE UNIQUE INDEX IF NOT EXISTS ix_users_api_token_hash ON users (api_token_hash)",
    # Rayons dans l'ordre du magasin de chaque compte.
    "ALTER TABLE users ADD COLUMN IF NOT EXISTS aisle_order JSONB",
    # Un serveur sans aucun administrateur ne peut plus valider personne :
    # le compte le plus ancien le devient. Sans effet des qu'il en existe un.
    "UPDATE users SET is_admin = true WHERE id = ("
    "  SELECT id FROM users ORDER BY created_at LIMIT 1"
    ") AND NOT EXISTS (SELECT 1 FROM users WHERE is_admin)",
)


async def init_db():
    async with engine.begin() as conn:
        from . import models  # noqa
        await conn.run_sync(Base.metadata.create_all)
        for statement in _MIGRATIONS:
            await conn.execute(text(statement))
