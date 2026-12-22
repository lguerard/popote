import { beforeEach, describe, expect, it } from 'vitest'
import { BLOCS, basculerBloc, enregistrerBlocs, largeurs, lireBlocs } from '../src/accueilBlocs'
import { contenuAffiche } from '../src/contenuRecette'
import { cles, translate } from '../src/i18n'
import { fromRows, toRows } from '../src/lignesRecette'

beforeEach(() => localStorage.clear())

describe('lignes du formulaire', () => {
  const recette = [
    { name: 'sel' },
    { name: 'farine', section: 'Pâte' },
    { name: 'eau', section: 'Pâte' },
    { name: 'pommes', section: 'Garniture' },
    { name: 'sucre' },
  ]
  it('fait l’aller-retour sans rien perdre', () => expect(fromRows(toRows(recette))).toEqual(recette))
  it('met un intertitre à chaque changement de section', () =>
    expect(toRows(recette).filter(r => r.isSection).map(r => r.title)).toEqual(['Pâte', 'Garniture', '']))
  it('accepte une recette sans ingrédients', () => expect(toRows()).toEqual([]))
})

describe('blocs de l’accueil', () => {
  it('affiche tout par défaut, même si le stockage est illisible', () => {
    expect([...lireBlocs()]).toEqual(BLOCS)
    localStorage.setItem('popote.accueil.masques', '{cassé')
    expect([...lireBlocs()]).toEqual(BLOCS)
  })
  it('retient les blocs masqués', () => {
    enregistrerBlocs(basculerBloc(lireBlocs(), 'frigo'))
    expect(lireBlocs().has('frigo')).toBe(false)
    enregistrerBlocs(basculerBloc(lireBlocs(), 'frigo'))
    expect([...lireBlocs()]).toEqual(BLOCS)
  })
  it('remplit chaque rangée', () => {
    expect(largeurs(new Set(BLOCS))).toEqual({ soir: 'lg:col-span-7', semaine: 'lg:col-span-5', bas: 'lg:col-span-4' })
    expect(largeurs(new Set(['soir', 'frigo']))).toMatchObject({ soir: 'lg:col-span-12', bas: 'lg:col-span-12' })
  })
})

describe('traductions', () => {
  it('a les mêmes clés en français et en anglais', () => expect(cles('en')).toEqual(cles('fr')))
  it('garde les mêmes variables', () => {
    const vars = (lang, cle) => (translate(lang, cle).match(/\{\w+\}/g) || []).sort()
    for (const cle of cles('fr')) expect(vars('en', cle), cle).toEqual(vars('fr', cle))
  })
})

it('contenuAffiche montre la traduction sans toucher à l’original', () => {
  const recette = { title: 'Tarte', tags: ['facile'], translation: { title: 'Tart', tags: ['easy'] } }
  expect(contenuAffiche(recette)).toMatchObject({ title: 'Tart', tags: ['easy'] })
  expect(recette.title).toBe('Tarte')
  expect(contenuAffiche({ title: 'Tarte' }).title).toBe('Tarte')
})
