package com.popote.data

/** « Mon année en cuisine » (GET /api/stats/year). */
data class CuisineYear(
    val year: Int,
    val years: List<Int> = emptyList(),
    val dishes: Int = 0,
    val recipes: Int = 0,
    val discovered: Int = 0,
    val average_rating: Double? = null,
    val days: List<CookedDay> = emptyList(),
    val top: List<YearRecipe> = emptyList(),
    val categories: List<YearCategory> = emptyList(),
    val forgotten: List<YearRecipe> = emptyList(),
    val forgotten_total: Int = 0,
)

data class CookedDay(val date: String, val count: Int, val titles: List<String>)
data class YearRecipe(val recipe_id: String, val title: String, val thumbnail_url: String? = null, val count: Int = 0)
data class YearCategory(val category: String?, val count: Int)
