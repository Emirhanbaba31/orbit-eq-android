package com.orbiteq.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AbSlot
import com.orbiteq.app.dsp.TasteAnswer
import com.orbiteq.app.dsp.TasteTuner
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.ui.formatSignedDbWithUnit
import com.orbiteq.app.ui.theme.LocalOrbitColors

/** Plays pairs of sounds over the user's own music and learns from the answers which balance they like. */
@Composable
fun TasteTestDialog(
    /** Why nothing can be compared right now, or null. */
    @StringRes obstacle: Int?,
    onProbe: (TasteProbe?) -> Unit,
    onSave: (PersonalTaste) -> Unit,
    onDismiss: () -> Unit,
    newTuner: () -> TasteTuner = { TasteTuner() },
) {
    val tuner = rememberSaveable(saver = Saver({ it.save() }, TasteTuner::restore)) { newTuner() }
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    var round by remember { mutableIntStateOf(tuner.answered) }
    var enough by rememberSaveable { mutableStateOf(false) }
    val result = if (enough || round >= TasteTuner.ROUNDS) remember { tuner.result().rounded() } else null

    DisposableEffect(Unit) { onDispose { onProbe(null) } }

    fun answer(answer: TasteAnswer) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        tuner.answer(answer)
        round = tuner.answered
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = ControlShape,
        title = {
            Text(
                stringResource(if (result == null) R.string.taste_test_title else R.string.taste_test_result_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (result == null) {
                    TasteQuestion(tuner, round, obstacle, onProbe, ::answer)
                } else {
                    // Hear the result while reading it.
                    LaunchedEffect(result, obstacle) { onProbe(if (obstacle == null) TasteProbe(result, result) else null) }
                    Text(
                        stringResource(R.string.taste_test_result_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    LabelledValue(stringResource(R.string.auto_profile_param_sub), formatSignedDbWithUnit(result.bassDb))
                    LabelledValue(stringResource(R.string.auto_profile_param_vocal), formatSignedDbWithUnit(result.vocalDb))
                    LabelledValue(stringResource(R.string.auto_profile_param_air), formatSignedDbWithUnit(result.trebleDb))
                }
            }
        },
        confirmButton = {
            if (result != null) {
                MainButton(
                    text = stringResource(R.string.taste_test_save),
                    onClick = { onSave(result) },
                    modifier = Modifier.testTag("taste_test_save"),
                )
            } else if (round >= ENOUGH_ANSWERS) {
                TonalButton(
                    text = stringResource(R.string.taste_test_finish),
                    onClick = { enough = true },
                    modifier = Modifier.testTag("taste_test_finish"),
                )
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.taste_test_cancel),
                onClick = onDismiss,
                color = colors.textSecondary,
            )
        },
    )
}

@Composable
private fun TasteQuestion(
    tuner: TasteTuner,
    round: Int,
    @StringRes obstacle: Int?,
    onProbe: (TasteProbe?) -> Unit,
    onAnswer: (TasteAnswer) -> Unit,
) = key(round) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    var slot by remember { mutableStateOf(AbSlot.A) }
    var heardBoth by remember { mutableStateOf(false) }
    val pair = tuner.pair

    LaunchedEffect(slot, obstacle) {
        onProbe(
            when {
                obstacle != null -> null
                slot == AbSlot.A -> TasteProbe(pair.a, pair.b)
                else -> TasteProbe(pair.b, pair.a)
            },
        )
        if (slot == AbSlot.B && obstacle == null) heardBoth = true
    }

    Text(
        stringResource(R.string.taste_test_desc),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
    )
    val paint = rememberSandPaint()
    val bar = remember { Path() }
    val progress = (round / TasteTuner.ROUNDS.toFloat()).coerceIn(0f, 1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        val corner = size.height / 2f
        cut(corner)
        val fillW = size.width * progress
        if (fillW > 0f) {
            bar.rewind()
            bar.addRoundRect(
                RoundRect(
                    Rect(Offset.Zero, Size(fillW, size.height)),
                    CornerRadius(minOf(corner, fillW / 2f)),
                ),
            )
            clipPath(bar) {
                with(paint) { sand(Offset.Zero, Size(fillW, size.height)) }
            }
        }
        cutEdge(corner)
    }
    Text(
        stringResource(R.string.taste_test_round_fmt, round + 1, TasteTuner.ROUNDS),
        style = MaterialTheme.typography.labelMedium,
        color = colors.textMuted,
    )
    SegmentedRow(
        options = listOf(
            AbSlot.A to stringResource(R.string.blind_ab_slot_a),
            AbSlot.B to stringResource(R.string.blind_ab_slot_b),
        ),
        selectedOption = slot,
        onSelect = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            slot = it
        },
        optionTestTag = { "taste_listen_${it.name.lowercase()}" },
        minHeight = 64.dp,
    )
    Text(
        text = stringResource(
            obstacle ?: if (heardBoth) R.string.taste_test_which else R.string.taste_test_hear_both,
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = if (obstacle == null) colors.textPrimary else colors.danger,
    )
    val canAnswer = obstacle == null && heardBoth
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            TasteAnswer.A to stringResource(R.string.taste_test_pick_a),
            TasteAnswer.SAME to stringResource(R.string.taste_test_same),
            TasteAnswer.B to stringResource(R.string.taste_test_pick_b),
        ).forEach { (answer, label) ->
            TonalButton(
                text = label,
                onClick = { onAnswer(answer) },
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp)
                    .testTag("taste_pick_${answer.name.lowercase()}"),
                enabled = canAnswer,
            )
        }
    }
}

private fun PersonalTaste.rounded(): PersonalTaste {
    fun half(v: Float) = Math.round(v * 2f) / 2f
    return PersonalTaste(half(bassDb), half(vocalDb), half(trebleDb))
}

private const val ENOUGH_ANSWERS = 8
