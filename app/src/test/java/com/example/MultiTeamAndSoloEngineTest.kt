package com.example

import com.example.model.BuzzerGateMode
import com.example.model.BuzzerVisualState
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameEndReason
import com.example.model.GameMode
import com.example.model.GameResultStatus
import com.example.model.GameStateSnapshot
import com.example.model.MatchPhase
import com.example.model.TeamSide
import com.example.network.QuizGameEngine
import com.example.network.TimeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiTeamAndSoloEngineTest {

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
    fun `3-team and 6-team scoring unassigned pool trimming and leader work across active teams`() {
        val clock = FakeClock()
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 3,
            initialTeamNames = mapOf(
                TeamSide.RED to "الصقور",
                TeamSide.BLUE to "النمور",
                TeamSide.GREEN to "النسور"
            ),
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("r1", "أحمد", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "سارة", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("g1", "طارق", TeamSide.GREEN)

        engine.adjustPlayerAndTeamScoreUnits("g1", 300)
        val afterGreenPool = engine.adjustTeamOnlyScoreUnits(TeamSide.GREEN, 200)
        assertEquals(500, afterGreenPool.teamScoreUnits(TeamSide.GREEN))
        assertEquals(200, afterGreenPool.unassignedTeamUnits(TeamSide.GREEN))
        assertEquals(TeamSide.GREEN, afterGreenPool.leadingTeam())
        assertEquals(500, afterGreenPool.leadMarginUnits())
        assertEquals("النسور", afterGreenPool.teamName(TeamSide.GREEN))

        // Deducting 400 from GREEN trims unassigned (200) then g1's contribution (300 -> 100)
        val trimmed = engine.adjustTeamOnlyScoreUnits(TeamSide.GREEN, -400)
        assertEquals(100, trimmed.teamScoreUnits(TeamSide.GREEN))
        assertEquals(100, trimmed.players.first { it.id == "g1" }.contributionUnits)

        // 6-team mode tracks ORANGE (team #6) cleanly and splits points
        val engine6 = QuizGameEngine(
            initialMode = GameMode.TEAMS,
            initialTeamCount = 6,
            timeProvider = clock
        )
        assertEquals(6, TeamSide.activeFor(6).size)
        assertEquals(TeamSide.RED, TeamSide.ORANGE.next(6))
        engine6.registerOrReconnectPlayer("o1", "يوسف", TeamSide.ORANGE)
        engine6.registerOrReconnectPlayer("o2", "نور", TeamSide.ORANGE)
        val (okSplit, snap6) = engine6.splitPointsAcrossPlayers(
            team = TeamSide.ORANGE,
            playerIds = listOf("o1", "o2"),
            totalUnits = 300,
            addToTeamScore = true
        )
        assertTrue(okSplit)
        assertEquals(300, snap6.teamScoreUnits(TeamSide.ORANGE))
        assertEquals(150, snap6.players.first { it.id == "o1" }.contributionUnits)
        assertEquals(150, snap6.players.first { it.id == "o2" }.contributionUnits)
    }

    @Test
    fun `shuffleBalanceTeams distributes players evenly across 3 and 6 active teams`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 3,
            timeProvider = FakeClock()
        )
        for (i in 1..10) {
            engine.registerOrReconnectPlayer("p$i", "لاعب $i", TeamSide.RED)
        }
        val balanced3 = engine.shuffleBalanceTeams()
        val counts3 = balanced3.activeTeams().map { t -> balanced3.players.count { it.team == t } }
        assertEquals(10, counts3.sum())
        assertTrue("Expected sizes differ <= 1, got $counts3", counts3.max() - counts3.min() <= 1)

        engine.setLobbyModeAndTeamCount(GameMode.TEAMS, 6)
        val balanced6 = engine.shuffleBalanceTeams()
        val counts6 = balanced6.activeTeams().map { t -> balanced6.players.count { it.team == t } }
        assertEquals(10, counts6.sum())
        assertTrue("Expected sizes differ <= 1, got $counts6", counts6.max() - counts6.min() <= 1)
    }

    @Test
    fun `elimination in 3 teams blocks eliminated team and ends match only when 1 team remains`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 3,
            initialTargetThreshold = 10,
            initialFairness = FairnessConfig(enabled = false),
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("r1", "أحمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "أزرق", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("g1", "أخضر", TeamSide.GREEN)

        // GREEN hits -10 -> eliminated, cannot buzz, match continues!
        val afterFirstElim = engine.adjustPlayerAndTeamScore("g1", -10)
        assertEquals(GameResultStatus.PLAYING, afterFirstElim.resultStatus)
        assertTrue(afterFirstElim.isTeamEliminated(TeamSide.GREEN))
        assertTrue(afterFirstElim.isPlayerEliminated("g1"))
        assertEquals(BuzzerVisualState.LOCKED_RED, afterFirstElim.visualStateForPlayer("g1").first)
        assertFalse(engine.buzz("g1").first)
        assertTrue(engine.buzz("r1").first)

        // BLUE also hits -10 -> only RED remains -> match finishes by ELIMINATION
        engine.nextQuestion()
        val afterSecondElim = engine.adjustPlayerAndTeamScore("b1", -10)
        assertEquals(GameResultStatus.FINISHED, afterSecondElim.resultStatus)
        assertEquals(TeamSide.RED, afterSecondElim.winnerTeam)
        assertEquals(GameEndReason.ELIMINATION, afterSecondElim.endReason)
        assertFalse(engine.buzz("r1").first)
    }

    @Test
    fun `solo mode scores players individually ranks leaderboard properly and enforces win and elimination`() {
        val clock = FakeClock()
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.SOLO,
            initialTargetThreshold = 10,
            initialFairness = FairnessConfig(enabled = false),
            timeProvider = clock
        )
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("p2", "سارة", TeamSide.GREEN)
        engine.registerOrReconnectPlayer("p3", "طارق", TeamSide.RED)

        // All SOLO players normalize to nominal RED, self-switch & team pool disabled
        assertFalse(engine.selfSwitchTeam("p1", TeamSide.BLUE).first)
        assertFalse(engine.assignContributionFromTeamPool("p1", 100).first)

        // Judging updates only the player, never teamScoresUnits
        engine.adjustPlayerAndTeamScore("p1", 2)
        engine.adjustPlayerAndTeamScore("p2", 3)
        engine.adjustPlayerAndTeamScore("p2", -1) // p2 = 200, 1✓, 1✗ vs p1 = 200, 1✓, 0✗
        val mid = engine.snapshot()
        assertEquals(0, mid.teamRedScoreUnits)
        val ranked = mid.rankedPlayers()
        // Same score (200) and same correct (1), p1 has 0 wrong < p2's 1 wrong -> p1 first!
        assertEquals(listOf("p1", "p2", "p3"), ranked.map { it.id })

        // p3 hits -10 -> eliminated and cannot buzz; match keeps playing with p1 & p2
        val elimSnap = engine.adjustPlayerAndTeamScore("p3", -10)
        assertEquals(GameResultStatus.PLAYING, elimSnap.resultStatus)
        assertTrue(elimSnap.isPlayerEliminated("p3"))
        assertFalse(engine.buzz("p3").first)
        assertTrue(engine.buzz("p1").first)

        // p2 (+2) hits -10 (-12 delta) -> only p1 remains -> p1 wins by ELIMINATION
        engine.nextQuestion()
        val soloElimWin = engine.adjustPlayerAndTeamScore("p2", -12)
        assertEquals(GameResultStatus.FINISHED, soloElimWin.resultStatus)
        assertEquals("p1", soloElimWin.winnerPlayerId)
        assertNull(soloElimWin.winnerTeam)
        assertEquals(GameEndReason.ELIMINATION, soloElimWin.endReason)

        // Reset and win by +threshold SCORE
        engine.resetMatch(keepPlayers = true)
        val soloScoreWin = engine.adjustPlayerAndTeamScore("p2", 10)
        assertEquals(GameResultStatus.FINISHED, soloScoreWin.resultStatus)
        assertEquals("p2", soloScoreWin.winnerPlayerId)
        assertEquals(GameEndReason.SCORE, soloScoreWin.endReason)
    }

    @Test
    fun `TEAMS_ONLY gate and lockOutTeamForSteal allow remaining active teams cleanly`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 4,
            initialFairness = FairnessConfig(enabled = false),
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("r1", "أحمر", TeamSide.RED)
        engine.registerOrReconnectPlayer("b1", "أزرق", TeamSide.BLUE)
        engine.registerOrReconnectPlayer("g1", "أخضر", TeamSide.GREEN)
        engine.registerOrReconnectPlayer("y1", "أصفر", TeamSide.YELLOW)

        val gated = engine.setGateMode(BuzzerGateMode.TEAMS_ONLY, setOf(TeamSide.GREEN, TeamSide.YELLOW))
        assertEquals(setOf(TeamSide.GREEN, TeamSide.YELLOW), gated.gateAllowedTeams)
        assertFalse(engine.buzz("r1").first)
        assertFalse(engine.buzz("b1").first)
        assertTrue(engine.buzz("g1").first)

        // Steal locks out GREEN and opens for RED, BLUE, YELLOW
        val stealSnap = engine.lockOutTeamForSteal(TeamSide.GREEN)
        assertEquals(BuzzerGateMode.TEAMS_ONLY, stealSnap.gateMode)
        assertEquals(setOf(TeamSide.RED, TeamSide.BLUE, TeamSide.YELLOW), stealSnap.gateAllowedTeams)
        assertFalse(engine.buzz("g1").first)
        assertTrue(engine.buzz("y1").first)
    }

    @Test
    fun `undo restores scores elimination and result status in both multi-team and solo modes`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 3,
            initialTargetThreshold = 10,
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("g1", "أخضر", TeamSide.GREEN)
        val winSnap = engine.adjustPlayerAndTeamScore("g1", 10)
        assertEquals(GameResultStatus.FINISHED, winSnap.resultStatus)
        assertEquals(TeamSide.GREEN, winSnap.winnerTeam)

        val undone = engine.undoLastScore()
        assertEquals(GameResultStatus.PLAYING, undone.resultStatus)
        assertNull(undone.winnerTeam)
        assertEquals(0, undone.teamScoreUnits(TeamSide.GREEN))

        val solo = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.SOLO,
            initialTargetThreshold = 10,
            timeProvider = FakeClock()
        )
        solo.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        solo.registerOrReconnectPlayer("p2", "عمر", TeamSide.RED)
        val soloElim = solo.adjustPlayerAndTeamScore("p1", -10)
        assertEquals(GameResultStatus.FINISHED, soloElim.resultStatus)
        assertEquals("p2", soloElim.winnerPlayerId)

        val soloUndone = solo.undoLastScore()
        assertEquals(GameResultStatus.PLAYING, soloUndone.resultStatus)
        assertNull(soloUndone.winnerPlayerId)
        assertFalse(soloUndone.isPlayerEliminated("p1"))
    }

    @Test
    fun `json round-trips multi-team solo fields and parses legacy 2-team payloads safely`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 4,
            initialTeamNames = mapOf(TeamSide.YELLOW to "الذهبي"),
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("y1", "زينة", TeamSide.YELLOW)
        engine.adjustPlayerAndTeamScoreUnits("y1", 450)
        engine.setGateMode(BuzzerGateMode.TEAMS_ONLY, setOf(TeamSide.BLUE, TeamSide.YELLOW))

        val original = engine.snapshot()
        val roundTripped = GameStateSnapshot.fromJsonString(original.toJsonString())
        assertEquals(GameMode.TEAMS, roundTripped.mode)
        assertEquals(4, roundTripped.teamCount)
        assertEquals("الذهبي", roundTripped.teamName(TeamSide.YELLOW))
        assertEquals(450, roundTripped.teamScoreUnits(TeamSide.YELLOW))
        assertEquals(BuzzerGateMode.TEAMS_ONLY, roundTripped.gateMode)
        assertEquals(setOf(TeamSide.BLUE, TeamSide.YELLOW), roundTripped.gateAllowedTeams)

        // Legacy payload with RED_ONLY + BLUE_LOSE_NEGATIVE and no mode/teamCount/teamScoresUnits
        val legacyJson = """
            {
              "roomName": "قديمة",
              "teamRedName": "الصقور",
              "teamBlueName": "النمور",
              "teamRedScoreUnits": 300,
              "teamBlueScoreUnits": -1000,
              "gateMode": "RED_ONLY",
              "resultStatus": "BLUE_LOSE_NEGATIVE",
              "players": [
                {"id": "r1", "name": "علي", "team": "RED"}
              ]
            }
        """.trimIndent()
        val parsedLegacy = GameStateSnapshot.fromJsonString(legacyJson)
        assertEquals(GameMode.TEAMS, parsedLegacy.mode)
        assertEquals(2, parsedLegacy.teamCount)
        assertEquals("الصقور", parsedLegacy.teamRedName)
        assertEquals(300, parsedLegacy.teamRedScoreUnits)
        assertEquals(-1000, parsedLegacy.teamBlueScoreUnits)
        assertEquals(BuzzerGateMode.TEAMS_ONLY, parsedLegacy.gateMode)
        assertEquals(setOf(TeamSide.RED), parsedLegacy.gateAllowedTeams)
        assertEquals(GameResultStatus.FINISHED, parsedLegacy.resultStatus)
        assertEquals(TeamSide.RED, parsedLegacy.winnerTeam)
        assertEquals(GameEndReason.ELIMINATION, parsedLegacy.endReason)
    }

    @Test
    fun `changing teamCount in lobby reassigns invalid players round-robin and rejects in match`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 4,
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("p1", "واحد", TeamSide.GREEN)
        engine.registerOrReconnectPlayer("p2", "اثنين", TeamSide.YELLOW)
        engine.registerOrReconnectPlayer("p3", "ثلاثة", TeamSide.GREEN)

        val (okLobby, reduced) = engine.setLobbyModeAndTeamCount(GameMode.TEAMS, 2)
        assertTrue(okLobby)
        assertEquals(2, reduced.teamCount)
        // p1->RED, p2->BLUE, p3->RED by round-robin across [RED, BLUE]
        assertEquals(TeamSide.RED, reduced.players.first { it.id == "p1" }.team)
        assertEquals(TeamSide.BLUE, reduced.players.first { it.id == "p2" }.team)
        assertEquals(TeamSide.RED, reduced.players.first { it.id == "p3" }.team)

        engine.startMatch()
        val (blockedInMatch, afterAttempt) = engine.setLobbyModeAndTeamCount(GameMode.SOLO, 2)
        assertFalse(blockedInMatch)
        assertEquals(GameMode.TEAMS, afterAttempt.mode)
        assertEquals(2, afterAttempt.teamCount)
    }

    @Test
    fun `30-player cap rejects extra newcomers while letting existing players reconnect`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 2,
            timeProvider = FakeClock()
        )
        for (i in 1..GameConstants.MAX_PLAYERS) {
            assertTrue(engine.canAcceptPlayer("p$i"))
            engine.registerOrReconnectPlayer("p$i", "لاعب $i", TeamSide.RED)
        }
        assertEquals(30, engine.snapshot().players.size)
        assertFalse(engine.canAcceptPlayer("p31"))
        assertTrue(engine.canAcceptPlayer("p1"))

        val afterOverflow = engine.registerOrReconnectPlayer("p31", "إضافي", TeamSide.BLUE)
        assertEquals(30, afterOverflow.players.size)
        assertFalse(afterOverflow.players.any { it.id == "p31" })

        val afterReconnect = engine.registerOrReconnectPlayer("p1", "لاعب 1 محدّث", TeamSide.BLUE)
        assertEquals(30, afterReconnect.players.size)
        assertEquals("لاعب 1 محدّث", afterReconnect.players.first { it.id == "p1" }.name)
    }
}
