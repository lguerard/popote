package com.popote

import android.view.MotionEvent
import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.JsonParser
import com.popote.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
abstract class CaptureTest {
    private fun lire(f: String) = javaClass.getResource("/cap/$f.json")!!.readText()

    protected fun run(name: String, plan: Boolean = true, taps: List<Pair<Float, Float>> = emptyList(), scrolls: Int = 0) {
        val recettes = JsonParser.parseString(lire("recipes")).asJsonArray
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path!!.substringBefore('?')
                val b = when {
                    p == "/api/recipes" -> recettes.toString()
                    p.endsWith("/history") -> "[]"
                    p.startsWith("/api/recipes/") -> (recettes.firstOrNull { it.asJsonObject["id"].asString == p.substringAfterLast('/') } ?: recettes[0]).toString()
                    p == "/api/meal-plans" -> if (!plan) "[]" else lire("plans").replace(Regex("\"date\": *\"[^\"]*\""), "\"date\":\"${LocalDate.now()}\"")
                    p == "/api/shopping/items" -> lire("shopping")
                    p == "/api/auth/me" -> lire("me")
                    else -> "[]"
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody(b)
            }
        }
        server.start()
        runBlocking {
            RuntimeEnvironment.getApplication().dataStore.edit {
                it[SERVER_URL_KEY] = server.url("/").toString().trimEnd('/'); it[TOKEN_KEY] = "t"; it[LANGUE_KEY] = "fr"
            }
        }
        still()
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle(300); bars(c.get())
        settle(5000)
        fun top() = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView ?: c.get().window.decorView
        shot(top(), name)
        val d = c.get().resources.displayMetrics.density
        taps.forEachIndexed { i, (x, y) ->
            val v = top(); val t = android.os.SystemClock.uptimeMillis()
            v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x * d, y * d, 0))
            v.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x * d, y * d, 0))
            settle(2500); shot(top(), "$name-${i + 1}")
        }
        repeat(scrolls) { i ->
            val v = top(); val t = android.os.SystemClock.uptimeMillis()
            fun ev(a: Int, y: Float, dt: Long) = v.dispatchTouchEvent(MotionEvent.obtain(t, t + dt, a, 150f * d, y * d, 0))
            ev(MotionEvent.ACTION_DOWN, 700f, 0)
            for (k in 1..20) { ev(MotionEvent.ACTION_MOVE, 700f - 30f * k, 30L * k); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(30)) }
            ev(MotionEvent.ACTION_MOVE, 100f, 900); ev(MotionEvent.ACTION_UP, 100f, 1000)
            settle(900); shot(v, "$name-s${i + 1}")
        }
        c.pause().stop().destroy()
        server.shutdown()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-night-xhdpi")
class CapNuitTest : CaptureTest() { @Test fun nuit() = run("nuit", scrolls = 1) }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-night-xhdpi")
class CapCuisineTest : CaptureTest() { @Test fun cuisine() = run("cuisine", taps = listOf(130f to 585f, 250f to 800f, 250f to 800f, 250f to 800f)) }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class CapJourTest : CaptureTest() { @Test fun jour() = run("jour", scrolls = 1) }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-night-xhdpi")
class CapRienTest : CaptureTest() { @Test fun rien() = run("rien", plan = false) }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-night-xhdpi")
class CapPetitTest : CaptureTest() { @Test fun petit() = run("petit", taps = listOf(120f to 585f, 250f to 590f)) }
