package com.popote.ui.screens

import com.popote.data.tr
import com.popote.data.pluriel
import com.popote.data.HorsLigne
import com.popote.data.Langue
import com.popote.ui.components.BandeauHorsLigne
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.popote.ui.components.ordreEtagere
import com.popote.ui.components.lumiereA
import com.popote.ui.components.Ambiance
import com.popote.ui.components.ambiance
import com.popote.ui.components.imageIngredient
import com.popote.ui.components.couleursCuisine
import com.popote.ui.components.bordABord
import com.popote.ui.components.SurEtagere
import com.popote.ui.components.Cuisine
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.foundation.Image
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.SubcomposeAsyncImage
import com.popote.R
import com.popote.data.HomeBlock
import com.popote.data.Recipe
import com.popote.ui.components.BentoTile
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.RecipeCard
import com.popote.ui.components.RecipeListRow
import androidx.annotation.DrawableRes
import com.popote.ui.components.RecipePlaceholder
import com.popote.ui.components.categoryDrawable
import com.popote.ui.components.heroColors
import com.popote.ui.components.imageUrl
import com.popote.ui.components.ingredientAmount
import com.popote.ui.viewmodels.Dashboard
import com.popote.ui.viewmodels.HomeViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

data class CategoryItem(val value: String?, val label: String, val emoji: String)
data class TimeItem(val value: Int?, val label: String)

val CATEGORIES = listOf(
    CategoryItem(null, "Tout", "🍽️"),
    CategoryItem("petit-déjeuner", "Petit-déj", "☕"),
    CategoryItem("entrée", "Entrée", "🥗"),
    CategoryItem("plat", "Plat", "🍲"),
    CategoryItem("dessert", "Dessert", "🍰"),
    CategoryItem("snack", "Snack", "🥨"),
    CategoryItem("soupe", "Soupe", "🍜"),
    CategoryItem("apéritif", "Apéritif", "🥂"),
    CategoryItem("boisson", "Boisson", "🥤"),
    CategoryItem("sauce", "Sauce", "🫙"),
)

/** Boutons des repas d'aujourd'hui, sur le décor. */
val REPAS_COURTS = mapOf("petit-déjeuner" to "Matin", "déjeuner" to "Midi", "snack" to "Goûter", "dîner" to "Soir")

val HISTORY_FILTERS = listOf(
    "favorites" to "Favoris",
    "never_cooked" to "Jamais faites",
    "cook_again" to "À refaire",
    "shared" to "Reçues",
)

val SOURCE_FILTERS = listOf(
    null to "Tout",
    "video" to "Vidéo",
    "web" to "Site",
    "text" to "Texte",
    "manual" to "Maison",
)

val SORTS = listOf(
    "recent" to "Plus récentes",
    "rating" to "Mieux notées",
    "last_cooked" to "Cuisinées récemment",
    "most_cooked" to "Les plus cuisinées",
    "title" to "Titre (A→Z)",
)

val TIME_FILTERS = listOf(
    TimeItem(null, "Tout"),
    TimeItem(30, "≤ 30 min"),
    TimeItem(60, "≤ 1 h"),
)

/**
 * Accueil : le repas prévu (« Ce soir »), quatre tuiles (courses, semaine,
 * frigo, assistant), puis toutes les recettes avec recherche et filtres.
 * Chaque bloc au-dessus des recettes peut être masqué (HomeLayoutSection).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onRecipeClick: (String) -> Unit,
    onAddClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onYearClick: () -> Unit = {},
    onAchievementsClick: () -> Unit = {},
    onAssistantClick: () -> Unit = {},
    onCook: (id: String, servings: Int) -> Unit = { id, _ -> onRecipeClick(id) },
    onOpenTab: (String) -> Unit = {},
    vm: HomeViewModel = viewModel(),
) {
    val recipes by vm.recipes.collectAsState()
    val isLoading by vm.isLoading.collectAsState()
    val error by vm.error.collectAsState()
    val search by vm.search.collectAsState()
    val selectedCategory by vm.category.collectAsState()
    val selectedMaxTime by vm.maxTime.collectAsState()
    val selectedSource by vm.sourceType.collectAsState()
    val history by vm.history.collectAsState()
    val sort by vm.sort.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val dashboard by vm.dashboard.collectAsState()
    val thumbStatus by vm.thumbnailStatus.collectAsState()
    val repasChoisi by vm.repasChoisi.collectAsState()
    val shown by vm.blocks.collectAsState()
    val blocks = shown.orEmpty()
    val tiles = HomeBlock.entries.filter { it != HomeBlock.TONIGHT && it in blocks }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var customizing by remember { mutableStateOf(false) }
    var filtersSheet by remember { mutableStateOf(false) }
    var listMode by rememberSaveable { mutableStateOf(false) }
    var dashboardExpanded by rememberSaveable { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(shown) {
        shown?.let(vm::loadDashboard)
        vm.loadThumbnailStatus()
    }

    IconesBarreEtat(claires = false)

    val rang = dashboard.repas.indexOfFirst { it.id == repasChoisi }.takeIf { it >= 0 } ?: dashboard.prochain
    val currentRepas = dashboard.repas.getOrNull(rang)
    val tonightRecipe = currentRepas?.recette?.affichee()
    val tonightBase = tonightRecipe?.servings?.takeIf { it > 0 }
    var tonightServings by rememberSaveable(tonightRecipe?.id) { mutableIntStateOf(tonightBase ?: 0) }
    val secondaryCount = listOfNotNull(selectedMaxTime, selectedSource, history).size
    val hasAnyFilter = selectedCategory != null || secondaryCount > 0

    Scaffold { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                vm.load(pullToRefresh = true)
                shown?.let(vm::loadDashboard)
                vm.loadThumbnailStatus()
            },
            modifier = Modifier.padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).fillMaxSize(),
        ) {
            LazyVerticalGrid(
                columns = if (listMode) GridCells.Fixed(1) else GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 1. En-tête Recettes + compteur + grille/liste + assistant + menu
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            tr("Recettes"),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                        )
                        Surface(shape = CircleShape, color = cs.surfaceContainerHigh) {
                            Text(
                                "${recipes.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { listMode = !listMode }) {
                            Icon(
                                if (listMode) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                                contentDescription = tr(if (listMode) "Vue grille" else "Vue liste"),
                            )
                        }
                        FilledIconButton(
                            onClick = onAssistantClick,
                            modifier = Modifier.size(44.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = cs.inversePrimary,
                                contentColor = cs.onPrimaryContainer,
                            ),
                        ) { Icon(Icons.Default.AutoAwesome, tr("Assistant culinaire")) }
                        Box {
                            IconButton(onClick = { moreMenu = true }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.MoreVert, tr("Plus"))
                            }
                            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(tr("Personnaliser l'accueil")) },
                                    leadingIcon = { Icon(Icons.Default.Tune, null) },
                                    onClick = { moreMenu = false; customizing = true },
                                )
                                DropdownMenuItem(
                                    text = {
                                        val el = thumbStatus?.eligible ?: 0
                                        Text(if (el > 0) tr("Réanalyser les images ({0})", el) else tr("Réanalyser les images"))
                                    },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                    enabled = (thumbStatus?.eligible ?: 0) > 0 && (thumbStatus?.generating ?: 0) == 0,
                                    onClick = { moreMenu = false; vm.regenerateAllThumbnails() },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Mon année en cuisine")) },
                                    leadingIcon = { Icon(Icons.Default.CalendarMonth, null) },
                                    onClick = { moreMenu = false; onYearClick() },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Succès")) },
                                    leadingIcon = { Icon(Icons.Default.EmojiEvents, null) },
                                    onClick = { moreMenu = false; onAchievementsClick() },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Paramètres")) },
                                    leadingIcon = { Icon(Icons.Default.Settings, null) },
                                    onClick = { moreMenu = false; onSettingsClick() },
                                )
                            }
                        }
                    }
                }

                // 2. Ruban compact « Ce soir » (remplace le grand décor en haut)
                if (HomeBlock.TONIGHT in blocks) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SlimTonightRibbon(
                            repasType = currentRepas?.type,
                            recipe = tonightRecipe,
                            onOpen = onRecipeClick,
                            onCook = { id -> onCook(id, if (tonightBase != null) tonightServings else 0) },
                            onPlan = { onOpenTab("planning") },
                            onIdea = onAssistantClick,
                        )
                    }
                }

                // 3. Recherche + bouton Importer
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = search,
                            onValueChange = vm::onSearchChange,
                            placeholder = { Text(tr("Un plat, un ingrédient, « sans four »…"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = if (search.isNotEmpty()) {
                                {
                                    IconButton(onClick = { vm.onSearchChange("") }) {
                                        Icon(Icons.Default.Close, tr("Effacer la recherche"))
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = CircleShape,
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                unfocusedContainerColor = cs.surfaceContainerHigh,
                                focusedContainerColor = cs.surfaceContainerHigh,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = onAddClick,
                            contentPadding = PaddingValues(start = 14.dp, end = 16.dp),
                            modifier = Modifier.height(52.dp),
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Importer"), fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                }

                // 4. Catégories peintes + Favoris
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundChip(
                            label = tr("Tout"),
                            selected = selectedCategory == null && history != "favorites",
                            onClick = {
                                vm.setCategory(null)
                                if (history == "favorites") vm.setHistory(null)
                            },
                        )
                        Surface(
                            onClick = { vm.setHistory(if (history == "favorites") null else "favorites") },
                            shape = CircleShape,
                            color = if (history == "favorites") heroColors().container else cs.surface,
                            contentColor = if (history == "favorites") heroColors().content else cs.onSurface,
                            border = if (history == "favorites") null else BorderStroke(1.5.dp, cs.outlineVariant),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                Modifier.padding(start = 12.dp, end = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Default.Favorite,
                                    contentDescription = null,
                                    tint = if (history == "favorites") heroColors().content else cs.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(tr("Favoris"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                        CATEGORIES.filter { it.value != null }.forEach { cat ->
                            RoundChip(
                                label = tr(cat.label),
                                selected = selectedCategory == cat.value,
                                onClick = { vm.setCategory(if (selectedCategory == cat.value) null else cat.value) },
                                iconRes = cat.value?.let(::categoryDrawable),
                            )
                        }
                    }
                }

                // 5. Barre compacte de filtres intelligents, feuille Filtres et tri
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundChip(
                            label = tr("≤ 30 min"),
                            selected = selectedMaxTime == 30,
                            onClick = { vm.setMaxTime(if (selectedMaxTime == 30) null else 30) },
                            tonal = true,
                        )
                        RoundChip(
                            label = tr("À refaire"),
                            selected = history == "cook_again",
                            onClick = { vm.setHistory(if (history == "cook_again") null else "cook_again") },
                            tonal = true,
                        )
                        RoundChip(
                            label = tr("Jamais faites"),
                            selected = history == "never_cooked",
                            onClick = { vm.setHistory(if (history == "never_cooked") null else "never_cooked") },
                            tonal = true,
                        )
                        Surface(
                            onClick = { filtersSheet = true },
                            shape = CircleShape,
                            color = if (secondaryCount > 0) cs.primaryContainer else cs.surface,
                            contentColor = if (secondaryCount > 0) cs.onPrimaryContainer else cs.onSurface,
                            border = if (secondaryCount > 0) null else BorderStroke(1.5.dp, cs.outlineVariant),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Default.Tune, null, Modifier.size(18.dp))
                                Text(tr("Filtres"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                if (secondaryCount > 0) {
                                    Surface(shape = CircleShape, color = cs.primary, contentColor = cs.onPrimary) {
                                        Text(
                                            "$secondaryCount",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.SwapVert, tr("Trier")) }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                SORTS.forEach { (value, label) ->
                                    DropdownMenuItem(
                                        text = { Text(if (sort == value) "✓ ${tr(label)}" else tr(label)) },
                                        onClick = { vm.setSort(value); sortMenu = false },
                                    )
                                }
                            }
                        }
                        if (hasAnyFilter) {
                            TextButton(onClick = vm::resetFilters) { Text(tr("Réinitialiser"), color = cs.error) }
                        }
                    }
                }

                val st = thumbStatus
                if (st != null && (st.generating > 0 || st.eligible > 0)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (st.generating > 0) cs.primaryContainer else cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().then(
                                if (st.generating == 0 && st.eligible > 0) Modifier.clickable { vm.regenerateAllThumbnails() } else Modifier,
                            ),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (st.generating > 0) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.primary)
                                    Text(
                                        tr("{0} illustration{1} en cours…", st.generating, pluriel(st.generating)),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onPrimaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp), tint = cs.primary)
                                    Text(
                                        tr("Réanalyser les images ({0})", st.eligible),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (HorsLigne.actif && recipes.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    BandeauHorsLigne(onRetry = { vm.load(pullToRefresh = true) })
                }

                // 6. Catalogue des recettes (directement visible au-dessus de la ligne de flottaison)
                when {
                    isLoading -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = cs.primary)
                        }
                    }
                    error != null -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(error!!, style = MaterialTheme.typography.bodyLarge, color = cs.error)
                            Button(onClick = { vm.load() }) { Text(tr("Réessayer")) }
                        }
                    }
                    recipes.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(categoryDrawable(selectedCategory)),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(88.dp),
                            )
                            Text(tr("Aucune recette"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                tr("Importez-en une depuis une vidéo, un site ou une photo."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                            if (hasAnyFilter || search.isNotEmpty()) {
                                Button(onClick = { vm.resetFilters(); vm.onSearchChange("") }) {
                                    Text(tr("Réinitialiser"))
                                }
                            }
                        }
                    }
                    listMode -> items(recipes, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { recipe ->
                        RecipeListRow(
                            recipe = recipe,
                            onClick = { onRecipeClick(recipe.id) },
                            onToggleFavorite = { vm.toggleFavorite(recipe.id) },
                        )
                    }
                    else -> items(recipes, key = { it.id }) { recipe ->
                        RecipeCard(
                            recipe = recipe,
                            onClick = { onRecipeClick(recipe.id) },
                            onToggleFavorite = { vm.toggleFavorite(recipe.id) },
                        )
                    }
                }

                // 7. Tableau de bord repliable sous les recettes
                if (HomeBlock.TONIGHT in blocks || tiles.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { dashboardExpanded = !dashboardExpanded }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    tr("Tableau de bord"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    if (dashboardExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = tr("Tableau de bord"),
                                    tint = cs.onSurfaceVariant,
                                )
                            }
                            if (dashboardExpanded) {
                                if (tiles.isNotEmpty()) {
                                    ShortcutTiles(tiles, dashboard, onOpenTab = onOpenTab, onAssistant = onAssistantClick)
                                }
                                if (HomeBlock.TONIGHT in blocks && tonightRecipe != null && tonightRecipe.ingredients.isNotEmpty()) {
                                    TonightIngredients(tonightRecipe, tonightBase, tonightServings) { tonightServings = it }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (filtersSheet) {
        ModalBottomSheet(onDismissRequest = { filtersSheet = false }) {
            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 28.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Filtres"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (hasAnyFilter) {
                        TextButton(onClick = vm::resetFilters) { Text(tr("Réinitialiser"), color = cs.error) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Temps"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TIME_FILTERS.forEach { t ->
                            RoundChip(tr(t.label), selected = selectedMaxTime == t.value, onClick = { vm.setMaxTime(t.value) }, tonal = true)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Source"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SOURCE_FILTERS.forEach { (value, label) ->
                            RoundChip(tr(label), selected = selectedSource == value, onClick = { vm.setSourceType(value) }, tonal = true)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Historique"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundChip(tr("Toutes"), selected = history == null, onClick = { vm.setHistory(null) }, tonal = true)
                        HISTORY_FILTERS.forEach { (value, label) ->
                            RoundChip(tr(label), selected = history == value, onClick = { vm.setHistory(value) }, tonal = true)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Trier par"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SORTS.forEach { (value, label) ->
                            RoundChip(tr(label), selected = sort == value, onClick = { vm.setSort(value) }, tonal = true)
                        }
                    }
                }
            }
        }
    }

    if (customizing) {
        ModalBottomSheet(onDismissRequest = { customizing = false }) {
            HomeLayoutSection(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp))
        }
    }
}

/** Ruban compact du repas prévu, placé au-dessus de la recherche sans masquer les recettes. */
@Composable
private fun SlimTonightRibbon(
    repasType: String?,
    recipe: Recipe?,
    onOpen: (String) -> Unit,
    onCook: (String) -> Unit,
    onPlan: () -> Unit,
    onIdea: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().then(
            if (recipe != null) Modifier.clickable { onOpen(recipe.id) } else Modifier,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (recipe != null) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    val image = imageUrl(recipe.thumbnail_url, LocalServerUrl.current)
                    if (image != null) {
                        SubcomposeAsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            error = { RecipePlaceholder(recipe.category) },
                            loading = { RecipePlaceholder(recipe.category) },
                        )
                    } else {
                        RecipePlaceholder(recipe.category)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when (repasType) {
                            "petit-déjeuner" -> tr("Ce matin · petit-déjeuner")
                            "déjeuner" -> tr("Ce midi · déjeuner")
                            "snack" -> tr("Aujourd'hui · goûter")
                            else -> tr("Ce soir · dîner")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        recipe.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = { onCook(recipe.id) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("Cuisiner"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            } else {
                Image(
                    painter = painterResource(R.drawable.cat_plat),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    tr("Rien de prévu ce soir"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onPlan) {
                    Text(tr("Planifier"), fontWeight = FontWeight.Bold)
                }
                FilledTonalIconButton(onClick = onIdea, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AutoAwesome, tr("Une idée ?"), Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Filtre en pilule, plus grand que le FilterChip par défaut (doigt mouillé en cuisine). */
@Composable
private fun RoundChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tonal: Boolean = false,
    @DrawableRes iconRes: Int? = null,
) {
    val cs = MaterialTheme.colorScheme
    val hero = heroColors()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = when {
            selected && tonal -> cs.primaryContainer
            selected -> hero.container
            else -> cs.surface
        },
        contentColor = when {
            selected && tonal -> cs.onPrimaryContainer
            selected -> hero.content
            else -> cs.onSurface
        },
        border = if (selected) null else BorderStroke(1.5.dp, cs.outlineVariant),
        modifier = Modifier.height(44.dp),
    ) {
        Row(
            Modifier.padding(start = if (iconRes != null) 10.dp else 18.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (iconRes != null) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** Icônes de la barre d'état claires sur le décor ; celles du thème ailleurs, et en quittant l'écran. */
@Composable
private fun IconesBarreEtat(claires: Boolean) {
    val vue = LocalView.current
    val themeClair = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(claires, themeClair) {
        val barre = (vue.context as? android.app.Activity)?.window?.let { WindowCompat.getInsetsController(it, vue) }
        barre?.isAppearanceLightStatusBars = themeClair && !claires
        onDispose { barre?.isAppearanceLightStatusBars = themeClair }
    }
}

/**
 * Le haut de l'accueil : la cuisine bord à bord, avec le repas prévu et ses
 * ingrédients sur l'étagère, ou une invitation à en prévoir un.
 */
@Composable
internal fun TonightHero(
    dashboard: Dashboard,
    choisi: String?,
    onChoisir: (String) -> Unit,
    haut: Dp,
    hauteur: Dp,
    entete: @Composable (Modifier) -> Unit,
    onOpen: (String) -> Unit,
    onCook: (String, Int) -> Unit,
    onPlan: () -> Unit,
    onIdea: () -> Unit,
) {
    val rang = dashboard.repas.indexOfFirst { it.id == choisi }.takeIf { it >= 0 } ?: dashboard.prochain
    val repas = dashboard.repas.getOrNull(rang)
    val recipe = repas?.recette?.affichee()
    // Balayer le décor passe d'un repas à l'autre, comme les boutons.
    val glisse = remember { floatArrayOf(0f) }
    val balayage = if (dashboard.repas.size < 2) Modifier else Modifier.pointerInput(dashboard.repas, rang) {
        detectHorizontalDragGestures(
            onDragStart = { glisse[0] = 0f },
            onDragEnd = {
                if (abs(glisse[0]) > 60.dp.toPx()) dashboard.repas.getOrNull(rang + if (glisse[0] < 0) 1 else -1)?.let { onChoisir(it.id) }
            },
        ) { _, dx -> glisse[0] += dx }
    }
    val base = recipe?.servings?.takeIf { it > 0 }
    var servings by rememberSaveable(recipe?.id) { mutableIntStateOf(base ?: 0) }
    val etagere = remember(recipe) {
        recipe?.let { r -> ordreEtagere(r.ingredients, r.steps).take(6).map { SurEtagere(it.first.name, false) } }.orEmpty()
    }
    val ambiance = remember(recipe) { recipe?.let { ambiance(it) } ?: Ambiance.FEU }
    val deco = couleursCuisine(lumiereA(0f, ambiance).fond)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.bordABord(16.dp).height(hauteur).then(balayage)) {
            Cuisine(
                etagere, feu = if (recipe != null) 0.6f else 0f, vapeur = if (recipe != null) 0.3f else 0f, avancement = 0f,
                fondu = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize().padding(bottom = 32.dp), ambiance = ambiance,
            )
            CompositionLocalProvider(LocalContentColor provides deco.content) {
                Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = haut + 4.dp, bottom = 16.dp)) {
                    entete(Modifier)
                    if (dashboard.repas.size > 1) Row(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        dashboard.repas.forEachIndexed { i, r ->
                            val memes = dashboard.repas.filter { it.type == r.type }
                            Surface(
                                selected = i == rang, onClick = { onChoisir(r.id) }, shape = CircleShape,
                                color = if (i == rang) deco.content else deco.raised, contentColor = if (i == rang) deco.raised else deco.content,
                            ) {
                                // Deux plats au même repas : « Soir 1 », « Soir 2 ».
                                Text(tr(REPAS_COURTS.getValue(r.type)) + if (memes.size > 1) " ${memes.indexOf(r) + 1}" else "",
                                    Modifier.padding(horizontal = 18.dp, vertical = 9.dp), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().then(if (recipe != null) Modifier.clickable { onOpen(recipe.id) } else Modifier)
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            when {
                                recipe == null -> tr("Ce soir")
                                repas?.type == "petit-déjeuner" -> tr("Ce matin · petit-déjeuner")
                                repas?.type == "déjeuner" -> tr("Ce midi · déjeuner")
                                repas?.type == "snack" -> tr("Aujourd'hui · goûter")
                                else -> tr("Ce soir · dîner")
                            },
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = deco.muted,
                        )
                        Text(
                            recipe?.title ?: tr("Rien de prévu pour l'instant"), Modifier.widthIn(max = 560.dp),
                            style = MaterialTheme.typography.headlineLarge.let {
                                // Deux lignes au plus : au-delà, le titre couvrirait l'étagère.
                                val serre = hauteur < 584.dp || (recipe?.title?.length ?: 0) > 36
                                if (serre) it.copy(fontSize = 29.sp, lineHeight = 33.sp) else it.copy(fontSize = 36.sp, lineHeight = 40.sp)
                            },
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (recipe == null) tr("Choisis une recette dans le planning, ou demande une idée avec ce qu'il te reste.")
                            else listOfNotNull(
                                recipe.totalTime.takeIf { it > 0 }?.let { "$it min" },
                                recipe.category?.let { tr(it) }?.replaceFirstChar { it.uppercase() },
                                sourceLabel(recipe.source_type)?.let { tr("depuis {0}", it).lowercase() },
                            ).joinToString(" · "),
                            Modifier.widthIn(max = 400.dp), style = MaterialTheme.typography.bodyLarge, color = deco.muted,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BoutonDecor(
                            if (recipe != null) tr("Cuisiner") else tr("Une idée ?"), deco.accent, deco.onAccent, principal = true,
                            onClick = { if (recipe != null) onCook(recipe.id, if (base != null) servings else 0) else onIdea() },
                        )
                        BoutonDecor(
                            if (recipe != null) tr("Voir la recette") else tr("Planifier"), deco.raised, deco.content,
                            onClick = { if (recipe != null) onOpen(recipe.id) else onPlan() },
                        )
                    }
                }
            }
        }
        if (recipe != null && recipe.ingredients.isNotEmpty()) TonightIngredients(recipe, base, servings) { servings = it }
    }
}

@Composable
private fun BoutonDecor(label: String, fond: Color, texte: Color, principal: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fond, contentColor = texte),
    ) {
        if (principal) Icon(if (label == tr("Cuisiner")) Icons.Default.PlayArrow else Icons.Default.AutoAwesome, null, Modifier.padding(end = 6.dp))
        Text(label, fontSize = if (principal) 20.sp else 16.sp, fontWeight = if (principal) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
    }
}

/** Les ingrédients du repas prévu, aux portions voulues (gardées en lançant le mode cuisine). */
@Composable
private fun TonightIngredients(recipe: Recipe, base: Int?, servings: Int, onServings: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scale = if (base != null && servings > 0) servings.toDouble() / base else 1.0
    var tout by rememberSaveable(recipe.id) { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Ingrédients"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                val image = imageUrl(recipe.thumbnail_url, LocalServerUrl.current)
                if (image != null) SubcomposeAsyncImage(
                    model = image, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(CircleShape),
                    error = { RecipePlaceholder(recipe.category) },
                    loading = { RecipePlaceholder(recipe.category) },
                )
            }
            if (base != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Portions"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                Row(Modifier.padding(vertical = 4.dp).clip(CircleShape).background(cs.surfaceContainerHighest), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (servings > 1) onServings(servings - 1) }) { Icon(Icons.Default.Remove, tr("Une portion de moins")) }
                    Text("$servings", Modifier.widthIn(min = 28.dp), fontWeight = FontWeight.Bold, fontSize = 20.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { if (servings < 24) onServings(servings + 1) }) { Icon(Icons.Default.Add, tr("Une portion de plus")) }
                }
            }
            recipe.ingredients.take(if (tout) Int.MAX_VALUE else 5).forEachIndexed { i, ing ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(imageIngredient(ing.name)), null, Modifier.size(36.dp))
                    Text(ing.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(ingredientAmount(ing, scale), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                }
            }
            val reste = recipe.ingredients.size - 5
            if (reste > 0 && !tout) TextButton(onClick = { tout = true }) { Text(tr("+ {0} autres", reste)) }
        }
    }
}

/** Les raccourcis gardés dans les réglages (courses, semaine, frigo, assistant), deux par ligne. */
@Composable
private fun ShortcutTiles(
    tiles: List<HomeBlock>,
    dashboard: Dashboard,
    onOpenTab: (String) -> Unit,
    onAssistant: () -> Unit,
) {
    val rows = tiles.chunked(2)
    // Le coin resserré tourné vers le centre n'a de sens que dans la grille
    // complète de 2 × 2 ; avec moins de tuiles, des coins réguliers.
    val fullGrid = rows.size == 2 && rows.all { it.size == 2 }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(124.dp)) {
                row.forEachIndexed { c, tile ->
                    val shape = when {
                        fullGrid && r == 0 && c == 1 -> RoundedCornerShape(28.dp, 28.dp, 28.dp, 8.dp)
                        fullGrid && r == 1 && c == 0 -> RoundedCornerShape(28.dp, 8.dp, 28.dp, 28.dp)
                        else -> RoundedCornerShape(28.dp)
                    }
                    ShortcutTile(tile, dashboard, shape, onOpenTab, onAssistant, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ShortcutTile(
    tile: HomeBlock,
    dashboard: Dashboard,
    shape: Shape,
    onOpenTab: (String) -> Unit,
    onAssistant: () -> Unit,
    modifier: Modifier,
) {
    val cs = MaterialTheme.colorScheme
    when (tile) {
        HomeBlock.SHOPPING -> BentoTile(cs.tertiaryContainer, cs.onTertiaryContainer, onClick = { onOpenTab("shopping") },
            modifier, shape) {
            Text(tr("Courses"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Column {
                val left = dashboard.shoppingLeft
                Text(
                    when (left) { null -> tr("Liste"); 0 -> tr("Tout est pris"); 1 -> tr("1 article"); else -> tr("{0} articles", left) },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1,
                )
                Text(if (left == null || left > 0) tr("à acheter") else tr("liste à jour"), style = MaterialTheme.typography.bodyMedium)
            }
        }
        HomeBlock.WEEK -> BentoTile(cs.secondaryContainer, cs.onSecondaryContainer, onClick = { onOpenTab("planning") },
            modifier, shape) {
            Text(tr("Dîners de la semaine"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val week = dashboard.weekDinners.ifEmpty { List(7) { false } }
            val planned = week.count { it }
            Row(
                Modifier.fillMaxWidth().semantics { contentDescription = tr("{0} dîners prévus sur 7", planned) },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                week.forEach { on ->
                    Box(
                        Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp))
                            .then(
                                if (on) Modifier.background(cs.onSecondaryContainer)
                                else Modifier.border(1.5.dp, cs.onSecondaryContainer.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            ),
                    )
                }
            }
        }
        HomeBlock.FRIDGE -> BentoTile(cs.surfaceContainerHigh, cs.onSurface, onClick = { onOpenTab("fridge") },
            modifier, shape) {
            Text(tr("Frigo"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(tr("Que faire avec ce qu'il me reste ?"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold, maxLines = 3)
        }
        HomeBlock.ASSISTANT -> BentoTile(cs.primaryContainer, cs.onPrimaryContainer, onClick = onAssistant,
            modifier, shape) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp))
                Text(tr("Assistant"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Surface(shape = RoundedCornerShape(16.dp), color = cs.surface, contentColor = cs.onSurface) {
                Text(tr("« Une idée pour ce soir ? »"), Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
            }
        }
        // Pas une tuile : le grand bloc du haut (TonightHero).
        HomeBlock.TONIGHT -> Unit
    }
}

/** « Vidéo », « Site »… : d'où vient la recette. */
fun sourceLabel(type: String?): String? = when (type) {
    "video" -> tr("Vidéo")
    "web" -> tr("Site")
    "text" -> tr("Texte")
    "manual" -> tr("Maison")
    else -> null
}
