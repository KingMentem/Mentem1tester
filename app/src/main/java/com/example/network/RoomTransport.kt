package com.example.network

import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.TeamSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class DiscoveredHostEndpoint(
    val host: String,
    val port: Int,
    val info: RoomInfo
)

sealed class DiscoveryLookupResult {
    data class FoundLan(val host: String, val port: Int, val info: RoomInfo) : DiscoveryLookupResult()
    data class FoundRelay(val relayUrl: String, val info: RoomInfo) : DiscoveryLookupResult()
    data class Denied(val reason: String, val lockSec: Int) : DiscoveryLookupResult()
    data object Unreachable : DiscoveryLookupResult()
}

interface RoomTransport {
    fun connect(code: String, playerId: String, playerName: String, team: TeamSide)
    fun sendBuzz(playerId: String, touchNs: Long?)
    fun changeTeam(playerId: String, team: TeamSide)
    fun disconnect()
}

fun parseRoomInfoJson(json: JSONObject): RoomInfoResult {
    return when (json.optString("type")) {
        "ROOM_INFO" -> {
            val arr = json.optJSONArray("teams")
            val teams = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            RoomTeamInfo(
                                id = o.optString("id"),
                                name = o.optString("name"),
                                count = o.optInt("count", 0),
                                colorHex = o.optString("color", "#FF3B5C")
                            )
                        )
                    }
                }
            }
            val parsedMode = runCatching {
                GameMode.valueOf(json.optString("mode", GameMode.TEAMS.name))
            }.getOrDefault(GameMode.TEAMS)
            RoomInfoResult.Ok(
                RoomInfo(
                    roomName = json.optString("roomName"),
                    phase = json.optString("phase"),
                    allowTeamSwitch = json.optBoolean("allowTeamSwitch", true),
                    teams = teams,
                    mode = parsedMode,
                    teamCount = json.optInt("teamCount", GameConstants.MIN_TEAMS)
                        .coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS)
                )
            )
        }
        "DENIED", "ERROR" -> {
            val reason = json.optString("reason", "BAD_CODE")
            RoomInfoResult.Denied(reason, json.optInt("lockSec", 0))
        }
        else -> RoomInfoResult.Unreachable
    }
}

fun mapDeniedReasonToArabic(reason: String, lockSec: Int = 60): String = when (reason) {
    "LOCKED" -> "محاولات كتير غلط — استنى $lockSec ثانية"
    "KICKED" -> "الحكم استبعدك من الغرفة"
    "FULL" -> "الغرفة اكتملت (30 لاعب)"
    "NO_ROOM" -> "مفيش غرفة بالكود ده"
    "SERVER_FULL" -> "السيرفر زحمة دلوقتي، جرّب تاني"
    "ROOM_CLOSED" -> "الحكم قفل الغرفة"
    else -> "الكود غلط"
}

/**
 * Broadcasts `MENTEM_FIND|<code>` on local Wi-Fi interfaces and waits up to [timeoutMs]
 * for a host to answer `MENTEM_HERE|<code>|<ip>|<port>`.
 * Player-side only: holds a Wi-Fi MulticastLock and binds the UDP socket to the Wi-Fi Network when available.
 */
suspend fun discoverLanHostByCode(
    code: String,
    timeoutMs: Long = 1_500L,
    lanPlatform: LanTransportPlatform = DefaultLanTransportPlatform
): Pair<String, Int>? = withContext(Dispatchers.IO) {
    val cleanCode = code.trim()
    if (cleanCode.isEmpty()) return@withContext null
    var socket: DatagramSocket? = null
    val multicastLock = lanPlatform.acquireMulticastLock("mentem_lan_discovery")
    val wifiHandle = lanPlatform.acquireWifiNetwork()
    try {
        socket = DatagramSocket().apply {
            broadcast = true
            soTimeout = timeoutMs.toInt().coerceAtLeast(300)
        }
        wifiHandle.bindUdpSocket(socket)
        val probeBytes = "MENTEM_FIND|$cleanCode".toByteArray(Charsets.UTF_8)
        val targets = collectLanBroadcastTargets()
        for (addr in targets) {
            runCatching {
                socket.send(DatagramPacket(probeBytes, probeBytes.size, addr, GameConstants.DISCOVERY_UDP_PORT))
            }
        }
        val buf = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val pkt = DatagramPacket(buf, buf.size)
            try {
                socket.receive(pkt)
            } catch (_: Throwable) {
                break
            }
            val msg = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
            if (msg.startsWith("MENTEM_HERE|")) {
                val parts = msg.split('|')
                val replyCode = parts.getOrNull(1)?.trim().orEmpty()
                val ip = parts.getOrNull(2)?.trim().orEmpty()
                val port = parts.getOrNull(3)?.trim()?.toIntOrNull() ?: GameConstants.SERVER_PORT
                if (replyCode == cleanCode && ip.isNotEmpty()) {
                    return@withContext ip to port
                }
            }
        }
        null
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { socket?.close() }
        runCatching { wifiHandle.release() }
        runCatching { multicastLock.close() }
    }
}

private fun collectLanBroadcastTargets(): List<InetAddress> {
    val targets = linkedSetOf<InetAddress>()
    runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
    runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        for (intf in interfaces) {
            if (!intf.isUp || intf.isLoopback) continue
            for (ifAddr in intf.interfaceAddresses) {
                val broadcast = ifAddr.broadcast
                if (broadcast is Inet4Address) {
                    targets.add(broadcast)
                }
            }
        }
    }
    return targets.toList()
}

suspend fun fetchRoomInfoTcp(
    host: String,
    port: Int,
    code: String,
    lanPlatform: LanTransportPlatform = DefaultLanTransportPlatform
): RoomInfoResult =
    withContext(Dispatchers.IO) {
        var s: Socket? = null
        val wifiHandle = lanPlatform.acquireWifiNetwork()
        try {
            s = wifiHandle.createTcpSocket()
            s.soTimeout = 4_000
            s.connect(InetSocketAddress(host, port), 3_000)
            val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            w.write(JSONObject().put("type", "INFO").put("code", code).toString())
            w.newLine()
            w.flush()
            val line = r.readLine() ?: return@withContext RoomInfoResult.Unreachable
            parseRoomInfoJson(JSONObject(line))
        } catch (_: Throwable) {
            RoomInfoResult.Unreachable
        } finally {
            runCatching { s?.close() }
            runCatching { wifiHandle.release() }
        }
    }

/**
 * Fetches ROOM_INFO from the online relay server over WebSocket, retrying up to [timeoutMs] (~70s)
 * when the relay instance is waking from sleep and invoking [onWakingUp] if it takes > 1.5s.
 */
suspend fun fetchRoomInfoRelayWs(
    relayBaseUrl: String,
    code: String,
    timeoutMs: Long = GameConstants.RELAY_WARMUP_TIMEOUT_MS,
    onWakingUp: (Boolean) -> Unit = {}
): RoomInfoResult = withContext(Dispatchers.IO) {
    val wsUrl = RelayHostLink.toWebSocketUrl(relayBaseUrl)
    val startMs = System.currentTimeMillis()
    val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    while (System.currentTimeMillis() - startMs < timeoutMs) {
        if (System.currentTimeMillis() - startMs > 1_500L) {
            onWakingUp(true)
        }
        val attemptResult = withTimeoutOrNull(14_000L) {
            suspendCancellableCoroutine<RoomInfoResult> { cont ->
                var completed = false
                val ws = client.newWebSocket(
                    Request.Builder().url(wsUrl).build(),
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            webSocket.send(
                                JSONObject().put("type", "INFO").put("code", code).toString()
                            )
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if (completed) return
                            val parsed = runCatching { parseRoomInfoJson(JSONObject(text)) }
                                .getOrDefault(RoomInfoResult.Unreachable)
                            if (parsed != RoomInfoResult.Unreachable) {
                                completed = true
                                webSocket.close(1000, "done")
                                if (cont.isActive) cont.resume(parsed)
                            }
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            if (!completed) {
                                completed = true
                                if (cont.isActive) cont.resume(RoomInfoResult.Unreachable)
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            if (!completed) {
                                completed = true
                                if (cont.isActive) cont.resume(RoomInfoResult.Unreachable)
                            }
                        }
                    }
                )
                cont.invokeOnCancellation { runCatching { ws.cancel() } }
            }
        } ?: RoomInfoResult.Unreachable

        when (attemptResult) {
            is RoomInfoResult.Ok -> return@withContext attemptResult
            is RoomInfoResult.Denied -> {
                if (attemptResult.reason == "NO_ROOM" ||
                    attemptResult.reason == "BAD_CODE" ||
                    attemptResult.reason == "LOCKED"
                ) {
                    return@withContext attemptResult
                }
            }
            RoomInfoResult.Unreachable -> Unit
        }
        onWakingUp(true)
        delay(2_000L)
    }
    RoomInfoResult.Unreachable
}

/**
 * Parallel discovery for a 6-digit room code:
 * - Tries LAN UDP + TCP in parallel with Relay WebSocket.
 * - Prefers LAN if found; falls back seamlessly to Relay (with warmup retry).
 */
suspend fun lookupRoomAuto(
    code: String,
    relayBaseUrl: String,
    manualHostInput: String? = null,
    lanPlatform: LanTransportPlatform = DefaultLanTransportPlatform,
    onRelayWakingUp: (Boolean) -> Unit = {}
): DiscoveryLookupResult = coroutineScope {
    val cleanManual = manualHostInput?.trim().orEmpty()
    if (cleanManual.isNotEmpty()) {
        val parsed = RoomCodeUtil.parseHostAndPort(cleanManual)
            ?: return@coroutineScope DiscoveryLookupResult.Unreachable
        return@coroutineScope when (val r = fetchRoomInfoTcp(parsed.first, parsed.second, code, lanPlatform)) {
            is RoomInfoResult.Ok -> DiscoveryLookupResult.FoundLan(parsed.first, parsed.second, r.info)
            is RoomInfoResult.Denied -> DiscoveryLookupResult.Denied(r.reason, r.lockSec)
            RoomInfoResult.Unreachable -> DiscoveryLookupResult.Unreachable
        }
    }

    val lanDeferred = async {
        val endpoint = discoverLanHostByCode(code, timeoutMs = 1_500L, lanPlatform = lanPlatform)
            ?: return@async null
        when (val res = fetchRoomInfoTcp(endpoint.first, endpoint.second, code, lanPlatform)) {
            is RoomInfoResult.Ok -> DiscoveryLookupResult.FoundLan(endpoint.first, endpoint.second, res.info)
            is RoomInfoResult.Denied -> DiscoveryLookupResult.Denied(res.reason, res.lockSec)
            RoomInfoResult.Unreachable -> null
        }
    }

    val relayDeferred = async {
        when (val res = fetchRoomInfoRelayWs(relayBaseUrl, code, onWakingUp = onRelayWakingUp)) {
            is RoomInfoResult.Ok -> DiscoveryLookupResult.FoundRelay(relayBaseUrl, res.info)
            is RoomInfoResult.Denied -> DiscoveryLookupResult.Denied(res.reason, res.lockSec)
            RoomInfoResult.Unreachable -> null
        }
    }

    val lanFirst = lanDeferred.await()
    if (lanFirst is DiscoveryLookupResult.FoundLan) {
        relayDeferred.cancel()
        return@coroutineScope lanFirst
    }
    val relayRes = relayDeferred.await()
    if (relayRes != null) {
        return@coroutineScope relayRes
    }
    if (lanFirst != null) {
        return@coroutineScope lanFirst
    }
    DiscoveryLookupResult.Unreachable
}
