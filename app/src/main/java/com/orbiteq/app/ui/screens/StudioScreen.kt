package com.orbiteq.app.ui.screens

import com.orbiteq.app.ui.components.AppSwitch
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import com.orbiteq.app.ui.components.rememberLiveAccent
import com.orbiteq.app.ui.components.DjInput
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import com.orbiteq.app.ui.components.edgeToEdge
import com.orbiteq.app.ui.components.SceneWindow
import com.orbiteq.app.ui.components.SceneView
import com.orbiteq.app.ui.components.ProfileStrip
import com.orbiteq.app.ui.components.PowerRing
import com.orbiteq.app.ui.components.AutopilotDj
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.components.djActionText
import com.orbiteq.app.ui.components.rememberDjStage
import com.orbiteq.app.ui.LocalReducedMotion
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.zIndex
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
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.SwitchRow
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
    onPersonalTasteChange: (PersonalTaste) -> Unit = {},
    onSongDynamicsChange: (Boolean) -> Unit = {},
    onOpenTasteTest: () -> Unit = {},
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
            start = contentPadding.calculateStartPadding(layoutDirection) + PageMargin,
            end = contentPadding.calculateEndPadding(layoutDirection) + PageMargin,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
    ) {
        item(key = "scene") {
            SceneWindow(SceneView.HOME, stringResource(R.string.graph_cd)) {
                HomeHeader(
                    uiState = uiState,
                    artwork = nowPlayingArtwork,
                    effectiveBypass = effectiveBypass,
                    hideBypass = hideBypass,
                    telemetryFlow = telemetryFlow,
                    onToggleBypass = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleBypass()
                    },
                    onTogglePower = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePower(!settings.powerEnabled)
                    },
                )
            }
        }
        item(key = "notices") {
            Notices(uiState, telemetryFlow, hideBypass) {
                tap()
                onSaveForActiveApp()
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
                hideBypass = hideBypass,
                telemetryFlow = telemetryFlow,
                onToggle = onAutoProfileChange,
                onSelectTaste = {
                    tap()
                    if (it == AutopilotTaste.PERSONAL && settings.personalTaste == null) onOpenTasteTest() else onAutopilotTasteChange(it)
                },
                onSongDynamicsChange = onSongDynamicsChange,
                onOpenTasteTest = { tap(); onOpenTasteTest() },
                onOpenWhyThisSound = { tap(); onOpenWhyThisSound() },
                onOpenBlindAbTest = { tap(); onOpenBlindAbTest() },
            )
        }
        item(key = "body_and_air") {
            SectionCard {
                val taste = settings.personalTaste.takeIf { settings.autopilotTaste == AutopilotTaste.PERSONAL }
                if (settings.autoProfileEnabled && taste != null) {
                    val top = PersonalTaste.LIMIT_DB
                    MacroDbSlider(stringResource(R.string.auto_profile_param_sub), taste.bassDb, top) { onPersonalTasteChange(taste.copy(bassDb = it)) }
                    MacroDbSlider(stringResource(R.string.auto_profile_param_vocal), taste.vocalDb, top) { onPersonalTasteChange(taste.copy(vocalDb = it)) }
                    MacroDbSlider(stringResource(R.string.auto_profile_param_air), taste.trebleDb, top) { onPersonalTasteChange(taste.copy(trebleDb = it)) }
                } else if (settings.autoProfileEnabled) {
                    Text(
                        stringResource(R.string.macro_autopilot_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalOrbitColors.current.textSecondary,
                    )
                } else {
                    MacroDbSlider(stringResource(R.string.macro_sub_impact), settings.bassMacroDb, onValueChange = onBassMacroChange)
                    MacroDbSlider(stringResource(R.string.macro_starlight_air), settings.airMacroDb, onValueChange = onAirMacroChange)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { tap(); onOpenHeadphoneTest() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.tools_headphone_test_title),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = LocalOrbitColors.current.textPrimary,
                )
                Text(
                    stringResource(R.string.home_headphone_test_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalOrbitColors.current.textSecondary,
                )
            }
        }
    }
}

/** What plays, the A/B comparison and power, on top of the landscape. */
@Composable
private fun HomeHeader(
    uiState: OrbitUiState,
    artwork: Bitmap?,
    effectiveBypass: Boolean,
    hideBypass: Boolean,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    onToggleBypass: () -> Unit,
    onTogglePower: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val track = uiState.nowPlaying
    val hasTrack = track.trackTitle.isNotBlank()
    val idleSub = stringResource(R.string.now_playing_idle_sub)
    val subtitle = listOf(track.artist, track.appName).filter { it.isNotBlank() }.joinToString(" · ")
    val autoBypassed = !hideBypass && uiState.autoBypassedByRule
    val abDesc = stringResource(if (autoBypassed) R.string.ab_bypass_auto_cd else R.string.ab_bypass_cd)
    val powerDesc = stringResource(R.string.power_toggle_cd)
    val powered = uiState.settings.powerEnabled
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val cover = artwork?.takeIf { !it.isRecycled }
            if (cover != null) {
                Image(
                    bitmap = remember(cover) { cover.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasTrack) track.trackTitle else stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasTrack) subtitle.ifBlank { idleSub } else idleSub,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AbSwitch(
                bypassed = effectiveBypass,
                enabled = !autoBypassed,
                onToggle = onToggleBypass,
                modifier = Modifier.semantics { contentDescription = abDesc },
            )
            PowerRing(
                on = powered,
                modifier = Modifier
                    .size(48.dp)
                    .toggleable(value = powered, role = Role.Switch, onValueChange = { onTogglePower() })
                    .semantics { contentDescription = powerDesc },
            )
        }
        FactLine(uiState, telemetryFlow, effectiveBypass, hideBypass)
    }
}

/** A is the sound with Tını, B without it. */
@Composable
private fun AbSwitch(bypassed: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    val place by animateFloatAsState(
        targetValue = if (bypassed) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "ab",
    )
    Row(
        modifier = modifier
            .toggleable(value = bypassed, enabled = enabled, role = Role.Switch, onValueChange = { onToggle() })
            .size(width = 82.dp, height = 48.dp)
            .drawBehind {
                val tall = 44.dp.toPx()
                val top = (size.height - tall) / 2
                val line = 1.dp.toPx()
                drawRoundRect(
                    color = colors.gridMajor,
                    topLeft = Offset(line / 2, top + line / 2),
                    size = Size(size.width - line, tall - line),
                    cornerRadius = CornerRadius(tall / 2),
                    style = Stroke(line),
                )
                val gap = 4.dp.toPx()
                val knob = Size((size.width - gap * 2) / 2, tall - gap * 2)
                drawRoundRect(
                    color = if (enabled) colors.textPrimary else colors.gridMajor,
                    topLeft = Offset(gap + knob.width * place, top + gap),
                    size = knob,
                    cornerRadius = CornerRadius(knob.height / 2),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("A", "B").forEachIndexed { i, text ->
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = if ((i == 1) == bypassed) colors.background else colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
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
        if (processing && !hideBypass) {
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
    SectionCard(contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp)) {
        ProfileStrip(activeMode, onSelectMode, Modifier.edgeToEdge(PageMargin))
        Text(
            text = modeTagline(activeMode),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        LabelledValue(intensityLabel, "$intensityPercent%", Modifier.padding(top = 16.dp))
        AppSlider(
            value = intensityPercent.toFloat(),
            onValueChange = { next -> next.roundToInt().let { if (it != intensityPercent) onIntensityChange(it) } },
            valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = intensityLabel },
        )
    }
}

@Composable
private fun AutopilotSection(
    uiState: OrbitUiState,
    effectiveBypass: Boolean,
    hideBypass: Boolean,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    onToggle: (Boolean) -> Unit,
    onSelectTaste: (AutopilotTaste) -> Unit,
    onSongDynamicsChange: (Boolean) -> Unit,
    onOpenTasteTest: () -> Unit,
    onOpenWhyThisSound: () -> Unit,
    onOpenBlindAbTest: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val enabled = uiState.settings.autoProfileEnabled
    val live = uiState.settings.powerEnabled && !effectiveBypass && !hideBypass &&
        telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED

    // Kept across scrolling so the DJ does not start over each time it comes into view.
    val dj = rememberDjStage()
    val track = uiState.nowPlaying
    SideEffect {
        dj.update(
            DjInput(
                enabled = enabled && uiState.settings.powerEnabled,
                // In a blind test both sides have to look the same, so the DJ plays on and touches nothing.
                playing = live || (hideBypass && telemetry.engineStatus != EngineStatus.IDLE),
                analysing = !hideBypass && telemetry.autoDetectedMode == null,
                song = "${track.packageName.orEmpty()}|${track.trackTitle}".takeIf { track.trackTitle.isNotBlank() }.orEmpty(),
                bassDb = if (hideBypass) 0f else telemetry.autoBassMacroDb,
                vocalDb = if (hideBypass) 0f else telemetry.autoVocalClarityDb,
                trebleDb = if (hideBypass) 0f else telemetry.autoAirMacroDb,
                blind = hideBypass,
            ),
        )
    }

    // The aura reaches up into the page, but never over a control.
    SectionCard(Modifier.zIndex(-1f)) {
        Box(Modifier.fillMaxWidth()) {
            AutopilotDj(dj, headroom = 184.dp, modifier = Modifier.matchParentSize().edgeToEdge(PageMargin))
            Column(Modifier.fillMaxWidth().heightIn(min = 236.dp)) {
                AutopilotHeader(enabled, djActionText(dj.action), onToggle)
                Spacer(Modifier.height(48.dp))
                AutopilotReadouts(telemetry, live)
            }
        }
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
                if (live) {
                    Text(text = state, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    AutopilotDynamics(telemetry)
                }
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
                        AutopilotTaste.PERSONAL to stringResource(R.string.auto_taste_personal),
                    ),
                    selectedOption = uiState.settings.autopilotTaste,
                    onSelect = onSelectTaste,
                    optionTestTag = { "taste_${it.name.lowercase(Locale.ROOT)}" },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("taste_test_btn")
                        .clickable(role = Role.Button, onClick = onOpenTasteTest),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.taste_test_title), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text(stringResource(R.string.taste_test_sub), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    Text(stringResource(R.string.taste_test_start), style = MaterialTheme.typography.labelLarge, color = colors.primaryAccent)
                }
                SwitchRow(
                    title = stringResource(R.string.song_dynamics_title),
                    description = stringResource(R.string.song_dynamics_sub),
                    checked = uiState.settings.songDynamicsEnabled,
                    onCheckedChange = onSongDynamicsChange,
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

/** Title, what the DJ is doing, and the switch; the whole line is the touch target. */
@Composable
private fun AutopilotHeader(enabled: Boolean, doing: String, onToggle: (Boolean) -> Unit) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = enabled, role = Role.Switch) { next ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle(next)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.auto_profile_title), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(doing, Modifier.widthIn(max = 168.dp), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        AppSwitch(checked = enabled, onCheckedChange = null)
    }
}

/** The corrections in numbers next to the DJ, each with a line that fills from its middle. */
@Composable
private fun AutopilotReadouts(telemetry: LiveAudioTelemetry, live: Boolean) {
    val colors = LocalOrbitColors.current
    val accent = rememberLiveAccent()
    Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 112.dp)) {
        listOf(
            R.string.auto_profile_param_sub to telemetry.autoBassMacroDb,
            R.string.auto_profile_param_vocal to telemetry.autoVocalClarityDb,
            R.string.auto_profile_param_air to telemetry.autoAirMacroDb,
        ).forEach { (label, raw) ->
            val db = if (live && raw.isFinite()) raw else 0f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .semantics(mergeDescendants = true) {}
                    .drawBehind {
                        val y = size.height - 4.dp.toPx()
                        val middle = size.width / 2f
                        drawLine(colors.borderHairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                        if (abs(db) >= 0.05f) {
                            drawLine(accent(), Offset(middle, y), Offset(middle + (db / 6f).coerceIn(-1f, 1f) * middle, y), 2.dp.toPx())
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
                Text(
                    text = formatSignedDbWithUnit(db),
                    style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize, fontWeight = FontWeight.SemiBold),
                    color = if (abs(db) >= 0.05f) colors.textPrimary else colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Dynamics only show up while they act. */
@Composable
private fun AutopilotDynamics(telemetry: LiveAudioTelemetry) {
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
                    color = if (isQuickSoundActive(preset, settings)) colors.primaryAccent else colors.textSecondary,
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
private fun MacroDbSlider(label: String, valueDb: Float, maxDb: Float = MACRO_MAX_DB, onValueChange: (Float) -> Unit) {
    val haptic = LocalHapticFeedback.current
    fun quantize(raw: Float) = ((raw * 2f).roundToInt() / 2f).coerceIn(MACRO_MIN_DB, maxDb)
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
        valueRange = MACRO_MIN_DB..maxDb,
        steps = ((maxDb - MACRO_MIN_DB) * 2f).roundToInt() - 1,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label $valueText" },
    )
}
