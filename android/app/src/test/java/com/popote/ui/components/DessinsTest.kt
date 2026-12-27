package com.popote.ui.components

import com.popote.data.Ingredient
import com.popote.data.Step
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

    @Test
    fun `l'étagère suit l'ordre des étapes`() {
        fun ing(nom: String) = Ingredient(null, null, nom, null)
        val ordre = ordreEtagere(
            listOf(ing("lait de coco"), ing("sel"), ing("oignon")),
            listOf(Step(1, "Émincer l'oignon."), Step(2, "Verser le lait de coco.")),
        )
        assertEquals(listOf("oignon" to 0, "lait de coco" to 1, "sel" to null), ordre.map { (i, e) -> i.name to e })
    }
}
