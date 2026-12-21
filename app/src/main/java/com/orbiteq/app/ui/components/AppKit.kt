package com.orbiteq.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle

/** Side margin shared by every page. */
internal val PageMargin = 22.dp

internal val ControlShape = RoundedCornerShape(18.dp)
internal val SlabCorner = 13.dp

/** Colour of active controls. Read it while drawing only, it can change every frame. */
@Composable
internal fun rememberLiveAccent(): () -> Color {
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    return remember(choice, live) { { live.control(live.preview ?: choice) } }
}

// ---- a page opens

/** Time since the page was opened. Its parts rise one after the other; what is scrolled to later just stands there. */
@Stable
internal class PageOpening(done: Boolean) {
    var millis by mutableFloatStateOf(if (done) DONE else 0f)
        internal set

    companion object {
        const val DONE = 1_600f
    }
}

private val LocalPageOpening = staticCompositionLocalOf { PageOpening(done = true) }
private val RiseEasing = CubicBezierEasing(0.2f, 1f, 0.3f, 1f)

@Composable
internal fun OpeningPage(content: @Composable () -> Unit) {
    val reducedMotion = LocalReducedMotion.current
    val opening = remember { PageOpening(done = reducedMotion) }
    LaunchedEffect(opening) {
        if (reducedMotion) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (opening.millis < PageOpening.DONE) withFrameNanos { opening.millis = (it - start) / 1e6f }
    }
    CompositionLocalProvider(LocalPageOpening provides opening, content = content)
}

/** Part number [order] of a page, counted from the top. */
@Composable
internal fun Modifier.rise(order: Int): Modifier {
    val opening = LocalPageOpening.current
    return graphicsLayer {
        val t = ((opening.millis - 150f - 50f * order) / 600f).coerceIn(0f, 1f)
        translationY = (1f - RiseEasing.transform(t)) * 26.dp.toPx()
        alpha = (t * 1.35f).coerceAtMost(1f)
    }
}

/** One group of settings, closed by a hairline. */
@Composable
internal fun SectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 16.dp),
    divider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hairline = LocalOrbitColors.current.borderHairline
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                if (divider) drawLine(hairline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(contentPadding),
        content = content,
    )
}

// ---- switch

/** Sand runs in under a turned knob. Pass null for [onCheckedChange] when the whole row is the touch target. */
@Composable
internal fun AppSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val paint = rememberSandPaint()
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.68f, stiffness = 300f),
        label = "switch",
    )
    val groove = remember { Path() }
    val touch = if (onCheckedChange != null) {
        Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
    } else {
        Modifier
    }
    Box(modifier = modifier.then(touch).sizeIn(minHeight = 48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 62.dp, height = 34.dp)) {
            val corner = size.height / 2
            cut(corner)
            val inset = 3.dp.toPx()
            val travel = 28.dp.toPx()
            val radius = 14.dp.toPx()
            val x = inset + radius + travel * position
            if (position > 0.01f) {
                groove.rewind()
                groove.addRoundRect(RoundRect(Rect(inset, inset, size.width - inset, size.height - inset), CornerRadius(corner - inset)))
                clipPath(groove) {
                    // The sand comes along with the knob instead of just appearing.
                    with(paint) { sand(Offset(x - size.width, 0f), size, slide = x) }
                }
            }
            cutEdge(corner)
            knob(Offset(x, size.height / 2), radius, position * 240f)
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        AppSwitch(checked = checked, onCheckedChange = null)
    }
}

// ---- one of a few

/** A slab in a groove slides to the chosen word; a line of sand marks it. With [Role.Tab] these are the tabs of a page. */
@Composable
internal fun <T> SegmentedRow(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 50.dp,
    role: Role = Role.RadioButton,
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    val paint = rememberSandPaint()
    val index = options.indexOfFirst { it.first == selectedOption }
    val place by animateFloatAsState(
        targetValue = index.coerceAtLeast(0).toFloat(),
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 330f),
        label = "segment",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val corner = 15.dp.toPx()
                cut(corner)
                cutEdge(corner)
                if (index < 0) return@drawBehind
                val gap = 4.dp.toPx()
                val cell = (size.width - gap * 2) / options.size
                val thumb = Size(cell, size.height - gap * 2)
                val from = place.coerceIn(0f, options.size - 1f)
                val at = Offset(gap + cell * if (layoutDirection == LayoutDirection.Rtl) options.size - 1f - from else from, gap)
                slab(11.dp.toPx(), at, thumb)
                sandLine(paint, Offset(at.x + 12.dp.toPx(), at.y + thumb.height - 7.5.dp.toPx()), cell - 24.dp.toPx())
            }
            // The groove belongs to the touch target of its words.
            .padding(horizontal = 4.dp)
            .selectableGroup(),
    ) {
        options.forEach { (option, label) ->
            val selected = option == selectedOption
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .then(optionTestTag?.let { Modifier.testTag(it(option)) } ?: Modifier)
                    .selectable(
                        selected = selected,
                        role = role,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(option) },
                    )
                    .padding(start = 3.dp, end = 3.dp, top = 9.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                FittingText(label, MaterialTheme.typography.labelMedium, if (selected) colors.textPrimary else colors.textSecondary)
            }
        }
    }
}

/** Words in a narrow place. With large letters they shrink instead of being cut off or broken in the middle. */
@Composable
internal fun FittingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = BasicText(
    text = text,
    modifier = modifier,
    style = style.copy(textAlign = TextAlign.Center, color = color),
    maxLines = if (' ' in text) 2 else 1,
    overflow = TextOverflow.Ellipsis,
    autoSize = TextAutoSize.StepBased(minFontSize = (11f / LocalDensity.current.fontScale).sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
)

/** Short line of sand under what is chosen. */
internal fun DrawScope.sandLine(paint: SandPaint, topLeft: Offset, width: Float, height: Float = 2.5.dp.toPx()) {
    if (width <= 0f) return
    val line = Path().apply { addRoundRect(RoundRect(Rect(topLeft, Size(width, height)), CornerRadius(height / 2))) }
    clipPath(line) { with(paint) { sand(topLeft, Size(width, height), slide = topLeft.x) } }
}

// ---- buttons

/** A metal slab with a word on it. */
@Composable
internal fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalOrbitColors.current.textPrimary,
    enabled: Boolean = true,
) = SlabButton(text, onClick, modifier, color, enabled, marked = false)

/** The answer a dialog is waiting for: the same slab with a line of sand. */
@Composable
internal fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    SlabButton(text, onClick, modifier, LocalOrbitColors.current.textPrimary, enabled, marked = true)

@Composable
private fun SlabButton(text: String, onClick: () -> Unit, modifier: Modifier, color: Color, enabled: Boolean, marked: Boolean) {
    val press = remember { MutableInteractionSource() }
    val paint = rememberSandPaint()
    Box(
        modifier = modifier
            .padding(vertical = 4.dp)
            .heightIn(min = 48.dp)
            .pressedSlab(SlabCorner, press, enabled)
            .clip(RoundedCornerShape(SlabCorner))
            .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind {
                if (!marked) return@drawBehind
                val width = (size.width - 32.dp.toPx()).coerceAtMost(72.dp.toPx())
                sandLine(paint, Offset((size.width - width) / 2, size.height - 8.5.dp.toPx()), width)
            }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
    }
}

// ---- words and numbers

@Composable
internal fun ReadoutPair(label: String, value: String, modifier: Modifier = Modifier, active: Boolean = true) {
    val colors = LocalOrbitColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted, maxLines = 1)
        Text(
            text = value,
            style = ReadoutStyle.copy(
                fontSize = MaterialTheme.typography.titleSmall.fontSize,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (active) colors.textPrimary else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LabelledValue(label: String, value: String, modifier: Modifier = Modifier, active: Boolean = true) {
    val colors = LocalOrbitColors.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
        Text(
            text = value,
            style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize, fontWeight = FontWeight.Medium),
            color = if (active) colors.textPrimary else colors.textSecondary,
        )
    }
}

/** A row that leads somewhere else. */
@Composable
internal fun LinkRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, hint: String = "", divider: Boolean = true) {
    val colors = LocalOrbitColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                if (divider) drawLine(colors.borderHairline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Chevron { 0f }
    }
}

@Composable
internal fun Chevron(modifier: Modifier = Modifier, turn: () -> Float) {
    val ink = LocalOrbitColors.current.textSecondary
    Canvas(modifier.padding(end = 3.dp).size(width = 8.dp, height = 14.dp).graphicsLayer { rotationZ = turn() }) {
        val stroke = 1.6.dp.toPx()
        drawLine(ink, Offset(stroke, stroke), Offset(size.width - stroke, size.height / 2), stroke, StrokeCap.Round)
        drawLine(ink, Offset(size.width - stroke, size.height / 2), Offset(stroke, size.height - stroke), stroke, StrokeCap.Round)
    }
}

/** A setting that opens in place. [summary] says what is set, so most visits need no tap. */
@Composable
internal fun FoldSection(
    title: String,
    summary: String,
    testTag: String,
    modifier: Modifier = Modifier,
    summaryColor: Color = LocalOrbitColors.current.textSecondary,
    open: Boolean? = null,
    onOpenChange: (Boolean) -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    var own by rememberSaveable { mutableStateOf(false) }
    val opened = open ?: own
    val turn by animateFloatAsState(if (opened) 90f else 0f, if (reducedMotion) snap() else spring(stiffness = 420f), label = "fold")
    SectionCard(modifier, contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .testTag(testTag)
                .toggleable(value = opened, role = Role.Button) {
                    own = it
                    onOpenChange(it)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                text = summary,
                modifier = Modifier.widthIn(max = 168.dp),
                style = MaterialTheme.typography.bodySmall,
                color = summaryColor,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Chevron { turn }
        }
        AnimatedVisibility(
            visible = opened,
            enter = if (reducedMotion) expandVertically(snap()) else expandVertically(spring(stiffness = 380f)) + fadeIn(),
            exit = if (reducedMotion) shrinkVertically(snap()) else shrinkVertically(spring(stiffness = 380f)) + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), content = content)
        }
    }
}
