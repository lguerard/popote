package com.popote.data

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.popote.MainActivity
import com.popote.R

/** Notifications des minuteurs : décompte en cours, puis sonnerie. */
internal object Notifications {
    private const val EN_COURS = "minuteurs"
    private const val SONNERIE = "minuteurs_sonnerie"
    const val DUREE_SONNERIE = 5 * 60_000L

    /**
     * Le mode cuisine est affiché et lit à voix haute : il annonce lui-même la
     * fin du minuteur, que la sonnerie en boucle couvrirait.
     */
    @Volatile var annonceParEcran = false

    private val VIBRATION = longArrayOf(0, 400, 200, 400, 200, 400, 1000)

    /** Ouvre le mode cuisine de la recette du minuteur. */
    fun ouvrir(context: Context, m: Minuteur): PendingIntent = PendingIntent.getActivity(
        context, m.id,
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_CUISINER)
            .putExtra(MainActivity.EXTRA_RECETTE, m.recetteId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun effacer(context: Context, m: Minuteur) = NotificationManagerCompat.from(context).cancel(m.id)

    // Sans l'autorisation de notifier, Android ignore l'appel : pas d'erreur à attraper.
    @SuppressLint("MissingPermission")
    fun montrer(context: Context, m: Minuteur) {
        val gestionnaire = NotificationManagerCompat.from(context)
        creerCanaux(gestionnaire)
        if (m.fini && !gestionnaire.areNotificationsEnabled()) return bip(context)
        gestionnaire.notify(m.id, if (m.fini) terminee(context, m) else enCours(context, m))
    }

    private fun creerCanaux(gestionnaire: NotificationManagerCompat) {
        gestionnaire.createNotificationChannelsCompat(listOf(
            NotificationChannelCompat.Builder(EN_COURS, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(tr("Minuteurs en cours")).build(),
            NotificationChannelCompat.Builder(SONNERIE, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(tr("Fin des minuteurs"))
                // Le son et le volume du réveil : ceux des notifications passent inaperçus en cuisine.
                .setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                .setVibrationEnabled(true).setVibrationPattern(VIBRATION).build(),
        ))
    }

    private fun base(context: Context, canal: String, m: Minuteur) = NotificationCompat.Builder(context, canal)
        .setSmallIcon(R.drawable.ic_minuteur)
        .setContentText(m.recette)
        .setContentIntent(ouvrir(context, m))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    private fun enCours(context: Context, m: Minuteur): Notification {
        val b = base(context, EN_COURS, m).setOngoing(true).setSilent(true).setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (m.fin != null) b.setContentTitle(m.nom).setWhen(m.fin).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        else b.setContentTitle(tr("{0} : en pause", m.nom)).setShowWhen(false)
        return b.addAction(0, if (m.fin != null) tr("Pause") else tr("Reprendre"),
            MinuteurReceiver.intention(context, MinuteurReceiver.BASCULER, m.id))
            .addAction(0, tr("Arrêter"), MinuteurReceiver.intention(context, MinuteurReceiver.RETIRER, m.id))
            .build()
    }

    private fun terminee(context: Context, m: Minuteur): Notification =
        base(context, if (annonceParEcran) EN_COURS else SONNERIE, m).setContentTitle(tr("{0} : prêt !", m.nom))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setTimeoutAfter(DUREE_SONNERIE)
            .addAction(0, tr("Arrêter"), MinuteurReceiver.intention(context, MinuteurReceiver.RETIRER, m.id))
            .addAction(0, tr("+ 1 min"), MinuteurReceiver.intention(context, MinuteurReceiver.PROLONGER, m.id))
            // Sonne en boucle jusqu'à ce qu'on l'arrête, cinq minutes au plus.
            .build().apply { if (!annonceParEcran) flags = flags or Notification.FLAG_INSISTENT }

    /** Un bip et une vibration : notifications refusées, ou avant l'annonce à voix haute. */
    fun bip(context: Context) {
        try {
            ToneGenerator(AudioManager.STREAM_ALARM, 100).startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1500)
        } catch (_: Exception) { }
        try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createWaveform(VIBRATION, -1))
        } catch (_: Exception) { }
    }
}
