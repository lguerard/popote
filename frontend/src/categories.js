import catAperitif from './img/categories/cat_aperitif.webp'
import catBoisson from './img/categories/cat_boisson.webp'
import catDessert from './img/categories/cat_dessert.webp'
import catEntree from './img/categories/cat_entree.webp'
import catPetitDej from './img/categories/cat_petit_dej.webp'
import catPlat from './img/categories/cat_plat.webp'
import catSauce from './img/categories/cat_sauce.webp'
import catSnack from './img/categories/cat_snack.webp'
import catSoupe from './img/categories/cat_soupe.webp'

export const CATEGORY_IMAGES = {
  'petit-déjeuner': catPetitDej,
  'entrée': catEntree,
  plat: catPlat,
  dessert: catDessert,
  snack: catSnack,
  soupe: catSoupe,
  'apéritif': catAperitif,
  boisson: catBoisson,
  sauce: catSauce,
}

export function categorieImage(category) {
  return CATEGORY_IMAGES[category] || catPlat
}

export const CATEGORIES = [
  { value: 'petit-déjeuner', label: 'accueil.cat.breakfast', image: catPetitDej },
  { value: 'entrée', label: 'accueil.cat.starter', image: catEntree },
  { value: 'plat', label: 'accueil.cat.main', image: catPlat },
  { value: 'dessert', label: 'accueil.cat.dessert', image: catDessert },
  { value: 'snack', label: 'accueil.cat.snack', image: catSnack },
  { value: 'soupe', label: 'accueil.cat.soup', image: catSoupe },
  { value: 'apéritif', label: 'accueil.cat.aperitif', image: catAperitif },
  { value: 'boisson', label: 'accueil.cat.drink', image: catBoisson },
  { value: 'sauce', label: 'accueil.cat.sauce', image: catSauce },
]
