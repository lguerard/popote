import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'

const RECETTE = {
  id: '1', title: 'Riz au lait', servings: 4, prep_time: 5, cook_time: 30, tags: [],
  ingredients: [{ quantity: '200', unit: 'g', name: 'riz' }, { quantity: '1', unit: 'l', name: 'lait' }, { name: 'une pincée de sel' }],
  steps: [{ order: 1, text: 'Verser le riz.' }, { order: 2, text: 'Ajouter le lait.' }],
}
const aujourdhui = () => {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
vi.mock('../src/api', () => ({
  getRecipe: async () => RECETTE,
  getMealPlans: async () => [{ id: 'p', date: aujourdhui(), meal_type: 'dîner', recipe_id: '1', recipe_title: 'Riz au lait' }],
  getShoppingItems: async () => ({ items: [], aisles: [] }),
  trackCookingMode: vi.fn(),
  markCooked: vi.fn(),
}))
vi.mock('../src/assistant/Assistant', () => ({ useAssistant: () => ({ ouvrir: vi.fn(), setDraft: vi.fn() }) }))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})

afterEach(cleanup)

const Adresse = () => { const { pathname, search } = useLocation(); return <p data-testid="adresse">{pathname + search}</p> }

async function ouvrir(chemin) {
  const { default: ModeCuisine } = await import('../src/pages/ModeCuisine')
  const { default: Tableau } = await import('../src/components/Tableau')
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={[chemin]}>
        <Adresse />
        <Routes>
          <Route path="/" element={<Tableau affiches={new Set(['soir'])} />} />
          <Route path="/recettes/:id/cuisine" element={<ModeCuisine />} />
          <Route path="*" element={null} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('les portions choisies sur l’accueil suivent jusqu’à la dernière étape', async () => {
  await ouvrir('/')
  const plus = await screen.findByRole('button', { name: 'Une portion de plus' })
  fireEvent.click(plus)
  fireEvent.click(plus)
  expect(screen.getByText('300 g')).toBeTruthy()
  fireEvent.click(screen.getByRole('link', { name: 'Cuisiner' }))

  // Mise en place : cochable, aux bonnes quantités.
  await screen.findByRole('heading', { name: 'Mise en place' })
  expect(screen.getByText(/Pour 6 portion/)).toBeTruthy()
  const riz = screen.getByRole('checkbox', { name: '300 g riz' })
  fireEvent.click(riz)
  expect(riz.checked).toBe(true)
  expect(screen.getByRole('checkbox', { name: 'une pincée de sel' })).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: "C'est parti" }))
  expect(screen.getByText('Verser le riz.')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
  expect(screen.getByText('1 1/2 l lait')).toBeTruthy()

  // La liste complète garde les coches, et la sortie garde les portions.
  fireEvent.click(screen.getByRole('button', { name: '📋 Ingrédients' }))
  expect(within(screen.getByRole('dialog')).getByRole('checkbox', { name: '300 g riz' }).checked).toBe(true)
  fireEvent.click(screen.getByRole('link', { name: '← Sortir' }))
  expect(screen.getByTestId('adresse').textContent).toBe('/recettes/1?x=1.5')
})

it('revient à la mise en place, sans portions dans l’adresse', async () => {
  await ouvrir('/recettes/1/cuisine')
  fireEvent.keyDown(await screen.findByRole('heading', { name: 'Mise en place' }), { key: 'ArrowRight' })
  expect(screen.getByText('200 g riz')).toBeTruthy()
  fireEvent.keyDown(window.document.body, { key: 'ArrowLeft' })
  expect(screen.getByRole('heading', { name: 'Mise en place' })).toBeTruthy()
})
