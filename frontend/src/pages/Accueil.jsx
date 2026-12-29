import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { getBulkThumbnailStatus, getMealPlans, getRecipes, regenerateAllThumbnails } from '../api'
import { basculerBloc, enregistrerBlocs, lireBlocs } from '../accueilBlocs'
import { useAssistant } from '../assistant/Assistant'
import { useAuth } from '../auth'
import { CATEGORIES, categorieImage } from '../categories'
import { contenuAffiche } from '../contenuRecette'
import { repasDuJour } from '../repasDuJour'
import CarteRecette from '../components/CarteRecette'
import PersonnaliserAccueil from '../components/PersonnaliserAccueil'
import Tableau from '../components/Tableau'

const VIEW_STORAGE_KEY = 'popote.accueil.vue'

// Dates locales au format AAAA-MM-JJ (celles du planning).
const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

function lireVue() {
  try {
    return localStorage.getItem(VIEW_STORAGE_KEY) === 'list' ? 'list' : 'grid'
  } catch {
    return 'grid'
  }
}

function enregistrerVue(vue) {
  try {
    localStorage.setItem(VIEW_STORAGE_KEY, vue)
  } catch {
    // Stockage indisponible (navigation privée stricte, etc.)
  }
}

const TIME_FILTERS = [
  { value: null, label: 'accueil.all' },
  { value: 30, label: 'accueil.time.30' },
  { value: 60, label: 'accueil.time.60' },
]

const SOURCE_FILTERS = [
  { value: null, label: 'accueil.all' },
  { value: 'video', label: 'accueil.source.video' },
  { value: 'web', label: 'accueil.source.web' },
  { value: 'text', label: 'accueil.source.text' },
  { value: 'manual', label: 'accueil.source.manual' },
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

function SearchIcon({ className = 'w-5 h-5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.5-3.5" />
    </svg>
  )
}

function CloseIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" aria-hidden="true">
      <path d="M18 6 6 18M6 6l12 12" />
    </svg>
  )
}

function GridIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="3" y="3" width="7" height="7" rx="1.5" />
      <rect x="14" y="3" width="7" height="7" rx="1.5" />
      <rect x="3" y="14" width="7" height="7" rx="1.5" />
      <rect x="14" y="14" width="7" height="7" rx="1.5" />
    </svg>
  )
}

function ListIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M8 6h13M8 12h13M8 18h13" />
      <circle cx="4" cy="6" r="1" fill="currentColor" />
      <circle cx="4" cy="12" r="1" fill="currentColor" />
      <circle cx="4" cy="18" r="1" fill="currentColor" />
    </svg>
  )
}

function HeartIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8l1 1L12 21.2l7.8-7.8 1-1a5.5 5.5 0 0 0 0-7.8Z" />
    </svg>
  )
}

function ClockIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </svg>
  )
}

function RepeatIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="m17 2 4 4-4 4" />
      <path d="M3 11v-1a4 4 0 0 1 4-4h14" />
      <path d="m7 22-4-4 4-4" />
      <path d="M21 13v1a4 4 0 0 1-4 4H3" />
    </svg>
  )
}

function SparklesIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3Z" />
      <path d="M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8L19 16Z" />
    </svg>
  )
}

function SlidersIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0" />
      <circle cx="16" cy="6" r="2" />
      <circle cx="10" cy="12" r="2" />
      <circle cx="18" cy="18" r="2" />
    </svg>
  )
}

function SortIcon({ className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="m7 4-4 4m4-4 4 4M7 4v16" />
      <path d="m17 20-4-4m4 4 4-4m-4 4V4" />
    </svg>
  )
}

function ChevronIcon({ open, className = 'w-4 h-4' }) {
  return (
    <svg className={`${className} transition-transform ${open ? 'rotate-180' : ''}`} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="m6 9 6 6 6-6" />
    </svg>
  )
}

function PlayIcon({ className = 'w-3.5 h-3.5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M8 5v14l11-7z" />
    </svg>
  )
}

export default function Accueil() {
  const { t } = useAuth()
  const qc = useQueryClient()
  const { ouvrir, setDraft } = useAssistant()
  const [search, setSearch] = useState('')
  const [debouncedSearch, setDebouncedSearch] = useState('')
  const [category, setCategory] = useState(null)
  const [maxTime, setMaxTime] = useState(null)
  const [sourceType, setSourceType] = useState(null)
  const [history, setHistory] = useState(null)
  const [sort, setSort] = useState('recent')
  const [viewMode, setViewMode] = useState(lireVue)
  const [filtersOpen, setFiltersOpen] = useState(false)
  const [discoverOpen, setDiscoverOpen] = useState(false)
  const [dashboardOpen, setDashboardOpen] = useState(false)

  const timerRef = useRef(null)
  const searchInputRef = useRef(null)
  const filtersRef = useRef(null)
  const prevGeneratingRef = useRef(0)

  const { data: thumbStatus } = useQuery({
    queryKey: ['thumbnails-status'],
    queryFn: getBulkThumbnailStatus,
    refetchInterval: (q) => (q.state.data?.generating > 0 ? 3000 : false),
  })

  useEffect(() => {
    const cur = thumbStatus?.generating || 0
    if (cur < prevGeneratingRef.current) {
      qc.invalidateQueries({ queryKey: ['recipes'] })
    }
    prevGeneratingRef.current = cur
  }, [thumbStatus?.generating, qc])

  const bulkThumbMut = useMutation({
    mutationFn: regenerateAllThumbnails,
    onSuccess: (data) => {
      qc.setQueryData(['thumbnails-status'], data)
      qc.invalidateQueries({ queryKey: ['recipes'] })
    },
  })

  const [blocs, setBlocs] = useState(lireBlocs)
  const basculer = (bloc) => {
    const suivant = basculerBloc(blocs, bloc)
    enregistrerBlocs(suivant)
    setBlocs(suivant)
  }

  // Même clé de cache que Tableau.jsx pour partager la requête du planning.
  const today = new Date()
  const weekEnd = new Date(today)
  weekEnd.setDate(today.getDate() + 6)
  const from = iso(today)
  const to = iso(weekEnd)

  const { data: plans = [] } = useQuery({
    queryKey: ['meal-plans', { from, to }],
    queryFn: () => getMealPlans({ date_from: from, date_to: to }),
    enabled: blocs.has('soir'),
  })
  const { repas, choisi } = repasDuJour(plans.filter(p => p.date === from), today.getHours())
  const { type: tonightType, plan: tonightPlan } = repas[choisi] || {}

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

  useEffect(() => () => clearTimeout(timerRef.current), [])

  // Raccourci `/` pour cibler rapidement la recherche.
  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key !== '/' || e.metaKey || e.ctrlKey || e.altKey) return
      const el = document.activeElement
      const tagName = el?.tagName?.toLowerCase()
      if (tagName === 'input' || tagName === 'textarea' || tagName === 'select' || el?.isContentEditable) return
      e.preventDefault()
      searchInputRef.current?.focus()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  // Fermeture du popover Filtres au clic extérieur ou avec Échap.
  useEffect(() => {
    if (!filtersOpen) return
    const onMouseDown = (e) => {
      if (filtersRef.current && !filtersRef.current.contains(e.target)) {
        setFiltersOpen(false)
      }
    }
    const onKeyDown = (e) => {
      if (e.key === 'Escape') setFiltersOpen(false)
    }
    document.addEventListener('mousedown', onMouseDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onMouseDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [filtersOpen])

  const changeViewMode = (mode) => {
    setViewMode(mode)
    enregistrerVue(mode)
  }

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

  const clearSearch = () => {
    clearTimeout(timerRef.current)
    setSearch('')
    setDebouncedSearch('')
    searchInputRef.current?.focus()
  }

  const resetAllFilters = () => {
    setCategory(null)
    setMaxTime(null)
    setSourceType(null)
    setHistory(null)
    if (tag) clearTag()
  }

  const demanderIdee = () => {
    setDraft(t('tableau.askTonight'))
    ouvrir()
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

  const secondaryFilterCount = [maxTime, sourceType, history].filter(Boolean).length
  const activeFilters = [tag, category, maxTime, sourceType, history].filter(Boolean).length
  const sourceLabel = sourceType ? SOURCE_FILTERS.find(s => s.value === sourceType)?.label : null

  return (
    <div>
      {/* Ruban compact « Ce soir » en haut, pour laisser les recettes au-dessus de la ligne de flottaison */}
      {blocs.has('soir') && (
        <div
          aria-label={t('tableau.plannedMeal')}
          className="mb-5 glass rounded-2xl px-3.5 py-2.5 flex items-center justify-between gap-3 flex-wrap border border-gray-100"
        >
          {tonightPlan ? (
            <>
              <Link to={`/recettes/${tonightPlan.recipe_id}`} className="flex items-center gap-3 min-w-0 group flex-1">
                <div className="w-11 h-11 rounded-xl overflow-hidden bg-orange-50 flex-shrink-0 flex items-center justify-center">
                  {tonightPlan.recipe_thumbnail ? (
                    <img src={tonightPlan.recipe_thumbnail} alt="" className="w-full h-full object-cover" />
                  ) : (
                    <img src={categorieImage(null)} alt="" className="w-8 h-8 object-contain" />
                  )}
                </div>
                <div className="min-w-0">
                  <p className="text-[11px] font-bold uppercase tracking-wide text-orange-700 leading-none">
                    {t(`tableau.badge.${tonightType}`)}
                  </p>
                  <p className="font-extrabold text-gray-900 truncate group-hover:text-orange-700 transition-colors mt-0.5">
                    {tonightPlan.recipe_title}
                  </p>
                </div>
              </Link>
              <div className="flex items-center gap-2 flex-shrink-0">
                <Link
                  to={`/recettes/${tonightPlan.recipe_id}/cuisine`}
                  className="h-9 px-3.5 rounded-full bg-cta text-cta-ink text-xs font-bold inline-flex items-center gap-1.5 hover:bg-orange-300 transition-colors"
                >
                  <PlayIcon />
                  <span>{t('tableau.startCooking')}</span>
                </Link>
                <Link
                  to={`/recettes/${tonightPlan.recipe_id}`}
                  className="hidden sm:inline-flex h-9 px-3.5 rounded-full bg-gray-100 text-gray-700 text-xs font-semibold items-center hover:bg-gray-200 transition-colors"
                >
                  {t('tableau.seeRecipe')}
                </Link>
                <PersonnaliserAccueil affiches={blocs} onBasculer={basculer} />
              </div>
            </>
          ) : (
            <>
              <div className="flex items-center gap-2.5 min-w-0 flex-1">
                <img src={categorieImage(null)} alt="" className="w-9 h-9 object-contain flex-shrink-0" />
                <span className="text-sm font-semibold text-gray-700 truncate">{t('accueil.nothingTonight')}</span>
              </div>
              <div className="flex items-center gap-2 flex-shrink-0">
                <button
                  type="button"
                  onClick={demanderIdee}
                  className="h-9 px-3.5 rounded-full bg-cta text-cta-ink text-xs font-bold inline-flex items-center gap-1.5 hover:bg-orange-300 transition-colors"
                >
                  <SparklesIcon className="w-3.5 h-3.5" />
                  <span>{t('tableau.anIdea')}</span>
                </button>
                <Link
                  to="/planning"
                  className="h-9 px-3.5 rounded-full bg-gray-100 text-gray-700 text-xs font-semibold inline-flex items-center hover:bg-gray-200 transition-colors"
                >
                  {t('tableau.plan')}
                </Link>
                <PersonnaliserAccueil affiches={blocs} onBasculer={basculer} />
              </div>
            </>
          )}
        </div>
      )}

      {/* En-tête du catalogue — cœur de l'accueil */}
      <div className="mb-4 flex items-center justify-between gap-3 flex-wrap">
        <div className="flex items-baseline gap-3 flex-wrap">
          <h1 className="font-display text-3xl sm:text-4xl font-semibold">{t('accueil.recipes')}</h1>
          <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-bold bg-gray-100 text-gray-600">
            {t(recipes.length !== 1 ? 'accueil.countMany' : 'accueil.countOne', { n: recipes.length })}
          </span>
        </div>

        <div className="flex items-center gap-2.5 flex-wrap">
          {thumbStatus && (thumbStatus.generating > 0 || thumbStatus.eligible > 0) && (
            thumbStatus.generating > 0 ? (
              <span
                role="status"
                className="h-11 px-4 rounded-full bg-orange-100 text-orange-800 border border-orange-300 text-sm font-bold inline-flex items-center gap-1.5"
              >
                <SparklesIcon className="w-4 h-4 animate-pulse" />
                <span>
                  {t(thumbStatus.generating > 1 ? 'illustrations.inProgressMany' : 'illustrations.inProgressOne', {
                    n: thumbStatus.generating,
                  })}
                </span>
              </span>
            ) : (
              <button
                type="button"
                onClick={() => bulkThumbMut.mutate()}
                disabled={bulkThumbMut.isPending}
                className="h-11 px-4 rounded-full bg-gray-100 hover:bg-gray-200 disabled:opacity-50 text-gray-800 text-sm font-bold inline-flex items-center gap-1.5 border border-gray-100 transition-colors"
              >
                <SparklesIcon className="w-4 h-4 text-orange-700" />
                <span>
                  {bulkThumbMut.isPending
                    ? t('illustrations.launching')
                    : t(thumbStatus.eligible === 1 ? 'illustrations.buttonShortOne' : 'illustrations.buttonShort', {
                      n: thumbStatus.eligible,
                    })}
                </span>
              </button>
            )
          )}
          <div className="inline-flex p-1 rounded-full bg-gray-100 border border-gray-100" role="group">
            <button
              type="button"
              onClick={() => changeViewMode('grid')}
              aria-pressed={viewMode === 'grid'}
              aria-label={t('accueil.viewGrid')}
              title={t('accueil.viewGrid')}
              className={`w-10 h-10 rounded-full flex items-center justify-center transition-colors ${
                viewMode === 'grid' ? 'bg-ink text-nuit shadow-sm' : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              <GridIcon />
            </button>
            <button
              type="button"
              onClick={() => changeViewMode('list')}
              aria-pressed={viewMode === 'list'}
              aria-label={t('accueil.viewList')}
              title={t('accueil.viewList')}
              className={`w-10 h-10 rounded-full flex items-center justify-center transition-colors ${
                viewMode === 'list' ? 'bg-ink text-nuit shadow-sm' : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              <ListIcon />
            </button>
          </div>
          <Link
            to="/ajouter"
            className="h-12 inline-flex items-center gap-2 rounded-full bg-cta text-cta-ink px-6 font-bold hover:bg-orange-300 transition-colors"
          >
            {t('accueil.import')}
          </Link>
          {!blocs.has('soir') && <PersonnaliserAccueil affiches={blocs} onBasculer={basculer} />}
        </div>
      </div>

      {/* Recherche */}
      <div className="mb-4 relative max-w-xl">
        <SearchIcon className="w-5 h-5 text-gray-500 absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
        <input
          ref={searchInputRef}
          type="search"
          placeholder={t('accueil.searchPlaceholder')}
          value={search}
          onChange={(e) => handleSearch(e.target.value)}
          aria-label={t('accueil.searchLabel')}
          className="w-full h-12 pl-12 pr-11 rounded-full border border-gray-100 bg-gray-100 text-gray-900 placeholder:text-gray-500 focus:outline-none focus:ring-2 focus:ring-orange-400"
        />
        {search && (
          <button
            type="button"
            onClick={clearSearch}
            aria-label={t('accueil.clearSearch')}
            title={t('accueil.clearSearch')}
            className="w-8 h-8 rounded-full flex items-center justify-center text-gray-500 hover:text-gray-900 hover:bg-gray-200 transition-colors absolute right-2 top-1/2 -translate-y-1/2"
          >
            <CloseIcon />
          </button>
        )}
      </div>

      {/* Bandeau unique de catégories avec icônes peintes (wrap sur desktop, scroll sur mobile) */}
      <div className="mb-3 flex gap-2 overflow-x-auto pb-1.5 scrollbar-hide sm:flex-wrap sm:overflow-visible">
        <button
          type="button"
          onClick={() => setCategory(null)}
          aria-pressed={category === null}
          className={`flex-shrink-0 flex items-center gap-2 h-11 px-4 rounded-full text-sm font-bold transition-colors border ${
            category === null
              ? 'bg-ink text-nuit border-transparent shadow-sm'
              : 'bg-gray-100 text-gray-800 border-gray-100 hover:bg-gray-200'
          }`}
        >
          <GridIcon className="w-4 h-4" />
          <span>{t('accueil.all')}</span>
        </button>

        <button
          type="button"
          onClick={() => setCategory(category === 'favoris' ? null : 'favoris')}
          aria-pressed={category === 'favoris'}
          className={`flex-shrink-0 flex items-center gap-2 h-11 px-4 rounded-full text-sm font-bold transition-colors border ${
            category === 'favoris'
              ? 'bg-ink text-nuit border-transparent shadow-sm'
              : 'bg-gray-100 text-gray-800 border-gray-100 hover:bg-gray-200'
          }`}
        >
          <HeartIcon className={`w-4 h-4 ${category === 'favoris' ? 'text-nuit' : 'text-orange-700'}`} />
          <span>{t('accueil.cat.favorites')}</span>
        </button>

        {CATEGORIES.map((cat) => {
          const active = category === cat.value
          return (
            <button
              key={cat.value}
              type="button"
              onClick={() => setCategory(active ? null : cat.value)}
              aria-pressed={active}
              className={`flex-shrink-0 flex items-center gap-2 h-11 pl-2.5 pr-4 rounded-full text-sm font-bold transition-colors border ${
                active
                  ? 'bg-ink text-nuit border-transparent shadow-sm'
                  : 'bg-gray-100 text-gray-800 border-gray-100 hover:bg-gray-200'
              }`}
            >
              <img src={cat.image} alt="" className="w-6 h-6 object-contain flex-shrink-0" />
              <span>{t(cat.label)}</span>
            </button>
          )
        })}
      </div>

      {/* Barre compacte de filtres intelligents, tri et pastilles actives */}
      <div className="mb-6 flex flex-wrap items-center gap-2">
        <button
          type="button"
          onClick={() => setMaxTime(maxTime === 30 ? null : 30)}
          aria-pressed={maxTime === 30}
          className={`h-10 px-3.5 rounded-full text-sm font-semibold inline-flex items-center gap-1.5 transition-colors border ${
            maxTime === 30
              ? 'bg-orange-100 text-orange-800 border-orange-300'
              : 'bg-gray-100 text-gray-700 border-gray-100 hover:bg-gray-200'
          }`}
        >
          <ClockIcon className="w-4 h-4" />
          <span>{t('accueil.time.30')}</span>
        </button>

        <button
          type="button"
          onClick={() => setHistory(history === 'cook_again' ? null : 'cook_again')}
          aria-pressed={history === 'cook_again'}
          className={`h-10 px-3.5 rounded-full text-sm font-semibold inline-flex items-center gap-1.5 transition-colors border ${
            history === 'cook_again'
              ? 'bg-orange-100 text-orange-800 border-orange-300'
              : 'bg-gray-100 text-gray-700 border-gray-100 hover:bg-gray-200'
          }`}
        >
          <RepeatIcon className="w-4 h-4" />
          <span>{t('accueil.history.cookAgain')}</span>
        </button>

        <button
          type="button"
          onClick={() => setHistory(history === 'never_cooked' ? null : 'never_cooked')}
          aria-pressed={history === 'never_cooked'}
          className={`h-10 px-3.5 rounded-full text-sm font-semibold inline-flex items-center gap-1.5 transition-colors border ${
            history === 'never_cooked'
              ? 'bg-orange-100 text-orange-800 border-orange-300'
              : 'bg-gray-100 text-gray-700 border-gray-100 hover:bg-gray-200'
          }`}
        >
          <SparklesIcon className="w-4 h-4" />
          <span>{t('accueil.history.neverCooked')}</span>
        </button>

        {/* Bouton et popover Filtres */}
        <div className="relative" ref={filtersRef}>
          <button
            type="button"
            onClick={() => setFiltersOpen((o) => !o)}
            aria-expanded={filtersOpen}
            className={`h-10 px-3.5 rounded-full text-sm font-semibold inline-flex items-center gap-2 transition-colors border ${
              filtersOpen || secondaryFilterCount > 0
                ? 'bg-white text-gray-900 border-orange-200'
                : 'bg-gray-100 text-gray-700 border-gray-100 hover:bg-gray-200'
            }`}
          >
            <SlidersIcon className="w-4 h-4" />
            <span>{t('accueil.filters')}</span>
            {secondaryFilterCount > 0 && (
              <span className="inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full bg-cta text-cta-ink text-[11px] font-extrabold">
                {secondaryFilterCount}
              </span>
            )}
          </button>

          {filtersOpen && (
            <div
              role="dialog"
              aria-label={t('accueil.filters')}
              className="absolute left-0 top-12 glass-bar rounded-2xl p-4 shadow-xl border border-gray-100 w-[min(92vw,360px)] z-30 space-y-4"
            >
              <div>
                <p className="text-xs font-bold uppercase tracking-wide text-gray-500 mb-2">{t('accueil.filterTime')}</p>
                <div className="flex flex-wrap gap-2">
                  {TIME_FILTERS.map((f) => (
                    <button
                      key={f.value ?? 'all'}
                      type="button"
                      onClick={() => setMaxTime(f.value)}
                      aria-pressed={maxTime === f.value}
                      className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                        maxTime === f.value ? 'bg-ink text-nuit' : 'bg-gray-100 text-gray-700 hover:bg-gray-200'
                      }`}
                    >
                      {t(f.label)}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="text-xs font-bold uppercase tracking-wide text-gray-500 mb-2">{t('accueil.filterSource')}</p>
                <div className="flex flex-wrap gap-2">
                  {SOURCE_FILTERS.map((s) => (
                    <button
                      key={s.value ?? 'all'}
                      type="button"
                      onClick={() => setSourceType(s.value)}
                      aria-pressed={sourceType === s.value}
                      className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                        sourceType === s.value ? 'bg-ink text-nuit' : 'bg-gray-100 text-gray-700 hover:bg-gray-200'
                      }`}
                    >
                      {t(s.label)}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="text-xs font-bold uppercase tracking-wide text-gray-500 mb-2">{t('accueil.filterHistory')}</p>
                <div className="flex flex-wrap gap-2">
                  {HISTORY_FILTERS.map((h) => (
                    <button
                      key={h.value ?? 'all'}
                      type="button"
                      onClick={() => setHistory(h.value)}
                      aria-pressed={history === h.value}
                      className={`h-9 px-3.5 rounded-full text-xs font-bold transition-colors ${
                        history === h.value ? 'bg-ink text-nuit' : 'bg-gray-100 text-gray-700 hover:bg-gray-200'
                      }`}
                    >
                      {t(h.label)}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Pastilles amovibles des filtres actifs non-rapides */}
        {tag && (
          <button
            type="button"
            onClick={clearTag}
            aria-label={t('accueil.clearTag', { tag })}
            title={t('accueil.clearTag', { tag })}
            className="inline-flex items-center gap-1.5 h-10 px-3.5 rounded-full text-xs font-bold bg-orange-100 text-orange-800 border border-orange-300 hover:bg-orange-200 transition-colors"
          >
            <span>{t('accueil.tagFilter', { tag })}</span>
            <CloseIcon className="w-3.5 h-3.5" />
          </button>
        )}

        {maxTime === 60 && (
          <button
            type="button"
            onClick={() => setMaxTime(null)}
            className="inline-flex items-center gap-1.5 h-10 px-3.5 rounded-full text-xs font-bold bg-orange-100 text-orange-800 border border-orange-300 hover:bg-orange-200 transition-colors"
          >
            <span>{t('accueil.time.60')}</span>
            <CloseIcon className="w-3.5 h-3.5" />
          </button>
        )}

        {sourceLabel && (
          <button
            type="button"
            onClick={() => setSourceType(null)}
            className="inline-flex items-center gap-1.5 h-10 px-3.5 rounded-full text-xs font-bold bg-orange-100 text-orange-800 border border-orange-300 hover:bg-orange-200 transition-colors"
          >
            <span>{t(sourceLabel)}</span>
            <CloseIcon className="w-3.5 h-3.5" />
          </button>
        )}

        {history === 'shared' && (
          <button
            type="button"
            onClick={() => setHistory(null)}
            className="inline-flex items-center gap-1.5 h-10 px-3.5 rounded-full text-xs font-bold bg-orange-100 text-orange-800 border border-orange-300 hover:bg-orange-200 transition-colors"
          >
            <span>{t('accueil.history.shared')}</span>
            <CloseIcon className="w-3.5 h-3.5" />
          </button>
        )}

        {/* Tri et réinitialisation */}
        <div className="ml-auto flex items-center gap-2">
          <div className="relative inline-flex items-center">
            <SortIcon className="w-4 h-4 text-gray-500 absolute left-3 pointer-events-none" />
            <select
              value={sort}
              onChange={(e) => setSort(e.target.value)}
              aria-label={t('accueil.sortLabel')}
              className="h-10 pl-9 pr-4 rounded-full text-sm font-semibold bg-gray-100 text-gray-700 border border-gray-100 focus:outline-none focus:ring-2 focus:ring-orange-400"
            >
              {SORTS.map(o => <option key={o.value} value={o.value}>{t(o.label)}</option>)}
            </select>
          </div>
          {activeFilters > 0 && (
            <button
              type="button"
              onClick={resetAllFilters}
              className="h-10 px-2 text-sm font-semibold text-red-500 hover:underline whitespace-nowrap"
            >
              {t('accueil.reset', { n: activeFilters })}
            </button>
          )}
        </div>
      </div>

      {/* Liste / Grille de recettes — mise en avant dès le haut de l'écran */}
      {isLoading ? (
        viewMode === 'list' ? (
          <div className="space-y-3">
            {Array.from({ length: 6 }).map((_, i) => (
              <div key={i} className="glass rounded-2xl p-3 flex items-center gap-3.5 animate-pulse">
                <div className="w-20 h-20 sm:w-24 sm:h-24 rounded-xl bg-gray-100 flex-shrink-0" />
                <div className="flex-1 space-y-2">
                  <div className="h-4 bg-gray-100 rounded w-1/2" />
                  <div className="h-3 bg-gray-100 rounded w-1/3" />
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="grid grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4 sm:gap-5">
            {Array.from({ length: 8 }).map((_, i) => (
              <div key={i} className="glass rounded-2xl overflow-hidden animate-pulse">
                <div className="aspect-[4/3] bg-gray-100" />
                <div className="p-3.5 space-y-2">
                  <div className="h-4 bg-gray-100 rounded w-3/4" />
                  <div className="h-3 bg-gray-100 rounded w-1/2" />
                </div>
              </div>
            ))}
          </div>
        )
      ) : recipes.length === 0 ? (
        <div className="text-center py-20 text-gray-400 glass rounded-2xl px-6">
          <img
            src={categorieImage(category)}
            alt=""
            className="w-24 h-24 mx-auto mb-4 object-contain opacity-90 drop-shadow-md"
          />
          <p className="text-xl font-semibold text-gray-900">{t('accueil.noResults')}</p>
          <p className="mt-2 text-sm text-gray-500">{t('accueil.noResultsHint')}</p>
          {(activeFilters > 0 || search) && (
            <button
              type="button"
              onClick={() => { resetAllFilters(); clearSearch() }}
              className="mt-5 h-11 px-5 rounded-full bg-cta text-cta-ink text-sm font-bold hover:bg-orange-300 transition-colors"
            >
              {t('accueil.reset', { n: activeFilters + (search ? 1 : 0) })}
            </button>
          )}
        </div>
      ) : viewMode === 'list' ? (
        <div className="space-y-3">
          {recipes.map((r) => (
            <CarteRecette key={r.id} recipe={r} viewMode="list" />
          ))}
        </div>
      ) : (
        <div className="grid grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4 sm:gap-5">
          {recipes.map((r) => (
            <CarteRecette key={r.id} recipe={r} viewMode="grid" />
          ))}
        </div>
      )}

      {/* Bandeau repliable « À découvrir », sous la liste principale */}
      {idees.length > 0 && !debouncedSearch && activeFilters === 0 && (
        <section className="mt-10 pt-6 border-t border-gray-100">
          <div className="flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => setDiscoverOpen((o) => !o)}
              aria-expanded={discoverOpen}
              className="inline-flex items-center gap-2 text-lg font-semibold text-gray-900 hover:text-orange-700 transition-colors"
            >
              <SparklesIcon className="w-5 h-5 text-orange-700" />
              <span>{t('accueil.discover')}</span>
              <ChevronIcon open={discoverOpen} className="w-4 h-4 text-gray-500" />
              <span className="sr-only">
                {discoverOpen ? t('accueil.collapseDiscover') : t('accueil.expandDiscover')}
              </span>
            </button>
            <button
              type="button"
              onClick={() => setHistory('never_cooked')}
              className="h-10 text-sm font-semibold text-orange-600 hover:underline"
            >
              {t('accueil.seeAll', { n: jamais.length })}
            </button>
          </div>

          {discoverOpen && (
            <div className="mt-3 flex gap-3 overflow-x-auto pb-2 scrollbar-hide">
              {idees.map(r => (
                <Link
                  key={r.id}
                  to={`/recettes/${r.id}`}
                  className="flex-shrink-0 w-40 glass rounded-2xl overflow-hidden group border border-transparent hover:border-orange-200 transition-colors"
                >
                  <div className="aspect-video bg-orange-50 flex items-center justify-center overflow-hidden">
                    {r.thumbnail_url ? (
                      <img src={r.thumbnail_url} alt="" className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300" />
                    ) : (
                      <img src={categorieImage(r.category)} alt="" className="w-14 h-14 object-contain drop-shadow-sm" />
                    )}
                  </div>
                  <p className="p-2.5 text-sm font-semibold text-gray-800 line-clamp-2 group-hover:text-orange-600">
                    {contenuAffiche(r).title}
                  </p>
                </Link>
              ))}
            </div>
          )}
        </section>
      )}

      {/* Tableau de bord complet repliable, sous les recettes */}
      {blocs.size > 0 && (
        <section className="mt-8 pt-6 border-t border-gray-100" aria-label={t('accueil.dashboard')}>
          <div className="flex items-center justify-between gap-3">
            <button
              type="button"
              onClick={() => setDashboardOpen((o) => !o)}
              aria-expanded={dashboardOpen}
              className="inline-flex items-center gap-2 text-lg font-semibold text-gray-900 hover:text-orange-700 transition-colors"
            >
              <span>{t('accueil.dashboard')}</span>
              <ChevronIcon open={dashboardOpen} className="w-4 h-4 text-gray-500" />
              <span className="text-xs font-semibold text-gray-500">
                {dashboardOpen ? t('accueil.hideDashboard') : t('accueil.showDashboard')}
              </span>
            </button>
            <PersonnaliserAccueil affiches={blocs} onBasculer={basculer} />
          </div>

          {dashboardOpen && (
            <div className="mt-5">
              <Tableau affiches={blocs} enBas />
            </div>
          )}
        </section>
      )}
    </div>
  )
}
