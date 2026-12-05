package com.orbiteq.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AbSlot
import com.orbiteq.app.dsp.BlindAbSessionEngine
import com.orbiteq.app.dsp.BlindAbVerdict
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle

@Composable
fun BlindAbTestDialog(
    initialBypassed: Boolean,
    bypassMatchGainDb: Float,
    onSetBypassed: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    var state by remember {
        mutableStateOf(BlindAbSessionEngine.createSession(originalBypassed = initialBypassed))
    }

    LaunchedEffect(state.currentRoundIndex, state.activeSlot, state.completed) {
        if (!state.completed) {
            onSetBypassed(BlindAbSessionEngine.isCurrentSlotBypassed(state))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onSetBypassed(state.originalBypassed)
        }
    }

    val summary = remember(state) {
        if (state.completed) BlindAbSessionEngine.summarize(state) else null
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
                    imageVector = OrbitIcons.Headphones,
                    contentDescription = null,
                    tint = colors.ionAccent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.blind_ab_title),
                    style = MaterialTheme.typography.titleLarge.copy(color = colors.textPrimary),
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.blind_ab_desc),
                    style = MaterialTheme.typography.bodySmall.copy(color = colors.textSecondary),
                )

                if (summary == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OrbitStatusChip(
                            text = stringResource(
                                R.string.blind_ab_round_fmt,
                                state.currentRoundIndex + 1,
                                state.rounds.size,
                            ),
                            accentColor = colors.ionAccent,
                        )
                        if (bypassMatchGainDb.isFinite() && bypassMatchGainDb < -0.05f) {
                            Text(
                                text = String.format(java.util.Locale.US, "MATCH %+.1f dB", bypassMatchGainDb),
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.signalClean,
                                ),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BlindAbSlotTile(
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
                        BlindAbSlotTile(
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

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                state = BlindAbSessionEngine.commitChoice(state, AbSlot.A)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("blind_ab_pick_a"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.blind_ab_pick_a),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            )
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                state = BlindAbSessionEngine.commitChoice(state, AbSlot.B)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("blind_ab_pick_b"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.blind_ab_pick_b),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderActive, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = OrbitIcons.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.signalClean,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = resultText,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                    ),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                summary.rounds.forEach { round ->
                                    val pickedOrbit = (round.chosenSlot == AbSlot.A && round.slotAIsOrbit) ||
                                        (round.chosenSlot == AbSlot.B && !round.slotAIsOrbit)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (pickedOrbit) {
                                                    colors.ionAccent.copy(alpha = 0.16f)
                                                } else {
                                                    colors.surfaceElevated
                                                },
                                            )
                                            .border(
                                                1.dp,
                                                if (pickedOrbit) colors.ionAccent else colors.borderHairline,
                                                RoundedCornerShape(8.dp),
                                            )
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (pickedOrbit) "EQ" else "BYP",
                                            style = SpaceMonoTabularStyle.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (pickedOrbit) colors.ionAccent else colors.textMuted,
                                            ),
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (summary != null) {
                OutlinedButton(
                    onClick = {
                        state = BlindAbSessionEngine.createSession(originalBypassed = state.originalBypassed)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.borderActive),
                ) {
                    Text(
                        text = stringResource(R.string.blind_ab_restart),
                        color = colors.textPrimary,
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderHairline),
            ) {
                Text(
                    text = stringResource(R.string.blind_ab_done),
                    color = colors.textSecondary,
                )
            }
        },
    )
}

@Composable
private fun BlindAbSlotTile(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.ionAccent.copy(alpha = 0.16f) else colors.surface)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.ionAccent else colors.borderHairline,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                color = if (selected) colors.ionAccent else colors.textPrimary,
            ),
            textAlign = TextAlign.Center,
        )
    }
}
