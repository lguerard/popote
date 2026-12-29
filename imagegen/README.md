# imagegen

Petit service HTTP autonome qui génère une image à partir d'un prompt
texte, en local, sur le GPU du serveur. Utilisé par le backend comme
vignette de secours quand une recette n'a pas de photo (voir
`backend/app/services/image_service.py` et `POST /api/recipes/{id}/thumbnail/generate`).

## Pourquoi un conteneur à part

Torch + diffusers sont de grosses dépendances avec leur propre runtime CUDA
embarqué dans la roue pip elle-même. Le backend utilise déjà des roues
CUDA épinglées précisément pour ctranslate2/Whisper (`nvidia-cublas-cu12`,
`nvidia-cudnn-cu12`) — les installer dans le même environnement Python que
torch risquerait un conflit de versions. Un conteneur séparé isole
complètement les deux, comme `ollama` est déjà son propre conteneur.

## Modèle

`black-forest-labs/FLUX.2-klein-4B` par défaut (`IMAGE_GEN_MODEL`), sous
licence Apache 2.0 et téléchargeable sans compte. Il **repeint une photo sur
consigne** : on lui donne la photo du plat et « garde exactement ce plat,
enlève le texte, les mains et le décor ». 4 pas, 768 px.

L'image-à-image de SDXL, utilisée avant, floute la photo puis réinvente les
détails : des œufs pochés devenaient des œufs au plat. Et une couverture avec
du texte incrusté ne lui était jamais montrée.

SDXL 1.0 (`stabilityai/stable-diffusion-xl-base-1.0`) et les modèles
« turbo » (`stabilityai/sdxl-turbo`, `stabilityai/sd-turbo`) restent
utilisables, comme tout modèle diffusers texte→image. Leurs réglages sont dans
`_PRESETS` (à défaut 25 pas, guidance `7.0`, 768 px, strength `0.58`),
surchargeables par `IMAGE_GEN_STEPS`, `IMAGE_GEN_GUIDANCE`, `IMAGE_GEN_SIZE` et
`IMAGE_GEN_STRENGTH` (sans effet sur FLUX.2 klein).

Le modèle se choisit aussi dans Popote, page « Sauvegarde » du site ou réglages
de l'appli Android (administrateur seulement). Ce choix prime sur
`IMAGE_GEN_MODEL`, et les surcharges `IMAGE_GEN_STEPS`… ne valent que pour le
modèle du `.env`.

Le modèle (16 Go) se télécharge au démarrage du conteneur, dans le volume
`imagegen_models`. D'ici là, `POST /generate` répond 503 avec un message clair.

## Ce que le backend envoie

| Situation | Champs envoyés | FLUX.2 klein | Autres modèles |
|---|---|---|---|
| Photo du plat bien cadrée | `image_base64`, `edit_prompt` | repeint la photo | image-à-image |
| Photo du plat encombrée (texte, mains, décor) | `reference_base64`, `edit_prompt` | repeint et nettoie la photo | peignent depuis `prompt` |
| Pas de photo du plat | `prompt` seul | peint depuis `prompt` | peignent depuis `prompt` |

C'est le modèle de vision (Ollama ou Claude) qui trie les photos et décrit le
plat en anglais ; pour une recette vidéo, il choisit aussi la meilleure image
de la vidéo.

## Gestion de la VRAM

Rien n'est gardé en mémoire entre deux images : le GPU est partagé avec Ollama,
que le backend décharge juste avant (`IMAGE_GEN_FREE_GPU=true`, par défaut) et
qui se recharge tout seul ensuite.

FLUX.2 klein demande environ 13 Go en un bloc. Ses deux moitiés sont donc
chargées l'une après l'autre : l'encodeur de texte (6,4 Go, sans ses dernières
couches que le modèle n'utilise pas), puis le modèle d'image (7,8 Go). Si la
VRAM manque quand même, l'encodeur passe sur le CPU et le modèle d'image est
chargé couche par couche : plus lent, mais l'image sort.

## API

- `POST /generate` `{"model": "...", "prompt": "...", "negative_prompt": "...", "image_base64": "...", "reference_base64": "...", "edit_prompt": "...", "strength": 0.58}`
  → image PNG en réponse brute. Seul `prompt` est obligatoire.
- `POST /download` `{"model": "..."}` → télécharge un modèle en arrière-plan.
- `GET /health` → modèle, pas, guidance, taille, support img2img, strength et disponibilité de CUDA.

## Ce qui a été testé

Le service a été essayé avec FLUX.2 klein et de vraies photos, mais **sur CPU** :
la mémoire et la durée sur GPU ne sont pas mesurées. Si la première image
échoue, regarder `docker compose logs imagegen`. La roue `torch` embarque CUDA
12.6 : il faut un pilote NVIDIA 525 ou plus récent (`nvidia-smi`).
