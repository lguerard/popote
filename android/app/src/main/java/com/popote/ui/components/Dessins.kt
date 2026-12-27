package com.popote.ui.components

// Quel dessin montrer pour un ingrédient : les mêmes règles que le site
// (frontend/src/ingredients.js), à garder identiques.

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
private val DESSINS = listOf(
    "huile" to """^(?:huiles?|vinaigre|bouillon)\b|(?:oil|vinegar|stock|broth)${'$'}""",
    "sac" to """^(?:farine|fecule|maizena|sucre|levure)\b|(?:flour|cornstarch|sugar)${'$'}""",
    "bocal" to """miel\b|honey|confiture|jams?\b|moutarde|mustard|cornichon|pickle|capres?\b|capers?\b|olives?\b|beurre de cacah|peanut butter""",
    "feuille" to """haricots? verts?|green beans?|laitue""",
    "patate" to """pommes? de terre|patate|potato|potiron|potimarron|courge\b|butternut|squash|pumpkin""",
    "conserve" to """pois chiche|haricot|lentille|coco\b|conserve|concentre|mais\b|chickpea|beans?\b|lentil|coconut|canned|(?:sweet)?corn\b""",
    "oignon" to """oignon|echalote|onion|shallot""",
    "ail" to """ail\b|gousses? d.ail|gousses?${'$'}|gingembre|garlic|ginger\b""",
    "poivron" to """poivron|bell pepper""",
    "tomate" to """tomat""",
    "courgette" to """courgette|zucchini|concombre|cucumber""",
    "avocat" to """avocat|avocado|guacamole""",
    "chocolat" to """chocolat|cacao|cocoa""",
    "pain" to """pains?\b|baguette|brioche|biscotte|tortilla|pita\b|bread\b|toast|buns?\b""",
    "epice" to """curry|paprika|cumin|poivre|sel\b|epice|curcuma|cannelle|muscade|piment|vanille|gousses? de vanille|pepper|salt\b|spice|turmeric|cinnamon|nutmeg|chill?i|vanilla""",
    "feuille" to """epinard|basilic|persil|coriandre|menthe|salade|roquette|thym\b|laurier|romarin|ciboulette|herbe|chou|poireau|brocoli|celeri|fenouil|asperge|cresson|petits pois|spinach|basil|parsley|cilantro|mint\b|lettuce|thyme|rosemary|chives|herb|cabbage|kale\b|leek|broccoli|celery|fennel|asparagus|peas\b""",
    "carotte" to """carotte|panais|carrot|parsnip""",
    "citron" to """citron|orange|lime\b|limes\b|lemon|pamplemousse|grapefruit|clementine|mandarine""",
    "champignon" to """champignon|cepe|girolle|mushroom""",
    "poisson" to """poisson|fruits? de mer|saumon|thon\b|cabillaud|crevette|truite|sardine|fish\b|seafood|salmon|tuna\b|cod\b|shrimp|prawn|trout""",
    "viande" to """poulet|boeuf|porc|agneau|veau|lardon|lard\b|jambon|saucisse|chorizo|viande|steak|dinde|canard|chicken|beef|pork|lamb|bacon|ham\b|sausage|meat|turkey|duck""",
    "fruit" to """fruit|pommes?\b|poires?\b|fraise|framboise|cerise|peches?\b|abricot|prunes?\b|banane|raisin|mangue|ananas|melon|pasteque|kiwi|figue|myrtille|grenade|mures?\b|apple|pear\b|pears\b|strawberr|raspberr|blueberr|blackberr|berries|cherr|peach|apricot|plum|banana|grapes?\b|mango|pineapple|watermelon|figs?\b""",
    "oeuf" to """oeufs?\b|eggs?\b""",
    "beurre" to """beurre|butter\b|margarine""",
    "fromage" to """fromage|parmesan|gruyere|comte\b|mozzarella|feta|chevre|ricotta|mascarpone|cheddar|cheese""",
    "lait" to """lait\b|creme|yaourt|milk|buttermilk|cream|yogh?urt""",
    "pates" to """pates\b|pasta|spaghetti|nouille|lasagne|macaroni|penne\b|tagliatelle|coquillette|vermicelle|gnocchi|ravioli|noodle""",
    "huile" to """huile|vinaigre|vins?\b|bouillon|eau\b|sirop|sauce|oil\b|vinegar|wine\b|stock|broth|water\b|syrup""",
    "sac" to """farine|sucre|riz\b|pate\b|semoule|levure|avoine|quinoa|couscous|chapelure|flour|sugar|rice\b|yeast|oats?\b|breadcrumb""",
).map { (nom, motif) -> nom to Regex("""\b(?:$motif)""") }

/** Dessin d'un ingrédient ; un bocal par défaut. */
fun dessin(nom: String): String {
    val texte = plier(nom)
    return DESSINS.firstOrNull { (_, motif) -> motif.containsMatchIn(texte) }?.first ?: "bocal"
}

internal fun nomsDessins(): Set<String> = DESSINS.map { it.first }.toSet() + "bocal"
