import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CATEGORIES, CATEGORY_IMAGES, categorieImage } from '../src/categories'
import CarteRecette, { ingredientsApercu } from '../src/components/CarteRecette'
import Accueil from '../src/pages/Accueil'

const apiMock = vi.hoisted(() => ({
  getRecipes: vi.fn(),
  toggleFavorite: vi.fn(),
  getMealPlans: vi.fn(),
  getShoppingItems: vi.fn(),
  getBulkThumbnailStatus: vi.fn(),
  regenerateAllThumbnails: vi.fn(),
}))

vi.mock('../src/api', () => apiMock)
vi.mock('../src/assistant/Assistant', () => ({
  useAssistant: () => ({ ouvrir: vi.fn(), setDraft: vi.fn() }),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})

const SAMPLE_RECIPES = [
  {
    id: 'r1',
    title: 'Velouté de potimarron',
    category: 'soupe',
    prep_time: 10,
    cook_time: 20,
    source_type: 'web',
    is_favorite: false,
    rating: 4,
    cook_again: true,
    thumbnail_url: null,
    ingredients: [
      { name: 'potimarron' },
      { name: 'oignon' },
      { name: 'crème fraîche' },
      { name: 'ail' },
      { name: 'noisettes' },
    ],
  },
  {
    id: 'r2',
    title: 'Bretzels maison',
    category: 'snack',
    prep_time: 20,
    cook_time: 15,
    source_type: 'video',
    is_favorite: true,
    rating: 5,
    cook_again: false,
    thumbnail_url: null,
    ingredients: [{ name: 'farine' }, { name: 'beurre' }],
  },
]

function wrap(ui, initialEntries = ['/']) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={initialEntries}>
        <Routes>
          <Route path="/" element={ui} />
          <Route path="/recettes/:id" element={<div>Fiche recette</div>} />
          <Route path="/ajouter" element={<div>Ajouter</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  localStorage.clear()
  apiMock.getRecipes.mockReset()
  apiMock.toggleFavorite.mockReset()
  apiMock.getMealPlans.mockReset()
  apiMock.getShoppingItems.mockReset()
  apiMock.getBulkThumbnailStatus.mockReset()
  apiMock.regenerateAllThumbnails.mockReset()
  apiMock.getRecipes.mockResolvedValue(SAMPLE_RECIPES)
  apiMock.toggleFavorite.mockResolvedValue({ ...SAMPLE_RECIPES[0], is_favorite: true })
  apiMock.getMealPlans.mockResolvedValue([])
  apiMock.getShoppingItems.mockResolvedValue({ items: [], aisles: [] })
  apiMock.getBulkThumbnailStatus.mockResolvedValue({
    style_version: 2,
    eligible: 2,
    up_to_date: 1,
    without_photo: 0,
    generating: 0,
    queued: 0,
  })
  apiMock.regenerateAllThumbnails.mockResolvedValue({
    style_version: 2,
    eligible: 0,
    up_to_date: 1,
    without_photo: 0,
    generating: 2,
    queued: 2,
  })
})

afterEach(() => {
  cleanup()
})

describe('categories helper', () => {
  it('fournit une image distincte pour les 9 catégories et un repli sûr', () => {
    expect(CATEGORIES).toHaveLength(9)
    expect(Object.keys(CATEGORY_IMAGES)).toEqual([
      'petit-déjeuner',
      'entrée',
      'plat',
      'dessert',
      'snack',
      'soupe',
      'apéritif',
      'boisson',
      'sauce',
    ])
    for (const cat of CATEGORIES) {
      expect(categorieImage(cat.value)).toBeTruthy()
    }
    expect(categorieImage(null)).toBe(CATEGORY_IMAGES.plat)
    expect(categorieImage('inconnue')).toBe(CATEGORY_IMAGES.plat)
  })
})

describe('CarteRecette', () => {
  it('déduplique les dessins d’ingrédients et privilégie les spécifiques', () => {
    const res = ingredientsApercu([
      { name: 'cornichon' }, // bocal (générique)
      { name: 'tomate' },
      { name: 'tomate cerise' }, // même dessin tomate
      { name: 'ail' },
      { name: 'citron' },
      { name: 'oignon' },
    ], 3)
    expect(res.items.map(i => i.key)).toEqual(['tomate', 'ail', 'citron'])
    expect(res.reste).toBe(2)
  })

  it('affiche le repli illustré sans emoji et bascule les favoris sans naviguer (grille)', async () => {
    const { container } = wrap(<CarteRecette recipe={SAMPLE_RECIPES[0]} viewMode="grid" />)
    expect(container.textContent).not.toContain('🍽️')
    expect(screen.getByText('Velouté de potimarron')).toBeTruthy()
    expect(screen.getByText('30 min')).toBeTruthy()
    expect(screen.getByText('+1')).toBeTruthy()

    const favBtn = screen.getByRole('button', { name: 'Ajouter aux favoris' })
    expect(favBtn.getAttribute('aria-pressed')).toBe('false')
    fireEvent.click(favBtn)

    await waitFor(() => expect(apiMock.toggleFavorite).toHaveBeenCalledWith('r1'))
    expect(screen.queryByText('Fiche recette')).toBeNull()
    expect(screen.getByRole('button', { name: 'Retirer des favoris' }).getAttribute('aria-pressed')).toBe('true')
  })

  it('s’affiche aussi en mode liste avec le cœur actif', () => {
    const { container } = wrap(<CarteRecette recipe={SAMPLE_RECIPES[1]} viewMode="list" />)
    expect(container.textContent).not.toContain('🍽️')
    expect(screen.getByText('Bretzels maison')).toBeTruthy()
    expect(screen.getByText('Snack')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Retirer des favoris' }).getAttribute('aria-pressed')).toBe('true')
  })
})

describe('Accueil', () => {
  it('met les recettes en premier avec ruban compact et tableau de bord repliable', async () => {
    wrap(<Accueil />)
    const heading = await screen.findByRole('heading', { name: 'Recettes', level: 1 })
    const cards = await screen.findAllByText('Velouté de potimarron')
    expect(cards.length).toBeGreaterThan(0)

    // Ruban compact « Ce soir » visible sans masquer les recettes
    expect(screen.getByText('Rien de prévu ce soir')).toBeTruthy()
    // Tableau de bord replié par défaut sous les recettes
    const dashBtn = screen.getByRole('button', { name: /Tableau de bord/ })
    expect(dashBtn.getAttribute('aria-expanded')).toBe('false')
    expect(heading.compareDocumentPosition(dashBtn) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    // Déplier le tableau de bord affiche la section planning / courses
    fireEvent.click(dashBtn)
    expect(dashBtn.getAttribute('aria-expanded')).toBe('true')
    await screen.findByRole('region', { name: 'Dîners de la semaine' })
  })

  it('filtre par catégorie peinte, raccourci ≤ 30 min, popover Filtres, vue liste et réinitialisation', async () => {
    wrap(<Accueil />)
    await screen.findAllByText('Velouté de potimarron')

    // Les 9 catégories sont présentes
    for (const label of ['Petit-déj', 'Entrée', 'Plat', 'Dessert', 'Snack', 'Soupe', 'Apéritif', 'Boisson', 'Sauce']) {
      expect(screen.getByRole('button', { name: label })).toBeTruthy()
    }

    // Raccourci ≤ 30 min
    fireEvent.click(screen.getByRole('button', { name: '≤ 30 min' }))
    await waitFor(() => expect(apiMock.getRecipes).toHaveBeenCalledWith(expect.objectContaining({ max_time: 30 })))

    // Popover Filtres -> Source Vidéo -> fermeture Échap
    fireEvent.click(screen.getByRole('button', { name: /Filtres/ }))
    const dialog = screen.getByRole('dialog', { name: 'Filtres' })
    expect(dialog).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Vidéo' }))
    await waitFor(() => expect(apiMock.getRecipes).toHaveBeenCalledWith(expect.objectContaining({ source_type: 'video', max_time: 30 })))
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(screen.queryByRole('dialog', { name: 'Filtres' })).toBeNull()

    // Bascule vue liste persistée
    fireEvent.click(screen.getByRole('button', { name: 'Vue liste' }))
    expect(localStorage.getItem('popote.accueil.vue')).toBe('list')
    expect(screen.getByRole('button', { name: 'Vue liste' }).getAttribute('aria-pressed')).toBe('true')

    // Bouton effacer recherche
    const searchInput = screen.getByRole('searchbox', { name: 'Rechercher une recette' })
    fireEvent.change(searchInput, { target: { value: 'soupe' } })
    fireEvent.click(screen.getByRole('button', { name: 'Effacer la recherche' }))
    expect(searchInput.value).toBe('')

    // Réinitialiser les filtres (2 actifs : max_time + source_type)
    fireEvent.click(screen.getByRole('button', { name: 'Réinitialiser (2)' }))
    expect(screen.queryByRole('button', { name: /Réinitialiser/ })).toBeNull()
  })

  it('affiche le bouton de réanalyse en lot quand des photos sont éligibles et le masque si tout est à jour', async () => {
    wrap(<Accueil />)
    const btn = await screen.findByRole('button', { name: 'Réanalyser 2 images' })
    fireEvent.click(btn)
    await waitFor(() => expect(apiMock.regenerateAllThumbnails).toHaveBeenCalledTimes(1))
    await screen.findByText('2 illustrations en cours…')

    cleanup()
    apiMock.getBulkThumbnailStatus.mockResolvedValue({
      style_version: 2,
      eligible: 0,
      up_to_date: 3,
      without_photo: 1,
      generating: 0,
      queued: 0,
    })
    wrap(<Accueil />)
    await screen.findAllByText('Velouté de potimarron')
    expect(screen.queryByRole('button', { name: /Réanalyser/ })).toBeNull()
  })
})
