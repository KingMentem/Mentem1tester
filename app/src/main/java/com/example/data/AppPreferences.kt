package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.BuzzerSoundStyle
import com.example.model.ExpiryLockScope
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.MatchHistoryRecord
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.RelayHostLink
import java.util.UUID

/**
 * Lightweight SharedPreferences wrapper that persists user profile, room defaults,
 * audio/animation toggles, match history archive, and stable player ID across app restarts.
 */
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mentem_vs_prefs", Context.MODE_PRIVATE)

    fun getOrCreatePlayerId(): String {
        val existing = prefs.getString(KEY_PLAYER_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "p_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        prefs.edit().putString(KEY_PLAYER_ID, created).apply()
        return created
    }

    var playerName: String
        get() = prefs.getString(KEY_PLAYER_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PLAYER_NAME, value).apply()

    var roomName: String
        get() = prefs.getString(KEY_ROOM_NAME, "مسابقة الأصدقاء") ?: "مسابقة الأصدقاء"
        set(value) = prefs.edit().putString(KEY_ROOM_NAME, value).apply()

    var gameMode: GameMode
        get() {
            val raw = prefs.getString(KEY_GAME_MODE, GameMode.TEAMS.name)
            return runCatching { GameMode.valueOf(raw ?: GameMode.TEAMS.name) }
                .getOrDefault(GameMode.TEAMS)
        }
        set(value) = prefs.edit().putString(KEY_GAME_MODE, value.name).apply()

    var teamCount: Int
        get() = prefs.getInt(KEY_TEAM_COUNT, GameConstants.MIN_TEAMS)
            .coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
        set(value) = prefs.edit()
            .putInt(KEY_TEAM_COUNT, value.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS))
            .apply()

    var redTeamName: String
        get() = prefs.getString(KEY_RED_TEAM_NAME, TeamSide.RED.defaultArabicName)
            ?: TeamSide.RED.defaultArabicName
        set(value) = prefs.edit().putString(KEY_RED_TEAM_NAME, value).apply()

    var blueTeamName: String
        get() = prefs.getString(KEY_BLUE_TEAM_NAME, TeamSide.BLUE.defaultArabicName)
            ?: TeamSide.BLUE.defaultArabicName
        set(value) = prefs.edit().putString(KEY_BLUE_TEAM_NAME, value).apply()

    fun getTeamName(side: TeamSide): String {
        return when (side) {
            TeamSide.RED -> redTeamName
            TeamSide.BLUE -> blueTeamName
            else -> prefs.getString(teamNameKey(side), side.defaultArabicName)
                ?.takeIf { it.isNotBlank() }
                ?: side.defaultArabicName
        }
    }

    fun setTeamName(side: TeamSide, name: String) {
        val clean = name.trim().ifBlank { side.defaultArabicName }.take(GameConstants.MAX_TEAM_NAME_LEN)
        when (side) {
            TeamSide.RED -> redTeamName = clean
            TeamSide.BLUE -> blueTeamName = clean
            else -> prefs.edit().putString(teamNameKey(side), clean).apply()
        }
    }

    fun getAllTeamNames(): Map<TeamSide, String> =
        TeamSide.entries.associateWith { getTeamName(it) }

    fun saveTeamNames(names: Map<TeamSide, String>) {
        val editor = prefs.edit()
        TeamSide.entries.forEach { side ->
            val candidate = names[side]?.trim()?.takeIf { it.isNotBlank() }
            if (candidate != null) {
                val clean = candidate.take(GameConstants.MAX_TEAM_NAME_LEN)
                when (side) {
                    TeamSide.RED -> editor.putString(KEY_RED_TEAM_NAME, clean)
                    TeamSide.BLUE -> editor.putString(KEY_BLUE_TEAM_NAME, clean)
                    else -> editor.putString(teamNameKey(side), clean)
                }
            }
        }
        editor.apply()
    }

    var soundStyle: BuzzerSoundStyle
        get() {
            val raw = prefs.getString(KEY_SOUND_STYLE, BuzzerSoundStyle.CLASSIC.name)
            return runCatching { BuzzerSoundStyle.valueOf(raw ?: BuzzerSoundStyle.CLASSIC.name) }
                .getOrDefault(BuzzerSoundStyle.CLASSIC)
        }
        set(value) = prefs.edit().putString(KEY_SOUND_STYLE, value.name).apply()

    var noAnimations: Boolean
        get() = prefs.getBoolean(KEY_NO_ANIMATIONS, false)
        set(value) = prefs.edit().putBoolean(KEY_NO_ANIMATIONS, value).apply()

    var cloudBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_CLOUD_BACKUP_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CLOUD_BACKUP_ENABLED, value).apply()

    var refereeAudioEnabled: Boolean
        get() = prefs.getBoolean(KEY_REFEREE_AUDIO_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REFEREE_AUDIO_ENABLED, value).apply()

    var refereeAudioMuted: Boolean
        get() = prefs.getBoolean(KEY_REFEREE_AUDIO_MUTED, false)
        set(value) = prefs.edit().putBoolean(KEY_REFEREE_AUDIO_MUTED, value).apply()

    var lastAiUrl: String
        get() = prefs.getString(KEY_LAST_AI_URL, DEFAULT_AI_URL) ?: DEFAULT_AI_URL
        set(value) = prefs.edit().putString(KEY_LAST_AI_URL, value).apply()

    var answerSec: Int
        get() = prefs.getInt(KEY_ANSWER_SEC, 5).coerceIn(3, 15)
        set(value) = prefs.edit().putInt(KEY_ANSWER_SEC, value).apply()

    var cooldownSec: Int
        get() = prefs.getInt(KEY_COOLDOWN_SEC, 3).coerceIn(1, 10)
        set(value) = prefs.edit().putInt(KEY_COOLDOWN_SEC, value).apply()

    var targetThreshold: Int
        get() = prefs.getInt(KEY_TARGET_THRESHOLD, 10).coerceIn(5, 50)
        set(value) = prefs.edit().putInt(KEY_TARGET_THRESHOLD, value).apply()

    var connectionMode: RoomConnectionMode
        get() {
            val raw = prefs.getString(KEY_CONNECTION_MODE, RoomConnectionMode.ONLINE.name)
            return runCatching { RoomConnectionMode.valueOf(raw ?: RoomConnectionMode.ONLINE.name) }
                .getOrDefault(RoomConnectionMode.ONLINE)
        }
        set(value) = prefs.edit().putString(KEY_CONNECTION_MODE, value.name).apply()

    var relayUrl: String
        get() = prefs.getString(KEY_RELAY_URL, GameConstants.DEFAULT_RELAY_URL)
            ?.takeIf { it.isNotBlank() } ?: GameConstants.DEFAULT_RELAY_URL
        set(value) = prefs.edit()
            .putString(KEY_RELAY_URL, RelayHostLink.normalizeHttpBase(value))
            .apply()

    var expiryLockScope: ExpiryLockScope
        get() {
            val raw = prefs.getString(KEY_EXPIRY_LOCK_SCOPE, ExpiryLockScope.TEAM.name)
            return runCatching { ExpiryLockScope.valueOf(raw ?: ExpiryLockScope.TEAM.name) }
                .getOrDefault(ExpiryLockScope.TEAM)
        }
        set(value) = prefs.edit().putString(KEY_EXPIRY_LOCK_SCOPE, value.name).apply()

    var fairnessEnabled: Boolean
        get() = prefs.getBoolean(KEY_FAIRNESS_ENABLED, GameConstants.FAIRNESS_ENABLED_DEFAULT)
        set(value) = prefs.edit().putBoolean(KEY_FAIRNESS_ENABLED, value).apply()

    var fairnessWindowMs: Long
        get() = prefs.getLong(KEY_FAIRNESS_WINDOW_MS, GameConstants.DEFAULT_FAIRNESS_WINDOW_MS)
            .coerceIn(GameConstants.MIN_FAIRNESS_WINDOW_MS, GameConstants.MAX_FAIRNESS_WINDOW_MS)
        set(value) = prefs.edit()
            .putLong(
                KEY_FAIRNESS_WINDOW_MS,
                value.coerceIn(GameConstants.MIN_FAIRNESS_WINDOW_MS, GameConstants.MAX_FAIRNESS_WINDOW_MS)
            )
            .apply()

    var fairnessTieMs: Long
        get() = prefs.getLong(KEY_FAIRNESS_TIE_MS, GameConstants.DEFAULT_TIE_THRESHOLD_MS)
            .coerceIn(GameConstants.MIN_TIE_THRESHOLD_MS, GameConstants.MAX_TIE_THRESHOLD_MS)
        set(value) = prefs.edit()
            .putLong(
                KEY_FAIRNESS_TIE_MS,
                value.coerceIn(GameConstants.MIN_TIE_THRESHOLD_MS, GameConstants.MAX_TIE_THRESHOLD_MS)
            )
            .apply()

    fun getFairnessConfig(): FairnessConfig = FairnessConfig(
        windowMs = fairnessWindowMs,
        tieMs = fairnessTieMs,
        enabled = fairnessEnabled
    ).normalized()

    fun saveFairnessConfig(config: FairnessConfig) {
        val norm = config.normalized()
        prefs.edit()
            .putBoolean(KEY_FAIRNESS_ENABLED, norm.enabled)
            .putLong(KEY_FAIRNESS_WINDOW_MS, norm.windowMs)
            .putLong(KEY_FAIRNESS_TIE_MS, norm.tieMs)
            .apply()
    }

    fun getMatchHistory(): List<MatchHistoryRecord> {
        val raw = prefs.getString(KEY_MATCH_HISTORY, "") ?: ""
        return MatchHistoryRecord.listFromJsonString(raw)
    }

    fun upsertMatchHistory(record: MatchHistoryRecord): List<MatchHistoryRecord> {
        val current = getMatchHistory().filterNot { it.id == record.id }
        val updated = (listOf(record) + current).take(MAX_HISTORY_ITEMS)
        prefs.edit().putString(KEY_MATCH_HISTORY, MatchHistoryRecord.listToJsonString(updated)).apply()
        return updated
    }

    fun deleteMatchHistory(id: String): List<MatchHistoryRecord> {
        val updated = getMatchHistory().filterNot { it.id == id }
        prefs.edit().putString(KEY_MATCH_HISTORY, MatchHistoryRecord.listToJsonString(updated)).apply()
        return updated
    }

    fun clearMatchHistory(): List<MatchHistoryRecord> {
        prefs.edit().remove(KEY_MATCH_HISTORY).apply()
        return emptyList()
    }

    fun getSavedRunningMatch(): GameStateSnapshot? {
        val raw = prefs.getString(KEY_SAVED_RUNNING_MATCH, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { GameStateSnapshot.fromJsonString(raw) }.getOrNull()
    }

    fun saveRunningMatch(snapshot: GameStateSnapshot) {
        prefs.edit().putString(KEY_SAVED_RUNNING_MATCH, snapshot.toJsonString()).commit()
    }

    fun clearRunningMatch() {
        prefs.edit().remove(KEY_SAVED_RUNNING_MATCH).apply()
    }

    companion object {
        const val DEFAULT_AI_URL = "https://www.google.com/search?udm=50"
        private const val MAX_HISTORY_ITEMS = 40

        private const val KEY_PLAYER_ID = "player_id"
        private const val KEY_PLAYER_NAME = "player_name"
        private const val KEY_ROOM_NAME = "room_name"
        private const val KEY_GAME_MODE = "game_mode"
        private const val KEY_TEAM_COUNT = "team_count"
        private const val KEY_RED_TEAM_NAME = "red_team_name"
        private const val KEY_BLUE_TEAM_NAME = "blue_team_name"
        private const val KEY_SOUND_STYLE = "sound_style"
        private const val KEY_NO_ANIMATIONS = "no_animations"
        private const val KEY_REFEREE_AUDIO_ENABLED = "referee_audio_enabled"
        private const val KEY_REFEREE_AUDIO_MUTED = "referee_audio_muted"
        private const val KEY_LAST_AI_URL = "last_ai_url"
        private const val KEY_ANSWER_SEC = "answer_sec"
        private const val KEY_COOLDOWN_SEC = "cooldown_sec"
        private const val KEY_TARGET_THRESHOLD = "target_threshold"
        private const val KEY_MATCH_HISTORY = "match_history"
        private const val KEY_SAVED_RUNNING_MATCH = "saved_running_match"
        private const val KEY_FAIRNESS_ENABLED = "fairness_enabled"
        private const val KEY_FAIRNESS_WINDOW_MS = "fairness_window_ms"
        private const val KEY_FAIRNESS_TIE_MS = "fairness_tie_ms"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_RELAY_URL = "relay_url"
        private const val KEY_EXPIRY_LOCK_SCOPE = "expiry_lock_scope"
        private const val KEY_CLOUD_BACKUP_ENABLED = "cloud_backup_enabled"

        private fun teamNameKey(side: TeamSide): String = "team_name_${side.name.lowercase()}"
    }
}
