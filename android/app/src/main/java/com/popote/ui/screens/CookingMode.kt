package com.popote.ui.screens

import com.popote.data.tr
import com.popote.data.pluriel
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ShoppingBasket
import com.popote.ui.components.heroColors
import com.popote.ui.components.Cuisine
import com.popote.ui.components.LocalHeroColors
import com.popote.ui.components.SurEtagere
import com.popote.ui.components.couleursCuisine
import com.popote.ui.components.lumiereA
import com.popote.ui.components.ambiance
import com.popote.ui.components.ordreEtagere
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.popote.data.Commande
import com.popote.data.Ecoute
import com.popote.data.Ingredient
import com.popote.data.commandeDe
import com.popote.data.Minuteurs
import com.popote.data.Notifications
import com.popote.data.ReglagesCuisine
import com.popote.data.TouchesVolume
import com.popote.data.Voix
import com.popote.data.Recipe
import com.popote.ui.components.Stars
import com.popote.ui.components.formatSeconds
import com.popote.ui.components.ingredientAmount
import com.popote.ui.components.ingredientsParEtape
import com.popote.ui.components.sectionStart
import com.popote.ui.components.RecipePartTitle
import com.popote.ui.components.parseStepSeconds
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookingModeOverlay(
    recipe: Recipe,
    scale: Double = 1.0,
    onExit: () -> Unit,
    onCooked: (rating: Int?) -> Unit,
    onSansNote: () -> Unit = onExit,
    // Repas complet : de quoi passer d'une recette à l'autre.
    onglets: @Composable () -> Unit = {},
    // Micro ouvert ; partagé par les recettes d'un repas complet.
    mainsLibres: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
) {
    val context = LocalContext.current
    val ingredients = recipe.ingredients
    // Page 0 = « mise en place » (tous les ingrédients et leurs quantités),
    // puis une page par étape.
    val offset = if (ingredients.isNotEmpty()) 1 else 0
    // rememberSaveable : tourner le téléphone ne ramène pas à la mise en place.
    var page by rememberSaveable { mutableIntStateOf(0) }
    val ready = rememberSaveable(saver = listSaver({ it.toList() }, { it.toMutableStateList() })) { mutableStateListOf<Int>() }
    var showAllIngredients by rememberSaveable { mutableStateOf(false) }
    var finished by rememberSaveable { mutableStateOf(false) }
    var finalRating by rememberSaveable { mutableStateOf<Int?>(null) }
    val timers by Minuteurs.liste.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val steps = recipe.steps
    val pageCount = steps.size + offset
    val stepIdx = page - offset
    val step = steps.getOrNull(stepIdx)
    val stepSeconds = step?.let { parseStepSeconds(it.text) }
    val parEtape = remember(recipe) { ingredientsParEtape(ingredients, steps) }
    val stepIngredients = parEtape.getOrNull(stepIdx).orEmpty().map { ingredients[it] }
    val servings = recipe.servings?.let { (it * scale).roundToInt() }
    fun toggleReady(i: Int) { if (i in ready) ready.remove(i) else ready.add(i) }

    // Tic d'horloge tant qu'un minuteur tourne. La sonnerie vient d'Android
    // (Minuteurs) ; verifier() ne la rattrape que si le réveil a du retard.
    LaunchedEffect(Unit) { Minuteurs.charger(context) }
    val anyRunning = timers.any { it.fin != null }
    LaunchedEffect(anyRunning) {
        while (anyRunning) {
            now = System.currentTimeMillis()
            Minuteurs.verifier(context)
            delay(500)
        }
    }

    val autoriser = autorisationNotifications()
    val vocal = remember { Ecoute.disponible(context) }
    fun startTimer(label: String, seconds: Int) {
        autoriser()
        Minuteurs.lancer(context, recipe.id, recipe.title, label, seconds)
        now = System.currentTimeMillis()
    }

    val last = page >= pageCount - 1
    fun suivant() { if (last) finished = true else page++ }
    fun precedent() { if (page > 0) page-- }

    // Lecture à voix haute de chaque étape, et de la fin des minuteurs.
    val reglages = remember { ReglagesCuisine(context) }
    var lecture by remember { mutableStateOf(reglages.lecture) }
    var touches by remember { mutableStateOf(reglages.touches) }
    var nouveauMinuteur by rememberSaveable { mutableStateOf(false) }
    val voix = remember(lecture) { if (lecture) Voix(context) else null }
    DisposableEffect(voix) { onDispose { voix?.fermer() } }
    fun lire(tout: Boolean) = voix?.dire(when {
        step != null -> tr("Étape {0}", stepIdx + 1) + ". " + step.text
        tout -> ingredients.joinToString(", ") { "${ingredientAmount(it, scale)} ${it.name}".trim() }
        else -> tr("Mise en place")
    })
    LaunchedEffect(voix, page) { lire(tout = false) }
    LifecycleResumeEffect(lecture) {
        Notifications.annonceParEcran = lecture
        onPauseOrDispose { Notifications.annonceParEcran = false }
    }
    val finis = timers.filter { it.fini }.map { it.id }
    LaunchedEffect(finis, voix) {
        if (voix == null || finis.isEmpty()) return@LaunchedEffect
        val debut = System.currentTimeMillis()
        while (System.currentTimeMillis() - debut < Notifications.DUREE_SONNERIE) {
            Notifications.bip(context)
            delay(1800)
            voix.dire(timers.filter { it.fini }.joinToString(" ") { it.annonce() })
            delay(8000)
        }
    }
    // Mains libres : les commandes du site, à la voix.
    var ecoute by mainsLibres
    var entendu by remember { mutableStateOf("") }
    var panneMicro by remember { mutableStateOf<String?>(null) }
    val parVoix by rememberUpdatedState { texte: String ->
        entendu = texte
        when (commandeDe(texte)) {
            Commande.SUIVANT -> suivant()
            Commande.PRECEDENT -> precedent()
            Commande.RELIRE -> if (lecture) lire(tout = true) else { lecture = true; reglages.lecture = true }
            Commande.MINUTEUR -> if (stepSeconds != null) {
                startTimer(tr("Étape {0}", stepIdx + 1), stepSeconds)
                voix?.dire(tr("Minuteur lancé"))
            } else voix?.dire(tr("Pas de durée dans cette étape"))
            Commande.INGREDIENTS -> {
                showAllIngredients = true
                voix?.dire(ingredients.joinToString(", ") { "${ingredientAmount(it, scale)} ${it.name}".trim() })
            }
            Commande.FINI -> finished = true
            null -> {}
        }
    }
    val parle by rememberUpdatedState { voix?.parle == true }
    LifecycleResumeEffect(ecoute) {
        val micro = if (ecoute) Ecoute(context, { parle() }, { parVoix(it) }) {
            ecoute = false
            panneMicro = tr("La reconnaissance vocale du téléphone ne répond pas.")
        } else null
        micro?.demarrer()
        onPauseOrDispose { micro?.fermer() }
    }
    fun ouvrirMicro() {
        entendu = ""; panneMicro = null; ecoute = true
        // Comme sur le site : mains libres, chaque étape est aussi lue.
        if (!lecture) { lecture = true; reglages.lecture = true }
    }
    val demandeMicro = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { oui ->
        if (oui) ouvrirMicro() else panneMicro = tr("Autorise le micro dans les réglages du téléphone pour les commandes vocales.")
    }
    DisposableEffect(touches, page, last) {
        val action: (Boolean) -> Unit = { plus -> if (plus) suivant() else precedent() }
        if (touches) TouchesVolume.action = action
        onDispose { if (TouchesVolume.action === action) TouchesVolume.action = null }
    }

    // Le décor du site : la cuisine se réchauffe d'étape en étape et les
    // ingrédients tombent dans la casserole quand l'étape les cite.
    val avancement = if (steps.size > 1) stepIdx.coerceAtLeast(0) / (steps.size - 1f) else 0f
    val etagere = remember(recipe) { ordreEtagere(ingredients, steps).filter { it.second != null } }
    val ambiance = remember(recipe) { ambiance(recipe) }
    val fond by animateColorAsState(lumiereA(avancement, ambiance).fond, tween(1400), label = "fond")
    val hero = couleursCuisine(fond)
    val cs = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalHeroColors provides hero) {
    BoxWithConstraints(Modifier.fillMaxSize().background(fond)) {
        // Place gardée sous le texte pour la casserole et l'étagère ; sur un
        // petit écran, ou devant la liste de mise en place, le décor s'efface.
        val decorVisible = stepIdx >= 0 && maxHeight >= 640.dp
        // Une étape longue passe devant l'étagère : son minuteur reste visible.
        val longue = (steps.getOrNull(stepIdx)?.text?.length ?: 0) > 130
        val place = if (!decorVisible) 0.dp else if (maxHeight >= 780.dp && !longue) 256.dp else 172.dp
        val presence by animateFloatAsState(if (decorVisible) 1f else 0.22f, tween(600), label = "décor")
        Cuisine(
            etagere.map { (ing, etape) -> SurEtagere(ing.name, etape!! <= stepIdx) },
            feu = when { stepIdx < 0 -> 0f; stepIdx >= steps.size - 1 -> 0.3f; else -> 0.6f + 0.4f * avancement },
            vapeur = if (stepIdx < 0) 0f else 0.3f + 0.45f * avancement,
            avancement = avancement, fondu = fond,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 48.dp)
                .fillMaxWidth().height(528.dp).graphicsLayer { alpha = presence },
            ambiance = ambiance,
        )
    Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = hero.content) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledIconButton(onClick = onExit, modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = hero.raised, contentColor = hero.content)) {
                    Icon(Icons.Default.Close, tr("Quitter le mode cuisine"))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(recipe.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (servings?.let { tr("{0} portion{1} · ", it, pluriel(it)) } ?: "") + tr("écran toujours allumé"),
                        style = MaterialTheme.typography.labelMedium, color = hero.muted,
                    )
                }
                if (ingredients.isNotEmpty()) {
                    FilledIconButton(onClick = { showAllIngredients = true }, modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = hero.raised, contentColor = hero.content)) {
                        Icon(Icons.Default.ShoppingBasket, tr("Tous les ingrédients"))
                    }
                } else Spacer(Modifier.size(48.dp))
            }

            onglets()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pageCount in 1..24) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        repeat(pageCount) { i ->
                            Box(
                                Modifier.weight(1f).height(8.dp).clip(CircleShape).background(
                                    when {
                                        i < page -> hero.accent
                                        i == page -> hero.content
                                        else -> hero.raised
                                    }
                                )
                            )
                        }
                    }
                } else {
                    LinearProgressIndicator(
                        progress = { if (pageCount == 0) 1f else (page + 1).toFloat() / pageCount },
                        color = hero.accent, trackColor = hero.raised,
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    )
                }
                Text(
                    if (stepIdx < 0) tr("Mise en place") else tr("Étape {0} sur {1}", stepIdx + 1, steps.size),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp, color = hero.accent,
                )
            }

            // Minuteurs en cours (plusieurs à la fois), puis les outils.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                timers.forEach { t ->
                    val left = t.resteA(now)
                    // Celui d'une autre recette dit laquelle.
                    val nom = if (t.recetteId == recipe.id) t.nom else "${t.recette} · ${t.nom}"
                    // Toucher la pastille met en pause ou relance, ou arrête la sonnerie ; la croix la retire.
                    Surface(
                        onClick = { if (t.fini) Minuteurs.retirer(context, t.id) else Minuteurs.basculer(context, t.id) },
                        shape = CircleShape,
                        color = if (t.fini) cs.tertiaryContainer else hero.accent,
                        contentColor = if (t.fini) cs.onTertiaryContainer else hero.onAccent,
                    ) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (t.fini) t.annonce(nom) else "$nom ${formatSeconds(left)}${if (t.fin == null) " ⏸" else ""}",
                                fontWeight = FontWeight.Bold,
                            )
                            IconButton(onClick = { Minuteurs.retirer(context, t.id) }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.Close, tr("Retirer le minuteur"), Modifier.size(16.dp))
                            }
                        }
                    }
                }
                Outil(tr("Minuteur"), Icons.Default.Add) { nouveauMinuteur = true }
                if (vocal) Outil(tr("Mains libres"), Icons.Default.Mic, actif = ecoute) {
                    when {
                        ecoute -> ecoute = false
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> ouvrirMicro()
                        else -> demandeMicro.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                Outil(tr("Lecture"), Icons.AutoMirrored.Filled.VolumeUp, actif = lecture) { lecture = !lecture; reglages.lecture = lecture }
                if (lecture) Outil(tr("Relire"), Icons.Default.Replay) { lire(tout = true) }
                Outil(tr("Touches volume"), Icons.Default.UnfoldMore, actif = touches) { touches = !touches; reglages.touches = touches }
            }

            (panneMicro ?: if (ecoute) tr("Dis « suivant », « précédent », « relis », « minuteur » ou « ingrédients »") +
                (if (entendu.isNotEmpty()) tr(" · entendu : « {0} »", entendu) else "") else null)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = hero.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            if (stepIdx < 0) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text(
                        (servings?.let { tr("Pour {0} portion{1} · ", it, pluriel(it)) } ?: "") + tr("coche au fur et à mesure"),
                        style = MaterialTheme.typography.bodyLarge, color = hero.muted,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    ingredients.forEachIndexed { i, ing ->
                        sectionStart(ingredients, i) { it.section }?.let { PartTitle(it, hero.accent) }
                        IngredientLine(ing, scale, checked = i in ready, onToggle = { toggleReady(i) })
                    }
                }
            } else if (step != null) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // Partie de la recette en cours (« Pâte », « Glaçage »).
                    step.section?.takeIf { it.isNotBlank() }?.let { PartTitle(it, hero.accent) }
                    Text(step.text, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
                    // Les étapes disent « ajouter la farine », rarement combien :
                    // les quantités des ingrédients cités, sous les yeux.
                    if (stepIngredients.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            stepIngredients.forEach { ing ->
                                Row(
                                    Modifier.clip(CircleShape).background(hero.raised).padding(start = 6.dp, end = 14.dp).height(42.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val amount = ingredientAmount(ing, scale)
                                    if (amount.isNotBlank()) Surface(shape = CircleShape, color = hero.accent, contentColor = hero.onAccent) {
                                        Text(amount, Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
                                    } else Spacer(Modifier.width(6.dp))
                                    Text(ing.name, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (stepSeconds != null) {
                        Surface(shape = RoundedCornerShape(28.dp), color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Icon(Icons.Default.Timer, null, Modifier.size(36.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(formatSeconds(stepSeconds), fontSize = 28.sp, fontWeight = FontWeight.Black)
                                    Text(tr("pour cette étape"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { startTimer(tr("Étape {0}", stepIdx + 1), stepSeconds) },
                                    colors = ButtonDefaults.buttonColors(containerColor = cs.onTertiaryContainer, contentColor = cs.tertiaryContainer),
                                    modifier = Modifier.height(48.dp),
                                ) { Text(tr("Lancer"), fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(tr("Cette recette n'a pas d'étapes."), color = hero.muted)
                }
            }

            if (place > 0.dp) Spacer(Modifier.height(place))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = ::precedent, enabled = page > 0,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = hero.raised, contentColor = hero.content,
                        disabledContainerColor = hero.raised, disabledContentColor = hero.content.copy(alpha = 0.4f),
                    ),
                    modifier = Modifier.width(80.dp).height(72.dp),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Étape précédente"), Modifier.size(28.dp)) }
                Button(
                    onClick = ::suivant,
                    colors = ButtonDefaults.buttonColors(containerColor = hero.accent, contentColor = hero.onAccent),
                    modifier = Modifier.weight(1f).height(72.dp),
                ) {
                    if (last) Icon(Icons.Default.Check, null, Modifier.size(28.dp).padding(end = 6.dp))
                    Text(
                        when {
                            last -> tr("Terminé !")
                            stepIdx < 0 -> tr("C'est parti")
                            else -> tr("Étape suivante")
                        },
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
    }
    }

    if (nouveauMinuteur) NouveauMinuteur(
        numero = timers.size + 1, onDismiss = { nouveauMinuteur = false },
        onLancer = { nom, secondes -> nouveauMinuteur = false; startTimer(nom, secondes) },
    )

    if (showAllIngredients) {
        ModalBottomSheet(onDismissRequest = { showAllIngredients = false }) {
            Column(
                Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(tr("🧺 Ingrédients") + (servings?.let { tr(" · {0} portion{1}", it, pluriel(it)) } ?: ""),
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
                ingredients.forEachIndexed { i, ing ->
                    sectionStart(ingredients, i) { it.section }?.let { RecipePartTitle(it) }
                    IngredientLine(ing, scale, checked = i in ready, onToggle = { toggleReady(i) })
                }
            }
        }
    }

    if (finished) {
        AlertDialog(
            onDismissRequest = { finished = false },
            title = { Text(tr("Bon appétit ! 🍽️")) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Comment c'était ?"))
                    Spacer(Modifier.height(8.dp))
                    Stars(finalRating, onChange = { finalRating = it }, size = 34.sp)
                }
            },
            confirmButton = {
                Button(onClick = { finished = false; Minuteurs.retirerDe(context, recipe.id); onCooked(finalRating) }) { Text(tr("Marquer comme cuisinée")) }
            },
            dismissButton = { TextButton(onClick = { finished = false; onSansNote() }) { Text(tr("Sortir sans noter")) } },
        )
    }
}

/** Demande au besoin le droit de notifier : au premier minuteur, c'est là qu'on comprend à quoi il sert. */
@Composable
internal fun autorisationNotifications(): () -> Unit {
    val context = LocalContext.current
    val demande = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { oui -> if (oui) Minuteurs.montrerEnCours(context) }
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) demande.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Pastille d'outil, à côté des minuteurs. [actif] : null pour un simple bouton. */
@Composable
private fun Outil(nom: String, icone: ImageVector, actif: Boolean? = null, onClick: () -> Unit) {
    val hero = heroColors()
    Surface(
        shape = CircleShape,
        color = if (actif == true) hero.accent else hero.raised,
        contentColor = if (actif == true) hero.onAccent else hero.content,
        modifier = Modifier.clip(CircleShape).then(
            if (actif == null) Modifier.clickable(role = Role.Button, onClick = onClick)
            else Modifier.toggleable(actif, role = Role.Switch) { onClick() },
        ),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 16.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icone, null, Modifier.size(20.dp))
            Text(nom, fontWeight = FontWeight.Bold)
        }
    }
}

/** « 1,5 » (minutes) → 90 secondes ; null si ce n'est pas une durée raisonnable. */
internal fun secondesDe(minutes: String): Int? =
    minutes.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 24 * 60 }?.let { (it * 60).roundToInt() }

/** Minuteur libre : une durée courante d'un toucher, ou la sienne. */
@Composable
private fun NouveauMinuteur(numero: Int, onDismiss: () -> Unit, onLancer: (nom: String, secondes: Int) -> Unit) {
    var nom by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf("") }
    val secondes = secondesDe(minutes)
    fun lancer(s: Int) = onLancer(nom.trim().ifEmpty { tr("Minuteur {0}", numero) }, s)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Nouveau minuteur")) },
        text = { ChampsMinuteur(nom, { nom = it }, minutes, { minutes = it }, onDuree = ::lancer) },
        confirmButton = { Button(onClick = { secondes?.let(::lancer) }, enabled = secondes != null) { Text(tr("Lancer")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuler")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChampsMinuteur(
    nom: String, onNom: (String) -> Unit, minutes: String, onMinutes: (String) -> Unit, onDuree: (secondes: Int) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    OutlinedTextField(nom, { onNom(it.take(40)) }, label = { Text(tr("Nom (facultatif)")) },
        placeholder = { Text(tr("Riz, œufs…")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(1, 3, 5, 10, 15, 20, 30, 45).forEach { m ->
            AssistChip(onClick = { onDuree(m * 60) }, label = { Text("$m min") })
        }
    }
    OutlinedTextField(minutes, onMinutes, label = { Text(tr("Autre durée (minutes)")) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
}

/** « 200 g · farine (tamisée) », quantité en évidence, cochable en mise en place. */
@Composable
private fun IngredientLine(
    ing: Ingredient,
    scale: Double,
    checked: Boolean? = null,
    onToggle: (() -> Unit)? = null,
) {
    val done = checked == true
    Row(
        Modifier.fillMaxWidth()
            .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (checked != null) Checkbox(
            checked = checked, onCheckedChange = { onToggle?.invoke() },
            colors = CheckboxDefaults.colors(
                checkedColor = heroColors().accent, checkmarkColor = heroColors().onAccent,
                uncheckedColor = LocalContentColor.current.copy(alpha = 0.7f),
            ),
        )
        Text(
            ingredientAmount(ing, scale),
            Modifier.widthIn(min = 72.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (done) LocalContentColor.current.copy(alpha = 0.5f) else heroColors().accent,
        )
        Column(Modifier.weight(1f)) {
            Text(ing.name, style = MaterialTheme.typography.titleMedium,
                color = LocalContentColor.current.copy(alpha = if (done) 0.5f else 1f),
                textDecoration = if (done) TextDecoration.LineThrough else null)
            if (!ing.notes.isNullOrBlank()) Text(ing.notes, style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.7f))
        }
    }
}

/** Titre d'une partie de la recette (« Pâte », « Glaçage ») sur le fond sombre. */
@Composable
private fun PartTitle(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black,
        letterSpacing = 1.sp, color = color, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}
