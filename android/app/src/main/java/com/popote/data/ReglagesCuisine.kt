package com.popote.data

import android.content.Context
import androidx.core.content.edit

/** Choix faits dans le mode cuisine, retrouvés à la recette suivante. */
class ReglagesCuisine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cuisine", Context.MODE_PRIVATE)

    /** Lire chaque étape à voix haute. */
    var lecture: Boolean
        get() = prefs.getBoolean("lecture", false)
        set(v) = prefs.edit { putBoolean("lecture", v) }

    /** Changer d'étape avec les touches de volume (mains sales, écran mouillé). */
    var touches: Boolean
        get() = prefs.getBoolean("touches", false)
        set(v) = prefs.edit { putBoolean("touches", v) }
}

/**
 * Touches de volume confiées à l'écran affiché, quand il en veut :
 * [action] reçoit vrai pour « + ». MainActivity lui passe les appuis.
 */
object TouchesVolume {
    var action: ((plus: Boolean) -> Unit)? = null
}
