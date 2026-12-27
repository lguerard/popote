import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import Annee from '../src/pages/Annee'
import * as api from '../src/api'

const ANNEE = {
  year: 2026, years: [2026, 2025], dishes: 3, recipes: 2, discovered: 1, average_rating: 4.5,
  days: [{ date: '2026-03-02', count: 2, titles: ['Curry', 'Soupe'] }, { date: '2026-05-09', count: 1, titles: ['Soupe'] }],
  top: [{ recipe_id: 's', title: 'Soupe', count: 2 }, { recipe_id: 'c', title: 'Curry', count: 1 }],
  categories: [{ category: 'soupe', count: 2 }, { category: null, count: 1 }],
  forgotten: [{ recipe_id: 't', title: 'Tarte oubliée' }], forgotten_total: 1,
}
vi.mock('../src/api', async () => ({ ...await vi.importActual('../src/api'), getYear: vi.fn() }))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})
afterEach(cleanup)
const page = () => render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><Annee /></MemoryRouter></QueryClientProvider>)

it("raconte l'année, jour par jour", async () => {
  api.getYear.mockResolvedValue(ANNEE)
  page()
  await screen.findByText('2 jours aux fourneaux')
  expect(screen.getByText('4,5 / 5')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'lundi 2 mars : Curry, Soupe' }))
  expect(screen.getByText('lundi 2 mars : Curry, Soupe')).toBeTruthy()
  expect(screen.getAllByRole('button')).toHaveLength(2) // les jours sans plat ne se touchent pas
  expect(screen.getByRole('link', { name: /Tarte oubliée/ }).getAttribute('href')).toBe('/recettes/t')
  fireEvent.change(screen.getByRole('combobox'), { target: { value: '2025' } })
  expect(api.getYear).toHaveBeenLastCalledWith(2025)
})

it('reste utile quand rien n\'a été cuisiné', async () => {
  api.getYear.mockResolvedValue({ ...ANNEE, years: [2026], dishes: 0, days: [], top: [], categories: [] })
  page()
  await screen.findByText(/Rien de noté en 2026/)
  expect(screen.getByText('Tarte oubliée')).toBeTruthy()
})
