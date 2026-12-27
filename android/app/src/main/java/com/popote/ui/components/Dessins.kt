package com.popote.ui.components

import com.popote.data.Ingredient
import com.popote.data.Step
import java.text.Normalizer

// Quel dessin montrer pour un ingrédient : les mêmes règles que le site
// (frontend/src/ingredients.js), à garder identiques.

private val ACCENTS = Regex("[\\u0300-\\u036f]")
private fun plier(texte: String) =
    Normalizer.normalize(texte.lowercase().replace("œ", "oe"), Normalizer.Form.NFD).replace(ACCENTS, "")

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
private val DESSINS = listOf(
    "patate" to """pommes? de terre|patate|potato|potiron|potimarron|courge\b|squash|pumpkin""",
    "conserve" to """pois chiche|haricot|lentille|coco\b|conserve|concentre|mais\b|chickpea|beans?\b|lentil|coconut|canned|corn\b""",
    "oignon" to """oignon|echalote|onion|shallot""",
    "ail" to """\bail\b|gousse|gingembre|garlic|ginger""",
    "poivron" to """poivron|bell pepper""",
    "tomate" to """tomat|\bpommes?\b|\bapples?\b|fraise|strawberr|cerise|cherr""",
    "epice" to """curry|paprika|cumin|poivre|\bsel\b|epice|curcuma|cannelle|muscade|piment|vanille|pepper|\bsalt\b|spice|turmeric|cinnamon|nutmeg|chill?i|vanilla""",
    "feuille" to """epinard|basilic|persil|coriandre|menthe|salade|roquette|thym\b|laurier|romarin|ciboulette|herbe|\bchou|poireau|brocoli|spinach|basil|parsley|cilantro|\bmint\b|lettuce|thyme|rosemary|chives|\bherb|cabbage|\bkale\b|leek|broccoli""",
    "carotte" to """carotte|panais|carrot|parsnip""",
    "citron" to """citron|\borange|\blime|lemon|pamplemousse""",
    "champignon" to """champignon|cepe|girolle|mushroom""",
    "poisson" to """poisson|saumon|\bthon\b|cabillaud|crevette|truite|sardine|\bfish\b|salmon|\btuna\b|\bcod\b|shrimp|prawn|trout""",
    "viande" to """poulet|boeuf|\bporc|agneau|veau|lardon|\blard\b|jambon|saucisse|chorizo|viande|steak|dinde|canard|chicken|beef|pork|lamb|bacon|\bham\b|sausage|meat|turkey|duck""",
    "oeuf" to """\boeufs?\b|\beggs?\b""",
    "beurre" to """beurre|butter|margarine""",
    "fromage" to """fromage|parmesan|gruyere|comte\b|mozzarella|feta|chevre|ricotta|mascarpone|cheddar|cheese""",
    "lait" to """\blait|creme|yaourt|milk|cream|yogh?urt""",
    "huile" to """huile|vinaigre|\bvin\b|bouillon|\beau\b|sirop|miel|sauce|\boil\b|vinegar|\bwine\b|stock|broth|water|syrup|honey""",
    "sac" to """farine|sucre|\briz\b|\bpates?\b|semoule|spaghetti|nouille|levure|avoine|quinoa|couscous|chapelure|chocolat|cacao|flour|sugar|\brice\b|pasta|noodle|yeast|\boats?\b|breadcrumb|chocolate|cocoa""",
).map { (nom, motif) -> nom to Regex(motif) }

/** Dessin d'un ingrédient ; un bocal par défaut. */
fun dessin(nom: String): String {
    val texte = plier(nom)
    return DESSINS.firstOrNull { (_, motif) -> motif.containsMatchIn(texte) }?.first ?: "bocal"
}

/** Chaque ingrédient avec la première étape qui le cite (null : aucune), dans l'ordre où ils servent. */
fun ordreEtagere(ingredients: List<Ingredient>, steps: List<Step>): List<Pair<Ingredient, Int?>> {
    val cites = steps.map { ingredientsForStep(it.text, ingredients) }
    return ingredients
        .map { ing -> ing to cites.indexOfFirst { c -> c.any { it === ing } }.takeIf { it >= 0 } }
        .sortedBy { it.second ?: Int.MAX_VALUE }
}
