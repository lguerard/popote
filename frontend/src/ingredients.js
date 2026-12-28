// Ingrédients et étapes : quel dessin montrer, et à quelle étape chaque
// ingrédient sert. Les recettes n'ont pas ce lien : on le lit dans le texte.

import { scaleQty } from './quantites'

export const plier = (texte) => (texte || '').toLowerCase()
  .replace(/œ/g, 'oe').normalize('NFD').replace(/[\u0300-\u036f]/g, '')

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
const DESSINS = [
  ['huile', /^(?:huiles?|vinaigre|bouillon)\b|(?:oil|vinegar|stock|broth)$/],
  ['sac', /^(?:farine|fecule|maizena|sucre|levure)\b|(?:flour|cornstarch|sugar)$/],
  ['bocal', /miel\b|honey|confiture|jams?\b|moutarde|mustard|cornichon|pickle|capres?\b|capers?\b|olives?\b|beurre de cacah|peanut butter/],
  ['feuille', /haricots? verts?|green beans?|laitue/],
  ['patate', /pommes? de terre|patate|potato|potiron|potimarron|courge\b|butternut|squash|pumpkin/],
  ['conserve', /pois chiche|haricot|lentille|coco\b|conserve|concentre|mais\b|chickpea|beans?\b|lentil|coconut|canned|(?:sweet)?corn\b/],
  ['oignon', /oignon|echalote|onion|shallot/],
  ['ail', /ail\b|gousses? d.ail|gousses?$|gingembre|garlic|ginger\b/],
  ['poivron', /poivron|bell pepper/],
  ['tomate', /tomat/],
  ['courgette', /courgette|zucchini|concombre|cucumber/],
  ['avocat', /avocat|avocado|guacamole/],
  ['chocolat', /chocolat|cacao|cocoa/],
  ['pain', /pains?\b|baguette|brioche|biscotte|tortilla|pita\b|bread\b|toast|buns?\b/],
  ['epice', /curry|paprika|cumin|poivre|sel\b|epice|curcuma|cannelle|muscade|piment|vanille|gousses? de vanille|pepper|salt\b|spice|turmeric|cinnamon|nutmeg|chill?i|vanilla/],
  ['feuille', /epinard|basilic|persil|coriandre|menthe|salade|roquette|thym\b|laurier|romarin|ciboulette|herbe|chou|poireau|brocoli|celeri|fenouil|asperge|cresson|petits pois|spinach|basil|parsley|cilantro|mint\b|lettuce|thyme|rosemary|chives|herb|cabbage|kale\b|leek|broccoli|celery|fennel|asparagus|peas\b/],
  ['carotte', /carotte|panais|carrot|parsnip/],
  ['citron', /citron|orange|lime\b|limes\b|lemon|pamplemousse|grapefruit|clementine|mandarine/],
  ['champignon', /champignon|cepe|girolle|mushroom/],
  ['poisson', /poisson|fruits? de mer|saumon|thon\b|cabillaud|crevette|truite|sardine|fish\b|seafood|salmon|tuna\b|cod\b|shrimp|prawn|trout/],
  ['viande', /poulet|boeuf|porc|agneau|veau|lardon|lard\b|jambon|saucisse|chorizo|viande|steak|dinde|canard|chicken|beef|pork|lamb|bacon|ham\b|sausage|meat|turkey|duck/],
  ['fruit', /fruit|pommes?\b|poires?\b|fraise|framboise|cerise|peches?\b|abricot|prunes?\b|banane|raisin|mangue|ananas|melon|pasteque|kiwi|figue|myrtille|grenade|mures?\b|apple|pear\b|pears\b|strawberr|raspberr|blueberr|blackberr|berries|cherr|peach|apricot|plum|banana|grapes?\b|mango|pineapple|watermelon|figs?\b/],
  ['oeuf', /oeufs?\b|eggs?\b/],
  ['beurre', /beurre|butter\b|margarine/],
  ['fromage', /fromage|parmesan|gruyere|comte\b|mozzarella|feta|chevre|ricotta|mascarpone|cheddar|cheese/],
  ['lait', /lait\b|creme|yaourt|milk|buttermilk|cream|yogh?urt/],
  ['pates', /pates\b|pasta|spaghetti|nouille|lasagne|macaroni|penne\b|tagliatelle|coquillette|vermicelle|gnocchi|ravioli|noodle/],
  ['huile', /huile|vinaigre|vins?\b|bouillon|eau\b|sirop|sauce|oil\b|vinegar|wine\b|stock|broth|water\b|syrup/],
  ['sac', /farine|sucre|riz\b|pate\b|semoule|levure|avoine|quinoa|couscous|chapelure|flour|sugar|rice\b|yeast|oats?\b|breadcrumb/],
].map(([nom, motif]) => [nom, new RegExp(`\\b(?:${motif.source})`)])

/** Dessin d'un ingrédient (components/Cuisine.jsx) ; un bocal par défaut. */
export function dessin(nom) {
  const texte = plier(nom)
  return DESSINS.find(([, motif]) => motif.test(texte))?.[0] || 'bocal'
}

// Mots qui ne désignent pas l'ingrédient (« gousse d'ail hachée »).
const VIDES = new Set(('avec sans pour des les une aux gousse gousses branche branches feuille feuilles tranche tranches filet filets morceau morceaux '
  + 'botte pincee boite sachet cube cubes frais fraiche fraiches seche sec moulu moulue rape rapee hache hachee emince emincee '
  + 'petit petite petits petites gros grosse grand rouge rouges vert verte verts vertes blanc blanche jaune noir noire doux entier entiere bio '
  + 'the and with fresh dried ground chopped sliced grated minced large small medium red green white black yellow clove cloves leaf leaves sprig pinch can whole').split(' '))

// « pommes de terre » n'est pas une pomme, ni « huile d'olive » une olive.
const COMPOSES = [
  [/pommes? de terre/g, 'patate'], [/noix de coco/g, 'coco'],
  [/huile d.olives?/g, 'huile'], [/olive oil/g, 'oil'],
]
// « Salez, poivrez » : l'ingrédient est dans le verbe.
const VERBES = { sal: 'sel', poivr: 'poivre', sucr: 'sucre', beurr: 'beurre', huil: 'huile', farin: 'farine', citronn: 'citron' }

// Même racine au singulier et au pluriel, en français et en anglais :
// « pêches » et « pêche », « tomatoes » et « tomato », « berries » et « berry ».
const racine = (mot) => {
  const verbe = mot.match(/^(.+)e[rz]$/)
  if (verbe && VERBES[verbe[1]]) return racine(VERBES[verbe[1]])
  let r = mot
  if (r.length > 3 && /[sx]$/.test(r) && !/ss$/.test(r)) r = r.slice(0, -1)
  if (r.length > 4) r = r.replace(/e$/, '')
  return r.length > 3 ? r.replace(/y$/, 'i') : r
}

const mots = (texte) => COMPOSES.reduce((t, [motif, mot]) => t.replace(motif, mot), plier(texte))
  .split(/[^a-z]+/).filter(m => m.length >= 3 && !VIDES.has(m)).map(racine)

/**
 * Rangs des ingrédients dont un mot entier est dans le texte : « selon » ne
 * cite pas le sel. Si « farine » est cité tel quel, « farine de maïs » ne
 * l'est pas en plus.
 */
export function ingredientsEtape(ingredients = [], texte = '') {
  const dits = new Set(mots(texte))
  const noms = ingredients.map(ing => new Set(mots(ing.name)))
  const cites = noms.map(n => [...n].filter(m => dits.has(m)))
  const entier = (i) => cites[i].length > 0 && cites[i].length === noms[i].size
  return ingredients.flatMap((_, i) => {
    if (!cites[i].length) return []
    const doublon = !entier(i) && noms.some((n, j) => j !== i && entier(j) && cites[i].every(m => n.has(m)))
    return doublon ? [] : [i]
  })
}

const RESTE = /\b(le reste des|les autres|les derniers|(the )?rest of the|(the )?remaining|(the )?other) ingredients\b|\bingredients restants\b|\b(le reste|the rest)(?= *([.,;:!]|et\b|puis\b|and\b|then\b|$))/
const TOUS = /\b(tous les|all( of)?( the)?) ingredients\b(?! *,? *(secs|liquides|humides|de|du|des|pour|for|of)\b)/
const SAUF = /\bingredients,? (sauf|except)\b/

/**
 * Pour chaque étape, les rangs des ingrédients qui y servent : ceux qu'elle
 * cite, et ceux que désignent « tous les ingrédients », « les ingrédients de
 * la sauce » ou « le reste des ingrédients » (jamais cités jusque-là).
 */
export function ingredientsParEtape(ingredients = [], steps = []) {
  const vus = new Set()
  return steps.map(({ text, section }) => {
    const dit = plier(text)
    const cites = ingredientsEtape(ingredients, text)
    const rangs = ingredients.map((_, i) => i)
    const dits = new Set(mots(text))
    const nommes = /\bingredients?\b/.test(dit)
      ? rangs.filter(i => mots(ingredients[i].section).some(m => dits.has(m))) : []
    const memePartie = rangs.filter(i => section && ingredients[i].section === section)
    const partie = nommes.length ? nommes : memePartie.length ? memePartie : rangs
    let resultat = cites
    if (RESTE.test(dit)) resultat = [...cites, ...partie.filter(i => !vus.has(i))]
    else if (SAUF.test(dit)) resultat = partie.filter(i => !cites.includes(i))
    else if (nommes.length || TOUS.test(dit)) resultat = [...cites, ...partie]
    resultat = [...new Set(resultat)].sort((a, b) => a - b)
    resultat.forEach(i => vus.add(i))
    return resultat
  })
}

/** Première étape où sert chaque ingrédient (-1 : aucune ne le désigne). */
export function premiereEtape(ingredients = [], steps = []) {
  const parEtape = ingredientsParEtape(ingredients, steps)
  return ingredients.map((_, i) => parEtape.findIndex(c => c.includes(i)))
}

export const libelle = (ing, scale = 1) => [scaleQty(ing.quantity, scale), ing.unit, ing.name].filter(Boolean).join(' ')
