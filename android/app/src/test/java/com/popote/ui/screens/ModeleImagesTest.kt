package com.popote.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.popote.data.ImageModelOption
import com.popote.data.ImageModelStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModeleImagesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `choisit un autre modèle d'images`() {
        var choisi: String? = null
        val etat = ImageModelStatus(
            model = "petit", downloading = true, can_change = true,
            options = listOf(ImageModelOption("klein", "FLUX.2 klein", 16.0, true), ImageModelOption("petit", "SD Turbo", 2.6)),
        )
        compose.setContent { ImageModelChoice(etat, enabled = true, onChoose = { choisi = it }) }

        compose.onNodeWithText("Téléchargement du modèle en cours…").assertIsDisplayed()
        compose.onNodeWithText("SD Turbo · 2.6 Go").performClick()
        compose.onNodeWithText("FLUX.2 klein · 16 Go · recommandé").performClick()
        assertEquals("klein", choisi)
    }
}
