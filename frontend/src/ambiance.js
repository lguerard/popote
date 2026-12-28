// L'ambiance du décor d'après la recette. Les mêmes règles que Ambiance.kt sur
// Android, avec les mêmes exemples de test.
import { plier } from './ingredients'

const SANS_CUISSON = /(?:sans|no|without)[ -](?:cuisson|bake|cook(?:ing)?)/g
const FOUR = /\b(?:au|du|le|un|votre|ton|prechauff\w*) four\b(?! a micro)|\bfour (?:a (?!micro)|prechauffe|chaud)|\benfourn|\boven\b|\bbaked?\b|\bbaking (?!powder|soda)|\broast(?!ed)/
const FEU = /\bfeu\b|poele|casserole|cocotte|sauteuse|\bwok\b|\bcuire|\bcuisson|\bcuisez|mijot|\brevenir|\bbouill(?!on)|ebullition|\bfrire|\bfriture|\bsaisir|\bgriller|rissol|\bsauter|\bvapeur|plancha|barbecue|bain-marie|\bheat|\bpan\b|saucepan|skillet|\bpot\b|simmer|\bboil|\bfry|\bsaute|\bsear\b|\bgrill|\bcook|\bsteam/

/** « feu » (gaz et vapeur), « four » (lueur chaude) ou « froid » (salade, tartinade…). */
export function ambiance(recette) {
  const etapes = plier((recette?.steps || []).map(s => s.text).join('\n')).replace(SANS_CUISSON, '')
  if (FOUR.test(etapes)) return 'four'
  return FEU.test(etapes) || recette?.cook_time > 0 || !etapes ? 'feu' : 'froid'
}

const TEINTES = [
  ['creme', /\b(?:chocolat blanc|white chocolate)/],
  ['chocolat', /\b(?:chocolat|cacao|chocolate|cocoa)/],
  ['tomate', /\b(?:tomat|coulis|harissa|ketchup)/],
  ['creme', /\b(?:lait\b|creme|coco\b|coconut|yaourt|milk|cream|yogh?urt|mascarpone)/],
  ['vert', /\b(?:epinard|avocat|courgette|poireau|brocoli|petits pois|haricots verts|cresson|asperge|pesto|spinach|avocado|zucchini|leek|broccoli|green beans|peas\b|kale\b|asparagus)/],
]
const COULEURS = {
  cuivre: ['#e08a3c', '#b85c22', '#6e3212'],
  chocolat: ['#7d4b2d', '#4f2b17', '#2a150a'],
  tomate: ['#e4613c', '#b9331d', '#6d180d'],
  creme: ['#f6e6c2', '#e3c891', '#a9844c'],
  vert: ['#a5bf60', '#6c8c34', '#3a4d1c'],
}

/** Teinte de ce qui est dans la casserole : le premier motif trouvé l'emporte. */
export const teinte = (noms) => TEINTES.find(([, motif]) => noms.some(nom => motif.test(plier(nom))))?.[0] || 'cuivre'

/** Du centre au bord. */
export const couleursSauce = (noms) => COULEURS[teinte(noms)]
