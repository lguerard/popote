package com.popote.data

import com.popote.ui.screens.CATEGORIES
import com.popote.ui.screens.HISTORY_FILTERS
import com.popote.ui.screens.REPAS_COURTS
import com.popote.ui.screens.SORTS
import com.popote.ui.screens.TIME_FILTERS
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TraductionTest {
    /** Textes écrits dans les appels tr("…") de l'appli. */
    private fun textesDuCode(): Set<String> {
        val appel = Regex("""\btr\("((?:[^"\\]|\\.)*)"""")
        return File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { f -> appel.findAll(f.readText()).map { it.groupValues[1] } }
            .map { it.replace("\\n", "\n").replace("\\\"", "\"") }
            .toSet()
    }

    @Test
    fun `chaque texte de l'appli a sa version anglaise`() {
        val textes = textesDuCode()
        assertTrue("sources non trouvées", textes.size > 300)
        assertEquals(emptyList<String>(), textes.filter { it !in ANGLAIS }.sorted())
    }

    @Test
    fun `les listes traduites à l'affichage sont dans le dictionnaire`() {
        val libelles = CATEGORIES.map { it.label } + CATEGORIES.mapNotNull { it.value } +
            HISTORY_FILTERS.map { it.second } + SORTS.map { it.second } + TIME_FILTERS.map { it.label } + REPAS_COURTS.values
        assertEquals(emptyList<String>(), libelles.filter { it !in ANGLAIS })
    }

    @Test
    fun `une traduction n'invente pas de valeur à insérer`() {
        val valeur = Regex("""\{\d\}""")
        fun valeurs(s: String) = valeur.findAll(s).map { it.value }.toSet()
        assertEquals(emptyList<String>(), ANGLAIS.filter { (fr, en) -> !valeurs(fr).containsAll(valeurs(en)) }.keys.toList())
    }

    @Test
    fun `valeurs insérées dans les deux langues`() {
        assertEquals("Étape 2 sur 5", traduire("fr", "Étape {0} sur {1}", 2, 5))
        assertEquals("Step 2 of 5", traduire("en", "Étape {0} sur {1}", 2, 5))
        // Une valeur qui ressemble à un repère reste telle quelle.
        assertEquals("From {0} & co", traduire("en", "De {0}", "{0} & co"))
        assertEquals("texte inconnu", traduire("en", "texte inconnu"))
    }

    @Test
    fun `pluriel et dates`() {
        assertEquals(listOf("", "", "s"), listOf(0, 1, 2).map { pluriel("fr", it) })
        assertEquals(listOf("s", "", "s"), listOf(0, 1, 2).map { pluriel("en", it) })
        assertEquals("05/09/2026", formatIsoDate("fr", "2026-09-05"))
        assertEquals("5 Sep 2026", formatIsoDate("en", "2026-09-05T10:00:00Z"))
        assertEquals("", formatIsoDate("fr", null))
    }
}
