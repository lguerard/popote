import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import Tableau from '../src/components/Tableau'

const TITRES = { 1: 'Salade', 2: 'Curry' }
vi.mock('../src/api', () => ({
  getRecipe: async (id) => ({ id, title: TITRES[id], servings: 2, tags: [], ingredients: [], steps: [] }),
  getMealPlans: async () => [['dîner', '2'], ['déjeuner', '1']]
    .map(([meal_type, recipe_id]) => ({ id: meal_type, date: '2026-03-04', meal_type, recipe_id, recipe_title: TITRES[recipe_id] })),
  getShoppingItems: async () => ({ items: [], aisles: [] }),
}))
vi.mock('../src/assistant/Assistant', () => ({ useAssistant: () => ({ ouvrir: vi.fn(), setDraft: vi.fn() }) }))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})

beforeEach(() => { vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 2, 4, 18) }) })
afterEach(() => { cleanup(); vi.useRealTimers() })

it('passe d’un repas du jour à l’autre, d’un clic ou en balayant', async () => {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter><Tableau affiches={new Set(['soir'])} /></MemoryRouter>
    </QueryClientProvider>,
  )
  // Le soir : le dîner d'abord, mais le déjeuner reste accessible.
  await screen.findByRole('heading', { name: 'Curry' })
  expect(screen.getByRole('button', { name: 'Soir', pressed: true })).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Midi' }))
  await screen.findByRole('heading', { name: 'Salade' })
  expect(screen.getByText('Ce midi · déjeuner')).toBeTruthy()

  const heros = screen.getByRole('region', { name: 'Repas prévu' })
  const balayer = (de, a) => {
    fireEvent.touchStart(heros, { touches: [{ clientX: de, clientY: 100 }] })
    fireEvent.touchEnd(heros, { changedTouches: [{ clientX: a, clientY: 110 }] })
  }
  balayer(300, 100)
  await screen.findByRole('heading', { name: 'Curry' })
  balayer(100, 130) // trop court
  expect(screen.getByRole('heading', { name: 'Curry' })).toBeTruthy()
})
