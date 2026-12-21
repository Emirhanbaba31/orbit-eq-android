package com.orbiteq.app.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** What the autopilot is doing right now, as shown by the DJ and said in words next to it. */
internal enum class DjAction {
    OFF, WAITING, NEW_SONG, LISTENING, BALANCED,
    BASS_DOWN, BASS_UP, VOCAL_DOWN, VOCAL_UP, TREBLE_DOWN, TREBLE_UP,
}

/** State of the autopilot, handed over from the main thread as one immutable piece. */
internal data class DjInput(
    val enabled: Boolean = false,
    val playing: Boolean = false,
    val analysing: Boolean = false,
    val song: String = "",
    val bassDb: Float = 0f,
    val vocalDb: Float = 0f,
    val trebleDb: Float = 0f,
    /** A blind test: dance on, but show and say nothing that differs between its two sides. */
    val blind: Boolean = false,
)

/** Colours of one picture, resolved from the user's choice on the main thread. */
internal class DjColors(val accent: FloatArray, val tails: FloatArray, val discs: FloatArray, val faders: FloatArray)

/**
 * The nine tailed DJ: decides what to do, dances to the real beat and turns it all into bones, tails and light.
 *
 * The faders are the real corrections and a hand goes to the one that changed. Each tail is one part of the
 * spectrum; its sound runs from the body to the tip and its size follows the correction of that part.
 * Everything that moves is a spring towards a goal, so any pose can follow any other.
 *
 * Runs on the render thread. No Android classes in here so it can be tested.
 */
internal class KitsuneMotion(private val rig: KitsuneRig) {

    /** Latest state from the main thread. */
    @Volatile
    var input = DjInput()

    @Volatile
    var action = DjAction.OFF
        private set

    private var seen = DjInput()
    private val target = FloatArray(3)
    private val shown = FloatArray(3)
    private val waitingSince = DoubleArray(3) { -1.0 }

    private val clock = BeatClock()
    private var time = 0.0
    private var restSince = 0.0
    private var lastBeat = 0f
    private var levels = FloatArray(36)
    private var fast = 0f
    private var slow = 0f
    private var lastDrop = -20.0
    private var drops = 0

    private var move = Move.GROOVE
    private var moveAt = 0.0
    private var turn = 0
    private var wanted: Move? = null
    private var job = -1
    private var jobHand = 0
    private var jobAt = 0.0
    private var jobFrom = 0f
    private var jobGoal = 0f
    private var nextJobAt = 3.0
    private var otherHand = 0

    private val goal = FloatArray(CHANNELS)
    private val state = FloatArray(CHANNELS)
    private val speed = FloatArray(CHANNELS)
    private var snappy = false
    private var spin = 0f
    private var flip = 0f
    private val discAngle = FloatArray(2)
    private val discRate = floatArrayOf(3.5f, 3.5f)
    private var light = 0f
    private var blinkAt = 3.0
    private val random = java.util.Random(7)

    // Cloth and tails lag behind the hips.
    private val skirt = FloatArray(3)
    private val skirtSpeed = FloatArray(3)
    private var flare = 0f
    private val lastHips = FloatArray(3)
    private var lastYaw = 0f
    private var started = false
    private val nodes = FloatArray(KitsuneFrame.TAILS * NODES * 3)
    private val nodeSpeed = FloatArray(KitsuneFrame.TAILS * NODES * 3)
    private val history = Array(KitsuneFrame.TAILS) { FloatArray(HISTORY) }
    private var historyTime = 0f

    private val turnOf = Array(KitsuneFrame.BONES) { FloatArray(9) }
    private val placeOf = Array(KitsuneFrame.BONES) { FloatArray(3) }
    private val root = FloatArray(9)
    private val whole = FloatArray(9)

    init {
        rest()
        goal.copyInto(state)
    }

    /** Decibels a fader shows now; it follows the real value by hand. */
    fun faderDb(index: Int): Float = shown[index]

    private val working get() = seen.enabled && seen.playing

    /** Asleep, or left alone without music for a while: the picture stays and costs nothing. */
    fun isStill(): Boolean = input == seen && !working && time - restSince > if (seen.enabled) 25.0 else 5.0

    // ---- one step

    fun step(dt: Float, spectrum: FloatArray?, beat: Float) {
        time += dt
        hear(spectrum)
        takeInput()
        val kick = working && beat > lastBeat + 0.3f
        if (beat.isFinite()) lastBeat = beat
        clock.tick(dt, kick)
        hearDrop(dt, kick)

        light += ((if (working) 1f else if (seen.enabled) 0.55f else 0f) - light) * ease(dt, 3f)
        rest()
        snappy = false
        spin = 0f
        flip = 0f
        val next = when {
            !seen.enabled -> sleep()
            !seen.playing -> idle()
            else -> dance(dt)
        }
        if (next != action) action = next
        if (!working) for (i in 0..2) shown[i] += -shown[i] * ease(dt, 3f)

        for (i in 0..1) {
            discRate[i] += (3.5f - discRate[i]) * min(1f, dt * 4f)
            discAngle[i] = (discAngle[i] + discRate[i] * dt * light) % (2f * PI.toFloat())
        }
        spring(dt)
        pose()
        cloth(dt)
        tails(dt)
    }

    /** One finished pose without any movement, for reduced motion. */
    fun settle(spectrum: FloatArray?) {
        hear(spectrum)
        takeInput()
        job = -1
        light = if (working) 1f else if (seen.enabled) 0.55f else 0f
        for (i in 0..2) shown[i] = if (working) target[i] else 0f
        rest()
        spin = 0f
        flip = 0f
        if (seen.enabled) idle() else sleep()
        goal.copyInto(state)
        speed.fill(0f)
        skirt.fill(0f)
        flare = 0f
        for (k in 0 until KitsuneFrame.TAILS) history[k].fill(level((k + 0.35f) / KitsuneFrame.TAILS) * light)
        pose()
        started = false
        tails(0f)
        placeOf[pelvis].copyInto(lastHips)
        action = if (!seen.enabled) DjAction.OFF else if (!seen.playing) DjAction.WAITING else if (seen.analysing) DjAction.LISTENING else DjAction.BALANCED
    }

    private fun hear(spectrum: FloatArray?) {
        if (spectrum == null) return
        for (i in 0 until min(36, spectrum.size)) levels[i] = if (spectrum[i].isFinite()) spectrum[i].coerceIn(0f, 1f) else 0f
    }

    private fun takeInput() {
        val now = input
        if (now == seen) return
        val newSong = now.song != seen.song && now.song.isNotEmpty() && seen.song.isNotEmpty() && now.enabled && now.playing
        if ((now.enabled && now.playing) != working || now.enabled != seen.enabled) restSince = time
        val woke = now.enabled && now.playing && !working
        seen = now
        target[0] = clean(now.bassDb)
        target[1] = clean(now.vocalDb)
        target[2] = clean(now.trebleDb)
        if (now.blind) {
            target.fill(0f)
            shown.fill(0f)
            waitingSince.fill(-1.0)
            job = -1
        }
        if (newSong) begin(Move.SONG) else if (woke) begin(if (now.analysing) Move.LISTEN else Move.GROOVE)
    }

    private fun clean(db: Float) = if (db.isFinite()) db.coerceIn(-RANGE_DB, RANGE_DB) else 0f

    private fun hearDrop(dt: Float, kick: Boolean) {
        var sum = 0f
        for (value in levels) sum += value
        val loud = sum / 36f
        fast += (loud - fast) * ease(dt, 7f)
        slow += (loud - slow) * ease(dt, 0.45f)
        if (working && kick && fast > slow * 1.45f + 0.04f && time - lastDrop > 9.0) {
            lastDrop = time
            wanted = if (drops++ % 2 == 0) Move.FLIP else Move.DROP
        }
    }

    // ---- what to do

    private enum class Move(val beats: Int, val calm: Boolean = false) {
        GROOVE(6, true), SPIN(4), SCRATCH(4, true), FLIP(4), STEP(6, true), FINGER(7), DROP(8), COOL(4, true), SONG(3), LISTEN(4),
    }

    private fun begin(next: Move) {
        move = next
        moveAt = clock.position
        job = -1
        wanted = null
    }

    private fun sleep(): DjAction {
        job = -1
        val breath = wave(1.1)
        goal[CROUCH] = 0.03f
        goal[BEND] = 0.16f + 0.015f * breath
        goal[NOD] = 0.55f + 0.02f * breath
        goal[FAN] = 0.95f
        goal[LENGTH] = 0.92f
        goal[DROOP] = 0.85f
        hand(LEFT, -0.34f, -0.22f, 0.05f, -0.1f, -1f, 0.1f, 1f, 0f, 0f, 0.35f)
        hand(RIGHT, 0.34f, -0.22f, 0.05f, 0.1f, -1f, 0.1f, -1f, 0f, 0f, 0.35f)
        for (i in 0..1) {
            val d = DISC + i * 5
            goal[d] *= 1.25f
            goal[d + 1] = -0.62f
            goal[d + 2] = 0.30f
            goal[d + 3] = 0.25f
        }
        return DjAction.OFF
    }

    private fun idle(): DjAction {
        job = -1
        crossedArms()
        goal[CROUCH] = 0.035f + 0.006f * wave(1.3)
        goal[BEND] = -0.05f + 0.012f * wave(1.3)
        goal[LOOK] = 0.38f * wave(0.42)
        goal[NOD] = 0.05f * wave(0.31)
        goal[SWAY] = 0.025f * wave(0.6)
        goal[TILT] = 0.02f * wave(0.6)
        goal[EAR_L] = 0.10f * wave(2.3)
        goal[EAR_R] = -0.10f * wave(1.9)
        return DjAction.WAITING
    }

    private fun crossedArms() {
        hand(LEFT, 0.13f, 0.20f, 0.25f, 1f, 0.12f, 0.1f, 0f, 0f, -1f, 0.35f)
        hand(RIGHT, -0.13f, 0.16f, 0.29f, -1f, 0.12f, 0.1f, 0f, 0f, -1f, 0.35f)
        pole(LEFT, -1f, -0.55f, 0.15f)
        pole(RIGHT, 1f, -0.55f, 0.15f)
        goal[FOOT_L] = -0.07f
        goal[FOOT_R] = 0.07f
    }

    private fun dance(dt: Float): DjAction {
        val b = clock.position
        val p = clock.phase
        val pulse = exp(-p * 5f)
        val swing = sin(PI * b).toFloat()
        val slowSwing = sin(PI * b / 2).toFloat()
        var q = (b - moveAt).toFloat()
        if (job < 0) {
            val listening = move == Move.LISTEN && seen.analysing && q < 12f
            if (q >= move.beats && !listening) {
                if (move == Move.SONG && !seen.blind) {
                    begin(Move.LISTEN)
                } else {
                    turn = (turn + 1) % ORDER.size
                    begin(wanted ?: ORDER[turn])
                }
                moveAt = floor(b)
                q = (b - moveAt).toFloat()
            } else if (wanted != null && move.calm) {
                begin(wanted!!)
                q = 0f
            }
            chooseJob()
        }

        goal[CROUCH] = 0.05f + 0.045f * pulse
        goal[NOD] = 0.16f * pulse
        goal[EAR_L] = 0.12f * wave(2.3) + 0.25f * pulse
        goal[EAR_R] = -0.12f * wave(1.9) - 0.25f * pulse
        if (job >= 0) return pullFader(pulse)
        when (move) {
            Move.GROOVE -> groove(b, q, pulse, swing, slowSwing)
            Move.SCRATCH -> scratch(b, dt, pulse)
            Move.STEP -> sideStep(b, pulse)
            Move.SPIN -> spinJump(q)
            Move.FLIP -> backFlip(q)
            Move.FINGER -> fingerSpin(b, pulse, slowSwing)
            Move.DROP -> drop(b, q, pulse, swing)
            Move.COOL -> {
                crossedArms()
                goal[BEND] = -0.07f
                goal[NOD] = -0.08f + 0.14f * pulse
                goal[FAN] = 1.3f
                goal[LENGTH] = 1.08f
                goal[YAW] = 0.12f
                goal[TOE_L] = -0.35f * pulse
            }
            Move.SONG -> {
                swapRecords(q)
                return DjAction.NEW_SONG
            }
            Move.LISTEN -> {
                listen(b, pulse)
                return DjAction.LISTENING
            }
        }
        return if (seen.analysing) DjAction.LISTENING else DjAction.BALANCED
    }

    // ---- moves; q is the time since the move began, in beats

    private fun groove(b: Double, q: Float, pulse: Float, swing: Float, slowSwing: Float) {
        goal[SWAY] = 0.05f * swing
        goal[TILT] = 0.05f * swing
        goal[YAW] = 0.22f * slowSwing
        goal[LEAN] = -0.09f * swing
        goal[TWIST] = -0.12f * slowSwing
        goal[HEAD_ROLL] = 0.14f * swing
        goal[NOD] = 0.26f * pulse - 0.04f
        onRecord(LEFT, 0.03f * sin(b * 4 * PI).toFloat())
        if (q < 3f) {
            onRecord(RIGHT, 0.03f * sin(b * 4 * PI + 1).toFloat())
        } else {
            hand(RIGHT, 0.40f, 0.50f + 0.13f * pulse, 0.22f, 0.05f, 1f, 0.15f, -0.6f, 0f, 0.8f, 1f)
            goal[LEAN] = 0.1f
            pole(RIGHT, 1f, -0.6f, 0f)
        }
        goal[TOE_L] = -0.35f * max(0f, swing)
        goal[TOE_R] = -0.35f * max(0f, -swing)
    }

    private fun scratch(b: Double, dt: Float, pulse: Float) {
        val left = sin(b * 8 * PI).toFloat()
        val right = sin(b * 4 * PI).toFloat()
        goal[BEND] = 0.26f
        goal[CROUCH] = 0.10f + 0.03f * pulse
        goal[YAW] = -0.35f
        goal[NOD] = 0.12f + 0.2f * pulse
        goal[LOOK] = -0.1f
        goal[FAN] = 1.1f
        hand(LEFT, -0.36f + 0.07f * left, 0.11f, 0.42f + 0.04f * left, 0.15f, -0.35f, 1f, 0f, -1f, -0.3f, 0.05f)
        hand(RIGHT, 0.36f + 0.06f * right, 0.11f, 0.41f, -0.15f, -0.35f, 1f, 0f, -1f, -0.3f, 0.05f)
        discAngle[0] += left * dt * 16f
        discAngle[1] += right * dt * 10f
        goal[FOOT_L] = -0.07f
        goal[FOOT_R] = 0.08f
    }

    private fun sideStep(b: Double, pulse: Float) {
        val s = sin(PI * b / 2 + 0.3).toFloat()
        val left = max(0f, sin(PI * b).toFloat())
        val right = max(0f, -sin(PI * b).toFloat())
        goal[X] = 0.17f * s
        goal[ROLL] = -0.07f * s
        goal[CROUCH] = 0.06f + 0.03f * pulse
        goal[FOOT_L + 1] = 0.13f * left
        goal[FOOT_R + 1] = 0.13f * right
        goal[FOOT_L + 2] = 0.05f * left
        goal[FOOT_R + 2] = 0.05f * right
        goal[TILT] = 0.08f * (left - right)
        goal[LEAN] = -0.10f * (left - right)
        goal[TWIST] = 0.25f * (left - right)
        goal[HEAD_ROLL] = 0.12f * (left - right)
        hand(LEFT, -0.33f, 0.16f + 0.20f * right, 0.28f, 0.3f, 0.8f, 0.5f, 0.8f, 0f, 0.2f, 1f)
        hand(RIGHT, 0.33f, 0.16f + 0.20f * left, 0.28f, -0.3f, 0.8f, 0.5f, -0.8f, 0f, 0.2f, 1f)
    }

    private fun spinJump(q: Float) {
        val air = ((q - 0.5f) / 1.7f).coerceIn(0f, 1f)
        spin = smooth(0.35f, 2.5f, q) * PI.toFloat() * 4f
        goal[Y] = if (q > 0.5f && q < 2.2f) 0.34f * 4f * air * (1f - air) else 0f
        goal[CROUCH] = if (q < 0.5f) 0.14f else if (q < 2.2f) 0f else 0.13f * fall((q - 2.2f) / 2.2f, 3f)
        goal[FAN] = 1.25f
        val open = smooth(0.4f, 1.2f, q) * (1f - smooth(2.2f, 3.2f, q))
        hand(LEFT, mix(-0.3f, -0.52f, open), mix(0.1f, 0.30f, open), mix(0.36f, 0.05f, open), -1f, 0.1f, 0.2f, 0f, -1f, 0f, 0.1f)
        hand(RIGHT, mix(0.3f, 0.52f, open), mix(0.1f, 0.30f, open), mix(0.36f, 0.05f, open), 1f, 0.1f, 0.2f, 0f, -1f, 0f, 0.1f)
        goal[FOOT_L + 1] = 0.10f * open
        goal[FOOT_R + 1] = 0.02f * open
        goal[TOE_L] = -0.5f * open
        goal[TOE_R] = -0.5f * open
        snappy = true
    }

    private fun backFlip(q: Float) {
        val air = ((q - 0.7f) / 1.7f).coerceIn(0f, 1f)
        val flying = q > 0.7f && q < 2.4f
        flip = -smooth(0.02f, 0.98f, air) * PI.toFloat() * 2f
        goal[Y] = if (flying) 0.40f * 4f * air * (1f - air) else 0f
        goal[CROUCH] = if (q < 0.7f) 0.20f * smooth(0f, 0.6f, q) else if (flying) 0.02f else 0.20f * fall((q - 2.4f) / 2.4f, 4f) + 0.05f
        val tuck = if (flying) sin(PI.toFloat() * air) else 0f
        goal[FOOT_L + 1] = 0.42f * tuck
        goal[FOOT_R + 1] = 0.42f * tuck
        goal[FOOT_L + 2] = 0.14f * tuck
        goal[FOOT_R + 2] = 0.14f * tuck
        goal[BEND] = 0.35f * tuck
        goal[NOD] = 0.3f * tuck
        goal[FAN] = 1.2f
        if (q < 2.4f) {
            hand(LEFT, -0.28f, mix(-0.1f, 0.05f, tuck), mix(-0.1f, 0.34f, tuck), 0f, -0.5f, 1f, 1f, 0f, 0f, 0.7f)
            hand(RIGHT, 0.28f, mix(-0.1f, 0.05f, tuck), mix(-0.1f, 0.34f, tuck), 0f, -0.5f, 1f, -1f, 0f, 0f, 0.7f)
        } else {
            hand(LEFT, -0.42f, 0.02f, 0.18f, -0.6f, -0.6f, 0.4f, 0f, -1f, 0f, 0.3f)
            hand(RIGHT, 0.34f, 0.62f, 0.12f, 0.15f, 1f, 0.1f, -0.4f, 0f, 0.9f, 1f)
            goal[NOD] = 0.1f
        }
        goal[DISC] *= 1f + 0.35f * tuck
        goal[DISC + 5] *= 1f + 0.35f * tuck
        snappy = true
    }

    private fun fingerSpin(b: Double, pulse: Float, slowSwing: Float) {
        goal[SWAY] = 0.05f * slowSwing
        goal[TILT] = 0.07f * slowSwing
        goal[BEND] = -0.10f
        goal[LEAN] = 0.10f
        goal[YAW] = 0.25f
        goal[LOOK] = 0.35f
        goal[HEAD_ROLL] = 0.16f
        goal[NOD] = -0.12f + 0.08f * pulse
        goal[CROUCH] = 0.05f + 0.02f * pulse
        val x = 0.40f + 0.05f * sin(b * 1.6).toFloat()
        val y = 0.50f + 0.05f * pulse
        hand(RIGHT, x, y, 0.26f, 0.02f, 1f, 0.05f, -0.3f, 0f, 0.95f, 0f)
        pole(RIGHT, 1f, -0.7f, 0f)
        val d = DISC + 5
        goal[d] = x + 0.02f
        goal[d + 1] = y + 0.185f
        goal[d + 2] = 0.26f
        goal[d + 3] = 0.46f + 0.10f * sin(b * 3).toFloat()
        goal[d + 4] = 0.16f * cos(b * 3).toFloat()
        discRate[1] = 16f
        hand(LEFT, -0.24f, 0.02f, 0.12f, 0.7f, -0.4f, 0.5f, 0.3f, 0f, -1f, 0.5f)
        pole(LEFT, -1f, 0.1f, -0.3f)
        goal[TOE_L] = -0.3f * pulse
    }

    private fun drop(b: Double, q: Float, pulse: Float, swing: Float) {
        val hop = abs(sin(PI * b)).toFloat()
        goal[Y] = 0.15f * hop
        goal[CROUCH] = 0.09f * (1f - hop)
        goal[NOD] = 0.42f * pulse - 0.12f
        goal[FAN] = 1.35f
        goal[LENGTH] = 1.12f
        val fist = if (q > 4f) 1f else 0.05f
        hand(LEFT, -0.36f - 0.05f * pulse, 0.62f + 0.10f * swing, 0.10f, -0.15f, 1f, 0.1f, 0.3f, 0f, 0.9f, fist)
        hand(RIGHT, 0.36f + 0.05f * pulse, 0.62f - 0.10f * swing, 0.10f, 0.15f, 1f, 0.1f, -0.3f, 0f, 0.9f, fist)
        pole(LEFT, -1f, -0.4f, 0.2f)
        pole(RIGHT, 1f, -0.4f, 0.2f)
        goal[FOOT_L + 1] = 0.05f * hop
        goal[FOOT_R + 1] = 0.05f * hop
        goal[TOE_L] = -0.5f * hop
        goal[TOE_R] = -0.5f * hop
        goal[LEAN] = 0.06f * swing
        goal[DISC + 1] += 0.10f * hop
        goal[DISC + 6] += 0.10f * hop
    }

    /** The records change places over the head while the songs change. */
    private fun swapRecords(q: Float) {
        val a = (q / 2.2f).coerceIn(0f, 1f)
        val e = a * a * (3f - 2f * a)
        val h = sin(PI.toFloat() * a)
        goal[CROUCH] = 0.12f * (1f - h)
        goal[Y] = 0.16f * h
        goal[FAN] = 1.25f
        val first = DISC
        val second = DISC + 5
        goal[first] = mix(0.36f, -0.36f, e)
        goal[second] = mix(-0.36f, 0.36f, e)
        goal[first + 1] += 0.62f * h
        goal[second + 1] += 0.16f * h
        goal[first + 3] = 0.62f + PI.toFloat() * 2f * e
        goal[second + 3] = goal[first + 3]
        goal[first + 4] = 0.5f * h
        goal[second + 4] = -0.5f * h
        if (q < 0.2f) {
            // They start where the other one was, and a full turn is where they began.
            for (d in intArrayOf(first, second)) {
                state[d] = goal[d]
                state[d + 3] = 0.62f
                speed[d] = 0f
            }
        }
        discRate[0] = 14f
        discRate[1] = 14f
        hand(LEFT, mix(-0.42f, -0.2f, h), mix(0.10f, 0.55f, h), 0.32f, -0.3f, 0.6f, 0.7f, 0f, 0f, 1f, 0.05f)
        hand(RIGHT, mix(0.42f, 0.2f, h), mix(0.10f, 0.40f, h), 0.38f, 0.3f, 0.6f, 0.7f, 0f, 0f, 1f, 0.05f)
        goal[LEAN] = 0.18f * sin(PI.toFloat() * 2f * a)
        goal[NOD] = -0.1f * h
        for (i in 0..2) shown[i] *= 0.96f
    }

    private fun listen(b: Double, pulse: Float) {
        goal[HEAD_ROLL] = 0.24f
        goal[NOD] = 0.12f + 0.06f * pulse
        goal[LOOK] = -0.12f
        goal[LEAN] = 0.06f
        goal[YAW] = 0.18f
        hand(LEFT, -0.205f, 0.66f, 0.03f, 0.25f, 1f, 0.05f, 1f, 0f, 0f, 0.25f)
        pole(LEFT, -1f, -0.25f, 0.1f)
        onRecord(RIGHT, 0.05f * sin(b * 2 * PI).toFloat())
        goal[TOE_R] = -0.4f * pulse
    }

    private fun onRecord(side: Int, slide: Float) {
        val s = if (side == LEFT) -1f else 1f
        hand(side, s * 0.36f + slide, 0.11f, 0.41f, -s * 0.1f, -0.35f, 1f, 0f, -1f, -0.3f, 0.1f)
    }

    // ---- corrections

    private fun chooseJob() {
        var widest = -1
        for (i in 0..2) {
            val gap = abs(target[i] - shown[i])
            // A big change is worth a hand at once, a small one after it has stayed for a while.
            if (gap < SMALL_DB) waitingSince[i] = -1.0 else if (waitingSince[i] < 0.0) waitingSince[i] = time
            val due = gap >= WORTH_DB || (waitingSince[i] >= 0.0 && time - waitingSince[i] > 4.0)
            if (due && (widest < 0 || gap > abs(target[widest] - shown[widest]))) widest = i
        }
        val busy = !move.calm || (move == Move.LISTEN)
        if (busy || widest < 0 || time < nextJobAt) return
        job = widest
        otherHand = 1 - otherHand
        jobHand = if (widest == 0) LEFT else if (widest == 2) RIGHT else if (otherHand == 0) LEFT else RIGHT
        jobAt = time
        jobFrom = shown[widest]
        jobGoal = target[widest]
        waitingSince[widest] = -1.0
    }

    private fun pullFader(pulse: Float): DjAction {
        val since = (time - jobAt).toFloat()
        val part = ((since - REACH) / PULL).coerceIn(0f, 1f)
        val left = 1f - part
        shown[job] = jobFrom + (jobGoal - jobFrom) * (1f - left * left * left)
        val up = 1f - smooth(0f, 0.36f, since)
        val s = if (jobHand == LEFT) -1f else 1f
        hand(jobHand, FADER_X[job] + 0.012f * s, faderY(shown[job]) + 0.05f + 0.30f * up, 0.40f - 0.05f * up, -0.05f * s, -0.3f, 1f, 0f, -1f, -0.25f, 0.45f)
        hand(if (jobHand == LEFT) RIGHT else LEFT, -s * 0.40f, 0.42f + 0.08f * pulse, 0.16f, -s * 0.1f, 1f, 0.2f, s * 0.7f, 0f, 0.7f, 1f)
        goal[BEND] = 0.24f - 0.3f * up
        goal[CROUCH] = 0.06f + 0.09f * (1f - up)
        goal[TWIST] = -0.2f * s
        goal[NOD] = 0.22f - 0.25f * up
        goal[YAW] = 0.12f * s
        goal[FAN] = 1f + part * (1f - part)
        val word = JOB_WORDS[job * 2 + if (jobGoal > jobFrom) 1 else 0]
        if (since > REACH + PULL + 0.45f) {
            nextJobAt = time + 2.2
            turn = (turn + 1) % ORDER.size
            begin(wanted ?: ORDER[turn])
        }
        return word
    }

    // ---- goals to springs

    private fun rest() {
        goal.fill(0f)
        goal[CROUCH] = 0.035f
        goal[FAN] = 1f
        goal[LENGTH] = 1f
        goal[FOOT_L] = -0.02f
        goal[FOOT_R] = 0.02f
        hand(LEFT, -0.30f, 0.02f, 0.36f, 0.1f, -0.25f, 1f, 0f, -1f, -0.2f, 0.1f)
        hand(RIGHT, 0.30f, 0.02f, 0.36f, -0.1f, -0.25f, 1f, 0f, -1f, -0.2f, 0.1f)
        pole(LEFT, -1f, -0.35f, -0.5f)
        pole(RIGHT, 1f, -0.35f, -0.5f)
        for (i in 0..1) {
            val s = if (i == 0) -1f else 1f
            val d = DISC + i * 5
            goal[d] = s * 0.36f
            goal[d + 1] = 0.06f
            goal[d + 2] = 0.46f
            goal[d + 3] = 0.62f
            goal[d + 4] = -s * 0.12f
        }
    }

    /** Palm at x y z, fingers along f, palm facing n. */
    private fun hand(side: Int, x: Float, y: Float, z: Float, fx: Float, fy: Float, fz: Float, nx: Float, ny: Float, nz: Float, curl: Float) {
        goal[side] = x; goal[side + 1] = y; goal[side + 2] = z
        goal[side + 3] = fx; goal[side + 4] = fy; goal[side + 5] = fz
        goal[side + 6] = nx; goal[side + 7] = ny; goal[side + 8] = nz
        goal[side + 9] = curl
    }

    /** Where the elbow points. */
    private fun pole(side: Int, x: Float, y: Float, z: Float) {
        goal[side + 10] = x; goal[side + 11] = y; goal[side + 12] = z
    }

    private fun spring(dt: Float) {
        // Stiff springs need short steps to stay stable on a slow frame.
        val steps = if (dt > 0.02f) (dt / 0.0125f).toInt() + 1 else 1
        val h = dt / steps
        for (i in 0 until CHANNELS) {
            val limb = i == Y || i in LEFT until TAILS_FROM || i >= DISC
            val k = if (limb) (if (snappy) 420f else 260f) else 130f
            val soft = if (i in LEFT until FOOT_L) 0.72f else if (i in NOD..HEAD_ROLL) 0.55f else 0.8f
            val c = 2f * sqrt(k) * soft
            repeat(steps) {
                speed[i] += ((goal[i] - state[i]) * k - speed[i] * c) * h
                state[i] += speed[i] * h
            }
        }
    }

    // ---- springs to bones

    private val vectors = Array(1024) { FloatArray(3) }
    private var vector = 0
    private val matrices = Array(256) { FloatArray(9) }
    private var matrix = 0

    private fun v(x: Float, y: Float, z: Float): FloatArray {
        val a = vectors[vector]
        vector = (vector + 1) and 1023
        a[0] = x; a[1] = y; a[2] = z
        return a
    }

    private fun m(): FloatArray {
        val a = matrices[matrix]
        matrix = (matrix + 1) and 255
        return a
    }

    private fun add(a: FloatArray, b: FloatArray) = v(a[0] + b[0], a[1] + b[1], a[2] + b[2])
    private fun sub(a: FloatArray, b: FloatArray) = v(a[0] - b[0], a[1] - b[1], a[2] - b[2])
    private fun mul(a: FloatArray, s: Float) = v(a[0] * s, a[1] * s, a[2] * s)
    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    private fun cross(a: FloatArray, b: FloatArray) = v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    private fun length(a: FloatArray) = sqrt(dot(a, a))
    private fun unit(a: FloatArray): FloatArray {
        val l = length(a)
        return if (l < 1e-6f) v(0f, 1f, 0f) else mul(a, 1f / l)
    }

    private fun times(a: FloatArray, b: FloatArray): FloatArray {
        val r = m()
        for (c in 0..2) for (i in 0..2) r[c * 3 + i] = a[i] * b[c * 3] + a[3 + i] * b[c * 3 + 1] + a[6 + i] * b[c * 3 + 2]
        return r
    }

    private fun apply(a: FloatArray, p: FloatArray) =
        v(a[0] * p[0] + a[3] * p[1] + a[6] * p[2], a[1] * p[0] + a[4] * p[1] + a[7] * p[2], a[2] * p[0] + a[5] * p[1] + a[8] * p[2])

    private fun transposed(a: FloatArray): FloatArray {
        val r = m()
        for (c in 0..2) for (i in 0..2) r[c * 3 + i] = a[i * 3 + c]
        return r
    }

    private fun set(vararg e: Float): FloatArray = m().also { e.copyInto(it) }
    private fun aboutX(t: Float) = set(1f, 0f, 0f, 0f, cos(t), sin(t), 0f, -sin(t), cos(t))
    private fun aboutY(t: Float) = set(cos(t), 0f, -sin(t), 0f, 1f, 0f, sin(t), 0f, cos(t))
    private fun aboutZ(t: Float) = set(cos(t), sin(t), 0f, -sin(t), cos(t), 0f, 0f, 0f, 1f)
    private fun euler(y: Float, x: Float, z: Float) = times(aboutY(y), times(aboutX(x), aboutZ(z)))

    /** Frame whose y axis runs along [direction] and whose z axis leans to [reference]. */
    private fun frame(direction: FloatArray, reference: FloatArray): FloatArray {
        val y = unit(direction)
        var z = sub(reference, mul(y, dot(reference, y)))
        if (length(z) < 1e-4f) z = cross(y, v(1f, 0.01f, 0f))
        z = unit(z)
        val x = cross(y, z)
        return set(x[0], x[1], x[2], y[0], y[1], y[2], z[0], z[1], z[2])
    }

    private fun between(from: FloatArray, to: FloatArray, restReference: FloatArray, reference: FloatArray) =
        times(frame(to, reference), transposed(frame(from, restReference)))

    private fun joint(bone: Int) = v(rig.joint[bone * 3], rig.joint[bone * 3 + 1], rig.joint[bone * 3 + 2])
    private fun end(bone: Int) = v(rig.end[bone * 3], rig.end[bone * 3 + 1], rig.end[bone * 3 + 2])

    private fun put(bone: Int, rotation: FloatArray, place: FloatArray) {
        rotation.copyInto(turnOf[bone])
        place.copyInto(placeOf[bone])
    }

    private fun child(bone: Int, parent: Int, rotation: FloatArray) =
        put(bone, times(turnOf[parent], rotation), add(placeOf[parent], apply(turnOf[parent], sub(joint(bone), joint(parent)))))

    private val middle = FloatArray(3)
    private val far = FloatArray(3)
    private val bend = FloatArray(3)

    /** Two bones from [from] to [to]: leaves the middle joint, the reached end and the bend direction. */
    private fun limb(from: FloatArray, to: FloatArray, a: Float, b: Float, pole: FloatArray) {
        var d = sub(to, from)
        var l = length(d)
        val most = (a + b) * 0.995f
        if (l > most) {
            d = mul(d, most / l)
            l = most
        }
        add(from, d).copyInto(far)
        l = max(l, abs(a - b) + 0.01f)
        val n = unit(d)
        unit(sub(pole, mul(n, dot(pole, n)))).copyInto(bend)
        val along = (a * a - b * b + l * l) / (2f * l)
        val out = sqrt(max(0f, a * a - along * along))
        add(from, add(mul(n, along), mul(bend, out))).copyInto(middle)
    }

    private val pelvis = bone("pelvis")
    private val spineBone = bone("spine")
    private val chest = bone("chest")
    private val headBone = bone("head")
    private val arms = arrayOf(intArrayOf(bone("uarmL"), bone("farmL"), bone("handL"), bone("fingL")), intArrayOf(bone("uarmR"), bone("farmR"), bone("handR"), bone("fingR")))
    private val legs = arrayOf(intArrayOf(bone("thighL"), bone("shinL"), bone("footL"), bone("skirtL")), intArrayOf(bone("thighR"), bone("shinR"), bone("footR"), bone("skirtR")))
    private val ears = intArrayOf(bone("earL"), bone("earR"))

    private fun bone(name: String) = rig.names.indexOf(name).also { check(it >= 0) { "Bone $name is missing" } }

    /** From the space the dance is written in to the world: flips turn around the belt. */
    private fun world(p: FloatArray): FloatArray {
        val c = v(0f, 0.02f, 0f)
        val q = apply(root, add(apply(aboutX(flip), sub(p, c)), c))
        return add(q, v(state[X], state[Y], state[Z]))
    }

    private fun pose() {
        val s = state
        times(aboutY(s[YAW] + spin), times(aboutX(s[PITCH]), aboutZ(s[ROLL]))).copyInto(root)
        times(root, aboutX(flip)).copyInto(whole)
        val hips = euler(s[HIP_TURN], 0f, s[TILT])
        put(pelvis, hips, add(joint(pelvis), v(s[SWAY], -s[CROUCH], -0.08f * s[BEND])))
        child(spineBone, pelvis, euler(s[TWIST] / 2f, s[BEND] / 2f, s[LEAN] / 2f))
        child(chest, spineBone, euler(s[TWIST] / 2f, s[BEND] / 2f, s[LEAN] / 2f))
        child(headBone, chest, euler(s[LOOK] - s[TWIST] * 0.6f, s[NOD] - s[BEND] * 0.6f, s[HEAD_ROLL] - s[LEAN] * 0.5f))
        child(ears[0], headBone, times(aboutZ(s[EAR_L]), aboutX(-0.1f * s[EAR_L])))
        child(ears[1], headBone, times(aboutZ(s[EAR_R]), aboutX(0.1f * s[EAR_R])))
        for (side in 0..1) {
            arm(side)
            leg(side)
        }
        for (i in 0 until KitsuneFrame.BONES) put(i, times(whole, turnOf[i]), world(placeOf[i]))
    }

    private fun arm(side: Int) {
        val (upper, fore, palm, fingers) = arms[side]
        val o = if (side == 0) LEFT else RIGHT
        val s = state
        val shoulder = add(placeOf[chest], apply(turnOf[chest], sub(joint(upper), joint(chest))))
        val along = unit(v(s[o + 3], s[o + 4], s[o + 5]))
        // The goal is the palm, the wrist sits a little behind it.
        val wrist = sub(v(s[o], s[o + 1], s[o + 2]), mul(along, 0.085f))
        limb(shoulder, wrist, length(sub(joint(fore), joint(upper))), length(sub(joint(palm), joint(fore))), v(s[o + 10], s[o + 11], s[o + 12]))
        val restBend = v(0f, -0.2f, -1f)
        put(upper, between(sub(joint(fore), joint(upper)), sub(middle, shoulder), restBend, bend), shoulder)
        put(fore, between(sub(joint(palm), joint(fore)), sub(far, middle), restBend, bend), middle)
        val back = v(0f, 0f, -1f)
        val restHand = sub(end(fingers), joint(palm))
        val turned = between(restHand, along, back, v(s[o + 6], s[o + 7], s[o + 8]))
        put(palm, turned, far)
        val axes = frame(restHand, back)
        val curl = times(axes, times(aboutX(s[o + 9] * 1.55f), transposed(axes)))
        put(fingers, times(turned, curl), add(far, apply(turned, sub(joint(fingers), joint(palm)))))
    }

    private fun leg(side: Int) {
        val (thigh, shin, foot, cloth) = legs[side]
        val o = if (side == 0) FOOT_L else FOOT_R
        val s = if (side == 0) -1f else 1f
        val hip = add(placeOf[pelvis], apply(turnOf[pelvis], sub(joint(thigh), joint(pelvis))))
        val ankle = add(joint(foot), v(state[o], state[o + 1], state[o + 2]))
        val restThigh = sub(joint(shin), joint(thigh))
        limb(hip, ankle, length(restThigh), length(sub(joint(foot), joint(shin))), v(s * 0.28f, 0f, 1f))
        val ahead = v(0f, 0f, 1f)
        put(thigh, between(restThigh, sub(middle, hip), ahead, bend), hip)
        put(shin, between(sub(joint(foot), joint(shin)), sub(far, middle), ahead, bend), middle)
        put(foot, times(aboutY(s * 0.10f), aboutX(-state[o + 3] * 0.6f + if (state[o + 1] > 0.2f) 0.5f else 0f)), far)
        // The coat follows the hips, half of the leg, and its own weight.
        val lifted = mul(sub(sub(middle, hip), apply(turnOf[pelvis], restThigh)), 0.55f)
        val hang = apply(turnOf[pelvis], sub(joint(shin), joint(cloth)))
        val blown = v(
            skirt[0] * 0.9f + s * flare * 0.5f,
            0f,
            skirt[2] * 0.9f - flare * 0.25f + max(0f, skirt[1]) * 0.1f,
        )
        put(
            cloth,
            between(sub(joint(shin), joint(cloth)), add(add(hang, lifted), blown), ahead, ahead),
            add(placeOf[pelvis], apply(turnOf[pelvis], sub(joint(cloth), joint(pelvis)))),
        )
    }

    private fun cloth(dt: Float) {
        val hips = placeOf[pelvis]
        val yaw = state[YAW] + spin
        if (!started) {
            hips.copyInto(lastHips)
            lastYaw = yaw
        }
        val h = max(dt, 0.008f)
        // The end of a spin is the same pose as its start, not a turn back.
        val turned = if (abs(yaw - lastYaw) > 2f) 0f else (yaw - lastYaw) / h
        val sinking = -(hips[1] - lastHips[1]) / h
        for (i in 0..2) {
            val pull = (-(hips[i] - lastHips[i]) / h * 0.10f).coerceIn(-0.2f, 0.2f)
            skirtSpeed[i] += ((pull - skirt[i]) * 90f - skirtSpeed[i] * 9f) * min(dt, 0.03f)
            skirt[i] += skirtSpeed[i] * min(dt, 0.03f)
        }
        flare += ((abs(turned) * 0.035f + max(0f, sinking) * 0.12f).coerceIn(0f, 0.5f) - flare) * ease(dt, 8f)
        hips.copyInto(lastHips)
        lastYaw = yaw
    }

    // ---- tails

    private fun correction(tail: Int): Float {
        val u = tail / (KitsuneFrame.TAILS - 1f)
        return shown[0] * max(0f, 1f - u * 2.6f) + shown[1] * max(0f, 1f - abs(u - 0.5f) * 3f) + shown[2] * max(0f, (u - 0.62f) * 2.6f)
    }

    private fun tails(dt: Float) {
        historyTime += dt * 34f
        while (historyTime >= 1f) {
            historyTime -= 1f
            for (k in 0 until KitsuneFrame.TAILS) {
                val line = history[k]
                line.copyInto(line, 1, 0, HISTORY - 1)
                line[0] = level((k + 0.35f) / KitsuneFrame.TAILS) * light
            }
        }
        val s = state
        val base = world(add(joint(pelvis), v(s[SWAY], 0.02f - s[CROUCH], -0.13f)))
        val turned = times(whole, euler(s[HIP_TURN] + s[TWIST] * 0.2f, 0f, s[TILT]))
        // The steps stay below what the springs can take, also after a pause.
        val steps = if (dt > 0.02f) (dt / 0.0125f).toInt() + 1 else 1
        val h = dt / steps
        for (k in 0 until KitsuneFrame.TAILS) {
            val u = k / (KitsuneFrame.TAILS - 1f) * 2f - 1f
            val wide = abs(u)
            val side = if (u < 0f) -1f else 1f
            val start = u * 1.72f * min(1.12f, s[FAN])
            val curl = mix(1.25f, -1.45f, wide)
            val size = (1.20f - 0.10f * wide * wide + if (k % 2 == 1) -0.04f else 0.08f) * s[LENGTH] * (1f + 0.075f * correction(k))
            val loud = history[k][0]
            var px = 0f
            var py = 0f
            var pz = 0f
            for (i in 0 until NODES) {
                val q = i / (NODES - 1f)
                val at = (k * NODES + i) * 3
                val x = base[0] + turned[0] * px + turned[3] * py + turned[6] * pz
                val y = base[1] + turned[1] * px + turned[4] * py + turned[7] * pz
                val z = base[2] + turned[2] * px + turned[5] * py + turned[8] * pz
                if (i < 2 || !started) {
                    nodes[at] = x; nodes[at + 1] = y; nodes[at + 2] = z
                    nodeSpeed[at] = 0f; nodeSpeed[at + 1] = 0f; nodeSpeed[at + 2] = 0f
                } else {
                    val stiff = mix(420f, 95f, q)
                    val drag = mix(30f, 8.5f, q)
                    repeat(steps) {
                        nodeSpeed[at] += ((x - nodes[at]) * stiff - nodeSpeed[at] * drag) * h
                        nodeSpeed[at + 1] += ((y - nodes[at + 1]) * stiff - nodeSpeed[at + 1] * drag) * h
                        nodeSpeed[at + 2] += ((z - nodes[at + 2]) * stiff - nodeSpeed[at + 2] * drag) * h
                        for (a in at..at + 2) nodes[a] += nodeSpeed[a] * h
                    }
                }
                var angle = start * (0.70f + 0.42f * sin(PI.toFloat() * min(1f, q * 1.25f))) + side * curl * q.pow(1.7f)
                angle += (0.05f + 0.34f * q) * sin(time * (1.15 + 0.13 * k % 1) + k * 2.1 - q * 3.2).toFloat() * (0.5f + 0.5f * light)
                angle += loud * 0.16f * q * sin(time * 7 - q * 5 + k).toFloat()
                angle += s[DROOP] * side * (1.35f - wide * 0.55f) * q * 1.1f
                val part = size / (NODES - 1f)
                px += sin(angle) * part
                py += cos(angle) * part
                pz -= (0.55f - q + 0.15f * cos(k * 2.4f)) * part * 0.75f
            }
        }
        started = true
    }

    private fun level(u: Float) = LandscapeScene.sample(levels, 36, u.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    // ---- picture

    fun fill(frame: KitsuneFrame, colors: DjColors) {
        for (i in 0 until KitsuneFrame.BONES) {
            val r = turnOf[i]
            val d = sub(placeOf[i], apply(r, joint(i)))
            for (row in 0..2) {
                val o = i * 12 + row * 4
                frame.bones[o] = r[row]
                frame.bones[o + 1] = r[3 + row]
                frame.bones[o + 2] = r[6 + row]
                frame.bones[o + 3] = d[row]
            }
        }
        for (i in 0..2) frame.accent[i] = mix(GREY[i], colors.accent[i], light)
        for (i in frame.tailColors.indices) frame.tailColors[i] = mix(GREY[i % 3], colors.tails[i], 0.12f + 0.88f * light)
        for (i in frame.discColors.indices) frame.discColors[i] = mix(GREY[i % 3] * 0.5f, colors.discs[i], light)
        for (i in 0 until 12) frame.grooves[i] = level(i / 11f) * light
        for (k in 0 until KitsuneFrame.TAILS) ribbon(frame, k)

        val follow = aboutY(state[YAW] * 0.5f)
        val shift = v(state[X] * 0.6f, 0f, 0f)
        for (i in 0..1) {
            val d = DISC + i * 5
            val place = v(state[d], state[d + 1] + 0.012f * wave(1.7, i * 2.0), state[d + 2])
            val held = i == 1 && move == Move.FINGER && job < 0 && working
            val centre = if (held) world(place) else add(apply(follow, place), shift)
            val r = times(aboutZ(state[d + 4]), aboutX(state[d + 3] - PI.toFloat() / 2f))
            val o = i * 9
            for (a in 0..2) {
                frame.discs[o + a] = centre[a]
                frame.discs[o + 3 + a] = r[a] * DISC_RADIUS
                frame.discs[o + 6 + a] = r[3 + a] * DISC_RADIUS
            }
            frame.discSpin[i] = discAngle[i]
        }

        frame.barCount = 0
        for (i in 0..2) {
            val x = FADER_X[i]
            val y = faderY(shown[i])
            val on = i == job
            bar(frame, follow, shift, x, ZERO_Y, 0.0045f, 0.15f, 1f, 1f, 1f, 0.30f)
            bar(frame, follow, shift, x, (ZERO_Y + y) / 2f, 0.008f, max(0.008f, abs(y - ZERO_Y) / 2f), colors.faders[i * 3], colors.faders[i * 3 + 1], colors.faders[i * 3 + 2], 1f)
            val white = if (on) 1f else 0.93f
            bar(frame, follow, shift, x, y, if (on) 0.042f else 0.034f, if (on) 0.0155f else 0.0125f, white, white, white, 1f)
        }

        if (time > blinkAt) blinkAt = time + 2.5 + random.nextDouble() * 4
        frame.time = (time % 1000.0).toFloat()
        frame.beat = if (working) exp(-clock.phase * 5f) * light else 0f
        frame.light = light
        frame.eyes = (0.10f + 0.90f * light) * if (blinkAt - time < 0.13) 0.08f else 1f
        frame.lift = -0.62f * state[Y]
    }

    private fun bar(
        frame: KitsuneFrame, follow: FloatArray, shift: FloatArray, x: Float, y: Float, w: Float, h: Float,
        red: Float, green: Float, blue: Float, alpha: Float,
    ) {
        val o = frame.barCount++ * KitsuneFrame.BAR_FLOATS
        val c = add(apply(follow, v(x, y, 0.44f)), shift)
        val e = apply(follow, v(w, 0f, 0f))
        for (a in 0..2) {
            frame.bars[o + a] = c[a]
            frame.bars[o + 3 + a] = e[a]
        }
        frame.bars[o + 6] = h
        frame.bars[o + 7] = red
        frame.bars[o + 8] = green
        frame.bars[o + 9] = blue
        frame.bars[o + 10] = alpha
    }

    private val curve = FloatArray(KitsuneFrame.TAIL_POINTS * 3)

    private fun ribbon(frame: KitsuneFrame, k: Int) {
        val points = KitsuneFrame.TAIL_POINTS
        for (i in 0 until points) {
            val at = i / (points - 1f) * (NODES - 1)
            val j = min(NODES - 2, at.toInt())
            val f = at - j
            for (axis in 0..2) {
                fun node(n: Int) = nodes[(k * NODES + n.coerceIn(0, NODES - 1)) * 3 + axis]
                val a = node(j - 1)
                val b = node(j)
                val c = node(j + 1)
                val d = node(j + 2)
                curve[i * 3 + axis] = b + 0.5f * f * (c - a + f * (2f * a - 5f * b + 4f * c - d + f * (3f * (b - c) + d - a)))
            }
        }
        val size = 1f + 0.05f * correction(k)
        var o = k * points * 2 * KitsuneFrame.TAIL_FLOATS
        for (i in 0 until points) {
            val q = i / (points - 1f)
            val p = v(curve[i * 3], curve[i * 3 + 1], curve[i * 3 + 2])
            val n = min(points - 1, i + 1) * 3
            val l = max(0, i - 1) * 3
            val along = unit(v(curve[n] - curve[l], curve[n + 1] - curve[l + 1], curve[n + 2] - curve[l + 2]))
            val eye = unit(v(KitsuneFrame.CAMERA[0] - p[0], KitsuneFrame.CAMERA[1] - p[1], KitsuneFrame.CAMERA[2] - p[2]))
            var out = cross(along, eye)
            out = mul(out, 1f / max(length(out), 0.25f))
            val past = q * 34f
            val h = past.toInt()
            val loud = mix(history[k][h], history[k][h + 1], past - h)
            val belly = sin(PI.toFloat() * q.pow(0.72f)).coerceAtLeast(0f).pow(0.9f)
            val width = (0.018f * (1f - q) + 0.108f * belly * (1f - 0.2f * q)) * (0.80f + 0.85f * loud * (1f - q * 0.4f)) * size
            for (edge in -1..1 step 2) {
                frame.tails[o++] = p[0] + out[0] * width * edge
                frame.tails[o++] = p[1] + out[1] * width * edge
                frame.tails[o++] = p[2] + out[2] * width * edge
                frame.tails[o++] = q
                frame.tails[o++] = edge.toFloat()
                frame.tails[o++] = loud
                frame.tails[o++] = k.toFloat()
            }
        }
    }

    private fun wave(speed: Double, shift: Double = 0.0) = sin(time * speed + shift).toFloat()

    internal companion object {
        // Channels of a pose.
        private const val X = 0
        private const val Y = 1
        private const val Z = 2
        private const val YAW = 3
        private const val PITCH = 4
        private const val ROLL = 5
        private const val CROUCH = 6
        private const val SWAY = 7
        private const val TILT = 8
        private const val HIP_TURN = 9
        private const val BEND = 10
        private const val TWIST = 11
        private const val LEAN = 12
        private const val NOD = 13
        private const val LOOK = 14
        private const val HEAD_ROLL = 15
        private const val LEFT = 16
        private const val RIGHT = 29
        private const val FOOT_L = 42
        private const val TOE_L = 45
        private const val FOOT_R = 46
        private const val TOE_R = 49
        private const val TAILS_FROM = 50
        private const val FAN = 50
        private const val LENGTH = 51
        private const val DROOP = 52
        private const val EAR_L = 53
        private const val EAR_R = 54
        private const val DISC = 55
        private const val CHANNELS = 65

        private const val NODES = 12
        private const val HISTORY = 48
        private const val RANGE_DB = 6f
        private const val WORTH_DB = 0.35f
        private const val SMALL_DB = 0.08f
        private const val REACH = 0.42f
        private const val PULL = 0.62f
        private const val ZERO_Y = 0.10f
        private const val DISC_RADIUS = 0.215f
        private val FADER_X = floatArrayOf(-0.1f, 0f, 0.1f)
        private val GREY = floatArrayOf(0.42f, 0.43f, 0.46f)
        private val ORDER = arrayOf(
            Move.GROOVE, Move.SPIN, Move.SCRATCH, Move.FLIP, Move.STEP, Move.FINGER,
            Move.DROP, Move.COOL, Move.STEP, Move.FLIP, Move.SCRATCH, Move.SPIN,
        )
        private val JOB_WORDS = arrayOf(
            DjAction.BASS_DOWN, DjAction.BASS_UP, DjAction.VOCAL_DOWN, DjAction.VOCAL_UP, DjAction.TREBLE_DOWN, DjAction.TREBLE_UP,
        )

        private fun faderY(db: Float) = ZERO_Y + db / RANGE_DB * 0.13f
        private fun ease(dt: Float, speed: Float) = 1f - exp(-dt * speed)
        private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        private fun fall(x: Float, k: Float) = exp(-(x - floor(x)) * k)
        private fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
