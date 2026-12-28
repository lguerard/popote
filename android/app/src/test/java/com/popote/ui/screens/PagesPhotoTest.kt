package com.popote.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PagesPhotoTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `ordonne et retire les pages, quatre au plus`() {
        var pages by mutableStateOf(listOf("a", "b", "c", "d"))
        compose.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) { ListePages(pages, { pages = it }, {}, {}, {}) }
        }
        compose.onNodeWithText("📷 Photographier").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mettre la page 3 avant la page 2").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("a", "c", "b", "d"), pages) }
        compose.onNodeWithContentDescription("Retirer la page 1").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("c", "b", "d"), pages) }
        compose.onNodeWithText("📷 Photographier").assertExists()
        compose.onNodeWithText("Extraire depuis les 3 photos").assertExists()
    }
}
