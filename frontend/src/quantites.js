// Quantités et nombre de portions (les mêmes règles que Quantities.kt sur Android).

export function parseFraction(str) {
  if (!str) return null
  const frac = str.match(/^(\d+)\s*\/\s*(\d+)$/)
  if (frac) return +frac[1] / +frac[2]
  const mixed = str.match(/^(\d+)\s+(\d+)\s*\/\s*(\d+)$/)
  if (mixed) return +mixed[1] + +mixed[2] / +mixed[3]
  const n = parseFloat(str.replace(',', '.'))
  return isNaN(n) ? null : n
}

export function formatQty(num) {
  if (num === null || isNaN(num)) return null
  // « 416 2/3 g » ne se pèse pas : arrondi à l'unité, ou au demi pour 10-50.
  if (num >= 50) return String(Math.round(num))
  if (num >= 10) return String(Math.round(num * 2) / 2)
  const whole = Math.floor(num), frac = num - whole
  if (frac < 0.04) return whole > 0 ? String(whole) : null
  for (const [n, d] of [[1,4],[1,3],[1,2],[2,3],[3,4]]) {
    if (Math.abs(frac - n/d) < 0.06) return whole > 0 ? `${whole} ${n}/${d}` : `${n}/${d}`
  }
  const r = Math.round(num * 10) / 10
  return r % 1 === 0 ? String(Math.round(r)) : String(r)
}

export const formatScale = (s) => `×${String(Math.round(s * 100) / 100).replace('.', ',')}`

/** Quantité multipliée par `scale` ; texte libre (« une pincée ») inchangé. */
export function scaleQty(q, scale) {
  if (scale === 1) return q
  const n = parseFraction(q)
  return n === null ? q : (formatQty(n * scale) ?? q)
}

// ?x=1.5 : portions choisies sur l'accueil ou la fiche, gardées jusqu'en cuisine.
export const lireEchelle = (params) => {
  const x = parseFloat(params.get('x'))
  return x > 0 && x <= 100 ? x : 1
}
export const avecEchelle = (chemin, scale) => (scale === 1 ? chemin : `${chemin}?x=${Math.round(scale * 1e4) / 1e4}`)
