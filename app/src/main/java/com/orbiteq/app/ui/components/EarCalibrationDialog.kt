package com.orbiteq.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.orbiteq.app.dsp.EarCalibrationMath
import com.orbiteq.app.service.HeadphoneAudioTestPlayer
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun EarCalibrationDialog(
    initialThresholdsDb: List<Float>,
    hasSavedCalibration: Boolean,
    onSaveCalibration: (thresholdsDb: List<Float>, gains31Db: List<Float>) -> Unit,
    onClearCalibration: () -> Unit,
    onDismiss: () -> Unit,
    onEnterCalibrationBypass: () -> Unit = {},
    onExitCalibrationBypass: () -> Unit = {},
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
        onEnterCalibrationBypass()
        onDispose {
            player.stop()
            onExitCalibrationBypass()
        }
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
        String.format(Locale.getDefault(), "%.0f kHz", currentFreq / 1000f)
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
        shape = ControlShape,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ear_cal_dialog_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                OrbitStatusChip(
                    text = "${stepIndex + 1} / ${anchors.size}",
                    accentColor = colors.primaryAccent,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(colors.gridMajor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((stepIndex + 1).toFloat() / anchors.size.toFloat())
                            .background(colors.primaryAccent),
                    )
                }

                HorizontalDivider(color = colors.borderHairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = freqLabel,
                            style = ReadoutStyle.copy(
                                fontSize = MaterialTheme.typography.titleLarge.fontSize,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colors.primaryAccent,
                        )
                        Text(
                            text = stringResource(R.string.ear_cal_threshold_fmt, currentThreshold),
                            style = ReadoutStyle.copy(
                                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                            ),
                            color = colors.textSecondary,
                        )
                    }
                    TonalButton(
                        text = if (testState.isPlaying) {
                            stringResource(R.string.tool_test_stop)
                        } else {
                            stringResource(R.string.ear_cal_play_tone)
                        },
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (testState.isPlaying) player.stop() else startToneAtCurrentStep()
                        },
                        color = if (testState.isPlaying) colors.danger else colors.primaryAccent,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    TonalButton(
                        text = stringResource(R.string.ear_cal_quieter_btn),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            updateThreshold(currentThreshold - 3f)
                        },
                        modifier = Modifier.weight(1f),
                        color = colors.textPrimary,
                    )
                    TonalButton(
                        text = stringResource(R.string.ear_cal_louder_btn),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            updateThreshold(currentThreshold + 3f)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                AppSlider(
                    value = currentThreshold,
                    onValueChange = { updateThreshold(it.roundToInt().toFloat()) },
                    valueRange = EarCalibrationMath.MIN_THRESHOLD_DB..EarCalibrationMath.MAX_THRESHOLD_DB,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StepWordAction(
                        text = stringResource(R.string.ear_cal_prev_btn),
                        enabled = stepIndex > 0,
                        onClick = { goToStep(stepIndex - 1) },
                    )
                    StepWordAction(
                        text = stringResource(R.string.ear_cal_next_btn),
                        enabled = stepIndex < anchors.lastIndex,
                        onClick = { goToStep(stepIndex + 1) },
                    )
                }

                HorizontalDivider(color = colors.borderHairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ear_cal_preview_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                    Text(
                        text = String.format(Locale.getDefault(), "%+.1f .. %+.1f dB", minGain, maxGain),
                        style = ReadoutStyle.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.primaryAccent,
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f
                    drawLine(
                        color = colors.gridMajor,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val path = Path()
                    previewGains31.forEachIndexed { idx, gain ->
                        val x = (idx.toFloat() / (previewGains31.size - 1).toFloat()) * w
                        val y = (0.5f - (gain / 10f)) * h
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = colors.primaryAccent,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                if (hasSavedCalibration) {
                    TonalButton(
                        text = stringResource(R.string.ear_cal_clear_btn),
                        onClick = {
                            player.stop()
                            onClearCalibration()
                            onDismiss()
                        },
                        color = colors.danger,
                    )
                }
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.autoeq_import_cancel),
                onClick = {
                    player.stop()
                    onDismiss()
                },
                color = colors.textSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    player.stop()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSaveCalibration(thresholds.toList(), previewGains31)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
                shape = ControlShape,
            ) {
                Text(text = stringResource(R.string.ear_cal_save_btn))
            }
        },
    )
}

@Composable
private fun StepWordAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.primaryAccent else colors.textMuted,
        )
    }
}
