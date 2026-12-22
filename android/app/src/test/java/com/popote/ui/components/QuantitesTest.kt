package com.popote.ui.components

import com.popote.data.Ingredient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuantitesTest {
    private fun ingredient(nom: String) = Ingredient(quantity = null, unit = null, name = nom, notes = null)

    @Test
    fun `fractions et nombres`() {
        assertEquals(0.5, parseFraction("1/2")!!, 0.0)
        assertEquals(1.5, parseFraction("1 1/2")!!, 0.0)
        assertEquals(1.5, parseFraction("1,5")!!, 0.0)
        assertNull(parseFraction("une pincée"))
        assertNull(parseFraction("1/0"))
    }

    @Test
    fun `quantités multipliées`() {
        assertEquals("400", scaleQty("200", 2.0))
        assertEquals("1 1/2", scaleQty("1/2", 3.0))
        assertEquals("une pincée", scaleQty("une pincée", 2.0))
        assertEquals(2.0, scaleFor("120", "240 g")!!, 0.0)
        assertNull(scaleFor("une pincée", "2"))
    }

    @Test
    fun `durées en français et en anglais`() {
        assertEquals(600, parseStepSeconds("Cuire 10 min."))
        assertEquals(5400, parseStepSeconds("Laisser reposer 1 heure 30 minutes"))
        assertEquals(7200, parseStepSeconds("Simmer for 2 hours"))
        assertEquals(30, parseStepSeconds("Mix for 30 seconds"))
        assertNull(parseStepSeconds("Ajouter 3 œufs"))
        assertEquals("1h05:00", formatSeconds(3900))
    }

    @Test
    fun `ingrédients cités par une étape`() {
        val liste = listOf("gros sel", "œufs", "farine de blé").map(::ingredient)
        assertEquals(listOf("œufs", "farine de blé"), ingredientsForStep("Mélanger la farine et 1 œuf", liste).map { it.name })
    }
}
