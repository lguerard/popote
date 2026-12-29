package com.popote.ui.screens

import com.popote.data.tr
import com.popote.data.pluriel
import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.popote.data.ImageModelOption
import com.popote.data.ImageModelStatus
import com.popote.data.RecipeRepository
import com.popote.data.RestoreReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)

    private val _busy = MutableStateFlow<String?>(null)  // action en cours
    val busy: StateFlow<String?> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private fun launchAction(label: String, block: suspend () -> String) {
        if (_busy.value != null) return
        viewModelScope.launch {
            _busy.value = label
            _message.value = try { block() } catch (e: Exception) { "✗ ${repo.describe(e)}" }
            _busy.value = null
        }
    }

    fun export(uri: Uri) = launchAction(tr("Préparation de la sauvegarde…")) {
        repo.downloadBackup(uri)
        tr("✓ Sauvegarde enregistrée.")
    }

    fun restore(uri: Uri) = launchAction(tr("Restauration…")) { describe(repo.importBackup(uri)) }

    private fun describe(r: RestoreReport): String {
        fun plural(n: Int, word: String) = "$n ${tr(word)}${pluriel(n)}"
        return buildString {
            append(tr("✓ {0} ajoutée{1}", plural(r.recipes_added, "recette"), pluriel(r.recipes_added)))
            if (r.images > 0) append(" (${plural(r.images, "image")})")
            if (r.collections_added > 0) append(", ${plural(r.collections_added, "carnet")}")
            append(".")
            if (r.recipes_skipped > 0) append(tr("\n{0} déjà présente{1}, non dupliquée{2}.", plural(r.recipes_skipped, "recette"), pluriel(r.recipes_skipped), pluriel(r.recipes_skipped)))
            if (r.invalid > 0) append(tr("\n{0} illisible{1} ignoré{2}.", plural(r.invalid, "élément"), pluriel(r.invalid), pluriel(r.invalid)))
        }
    }
}

/** Sauvegarde complète (recettes, images, carnets, historique) et restauration. */
@Composable
fun BackupSection(vm: BackupViewModel = viewModel()) {
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val exportTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.export(uri)
    }
    val restoreFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restore(uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Sauvegarde"), style = MaterialTheme.typography.titleLarge)
        Text(
            tr("Toutes vos recettes dans un fichier .zip : contenu, images, notes, favoris, avis, historique et carnets. ") +
                tr("La restauration ajoute les recettes sans dupliquer celles que vous avez déjà."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { exportTo.launch("popote-sauvegarde-${LocalDate.now()}.zip") },
            enabled = busy == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(tr("Exporter mes recettes")) }
        OutlinedButton(
            onClick = { restoreFrom.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            enabled = busy == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(tr("Restaurer une sauvegarde")) }
        busy?.let { label ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(label, style = MaterialTheme.typography.bodySmall)
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

class ThumbnailBatchViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)

    private val _status = MutableStateFlow<com.popote.data.BulkThumbnailStatus?>(null)
    val status: StateFlow<com.popote.data.BulkThumbnailStatus?> = _status.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _model = MutableStateFlow<ImageModelStatus?>(null)
    val model: StateFlow<ImageModelStatus?> = _model.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            _model.value = runCatching { repo.getImageModel() }.getOrNull()
            followDownload()
        }
    }

    private suspend fun followDownload() {
        while (_model.value?.downloading == true) {
            kotlinx.coroutines.delay(10_000)
            runCatching { repo.getImageModel() }.getOrNull()?.let { _model.value = it }
        }
    }

    fun chooseModel(id: String) {
        if (_busy.value || id == _model.value?.model) return
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _model.value = repo.setImageModel(id)
                refresh()
            } catch (e: Exception) {
                _error.value = repo.describe(e)
            } finally {
                _busy.value = false
            }
            followDownload()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val updated = runCatching { repo.getBulkThumbnailStatus() }.getOrNull() ?: return@launch
            _status.value = updated
            if (updated.generating > 0) poll()
        }
    }

    private fun poll() {
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(4000)
                val updated = runCatching { repo.getBulkThumbnailStatus() }.getOrNull() ?: continue
                _status.value = updated
                if (updated.generating == 0) break
            }
        }
    }

    fun regenerateAll() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val updated = repo.regenerateAllThumbnails()
                _status.value = updated
                if (updated.generating > 0) poll()
            } catch (e: Exception) {
                _error.value = repo.describe(e)
            } finally {
                _busy.value = false
            }
        }
    }
}

/** Réanalyse en lot des vignettes non encore refaites avec la dernière version du style. */
@Composable
fun ThumbnailBatchSection(vm: ThumbnailBatchViewModel = viewModel()) {
    val status by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val model by vm.model.collectAsState()
    val st = status
    val eligible = st?.eligible ?: 0
    val generating = st?.generating ?: 0

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Illustrations des recettes"), style = MaterialTheme.typography.titleLarge)
        Text(
            tr("Repeint chaque photo de plat en illustration fidèle, sans texte ni décor. Sans photo du plat, l’illustration est peinte d’après la recette. Celles déjà refaites avec la dernière version sont ignorées."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (st != null) {
            Text(
                tr("{0} à refaire · {1} à jour · {2} sans photo", st.eligible, st.up_to_date, st.without_photo),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        model?.takeIf { it.can_change }?.let { ImageModelChoice(it, enabled = !busy, onChoose = vm::chooseModel) }
        Button(
            onClick = vm::regenerateAll,
            enabled = st != null && eligible > 0 && generating == 0 && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                when {
                    busy -> tr("Lancement…")
                    generating > 0 -> tr("{0} illustration{1} en cours…", generating, pluriel(generating))
                    eligible > 0 -> tr("Réanalyser les images ({0})", eligible)
                    else -> tr("Toutes les photos sont déjà à jour.")
                },
            )
        }
        if (generating > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(tr("{0} illustration{1} en cours…", generating, pluriel(generating)), style = MaterialTheme.typography.bodySmall)
            }
        }
        error?.let { Text("✗ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}

private fun describe(m: ImageModelOption) = listOfNotNull(
    m.name,
    tr("{0} Go", if (m.size_gb % 1.0 == 0.0) m.size_gb.toInt() else m.size_gb).takeIf { m.size_gb > 0 },
    tr("recommandé").takeIf { m.recommended },
).joinToString(" · ")

/** Choix du modèle qui peint les illustrations, réservé à l'administrateur. */
@Composable
fun ImageModelChoice(status: ImageModelStatus, enabled: Boolean, onChoose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = status.options.firstOrNull { it.id == status.model }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("Modèle d’images"), style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(current?.let(::describe) ?: "—")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                status.options.forEach { m ->
                    DropdownMenuItem(text = { Text(describe(m)) }, onClick = { open = false; onChoose(m.id) })
                }
            }
        }
        Text(
            tr("Pour tous les comptes. Un nouveau modèle se télécharge une seule fois, puis les images peuvent être refaites."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.downloading) Text(tr("Téléchargement du modèle en cours…"), style = MaterialTheme.typography.bodySmall)
        if (!status.available) {
            Text(tr("Le service d’images ne répond pas."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
