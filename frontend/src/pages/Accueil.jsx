import { useState, useRef, useMemo } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { getRecipes } from '../api'
import CarteRecette from '../components/CarteRecette'
import PersonnaliserAccueil from '../components/PersonnaliserAccueil'
import Tableau from '../components/Tableau'
import { basculerBloc, enregistrerBlocs, lireBlocs } from '../accueilBlocs'
import { useAuth } from '../auth'
import { contenuAffiche } from '../contenuRecette'

const CATEGORIES = [
  { value: 'favoris', label: 'accueil.cat.favorites', emoji: '❤️' },
  { value: null, label: 'accueil.all', emoji: '🍽️' },
  { value: 'petit-déjeuner', label: 'accueil.cat.breakfast', emoji: '☕' },
  { value: 'entrée', label: 'accueil.cat.starter', emoji: '🥗' },
  { value: 'plat', label: 'accueil.cat.main', emoji: '🍲' },
  { value: 'dessert', label: 'accueil.cat.dessert', emoji: '🍰' },
  { value: 'snack', label: 'accueil.cat.snack', emoji: '🥨' },
  { value: 'soupe', label: 'accueil.cat.soup', emoji: '🍜' },
  { value: 'apéritif', label: 'accueil.cat.aperitif', emoji: '🥂' },
  { value: 'boisson', label: 'accueil.cat.drink', emoji: '🥤' },
  { value: 'sauce', label: 'accueil.cat.sauce', emoji: '🫙' },
]

const TIME_FILTERS = [
  { value: null, label: 'accueil.all' },
  { value: 30, label: 'accueil.time.30' },
  { value: 60, label: 'accueil.time.60' },
]

const SOURCE_FILTERS = [
  { value: null, label: 'accueil.all', emoji: '🌐' },
  { value: 'video', label: 'accueil.source.video', emoji: '🎬' },
  { value: 'web', label: 'accueil.source.web', emoji: '🌐' },
  { value: 'text', label: 'accueil.source.text', emoji: '📝' },
  { value: 'manual', label: 'accueil.source.manual', emoji: '✏️' },
]

const HISTORY_FILTERS = [
  { value: null, label: 'accueil.history.all' },
  { value: 'never_cooked', label: 'accueil.history.neverCooked' },
  { value: 'cook_again', label: 'accueil.history.cookAgain' },
  { value: 'shared', label: 'accueil.history.shared' },
]

const SORTS = [
  { value: 'recent', label: 'accueil.sort.recent' },
  { value: 'rating', label: 'accueil.sort.rating' },
  { value: 'last_cooked', label: 'accueil.sort.lastCooked' },
  { value: 'most_cooked', label: 'accueil.sort.mostCooked' },
  { value: 'title', label: 'accueil.sort.title' },
]

export default function Accueil() {
  const { t } = useAuth()
  const [search, setSearch] = useState('')
  const [debouncedSearch, setDebouncedSearch] = useState('')
  const [category, setCategory] = useState(null)
  const [maxTime, setMaxTime] = useState(null)
  const [sourceType, setSourceType] = useState(null)
  const [history, setHistory] = useState(null)
  const [sort, setSort] = useState('recent')
  const timerRef = useRef(null)
  const [blocs, setBlocs] = useState(lireBlocs)
  const basculer = (bloc) => {
    const suivant = basculerBloc(blocs, bloc)
    enregistrerBlocs(suivant)
    setBlocs(suivant)
  }
  // Le tag vit dans l'URL (/?tag=végétarien), pas dans un useState : c'est
  // par là qu'arrivent les clics sur un tag d'une fiche, et le bouton
  // Retour du navigateur le retire ou le remet comme on s'y attend.
  const [params, setParams] = useSearchParams()
  const tag = params.get('tag') || null
  const clearTag = () => setParams((prev) => {
    const next = new URLSearchParams(prev)
    next.delete('tag')
    return next
  }, { replace: true })

  const filters = {
    ...(debouncedSearch && { search: debouncedSearch }),
    ...(tag && { tag }),
    ...(category === 'favoris' ? { favorites_only: true } : category ? { category } : {}),
    ...(maxTime && { max_time: maxTime }),
    ...(sourceType && { source_type: sourceType }),
    ...(history && { [history]: true }),
    ...(sort !== 'recent' && { sort }),
    limit: 1000,
  }

  const { data: recipes = [], isLoading } = useQuery({
    queryKey: ['recipes', filters],
    queryFn: () => getRecipes(filters),
  })

  const handleSearch = (val) => {
    setSearch(val)
    clearTimeout(timerRef.current)
    timerRef.current = setTimeout(() => setDebouncedSearch(val), 400)
  }

  // « À découvrir » : quelques recettes jamais cuisinées, tirées au hasard,
  // pour ne pas laisser dormir celles importées puis oubliées.
  const { data: jamais = [] } = useQuery({
    queryKey: ['recipes', { never_cooked: true, limit: 1000 }],
    queryFn: () => getRecipes({ never_cooked: true, limit: 1000 }),
  })
  const idees = useMemo(
    () => [...jamais].sort(() => Math.random() - 0.5).slice(0, 6),
    // Retirage seulement quand la liste change, pas à chaque rendu.
    [jamais.map(r => r.id).join()],
  )

  const activeFilters = [tag, category, maxTime, sourceType, history].filter(Boolean).length

  return (
    <div>
      <div className="mb-6 flex items-end justify-between gap-3">
        <div>
          <p className="text-sm font-semibold text-gray-500 first-letter:uppercase">
            {new Date().toLocaleDateString(t('common.locale'), { weekday: 'long', day: 'numeric', month: 'long' })}
          </p>
          <h1 className="font-display text-3xl sm:text-5xl font-extrabold tracking-tight text-gray-900">{t('accueil.headline')}</h1>
        </div>
        <PersonnaliserAccueil affiches={blocs} onBasculer={basculer} />
      </div>

      <Tableau affiches={blocs} />

      <div className="mb-4 flex items-end justify-between gap-3 flex-wrap">
        <div>
          <h2 className="font-display text-3xl font-extrabold tracking-tight text-gray-900">{t('accueil.recipes')}</h2>
          <p className="text-gray-500 text-sm">{t(recipes.length !== 1 ? 'accueil.countMany' : 'accueil.countOne', { n: recipes.length })}</p>
        </div>
        <Link to="/ajouter"
          className="h-12 inline-flex items-center gap-2 rounded-full bg-orange-700 text-white px-5 font-extrabold hover:bg-orange-800 transition-colors">
          {t('accueil.import')}
        </Link>
      </div>

      {/* Recherche */}
      <div className="mb-4">
        <input
          type="search"
          placeholder={t('accueil.searchPlaceholder')}
          value={search}
          onChange={(e) => handleSearch(e.target.value)}
          aria-label={t('accueil.searchLabel')}
          className="w-full max-w-lg h-12 px-5 rounded-full border-0 bg-orange-100/70 placeholder:text-gray-500 focus:outline-none focus:ring-2 focus:ring-orange-400"
        />
        {tag && (
          <div className="mt-3">
            <button
              onClick={clearTag}
              aria-label={t('accueil.clearTag', { tag })}
              title={t('accueil.clearTag', { tag })}
              className="inline-flex items-center gap-2 h-9 px-3.5 rounded-full text-xs font-bold bg-orange-100 text-orange-800 border border-orange-300 hover:bg-orange-200 transition-colors"
            >
              <span>{t('accueil.tagFilter', { tag })}</span>
              <span aria-hidden="true">✕</span>
            </button>
          </div>
        )}
      </div>

      {/* Filtres catégories */}
      <div className="mb-3 flex gap-2 overflow-x-auto pb-1 scrollbar-hide">
        {CATEGORIES.map((cat) => (
          <button
            key={cat.value ?? 'all'}
            onClick={() => setCategory(cat.value)}
            aria-pressed={category === cat.value}
            className={`flex-shrink-0 flex items-center gap-1.5 h-11 px-4 rounded-full text-sm font-bold transition-colors ${
              category === cat.value
                ? 'bg-[#2B1608] text-white'
                : 'bg-white text-gray-700 border-2 border-orange-100 hover:border-orange-300'
            }`}
          >
            <span>{cat.emoji}</span>
            <span>{t(cat.label)}</span>
          </button>
        ))}
      </div>

      {/* Filtres secondaires */}
      <div className="mb-6 flex flex-wrap gap-3 items-center">
        <div className="flex gap-1.5">
          {TIME_FILTERS.map((f) => (
            <button
              key={f.value ?? 'all'}
              onClick={() => setMaxTime(f.value)}
              className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                maxTime === f.value
                  ? 'bg-amber-100 text-amber-800 border border-amber-300'
                  : 'bg-white text-gray-500 border border-gray-200 hover:border-amber-200'
              }`}
            >
              ⏱ {t(f.label)}
            </button>
          ))}
        </div>
        <div className="flex gap-1.5">
          {SOURCE_FILTERS.map((s) => (
            <button
              key={s.value ?? 'all'}
              onClick={() => setSourceType(s.value)}
              className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                sourceType === s.value
                  ? 'bg-blue-50 text-blue-700 border border-blue-200'
                  : 'bg-white text-gray-500 border border-gray-200 hover:border-blue-200'
              }`}
            >
              {s.emoji} {t(s.label)}
            </button>
          ))}
        </div>
        <div className="flex gap-1.5">
          {HISTORY_FILTERS.map((h) => (
            <button
              key={h.value ?? 'all'}
              onClick={() => setHistory(h.value)}
              className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                history === h.value
                  ? 'bg-green-50 text-green-700 border border-green-200'
                  : 'bg-white text-gray-500 border border-gray-200 hover:border-green-200'
              }`}
            >
              {t(h.label)}
            </button>
          ))}
        </div>
        <select value={sort} onChange={(e) => setSort(e.target.value)}
          className="px-2 py-1 rounded-lg text-xs border border-gray-200 bg-white text-gray-600">
          {SORTS.map(o => <option key={o.value} value={o.value}>↕ {t(o.label)}</option>)}
        </select>
        {activeFilters > 0 && (
          <button
            onClick={() => { setCategory(null); setMaxTime(null); setSourceType(null); setHistory(null); if (tag) clearTag() }}
            className="text-xs text-red-500 hover:text-red-700 underline"
          >
            {t('accueil.reset', { n: activeFilters })}
          </button>
        )}
      </div>

      {idees.length > 0 && !debouncedSearch && [tag, category, maxTime, sourceType, history].every(v => !v) && (
        <section className="mb-8">
          <div className="flex items-center justify-between mb-3">
            <h2 className="font-semibold text-gray-800">{t('accueil.discover')}</h2>
            <button onClick={() => setHistory('never_cooked')} className="text-xs text-orange-600 hover:underline">
              {t('accueil.seeAll', { n: jamais.length })}
            </button>
          </div>
          <div className="flex gap-3 overflow-x-auto pb-2 scrollbar-hide">
            {idees.map(r => (
              <Link key={r.id} to={`/recettes/${r.id}`}
                className="flex-shrink-0 w-40 bg-white rounded-xl shadow-sm hover:shadow-md overflow-hidden group">
                <div className="aspect-video bg-orange-50 flex items-center justify-center text-3xl overflow-hidden">
                  {r.thumbnail_url ? <img src={r.thumbnail_url} alt="" className="w-full h-full object-cover" /> : '🍽️'}
                </div>
                <p className="p-2 text-sm font-medium text-gray-800 line-clamp-2 group-hover:text-orange-600">{contenuAffiche(r).title}</p>
              </Link>
            ))}
          </div>
        </section>
      )}

      {/* Grille */}
      {isLoading ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-6">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className="bg-white rounded-2xl shadow-sm overflow-hidden animate-pulse">
              <div className="aspect-video bg-gray-100" />
              <div className="p-4 space-y-2">
                <div className="h-4 bg-gray-100 rounded w-3/4" />
                <div className="h-3 bg-gray-100 rounded w-1/2" />
              </div>
            </div>
          ))}
        </div>
      ) : recipes.length === 0 ? (
        <div className="text-center py-24 text-gray-400">
          <div className="text-6xl mb-4">🔍</div>
          <p className="text-xl font-medium text-gray-500">{t('accueil.noResults')}</p>
          <p className="mt-2 text-sm">{t('accueil.noResultsHint')}</p>
        </div>
      ) : (
        <div className="grid grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-x-4 gap-y-6">
          {recipes.map((r) => (
            <CarteRecette key={r.id} recipe={r} />
          ))}
        </div>
      )}
    </div>
  )
}
