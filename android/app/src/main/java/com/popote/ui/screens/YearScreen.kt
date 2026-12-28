package com.popote.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.popote.data.*
import com.popote.ui.components.LocalServerUrl
import com.popote.ui.components.imageUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

class YearViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)
    private val _annee = MutableStateFlow<CuisineYear?>(null)
    val annee = _annee.asStateFlow()
    private val _erreur = MutableStateFlow<String?>(null)
    val erreur = _erreur.asStateFlow()
    private var demandee = LocalDate.now().year
    private var enCours: Job? = null

    init { charger() }

    fun charger(annee: Int = demandee) {
        demandee = annee
        enCours?.cancel()
        enCours = viewModelScope.launch {
            try { _annee.value = repo.getYear(annee); _erreur.value = null }
            catch (e: Exception) { if (e !is kotlinx.coroutines.CancellationException) _erreur.value = repo.describe(e) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(onBack: () -> Unit, onRecipeClick: (String) -> Unit, vm: YearViewModel = viewModel()) {
    val annee by vm.annee.collectAsState()
    val erreur by vm.erreur.collectAsState()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(tr("Mon année en cuisine")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Retour")) } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            erreur?.let {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { vm.charger() }) { Text(tr("Réessayer")) }
                }
            }
            when (val a = annee) {
                null -> if (erreur == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else -> Annee(a, onAnnee = vm::charger, onRecipeClick)
            }
        }
    }
}

@Composable
internal fun Annee(a: CuisineYear, onAnnee: (Int) -> Unit, onRecipeClick: (String) -> Unit) {
    val server = LocalServerUrl.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (a.years.size > 1) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                a.years.take(4).forEach { FilterChip(it == a.year, { onAnnee(it) }, { Text("$it") }) }
            }
        }
        if (a.dishes == 0) item {
            Text(tr("Rien de noté en {0} pour l'instant. Après un repas, note-le sur la fiche de la recette : ton année se remplira ici.", a.year))
        } else {
            item { Chiffres(a) }
            item { Calendrier(a) }
            item { Barres(tr("Les plus cuisinées"), a.top.map { Triple(it.title, it.count) { onRecipeClick(it.recipe_id) } }) }
            item {
                Barres(tr("Par catégorie"), a.categories.map { c ->
                    Triple(c.category?.let { tr(it).replaceFirstChar(Char::uppercase) } ?: tr("Sans catégorie"), c.count, null)
                })
            }
        }
        if (a.forgotten.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 12.dp)) {
                    Text(tr("Recettes oubliées"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (a.forgotten_total > 1) tr("{0} recettes ajoutées il y a plus de six mois, jamais cuisinées.", a.forgotten_total)
                        else tr("1 recette ajoutée il y a plus de six mois, jamais cuisinée."),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(a.forgotten, key = { it.recipe_id }) { r ->
                Card(onClick = { onRecipeClick(r.recipe_id) }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val image = imageUrl(r.thumbnail_url, server)
                        if (image != null) AsyncImage(image, null, Modifier.size(72.dp), contentScale = ContentScale.Crop)
                        else Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { Text("🍽️", style = MaterialTheme.typography.headlineSmall) }
                        Text(r.title, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chiffres(a: CuisineYear) {
    val note = a.average_rating?.let { String.format(Langue.locale, "%.1f / 5", it) } ?: "–"
    val tuiles = listOf("${a.dishes}" to tr("plats cuisinés"), "${a.recipes}" to tr("recettes différentes"),
        "${a.discovered}" to tr("faites pour la première fois"), note to tr("note moyenne"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tuiles.chunked(2).forEach { rangee ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rangee.forEach { (valeur, nom) ->
                    Card(Modifier.weight(1f).fillMaxHeight()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(valeur, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                            Text(nom, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Une seule teinte, de plus en plus forte : 1, 2, puis 3 plats ou plus. */
@Composable
private fun teinte(plats: Int): Color {
    val cs = MaterialTheme.colorScheme
    val force = when (plats) { 1 -> 0.45f; 2 -> 0.72f; else -> 1f }
    return cs.primary.copy(alpha = force).compositeOver(cs.surface)
}

/** Douze petits mois ; toucher un jour coloré dit ce qui a été cuisiné. */
@Composable
private fun Calendrier(a: CuisineYear) {
    var vu by remember(a.year) { mutableStateOf<CookedDay?>(null) }
    val parJour = remember(a) { a.days.associateBy { it.date } }
    fun phrase(j: CookedDay): String {
        val d = LocalDate.parse(j.date)
        return "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Langue.locale)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Langue.locale)} : ${j.titles.joinToString(", ")}"
            .replaceFirstChar { it.uppercase() }
    }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (a.days.size > 1) tr("{0} jours aux fourneaux", a.days.size) else tr("1 jour aux fourneaux"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("1", "2", tr("3 ou plus")).forEachIndexed { i, nom ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(12.dp).background(teinte(i + 1), RoundedCornerShape(3.dp)))
                    Text(nom, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(tr("plats par jour"), style = MaterialTheme.typography.bodySmall)
        }
        Text(tr("Touche un jour coloré pour voir ses plats."), style = MaterialTheme.typography.bodyMedium)
        (1..12).chunked(2).forEach { paire ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                paire.forEach { m ->
                    val mois = YearMonth.of(a.year, m)
                    val vides = mois.atDay(1).dayOfWeek.value - 1
                    Column(Modifier.weight(1f)) {
                        Text(mois.month.getDisplayName(TextStyle.FULL_STANDALONE, Langue.locale).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        (0 until vides + mois.lengthOfMonth()).chunked(7).forEach { semaine ->
                            Row {
                                (0..6).forEach { i ->
                                    val n = semaine.getOrNull(i)?.let { it - vides + 1 }?.takeIf { it >= 1 }
                                    val jour = n?.let { parJour[mois.atDay(it).toString()] }
                                    val forme = RoundedCornerShape(4.dp)
                                    // La zone touchée comprend l'espace entre les cases.
                                    Box(Modifier.weight(1f).aspectRatio(1f)
                                        .then(if (jour != null) Modifier.clickable { vu = jour }.semantics { contentDescription = phrase(jour) } else Modifier)
                                        .padding(1.dp).clip(forme)
                                        .background(when { jour != null -> teinte(jour.count); n != null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f); else -> Color.Transparent })
                                        .then(if (jour != null && jour == vu) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, forme) else Modifier))
                                }
                            }
                        }
                    }
                }
            }
            // Juste sous le mois touché, pour rester à l'écran.
            vu?.takeIf { LocalDate.parse(it.date).monthValue in paire }?.let {
                Text(phrase(it), Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp)).padding(12.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Barres horizontales d'une seule teinte, valeur au bout. */
@Composable
private fun Barres(titre: String, lignes: List<Triple<String, Int, (() -> Unit)?>>) {
    val max = lignes.maxOf { it.second }.toFloat()
    Column(Modifier.padding(top = 12.dp)) {
        Text(titre, style = MaterialTheme.typography.titleMedium)
        lignes.forEach { (nom, valeur, action) ->
            Column(Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(onClick = action) else Modifier).padding(vertical = 8.dp)) {
                Text(nom, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.fillMaxWidth(0.85f * valeur / max).height(12.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                    Text("$valeur", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
