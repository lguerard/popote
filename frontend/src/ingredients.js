// Ingrédients et étapes : quel dessin montrer, et à quelle étape chaque
// ingrédient sert. Les recettes n'ont pas ce lien : on le lit dans le texte.

import { scaleQty } from './quantites'

export const plier = (texte) => (texte || '').toLowerCase()
  .replace(/œ/g, 'oe').normalize('NFD').replace(/[\u0300-\u036f]/g, '')

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
const DESSINS = [
  ['vinaigre', /^vinaigres?\b|vinegar$/],
  ['bouillon', /^(?:bouillons?|fond de |fumet\b|dashi\b)|(?:stock|broth)$/],
  ['soja', /sauce soja|soja|tamari|nuoc[- ]?mam|sauce poisson|fish sauce|teriyaki|worcestershire|sauce huitre|oyster sauce|hoisin|soy sauce/],
  ['huile', /^huiles?\b|oil$/],
  ['sucre', /^(?:sucres?|cassonade|vergeoise|muscovado)\b|sugar$/],
  ['sac', /^(?:farine|fecule|maizena|levure)\b|(?:flour|cornstarch)$/],
  ['pate', /pates? (?:brisee|feuilletee|sablee|filo|phyllo|a pizza|a tarte|a choux|levee)|(?:puff|shortcrust) pastry|pie crust|pizza dough|phyllo/],
  ['miel', /miel\b|honey|sirop d.erable|maple syrup|agave/],
  ['moutarde', /moutarde|raifort|wasabi|mustard|horseradish/],
  ['confiture', /confiture|marmelade|gelee|compote|jams?\b|marmalade/],
  ['pesto', /pesto|pistou|chimichurri|houmous|hummus|tahini/],
  ['bocal', /cornichon|pickle|capres?\b|capers?\b|beurre de cacah|peanut butter|ketchup|mayonnaise|mayo\b/],
  ['olive', /olives?\b|tapenade/],
  ['coco', /coco\b|coconut/],
  ['pois', /haricots? verts?|green beans?|petits? pois|pois gourmand|pois mange|edamame|green peas?|snap peas?|snow peas?/],
  ['courge', /potiron|potimarron|courge\b|butternut|squash|pumpkin|citrouille/],
  ['patate', /pommes? de terre|patate|potato/],
  ['mais', /mais\b|(?:sweet)?corn\b/],
  ['lentille', /pois chiche|lentille|haricot|flageolet|feves?\b|chickpea|lentil|beans?\b/],
  ['conserve', /conserve|concentre|canned/],
  ['oignon', /oignon|echalote|onion|shallot/],
  ['gingembre', /gingembre|ginger\b/],
  ['ail', /ail\b|gousses? d.ail|gousses?$|garlic/],
  ['aubergine', /aubergine|eggplant/],
  ['poivron', /poivron|bell pepper/],
  ['piment', /piment|jalapeno|habanero|harissa|sriracha|tabasco|espelette|chill?i|cayenne/],
  ['tomate', /tomat/],
  ['concombre', /concombre|cucumber/],
  ['courgette', /courgette|zucchini/],
  ['brocoli', /brocoli|broccoli|chou[- ]?fleur|cauliflower|romanesco/],
  ['chou', /chou|cabbage|kale\b|pak choi|bok choy/],
  ['artichaut', /artichaut|artichoke/],
  ['asperge', /asperge|asparagus/],
  ['celeri', /celeri|celery/],
  ['fenouil', /fenouil|fennel/],
  ['poireau', /poireau|leek|cebette|scallion/],
  ['radis', /radis|navet|rutabaga|topinambour|radish|turnip/],
  ['betterave', /betterave|beetroot|beets?\b/],
  ['avocat', /avocat|avocado|guacamole/],
  ['chocolat', /chocolat|cacao|cocoa/],
  ['pain', /pains?\b|baguette|brioche|biscotte|tortilla|pita\b|bread\b|toast|buns?\b/],
  ['vanille', /vanille|gousses? de vanille|vanilla/],
  ['cannelle', /cannelle|badiane|anis etoile|clou de girofle|girofle|cardamome|muscade|quatre[- ]?epices|cinnamon|nutmeg|star anise|cloves?\b|cardamom/],
  ['epice', /curry|paprika|cumin|poivre|sel\b|epice|curcuma|pepper|salt\b|spice|turmeric/],
  ['salade', /laitue|salade|roquette|mesclun|mache\b|endive|chicoree|scarole|frisee|cresson|epinard|lettuce|arugula|spinach|watercress/],
  ['feuille', /basilic|persil|coriandre|menthe|thym\b|laurier|romarin|ciboulette|estragon|aneth|sauge|origan|sarriette|cerfeuil|herbe|basil|parsley|cilantro|mint\b|thyme|rosemary|chives|tarragon|dill\b|sage\b|oregano|herb/],
  ['carotte', /carotte|panais|carrot|parsnip/],
  ['orange', /oranges?\b|clementine|mandarine|pamplemousse|grapefruit|bergamote|yuzu/],
  ['citron', /citron|limes?\b|lemon/],
  ['champignon', /champignon|cepe|girolle|mushroom/],
  ['moule', /moule|huitre|palourde|coques?\b|bulot|coquillage|mussel|oyster|clams?\b/],
  ['crevette', /crevette|gambas|langoustine|homard|crabe|coquille|saint[- ]?jacques|calamar|poulpe|seiche|shrimp|prawn|lobster|crab|scallop|squid|octopus/],
  ['saumon', /saumon|truite|haddock|salmon|trout/],
  ['poisson', /poisson|fruits? de mer|thon\b|cabillaud|sardine|maquereau|bar\b|dorade|fish\b|seafood|tuna\b|cod\b/],
  ['poulet', /poulet|dinde|canard|volaille|pintade|caille|chicken|turkey|duck|poultry/],
  ['bacon', /lardon|lard\b|bacon|pancetta|poitrine fumee|guanciale/],
  ['saucisse', /saucisse|chorizo|merguez|chipolata|saucisson|boudin|andouille|sausage|pepperoni|salami/],
  ['jambon', /jambon|prosciutto|coppa|bresaola|speck|ham\b/],
  ['viande', /boeuf|porc|agneau|veau|viande|steak|beef|pork|lamb|meat/],
  ['tofu', /tofu|tempeh|seitan/],
  ['cerise', /cerise|griotte|cherr/],
  ['fraise', /fraise|framboise|myrtille|^mures?\b|mures\b|groseille|cassis|cranberr|canneberge|airelle|baies?\b|strawberr|raspberr|blueberr|blackberr|berries|berry\b/],
  ['banane', /banane|banana|plantain/],
  ['poire', /poires?\b|coing|pears?\b|quince/],
  ['peche', /peches?\b|nectarine|brugnon|abricot|prunes?\b|mirabelle|peach|apricot|plum/],
  ['raisin', /raisin|grapes?\b/],
  ['mangue', /mangue|papaye|litchi|mango|papaya/],
  ['ananas', /ananas|pineapple/],
  ['figue', /figue|datte|pruneau|figs?\b|dates?\b/],
  ['melon', /melon|pasteque|cantaloupe|watermelon/],
  ['kiwi', /kiwi|fruit de la passion|passion fruit/],
  ['fruit', /fruit|pommes?\b|grenade|apple|pomegranate/],
  ['oeuf', /oeufs?\b|eggs?\b/],
  ['beurre', /beurre|butter\b|margarine/],
  ['yaourt', /yaourt|yogourt|fromage blanc|skyr|faisselle|petit[- ]?suisse|kefir|yogh?urt/],
  ['mozzarella', /mozzarella|burrata|ricotta|feta|halloumi|fromage frais|chevre frais|cottage cheese/],
  ['fromage', /fromage|parmesan|gruyere|comte\b|chevre|cheddar|cheese/],
  ['creme', /creme|chantilly|mascarpone|cream/],
  ['lait', /lait\b|milk|buttermilk/],
  ['cafe', /cafe|coffee|espresso|expresso|matcha|the (?:vert|noir|blanc|earl|glace|infuse|chaud)|sachets? de the|(?:green|black|white|iced|herbal) tea\b|tea bags?\b/],
  ['noix', /noix\b|noisette|amande|pistache|pignons?|cajou|pecan|cacahuete|graines?\b|sesame|tournesol|lin\b|chia|pavot|walnut|hazelnut|almond|pistachio|pine nuts?|cashew|peanut|seeds?\b|sunflower|flax|poppy/],
  ['pates', /pates\b|pasta|spaghetti|nouille|lasagne|macaroni|penne\b|tagliatelle|coquillette|vermicelle|gnocchi|ravioli|noodle/],
  ['riz', /riz\b|rice\b|risotto|quinoa|semoule|couscous|boulgour|bulgur|millet|polenta|orge\b|barley|epeautre/],
  ['avoine', /avoine|granola|muesli|oats?\b/],
  ['vin', /vins?\b|wine\b|cidre|cider|biere|beer|rhum|rum\b|cognac|armagnac|brandy|champagne|prosecco|marsala|porto|sherry|sake\b|mirin|calvados/],
  ['vinaigre', /vinaigre|balsamique|vinegar|balsamic/],
  ['bouillon', /bouillon|fumet|dashi|stock|broth/],
  ['huile', /huile|eau\b|sirop|sauce|oil\b|water\b|syrup/],
  ['sucre', /sucre|cassonade|vergeoise|sugar/],
  ['sac', /farine|pate\b|levure|chapelure|flour|yeast|breadcrumb/],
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
