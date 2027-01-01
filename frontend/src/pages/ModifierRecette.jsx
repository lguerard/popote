import { useState, useEffect, useRef } from 'react'
import { useParams, useNavigate, Link } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { getRecipe, getTags, updateRecipe, uploadThumbnail, generateThumbnail, restoreThumbnail, deleteThumbnail } from '../api'
import { useAuth } from '../auth'
import { CATEGORIES, categorieImage } from '../categories'
import { libelleCategorie } from '../i18n'
import EditeurTags from '../components/EditeurTags'
import { fromRows, toRows } from '../lignesRecette'

export default function ModifierRecette() {
  const { t, lang } = useAuth()
  const { id } = useParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const { data: recipe, isLoading } = useQuery({
    queryKey: ['recipe', id],
    queryFn: () => getRecipe(id),
  })

  const { data: allTags = [] } = useQuery({
    queryKey: ['recipe-tags'],
    queryFn: () => (typeof getTags === 'function' ? getTags() : []),
  })

  const [form, setForm] = useState(null)

  useEffect(() => {
    if (recipe) setForm({ ...recipe, ingredients: toRows(recipe.ingredients), steps: toRows(recipe.steps) })
  }, [recipe])

  const updateMutation = useMutation({
    mutationFn: (data) => updateRecipe(id, data),
    onSuccess: (updated) => {
      queryClient.setQueryData(['recipe', id], updated)
      queryClient.invalidateQueries({ queryKey: ['recipes'] })
      queryClient.invalidateQueries({ queryKey: ['recipe-tags'] })
      navigate(`/recettes/${id}`)
    },
  })

  // L'image se sauvegarde a part, immediatement : c'est un upload
  // multipart, pas un champ du formulaire JSON envoye par "Enregistrer".
  const onThumbnailSaved = (updated) => {
    setForm((f) => ({
      ...f,
      thumbnail_url: updated.thumbnail_url,
      original_thumbnail_url: updated.original_thumbnail_url,
    }))
    queryClient.setQueryData(['recipe', id], updated)
    queryClient.invalidateQueries({ queryKey: ['recipes'] })
  }
  const uploadMutation = useMutation({
    mutationFn: (file) => uploadThumbnail(id, file),
    onSuccess: onThumbnailSaved,
  })
  const restoreMutation = useMutation({
    mutationFn: () => restoreThumbnail(id),
    onSuccess: onThumbnailSaved,
  })
  const deleteMutation = useMutation({
    mutationFn: () => deleteThumbnail(id),
    onSuccess: onThumbnailSaved,
  })

  // La génération tourne en arrière-plan côté serveur (le premier appel
  // doit télécharger un modèle de plusieurs Go avant de générer quoi que
  // ce soit — trop long pour une réponse HTTP classique) : on lance la
  // tâche puis on interroge la recette jusqu'à ce qu'elle ait fini,
  // même principe que le suivi d'extraction.
  const [isGenerating, setIsGenerating] = useState(false)
  const [generateError, setGenerateError] = useState(null)
  const startMutation = useMutation({
    mutationFn: () => generateThumbnail(id),
    onSuccess: () => { setGenerateError(null); setIsGenerating(true) },
  })

  useEffect(() => {
    if (recipe?.thumbnail_generating) setIsGenerating(true)
  }, [recipe])

  useEffect(() => {
    if (!isGenerating) return undefined
    const interval = setInterval(async () => {
      try {
        const updated = await getRecipe(id)
        if (!updated.thumbnail_generating) {
          clearInterval(interval)
          setIsGenerating(false)
          if (updated.thumbnail_error) setGenerateError(updated.thumbnail_error)
          else onThumbnailSaved(updated)
        }
      } catch {
        clearInterval(interval)
        setIsGenerating(false)
      }
    }, 2000)
    return () => clearInterval(interval)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isGenerating, id])

  const fileRef = useRef(null)
  const handlePickImage = (e) => {
    const file = e.target.files[0]
    e.target.value = '' // permet de reselectionner le meme fichier ensuite
    if (file) uploadMutation.mutate(file)
  }

  if (isLoading || !form) return <div className="text-gray-400 py-12 text-center">{t('common.loading')}</div>

  const set = (field) => (e) => setForm((f) => ({ ...f, [field]: e.target.value }))

  // Ingrédients et étapes sont des lignes : éléments ou intertitres de
  // section (« Pâte »), qui s'appliquent aux éléments qui les suivent.
  const setRow = (list, i, field) => (e) => setForm((f) => {
    const rows = [...f[list]]
    rows[i] = { ...rows[i], [field]: e.target.value }
    return { ...f, [list]: rows }
  })
  const addRow = (list, row) => setForm((f) => ({ ...f, [list]: [...f[list], row] }))
  const removeRow = (list, i) => setForm((f) => ({ ...f, [list]: f[list].filter((_, idx) => idx !== i) }))

  const setIngredient = (i, field) => setRow('ingredients', i, field)
  const addIngredient = () => addRow('ingredients', { quantity: '', unit: '', name: '', notes: '' })
  const removeIngredient = (i) => removeRow('ingredients', i)
  const setStep = (i) => setRow('steps', i, 'text')
  const addStep = () => addRow('steps', { text: '' })
  const removeStep = (i) => removeRow('steps', i)
  const addSection = (list) => addRow(list, { isSection: true, title: '' })
  const stepNumbers = numberItems(form.steps)

  const handleSubmit = (e) => {
    e.preventDefault()
    updateMutation.mutate({
      title: form.title,
      description: form.description,
      servings: form.servings ? Number(form.servings) : null,
      prep_time: form.prep_time ? Number(form.prep_time) : null,
      cook_time: form.cook_time ? Number(form.cook_time) : null,
      category: form.category || null,
      ingredients: fromRows(form.ingredients),
      steps: fromRows(form.steps).map((step, i) => ({ ...step, order: i + 1 })),
      tags: typeof form.tags === 'string' ? form.tags.split(',').map(tag => tag.trim()).filter(Boolean) : form.tags,
      thumbnail_url: form.thumbnail_url,
    })
  }

  const labelCls = 'block text-sm font-medium text-gray-700 mb-1'
  // Sans w-full, pour les lignes d'ingrédients : un w-16 ajouté à w-full
  // perd (Tailwind émet w-full après), et le nom, en flex-1, tombait à zéro.
  const fieldCls = 'px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-orange-400 text-sm'
  const inputCls = 'w-full ' + fieldCls

  return (
    <form onSubmit={handleSubmit} className="max-w-2xl space-y-6">
      <div className="flex items-center gap-4">
        <Link to={`/recettes/${id}`} className="text-sm text-orange-600 hover:underline">{t('modifier.cancel')}</Link>
        <h1 className="text-2xl font-bold text-gray-900">{t('modifier.title')}</h1>
      </div>

      <div>
        <label className={labelCls}>{t('modifier.image')}</label>
        <div className="flex items-start gap-4">
          <div className="w-40 aspect-video rounded-xl overflow-hidden bg-gray-100 border border-gray-200 flex-shrink-0">
            {form.thumbnail_url ? (
              <img src={form.thumbnail_url} alt="" className="w-full h-full object-cover" />
            ) : (
              <div className="w-full h-full flex items-center justify-center bg-orange-50">
                <img src={categorieImage(form.category)} alt="" className="w-14 h-14 object-contain drop-shadow-sm" />
              </div>
            )}
          </div>
          <div className="flex flex-col gap-2">
            <input ref={fileRef} type="file" accept="image/*" onChange={handlePickImage} className="hidden" />
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              disabled={uploadMutation.isPending || isGenerating || restoreMutation.isPending || deleteMutation.isPending}
              className="px-3 py-1.5 text-sm bg-gray-100 hover:bg-gray-200 rounded-lg transition-colors disabled:opacity-50"
            >
              {uploadMutation.isPending ? t('envoi.sending') : t('modifier.changeImage')}
            </button>
            <button
              type="button"
              onClick={() => startMutation.mutate()}
              disabled={uploadMutation.isPending || isGenerating || startMutation.isPending || restoreMutation.isPending || deleteMutation.isPending}
              className="px-3 py-1.5 text-sm bg-gray-100 hover:bg-gray-200 rounded-lg transition-colors disabled:opacity-50"
            >
              {isGenerating || startMutation.isPending ? t('modifier.generating') : t('modifier.generateAi')}
            </button>
            {form.original_thumbnail_url && (
              <button
                type="button"
                onClick={() => restoreMutation.mutate()}
                disabled={uploadMutation.isPending || isGenerating || startMutation.isPending || restoreMutation.isPending || deleteMutation.isPending}
                className="px-3 py-1.5 text-sm bg-gray-100 hover:bg-gray-200 rounded-lg transition-colors disabled:opacity-50"
              >
                {restoreMutation.isPending ? t('modifier.restoring') : t('modifier.restoreOriginal')}
              </button>
            )}
            {form.thumbnail_url && (
              <button
                type="button"
                onClick={() => deleteMutation.mutate()}
                disabled={uploadMutation.isPending || isGenerating || startMutation.isPending || restoreMutation.isPending || deleteMutation.isPending}
                className="px-3 py-1.5 text-sm bg-red-50 hover:bg-red-100 text-red-700 rounded-lg transition-colors disabled:opacity-50"
              >
                {deleteMutation.isPending ? t('modifier.deletingImage') : t('modifier.deleteImage')}
              </button>
            )}
            {isGenerating && (
              <p className="text-xs text-gray-400 max-w-xs">
                {t('modifier.generateHint')}
              </p>
            )}
            {(uploadMutation.isError || startMutation.isError || restoreMutation.isError || deleteMutation.isError || generateError) && (
              <p className="text-xs text-red-500 max-w-xs">
                {uploadMutation.error?.response?.data?.detail
                  || startMutation.error?.response?.data?.detail
                  || restoreMutation.error?.response?.data?.detail
                  || deleteMutation.error?.response?.data?.detail
                  || generateError
                  || t('modifier.imageError')}
              </p>
            )}
          </div>
        </div>
      </div>

      <div>
        <label className={labelCls}>{t('modifier.recipeTitle')}</label>
        <input value={form.title} onChange={set('title')} required className={inputCls} />
      </div>

      <div>
        <label className={labelCls}>{t('modifier.description')}</label>
        <textarea value={form.description || ''} onChange={set('description')} rows={3} className={inputCls} />
      </div>

      <div className="grid grid-cols-3 gap-3">
        <div>
          <label className={labelCls}>{t('modifier.servings')}</label>
          <input type="number" min="1" value={form.servings || ''} onChange={set('servings')} className={inputCls} />
        </div>
        <div>
          <label className={labelCls}>{t('modifier.prep')}</label>
          <input type="number" min="0" value={form.prep_time || ''} onChange={set('prep_time')} className={inputCls} />
        </div>
        <div>
          <label className={labelCls}>{t('modifier.cook')}</label>
          <input type="number" min="0" value={form.cook_time || ''} onChange={set('cook_time')} className={inputCls} />
        </div>
      </div>

      <div>
        <label htmlFor="modifier-categorie" className={labelCls}>{t('modifier.category')}</label>
        <select
          id="modifier-categorie"
          value={form.category || ''}
          onChange={set('category')}
          className={inputCls}
        >
          <option value="">{t('modifier.noCategory')}</option>
          {CATEGORIES.map(cat => (
            <option key={cat.value} value={cat.value}>{libelleCategorie(lang, cat.value)}</option>
          ))}
        </select>
      </div>

      <div>
        <label htmlFor="modifier-tags" className={labelCls}>{t('modifier.tags')}</label>
        <EditeurTags
          inputId="modifier-tags"
          tags={Array.isArray(form.tags) ? form.tags : []}
          suggestions={allTags}
          placeholder={t('modifier.tagsPlaceholder')}
          onChange={(nextTags) => setForm((f) => ({ ...f, tags: nextTags }))}
        />
      </div>

      {/* Ingrédients : sur téléphone, le nom prend sa propre ligne. */}
      <div>
        <div className="flex items-center justify-between mb-2">
          <label className={labelCls + ' mb-0'}>{t('modifier.ingredients')}</label>
          <span className="flex gap-3">
            <button type="button" onClick={() => addSection('ingredients')} className="text-sm text-gray-500 hover:underline">{t('modifier.addSection')}</button>
            <button type="button" onClick={addIngredient} className="text-sm text-orange-600 hover:underline">{t('modifier.add')}</button>
          </span>
        </div>
        <div className="space-y-2">
          {form.ingredients.map((ing, i) => ing.isSection ? (
            <SectionRow key={i} value={ing.title} onChange={setRow('ingredients', i, 'title')}
              onRemove={() => removeIngredient(i)} inputCls={inputCls} />
          ) : (
            <div key={i} className="flex flex-wrap sm:flex-nowrap gap-2 items-center max-sm:border-b max-sm:border-orange-100 max-sm:pb-3">
              <input placeholder={t('modifier.qty')} value={ing.quantity || ''} onChange={setIngredient(i, 'quantity')} className={fieldCls + ' w-16'} />
              <input placeholder={t('modifier.unit')} value={ing.unit || ''} onChange={setIngredient(i, 'unit')} className={fieldCls + ' w-20'} />
              <input placeholder={t('modifier.ingredient')} value={ing.name || ''} onChange={setIngredient(i, 'name')} className={fieldCls + ' order-first basis-full sm:order-none sm:basis-0 flex-1 min-w-0'} required />
              <input placeholder={t('modifier.notes')} value={ing.notes || ''} onChange={setIngredient(i, 'notes')} className={fieldCls + ' flex-1 min-w-0 sm:flex-none sm:w-28'} />
              <button type="button" onClick={() => removeIngredient(i)} className="text-red-400 hover:text-red-600 text-lg">×</button>
            </div>
          ))}
        </div>
      </div>

      {/* Étapes */}
      <div>
        <div className="flex items-center justify-between mb-2">
          <label className={labelCls + ' mb-0'}>{t('modifier.steps')}</label>
          <span className="flex gap-3">
            <button type="button" onClick={() => addSection('steps')} className="text-sm text-gray-500 hover:underline">{t('modifier.addSection')}</button>
            <button type="button" onClick={addStep} className="text-sm text-orange-600 hover:underline">{t('modifier.add')}</button>
          </span>
        </div>
        <div className="space-y-2">
          {form.steps.map((step, i) => step.isSection ? (
            <SectionRow key={i} value={step.title} onChange={setRow('steps', i, 'title')}
              onRemove={() => removeStep(i)} inputCls={inputCls} />
          ) : (
            <div key={i} className="flex gap-2 items-start">
              <span className="w-7 h-7 bg-orange-100 text-orange-700 rounded-full flex items-center justify-center text-sm font-bold flex-shrink-0 mt-1.5">
                {stepNumbers[i]}
              </span>
              <textarea
                value={step.text}
                onChange={setStep(i)}
                rows={2}
                className={inputCls + ' flex-1 resize-none'}
                required
              />
              <button type="button" onClick={() => removeStep(i)} className="text-red-400 hover:text-red-600 text-lg mt-1">×</button>
            </div>
          ))}
        </div>
      </div>

      <button
        type="submit"
        disabled={updateMutation.isPending}
        className="w-full py-3 bg-orange-600 hover:bg-orange-700 disabled:opacity-50 text-cta-ink font-semibold rounded-xl transition-colors"
      >
        {updateMutation.isPending ? t('detail.saving') : t('modifier.saveChanges')}
      </button>
    </form>
  )
}

// Numéros des étapes (les intertitres ne comptent pas).
function numberItems(rows) {
  let n = 0
  return rows.map((row) => (row.isSection ? null : ++n))
}

function SectionRow({ value, onChange, onRemove, inputCls }) {
  const { t } = useAuth()
  return (
    <div className="flex gap-2 items-center pt-2">
      <input value={value} onChange={onChange} placeholder={t('modifier.sectionPlaceholder')}
        className={inputCls + ' flex-1 font-semibold uppercase tracking-wide text-orange-700 bg-orange-50'} />
      <button type="button" onClick={onRemove} title={t('modifier.removeSection')}
        className="text-red-400 hover:text-red-600 text-lg">×</button>
    </div>
  )
}
