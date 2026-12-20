package com.orbiteq.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioProtectionLevel
import com.orbiteq.app.dsp.ProtectionLevelMapper
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.DetectedBluetoothCodec
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.components.MandalRow
import com.orbiteq.app.ui.components.MandalSwitch
import com.orbiteq.app.ui.components.TelSlider
import com.orbiteq.app.ui.components.TiniSection
import com.orbiteq.app.ui.components.WordButton
import com.orbiteq.app.ui.components.WordChoiceRow
import com.orbiteq.app.ui.formatPreampAttenuation
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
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

    TiniSection(
        highlighted = (userPeqEnabled && peqBandCount > 0) || earCalibrationEnabled || btCodecTrebleGuardActive,
    ) {
        SectionLabelText(text = stringResource(R.string.precision_section_title))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_peq_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (peqBandCount > 0) {
                        OrbitStatusChip(
                            text = stringResource(R.string.precision_peq_active_fmt, peqBandCount),
                            accentColor = if (userPeqEnabled) colors.primaryAccent else colors.textMuted,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.precision_peq_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (peqBandCount > 0) {
                MandalSwitch(
                    checked = userPeqEnabled,
                    onCheckedChange = onToggleUserPeq,
                )
            }
            WordButton(
                text = stringResource(R.string.precision_peq_edit_btn),
                onClick = onOpenPeqEditor,
            )
        }

        HorizontalDivider(color = colors.borderHairline)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.precision_ear_cal_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasSavedEarCalibration) {
                        OrbitStatusChip(
                            text = stringResource(R.string.precision_ear_cal_active),
                            accentColor = if (earCalibrationEnabled) colors.primaryAccent else colors.textMuted,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.precision_ear_cal_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasSavedEarCalibration) {
                MandalSwitch(
                    checked = earCalibrationEnabled,
                    onCheckedChange = onToggleEarCalibration,
                )
            }
            WordButton(
                text = stringResource(R.string.precision_ear_cal_btn),
                onClick = onOpenEarCalibration,
            )
        }

        HorizontalDivider(color = colors.borderHairline)

        Column(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.precision_bt_codec_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                if (isBluetoothConnected && btCodecTrebleGuardActive) {
                    OrbitStatusChip(
                        text = stringResource(R.string.hud_bt_codec_aac_badge),
                        accentColor = colors.primaryAccent,
                    )
                }
            }
            Text(
                text = codecDesc,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            WordChoiceRow(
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
    onReportCrackle: () -> Unit,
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
    var crackleNoted by rememberSaveable { mutableStateOf(false) }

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
    val clampedManualPreamp = if (manualPreampDb.isFinite()) {
        manualPreampDb.coerceIn(MANUAL_PREAMP_MIN_DB, MANUAL_PREAMP_MAX_DB)
    } else {
        0f
    }
    val hasManualPreamp = abs(clampedManualPreamp) >= 0.05f

    TiniSection(highlighted = safeDspMode || activeLevel != AudioProtectionLevel.STANDARD) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SectionLabelText(text = stringResource(R.string.dsp_limiter_title))
                Text(
                    text = stringResource(R.string.dsp_limiter_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                OrbitStatusChip(
                    text = if (isLiveProcessing) {
                        stringResource(R.string.dsp_limiter_active)
                    } else {
                        stringResource(R.string.dsp_limiter_standby)
                    },
                    accentColor = if (isLiveProcessing) colors.primaryAccent else colors.textMuted,
                )
                if (bluetoothProtected && isLiveProcessing) {
                    OrbitStatusChip(
                        text = stringResource(R.string.hud_bt_safe_badge),
                        accentColor = colors.textSecondary,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${stringResource(R.string.hud_preamp_label)} $preampText",
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                color = if (isLiveProcessing && safeCut >= 0.05f) colors.primaryAccent else colors.textSecondary,
                maxLines = 1,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(colors.gridMajor),
        ) {
            if (fillFraction > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fillFraction)
                        .background(colors.primaryAccent),
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 14.dp, bottom = 12.dp),
            color = colors.borderHairline,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.protection_level_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            if (activeLevel == AudioProtectionLevel.CUSTOM) {
                OrbitStatusChip(
                    text = stringResource(R.string.protection_level_custom),
                    accentColor = colors.primaryAccent,
                )
            }
        }

        WordChoiceRow(
            options = protectionOptions,
            selectedOption = activeLevel,
            onSelect = { level ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onApplyProtectionLevel(level)
            },
            modifier = Modifier.padding(top = 6.dp),
            optionTestTag = { level -> "protection_level_${level.name.lowercase(Locale.ROOT)}" },
        )

        Text(
            text = protectionDescription,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )

        WordButton(
            text = stringResource(R.string.crackle_heard_btn),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                crackleNoted = true
                onReportCrackle()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("crackle_heard_btn"),
        )
        if (crackleNoted) {
            Text(
                text = stringResource(R.string.crackle_heard_done),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }

        WordButton(
            text = stringResource(
                if (showFineTune) R.string.protection_advanced_hide else R.string.protection_advanced_show,
            ),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showFineTune = !showFineTune
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("protection_fine_tune_toggle"),
            color = if (showFineTune) colors.primaryAccent else colors.textSecondary,
        )

        if (showFineTune) {
            MandalRow(
                title = stringResource(R.string.dsp_safe_mode_title),
                description = stringResource(R.string.dsp_safe_mode_desc),
                checked = safeDspMode,
                onCheckedChange = onSafeDspModeChange,
                modifier = Modifier.testTag("safe_dsp_mode_toggle"),
            )
            MandalRow(
                title = stringResource(R.string.dsp_true_headroom_title),
                description = stringResource(R.string.dsp_true_headroom_desc),
                checked = trueHeadroomMode || safeDspMode,
                onCheckedChange = onTrueHeadroomChange,
            )
            MandalRow(
                title = stringResource(R.string.dsp_subsonic_title),
                description = stringResource(R.string.dsp_subsonic_desc),
                checked = subsonicFilterEnabled,
                onCheckedChange = onSubsonicFilterChange,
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
                        text = stringResource(R.string.dsp_manual_preamp_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dsp_manual_preamp_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SectionActionText(
                    text = if (hasManualPreamp) {
                        String.format(Locale.US, "%.1f dB", clampedManualPreamp)
                    } else {
                        stringResource(R.string.dsp_manual_preamp_reset)
                    },
                    enabled = hasManualPreamp,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onManualPreampChange(0f)
                    },
                )
            }

            TelSlider(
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
            )
        }
    }
}
