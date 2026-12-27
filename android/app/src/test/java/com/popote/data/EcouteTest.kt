package com.popote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EcouteTest {
    @Test
    fun `reconnait les commandes des deux langues`() {
        mapOf(
            "Étape suivante" to Commande.SUIVANT, "next" to Commande.SUIVANT,
            "étape précédente" to Commande.PRECEDENT, "go back" to Commande.PRECEDENT,
            "Répète" to Commande.RELIRE, "lance le minuteur" to Commande.MINUTEUR,
            "les ingrédients" to Commande.INGREDIENTS, "c'est terminé" to Commande.FINI,
        ).forEach { (texte, attendu) -> assertEquals(texte, attendu, commandeDe(texte)) }
    }

    @Test
    fun `une conversation n'est pas une commande`() {
        assertNull(commandeDe("passe-moi le sel"))
        assertNull(commandeDe("après on ira se promener au bord de l'eau"))
    }
}
