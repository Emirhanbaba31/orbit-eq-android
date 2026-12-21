package com.orbiteq.app.ui.components

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

private const val LAYERS = 10
private const val CURVE_STEPS = 36
private const val HISTORY = 120

/** The sound profiles as small landscapes made of their own curve. Swipe or tap. */
@Composable
internal fun ProfileStrip(selected: PleasureMode, onSelect: (PleasureMode) -> Unit, modifier: Modifier = Modifier) {
    val modes = PleasureMode.entries
    val pager = rememberPagerState(initialPage = selected.ordinal) { modes.size }
    val current by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(selected) {
        if (pager.currentPage != selected.ordinal || pager.currentPageOffsetFraction != 0f) {
            if (reducedMotion) pager.scrollToPage(selected.ordinal) else pager.animateScrollToPage(selected.ordinal)
        }
    }
    LaunchedEffect(pager) {
        // Only a swipe by hand selects; autopilot moving the strip must not count as a choice.
        pager.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Stop || interaction is DragInteraction.Cancel) {
                val before = current
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                val mode = modes[pager.settledPage]
                // Something else chose while the strip was still rolling: follow that instead.
                if (before != current) pager.scrollToPage(current.ordinal) else if (mode != current) select(mode)
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val page = 124.dp
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(page),
            snapPosition = SnapPosition.Start,
            contentPadding = PaddingValues(horizontal = (maxWidth - page) / 2),
            beyondViewportPageCount = modes.size,
            modifier = Modifier.selectableGroup(),
        ) { index ->
            val mode = modes[index]
            ProfileCard(
                mode = mode,
                selected = mode == selected,
                nearness = { (1f - abs(index - pager.currentPage - pager.currentPageOffsetFraction)).coerceIn(0f, 1f) },
                onClick = { select(mode) },
            )
        }
    }
}

@Composable
private fun ProfileCard(mode: PleasureMode, selected: Boolean, nearness: () -> Float, onClick: () -> Unit) {
    val colors = LocalOrbitColors.current
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    val scene = LocalScene.current
    val curve = remember(mode) { PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(mode)) }
    Box(
        Modifier
            .fillMaxWidth()
            .testTag("profile_${mode.name.lowercase()}")
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Spacer(
            Modifier.fillMaxWidth().height(84.dp).drawWithCache {
                val path = Path()
                val far = colors.textSecondary
                onDrawBehind {
                    val near = nearness()
                    if (near > 0f) scene?.frame
                    val levels = scene?.levels
                    val full = size.width * (0.72f + 0.22f * near)
                    val front = SolidColor(lerp(far, colors.textPrimary, near))
                    val behind: Brush = when {
                        near < 0.02f -> SolidColor(far)
                        choice.mode == ColorMode.SOLID -> SolidColor(lerp(far, choice.readable, near))
                        else -> Brush.horizontalGradient(
                            List(6) { lerp(far, choice.at(it / 5f, live.phase, 1f), near) },
                            (size.width - full) / 2f,
                            (size.width + full) / 2f,
                        )
                    }
                    for (layer in LAYERS - 1 downTo 0) {
                        val back = layer / (LAYERS - 1f)
                        val width = full * (1f - back * 0.32f)
                        val left = (size.width - width) / 2f
                        val base = size.height * 0.72f - back * (24f + 8f * near).dp.toPx()
                        val gain = (18f + 9f * near).dp.toPx() / 12f * (1f - back * 0.4f)
                        path.rewind()
                        for (i in 0..CURVE_STEPS) {
                            val u = i / CURVE_STEPS.toFloat()
                            val heard = if (levels == null) 0f else LandscapeScene.sample(levels, 36, u).coerceIn(0f, 1f)
                            val y = base - LandscapeScene.sample(curve, 31, u) * gain - heard * near * (1f - back) * 5.dp.toPx() * (if (layer == 0) 0f else 1f)
                            if (i == 0) path.moveTo(left, y) else path.lineTo(left + u * width, y)
                        }
                        drawPath(
                            path = path,
                            brush = if (layer == 0) front else behind,
                            alpha = (if (layer == 0) 1f else 0.8f - back * 0.6f) * (0.62f + 0.38f * near),
                            style = Stroke((if (layer == 0) 1.4f + 0.6f * near else 1f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            },
        )
        Text(
            text = modeDisplayName(mode),
            modifier = Modifier.align(Alignment.BottomCenter).padding(top = 84.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One correction of the autopilot over the last quarter minute, around its zero line. */
@Composable
internal fun CorrectionTrace(label: String, valueDb: Float, position: Float, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    val scene = LocalScene.current
    val reducedMotion = LocalReducedMotion.current
    val safe = if (valueDb.isFinite()) valueDb else 0f
    val history = remember { FloatArray(HISTORY) { safe } }
    var end by remember { mutableFloatStateOf(safe) }
    var version by remember { mutableStateOf(0) }
    val target by rememberUpdatedState(safe)
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        while (true) {
            // Stops once the whole trace is one flat line.
            if (history.all { it == target }) snapshotFlow { target }.first { next -> history.any { it != next } }
            delay(125)
            history.copyInto(history, 0, 1, HISTORY)
            end += (target - end) * 0.3f
            if (abs(target - end) < 0.02f) end = target
            history[HISTORY - 1] = end
            version++
        }
    }
    LabelledTrace(label, formatSignedDb(valueDb) + " dB", modifier) {
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val path = Path()
                onDrawBehind {
                    version
                    if (choice.mode != ColorMode.SOLID) scene?.frame
                    val color = (live.preview ?: choice).at(position, live.phase, 1f)
                    val middle = size.height / 2f
                    val gain = middle / 6f
                    val step = size.width / (HISTORY - 1)
                    fun y(i: Int) = middle - (if (reducedMotion) target else history[i]).coerceIn(-6f, 6f) * gain
                    drawLine(colors.textPrimary, Offset(0f, middle), Offset(size.width, middle), 1.dp.toPx(), alpha = 0.16f)
                    path.rewind()
                    for (i in 0 until HISTORY) {
                        val x = i * step
                        drawLine(color, Offset(x, middle), Offset(x, y(i)), 1.dp.toPx(), alpha = 0.08f + 0.5f * i / HISTORY)
                        if (i == 0) path.moveTo(x, y(i)) else path.lineTo(x, y(i))
                    }
                    drawPath(path, color, style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
                    drawCircle(Color.White, 2.6.dp.toPx(), Offset(size.width, y(HISTORY - 1)))
                }
            },
        )
    }
}

@Composable
private fun LabelledTrace(label: String, value: String, modifier: Modifier, trace: @Composable () -> Unit) {
    val colors = LocalOrbitColors.current
    androidx.compose.foundation.layout.Row(modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.17f), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
        Box(Modifier.weight(0.63f).height(34.dp)) { trace() }
        Text(
            value,
            Modifier.weight(0.20f),
            style = com.orbiteq.app.ui.theme.ReadoutStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
            color = colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 1,
        )
    }
}

/** Power as a thin ring that breathes with the beat. */
@Composable
internal fun PowerRing(on: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val scene = LocalScene.current
    val accent = rememberLiveAccent()
    Spacer(
        modifier.drawBehind {
            scene?.frame
            val pulse = if (on) scene?.beat ?: 0f else 0f
            val radius = 20.dp.toPx()
            drawCircle(if (on) accent() else colors.textMuted, radius, style = Stroke((1.6f + 1.6f * pulse).dp.toPx()))
            val ink = if (on) colors.textPrimary else colors.textSecondary
            val r = 7.5.dp.toPx()
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(ink, center + Offset(0f, -9.5.dp.toPx()), center + Offset(0f, -1.5.dp.toPx()), stroke.width, StrokeCap.Round)
            drawArc(ink, -52f, 284f, false, center - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = stroke)
        },
    )
}
