package com.example.network

import android.os.SystemClock
import com.example.model.BuzzAttempt
import com.example.model.BuzzerGateMode
import com.example.model.GameConstants
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.ScoreEvent
import com.example.model.ScoreMath
import com.example.model.TeamSide
import kotlin.math.abs

fun interface TimeProvider {
    fun elapsedRealtime(): Long
}

object SystemTimeProvider : TimeProvider {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}

/**
 * Authoritative deterministic state machine for the quiz buzzer and scoring rules.
 * Guarantees mathematical consistency between Team scores and Player contribution points:
 * - Supports hundredth-point precision (100 units = 1.00 pt) for clean multi-player splits.
 * - Supports 4 explicit BuzzerGateMode states: OPEN_ALL, LOCKED_ALL, RED_ONLY, BLUE_ONLY.
 * - Supports optional autoLockAfterTurn (locks all buzzers after each question's turn).
 */
class QuizGameEngine(
    initialRoomName: String = "غرفة المسابقة",
    initialRedName: String = "الفريق الأحمر",
    initialBlueName: String = "الفريق الأزرق",
    initialAnswerDurationMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS,
    initialCooldownDurationMs: Long = GameConstants.DEFAULT_COOLDOWN_DURATION_MS,
    initialTargetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    private val timeProvider: TimeProvider = SystemTimeProvider
) {
    private val lock = Any()

    private var roomName: String = initialRoomName.ifBlank { "غرفة المسابقة" }
    private var teamRedName: String = initialRedName.ifBlank { "الفريق الأحمر" }
    private var teamBlueName: String = initialBlueName.ifBlank { "الفريق الأزرق" }
    private var answerDurationMs: Long = initialAnswerDurationMs.coerceIn(2_000L, 30_000L)
    private var cooldownDurationMs: Long = initialCooldownDurationMs.coerceIn(1_000L, 15_000L)
    private var targetThreshold: Int = initialTargetThreshold.coerceIn(3, 50)

    private var teamRedScoreUnits: Int = 0
    private var teamBlueScoreUnits: Int = 0

    private val players = linkedMapOf<String, PlayerInfo>()
    private var activeResponderId: String? = null
    private var answerEndsAtMs: Long = 0L

    private var lastResponderId: String? = null
    private var gateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL
    private var autoLockAfterTurn: Boolean = false

    private var firstBuzzAtMs: Long? = null
    private val buzzOrder = mutableListOf<BuzzAttempt>()

    private val cooldownEndsAtMs = mutableMapOf<String, Long>()

    private val undoStack = ArrayDeque<UndoEntry>()
    private val recentHistory = ArrayDeque<ScoreEvent>()
    private var nextEventId = 1L

    private data class UndoEntry(
        val prevRedScoreUnits: Int,
        val prevBlueScoreUnits: Int,
        val prevPlayers: Map<String, PlayerInfo>,
        val eventId: Long
    )

    fun configureRoom(
        roomName: String,
        redName: String,
        blueName: String,
        answerDurationMs: Long = this.answerDurationMs,
        cooldownDurationMs: Long = this.cooldownDurationMs,
        targetThreshold: Int = this.targetThreshold
    ) {
        synchronized(lock) {
            this.roomName = roomName.ifBlank { "غرفة المسابقة" }
            this.teamRedName = redName.ifBlank { "الفريق الأحمر" }
            this.teamBlueName = blueName.ifBlank { "الفريق الأزرق" }
            this.answerDurationMs = answerDurationMs.coerceIn(2_000L, 30_000L)
            this.cooldownDurationMs = cooldownDurationMs.coerceIn(1_000L, 15_000L)
            this.targetThreshold = targetThreshold.coerceIn(3, 50)
        }
    }

    fun registerOrReconnectPlayer(
        playerId: String,
        name: String,
        team: TeamSide,
        isManual: Boolean = false
    ): GameStateSnapshot {
        synchronized(lock) {
            val cleanName = name.trim().ifBlank { "لاعب" }
            val existing = players[playerId]
            players[playerId] = if (existing != null) {
                existing.copy(
                    name = cleanName,
                    team = team,
                    isConnected = true,
                    isManual = isManual
                )
            } else {
                PlayerInfo(
                    id = playerId,
                    name = cleanName,
                    team = team,
                    isConnected = true,
                    isManual = isManual
                )
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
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
            players[playerId]?.let { existing ->
                players[playerId] = existing.copy(team = newTeam)
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun removePlayer(playerId: String): GameStateSnapshot {
        synchronized(lock) {
            players.remove(playerId)
            cooldownEndsAtMs.remove(playerId)
            buzzOrder.removeAll { it.playerId == playerId }
            if (activeResponderId == playerId) {
                activeResponderId = null
                answerEndsAtMs = 0L
            }
            if (lastResponderId == playerId) {
                lastResponderId = null
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /**
     * Attempts to buzz in for [playerId].
     * Also logs reaction race order in [buzzOrder] if another player beat them in the same turn.
     */
    fun buzz(playerId: String): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            advanceTimersLocked(now)

            val resultStatus = GameStateSnapshot.computeResultStatus(
                teamRedScoreUnits,
                teamBlueScoreUnits,
                targetThreshold
            )
            if (resultStatus.isGameOver) {
                return false to buildSnapshotLocked(now)
            }

            val player = players[playerId] ?: return false to buildSnapshotLocked(now)

            // Gate check (OPEN_ALL, LOCKED_ALL, RED_ONLY, BLUE_ONLY)
            if (!gateMode.allowsTeam(player.team)) {
                return false to buildSnapshotLocked(now)
            }

            // Locked if someone else is currently answering -> record millisecond reaction delta!
            if (activeResponderId != null) {
                if (activeResponderId != playerId && buzzOrder.none { it.playerId == playerId } && buzzOrder.size < 8) {
                    val base = firstBuzzAtMs ?: now
                    buzzOrder.add(
                        BuzzAttempt(
                            playerId = player.id,
                            playerName = player.name,
                            team = player.team,
                            deltaMs = (now - base).coerceAtLeast(1L)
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

            // Accepted! Player turns GREEN for answerDurationMs; everyone else turns RED
            activeResponderId = playerId
            lastResponderId = playerId
            answerEndsAtMs = now + answerDurationMs
            firstBuzzAtMs = now
            buzzOrder.clear()
            buzzOrder.add(
                BuzzAttempt(
                    playerId = player.id,
                    playerName = player.name,
                    team = player.team,
                    deltaMs = 0L
                )
            )
            return true to buildSnapshotLocked(now)
        }
    }

    fun tick(): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            val hadActive = activeResponderId != null || cooldownEndsAtMs.isNotEmpty()
            advanceTimersLocked(now)
            val hasActiveNow = activeResponderId != null || cooldownEndsAtMs.isNotEmpty()
            return (hadActive || hasActiveNow) to buildSnapshotLocked(now)
        }
    }

    fun hasActiveTimers(): Boolean {
        synchronized(lock) {
            return activeResponderId != null || cooldownEndsAtMs.isNotEmpty()
        }
    }

    private fun advanceTimersLocked(now: Long) {
        val cdIterator = cooldownEndsAtMs.entries.iterator()
        while (cdIterator.hasNext()) {
            if (cdIterator.next().value <= now) {
                cdIterator.remove()
            }
        }

        val responder = activeResponderId
        if (responder != null && now >= answerEndsAtMs) {
            activeResponderId = null
            answerEndsAtMs = 0L
            cooldownEndsAtMs[responder] = now + cooldownDurationMs
            if (autoLockAfterTurn) {
                gateMode = BuzzerGateMode.LOCKED_ALL
            }
        }
    }

    /** Opens buzzers for everyone (clears responder, cooldowns, gate lock, and buzz order). */
    fun resetBuzzers(): GameStateSnapshot = setGateMode(BuzzerGateMode.OPEN_ALL)

    /** Sets explicit 4-mode gate: OPEN_ALL, LOCKED_ALL, RED_ONLY, BLUE_ONLY. */
    fun setGateMode(mode: BuzzerGateMode): GameStateSnapshot {
        synchronized(lock) {
            gateMode = mode
            cooldownEndsAtMs.clear()
            when (mode) {
                BuzzerGateMode.OPEN_ALL -> {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                    firstBuzzAtMs = null
                    buzzOrder.clear()
                }
                BuzzerGateMode.LOCKED_ALL -> {
                    activeResponderId = null
                    answerEndsAtMs = 0L
                }
                BuzzerGateMode.RED_ONLY, BuzzerGateMode.BLUE_ONLY -> {
                    val activeTeam = activeResponderId?.let { players[it]?.team }
                    if (activeTeam == null || !mode.allowsTeam(activeTeam)) {
                        activeResponderId = null
                        answerEndsAtMs = 0L
                        firstBuzzAtMs = null
                        buzzOrder.clear()
                    }
                }
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun setAutoLockAfterTurn(enabled: Boolean): GameStateSnapshot {
        synchronized(lock) {
            autoLockAfterTurn = enabled
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Convenience helper: locks out [wrongTeam] and opens exclusively for the opposite team. */
    fun lockOutTeamForSteal(wrongTeam: TeamSide): GameStateSnapshot {
        val targetMode = if (wrongTeam == TeamSide.RED) BuzzerGateMode.BLUE_ONLY else BuzzerGateMode.RED_ONLY
        return setGateMode(targetMode)
    }

    fun clearStealLock(): GameStateSnapshot = setGateMode(BuzzerGateMode.OPEN_ALL)

    private fun pushUndoSnapshotLocked(eventId: Long) {
        undoStack.addLast(
            UndoEntry(
                prevRedScoreUnits = teamRedScoreUnits,
                prevBlueScoreUnits = teamBlueScoreUnits,
                prevPlayers = LinkedHashMap(players),
                eventId = eventId
            )
        )
        if (undoStack.size > 30) undoStack.removeFirst()
    }

    private fun unassignedUnitsLocked(team: TeamSide): Int {
        val teamScore = if (team == TeamSide.RED) teamRedScoreUnits else teamBlueScoreUnits
        val assigned = players.values.filter { it.team == team }.sumOf { it.contributionUnits }
        return teamScore - assigned
    }

    private fun addTeamUnitsLocked(team: TeamSide, deltaUnits: Int) {
        if (team == TeamSide.RED) {
            teamRedScoreUnits += deltaUnits
        } else {
            teamBlueScoreUnits += deltaUnits
        }
    }

    /**
     * Adjusts both the player's contribution AND their team's score by [deltaUnits] (100 = 1.00 pt).
     * Guarantees player contributions and team score stay strictly synchronized.
     */
    fun adjustPlayerAndTeamScoreUnits(playerId: String, deltaUnits: Int): GameStateSnapshot {
        synchronized(lock) {
            if (deltaUnits == 0) return buildSnapshotLocked(timeProvider.elapsedRealtime())
            val player = players[playerId] ?: return buildSnapshotLocked(timeProvider.elapsedRealtime())

            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            addTeamUnitsLocked(player.team, deltaUnits)
            players[playerId] = player.copy(
                contributionUnits = player.contributionUnits + deltaUnits,
                contributionCount = player.contributionCount + 1,
                correctCount = player.correctCount + if (deltaUnits > 0) 1 else 0,
                wrongCount = player.wrongCount + if (deltaUnits < 0) 1 else 0
            )

            if (autoLockAfterTurn && activeResponderId == playerId) {
                activeResponderId = null
                answerEndsAtMs = 0L
                gateMode = BuzzerGateMode.LOCKED_ALL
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

            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Whole-point convenience wrapper (calls [adjustPlayerAndTeamScoreUnits]). */
    fun adjustPlayerAndTeamScore(playerId: String, deltaPoints: Int): GameStateSnapshot =
        adjustPlayerAndTeamScoreUnits(playerId, deltaPoints * ScoreMath.SCALE)

    /**
     * Attributes [deltaUnits] to [playerId] from their team's UNASSIGNED pool without changing team score.
     * Enforces strict consistency: positive attribution requires enough unassigned team points AND
     * prevents player's contribution from exceeding the team's current score (when team >= 0).
     */
    fun assignContributionFromTeamPool(
        playerId: String,
        deltaUnits: Int
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (deltaUnits == 0) return false to buildSnapshotLocked(now)
            val player = players[playerId] ?: return false to buildSnapshotLocked(now)

            val teamScore = if (player.team == TeamSide.RED) teamRedScoreUnits else teamBlueScoreUnits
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
     * Any remainder hundredth units are distributed 1 unit each to the first selected players so
     * sum(shares) == totalUnits exactly (e.g. 100 / 3 -> 34 + 33 + 33 = 100).
     *
     * @param addToTeamScore if true, adds [totalUnits] to team score and assigns shares;
     * if false, distributes from the team's unassigned pool (strictly requires unassigned >= totalUnits).
     */
    fun splitPointsAcrossPlayers(
        team: TeamSide,
        playerIds: List<String>,
        totalUnits: Int,
        addToTeamScore: Boolean = true
    ): Pair<Boolean, GameStateSnapshot> {
        synchronized(lock) {
            val now = timeProvider.elapsedRealtime()
            if (totalUnits == 0) return false to buildSnapshotLocked(now)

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

            return true to buildSnapshotLocked(now)
        }
    }

    /**
     * Adjusts a team's score directly by [deltaUnits].
     * When reducing score below the sum of player contributions, unassigned pool absorbs first
     * and any excess deduction is trimmed evenly from positive contributors on that team
     * so no player ever holds phantom contributions greater than the team's score!
     */
    fun adjustTeamOnlyScoreUnits(team: TeamSide, deltaUnits: Int): GameStateSnapshot {
        synchronized(lock) {
            if (deltaUnits == 0) return buildSnapshotLocked(timeProvider.elapsedRealtime())
            val eventId = nextEventId++
            pushUndoSnapshotLocked(eventId)

            addTeamUnitsLocked(team, deltaUnits)
            val newTeamScore = if (team == TeamSide.RED) teamRedScoreUnits else teamBlueScoreUnits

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
                        // Trim proportionally/evenly down to 0 first so no player exceeds team score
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
                    targetLabel = if (team == TeamSide.RED) teamRedName else teamBlueName,
                    deltaUnits = deltaUnits,
                    team = team,
                    playerId = null
                )
            )
            if (recentHistory.size > 10) recentHistory.removeLast()

            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    /** Whole-point convenience wrapper (calls [adjustTeamOnlyScoreUnits]). */
    fun adjustTeamOnlyScore(team: TeamSide, deltaPoints: Int): GameStateSnapshot =
        adjustTeamOnlyScoreUnits(team, deltaPoints * ScoreMath.SCALE)

    fun undoLastScore(): GameStateSnapshot {
        synchronized(lock) {
            val entry = undoStack.removeLastOrNull()
                ?: return buildSnapshotLocked(timeProvider.elapsedRealtime())
            teamRedScoreUnits = entry.prevRedScoreUnits
            teamBlueScoreUnits = entry.prevBlueScoreUnits

            // Restore player scores & stats while preserving current connection flags
            for ((id, prevPlayer) in entry.prevPlayers) {
                val current = players[id]
                players[id] = if (current != null) {
                    prevPlayer.copy(isConnected = current.isConnected)
                } else {
                    prevPlayer
                }
            }

            val iter = recentHistory.iterator()
            while (iter.hasNext()) {
                if (iter.next().id == entry.eventId) {
                    iter.remove()
                    break
                }
            }
            return buildSnapshotLocked(timeProvider.elapsedRealtime())
        }
    }

    fun canUndo(): Boolean = synchronized(lock) { undoStack.isNotEmpty() }

    fun resetMatch(keepPlayers: Boolean = true): GameStateSnapshot {
        synchronized(lock) {
            teamRedScoreUnits = 0
            teamBlueScoreUnits = 0
            activeResponderId = null
            answerEndsAtMs = 0L
            lastResponderId = null
            gateMode = BuzzerGateMode.OPEN_ALL
            firstBuzzAtMs = null
            buzzOrder.clear()
            cooldownEndsAtMs.clear()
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
            }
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

        return GameStateSnapshot(
            roomName = roomName,
            teamRedName = teamRedName,
            teamBlueName = teamBlueName,
            teamRedScoreUnits = teamRedScoreUnits,
            teamBlueScoreUnits = teamBlueScoreUnits,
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
            autoLockAfterTurn = autoLockAfterTurn,
            buzzOrder = buzzOrder.toList(),
            cooldowns = activeCooldowns,
            resultStatus = GameStateSnapshot.computeResultStatus(
                teamRedScoreUnits,
                teamBlueScoreUnits,
                targetThreshold
            ),
            serverTimestampMs = now,
            recentHistory = recentHistory.toList()
        )
    }
}
