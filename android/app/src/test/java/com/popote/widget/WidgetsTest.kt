package com.popote.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.isChecked
import androidx.glance.appwidget.testing.unit.isNotChecked
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import com.popote.data.MealPlan
import com.popote.data.RecettesHorsLigne
import com.popote.data.SERVER_URL_KEY
import com.popote.data.TOKEN_KEY
import com.popote.data.dataStore
import com.popote.data.Repas
import com.popote.data.ShoppingEntry
import com.popote.data.ShoppingListResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetsTest {
    @get:Rule val dossier = TemporaryFolder()

    private fun article(id: String, nom: String, rayon: String, coche: Boolean = false) =
        ShoppingEntry(id, nom, "2", null, rayon, null, coche)

    private fun widget(essai: GlanceAppWidgetUnitTest.() -> Unit) = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(270.dp, 200.dp))
        setContext(ApplicationProvider.getApplicationContext())
        essai()
    }

    @Test
    fun `le menu montre le repas et son bouton`() = widget {
        provideComposable { GlanceTheme { MenuContenu(EtatMenu(Repas("dîner", MealPlan("p", "2026-03-02", "dîner", "r", "Curry", null)))) } }
        onNode(hasText("Soir")).assertExists()
        onNode(hasText("Curry")).assertExists()
        onNode(hasText("Cuisiner")).assertExists()
    }

    @Test
    fun `une coche refusee par le serveur se defait`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Un port fermé de cette machine : serveur injoignable, sans réseau.
        context.dataStore.edit { it[SERVER_URL_KEY] = "http://127.0.0.1:9"; it[TOKEN_KEY] = "jeton" }
        Widgets.courses.value = EtatCourses(listOf(article("1", "Lait", "Crèmerie"), article("2", "Riz", "Épicerie")))
        Widgets.cocher(context, "1", true)
        assertEquals(EtatCourses(listOf(article("1", "Lait", "Crèmerie"), article("2", "Riz", "Épicerie")), nonEnregistre = true), Widgets.courses.value)
    }

    @Test
    fun `sans repas prevu, pas de bouton cuisiner`() = widget {
        provideComposable { GlanceTheme { MenuContenu(EtatMenu(Repas("dîner", null))) } }
        onNode(hasText("Rien de prévu : choisir un repas")).assertExists()
        onNode(hasText("Cuisiner")).assertDoesNotExist()
    }

    @Test
    fun `la liste montre les articles et les coches`() = widget {
        provideComposable { GlanceTheme { CoursesContenu(EtatCourses(listOf(article("1", "Lait", "Crèmerie et œufs"), article("2", "Riz", "Épicerie salée", true)))) } }
        onNode(hasText("Courses : 1")).assertExists()
        onNode(hasText("Lait · 2")).assert(isNotChecked())
        onNode(hasText("Riz · 2")).assert(isChecked())
        onNode(hasContentDescription("Actualiser")).assertExists()
    }

    @Test
    fun `sans compte, le widget dit quoi faire`() = widget {
        provideComposable { GlanceTheme { CoursesContenu(EtatCourses(souci = Souci.NON_CONNECTE)) } }
        onNode(hasText("Ouvre l'appli pour te connecter")).assertExists()
    }

    @Test
    fun `suit l'ordre des rayons`() {
        val liste = ShoppingListResponse(listOf(article("1", "Riz", "Épicerie"), article("2", "Lait", "Crèmerie"), article("3", "Clou", "Inconnu")), listOf("Crèmerie", "Épicerie"), null)
        assertEquals(listOf("Lait", "Riz", "Clou"), dansLOrdre(liste).map { it.name })
    }

    @Test
    fun `la copie d'hier ne sert pas de menu aujourd'hui`() {
        val copies = RecettesHorsLigne(dossier.root)
        assertNull(copies.repas("2026-03-02"))
        copies.garderRepas(listOf(MealPlan("p", "2026-03-02", "dîner", "r", "Curry", null)))
        assertEquals(1, copies.repas("2026-03-02")?.size)
        assertEquals(0, copies.repas("2026-03-03")?.size)
    }
}
