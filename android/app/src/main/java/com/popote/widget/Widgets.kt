package com.popote.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders
import coil.imageLoader
import coil.request.ImageRequest
import com.popote.MainActivity
import com.popote.data.*
import com.popote.ui.components.imageUrl
import com.popote.ui.theme.couleurs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** Pourquoi un widget n'a rien à montrer. */
enum class Souci { NON_CONNECTE, INJOIGNABLE }

data class EtatMenu(val repas: Repas? = null, val photo: Bitmap? = null, val souci: Souci? = null, val lu: Long = 0)

data class EtatCourses(
    val articles: List<ShoppingEntry> = emptyList(),
    /** Une coche n'a pas pu être enregistrée : elle a été défaite. */
    val nonEnregistre: Boolean = false,
    val souci: Souci? = null,
    val lu: Long = 0,
) {
    val restants get() = articles.count { !it.checked }
}

/** Données des widgets : relues au serveur, gardées le temps que l'appli est en mémoire. */
object Widgets {
    internal val menu = MutableStateFlow<EtatMenu?>(null)
    internal val courses = MutableStateFlow<EtatCourses?>(null)
    private val travaux = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Au-delà d'une minute, un widget qui se redessine relit le serveur. */
    internal fun perime(lu: Long?): Boolean = lu == null || SystemClock.elapsedRealtime() - lu > 60_000

    private suspend fun depot(context: Context): RecipeRepository {
        val repo = RecipeRepository(context.applicationContext)
        // Android peut dessiner un widget sans que l'appli ait été ouverte.
        repo.langue.first()?.let { Langue.code = it }
        return repo
    }

    private inline fun <T> ouSouci(rien: (Souci) -> T, lire: () -> T): T = try {
        lire()
    } catch (e: CancellationException) {
        throw e
    } catch (_: NonConnecteException) {
        rien(Souci.NON_CONNECTE)
    } catch (_: Exception) {
        rien(Souci.INJOIGNABLE)
    }

    internal suspend fun lireMenu(context: Context) {
        val lu = SystemClock.elapsedRealtime()
        menu.value = ouSouci({ EtatMenu(souci = it, lu = lu) }) {
            val repo = depot(context)
            val (repas, prochain) = repasDuJour(repo.repasPourWidget(LocalDate.now().toString()), LocalTime.now().hour)
            val choisi = repas[prochain]
            val adresse = imageUrl(choisi.plan?.recipe_thumbnail, repo.serverUrl.first())
            // Bitmap « logiciel » et réduit : il voyage jusqu'à l'écran d'accueil.
            val photo = adresse?.let {
                context.imageLoader.execute(ImageRequest.Builder(context).data(it).size(400).allowHardware(false).build()).drawable?.toBitmap()
            }
            EtatMenu(choisi, photo, lu = lu)
        }
    }

    internal suspend fun lireCourses(context: Context) {
        val lu = SystemClock.elapsedRealtime()
        courses.value = ouSouci({ EtatCourses(souci = it, lu = lu) }) {
            val liste = depot(context).coursesPourWidget()
            // Déjà cochés : ils n'encombrent pas l'écran d'accueil.
            EtatCourses(dansLOrdre(liste).filter { !it.checked }, lu = lu)
        }
    }

    /** Coche tout de suite à l'écran, puis au serveur ; défait si ça échoue. */
    internal suspend fun cocher(context: Context, id: String, coche: Boolean) {
        if (courses.value == null) lireCourses(context)
        fun poser(valeur: Boolean, echec: Boolean) = courses.update { etat ->
            etat?.copy(nonEnregistre = echec, articles = etat.articles.map { if (it.id == id) it.copy(checked = valeur) else it })
        }
        poser(coche, echec = false)
        CoursesWidget().updateAll(context)
        try {
            depot(context).setShoppingChecked(id, coche)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            poser(!coche, echec = true)
            CoursesWidget().updateAll(context)
        }
    }

    /** Relit et redessine les widgets posés sur l'écran d'accueil ; rien à faire s'il n'y en a pas. */
    suspend fun rafraichir(context: Context) {
        val gestionnaire = GlanceAppWidgetManager(context)
        if (gestionnaire.getGlanceIds(MenuWidget::class.java).isNotEmpty()) {
            lireMenu(context)
            MenuWidget().updateAll(context)
        }
        if (gestionnaire.getGlanceIds(CoursesWidget::class.java).isNotEmpty()) {
            lireCourses(context)
            CoursesWidget().updateAll(context)
        }
    }

    /** En quittant l'appli : ce qui vient d'y changer se voit sur l'écran d'accueil. */
    fun rafraichirEnFond(context: Context) {
        val app = context.applicationContext
        travaux.launch {
            try { rafraichir(app) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* au prochain passage */ }
        }
    }

    /** Couleurs choisies dans l'appli ; le mode clair ou sombre aussi, s'il est imposé. */
    internal suspend fun couleurs(context: Context): ColorProviders {
        val reglages = context.themeSettings().first()
        return ColorProviders(
            light = reglages.couleurs(context, dark = reglages.mode == ThemeMode.DARK),
            dark = reglages.couleurs(context, dark = reglages.mode != ThemeMode.LIGHT),
        )
    }
}

/** Articles rangés par rayon, dans l'ordre du magasin. */
internal fun dansLOrdre(liste: ShoppingListResponse): List<ShoppingEntry> {
    val rang = liste.aisles.orEmpty().withIndex().associate { it.value to it.index }
    return liste.items.orEmpty().sortedBy { rang[it.aisle] ?: Int.MAX_VALUE }
}

internal fun ouvrirAppli(context: Context, onglet: String? = null, recette: String? = null, cuisiner: Boolean = false): Action =
    actionStartActivity(Intent(context, MainActivity::class.java)
        .setAction(if (cuisiner) MainActivity.ACTION_CUISINER else MainActivity.ACTION_OUVRIR)
        .apply {
            onglet?.let { putExtra(MainActivity.EXTRA_ONGLET, it) }
            recette?.let { putExtra(MainActivity.EXTRA_RECETTE, it) }
        }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))

class RafraichirAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = Widgets.rafraichir(context)
}

class CocherAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Widgets.cocher(context, parameters[ARTICLE] ?: return, parameters[COCHE] ?: return)
    }

    companion object {
        val ARTICLE = ActionParameters.Key<String>("article")
        val COCHE = ActionParameters.Key<Boolean>("coche")
    }
}
