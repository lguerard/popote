import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { browserSupportsWebAuthn, startRegistration } from '@simplewebauthn/browser'
import { deletePasskey, finishPasskeyRegistration, listPasskeys, startPasskeyRegistration } from '../api'
import { useAuth } from '../auth'

const NAV = [
  { to: '/', label: 'nav.recipes', emoji: '🍽️' },
  { to: '/frigo', label: 'nav.fridge', emoji: '🧊', title: 'nav.fridgeTitle' },
  { to: '/carnets', label: 'nav.collections', emoji: '📚' },
  { to: '/planning', label: 'nav.planning', emoji: '📅' },
  { to: '/courses', label: 'nav.shopping', emoji: '🛒' },
  { to: '/partager', label: 'nav.share', emoji: '👥', title: 'nav.shareTitle' },
  { to: '/annee', label: 'nav.year', emoji: '📊', title: 'nav.yearTitle' },
  { to: '/succes', label: 'nav.achievements', emoji: '🏆' },
]

// Menu du bouton de compte : passkeys, applis connectées et déconnexion.
function MenuCompte() {
  const { user, deconnexion, t } = useAuth()
  const [ouvert, setOuvert] = useState(false)
  const [passkeys, setPasskeys] = useState(null)
  const [nom, setNom] = useState('')
  const [erreur, setErreur] = useState(null)
  const [envoi, setEnvoi] = useState(false)
  const zone = useRef(null)

  useEffect(() => {
    if (!ouvert) return
    setErreur(null)
    rafraichir()
    function fermer(e) { if (!zone.current?.contains(e.target)) setOuvert(false) }
    document.addEventListener('mousedown', fermer)
    return () => document.removeEventListener('mousedown', fermer)
  }, [ouvert])

  function rafraichir() {
    return listPasskeys().then(setPasskeys).catch(() => setErreur(t('passkeys.loadFailed')))
  }

  async function ajouter() {
    setErreur(null)
    setEnvoi(true)
    try {
      const { options, challenge_id } = await startPasskeyRegistration()
      let credential
      try {
        credential = await startRegistration({ optionsJSON: options })
      } catch (err) {
        setErreur(
          err?.code === 'ERROR_AUTHENTICATOR_PREVIOUSLY_REGISTERED' ? t('passkeys.alreadyRegistered')
            : err?.name === 'NotAllowedError' ? t('passkeys.cancelled')
              : t('passkeys.unsupported'),
        )
        return
      }
      await finishPasskeyRegistration({ challenge_id, credential, label: nom.trim() || null })
      setNom('')
      await rafraichir()
    } catch (err) {
      setErreur(err?.response?.status === 409 ? t('passkeys.alreadyRegistered') : t('passkeys.addFailed'))
    } finally {
      setEnvoi(false)
    }
  }

  async function supprimer(id) {
    setErreur(null)
    try {
      await deletePasskey(id)
      await rafraichir()
    } catch {
      setErreur(t('passkeys.deleteFailed'))
    }
  }

  return (
    <div ref={zone} className="relative flex-shrink-0">
      <button
        onClick={() => setOuvert(o => !o)}
        title={t('nav.loggedInAs', { name: user?.display_name || '' })}
        aria-label={t('nav.loggedInAs', { name: user?.display_name || '' })} aria-expanded={ouvert}
        className={`flex items-center justify-center gap-1.5 h-12 min-w-12 px-3 rounded-full font-semibold text-sm hover:bg-gray-100 ${
          ouvert ? 'bg-gray-100' : 'glass lg:bg-none lg:bg-transparent lg:shadow-none text-gray-600'
        }`}
      >
        <span>👤</span>
        <span className="hidden 2xl:block">{user?.display_name}</span>
      </button>
      {ouvert && (
        <div className="absolute right-0 mt-2 w-72 max-w-[calc(100vw-2rem)] bg-white rounded-xl border border-gray-100 shadow-lg p-4 z-50 text-sm">
          <p className="font-medium text-gray-800 truncate">{user?.display_name}</p>
          <p className="text-xs text-gray-400 truncate mb-3">{user?.email}</p>

          <p className="font-medium text-gray-700 mb-1">{t('passkeys.title')}</p>
          <p className="text-xs text-gray-400 mb-2">{t('passkeys.hint')}</p>
          {passkeys === null ? (
            <p className="text-xs text-gray-400">{t('common.loading')}</p>
          ) : passkeys.length === 0 ? (
            <p className="text-xs text-gray-400">{t('passkeys.none')}</p>
          ) : (
            <ul className="space-y-1 mb-2">
              {passkeys.map(p => (
                <li key={p.id} className="flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate text-gray-700">{p.device_label || t('passkeys.unnamed')}</p>
                    <p className="text-xs text-gray-400">
                      {t('passkeys.addedOn', { date: new Date(p.created_at).toLocaleDateString(t('common.locale')) })}
                    </p>
                  </div>
                  <button
                    onClick={() => supprimer(p.id)}
                    title={t('passkeys.remove')}
                    className="text-xs text-red-500 hover:underline flex-shrink-0"
                  >
                    {t('common.delete')}
                  </button>
                </li>
              ))}
            </ul>
          )}

          {browserSupportsWebAuthn() ? (
            <div className="flex gap-2 mt-2">
              <input
                value={nom} onChange={e => setNom(e.target.value)} maxLength={100}
                placeholder={t('passkeys.labelPlaceholder')}
                className="min-w-0 flex-1 px-2 py-1 border border-gray-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-orange-300"
              />
              <button
                onClick={ajouter} disabled={envoi}
                className="px-2 py-1 rounded-lg bg-orange-100 text-orange-700 text-xs font-medium hover:bg-orange-200 disabled:opacity-50 flex-shrink-0"
              >
                {envoi ? t('passkeys.adding') : t('passkeys.add')}
              </button>
            </div>
          ) : (
            <p className="text-xs text-gray-400 mt-2">{t('passkeys.unsupported')}</p>
          )}
          {erreur && <p className="text-xs text-red-600 bg-red-50 rounded-lg px-2 py-1 mt-2">{erreur}</p>}

          <Link
            to="/applis"
            onClick={() => setOuvert(false)}
            className="mt-4 flex items-center justify-between rounded-lg px-2 py-1.5 text-gray-700 hover:bg-orange-50 hover:text-orange-700"
          >
            <span>🔌 {t('applis.menu')}</span>
            <span className="text-gray-400">›</span>
          </Link>

          <button
            onClick={deconnexion}
            className="mt-4 w-full py-1.5 rounded-lg border border-gray-200 text-gray-600 hover:bg-gray-50"
          >
            {t('passkeys.logout')}
          </button>
        </div>
      )}
    </div>
  )
}

const actif = (to, pathname) => (to === '/' ? pathname === '/' : pathname.startsWith(to))

// Téléphone : quatre onglets et « Plus » en bas, sous le pouce ; le reste
// du menu s'ouvre depuis « Plus ». Ordinateur : une seule barre, en haut.
const ONGLETS = ['/', '/planning', '/courses']

function BarreBas({ liens }) {
  const { pathname } = useLocation()
  const { t, lang, changerLangue } = useAuth()
  const [ouvert, setOuvert] = useState(false)
  useEffect(() => setOuvert(false), [pathname])
  useEffect(() => {
    if (!ouvert) return
    const fermer = (e) => { if (e.key === 'Escape') setOuvert(false) }
    document.addEventListener('keydown', fermer)
    return () => document.removeEventListener('keydown', fermer)
  }, [ouvert])

  const autres = liens.filter(l => !ONGLETS.includes(l.to))
  const onglets = liens.filter(l => ONGLETS.includes(l.to))
  const plusActif = ouvert || autres.some(l => actif(l.to, pathname))
  const onglet = (on) => `flex-1 min-w-0 h-16 flex flex-col items-center justify-center gap-1 text-xs font-semibold ${on ? 'text-orange-600' : 'text-gray-600'}`

  return (
    <div className="lg:hidden print:hidden">
      {ouvert && (
        <>
          <button aria-label={t('nav.close')} onClick={() => setOuvert(false)} className="fixed inset-0 z-40 w-full bg-black/50" />
          <div className="glass-bar fixed inset-x-2 z-50 rounded-2xl p-2 grid grid-cols-2 gap-2"
            style={{ bottom: 'calc(var(--tabbar) + 8px + env(safe-area-inset-bottom))' }}>
            {autres.map(({ to, label, emoji }) => (
              <Link key={to} to={to} onClick={() => setOuvert(false)}
                className={`h-14 px-4 flex items-center gap-3 rounded-xl font-semibold ${actif(to, pathname) ? 'bg-cta text-cta-ink' : 'bg-gray-100'}`}>
                <span aria-hidden="true">{emoji}</span><span className="truncate">{t(label)}</span>
              </Link>
            ))}
            <button onClick={() => { setOuvert(false); changerLangue(lang === 'en' ? 'fr' : 'en').catch(() => {}) }}
              className="h-14 px-4 flex items-center gap-3 rounded-xl font-semibold bg-gray-100">
              <span aria-hidden="true">🌐</span><span>{t('nav.language')}</span>
            </button>
          </div>
        </>
      )}
      <nav aria-label="Popote" className="glass-bar fixed inset-x-0 bottom-0 z-40 flex"
        style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
        {onglets.map(({ to, label, emoji }) => (
          <Link key={to} to={to} aria-current={actif(to, pathname) ? 'page' : undefined} className={onglet(actif(to, pathname) && !ouvert)}>
            <span className="text-xl" aria-hidden="true">{emoji}</span><span className="truncate max-w-full">{t(label)}</span>
          </Link>
        ))}
        <Link to="/ajouter" aria-current={pathname === '/ajouter' ? 'page' : undefined} className={`${onglet(pathname === '/ajouter' && !ouvert)} order-none`}>
          <span className="w-8 h-6 grid place-items-center rounded-full bg-cta text-cta-ink text-xl font-bold" aria-hidden="true">+</span>
          <span className="truncate max-w-full">{t('nav.add')}</span>
        </Link>
        <button onClick={() => setOuvert(o => !o)} aria-expanded={ouvert} className={onglet(plusActif)}>
          <span className="text-xl" aria-hidden="true">☰</span><span>{t('nav.more')}</span>
        </button>
      </nav>
    </div>
  )
}

export default function Navigation() {
  const { pathname } = useLocation()
  const { user, t, lang, changerLangue } = useAuth()
  const liens = [
    ...NAV,
    ...(user?.is_admin ? [{ to: '/comptes', label: 'nav.accounts', emoji: '🔑', title: 'nav.accountsTitle' }] : []),
    { to: '/sauvegarde', label: 'nav.backup', emoji: '💾', title: 'nav.backupTitle' },
  ]
  return (
    <>
      <nav className="relative z-30 lg:sticky lg:top-0 lg:z-40 lg:p-2 print:hidden">
        <div className="max-w-7xl mx-auto px-4 h-16 flex items-center justify-between gap-2 lg:glass-bar lg:rounded-full">
          <Link to="/" className="flex items-center gap-2 font-display text-2xl font-semibold flex-shrink-0">
            <span aria-hidden="true">🥘</span>
            <span className="lg:hidden xl:block">Popote</span>
          </Link>
          <div className="hidden lg:flex items-center gap-1 min-w-0">
            {liens.map(({ to, label, title }) => (
              <Link
                key={to}
                to={to}
                title={t(title || label)}
                aria-current={actif(to, pathname) ? 'page' : undefined}
                className={`flex items-center h-12 px-2 xl:px-3 rounded-full text-sm font-semibold transition-colors ${
                  actif(to, pathname) ? 'bg-ink text-nuit' : 'text-gray-600 hover:bg-gray-100'
                }`}
              >
                {t(label)}
              </Link>
            ))}
          </div>
          <div className="flex items-center gap-1 flex-shrink-0">
            <MenuCompte />
            <button
              onClick={() => changerLangue(lang === 'en' ? 'fr' : 'en').catch(() => {})}
              title={t('nav.switchLanguage')}
              className="hidden lg:block h-12 px-3 rounded-full text-sm font-semibold text-gray-600 hover:bg-gray-100"
            >
              {lang === 'en' ? 'FR' : 'EN'}
            </button>
            <Link to="/ajouter" className="hidden lg:flex items-center whitespace-nowrap h-12 px-5 rounded-full bg-cta text-cta-ink font-bold hover:bg-orange-300 transition-colors">
              + {t('nav.add')}
            </Link>
          </div>
        </div>
      </nav>
      <BarreBas liens={liens} />
    </>
  )
}
