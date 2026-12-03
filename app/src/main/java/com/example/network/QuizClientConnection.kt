package com.example.network

import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class PlayerConnectionHealth {
    CONNECTED,
    UPDATING,
    DISCONNECTED
}

data class RoomTeamInfo(
    val id: String,
    val name: String,
    val count: Int,
    val colorHex: String = "#FF3B5C"
)

data class RoomInfo(
    val roomName: String,
    val phase: String,
    val allowTeamSwitch: Boolean,
    val teams: List<RoomTeamInfo>,
    val mode: GameMode = GameMode.TEAMS,
    val teamCount: Int = 2
)

sealed class RoomInfoResult {
    data class Ok(val info: RoomInfo) : RoomInfoResult()
    data class Denied(val reason: String, val lockSec: Int) : RoomInfoResult()
    data object Unreachable : RoomInfoResult()
}

suspend fun fetchRoomInfo(host: String, port: Int, code: String): RoomInfoResult =
    fetchRoomInfoTcp(host, port, code)

class QuizClientConnection(
    private val timeProvider: TimeProvider = SystemTimeProvider,
    private val relayConnector: RelaySocketConnector = OkHttpRelaySocketConnector(timeProvider),
    private val lanPlatform: LanTransportPlatform = DefaultLanTransportPlatform
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Dedicated high-priority single-thread executor so BUZZ never queues behind coroutines
    private val hotWriteExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "MentemBuzzHotPath").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
        }
    }

    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _gameState = MutableStateFlow(GameStateSnapshot())
    val gameState: StateFlow<GameStateSnapshot> = _gameState.asStateFlow()

    private val _lastReceivedElapsedMs = MutableStateFlow(0L)
    val lastReceivedElapsedMs: StateFlow<Long> = _lastReceivedElapsedMs.asStateFlow()

    private val _isHostOffline = MutableStateFlow(false)
    val isHostOffline: StateFlow<Boolean> = _isHostOffline.asStateFlow()

    private val _isWakingRelay = MutableStateFlow(false)
    val isWakingRelay: StateFlow<Boolean> = _isWakingRelay.asStateFlow()

    private val _pressIgnoredEvent = MutableStateFlow(0L)
    val pressIgnoredEvent: StateFlow<Long> = _pressIgnoredEvent.asStateFlow()

    private val _connectionMode = MutableStateFlow(RoomConnectionMode.LAN)
    val connectionMode: StateFlow<RoomConnectionMode> = _connectionMode.asStateFlow()

    private val _measuredPingMs = MutableStateFlow<Long?>(null)
    val measuredPingMs: StateFlow<Long?> = _measuredPingMs.asStateFlow()

    private val _connectionHealth = MutableStateFlow(PlayerConnectionHealth.DISCONNECTED)
    val connectionHealth: StateFlow<PlayerConnectionHealth> = _connectionHealth.asStateFlow()

    private var connectionJob: Job? = null
    private var heartbeatJob: Job? = null
    private var clockSyncJob: Job? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var relaySocket: RelaySocket? = null
    private val writeLock = Any()

    @Volatile
    private var shouldKeepConnected = false

    @Volatile
    private var lastAnyMessageElapsedMs = 0L

    @Volatile
    private var hasEverConnectedInSession = false

    val clockOffsetNs = MutableStateFlow(0L)
    val bestRttMs = MutableStateFlow(0L)
    val syncQuality: String
        get() {
            val rtt = bestRttMs.value
            return when {
                rtt <= 0L -> "غير مزامن"
                rtt < 10L -> "ممتازة"
                rtt < 30L -> "جيدة"
                else -> "ضعيفة"
            }
        }

    private var savedHost: String? = null
    private var savedPort: Int = 0
    private var savedRelayUrl: String? = null
    private var savedCode: String = ""
    private var savedPlayerId: String? = null
    private var savedPlayerName: String? = null
    private var savedTeam: TeamSide = TeamSide.RED

    @Volatile
    private var seenEpoch = -1L
    @Volatile
    private var seenSeq = -1L

    fun connect(
        host: String,
        port: Int,
        code: String,
        playerId: String,
        playerName: String,
        team: TeamSide
    ) {
        disconnect()
        _connectionMode.value = RoomConnectionMode.LAN
        savedHost = host
        savedPort = port
        savedRelayUrl = null
        savedCode = code
        savedPlayerId = playerId
        savedPlayerName = playerName
        savedTeam = team
        hasEverConnectedInSession = false
        shouldKeepConnected = true
        _errorMessage.value = null
        _status.value = ConnectionStatus.CONNECTING
        _connectionHealth.value = PlayerConnectionHealth.UPDATING
        launchTcpLoop(host, port, playerId, playerName)
    }

    fun connectRelay(
        relayBaseUrl: String,
        code: String,
        playerId: String,
        playerName: String,
        team: TeamSide
    ) {
        disconnect()
        _connectionMode.value = RoomConnectionMode.ONLINE
        savedHost = null
        savedPort = 0
        savedRelayUrl = RelayHostLink.normalizeHttpBase(relayBaseUrl)
        savedCode = code
        savedPlayerId = playerId
        savedPlayerName = playerName
        savedTeam = team
        hasEverConnectedInSession = false
        shouldKeepConnected = true
        _errorMessage.value = null
        _status.value = ConnectionStatus.CONNECTING
        _connectionHealth.value = PlayerConnectionHealth.UPDATING
        launchRelayLoop(savedRelayUrl!!, playerId, playerName)
    }

    fun reconnectIfNeeded() {
        if (!shouldKeepConnected) return
        if (_status.value == ConnectionStatus.CONNECTED) {
            val last = lastAnyMessageElapsedMs
            if (last > 0L && timeProvider.elapsedRealtime() - last > GameConstants.CLIENT_STALE_TIMEOUT_MS) {
                if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                    runCatching { relaySocket?.close(1000, "stale") }
                } else {
                    closeSocketQuietly()
                }
            }
            return
        }
        val pid = savedPlayerId ?: return
        val pname = savedPlayerName ?: return
        if (connectionJob?.isActive == true) return
        _status.value = ConnectionStatus.CONNECTING
        _connectionHealth.value = PlayerConnectionHealth.UPDATING
        if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            val relay = savedRelayUrl ?: return
            launchRelayLoop(relay, pid, pname)
        } else {
            val host = savedHost ?: return
            launchTcpLoop(host, savedPort, pid, pname)
        }
    }

    fun forceReconnect() {
        val pid = savedPlayerId ?: return
        val pname = savedPlayerName ?: return
        heartbeatJob?.cancel()
        heartbeatJob = null
        clockSyncJob?.cancel()
        clockSyncJob = null
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
        runCatching { relaySocket?.close(1000, "manual_reconnect") }
        relaySocket = null

        shouldKeepConnected = true
        hasEverConnectedInSession = false
        _isHostOffline.value = false
        _errorMessage.value = null
        _measuredPingMs.value = null
        _status.value = ConnectionStatus.CONNECTING
        _connectionHealth.value = PlayerConnectionHealth.UPDATING

        if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            val relay = savedRelayUrl ?: return
            launchRelayLoop(relay, pid, pname)
        } else {
            val host = savedHost ?: return
            launchTcpLoop(host, savedPort, pid, pname)
        }
    }

    internal fun refreshConnectionHealth() {
        val statusNow = _status.value
        val next = when {
            statusNow == ConnectionStatus.DISCONNECTED || statusNow == ConnectionStatus.ERROR ->
                PlayerConnectionHealth.DISCONNECTED
            statusNow == ConnectionStatus.CONNECTING || _isHostOffline.value ->
                PlayerConnectionHealth.UPDATING
            else -> {
                val last = lastAnyMessageElapsedMs
                val ageMs = if (last > 0L) (timeProvider.elapsedRealtime() - last).coerceAtLeast(0L) else 0L
                if (ageMs > UPDATING_SILENCE_THRESHOLD_MS) {
                    PlayerConnectionHealth.UPDATING
                } else {
                    PlayerConnectionHealth.CONNECTED
                }
            }
        }
        _connectionHealth.value = next
    }

    private fun startClockSync(sendFn: (String) -> Boolean, sessionToken: Any) {
        clockSyncJob?.cancel()
        clockSyncJob = scope.launch {
            var sampleCount = 0
            while (isActive && shouldKeepConnected) {
                val stillValid = (sessionToken === writer) || (sessionToken === relaySocket)
                if (!stillValid) break
                val c0 = timeProvider.nanoTime()
                val syncJson = JSONObject()
                    .put("type", "SYNC")
                    .put("id", System.currentTimeMillis())
                    .put("c0", c0)
                    .toString()
                if (!sendFn(syncJson)) break
                sampleCount++
                delay(if (sampleCount <= 10) 80L else 15_000L)
            }
        }
    }

    private fun startHeartbeat(sendFn: (String) -> Boolean, sessionToken: Any) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var elapsedSincePingMs = 0L
            while (isActive && shouldKeepConnected) {
                delay(1_000L)
                val stillValid = (sessionToken === writer) || (sessionToken === relaySocket)
                if (!stillValid) break
                refreshConnectionHealth()
                val last = lastAnyMessageElapsedMs
                if (last > 0L && timeProvider.elapsedRealtime() - last > GameConstants.CLIENT_STALE_TIMEOUT_MS) {
                    if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                        runCatching { relaySocket?.close(1000, "stale") }
                    } else {
                        closeSocketQuietly()
                    }
                    break
                }
                elapsedSincePingMs += 1_000L
                if (elapsedSincePingMs >= 4_000L) {
                    elapsedSincePingMs = 0L
                    val pingPayload = JSONObject()
                        .put("type", "PING")
                        .put("ackSeq", seenSeq)
                        .put("epoch", seenEpoch)
                        .toString()
                    if (!sendFn(pingPayload)) break
                }
            }
        }
    }

    private fun launchTcpLoop(
        host: String,
        port: Int,
        playerId: String,
        playerName: String
    ) {
        connectionJob?.cancel()
        connectionJob = scope.launch {
            var retryCount = 0
            while (isActive && shouldKeepConnected) {
                var wifiHandle: LanSocketNetworkHandle? = null
                try {
                    wifiHandle = lanPlatform.acquireWifiNetwork()
                    val s = wifiHandle.createTcpSocket()
                    s.tcpNoDelay = true
                    s.keepAlive = true
                    s.soTimeout = GameConstants.CLIENT_STALE_TIMEOUT_MS.toInt()
                    s.connect(InetSocketAddress(host, port), 3500)
                    socket = s
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    writer = w

                    val joinJson = JSONObject()
                        .put("type", "JOIN")
                        .put("code", savedCode)
                        .put("playerId", playerId)
                        .put("name", playerName)
                        .put("team", savedTeam.name)
                        .toString()
                    sendTcpLineLocked(w, joinJson)

                    hasEverConnectedInSession = true
                    lastAnyMessageElapsedMs = timeProvider.elapsedRealtime()
                    _isHostOffline.value = false
                    _status.value = ConnectionStatus.CONNECTED
                    _errorMessage.value = null
                    refreshConnectionHealth()
                    retryCount = 0
                    seenEpoch = -1L
                    seenSeq = -1L

                    startHeartbeat({ line -> sendTcpLineLocked(w, line) }, w)
                    startClockSync({ line -> sendTcpLineLocked(w, line) }, w)

                    while (isActive && shouldKeepConnected) {
                        val line = r.readLine() ?: break
                        if (line.isBlank()) continue
                        if (!processInboundJson(line, playerId)) break
                    }
                } catch (_: Throwable) {
                    if (!shouldKeepConnected) break
                    retryCount++
                    if (!hasEverConnectedInSession && retryCount >= 2 && _status.value == ConnectionStatus.CONNECTING) {
                        _errorMessage.value = "تعذّر الاتصال بالغرفة ($host:$port). بعض شبكات الواي فاي بتمنع الأجهزة تشوف بعضها — تأكدوا إنكم على نفس الشبكة."
                        _status.value = ConnectionStatus.ERROR
                        _connectionHealth.value = PlayerConnectionHealth.DISCONNECTED
                        shouldKeepConnected = false
                        break
                    } else {
                        _status.value = ConnectionStatus.CONNECTING
                        _connectionHealth.value = PlayerConnectionHealth.UPDATING
                        delay((retryCount * 500L).coerceIn(700L, 1800L))
                    }
                } finally {
                    heartbeatJob?.cancel()
                    heartbeatJob = null
                    clockSyncJob?.cancel()
                    clockSyncJob = null
                    closeSocketQuietly()
                    wifiHandle?.release()
                    wifiHandle = null
                }
            }
            if (!shouldKeepConnected && _status.value != ConnectionStatus.CONNECTED) {
                refreshConnectionHealth()
            }
        }
    }

    private fun launchRelayLoop(
        relayBaseUrl: String,
        playerId: String,
        playerName: String
    ) {
        connectionJob?.cancel()
        connectionJob = scope.launch {
            val wsUrl = RelayHostLink.toWebSocketUrl(relayBaseUrl)
            var backoffMs = 500L
            val sessionStartMs = System.currentTimeMillis()
            while (isActive && shouldKeepConnected) {
                var closedOrFailed = false
                if (!hasEverConnectedInSession && System.currentTimeMillis() - sessionStartMs > 1_500L) {
                    _isWakingRelay.value = true
                }
                val doneLatch = java.util.concurrent.CountDownLatch(1)
                val rs = relayConnector.open(
                    wsUrl = wsUrl,
                    listener = object : RelaySocketListener {
                        override fun onOpen(socket: RelaySocket) {
                            relaySocket = socket
                            _isWakingRelay.value = false
                            _isHostOffline.value = false
                            seenEpoch = -1L
                            seenSeq = -1L
                            val joinJson = JSONObject()
                                .put("type", "JOIN")
                                .put("code", savedCode)
                                .put("playerId", playerId)
                                .put("name", playerName)
                                .put("team", savedTeam.name)
                                .toString()
                            socket.send(joinJson)
                            hasEverConnectedInSession = true
                            lastAnyMessageElapsedMs = timeProvider.elapsedRealtime()
                            _status.value = ConnectionStatus.CONNECTED
                            _errorMessage.value = null
                            refreshConnectionHealth()
                            backoffMs = 500L
                            startHeartbeat({ msg -> socket.send(msg) }, socket)
                            startClockSync({ msg -> socket.send(msg) }, socket)
                        }

                        override fun onMessage(text: String, receivedNs: Long) {
                            if (!processInboundJson(text, playerId, onHostBack = {
                                val rejoin = JSONObject()
                                    .put("type", "JOIN")
                                    .put("code", savedCode)
                                    .put("playerId", playerId)
                                    .put("name", playerName)
                                    .put("team", savedTeam.name)
                                    .toString()
                                relaySocket?.send(rejoin)
                            })) {
                                closedOrFailed = true
                                doneLatch.countDown()
                            }
                        }

                        override fun onClosed(reason: String) {
                            closedOrFailed = true
                            doneLatch.countDown()
                        }

                        override fun onFailure(error: String) {
                            closedOrFailed = true
                            doneLatch.countDown()
                        }
                    }
                )
                relaySocket = rs
                while (!closedOrFailed && isActive && shouldKeepConnected) {
                    if (doneLatch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS)) break
                }
                heartbeatJob?.cancel()
                clockSyncJob?.cancel()
                runCatching { relaySocket?.close(1000, "reconnect") }
                relaySocket = null
                if (!shouldKeepConnected) break
                _isHostOffline.value = false
                _status.value = ConnectionStatus.CONNECTING
                _connectionHealth.value = PlayerConnectionHealth.UPDATING
                if (!hasEverConnectedInSession &&
                    System.currentTimeMillis() - sessionStartMs >= GameConstants.RELAY_WARMUP_TIMEOUT_MS
                ) {
                    _isWakingRelay.value = false
                    _errorMessage.value = "مش قادرين نوصل للسيرفر — جرّب تاني"
                    _status.value = ConnectionStatus.ERROR
                    _connectionHealth.value = PlayerConnectionHealth.DISCONNECTED
                    shouldKeepConnected = false
                    break
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(8_000L)
            }
            if (!shouldKeepConnected && _status.value != ConnectionStatus.CONNECTED) {
                refreshConnectionHealth()
            }
        }
    }

    /**
     * Parses one inbound JSON envelope from either LAN TCP or Relay WS.
     * @return false when the session was permanently rejected/kicked and must stop.
     */
    internal fun processInboundJson(
        raw: String,
        playerId: String,
        onHostBack: () -> Unit = {}
    ): Boolean {
        val json = try { JSONObject(raw) } catch (_: Throwable) { return true }
        lastAnyMessageElapsedMs = timeProvider.elapsedRealtime()
        return when (json.optString("type")) {
            "STATE" -> {
                val payloadStr = json.optJSONObject("payload")?.toString()
                    ?: json.optJSONObject("state")?.toString()
                    ?: return true
                val snapshot = try {
                    GameStateSnapshot.fromJsonString(payloadStr)
                } catch (_: Throwable) {
                    return true
                }
                if (snapshot.epoch < seenEpoch || (snapshot.epoch == seenEpoch && snapshot.seq <= seenSeq)) {
                    return true
                }
                seenEpoch = snapshot.epoch
                seenSeq = snapshot.seq
                _isHostOffline.value = false
                snapshot.players.find { it.id == playerId }?.team?.let { savedTeam = it }
                _lastReceivedElapsedMs.value = lastAnyMessageElapsedMs
                _gameState.value = snapshot
                true
            }
            "SYNC_ACK" -> {
                handleSyncAck(json)
                true
            }
            "PRESS_IGNORED" -> {
                _pressIgnoredEvent.value = _pressIgnoredEvent.value + 1L
                true
            }
            "HOST_OFFLINE" -> {
                _isHostOffline.value = true
                refreshConnectionHealth()
                true
            }
            "HOST_BACK" -> {
                _isHostOffline.value = false
                refreshConnectionHealth()
                onHostBack()
                true
            }
            "PING" -> {
                val pong = JSONObject().put("type", "PONG").apply {
                    if (json.has("id") && !json.isNull("id")) put("id", json.opt("id"))
                }.toString()
                if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                    relaySocket?.send(pong)
                } else {
                    writer?.let { sendTcpLineLocked(it, pong) }
                }
                refreshConnectionHealth()
                true
            }
            "PONG" -> {
                refreshConnectionHealth()
                true
            }
            "DENIED" -> {
                val reason = json.optString("reason")
                val lockSec = json.optInt("lockSec", 60)
                _errorMessage.value = mapDeniedReasonToArabic(reason, lockSec)
                shouldKeepConnected = false
                _status.value = ConnectionStatus.ERROR
                _connectionHealth.value = PlayerConnectionHealth.DISCONNECTED
                false
            }
            "KICKED" -> {
                _errorMessage.value = mapDeniedReasonToArabic("KICKED")
                shouldKeepConnected = false
                _status.value = ConnectionStatus.ERROR
                _connectionHealth.value = PlayerConnectionHealth.DISCONNECTED
                false
            }
            else -> {
                refreshConnectionHealth()
                true
            }
        }
    }

    private fun handleSyncAck(json: JSONObject) {
        try {
            val c3 = timeProvider.nanoTime()
            val c0 = json.optLong("c0", 0L)
            val h1 = json.optLong("h1", 0L)
            val h2 = json.optLong("h2", 0L)
            if (c0 <= 0L || h1 <= 0L || h2 <= 0L) return
            val rtt = (c3 - c0) - (h2 - h1)
            val offset = ((h1 - c0) + (h2 - c3)) / 2
            if (rtt >= 0L) {
                val rttMs = rtt / 1_000_000L
                _measuredPingMs.value = rttMs
                val currentBest = bestRttMs.value
                if (currentBest == 0L || rttMs < currentBest) {
                    bestRttMs.value = rttMs
                    clockOffsetNs.value = offset
                }
            }
            refreshConnectionHealth()
        } catch (_: Throwable) {
        }
    }

    /**
     * Hot-path BUZZ sender: executes immediately on dedicated high-priority single thread,
     * never queuing behind Compose or general IO coroutine dispatchers.
     */
    fun sendBuzz(playerId: String, touchNs: Long? = null) {
        val offset = clockOffsetNs.value
        val tTouch = touchNs?.let { it + offset }
        val payload = JSONObject()
            .put("type", "BUZZ")
            .put("playerId", playerId)
            .apply {
                if (tTouch != null) put("tTouch", tTouch)
                if (touchNs != null) put("tClient", touchNs)
            }
            .toString()
        hotWriteExecutor.execute {
            if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                relaySocket?.send(payload)
            } else {
                writer?.let { sendTcpLineLocked(it, payload) }
            }
        }
    }

    fun changeTeam(playerId: String, team: TeamSide) {
        savedTeam = team
        scope.launch {
            val payload = JSONObject()
                .put("type", "CHANGE_TEAM")
                .put("playerId", playerId)
                .put("team", team.name)
                .toString()
            if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                relaySocket?.send(payload)
            } else {
                writer?.let { sendTcpLineLocked(it, payload) }
            }
        }
    }

    private fun sendTcpLineLocked(w: BufferedWriter, line: String): Boolean {
        return synchronized(writeLock) {
            try {
                w.write(line)
                w.newLine()
                w.flush()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun closeSocketQuietly() {
        writer = null
        runCatching { socket?.close() }
        socket = null
    }

    fun disconnect() {
        shouldKeepConnected = false
        hasEverConnectedInSession = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        clockSyncJob?.cancel()
        clockSyncJob = null
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
        runCatching { relaySocket?.close(1000, "disconnect") }
        relaySocket = null
        _lastReceivedElapsedMs.value = 0L
        lastAnyMessageElapsedMs = 0L
        seenEpoch = -1L
        seenSeq = -1L
        _isHostOffline.value = false
        _isWakingRelay.value = false
        _measuredPingMs.value = null
        _gameState.value = GameStateSnapshot()
        _errorMessage.value = null
        _status.value = ConnectionStatus.DISCONNECTED
        _connectionHealth.value = PlayerConnectionHealth.DISCONNECTED
    }

    companion object {
        const val UPDATING_SILENCE_THRESHOLD_MS = 4_500L
    }
}
