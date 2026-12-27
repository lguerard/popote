// Ingrédients et étapes : quel dessin montrer, et à quelle étape chaque
// ingrédient sert. Les recettes n'ont pas ce lien : on le lit dans le texte.

export const plier = (texte) => (texte || '').toLowerCase()
  .replace(/œ/g, 'oe').normalize('NFD').replace(/[\u0300-\u036f]/g, '')

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
const DESSINS = [
  ['patate', /pommes? de terre|patate|potato|potiron|potimarron|courge\b|squash|pumpkin/],
  ['conserve', /pois chiche|haricot|lentille|coco\b|conserve|concentre|mais\b|chickpea|beans?\b|lentil|coconut|canned|corn\b/],
  ['oignon', /oignon|echalote|onion|shallot/],
  ['ail', /\bail\b|gousse|gingembre|garlic|ginger/],
  ['poivron', /poivron|bell pepper/],
  ['tomate', /tomat|\bpommes?\b|\bapples?\b|fraise|strawberr|cerise|cherr/],
  ['epice', /curry|paprika|cumin|poivre|\bsel\b|epice|curcuma|cannelle|muscade|piment|vanille|pepper|\bsalt\b|spice|turmeric|cinnamon|nutmeg|chill?i|vanilla/],
  ['feuille', /epinard|basilic|persil|coriandre|menthe|salade|roquette|thym\b|laurier|romarin|ciboulette|herbe|\bchou|poireau|brocoli|spinach|basil|parsley|cilantro|\bmint\b|lettuce|thyme|rosemary|chives|\bherb|cabbage|\bkale\b|leek|broccoli/],
  ['carotte', /carotte|panais|carrot|parsnip/],
  ['citron', /citron|\borange|\blime|lemon|pamplemousse/],
  ['champignon', /champignon|cepe|girolle|mushroom/],
  ['poisson', /poisson|saumon|\bthon\b|cabillaud|crevette|truite|sardine|\bfish\b|salmon|\btuna\b|\bcod\b|shrimp|prawn|trout/],
  ['viande', /poulet|boeuf|\bporc|agneau|veau|lardon|\blard\b|jambon|saucisse|chorizo|viande|steak|dinde|canard|chicken|beef|pork|lamb|bacon|\bham\b|sausage|meat|turkey|duck/],
  ['oeuf', /\boeufs?\b|\beggs?\b/],
  ['beurre', /beurre|butter|margarine/],
  ['fromage', /fromage|parmesan|gruyere|comte\b|mozzarella|feta|chevre|ricotta|mascarpone|cheddar|cheese/],
  ['lait', /\blait|creme|yaourt|milk|cream|yogh?urt/],
  ['huile', /huile|vinaigre|\bvin\b|bouillon|\beau\b|sirop|miel|sauce|\boil\b|vinegar|\bwine\b|stock|broth|water|syrup|honey/],
  ['sac', /farine|sucre|\briz\b|\bpates?\b|semoule|spaghetti|nouille|levure|avoine|quinoa|couscous|chapelure|chocolat|cacao|flour|sugar|\brice\b|pasta|noodle|yeast|\boats?\b|breadcrumb|chocolate|cocoa/],
]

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

const mots = (nom) => plier(nom).split(/[^a-z]+/)
  .filter(m => m.length >= 3 && !VIDES.has(m))
  .map(m => (m.length > 4 ? m.replace(/(es|s|x)$/, '') : m))

/** Rangs des ingrédients cités dans le texte d'une étape. */
export function ingredientsEtape(ingredients = [], texte = '') {
  const dit = plier(texte)
  return ingredients.flatMap((ing, i) =>
    (mots(ing.name).some(m => new RegExp(`\\b${m}`).test(dit)) ? [i] : []))
}

/** Première étape où sert chaque ingrédient (-1 : aucune ne le cite). */
export function premiereEtape(ingredients = [], steps = []) {
  const cites = steps.map(s => new Set(ingredientsEtape(ingredients, s.text)))
  return ingredients.map((_, i) => cites.findIndex(c => c.has(i)))
}

export const libelle = (ing) => [ing.quantity, ing.unit, ing.name].filter(Boolean).join(' ')
