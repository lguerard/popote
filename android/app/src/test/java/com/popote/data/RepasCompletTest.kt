package com.popote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class RepasCompletTest {
    private fun le(heure: String, jour: Int = 2) = LocalDateTime.parse("2026-03-0${jour}T$heure")
    private fun h(heure: String) = LocalTime.parse(heure)

    @Test
    fun `propose midi, vingt heures, ou au plus tot`() {
        assertEquals(h("12:30"), heureProposee(55, le("10:00")))
        assertEquals(h("20:00"), heureProposee(55, le("18:00")))
        assertEquals(h("20:30"), heureProposee(55, le("19:32")))
        assertEquals(le("19:00", 3), prochaineFois(h("19:00"), le("20:00")))
    }

    @Test
    fun `les deux finissent ensemble, meme en retard`() {
        val a = organiser(listOf(10, 55), le("20:00"), le("18:00"))
        assertFalse(a.tard)
        assertEquals(listOf(Depart(1, le("19:05")), Depart(0, le("19:50"))), a.departs)
        val b = organiser(listOf(10, 55), le("20:00"), le("19:30"))
        assertTrue(b.tard)
        assertEquals(le("20:25"), b.pret)
        assertEquals(listOf(Depart(1, le("19:30")), Depart(0, le("20:15"))), b.departs)
    }
}
