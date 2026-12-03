package com.example

import com.example.model.BuzzerGateMode
import com.example.model.BuzzerSoundStyle
import com.example.model.BuzzerVisualState
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameResultStatus
import com.example.model.MatchPhase
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.network.QuizGameEngine
import com.example.network.RoomCodeUtil
import com.example.network.TimeProvider
import com.example.ui.components.buildMatchRecapText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizComprehensiveTest {

    private class FakeClock(initialMs: Long = 1000L) : TimeProvider {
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
    fun `room security generates 6-digit numeric codes and parseHostAndPort validates manual ipv4 fallback`() {
        assertEquals(8, BuzzerSoundStyle.entries.size)
        val security = com.example.network.RoomSecurity()
        assertEquals(GameConstants.ROOM_CODE_LENGTH, security.code.length)
        assertTrue(security.code.all { it.isDigit() })

        assertEquals("192.168.1.44" to GameConstants.SERVER_PORT, RoomCodeUtil.parseHostAndPort("192.168.1.44"))
        assertEquals("192.168.1.44" to 9123, RoomCodeUtil.parseHostAndPort("192.168.1.44:9123"))
        assertEquals("10.0.0.15" to GameConstants.SERVER_PORT, RoomCodeUtil.parseHostAndPort("10.0.0.15"))

        assertNull(RoomCodeUtil.parseHostAndPort(""))
        assertNull(RoomCodeUtil.parseHostAndPort("   "))
        assertNull(RoomCodeUtil.parseHostAndPort("999.168.1.1"))
        assertNull(RoomCodeUtil.parseHostAndPort("1F9R3"))
        assertNull(RoomCodeUtil.parseHostAndPort("123456"))
        assertNull(RoomCodeUtil.parseHostAndPort("192.168.1.1:70000"))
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
        val engine = QuizGameEngine(initialFairness = FairnessConfig(enabled = false), timeProvider = clock)
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        // r1 buzzes, then referee locks out RED for steal -> b1 only can buzz
        assertTrue(engine.buzz("r1").first)
        val stealSnap = engine.lockOutTeamForSteal(TeamSide.RED)
        assertEquals(BuzzerGateMode.TEAMS_ONLY, stealSnap.gateMode)
        assertEquals(setOf(TeamSide.BLUE), stealSnap.gateAllowedTeams)
        assertFalse(engine.buzz("r1").first)
        assertTrue(engine.buzz("b1").first)

        // Removing active responder b1 frees buzzers cleanly
        val afterRemove = engine.removePlayer("b1")
        assertNull(afterRemove.activeResponderId)
        assertEquals(1, afterRemove.players.size)

        // Reopen for all & trigger +10 win for RED -> further buzzes are blocked
        engine.clearStealLock()
        val winSnap = engine.adjustPlayerAndTeamScore("r1", 10)
        assertEquals(GameResultStatus.FINISHED, winSnap.resultStatus)
        assertEquals(TeamSide.RED, winSnap.winningTeam())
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

    @Test
    fun `lobby phase blocks buzzes allows uneven teams late joiners and swaps two players atomically`() {
        val clock = FakeClock(500L)
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialFairness = FairnessConfig(enabled = false),
            timeProvider = clock
        )

        // Uneven teams in lobby: 3 RED vs 1 BLUE
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("r2", "عمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("r3", "خالد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)

        val lobbySnap = engine.snapshot()
        assertEquals(MatchPhase.LOBBY, lobbySnap.matchPhase)
        assertEquals(BuzzerVisualState.LOCKED_RED, lobbySnap.visualStateForPlayer("r1").first)
        assertFalse(engine.buzz("r1").first)

        // Referee swaps r2 (RED) with b1 (BLUE) cleanly before match starts
        val (sameTeamBlocked, _) = engine.swapPlayersTeams("r1", "r2")
        assertFalse(sameTeamBlocked)
        val (selfBlocked, _) = engine.swapPlayersTeams("r1", "r1")
        assertFalse(selfBlocked)
        val (missingBlocked, _) = engine.swapPlayersTeams("r1", "unknown")
        assertFalse(missingBlocked)

        val (swappedOk, swappedSnap) = engine.swapPlayersTeams("r2", "b1")
        assertTrue(swappedOk)
        assertEquals(TeamSide.BLUE, swappedSnap.players.first { it.id == "r2" }.team)
        assertEquals(TeamSide.RED, swappedSnap.players.first { it.id == "b1" }.team)

        // Referee starts the match -> IN_MATCH, buzzes unlock
        val matchSnap = engine.startMatch()
        assertEquals(MatchPhase.IN_MATCH, matchSnap.matchPhase)
        assertEquals(BuzzerVisualState.READY_GRAY, matchSnap.visualStateForPlayer("r1").first)
        assertTrue(engine.buzz("r1").first)

        // Late joiner joins after match started -> allowed & can buzz after turn finishes
        clock.nowMs += 6_000L
        engine.tick()
        val afterLateJoin = engine.registerOrReconnectPlayer("late1", "يوسف", TeamSide.BLUE)
        assertEquals(MatchPhase.IN_MATCH, afterLateJoin.matchPhase)
        assertEquals(5, afterLateJoin.players.size)
        assertTrue(engine.buzz("late1").first)
    }

    @Test
    fun `next question cancel active turn multiplier round lockout and shuffle teams work reliably`() {
        val clock = FakeClock(1_000L)
        val engine = QuizGameEngine(initialFairness = FairnessConfig(enabled = false), timeProvider = clock)
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "عمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("p3", "خالد", TeamSide.RED)
        engine.registerOrReconnectPlayer("p4", "سارة", TeamSide.BLUE)

        // Balanced random shuffle splits 4 players into 2 RED and 2 BLUE
        val shuffled = engine.shuffleBalanceTeams()
        assertEquals(2, shuffled.players.count { it.team == TeamSide.RED })
        assertEquals(2, shuffled.players.count { it.team == TeamSide.BLUE })

        // Multiplier and block-wrong-player-for-round settings
        engine.setPointMultiplier(2)
        engine.setBlockWrongPlayerForRound(true)

        // p1 buzzes and referee cancels active turn immediately
        assertTrue(engine.buzz("p1").first)
        assertEquals("p1", engine.snapshot().activeResponderId)
        val cancelled = engine.cancelActiveTurn()
        assertNull(cancelled.activeResponderId)

        // Clear cooldown, p1 buzzes and gets -200 (wrong answer) -> p1 is locked for the rest of this question
        clock.nowMs += 5_000L
        engine.tick()
        assertTrue(engine.buzz("p1").first)
        val afterWrong = engine.adjustPlayerAndTeamScoreUnits("p1", -200)
        assertTrue(afterWrong.isPlayerBlockedForRound("p1"))
        assertEquals(BuzzerVisualState.LOCKED_RED, afterWrong.visualStateForPlayer("p1").first)
        assertFalse(engine.buzz("p1").first)

        // Next Question reopens gate for all and clears round lockout
        val afterNext = engine.nextQuestion()
        assertEquals(BuzzerGateMode.OPEN_ALL, afterNext.gateMode)
        assertFalse(afterNext.isPlayerBlockedForRound("p1"))
        assertTrue(afterNext.buzzOrder.isEmpty())
        assertTrue(engine.buzz("p1").first)

        // Direct snapshot verification for pointMultiplier, blockWrongPlayerForRound, and roundBlockedPlayerIds
        engine.adjustPlayerAndTeamScoreUnits("p1", -200)
        val snapWithLock = engine.snapshot()
        assertEquals(2, snapWithLock.pointMultiplier)
        assertTrue(snapWithLock.blockWrongPlayerForRound)
        assertTrue(snapWithLock.isPlayerBlockedForRound("p1"))
        assertEquals(BuzzerVisualState.LOCKED_RED, snapWithLock.visualStateForPlayer("p1").first)

        // Transition-only tick: no transition mid-timer -> false; transition at expiry -> true (EXPIRED_UNJUDGED)
        engine.nextQuestion()
        assertTrue(engine.buzz("p1").first)
        clock.nowMs += 1_000L
        assertFalse(engine.tick().first)
        clock.nowMs += 5_000L
        assertTrue(engine.tick().first)
        assertTrue(engine.snapshot().expiredUnjudgedResponders().any { it.playerId == "p1" })
        engine.judgeResponder("p1", com.example.model.ResponderOutcome.IGNORED)
        assertTrue(engine.snapshot().expiredUnjudgedResponders().isEmpty())

        // Match recap summary builder produces clean shareable Arabic summary
        engine.adjustPlayerAndTeamScoreUnits("p1", 1000)
        val recap = buildMatchRecapText(engine.snapshot())
        assertTrue(recap.contains("Mentem Vs"))
        assertTrue(recap.contains("MVP"))
        assertTrue(recap.contains("دقة"))
    }

    @Test
    fun liveMatchRulesUpdateAndHistoryRecord() {
        val clock = FakeClock()
        val engine = QuizGameEngine(
            initialAnswerDurationMs = 5_000L,
            initialCooldownDurationMs = 3_000L,
            initialTargetThreshold = 10,
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("p1", "سارة", TeamSide.RED)
        engine.registerOrReconnectPlayer("p2", "عمر", TeamSide.BLUE)

        // Score 10 points -> RED wins at threshold 10
        engine.adjustPlayerAndTeamScoreUnits("p1", 1000)
        assertTrue(engine.snapshot().resultStatus.isGameOver)

        // Raise threshold mid-match to 15 and answer time to 10s -> game resumes!
        val updated = engine.updateMatchRules(
            answerDurationMs = 10_000L,
            cooldownDurationMs = 2_000L,
            targetThreshold = 15
        )
        assertFalse(updated.resultStatus.isGameOver)
        assertEquals(10_000L, updated.answerDurationMs)
        assertEquals(2_000L, updated.cooldownDurationMs)
        assertEquals(15, updated.targetThreshold)

        // Archive snapshot produces clean winner & MVP
        val record = com.example.model.MatchHistoryRecord.fromSnapshot("sess_1", updated)
        assertEquals(TeamSide.RED, record.winnerSide)
        assertEquals("سارة", record.mvpName)
        assertEquals(1000, record.redScoreUnits)
    }
}
