import { Routes, Route, Link, useLocation } from 'react-router-dom'
import Accueil from './pages/Accueil'
import DetailRecette from './pages/DetailRecette'
import AjouterRecette from './pages/AjouterRecette'
import ModifierRecette from './pages/ModifierRecette'
import ModeCuisine from './pages/ModeCuisine'
import ListeCourses from './pages/ListeCourses'
import Planning from './pages/Planning'
import Succes from './pages/Succes'
import Comptes from './pages/Comptes'
import Navigation from './components/Navigation'
import Connexion from './pages/Connexion'
import Frigo from './pages/Frigo'
import Repas from './pages/Repas'
import Annee from './pages/Annee'
import { Carnets, Carnet } from './pages/Carnets'
import Partage from './pages/Partage'
import PartageComptes from './pages/PartageComptes'
import Sauvegarde from './pages/Sauvegarde'
import Applis from './pages/Applis'
import { useAuth } from './auth'
import { AssistantProvider } from './assistant/Assistant'

export default function App() {
  const { user, chargement } = useAuth()
  const { pathname } = useLocation()

  // Liens partagés : lisibles sans compte, avant toute vérification de
  // session (la personne qui les ouvre n'a généralement pas de compte).
  if (pathname.startsWith('/partage/')) {
    return (
      <Routes>
        <Route path="/partage/*" element={<Partage />} />
      </Routes>
    )
  }

  // Tant que /auth/me n'a pas repondu, on n'affiche ni l'application ni
  // l'ecran de connexion : sinon ce dernier clignote a chaque
  // rechargement de page alors que la session est valide.
  if (chargement) {
    return (
      <div className="min-h-screen flex items-center justify-center text-gray-300 text-4xl">
        🍲
      </div>
    )
  }

  if (!user) return <Connexion />

  return (
    <AssistantProvider>
      <div className="min-h-screen flex flex-col">
        <Navigation />
        {/* Le bas laisse la place à la barre d'onglets et au bouton de l'assistant. */}
        <main className="flex-1 max-w-7xl mx-auto w-full px-4 pt-8 pb-[calc(var(--tabbar)+96px)]">
          <Routes>
            <Route path="/" element={<Accueil />} />
            <Route path="/recettes/:id" element={<DetailRecette />} />
            <Route path="/recettes/:id/modifier" element={<ModifierRecette />} />
            <Route path="/courses" element={<ListeCourses />} />
            <Route path="/planning" element={<Planning />} />
            <Route path="/ajouter" element={<AjouterRecette />} />
            <Route path="/succes" element={<Succes />} />
            <Route path="/frigo" element={<Frigo />} />
            <Route path="/repas" element={<Repas />} />
            <Route path="/annee" element={<Annee />} />
            <Route path="/carnets" element={<Carnets />} />
            <Route path="/carnets/:id" element={<Carnet />} />
            <Route path="/partager" element={<PartageComptes />} />
            <Route path="/sauvegarde" element={<Sauvegarde />} />
            <Route path="/applis" element={<Applis />} />
            {/* Route montee seulement pour un administrateur : sans ça,
                un non-admin verrait la page avant son erreur 403. */}
            {user.is_admin && <Route path="/comptes" element={<Comptes />} />}
            <Route path="*" element={<IntrouvablePage />} />
          </Routes>
        </main>
        <Routes>
          <Route path="/recettes/:id/cuisine" element={<ModeCuisine />} />
        </Routes>
      </div>
    </AssistantProvider>
  )
}

function IntrouvablePage() {
  const { t } = useAuth()
  return (
    <div className="text-center py-24 text-gray-400">
      <div className="text-6xl mb-4">🍽️</div>
      <p className="text-xl font-medium text-gray-500">{t('app.notFound')}</p>
      <Link to="/" className="mt-4 inline-block text-orange-600 hover:underline">{t('app.backToRecipes')}</Link>
    </div>
  )
}
