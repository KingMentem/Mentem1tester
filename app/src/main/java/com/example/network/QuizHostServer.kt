package com.example.network

import com.example.model.BuzzerGateMode
import com.example.model.ExpiryLockScope
import com.example.model.FairnessConfig
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.MatchPhase
import com.example.model.ResponderOutcome
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.model.TieResolutionAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Authoritative host server running on the Referee's Android phone.
 *
 * Enforces ONE active transport per room:
 *  - [RoomConnectionMode.LAN]: TCP 8989 + HTTP/WS 8990 + UDP discovery 8991.
 *  - [RoomConnectionMode.ONLINE]: [RelayHostLink] over WebSocket ONLY (zero LAN sockets).
 */
class QuizHostServer(
    private val timeProvider: TimeProvider = SystemTimeProvider,
    htmlProvider: () -> String = { WebBuzzerServer.loadBundledPlayerHtml() },
    relayConnector: RelaySocketConnector = OkHttpRelaySocketConnector(timeProvider)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val engine = QuizGameEngine(initialMatchPhase = MatchPhase.LOBBY, timeProvider = timeProvider)
    val security = RoomSecurity()

    private val _gameState = MutableStateFlow(engine.snapshot())
    val gameState: StateFlow<GameStateSnapshot> = _gameState.asStateFlow()

    private val _serverPort = MutableStateFlow(GameConstants.SERVER_PORT)
    val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _roomCode = MutableStateFlow(security.code)
    val roomCode: StateFlow<String> = _roomCode.asStateFlow()

    private val _connectionMode = MutableStateFlow(RoomConnectionMode.ONLINE)
    val connectionMode: StateFlow<RoomConnectionMode> = _connectionMode.asStateFlow()

    private val _relayUrl = MutableStateFlow(GameConstants.DEFAULT_RELAY_URL)
    val relayUrl: StateFlow<String> = _relayUrl.asStateFlow()

    private val relayHostLink = RelayHostLink(timeProvider = timeProvider, connector = relayConnector)
    val relayStatus: StateFlow<RelayHostStatus> = relayHostLink.status
    val relayStatusMessage: StateFlow<String?> = relayHostLink.statusMessage

    private val webBuzzerServer = WebBuzzerServer(
        engine = engine,
        security = security,
        onStateMutated = { snap -> broadcastSnapshot(snap) },
        timeProvider = timeProvider,
        onPendingWindowOpened = { schedulePendingWindowResolution() },
        htmlProvider = htmlProvider
    )
    val webPort: StateFlow<Int> = webBuzzerServer.webPort

    private val _stateUpdatedAtElapsedMs = MutableStateFlow(0L)
    val stateUpdatedAtElapsedMs: StateFlow<Long> = _stateUpdatedAtElapsedMs.asStateFlow()

    private val _connectedDevices = MutableStateFlow<List<com.example.model.ConnectedDeviceInfo>>(emptyList())
    val connectedDevices: StateFlow<List<com.example.model.ConnectedDeviceInfo>> = _connectedDevices.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var acceptJob: Job? = null
    private var udpJob: Job? = null
    private var tickerJob: Job? = null
    private var windowResolveJob: Job? = null
    private val windowLock = Any()

    private val clients = CopyOnWriteArrayList<ClientSession>()
    private val relayPeers = ConcurrentHashMap<String, RelayPeerSession>()

    private val broadcastLock = Any()
    private var lastBroadcastEpoch = 0L
    private var lastBroadcastSeq = 0L
    @Volatile
    private var lastBroadcastAtElapsedMs = 0L

    internal interface HostPeerSession {
        val remote: String
        val transportLabel: String
        var playerId: String?
        var authed: Boolean
        var bestRttNs: Long?
        var lastRttNs: Long?
        var lastSeenElapsedMs: Long
        var lastAckEpoch: Long?
        var lastAckSeq: Long?
        var behindSinceElapsedMs: Long?
        var lastStateResendElapsedMs: Long
        fun sendDirect(msgJson: String): Boolean
        fun offerState(envelope: String)
        fun sendPingProbe()
        fun recordPong(id: Long)
        fun admitRelayPeer() {}

        fun markSeen(nowElapsed: Long) {
            lastSeenElapsedMs = nowElapsed
        }

        fun recordAck(
            ackEpoch: Long?,
            ackSeq: Long?,
            currentEpoch: Long,
            currentSeq: Long,
            nowElapsed: Long
        ): Boolean {
            lastSeenElapsedMs = nowElapsed
            if (ackEpoch == null || ackSeq == null) return false
            lastAckEpoch = ackEpoch
            lastAckSeq = ackSeq
            val caughtUp = ackEpoch == currentEpoch && ackSeq >= currentSeq
            if (caughtUp) {
                behindSinceElapsedMs = null
                return false
            }
            val start = behindSinceElapsedMs ?: nowElapsed.also { behindSinceElapsedMs = it }
            if (nowElapsed - start > GameConstants.BEHIND_STATE_RESEND_THRESHOLD_MS &&
                nowElapsed - lastStateResendElapsedMs > GameConstants.BEHIND_STATE_RESEND_THRESHOLD_MS
            ) {
                lastStateResendElapsedMs = nowElapsed
                return true
            }
            return false
        }

        fun checkBehindOnStateAdvance(currentEpoch: Long, currentSeq: Long, nowElapsed: Long) {
            val ackEp = lastAckEpoch ?: return
            val ackSq = lastAckSeq ?: -1L
            if (ackEp == currentEpoch && ackSq >= currentSeq) {
                behindSinceElapsedMs = null
            } else if (behindSinceElapsedMs == null) {
                behindSinceElapsedMs = nowElapsed
            }
        }

        fun checkBehindPeriodic(currentEpoch: Long, currentSeq: Long, nowElapsed: Long): Boolean {
            val ackEp = lastAckEpoch ?: return false
            val ackSq = lastAckSeq ?: -1L
            if (ackEp == currentEpoch && ackSq >= currentSeq) {
                behindSinceElapsedMs = null
                return false
            }
            val start = behindSinceElapsedMs ?: nowElapsed.also { behindSinceElapsedMs = it }
            if (nowElapsed - start > GameConstants.BEHIND_STATE_RESEND_THRESHOLD_MS &&
                nowElapsed - lastStateResendElapsedMs > GameConstants.BEHIND_STATE_RESEND_THRESHOLD_MS
            ) {
                lastStateResendElapsedMs = nowElapsed
                return true
            }
            return false
        }
    }

    private inner class ClientSession(
        val socket: Socket,
        val writer: BufferedWriter,
        override val remote: String
    ) : HostPeerSession {
        override val transportLabel: String = "TCP"

        @Volatile
        override var playerId: String? = null

        @Volatile
        override var authed: Boolean = false

        @Volatile
        override var bestRttNs: Long? = null

        @Volatile
        override var lastRttNs: Long? = null

        @Volatile
        override var lastSeenElapsedMs: Long = timeProvider.elapsedRealtime()

        @Volatile
        override var lastAckEpoch: Long? = null

        @Volatile
        override var lastAckSeq: Long? = null

        @Volatile
        override var behindSinceElapsedMs: Long? = null

        @Volatile
        override var lastStateResendElapsedMs: Long = 0L

        private val pendingPings = ConcurrentHashMap<Long, Long>()
        private val pingSeq = AtomicLong(1L)

        private val writeLock = Any()
        private val stateQueue = Channel<String>(Channel.CONFLATED)
        private var writerJob: Job? = null

        override fun sendPingProbe() {
            if (!authed) return
            val id = pingSeq.getAndIncrement()
            if (pendingPings.size > 16) pendingPings.clear()
            pendingPings[id] = timeProvider.nanoTime()
            sendDirect("{\"type\":\"PING\",\"id\":$id}")
        }

        override fun recordPong(id: Long) {
            lastSeenElapsedMs = timeProvider.elapsedRealtime()
            val sentNs = pendingPings.remove(id) ?: return
            val rtt = (timeProvider.nanoTime() - sentNs).coerceAtLeast(0L)
            lastRttNs = rtt
            bestRttNs = bestRttNs?.let { minOf(it, rtt) } ?: rtt
        }

        fun startWriter() {
            writerJob = scope.launch {
                try {
                    for (msg in stateQueue) {
                        if (!sendDirect(msg)) {
                            closeQuietly()
                            break
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }

        override fun offerState(envelope: String) {
            stateQueue.trySend(envelope)
        }

        override fun sendDirect(msgJson: String): Boolean {
            return synchronized(writeLock) {
                try {
                    writer.write(msgJson)
                    writer.newLine()
                    writer.flush()
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }

        fun closeQuietly() {
            stateQueue.close()
            writerJob?.cancel()
            runCatching { socket.close() }
        }
    }

    private inner class RelayPeerSession(
        val vid: String,
        override val remote: String
    ) : HostPeerSession {
        override val transportLabel: String = "Relay"

        @Volatile
        override var playerId: String? = null

        @Volatile
        override var authed: Boolean = false

        @Volatile
        override var bestRttNs: Long? = null

        @Volatile
        override var lastRttNs: Long? = null

        @Volatile
        override var lastSeenElapsedMs: Long = timeProvider.elapsedRealtime()

        @Volatile
        override var lastAckEpoch: Long? = null

        @Volatile
        override var lastAckSeq: Long? = null

        @Volatile
        override var behindSinceElapsedMs: Long? = null

        @Volatile
        override var lastStateResendElapsedMs: Long = 0L

        private val pendingPings = ConcurrentHashMap<Long, Long>()
        private val pingSeq = AtomicLong(1L)

        override fun sendDirect(msgJson: String): Boolean = relayHostLink.sendTo(vid, msgJson)

        override fun offerState(envelope: String) {
            relayHostLink.sendTo(vid, envelope)
        }

        override fun admitRelayPeer() {
            relayHostLink.sendAdmit(vid)
        }

        override fun sendPingProbe() {
            if (!authed) return
            val id = pingSeq.getAndIncrement()
            if (pendingPings.size > 16) pendingPings.clear()
            pendingPings[id] = timeProvider.nanoTime()
            sendDirect("{\"type\":\"PING\",\"id\":$id}")
        }

        override fun recordPong(id: Long) {
            lastSeenElapsedMs = timeProvider.elapsedRealtime()
            val sentNs = pendingPings.remove(id) ?: return
            val rtt = (timeProvider.nanoTime() - sentNs).coerceAtLeast(0L)
            lastRttNs = rtt
            bestRttNs = bestRttNs?.let { minOf(it, rtt) } ?: rtt
        }
    }

    fun start(
        roomName: String,
        mode: GameMode,
        teamCount: Int,
        teamNames: Map<TeamSide, String>,
        answerDurationMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS,
        cooldownDurationMs: Long = GameConstants.DEFAULT_COOLDOWN_DURATION_MS,
        targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
        fairness: FairnessConfig = FairnessConfig(),
        connectionMode: RoomConnectionMode = RoomConnectionMode.ONLINE,
        relayUrl: String = GameConstants.DEFAULT_RELAY_URL
    ) {
        stop()
        _connectionMode.value = connectionMode
        _relayUrl.value = RelayHostLink.normalizeHttpBase(relayUrl)
        _roomCode.value = security.regenerate()

        engine.resetMatch(keepPlayers = false, phase = MatchPhase.LOBBY)
        engine.setFairnessConfig(
            windowMs = fairness.windowMs,
            tieMs = fairness.tieMs,
            enabled = fairness.enabled
        )
        engine.configureRoom(
            roomName = roomName,
            teamNames = teamNames,
            teamCount = teamCount,
            mode = mode,
            answerDurationMs = answerDurationMs,
            cooldownDurationMs = cooldownDurationMs,
            targetThreshold = targetThreshold
        )
        startWithCurrentSnapshot(engine.snapshot(), connectionMode, _relayUrl.value)
    }

    /**
     * Recreates a previously persisted match with a fresh 6-digit code while keeping players,
     * teams, scores, rules, phase, and score history intact.
     */
    fun startFromSavedSnapshot(
        saved: GameStateSnapshot,
        connectionMode: RoomConnectionMode = RoomConnectionMode.ONLINE,
        relayUrl: String = GameConstants.DEFAULT_RELAY_URL
    ) {
        stop()
        _connectionMode.value = connectionMode
        _relayUrl.value = RelayHostLink.normalizeHttpBase(relayUrl)
        _roomCode.value = security.regenerate()
        val snap = engine.restoreFromSnapshot(saved)
        startWithCurrentSnapshot(snap, connectionMode, _relayUrl.value)
    }

    private fun startWithCurrentSnapshot(
        snap: GameStateSnapshot,
        connectionMode: RoomConnectionMode,
        normalizedRelayUrl: String
    ) {
        synchronized(broadcastLock) {
            lastBroadcastEpoch = snap.epoch
            lastBroadcastSeq = snap.seq
        }
        val nowElapsed = timeProvider.elapsedRealtime()
        _stateUpdatedAtElapsedMs.value = nowElapsed
        lastBroadcastAtElapsedMs = nowElapsed
        _gameState.value = snap

        if (connectionMode == RoomConnectionMode.ONLINE) {
            _localIp.value = null
            _isRunning.value = true
            startOnlineRelayTransport(normalizedRelayUrl)
        } else {
            _localIp.value = RoomCodeUtil.getLocalIpv4Address()
            startLanNetworkLoops()
        }
        startTickerLoop(isLan = connectionMode == RoomConnectionMode.LAN)
    }

    private fun startOnlineRelayTransport(normalizedRelayUrl: String) {
        relayHostLink.start(
            relayBaseUrl = normalizedRelayUrl,
            code = security.code,
            onReady = { code, _ ->
                if (code.length == GameConstants.ROOM_CODE_LENGTH && code != security.code) {
                    _roomCode.value = code
                }
            },
            onPeerOpen = { vid, remote ->
                relayPeers[vid] = RelayPeerSession(vid, remote)
            },
            onPeerMsg = { vid, msgJson, rt ->
                val session = relayPeers.getOrPut(vid) { RelayPeerSession(vid, "relay:$vid") }
                handleClientMessage(session, msgJson, arrivalNsOverride = rt)
            },
            onPeerClose = { vid ->
                val removed = relayPeers.remove(vid)
                removed?.playerId?.let { pid ->
                    val stillConnected = relayPeers.values.any { it.playerId == pid && it.authed }
                    if (!stillConnected) {
                        broadcastSnapshot(engine.setPlayerConnected(pid, false))
                    }
                }
            },
            onError = { _ -> }
        )
    }

    private fun startLanNetworkLoops() {
        acceptJob = scope.launch {
            try {
                val ss = try {
                    ServerSocket(GameConstants.SERVER_PORT)
                } catch (_: Throwable) {
                    ServerSocket(0)
                }
                ss.reuseAddress = true
                serverSocket = ss
                val boundPort = ss.localPort
                _serverPort.value = boundPort
                _isRunning.value = true

                webBuzzerServer.start(
                    preferredPort = if (boundPort == GameConstants.SERVER_PORT) {
                        GameConstants.WEB_SERVER_PORT
                    } else {
                        boundPort + 1
                    }
                )

                while (isActive && !ss.isClosed) {
                    val socket = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    socket.tcpNoDelay = true
                    socket.keepAlive = true
                    launchClientReader(socket)
                }
            } catch (_: Throwable) {
                _isRunning.value = false
            }
        }

        udpJob = scope.launch {
            try {
                val ds = DatagramSocket(GameConstants.DISCOVERY_UDP_PORT).apply {
                    reuseAddress = true
                    broadcast = true
                }
                udpSocket = ds
                val buf = ByteArray(256)
                while (isActive && !ds.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        ds.receive(pkt)
                    } catch (_: Throwable) {
                        break
                    }
                    val req = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                    if (req.startsWith("MENTEM_FIND")) {
                        val currentIp = _localIp.value ?: RoomCodeUtil.getLocalIpv4Address() ?: continue
                        val currentCode = security.code
                        val requestedCode = req.substringAfter('|', "").trim()
                        if (requestedCode.isNotEmpty() && requestedCode == currentCode) {
                            val replyBytes = "MENTEM_HERE|$currentCode|$currentIp|${_serverPort.value}".toByteArray(Charsets.UTF_8)
                            val replyPkt = DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port)
                            runCatching { ds.send(replyPkt) }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun startTickerLoop(isLan: Boolean) {
        tickerJob = scope.launch {
            var ipCheckCounter = 0
            var lastRttProbeElapsedMs = 0L
            while (isActive) {
                val (shouldBroadcast, snapshot) = engine.tick()
                val nowElapsed = timeProvider.elapsedRealtime()
                val heartbeatDue = nowElapsed - lastBroadcastAtElapsedMs >= GameConstants.HEARTBEAT_INTERVAL_MS
                if (shouldBroadcast || heartbeatDue) {
                    broadcastSnapshot(snapshot)
                }
                checkBehindSessionsAndRefreshTelemetry(snapshot)
                if (nowElapsed - lastRttProbeElapsedMs >= 8_000L) {
                    lastRttProbeElapsedMs = nowElapsed
                    if (isLan) {
                        webBuzzerServer.sendPingProbes()
                        for (c in clients) {
                            if (c.authed) scope.launch { c.sendPingProbe() }
                        }
                    } else {
                        relayHostLink.sendPing()
                        for (p in relayPeers.values) {
                            if (p.authed) scope.launch { p.sendPingProbe() }
                        }
                    }
                }
                if (isLan) {
                    ipCheckCounter++
                    if (_localIp.value == null || ipCheckCounter >= 15) {
                        ipCheckCounter = 0
                        val latestIp = RoomCodeUtil.getLocalIpv4Address()
                        if (latestIp != _localIp.value) {
                            _localIp.value = latestIp
                        }
                    }
                }
                delay(
                    when {
                        engine.isPendingWindowOpen() -> 15L
                        engine.hasActiveTimers() -> 100L
                        else -> 200L
                    }
                )
            }
        }
    }

    private fun schedulePendingWindowResolution() {
        synchronized(windowLock) {
            if (!engine.isPendingWindowOpen()) return
            if (windowResolveJob?.isActive == true) return
            windowResolveJob = scope.launch {
                while (isActive && engine.isPendingWindowOpen()) {
                    val remMs = engine.pendingWindowRemainingMs().coerceAtLeast(1L)
                    delay(remMs)
                    val (changed, snap) = engine.tick()
                    if (changed) {
                        broadcastSnapshot(snap)
                    }
                }
            }
        }
    }

    private fun launchClientReader(socket: Socket) {
        scope.launch {
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val remote = socket.inetAddress?.hostAddress ?: "unknown"
            val session = ClientSession(socket, writer, remote)
            clients.add(session)
            session.startWriter()

            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank() || line.length > 8192) continue
                    val keepOpen = handleClientMessage(session, line)
                    if (!keepOpen) break
                }
            } catch (_: Throwable) {
            } finally {
                clients.remove(session)
                session.closeQuietly()
                session.playerId?.let { pid ->
                    val replaced = clients.any { it.playerId == pid && it.authed }
                    if (!replaced) {
                        broadcastSnapshot(engine.setPlayerConnected(pid, false))
                    }
                }
            }
        }
    }

    private fun deny(session: HostPeerSession, reason: String, lockSec: Int = 0) {
        val msg = JSONObject()
            .put("type", "DENIED")
            .put("reason", reason)
            .put("lockSec", lockSec)
            .toString()
        session.sendDirect(msg)
    }

    private fun extractCode(json: JSONObject): String {
        val c = json.optString("code", "").trim()
        if (c.isNotEmpty()) return c
        return json.optString("pin", "").trim()
    }

    private fun roomInfoJson(): String = buildRoomInfoJson(engine.snapshot())

    /**
     * Shared message handler for LAN TCP clients, Relay virtual peers, and transport unit tests.
     * @return false when the underlying TCP socket must be closed.
     */
    internal fun handleClientMessage(
        session: HostPeerSession,
        rawLine: String,
        arrivalNsOverride: Long? = null
    ): Boolean {
        try {
            val json = JSONObject(rawLine)
            when (json.optString("type")) {
                "INFO" -> {
                    if (!security.check(session.remote, extractCode(json))) {
                        deny(
                            session,
                            if (security.isLocked(session.remote)) "LOCKED" else "BAD_CODE",
                            security.lockRemainingSec(session.remote)
                        )
                        return false
                    }
                    session.sendDirect(roomInfoJson())
                }
                "JOIN" -> {
                    if (!session.authed && !security.check(session.remote, extractCode(json))) {
                        deny(
                            session,
                            if (security.isLocked(session.remote)) "LOCKED" else "BAD_CODE",
                            security.lockRemainingSec(session.remote)
                        )
                        return false
                    }
                    val pid = json.optString("playerId", "")
                    if (pid.isBlank()) return true
                    if (engine.isKicked(pid)) {
                        deny(session, "KICKED")
                        return false
                    }
                    if (!engine.canAcceptPlayer(pid)) {
                        deny(session, "FULL")
                        return false
                    }
                    val name = json.optString("name", "لاعب").take(GameConstants.MAX_PLAYER_NAME_LEN)
                    val snapBefore = engine.snapshot()
                    val team = if (snapBefore.mode == GameMode.SOLO) {
                        TeamSide.RED
                    } else {
                        val requested = runCatching { TeamSide.valueOf(json.optString("team", "")) }.getOrNull()
                        if (requested != null && requested in snapBefore.activeTeams()) {
                            requested
                        } else {
                            engine.pickTeamForNewPlayer()
                        }
                    }
                    session.playerId = pid
                    session.authed = true
                    session.markSeen(timeProvider.elapsedRealtime())
                    session.admitRelayPeer()
                    val snap = engine.registerOrReconnectPlayer(pid, name, team, isManual = false)
                    broadcastSnapshot(snap)
                    sendStateToSession(session, snap)
                    refreshConnectedDevices(snap)
                    scope.launch { session.sendPingProbe() }
                }
                "SYNC_REQUEST" -> {
                    if (!session.authed) return true
                    session.markSeen(timeProvider.elapsedRealtime())
                    sendStateToSession(session, engine.snapshot())
                }
                "BUZZ" -> {
                    if (!session.authed) return true
                    session.markSeen(timeProvider.elapsedRealtime())
                    val pid = session.playerId ?: return true
                    val tTouchHostNs = if (json.has("tTouch") && !json.isNull("tTouch")) {
                        json.optLong("tTouch", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                    } else null
                    val (accepted, snap) = engine.buzz(
                        playerId = pid,
                        tTouchHostNs = tTouchHostNs,
                        sessionRttNs = session.bestRttNs,
                        arrivalNsOverride = arrivalNsOverride
                    )
                    if (engine.isPendingWindowOpen()) {
                        schedulePendingWindowResolution()
                    }
                    if (snap.activeResponderId != null ||
                        snap.techTie.isNotEmpty() ||
                        snap.buzzOrder.any { it.playerId == pid }
                    ) {
                        broadcastSnapshot(snap)
                    } else if (!accepted) {
                        sendStateToSession(session, snap)
                    }
                }
                "SYNC" -> {
                    if (!session.authed) return true
                    session.markSeen(timeProvider.elapsedRealtime())
                    val h1 = arrivalNsOverride ?: timeProvider.nanoTime()
                    val syncId = if (json.has("id") && !json.isNull("id")) json.opt("id") else 0
                    val c0 = json.optLong("c0", 0L)
                    val ack = JSONObject()
                        .put("type", "SYNC_ACK")
                        .put("id", syncId)
                        .put("c0", c0)
                        .put("h1", h1)
                        .put("h2", timeProvider.nanoTime())
                        .toString()
                    session.sendDirect(ack)
                    if (session.bestRttNs == null) {
                        scope.launch { session.sendPingProbe() }
                    }
                }
                "PONG" -> {
                    if (!session.authed) return true
                    val pingId = json.optLong("id", -1L)
                    if (pingId > 0L) {
                        session.recordPong(pingId)
                    } else {
                        session.markSeen(timeProvider.elapsedRealtime())
                    }
                    refreshConnectedDevices(_gameState.value)
                }
                "CHANGE_TEAM" -> {
                    if (!session.authed) return true
                    session.markSeen(timeProvider.elapsedRealtime())
                    val pid = session.playerId ?: return true
                    val snapBefore = _gameState.value
                    if (snapBefore.mode != GameMode.TEAMS) return true
                    val team = runCatching { TeamSide.valueOf(json.optString("team")) }.getOrNull() ?: return true
                    if (team !in snapBefore.activeTeams()) return true
                    val (ok, snap) = engine.selfSwitchTeam(pid, team)
                    if (ok) broadcastSnapshot(snap) else sendStateToSession(session, snap)
                }
                "PING" -> {
                    val nowElapsed = timeProvider.elapsedRealtime()
                    val published = _gameState.value
                    val ackEpoch = if (json.has("epoch") && !json.isNull("epoch")) {
                        json.optLong("epoch", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                    } else null
                    val ackSeq = if (json.has("ackSeq") && !json.isNull("ackSeq")) {
                        json.optLong("ackSeq", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                    } else null
                    val shouldResend = if (session.authed) {
                        session.recordAck(ackEpoch, ackSeq, published.epoch, published.seq, nowElapsed)
                    } else {
                        session.markSeen(nowElapsed)
                        false
                    }
                    val resp = JSONObject().put("type", "PONG").apply {
                        if (json.has("id") && !json.isNull("id")) put("id", json.opt("id"))
                        if (ackSeq != null) put("ackSeq", ackSeq)
                        if (ackEpoch != null) put("epoch", ackEpoch)
                    }.toString()
                    session.sendDirect(resp)
                    if (shouldResend) {
                        sendStateToSession(session, published)
                    }
                    refreshConnectedDevices(published)
                }
            }
        } catch (_: Throwable) {
        }
        return true
    }

    fun refreshLocalIp() {
        if (_connectionMode.value == RoomConnectionMode.LAN) {
            _localIp.value = RoomCodeUtil.getLocalIpv4Address()
        }
    }

    fun adjustPlayerAndTeamScoreUnits(playerId: String, deltaUnits: Int) {
        broadcastSnapshot(engine.adjustPlayerAndTeamScoreUnits(playerId, deltaUnits))
    }

    fun assignContributionFromTeamPool(playerId: String, deltaUnits: Int): Boolean {
        val (ok, snap) = engine.assignContributionFromTeamPool(playerId, deltaUnits)
        if (ok) broadcastSnapshot(snap)
        return ok
    }

    fun splitPointsAcrossPlayers(
        team: TeamSide,
        playerIds: List<String>,
        totalUnits: Int,
        addToTeamScore: Boolean
    ): Boolean {
        val (ok, snap) = engine.splitPointsAcrossPlayers(team, playerIds, totalUnits, addToTeamScore)
        if (ok) broadcastSnapshot(snap)
        return ok
    }

    fun adjustTeamOnlyScoreUnits(team: TeamSide, deltaUnits: Int) {
        broadcastSnapshot(engine.adjustTeamOnlyScoreUnits(team, deltaUnits))
    }

    fun undoLastScore() {
        broadcastSnapshot(engine.undoLastScore())
    }

    fun nextQuestion() {
        broadcastSnapshot(engine.nextQuestion())
    }

    fun setQuestionNumber(number: Int) {
        broadcastSnapshot(engine.setQuestionNumber(number))
    }

    fun setExpiryLockScope(scope: ExpiryLockScope) {
        broadcastSnapshot(engine.setExpiryLockScope(scope))
    }

    fun dismissBuzz() {
        val (dismissedId, snap) = engine.dismissBuzz()
        if (!dismissedId.isNullOrBlank()) {
            val payload = "{\"type\":\"PRESS_IGNORED\"}"
            clients.filter { it.playerId == dismissedId && it.authed }.forEach { it.sendDirect(payload) }
            webBuzzerServer.sendPressIgnored(dismissedId)
            relayPeers.values.filter { it.playerId == dismissedId && it.authed }.forEach {
                it.sendDirect(payload)
            }
        }
        broadcastSnapshot(snap)
    }

    fun judgeResponder(
        playerId: String,
        outcome: ResponderOutcome,
        customDeltaUnits: Int? = null
    ) {
        broadcastSnapshot(engine.judgeResponder(playerId, outcome, customDeltaUnits))
    }

    fun cancelActiveTurn() {
        broadcastSnapshot(engine.cancelActiveTurn())
    }

    fun setPointMultiplier(multiplier: Int) {
        broadcastSnapshot(engine.setPointMultiplier(multiplier))
    }

    fun setBlockWrongPlayerForRound(enabled: Boolean) {
        broadcastSnapshot(engine.setBlockWrongPlayerForRound(enabled))
    }

    fun setGateMode(mode: BuzzerGateMode, allowedTeams: Set<TeamSide> = emptySet()) {
        broadcastSnapshot(engine.setGateMode(mode, allowedTeams))
    }

    fun setAutoLockAfterTurn(enabled: Boolean) {
        broadcastSnapshot(engine.setAutoLockAfterTurn(enabled))
    }

    fun lockOutTeamForSteal(wrongTeam: TeamSide) {
        broadcastSnapshot(engine.lockOutTeamForSteal(wrongTeam))
    }

    fun resetMatch() {
        broadcastSnapshot(engine.resetMatch(keepPlayers = true))
    }

    fun addManualPlayer(name: String, team: TeamSide) {
        val id = "manual_${System.nanoTime()}"
        broadcastSnapshot(engine.registerOrReconnectPlayer(id, name, team, isManual = true))
    }

    fun startMatch() {
        broadcastSnapshot(engine.startMatch())
    }

    fun returnToLobby() {
        broadcastSnapshot(engine.returnToLobby())
    }

    fun shuffleBalanceTeams() {
        broadcastSnapshot(engine.shuffleBalanceTeams())
    }

    fun movePlayerTeam(playerId: String, team: TeamSide) {
        broadcastSnapshot(engine.movePlayerTeam(playerId, team))
    }

    fun swapPlayersTeams(playerAId: String, playerBId: String): Boolean {
        val (ok, snap) = engine.swapPlayersTeams(playerAId, playerBId)
        if (ok) broadcastSnapshot(snap)
        return ok
    }

    fun removePlayer(playerId: String) {
        val target = engine.snapshot().players.find { it.id == playerId }
        if (target != null && !target.isManual) {
            clients.filter { it.playerId == playerId }.forEach { c ->
                c.sendDirect("{\"type\":\"KICKED\"}")
                c.closeQuietly()
            }
            webBuzzerServer.kickPlayer(playerId)
            relayPeers.entries.filter { it.value.playerId == playerId }.forEach { (vid, _) ->
                relayHostLink.sendKick(vid, "{\"type\":\"KICKED\"}")
                relayPeers.remove(vid)
            }
            broadcastSnapshot(engine.kickPlayer(playerId))
        } else {
            broadcastSnapshot(engine.removePlayer(playerId))
        }
    }

    fun setAllowTeamSwitch(enabled: Boolean) {
        broadcastSnapshot(engine.setAllowTeamSwitch(enabled))
    }

    fun regenerateCode() {
        val next = security.regenerate()
        _roomCode.value = next
        if (_connectionMode.value == RoomConnectionMode.ONLINE && _isRunning.value) {
            startOnlineRelayTransport(_relayUrl.value)
        }
    }

    fun updateTeamNames(names: Map<TeamSide, String>) {
        broadcastSnapshot(engine.updateTeamNames(names))
    }

    fun setLobbyModeAndTeamCount(mode: GameMode, teamCount: Int): Boolean {
        val (ok, snap) = engine.setLobbyModeAndTeamCount(mode, teamCount)
        if (ok) broadcastSnapshot(snap)
        return ok
    }

    fun updateMatchRules(answerSec: Int, cooldownSec: Int, targetThreshold: Int) {
        val snap = engine.updateMatchRules(
            answerDurationMs = answerSec * 1000L,
            cooldownDurationMs = cooldownSec * 1000L,
            targetThreshold = targetThreshold
        )
        broadcastSnapshot(snap)
    }

    fun setFairnessConfig(windowMs: Long, tieMs: Long, enabled: Boolean) {
        broadcastSnapshot(engine.setFairnessConfig(windowMs = windowMs, tieMs = tieMs, enabled = enabled))
    }

    fun resolveTie(action: TieResolutionAction, playerId: String? = null) {
        broadcastSnapshot(engine.resolveTie(action = action, playerId = playerId))
    }

    fun currentShareLink(): String {
        val code = _roomCode.value
        return if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            RelayHostLink.roomShareUrl(_relayUrl.value, code)
        } else {
            val ip = _localIp.value ?: "192.168.1.1"
            "http://$ip:${_webPortSafe()}/$code"
        }
    }

    private fun _webPortSafe(): Int = webBuzzerServer.webPort.value

    internal fun simulateRelayPeerOpenForTest(vid: String, remote: String = "relay:$vid") {
        relayPeers[vid] = RelayPeerSession(vid, remote)
    }

    internal fun simulateRelayPeerMessageForTest(vid: String, msgJson: String, receivedNs: Long) {
        val session = relayPeers.getOrPut(vid) { RelayPeerSession(vid, "relay:$vid") }
        handleClientMessage(session, msgJson, arrivalNsOverride = receivedNs)
    }

    internal fun simulateRelayPeerCloseForTest(vid: String) {
        val removed = relayPeers.remove(vid)
        removed?.playerId?.let { pid ->
            broadcastSnapshot(engine.setPlayerConnected(pid, false))
        }
    }

    internal fun isLanSocketOpenForTest(): Boolean = serverSocket != null && serverSocket?.isClosed == false

    fun resyncAllDevices() {
        val snap = engine.snapshot()
        val nowElapsed = timeProvider.elapsedRealtime()
        val envelope = "{\"type\":\"STATE\",\"payload\":${snap.toJsonString()}}"
        lastBroadcastAtElapsedMs = nowElapsed
        if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            relayHostLink.sendBroadcast(envelope)
            relayHostLink.sendPing()
            for (peer in relayPeers.values) {
                if (peer.authed) {
                    peer.lastStateResendElapsedMs = nowElapsed
                    scope.launch { peer.sendPingProbe() }
                }
            }
        } else {
            webBuzzerServer.resyncAll(snap, envelope, nowElapsed)
            for (client in clients) {
                if (client.authed) {
                    client.lastStateResendElapsedMs = nowElapsed
                    client.offerState(envelope)
                    scope.launch { client.sendPingProbe() }
                }
            }
        }
        refreshConnectedDevices(snap)
    }

    internal fun checkBehindSessionsAndRefreshTelemetry(snapshot: GameStateSnapshot = _gameState.value) {
        val nowElapsed = timeProvider.elapsedRealtime()
        val envelope by lazy(LazyThreadSafetyMode.NONE) {
            "{\"type\":\"STATE\",\"payload\":${snapshot.toJsonString()}}"
        }
        val activeSessions: List<HostPeerSession> = if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            relayPeers.values.filter { it.authed }
        } else {
            clients.filter { it.authed }
        }
        for (session in activeSessions) {
            if (session.checkBehindPeriodic(snapshot.epoch, snapshot.seq, nowElapsed)) {
                session.offerState(envelope)
            }
        }
        refreshConnectedDevices(snapshot, if (_connectionMode.value == RoomConnectionMode.LAN) envelope else null)
    }

    private fun refreshConnectedDevices(snapshot: GameStateSnapshot, sharedEnvelope: String? = null) {
        val nowElapsed = timeProvider.elapsedRealtime()
        val playersById = snapshot.players.associateBy { it.id }
        val byPlayerId = linkedMapOf<String, com.example.model.ConnectedDeviceInfo>()

        val activeSessions: List<HostPeerSession> = if (_connectionMode.value == RoomConnectionMode.ONLINE) {
            relayPeers.values.filter { it.authed }
        } else {
            clients.filter { it.authed }
        }
        for (session in activeSessions) {
            val pid = session.playerId ?: continue
            val player = playersById[pid]
            val ageMs = (nowElapsed - session.lastSeenElapsedMs).coerceAtLeast(0L)
            val isBehind = session.lastAckEpoch != null &&
                (session.lastAckEpoch != snapshot.epoch || (session.lastAckSeq ?: -1L) < snapshot.seq)
            val candidate = com.example.model.ConnectedDeviceInfo(
                playerId = pid,
                playerName = player?.name ?: pid,
                team = player?.team ?: TeamSide.RED,
                pingMs = (session.lastRttNs ?: session.bestRttNs)?.let { it / 1_000_000L },
                lastSeenAgeMs = ageMs,
                lastAckEpoch = session.lastAckEpoch,
                lastAckSeq = session.lastAckSeq,
                isBehind = isBehind,
                isStale = ageMs > GameConstants.DEVICE_STALE_AGE_MS,
                transport = session.transportLabel
            )
            val existing = byPlayerId[pid]
            if (existing == null || candidate.lastSeenAgeMs < existing.lastSeenAgeMs) {
                byPlayerId[pid] = candidate
            }
        }

        if (_connectionMode.value == RoomConnectionMode.LAN) {
            val wsDevices = webBuzzerServer.checkBehindSessionsAndCollectDevices(snapshot, nowElapsed, sharedEnvelope)
            for (candidate in wsDevices) {
                val existing = byPlayerId[candidate.playerId]
                if (existing == null || candidate.lastSeenAgeMs < existing.lastSeenAgeMs) {
                    byPlayerId[candidate.playerId] = candidate
                }
            }
        }

        _connectedDevices.value = byPlayerId.values.sortedWith(
            compareByDescending<com.example.model.ConnectedDeviceInfo> { it.isBehind || it.isStale }
                .thenBy { it.playerName }
        )
    }

    private fun sendStateToSession(session: HostPeerSession, snapshot: GameStateSnapshot) {
        val envelope = "{\"type\":\"STATE\",\"payload\":${snapshot.toJsonString()}}"
        session.offerState(envelope)
    }

    private fun broadcastSnapshot(snapshot: GameStateSnapshot) {
        synchronized(broadcastLock) {
            if (snapshot.epoch == lastBroadcastEpoch && snapshot.seq < lastBroadcastSeq) return
            lastBroadcastEpoch = snapshot.epoch
            lastBroadcastSeq = snapshot.seq

            val nowElapsed = timeProvider.elapsedRealtime()
            lastBroadcastAtElapsedMs = nowElapsed
            _stateUpdatedAtElapsedMs.value = nowElapsed
            _gameState.value = snapshot

            val envelope = "{\"type\":\"STATE\",\"payload\":${snapshot.toJsonString()}}"
            if (_connectionMode.value == RoomConnectionMode.ONLINE) {
                // Exactly ONE BROADCAST frame to the relay for all admitted online peers
                relayHostLink.sendBroadcast(envelope)
                for (peer in relayPeers.values) {
                    if (peer.authed) peer.checkBehindOnStateAdvance(snapshot.epoch, snapshot.seq, nowElapsed)
                }
            } else {
                webBuzzerServer.updatePublishedVersion(snapshot.epoch, snapshot.seq)
                webBuzzerServer.broadcastEnvelope(envelope)
                for (client in clients) {
                    if (client.authed) {
                        client.checkBehindOnStateAdvance(snapshot.epoch, snapshot.seq, nowElapsed)
                        client.offerState(envelope)
                    }
                }
            }
            refreshConnectedDevices(snapshot, envelope)
        }
    }

    fun stop() {
        relayHostLink.stop(sendClose = true)
        relayPeers.clear()
        webBuzzerServer.stop()
        acceptJob?.cancel()
        acceptJob = null
        udpJob?.cancel()
        udpJob = null
        tickerJob?.cancel()
        tickerJob = null
        windowResolveJob?.cancel()
        windowResolveJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        for (client in clients) {
            client.closeQuietly()
        }
        clients.clear()
        _connectedDevices.value = emptyList()
        _isRunning.value = false
    }
}
