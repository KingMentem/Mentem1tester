package com.example.network

import com.example.model.GameConstants
import com.example.model.GameStateSnapshot
import com.example.model.TeamSide
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-room 6-digit secret code generated randomly each time a room is opened and checked
 * on the host for every transport (LAN TCP, LAN WebSocket, and online Relay).
 */
class RoomSecurity(
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    var code: String = generateCode()
        private set

    private class Attempts(var fails: Int = 0, var lockedUntilMs: Long = 0L)

    private val attempts = ConcurrentHashMap<String, Attempts>()

    fun regenerate(): String {
        code = generateCode()
        attempts.clear()
        return code
    }

    /** True if [remote] is currently locked out after too many wrong room codes. */
    fun isLocked(remote: String): Boolean {
        val a = attempts[remote] ?: return false
        return a.lockedUntilMs > nowMs()
    }

    fun lockRemainingSec(remote: String): Int {
        val a = attempts[remote] ?: return 0
        return (((a.lockedUntilMs - nowMs()) + 999L) / 1000L).toInt().coerceAtLeast(0)
    }

    /**
     * Validates [candidate]. Wrong guesses are counted per remote address; after
     * [MAX_FAILS] misses that address is blocked for [LOCK_MS].
     */
    fun check(remote: String, candidate: String?): Boolean {
        if (isLocked(remote)) return false
        val ok = constantTimeEquals(code, candidate?.trim().orEmpty())
        val a = attempts.getOrPut(remote) { Attempts() }
        synchronized(a) {
            if (ok) {
                a.fails = 0
                a.lockedUntilMs = 0L
            } else {
                a.fails++
                if (a.fails >= MAX_FAILS) {
                    a.fails = 0
                    a.lockedUntilMs = nowMs() + LOCK_MS
                }
            }
        }
        return ok
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    companion object {
        const val MAX_FAILS = 5
        const val LOCK_MS = 60_000L

        private val random = SecureRandom()

        fun generateCode(): String {
            val bound = pow10(GameConstants.ROOM_CODE_LENGTH)
            return String.format(Locale.US, "%0${GameConstants.ROOM_CODE_LENGTH}d", random.nextInt(bound))
        }

        private fun pow10(n: Int): Int {
            var v = 1
            repeat(n) { v *= 10 }
            return v
        }
    }
}

private fun teamHexColor(team: TeamSide): String = when (team) {
    TeamSide.RED -> "#FF3B5C"
    TeamSide.BLUE -> "#2B8CFF"
    TeamSide.GREEN -> "#10B981"
    TeamSide.YELLOW -> "#FBBF24"
    TeamSide.PURPLE -> "#A855F7"
    TeamSide.ORANGE -> "#F97316"
}

/** What a phone/browser may learn once it has presented the right room code: room name, mode, and active teams. */
fun buildRoomInfoJson(snap: GameStateSnapshot): String {
    val teams = JSONArray()
    for (team in snap.activeTeams()) {
        teams.put(
            JSONObject()
                .put("id", team.name)
                .put("name", snap.teamName(team))
                .put("count", snap.players.count { it.team == team })
                .put("color", teamHexColor(team))
        )
    }
    return JSONObject()
        .put("type", "ROOM_INFO")
        .put("roomName", snap.roomName)
        .put("mode", snap.mode.name)
        .put("teamCount", snap.teamCount)
        .put("phase", snap.matchPhase.name)
        .put("allowTeamSwitch", snap.allowTeamSwitch)
        .put("teams", teams)
        .toString()
}
