import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import Sauvegarde from '../src/pages/Sauvegarde'
import * as api from '../src/api'

const ETAT = {
  model: 'turbo', available: true, downloading: false, can_change: true,
  options: [{ id: 'klein', name: 'FLUX.2 klein', size_gb: 16, recommended: true }, { id: 'turbo', name: 'SDXL Turbo', size_gb: 7 }],
}
vi.mock('../src/api', async () => ({
  ...await vi.importActual('../src/api'),
  getImageModel: vi.fn(), setImageModel: vi.fn(),
  getBulkThumbnailStatus: vi.fn(async () => ({ eligible: 0, up_to_date: 1, without_photo: 0, generating: 0 })),
}))
vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ lang: 'fr', t: (cle, vars) => translate('fr', cle, vars) }) }
})
afterEach(cleanup)
const page = () => render(<QueryClientProvider client={new QueryClient()}><Sauvegarde /></QueryClientProvider>)

it("change le modèle d'images", async () => {
  api.getImageModel.mockResolvedValue(ETAT)
  api.setImageModel.mockResolvedValue({ ...ETAT, model: 'klein', downloading: true })
  page()
  const choix = await screen.findByLabelText('Modèle d’images')
  expect(choix.value).toBe('turbo')
  expect(screen.getByRole('option', { name: 'FLUX.2 klein · 16 Go · recommandé' })).toBeTruthy()
  fireEvent.change(choix, { target: { value: 'klein' } })
  await screen.findByText('Téléchargement du modèle en cours…')
  expect(api.setImageModel.mock.calls[0][0]).toBe('klein')
  expect(choix.value).toBe('klein')
})

it("ne propose rien à un compte qui n'est pas administrateur", async () => {
  api.getImageModel.mockResolvedValue({ ...ETAT, can_change: false })
  page()
  await screen.findByText(/1 à jour/)
  expect(screen.queryByLabelText('Modèle d’images')).toBeNull()
})
