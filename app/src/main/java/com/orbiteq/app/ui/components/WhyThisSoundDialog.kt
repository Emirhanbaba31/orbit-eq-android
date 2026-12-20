package com.orbiteq.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AutoProfileExplainer
import com.orbiteq.app.dsp.ExplanationTone
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

@Composable
fun WhyThisSoundDialog(
    uiState: OrbitUiState,
    onDismiss: () -> Unit,
    telemetryFlow: StateFlow<LiveAudioTelemetry>? = null,
) {
    val colors = LocalOrbitColors.current
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val isTurkish = remember {
        Locale.getDefault().language.equals("tr", ignoreCase = true)
    }
    val report = remember(telemetry, uiState.settings, uiState.activeMode, isTurkish) {
        AutoProfileExplainer.build(
            telemetry = telemetry,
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
        shape = ControlShape,
        title = {
            Text(
                text = stringResource(R.string.why_sound_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = report.headline,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Text(
                    text = report.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.auto_profile_band_low_fmt, report.lowPct),
                        style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = colors.primaryAccent,
                    )
                    Text(
                        text = stringResource(R.string.auto_profile_band_mid_fmt, report.midPct),
                        style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = colors.textSecondary,
                    )
                    Text(
                        text = stringResource(R.string.auto_profile_band_high_fmt, report.highPct),
                        style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = colors.textPrimary,
                    )
                }

                report.items.forEach { item ->
                    HorizontalDivider(color = colors.borderHairline)
                    val accent = when (item.tone) {
                        ExplanationTone.POSITIVE -> colors.textPrimary
                        ExplanationTone.WARNING -> colors.danger
                        ExplanationTone.NEUTRAL -> colors.primaryAccent
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            OrbitStatusChip(
                                text = item.badge,
                                accentColor = accent,
                            )
                        }
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = ControlShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
            ) {
                Text(text = stringResource(R.string.why_sound_close))
            }
        },
    )
}
