import { useEffect } from 'react'
import { dessin } from '../ingredients'

// Dessins des ingrédients : 52 px de large, posés sur la ligne y = 44.
const DESSINS = {
  oignon: <><path fill="#c98a4b" d="M4 34C-4 14 22 12 26 0c4 12 30 14 22 34-6 14-38 14-44 0z" /><path fill="none" stroke="#8d5524" strokeWidth="2" d="M26 4c-10 12-12 26-8 40M26 4c10 12 12 26 8 40" /></>,
  ail: <><path fill="#f3ead8" d="M6 34C2 18 22 18 26 2c4 16 24 16 20 32-4 12-36 12-40 0z" /><path fill="none" stroke="#c9b48e" strokeWidth="2" d="M26 8v34M26 12c-8 8-10 20-8 30M26 12c8 8 10 20 8 30" /></>,
  epice: <><path fill="#e8a12c" d="M8 12h36v32H8z" /><path fill="#fff" opacity=".35" d="M8 4h8v40H8z" /><path fill="#7a4a24" d="M6-4h40V6H6z" /></>,
  conserve: <><path fill="#d8dfe0" d="M4-8h44v52H4z" /><path fill="#d9622f" d="M4 2h44v30H4z" /><circle cx="26" cy="17" r="9" fill="#f6dca6" /></>,
  feuille: <><path fill="#3f9b56" d="M26 44C2 38-2 16 10 6c2 10 10 12 12 20C20 10 24 2 30-6c6 10 6 20 2 32 4-8 8-10 16-12 2 14-6 28-22 30z" /><path stroke="#1f5e33" strokeWidth="2" d="M26 42L29 4" /></>,
  tomate: <><circle cx="26" cy="24" r="20" fill="#d8432e" /><ellipse cx="19" cy="17" rx="6" ry="4" fill="#fff" opacity=".3" /><path fill="#3f8a4a" d="M26 10l-13-4 9-2 3-8 4 8 10 1z" /></>,
  carotte: <><path fill="#ef8330" d="M26 44C16 34 12 20 14 6h24c2 14-2 28-12 38z" /><path fill="none" stroke="#c45e17" strokeWidth="2" d="M15 16h10M28 24h8M20 32h8" /><path fill="#4b9a4f" d="M24 6C12-2 12-10 14-14c6 4 9 8 12 14 0-8 2-12 6-16 2 6 0 12-4 22z" /></>,
  patate: <><path fill="#c79a5b" d="M4 28C2 12 16 4 30 6c14 2 20 14 18 24-2 12-14 14-24 14C12 44 5 40 4 28z" /><path fill="#9a7139" d="M16 18h4v3h-4zM32 16h3v3h-3zM26 30h4v3h-4zM12 30h3v3h-3zM38 28h3v3h-3z" /></>,
  citron: <><ellipse cx="26" cy="26" rx="24" ry="18" fill="#f4cf3a" /><path fill="#e0b41f" d="M0 26l6-6v12zM52 26l-6-6v12z" /><ellipse cx="19" cy="19" rx="7" ry="4" fill="#fff" opacity=".4" /></>,
  champignon: <><path fill="#efe3cd" d="M17 20h18l3 24H14z" /><path fill="#a9764a" d="M0 24C0 6 14-4 26-4S52 6 52 24z" /><path fill="#fff" opacity=".25" d="M8 14C12 4 20 0 26 0c-6 4-10 8-12 16z" /></>,
  viande: <><path fill="#c8513f" d="M2 30C0 14 14 4 30 6c16 2 22 14 19 24-3 12-16 14-27 14S4 40 2 30z" /><path fill="#f2c9b8" d="M9 30c0-10 8-17 20-15-8 3-12 10-12 18-4 2-8 1-8-3z" /><circle cx="35" cy="24" r="6" fill="#f7ead8" /></>,
  poisson: <><path fill="#6fa6b8" d="M0 28C10 12 28 10 40 24l12-12v32L40 32C28 46 10 44 0 28z" /><circle cx="11" cy="26" r="3" fill="#10201c" /><path fill="none" stroke="#3f7688" strokeWidth="2" d="M20 18c4 6 4 14 0 20" /></>,
  oeuf: <><path fill="#f6e4cb" d="M26-2c12 0 20 18 20 28S38 44 26 44 6 36 6 26 14-2 26-2z" /><ellipse cx="19" cy="16" rx="5" ry="8" fill="#fff" opacity=".6" /></>,
  beurre: <><path fill="#f5d96a" d="M4 20h44v24H4z" /><path fill="#fbeaa0" d="M4 20l8-8h44l-8 8z" /><path fill="#d9b83f" d="M48 20l8-8v24l-8 8z" /></>,
  fromage: <><path fill="#f0b83c" d="M0 24h52v20H0z" /><path fill="#f8d271" d="M0 24L38 4c8 2 14 10 14 20z" /><circle cx="14" cy="34" r="4" fill="#d1952a" /><circle cx="34" cy="37" r="5" fill="#d1952a" /></>,
  lait: <><path fill="#eef3f0" d="M10 8h32v36H10z" /><path fill="#cfdcd6" d="M10 8l8-16h16l8 16z" /><path fill="#4b93b8" d="M10 20h32v12H10z" /></>,
  huile: <><path fill="#b9a02c" d="M12 12h28v32H12z" /><path fill="#d9c14c" d="M20-8h12v14c0 4 8 2 8 8H12c0-6 8-4 8-8z" /><path fill="#7a4a24" d="M19-16h14v10H19z" /><path fill="#f6edd2" d="M16 22h20v14H16z" /></>,
  sac: <><path fill="#e6d8b8" d="M6 2l4-10h32l4 10-3 42H9z" /><path fill="#cbb98f" d="M6 2h40v6H6z" /><path fill="#a4683a" d="M16 18h20v14H16z" /></>,
  bocal: <><path fill="#d9ece4" opacity=".55" d="M6 4h40v36a4 4 0 0 1-4 4H10a4 4 0 0 1-4-4z" /><path fill="#b9624a" d="M8 16h36v24a3 3 0 0 1-3 3H11a3 3 0 0 1-3-3z" /><path fill="#8a5630" d="M4-6h44V6H4z" /></>,
}

/** Petit dessin d'un ingrédient, pour les listes. */
export function DessinIngredient({ nom, className = 'w-10 h-10' }) {
  return (
    <svg viewBox="-4 -16 60 64" className={`${className} flex-shrink-0`} aria-hidden="true">{DESSINS[dessin(nom)]}</svg>
  )
}

// Du soir calme (0) à la cuisine chaude du service (1).
const LUMIERES = [
  ['#0b2b25', '#1d5a49', '#ffcf86', '#0c2a24'], ['#10302a', '#276049', '#ffc476', '#112c22'],
  ['#1b3426', '#3b6643', '#ffb862', '#1a2d1e'], ['#2c3520', '#5a6a3a', '#ffaa50', '#262c18'],
  ['#33331c', '#6f6c36', '#ffb45c', '#2b2a15'], ['#3a2f18', '#8a6a34', '#ffd089', '#2f2412'],
]
const melange = (a, b, f) => '#' + [1, 3, 5].map((i) => {
  const x = parseInt(a.slice(i, i + 2), 16)
  const y = parseInt(b.slice(i, i + 2), 16)
  return Math.round(x + (y - x) * f).toString(16).padStart(2, '0')
}).join('')

const PLACES = 6

/**
 * Le décor : mur carrelé, étagère et casserole. `ingredients` : { nom, dedans }
 * dans l'ordre où ils servent ; ils tombent dans la casserole quand `dedans`
 * passe à vrai. Au-delà de six, les suivants arrivent quand l'étagère est vide.
 */
export default function Cuisine({ ingredients = [], feu = 0.4, vapeur = 0.15, lumiere = 0 }) {
  useEffect(() => {
    const pos = Math.min(LUMIERES.length - 1.001, Math.max(0, lumiere) * (LUMIERES.length - 1))
    const i = Math.floor(pos)
    const racine = document.documentElement.style
    const noms = ['--s1', '--s2', '--s3', '--w']
    noms.forEach((nom, j) => racine.setProperty(nom, melange(LUMIERES[i][j], LUMIERES[i + 1][j], pos - i)))
    return () => noms.forEach(nom => racine.removeProperty(nom))
  }, [lumiere])

  const vague = (i) => Math.floor(i / PLACES)
  const enAttente = (i) => ingredients.slice(0, vague(i) * PLACES).some(x => !x.dedans)

  return (
    <svg className="cuisine" viewBox="0 0 1600 600" preserveAspectRatio="xMidYMax slice" aria-hidden="true">
      <defs>
        <pattern id="carreaux" width="80" height="40" patternUnits="userSpaceOnUse">
          <path fill="var(--s2)" d="M0 0h80v40H0z" />
          <path fill="var(--s1)" opacity=".55" d="M0 18h80v2H0zM0 38h80v2H0zM0 0h2v18H0zM40 20h2v18h-2z" />
          <path fill="#fff" opacity=".1" d="M4 2h34v2H4zM42 2h36v2H42zM4 22h34v2H4zM44 22h34v2H44z" />
        </pattern>
        <linearGradient id="ombre" x2="0" y2="1"><stop stopColor="var(--s1)" /><stop offset=".08" stopColor="var(--s1)" /><stop offset=".45" stopColor="var(--s1)" stopOpacity=".5" /><stop offset="1" stopColor="var(--s1)" stopOpacity="0" /></linearGradient>
        <radialGradient id="lueur"><stop stopColor="var(--s3)" stopOpacity=".85" /><stop offset="1" stopColor="var(--s3)" stopOpacity="0" /></radialGradient>
        <linearGradient id="cuivre" x2="1"><stop stopColor="#7a3415" /><stop offset=".18" stopColor="#e08a4e" /><stop offset=".3" stopColor="#ffd0a0" /><stop offset=".46" stopColor="#d9773a" /><stop offset="1" stopColor="#6d2c10" /></linearGradient>
        <linearGradient id="flamme" x2="0" y2="1"><stop stopColor="#ffb84d" /><stop offset=".6" stopColor="#ff7a2a" /><stop offset="1" stopColor="#4aa8ff" /></linearGradient>
        <radialGradient id="bouffee"><stop stopColor="#fff6e4" stopOpacity=".75" /><stop offset="1" stopColor="#fff6e4" stopOpacity="0" /></radialGradient>
      </defs>
      <path fill="url(#carreaux)" d="M0 0H1600V540H0z" /><path fill="url(#ombre)" d="M0 0H1600V540H0z" />
      <ellipse cx="800" cy="440" rx="460" ry="260" fill="url(#lueur)" />
      <path fill="#3a2114" d="M0 340H1600v14H0z" /><path fill="#8a5630" d="M0 334H1600v8H0z" /><path fill="#000" opacity=".25" d="M0 354H1600v14H0z" />
      <g opacity=".95">
        <path fill="#b9512c" d="M300 270h64v64h-64z" /><path fill="#2f7a52" d="M332 272c-40-10-44-50-20-60 4 20 14 30 20 60zM334 272c40-14 40-50 18-64-6 24-14 34-18 64z" />
        <path fill="#e9dcc0" d="M410 254h50v80h-50zM470 270h40v64h-40z" /><path fill="#a4683a" d="M406 246h58v10h-58zM466 262h48v10h-48z" />
        <path fill="#d9c7a2" d="M1090 294h120c0 26-20 40-60 40s-60-14-60-40z" /><path fill="#8b3f63" d="M1250 334l6-90h34l6 90z" />
        <path fill="#e9dcc0" d="M1320 250h54v84h-54z" /><path fill="#a4683a" d="M1316 242h62v10h-62z" />
      </g>
      <path fill="var(--w)" d="M0 528H1600V620H0z" /><path fill="#fff" opacity=".12" d="M0 526H1600v4H0z" />
      <g className="cuisine-feu" fill="url(#flamme)" style={{ transform: `scaleY(${feu})` }}>
        <path d="M716 548c-8-20 8-26 8-40 14 14 16 28 8 40zM752 548c-10-24 8-30 8-48 16 18 20 34 10 48zM790 548c-10-26 10-34 10-52 16 20 20 38 10 52zM830 548c-10-24 8-30 8-48 16 18 20 34 10 48zM868 548c-8-20 8-26 8-40 14 14 16 28 8 40z" />
      </g>
      <path fill="#0a1512" d="M690 512h220v8H690zM704 520h10v28h-10zM886 520h10v28h-10z" />
      <ellipse cx="800" cy="402" rx="112" ry="16" fill="#4a1d0b" />
      {ingredients.map(({ nom, dedans }, i) => {
        const place = i % PLACES
        return (
          <g key={i} transform={`translate(${608 + place * 66} 290)`}>
            <g className={`cuisine-item ${dedans ? 'dedans' : enAttente(i) ? 'attend' : ''}`}
              style={dedans ? { transform: `translate(${166 - place * 66}px, 170px) rotate(${place % 2 ? 50 : -50}deg)` } : undefined}>
              {DESSINS[dessin(nom)]}
            </g>
          </g>
        )
      })}
      <path fill="none" stroke="#5b2a14" strokeWidth="12" strokeLinecap="round" d="M690 430h-30M910 430h30" />
      <path fill="url(#cuivre)" d="M688 402c0 9 50 16 112 16s112-7 112-16v84c0 18-14 28-34 28H722c-20 0-34-10-34-28z" />
      <path fill="none" stroke="#ffd9b0" strokeWidth="4" opacity=".8" d="M688 402c0 9 50 16 112 16s112-7 112-16" />
      <g className="cuisine-vapeur" fill="url(#bouffee)" style={{ opacity: vapeur }}>
        {[[752, 390, 46], [808, 384, 60], [856, 392, 48], [776, 386, 56], [834, 388, 54], [796, 392, 50]].map(([x, y, r], i) => (
          <circle key={i} cx={x} cy={y} r={r} style={{ animationDelay: `-${i}s` }} />
        ))}
      </g>
    </svg>
  )
}
