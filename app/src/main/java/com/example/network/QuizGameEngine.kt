package com.example.network

import android.os.SystemClock
import com.example.model.BuzzAttempt
import com.example.model.BuzzerGateMode
import com.example.model.ExpiryLockScope
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameEndReason
import com.example.model.GameMode
import com.example.model.GameResultStatus
import com.example.model.GameStateSnapshot
import com.example.model.MatchPhase
import com.example.model.PlayerInfo
import com.example.model.QuestionCategory
import com.example.model.ResponderOutcome
import com.example.model.ResponderRecord
import com.example.model.ScoreEvent
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.model.TieResolutionAction
import java.util.EnumMap
import kotlin.math.abs

interface TimeProvider {
    fun elapsedRealtime(): Long
    fun nanoTime(): Long
}

object SystemTimeProvider : TimeProvider {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun nanoTime(): Long = System.nanoTime()
}

/**
 * Authoritative deterministic state machine for the quiz buzzer and scoring rules.
 * Supports:
 * - Multi-team mode (2 to 6 teams) and SOLO mode.
 * - Hundredth-point precision (100 units = 1.00 pt) for clean multi-player splits.
 * - Explicit BuzzerGateMode states: OPEN_ALL, LOCKED_ALL, TEAMS_ONLY (+ gateAllowedTeams).
 * - Optional autoLockAfterTurn and wrong-responder round lockout.
 */
class QuizGameEngine(
    initialRoomName: String = "غرفة المسابقة",
    initialRedName: String = "الفريق الأحمر",
    initialBlueName: String = "الفريق الأزرق",
    initialAnswerDurationMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS,
    initialCooldownDurationMs: Long = GameConstants.DEFAULT_COOLDOWN_DURATION_MS,
    initialTargetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    initialMatchPhase: MatchPhase = MatchPhase.IN_MATCH,
    initialMode: GameMode = GameMode.TEAMS,
    initialTeamCount: Int = 2,
    initialTeamNames: Map<TeamSide, String> = emptyMap(),
    initialFairness: FairnessConfig = FairnessConfig(),
    private val timeProvider: TimeProvider = SystemTimeProvider
) {
    private val lock = Any()

    /** Version stamps: every snapshot built gets a strictly larger seq, within one epoch (= one server run). */
    private val epoch: Long = System.currentTimeMillis()
    private var seqCounter: Long = 0L
    private var allowTeamSwitch: Boolean = true
    private val kickedPlayerIds = mutableSetOf<String>()

    private var roomName: String = initialRoomName.trim().ifBlank { "غرفة المسابقة" }
    private var mode: GameMode = initialMode
    private var teamCount: Int = initialTeamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
    private val teamNames: EnumMap<TeamSide, String> = EnumMap(TeamSide::class.java)
    private val teamScoresUnits: EnumMap<TeamSide, Int> = EnumMap(TeamSide::class.java)

    private var answerDurationMs: Long = initialAnswerDurationMs.coerceIn(2_000L, 30_000L)
    private var cooldownDurationMs: Long = initialCooldownDurationMs.coerceIn(1_000L, 15_000L)
    private var targetThreshold: Int = initialTargetThreshold.coerceIn(3, 50)
    private var matchPhase: MatchPhase = initialMatchPhase

    private val players = linkedMapOf<String, PlayerInfo>()
    private var activeResponderId: String? = null
    private var answerEndsAtMs: Long = 0L

    private var lastResponderId: String? = null
    private var gateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL
    private var gateAllowedTeams: Set<TeamSide> = emptySet()
    private var autoLockAfterTurn: Boolean = false
    private var pointMultiplier: Int = 1
    private var blockWrongPlayerForRound: Boolean = false
    private val roundBlockedPlayerIds = mutableSetOf<String>()

    private val eliminatedTeams = mutableSetOf<TeamSide>()
    private val eliminatedPlayerIds = mutableSetOf<String>()
    private var resultStatus: GameResultStatus = GameResultStatus.PLAYING
    private var winnerTeam: TeamSide? = null
    private var winnerPlayerId: String? = null
    private var endReason: GameEndReason = GameEndReason.NONE

    private var firstBuzzAtMs: Long? = null
    private var firstBuzzTouchNs: Long? = null
    private val buzzOrder = mutableListOf<BuzzAttempt>()

    private var fairness: FairnessConfig = initialFairness.normalized()
    private var pendingWindowOpen: Boolean = false
    private var pendingWindowEndsNs: Long = 0L
    private val pendingBuzzes = mutableListOf<PendingBuzz>()
    private val techTie = mutableListOf<String>()

    private val cooldownEndsAtMs = mutableMapOf<String, Long>()

    private var questionNumber: Int = 1
    private var expiryLockScope: ExpiryLockScope = ExpiryLockScope.TEAM
    private var gateOpenedAtNs: Long = Long.MIN_VALUE
    private val responders = mutableListOf<ResponderRecord>()
    private var awaitingJudgeId: String? = null

    private val undoStack = ArrayDeque<UndoEntry>()
    private val recentHistory = ArrayDeque<ScoreEvent>()
    private var nextEventId = 1L

    private data class PendingBuzz(
        val playerId: String,
        val team: TeamSide,
        val correctedTouchNs: Long,
        val arrivalNs: Long
    )

    init {
        for (team in TeamSide.entries) {
            val supplied = when (team) {
                TeamSide.RED -> initialTeamNames[team] ?: initialRedName
                TeamSide.BLUE -> initialTeamNames[team] ?: initialBlueName
                else -> initialTeamNames[team]
            }
            teamNames[team] = cleanTeamName(team, supplied)
            teamScoresUnits[team] = 0
        }
    }

    private data class UndoEntry(
        val prevTeamScoresUnits: Map<TeamSide, Int>,
        val prevPlayers: Map<String, PlayerInfo>,
        val prevEliminatedTeams: Set<TeamSide>,
        val prevEliminatedPlayerIds: Set<String>,
        val prevResultStatus: GameResultStatus,
        val prevWinnerTeam: TeamSide?,
        val prevWinnerPlayerId: String?,
        val prevEndReason: GameEndReason,
        val eventId: Long,
        val restoreTurnState: Boolean = false,
        val prevActiveResponderId: String? = null,
        val prevAnswerRemainingMs: Long = 0L,
        val prevLastResponderId: String? = null,
        val prevBuzzOrder: List<BuzzAttempt> = emptyList(),
        val prevResponders: List<ResponderRecord> = emptyList(),
        val prevAwaitingJudgeId: String? = null,
        val prevGateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL,
        val prevGateAllowedTeams: Set<TeamSide> = emptySet(),
        val prevRoundBlockedPlayerIds: Set<String> = emptySet()
    )

    private fun cleanTeamName(team: TeamSide, raw: String?): String =
        raw?.trim()?.take(GameConstants.MAX_TEAM_NAME_LEN)?.takeIf { it.isNotBlank() }
            ?: team.defaultArabicName

    private fun activeTeamsLocked(): List<TeamSide> =
        if (mode == GameMode.SOLO) emptyList() else TeamSide.activeFor(teamCount)

    private fun teamNameLocked(team: TeamSide): String =
        teamNames[team] ?: team.defaultArabicName

    private fun teamScoreUnitsLocked(team: TeamSide): Int =
        teamScoresUnits[team] ?: 0

    fun configureRoom(
        roomName: String,
        teamNames: Map<TeamSide, String>,
        teamCount: Int = this.teamCount,
        mode: GameMode = this.mode,
        answerDurationMs: Long = this.answerDurationMs,
        cooldownDurationMs: Long = this.cooldownDurationMs,
        targetThreshold: Int = this.targetThreshold
    ) {
        synchronized(lock) {
            this.roomName = roomName.trim().ifBlank { "غرفة المسابقة" }
            for ((team, rawName) in teamNames) {
                this.teamNames[team] = cleanTeamName(team, rawName)
            }
            this.answerDurationMs = answerDurationMs.coerceIn(2_000L, 30_000L)
            this.cooldownDurationMs = cooldownDurationMs.coerceIn(1_000L, 15_000L)
            this.targetThreshold = targetThreshold.coerceIn(3, 50)

            if (matchPhase == MatchPhase.LOBBY) {
                applyModeAndTeamCountLocked(mode, teamCount)
            }
            evaluateResultLocked()
        }
    }

    /** Compatibility 2-team overload (used by existing tests and practice mode). */
    fun configureRoom(
        roomName: String,
        redName: String,
        blueName: String,
        answerDurationMs: Long = this.answerDurationMs,
        cooldownDurationMs: Long = this.cooldownDurationMs,
        targetThreshold: Int = this.targetThreshold
    ) {
        configureRoom(
            roomName = roomName,
            teamNames = mapOf(TeamSide.RED to redName, TeamSide.BLUE to blueName),
            teamCount = 2,
            mode = GameMode.TEAMS,
            answerDurationMs = answerDurationMs,
            cooldownDurationMs = cooldownDurationMs,
            targetThreshold = targetThreshold
        )
    }

    /** Changes game mode and/or team count; allowed only in LOBBY. */
    fun setLobbyModeAndTeamCount(
        mode: GameMode,
        teamCount: Int
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (matchPhase != MatchPhase.LOBBY) {
                return false to buildSnapshotLocked(now)
            }
            applyModeAndTeamCountLocked(mode, teamCount)
            evaluateResultLocked()
            return true to buildSnapshotLocked(now)
        }
    }

    fun updateTeamNames(names: Map<TeamSide, String>): GameStateSnapshot {
        synchronized(lock) {
            for ((team, raw) in names) {
                teamNames[team] = cleanTeamName(team, raw)
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    private fun applyModeAndTeamCountLocked(newMode: GameMode, newTeamCount: Int) {
        val coercedCount = newTeamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
        this.mode = newMode
        this.teamCount = coercedCount

        if (newMode == GameMode.SOLO) {
            for ((id, p) in players) {
                if (p.team != TeamSide.RED) {
                    players[id] = p.copy(team = TeamSide.RED)
                }
            }
            gateAllowedTeams = emptySet()
            if (gateMode == BuzzerGateMode.TEAMS_ONLY) {
                gateMode = BuzzerGateMode.OPEN_ALL
            }
        } else {
            val active = TeamSide.activeFor(coercedCount)
            val activeSet = active.toSet()
            var rrIndex = 0
            for ((id, p) in players) {
                if (p.team !in activeSet) {
                    val assigned = active[rrIndex % active.size]
                    rrIndex++
                    players[id] = p.copy(team = assigned)
                }
            }
            if (gateMode == BuzzerGateMode.TEAMS_ONLY) {
                gateAllowedTeams = gateAllowedTeams.intersect(activeSet)
                if (gateAllowedTeams.isEmpty()) {
                    gateMode = BuzzerGateMode.OPEN_ALL
                }
            }
        }
    }

    /** Updates answer time, cooldown time, and winning target threshold live mid-match. */
    fun updateMatchRules(
        answerDurationMs: Long = this.answerDurationMs,
        cooldownDurationMs: Long = this.cooldownDurationMs,
        targetThreshold: Int = this.targetThreshold
    ): GameStateSnapshot {
        synchronized(lock) {
            this.answerDurationMs = answerDurationMs.coerceIn(2_000L, 30_000L)
            this.cooldownDurationMs = cooldownDurationMs.coerceIn(1_000L, 15_000L)
            this.targetThreshold = targetThreshold.coerceIn(3, 50)
            evaluateResultLocked()
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun setFairnessConfig(
        windowMs: Long = fairness.windowMs,
        tieMs: Long = fairness.tieMs,
        enabled: Boolean = fairness.enabled
    ): GameStateSnapshot {
        synchronized(lock) {
            val nowMs = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            fairness = FairnessConfig(windowMs = windowMs, tieMs = tieMs, enabled = enabled).normalized()
            if (!fairness.enabled && pendingWindowOpen) {
                resolvePendingWindowLocked(nowMs)
            } else {
                advanceTimersLocked(nowMs, nowNs)
            }
            return buildSnapshotLocked(nowMs)
        }
    }

    fun resolveTie(action: TieResolutionAction, playerId: String? = null): GameStateSnapshot {
        synchronized(lock) {
            val nowMs = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            if (techTie.isEmpty()) return buildSnapshotLocked(nowMs)
            when (action) {
                TieResolutionAction.PICK_PLAYER -> {
                    val chosen = playerId?.takeIf { it in techTie && players.containsKey(it) }
                        ?: return buildSnapshotLocked(nowMs)
                    techTie.clear()
                    pendingWindowOpen = false
                    pendingBuzzes.clear()
                    activeResponderId = chosen
                    lastResponderId = chosen
                    answerEndsAtMs = nowMs + answerDurationMs
                    players[chosen]?.let { recordActiveResponderLocked(it, nowMs) }
                }
                TieResolutionAction.REOPEN -> {
                    techTie.clear()
                    pendingWindowOpen = false
                    pendingBuzzes.clear()
                    activeResponderId = null
                    answerEndsAtMs = 0L
                    firstBuzzAtMs = null
                    firstBuzzTouchNs = null
                    buzzOrder.clear()
                    gateOpenedAtNs = nowNs
                }
            }
            return buildSnapshotLocked(nowMs)
        }
    }

    fun canAcceptPlayer(playerId: String): Boolean = synchronized(lock) {
        players.containsKey(playerId) || players.size < GameConstants.MAX_PLAYERS
    }

    /** Picks the smallest active team in TEAMS mode, or nominal RED in SOLO mode. */
    fun pickTeamForNewPlayer(): TeamSide = synchronized(lock) {
        if (mode == GameMode.SOLO) return TeamSide.RED
        val active = activeTeamsLocked()
        return active.minByOrNull { team -> players.values.count { it.team == team } } ?: TeamSide.RED
    }

    fun registerOrReconnectPlayer(
        playerId: String,
        name: String,
        team: TeamSide,
        isManual: Boolean = false
    ): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val cleanName = name.trim().take(GameConstants.MAX_PLAYER_NAME_LEN).ifBlank { "لاعب" }
            val existing = players[playerId]
            if (existing == null && players.size >= GameConstants.MAX_PLAYERS) {
                return buildSnapshotLocked(now)
            }
            val active = activeTeamsLocked()
            val sanitizedTeam = when {
                mode == GameMode.SOLO -> TeamSide.RED
                team in active -> team
                else -> active.first()
            }
            players[playerId] = if (existing != null) {
                // IMPORTANT: a reconnecting non-manual player keeps the team the referee (or they) last chose.
                val keptTeam = when {
                    mode == GameMode.SOLO -> TeamSide.RED
                    isManual -> sanitizedTeam
                    existing.team in active -> existing.team
                    else -> sanitizedTeam
                }
                existing.copy(
                    name = cleanName,
                    team = keptTeam,
                    isConnected = true,
                    isManual = isManual
                )
            } else {
                PlayerInfo(
                    id = playerId,
                    name = cleanName,
                    team = sanitizedTeam,
                    isConnected = true,
                    isManual = isManual
                )
            }
            evaluateResultLocked()
            return buildSnapshotLocked(now)
        }
    }

    fun setPlayerConnected(playerId: String, connected: Boolean): GameStateSnapshot {
        synchronized(lock) {
            players[playerId]?.let { existing ->
                players[playerId] = existing.copy(isConnected = connected)
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun movePlayerTeam(playerId: String, newTeam: TeamSide): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO) return buildSnapshotLocked(now)
            if (newTeam !in activeTeamsLocked()) return buildSnapshotLocked(now)
            players[playerId]?.let { existing ->
                players[playerId] = existing.copy(team = newTeam)
            }
            return buildSnapshotLocked(now)
        }
    }

    /** Player-initiated team change. Allowed only in the lobby, in TEAMS mode, and when allowed by referee. */
    fun selfSwitchTeam(playerId: String, newTeam: TeamSide): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO || matchPhase != MatchPhase.LOBBY || !allowTeamSwitch) {
                return false to buildSnapshotLocked(now)
            }
            if (newTeam !in activeTeamsLocked()) {
                return false to buildSnapshotLocked(now)
            }
            val existing = players[playerId] ?: return false to buildSnapshotLocked(now)
            if (existing.team != newTeam) {
                players[playerId] = existing.copy(team = newTeam)
            }
            return true to buildSnapshotLocked(now)
        }
    }

    fun setAllowTeamSwitch(enabled: Boolean): GameStateSnapshot {
        synchronized(lock) {
            allowTeamSwitch = enabled
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Removes the player AND blocks that player id from rejoining until the room is restarted. */
    fun kickPlayer(playerId: String): GameStateSnapshot {
        synchronized(lock) {
            kickedPlayerIds.add(playerId)
        }
        return removePlayer(playerId)
    }

    fun isKicked(playerId: String): Boolean = synchronized(lock) { kickedPlayerIds.contains(playerId) }

    fun clearKicked() {
        synchronized(lock) { kickedPlayerIds.clear() }
    }

    /**
     * Atomically swaps two players between any two different active teams.
     */
    fun swapPlayersTeams(playerAId: String, playerBId: String): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO || playerAId == playerBId) return false to buildSnapshotLocked(now)
            val playerA = players[playerAId] ?: return false to buildSnapshotLocked(now)
            val playerB = players[playerBId] ?: return false to buildSnapshotLocked(now)
            if (playerA.team == playerB.team) return false to buildSnapshotLocked(now)

            val teamA = playerA.team
            val teamB = playerB.team
            players[playerAId] = playerA.copy(team = teamB)
            players[playerBId] = playerB.copy(team = teamA)
            return true to buildSnapshotLocked(now)
        }
    }

    /**
     * Randomly shuffles all current players and distributes them round-robin across active teams.
     * Supports uneven total counts cleanly (sizes differ by at most 1).
     */
    fun shuffleBalanceTeams(): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO) return buildSnapshotLocked(now)
            val active = activeTeamsLocked()
            if (active.isEmpty()) return buildSnapshotLocked(now)
            val all = players.values.toList().shuffled()
            all.forEachIndexed { idx, p ->
                val targetTeam = active[idx % active.size]
                players[p.id] = p.copy(team = targetTeam)
            }
            return buildSnapshotLocked(now)
        }
    }

    fun startMatch(): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            matchPhase = MatchPhase.IN_MATCH
            questionNumber = 1
            pointMultiplier = 1
            gateMode = BuzzerGateMode.OPEN_ALL
            gateAllowedTeams = emptySet()
            activeResponderId = null
            answerEndsAtMs = 0L
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            pendingWindowOpen = false
            pendingBuzzes.clear()
            techTie.clear()
            buzzOrder.clear()
            cooldownEndsAtMs.clear()
            roundBlockedPlayerIds.clear()
            responders.clear()
            awaitingJudgeId = null
            gateOpenedAtNs = nowNs
            return buildSnapshotLocked(now)
        }
    }

    fun returnToLobby(): GameStateSnapshot {
        synchronized(lock) {
            matchPhase = MatchPhase.LOBBY
            activeResponderId = null
            answerEndsAtMs = 0L
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            pendingWindowOpen = false
            pendingBuzzes.clear()
            techTie.clear()
            buzzOrder.clear()
            cooldownEndsAtMs.clear()
            roundBlockedPlayerIds.clear()
            responders.clear()
            awaitingJudgeId = null
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun removePlayer(playerId: String): GameStateSnapshot {
        synchronized(lock) {
            players.remove(playerId)
            eliminatedPlayerIds.remove(playerId)
            cooldownEndsAtMs.remove(playerId)
            roundBlockedPlayerIds.remove(playerId)
            buzzOrder.removeAll { it.playerId == playerId }
            pendingBuzzes.removeAll { it.playerId == playerId }
            responders.removeAll { it.playerId == playerId }
            if (awaitingJudgeId == playerId) {
                awaitingJudgeId = responders.firstOrNull { it.outcome == ResponderOutcome.EXPIRED_UNJUDGED }?.playerId
            }
            if (pendingWindowOpen && pendingBuzzes.isEmpty()) {
                pendingWindowOpen = false
            }
            if (techTie.removeAll { it == playerId } && techTie.size <= 1) {
                techTie.clear()
            }
            if (activeResponderId == playerId) {
                activeResponderId = null
                answerEndsAtMs = 0L
            }
            if (lastResponderId == playerId) {
                lastResponderId = null
            }
            evaluateResultLocked()
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    private fun isPlayerEliminatedLocked(playerId: String): Boolean {
        val player = players[playerId] ?: return false
        return if (mode == GameMode.SOLO) {
            eliminatedPlayerIds.contains(playerId)
        } else {
            eliminatedTeams.contains(player.team)
        }
    }

    private fun isPlayerExpiryLockedLocked(playerId: String): Boolean {
        val expired = responders.filter { it.outcome == ResponderOutcome.EXPIRED_UNJUDGED }
        if (expired.isEmpty()) return false
        val player = players[playerId] ?: return false
        return if (mode == GameMode.SOLO || expiryLockScope == ExpiryLockScope.PLAYER) {
            expired.any { it.playerId == playerId }
        } else {
            expired.any { it.team == player.team }
        }
    }

    private fun recordActiveResponderLocked(player: PlayerInfo, buzzTimeMs: Long) {
        responders.removeAll { it.outcome == ResponderOutcome.ACTIVE }
        if (responders.size < GameConstants.MAX_RESPONDERS_PER_QUESTION) {
            responders.add(
                ResponderRecord(
                    playerId = player.id,
                    playerName = player.name,
                    team = player.team,
                    outcome = ResponderOutcome.ACTIVE,
                    buzzedAtMs = buzzTimeMs,
                    endedAtMs = 0L
                )
            )
        }
    }

    fun sanitizeTouchTimestampNs(
        arrivalNs: Long,
        tTouchHostNs: Long?,
        sessionRttNs: Long?
    ): Long {
        if (tTouchHostNs == null) {
            return arrivalNs
        }
        val minLatencyNs = if (sessionRttNs != null && sessionRttNs >= 0L) {
            maxOf(0L, sessionRttNs / 2L - 5_000_000L)
        } else {
            0L
        }
        val maxLatencyNs = GameConstants.MAX_PLAUSIBLE_LATENCY_MS * 1_000_000L
        val claimedLatencyNs = arrivalNs - tTouchHostNs
        val clampedLatencyNs = claimedLatencyNs.coerceIn(minLatencyNs, maxLatencyNs)
        return arrivalNs - clampedLatencyNs
    }

    /**
     * Attempts to buzz in for [playerId] using optional clock-corrected [tTouchHostNs]
     * and session RTT [sessionRttNs] for anti-cheat plausibility clamping.
     * Also logs reaction race order in [buzzOrder] if another player beat them in the same turn.
     */
    fun buzz(
        playerId: String,
        tTouchHostNs: Long? = null,
        sessionRttNs: Long? = null,
        arrivalNsOverride: Long? = null
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val arrivalNs = arrivalNsOverride ?: timeProvider.nanoTime()
            advanceTimersLocked(now, arrivalNs)

            if (matchPhase != MatchPhase.IN_MATCH || resultStatus.isGameOver || techTie.isNotEmpty()) {
                return false to buildSnapshotLocked(now)
            }

            val player = players[playerId] ?: return false to buildSnapshotLocked(now)

            if (isPlayerEliminatedLocked(playerId) ||
                roundBlockedPlayerIds.contains(playerId) ||
                isPlayerExpiryLockedLocked(playerId)
            ) {
                return false to buildSnapshotLocked(now)
            }

            val gateAllowed = if (mode == GameMode.SOLO) {
                gateMode != BuzzerGateMode.LOCKED_ALL
            } else {
                gateMode.allowsTeam(player.team, gateAllowedTeams)
            }
            if (!gateAllowed) {
                return false to buildSnapshotLocked(now)
            }

            val correctedTouchNs = sanitizeTouchTimestampNs(arrivalNs, tTouchHostNs, sessionRttNs)
            if (gateOpenedAtNs != Long.MIN_VALUE && correctedTouchNs < gateOpenedAtNs) {
                return false to buildSnapshotLocked(now)
            }

            // Locked if someone else is currently answering -> record reaction delta!
            if (activeResponderId != null) {
                if (activeResponderId != playerId && buzzOrder.none { it.playerId == playerId } && buzzOrder.size < 8) {
                    val baseNs = firstBuzzTouchNs ?: ((firstBuzzAtMs ?: now) * 1_000_000L)
                    val deltaNs = (correctedTouchNs - baseNs).coerceAtLeast(1_000_000L)
                    val deltaMicros = deltaNs / 1_000L
                    val deltaMs = (deltaNs / 1_000_000L).coerceAtLeast(1L)
                    buzzOrder.add(
                        BuzzAttempt(
                            playerId = player.id,
                            playerName = player.name,
                            team = player.team,
                            deltaMs = deltaMs,
                            deltaMicros = deltaMicros
                        )
                    )
                }
                return false to buildSnapshotLocked(now)
            }

            // Locked if THIS player is still in their cooldown
            val cdEnd = cooldownEndsAtMs[playerId] ?: 0L
            if (cdEnd > now) {
                return false to buildSnapshotLocked(now)
            }

            if (!fairness.enabled) {
                // Immediate mode (fairness off): first arrival wins right away
                activeResponderId = playerId
                lastResponderId = playerId
                answerEndsAtMs = now + answerDurationMs
                firstBuzzAtMs = now
                firstBuzzTouchNs = correctedTouchNs
                buzzOrder.clear()
                buzzOrder.add(
                    BuzzAttempt(
                        playerId = player.id,
                        playerName = player.name,
                        team = player.team,
                        deltaMs = 0L,
                        deltaMicros = 0L
                    )
                )
                recordActiveResponderLocked(player, now)
                return true to buildSnapshotLocked(now)
            }

            // Fair decision window mode: open window on first eligible BUZZ and collect contenders
            if (!pendingWindowOpen) {
                pendingWindowOpen = true
                pendingWindowEndsNs = arrivalNs + fairness.windowMs * 1_000_000L
                pendingBuzzes.clear()
                pendingBuzzes.add(
                    PendingBuzz(
                        playerId = player.id,
                        team = player.team,
                        correctedTouchNs = correctedTouchNs,
                        arrivalNs = arrivalNs
                    )
                )
            } else {
                val existingIdx = pendingBuzzes.indexOfFirst { it.playerId == playerId }
                if (existingIdx < 0) {
                    pendingBuzzes.add(
                        PendingBuzz(
                            playerId = player.id,
                            team = player.team,
                            correctedTouchNs = correctedTouchNs,
                            arrivalNs = arrivalNs
                        )
                    )
                } else if (correctedTouchNs < pendingBuzzes[existingIdx].correctedTouchNs) {
                    pendingBuzzes[existingIdx] = PendingBuzz(
                        playerId = player.id,
                        team = player.team,
                        correctedTouchNs = correctedTouchNs,
                        arrivalNs = arrivalNs
                    )
                }
            }
            return true to buildSnapshotLocked(now)
        }
    }

    fun isPendingWindowOpen(): Boolean = synchronized(lock) { pendingWindowOpen }

    fun pendingWindowRemainingMs(): Long = synchronized(lock) {
        if (!pendingWindowOpen) return@synchronized 0L
        val remNs = (pendingWindowEndsNs - timeProvider.nanoTime()).coerceAtLeast(0L)
        if (remNs == 0L) 0L else (remNs + 999_999L) / 1_000_000L
    }

    fun tick(): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            val transitioned = advanceTimersLocked(now, nowNs)
            return transitioned to buildSnapshotLocked(now)
        }
    }

    fun hasActiveTimers(): Boolean {
        synchronized(lock) {
            return pendingWindowOpen || activeResponderId != null || cooldownEndsAtMs.isNotEmpty()
        }
    }

    private fun resolvePendingWindowLocked(nowMs: Long) {
        pendingWindowOpen = false
        val snapshotPending = pendingBuzzes.toList()
        pendingBuzzes.clear()
        if (snapshotPending.isEmpty()) return

        val sorted = snapshotPending.sortedWith(
            compareBy<PendingBuzz> { it.correctedTouchNs }
                .thenBy { it.arrivalNs }
        )
        val best = sorted.first()
        firstBuzzTouchNs = best.correctedTouchNs
        firstBuzzAtMs = best.arrivalNs / 1_000_000L

        buzzOrder.clear()
        for (attempt in sorted.take(8)) {
            val player = players[attempt.playerId] ?: continue
            val deltaNs = (attempt.correctedTouchNs - best.correctedTouchNs).coerceAtLeast(0L)
            val deltaMicros = deltaNs / 1_000L
            val deltaMs = deltaNs / 1_000_000L
            buzzOrder.add(
                BuzzAttempt(
                    playerId = player.id,
                    playerName = player.name,
                    team = player.team,
                    deltaMs = deltaMs,
                    deltaMicros = deltaMicros
                )
            )
        }

        val tieThresholdNs = fairness.tieMs * 1_000_000L
        val nearBest = sorted.filter { (it.correctedTouchNs - best.correctedTouchNs) <= tieThresholdNs }
        val isTie = when {
            nearBest.size <= 1 -> false
            mode == GameMode.SOLO -> true
            else -> nearBest.map { it.team }.distinct().size > 1
        }

        if (isTie) {
            activeResponderId = null
            answerEndsAtMs = 0L
            techTie.clear()
            techTie.addAll(nearBest.map { it.playerId })
        } else {
            techTie.clear()
            activeResponderId = best.playerId
            lastResponderId = best.playerId
            answerEndsAtMs = nowMs + answerDurationMs
            players[best.playerId]?.let { recordActiveResponderLocked(it, nowMs) }
        }
    }

    private fun advanceTimersLocked(
        now: Long,
        nowNs: Long = timeProvider.nanoTime()
    ): Boolean {
        var transitioned = false
        if (pendingWindowOpen && (!fairness.enabled || nowNs >= pendingWindowEndsNs)) {
            resolvePendingWindowLocked(now)
            transitioned = true
        }

        val cdIterator = cooldownEndsAtMs.entries.iterator()
        while (cdIterator.hasNext()) {
            if (cdIterator.next().value <= now) {
                cdIterator.remove()
                transitioned = true
            }
        }

        val responder = activeResponderId
        if (responder != null && now >= answerEndsAtMs) {
            val idx = responders.indexOfLast { it.playerId == responder && it.outcome == ResponderOutcome.ACTIVE }
            if (idx >= 0) {
                responders[idx] = responders[idx].copy(
                    outcome = ResponderOutcome.EXPIRED_UNJUDGED,
                    endedAtMs = now
                )
            } else {
                players[responder]?.let { p ->
                    if (responders.size < GameConstants.MAX_RESPONDERS_PER_QUESTION) {
                        responders.add(
                            ResponderRecord(
                                playerId = p.id,
                                playerName = p.name,
                                team = p.team,
                                outcome = ResponderOutcome.EXPIRED_UNJUDGED,
                                buzzedAtMs = firstBuzzAtMs ?: now,
                                endedAtMs = now
                            )
                        )
                    }
                }
            }
            if (awaitingJudgeId == null) {
                awaitingJudgeId = responder
            }
            activeResponderId = null
            answerEndsAtMs = 0L
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            buzzOrder.clear()
            gateOpenedAtNs = nowNs
            transitioned = true
        }
        return transitioned
    }

    /** Opens buzzers for everyone (clears responder, cooldowns, round locks, gate lock, and buzz order). */
    fun resetBuzzers(): GameStateSnapshot = setGateMode(BuzzerGateMode.OPEN_ALL)

    /** 1-tap Referee action to start a fresh question (reopens all buzzers, advances counter & clears round responders). */
    fun nextQuestion(): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            val prevQ = questionNumber
            questionNumber = (questionNumber + 1).coerceAtLeast(1)
            pointMultiplier = when {
                QuestionCategory.isFinalRound(questionNumber) -> 2
                QuestionCategory.isFinalRound(prevQ) && pointMultiplier == 2 -> 1
                else -> pointMultiplier
            }
            responders.clear()
            awaitingJudgeId = null
            gateOpenedAtNs = nowNs
            return applyGateOpenAllLocked(now)
        }
    }

    fun setQuestionNumber(number: Int): GameStateSnapshot {
        synchronized(lock) {
            questionNumber = number.coerceAtLeast(1)
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun setExpiryLockScope(scope: ExpiryLockScope): GameStateSnapshot {
        synchronized(lock) {
            expiryLockScope = scope
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Dismisses an accidental buzz without affecting score, cooldown, or round locks. Undoable. */
    fun dismissBuzz(): Pair<String?, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val nowNs = timeProvider.nanoTime()
            val dismissedId = activeResponderId
            if (dismissedId == null) {
                pendingWindowOpen = false
                pendingBuzzes.clear()
                return null to buildSnapshotLocked(now)
            }
            pushUndoSnapshotLocked(eventId = -1L, restoreTurnState = true, now = now)
            activeResponderId = null
            answerEndsAtMs = 0L
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            buzzOrder.clear()
            pendingWindowOpen = false
            pendingBuzzes.clear()
            techTie.clear()
            responders.removeAll { it.playerId == dismissedId && it.outcome == ResponderOutcome.ACTIVE }
            gateOpenedAtNs = nowNs
            return dismissedId to buildSnapshotLocked(now)
        }
    }

    /**
     * Judges a specific responder (active or EXPIRED_UNJUDGED) as CORRECT, WRONG, or IGNORED.
     * Undoable. Calling IGNORED on a timed-out player frees their lock without interrupting an active stealer.
     */
    fun judgeResponder(
        playerId: String,
        outcome: ResponderOutcome,
        customDeltaUnits: Int? = null
    ): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val player = players[playerId] ?: return buildSnapshotLocked(now)
            if (outcome != ResponderOutcome.CORRECT &&
                outcome != ResponderOutcome.WRONG &&
                outcome != ResponderOutcome.IGNORED
            ) {
                return buildSnapshotLocked(now)
            }

            val deltaUnits = when (outcome) {
                ResponderOutcome.CORRECT -> customDeltaUnits ?: (ScoreMath.SCALE * pointMultiplier)
                ResponderOutcome.WRONG -> customDeltaUnits ?: -(ScoreMath.SCALE * pointMultiplier)
                ResponderOutcome.IGNORED -> 0
                else -> 0
            }
            val eventId = if (deltaUnits != 0) nextEventId++ else -1L
            pushUndoSnapshotLocked(eventId = eventId, restoreTurnState = true, now = now)

            val idx = responders.indexOfLast {
                it.playerId == playerId &&
                    (it.outcome == ResponderOutcome.EXPIRED_UNJUDGED || it.outcome == ResponderOutcome.ACTIVE)
            }.let { found ->
                if (found >= 0) found else responders.indexOfLast { it.playerId == playerId }
            }
            if (idx >= 0) {
                val cur = responders[idx]
                responders[idx] = cur.copy(
                    outcome = outcome,
                    endedAtMs = if (cur.endedAtMs == 0L) now else cur.endedAtMs
                )
            } else if (responders.size < GameConstants.MAX_RESPONDERS_PER_QUESTION) {
                responders.add(
                    ResponderRecord(
                        playerId = player.id,
                        playerName = player.name,
                        team = player.team,
                        outcome = outcome,
                        buzzedAtMs = now,
                        endedAtMs = now
                    )
                )
            }

            if (outcome == ResponderOutcome.CORRECT || outcome == ResponderOutcome.WRONG) {
                if (mode == GameMode.TEAMS) {
                    addTeamUnitsLocked(player.team, deltaUnits)
                }
                players[playerId] = player.copy(
                    contributionUnits = player.contributionUnits + deltaUnits,
                    contributionCount = player.contributionCount + 1,
                    correctCount = player.correctCount + if (deltaUnits > 0) 1 else 0,
                    wrongCount = player.wrongCount + if (deltaUnits < 0) 1 else 0
                )
                if (outcome == ResponderOutcome.WRONG && blockWrongPlayerForRound) {
                    roundBlockedPlayerIds.add(playerId)
                }
                if (activeResponderId == playerId) {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                    firstBuzzAtMs = null
                    firstBuzzTouchNs = null
                    buzzOrder.clear()
                    if (autoLockAfterTurn) {
                        gateMode = BuzzerGateMode.LOCKED_ALL
                        gateAllowedTeams = emptySet()
                    }
                } else if (autoLockAfterTurn && outcome == ResponderOutcome.CORRECT && activeResponderId == null) {
                    gateMode = BuzzerGateMode.LOCKED_ALL
                    gateAllowedTeams = emptySet()
                }
                if (deltaUnits != 0) {
                    recentHistory.addFirst(
                        ScoreEvent(
                            id = eventId,
                            targetLabel = player.name,
                            deltaUnits = deltaUnits,
                            team = player.team,
                            playerId = playerId
                        )
                    )
                    if (recentHistory.size > 10) recentHistory.removeLast()
                }
                evaluateResultLocked()
            } else {
                // IGNORED: clear expiry lock without interrupting an active stealer
                if (activeResponderId == playerId) {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                    firstBuzzAtMs = null
                    firstBuzzTouchNs = null
                    buzzOrder.clear()
                }
            }

            awaitingJudgeId = responders.firstOrNull {
                it.outcome == ResponderOutcome.EXPIRED_UNJUDGED
            }?.playerId

            return buildSnapshotLocked(now)
        }
    }

    /** Immediately ends the current responder's turn without waiting for timer expiration. */
    fun cancelActiveTurn(): GameStateSnapshot {
        synchronized(lock) {
            activeResponderId = null
            answerEndsAtMs = 0L
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Sets question point multiplier (1x, 2x, 3x). */
    fun setPointMultiplier(multiplier: Int): GameStateSnapshot {
        synchronized(lock) {
            pointMultiplier = multiplier.coerceIn(1, 3)
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Enables or disables locking out a wrong responder until the next question. */
    fun setBlockWrongPlayerForRound(enabled: Boolean): GameStateSnapshot {
        synchronized(lock) {
            blockWrongPlayerForRound = enabled
            if (!enabled) {
                roundBlockedPlayerIds.clear()
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Sets buzzer gate: OPEN_ALL, LOCKED_ALL, or TEAMS_ONLY with [allowedTeams]. */
    fun setGateMode(
        mode: BuzzerGateMode,
        allowedTeams: Set<TeamSide> = emptySet()
    ): GameStateSnapshot {
        synchronized(lock) {
            val activeSet = activeTeamsLocked().toSet()
            val sanitizedAllowed = if (this.mode == GameMode.SOLO) {
                emptySet()
            } else {
                allowedTeams.intersect(activeSet)
            }
            gateMode = if (this.mode == GameMode.SOLO && mode == BuzzerGateMode.TEAMS_ONLY) {
                BuzzerGateMode.OPEN_ALL
            } else {
                mode
            }
            gateAllowedTeams = if (gateMode == BuzzerGateMode.TEAMS_ONLY) sanitizedAllowed else emptySet()
            cooldownEndsAtMs.clear()
            when (gateMode) {
                BuzzerGateMode.OPEN_ALL -> {
                    gateOpenedAtNs = timeProvider.nanoTime()
                    return applyGateOpenAllLocked(timeProvider.elapsedRealtime())
                }
                BuzzerGateMode.LOCKED_ALL -> {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                    pendingWindowOpen = false
                    pendingBuzzes.clear()
                    techTie.clear()
                }
                BuzzerGateMode.TEAMS_ONLY -> {
                    gateOpenedAtNs = timeProvider.nanoTime()
                    if (pendingWindowOpen) {
                        pendingBuzzes.removeAll { !gateMode.allowsTeam(it.team, gateAllowedTeams) }
                        if (pendingBuzzes.isEmpty()) pendingWindowOpen = false
                    }
                    if (techTie.isNotEmpty()) {
                        techTie.removeAll { pid ->
                            val t = players[pid]?.team
                            t == null || !gateMode.allowsTeam(t, gateAllowedTeams)
                        }
                        if (techTie.size <= 1) techTie.clear()
                    }
                    val activeTeam = activeResponderId?.let { players[it]?.team }
                    if (activeTeam == null || !gateMode.allowsTeam(activeTeam, gateAllowedTeams)) {
                        activeResponderId = null
                        answerEndsAtMs = 0L
                        firstBuzzAtMs = null
                        firstBuzzTouchNs = null
                        buzzOrder.clear()
                    }
                }
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    private fun applyGateOpenAllLocked(now: Long): GameStateSnapshot {
        gateMode = BuzzerGateMode.OPEN_ALL
        gateAllowedTeams = emptySet()
        cooldownEndsAtMs.clear()
        activeResponderId = null
        answerEndsAtMs = 0L
        firstBuzzAtMs = null
        firstBuzzTouchNs = null
        pendingWindowOpen = false
        pendingBuzzes.clear()
        techTie.clear()
        buzzOrder.clear()
        roundBlockedPlayerIds.clear()
        return buildSnapshotLocked(now)
    }

    fun setAutoLockAfterTurn(enabled: Boolean): GameStateSnapshot {
        synchronized(lock) {
            autoLockAfterTurn = enabled
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Locks out [wrongTeam] and opens exclusively for all remaining active (non-eliminated) teams. */
    fun lockOutTeamForSteal(wrongTeam: TeamSide): GameStateSnapshot {
        synchronized(lock) {
            if (mode == GameMode.SOLO) {
                return buildSnapshotLocked(timeProvider.elapsedRealtime())
            }
            val active = activeTeamsLocked()
            val allowed = active.filter { it != wrongTeam }.toSet()
            return setGateModeLocked(BuzzerGateMode.TEAMS_ONLY, allowed)
        }
    }

    private fun setGateModeLocked(mode: BuzzerGateMode, allowedTeams: Set<TeamSide>): GameStateSnapshot {
        gateMode = mode
        gateAllowedTeams = if (mode == BuzzerGateMode.TEAMS_ONLY) {
            allowedTeams.intersect(activeTeamsLocked().toSet())
        } else {
            emptySet()
        }
        cooldownEndsAtMs.clear()
        pendingWindowOpen = false
        pendingBuzzes.clear()
        techTie.clear()
        gateOpenedAtNs = timeProvider.nanoTime()
        val activeTeam = activeResponderId?.let { players[it]?.team }
        if (activeTeam == null || !gateMode.allowsTeam(activeTeam, gateAllowedTeams)) {
            activeResponderId = null
            answerEndsAtMs = 0L
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            buzzOrder.clear()
        }
        return buildSnapshotLocked(timeProvider.elapsedRealtime())
    }

    fun clearStealLock(): GameStateSnapshot = setGateMode(BuzzerGateMode.OPEN_ALL)

    private fun pushUndoSnapshotLocked(
        eventId: Long,
        restoreTurnState: Boolean = false,
        now: Long = timeProvider.elapsedRealtime()
    ) {
        undoStack.addLast(
            UndoEntry(
                prevTeamScoresUnits = EnumMap(teamScoresUnits),
                prevPlayers = LinkedHashMap(players),
                prevEliminatedTeams = eliminatedTeams.toSet(),
                prevEliminatedPlayerIds = eliminatedPlayerIds.toSet(),
                prevResultStatus = resultStatus,
                prevWinnerTeam = winnerTeam,
                prevWinnerPlayerId = winnerPlayerId,
                prevEndReason = endReason,
                eventId = eventId,
                restoreTurnState = restoreTurnState,
                prevActiveResponderId = activeResponderId,
                prevAnswerRemainingMs = if (activeResponderId != null) (answerEndsAtMs - now).coerceAtLeast(0L) else 0L,
                prevLastResponderId = lastResponderId,
                prevBuzzOrder = buzzOrder.toList(),
                prevResponders = responders.toList(),
                prevAwaitingJudgeId = awaitingJudgeId,
                prevGateMode = gateMode,
                prevGateAllowedTeams = gateAllowedTeams.toSet(),
                prevRoundBlockedPlayerIds = roundBlockedPlayerIds.toSet()
            )
        )
        if (undoStack.size > 30) undoStack.removeFirst()
    }

    private fun unassignedUnitsLocked(team: TeamSide): Int {
        val teamScore = teamScoreUnitsLocked(team)
        val assigned = players.values.filter { it.team == team }.sumOf { it.contributionUnits }
        return teamScore - assigned
    }

    private fun addTeamUnitsLocked(team: TeamSide, deltaUnits: Int) {
        if (team !in activeTeamsLocked()) return
        teamScoresUnits[team] = teamScoreUnitsLocked(team) + deltaUnits
    }

    private fun evaluateResultLocked() {
        val thresholdUnits = targetThreshold * GameConstants.SCORE_UNIT_SCALE
        if (mode == GameMode.SOLO) {
            eliminatedTeams.clear()
            eliminatedPlayerIds.clear()
            for (p in players.values) {
                if (p.contributionUnits <= -thresholdUnits) {
                    eliminatedPlayerIds.add(p.id)
                }
            }
            val existingWinnerValid = winnerPlayerId?.let { id ->
                (players[id]?.contributionUnits ?: Int.MIN_VALUE) >= thresholdUnits
            } == true
            val scoreWinner = if (existingWinnerValid) {
                winnerPlayerId
            } else {
                players.values.firstOrNull { it.contributionUnits >= thresholdUnits }?.id
            }
            if (scoreWinner != null) {
                resultStatus = GameResultStatus.FINISHED
                winnerPlayerId = scoreWinner
                winnerTeam = null
                endReason = GameEndReason.SCORE
                return
            }
            val remaining = players.values.filter { it.id !in eliminatedPlayerIds }
            if (eliminatedPlayerIds.isNotEmpty() && remaining.size <= 1) {
                resultStatus = GameResultStatus.FINISHED
                winnerPlayerId = if (players.size >= 2 && remaining.size == 1) remaining.single().id else null
                winnerTeam = null
                endReason = GameEndReason.ELIMINATION
                return
            }
            resultStatus = GameResultStatus.PLAYING
            winnerPlayerId = null
            winnerTeam = null
            endReason = GameEndReason.NONE
        } else {
            eliminatedPlayerIds.clear()
            eliminatedTeams.clear()
            val active = activeTeamsLocked()
            for (t in active) {
                if (teamScoreUnitsLocked(t) <= -thresholdUnits) {
                    eliminatedTeams.add(t)
                }
            }
            val existingWinnerValid = winnerTeam?.let { t ->
                t in active && teamScoreUnitsLocked(t) >= thresholdUnits
            } == true
            val scoreWinner = if (existingWinnerValid) {
                winnerTeam
            } else {
                active.firstOrNull { teamScoreUnitsLocked(it) >= thresholdUnits }
            }
            if (scoreWinner != null) {
                resultStatus = GameResultStatus.FINISHED
                winnerTeam = scoreWinner
                winnerPlayerId = null
                endReason = GameEndReason.SCORE
                return
            }
            val remaining = active.filter { it !in eliminatedTeams }
            if (active.size >= 2 && remaining.size <= 1) {
                resultStatus = GameResultStatus.FINISHED
                winnerTeam = remaining.singleOrNull()
                winnerPlayerId = null
                endReason = GameEndReason.ELIMINATION
                return
            }
            resultStatus = GameResultStatus.PLAYING
            winnerTeam = null
            winnerPlayerId = null
            endReason = GameEndReason.NONE
        }
    }

    /**
     * Adjusts the player's contribution AND (in TEAMS mode) their team's score by [deltaUnits] (100 = 1.00 pt).
     * In SOLO mode, adjusts only the player's score.
     */
    fun adjustPlayerAndTeamScoreUnits(playerId: String, deltaUnits: Int): GameStateSnapshot {
        synchronized(lock) {
            if (deltaUnits == 0) return buildSnapshotLocked(timeProvider.elapsedRealtime())
            val player = players[playerId] ?: return buildSnapshotLocked(timeProvider.elapsedRealtime())

            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            if (mode == GameMode.TEAMS) {
                addTeamUnitsLocked(player.team, deltaUnits)
            }
            players[playerId] = player.copy(
                contributionUnits = player.contributionUnits + deltaUnits,
                contributionCount = player.contributionCount + 1,
                correctCount = player.correctCount + if (deltaUnits > 0) 1 else 0,
                wrongCount = player.wrongCount + if (deltaUnits < 0) 1 else 0
            )

            if (deltaUnits < 0 && blockWrongPlayerForRound) {
                roundBlockedPlayerIds.add(playerId)
                if (activeResponderId == playerId) {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                }
            }

            if (autoLockAfterTurn && activeResponderId == playerId) {
                activeResponderId = null
                answerEndsAtMs = 0L
                gateMode = BuzzerGateMode.LOCKED_ALL
                gateAllowedTeams = emptySet()
            }

            recentHistory.addFirst(
                ScoreEvent(
                    id = eventId,
                    targetLabel = player.name,
                    deltaUnits = deltaUnits,
                    team = player.team,
                    playerId = playerId
                )
            )
            if (recentHistory.size > 10) recentHistory.removeLast()

            evaluateResultLocked()
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Whole-point convenience wrapper (calls [adjustPlayerAndTeamScoreUnits]). */
    fun adjustPlayerAndTeamScore(playerId: String, deltaPoints: Int): GameStateSnapshot =
        adjustPlayerAndTeamScoreUnits(playerId, deltaPoints * ScoreMath.SCALE)

    /**
     * Attributes [deltaUnits] to [playerId] from their team's UNASSIGNED pool without changing team score.
     * Hidden / disabled in SOLO mode.
     */
    fun assignContributionFromTeamPool(
        playerId: String,
        deltaUnits: Int
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO || deltaUnits == 0) return false to buildSnapshotLocked(now)
            val player = players[playerId] ?: return false to buildSnapshotLocked(now)
            if (player.team !in activeTeamsLocked()) return false to buildSnapshotLocked(now)

            val teamScore = teamScoreUnitsLocked(player.team)
            val unassigned = unassignedUnitsLocked(player.team)

            if (deltaUnits > 0) {
                if (deltaUnits > unassigned) return false to buildSnapshotLocked(now)
                if (teamScore >= 0 && player.contributionUnits + deltaUnits > teamScore) {
                    return false to buildSnapshotLocked(now)
                }
            }

            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            players[playerId] = player.copy(
                contributionUnits = player.contributionUnits + deltaUnits,
                contributionCount = player.contributionCount + 1,
                correctCount = player.correctCount + if (deltaUnits > 0) 1 else 0,
                wrongCount = player.wrongCount + if (deltaUnits < 0) 1 else 0
            )

            recentHistory.addFirst(
                ScoreEvent(
                    id = eventId,
                    targetLabel = "${player.name} (من رصيد الفريق)",
                    deltaUnits = deltaUnits,
                    team = player.team,
                    playerId = playerId
                )
            )
            if (recentHistory.size > 10) recentHistory.removeLast()

            return true to buildSnapshotLocked(now)
        }
    }

    /**
     * Splits [totalUnits] evenly across [playerIds] belonging to [team].
     * Disabled in SOLO mode.
     */
    fun splitPointsAcrossPlayers(
        team: TeamSide,
        playerIds: List<String>,
        totalUnits: Int,
        addToTeamScore: Boolean = true
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO || totalUnits == 0) return false to buildSnapshotLocked(now)
            if (team !in activeTeamsLocked()) return false to buildSnapshotLocked(now)

            val validTargets = playerIds.distinct()
                .mapNotNull { players[it] }
                .filter { it.team == team }

            if (validTargets.isEmpty()) return false to buildSnapshotLocked(now)

            if (!addToTeamScore) {
                val unassigned = unassignedUnitsLocked(team)
                if (totalUnits <= 0 || totalUnits > unassigned) {
                    return false to buildSnapshotLocked(now)
                }
            }

            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            if (addToTeamScore) {
                addTeamUnitsLocked(team, totalUnits)
            }

            val n = validTargets.size
            val sign = if (totalUnits >= 0) 1 else -1
            val absTotal = abs(totalUnits)
            val baseShare = (absTotal / n) * sign
            val rem = absTotal % n

            validTargets.forEachIndexed { idx, p ->
                val share = baseShare + if (idx < rem) sign else 0
                if (share != 0) {
                    players[p.id] = p.copy(
                        contributionUnits = p.contributionUnits + share,
                        contributionCount = p.contributionCount + 1,
                        correctCount = p.correctCount + if (share > 0) 1 else 0,
                        wrongCount = p.wrongCount + if (share < 0) 1 else 0
                    )
                }
            }

            if (autoLockAfterTurn && activeResponderId != null && validTargets.any { it.id == activeResponderId }) {
                activeResponderId = null
                answerEndsAtMs = 0L
                gateMode = BuzzerGateMode.LOCKED_ALL
                gateAllowedTeams = emptySet()
            }

            val label = validTargets.joinToString(" + ") { it.name }
            recentHistory.addFirst(
                ScoreEvent(
                    id = eventId,
                    targetLabel = "تقسيم: $label",
                    deltaUnits = totalUnits,
                    team = team,
                    playerId = null
                )
            )
            if (recentHistory.size > 10) recentHistory.removeLast()

            evaluateResultLocked()
            return true to buildSnapshotLocked(now)
        }
    }

    /**
     * Adjusts an active team's score directly by [deltaUnits].
     * Trims excess positive player contributions on that team if team score drops below assigned sum.
     */
    fun adjustTeamOnlyScoreUnits(team: TeamSide, deltaUnits: Int): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (mode == GameMode.SOLO || deltaUnits == 0 || team !in activeTeamsLocked()) {
                return buildSnapshotLocked(now)
            }
            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            addTeamUnitsLocked(team, deltaUnits)
            val newTeamScore = teamScoreUnitsLocked(team)

            if (deltaUnits < 0) {
                val teamPlayers = players.values.filter { it.team == team }
                val assignedSum = teamPlayers.sumOf { it.contributionUnits }
                if (assignedSum > newTeamScore && teamPlayers.isNotEmpty()) {
                    var excess = assignedSum - newTeamScore
                    val positiveContributors = teamPlayers
                        .filter { it.contributionUnits > 0 }
                        .sortedByDescending { it.contributionUnits }
                        .toMutableList()

                    if (positiveContributors.isNotEmpty()) {
                        while (excess > 0 && positiveContributors.any { (players[it.id]?.contributionUnits ?: 0) > 0 }) {
                            val activePos = positiveContributors.filter { (players[it.id]?.contributionUnits ?: 0) > 0 }
                            val count = activePos.size
                            val step = (excess / count).coerceAtLeast(1)
                            var deductedThisPass = 0
                            for (p in activePos) {
                                if (excess <= 0) break
                                val cur = players[p.id] ?: continue
                                val take = minOf(cur.contributionUnits, minOf(step, excess))
                                if (take > 0) {
                                    players[p.id] = cur.copy(contributionUnits = cur.contributionUnits - take)
                                    excess -= take
                                    deductedThisPass += take
                                }
                            }
                            if (deductedThisPass == 0) break
                        }
                    }
                }
            }

            recentHistory.addFirst(
                ScoreEvent(
                    id = eventId,
                    targetLabel = teamNameLocked(team),
                    deltaUnits = deltaUnits,
                    team = team,
                    playerId = null
                )
            )
            if (recentHistory.size > 10) recentHistory.removeLast()

            evaluateResultLocked()
            return buildSnapshotLocked(now)
        }
    }

    /** Whole-point convenience wrapper (calls [adjustTeamOnlyScoreUnits]). */
    fun adjustTeamOnlyScore(team: TeamSide, deltaPoints: Int): GameStateSnapshot =
        adjustTeamOnlyScoreUnits(team, deltaPoints * ScoreMath.SCALE)

    fun undoLastScore(): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val entry = undoStack.removeLastOrNull()
                ?: return buildSnapshotLocked(now)
            for (team in TeamSide.entries) {
                teamScoresUnits[team] = entry.prevTeamScoresUnits[team] ?: 0
            }

            // Restore player scores & stats while preserving current connection flags
            for ((id, prevPlayer) in entry.prevPlayers) {
                val current = players[id]
                players[id] = if (current != null) {
                    prevPlayer.copy(isConnected = current.isConnected)
                } else {
                    prevPlayer
                }
            }

            eliminatedTeams.clear()
            eliminatedTeams.addAll(entry.prevEliminatedTeams)
            eliminatedPlayerIds.clear()
            eliminatedPlayerIds.addAll(entry.prevEliminatedPlayerIds)
            resultStatus = entry.prevResultStatus
            winnerTeam = entry.prevWinnerTeam
            winnerPlayerId = entry.prevWinnerPlayerId
            endReason = entry.prevEndReason

            if (entry.restoreTurnState) {
                activeResponderId = entry.prevActiveResponderId
                answerEndsAtMs = if (entry.prevActiveResponderId != null && entry.prevAnswerRemainingMs > 0L) {
                    now + entry.prevAnswerRemainingMs
                } else {
                    0L
                }
                lastResponderId = entry.prevLastResponderId
                buzzOrder.clear()
                buzzOrder.addAll(entry.prevBuzzOrder)
                responders.clear()
                responders.addAll(entry.prevResponders)
                awaitingJudgeId = entry.prevAwaitingJudgeId
                gateMode = entry.prevGateMode
                gateAllowedTeams = entry.prevGateAllowedTeams
                roundBlockedPlayerIds.clear()
                roundBlockedPlayerIds.addAll(entry.prevRoundBlockedPlayerIds)
            }

            if (entry.eventId >= 0L) {
                val iter = recentHistory.iterator()
                while (iter.hasNext()) {
                    if (iter.next().id == entry.eventId) {
                        iter.remove()
                        break
                    }
                }
            }
            return buildSnapshotLocked(now)
        }
    }

    fun canUndo(): Boolean = synchronized(lock) { undoStack.isNotEmpty() }

    fun resetMatch(
        keepPlayers: Boolean = true,
        phase: MatchPhase = this.matchPhase
    ): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            matchPhase = phase
            questionNumber = 1
            for (team in TeamSide.entries) {
                teamScoresUnits[team] = 0
            }
            activeResponderId = null
            answerEndsAtMs = 0L
            lastResponderId = null
            gateMode = BuzzerGateMode.OPEN_ALL
            gateAllowedTeams = emptySet()
            pointMultiplier = 1
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            pendingWindowOpen = false
            pendingBuzzes.clear()
            techTie.clear()
            buzzOrder.clear()
            cooldownEndsAtMs.clear()
            roundBlockedPlayerIds.clear()
            responders.clear()
            awaitingJudgeId = null
            gateOpenedAtNs = timeProvider.nanoTime()
            eliminatedTeams.clear()
            eliminatedPlayerIds.clear()
            resultStatus = GameResultStatus.PLAYING
            winnerTeam = null
            winnerPlayerId = null
            endReason = GameEndReason.NONE
            undoStack.clear()
            recentHistory.clear()

            if (keepPlayers) {
                for ((id, p) in players) {
                    players[id] = p.copy(
                        contributionUnits = 0,
                        contributionCount = 0,
                        correctCount = 0,
                        wrongCount = 0
                    )
                }
            } else {
                players.clear()
                kickedPlayerIds.clear()
            }
            return buildSnapshotLocked(now)
        }
    }

    /**
     * Restores an interrupted match from a saved snapshot.
     * Preserves config, mode, active teams, team/player scores, player IDs/teams, phase, rules,
     * and history. Remote players are marked disconnected until they rejoin using the new PIN.
     */
    fun restoreFromSnapshot(saved: GameStateSnapshot): GameStateSnapshot {
        synchronized(lock) {
            kickedPlayerIds.clear()
            cooldownEndsAtMs.clear()
            roundBlockedPlayerIds.clear()
            pendingBuzzes.clear()
            techTie.clear()
            pendingWindowOpen = false
            buzzOrder.clear()
            undoStack.clear()
            activeResponderId = null
            answerEndsAtMs = 0L
            lastResponderId = null
            firstBuzzAtMs = null
            firstBuzzTouchNs = null
            fairness = saved.fairness.normalized()

            roomName = saved.roomName.trim().ifBlank { "غرفة المسابقة" }
            mode = saved.mode
            teamCount = saved.teamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
            val activeList = activeTeamsLocked()
            val activeSet = activeList.toSet()

            for (team in TeamSide.entries) {
                teamNames[team] = cleanTeamName(team, saved.teamNames[team])
                teamScoresUnits[team] = if (team in activeSet) {
                    saved.teamScoresUnits[team] ?: 0
                } else {
                    0
                }
            }

            answerDurationMs = saved.answerDurationMs.coerceIn(2_000L, 30_000L)
            cooldownDurationMs = saved.cooldownDurationMs.coerceIn(1_000L, 15_000L)
            targetThreshold = saved.targetThreshold.coerceIn(3, 50)
            matchPhase = saved.matchPhase
            allowTeamSwitch = saved.allowTeamSwitch
            autoLockAfterTurn = saved.autoLockAfterTurn
            pointMultiplier = saved.pointMultiplier.coerceIn(1, 3)
            blockWrongPlayerForRound = saved.blockWrongPlayerForRound
            questionNumber = saved.questionNumber.coerceAtLeast(1)
            expiryLockScope = saved.expiryLockScope
            responders.clear()
            for (r in saved.responders.take(GameConstants.MAX_RESPONDERS_PER_QUESTION)) {
                responders.add(
                    if (r.outcome == ResponderOutcome.ACTIVE) r.copy(outcome = ResponderOutcome.EXPIRED_UNJUDGED) else r
                )
            }
            awaitingJudgeId = saved.awaitingJudgeId
                ?: responders.firstOrNull { it.outcome == ResponderOutcome.EXPIRED_UNJUDGED }?.playerId

            gateMode = if (mode == GameMode.SOLO && saved.gateMode == BuzzerGateMode.TEAMS_ONLY) {
                BuzzerGateMode.OPEN_ALL
            } else {
                saved.gateMode
            }
            gateAllowedTeams = if (gateMode == BuzzerGateMode.TEAMS_ONLY) {
                saved.gateAllowedTeams.intersect(activeSet)
            } else {
                emptySet()
            }

            players.clear()
            for (p in saved.players.take(GameConstants.MAX_PLAYERS)) {
                val sanitizedTeam = when {
                    mode == GameMode.SOLO -> TeamSide.RED
                    p.team in activeSet -> p.team
                    else -> activeList.first()
                }
                players[p.id] = p.copy(
                    team = sanitizedTeam,
                    isConnected = p.isManual
                )
            }

            roundBlockedPlayerIds.addAll(saved.roundBlockedPlayerIds.filter { players.containsKey(it) })

            recentHistory.clear()
            saved.recentHistory.take(10).forEach { recentHistory.addLast(it) }
            val maxHistId = recentHistory.maxOfOrNull { it.id } ?: 0L
            nextEventId = (maxHistId + 1L).coerceAtLeast(nextEventId)

            winnerTeam = saved.winnerTeam
            winnerPlayerId = saved.winnerPlayerId
            evaluateResultLocked()
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun snapshot(): GameStateSnapshot {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            advanceTimersLocked(now)
            return buildSnapshotLocked(now)
        }
    }

    private fun buildSnapshotLocked(now: Long): GameStateSnapshot {
        val activePlayer = activeResponderId?.let { players[it] }
        val lastPlayer = lastResponderId?.let { players[it] }
        val answerRem = if (activeResponderId != null) (answerEndsAtMs - now).coerceAtLeast(0L) else 0L
        val activeCooldowns = cooldownEndsAtMs
            .mapValues { (_, endMs) -> (endMs - now).coerceAtLeast(0L) }
            .filterValues { it > 0L }

        val activeNamesMap = TeamSide.entries.associateWith { teamNameLocked(it) }
        val activeScoresMap = TeamSide.activeFor(teamCount).associateWith { teamScoreUnitsLocked(it) }

        return GameStateSnapshot(
            roomName = roomName,
            mode = mode,
            teamCount = teamCount,
            teamNames = activeNamesMap,
            teamScoresUnits = activeScoresMap,
            answerDurationMs = answerDurationMs,
            cooldownDurationMs = cooldownDurationMs,
            targetThreshold = targetThreshold,
            players = players.values.toList(),
            activeResponderId = activeResponderId,
            activeResponderName = activePlayer?.name,
            activeResponderTeam = activePlayer?.team,
            answerRemainingMs = answerRem,
            lastResponderId = lastResponderId,
            lastResponderName = lastPlayer?.name,
            lastResponderTeam = lastPlayer?.team,
            gateMode = gateMode,
            gateAllowedTeams = gateAllowedTeams.toSet(),
            autoLockAfterTurn = autoLockAfterTurn,
            pointMultiplier = pointMultiplier,
            blockWrongPlayerForRound = blockWrongPlayerForRound,
            roundBlockedPlayerIds = roundBlockedPlayerIds.toSet(),
            buzzOrder = buzzOrder.toList(),
            cooldowns = activeCooldowns,
            resultStatus = resultStatus,
            winnerTeam = winnerTeam,
            winnerPlayerId = winnerPlayerId,
            endReason = endReason,
            matchPhase = matchPhase,
            serverTimestampMs = now,
            recentHistory = recentHistory.toList(),
            seq = ++seqCounter,
            epoch = epoch,
            allowTeamSwitch = allowTeamSwitch,
            techTie = techTie.toList(),
            fairness = fairness,
            questionNumber = questionNumber,
            expiryLockScope = expiryLockScope,
            awaitingJudgeId = awaitingJudgeId,
            responders = responders.toList()
        )
    }
}
