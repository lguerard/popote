import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { addPantry, clearPantry, deletePantry, generateShoppingItems, getPantry, updatePantry, whatToCook } from '../api'
import { useAuth } from '../auth'
import { contenuAffiche } from '../contenuRecette'

// Avant, le frigo était gardé dans chaque navigateur : son contenu rejoint le
// compte à la première ouverture.
const ANCIENNE_CLE = 'popote.frigo'

async function chargerFrigo() {
  let anciens = []
  try { anciens = JSON.parse(localStorage.getItem(ANCIENNE_CLE)) || [] } catch { /* illisible ou mode privé */ }
  if (!anciens.length) return getPantry()
  const items = await addPantry(anciens)
  localStorage.removeItem(ANCIENNE_CLE)
  return items
}

const CLE = ['pantry']

// « Qu'est-ce que je cuisine ? » : ce qu'il y a dans le frigo → recettes
// classées par ce qu'il manque.
export default function Frigo() {
  const { t } = useAuth()
  const qc = useQueryClient()
  const [saisie, setSaisie] = useState('')
  const [compterBase, setCompterBase] = useState(false)
  const { data: items = [], isLoading, isError } = useQuery({ queryKey: CLE, queryFn: chargerFrigo })
  const search = useMutation({ mutationFn: whatToCook })
  // L'écran d'abord, le serveur ensuite ; sa réponse a le dernier mot.
  const changer = useMutation({
    mutationFn: ({ envoi }) => envoi(),
    onMutate: ({ local }) => { if (local) qc.setQueryData(CLE, (prev = []) => local(prev)) },
    onSettled: () => qc.invalidateQueries({ queryKey: CLE }),
  })

  const ajouter = (e) => {
    e.preventDefault()
    // Plusieurs ingrédients d'un coup : « tomates, œufs, feta »
    const noms = saisie.split(/[,;\n]/).map(s => s.trim()).filter(Boolean)
    if (noms.length) changer.mutate({ envoi: () => addPantry(noms) })
    setSaisie('')
  }
  const retirer = (item) => changer.mutate({ envoi: () => deletePantry(item.id), local: l => l.filter(i => i.id !== item.id) })
  const presser = (item) => changer.mutate({
    envoi: () => updatePantry(item.id, { use_soon: !item.use_soon }),
    local: l => l.map(i => (i.id === item.id ? { ...i, use_soon: !i.use_soon } : i)),
  })
  const vider = () => { if (confirm(t('frigo.confirmClear'))) changer.mutate({ envoi: clearPantry, local: () => [] }) }
  // Recettes dont les ingrédients manquants viennent d'être ajoutés aux courses.
  const [ajoutees, setAjoutees] = useState([])
  const courses = useMutation({
    mutationFn: (id) => generateShoppingItems({ recipe_ids: [id], replace: false, pantry: 'skip', assume_staples: !cherche.compterBase }),
    onSuccess: (liste, id) => { qc.setQueryData(['shopping-items'], liste); setAjoutees(a => [...a, id]) },
  })
  // Le réglage de la recherche affichée, pas celui de la case touchée depuis.
  const [cherche, setCherche] = useState({ compterBase: false })
  const chercher = () => { setCherche({ compterBase }); setAjoutees([]); search.mutate({ assume_staples: !compterBase }) }

  return (
    <div className="max-w-3xl">
      <h1 className="text-2xl font-bold text-gray-900 mb-1">{t('frigo.title')}</h1>
      <p className="text-gray-500 text-sm mb-6">{t('frigo.subtitle')}</p>

      <form onSubmit={ajouter} className="flex gap-2 mb-3">
        <input value={saisie} onChange={e => setSaisie(e.target.value)} autoFocus
          placeholder={t('frigo.placeholder')}
          className="flex-1 px-4 py-2.5 rounded-xl border border-gray-200 bg-white focus:outline-none focus:ring-2 focus:ring-orange-400" />
        <button className="px-4 py-2.5 bg-orange-100 text-orange-700 rounded-xl font-medium hover:bg-orange-200">{t('frigo.add')}</button>
      </form>

      {(isError || changer.isError) && <p className="text-red-600 text-sm mb-3">{t('frigo.syncError')}</p>}
      <div className="flex flex-wrap gap-2 mb-2">
        {items.map(item => (
          <span key={item.id} className={`inline-flex items-center rounded-full border ${item.use_soon ? 'bg-amber-100 border-amber-300 text-amber-700' : 'bg-white border-gray-200'}`}>
            <button onClick={() => presser(item)} aria-pressed={item.use_soon} title={t('frigo.useSoon')} className="h-11 pl-4 pr-1 font-medium">
              {item.use_soon && '⏳ '}{item.name}
            </button>
            <button onClick={() => retirer(item)} aria-label={t('frigo.remove', { name: item.name })} className="h-11 w-11 text-xl text-gray-400 hover:text-red-500">×</button>
          </span>
        ))}
      </div>
      {items.length > 0 && (
        <p className="text-sm text-gray-500 mb-4">
          {t('frigo.useSoonHint')} <button onClick={vider} className="text-red-500 hover:underline">{t('frigo.clearAll')}</button>
        </p>
      )}

      <label className="flex items-center gap-2 text-sm text-gray-500 mb-4">
        <input type="checkbox" checked={compterBase} onChange={e => setCompterBase(e.target.checked)} className="accent-orange-600" />
        {t('frigo.noStaples')}
      </label>

      <button onClick={chercher} disabled={isLoading || !items.length || search.isPending}
        className="w-full py-3 bg-orange-600 hover:bg-orange-700 disabled:opacity-50 text-cta-ink font-semibold rounded-xl mb-8">
        {search.isPending ? t('frigo.searching') : t('frigo.find')}
      </button>

      {courses.isError && <p className="text-red-600 text-sm mb-3">{t('frigo.syncError')}</p>}
      {search.isError && <p className="text-red-600 text-sm">{t('frigo.error')}</p>}
      {search.data && (search.data.length === 0 ? (
        <div className="text-center py-12 text-gray-400">
          <div className="text-5xl mb-3">🤷</div>
          <p>{t('frigo.noMatch')}</p>
        </div>
      ) : (
        <ul className="space-y-3">
          {search.data.map(({ recipe, matched, missing, coverage, use_soon: vite = [] }) => (
            <li key={recipe.id} className="bg-white rounded-2xl border border-gray-100 hover:border-orange-300">
              <Link to={`/recettes/${recipe.id}`}
                className="flex gap-4 p-3">
                {recipe.thumbnail_url
                  ? <img src={recipe.thumbnail_url} alt="" className="w-20 h-20 rounded-xl object-cover flex-shrink-0" />
                  : <span className="w-20 h-20 rounded-xl bg-orange-50 flex items-center justify-center text-3xl flex-shrink-0">🍽️</span>}
                <div className="min-w-0 flex-1">
                  <div className="flex items-center justify-between gap-2">
                    <p className="font-semibold text-gray-900 truncate">{contenuAffiche(recipe).title}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-full flex-shrink-0 ${
                      missing.length === 0 ? 'bg-green-100 text-green-700' : 'bg-amber-100 text-amber-700'
                    }`}>
                      {missing.length === 0 ? t('frigo.allThere') : t('frigo.missing', { n: missing.length })}
                    </span>
                  </div>
                  <div className="h-1.5 bg-gray-100 rounded-full mt-2 mb-2">
                    <div className="h-1.5 bg-green-500 rounded-full" style={{ width: `${Math.round(coverage * 100)}%` }} />
                  </div>
                  {vite.length > 0 && <p className="text-xs text-amber-700 font-semibold line-clamp-1">⏳ {t('frigo.usesUp', { list: vite.join(', ') })}</p>}
                  <p className="text-xs text-green-700 line-clamp-1">✓ {matched.join(', ')}</p>
                  {missing.length > 0 && <p className="text-xs text-gray-400 line-clamp-1">✗ {missing.join(', ')}</p>}
                </div>
              </Link>
              {missing.length > 0 && (ajoutees.includes(recipe.id)
                ? <Link to="/courses" className="flex h-11 items-center px-3 mb-1 text-sm font-semibold text-green-700">✓ {t('frigo.addedToList')}</Link>
                : <button onClick={() => courses.mutate(recipe.id)} disabled={courses.isPending}
                    className="h-11 px-3 mb-1 text-sm font-semibold text-orange-600 hover:underline disabled:opacity-50">
                    🛒 {t(missing.length > 1 ? 'frigo.addMissingMany' : 'frigo.addMissingOne', { n: missing.length })}
                  </button>)}
            </li>
          ))}
        </ul>
      ))}
    </div>
  )
}
