import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import ListeCourses from '../src/pages/ListeCourses'
import * as api from '../src/api'

const LISTE = {
  aisles: ['Fruits et légumes', 'Boulangerie'], share_token: null,
  items: [
    { id: '1', name: 'Carottes', aisle: 'Fruits et légumes', recipes: [], checked: true, in_pantry: true },
    { id: '2', name: 'Pain', aisle: 'Boulangerie', recipes: [], checked: false },
  ],
}
let liste = LISTE
vi.mock('../src/api', async () => ({
  ...await vi.importActual('../src/api'),
  getShoppingItems: vi.fn(async () => liste),
  orderAisles: vi.fn(async (aisles) => (liste = { ...liste, aisles })),
  checkedToPantry: vi.fn(async () => (liste = { ...liste, items: liste.items.filter(i => !i.checked) })),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})
afterEach(cleanup)

it('range les rayons comme au magasin, et les articles cochés au frigo', async () => {
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><ListeCourses /></MemoryRouter></QueryClientProvider>)
  await screen.findByText('🧊 déjà au frigo')
  const titres = () => screen.getAllByRole('heading', { level: 2 }).map(h => h.textContent.replace(/[^\p{L} ]/gu, '').trim())
  expect(titres()).toEqual(['Fruits et légumes', 'Boulangerie'])

  fireEvent.click(screen.getByRole('button', { name: 'Rayons' }))
  expect(screen.getByRole('button', { name: 'Monter Fruits et légumes' }).disabled).toBe(true)
  fireEvent.click(screen.getByRole('button', { name: 'Monter Boulangerie' }))
  await waitFor(() => expect(titres()).toEqual(['Boulangerie', 'Fruits et légumes']))
  expect(api.orderAisles.mock.calls[0][0]).toEqual(['Boulangerie', 'Fruits et légumes'])

  fireEvent.click(screen.getByRole('button', { name: 'les ranger au frigo' }))
  await waitFor(() => expect(screen.queryByText('Carottes')).toBeNull())
})
