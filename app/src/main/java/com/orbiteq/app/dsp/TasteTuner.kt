package com.orbiteq.app.dsp

import com.orbiteq.app.model.PersonalTaste
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

enum class TasteAnswer { A, B, SAME }

data class TastePair(val a: PersonalTaste, val b: PersonalTaste)

/** What bass, vocals and treble sound like as an EQ curve. */
internal object TasteCurves {
    fun curve31(taste: PersonalTaste): FloatArray = FloatArray(31) { i ->
        val f = PleasureProfiles.ISO_31_FREQUENCIES_HZ[i]
        val bass = 1f / (1f + (f / 130f).pow(2.2f))
        val treble = 1f / (1f + (3500f / f).pow(2.2f))
        val vocal = exp(-(log2(f / 1800f) / 1.1f).pow(2))
        taste.bassDb * bass + taste.vocalDb * vocal + taste.trebleDb * treble
    }
}

/**
 * Finds the sound a listener likes best from "A or B?" answers.
 *
 * It keeps a probability for every point of a bass/vocal/treble grid, always asks the pair whose answer would teach
 * it the most, and expects some answers to be wrong: one slip moves the result a little, never throws it off.
 */
class TasteTuner(private val seed: Long = System.nanoTime()) {

    private val random = Random(seed)
    private val answers = ArrayList<TasteAnswer>()
    private val points = BASS.flatMap { b -> VOCAL.flatMap { v -> TREBLE.map { t -> PersonalTaste(b, v, t) } } }
    private val belief = DoubleArray(points.size) { i ->
        val p = points[i]
        exp(-0.5 * (sq((p.bassDb - TYPICAL.bassDb) / 2.4f) + sq((p.vocalDb - TYPICAL.vocalDb) / 1.3f) + sq((p.trebleDb - TYPICAL.trebleDb) / 1.8f)))
    }.also(::normalise)

    val answered: Int get() = answers.size
    var pair: TastePair = nextPair()
        private set

    val finished: Boolean get() = answered >= ROUNDS

    fun answer(answer: TasteAnswer) {
        if (finished) return
        for (i in points.indices) {
            val a = preferA(points[i], pair)
            belief[i] *= when (answer) {
                TasteAnswer.A -> a
                TasteAnswer.B -> 1 - a
                TasteAnswer.SAME -> 2 * sqrt(a * (1 - a))
            }
        }
        normalise(belief)
        answers += answer
        if (!finished) pair = nextPair()
    }

    /** Everything needed to continue the test elsewhere. */
    fun save(): String = "$seed " + answers.joinToString("") { it.ordinal.toString() }

    fun result(): PersonalTaste {
        var bass = 0.0
        var vocal = 0.0
        var treble = 0.0
        for (i in points.indices) {
            bass += belief[i] * points[i].bassDb
            vocal += belief[i] * points[i].vocalDb
            treble += belief[i] * points[i].trebleDb
        }
        return PersonalTaste(bass.toFloat(), vocal.toFloat(), treble.toFloat())
    }

    private fun nextPair(): TastePair {
        var best: TastePair? = null
        var bestGain = -1.0
        repeat(CANDIDATES) {
            val a = draw()
            val b = draw()
            // A pair that sounds the same teaches nothing, whatever the numbers say.
            if (abs(a.bassDb - b.bassDb) < 2f && abs(a.vocalDb - b.vocalDb) < 1.5f && abs(a.trebleDb - b.trebleDb) < 1.5f) return@repeat
            val candidate = TastePair(a, b)
            var mean = 0.0
            var known = 0.0
            for (i in points.indices) {
                if (belief[i] < 1e-6) continue
                val p = preferA(points[i], candidate)
                mean += belief[i] * p
                known += belief[i] * entropy(p)
            }
            val gain = entropy(mean) - known
            if (gain > bestGain) {
                bestGain = gain
                best = candidate
            }
        }
        return best ?: TastePair(PersonalTaste(4f, 0f, 0f), PersonalTaste(0f, 0f, 0f))
    }

    /** Points near the current belief, spread out a little so that both sides of it are asked about. */
    private fun draw(): PersonalTaste {
        var left = random.nextDouble()
        var i = 0
        while (i < belief.lastIndex && left > belief[i]) left -= belief[i++]
        val p = points[i]
        fun around(v: Float, spread: Float, axis: List<Float>) =
            (v + (random.nextFloat() * 2 - 1) * spread).coerceIn(axis.first(), axis.last())
        return PersonalTaste(around(p.bassDb, 1.5f, BASS), around(p.vocalDb, 1f, VOCAL), around(p.trebleDb, 1.2f, TREBLE))
    }

    private fun normalise(values: DoubleArray) {
        val sum = values.sum()
        for (i in values.indices) values[i] = if (sum > 0) values[i] / sum else 1.0 / values.size
    }

    companion object {
        const val ROUNDS = 12

        /** The same questions follow from the same seed and answers. */
        fun restore(saved: String): TasteTuner {
            val (seed, answers) = saved.split(' ')
            return TasteTuner(seed.toLong()).apply { answers.forEach { answer(TasteAnswer.entries[it.digitToInt()]) } }
        }

        private const val CANDIDATES = 160
        private const val DECISIVENESS = 1.6
        private val BASS = List(9) { -2f + it }
        private val VOCAL = List(5) { -1.5f + it }
        private val TREBLE = List(7) { -3f + it }

        /** Most listeners like somewhat more bass than neutral (Olive et al., headphone preference studies). */
        private val TYPICAL = PersonalTaste(1.5f, 0f, 0f)

        private fun sq(x: Float): Double = (x * x).toDouble()

        private fun entropy(p: Double): Double =
            if (p <= 1e-9 || p >= 1 - 1e-9) 0.0 else -p * ln(p) - (1 - p) * ln(1 - p)

        private fun distance(x: PersonalTaste, ideal: PersonalTaste): Double =
            sq((x.bassDb - ideal.bassDb) / 3f) + sq((x.vocalDb - ideal.vocalDb) / 2f) + sq((x.trebleDb - ideal.trebleDb) / 2.4f)

        /** Chance that someone whose favourite is [ideal] picks A. */
        internal fun preferA(ideal: PersonalTaste, pair: TastePair): Double =
            1 / (1 + exp(-DECISIVENESS * (distance(pair.b, ideal) - distance(pair.a, ideal))))
    }
}
