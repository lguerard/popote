package com.popote.ui.components

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.popote.data.Recipe
import org.junit.Assert.assertEquals
import org.junit.Test

/** Les mêmes exemples que le site (frontend/tests/logique.test.js). */
class DecorTest {
    private fun lire(nom: String) = Gson().fromJson(javaClass.getResource("/$nom.json")!!.readText(), JsonObject::class.java)

    @Test
    fun `dessin de chaque ingrédient`() =
        lire("dessins").entrySet().forEach { (nom, attendu) -> assertEquals(nom, attendu.asString, dessin(nom)) }

    @Test
    fun `chaque dessin a son image`() =
        assertEquals(emptyList<String>(), nomsDessins().filter { Dessin.entries.none { d -> d.name.lowercase() == it } })

    @Test
    fun `ambiance d'après les étapes`() = lire("ambiances").getAsJsonArray("ambiances").map { it.asJsonArray }.forEach { c ->
        val recette = Gson().fromJson(JsonObject().apply {
            add("cook_time", c[1])
            add("steps", Gson().toJsonTree(c[2].asJsonArray.map { mapOf("order" to 1, "text" to it.asString) }))
        }, Recipe::class.java)
        assertEquals(c.toString(), c[0].asString, ambiance(recette).name.lowercase())
    }

    @Test
    fun `teinte de la casserole`() = lire("ambiances").getAsJsonArray("teintes").map { it.asJsonArray }.forEach { c ->
        assertEquals(c.toString(), c[0].asString, teinte(c[1].asJsonArray.map { it.asString }))
    }
}
