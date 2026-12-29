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

`stabilityai/stable-diffusion-xl-base-1.0` par défaut (`IMAGE_GEN_MODEL`) :
SDXL 1.0 complet avec scheduler DPM++ 2M Karras (24 pas, guidance `7.5`,
768 px, prompt négatif actif). `enable_model_cpu_offload()` et
`enable_vae_tiling()` sont activés sur GPU pour garder le pic de VRAM
confortablement sous 10 Go (~5,5 Go), avec un premier téléchargement d'environ
6,9 Go dans le volume `imagegen_models`.

Les modèles « turbo » (`stabilityai/sdxl-turbo`, `stabilityai/sd-turbo`)
restent sélectionnables via `IMAGE_GEN_MODEL` pour les machines limitées ou
sans GPU, mais leurs 4 pas sans guidance ignorent le prompt négatif et suivent
moins fidèlement les consignes de style et de plats.

Tout modèle diffusers texte→image fonctionne (`IMAGE_GEN_MODEL`, par
exemple un SDXL photoréaliste). Les modèles connus ont leurs réglages (pas,
guidance, taille, force img2img) dans `_PRESETS` ; pour les autres, 25 pas,
guidance `7.0`, 768 px, strength `0.58`, surchargeables via `IMAGE_GEN_STEPS`,
`IMAGE_GEN_GUIDANCE`, `IMAGE_GEN_SIZE`, `IMAGE_GEN_STRENGTH`.

## Le prompt et l'image de départ

Le backend ne transmet pas le titre brut : le LLM (Ollama ou Claude)
décrit d'abord en anglais, en une courte phrase concrète (14 à 24 mots, sans
garnitures inventées), l'aspect physique du plat fini à partir de tous les
ingrédients (quantités et notes) et des étapes. Le backend place ensuite le
style illustration gouache / aquarelle en tête du prompt pour rester dans la
limite de 77 tokens de CLIP et renforcer le rendu carnet de recettes.

Le backend envoie aussi la **vraie photo du plat** (`image_base64`) pour
travailler en mode **image-à-image** (`AutoPipelineForImage2Image`), avec
une force de transformation réglable via `IMAGE_GEN_STRENGTH` (défaut :
`0.58` pour SDXL 1.0, `0.65` pour les modèles turbo, bornée entre `0.05` et
`0.95`). Pour les modèles turbo uniquement, le nombre de pas est compensé
automatiquement afin de conserver leurs pas effectifs.

## Gestion de la VRAM

Le modèle n'est chargé qu'à la demande et libéré immédiatement après
chaque génération (`app.py:_generate_sync`) plutôt que gardé résident en
permanence comme le fait Ollama (`OLLAMA_KEEP_ALIVE=24h`) : sur un GPU de
10 Go déjà occupé aux trois quarts par le modèle Ollama, garder aussi ce
modèle résident dépasserait le budget disponible. En échange, chaque
génération ajoute quelques secondes de chargement — acceptable pour une
action ponctuelle (créer/éditer une recette), pas pour un usage répété.

Le modèle Ollama occupant presque tout le GPU, le backend le décharge
juste avant de demander une image (`IMAGE_GEN_FREE_GPU=true`, par défaut) ;
Ollama le recharge tout seul à la prochaine extraction, en quelques
secondes. Si le chargement GPU échoue quand même (VRAM insuffisante,
pilote absent...), repli automatique sur CPU (beaucoup plus lent, mais
fonctionnel).

## API

- `POST /generate` `{"prompt": "...", "negative_prompt": "...", "image_base64": "...", "strength": 0.62}` → image
  PNG en réponse brute. (`image_base64` et `strength` optionnels : sans
  image, repli texte→image.)
- `GET /health` → modèle, pas, guidance, taille, support img2img, strength et disponibilité de CUDA.

## Non testé en conditions réelles

Écrit et relu depuis un environnement sans GPU ni Docker disponible pour
un build réel — la version torch/CUDA (`torch==2.4.1+cu121`) est un choix
raisonnable mais pas vérifié sur votre matériel. Après
`docker compose build imagegen`, si le build ou le premier appel échoue,
regarder en priorité :
- `docker compose logs imagegen` pour une erreur CUDA/driver ;
- la compatibilité de votre pilote NVIDIA avec CUDA 12.1 (`nvidia-smi` en
  haut à droite indique la version CUDA maximale supportée) ;
- si besoin, changer `+cu121` dans `imagegen/requirements.txt` pour la
  version correspondant à votre pilote.
