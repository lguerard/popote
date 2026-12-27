package com.popote.data

private val ORDRE = listOf("petit-déjeuner", "déjeuner", "snack", "dîner")

/** Un repas d'aujourd'hui ; [plan] null : le dîner n'est pas prévu, l'accueil propose une idée. */
data class Repas(val type: String, val plan: MealPlan?, val recette: Recipe? = null) {
    val id: String get() = plan?.id ?: "libre"
}

/**
 * Les repas prévus aujourd'hui, dans l'ordre de la journée, et le rang de
 * celui à montrer d'abord. Les mêmes règles que le site (repasDuJour.js).
 */
fun repasDuJour(plans: List<MealPlan>, heure: Int): Pair<List<Repas>, Int> {
    val prevus = plans.map { Repas(it.meal_type, it) }
    val repas = (if (prevus.any { it.type == "dîner" }) prevus else prevus + Repas("dîner", null)).sortedBy { ORDRE.indexOf(it.type) }
    val prochain = if (heure < 10) 0 else if (heure < 14) 1 else 3
    return repas to repas.indexOfFirst { it.type != "snack" && ORDRE.indexOf(it.type) >= prochain }.coerceAtLeast(0)
}
