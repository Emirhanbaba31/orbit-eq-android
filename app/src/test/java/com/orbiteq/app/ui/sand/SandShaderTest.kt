package com.orbiteq.app.ui.sand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/** The numbers of the simulation shader, checked here because no unit test can run it. */
class SandShaderTest {

    private val simulation = File("src/main/assets/sand/sim.vert").readText()

    private fun numbers(pattern: String) = Regex(pattern).findAll(simulation).map { it.groupValues[1].toDouble() }.toList()

    /** At 30 pictures a second the fox once flew apart, because its springs were too stiff for one step. */
    @Test
    fun theStiffestSpringComesToRestAtEveryFrameRate() {
        val stiffest = numbers("""\bK = ([0-9.]+);""").max()
        val twoStepsFrom = numbers("""int steps = dt > ([0-9.]+) \? 2 : 1;""").single()
        assertEquals(900.0, stiffest, 0.0)
        val damping = 2 * sqrt(stiffest) * 0.95
        // SandStage never hands over a longer step than a thirtieth of a second.
        for (rate in listOf(30, 33, 40, 45, 50, 57, 58, 60, 72, 90, 120, 144)) {
            val dt = 1.0 / rate
            val steps = if (dt > twoStepsFrom) 2 else 1
            var place = 1.0
            var speed = 0.0
            repeat(rate * steps) {
                speed += (-place * stiffest - speed * damping) * dt / steps
                place += speed * dt / steps
                assertTrue("$rate pictures a second: $place", abs(place) <= 1.0)
            }
            assertEquals("$rate pictures a second", 0.0, place, 1e-6)
        }
    }

    /** OpenGL ES 3.0 promises room for 256 uniform vectors and no more. */
    @Test
    fun theUniformsFitOnEveryPhone() {
        val rows = Regex("""uniform (\w+) \w+(?:\[(\d+)])?;""").findAll(simulation).sumOf { match ->
            val each = if (match.groupValues[1] == "mat3") 3 else 1
            each * (match.groupValues[2].toIntOrNull() ?: 1)
        }
        assertTrue("$rows vectors", rows in 200..240)
    }
}
