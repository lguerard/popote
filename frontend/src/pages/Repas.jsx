import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { getRecipe, getRecipes } from '../api'
import { useAuth } from '../auth'
import { contenuAffiche } from '../contenuRecette'
import { CuisineRecette, useMinuteurs } from './ModeCuisine'
import { dureeRecette, heureProposee, hhmm, organiser, prochaine } from '../repas'

const echelle = (params, cle) => { const x = parseFloat(params.get(cle)); return x > 0 && x <= 100 ? x : 1 }

// Deux recettes prêtes en même temps : ?a=…&x=1.5&b=…&y=2&h=20:00, et &cuisine=1
// une fois devant les fourneaux.
export default function Repas() {
  const { t } = useAuth()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const ids = [params.get('a'), params.get('b')]
  const echelles = [echelle(params, 'x'), echelle(params, 'y')]
  const requetes = [useRecette(ids[0]), useRecette(ids[1])]
  const recettes = requetes.map(q => contenuAffiche(q.data))
  const minuteurs = useMinuteurs()
  const [voix, setVoix] = useState(false)
  const [devant, setDevant] = useState(0)
  const [finies, setFinies] = useState([])
  const [durees, setDurees] = useState({}) // durées corrigées à la main, par recette

  // Les heures de départ avancent avec l'horloge quand on est déjà en retard.
  const [maintenant, setMaintenant] = useState(() => new Date())
  useEffect(() => {
    const id = setInterval(() => setMaintenant(new Date()), 20000)
    return () => clearInterval(id)
  }, [])

  const changer = (valeurs, options) => setParams(p => {
    const n = new URLSearchParams(p)
    Object.entries(valeurs).forEach(([k, v]) => (v == null ? n.delete(k) : n.set(k, v)))
    return n
  }, options)

  const plats = recettes.map((r, i) => r && { id: r.id, titre: r.title, minutes: durees[r.id] ?? dureeRecette(r), rang: i }).filter(Boolean)
  const complet = plats.length === 2
  const heure = params.get('h') || heureProposee(Math.max(0, ...plats.map(p => p.minutes)), maintenant)
  const { pret, tard, departs } = organiser(plats, prochaine(heure, maintenant), maintenant)
  const demain = pret.getDate() !== maintenant.getDate()
  const sansDuree = plats.some(p => !p.minutes)

  if (params.get('cuisine') && ids[0] && ids[1]) {
    const finir = (i) => {
      minuteurs.retirerDe(ids[i])
      if (finies.includes(1 - i)) { navigate('/'); return }
      setFinies([i])
      setDevant(1 - i)
    }
    const preparation = `/repas?${(() => { const n = new URLSearchParams(params); n.delete('cuisine'); return n })()}`
    const onglets = (
      <div role="tablist" aria-label={t('repas.title')} className="relative flex gap-2 px-2 sm:px-6 pb-2 flex-shrink-0">
        {recettes.map((r, i) => (
          <button key={i} role="tab" aria-selected={devant === i} onClick={() => setDevant(i)}
            className={`h-11 flex-1 min-w-0 px-4 rounded-full text-sm font-semibold truncate ${devant === i ? 'bg-ink text-nuit' : 'glass'}`}>
            {finies.includes(i) && '✓ '}{r?.title || t('common.loading')}
          </button>
        ))}
      </div>
    )
    return ids.map((id, i) => (
      <CuisineRecette key={id} id={id} scale={echelles[i]} sortie={preparation} minuteurs={minuteurs} voix={voix} setVoix={setVoix}
        actif={devant === i} onglets={onglets} onFini={() => finir(i)} />
    ))
  }

  const commencer = () => {
    // La recette à commencer plus tard s'annonce elle-même, par un minuteur.
    minuteurs.timers.filter(m => m.message).forEach(m => minuteurs.retirer(m.id))
    departs.forEach(p => {
      const attente = Math.round((p.debut - Date.now()) / 1000)
      if (attente > 60) minuteurs.ajouter(t('repas.start', { title: p.titre }), attente, { id: p.id, message: t('repas.startNow', { title: p.titre }) })
    })
    setFinies([])
    setDevant(departs[0].rang)
    changer({ h: heure, cuisine: 1 })
  }

  return (
    <div className="max-w-2xl">
      <h1 className="text-2xl font-bold text-gray-900 mb-1">{t('repas.title')}</h1>
      <p className="text-gray-500 text-sm mb-6">{t('repas.subtitle')}</p>

      <div className="space-y-4">
        {['a', 'b'].map((cle, i) => (ids[i]
          ? <Plat key={cle} recette={recettes[i]} erreur={requetes[i].isError} echelle={echelles[i]} minutes={plats.find(p => p.rang === i)?.minutes}
              onEchelle={x => changer({ [i ? 'y' : 'x']: x }, { replace: true })}
              onMinutes={m => setDurees(d => ({ ...d, [ids[i]]: m }))}
              onRetirer={() => changer({ [cle]: null, [i ? 'y' : 'x']: null }, { replace: true })} />
          : <Choix key={cle} sauf={ids[1 - i]} titre={t(i ? 'repas.second' : 'repas.first')} onChoisir={id => changer({ [cle]: id }, { replace: true })} />
        ))}
      </div>

      {complet && (
        <section className="mt-6 p-5 bg-white rounded-2xl border border-gray-100">
          <label className="flex items-center gap-3 font-semibold text-gray-900">
            {t('repas.readyAt')}
            <input type="time" value={heure} onChange={e => e.target.value && changer({ h: e.target.value }, { replace: true })}
              className="px-3 py-2 rounded-lg border border-gray-200 bg-white text-lg" />
            {demain && <span className="text-sm font-normal text-gray-500">{t('repas.tomorrow')}</span>}
          </label>
          {tard && <p className="mt-3 text-sm text-amber-700">{t('repas.late', { time: hhmm(pret) })}</p>}
          {sansDuree ? <p className="mt-3 text-sm text-amber-700">{t('repas.noDuration')}</p> : (
            <ol className="mt-4 space-y-2">
              {departs.map(p => (
                <li key={p.id} className="flex gap-4"><strong className="w-14 flex-shrink-0">{hhmm(p.debut)}</strong><span className="min-w-0">{t('repas.start', { title: p.titre })}</span></li>
              ))}
              <li className="flex gap-4"><strong className="w-14 flex-shrink-0">{hhmm(pret)}</strong><span>{t('repas.serve')}</span></li>
            </ol>
          )}
          <button onClick={commencer} disabled={sansDuree} className="btn-cta w-full mt-5 px-4 disabled:opacity-40">{t('repas.go')}</button>
          <p className="mt-3 text-xs text-gray-500">{t('repas.hint')}</p>
        </section>
      )}
    </div>
  )
}

const useRecette = (id) => useQuery({ queryKey: ['recipe', id], queryFn: () => getRecipe(id), enabled: !!id })

function Plat({ recette, erreur, echelle, minutes, onEchelle, onMinutes, onRetirer }) {
  const { t } = useAuth()
  if (!recette && !erreur) return <p className="p-5 text-gray-500">{t('common.loading')}</p>
  const portions = recette?.servings > 0 ? Math.max(1, Math.round(recette.servings * echelle)) : null
  const rond = 'w-11 h-11 rounded-full bg-gray-100 hover:bg-gray-200 text-xl disabled:opacity-30'
  return (
    <section aria-label={recette?.title} className="p-4 bg-white rounded-2xl border border-gray-100">
      <div className="flex items-center gap-4">
        {recette?.thumbnail_url && <img src={recette.thumbnail_url} alt="" className="w-16 h-16 rounded-xl object-cover flex-shrink-0" />}
        <h2 className="flex-1 min-w-0 font-semibold text-gray-900">{recette?.title || t('cuisine.loadError')}</h2>
        <button onClick={onRetirer} aria-label={t('repas.change')} title={t('repas.change')} className={rond}>×</button>
      </div>
      {recette && (
        <div className="mt-3 flex flex-wrap items-center gap-x-6 gap-y-2 text-sm">
          {portions && (
            <div className="flex items-center gap-2">
              <button className={rond} disabled={portions <= 1} aria-label={t('tableau.lessServings')} onClick={() => onEchelle((portions - 1) / recette.servings)}>−</button>
              <span>{t(portions > 1 ? 'cuisine.servingsMany' : 'cuisine.servingsOne', { n: portions })}</span>
              <button className={rond} aria-label={t('tableau.moreServings')} onClick={() => onEchelle((portions + 1) / recette.servings)}>+</button>
            </div>
          )}
          <label className="flex items-center gap-2">
            {t('repas.duration')}
            <input type="number" min="1" max="1440" value={minutes || ''} onChange={e => onMinutes(Math.min(1440, Math.max(0, parseInt(e.target.value) || 0)))}
              className="w-20 px-3 py-2 rounded-lg border border-gray-200 bg-white" />
            min
          </label>
        </div>
      )}
    </section>
  )
}

function Choix({ titre, sauf, onChoisir }) {
  const { t } = useAuth()
  const [cherche, setCherche] = useState('')
  const { data = [] } = useQuery({
    queryKey: ['recipes', { search: cherche, limit: 20 }],
    queryFn: () => getRecipes({ search: cherche || undefined, limit: 20 }),
    placeholderData: (avant) => avant,
  })
  return (
    <section aria-label={titre} className="p-4 bg-white rounded-2xl border border-gray-100">
      <h2 className="font-semibold text-gray-900 mb-3">{titre}</h2>
      <input type="search" value={cherche} onChange={e => setCherche(e.target.value)} placeholder={t('planning.search')} aria-label={t('planning.search')}
        className="w-full px-3 py-2 rounded-lg border border-gray-200 bg-white mb-2" />
      <ul className="max-h-72 overflow-y-auto">
        {data.filter(r => r.id !== sauf).map(r => (
          <li key={r.id}>
            <button onClick={() => onChoisir(r.id)} className="w-full min-h-12 flex items-center gap-3 p-2 rounded-lg hover:bg-orange-50 text-left">
              {r.thumbnail_url ? <img src={r.thumbnail_url} alt="" className="w-10 h-10 rounded-lg object-cover flex-shrink-0" /> : <span className="w-10 text-center text-xl" aria-hidden="true">🍽️</span>}
              <span className="flex-1 min-w-0 truncate">{contenuAffiche(r).title}</span>
              {dureeRecette(r) > 0 && <span className="text-xs text-gray-500">{dureeRecette(r)} min</span>}
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}
