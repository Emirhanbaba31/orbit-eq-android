package com.orbiteq.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AutoProfileExplainer
import com.orbiteq.app.dsp.ExplanationTone
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale

@Composable
fun WhyThisSoundDialog(
    uiState: OrbitUiState,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val isTurkish = remember {
        Locale.getDefault().language.equals("tr", ignoreCase = true)
    }
    val report = remember(uiState.telemetry, uiState.settings, uiState.activeMode, isTurkish) {
        AutoProfileExplainer.build(
            telemetry = uiState.telemetry,
            settings = uiState.settings,
            activeMode = uiState.activeMode,
            isTurkish = isTurkish,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = OrbitIcons.SparkBolt,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.why_sound_title),
                    style = MaterialTheme.typography.titleLarge.copy(color = colors.textPrimary),
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderActive, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = report.headline,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            ),
                        )
                        Text(
                            text = report.summary,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.textSecondary,
                            ),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.auto_profile_band_low_fmt, report.lowPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryAccent,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.auto_profile_band_mid_fmt, report.midPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.ionAccent,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.auto_profile_band_high_fmt, report.highPct),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.signalClean,
                                ),
                            )
                        }
                    }
                }

                report.items.forEach { item ->
                    val accent = when (item.tone) {
                        ExplanationTone.POSITIVE -> colors.signalClean
                        ExplanationTone.WARNING -> colors.danger
                        ExplanationTone.NEUTRAL -> colors.ionAccent
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(
                                width = 1.dp,
                                color = if (item.tone == ExplanationTone.WARNING) {
                                    colors.danger.copy(alpha = 0.6f)
                                } else {
                                    colors.borderHairline
                                },
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(11.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                OrbitStatusChip(
                                    text = item.badge,
                                    accentColor = accent,
                                )
                            }
                            Text(
                                text = item.detail,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = colors.textSecondary,
                                ),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderActive),
            ) {
                Text(
                    text = stringResource(R.string.why_sound_close),
                    color = colors.textPrimary,
                )
            }
        },
    )
}
