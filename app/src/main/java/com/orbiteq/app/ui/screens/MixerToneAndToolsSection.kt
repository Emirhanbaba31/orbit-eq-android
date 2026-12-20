package com.orbiteq.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.components.SwitchRow
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TONE_TILT_MIN = -1.5f
private const val TONE_TILT_MAX = 1.5f
private const val TONE_TILT_CENTER_SNAP_EPSILON = 0.08f
private const val TONE_TILT_STEP_DIVISOR = 10f
private const val VOCAL_CLARITY_MIN_DB = 0.0f
private const val VOCAL_CLARITY_MAX_DB = 4.0f

internal fun normalizeDisplayedToneTilt(raw: Float): Float {
    if (!raw.isFinite()) return 0f
    val clamped = raw.coerceIn(TONE_TILT_MIN, TONE_TILT_MAX)
    return if (abs(clamped) <= TONE_TILT_CENTER_SNAP_EPSILON) 0f else clamped
}

internal fun snapAndQuantizeToneTilt(raw: Float): Float {
    if (!raw.isFinite()) return 0f
    val clamped = raw.coerceIn(TONE_TILT_MIN, TONE_TILT_MAX)
    if (abs(clamped) <= TONE_TILT_CENTER_SNAP_EPSILON) return 0f
    val quantized = ((clamped * TONE_TILT_STEP_DIVISOR).roundToInt() / TONE_TILT_STEP_DIVISOR)
        .coerceIn(TONE_TILT_MIN, TONE_TILT_MAX)
    return if (abs(quantized) <= TONE_TILT_CENTER_SNAP_EPSILON) 0f else quantized
}

@Composable
internal fun AudioToolsCard(
    sleepTimerRemainingSec: Int,
    onOpenHeadphoneTest: () -> Unit,
    onOpenBlindAbTest: () -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val timerActive = sleepTimerRemainingSec > 0
    val formattedRemaining = remember(sleepTimerRemainingSec) {
        String.format(Locale.US, "%02d:%02d", sleepTimerRemainingSec / 60, sleepTimerRemainingSec % 60)
    }
    val selectedMinutes = remember(sleepTimerRemainingSec, timerActive) {
        if (!timerActive) {
            0
        } else {
            val minsLeft = (sleepTimerRemainingSec + 59) / 60
            listOf(15, 30, 45, 60).firstOrNull { minsLeft in (it - 14)..it } ?: 0
        }
    }
    val timerOptions = listOf(
        0 to stringResource(R.string.tools_sleep_off),
        15 to stringResource(R.string.tools_sleep_min_fmt, 15),
        30 to stringResource(R.string.tools_sleep_min_fmt, 30),
        45 to stringResource(R.string.tools_sleep_min_fmt, 45),
        60 to stringResource(R.string.tools_sleep_min_fmt, 60),
    )

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(text = stringResource(R.string.tools_section_title))
            if (timerActive) {
                OrbitStatusChip(
                    text = stringResource(R.string.hud_sleep_chip_fmt, formattedRemaining),
                    accentColor = colors.primaryAccent,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onOpenHeadphoneTest)
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.tools_headphone_test_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.tools_headphone_test_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TonalButton(
                text = stringResource(R.string.tools_headphone_test_btn),
                onClick = onOpenHeadphoneTest,
                modifier = Modifier.testTag("open_headphone_test_btn"),
            )
        }

        HorizontalDivider(color = colors.borderHairline)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("mixer_blind_ab_btn")
                .clickable(role = Role.Button, onClick = onOpenBlindAbTest)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.blind_ab_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.blind_ab_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TonalButton(text = stringResource(R.string.tools_headphone_test_btn), onClick = onOpenBlindAbTest)
        }

        HorizontalDivider(color = colors.borderHairline)

        Column(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.tools_sleep_timer_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.tools_sleep_timer_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SegmentedRow(
            options = timerOptions,
            selectedOption = selectedMinutes,
            onSelect = onSetSleepTimerMinutes,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
internal fun ToneAndComfortCard(
    toneTiltDbPerOct: Float,
    vocalClarityDb: Float,
    nightModeEnabled: Boolean,
    deEsserMode: DeEsserMode,
    loudnessMatchedBypass: Boolean,
    onToneTiltChange: (Float) -> Unit,
    onVocalClarityChange: (Float) -> Unit,
    onNightModeChange: (Boolean) -> Unit,
    onDeEsserModeChange: (DeEsserMode) -> Unit,
    onLoudnessMatchedBypassChange: (Boolean) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val canonicalTilt = normalizeDisplayedToneTilt(toneTiltDbPerOct)
    val clampedVocalClarity = if (vocalClarityDb.isFinite()) {
        vocalClarityDb.coerceIn(VOCAL_CLARITY_MIN_DB, VOCAL_CLARITY_MAX_DB)
    } else {
        0f
    }
    val hasVocalClarity = clampedVocalClarity >= 0.05f
    var dragTilt by remember { mutableStateOf<Float?>(null) }
    var lastEmittedTilt by remember { mutableFloatStateOf(canonicalTilt) }
    SideEffect {
        if (dragTilt == null) {
            lastEmittedTilt = canonicalTilt
        }
    }
    val displayTilt = dragTilt ?: canonicalTilt
    val isFlat = abs(displayTilt) <= TONE_TILT_CENTER_SNAP_EPSILON

    val tiltTitle = stringResource(R.string.dsp_tone_tilt_title)
    val warmLabel = stringResource(R.string.dsp_tone_tilt_warm)
    val flatLabel = stringResource(R.string.dsp_tone_tilt_flat)
    val brightLabel = stringResource(R.string.dsp_tone_tilt_bright)
    val unitLabel = stringResource(R.string.dsp_tone_tilt_unit)
    val resetCd = stringResource(R.string.dsp_tone_tilt_reset_cd)
    val tiltReadoutText = when {
        isFlat -> "$flatLabel 0.0 $unitLabel"
        displayTilt < 0f -> "$warmLabel ${String.format(Locale.getDefault(), "%+.1f", displayTilt)} $unitLabel"
        else -> "$brightLabel ${String.format(Locale.getDefault(), "%+.1f", displayTilt)} $unitLabel"
    }

    val deEsserOptions = listOf(
        DeEsserMode.OFF to stringResource(R.string.deesser_mode_off),
        DeEsserMode.GENTLE to stringResource(R.string.deesser_mode_gentle),
        DeEsserMode.STRONG to stringResource(R.string.deesser_mode_strong),
    )

    val cardHighlighted = !isFlat || hasVocalClarity || nightModeEnabled ||
        deEsserMode != DeEsserMode.OFF || loudnessMatchedBypass

    SectionCard {
        SectionLabelText(text = stringResource(R.string.dsp_tone_comfort_title))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tiltTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.dsp_tone_tilt_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SectionActionText(
                text = stringResource(R.string.dsp_tone_tilt_reset),
                enabled = !isFlat,
                onClick = {
                    dragTilt = null
                    lastEmittedTilt = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToneTiltChange(0f)
                },
                modifier = Modifier
                    .testTag("tone_tilt_reset_btn")
                    .semantics { contentDescription = resetCd },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = warmLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (displayTilt < -TONE_TILT_CENTER_SNAP_EPSILON) colors.primaryAccent else colors.textMuted,
                maxLines = 1,
            )
            Text(
                text = tiltReadoutText,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 8.dp),
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (!isFlat) colors.primaryAccent else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = brightLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (displayTilt > TONE_TILT_CENTER_SNAP_EPSILON) colors.primaryAccent else colors.textMuted,
                maxLines = 1,
            )
        }

        AppSlider(
            value = displayTilt,
            onValueChange = { raw ->
                val snapped = snapAndQuantizeToneTilt(raw)
                if (snapped == 0f && displayTilt != 0f) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                dragTilt = snapped
                if (abs(snapped - lastEmittedTilt) >= 0.05f) {
                    lastEmittedTilt = snapped
                    onToneTiltChange(snapped)
                }
            },
            onValueChangeFinished = { dragTilt = null },
            valueRange = TONE_TILT_MIN..TONE_TILT_MAX,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("tone_tilt_slider")
                .semantics { contentDescription = "$tiltTitle $tiltReadoutText" },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = colors.borderHairline,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.dsp_vocal_clarity_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.dsp_vocal_clarity_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SectionActionText(
                text = if (hasVocalClarity) {
                    String.format(Locale.getDefault(), "+%.1f dB", clampedVocalClarity)
                } else {
                    stringResource(R.string.dsp_vocal_clarity_reset)
                },
                enabled = hasVocalClarity,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onVocalClarityChange(0f)
                },
            )
        }

        AppSlider(
            value = clampedVocalClarity,
            onValueChange = { raw ->
                val quantized = ((raw * 2f).roundToInt() / 2f).coerceIn(VOCAL_CLARITY_MIN_DB, VOCAL_CLARITY_MAX_DB)
                onVocalClarityChange(if (quantized == 0f) 0f else quantized)
            },
            valueRange = VOCAL_CLARITY_MIN_DB..VOCAL_CLARITY_MAX_DB,
            steps = 7,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("vocal_clarity_slider"),
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = colors.borderHairline,
        )

        SwitchRow(
            title = stringResource(R.string.dsp_night_mode_title),
            description = stringResource(R.string.dsp_night_mode_desc),
            checked = nightModeEnabled,
            onCheckedChange = onNightModeChange,
            modifier = Modifier.testTag("night_mode_toggle"),
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = colors.borderHairline,
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.dsp_deesser_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.dsp_deesser_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SegmentedRow(
            options = deEsserOptions,
            selectedOption = deEsserMode,
            onSelect = onDeEsserModeChange,
            modifier = Modifier.padding(top = 6.dp),
            optionTestTag = { mode -> "deesser_mode_${mode.name.lowercase(Locale.ROOT)}" },
        )

        SwitchRow(
            title = stringResource(R.string.dsp_loudness_ab_title),
            description = stringResource(R.string.dsp_loudness_ab_desc),
            checked = loudnessMatchedBypass,
            onCheckedChange = onLoudnessMatchedBypassChange,
            modifier = Modifier
                .padding(top = 6.dp)
                .testTag("loudness_matched_ab_toggle"),
        )
    }
}
