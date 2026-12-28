import { useEffect } from 'react'
import { couleursSauce, teinte } from '../ambiance'
import { dessin } from '../ingredients'

// Images du décor (src/img) : cuisine, casserole, et une par ingrédient.
const IMAGES = Object.fromEntries(Object.entries(import.meta.glob('../img/*.webp', { eager: true, import: 'default', query: '?url' }))
  .map(([chemin, url]) => [chemin.slice(7, -5), url]))

// Hauteur sur l'étagère, quand elle n'est pas de 58 : un œuf est plus petit
// qu'une bouteille.
const HAUTEURS = { oeuf: 42, ail: 52, citron: 46, champignon: 46, patate: 46, tomate: 50, beurre: 38, poisson: 32, viande: 46, fromage: 46, huile: 74, lait: 74, sac: 66, bocal: 62, courgette: 62, avocat: 46, pain: 48, pates: 66, chocolat: 44, fruit: 46 }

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

// Ce qui reste sur l'étagère, de part et d'autre (écrans larges).
const DECOR = [['huile', 290], ['bocal', 352], ['citron', 420], ['patate', 484], ['lait', 1110], ['sac', 1176], ['poivron', 1246], ['champignon', 1312], ['oeuf', 1366]]

/**
 * Le décor : mur carrelé, étagère et casserole en cuivre. `ingredients` : { nom, dedans }
 * dans l'ordre où ils servent ; ils tombent dans la casserole quand `dedans`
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
  const dedans = ingredients.filter(x => x.dedans).map(x => x.nom)
  const sauce = couleursSauce(dedans)
  // Une salade ne baigne pas dans la sauce ; une crème ou une mousse, si.
  const remplie = dedans.length > 0 && (ambiance !== 'froid' || ['creme', 'chocolat'].includes(teinte(dedans)))
  const vague = (i) => Math.floor(i / PLACES)
  const enAttente = (i) => ingredients.slice(0, vague(i) * PLACES).some(x => !x.dedans)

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
        <clipPath id="devant"><path d="M640 396h61a99 37 0 0 0 198 0h61v140H640z" /></clipPath>
        <linearGradient id="flamme" x2="0" y2="1"><stop stopColor="#ffb84d" /><stop offset=".6" stopColor="#ff7a2a" /><stop offset="1" stopColor="#4aa8ff" /></linearGradient>
        <radialGradient id="bouffee"><stop stopColor="#fff6e4" stopOpacity=".75" /><stop offset="1" stopColor="#fff6e4" stopOpacity="0" /></radialGradient>
      </defs>
      <ellipse className="cuisine-four" cx="800" cy="545" rx="330" ry="120" fill="url(#four)" style={{ opacity: ambiance === 'four' ? feu : 0 }} />
      {gaz && <g className="cuisine-feu" fill="url(#flamme)" style={{ transform: `scaleY(${feu})` }}>
        <path d="M716 548c-8-20 8-26 8-40 14 14 16 28 8 40zM752 548c-10-24 8-30 8-48 16 18 20 34 10 48zM790 548c-10-26 10-34 10-52 16 20 20 38 10 52zM830 548c-10-24 8-30 8-48 16 18 20 34 10 48zM868 548c-8-20 8-26 8-40 14 14 16 28 8 40z" />
      </g>}
      {gaz && <path fill="none" stroke="#14110f" strokeWidth="7" strokeLinecap="round" strokeLinejoin="round" d="M694 515h212M708 516v30M892 516v30" />}
      {/* Sans brûleur, la casserole est posée sur le plan de travail. */}
      <g transform={gaz ? undefined : 'translate(0 30)'}>
      <image href={IMAGES.casserole} x="669" y="356" width="262" height="160" />
      <ellipse className="cuisine-sauce" cx="800" cy="402" rx="90" ry="28" fill="url(#sauce)" style={{ opacity: remplie ? 0.95 : 0 }} />
      </g>
      {ingredients.map(({ nom, dedans }, i) => {
        const place = i % PLACES
        return (
          <g key={i} transform={`translate(${635 + place * 66} 321)`}>
            <g className={`cuisine-item ${dedans ? 'dedans' : enAttente(i) ? 'attend' : ''}`}
              style={dedans ? { transform: `translate(${165 - place * 66}px, 130px) rotate(${place % 2 ? 50 : -50}deg)` } : undefined}>
              <Pose nom={dessin(nom)} />
            </g>
          </g>
        )
      })}
      <image href={IMAGES.casserole} x="669" y="356" width="262" height="160" clipPath="url(#devant)" transform={gaz ? undefined : 'translate(0 30)'} />
      <g className="cuisine-vapeur" fill="url(#bouffee)" style={{ opacity: gaz ? vapeur : ambiance === 'four' ? vapeur / 2 : 0 }}>
        {[[752, 390, 46], [808, 384, 60], [856, 392, 48], [776, 386, 56], [834, 388, 54], [796, 392, 50]].map(([x, y, r], i) => (
          <circle key={i} cx={x} cy={y} r={r} style={{ animationDelay: `-${i}s` }} />
        ))}
      </g>
    </svg>
    </>
  )
}
