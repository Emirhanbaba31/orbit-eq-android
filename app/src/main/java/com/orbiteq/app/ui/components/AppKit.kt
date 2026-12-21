package com.orbiteq.app.ui.components

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.border
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import kotlin.math.abs
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.LocalReducedMotion
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle

internal val ControlShape = RoundedCornerShape(16.dp)
private val PillShape = RoundedCornerShape(22.dp)

/** Colour of active controls. Read it while drawing only, it can change every frame. */
@Composable
internal fun rememberLiveAccent(): () -> Color {
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    return remember(choice, live) { { (live.preview ?: choice).control(live.phase, live.dominant) } }
}

/** One group of settings, closed by a hairline. Rises into place the first time it is seen. */
@Composable
internal fun SectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 18.dp),
    divider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val hairline = LocalOrbitColors.current.borderHairline
    var seen by rememberSaveable { mutableStateOf(false) }
    val arrival = remember { Animatable(if (seen || reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        seen = true
        arrival.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 210f))
    }
    Column(
        modifier = modifier
            .graphicsLayer {
                alpha = arrival.value.coerceIn(0f, 1f)
                translationY = (1f - arrival.value) * 28.dp.toPx()
            }
            .fillMaxWidth()
            .drawBehind {
                if (divider) drawLine(hairline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(contentPadding),
        content = content,
    )
}

/** Pass null for [onCheckedChange] when the whole row is the touch target. */
@Composable
internal fun AppSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "switch",
    )
    val touch = if (onCheckedChange != null) {
        Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
    } else {
        Modifier
    }
    Box(modifier = modifier.then(touch).sizeIn(minHeight = 48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 46.dp, height = 28.dp)) {
            val on = position.coerceIn(0f, 1f)
            val stroke = 1.5.dp.toPx()
            val outline = Size(size.width - stroke, size.height - stroke)
            drawRoundRect(colors.textPrimary, size = size, cornerRadius = CornerRadius(size.height / 2), alpha = on)
            drawRoundRect(
                color = lerp(colors.textMuted, colors.textPrimary, on),
                topLeft = Offset(stroke / 2, stroke / 2),
                size = outline,
                cornerRadius = CornerRadius(outline.height / 2),
                style = Stroke(stroke),
            )
            val radius = 9.dp.toPx()
            // Stretches while it travels, like something with mass.
            val stretch = (1f - abs(position * 2f - 1f)).coerceIn(0f, 1f) * 4.dp.toPx()
            val x = size.height / 2 + (size.width - size.height) * position
            drawRoundRect(
                color = lerp(colors.textSecondary, Color.Black, on),
                topLeft = Offset(x - radius - stretch / 2, size.height / 2 - radius),
                size = Size(radius * 2 + stretch, radius * 2),
                cornerRadius = CornerRadius(radius),
            )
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
        AppSwitch(checked = checked, onCheckedChange = null)
    }
}

/** One of a few choices, or with [Role.Tab] the tabs of a page: plain words, the live colour marks the chosen one. */
@Composable
internal fun <T> SegmentedRow(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 48.dp,
    role: Role = Role.RadioButton,
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    val accent = rememberLiveAccent()
    val index = options.indexOfFirst { it.first == selectedOption }
    val place by animateFloatAsState(
        targetValue = index.coerceAtLeast(0).toFloat(),
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "segment",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val y = size.height - 1.dp.toPx()
                if (role == Role.Tab) drawLine(colors.borderHairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                if (index < 0) return@drawBehind
                val cell = size.width / options.size
                val inset = cell * 0.14f
                drawLine(accent(), Offset(cell * place + inset, y), Offset(cell * (place + 1f) - inset, y), 2.dp.toPx())
            }
            .selectableGroup(),
    ) {
        options.forEach { (option, label) ->
            val selected = option == selectedOption
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .then(optionTestTag?.let { Modifier.testTag(it(option)) } ?: Modifier)
                    .selectable(selected = selected, role = role, onClick = { onSelect(option) })
                    .padding(horizontal = 2.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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

/** Secondary action. */
@Composable
internal fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalOrbitColors.current.textPrimary,
    enabled: Boolean = true,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .padding(vertical = 4.dp)
            .heightIn(min = 44.dp)
            .clip(PillShape)
            .border(1.dp, colors.gridMajor, PillShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) color else colors.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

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

/** A setting that opens in place. [summary] says what is set, so most visits need no tap. */
@Composable
internal fun FoldSection(
    title: String,
    summary: String,
    testTag: String,
    summaryColor: Color = LocalOrbitColors.current.textSecondary,
    initiallyOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    val turn by animateFloatAsState(if (open) 90f else 0f, if (reducedMotion) snap() else spring(stiffness = 420f), label = "fold")
    SectionCard(contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .testTag(testTag)
                .toggleable(value = open, role = Role.Button, onValueChange = { open = it })
                .padding(end = 3.dp),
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
            Canvas(Modifier.size(width = 8.dp, height = 14.dp).graphicsLayer { rotationZ = turn }) {
                val stroke = 1.6.dp.toPx()
                drawLine(colors.textSecondary, Offset(stroke, stroke), Offset(size.width - stroke, size.height / 2), stroke, StrokeCap.Round)
                drawLine(colors.textSecondary, Offset(size.width - stroke, size.height / 2), Offset(stroke, size.height - stroke), stroke, StrokeCap.Round)
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = if (reducedMotion) expandVertically(snap()) else expandVertically(spring(stiffness = 380f)) + fadeIn(),
            exit = if (reducedMotion) shrinkVertically(snap()) else shrinkVertically(spring(stiffness = 380f)) + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), content = content)
        }
    }
}
