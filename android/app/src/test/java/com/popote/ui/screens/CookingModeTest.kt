package com.popote.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import android.Manifest
import android.os.Bundle
import android.os.Looper
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import com.google.gson.Gson
import com.popote.data.Minuteurs
import com.popote.data.TouchesVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.popote.data.Recipe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class CookingModeTest {
    @get:Rule val compose = createComposeRule()

    private val recette = Gson().fromJson(
        """{"id": "r1", "title": "Riz au lait", "servings": 2, "tags": [],
            "ingredients": [{"name": "riz", "quantity": "100", "unit": "g"}],
            "steps": [{"order": 1, "text": "Verser le riz."}, {"order": 2, "text": "Cuire 20 min."}]}""",
        Recipe::class.java,
    )

    private val coche = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)

    @Before
    fun vide() {
        Minuteurs.oublier()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun demarrerVoix() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        .apply { onInitListener.onInit(TextToSpeech.SUCCESS) }

    @Test
    fun `obeit a la voix, et n'ecoute pas ce qu'elle lit elle-meme`() {
        val appli = RuntimeEnvironment.getApplication()
        shadowOf(appli).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        compose.setContent { CookingModeOverlay(recette, onExit = {}, onCooked = {}) }
        compose.onNodeWithText("Mains libres").performScrollTo().performClick()
        compose.waitForIdle()
        val voix = demarrerVoix()
        fun attendre() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3)); compose.waitForIdle() }
        fun entendre(texte: String) {
            shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(
                Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(texte)) })
            compose.waitForIdle()
        }
        attendre()
        entendre("suivant")
        compose.onNodeWithText("Verser le riz.").assertIsDisplayed()
        assertEquals("Étape 1. Verser le riz.", voix.lastSpokenText)
        entendre("étape suivante")
        entendre("lance le minuteur")
        assertEquals(1200, Minuteurs.liste.value.single().reste)
        assertEquals("Minuteur lancé", voix.lastSpokenText)
        entendre("précédent")
        compose.onNodeWithText("Verser le riz.").assertIsDisplayed()

        // La langue manque sur le téléphone : le service habituel prend le relais.
        val premier = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        shadowOf(premier).triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        attendre()
        assertNotSame(premier, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        // Service en panne : le micro se coupe et l'écran le dit.
        repeat(5) {
            shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnError(SpeechRecognizer.ERROR_SERVER)
            attendre()
        }
        compose.onNodeWithText("La reconnaissance vocale du téléphone ne répond pas.").assertExists()
    }

    @Test
    fun `lit chaque étape et annonce la fin du minuteur`() {
        compose.setContent { CookingModeOverlay(recette, onExit = {}, onCooked = {}) }
        compose.onNodeWithText("Lecture").performClick()
        compose.waitForIdle()
        val voix = demarrerVoix()
        assertEquals("Mise en place", voix.lastSpokenText)
        compose.onNodeWithText("Relire").performClick()
        assertEquals("100 g riz", voix.lastSpokenText)
        compose.onNodeWithText("C'est parti").performClick()
        compose.waitForIdle()
        assertEquals("Étape 1. Verser le riz.", voix.lastSpokenText)

        Minuteurs.lancer(RuntimeEnvironment.getApplication(), "r1", "Riz au lait", "Riz", 0)
        compose.mainClock.advanceTimeBy(4000)
        compose.waitForIdle()
        assertEquals("Riz : prêt !", voix.lastSpokenText)
        // Toucher la pastille arrête l'annonce.
        compose.onNodeWithText("Riz : prêt !").performClick()
        assertTrue(Minuteurs.liste.value.isEmpty())
    }

    // Sans sa fenêtre : un champ de texte dans un dialogue bloque Robolectric.
    @Test
    fun `durées du minuteur libre`() {
        var choisie = 0
        compose.setContent { ChampsMinuteur("", {}, "", {}, onDuree = { choisie = it }) }
        compose.onNodeWithText("10 min").performClick()
        compose.runOnIdle { assertEquals(600, choisie) }
        assertEquals(listOf(90, 420, null, null, null), listOf("1,5", " 7 ", "0", "abc", "99999").map(::secondesDe))
    }

    @Test
    fun `touches de volume`() {
        compose.setContent { CookingModeOverlay(recette, onExit = {}, onCooked = {}) }
        assertNull(TouchesVolume.action)
        compose.onNodeWithText("Touches volume").performScrollTo().performClick()
        compose.runOnIdle { TouchesVolume.action!!(true) }
        compose.onNodeWithText("Verser le riz.").assertIsDisplayed()
        compose.runOnIdle { TouchesVolume.action!!(false) }
        compose.onNodeWithText("C'est parti").assertIsDisplayed()
    }

    /** Tourner le téléphone recrée l'écran : rien ne doit se perdre. */
    @Test
    fun `garde l'étape, les coches et les minuteurs à la rotation`() {
        val etat = StateRestorationTester(compose)
        etat.setContent { CookingModeOverlay(recette, scale = 2.0, onExit = {}, onCooked = {}) }

        compose.onNode(coche).performClick()
        compose.onNodeWithText("C'est parti").performClick()
        compose.onNodeWithText("200 g").assertIsDisplayed()
        compose.onNodeWithText("Étape suivante").performClick()
        compose.onNodeWithText("Lancer").performClick()

        etat.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Cuire 20 min.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Retirer le minuteur").assertIsDisplayed()
        repeat(2) { compose.onNodeWithContentDescription("Étape précédente").performClick() }
        compose.onNode(coche).assertIsOn()
    }
}
