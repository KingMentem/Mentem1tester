package com.example

import com.example.model.GameMode
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.QuizGameEngine
import com.example.network.QuizHostServer
import com.example.network.RelayHostStatus
import com.example.network.RelaySocket
import com.example.network.RelaySocketConnector
import com.example.network.RelaySocketListener
import com.example.network.RoomSecurity
import com.example.network.TimeProvider
import com.example.network.WebBuzzerServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

class RelayAndWebProtocolTest {

    private class FakeClock(initialMs: Long = 10_000L) : TimeProvider {
        var nowNs: Long = initialMs * 1_000_000L
        override fun elapsedRealtime(): Long = nowNs / 1_000_000L
        override fun nanoTime(): Long = nowNs
    }

    private class FakeRelayConnector : RelaySocketConnector {
        val sockets = CopyOnWriteArrayList<FakeRelaySocket>()
        val listeners = CopyOnWriteArrayList<RelaySocketListener>()
        val openedUrls = CopyOnWriteArrayList<String>()

        override fun open(wsUrl: String, listener: RelaySocketListener): RelaySocket {
            openedUrls += wsUrl
            val socket = FakeRelaySocket(listener)
            sockets += socket
            listeners += listener
            listener.onOpen(socket)
            return socket
        }
    }

    private class FakeRelaySocket(
        val listener: RelaySocketListener
    ) : RelaySocket {
        val sentFrames = CopyOnWriteArrayList<String>()
        @Volatile
        var closed: Boolean = false

        override fun send(text: String): Boolean {
            if (closed) return false
            sentFrames += text
            return true
        }

        override fun close(code: Int, reason: String) {
            closed = true
        }
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun `online host server opens no LAN socket and speaks relay protocol`() {
        val clock = FakeClock(1_000L)
        val connector = FakeRelayConnector()
        val server = QuizHostServer(
            timeProvider = clock,
            htmlProvider = { "<!doctype html><html><body>ok</body></html>" },
            relayConnector = connector
        )

        try {
            server.start(
                roomName = "غرفة أونلاين",
                mode = GameMode.TEAMS,
                teamCount = 2,
                teamNames = emptyMap(),
                connectionMode = RoomConnectionMode.ONLINE,
                relayUrl = "https://relay.example.com"
            )

            waitUntil { connector.sockets.isNotEmpty() }
            assertFalse("ONLINE mode must NOT open LAN ServerSocket", server.isLanSocketOpenForTest())
            assertEquals("wss://relay.example.com/ws", connector.openedUrls.first())

            val code = server.security.code
            assertEquals(6, code.length)
            assertEquals("https://relay.example.com/$code", server.currentShareLink())

            val sock1 = connector.sockets.first()
            waitUntil { sock1.sentFrames.isNotEmpty() }
            val createJson = JSONObject(sock1.sentFrames.first())
            assertEquals("HOST_CREATE", createJson.getString("type"))
            assertEquals(code, createJson.getString("code"))

            // Relay confirms room creation
            sock1.listener.onMessage(
                JSONObject()
                    .put("type", "HOST_READY")
                    .put("code", code)
                    .put("hostToken", "tok_secret_1")
                    .toString(),
                clock.nanoTime()
            )
            waitUntil { server.relayStatus.value == RelayHostStatus.CONNECTED }

            // Unauthenticated BUZZ must be ignored
            sock1.sentFrames.clear()
            server.simulateRelayPeerOpenForTest("v1", "1.2.3.4")
            server.simulateRelayPeerMessageForTest("v1", """{"type":"BUZZ","playerId":"p1"}""", clock.nanoTime())
            assertTrue(sock1.sentFrames.none { JSONObject(it).optString("type") == "BROADCAST" })

            // Wrong code in JOIN gets DENIED(BAD_CODE) via TO
            server.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"JOIN","code":"000000","playerId":"p1","name":"أحمد","team":"RED"}""",
                clock.nanoTime()
            )
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    o.optString("type") == "TO" &&
                        o.optString("vid") == "v1" &&
                        o.optJSONObject("msg")?.optString("type") == "DENIED" &&
                        o.optJSONObject("msg")?.optString("reason") == "BAD_CODE"
                }
            )

            // Correct code admits two peers, and a mutation sends ONE BROADCAST frame
            sock1.sentFrames.clear()
            server.simulateRelayPeerMessageForTest(
                "v1",
                JSONObject()
                    .put("type", "JOIN")
                    .put("code", code)
                    .put("playerId", "p1")
                    .put("name", "أحمد")
                    .put("team", "RED")
                    .toString(),
                clock.nanoTime()
            )
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    o.optString("type") == "ADMIT" && o.optString("vid") == "v1"
                }
            )

            server.simulateRelayPeerOpenForTest("v2", "5.6.7.8")
            server.simulateRelayPeerMessageForTest(
                "v2",
                JSONObject()
                    .put("type", "JOIN")
                    .put("code", code)
                    .put("playerId", "p2")
                    .put("name", "سارة")
                    .put("team", "BLUE")
                    .toString(),
                clock.nanoTime()
            )

            sock1.sentFrames.clear()
            server.startMatch()
            val broadcasts = sock1.sentFrames.filter { JSONObject(it).optString("type") == "BROADCAST" }
            assertEquals("Expected exactly ONE BROADCAST frame for multiple peers", 1, broadcasts.size)

            // SYNC -> SYNC_ACK and PING -> PONG
            sock1.sentFrames.clear()
            server.simulateRelayPeerMessageForTest("v1", """{"type":"SYNC","id":9,"c0":123456}""", clock.nanoTime())
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    val m = o.optJSONObject("msg")
                    o.optString("type") == "TO" &&
                        m?.optString("type") == "SYNC_ACK" &&
                        m.optLong("c0") == 123456L &&
                        m.has("h1") && m.has("h2")
                }
            )

            server.simulateRelayPeerMessageForTest("v1", """{"type":"PING","ackSeq":4,"epoch":1}""", clock.nanoTime())
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    val m = o.optJSONObject("msg")
                    o.optString("type") == "TO" &&
                        m?.optString("type") == "PONG" &&
                        m.optLong("ackSeq") == 4L
                }
            )

            // Buzz -> advance fake clock past fairness window -> dismissBuzz() sends PRESS_IGNORED to p1
            server.simulateRelayPeerMessageForTest("v1", """{"type":"BUZZ","playerId":"p1"}""", clock.nanoTime())
            clock.nowNs += 100_000_000L
            waitUntil { server.engine.snapshot().activeResponderId == "p1" }
            sock1.sentFrames.clear()
            server.dismissBuzz()
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    o.optString("type") == "TO" &&
                        o.optString("vid") == "v1" &&
                        o.optJSONObject("msg")?.optString("type") == "PRESS_IGNORED"
                }
            )

            // removePlayer sends KICK
            sock1.sentFrames.clear()
            server.removePlayer("p2")
            assertTrue(
                sock1.sentFrames.any { raw ->
                    val o = JSONObject(raw)
                    o.optString("type") == "KICK" && o.optString("vid") == "v2"
                }
            )

            // Drop socket and verify HOST_RESUME with code + hostToken on reconnect
            sock1.listener.onFailure("network_drop")
            waitUntil(timeoutMs = 3_000L) { connector.sockets.size >= 2 }
            val sock2 = connector.sockets[1]
            waitUntil { sock2.sentFrames.isNotEmpty() }
            val resumeJson = JSONObject(sock2.sentFrames.first())
            assertEquals("HOST_RESUME", resumeJson.getString("type"))
            assertEquals(code, resumeJson.getString("code"))
            assertEquals("tok_secret_1", resumeJson.getString("hostToken"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `web buzzer server serves asset routes and speaks shared ws protocol`() {
        val clock = FakeClock(5_000L)
        val engine = QuizGameEngine(timeProvider = clock)
        val security = RoomSecurity()
        val server = WebBuzzerServer(
            engine = engine,
            security = security,
            onStateMutated = {},
            timeProvider = clock
        )

        server.start(preferredPort = 0)
        try {
            waitUntil { server.webPort.value != 8990 && server.webPort.value > 0 }
            val port = server.webPort.value

            // Verify HTTP GET / and GET /<6 digits>
            val rootHtml = httpGet("127.0.0.1", port, "/")
            assertTrue(rootHtml.startsWith("HTTP/1.1 200 OK"))
            assertFalse("Served HTML must contain zero '$'", rootHtml.contains('$'))

            val codeHtml = httpGet("127.0.0.1", port, "/${security.code}")
            assertTrue(codeHtml.startsWith("HTTP/1.1 200 OK"))
            assertFalse(codeHtml.contains('$'))

            val removedRoute = httpGet("127.0.0.1", port, "/api/info")
            assertTrue(removedRoute.startsWith("HTTP/1.1 404 Not Found"))

            // WebSocket client handshake & protocol test
            Socket("127.0.0.1", port).use { ws ->
                ws.soTimeout = 3_000
                val out = ws.getOutputStream()
                val input = BufferedInputStream(ws.getInputStream())

                val key = Base64.getEncoder().encodeToString(ByteArray(16) { it.toByte() })
                val upgradeReq = buildString {
                    append("GET /ws HTTP/1.1\r\n")
                    append("Host: 127.0.0.1:$port\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Key: $key\r\n")
                    append("Sec-WebSocket-Version: 13\r\n\r\n")
                }
                out.write(upgradeReq.toByteArray(Charsets.US_ASCII))
                out.flush()

                val respHeaders = readHttpHeaderBlock(input)
                assertTrue(respHeaders.contains("101 Switching Protocols"))

                // INFO with wrong code -> DENIED
                val badCode = if (security.code == "000000") "111111" else "000000"
                writeMaskedWsText(out, """{"type":"INFO","code":"$badCode"}""")
                val deniedJson = JSONObject(readWsTextFrame(input))
                assertEquals("DENIED", deniedJson.getString("type"))

                // INFO with valid code -> ROOM_INFO
                writeMaskedWsText(out, """{"type":"INFO","code":"${security.code}"}""")
                val roomInfoJson = JSONObject(readWsTextFrame(input))
                assertEquals("ROOM_INFO", roomInfoJson.getString("type"))

                // JOIN -> STATE
                writeMaskedWsText(
                    out,
                    """{"type":"JOIN","code":"${security.code}","playerId":"web_1","name":"ليلى","team":"RED"}"""
                )
                val firstAfterJoin = readNextJsonMatching(input) { it.optString("type") == "STATE" }
                assertEquals("STATE", firstAfterJoin.getString("type"))

                // SYNC -> SYNC_ACK
                writeMaskedWsText(out, """{"type":"SYNC","id":3,"c0":987654}""")
                val syncAck = readNextJsonMatching(input) { it.optString("type") == "SYNC_ACK" }
                assertEquals(987654L, syncAck.getLong("c0"))
                assertTrue(syncAck.has("h1") && syncAck.has("h2"))

                // PING -> PONG
                writeMaskedWsText(out, """{"type":"PING","ackSeq":12,"epoch":1}""")
                val pong = readNextJsonMatching(input) { it.optString("type") == "PONG" }
                assertEquals(12L, pong.getLong("ackSeq"))

                // sendPressIgnored -> PRESS_IGNORED
                server.sendPressIgnored("web_1")
                val ignored = readNextJsonMatching(input) { it.optString("type") == "PRESS_IGNORED" }
                assertEquals("PRESS_IGNORED", ignored.getString("type"))
            }
        } finally {
            server.stop()
        }
    }

    private fun httpGet(host: String, port: Int, path: String): String {
        Socket(host, port).use { s ->
            s.soTimeout = 3_000
            val out = s.getOutputStream()
            out.write("GET $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            return s.getInputStream().readBytes().toString(Charsets.UTF_8)
        }
    }

    private fun readHttpHeaderBlock(input: InputStream): String {
        val baos = ByteArrayOutputStream()
        var matched = 0
        while (baos.size() < 8192) {
            val b = input.read()
            if (b == -1) break
            baos.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        return baos.toString("UTF-8")
    }

    private fun writeMaskedWsText(out: OutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
        out.write(0x81)
        when {
            payload.size <= 125 -> out.write(0x80 or payload.size)
            payload.size <= 65535 -> {
                out.write(0x80 or 126)
                out.write((payload.size ushr 8) and 0xFF)
                out.write(payload.size and 0xFF)
            }
            else -> error("Payload too large for test helper")
        }
        out.write(mask)
        val masked = ByteArray(payload.size) { i ->
            (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        out.write(masked)
        out.flush()
    }

    private fun readWsTextFrame(input: InputStream): String {
        while (true) {
            val b1 = input.read()
            if (b1 == -1) error("Unexpected EOF reading WS frame")
            val b2 = input.read()
            if (b2 == -1) error("Unexpected EOF reading WS length")
            val opcode = b1 and 0x0F
            var len = (b2 and 0x7F).toLong()
            if (len == 126L) {
                val hi = input.read()
                val lo = input.read()
                len = ((hi shl 8) or lo).toLong()
            } else if (len == 127L) {
                val buf = ByteArray(8)
                readExact(input, buf)
                len = 0L
                for (b in buf) len = (len shl 8) or (b.toLong() and 0xFFL)
            }
            val payload = ByteArray(len.toInt())
            if (payload.isNotEmpty()) readExact(input, payload)
            if (opcode == 0x1) {
                return String(payload, Charsets.UTF_8)
            }
        }
    }

    private fun readNextJsonMatching(input: InputStream, predicate: (JSONObject) -> Boolean): JSONObject {
        repeat(10) {
            val raw = readWsTextFrame(input)
            val json = JSONObject(raw)
            if (predicate(json)) return json
        }
        error("Did not receive expected WS message within 10 frames")
    }

    private fun readExact(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n <= 0) error("Unexpected EOF in readExact")
            off += n
        }
    }
}
