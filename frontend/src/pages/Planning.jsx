import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import RemplirSemaine from '../components/RemplirSemaine'
import { getMealNutrition, getMealPlans, createMealPlan, deleteMealPlan, getRecipes, generateShoppingItems, getShoppingItems } from '../api'
import { useAuth } from '../auth'
import { libelleCategorie } from '../i18n'
import { contenuAffiche } from '../contenuRecette'

const MEAL_TYPES = [
  { value: 'petit-déjeuner', label: 'planning.meal.breakfast', emoji: '☕' },
  { value: 'déjeuner', label: 'planning.meal.lunch', emoji: '🍽️' },
  { value: 'dîner', label: 'planning.meal.dinner', emoji: '🌙' },
  { value: 'snack', label: 'planning.meal.snack', emoji: '🥨' },
]

function getWeekDates(offset = 0) {
  const now = new Date()
  const day = now.getDay() || 7
  const monday = new Date(now)
  monday.setDate(now.getDate() - day + 1 + offset * 7)
  return Array.from({ length: 7 }, (_, i) => {
    const d = new Date(monday)
    d.setDate(monday.getDate() + i)
    return d
  })
}

// Date locale (et non UTC) : toISOString() décalait d'un jour les soirs
// en France, le repas du lundi tombait dans la case du dimanche.
function fmt(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

export default function Planning() {
  const { t, lang } = useAuth()
  const [weekOffset, setWeekOffset] = useState(0)
  const [picker, setPicker] = useState(null) // {date, meal_type}
  const [search, setSearch] = useState('')
  const qc = useQueryClient()
  const navigate = useNavigate()

  const days = getWeekDates(weekOffset)
  const dateFrom = fmt(days[0])
  const dateTo = fmt(days[6])

  const { data: plans = [] } = useQuery({
    queryKey: ['meal-plans', dateFrom, dateTo],
    queryFn: () => getMealPlans({ date_from: dateFrom, date_to: dateTo }),
  })

  // Sous la clé du planning : relu à chaque repas ajouté ou retiré.
  const { data: bilan } = useQuery({
    queryKey: ['meal-plans', 'nutrition', dateFrom, dateTo],
    queryFn: () => getMealNutrition({ date_from: dateFrom, date_to: dateTo }),
  })
  const valeurs = Object.fromEntries((bilan?.days || []).map(d => [d.date, d]))
  const nombre = (n) => n.toLocaleString(lang)
  const macros = (v) => t('planning.macros', { p: v.proteins, c: v.carbs, f: v.fat })

  // Remplir les jours libres : d'aujourd'hui à dimanche, jamais le passé.
  const [remplir, setRemplir] = useState(false)
  const aujourdhui = fmt(new Date())
  const debut = dateFrom > aujourdhui ? dateFrom : aujourdhui

  const { data: recipes = [] } = useQuery({
    queryKey: ['recipes', { search, limit: 20 }],
    queryFn: () => getRecipes({ search: search || undefined, limit: 20 }),
    enabled: !!picker,
  })

  const addMutation = useMutation({
    mutationFn: createMealPlan,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['meal-plans'] }); setPicker(null); setSearch('') },
  })

  const removeMutation = useMutation({
    mutationFn: deleteMealPlan,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['meal-plans'] }),
  })

  const courses = useMutation({
    mutationFn: async () => {
      const current = await getShoppingItems()
      const replace = !current.items.some(i => !i.checked) || window.confirm(
        t('planning.confirmReplace')
      )
      return generateShoppingItems({ date_from: dateFrom, date_to: dateTo, replace, pantry: 'check' })
    },
    onSuccess: (list) => { qc.setQueryData(['shopping-items'], list); navigate('/courses') },
  })

  const getPlansFor = (date, mealType) =>
    plans.filter(p => p.date === fmt(date) && p.meal_type === mealType)

  return (
    <div>
      <div className="flex items-center justify-between gap-3 mb-6 flex-wrap">
        <h1 className="text-2xl font-bold text-gray-900">{t('planning.title')}</h1>
        <div className="flex items-center gap-2 flex-wrap">
          {debut <= dateTo && (
            <button onClick={() => setRemplir(true)} className="px-3 py-1.5 bg-orange-100 text-orange-700 rounded-lg text-sm hover:bg-orange-200">✨ {t('planning.fill')}</button>
          )}
          <button onClick={() => courses.mutate()} disabled={!plans.length || courses.isPending}
            title={plans.length ? t('planning.shoppingTitle') : t('planning.noMeals')}
            className="px-3 py-1.5 bg-orange-600 text-cta-ink rounded-lg text-sm hover:bg-orange-700 disabled:opacity-40">
            {courses.isPending ? t('modifier.generating') : t('planning.weekShopping')}
          </button>
          <button onClick={() => setWeekOffset(w => w - 1)} className="px-3 py-1.5 bg-white border border-gray-200 rounded-lg hover:border-orange-300">←</button>
          <button onClick={() => setWeekOffset(0)} className="px-3 py-1.5 bg-white border border-gray-200 rounded-lg text-sm hover:border-orange-300">{t('planning.today')}</button>
          <button onClick={() => setWeekOffset(w => w + 1)} className="px-3 py-1.5 bg-white border border-gray-200 rounded-lg hover:border-orange-300">→</button>
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full border-collapse min-w-[700px]">
          <thead>
            <tr>
              <th className="w-20 p-2 text-left text-xs text-gray-400 font-medium">{t('planning.mealHeader')}</th>
              {days.map((d, i) => (
                <th key={i} className={`p-2 text-center text-sm font-semibold ${fmt(d) === fmt(new Date()) ? 'text-orange-600' : 'text-gray-700'}`}>
                  <div>{t(`tableau.day${d.getDay()}`)}</div>
                  <div className={`text-xs font-normal ${fmt(d) === fmt(new Date()) ? 'text-orange-400' : 'text-gray-400'}`}>
                    {d.getDate()}/{d.getMonth() + 1}
                  </div>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {MEAL_TYPES.map(meal => (
              <tr key={meal.value} className="border-t border-gray-100">
                <td className="p-2 text-xs text-gray-500 font-medium whitespace-nowrap">
                  {meal.emoji} {t(meal.label)}
                </td>
                {days.map((d, di) => {
                  const cell = getPlansFor(d, meal.value)
                  return (
                    <td key={di} className="p-1 align-top">
                      <div className="min-h-[60px] space-y-1">
                        {cell.map(plan => (
                          <div key={plan.id} className="group relative bg-orange-50 border border-orange-200 rounded-lg p-1.5 text-xs">
                            {plan.recipe_thumbnail && (
                              <img src={plan.recipe_thumbnail} alt="" className="w-full h-10 object-cover rounded mb-1" />
                            )}
                            <p className="font-medium text-gray-800 line-clamp-2">{plan.recipe_title}</p>
                            <button
                              onClick={() => removeMutation.mutate(plan.id)}
                              title={t('courses.remove')} aria-label={t('courses.remove')}
                              className="absolute top-0 right-0 min-w-8 [@media(hover:hover)]:opacity-0 group-hover:opacity-100 focus:opacity-100 text-red-400 text-xl"
                            >×</button>
                          </div>
                        ))}
                        {cell.length === 2 && cell[0].recipe_id !== cell[1].recipe_id && (
                          <Link to={`/repas?a=${cell[0].recipe_id}&b=${cell[1].recipe_id}`} className="block text-center text-xs text-orange-600 hover:underline py-1">
                            {t('repas.cookTogether')}
                          </Link>
                        )}
                        <button
                          onClick={() => setPicker({ date: fmt(d), meal_type: meal.value })}
                          className="w-full text-center text-gray-300 hover:text-orange-400 hover:bg-orange-50 rounded-lg py-1 text-lg transition-colors"
                        >+</button>
                      </div>
                    </td>
                  )
                })}
              </tr>
            ))}
            {bilan?.days.length > 0 && (
              <tr className="border-t border-gray-100">
                <th scope="row" className="p-2 text-left text-xs text-gray-500 font-medium">🔥 {t('planning.nutrition')}</th>
                {days.map((d, i) => {
                  const v = valeurs[fmt(d)]
                  return (
                    <td key={i} className="p-2 align-top text-center text-xs text-gray-500">
                      {v && v.missing < v.meals && <>
                        <p className="text-sm font-semibold text-gray-800">{nombre(v.calories)} kcal</p>
                        <p>{macros(v)}</p>
                      </>}
                      {v?.missing > 0 && <p className="text-amber-700">{t(v.missing > 1 ? 'planning.missingMany' : 'planning.missingOne', { n: v.missing })}</p>}
                    </td>
                  )
                })}
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {bilan?.days.length > 0 && (
        <p className="mt-4 text-sm text-gray-600">
          {bilan.average && <><strong className="text-gray-900">{t(bilan.average_days > 1 ? 'planning.averageMany' : 'planning.averageOne', { kcal: nombre(bilan.average.calories), n: bilan.average_days })}</strong> · {macros(bilan.average)}. </>}
          {t('planning.nutritionHint')}
        </p>
      )}

      {remplir && (
        <RemplirSemaine dateFrom={debut} dateTo={dateTo} plans={plans} onClose={() => { setRemplir(false); qc.invalidateQueries({ queryKey: ['meal-plans'] }) }}
          onDone={() => { setRemplir(false); qc.invalidateQueries({ queryKey: ['meal-plans'] }) }}
          jour={(date) => { const d = new Date(`${date}T12:00`); return `${t(`tableau.day${d.getDay()}`)} ${d.getDate()}/${d.getMonth() + 1}` }} />
      )}

      {/* Recipe picker modal */}
      {picker && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 p-4">
          <div className="bg-white rounded-2xl w-full max-w-md shadow-xl">
            <div className="flex items-center justify-between p-4 border-b">
              <h3 className="font-semibold">{t('planning.addRecipe')}</h3>
              <button onClick={() => { setPicker(null); setSearch('') }} className="text-gray-400 hover:text-gray-600 text-xl">×</button>
            </div>
            <div className="p-4">
              <input
                autoFocus
                type="search"
                placeholder={t('planning.search')}
                value={search}
                onChange={e => setSearch(e.target.value)}
                className="w-full px-3 py-2 rounded-lg border border-gray-200 mb-3 focus:outline-none focus:ring-2 focus:ring-orange-400 text-sm"
              />
              <div className="space-y-1 max-h-72 overflow-y-auto">
                {recipes.map(r => (
                  <button
                    key={r.id}
                    onClick={() => addMutation.mutate({
                      date: picker.date,
                      meal_type: picker.meal_type,
                      recipe_id: r.id,
                      recipe_title: r.title,
                      recipe_thumbnail: r.thumbnail_url,
                    })}
                    className="w-full flex items-center gap-3 p-2 rounded-lg hover:bg-orange-50 text-left"
                  >
                    {r.thumbnail_url
                      ? <img src={r.thumbnail_url} alt="" className="w-10 h-10 rounded-lg object-cover flex-shrink-0" />
                      : <span className="w-10 h-10 rounded-lg bg-orange-100 flex items-center justify-center text-xl">🍽️</span>
                    }
                    <div className="min-w-0">
                      <p className="text-sm font-medium truncate">{contenuAffiche(r).title}</p>
                      <p className="text-xs text-gray-400">{libelleCategorie(lang, r.category) || ''}</p>
                    </div>
                  </button>
                ))}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
