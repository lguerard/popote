import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import PhotosRecette from '../src/components/PhotosRecette'
import { api, submitImageExtraction } from '../src/api'

vi.mock('../src/auth', async () => {
  const { translate } = await vi.importActual('../src/i18n')
  return { useAuth: () => ({ t: (cle, vars) => translate('fr', cle, vars) }) }
})
beforeEach(() => { URL.createObjectURL = (f) => `blob:${f.name}`; URL.revokeObjectURL = () => {} })
afterEach(cleanup)

const photo = (n) => new File([n], `${n}.jpg`, { type: 'image/jpeg' })
let photos
function Essai() {
  const [p, setP] = useState([])
  photos = p.map(f => f.name[0])
  return <PhotosRecette photos={p} onChange={setP} />
}

it('réunit jusqu\'à quatre pages, dans l\'ordre choisi', () => {
  render(<Essai />)
  const choisir = (...f) => fireEvent.change(screen.getByLabelText('Prendre une photo ou importer'), { target: { files: f.map(photo) } })
  choisir('a'); choisir('b', 'c')
  expect(photos).toEqual(['a', 'b', 'c'])
  fireEvent.click(screen.getByRole('button', { name: 'Mettre la page 3 avant la page 2' }))
  expect(photos).toEqual(['a', 'c', 'b'])
  choisir('d', 'e')
  expect(photos).toEqual(['a', 'c', 'b', 'd'])
  expect(screen.getByRole('alert').textContent).toMatch(/4 photos au plus/)
  expect(screen.queryByRole('button', { name: /Ajouter une page/ })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Retirer la page 1' }))
  expect(photos).toEqual(['c', 'b', 'd'])
})

it('envoie une photo par champ « file »', async () => {
  const envoi = vi.spyOn(api, 'post').mockResolvedValue({ data: {} })
  await submitImageExtraction([photo('a'), photo('b')])
  expect(envoi.mock.calls[0][1].getAll('file').map(f => f.name)).toEqual(['a.jpg', 'b.jpg'])
})
