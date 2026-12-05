package com.orbiteq.app.dsp

import androidx.compose.runtime.Immutable
import kotlin.random.Random

enum class AbSlot {
    A,
    B,
}

@Immutable
data class BlindAbRound(
    val roundIndex: Int,
    val slotAIsOrbit: Boolean,
    val chosenSlot: AbSlot? = null,
)

enum class BlindAbVerdict {
    PREFERS_ORBIT,
    PREFERS_BYPASS,
    TIE,
}

@Immutable
data class BlindAbSummary(
    val totalRounds: Int,
    val orbitWins: Int,
    val bypassWins: Int,
    val verdict: BlindAbVerdict,
    val rounds: List<BlindAbRound>,
)

@Immutable
data class BlindAbState(
    val originalBypassed: Boolean,
    val rounds: List<BlindAbRound>,
    val currentRoundIndex: Int = 0,
    val activeSlot: AbSlot = AbSlot.A,
    val completed: Boolean = false,
)

object BlindAbSessionEngine {

    fun createSession(
        originalBypassed: Boolean,
        totalRounds: Int = 5,
        seed: Long = System.nanoTime(),
    ): BlindAbState {
        val count = totalRounds.coerceAtLeast(1)
        val rng = Random(seed)
        val rounds = List(count) { index ->
            BlindAbRound(
                roundIndex = index,
                slotAIsOrbit = rng.nextBoolean(),
            )
        }
        return BlindAbState(
            originalBypassed = originalBypassed,
            rounds = rounds,
            currentRoundIndex = 0,
            activeSlot = AbSlot.A,
            completed = false,
        )
    }

    fun isCurrentSlotBypassed(state: BlindAbState): Boolean {
        if (state.completed) return state.originalBypassed
        val currentRound = state.rounds.getOrNull(state.currentRoundIndex)
            ?: return state.originalBypassed
        return when (state.activeSlot) {
            AbSlot.A -> !currentRound.slotAIsOrbit
            AbSlot.B -> currentRound.slotAIsOrbit
        }
    }

    fun selectSlot(state: BlindAbState, slot: AbSlot): BlindAbState {
        if (state.completed) return state
        return state.copy(activeSlot = slot)
    }

    fun commitChoice(state: BlindAbState, chosen: AbSlot): BlindAbState {
        if (state.completed || state.currentRoundIndex !in state.rounds.indices) {
            return state
        }
        val updatedRounds = state.rounds.mapIndexed { idx, round ->
            if (idx == state.currentRoundIndex) round.copy(chosenSlot = chosen) else round
        }
        val nextIndex = state.currentRoundIndex + 1
        val isDone = nextIndex >= updatedRounds.size
        return state.copy(
            rounds = updatedRounds,
            currentRoundIndex = if (isDone) state.currentRoundIndex else nextIndex,
            activeSlot = AbSlot.A,
            completed = isDone,
        )
    }

    fun summarize(state: BlindAbState): BlindAbSummary {
        var orbitWins = 0
        var bypassWins = 0
        for (round in state.rounds) {
            val chosen = round.chosenSlot ?: continue
            val choseOrbit = (chosen == AbSlot.A && round.slotAIsOrbit) ||
                (chosen == AbSlot.B && !round.slotAIsOrbit)
            if (choseOrbit) {
                orbitWins++
            } else {
                bypassWins++
            }
        }
        val verdict = when {
            orbitWins > bypassWins -> BlindAbVerdict.PREFERS_ORBIT
            bypassWins > orbitWins -> BlindAbVerdict.PREFERS_BYPASS
            else -> BlindAbVerdict.TIE
        }
        return BlindAbSummary(
            totalRounds = state.rounds.size,
            orbitWins = orbitWins,
            bypassWins = bypassWins,
            verdict = verdict,
            rounds = state.rounds,
        )
    }
}
