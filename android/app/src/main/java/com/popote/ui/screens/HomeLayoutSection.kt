package com.popote.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.popote.data.HomeBlock
import com.popote.data.homeBlocks
import com.popote.data.setHomeBlockShown
import kotlinx.coroutines.launch

/** Paramètres de l'accueil : quels blocs afficher au-dessus des recettes. */
@Composable
fun HomeLayoutSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shownFlow = remember(context) { context.homeBlocks() }
    val shown by shownFlow.collectAsState(initial = HomeBlock.entries.toSet())

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Accueil", style = MaterialTheme.typography.titleLarge)
        Text(
            "Ce qui s'affiche au-dessus de tes recettes. Un bloc masqué reste accessible " +
                "par la barre du bas, ou par ✨ pour l'assistant.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HomeBlock.entries.forEach { block ->
            val (title, subtitle) = block.label()
            val checked = block in shown
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = checked,
                        role = Role.Switch,
                        onValueChange = { on -> scope.launch { context.setHomeBlockShown(block, on) } },
                    )
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = checked, onCheckedChange = null)
            }
        }
    }
}

private fun HomeBlock.label(): Pair<String, String> = when (this) {
    HomeBlock.TONIGHT -> "Ce soir" to "Le repas prévu au planning, prêt à cuisiner"
    HomeBlock.SHOPPING -> "Courses" to "Ce qu'il reste à acheter"
    HomeBlock.WEEK -> "Dîners de la semaine" to "Les soirs déjà prévus"
    HomeBlock.FRIDGE -> "Frigo" to "Que faire avec ce qu'il me reste ?"
    HomeBlock.ASSISTANT -> "Assistant" to "Une idée pour ce soir"
}
