package com.orbiteq.app.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import com.orbiteq.app.ui.theme.WildColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where the camera stands. Horizontal values are for a 412 wide window, vertical ones for [height].
 *
 * [pitch] tilts the ground up, [perspective] 0 is a flat elevation, [depth] is how far the ground runs,
 * [eqGain] and [musicGain] are the height of 12 dB and of full level, [front] shows the measured front plane.
 */
internal enum class SceneView(
    val height: Float,
    val pitch: Float,
    val perspective: Float,
    val depth: Float,
    val yaw: Float,
    val halfWidth: Float,
    val centre: Float,
    val base: Float,
    val eqGain: Float,
    val musicGain: Float,
    val front: Float,
) {
    HOME(408f, 0.93f, 0.95f, 3.4f, 0f, 226f, 206f, 366f, 96f, 290f, 0f),
    EQUALIZER(500f, 0.115f, 0.10f, 1.7f, 0f, 178f, 206f, 272f, 168f, 62f, 1f),
    SETTINGS(306f, 0.66f, 0.42f, 1.55f, 0.62f, 128f, 196f, 200f, 34f, 92f, 0f),
}

/**
 * One landscape for the whole app: the last seconds of the music as ridges running to the horizon, on a ground bent
 * by the applied EQ. Every tab is another camera on it. Each ridge keeps the EQ it was born with, so a change
 * at the front travels backwards. No Compose layout in here so it can be tested and timed.
 */
@Stable
internal class LandscapeScene {

    var frame by mutableLongStateOf(0L)
        private set
    var targetVersion by mutableLongStateOf(0L)
        private set

    var view = SceneView.HOME
        private set
    var beat = 0f
        private set

    /** Live spectrum as drawn right now, 36 values. */
    val levels: FloatArray get() = bins.displayBins

    /** What the song does to the whole app when it breaks loose. */
    val show = SongShow()

    /** The fox that rises out of the home landscape then. */
    var fox: FoxFace? = null

    private val bins = SpectrumAnimBuffer()
    private var loudnessDb = Float.NaN
    private var showAllowed = false
    private var song = ""
    private var foxness = 0f
    private val rows = Array(ROWS) { FloatArray(COLUMNS) }
    private val rowEq = Array(ROWS) { FloatArray(COLUMNS) }
    private val rowPhase = FloatArray(ROWS)
    private val ground = FloatArray(EQ_POINTS)
    private val camera = FloatArray(CAMERA_SIZE)
    private var head = 0
    private var serial = 0
    private var travel = 0f
    private var lastNanos = 0L
    private var slowBass = 0f
    private var music = 0f
    private var look = 0f
    private var lookVelocity = 0f
    private var held = false
    private var time = 0f
    private var quietRows = 0
    private var power = 1f
    private var powerTarget = 1f

    private val dragged = FloatArray(BANDS)
    private val dragWeight = FloatArray(BANDS)
    private var dragBand = -1

    private var left = 0f
    private var top = 0f
    private var width = 0f
    private var height = 0f
    private var topGap = 0f
    private var visible = false
    private var lastTop = Float.NaN

    private val xs = FloatArray(COLUMNS)
    private val ys = FloatArray(COLUMNS)
    private val reliefs = FloatArray(COLUMNS)
    private val wildTable = FloatArray(WILD_STEPS * 3)
    private val positions = FloatArray(ROWS * COLUMNS * VERTS * 2)
    private val colors = IntArray(ROWS * COLUMNS * VERTS)
    private val indices = ShortArray(ROWS * (COLUMNS - 1) * STRIPS.size * 6)
    private val paint = Paint()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = android.graphics.Path()

    init {
        var k = 0
        for (row in 0 until ROWS) for (c in 0 until COLUMNS - 1) {
            val a = (row * COLUMNS + c) * VERTS
            val b = a + VERTS
            // Body below the ridge first, then the feathered line on top of it.
            for ((upper, lower) in STRIPS) {
                indices[k++] = (a + upper).toShort(); indices[k++] = (b + upper).toShort(); indices[k++] = (a + lower).toShort()
                indices[k++] = (b + upper).toShort(); indices[k++] = (b + lower).toShort(); indices[k++] = (a + lower).toShort()
            }
        }
        snapCamera()
        settleStill()
    }

    // ---- inputs

    fun setTargets(spectrum: List<Float>, curve31: List<Float>, active: Boolean, powered: Boolean = true) {
        val before = bins.dataVersion
        // The curve is always shown; only the music needs a running engine.
        bins.updateTargets(if (active) spectrum else emptyList(), emptyList(), curve31, emptyList(), true)
        powerTarget = if (powered) 1f else 0f
        if (bins.dataVersion != before || powerTarget != power) targetVersion++
    }

    /** [allowed] while the autopilot works on audible music; [loudnessDb] is NaN when it cannot be measured. */
    fun setShow(allowed: Boolean, loudnessDb: Float, song: String) {
        if (allowed != showAllowed) targetVersion++
        showAllowed = allowed
        this.loudnessDb = loudnessDb
        this.song = song
    }

    fun show(next: SceneView, snap: Boolean) {
        if (next == view && !snap) return
        if (next != view) {
            look = 0f
            lookVelocity = 0f
            held = false
            // Until the new page has reported its window there is nothing to look through.
            lastTop = if (visible) shownTop() else Float.NaN
            topGap = 0f
            visible = false
        }
        view = next
        if (snap) snapCamera()
        targetVersion++
        frame++
    }

    /** The window that [of] occupies on screen, in pixels. Ignored for a page that is on its way out. */
    fun place(of: SceneView, left: Float, top: Float, width: Float, height: Float) {
        if (of != view) return
        // On a tab change the picture glides from where the last window was.
        if (!lastTop.isNaN()) {
            topGap = (lastTop - top).coerceIn(-height, height)
            lastTop = Float.NaN
            targetVersion++
        }
        visible = true
        this.left = left
        this.top = top
        this.width = width
        this.height = height
        frame++
    }

    fun hide(of: SceneView) {
        if (of != view) return
        visible = false
        frame++
    }

    fun look(fraction: Float) {
        held = true
        look = (look + fraction * 1.4f).coerceIn(-0.7f, 0.7f)
        lookVelocity = 0f
        targetVersion++
    }

    fun releaseLook() {
        held = false
        targetVersion++
    }

    /** Puts [band] under the finger at once; the engine follows a moment later. */
    fun holdBand(band: Int, totalDb: Float) {
        dragBand = band
        dragged[band] = totalDb
        dragWeight[band] = 1f
        updateGround()
        writeRow(head)
        frame++
        targetVersion++
    }

    fun releaseBand() {
        dragBand = -1
        targetVersion++
    }

    // ---- motion

    /** Reduced motion: one still picture of the present. */
    fun settleStill() {
        bins.snapAllWithoutTick()
        show.stop()
        foxness = 0f
        dragWeight.fill(0f)
        power = powerTarget
        music = if (bins.targetBins.any { it > 0.02f }) 1f else 0f
        updateGround()
        for (row in 0 until ROWS) {
            serial = ROWS - row
            writeRow((head + row) % ROWS, 1f - 0.75f * row / ROWS)
        }
        serial = ROWS
        quietRows = if (music > 0f) 0 else ROWS
        frame++
    }

    fun isStill(): Boolean = quietRows >= ROWS && bins.isSettled() && beat < 0.01f && !held && dragBand < 0 &&
        abs(look) < 0.002f && abs(lookVelocity) < 0.01f && power == powerTarget && cameraSettled() &&
        dragWeight.all { it == 0f } && show.isStill && foxness == 0f && bins.targetBins.all { it < 0.01f }

    fun advance(nanos: Long, live: LiveColorState?, mode: ColorMode) {
        val dt = if (lastNanos == 0L) 1f / 60f else ((nanos - lastNanos) / 1e9f)
        if (dt < MIN_FRAME_SECONDS && lastNanos != 0L) return
        lastNanos = nanos
        step(dt.coerceIn(0.001f, 0.05f), live, mode, nanos)
    }

    internal fun step(dt: Float, live: LiveColorState?, mode: ColorMode, nanos: Long = 0L) {
        bins.stepFrame(nanos)
        time = (time + dt) % SWAY_PERIOD
        moveCamera(dt)
        power = if (abs(powerTarget - power) < 0.01f) powerTarget else power + (powerTarget - power) * (1f - exp(-dt * 6f))

        var bass = 0f
        for (i in 1..7) bass += bins.displayBins[i]
        bass /= 7f
        if (bass > slowBass * 1.22f + 0.05f && beat < 0.35f) beat = 1f
        slowBass += (bass - slowBass) * (1f - exp(-dt * 3.2f))
        beat *= exp(-dt * 5.2f)
        show.step(dt, loudnessDb, bins.displayBins, beat, showAllowed, song)
        if (live != null && live.heat != show.heat) live.heat = show.heat
        val foxGoal = if (show.wild && view == SceneView.HOME) 1f else 0f
        foxness += (foxGoal - foxness) * (1f - exp(-dt * if (foxGoal > 0f) 1.9f else 3f))
        if (foxGoal == 0f && foxness < 0.004f) foxness = 0f

        if (!held) {
            lookVelocity += (-look * 70f - lookVelocity * 12f) * dt
            look += lookVelocity * dt
        }
        for (band in 0 until BANDS) if (band != dragBand && dragWeight[band] > 0f) {
            dragWeight[band] = (dragWeight[band] - dt / HANDOVER_SECONDS).coerceAtLeast(0f)
        }

        var loudest = 0f
        for (value in bins.displayBins) if (value > loudest) loudest = value
        music += ((if (loudest > 0.04f) 1f else 0f) - music) * (1f - exp(-dt * 2.5f))
        if (live != null) moveColor(live, mode, dt)

        val bent = updateGround()
        travel += dt * ROWS_PER_SECOND
        while (travel >= 1f) {
            travel -= 1f
            head = (head + ROWS - 1) % ROWS
            serial++
            quietRows++
        }
        if (loudest >= 0.012f || bent || music > 0.02f) quietRows = 0
        writeRow(head)
        rowPhase[head] = live?.phase ?: 0f
        frame++
    }

    private fun moveColor(live: LiveColorState, mode: ColorMode, dt: Float) {
        if (mode == ColorMode.RGB) live.phase = (live.phase + dt * RGB_TURNS_PER_SECOND) % 1f
        if (mode == ColorMode.REACTIVE) {
            var sum = 0f
            var weighted = 0f
            for (i in 0 until 36) {
                val e = bins.displayBins[i] * bins.displayBins[i] * (1f + i * 0.09f)
                sum += e
                weighted += e * i / 35f
            }
            if (sum > 0.01f) live.dominant += (weighted / sum - live.dominant) * (1f - exp(-dt * 4f))
        }
    }

    /** Applied curve plus what the finger is holding. Returns whether it moved. */
    private fun updateGround(): Boolean {
        var moved = false
        for (i in 0 until EQ_POINTS) {
            var db = bins.displayLive31[i]
            for (band in 0 until BANDS) {
                val weight = dragWeight[band]
                if (weight == 0f) continue
                val reach = 1f - abs(i - bandPoint(band)) / 3f
                if (reach > 0f) db += (dragged[band] - bins.displayLive31[bandPoint(band)]) * weight * reach
            }
            if (abs(db - ground[i]) > 0.01f) moved = true
            ground[i] = db
        }
        return moved
    }

    private fun writeRow(row: Int, scale: Float = 1f) {
        val level = rows[row]
        val eq = rowEq[row]
        for (c in 0 until COLUMNS) {
            val u = c / (COLUMNS - 1f)
            val heard = sample(bins.displayBins, 36, u).coerceAtLeast(0f).pow(1.2f) * scale
            level[c] = heard + idleHills(u, serial) * (1f - music)
            eq[c] = sample(ground, EQ_POINTS, u)
        }
    }

    private fun moveCamera(dt: Float) {
        val k = 1f - exp(-dt * CAMERA_SPEED)
        for (i in 0 until CAMERA_SIZE) {
            val goal = cameraGoal(i)
            val next = camera[i] + (goal - camera[i]) * k
            camera[i] = if (abs(goal - next) < 0.0005f * (1f + abs(goal))) goal else next
        }
        topGap *= 1f - k
        if (abs(topGap) < 0.5f) topGap = 0f
    }

    private fun snapCamera() {
        for (i in 0 until CAMERA_SIZE) camera[i] = cameraGoal(i)
        topGap = 0f
        lastTop = Float.NaN
    }

    private fun cameraSettled(): Boolean = topGap == 0f && (0 until CAMERA_SIZE).all { camera[it] == cameraGoal(it) }

    private fun cameraGoal(i: Int): Float = when (i) {
        PITCH -> view.pitch
        PERSPECTIVE -> view.perspective
        DEPTH -> view.depth
        YAW -> view.yaw
        HALF_WIDTH -> view.halfWidth
        CENTRE -> view.centre
        BASE -> view.base
        EQ_GAIN -> view.eqGain
        MUSIC_GAIN -> view.musicGain
        else -> view.front
    }

    // ---- the measured front plane, in pixels of the window

    /** 0 while another camera is in charge, 1 when the front plane can be read and touched. */
    val frontness: Float get() = camera[FRONT]

    fun frontX(band: Int, windowWidth: Float): Float =
        (camera[CENTRE] + (bandPoint(band) / (EQ_POINTS - 1f) * 2f - 1f) * camera[HALF_WIDTH]) * windowWidth / DESIGN_WIDTH

    fun frontY(db: Float, windowHeight: Float): Float =
        (camera[BASE] - db / 12f * camera[EQ_GAIN] * cos(camera[PITCH])) * windowHeight / view.height

    /** Decibels for one pixel of vertical drag on the finished front plane. */
    fun dbPerPixel(windowHeight: Float): Float =
        12f / (SceneView.EQUALIZER.eqGain * cos(SceneView.EQUALIZER.pitch) * windowHeight / SceneView.EQUALIZER.height)

    fun bandDb(band: Int): Float = ground[bandPoint(band)]

    // ---- drawing

    private fun shownTop() = top + topGap

    /** Draws into a canvas that covers the whole screen, at the place given by [place]. */
    fun draw(canvas: Canvas, density: Float, choice: ColorChoice, phase: Float, heat: Float = 0f, dominant: Float = 0f) {
        if (!visible || width < 2f || height < 2f) return
        val y = shownTop()
        if (y + height < 0f) return
        canvas.save()
        canvas.translate(left, y)
        val jolt = show.shake() * 9f * density
        if (jolt > 0.1f) canvas.translate(jolt * sin(show.sinceLanding * 71f), jolt * cos(show.sinceLanding * 83f))
        if (heat > 0f) (1f + 0.014f * beat * heat).let { canvas.scale(it, it, width / 2f, height / 2f) }
        draw(canvas, width, height, density, choice, phase, heat, dominant)
        canvas.restore()
    }

    internal fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        density: Float,
        choice: ColorChoice,
        phase: Float,
        heat: Float = 0f,
        dominant: Float = 0f,
    ) {
        val wild = if (heat > 0f) choice.wild(phase, dominant) else null
        if (wild != null) {
            for (i in 0 until WILD_STEPS) {
                val color = wild.at(i / (WILD_STEPS - 1f))
                wildTable[i * 3] = color.red
                wildTable[i * 3 + 1] = color.green
                wildTable[i * 3 + 2] = color.blue
            }
        }
        val ground = if (wild == null) BLACK else lerp(Color.Black, wild.ground, heat).toArgb()
        val face = fox.takeIf { foxness > 0.01f && heat > 0f }
        val risen = if (face == null) 0f else foxness * heat
        // Seen a little more from above while the face is up.
        val pitch = camera[PITCH] + 0.24f * risen
        val sx = width / DESIGN_WIDTH
        val sy = height / view.height
        val yaw = camera[YAW] + look + sin(time * 0.21f) * 0.07f * (1f - camera[FRONT])
        val cosYaw = cos(yaw)
        val sinYaw = sin(yaw)
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)
        val perspective = camera[PERSPECTIVE]
        val halfWidth = camera[HALF_WIDTH]
        val pivot = 0.6f * abs(camera[YAW])
        val front = camera[FRONT]
        val feather = 1.0f * density

        for (depth in 0 until ROWS) {
            // Painter's order: farthest ridge is written first.
            val slot = ROWS - 1 - depth
            val row = (head + depth) % ROWS
            val d = (depth + if (depth > 0) travel else 0f) / ROWS
            val near = 1f / (1f + perspective * d * camera[DEPTH])
            val waveAt = (d - (1f - beat) * 1.2f) * 7f
            val kick = 1f + exp(-waveAt * waveAt) * beat * 0.4f
            val rise = camera[MUSIC_GAIN] * (1f + 0.25f * heat) * min(1f, d * 14f) * kick
            val fade = min(1f, (1f - d) * 1.4f)
            val strength = if (depth == 0) {
                0f
            } else {
                ((0.10f + 0.98f * fade * near.pow(0.45f)) * (1f - 0.62f * d * front) * (1f - 0.35f * front) * (0.35f + 0.65f * power))
                    .coerceIn(0f, 1f)
            }
            val core = (0.45f + 0.75f * near) * density
            val rowHue = if (choice.mode == ColorMode.RGB) rowPhase[row] else phase
            val level = rows[row]
            val eq = rowEq[row]
            val wz = (d - pivot) * camera[DEPTH]
            for (c in 0 until COLUMNS) {
                val u = c / (COLUMNS - 1f)
                val wx = u * 2f - 1f
                val away = wz * cosYaw - wx * sinYaw
                val scale = 1f / (1f + perspective * (away * cosPitch).coerceAtLeast(-0.6f))
                val relief = face?.height(u, d) ?: 0f
                reliefs[c] = relief
                val music = level[c] * rise * edge(u) * (1f - risen * (0.74f + 0.2f * min(1f, relief * 4f)))
                val up = eq[c] / 12f * camera[EQ_GAIN] + music + relief * risen * (88f + 10f * beat)
                xs[c] = (camera[CENTRE] + (wx * cosYaw + wz * sinYaw) * halfWidth * scale) * sx
                ys[c] = (camera[BASE] - (up * cosPitch + away * sinPitch * halfWidth) * scale) * sy
            }
            val body = (if (front > 0.5f) 300f else 120f * near + 10f) * sy
            for (c in 0 until COLUMNS) {
                val u = c / (COLUMNS - 1f)
                val before = (c - 1).coerceAtLeast(0)
                val after = (c + 1).coerceAtMost(COLUMNS - 1)
                val run = xs[after] - xs[before]
                val slope = if (abs(run) > 0.01f) (ys[after] - ys[before]) / run else 0f
                // Offsets are vertical, so a steep part needs more of it for the same line width.
                val steep = sqrt(1f + slope * slope).coerceAtMost(3.2f)
                val v = (slot * COLUMNS + c) * VERTS
                val x = xs[c]
                val y = ys[c]
                put(v, x, y - (core + feather) * steep)
                put(v + 1, x, y - core * 0.5f * steep)
                put(v + 2, x, y + core * 0.5f * steep)
                put(v + 3, x, y + (core + feather) * steep)
                put(v + 4, x, y)
                put(v + 5, x, y + body)
                // The face catches the light and the ground around it steps back.
                val lit = level[c] * (1f - 0.6f * risen) + risen * reliefs[c] * 0.39f
                val seen = if (reliefs[c] > 0.05f) strength else strength * (1f - 0.72f * risen)
                val argb = shade(choice, wild, heat, u, rowHue, lit, (lit * edge(u) * 1.7f).coerceIn(0f, 1f), seen)
                val clear = argb and 0x00FFFFFF
                colors[v] = clear
                colors[v + 1] = argb
                colors[v + 2] = argb
                colors[v + 3] = clear
                colors[v + 4] = ground
                colors[v + 5] = ground
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, positions.size, positions, 0, null, 0, colors, 0, indices, 0, indices.size, paint)
        } else {
            drawPlain(canvas, density)
        }
        // xs and ys still hold the farthest ridge; the front line needs its own points.
        if (face != null && wild != null) drawFace(canvas, face, risen, wild, sx, sy, yaw, pitch, density)
        if (front > 0.02f) drawFrontPlane(canvas, sx, sy, cosPitch, front, density, choice, wild, heat, phase)
        drawFrontLine(canvas, sx, sy, yaw, pitch, density)
    }

    /** Eyes, ears and marks. They glow, so they are drawn denser than the ridges and over them. */
    private fun drawFace(canvas: Canvas, face: FoxFace, risen: Float, wild: WildColors, sx: Float, sy: Float, yaw: Float, pitch: Float, density: Float) {
        val cosYaw = cos(yaw)
        val sinYaw = sin(yaw)
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)
        val halfWidth = camera[HALF_WIDTH]
        val rise = risen * (88f + 10f * beat)
        val points = face.glow
        for (i in 0 until face.glowCount) {
            val u = points[i * 3]
            val wx = u * 2f - 1f
            val wz = (points[i * 3 + 1] - 0.6f * abs(camera[YAW])) * camera[DEPTH]
            val away = wz * cosYaw - wx * sinYaw
            val scale = 1f / (1f + camera[PERSPECTIVE] * (away * cosPitch).coerceAtLeast(-0.6f))
            val up = points[i * 3 + 2] * rise + sample(ground, EQ_POINTS, u) / 12f * camera[EQ_GAIN]
            face.drawn[i * 2] = (camera[CENTRE] + (wx * cosYaw + wz * sinYaw) * halfWidth * scale) * sx
            face.drawn[i * 2 + 1] = (camera[BASE] - (up * cosPitch + away * sinPitch * halfWidth) * scale) * sy
        }
        val light = lerp(wild.bright, WildColors.Bone, 0.92f)
        line.color = argb(risen * (0.85f + 0.15f * beat), light.red, light.green, light.blue)
        line.strokeWidth = 2.1f * density
        canvas.drawLines(face.drawn, 0, face.glowCount * 2, line)
    }

    /** Hardware canvases before Android 10 ignore vertex colours. */
    private fun drawPlain(canvas: Canvas, density: Float) {
        line.strokeWidth = density * 1.2f
        for (slot in 0 until ROWS step 2) {
            path.rewind()
            for (c in 0 until COLUMNS) {
                val v = (slot * COLUMNS + c) * VERTS + 4
                if (c == 0) path.moveTo(positions[v * 2], positions[v * 2 + 1]) else path.lineTo(positions[v * 2], positions[v * 2 + 1])
            }
            line.color = colors[(slot * COLUMNS + COLUMNS / 2) * VERTS + 1]
            canvas.drawPath(path, line)
        }
    }

    /** Decibel lines and the hatching between 0 dB and the curve, lit by the music at that frequency. */
    private fun drawFrontPlane(
        canvas: Canvas,
        sx: Float,
        sy: Float,
        cosPitch: Float,
        front: Float,
        density: Float,
        choice: ColorChoice,
        wild: WildColors?,
        heat: Float,
        phase: Float,
    ) {
        val from = (camera[CENTRE] - camera[HALF_WIDTH]) * sx
        val span = camera[HALF_WIDTH] * 2f * sx
        val zero = camera[BASE] * sy
        val gain = camera[EQ_GAIN] * cosPitch * sy / 12f
        line.strokeWidth = density
        for (db in -12..12 step 6) {
            line.color = white(front * if (db == 0) 0.30f else 0.10f)
            canvas.drawLine(from, zero - db * gain, from + span, zero - db * gain, line)
        }
        line.strokeWidth = 1.25f * density
        for (i in 0 until HATCHES) {
            val u = i / (HATCHES - 1f)
            val x = from + span * u
            val y = zero - sample(ground, EQ_POINTS, u) * gain
            if (abs(y - zero) < density) continue
            val level = sample(bins.displayBins, 36, u).coerceIn(0f, 1f)
            val calm = choice.at(u, phase, 1f)
            val color = if (wild == null) calm else lerp(calm, wild.at(0.35f + 0.5f * level), heat)
            line.color = argb(front * (0.28f + 0.72f * level) * (0.4f + 0.6f * power), color.red, color.green, color.blue)
            canvas.drawLine(x, zero, x, y, line)
        }
    }

    private fun drawFrontLine(canvas: Canvas, sx: Float, sy: Float, yaw: Float, pitch: Float, density: Float) {
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)
        val wz = -0.6f * abs(camera[YAW]) * camera[DEPTH]
        path.rewind()
        for (i in 0..FRONT_POINTS) {
            val u = i / FRONT_POINTS.toFloat()
            val wx = u * 2f - 1f
            val away = wz * cos(yaw) - wx * sin(yaw)
            val scale = 1f / (1f + camera[PERSPECTIVE] * (away * cosPitch).coerceAtLeast(-0.6f))
            val x = (camera[CENTRE] + (wx * cos(yaw) + wz * sin(yaw)) * camera[HALF_WIDTH] * scale) * sx
            val up = sample(ground, EQ_POINTS, u) / 12f * camera[EQ_GAIN]
            val y = (camera[BASE] - (up * cosPitch + away * sinPitch * camera[HALF_WIDTH]) * scale) * sy
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        line.color = white(0.45f + 0.5f * power)
        line.strokeWidth = 2f * density
        canvas.drawPath(path, line)
    }

    private fun shade(
        choice: ColorChoice,
        wild: WildColors?,
        heat: Float,
        u: Float,
        hue: Float,
        level: Float,
        shown: Float,
        strength: Float,
    ): Int {
        if (strength == 0f) return 0
        val calm = choice.at(u, hue, level * 1.6f)
        var red = calm.red
        var green = calm.green
        var blue = calm.blue
        if (wild != null) {
            // Thousands of points per picture: a table, because mixing two colours properly is slow.
            val o = ((level * 1.6f).coerceIn(0f, 1f) * (WILD_STEPS - 1) + 0.5f).toInt() * 3
            red += (wildTable[o] - red) * heat
            green += (wildTable[o + 1] - green) * heat
            blue += (wildTable[o + 2] - blue) * heat
        }
        // Valleys sink towards a dim version of the colour, peaks burn towards white.
        val dim = 0.62f + 0.38f * shown
        val hot = ((shown - 0.45f) / 0.55f).coerceIn(0f, 1f) * 0.8f
        fun channel(v: Float) = v * dim + (1f - v * dim) * hot
        return argb(strength, channel(red), channel(green), channel(blue))
    }

    private fun put(vertex: Int, x: Float, y: Float) {
        positions[vertex * 2] = x
        positions[vertex * 2 + 1] = y
    }

    internal companion object {
        const val ROWS = 50
        const val COLUMNS = 64
        const val BANDS = 10
        private const val EQ_POINTS = 31
        private const val VERTS = 6
        private val STRIPS = arrayOf(4 to 5, 0 to 1, 1 to 2, 2 to 3)
        private const val HATCHES = 104
        private const val WILD_STEPS = 48
        private const val FRONT_POINTS = 96
        private const val DESIGN_WIDTH = 412f
        private const val ROWS_PER_SECOND = 20f
        private const val RGB_TURNS_PER_SECOND = 0.09f
        private const val CAMERA_SPEED = 8.5f
        // One full turn of the slow sway, so the clock never grows.
        private const val SWAY_PERIOD = 6.2831855f / 0.21f
        private const val HANDOVER_SECONDS = 1.6f
        // 60 fps is plenty; a 120 Hz panel would double the work.
        private const val MIN_FRAME_SECONDS = 0.0145f
        private const val BLACK = 0xFF000000.toInt()

        private const val PITCH = 0
        private const val PERSPECTIVE = 1
        private const val DEPTH = 2
        private const val YAW = 3
        private const val HALF_WIDTH = 4
        private const val CENTRE = 5
        private const val BASE = 6
        private const val EQ_GAIN = 7
        private const val MUSIC_GAIN = 8
        private const val FRONT = 9
        private const val CAMERA_SIZE = 10

        /** Index of a 10-band centre (31 Hz to 16 kHz) among the 31 third-octave points. */
        fun bandPoint(band: Int) = 2 + band * 3

        private fun edge(u: Float): Float {
            val x = min(1f, min(u, 1f - u) * 9f)
            return x * x * (3f - 2f * x)
        }

        /** Calm ground for when nothing plays. */
        private fun idleHills(u: Float, serial: Int): Float {
            val z = serial * 0.16f
            val a = sin(u * 8.1f + z * 0.9f) + sin(u * 14.3f - z * 0.63f + 1.7f) * 0.6f + sin(u * 4.7f + z * 1.31f + 0.6f) * 0.8f
            return (a * 0.11f + 0.04f).coerceAtLeast(0f)
        }

        private fun white(alpha: Float): Int = ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24) or 0xFFFFFF

        private fun argb(alpha: Float, red: Float, green: Float, blue: Float): Int {
            fun byte(v: Float) = (v * 255f).toInt().coerceIn(0, 255)
            return (byte(alpha) shl 24) or (byte(red) shl 16) or (byte(green) shl 8) or byte(blue)
        }

        /** Catmull-Rom through evenly spaced samples. */
        fun sample(values: FloatArray, count: Int, u: Float): Float {
            val position = u * (count - 1)
            val i = position.toInt().coerceIn(0, count - 2)
            val f = position - i
            val a = values[(i - 1).coerceAtLeast(0)]
            val b = values[i]
            val c = values[i + 1]
            val d = values[(i + 2).coerceAtMost(count - 1)]
            return b + 0.5f * f * (c - a + f * (2f * a - 5f * b + 4f * c - d + f * (3f * (b - c) + d - a)))
        }
    }
}
