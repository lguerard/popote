package com.popote.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CoursesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `range les rayons dans l'ordre du magasin`() {
        var rayons by mutableStateOf(listOf("Fruits et légumes", "Boulangerie", "Boissons"))
        compose.setContent { AisleOrderDialog(rayons, { rayons = it }, {}) }
        compose.onNodeWithContentDescription("Monter Fruits et légumes").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Monter Boissons").performClick()
        compose.onNodeWithContentDescription("Descendre Fruits et légumes").performClick()
        compose.runOnIdle { assertEquals(listOf("Boissons", "Fruits et légumes", "Boulangerie"), rayons) }
    }
}
