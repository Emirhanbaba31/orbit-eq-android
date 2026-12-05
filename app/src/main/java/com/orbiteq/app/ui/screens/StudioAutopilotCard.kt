package com.orbiteq.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun RealTimeAutoProfileCard(
    uiState: OrbitUiState,
    effectiveBypass: Boolean,
    onToggleAutoProfile: (Boolean) -> Unit,
    onSelectTaste: (AutopilotTaste) -> Unit = {},
    onOpenWhyThisSound: () -> Unit = {},
    onOpenBlindAbTest: () -> Unit = {},
) {
    val colors = LocalOrbitColors.current
    val enabled = uiState.settings.autoProfileEnabled
    val isLive = uiState.settings.powerEnabled && !effectiveBypass &&
        uiState.telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED
    val detectedMode = uiState.telemetry.autoDetectedMode
    val confidence = uiState.telemetry.autoProfileConfidence
    val reason = uiState.telemetry.autoProfileReason
    val manualOverrideActive = enabled && uiState.modeSource == ModeResolutionSource.MANUAL_OVERRIDE
    val showTier2Standby = uiState.settings.powerEnabled &&
        enabled &&
        uiState.telemetry.profileOnlyTier

    val reasonLabel = when (reason) {
        AutoProfileReason.ANALYZING -> stringResource(R.string.auto_profile_reason_analyzing)
        AutoProfileReason.SUB_RHYTHMIC -> stringResource(R.string.auto_profile_reason_sub)
        AutoProfileReason.VOCAL_SPEECH -> stringResource(R.string.auto_profile_reason_vocal)
        AutoProfileReason.AIRY_STAGE -> stringResource(R.string.auto_profile_reason_airy)
        AutoProfileReason.WARM_MELLOW -> stringResource(R.string.auto_profile_reason_warm)
        AutoProfileReason.BALANCED_MIX -> stringResource(R.string.auto_profile_reason_balanced)
    }

    OrbitGlassCard(
        highlighted = enabled && isLive,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = enabled,
                    role = Role.Switch,
                    onValueChange = onToggleAutoProfile,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.SparkBolt,
                    contentDescription = null,
                    tint = if (enabled) colors.signalClean else colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.auto_profile_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.auto_profile_desc),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = colors.textSecondary,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onPrimaryAccent,
                    checkedTrackColor = colors.signalClean,
                    checkedBorderColor = colors.signalClean,
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surface,
                    uncheckedBorderColor = colors.borderHairline,
                ),
            )
        }

        if (showTier2Standby) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autopilot_standby_banner")
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.ionAccent.copy(alpha = 0.10f))
                    .border(
                        width = 1.dp,
                        color = colors.ionAccent.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.WarningInfo,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp),
                )
                Text(
                    text = stringResource(R.string.autopilot_standby_banner),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                    ),
                )
            }
        }

        AnimatedVisibility(visible = enabled) {
            val telemetry = uiState.telemetry
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        !isLive -> {
                            OrbitStatusChip(
                                text = stringResource(R.string.auto_profile_waiting_fft),
                                accentColor = colors.textMuted,
                            )
                        }
                        detectedMode != null -> {
                            OrbitStatusChip(
                                text = stringResource(
                                    R.string.auto_profile_locked_fmt,
                                    modeDisplayName(detectedMode),
                                    confidence,
                                ),
                                accentColor = colors.signalClean,
                            )
                            OrbitStatusChip(
                                text = reasonLabel,
                                accentColor = colors.ionAccent,
                            )
                            OrbitStatusChip(
                                text = stringResource(R.string.auto_profile_headroom_chip),
                                accentColor = colors.signalClean,
                            )
                            if (telemetry.autoFromTrackCache) {
                                OrbitStatusChip(
                                    text = stringResource(R.string.auto_profile_cached_chip),
                                    accentColor = colors.primaryAccent,
                                )
                            }
                        }
                        else -> {
                            OrbitStatusChip(
                                text = stringResource(R.string.auto_profile_reason_analyzing),
                                accentColor = colors.ionAccent,
                            )
                            OrbitStatusChip(
                                text = stringResource(R.string.auto_profile_headroom_chip),
                                accentColor = colors.signalClean,
                            )
                            if (telemetry.autoFromTrackCache) {
                                OrbitStatusChip(
                                    text = stringResource(R.string.auto_profile_cached_chip),
                                    accentColor = colors.primaryAccent,
                                )
                            }
                        }
                    }
                }

                if (isLive) {
                    val lowPct = (telemetry.autoLowEnergyRatio * 100f).roundToInt().coerceIn(5, 90)
                    val midPct = (telemetry.autoMidEnergyRatio * 100f).roundToInt().coerceIn(5, 90)
                    val highPct = (100 - lowPct - midPct).coerceIn(5, 90)

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.auto_profile_band_low_fmt, lowPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryAccent,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.auto_profile_band_mid_fmt, midPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.signalClean,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.auto_profile_band_high_fmt, highPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ionAccent,
                                ),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.surface),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(lowPct.toFloat())
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.primaryAccent.copy(alpha = 0.85f)),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(midPct.toFloat())
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.signalClean.copy(alpha = 0.85f)),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(highPct.toFloat())
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.ionAccent.copy(alpha = 0.85f)),
                            )
                        }
                    }

                    val deEsserLabel = when (telemetry.autoDeEsserMode) {
                        DeEsserMode.OFF -> stringResource(R.string.deesser_mode_off)
                        DeEsserMode.GENTLE -> stringResource(R.string.deesser_mode_gentle)
                        DeEsserMode.STRONG -> stringResource(R.string.deesser_mode_strong)
                    }
                    val mbcLabel = when (telemetry.autoMbcMode) {
                        MbcMode.OFF -> stringResource(R.string.auto_profile_mbc_pure)
                        MbcMode.SUBTLE -> stringResource(R.string.mbc_mode_subtle)
                        MbcMode.PUNCHY -> stringResource(R.string.mbc_mode_punchy)
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_tilt),
                            value = String.format(Locale.US, "%+.2f", telemetry.autoToneTiltDbPerOct),
                            active = abs(telemetry.autoToneTiltDbPerOct) >= 0.05f,
                            accentColor = colors.ionAccent,
                        )
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_vocal),
                            value = String.format(Locale.US, "+%.1f dB", telemetry.autoVocalClarityDb),
                            active = telemetry.autoVocalClarityDb >= 0.25f,
                            accentColor = colors.signalClean,
                        )
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_sub),
                            value = String.format(Locale.US, "%+.1f dB", telemetry.autoBassMacroDb),
                            active = abs(telemetry.autoBassMacroDb) >= 0.25f,
                            accentColor = colors.primaryAccent,
                        )
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_air),
                            value = String.format(Locale.US, "%+.1f dB", telemetry.autoAirMacroDb),
                            active = abs(telemetry.autoAirMacroDb) >= 0.25f,
                            accentColor = colors.ionAccent,
                        )
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_deess),
                            value = deEsserLabel,
                            active = telemetry.autoDeEsserMode != DeEsserMode.OFF,
                            accentColor = if (telemetry.autoDeEsserMode == DeEsserMode.STRONG) {
                                colors.danger
                            } else {
                                colors.ionAccent
                            },
                        )
                        AutopilotParamPill(
                            label = stringResource(R.string.auto_profile_param_mbc),
                            value = mbcLabel,
                            active = telemetry.autoMbcMode != MbcMode.OFF,
                            accentColor = if (telemetry.autoMbcMode == MbcMode.OFF) {
                                colors.signalClean
                            } else {
                                colors.primaryAccent
                            },
                        )
                    }
                }

                // Autopilot Target Character (Taste Bias)
                val tasteOptions = listOf(
                    AutopilotTaste.REFERENCE to stringResource(R.string.auto_taste_reference),
                    AutopilotTaste.WARM to stringResource(R.string.auto_taste_warm),
                    AutopilotTaste.BRIGHT to stringResource(R.string.auto_taste_bright),
                    AutopilotTaste.BASS_CLEAN to stringResource(R.string.auto_taste_bass_clean),
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = stringResource(R.string.auto_profile_taste_label),
                        style = SpaceMonoTabularStyle.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textMuted,
                        ),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tasteOptions.forEach { (taste, label) ->
                            val selected = uiState.settings.autopilotTaste == taste
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) colors.ionAccent.copy(alpha = 0.18f) else colors.surface,
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) colors.ionAccent else colors.borderHairline,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(role = Role.Button) { onSelectTaste(taste) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colors.ionAccent else colors.textSecondary,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (manualOverrideActive) {
                    Text(
                        text = stringResource(R.string.auto_profile_manual_override_hint),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onOpenWhyThisSound,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("why_this_sound_btn"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderActive),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.SparkBolt,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.why_sound_btn),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = onOpenBlindAbTest,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("blind_ab_test_btn"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderActive),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.Headphones,
                    contentDescription = null,
                    tint = colors.signalClean,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.blind_ab_btn),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun AutopilotParamPill(
    label: String,
    value: String,
    active: Boolean,
    accentColor: Color,
) {
    val colors = LocalOrbitColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accentColor.copy(alpha = 0.14f) else colors.surface.copy(alpha = 0.85f))
            .border(
                width = 1.dp,
                color = if (active) accentColor.copy(alpha = 0.45f) else colors.borderHairline,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            style = SpaceMonoTabularStyle.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textMuted,
            ),
        )
        Text(
            text = value,
            style = SpaceMonoTabularStyle.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) accentColor else colors.textSecondary,
            ),
        )
    }
}
