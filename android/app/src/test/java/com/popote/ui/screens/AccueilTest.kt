package com.popote.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import com.popote.data.MealPlan
import com.popote.data.Recipe
import com.popote.data.Repas
import com.popote.ui.viewmodels.Dashboard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccueilTest {
    @get:Rule val compose = createComposeRule()

    private fun repas(type: String, titre: String) = Repas(
        type, MealPlan(titre, "2026-01-01", type, titre, null, null),
        Gson().fromJson("""{"id": "$titre", "title": "$titre", "servings": 2, "tags": [], "ingredients": [], "steps": []}""", Recipe::class.java),
    )

    @Test
    fun `passe d'un repas du jour à l'autre, d'un toucher ou en balayant`() {
        var choisi by mutableStateOf<String?>(null)
        val jour = Dashboard(repas = listOf(repas("déjeuner", "Salade"), repas("dîner", "Curry")), prochain = 1)
        compose.setContent {
            TonightHero(jour, choisi, { choisi = it }, 0.dp, 584.dp, {}, {}, { _, _ -> }, {}, {})
        }
        compose.onNodeWithText("Curry").assertIsDisplayed()
        compose.onNodeWithText("Soir").assertIsSelected()
        compose.onNodeWithText("Midi").performClick()
        compose.onNodeWithText("Salade").assertIsDisplayed()
        compose.onNodeWithText("Ce midi · déjeuner").assertIsDisplayed()
        compose.onNodeWithText("Soir").performClick()
        compose.onNodeWithText("Curry").performTouchInput { swipeRight() }
        compose.onNodeWithText("Salade").assertIsDisplayed()
    }
}
