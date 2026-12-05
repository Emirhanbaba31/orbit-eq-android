package com.orbiteq.app.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbiteq.app.R
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.components.BlindAbTestDialog
import com.orbiteq.app.ui.components.CosmicBackdrop
import com.orbiteq.app.ui.components.HeadphoneTestDialog
import com.orbiteq.app.ui.components.WhyThisSoundDialog
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.screens.ActivityScreen
import com.orbiteq.app.ui.screens.MixerScreen
import com.orbiteq.app.ui.screens.StudioScreen
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.OrbitTheme
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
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
    val reducedMotion = rememberReducedMotionEnabled()

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        OrbitTheme(themeMode = uiState.settings.themeMode) {
            Box(modifier = Modifier.fillMaxSize()) {
                CosmicBackdrop(
                    activeMode = uiState.activeMode,
                    powerEnabled = uiState.settings.powerEnabled,
                    themeMode = uiState.settings.themeMode,
                    modifier = Modifier.fillMaxSize(),
                )

                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        OrbitBottomNavBar(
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
                        Crossfade(
                            targetState = activeTab,
                            animationSpec = if (reducedMotion) snap() else tween(durationMillis = 170),
                            label = "orbitTabCrossfade",
                        ) { tab ->
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                when (tab) {
                                    OrbitTab.STUDIO -> StudioScreen(
                                        uiState = uiState,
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
                                        onOpenHeadphoneTest = { showQuickHeadphoneTest = true },
                                        onOpenWhyThisSound = { showWhyThisSound = true },
                                        onOpenBlindAbTest = { showBlindAbTest = true },
                                        nowPlayingArtwork = nowPlayingArtwork,
                                    )

                                    OrbitTab.MIXER -> MixerScreen(
                                        uiState = uiState,
                                        contentPadding = screenContentPadding,
                                        onBandTrimChange = viewModel::setBandTrim,
                                        onResetTrims = viewModel::resetManualTrims,
                                        onMbcModeChange = viewModel::setMbcMode,
                                        onSubsonicFilterChange = viewModel::setSubsonicFilterEnabled,
                                        onTrueHeadroomChange = viewModel::setTrueHeadroomMode,
                                        onSafeDspModeChange = viewModel::setSafeDspMode,
                                        onManualPreampChange = viewModel::setManualPreampDb,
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
                                    )

                                    OrbitTab.ACTIVITY -> ActivityScreen(
                                        uiState = uiState,
                                        permissionState = permissionState,
                                        contentPadding = screenContentPadding,
                                        onHeadphoneProfileChange = viewModel::setHeadphoneProfile,
                                        onDismissQ30Tip = viewModel::dismissQ30Tip,
                                        onSessionModeChange = viewModel::setSessionMode,
                                        onSetAppRule = viewModel::setAppRule,
                                        onRemoveAppRule = viewModel::removeAppRule,
                                        onTogglePinTrack = viewModel::togglePinTrack,
                                        onThemeModeChange = viewModel::setThemeMode,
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

                if (showQuickHeadphoneTest) {
                    HeadphoneTestDialog(
                        onTrimBand = viewModel::nudgeBandTrim,
                        onDismiss = { showQuickHeadphoneTest = false },
                    )
                }

                if (showBlindAbTest) {
                    BlindAbTestDialog(
                        initialBypassed = uiState.settings.bypassed,
                        bypassMatchGainDb = uiState.telemetry.bypassMatchGainDb,
                        onSetBypassed = viewModel::setBypassed,
                        onDismiss = { showBlindAbTest = false },
                    )
                }

                if (showWhyThisSound) {
                    WhyThisSoundDialog(
                        uiState = uiState,
                        onDismiss = { showWhyThisSound = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun OrbitBottomNavBar(
    activeTab: OrbitTab,
    onSelectTab: (OrbitTab) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val navItems = listOf(
        Triple(OrbitTab.STUDIO, OrbitIcons.WaveStudio, stringResource(R.string.nav_studio)),
        Triple(OrbitTab.MIXER, OrbitIcons.MixerSliders, stringResource(R.string.nav_mixer)),
        Triple(OrbitTab.ACTIVITY, OrbitIcons.ActivityOrbit, stringResource(R.string.nav_activity)),
    )
    val dockShape = RoundedCornerShape(28.dp)
    val dockBorderBrush = remember(colors.borderSpecular, colors.borderHairline) {
        Brush.verticalGradient(
            colors = listOf(
                colors.borderSpecular,
                colors.borderHairline.copy(alpha = 0.55f),
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = dockShape,
            color = colors.surfaceElevated.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, dockBorderBrush),
            shadowElevation = 12.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navItems.forEach { (tab, icon, label) ->
                    val selected = tab == activeTab
                    val targetContainer = when {
                        !selected -> Color.Transparent
                        colors.themeMode == OrbitThemeMode.LUNAR_MONOCHROME -> colors.textPrimary.copy(alpha = 0.14f)
                        else -> colors.primaryAccent.copy(alpha = 0.20f)
                    }
                    val targetBorder = when {
                        !selected -> Color.Transparent
                        colors.themeMode == OrbitThemeMode.LUNAR_MONOCHROME -> colors.borderActive.copy(alpha = 0.7f)
                        else -> colors.borderActive.copy(alpha = 0.65f)
                    }
                    val targetContent = if (selected) {
                        if (colors.themeMode == OrbitThemeMode.LUNAR_MONOCHROME) {
                            colors.textPrimary
                        } else {
                            colors.ionAccent
                        }
                    } else {
                        colors.textSecondary
                    }
                    val animSpec = if (reducedMotion) snap<Color>() else tween(durationMillis = 180)
                    val containerColor by animateColorAsState(targetContainer, animSpec, label = "dockBg")
                    val borderColor by animateColorAsState(targetBorder, animSpec, label = "dockBorder")
                    val contentColor by animateColorAsState(targetContent, animSpec, label = "dockFg")

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(containerColor)
                            .border(1.dp, borderColor, RoundedCornerShape(22.dp))
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = {
                                    if (!selected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectTab(tab)
                                    }
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.textPrimary else colors.textSecondary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .width(if (selected) 14.dp else 0.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) contentColor else Color.Transparent),
                            )
                        }
                    }
                }
            }
        }
    }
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
internal fun OrbitGlassCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalOrbitColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = remember(highlighted, colors.borderActive, colors.borderSpecular, colors.borderHairline) {
        if (highlighted) {
            Brush.verticalGradient(
                colors = listOf(
                    colors.borderActive,
                    colors.borderHairline.copy(alpha = 0.65f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    colors.borderSpecular,
                    colors.borderHairline.copy(alpha = 0.45f),
                ),
            )
        }
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp),
        shape = shape,
        color = colors.surfaceElevated.copy(alpha = colors.cardGlassAlpha),
        border = BorderStroke(width = 1.dp, brush = borderBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
internal fun SectionLabelText(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val colors = LocalOrbitColors.current
    Text(
        text = text,
        modifier = modifier,
        style = SpaceMonoTabularStyle.copy(
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = colors.textMuted,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun OrbitStatusChip(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (filled) accentColor else accentColor.copy(alpha = 0.14f),
            )
            .border(
                width = 1.dp,
                color = if (filled) accentColor else accentColor.copy(alpha = 0.45f),
                shape = RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = SpaceMonoTabularStyle.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (filled) colors.onPrimaryAccent else colors.textPrimary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
    if (!db.isFinite() || abs(db) < 0.05f) return "0.0 dB"
    return String.format(Locale.US, "%+.1f dB", db)
}

internal fun formatPreampAttenuation(preampDb: Float, isActive: Boolean): String {
    val cut = abs(if (preampDb.isFinite()) preampDb else 0f)
    return if (isActive && cut >= 0.05f) {
        String.format(Locale.US, "-%.1f dB", cut)
    } else {
        "0.0 dB"
    }
}
