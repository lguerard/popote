package com.popote.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Les blocs au-dessus des recettes sur l'accueil, dans leur ordre d'affichage. */
enum class HomeBlock(prefName: String) {
    TONIGHT("home_tonight"),
    SHOPPING("home_shopping"),
    WEEK("home_week"),
    FRIDGE("home_fridge"),
    ASSISTANT("home_assistant");

    internal val key = booleanPreferencesKey(prefName)
}

/** Blocs affichés. Tous par défaut : l'accueil ne change pas tant qu'on n'y touche pas. */
fun Context.homeBlocks(): Flow<Set<HomeBlock>> = dataStore.data
    .map { prefs -> HomeBlock.entries.filterTo(linkedSetOf()) { prefs[it.key] ?: true } }
    .distinctUntilChanged()

/**
 * Un bloc à la fois, plutôt que tout l'ensemble comme le thème : deux
 * interrupteurs touchés d'affilée ne s'écrasent pas l'un l'autre.
 */
suspend fun Context.setHomeBlockShown(block: HomeBlock, shown: Boolean) {
    dataStore.edit { it[block.key] = shown }
}
