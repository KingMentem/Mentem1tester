package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object GameConstants {
    const val DEFAULT_ANSWER_DURATION_MS = 5_000L
    const val DEFAULT_COOLDOWN_DURATION_MS = 3_000L
    const val DEFAULT_TARGET_THRESHOLD = 10
    const val SERVER_PORT = 8989
    const val WEB_SERVER_PORT = 8990
    const val DISCOVERY_UDP_PORT = 8991
    const val SCORE_UNIT_SCALE = 100 // 100 units == 1.00 point
    const val HEARTBEAT_INTERVAL_MS = 3_000L   // server re-sends full state when idle
    const val CLIENT_STALE_TIMEOUT_MS = 9_000L // client reconnects if nothing arrives for this long
    const val ROOM_CODE_LENGTH = 6
    const val MIN_TEAMS = 2
    const val MAX_TEAMS = 6
    const val MAX_PLAYERS = 30
    const val MAX_PLAYER_NAME_LEN = 24
    const val MAX_TEAM_NAME_LEN = 20
    const val FAIRNESS_ENABLED_DEFAULT = true
    const val DEFAULT_FAIRNESS_WINDOW_MS = 40L
    const val LAN_FAIRNESS_WINDOW_MS = 25L
    const val ONLINE_FAIRNESS_WINDOW_MS = 40L
    const val MIN_FAIRNESS_WINDOW_MS = 20L
    const val MAX_FAIRNESS_WINDOW_MS = 120L
    const val DEFAULT_TIE_THRESHOLD_MS = 8L
    const val MIN_TIE_THRESHOLD_MS = 2L
    const val MAX_TIE_THRESHOLD_MS = 20L
    const val MAX_PLAUSIBLE_LATENCY_MS = 600L
    const val MAX_RESPONDERS_PER_QUESTION = 6
    const val RESUME_BUZZ_GUARD_MS = 900L
    const val DEFAULT_RELAY_URL = "https://mentem-relay.onrender.com"
    const val RELAY_WARMUP_TIMEOUT_MS = 70_000L
    const val BEHIND_STATE_RESEND_THRESHOLD_MS = 1_000L
    const val DEVICE_STALE_AGE_MS = 5_000L
}

data class ConnectedDeviceInfo(
    val playerId: String,
    val playerName: String,
    val team: TeamSide,
    val pingMs: Long?,
    val lastSeenAgeMs: Long,
    val lastAckEpoch: Long?,
    val lastAckSeq: Long?,
    val isBehind: Boolean,
    val isStale: Boolean,
    val transport: String
)

object ScoreMath {
    const val SCALE = GameConstants.SCORE_UNIT_SCALE

    fun pointsToUnits(points: Double): Int = (points * SCALE).roundToInt()

    fun formatUnits(units: Int, showPlus: Boolean = true): String {
        if (units == 0) return "0"
        val sign = when {
            units < 0 -> "-"
            showPlus -> "+"
            else -> ""
        }
        val absUnits = abs(units)
        val whole = absUnits / SCALE
        val frac = absUnits % SCALE
        return when {
            frac == 0 -> "$sign$whole"
            frac % 10 == 0 -> String.format(Locale.US, "%s%d.%d", sign, whole, frac / 10)
            else -> String.format(Locale.US, "%s%d.%02d", sign, whole, frac)
        }
    }
}

enum class BuzzerSoundStyle(val arabicLabel: String) {
    CLASSIC("جرس الاستوديو"),
    HORN("بوق التحدي"),
    SIREN("سارينة حماسية"),
    LASER("ليزر فوري"),
    WHISTLE("صفارة الحكم"),
    BELL("جرس الملاكمة"),
    ARCADE("نغمة أركيد"),
    TURBO("إنذار سريع")
}

enum class GameMode(val arabicLabel: String) {
    TEAMS("نظام الفرق"),
    SOLO("نظام فردي")
}

enum class RoomConnectionMode(val arabicLabel: String) {
    ONLINE("أونلاين (أي شبكة)"),
    LAN("محلي (نفس الواي فاي — أدق)")
}

enum class ExpiryLockScope(val arabicLabel: String) {
    TEAM("الفريق كله"),
    PLAYER("اللاعب بس")
}

enum class ResponderOutcome {
    ACTIVE,
    EXPIRED_UNJUDGED,
    CORRECT,
    WRONG,
    IGNORED
}

data class ResponderRecord(
    val playerId: String,
    val playerName: String,
    val team: TeamSide,
    val outcome: ResponderOutcome,
    val buzzedAtMs: Long,
    val endedAtMs: Long = 0L
)

enum class QuestionCategory(val arabicLabel: String) {
    EGYPTIAN_MOVIE("🎬 فيلم مصري"),
    EGYPTIAN_ACTOR("🎭 ممثل مصري"),
    PLAYER_COACH("⚽ لاعب/مدرب"),
    ANIMAL("🐾 حيوان"),
    HISTORICAL_FIGURE("🏛️ شخصية تاريخية"),
    PUBLIC_FIGURE("🌍 شخصية عامة"),
    RIDDLE("🧩 لغز"),
    IQ_QUESTION("🧠 سؤال ذكاء");

    companion object {
        const val CYCLE_SIZE = 8

        fun forQuestion(questionNumber: Int): QuestionCategory {
            val idx = ((questionNumber - 1).coerceAtLeast(0)) % entries.size
            return entries[idx]
        }

        fun questionInCycle(questionNumber: Int): Int =
            ((questionNumber - 1).coerceAtLeast(0) % entries.size) + 1

        fun isFinalRound(questionNumber: Int): Boolean =
            questionNumber > 0 && questionNumber % 24 == 0
    }
}

enum class TeamSide(val defaultArabicName: String) {
    RED("الفريق الأحمر"),
    BLUE("الفريق الأزرق"),
    GREEN("الفريق الأخضر"),
    YELLOW("الفريق الأصفر"),
    PURPLE("الفريق البنفسجي"),
    ORANGE("الفريق البرتقالي");

    fun next(count: Int): TeamSide {
        val active = activeFor(count)
        val idx = active.indexOf(this)
        return if (idx < 0) active.first() else active[(idx + 1) % active.size]
    }

    companion object {
        fun activeFor(count: Int): List<TeamSide> =
            entries.take(count.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS))
    }
}

enum class BuzzerGateMode(val arabicLabel: String) {
    OPEN_ALL("مفتوح للجميع"),
    LOCKED_ALL("مقفل على الجميع"),
    TEAMS_ONLY("مفتوح لفرق محددة");

    fun allowsTeam(team: TeamSide, allowedTeams: Set<TeamSide> = emptySet()): Boolean = when (this) {
        OPEN_ALL -> true
        LOCKED_ALL -> false
        TEAMS_ONLY -> allowedTeams.contains(team)
    }
}

enum class BuzzerVisualState {
    READY_GRAY,
    ANSWERING_GREEN,
    COOLDOWN_RED,
    LOCKED_RED
}

enum class MatchPhase {
    LOBBY,
    IN_MATCH
}

enum class GameEndReason {
    NONE,
    SCORE,
    ELIMINATION
}

enum class GameResultStatus {
    PLAYING,
    FINISHED;

    val isGameOver: Boolean
        get() = this != PLAYING
}

data class PlayerInfo(
    val id: String,
    val name: String,
    val team: TeamSide,
    val contributionUnits: Int = 0,
    val contributionCount: Int = 0,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val isConnected: Boolean = true,
    val isManual: Boolean = false
)

enum class TieResolutionAction {
    PICK_PLAYER,
    REOPEN
}

data class FairnessConfig(
    val windowMs: Long = GameConstants.DEFAULT_FAIRNESS_WINDOW_MS,
    val tieMs: Long = GameConstants.DEFAULT_TIE_THRESHOLD_MS,
    val enabled: Boolean = GameConstants.FAIRNESS_ENABLED_DEFAULT
) {
    fun normalized(): FairnessConfig = FairnessConfig(
        windowMs = windowMs.coerceIn(GameConstants.MIN_FAIRNESS_WINDOW_MS, GameConstants.MAX_FAIRNESS_WINDOW_MS),
        tieMs = tieMs.coerceIn(GameConstants.MIN_TIE_THRESHOLD_MS, GameConstants.MAX_TIE_THRESHOLD_MS),
        enabled = enabled
    )
}

data class BuzzAttempt(
    val playerId: String,
    val playerName: String,
    val team: TeamSide,
    val deltaMs: Long,
    val deltaMicros: Long = deltaMs * 1_000L
) {
    fun formattedDeltaMs(): String {
        if (deltaMicros <= 0L) return "0.0 ms"
        val tenths = (deltaMicros + 50L) / 100L
        val whole = tenths / 10L
        val frac = tenths % 10L
        return "+$whole.$frac ms"
    }
}

data class ScoreEvent(
    val id: Long,
    val targetLabel: String,
    val deltaUnits: Int,
    val team: TeamSide,
    val playerId: String?
)

data class GameStateSnapshot(
    val roomName: String = "غرفة المسابقة",
    val mode: GameMode = GameMode.TEAMS,
    val teamCount: Int = 2,
    val teamNames: Map<TeamSide, String> = defaultTeamNamesMap(),
    val teamScoresUnits: Map<TeamSide, Int> = emptyMap(),
    val answerDurationMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS,
    val cooldownDurationMs: Long = GameConstants.DEFAULT_COOLDOWN_DURATION_MS,
    val targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    val players: List<PlayerInfo> = emptyList(),
    val activeResponderId: String? = null,
    val activeResponderName: String? = null,
    val activeResponderTeam: TeamSide? = null,
    val answerRemainingMs: Long = 0L,
    val lastResponderId: String? = null,
    val lastResponderName: String? = null,
    val lastResponderTeam: TeamSide? = null,
    val gateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL,
    val gateAllowedTeams: Set<TeamSide> = emptySet(),
    val autoLockAfterTurn: Boolean = false,
    val pointMultiplier: Int = 1,
    val blockWrongPlayerForRound: Boolean = false,
    val roundBlockedPlayerIds: Set<String> = emptySet(),
    val buzzOrder: List<BuzzAttempt> = emptyList(),
    val cooldowns: Map<String, Long> = emptyMap(),
    val resultStatus: GameResultStatus = GameResultStatus.PLAYING,
    val winnerTeam: TeamSide? = null,
    val winnerPlayerId: String? = null,
    val endReason: GameEndReason = GameEndReason.NONE,
    val matchPhase: MatchPhase = MatchPhase.IN_MATCH,
    val serverTimestampMs: Long = 0L,
    val recentHistory: List<ScoreEvent> = emptyList(),
    /** Monotonic version of the state; clients drop anything older than what they already show. */
    val seq: Long = 0L,
    /** Identifies one server run, so a restarted room (seq back to 0) is never mistaken for stale data. */
    val epoch: Long = 0L,
    /** When false the referee alone decides teams (players cannot switch themselves). */
    val allowTeamSwitch: Boolean = true,
    /** Player IDs involved in an unresolved technical tie; while non-empty buzzers stay locked. */
    val techTie: List<String> = emptyList(),
    /** Authoritative fairness window and tie threshold settings. */
    val fairness: FairnessConfig = FairnessConfig(),
    /** Monotonic 1-based question counter (every 8 categories cycle; every 24 auto-doubles). */
    val questionNumber: Int = 1,
    /** Whether a timed-out player locks their whole team or only themselves until judged. */
    val expiryLockScope: ExpiryLockScope = ExpiryLockScope.TEAM,
    /** First unjudged timed-out responder waiting on referee decision. */
    val awaitingJudgeId: String? = null,
    /** Up to 6 responders tracked for the current question. */
    val responders: List<ResponderRecord> = emptyList()
) {
    // Computed compatibility properties for legacy 2-team callers
    val teamRedName: String
        get() = teamName(TeamSide.RED)

    val teamBlueName: String
        get() = teamName(TeamSide.BLUE)

    val teamRedScoreUnits: Int
        get() = teamScoreUnits(TeamSide.RED)

    val teamBlueScoreUnits: Int
        get() = teamScoreUnits(TeamSide.BLUE)

    fun activeTeams(): List<TeamSide> =
        if (mode == GameMode.SOLO) emptyList() else TeamSide.activeFor(teamCount)

    fun teamName(team: TeamSide): String =
        teamNames[team]?.takeIf { it.isNotBlank() } ?: team.defaultArabicName

    fun teamScoreUnits(team: TeamSide): Int =
        teamScoresUnits[team] ?: 0

    fun winningTeam(): TeamSide? =
        if (resultStatus.isGameOver && mode == GameMode.TEAMS) winnerTeam else null

    fun winnerPlayer(): PlayerInfo? =
        winnerPlayerId?.let { id -> players.find { it.id == id } }

    fun targetThresholdUnits(): Int =
        targetThreshold * GameConstants.SCORE_UNIT_SCALE

    fun isTeamEliminated(team: TeamSide): Boolean =
        mode == GameMode.TEAMS &&
            team in activeTeams() &&
            teamScoreUnits(team) <= -targetThresholdUnits()

    fun isPlayerEliminated(playerId: String): Boolean {
        val player = players.find { it.id == playerId } ?: return false
        return if (mode == GameMode.SOLO) {
            player.contributionUnits <= -targetThresholdUnits()
        } else {
            isTeamEliminated(player.team)
        }
    }

    fun assignedContributionSumUnits(team: TeamSide): Int =
        players.filter { it.team == team }.sumOf { it.contributionUnits }

    fun unassignedTeamUnits(team: TeamSide): Int =
        teamScoreUnits(team) - assignedContributionSumUnits(team)

    fun leadingTeam(): TeamSide? {
        if (mode == GameMode.SOLO) return null
        val active = activeTeams()
        if (active.isEmpty()) return null
        val maxScore = active.maxOf { teamScoreUnits(it) }
        val leaders = active.filter { teamScoreUnits(it) == maxScore }
        return if (leaders.size == 1) leaders.single() else null
    }

    fun leadMarginUnits(): Int {
        if (mode == GameMode.SOLO) {
            val ranked = rankedPlayers()
            return if (ranked.size >= 2) ranked[0].contributionUnits - ranked[1].contributionUnits else 0
        }
        val sorted = activeTeams().map { teamScoreUnits(it) }.sortedDescending()
        return if (sorted.size >= 2) sorted[0] - sorted[1] else 0
    }

    fun rankedPlayers(): List<PlayerInfo> = players.sortedWith(
        compareByDescending<PlayerInfo> { it.contributionUnits }
            .thenByDescending { it.correctCount }
            .thenBy { it.wrongCount }
    )

    fun mvpPlayer(): PlayerInfo? = rankedPlayers()
        .firstOrNull { it.contributionCount > 0 || it.contributionUnits != 0 }

    fun isPlayerBlockedByGate(playerId: String): Boolean {
        if (mode == GameMode.SOLO) {
            return gateMode == BuzzerGateMode.LOCKED_ALL
        }
        val myTeam = players.find { it.id == playerId }?.team ?: return true
        return !gateMode.allowsTeam(myTeam, gateAllowedTeams)
    }

    fun isPlayerBlockedForRound(playerId: String): Boolean =
        roundBlockedPlayerIds.contains(playerId)

    fun expiredUnjudgedResponders(): List<ResponderRecord> =
        responders.filter { it.outcome == ResponderOutcome.EXPIRED_UNJUDGED }

    fun isExpiredUnjudged(playerId: String): Boolean =
        responders.any { it.playerId == playerId && it.outcome == ResponderOutcome.EXPIRED_UNJUDGED }

    fun isPlayerExpiryLocked(playerId: String): Boolean {
        val expired = expiredUnjudgedResponders()
        if (expired.isEmpty()) return false
        val player = players.find { it.id == playerId } ?: return false
        return if (mode == GameMode.SOLO || expiryLockScope == ExpiryLockScope.PLAYER) {
            expired.any { it.playerId == playerId }
        } else {
            expired.any { it.team == player.team }
        }
    }

    fun hasStealOpportunity(): Boolean =
        activeResponderId == null && expiredUnjudgedResponders().isNotEmpty()

    fun questionCategory(): QuestionCategory = QuestionCategory.forQuestion(questionNumber)

    fun isFinalRound(): Boolean = QuestionCategory.isFinalRound(questionNumber)

    fun visualStateForPlayer(playerId: String, nowDeltaMs: Long = 0L): Pair<BuzzerVisualState, Long> {
        if (matchPhase == MatchPhase.LOBBY) {
            return BuzzerVisualState.LOCKED_RED to 0L
        }
        if (techTie.isNotEmpty() || isPlayerEliminated(playerId)) {
            return BuzzerVisualState.LOCKED_RED to 0L
        }
        val adjAnswerMs = (answerRemainingMs - nowDeltaMs).coerceAtLeast(0L)
        val adjCooldownMs = ((cooldowns[playerId] ?: 0L) - nowDeltaMs).coerceAtLeast(0L)

        return when {
            activeResponderId == playerId && adjAnswerMs > 0L ->
                BuzzerVisualState.ANSWERING_GREEN to adjAnswerMs
            activeResponderId == playerId && answerRemainingMs > 0L ->
                BuzzerVisualState.LOCKED_RED to 0L
            activeResponderId != null && adjAnswerMs > 0L ->
                BuzzerVisualState.LOCKED_RED to adjAnswerMs
            adjCooldownMs > 0L ->
                BuzzerVisualState.COOLDOWN_RED to adjCooldownMs
            isPlayerBlockedByGate(playerId) ||
                isPlayerBlockedForRound(playerId) ||
                isPlayerExpiryLocked(playerId) ->
                BuzzerVisualState.LOCKED_RED to 0L
            else ->
                BuzzerVisualState.READY_GRAY to 0L
        }
    }

    private fun legacyResultStatusWireString(): String {
        if (resultStatus == GameResultStatus.PLAYING) return "PLAYING"
        if (mode == GameMode.TEAMS && teamCount == 2) {
            return when {
                endReason == GameEndReason.SCORE && winnerTeam == TeamSide.RED -> "RED_WIN_SCORE"
                endReason == GameEndReason.SCORE && winnerTeam == TeamSide.BLUE -> "BLUE_WIN_SCORE"
                endReason == GameEndReason.ELIMINATION && winnerTeam == TeamSide.RED -> "BLUE_LOSE_NEGATIVE"
                endReason == GameEndReason.ELIMINATION && winnerTeam == TeamSide.BLUE -> "RED_LOSE_NEGATIVE"
                else -> "RED_WIN_SCORE"
            }
        }
        return "RED_WIN_SCORE"
    }

    fun toJsonString(): String {
        val root = JSONObject()
        root.put("roomName", roomName)
        root.put("mode", mode.name)
        root.put("teamCount", teamCount)

        val namesObj = JSONObject()
        val scoresObj = JSONObject()
        val active = TeamSide.activeFor(teamCount)
        for (team in active) {
            namesObj.put(team.name, teamName(team))
            scoresObj.put(team.name, teamScoreUnits(team))
        }
        root.put("teamNames", namesObj)
        root.put("teamScoresUnits", scoresObj)

        // Legacy fields preserved for backward compatibility
        root.put("teamRedName", teamRedName)
        root.put("teamBlueName", teamBlueName)
        root.put("teamRedScoreUnits", teamRedScoreUnits)
        root.put("teamBlueScoreUnits", teamBlueScoreUnits)

        root.put("answerDurationMs", answerDurationMs)
        root.put("cooldownDurationMs", cooldownDurationMs)
        root.put("targetThreshold", targetThreshold)
        root.put("activeResponderId", activeResponderId ?: JSONObject.NULL)
        root.put("activeResponderName", activeResponderName ?: JSONObject.NULL)
        root.put("activeResponderTeam", activeResponderTeam?.name ?: JSONObject.NULL)
        root.put("answerRemainingMs", answerRemainingMs)
        root.put("lastResponderId", lastResponderId ?: JSONObject.NULL)
        root.put("lastResponderName", lastResponderName ?: JSONObject.NULL)
        root.put("lastResponderTeam", lastResponderTeam?.name ?: JSONObject.NULL)
        root.put("gateMode", gateMode.name)
        val allowedArr = JSONArray()
        for (t in gateAllowedTeams) allowedArr.put(t.name)
        root.put("gateAllowedTeams", allowedArr)

        root.put("autoLockAfterTurn", autoLockAfterTurn)
        root.put("pointMultiplier", pointMultiplier)
        root.put("blockWrongPlayerForRound", blockWrongPlayerForRound)
        val blockedArr = JSONArray()
        for (bid in roundBlockedPlayerIds) blockedArr.put(bid)
        root.put("roundBlockedPlayerIds", blockedArr)

        root.put("resultStatus", legacyResultStatusWireString())
        root.put("winnerTeam", winnerTeam?.name ?: JSONObject.NULL)
        root.put("winnerPlayerId", winnerPlayerId ?: JSONObject.NULL)
        root.put("endReason", endReason.name)

        root.put("matchPhase", matchPhase.name)
        root.put("serverTimestampMs", serverTimestampMs)
        root.put("seq", seq)
        root.put("epoch", epoch)
        root.put("allowTeamSwitch", allowTeamSwitch)
        root.put("questionNumber", questionNumber)
        root.put("expiryLockScope", expiryLockScope.name)
        root.put("awaitingJudgeId", awaitingJudgeId ?: JSONObject.NULL)

        val tieArr = JSONArray()
        for (pid in techTie) tieArr.put(pid)
        root.put("techTie", tieArr)

        val fairnessObj = JSONObject()
        fairnessObj.put("windowMs", fairness.windowMs)
        fairnessObj.put("tieMs", fairness.tieMs)
        fairnessObj.put("enabled", fairness.enabled)
        root.put("fairness", fairnessObj)

        val respArr = JSONArray()
        for (r in responders) {
            val ro = JSONObject()
            ro.put("playerId", r.playerId)
            ro.put("playerName", r.playerName)
            ro.put("team", r.team.name)
            ro.put("outcome", r.outcome.name)
            ro.put("buzzedAtMs", r.buzzedAtMs)
            ro.put("endedAtMs", r.endedAtMs)
            respArr.put(ro)
        }
        root.put("responders", respArr)

        val playersArr = JSONArray()
        for (p in players) {
            val po = JSONObject()
            po.put("id", p.id)
            po.put("name", p.name)
            po.put("team", p.team.name)
            po.put("contributionUnits", p.contributionUnits)
            po.put("contributionCount", p.contributionCount)
            po.put("correctCount", p.correctCount)
            po.put("wrongCount", p.wrongCount)
            po.put("isConnected", p.isConnected)
            po.put("isManual", p.isManual)
            playersArr.put(po)
        }
        root.put("players", playersArr)

        val buzzArr = JSONArray()
        for (b in buzzOrder) {
            val bo = JSONObject()
            bo.put("playerId", b.playerId)
            bo.put("playerName", b.playerName)
            bo.put("team", b.team.name)
            bo.put("deltaMs", b.deltaMs)
            bo.put("deltaMicros", b.deltaMicros)
            buzzArr.put(bo)
        }
        root.put("buzzOrder", buzzArr)

        val cdObj = JSONObject()
        for ((pid, rem) in cooldowns) {
            cdObj.put(pid, rem)
        }
        root.put("cooldowns", cdObj)

        val histArr = JSONArray()
        for (ev in recentHistory.take(10)) {
            val eo = JSONObject()
            eo.put("id", ev.id)
            eo.put("targetLabel", ev.targetLabel)
            eo.put("deltaUnits", ev.deltaUnits)
            eo.put("team", ev.team.name)
            eo.put("playerId", ev.playerId ?: JSONObject.NULL)
            histArr.put(eo)
        }
        root.put("recentHistory", histArr)
        return root.toString()
    }

    companion object {
        fun defaultTeamNamesMap(): Map<TeamSide, String> =
            TeamSide.entries.associateWith { it.defaultArabicName }

        fun fromJsonString(raw: String): GameStateSnapshot {
            val root = JSONObject(raw)

            val parsedMode = root.optString("mode")
                .takeIf { it.isNotEmpty() && it != "null" }
                ?.let { runCatching { GameMode.valueOf(it) }.getOrNull() }
                ?: GameMode.TEAMS

            val parsedTeamCount = root.optInt("teamCount", GameConstants.MIN_TEAMS)
                .coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)

            val parsedTeamNames = defaultTeamNamesMap().toMutableMap()
            val legacyRedName = root.optString("teamRedName", "")
            val legacyBlueName = root.optString("teamBlueName", "")
            if (legacyRedName.isNotBlank() && legacyRedName != "null") {
                parsedTeamNames[TeamSide.RED] = legacyRedName.take(GameConstants.MAX_TEAM_NAME_LEN)
            }
            if (legacyBlueName.isNotBlank() && legacyBlueName != "null") {
                parsedTeamNames[TeamSide.BLUE] = legacyBlueName.take(GameConstants.MAX_TEAM_NAME_LEN)
            }
            val namesObj = root.optJSONObject("teamNames")
            if (namesObj != null) {
                val keys = namesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val team = parseTeamOrNull(key) ?: continue
                    val value = namesObj.optString(key, "").trim().take(GameConstants.MAX_TEAM_NAME_LEN)
                    if (value.isNotEmpty() && value != "null") {
                        parsedTeamNames[team] = value
                    }
                }
            }

            val parsedScores = mutableMapOf<TeamSide, Int>()
            val legacyRedUnits = if (root.has("teamRedScoreUnits")) {
                root.optInt("teamRedScoreUnits", 0)
            } else {
                root.optInt("teamRedScore", 0) * GameConstants.SCORE_UNIT_SCALE
            }
            val legacyBlueUnits = if (root.has("teamBlueScoreUnits")) {
                root.optInt("teamBlueScoreUnits", 0)
            } else {
                root.optInt("teamBlueScore", 0) * GameConstants.SCORE_UNIT_SCALE
            }
            parsedScores[TeamSide.RED] = legacyRedUnits
            parsedScores[TeamSide.BLUE] = legacyBlueUnits
            val scoresObj = root.optJSONObject("teamScoresUnits")
            if (scoresObj != null) {
                val keys = scoresObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val team = parseTeamOrNull(key) ?: continue
                    parsedScores[team] = scoresObj.optInt(key, 0)
                }
            }

            val playersArr = root.optJSONArray("players") ?: JSONArray()
            val players = buildList {
                for (i in 0 until playersArr.length()) {
                    val po = playersArr.optJSONObject(i) ?: continue
                    val pid = po.optString("id", "").takeIf { it.isNotEmpty() } ?: continue
                    val pName = po.optString("name", "لاعب").take(GameConstants.MAX_PLAYER_NAME_LEN)
                    val contribUnits = if (po.has("contributionUnits")) {
                        po.optInt("contributionUnits", 0)
                    } else {
                        po.optInt("contributionScore", 0) * GameConstants.SCORE_UNIT_SCALE
                    }
                    add(
                        PlayerInfo(
                            id = pid,
                            name = pName,
                            team = parseTeam(po.optString("team")),
                            contributionUnits = contribUnits,
                            contributionCount = po.optInt("contributionCount", 0),
                            correctCount = po.optInt("correctCount", 0),
                            wrongCount = po.optInt("wrongCount", 0),
                            isConnected = po.optBoolean("isConnected", true),
                            isManual = po.optBoolean("isManual", false)
                        )
                    )
                }
            }

            val buzzArr = root.optJSONArray("buzzOrder") ?: JSONArray()
            val buzzOrder = buildList {
                for (i in 0 until buzzArr.length()) {
                    val bo = buzzArr.optJSONObject(i) ?: continue
                    val pid = bo.optString("playerId", "").takeIf { it.isNotEmpty() } ?: continue
                    val deltaMs = bo.optLong("deltaMs", 0L)
                    val deltaMicros = bo.optLong("deltaMicros", deltaMs * 1_000L)
                    add(
                        BuzzAttempt(
                            playerId = pid,
                            playerName = bo.optString("playerName", "لاعب"),
                            team = parseTeam(bo.optString("team")),
                            deltaMs = deltaMs,
                            deltaMicros = deltaMicros
                        )
                    )
                }
            }

            val cdObj = root.optJSONObject("cooldowns") ?: JSONObject()
            val cooldowns = buildMap {
                val keys = cdObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, cdObj.optLong(k, 0L))
                }
            }

            val histArr = root.optJSONArray("recentHistory") ?: JSONArray()
            val history = buildList {
                for (i in 0 until histArr.length()) {
                    val eo = histArr.optJSONObject(i) ?: continue
                    val dUnits = if (eo.has("deltaUnits")) {
                        eo.optInt("deltaUnits", 0)
                    } else {
                        eo.optInt("delta", 0) * GameConstants.SCORE_UNIT_SCALE
                    }
                    add(
                        ScoreEvent(
                            id = eo.optLong("id", 0L),
                            targetLabel = eo.optString("targetLabel", ""),
                            deltaUnits = dUnits,
                            team = parseTeam(eo.optString("team")),
                            playerId = eo.optString("playerId").takeIf { it.isNotEmpty() && it != "null" }
                        )
                    )
                }
            }

            val activeTeamRaw = root.optString("activeResponderTeam")
                .takeIf { it.isNotEmpty() && it != "null" }
            val lastTeamRaw = root.optString("lastResponderTeam")
                .takeIf { it.isNotEmpty() && it != "null" }

            val rawGateMode = root.optString("gateMode")
                .takeIf { it.isNotEmpty() && it != "null" }
            val parsedAllowedTeams = buildSet {
                val allowedArr = root.optJSONArray("gateAllowedTeams")
                if (allowedArr != null) {
                    for (i in 0 until allowedArr.length()) {
                        parseTeamOrNull(allowedArr.optString(i))?.let { add(it) }
                    }
                }
            }
            val (gateMode, gateAllowedTeams) = when (rawGateMode) {
                "OPEN_ALL" -> BuzzerGateMode.OPEN_ALL to emptySet()
                "LOCKED_ALL" -> BuzzerGateMode.LOCKED_ALL to emptySet()
                "RED_ONLY" -> BuzzerGateMode.TEAMS_ONLY to setOf(TeamSide.RED)
                "BLUE_ONLY" -> BuzzerGateMode.TEAMS_ONLY to setOf(TeamSide.BLUE)
                "TEAMS_ONLY" -> BuzzerGateMode.TEAMS_ONLY to parsedAllowedTeams
                else -> BuzzerGateMode.OPEN_ALL to emptySet()
            }

            val parsedMatchPhase = root.optString("matchPhase")
                .takeIf { it.isNotEmpty() && it != "null" }
                ?.let { runCatching { MatchPhase.valueOf(it) }.getOrNull() }
                ?: MatchPhase.IN_MATCH

            val blockedArr = root.optJSONArray("roundBlockedPlayerIds") ?: JSONArray()
            val roundBlockedIds = buildSet {
                for (i in 0 until blockedArr.length()) {
                    val v = blockedArr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }

            val rawResult = root.optString("resultStatus", GameResultStatus.PLAYING.name)
            val hasExplicitEndReason = root.has("endReason") &&
                root.optString("endReason").let { it.isNotEmpty() && it != "null" }
            val rawWinnerTeam = root.optString("winnerTeam")
                .takeIf { it.isNotEmpty() && it != "null" }
            val rawWinnerPlayerId = root.optString("winnerPlayerId")
                .takeIf { it.isNotEmpty() && it != "null" }

            val resultStatus: GameResultStatus
            val winnerTeam: TeamSide?
            val winnerPlayerId: String?
            val endReason: GameEndReason

            if (hasExplicitEndReason) {
                resultStatus = when (rawResult) {
                    "PLAYING" -> GameResultStatus.PLAYING
                    "FINISHED", "RED_WIN_SCORE", "BLUE_WIN_SCORE", "RED_LOSE_NEGATIVE", "BLUE_LOSE_NEGATIVE" ->
                        GameResultStatus.FINISHED
                    else -> GameResultStatus.PLAYING
                }
                endReason = runCatching { GameEndReason.valueOf(root.optString("endReason")) }
                    .getOrDefault(GameEndReason.NONE)
                winnerTeam = parseTeamOrNull(rawWinnerTeam)
                winnerPlayerId = rawWinnerPlayerId
            } else {
                when (rawResult) {
                    "RED_WIN_SCORE" -> {
                        resultStatus = GameResultStatus.FINISHED
                        winnerTeam = TeamSide.RED
                        winnerPlayerId = null
                        endReason = GameEndReason.SCORE
                    }
                    "BLUE_WIN_SCORE" -> {
                        resultStatus = GameResultStatus.FINISHED
                        winnerTeam = TeamSide.BLUE
                        winnerPlayerId = null
                        endReason = GameEndReason.SCORE
                    }
                    "RED_LOSE_NEGATIVE" -> {
                        resultStatus = GameResultStatus.FINISHED
                        winnerTeam = TeamSide.BLUE
                        winnerPlayerId = null
                        endReason = GameEndReason.ELIMINATION
                    }
                    "BLUE_LOSE_NEGATIVE" -> {
                        resultStatus = GameResultStatus.FINISHED
                        winnerTeam = TeamSide.RED
                        winnerPlayerId = null
                        endReason = GameEndReason.ELIMINATION
                    }
                    "FINISHED" -> {
                        resultStatus = GameResultStatus.FINISHED
                        winnerTeam = parseTeamOrNull(rawWinnerTeam)
                        winnerPlayerId = rawWinnerPlayerId
                        endReason = GameEndReason.SCORE
                    }
                    else -> {
                        resultStatus = GameResultStatus.PLAYING
                        winnerTeam = null
                        winnerPlayerId = null
                        endReason = GameEndReason.NONE
                    }
                }
            }

            val tieArr = root.optJSONArray("techTie") ?: JSONArray()
            val techTie = buildList {
                for (i in 0 until tieArr.length()) {
                    val pid = tieArr.optString(i)
                    if (pid.isNotBlank()) add(pid)
                }
            }

            val fairnessObj = root.optJSONObject("fairness")
            val parsedFairness = if (fairnessObj != null) {
                FairnessConfig(
                    windowMs = fairnessObj.optLong("windowMs", GameConstants.DEFAULT_FAIRNESS_WINDOW_MS),
                    tieMs = fairnessObj.optLong("tieMs", GameConstants.DEFAULT_TIE_THRESHOLD_MS),
                    enabled = fairnessObj.optBoolean("enabled", GameConstants.FAIRNESS_ENABLED_DEFAULT)
                ).normalized()
            } else {
                FairnessConfig()
            }

            val respArr = root.optJSONArray("responders") ?: JSONArray()
            val responders = buildList {
                for (i in 0 until respArr.length()) {
                    val ro = respArr.optJSONObject(i) ?: continue
                    val pid = ro.optString("playerId", "").takeIf { it.isNotEmpty() } ?: continue
                    val outcome = runCatching {
                        ResponderOutcome.valueOf(ro.optString("outcome"))
                    }.getOrNull() ?: ResponderOutcome.EXPIRED_UNJUDGED
                    add(
                        ResponderRecord(
                            playerId = pid,
                            playerName = ro.optString("playerName", "لاعب"),
                            team = parseTeam(ro.optString("team")),
                            outcome = outcome,
                            buzzedAtMs = ro.optLong("buzzedAtMs", 0L),
                            endedAtMs = ro.optLong("endedAtMs", 0L)
                        )
                    )
                }
            }

            val parsedExpiryScope = root.optString("expiryLockScope")
                .takeIf { it.isNotEmpty() && it != "null" }
                ?.let { runCatching { ExpiryLockScope.valueOf(it) }.getOrNull() }
                ?: ExpiryLockScope.TEAM

            return GameStateSnapshot(
                roomName = root.optString("roomName", "غرفة المسابقة"),
                mode = parsedMode,
                teamCount = parsedTeamCount,
                teamNames = parsedTeamNames,
                teamScoresUnits = parsedScores,
                answerDurationMs = root.optLong("answerDurationMs", GameConstants.DEFAULT_ANSWER_DURATION_MS),
                cooldownDurationMs = root.optLong("cooldownDurationMs", GameConstants.DEFAULT_COOLDOWN_DURATION_MS),
                targetThreshold = root.optInt("targetThreshold", GameConstants.DEFAULT_TARGET_THRESHOLD),
                players = players,
                activeResponderId = root.optString("activeResponderId")
                    .takeIf { it.isNotEmpty() && it != "null" },
                activeResponderName = root.optString("activeResponderName")
                    .takeIf { it.isNotEmpty() && it != "null" },
                activeResponderTeam = activeTeamRaw?.let { parseTeamOrNull(it) },
                answerRemainingMs = root.optLong("answerRemainingMs", 0L),
                lastResponderId = root.optString("lastResponderId")
                    .takeIf { it.isNotEmpty() && it != "null" },
                lastResponderName = root.optString("lastResponderName")
                    .takeIf { it.isNotEmpty() && it != "null" },
                lastResponderTeam = lastTeamRaw?.let { parseTeamOrNull(it) },
                gateMode = gateMode,
                gateAllowedTeams = gateAllowedTeams,
                autoLockAfterTurn = root.optBoolean("autoLockAfterTurn", false),
                pointMultiplier = root.optInt("pointMultiplier", 1).coerceIn(1, 3),
                blockWrongPlayerForRound = root.optBoolean("blockWrongPlayerForRound", false),
                roundBlockedPlayerIds = roundBlockedIds,
                buzzOrder = buzzOrder,
                cooldowns = cooldowns,
                resultStatus = resultStatus,
                winnerTeam = winnerTeam,
                winnerPlayerId = winnerPlayerId,
                endReason = endReason,
                matchPhase = parsedMatchPhase,
                serverTimestampMs = root.optLong("serverTimestampMs", 0L),
                recentHistory = history,
                seq = root.optLong("seq", 0L),
                epoch = root.optLong("epoch", 0L),
                allowTeamSwitch = root.optBoolean("allowTeamSwitch", true),
                techTie = techTie,
                fairness = parsedFairness,
                questionNumber = root.optInt("questionNumber", 1).coerceAtLeast(1),
                expiryLockScope = parsedExpiryScope,
                awaitingJudgeId = root.optString("awaitingJudgeId")
                    .takeIf { it.isNotEmpty() && it != "null" },
                responders = responders
            )
        }

        private fun parseTeamOrNull(raw: String?): TeamSide? =
            raw?.let { r -> runCatching { TeamSide.valueOf(r) }.getOrNull() }

        private fun parseTeam(raw: String?): TeamSide = parseTeamOrNull(raw) ?: TeamSide.RED
    }
}
