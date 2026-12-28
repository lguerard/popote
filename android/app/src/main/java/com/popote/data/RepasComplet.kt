package com.popote.data

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// Repas complet : quand commencer chaque recette pour tout servir en même temps
// (les mêmes règles que repas.js sur le site).

data class Depart(val rang: Int, val debut: LocalDateTime)

/** Tout est prêt à [pret] ; [tard] : l'heure voulue était trop proche. */
data class Organisation(val pret: LocalDateTime, val tard: Boolean, val departs: List<Depart>)

/** Prochaine fois qu'il sera cette heure-là : aujourd'hui, ou demain si elle est passée. */
fun prochaineFois(heure: LocalTime, maintenant: LocalDateTime): LocalDateTime =
    maintenant.toLocalDate().atTime(heure).let { if (it.isAfter(maintenant)) it else it.plusDays(1) }

/** 12 h 30 ou 20 h 00 si c'est encore possible, sinon dès que tout peut être prêt. */
fun heureProposee(minutes: Int, maintenant: LocalDateTime): LocalTime {
    val auPlusTot = maintenant.plusMinutes(minutes.toLong())
    listOf(LocalTime.of(12, 30), LocalTime.of(20, 0)).forEach {
        if (!maintenant.toLocalDate().atTime(it).isBefore(auPlusTot)) return it
    }
    // Aux cinq minutes suivantes.
    val rond = auPlusTot.truncatedTo(ChronoUnit.MINUTES).let { if (it.isBefore(auPlusTot)) it.plusMinutes(1) else it }
    return rond.plusMinutes(((5 - rond.minute % 5) % 5).toLong()).toLocalTime()
}

/** [minutes] : la durée de chaque recette. Les départs sont dans l'ordre où commencer. */
fun organiser(minutes: List<Int>, voulu: LocalDateTime, maintenant: LocalDateTime): Organisation {
    val auPlusTot = maintenant.plusMinutes((minutes.maxOrNull() ?: 0).toLong())
    val tard = auPlusTot.isAfter(voulu)
    val pret = if (tard) auPlusTot else voulu
    return Organisation(pret, tard, minutes.mapIndexed { i, m -> Depart(i, pret.minusMinutes(m.toLong())) }.sortedBy { it.debut })
}
