import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { toggleFavorite } from '../api'
import { useAuth } from '../auth'
import { categorieImage } from '../categories'
import { contenuAffiche } from '../contenuRecette'
import { libelleCategorie } from '../i18n'
import { dessin } from '../ingredients'
import { DessinIngredient } from './Cuisine'

const SOURCES = {
  video: 'carte.source.video',
  web: 'carte.source.web',
  text: 'carte.source.text',
  manual: 'carte.source.manual',
}

function ClockIcon({ className = 'w-3.5 h-3.5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </svg>
  )
}

function StarIcon({ className = 'w-3.5 h-3.5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="m12 2.5 2.9 6.2 6.8.8-5 4.7 1.3 6.7L12 17.6 6 20.9l1.3-6.7-5-4.7 6.8-.8L12 2.5Z" />
    </svg>
  )
}

function RepeatIcon({ className = 'w-3.5 h-3.5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="m17 2 4 4-4 4" />
      <path d="M3 11v-1a4 4 0 0 1 4-4h14" />
      <path d="m7 22-4-4 4-4" />
      <path d="M21 13v1a4 4 0 0 1-4 4H3" />
    </svg>
  )
}

function HeartIcon({ filled, className = 'w-4 h-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill={filled ? 'currentColor' : 'none'} stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8l1 1L12 21.2l7.8-7.8 1-1a5.5 5.5 0 0 0 0-7.8Z" />
    </svg>
  )
}

/** Retourne jusqu'à `max` ingrédients distincts (par dessin), en privilégiant les plus spécifiques. */
export function ingredientsApercu(ingredients, max = 4) {
  if (!Array.isArray(ingredients) || ingredients.length === 0) {
    return { items: [], reste: 0 }
  }
  const vus = new Set()
  const specifiques = []
  const generiques = []
  for (const ing of ingredients) {
    const name = (ing?.name || '').trim()
    if (!name) continue
    const key = dessin(name)
    if (vus.has(key)) continue
    vus.add(key)
    if (key === 'bocal') generiques.push({ key, name })
    else specifiques.push({ key, name })
  }
  const ordered = [...specifiques, ...generiques]
  return {
    items: ordered.slice(0, max),
    reste: Math.max(0, ordered.length - max),
  }
}

/** Carte d'une recette : vue grille ou liste avec icône de catégorie peinte, favori interactif et ingrédients clés. */
export default function CarteRecette({ recipe, viewMode = 'grid' }) {
  const { t, lang } = useAuth()
  const queryClient = useQueryClient()
  const [isFav, setIsFav] = useState(Boolean(recipe.is_favorite))

  useEffect(() => {
    setIsFav(Boolean(recipe.is_favorite))
  }, [recipe.is_favorite])

  const favMutation = useMutation({
    mutationFn: () => toggleFavorite(recipe.id),
    onMutate: () => {
      setIsFav((prev) => !prev)
    },
    onSuccess: (updated) => {
      if (typeof updated?.is_favorite === 'boolean') {
        setIsFav(updated.is_favorite)
      }
      queryClient.invalidateQueries({ queryKey: ['recipes'] })
      queryClient.invalidateQueries({ queryKey: ['recipe', recipe.id] })
    },
    onError: () => {
      setIsFav(Boolean(recipe.is_favorite))
    },
  })

  const handleToggleFavorite = (e) => {
    e.preventDefault()
    e.stopPropagation()
    if (!favMutation.isPending) {
      favMutation.mutate()
    }
  }

  const displayed = contenuAffiche(recipe)
  const { title } = displayed
  const categoryLabel = recipe.category && libelleCategorie(lang, recipe.category)
  const categoryFormatted = categoryLabel ? categoryLabel[0].toUpperCase() + categoryLabel.slice(1) : null
  const totalTime = (recipe.prep_time || 0) + (recipe.cook_time || 0)
  const source = SOURCES[recipe.source_type] && t(SOURCES[recipe.source_type])
  const apercu = ingredientsApercu(displayed.ingredients || recipe.ingredients, 4)

  const favButton = (extraClass = '') => (
    <button
      type="button"
      onClick={handleToggleFavorite}
      aria-pressed={isFav}
      aria-label={t(isFav ? 'carte.removeFavorite' : 'carte.addFavorite')}
      title={t(isFav ? 'carte.removeFavorite' : 'carte.addFavorite')}
      className={`w-9 h-9 rounded-full flex items-center justify-center transition-all focus-visible:outline focus-visible:outline-2 focus-visible:outline-orange-500 ${
        isFav
          ? 'bg-white/95 text-orange-700 shadow-sm border border-orange-200/70'
          : 'bg-gray-900/55 text-white/90 hover:bg-white hover:text-orange-700 border border-gray-200/30'
      } ${extraClass}`}
    >
      <HeartIcon filled={isFav} className="w-4 h-4" />
    </button>
  )

  const thumbnailContent = (sizeClass) => (
    recipe.thumbnail_url ? (
      <img
        src={recipe.thumbnail_url}
        alt=""
        className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
      />
    ) : (
      <div
        className="w-full h-full flex items-center justify-center bg-orange-50 relative"
        style={{
          backgroundImage: 'radial-gradient(circle at 50% 45%, rgb(255 207 134 / 0.16), transparent 68%)',
        }}
        aria-hidden="true"
      >
        <img
          src={categorieImage(recipe.category)}
          alt=""
          className={`${sizeClass} object-contain drop-shadow-md group-hover:scale-105 transition-transform duration-300`}
        />
      </div>
    )
  )

  const ingredientStrip = (className = '') => (
    apercu.items.length > 0 && (
      <div className={`flex items-center gap-1.5 ${className}`}>
        <div className="flex items-center -space-x-1.5">
          {apercu.items.map(({ key, name }) => (
            <span
              key={key}
              title={name}
              className="w-7 h-7 rounded-full bg-gray-100/95 border border-gray-200/70 flex items-center justify-center shadow-sm"
            >
              <DessinIngredient nom={name} className="w-5 h-5" />
            </span>
          ))}
        </div>
        {apercu.reste > 0 && (
          <span className="text-[11px] font-bold text-gray-500 px-1.5 py-0.5 rounded-full bg-gray-100/80">
            +{apercu.reste}
          </span>
        )}
      </div>
    )
  )

  if (viewMode === 'list') {
    return (
      <Link
        to={`/recettes/${recipe.id}`}
        className="group glass rounded-2xl p-2.5 sm:p-3 flex items-center gap-3.5 border border-transparent hover:border-orange-200 transition-all focus-visible:outline focus-visible:outline-2 focus-visible:outline-orange-500"
      >
        <div className="w-20 h-20 sm:w-24 sm:h-24 rounded-xl overflow-hidden flex-shrink-0 relative bg-orange-50">
          {thumbnailContent('w-12 h-12 sm:w-14 sm:h-14')}
          {recipe.shared_by_name && (
            <span
              className="absolute top-1.5 left-1.5 px-1.5 py-0.5 bg-gray-900/90 text-white text-[10px] font-extrabold rounded-full max-w-[90%] truncate"
              title={t('carte.sharedBy', { name: recipe.shared_by_name })}
            >
              {t('carte.from', { name: recipe.shared_by_name })}
            </span>
          )}
        </div>

        <div className="flex-1 min-w-0">
          <div className="flex items-start gap-2">
            <h3 className="font-extrabold text-gray-900 leading-snug line-clamp-2 group-hover:text-orange-700 transition-colors">
              {title}
            </h3>
          </div>
          <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs font-semibold text-gray-500">
            {totalTime > 0 && (
              <span className="inline-flex items-center gap-1">
                <ClockIcon className="w-3.5 h-3.5 text-gray-400" />
                {totalTime} min
              </span>
            )}
            {categoryFormatted && (
              <span className="text-gray-600">{categoryFormatted}</span>
            )}
            {recipe.rating > 0 && (
              <span className="inline-flex items-center gap-1 text-orange-700" title={`${recipe.rating}/5`}>
                <StarIcon className="w-3.5 h-3.5" />
                {recipe.rating}
              </span>
            )}
            {recipe.cook_again && (
              <span className="inline-flex items-center gap-1 text-green-700" title={t('carte.cookAgain')}>
                <RepeatIcon className="w-3.5 h-3.5" />
                <span className="hidden sm:inline">{t('carte.cookAgain')}</span>
              </span>
            )}
            {source && (
              <span className="px-2 py-0.5 bg-gray-100 text-gray-700 text-[11px] font-bold rounded-full">
                {source}
              </span>
            )}
          </div>
        </div>

        {ingredientStrip('hidden md:flex flex-shrink-0')}

        <div className="flex-shrink-0">
          {favButton()}
        </div>
      </Link>
    )
  }

  return (
    <Link
      to={`/recettes/${recipe.id}`}
      className="group glass rounded-2xl overflow-hidden flex flex-col border border-transparent hover:border-orange-200 transition-all focus-visible:outline focus-visible:outline-2 focus-visible:outline-orange-500"
    >
      <div className="aspect-[4/3] bg-orange-50 relative overflow-hidden">
        {thumbnailContent('w-24 h-24 sm:w-28 sm:h-28')}
        {recipe.shared_by_name && (
          <span
            className="absolute top-2.5 left-2.5 px-2.5 py-1 bg-gray-900/90 text-white text-xs font-extrabold rounded-full max-w-[68%] truncate"
            title={t('carte.sharedBy', { name: recipe.shared_by_name })}
          >
            {t('carte.from', { name: recipe.shared_by_name })}
          </span>
        )}
        <div className="absolute top-2.5 right-2.5">
          {favButton(isFav ? 'opacity-100' : 'opacity-80 sm:opacity-0 sm:group-hover:opacity-100 sm:focus-visible:opacity-100')}
        </div>
        {source && (
          <span className="absolute bottom-2.5 left-2.5 px-2.5 py-1 bg-white/90 text-gray-900 text-xs font-extrabold rounded-full shadow-sm">
            {source}
          </span>
        )}
      </div>

      <div className="p-3 sm:p-3.5 flex flex-col flex-1 gap-2">
        <h3 className="font-extrabold text-gray-900 leading-snug line-clamp-2 group-hover:text-orange-700 transition-colors">
          {title}
        </h3>

        <div className="mt-auto space-y-2">
          <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-xs font-semibold text-gray-500">
            {totalTime > 0 && (
              <span className="inline-flex items-center gap-1">
                <ClockIcon className="w-3.5 h-3.5 text-gray-400" />
                {totalTime} min
              </span>
            )}
            {categoryFormatted && <span>{categoryFormatted}</span>}
            {recipe.rating > 0 && (
              <span className="inline-flex items-center gap-0.5 text-orange-700" title={`${recipe.rating}/5`}>
                <StarIcon className="w-3.5 h-3.5" />
                {recipe.rating}
              </span>
            )}
            {recipe.cook_again && (
              <span className="inline-flex items-center text-green-700" title={t('carte.cookAgain')}>
                <RepeatIcon className="w-3.5 h-3.5" />
                <span className="sr-only">{t('carte.cookAgain')}</span>
              </span>
            )}
          </div>

          {ingredientStrip()}
        </div>
      </div>
    </Link>
  )
}
