import { ambiance } from '../ambiance'
import { Fragment, useState, useEffect, useMemo, useRef, useCallback } from 'react'
import { useParams, Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { getRecipe, trackCookingMode, markCooked } from '../api'
import { parseStepTime, formatTime } from '../components/Timer'
import { sectionStart, SectionTitle } from '../components/Sections'
import Etoiles from '../components/Etoiles'
import Cuisine from '../components/Cuisine'
import { ingredientsParEtape, libelle, premiereEtape } from '../ingredients'
import { avecEchelle, lireEchelle } from '../quantites'
import { useAuth } from '../auth'
import { contenuAffiche, DELAI_RELECTURE_TRADUCTION } from '../contenuRecette'

const SpeechRecognition = typeof window !== 'undefined'
  && (window.SpeechRecognition || window.webkitSpeechRecognition)

function fold(text) {
  return text.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '')
}

// Mots reconnus à la voix → action. Testés dans l'ordre : « étape
// précédente » ne doit pas déclencher « étape ». Les mots anglais servent
// aux comptes réglés en anglais, dont la reconnaissance tourne en anglais.
const COMMANDES = [
  [/\b(precedent|precedente|retour|reviens|avant|previous|back)\b/, 'prev'],
  [/\b(suivant|suivante|apres|next|ensuite|continue)\b/, 'next'],
  [/\b(repete|relis|lis|redis|quoi|repeat|again)\b/, 'read'],
  [/\b(minuteur|chrono|timer|minute)\b/, 'timer'],
  [/\b(ingredient|ingredients)\b/, 'ingredients'],
  [/\b(termine|fini|finis|done|finished)\b/, 'finish'],
]

function parler(texte, langue = 'fr-FR') {
  if (!('speechSynthesis' in window)) return
  window.speechSynthesis.cancel()
  const u = new SpeechSynthesisUtterance(texte)
  u.lang = langue
  window.speechSynthesis.speak(u)
}

function sonnerie() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)()
    ;[0, 0.35, 0.7].forEach(t => {
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.frequency.value = 880
      gain.gain.setValueAtTime(0.3, ctx.currentTime + t)
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + t + 0.3)
      osc.connect(gain).connect(ctx.destination)
      osc.start(ctx.currentTime + t)
      osc.stop(ctx.currentTime + t + 0.3)
    })
  } catch { /* pas d'audio */ }
  navigator.vibrate?.([300, 150, 300, 150, 300])
}

// Écran allumé tant que la page est visible. Le navigateur relâche le
// verrou dès qu'on change d'onglet ou qu'on verrouille le téléphone : il
// faut le redemander au retour, sinon l'écran s'éteint dès la 2e étape.
function useWakeLock() {
  const [actif, setActif] = useState(false)
  useEffect(() => {
    if (!('wakeLock' in navigator)) return
    let lock = null
    let annule = false
    const demander = async () => {
      if (document.visibilityState !== 'visible' || annule) return
      try {
        lock = await navigator.wakeLock.request('screen')
        setActif(true)
        lock.addEventListener('release', () => setActif(false))
      } catch { setActif(false) }
    }
    demander()
    document.addEventListener('visibilitychange', demander)
    return () => {
      annule = true
      document.removeEventListener('visibilitychange', demander)
      lock?.release().catch(() => {})
    }
  }, [])
  return actif
}

// Plusieurs minuteurs en parallèle. Calculés depuis leur heure de fin, pas
// décrémentés seconde par seconde : un onglet en arrière-plan (où les
// intervalles sont ralentis) reste juste.
export function useMinuteurs() {
  const { t: traduire } = useAuth()
  const [timers, setTimers] = useState([])
  const [, setTick] = useState(0)

  const timersRef = useRef(timers)
  timersRef.current = timers

  useEffect(() => {
    if (!timers.some(t => t.endsAt)) return
    const id = setInterval(() => {
      const now = Date.now()
      const finis = timersRef.current.filter(t => t.endsAt && t.endsAt <= now).map(t => t.id)
      if (finis.length) {
        sonnerie()
        parler(timersRef.current.filter(t => finis.includes(t.id)).map(t => t.message || traduire('cuisine.timerReady', { label: t.recette ? `${t.recette}, ${t.label}` : t.label })).join(' '), traduire('common.locale'))
        setTimers(ts => ts.map(t => (finis.includes(t.id) ? { ...t, endsAt: null, remaining: 0, done: true } : t)))
      }
      setTick(n => n + 1)
    }, 500)
    return () => clearInterval(id)
  }, [timers])

  const restant = (t) => (t.endsAt ? Math.max(0, Math.ceil((t.endsAt - Date.now()) / 1000)) : t.remaining)
  // pour : { id, titre } de la recette, dans un repas qui en compte deux ;
  // message : ce qui est dit à la fin, au lieu de « c'est prêt ».
  const ajouter = useCallback((label, seconds, pour = {}) => {
    setTimers(ts => [...ts, {
      recetteId: pour.id, recette: pour.titre, message: pour.message,
      id: `${Date.now()}-${Math.random()}`, label, total: seconds,
      remaining: seconds, endsAt: Date.now() + seconds * 1000, done: false,
    }])
  }, [])
  const basculer = (id) => setTimers(ts => ts.map(t => {
    if (t.id !== id || t.done) return t
    return t.endsAt
      ? { ...t, remaining: restant(t), endsAt: null }
      : { ...t, endsAt: Date.now() + t.remaining * 1000 }
  }))
  const retirer = (id) => setTimers(ts => ts.filter(t => t.id !== id))
  const retirerDe = (recetteId) => setTimers(ts => ts.filter(t => t.recetteId !== recetteId))
  return { timers, ajouter, basculer, retirer, retirerDe, restant }
}

// Tous les ingrédients aux portions voulues, à cocher pendant qu'on les sort.
function ListeIngredients({ ingredients, scale, prets, onToggle, className = '' }) {
  return (
    <ul className={className}>
      {ingredients.map((ing, i) => (
        <Fragment key={i}>
          {sectionStart(ingredients, i) && <SectionTitle className="pt-4 pb-1">{ing.section}</SectionTitle>}
          <li className="border-t border-white/10">
            <label className={`flex items-center gap-4 min-h-12 py-2 cursor-pointer ${prets.has(i) ? 'opacity-50 line-through' : ''}`}>
              <input type="checkbox" checked={prets.has(i)} onChange={() => onToggle(i)} className="w-6 h-6 flex-shrink-0 accent-orange-500" />
              <span>{libelle(ing, scale)}{ing.notes && <span className="text-gray-600"> ({ing.notes})</span>}</span>
            </label>
          </li>
        </Fragment>
      ))}
    </ul>
  )
}

export default function ModeCuisine() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const scale = lireEchelle(params)
  const fiche = avecEchelle(`/recettes/${id}`, scale)
  const minuteurs = useMinuteurs()
  const [voix, setVoix] = useState(false)
  return <CuisineRecette id={id} scale={scale} sortie={fiche} minuteurs={minuteurs} voix={voix} setVoix={setVoix} onFini={() => navigate(fiche)} />
}

// Une recette aux fourneaux. Dans un repas complet il y en a deux, montées en
// même temps pour que chacune garde son étape : seule celle qui est `actif`
// s'affiche, parle et écoute.
export function CuisineRecette({ id, scale, sortie, minuteurs, voix, setVoix, onFini, actif = true, onglets = null }) {
  const { t } = useAuth()
  const dire = (texte) => parler(texte, t('common.locale'))
  const qc = useQueryClient()
  // -1 : la mise en place, avant la première étape.
  const [position, setPosition] = useState(-1)
  const [prets, setPrets] = useState(() => new Set())
  const [showIngredients, setShowIngredients] = useState(false)
  const [entendu, setEntendu] = useState('')
  const [fin, setFin] = useState(false)
  const [note, setNote] = useState(null)
  const [enregistrement, setEnregistrement] = useState(false)
  const ecranAllume = useWakeLock()
  const { timers, basculer, retirer, restant } = minuteurs

  const { data: brute, isError } = useQuery({
    queryKey: ['recipe', id], queryFn: () => getRecipe(id),
    refetchInterval: (query) => (query.state.data?.translation_pending ? DELAI_RELECTURE_TRADUCTION : false),
  })
  // Affichage et lecture à voix haute dans la langue du compte ; rien n'est
  // renvoyé au serveur depuis cette page à part « cuisinée ».
  const recipe = contenuAffiche(brute)
  const steps = recipe?.steps || []
  const ingredients = recipe?.ingredients || []
  const debut = ingredients.length ? -1 : 0
  const stepIdx = Math.max(debut, position)
  const enPlace = stepIdx < 0
  const step = steps[stepIdx]
  const toggle = (i) => setPrets(p => { const n = new Set(p); if (!n.delete(i)) n.add(i); return n })
  const ajouter = (label, secondes) => minuteurs.ajouter(label, secondes, onglets ? { id, titre: recipe.title } : {})
  const timerSec = step ? parseStepTime(step.text) : null

  useEffect(() => { trackCookingMode() }, [])

  // Les commandes vocales et le clavier passent par une ref : la
  // reconnaissance vocale est créée une fois, elle doit toujours agir sur
  // l'étape courante et non sur celle du moment où elle a démarré.
  const direIngredients = () => dire(ingredients.map(i => libelle(i, scale)).join(', '))
  const actions = useRef({})
  actions.current = {
    next: () => {
      if (stepIdx >= steps.length - 1) { setFin(true); return }
      setPosition(stepIdx + 1)
    },
    prev: () => setPosition(Math.max(debut, stepIdx - 1)),
    read: () => (enPlace ? direIngredients() : step && dire(`${t('cuisine.step', { n: stepIdx + 1 })}. ${step.text}`)),
    timer: () => {
      if (timerSec) { ajouter(t('cuisine.step', { n: stepIdx + 1 }), timerSec); dire(t('cuisine.timerStarted')) }
      else dire(t('cuisine.noDuration'))
    },
    ingredients: () => {
      setShowIngredients(true)
      direIngredients()
    },
    finish: () => setFin(true),
  }

  // En mode mains libres, chaque nouvelle étape est lue à voix haute.
  useEffect(() => {
    if (!actif) return
    if (voix && enPlace) dire(t('cuisine.miseEnPlace'))
    if (voix && step) dire(`${t('cuisine.step', { n: stepIdx + 1 })}. ${step.text}`)
  }, [voix, actif, stepIdx])

  useEffect(() => {
    if (!voix || !actif || !SpeechRecognition) return
    const rec = new SpeechRecognition()
    rec.lang = t('common.locale')
    rec.continuous = true
    rec.interimResults = false
    let ecoute = true
    rec.onresult = (event) => {
      // Ignore ce que l'appli dit elle-même (lecture de l'étape).
      if (window.speechSynthesis?.speaking) return
      const texte = fold(event.results[event.results.length - 1][0].transcript)
      setEntendu(texte)
      const commande = COMMANDES.find(([re]) => re.test(texte))
      if (commande) actions.current[commande[1]]()
    }
    // Chrome coupe la reconnaissance après un silence : on la relance tant
    // que le mode mains libres est actif.
    rec.onend = () => { if (ecoute) { try { rec.start() } catch { /* déjà relancée */ } } }
    rec.onerror = (e) => {
      if (e.error === 'not-allowed' || e.error === 'service-not-allowed') { ecoute = false; setVoix(false) }
    }
    try { rec.start() } catch { /* ignore */ }
    return () => { ecoute = false; rec.onend = null; rec.stop() }
  }, [voix, actif])

  useEffect(() => () => window.speechSynthesis?.cancel(), [])

  useEffect(() => {
    if (!actif) return
    const onKey = (e) => {
      if (e.target.tagName === 'INPUT') return
      if (e.key === 'ArrowRight' || e.key === ' ') { e.preventDefault(); actions.current.next() }
      if (e.key === 'ArrowLeft') actions.current.prev()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [actif])

  const ajouterManuel = () => {
    const min = parseFloat((window.prompt(t('cuisine.timerPrompt'), '5') || '').replace(',', '.'))
    if (min > 0) ajouter(t('cuisine.timerN', { n: timers.length + 1 }), Math.round(min * 60))
  }

  const terminer = async () => {
    setEnregistrement(true)
    try {
      const r = await markCooked(id, { rating: note })
      qc.setQueryData(['recipe', id], r)
      qc.invalidateQueries({ queryKey: ['recipes'] })
      qc.invalidateQueries({ queryKey: ['cook-history', id] })
    } finally {
      setFin(false)
      onFini()
    }
  }

  // L'étagère : les ingrédients dans l'ordre où la recette s'en sert. Ceux
  // qu'aucune étape ne désigne restent dans la liste, pas sur l'étagère.
  const etagere = useMemo(() => {
    const rangs = premiereEtape(ingredients, recipe?.steps || [])
    return ingredients.map((ing, i) => ({ nom: ing.name, etape: rangs[i] }))
      .filter(x => x.etape >= 0).sort((a, b) => a.etape - b.etape)
  }, [recipe?.ingredients, recipe?.steps])

  const parEtape = useMemo(() => ingredientsParEtape(recipe?.ingredients || [], steps), [recipe?.ingredients, recipe?.steps])

  if (!actif) return null
  if (isError) return (
    <div className="fixed inset-0 z-50 bg-nuit flex flex-col items-center justify-center gap-4">
      <p>{t('cuisine.loadError')}</p>
      <Link to={sortie} className="text-orange-400 hover:underline">{t('detail.back')}</Link>
    </div>
  )
  if (!recipe) return <div className="fixed inset-0 z-50 bg-nuit flex items-center justify-center">{t('common.loading')}</div>

  const portions = recipe.servings > 0 ? Math.max(1, Math.round(recipe.servings * scale)) : null
  const avancement = steps.length > 1 ? Math.max(0, stepIdx) / (steps.length - 1) : 0
  const derniere = stepIdx >= steps.length - 1
  const aAjouter = (parEtape[stepIdx] || []).map(i => recipe.ingredients[i])
  const outil = 'h-11 px-4 flex-shrink-0 inline-flex items-center gap-2 rounded-full text-sm font-semibold whitespace-nowrap'

  return (
    <div className="mode-cuisine fixed inset-0 z-50 bg-nuit flex flex-col select-none overflow-hidden">
      <div className="absolute inset-0 overflow-hidden" style={{ background: 'linear-gradient(var(--s1) 60%, var(--w) 60%)' }}>
        <div className={`transition-opacity duration-500 ${enPlace ? 'opacity-25' : ''}`}>
        <Cuisine ambiance={ambiance(recipe)} lumiere={avancement} vapeur={enPlace ? 0 : 0.3 + 0.45 * avancement} feu={fin || enPlace ? 0 : derniere ? 0.3 : 0.6 + 0.4 * avancement}
          ingredients={etagere.map(({ nom, etape }) => ({ nom, dedans: etape <= stepIdx }))} />
        </div>
      </div>

      {/* En-tête */}
      <div className="relative flex items-center gap-2 p-2 sm:px-6">
        <Link to={sortie} className={`${outil} glass`}>{t('cuisine.exit')}</Link>
        <span className="flex-1 min-w-0 font-semibold truncate text-center">{recipe.title}</span>
        <span className="px-2 text-gray-600 font-semibold flex-shrink-0">{steps.length && !enPlace ? `${stepIdx + 1} / ${steps.length}` : ''}</span>
      </div>
      {onglets}
      <div className="relative mx-2 sm:mx-6 h-1 rounded-full bg-white/10" aria-hidden="true">
        <div className="h-1 rounded-full bg-cta transition-all duration-300"
          style={{ width: `${steps.length ? ((stepIdx - debut + 1) / (steps.length - debut)) * 100 : 0}%` }} />
      </div>

      {/* Outils : ingrédients, voix, minuteurs, écran */}
      <div className="relative flex items-center gap-2 px-2 sm:px-6 py-2 overflow-x-auto scrollbar-hide flex-shrink-0">
        {recipe.ingredients?.length > 0 && (
          <button onClick={() => setShowIngredients(true)} className={`${outil} glass`}>{t('cuisine.ingredients')}</button>
        )}
        {SpeechRecognition && (
          <button onClick={() => setVoix(v => !v)} aria-pressed={voix}
            className={`${outil} ${voix ? 'bg-red-600 text-white' : 'glass'}`}>
            🎤 {voix ? t('cuisine.handsFreeOn') : t('cuisine.handsFree')}
          </button>
        )}
        <button onClick={ajouterManuel} className={`${outil} glass`}>{t('cuisine.addTimer')}</button>
        <span className={`px-2 text-xs whitespace-nowrap ${ecranAllume ? 'text-green-400' : 'text-gray-600'}`} title={t('cuisine.screenOnTitle')}>
          {ecranAllume ? t('cuisine.screenOn') : t('cuisine.screenMaySleep')}
        </span>
        {!SpeechRecognition && <span className="px-2 text-xs whitespace-nowrap text-gray-600">{t('cuisine.voiceUnsupported')}</span>}
      </div>
      {voix && (
        <p className="relative px-4 sm:px-6 text-xs text-gray-600">
          {t('cuisine.voiceHint')}{entendu && t('cuisine.heard', { text: entendu })}
        </p>
      )}

      {timers.length > 0 && (
        <div className="relative flex gap-2 px-2 sm:px-6 pb-2 overflow-x-auto scrollbar-hide flex-shrink-0">
          {timers.map(m => (
            <div key={m.id} className={`flex-shrink-0 flex items-center gap-2 pl-4 pr-1 h-12 rounded-full font-bold ${
              m.done ? 'bg-green-600 text-white animate-pulse' : 'glass'
            }`}>
              <span className="text-xs font-semibold max-w-56 truncate">{m.recette && m.recetteId !== id ? `${m.recette} · ${m.label}` : m.label}</span>
              <span>{m.done ? t(m.message ? 'repas.now' : 'cuisine.ready') : formatTime(restant(m))}</span>
              {!m.done && (
                <button onClick={() => basculer(m.id)} className="w-11 h-11" title={m.endsAt ? t('timer.pause') : t('timer.resume')}>
                  {m.endsAt ? '⏸' : '▶'}
                </button>
              )}
              <button onClick={() => retirer(m.id)} className="w-11 h-11 text-xl" title={t('courses.remove')}>×</button>
            </div>
          ))}
        </div>
      )}

      {/* L'étape, au-dessus de l'étagère */}
      <div className={`relative flex-1 min-h-0 overflow-y-auto px-4 sm:px-6 pt-4 pb-8 [mask-image:linear-gradient(#000_calc(100%-32px),transparent)] ${enPlace ? '' : '[@media(min-height:641px)]:mb-[calc(max(528px,37.5vw)*.54-40px)]'}`} aria-live="polite">
        {enPlace ? (
          <div className="max-w-xl mx-auto">
            <h2 className="text-2xl lg:text-4xl font-semibold">{t('cuisine.miseEnPlace')}</h2>
            <p className="mt-1 mb-4 text-gray-600">
              {[portions && t(portions > 1 ? 'cuisine.servingsMany' : 'cuisine.servingsOne', { n: portions }), t('cuisine.tickHint')].filter(Boolean).join(' · ')}
            </p>
            <ListeIngredients ingredients={ingredients} scale={scale} prets={prets} onToggle={toggle} className="text-lg" />
          </div>
        ) : (
        <div className="max-w-3xl mx-auto sm:text-center">
          {steps.length === 0 ? <p className="text-gray-600">{t('cuisine.noSteps')}</p> : (
            <>
              <p className="font-semibold text-gray-600">
                {t('cuisine.stepOf', { n: stepIdx + 1, total: steps.length })}{step?.section && ` · ${step.section}`}
              </p>
              <p className="mt-2 text-2xl lg:text-4xl lg:leading-[48px] font-semibold">{step?.text}</p>
              {aAjouter.length > 0 && (
                <ul className="mt-4 flex flex-wrap gap-2 sm:justify-center">
                  {aAjouter.map((ing, i) => <li key={i} className="glass rounded-full px-4 py-2 text-sm font-semibold">{libelle(ing, scale)}</li>)}
                </ul>
              )}
            </>
          )}
        </div>
        )}
      </div>

      {/* Une seule action principale, sous le pouce */}
      <div className="relative w-full max-w-lg mx-auto px-2 pb-[calc(8px+env(safe-area-inset-bottom))]">
        <div className="glass-bar rounded-full p-2 flex gap-2">
          <button onClick={() => actions.current.prev()} disabled={stepIdx <= debut} aria-label={t('cuisine.previous')} title={t('cuisine.previous')}
            className="w-14 h-14 flex-shrink-0 rounded-full bg-white/10 text-2xl disabled:opacity-30">←</button>
          <button onClick={() => (derniere ? setFin(true) : actions.current.next())} className="btn-cta flex-1 min-w-0 px-4">
            {derniere ? t('cuisine.finished') : enPlace ? t('cuisine.letsGo') : t('cuisine.next')}
          </button>
          {timerSec && (
            <button onClick={() => actions.current.timer()} aria-label={t('cuisine.startTimer', { time: formatTime(timerSec) })}
              title={t('cuisine.startTimer', { time: formatTime(timerSec) })}
              className="h-14 min-w-14 px-3 flex-shrink-0 rounded-full bg-white/10 text-sm font-bold">⏱ {formatTime(timerSec).replace(/m00s$/, ' min').replace(/^(\d+h\d\d) min$/, '$1')}</button>
          )}
        </div>
      </div>

      {showIngredients && (
        <div className="absolute inset-0 z-10 bg-black/50 flex items-end sm:items-center justify-center" onClick={() => setShowIngredients(false)}>
          <div role="dialog" aria-label={t('cuisine.ingredients')} onClick={e => e.stopPropagation()}
            className="glass-bar w-full max-w-lg max-h-[80vh] flex flex-col rounded-t-2xl sm:rounded-2xl p-4 sm:p-6">
            <div className="flex items-center justify-between gap-4 mb-2">
              <h2 className="text-2xl font-semibold">{t('cuisine.ingredients')}</h2>
              <button onClick={() => setShowIngredients(false)} className={`${outil} bg-white/10`}>{t('nav.close')}</button>
            </div>
            <ListeIngredients ingredients={ingredients} scale={scale} prets={prets} onToggle={toggle} className="overflow-y-auto" />
          </div>
        </div>
      )}

      {fin && (
        <div className="absolute inset-0 z-20 bg-black/50 flex items-center justify-center p-4">
          <div role="dialog" aria-label={t('cuisine.enjoy')} className="glass-bar rounded-2xl p-6 w-full max-w-sm text-center space-y-4">
            <p className="font-display text-4xl font-semibold">{t('cuisine.enjoy')}</p>
            <p className="text-gray-600">{t('cuisine.howWasIt')}</p>
            <Etoiles value={note} onChange={setNote} size="text-3xl" />
            <button onClick={terminer} disabled={enregistrement} className="btn-cta w-full">{t('cuisine.markCooked')}</button>
            <div className="flex justify-between gap-4 text-sm">
              <button onClick={() => setFin(false)} className="h-11 text-gray-600 hover:underline">{t('cuisine.backToSteps')}</button>
              <button onClick={() => { setFin(false); onFini() }} className="h-11 text-gray-600 hover:underline">{t('cuisine.exitWithoutRating')}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
