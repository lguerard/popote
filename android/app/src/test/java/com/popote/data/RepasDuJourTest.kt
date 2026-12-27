package com.popote.data

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class RepasDuJourTest {
    private class Cas(val nom: String, val heure: Int, val prevus: List<String>, val onglets: List<String>, val choisi: Int)

    /** Les mêmes exemples que le site (frontend/tests/logique.test.js). */
    @Test
    fun `repas du jour et choix par défaut`() {
        val cas = Gson().fromJson(javaClass.getResource("/repas-du-jour.json")!!.readText(), Array<Cas>::class.java)
        cas.forEach { c ->
            val (repas, choisi) = repasDuJour(c.prevus.mapIndexed { i, t -> MealPlan("$i", "", t, "r$i", null, null) }, c.heure)
            assertEquals(c.nom, c.onglets, repas.map { if (it.plan == null) "${it.type}:non" else it.type })
            assertEquals(c.nom, c.choisi, choisi)
        }
    }
}
