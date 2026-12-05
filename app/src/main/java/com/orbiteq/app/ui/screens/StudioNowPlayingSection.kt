package com.orbiteq.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.model.DetectedBluetoothCodec
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.modeSourceLabel
import com.orbiteq.app.ui.outputDeviceIcon
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale

@Composable
internal fun QuickSoundProfilesSection(
    settings: OrbitSettings,
    onApplyPreset: (QuickSoundPreset) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val items = listOf(
        Triple(
            QuickSoundPreset.HIFI_PURE,
            stringResource(R.string.quick_preset_hifi_title),
            stringResource(R.string.quick_preset_hifi_sub),
        ),
        Triple(
            QuickSoundPreset.BT_CRYSTAL,
            stringResource(R.string.quick_preset_bt_title),
            stringResource(R.string.quick_preset_bt_sub),
        ),
        Triple(
            QuickSoundPreset.DEEP_CLEAN,
            stringResource(R.string.quick_preset_deep_title),
            stringResource(R.string.quick_preset_deep_sub),
        ),
        Triple(
            QuickSoundPreset.NIGHT_VELVET,
            stringResource(R.string.quick_preset_night_title),
            stringResource(R.string.quick_preset_night_sub),
        ),
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionLabelText(
            text = stringResource(R.string.studio_section_quick_quality),
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = items,
                key = { it.first.name },
            ) { (preset, title, subtitle) ->
                val isActive = when (preset) {
                    QuickSoundPreset.HIFI_PURE -> settings.trueHeadroomMode &&
                        !settings.safeDspMode &&
                        settings.mbcMode == MbcMode.OFF &&
                        !settings.nightModeEnabled
                    QuickSoundPreset.BT_CRYSTAL -> settings.safeDspMode && settings.trueHeadroomMode
                    QuickSoundPreset.DEEP_CLEAN -> settings.selectedMode == PleasureMode.GRAVITY &&
                        settings.trueHeadroomMode &&
                        settings.vocalClarityDb >= 1.0f
                    QuickSoundPreset.NIGHT_VELVET -> settings.nightModeEnabled
                }
                val accent = when (preset) {
                    QuickSoundPreset.HIFI_PURE -> colors.signalClean
                    QuickSoundPreset.BT_CRYSTAL -> colors.ionAccent
                    QuickSoundPreset.DEEP_CLEAN -> colors.primaryAccent
                    QuickSoundPreset.NIGHT_VELVET -> colors.modeTint(PleasureMode.ECLIPSE)
                }
                val cardBrush = Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(
                            accent.copy(alpha = 0.22f),
                            colors.surfaceElevated.copy(alpha = 0.92f),
                        )
                    } else {
                        listOf(
                            colors.surfaceElevated.copy(alpha = 0.88f),
                            colors.surface.copy(alpha = 0.88f),
                        )
                    },
                )

                Box(
                    modifier = Modifier
                        .widthIn(min = 132.dp)
                        .heightIn(min = 66.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBrush)
                        .border(
                            width = 1.dp,
                            color = if (isActive) accent.copy(alpha = 0.8f) else colors.borderHairline,
                            shape = RoundedCornerShape(16.dp),
                        )
                        .clickable(role = Role.Button) { onApplyPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isActive) accent else colors.textMuted.copy(alpha = 0.5f)),
                            )
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                ),
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = subtitle,
                            style = SpaceMonoTabularStyle.copy(
                                fontSize = 9.5.sp,
                                color = if (isActive) colors.textPrimary.copy(alpha = 0.85f) else colors.textSecondary,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NowPlayingTelemetryPill(
    uiState: OrbitUiState,
    nowPlayingArtwork: Bitmap?,
    effectiveBypass: Boolean,
    reducedMotion: Boolean,
    onToggleBypass: () -> Unit,
    onTogglePower: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val nowPlaying = uiState.nowPlaying
    val hasTrack = nowPlaying.trackTitle.isNotBlank()

    val powerBg by animateColorAsState(
        targetValue = if (uiState.settings.powerEnabled) colors.primaryAccent else colors.surface,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
        label = "powerBg",
    )
    val powerBorder by animateColorAsState(
        targetValue = if (uiState.settings.powerEnabled) colors.ionAccent else colors.borderHairline,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
        label = "powerBorder",
    )

    val titleText = if (hasTrack) {
        nowPlaying.trackTitle
    } else {
        stringResource(R.string.now_playing_idle_title)
    }

    val subtitleText = if (hasTrack) {
        listOf(nowPlaying.artist, nowPlaying.appName)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { stringResource(R.string.now_playing_idle_sub) }
    } else {
        stringResource(R.string.now_playing_idle_sub)
    }

    val deviceName = resolveOutputDeviceName(uiState.connectedDevice)
    val sourceLabel = modeSourceLabel(uiState.modeSource)
    val showHiRes31Badge = uiState.settings.powerEnabled &&
        !effectiveBypass &&
        uiState.telemetry.preEqBandCount >= 31
    val showMatchedBypassChip = uiState.settings.powerEnabled &&
        uiState.settings.bypassed &&
        !uiState.autoBypassedByRule &&
        uiState.settings.loudnessMatchedBypass &&
        uiState.telemetry.bypassMatchGainDb < -0.05f
    val safeArtwork = nowPlayingArtwork?.takeIf { !it.isRecycled }

    OrbitGlassCard(
        highlighted = uiState.settings.powerEnabled && !effectiveBypass,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(
                        width = 1.dp,
                        color = if (hasTrack && nowPlaying.isPlaying) {
                            colors.borderActive
                        } else {
                            colors.borderHairline
                        },
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (safeArtwork != null) {
                    val artworkBitmap = remember(safeArtwork) { safeArtwork.asImageBitmap() }
                    Image(
                        bitmap = artworkBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = OrbitIcons.MusicNote,
                        contentDescription = null,
                        tint = if (hasTrack && nowPlaying.isPlaying) {
                            colors.ionAccent
                        } else {
                            colors.textSecondary
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = colors.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = outputDeviceIcon(uiState.connectedDevice),
                            contentDescription = null,
                            tint = if (uiState.connectedDevice.isSoundcoreQ30) {
                                colors.ionAccent
                            } else {
                                colors.textMuted
                            },
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "$deviceName · $sourceLabel",
                            style = SpaceMonoTabularStyle.copy(
                                fontSize = 10.sp,
                                color = colors.textMuted,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showHiRes31Badge) {
                        OrbitStatusChip(
                            text = stringResource(R.string.hud_hires_31band_badge),
                            accentColor = colors.ionAccent,
                        )
                    }
                    if (uiState.settings.safeDspMode && uiState.settings.powerEnabled && !effectiveBypass) {
                        OrbitStatusChip(
                            text = stringResource(R.string.hud_safe_dsp_badge),
                            accentColor = colors.signalClean,
                        )
                    }
                    if (uiState.connectedDevice.isBluetooth && uiState.settings.powerEnabled && !effectiveBypass) {
                        val codecBadge = when {
                            uiState.telemetry.btCodecTrebleGuardActive -> stringResource(R.string.hud_bt_codec_aac_badge) to colors.signalClean
                            uiState.telemetry.activeBtCodec == DetectedBluetoothCodec.HIRES_LDAC_APTX -> stringResource(R.string.hud_bt_codec_ldac_badge) to colors.ionAccent
                            uiState.telemetry.activeBtCodec == DetectedBluetoothCodec.BLE_LC3 -> stringResource(R.string.hud_bt_codec_ble_badge) to colors.ionAccent
                            else -> null
                        }
                        if (codecBadge != null) {
                            OrbitStatusChip(
                                text = codecBadge.first,
                                accentColor = codecBadge.second,
                            )
                        }
                    }
                    if (uiState.telemetry.sleepTimerRemainingSec > 0) {
                        val rem = uiState.telemetry.sleepTimerRemainingSec
                        val formatted = String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60)
                        OrbitStatusChip(
                            text = stringResource(R.string.hud_sleep_chip_fmt, formatted),
                            accentColor = colors.ionAccent,
                        )
                    }
                    if (showMatchedBypassChip) {
                        OrbitStatusChip(
                            text = stringResource(
                                R.string.ab_matched_chip_fmt,
                                uiState.telemetry.bypassMatchGainDb,
                            ),
                            accentColor = colors.danger,
                        )
                    }
                }
            }

            val isAutoBypassed = uiState.autoBypassedByRule
            val isManualBypass = uiState.settings.bypassed
            val abDesc = if (isAutoBypassed) {
                stringResource(R.string.ab_bypass_auto_cd)
            } else {
                stringResource(R.string.ab_bypass_cd)
            }
            val abLabel = if (isAutoBypassed) {
                stringResource(R.string.ab_bypass_auto_label)
            } else {
                stringResource(R.string.ab_bypass_label)
            }
            val abContainerColor = when {
                isAutoBypassed -> colors.surface
                isManualBypass -> colors.danger.copy(alpha = 0.22f)
                else -> colors.surface
            }
            val abBorderColor = when {
                isAutoBypassed -> colors.danger.copy(alpha = 0.55f)
                isManualBypass -> colors.danger
                else -> colors.borderHairline
            }
            val abTextColor = if (isAutoBypassed) colors.textSecondary else colors.textPrimary

            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(abContainerColor)
                    .border(
                        width = if (effectiveBypass) 1.5.dp else 1.dp,
                        color = abBorderColor,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .toggleable(
                        value = effectiveBypass,
                        enabled = !isAutoBypassed,
                        role = Role.Switch,
                        onValueChange = { onToggleBypass() },
                    )
                    .semantics {
                        contentDescription = abDesc
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = abLabel,
                    style = SpaceMonoTabularStyle.copy(
                        fontSize = if (isAutoBypassed) 11.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = abTextColor,
                    ),
                    maxLines = 1,
                )
            }

            val powerDesc = stringResource(R.string.power_toggle_cd)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(powerBg)
                    .border(1.5.dp, powerBorder, CircleShape)
                    .toggleable(
                        value = uiState.settings.powerEnabled,
                        role = Role.Switch,
                        onValueChange = { onTogglePower() },
                    )
                    .semantics {
                        contentDescription = powerDesc
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrbitIcons.Power,
                    contentDescription = null,
                    tint = if (uiState.settings.powerEnabled) {
                        colors.onPrimaryAccent
                    } else {
                        colors.textSecondary
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
internal fun SaveForAppChip(
    appName: String,
    activeMode: PleasureMode,
    onClick: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colors.primaryAccent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, colors.borderActive),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Save,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "$appName · ${stringResource(R.string.save_for_app_chip)}",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OrbitStatusChip(
                text = modeDisplayName(activeMode),
                accentColor = colors.ionAccent,
            )
        }
    }
}
