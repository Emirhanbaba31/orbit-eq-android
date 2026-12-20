package com.orbiteq.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioTestMode
import com.orbiteq.app.dsp.AudioTestWaveforms
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.service.HeadphoneAudioTestPlayer
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HeadphoneTestDialog(
    onTrimBand: (bandIndex: Int, deltaDb: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val player = remember { HeadphoneAudioTestPlayer() }
    val testState by player.state.collectAsStateWithLifecycle()
    var selectedProbeHz by remember { mutableFloatStateOf(440f) }
    var lastTrimmedBandLabel by remember { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        onDispose {
            player.stop()
        }
    }

    val liveHz = testState.liveFreqHz
    val nearestBandIdx = AudioTestWaveforms.nearestIso10BandIndex(liveHz)
    val nearestBandLabel = PleasureProfiles.ISO_LABELS.getOrElse(nearestBandIdx) { "1k" }
    val isSweepMode = testState.activeMode == AudioTestMode.BASS_SWEEP ||
        testState.activeMode == AudioTestMode.FULL_SWEEP
    val showTrimAction = testState.isPlaying && testState.activeMode != AudioTestMode.PINK_NOISE

    val freqReadout = when {
        !testState.isPlaying -> stringResource(R.string.tool_test_ready)
        testState.activeMode == AudioTestMode.PINK_NOISE -> stringResource(R.string.tool_test_pink_noise)
        liveHz >= 1000f -> String.format(Locale.getDefault(), "%.2f kHz", liveHz / 1000f)
        else -> String.format(Locale.US, "%d Hz", liveHz.roundToInt())
    }

    fun toggleTest(mode: AudioTestMode, freqHz: Float = selectedProbeHz) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (testState.isPlaying && testState.activeMode == mode &&
            (mode != AudioTestMode.STEREO_TONE || freqHz == testState.fixedFreqHz)
        ) {
            player.stop()
        } else {
            player.start(mode, freqHz)
        }
    }

    AlertDialog(
        onDismissRequest = {
            player.stop()
            onDismiss()
        },
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = ControlShape,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.tool_test_dialog_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                OrbitStatusChip(
                    text = if (testState.isPlaying) {
                        stringResource(R.string.tool_test_playing_badge)
                    } else {
                        stringResource(R.string.tool_test_idle_badge)
                    },
                    accentColor = if (testState.isPlaying) colors.primaryAccent else colors.textMuted,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.tool_test_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )

                HorizontalDivider(color = colors.borderHairline)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = freqReadout,
                            style = ReadoutStyle.copy(
                                fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (testState.isPlaying) colors.primaryAccent else colors.textSecondary,
                        )
                        if (showTrimAction) {
                            Text(
                                text = stringResource(R.string.tool_test_nearest_band_fmt, nearestBandLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                        }
                    }

                    if (isSweepMode && testState.isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(colors.gridMajor),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(testState.sweepProgress.coerceIn(0.02f, 1f))
                                    .background(colors.primaryAccent),
                            )
                        }
                    }

                    if (showTrimAction) {
                        TonalButton(
                            text = stringResource(R.string.tool_test_trim_band_fmt, nearestBandLabel),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onTrimBand(nearestBandIdx, -2.0f)
                                lastTrimmedBandLabel = nearestBandLabel
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    lastTrimmedBandLabel?.let { band ->
                        Text(
                            text = stringResource(R.string.tool_test_trimmed_feedback_fmt, band),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.primaryAccent,
                        )
                    }
                }

                HorizontalDivider(color = colors.borderHairline)

                Text(
                    text = stringResource(R.string.tool_test_section_channels),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    TestModeWord(
                        label = stringResource(R.string.tool_test_left),
                        active = testState.isPlaying && testState.activeMode == AudioTestMode.LEFT_CHANNEL,
                        onClick = { toggleTest(AudioTestMode.LEFT_CHANNEL, 440f) },
                        modifier = Modifier.weight(1f),
                    )
                    TestModeWord(
                        label = stringResource(R.string.tool_test_stereo),
                        active = testState.isPlaying && testState.activeMode == AudioTestMode.STEREO_TONE,
                        onClick = { toggleTest(AudioTestMode.STEREO_TONE, selectedProbeHz) },
                        modifier = Modifier.weight(1f),
                    )
                    TestModeWord(
                        label = stringResource(R.string.tool_test_right),
                        active = testState.isPlaying && testState.activeMode == AudioTestMode.RIGHT_CHANNEL,
                        onClick = { toggleTest(AudioTestMode.RIGHT_CHANNEL, 440f) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    text = stringResource(R.string.tool_test_section_sweeps),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    TestModeWord(
                        label = stringResource(R.string.tool_test_bass_sweep),
                        active = testState.isPlaying && testState.activeMode == AudioTestMode.BASS_SWEEP,
                        onClick = { toggleTest(AudioTestMode.BASS_SWEEP) },
                        modifier = Modifier.weight(1f),
                    )
                    TestModeWord(
                        label = stringResource(R.string.tool_test_full_sweep),
                        active = testState.isPlaying && testState.activeMode == AudioTestMode.FULL_SWEEP,
                        onClick = { toggleTest(AudioTestMode.FULL_SWEEP) },
                        modifier = Modifier.weight(1f),
                    )
                }
                TestModeWord(
                    label = stringResource(R.string.tool_test_pink_noise),
                    active = testState.isPlaying && testState.activeMode == AudioTestMode.PINK_NOISE,
                    onClick = { toggleTest(AudioTestMode.PINK_NOISE) },
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(color = colors.borderHairline)

                Text(
                    text = stringResource(R.string.tool_test_section_probes),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    AudioTestWaveforms.QUICK_PROBE_FREQUENCIES_HZ.forEach { hz ->
                        val hzFloat = hz.toFloat()
                        val label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                        val active = testState.isPlaying &&
                            testState.activeMode == AudioTestMode.STEREO_TONE &&
                            testState.fixedFreqHz.roundToInt() == hz
                        TestModeWord(
                            label = label,
                            active = active,
                            onClick = {
                                selectedProbeHz = hzFloat
                                toggleTest(AudioTestMode.STEREO_TONE, hzFloat)
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (testState.isPlaying) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.stop()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = ControlShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = colors.onPrimaryAccent,
                    ),
                ) {
                    Text(text = stringResource(R.string.tool_test_stop))
                }
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.tool_test_close),
                onClick = {
                    player.stop()
                    onDismiss()
                },
                color = colors.textSecondary,
            )
        },
    )
}

@Composable
private fun TestModeWord(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .drawBehind {
                drawLine(
                    color = if (active) colors.primaryAccent else colors.gridMajor,
                    start = Offset(0f, size.height - 2.dp.toPx()),
                    end = Offset(size.width, size.height - 2.dp.toPx()),
                    strokeWidth = if (active) 3.dp.toPx() else 1.dp.toPx(),
                )
            }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ReadoutStyle.copy(
                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (active) colors.primaryAccent else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
