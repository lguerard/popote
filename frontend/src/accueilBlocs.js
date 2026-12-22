// Blocs au-dessus des recettes sur l'accueil, masquables un par un. Rangé
// dans le navigateur et non sur le compte, comme dans l'appli Android : on
// peut vouloir le tableau de bord sur l'ordinateur et pas sur le téléphone.
const CLE = 'popote.accueil.masques'

export const BLOCS = ['soir', 'semaine', 'courses', 'frigo', 'assistant']

/** Ensemble des blocs affichés ; tous par défaut. */
export function lireBlocs() {
  try {
    const masques = JSON.parse(localStorage.getItem(CLE) || '[]')
    return new Set(BLOCS.filter(b => !masques.includes(b)))
  } catch {
    return new Set(BLOCS)
  }
}

export function enregistrerBlocs(affiches) {
  // On retient les masqués : un bloc ajouté plus tard s'affichera d'office.
  try { localStorage.setItem(CLE, JSON.stringify(BLOCS.filter(b => !affiches.has(b)))) } catch { /* mode privé */ }
}

export function basculerBloc(affiches, bloc) {
  const suivant = new Set(affiches)
  if (!suivant.delete(bloc)) suivant.add(bloc)
  return suivant
}

/** Largeur de chaque bloc sur grand écran : une rangée incomplète s'étale. */
export function largeurs(affiches) {
  const deux = affiches.has('soir') && affiches.has('semaine')
  const bas = ['courses', 'frigo', 'assistant'].filter(b => affiches.has(b)).length
  return {
    soir: deux ? 'lg:col-span-7' : 'lg:col-span-12',
    semaine: deux ? 'lg:col-span-5' : 'lg:col-span-12',
    bas: { 1: 'lg:col-span-12', 2: 'lg:col-span-6' }[bas] || 'lg:col-span-4',
  }
}
