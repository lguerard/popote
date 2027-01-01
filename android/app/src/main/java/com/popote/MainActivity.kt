package com.popote

import coil.Coil
import coil.ImageLoader
import androidx.lifecycle.lifecycleScope
import com.popote.data.Langue
import com.popote.data.Minuteurs
import com.popote.data.tr
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.popote.data.ThemeSettings
import com.popote.data.TouchesVolume
import com.popote.data.themeSettings
import com.popote.widget.Widgets
import com.popote.ui.theme.isDark
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.popote.data.RecipeRepository
import com.popote.ui.assistant.AssistantSheet
import com.popote.ui.assistant.AssistantViewModel
import com.popote.ui.assistant.RecipeContext
import com.popote.ui.components.FloatingNavBar
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.NavItem
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.popote.ui.screens.*
import com.popote.ui.theme.PopoteTheme

// Voile de la barre de navigation à 3 boutons (mêmes valeurs qu'androidx.activity).
private val LIGHT_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

class MainActivity : ComponentActivity() {
    // Texte reçu via « Partager → Popote » (lien Instagram, TikTok, page web…)
    // en attente d'import. État Compose : un partage reçu alors que l'appli
    // est déjà ouverte (onNewIntent) déclenche aussi l'import.
    private var sharedText by mutableStateOf<String?>(null)
    // Recette à rouvrir en mode cuisine (minuteur ou widget touché).
    private var aCuisiner by mutableStateOf<String?>(null)
    private var recettesDuRepas = emptySet<String>()
    // Écran demandé par un widget : un onglet ou la fiche d'une recette.
    private var aOuvrir by mutableStateOf<String?>(null)

    private fun readCooking(intent: Intent?): String? =
        intent?.takeIf { it.action == ACTION_CUISINER }?.getStringExtra(EXTRA_RECETTE)

    private fun readOpen(intent: Intent?): String? {
        if (intent?.action != ACTION_OUVRIR) return null
        return intent.getStringExtra(EXTRA_RECETTE)?.let { "recipe/${android.net.Uri.encode(it)}" }
            ?: intent.getStringExtra(EXTRA_ONGLET)?.takeIf { it == "shopping" || it == "planning" }
    }

    private fun readShare(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("text/") != true) return null
        return (intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT))
            ?.takeIf { it.isNotBlank() }
    }

    // Touches de volume : étape suivante ou précédente en mode cuisine (option).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = TouchesVolume.action
        if (action == null || (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return super.dispatchKeyEvent(event)
        }
        // Une étape par appui, même si la touche reste enfoncée.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) action(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        return true
    }

    override fun onStop() {
        super.onStop()
        Widgets.rafraichirEnFond(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShare(intent)?.let { sharedText = it }
        readCooking(intent)?.let { aCuisiner = it }
        readOpen(intent)?.let { aOuvrir = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Pas relu après une rotation : l'import aurait été relancé.
        if (savedInstanceState == null) {
            sharedText = readShare(intent)
            aCuisiner = readCooking(intent)
            aOuvrir = readOpen(intent)
        }
        Minuteurs.charger(applicationContext)
        val repo = RecipeRepository(applicationContext)
        // Images relues depuis le téléphone sans redemander au serveur : hors
        // ligne, elles restent affichées. Une image changée change d'adresse
        // (save_thumbnail_bytes côté serveur).
        Coil.setImageLoader(ImageLoader.Builder(applicationContext).respectCacheHeaders(false).build())
        lifecycleScope.launch { repo.langue.collect { if (it == "fr" || it == "en") Langue.code = it } }

        setContent {
            // Thème choisi dans les paramètres (clair / sombre / système, couleurs).
            // Valeurs par défaut le temps de la première lecture (quelques ms).
            val themeFlow = remember { applicationContext.themeSettings() }
            val theme by themeFlow.collectAsState(initial = ThemeSettings())
            val dark = theme.isDark()
            // Icônes de la barre d'état claires sur fond sombre, et inversement :
            // d'après le thème de l'appli, plus seulement celui du téléphone.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            PopoteTheme(theme) {
                val loggedIn by repo.isLoggedIn.collectAsState(initial = null)
                LaunchedEffect(loggedIn) { if (loggedIn == true) repo.relireLangue() }
                when (loggedIn) {
                    null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    false -> LoginScreen(pendingShare = sharedText != null)
                    true -> PopoteApp()
                }
            }
        }
    }

    @Composable
    private fun PopoteApp() {
        val navController = rememberNavController()
        val currentBackStack by navController.currentBackStackEntryAsState()
        val currentRoute = currentBackStack?.destination?.route
        val repo = remember { RecipeRepository(applicationContext) }
        val serverUrl by repo.serverUrl.collectAsState(initial = "")

        LaunchedEffect(sharedText) {
            if (sharedText != null && currentRoute != "add") {
                navController.navigate("add") { launchSingleTop = true }
            }
        }

        LaunchedEffect(aCuisiner) {
            val id = aCuisiner ?: return@LaunchedEffect
            // Déjà sur cette recette : l'écran est resté là où on l'avait laissé.
            val ici = navController.currentBackStackEntry
            // Repas complet : l'écran fait passer cette recette devant.
            if (ici?.destination?.route?.startsWith("meal") == true && id in recettesDuRepas) return@LaunchedEffect
            if (ici?.destination?.route?.startsWith("recipe/") != true || ici.arguments?.getString("id") != id) {
                navController.navigate("recipe/$id?cook=true")
            }
            aCuisiner = null
        }

        // Onglets du bas : l'état de chaque onglet est conservé quand on en change.
        fun openTab(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        LaunchedEffect(aOuvrir) {
            val route = aOuvrir ?: return@LaunchedEffect
            if (route.startsWith("recipe/")) navController.navigate(route) { launchSingleTop = true } else openTab(route)
            aOuvrir = null
        }

        // Assistant culinaire : un seul, au niveau de l'appli, pour garder la
        // conversation d'un écran à l'autre.
        val assistant: AssistantViewModel = viewModel()
        val recipeRefreshTick by assistant.recipeRefreshTick.collectAsState()
        var assistantOpen by rememberSaveable { mutableStateOf(false) }
        fun cuisinerEnsemble(a: String, b: String? = null, echelle: Double = 1.0) =
            navController.navigate("meal?a=$a&scale=${echelle.toFloat()}" + if (b != null) "&b=$b" else "")
        fun openAssistant(recipe: RecipeContext? = null) {
            assistant.setContext(recipe)
            assistantOpen = true
        }

        val tabs = listOf(
            NavItem("home", tr("Recettes"), Icons.Default.MenuBook),
            NavItem("fridge", tr("Frigo"), Icons.Default.Kitchen),
            NavItem("planning", tr("Planning"), Icons.Default.CalendarMonth),
            NavItem("shopping", tr("Courses"), Icons.Default.ShoppingCart),
            NavItem("collections", tr("Carnets"), Icons.Default.CollectionsBookmark),
        )

        CompositionLocalProvider(LocalServerUrl provides serverUrl) {
        // Pas de marge système ici : chaque écran a son propre Scaffold, qui
        // gère déjà la barre d'état. L'ajouter aussi ici doublait l'espace vide
        // en haut de chaque écran.
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                // Barre flottante : une pilule, l'onglet ouvert s'élargit avec son nom.
                if (currentRoute in tabs.map { it.route }) {
                    FloatingNavBar(tabs, currentRoute, onSelect = { openTab(it) })
                }
            }
        ) { innerPadding ->
            NavHost(navController, startDestination = "home",
                // consumeWindowInsets : la barre du bas couvre déjà la barre de
                // navigation système, les écrans ne la rajoutent pas en dessous.
                modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
                composable("home") {
                    HomeScreen(
                        onRecipeClick = { id -> navController.navigate("recipe/$id") },
                        onCook = { id, servings -> navController.navigate("recipe/$id?cook=true&servings=$servings") },
                        onOpenTab = { route -> openTab(route) },
                        onAddClick = { navController.navigate("add") },
                        onSettingsClick = { navController.navigate("settings") },
                        onYearClick = { navController.navigate("year") },
                        onAchievementsClick = { navController.navigate("achievements") },
                        onAssistantClick = { openAssistant() },
                    )
                }
                composable("fridge") {
                    FridgeScreen(onRecipeClick = { id -> navController.navigate("recipe/$id") })
                }
                composable("planning") {
                    MealPlannerScreen(
                        onBack = { navController.popBackStack() },
                        onRecipeClick = { id -> navController.navigate("recipe/$id") },
                        onShoppingReady = { openTab("shopping") },
                        onCookTogether = { a, b -> cuisinerEnsemble(a, b) },
                    )
                }
                composable("shopping") {
                    ShoppingListScreen(onBack = { navController.popBackStack() })
                }
                composable("collections") {
                    CollectionsScreen(onOpen = { id -> navController.navigate("collection/$id") })
                }
                composable(
                    "collection/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { backStack ->
                    CollectionDetailScreen(
                        collectionId = backStack.arguments!!.getString("id")!!,
                        onBack = { navController.popBackStack() },
                        onRecipeClick = { id -> navController.navigate("recipe/$id") },
                    )
                }
                composable(
                    "recipe/{id}?cook={cook}&servings={servings}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("cook") { type = NavType.BoolType; defaultValue = false },
                        navArgument("servings") { type = NavType.IntType; defaultValue = 0 },
                    ),
                ) { backStack ->
                    val args = backStack.arguments!!
                    RecipeDetailScreen(
                        recipeId = args.getString("id")!!,
                        onBack = { navController.popBackStack() },
                        onAskAssistant = { r, question ->
                            openAssistant(RecipeContext(r.id, r.title))
                            // Question choisie sur la fiche (un ingrédient) : posée d'emblée.
                            question?.let { assistant.send(it) }
                        },
                        onWithAnother = { r, echelle -> cuisinerEnsemble(r.id, echelle = echelle) },
                        startCooking = args.getBoolean("cook"),
                        startServings = args.getInt("servings").takeIf { it > 0 },
                        refreshKey = recipeRefreshTick,
                    )
                }
                composable(
                    "meal?a={a}&b={b}&scale={scale}",
                    arguments = listOf(
                        navArgument("a") { type = NavType.StringType; nullable = true },
                        navArgument("b") { type = NavType.StringType; nullable = true },
                        navArgument("scale") { type = NavType.FloatType; defaultValue = 1f },
                    ),
                ) { backStack ->
                    val args = backStack.arguments!!
                    MealScreen(
                        ids = listOf(args.getString("a"), args.getString("b")),
                        echelle = args.getFloat("scale").toDouble(),
                        onBack = { navController.popBackStack() },
                        onFini = { openTab("home") },
                        demande = aCuisiner,
                        onDemande = { aCuisiner = null },
                        onRecettes = { recettesDuRepas = it },
                    )
                }
                composable("add") {
                    AddRecipeScreen(
                        sharedText = sharedText,
                        onSharedConsumed = { sharedText = null },
                        onBack = { navController.popBackStack() },
                        onSuccess = { id ->
                            navController.navigate("recipe/$id") { popUpTo("home") }
                        },
                        onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                    )
                }
                composable("year") {
                    YearScreen(
                        onBack = { navController.popBackStack() },
                        onRecipeClick = { id -> navController.navigate("recipe/$id") },
                    )
                }
                composable("achievements") {
                    AchievementsScreen(onBack = { navController.popBackStack() })
                }
                composable("settings") {
                    SettingsScreen(onBack = { navController.popBackStack() })
                }
            }
        }
        if (assistantOpen) {
            AssistantSheet(
                vm = assistant,
                onDismiss = { assistantOpen = false },
                onOpenRecipe = { id ->
                    assistantOpen = false
                    navController.navigate("recipe/$id")
                },
                onOpenTab = { route ->
                    assistantOpen = false
                    openTab(route)
                },
                onOpenCollection = { id ->
                    assistantOpen = false
                    navController.navigate("collection/$id")
                },
            )
        }
        }
    }

    companion object {
        const val ACTION_CUISINER = "com.popote.CUISINER"
        const val ACTION_OUVRIR = "com.popote.OUVRIR"
        const val EXTRA_RECETTE = "recette"
        const val EXTRA_ONGLET = "onglet"
    }
}
