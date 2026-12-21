package com.orbiteq.app.ui.sand

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.components.SongShow
import com.orbiteq.app.ui.components.SpectrumAnimBuffer
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the grains form on a page and how the camera looks at it. Lengths are for a screen 412 wide.
 *
 * The camera stands [distance] away from a point [aim] high, which is seen [middle] below the top of the screen.
 */
internal enum class SandPlace(
    val height: Float,
    val yaw: Float,
    val pitch: Float,
    val distance: Float,
    val zoom: Float,
    val aim: Float,
    val middle: Float,
    val plate: Float,
    val exposure: Float,
    val lightX: Float,
    val lightY: Float,
    val lightZ: Float,
) {
    PLATE(462f, 0.36f, 0.84f, 5f, 3.5f, 0.02f, 279f, 1f, 1.12f, -0.74f, 0.50f, -0.45f),
    GLASS(512f, 0f, 0f, 7f, 6.05f, 0f, 282.6f, 0f, 1f, -0.42f, 0.62f, 0.66f),
    FOX(530f, 0f, 0.13f, 5f, 4.7f, 0.70f, 300.6f, 1f, 1.3f, -0.50f, 0.60f, 0.62f),
    HEADPHONES(400f, 0f, 0.10f, 5f, 4.1f, 0f, 221.4f, 0f, 1.15f, -0.42f, 0.62f, 0.66f),
    ;

    companion object {
        const val WIDTH = 412f

        /** The status bar of the design; the window of a page starts below it. */
        const val HEAD = 38f

        /** The picture fades to black over this much of the page below its window. */
        const val FADE = 34f
    }
}

/**
 * One scene for the whole app: the same grains are the plate, the equalizer, the fox and the headphones.
 *
 * Runs on the main thread and decides what everything should look like; [SandRenderer] moves and draws the grains.
 * No Compose layout and no OpenGL in here, so it can be tested.
 */
@Stable
internal class SandScene {

    var frame by mutableLongStateOf(0L)
        private set
    var targetVersion by mutableLongStateOf(0L)
        private set

    /** A window watches this to report itself, also when its page never left the screen. */
    var place by mutableStateOf(SandPlace.PLATE)
        private set
    var beat = 0f
        private set

    /** Live spectrum as drawn right now, 36 values. */
    val levels: FloatArray get() = bins.displayBins

    /** What the song does to the whole app when it breaks loose. */
    val show = SongShow()

    /** The autopilot page is open or still on its way out, so the fox has to move. */
    val foxSeen: Boolean get() = place == SandPlace.FOX || (from == SandPlace.FOX && since < 0.6f)

    /** A tab change or a finger deserves every picture the screen can show. */
    val hurried: Boolean get() = since < 1.1f || dragBand >= 0 || held

    private val bins = SpectrumAnimBuffer()
    private var loudnessDb = Float.NaN
    private var showAllowed = false
    private var song = ""

    private var from = SandPlace.PLATE
    private var since = 99f
    private var mode = PleasureMode.NOVA
    private var neutral = false
    private var intensity = 1f
    private var powered = true
    private var power = 1f

    private val ground = FloatArray(EQ_POINTS)
    private val groundSpeed = FloatArray(EQ_POINTS)
    private val dragged = FloatArray(BANDS)
    private val dragWeight = FloatArray(BANDS)
    private var dragBand = -1
    private val finger = FloatArray(3)

    private var time = 0f
    private var lastNanos = 0L
    private var slowBass = 0f
    private var music = 0f
    private var energy = 0f
    private var jolt = 0f
    private var hype = 0f
    private var platePhase = 0f
    private var look = 0f
    private var lookGoal = 0f
    private var held = false
    private var swing = 0f
    private var swingSpeed = SWING
    private var quiet = 0f

    private val camera = FloatArray(CAMERA_SIZE)
    private val goal = FloatArray(CAMERA_SIZE)
    private var left = 0f
    private var top = 0f
    private var width = 0f
    private var height = 0f
    private var topGap = 0f
    private var lastTop = Float.NaN
    private var surfaceWidth = 0f
    private var surfaceHeight = 0f
    var visible = false
        private set

    init {
        aim()
        goal.copyInto(camera)
    }

    // ---- inputs

    fun setTargets(spectrum: List<Float>, curve31: List<Float>, active: Boolean, powered: Boolean = true) {
        val before = bins.dataVersion
        // The curve is always shown; only the music needs a running engine.
        bins.updateTargets(if (active) spectrum else emptyList(), emptyList(), curve31, emptyList(), true)
        if (bins.dataVersion != before) disturb()
        if (powered != this.powered) {
            this.powered = powered
            push(if (powered) 0.8f else 0.25f)
        }
    }

    /** The profile decides the figure on the plate. [neutral] is the plain figure of the untouched sound. */
    fun setFigure(mode: PleasureMode, neutral: Boolean, intensity: Float) {
        if (mode != this.mode) push(1f) else if (neutral != this.neutral) push(0.6f)
        if (intensity != this.intensity) disturb()
        this.mode = mode
        this.neutral = neutral
        this.intensity = intensity
    }

    /** [allowed] while the autopilot works on audible music; [loudnessDb] is NaN when it cannot be measured. */
    fun setShow(allowed: Boolean, loudnessDb: Float, song: String) {
        if (allowed != showAllowed) disturb()
        if (song != this.song && song.isNotEmpty() && this.song.isNotEmpty()) push(0.9f)
        showAllowed = allowed
        this.loudnessDb = loudnessDb
        this.song = song
    }

    /** Throws the sand up. */
    fun push(strength: Float) {
        jolt = strength
        disturb()
    }

    /** Something changed, so the picture has to move again. */
    fun disturb() {
        quiet = 0f
        targetVersion++
    }

    fun show(next: SandPlace, snap: Boolean) {
        if (next != place) {
            // Until the new page has reported its window there is nothing to look through.
            lastTop = if (visible) shownTop else Float.NaN
            topGap = 0f
            visible = false
            from = place
            place = next
            since = 0f
            lookGoal = 0f
            held = false
            releaseBand()
            aim()
            disturb()
        }
        if (snap) {
            since = 99f
            topGap = 0f
            lastTop = Float.NaN
            goal.copyInto(camera)
        }
    }

    /** Size of the picture in pixels. */
    fun setSurface(width: Float, height: Float) {
        if (width == surfaceWidth && height == surfaceHeight) return
        surfaceWidth = width
        surfaceHeight = height
        disturb()
    }

    /** The window that [of] occupies on screen, in pixels. Ignored for a page that is on its way out. */
    fun place(of: SandPlace, left: Float, top: Float, width: Float, height: Float) {
        if (of != place) return
        // On a tab change the picture glides from where the last window was.
        if (!lastTop.isNaN()) {
            topGap = (lastTop - (top - SandPlace.HEAD * height / (of.height - SandPlace.HEAD))).coerceIn(-height, height)
            lastTop = Float.NaN
        }
        val first = this.width == 0f
        val resized = width != this.width || height != this.height || left != this.left
        val appeared = !visible
        visible = true
        this.left = left
        this.top = top
        this.width = width
        this.height = height
        if (resized || appeared) {
            aim()
            if (first) goal.copyInto(camera)
            disturb()
        }
        frame++
    }

    fun hide(of: SandPlace) {
        if (of != place) return
        visible = false
        frame++
    }

    /** Turns the picture with the finger; [dx] is the way since the last call in parts of the window's width. */
    fun look(dx: Float) {
        // A finger that was still down when the page changed.
        if (place == SandPlace.GLASS) return
        held = true
        lookGoal = (lookGoal + dx * SandPlace.WIDTH / 170f).coerceIn(-2.4f, 2.4f)
        disturb()
    }

    fun releaseLook() {
        held = false
        lookGoal = 0f
        disturb()
    }

    /** Puts [band] under the finger at once; the engine follows a moment later. */
    fun holdBand(band: Int, totalDb: Float, fingerX: Float) {
        if (place != SandPlace.GLASS) return
        dragBand = band
        dragged[band] = totalDb
        dragWeight[band] = 1f
        for (i in 0 until EQ_POINTS) {
            if (abs(i - bandPoint(band)) >= REACH) continue
            ground[i] = groundGoal(i)
            groundSpeed[i] = 0f
        }
        finger[0] = fingerX
        finger[1] = totalDb * WORLD_PER_DB
        finger[2] = 1f
        frame++
        disturb()
    }

    fun releaseBand() {
        if (dragBand < 0) return
        dragBand = -1
        finger[2] = 0f
        disturb()
    }

    /** Changes with everything a still picture shows; the curve counts in steps of a quarter decibel. */
    fun stillKey(): Int {
        var key = place.ordinal
        key = key * 31 + mode.ordinal
        key = key * 31 + (if (neutral) 1 else 0) + (if (powered) 2 else 0)
        key = key * 31 + intensity.hashCode()
        key = key * 31 + redraws
        for (length in floatArrayOf(surfaceWidth, surfaceHeight, left, width, height)) key = key * 31 + length.roundToInt()
        if (place == SandPlace.GLASS) for (i in 0 until EQ_POINTS) key = key * 31 + (groundGoal(i) * 4f).roundToInt()
        return key
    }

    /** The surface has lost its picture. */
    fun redraw() {
        redraws++
        disturb()
    }

    private var redraws = 0

    // ---- motion

    /** Reduced motion: everything is where it belongs, at once. */
    fun settleStill() {
        bins.snapAllWithoutTick()
        show.stop()
        dragWeight.fill(0f)
        for (i in 0 until EQ_POINTS) ground[i] = groundGoal(i)
        groundSpeed.fill(0f)
        power = if (powered) 1f else 0f
        music = if (bins.targetBins.any { it > 0.02f }) 1f else 0f
        beat = 0f
        jolt = 0f
        hype = 0f
        look = 0f
        since = 99f
        swing = 0.5f
        topGap = 0f
        aim()
        goal.copyInto(camera)
        frame++
    }

    /** Nothing moves any more and nothing will without a new target. */
    fun isStill(foxStill: Boolean): Boolean = quiet > REST_SECONDS && show.isStill && bins.isSettled() && dragBand < 0 && !held &&
        bins.targetBins.all { it < 0.01f } && when (place) {
            SandPlace.FOX -> foxStill
            SandPlace.HEADPHONES -> swingSpeed < 0.004f
            else -> true
        }

    /** Returns false when it is too early for the next picture. */
    fun advance(nanos: Long, live: LiveColorState?, colorMode: ColorMode, pause: Long): Boolean {
        val gap = nanos - lastNanos
        if (lastNanos != 0L && gap < (if (hurried) HURRIED_NANOS else pause)) return false
        val dt = if (lastNanos == 0L || gap > 1_000_000_000L) 1f / 60f else gap / 1e9f
        lastNanos = nanos
        step(dt.coerceIn(0.001f, 0.05f), live, colorMode, nanos)
        return true
    }

    internal fun step(dt: Float, live: LiveColorState?, colorMode: ColorMode, nanos: Long = 0L) {
        bins.stepFrame(nanos)
        time = (time + dt) % TIME_PERIOD
        since = (since + dt).coerceAtMost(99f)
        quiet += dt
        moveCamera(dt)
        power += ((if (powered) 1f else 0f) - power) * ease(dt, 4f)

        hear(dt)
        show.step(dt, loudnessDb, bins.displayBins, beat, showAllowed, song)
        if (live != null) {
            if (live.heat != show.heat) live.heat = show.heat
            moveColor(live, colorMode, dt)
        }
        hype += ((if (show.wild) 1f else 0f) - hype) * ease(dt, if (show.wild) 2.6f else 1.6f)
        if (!show.wild && hype < 0.004f) hype = 0f
        jolt *= exp(-dt * if (jolt > 0.35f) 1.1f else 3f)
        if (jolt < 0.01f) jolt = 0f

        look += (lookGoal - look) * ease(dt, 7f)
        platePhase = (platePhase + dt * 26f) % FULL_TURN
        // Without music the headphones come to rest after a while.
        swingSpeed += ((if (quiet < SWING_SECONDS) SWING else 0f) - swingSpeed) * ease(dt, 0.8f)
        swing = (swing + dt * swingSpeed) % FULL_TURN

        for (band in 0 until BANDS) if (band != dragBand && dragWeight[band] > 0f) {
            dragWeight[band] = (dragWeight[band] - dt / HANDOVER_SECONDS).coerceAtLeast(0f)
            quiet = 0f
        }
        moveGround(dt)
        // Nobody has to redraw anything while the page has scrolled the picture away.
        if (visible) frame++
    }

    private fun hear(dt: Float) {
        var bass = 0f
        for (i in 1..7) bass += bins.displayBins[i]
        bass /= 7f
        if (bass > slowBass * 1.22f + 0.05f && beat < 0.35f) beat = 1f
        slowBass += (bass - slowBass) * ease(dt, 3.2f)
        beat *= exp(-dt * 5.2f)
        if (beat < 0.001f) beat = 0f

        var sum = 0f
        var loudest = 0f
        for (value in bins.displayBins) {
            sum += value
            if (value > loudest) loudest = value
        }
        if (loudest > 0.04f) quiet = 0f
        music += ((if (loudest > 0.04f) 1f else 0f) - music) * ease(dt, 5f)
        if (loudest <= 0.04f && music < 0.004f) music = 0f
        energy = (0.16f + 1.1f * sum / SPECTRUM + 0.55f * beat).coerceIn(0f, 1.25f) * music * power
    }

    private fun moveColor(live: LiveColorState, mode: ColorMode, dt: Float) {
        if (mode == ColorMode.RGB && (music > 0f || quiet < REST_SECONDS)) live.phase = (live.phase + dt * RGB_TURNS_PER_SECOND) % 1f
        if (mode == ColorMode.REACTIVE) {
            var sum = 0f
            var weighted = 0f
            for (i in 0 until SPECTRUM) {
                val e = bins.displayBins[i] * bins.displayBins[i] * (1f + i * 0.09f)
                sum += e
                weighted += e * i / (SPECTRUM - 1f)
            }
            if (sum > 0.01f) live.dominant += (weighted / sum - live.dominant) * ease(dt, 4f)
        }
        dominant = live.dominant
    }

    private var dominant = 0.3f

    /** Applied curve plus what the finger is holding. */
    private fun groundGoal(point: Int): Float {
        var db = bins.targetLive31[point]
        for (band in 0 until BANDS) {
            val weight = dragWeight[band]
            if (weight == 0f) continue
            val near = 1f - abs(point - bandPoint(band)) / REACH
            if (near > 0f) db += (dragged[band] - bins.targetLive31[bandPoint(band)]) * weight * near
        }
        return db.coerceIn(-RANGE_DB, RANGE_DB)
    }

    /** The sand slides to a new curve like something with weight. */
    private fun moveGround(dt: Float) {
        val steps = if (dt > 0.02f) 3 else 1
        val h = dt / steps
        for (i in 0 until EQ_POINTS) {
            val to = groundGoal(i)
            if (dragBand >= 0 && abs(i - bandPoint(dragBand)) < REACH) {
                ground[i] = to
                groundSpeed[i] = 0f
                continue
            }
            repeat(steps) {
                groundSpeed[i] += ((to - ground[i]) * 190f - groundSpeed[i] * 17f) * h
                ground[i] += groundSpeed[i] * h
            }
            if (abs(to - ground[i]) > 0.02f) quiet = 0f
        }
    }

    // ---- camera

    private fun aim() {
        val p = place
        goal[YAW] = p.yaw
        goal[PITCH] = p.pitch
        goal[DISTANCE] = p.distance
        goal[ZOOM] = p.zoom
        goal[AIM] = p.aim
        goal[PLATE] = p.plate
        goal[EXPOSURE] = p.exposure
        val length = sqrt(p.lightX * p.lightX + p.lightY * p.lightY + p.lightZ * p.lightZ)
        goal[LIGHT] = p.lightX / length
        goal[LIGHT + 1] = p.lightY / length
        goal[LIGHT + 2] = p.lightZ / length
        if (width <= 0f || height <= 0f) return
        val across = width / SandPlace.WIDTH
        val down = height / (p.height - SandPlace.HEAD)
        val even = min(across, down)
        goal[SCALE_X] = if (p == SandPlace.GLASS) across else even
        goal[SCALE_Y] = if (p == SandPlace.GLASS) down else even
        goal[MIDDLE_X] = left + width / 2f
        goal[MIDDLE_Y] = p.middle * down
        goal[BOTTOM] = p.height * down
    }

    private fun moveCamera(dt: Float) {
        val k = ease(dt, 5.5f)
        for (i in 0 until CAMERA_SIZE) {
            val next = camera[i] + (goal[i] - camera[i]) * k
            if (abs(goal[i] - next) < 0.0004f * (1f + abs(goal[i]))) {
                camera[i] = goal[i]
            } else {
                camera[i] = next
                quiet = 0f
            }
        }
        topGap *= 1f - k
        if (abs(topGap) < 0.5f) topGap = 0f
    }

    /** Pixels for one unit of the design, down. */
    private val down: Float get() = if (height > 0f) height / (place.height - SandPlace.HEAD) else 0f

    /** Where the picture starts on screen, in pixels. It moves with the page. */
    val shownTop: Float get() = top - SandPlace.HEAD * down + topGap

    /** Where the page begins to cover the picture, in pixels from [shownTop]. */
    val shownBottom: Float get() = camera[BOTTOM]

    // ---- the glass of the equalizer, in pixels of its window

    fun glassX(across: Float, windowWidth: Float): Float = windowWidth / 2f + across * GLASS_SCALE * windowWidth / SandPlace.WIDTH

    fun glassY(db: Float, windowHeight: Float): Float {
        val unit = windowHeight / (SandPlace.GLASS.height - SandPlace.HEAD)
        return (SandPlace.GLASS.middle - SandPlace.HEAD - db * WORLD_PER_DB * GLASS_SCALE) * unit
    }

    /** Lower edge of the sand. */
    fun glassFloor(windowHeight: Float): Float = glassY(-1.03f / WORLD_PER_DB, windowHeight)

    /** Decibels at a height of the glass. */
    fun glassDb(y: Float, windowHeight: Float): Float {
        val zero = glassY(0f, windowHeight)
        return (zero - y) / (zero - glassY(1f, windowHeight))
    }

    fun bandDb(band: Int): Float = ground[bandPoint(band)]

    /** The curve at [u], 0 at the left post and 1 at the right one. */
    fun surfaceDb(u: Float): Float = sampleAt(ground, FIRST_POINT + (LAST_POINT - FIRST_POINT) * u)

    // ---- hand over

    fun write(to: SandFrame, choice: ColorChoice, live: LiveColorState) {
        to.time = time
        to.from = from.ordinal
        to.to = place.ordinal
        to.since = since
        to.energy = energy
        to.beat = beat
        to.hype = hype
        to.jolt = jolt
        to.power = power
        ChladniFigure.write(to, mode, neutral || !powered, intensity)
        val spare = 2f + (dominant * 3f).roundToInt()
        to.waves[6] = spare
        to.waves[7] = spare + 2f
        to.waves[8] = if (energy > 0f) 0.05f * sin(time * 0.5f) else 0f
        for (i in 0 until SPECTRUM) to.surface[i] = surfaceDb(i / (SPECTRUM - 1f)) * WORLD_PER_DB
        for (i in to.levels.indices) to.levels[i] = heardAt(i / (to.levels.size - 1f)) * power
        finger.copyInto(to.finger)

        val angle = 0.55f * sin(swing) + look * 1.6f
        val size = 1f + 0.02f * beat
        to.turn.fill(0f)
        to.turn[0] = cos(angle) * size
        to.turn[2] = -sin(angle) * size
        to.turn[4] = size
        to.turn[6] = sin(angle) * size
        to.turn[8] = cos(angle) * size
        to.face[0] = 0.36f + 0.26f * sin(time * 0.9f) + look
        to.face[1] = 0.05f * beat

        project(to)
        to.plate = camera[PLATE]
        to.plateEnergy = energy * if (place == SandPlace.FOX) 0.5f else 1f
        to.platePhase = platePhase
        to.exposure = camera[EXPOSURE] * (1f + 0.35f * hype)
        for (i in 0..2) to.light[i] = camera[LIGHT + i]

        to.heat = show.heat
        to.reach = if (show.wild && show.wave < 1f) show.waveReach() else 1f
        val wild = if (show.heat > 0f) choice.wild(live.phase, live.dominant) else null
        for (i in 0 until PALETTE) {
            val u = i / (PALETTE - 1f)
            val level = heardAt(u)
            choice.at(u, live.phase, level * 1.6f).copyTo(to.palette, i)
            if (wild != null) wild.at(0.34f + 0.46f * level).copyTo(to.wild, i)
        }
    }

    private fun heardAt(u: Float): Float = sampleAt(bins.displayBins, FIRST_BIN + (LAST_BIN - FIRST_BIN) * u).coerceIn(0f, 1f)

    private fun Color.copyTo(target: FloatArray, index: Int) {
        target[index * 3] = red
        target[index * 3 + 1] = green
        target[index * 3 + 2] = blue
    }

    private fun project(to: SandFrame) {
        val w = surfaceWidth
        val h = surfaceHeight
        if (w <= 0f || h <= 0f) return
        val yaw = camera[YAW] + if (place == SandPlace.GLASS) 0f else look
        val cosPitch = cos(camera[PITCH])
        // From the point that is looked at to the eye, to the right, and up.
        val fx = sin(yaw) * cosPitch
        val fy = sin(camera[PITCH])
        val fz = cos(yaw) * cosPitch
        val rx = cos(yaw)
        val rz = -sin(yaw)
        val ux = fy * rz
        val uy = fz * rx - fx * rz
        val uz = -fy * rx
        val distance = camera[DISTANCE]
        val ex = fx * distance
        val ey = camera[AIM] + fy * distance
        val ez = fz * distance
        to.eye[0] = ex
        to.eye[1] = ey
        to.eye[2] = ez

        val half = SandPlace.WIDTH / 2f * camera[ZOOM]
        val sx = 2f * half * camera[SCALE_X] / w
        val sy = 2f * half * camera[SCALE_Y] / h
        val ox = 2f * camera[MIDDLE_X] / w - 1f
        val oy = 1f - 2f * camera[MIDDLE_Y] / h
        val near = 1f
        val far = 14f
        val a = (far + near) / (far - near)
        val b = -2f * far * near / (far - near)
        val m = to.viewProjection
        column(m, 0, rx, ux, fx, sx, sy, ox, oy, a)
        column(m, 1, 0f, uy, fy, sx, sy, ox, oy, a)
        column(m, 2, rz, uz, fz, sx, sy, ox, oy, a)
        val re = rx * ex + rz * ez
        val ue = ux * ex + uy * ey + uz * ez
        val fe = fx * ex + fy * ey + fz * ez
        m[12] = -sx * re + ox * fe
        m[13] = -sy * ue + oy * fe
        m[14] = a * fe + b
        m[15] = fe
        // Stretched over a wide glass the same grains have to cover more.
        to.grain = 2f * sqrt(camera[SCALE_X] * camera[SCALE_Y]) * distance / h
    }

    private fun column(m: FloatArray, i: Int, r: Float, u: Float, f: Float, sx: Float, sy: Float, ox: Float, oy: Float, a: Float) {
        m[i * 4] = sx * r - ox * f
        m[i * 4 + 1] = sy * u - oy * f
        m[i * 4 + 2] = -a * f
        m[i * 4 + 3] = -f
    }

    internal companion object {
        const val BANDS = 10
        const val EQ_POINTS = 31
        const val RANGE_DB = 12f

        /** Height of one decibel behind the glass. */
        const val WORLD_PER_DB = 0.77f / 12f

        /** Pictures are at most this often drawn, in nanoseconds: 60 a second is plenty, half of it while the fox only breathes. */
        const val USUAL_NANOS = 14_500_000L
        const val CALM_NANOS = 30_000_000L
        private const val HURRIED_NANOS = 7_000_000L

        private const val SPECTRUM = 36
        private const val PALETTE = 9

        /** The glass runs from the first to the last band, a little less than the range of the measurements. */
        private const val FIRST_POINT = 2f
        private const val LAST_POINT = 29f
        private const val FIRST_BIN = 2.3f
        private const val LAST_BIN = 33.9f
        private const val GLASS_SCALE = 206f * 6.05f / 7f
        private const val REACH = 3f
        private const val HANDOVER_SECONDS = 1.6f
        private const val REST_SECONDS = 5f
        private const val SWING = 0.42f
        private const val SWING_SECONDS = 25f
        private const val TIME_PERIOD = 1000f
        private const val FULL_TURN = 6.2831855f
        private const val RGB_TURNS_PER_SECOND = 0.06f

        private const val YAW = 0
        private const val PITCH = 1
        private const val DISTANCE = 2
        private const val ZOOM = 3
        private const val AIM = 4
        private const val PLATE = 5
        private const val EXPOSURE = 6
        private const val SCALE_X = 7
        private const val SCALE_Y = 8
        private const val MIDDLE_X = 9
        private const val MIDDLE_Y = 10
        private const val BOTTOM = 11
        private const val LIGHT = 12
        private const val CAMERA_SIZE = 15

        fun bandPoint(band: Int): Int = 2 + band * 3

        private fun ease(dt: Float, speed: Float) = 1f - exp(-dt * speed)
    }
}

/** Value between two neighbours of [values] at a broken index. */
internal fun sampleAt(values: FloatArray, at: Float): Float {
    val x = at.coerceIn(0f, values.size - 1f)
    val i = min(values.size - 2, x.toInt())
    return values[i] + (values[i + 1] - values[i]) * (x - i)
}
