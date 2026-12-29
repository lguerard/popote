// Ingrédients et étapes : quel dessin montrer, et à quelle étape chaque
// ingrédient sert. Les recettes n'ont pas ce lien : on le lit dans le texte.

import { scaleQty } from './quantites'

export const plier = (texte) => (texte || '').toLowerCase()
  .replace(/œ/g, 'oe').normalize('NFD').replace(/[\u0300-\u036f]/g, '')

// Dans l'ordre : « lait de coco » est une boîte, pas une bouteille de lait.
const DESSINS = [
  ['mirin', /mirin|sake\b|vinaigre de riz|rice vinegar|huile de sesame|sesame oil|shaoxing/],
  ['balsamique', /balsami(?:que|c)/],
  ['vinaigre', /^vinaigres?\b|vinegar$/],
  ['bouillon', /^(?:bouillons?|fond de |fumet\b|dashi\b)|(?:stock|broth)$/],
  ['lait_coco', /lait de coco|creme de coco|coconut milk|coconut cream/],
  ['lait_vegetal', /lait (?:d.amande|d.avoine|de soja|de riz|de noisette|vegetal)|(?:almond|oat|soy|rice|plant) milk/],
  ['germe_soja', /germes? de soja|pousses? de soja|bean sprouts?|mung beans?/],
  ['edamame', /edamame|feves? de soja/],
  ['nuoc_mam', /nuoc[- ]?mam|sauce (?:poisson|de poisson)|fish sauce/],
  ['sauce_huitre', /sauce (?:d.)?huitre|oyster sauce|hoisin/],
  ['soja', /sauce soja|soja|tamari\b|teriyaki|worcestershire|soy sauce/],
  ['eau', /^eau\b|eau (?:gazeuse|minerale|chaude|froide|tiede)|glacon|water$/],
  ['huile', /^huiles?\b|oil$/],
  ['sucre_glace', /sucre glace|icing sugar|powdered sugar/],
  ['sucre', /^(?:sucres?|cassonade|vergeoise|muscovado)\b|sugar$/],
  ['farine', /^farines?\b|flour$/],
  ['flocon_levure', /levure nutritionnelle|levure maltee|nutritional yeast/],
  ['levure', /^(?:levure|bicarbonate)\b|baking (?:powder|soda)|yeast$/],
  ['chapelure', /chapelure|panko|breadcrumbs?/],
  ['sac', /^(?:fecule|maizena)\b|cornstarch$/],
  ['pate', /pates? (?:brisee|feuilletee|sablee|filo|phyllo|a pizza|a tarte|a choux|levee)|(?:puff|shortcrust) pastry|pie crust|pizza dough|phyllo/],
  ['sirop_erable', /sirop d.erable|maple syrup/],
  ['miel', /miel\b|honey|agave/],
  ['wasabi', /wasabi/],
  ['moutarde', /moutarde|raifort|mustard|horseradish/],
  ['confiture', /confiture|marmelade|gelee|compote|jams?\b|marmalade/],
  ['houmous', /houmous|hummus/],
  ['pois_chiche', /pois chiches?|falafel|chickpea/],
  ['sesame', /sesame|tahini|gomasio/],
  ['pesto', /pesto|pistou|chimichurri/],
  ['guacamole', /guacamole/],
  ['beurre_cacahuete', /beurre de cacah|puree de cacah|puree d.amande|puree de noisette|peanut butter|almond butter/],
  ['mayonnaise', /mayonnaise|mayo\b|aioli|remoulade|sauce tartare/],
  ['ketchup', /ketchup|sauce barbecue|bbq/],
  ['cornichon', /cornichon|pickle/],
  ['bocal', /capres?\b|capers?\b/],
  ['olive', /olives?\b|tapenade/],
  ['coco', /coco\b|coconut/],
  ['gochujang', /gochujang/],
  ['miso', /miso|pate de curry|curry paste|doubanjiang/],
  ['kimchi', /kimchi/],
  ['nori', /nori|algue|wakame|kombu|seaweed/],
  ['bambou', /pousses? de bambou|bambou|bamboo/],
  ['tamarin', /tamarin|tamarind/],
  ['haricot_vert', /haricots? verts?|haricots? beurres?|green beans?/],
  ['haricot_rouge', /haricots? rouges?|kidney beans?/],
  ['haricot_blanc', /haricots? blancs?|cannellini|coco blancs?|white beans?/],
  ['pois', /petits? pois|pois gourmand|pois mange|green peas?|snap peas?|snow peas?/],
  ['graine_courge', /graines? de courge|pepitas?|pumpkin seeds?/],
  ['potimarron', /potimarron|red kuri/],
  ['courge', /potiron|courge\b|butternut|squash|pumpkin|citrouille/],
  ['patate_douce', /patates? douces?|sweet potato/],
  ['patate', /pommes? de terre|patate|potato/],
  ['mais', /mais\b|(?:sweet)?corn\b/],
  ['lentille_corail', /lentilles? corail|red lentils?/],
  ['lentille', /lentille|haricot|flageolet|feves?\b|lentil|beans?\b/],
  ['concentre_tomate', /concentre de tomate|passata|coulis de tomate|tomato paste/],
  ['tomate_sechee', /tomates? sechees?|sun[- ]?dried tomato/],
  ['conserve', /conserve|concentre|canned/],
  ['oignon_rouge', /oignons? rouges?|red onions?/],
  ['echalote', /echalote|shallot/],
  ['oignon', /oignon|onion/],
  ['gingembre', /gingembre|ginger\b/],
  ['citronnelle', /citronnelle|lemongrass|galanga|combava|kaffir/],
  ['ail', /ail\b|gousses? d.ail|gousses?$|garlic/],
  ['aubergine', /aubergine|eggplant/],
  ['poivron', /poivron|bell pepper/],
  ['sriracha', /sriracha/],
  ['harissa', /harissa/],
  ['piment', /piment|jalapeno|habanero|tabasco|espelette|chill?i|cayenne/],
  ['tomate', /tomat/],
  ['concombre', /concombre|cucumber/],
  ['courgette', /courgette|zucchini/],
  ['choufleur', /choux?[- ]?fleurs?|cauliflower|romanesco/],
  ['bok_choy', /bok choy|pak choi|chou chinois|pe[- ]?tsai|choy sum/],
  ['chou_rouge', /choux? rouges?|red cabbage/],
  ['chou_bruxelles', /choux? de bruxelles|brussels? sprouts?/],
  ['kale', /kale\b|chou kale/],
  ['brocoli', /brocoli|broccoli/],
  ['chou', /chou|cabbage/],
  ['artichaut', /artichaut|artichoke/],
  ['asperge', /asperge|asparagus/],
  ['celeri', /celeri|celery/],
  ['fenouil', /fenouil|fennel/],
  ['poireau', /poireau|leek|cebette|scallion/],
  ['daikon', /daikon|radis blanc/],
  ['radis', /radis|rutabaga|topinambour|radish/],
  ['navet', /navet|turnip/],
  ['panais', /panais|parsnip/],
  ['betterave', /betterave|beetroot|beets?\b/],
  ['avocat', /avocat|avocado/],
  ['whey', /whey|proteine|collagene|protein powder|collagen/],
  ['cacao', /cacao|cocoa/],
  ['pepites_chocolat', /pepites? de chocolat|chocolate chips?/],
  ['praline', /praline|pate a tartiner|nutella|hazelnut spread/],
  ['chocolat', /chocolat/],
  ['biscuit', /biscuits?|petits?[- ]?beurre|speculoos|cookies?|boudoir|sables?/],
  ['croissant', /croissant|brioche|pain au lait|viennoiserie/],
  ['tortilla', /tortilla|wrap\b|galette de ble|fajita/],
  ['pain', /pains?\b|baguette|biscotte|pita\b|bread\b|toast|buns?\b/],
  ['vanille', /vanille|gousses? de vanille|vanilla/],
  ['badiane', /badiane|anis etoile|clou de girofle|girofle|star anise|cloves?\b/],
  ['cardamome', /cardamome|cardamom/],
  ['muscade', /muscade|nutmeg/],
  ['cannelle', /cannelle|quatre[- ]?epices|cinnamon/],
  ['safran', /safran|saffron/],
  ['curcuma', /curcuma|turmeric/],
  ['curry', /curry|garam masala|ras el hanout|colombo|tandoori/],
  ['paprika', /paprika/],
  ['cumin', /cumin/],
  ['sel', /fleur de sel|gros sel|sel\b|sea salt|salt\b/],
  ['poivre_sichuan', /poivre de sichuan|sichuan pepper/],
  ['poivre', /poivre|peppercorns?|black pepper|white pepper|pepper\b/],
  ['epice', /epice|spice/],
  ['endive', /endive|chicoree/],
  ['roquette', /roquette|arugula|rocket/],
  ['epinard', /epinard|blette|oseille|spinach|swiss chard/],
  ['salade', /laitue|salade|mesclun|mache\b|scarole|frisee|cresson|lettuce|watercress/],
  ['galette_riz', /feuilles? de riz|galettes? de riz|rice paper/],
  ['dumpling', /gyoza|dumpling|wonton|bao\b|nems?\b/],
  ['ciboulette', /ciboulette|chives?/],
  ['coriandre', /coriandre|cilantro|coriander/],
  ['persil', /persil|cerfeuil|parsley/],
  ['menthe', /menthe|mint\b/],
  ['basilic', /basilic|basil/],
  ['romarin', /romarin|rosemary/],
  ['laurier', /laurier|bay lea/],
  ['aneth', /aneth|dill\b/],
  ['thym', /thym\b|herbes de provence|origan|sauge|estragon|sarriette|thyme|oregano|sage\b|tarragon/],
  ['feuille', /herbe|herb/],
  ['carotte', /carotte|carrot/],
  ['pamplemousse', /pamplemousse|grapefruit/],
  ['orange', /oranges?\b|clementine|mandarine|bergamote|yuzu/],
  ['citron_vert', /citrons? verts?|limes?\b/],
  ['citron', /citron|lemon/],
  ['pleurote', /pleurote|eryngii|king oyster|oyster mushroom/],
  ['shiitake', /shiitake|shitake|enoki|champignon noir/],
  ['champignon', /champignon|cepe|girolle|mushroom/],
  ['huitre', /huitre|oyster/],
  ['moule', /moule|palourde|coques?\b|bulot|coquillage|mussel|clams?\b/],
  ['saint_jacques', /saint[- ]?jacques|petoncle|scallop/],
  ['calamar', /calamar|poulpe|seiche|encornet|squid|octopus|calamari/],
  ['crevette', /crevette|gambas|langoustine|homard|crabe|coquille|shrimp|prawn|lobster|crab/],
  ['saumon', /saumon|truite|haddock|salmon|trout/],
  ['thon', /thon\b|tuna\b|maquereau|sardine/],
  ['cabillaud', /cabillaud|colin|lieu|merlu|cod\b|hake/],
  ['poisson', /poisson|fruits? de mer|bar\b|dorade|fish\b|seafood/],
  ['canard', /canard|magret|foie gras|duck/],
  ['dinde', /dinde|turkey/],
  ['poulet', /poulet|volaille|pintade|caille|chicken|poultry/],
  ['bacon', /lardon|lard\b|bacon|pancetta|poitrine fumee|guanciale/],
  ['chorizo', /chorizo|pepperoni|salami/],
  ['saucisse', /saucisse|merguez|chipolata|saucisson|boudin|andouille|sausage/],
  ['jambon', /jambon|prosciutto|coppa|bresaola|speck|ham\b/],
  ['boeuf', /boeuf|entrecote|bavette|steak|beef/],
  ['porc', /porc|echine|filet mignon|cote de porc|pork/],
  ['agneau', /agneau|gigot|lamb/],
  ['veau', /veau|veal|blanquette/],
  ['viande', /viande|meat/],
  ['tempeh', /tempeh/],
  ['tofu', /tofu|seitan/],
  ['cerise', /cerise|griotte|cherr/],
  ['cranberry', /cranberr|canneberge|airelle/],
  ['myrtille', /myrtille|cassis|^mures?\b|mures\b|blueberr|blackberr/],
  ['framboise', /framboise|groseille|raspberr/],
  ['fraise', /fraise|baies?\b|strawberr|berries|berry\b/],
  ['banane', /banane|banana|plantain/],
  ['poire', /poires?\b|coing|pears?\b|quince/],
  ['abricot', /abricot|apricot/],
  ['prune', /prunes?\b|mirabelle|plum/],
  ['peche', /peches?\b|nectarine|brugnon|peach/],
  ['raisin', /raisin|grapes?\b/],
  ['litchi', /litchi|lychee/],
  ['mangue', /mangue|papaye|mango|papaya/],
  ['ananas', /ananas|pineapple/],
  ['datte', /datte|dates?\b/],
  ['figue', /figue|pruneau|figs?\b/],
  ['pasteque', /pasteque|watermelon/],
  ['melon', /melon|cantaloupe/],
  ['kiwi', /kiwi|fruit de la passion|passion fruit/],
  ['grenade', /grenade|pomegranate/],
  ['pomme', /pommes?\b|apples?\b/],
  ['fruit', /fruit/],
  ['oeuf', /oeufs?\b|eggs?\b/],
  ['beurre', /beurre|butter\b|margarine/],
  ['cottage', /cottage cheese|cottage/],
  ['skyr', /skyr|fromage blanc|yaourt grec|greek yogh?urt|faisselle|petit[- ]?suisse/],
  ['yaourt', /yaourt|yogourt|kefir|yogh?urt/],
  ['burrata', /burrata/],
  ['ricotta', /ricotta|brousse/],
  ['feta', /feta|halloumi/],
  ['mozzarella', /mozzarella|fromage frais|chevre frais/],
  ['chevre', /chevre|crottin|rocamadour|saint[- ]?marcellin|goat cheese/],
  ['roquefort', /roquefort|bleu\b|gorgonzola|blue cheese|fourme/],
  ['camembert', /camembert|brie\b|reblochon|mont d.or|coulommiers/],
  ['comte', /comte\b|gruyere|emmental|beaufort|cantal|morbier|raclette/],
  ['parmesan', /parmesan|grana padano|pecorino/],
  ['fromage', /fromage|cheddar|cheese/],
  ['creme', /creme|chantilly|mascarpone|cream/],
  ['lait', /lait\b|milk|buttermilk/],
  ['matcha', /matcha|the vert|green tea/],
  ['the_noir', /the (?:noir|blanc|earl|glace|infuse|chaud)|sachets? de the|(?:black|white|iced|herbal) tea\b|tea bags?\b/],
  ['cafe', /cafe|coffee|espresso|expresso/],
  ['spiruline', /spiruline|spirulina/],
  ['cacahuete', /cacahuete|peanut/],
  ['noix_cajou', /cajou|cashew/],
  ['amande', /amande|almond/],
  ['noisette', /noisette|hazelnut/],
  ['pistache', /pistache|pistachio/],
  ['noix_pecan', /pecan/],
  ['pignon', /pignons?|pine nuts?/],
  ['graine_lin', /graines? de lin|flax/],
  ['chia', /chia|graines? de tournesol|graines? de chanvre|hemp|sunflower/],
  ['noix', /noix\b|graines?\b|pavot|walnut|seeds?\b|poppy/],
  ['vermicelle', /vermicelles?|cheveux d.ange|angel hair/],
  ['nouilles', /nouilles?|ramen|udon|soba|pad thai|noodles?/],
  ['gnocchi', /gnocchi/],
  ['lasagne', /lasagne/],
  ['pates', /pates\b|pasta|spaghetti|macaroni|penne\b|tagliatelle|coquillette|ravioli/],
  ['sarrasin', /sarrasin|buckwheat|kasha/],
  ['boulgour', /boulgour|bulgur|semoule|couscous/],
  ['quinoa', /quinoa|millet|epeautre/],
  ['riz', /riz\b|rice\b|risotto|polenta|orge\b|barley/],
  ['avoine', /avoine|granola|muesli|oats?\b/],
  ['biere', /biere|beer/],
  ['rhum', /rhum|rum\b/],
  ['vin', /vins?\b|wine\b|cidre|cider|cognac|armagnac|brandy|champagne|prosecco|marsala|porto|sherry|calvados/],
  ['vinaigre', /vinaigre|vinegar/],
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
