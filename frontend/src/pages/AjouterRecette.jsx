import { useState, useRef, useEffect } from 'react'
import { useSearchParams } from 'react-router-dom'
import { submitExtraction, submitImageExtraction } from '../api'
import StatutExtraction from '../components/StatutExtraction'
import PhotosRecette from '../components/PhotosRecette'
import ImportGroupe, { countLinks } from '../components/ImportGroupe'
import { useAuth } from '../auth'

const TABS = [
  { id: 'url', label: 'ajouter.tab.url', emoji: '🔗' },
  { id: 'photo', label: 'ajouter.tab.photo', emoji: '📷' },
  { id: 'groupe', label: 'ajouter.tab.group', emoji: '📚' },
]

export default function AjouterRecette() {
  const { t } = useAuth()
  const [tab, setTab] = useState('url')
  const [input, setInput] = useState('')
  const [genererImage, setGenererImage] = useState(false)
  const [photos, setPhotos] = useState([])
  const [loading, setLoading] = useState(false)
  const [recipeId, setRecipeId] = useState(null)
  const [error, setError] = useState(null)
  const [params, setParams] = useSearchParams()
  const partageTraite = useRef(false)

  // Arrivée depuis le menu « Partager » (PWA installée, voir
  // public/manifest.json) : ?url=…&text=…&title=… Instagram et TikTok
  // mettent souvent le lien dans `text` ; le serveur en extrait l'URL.
  useEffect(() => {
    const partage = params.get('url') || params.get('text') || params.get('title')
    // La ref évite un double envoi quand React rejoue l'effet (StrictMode).
    if (!partage?.trim() || partageTraite.current) return
    partageTraite.current = true
    setParams({}, { replace: true })
    setInput(partage.trim())
    envoyer(partage.trim())
  }, []) // une seule fois, à l'ouverture

  const handleSubmitUrl = (e) => {
    e.preventDefault()
    if (input.trim()) envoyer(input.trim())
  }

  async function envoyer(texte) {
    setLoading(true); setError(null)
    try {
      const res = await submitExtraction(texte, genererImage)
      setRecipeId(res.recipe_id)
    } catch (err) {
      setError(err.response?.data?.detail || t('ajouter.submitError'))
      setLoading(false)
    }
  }

  const handleSubmitImage = async (e) => {
    e.preventDefault()
    if (!photos.length) return
    setLoading(true); setError(null)
    try {
      const res = await submitImageExtraction(photos)
      setRecipeId(res.recipe_id)
    } catch (err) {
      setError(err.response?.data?.detail || t('ajouter.ocrError'))
      setLoading(false)
    }
  }

  if (recipeId) {
    return (
      <div>
        <h1 className="text-2xl font-bold text-gray-900 mb-8">{t('ajouter.extracting')}</h1>
        <StatutExtraction recipeId={recipeId} onError={(msg) => { setRecipeId(null); setError(msg); setLoading(false) }} />
      </div>
    )
  }

  return (
    <div className="max-w-2xl">
      <h1 className="text-3xl font-bold text-gray-900 mb-6">{t('ajouter.title')}</h1>

      {/* Tabs */}
      <div className="flex gap-2 mb-6 bg-gray-100 p-1 rounded-xl w-fit">
        {TABS.map(onglet => (
          <button
            key={onglet.id}
            onClick={() => { setTab(onglet.id); setError(null) }}
            className={`flex items-center gap-2 px-4 py-2 rounded-lg text-sm font-medium transition-colors ${
              tab === onglet.id ? 'bg-white shadow-sm text-orange-700' : 'text-gray-500 hover:text-gray-700'
            }`}
          >
            {onglet.emoji} {t(onglet.label)}
          </button>
        ))}
      </div>

      {tab === 'url' && (
        <form onSubmit={handleSubmitUrl} className="space-y-4">
          <textarea
            value={input}
            onChange={(e) => setInput(e.target.value)}
            placeholder={t('ajouter.urlPlaceholder')}
            rows={6}
            className="w-full px-4 py-3 rounded-xl border border-gray-200 bg-white shadow-sm focus:outline-none focus:ring-2 focus:ring-orange-400 focus:border-transparent resize-none font-mono text-sm"
          />
          {countLinks(input) > 1 && (
            <button type="button" onClick={() => setTab('groupe')}
              className="w-full px-4 py-2 rounded-xl bg-orange-50 text-orange-800 text-sm hover:bg-orange-100">
              {t('ajouter.linksDetected', { n: countLinks(input) })}
            </button>
          )}
          {error && <div className="bg-red-50 border border-red-200 text-red-700 px-4 py-3 rounded-xl text-sm">{error}</div>}
          <label className="flex items-center gap-2.5 text-sm text-gray-600 cursor-pointer select-none">
            <input
              type="checkbox"
              checked={genererImage}
              onChange={(e) => setGenererImage(e.target.checked)}
              className="accent-orange-600 w-4 h-4 rounded"
            />
            <span>{t('ajouter.generateImageOption')}</span>
          </label>
          <button type="submit" disabled={loading || !input.trim()} className="w-full py-3 bg-orange-600 hover:bg-orange-700 disabled:opacity-50 disabled:cursor-not-allowed text-cta-ink font-semibold rounded-xl transition-colors">
            {loading ? t('envoi.sending') : t('ajouter.extract')}
          </button>
          <div className="p-4 bg-white rounded-xl border border-gray-100 grid grid-cols-2 gap-2 text-sm text-gray-500">
            <span>🎬 YouTube, TikTok, Instagram</span>
            <span>🌐 Marmiton, 750g, AllRecipes…</span>
            <span>📱 Facebook, Twitter/X, Vimeo</span>
            <span>{t('ajouter.freeText')}</span>
          </div>
        </form>
      )}

      {tab === 'groupe' && <ImportGroupe initialText={input} />}

      {tab === 'photo' && (
        <form onSubmit={handleSubmitImage} className="space-y-4">
          <PhotosRecette photos={photos} onChange={setPhotos} />
          {error && <div className="bg-red-50 border border-red-200 text-red-700 px-4 py-3 rounded-xl text-sm">{error}</div>}
          <button type="submit" disabled={loading || !photos.length} className="w-full py-3 bg-orange-600 hover:bg-orange-700 disabled:opacity-50 disabled:cursor-not-allowed text-cta-ink font-semibold rounded-xl transition-colors">
            {loading ? t('ajouter.ocrRunning') : t(photos.length > 1 ? 'ajouter.extractPhotos' : 'ajouter.extractPhoto', { n: photos.length })}
          </button>
          <p className="text-xs text-gray-400 text-center">
            {t('ajouter.ocrHint')}
          </p>
        </form>
      )}
    </div>
  )
}
