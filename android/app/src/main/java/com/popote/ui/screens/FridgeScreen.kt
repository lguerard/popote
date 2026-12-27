package com.popote.ui.screens

import com.popote.data.tr
import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.popote.data.GenerateShoppingRequest
import com.popote.data.PantryItem
import com.popote.data.PantryMatch
import com.popote.data.RecipeRepository
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.imageUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FridgeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)
    // Avant, le frigo était gardé dans le téléphone : son contenu rejoint le
    // compte à la première ouverture.
    private val prefs = app.getSharedPreferences("frigo", Context.MODE_PRIVATE)

    private val _items = MutableStateFlow<List<PantryItem>?>(null)
    /** null tant que le serveur n'a pas répondu. */
    val items: StateFlow<List<PantryItem>?> = _items.asStateFlow()
    private val _results = MutableStateFlow<List<PantryMatch>?>(null)
    val results: StateFlow<List<PantryMatch>?> = _results.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun refresh() = lancer {
        val anciens = decouper(prefs.getString("items", "").orEmpty())
        _items.value = if (anciens.isEmpty()) repo.getPantry() else repo.addPantry(anciens).also { prefs.edit().remove("items").apply() }
    }

    private fun decouper(text: String) = text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** En cas d'échec, l'écran revient à ce que dit le serveur. */
    private fun lancer(action: suspend () -> Unit) {
        viewModelScope.launch {
            try { action(); _error.value = null }
            catch (e: Exception) {
                _error.value = repo.describe(e)
                runCatching { repo.getPantry() }.onSuccess { _items.value = it }
            }
        }
    }

    fun add(text: String) {
        val noms = decouper(text)
        if (noms.isNotEmpty()) lancer { _items.value = repo.addPantry(noms) }
    }

    fun remove(item: PantryItem) {
        _items.value = _items.value?.minus(item)
        lancer { repo.deletePantry(item.id) }
    }

    fun toggleSoon(item: PantryItem) {
        _items.value = _items.value?.map { if (it.id == item.id) it.copy(use_soon = !it.use_soon) else it }
        lancer { repo.setPantryUseSoon(item.id, !item.use_soon) }
    }

    fun clear() {
        _items.value = emptyList()
        _results.value = null
        lancer { repo.clearPantry() }
    }

    /** Recettes dont les ingrédients manquants viennent d'être ajoutés aux courses. */
    private val _ajoutees = MutableStateFlow<Set<String>>(emptySet())
    val ajoutees: StateFlow<Set<String>> = _ajoutees.asStateFlow()
    // Le réglage de la recherche affichée.
    private var selEtPoivre = true

    fun addMissing(recipeId: String) = lancer {
        repo.generateShopping(GenerateShoppingRequest(listOf(recipeId), replace = false, pantry = "skip", assume_staples = selEtPoivre))
        _ajoutees.value += recipeId
    }

    fun search(assumeStaples: Boolean) {
        selEtPoivre = assumeStaples
        _ajoutees.value = emptySet()
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try { _results.value = repo.whatToCook(assumeStaples) }
            catch (e: Exception) { _error.value = repo.describe(e) }
            finally { _loading.value = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FridgeScreen(onRecipeClick: (String) -> Unit, vm: FridgeViewModel = viewModel()) {
    val frigo by vm.items.collectAsState()
    val pantry = frigo.orEmpty()
    val results by vm.results.collectAsState()
    val ajoutees by vm.ajoutees.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    var input by remember { mutableStateOf("") }
    var countStaples by remember { mutableStateOf(false) }
    val server = LocalServerUrl.current
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose {} }

    Scaffold(topBar = { TopAppBar(title = { Text(tr("🧊 Qu'est-ce que je cuisine ?")) }) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(tr("Indiquez ce que vous avez sous la main : vos recettes sont classées selon ce qu'il manque."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(tr("tomates, œufs, feta…")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.add(input); input = "" }),
                    trailingIcon = {
                        IconButton(onClick = { vm.add(input); input = "" }, enabled = input.isNotBlank()) {
                            Icon(Icons.Default.Add, tr("Ajouter"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (frigo == null && error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (pantry.isNotEmpty()) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pantry.forEach { entry ->
                            InputChip(
                                selected = entry.use_soon, onClick = { vm.toggleSoon(entry) },
                                label = { Text(if (entry.use_soon) "⏳ ${entry.name}" else entry.name) },
                                trailingIcon = {
                                    IconButton(onClick = { vm.remove(entry) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Close, tr("Retirer {0}", entry.name), Modifier.size(18.dp))
                                    }
                                },
                            )
                        }
                        TextButton(onClick = vm::clear) { Text(tr("Tout vider"), color = MaterialTheme.colorScheme.error) }
                    }
                    Text(tr("Touchez un ingrédient pour le marquer « à consommer vite » ⏳ : les recettes qui l'utilisent passent devant."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = countStaples, onCheckedChange = { countStaples = it })
                    Text(tr("Je n'ai pas forcément sel, poivre et huile"), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Button(
                    onClick = { vm.search(assumeStaples = !countStaples) },
                    enabled = pantry.isNotEmpty() && !loading,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text(tr("Trouver des recettes"))
                }
            }
            if (error != null) {
                item { Text(error!!, color = MaterialTheme.colorScheme.error) }
            }
            val list = results
            if (list != null && list.isEmpty()) {
                item {
                    Text(tr("Aucune recette n'utilise ces ingrédients."), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp))
                }
            }
            if (list != null) {
                items(list, key = { it.recipe.id }) { match ->
                    val missing = match.missing.orEmpty()
                    Card(onClick = { onRecipeClick(match.recipe.id) }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val image = imageUrl(match.recipe.thumbnail_url, server)
                            if (image != null) {
                                AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(72.dp).clip(MaterialTheme.shapes.medium))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(match.recipe.affichee().title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = if (missing.isEmpty()) MaterialTheme.colorScheme.tertiaryContainer
                                        else MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(if (missing.isEmpty()) tr("Tout est là !") else tr("Il manque {0}", missing.size),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                }
                                LinearProgressIndicator(progress = { match.coverage.toFloat() }, modifier = Modifier.fillMaxWidth())
                                val vite = match.use_soon.orEmpty()
                                if (vite.isNotEmpty()) Text("⏳ " + tr("Utilise : {0}", vite.joinToString(", ")), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("✓ " + match.matched.orEmpty().joinToString(", "), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (missing.isNotEmpty()) Text("✗ " + missing.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (missing.isNotEmpty()) {
                            val fait = match.recipe.id in ajoutees
                            TextButton(onClick = { vm.addMissing(match.recipe.id) }, enabled = !fait, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(when {
                                    fait -> "✓ " + tr("Ajouté aux courses")
                                    missing.size == 1 -> "🛒 " + tr("Ajouter l'ingrédient manquant aux courses")
                                    else -> "🛒 " + tr("Ajouter les {0} ingrédients manquants aux courses", missing.size)
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
