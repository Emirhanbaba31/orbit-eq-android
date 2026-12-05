package com.orbiteq.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioProtectionLevel
import com.orbiteq.app.dsp.ProtectionLevelMapper
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.DetectedBluetoothCodec
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.formatPreampAttenuation
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_PREAMP_BAR_CUT_DB = 12f
private const val MANUAL_PREAMP_MIN_DB = -6.0f
private const val MANUAL_PREAMP_MAX_DB = 0.0f

@Composable
internal fun ClarityPsychoacousticsCard(
    userPeqEnabled: Boolean,
    peqBandCount: Int,
    earCalibrationEnabled: Boolean,
    hasSavedEarCalibration: Boolean,
    btCodecMode: BluetoothCodecMode,
    isBluetoothConnected: Boolean,
    btCodecTrebleGuardActive: Boolean,
    activeBtCodec: DetectedBluetoothCodec,
    onOpenPeqEditor: () -> Unit,
    onToggleUserPeq: (Boolean) -> Unit,
    onOpenEarCalibration: () -> Unit,
    onToggleEarCalibration: (Boolean) -> Unit,
    onBtCodecModeChange: (BluetoothCodecMode) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val codecOptions = listOf(
        BluetoothCodecMode.AUTO to stringResource(R.string.bt_codec_mode_auto),
        BluetoothCodecMode.AAC_SBC to stringResource(R.string.bt_codec_mode_aac),
        BluetoothCodecMode.LDAC_APTX to stringResource(R.string.bt_codec_mode_ldac),
        BluetoothCodecMode.OFF to stringResource(R.string.bt_codec_mode_off),
    )
    val codecDesc = when {
        isBluetoothConnected && btCodecTrebleGuardActive -> stringResource(R.string.precision_bt_codec_desc_aac)
        isBluetoothConnected && activeBtCodec == DetectedBluetoothCodec.HIRES_LDAC_APTX -> stringResource(R.string.precision_bt_codec_desc_hires)
        else -> stringResource(R.string.precision_bt_codec_desc_idle)
    }

    OrbitGlassCard(
        highlighted = (userPeqEnabled && peqBandCount > 0) || earCalibrationEnabled || btCodecTrebleGuardActive,
    ) {
        SectionLabelText(text = stringResource(R.string.precision_section_title))

        Spacer(modifier = Modifier.height(10.dp))

        // 1. Surgical Parametric EQ Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface.copy(alpha = 0.72f))
                .border(
                    width = 1.dp,
                    color = if (userPeqEnabled && peqBandCount > 0) colors.borderActive else colors.borderHairline,
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_peq_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (peqBandCount > 0) {
                        OrbitStatusChip(
                            text = stringResource(R.string.precision_peq_active_fmt, peqBandCount),
                            accentColor = if (userPeqEnabled) colors.signalClean else colors.textMuted,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.precision_peq_desc),
                    style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (peqBandCount > 0) {
                    Switch(
                        checked = userPeqEnabled,
                        onCheckedChange = onToggleUserPeq,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onPrimaryAccent,
                            checkedTrackColor = colors.signalClean,
                            checkedBorderColor = colors.signalClean,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.surfaceElevated,
                            uncheckedBorderColor = colors.borderHairline,
                        ),
                    )
                }
                OutlinedButton(
                    onClick = onOpenPeqEditor,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.borderActive),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_peq_edit_btn),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.5.sp,
                            color = colors.ionAccent,
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Personal Ear Calibration (6-Frequency Audiogram) Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface.copy(alpha = 0.72f))
                .border(
                    width = 1.dp,
                    color = if (earCalibrationEnabled) colors.signalClean.copy(alpha = 0.65f) else colors.borderHairline,
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_ear_cal_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasSavedEarCalibration) {
                        OrbitStatusChip(
                            text = stringResource(R.string.precision_ear_cal_active),
                            accentColor = if (earCalibrationEnabled) colors.signalClean else colors.textMuted,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.precision_ear_cal_desc),
                    style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasSavedEarCalibration) {
                    Switch(
                        checked = earCalibrationEnabled,
                        onCheckedChange = onToggleEarCalibration,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onPrimaryAccent,
                            checkedTrackColor = colors.signalClean,
                            checkedBorderColor = colors.signalClean,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.surfaceElevated,
                            uncheckedBorderColor = colors.borderHairline,
                        ),
                    )
                }
                OutlinedButton(
                    onClick = onOpenEarCalibration,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.borderActive),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_ear_cal_btn),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.5.sp,
                            color = colors.signalClean,
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        // 3. Bluetooth Codec-Aware Shield Selector
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.precision_bt_codec_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                )
                if (isBluetoothConnected && btCodecTrebleGuardActive) {
                    OrbitStatusChip(
                        text = stringResource(R.string.hud_bt_codec_aac_badge),
                        accentColor = colors.signalClean,
                    )
                }
            }
            Text(
                text = codecDesc,
                style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SegmentedOptionRow(
                options = codecOptions,
                selectedOption = btCodecMode,
                onSelect = onBtCodecModeChange,
                optionTestTag = { mode -> "bt_codec_mode_${mode.name.lowercase(Locale.ROOT)}" },
            )
        }
    }
}

@Composable
internal fun LimiterPreampCard(
    preampAttenuationDb: Float,
    isLiveProcessing: Boolean,
    bluetoothProtected: Boolean,
    trueHeadroomMode: Boolean,
    subsonicFilterEnabled: Boolean,
    safeDspMode: Boolean,
    manualPreampDb: Float,
    btCodecMode: BluetoothCodecMode,
    onApplyProtectionLevel: (AudioProtectionLevel) -> Unit,
    onTrueHeadroomChange: (Boolean) -> Unit,
    onSubsonicFilterChange: (Boolean) -> Unit,
    onSafeDspModeChange: (Boolean) -> Unit,
    onManualPreampChange: (Float) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val activeLevel = ProtectionLevelMapper.resolveLevel(
        trueHeadroomMode = trueHeadroomMode,
        safeDspMode = safeDspMode,
        manualPreampDb = manualPreampDb,
        btCodecMode = btCodecMode,
    )
    var showFineTune by rememberSaveable { mutableStateOf(true) }

    val protectionOptions = listOf(
        AudioProtectionLevel.STANDARD to stringResource(R.string.protection_level_standard),
        AudioProtectionLevel.SAFE to stringResource(R.string.protection_level_safe),
        AudioProtectionLevel.MAXIMUM to stringResource(R.string.protection_level_maximum),
    )
    val protectionDescription = when (activeLevel) {
        AudioProtectionLevel.STANDARD -> stringResource(R.string.protection_level_desc_standard)
        AudioProtectionLevel.SAFE -> stringResource(R.string.protection_level_desc_safe)
        AudioProtectionLevel.MAXIMUM -> stringResource(R.string.protection_level_desc_maximum)
        AudioProtectionLevel.CUSTOM -> stringResource(R.string.protection_level_desc_custom)
    }

    val safeCut = abs(if (preampAttenuationDb.isFinite()) preampAttenuationDb else 0f)
    val preampText = formatPreampAttenuation(preampAttenuationDb, isLiveProcessing)
    val fillFraction = if (isLiveProcessing) {
        (safeCut / MAX_PREAMP_BAR_CUT_DB).coerceIn(0f, 1f)
    } else {
        0f
    }
    val barBrush = remember(colors.liveAudioSecondary, colors.liveAudioPrimary) {
        Brush.horizontalGradient(
            colors = listOf(colors.liveAudioSecondary, colors.liveAudioPrimary),
        )
    }
    val clampedManualPreamp = if (manualPreampDb.isFinite()) {
        manualPreampDb.coerceIn(MANUAL_PREAMP_MIN_DB, MANUAL_PREAMP_MAX_DB)
    } else {
        0f
    }
    val hasManualPreamp = abs(clampedManualPreamp) >= 0.05f

    OrbitGlassCard(highlighted = safeDspMode || activeLevel != AudioProtectionLevel.STANDARD) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.ShieldLimiter,
                    contentDescription = null,
                    tint = if (isLiveProcessing) colors.ionAccent else colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dsp_limiter_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dsp_limiter_desc),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = colors.textSecondary,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (bluetoothProtected && isLiveProcessing) {
                    OrbitStatusChip(
                        text = stringResource(R.string.hud_bt_safe_badge),
                        accentColor = colors.signalClean,
                    )
                }
                OrbitStatusChip(
                    text = if (isLiveProcessing) {
                        stringResource(R.string.dsp_limiter_active)
                    } else {
                        stringResource(R.string.dsp_limiter_standby)
                    },
                    accentColor = if (isLiveProcessing) colors.signalClean else colors.textMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${stringResource(R.string.hud_preamp_label)} $preampText",
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isLiveProcessing && safeCut >= 0.05f) {
                        colors.liveAudioPrimary
                    } else {
                        colors.textSecondary
                    },
                ),
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.dsp_limiter_ceiling),
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textMuted,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.gridMinor),
        ) {
            if (fillFraction > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fillFraction)
                        .clip(RoundedCornerShape(999.dp))
                        .background(barBrush),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(10.dp))

        // Unified Audio Protection Level Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(text = stringResource(R.string.protection_level_title))
            if (activeLevel == AudioProtectionLevel.CUSTOM) {
                OrbitStatusChip(
                    text = stringResource(R.string.protection_level_custom),
                    accentColor = colors.ionAccent,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        SegmentedOptionRow(
            options = protectionOptions,
            selectedOption = activeLevel,
            onSelect = { level ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onApplyProtectionLevel(level)
            },
            optionTestTag = { level -> "protection_level_${level.name.lowercase(Locale.ROOT)}" },
            minHeight = 48.dp,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = protectionDescription,
            style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showFineTune = !showFineTune
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("protection_fine_tune_toggle"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (showFineTune) colors.borderActive else colors.borderHairline,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(
                    if (showFineTune) R.string.protection_advanced_hide else R.string.protection_advanced_show,
                ),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    color = if (showFineTune) colors.ionAccent else colors.textSecondary,
                ),
                maxLines = 1,
            )
        }

        if (showFineTune) {
            Spacer(modifier = Modifier.height(10.dp))

            DspToggleRow(
                title = stringResource(R.string.dsp_safe_mode_title),
                description = stringResource(R.string.dsp_safe_mode_desc),
                checked = safeDspMode,
                onCheckedChange = onSafeDspModeChange,
                modifier = Modifier.testTag("safe_dsp_mode_toggle"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            DspToggleRow(
                title = stringResource(R.string.dsp_true_headroom_title),
                description = stringResource(R.string.dsp_true_headroom_desc),
                checked = trueHeadroomMode || safeDspMode,
                onCheckedChange = onTrueHeadroomChange,
            )

            Spacer(modifier = Modifier.height(8.dp))

            DspToggleRow(
                title = stringResource(R.string.dsp_subsonic_title),
                description = stringResource(R.string.dsp_subsonic_desc),
                checked = subsonicFilterEnabled,
                onCheckedChange = onSubsonicFilterChange,
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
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
                        text = stringResource(R.string.dsp_manual_preamp_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dsp_manual_preamp_desc),
                        style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onManualPreampChange(0f)
                    },
                    enabled = hasManualPreamp,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (hasManualPreamp) colors.borderActive else colors.borderHairline,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (hasManualPreamp) {
                            String.format(Locale.US, "%.1f dB", clampedManualPreamp)
                        } else {
                            stringResource(R.string.dsp_manual_preamp_reset)
                        },
                        style = SpaceMonoTabularStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasManualPreamp) colors.ionAccent else colors.textMuted,
                        ),
                    )
                }
            }

            Slider(
                value = clampedManualPreamp,
                onValueChange = { raw ->
                    val quantized = ((raw * 2f).roundToInt() / 2f).coerceIn(MANUAL_PREAMP_MIN_DB, MANUAL_PREAMP_MAX_DB)
                    onManualPreampChange(if (quantized == 0f) 0f else quantized)
                },
                valueRange = MANUAL_PREAMP_MIN_DB..MANUAL_PREAMP_MAX_DB,
                steps = 11,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("manual_preamp_slider"),
                colors = SliderDefaults.colors(
                    thumbColor = colors.textPrimary,
                    activeTrackColor = colors.primaryAccent,
                    inactiveTrackColor = colors.gridMajor,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
        }
    }
}

@Composable
internal fun DspToggleRow(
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = if (checked) colors.borderActive else colors.borderHairline,
                shape = RoundedCornerShape(12.dp),
            )
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = colors.textSecondary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onPrimaryAccent,
                checkedTrackColor = colors.primaryAccent,
                checkedBorderColor = colors.ionAccent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surfaceElevated,
                uncheckedBorderColor = colors.borderHairline,
            ),
        )
    }
}
