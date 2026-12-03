package com.orbiteq.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalLayoutDirection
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
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.DetectedBluetoothCodec
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.UserParametricBand
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.components.EarCalibrationDialog
import com.orbiteq.app.ui.components.HeadphoneTestDialog
import com.orbiteq.app.ui.components.HybridBandFader
import com.orbiteq.app.ui.components.ParametricEqEditorDialog
import com.orbiteq.app.ui.formatPreampAttenuation
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_PREAMP_BAR_CUT_DB = 12f
private const val BALANCE_CENTER_SNAP_EPSILON = 0.04f
private const val BALANCE_STEP_DIVISOR = 50f
private const val TONE_TILT_MIN = -1.5f
private const val TONE_TILT_MAX = 1.5f
private const val TONE_TILT_CENTER_SNAP_EPSILON = 0.08f
private const val TONE_TILT_STEP_DIVISOR = 10f
private const val MANUAL_PREAMP_MIN_DB = -6.0f
private const val MANUAL_PREAMP_MAX_DB = 0.0f
private const val VOCAL_CLARITY_MIN_DB = 0.0f
private const val VOCAL_CLARITY_MAX_DB = 4.0f

internal fun normalizeDisplayedChannelBalance(balance: Float): Float {
    if (!balance.isFinite()) return 0f
    val clamped = balance.coerceIn(-1f, 1f)
    return if (abs(clamped) <= BALANCE_CENTER_SNAP_EPSILON) 0f else clamped
}

internal fun snapAndQuantizeChannelBalance(raw: Float): Float {
    if (!raw.isFinite()) return 0f
    val clamped = raw.coerceIn(-1f, 1f)
    if (abs(clamped) <= BALANCE_CENTER_SNAP_EPSILON) return 0f
    val quantized = ((clamped * BALANCE_STEP_DIVISOR).roundToInt() / BALANCE_STEP_DIVISOR)
        .coerceIn(-1f, 1f)
    return if (abs(quantized) <= BALANCE_CENTER_SNAP_EPSILON) 0f else quantized
}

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
fun MixerScreen(
    uiState: OrbitUiState,
    contentPadding: PaddingValues,
    onBandTrimChange: (Int, Float) -> Unit,
    onResetTrims: () -> Unit,
    onMbcModeChange: (MbcMode) -> Unit,
    onSubsonicFilterChange: (Boolean) -> Unit,
    onTrueHeadroomChange: (Boolean) -> Unit,
    onSafeDspModeChange: (Boolean) -> Unit = {},
    onManualPreampChange: (Float) -> Unit = {},
    onToneTiltChange: (Float) -> Unit = {},
    onVocalClarityChange: (Float) -> Unit = {},
    onNightModeChange: (Boolean) -> Unit = {},
    onDeEsserModeChange: (DeEsserMode) -> Unit = {},
    onLoudnessMatchedBypassChange: (Boolean) -> Unit = {},
    onChannelBalanceChange: (Float) -> Unit,
    onResponseSpeedChange: (ResponseSpeed) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit = {},
    onNudgeBandTrim: (Int, Float) -> Unit = { _, _ -> },
    onBtCodecModeChange: (BluetoothCodecMode) -> Unit = {},
    onUserPeqEnabledChange: (Boolean) -> Unit = {},
    onUserParametricBandsChange: (List<UserParametricBand>) -> Unit = {},
    onEarCalibrationEnabledChange: (Boolean) -> Unit = {},
    onSaveEarCalibration: (List<Float>, List<Float>) -> Unit = { _, _ -> },
    onClearEarCalibration: () -> Unit = {},
    onSavePreset: (String) -> Unit,
    onApplyPreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showHeadphoneTestDialog by rememberSaveable { mutableStateOf(false) }
    var showPeqDialog by rememberSaveable { mutableStateOf(false) }
    var showEarCalibrationDialog by rememberSaveable { mutableStateOf(false) }

    val hasAnyTrim = remember(uiState.settings.manualTrimsDb) {
        uiState.settings.manualTrimsDb.any { abs(it) > 0.05f }
    }
    val effectiveBypass = uiState.settings.bypassed || uiState.autoBypassedByRule
    val isLiveProcessing = uiState.settings.powerEnabled &&
        !effectiveBypass &&
        uiState.telemetry.engineStatus != EngineStatus.IDLE &&
        uiState.telemetry.engineStatus != EngineStatus.BYPASSED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .testTag("mixer_list"),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "ten_band_fader_bank") {
            OrbitGlassCard(
                highlighted = isLiveProcessing,
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SectionLabelText(text = stringResource(R.string.mixer_section_faders))
                        Text(
                            text = stringResource(R.string.mixer_fader_hint),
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
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResetTrims()
                        },
                        enabled = hasAnyTrim,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (hasAnyTrim) colors.borderActive else colors.borderHairline,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = OrbitIcons.Reset,
                            contentDescription = null,
                            tint = if (hasAnyTrim) colors.ionAccent else colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.mixer_reset_trims),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.sp,
                                color = if (hasAnyTrim) colors.textPrimary else colors.textMuted,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val faderWidth = ((maxWidth - 20.dp) / 10f).coerceAtLeast(48.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        PleasureProfiles.ISO_LABELS.forEachIndexed { index, label ->
                            val liveDb = if (isLiveProcessing) {
                                uiState.telemetry.liveEqCurveDb.getOrElse(index) { 0f }
                            } else {
                                0f
                            }
                            val trimDb = uiState.settings.manualTrimsDb.getOrElse(index) { 0f }
                            HybridBandFader(
                                freqLabel = label,
                                liveTotalDb = liveDb,
                                manualTrimDb = trimDb,
                                onTrimChange = { nextDb -> onBandTrimChange(index, nextDb) },
                                enabled = true,
                                modifier = Modifier
                                    .width(faderWidth)
                                    .height(236.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "limiter_preamp_card") {
            LimiterPreampCard(
                preampAttenuationDb = uiState.telemetry.preampAttenuationDb,
                isLiveProcessing = isLiveProcessing,
                bluetoothProtected = uiState.connectedDevice.isBluetooth,
                trueHeadroomMode = uiState.settings.trueHeadroomMode,
                subsonicFilterEnabled = uiState.settings.subsonicFilterEnabled,
                safeDspMode = uiState.settings.safeDspMode,
                manualPreampDb = uiState.settings.manualPreampDb,
                onTrueHeadroomChange = onTrueHeadroomChange,
                onSubsonicFilterChange = onSubsonicFilterChange,
                onSafeDspModeChange = onSafeDspModeChange,
                onManualPreampChange = onManualPreampChange,
            )
        }

        item(key = "clarity_psychoacoustics_card") {
            ClarityPsychoacousticsCard(
                userPeqEnabled = uiState.settings.userPeqEnabled,
                peqBandCount = uiState.settings.userParametricBands.count { it.enabled },
                earCalibrationEnabled = uiState.settings.earCalibrationEnabled,
                hasSavedEarCalibration = uiState.settings.earCalibrationGains31Db.size == 31,
                btCodecMode = uiState.settings.btCodecMode,
                isBluetoothConnected = uiState.connectedDevice.isBluetooth,
                btCodecTrebleGuardActive = uiState.telemetry.btCodecTrebleGuardActive,
                activeBtCodec = uiState.telemetry.activeBtCodec,
                onOpenPeqEditor = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showPeqDialog = true
                },
                onToggleUserPeq = onUserPeqEnabledChange,
                onOpenEarCalibration = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showEarCalibrationDialog = true
                },
                onToggleEarCalibration = onEarCalibrationEnabledChange,
                onBtCodecModeChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBtCodecModeChange(next)
                },
            )
        }

        item(key = "audio_tools_card") {
            AudioToolsCard(
                sleepTimerRemainingSec = uiState.telemetry.sleepTimerRemainingSec,
                onOpenHeadphoneTest = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showHeadphoneTestDialog = true
                },
                onSetSleepTimerMinutes = { minutes ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetSleepTimerMinutes(minutes)
                },
            )
        }

        item(key = "mbc_punch_card") {
            MbcPunchCard(
                mbcMode = uiState.settings.mbcMode,
                onMbcModeChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMbcModeChange(next)
                },
            )
        }

        item(key = "tone_and_comfort_card") {
            ToneAndComfortCard(
                toneTiltDbPerOct = uiState.settings.toneTiltDbPerOct,
                vocalClarityDb = uiState.settings.vocalClarityDb,
                nightModeEnabled = uiState.settings.nightModeEnabled,
                deEsserMode = uiState.settings.deEsserMode,
                loudnessMatchedBypass = uiState.settings.loudnessMatchedBypass,
                onToneTiltChange = onToneTiltChange,
                onVocalClarityChange = onVocalClarityChange,
                onNightModeChange = onNightModeChange,
                onDeEsserModeChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDeEsserModeChange(next)
                },
                onLoudnessMatchedBypassChange = onLoudnessMatchedBypassChange,
            )
        }

        item(key = "channel_balance_card") {
            ChannelBalanceCard(
                channelBalance = uiState.settings.channelBalance,
                onChannelBalanceChange = onChannelBalanceChange,
            )
        }

        item(key = "response_speed_card") {
            ResponseSpeedCard(
                selectedSpeed = uiState.settings.responseSpeed,
                onSelectSpeed = { speed ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onResponseSpeedChange(speed)
                },
            )
        }

        item(key = "custom_presets_card") {
            CustomPresetsCard(
                presets = uiState.settings.customPresets,
                onOpenSaveDialog = { showSaveDialog = true },
                onApplyPreset = { preset ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onApplyPreset(preset.id)
                },
                onDeletePreset = { preset ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDeletePreset(preset.id)
                },
            )
        }
    }

    if (showSaveDialog) {
        SavePresetDialog(
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                onSavePreset(name)
                showSaveDialog = false
            },
        )
    }

    if (showHeadphoneTestDialog) {
        HeadphoneTestDialog(
            onTrimBand = onNudgeBandTrim,
            onDismiss = { showHeadphoneTestDialog = false },
        )
    }

    if (showPeqDialog) {
        ParametricEqEditorDialog(
            enabled = uiState.settings.userPeqEnabled,
            bands = uiState.settings.userParametricBands,
            onEnabledChange = onUserPeqEnabledChange,
            onBandsChange = onUserParametricBandsChange,
            onDismiss = { showPeqDialog = false },
        )
    }

    if (showEarCalibrationDialog) {
        EarCalibrationDialog(
            initialThresholdsDb = uiState.settings.earCalibrationThresholdsDb,
            hasSavedCalibration = uiState.settings.earCalibrationGains31Db.size == 31,
            onSaveCalibration = onSaveEarCalibration,
            onClearCalibration = onClearEarCalibration,
            onDismiss = { showEarCalibrationDialog = false },
        )
    }
}

@Composable
private fun ClarityPsychoacousticsCard(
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
                    modifier = Modifier.heightIn(min = 44.dp),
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
                    modifier = Modifier.heightIn(min = 44.dp),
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
private fun LimiterPreampCard(
    preampAttenuationDb: Float,
    isLiveProcessing: Boolean,
    bluetoothProtected: Boolean,
    trueHeadroomMode: Boolean,
    subsonicFilterEnabled: Boolean,
    safeDspMode: Boolean,
    manualPreampDb: Float,
    onTrueHeadroomChange: (Boolean) -> Unit,
    onSubsonicFilterChange: (Boolean) -> Unit,
    onSafeDspModeChange: (Boolean) -> Unit,
    onManualPreampChange: (Float) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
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

    OrbitGlassCard(highlighted = safeDspMode) {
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
                modifier = Modifier.heightIn(min = 42.dp),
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

@Composable
private fun AudioToolsCard(
    sleepTimerRemainingSec: Int,
    onOpenHeadphoneTest: () -> Unit,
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
                    .heightIn(min = 42.dp)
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
                        .heightIn(min = 44.dp)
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
private fun DspToggleRow(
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

@Composable
private fun MbcPunchCard(
    mbcMode: MbcMode,
    onMbcModeChange: (MbcMode) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val isActive = mbcMode != MbcMode.OFF
    val statusChipText = when (mbcMode) {
        MbcMode.OFF -> stringResource(R.string.dsp_mbc_off)
        MbcMode.SUBTLE -> stringResource(R.string.dsp_mbc_subtle)
        MbcMode.PUNCHY -> stringResource(R.string.dsp_mbc_punchy)
    }
    val options = listOf(
        MbcMode.OFF to stringResource(R.string.mbc_mode_off),
        MbcMode.SUBTLE to stringResource(R.string.mbc_mode_subtle),
        MbcMode.PUNCHY to stringResource(R.string.mbc_mode_punchy),
    )

    OrbitGlassCard(highlighted = isActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = OrbitIcons.SparkBolt,
                contentDescription = null,
                tint = if (isActive) colors.ionAccent else colors.textMuted,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.dsp_mbc_title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.dsp_mbc_desc),
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = colors.textSecondary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OrbitStatusChip(
                text = statusChipText,
                accentColor = if (isActive) colors.ionAccent else colors.textMuted,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        SegmentedOptionRow(
            options = options,
            selectedOption = mbcMode,
            onSelect = onMbcModeChange,
            optionTestTag = { mode -> "mbc_mode_${mode.name.lowercase(Locale.ROOT)}" },
        )
    }
}

@Composable
private fun ToneAndComfortCard(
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
                modifier = Modifier.heightIn(min = 42.dp),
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

@Composable
private fun ChannelBalanceCard(
    channelBalance: Float,
    onChannelBalanceChange: (Float) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val canonicalBalance = normalizeDisplayedChannelBalance(channelBalance)
    var dragBalance by remember { mutableStateOf<Float?>(null) }
    var lastEmittedBalance by remember { mutableFloatStateOf(canonicalBalance) }
    SideEffect {
        if (dragBalance == null) {
            lastEmittedBalance = canonicalBalance
        }
    }
    val displayBalance = dragBalance ?: canonicalBalance
    val isCentered = abs(displayBalance) <= BALANCE_CENTER_SNAP_EPSILON
    val pct = (abs(displayBalance) * 100f).roundToInt().coerceIn(0, 100)
    val readoutText = when {
        pct == 0 -> stringResource(R.string.dsp_balance_zero)
        displayBalance < 0f -> stringResource(R.string.dsp_balance_left_fmt, pct)
        else -> stringResource(R.string.dsp_balance_right_fmt, pct)
    }
    val balanceTitle = stringResource(R.string.dsp_balance_title)

    OrbitGlassCard(highlighted = !isCentered) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SectionLabelText(text = balanceTitle)
                Text(
                    text = stringResource(R.string.dsp_balance_desc),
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
                    dragBalance = null
                    lastEmittedBalance = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChannelBalanceChange(0f)
                },
                enabled = !isCentered,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!isCentered) colors.borderActive else colors.borderHairline,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Reset,
                    contentDescription = null,
                    tint = if (!isCentered) colors.ionAccent else colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.dsp_balance_reset),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        color = if (!isCentered) colors.textPrimary else colors.textMuted,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "L",
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (displayBalance < 0f) colors.ionAccent else colors.textMuted,
                ),
            )
            Text(
                text = readoutText,
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (!isCentered) colors.ionAccent else colors.textSecondary,
                ),
                maxLines = 1,
            )
            Text(
                text = "R",
                style = SpaceMonoTabularStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (displayBalance > 0f) colors.ionAccent else colors.textMuted,
                ),
            )
        }

        Slider(
            value = displayBalance,
            onValueChange = { raw ->
                val snapped = snapAndQuantizeChannelBalance(raw)
                if (snapped == 0f && displayBalance != 0f) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                dragBalance = snapped
                if (abs(snapped - lastEmittedBalance) >= 0.005f) {
                    lastEmittedBalance = snapped
                    onChannelBalanceChange(snapped)
                }
            },
            onValueChangeFinished = {
                dragBalance = null
            },
            valueRange = -1.0f..1.0f,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics {
                    contentDescription = "$balanceTitle $readoutText"
                },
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

@Composable
private fun ResponseSpeedCard(
    selectedSpeed: ResponseSpeed,
    onSelectSpeed: (ResponseSpeed) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val options = listOf(
        ResponseSpeed.CHILL to stringResource(R.string.speed_chill),
        ResponseSpeed.BALANCED to stringResource(R.string.speed_balanced),
        ResponseSpeed.REACTIVE to stringResource(R.string.speed_reactive),
    )

    OrbitGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(text = stringResource(R.string.dsp_speed_title))
            Text(
                text = stringResource(R.string.dsp_speed_hint),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = colors.textSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        SegmentedOptionRow(
            options = options,
            selectedOption = selectedSpeed,
            onSelect = onSelectSpeed,
        )
    }
}

@Composable
private fun <T> SegmentedOptionRow(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    optionTestTag: ((T) -> String)? = null,
) {
    val colors = LocalOrbitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderHairline, RoundedCornerShape(14.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (option, label) ->
            val selected = option == selectedOption
            val tagModifier = optionTestTag?.let { Modifier.testTag(it(option)) } ?: Modifier
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .then(tagModifier)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) colors.primaryAccent else Color.Transparent)
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onSelect(option) },
                    )
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = SpaceMonoTabularStyle.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CustomPresetsCard(
    presets: List<CustomPreset>,
    onOpenSaveDialog: () -> Unit,
    onApplyPreset: (CustomPreset) -> Unit,
    onDeletePreset: (CustomPreset) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val deleteCd = stringResource(R.string.preset_delete_cd)

    OrbitGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(
                text = stringResource(R.string.presets_section_title),
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            Button(
                onClick = onOpenSaveDialog,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Save,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.preset_save_btn),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (presets.isEmpty()) {
            Text(
                text = stringResource(R.string.preset_empty),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = colors.textSecondary,
                ),
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = presets,
                    key = { it.id },
                ) { preset ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.borderHairline),
                    ) {
                        Row(
                            modifier = Modifier.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .clickable(
                                        role = Role.Button,
                                        onClick = { onApplyPreset(preset) },
                                    )
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${modeDisplayName(preset.mode)} · ${preset.intensity}%",
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        color = colors.ionAccent,
                                    ),
                                    maxLines = 1,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClick = { onDeletePreset(preset) },
                                    )
                                    .semantics {
                                        contentDescription = "$deleteCd ${preset.name}"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = OrbitIcons.Delete,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val colors = LocalOrbitColors.current
    var nameInput by rememberSaveable { mutableStateOf("") }
    val canSave = nameInput.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = stringResource(R.string.preset_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(
                    color = colors.textPrimary,
                ),
            )
        },
        text = {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { if (it.length <= 40) nameInput = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.preset_name_hint),
                        color = colors.textMuted,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedBorderColor = colors.ionAccent,
                    unfocusedBorderColor = colors.borderHairline,
                    cursorColor = colors.ionAccent,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(nameInput.trim()) },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
            ) {
                Text(text = stringResource(R.string.preset_dialog_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.preset_dialog_cancel),
                    color = colors.textSecondary,
                )
            }
        },
    )
}
