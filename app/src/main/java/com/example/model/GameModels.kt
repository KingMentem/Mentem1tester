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
    const val NSD_SERVICE_TYPE = "_quizbuzzer._tcp."
    const val SCORE_UNIT_SCALE = 100 // 100 units == 1.00 point
}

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
    CLASSIC("جرس كلاسيك"),
    LASER("ليزر فضائي"),
    WHISTLE("صفارة سريعة"),
    HORN("بوق التحدي")
}

enum class TeamSide {
    RED,
    BLUE;

    fun opposite(): TeamSide = if (this == RED) BLUE else RED
}

enum class BuzzerGateMode(val arabicLabel: String) {
    OPEN_ALL("مفتوح للجميع"),
    LOCKED_ALL("مقفل على الجميع"),
    RED_ONLY("مفتوح للأحمر فقط"),
    BLUE_ONLY("مفتوح للأزرق فقط");

    fun allowsTeam(team: TeamSide): Boolean = when (this) {
        OPEN_ALL -> true
        LOCKED_ALL -> false
        RED_ONLY -> team == TeamSide.RED
        BLUE_ONLY -> team == TeamSide.BLUE
    }
}

enum class BuzzerVisualState {
    READY_GRAY,
    ANSWERING_GREEN,
    COOLDOWN_RED,
    LOCKED_RED
}

enum class GameResultStatus {
    PLAYING,
    RED_WIN_SCORE,
    BLUE_WIN_SCORE,
    RED_LOSE_NEGATIVE,
    BLUE_LOSE_NEGATIVE;

    val isGameOver: Boolean
        get() = this != PLAYING

    fun winningTeam(): TeamSide? = when (this) {
        PLAYING -> null
        RED_WIN_SCORE, BLUE_LOSE_NEGATIVE -> TeamSide.RED
        BLUE_WIN_SCORE, RED_LOSE_NEGATIVE -> TeamSide.BLUE
    }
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

data class BuzzAttempt(
    val playerId: String,
    val playerName: String,
    val team: TeamSide,
    val deltaMs: Long
)

data class ScoreEvent(
    val id: Long,
    val targetLabel: String,
    val deltaUnits: Int,
    val team: TeamSide,
    val playerId: String?
)

data class GameStateSnapshot(
    val roomName: String = "غرفة المسابقة",
    val teamRedName: String = "الفريق الأحمر",
    val teamBlueName: String = "الفريق الأزرق",
    val teamRedScoreUnits: Int = 0,
    val teamBlueScoreUnits: Int = 0,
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
    val autoLockAfterTurn: Boolean = false,
    val buzzOrder: List<BuzzAttempt> = emptyList(),
    val cooldowns: Map<String, Long> = emptyMap(),
    val resultStatus: GameResultStatus = GameResultStatus.PLAYING,
    val serverTimestampMs: Long = 0L,
    val recentHistory: List<ScoreEvent> = emptyList()
) {
    fun teamScoreUnits(team: TeamSide): Int =
        if (team == TeamSide.RED) teamRedScoreUnits else teamBlueScoreUnits

    fun assignedContributionSumUnits(team: TeamSide): Int =
        players.filter { it.team == team }.sumOf { it.contributionUnits }

    fun unassignedTeamUnits(team: TeamSide): Int =
        teamScoreUnits(team) - assignedContributionSumUnits(team)

    fun leadingTeam(): TeamSide? = when {
        teamRedScoreUnits > teamBlueScoreUnits -> TeamSide.RED
        teamBlueScoreUnits > teamRedScoreUnits -> TeamSide.BLUE
        else -> null
    }

    fun leadMarginUnits(): Int = abs(teamRedScoreUnits - teamBlueScoreUnits)

    fun mvpPlayer(): PlayerInfo? = players
        .filter { it.contributionCount > 0 || it.contributionUnits != 0 }
        .sortedWith(
            compareByDescending<PlayerInfo> { it.contributionUnits }
                .thenByDescending { it.correctCount }
                .thenByDescending { it.contributionCount }
        )
        .firstOrNull()

    fun isPlayerBlockedByGate(playerId: String): Boolean {
        val myTeam = players.find { it.id == playerId }?.team
        return when (gateMode) {
            BuzzerGateMode.OPEN_ALL -> false
            BuzzerGateMode.LOCKED_ALL -> true
            BuzzerGateMode.RED_ONLY -> myTeam != TeamSide.RED
            BuzzerGateMode.BLUE_ONLY -> myTeam != TeamSide.BLUE
        }
    }

    fun visualStateForPlayer(playerId: String, nowDeltaMs: Long = 0L): Pair<BuzzerVisualState, Long> {
        val adjAnswerMs = (answerRemainingMs - nowDeltaMs).coerceAtLeast(0L)
        val adjCooldownMs = ((cooldowns[playerId] ?: 0L) - nowDeltaMs).coerceAtLeast(0L)
        val overflowAfterAnswerMs = (nowDeltaMs - answerRemainingMs).coerceAtLeast(0L)

        return when {
            activeResponderId == playerId && adjAnswerMs > 0L ->
                BuzzerVisualState.ANSWERING_GREEN to adjAnswerMs
            activeResponderId == playerId && answerRemainingMs > 0L &&
                overflowAfterAnswerMs < cooldownDurationMs ->
                BuzzerVisualState.COOLDOWN_RED to (cooldownDurationMs - overflowAfterAnswerMs)
            activeResponderId != null && adjAnswerMs > 0L ->
                BuzzerVisualState.LOCKED_RED to adjAnswerMs
            adjCooldownMs > 0L ->
                BuzzerVisualState.COOLDOWN_RED to adjCooldownMs
            isPlayerBlockedByGate(playerId) ->
                BuzzerVisualState.LOCKED_RED to 0L
            else ->
                BuzzerVisualState.READY_GRAY to 0L
        }
    }

    fun toJsonString(): String {
        val root = JSONObject()
        root.put("roomName", roomName)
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
        root.put("autoLockAfterTurn", autoLockAfterTurn)
        root.put("resultStatus", resultStatus.name)
        root.put("serverTimestampMs", serverTimestampMs)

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
            buzzArr.put(bo)
        }
        root.put("buzzOrder", buzzArr)

        val cdObj = JSONObject()
        for ((pid, rem) in cooldowns) {
            cdObj.put(pid, rem)
        }
        root.put("cooldowns", cdObj)

        val histArr = JSONArray()
        for (ev in recentHistory.take(8)) {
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
        fun computeResultStatus(
            redScoreUnits: Int,
            blueScoreUnits: Int,
            thresholdPoints: Int = GameConstants.DEFAULT_TARGET_THRESHOLD
        ): GameResultStatus {
            val thresholdUnits = thresholdPoints * GameConstants.SCORE_UNIT_SCALE
            return when {
                redScoreUnits >= thresholdUnits -> GameResultStatus.RED_WIN_SCORE
                blueScoreUnits >= thresholdUnits -> GameResultStatus.BLUE_WIN_SCORE
                redScoreUnits <= -thresholdUnits -> GameResultStatus.RED_LOSE_NEGATIVE
                blueScoreUnits <= -thresholdUnits -> GameResultStatus.BLUE_LOSE_NEGATIVE
                else -> GameResultStatus.PLAYING
            }
        }

        fun fromJsonString(raw: String): GameStateSnapshot {
            val root = JSONObject(raw)
            val playersArr = root.optJSONArray("players") ?: JSONArray()
            val players = buildList {
                for (i in 0 until playersArr.length()) {
                    val po = playersArr.getJSONObject(i)
                    val contribUnits = if (po.has("contributionUnits")) {
                        po.optInt("contributionUnits", 0)
                    } else {
                        po.optInt("contributionScore", 0) * GameConstants.SCORE_UNIT_SCALE
                    }
                    add(
                        PlayerInfo(
                            id = po.getString("id"),
                            name = po.getString("name"),
                            team = TeamSide.valueOf(po.getString("team")),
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
                    val bo = buzzArr.getJSONObject(i)
                    add(
                        BuzzAttempt(
                            playerId = bo.getString("playerId"),
                            playerName = bo.getString("playerName"),
                            team = TeamSide.valueOf(bo.getString("team")),
                            deltaMs = bo.optLong("deltaMs", 0L)
                        )
                    )
                }
            }

            val cdObj = root.optJSONObject("cooldowns") ?: JSONObject()
            val cooldowns = buildMap {
                val keys = cdObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, cdObj.getLong(k))
                }
            }

            val histArr = root.optJSONArray("recentHistory") ?: JSONArray()
            val history = buildList {
                for (i in 0 until histArr.length()) {
                    val eo = histArr.getJSONObject(i)
                    val dUnits = if (eo.has("deltaUnits")) {
                        eo.optInt("deltaUnits", 0)
                    } else {
                        eo.optInt("delta", 0) * GameConstants.SCORE_UNIT_SCALE
                    }
                    add(
                        ScoreEvent(
                            id = eo.getLong("id"),
                            targetLabel = eo.getString("targetLabel"),
                            deltaUnits = dUnits,
                            team = TeamSide.valueOf(eo.getString("team")),
                            playerId = eo.optString("playerId").takeIf { it.isNotEmpty() && it != "null" }
                        )
                    )
                }
            }

            val activeTeamRaw = root.optString("activeResponderTeam")
                .takeIf { it.isNotEmpty() && it != "null" }
            val lastTeamRaw = root.optString("lastResponderTeam")
                .takeIf { it.isNotEmpty() && it != "null" }

            val gateMode = root.optString("gateMode")
                .takeIf { it.isNotEmpty() && it != "null" }
                ?.let { runCatching { BuzzerGateMode.valueOf(it) }.getOrNull() }
                ?: BuzzerGateMode.OPEN_ALL

            val redUnits = if (root.has("teamRedScoreUnits")) {
                root.optInt("teamRedScoreUnits", 0)
            } else {
                root.optInt("teamRedScore", 0) * GameConstants.SCORE_UNIT_SCALE
            }
            val blueUnits = if (root.has("teamBlueScoreUnits")) {
                root.optInt("teamBlueScoreUnits", 0)
            } else {
                root.optInt("teamBlueScore", 0) * GameConstants.SCORE_UNIT_SCALE
            }

            return GameStateSnapshot(
                roomName = root.optString("roomName", "غرفة المسابقة"),
                teamRedName = root.optString("teamRedName", "الفريق الأحمر"),
                teamBlueName = root.optString("teamBlueName", "الفريق الأزرق"),
                teamRedScoreUnits = redUnits,
                teamBlueScoreUnits = blueUnits,
                answerDurationMs = root.optLong("answerDurationMs", GameConstants.DEFAULT_ANSWER_DURATION_MS),
                cooldownDurationMs = root.optLong("cooldownDurationMs", GameConstants.DEFAULT_COOLDOWN_DURATION_MS),
                targetThreshold = root.optInt("targetThreshold", GameConstants.DEFAULT_TARGET_THRESHOLD),
                players = players,
                activeResponderId = root.optString("activeResponderId")
                    .takeIf { it.isNotEmpty() && it != "null" },
                activeResponderName = root.optString("activeResponderName")
                    .takeIf { it.isNotEmpty() && it != "null" },
                activeResponderTeam = activeTeamRaw?.let { TeamSide.valueOf(it) },
                answerRemainingMs = root.optLong("answerRemainingMs", 0L),
                lastResponderId = root.optString("lastResponderId")
                    .takeIf { it.isNotEmpty() && it != "null" },
                lastResponderName = root.optString("lastResponderName")
                    .takeIf { it.isNotEmpty() && it != "null" },
                lastResponderTeam = lastTeamRaw?.let { TeamSide.valueOf(it) },
                gateMode = gateMode,
                autoLockAfterTurn = root.optBoolean("autoLockAfterTurn", false),
                buzzOrder = buzzOrder,
                cooldowns = cooldowns,
                resultStatus = GameResultStatus.valueOf(
                    root.optString("resultStatus", GameResultStatus.PLAYING.name)
                ),
                serverTimestampMs = root.optLong("serverTimestampMs", 0L),
                recentHistory = history
            )
        }
    }
}
