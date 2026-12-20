package com.orbiteq.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle

/** The only corner in the app: a planed edge, not a pill. */
internal val PlaneShape = RoundedCornerShape(3.dp)

/** A stretch of the page under one hairline. Replaces cards: no fill, no frame. */
@Composable
internal fun TiniSection(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(top = 18.dp, bottom = 6.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalOrbitColors.current
    val line = if (highlighted) colors.borderActive else colors.borderHairline
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(contentPadding),
        content = content,
    )
}

/** On/off as a kanun lever: lifted against the string when on, lying flat when off. */
@Composable
internal fun Mandal(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val reduced = LocalReducedMotion.current
    val lift by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "mandal",
    )
    Canvas(modifier = modifier.size(width = 46.dp, height = 28.dp)) {
        val y = size.height * 0.72f
        val pivot = Offset(size.width * 0.5f, y)
        drawLine(
            color = if (checked) colors.primaryAccent else colors.gridMajor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.5.dp.toPx(),
        )
        val angle = Math.toRadians(-90.0 * lift)
        val length = 17.dp.toPx()
        drawLine(
            color = if (checked) colors.primaryAccent else colors.textMuted,
            start = pivot,
            end = Offset(
                pivot.x + (length * kotlin.math.cos(angle)).toFloat(),
                pivot.y + (length * kotlin.math.sin(angle)).toFloat(),
            ),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Butt,
        )
    }
}

/** A lever that is its own touch target. */
@Composable
internal fun MandalSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .sizeIn(minWidth = 56.dp, minHeight = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Mandal(checked)
    }
}

/** A labelled lever row. */
@Composable
internal fun MandalRow(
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
            .heightIn(min = 56.dp)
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
        Mandal(checked)
    }
}

/** Material slider behaviour and semantics, drawn as a string with a sliding lever. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = LocalOrbitColors.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val origin = if (valueRange.start < 0f && valueRange.endInclusive > 0f) -valueRange.start / span else 0f
    val accent = if (enabled) colors.primaryAccent else colors.textMuted
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        thumb = {
            Canvas(Modifier.size(width = 12.dp, height = 26.dp)) {
                drawRoundRect(
                    color = if (enabled) colors.textPrimary else colors.textMuted,
                    topLeft = Offset(size.width / 2 - 3.5.dp.toPx(), 0f),
                    size = Size(7.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                )
            }
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(26.dp)) {
                val y = size.height / 2
                drawLine(colors.gridMajor, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
                drawLine(
                    color = accent,
                    start = Offset(size.width * origin, y),
                    end = Offset(size.width * fraction, y),
                    strokeWidth = 3.dp.toPx(),
                )
                if (origin > 0f) {
                    val x = size.width * origin
                    drawLine(colors.textMuted, Offset(x, y - 6.dp.toPx()), Offset(x, y + 6.dp.toPx()), 1.5.dp.toPx())
                }
            }
        },
    )
}

/** One choice of a few: words on a shared string, the chosen one underlined thick. */
@Composable
internal fun <T> WordChoiceRow(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 48.dp,
    role: Role = Role.RadioButton,
) {
    val colors = LocalOrbitColors.current
    Row(modifier = modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { (option, label) ->
            val selected = option == selectedOption
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .then(optionTestTag?.let { Modifier.testTag(it(option)) } ?: Modifier)
                    .selectable(selected = selected, role = role, onClick = { onSelect(option) })
                    .drawBehind {
                        val stroke = if (selected) 4.dp.toPx() else 1.dp.toPx()
                        drawLine(
                            color = if (selected) colors.primaryAccent else colors.gridMajor,
                            start = Offset(0f, size.height - 2.dp.toPx()),
                            end = Offset(size.width, size.height - 2.dp.toPx()),
                            strokeWidth = stroke,
                        )
                    }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    ),
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Plain text action, 48dp tall, accent coloured. */
@Composable
internal fun WordButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalOrbitColors.current.primaryAccent,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** A fact: quiet name, live value. */
@Composable
internal fun ReadoutPair(label: String, value: String, modifier: Modifier = Modifier, active: Boolean = true) {
    val colors = LocalOrbitColors.current
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted, maxLines = 1)
        Text(
            text = value,
            style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize, fontWeight = FontWeight.Bold),
            color = if (active) colors.textPrimary else colors.textMuted,
            maxLines = 1,
        )
    }
}
