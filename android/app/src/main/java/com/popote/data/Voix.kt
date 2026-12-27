package com.popote.data

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech

/** Lecture à voix haute (synthèse vocale du téléphone), dans la langue du compte. */
class Voix(context: Context) {
    private var prete = false
    // Demandé avant que la synthèse ait fini de démarrer (une à deux secondes).
    private var attente: String? = null
    private val synthese: TextToSpeech = TextToSpeech(context.applicationContext) { etat ->
        prete = etat == TextToSpeech.SUCCESS
        if (prete) attente?.let(::dire)
        attente = null
    }.apply {
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
    }

    val parle: Boolean get() = prete && synthese.isSpeaking

    /** Remplace ce qui est en train d'être lu. */
    fun dire(texte: String) {
        if (!prete) { attente = texte; return }
        synthese.language = Langue.locale
        synthese.speak(texte, TextToSpeech.QUEUE_FLUSH, null, "popote")
    }

    fun taire() { attente = null; if (prete) synthese.stop() }

    fun fermer() { attente = null; prete = false; synthese.shutdown() }
}
