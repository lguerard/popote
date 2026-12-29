import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { getMealPlans, getRecipe, getShoppingItems } from '../api'
import { useAssistant } from '../assistant/Assistant'
import { useAuth } from '../auth'
import { libelleCategorie } from '../i18n'
import { ambiance } from '../ambiance'
import { repasDuJour } from '../repasDuJour'
import { largeurs } from '../accueilBlocs'
import { libelle, premiereEtape } from '../ingredients'
import { avecEchelle } from '../quantites'
import Cuisine, { DessinIngredient } from './Cuisine'
import { contenuAffiche, DELAI_RELECTURE_TRADUCTION } from '../contenuRecette'

// Dates locales au format AAAA-MM-JJ (celles du planning).
const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

/**
 * Haut de l'accueil : le repas prévu aujourd'hui dans la cuisine, bord à
 * bord, puis ses ingrédients, les dîners des 7 prochains jours, les courses
 * et une idée à demander à l'assistant. `outils` : bouton placé sur le décor.
 * Seuls les blocs de `affiches` sont montrés, et leurs données chargées.
 */
export default function Tableau({ affiches, outils, enBas = false }) {
  const { ouvrir, setDraft } = useAssistant()
  const { t, lang } = useAuth()
  const weekday = (d) => d.toLocaleDateString(t('common.locale'), { weekday: 'long' })
  const today = new Date()
  const days = Array.from({ length: 7 }, (_, i) => {
    const d = new Date(today)
    d.setDate(today.getDate() + i)
    return d
  })
  const from = iso(days[0])
  const to = iso(days[6])

  const { data: plans = [], isPending: planEnCours } = useQuery({
    queryKey: ['meal-plans', { from, to }],
    queryFn: () => getMealPlans({ date_from: from, date_to: to }),
    enabled: ['soir', 'semaine', 'assistant'].some(b => affiches.has(b)),
  })
  const { data: shopping } = useQuery({ queryKey: ['shopping-items'], queryFn: getShoppingItems, enabled: affiches.has('courses') })

  // Le prochain repas du jour, ou celui choisi avec les boutons (ou un balayage).
  const { repas, choisi } = repasDuJour(plans.filter(p => p.date === from), today.getHours())
  const [demande, setDemande] = useState(null)
  const cle = (r) => r.plan?.id || 'libre'
  const rang = repas.some(r => cle(r) === demande) ? repas.findIndex(r => cle(r) === demande) : choisi
  const { type, plan } = repas[rang]
  const montrer = (i) => repas[i] && setDemande(cle(repas[i]))
  const doigt = useRef(null)
  // Deux plats au même repas : « Soir 1 », « Soir 2 ».
  const nomCourt = (r, i) => {
    const memes = repas.filter(x => x.type === r.type)
    return t(`tableau.meal.${r.type}`) + (memes.length > 1 ? ` ${repas.slice(0, i + 1).filter(x => x.type === r.type).length}` : '')
  }
  const { data: brute } = useQuery({
    queryKey: ['recipe', plan?.recipe_id],
    queryFn: () => getRecipe(plan.recipe_id),
    enabled: !!plan && affiches.has('soir'),
    refetchInterval: (query) => (query.state.data?.translation_pending ? DELAI_RELECTURE_TRADUCTION : false),
  })
  // Affichage seulement : dans la langue du compte quand elle est traduite.
  const recipe = brute && contenuAffiche(brute)

  // Portions choisies ici, gardées en lançant le mode cuisine ; celles de la
  // recette tant qu'on n'y touche pas.
  const [choix, setChoix] = useState({})
  const base = recipe?.servings > 0 ? recipe.servings : null
  const portions = (choix.id === recipe?.id && choix.portions) || base
  const scale = base ? portions / base : 1
  const changerPortions = (n) => setChoix({ id: recipe.id, portions: Math.min(24, Math.max(1, n)) })

  const items = shopping?.items || []
  const left = items.filter(i => !i.checked).length
  const done = items.length - left
  const firstFree = days.find(d => !plans.some(p => p.date === iso(d) && p.meal_type === 'dîner'))

  const demander = (question) => {
    setDraft(question)
    ouvrir()
  }

  const total = (recipe?.prep_time || 0) + (recipe?.cook_time || 0)

  if (!affiches.size) return null
  const ingredients = recipe?.ingredients || []
  const montres = new Set(affiches)
  if (!ingredients.length) montres.delete('soir')
  const largeur = largeurs(montres)

  // Sur l'étagère : les ingrédients dans l'ordre où la recette s'en sert.
  const rangs = premiereEtape(ingredients, recipe?.steps || []).map(e => (e < 0 ? 999 : e))
  const etagere = ingredients.map((ing, i) => [rangs[i], ing.name]).sort((a, b) => a[0] - b[0])
    .slice(0, 6).map(([, nom]) => ({ nom, dedans: false }))

  return (
    <>
      {affiches.has('soir') && (
        <section
          aria-label={t('tableau.plannedMeal')}
          className={
            enBas
              ? 'relative rounded-3xl overflow-hidden min-h-[420px] sm:min-h-[460px] mb-6 border border-gray-100'
              : `heros ${repas.length > 1 ? 'heros-choix' : ''}`
          }
          onTouchStart={e => { doigt.current = [e.touches[0].clientX, e.touches[0].clientY] }}
          onTouchEnd={e => {
            const dx = e.changedTouches[0].clientX - doigt.current[0], dy = e.changedTouches[0].clientY - doigt.current[1]
            if (Math.abs(dx) > 60 && Math.abs(dx) > 2 * Math.abs(dy)) montrer(rang + (dx < 0 ? 1 : -1))
          }}>
          <Cuisine ambiance={plan && recipe ? ambiance(recipe) : 'feu'} ingredients={etagere} feu={plan ? 0.6 : 0} vapeur={plan ? 0.3 : 0} />
          <div className={`relative z-10 h-full max-w-7xl mx-auto px-4 pb-6 flex flex-col ${enBas ? 'pt-6 min-h-[420px] sm:min-h-[460px]' : 'pt-20 lg:pt-28'}`}>
            <div className="flex items-start justify-between gap-4">
              <div>
                {repas.length > 1 && (
                  <div role="group" aria-label={t('tableau.todaysMeals')} className="flex flex-wrap gap-2 mb-3">
                    {repas.map((r, i) => (
                      <button key={cle(r)} onClick={() => montrer(i)} aria-pressed={i === rang}
                        className={`h-11 px-5 rounded-full font-semibold ${i === rang ? 'bg-ink text-nuit' : 'glass'}`}>
                        {nomCourt(r, i)}
                      </button>
                    ))}
                  </div>
                )}
                <p className="font-semibold text-gray-600">{plan ? t(`tableau.badge.${type}`) : t('tableau.tonight')}</p>
                <h1 className="mt-1 font-display text-4xl font-semibold max-w-[16em] line-clamp-3">
                  {plan ? recipe?.title || plan.recipe_title : planEnCours ? '…' : t('tableau.nothingPlanned')}
                </h1>
                <p className="mt-2 max-w-[40ch] text-gray-600">
                  {plan
                    ? [total > 0 && `${total} min`, portions && t('tableau.servings', { n: portions }), recipe?.category && libelleCategorie(lang, recipe.category)]
                      .filter(Boolean).join(' · ')
                    : !planEnCours && t('tableau.nothingPlannedHint')}
                </p>
              </div>
              {outils}
            </div>
            <div className="mt-auto flex justify-center gap-2">
              {plan ? (
                <>
                  <Link to={avecEchelle(`/recettes/${plan.recipe_id}/cuisine`, scale)} className="btn-cta">
                    <svg viewBox="0 0 24 24" className="w-6 h-6" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z" /></svg>
                    {t('tableau.startCooking')}
                  </Link>
                  <Link to={avecEchelle(`/recettes/${plan.recipe_id}`, scale)} className="btn-verre">{t('tableau.seeRecipe')}</Link>
                </>
              ) : !planEnCours && (
                <>
                  <button onClick={() => demander(t('tableau.askTonight'))} className="btn-cta">{t('tableau.anIdea')}</button>
                  <Link to="/planning" className="btn-verre">{t('tableau.plan')}</Link>
                </>
              )}
            </div>
          </div>
        </section>
      )}

    <div className={`grid grid-cols-1 lg:grid-cols-12 gap-6 mb-12 ${affiches.has('soir') ? 'mt-6' : ''}`}>
      {/* Ingrédients du repas prévu */}
      {montres.has('soir') && <section aria-label={t('tableau.ingredients')} className={`${largeur.soir} panneau`}>
        <div className="flex items-center justify-between gap-4 mb-2">
          <h2 className="text-xl font-semibold">{t('tableau.ingredients')}</h2>
          {(recipe?.thumbnail_url || plan?.recipe_thumbnail) && (
            <img src={recipe?.thumbnail_url || plan?.recipe_thumbnail} alt="" className="w-16 h-16 -my-2 rounded-full object-cover" />
          )}
        </div>
        {base && (
          <div role="group" aria-label={t('tableau.portions')} className="flex items-center justify-between gap-4 mb-2">
            <span className="text-gray-600">{t('tableau.portions')}</span>
            <span className="flex items-center rounded-full bg-white/10">
              <button onClick={() => changerPortions(portions - 1)} disabled={portions <= 1} aria-label={t('tableau.lessServings')}
                className="w-11 h-11 rounded-full text-xl disabled:opacity-30 hover:bg-white/10">−</button>
              <span className="min-w-8 text-center text-xl font-bold" aria-live="polite">{portions}</span>
              <button onClick={() => changerPortions(portions + 1)} disabled={portions >= 24} aria-label={t('tableau.moreServings')}
                className="w-11 h-11 rounded-full text-xl disabled:opacity-30 hover:bg-white/10">+</button>
            </span>
          </div>
        )}
        <ul className="grid sm:grid-cols-2 sm:gap-x-6">
          {ingredients.slice(0, 10).map((ing, i) => (
            <li key={i} className="flex items-center gap-3 min-h-14 border-t border-white/10">
              <DessinIngredient nom={ing.name} />
              <span className="flex-1 font-semibold">{ing.name}</span>
              <span className="text-gray-600 text-right">{libelle({ ...ing, name: '' }, scale)}</span>
            </li>
          ))}
        </ul>
        {ingredients.length > 10 && (
          <Link to={avecEchelle(`/recettes/${plan.recipe_id}`, scale)} className="mt-2 h-11 inline-flex items-center font-semibold text-orange-600 hover:underline">
            {t(ingredients.length - 10 > 1 ? 'tableau.moreMany' : 'tableau.moreOne', { n: ingredients.length - 10 })}
          </Link>
        )}
      </section>}

      {/* Dîners de la semaine */}
      {affiches.has('semaine') && <section aria-label={t('tableau.weekDinners')} className={`${largeur.semaine} panneau flex flex-col gap-2`}>
        <div className="flex items-baseline justify-between gap-3">
          <h2 className="text-xl font-semibold">{t('tableau.weekDinners')}</h2>
          <Link to="/planning" className="h-11 -my-3 inline-flex items-center font-semibold text-orange-600 hover:underline">{t('nav.planning')}</Link>
        </div>
        <ul className="flex flex-col gap-2">
          {days.map(d => {
            const dinner = plans.find(p => p.date === iso(d) && p.meal_type === 'dîner')
            return (
              <li key={iso(d)} className="flex items-center gap-3 min-h-11">
                <span className={`w-12 h-12 flex-shrink-0 grid place-items-center rounded-xl text-sm font-bold ${iso(d) === from ? 'bg-cta text-cta-ink' : 'bg-white/10'}`}>{t(`tableau.day${d.getDay()}`)}</span>
                {dinner ? (
                  <Link to={`/recettes/${dinner.recipe_id}`}
                    className="flex-1 min-w-0 min-h-12 flex items-center font-semibold hover:underline">
                    {dinner.recipe_title || t('tableau.recipe')}
                  </Link>
                ) : (
                  <button onClick={() => demander(t('tableau.askDinnerFor', { day: weekday(d) }))}
                    className="flex-1 min-h-12 flex items-center text-left text-gray-500 hover:text-orange-600">
                    {t('tableau.freeSuggest')}
                  </button>
                )}
              </li>
            )
          })}
        </ul>
      </section>}

      {/* Courses */}
      {affiches.has('courses') && <Link to="/courses" aria-label={t('tableau.shoppingList')} className={`${largeur.bas} panneau flex flex-col gap-3`}>
        <h2 className="text-xl font-semibold">{t('nav.shopping')}</h2>
        <span className="font-display text-4xl font-semibold">
          {items.length === 0 ? t('tableau.emptyList') : left === 0 ? t('tableau.allPicked') : t('tableau.toPick', { n: left })}
        </span>
        {items.length > 0 && (
          <div className="h-2 rounded-full bg-white/10 overflow-hidden" aria-hidden="true">
            <div className="h-full rounded-full bg-green-500" style={{ width: `${Math.round(done / items.length * 100)}%` }} />
          </div>
        )}
        <p className="text-gray-600">
          {items.length > 0 ? t('tableau.inCart', { done, total: items.length }) : t('tableau.addFromPlanning')}
        </p>
      </Link>}

      {/* Frigo */}
      {affiches.has('frigo') && <Link to="/frigo" className={`${largeur.bas} panneau flex flex-col gap-3`}>
        <h2 className="text-xl font-semibold">{t('nav.fridge')}</h2>
        <p className="text-gray-600">{t('tableau.fridgeQuestion')}</p>
        <span className="mt-auto h-11 inline-flex items-center font-semibold text-orange-600">{t('tableau.pickIngredients')}</span>
      </Link>}

      {/* Idée de l'assistant */}
      {affiches.has('assistant') && <section aria-label={t('tableau.assistantIdea')} className={`${largeur.bas} panneau flex flex-col gap-3`}>
        <h2 className="text-xl font-semibold">{t('tableau.idea')}</h2>
        <p className="text-gray-600">
          {firstFree
            ? t('tableau.dayIsFree', { day: iso(firstFree) === from ? t('tableau.tonight') : weekday(firstFree).replace(/^./, c => c.toUpperCase()) })
            : t('tableau.weekFull')}
        </p>
        <button
          onClick={() => demander(firstFree
            ? t('tableau.askDinnerAndPlan', { day: weekday(firstFree) })
            : t('tableau.askWeekShopping'))}
          className="mt-auto self-start h-12 inline-flex items-center rounded-full bg-white/10 px-6 font-semibold hover:bg-white/20 transition-colors">
          {t('tableau.askAssistant')}
        </button>
      </section>}
    </div>
    </>
  )
}
