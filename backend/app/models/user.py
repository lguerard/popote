import enum
import uuid
from datetime import datetime, timezone
from sqlalchemy import Boolean, String, DateTime
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column
from ..database import Base


class UserStatus(str, enum.Enum):
    """Etat d'une demande de compte."""

    pending = "pending"
    approved = "approved"
    rejected = "rejected"


class User(Base):
    """Compte utilisateur.

    L'e-mail sert d'identifiant de connexion : il est stocke normalise
    (minuscules, sans espaces autour) pour qu'une casse differente ne
    cree pas un second compte.
    """

    __tablename__ = "users"

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    email: Mapped[str] = mapped_column(String(320), unique=True, index=True, nullable=False)
    display_name: Mapped[str] = mapped_column(String(100), nullable=False)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False)
    # Stocke en texte plutot qu'en type ENUM Postgres : ajouter une valeur
    # a un ENUM existant demande une migration, une chaine non.
    status: Mapped[str] = mapped_column(
        String(20), nullable=False, default=UserStatus.pending.value, index=True
    )
    # Peut valider ou rejeter les demandes d'inscription. Le tout premier
    # compte l'est d'office : sans lui, personne ne pourrait approuver.
    is_admin: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    # Date de la derniere decision sur ce compte. Sert a faire disparaitre
    # les vieux refus de la liste : created_at ne conviendrait pas, un
    # compte ancien revoque aujourd'hui doit rester visible une semaine.
    status_changed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc)
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc)
    )
    # Lien public vers la liste de courses (/partage/courses/<jeton>) : le
    # reste du foyer coche les articles en magasin sans avoir de compte.
    shopping_share_token: Mapped[str | None] = mapped_column(String(64), unique=True, index=True)
    # Langue de l'interface web ("fr" ou "en"). Portee par le compte plutot
    # que par le navigateur pour suivre la personne d'un appareil a l'autre.
    language: Mapped[str] = mapped_column(String(5), nullable=False, default="fr")
    # Rayons dans l'ordre du magasin de ce compte (services/shopping_list.py) ;
    # vide : l'ordre par defaut.
    aisle_order: Mapped[list | None] = mapped_column(JSONB)
    # Jeton de lecture pour une autre appli (NutriTrace, via l'API au format
    # Mealie : voir api/integrations.py). Seule son empreinte SHA-256 est
    # gardee : une fuite de la base ne donne pas le jeton. Les 4 derniers
    # caracteres servent a le reconnaitre dans la page « Applis connectees ».
    api_token_hash: Mapped[str | None] = mapped_column(String(64), unique=True, index=True)
    api_token_hint: Mapped[str | None] = mapped_column(String(8))
    api_token_created_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    api_token_used_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
