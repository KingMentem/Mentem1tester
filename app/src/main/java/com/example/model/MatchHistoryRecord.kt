package com.example.model

import org.json.JSONArray
import org.json.JSONObject

data class StandingEntry(
    val name: String,
    val scoreUnits: Int,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val teamId: String? = null
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("name", name)
        put("scoreUnits", scoreUnits)
        put("correctCount", correctCount)
        put("wrongCount", wrongCount)
        if (!teamId.isNullOrBlank()) {
            put("teamId", teamId)
        }
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): StandingEntry? {
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) return null
            return StandingEntry(
                name = name,
                scoreUnits = obj.optInt("scoreUnits", 0),
                correctCount = obj.optInt("correctCount", 0),
                wrongCount = obj.optInt("wrongCount", 0),
                teamId = obj.optString("teamId", "").ifBlank { null }
            )
        }
    }
}

/**
 * Immutable persisted archive entry for a completed or scored quiz match.
 */
data class MatchHistoryRecord(
    val id: String,
    val timestampMs: Long,
    val roomName: String,
    val mode: GameMode = GameMode.TEAMS,
    val standings: List<StandingEntry> = emptyList(),
    val winnerName: String? = null,
    val teamRedName: String = TeamSide.RED.defaultArabicName,
    val teamBlueName: String = TeamSide.BLUE.defaultArabicName,
    val redScoreUnits: Int = 0,
    val blueScoreUnits: Int = 0,
    val winnerSide: TeamSide? = null,
    val mvpName: String? = null,
    val mvpContributionUnits: Int = 0,
    val targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    val playerCount: Int = 0,
    val cloudRecapText: String? = null
) {
    fun effectiveStandings(): List<StandingEntry> {
        if (standings.isNotEmpty()) return standings
        return listOf(
            StandingEntry(
                name = teamRedName,
                scoreUnits = redScoreUnits,
                teamId = TeamSide.RED.name
            ),
            StandingEntry(
                name = teamBlueName,
                scoreUnits = blueScoreUnits,
                teamId = TeamSide.BLUE.name
            )
        ).sortedByDescending { it.scoreUnits }
    }

    fun effectiveWinnerName(): String? {
        val explicit = winnerName?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        return when (winnerSide) {
            TeamSide.RED -> teamRedName
            TeamSide.BLUE -> teamBlueName
            null -> null
            else -> winnerSide.defaultArabicName
        }
    }

    fun toJsonObject(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("timestampMs", timestampMs)
            put("roomName", roomName)
            put("mode", mode.name)
            val standingsArr = JSONArray()
            for (s in effectiveStandings()) {
                standingsArr.put(s.toJsonObject())
            }
            put("standings", standingsArr)
            put("winnerName", effectiveWinnerName() ?: "")
            put("teamRedName", teamRedName)
            put("teamBlueName", teamBlueName)
            put("redScoreUnits", redScoreUnits)
            put("blueScoreUnits", blueScoreUnits)
            put("winnerSide", winnerSide?.name ?: "TIE")
            put("mvpName", mvpName ?: "")
            put("mvpContributionUnits", mvpContributionUnits)
            put("targetThreshold", targetThreshold)
            put("playerCount", playerCount)
        }
    }

    fun buildRecapText(): String {
        if (!cloudRecapText.isNullOrBlank()) {
            return cloudRecapText
        }
        val resolvedWinner = effectiveWinnerName()
        val headline = when {
            resolvedWinner != null -> "🏆 الفائز: $resolvedWinner"
            mode == GameMode.SOLO -> "🤝 تعادل في الصدارة"
            else -> "🤝 تعادل بين الفرق"
        }
        return buildString {
            appendLine("Mentem Vs • $roomName (${mode.arabicLabel})")
            appendLine(headline)
            effectiveStandings().forEachIndexed { idx, entry ->
                val judged = entry.correctCount + entry.wrongCount
                val accSuffix = if (judged > 0) " (${entry.correctCount}✓ ${entry.wrongCount}✗)" else ""
                appendLine("${idx + 1}. ${entry.name}: ${formatUnits(entry.scoreUnits)}$accSuffix")
            }
            if (!mvpName.isNullOrBlank()) {
                appendLine("⭐ بطل الجولة: $mvpName (${formatUnits(mvpContributionUnits)})")
            }
        }.trim()
    }

    private fun formatUnits(units: Int): String {
        return ScoreMath.formatUnits(units, showPlus = true)
    }

    companion object {
        fun fromSnapshot(
            sessionId: String,
            snapshot: GameStateSnapshot,
            timestampMs: Long = System.currentTimeMillis()
        ): MatchHistoryRecord {
            val mvp = snapshot.mvpPlayer()
            return if (snapshot.mode == GameMode.SOLO) {
                val ranked = snapshot.rankedPlayers()
                val standings = ranked.map { p ->
                    StandingEntry(
                        name = p.name,
                        scoreUnits = p.contributionUnits,
                        correctCount = p.correctCount,
                        wrongCount = p.wrongCount,
                        teamId = null
                    )
                }
                val explicitWinner = snapshot.winnerPlayer()
                val leaderWinner = if (explicitWinner != null) {
                    explicitWinner
                } else {
                    val top = ranked.firstOrNull()
                    if (top != null &&
                        ranked.count { it.contributionUnits == top.contributionUnits } == 1 &&
                        (top.contributionUnits != 0 || top.contributionCount > 0)
                    ) {
                        top
                    } else {
                        null
                    }
                }
                MatchHistoryRecord(
                    id = sessionId,
                    timestampMs = timestampMs,
                    roomName = snapshot.roomName,
                    mode = GameMode.SOLO,
                    standings = standings,
                    winnerName = leaderWinner?.name,
                    teamRedName = snapshot.teamRedName,
                    teamBlueName = snapshot.teamBlueName,
                    redScoreUnits = snapshot.teamRedScoreUnits,
                    blueScoreUnits = snapshot.teamBlueScoreUnits,
                    winnerSide = null,
                    mvpName = mvp?.name ?: leaderWinner?.name,
                    mvpContributionUnits = mvp?.contributionUnits ?: (leaderWinner?.contributionUnits ?: 0),
                    targetThreshold = snapshot.targetThreshold,
                    playerCount = snapshot.players.size
                )
            } else {
                val active = snapshot.activeTeams()
                val sortedTeams = active.sortedWith(
                    compareByDescending<TeamSide> { snapshot.teamScoreUnits(it) }
                        .thenBy { it.ordinal }
                )
                val standings = sortedTeams.map { team ->
                    val teamPlayers = snapshot.players.filter { it.team == team }
                    StandingEntry(
                        name = snapshot.teamName(team),
                        scoreUnits = snapshot.teamScoreUnits(team),
                        correctCount = teamPlayers.sumOf { it.correctCount },
                        wrongCount = teamPlayers.sumOf { it.wrongCount },
                        teamId = team.name
                    )
                }
                val winnerTeam = snapshot.winningTeam() ?: snapshot.leadingTeam()
                MatchHistoryRecord(
                    id = sessionId,
                    timestampMs = timestampMs,
                    roomName = snapshot.roomName,
                    mode = GameMode.TEAMS,
                    standings = standings,
                    winnerName = winnerTeam?.let { snapshot.teamName(it) },
                    teamRedName = snapshot.teamRedName,
                    teamBlueName = snapshot.teamBlueName,
                    redScoreUnits = snapshot.teamRedScoreUnits,
                    blueScoreUnits = snapshot.teamBlueScoreUnits,
                    winnerSide = winnerTeam,
                    mvpName = mvp?.name,
                    mvpContributionUnits = mvp?.contributionUnits ?: 0,
                    targetThreshold = snapshot.targetThreshold,
                    playerCount = snapshot.players.size
                )
            }
        }

        fun fromJsonObject(obj: JSONObject): MatchHistoryRecord {
            val parsedMode = obj.optString("mode", GameMode.TEAMS.name)
                .let { raw -> runCatching { GameMode.valueOf(raw) }.getOrDefault(GameMode.TEAMS) }

            val rawWinnerSide = obj.optString("winnerSide", "TIE")
            val winnerSide = runCatching { TeamSide.valueOf(rawWinnerSide) }.getOrNull()

            val redName = obj.optString("teamRedName", TeamSide.RED.defaultArabicName)
            val blueName = obj.optString("teamBlueName", TeamSide.BLUE.defaultArabicName)
            val redUnits = obj.optInt("redScoreUnits", 0)
            val blueUnits = obj.optInt("blueScoreUnits", 0)

            val parsedStandings = buildList {
                val arr = obj.optJSONArray("standings")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val entryObj = arr.optJSONObject(i) ?: continue
                        StandingEntry.fromJsonObject(entryObj)?.let { add(it) }
                    }
                }
            }
            val effectiveStandings = if (parsedStandings.isNotEmpty()) {
                parsedStandings
            } else {
                listOf(
                    StandingEntry(name = redName, scoreUnits = redUnits, teamId = TeamSide.RED.name),
                    StandingEntry(name = blueName, scoreUnits = blueUnits, teamId = TeamSide.BLUE.name)
                ).sortedByDescending { it.scoreUnits }
            }

            val rawWinnerName = obj.optString("winnerName", "").trim().ifBlank { null }
                ?: when (winnerSide) {
                    TeamSide.RED -> redName
                    TeamSide.BLUE -> blueName
                    null -> null
                    else -> winnerSide.defaultArabicName
                }

            val rawMvp = obj.optString("mvpName", "").ifBlank { null }
            return MatchHistoryRecord(
                id = obj.optString("id", ""),
                timestampMs = obj.optLong("timestampMs", 0L),
                roomName = obj.optString("roomName", "مسابقة"),
                mode = parsedMode,
                standings = effectiveStandings,
                winnerName = rawWinnerName,
                teamRedName = redName,
                teamBlueName = blueName,
                redScoreUnits = redUnits,
                blueScoreUnits = blueUnits,
                winnerSide = winnerSide,
                mvpName = rawMvp,
                mvpContributionUnits = obj.optInt("mvpContributionUnits", 0),
                targetThreshold = obj.optInt("targetThreshold", GameConstants.DEFAULT_TARGET_THRESHOLD),
                playerCount = obj.optInt("playerCount", 0)
            )
        }

        fun listToJsonString(records: List<MatchHistoryRecord>): String {
            val arr = JSONArray()
            for (r in records) {
                arr.put(r.toJsonObject())
            }
            return arr.toString()
        }

        fun listFromJsonString(json: String): List<MatchHistoryRecord> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rec = fromJsonObject(obj)
                        if (rec.id.isNotBlank()) add(rec)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
