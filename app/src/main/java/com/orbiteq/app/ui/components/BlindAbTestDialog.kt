package com.orbiteq.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
                modifier = Modifier.fillMaxWidth(),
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
                        accentColor = colors.primaryAccent,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BlindAbSlotWord(
                            label = stringResource(R.string.blind_ab_slot_a),
                            selected = state.activeSlot == AbSlot.A,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("blind_ab_listen_a"),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                state = BlindAbSessionEngine.selectSlot(state, AbSlot.A)
                            },
                        )
                        BlindAbSlotWord(
                            label = stringResource(R.string.blind_ab_slot_b),
                            selected = state.activeSlot == AbSlot.B,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("blind_ab_listen_b"),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                state = BlindAbSessionEngine.selectSlot(state, AbSlot.B)
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("blind_ab_pick_a")
                                .clickable(role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    state = BlindAbSessionEngine.commitChoice(state, AbSlot.A)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.blind_ab_pick_a),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primaryAccent,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("blind_ab_pick_b")
                                .clickable(role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    state = BlindAbSessionEngine.commitChoice(state, AbSlot.B)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.blind_ab_pick_b),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primaryAccent,
                                textAlign = TextAlign.Center,
                            )
                        }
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
                    HorizontalDivider(color = colors.borderHairline)
                    Text(
                        text = resultText,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        summary.rounds.forEach { round ->
                            val pickedOrbit = (round.chosenSlot == AbSlot.A && round.slotAIsOrbit) ||
                                (round.chosenSlot == AbSlot.B && !round.slotAIsOrbit)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .drawBehind {
                                        drawLine(
                                            color = if (pickedOrbit) colors.primaryAccent else colors.gridMajor,
                                            start = Offset(0f, size.height - 2.dp.toPx()),
                                            end = Offset(size.width, size.height - 2.dp.toPx()),
                                            strokeWidth = if (pickedOrbit) 3.dp.toPx() else 1.dp.toPx(),
                                        )
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (pickedOrbit) "EQ" else "Bypass",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (pickedOrbit) colors.primaryAccent else colors.textMuted,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (summary != null) {
                Button(
                    onClick = {
                        state = BlindAbSessionEngine.createSession(originalBypassed = state.originalBypassed)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = ControlShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent,
                    ),
                ) {
                    Text(text = stringResource(R.string.blind_ab_restart))
                }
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

@Composable
private fun BlindAbSlotWord(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .drawBehind {
                drawLine(
                    color = if (selected) colors.primaryAccent else colors.gridMajor,
                    start = Offset(0f, size.height - 2.dp.toPx()),
                    end = Offset(size.width, size.height - 2.dp.toPx()),
                    strokeWidth = if (selected) 4.dp.toPx() else 1.dp.toPx(),
                )
            }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.primaryAccent else colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
