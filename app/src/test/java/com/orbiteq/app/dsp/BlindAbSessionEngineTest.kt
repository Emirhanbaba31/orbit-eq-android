package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlindAbSessionEngineTest {

    @Test
    fun deterministicSeedingProducesIdenticalRoundsAndPreservesOriginalBypassed() {
        val sessionA = BlindAbSessionEngine.createSession(
            originalBypassed = true,
            totalRounds = 5,
            seed = 42L,
        )
        val sessionB = BlindAbSessionEngine.createSession(
            originalBypassed = true,
            totalRounds = 5,
            seed = 42L,
        )
        val sessionC = BlindAbSessionEngine.createSession(
            originalBypassed = false,
            totalRounds = 5,
            seed = 99999L,
        )

        assertEquals(5, sessionA.rounds.size)
        assertEquals(sessionA.rounds, sessionB.rounds)
        assertTrue(sessionA.originalBypassed)
        assertFalse(sessionC.originalBypassed)
        assertEquals(0, sessionA.currentRoundIndex)
        assertEquals(AbSlot.A, sessionA.activeSlot)
        assertFalse(sessionA.completed)
        assertEquals((0 until 5).toList(), sessionA.rounds.map { it.roundIndex })
        assertTrue(sessionA.rounds.all { it.chosenSlot == null })
    }

    @Test
    fun isCurrentSlotBypassedFollowsFullTruthTable() {
        val orbitInAState = BlindAbState(
            originalBypassed = false,
            rounds = listOf(BlindAbRound(roundIndex = 0, slotAIsOrbit = true)),
            currentRoundIndex = 0,
            activeSlot = AbSlot.A,
        )
        // Slot A is ORBIT -> listening to A means NOT bypassed
        assertFalse(BlindAbSessionEngine.isCurrentSlotBypassed(orbitInAState))
        // Slot B is Bypass -> listening to B means bypassed
        assertTrue(
            BlindAbSessionEngine.isCurrentSlotBypassed(
                BlindAbSessionEngine.selectSlot(orbitInAState, AbSlot.B),
            ),
        )

        val bypassInAState = BlindAbState(
            originalBypassed = true,
            rounds = listOf(BlindAbRound(roundIndex = 0, slotAIsOrbit = false)),
            currentRoundIndex = 0,
            activeSlot = AbSlot.A,
        )
        // Slot A is Bypass -> listening to A means bypassed
        assertTrue(BlindAbSessionEngine.isCurrentSlotBypassed(bypassInAState))
        // Slot B is ORBIT -> listening to B means NOT bypassed
        assertFalse(
            BlindAbSessionEngine.isCurrentSlotBypassed(
                BlindAbSessionEngine.selectSlot(bypassInAState, AbSlot.B),
            ),
        )
    }

    @Test
    fun commitChoiceAdvancesRoundsResetsActiveSlotAndCompletesSession() {
        var state = BlindAbState(
            originalBypassed = true,
            rounds = listOf(
                BlindAbRound(roundIndex = 0, slotAIsOrbit = true),
                BlindAbRound(roundIndex = 1, slotAIsOrbit = false),
                BlindAbRound(roundIndex = 2, slotAIsOrbit = true),
            ),
            currentRoundIndex = 0,
            activeSlot = AbSlot.A,
        )

        state = BlindAbSessionEngine.selectSlot(state, AbSlot.B)
        assertEquals(AbSlot.B, state.activeSlot)

        // Round 0: choose A (ORBIT)
        state = BlindAbSessionEngine.commitChoice(state, AbSlot.A)
        assertEquals(1, state.currentRoundIndex)
        assertEquals(AbSlot.A, state.activeSlot)
        assertFalse(state.completed)
        assertEquals(AbSlot.A, state.rounds[0].chosenSlot)

        // Round 1: switch to B, choose B (ORBIT)
        state = BlindAbSessionEngine.selectSlot(state, AbSlot.B)
        state = BlindAbSessionEngine.commitChoice(state, AbSlot.B)
        assertEquals(2, state.currentRoundIndex)
        assertEquals(AbSlot.A, state.activeSlot)
        assertFalse(state.completed)
        assertEquals(AbSlot.B, state.rounds[1].chosenSlot)

        // Round 2 (final): choose B (Bypass)
        state = BlindAbSessionEngine.commitChoice(state, AbSlot.B)
        assertTrue(state.completed)
        assertEquals(AbSlot.A, state.activeSlot)
        assertEquals(AbSlot.B, state.rounds[2].chosenSlot)
        assertTrue(state.originalBypassed)
        // Once completed, isCurrentSlotBypassed restores originalBypassed
        assertTrue(BlindAbSessionEngine.isCurrentSlotBypassed(state))

        // Further slot selection or commit calls are no-ops after completion
        val afterExtra = BlindAbSessionEngine.commitChoice(
            BlindAbSessionEngine.selectSlot(state, AbSlot.B),
            AbSlot.A,
        )
        assertEquals(state, afterExtra)
    }

    @Test
    fun summarizeComputesOrbitWinBypassWinAndTieVerdicts() {
        val orbitWinsState = BlindAbState(
            originalBypassed = false,
            rounds = listOf(
                BlindAbRound(0, slotAIsOrbit = true, chosenSlot = AbSlot.A),   // ORBIT
                BlindAbRound(1, slotAIsOrbit = false, chosenSlot = AbSlot.B),  // ORBIT
                BlindAbRound(2, slotAIsOrbit = true, chosenSlot = AbSlot.B),   // BYPASS
                BlindAbRound(3, slotAIsOrbit = false, chosenSlot = AbSlot.B),  // ORBIT
            ),
            completed = true,
        )
        val orbitSummary = BlindAbSessionEngine.summarize(orbitWinsState)
        assertEquals(4, orbitSummary.totalRounds)
        assertEquals(3, orbitSummary.orbitWins)
        assertEquals(1, orbitSummary.bypassWins)
        assertEquals(BlindAbVerdict.PREFERS_ORBIT, orbitSummary.verdict)

        val bypassWinsState = BlindAbState(
            originalBypassed = false,
            rounds = listOf(
                BlindAbRound(0, slotAIsOrbit = true, chosenSlot = AbSlot.B),   // BYPASS
                BlindAbRound(1, slotAIsOrbit = false, chosenSlot = AbSlot.A),  // BYPASS
                BlindAbRound(2, slotAIsOrbit = true, chosenSlot = AbSlot.A),   // ORBIT
            ),
            completed = true,
        )
        val bypassSummary = BlindAbSessionEngine.summarize(bypassWinsState)
        assertEquals(3, bypassSummary.totalRounds)
        assertEquals(1, bypassSummary.orbitWins)
        assertEquals(2, bypassSummary.bypassWins)
        assertEquals(BlindAbVerdict.PREFERS_BYPASS, bypassSummary.verdict)

        val tieState = BlindAbState(
            originalBypassed = false,
            rounds = listOf(
                BlindAbRound(0, slotAIsOrbit = true, chosenSlot = AbSlot.A),   // ORBIT
                BlindAbRound(1, slotAIsOrbit = true, chosenSlot = AbSlot.B),   // BYPASS
                BlindAbRound(2, slotAIsOrbit = false, chosenSlot = AbSlot.B),  // ORBIT
                BlindAbRound(3, slotAIsOrbit = false, chosenSlot = AbSlot.A),  // BYPASS
            ),
            completed = true,
        )
        val tieSummary = BlindAbSessionEngine.summarize(tieState)
        assertEquals(4, tieSummary.totalRounds)
        assertEquals(2, tieSummary.orbitWins)
        assertEquals(2, tieSummary.bypassWins)
        assertEquals(BlindAbVerdict.TIE, tieSummary.verdict)
    }
}
