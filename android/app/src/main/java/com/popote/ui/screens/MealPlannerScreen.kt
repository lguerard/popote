package com.popote.ui.screens

import com.popote.data.Langue
import com.popote.data.tr
import android.app.Application
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.popote.data.GenerateShoppingRequest
import com.popote.data.MealPlan
import com.popote.data.MealPlanCreate
import com.popote.data.MealSuggestion
import com.popote.data.NutritionSummary
import com.popote.data.Recipe
import com.popote.data.RecipeRepository
import com.popote.data.SuggestMealsRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

class MealPlannerViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)
    private val _plans = MutableStateFlow<List<MealPlan>>(emptyList())
    val plans: StateFlow<List<MealPlan>> = _plans.asStateFlow()
    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()
    private val _weekOffset = MutableStateFlow(0)
    val weekOffset: StateFlow<Int> = _weekOffset.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _bilan = MutableStateFlow<NutritionSummary?>(null)
    val bilan: StateFlow<NutritionSummary?> = _bilan.asStateFlow()

    /** « Remplir les jours libres » en cours ; null = fenêtre fermée. */
    private val _remplissage = MutableStateFlow<Remplissage?>(null)
    val remplissage: StateFlow<Remplissage?> = _remplissage.asStateFlow()

    init { loadAll() }

    fun prevWeek() { _weekOffset.value--; loadAll() }
    fun nextWeek() { _weekOffset.value++; loadAll() }
    fun thisWeek() { _weekOffset.value = 0; loadAll() }

    private fun weekDates(): List<LocalDate> {
        val monday = LocalDate.now().with(java.time.DayOfWeek.MONDAY).plusWeeks(_weekOffset.value.toLong())
        return (0..6).map { monday.plusDays(it.toLong()) }
    }

    fun getWeekDates() = weekDates()

    private fun loadAll() {
        viewModelScope.launch {
            try {
                val dates = weekDates()
                val fmt = DateTimeFormatter.ISO_LOCAL_DATE
                _plans.value = repo.getMealPlans(dates.first().format(fmt), dates.last().format(fmt))
                _error.value = null
                // En plus : un serveur plus ancien n'a pas ce bilan.
                _bilan.value = try {
                    repo.getMealNutrition(dates.first().format(fmt), dates.last().format(fmt))
                } catch (_: Exception) { null }
            } catch (e: Exception) { _error.value = e.message ?: tr("Erreur de connexion") }
        }
    }

    fun retry() { loadAll() }

    fun loadRecipes(search: String = "") {
        viewModelScope.launch {
            try { _recipes.value = repo.getRecipes(search = search.ifBlank { null }) }
            catch (_: Exception) {}
        }
    }

    fun addMeal(date: LocalDate, mealType: String, recipe: Recipe) {
        viewModelScope.launch {
            try {
                repo.createMealPlan(MealPlanCreate(
                    date = date.format(DateTimeFormatter.ISO_LOCAL_DATE),
                    meal_type = mealType,
                    recipe_id = recipe.id,
                    recipe_title = recipe.title,
                    recipe_thumbnail = recipe.thumbnail_url,
                ))
                loadAll()
            } catch (_: Exception) {}
        }
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Tous les ingrédients des repas de la semaine affichée, rangés par rayon. */
    fun weeklyShopping(replace: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                val dates = weekDates()
                val fmt = DateTimeFormatter.ISO_LOCAL_DATE
                repo.generateShopping(GenerateShoppingRequest(
                    date_from = dates.first().format(fmt), date_to = dates.last().format(fmt), replace = replace,
                ))
                onDone()
            } catch (e: Exception) { _message.value = repo.describe(e) }
        }
    }

    fun clearMessage() { _message.value = null }

    /** Jours de la semaine affichée qu'on peut encore remplir (jamais le passé). */
    fun joursAVenir(): List<LocalDate> = weekDates().filter { it >= LocalDate.now() }

    fun ouvrirRemplissage() { _remplissage.value = Remplissage() }
    fun fermerRemplissage() { _remplissage.value = null }
    fun changerCriteres(criteres: CriteresSemaine) { _remplissage.value = _remplissage.value?.copy(criteres = criteres) }
    fun retourCriteres() { _remplissage.value = _remplissage.value?.let { Remplissage(it.criteres) } }
    fun retirerIdee(idee: MealSuggestion) { _remplissage.value = _remplissage.value?.let { it.copy(idees = it.idees?.minus(idee)) } }

    private fun demande(c: CriteresSemaine, du: String, au: String, repas: List<String>, exclure: Set<String> = emptySet()) =
        SuggestMealsRequest(du, au, repas, c.minutes, c.jamais, exclure.toList())

    fun proposer() = remplir { etat ->
        val jours = joursAVenir().map { it.toString() }
        val idees = repo.suggestMeals(demande(etat.criteres, jours.first(), jours.last(), etat.criteres.repas.toList()))
        val pris = _plans.value.map { it.date to it.meal_type }.toSet()
        etat.copy(
            idees = idees, vues = idees.map { it.recipe_id }.toSet(), sansAutre = null,
            complet = jours.all { jour -> etat.criteres.repas.all { (jour to it) in pris } },
        )
    }

    fun autreIdee(idee: MealSuggestion) = remplir { etat ->
        val autre = repo.suggestMeals(demande(etat.criteres, idee.date, idee.date, listOf(idee.meal_type), etat.vues)).firstOrNull()
        if (autre == null) etat.copy(sansAutre = idee)
        else etat.copy(idees = etat.idees?.map { if (it == idee) autre else it }, vues = etat.vues + autre.recipe_id)
    }

    /** Un par un : ceux déjà ajoutés quittent la liste, un échec se reprend. */
    fun ajouterIdees() = remplir { depart ->
        try {
            depart.idees.orEmpty().forEach { i ->
                repo.createMealPlan(MealPlanCreate(i.date, i.meal_type, i.recipe_id, i.recipe_title, i.recipe_thumbnail))
                retirerIdee(i)
            }
        } finally { loadAll() }
        null
    }

    private fun remplir(action: suspend (Remplissage) -> Remplissage?) {
        val depart = _remplissage.value?.takeIf { !it.occupe } ?: return
        _remplissage.value = depart.copy(occupe = true, erreur = null)
        viewModelScope.launch {
            val suite = try { action(depart) } catch (e: Exception) {
                _remplissage.value?.copy(occupe = false, erreur = repo.describe(e))
            }
            // Fenêtre fermée entre-temps : ne pas la rouvrir.
            if (_remplissage.value != null) _remplissage.value = suite?.copy(occupe = false)
        }
    }

    fun removeMeal(id: String) {
        viewModelScope.launch {
            try { repo.deleteMealPlan(id); loadAll() } catch (_: Exception) {}
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealPlannerScreen(
    onBack: () -> Unit,
    onRecipeClick: (String) -> Unit = {},
    onCookTogether: (String, String) -> Unit = { _, _ -> },
    onShoppingReady: () -> Unit = {},
    vm: MealPlannerViewModel = viewModel(),
) {
    val message by vm.message.collectAsState()
    var askReplace by remember { mutableStateOf(false) }
    val plans by vm.plans.collectAsState()
    val recipes by vm.recipes.collectAsState()
    val weekOffset by vm.weekOffset.collectAsState()
    val error by vm.error.collectAsState()
    val days = vm.getWeekDates()
    val bilan by vm.bilan.collectAsState()
    val remplissage by vm.remplissage.collectAsState()
    var picker by remember { mutableStateOf<Pair<LocalDate, String>?>(null) }
    var pickerSearch by remember { mutableStateOf("") }

    LaunchedEffect(picker) { if (picker != null) vm.loadRecipes(pickerSearch) }
    LaunchedEffect(pickerSearch) { if (picker != null) vm.loadRecipes(pickerSearch) }

    val MEALS = listOf("petit-déjeuner" to tr("☕ Matin"), "déjeuner" to tr("🍽️ Midi"), "dîner" to tr("🌙 Soir"), "snack" to tr("🥨 Snack"))

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("📅 Planning")) },
                actions = {
                    IconButton(onClick = { askReplace = true }, enabled = plans.isNotEmpty()) {
                        Icon(Icons.Default.ShoppingCart, tr("Courses de la semaine"))
                    }
                    TextButton(onClick = vm::prevWeek) { Text("←") }
                    TextButton(onClick = vm::thisWeek) { Text(tr("Auj.")) }
                    TextButton(onClick = vm::nextWeek) { Text("→") }
                },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
        if (message != null) {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message!!, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = vm::clearMessage) { Text(tr("OK")) }
                }
            }
        }
        if (error != null) {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error!!, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = vm::retry) { Text(tr("Réessayer")) }
                }
            }
        }
        if (vm.joursAVenir().isNotEmpty()) {
            FilledTonalButton(onClick = vm::ouvrirRemplissage, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("✨ " + tr("Remplir les jours libres"))
            }
        }
        bilan?.takeIf { it.days.isNotEmpty() }?.let { BilanSemaine(it) }
        // Horizontal scrollable weekly view
        Row(Modifier.fillMaxWidth().weight(1f).horizontalScroll(rememberScrollState())) {
            // Meal type labels
            Column(Modifier.width(80.dp)) {
                Spacer(Modifier.height(68.dp))
                MEALS.forEach { (_, label) ->
                    Box(Modifier.height(100.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // Day columns
            days.forEach { day ->
                Column(Modifier.width(140.dp)) {
                    // Day header
                    val isToday = day == LocalDate.now()
                    Box(Modifier.height(68.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Langue.locale).replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text("${day.dayOfMonth}/${day.monthValue}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            bilan?.days?.find { it.date == day.toString() }?.takeIf { it.missing < it.meals }?.let {
                                // « + » : un repas au moins n'a pas ses valeurs.
                                Text("${it.calories}${if (it.missing > 0) "+" else ""} kcal", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    MEALS.forEach { (mealType, _) ->
                        val cell = plans.filter { it.date == day.format(DateTimeFormatter.ISO_LOCAL_DATE) && it.meal_type == mealType }
                        Box(Modifier.height(100.dp).fillMaxWidth().padding(2.dp)) {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                cell.forEach { plan ->
                                    // Toucher ouvre la recette ; la croix retire le repas (avant,
                                    // un simple toucher le supprimait, sans confirmation).
                                    Card(
                                        onClick = { onRecipeClick(plan.recipe_id) },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(plan.recipe_title ?: tr("Recette"), style = MaterialTheme.typography.labelSmall,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(4.dp))
                                            IconButton(onClick = { vm.removeMeal(plan.id) }, modifier = Modifier.size(24.dp)) {
                                                Icon(Icons.Default.Close, tr("Retirer ce repas"), modifier = Modifier.size(12.dp))
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IconButton(onClick = { picker = Pair(day, mealType); pickerSearch = "" }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Add, tr("Ajouter un repas"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    val (a, b) = cell.map { it.recipe_id }.let { it.getOrNull(0) to it.getOrNull(1) }
                                    if (cell.size == 2 && a != null && b != null && a != b) {
                                        IconButton(onClick = { onCookTogether(a, b) }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Default.Restaurant, tr("Cuisiner les deux"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    remplissage?.let {
        FillWeekDialog(it, vm::changerCriteres, vm::proposer, vm::autreIdee, vm::retirerIdee, vm::retourCriteres, vm::ajouterIdees, vm::fermerRemplissage)
    }

    if (askReplace) {
        AlertDialog(
            onDismissRequest = { askReplace = false },
            title = { Text(tr("Courses de la semaine")) },
            text = { Text(tr("Générer la liste avec les ingrédients de tous les repas de cette semaine ?")) },
            confirmButton = {
                Button(onClick = { askReplace = false; vm.weeklyShopping(replace = true, onDone = onShoppingReady) }) {
                    Text(tr("Remplacer la liste"))
                }
            },
            dismissButton = {
                TextButton(onClick = { askReplace = false; vm.weeklyShopping(replace = false, onDone = onShoppingReady) }) {
                    Text(tr("Ajouter à la liste"))
                }
            },
        )
    }

    // Recipe picker dialog
    if (picker != null) {
        AlertDialog(
            onDismissRequest = { picker = null },
            title = { Text(tr("Ajouter une recette")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pickerSearch, onValueChange = { pickerSearch = it },
                        placeholder = { Text(tr("Rechercher…")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(recipes, key = { it.id }) { r ->
                            TextButton(onClick = { picker?.let { (d, m) -> vm.addMeal(d, m, r) }; picker = null },
                                modifier = Modifier.fillMaxWidth()) {
                                Text(r.affichee().title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picker = null }) { Text(tr("Fermer")) } },
        )
    }
}

/** Moyenne de la semaine affichée, pour une personne. */
@Composable
internal fun BilanSemaine(bilan: NutritionSummary) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        bilan.average?.let {
            Text(
                if (bilan.average_days > 1) tr("{0} kcal par jour en moyenne ({1} jours complets)", it.calories, bilan.average_days)
                else tr("{0} kcal sur un jour complet", it.calories),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(tr("Protéines {0} g · glucides {1} g · lipides {2} g", it.proteins, it.carbs, it.fat), style = MaterialTheme.typography.bodySmall)
        }
        Text(
            tr("Pour une personne : une portion de chaque repas prévu. Estimations.") +
                if (bilan.days.any { it.missing > 0 }) " " + tr("« + » : un repas n'a pas ses valeurs.") else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
