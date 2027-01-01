package com.popote.data

import retrofit2.http.*
import retrofit2.http.PATCH

interface PopoteApi {
    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @GET("api/auth/me")
    suspend fun getMe(): AuthUser

    @PATCH("api/auth/me")
    suspend fun updateMe(@Body body: Map<String, String>): AuthUser

    @GET("api/recipes")
    suspend fun getRecipes(
        @Query("search") search: String? = null,
        @Query("category") category: String? = null,
        @Query("source_type") sourceType: String? = null,
        @Query("max_time") maxTime: Int? = null,
        @Query("favorites_only") favoritesOnly: Boolean? = null,
        @Query("never_cooked") neverCooked: Boolean? = null,
        @Query("cook_again") cookAgain: Boolean? = null,
        @Query("shared") shared: Boolean? = null,
        @Query("sort") sort: String? = null,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 1000,
    ): List<Recipe>

    @GET("api/recipes/{id}")
    suspend fun getRecipe(@Path("id") id: String): Recipe

    @DELETE("api/recipes/{id}")
    suspend fun deleteRecipe(@Path("id") id: String)

    @POST("api/extract")
    suspend fun extract(@Body body: ExtractionRequest): ExtractionResponse

    // Réponse diffusée mot à mot (une ligne JSON par événement) : Response
    // pour lire le message d'erreur du serveur (409, 413…).
    @Streaming
    @POST("api/assistant/chat")
    suspend fun assistantChat(@Body body: ChatRequest): retrofit2.Response<okhttp3.ResponseBody>

    // Fichier potentiellement gros : lu au fil de l'eau, jamais en mémoire.
    @Streaming
    @GET("api/backup")
    suspend fun downloadBackup(): okhttp3.ResponseBody

    @Multipart
    @POST("api/backup/import")
    suspend fun importBackup(@Part file: okhttp3.MultipartBody.Part): RestoreReport

    @POST("api/extract/batch")
    suspend fun extractBatch(@Body body: BatchExtractionRequest): BatchExtractionResponse

    @GET("api/tasks")
    suspend fun getTasks(@Query("ids") ids: String): List<Recipe>

    @Multipart
    @POST("api/extract/image")
    suspend fun extractImages(@Part pages: List<okhttp3.MultipartBody.Part>): ExtractionResponse

    @GET("api/tasks/{id}")
    suspend fun getTask(@Path("id") id: String): Recipe

    @GET("api/recipes/tags")
    suspend fun getTags(): List<TagCount>

    @POST("api/recipes/{id}/favorite")
    suspend fun toggleFavorite(@Path("id") id: String): Recipe

    @PATCH("api/recipes/{id}")
    suspend fun patchRecipe(@Path("id") id: String, @Body body: Map<String, @JvmSuppressWildcards Any?>): Recipe

    // JSON déjà sérialisé : garde les null (« vider la description »), que
    // le convertisseur Gson par défaut supprime.
    @PATCH("api/recipes/{id}")
    suspend fun patchRecipeJson(@Path("id") id: String, @Body body: okhttp3.RequestBody): Recipe

    // Historique et avis
    @POST("api/recipes/{id}/cooked")
    suspend fun markCooked(@Path("id") id: String, @Body body: CookedRequest): Recipe

    @GET("api/recipes/{id}/history")
    suspend fun getHistory(@Path("id") id: String): List<CookLog>

    @DELETE("api/recipes/{id}/history/{logId}")
    suspend fun deleteCookLog(@Path("id") id: String, @Path("logId") logId: String): Recipe

    // Partage, réextraction
    @POST("api/recipes/{id}/share")
    suspend fun shareRecipe(@Path("id") id: String): Recipe

    @DELETE("api/recipes/{id}/share")
    suspend fun unshareRecipe(@Path("id") id: String): Recipe

    @POST("api/recipes/{id}/thumbnail/generate")
    suspend fun generateImage(@Path("id") id: String): Recipe

    @POST("api/recipes/{id}/thumbnail/restore")
    suspend fun restoreImage(@Path("id") id: String): Recipe

    @DELETE("api/recipes/{id}/thumbnail")
    suspend fun deleteImage(@Path("id") id: String): Recipe

    @GET("api/recipes/thumbnails/status")
    suspend fun getBulkThumbnailStatus(): BulkThumbnailStatus

    @POST("api/recipes/thumbnails/regenerate-all")
    suspend fun regenerateAllThumbnails(): BulkThumbnailStatus

    @GET("api/image-model")
    suspend fun getImageModel(): ImageModelStatus

    @PUT("api/image-model")
    suspend fun setImageModel(@Body body: ImageModelRequest): ImageModelStatus

    @POST("api/recipes/{id}/reextract")
    suspend fun reextract(@Path("id") id: String, @Query("replace_image") replaceImage: Boolean): Recipe

    // Frigo
    @GET("api/pantry")
    suspend fun getPantry(): List<PantryItem>

    @POST("api/pantry")
    suspend fun addPantry(@Body body: PantryAdd): List<PantryItem>

    @PATCH("api/pantry/{id}")
    suspend fun updatePantry(@Path("id") id: String, @Body body: Map<String, Boolean>): PantryItem

    @DELETE("api/pantry/{id}")
    suspend fun deletePantry(@Path("id") id: String)

    @DELETE("api/pantry")
    suspend fun clearPantry()

    @POST("api/recipes/what-to-cook")
    suspend fun whatToCook(@Body body: PantryRequest): List<PantryMatch>

    // Carnets
    @GET("api/collections")
    suspend fun getCollections(@Query("recipe_id") recipeId: String? = null): List<RecipeCollection>

    @GET("api/collections/{id}")
    suspend fun getCollection(@Path("id") id: String): RecipeCollectionDetail

    @POST("api/collections")
    suspend fun createCollection(@Body body: CollectionCreate): RecipeCollection

    @DELETE("api/collections/{id}")
    suspend fun deleteCollection(@Path("id") id: String)

    @PUT("api/collections/{id}/recipes/{recipeId}")
    suspend fun addToCollection(@Path("id") id: String, @Path("recipeId") recipeId: String)

    @DELETE("api/collections/{id}/recipes/{recipeId}")
    suspend fun removeFromCollection(@Path("id") id: String, @Path("recipeId") recipeId: String)

    @POST("api/collections/{id}/share")
    suspend fun shareCollection(@Path("id") id: String): RecipeCollection

    @DELETE("api/collections/{id}/share")
    suspend fun unshareCollection(@Path("id") id: String): RecipeCollection

    // Liste de courses persistée
    @GET("api/shopping/items")
    suspend fun getShoppingItems(): ShoppingListResponse

    @POST("api/shopping/items/generate")
    suspend fun generateShoppingItems(@Body body: GenerateShoppingRequest): ShoppingListResponse

    @POST("api/shopping/items")
    suspend fun addShoppingItem(@Body body: ShoppingItemCreate): ShoppingEntry

    @PATCH("api/shopping/items/{id}")
    suspend fun updateShoppingItem(@Path("id") id: String, @Body body: Map<String, @JvmSuppressWildcards Any?>): ShoppingEntry

    @DELETE("api/shopping/items/{id}")
    suspend fun deleteShoppingItem(@Path("id") id: String)

    @DELETE("api/shopping/items")
    suspend fun clearShoppingItems(@Query("only_checked") onlyChecked: Boolean)

    @POST("api/shopping/items/to-pantry")
    suspend fun checkedToPantry(): ShoppingListResponse

    @PUT("api/shopping/aisles")
    suspend fun orderAisles(@Body body: AislesRequest): ShoppingListResponse

    @POST("api/shopping/share")
    suspend fun shareShoppingList(): ShoppingListResponse

    @DELETE("api/shopping/share")
    suspend fun unshareShoppingList(): ShoppingListResponse

    @POST("api/recipes/{id}/nutrition")
    suspend fun analyzeNutrition(@Path("id") id: String): Nutrition

    @POST("api/shopping-list")
    suspend fun getShoppingList(@Body body: ShoppingListRequest): List<ShoppingItem>

    @GET("api/meal-plans")
    suspend fun getMealPlans(
        @Query("date_from") dateFrom: String? = null,
        @Query("date_to") dateTo: String? = null,
    ): List<MealPlan>

    @POST("api/meal-plans")
    suspend fun createMealPlan(@Body body: MealPlanCreate): MealPlan

    @GET("api/stats/year")
    suspend fun getYear(@Query("year") year: Int): CuisineYear

    @GET("api/meal-plans/nutrition")
    suspend fun getMealNutrition(@Query("date_from") dateFrom: String, @Query("date_to") dateTo: String): NutritionSummary

    @POST("api/meal-plans/suggest")
    suspend fun suggestMeals(@Body body: SuggestMealsRequest): List<MealSuggestion>

    @DELETE("api/meal-plans/{id}")
    suspend fun deleteMealPlan(@Path("id") id: String)

    @GET("api/achievements")
    suspend fun getAchievements(): List<Achievement>

    @POST("api/achievements/cooking-mode")
    suspend fun trackCookingMode(): Map<String, Boolean>

    // Partage avec d'autres comptes
    @GET("api/sharing/users")
    suspend fun getShareableUsers(): List<Account>

    @POST("api/sharing/send")
    suspend fun sendRecipes(@Body body: SendRecipesRequest): SendRecipesResponse

    @GET("api/sharing/automatic")
    suspend fun getAutomaticShares(): AutomaticShares

    @DELETE("api/sharing/automatic/{userId}")
    suspend fun stopSending(@Path("userId") userId: String)

    @DELETE("api/sharing/automatic/from/{userId}")
    suspend fun stopReceiving(@Path("userId") userId: String)

    @GET("api/health")
    suspend fun health(): Map<String, String>
}
