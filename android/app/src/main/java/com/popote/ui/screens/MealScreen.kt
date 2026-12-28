package com.popote.ui.screens

import android.app.Application
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.popote.data.*
import com.popote.ui.components.heroColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Une recette du repas, aux portions et à la durée voulues. */
data class Plat(val recette: Recipe, val echelle: Double = 1.0, val minutes: Int = recette.totalTime)

data class EtatRepas(
    val plats: List<Plat?> = listOf(null, null),
    /** Choisie par l'utilisateur ; null : on en propose une. */
    val heure: LocalTime? = null,
    val finis: Set<Int> = emptySet(),
    val erreur: String? = null,
)

class MealViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)
    private val _etat = MutableStateFlow(EtatRepas())
    val etat = _etat.asStateFlow()
    private val _recettes = MutableStateFlow<List<Recipe>>(emptyList())
    val recettes = _recettes.asStateFlow()
    private var lance = false
    private var recherche: Job? = null

    fun demarrer(ids: List<String?>, echelle: Double) {
        if (lance) return
        lance = true
        ids.forEachIndexed { i, id -> if (id != null) choisir(i, id, if (i == 0) echelle else 1.0) }
        chercher("")
    }

    fun choisir(rang: Int, id: String, echelle: Double = 1.0) {
        viewModelScope.launch {
            essayer { val r = repo.getRecipe(id).affichee(); poser(rang) { Plat(r, echelle) } }
        }
    }

    fun poser(rang: Int, plat: (Plat?) -> Plat?) =
        _etat.update { e -> e.copy(plats = e.plats.mapIndexed { i, p -> if (i == rang) plat(p) else p }, erreur = null) }

    fun heure(h: LocalTime) = _etat.update { it.copy(heure = h) }
    fun recommencer() = _etat.update { it.copy(finis = emptySet()) }
    fun finir(rang: Int) = _etat.update { it.copy(finis = it.finis + rang) }

    fun chercher(texte: String) {
        recherche?.cancel()
        recherche = viewModelScope.launch {
            if (texte.isNotEmpty()) delay(300)
            essayer { _recettes.value = repo.getRecipes(search = texte.ifBlank { null }).map { it.affichee() } }
        }
    }

    fun cuisinee(id: String, note: Int?) {
        viewModelScope.launch { essayer { repo.markCooked(id, LocalDate.now().toString(), note, null) } }
    }

    private suspend fun essayer(faire: suspend () -> Unit) {
        try { faire() } catch (e: CancellationException) { throw e } catch (e: Exception) { _etat.update { it.copy(erreur = repo.describe(e)) } }
    }
}

/** Deux recettes prêtes en même temps : quand commencer chacune, puis les deux aux fourneaux. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealScreen(
    ids: List<String?>, echelle: Double, onBack: () -> Unit, onFini: () -> Unit,
    /** Minuteur touché : sa recette passe devant. */
    demande: String? = null, onDemande: () -> Unit = {},
    onRecettes: (Set<String>) -> Unit = {},
    vm: MealViewModel = viewModel(),
) {
    LaunchedEffect(Unit) { vm.demarrer(ids, echelle) }
    val etat by vm.etat.collectAsState()
    val recettes by vm.recettes.collectAsState()
    val context = LocalContext.current
    val autoriser = autorisationNotifications()
    var enCuisine by rememberSaveable { mutableStateOf(false) }
    var devant by rememberSaveable { mutableIntStateOf(0) }
    val plats = etat.plats.filterNotNull()
    LaunchedEffect(plats) { onRecettes(plats.mapTo(mutableSetOf()) { it.recette.id }.takeIf { it.size == 2 } ?: emptySet()) }

    DisposableEffect(enCuisine) {
        val window = (context as? ComponentActivity)?.window
        if (enCuisine) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    LaunchedEffect(demande, plats.size) {
        val rang = etat.plats.indexOfFirst { it != null && it.recette.id == demande }
        if (demande != null && rang >= 0 && plats.size == 2) { devant = rang; enCuisine = true; onDemande() }
    }

    if (enCuisine && plats.size == 2) {
        BackHandler { enCuisine = false }
        DeuxRecettes(plats, devant, { devant = it }, etat.finis, onExit = { enCuisine = false }) { rang, notee, note ->
            Minuteurs.retirerDe(context, plats[rang].recette.id)
            if (notee) vm.cuisinee(plats[rang].recette.id, note)
            if (1 - rang in etat.finis) onFini() else { vm.finir(rang); devant = 1 - rang }
        }
        return
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(tr("Repas complet")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Retour")) } },
        )
    }) { marges ->
        // Les heures de départ avancent avec l'horloge quand on est déjà en retard.
        var maintenant by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) { while (true) { delay(20_000); maintenant = LocalDateTime.now() } }
        PreparerRepas(
            etat, recettes, maintenant, Modifier.padding(marges),
            onChercher = vm::chercher, onChoisir = vm::choisir, onPlat = { i, p -> vm.poser(i) { p } }, onHeure = vm::heure,
            onCuisiner = { organisation ->
                autoriser()
                Minuteurs.retirerDeparts(context)
                // La recette à commencer plus tard s'annonce elle-même, même téléphone en veille.
                organisation.departs.forEach { d ->
                    val attente = Duration.between(LocalDateTime.now(), d.debut).seconds.toInt()
                    val r = plats[d.rang].recette
                    if (attente > 60) Minuteurs.lancer(context, r.id, r.title, tr("Commencer"), attente, depart = true)
                }
                vm.heure(organisation.pret.toLocalTime())
                vm.recommencer()
                devant = organisation.departs.first().rang
                enCuisine = true
            },
        )
    }
}

/** Le mode cuisine de l'une ou de l'autre ; chacune garde son étape. */
@Composable
internal fun DeuxRecettes(
    plats: List<Plat>, devant: Int, onDevant: (Int) -> Unit, finis: Set<Int>, onExit: () -> Unit,
    onFini: (rang: Int, notee: Boolean, note: Int?) -> Unit,
) {
    val garde = rememberSaveableStateHolder()
    val plat = plats[devant]
    val mainsLibres = rememberSaveable { mutableStateOf(false) }
    garde.SaveableStateProvider(plat.recette.id) {
        CookingModeOverlay(
            plat.recette, plat.echelle, onExit = onExit,
            onCooked = { note -> onFini(devant, true, note) }, onSansNote = { onFini(devant, false, null) },
            mainsLibres = mainsLibres,
            onglets = {
                val hero = heroColors()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    plats.forEachIndexed { i, p ->
                        Surface(
                            onClick = { onDevant(i) }, shape = CircleShape,
                            color = if (i == devant) hero.content else hero.raised,
                            contentColor = if (i == devant) hero.raised.copy(alpha = 1f) else hero.content,
                            modifier = Modifier.weight(1f).semantics { role = Role.Tab; selected = i == devant },
                        ) {
                            Box(Modifier.height(48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                                Text((if (i in finis) "✓ " else "") + p.recette.title, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
        )
    }
}

private val HEURE = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun PreparerRepas(
    etat: EtatRepas, recettes: List<Recipe>, maintenant: LocalDateTime, modifier: Modifier = Modifier,
    onChercher: (String) -> Unit, onChoisir: (rang: Int, id: String) -> Unit, onPlat: (rang: Int, Plat?) -> Unit,
    onHeure: (LocalTime) -> Unit, onCuisiner: (Organisation) -> Unit,
) {
    var choix by rememberSaveable { mutableStateOf<Int?>(null) }
    var horloge by rememberSaveable { mutableStateOf(false) }
    val plats = etat.plats.filterNotNull()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("Deux recettes prêtes en même temps : Popote te dit quand commencer chacune."),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        etat.erreur?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        etat.plats.forEachIndexed { i, plat ->
            if (plat != null) CartePlat(plat, onChange = { onPlat(i, it) }, onRetirer = { onPlat(i, null) })
            else OutlinedButton(onClick = { choix = i }, Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp))
                Text(if (i == 0) tr("Choisir la première recette") else tr("Choisir la deuxième recette"))
            }
        }
        if (plats.size == 2) {
            val minutes = plats.map { it.minutes }
            val heure = etat.heure ?: heureProposee(minutes.max(), maintenant)
            val o = organiser(minutes, prochaineFois(heure, maintenant), maintenant)
            val sansDuree = minutes.any { it <= 0 }
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(tr("Prêt à"), style = MaterialTheme.typography.titleMedium)
                        FilledTonalButton(onClick = { horloge = true }) { Text(heure.format(HEURE), style = MaterialTheme.typography.titleLarge) }
                        if (o.pret.toLocalDate() != maintenant.toLocalDate()) Text(tr("demain"))
                    }
                    if (o.tard) Text(tr("Trop juste pour cette heure-là : au plus tôt, tout sera prêt à {0}.", o.pret.format(HEURE)),
                        color = MaterialTheme.colorScheme.error)
                    if (sansDuree) Text(tr("Indique la durée de chaque recette pour savoir quand commencer."), color = MaterialTheme.colorScheme.error)
                    else {
                        o.departs.forEach { Ligne(it.debut, tr("Commencer : {0}", plats[it.rang].recette.title)) }
                        Ligne(o.pret, tr("À table !"))
                    }
                    Button(onClick = { onCuisiner(o) }, enabled = !sansDuree, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(tr("Cuisiner les deux")) }
                    Text(tr("Calculé avec le temps de préparation et de cuisson de chaque recette. Garde un peu de marge si tu cuisines seul(e)."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (horloge) ChoixHeure(heure, { horloge = false }) { horloge = false; onHeure(it) }
        }
    }
    choix?.let { rang ->
        ChoixRecette(recettes.filter { r -> plats.none { it.recette.id == r.id } }, onChercher, { choix = null; onChercher("") }) {
            choix = null; onChercher(""); onChoisir(rang, it)
        }
    }
}

@Composable
private fun Ligne(quand: LocalDateTime, texte: String) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Text(quand.format(HEURE), fontWeight = FontWeight.Bold)
    Text(texte)
}

@Composable
private fun CartePlat(plat: Plat, onChange: (Plat) -> Unit, onRetirer: () -> Unit) = Card {
    val r = plat.recette
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = onRetirer) { Icon(Icons.Default.Close, tr("Choisir une autre recette")) }
        }
        Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val base = r.servings?.takeIf { it > 0 }
            if (base != null) {
                val n = (base * plat.echelle).roundToInt().coerceAtLeast(1)
                IconButton(onClick = { onChange(plat.copy(echelle = (n - 1.0) / base)) }, enabled = n > 1) { Icon(Icons.Default.Remove, tr("Une portion de moins")) }
                Text(tr("{0} portion{1}", n, pluriel(n)))
                IconButton(onClick = { onChange(plat.copy(echelle = (n + 1.0) / base)) }) { Icon(Icons.Default.Add, tr("Une portion de plus")) }
            }
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                if (plat.minutes > 0) "${plat.minutes}" else "", { onChange(plat.copy(minutes = it.filter(Char::isDigit).take(4).toIntOrNull()?.coerceAtMost(1440) ?: 0)) },
                label = { Text(tr("Durée")) }, suffix = { Text("min") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(120.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoixHeure(heure: LocalTime, onFermer: () -> Unit, onChoisir: (LocalTime) -> Unit) {
    val etat = rememberTimePickerState(heure.hour, heure.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onFermer,
        text = { TimePicker(etat) },
        confirmButton = { Button(onClick = { onChoisir(LocalTime.of(etat.hour, etat.minute)) }) { Text(tr("OK")) } },
        dismissButton = { TextButton(onClick = onFermer) { Text(tr("Annuler")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoixRecette(recettes: List<Recipe>, onChercher: (String) -> Unit, onFermer: () -> Unit, onChoisir: (String) -> Unit) =
    ModalBottomSheet(onDismissRequest = onFermer, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        var texte by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(texte, { texte = it; onChercher(it) }, placeholder = { Text(tr("Rechercher une recette…")) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.8f)) {
            items(recettes, key = { it.id }) { r ->
                ListItem(
                    headlineContent = { Text(r.title) },
                    trailingContent = if (r.totalTime > 0) ({ Text("${r.totalTime} min") }) else null,
                    modifier = Modifier.clickable { onChoisir(r.id) },
                )
            }
        }
    }
