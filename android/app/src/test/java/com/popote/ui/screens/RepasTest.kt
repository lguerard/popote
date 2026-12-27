package com.popote.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.gson.Gson
import com.popote.data.Minuteurs
import com.popote.data.Organisation
import com.popote.data.Recipe
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class RepasTest {
    @get:Rule val compose = createComposeRule()

    private fun recette(id: String, titre: String, minutes: Int, vararg etapes: String) = Gson().fromJson(
        """{"id": "$id", "title": "$titre", "servings": 2, "cook_time": $minutes, "tags": [], "ingredients": [],
            "steps": [${etapes.joinToString { """{"order": 1, "text": "$it"}""" }}]}""", Recipe::class.java)
    private val plats = listOf(
        Plat(recette("1", "Curry", 55, "Émincer.", "Mijoter.")), Plat(recette("2", "Salade", 10, "Laver.", "Assaisonner.")))

    @Before
    fun vide() {
        Minuteurs.oublier()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun preparer(etat: EtatRepas, onCuisiner: (Organisation) -> Unit = {}) = compose.setContent {
        PreparerRepas(etat, emptyList(), LocalDateTime.parse("2026-03-02T18:00"), onChercher = {}, onChoisir = { _, _ -> },
            onPlat = { _, _ -> }, onHeure = {}, onCuisiner = onCuisiner)
    }

    @Test
    fun `dit quand commencer chaque recette`() {
        var organisation: Organisation? = null
        preparer(EtatRepas(plats, LocalTime.of(19, 0))) { organisation = it }
        listOf("18:05", "Commencer : Curry", "18:50", "Commencer : Salade", "À table !").forEach {
            compose.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Cuisiner les deux").performScrollTo().performClick()
        assertEquals(listOf(0, 1), organisation?.departs?.map { it.rang })
    }

    @Test
    fun `sans duree, demande de l'indiquer`() {
        preparer(EtatRepas(listOf(plats[0], plats[1].copy(minutes = 0))))
        compose.onNodeWithText("Indique la durée de chaque recette pour savoir quand commencer.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cuisiner les deux").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `chaque recette garde son etape, les minuteurs sont communs`() {
        val finis = mutableListOf<Triple<Int, Boolean, Int?>>()
        compose.setContent {
            var devant by remember { mutableIntStateOf(0) }
            DeuxRecettes(plats, devant, { devant = it }, emptySet(), onExit = {}) { rang, notee, note -> finis += Triple(rang, notee, note) }
        }
        Minuteurs.lancer(RuntimeEnvironment.getApplication(), "1", "Curry", "Étape 2", 600)
        compose.onNodeWithText("Étape suivante").performClick()
        compose.onNodeWithText("Mijoter.").assertIsDisplayed()

        compose.onNodeWithText("Salade").performClick()
        compose.onNodeWithText("Laver.").assertIsDisplayed()
        compose.onNodeWithText("Curry · Étape 2", substring = true).assertExists()

        compose.onNodeWithText("Curry").performClick()
        compose.onNodeWithText("Mijoter.").assertIsDisplayed()
        compose.onNodeWithText("Terminé !").performClick()
        compose.onNodeWithText("Sortir sans noter").performClick()
        assertEquals(listOf(Triple(0, false, null)), finis)
    }
}
