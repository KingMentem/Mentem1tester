package com.example.network

import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.TeamSide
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
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Embedded HTTP + WebSocket server for LAN play (iPhone Safari, Chrome, laptop).
 *
 * Serves [player.html] on GET / and GET /<6 digits> and handles the shared /ws protocol:
 * INFO, JOIN (code or legacy pin), BUZZ, CHANGE_TEAM, PING, SYNC, SYNC_REQUEST.
 */
class WebBuzzerServer(
    private val engine: QuizGameEngine,
    private val security: RoomSecurity,
    private val onStateMutated: (GameStateSnapshot) -> Unit,
    private val timeProvider: TimeProvider = SystemTimeProvider,
    private val onPendingWindowOpened: () -> Unit = {},
    private val htmlProvider: () -> String = { loadBundledPlayerHtml() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _webPort = MutableStateFlow(GameConstants.WEB_SERVER_PORT)
    val webPort: StateFlow<Int> = _webPort.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val wsClients = CopyOnWriteArrayList<WebSocketSession>()

    @Volatile
    private var publishedEpoch: Long = 0L

    @Volatile
    private var publishedSeq: Long = 0L

    fun updatePublishedVersion(epoch: Long, seq: Long) {
        publishedEpoch = epoch
        publishedSeq = seq
    }

    private inner class WebSocketSession(
        val socket: Socket,
        val output: OutputStream,
        val remote: String
    ) {
        @Volatile
        var playerId: String? = null

        @Volatile
        var authed: Boolean = false

        @Volatile
        var bestRttNs: Long? = null

        @Volatile
        var lastRttNs: Long? = null

        @Volatile
        var lastSeenElapsedMs: Long = timeProvider.elapsedRealtime()

        @Volatile
        var lastAckEpoch: Long? = null

        @Volatile
        var lastAckSeq: Long? = null

        @Volatile
        var behindSinceElapsedMs: Long? = null

        @Volatile
        var lastStateResendElapsedMs: Long = 0L

        private val pendingPings = java.util.concurrent.ConcurrentHashMap<Long, Long>()
        private val pingSeq = java.util.concurrent.atomic.AtomicLong(1L)

        private val writeLock = Any()
        private val queue = Channel<String>(Channel.CONFLATED)
        private var writerJob: Job? = null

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

        fun sendPingProbe() {
            if (!authed) return
            val id = pingSeq.getAndIncrement()
            if (pendingPings.size > 16) {
                pendingPings.clear()
            }
            pendingPings[id] = timeProvider.nanoTime()
            sendText("{\"type\":\"PING\",\"id\":$id}")
        }

        fun recordPong(id: Long) {
            lastSeenElapsedMs = timeProvider.elapsedRealtime()
            val sentNs = pendingPings.remove(id) ?: return
            val rtt = (timeProvider.nanoTime() - sentNs).coerceAtLeast(0L)
            lastRttNs = rtt
            bestRttNs = bestRttNs?.let { minOf(it, rtt) } ?: rtt
        }

        fun startWriter() {
            writerJob = scope.launch {
                try {
                    for (msg in queue) {
                        if (!sendText(msg)) {
                            closeQuietly()
                            break
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }

        fun offer(text: String) {
            queue.trySend(text)
        }

        fun sendText(text: String): Boolean {
            return synchronized(writeLock) {
                try {
                    val payload = text.toByteArray(Charsets.UTF_8)
                    val n = payload.size
                    when {
                        n <= 125 -> output.write(byteArrayOf(0x81.toByte(), n.toByte()))
                        n <= 65535 -> output.write(
                            byteArrayOf(
                                0x81.toByte(), 126.toByte(),
                                ((n ushr 8) and 0xFF).toByte(), (n and 0xFF).toByte()
                            )
                        )
                        else -> output.write(
                            byteArrayOf(
                                0x81.toByte(), 127.toByte(),
                                0, 0, 0, 0,
                                ((n ushr 24) and 0xFF).toByte(), ((n ushr 16) and 0xFF).toByte(),
                                ((n ushr 8) and 0xFF).toByte(), (n and 0xFF).toByte()
                            )
                        )
                    }
                    output.write(payload)
                    output.flush()
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }

        fun sendPong(payload: ByteArray) {
            synchronized(writeLock) {
                try {
                    val len = payload.size.coerceAtMost(125)
                    output.write(byteArrayOf(0x8A.toByte(), len.toByte()))
                    if (len > 0) output.write(payload, 0, len)
                    output.flush()
                } catch (_: Throwable) {
                }
            }
        }

        fun closeQuietly() {
            queue.close()
            writerJob?.cancel()
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun start(preferredPort: Int = GameConstants.WEB_SERVER_PORT) {
        stop()
        acceptJob = scope.launch {
            try {
                val ss = try {
                    ServerSocket(preferredPort)
                } catch (_: Throwable) {
                    ServerSocket(0)
                }
                ss.reuseAddress = true
                serverSocket = ss
                _webPort.value = ss.localPort

                while (isActive && !ss.isClosed) {
                    val socket = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    socket.tcpNoDelay = true
                    socket.soTimeout = 15_000
                    launch { handleHttpOrWsConnection(socket) }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun broadcastEnvelope(envelope: String) {
        if (wsClients.isEmpty()) return
        for (client in wsClients) {
            if (client.authed) client.offer(envelope)
        }
    }

    fun sendPingProbes() {
        if (wsClients.isEmpty()) return
        for (client in wsClients) {
            if (client.authed) {
                scope.launch { client.sendPingProbe() }
            }
        }
    }

    fun checkBehindSessionsAndCollectDevices(
        snapshot: GameStateSnapshot,
        nowElapsed: Long,
        envelope: String? = null
    ): List<com.example.model.ConnectedDeviceInfo> {
        if (wsClients.isEmpty()) return emptyList()
        val playersById = snapshot.players.associateBy { it.id }
        val list = mutableListOf<com.example.model.ConnectedDeviceInfo>()
        var sharedEnvelope = envelope
        for (client in wsClients) {
            if (!client.authed) continue
            val pid = client.playerId ?: continue
            client.checkBehindOnStateAdvance(snapshot.epoch, snapshot.seq, nowElapsed)
            if (client.checkBehindPeriodic(snapshot.epoch, snapshot.seq, nowElapsed)) {
                val env = sharedEnvelope ?: "{\"type\":\"STATE\",\"payload\":${snapshot.toJsonString()}}"
                    .also { sharedEnvelope = it }
                client.offer(env)
            }
            val player = playersById[pid]
            val ageMs = (nowElapsed - client.lastSeenElapsedMs).coerceAtLeast(0L)
            val isBehind = client.lastAckEpoch != null &&
                (client.lastAckEpoch != snapshot.epoch || (client.lastAckSeq ?: -1L) < snapshot.seq)
            list += com.example.model.ConnectedDeviceInfo(
                playerId = pid,
                playerName = player?.name ?: pid,
                team = player?.team ?: TeamSide.RED,
                pingMs = (client.lastRttNs ?: client.bestRttNs)?.let { it / 1_000_000L },
                lastSeenAgeMs = ageMs,
                lastAckEpoch = client.lastAckEpoch,
                lastAckSeq = client.lastAckSeq,
                isBehind = isBehind,
                isStale = ageMs > GameConstants.DEVICE_STALE_AGE_MS,
                transport = "Web"
            )
        }
        return list
    }

    fun resyncAll(snapshot: GameStateSnapshot, envelope: String, nowElapsed: Long) {
        if (wsClients.isEmpty()) return
        for (client in wsClients) {
            if (client.authed) {
                client.lastStateResendElapsedMs = nowElapsed
                client.offer(envelope)
                scope.launch { client.sendPingProbe() }
            }
        }
    }

    fun broadcastSnapshot(snapshot: GameStateSnapshot) {
        updatePublishedVersion(snapshot.epoch, snapshot.seq)
        broadcastEnvelope("{\"type\":\"STATE\",\"payload\":${snapshot.toJsonString()}}")
    }

    fun sendPressIgnored(playerId: String) {
        if (wsClients.isEmpty()) return
        for (c in wsClients) {
            if (c.authed && c.playerId == playerId) {
                c.offer("{\"type\":\"PRESS_IGNORED\"}")
            }
        }
    }

    /** Disconnects a browser player that the referee removed. */
    fun kickPlayer(playerId: String) {
        for (c in wsClients.filter { it.playerId == playerId }) {
            c.offer("{\"type\":\"KICKED\"}")
            scope.launch {
                delay(300)
                c.closeQuietly()
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        for (c in wsClients) c.closeQuietly()
        wsClients.clear()
    }

    private fun handleHttpOrWsConnection(socket: Socket) {
        var upgradedToWs = false
        try {
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            val remote = socket.inetAddress?.hostAddress ?: "unknown"

            val requestHead = readHttpHeaders(input) ?: return
            val lines = requestHead.split("\r\n")
            if (lines.isEmpty()) return
            val requestParts = lines[0].split(" ")
            if (requestParts.size < 2) return
            val method = requestParts[0].uppercase()
            val target = requestParts[1]
            val path = target.substringBefore("?")

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val colon = lines[i].indexOf(':')
                if (colon > 0) {
                    headers[lines[i].substring(0, colon).trim().lowercase()] =
                        lines[i].substring(colon + 1).trim()
                }
            }

            if (path == "/ws" && headers["upgrade"]?.equals("websocket", ignoreCase = true) == true) {
                val wsKey = headers["sec-websocket-key"] ?: return
                val acceptKey = computeWebSocketAccept(wsKey)
                val handshake = buildString {
                    append("HTTP/1.1 101 Switching Protocols\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Accept: ").append(acceptKey).append("\r\n\r\n")
                }
                output.write(handshake.toByteArray(Charsets.US_ASCII))
                output.flush()
                upgradedToWs = true
                runWebSocketLoop(socket, input, output, remote)
                return
            }

            when {
                method == "GET" && (path == "/" || path == "/index.html" || SIX_DIGIT_PATH_REGEX.matches(path)) -> {
                    writeHttpResponse(output, "200 OK", "text/html; charset=utf-8", htmlProvider())
                }
                else -> {
                    writeHttpResponse(output, "404 Not Found", "text/plain; charset=utf-8", "Not Found")
                }
            }
        } catch (_: Throwable) {
        } finally {
            if (!upgradedToWs) {
                try {
                    socket.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun runWebSocketLoop(socket: Socket, input: InputStream, output: OutputStream, remote: String) {
        val session = WebSocketSession(socket, output, remote)
        wsClients.add(session)
        session.startWriter()
        try {
            while (true) {
                val b1 = input.read()
                if (b1 == -1) break
                val b2 = input.read()
                if (b2 == -1) break

                val opcode = b1 and 0x0F
                val masked = (b2 and 0x80) != 0
                var len = (b2 and 0x7F).toLong()

                if (len == 126L) {
                    val hi = input.read()
                    val lo = input.read()
                    if (hi == -1 || lo == -1) break
                    len = ((hi shl 8) or lo).toLong()
                } else if (len == 127L) {
                    val lenBytes = ByteArray(8)
                    if (!readFully(input, lenBytes)) break
                    len = 0L
                    for (b in lenBytes) {
                        len = (len shl 8) or (b.toLong() and 0xFFL)
                    }
                }

                if (len < 0 || len > 65536L) break

                val maskKey = if (masked) {
                    ByteArray(4).also { if (!readFully(input, it)) return }
                } else null

                val payload = ByteArray(len.toInt())
                if (payload.isNotEmpty() && !readFully(input, payload)) break
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                    }
                }

                when (opcode) {
                    0x8 -> break // Close frame
                    0x9 -> session.sendPong(payload) // Ping -> Pong
                    0x1 -> {
                        val msg = String(payload, Charsets.UTF_8)
                        if (!handleWsMessage(session, msg)) break
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            wsClients.remove(session)
            session.closeQuietly()
            session.playerId?.let { pid ->
                val stillThere = wsClients.any { it.playerId == pid && it.authed }
                if (!stillThere) {
                    val updated = engine.setPlayerConnected(pid, false)
                    onStateMutated(updated)
                }
            }
        }
    }

    private fun extractCode(json: JSONObject): String {
        val code = json.optString("code", "").trim()
        if (code.isNotEmpty()) return code
        return json.optString("pin", "").trim()
    }

    /** @return false when the socket must be closed. */
    private fun handleWsMessage(session: WebSocketSession, raw: String): Boolean {
        val json = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            return true
        }
        when (json.optString("type")) {
            "INFO" -> {
                if (!security.check(session.remote, extractCode(json))) {
                    val locked = security.isLocked(session.remote)
                    session.sendText(
                        JSONObject().put("type", "DENIED")
                            .put("reason", if (locked) "LOCKED" else "BAD_CODE")
                            .put("lockSec", security.lockRemainingSec(session.remote)).toString()
                    )
                    return !locked
                }
                session.sendText(buildRoomInfoJson(engine.snapshot()))
                return true
            }
            "PING" -> {
                val nowElapsed = timeProvider.elapsedRealtime()
                val targetEpoch = publishedEpoch
                val targetSeq = publishedSeq
                val ackEpoch = if (json.has("epoch") && !json.isNull("epoch")) {
                    json.optLong("epoch", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                } else null
                val ackSeq = if (json.has("ackSeq") && !json.isNull("ackSeq")) {
                    json.optLong("ackSeq", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                } else null
                val shouldResend = if (session.authed) {
                    session.recordAck(ackEpoch, ackSeq, targetEpoch, targetSeq, nowElapsed)
                } else {
                    session.markSeen(nowElapsed)
                    false
                }
                val resp = JSONObject().put("type", "PONG").apply {
                    if (json.has("id") && !json.isNull("id")) put("id", json.opt("id"))
                    if (ackSeq != null) put("ackSeq", ackSeq)
                    if (ackEpoch != null) put("epoch", ackEpoch)
                }.toString()
                session.sendText(resp)
                if (shouldResend) {
                    val fresh = engine.snapshot()
                    updatePublishedVersion(fresh.epoch, fresh.seq)
                    session.offer("{\"type\":\"STATE\",\"payload\":${fresh.toJsonString()}}")
                }
                return true
            }
            "PONG" -> {
                if (!session.authed) return true
                val pingId = json.optLong("id", -1L)
                if (pingId > 0L) {
                    session.recordPong(pingId)
                } else {
                    session.markSeen(timeProvider.elapsedRealtime())
                }
                return true
            }
            "SYNC" -> {
                if (!session.authed) return true
                session.markSeen(timeProvider.elapsedRealtime())
                val h1 = timeProvider.nanoTime()
                val syncId = if (json.has("id") && !json.isNull("id")) json.opt("id") else 0
                val c0 = json.optLong("c0", 0L)
                val ack = JSONObject()
                    .put("type", "SYNC_ACK")
                    .put("id", syncId)
                    .put("c0", c0)
                    .put("h1", h1)
                    .put("h2", timeProvider.nanoTime())
                    .toString()
                session.sendText(ack)
                if (session.bestRttNs == null) {
                    scope.launch { session.sendPingProbe() }
                }
                return true
            }
            "JOIN" -> {
                if (!session.authed && !security.check(session.remote, extractCode(json))) {
                    val locked = security.isLocked(session.remote)
                    session.sendText(
                        JSONObject().put("type", "DENIED")
                            .put("reason", if (locked) "LOCKED" else "BAD_CODE")
                            .put("lockSec", security.lockRemainingSec(session.remote)).toString()
                    )
                    return false
                }
                val pid = json.optString("playerId")
                if (pid.isBlank()) return true
                if (engine.isKicked(pid)) {
                    session.sendText("{\"type\":\"DENIED\",\"reason\":\"KICKED\",\"lockSec\":0}")
                    return false
                }
                if (!engine.canAcceptPlayer(pid)) {
                    session.sendText("{\"type\":\"DENIED\",\"reason\":\"FULL\",\"lockSec\":0}")
                    return false
                }
                val name = json.optString("name", "لاعب ويب").take(GameConstants.MAX_PLAYER_NAME_LEN)
                val snapBefore = engine.snapshot()
                val team = if (snapBefore.mode == GameMode.SOLO) {
                    TeamSide.RED
                } else {
                    val active = snapBefore.activeTeams()
                    val requested = runCatching { TeamSide.valueOf(json.optString("team")) }.getOrNull()
                    if (requested != null && requested in active) requested else engine.pickTeamForNewPlayer()
                }
                session.playerId = pid
                session.authed = true
                session.markSeen(timeProvider.elapsedRealtime())
                session.socket.soTimeout = 15_000
                val snap = engine.registerOrReconnectPlayer(pid, name, team, isManual = false)
                onStateMutated(snap)
                session.offer("{\"type\":\"STATE\",\"payload\":${snap.toJsonString()}}")
                scope.launch { session.sendPingProbe() }
                return true
            }
        }
        if (!session.authed) return true
        session.markSeen(timeProvider.elapsedRealtime())
        handleClientJsonCommand(raw, session)
        return true
    }

    private fun handleClientJsonCommand(raw: String, session: WebSocketSession?): GameStateSnapshot {
        return try {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "SYNC_REQUEST" -> {
                    val snap = engine.snapshot()
                    session?.offer("{\"type\":\"STATE\",\"payload\":${snap.toJsonString()}}")
                    snap
                }
                "BUZZ" -> {
                    val pid = session?.playerId ?: json.optString("playerId")
                    if (pid.isNotBlank()) {
                        val tTouchHostNs = if (json.has("tTouch") && !json.isNull("tTouch")) {
                            json.optLong("tTouch", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                        } else null
                        val (accepted, snap) = engine.buzz(
                            playerId = pid,
                            tTouchHostNs = tTouchHostNs,
                            sessionRttNs = session?.bestRttNs
                        )
                        if (engine.isPendingWindowOpen()) {
                            onPendingWindowOpened()
                        }
                        if (snap.activeResponderId != null ||
                            snap.techTie.isNotEmpty() ||
                            snap.buzzOrder.any { it.playerId == pid }
                        ) {
                            onStateMutated(snap)
                        } else if (!accepted) {
                            session?.offer("{\"type\":\"STATE\",\"payload\":${snap.toJsonString()}}")
                        }
                        snap
                    } else engine.snapshot()
                }
                "CHANGE_TEAM" -> {
                    val pid = session?.playerId ?: json.optString("playerId")
                    val team = runCatching { TeamSide.valueOf(json.optString("team")) }.getOrNull()
                    val snapBefore = engine.snapshot()
                    if (pid.isNotBlank() &&
                        snapBefore.mode == GameMode.TEAMS &&
                        team != null &&
                        team in snapBefore.activeTeams()
                    ) {
                        val (ok, snap) = engine.selfSwitchTeam(pid, team)
                        if (ok) {
                            onStateMutated(snap)
                        } else {
                            session?.offer("{\"type\":\"STATE\",\"payload\":${snap.toJsonString()}}")
                        }
                        snap
                    } else {
                        session?.offer("{\"type\":\"STATE\",\"payload\":${snapBefore.toJsonString()}}")
                        snapBefore
                    }
                }
                else -> engine.snapshot()
            }
        } catch (_: Throwable) {
            engine.snapshot()
        }
    }

    private fun computeWebSocketAccept(key: String): String {
        val magic = key.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(magic.toByteArray(Charsets.US_ASCII))
        return encodeBase64(sha1)
    }

    private fun encodeBase64(bytes: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(table[(triple ushr 18) and 0x3F])
            sb.append(table[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) table[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) table[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun readHttpHeaders(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var matched = 0
        while (baos.size() < 16384) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) {
                return baos.toString("UTF-8")
            }
        }
        return null
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var offset = 0
        while (offset < buf.size) {
            val read = input.read(buf, offset, buf.size - offset)
            if (read <= 0) return false
            offset += read
        }
        return true
    }

    private fun writeHttpResponse(
        output: OutputStream,
        status: String,
        contentType: String,
        body: String
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    companion object {
        private val SIX_DIGIT_PATH_REGEX = Regex("^/[0-9]{6}$")

        internal fun loadBundledPlayerHtml(): String {
            val candidates = listOf(
                File("app/src/main/assets/player.html"),
                File("src/main/assets/player.html")
            )
            for (file in candidates) {
                if (file.isFile) {
                    return file.readText(Charsets.UTF_8)
                }
            }
            return "<!doctype html><html lang='ar' dir='rtl'><body><p>player.html missing</p></body></html>"
        }
    }
}
