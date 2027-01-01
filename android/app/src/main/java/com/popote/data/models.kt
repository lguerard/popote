package com.popote.data

data class Recipe(
    val id: String,
    val title: String,
    val description: String?,
    val source_url: String?,
    val source_type: String,
    val language: String?,
    val category: String?,
    val servings: Int?,
    val prep_time: Int?,
    val cook_time: Int?,
    val ingredients: List<Ingredient>,
    val steps: List<Step>,
    val tags: List<String>,
    val thumbnail_url: String?,
    val status: String,
    val error_msg: String?,
    val progress_message: String? = null,
    val is_favorite: Boolean = false,
    val notes: String? = null,
    val nutrition: Nutrition? = null,
    val similar_recipe_id: String? = null,
    val created_at: String,
    val updated_at: String,
    // Champs ajoutés côté serveur : nullables car Gson ne passe pas par le
    // constructeur (une valeur absente du JSON reste null, jamais la valeur
    // par défaut Kotlin).
    val rating: Int? = null,
    val cook_again: Boolean? = null,
    val cooked_count: Int = 0,
    val last_cooked_at: String? = null,
    val share_token: String? = null,
    val reextracting: Boolean = false,
    val thumbnail_generating: Boolean = false,
    val thumbnail_error: String? = null,
    val original_thumbnail_url: String? = null,
    val thumbnail_style_version: Int? = null,
    // Recette reçue d'un autre compte : son nom, pour le badge.
    val shared_by_name: String? = null,
    // Contenu traduit dans la langue du compte, pour l'affichage seulement
    // (voir affichee()) ; absent quand la recette est déjà dans cette langue.
    val translation: RecipeTranslation? = null,
    val translation_pending: Boolean = false,
) {
    val totalTime get() = (prep_time ?: 0) + (cook_time ?: 0)

    /**
     * La recette telle qu'elle s'affiche : traduite si le serveur a fourni une
     * traduction. Jamais pour le formulaire de modification ni pour ce qui
     * repart au serveur : la traduction remplacerait l'original.
     */
    fun affichee(): Recipe {
        val t = translation ?: return this
        return copy(
            title = t.title ?: title,
            description = t.description ?: description,
            ingredients = t.ingredients ?: ingredients,
            steps = t.steps ?: steps,
            tags = t.tags ?: tags,
        )
    }
}

data class RecipeTranslation(
    val title: String?,
    val description: String?,
    val ingredients: List<Ingredient>?,
    val steps: List<Step>?,
    val tags: List<String>?,
)

// ── Partage avec d'autres comptes ────────────────────────────────────────────

data class Account(val id: String, val display_name: String)
data class SendRecipesRequest(
    val user_id: String,
    val recipe_ids: List<String> = emptyList(),
    val all: Boolean = false,
    val automatic: Boolean = false,
)
data class SendRecipesResponse(val copied: Int, val skipped: Int, val automatic: Boolean)
data class AutomaticShares(val outgoing: List<Account>?, val incoming: List<Account>?)

// ── Historique ────────────────────────────────────────────────────────────────

data class CookLog(val id: String, val cooked_on: String, val rating: Int?, val comment: String?)
data class CookedRequest(val cooked_on: String? = null, val rating: Int? = null, val comment: String? = null)

// ── Liste de courses persistée ───────────────────────────────────────────────

data class ShoppingEntry(
    val id: String,
    val name: String,
    val quantity: String?,
    val unit: String?,
    val aisle: String?,
    val recipes: List<String>?,
    val checked: Boolean,
    val in_pantry: Boolean = false,
)

data class ShoppingListResponse(
    val items: List<ShoppingEntry>?,
    val aisles: List<String>?,
    val share_token: String?,
)

data class GenerateShoppingRequest(
    val recipe_ids: List<String> = emptyList(),
    val date_from: String? = null,
    val date_to: String? = null,
    val replace: Boolean = true,
    /** Ce qui est déjà au frigo : « check » l'ajoute coché, « skip » ne l'ajoute pas. */
    val pantry: String = "check",
    val assume_staples: Boolean = true,
)

/** Rayons dans l'ordre du magasin ; vide : l'ordre par défaut. */
data class AislesRequest(val aisles: List<String>)

data class ShoppingItemCreate(val name: String)

// ── Frigo ─────────────────────────────────────────────────────────────────────

data class PantryItem(val id: String, val name: String, val use_soon: Boolean = false)
data class PantryAdd(val names: List<String>)
/** Sans ingrédients : le frigo enregistré du compte. */
data class PantryRequest(val ingredients: List<String> = emptyList(), val assume_staples: Boolean = true)
data class PantryMatch(val recipe: Recipe, val matched: List<String>?, val missing: List<String>?, val coverage: Double, val use_soon: List<String>? = null)

// ── Carnets ───────────────────────────────────────────────────────────────────

data class RecipeCollection(
    val id: String,
    val name: String,
    val emoji: String?,
    val description: String?,
    val share_token: String?,
    val recipe_count: Int,
    val covers: List<String>?,
    val contains_recipe: Boolean?,
)

data class RecipeCollectionDetail(
    val id: String,
    val name: String,
    val emoji: String?,
    val description: String?,
    val share_token: String?,
    val recipe_count: Int,
    val recipes: List<Recipe>?,
)

data class CollectionCreate(val name: String, val emoji: String? = null, val description: String? = null)

data class Nutrition(
    val calories: Double?,
    val proteins: Double?,
    val carbs: Double?,
    val fat: Double?,
    val fiber: Double?,
)

data class MealPlan(
    val id: String,
    val date: String,
    val meal_type: String,
    val recipe_id: String,
    val recipe_title: String?,
    val recipe_thumbnail: String?,
)

data class MealPlanCreate(
    val date: String,
    val meal_type: String,
    val recipe_id: String,
    val recipe_title: String? = null,
    val recipe_thumbnail: String? = null,
)

data class DayNutrition(
    val date: String, val meals: Int, val missing: Int,
    val calories: Int, val proteins: Int, val carbs: Int, val fat: Int, val fiber: Int,
)

data class AverageNutrition(val calories: Int, val proteins: Int, val carbs: Int, val fat: Int, val fiber: Int)

/** Bilan du planning pour une personne : une portion de chaque repas. */
data class NutritionSummary(
    val days: List<DayNutrition> = emptyList(),
    val average: AverageNutrition? = null,
    val average_days: Int = 0,
)

data class SuggestMealsRequest(
    val date_from: String,
    val date_to: String,
    val meal_types: List<String>,
    val max_weekday_minutes: Int? = null,
    val never_cooked: Boolean = false,
    val exclude: List<String> = emptyList(),
)

data class MealSuggestion(
    val date: String,
    val meal_type: String,
    val recipe_id: String,
    val recipe_title: String,
    val display_title: String,
    val recipe_thumbnail: String? = null,
    val total_time: Int? = null,
    val never_cooked: Boolean = false,
    val shares: List<String> = emptyList(),
    val uses_soon: List<String> = emptyList(),
)

data class ShoppingListRequest(val recipe_ids: List<String>)
data class ShoppingItem(val name: String, val quantity: String?, val unit: String?, val recipes: List<String>)

data class Ingredient(
    val quantity: String?,
    val unit: String?,
    val name: String,
    val notes: String?,
    // Partie de la recette (« Pâte », « Garniture ») ; null hors section.
    val section: String? = null,
)

data class Step(
    val order: Int,
    val text: String,
    val section: String? = null,
)

data class ExtractionRequest(val input: String, val generate_image: Boolean = false)

data class ExtractionResponse(
    val recipe_id: String,
    val status: String,
    val message: String,
)

// Assistant culinaire (POST /api/assistant/chat, réponse en NDJSON)
data class ChatMessage(val role: String, val content: String)
data class ChatContext(val recipe_id: String? = null, val page: String? = null)
data class ChatRequest(val messages: List<ChatMessage>, val context: ChatContext? = null)

// Sauvegarde complète du compte (voir backend/app/services/backup.py)
data class RestoreReport(
    val recipes_added: Int = 0,
    val recipes_skipped: Int = 0,
    val invalid: Int = 0,
    val images: Int = 0,
    val collections_added: Int = 0,
)

// Modèle qui peint les illustrations, pour toute l'installation
data class ImageModelOption(val id: String, val name: String, val size_gb: Double = 0.0, val recommended: Boolean = false)

data class ImageModelStatus(
    val model: String? = null,
    val options: List<ImageModelOption> = emptyList(),
    val downloading: Boolean = false,
    val available: Boolean = true,
    val can_change: Boolean = false,
)

data class ImageModelRequest(val model: String)

data class BulkThumbnailStatus(
    val style_version: Int = 2,
    val eligible: Int = 0,
    val up_to_date: Int = 0,
    val without_photo: Int = 0,
    val generating: Int = 0,
    val queued: Int = 0,
)

data class TagCount(
    val tag: String,
    val count: Int = 0,
)

// Import de plusieurs liens (extraits l'un après l'autre par le serveur)
data class BatchExtractionRequest(val text: String)
data class BatchItem(val recipe_id: String, val input: String)
data class BatchExtractionResponse(
    val items: List<BatchItem>?,
    val already_saved: List<String>?,
    val ignored: Int = 0,
)

data class LoginRequest(val email: String, val password: String)
data class AuthUser(val id: String, val email: String, val display_name: String, val language: String? = null)
data class LoginResponse(val access_token: String, val user: AuthUser)
