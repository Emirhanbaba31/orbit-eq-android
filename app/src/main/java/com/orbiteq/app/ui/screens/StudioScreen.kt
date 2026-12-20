package com.orbiteq.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.orbiteq.app.ui.components.AppSwitch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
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
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.SwitchRow
import com.orbiteq.app.ui.components.ControlShape
import com.orbiteq.app.ui.components.ReadoutPair
import com.orbiteq.app.ui.components.ResponseGraph
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.formatPreampAttenuation
import com.orbiteq.app.ui.formatSignedDbWithUnit
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.modeSourceLabel
import com.orbiteq.app.ui.modeTagline
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MACRO_MIN_DB = -6.0f
private const val MACRO_MAX_DB = 8.0f
private const val MACRO_SLIDER_STEPS = 27

@Composable
fun StudioScreen(
    uiState: OrbitUiState,
    contentPadding: PaddingValues,
    onTogglePower: (Boolean) -> Unit,
    onToggleBypass: () -> Unit,
    onSelectMode: (PleasureMode) -> Unit,
    onSaveForActiveApp: () -> Unit,
    onIntensityChange: (Int) -> Unit,
    onBassMacroChange: (Float) -> Unit,
    onAirMacroChange: (Float) -> Unit,
    onDynamicLoudnessChange: (Boolean) -> Unit,
    onApplyQuickPreset: (QuickSoundPreset) -> Unit = {},
    onAutoProfileChange: (Boolean) -> Unit = {},
    onAutopilotTasteChange: (AutopilotTaste) -> Unit = {},
    onOpenHeadphoneTest: () -> Unit = {},
    onOpenWhyThisSound: () -> Unit = {},
    onOpenBlindAbTest: () -> Unit = {},
    nowPlayingArtwork: Bitmap? = null,
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
) {
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val settings = uiState.settings
    val hideBypass = bypassOverride?.hideBypassIndicators == true
    val effectiveBypass = if (hideBypass) {
        false
    } else {
        bypassOverride?.bypassed ?: (settings.bypassed || uiState.autoBypassedByRule)
    }
    fun tap() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "wordmark") {
            Wordmark(settings.powerEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onTogglePower(!settings.powerEnabled)
            }
        }
        item(key = "now_playing") {
            NowPlaying(
                uiState = uiState,
                artwork = nowPlayingArtwork,
                effectiveBypass = effectiveBypass,
                hideBypass = hideBypass,
                telemetryFlow = telemetryFlow,
                onToggleBypass = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleBypass()
                },
                onSaveForApp = {
                    tap()
                    onSaveForActiveApp()
                },
            )
        }
        item(key = "response_graph") {
            val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
            SectionCard {
                ResponseGraph(
                    spectrumBins36 = telemetry.spectrumBins36,
                    liveCurveDb = telemetry.liveEqCurveDb,
                    liveCurve31Db = telemetry.liveEqCurve31Db,
                    active = settings.powerEnabled && !effectiveBypass && telemetry.engineStatus != EngineStatus.IDLE,
                    description = stringResource(R.string.graph_cd),
                )
            }
        }
        item(key = "modes") {
            ModeWords(uiState.activeMode, settings.intensityPercent, onIntensityChange) {
                tap()
                onSelectMode(it)
            }
        }
        item(key = "autopilot") {
            AutopilotSection(
                uiState = uiState,
                effectiveBypass = effectiveBypass,
                telemetryFlow = telemetryFlow,
                onToggle = onAutoProfileChange,
                onSelectTaste = { tap(); onAutopilotTasteChange(it) },
                onOpenWhyThisSound = { tap(); onOpenWhyThisSound() },
                onOpenBlindAbTest = { tap(); onOpenBlindAbTest() },
            )
        }
        item(key = "body_and_air") {
            SectionCard {
                if (settings.autoProfileEnabled) {
                    Text(
                        stringResource(R.string.macro_autopilot_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalOrbitColors.current.textSecondary,
                    )
                } else {
                    MacroDbSlider(stringResource(R.string.macro_sub_impact), settings.bassMacroDb, onBassMacroChange)
                    MacroDbSlider(stringResource(R.string.macro_starlight_air), settings.airMacroDb, onAirMacroChange)
                }
                SwitchRow(
                    title = stringResource(R.string.toggle_dynamic_loudness),
                    description = stringResource(R.string.toggle_dynamic_loudness_sub),
                    checked = settings.dynamicLoudness,
                    onCheckedChange = onDynamicLoudnessChange,
                )
            }
        }
        item(key = "quick_sounds") {
            QuickSounds(settings) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onApplyQuickPreset(it)
            }
        }
        item(key = "headphone_test") {
            TonalButton(
                text = stringResource(R.string.tools_headphone_test_title),
                onClick = { tap(); onOpenHeadphoneTest() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Wordmark(powerEnabled: Boolean, onTogglePower: () -> Unit) {
    val colors = LocalOrbitColors.current
    val powerDesc = stringResource(R.string.power_toggle_cd)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.app_name),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.textPrimary,
        )
        AppSwitch(
            checked = powerEnabled,
            onCheckedChange = { onTogglePower() },
            modifier = Modifier.semantics { contentDescription = powerDesc },
        )
    }
}

@Composable
private fun NowPlaying(
    uiState: OrbitUiState,
    artwork: Bitmap?,
    effectiveBypass: Boolean,
    hideBypass: Boolean,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    onToggleBypass: () -> Unit,
    onSaveForApp: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val track = uiState.nowPlaying
    val hasTrack = track.trackTitle.isNotBlank()
    val idleSub = stringResource(R.string.now_playing_idle_sub)
    val subtitle = listOf(track.artist, track.appName).filter { it.isNotBlank() }.joinToString(" · ")
    val autoBypassed = !hideBypass && uiState.autoBypassedByRule
    val abDesc = stringResource(if (autoBypassed) R.string.ab_bypass_auto_cd else R.string.ab_bypass_cd)

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cover = artwork?.takeIf { !it.isRecycled }
            if (cover != null) {
                Image(
                    bitmap = remember(cover) { cover.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(ControlShape),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (hasTrack) track.trackTitle else stringResource(R.string.now_playing_idle_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasTrack) subtitle.ifBlank { idleSub } else idleSub,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .toggleable(
                        value = effectiveBypass,
                        enabled = !autoBypassed,
                        role = Role.Switch,
                        onValueChange = { onToggleBypass() },
                    )
                    .semantics { contentDescription = abDesc }
                    .clip(ControlShape)
                    .background(if (effectiveBypass) colors.danger.copy(alpha = 0.22f) else colors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(if (autoBypassed) R.string.ab_bypass_auto_label else R.string.ab_bypass_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (effectiveBypass) colors.danger else colors.textPrimary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        FactLine(uiState, telemetryFlow, effectiveBypass, hideBypass)
        Notices(uiState, telemetryFlow, hideBypass, onSaveForApp)
    }
}

/** One wrapped line of plain facts about the route. */
@Composable
private fun FactLine(
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    effectiveBypass: Boolean,
    hideBypass: Boolean,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val processing = uiState.settings.powerEnabled && !effectiveBypass
    val showBypass = uiState.settings.powerEnabled && effectiveBypass && !hideBypass

    val facts = buildList {
        add(resolveOutputDeviceName(uiState.connectedDevice) to colors.textSecondary)
        if (uiState.modeSource != ModeResolutionSource.GLOBAL_DEFAULT) {
            add(modeSourceLabel(uiState.modeSource) to colors.textSecondary)
        }
        if (showBypass) add(stringResource(R.string.hud_status_bypassed) to colors.danger)
        if (showBypass && !uiState.autoBypassedByRule && uiState.settings.loudnessMatchedBypass &&
            telemetry.bypassMatchGainDb < -0.05f
        ) {
            add(stringResource(R.string.ab_matched_chip_fmt, telemetry.bypassMatchGainDb) to colors.danger)
        }
        if (processing) {
            val preamp = formatPreampAttenuation(telemetry.preampAttenuationDb, true)
            add("${stringResource(R.string.hud_preamp_label)} $preamp" to colors.textSecondary)
            if (uiState.settings.safeDspMode) add(stringResource(R.string.hud_safe_dsp_badge) to colors.primaryAccent)
        }
        if (telemetry.sleepTimerRemainingSec > 0) {
            val left = telemetry.sleepTimerRemainingSec
            val clock = String.format(Locale.US, "%02d:%02d", left / 60, left % 60)
            add(stringResource(R.string.hud_sleep_chip_fmt, clock) to colors.primaryAccent)
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        facts.forEach { (text, color) ->
            Text(
                text = text,
                style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Notices(
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    hideBypass: Boolean,
    onSaveForApp: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val app = uiState.nowPlaying.appName.ifBlank { uiState.nowPlaying.packageName.orEmpty() }
    val canSave = uiState.modeSource == ModeResolutionSource.MANUAL_OVERRIDE && app.isNotBlank()
    Column(modifier = Modifier.fillMaxWidth()) {
        if (uiState.settings.powerEnabled && telemetry.dspControlLost) {
            Column(Modifier.testTag("dsp_control_lost_banner")) {
                Text(
                    stringResource(R.string.dsp_control_lost_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.danger,
                )
                Text(
                    stringResource(R.string.dsp_control_lost_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        if (uiState.autoBypassedByRule && !hideBypass) {
            Text(
                stringResource(R.string.studio_auto_bypass_notice),
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
            )
        }
        if (canSave) {
            TonalButton(
                text = "$app · ${stringResource(R.string.save_for_app_chip)}: ${modeDisplayName(uiState.activeMode)}",
                onClick = onSaveForApp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ModeWords(
    activeMode: PleasureMode,
    intensityPercent: Int,
    onIntensityChange: (Int) -> Unit,
    onSelectMode: (PleasureMode) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val intensityLabel = stringResource(R.string.dial_caption)
    SectionCard {
        SectionLabelText(stringResource(R.string.studio_section_modes))
        Spacer(Modifier.height(12.dp))
        SegmentedRow(
            options = PleasureMode.entries.map { it to modeDisplayName(it) },
            selectedOption = activeMode,
            onSelect = onSelectMode,
        )
        Spacer(Modifier.height(8.dp))
        Text(modeTagline(activeMode), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        LabelledValue(intensityLabel, "$intensityPercent%", Modifier.padding(top = 16.dp))
        AppSlider(
            value = intensityPercent.toFloat(),
            onValueChange = { onIntensityChange(it.roundToInt()) },
            valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = intensityLabel },
        )
    }
}

@Composable
private fun AutopilotSection(
    uiState: OrbitUiState,
    effectiveBypass: Boolean,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    onToggle: (Boolean) -> Unit,
    onSelectTaste: (AutopilotTaste) -> Unit,
    onOpenWhyThisSound: () -> Unit,
    onOpenBlindAbTest: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val enabled = uiState.settings.autoProfileEnabled
    val live = uiState.settings.powerEnabled && !effectiveBypass &&
        telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED

    SectionCard {
        SwitchRow(
            title = stringResource(R.string.auto_profile_title),
            description = stringResource(R.string.auto_profile_desc),
            checked = enabled,
            onCheckedChange = onToggle,
        )
        if (uiState.settings.powerEnabled && enabled && telemetry.profileOnlyTier) {
            Text(
                text = stringResource(R.string.autopilot_standby_banner),
                modifier = Modifier.testTag("autopilot_standby_banner").padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
            )
        }
        AnimatedVisibility(visible = enabled) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val detected = telemetry.autoDetectedMode
                val state = when {
                    !live -> stringResource(R.string.auto_profile_waiting_fft)
                    detected == null -> stringResource(R.string.auto_profile_reason_analyzing)
                    else -> listOfNotNull(
                        stringResource(
                            R.string.auto_profile_locked_fmt,
                            modeDisplayName(detected),
                            telemetry.autoProfileConfidence,
                        ),
                        reasonText(telemetry.autoProfileReason),
                        stringResource(R.string.auto_profile_cached_chip).takeIf { telemetry.autoFromTrackCache },
                    ).joinToString(" · ")
                }
                Text(
                    text = state,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (live) colors.textPrimary else colors.textSecondary,
                )
                if (live) AutopilotReadouts(telemetry)
                Text(
                    stringResource(R.string.auto_profile_taste_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                SegmentedRow(
                    options = listOf(
                        AutopilotTaste.REFERENCE to stringResource(R.string.auto_taste_reference),
                        AutopilotTaste.WARM to stringResource(R.string.auto_taste_warm),
                        AutopilotTaste.BRIGHT to stringResource(R.string.auto_taste_bright),
                        AutopilotTaste.BASS_CLEAN to stringResource(R.string.auto_taste_bass_clean),
                    ),
                    selectedOption = uiState.settings.autopilotTaste,
                    onSelect = onSelectTaste,
                )
                if (uiState.modeSource == ModeResolutionSource.MANUAL_OVERRIDE) {
                    Text(
                        stringResource(R.string.auto_profile_manual_override_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TonalButton(
                stringResource(R.string.why_sound_btn),
                onOpenWhyThisSound,
                Modifier.weight(1f).testTag("why_this_sound_btn"),
            )
            TonalButton(stringResource(R.string.blind_ab_btn), onOpenBlindAbTest, Modifier.weight(1f).testTag("blind_ab_test_btn"))
        }
    }
}

/** What autopilot is changing right now; dynamics only show up while they act. */
@Composable
private fun AutopilotReadouts(telemetry: LiveAudioTelemetry) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.auto_profile_param_sub to telemetry.autoBassMacroDb,
            R.string.auto_profile_param_vocal to telemetry.autoVocalClarityDb,
            R.string.auto_profile_param_air to telemetry.autoAirMacroDb,
        ).forEach { (label, db) ->
            ReadoutPair(
                label = stringResource(label),
                value = formatSignedDbWithUnit(db),
                modifier = Modifier.weight(1f),
                active = abs(db) >= 0.25f,
            )
        }
    }
    val dynamics = listOfNotNull(
        stringResource(R.string.auto_profile_param_deess).takeIf { telemetry.autoDeEsserMode != DeEsserMode.OFF },
        stringResource(R.string.auto_profile_param_mbc).takeIf { telemetry.autoMbcMode != MbcMode.OFF },
    )
    if (dynamics.isNotEmpty()) {
        Text(
            text = dynamics.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = LocalOrbitColors.current.textSecondary,
        )
    }
}

@Composable
private fun reasonText(reason: AutoProfileReason): String = stringResource(
    when (reason) {
        AutoProfileReason.ANALYZING -> R.string.auto_profile_reason_analyzing
        AutoProfileReason.SUB_RHYTHMIC -> R.string.auto_profile_reason_sub
        AutoProfileReason.VOCAL_SPEECH -> R.string.auto_profile_reason_vocal
        AutoProfileReason.AIRY_STAGE -> R.string.auto_profile_reason_airy
        AutoProfileReason.WARM_MELLOW -> R.string.auto_profile_reason_warm
        AutoProfileReason.BALANCED_MIX -> R.string.auto_profile_reason_balanced
    },
)

@Composable
private fun QuickSounds(settings: OrbitSettings, onApplyPreset: (QuickSoundPreset) -> Unit) {
    val colors = LocalOrbitColors.current
    SectionCard {
        SectionLabelText(stringResource(R.string.studio_section_quick_quality))
        QuickSoundPreset.entries.forEachIndexed { index, preset ->
            if (index > 0) HorizontalDivider(color = colors.borderHairline)
            val (title, sub) = when (preset) {
                QuickSoundPreset.HIFI_PURE -> R.string.quick_preset_hifi_title to R.string.quick_preset_hifi_sub
                QuickSoundPreset.BT_CRYSTAL -> R.string.quick_preset_bt_title to R.string.quick_preset_bt_sub
                QuickSoundPreset.DEEP_CLEAN -> R.string.quick_preset_deep_title to R.string.quick_preset_deep_sub
                QuickSoundPreset.NIGHT_VELVET -> R.string.quick_preset_night_title to R.string.quick_preset_night_sub
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button) { onApplyPreset(preset) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isQuickSoundActive(preset, settings)) colors.primaryAccent else colors.textPrimary,
                )
                Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
    }
}

private fun isQuickSoundActive(preset: QuickSoundPreset, settings: OrbitSettings): Boolean = when (preset) {
    QuickSoundPreset.HIFI_PURE -> settings.trueHeadroomMode && !settings.safeDspMode &&
        settings.mbcMode == MbcMode.OFF && !settings.nightModeEnabled
    QuickSoundPreset.BT_CRYSTAL -> settings.safeDspMode && settings.trueHeadroomMode
    QuickSoundPreset.DEEP_CLEAN -> settings.selectedMode == PleasureMode.GRAVITY &&
        settings.trueHeadroomMode && settings.vocalClarityDb >= 1.0f
    QuickSoundPreset.NIGHT_VELVET -> settings.nightModeEnabled
}

@Composable
internal fun LabelledValue(label: String, value: String, modifier: Modifier = Modifier, active: Boolean = true) {
    val colors = LocalOrbitColors.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        Text(
            value,
            style = ReadoutStyle.copy(
                fontSize = MaterialTheme.typography.titleSmall.fontSize,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (active) colors.textPrimary else colors.textSecondary,
        )
    }
}

@Composable
private fun MacroDbSlider(label: String, valueDb: Float, onValueChange: (Float) -> Unit) {
    val haptic = LocalHapticFeedback.current
    fun quantize(raw: Float) = ((raw * 2f).roundToInt() / 2f).coerceIn(MACRO_MIN_DB, MACRO_MAX_DB)
    val value = quantize(valueDb)
    val valueText = formatSignedDbWithUnit(value)
    LabelledValue(label, valueText, active = abs(value) > 0.05f)
    AppSlider(
        value = value,
        onValueChange = { raw ->
            val next = quantize(raw)
            if (next != value) {
                if (next == 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onValueChange(next)
            }
        },
        valueRange = MACRO_MIN_DB..MACRO_MAX_DB,
        steps = MACRO_SLIDER_STEPS,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label $valueText" },
    )
}
