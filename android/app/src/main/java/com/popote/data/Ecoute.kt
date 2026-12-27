package com.popote.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer

enum class Commande { PRECEDENT, SUIVANT, RELIRE, MINUTEUR, INGREDIENTS, FINI }

// Mots reconnus → action, comme sur le site (ModeCuisine.jsx). Dans l'ordre :
// « étape précédente » ne doit pas déclencher « étape ».
private val COMMANDES = listOf(
    Regex("\\b(precedent|precedente|retour|reviens|avant|previous|back)\\b") to Commande.PRECEDENT,
    Regex("\\b(suivant|suivante|apres|next|ensuite|continue)\\b") to Commande.SUIVANT,
    Regex("\\b(repete|relis|relire|lis|redis|quoi|repeat|again)\\b") to Commande.RELIRE,
    Regex("\\b(minuteur|chrono|timer|minute)\\b") to Commande.MINUTEUR,
    Regex("\\b(ingredient|ingredients)\\b") to Commande.INGREDIENTS,
    Regex("\\b(termine|fini|finis|done|finished)\\b") to Commande.FINI,
)

/** La commande dite, ou null. Une longue phrase est une conversation, pas une commande. */
fun commandeDe(texte: String): Commande? {
    val simple = Normalizer.normalize(texte.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    if (simple.trim().split(Regex("\\s+")).size > 5) return null
    return COMMANDES.firstOrNull { (mots, _) -> mots.containsMatchIn(simple) }?.second
}

/**
 * Écoute en continu avec la reconnaissance vocale du téléphone, qui s'arrête
 * d'elle-même après chaque phrase ou silence : on la relance. À utiliser depuis
 * le fil principal.
 */
class Ecoute(
    private val context: Context,
    /** L'appli est en train de lire : ce que le micro entend alors vient d'elle. */
    private val parle: () -> Boolean,
    private val onEntendu: (String) -> Unit,
    private val onPanne: () -> Unit,
) {
    private val fil = Handler(Looper.getMainLooper())
    private var micro: SpeechRecognizer? = null
    private var arretee = false
    private var pannes = 0
    // Sur le téléphone même quand c'est possible : rien ne part sur internet.
    private var surPlace = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun demarrer() = relancer(0)

    fun fermer() {
        arretee = true
        fil.removeCallbacksAndMessages(null)
        micro?.destroy()
        micro = null
    }

    private fun relancer(delai: Long) {
        if (arretee) return
        fil.removeCallbacksAndMessages(null)
        fil.postDelayed({ if (parle()) relancer(300) else ecouter() }, delai)
    }

    private fun ecouter() {
        val m = micro ?: creer().also { micro = it }
        m.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Langue.locale.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
    }

    private fun creer(): SpeechRecognizer {
        val m = if (Build.VERSION.SDK_INT >= 31 && surPlace) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        m.setRecognitionListener(object : RecognitionListener {
            private var voixDeLAppli = false
            override fun onReadyForSpeech(params: Bundle?) { voixDeLAppli = false }
            override fun onBeginningOfSpeech() { if (parle()) voixDeLAppli = true }
            override fun onResults(results: Bundle?) {
                pannes = 0
                val texte = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!texte.isNullOrBlank() && !voixDeLAppli && !parle()) onEntendu(texte)
                // Le temps que la lecture demandée commence : on attend alors sa fin.
                relancer(500)
            }
            override fun onError(error: Int) = panne(error)
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        return m
    }

    private fun panne(erreur: Int) {
        if (arretee) return
        when (erreur) {
            // Personne n'a parlé, ou rien de compréhensible : on continue.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { pannes = 0; relancer(300) }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onPanne()
            else -> {
                // Langue pas installée sur le téléphone, le plus souvent : le service habituel prend le relais.
                if (surPlace) { surPlace = false; pannes = 0 }
                else if (++pannes >= 5) return onPanne()
                micro?.destroy()
                micro = null
                relancer(1000)
            }
        }
    }

    companion object {
        fun disponible(context: Context): Boolean = SpeechRecognizer.isRecognitionAvailable(context) ||
            (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
    }
}
