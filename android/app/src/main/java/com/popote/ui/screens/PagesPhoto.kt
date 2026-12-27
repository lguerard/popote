package com.popote.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.popote.data.tr
import java.io.File

const val MAX_PHOTOS = 4

/** Fichier vide de notre cache que l'appareil photo remplira. */
private fun nouvellePhoto(context: Context): Uri {
    val dossier = File(context.cacheDir, "photos").apply { mkdirs() }
    // Une photo déjà envoyée ne sert plus : ménage au bout d'un jour.
    dossier.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000 }?.forEach { it.delete() }
    return FileProvider.getUriForFile(context, "${context.packageName}.photos", File.createTempFile("page", ".jpg", dossier))
}

/** Une recette photographiée sur une à quatre pages : prises, choisies, ordonnées, puis lues ensemble. */
@Composable
fun PagesPhoto(onLire: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    // Gardées en texte : l'appli peut être fermée par Android pendant la prise de vue.
    var pages by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var enCours by rememberSaveable { mutableStateOf<String?>(null) }
    fun ajouter(nouvelles: List<String>) { pages = ArrayList((pages + nouvelles).take(MAX_PHOTOS)) }

    val prendre = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { prise ->
        if (prise) enCours?.let { ajouter(listOf(it)) }
        enCours = null
    }
    val choisir = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
        ajouter(uris.map { it.toString() })
    }
    ListePages(
        pages,
        onPages = { pages = ArrayList(it) },
        onPrendre = {
            val uri = nouvellePhoto(context)
            enCours = uri.toString()
            // Un téléphone sans appli photo : il reste le choix dans la galerie.
            try { prendre.launch(uri) } catch (_: android.content.ActivityNotFoundException) { enCours = null }
        },
        onChoisir = { choisir.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onLire = { onLire(pages.map(Uri::parse)) },
    )
}

@Composable
internal fun ListePages(
    pages: List<String>, onPages: (List<String>) -> Unit,
    onPrendre: () -> Unit, onChoisir: () -> Unit, onLire: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("Depuis des photos"), style = MaterialTheme.typography.titleMedium)
        Text(tr("Livre, magazine, fiche manuscrite : jusqu'à 4 pages pour une même recette."),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        pages.withIndex().chunked(2).forEach { rangee ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rangee.forEach { (i, uri) ->
                    Box(Modifier.weight(1f).aspectRatio(0.75f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        AsyncImage(uri, tr("Page {0}", i + 1), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Surface(Modifier.padding(8.dp).align(Alignment.TopStart), shape = RoundedCornerShape(12.dp)) {
                            Text(tr("Page {0}", i + 1), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalIconButton(onClick = { onPages(pages.filterIndexed { j, _ -> j != i }) }, modifier = Modifier.align(Alignment.TopEnd)) {
                            Icon(Icons.Default.Close, tr("Retirer la page {0}", i + 1))
                        }
                        if (i > 0) FilledTonalIconButton(
                            onClick = { onPages(pages.toMutableList().apply { add(i - 1, removeAt(i)) }) }, modifier = Modifier.align(Alignment.BottomStart),
                        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Mettre la page {0} avant la page {1}", i + 1, i)) }
                    }
                }
                if (rangee.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (pages.size < MAX_PHOTOS) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onPrendre, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(tr("📷 Photographier")) }
                OutlinedButton(onClick = onChoisir, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(tr("🖼️ Galerie")) }
            }
        }
        if (pages.isNotEmpty()) {
            Button(onClick = onLire, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (pages.size > 1) tr("Extraire depuis les {0} photos", pages.size) else tr("Extraire depuis la photo"), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
