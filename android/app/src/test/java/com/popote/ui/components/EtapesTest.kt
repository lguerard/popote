package com.popote.ui.components

import com.google.gson.Gson
import com.popote.data.Ingredient
import com.popote.data.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EtapesTest {
    private class Element(val name: String?, val text: String?, val section: String?)
    private class Cas(val nom: String, val ingredients: List<Element>, val etapes: List<Element>, val attendu: List<List<Int>>)

    /** Les mêmes exemples que le site (frontend/tests/logique.test.js). */
    @Test
    fun `ingrédients de chaque étape`() {
        val cas = Gson().fromJson(javaClass.getResource("/ingredients-etapes.json")!!.readText(), Array<Cas>::class.java)
        assertTrue(cas.isNotEmpty())
        cas.forEach { c ->
            val trouve = ingredientsParEtape(
                c.ingredients.map { Ingredient(null, null, it.name!!, null, it.section) },
                c.etapes.mapIndexed { i, e -> Step(i + 1, e.text!!, e.section) },
            )
            assertEquals(c.nom, c.attendu, trouve)
        }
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
