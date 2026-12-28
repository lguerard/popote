package com.popote.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.popote.R
import com.popote.data.ShoppingEntry
import com.popote.data.tr

/** La liste de courses, à cocher sans ouvrir l'appli. */
class CoursesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        if (Widgets.perime(Widgets.courses.value?.lu)) Widgets.lireCourses(context)
        val couleurs = Widgets.couleurs(context)
        provideContent {
            val etat by Widgets.courses.collectAsState()
            GlanceTheme(couleurs) { CoursesContenu(etat ?: EtatCourses()) }
        }
    }
}

class CoursesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = CoursesWidget()
}

@Composable
internal fun CoursesContenu(etat: EtatCourses) {
    val couleurs = GlanceTheme.colors
    val ouvrir = ouvrirAppli(LocalContext.current, onglet = "shopping")
    Column(GlanceModifier.fillMaxSize().appWidgetBackground().background(couleurs.surface).cornerRadius(24.dp)) {
        Row(GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (etat.souci == null) tr("Courses : {0}", etat.restants) else tr("Courses"),
                GlanceModifier.defaultWeight().clickable(ouvrir).padding(vertical = 12.dp),
                TextStyle(couleurs.onSurface, 16.sp, FontWeight.Bold), maxLines = 1,
            )
            CircleIconButton(ImageProvider(R.drawable.ic_rafraichir), tr("Actualiser"), actionRunCallback<RafraichirAction>(),
                backgroundColor = null, contentColor = couleurs.primary)
        }
        if (etat.nonEnregistre) {
            Text(tr("Coche non enregistrée : serveur injoignable."), GlanceModifier.padding(horizontal = 16.dp), TextStyle(couleurs.error, 12.sp))
        }
        if (etat.souci != null || etat.articles.isEmpty()) {
            Box(GlanceModifier.fillMaxSize().padding(16.dp).clickable(ouvrir), contentAlignment = Alignment.Center) {
                Text(etat.souci?.let(::messageSouci) ?: tr("Rien à acheter"), style = TextStyle(couleurs.onSurfaceVariant, 14.sp))
            }
        } else {
            LazyColumn(GlanceModifier.fillMaxSize().padding(horizontal = 8.dp)) {
                items(etat.articles, itemId = { it.id.hashCode().toLong() }) { Article(it) }
            }
        }
    }
}

@Composable
private fun Article(a: ShoppingEntry) {
    val couleurs = GlanceTheme.colors
    val quantite = listOfNotNull(a.quantity, a.unit).joinToString(" ")
    CheckBox(
        checked = a.checked,
        onCheckedChange = actionRunCallback<CocherAction>(actionParametersOf(CocherAction.ARTICLE to a.id, CocherAction.COCHE to !a.checked)),
        modifier = GlanceModifier.fillMaxWidth().height(48.dp),
        text = if (quantite.isEmpty()) a.name else "${a.name} · $quantite",
        style = TextStyle(if (a.checked) couleurs.onSurfaceVariant else couleurs.onSurface, 14.sp,
            textDecoration = if (a.checked) TextDecoration.LineThrough else TextDecoration.None),
        maxLines = 2,
    )
}
