package com.popote.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import com.popote.data.CookedDay
import com.popote.data.CuisineYear
import com.popote.data.YearCategory
import com.popote.data.YearRecipe
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AnneeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `raconte l'annee et ouvre une recette oubliee`() {
        var ouverte = ""
        val annee = CuisineYear(2026, listOf(2026, 2025), 3, 2, 1, 4.5, listOf(CookedDay("2026-01-05", 2, listOf("Curry", "Soupe"))),
            listOf(YearRecipe("s", "Soupe", count = 2)), listOf(YearCategory("plat", 2), YearCategory(null, 1)),
            listOf(YearRecipe("t", "Tarte oubliée")), 1)
        compose.setContent { Annee(annee, {}, { ouverte = it }) }
        compose.onNodeWithText("4,5 / 5").assertIsDisplayed()
        compose.onNodeWithContentDescription("Lundi 5 janvier : Curry, Soupe").performScrollTo().performClick()
        compose.onNodeWithText("Lundi 5 janvier : Curry, Soupe").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Tarte oubliée"))
        compose.onNodeWithText("Tarte oubliée").performClick()
        compose.runOnIdle { assertEquals("t", ouverte) }
    }

    @Test
    fun `une annee vide explique comment la remplir`() {
        compose.setContent { Annee(CuisineYear(2026), {}, {}) }
        compose.onNodeWithText("Rien de noté en 2026", substring = true).assertIsDisplayed()
    }
}
