package com.orbiteq.app.dsp

import com.orbiteq.app.model.PersonalTaste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class TasteTunerTest {

    private fun ask(ideal: PersonalTaste, seed: Long, sloppiness: Double = 0.0): PersonalTaste {
        val listener = Random(seed * 31 + 7)
        val tuner = TasteTuner(seed)
        while (!tuner.finished) {
            val p = TasteTuner.preferA(ideal, tuner.pair)
            tuner.answer(
                when {
                    listener.nextDouble() < sloppiness -> TasteAnswer.entries.random(listener)
                    abs(p - 0.5) < 0.08 -> TasteAnswer.SAME
                    listener.nextDouble() < p -> TasteAnswer.A
                    else -> TasteAnswer.B
                },
            )
        }
        assertEquals(TasteTuner.ROUNDS, tuner.answered)
        return tuner.result()
    }

    private fun errors(a: PersonalTaste, b: PersonalTaste) =
        floatArrayOf(abs(a.bassDb - b.bassDb), abs(a.vocalDb - b.vocalDb), abs(a.trebleDb - b.trebleDb))

    /** Listeners of every kind, who answer by chance whenever two sounds are about equally good to them. */
    @Test
    fun findsWhatDifferentListenersLike() {
        val random = Random(5)
        val typical = PersonalTaste(1.5f, 0f, 0f)
        for (sloppiness in listOf(0.0, 0.15)) {
            val before = FloatArray(3)
            val after = FloatArray(3)
            val listeners = 150
            repeat(listeners) { i ->
                val ideal = PersonalTaste(-1f + random.nextFloat() * 6f, -1f + random.nextFloat() * 3f, -2.5f + random.nextFloat() * 5f)
                errors(typical, ideal).forEachIndexed { k, e -> before[k] += e / listeners }
                errors(ask(ideal, i.toLong(), sloppiness), ideal).forEachIndexed { k, e -> after[k] += e / listeners }
            }
            println("%.0f%% careless: error bass %.2f -> %.2f, vocal %.2f -> %.2f, treble %.2f -> %.2f dB".format(sloppiness * 100, before[0], after[0], before[1], after[1], before[2], after[2]))
            assertTrue("bass ${after[0]}", after[0] < before[0] * 0.75f)
            assertTrue("treble ${after[2]}", after[2] < before[2] * 0.75f)
            assertTrue("vocal ${after[1]}", after[1] <= before[1])
        }
    }

    @Test
    fun anInterruptedTestContinuesWhereItWas() {
        val tuner = TasteTuner(seed = 77)
        repeat(5) { tuner.answer(TasteAnswer.entries[it % 3]) }
        val copy = TasteTuner.restore(tuner.save())
        assertEquals(5, copy.answered)
        assertEquals(tuner.pair, copy.pair)
        assertEquals(tuner.result(), copy.result())
        assertEquals(TasteTuner(8).pair, TasteTuner.restore(TasteTuner(8).save()).pair)
    }

    @Test
    fun hearingNoDifferenceKeepsTheTypicalTaste() {
        val tuner = TasteTuner(seed = 3)
        while (!tuner.finished) tuner.answer(TasteAnswer.SAME)
        val r = tuner.result()
        assertEquals(1.5f, r.bassDb, 1.2f)
        assertEquals(0f, r.vocalDb, 0.8f)
        assertEquals(0f, r.trebleDb, 1f)
        tuner.answer(TasteAnswer.A)
        assertEquals("answers after the end change nothing", r, tuner.result())
    }

    @Test
    fun pairsAreAudiblyDifferentAndInRange() {
        val tuner = TasteTuner(seed = 11)
        var i = 0
        while (!tuner.finished) {
            val (a, b) = tuner.pair
            val d = errors(a, b)
            assertTrue("$a $b", d[0] >= 2f || d[1] >= 1.5f || d[2] >= 1.5f)
            for (t in listOf(a, b)) {
                assertTrue(t.bassDb in -2f..6f && t.vocalDb in -1.5f..2.5f && t.trebleDb in -3f..3f)
            }
            tuner.answer(TasteAnswer.entries[i++ % 3])
        }
    }

    @Test
    fun curvesSitWhereTheyAreNamed() {
        val bass = TasteCurves.curve31(PersonalTaste(bassDb = 6f))
        val vocal = TasteCurves.curve31(PersonalTaste(vocalDb = 3f))
        val treble = TasteCurves.curve31(PersonalTaste(trebleDb = 3f))
        assertTrue(bass[3] > 5f && bass[17] < 0.2f)
        assertTrue(vocal[20] > 2.5f && vocal[5] < 0.1f && vocal[28] < 0.1f)
        assertTrue(treble[27] > 2.5f && treble[10] < 0.1f)
        assertTrue(TasteCurves.curve31(PersonalTaste()).all { it == 0f })
    }
}
