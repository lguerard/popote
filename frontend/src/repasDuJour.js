// Les repas prévus aujourd'hui, dans l'ordre de la journée, et celui à montrer
// d'abord. Les mêmes règles que RepasDuJour.kt sur Android.

const ORDRE = ['petit-déjeuner', 'déjeuner', 'snack', 'dîner']

/**
 * `plans` : repas planifiés du jour. Un dîner vide (plan null) est ajouté
 * quand aucun n'est prévu : l'accueil propose alors une idée pour ce soir.
 */
export function repasDuJour(plans, heure) {
  const repas = plans.map(plan => ({ type: plan.meal_type, plan }))
  if (!repas.some(r => r.type === 'dîner')) repas.push({ type: 'dîner', plan: null })
  repas.sort((a, b) => ORDRE.indexOf(a.type) - ORDRE.indexOf(b.type))
  const prochain = heure < 10 ? 0 : heure < 14 ? 1 : 3
  const choisi = repas.findIndex(r => r.type !== 'snack' && ORDRE.indexOf(r.type) >= prochain)
  return { repas, choisi: Math.max(0, choisi) }
}
