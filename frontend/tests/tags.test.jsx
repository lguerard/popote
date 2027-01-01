import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const ORIGINAL = {
  id: '1',
  title: 'Tarte aux pommes',
  description: 'Simple',
  category: 'dessert',
  servings: 4,
  prep_time: 10,
  cook_time: 30,
  ingredients: [{ quantity: '2', unit: 'c. à s.', name: 'sucre', notes: null }],
  steps: [{ order: 1, text: 'Mélanger.' }],
  tags: ['facile'],
  thumbnail_url: null,
  translation: {
    title: 'Apple tart',
    description: 'Easy',
    ingredients: [{ quantity: '2', unit: 'tbsp', name: 'sugar' }],
    steps: [{ order: 1, text: 'Mix.' }],
    tags: ['easy'],
  },
}

const apiMock = vi.hoisted(() => ({
  getRecipe: vi.fn(),
  getTags: vi.fn(),
  patchRecipe: vi.fn(),
  updateRecipe: vi.fn(),
  deleteRecipe: vi.fn(),
  toggleFavorite: vi.fn(),
  analyzeNutrition: vi.fn(),
  reextractRecipe: vi.fn(),
  shareRecipe: vi.fn(),
  unshareRecipe: vi.fn(),
  generateThumbnail: vi.fn(),
  restoreThumbnail: vi.fn(),
  deleteThumbnail: vi.fn(),
  uploadThumbnail: vi.fn(),
  getCookHistory: vi.fn(),
}))

vi.mock('../src/api', () => apiMock)
vi.mock('../src/assistant/Assistant', () => ({
  BoutonAssistant: () => null,
  useAssistant: () => ({ ouvrir: vi.fn(), setDraft: vi.fn() }),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'en', t: (cle, vars) => translate('en', cle, vars) }) }
})

beforeEach(() => {
  Object.values(apiMock).forEach(fn => fn.mockReset())
  apiMock.getRecipe.mockResolvedValue(ORIGINAL)
  apiMock.getTags.mockResolvedValue([
    { tag: 'rapide', count: 3 },
    { tag: 'facile', count: 2 },
  ])
  apiMock.patchRecipe.mockImplementation(async (_id, data) => ({ ...ORIGINAL, ...data }))
  apiMock.updateRecipe.mockImplementation(async (_id, data) => ({ ...ORIGINAL, ...data }))
  apiMock.getCookHistory.mockResolvedValue([])
})

afterEach(cleanup)

function renderRoute(initialEntry, path, element) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <Routes>
          <Route path={path} element={element} />
          <Route path="*" element={null} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('inline category and tag editing', () => {
  it('DetailRecette changes category inline and edits original tags (never translated)', async () => {
    const { default: DetailRecette } = await import('../src/pages/DetailRecette')
    renderRoute('/recettes/1', '/recettes/:id', <DetailRecette />)

    // Catégorie : clic sur la pilule -> choix « snack »
    fireEvent.click(await screen.findByRole('button', { name: 'Change category' }))
    fireEvent.click(screen.getByRole('button', { name: /^snack$/i }))
    await waitFor(() => expect(apiMock.patchRecipe).toHaveBeenCalledWith('1', { category: 'snack' }))

    // Tags : ouvre l'éditeur, vérifie qu'il montre « facile » (original) et pas « easy »
    fireEvent.click(screen.getByRole('button', { name: 'Edit tags' }))
    expect(screen.getByRole('button', { name: 'Remove tag facile' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Remove tag easy' })).toBeNull()

    // Suggestion cliquable -> ajoutée directement
    fireEvent.click(await screen.findByRole('button', { name: '+ rapide' }))
    await waitFor(() => expect(apiMock.patchRecipe).toHaveBeenCalledWith('1', { tags: ['facile', 'rapide'] }))
  })

  it('ModifierRecette allows changing category and adding tags via chip input', async () => {
    const { default: ModifierRecette } = await import('../src/pages/ModifierRecette')
    renderRoute('/recettes/1/modifier', '/recettes/:id/modifier', <ModifierRecette />)

    const select = await screen.findByLabelText('Category')
    fireEvent.change(select, { target: { value: 'soupe' } })

    const input = screen.getByLabelText('Tags')
    fireEvent.change(input, { target: { value: 'végétarien' } })
    fireEvent.keyDown(input, { key: 'Enter' })

    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(apiMock.updateRecipe).toHaveBeenCalled())
    const [id, payload] = apiMock.updateRecipe.mock.calls[0]
    expect(id).toBe('1')
    expect(payload.category).toBe('soupe')
    expect(payload.tags).toEqual(['facile', 'végétarien'])
  })
})
