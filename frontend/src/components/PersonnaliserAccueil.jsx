import { useEffect, useRef, useState } from 'react'
import { BLOCS } from '../accueilBlocs'
import { useAuth } from '../auth'

/** Bouton de l'accueil qui ouvre une case à cocher par bloc. */
export default function PersonnaliserAccueil({ affiches, onBasculer }) {
  const { t } = useAuth()
  const [ouvert, setOuvert] = useState(false)
  const zone = useRef(null)

  useEffect(() => {
    if (!ouvert) return
    function fermer(e) {
      if (e.key === 'Escape' || (e.type === 'mousedown' && !zone.current?.contains(e.target))) setOuvert(false)
    }
    document.addEventListener('mousedown', fermer)
    document.addEventListener('keydown', fermer)
    return () => {
      document.removeEventListener('mousedown', fermer)
      document.removeEventListener('keydown', fermer)
    }
  }, [ouvert])

  return (
    <div ref={zone} className="relative flex-shrink-0">
      <button
        onClick={() => setOuvert(o => !o)} aria-expanded={ouvert} title={t('accueil.customize')}
        className="h-11 inline-flex items-center gap-2 rounded-full border border-orange-200 bg-white px-4 text-sm font-bold text-gray-700 hover:border-orange-400"
      >
        <span aria-hidden="true">⚙️</span>
        <span className="hidden sm:inline">{t('accueil.customize')}</span>
        <span className="sr-only sm:hidden">{t('accueil.customize')}</span>
      </button>
      {ouvert && (
        <div className="absolute right-0 mt-2 w-72 max-w-[calc(100vw-2rem)] rounded-2xl border border-gray-100 bg-white p-4 shadow-lg z-30">
          <p className="text-sm text-gray-500 mb-2">{t('accueil.customizeHint')}</p>
          {BLOCS.map(bloc => (
            <label key={bloc} className="flex items-center gap-3 min-h-11 cursor-pointer font-medium text-gray-800">
              <input type="checkbox" checked={affiches.has(bloc)} onChange={() => onBasculer(bloc)}
                className="w-5 h-5 accent-orange-600" />
              {t(`accueil.bloc.${bloc}`)}
            </label>
          ))}
        </div>
      )}
    </div>
  )
}
