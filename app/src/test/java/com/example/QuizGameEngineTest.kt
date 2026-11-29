package com.example

import com.example.model.BuzzerGateMode
import com.example.model.BuzzerVisualState
import com.example.model.GameResultStatus
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.network.QuizGameEngine
import com.example.network.RoomCodeUtil
import com.example.network.TimeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizGameEngineTest {

    private class FakeClock(var nowMs: Long = 1000L) : TimeProvider {
        override fun elapsedRealtime(): Long = nowMs
    }

    @Test
    fun `buzzer follows 5s green then 3s red cooldown while unlocking other players immediately`() {
        val clock = FakeClock(1000L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.BLUE)

        val initSnap = engine.snapshot()
        assertEquals(BuzzerVisualState.READY_GRAY, initSnap.visualStateForPlayer("p1").first)
        assertEquals(BuzzerVisualState.READY_GRAY, initSnap.visualStateForPlayer("p2").first)

        val (accepted1, snap1) = engine.buzz("p1")
        assertTrue(accepted1)
        assertEquals(BuzzerVisualState.ANSWERING_GREEN, snap1.visualStateForPlayer("p1").first)
        assertEquals(5000L, snap1.visualStateForPlayer("p1").second)
        assertEquals(BuzzerVisualState.LOCKED_RED, snap1.visualStateForPlayer("p2").first)

        clock.nowMs = 3500L
        val (accepted2During, _) = engine.buzz("p2")
        assertFalse(accepted2During)

        clock.nowMs = 6000L
        val (_, snapAfter5s) = engine.tick()
        assertEquals(BuzzerVisualState.COOLDOWN_RED, snapAfter5s.visualStateForPlayer("p1").first)
        assertEquals(3000L, snapAfter5s.visualStateForPlayer("p1").second)
        assertEquals(BuzzerVisualState.READY_GRAY, snapAfter5s.visualStateForPlayer("p2").first)

        clock.nowMs = 7000L
        val (p1CooldownBuzz, _) = engine.buzz("p1")
        assertFalse(p1CooldownBuzz)

        val (p2ValidBuzz, snapP2) = engine.buzz("p2")
        assertTrue(p2ValidBuzz)
        assertEquals(BuzzerVisualState.ANSWERING_GREEN, snapP2.visualStateForPlayer("p2").first)
        assertEquals(BuzzerVisualState.LOCKED_RED, snapP2.visualStateForPlayer("p1").first)
    }

    @Test
    fun `player returns to ready gray after 3s cooldown finishes`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "كريم", TeamSide.RED)

        engine.buzz("p1")
        clock.nowMs = 5000L
        val (_, cdSnap) = engine.tick()
        assertEquals(BuzzerVisualState.COOLDOWN_RED, cdSnap.visualStateForPlayer("p1").first)

        clock.nowMs = 8000L
        val (_, readySnap) = engine.tick()
        assertEquals(BuzzerVisualState.READY_GRAY, readySnap.visualStateForPlayer("p1").first)
    }

    @Test
    fun `scoring tracks player contributions and triggers auto win at +10 and auto loss at -10`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "يوسف", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "منى", TeamSide.BLUE)

        engine.adjustPlayerAndTeamScore("p1", 3)
        val mid = engine.adjustPlayerAndTeamScore("p1", -1)
        assertEquals(200, mid.teamRedScoreUnits)
        val p1 = mid.players.first { it.id == "p1" }
        assertEquals(200, p1.contributionUnits)
        assertEquals(2, p1.contributionCount)
        assertEquals(GameResultStatus.PLAYING, mid.resultStatus)

        val winSnap = engine.adjustPlayerAndTeamScore("p1", 8)
        assertEquals(1000, winSnap.teamRedScoreUnits)
        assertEquals(GameResultStatus.RED_WIN_SCORE, winSnap.resultStatus)

        engine.resetMatch()
        val loseSnap = engine.adjustPlayerAndTeamScore("p2", -10)
        assertEquals(-1000, loseSnap.teamBlueScoreUnits)
        assertEquals(GameResultStatus.BLUE_LOSE_NEGATIVE, loseSnap.resultStatus)
        assertEquals(TeamSide.RED, loseSnap.resultStatus.winningTeam())
    }

    @Test
    fun `room code round-trips local ipv4 addresses cleanly`() {
        val ips = listOf("192.168.43.1", "192.168.1.105", "10.0.2.15")
        for (ip in ips) {
            val code = RoomCodeUtil.ipToRoomCode(ip)
            val parsed = RoomCodeUtil.parseHostAndPort(code)
            assertEquals(ip, parsed?.first)
        }
    }

    @Test
    fun `client visualStateForPlayer overflows smoothly from 5s green into 3s red cooldown`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.BLUE)

        val (_, snap) = engine.buzz("p1")
        val (p1State, p1Rem) = snap.visualStateForPlayer("p1", 5100L)
        assertEquals(BuzzerVisualState.COOLDOWN_RED, p1State)
        assertEquals(2900L, p1Rem)

        val (p2State, _) = snap.visualStateForPlayer("p2", 5100L)
        assertEquals(BuzzerVisualState.READY_GRAY, p2State)
    }

    @Test
    fun `buzzOrder logs millisecond reaction deltas across simultaneous buzzes`() {
        val clock = FakeClock(1000L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("p3", "عمر", TeamSide.RED)

        val (ok1, _) = engine.buzz("p1")
        assertTrue(ok1)

        clock.nowMs = 1042L
        val (ok2, _) = engine.buzz("p2")
        assertFalse(ok2)

        clock.nowMs = 1118L
        val (ok3, snap3) = engine.buzz("p3")
        assertFalse(ok3)

        assertEquals(3, snap3.buzzOrder.size)
        assertEquals("p1", snap3.buzzOrder[0].playerId)
        assertEquals(0L, snap3.buzzOrder[0].deltaMs)
        assertEquals("p2", snap3.buzzOrder[1].playerId)
        assertEquals(42L, snap3.buzzOrder[1].deltaMs)
        assertEquals("p3", snap3.buzzOrder[2].playerId)
        assertEquals(118L, snap3.buzzOrder[2].deltaMs)
    }

    @Test
    fun `4-mode gate control and autoLockAfterTurn enforce exact team and all-lock rules`() {
        val clock = FakeClock(1000L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.BLUE)

        // LOCKED_ALL blocks everyone
        val lockedAll = engine.setGateMode(BuzzerGateMode.LOCKED_ALL)
        assertEquals(BuzzerVisualState.LOCKED_RED, lockedAll.visualStateForPlayer("p1").first)
        assertEquals(BuzzerVisualState.LOCKED_RED, lockedAll.visualStateForPlayer("p2").first)
        assertFalse(engine.buzz("p1").first)
        assertFalse(engine.buzz("p2").first)

        // RED_ONLY allows p1 and blocks p2
        val redOnly = engine.setGateMode(BuzzerGateMode.RED_ONLY)
        assertEquals(BuzzerVisualState.READY_GRAY, redOnly.visualStateForPlayer("p1").first)
        assertEquals(BuzzerVisualState.LOCKED_RED, redOnly.visualStateForPlayer("p2").first)
        assertFalse(engine.buzz("p2").first)
        assertTrue(engine.buzz("p1").first)

        // Enable autoLockAfterTurn -> once p1 finishes 5s, gate automatically switches to LOCKED_ALL
        engine.setAutoLockAfterTurn(true)
        clock.nowMs = 6000L
        val (_, autoLockedSnap) = engine.tick()
        assertEquals(BuzzerGateMode.LOCKED_ALL, autoLockedSnap.gateMode)
        assertEquals(BuzzerVisualState.LOCKED_RED, autoLockedSnap.visualStateForPlayer("p2").first)

        // OPEN_ALL reopens
        val reopened = engine.setGateMode(BuzzerGateMode.OPEN_ALL)
        assertEquals(BuzzerGateMode.OPEN_ALL, reopened.gateMode)
        assertEquals(BuzzerVisualState.READY_GRAY, reopened.visualStateForPlayer("p2").first)
    }

    @Test
    fun `split points and pool consistency keep player contributions aligned with team score`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("r2", "عمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("r3", "علي", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        // Split 1 point (+100 units) across 3 RED players -> 34 + 33 + 33 = 100
        val (splitOk, snapSplit) = engine.splitPointsAcrossPlayers(
            team = TeamSide.RED,
            playerIds = listOf("r1", "r2", "r3"),
            totalUnits = 100,
            addToTeamScore = true
        )
        assertTrue(splitOk)
        assertEquals(100, snapSplit.teamRedScoreUnits)
        assertEquals(100, snapSplit.assignedContributionSumUnits(TeamSide.RED))
        assertEquals(0, snapSplit.unassignedTeamUnits(TeamSide.RED))
        assertEquals(34, snapSplit.players.first { it.id == "r1" }.contributionUnits)
        assertEquals(33, snapSplit.players.first { it.id == "r2" }.contributionUnits)
        assertEquals(33, snapSplit.players.first { it.id == "r3" }.contributionUnits)

        // Cannot attribute from pool when unassigned == 0 (prevents 10 pts player when team has 1 pt!)
        val (illegalPool, _) = engine.assignContributionFromTeamPool("r1", 100)
        assertFalse(illegalPool)

        // Add +200 directly to RED team -> unassigned == +200 -> attribute +100 to r1 -> valid!
        engine.adjustTeamOnlyScoreUnits(TeamSide.RED, 200)
        val (validPool, snapPool) = engine.assignContributionFromTeamPool("r1", 100)
        assertTrue(validPool)
        assertEquals(300, snapPool.teamRedScoreUnits)
        assertEquals(134, snapPool.players.first { it.id == "r1" }.contributionUnits)
        assertEquals(100, snapPool.unassignedTeamUnits(TeamSide.RED))

        // Deducting -200 from RED team directly trims unassigned (100) first, then trims 100 across contributors!
        val afterTeamDeduct = engine.adjustTeamOnlyScoreUnits(TeamSide.RED, -200)
        assertEquals(100, afterTeamDeduct.teamRedScoreUnits)
        assertTrue(afterTeamDeduct.assignedContributionSumUnits(TeamSide.RED) <= afterTeamDeduct.teamRedScoreUnits)

        // Undo restores exact state before team deduction!
        val afterUndo = engine.undoLastScore()
        assertEquals(300, afterUndo.teamRedScoreUnits)
        assertEquals(134, afterUndo.players.first { it.id == "r1" }.contributionUnits)
        assertEquals(TeamSide.RED, afterUndo.leadingTeam())
        assertEquals(300, afterUndo.leadMarginUnits())
        assertEquals("r1", afterUndo.mvpPlayer()?.id)
        assertEquals("+1.34", ScoreMath.formatUnits(afterUndo.mvpPlayer()!!.contributionUnits))
        assertNull(QuizGameEngine(timeProvider = clock).snapshot().leadingTeam())
    }
}
