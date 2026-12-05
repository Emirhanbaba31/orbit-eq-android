package com.orbiteq.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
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
    val timerOptions = listOf(0, 15, 30, 45, 60)

    OrbitGlassCard(highlighted = timerActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(text = stringResource(R.string.tools_section_title))
            if (timerActive) {
                OrbitStatusChip(
                    text = stringResource(R.string.hud_sleep_chip_fmt, formattedRemaining),
                    accentColor = colors.ionAccent,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Headphone Sound Check & Crackle Sweep launcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface.copy(alpha = 0.72f))
                .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onOpenHeadphoneTest)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Headphones,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.tools_headphone_test_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.tools_headphone_test_desc),
                        style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onOpenHeadphoneTest,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("open_headphone_test_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.tools_headphone_test_btn),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Blind A/B Listening Test launcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("mixer_blind_ab_btn")
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface.copy(alpha = 0.72f))
                .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onOpenBlindAbTest)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.SparkBolt,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.blind_ab_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.blind_ab_desc),
                        style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = OrbitIcons.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        // Sleep Timer quick selector
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.tools_sleep_timer_title),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                ),
            )
            Text(
                text = stringResource(R.string.tools_sleep_timer_desc),
                style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            timerOptions.forEach { mins ->
                val isSelected = if (mins == 0) {
                    !timerActive
                } else {
                    timerActive && ((sleepTimerRemainingSec + 59) / 60) in (mins - 14)..mins
                }
                val label = if (mins == 0) {
                    stringResource(R.string.tools_sleep_off)
                } else {
                    stringResource(R.string.tools_sleep_min_fmt, mins)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.primaryAccent else colors.surface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) colors.borderActive else colors.borderHairline,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable(role = Role.Button) { onSetSleepTimerMinutes(mins) }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = SpaceMonoTabularStyle.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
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
        displayTilt < 0f -> "$warmLabel ${String.format(Locale.US, "%+.1f", displayTilt)} $unitLabel"
        else -> "$brightLabel ${String.format(Locale.US, "%+.1f", displayTilt)} $unitLabel"
    }

    val deEsserOptions = listOf(
        DeEsserMode.OFF to stringResource(R.string.deesser_mode_off),
        DeEsserMode.GENTLE to stringResource(R.string.deesser_mode_gentle),
        DeEsserMode.STRONG to stringResource(R.string.deesser_mode_strong),
    )

    val cardHighlighted = !isFlat || hasVocalClarity || nightModeEnabled ||
        deEsserMode != DeEsserMode.OFF || loudnessMatchedBypass

    OrbitGlassCard(highlighted = cardHighlighted) {
        Text(
            text = stringResource(R.string.dsp_tone_comfort_title),
            style = MaterialTheme.typography.titleMedium.copy(
                color = colors.textPrimary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tiltTitle,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.dsp_tone_tilt_desc),
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = colors.textSecondary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    dragTilt = null
                    lastEmittedTilt = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToneTiltChange(0f)
                },
                enabled = !isFlat,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tone_tilt_reset_btn")
                    .semantics {
                        contentDescription = resetCd
                    },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!isFlat) colors.borderActive else colors.borderHairline,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Reset,
                    contentDescription = null,
                    tint = if (!isFlat) colors.ionAccent else colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.dsp_tone_tilt_reset),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        color = if (!isFlat) colors.textPrimary else colors.textMuted,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = warmLabel,
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (displayTilt < -TONE_TILT_CENTER_SNAP_EPSILON) colors.ionAccent else colors.textMuted,
                ),
                maxLines = 1,
            )
            Text(
                text = tiltReadoutText,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 6.dp),
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (!isFlat) colors.ionAccent else colors.textSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = brightLabel,
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (displayTilt > TONE_TILT_CENTER_SNAP_EPSILON) colors.ionAccent else colors.textMuted,
                ),
                maxLines = 1,
            )
        }

        Slider(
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
            onValueChangeFinished = {
                dragTilt = null
            },
            valueRange = TONE_TILT_MIN..TONE_TILT_MAX,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("tone_tilt_slider")
                .semantics {
                    contentDescription = "$tiltTitle $tiltReadoutText"
                },
            colors = SliderDefaults.colors(
                thumbColor = colors.textPrimary,
                activeTrackColor = colors.primaryAccent,
                inactiveTrackColor = colors.gridMajor,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        // Vocal & Detail Clarity Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.dsp_vocal_clarity_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.dsp_vocal_clarity_desc),
                    style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onVocalClarityChange(0f)
                },
                enabled = hasVocalClarity,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasVocalClarity) colors.borderActive else colors.borderHairline,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (hasVocalClarity) {
                        String.format(Locale.US, "+%.1f dB", clampedVocalClarity)
                    } else {
                        stringResource(R.string.dsp_vocal_clarity_reset)
                    },
                    style = SpaceMonoTabularStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasVocalClarity) colors.ionAccent else colors.textMuted,
                    ),
                )
            }
        }

        Slider(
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
            colors = SliderDefaults.colors(
                thumbColor = colors.textPrimary,
                activeTrackColor = colors.primaryAccent,
                inactiveTrackColor = colors.gridMajor,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        DspToggleRow(
            title = stringResource(R.string.dsp_night_mode_title),
            description = stringResource(R.string.dsp_night_mode_desc),
            checked = nightModeEnabled,
            onCheckedChange = onNightModeChange,
            modifier = Modifier.testTag("night_mode_toggle"),
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.dsp_deesser_title),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.dsp_deesser_desc),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = colors.textSecondary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        SegmentedOptionRow(
            options = deEsserOptions,
            selectedOption = deEsserMode,
            onSelect = onDeEsserModeChange,
            optionTestTag = { mode -> "deesser_mode_${mode.name.lowercase(Locale.ROOT)}" },
        )

        Spacer(modifier = Modifier.height(10.dp))

        DspToggleRow(
            title = stringResource(R.string.dsp_loudness_ab_title),
            description = stringResource(R.string.dsp_loudness_ab_desc),
            checked = loudnessMatchedBypass,
            onCheckedChange = onLoudnessMatchedBypassChange,
            modifier = Modifier.testTag("loudness_matched_ab_toggle"),
        )
    }
}
