package com.orbiteq.app.ui.components

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Feels when a song breaks loose and leads the DJ, the landscape and the colours of the app through it together.
 *
 * A song is compared with its own last half minute, so a quiet recording can go wild and an always loud one does not.
 * The entrance starts on a bar; the colours change when the DJ lands [LANDING] beats later.
 * Runs on the main thread, no Android classes in here so it can be tested.
 */
internal class SongShow {

    /** 0..1, how much the song gives right now compared with itself. The flames of the DJ show it. */
    @Volatile
    var gauge = 0f
        private set

    /** Beats since the entrance began, negative while the song is calm. */
    @Volatile
    var beats = -1f
        private set

    /** 0 the user's colours, 1 the colours of the show. */
    var heat = 0f
        private set

    /** 0..1 while the new colours run out from the DJ, 1 when they have reached every corner. */
    var wave = 1f
        private set

    /** Seconds since the landing. */
    var sinceLanding = 99f
        private set

    /** Ages of the rings that leave the DJ on every bar, 0..1; 1 is gone. */
    val rings = FloatArray(RINGS) { 1f }

    /** Sparks: x and height as parts of the screen, speed, length in dp, phase, alpha, tint. */
    val sparks = FloatArray(SPARKS * SPARK_FLOATS)

    val wild: Boolean get() = landed
    val isStill: Boolean get() = beats < 0f && heat == 0f && gauge < 0.004f && sparksGone && rings.all { it >= 1f }

    private val clock = BeatClock()
    private val random = java.util.Random(11)
    private var landed = false
    private var song = ""
    private var measured = false
    private var heard = 0f
    private var quick = 0f
    private var usual = 0f
    private var spread = START_SPREAD
    private var held = 0f
    private var low = 0f
    private var rest = 0f
    private var startBeat = 0.0
    private var lastBar = 0L
    private var lastBeat = 0f
    private var lasted = 0f
    private var sparksGone = true

    /**
     * [loudnessDb] is the level of the song itself or NaN when the phone cannot measure it; [levels] is the spectrum
     * relative to that level, so on its own it only tells how full the sound is.
     */
    fun step(dt: Float, loudnessDb: Float, levels: FloatArray, beat: Float, allowed: Boolean, playing: String) {
        val kick = beat > lastBeat + 0.3f
        lastBeat = beat
        clock.tick(dt, kick)
        if (playing != song) {
            song = playing
            forget()
            end()
        }
        val excess = listen(dt, loudnessDb, levels, allowed)
        sinceLanding = (sinceLanding + dt).coerceAtMost(99f)

        if (beats < 0f) {
            rest -= dt
            held = if (excess > ENTER_AT) held + dt else max(0f, held - dt * 2f)
            val onBar = floor(clock.position).toLong() % 4 == 0L && clock.phase < 0.15f
            if (allowed && heard > WARM_UP && held > HOLD_SECONDS && rest <= 0f && onBar) {
                startBeat = floor(clock.position)
                beats = 0f
                lasted = 0f
                low = 0f
            }
        } else {
            beats = max(beats, (clock.position - startBeat).toFloat())
            lasted += dt
            low = if (excess < LEAVE_AT) low + dt else 0f
            if (!landed && beats >= LANDING) {
                landed = true
                wave = 0f
                sinceLanding = 0f
                lastBar = floor(clock.position / 4).toLong()
            }
            if (!allowed || low > LOW_SECONDS || lasted > LONGEST) end()
        }
        colours(dt)
        effects(dt)
    }

    private fun forget() {
        heard = 0f
        held = 0f
        rest = 0f
        spread = START_SPREAD
    }

    private fun end() {
        if (beats >= 0f) rest = REST_SECONDS
        beats = -1f
        landed = false
        held = 0f
        wave = 1f
        sinceLanding = 99f
    }

    /** Back to calm at once, for when motion is switched off. */
    fun stop() {
        forget()
        end()
        heat = 0f
        gauge = 0f
        rings.fill(1f)
        sparks.fill(0f)
        sparksGone = true
    }

    /** How far the song is above itself, in units of its usual ups and downs. */
    private fun listen(dt: Float, loudnessDb: Float, levels: FloatArray, allowed: Boolean): Float {
        var sum = 0f
        var loudest = 0f
        for (value in levels) {
            sum += value
            if (value > loudest) loudest = value
        }
        val sounding = allowed && loudest > 0.04f && !(loudnessDb < SILENCE_DB)
        if (!sounding) {
            gauge += -gauge * ease(dt, 1.4f)
            return 0f
        }
        val full = sum / levels.size
        val known = loudnessDb.isFinite()
        // The two scales cannot be compared, so a change of the source starts over.
        if (known != measured) {
            measured = known
            forget()
        }
        val now = if (known) loudnessDb + full * FULLNESS_DB else full * FULLNESS_ALONE_DB
        if (heard == 0f) {
            quick = now
            usual = now
        }
        heard += dt
        quick += (now - quick) * ease(dt, 1f / 1.1f)
        // The first seconds settle fast, so a fade in is not taken for the usual level.
        val slow = ease(dt, 1f / if (beats >= 0f) 90f else (heard * 1.5f).coerceIn(1.5f, 26f))
        val gap = quick - usual
        usual += gap * slow
        spread += (gap * gap - spread) * slow
        val excess = (quick - usual) / max(sqrt(spread), SMALLEST_SPREAD_DB)
        val goal = if (landed) 1f else ((0.40f + 0.34f * excess).coerceIn(0f, 0.97f) * (heard / 3f).coerceAtMost(1f))
        gauge += (goal - gauge) * ease(dt, if (beats >= 0f) 6f else 1.4f)
        return excess
    }

    private fun colours(dt: Float) {
        if (landed) {
            wave = (wave + dt / WAVE_SECONDS).coerceAtMost(1f)
            heat = (heat + dt / 0.35f).coerceAtMost(1f)
        } else {
            heat = (heat - dt / FADE_SECONDS).coerceAtLeast(0f)
        }
    }

    private fun effects(dt: Float) {
        for (i in rings.indices) rings[i] = (rings[i] + dt / 1.5f).coerceAtMost(1f)
        val bar = floor(clock.position / 4).toLong()
        if (landed && sinceLanding > 0.5f && bar != lastBar) {
            val free = rings.indexOfFirst { it >= 1f }
            if (free >= 0) rings[free] = 0f
        }
        lastBar = bar

        sparksGone = true
        var room = landed && sinceLanding > 0.5f && random.nextFloat() < dt * 18f
        for (i in 0 until SPARKS) {
            val o = i * SPARK_FLOATS
            if (sparks[o + 5] > 0.02f && sparks[o + 1] > -0.03f) {
                sparks[o + 1] -= sparks[o + 2] * dt * (1f + 0.9f * lastBeat)
                if (!landed) sparks[o + 5] *= exp(-dt * 2f)
                sparksGone = false
            } else if (room) {
                room = false
                sparks[o] = random.nextFloat()
                sparks[o + 1] = 1.02f
                sparks[o + 2] = 0.05f + 0.107f * random.nextFloat()
                sparks[o + 3] = 4f + 7f * random.nextFloat()
                sparks[o + 4] = 7f * random.nextFloat()
                sparks[o + 5] = 0.25f + 0.55f * random.nextFloat()
                sparks[o + 6] = random.nextFloat()
                sparksGone = false
            } else {
                sparks[o + 5] = 0f
            }
        }
    }

    /** Part of the way to the farthest corner that the new colours have covered. */
    fun waveReach(): Float = 1f - (1f - wave).pow(1.8f)

    /** Strength of the shake after a landing. */
    fun shake(): Float = if (sinceLanding < 1.2f) exp(-sinceLanding * 6.5f) else 0f

    internal companion object {
        const val LANDING = 2.4f
        const val ENTRANCE = 4f
        const val RINGS = 3
        const val SPARKS = 30
        const val SPARK_FLOATS = 7
        const val WARM_UP = 12f
        const val LONGEST = 45f

        private const val ENTER_AT = 1.15f
        private const val LEAVE_AT = 0.35f
        private const val HOLD_SECONDS = 1.6f
        private const val LOW_SECONDS = 3f
        private const val REST_SECONDS = 14f
        private const val WAVE_SECONDS = 0.85f
        private const val FADE_SECONDS = 1.9f
        private const val SILENCE_DB = -70f
        private const val FULLNESS_DB = 10f
        private const val FULLNESS_ALONE_DB = 26f
        private const val SMALLEST_SPREAD_DB = 1.2f
        private const val START_SPREAD = 1.5f

        private fun ease(dt: Float, speed: Float) = 1f - exp(-dt * speed)
    }
}
