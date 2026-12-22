package com.popote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.popote.data.Langue
import com.popote.data.tr

/** Langue du compte, la même que sur le site : textes de l'appli et rédaction des nouvelles recettes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSection(error: String?, saving: Boolean, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Langue"), style = MaterialTheme.typography.titleLarge)
        Text(
            tr("Celle de l'appli, du site et des nouvelles recettes que Popote rédige pour ce compte."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Chaque langue dans son propre nom : on la retrouve même perdu dans l'autre.
        val langues = listOf("fr" to "Français", "en" to "English")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            langues.forEachIndexed { index, (code, nom) ->
                SegmentedButton(
                    selected = Langue.code == code,
                    onClick = { if (Langue.code != code) onChange(code) },
                    enabled = !saving,
                    shape = SegmentedButtonDefaults.itemShape(index, langues.size),
                ) { Text(nom) }
            }
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
