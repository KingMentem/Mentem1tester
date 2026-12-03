package com.example

import com.example.model.BuzzerGateMode
import com.example.model.GameEndReason
import com.example.model.GameMode
import com.example.model.GameResultStatus
import com.example.model.GameStateSnapshot
import com.example.model.MatchHistoryRecord
import com.example.model.MatchPhase
import com.example.model.TeamSide
import com.example.network.HostRoomService
import com.example.network.QuizGameEngine
import com.example.network.RoomSecurity
import com.example.network.TimeProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoomAccessAndSyncTest {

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
    fun `referee team move survives the player reconnecting`() {
        val engine = QuizGameEngine(timeProvider = FakeClock())
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.movePlayerTeam("p1", TeamSide.BLUE)

        // The phone reconnects and still announces its old team in JOIN.
        val snap = engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)

        assertEquals(TeamSide.BLUE, snap.players.single { it.id == "p1" }.team)
    }

    @Test
    fun `player can switch team only in lobby and only when referee allows`() {
        val engine = QuizGameEngine(initialMatchPhase = MatchPhase.LOBBY, timeProvider = FakeClock())
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)

        val (ok1, snap1) = engine.selfSwitchTeam("p1", TeamSide.BLUE)
        assertTrue(ok1)
        assertEquals(TeamSide.BLUE, snap1.players.single().team)

        engine.setAllowTeamSwitch(false)
        val (ok2, snap2) = engine.selfSwitchTeam("p1", TeamSide.RED)
        assertFalse(ok2)
        assertEquals(TeamSide.BLUE, snap2.players.single().team)

        engine.setAllowTeamSwitch(true)
        engine.startMatch()
        val (ok3, _) = engine.selfSwitchTeam("p1", TeamSide.RED)
        assertFalse(ok3)
    }

    @Test
    fun `kicked player id is remembered until the room is reset`() {
        val engine = QuizGameEngine(timeProvider = FakeClock())
        engine.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED)
        engine.kickPlayer("p1")
        assertTrue(engine.isKicked("p1"))
        assertTrue(engine.snapshot().players.isEmpty())

        engine.resetMatch(keepPlayers = false)
        assertFalse(engine.isKicked("p1"))
    }

    @Test
    fun `every snapshot has a strictly larger seq and json round trips it`() {
        val engine = QuizGameEngine(timeProvider = FakeClock())
        val a = engine.snapshot()
        val b = engine.snapshot()
        assertTrue(b.seq > a.seq)
        assertEquals(a.epoch, b.epoch)

        val parsed = GameStateSnapshot.fromJsonString(b.toJsonString())
        assertEquals(b.seq, parsed.seq)
        assertEquals(b.epoch, parsed.epoch)
        assertEquals(b.allowTeamSwitch, parsed.allowTeamSwitch)
    }

    @Test
    fun `unknown team value in json no longer crashes the parser`() {
        val raw = """{"players":[{"id":"x","name":"n","team":"MAGENTA"}],"resultStatus":"???"}"""
        val parsed = GameStateSnapshot.fromJsonString(raw)
        assertEquals(1, parsed.players.size)
        assertEquals(TeamSide.RED, parsed.players.single().team)
    }

    @Test
    fun `code check accepts the right 6-digit code and locks an address after repeated misses`() {
        var now = 0L
        val security = RoomSecurity(nowMs = { now })
        val code = security.code
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
        val wrong = if (code == "000000") "111111" else "000000"

        assertTrue(security.check("10.0.0.5", code))
        repeat(RoomSecurity.MAX_FAILS) { assertFalse(security.check("10.0.0.9", wrong)) }

        // Even the correct code is refused while locked...
        assertTrue(security.isLocked("10.0.0.9"))
        assertFalse(security.check("10.0.0.9", code))
        // ...other addresses are unaffected...
        assertTrue(security.check("10.0.0.5", code))
        // ...and the lock expires.
        now += RoomSecurity.LOCK_MS + 1
        assertTrue(security.check("10.0.0.9", code))
    }

    @Test
    fun `regenerated code invalidates the old one`() {
        val security = RoomSecurity()
        val old = security.code
        var fresh = security.regenerate()
        var guard = 0
        while (fresh == old && guard++ < 20) fresh = security.regenerate()
        assertEquals(6, fresh.length)
        assertTrue(security.check("a", fresh))
        if (fresh != old) assertFalse(security.check("b", old))
    }

    @Test
    fun `web player html asset exists and contains no dollar sign characters`() {
        val assetFile = listOf(
            File("app/src/main/assets/player.html"),
            File("src/main/assets/player.html")
        ).firstOrNull { it.isFile }
            ?: error("Could not locate assets/player.html from ${File(".").absolutePath}")

        val html = assetFile.readText(Charsets.UTF_8)
        assertTrue(html.contains("<!doctype html>") || html.contains("<!DOCTYPE html>"))
        assertFalse(
            "player.html must not contain '$' to avoid interpolation hazards",
            html.contains('$')
        )
    }

    @Test
    fun `buildRoomInfoJson outputs active teams and colors for 2, 3, and 6 teams`() {
        val expectedHex = mapOf(
            "RED" to "#FF3B5C",
            "BLUE" to "#2B8CFF",
            "GREEN" to "#10B981",
            "YELLOW" to "#FBBF24",
            "PURPLE" to "#A855F7",
            "ORANGE" to "#F97316"
        )
        for (count in listOf(2, 3, 6)) {
            val engine = QuizGameEngine(
                initialMatchPhase = MatchPhase.LOBBY,
                initialTeamCount = count,
                timeProvider = FakeClock()
            )
            engine.registerOrReconnectPlayer("p1", "لاعب 1", TeamSide.RED)
            if (count >= 3) {
                engine.registerOrReconnectPlayer("p2", "لاعب 2", TeamSide.GREEN)
            }
            val json = JSONObject(com.example.network.buildRoomInfoJson(engine.snapshot()))
            assertEquals("ROOM_INFO", json.getString("type"))
            assertEquals("TEAMS", json.getString("mode"))
            assertEquals(count, json.getInt("teamCount"))

            val teams = json.getJSONArray("teams")
            assertEquals(count, teams.length())
            val expectedActive = TeamSide.activeFor(count)
            for (i in 0 until count) {
                val obj = teams.getJSONObject(i)
                val side = expectedActive[i]
                assertEquals(side.name, obj.getString("id"))
                assertEquals(side.defaultArabicName, obj.getString("name"))
                assertEquals(expectedHex[side.name], obj.getString("color"))
                val expectedCount = when (side) {
                    TeamSide.RED -> 1
                    TeamSide.GREEN -> if (count >= 3) 1 else 0
                    else -> 0
                }
                assertEquals(expectedCount, obj.getInt("count"))
            }
        }
    }

    @Test
    fun `buildRoomInfoJson outputs empty teams list in SOLO mode`() {
        val engine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialMode = GameMode.SOLO,
            initialTeamCount = 4,
            timeProvider = FakeClock()
        )
        engine.registerOrReconnectPlayer("p1", "سارة", TeamSide.RED)
        val json = JSONObject(com.example.network.buildRoomInfoJson(engine.snapshot()))
        assertEquals("SOLO", json.getString("mode"))
        assertEquals(0, json.getJSONArray("teams").length())
    }

    @Test
    fun `pickTeamForNewPlayer picks smallest active team in TEAMS and RED in SOLO`() {
        val teamsEngine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialTeamCount = 3,
            timeProvider = FakeClock()
        )
        assertEquals(TeamSide.RED, teamsEngine.pickTeamForNewPlayer())
        teamsEngine.registerOrReconnectPlayer("p1", "1", TeamSide.RED)
        assertEquals(TeamSide.BLUE, teamsEngine.pickTeamForNewPlayer())
        teamsEngine.registerOrReconnectPlayer("p2", "2", TeamSide.BLUE)
        assertEquals(TeamSide.GREEN, teamsEngine.pickTeamForNewPlayer())

        val soloEngine = QuizGameEngine(
            initialMatchPhase = MatchPhase.LOBBY,
            initialMode = GameMode.SOLO,
            timeProvider = FakeClock()
        )
        assertEquals(TeamSide.RED, soloEngine.pickTeamForNewPlayer())
    }

    @Test
    fun `match history parses legacy 2-team json without mode or standings`() {
        val legacyJson = JSONObject().apply {
            put("id", "rec-legacy-1")
            put("timestampMs", 123456789L)
            put("roomName", "جولة قديمة")
            put("teamRedName", "النسور")
            put("teamBlueName", "الصقور")
            put("redScoreUnits", 800)
            put("blueScoreUnits", 550)
            put("winnerSide", "RED")
            put("mvpName", "خالد")
            put("mvpContributionUnits", 400)
            put("targetThreshold", 10)
            put("playerCount", 4)
        }

        val parsed = MatchHistoryRecord.fromJsonObject(legacyJson)
        assertEquals(GameMode.TEAMS, parsed.mode)
        assertEquals("النسور", parsed.effectiveWinnerName())
        val standings = parsed.effectiveStandings()
        assertEquals(2, standings.size)
        assertEquals("النسور", standings[0].name)
        assertEquals(800, standings[0].scoreUnits)
        assertEquals("RED", standings[0].teamId)
        assertEquals("الصقور", standings[1].name)
        assertEquals(550, standings[1].scoreUnits)
        assertEquals("BLUE", standings[1].teamId)
    }

    @Test
    fun `match history roundtrips 4-team and solo snapshots`() {
        val teamsEngine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialTeamCount = 4,
            timeProvider = FakeClock()
        )
        teamsEngine.configureRoom(
            roomName = "بطولة رباعية",
            teamNames = mapOf(
                TeamSide.RED to "أحمر",
                TeamSide.BLUE to "أزرق",
                TeamSide.GREEN to "أخضر",
                TeamSide.YELLOW to "أصفر"
            ),
            teamCount = 4,
            mode = GameMode.TEAMS,
            answerDurationMs = 5000L,
            cooldownDurationMs = 2000L,
            targetThreshold = 10
        )
        teamsEngine.registerOrReconnectPlayer("p1", "علي", TeamSide.GREEN)
        teamsEngine.registerOrReconnectPlayer("p2", "سارة", TeamSide.YELLOW)
        teamsEngine.adjustPlayerAndTeamScoreUnits("p1", 1000)
        teamsEngine.adjustPlayerAndTeamScoreUnits("p2", 300)

        val teamsRec = MatchHistoryRecord.fromSnapshot("h-teams", teamsEngine.snapshot(), 5000L)
        val teamsRoundTrip = MatchHistoryRecord.fromJsonObject(teamsRec.toJsonObject())
        assertEquals(GameMode.TEAMS, teamsRoundTrip.mode)
        assertEquals(4, teamsRoundTrip.standings.size)
        assertEquals("أخضر", teamsRoundTrip.effectiveWinnerName())
        assertEquals("علي", teamsRoundTrip.mvpName)
        assertTrue(teamsRoundTrip.buildRecapText().contains("أخضر"))

        val soloEngine = QuizGameEngine(
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.SOLO,
            timeProvider = FakeClock()
        )
        soloEngine.configureRoom(
            roomName = "تحدي فردي",
            teamNames = emptyMap(),
            teamCount = 2,
            mode = GameMode.SOLO,
            answerDurationMs = 5000L,
            cooldownDurationMs = 2000L,
            targetThreshold = 10
        )
        soloEngine.registerOrReconnectPlayer("s1", "منى", TeamSide.RED)
        soloEngine.registerOrReconnectPlayer("s2", "طارق", TeamSide.BLUE)
        soloEngine.adjustPlayerAndTeamScoreUnits("s1", 600)
        soloEngine.adjustPlayerAndTeamScoreUnits("s2", 1000)

        val soloRec = MatchHistoryRecord.fromSnapshot("h-solo", soloEngine.snapshot(), 6000L)
        val soloRoundTrip = MatchHistoryRecord.fromJsonObject(soloRec.toJsonObject())
        assertEquals(GameMode.SOLO, soloRoundTrip.mode)
        assertEquals(2, soloRoundTrip.standings.size)
        assertEquals("طارق", soloRoundTrip.effectiveWinnerName())
        assertEquals("طارق", soloRoundTrip.standings[0].name)
        assertEquals(1000, soloRoundTrip.standings[0].scoreUnits)
        assertTrue(soloRoundTrip.buildRecapText().contains("طارق"))
    }

    @Test
    fun `restoreFromSnapshot preserves config scores phase history marks remote players offline and keeps rejoined player team`() {
        val original = QuizGameEngine(
            initialRoomName = "دوري الأبطال",
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.TEAMS,
            initialTeamCount = 3,
            initialTeamNames = mapOf(
                TeamSide.RED to "الأسود",
                TeamSide.BLUE to "الصقور",
                TeamSide.GREEN to "النسور"
            ),
            initialAnswerDurationMs = 7_000L,
            initialCooldownDurationMs = 4_000L,
            initialTargetThreshold = 15,
            timeProvider = FakeClock()
        )
        original.registerOrReconnectPlayer("p1", "أحمد", TeamSide.RED, isManual = false)
        original.registerOrReconnectPlayer("p2", "سارة", TeamSide.GREEN, isManual = false)
        original.registerOrReconnectPlayer("m1", "خالد", TeamSide.BLUE, isManual = true)

        original.adjustPlayerAndTeamScoreUnits("p2", 300)
        original.adjustPlayerAndTeamScoreUnits("m1", 150)
        original.buzz("p2") // active turn at the time process was killed
        original.setGateMode(BuzzerGateMode.TEAMS_ONLY, setOf(TeamSide.GREEN))

        val persistedJson = original.snapshot().toJsonString()
        val savedSnapshot = GameStateSnapshot.fromJsonString(persistedJson)

        val restoredEngine = QuizGameEngine(timeProvider = FakeClock(5_000L))
        val restored = restoredEngine.restoreFromSnapshot(savedSnapshot)

        assertEquals("دوري الأبطال", restored.roomName)
        assertEquals(GameMode.TEAMS, restored.mode)
        assertEquals(3, restored.teamCount)
        assertEquals(MatchPhase.IN_MATCH, restored.matchPhase)
        assertEquals("النسور", restored.teamName(TeamSide.GREEN))
        assertEquals(300, restored.teamScoreUnits(TeamSide.GREEN))
        assertEquals(150, restored.teamScoreUnits(TeamSide.BLUE))
        assertEquals(2, restored.recentHistory.size)
        assertEquals(BuzzerGateMode.TEAMS_ONLY, restored.gateMode)
        assertEquals(setOf(TeamSide.GREEN), restored.gateAllowedTeams)
        assertEquals(null, restored.activeResponderId)

        // Remote players wait offline until they rejoin; manual player stays available.
        assertFalse(restored.players.first { it.id == "p1" }.isConnected)
        assertFalse(restored.players.first { it.id == "p2" }.isConnected)
        assertTrue(restored.players.first { it.id == "m1" }.isConnected)

        // When p2 rejoins after restart (even sending RED), original team GREEN and +300 score remain intact.
        val afterRejoin = restoredEngine.registerOrReconnectPlayer("p2", "سارة", TeamSide.RED, isManual = false)
        val rejoinedP2 = afterRejoin.players.first { it.id == "p2" }
        assertTrue(rejoinedP2.isConnected)
        assertEquals(TeamSide.GREEN, rejoinedP2.team)
        assertEquals(300, rejoinedP2.contributionUnits)
    }

    @Test
    fun `restoreFromSnapshot preserves solo leaderboard scores elimination and winner`() {
        val solo = QuizGameEngine(
            initialRoomName = "تحدي الفردي",
            initialMatchPhase = MatchPhase.IN_MATCH,
            initialMode = GameMode.SOLO,
            initialTargetThreshold = 5,
            timeProvider = FakeClock()
        )
        solo.registerOrReconnectPlayer("s1", "عمر", TeamSide.RED)
        solo.registerOrReconnectPlayer("s2", "نور", TeamSide.RED)
        solo.adjustPlayerAndTeamScoreUnits("s2", 200)
        solo.adjustPlayerAndTeamScoreUnits("s1", -500)

        val saved = GameStateSnapshot.fromJsonString(solo.snapshot().toJsonString())
        val restoredEngine = QuizGameEngine(timeProvider = FakeClock(9_000L))
        val restored = restoredEngine.restoreFromSnapshot(saved)

        assertEquals(GameMode.SOLO, restored.mode)
        assertEquals(GameResultStatus.FINISHED, restored.resultStatus)
        assertEquals("s2", restored.winnerPlayerId)
        assertEquals(GameEndReason.ELIMINATION, restored.endReason)
        assertTrue(restored.isPlayerEliminated("s1"))
        assertEquals(200, restored.players.first { it.id == "s2" }.contributionUnits)
    }

    @Test
    fun `HostRoomService notification text shows room code and connected count`() {
        val full = HostRoomService.formatNotificationText(
            roomCode = "482915",
            playerCount = 6
        )
        assertTrue(full.contains("482915"))
        assertTrue(full.contains("6"))

        val withoutCode = HostRoomService.formatNotificationText(
            roomCode = "",
            playerCount = 0
        )
        assertTrue(withoutCode.contains("0"))
        assertFalse(withoutCode.startsWith(" •"))
    }
}
