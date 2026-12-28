package com.popote.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DessinsTest {
    @Test
    fun `mêmes dessins que le site`() {
        // Les exemples de frontend/tests/logique.test.js.
        val attendus = mapOf(
            "lait de coco" to "conserve", "lait demi-écrémé" to "lait", "pommes de terre" to "patate", "pomme" to "tomate",
            "œufs" to "oeuf", "eggplant" to "bocal", "red onion" to "oignon", "bell pepper" to "poivron",
            "black pepper" to "epice", "huile d’olive" to "huile", "riz" to "sac", "câpres" to "bocal",
        )
        assertEquals(attendus, attendus.mapValues { (nom, _) -> dessin(nom) })
    }
}
