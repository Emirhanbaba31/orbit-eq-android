package com.orbiteq.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AbSlot
import com.orbiteq.app.dsp.BlindAbSessionEngine
import com.orbiteq.app.dsp.BlindAbVerdict
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.theme.LocalOrbitColors

@Composable
fun BlindAbTestDialog(
    initialBypassed: Boolean,
    onSetBlindBypass: (Boolean) -> Unit,
    onClearBlindBypass: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    var state by remember {
        mutableStateOf(BlindAbSessionEngine.createSession(originalBypassed = initialBypassed))
    }

    LaunchedEffect(state.currentRoundIndex, state.activeSlot, state.completed) {
        if (!state.completed) {
            onSetBlindBypass(BlindAbSessionEngine.isCurrentSlotBypassed(state))
        } else {
            onClearBlindBypass()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onClearBlindBypass()
        }
    }

    val summary = remember(state) {
        if (state.completed) BlindAbSessionEngine.summarize(state) else null
    }

    AlertDialog(
        onDismissRequest = {
            onClearBlindBypass()
            onDismiss()
        },
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = ControlShape,
        title = {
            Text(
                text = stringResource(R.string.blind_ab_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.blind_ab_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )

                if (summary == null) {
                    OrbitStatusChip(
                        text = stringResource(
                            R.string.blind_ab_round_fmt,
                            state.currentRoundIndex + 1,
                            state.rounds.size,
                        ),
                        accentColor = colors.textSecondary,
                    )

                    SegmentedRow(
                        options = listOf(
                            AbSlot.A to stringResource(R.string.blind_ab_slot_a),
                            AbSlot.B to stringResource(R.string.blind_ab_slot_b),
                        ),
                        selectedOption = state.activeSlot,
                        onSelect = { slot ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state = BlindAbSessionEngine.selectSlot(state, slot)
                        },
                        optionTestTag = { slot ->
                            when (slot) {
                                AbSlot.A -> "blind_ab_listen_a"
                                AbSlot.B -> "blind_ab_listen_b"
                            }
                        },
                        minHeight = 64.dp,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalButton(
                            text = stringResource(R.string.blind_ab_pick_a),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                state = BlindAbSessionEngine.commitChoice(state, AbSlot.A)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("blind_ab_pick_a"),
                        )
                        TonalButton(
                            text = stringResource(R.string.blind_ab_pick_b),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                state = BlindAbSessionEngine.commitChoice(state, AbSlot.B)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("blind_ab_pick_b"),
                        )
                    }
                } else {
                    val resultText = when (summary.verdict) {
                        BlindAbVerdict.PREFERS_ORBIT -> stringResource(
                            R.string.blind_ab_result_orbit_fmt,
                            summary.orbitWins,
                            summary.totalRounds,
                        )
                        BlindAbVerdict.PREFERS_BYPASS -> stringResource(
                            R.string.blind_ab_result_bypass_fmt,
                            summary.bypassWins,
                            summary.totalRounds,
                        )
                        BlindAbVerdict.TIE -> stringResource(
                            R.string.blind_ab_result_tie_fmt,
                            summary.orbitWins,
                            summary.bypassWins,
                        )
                    }
                    val paint = rememberSandPaint()
                    HorizontalDivider(color = colors.borderHairline)
                    Text(
                        text = resultText,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        summary.rounds.forEach { round ->
                            val pickedOrbit = (round.chosenSlot == AbSlot.A && round.slotAIsOrbit) ||
                                (round.chosenSlot == AbSlot.B && !round.slotAIsOrbit)
                            val badgeCorner = 10.dp
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(badgeCorner))
                                    .drawBehind {
                                        val cornerPx = badgeCorner.toPx()
                                        if (pickedOrbit) {
                                            slab(cornerPx)
                                            val lineWidth = (size.width - 14.dp.toPx()).coerceAtLeast(8.dp.toPx())
                                            sandLine(
                                                paint,
                                                Offset((size.width - lineWidth) / 2f, size.height - 6.dp.toPx()),
                                                lineWidth,
                                            )
                                        } else {
                                            cut(cornerPx)
                                            cutEdge(cornerPx)
                                        }
                                    }
                                    .padding(horizontal = 2.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (pickedOrbit) "EQ" else "Bypass",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pickedOrbit) colors.textPrimary else colors.textMuted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (summary != null) {
                MainButton(
                    text = stringResource(R.string.blind_ab_restart),
                    onClick = {
                        state = BlindAbSessionEngine.createSession(originalBypassed = state.originalBypassed)
                    },
                )
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.blind_ab_done),
                onClick = {
                    onClearBlindBypass()
                    onDismiss()
                },
                color = colors.textSecondary,
            )
        },
    )
}
