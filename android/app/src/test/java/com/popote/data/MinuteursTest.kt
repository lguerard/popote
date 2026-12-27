package com.popote.data

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MinuteursTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmes = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val notifications = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)

    private fun un() = Minuteurs.liste.value.single()
    private fun titre() = notifications.allNotifications.single().extras.getString(Notification.EXTRA_TITLE)
    private fun bouton(nom: String) {
        notifications.allNotifications.single().actions.single { it.title == nom }.actionIntent.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Before
    fun vide() {
        Minuteurs.oublier()
        ShadowAlarm.autoriser()
    }

    private object ShadowAlarm {
        fun autoriser() = org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test
    fun `sonne même si l'appli a été fermée entre-temps`() {
        Minuteurs.lancer(context, "r1", "Riz au lait", "Étape 2", 1)
        val alarme = alarmes.scheduledAlarms.single()
        assertEquals(un().fin, alarme.triggerAtTime)
        assertEquals("Étape 2", titre())

        Minuteurs.oublier() // processus tué : il ne reste que le réveil et le fichier
        Thread.sleep(1100)
        alarme.operation!!.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue(un().fini)
        assertEquals("Étape 2 : prêt !", titre())
        assertTrue(notifications.allNotifications.single().flags and Notification.FLAG_INSISTENT != 0)
    }

    @Test
    fun `un depart annonce la recette a commencer`() {
        Minuteurs.lancer(context, "r1", "Riz au lait", "Commencer", 1, depart = true)
        Minuteurs.lancer(context, "r1", "Riz au lait", "Étape 2", 600)
        Thread.sleep(1100)
        Minuteurs.verifier(context)
        assertTrue(notifications.allNotifications.any { it.extras.getString(Notification.EXTRA_TITLE) == "C'est l'heure de commencer : Riz au lait" })
        Minuteurs.retirerDeparts(context)
        assertEquals("Étape 2", un().nom)
    }

    @Test
    fun `boutons des notifications`() {
        Minuteurs.lancer(context, "r1", "Riz au lait", "Étape 2", 600)
        bouton("Pause")
        assertNull(un().fin)
        assertEquals(600, un().reste)
        assertEquals("Étape 2 : en pause", titre())
        assertTrue("un minuteur en pause ne sonne pas", alarmes.scheduledAlarms.isEmpty())

        bouton("Reprendre")
        assertEquals(1, alarmes.scheduledAlarms.size)

        bouton("Arrêter")
        assertTrue(Minuteurs.liste.value.isEmpty())
        assertTrue(alarmes.scheduledAlarms.isEmpty() && notifications.allNotifications.isEmpty())
    }

    @Test
    fun `encore une minute, puis recette terminée`() {
        Minuteurs.lancer(context, "r1", "Riz au lait", "Étape 2", 0)
        Minuteurs.verifier(context)
        bouton("+ 1 min")
        assertTrue(!un().fini && un().resteA(System.currentTimeMillis()) in 59..60)
        Minuteurs.lancer(context, "r2", "Compote", "Étape 1", 600)
        Minuteurs.retirerDe(context, "r1")
        assertEquals("r2", un().recetteId)
    }

    @Test
    fun `les réveils sont repris après un redémarrage`() {
        Minuteurs.lancer(context, "r1", "Riz au lait", "Étape 2", 600)
        alarmes.scheduledAlarms.toList().forEach { (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it.operation!!) }
        Minuteurs.oublier()
        Minuteurs.charger(context)
        assertEquals(1, alarmes.scheduledAlarms.size)
    }
}
