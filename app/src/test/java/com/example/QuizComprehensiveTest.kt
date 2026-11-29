package com.example

import com.example.model.BuzzerGateMode
import com.example.model.BuzzerVisualState
import com.example.model.GameConstants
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

class QuizComprehensiveTest {

    private class FakeClock(var nowMs: Long = 1000L) : TimeProvider {
        override fun elapsedRealtime(): Long = nowMs
    }

    @Test
    fun `score math converts and formats positive negative and fractional units cleanly`() {
        assertEquals(0, ScoreMath.pointsToUnits(0.0))
        assertEquals(50, ScoreMath.pointsToUnits(0.5))
        assertEquals(33, ScoreMath.pointsToUnits(0.33))
        assertEquals(-150, ScoreMath.pointsToUnits(-1.5))
        assertEquals(1000, ScoreMath.pointsToUnits(10.0))

        assertEquals("0", ScoreMath.formatUnits(0))
        assertEquals("+0.5", ScoreMath.formatUnits(50))
        assertEquals("+0.34", ScoreMath.formatUnits(34))
        assertEquals("+1", ScoreMath.formatUnits(100))
        assertEquals("-1.5", ScoreMath.formatUnits(-150))
        assertEquals("2.5", ScoreMath.formatUnits(250, showPlus = false))
    }

    @Test
    fun `room code utility validates ip with port and rejects malformed entries`() {
        assertEquals("192.168.1.44" to GameConstants.SERVER_PORT, RoomCodeUtil.parseHostAndPort("192.168.1.44"))
        assertEquals("192.168.1.44" to 9123, RoomCodeUtil.parseHostAndPort("192.168.1.44:9123"))

        val code = RoomCodeUtil.ipToRoomCode("172.20.10.2")
        assertEquals("172.20.10.2" to GameConstants.SERVER_PORT, RoomCodeUtil.parseHostAndPort(code))

        assertNull(RoomCodeUtil.parseHostAndPort(""))
        assertNull(RoomCodeUtil.parseHostAndPort("   "))
        assertNull(RoomCodeUtil.parseHostAndPort("999.168.1.1"))
        assertNull(RoomCodeUtil.parseHostAndPort("not-a-valid-code!!"))
        assertNull(RoomCodeUtil.parseHostAndPort("0"))
    }

    @Test
    fun `split points from unassigned pool and negative split keep team consistency exact`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("r2", "عمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        // Add +2.0 directly to RED team (unassigned == +200)
        val afterTeam = engine.adjustTeamOnlyScoreUnits(TeamSide.RED, 200)
        assertEquals(200, afterTeam.unassignedTeamUnits(TeamSide.RED))

        // Reject allocating more than unassigned (+300 > +200)
        val (tooHigh, _) = engine.splitPointsAcrossPlayers(
            team = TeamSide.RED,
            playerIds = listOf("r1", "r2"),
            totalUnits = 300,
            addToTeamScore = false
        )
        assertFalse(tooHigh)

        // Distribute +200 from pool across r1, r2 (plus ignore b1 who is on BLUE!) -> 100 each, team stays 200
        val (okPoolSplit, afterPoolSplit) = engine.splitPointsAcrossPlayers(
            team = TeamSide.RED,
            playerIds = listOf("r1", "r2", "b1"),
            totalUnits = 200,
            addToTeamScore = false
        )
        assertTrue(okPoolSplit)
        assertEquals(200, afterPoolSplit.teamRedScoreUnits)
        assertEquals(0, afterPoolSplit.unassignedTeamUnits(TeamSide.RED))
        assertEquals(100, afterPoolSplit.players.first { it.id == "r1" }.contributionUnits)
        assertEquals(100, afterPoolSplit.players.first { it.id == "r2" }.contributionUnits)
        assertEquals(0, afterPoolSplit.players.first { it.id == "b1" }.contributionUnits)

        // Negative split of -100 across r1 & r2 adding to team -> -50 each, team drops to 100
        val (okNegSplit, afterNegSplit) = engine.splitPointsAcrossPlayers(
            team = TeamSide.RED,
            playerIds = listOf("r1", "r2"),
            totalUnits = -100,
            addToTeamScore = true
        )
        assertTrue(okNegSplit)
        assertEquals(100, afterNegSplit.teamRedScoreUnits)
        assertEquals(50, afterNegSplit.players.first { it.id == "r1" }.contributionUnits)
        assertEquals(50, afterNegSplit.players.first { it.id == "r2" }.contributionUnits)
    }

    @Test
    fun `steal lockout removing active responder and game over block further buzzes`() {
        val clock = FakeClock(1000L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        // r1 buzzes, then referee locks out RED for steal -> b1 only can buzz
        assertTrue(engine.buzz("r1").first)
        val stealSnap = engine.lockOutTeamForSteal(TeamSide.RED)
        assertEquals(BuzzerGateMode.BLUE_ONLY, stealSnap.gateMode)
        assertFalse(engine.buzz("r1").first)
        assertTrue(engine.buzz("b1").first)

        // Removing active responder b1 frees buzzers cleanly
        val afterRemove = engine.removePlayer("b1")
        assertNull(afterRemove.activeResponderId)
        assertEquals(1, afterRemove.players.size)

        // Reopen for all & trigger +10 win for RED -> further buzzes are blocked
        engine.clearStealLock()
        val winSnap = engine.adjustPlayerAndTeamScore("r1", 10)
        assertEquals(GameResultStatus.RED_WIN_SCORE, winSnap.resultStatus)
        assertTrue(winSnap.resultStatus.isGameOver)
        assertFalse(engine.buzz("r1").first)

        // Reset match keeps players and restores OPEN_ALL
        val resetSnap = engine.resetMatch(keepPlayers = true)
        assertEquals(GameResultStatus.PLAYING, resetSnap.resultStatus)
        assertEquals(BuzzerGateMode.OPEN_ALL, resetSnap.gateMode)
        assertEquals(0, resetSnap.teamRedScoreUnits)
        assertEquals(1, resetSnap.players.size)
        assertTrue(engine.buzz("r1").first)
    }

    @Test
    fun `multi-step undo stack and mvp tie breaking work deterministically`() {
        val clock = FakeClock(0L)
        val engine = QuizGameEngine(timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "عمر", TeamSide.RED)

        engine.adjustPlayerAndTeamScore("p1", 1)
        engine.adjustPlayerAndTeamScore("p2", 2)
        val snap = engine.adjustPlayerAndTeamScore("p1", 1)
        // p1 has 200 units (2 correct), p2 has 200 units (1 correct) -> tie broken by correctCount -> p1 MVP
        assertEquals("p1", snap.mvpPlayer()?.id)
        assertEquals(400, snap.teamRedScoreUnits)

        assertTrue(engine.canUndo())
        val u1 = engine.undoLastScore()
        assertEquals(300, u1.teamRedScoreUnits)
        assertEquals("p2", u1.mvpPlayer()?.id)

        val u2 = engine.undoLastScore()
        assertEquals(100, u2.teamRedScoreUnits)

        val u3 = engine.undoLastScore()
        assertEquals(0, u3.teamRedScoreUnits)
        assertFalse(engine.canUndo())
        assertNull(u3.mvpPlayer())
    }
}
