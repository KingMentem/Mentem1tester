package com.example

import com.example.model.BuzzerVisualState
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.MatchPhase
import com.example.model.TeamSide
import com.example.model.TieResolutionAction
import com.example.network.QuizGameEngine
import com.example.network.TimeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FairBuzzerTest {

    private class FakeClock(initialMs: Long = 1_000L) : TimeProvider {
        var nowNs: Long = initialMs * 1_000_000L
        var nowMs: Long
            get() = nowNs / 1_000_000L
            set(value) {
                nowNs = value * 1_000_000L
            }

        override fun elapsedRealtime(): Long = nowNs / 1_000_000L
        override fun nanoTime(): Long = nowNs
    }

    @Test
    fun `later packet with earlier touch timestamp wins inside decision window`() {
        val clock = FakeClock(1_000L)
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("a", "علي", TeamSide.RED)
        engine.registerOrReconnectPlayer("b", "نور", TeamSide.BLUE)

        // Player A pressed at 1012 ms, arrived first at 1015 ms (RTT 6 ms -> minLatency 0)
        clock.nowNs = 1_015_000_000L
        val (queuedA, pendingSnap) = engine.buzz(
            playerId = "a",
            tTouchHostNs = 1_012_000_000L,
            sessionRttNs = 6_000_000L
        )
        assertTrue(queuedA)
        assertNull(pendingSnap.activeResponderId)
        assertTrue(engine.isPendingWindowOpen())

        // Player B pressed EARLIER at 1000 ms, packet delayed by Wi-Fi and arrived at 1025 ms (RTT 20 ms -> minLatency 5 ms, latency 25 ms)
        clock.nowNs = 1_025_000_000L
        val (queuedB, _) = engine.buzz(
            playerId = "b",
            tTouchHostNs = 1_000_000_000L,
            sessionRttNs = 20_000_000L
        )
        assertTrue(queuedB)

        // Advance to end of 40 ms window opened at 1015 ms -> 1055 ms
        clock.nowNs = 1_055_000_000L
        val (transitioned, resolved) = engine.tick()
        assertTrue(transitioned)
        assertFalse(engine.isPendingWindowOpen())
        assertEquals("b", resolved.activeResponderId)
        assertTrue(resolved.techTie.isEmpty())
        assertEquals(listOf("b", "a"), resolved.buzzOrder.map { it.playerId })
        assertEquals(0L, resolved.buzzOrder[0].deltaMicros)
        assertEquals(12_000L, resolved.buzzOrder[1].deltaMicros)
        assertEquals("0.0 ms", resolved.buzzOrder[0].formattedDeltaMs())
        assertEquals("+12.0 ms", resolved.buzzOrder[1].formattedDeltaMs())
    }

    @Test
    fun `tie within tieMs across different teams triggers techTie and locks buzzers`() {
        val clock = FakeClock(1_000L)
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("g1", "عمر", TeamSide.GREEN)

        // RED touches at 1000.0 ms, arrives at 1005.0 ms
        clock.nowNs = 1_005_000_000L
        engine.buzz("r1", tTouchHostNs = 1_000_000_000L, sessionRttNs = 8_000_000L)

        // BLUE touches at 1003.4 ms (3.4 ms delta <= 8 ms default), arrives at 1010.0 ms
        clock.nowNs = 1_010_000_000L
        engine.buzz("b1", tTouchHostNs = 1_003_400_000L, sessionRttNs = 10_000_000L)

        // Close window
        clock.nowNs = 1_045_000_000L
        val (changed, tieSnap) = engine.tick()
        assertTrue(changed)
        assertNull(tieSnap.activeResponderId)
        assertEquals(listOf("r1", "b1"), tieSnap.techTie)
        assertEquals(3_400L, tieSnap.buzzOrder[1].deltaMicros)
        assertEquals("+3.4 ms", tieSnap.buzzOrder[1].formattedDeltaMs())

        // While tie is unresolved, everyone sees LOCKED_RED and g1 cannot buzz
        assertEquals(BuzzerVisualState.LOCKED_RED, tieSnap.visualStateForPlayer("g1").first)
        assertFalse(engine.buzz("g1", tTouchHostNs = 1_045_000_000L, sessionRttNs = 6_000_000L).first)
    }

    @Test
    fun `tie within tieMs on the same team picks the earlier teammate without techTie`() {
        val clock = FakeClock(2_000L)
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("r2", "خالد", TeamSide.RED)

        clock.nowNs = 2_006_000_000L
        engine.buzz("r1", tTouchHostNs = 2_000_000_000L, sessionRttNs = 10_000_000L)

        clock.nowNs = 2_009_000_000L
        engine.buzz("r2", tTouchHostNs = 2_002_500_000L, sessionRttNs = 10_000_000L)

        clock.nowNs = 2_046_000_000L
        val (_, snap) = engine.tick()
        assertTrue(snap.techTie.isEmpty())
        assertEquals("r1", snap.activeResponderId)
        assertEquals(BuzzerVisualState.ANSWERING_GREEN, snap.visualStateForPlayer("r1").first)
    }

    @Test
    fun `solo mode triggers techTie when two players tie within threshold`() {
        val clock = FakeClock(2_000L)
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.SOLO,
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("s1", "سارة", TeamSide.RED)
        engine.registerOrReconnectPlayer("s2", "منى", TeamSide.RED)

        clock.nowNs = 2_008_000_000L
        engine.buzz("s1", tTouchHostNs = 2_000_000_000L, sessionRttNs = 12_000_000L)

        clock.nowNs = 2_012_000_000L
        engine.buzz("s2", tTouchHostNs = 2_004_200_000L, sessionRttNs = 12_000_000L)

        clock.nowNs = 2_048_000_000L
        val (_, snap) = engine.tick()
        assertNull(snap.activeResponderId)
        assertEquals(listOf("s1", "s2"), snap.techTie)
    }

    @Test
    fun `referee resolveTie supports PICK_PLAYER and REOPEN`() {
        val clock = FakeClock(1_000L)
        val engine = QuizGameEngine(initialMatchPhase = MatchPhase.IN_MATCH, timeProvider = clock)
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        clock.nowNs = 1_005_000_000L
        engine.buzz("r1", tTouchHostNs = 1_000_000_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 1_007_000_000L
        engine.buzz("b1", tTouchHostNs = 1_002_000_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 1_045_000_000L
        engine.tick()

        // Referee awards turn to b1
        val picked = engine.resolveTie(TieResolutionAction.PICK_PLAYER, "b1")
        assertTrue(picked.techTie.isEmpty())
        assertEquals("b1", picked.activeResponderId)
        assertEquals(BuzzerVisualState.ANSWERING_GREEN, picked.visualStateForPlayer("b1").first)

        // Trigger another tie and REOPEN
        engine.nextQuestion()
        clock.nowNs = 2_005_000_000L
        engine.buzz("r1", tTouchHostNs = 2_000_000_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 2_007_000_000L
        engine.buzz("b1", tTouchHostNs = 2_002_000_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 2_045_000_000L
        engine.tick()

        val reopened = engine.resolveTie(TieResolutionAction.REOPEN)
        assertTrue(reopened.techTie.isEmpty())
        assertNull(reopened.activeResponderId)
        assertTrue(reopened.buzzOrder.isEmpty())
        assertEquals(BuzzerVisualState.READY_GRAY, reopened.visualStateForPlayer("r1").first)
    }

    @Test
    fun `implausible timestamps get clamped even with null RTT and cheater without valid touch does not win`() {
        val clock = FakeClock(5_000L)
        val engine = QuizGameEngine(initialMatchPhase = MatchPhase.IN_MATCH, timeProvider = clock)
        engine.registerOrReconnectPlayer("honest", "صادق", TeamSide.RED)
        engine.registerOrReconnectPlayer("cheater", "غشاش", TeamSide.BLUE)
        engine.startMatch()

        // Honest player synced with RTT = 10ms, touched at 5020ms, arrived at 5026ms
        clock.nowNs = 5_026_000_000L
        engine.buzz("honest", tTouchHostNs = 5_020_000_000L, sessionRttNs = 10_000_000L)

        // Pre-gate cheater claiming 4990ms (before gate opened at 5000ms), even with null RTT -> rejected
        clock.nowNs = 5_028_000_000L
        assertFalse(engine.buzz("cheater", tTouchHostNs = 4_990_000_000L, sessionRttNs = null).first)

        // Unsynced cheater without tTouch falls back to arrival (5030ms) -> loses to honest (5020ms)
        clock.nowNs = 5_030_000_000L
        engine.buzz("cheater", tTouchHostNs = null, sessionRttNs = null)

        clock.nowNs = 5_070_000_000L
        val (_, snap) = engine.tick()
        assertEquals("honest", snap.activeResponderId)

        // Verify direct clamping math against [minLatency, 600 ms]
        val arrival = 10_000_000_000L // 10,000 ms
        val rtt = 30_000_000L // 30 ms -> minLatency = 30/2 - 5 = 10 ms
        // Claiming 900 ms earlier (> 600 ms) clamps to 600 ms before arrival
        assertEquals(
            arrival - 600_000_000L,
            engine.sanitizeTouchTimestampNs(arrival, arrival - 900_000_000L, rtt)
        )
        // Claiming 2 ms latency (< 10 ms minLatency) clamps to minLatency (10 ms before arrival)
        assertEquals(
            arrival - 10_000_000L,
            engine.sanitizeTouchTimestampNs(arrival, arrival - 2_000_000L, rtt)
        )
        // Valid claim 25 ms before arrival stays exact
        assertEquals(
            arrival - 25_000_000L,
            engine.sanitizeTouchTimestampNs(arrival, arrival - 25_000_000L, rtt)
        )
        // When sessionRttNs is null and tTouch exists, clamp claimed latency to [0, 600 ms]
        assertEquals(
            arrival - 600_000_000L,
            engine.sanitizeTouchTimestampNs(arrival, arrival - 900_000_000L, null)
        )
        assertEquals(
            arrival,
            engine.sanitizeTouchTimestampNs(arrival, arrival + 20_000_000L, null)
        )
        assertEquals(
            arrival - 35_000_000L,
            engine.sanitizeTouchTimestampNs(arrival, arrival - 35_000_000L, null)
        )
        // When tTouch is null, fall back to arrival
        assertEquals(arrival, engine.sanitizeTouchTimestampNs(arrival, null, rtt))
    }

    @Test
    fun `fairness off resolves immediately on arrival and snapshot json roundtrips fairness and techTie`() {
        val clock = FakeClock(1_000L)
        val engine = QuizGameEngine(initialMatchPhase = MatchPhase.IN_MATCH, timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.BLUE)

        // Clamping check on setFairnessConfig
        val clamped = engine.setFairnessConfig(windowMs = 500L, tieMs = 1L, enabled = false)
        assertEquals(GameConstants.MAX_FAIRNESS_WINDOW_MS, clamped.fairness.windowMs)
        assertEquals(GameConstants.MIN_TIE_THRESHOLD_MS, clamped.fairness.tieMs)
        assertFalse(clamped.fairness.enabled)

        val (acceptedImmediate, immediateSnap) = engine.buzz("p1")
        assertTrue(acceptedImmediate)
        assertFalse(engine.isPendingWindowOpen())
        assertEquals("p1", immediateSnap.activeResponderId)

        // Enable fairness, create a tie, and verify full JSON round-trip
        engine.nextQuestion()
        engine.setFairnessConfig(windowMs = 50L, tieMs = 10L, enabled = true)
        clock.nowNs = 2_005_000_000L
        engine.buzz("p1", tTouchHostNs = 2_000_000_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 2_009_000_000L
        engine.buzz("p2", tTouchHostNs = 2_004_500_000L, sessionRttNs = 8_000_000L)
        clock.nowNs = 2_055_000_000L
        val (_, tieSnap) = engine.tick()

        val roundTrip = GameStateSnapshot.fromJsonString(tieSnap.toJsonString())
        assertEquals(FairnessConfig(windowMs = 50L, tieMs = 10L, enabled = true), roundTrip.fairness)
        assertEquals(listOf("p1", "p2"), roundTrip.techTie)
        assertEquals(4_500L, roundTrip.buzzOrder[1].deltaMicros)
    }
}
