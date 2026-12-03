package com.orbiteq.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AudioTestMode
import com.orbiteq.app.dsp.EarCalibrationMath
import com.orbiteq.app.service.HeadphoneAudioTestPlayer
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun EarCalibrationDialog(
    initialThresholdsDb: List<Float>,
    hasSavedCalibration: Boolean,
    onSaveCalibration: (thresholdsDb: List<Float>, gains31Db: List<Float>) -> Unit,
    onClearCalibration: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val player = remember { HeadphoneAudioTestPlayer() }
    val testState by player.state.collectAsStateWithLifecycle()

    val anchors = EarCalibrationMath.ANCHOR_FREQUENCIES_HZ
    val thresholds = remember {
        mutableStateListOf<Float>().apply {
            val seed = if (initialThresholdsDb.size == anchors.size) {
                initialThresholdsDb
            } else {
                EarCalibrationMath.DEFAULT_THRESHOLDS_DB
            }
            addAll(seed)
        }
    }
    var stepIndex by remember { mutableIntStateOf(0) }

    DisposableEffect(player) {
        onDispose { player.stop() }
    }

    val currentFreq = anchors[stepIndex]
    val currentThreshold = thresholds[stepIndex]
    val previewGains31 = EarCalibrationMath.computeCompensation31Db(thresholds.toList())
    val minGain = previewGains31.minOrNull() ?: 0f
    val maxGain = previewGains31.maxOrNull() ?: 0f

    fun startToneAtCurrentStep(gainDb: Float = thresholds[stepIndex]) {
        player.start(
            mode = AudioTestMode.CALIBRATION_PURE_SINE,
            fixedFreqHz = anchors[stepIndex],
            gainDb = gainDb,
        )
    }

    fun updateThreshold(nextDb: Float) {
        val clamped = nextDb.coerceIn(EarCalibrationMath.MIN_THRESHOLD_DB, EarCalibrationMath.MAX_THRESHOLD_DB)
        thresholds[stepIndex] = clamped
        if (testState.isPlaying) {
            player.setGainDb(clamped)
        } else {
            startToneAtCurrentStep(clamped)
        }
    }

    fun goToStep(nextIdx: Int) {
        val clampedIdx = nextIdx.coerceIn(0, anchors.lastIndex)
        stepIndex = clampedIdx
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (testState.isPlaying) {
            player.start(
                mode = AudioTestMode.CALIBRATION_PURE_SINE,
                fixedFreqHz = anchors[clampedIdx],
                gainDb = thresholds[clampedIdx],
            )
        }
    }

    val freqLabel = if (currentFreq >= 1000f) {
        String.format(Locale.US, "%.0f kHz", currentFreq / 1000f)
    } else {
        "${currentFreq.roundToInt()} Hz"
    }

    AlertDialog(
        onDismissRequest = {
            player.stop()
            onDismiss()
        },
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = OrbitIcons.Headphones,
                        contentDescription = null,
                        tint = colors.signalClean,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.ear_cal_dialog_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OrbitStatusChip(
                    text = "${stepIndex + 1} / ${anchors.size}",
                    accentColor = colors.ionAccent,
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
                    text = stringResource(R.string.ear_cal_dialog_desc),
                    style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                )

                // Step progress bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.gridMinor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((stepIndex + 1).toFloat() / anchors.size.toFloat())
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.signalClean),
                    )
                }

                // Active frequency tone panel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (testState.isPlaying) colors.signalClean else colors.borderHairline,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = freqLabel,
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.ionAccent,
                                    ),
                                )
                                Text(
                                    text = stringResource(R.string.ear_cal_threshold_fmt, currentThreshold),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        color = colors.textSecondary,
                                    ),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (testState.isPlaying) {
                                        player.stop()
                                    } else {
                                        startToneAtCurrentStep()
                                    }
                                },
                                modifier = Modifier.heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (testState.isPlaying) colors.signalClean else colors.borderActive,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = if (testState.isPlaying) {
                                        stringResource(R.string.tool_test_stop)
                                    } else {
                                        stringResource(R.string.ear_cal_play_tone)
                                    },
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (testState.isPlaying) colors.signalClean else colors.ionAccent,
                                    ),
                                )
                            }
                        }

                        // Quick -3 dB / +3 dB buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    updateThreshold(currentThreshold - 3f)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.borderHairline),
                            ) {
                                Text(
                                    text = stringResource(R.string.ear_cal_quieter_btn),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                    ),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    updateThreshold(currentThreshold + 3f)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.borderActive),
                            ) {
                                Text(
                                    text = stringResource(R.string.ear_cal_louder_btn),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.ionAccent,
                                    ),
                                )
                            }
                        }

                        Slider(
                            value = currentThreshold,
                            onValueChange = { updateThreshold(it.roundToInt().toFloat()) },
                            valueRange = EarCalibrationMath.MIN_THRESHOLD_DB..EarCalibrationMath.MAX_THRESHOLD_DB,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.signalClean,
                                activeTrackColor = colors.signalClean,
                                inactiveTrackColor = colors.gridMinor,
                            ),
                        )

                        // Prev / Next step controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(
                                onClick = { goToStep(stepIndex - 1) },
                                enabled = stepIndex > 0,
                            ) {
                                Text(text = stringResource(R.string.ear_cal_prev_btn))
                            }
                            TextButton(
                                onClick = { goToStep(stepIndex + 1) },
                                enabled = stepIndex < anchors.lastIndex,
                            ) {
                                Text(
                                    text = stringResource(R.string.ear_cal_next_btn),
                                    color = if (stepIndex < anchors.lastIndex) colors.ionAccent else colors.textMuted,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.borderHairline)

                // Live 31-band ear compensation curve preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ear_cal_preview_label),
                        style = SpaceMonoTabularStyle.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textMuted,
                        ),
                    )
                    Text(
                        text = String.format(Locale.US, "%+.1f .. %+.1f dB", minGain, maxGain),
                        style = SpaceMonoTabularStyle.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.signalClean,
                        ),
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f
                    drawLine(
                        color = colors.gridMajor,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = 1f,
                    )
                    val path = Path()
                    previewGains31.forEachIndexed { idx, gain ->
                        val x = (idx.toFloat() / (previewGains31.size - 1).toFloat()) * w
                        val y = (0.5f - (gain / 10f)) * h
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = colors.signalClean,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                if (hasSavedCalibration) {
                    TextButton(
                        onClick = {
                            player.stop()
                            onClearCalibration()
                            onDismiss()
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.ear_cal_clear_btn),
                            color = colors.danger,
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    player.stop()
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.autoeq_import_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    player.stop()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSaveCalibration(thresholds.toList(), previewGains31)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.signalClean,
                    contentColor = colors.onPrimaryAccent,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(text = stringResource(R.string.ear_cal_save_btn))
            }
        },
    )
}
