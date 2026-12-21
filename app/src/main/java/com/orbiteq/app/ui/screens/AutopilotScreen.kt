package com.orbiteq.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.ui.PageHeader
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.AppSwitch
import com.orbiteq.app.ui.components.DjAction
import com.orbiteq.app.ui.components.LinkRow
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.components.SwitchRow
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.rise
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.sand.LocalSandStage
import com.orbiteq.app.ui.sand.SandPlace
import com.orbiteq.app.ui.sand.SandWindow
import com.orbiteq.app.ui.sand.djActionText
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** The autopilot: the fox at work, what it corrects right now, and whose taste it follows. */
@Composable
fun AutopilotScreen(
    uiState: OrbitUiState,
    contentPadding: PaddingValues,
    onAutoProfileChange: (Boolean) -> Unit = {},
    onAutopilotTasteChange: (AutopilotTaste) -> Unit = {},
    onPersonalTasteChange: (PersonalTaste) -> Unit = {},
    onSongDynamicsChange: (Boolean) -> Unit = {},
    onResponseSpeedChange: (ResponseSpeed) -> Unit = {},
    onOpenTasteTest: () -> Unit = {},
    onOpenWhyThisSound: () -> Unit = {},
    onOpenBlindAbTest: () -> Unit = {},
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
) {
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val settings = uiState.settings
    val hideBypass = bypassOverride?.hideBypassIndicators == true
    val bypassed = !hideBypass && (bypassOverride?.bypassed ?: (settings.bypassed || uiState.autoBypassedByRule))
    fun tap() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    LazyColumn(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("autopilot_list"),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + PageMargin,
            end = contentPadding.calculateEndPadding(layoutDirection) + PageMargin,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
    ) {
        item(key = "scene") {
            SandWindow(SandPlace.FOX, stringResource(R.string.fox_cd)) {
                val action = LocalSandStage.current?.action ?: DjAction.OFF
                // The whole line is the switch.
                PageHeader(
                    title = stringResource(R.string.auto_profile_title),
                    subtitle = djActionText(action),
                    modifier = Modifier
                        .testTag("autopilot_switch")
                        .toggleable(value = settings.autoProfileEnabled, role = Role.Switch) {
                            tap()
                            onAutoProfileChange(it)
                        }
                        .padding(horizontal = PageMargin),
                    subtitleLines = 2,
                ) { AppSwitch(checked = settings.autoProfileEnabled, onCheckedChange = null) }
            }
        }
        item(key = "corrections") {
            Corrections(uiState, telemetryFlow, hidden = hideBypass || bypassed, Modifier.rise(0))
        }
        item(key = "taste") {
            TasteSection(
                uiState = uiState,
                modifier = Modifier.rise(1),
                onSelect = {
                    tap()
                    if (it == AutopilotTaste.PERSONAL && settings.personalTaste == null) onOpenTasteTest() else onAutopilotTasteChange(it)
                },
                onPersonalTasteChange = onPersonalTasteChange,
                onOpenTasteTest = {
                    tap()
                    onOpenTasteTest()
                },
            )
        }
        item(key = "behaviour") {
            SectionCard(Modifier.rise(2), contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)) {
                SwitchRow(
                    title = stringResource(R.string.song_dynamics_title),
                    description = stringResource(R.string.song_dynamics_sub),
                    checked = settings.songDynamicsEnabled,
                    onCheckedChange = onSongDynamicsChange,
                )
                Text(
                    stringResource(R.string.dsp_speed_title),
                    Modifier.padding(top = 8.dp, bottom = 9.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = LocalOrbitColors.current.textPrimary,
                )
                SegmentedRow(
                    options = listOf(
                        ResponseSpeed.CHILL to stringResource(R.string.speed_chill),
                        ResponseSpeed.BALANCED to stringResource(R.string.speed_balanced),
                        ResponseSpeed.REACTIVE to stringResource(R.string.speed_reactive),
                    ),
                    selectedOption = settings.responseSpeed,
                    onSelect = {
                        tap()
                        onResponseSpeedChange(it)
                    },
                    optionTestTag = { "speed_${it.name.lowercase(Locale.ROOT)}" },
                )
            }
        }
        item(key = "why") {
            LinkRow(
                title = stringResource(R.string.why_sound_btn),
                onClick = {
                    tap()
                    onOpenWhyThisSound()
                },
                modifier = Modifier.rise(3).testTag("why_this_sound_btn"),
            )
        }
        item(key = "blind") {
            LinkRow(
                title = stringResource(R.string.blind_ab_btn),
                hint = stringResource(R.string.blind_ab_hint),
                onClick = {
                    tap()
                    onOpenBlindAbTest()
                },
                modifier = Modifier.testTag("blind_ab_test_btn"),
                divider = false,
            )
        }
    }
}

/** What it corrects right now, in numbers and in words. */
@Composable
private fun Corrections(uiState: OrbitUiState, telemetryFlow: StateFlow<LiveAudioTelemetry>?, hidden: Boolean, modifier: Modifier) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val settings = uiState.settings
    val live = settings.autoProfileEnabled && settings.powerEnabled && !hidden && telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED
    SectionCard(modifier, contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp)) {
        DbGauge(stringResource(R.string.auto_profile_param_sub), if (live) telemetry.autoBassMacroDb else 0f)
        DbGauge(stringResource(R.string.auto_profile_param_vocal), if (live) telemetry.autoVocalClarityDb else 0f)
        DbGauge(stringResource(R.string.auto_profile_param_air), if (live) telemetry.autoAirMacroDb else 0f)
        if (settings.powerEnabled && settings.autoProfileEnabled && telemetry.profileOnlyTier) {
            Text(
                text = stringResource(R.string.autopilot_standby_banner),
                modifier = Modifier.testTag("autopilot_standby_banner").padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
            )
        }
        if (live) {
            val detected = telemetry.autoDetectedMode
            val facts = listOfNotNull(
                if (detected == null) {
                    stringResource(R.string.auto_profile_reason_analyzing)
                } else {
                    stringResource(R.string.auto_profile_locked_fmt, modeDisplayName(detected))
                },
                if (detected == null) null else reasonText(telemetry.autoProfileReason),
                stringResource(R.string.auto_profile_cached_chip).takeIf { detected != null && telemetry.autoFromTrackCache },
                // Dynamics only show up while they act.
                stringResource(R.string.auto_profile_param_deess).takeIf { telemetry.autoDeEsserMode != DeEsserMode.OFF },
                stringResource(R.string.auto_profile_param_mbc).takeIf { telemetry.autoMbcMode != MbcMode.OFF },
            )
            Text(facts.joinToString(" · "), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        if (settings.autoProfileEnabled && uiState.modeSource == ModeResolutionSource.MANUAL_OVERRIDE) {
            Text(
                stringResource(R.string.auto_profile_manual_override_hint),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun TasteSection(
    uiState: OrbitUiState,
    modifier: Modifier,
    onSelect: (AutopilotTaste) -> Unit,
    onPersonalTasteChange: (PersonalTaste) -> Unit,
    onOpenTasteTest: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val settings = uiState.settings
    SectionCard(modifier) {
        Text(
            stringResource(R.string.auto_profile_taste_label),
            Modifier.padding(bottom = 9.dp),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        SegmentedRow(
            options = listOf(
                AutopilotTaste.REFERENCE to stringResource(R.string.auto_taste_reference),
                AutopilotTaste.WARM to stringResource(R.string.auto_taste_warm),
                AutopilotTaste.BRIGHT to stringResource(R.string.auto_taste_bright),
                AutopilotTaste.BASS_CLEAN to stringResource(R.string.auto_taste_bass_clean),
                AutopilotTaste.PERSONAL to stringResource(R.string.auto_taste_personal),
            ),
            selectedOption = settings.autopilotTaste,
            onSelect = onSelect,
            optionTestTag = { "taste_${it.name.lowercase(Locale.ROOT)}" },
        )
        val taste = settings.personalTaste.takeIf { settings.autopilotTaste == AutopilotTaste.PERSONAL }
        if (taste != null) {
            val top = PersonalTaste.LIMIT_DB
            Column(Modifier.padding(top = 10.dp)) {
                MacroDbSlider(stringResource(R.string.auto_profile_param_sub), taste.bassDb, top) { onPersonalTasteChange(taste.copy(bassDb = it)) }
                MacroDbSlider(stringResource(R.string.auto_profile_param_vocal), taste.vocalDb, top) { onPersonalTasteChange(taste.copy(vocalDb = it)) }
                MacroDbSlider(stringResource(R.string.auto_profile_param_air), taste.trebleDb, top) { onPersonalTasteChange(taste.copy(trebleDb = it)) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.taste_test_title), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Text(stringResource(R.string.taste_test_sub), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            TonalButton(stringResource(R.string.taste_test_start), onOpenTasteTest, Modifier.testTag("taste_test_btn"))
        }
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
