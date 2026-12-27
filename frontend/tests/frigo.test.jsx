import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import Frigo from '../src/pages/Frigo'
import * as api from '../src/api'

let frigo
vi.mock('../src/api', () => ({
  getPantry: vi.fn(async () => frigo),
  addPantry: vi.fn(async (names) => (frigo = [...frigo, ...names.map(name => ({ id: name, name, use_soon: false }))])),
  updatePantry: vi.fn(async (id, data) => { frigo = frigo.map(i => (i.id === id ? { ...i, ...data } : i)) }),
  deletePantry: vi.fn(async (id) => { frigo = frigo.filter(i => i.id !== id) }),
  clearPantry: vi.fn(),
  generateShoppingItems: vi.fn(async () => ({ items: [], aisles: [] })),
  whatToCook: vi.fn(async () => [{ recipe: { id: '1', title: 'Salade' }, matched: ['tomates'], missing: ['feta'], coverage: 0.5, use_soon: ['tomates'] }]),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})

beforeEach(() => { localStorage.clear(); frigo = [] })
afterEach(cleanup)
const ouvrir = () => render(
  <QueryClientProvider client={new QueryClient()}><MemoryRouter><Frigo /></MemoryRouter></QueryClientProvider>,
)

it('reprend le frigo gardé dans le navigateur, une seule fois', async () => {
  localStorage.setItem('popote.frigo', '["tomates","œufs"]')
  ouvrir()
  await screen.findByRole('button', { name: 'œufs' })
  expect(api.addPantry).toHaveBeenCalledWith(['tomates', 'œufs'])
  expect(localStorage.getItem('popote.frigo')).toBeNull()
})

it('marque à consommer vite, retire, et cherche avec le frigo du compte', async () => {
  frigo = [{ id: 'a', name: 'tomates', use_soon: false }, { id: 'b', name: 'œufs', use_soon: false }]
  ouvrir()
  fireEvent.click(await screen.findByRole('button', { name: 'tomates' }))
  await screen.findByRole('button', { name: /tomates/, pressed: true })
  expect(api.updatePantry).toHaveBeenCalledWith('a', { use_soon: true })
  fireEvent.click(screen.getByRole('button', { name: 'Retirer œufs' }))
  await waitFor(() => expect(screen.queryByRole('button', { name: 'œufs' })).toBeNull())

  fireEvent.click(screen.getByRole('button', { name: 'Trouver des recettes' }))
  await screen.findByText('⏳ Utilise : tomates')
  expect(api.whatToCook.mock.calls[0][0]).toEqual({ assume_staples: true })

  // Ce qui manque part aux courses, à la suite de la liste.
  fireEvent.click(screen.getByRole('button', { name: "🛒 Ajouter l'ingrédient manquant aux courses" }))
  await screen.findByRole('link', { name: /Ajouté aux courses/ })
  expect(api.generateShoppingItems.mock.calls[0][0]).toEqual({ recipe_ids: ['1'], replace: false, pantry: 'skip', assume_staples: true })
})
