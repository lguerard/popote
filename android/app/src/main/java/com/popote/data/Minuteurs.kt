package com.popote.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.edit
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Minuteur calculé depuis son heure de fin, jamais décompté seconde par seconde. */
data class Minuteur(
    val id: Int,
    val recetteId: String,
    val recette: String,
    val nom: String,
    /** Heure de fin (ms) ; null : en pause ou terminé. */
    val fin: Long?,
    /** Secondes restantes quand il est en pause. */
    val reste: Int,
    val fini: Boolean = false,
    /** Repas complet : annonce qu'il est temps de commencer la recette. */
    val depart: Boolean = false,
) {
    /** Ce qui s'affiche et se dit à la fin. */
    fun annonce(titre: String = nom): String =
        if (depart) tr("C'est l'heure de commencer : {0}", recette) else tr("{0} : prêt !", titre)

    fun resteA(maintenant: Long): Int =
        if (fin != null) ((fin - maintenant + 999) / 1000).toInt().coerceAtLeast(0) else reste
}

/**
 * Minuteurs du mode cuisine, pour toute l'appli : enregistrés sur le
 * téléphone et confiés au réveil d'Android, qui les fait sonner même écran
 * éteint ou appli fermée. Une notification montre le décompte de chacun.
 */
object Minuteurs {
    private val _liste = MutableStateFlow<List<Minuteur>>(emptyList())
    val liste: StateFlow<List<Minuteur>> = _liste.asStateFlow()
    private var lus = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("minuteurs", Context.MODE_PRIVATE)

    /** À appeler avant d'afficher ou de changer la liste ; sans effet ensuite. */
    @Synchronized
    fun charger(context: Context) {
        if (lus) return
        lus = true
        _liste.value = runCatching {
            Gson().fromJson(prefs(context).getString("liste", "[]"), Array<Minuteur>::class.java).toList()
        }.getOrDefault(emptyList())
        // Après un redémarrage du téléphone ou un arrêt forcé, Android a oublié les réveils.
        _liste.value.forEach { programmer(context, it) }
        verifier(context)
    }

    @Synchronized
    fun lancer(context: Context, recetteId: String, recette: String, nom: String, secondes: Int, depart: Boolean = false) {
        charger(context)
        val id = prefs(context).getInt("suivant", 1)
        prefs(context).edit { putInt("suivant", id + 1) }
        appliquer(context, Minuteur(id, recetteId, recette, nom, System.currentTimeMillis() + secondes * 1000L, secondes, depart = depart))
    }

    /** Pause, ou reprise là où il en était. */
    fun basculer(context: Context, id: Int) = changer(context, id) {
        val maintenant = System.currentTimeMillis()
        when {
            it.fini -> it
            it.fin != null -> it.copy(fin = null, reste = it.resteA(maintenant))
            else -> it.copy(fin = maintenant + it.reste * 1000L)
        }
    }

    /** Relance un minuteur terminé (« encore une minute »). */
    fun prolonger(context: Context, id: Int, secondes: Int = 60) = changer(context, id) {
        it.copy(fin = System.currentTimeMillis() + secondes * 1000L, reste = secondes, fini = false)
    }

    @Synchronized
    fun retirer(context: Context, id: Int) {
        charger(context)
        val m = _liste.value.firstOrNull { it.id == id } ?: return
        alarmes(context).cancel(reveil(context, id))
        Notifications.effacer(context, m)
        garder(context, _liste.value - m)
    }

    /** Recette terminée : ses minuteurs n'ont plus de raison de sonner. */
    fun retirerDe(context: Context, recetteId: String) =
        _liste.value.filter { it.recetteId == recetteId }.forEach { retirer(context, it.id) }

    /** Repas réorganisé : les départs annoncés avant ne valent plus. */
    fun retirerDeparts(context: Context) = _liste.value.filter { it.depart }.forEach { retirer(context, it.id) }

    /**
     * Fait sonner ceux dont l'heure est passée. Appelé par le réveil d'Android
     * et par l'écran : le premier des deux gagne, l'autre ne trouve plus rien.
     */
    @Synchronized
    fun verifier(context: Context) {
        charger(context)
        val maintenant = System.currentTimeMillis()
        _liste.value.filter { it.fin != null && it.fin <= maintenant }
            .forEach { appliquer(context, it.copy(fin = null, reste = 0, fini = true)) }
    }

    @Synchronized
    private fun changer(context: Context, id: Int, modifier: (Minuteur) -> Minuteur) {
        charger(context)
        val m = _liste.value.firstOrNull { it.id == id } ?: return
        val nouveau = modifier(m)
        if (nouveau != m) appliquer(context, nouveau)
    }

    private fun appliquer(context: Context, m: Minuteur) {
        val connu = _liste.value.any { it.id == m.id }
        garder(context, if (connu) _liste.value.map { if (it.id == m.id) m else it } else _liste.value + m)
        programmer(context, m)
        Notifications.montrer(context, m)
    }

    private fun garder(context: Context, liste: List<Minuteur>) {
        _liste.value = liste
        // La langue du compte : le réveil peut sonner dans une appli relancée pour lui seul.
        prefs(context).edit { putString("liste", Gson().toJson(liste)); putString("langue", Langue.code) }
    }

    private fun alarmes(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun reveil(context: Context, id: Int) = MinuteurReceiver.intention(context, MinuteurReceiver.FIN, id)

    private fun programmer(context: Context, m: Minuteur) {
        val alarmes = alarmes(context)
        if (m.fin == null) return alarmes.cancel(reveil(context, m.id))
        // setAlarmClock : à l'heure même quand le téléphone dort. Sans
        // l'autorisation (retirée dans les réglages), au mieux.
        if (Build.VERSION.SDK_INT < 31 || alarmes.canScheduleExactAlarms()) {
            alarmes.setAlarmClock(AlarmManager.AlarmClockInfo(m.fin, Notifications.ouvrir(context, m)), reveil(context, m.id))
        } else {
            alarmes.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, m.fin, reveil(context, m.id))
        }
    }

    /** Notifications tout juste autorisées : le décompte lancé entre-temps apparaît. */
    fun montrerEnCours(context: Context) =
        _liste.value.filter { it.fin != null }.forEach { Notifications.montrer(context, it) }

    /** Langue des textes quand Android relance l'appli juste pour un minuteur. */
    @Synchronized
    internal fun relireLangue(context: Context) {
        if (!lus) prefs(context).getString("langue", null)?.let { Langue.code = it }
    }

    /** Pour les tests : comme si l'appli venait d'être relancée. */
    @Synchronized
    internal fun oublier() { lus = false; _liste.value = emptyList() }
}

/** Réveil d'Android et boutons des notifications. */
class MinuteurReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(ID, -1)
        Minuteurs.relireLangue(context)
        when (intent.action) {
            FIN -> Minuteurs.verifier(context)
            BASCULER -> Minuteurs.basculer(context, id)
            PROLONGER -> Minuteurs.prolonger(context, id)
            RETIRER -> Minuteurs.retirer(context, id)
        }
    }

    companion object {
        const val FIN = "com.popote.minuteur.FIN"
        const val BASCULER = "com.popote.minuteur.BASCULER"
        const val PROLONGER = "com.popote.minuteur.PROLONGER"
        const val RETIRER = "com.popote.minuteur.RETIRER"
        private const val ID = "id"

        fun intention(context: Context, action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
            context, id, Intent(context, MinuteurReceiver::class.java).setAction(action).putExtra(ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
