package com.popote.ui.components

import androidx.compose.ui.graphics.Color
import com.popote.data.Recipe

// L'ambiance du décor d'après la recette : les mêmes règles que le site
// (frontend/src/ambiance.js), à garder identiques.

private val SANS_CUISSON = Regex("""(?:sans|no|without)[ -](?:cuisson|bake|cook(?:ing)?)""")
private val FOUR = Regex("""\b(?:au|du|le|un|votre|ton|prechauff\w*) four\b(?! a micro)|\bfour (?:a (?!micro)|prechauffe|chaud)|\benfourn|\boven\b|\bbaked?\b|\bbaking (?!powder|soda)|\broast(?!ed)""")
private val FEU = Regex("""\bfeu\b|poele|casserole|cocotte|sauteuse|\bwok\b|\bcuire|\bcuisson|\bcuisez|mijot|\brevenir|\bbouill(?!on)|ebullition|\bfrire|\bfriture|\bsaisir|\bgriller|rissol|\bsauter|\bvapeur|plancha|barbecue|bain-marie|\bheat|\bpan\b|saucepan|skillet|\bpot\b|simmer|\bboil|\bfry|\bsaute|\bsear\b|\bgrill|\bcook|\bsteam""")

/** Gaz et vapeur, lueur chaude du four, ou cuisine fraîche (salade, tartinade…). */
enum class Ambiance { FEU, FOUR, FROID }

fun ambiance(recette: Recipe): Ambiance {
    val etapes = plier(recette.steps.joinToString("\n") { it.text }).replace(SANS_CUISSON, "")
    return when {
        FOUR.containsMatchIn(etapes) -> Ambiance.FOUR
        FEU.containsMatchIn(etapes) || (recette.cook_time ?: 0) > 0 || etapes.isEmpty() -> Ambiance.FEU
        else -> Ambiance.FROID
    }
}

private val TEINTES = listOf(
    "creme" to Regex("""\b(?:chocolat blanc|white chocolate)"""),
    "chocolat" to Regex("""\b(?:chocolat|cacao|chocolate|cocoa)"""),
    "tomate" to Regex("""\b(?:tomat|coulis|harissa|ketchup)"""),
    "creme" to Regex("""\b(?:lait\b|creme|coco\b|coconut|yaourt|milk|cream|yogh?urt|mascarpone)"""),
    "vert" to Regex("""\b(?:epinard|avocat|courgette|poireau|brocoli|petits pois|haricots verts|cresson|asperge|pesto|spinach|avocado|zucchini|leek|broccoli|green beans|peas\b|kale\b|asparagus)"""),
)

/** Du centre au bord. */
private val COULEURS = mapOf(
    "cuivre" to listOf(Color(0xFFE08A3C), Color(0xFFB85C22), Color(0xFF6E3212)),
    "chocolat" to listOf(Color(0xFF7D4B2D), Color(0xFF4F2B17), Color(0xFF2A150A)),
    "tomate" to listOf(Color(0xFFE4613C), Color(0xFFB9331D), Color(0xFF6D180D)),
    "creme" to listOf(Color(0xFFF6E6C2), Color(0xFFE3C891), Color(0xFFA9844C)),
    "vert" to listOf(Color(0xFFA5BF60), Color(0xFF6C8C34), Color(0xFF3A4D1C)),
)

/** Teinte de ce qui est dans la casserole : le premier motif trouvé l'emporte. */
fun teinte(noms: List<String>): String =
    TEINTES.firstOrNull { (_, motif) -> noms.any { motif.containsMatchIn(plier(it)) } }?.first ?: "cuivre"

fun couleursSauce(noms: List<String>): List<Color> = COULEURS.getValue(teinte(noms))
