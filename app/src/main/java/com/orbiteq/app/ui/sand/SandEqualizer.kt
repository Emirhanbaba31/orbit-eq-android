package com.orbiteq.app.ui.sand

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.ui.components.FADER_MAX_TRIM_DB
import com.orbiteq.app.ui.components.FADER_MIN_TRIM_DB
import com.orbiteq.app.ui.components.applyZeroMagneticSnap
import com.orbiteq.app.ui.components.formatSignedDb
import com.orbiteq.app.ui.components.slab
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The glass in front of the sand: its frame, the scale, and the finger that draws the curve.
 *
 * A touch between the posts sets the sand to its height at once; a sweep draws every band on its way.
 * What is seen is the sound that is applied, what is saved is the difference the user made.
 */
@Composable
internal fun SandEqualizer(trimsDb: List<Float>, onTrimChange: (Int, Float) -> Unit, modifier: Modifier = Modifier) {
    val scene = LocalSand.current ?: return
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val trims by rememberUpdatedState(trimsDb)
    val change by rememberUpdatedState(onTrimChange)
    var active by remember { mutableIntStateOf(-1) }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val small = ReadoutStyle.copy(fontSize = 12.sp)
    val big = ReadoutStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)

    Box(modifier.fillMaxSize()) {
        // For TalkBack the bands lie where the glass is, clear of the title and its button.
        Row(Modifier.fillMaxWidth().fillMaxHeight(GLASS_END).padding(top = GLASS_TOP)) {
            for (band in 0 until SandScene.BANDS) {
                val trim = trimsDb.getOrElse(band) { 0f }
                val name = "${PleasureProfiles.ISO_LABELS[band]} Hz"
                Spacer(
                    Modifier.weight(1f).fillMaxHeight().testTag("eq_band_$band").semantics {
                        contentDescription = name
                        stateDescription = "${formatSignedDb(trim)} dB"
                        progressBarRangeInfo = ProgressBarRangeInfo(trim, FADER_MIN_TRIM_DB..FADER_MAX_TRIM_DB)
                        setProgress { target ->
                            onTrimChange(band, applyZeroMagneticSnap(target))
                            true
                        }
                    },
                )
            }
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .testTag("eq_glass")
                .pointerInput(scene) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        val room = 14.dp.toPx()
                        val left = scene.glassX(-1f, width)
                        val right = scene.glassX(1f, width)
                        // Beside the glass the page scrolls as usual.
                        if (scene.place != SandPlace.GLASS || down.position.x !in left - room..right + room ||
                            down.position.y !in scene.glassY(SandScene.RANGE_DB, height) - room..scene.glassFloor(height)
                        ) {
                            return@awaitEachGesture
                        }
                        down.consume()
                        val base = FloatArray(SandScene.BANDS) { scene.bandDb(it) - trims.getOrElse(it) { 0f } }
                        val sent = FloatArray(SandScene.BANDS) { trims.getOrElse(it) { 0f } }
                        var lastBand = -1
                        var lastTotal = 0f

                        fun set(band: Int, total: Float, finger: Float) {
                            val next = applyZeroMagneticSnap(total - base[band])
                            if (next == 0f && sent[band] != 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scene.holdBand(band, base[band] + next, finger)
                            if (abs(next - sent[band]) >= 0.05f || (next == 0f && sent[band] != 0f)) {
                                sent[band] = next
                                change(band, next)
                            }
                        }

                        fun follow(at: Offset) {
                            val across = ((at.x - left) / (right - left)).coerceIn(0f, 1f)
                            val band = (across * (SandScene.BANDS - 1)).roundToInt()
                            val total = scene.glassDb(at.y, height).coerceIn(-SandScene.RANGE_DB, SandScene.RANGE_DB)
                            val finger = across * 2f - 1f
                            // A fast sweep still touches every band on its way.
                            if (lastBand >= 0 && abs(band - lastBand) > 1) {
                                val towards = if (band > lastBand) 1 else -1
                                var between = lastBand + towards
                                while (between != band) {
                                    val part = (between - lastBand).toFloat() / (band - lastBand)
                                    set(between, lastTotal + (total - lastTotal) * part, finger)
                                    between += towards
                                }
                            }
                            if (band != lastBand && lastBand >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            set(band, total, finger)
                            active = band
                            lastBand = band
                            lastTotal = total
                        }
                        try {
                            follow(down.position)
                            drag(down.id) { event ->
                                // Another finger may have opened another page meanwhile.
                                if (scene.place == SandPlace.GLASS) follow(event.position)
                                event.consume()
                            }
                        } finally {
                            active = -1
                            scene.releaseBand()
                        }
                    }
                }
                .drawBehind {
                    val left = scene.glassX(-1f, size.width)
                    val right = scene.glassX(1f, size.width)
                    for (db in SCALE) {
                        val y = scene.glassY(db, size.height)
                        drawLine(Color.White, Offset(left, y), Offset(right, y), 1.dp.toPx(), alpha = if (db == 0f) 0.34f else 0.10f)
                    }
                    val floor = scene.glassFloor(size.height)
                    frame(left, right, scene.glassY(SandScene.RANGE_DB, size.height) - 14.dp.toPx(), floor)
                    for (band in 0 until SandScene.BANDS) {
                        val x = scene.glassX(band / (SandScene.BANDS - 1f) * 2f - 1f, size.width)
                        val on = band == active
                        val label = measurer.measure(PleasureProfiles.ISO_LABELS[band], if (on) small.copy(fontWeight = FontWeight.SemiBold) else small)
                        val margin = 14.dp.toPx()
                        val start = (x - label.size.width / 2f).coerceIn(margin, size.width - margin - label.size.width)
                        drawText(label, if (on) colors.textPrimary else colors.textSecondary, Offset(start, floor + 19.dp.toPx()))
                    }
                }
                .drawBehind {
                    if (active < 0) return@drawBehind
                    scene.frame
                    val db = scene.bandDb(active)
                    val x = scene.glassX(active / (SandScene.BANDS - 1f) * 2f - 1f, size.width)
                    val y = scene.glassY(db, size.height)
                    val text = measurer.measure("${formatSignedDb(db)} dB", big)
                    val plate = Size(text.size.width + 26.dp.toPx(), 38.dp.toPx())
                    val at = Offset(
                        (x - plate.width / 2).coerceIn(12.dp.toPx(), size.width - plate.width - 12.dp.toPx()),
                        (y - 80.dp.toPx()).coerceAtLeast(2.dp.toPx()),
                    )
                    val shade = 10.dp.toPx()
                    drawRoundRect(Color.Black, at - Offset(shade / 2, shade / 4), Size(plate.width + shade, plate.height + shade), CornerRadius(16.dp.toPx()), alpha = 0.45f)
                    translate(at.x, at.y) { slab(11.dp.toPx(), size = plate) }
                    drawText(text, topLeft = Offset(at.x + (plate.width - text.size.width) / 2, at.y + (plate.height - text.size.height) / 2))
                },
        )
    }
}

private val GLASS_TOP = 84.dp

/** Part of the window above the floor of the glass. */
private const val GLASS_END = 0.9f
private val SCALE = floatArrayOf(12f, 6f, 0f, -6f, -12f)
private val POST = arrayOf(0f to Color(0xFF4B4943), 0.4f to Color(0xFFA29E95), 1f to Color(0xFF2A2926))
private val BASE = arrayOf(0f to Color(0xFF8C887F), 0.25f to Color(0xFF3D3B36), 1f to Color(0xFF171614))

/** Two posts and the bar they stand on. */
private fun DrawScope.frame(left: Float, right: Float, top: Float, floor: Float) {
    val wide = 5.dp.toPx()
    val round = CornerRadius(2.5.dp.toPx())
    for (x in floatArrayOf(left - 9.dp.toPx(), right + 4.dp.toPx())) {
        drawRoundRect(Brush.horizontalGradient(*POST, startX = x, endX = x + wide), Offset(x, top), Size(wide, floor - top + 4.dp.toPx()), round)
    }
    val bar = Offset(left - 14.dp.toPx(), floor + 1.dp.toPx())
    val high = 10.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(*BASE, startY = bar.y, endY = bar.y + high),
        topLeft = bar,
        size = Size(right - left + 28.dp.toPx(), high),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
}
