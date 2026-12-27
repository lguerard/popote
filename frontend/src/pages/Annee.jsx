import { useState } from 'react'
import { Link } from 'react-router-dom'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { getYear } from '../api'
import { useAuth } from '../auth'
import { libelleCategorie } from '../i18n'

const deux = (n) => String(n).padStart(2, '0')

export default function Annee() {
  const { t, lang } = useAuth()
  const [annee, setAnnee] = useState(new Date().getFullYear())
  const { data, isError, isPlaceholderData } = useQuery({ queryKey: ['annee', annee], queryFn: () => getYear(annee), placeholderData: keepPreviousData })
  const nombre = (n) => n.toLocaleString(lang)

  return (
    <div className="max-w-5xl mx-auto px-4 py-6">
      <div className="flex flex-wrap items-center justify-between gap-3 mb-6">
        <h1 className="text-2xl font-bold">📊 {t('annee.title')}</h1>
        {data?.years.length > 1 && (
          <select aria-label={t('annee.year')} value={annee} onChange={e => setAnnee(+e.target.value)} className="h-11 px-3 rounded-lg border border-gray-200">
            {data.years.map(a => <option key={a} value={a}>{a}</option>)}
          </select>
        )}
      </div>
      {isError && !data && <p className="text-gray-600">{t('annee.error')}</p>}
      {data && (
        <div className={`space-y-8 transition-opacity ${isPlaceholderData ? 'opacity-50' : ''}`}>
          {data.dishes === 0 ? (
            <p className="text-gray-600">{t('annee.empty', { year: data.year })}</p>
          ) : (
            <>
              <dl className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                {[['dishes', nombre(data.dishes)], ['recipes', nombre(data.recipes)], ['discovered', nombre(data.discovered)],
                  ['rating', data.average_rating ? `${nombre(data.average_rating)} / 5` : '–']].map(([cle, valeur]) => (
                  <div key={cle} className="rounded-2xl bg-white p-4 flex flex-col-reverse justify-end">
                    <dt className="text-sm text-gray-600">{t(`annee.${cle}`)}</dt>
                    <dd className="text-3xl font-semibold" style={{ fontVariantNumeric: 'proportional-nums' }}>{valeur}</dd>
                  </div>
                ))}
              </dl>
              <Calendrier annee={data.year} jours={data.days} />
              <div className="grid gap-8 md:grid-cols-2">
                <section>
                  <h2 className="text-lg font-semibold mb-3">{t('annee.top')}</h2>
                  <Barres lignes={data.top.map(r => ({ cle: r.recipe_id, nom: r.title, lien: `/recettes/${r.recipe_id}`, valeur: r.count }))} />
                </section>
                <section>
                  <h2 className="text-lg font-semibold mb-3">{t('annee.categories')}</h2>
                  <Barres lignes={data.categories.map(c => ({ cle: c.category || '-', nom: libelleCategorie(lang, c.category) || t('annee.noCategory'), valeur: c.count }))} />
                </section>
              </div>
            </>
          )}
          {data.forgotten.length > 0 && (
            <section>
              <h2 className="text-lg font-semibold">{t('annee.forgotten')}</h2>
              <p className="text-sm text-gray-600 mb-3">{t(data.forgotten_total > 1 ? 'annee.forgottenMany' : 'annee.forgottenOne', { n: data.forgotten_total })}</p>
              <ul className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-3">
                {data.forgotten.map(r => (
                  <li key={r.recipe_id}>
                    <Link to={`/recettes/${r.recipe_id}`} className="block rounded-2xl overflow-hidden bg-white hover:bg-gray-100">
                      {r.thumbnail_url
                        ? <img src={r.thumbnail_url} alt="" loading="lazy" className="w-full aspect-[4/3] object-cover" />
                        : <span className="w-full aspect-[4/3] bg-orange-100 grid place-items-center text-4xl" aria-hidden="true">🍽️</span>}
                      <span className="block p-3 font-semibold line-clamp-2">{r.title}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>
      )}
    </div>
  )
}

/** Barres horizontales d'une seule teinte, valeur au bout. */
function Barres({ lignes }) {
  const max = Math.max(...lignes.map(l => l.valeur))
  return (
    <ul className="space-y-3">
      {lignes.map(l => (
        <li key={l.cle}>
          {l.lien ? <Link to={l.lien} className="hover:underline">{l.nom}</Link> : <span>{l.nom}</span>}
          <div className="flex items-center gap-2 mt-1">
            <div aria-hidden="true" className="h-3 rounded-r bg-[#cc7a40] min-w-1" style={{ width: `${(l.valeur / max) * 85}%` }} />
            <span className="text-sm font-semibold">{l.valeur}</span>
          </div>
        </li>
      ))}
    </ul>
  )
}

// Une teinte, du plus discret au plus vif ; contraste vérifié sur le fond.
const TEINTES = ['#8a5a34', '#cc7a40', '#ffb884']
const teinte = (n) => TEINTES[Math.min(n, 3) - 1]

/**
 * Douze petits mois : un jour cuisiné est un bouton coloré, qui dit ses plats
 * au survol, au clavier comme au toucher.
 */
function Calendrier({ annee, jours }) {
  const { t, lang } = useAuth()
  const [vu, setVu] = useState(null)
  const parJour = Object.fromEntries(jours.map(j => [j.date, j]))
  const dire = (date, options) => new Date(`${date}T12:00`).toLocaleDateString(lang === 'en' ? 'en-GB' : 'fr-FR', options)
  const phrase = (j) => `${dire(j.date, { weekday: 'long', day: 'numeric', month: 'long' })} : ${j.titles.join(', ')}`
  const choisi = vu && parJour[vu]

  return (
    <section>
      <div className="flex flex-wrap items-end justify-between gap-2 mb-2">
        <h2 className="text-lg font-semibold">{t(jours.length > 1 ? 'annee.daysMany' : 'annee.daysOne', { n: jours.length })}</h2>
        <p className="flex items-center gap-3 text-sm text-gray-600">
          {TEINTES.map((c, i) => <span key={c} className="flex items-center gap-1"><span aria-hidden="true" className="w-3 h-3 rounded-sm" style={{ background: c }} />{i === 2 ? t('annee.threeMore') : i + 1}</span>)}
          <span>{t('annee.perDay')}</span>
        </p>
      </div>
      <p aria-live="polite" className="sticky top-2 lg:top-20 z-10 min-h-12 mb-3 px-3 py-2 flex items-center rounded-xl bg-white text-sm text-gray-700">{choisi ? phrase(choisi) : t('annee.pickDay')}</p>
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-x-5 gap-y-4" onMouseLeave={() => setVu(null)}>
        {Array.from({ length: 12 }, (_, m) => {
          const vides = (new Date(annee, m, 1).getDay() + 6) % 7 // lundi en premier
          return (
            <div key={m}>
              <h3 className="text-sm text-gray-600 mb-1 capitalize">{dire(`${annee}-${deux(m + 1)}-01`, { month: 'long' })}</h3>
              <div className="grid grid-cols-7 gap-0.5">
                {Array.from({ length: new Date(annee, m + 1, 0).getDate() }, (_, d) => {
                  const date = `${annee}-${deux(m + 1)}-${deux(d + 1)}`
                  const j = parJour[date]
                  const place = d === 0 ? { gridColumnStart: vides + 1 } : {}
                  return j
                    ? <button key={d} aria-label={phrase(j)} onMouseEnter={() => setVu(date)} onFocus={() => setVu(date)} onClick={() => setVu(date)}
                        className={`aspect-square !min-h-0 rounded ${vu === date ? 'outline outline-2' : ''}`} style={{ ...place, background: teinte(j.count), outlineColor: 'rgb(var(--texte-900))' }} />
                    : <span key={d} className="aspect-square rounded bg-white" style={place} />
                })}
              </div>
            </div>
          )
        })}
      </div>
    </section>
  )
}
