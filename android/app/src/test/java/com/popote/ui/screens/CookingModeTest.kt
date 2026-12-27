package com.popote.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.gson.Gson
import com.popote.data.Recipe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CookingModeTest {
    @get:Rule val compose = createComposeRule()

    private val recette = Gson().fromJson(
        """{"id": "r1", "title": "Riz au lait", "servings": 2, "tags": [],
            "ingredients": [{"name": "riz", "quantity": "100", "unit": "g"}],
            "steps": [{"order": 1, "text": "Verser le riz."}, {"order": 2, "text": "Cuire 20 min."}]}""",
        Recipe::class.java,
    )

    /** Tourner le téléphone recrée l'écran : rien ne doit se perdre. */
    @Test
    fun `garde l'étape, les coches et les minuteurs à la rotation`() {
        val etat = StateRestorationTester(compose)
        etat.setContent { CookingModeOverlay(recette, scale = 2.0, onExit = {}, onCooked = {}) }

        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("C'est parti").performClick()
        compose.onNodeWithText("200 g").assertIsDisplayed()
        compose.onNodeWithText("Étape suivante").performClick()
        compose.onNodeWithText("Lancer").performClick()

        etat.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Cuire 20 min.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Retirer le minuteur").assertIsDisplayed()
        repeat(2) { compose.onNodeWithContentDescription("Étape précédente").performClick() }
        compose.onNode(isToggleable()).assertIsOn()
    }
}
