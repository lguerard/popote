package com.popote.ui.screens

import com.popote.data.tr
import com.popote.data.pluriel
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.SubcomposeAsyncImage
import com.popote.ui.components.RecipePlaceholder
import com.popote.data.Account
import com.popote.data.CookLog
import com.popote.data.Ingredient
import com.popote.data.Nutrition
import com.popote.data.Recipe
import com.popote.data.RecipeCollection
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.Stars
import com.popote.data.HorsLigne
import com.popote.data.formatIsoDate
import com.popote.ui.components.BandeauHorsLigne
import com.popote.ui.components.formatSeconds
import com.popote.ui.components.imageIngredient
import com.popote.ui.components.imageUrl
import com.popote.ui.components.formatScale
import com.popote.ui.components.parseAmount
import com.popote.ui.components.parseFraction
import com.popote.ui.components.scaleFor
import com.popote.ui.components.scaleQty
import com.popote.ui.components.sectionStart
import com.popote.ui.components.RecipePartTitle
import com.popote.ui.components.isLocalServer
import com.popote.ui.components.openMyFitnessPal
import com.popote.ui.components.parseStepSeconds
import com.popote.ui.components.shareText
import com.popote.ui.viewmodels.RecipeDetailViewModel
import java.time.LocalDate
import kotlin.math.roundToInt

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    recipeId: String,
    onBack: () -> Unit,
    // Ouvre l'assistant avec cette recette comme sujet (« cette recette »),
    // avec ou sans question déjà posée (ex. « par quoi remplacer les œufs ? »).
    onAskAssistant: (Recipe, String?) -> Unit = { _, _ -> },
    onWithAnother: (Recipe, scale: Double) -> Unit = { _, _ -> },
    // Ouverte depuis « Cuisiner » sur l'accueil : directement en mode cuisine,
    // pour ce nombre de portions.
    startCooking: Boolean = false,
    startServings: Int? = null,
    refreshKey: Long = 0L,
    vm: RecipeDetailViewModel = viewModel(),
) {
    // [original] pour modifier, [recipe] pour afficher (traduite si besoin).
    val original by vm.recipe.collectAsState()
    val recipe = remember(original) { original?.affichee() }
    val aJour by vm.aJour.collectAsState()
    val error by vm.error.collectAsState()
    val nutritionLoading by vm.nutritionLoading.collectAsState()
    val notesDraft by vm.notesDraft.collectAsState()
    val notesSaving by vm.notesSaving.collectAsState()
    val history by vm.history.collectAsState()
    val collections by vm.collections.collectAsState()
    val allTags by vm.allTags.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val sendResult by vm.sendResult.collectAsState()
    var showSend by remember { mutableStateOf(false) }
    var showMfp by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showCookedDialog by remember { mutableStateOf(false) }
    var showReextractDialog by remember { mutableStateOf(false) }
    var showCollections by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showTagsDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var cookingMode by rememberSaveable { mutableStateOf(startCooking) }
    var askIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var editing by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    val saving by vm.saving.collectAsState()
    // Partagé avec le mode cuisine : il affiche les quantités pour ces portions.
    var scale by rememberSaveable { mutableDoubleStateOf(1.0) }

    val context = LocalContext.current

    // Écran toujours allumé en mode cuisine
    DisposableEffect(cookingMode) {
        val window = (context as? ComponentActivity)?.window
        if (cookingMode) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(recipeId, refreshKey) { vm.load(recipeId) }
    // Portions choisies sur l'accueil : appliquées une fois la recette chargée.
    var servingsApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(recipe?.servings) {
        val base = recipe?.servings
        if (!servingsApplied && startServings != null && base != null && base > 0) {
            scale = startServings.toDouble() / base
            servingsApplied = true
        }
    }

    if (cookingMode && recipe != null) {
        CookingModeOverlay(
            recipe = recipe!!,
            scale = scale,
            onExit = { cookingMode = false },
            onCooked = { rating ->
                vm.markCooked(LocalDate.now(), rating, null)
                cookingMode = false
            },
        )
        return
    }

    askIngredient?.let { ing ->
        recipe?.let { r ->
            IngredientAssistSheet(
                ingredient = ing,
                amount = listOfNotNull(scaleQty(ing.quantity, scale), ing.unit).joinToString(" "),
                servings = r.servings?.let { (it * scale).roundToInt() },
                onDismiss = { askIngredient = null },
                onAsk = { question ->
                    askIngredient = null
                    onAskAssistant(r, question)
                },
            )
        }
    }

    if (editing && recipe != null) {
        RecipeEditScreen(
            recipe = original!!,
            saving = saving,
            error = error,
            onDismissError = vm::clearError,
            onCancel = { vm.clearError(); editing = false },
            onSave = { fields -> vm.saveEdits(fields) { editing = false } },
        )
        return
    }

    if (showRename && recipe != null) {
        RenameDialog(
            current = original!!.title,
            saving = saving,
            error = error,
            onDismiss = { vm.clearError(); showRename = false },
            onConfirm = { title -> vm.rename(title) { showRename = false } },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(tr("Supprimer la recette ?")) },
            text = { Text(tr("Cette action est irréversible.")) },
            confirmButton = {
                TextButton(
                    onClick = { vm.delete(recipeId) { onBack() } },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(tr("Supprimer")) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text(tr("Annuler")) } },
        )
    }

    if (showCookedDialog) {
        CookedDialog(
            onDismiss = { showCookedDialog = false },
            onConfirm = { date, rating, comment ->
                vm.markCooked(date, rating, comment)
                showCookedDialog = false
            },
        )
    }

    if (showReextractDialog && recipe != null) {
        ReextractDialog(
            hasLocalImage = recipe!!.thumbnail_url?.startsWith("/media/") == true,
            onDismiss = { showReextractDialog = false },
            onConfirm = { replaceImage ->
                vm.reextract(replaceImage)
                showReextractDialog = false
            },
        )
    }

    if (showCollections) {
        CollectionsSheet(
            collections = collections,
            onToggle = vm::toggleCollection,
            onCreate = vm::createCollection,
            onDismiss = { showCollections = false },
        )
    }

    if (showCategoryDialog && original != null) {
        CategoryPickerDialog(
            current = original!!.category,
            onDismiss = { showCategoryDialog = false },
            onSelect = { cat ->
                vm.setCategory(cat)
                showCategoryDialog = false
            },
        )
    }

    if (showTagsDialog && original != null) {
        TagEditorDialog(
            initialTags = original!!.tags,
            suggestions = allTags.map { it.tag },
            saving = saving,
            onDismiss = { showTagsDialog = false },
            onSave = { nextTags -> vm.setTags(nextTags) { showTagsDialog = false } },
        )
    }

    if (showSend) {
        SendToAccountSheet(
            accounts = accounts,
            result = sendResult,
            onSend = vm::sendTo,
            onDismiss = { showSend = false },
        )
    }

    if (showMfp && recipe != null) {
        MyFitnessPalDialog(
            recipe = recipe!!,
            scale = scale,
            onCopyLinkAndOpen = { portions ->
                vm.importLink(scale, portions) { link -> copyText(context, link); openMyFitnessPal(context) }
            },
            onDismiss = { showMfp = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // Toucher le nom pour le changer.
                    Text(
                        recipe?.title ?: tr("Recette"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = recipe != null) { showRename = true },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Retour")) }
                },
                actions = {
                    val r = recipe
                    if (r != null) {
                        IconButton(onClick = vm::toggleFavorite) {
                            Icon(
                                if (r.is_favorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                                tr("Favori"),
                                tint = if (r.is_favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.clearError(); editing = true }, enabled = aJour && !r.reextracting) {
                            Icon(Icons.Default.Edit, tr("Modifier"))
                        }
                        IconButton(onClick = {
                            vm.shareLink { link -> shareText(context, "${r.title}\n$link", tr("Partager la recette")) }
                        }) { Icon(Icons.Default.Share, tr("Partager")) }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, tr("Plus")) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(tr("Cuisiner avec une autre recette")) },
                                    leadingIcon = { Icon(Icons.Default.Restaurant, null) },
                                    onClick = { menuOpen = false; onWithAnother(r, scale) },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Modifier la recette")) },
                                    leadingIcon = { Icon(Icons.Default.Edit, null) },
                                    enabled = aJour && !r.reextracting,
                                    onClick = { menuOpen = false; vm.clearError(); editing = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Renommer")) },
                                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                                    onClick = { menuOpen = false; showRename = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Ajouter à un carnet")) },
                                    leadingIcon = { Icon(Icons.Default.CollectionsBookmark, null) },
                                    onClick = { menuOpen = false; vm.loadCollections(); showCollections = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Envoyer à un autre compte")) },
                                    leadingIcon = { Icon(Icons.Default.Group, null) },
                                    onClick = { menuOpen = false; vm.loadAccounts(); showSend = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Ajouter à MyFitnessPal")) },
                                    leadingIcon = { Icon(Icons.Default.FitnessCenter, null) },
                                    onClick = { menuOpen = false; showMfp = true },
                                )
                                if (r.source_url != null) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Réextraire depuis la source")) },
                                        leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                        enabled = !r.reextracting,
                                        onClick = { menuOpen = false; showReextractDialog = true },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(tr("Générer une image (IA)")) },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                    enabled = !r.thumbnail_generating,
                                    onClick = { menuOpen = false; vm.generateImage() },
                                )
                                if (!r.original_thumbnail_url.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Revenir à l'image d'origine")) },
                                        leadingIcon = { Icon(Icons.Default.Restore, null) },
                                        enabled = !r.thumbnail_generating,
                                        onClick = { menuOpen = false; vm.restoreImage() },
                                    )
                                }
                                if (!r.thumbnail_url.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Supprimer l'image"), color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Default.HideImage, null, tint = MaterialTheme.colorScheme.error) },
                                        enabled = !r.thumbnail_generating,
                                        onClick = { menuOpen = false; vm.deleteImage() },
                                    )
                                }
                                if (r.share_token != null) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Désactiver le lien de partage")) },
                                        leadingIcon = { Icon(Icons.Default.LinkOff, null) },
                                        onClick = { menuOpen = false; vm.revokeLink() },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(tr("Supprimer"), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menuOpen = false; showDeleteDialog = true },
                                )
                            }
                        }
                    }
                },
            )
        }
    ) { padding ->
        when {
            recipe == null && error != null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { vm.clearError(); vm.load(recipeId) }) { Text(tr("Réessayer")) }
                }
            }
            recipe == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> RecipeContent(
                recipe = recipe!!,
                scale = scale,
                onScaleChange = { scale = it },
                onRetry = if (HorsLigne.actif && !aJour) ({ vm.load(recipeId) }) else null,
                modifier = Modifier.padding(padding),
                actionError = error,
                onDismissError = vm::clearError,
                nutritionLoading = nutritionLoading,
                onAnalyzeNutrition = vm::analyzeNutrition,
                notesDraft = notesDraft ?: "",
                onNotesDraftChange = vm::setNotesDraft,
                notesSaving = notesSaving,
                onSaveNotes = vm::saveNotes,
                onStartCooking = { cookingMode = true },
                onAskAssistant = { recipe?.let { onAskAssistant(it, null) } },
                onIngredientClick = { askIngredient = it },
                onGenerateImage = vm::generateImage,
                onEditCategory = { showCategoryDialog = true },
                onEditTags = { vm.loadTags(); showTagsDialog = true },
                history = history,
                onRate = vm::setRating,
                onToggleCookAgain = vm::toggleCookAgain,
                onCooked = { showCookedDialog = true },
                onDeleteLog = vm::deleteCookLog,
            )
        }
    }
}

// ── Dialogues ─────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CategoryPickerDialog(
    current: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Catégorie")) },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CATEGORIES.filter { it.value != null }.forEach { cat ->
                    FilterChip(
                        selected = current == cat.value,
                        onClick = { onSelect(if (current == cat.value) null else cat.value) },
                        label = { Text("${cat.emoji} ${tr(cat.label)}") },
                    )
                }
                if (current != null) {
                    AssistChip(
                        onClick = { onSelect(null) },
                        label = { Text(tr("Aucune catégorie")) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Fermer")) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TagEditorDialog(
    initialTags: List<String>,
    suggestions: List<String>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val maxTags = 12
    var tags by remember { mutableStateOf(initialTags) }
    var draft by remember { mutableStateOf("") }

    fun normalize(raw: String): String =
        raw.trim().replace(Regex("""\s+"""), " ").trim(' ', '#', '.', ',', ';').lowercase().take(40).trim()

    fun addRaw(raw: String) {
        val next = tags.toMutableList()
        val seen = tags.map { normalize(it) }.toMutableSet()
        for (piece in raw.split(',')) {
            val clean = normalize(piece)
            if (clean.isNotEmpty() && seen.add(clean) && next.size < maxTags) {
                next.add(clean)
            }
        }
        tags = next
        draft = ""
    }

    val query = normalize(draft)
    val currentKeys = tags.map { normalize(it) }.toSet()
    val filteredSuggestions = suggestions
        .filter { val k = normalize(it); k.isNotEmpty() && k !in currentKeys && (query.isEmpty() || query in k) }
        .take(10)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Modifier les tags")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        tags.forEachIndexed { idx, tag ->
                            InputChip(
                                selected = true,
                                onClick = { tags = tags.filterIndexed { i, _ -> i != idx } },
                                label = { Text(tag) },
                                trailingIcon = { Icon(Icons.Default.Close, tr("Retirer"), Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (',' in it) addRaw(it) else draft = it },
                        placeholder = { Text(tr("facile, végétarien, rapide")) },
                        singleLine = true,
                        enabled = !saving && tags.size < maxTags,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { addRaw(draft) },
                        enabled = !saving && normalize(draft).isNotEmpty() && tags.size < maxTags,
                    ) {
                        Icon(Icons.Default.Add, tr("Ajouter"))
                    }
                }
                if (filteredSuggestions.isNotEmpty() && tags.size < maxTags) {
                    Text(tr("Suggestions"), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        filteredSuggestions.forEach { sugg ->
                            AssistChip(onClick = { addRaw(sugg) }, label = { Text("+ $sugg") })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(tags) }, enabled = !saving) {
                Text(if (saving) tr("Enregistrement…") else tr("Enregistrer"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Annuler")) }
        },
    )
}

@Composable
private fun RenameDialog(current: String, saving: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var title by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Renommer la recette")) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(500) },
                label = { Text(tr("Nom")) },
                singleLine = true,
                isError = title.isBlank() || error != null,
                supportingText = if (error != null) { { Text(error) } } else null,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }, enabled = title.isNotBlank() && !saving) {
                Text(if (saving) tr("Enregistrement…") else tr("Renommer"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuler")) } },
    )
}

@Composable
private fun CookedDialog(onDismiss: () -> Unit, onConfirm: (LocalDate, Int?, String?) -> Unit) {
    var daysAgo by remember { mutableIntStateOf(0) }
    var rating by remember { mutableStateOf<Int?>(null) }
    var comment by remember { mutableStateOf("") }
    val date = LocalDate.now().minusDays(daysAgo.toLong())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Je l'ai cuisinée")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to tr("Aujourd'hui"), 1 to tr("Hier"), 2 to tr("Avant-hier")).forEach { (d, label) ->
                        FilterChip(selected = daysAgo == d, onClick = { daysAgo = d }, label = { Text(label) })
                    }
                }
                Stars(rating, onChange = { rating = it })
                OutlinedTextField(
                    value = comment, onValueChange = { comment = it },
                    placeholder = { Text(tr("Un mot ? (trop salé, doubler la sauce…)")) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { onConfirm(date, rating, comment) }) { Text(tr("Enregistrer")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuler")) } },
    )
}

@Composable
private fun ReextractDialog(hasLocalImage: Boolean, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var replaceImage by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Réextraire la recette ?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Titre, ingrédients, étapes et temps seront relus depuis la source. Vos notes, avis et historique sont conservés."))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = replaceImage, onCheckedChange = { replaceImage = it })
                    Column {
                        Text(tr("Remplacer aussi l'image par celle de la source"))
                        if (hasLocalImage) Text(tr("Sinon, votre image est conservée."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(replaceImage) }) { Text(tr("Réextraire")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuler")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollectionsSheet(
    collections: List<RecipeCollection>?,
    onToggle: (RecipeCollection) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("📚 Carnets"), style = MaterialTheme.typography.titleLarge)
            when {
                collections == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                collections.isEmpty() -> Text(tr("Aucun carnet : créez le premier ci-dessous."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> collections.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = c.contains_recipe == true, onCheckedChange = { onToggle(c) })
                        Text("${c.emoji ?: "📒"} ${c.name}", Modifier.weight(1f))
                        Text("${c.recipe_count}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(tr("Nouveau carnet…")) }, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { onCreate(name); name = "" }, enabled = name.isNotBlank()) { Text(tr("Créer")) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendToAccountSheet(
    accounts: List<Account>?,
    result: String?,
    onSend: (Account) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("👥 Envoyer à un autre compte"), style = MaterialTheme.typography.titleLarge)
            Text(tr("La personne reçoit une copie de la recette, marquée « Partagée par vous ». Vos notes, avis et historique restent privés."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                accounts == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                accounts.isEmpty() -> Text(tr("Aucun autre compte sur ce serveur."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> accounts.forEach { a ->
                    OutlinedButton(onClick = { onSend(a) }, modifier = Modifier.fillMaxWidth()) { Text("👤 ${a.display_name}") }
                }
            }
            if (result != null) Text(result, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** « 200 g farine, tamisée » : le format qu'attend la saisie d'ingrédients. */
private fun ingredientLine(i: Ingredient): String {
    val main = listOfNotNull(i.quantity, i.unit, i.name).filter { it.isNotBlank() }.joinToString(" ")
    return if (main.isNotBlank() && !i.notes.isNullOrBlank()) "$main, ${i.notes}" else main
}

private fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("Popote", text))
}

@Composable
private fun MyFitnessPalDialog(
    recipe: Recipe,
    scale: Double,
    onCopyLinkAndOpen: (portions: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val localServer = isLocalServer(LocalServerUrl.current)
    // Version affichée sur la fiche : quantités × scale, portions modifiables
    // (une fournée ×2 peut être coupée en 4 parts au lieu de 8).
    val shownPortions = recipe.servings?.let { (it * scale).roundToInt().coerceAtLeast(1) }
    var portionsText by remember(shownPortions) { mutableStateOf(shownPortions?.toString() ?: "") }
    val portions = portionsText.toIntOrNull()?.takeIf { it > 0 }
    // Paramètre envoyé seulement si l'export diffère de la recette enregistrée.
    val exportPortions = portions?.takeIf { scale != 1.0 || it != recipe.servings }
    val lines = recipe.ingredients
        .map { ingredientLine(it.copy(quantity = scaleQty(it.quantity, scale))) }
        .filter { it.isNotBlank() }
        .joinToString("\n")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Ajouter à MyFitnessPal")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Popote copie la recette puis ouvre MyFitnessPal : il ne reste qu'à coller (appui long → Coller)."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (scale != 1.0) {
                    Text(tr("Version exportée : quantités {0}, comme affiché sur la fiche.", formatScale(scale)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                if (recipe.servings != null) {
                    OutlinedTextField(
                        value = portionsText,
                        onValueChange = { portionsText = it.filter(Char::isDigit).take(4) },
                        label = { Text(tr("Portions")) },
                        supportingText = { Text(tr("À changer si vous coupez la fournée autrement")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(tr("Recette complète (lien)"), fontWeight = FontWeight.SemiBold)
                Text(tr("Dans MyFitnessPal : ••• Plus → Recettes, repas et aliments → Recettes → Créer une recette → Importer depuis le Web, collez le lien."),
                    style = MaterialTheme.typography.bodySmall)
                if (localServer) {
                    Text(tr("Votre serveur Popote n'est joignable que depuis votre réseau local : MyFitnessPal ne pourra pas lire ce lien. Utilisez plutôt les ingrédients ci-dessous."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = { onCopyLinkAndOpen(exportPortions) }, enabled = !localServer, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Copier le lien et ouvrir MyFitnessPal"))
                }

                HorizontalDivider()
                Text(tr("Ingrédients seulement"), fontWeight = FontWeight.SemiBold)
                Text(tr("Créer une recette → Saisir manuellement : collez la liste") +
                    (portions?.let { tr(", indiquez {0} portion", it) + if (it > 1) "s" else "" } ?: "") +
                    tr(", puis vérifiez les aliments proposés."),
                    style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(
                    onClick = { copyText(context, lines); openMyFitnessPal(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Copier les ingrédients et ouvrir MyFitnessPal")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Fermer")) } },
    )
}

/** Ce que l'utilisateur ajuste pour recalculer toutes les quantités. */
private sealed class AmountEdit {
    object Multiplier : AmountEdit()
    object Servings : AmountEdit()
    data class Ingredient(val ingredient: com.popote.data.Ingredient) : AmountEdit()
}

/**
 * Saisie d'un multiplicateur, d'un nombre de portions ou de la quantité d'un
 * ingrédient (« 200 » g de chocolat au lieu de 120) : on en déduit le
 * multiplicateur appliqué à toute la recette.
 */
@Composable
private fun AmountDialog(
    edit: AmountEdit,
    recipe: Recipe,
    scale: Double,
    onDismiss: () -> Unit,
    onScale: (Double) -> Unit,
) {
    val (title, initial, suffix) = when (edit) {
        AmountEdit.Multiplier -> Triple(tr("Multiplier les quantités par"), formatScale(scale).removePrefix("×"), "×")
        AmountEdit.Servings -> Triple(tr("Nombre de portions"), "${((recipe.servings ?: 1) * scale).roundToInt()}", tr("pers."))
        is AmountEdit.Ingredient -> Triple(
            tr("Quantité de {0}", edit.ingredient.name),
            scaleQty(edit.ingredient.quantity, scale).orEmpty(),
            edit.ingredient.unit.orEmpty(),
        )
    }
    var input by remember { mutableStateOf(initial) }
    val newScale: Double? = when (edit) {
        AmountEdit.Multiplier -> parseAmount(input)?.takeIf { it > 0 }
        AmountEdit.Servings -> recipe.servings?.takeIf { it > 0 }?.let { s -> parseAmount(input)?.takeIf { it > 0 }?.div(s) }
        is AmountEdit.Ingredient -> scaleFor(edit.ingredient.quantity, input)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    suffix = { if (suffix.isNotBlank()) Text(suffix) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(
                    newScale?.let { tr("Toutes les quantités : {0}", formatScale(it)) } ?: tr("Entrez un nombre (ex. 200, 1,5 ou 1/2)."),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (newScale != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = { newScale?.let(onScale) }, enabled = newScale != null) { Text(tr("Appliquer")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuler")) } },
    )
}

// ── Content ───────────────────────────────────────────────────────────────────

@Composable
private fun RecipeContent(
    recipe: Recipe,
    scale: Double,
    onScaleChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    actionError: String? = null,
    onDismissError: () -> Unit = {},
    nutritionLoading: Boolean,
    onAnalyzeNutrition: () -> Unit,
    notesDraft: String,
    onNotesDraftChange: (String) -> Unit,
    notesSaving: Boolean,
    onSaveNotes: () -> Unit,
    onStartCooking: () -> Unit,
    onAskAssistant: () -> Unit = {},
    onIngredientClick: (Ingredient) -> Unit = {},
    onGenerateImage: () -> Unit = {},
    onEditCategory: () -> Unit = {},
    onEditTags: () -> Unit = {},
    // Non null : la fiche vient du téléphone, le serveur ne répond pas.
    onRetry: (() -> Unit)? = null,
    history: List<CookLog>,
    onRate: (Int) -> Unit,
    onToggleCookAgain: () -> Unit,
    onCooked: () -> Unit,
    onDeleteLog: (String) -> Unit,
) {
    val context = LocalContext.current
    val server = LocalServerUrl.current
    val scaledServings = recipe.servings?.let { (it * scale).roundToInt() }
    var amountEdit by remember { mutableStateOf<AmountEdit?>(null) }
    var fullScreenImage by remember { mutableStateOf<String?>(null) }
    amountEdit?.let { edit ->
        AmountDialog(edit, recipe, scale, onDismiss = { amountEdit = null }) { newScale ->
            onScaleChange(newScale)
            amountEdit = null
        }
    }
    fullScreenImage?.let { url ->
        FullScreenImageDialog(url = url, title = recipe.title, onDismiss = { fullScreenImage = null })
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {

        if (onRetry != null) {
            item { BandeauHorsLigne(onRetry, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }

        if (actionError != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(actionError, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onDismissError) { Text(tr("OK")) }
                    }
                }
            }
        }

        // Réextraction en cours / échouée
        if (recipe.reextracting) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(recipe.progress_message?.let { tr(it) } ?: tr("Réextraction en cours…"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else if (recipe.thumbnail_generating) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(tr("Génération de l'image… (quelques secondes à quelques minutes)"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else if (!recipe.thumbnail_error.isNullOrBlank()) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(tr("Image non générée : {0}", tr(recipe.thumbnail_error)), Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        } else if (!recipe.error_msg.isNullOrBlank()) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(tr(recipe.error_msg), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }

        if (recipe.similar_recipe_id != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(tr("Une recette similaire existe déjà dans votre collection."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        }

        val image = imageUrl(recipe.thumbnail_url, server)
        if (image != null) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clickable(onClickLabel = tr("Voir l'image en plein écran")) { fullScreenImage = image },
                ) {
                    SubcomposeAsyncImage(
                        model = image,
                        contentDescription = recipe.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = { RecipePlaceholder(recipe.category) },
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(6.dp).size(18.dp),
                        )
                    }
                }
            }
        } else if (!recipe.thumbnail_generating) {
            item {
                FilledTonalButton(
                    onClick = onGenerateImage,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Générer une image (IA)"))
                }
            }
        }

        // Avis : étoiles, « à refaire », historique résumé
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (recipe.shared_by_name != null) {
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(tr("👥 Partagée par {0}", recipe.shared_by_name),
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stars(recipe.rating, onChange = onRate)
                    FilterChip(
                        selected = recipe.cook_again == true,
                        onClick = onToggleCookAgain,
                        label = { Text(if (recipe.cook_again == true) tr("🔁 À refaire !") else tr("🔁 À refaire ?")) },
                    )
                }
                Text(
                    if (recipe.cooked_count > 0)
                        tr("Cuisinée {0} fois · dernière le {1}", recipe.cooked_count, formatIsoDate(recipe.last_cooked_at))
                    else tr("Jamais cuisinée"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Cuisiner / Je l'ai cuisinée
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recipe.steps.isNotEmpty()) {
                    Button(
                        onClick = onStartCooking,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                    ) {
                        Icon(Icons.Default.Restaurant, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Mode cuisine"))
                    }
                }
                OutlinedButton(onClick = onCooked, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Je l'ai cuisinée"))
                }
            }
        }
        item {
            // Remplacer un ingrédient, adapter, recettes proches… sur cette recette.
            FilledTonalButton(
                onClick = onAskAssistant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(tr("💬  Demander à l'assistant"))
            }
        }

        if (recipe.source_url != null) {
            item {
                val sourceIcon = when (recipe.source_type) { "video" -> "🎬"; "web" -> "🌐"; else -> "🔗" }
                val sourceLabel = when (recipe.source_type) { "video" -> tr("Vidéo source"); "web" -> tr("Site source"); else -> tr("Source") }
                OutlinedCard(
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(recipe.source_url))) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(sourceIcon, style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f)) {
                            Text(sourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(recipe.source_url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (recipe.description != null) {
            item {
                Text(recipe.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }

        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recipe.prep_time != null) MetaChip(tr("🥄 Prép."), "${recipe.prep_time} min")
                if (recipe.cook_time != null) MetaChip(tr("🔥 Cuisson"), "${recipe.cook_time} min")
                if (scaledServings != null) MetaChip(tr("👥 Portions"), "$scaledServings")
            }
        }

        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onEditCategory,
                    shape = MaterialTheme.shapes.small,
                    color = if (recipe.category != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = if (recipe.category != null) "${tr(recipe.category)} ▾" else tr("+ Catégorie"),
                        fontWeight = FontWeight.SemiBold,
                        color = if (recipe.category != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                recipe.tags.forEach { tag ->
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(tag, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                AssistChip(
                    onClick = onEditTags,
                    label = { Text(if (recipe.tags.isEmpty()) tr("+ Tag") else tr("Modifier les tags")) },
                )
            }
        }

        item {
            SectionTitle(tr("Nutrition"))
            NutritionSection(recipe.nutrition, nutritionLoading, onAnalyzeNutrition)
        }

        if (recipe.ingredients.isNotEmpty()) {
            item {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Ingrédients"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }
            item {
                val presets = listOf(0.5 to "½×", 1.0 to "1×", 2.0 to "2×", 3.0 to "3×")
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    presets.forEach { (v, label) ->
                        FilterChip(selected = scale == v, onClick = { onScaleChange(v) }, label = { Text(label, style = MaterialTheme.typography.labelMedium) })
                    }
                    // Multiplicateur libre (×1,5, ×0,75…)
                    FilterChip(
                        selected = presets.none { it.first == scale },
                        onClick = { amountEdit = AmountEdit.Multiplier },
                        label = { Text(if (presets.none { it.first == scale }) formatScale(scale) else "×…", style = MaterialTheme.typography.labelMedium) },
                    )
                    if (recipe.servings != null) {
                        AssistChip(
                            onClick = { amountEdit = AmountEdit.Servings },
                            label = { Text(tr("👥 {0} pers.", scaledServings), style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Text(
                    tr("Touchez une quantité pour l'ajuster : les autres suivent."),
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(recipe.ingredients) { i, ing ->
                sectionStart(recipe.ingredients, i) { it.section }?.let {
                    RecipePartTitle(it, Modifier.padding(horizontal = 16.dp))
                }
                val scaledQty = scaleQty(ing.quantity, scale)
                val adjustable = parseFraction(ing.quantity) != null
                val qtyText = listOfNotNull(scaledQty, ing.unit).joinToString(" ")
                ListItem(
                    // Toucher l'ingrédient : le remplacer, l'adapter… avec l'assistant.
                    modifier = Modifier.clickable(onClickLabel = tr("Demander à l'assistant")) { onIngredientClick(ing) },
                    headlineContent = { Text(ing.name) },
                    leadingContent = {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Image(
                                    painter = painterResource(imageIngredient(ing.name)),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    },
                    trailingContent = if (qtyText.isNotBlank()) {
                        {
                            Text(
                                qtyText + if (adjustable) " ✎" else "",
                                Modifier.then(if (adjustable) Modifier.clickable { amountEdit = AmountEdit.Ingredient(ing) } else Modifier),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else null,
                    supportingContent = ing.notes?.let { { Text(it) } },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }

        if (recipe.steps.isNotEmpty()) {
            item { SectionTitle(tr("Préparation")) }
            itemsIndexed(recipe.steps) { idx, step ->
                sectionStart(recipe.steps, idx) { it.section }?.let {
                    RecipePartTitle(it, Modifier.padding(horizontal = 16.dp))
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primary) {
                        Text("${idx + 1}", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(step.text, style = MaterialTheme.typography.bodyLarge)
                        parseStepSeconds(step.text)?.let { sec ->
                            Text("⏱ ${formatSeconds(sec)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // Historique
        item {
            SectionTitle(tr("Historique"))
            if (history.isEmpty()) {
                Text(tr("Pas encore cuisinée."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        items(history, key = { it.id }) { log ->
            ListItem(
                headlineContent = { Text(formatIsoDate(log.cooked_on)) },
                supportingContent = log.comment?.let { { Text(it) } },
                leadingContent = { if (log.rating != null) Stars(log.rating, size = 14.sp) },
                trailingContent = {
                    IconButton(onClick = { onDeleteLog(log.id) }) {
                        Icon(Icons.Default.Close, tr("Supprimer"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
        }

        item {
            SectionTitle(tr("Notes personnelles"))
            OutlinedTextField(
                value = notesDraft,
                onValueChange = onNotesDraftChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(tr("Vos notes, astuces, modifications…")) },
                minLines = 3,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onSaveNotes,
                enabled = !notesSaving,
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                if (notesSaving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(tr("Sauvegarder les notes"))
            }
        }
    }
}

@Composable
private fun NutritionSection(nutrition: Nutrition?, loading: Boolean, onAnalyze: () -> Unit) {
    if (nutrition != null) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (nutrition.calories != null) NutriChip("🔥", "${nutrition.calories.roundToInt()} kcal")
            if (nutrition.proteins != null) NutriChip("💪", tr("{0}g prot.", nutrition.proteins.roundToInt()))
            if (nutrition.carbs != null) NutriChip("🌾", tr("{0}g glucides", nutrition.carbs.roundToInt()))
            if (nutrition.fat != null) NutriChip("🧈", tr("{0}g lip.", nutrition.fat.roundToInt()))
        }
    } else {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Non analysé"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(onClick = onAnalyze, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                else Text(tr("Analyser (IA)"))
            }
        }
    }
}

@Composable
private fun NutriChip(emoji: String, label: String) {
    ElevatedCard(shape = MaterialTheme.shapes.small) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(emoji, style = MaterialTheme.typography.labelMedium)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun MetaChip(label: String, value: String) {
    ElevatedCard(shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp))
}

/**
 * Toucher un ingrédient : l'assistant propose de le remplacer, d'adapter la
 * recette ou d'en faire une version plus légère ; la question part avec la
 * recette en contexte.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IngredientAssistSheet(
    ingredient: Ingredient,
    amount: String,
    servings: Int?,
    onDismiss: () -> Unit,
    onAsk: (String) -> Unit,
) {
    val what = listOf(amount, ingredient.name).filter { it.isNotBlank() }.joinToString(" ")
    val hero = com.popote.ui.components.heroColors()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialTheme.shapes.medium, color = hero.container, contentColor = hero.accent,
                    modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.AutoAwesome, null, Modifier.size(20.dp)) }
                }
                Column {
                    Text(tr("À propos de : {0}", what), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text(tr("L'assistant répond avec cette recette en tête"), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val portions = servings?.let { tr(" pour {0} portion{1}", it, pluriel(it)) } ?: ""
            val asks = listOf(
                tr("Remplacer") to tr("Par quoi remplacer {0} dans cette recette{1} ? Donne les proportions.", what, portions),
                tr("Sans cet ingrédient") to tr("Comment faire cette recette sans {0} ?", ingredient.name),
                tr("Version plus légère") to tr("Comment alléger cette recette, en particulier {0} ?", ingredient.name),
                tr("Où le trouver, comment le choisir") to tr("Comment bien choisir {0} pour cette recette ?", ingredient.name),
            )
            asks.forEach { (label, question) ->
                OutlinedButton(
                    onClick = { onAsk(question) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun FullScreenImageDialog(url: String, title: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale <= 1.01f) Offset.Zero else offset + panChange
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { if (scale <= 1.05f) onDismiss() },
        ) {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state = transformState)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp),
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("Fermer"),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

