package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredPlayerName: String = "",
    val soundStyle: String = BuzzerSoundStyle.CLASSIC.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedSoundStyle(): BuzzerSoundStyle =
        runCatching { BuzzerSoundStyle.valueOf(soundStyle) }
            .getOrDefault(BuzzerSoundStyle.CLASSIC)

    companion object {
        fun sanitizeDisplayName(raw: String?): String =
            raw?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: "لاعب Mentem"

        fun sanitizePreferredPlayerName(raw: String?): String =
            raw?.trim()?.take(30) ?: ""

        fun toCreateMap(
            userId: String,
            displayName: String?,
            preferredPlayerName: String?,
            soundStyle: BuzzerSoundStyle
        ): Map<String, Any> = hashMapOf(
            "userId" to userId,
            "displayName" to sanitizeDisplayName(displayName),
            "preferredPlayerName" to sanitizePreferredPlayerName(preferredPlayerName),
            "soundStyle" to soundStyle.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun toUpdateMap(
            displayName: String?,
            preferredPlayerName: String?,
            soundStyle: BuzzerSoundStyle
        ): Map<String, Any> = hashMapOf(
            "displayName" to sanitizeDisplayName(displayName),
            "preferredPlayerName" to sanitizePreferredPlayerName(preferredPlayerName),
            "soundStyle" to soundStyle.name,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudMatchRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomName: String = "",
    val mode: String = GameMode.TEAMS.name,
    val winnerName: String = "",
    val mvpName: String = "",
    val playerCount: Int = 0,
    val targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    val topScoreUnits: Int = 0,
    val recapText: String = "",
    val playedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLocalMatchHistoryRecord(): MatchHistoryRecord {
        val parsedMode = runCatching { GameMode.valueOf(mode) }.getOrDefault(GameMode.TEAMS)
        val cleanWinner = winnerName.trim().ifBlank { null }
        val cleanMvp = mvpName.trim().ifBlank { null }
        val summaryStanding = listOf(
            StandingEntry(
                name = cleanWinner ?: cleanMvp ?: roomName.ifBlank { "النتيجة" },
                scoreUnits = topScoreUnits
            )
        )
        return MatchHistoryRecord(
            id = id.ifBlank { "m_$playedAtMs" },
            timestampMs = playedAtMs,
            roomName = roomName.ifBlank { "مسابقة" },
            mode = parsedMode,
            standings = summaryStanding,
            winnerName = cleanWinner,
            mvpName = cleanMvp,
            mvpContributionUnits = topScoreUnits,
            targetThreshold = targetThreshold.coerceIn(1, 100),
            playerCount = playerCount.coerceIn(0, 100),
            cloudRecapText = recapText.ifBlank { null }
        )
    }

    companion object {
        private fun sanitizedFields(
            userId: String,
            record: MatchHistoryRecord
        ): MutableMap<String, Any> {
            val cleanRoom = record.roomName.trim().ifBlank { "مسابقة" }.take(60)
            val cleanMode = if (record.mode == GameMode.SOLO) GameMode.SOLO.name else GameMode.TEAMS.name
            val cleanWinner = (record.effectiveWinnerName() ?: "").trim().take(60)
            val cleanMvp = (record.mvpName ?: "").trim().take(60)
            val cleanPlayers = record.playerCount.coerceIn(0, 100)
            val cleanThreshold = record.targetThreshold.coerceIn(1, 100)
            val rawTopScore = record.effectiveStandings().maxOfOrNull { it.scoreUnits }
                ?: record.mvpContributionUnits
            val cleanTopScore = rawTopScore.coerceIn(-100_000, 100_000)
            val cleanRecap = record.buildRecapText().take(1500)
            val cleanPlayedAt = record.timestampMs.coerceAtLeast(0L)

            return hashMapOf(
                "userId" to userId,
                "roomName" to cleanRoom,
                "mode" to cleanMode,
                "winnerName" to cleanWinner,
                "mvpName" to cleanMvp,
                "playerCount" to cleanPlayers,
                "targetThreshold" to cleanThreshold,
                "topScoreUnits" to cleanTopScore,
                "recapText" to cleanRecap,
                "playedAtMs" to cleanPlayedAt
            )
        }

        fun toCreateMap(userId: String, record: MatchHistoryRecord): Map<String, Any> =
            sanitizedFields(userId, record).apply {
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

        fun toUpdateMap(userId: String, record: MatchHistoryRecord): Map<String, Any> =
            sanitizedFields(userId, record).apply {
                remove("userId")
                put("updatedAt", FieldValue.serverTimestamp())
            }
    }
}
