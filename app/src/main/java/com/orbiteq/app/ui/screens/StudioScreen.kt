package com.orbiteq.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.ui.PageHeader
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.LabelledValue
import com.orbiteq.app.ui.components.LinkRow
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.components.PowerButton
import com.orbiteq.app.ui.components.ProfilePlates
import com.orbiteq.app.ui.components.SandGauge
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.components.SlabCorner
import com.orbiteq.app.ui.components.SwitchRow
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.pressedSlab
import com.orbiteq.app.ui.components.rise
import com.orbiteq.app.ui.formatPreampAttenuation
import com.orbiteq.app.ui.formatSignedDbWithUnit
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.modeSourceLabel
import com.orbiteq.app.ui.modeTagline
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.sand.LocalSand
import com.orbiteq.app.ui.sand.SandPlace
import com.orbiteq.app.ui.sand.SandWindow
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MACRO_MIN_DB = -6.0f
private const val MACRO_MAX_DB = 8.0f

/** The sound at a glance: the plate, the profile and how strong it is. */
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
    onOpenHeadphoneTest: () -> Unit = {},
    nowPlayingArtwork: Bitmap? = null,
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
) {
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val sand = LocalSand.current
    val settings = uiState.settings
    val hideBypass = bypassOverride?.hideBypassIndicators == true
    val bypassed = if (hideBypass) false else bypassOverride?.bypassed ?: (settings.bypassed || uiState.autoBypassedByRule)
    fun tap() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    fun press() = haptic.performHapticFeedback(HapticFeedbackType.LongPress)

    LazyColumn(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + PageMargin,
            end = contentPadding.calculateEndPadding(layoutDirection) + PageMargin,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
    ) {
        item(key = "scene") {
            SandWindow(SandPlace.PLATE, stringResource(R.string.plate_cd)) {
                HomeHeader(uiState, nowPlayingArtwork, bypassed, hideBypass, telemetryFlow) {
                    press()
                    onTogglePower(!settings.powerEnabled)
                }
            }
        }
        item(key = "profile") {
            ProfileHead(uiState, bypassed, hideBypass, Modifier.rise(0).padding(top = 8.dp)) {
                press()
                onToggleBypass()
            }
        }
        item(key = "notices") {
            Notices(uiState, telemetryFlow, hideBypass) {
                tap()
                onSaveForActiveApp()
            }
        }
        item(key = "modes") {
            ProfilePlates(uiState.activeMode, settings.powerEnabled && !bypassed, {
                tap()
                onSelectMode(it)
            }, Modifier.rise(1).padding(top = 6.dp))
        }
        item(key = "intensity") {
            val label = stringResource(R.string.dial_caption)
            Column(Modifier.rise(2).padding(top = 14.dp)) {
                LabelledValue(label, stringResource(R.string.percent_fmt, settings.intensityPercent))
                AppSlider(
                    value = settings.intensityPercent.toFloat(),
                    onValueChange = { next -> next.roundToInt().let { if (it != settings.intensityPercent) onIntensityChange(it) } },
                    valueRange = 0f..100f,
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        }
        item(key = "bass_and_treble") {
            SectionCard(Modifier.rise(3), contentPadding = PaddingValues(top = 8.dp, bottom = 10.dp)) {
                if (settings.autoProfileEnabled) {
                    AutopilotHands(uiState, telemetryFlow, hideBypass || bypassed)
                } else {
                    MacroDbSlider(stringResource(R.string.macro_sub_impact), settings.bassMacroDb, onValueChange = onBassMacroChange)
                    MacroDbSlider(stringResource(R.string.macro_starlight_air), settings.airMacroDb, onValueChange = onAirMacroChange)
                }
            }
        }
        item(key = "loudness") {
            SectionCard(Modifier.rise(4), contentPadding = PaddingValues(vertical = 4.dp)) {
                SwitchRow(
                    title = stringResource(R.string.toggle_dynamic_loudness),
                    description = stringResource(R.string.toggle_dynamic_loudness_sub),
                    checked = settings.dynamicLoudness,
                    onCheckedChange = onDynamicLoudnessChange,
                )
            }
        }
        item(key = "quick_sounds") {
            QuickSounds(settings, Modifier.rise(5)) {
                press()
                sand?.push(0.7f)
                onApplyQuickPreset(it)
            }
        }
        item(key = "headphone_test") {
            LinkRow(
                title = stringResource(R.string.tools_headphone_test_title),
                hint = stringResource(R.string.home_headphone_test_hint),
                divider = false,
                onClick = {
                    tap()
                    onOpenHeadphoneTest()
                },
            )
        }
    }
}

/** What plays, and power, above the plate. */
@Composable
private fun HomeHeader(
    uiState: OrbitUiState,
    artwork: Bitmap?,
    bypassed: Boolean,
    hideBypass: Boolean,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    onTogglePower: () -> Unit,
) {
    val track = uiState.nowPlaying
    val hasTrack = track.trackTitle.isNotBlank()
    val idle = stringResource(R.string.now_playing_idle_sub)
    val powerDesc = stringResource(R.string.power_toggle_cd)
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(
            title = if (hasTrack) track.trackTitle else stringResource(R.string.app_name),
            subtitle = if (hasTrack) listOf(track.artist, track.appName).filter { it.isNotBlank() }.joinToString(" · ") else idle,
            leading = {
                val cover = artwork?.takeIf { !it.isRecycled } ?: return@PageHeader
                Image(
                    bitmap = remember(cover) { cover.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                )
            },
        ) {
            PowerButton(uiState.settings.powerEnabled, onTogglePower, Modifier.semantics { contentDescription = powerDesc })
        }
        FactLine(uiState, telemetryFlow, bypassed, hideBypass)
    }
}

/** Plain facts about the route; only what is worth knowing right now. */
@Composable
private fun FactLine(uiState: OrbitUiState, telemetryFlow: StateFlow<LiveAudioTelemetry>?, bypassed: Boolean, hideBypass: Boolean) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val powered = uiState.settings.powerEnabled
    val showBypass = powered && bypassed && !hideBypass

    val facts = buildList {
        add(resolveOutputDeviceName(uiState.connectedDevice) to colors.textMuted)
        if (uiState.modeSource != ModeResolutionSource.GLOBAL_DEFAULT) add(modeSourceLabel(uiState.modeSource) to colors.textMuted)
        if (showBypass && !uiState.autoBypassedByRule && uiState.settings.loudnessMatchedBypass && telemetry.bypassMatchGainDb < -0.05f) {
            add(stringResource(R.string.ab_matched_chip_fmt, telemetry.bypassMatchGainDb) to colors.danger)
        }
        if (powered && !bypassed && !hideBypass) {
            val preamp = formatPreampAttenuation(telemetry.preampAttenuationDb, true)
            add("${stringResource(R.string.hud_preamp_label)} $preamp" to colors.textMuted)
            if (uiState.settings.safeDspMode) add(stringResource(R.string.hud_safe_dsp_badge) to colors.primaryAccent)
        }
        if (telemetry.sleepTimerRemainingSec > 0) {
            val left = telemetry.sleepTimerRemainingSec
            val clock = String.format(Locale.US, "%02d:%02d", left / 60, left % 60)
            add(stringResource(R.string.hud_sleep_chip_fmt, clock) to colors.primaryAccent)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        facts.forEach { (text, color) ->
            Text(text, style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize), color = color, maxLines = 1)
        }
    }
}

/** Name of the profile, and the comparison with the untouched sound. */
@Composable
private fun ProfileHead(uiState: OrbitUiState, bypassed: Boolean, hideBypass: Boolean, modifier: Modifier, onToggleBypass: () -> Unit) {
    val colors = LocalOrbitColors.current
    val byRule = !hideBypass && uiState.autoBypassedByRule
    val compare = stringResource(if (byRule) R.string.ab_bypass_auto_cd else R.string.ab_bypass_cd)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                modeDisplayName(uiState.activeMode),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    !uiState.settings.powerEnabled -> stringResource(R.string.qs_tile_sub_off)
                    bypassed -> stringResource(R.string.hud_status_bypassed)
                    else -> modeTagline(uiState.activeMode)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
            )
        }
        SegmentedRow(
            options = listOf(true to stringResource(R.string.ab_original), false to stringResource(R.string.app_name)),
            selectedOption = bypassed,
            // While an app rule keeps the effect off, only choosing a profile brings it back.
            onSelect = { if (it != bypassed && !byRule) onToggleBypass() },
            optionTestTag = { if (it) "ab_original" else "ab_tini" },
            modifier = Modifier.width(158.dp).semantics { contentDescription = compare },
        )
    }
}

@Composable
private fun Notices(uiState: OrbitUiState, telemetryFlow: StateFlow<LiveAudioTelemetry>?, hideBypass: Boolean, onSaveForApp: () -> Unit) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val app = uiState.nowPlaying.appName.ifBlank { uiState.nowPlaying.packageName.orEmpty() }
    val canSave = uiState.modeSource == ModeResolutionSource.MANUAL_OVERRIDE && app.isNotBlank()
    Column(Modifier.fillMaxWidth()) {
        if (uiState.settings.powerEnabled && telemetry.dspControlLost) {
            Column(Modifier.testTag("dsp_control_lost_banner").padding(top = 12.dp)) {
                Text(stringResource(R.string.dsp_control_lost_title), style = MaterialTheme.typography.titleSmall, color = colors.danger)
                Text(stringResource(R.string.dsp_control_lost_desc), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        if (uiState.autoBypassedByRule && !hideBypass) {
            Text(
                stringResource(R.string.studio_auto_bypass_notice),
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
            )
        }
        if (canSave) {
            TonalButton(
                text = "$app · ${stringResource(R.string.save_for_app_chip)}: ${modeDisplayName(uiState.activeMode)}",
                onClick = onSaveForApp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/** Bass and treble belong to the autopilot now: the grooves show what it does and cannot be moved. */
@Composable
private fun AutopilotHands(uiState: OrbitUiState, telemetryFlow: StateFlow<LiveAudioTelemetry>?, hidden: Boolean) {
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val shown = uiState.settings.powerEnabled && !hidden
    DbGauge(stringResource(R.string.macro_sub_impact), if (shown) telemetry.autoBassMacroDb else 0f)
    DbGauge(stringResource(R.string.macro_starlight_air), if (shown) telemetry.autoAirMacroDb else 0f)
    Text(stringResource(R.string.macro_autopilot_note), style = MaterialTheme.typography.bodySmall, color = LocalOrbitColors.current.textSecondary)
}

/** A correction the app makes itself, in words and as sand. */
@Composable
internal fun DbGauge(label: String, db: Float, modifier: Modifier = Modifier) {
    val value = if (db.isFinite()) db else 0f
    Column(modifier.semantics(mergeDescendants = true) {}) {
        LabelledValue(label, formatSignedDbWithUnit(value), Modifier.padding(top = 8.dp), active = abs(value) >= 0.05f)
        SandGauge(value, range = 6f)
    }
}

@Composable
private fun QuickSounds(settings: OrbitSettings, modifier: Modifier, onApplyPreset: (QuickSoundPreset) -> Unit) {
    SectionCard(modifier) {
        SectionLabelText(stringResource(R.string.studio_section_quick_quality))
        QuickSoundPreset.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { QuickSound(it, isQuickSoundActive(it, settings), Modifier.weight(1f).fillMaxHeight()) { onApplyPreset(it) } }
            }
        }
    }
}

@Composable
private fun QuickSound(preset: QuickSoundPreset, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalOrbitColors.current
    val press = remember { MutableInteractionSource() }
    val (title, sub) = when (preset) {
        QuickSoundPreset.HIFI_PURE -> R.string.quick_preset_hifi_title to R.string.quick_preset_hifi_sub
        QuickSoundPreset.BT_CRYSTAL -> R.string.quick_preset_bt_title to R.string.quick_preset_bt_sub
        QuickSoundPreset.DEEP_CLEAN -> R.string.quick_preset_deep_title to R.string.quick_preset_deep_sub
        QuickSoundPreset.NIGHT_VELVET -> R.string.quick_preset_night_title to R.string.quick_preset_night_sub
    }
    Column(
        modifier
            .heightIn(min = 64.dp)
            .pressedSlab(SlabCorner, press)
            .clickable(press, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = if (active) colors.primaryAccent else colors.textPrimary)
        Text(stringResource(sub), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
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
internal fun MacroDbSlider(label: String, valueDb: Float, maxDb: Float = MACRO_MAX_DB, onValueChange: (Float) -> Unit) {
    fun quantize(raw: Float) = ((raw * 2f).roundToInt() / 2f).coerceIn(MACRO_MIN_DB, maxDb)
    val value = quantize(valueDb)
    val valueText = formatSignedDbWithUnit(value)
    LabelledValue(label, valueText, Modifier.padding(top = 8.dp), active = abs(value) > 0.05f)
    AppSlider(
        value = value,
        onValueChange = { raw -> quantize(raw).let { if (it != value) onValueChange(it) } },
        valueRange = MACRO_MIN_DB..maxDb,
        steps = ((maxDb - MACRO_MIN_DB) * 2f).roundToInt() - 1,
        modifier = Modifier.semantics { contentDescription = "$label $valueText" },
    )
}
