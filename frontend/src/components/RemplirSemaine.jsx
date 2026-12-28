import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { createMealPlan, suggestMeals } from '../api'
import { useAuth } from '../auth'

const DUREES = [30, 45, 60]
const REPAS = [['déjeuner', 'planning.meal.lunch'], ['dîner', 'planning.meal.dinner']]
const cle = (p) => `${p.date} ${p.meal_type}`

/**
 * « Remplir les jours libres » : des critères, des propositions qu'on peut
 * changer ou retirer, puis l'ajout au planning. Rien n'est enregistré avant.
 */
export default function RemplirSemaine({ dateFrom, dateTo, plans = [], jour, onClose, onDone }) {
  const { t } = useAuth()
  const [duree, setDuree] = useState(45)
  const [jamais, setJamais] = useState(false)
  const [repas, setRepas] = useState(['dîner'])
  const [idees, setIdees] = useState(null)
  const [vues, setVues] = useState([]) // recettes déjà proposées
  const [rien, setRien] = useState(null) // repas sans autre idée

  const criteres = { max_weekday_minutes: duree || null, never_cooked: jamais }
  const noter = (liste) => setVues(v => [...v, ...liste.map(i => i.recipe_id)])
  const chercher = useMutation({
    mutationFn: () => suggestMeals({ ...criteres, date_from: dateFrom, date_to: dateTo, meal_types: repas }),
    onSuccess: (liste) => { setIdees(liste); setVues([]); noter(liste); setRien(null) },
  })
  const autre = useMutation({
    mutationFn: (idee) => suggestMeals({ ...criteres, date_from: idee.date, date_to: idee.date, meal_types: [idee.meal_type], exclude: vues }),
    onSuccess: ([nouvelle], ancienne) => {
      if (!nouvelle) return setRien(cle(ancienne))
      noter([nouvelle])
      setIdees(l => l.map(i => (cle(i) === cle(ancienne) ? nouvelle : i)))
    },
  })
  const ajouter = useMutation({
    // Un par un : ceux déjà ajoutés quittent la liste, un échec se reprend.
    mutationFn: async () => {
      for (const i of idees) {
        await createMealPlan({ date: i.date, meal_type: i.meal_type, recipe_id: i.recipe_id, recipe_title: i.recipe_title, recipe_thumbnail: i.recipe_thumbnail })
        setIdees(l => l.filter(x => cle(x) !== cle(i)))
      }
    },
    onSuccess: onDone,
  })
  // Reste-t-il un repas libre ? Sinon, ce n'est pas la faute des critères.
  const libre = (() => {
    const pris = new Set(plans.map(cle))
    for (let d = new Date(`${dateFrom}T12:00`); d <= new Date(`${dateTo}T12:00`); d.setDate(d.getDate() + 1)) {
      const date = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
      if (repas.some(meal_type => !pris.has(cle({ date, meal_type })))) return true
    }
    return false
  })()
  const occupe = chercher.isPending || autre.isPending || ajouter.isPending
  const erreur = chercher.isError || autre.isError || ajouter.isError

  return (
    <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 p-4">
      <div role="dialog" aria-modal="true" aria-label={t('planning.fill')} className="bg-white rounded-2xl w-full max-w-lg max-h-[85vh] flex flex-col shadow-xl">
        <div className="flex items-center justify-between p-4 border-b border-gray-100">
          <h3 className="font-semibold text-lg">✨ {t('planning.fill')}</h3>
          <button onClick={onClose} aria-label={t('planning.close')} className="w-11 h-11 text-gray-400 hover:text-gray-600 text-xl">×</button>
        </div>
        <div className="p-4 overflow-y-auto">
          {!idees ? (
            <div className="space-y-5">
              <fieldset>
                <legend className="text-sm text-gray-600 mb-2">{t('planning.which')}</legend>
                <div className="flex gap-2">
                  {REPAS.map(([type, nom]) => (
                    <button key={type} aria-pressed={repas.includes(type)}
                      onClick={() => setRepas(r => (r.includes(type) ? r.filter(x => x !== type) : [...r, type]))}
                      className={`h-11 px-5 rounded-full font-semibold ${repas.includes(type) ? 'bg-ink text-nuit' : 'bg-gray-100'}`}>{t(nom)}</button>
                  ))}
                </div>
              </fieldset>
              <fieldset>
                <legend className="text-sm text-gray-600 mb-2">{t('planning.weekdayTime')}</legend>
                <div className="flex flex-wrap gap-2">
                  {[...DUREES, 0].map(d => (
                    <button key={d} aria-pressed={duree === d} onClick={() => setDuree(d)}
                      className={`h-11 px-4 rounded-full font-semibold ${duree === d ? 'bg-ink text-nuit' : 'bg-gray-100'}`}>{d ? `${d} min` : t('planning.noLimit')}</button>
                  ))}
                </div>
              </fieldset>
              <label className="flex items-center gap-3 min-h-11">
                <input type="checkbox" checked={jamais} onChange={e => setJamais(e.target.checked)} className="w-5 h-5 accent-orange-600" />
                {t('planning.neverCooked')}
              </label>
              <p className="text-sm text-gray-500">{t('planning.fillHint')}</p>
            </div>
          ) : idees.length === 0 ? <p className="text-gray-600">{t(libre ? 'planning.noIdea' : 'planning.noFree')}</p> : (
            <ul className="divide-y divide-gray-100">
              {idees.map(i => (
                <li key={cle(i)} className="py-3">
                  <p className="text-sm text-orange-600 font-semibold">{jour(i.date)} · {t(REPAS.find(r => r[0] === i.meal_type)[1])}</p>
                  <p className="font-semibold">{i.display_title}</p>
                  <p className="text-sm text-gray-600">
                    {[i.total_time && `${i.total_time} min`, i.uses_soon.length && `⏳ ${t('frigo.usesUp', { list: i.uses_soon.join(', ') })}`,
                      i.shares.length && t('planning.shares', { list: i.shares.join(', ') }), i.never_cooked && t('planning.new')].filter(Boolean).join(' · ')}
                  </p>
                  <div className="flex gap-2 mt-1">
                    <button onClick={() => autre.mutate(i)} disabled={occupe || rien === cle(i)} className="h-11 px-3 -ml-3 text-sm font-semibold text-orange-600 disabled:text-gray-400">
                      {rien === cle(i) ? t('planning.noOther') : t('planning.other')}
                    </button>
                    <button onClick={() => setIdees(l => l.filter(x => x !== i))} disabled={occupe} className="h-11 px-3 text-sm text-gray-500">{t('planning.leaveFree')}</button>
                  </div>
                </li>
              ))}
            </ul>
          )}
          {erreur && <p className="text-sm text-red-600 mt-3">{t('planning.fillError')}</p>}
        </div>
        <div className="flex gap-2 p-4 border-t border-gray-100">
          {idees && <button onClick={() => setIdees(null)} disabled={occupe} className="h-12 px-4 rounded-xl bg-gray-100">{t('planning.back')}</button>}
          {(!idees || idees.length > 0) && (
            <button onClick={() => (idees ? ajouter : chercher).mutate()} disabled={occupe || !repas.length}
              className="flex-1 h-12 bg-orange-600 text-cta-ink font-semibold rounded-xl disabled:opacity-50">
              {idees ? t(idees.length > 1 ? 'planning.addMany' : 'planning.addOne', { n: idees.length }) : t('planning.propose')}
            </button>
          )}
        </div>
      </div>
    </div>
  )
}
