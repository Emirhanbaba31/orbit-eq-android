package com.orbiteq.app.ui.screens

import com.orbiteq.app.ui.components.SceneWindow
import com.orbiteq.app.ui.components.SceneView
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.components.EqHandles
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioProtectionLevel
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.UserParametricBand
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.PageTitle
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.EarCalibrationDialog
import com.orbiteq.app.ui.components.HeadphoneTestDialog
import com.orbiteq.app.ui.components.ParametricEqEditorDialog
import com.orbiteq.app.ui.components.ControlShape
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlinx.coroutines.flow.StateFlow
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

private enum class MixerTab { PROTECTION, TONE, TOOLS }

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
    onReportCrackle: () -> Unit = {},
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
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
    onEnterCalibrationBypass: () -> Unit = {},
    onExitCalibrationBypass: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    var tab by rememberSaveable { mutableStateOf(MixerTab.PROTECTION) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showHeadphoneTestDialog by rememberSaveable { mutableStateOf(false) }
    var showPeqDialog by rememberSaveable { mutableStateOf(false) }
    var showEarCalibrationDialog by rememberSaveable { mutableStateOf(false) }

    val hasAnyTrim = remember(uiState.settings.manualTrimsDb) {
        uiState.settings.manualTrimsDb.any { abs(it) > 0.05f }
    }
    val hideBypassIndicators = bypassOverride?.hideBypassIndicators == true
    val effectiveBypass = if (hideBypassIndicators) {
        false
    } else {
        bypassOverride?.bypassed ?: (uiState.settings.bypassed || uiState.autoBypassedByRule)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .testTag("mixer_list"),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + PageMargin,
            end = contentPadding.calculateEndPadding(layoutDirection) + PageMargin,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
    ) {
        item(key = "scene") {
            SceneWindow(SceneView.EQUALIZER, stringResource(R.string.graph_cd)) {
                EqHandles(uiState.settings.manualTrimsDb, onBandTrimChange)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageTitle(stringResource(R.string.nav_mixer), Modifier.weight(1f))
                    SectionActionText(
                        text = stringResource(R.string.mixer_reset_trims),
                        enabled = hasAnyTrim,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResetTrims()
                        },
                    )
                }
            }
        }

        item(key = "tabs") {
            Column {
                Text(
                    text = stringResource(R.string.mixer_fader_hint),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalOrbitColors.current.textSecondary,
                    textAlign = TextAlign.Center,
                )
                SegmentedRow(
                    options = listOf(
                        MixerTab.PROTECTION to stringResource(R.string.mixer_tab_protection),
                        MixerTab.TONE to stringResource(R.string.dsp_tone_comfort_title),
                        MixerTab.TOOLS to stringResource(R.string.tools_section_title),
                    ),
                    selectedOption = tab,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tab = it
                    },
                    optionTestTag = { "mixer_tab_${it.name.lowercase(Locale.ROOT)}" },
                    role = Role.Tab,
                )
            }
        }

        when (tab) {
            MixerTab.PROTECTION -> {
                item(key = "limiter_preamp_card") {
                    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
                    val isLiveProcessing = uiState.settings.powerEnabled &&
                        !effectiveBypass &&
                        telemetry.engineStatus != EngineStatus.IDLE &&
                        (hideBypassIndicators || telemetry.engineStatus != EngineStatus.BYPASSED)
                    LimiterPreampCard(
                        preampAttenuationDb = telemetry.preampAttenuationDb,
                        isLiveProcessing = isLiveProcessing,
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
                        onReportCrackle = onReportCrackle,
                    )
                }
            }

            MixerTab.TONE -> {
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
                item(key = "mbc_punch_card") {
                    MbcPunchCard(
                        mbcMode = uiState.settings.mbcMode,
                        onMbcModeChange = { next ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMbcModeChange(next)
                        },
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
            }

            MixerTab.TOOLS -> {
                item(key = "clarity_psychoacoustics_card") {
                    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
                    ClarityPsychoacousticsCard(
                        userPeqEnabled = uiState.settings.userPeqEnabled,
                        peqBandCount = uiState.settings.userParametricBands.count { it.enabled },
                        earCalibrationEnabled = uiState.settings.earCalibrationEnabled,
                        hasSavedEarCalibration = uiState.settings.earCalibrationGains31Db.size == 31,
                        btCodecMode = uiState.settings.btCodecMode,
                        isBluetoothConnected = uiState.connectedDevice.isBluetooth,
                        btCodecTrebleGuardActive = telemetry.btCodecTrebleGuardActive,
                        activeBtCodec = telemetry.activeBtCodec,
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
                    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
                    AudioToolsCard(
                        sleepTimerRemainingSec = telemetry.sleepTimerRemainingSec,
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
            onEnterCalibrationBypass = onEnterCalibrationBypass,
            onExitCalibrationBypass = onExitCalibrationBypass,
        )
    }
}

@Composable
internal fun SectionActionText(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.textPrimary else colors.textMuted,
            maxLines = 1,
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

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SectionLabelText(text = stringResource(R.string.dsp_mbc_title))
                Text(
                    text = stringResource(R.string.dsp_mbc_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OrbitStatusChip(
                text = statusChipText,
                accentColor = if (isActive) colors.primaryAccent else colors.textMuted,
            )
        }

        SegmentedRow(
            options = options,
            selectedOption = mbcMode,
            onSelect = onMbcModeChange,
            modifier = Modifier.padding(top = 10.dp),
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

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SectionLabelText(text = balanceTitle)
                Text(
                    text = stringResource(R.string.dsp_balance_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SectionActionText(
                text = stringResource(R.string.dsp_balance_reset),
                enabled = !isCentered,
                onClick = {
                    dragBalance = null
                    lastEmittedBalance = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChannelBalanceChange(0f)
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "L",
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (displayBalance < 0f) colors.primaryAccent else colors.textMuted,
            )
            Text(
                text = readoutText,
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (!isCentered) colors.primaryAccent else colors.textSecondary,
                maxLines = 1,
            )
            Text(
                text = "R",
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (displayBalance > 0f) colors.primaryAccent else colors.textMuted,
            )
        }

        AppSlider(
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
            onValueChangeFinished = { dragBalance = null },
            valueRange = -1.0f..1.0f,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "$balanceTitle $readoutText" },
        )
    }
}

@Composable
private fun ResponseSpeedCard(
    selectedSpeed: ResponseSpeed,
    onSelectSpeed: (ResponseSpeed) -> Unit,
) {
    val options = listOf(
        ResponseSpeed.CHILL to stringResource(R.string.speed_chill),
        ResponseSpeed.BALANCED to stringResource(R.string.speed_balanced),
        ResponseSpeed.REACTIVE to stringResource(R.string.speed_reactive),
    )

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(
                text = stringResource(R.string.dsp_speed_title),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.dsp_speed_hint),
                style = MaterialTheme.typography.bodySmall,
                color = LocalOrbitColors.current.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SegmentedRow(
            options = options,
            selectedOption = selectedSpeed,
            onSelect = onSelectSpeed,
            modifier = Modifier.padding(top = 10.dp),
        )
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

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(
                text = stringResource(R.string.presets_section_title),
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            TonalButton(
                text = stringResource(R.string.preset_save_btn),
                onClick = onOpenSaveDialog,
            )
        }

        if (presets.isEmpty()) {
            Text(
                text = stringResource(R.string.preset_empty),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            Column(modifier = Modifier.padding(top = 6.dp)) {
                presets.forEachIndexed { index, preset ->
                    if (index > 0) HorizontalDivider(color = colors.borderHairline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(role = Role.Button, onClick = { onApplyPreset(preset) })
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${modeDisplayName(preset.mode)} · ${preset.intensity}%",
                                style = ReadoutStyle.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                ),
                                color = colors.primaryAccent,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(role = Role.Button, onClick = { onDeletePreset(preset) })
                                .semantics { contentDescription = "$deleteCd ${preset.name}" },
                            contentAlignment = Alignment.CenterEnd,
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
        shape = ControlShape,
        title = {
            Text(
                text = stringResource(R.string.preset_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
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
                    focusedBorderColor = colors.primaryAccent,
                    unfocusedBorderColor = colors.borderHairline,
                    cursorColor = colors.primaryAccent,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(nameInput.trim()) },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = ControlShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
            ) {
                Text(text = stringResource(R.string.preset_dialog_save))
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.preset_dialog_cancel),
                onClick = onDismiss,
                color = colors.textSecondary,
            )
        },
    )
}
