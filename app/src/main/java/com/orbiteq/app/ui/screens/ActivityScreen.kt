package com.orbiteq.app.ui.screens

import com.orbiteq.app.ui.components.rise
import com.orbiteq.app.ui.sand.SandPlace
import com.orbiteq.app.ui.sand.SandWindow
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.components.FoldSection
import com.orbiteq.app.model.ColorMode
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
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
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.AutoEqParseResult
import com.orbiteq.app.dsp.AutoEqParser
import com.orbiteq.app.dsp.CatalogHeadphoneEntry
import com.orbiteq.app.dsp.OnlineAutoEqEntry
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.DspBackend
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.ui.OrbitPermissionState
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.PageHeader
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.ReadoutPair
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/** Place of the headphones in the list below. */
private const val HEADPHONE_ITEM = 2

/** The headphones, the colour of the sand, and everything that is set once. */
@Composable
fun ActivityScreen(
    uiState: OrbitUiState,
    permissionState: OrbitPermissionState,
    contentPadding: PaddingValues,
    onHeadphoneProfileChange: (HeadphoneProfile) -> Unit,
    onDismissQ30Tip: () -> Unit,
    onSessionModeChange: (SessionAttachmentMode) -> Unit,
    onSetAppRule: (AppRule) -> Unit,
    onRemoveAppRule: (String) -> Unit,
    onTogglePinTrack: (String, String, PleasureMode) -> Unit,
    onColorsChange: (ColorMode, Int) -> Unit = { _, _ -> },
    onRequestRecordAudio: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    statusBannerMessage: String? = null,
    onDismissStatusBanner: () -> Unit = {},
    onPostStatusBanner: (String) -> Unit = {},
    onSelectCustomHeadphoneProfile: (String) -> Unit = {},
    onDeleteCustomHeadphoneProfile: (String) -> Unit = {},
    onImportCatalogHeadphone: (CatalogHeadphoneEntry) -> Unit = {},
    onImportAutoEqText: (String, String) -> AutoEqParseResult = { _, text -> AutoEqParser.parse(text) },
    onPickAutoEqFile: () -> Unit = {},
    onExportBackupJson: () -> Unit = {},
    onImportBackupJson: () -> Unit = {},
    onCopyDiagnostics: () -> Unit = {},
    onShareDiagnostics: () -> Unit = {},
    onSaveCurrentDeviceBundle: () -> Unit = {},
    onClearCurrentDeviceBundle: () -> Unit = {},
    onlineAutoEqEntries: List<OnlineAutoEqEntry> = emptyList(),
    isRefreshingOnlineIndex: Boolean = false,
    isDownloadingOnlineProfile: Boolean = false,
    onRefreshOnlineAutoEqIndex: () -> Unit = {},
    onImportOnlineAutoEqEntry: (OnlineAutoEqEntry, (Boolean) -> Unit) -> Unit = { _, _ -> },
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    var editingRulePkg by rememberSaveable { mutableStateOf<String?>(null) }
    var showAutoEqImportDialog by rememberSaveable { mutableStateOf(false) }
    var headphonesOpen by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val sortedRules = remember(uiState.settings.appRules, uiState.nowPlaying.packageName) {
        val activePkg = uiState.nowPlaying.packageName?.trim()?.lowercase(Locale.ROOT)
        uiState.settings.appRules.values.sortedWith(
            compareByDescending<AppRule> { it.packageName.lowercase(Locale.ROOT) == activePkg }
                .thenBy { it.displayName.lowercase(Locale.ROOT) },
        )
    }

    val currentNowPlayingKey = remember(uiState.nowPlaying.packageName, uiState.nowPlaying.trackTitle) {
        val pkg = uiState.nowPlaying.packageName?.trim().orEmpty()
        val title = uiState.nowPlaying.trackTitle.trim()
        if (pkg.isNotEmpty() && title.isNotEmpty()) AppRuleResolver.trackKey(pkg, title) else null
    }

    val historyByTrackKey = remember(uiState.recentActivity) {
        uiState.recentActivity.associateBy { AppRuleResolver.trackKey(it.packageName, it.trackTitle) }
    }

    val startPad = contentPadding.calculateStartPadding(layoutDirection) + PageMargin
    val endPad = contentPadding.calculateEndPadding(layoutDirection) + PageMargin
    val topPad = contentPadding.calculateTopPadding()
    val bottomPad = contentPadding.calculateBottomPadding()
    val hasBanner = !statusBannerMessage.isNullOrBlank()
    var lastBannerMessage by rememberSaveable { mutableStateOf("") }
    if (!statusBannerMessage.isNullOrBlank()) {
        lastBannerMessage = statusBannerMessage
    }

    Column(
        modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxSize(),
    ) {
        AnimatedVisibility(visible = hasBanner) {
            if (lastBannerMessage.isNotBlank()) {
                StatusFeedbackBanner(
                    message = lastBannerMessage,
                    onDismiss = onDismissStatusBanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = startPad,
                            end = endPad,
                            top = topPad,
                            bottom = 10.dp,
                        ),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("activity_list"),
            state = list,
            contentPadding = PaddingValues(
                start = startPad,
                end = endPad,
                top = if (hasBanner) 2.dp else topPad,
                bottom = bottomPad,
            ),
        ) {
            item(key = "scene") {
                SandWindow(SandPlace.HEADPHONES, stringResource(R.string.headphones_cd)) {
                    PageHeader(
                        title = resolveOutputDeviceName(uiState.connectedDevice),
                        subtitle = listOf(outputKind(uiState.connectedDevice), headphoneProfileName(uiState)).joinToString(" · "),
                        modifier = Modifier.padding(horizontal = PageMargin),
                    ) {
                        TonalButton(
                            text = stringResource(R.string.headphone_change_btn),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                headphonesOpen = true
                                scope.launch { list.animateScrollToItem(HEADPHONE_ITEM) }
                            },
                        )
                    }
                }
            }

            item(key = "colors") {
                ColorSection(
                    modifier = Modifier.rise(0),
                    mode = uiState.settings.colorMode,
                    accentColor = uiState.settings.effectiveAccentColor,
                    onColorsChange = { mode, color ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onColorsChange(mode, color)
                    },
                )
            }

            item(key = "q30_headphone_compensation") {
                HeadphoneCompensationCard(
                    uiState = uiState,
                    modifier = Modifier.rise(1),
                    open = headphonesOpen,
                    onOpenChange = { headphonesOpen = it },
                    onSelectProfile = { profile ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHeadphoneProfileChange(profile)
                    },
                    onSelectCustomProfile = { profileId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectCustomHeadphoneProfile(profileId)
                    },
                    onDeleteCustomProfile = { profileId ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDeleteCustomHeadphoneProfile(profileId)
                    },
                    onOpenAutoEqImport = { showAutoEqImportDialog = true },
                    onDismissQ30Tip = onDismissQ30Tip,
                    onSaveCurrentDeviceBundle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSaveCurrentDeviceBundle()
                    },
                    onClearCurrentDeviceBundle = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClearCurrentDeviceBundle()
                    },
                )
            }

            item(key = "live_engine_telemetry") {
                LiveEngineTelemetryCard(
                    uiState = uiState,
                    telemetryFlow = telemetryFlow,
                    bypassOverride = bypassOverride,
                    onSessionModeChange = { mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSessionModeChange(mode)
                    },
                )
            }

            item(key = "guided_permissions") {
                GuidedSetupCard(
                    permissionState = permissionState,
                    onRequestRecordAudio = onRequestRecordAudio,
                    onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                    onRequestPostNotifications = onRequestPostNotifications,
                    onRequestBatteryOptimizationExemption = onRequestBatteryOptimizationExemption,
                )
            }

            item(key = "app_rules") {
                AppSmartRulesCard(
                    uiState = uiState,
                    rules = sortedRules,
                    onAddActiveAppRule = { pkg, appName ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSetAppRule(
                            AppRule(
                                packageName = pkg,
                                displayName = appName,
                                action = AppRuleAction.USE_MODE,
                                mode = uiState.activeMode,
                            ),
                        )
                    },
                    onEditRule = { rule -> editingRulePkg = rule.packageName },
                )
            }

            if (uiState.settings.pinnedTracks.isNotEmpty()) {
                item(key = "pinned_tracks") {
                    PinnedTracksCard(
                        pinnedTracks = uiState.settings.pinnedTracks,
                        historyByTrackKey = historyByTrackKey,
                        appRules = uiState.settings.appRules,
                        onUnpin = { pkg, title, mode ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePinTrack(pkg, title, mode)
                        },
                    )
                }
            }

            item(key = "recent_activity") {
                FoldSection(
                    title = stringResource(R.string.activity_recent_title),
                    summary = uiState.recentActivity.firstOrNull()?.trackTitle.orEmpty(),
                    testTag = "fold_recent",
                ) {
                    if (uiState.recentActivity.isEmpty()) {
                        Text(
                            text = stringResource(R.string.activity_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalOrbitColors.current.textSecondary,
                        )
                    }
                    uiState.recentActivity.forEach { entry ->
                        val trackKey = AppRuleResolver.trackKey(entry.packageName, entry.trackTitle)
                        val pinnedMode = uiState.settings.pinnedTracks[trackKey]
                        val pinTargetMode = if (trackKey == currentNowPlayingKey) uiState.activeMode else entry.modeUsed
                        RecentActivityRowCard(
                            entry = entry,
                            pinnedMode = pinnedMode,
                            isPinned = pinnedMode != null,
                            onTogglePin = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePinTrack(entry.packageName, entry.trackTitle, pinnedMode ?: pinTargetMode)
                            },
                        )
                    }
                }
            }

            item(key = "backup_diagnostics_card") {
                BackupDiagnosticsCard(
                    onExportBackupJson = onExportBackupJson,
                    onImportBackupJson = onImportBackupJson,
                    onCopyDiagnostics = onCopyDiagnostics,
                    onShareDiagnostics = onShareDiagnostics,
                )
            }
        }
    }

    if (showAutoEqImportDialog) {
        AutoEqImportDialog(
            onDismiss = { showAutoEqImportDialog = false },
            onSelectCatalogEntry = { entry ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onImportCatalogHeadphone(entry)
                onPostStatusBanner(context.getString(R.string.autoeq_catalog_selected_fmt, entry.name))
                showAutoEqImportDialog = false
            },
            onPickFile = {
                showAutoEqImportDialog = false
                onPickAutoEqFile()
            },
            onImportPastedText = { name, rawText ->
                val result = onImportAutoEqText(name, rawText)
                if (result is AutoEqParseResult.Success) {
                    onPostStatusBanner(context.getString(R.string.autoeq_import_success_fmt, name))
                    showAutoEqImportDialog = false
                }
                result
            },
            onlineAutoEqEntries = onlineAutoEqEntries,
            isRefreshingOnlineIndex = isRefreshingOnlineIndex,
            isDownloadingOnlineProfile = isDownloadingOnlineProfile,
            onRefreshOnlineAutoEqIndex = onRefreshOnlineAutoEqIndex,
            onImportOnlineAutoEqEntry = { entry, onComplete ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onImportOnlineAutoEqEntry(entry, onComplete)
            },
        )
    }

    val editingRule = editingRulePkg?.let { pkg ->
        uiState.settings.appRules[pkg]
            ?: sortedRules.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
    }
    editingRule?.let { rule ->
        AppRuleEditorDialog(
            rule = rule,
            onDismiss = { editingRulePkg = null },
            onSelectMode = { mode ->
                onSetAppRule(rule.copy(action = AppRuleAction.USE_MODE, mode = mode))
                editingRulePkg = null
            },
            onSelectBypass = {
                onSetAppRule(rule.copy(action = AppRuleAction.BYPASS))
                editingRulePkg = null
            },
            onRemoveRule = {
                onRemoveAppRule(rule.packageName)
                editingRulePkg = null
            },
        )
    }
}

@Composable
private fun outputKind(device: ConnectedOutputDevice): String = stringResource(
    if (device.isBluetooth) R.string.output_bluetooth else if (device.isSpeaker) R.string.output_speaker else R.string.output_wired,
)

@Composable
private fun StatusFeedbackBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOrbitColors.current
    val dismissCd = stringResource(R.string.banner_dismiss_cd)

    SectionCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = dismissCd },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = OrbitIcons.Close,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveEngineTelemetryCard(
    uiState: OrbitUiState,
    onSessionModeChange: (SessionAttachmentMode) -> Unit,
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
    bypassOverride: EphemeralBypassOverride? = null,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val hideBypassIndicators = bypassOverride?.hideBypassIndicators == true
    val effectiveBypass = if (hideBypassIndicators) {
        false
    } else {
        bypassOverride?.bypassed ?: (uiState.settings.bypassed || uiState.autoBypassedByRule)
    }
    val effectiveStatus = when {
        !uiState.settings.powerEnabled -> EngineStatus.IDLE
        // In a blind test both sides have to read the same.
        hideBypassIndicators -> if (telemetry.engineStatus == EngineStatus.IDLE) EngineStatus.IDLE else EngineStatus.PROFILE_FALLBACK
        effectiveBypass -> EngineStatus.BYPASSED
        else -> telemetry.engineStatus
    }

    val statusText = when (effectiveStatus) {
        EngineStatus.AUTO_FFT_LOCKED -> stringResource(R.string.hud_status_fft_locked)
        EngineStatus.PROFILE_FALLBACK -> stringResource(R.string.hud_status_profile_fallback)
        EngineStatus.BYPASSED -> stringResource(R.string.hud_status_bypassed)
        EngineStatus.IDLE -> stringResource(R.string.hud_status_idle)
    }

    val sessionLabel = if (telemetry.activeSessionId == 0) {
        stringResource(R.string.telemetry_session_global)
    } else {
        stringResource(R.string.telemetry_session_fmt, telemetry.activeSessionId)
    }

    val sampleRateLabel = remember(telemetry.sampleRateHz) {
        val khz = telemetry.sampleRateHz.coerceAtLeast(8000) / 1000f
        if (khz % 1f == 0f) {
            String.format(Locale.US, "%d kHz", khz.toInt())
        } else {
            String.format(Locale.getDefault(), "%.1f kHz", khz)
        }
    }

    val (backendTitle, backendSub) = when (telemetry.dspBackend) {
        DspBackend.DYNAMICS_PROCESSING -> {
            val title = if (telemetry.mbcBandCount > 0) {
                stringResource(
                    R.string.telemetry_backend_dp_fmt,
                    telemetry.preEqBandCount,
                    telemetry.mbcBandCount,
                )
            } else if (telemetry.preEqBandCount >= 31) {
                stringResource(R.string.telemetry_backend_dp_31)
            } else {
                stringResource(R.string.telemetry_backend_dp)
            }
            title to stringResource(R.string.telemetry_backend_dp_sub)
        }
        DspBackend.LEGACY_EQ -> stringResource(R.string.telemetry_backend_legacy) to
            stringResource(R.string.telemetry_backend_legacy_sub)
        DspBackend.NONE -> stringResource(R.string.telemetry_backend_none) to
            stringResource(R.string.telemetry_backend_none_sub)
    }

    val fftSub = if (effectiveStatus == EngineStatus.AUTO_FFT_LOCKED) {
        stringResource(R.string.telemetry_fft_sub_live)
    } else {
        stringResource(R.string.telemetry_fft_sub_fallback)
    }

    val sessionOptions = listOf(
        SessionAttachmentMode.AUTO to stringResource(R.string.session_mode_auto),
        SessionAttachmentMode.GLOBAL_ONLY to stringResource(R.string.session_mode_global),
    )

    FoldSection(
        title = stringResource(R.string.activity_telemetry_title),
        summary = statusText,
        testTag = "fold_engine",
        summaryColor = if (effectiveStatus == EngineStatus.BYPASSED) colors.danger else colors.textSecondary,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ReadoutPair(
                label = stringResource(R.string.telemetry_output_label),
                value = resolveOutputDeviceName(uiState.connectedDevice),
                modifier = Modifier.weight(1f),
                active = uiState.connectedDevice.isSoundcoreQ30,
            )
            ReadoutPair(
                label = stringResource(R.string.telemetry_sample_rate_label),
                value = sampleRateLabel,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = sessionLabel,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = colors.borderHairline,
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = backendTitle,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = backendSub,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.telemetry_fft_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = fftSub,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 12.dp, bottom = 10.dp),
            color = colors.borderHairline,
        )

        Text(
            text = stringResource(R.string.telemetry_session_mode_label),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
        SegmentedRow(
            options = sessionOptions,
            selectedOption = uiState.settings.sessionMode,
            onSelect = onSessionModeChange,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun GuidedSetupCard(
    permissionState: OrbitPermissionState,
    onRequestRecordAudio: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
) {
    val missing = listOf(
        permissionState.hasRecordAudio,
        permissionState.hasNotificationAccess,
        permissionState.hasPostNotifications,
        permissionState.isBatteryOptimizationIgnored,
    ).count { !it }
    val colors = LocalOrbitColors.current
    FoldSection(
        title = stringResource(R.string.setup_section_title),
        summary = if (missing == 0) stringResource(R.string.status_granted) else stringResource(R.string.setup_missing_fmt, missing),
        testTag = "fold_permissions",
        summaryColor = if (missing == 0) colors.textSecondary else colors.danger,
    ) {
        Column(modifier = Modifier.padding(top = 8.dp)) {
            PermissionSetupRow(
                title = stringResource(R.string.setup_fft_title),
                description = stringResource(R.string.setup_fft_desc),
                isGranted = permissionState.hasRecordAudio,
                grantedLabel = stringResource(R.string.status_granted),
                actionLabel = stringResource(R.string.action_grant),
                onAction = onRequestRecordAudio,
            )
            HorizontalDivider(color = colors.borderHairline)
            PermissionSetupRow(
                title = stringResource(R.string.setup_notif_listener_title),
                description = stringResource(R.string.setup_notif_listener_desc),
                isGranted = permissionState.hasNotificationAccess,
                grantedLabel = stringResource(R.string.status_granted),
                actionLabel = stringResource(R.string.action_open_settings),
                onAction = onOpenNotificationListenerSettings,
            )
            HorizontalDivider(color = colors.borderHairline)
            PermissionSetupRow(
                title = stringResource(R.string.setup_notifications_title),
                description = stringResource(R.string.setup_notifications_desc),
                isGranted = permissionState.hasPostNotifications,
                grantedLabel = stringResource(R.string.status_granted),
                actionLabel = stringResource(R.string.action_grant),
                onAction = onRequestPostNotifications,
            )
            HorizontalDivider(color = colors.borderHairline)
            PermissionSetupRow(
                title = stringResource(R.string.setup_battery_title),
                description = stringResource(R.string.setup_battery_desc),
                isGranted = permissionState.isBatteryOptimizationIgnored,
                grantedLabel = stringResource(R.string.status_exempt),
                actionLabel = stringResource(R.string.action_open_settings),
                onAction = onRequestBatteryOptimizationExemption,
            )
        }
    }
}

@Composable
private fun PermissionSetupRow(
    title: String,
    description: String,
    isGranted: Boolean,
    grantedLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            OrbitStatusChip(
                text = if (isGranted) grantedLabel else stringResource(R.string.status_required),
                accentColor = if (isGranted) colors.primaryAccent else colors.danger,
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        if (!isGranted) {
            TonalButton(
                text = actionLabel,
                onClick = onAction,
            )
        }
    }
}

@Composable
private fun BackupDiagnosticsCard(
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onShareDiagnostics: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    FoldSection(
        title = stringResource(R.string.backup_section_title),
        summary = "",
        testTag = "fold_backup",
    ) {
        Text(
            text = stringResource(R.string.backup_section_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TonalButton(
                text = stringResource(R.string.backup_export_btn),
                onClick = onExportBackupJson,
                modifier = Modifier.weight(1f),
            )
            TonalButton(
                text = stringResource(R.string.backup_import_btn),
                onClick = onImportBackupJson,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TonalButton(
                text = stringResource(R.string.diagnostics_copy_btn),
                onClick = onCopyDiagnostics,
                modifier = Modifier.weight(1f),
            )
            TonalButton(
                text = stringResource(R.string.diagnostics_share_btn),
                onClick = onShareDiagnostics,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
