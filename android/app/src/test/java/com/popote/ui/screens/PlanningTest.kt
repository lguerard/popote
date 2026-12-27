package com.popote.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.popote.data.MealSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanningTest {
    @get:Rule val compose = createComposeRule()
    private var etat by mutableStateOf(Remplissage())
    private var ajoute = false

    private fun fenetre() = compose.setContent {
        FillWeekDialog(etat, { etat = etat.copy(criteres = it) }, {}, { etat = etat.copy(sansAutre = it) },
            { etat = etat.copy(idees = etat.idees!! - it) }, {}, { ajoute = true }, {})
    }

    @Test
    fun `choisit les criteres`() {
        fenetre()
        compose.onNodeWithText("30 min").performClick()
        compose.onNodeWithText("Seulement des recettes jamais cuisinées").performClick()
        compose.onNodeWithText("Midi").performClick()
        compose.runOnIdle { assertEquals(CriteresSemaine(setOf("dîner", "déjeuner"), 30, true), etat.criteres) }
        compose.onNodeWithText("Midi").performClick()
        compose.onNodeWithText("Soir").performClick()
        compose.onNodeWithText("Proposer des recettes").assertIsNotEnabled()
    }

    @Test
    fun `montre les idees et n'ajoute rien sans accord`() {
        val curry = MealSuggestion("2026-03-05", "dîner", "1", "Curry", "Curry", total_time = 30, shares = listOf("riz"))
        etat = Remplissage(idees = listOf(curry))
        fenetre()
        compose.onNodeWithText("Jeudi 5/3 · Soir").assertIsDisplayed()
        compose.onNodeWithText("30 min · en commun : riz").assertIsDisplayed()
        compose.onNodeWithText("Une autre idée").performClick()
        compose.onNodeWithText("Pas d'autre idée").assertIsNotEnabled()
        assertTrue(!ajoute)
        compose.onNodeWithText("Ajouter au planning (1)").performClick()
        compose.runOnIdle { assertTrue(ajoute) }
        compose.onNodeWithText("Laisser libre").performClick()
        compose.onNodeWithText("Aucune recette ne convient : essaie un temps plus long, ou ajoute des recettes.").assertIsDisplayed()
    }
}
