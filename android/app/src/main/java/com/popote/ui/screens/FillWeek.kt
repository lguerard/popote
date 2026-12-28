package com.popote.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.popote.data.Langue
import com.popote.data.MealSuggestion
import com.popote.data.tr
import java.time.LocalDate
import java.time.format.TextStyle

/** Critères de « Remplir les jours libres ». `minutes` = null : peu importe. */
data class CriteresSemaine(
    val repas: Set<String> = setOf("dîner"),
    val minutes: Int? = 45,
    val jamais: Boolean = false,
)

/** Où en est la proposition ; `idees` = null tant qu'on choisit les critères. */
data class Remplissage(
    val criteres: CriteresSemaine = CriteresSemaine(),
    val idees: List<MealSuggestion>? = null,
    /** Recettes déjà proposées : « une autre idée » n'y revient pas. */
    val vues: Set<String> = emptySet(),
    /** Repas pour lequel il n'y a pas d'autre idée. */
    val sansAutre: MealSuggestion? = null,
    val complet: Boolean = false,
    val occupe: Boolean = false,
    val erreur: String? = null,
)

/**
 * Des critères, des propositions qu'on peut changer ou retirer, puis l'ajout
 * au planning. Rien n'est enregistré avant.
 */
@Composable
internal fun FillWeekDialog(
    etat: Remplissage,
    onCriteres: (CriteresSemaine) -> Unit,
    onProposer: () -> Unit,
    onAutre: (MealSuggestion) -> Unit,
    onRetirer: (MealSuggestion) -> Unit,
    onRetour: () -> Unit,
    onAjouter: () -> Unit,
    onFermer: () -> Unit,
) {
    val idees = etat.idees
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(tr("Remplir les jours libres")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    idees == null -> Criteres(etat.criteres, onCriteres)
                    idees.isEmpty() -> Text(
                        if (etat.complet) tr("Tous ces repas sont déjà prévus.")
                        else tr("Aucune recette ne convient : essaie un temps plus long, ou ajoute des recettes.")
                    )
                    else -> idees.forEachIndexed { i, idee ->
                        if (i > 0) HorizontalDivider()
                        Idee(idee, sansAutre = idee == etat.sansAutre, actif = !etat.occupe, { onAutre(idee) }, { onRetirer(idee) })
                    }
                }
                etat.erreur?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (idees == null) {
                Button(onClick = onProposer, enabled = !etat.occupe && etat.criteres.repas.isNotEmpty()) { Text(tr("Proposer des recettes")) }
            } else if (idees.isNotEmpty()) {
                Button(onClick = onAjouter, enabled = !etat.occupe) { Text(tr("Ajouter au planning ({0})", idees.size)) }
            }
        },
        dismissButton = {
            if (idees == null) TextButton(onClick = onFermer) { Text(tr("Fermer")) }
            else TextButton(onClick = onRetour, enabled = !etat.occupe) { Text(tr("Retour")) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Criteres(criteres: CriteresSemaine, onChange: (CriteresSemaine) -> Unit) {
    Text(tr("Quels repas ?"), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("déjeuner" to tr("Midi"), "dîner" to tr("Soir")).forEach { (type, nom) ->
            val choisi = type in criteres.repas
            FilterChip(choisi, { onChange(criteres.copy(repas = if (choisi) criteres.repas - type else criteres.repas + type)) }, { Text(nom) })
        }
    }
    Text(tr("Temps maximum en semaine"), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(30, 45, 60, null).forEach { minutes ->
            FilterChip(criteres.minutes == minutes, { onChange(criteres.copy(minutes = minutes)) },
                { Text(if (minutes == null) tr("Peu importe") else "$minutes min") })
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(criteres.jamais, role = Role.Checkbox) { onChange(criteres.copy(jamais = it)) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(criteres.jamais, null)
        Text(tr("Seulement des recettes jamais cuisinées"))
    }
    Text(
        tr("Popote préfère les recettes qui partagent des ingrédients avec le reste de la semaine, ou qui utilisent ton frigo. Rien n'est ajouté avant ton accord."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Idee(idee: MealSuggestion, sansAutre: Boolean, actif: Boolean, onAutre: () -> Unit, onRetirer: () -> Unit) {
    val jour = LocalDate.parse(idee.date)
    Column {
        Text(
            jour.dayOfWeek.getDisplayName(TextStyle.FULL, Langue.locale).replaceFirstChar { it.uppercase() } +
                " ${jour.dayOfMonth}/${jour.monthValue} · " + if (idee.meal_type == "dîner") tr("Soir") else tr("Midi"),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        )
        Text(idee.display_title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
        val details = listOfNotNull(
            idee.total_time?.let { "$it min" },
            idee.uses_soon.takeIf { it.isNotEmpty() }?.let { "⏳ " + tr("Utilise : {0}", it.joinToString(", ")) },
            idee.shares.takeIf { it.isNotEmpty() }?.let { tr("en commun : {0}", it.joinToString(", ")) },
            tr("jamais cuisinée").takeIf { idee.never_cooked },
        )
        if (details.isNotEmpty()) {
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row {
            TextButton(onClick = onAutre, enabled = actif && !sansAutre) { Text(if (sansAutre) tr("Pas d'autre idée") else tr("Une autre idée")) }
            TextButton(onClick = onRetirer, enabled = actif) { Text(tr("Laisser libre")) }
        }
    }
}
