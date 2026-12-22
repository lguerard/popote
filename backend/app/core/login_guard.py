"""Limite des essais de mot de passe, par adresse e-mail.

Par adresse et non par IP : derriere Cloudflare Tunnel, toutes les requetes
arrivent de la meme IP, et une limite par IP bloquerait tout le foyer avec
l'attaquant. Contrepartie : quelqu'un peut faire bloquer une adresse connue,
le temps de la fenetre ; la connexion par passkey, elle, n'est pas concernee.

Un seul processus uvicorn sert l'API (backend/entrypoint.sh) : un
dictionnaire en memoire suffit, comme pour le verrou de l'assistant.
"""

import math
import time

MAX_ATTEMPTS = 10
WINDOW_SECONDS = 15 * 60
# Des adresses inventees a la chaine ne doivent pas remplir la memoire.
MAX_TRACKED = 10_000


class LoginGuard:
    def __init__(self, clock=time.monotonic):
        self._clock = clock
        self._attempts: dict[str, list[float]] = {}

    def attempt(self, email: str) -> int | None:
        """Compte un essai ; renvoie le nombre de secondes a attendre s'il est refuse.

        Compte AVANT de verifier le mot de passe : des requetes simultanees
        passeraient sinon toutes avant le premier echec enregistre.
        """
        now = self._clock()
        recent = [t for t in self._attempts.pop(email, []) if now - t < WINDOW_SECONDS]
        blocked = len(recent) >= MAX_ATTEMPTS
        if not blocked:
            recent.append(now)
        while len(self._attempts) >= MAX_TRACKED:
            self._attempts.pop(next(iter(self._attempts)))
        self._attempts[email] = recent
        return math.ceil(recent[0] + WINDOW_SECONDS - now) if blocked else None

    def success(self, email: str) -> None:
        self._attempts.pop(email, None)


guard = LoginGuard()
