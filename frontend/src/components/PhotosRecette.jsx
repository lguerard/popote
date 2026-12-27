import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../auth'

export const MAX_PHOTOS = 4

/** Photos d'une recette sur une à quatre pages, dans l'ordre de lecture. */
export default function PhotosRecette({ photos, onChange }) {
  const { t } = useAuth()
  const champ = useRef(null)
  const [trop, setTrop] = useState(false)
  // Un lien d'aperçu par fichier, libéré dès que la liste change.
  const [liens, setLiens] = useState([])
  useEffect(() => {
    const l = photos.map(p => URL.createObjectURL(p))
    setLiens(l)
    return () => l.forEach(u => URL.revokeObjectURL(u))
  }, [photos])

  const ajouter = (e) => {
    const toutes = [...photos, ...e.target.files]
    e.target.value = '' // la même photo peut être reprise après un retrait
    setTrop(toutes.length > MAX_PHOTOS)
    onChange(toutes.slice(0, MAX_PHOTOS))
  }
  const retirer = (i) => { setTrop(false); onChange(photos.filter((_, j) => j !== i)) }
  const avancer = (i) => onChange(photos.map((p, j) => (j === i - 1 ? photos[i] : j === i ? photos[i - 1] : p)))

  return (
    <div>
      <input ref={champ} type="file" accept="image/*" multiple onChange={ajouter} className="hidden" aria-label={t('ajouter.takePhoto')} />
      {photos.length === 0 ? (
        <button type="button" onClick={() => champ.current?.click()}
          className="w-full h-48 border-2 border-dashed border-gray-200 rounded-xl flex flex-col items-center justify-center gap-3 text-gray-400 hover:border-orange-300 hover:text-orange-500 transition-colors bg-white">
          <span className="text-5xl" aria-hidden="true">📷</span>
          <span className="font-medium">{t('ajouter.takePhoto')}</span>
          <span className="text-sm">{t('ajouter.photoKinds')}</span>
        </button>
      ) : (
        <ul className="grid grid-cols-2 gap-3">
          {photos.map((p, i) => (
            <li key={liens[i] || i} className="relative rounded-xl overflow-hidden bg-gray-50 border border-gray-200">
              <img src={liens[i]} alt={t('ajouter.page', { n: i + 1 })} className="w-full aspect-[3/4] object-contain" />
              {photos.length > 1 && <span aria-hidden="true" className="absolute top-2 left-2 px-3 py-1 rounded-full bg-white text-sm font-semibold">{t('ajouter.page', { n: i + 1 })}</span>}
              <button type="button" onClick={() => retirer(i)} aria-label={t('ajouter.removePage', { n: i + 1 })}
                className="absolute top-2 right-2 w-11 h-11 grid place-items-center rounded-full bg-white text-xl text-gray-700">×</button>
              {i > 0 && (
                <button type="button" onClick={() => avancer(i)} aria-label={t('ajouter.movePage', { n: i + 1, before: i })}
                  className="absolute bottom-2 left-2 w-11 h-11 grid place-items-center rounded-full bg-white text-gray-700">←</button>
              )}
            </li>
          ))}
          {photos.length < MAX_PHOTOS && (
            <li>
              <button type="button" onClick={() => champ.current?.click()}
                className="w-full h-full min-h-32 border-2 border-dashed border-gray-200 rounded-xl text-gray-500 hover:border-orange-300 hover:text-orange-500">
                <span className="block text-3xl" aria-hidden="true">+</span>{t('ajouter.addPage')}
              </button>
            </li>
          )}
        </ul>
      )}
      {trop && <p role="alert" className="text-sm text-amber-700 mt-2">{t('ajouter.tooManyPages', { n: MAX_PHOTOS })}</p>}
    </div>
  )
}
