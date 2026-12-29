package com.popote.ui.screens

import com.popote.data.tr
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.CalendarMonth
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
import com.popote.data.HomeBlock
import com.popote.data.Recipe
import com.popote.ui.components.BentoTile
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.RecipeCard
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
    val history by vm.history.collectAsState()
    val sort by vm.sort.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val dashboard by vm.dashboard.collectAsState()
    val repasChoisi by vm.repasChoisi.collectAsState()
    // null (rien d'affiché) seulement au tout premier lancement, le temps de
    // lire les réglages : sinon un bloc masqué apparaîtrait puis disparaîtrait.
    val shown by vm.blocks.collectAsState()
    val blocks = shown.orEmpty()
    val tiles = HomeBlock.entries.filter { it != HomeBlock.TONIGHT && it in blocks }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var customizing by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    // À chaque retour sur l'accueil (planning et courses ont pu changer), et
    // dès qu'un bloc est affiché ou masqué.
    LaunchedEffect(shown) { shown?.let(vm::loadDashboard) }

    // Le décor monte derrière la barre d'état : ses icônes sont claires tant
    // qu'il est en haut, même avec le thème clair.
    val decor = HomeBlock.TONIGHT in blocks
    val grille = rememberLazyGridState()
    val surDecor by remember(decor) { derivedStateOf { decor && grille.firstVisibleItemIndex == 0 } }
    IconesBarreEtat(claires = surDecor)

    Scaffold { padding ->
        val haut = padding.calculateTopPadding()
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // Sur un petit écran, les boutons du décor restent au-dessus de la navigation.
        val hauteur = (584.dp + haut).coerceAtMost(maxHeight - padding.calculateBottomPadding() + 8.dp).coerceAtLeast(440.dp + haut)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { vm.load(pullToRefresh = true); shown?.let(vm::loadDashboard) },
            modifier = Modifier.padding(top = if (decor) 0.dp else haut, bottom = padding.calculateBottomPadding()).fillMaxSize(),
        ) {
            LazyVerticalGrid(
                state = grille,
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (decor) 0.dp else 8.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                val entete: @Composable (Modifier) -> Unit = { m ->
                    Row(m, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Langue.locale))
                                    .replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (decor) LocalContentColor.current else cs.onSurfaceVariant,
                            )
                            if (!decor) Text(tr("On mange quoi ?"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                        }
                        FilledIconButton(
                            onClick = onAssistantClick,
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = cs.inversePrimary,
                                contentColor = cs.onPrimaryContainer),
                        ) { Icon(Icons.Default.AutoAwesome, tr("Assistant culinaire")) }
                        Box {
                            IconButton(onClick = { moreMenu = true }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.MoreVert, tr("Plus"))
                            }
                            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                DropdownMenuItem(text = { Text(tr("Personnaliser l'accueil")) },
                                    leadingIcon = { Icon(Icons.Default.Tune, null) },
                                    onClick = { moreMenu = false; customizing = true })
                                DropdownMenuItem(text = { Text(tr("Mon année en cuisine")) }, leadingIcon = { Icon(Icons.Default.CalendarMonth, null) },
                                    onClick = { moreMenu = false; onYearClick() })
                                DropdownMenuItem(text = { Text(tr("Succès")) }, leadingIcon = { Icon(Icons.Default.EmojiEvents, null) },
                                    onClick = { moreMenu = false; onAchievementsClick() })
                                DropdownMenuItem(text = { Text(tr("Paramètres")) }, leadingIcon = { Icon(Icons.Default.Settings, null) },
                                    onClick = { moreMenu = false; onSettingsClick() })
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (!decor) entete(Modifier) else TonightHero(
                        dashboard = dashboard,
                        choisi = repasChoisi,
                        onChoisir = { vm.repasChoisi.value = it },
                        haut = haut,
                        hauteur = hauteur,
                        entete = entete,
                        onOpen = onRecipeClick,
                        onCook = onCook,
                        onPlan = { onOpenTab("planning") },
                        onIdea = onAssistantClick,
                    )
                }

                if (tiles.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    ShortcutTiles(tiles, dashboard, onOpenTab = onOpenTab, onAssistant = onAssistantClick)
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Recettes"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                            modifier = Modifier.weight(1f))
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
                        Button(onClick = onAddClick, contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                            modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.Add, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Importer"), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    TextField(
                        value = search,
                        onValueChange = vm::onSearchChange,
                        placeholder = { Text(tr("Un plat, un ingrédient, « sans four »…")) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                        shape = CircleShape,
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedContainerColor = cs.surfaceContainerHigh,
                            focusedContainerColor = cs.surfaceContainerHigh,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CATEGORIES.forEach { cat ->
                                RoundChip(
                                    label = tr(cat.label),
                                    selected = selectedCategory == cat.value,
                                    onClick = { vm.setCategory(cat.value) },
                                    iconRes = cat.value?.let(::categoryDrawable),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TIME_FILTERS.filter { it.value != null }.forEach { t ->
                                RoundChip(tr(t.label), selected = selectedMaxTime == t.value,
                                    onClick = { vm.setMaxTime(if (selectedMaxTime == t.value) null else t.value) }, tonal = true)
                            }
                            HISTORY_FILTERS.forEach { (value, label) ->
                                RoundChip(tr(label), selected = history == value,
                                    onClick = { vm.setHistory(if (history == value) null else value) }, tonal = true)
                            }
                            if (selectedCategory != null || selectedMaxTime != null || history != null) {
                                TextButton(onClick = vm::resetFilters) { Text(tr("Réinitialiser"), color = cs.error) }
                            }
                        }
                    }
                }

                if (HorsLigne.actif && recipes.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    BandeauHorsLigne(onRetry = { vm.load(pullToRefresh = true) })
                }

                when {
                    isLoading -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = cs.primary)
                        }
                    }
                    error != null -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(error!!, style = MaterialTheme.typography.bodyLarge, color = cs.error)
                            Button(onClick = { vm.load() }) { Text(tr("Réessayer")) }
                        }
                    }
                    recipes.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr("Aucune recette"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(tr("Importez-en une depuis une vidéo, un site ou une photo."), style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant)
                        }
                    }
                    else -> items(recipes, key = { it.id }) { recipe ->
                        RecipeCard(recipe = recipe, onClick = { onRecipeClick(recipe.id) })
                    }
                }
            }
        }
        // Une fois le décor passé, l'heure et la batterie restent lisibles.
        if (decor && !surDecor) Box(Modifier.fillMaxWidth().height(haut).background(cs.background.copy(alpha = 0.94f)))
        }
    }

    // Mêmes réglages que dans Paramètres, mais l'accueil reste visible
    // derrière : chaque interrupteur s'y voit aussitôt.
    if (customizing) {
        ModalBottomSheet(onDismissRequest = { customizing = false }) {
            HomeLayoutSection(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp))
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
