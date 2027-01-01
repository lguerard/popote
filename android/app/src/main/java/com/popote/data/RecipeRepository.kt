package com.popote.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.source

/** Extraction terminée en échec côté serveur (message lisible du serveur). */
class ExtractionFailedException(message: String) : Exception(message)

/** Refus de l'assistant (question déjà en cours, message trop long…), message du serveur. */
class AssistantException(message: String) : Exception(message)

/** Aucun compte connecté sur ce téléphone, ou session expirée. */
class NonConnecteException : Exception()

/** Connexion perdue trop longtemps pendant le suivi d'une extraction, qui continue sur le serveur. */
class ConnectionLostException(cause: Exception) : Exception(cause)

class RecipeRepository(private val context: Context) {
    private val apiClient = ApiClient(context)

    // Dernière adresse utilisée, pour dire QUEL serveur ne répond pas.
    @Volatile private var lastServerUrl: String? = null

    val serverUrl = apiClient.serverUrl
    val isLoggedIn = apiClient.token.map { it != null }
    val userName = context.dataStore.data.map { it[USER_NAME_KEY] }
    /** Langue du compte ; null tant qu'aucun compte ne s'est connecté. */
    val langue: Flow<String?> = context.dataStore.data.map { it[LANGUE_KEY] }.distinctUntilChanged()

    // Hors des sauvegardes Google (noBackupFilesDir) : ce n'est qu'une copie.
    private val dossierHorsLigne = java.io.File(context.noBackupFilesDir, "recettes")

    private suspend fun api(): PopoteApi {
        val url = apiClient.serverUrl.first()
        lastServerUrl = url
        apiClient.currentToken = apiClient.token.first()
        return apiClient.getApi(url)
    }

    suspend fun login(email: String, password: String) {
        try {
            val response = api().login(LoginRequest(email.trim().lowercase(), password))
            context.dataStore.edit {
                it[TOKEN_KEY] = response.access_token
                it[USER_NAME_KEY] = response.user.display_name
                response.user.language?.let { langue -> it[LANGUE_KEY] = langue }
            }
            // Copies d'une session précédente, peut-être d'un autre compte.
            withContext(Dispatchers.IO) { dossierHorsLigne.deleteRecursively() }
        } catch (e: HttpException) {
            throw Exception(errorDetail(e) ?: tr("Connexion impossible (erreur {0})", e.code()))
        }
    }

    suspend fun logout() {
        context.dataStore.edit {
            it.remove(TOKEN_KEY)
            it.remove(USER_NAME_KEY)
        }
        withContext(Dispatchers.IO) { dossierHorsLigne.deleteRecursively() }
    }

    /** Relit la langue du compte : elle a pu être changée sur le site. */
    suspend fun relireLangue() {
        try {
            val langue = api().getMe().language ?: return
            context.dataStore.edit { it[LANGUE_KEY] = langue }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Serveur injoignable : on garde la dernière connue.
        }
    }

    /** Change la langue du compte, puis celle de l'appli une fois le serveur d'accord. */
    suspend fun changerLangue(code: String) {
        val langue = api().updateMe(mapOf("language" to code)).language ?: code
        context.dataStore.edit { it[LANGUE_KEY] = langue }
    }

    private suspend fun copies(): RecettesHorsLigne? {
        val jeton = apiClient.token.first() ?: return null
        return RecettesHorsLigne(java.io.File(dossierHorsLigne, cleHorsLigne(apiClient.serverUrl.first(), jeton)))
    }

    /** Demande au serveur ; s'il est injoignable, la copie du téléphone quand il y en a une. */
    private suspend fun <T : Any> ouCopie(demande: suspend (RecettesHorsLigne?) -> T, copie: (RecettesHorsLigne) -> T?): T {
        val copies = copies()
        return try {
            demande(copies).also { HorsLigne.actif = false }
        } catch (e: Exception) {
            if (!serveurInjoignable(e) || copies == null) throw e
            val gardee = withContext(Dispatchers.IO) { copie(copies) } ?: throw e
            HorsLigne.actif = true
            gardee
        }
    }

    /** Pour les widgets : comme [ouCopie], sans toucher au bandeau « hors ligne » de l'appli. */
    private suspend fun <T : Any> pourWidget(demande: suspend () -> T, garder: RecettesHorsLigne.(T) -> Unit, copie: (RecettesHorsLigne) -> T?): T {
        val copies = copies() ?: throw NonConnecteException()
        return try {
            demande().also { withContext(Dispatchers.IO) { copies.garder(it) } }
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 401) throw NonConnecteException()
            if (!serveurInjoignable(e)) throw e
            withContext(Dispatchers.IO) { copie(copies) } ?: throw e
        }
    }

    suspend fun repasPourWidget(jour: String): List<MealPlan> =
        pourWidget({ getMealPlans(jour, jour) }, { garderRepas(it) }) { it.repas(jour) }

    suspend fun coursesPourWidget(): ShoppingListResponse =
        pourWidget({ getShoppingItems() }, { garderCourses(it) }) { it.courses() }

    /** Copies du téléphone, à montrer tout de suite en attendant la réponse du serveur. */
    suspend fun recettesGardees(): List<Recipe>? {
        val copies = copies() ?: return null
        return withContext(Dispatchers.IO) { copies.liste()?.let { FiltreRecettes().appliquer(it) } }
    }

    suspend fun recetteGardee(id: String): Recipe? {
        val copies = copies() ?: return null
        return withContext(Dispatchers.IO) { copies.recette(id) }
    }

    /** Message « detail » renvoyé par l'API FastAPI, s'il y en a un. */
    private fun errorDetail(e: HttpException): String? = try {
        val body = e.response()?.errorBody()?.string() ?: ""
        val detail = JsonParser.parseString(body).asJsonObject.get("detail")
        if (detail != null && detail.isJsonPrimitive) tr(detail.asString) else null
    } catch (_: Exception) {
        null
    }

    suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[SERVER_URL_KEY] = url.trimEnd('/') }
    }

    suspend fun getRecipes(
        search: String? = null,
        category: String? = null,
        sourceType: String? = null,
        maxTime: Int? = null,
        favoritesOnly: Boolean = false,
        neverCooked: Boolean = false,
        cookAgain: Boolean = false,
        shared: Boolean = false,
        sort: String? = null,
    ): List<Recipe> {
        val filtre = FiltreRecettes(search, category, sourceType, maxTime, favoritesOnly, neverCooked, cookAgain, shared, sort)
        return ouCopie(
            demande = { copies ->
                val recettes = api().getRecipes(
                    search = search, category = category, sourceType = sourceType, maxTime = maxTime,
                    favoritesOnly = favoritesOnly.takeIf { it }, neverCooked = neverCooked.takeIf { it },
                    cookAgain = cookAgain.takeIf { it }, shared = shared.takeIf { it }, sort = sort,
                )
                if (filtre.toutes) withContext(Dispatchers.IO) { copies?.garderListe(recettes) }
                recettes
            },
            copie = { copies -> copies.liste()?.let { filtre.appliquer(it) } },
        )
    }

    suspend fun getRecipe(id: String): Recipe = ouCopie(
        demande = { copies ->
            val recette = api().getRecipe(id)
            withContext(Dispatchers.IO) { copies?.garder(recette) }
            recette
        },
        copie = { copies -> copies.recette(id) },
    )

    suspend fun deleteRecipe(id: String) {
        api().deleteRecipe(id)
        val copies = copies()
        withContext(Dispatchers.IO) { copies?.oublier(id) }
    }

    suspend fun extract(input: String, generateImage: Boolean = false): ExtractionResponse =
        api().extract(ExtractionRequest(input, generateImage))

    /** Sauvegarde du compte (.zip) écrite dans [uri], choisi par l'utilisateur. */
    suspend fun downloadBackup(uri: android.net.Uri) {
        val body = api().downloadBackup()
        withContext(Dispatchers.IO) {
            body.use { response ->
                context.contentResolver.openOutputStream(uri)?.use { out -> response.byteStream().copyTo(out) }
                    ?: throw java.io.IOException(tr("Impossible d'écrire le fichier choisi"))
            }
        }
    }

    /** Restaure la sauvegarde [uri] ; envoyée au fil de l'eau (fichier de plusieurs centaines de Mo). */
    suspend fun importBackup(uri: android.net.Uri): RestoreReport {
        val resolver = context.contentResolver
        val size = resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
        val body = object : okhttp3.RequestBody() {
            override fun contentType() = "application/zip".toMediaTypeOrNull()
            override fun contentLength() = size ?: -1L
            override fun writeTo(sink: okio.BufferedSink) {
                resolver.openInputStream(uri)?.use { input -> sink.writeAll(input.source()) }
                    ?: throw java.io.IOException(tr("Impossible de lire le fichier choisi"))
            }
        }
        val part = okhttp3.MultipartBody.Part.createFormData("file", "sauvegarde.zip", body)
        return api().importBackup(part)
    }

    /**
     * Question à l'assistant : événements du serveur au fil de l'eau
     * (status, delta, recipes, action, error, done), un objet JSON par ligne.
     * Annuler la collecte ferme la connexion, ce qui arrête la réponse.
     */
    fun assistantChat(messages: List<ChatMessage>, recipeId: String?): Flow<JsonObject> = flow {
        val response = api().assistantChat(ChatRequest(
            messages, ChatContext(recipe_id = recipeId, page = recipeId?.let { "/recettes/$it" } ?: "/"),
        ))
        if (!response.isSuccessful) {
            val detail = try {
                JsonParser.parseString(response.errorBody()?.string() ?: "").asJsonObject.get("detail")
                    ?.takeIf { it.isJsonPrimitive }?.asString?.let { tr(it) }
            } catch (_: Exception) { null }
            throw AssistantException(detail ?: when (response.code()) {
                401 -> tr("Session expirée : reconnecte-toi.")
                409 -> tr("Une réponse est déjà en cours : attends-la ou arrête-la.")
                413 -> tr("Message trop long : raccourcis ta question.")
                502, 503, 504 -> tr("Le serveur Popote redémarre ou est arrêté. Réessaie dans un instant.")
                else -> tr("Erreur du serveur ({0})", response.code())
            })
        }
        val body = response.body() ?: throw AssistantException(tr("Réponse vide du serveur."))
        body.use {
            val source = it.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank()) continue
                val event = try { JsonParser.parseString(line).asJsonObject } catch (_: Exception) { null }
                if (event != null) emit(event)
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun extractBatch(text: String): BatchExtractionResponse = api().extractBatch(BatchExtractionRequest(text))
    suspend fun getTasks(ids: List<String>): List<Recipe> = api().getTasks(ids.joinToString(","))

    /** Recette photographiée (livre, fiche manuscrite…), page par page : lue côté serveur. */
    suspend fun extractImages(pages: List<Pair<ByteArray, String>>): ExtractionResponse =
        api().extractImages(pages.mapIndexed { i, (octets, type) ->
            okhttp3.MultipartBody.Part.createFormData("file", "page${i + 1}.jpg", octets.toRequestBody(type.toMediaTypeOrNull()))
        })

    /**
     * Suit une extraction jusqu'à la fin. Une coupure réseau (passage Wi-Fi →
     * 4G, écran verrouillé, serveur qui redémarre…) ne la fait plus échouer :
     * l'extraction continue sur le serveur, on réessaie pendant ~3 minutes.
     */
    suspend fun pollTask(id: String, onStatus: (String, String?) -> Unit): Recipe {
        var failures = 0
        while (true) {
            val task = try {
                api().getTask(id).also { failures = 0 }
            } catch (e: Exception) {
                val transient = e is java.io.IOException || (e is HttpException && e.code() >= 500)
                if (!transient) throw e
                if (++failures > 60) throw ConnectionLostException(e)
                onStatus("reconnecting", null)
                delay(3000)
                continue
            }
            onStatus(task.status, task.progress_message)
            when (task.status) {
                "done" -> return task
                "failed" -> throw ExtractionFailedException(task.error_msg?.let { tr(it) } ?: tr("Extraction échouée"))
                else -> delay(2000)
            }
        }
    }

    suspend fun toggleFavorite(id: String): Recipe = api().toggleFavorite(id)
    suspend fun updateNotes(id: String, notes: String) { api().patchRecipe(id, mapOf("notes" to notes)) }
    suspend fun setRating(id: String, rating: Int): Recipe = api().patchRecipe(id, mapOf("rating" to rating))
    suspend fun setCookAgain(id: String, value: Boolean): Recipe = api().patchRecipe(id, mapOf("cook_again" to value))

    suspend fun getTags(): List<TagCount> = api().getTags()

    /** Modification à la main : une valeur null efface le champ côté serveur. */
    suspend fun updateRecipe(id: String, fields: Map<String, Any?>): Recipe {
        val json = GsonBuilder().serializeNulls().create().toJson(fields)
        return api().patchRecipeJson(id, json.toRequestBody("application/json".toMediaTypeOrNull()))
    }

    // Historique
    suspend fun markCooked(id: String, date: String, rating: Int?, comment: String?): Recipe =
        api().markCooked(id, CookedRequest(date, rating, comment?.ifBlank { null }))
    suspend fun getHistory(id: String): List<CookLog> = api().getHistory(id)
    suspend fun deleteCookLog(id: String, logId: String): Recipe = api().deleteCookLog(id, logId)

    // Partage, réextraction
    suspend fun shareRecipe(id: String): Recipe = api().shareRecipe(id)
    suspend fun unshareRecipe(id: String): Recipe = api().unshareRecipe(id)
    suspend fun reextract(id: String, replaceImage: Boolean): Recipe = api().reextract(id, replaceImage)
    suspend fun generateImage(id: String): Recipe = api().generateImage(id)
    suspend fun restoreImage(id: String): Recipe = api().restoreImage(id)
    suspend fun deleteImage(id: String): Recipe = api().deleteImage(id)
    suspend fun getBulkThumbnailStatus(): BulkThumbnailStatus = api().getBulkThumbnailStatus()
    suspend fun regenerateAllThumbnails(): BulkThumbnailStatus = api().regenerateAllThumbnails()
    suspend fun getImageModel(): ImageModelStatus = api().getImageModel()
    suspend fun setImageModel(model: String): ImageModelStatus = api().setImageModel(ImageModelRequest(model))

    // Frigo
    suspend fun getPantry(): List<PantryItem> = api().getPantry()
    suspend fun addPantry(names: List<String>): List<PantryItem> = api().addPantry(PantryAdd(names))
    suspend fun setPantryUseSoon(id: String, soon: Boolean) { api().updatePantry(id, mapOf("use_soon" to soon)) }
    suspend fun deletePantry(id: String) = api().deletePantry(id)
    suspend fun clearPantry() = api().clearPantry()
    suspend fun whatToCook(assumeStaples: Boolean): List<PantryMatch> =
        api().whatToCook(PantryRequest(assume_staples = assumeStaples))

    // Carnets
    suspend fun getCollections(recipeId: String? = null): List<RecipeCollection> = api().getCollections(recipeId)
    suspend fun getCollection(id: String): RecipeCollectionDetail = api().getCollection(id)
    suspend fun createCollection(name: String, emoji: String?): RecipeCollection =
        api().createCollection(CollectionCreate(name.trim(), emoji))
    suspend fun deleteCollection(id: String) = api().deleteCollection(id)
    suspend fun addToCollection(id: String, recipeId: String) = api().addToCollection(id, recipeId)
    suspend fun removeFromCollection(id: String, recipeId: String) = api().removeFromCollection(id, recipeId)
    suspend fun shareCollection(id: String): RecipeCollection = api().shareCollection(id)
    suspend fun unshareCollection(id: String): RecipeCollection = api().unshareCollection(id)

    // Liste de courses persistée
    suspend fun getShoppingItems(): ShoppingListResponse = api().getShoppingItems()
    suspend fun generateShopping(request: GenerateShoppingRequest): ShoppingListResponse =
        api().generateShoppingItems(request)
    suspend fun addShoppingItem(name: String): ShoppingEntry = api().addShoppingItem(ShoppingItemCreate(name.trim()))
    suspend fun setShoppingChecked(id: String, checked: Boolean): ShoppingEntry =
        api().updateShoppingItem(id, mapOf("checked" to checked))
    suspend fun deleteShoppingItem(id: String) = api().deleteShoppingItem(id)
    suspend fun clearShopping(onlyChecked: Boolean) = api().clearShoppingItems(onlyChecked)
    suspend fun checkedToPantry(): ShoppingListResponse = api().checkedToPantry()
    suspend fun orderAisles(aisles: List<String>): ShoppingListResponse = api().orderAisles(AislesRequest(aisles))
    suspend fun shareShoppingList(): ShoppingListResponse = api().shareShoppingList()
    suspend fun unshareShoppingList(): ShoppingListResponse = api().unshareShoppingList()

    // Partage avec d'autres comptes
    suspend fun getShareableUsers(): List<Account> = api().getShareableUsers()
    suspend fun sendRecipes(request: SendRecipesRequest): SendRecipesResponse = api().sendRecipes(request)
    suspend fun getAutomaticShares(): AutomaticShares = api().getAutomaticShares()
    suspend fun stopSending(userId: String) = api().stopSending(userId)
    suspend fun stopReceiving(userId: String) = api().stopReceiving(userId)

    /** Lien public (partage) complet, à envoyer via la feuille de partage Android. */
    suspend fun publicLink(path: String): String = apiClient.serverUrl.first().trimEnd('/') + path

    /** Message lisible d'une erreur réseau/API, pour l'afficher tel quel. */
    fun describe(e: Exception): String = when (e) {
        is ConnectionLostException ->
            tr("La connexion au serveur a été perdue, mais l'extraction continue sur le serveur : ") +
                tr("la recette apparaîtra dans votre liste une fois prête.")
        is HttpException -> when (e.code()) {
            502, 503, 504 -> tr("Le serveur Popote redémarre ou est arrêté (erreur {0}). Réessayez dans un instant.", e.code())
            else -> errorDetail(e) ?: tr("Erreur du serveur ({0})", e.code())
        }
        is java.net.SocketTimeoutException -> tr("Le serveur Popote met trop de temps à répondre. Réessayez dans un instant.")
        is java.io.IOException ->
            tr("Serveur Popote injoignable{0} : vérifiez votre connexion ", lastServerUrl?.let { " ($it)" } ?: "") +
                tr("(une adresse 192.168… ne marche qu'à la maison) et que le serveur tourne.")
        else -> e.message ?: tr("Erreur inconnue")
    }
    suspend fun analyzeNutrition(id: String): Nutrition = api().analyzeNutrition(id)
    suspend fun getShoppingList(ids: List<String>): List<ShoppingItem> = api().getShoppingList(ShoppingListRequest(ids))
    suspend fun getMealPlans(dateFrom: String? = null, dateTo: String? = null): List<MealPlan> = api().getMealPlans(dateFrom, dateTo)
    suspend fun createMealPlan(data: MealPlanCreate): MealPlan = api().createMealPlan(data)
    suspend fun getMealNutrition(dateFrom: String, dateTo: String): NutritionSummary = api().getMealNutrition(dateFrom, dateTo)
    suspend fun suggestMeals(request: SuggestMealsRequest): List<MealSuggestion> = api().suggestMeals(request)
    suspend fun deleteMealPlan(id: String) = api().deleteMealPlan(id)

    suspend fun getYear(year: Int): CuisineYear = api().getYear(year)
    suspend fun getAchievements(): List<Achievement> = api().getAchievements()
    suspend fun trackCookingMode() = try { api().trackCookingMode() } catch (_: Exception) {}

    suspend fun checkHealth(): Boolean = try {
        api().health()
        true
    } catch (e: Exception) {
        false
    }
}
