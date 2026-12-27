import { useEffect, useState } from 'react'
import { createIntegrationToken, getIntegrations, revokeIntegrationToken } from '../api'
import { useAuth } from '../auth'

// Adresse à saisir dans NutriTrace (champ « Mealie ») : celle de cette page,
// telle que le navigateur l'atteint. Le serveur NutriTrace doit pouvoir la
// joindre lui aussi.
const adresseMealie = () => `${window.location.origin}/api/mealie`

function Copier({ texte }) {
  const { t } = useAuth()
  const [copie, setCopie] = useState(false)
  const copier = async () => {
    try {
      await navigator.clipboard.writeText(texte)
      setCopie(true)
      setTimeout(() => setCopie(false), 2000)
    } catch { /* presse-papiers indisponible : le texte reste sélectionnable */ }
  }
  return (
    <button onClick={copier} className="px-3 py-2 bg-orange-600 text-cta-ink rounded-lg hover:bg-orange-700 text-sm flex-shrink-0">
      {copie ? t('applis.copied') : t('applis.copy')}
    </button>
  )
}

function Champ({ label, valeur }) {
  return (
    <div className="space-y-1">
      <p className="text-xs font-medium text-gray-500">{label}</p>
      <div className="flex gap-2">
        <input readOnly value={valeur} onFocus={(e) => e.target.select()}
          className="min-w-0 flex-1 px-3 py-2 border border-gray-200 rounded-lg text-sm font-mono bg-gray-50" />
        <Copier texte={valeur} />
      </div>
    </div>
  )
}

export default function Applis() {
  const { t } = useAuth()
  const [etat, setEtat] = useState(null)
  const [nouveau, setNouveau] = useState(null) // jeton en clair, montré une seule fois
  const [envoi, setEnvoi] = useState(false)
  const [erreur, setErreur] = useState(null)

  const charger = () => getIntegrations().then(setEtat).catch(() => setErreur(t('applis.loadFailed')))
  useEffect(() => { charger() }, [])
  // Estimation automatique en cours : le décompte avance tout seul.
  const enAttente = etat?.analysis_pending > 0
  useEffect(() => {
    if (!enAttente) return
    const minuterie = setInterval(charger, 15000)
    return () => clearInterval(minuterie)
  }, [enAttente])

  const creer = async () => {
    if (etat?.token && !window.confirm(t('applis.replaceConfirm'))) return
    setEnvoi(true)
    setErreur(null)
    try {
      setNouveau((await createIntegrationToken()).token)
      await charger()
    } catch {
      setErreur(t('applis.createFailed'))
    } finally {
      setEnvoi(false)
    }
  }

  const revoquer = async () => {
    if (!window.confirm(t('applis.revokeConfirm'))) return
    setEnvoi(true)
    setErreur(null)
    try {
      await revokeIntegrationToken()
      setNouveau(null)
      await charger()
    } catch {
      setErreur(t('applis.revokeFailed'))
    } finally {
      setEnvoi(false)
    }
  }

  const date = (iso) => new Date(iso).toLocaleString(t('common.locale'), { dateStyle: 'medium', timeStyle: 'short' })
  const jeton = etat?.token

  return (
    <div className="max-w-2xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-gray-900">{t('applis.title')}</h1>
        <p className="text-gray-500 mt-1 text-sm">{t('applis.intro')}</p>
      </div>

      <section className="p-4 bg-white rounded-xl border border-gray-100 space-y-4">
        <h2 className="font-semibold text-gray-800">{t('applis.nutritrace')}</h2>
        <p className="text-sm text-gray-600">{t('applis.nutritraceInfo')}</p>

        {etat === null && !erreur && <p className="text-sm text-gray-400">{t('common.loading')}</p>}

        {etat && (
          <>
            <div className="text-sm rounded-lg p-3 bg-orange-50 text-orange-900 space-y-1">
              <p>{t(etat.recipes_with_nutrition > 1 ? 'applis.visibleMany' : 'applis.visibleOne', { n: etat.recipes_with_nutrition })}</p>
              {enAttente && (
                <p className="text-orange-700">
                  {t(etat.analysis_pending > 1 ? 'applis.pendingMany' : 'applis.pendingOne', { n: etat.analysis_pending })}
                </p>
              )}
              {etat.recipes_without_nutrition - (etat.analysis_pending || 0) > 0 && (() => {
                const n = etat.recipes_without_nutrition - (etat.analysis_pending || 0)
                const cle = etat.auto_analysis ? 'applis.leftover' : 'applis.hidden'
                return <p className="text-orange-700">{t(`${cle}${n > 1 ? 'Many' : 'One'}`, { n })}</p>
              })()}
            </div>

            <Champ label={t('applis.address')} valeur={adresseMealie()} />

            {nouveau ? (
              <div className="space-y-2">
                <Champ label={t('applis.token')} valeur={nouveau} />
                <p className="text-xs text-red-600">{t('applis.tokenOnce')}</p>
              </div>
            ) : jeton ? (
              <div className="text-sm text-gray-600 space-y-0.5">
                <p className="text-xs font-medium text-gray-500">{t('applis.token')}</p>
                <p>{t('applis.tokenActive', { hint: jeton.hint, date: date(jeton.created_at) })}</p>
                <p className="text-xs text-gray-400">
                  {jeton.used_at ? t('applis.lastUsed', { date: date(jeton.used_at) }) : t('applis.neverUsed')}
                </p>
              </div>
            ) : null}

            <div className="flex flex-wrap gap-2">
              <button onClick={creer} disabled={envoi}
                className="px-4 py-2 bg-orange-600 hover:bg-orange-700 disabled:opacity-50 text-cta-ink rounded-lg text-sm font-medium">
                {jeton ? t('applis.replace') : t('applis.create')}
              </button>
              {jeton && (
                <button onClick={revoquer} disabled={envoi}
                  className="px-4 py-2 bg-gray-100 hover:bg-gray-200 disabled:opacity-50 rounded-lg text-sm font-medium text-red-600">
                  {t('applis.revoke')}
                </button>
              )}
            </div>

            <div className="text-sm text-gray-600">
              <p className="font-medium text-gray-700 mb-1">{t('applis.stepsTitle')}</p>
              <ol className="list-decimal pl-5 space-y-1">
                <li>{t('applis.step1')}</li>
                <li>{t('applis.step2')}</li>
                <li>{t('applis.step3')}</li>
              </ol>
              <p className="text-xs text-gray-400 mt-2">{t('applis.readOnly')}</p>
            </div>
          </>
        )}
        {erreur && <p className="text-sm text-red-600">{erreur}</p>}
      </section>
    </div>
  )
}
