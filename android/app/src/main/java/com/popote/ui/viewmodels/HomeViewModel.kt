package com.popote.ui.viewmodels

import com.popote.data.tr
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.popote.data.BulkThumbnailStatus
import com.popote.data.HomeBlock
import com.popote.data.Recipe
import com.popote.data.Repas
import com.popote.data.repasDuJour
import com.popote.data.RecipeRepository
import com.popote.data.homeBlocks
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Le haut de l'accueil : le repas prévu, les courses, la semaine. */
data class Dashboard(
    /** Les repas d'aujourd'hui, dans l'ordre de la journée (vide tant que rien n'est lu). */
    val repas: List<Repas> = emptyList(),
    /** Rang de celui à montrer d'abord : le prochain. */
    val prochain: Int = 0,
    /** Articles de la liste de courses pas encore cochés (null : liste pas lue). */
    val shoppingLeft: Int? = null,
    /** Pour les 7 jours à venir : un dîner est-il prévu ? */
    val weekDinners: List<Boolean> = emptyList(),
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)

    /**
     * Blocs affichés au-dessus des recettes ; null tant que les réglages ne
     * sont pas lus. Gardés ici plutôt que relus par l'écran : au retour sur
     * l'accueil, ils sont là dès la première image, sans saut ni position de
     * défilement restaurée sur le mauvais élément.
     */
    val blocks: StateFlow<Set<HomeBlock>?> = app.homeBlocks()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _dashboard = MutableStateFlow(Dashboard())
    val dashboard: StateFlow<Dashboard> = _dashboard.asStateFlow()

    /** Repas du jour choisi avec les boutons ; null : le prochain. */
    val repasChoisi = MutableStateFlow<String?>(null)

    private var dashboardJob: Job? = null

    /**
     * Relu à chaque retour sur l'accueil : le planning ou les courses ont pu
     * changer. Seulement ce que les blocs affichés montrent : tout masqué,
     * aucun appel au serveur.
     */
    fun loadDashboard(shown: Set<HomeBlock>) {
        val tonight = HomeBlock.TONIGHT in shown
        val week = HomeBlock.WEEK in shown
        val shoppingShown = HomeBlock.SHOPPING in shown
        // Un chargement lancé avec d'autres blocs ne doit pas écraser celui-ci en finissant après lui.
        dashboardJob?.cancel()
        if (!tonight && !week && !shoppingShown) return
        dashboardJob = viewModelScope.launch {
            val today = LocalDate.now()
            val plans = if (tonight || week) {
                runCatching { repo.getMealPlans(today.toString(), today.plusDays(6).toString()) }.getOrNull()
            } else null
            val todays = plans.orEmpty().filter { it.date == today.toString() }
            // Un plat dont la recette ne se charge pas (effacée, hors ligne) n'est pas montré.
            val recettes = if (tonight) todays.map { it.recipe_id }.distinct()
                .map { id -> async { id to runCatching { repo.getRecipe(id) }.getOrNull() } }.awaitAll().toMap() else emptyMap()
            val (repas, prochain) = repasDuJour(todays.filter { recettes[it.recipe_id] != null }, LocalTime.now().hour)
            val shopping = if (shoppingShown) runCatching { repo.getShoppingItems() }.getOrNull() else null
            // runCatching avale aussi l'annulation : sans ça, un chargement
            // annulé arriverait quand même jusqu'ici, avec des trous.
            ensureActive()
            _dashboard.value = Dashboard(
                repas = repas.map { it.copy(recette = recettes[it.plan?.recipe_id]) },
                prochain = prochain,
                shoppingLeft = shopping?.items?.count { !it.checked },
                weekDinners = if (plans == null) emptyList() else (0L..6L).map { d ->
                    val day = today.plusDays(d).toString()
                    plans.any { it.date == day && it.meal_type == "dîner" }
                },
            )
        }
    }

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _search = MutableStateFlow("")
    val search: StateFlow<String> = _search.asStateFlow()

    private val _category = MutableStateFlow<String?>(null)
    val category: StateFlow<String?> = _category.asStateFlow()

    private val _maxTime = MutableStateFlow<Int?>(null)
    val maxTime: StateFlow<Int?> = _maxTime.asStateFlow()

    private val _sourceType = MutableStateFlow<String?>(null)
    val sourceType: StateFlow<String?> = _sourceType.asStateFlow()

    // "favorites" | "never_cooked" | "cook_again" | "shared" | null
    private val _history = MutableStateFlow<String?>(null)
    val history: StateFlow<String?> = _history.asStateFlow()

    private val _sort = MutableStateFlow("recent")
    val sort: StateFlow<String> = _sort.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val serverUrl = repo.serverUrl.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private var premierChargement = true

    init {
        viewModelScope.launch {
            combine(
                combine(_search.debounce(400), _category, _maxTime) { _, _, _ -> Unit },
                combine(_sourceType, _history, _sort) { _, _, _ -> Unit },
            ) { _, _ -> Unit }.collect { load() }
        }
        // Autre langue de compte : le serveur renvoie d'autres traductions.
        viewModelScope.launch { repo.langue.drop(1).collect { load() } }
    }

    fun load(pullToRefresh: Boolean = false) {
        viewModelScope.launch {
            // Au démarrage, la copie du téléphone tout de suite : loin de la
            // maison, un serveur injoignable met 15 s à se déclarer.
            if (premierChargement) {
                premierChargement = false
                repo.recettesGardees()?.let { _recipes.value = it }
            }
            if (pullToRefresh) _refreshing.value = true
            // Pas de grand spinner quand une liste est déjà affichée : elle
            // reste visible le temps de la mise à jour.
            else if (_recipes.value.isEmpty()) _isLoading.value = true
            _error.value = null
            try {
                val h = _history.value
                _recipes.value = repo.getRecipes(
                    search = _search.value.ifBlank { null },
                    category = _category.value,
                    sourceType = _sourceType.value,
                    maxTime = _maxTime.value,
                    favoritesOnly = h == "favorites",
                    neverCooked = h == "never_cooked",
                    cookAgain = h == "cook_again",
                    shared = h == "shared",
                    sort = _sort.value.takeIf { it != "recent" },
                )
            } catch (e: Exception) {
                _error.value = repo.describe(e)
            } finally {
                _isLoading.value = false
                _refreshing.value = false
            }
        }
    }

    fun setHistory(h: String?) { _history.value = h }
    fun setSort(s: String) { _sort.value = s }
    fun setSourceType(s: String?) { _sourceType.value = s }

    fun onSearchChange(q: String) { _search.value = q }
    fun setCategory(c: String?) { _category.value = c }
    fun setMaxTime(t: Int?) { _maxTime.value = t }
    fun resetFilters() {
        _category.value = null
        _maxTime.value = null
        _sourceType.value = null
        _history.value = null
    }

    fun toggleFavorite(id: String) {
        val current = _recipes.value.find { it.id == id } ?: return
        val toggled = !current.is_favorite
        _recipes.value = _recipes.value.map { if (it.id == id) it.copy(is_favorite = toggled) else it }
        viewModelScope.launch {
            try {
                val updated = repo.toggleFavorite(id)
                _recipes.value = _recipes.value.map { if (it.id == id) updated else it }
            } catch (_: Exception) {
                _recipes.value = _recipes.value.map { if (it.id == id) it.copy(is_favorite = current.is_favorite) else it }
            }
        }
    }

    private val _thumbnailStatus = MutableStateFlow<BulkThumbnailStatus?>(null)
    val thumbnailStatus: StateFlow<BulkThumbnailStatus?> = _thumbnailStatus.asStateFlow()

    private var thumbnailPollJob: Job? = null

    fun loadThumbnailStatus() {
        viewModelScope.launch {
            val previous = _thumbnailStatus.value?.generating ?: 0
            val updated = runCatching { repo.getBulkThumbnailStatus() }.getOrNull() ?: return@launch
            _thumbnailStatus.value = updated
            if (updated.generating < previous) load()
            if (updated.generating > 0 && thumbnailPollJob?.isActive != true) {
                startThumbnailPolling()
            }
        }
    }

    private fun startThumbnailPolling() {
        thumbnailPollJob?.cancel()
        thumbnailPollJob = viewModelScope.launch {
            while (true) {
                delay(4000)
                val previous = _thumbnailStatus.value?.generating ?: 0
                val updated = runCatching { repo.getBulkThumbnailStatus() }.getOrNull() ?: continue
                _thumbnailStatus.value = updated
                if (updated.generating < previous) load()
                if (updated.generating == 0) break
            }
        }
    }

    fun regenerateAllThumbnails() {
        viewModelScope.launch {
            try {
                val updated = repo.regenerateAllThumbnails()
                _thumbnailStatus.value = updated
                if (updated.generating > 0) startThumbnailPolling()
            } catch (e: Exception) {
                _error.value = repo.describe(e)
            }
        }
    }

    fun deleteRecipe(id: String) {
        viewModelScope.launch {
            try {
                repo.deleteRecipe(id)
                _recipes.value = _recipes.value.filter { it.id != id }
                loadThumbnailStatus()
            } catch (e: Exception) {
                _error.value = tr("Erreur lors de la suppression")
            }
        }
    }
}
