package com.example.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.BuzzerSoundEngine
import com.example.model.BuzzerGateMode
import com.example.model.BuzzerSoundStyle
import com.example.model.BuzzerVisualState
import com.example.model.GameConstants
import com.example.model.GameStateSnapshot
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.network.ConnectionStatus
import com.example.network.DiscoveredRoom
import com.example.network.NsdDiscoveryHelper
import com.example.network.QuizClientConnection
import com.example.network.QuizGameEngine
import com.example.network.QuizHostServer
import com.example.network.RoomCodeUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class BuzzerDisplayState(
    val visualState: BuzzerVisualState = BuzzerVisualState.READY_GRAY,
    val remainingMs: Long = 0L,
    val totalPhaseMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS
)

class QuizViewModel(application: Application) : AndroidViewModel(application) {

    val soundEngine = BuzzerSoundEngine(application)
    private val nsdHelper = NsdDiscoveryHelper(application)
    private val hostServer = QuizHostServer(nsdHelper)
    private val clientConnection = QuizClientConnection()

    val localPlayerId: String = "p_${UUID.randomUUID().toString().replace("-", "").take(10)}"

    // Sound style preference (plays ONLY on this player's device)
    private val _selectedSoundStyle = MutableStateFlow(BuzzerSoundStyle.CLASSIC)
    val selectedSoundStyle: StateFlow<BuzzerSoundStyle> = _selectedSoundStyle.asStateFlow()

    // Discovery
    val discoveredRooms: StateFlow<List<DiscoveredRoom>> = nsdHelper.discoveredRooms
    val isScanningRooms: StateFlow<Boolean> = nsdHelper.isScanning

    // Host (Referee) states
    val hostGameState: StateFlow<GameStateSnapshot> = hostServer.gameState
    val hostLocalIp: StateFlow<String?> = hostServer.localIp
    val hostPort: StateFlow<Int> = hostServer.serverPort
    val hostWebPort: StateFlow<Int> = hostServer.webPort

    // Client (Player) states
    val clientGameState: StateFlow<GameStateSnapshot> = clientConnection.gameState
    val clientStatus: StateFlow<ConnectionStatus> = clientConnection.status
    val clientError: StateFlow<String?> = clientConnection.errorMessage

    private val _playerDisplay = MutableStateFlow(BuzzerDisplayState())
    val playerDisplay: StateFlow<BuzzerDisplayState> = _playerDisplay.asStateFlow()

    private val _isDeviceVolumeLow = MutableStateFlow(false)
    val isDeviceVolumeLow: StateFlow<Boolean> = _isDeviceVolumeLow.asStateFlow()

    // Practice mode states
    private val practiceEngine = QuizGameEngine(
        initialRoomName = "وضع التجربة",
        initialRedName = "الفريق الأحمر",
        initialBlueName = "الفريق الأزرق"
    )
    private val practicePlayerId = "practice_me"
    private val _practiceState = MutableStateFlow(practiceEngine.snapshot())
    val practiceState: StateFlow<GameStateSnapshot> = _practiceState.asStateFlow()
    private val _practiceDisplay = MutableStateFlow(BuzzerDisplayState())
    val practiceDisplay: StateFlow<BuzzerDisplayState> = _practiceDisplay.asStateFlow()

    private var playerUiTickerJob: Job? = null
    private var practiceTickerJob: Job? = null

    private var lastObservedPlayerState: BuzzerVisualState = BuzzerVisualState.READY_GRAY
    private var playedStartForCurrentTurn = false
    private var playedTimeoutForCurrentTurn = false

    private var lastPracticeState: BuzzerVisualState = BuzzerVisualState.READY_GRAY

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

    fun selectSoundStyle(style: BuzzerSoundStyle, playPreview: Boolean = true) {
        _selectedSoundStyle.value = style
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

    // ---- Referee Actions ----

    fun startRefereeRoom(
        roomName: String,
        redTeamName: String,
        blueTeamName: String,
        answerSec: Int = 5,
        cooldownSec: Int = 3,
        targetThreshold: Int = 10
    ) {
        hostServer.start(
            roomName = roomName.ifBlank { "غرفة المسابقة" },
            redTeamName = redTeamName.ifBlank { "الفريق الأحمر" },
            blueTeamName = blueTeamName.ifBlank { "الفريق الأزرق" },
            answerDurationMs = answerSec * 1000L,
            cooldownDurationMs = cooldownSec * 1000L,
            targetThreshold = targetThreshold
        )
    }

    fun stopRefereeRoom() {
        hostServer.stop()
    }

    fun refreshHostIp() {
        hostServer.refreshLocalIp()
    }

    fun judgePlayerAndTeamUnits(playerId: String, deltaUnits: Int) {
        hostServer.adjustPlayerAndTeamScoreUnits(playerId, deltaUnits)
    }

    fun judgePlayerAndTeam(playerId: String, deltaPoints: Int) {
        hostServer.adjustPlayerAndTeamScoreUnits(playerId, deltaPoints * ScoreMath.SCALE)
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

    fun resetBuzzers() {
        hostServer.resetBuzzers()
    }

    fun setGateMode(mode: BuzzerGateMode) {
        hostServer.setGateMode(mode)
    }

    fun setAutoLockAfterTurn(enabled: Boolean) {
        hostServer.setAutoLockAfterTurn(enabled)
    }

    fun lockOutTeamForSteal(wrongTeam: TeamSide) {
        hostServer.lockOutTeamForSteal(wrongTeam)
    }

    fun clearStealLock() {
        hostServer.clearStealLock()
    }

    fun resetMatch() {
        hostServer.resetMatch()
    }

    fun addManualPlayer(name: String, team: TeamSide) {
        hostServer.addManualPlayer(name, team)
    }

    fun movePlayerTeam(playerId: String, team: TeamSide) {
        hostServer.movePlayerTeam(playerId, team)
    }

    fun removePlayer(playerId: String) {
        hostServer.removePlayer(playerId)
    }

    // ---- Player Discovery & Connection ----

    fun startRoomDiscovery() {
        nsdHelper.startDiscovery()
    }

    fun stopRoomDiscovery() {
        nsdHelper.stopDiscovery()
    }

    fun joinRoom(host: String, port: Int, playerName: String, team: TeamSide) {
        stopRoomDiscovery()
        resetPlayerAudioTracking()
        refreshVolumeWarning()
        clientConnection.connect(
            host = host,
            port = port,
            playerId = localPlayerId,
            playerName = playerName.trim().ifBlank { "لاعب" },
            team = team
        )
        startPlayerUiTicker()
    }

    fun joinRoomByCodeOrIp(codeOrIp: String, playerName: String, team: TeamSide): Boolean {
        val parsed = RoomCodeUtil.parseHostAndPort(codeOrIp) ?: return false
        joinRoom(parsed.first, parsed.second, playerName, team)
        return true
    }

    fun leaveRoom() {
        playerUiTickerJob?.cancel()
        playerUiTickerJob = null
        clientConnection.disconnect()
        resetPlayerAudioTracking()
    }

    fun pressPlayerBuzzer() {
        val current = _playerDisplay.value.visualState
        if (current == BuzzerVisualState.READY_GRAY && !clientGameState.value.resultStatus.isGameOver) {
            clientConnection.sendBuzz(localPlayerId)
        }
    }

    fun switchMyTeam(team: TeamSide) {
        clientConnection.changeTeam(localPlayerId, team)
    }

    private fun resetPlayerAudioTracking() {
        lastObservedPlayerState = BuzzerVisualState.READY_GRAY
        playedStartForCurrentTurn = false
        playedTimeoutForCurrentTurn = false
        _playerDisplay.value = BuzzerDisplayState()
    }

    private fun startPlayerUiTicker() {
        playerUiTickerJob?.cancel()
        playerUiTickerJob = viewModelScope.launch {
            while (isActive) {
                val snap = clientGameState.value
                val receivedAt = clientConnection.lastReceivedElapsedMs.value
                val delta = if (receivedAt > 0L) {
                    (SystemClock.elapsedRealtime() - receivedAt).coerceIn(0L, 35_000L)
                } else {
                    0L
                }

                val (effectiveState, effectiveRem) = snap.visualStateForPlayer(localPlayerId, delta)

                // Trigger audio ONLY on THIS player's phone!
                if (effectiveState == BuzzerVisualState.ANSWERING_GREEN &&
                    lastObservedPlayerState != BuzzerVisualState.ANSWERING_GREEN
                ) {
                    if (!playedStartForCurrentTurn) {
                        playedStartForCurrentTurn = true
                        playedTimeoutForCurrentTurn = false
                        soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
                    }
                } else if (effectiveState == BuzzerVisualState.COOLDOWN_RED &&
                    lastObservedPlayerState == BuzzerVisualState.ANSWERING_GREEN
                ) {
                    if (!playedTimeoutForCurrentTurn) {
                        playedTimeoutForCurrentTurn = true
                        soundEngine.playTimeUpSound()
                    }
                } else if (effectiveState == BuzzerVisualState.READY_GRAY ||
                    effectiveState == BuzzerVisualState.LOCKED_RED
                ) {
                    playedStartForCurrentTurn = false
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
                _playerDisplay.value = BuzzerDisplayState(
                    visualState = effectiveState,
                    remainingMs = effectiveRem,
                    totalPhaseMs = totalPhase
                )
                delay(33L)
            }
        }
    }

    // ---- Practice Mode ----

    fun startPracticeMode() {
        refreshVolumeWarning()
        lastPracticeState = BuzzerVisualState.READY_GRAY
        practiceEngine.resetMatch(keepPlayers = true)
        _practiceState.value = practiceEngine.snapshot()
        _practiceDisplay.value = BuzzerDisplayState()

        practiceTickerJob?.cancel()
        practiceTickerJob = viewModelScope.launch {
            while (isActive) {
                val (_, snap) = practiceEngine.tick()
                _practiceState.value = snap
                val (vis, rem) = snap.visualStateForPlayer(practicePlayerId, 0L)

                if (vis == BuzzerVisualState.ANSWERING_GREEN &&
                    lastPracticeState != BuzzerVisualState.ANSWERING_GREEN
                ) {
                    soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
                } else if (vis == BuzzerVisualState.COOLDOWN_RED &&
                    lastPracticeState == BuzzerVisualState.ANSWERING_GREEN
                ) {
                    soundEngine.playTimeUpSound()
                }
                lastPracticeState = vis

                val total = when (vis) {
                    BuzzerVisualState.ANSWERING_GREEN -> snap.answerDurationMs
                    BuzzerVisualState.COOLDOWN_RED -> snap.cooldownDurationMs
                    BuzzerVisualState.LOCKED_RED -> snap.answerDurationMs
                    BuzzerVisualState.READY_GRAY -> 0L
                }
                _practiceDisplay.value = BuzzerDisplayState(vis, rem, total)
                delay(33L)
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
            soundEngine.playBuzzerStartSound(_selectedSoundStyle.value)
            _practiceDisplay.value = BuzzerDisplayState(
                visualState = BuzzerVisualState.ANSWERING_GREEN,
                remainingMs = snap.answerDurationMs,
                totalPhaseMs = snap.answerDurationMs
            )
        }
    }

    fun practiceAdjustScore(delta: Int) {
        _practiceState.value = practiceEngine.adjustPlayerAndTeamScore(practicePlayerId, delta)
    }

    fun practiceReset() {
        lastPracticeState = BuzzerVisualState.READY_GRAY
        _practiceState.value = practiceEngine.resetMatch(keepPlayers = true)
        _practiceDisplay.value = BuzzerDisplayState()
    }

    override fun onCleared() {
        super.onCleared()
        leaveRoom()
        stopPracticeMode()
        stopRefereeRoom()
        nsdHelper.stopDiscovery()
        soundEngine.release()
    }
}
