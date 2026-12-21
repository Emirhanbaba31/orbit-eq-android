package com.orbiteq.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.orbiteq.app.R
import com.orbiteq.app.dsp.TasteTuner
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "tr-w411dp-h914dp-xxhdpi", application = android.app.Application::class)
class TasteTestDialogTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val probes = ArrayList<TasteProbe?>()
    private var saved: PersonalTaste? = null
    private var open by mutableStateOf(true)
    private var obstacle by mutableStateOf<Int?>(null)
    private val restoration = StateRestorationTester(rule)

    private fun show() {
        restoration.setContent {
            OrbitTheme(colorChoice = ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D))) {
                if (open) {
                    TasteTestDialog(
                        obstacle = obstacle,
                        onProbe = { probes += it },
                        onSave = { saved = it; open = false },
                        onDismiss = { open = false },
                        newTuner = { TasteTuner(seed = 4) },
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun shoot(name: String) {
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun twelveAnswersGiveABalanceThatCanBeKept() {
        show()
        rule.onNodeWithTag("taste_pick_a").assertIsNotEnabled()
        val a = probes.last()!!
        tap("taste_listen_b")
        assertEquals("the other side of the same question", TasteProbe(a.other, a.playing), probes.last())
        rule.onNodeWithTag("taste_pick_a").assertIsEnabled()
        shoot("taste-question")

        repeat(TasteTuner.ROUNDS) { i ->
            if (i > 0) {
                rule.onNodeWithTag("taste_pick_b").assertIsNotEnabled()
                tap("taste_listen_b")
            }
            tap(if (i % 3 == 0) "taste_pick_same" else "taste_pick_a")
        }
        shoot("taste-result")
        val heard = probes.last()!!
        assertEquals("the result plays on its own", heard.playing, heard.other)
        tap("taste_test_save")
        assertEquals(heard.playing, saved)
        assertNull("the test leaves the sound alone afterwards", probes.last())
    }

    @Test
    fun turningThePhoneKeepsTheAnswers() {
        show()
        repeat(3) {
            tap("taste_listen_b")
            tap("taste_pick_b")
        }
        val question = probes.last()!!
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals("still the fourth question", question, probes.last())
    }

    @Test
    fun nothingCanBeAnsweredInSilenceAndCancellingRestoresTheSound() {
        obstacle = R.string.taste_test_needs_music
        show()
        tap("taste_listen_b")
        rule.onNodeWithTag("taste_pick_b").assertIsNotEnabled()
        assertNull("nothing is changed while there is nothing to compare", probes.last())
        obstacle = null
        rule.waitForIdle()
        rule.onNodeWithTag("taste_pick_b").assertIsEnabled()
        assertNotNull(probes.last())
        open = false
        rule.waitForIdle()
        assertNull(probes.last())
        assertNull(saved)
        assertTrue(probes.size >= 3)
    }
}
