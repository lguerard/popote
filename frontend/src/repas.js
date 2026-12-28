// Repas complet : quand commencer chaque recette pour tout servir en même temps
// (les mêmes règles que RepasComplet.kt sur Android).

const MINUTE = 60000

/** Durée connue de la recette, en minutes ; 0 si elle n'est pas renseignée. */
export const dureeRecette = (r) => (r?.prep_time || 0) + (r?.cook_time || 0)

export const hhmm = (date) => `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`

/** Prochaine fois qu'il sera cette heure-là : aujourd'hui, ou demain si elle est passée. */
export function prochaine(heure, maintenant) {
  const [h, m] = heure.split(':').map(Number)
  const d = new Date(maintenant)
  d.setHours(h, m, 0, 0)
  if (d <= maintenant) d.setDate(d.getDate() + 1)
  return d
}

/** 12 h 30 ou 20 h 00 si c'est encore possible, sinon dès que tout peut être prêt. */
export function heureProposee(minutes, maintenant) {
  const auPlusTot = new Date(maintenant.getTime() + minutes * MINUTE)
  for (const [h, m] of [[12, 30], [20, 0]]) {
    const d = new Date(maintenant)
    d.setHours(h, m, 0, 0)
    if (d >= auPlusTot) return hhmm(d)
  }
  return hhmm(new Date(Math.ceil(auPlusTot.getTime() / (5 * MINUTE)) * 5 * MINUTE))
}

/**
 * plats : [{ id, minutes }]. Si l'heure voulue est trop proche, tout est décalé
 * au plus tôt possible (`tard`) ; les recettes finissent toujours ensemble.
 */
export function organiser(plats, voulu, maintenant) {
  const auPlusTot = new Date(maintenant.getTime() + Math.max(0, ...plats.map(p => p.minutes)) * MINUTE)
  const tard = auPlusTot > voulu
  const pret = tard ? auPlusTot : voulu
  return {
    pret, tard,
    departs: plats.map(p => ({ ...p, debut: new Date(pret.getTime() - p.minutes * MINUTE) })).sort((a, b) => a.debut - b.debut),
  }
}
