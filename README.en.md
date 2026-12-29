# 🍳 Popote

*[Français](README.md) · English*

A self-hosted recipe manager with AI extraction from any source — YouTube,
TikTok and Instagram videos, websites, plain text, or a photo — with a
native Android app.

The app and the recipes it produces are in French.

---

## Features

### Smart extraction

- **Videos** (YouTube, TikTok, Instagram, and any site supported by yt-dlp)
  via Parakeet v3 transcription on the CPU, or Whisper `large-v3-turbo`
  for non-European languages
- **Websites** via headless Playwright (Marmiton, 750g, etc.)
- **Free text** in any language — automatically converted to French
- **Photo / OCR** — send a photo of a cookbook page or a handwritten
  card, up to 4 pages for one recipe, from the website or the Android app
- **Several links at once** (saved reels, bookmarks…): pasted in bulk,
  extracted one after another, skipping the ones already imported

### Recipe management

- Quantity scaling: ½× 1× 2× 3× or a custom value
- Sections ("For the dough", "Filling") for ingredients and steps, taken
  from websites and captions, editable by hand
- Automatic categorization (LLM)
- Filters: category, preparation time, source, favourites
- Prominent link to the source video or website
- Duplicate detection when adding
- Nutrition analysis per serving (AI), automatic: at startup for recipes
  that have none, then for each new recipe (`AUTO_NUTRITION`)
- Personal notes per recipe
- Android app: timers ring with the screen off or the app closed, with the
  countdown, pause and stop in the notification
- **Fridge**: what you have on hand, kept on the account and shared between the
  website and the app; possible recipes are ranked, those using an ingredient
  marked “use soon” first; one button adds what's missing to the shopping list,
  and ticked items go to the fridge
- Meal planner: calories and macros per day and on average, and “Fill the free
  days” (maximum time on weekdays, never-cooked recipes, shared ingredients),
  suggested before anything is added
- **My year in the kitchen**: calendar of cooked days, most cooked dishes,
  categories, and recipes added long ago but never tried
- Shopping list: put the aisles in your store's order, including for the
  household link
- The backdrop follows the recipe: flames and steam, the glow of the oven, or
  cool light for a salad; the pot takes the colour of the ingredients
- Whole meal: two recipes ready at the same time; Popote works out when to start
  each one and cooks them side by side, with shared timers
- Voice commands while cooking, on Android as on the site: “next”, “previous”,
  “repeat”, “timer”, “ingredients”
- Android widgets: the next planned meal with a “Cook” button, and the shopping
  list to tick from the home screen
- Android app: in cooking mode, steps read aloud, free timers and the volume
  keys to change step
- Android app: light theme, dark theme or the phone's; Material You colours
  (wallpaper, Android 12+), Popote orange or a colour of your choice
- **Illustrations**: the photo of the dish is repainted in watercolor, without
  text or clutter; the administrator picks the image model on the Backup page or
  in the Android settings
- **Backup**: every recipe (images, notes, reviews, history, notebooks) in a
  .zip, restorable on this server or another one (💾 on the web, Settings
  on Android)

### Cooking tools

- **Cooking mode**: full screen, a tick list to get ready, then step by step,
  for the servings you chose, screen kept on
- **Shopping list**: select several recipes → merged list
- **Meal planner**: weekly calendar (breakfast/lunch/dinner/snack)
- PDF export through the browser's print dialog

### Cooking assistant

A 💬 button on every page of the web interface (and "Ask the assistant" on
a recipe page): you talk to it in French, it answers word by word and
**acts on your data**:

- searches your recipes ("What can I cook with…?"), reads a recipe, adapts
  quantities ("Adapt this recipe for 6");
- reads and fills in the **meal planner** ("Plan my dinners for the week")
  and the **shopping list** (items, or a recipe's ingredients); each
  addition shows up as a chip in the conversation;
- suggests **ingredient substitutions** with the right proportions ("What
  can I use instead of eggs?"), from a table of proven equivalents and the
  recipe's quantity;
- finds **similar recipes** in the library (main ingredients, category,
  tags), or suggests ideas that are not in it;
- **writes a complete recipe** on request ("Make up a veggie curry for 4")
  or an adapted version ("keep the egg-free version") and saves it to the
  library, marked "assistant", quantities to be checked;
- only sees the logged-in account, and never deletes or modifies an
  existing recipe.

It runs on the **same local model** as extraction (Ollama, no extra model in
VRAM), or on Claude if `CLAUDE_API_KEY` is set. The conversation stays in
the browser (cleared on logout). On Android: 💬 button at the top of the
home screen and "Ask the assistant" on a recipe page; the conversation
lasts as long as the app session. Timeouts: see
[`DEPLOIEMENT.md`](DEPLOIEMENT.md#assistant-culinaire) (in French).

### Sharing

- **Between accounts**: send a recipe, or the whole library, to another
  account on the server (copy marked "Shared by …", "Received" filter);
  option to also send future recipes automatically
- **Public link**: a recipe, a notebook or the shopping list, no account
  needed
- **To MyFitnessPal**: link importable through "Import from the Web" (page
  with schema.org/Recipe data), or an ingredient list to paste
- **To NutriTrace**: account menu → "Connected apps". A read-only token (that
  you can revoke) and the address `https://<popote>/api/mealie`, to paste into
  NutriTrace's Mealie source: recipes that have nutrition values show up in
  its food search, 1 serving = the values Popote estimated. Popote answers in
  the Mealie API format, read-only (`backend/app/api/integrations.py`)

### Achievements

16 unlockable badges — collection, cooking, organization, discovery,
perfectionist — each with its own progress bar.

---

## Android screenshots

### Home & filters

![Home](screenshots/android/home.png)

> Recipe grid with a search bar and filters by category, time and source.
> Long press for multiple selection (shopping list).

### Recipe details

![Recipe details](screenshots/android/detail.png)

> Ingredient scaling, source link, nutrition analysis, personal notes,
> Cooking mode button.

### Cooking mode

![Cooking mode](screenshots/android/cooking.png)

> Full-screen view, step by step, screen kept on with a wake lock.

### Shopping list

![Shopping list](screenshots/android/shopping.png)

> Multi-recipe selection → merged list with checkboxes.

### Meal planner

![Planner](screenshots/android/planning.png)

> Horizontal weekly grid, quick add by searching for a recipe.

### Achievements

![Achievements](screenshots/android/achievements.png)

> Steam-style badges with individual progress, grouped by category.

### Add by URL / text

![Add](screenshots/android/add.png)

> Extraction runs in the background, with live status polling.
> Adding from a photo is on the same screen.

---

## Architecture

```text
Internet / LAN
     │
     ▼
[Cloudflare Tunnel] ──► popote.guyluron.fr
     │
     ▼
[Nginx :80]  ←── React SPA (Vite + Tailwind)
     │ /api proxy
     ▼
[FastAPI :8000]
     ├── PostgreSQL :5432   (recipes, planner, achievements)
     ├── Ollama :11434      (LLM gemma4:12b, GPU)
     ├── onnx-asr           (Parakeet transcription, CPU)
     └── faster-whisper     (fallback transcription, CUDA GPU)
```

### Tech stack

| Layer | Technology |
|---|---|
| Backend | Python 3.11, FastAPI, async SQLAlchemy, asyncpg |
| Database | PostgreSQL 16, JSONB for ingredients/steps/tags |
| Transcription | Parakeet TDT v3 (int8, CPU); faster-whisper `large-v3-turbo` (int8_float16) as fallback, CUDA (RTX 3080) |
| Scraping | yt-dlp (videos), Playwright (web) |
| LLM | Local Ollama `gemma4:12b`, **or** Claude (`claude-sonnet-5-5`, `claude-haiku-5-5` for short tasks) in its place if `CLAUDE_API_KEY` is set |
| Photos | The vision model reads the recipe directly (Gemma 4 via Ollama, or Claude), Tesseract as a fallback |
| Web frontend | React 18, Vite, Tailwind CSS, React Query |
| Android app | Kotlin, Jetpack Compose, Material 3, Retrofit, Coil |
| Infrastructure | Docker Compose, NVIDIA Container Toolkit |
| Tunnel | Cloudflare Tunnel (HTTPS without an open port) |
| CI/CD | GitHub Actions, git-cliff (auto-release) |

---

## Requirements

### Server

- NVIDIA GPU (tested on an RTX 3080, 10 GB VRAM)
- Docker + Docker Compose v2
- NVIDIA Container Toolkit
- ~20 GB of disk (Ollama, Parakeet and Whisper models)

### Android

- Android 8.0 (API 26) minimum
- Network access to the server (LAN or through Cloudflare Tunnel)

---

## Installation

### 1. Clone and configure

```bash
git clone https://github.com/lguerard/popote.git
cd popote
cp .env.example .env
# Edit .env: POSTGRES_PASSWORD, SECRET_KEY, CLAUDE_API_KEY (optional)
```

### 2. Start

```bash
docker compose up -d
```

The first start downloads `gemma4:12b` (~8 GB) — allow 10-15 min.

### 3. Open it

- Web: `http://localhost` (or your Cloudflare domain)
- Android: install the APK from the
  [GitHub Releases](https://github.com/lguerard/popote/releases)

For the full deployment with Cloudflare Tunnel and external access, see
[`DEPLOIEMENT.md`](DEPLOIEMENT.md) (in French).

---

## Environment variables

| Variable | Default | Description |
|---|---|---|
| `POSTGRES_PASSWORD` | `popote` | PostgreSQL password |
| `OLLAMA_MODEL` | `gemma4:12b` | Local LLM (text and photos) |
| `CLAUDE_API_KEY` | *(empty)* | If set, Claude **replaces** Ollama for every AI task (it is not a fallback) |
| `CLAUDE_MODEL` | `claude-sonnet-5-5` | Claude model: recipe extraction and photo reading |
| `CLAUDE_FAST_MODEL` | `claude-haiku-5-5` | Claude model for short tasks: nutrition, dish description |
| `AUTO_NUTRITION` | `true` | Estimates nutrition values by itself for recipes that have none, one at a time and never during an extraction (`false`: only the "Analyze" button) |
| `TRANSCRIPTION_ENGINE` | `parakeet` | `parakeet` (Whisper as fallback) or `whisper` for every video |
| `WHISPER_MODEL` | `large-v3-turbo` | Whisper model |
| `WHISPER_COMPUTE_TYPE` | `int8_float16` | Whisper precision on the GPU (`float16` possible) |
| `WHISPER_IDLE_UNLOAD_SECONDS` | `300` | Unloads Parakeet and the CPU Whisper model after this idle time (Whisper on GPU: after each video) |
| `WHISPER_DEVICE` | `cuda` | `cuda` or `cpu` |
| `SECRET_KEY` | `changeme` | FastAPI secret key |
| `PORT` | `80` | Exposed HTTP port |
| `POPOTE_VERSION` | `latest` | Docker image version, e.g. `v0.33.0` to pin one |

To score another Ollama model on your own recipes before switching:
`python -m app.scripts.model_eval --model <model>` in the backend container
(see [`DEPLOIEMENT.md`](DEPLOIEMENT.md), section *Évaluer un modèle*).

---

## CI/CD

Every push to `main` automatically:

1. **git-cliff** computes the next semver version from the conventional
   commits
2. Generates the changelog in French
3. Builds the signed Android APK (`versionCode` and `versionName` injected)
4. Creates an annotated git tag (`v0.x.y`)
5. Creates a GitHub Release with the APK attached
6. Publishes the Docker images to `ghcr.io/lguerard/popote-backend`,
   `popote-frontend` and `popote-imagegen`, tagged `latest` and with the version

Secrets required in **Settings → Secrets → Actions**:

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Key password |

---

## Available achievements

| Badge | Condition |
|---|---|
| 🌟 Premier Pas (First Step) | 1st recipe added |
| 📚 Collectionneur (Collector) | 10 recipes |
| 🏛️ Bibliothèque (Library) | 50 recipes |
| 👨‍🍳 Grand Chef | 100 recipes |
| 🍳 En Cuisine ! (In the Kitchen!) | 1st Cooking mode |
| ⭐ Chef Confirmé (Seasoned Chef) | Cooking mode × 10 |
| 🌟 Chef Étoilé (Starred Chef) | Cooking mode × 50 |
| 🛒 Organisé (Organized) | 1st shopping list |
| 📅 Planificateur (Planner) | 1st meal plan |
| 🏆 Semaine Complète (Full Week) | 28 meals planned |
| 🍽️ Gourmet | 5 categories explored |
| 🌍 Tour du Monde (World Tour) | 3 source languages |
| 🎬 Chasseur de Vidéos (Video Hunter) | 10 recipes from video |
| ❤️ Coup de Cœur (Crush) | 1st favourite |
| 🥗 Nutritionniste (Nutritionist) | 5 nutrition analyses |
| 📷 Photographe (Photographer) | 1st recipe by OCR |
| 📝 Carnet de Notes (Notebook) | Notes on 3 recipes |

---

## License

[MIT](LICENSE)
