import { beforeEach, describe, expect, it } from 'vitest'
import { BLOCS, basculerBloc, enregistrerBlocs, largeurs, lireBlocs } from '../src/accueilBlocs'
import { contenuAffiche } from '../src/contenuRecette'
import { cles, translate } from '../src/i18n'
import { dessin, ingredientsEtape, ingredientsParEtape, premiereEtape } from '../src/ingredients'
import { fromRows, toRows } from '../src/lignesRecette'
import { repasDuJour } from '../src/repasDuJour'
import casRepas from '../../android/app/src/test/resources/repas-du-jour.json'
import { ambiance, teinte } from '../src/ambiance'
import casAmbiances from '../../android/app/src/test/resources/ambiances.json'
import casDessins from '../../android/app/src/test/resources/dessins.json'
import cas from '../../android/app/src/test/resources/ingredients-etapes.json'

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

describe('repas du jour (mêmes exemples que RepasDuJourTest.kt)', () => {
  it.each(casRepas)('$nom', ({ heure, prevus, onglets, choisi }) => {
    const r = repasDuJour(prevus.map(meal_type => ({ meal_type })), heure)
    expect(r.repas.map(({ type, plan }) => (plan ? type : `${type}:non`))).toEqual(onglets)
    expect(r.choisi).toBe(choisi)
  })
})

describe('décor (mêmes exemples que DecorTest.kt)', () => {
  it.each(Object.entries(casDessins))('%s : %s', (nom, attendu) => expect(dessin(nom)).toBe(attendu))
  it.each(casAmbiances.ambiances)('%s (%s min) : %j', (attendu, cook_time, etapes) =>
    expect(ambiance({ cook_time, steps: etapes.map(text => ({ text })) })).toBe(attendu))
  it.each(casAmbiances.teintes)('casserole %s : %j', (attendu, noms) => expect(teinte(noms)).toBe(attendu))
})

describe('ingrédients et étapes', () => {
  const ingredients = [
    { name: 'oignons', quantity: '2' }, { name: 'gousse d’ail', quantity: '1' }, { name: 'pois chiches' },
    { name: 'lait de coco' }, { name: 'Épinards frais' }, { name: 'sel' },
  ]
  const steps = [
    { text: 'Fais revenir l’oignon émincé et l’ail.' },
    { text: 'Ajoute les pois chiches et le lait de coco. Sale.' },
    { text: 'Hors du feu, ajoute les épinards.' },
  ]
  it('retrouve à quelle étape sert chaque ingrédient', () =>
    expect(premiereEtape(ingredients, steps)).toEqual([0, 0, 1, 1, 2, -1]))
  it('cite les ingrédients d’une étape', () => expect(ingredientsEtape(ingredients, steps[1].text)).toEqual([2, 3]))
  // Les mêmes exemples que l'appli Android (EtapesTest.kt).
  it.each(cas)('$nom', ({ ingredients, etapes, attendu }) => expect(ingredientsParEtape(ingredients, etapes)).toEqual(attendu))
  it('accepte une recette vide', () => {
    expect(premiereEtape()).toEqual([])
    expect(ingredientsEtape(undefined, undefined)).toEqual([])
  })
})
