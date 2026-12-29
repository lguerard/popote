import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it } from 'vitest'
import VueRecette from '../src/components/VueRecette'

afterEach(cleanup)

const RECETTE = {
  title: 'Tarte aux pommes',
  thumbnail_url: '/api/uploads/tarte.png',
  ingredients: [
    { quantity: '4', unit: '', name: 'pommes' },
    { quantity: '50', unit: 'g', name: 'beurre' },
  ],
  steps: [{ order: 1, text: 'Couper les pommes.' }],
}

it("affiche une icône d'ingrédient à côté de chaque ingrédient", () => {
  const { container } = render(<VueRecette recipe={RECETTE} />)
  const icons = container.querySelectorAll('ul li img')
  expect(icons.length).toBe(2)
  icons.forEach((img) => {
    expect(img.getAttribute('src')).toBeTruthy()
  })
})

it("ouvre l'illustration en plein écran et la ferme avec Fermer ou Échap", () => {
  render(<VueRecette recipe={RECETTE} />)

  const trigger = screen.getByRole('button', { name: "Voir l'image en plein écran" })
  fireEvent.click(trigger)

  const dialog = screen.getByRole('dialog', { name: 'Tarte aux pommes' })
  expect(dialog).toBeTruthy()
  expect(dialog.querySelector('img')?.getAttribute('src')).toBe('/api/uploads/tarte.png')

  fireEvent.click(screen.getByRole('button', { name: 'Fermer' }))
  expect(screen.queryByRole('dialog')).toBeNull()

  fireEvent.click(trigger)
  expect(screen.getByRole('dialog', { name: 'Tarte aux pommes' })).toBeTruthy()

  fireEvent.keyDown(window, { key: 'Escape' })
  expect(screen.queryByRole('dialog')).toBeNull()
})
