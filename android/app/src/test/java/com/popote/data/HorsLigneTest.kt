package com.popote.data

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HorsLigneTest {
    @get:Rule val dossier = TemporaryFolder()
    private lateinit var copies: RecettesHorsLigne

    @Before fun preparer() { copies = RecettesHorsLigne(dossier.root.resolve("session")) }

    private fun recette(id: String, titre: String = "Recette $id", extra: String = ""): Recipe = Gson().fromJson(
        """{"id":"$id","title":"$titre","source_type":"web","ingredients":[{"name":"farine","quantity":"200","unit":"g"}],
           "steps":[{"order":1,"text":"Mélanger"}],"tags":[],"status":"done",
           "created_at":"2026-01-0$id","updated_at":"2026-01-0$id"$extra}""", Recipe::class.java)

    @Test
    fun `rien de gardé`() {
        assertNull(copies.liste())
        assertNull(copies.recette("1"))
    }

    @Test
    fun `une recette de la liste se relit en entier`() {
        copies.garderListe(listOf(recette("1"), recette("2")))
        assertEquals(recette("2"), copies.recette("2"))
        assertNull(copies.recette("3"))
    }

    @Test
    fun `la fiche ouverte après la liste l'emporte, puis une nouvelle liste`() {
        copies.garderListe(listOf(recette("1", "Avant")))
        copies.garder(recette("1", "Après"))
        assertEquals("Après", copies.recette("1")?.title)
        assertEquals(listOf("Après"), copies.liste()?.map { it.title })
        copies.garderListe(listOf(recette("1", "Encore après")))
        assertEquals("Encore après", copies.recette("1")?.title)
    }

    @Test
    fun `une recette supprimée ne revient pas`() {
        copies.garderListe(listOf(recette("1"), recette("2")))
        copies.garder(recette("1"))
        copies.oublier("1")
        assertNull(copies.recette("1"))
        assertEquals(listOf("2"), copies.liste()?.map { it.id })
    }

    @Test
    fun `un fichier abîmé est ignoré`() {
        copies.garderListe(listOf(recette("1")))
        dossier.root.resolve("session/liste.json").writeText("[{\"id\":")
        assertNull(copies.liste())
    }

    @Test
    fun `chaque session a son dossier, sans le jeton dans le nom`() {
        val cle = cleHorsLigne("https://popote.example", "jeton-a")
        assertNotEquals(cle, cleHorsLigne("https://popote.example", "jeton-b"))
        assertNotEquals(cle, cleHorsLigne("https://autre.example", "jeton-a"))
        assertTrue("jeton" !in cle)
    }

    @Test
    fun `filtres et tris comme le serveur`() {
        val tarte = recette("1", "Tarte aux Pommes", ""","rating":5,"category":"dessert","prep_time":20,"cook_time":40""")
        val creme = recette("2", "Crème brûlée", ""","is_favorite":true,"category":"dessert","cook_time":30,"cooked_count":2""")
        val oeufs = recette("3", "Œufs mimosa", ""","rating":3""")
        val toutes = listOf(tarte, creme, oeufs)
        fun ids(f: FiltreRecettes) = f.appliquer(toutes).map { it.id }

        assertEquals(listOf("3", "2", "1"), ids(FiltreRecettes()))
        assertEquals(listOf("2"), ids(FiltreRecettes(search = "creme BRU")))
        assertEquals(listOf("3"), ids(FiltreRecettes(search = "oeuf")))
        assertEquals(listOf("3", "2"), ids(FiltreRecettes(maxTime = 30)))
        assertEquals(listOf("2"), ids(FiltreRecettes(favoritesOnly = true)))
        assertEquals(listOf("3", "1"), ids(FiltreRecettes(neverCooked = true)))
        assertEquals(listOf("1", "3", "2"), ids(FiltreRecettes(sort = "rating")))
        assertEquals(listOf("2", "1"), ids(FiltreRecettes(category = "dessert")))
        assertTrue(FiltreRecettes(sort = "title").toutes)
        assertTrue(!FiltreRecettes(neverCooked = true).toutes)
    }

    @Test
    fun `la traduction s'affiche, l'original reste pour la modification`() {
        val originale = recette("1", "Crêpes", """,
            "translation":{"title":"Pancakes","ingredients":[{"name":"flour","quantity":"200","unit":"g"}]}""")
        val affichee = originale.affichee()
        assertEquals("Pancakes", affichee.title)
        assertEquals("flour", affichee.ingredients.single().name)
        assertEquals("Mélanger", affichee.steps.single().text)
        assertEquals("Crêpes", originale.title)
        val sansTraduction = recette("2")
        assertSame(sansTraduction, sansTraduction.affichee())
    }
}
