package com.popote.ui.components

import com.popote.data.Ingredient
import com.popote.data.Step
import java.text.Normalizer

// À quelle étape sert chaque ingrédient : les recettes n'ont pas ce lien, on
// le lit dans le texte. Les mêmes règles que le site
// (frontend/src/ingredients.js), à garder identiques ; les deux sont vérifiés
// sur les mêmes exemples (src/test/resources/ingredients-etapes.json).

private val ACCENTS = Regex("[\\u0300-\\u036f]")
internal fun plier(texte: String?): String =
    Normalizer.normalize(texte.orEmpty().lowercase().replace("œ", "oe"), Normalizer.Form.NFD).replace(ACCENTS, "")

// Mots qui ne désignent pas l'ingrédient (« gousse d'ail hachée »).
private val VIDES = ("avec sans pour des les une aux gousse gousses branche branches feuille feuilles tranche tranches filet filets morceau morceaux " +
    "botte pincee boite sachet cube cubes frais fraiche fraiches seche sec moulu moulue rape rapee hache hachee emince emincee " +
    "petit petite petits petites gros grosse grand rouge rouges vert verte verts vertes blanc blanche jaune noir noire doux entier entiere bio " +
    "the and with fresh dried ground chopped sliced grated minced large small medium red green white black yellow clove cloves leaf leaves sprig pinch can whole")
    .split(" ").toSet()

// « pommes de terre » n'est pas une pomme, ni « huile d'olive » une olive.
private val COMPOSES = listOf(
    Regex("pommes? de terre") to "patate", Regex("noix de coco") to "coco",
    Regex("huile d.olives?") to "huile", Regex("olive oil") to "oil",
)

// « Salez, poivrez » : l'ingrédient est dans le verbe.
private val VERBES = mapOf(
    "sal" to "sel", "poivr" to "poivre", "sucr" to "sucre", "beurr" to "beurre", "huil" to "huile", "farin" to "farine", "citronn" to "citron",
)
private val VERBE = Regex("^(.+)e[rz]$")

/**
 * Même racine au singulier et au pluriel, en français et en anglais :
 * « pêches » et « pêche », « tomatoes » et « tomato », « berries » et « berry ».
 */
private fun racine(mot: String): String {
    VERBE.find(mot)?.let { v -> VERBES[v.groupValues[1]]?.let { return racine(it) } }
    var r = mot
    if (r.length > 3 && (r.endsWith("s") || r.endsWith("x")) && !r.endsWith("ss")) r = r.dropLast(1)
    if (r.length > 4) r = r.removeSuffix("e")
    return if (r.length > 3 && r.endsWith("y")) r.dropLast(1) + "i" else r
}

private val SEPARATEUR = Regex("[^a-z]+")
private fun mots(texte: String?): Set<String> =
    COMPOSES.fold(plier(texte)) { t, (motif, mot) -> t.replace(motif, mot) }
        .split(SEPARATEUR).filter { it.length >= 3 && it !in VIDES }.map(::racine).toSet()

/**
 * Rangs des ingrédients dont un mot entier est dans le texte : « selon » ne
 * cite pas le sel. Si « farine » est cité tel quel, « farine de maïs » ne
 * l'est pas en plus.
 */
fun ingredientsEtape(ingredients: List<Ingredient>, texte: String): List<Int> {
    val dits = mots(texte)
    val noms = ingredients.map { mots(it.name) }
    val cites = noms.map { n -> n.filter { it in dits } }
    fun entier(i: Int) = cites[i].isNotEmpty() && cites[i].size == noms[i].size
    return ingredients.indices.filter { i ->
        cites[i].isNotEmpty() &&
            (entier(i) || noms.indices.none { j -> j != i && entier(j) && noms[j].containsAll(cites[i]) })
    }
}

private val INGREDIENT = Regex("""\bingredients?\b""")
private val RESTE = Regex(
    """\b(le reste des|les autres|les derniers|(the )?rest of the|(the )?remaining|(the )?other) ingredients\b|\bingredients restants\b|\b(le reste|the rest)(?= *([.,;:!]|et\b|puis\b|and\b|then\b|$))""",
)
private val TOUS = Regex("""\b(tous les|all( of)?( the)?) ingredients\b(?! *,? *(secs|liquides|humides|de|du|des|pour|for|of)\b)""")
private val SAUF = Regex("""\bingredients,? (sauf|except)\b""")

/**
 * Pour chaque étape, les rangs des ingrédients qui y servent : ceux qu'elle
 * cite, et ceux que désignent « tous les ingrédients », « les ingrédients de
 * la sauce » ou « le reste des ingrédients » (jamais cités jusque-là).
 */
fun ingredientsParEtape(ingredients: List<Ingredient>, steps: List<Step>): List<List<Int>> {
    val vus = mutableSetOf<Int>()
    return steps.map { step ->
        val dit = plier(step.text)
        val dits = mots(step.text)
        val cites = ingredientsEtape(ingredients, step.text)
        val rangs = ingredients.indices.toList()
        val nommes = if (INGREDIENT.containsMatchIn(dit)) rangs.filter { i -> mots(ingredients[i].section).any { it in dits } } else emptyList()
        val memePartie = rangs.filter { !step.section.isNullOrEmpty() && ingredients[it].section == step.section }
        val partie = nommes.ifEmpty { memePartie.ifEmpty { rangs } }
        val resultat = when {
            RESTE.containsMatchIn(dit) -> cites + partie.filter { it !in vus }
            SAUF.containsMatchIn(dit) -> partie - cites.toSet()
            nommes.isNotEmpty() || TOUS.containsMatchIn(dit) -> cites + partie
            else -> cites
        }.distinct().sorted()
        vus += resultat
        resultat
    }
}

/** Chaque ingrédient avec la première étape où il sert (null : aucune), dans l'ordre où ils servent. */
fun ordreEtagere(ingredients: List<Ingredient>, steps: List<Step>): List<Pair<Ingredient, Int?>> {
    val parEtape = ingredientsParEtape(ingredients, steps)
    return ingredients
        .mapIndexed { i, ing -> ing to parEtape.indexOfFirst { i in it }.takeIf { it >= 0 } }
        .sortedBy { it.second ?: Int.MAX_VALUE }
}
