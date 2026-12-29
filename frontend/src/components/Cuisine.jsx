import { useEffect } from 'react'
import { couleursSauce, teinte } from '../ambiance'
import { dessin } from '../ingredients'

// Images du décor (src/img) : cuisine, casserole, et une par ingrédient.
const IMAGES = Object.fromEntries(Object.entries(import.meta.glob('../img/*.webp', { eager: true, import: 'default', query: '?url' }))
  .map(([chemin, url]) => [chemin.slice(7, -5), url]))

// Hauteur sur l'étagère, quand elle n'est pas de 58 : un œuf est plus petit
// qu'une bouteille.
const HAUTEURS = {
  oeuf: 42, ail: 52, citron: 46, champignon: 46, patate: 46, tomate: 50, beurre: 38, poisson: 32, viande: 46, fromage: 46,
  huile: 74, lait: 74, sac: 66, bocal: 62, courgette: 62, avocat: 46, pain: 48, pates: 66, chocolat: 44, fruit: 46,
  aubergine: 54, banane: 46, brocoli: 50, cafe: 46, courge: 48, crevette: 40, fraise: 40, gingembre: 44, mais: 54,
  miel: 54, noix: 38, olive: 38, orange: 46, poireau: 64, poulet: 46, riz: 44, tofu: 42, vin: 74,
  ananas: 66, artichaut: 52, asperge: 62, avoine: 42, bacon: 40, betterave: 48, bouillon: 48, cannelle: 44,
  celeri: 60, cerise: 42, chou: 48, coco: 46, concombre: 54, confiture: 52, creme: 48, fenouil: 52, figue: 44,
  jambon: 40, kiwi: 42, lentille: 44, mangue: 48, melon: 44, moule: 42, moutarde: 50, mozzarella: 42, pate: 44,
  peche: 46, pesto: 42, piment: 48, poire: 52, pois: 44, radis: 46, raisin: 50, saumon: 40, saucisse: 42,
  soja: 64, sucre: 44, vanille: 44, vinaigre: 68, yaourt: 48, salade: 48,
  sel: 46, poivre: 56, mayonnaise: 46, ketchup: 64, beurre_cacahuete: 50, eau: 68,
  echalote: 44, epinard: 48, choufleur: 50, haricot_vert: 48, persil: 50, basilic: 48,
  thym: 48, camembert: 42, parmesan: 44, canard: 44, saint_jacques: 40, cornichon: 50,
  croissant: 42, pomme: 46, miso: 46, sesame: 44, nouilles: 50, nori: 50,
  bok_choy: 54, edamame: 42, citronnelle: 60, shiitake: 44, mirin: 68, matcha: 46,
  kimchi: 50, dumpling: 42, pois_chiche: 44, quinoa: 44, chia: 44, patate_douce: 48,
  whey: 60, skyr: 48, thon: 42, dinde: 44, myrtille: 40, framboise: 40,
  endive: 50, roquette: 48, oignon_rouge: 46, ciboulette: 52, coriandre: 48, menthe: 48,
  romarin: 50, laurier: 46, aneth: 50, navet: 46, panais: 54, chou_rouge: 48,
  chou_bruxelles: 44, potimarron: 48, chevre: 44, roquefort: 44, comte: 44, feta: 42,
  burrata: 44, ricotta: 46, boeuf: 44, porc: 44, agneau: 44, veau: 44,
  chorizo: 44, cabillaud: 42, huitre: 40, calamar: 44, sriracha: 64, nuoc_mam: 66,
  sauce_huitre: 66, gochujang: 46, wasabi: 44, curry: 46, curcuma: 46, cardamome: 42,
  badiane: 42, poivre_sichuan: 44, bambou: 50, germe_soja: 44, daikon: 56, pleurote: 46,
  lait_coco: 54, galette_riz: 48, vermicelle: 46, tempeh: 44, tamarin: 44, citron_vert: 44,
  litchi: 44, the_noir: 48, cacahuete: 42, noix_cajou: 42, amande: 42, noisette: 42,
  pistache: 42, noix_pecan: 42, pignon: 42, graine_courge: 42, graine_lin: 42, haricot_rouge: 44,
  haricot_blanc: 44, lentille_corail: 44, sarrasin: 44, boulgour: 44, kale: 50, grenade: 46,
  datte: 42, cranberry: 42, cottage: 46, lait_vegetal: 72, houmous: 44, guacamole: 44,
  spiruline: 44, flocon_levure: 44, farine: 62, levure: 44, chapelure: 46, sucre_glace: 46,
  sirop_erable: 64, cacao: 46, pepites_chocolat: 42, praline: 44, biscuit: 44, tortilla: 44,
  gnocchi: 44, lasagne: 46, concentre_tomate: 48, tomate_sechee: 44, paprika: 46, cumin: 44,
  muscade: 42, safran: 42, harissa: 48, balsamique: 68, biere: 68, rhum: 68,
  abricot: 44, prune: 44, pamplemousse: 48, pasteque: 46,
}

/** Un ingrédient posé sur la ligne y = 0, centré sur x = 0. */
function Pose({ nom, x = 0, y = 0 }) {
  const h = HAUTEURS[nom] || 58
  return <image href={IMAGES[nom]} x={x - 32} y={y - h} width="64" height={h} preserveAspectRatio="xMidYMax meet" />
}

/** Petite image d'un ingrédient, pour les listes. */
export function DessinIngredient({ nom, className = 'w-10 h-10' }) {
  return <img src={IMAGES[dessin(nom)]} alt="" className={`${className} flex-shrink-0 object-contain`} />
}

// Du soir calme (0) à la cuisine chaude du service (1).
const LUMIERES = [
  ['#0b2b25', '#1d5a49', '#ffcf86', '#0c2a24'], ['#10302a', '#276049', '#ffc476', '#112c22'],
  ['#1b3426', '#3b6643', '#ffb862', '#1a2d1e'], ['#2c3520', '#5a6a3a', '#ffaa50', '#262c18'],
  ['#33331c', '#6f6c36', '#ffb45c', '#2b2a15'], ['#3a2f18', '#8a6a34', '#ffd089', '#2f2412'],
]
// Cuisine fraîche : lumière du jour, qui ne se réchauffe pas.
const FROIDES = [['#0b2a33', '#22616e', '#d8f0f2', '#0c2830'], ['#12353b', '#33767c', '#eef8ec', '#113035']]
const melange = (a, b, f) => '#' + [1, 3, 5].map((i) => {
  const x = parseInt(a.slice(i, i + 2), 16)
  const y = parseInt(b.slice(i, i + 2), 16)
  return Math.round(x + (y - x) * f).toString(16).padStart(2, '0')
}).join('')

const PLACES = 6

// Brûleur en fonte et couronne de flammes peints (repère 1600 × 600).
const BRULEUR = { x: 654, y: 381, w: 292, h: 179 }
const FLAMMES = { x: 700, y: 442, w: 200, h: 94 }

// Récipient central selon la recette : casserole sur le gaz, plat à gratin
// pour le four, saladier en bois d'olivier pour la cuisine fraîche.
const RECIPIENTS = {
  feu: {
    img: 'casserole', x: 669, y: 356, w: 262, h: 160,
    sauce: { cy: 402, rx: 90, ry: 28 },
    devant: 'M640 396h61a99 37 0 0 0 198 0h61v140H640z',
    chute: 130,
  },
  four: {
    img: 'plat_four', x: 655, y: 411, w: 290, h: 139,
    sauce: { cy: 468, rx: 102, ry: 31 },
    devant: 'M640 458h46a114 46 0 0 0 228 0h46v110H640z',
    chute: 154,
  },
  froid: {
    img: 'saladier', x: 676, y: 373, w: 248, h: 177,
    sauce: { cy: 444, rx: 96, ry: 29 },
    devant: 'M640 428h50a110 48 0 0 0 220 0h50v140H640z',
    chute: 146,
  },
}

// Ce qui reste sur l'étagère, de part et d'autre (écrans larges).
const DECOR = [['huile', 290], ['bocal', 352], ['citron', 420], ['patate', 484], ['lait', 1110], ['sac', 1176], ['poivron', 1246], ['champignon', 1312], ['oeuf', 1366]]

/**
 * Le décor : mur carrelé, étagère et récipient adapté à la recette (casserole
 * sur le feu, plat à gratin au four ou saladier en bois). `ingredients` : { nom, dedans }
 * dans l'ordre où ils servent ; ils tombent dans le récipient quand `dedans`
 * passe à vrai. Le mur est dans un calque à part : la vapeur bouge sans cesse,
 * inutile de le redessiner à chaque image. Au-delà de six, les suivants arrivent quand l'étagère est vide.
 * `ambiance` : « feu », « four » (lueur au lieu des flammes) ou « froid » (ni feu ni vapeur).
 */
export default function Cuisine({ ingredients = [], feu = 0.4, vapeur = 0.15, lumiere = 0, ambiance = 'feu' }) {
  useEffect(() => {
    const lumieres = ambiance === 'froid' ? FROIDES : LUMIERES
    const pos = Math.min(lumieres.length - 1.001, Math.max(0, lumiere) * (lumieres.length - 1))
    const i = Math.floor(pos)
    const racine = document.documentElement.style
    const noms = ['--s1', '--s2', '--s3', '--w']
    noms.forEach((nom, j) => racine.setProperty(nom, melange(lumieres[i][j], lumieres[i + 1][j], pos - i)))
    return () => noms.forEach(nom => racine.removeProperty(nom))
  }, [lumiere, ambiance])

  const gaz = ambiance === 'feu'
  const recipient = RECIPIENTS[ambiance] || RECIPIENTS.feu
  const dedans = ingredients.filter(x => x.dedans).map(x => x.nom)
  const sauce = couleursSauce(dedans)
  // Une salade ne baigne pas dans la sauce ; une crème ou une mousse, si.
  const remplie = dedans.length > 0 && (ambiance !== 'froid' || ['creme', 'chocolat'].includes(teinte(dedans)))
  const vague = (i) => Math.floor(i / PLACES)
  const enAttente = (i) => ingredients.slice(0, vague(i) * PLACES).some(x => !x.dedans)
  const vapeurY = recipient.y + 34

  return (
    <>
    <svg className="cuisine" viewBox="0 0 1600 600" preserveAspectRatio="xMidYMax slice" aria-hidden="true">
      <defs>
        <linearGradient id="ombre" x2="0" y2="1"><stop stopColor="var(--s1)" /><stop offset=".08" stopColor="var(--s1)" /><stop offset=".45" stopColor="var(--s1)" stopOpacity=".5" /><stop offset="1" stopColor="var(--s1)" stopOpacity="0" /></linearGradient>
        <radialGradient id="lueur"><stop stopColor="var(--s3)" stopOpacity=".5" /><stop offset="1" stopColor="var(--s3)" stopOpacity="0" /></radialGradient>
      </defs>
      <image href={IMAGES.cuisine} y="-35" width="1600" height="663" preserveAspectRatio="none" />
      <path className="cuisine-teinte" fill="var(--s2)" d="M0 0H1600V640H0z" /><path fill="url(#ombre)" d="M0 0H1600V540H0z" />
      <ellipse cx="800" cy="440" rx="460" ry="260" fill="url(#lueur)" />
      {DECOR.map(([nom, x]) => <Pose key={x} nom={nom} x={x} y={321} />)}
    </svg>
    <svg className="cuisine cuisine-devant" viewBox="0 0 1600 600" preserveAspectRatio="xMidYMax slice" aria-hidden="true">
      <defs>
        <radialGradient id="sauce">{sauce.map((c, i) => <stop key={i} offset={[0, .7, 1][i]} style={{ stopColor: c }} />)}</radialGradient>
        <radialGradient id="four"><stop stopColor="#ff9a3d" stopOpacity=".85" /><stop offset=".5" stopColor="#ff7a2a" stopOpacity=".35" /><stop offset="1" stopColor="#ff7a2a" stopOpacity="0" /></radialGradient>
        <radialGradient id="lueur-feu"><stop stopColor="#ff9434" stopOpacity=".72" /><stop offset=".55" stopColor="#ff6e20" stopOpacity=".28" /><stop offset="1" stopColor="#ff6e20" stopOpacity="0" /></radialGradient>
        <clipPath id="devant"><path d={recipient.devant} /></clipPath>
        <radialGradient id="bouffee"><stop stopColor="#fff6e4" stopOpacity=".75" /><stop offset="1" stopColor="#fff6e4" stopOpacity="0" /></radialGradient>
      </defs>
      <ellipse className="cuisine-four" cx="800" cy="545" rx="330" ry="120" fill="url(#four)" style={{ opacity: ambiance === 'four' ? feu : 0 }} />
      {gaz && <ellipse className="cuisine-four" cx="800" cy="516" rx="185" ry="56" fill="url(#lueur-feu)" style={{ opacity: feu }} />}
      {gaz && <image href={IMAGES.bruleur} x={BRULEUR.x} y={BRULEUR.y} width={BRULEUR.w} height={BRULEUR.h} />}
      {gaz && (
        <g className="cuisine-feu" style={{ transform: `scaleY(${Math.max(0.01, feu)})`, opacity: feu > 0 ? 1 : 0 }}>
          <g className="cuisine-flammes">
            <image href={IMAGES.flammes} x={FLAMMES.x} y={FLAMMES.y} width={FLAMMES.w} height={FLAMMES.h} />
          </g>
        </g>
      )}
      <image href={IMAGES[recipient.img]} x={recipient.x} y={recipient.y} width={recipient.w} height={recipient.h} />
      <ellipse className="cuisine-sauce" cx="800" cy={recipient.sauce.cy} rx={recipient.sauce.rx} ry={recipient.sauce.ry} fill="url(#sauce)" style={{ opacity: remplie ? 0.95 : 0 }} />
      {ingredients.map(({ nom, dedans }, i) => {
        const place = i % PLACES
        return (
          <g key={i} transform={`translate(${635 + place * 66} 321)`}>
            <g className={`cuisine-item ${dedans ? 'dedans' : enAttente(i) ? 'attend' : ''}`}
              style={dedans ? { transform: `translate(${165 - place * 66}px, ${recipient.chute}px) rotate(${place % 2 ? 50 : -50}deg)` } : undefined}>
              <Pose nom={dessin(nom)} />
            </g>
          </g>
        )
      })}
      <image href={IMAGES[recipient.img]} x={recipient.x} y={recipient.y} width={recipient.w} height={recipient.h} clipPath="url(#devant)" />
      <g className="cuisine-vapeur" fill="url(#bouffee)" style={{ opacity: gaz ? vapeur : ambiance === 'four' ? vapeur / 2 : 0 }}>
        {[[752, vapeurY, 46], [808, vapeurY - 6, 60], [856, vapeurY + 2, 48], [776, vapeurY - 4, 56], [834, vapeurY - 2, 54], [796, vapeurY + 2, 50]].map(([x, y, r], i) => (
          <circle key={i} cx={x} cy={y} r={r} style={{ animationDelay: `-${i}s` }} />
        ))}
      </g>
    </svg>
    </>
  )
}
