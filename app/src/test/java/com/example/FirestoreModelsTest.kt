package com.example

import com.example.model.BuzzerSoundStyle
import com.example.model.CloudMatchRecord
import com.example.model.GameMode
import com.example.model.MatchHistoryRecord
import com.example.model.StandingEntry
import com.example.model.TeamSide
import com.example.model.UserProfile
import com.google.firebase.firestore.FieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreModelsTest {

    @Test
    fun `UserProfile create and update maps contain exact rule-validated keys`() {
        val createMap = UserProfile.toCreateMap(
            userId = "uid_123",
            displayName = "   ",
            preferredPlayerName = "أحمد".repeat(20),
            soundStyle = BuzzerSoundStyle.HORN
        )
        assertEquals(
            setOf("userId", "displayName", "preferredPlayerName", "soundStyle", "createdAt", "updatedAt"),
            createMap.keys
        )
        assertFalse(createMap.containsKey("id"))
        assertEquals("uid_123", createMap["userId"])
        assertEquals("لاعب Mentem", createMap["displayName"])
        assertTrue((createMap["preferredPlayerName"] as String).length <= 30)
        assertEquals("HORN", createMap["soundStyle"])
        assertEquals(FieldValue.serverTimestamp(), createMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), createMap["updatedAt"])

        val updateMap = UserProfile.toUpdateMap(
            displayName = "سارة",
            preferredPlayerName = "سارة",
            soundStyle = BuzzerSoundStyle.TURBO
        )
        assertEquals(
            setOf("displayName", "preferredPlayerName", "soundStyle", "updatedAt"),
            updateMap.keys
        )
        assertFalse(updateMap.containsKey("userId"))
        assertFalse(updateMap.containsKey("createdAt"))
    }

    @Test
    fun `CloudMatchRecord clamps fields and converts cleanly to MatchHistoryRecord`() {
        val record = MatchHistoryRecord(
            id = "m_1700000000",
            timestampMs = 1700000000000L,
            roomName = "غرفة".repeat(40),
            mode = GameMode.SOLO,
            standings = listOf(StandingEntry(name = "عمر", scoreUnits = 150000, correctCount = 5)),
            winnerName = "عمر",
            winnerSide = null,
            mvpName = "عمر",
            mvpContributionUnits = 150000,
            targetThreshold = 250,
            playerCount = 200
        )

        val createMap = CloudMatchRecord.toCreateMap("uid_123", record)
        assertEquals(
            setOf(
                "userId", "roomName", "mode", "winnerName", "mvpName",
                "playerCount", "targetThreshold", "topScoreUnits", "recapText",
                "playedAtMs", "createdAt", "updatedAt"
            ),
            createMap.keys
        )
        assertFalse(createMap.containsKey("id"))
        assertEquals(60, (createMap["roomName"] as String).length)
        assertEquals("SOLO", createMap["mode"])
        assertEquals(100, createMap["playerCount"])
        assertEquals(100, createMap["targetThreshold"])
        assertEquals(100_000, createMap["topScoreUnits"])
        assertEquals(FieldValue.serverTimestamp(), createMap["createdAt"])

        val updateMap = CloudMatchRecord.toUpdateMap("uid_123", record)
        assertFalse(updateMap.containsKey("userId"))
        assertFalse(updateMap.containsKey("createdAt"))
        assertFalse(updateMap.containsKey("id"))

        val cloud = CloudMatchRecord(
            id = "m_cloud_1",
            userId = "uid_123",
            roomName = "تحدي الجمعة",
            mode = GameMode.TEAMS.name,
            winnerName = TeamSide.RED.defaultArabicName,
            mvpName = "أحمد",
            playerCount = 6,
            targetThreshold = 10,
            topScoreUnits = 1000,
            recapText = "ملخص خاص من السحابة",
            playedAtMs = 1700000000000L
        )
        val restored = cloud.toLocalMatchHistoryRecord()
        assertEquals("m_cloud_1", restored.id)
        assertEquals("تحدي الجمعة", restored.roomName)
        assertEquals(GameMode.TEAMS, restored.mode)
        assertEquals("ملخص خاص من السحابة", restored.buildRecapText())
    }
}
