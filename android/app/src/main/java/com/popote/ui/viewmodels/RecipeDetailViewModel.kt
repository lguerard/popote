package com.popote.ui.viewmodels

import com.popote.data.HorsLigne
import com.popote.data.tr
import retrofit2.HttpException
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.popote.data.Account
import com.popote.data.CookLog
import com.popote.data.Recipe
import com.popote.data.RecipeCollection
import com.popote.data.RecipeRepository
import com.popote.data.SendRecipesRequest
import com.popote.data.TagCount
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

class RecipeDetailViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)

    private val _recipe = MutableStateFlow<Recipe?>(null)
    val recipe: StateFlow<Recipe?> = _recipe.asStateFlow()
    /**
     * Fiche reçue du serveur, pas la copie du téléphone : modifier une copie
     * ancienne effacerait les changements faits ailleurs depuis.
     */
    private val _aJour = MutableStateFlow(false)
    val aJour: StateFlow<Boolean> = _aJour.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _nutritionLoading = MutableStateFlow(false)
    val nutritionLoading: StateFlow<Boolean> = _nutritionLoading.asStateFlow()
    private val _notesDraft = MutableStateFlow<String?>(null)
    val notesDraft: StateFlow<String?> = _notesDraft.asStateFlow()
    private val _notesSaving = MutableStateFlow(false)
    val notesSaving: StateFlow<Boolean> = _notesSaving.asStateFlow()
    private val _history = MutableStateFlow<List<CookLog>>(emptyList())
    val history: StateFlow<List<CookLog>> = _history.asStateFlow()
    private val _collections = MutableStateFlow<List<RecipeCollection>?>(null)
    val collections: StateFlow<List<RecipeCollection>?> = _collections.asStateFlow()
    private val _allTags = MutableStateFlow<List<TagCount>>(emptyList())
    val allTags: StateFlow<List<TagCount>> = _allTags.asStateFlow()

    private val _accounts = MutableStateFlow<List<Account>?>(null)
    val accounts: StateFlow<List<Account>?> = _accounts.asStateFlow()
    private val _sendResult = MutableStateFlow<String?>(null)
    val sendResult: StateFlow<String?> = _sendResult.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private var polling: Job? = null

    fun load(id: String) {
        viewModelScope.launch {
            // La copie du téléphone d'abord : lisible sans attendre le serveur.
            if (_recipe.value == null) repo.recetteGardee(id)?.let { afficher(it) }
            try {
                val r = repo.getRecipe(id)
                _aJour.value = !HorsLigne.actif
                afficher(r)
                if (r.enTraitement()) pollReextraction(r.id)
                loadHistory(id)
            } catch (e: Exception) {
                // Supprimée entre-temps, sur le site par exemple.
                if (e is HttpException && e.code() == 404) _recipe.value = null
                _error.value = tr("Impossible de charger la recette : {0}", repo.describe(e))
            }
        }
    }

    /** Affiche [r] sans perdre des notes en cours de saisie. */
    private fun afficher(r: Recipe) {
        val notesIntactes = _notesDraft.value == null || _notesDraft.value == (_recipe.value?.notes ?: "")
        if (notesIntactes) _notesDraft.value = r.notes ?: ""
        _recipe.value = r
    }

    private fun setRecipe(r: Recipe) {
        _recipe.value = r
        _aJour.value = true
        if (r.enTraitement()) pollReextraction(r.id)
    }

    private fun Recipe.enTraitement() = reextracting || thumbnail_generating || translation_pending

    private fun loadHistory(id: String) {
        viewModelScope.launch {
            try { _history.value = repo.getHistory(id) } catch (_: Exception) {}
        }
    }

    /** Suit une réextraction, une image ou une traduction jusqu'à la fin (tâches de fond du serveur). */
    private fun pollReextraction(id: String) {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (true) {
                delay(2000)
                val r = try { repo.getRecipe(id) } catch (_: Exception) { continue }
                afficher(r)
                if (!r.enTraitement()) break
            }
        }
    }

    private fun act(errorPrefix: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { _error.value = "$errorPrefix : ${repo.describe(e)}" }
        }
    }

    fun delete(id: String, onDone: () -> Unit) = act(tr("Suppression impossible")) {
        repo.deleteRecipe(id); onDone()
    }

    fun toggleFavorite() {
        val id = _recipe.value?.id ?: return
        act(tr("Favori non enregistré")) { setRecipe(repo.toggleFavorite(id)) }
    }

    fun setRating(n: Int) {
        val id = _recipe.value?.id ?: return
        _recipe.value = _recipe.value?.copy(rating = n)
        act(tr("Note non enregistrée")) { setRecipe(repo.setRating(id, n)) }
    }

    fun toggleCookAgain() {
        val r = _recipe.value ?: return
        val next = r.cook_again != true
        _recipe.value = r.copy(cook_again = next)
        act(tr("Modification non enregistrée")) { setRecipe(repo.setCookAgain(r.id, next)) }
    }

    fun markCooked(date: LocalDate, rating: Int?, comment: String?) {
        val id = _recipe.value?.id ?: return
        act(tr("Impossible d'enregistrer")) {
            setRecipe(repo.markCooked(id, date.toString(), rating, comment))
            loadHistory(id)
        }
    }

    fun deleteCookLog(logId: String) {
        val id = _recipe.value?.id ?: return
        act(tr("Suppression impossible")) {
            setRecipe(repo.deleteCookLog(id, logId))
            loadHistory(id)
        }
    }

    fun analyzeNutrition() {
        val id = _recipe.value?.id ?: return
        viewModelScope.launch {
            _nutritionLoading.value = true
            try {
                val n = repo.analyzeNutrition(id)
                _recipe.value = _recipe.value?.copy(nutrition = n)
            } catch (e: Exception) { _error.value = tr("Analyse nutritionnelle échouée : {0}", repo.describe(e)) }
            finally { _nutritionLoading.value = false }
        }
    }

    fun reextract(replaceImage: Boolean) {
        val id = _recipe.value?.id ?: return
        act(tr("Réextraction impossible")) { setRecipe(repo.reextract(id, replaceImage)) }
    }

    fun generateImage() {
        val id = _recipe.value?.id ?: return
        act(tr("Génération impossible")) { setRecipe(repo.generateImage(id)) }
    }

    fun restoreImage() {
        val id = _recipe.value?.id ?: return
        act(tr("Restauration impossible")) { setRecipe(repo.restoreImage(id)) }
    }

    fun deleteImage() {
        val id = _recipe.value?.id ?: return
        act(tr("Suppression impossible")) { setRecipe(repo.deleteImage(id)) }
    }

    /** Crée (si besoin) le lien public puis le transmet à la feuille de partage. */
    fun shareLink(onLink: (String) -> Unit) {
        val id = _recipe.value?.id ?: return
        act(tr("Partage impossible")) {
            val r = repo.shareRecipe(id)
            setRecipe(r)
            r.share_token?.let { onLink(repo.publicLink("/partage/r/$it")) }
        }
    }

    /**
     * Lien de la page importable par MyFitnessPal (crée le lien public si besoin).
     * [scale] et [portions] exportent la version affichée (×1,5, fournée coupée
     * autrement) plutôt que la recette enregistrée.
     */
    fun importLink(scale: Double = 1.0, portions: Int? = null, onLink: (String) -> Unit) {
        val id = _recipe.value?.id ?: return
        val params = listOfNotNull(
            if (scale != 1.0) "scale=" + "%.4f".format(Locale.ROOT, scale).trimEnd('0').trimEnd('.') else null,
            portions?.takeIf { it > 0 }?.let { "portions=$it" },
        ).joinToString("&")
        act(tr("Lien impossible")) {
            val r = _recipe.value?.takeIf { it.share_token != null } ?: repo.shareRecipe(id).also { setRecipe(it) }
            r.share_token?.let {
                onLink(repo.publicLink("/api/public/recipes/$it/page" + if (params.isEmpty()) "" else "?$params"))
            }
        }
    }

    fun loadAccounts() {
        _sendResult.value = null
        act(tr("Comptes indisponibles")) { _accounts.value = repo.getShareableUsers() }
    }

    /** Envoie une copie de la recette au compte choisi. */
    fun sendTo(account: Account) {
        val id = _recipe.value?.id ?: return
        act(tr("Envoi impossible")) {
            val result = repo.sendRecipes(SendRecipesRequest(user_id = account.id, recipe_ids = listOf(id)))
            _sendResult.value = if (result.copied > 0) tr("✓ Recette envoyée à {0}.", account.display_name)
                else tr("✓ {0} a déjà cette recette.", account.display_name)
        }
    }

    fun revokeLink() {
        val id = _recipe.value?.id ?: return
        act(tr("Révocation impossible")) { setRecipe(repo.unshareRecipe(id)) }
    }

    fun loadCollections() {
        val id = _recipe.value?.id ?: return
        act(tr("Carnets indisponibles")) { _collections.value = repo.getCollections(id) }
    }

    fun toggleCollection(c: RecipeCollection) {
        val id = _recipe.value?.id ?: return
        val inside = c.contains_recipe == true
        _collections.value = _collections.value?.map { if (it.id == c.id) it.copy(contains_recipe = !inside) else it }
        act(tr("Carnet non modifié")) {
            if (inside) repo.removeFromCollection(c.id, id) else repo.addToCollection(c.id, id)
        }
    }

    fun createCollection(name: String) {
        val id = _recipe.value?.id ?: return
        if (name.isBlank()) return
        act(tr("Création impossible")) {
            val c = repo.createCollection(name, "📒")
            repo.addToCollection(c.id, id)
            _collections.value = repo.getCollections(id)
        }
    }

    /** Enregistre une modification à la main (titre, ingrédients, étapes…), puis [onDone]. */
    fun saveEdits(fields: Map<String, Any?>, onDone: () -> Unit = {}) {
        val id = _recipe.value?.id ?: return
        viewModelScope.launch {
            _saving.value = true
            try {
                setRecipe(repo.updateRecipe(id, fields))
                onDone()
            } catch (e: Exception) { _error.value = tr("Modifications non enregistrées : {0}", repo.describe(e)) }
            finally { _saving.value = false }
        }
    }

    fun rename(title: String, onDone: () -> Unit) {
        val clean = title.trim().replace(Regex("""\s+"""), " ")
        if (clean.isEmpty() || clean == _recipe.value?.title) { onDone(); return }
        saveEdits(mapOf("title" to clean), onDone)
    }

    fun loadTags() {
        viewModelScope.launch {
            try { _allTags.value = repo.getTags() } catch (_: Exception) {}
        }
    }

    fun setCategory(category: String?) {
        saveEdits(mapOf("category" to category))
    }

    fun setTags(tags: List<String>, onDone: () -> Unit = {}) {
        saveEdits(mapOf("tags" to tags)) {
            loadTags()
            onDone()
        }
    }

    fun clearError() { _error.value = null }

    fun setNotesDraft(s: String) { _notesDraft.value = s }

    fun saveNotes() {
        val id = _recipe.value?.id ?: return
        val notes = _notesDraft.value ?: return
        viewModelScope.launch {
            _notesSaving.value = true
            try {
                repo.updateNotes(id, notes)
                _recipe.value = _recipe.value?.copy(notes = notes)
            } catch (e: Exception) { _error.value = tr("Notes non enregistrées : {0}", repo.describe(e)) }
            finally { _notesSaving.value = false }
        }
    }
}
