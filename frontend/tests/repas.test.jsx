import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { heureProposee, hhmm, organiser, prochaine } from '../src/repas'

const RECETTES = {
  1: { id: '1', title: 'Curry', servings: 4, prep_time: 15, cook_time: 40, ingredients: [], steps: [{ order: 1, text: 'Émincer.' }, { order: 2, text: 'Mijoter 25 minutes.' }] },
  2: { id: '2', title: 'Salade', servings: 2, prep_time: 10, cook_time: 0, ingredients: [], steps: [{ order: 1, text: 'Laver.' }, { order: 2, text: 'Assaisonner.' }] },
}
const markCooked = vi.fn(async (id) => RECETTES[id])
vi.mock('../src/api', () => ({
  getRecipe: async (id) => RECETTES[id],
  getRecipes: async () => Object.values(RECETTES),
  trackCookingMode: vi.fn(),
  markCooked: (...a) => markCooked(...a),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})

const le = (heure, jour = 2) => new Date(`2026-03-0${jour}T${heure}:00`)
beforeEach(() => { vi.useFakeTimers({ toFake: ['Date'] }); vi.setSystemTime(le('18:00')) })
afterEach(() => { cleanup(); vi.useRealTimers() })

it('propose midi, vingt heures, ou au plus tôt', () => {
  expect(heureProposee(55, le('10:00'))).toBe('12:30')
  expect(heureProposee(55, le('18:00'))).toBe('20:00')
  expect(heureProposee(55, le('19:32'))).toBe('20:30')
  expect(hhmm(prochaine('19:00', le('20:00')))).toBe('19:00')
  expect(prochaine('19:00', le('20:00')).getDate()).toBe(3)
})

it('fait finir les deux recettes ensemble, même en retard', () => {
  const plats = [{ id: '2', minutes: 10 }, { id: '1', minutes: 55 }]
  const a = organiser(plats, le('20:00'), le('18:00'))
  expect(a.departs.map(p => [p.id, hhmm(p.debut)])).toEqual([['1', '19:05'], ['2', '19:50']])
  expect(a.tard).toBe(false)
  const b = organiser(plats, le('20:00'), le('19:30'))
  expect(b.tard).toBe(true)
  expect([hhmm(b.pret), ...b.departs.map(p => hhmm(p.debut))]).toEqual(['20:25', '19:30', '20:15'])
})

const Adresse = () => <p data-testid="adresse">{useLocation().pathname}</p>

it('mène les deux recettes de front, avec les mêmes minuteurs', async () => {
  const { default: Repas } = await import('../src/pages/Repas')
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={['/repas?a=1&h=18:55']}>
        <Adresse />
        <Routes><Route path="/repas" element={<Repas />} /><Route path="*" element={null} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  const choix = await screen.findByRole('region', { name: 'Deuxième recette' })
  // La recette déjà choisie n'est pas proposée une seconde fois.
  fireEvent.click(await within(choix).findByRole('button', { name: /Salade/ }))
  expect(within(choix).queryByRole('button', { name: /Curry/ })).toBeNull()

  await screen.findByText('Commencer : Salade')
  expect(screen.getAllByRole('listitem').map(l => l.textContent)).toEqual(['18:00Commencer : Curry', '18:45Commencer : Salade', '18:55À table !'])
  fireEvent.click(screen.getByRole('button', { name: 'Cuisiner les deux' }))

  // Le curry d'abord ; la salade attend son heure dans les minuteurs.
  expect(await screen.findByText('Émincer.')).toBeTruthy()
  expect(screen.getByText('45m00s')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
  fireEvent.click(screen.getByRole('button', { name: /Lancer 25m/ }))

  fireEvent.click(screen.getByRole('tab', { name: 'Salade' }))
  expect(screen.getByText('Laver.')).toBeTruthy()
  expect(screen.getByText('Curry · Étape 2')).toBeTruthy()
  // Chaque recette garde son étape.
  fireEvent.click(screen.getByRole('tab', { name: 'Curry' }))
  expect(screen.getByText('Mijoter 25 minutes.')).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: '✓ Terminé !' }))
  fireEvent.click(screen.getByRole('button', { name: '✓ Marquer comme cuisinée' }))
  expect(await screen.findByText('Laver.')).toBeTruthy()
  expect(markCooked).toHaveBeenCalledWith('1', { rating: null })
  expect(screen.queryByText('Curry · Étape 2')).toBeNull()
  expect(screen.getByRole('tab', { name: '✓ Curry' })).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
  fireEvent.click(screen.getByRole('button', { name: '✓ Terminé !' }))
  fireEvent.click(screen.getByRole('button', { name: 'Sortir sans noter' }))
  await waitFor(() => expect(screen.getByTestId('adresse').textContent).toBe('/'))
  expect(markCooked).toHaveBeenCalledTimes(1)
})
