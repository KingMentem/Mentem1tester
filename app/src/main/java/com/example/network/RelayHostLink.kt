package com.example.network

import com.example.model.GameConstants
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
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class RelayHostStatus {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

interface RelaySocket {
    fun send(text: String): Boolean
    fun close(code: Int = 1000, reason: String = "bye")
}

interface RelaySocketListener {
    fun onOpen(socket: RelaySocket)
    fun onMessage(text: String, receivedNs: Long)
    fun onClosed(reason: String)
    fun onFailure(error: String)
}

interface RelaySocketConnector {
    fun open(wsUrl: String, listener: RelaySocketListener): RelaySocket
}

class OkHttpRelaySocketConnector(
    private val timeProvider: TimeProvider = SystemTimeProvider
) : RelaySocketConnector {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    override fun open(wsUrl: String, listener: RelaySocketListener): RelaySocket {
        val request = Request.Builder().url(wsUrl).build()
        var holder: RelaySocket? = null
        val ws = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val wrapper = object : RelaySocket {
                        override fun send(text: String): Boolean = webSocket.send(text)
                        override fun close(code: Int, reason: String) {
                            runCatching { webSocket.close(code, reason) }
                        }
                    }
                    holder = wrapper
                    listener.onOpen(wrapper)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val rt = timeProvider.nanoTime()
                    listener.onMessage(text, rt)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    listener.onClosed(reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    listener.onFailure(t.message ?: "connection_failed")
                }
            }
        )
        return holder ?: object : RelaySocket {
            override fun send(text: String): Boolean = ws.send(text)
            override fun close(code: Int, reason: String) {
                runCatching { ws.close(code, reason) }
            }
        }
    }
}

/**
 * Manages the referee's persistent WebSocket tunnel to the online relay server.
 * Sends ONE BROADCAST envelope per state snapshot; relays PEER_OPEN/PEER_MSG/PEER_CLOSE;
 * reconnects with 0.5–8s exponential backoff using HOST_RESUME.
 */
class RelayHostLink(
    private val timeProvider: TimeProvider = SystemTimeProvider,
    private val connector: RelaySocketConnector = OkHttpRelaySocketConnector(timeProvider),
    private val syncBurstIntervalMs: Long = SYNC_BURST_SAMPLE_INTERVAL_MS,
    private val syncPeriodicIntervalMs: Long = SYNC_PERIODIC_INTERVAL_MS
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(RelayHostStatus.IDLE)
    val status: StateFlow<RelayHostStatus> = _status.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var activeSocket: RelaySocket? = null
    private var reconnectJob: Job? = null
    private var syncJob: Job? = null
    private val syncSeq = AtomicLong(1L)

    @Volatile
    private var hasClockSync = false
    @Volatile
    private var bestSyncRttNs: Long = Long.MAX_VALUE
    @Volatile
    private var relayToHostOffsetNs: Long = 0L // offset = relayClock - hostClock

    val isClockSynced: Boolean get() = hasClockSync
    val clockOffsetNs: Long get() = relayToHostOffsetNs
    val bestRttNs: Long? get() = if (hasClockSync) bestSyncRttNs else null

    @Volatile
    private var shouldRun = false
    @Volatile
    private var currentRelayUrl: String = GameConstants.DEFAULT_RELAY_URL
    @Volatile
    private var desiredCode: String = ""
    @Volatile
    private var activeCode: String? = null
    @Volatile
    private var hostToken: String? = null
    @Volatile
    private var backoffMs: Long = 500L

    private var onReadyCb: (code: String, hostToken: String) -> Unit = { _, _ -> }
    private var onPeerOpenCb: (vid: String, remote: String) -> Unit = { _, _ -> }
    private var onPeerMsgCb: (vid: String, msgJson: String, receivedNs: Long) -> Unit = { _, _, _ -> }
    private var onPeerCloseCb: (vid: String) -> Unit = { _ -> }
    private var onErrorCb: (reason: String) -> Unit = { _ -> }

    fun start(
        relayBaseUrl: String,
        code: String,
        onReady: (code: String, hostToken: String) -> Unit,
        onPeerOpen: (vid: String, remote: String) -> Unit,
        onPeerMsg: (vid: String, msgJson: String, receivedNs: Long) -> Unit,
        onPeerClose: (vid: String) -> Unit,
        onError: (reason: String) -> Unit = {}
    ) {
        stop(sendClose = false)
        currentRelayUrl = normalizeHttpBase(relayBaseUrl)
        desiredCode = code
        activeCode = null
        hostToken = null
        backoffMs = 500L
        resetClockSync()
        shouldRun = true
        onReadyCb = onReady
        onPeerOpenCb = onPeerOpen
        onPeerMsgCb = onPeerMsg
        onPeerCloseCb = onPeerClose
        onErrorCb = onError
        _status.value = RelayHostStatus.CONNECTING
        _statusMessage.value = null
        openSocket()
    }

    private fun openSocket() {
        if (!shouldRun) return
        val wsUrl = toWebSocketUrl(currentRelayUrl)
        activeSocket = connector.open(
            wsUrl = wsUrl,
            listener = object : RelaySocketListener {
                override fun onOpen(socket: RelaySocket) {
                    activeSocket = socket
                    val token = hostToken
                    val resumeCode = activeCode
                    if (!token.isNullOrBlank() && !resumeCode.isNullOrBlank()) {
                        socket.send(
                            JSONObject()
                                .put("type", "HOST_RESUME")
                                .put("code", resumeCode)
                                .put("hostToken", token)
                                .toString()
                        )
                    } else {
                        val create = JSONObject().put("type", "HOST_CREATE")
                        if (desiredCode.length == GameConstants.ROOM_CODE_LENGTH) {
                            create.put("code", desiredCode)
                        }
                        socket.send(create.toString())
                    }
                }

                override fun onMessage(text: String, receivedNs: Long) {
                    handleRelayFrame(text, receivedNs)
                }

                override fun onClosed(reason: String) {
                    if (shouldRun) scheduleReconnect()
                }

                override fun onFailure(error: String) {
                    if (shouldRun) scheduleReconnect()
                }
            }
        )
    }

    private fun handleRelayFrame(raw: String, receivedNs: Long) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (json.optString("type")) {
            "HOST_READY" -> {
                val code = json.optString("code", desiredCode)
                val token = json.optString("hostToken", "")
                activeCode = code
                if (token.isNotBlank()) hostToken = token
                backoffMs = 500L
                resetClockSync()
                _status.value = RelayHostStatus.CONNECTED
                _statusMessage.value = null
                startClockSync(activeSocket)
                onReadyCb(code, token)
            }
            "SYNC_ACK" -> {
                handleSyncAck(json, receivedNs)
            }
            "PEER_OPEN" -> {
                val vid = json.optString("vid")
                if (vid.isNotBlank()) {
                    val remote = json.optString("remote", "").ifBlank { "relay:$vid" }
                    onPeerOpenCb(vid, remote)
                }
            }
            "PEER_MSG" -> {
                val vid = json.optString("vid")
                if (vid.isBlank()) return
                val msgObj = json.optJSONObject("msg")
                val rawMsgStr = msgObj?.toString() ?: json.optString("msg", "")
                if (rawMsgStr.isBlank()) return

                val relayRtNs = if (json.has("rt") && !json.isNull("rt")) {
                    json.optLong("rt", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                } else {
                    null
                }

                val synced = hasClockSync && relayRtNs != null
                val offset = relayToHostOffsetNs
                val hostArrivalNs = if (synced) {
                    relayRtNs!! - offset
                } else {
                    receivedNs
                }

                val parsedMsg = msgObj ?: runCatching { JSONObject(rawMsgStr) }.getOrNull()
                val outMsgStr = if (parsedMsg != null) {
                    if (synced) {
                        if (parsedMsg.has("tTouch") && !parsedMsg.isNull("tTouch")) {
                            val relayTouchNs = parsedMsg.optLong("tTouch", Long.MIN_VALUE)
                            if (relayTouchNs != Long.MIN_VALUE) {
                                parsedMsg.put("tTouch", relayTouchNs - offset)
                            } else {
                                parsedMsg.remove("tTouch")
                            }
                        }
                    } else {
                        parsedMsg.remove("tTouch")
                    }
                    parsedMsg.toString()
                } else {
                    rawMsgStr
                }

                onPeerMsgCb(vid, outMsgStr, hostArrivalNs)
            }
            "PEER_CLOSE" -> {
                val vid = json.optString("vid")
                if (vid.isNotBlank()) {
                    onPeerCloseCb(vid)
                }
            }
            "ERROR", "DENIED" -> {
                val reason = json.optString("reason", "UNKNOWN")
                if (reason == "NO_ROOM" && hostToken != null) {
                    // Room expired during brief disconnect — recreate with our code cleanly
                    hostToken = null
                    val codeToUse = activeCode ?: desiredCode
                    val create = JSONObject().put("type", "HOST_CREATE")
                    if (codeToUse.length == GameConstants.ROOM_CODE_LENGTH) {
                        create.put("code", codeToUse)
                    }
                    activeSocket?.send(create.toString())
                } else {
                    _status.value = RelayHostStatus.ERROR
                    _statusMessage.value = reason
                    onErrorCb(reason)
                }
            }
            "PONG" -> Unit
        }
    }

    private fun resetClockSync() {
        syncJob?.cancel()
        syncJob = null
        hasClockSync = false
        bestSyncRttNs = Long.MAX_VALUE
        relayToHostOffsetNs = 0L
    }

    private fun startClockSync(socket: RelaySocket?) {
        syncJob?.cancel()
        if (socket == null || !shouldRun) return
        syncJob = scope.launch {
            while (isActive && shouldRun && activeSocket === socket) {
                for (i in 0 until SYNC_BURST_SAMPLES) {
                    if (!isActive || !shouldRun || activeSocket !== socket) break
                    val c0 = timeProvider.nanoTime()
                    val payload = JSONObject()
                        .put("type", "SYNC")
                        .put("id", syncSeq.getAndIncrement())
                        .put("c0", c0)
                        .toString()
                    if (!socket.send(payload)) break
                    if (i < SYNC_BURST_SAMPLES - 1) {
                        delay(syncBurstIntervalMs)
                    }
                }
                delay(syncPeriodicIntervalMs)
            }
        }
    }

    private fun handleSyncAck(json: JSONObject, c3: Long) {
        val c0 = if (json.has("c0") && !json.isNull("c0")) json.optLong("c0", Long.MIN_VALUE) else Long.MIN_VALUE
        val h1 = if (json.has("h1") && !json.isNull("h1")) json.optLong("h1", Long.MIN_VALUE) else Long.MIN_VALUE
        val h2 = if (json.has("h2") && !json.isNull("h2")) json.optLong("h2", Long.MIN_VALUE) else Long.MIN_VALUE
        if (c0 == Long.MIN_VALUE || h1 == Long.MIN_VALUE || h2 == Long.MIN_VALUE) return
        if (h2 < h1 || c3 < c0) return
        val rtt = (c3 - c0) - (h2 - h1)
        if (rtt < 0L) return
        val d1 = h1 - c0
        val d2 = h2 - c3
        val offset = (d1 / 2L) + (d2 / 2L) + ((d1 % 2L + d2 % 2L) / 2L)
        if (!hasClockSync || rtt < bestSyncRttNs) {
            bestSyncRttNs = rtt
            relayToHostOffsetNs = offset
            hasClockSync = true
        }
    }

    private fun scheduleReconnect() {
        if (!shouldRun) return
        syncJob?.cancel()
        syncJob = null
        if (reconnectJob?.isActive == true) return
        _status.value = RelayHostStatus.RECONNECTING
        _statusMessage.value = "الاتصال بالسيرفر انقطع، بنحاول…"
        reconnectJob = scope.launch {
            val wait = backoffMs
            backoffMs = (backoffMs * 2L).coerceAtMost(8_000L)
            delay(wait)
            if (shouldRun) {
                openSocket()
            }
        }
    }

    fun sendBroadcast(msgJson: String): Boolean {
        val frame = wrapEnvelope("BROADCAST", msgJson)
        return activeSocket?.send(frame) ?: false
    }

    fun sendTo(vid: String, msgJson: String): Boolean {
        val obj = JSONObject()
            .put("type", "TO")
            .put("vid", vid)
            .put("msg", parseOrRaw(msgJson))
            .toString()
        return activeSocket?.send(obj) ?: false
    }

    fun sendAdmit(vid: String): Boolean {
        val obj = JSONObject()
            .put("type", "ADMIT")
            .put("vid", vid)
            .toString()
        return activeSocket?.send(obj) ?: false
    }

    fun sendKick(vid: String, msgJson: String? = null): Boolean {
        val obj = JSONObject()
            .put("type", "KICK")
            .put("vid", vid)
            .apply {
                if (msgJson != null) put("msg", parseOrRaw(msgJson))
            }
            .toString()
        return activeSocket?.send(obj) ?: false
    }

    fun sendPing(): Boolean {
        return activeSocket?.send("{\"type\":\"PING\"}") ?: false
    }

    fun stop(sendClose: Boolean = true) {
        shouldRun = false
        reconnectJob?.cancel()
        reconnectJob = null
        resetClockSync()
        if (sendClose) {
            runCatching { activeSocket?.send("{\"type\":\"CLOSE_ROOM\"}") }
        }
        runCatching { activeSocket?.close(1000, "host_stopped") }
        activeSocket = null
        _status.value = RelayHostStatus.IDLE
        _statusMessage.value = null
    }

    private fun wrapEnvelope(type: String, msgJson: String): String =
        JSONObject()
            .put("type", type)
            .put("msg", parseOrRaw(msgJson))
            .toString()

    private fun parseOrRaw(raw: String): Any =
        runCatching { JSONObject(raw) }.getOrElse { raw }

    companion object {
        const val SYNC_BURST_SAMPLES = 10
        const val SYNC_BURST_SAMPLE_INTERVAL_MS = 80L
        const val SYNC_PERIODIC_INTERVAL_MS = 15_000L

        fun normalizeHttpBase(url: String): String {
            val trimmed = url.trim().trimEnd('/')
            if (trimmed.isBlank()) return GameConstants.DEFAULT_RELAY_URL
            return if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun toWebSocketUrl(baseUrl: String): String {
            val normalized = normalizeHttpBase(baseUrl)
            val wsBase = when {
                normalized.startsWith("https://", ignoreCase = true) ->
                    "wss://" + normalized.substring(8)
                normalized.startsWith("http://", ignoreCase = true) ->
                    "ws://" + normalized.substring(7)
                else -> "wss://$normalized"
            }
            return if (wsBase.endsWith("/ws")) wsBase else "$wsBase/ws"
        }

        fun roomShareUrl(relayBaseUrl: String, code: String): String =
            "${normalizeHttpBase(relayBaseUrl)}/$code"

        suspend fun checkHealth(
            relayBaseUrl: String,
            timeoutMs: Long = 8_000L
        ): Boolean = withContext(Dispatchers.IO) {
            val base = normalizeHttpBase(relayBaseUrl)
            val client = OkHttpClient.Builder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url("$base/healthz").get().build()
            runCatching {
                client.newCall(req).execute().use { resp -> resp.isSuccessful }
            }.getOrDefault(false)
        }
    }
}
