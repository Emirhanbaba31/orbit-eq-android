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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioProtectionLevel
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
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
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BALANCE_CENTER_SNAP_EPSILON = 0.04f
private const val BALANCE_STEP_DIVISOR = 50f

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
    onApplyProtectionLevel: (AudioProtectionLevel) -> Unit = {},
    onOpenBlindAbTest: () -> Unit = {},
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
                btCodecMode = uiState.settings.btCodecMode,
                onApplyProtectionLevel = onApplyProtectionLevel,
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
                onOpenBlindAbTest = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenBlindAbTest()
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
internal fun <T> SegmentedOptionRow(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 48.dp,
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
                    .heightIn(min = minHeight)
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
