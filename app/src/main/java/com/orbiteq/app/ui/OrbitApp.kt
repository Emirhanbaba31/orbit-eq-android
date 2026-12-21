package com.orbiteq.app.ui

import com.orbiteq.app.ui.components.rememberLiveAccent
import com.orbiteq.app.ui.components.SceneView
import com.orbiteq.app.ui.components.SceneHost
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloatAsState
import com.orbiteq.app.ui.theme.ColorChoice
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbiteq.app.R
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.PleasureMode
import kotlinx.coroutines.flow.StateFlow
import com.orbiteq.app.ui.components.BlindAbTestDialog
import com.orbiteq.app.ui.components.TasteTestDialog
import com.orbiteq.app.ui.components.HeadphoneTestDialog
import com.orbiteq.app.ui.components.WhyThisSoundDialog
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.screens.ActivityScreen
import com.orbiteq.app.ui.screens.MixerScreen
import com.orbiteq.app.ui.screens.StudioScreen
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.OrbitTheme
import java.util.Locale
import kotlin.math.abs

enum class OrbitTab {
    STUDIO,
    MIXER,
    ACTIVITY,
}

internal val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun OrbitApp(
    viewModel: OrbitViewModel,
    onTogglePower: (Boolean) -> Unit,
    onRequestRecordAudio: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onPickAutoEqFile: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onShareDiagnostics: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bypassOverride by viewModel.bypassOverride.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val nowPlayingArtwork by viewModel.nowPlayingArtwork.collectAsStateWithLifecycle()
    val statusBannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    val onlineAutoEqEntries by viewModel.onlineAutoEqEntries.collectAsStateWithLifecycle()
    val isRefreshingOnlineIndex by viewModel.isRefreshingOnlineIndex.collectAsStateWithLifecycle()
    val isDownloadingOnlineProfile by viewModel.isDownloadingOnlineProfile.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(OrbitTab.STUDIO) }
    var showQuickHeadphoneTest by rememberSaveable { mutableStateOf(false) }
    var showBlindAbTest by rememberSaveable { mutableStateOf(false) }
    var showWhyThisSound by rememberSaveable { mutableStateOf(false) }
    var showTasteTest by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotionEnabled()

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        OrbitTheme(
            colorChoice = ColorChoice(uiState.settings.colorMode, Color(uiState.settings.effectiveAccentColor)),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    containerColor = LocalOrbitColors.current.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        AppNavBar(
                            activeTab = activeTab,
                            onSelectTab = { activeTab = it },
                        )
                    },
                ) { innerPadding ->
                    val screenContentPadding = rememberOrbitContentPadding(
                        bottomBarPadding = innerPadding.calculateBottomPadding(),
                    )
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        SceneHost(
                            view = when (activeTab) {
                                OrbitTab.STUDIO -> SceneView.HOME
                                OrbitTab.MIXER -> SceneView.EQUALIZER
                                OrbitTab.ACTIVITY -> SceneView.SETTINGS
                            },
                            uiState = uiState,
                            telemetryFlow = viewModel.telemetry,
                            bypassOverride = bypassOverride,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            val pages = rememberSaveableStateHolder()
                            AnimatedContent(
                                targetState = activeTab,
                                // The camera does the travelling; the pages only fade.
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        fadeIn(tween(300, delayMillis = 110)) togetherWith fadeOut(tween(130))
                                    }
                                },
                                label = "tabs",
                            ) { tab ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                    pages.SaveableStateProvider(tab) {
                                        when (tab) {
                                    OrbitTab.STUDIO -> StudioScreen(
                                        uiState = uiState,
                                        telemetryFlow = viewModel.telemetry,
                                        bypassOverride = bypassOverride,
                                        contentPadding = screenContentPadding,
                                        onTogglePower = onTogglePower,
                                        onToggleBypass = { viewModel.setBypassed(!uiState.settings.bypassed) },
                                        onSelectMode = viewModel::selectMode,
                                        onSaveForActiveApp = viewModel::saveCurrentModeForActiveApp,
                                        onIntensityChange = viewModel::setIntensityPercent,
                                        onBassMacroChange = viewModel::setBassMacroDb,
                                        onAirMacroChange = viewModel::setAirMacroDb,
                                        onDynamicLoudnessChange = viewModel::setDynamicLoudness,
                                        onApplyQuickPreset = viewModel::applyQuickSoundPreset,
                                        onAutoProfileChange = viewModel::setAutoProfileEnabled,
                                        onAutopilotTasteChange = viewModel::setAutopilotTaste,
                                        onPersonalTasteChange = viewModel::setPersonalTaste,
                                        onSongDynamicsChange = viewModel::setSongDynamicsEnabled,
                                        onOpenTasteTest = { showTasteTest = true },
                                        onOpenHeadphoneTest = { showQuickHeadphoneTest = true },
                                        onOpenWhyThisSound = { showWhyThisSound = true },
                                        onOpenBlindAbTest = { showBlindAbTest = true },
                                        nowPlayingArtwork = nowPlayingArtwork,
                                    )

                                    OrbitTab.MIXER -> MixerScreen(
                                        uiState = uiState,
                                        telemetryFlow = viewModel.telemetry,
                                        bypassOverride = bypassOverride,
                                        contentPadding = screenContentPadding,
                                        onBandTrimChange = viewModel::setBandTrim,
                                        onResetTrims = viewModel::resetManualTrims,
                                        onMbcModeChange = viewModel::setMbcMode,
                                        onSubsonicFilterChange = viewModel::setSubsonicFilterEnabled,
                                        onTrueHeadroomChange = viewModel::setTrueHeadroomMode,
                                        onSafeDspModeChange = viewModel::setSafeDspMode,
                                        onManualPreampChange = viewModel::setManualPreampDb,
                                        onReportCrackle = viewModel::reportCrackle,
                                        onToneTiltChange = viewModel::setToneTiltDbPerOct,
                                        onVocalClarityChange = viewModel::setVocalClarityDb,
                                        onNightModeChange = viewModel::setNightModeEnabled,
                                        onDeEsserModeChange = viewModel::setDeEsserMode,
                                        onLoudnessMatchedBypassChange = viewModel::setLoudnessMatchedBypass,
                                        onChannelBalanceChange = viewModel::setChannelBalance,
                                        onResponseSpeedChange = viewModel::setResponseSpeed,
                                        onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
                                        onNudgeBandTrim = viewModel::nudgeBandTrim,
                                        onBtCodecModeChange = viewModel::setBtCodecMode,
                                        onUserPeqEnabledChange = viewModel::setUserPeqEnabled,
                                        onUserParametricBandsChange = viewModel::setUserParametricBands,
                                        onEarCalibrationEnabledChange = viewModel::setEarCalibrationEnabled,
                                        onSaveEarCalibration = viewModel::saveEarCalibration,
                                        onClearEarCalibration = viewModel::clearEarCalibration,
                                        onSavePreset = viewModel::saveCustomPreset,
                                        onApplyPreset = viewModel::applyCustomPreset,
                                        onDeletePreset = viewModel::deleteCustomPreset,
                                        onApplyProtectionLevel = viewModel::applyProtectionLevel,
                                        onOpenBlindAbTest = { showBlindAbTest = true },
                                        onEnterCalibrationBypass = viewModel::enterEarCalibrationBypass,
                                        onExitCalibrationBypass = viewModel::exitEarCalibrationBypass,
                                    )

                                    OrbitTab.ACTIVITY -> ActivityScreen(
                                        uiState = uiState,
                                        telemetryFlow = viewModel.telemetry,
                                        bypassOverride = bypassOverride,
                                        permissionState = permissionState,
                                        contentPadding = screenContentPadding,
                                        onHeadphoneProfileChange = viewModel::setHeadphoneProfile,
                                        onDismissQ30Tip = viewModel::dismissQ30Tip,
                                        onSessionModeChange = viewModel::setSessionMode,
                                        onSetAppRule = viewModel::setAppRule,
                                        onRemoveAppRule = viewModel::removeAppRule,
                                        onTogglePinTrack = viewModel::togglePinTrack,
                                        onColorsChange = viewModel::setColors,
                                        onRequestRecordAudio = onRequestRecordAudio,
                                        onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                                        onRequestPostNotifications = onRequestPostNotifications,
                                        onRequestBatteryOptimizationExemption = onRequestBatteryOptimizationExemption,
                                        statusBannerMessage = statusBannerMessage,
                                        onDismissStatusBanner = viewModel::clearStatusBanner,
                                        onPostStatusBanner = viewModel::postStatusBanner,
                                        onSelectCustomHeadphoneProfile = viewModel::selectCustomHeadphoneProfile,
                                        onDeleteCustomHeadphoneProfile = viewModel::deleteCustomHeadphoneProfile,
                                        onImportCatalogHeadphone = viewModel::importCatalogHeadphone,
                                        onImportAutoEqText = viewModel::importAutoEqText,
                                        onPickAutoEqFile = onPickAutoEqFile,
                                        onExportBackupJson = onExportBackupJson,
                                        onImportBackupJson = onImportBackupJson,
                                        onCopyDiagnostics = onCopyDiagnostics,
                                        onShareDiagnostics = onShareDiagnostics,
                                        onSaveCurrentDeviceBundle = viewModel::saveCurrentDeviceDspBundle,
                                        onClearCurrentDeviceBundle = viewModel::clearCurrentDeviceDspBundle,
                                        onlineAutoEqEntries = onlineAutoEqEntries,
                                        isRefreshingOnlineIndex = isRefreshingOnlineIndex,
                                        isDownloadingOnlineProfile = isDownloadingOnlineProfile,
                                        onRefreshOnlineAutoEqIndex = viewModel::refreshOnlineAutoEqIndex,
                                        onImportOnlineAutoEqEntry = viewModel::importOnlineAutoEqEntry,
                                    )
                                }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showQuickHeadphoneTest) {
                    HeadphoneTestDialog(
                        onTrimBand = viewModel::nudgeBandTrim,
                        onDismiss = { showQuickHeadphoneTest = false },
                    )
                }

                if (showBlindAbTest) {
                    BlindAbTestDialog(
                        initialBypassed = uiState.settings.bypassed,
                        onSetBlindBypass = viewModel::setBlindAbBypass,
                        onClearBlindBypass = viewModel::clearBlindAbBypass,
                        onDismiss = { showBlindAbTest = false },
                    )
                }

                if (showTasteTest) {
                    // Heard, not reported by the player: that needs a permission the user may not have given.
                    val telemetry = viewModel.telemetry.collectAsStateWithLifecycle()
                    val musicPlaying by remember { derivedStateOf { telemetry.value.spectrumBins36.max() > 0.05f } }
                    TasteTestDialog(
                        obstacle = when {
                            !uiState.settings.powerEnabled -> R.string.taste_test_needs_power
                            uiState.connectedDevice.isSpeaker -> R.string.taste_test_needs_headphones
                            uiState.autoBypassedByRule -> R.string.taste_test_app_excluded
                            !musicPlaying -> R.string.taste_test_needs_music
                            else -> null
                        },
                        onProbe = viewModel::setTasteProbe,
                        onSave = {
                            viewModel.setPersonalTaste(it)
                            showTasteTest = false
                        },
                        onDismiss = { showTasteTest = false },
                    )
                }

                if (showWhyThisSound) {
                    WhyThisSoundDialog(
                        uiState = uiState,
                        telemetryFlow = viewModel.telemetry,
                        onDismiss = { showWhyThisSound = false },
                    )
                }
            }
        }
    }
}


@Composable
internal fun AppNavBar(activeTab: OrbitTab, onSelectTab: (OrbitTab) -> Unit) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val tabs = listOf(
        Triple(OrbitTab.STUDIO, OrbitIcons.Landscape, stringResource(R.string.nav_studio)),
        Triple(OrbitTab.MIXER, OrbitIcons.MixerSliders, stringResource(R.string.nav_mixer)),
        Triple(OrbitTab.ACTIVITY, OrbitIcons.Settings, stringResource(R.string.nav_activity)),
    )
    val accent = rememberLiveAccent()
    val live = LocalLiveColor.current
    val choice = LocalColorChoice.current
    val reducedMotion = LocalReducedMotion.current
    val place by animateFloatAsState(
        targetValue = activeTab.ordinal.toFloat(),
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.86f, stiffness = 260f),
        label = "nav",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(live.ground(live.preview ?: choice))
                drawLine(colors.borderHairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
            }
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .drawBehind {
                val centre = size.width / tabs.size * (place + 0.5f)
                val half = 17.dp.toPx()
                drawLine(accent(), Offset(centre - half, 0f), Offset(centre + half, 0f), 2.dp.toPx())
            }
            .height(66.dp)
            .selectableGroup(),
    ) {
        tabs.forEach { (tab, icon, label) ->
            val selected = tab == activeTab
            val ink by animateColorAsState(if (selected) colors.textPrimary else colors.textMuted, label = "nav ink")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab)
                            }
                        },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = ink)
                Text(label, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(vertical = 6.dp),
        style = MaterialTheme.typography.headlineLarge,
        color = LocalOrbitColors.current.textPrimary,
    )
}

@Composable
internal fun SectionLabelText(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        color = LocalOrbitColors.current.textPrimary,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A live fact in its own colour; deliberately not a pill. */
@Composable
internal fun OrbitStatusChip(text: String, accentColor: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun rememberOrbitContentPadding(bottomBarPadding: Dp): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    val horizontalInsets = WindowInsets.safeDrawing
        .only(WindowInsetsSides.Horizontal)
        .asPaddingValues()
    return PaddingValues(
        start = horizontalInsets.calculateStartPadding(layoutDirection),
        end = horizontalInsets.calculateEndPadding(layoutDirection),
        top = topInsets.calculateTopPadding() + 12.dp,
        bottom = bottomBarPadding + 20.dp,
    )
}

@Composable
private fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) {
        mutableStateOf(readAnimatorScaleZero(context))
    }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readAnimatorScaleZero(context)
            }
        }
        try {
            resolver.registerContentObserver(uri, false, observer)
        } catch (_: SecurityException) {
            // Keep initial read value if global settings observer is restricted.
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: IllegalStateException) {
                // Ignore if already unregistered.
            }
        }
    }

    return reduced
}

private fun readAnimatorScaleZero(context: Context): Boolean {
    return try {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f,
        )
        scale <= 0f
    } catch (_: SecurityException) {
        false
    }
}




@Composable
internal fun modeDisplayName(mode: PleasureMode): String = when (mode) {
    PleasureMode.NOVA -> stringResource(R.string.mode_nova_name)
    PleasureMode.GRAVITY -> stringResource(R.string.mode_gravity_name)
    PleasureMode.HORIZON -> stringResource(R.string.mode_horizon_name)
    PleasureMode.ECLIPSE -> stringResource(R.string.mode_eclipse_name)
    PleasureMode.COMMS -> stringResource(R.string.mode_comms_name)
}

@Composable
internal fun modeTagline(mode: PleasureMode): String = when (mode) {
    PleasureMode.NOVA -> stringResource(R.string.mode_nova_tagline)
    PleasureMode.GRAVITY -> stringResource(R.string.mode_gravity_tagline)
    PleasureMode.HORIZON -> stringResource(R.string.mode_horizon_tagline)
    PleasureMode.ECLIPSE -> stringResource(R.string.mode_eclipse_tagline)
    PleasureMode.COMMS -> stringResource(R.string.mode_comms_tagline)
}

@Composable
internal fun modeSourceLabel(source: ModeResolutionSource): String = when (source) {
    ModeResolutionSource.MANUAL_OVERRIDE -> stringResource(R.string.mode_source_manual)
    ModeResolutionSource.PINNED_TRACK -> stringResource(R.string.mode_source_pinned)
    ModeResolutionSource.AUTO_DETECTED -> stringResource(R.string.mode_source_auto_detected)
    ModeResolutionSource.APP_RULE -> stringResource(R.string.mode_source_app)
    ModeResolutionSource.DEVICE_DEFAULT -> stringResource(R.string.mode_source_device)
    ModeResolutionSource.GLOBAL_DEFAULT -> stringResource(R.string.mode_source_global)
}

@Composable
internal fun localizedSpectralTag(rawTag: String): String = when (rawTag.trim()) {
    "Sub-Heavy" -> stringResource(R.string.spectral_sub_heavy)
    "Wide Stage" -> stringResource(R.string.spectral_wide_stage)
    "Vocal" -> stringResource(R.string.spectral_vocal)
    "Warm" -> stringResource(R.string.spectral_warm)
    else -> stringResource(R.string.spectral_balanced)
}

@Composable
internal fun resolveOutputDeviceName(device: ConnectedOutputDevice): String {
    if (device.name.isNotBlank()) return device.name
    return when {
        device.isBluetooth -> stringResource(R.string.device_bluetooth_default)
        device.isSpeaker -> stringResource(R.string.device_speaker_default)
        else -> stringResource(R.string.device_wired_default)
    }
}

internal fun outputDeviceIcon(device: ConnectedOutputDevice): ImageVector = when {
    device.isBluetooth -> OrbitIcons.Bluetooth
    device.isSpeaker -> OrbitIcons.Speaker
    else -> OrbitIcons.Headphones
}

internal fun formatSignedDbWithUnit(db: Float): String {
    if (!db.isFinite() || abs(db) < 0.05f) return String.format(Locale.getDefault(), "%.1f dB", 0f)
    return String.format(Locale.getDefault(), "%+.1f dB", db)
}

@Composable
internal fun collectTelemetryOrFallback(
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    fallback: LiveAudioTelemetry,
): LiveAudioTelemetry {
    return if (telemetryFlow != null) {
        val value by telemetryFlow.collectAsStateWithLifecycle()
        value
    } else {
        fallback
    }
}

internal fun formatPreampAttenuation(preampDb: Float, isActive: Boolean): String {
    val cut = abs(if (preampDb.isFinite()) preampDb else 0f)
    return if (isActive && cut >= 0.05f) {
        String.format(Locale.getDefault(), "-%.1f dB", cut)
    } else {
        String.format(Locale.getDefault(), "%.1f dB", 0f)
    }
}
