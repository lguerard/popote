import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'

const ORIGINAL = {
  id: '1', title: 'Tarte aux pommes', description: 'Simple', servings: 4, prep_time: 10, cook_time: 30,
  ingredients: [{ quantity: '2', unit: 'c. à s.', name: 'sucre', notes: null, section: 'Garniture' }],
  steps: [{ order: 1, text: 'Mélanger.' }], tags: ['facile'], thumbnail_url: null,
  translation: {
    title: 'Apple tart', description: 'Easy',
    ingredients: [{ quantity: '2', unit: 'tbsp', name: 'sugar', section: 'Filling' }],
    steps: [{ order: 1, text: 'Mix.' }], tags: ['easy'],
  },
}
const updateRecipe = vi.fn(async () => ORIGINAL)
vi.mock('../src/api', () => ({
  getRecipe: async () => ORIGINAL,
  updateRecipe: (...args) => updateRecipe(...args),
  uploadThumbnail: vi.fn(),
  generateThumbnail: vi.fn(),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'en', t: (cle, vars) => translate('en', cle, vars) }) }
})

afterEach(cleanup)

it('un compte en anglais modifie et enregistre l’original, jamais la traduction', async () => {
  const { default: ModifierRecette } = await import('../src/pages/ModifierRecette')
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={['/recettes/1/modifier']}>
        <Routes>
          <Route path="/recettes/:id/modifier" element={<ModifierRecette />} />
          <Route path="*" element={null} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  fireEvent.change(await screen.findByDisplayValue('sucre'), { target: { value: 'sucre roux' } })
  expect(screen.queryByDisplayValue('sugar')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))

  await waitFor(() => expect(updateRecipe).toHaveBeenCalled())
  const [id, envoye] = updateRecipe.mock.calls[0]
  expect(id).toBe('1')
  expect(envoye).toMatchObject({ title: 'Tarte aux pommes', tags: ['facile'], steps: [{ order: 1, text: 'Mélanger.' }] })
  expect(envoye.ingredients).toEqual([
    { quantity: '2', unit: 'c. à s.', name: 'sucre roux', notes: null, section: 'Garniture' },
  ])
  expect(envoye).not.toHaveProperty('translation')
})
