package com.popote.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.popote.R
import com.popote.data.tr
import com.popote.ui.screens.REPAS_COURTS

private val PETIT = DpSize(180.dp, 100.dp)
private val LARGE = DpSize(270.dp, 100.dp)
private val HAUT = DpSize(180.dp, 200.dp)

/** « Au menu aujourd'hui » : le prochain repas prévu, et le mode cuisine à un doigt. */
class MenuWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(PETIT, LARGE, HAUT))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        if (Widgets.perime(Widgets.menu.value?.lu)) Widgets.lireMenu(context)
        val couleurs = Widgets.couleurs(context)
        provideContent {
            val etat by Widgets.menu.collectAsState()
            GlanceTheme(couleurs) { MenuContenu(etat ?: EtatMenu()) }
        }
    }
}

class MenuWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MenuWidget()
}

@Composable
internal fun MenuContenu(etat: EtatMenu) {
    val context = LocalContext.current
    val plan = etat.repas?.plan
    val taille = LocalSize.current
    val cadre = GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.surface).cornerRadius(24.dp)
        .clickable(if (plan == null) ouvrirAppli(context, onglet = "planning") else ouvrirAppli(context, recette = plan.recipe_id))
    val photo = etat.photo?.let(::ImageProvider)
    when {
        photo != null && taille.height >= HAUT.height -> Column(cadre) {
            Image(photo, null, GlanceModifier.fillMaxWidth().defaultWeight(), contentScale = ContentScale.Crop)
            Texte(etat, GlanceModifier.fillMaxWidth())
        }
        photo != null && taille.width >= LARGE.width -> Row(cadre) {
            Image(photo, null, GlanceModifier.width(110.dp).fillMaxHeight(), contentScale = ContentScale.Crop)
            Texte(etat, GlanceModifier.defaultWeight().fillMaxHeight())
        }
        else -> Box(cadre) { Texte(etat, GlanceModifier.fillMaxSize()) }
    }
}

@Composable
private fun Texte(etat: EtatMenu, modifier: GlanceModifier) {
    val context = LocalContext.current
    val plan = etat.repas?.plan
    val (petit, titre) = when {
        etat.souci != null -> "Popote" to messageSouci(etat.souci)
        plan != null -> tr(REPAS_COURTS[etat.repas.type] ?: "Soir") to (plan.recipe_title ?: tr("Recette"))
        else -> tr("Ce soir") to tr("Rien de prévu : choisir un repas")
    }
    val haut = LocalSize.current.height >= HAUT.height
    val cuisiner = plan?.let { ouvrirAppli(context, recette = it.recipe_id, cuisiner = true) }
    Row(modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Text(petit, style = TextStyle(GlanceTheme.colors.primary, 12.sp, FontWeight.Medium), maxLines = 1)
            Text(titre, style = TextStyle(GlanceTheme.colors.onSurface, 16.sp, FontWeight.Bold), maxLines = 2)
            if (cuisiner != null && haut) {
                Spacer(GlanceModifier.height(6.dp))
                Button(tr("Cuisiner"), cuisiner, maxLines = 1)
            }
        }
        // Widget bas : le bouton en toutes lettres n'aurait pas la place.
        if (cuisiner != null && !haut) Spacer(GlanceModifier.width(8.dp))
        if (cuisiner != null && !haut) CircleIconButton(ImageProvider(R.drawable.ic_cuisiner), tr("Cuisiner"), cuisiner,
            backgroundColor = GlanceTheme.colors.primary, contentColor = GlanceTheme.colors.onPrimary)
    }
}

internal fun messageSouci(souci: Souci): String = when (souci) {
    Souci.NON_CONNECTE -> tr("Ouvre l'appli pour te connecter")
    Souci.INJOIGNABLE -> tr("Serveur injoignable")
}
