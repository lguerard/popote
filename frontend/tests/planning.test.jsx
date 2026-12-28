import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import Planning from '../src/pages/Planning'
import * as api from '../src/api'

const idee = (date, id, plus = {}) => ({ date, meal_type: 'dîner', recipe_id: id, recipe_title: id, display_title: id, recipe_thumbnail: null, total_time: 30, never_cooked: false, shares: [], uses_soon: [], ...plus })
let plans
vi.mock('../src/api', async () => ({
  ...await vi.importActual('../src/api'),
  getMealPlans: vi.fn(async () => plans),
  getMealNutrition: vi.fn(async () => ({
    days: [{ date: '2026-03-04', meals: 2, missing: 1, calories: 1420, proteins: 16, carbs: 48, fat: 18, fiber: 3 }], average: null, average_days: 0,
  })),
  createMealPlan: vi.fn(async (p) => { plans = [...plans, { ...p, id: p.date }] }),
  suggestMeals: vi.fn(async ({ exclude }) => (exclude
    ? (exclude.length < 3 ? [idee('2026-03-05', 'Tarte')] : [])
    : [idee('2026-03-05', 'Curry', { shares: ['riz'] }), idee('2026-03-06', 'Soupe')])),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})
beforeEach(() => { plans = []; vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 2, 4, 12) }) })
afterEach(() => { cleanup(); vi.useRealTimers() })

it('montre le bilan du jour et propose des repas avant de les ajouter', async () => {
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><Planning /></MemoryRouter></QueryClientProvider>)
  await screen.findByText(/^1\s420 kcal$/)
  expect(screen.getByText('1 repas sans valeurs')).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: /Remplir les jours libres/ }))
  const boite = within(screen.getByRole('dialog'))
  fireEvent.click(boite.getByRole('button', { name: '30 min' }))
  fireEvent.click(boite.getByRole('button', { name: 'Proposer des recettes' }))
  await boite.findByText('Curry')
  // Jamais les jours passés de la semaine.
  expect(api.suggestMeals.mock.calls[0][0]).toEqual({ max_weekday_minutes: 30, never_cooked: false, date_from: '2026-03-04', date_to: '2026-03-08', meal_types: ['dîner'] })
  expect(boite.getByText('30 min · en commun : riz')).toBeTruthy()

  fireEvent.click(boite.getAllByRole('button', { name: 'Une autre idée' })[0])
  await boite.findByText('Tarte')
  fireEvent.click(boite.getAllByRole('button', { name: 'Une autre idée' })[0])
  await boite.findByRole('button', { name: "Pas d'autre idée" })
  fireEvent.click(boite.getAllByRole('button', { name: 'Laisser libre' })[1])
  expect(api.createMealPlan).not.toHaveBeenCalled()

  fireEvent.click(boite.getByRole('button', { name: 'Ajouter ce repas au planning' }))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  expect(api.createMealPlan.mock.calls.map(([p]) => [p.date, p.recipe_id])).toEqual([['2026-03-05', 'Tarte']])
  await screen.findByText('Tarte')
})
