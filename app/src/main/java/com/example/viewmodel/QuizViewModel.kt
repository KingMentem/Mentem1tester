package com.example.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.BuzzerSoundEngine
import com.example.data.AppPreferences
import com.example.model.BuzzerGateMode
import com.example.model.BuzzerSoundStyle
import com.example.model.BuzzerVisualState
import com.example.model.ConnectedDeviceInfo
import com.example.model.ExpiryLockScope
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.MatchHistoryRecord
import com.example.model.MatchPhase
import com.example.model.ResponderOutcome
import com.example.model.RoomConnectionMode
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.model.TieResolutionAction
import com.example.network.AndroidLanTransportPlatform
import com.example.network.ConnectionStatus
import com.example.network.DiscoveryLookupResult
import com.example.network.HostRoomService
import com.example.network.LanTransportPlatform
import com.example.network.PlayerConnectionHealth
import com.example.network.QuizClientConnection
import com.example.network.QuizGameEngine
import com.example.network.QuizHostServer
import com.example.network.RelayHostLink
import com.example.network.RelayHostStatus
import com.example.network.WebBuzzerServer
import com.example.network.lookupRoomAuto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RelayHealthState {
    IDLE,
    WAKING,
    READY,
    UNREACHABLE
}

data class BuzzerDisplayState(
    val visualState: BuzzerVisualState = BuzzerVisualState.READY_GRAY,
    val remainingMs: Long = 0L,
    val totalPhaseMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS
)

class QuizViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferences(application)
    val soundEngine = BuzzerSoundEngine(application)
    private val lanPlatform: LanTransportPlatform = AndroidLanTransportPlatform(application)
    private val hostServer = QuizHostServer(
        htmlProvider = {
            runCatching {
                application.assets.open("player.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrElse {
                WebBuzzerServer.loadBundledPlayerHtml()
            }
        }
    )
    private val clientConnection = QuizClientConnection(lanPlatform = lanPlatform)

    val localPlayerId: String = prefs.getOrCreatePlayerId()

    val savedPlayerName: String get() = prefs.playerName
    val savedRoomName: String get() = prefs.roomName
    val savedGameMode: GameMode get() = prefs.gameMode
    val savedTeamCount: Int get() = prefs.teamCount
    val savedTeamNames: Map<TeamSide, String> get() = prefs.getAllTeamNames()
    val savedAnswerSec: Int get() = prefs.answerSec
    val savedCooldownSec: Int get() = prefs.cooldownSec
    val savedTargetThreshold: Int get() = prefs.targetThreshold
    val savedAiUrl: String get() = prefs.lastAiUrl
    val savedConnectionMode: RoomConnectionMode get() = prefs.connectionMode
    val savedRelayUrl: String get() = prefs.relayUrl

    private val _selectedSoundStyle = MutableStateFlow(prefs.soundStyle)
    val selectedSoundStyle: StateFlow<BuzzerSoundStyle> = _selectedSoundStyle.asStateFlow()

    private val _noAnimations = MutableStateFlow(prefs.noAnimations)
    val noAnimations: StateFlow<Boolean> = _noAnimations.asStateFlow()

    private val _refereeAudioEnabled = MutableStateFlow(prefs.refereeAudioEnabled)
    val refereeAudioEnabled: StateFlow<Boolean> = _refereeAudioEnabled.asStateFlow()

    private val _refereeAudioMuted = MutableStateFlow(prefs.refereeAudioMuted)
    val refereeAudioMuted: StateFlow<Boolean> = _refereeAudioMuted.asStateFlow()

    private val _matchHistory = MutableStateFlow(prefs.getMatchHistory())
    val matchHistory: StateFlow<List<MatchHistoryRecord>> = _matchHistory.asStateFlow()

    private val _latestRecordedMatch = MutableSharedFlow<MatchHistoryRecord>(extraBufferCapacity = 16)
    val latestRecordedMatch: SharedFlow<MatchHistoryRecord> = _latestRecordedMatch.asSharedFlow()

    private val _deletedMatchIdEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val deletedMatchIdEvents: SharedFlow<String> = _deletedMatchIdEvents.asSharedFlow()

    private val _clearedHistoryEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val clearedHistoryEvents: SharedFlow<Unit> = _clearedHistoryEvents.asSharedFlow()

    private val _profileChangedEvents = MutableSharedFlow<Pair<String, BuzzerSoundStyle>>(extraBufferCapacity = 16)
    val profileChangedEvents: SharedFlow<Pair<String, BuzzerSoundStyle>> = _profileChangedEvents.asSharedFlow()

    private val _savedRunningMatch = MutableStateFlow(prefs.getSavedRunningMatch())
    val savedRunningMatch: StateFlow<GameStateSnapshot?> = _savedRunningMatch.asStateFlow()

    private var currentMatchSessionId: String = "m_${System.currentTimeMillis()}"

    // Host (Referee) states
    val isHostRunning: StateFlow<Boolean> = hostServer.isRunning
    val hostGameState: StateFlow<GameStateSnapshot> = hostServer.gameState
    val hostLocalIp: StateFlow<String?> = hostServer.localIp
    val hostPort: StateFlow<Int> = hostServer.serverPort
    val hostWebPort: StateFlow<Int> = hostServer.webPort
    val hostCode: StateFlow<String> = hostServer.roomCode
    val hostConnectionMode: StateFlow<RoomConnectionMode> = hostServer.connectionMode
    val hostRelayUrl: StateFlow<String> = hostServer.relayUrl
    val hostRelayStatus: StateFlow<RelayHostStatus> = hostServer.relayStatus
    val hostRelayStatusMessage: StateFlow<String?> = hostServer.relayStatusMessage
    val hostConnectedDevices: StateFlow<List<ConnectedDeviceInfo>> = hostServer.connectedDevices

    private val _relayHealthState = MutableStateFlow(RelayHealthState.IDLE)
    val relayHealthState: StateFlow<RelayHealthState> = _relayHealthState.asStateFlow()

    private val _hostAnswerRemainingMs = MutableStateFlow(0L)
    val hostAnswerRemainingMs: StateFlow<Long> = _hostAnswerRemainingMs.asStateFlow()

    // Client (Player) states
    val clientGameState: StateFlow<GameStateSnapshot> = clientConnection.gameState
    val clientStatus: StateFlow<ConnectionStatus> = clientConnection.status
    val clientError: StateFlow<String?> = clientConnection.errorMessage
    val clientBestRttMs: StateFlow<Long> = clientConnection.bestRttMs
    val clientMeasuredPingMs: StateFlow<Long?> = clientConnection.measuredPingMs
    val clientConnectionHealth: StateFlow<PlayerConnectionHealth> = clientConnection.connectionHealth
    val clientIsHostOffline: StateFlow<Boolean> = clientConnection.isHostOffline
    val clientPressIgnoredEvent: StateFlow<Long> = clientConnection.pressIgnoredEvent
    val clientConnectionMode: StateFlow<RoomConnectionMode> = clientConnection.connectionMode

    private val _isCheckingRelayWakeup = MutableStateFlow(false)
    val isCheckingRelayWakeup: StateFlow<Boolean> = _isCheckingRelayWakeup.asStateFlow()

    private val _playerDisplay = MutableStateFlow(BuzzerDisplayState())
    val playerDisplay: StateFlow<BuzzerDisplayState> = _playerDisplay.asStateFlow()

    private val _isDeviceVolumeLow = MutableStateFlow(false)
    val isDeviceVolumeLow: StateFlow<Boolean> = _isDeviceVolumeLow.asStateFlow()

    private val practiceEngine = QuizGameEngine(
        initialRoomName = "وضع التجربة",
        initialRedName = "الفريق الأحمر",
        initialBlueName = "الفريق الأزرق",
        initialFairness = FairnessConfig(enabled = false)
    )
    private val practicePlayerId = "practice_me"
    private val _practiceState = MutableStateFlow(practiceEngine.snapshot())
    val practiceState: StateFlow<GameStateSnapshot> = _practiceState.asStateFlow()
    private val _practiceDisplay = MutableStateFlow(BuzzerDisplayState())
    val practiceDisplay: StateFlow<BuzzerDisplayState> = _practiceDisplay.asStateFlow()

    private var playerUiTickerJob: Job? = null
    private var practiceTickerJob: Job? = null
    private var hostAudioMonitorJob: Job? = null
    private var saveMatchDebounceJob: Job? = null
    private var relayHealthJob: Job? = null
    private var lastPersistedMatchFingerprint: GameStateSnapshot? = null
    private val practiceWakeChannel = Channel<Unit>(Channel.CONFLATED)

    private var lastObservedPlayerState: BuzzerVisualState = BuzzerVisualState.READY_GRAY
    private var playedStartForCurrentTurn = false
    private var playedTimeoutForCurrentTurn = false
    private var lastPlayerWarnSec = -1

    private var lastPracticeState: BuzzerVisualState = BuzzerVisualState.READY_GRAY
    private var lastPracticeWarnSec = -1

    init {
        refreshVolumeWarning()
        practiceEngine.registerOrReconnectPlayer(
            playerId = practicePlayerId,
            name = "أنت (تجربة)",
            team = TeamSide.RED,
            isManual = false
        )
        _practiceState.value = practiceEngine.snapshot()
    }

    fun refreshVolumeWarning() {
        _isDeviceVolumeLow.value = soundEngine.isVolumeMutedOrVeryLow()
    }

    fun savePlayerName(name: String) {
        val clean = name.trim()
        prefs.playerName = clean
        _profileChangedEvents.tryEmit(clean to _selectedSoundStyle.value)
    }

    fun applyCloudProfileDefaults(preferredPlayerName: String, soundStyle: BuzzerSoundStyle) {
        val clean = preferredPlayerName.trim()
        if (prefs.playerName.isBlank() && clean.isNotBlank()) {
            prefs.playerName = clean
        }
        if (prefs.soundStyle == BuzzerSoundStyle.CLASSIC && soundStyle != BuzzerSoundStyle.CLASSIC) {
            _selectedSoundStyle.value = soundStyle
            prefs.soundStyle = soundStyle
        }
    }

    fun saveAiUrl(url: String) {
        val clean = url.trim()
        if (clean.startsWith("https://www.google.com/") || clean.startsWith("https://google.com/")) {
            prefs.lastAiUrl = clean
        }
    }

    fun saveRelayUrl(url: String) {
        prefs.relayUrl = url
    }

    fun saveConnectionMode(mode: RoomConnectionMode) {
        prefs.connectionMode = mode
    }

    fun checkRelayHealth(relayUrl: String = prefs.relayUrl, onReadyCallback: (() -> Unit)? = null) {
        val clean = RelayHostLink.normalizeHttpBase(relayUrl)
        prefs.relayUrl = clean
        relayHealthJob?.cancel()
        relayHealthJob = viewModelScope.launch {
            _relayHealthState.value = RelayHealthState.WAKING
            val startMs = System.currentTimeMillis()
            var ok = false
            while (isActive && System.currentTimeMillis() - startMs < GameConstants.RELAY_WARMUP_TIMEOUT_MS) {
                if (RelayHostLink.checkHealth(clean, timeoutMs = 8_000L)) {
                    ok = true
                    break
                }
                if (onReadyCallback == null) {
                    // Passive home screen warmup check: try once more quickly then report UNREACHABLE
                    if (System.currentTimeMillis() - startMs > 12_000L) break
                }
                delay(2_000L)
            }
            _relayHealthState.value = if (ok) RelayHealthState.READY else RelayHealthState.UNREACHABLE
            if (ok) {
                onReadyCallback?.invoke()
            }
        }
    }

    fun selectSoundStyle(style: BuzzerSoundStyle, playPreview: Boolean = true) {
        _selectedSoundStyle.value = style
        prefs.soundStyle = style
        _profileChangedEvents.tryEmit(prefs.playerName to style)
        if (playPreview) {
            refreshVolumeWarning()
            soundEngine.playBuzzerStartSound(style)
        }
    }

    fun cycleSoundStyle() {
        val values = BuzzerSoundStyle.entries
        val next = values[(values.indexOf(_selectedSoundStyle.value) + 1) % values.size]
        selectSoundStyle(next, playPreview = true)
    }

    fun testBuzzerSound() {
        refreshVolumeWarning()
        soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
    }

    fun toggleNoAnimations() {
        val next = !_noAnimations.value
        _noAnimations.value = next
        prefs.noAnimations = next
    }

    fun toggleRefereeAudioEnabled() {
        val next = !_refereeAudioEnabled.value
        _refereeAudioEnabled.value = next
        prefs.refereeAudioEnabled = next
        if (next && !_refereeAudioMuted.value) {
            refreshVolumeWarning()
            soundEngine.playBuzzerStartSound(BuzzerSoundStyle.CLASSIC)
        }
    }

    fun toggleRefereeAudioMuted() {
        val next = !_refereeAudioMuted.value
        _refereeAudioMuted.value = next
        prefs.refereeAudioMuted = next
    }

    // ---- Referee Actions ----

    fun startRefereeRoom(
        roomName: String,
        mode: GameMode,
        teamCount: Int,
        teamNames: Map<TeamSide, String>,
        answerSec: Int = 5,
        cooldownSec: Int = 3,
        targetThreshold: Int = 10,
        connectionMode: RoomConnectionMode = prefs.connectionMode,
        relayUrl: String = prefs.relayUrl
    ) {
        val cleanRoom = roomName.trim().ifBlank { "غرفة المسابقة" }
        val cleanCount = teamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
        val normalizedNames = TeamSide.entries.associateWith { side ->
            teamNames[side]?.trim()?.takeIf { it.isNotBlank() }?.take(GameConstants.MAX_TEAM_NAME_LEN)
                ?: prefs.getTeamName(side)
        }
        val cleanRelay = RelayHostLink.normalizeHttpBase(relayUrl)

        saveMatchDebounceJob?.cancel()
        saveMatchDebounceJob = null
        lastPersistedMatchFingerprint = null
        _savedRunningMatch.value = null
        prefs.clearRunningMatch()

        prefs.roomName = cleanRoom
        prefs.gameMode = mode
        prefs.teamCount = cleanCount
        prefs.saveTeamNames(normalizedNames)
        prefs.answerSec = answerSec.coerceIn(3, 15)
        prefs.cooldownSec = cooldownSec.coerceIn(1, 10)
        prefs.targetThreshold = targetThreshold.coerceIn(5, 50)
        prefs.connectionMode = connectionMode
        prefs.relayUrl = cleanRelay
        currentMatchSessionId = "m_${System.currentTimeMillis()}"

        val baseFairness = prefs.getFairnessConfig()
        val effectiveFairness = if (connectionMode == RoomConnectionMode.LAN &&
            baseFairness.windowMs == GameConstants.DEFAULT_FAIRNESS_WINDOW_MS
        ) {
            baseFairness.copy(windowMs = GameConstants.LAN_FAIRNESS_WINDOW_MS)
        } else {
            baseFairness
        }

        hostServer.start(
            roomName = cleanRoom,
            mode = mode,
            teamCount = cleanCount,
            teamNames = normalizedNames,
            answerDurationMs = answerSec * 1000L,
            cooldownDurationMs = cooldownSec * 1000L,
            targetThreshold = targetThreshold,
            fairness = effectiveFairness,
            connectionMode = connectionMode,
            relayUrl = cleanRelay
        )
        hostServer.setExpiryLockScope(prefs.expiryLockScope)
        startHostMonitor()
    }

    fun restoreSavedRefereeMatch(): Boolean {
        val saved = _savedRunningMatch.value ?: prefs.getSavedRunningMatch() ?: return false
        saveMatchDebounceJob?.cancel()
        saveMatchDebounceJob = null
        lastPersistedMatchFingerprint = null
        _savedRunningMatch.value = null

        prefs.roomName = saved.roomName.trim().ifBlank { "غرفة المسابقة" }
        prefs.gameMode = saved.mode
        prefs.teamCount = saved.teamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
        prefs.saveTeamNames(saved.teamNames)
        prefs.answerSec = (saved.answerDurationMs / 1000L).toInt().coerceIn(3, 15)
        prefs.cooldownSec = (saved.cooldownDurationMs / 1000L).toInt().coerceIn(1, 10)
        prefs.targetThreshold = saved.targetThreshold.coerceIn(5, 50)
        currentMatchSessionId = "m_${System.currentTimeMillis()}"

        hostServer.startFromSavedSnapshot(
            saved = saved,
            connectionMode = prefs.connectionMode,
            relayUrl = prefs.relayUrl
        )
        startHostMonitor()
        return true
    }

    fun dismissSavedRefereeMatch() {
        saveMatchDebounceJob?.cancel()
        saveMatchDebounceJob = null
        lastPersistedMatchFingerprint = null
        prefs.clearRunningMatch()
        _savedRunningMatch.value = null
    }

    private fun scheduleDebouncedMatchSave(snap: GameStateSnapshot) {
        val fingerprint = snap.copy(seq = 0L, serverTimestampMs = 0L)
        if (fingerprint == lastPersistedMatchFingerprint) return
        saveMatchDebounceJob?.cancel()
        saveMatchDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1_000L)
            if (!hostServer.isRunning.value) return@launch
            val latest = hostServer.gameState.value
            prefs.saveRunningMatch(latest)
            lastPersistedMatchFingerprint = latest.copy(seq = 0L, serverTimestampMs = 0L)
        }
    }

    private fun startHostMonitor() {
        hostAudioMonitorJob?.cancel()
        hostAudioMonitorJob = viewModelScope.launch {
            var prevActiveId: String? = null
            var prevWarnSec = -1
            var lastServiceKey = ""

            combine(
                hostServer.gameState,
                hostServer.roomCode,
                hostServer.stateUpdatedAtElapsedMs
            ) { snap, code, updatedAt ->
                Triple(snap, code, updatedAt)
            }.collectLatest { (snap, code, updatedAt) ->
                val serviceKey = "${snap.roomName}|$code|${snap.players.size}"
                if (hostServer.isRunning.value && serviceKey != lastServiceKey) {
                    lastServiceKey = serviceKey
                    HostRoomService.startOrUpdate(
                        context = getApplication(),
                        roomName = snap.roomName,
                        roomCode = code,
                        playerCount = snap.players.size
                    )
                }

                if (hostServer.isRunning.value) {
                    scheduleDebouncedMatchSave(snap)
                }

                val audioOn = _refereeAudioEnabled.value && !_refereeAudioMuted.value
                val activeId = snap.activeResponderId
                val endedId = prevActiveId
                if (activeId != null && activeId != endedId && snap.matchPhase == MatchPhase.IN_MATCH) {
                    prevWarnSec = -1
                    if (audioOn) {
                        soundEngine.playBuzzerStartSound(BuzzerSoundStyle.CLASSIC)
                    }
                } else if (activeId == null && endedId != null) {
                    if ((snap.cooldowns.containsKey(endedId) || snap.isExpiredUnjudged(endedId)) && audioOn) {
                        soundEngine.playTimeUpSound()
                    }
                    prevWarnSec = -1
                } else if (activeId == null) {
                    prevWarnSec = -1
                }
                prevActiveId = activeId

                if (snap.matchPhase == MatchPhase.IN_MATCH && snap.resultStatus.isGameOver) {
                    recordCurrentMatchToHistoryIfNeeded(snap, forceIfScored = true)
                }

                if (activeId == null || snap.answerRemainingMs <= 0L) {
                    _hostAnswerRemainingMs.value = 0L
                    return@collectLatest
                }

                val baseElapsed = if (updatedAt > 0L) updatedAt else SystemClock.elapsedRealtime()
                var lastTenths = -1L
                while (isActive) {
                    val delta = (SystemClock.elapsedRealtime() - baseElapsed).coerceAtLeast(0L)
                    val rem = (snap.answerRemainingMs - delta).coerceAtLeast(0L)
                    val tenths = (rem + 99L) / 100L
                    if (tenths != lastTenths) {
                        lastTenths = tenths
                        _hostAnswerRemainingMs.value = rem
                    }
                    if (rem in 1L..2000L) {
                        val secCeil = ((rem + 999L) / 1000L).toInt()
                        if (secCeil in 1..2 && secCeil != prevWarnSec) {
                            prevWarnSec = secCeil
                            if (_refereeAudioEnabled.value && !_refereeAudioMuted.value) {
                                soundEngine.playCountdownWarningBeep()
                            }
                        }
                    }
                    if (rem <= 0L) break
                    delay(80L)
                }
            }
        }
    }

    fun stopRefereeRoom(clearSavedMatch: Boolean = true) {
        saveMatchDebounceJob?.cancel()
        saveMatchDebounceJob = null
        if (clearSavedMatch) {
            lastPersistedMatchFingerprint = null
            prefs.clearRunningMatch()
            _savedRunningMatch.value = null
        } else if (hostServer.isRunning.value) {
            prefs.saveRunningMatch(hostGameState.value)
        }
        recordCurrentMatchToHistoryIfNeeded(hostGameState.value, forceIfScored = true)
        hostAudioMonitorJob?.cancel()
        hostAudioMonitorJob = null
        hostServer.stop()
        HostRoomService.stop(getApplication())
    }

    fun refreshHostIp() {
        hostServer.refreshLocalIp()
    }

    fun regenerateRoomCode() {
        hostServer.regenerateCode()
    }

    fun currentHostShareLink(): String = hostServer.currentShareLink()

    fun setAllowTeamSwitch(enabled: Boolean) {
        hostServer.setAllowTeamSwitch(enabled)
    }

    fun judgePlayerAndTeamUnits(playerId: String, deltaUnits: Int) {
        hostServer.adjustPlayerAndTeamScoreUnits(playerId, deltaUnits)
    }

    fun judgeResponder(
        playerId: String,
        outcome: ResponderOutcome,
        customDeltaUnits: Int? = null
    ) {
        hostServer.judgeResponder(playerId, outcome, customDeltaUnits)
    }

    fun dismissBuzz() {
        hostServer.dismissBuzz()
    }

    fun setQuestionNumber(number: Int) {
        hostServer.setQuestionNumber(number)
    }

    fun setExpiryLockScope(scope: ExpiryLockScope) {
        prefs.expiryLockScope = scope
        hostServer.setExpiryLockScope(scope)
    }

    fun assignContributionFromTeamPool(playerId: String, deltaUnits: Int): Boolean =
        hostServer.assignContributionFromTeamPool(playerId, deltaUnits)

    fun splitPointsAcrossPlayers(
        team: TeamSide,
        playerIds: List<String>,
        totalUnits: Int,
        addToTeamScore: Boolean
    ): Boolean = hostServer.splitPointsAcrossPlayers(team, playerIds, totalUnits, addToTeamScore)

    fun adjustTeamScoreOnlyUnits(team: TeamSide, deltaUnits: Int) {
        hostServer.adjustTeamOnlyScoreUnits(team, deltaUnits)
    }

    fun adjustTeamScoreOnly(team: TeamSide, deltaPoints: Int) {
        hostServer.adjustTeamOnlyScoreUnits(team, deltaPoints * ScoreMath.SCALE)
    }

    fun undoLastScore() {
        hostServer.undoLastScore()
    }

    fun nextQuestion() {
        hostServer.nextQuestion()
    }

    fun cancelActiveTurn() {
        hostServer.cancelActiveTurn()
    }

    fun setPointMultiplier(multiplier: Int) {
        hostServer.setPointMultiplier(multiplier)
    }

    fun setBlockWrongPlayerForRound(enabled: Boolean) {
        hostServer.setBlockWrongPlayerForRound(enabled)
    }

    fun setGateMode(mode: BuzzerGateMode, allowedTeams: Set<TeamSide> = emptySet()) {
        hostServer.setGateMode(mode, allowedTeams)
    }

    fun setAutoLockAfterTurn(enabled: Boolean) {
        hostServer.setAutoLockAfterTurn(enabled)
    }

    fun lockOutTeamForSteal(wrongTeam: TeamSide) {
        hostServer.lockOutTeamForSteal(wrongTeam)
    }

    fun resetMatch() {
        recordCurrentMatchToHistoryIfNeeded(hostGameState.value, forceIfScored = true)
        currentMatchSessionId = "m_${System.currentTimeMillis()}"
        hostServer.resetMatch()
    }

    fun updateLiveMatchRules(answerSec: Int, cooldownSec: Int, targetThreshold: Int) {
        val cleanAnswer = answerSec.coerceIn(3, 15)
        val cleanCooldown = cooldownSec.coerceIn(1, 10)
        val cleanThreshold = targetThreshold.coerceIn(5, 50)
        prefs.answerSec = cleanAnswer
        prefs.cooldownSec = cleanCooldown
        prefs.targetThreshold = cleanThreshold
        hostServer.updateMatchRules(cleanAnswer, cleanCooldown, cleanThreshold)
    }

    fun updateLiveTeamNames(names: Map<TeamSide, String>) {
        prefs.saveTeamNames(names)
        hostServer.updateTeamNames(names)
    }

    fun setFairnessConfig(windowMs: Long, tieMs: Long, enabled: Boolean) {
        val norm = FairnessConfig(windowMs = windowMs, tieMs = tieMs, enabled = enabled).normalized()
        prefs.saveFairnessConfig(norm)
        hostServer.setFairnessConfig(norm.windowMs, norm.tieMs, norm.enabled)
    }

    fun resolveTie(action: TieResolutionAction, playerId: String? = null) {
        hostServer.resolveTie(action, playerId)
    }

    fun setLobbyModeAndTeamCount(mode: GameMode, teamCount: Int): Boolean {
        val cleanCount = teamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
        val ok = hostServer.setLobbyModeAndTeamCount(mode, cleanCount)
        if (ok) {
            prefs.gameMode = mode
            prefs.teamCount = cleanCount
        }
        return ok
    }

    private fun recordCurrentMatchToHistoryIfNeeded(
        snap: GameStateSnapshot,
        forceIfScored: Boolean
    ) {
        val hasScoreActivity = snap.teamScoresUnits.values.any { it != 0 } ||
            snap.players.any { it.contributionUnits != 0 || it.contributionCount > 0 } ||
            snap.recentHistory.isNotEmpty()
        if (!snap.resultStatus.isGameOver && !(forceIfScored && hasScoreActivity)) return
        val record = MatchHistoryRecord.fromSnapshot(
            sessionId = currentMatchSessionId,
            snapshot = snap
        )
        _matchHistory.value = prefs.upsertMatchHistory(record)
        _latestRecordedMatch.tryEmit(record)
    }

    fun deleteMatchHistoryItem(id: String) {
        _matchHistory.value = prefs.deleteMatchHistory(id)
        _deletedMatchIdEvents.tryEmit(id)
    }

    fun clearMatchHistory() {
        _matchHistory.value = prefs.clearMatchHistory()
        _clearedHistoryEvents.tryEmit(Unit)
    }

    fun startMatch() {
        hostServer.startMatch()
    }

    fun returnToLobby() {
        hostServer.returnToLobby()
    }

    fun shuffleBalanceTeams() {
        hostServer.shuffleBalanceTeams()
    }

    fun addManualPlayer(name: String, team: TeamSide) {
        hostServer.addManualPlayer(name, team)
    }

    fun movePlayerTeam(playerId: String, team: TeamSide) {
        hostServer.movePlayerTeam(playerId, team)
    }

    fun swapPlayersTeams(playerAId: String, playerBId: String): Boolean =
        hostServer.swapPlayersTeams(playerAId, playerBId)

    fun removePlayer(playerId: String) {
        hostServer.removePlayer(playerId)
    }

    fun resyncAllDevices() {
        hostServer.resyncAllDevices()
    }

    // ---- Player Discovery & Connection ----

    fun reconnectClientIfNeeded() {
        clientConnection.reconnectIfNeeded()
    }

    fun reconnectClientNow() {
        clientConnection.forceReconnect()
    }

    suspend fun checkRoomByCode(
        code: String,
        manualHostInput: String? = null
    ): DiscoveryLookupResult {
        _isCheckingRelayWakeup.value = false
        return try {
            lookupRoomAuto(
                code = code.trim(),
                relayBaseUrl = prefs.relayUrl,
                manualHostInput = manualHostInput,
                lanPlatform = lanPlatform,
                onRelayWakingUp = { waking -> _isCheckingRelayWakeup.value = waking }
            )
        } finally {
            _isCheckingRelayWakeup.value = false
        }
    }

    fun joinRoom(host: String, port: Int, code: String, playerName: String, team: TeamSide) {
        resetPlayerAudioTracking()
        refreshVolumeWarning()
        val cleanName = playerName.trim().ifBlank { "لاعب" }
        prefs.playerName = cleanName
        clientConnection.connect(
            host = host,
            port = port,
            code = code.trim(),
            playerId = localPlayerId,
            playerName = cleanName,
            team = team
        )
        startPlayerUiTicker()
    }

    fun joinRelayRoom(relayUrl: String, code: String, playerName: String, team: TeamSide) {
        resetPlayerAudioTracking()
        refreshVolumeWarning()
        val cleanName = playerName.trim().ifBlank { "لاعب" }
        prefs.playerName = cleanName
        clientConnection.connectRelay(
            relayBaseUrl = relayUrl,
            code = code.trim(),
            playerId = localPlayerId,
            playerName = cleanName,
            team = team
        )
        startPlayerUiTicker()
    }

    val clientSyncQuality: String
        get() = clientConnection.syncQuality

    fun leaveRoom() {
        playerUiTickerJob?.cancel()
        playerUiTickerJob = null
        clientConnection.disconnect()
        resetPlayerAudioTracking()
    }

    fun pressPlayerBuzzer(touchNs: Long? = null) {
        val current = _playerDisplay.value.visualState
        val snap = clientGameState.value
        if (snap.matchPhase == MatchPhase.IN_MATCH &&
            current == BuzzerVisualState.READY_GRAY &&
            !snap.resultStatus.isGameOver &&
            snap.techTie.isEmpty() &&
            !clientIsHostOffline.value
        ) {
            clientConnection.sendBuzz(localPlayerId, touchNs)
        }
    }

    fun switchMyTeam(team: TeamSide) {
        clientConnection.changeTeam(localPlayerId, team)
    }

    private fun resetPlayerAudioTracking() {
        lastObservedPlayerState = BuzzerVisualState.READY_GRAY
        playedStartForCurrentTurn = false
        playedTimeoutForCurrentTurn = false
        lastPlayerWarnSec = -1
        _playerDisplay.value = BuzzerDisplayState()
    }

    private fun startPlayerUiTicker() {
        playerUiTickerJob?.cancel()
        playerUiTickerJob = viewModelScope.launch {
            combine(clientGameState, clientConnection.lastReceivedElapsedMs) { snap, receivedAt ->
                snap to receivedAt
            }.collectLatest { (snap, receivedAt) ->
                var lastEmittedState: BuzzerVisualState? = null
                var lastEmittedTenths = -1L

                while (isActive) {
                    val delta = if (receivedAt > 0L) {
                        (SystemClock.elapsedRealtime() - receivedAt).coerceIn(0L, 35_000L)
                    } else {
                        0L
                    }

                    val (effectiveState, effectiveRem) = snap.visualStateForPlayer(localPlayerId, delta)

                    if (effectiveState == BuzzerVisualState.ANSWERING_GREEN &&
                        lastObservedPlayerState != BuzzerVisualState.ANSWERING_GREEN
                    ) {
                        lastPlayerWarnSec = -1
                        if (!playedStartForCurrentTurn) {
                            playedStartForCurrentTurn = true
                            playedTimeoutForCurrentTurn = false
                            soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
                        }
                    } else if (effectiveState == BuzzerVisualState.ANSWERING_GREEN && effectiveRem in 1L..2000L) {
                        val secCeil = ((effectiveRem + 999L) / 1000L).toInt()
                        if (secCeil in 1..2 && secCeil != lastPlayerWarnSec) {
                            lastPlayerWarnSec = secCeil
                            soundEngine.playCountdownWarningBeep()
                        }
                    } else if ((effectiveState == BuzzerVisualState.COOLDOWN_RED || snap.isExpiredUnjudged(localPlayerId)) &&
                        lastObservedPlayerState == BuzzerVisualState.ANSWERING_GREEN
                    ) {
                        lastPlayerWarnSec = -1
                        if (!playedTimeoutForCurrentTurn) {
                            playedTimeoutForCurrentTurn = true
                            soundEngine.playTimeUpSound()
                        }
                    } else if (effectiveState == BuzzerVisualState.READY_GRAY ||
                        effectiveState == BuzzerVisualState.LOCKED_RED
                    ) {
                        playedStartForCurrentTurn = false
                        lastPlayerWarnSec = -1
                        if (effectiveState == BuzzerVisualState.READY_GRAY) {
                            playedTimeoutForCurrentTurn = false
                        }
                    }

                    lastObservedPlayerState = effectiveState
                    val totalPhase = when (effectiveState) {
                        BuzzerVisualState.ANSWERING_GREEN -> snap.answerDurationMs
                        BuzzerVisualState.COOLDOWN_RED -> snap.cooldownDurationMs
                        BuzzerVisualState.LOCKED_RED -> snap.answerDurationMs
                        BuzzerVisualState.READY_GRAY -> 0L
                    }
                    val remTenths = (effectiveRem + 99L) / 100L
                    if (effectiveState != lastEmittedState || remTenths != lastEmittedTenths) {
                        lastEmittedState = effectiveState
                        lastEmittedTenths = remTenths
                        _playerDisplay.value = BuzzerDisplayState(
                            visualState = effectiveState,
                            remainingMs = effectiveRem,
                            totalPhaseMs = totalPhase
                        )
                    }

                    val hasActiveTimer = effectiveRem > 0L ||
                        snap.activeResponderId != null ||
                        snap.cooldowns.isNotEmpty()
                    if (!hasActiveTimer) {
                        break
                    }
                    delay(70L)
                }
            }
        }
    }

    // ---- Practice Mode ----

    fun startPracticeMode() {
        refreshVolumeWarning()
        lastPracticeState = BuzzerVisualState.READY_GRAY
        lastPracticeWarnSec = -1
        practiceEngine.resetMatch(keepPlayers = true)
        _practiceState.value = practiceEngine.snapshot()
        _practiceDisplay.value = BuzzerDisplayState()

        practiceTickerJob?.cancel()
        practiceTickerJob = viewModelScope.launch {
            var lastNormalizedSnap = _practiceState.value.copy(serverTimestampMs = 0L, seq = 0L)
            var lastEmittedVis: BuzzerVisualState? = null
            var lastEmittedTenths = -1L

            while (isActive) {
                val (transitioned, snap) = practiceEngine.tick()
                val active = practiceEngine.hasActiveTimers()
                val normalized = snap.copy(serverTimestampMs = 0L, seq = 0L)
                if (transitioned || normalized != lastNormalizedSnap) {
                    lastNormalizedSnap = normalized
                    _practiceState.value = snap
                }
                val (vis, rem) = snap.visualStateForPlayer(practicePlayerId, 0L)

                if (vis == BuzzerVisualState.ANSWERING_GREEN &&
                    lastPracticeState != BuzzerVisualState.ANSWERING_GREEN
                ) {
                    lastPracticeWarnSec = -1
                    soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
                } else if (vis == BuzzerVisualState.ANSWERING_GREEN && rem in 1L..2000L) {
                    val secCeil = ((rem + 999L) / 1000L).toInt()
                    if (secCeil in 1..2 && secCeil != lastPracticeWarnSec) {
                        lastPracticeWarnSec = secCeil
                        soundEngine.playCountdownWarningBeep()
                    }
                } else if (vis == BuzzerVisualState.COOLDOWN_RED &&
                    lastPracticeState == BuzzerVisualState.ANSWERING_GREEN
                ) {
                    lastPracticeWarnSec = -1
                    soundEngine.playTimeUpSound()
                } else if (vis != BuzzerVisualState.ANSWERING_GREEN) {
                    lastPracticeWarnSec = -1
                }
                lastPracticeState = vis

                val total = when (vis) {
                    BuzzerVisualState.ANSWERING_GREEN -> snap.answerDurationMs
                    BuzzerVisualState.COOLDOWN_RED -> snap.cooldownDurationMs
                    BuzzerVisualState.LOCKED_RED -> snap.answerDurationMs
                    BuzzerVisualState.READY_GRAY -> 0L
                }
                val tenths = (rem + 99L) / 100L
                if (vis != lastEmittedVis || tenths != lastEmittedTenths) {
                    lastEmittedVis = vis
                    lastEmittedTenths = tenths
                    _practiceDisplay.value = BuzzerDisplayState(vis, rem, total)
                }
                if (active) {
                    delay(70L)
                } else {
                    practiceWakeChannel.receive()
                }
            }
        }
    }

    fun stopPracticeMode() {
        practiceTickerJob?.cancel()
        practiceTickerJob = null
    }

    fun pressPracticeBuzzer() {
        val (accepted, snap) = practiceEngine.buzz(practicePlayerId)
        _practiceState.value = snap
        if (accepted && lastPracticeState != BuzzerVisualState.ANSWERING_GREEN) {
            lastPracticeState = BuzzerVisualState.ANSWERING_GREEN
            lastPracticeWarnSec = -1
            soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
            _practiceDisplay.value = BuzzerDisplayState(
                visualState = BuzzerVisualState.ANSWERING_GREEN,
                remainingMs = snap.answerDurationMs,
                totalPhaseMs = snap.answerDurationMs
            )
            practiceWakeChannel.trySend(Unit)
        }
    }

    fun practiceAdjustScore(delta: Int) {
        _practiceState.value = practiceEngine.adjustPlayerAndTeamScore(practicePlayerId, delta)
        practiceWakeChannel.trySend(Unit)
    }

    fun practiceReset() {
        lastPracticeState = BuzzerVisualState.READY_GRAY
        lastPracticeWarnSec = -1
        _practiceState.value = practiceEngine.resetMatch(keepPlayers = true)
        _practiceDisplay.value = BuzzerDisplayState()
        practiceWakeChannel.trySend(Unit)
    }

    fun shutdownForSignOut() {
        leaveRoom()
        stopPracticeMode()
        stopRefereeRoom(clearSavedMatch = false)
    }

    override fun onCleared() {
        super.onCleared()
        leaveRoom()
        stopPracticeMode()
        stopRefereeRoom(clearSavedMatch = false)
        soundEngine.release()
    }
}
