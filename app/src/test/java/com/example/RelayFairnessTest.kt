package com.example

import com.example.model.GameMode
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.QuizHostServer
import com.example.network.RelayHostLink
import com.example.network.RelayHostStatus
import com.example.network.RelaySocket
import com.example.network.RelaySocketConnector
import com.example.network.RelaySocketListener
import com.example.network.TimeProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class RelayFairnessTest {

    companion object {
        private const val RELAY_OFFSET_NS = 7_000_000_000L // +7 s ahead of host clock
    }

    private class FakeHostClock(initialMs: Long = 10_000L) : TimeProvider {
        @Volatile
        var nowNs: Long = initialMs * 1_000_000L

        override fun elapsedRealtime(): Long = nowNs / 1_000_000L
        override fun nanoTime(): Long = nowNs
    }

    private class RecordingSocket(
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

    private class RecordingConnector : RelaySocketConnector {
        val sockets = CopyOnWriteArrayList<RecordingSocket>()

        override fun open(wsUrl: String, listener: RelaySocketListener): RelaySocket {
            val socket = RecordingSocket(listener)
            sockets += socket
            listener.onOpen(socket)
            return socket
        }
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(15L)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    private fun performSyncExchange(
        sock: RecordingSocket,
        hostClock: FakeHostClock,
        relayOffsetNs: Long = RELAY_OFFSET_NS,
        oneWayMs: Long = 6L
    ) {
        waitUntil { sock.sentFrames.any { JSONObject(it).optString("type") == "SYNC" } }
        val syncReq = JSONObject(sock.sentFrames.last { JSONObject(it).optString("type") == "SYNC" })
        val c0 = syncReq.getLong("c0")
        val h1 = c0 + oneWayMs * 1_000_000L + relayOffsetNs
        val h2 = h1 + 500_000L // 0.5 ms relay processing
        hostClock.nowNs = c0 + oneWayMs * 2L * 1_000_000L + 500_000L
        sock.listener.onMessage(
            JSONObject()
                .put("type", "SYNC_ACK")
                .put("id", syncReq.get("id"))
                .put("c0", c0)
                .put("h1", h1)
                .put("h2", h2)
                .toString(),
            hostClock.nowNs
        )
    }

    private fun setupOnlineMatchWithSyncedRelay(): Triple<QuizHostServer, FakeHostClock, RecordingSocket> {
        val hostClock = FakeHostClock(10_000L)
        val connector = RecordingConnector()
        val server = QuizHostServer(
            timeProvider = hostClock,
            htmlProvider = { "<html></html>" },
            relayConnector = connector
        )
        server.start(
            roomName = "غرفة العدالة",
            mode = GameMode.TEAMS,
            teamCount = 2,
            teamNames = emptyMap(),
            connectionMode = RoomConnectionMode.ONLINE,
            relayUrl = "https://relay.example.com"
        )
        waitUntil { connector.sockets.isNotEmpty() }
        val sock = connector.sockets.first()
        val code = server.security.code

        sock.listener.onMessage(
            JSONObject()
                .put("type", "HOST_READY")
                .put("code", code)
                .put("hostToken", "tok_1")
                .toString(),
            hostClock.nowNs
        )
        waitUntil { server.relayStatus.value == RelayHostStatus.CONNECTED }

        // Admit two players A (v1) and B (v2)
        sock.listener.onMessage(
            JSONObject()
                .put("type", "PEER_OPEN")
                .put("vid", "v1")
                .toString(),
            hostClock.nowNs
        )
        sock.listener.onMessage(
            JSONObject()
                .put("type", "PEER_MSG")
                .put("vid", "v1")
                .put(
                    "msg",
                    JSONObject()
                        .put("type", "JOIN")
                        .put("code", code)
                        .put("playerId", "pA")
                        .put("name", "أحمد")
                        .put("team", "RED")
                )
                .put("rt", hostClock.nowNs + RELAY_OFFSET_NS)
                .toString(),
            hostClock.nowNs
        )

        sock.listener.onMessage(
            JSONObject()
                .put("type", "PEER_OPEN")
                .put("vid", "v2")
                .toString(),
            hostClock.nowNs
        )
        sock.listener.onMessage(
            JSONObject()
                .put("type", "PEER_MSG")
                .put("vid", "v2")
                .put(
                    "msg",
                    JSONObject()
                        .put("type", "JOIN")
                        .put("code", code)
                        .put("playerId", "pB")
                        .put("name", "سارة")
                        .put("team", "BLUE")
                )
                .put("rt", hostClock.nowNs + RELAY_OFFSET_NS)
                .toString(),
            hostClock.nowNs
        )

        return Triple(server, hostClock, sock)
    }

    @Test
    fun `RelayHostLink runs 10-sample SYNC burst and keeps min-RTT sample for 7s offset`() {
        val hostClock = FakeHostClock(1_000L)
        val connector = RecordingConnector()
        val link = RelayHostLink(
            timeProvider = hostClock,
            connector = connector,
            syncBurstIntervalMs = 5L,
            syncPeriodicIntervalMs = 15_000L
        )
        val delivered = CopyOnWriteArrayList<Triple<String, String, Long>>()

        try {
            link.start(
                relayBaseUrl = "https://relay.example.com",
                code = "123456",
                onReady = { _, _ -> },
                onPeerOpen = { _, _ -> },
                onPeerMsg = { vid, msg, arrivalNs -> delivered += Triple(vid, msg, arrivalNs) },
                onPeerClose = { _ -> }
            )
            val sock = connector.sockets.first()
            assertFalse(link.isClockSynced)

            sock.listener.onMessage(
                """{"type":"HOST_READY","code":"123456","hostToken":"tok_sync"}""",
                hostClock.nowNs
            )

            // All 10 burst samples are emitted
            waitUntil {
                sock.sentFrames.count { JSONObject(it).optString("type") == "SYNC" } >= 10
            }
            val syncFrames = sock.sentFrames
                .map { JSONObject(it) }
                .filter { it.optString("type") == "SYNC" }
            assertEquals(10, syncFrames.size)

            // Sample 1: noisy asymmetric RTT = 80 ms (+6 ms skewed offset)
            val c0First = syncFrames[0].getLong("c0")
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "SYNC_ACK")
                    .put("id", syncFrames[0].get("id"))
                    .put("c0", c0First)
                    .put("h1", c0First + 46_000_000L + RELAY_OFFSET_NS)
                    .put("h2", c0First + 46_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                c0First + 80_000_000L
            )
            assertTrue(link.isClockSynced)
            assertEquals(80_000_000L, link.bestRttNs)
            assertEquals(RELAY_OFFSET_NS + 6_000_000L, link.clockOffsetNs)

            // Sample 2: clean symmetric lowest RTT = 10 ms -> exact 7s offset overwrites
            val c0Best = syncFrames[1].getLong("c0")
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "SYNC_ACK")
                    .put("id", syncFrames[1].get("id"))
                    .put("c0", c0Best)
                    .put("h1", c0Best + 5_000_000L + RELAY_OFFSET_NS)
                    .put("h2", c0Best + 5_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                c0Best + 10_000_000L
            )
            assertEquals(10_000_000L, link.bestRttNs)
            assertEquals(RELAY_OFFSET_NS, link.clockOffsetNs)

            // Sample 3: worse RTT = 50 ms with skewed offset MUST NOT overwrite min-RTT sample
            val c0Worse = syncFrames[2].getLong("c0")
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "SYNC_ACK")
                    .put("id", syncFrames[2].get("id"))
                    .put("c0", c0Worse)
                    .put("h1", c0Worse + 45_000_000L + RELAY_OFFSET_NS)
                    .put("h2", c0Worse + 45_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                c0Worse + 50_000_000L
            )
            assertEquals(10_000_000L, link.bestRttNs)
            assertEquals(RELAY_OFFSET_NS, link.clockOffsetNs)

            // Verify PEER_MSG rt & tTouch are both converted to host clock via offset
            val relayBuzzRt = 5_050_000_000L + RELAY_OFFSET_NS
            val relayBuzzTouch = 5_020_000_000L + RELAY_OFFSET_NS
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v1")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pA")
                            .put("tTouch", relayBuzzTouch)
                    )
                    .put("rt", relayBuzzRt)
                    .toString(),
                hostClock.nowNs
            )
            assertEquals(1, delivered.size)
            assertEquals(5_050_000_000L, delivered[0].third)
            assertEquals(5_020_000_000L, JSONObject(delivered[0].second).getLong("tTouch"))
        } finally {
            link.stop()
        }
    }

    @Test
    fun `earlier press arriving later wins across 7s relay clock offset`() {
        val (server, hostClock, sock) = setupOnlineMatchWithSyncedRelay()
        try {
            performSyncExchange(sock, hostClock, RELAY_OFFSET_NS)
            hostClock.nowNs = 20_000_000_000L // Gate opens at 20,000 ms host (27,000 ms relay)
            server.startMatch()

            // pA presses at 20,030 ms host (27,030 ms relay), arrives at relay at 27,035 ms, host sees frame at 20,040 ms
            hostClock.nowNs = 20_040_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v1")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pA")
                            .put("tTouch", 20_030_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_035_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )
            assertNull(server.engine.snapshot().activeResponderId)
            assertTrue(server.engine.isPendingWindowOpen())

            // pB pressed EARLIER at 20,010 ms host (27,010 ms relay), arrived LATER at relay at 27,048 ms, host at 20,055 ms
            hostClock.nowNs = 20_055_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v2")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pB")
                            .put("tTouch", 20_010_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_048_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )

            // Close 40ms window opened at pA's converted arrival (20,035 ms -> closes at 20,075 ms)
            hostClock.nowNs = 20_080_000_000L
            val (changed, snap) = server.engine.tick()
            assertTrue(changed)
            assertEquals("pB", snap.activeResponderId)
            assertEquals(listOf("pB", "pA"), snap.buzzOrder.map { it.playerId })
            assertEquals(20_000L, snap.buzzOrder[1].deltaMicros)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `cheater claiming touch before gate opened is rejected under 7s relay clock offset`() {
        val (server, hostClock, sock) = setupOnlineMatchWithSyncedRelay()
        try {
            performSyncExchange(sock, hostClock, RELAY_OFFSET_NS)
            hostClock.nowNs = 20_000_000_000L // Gate opens at 20,000 ms host (27,000 ms relay)
            server.startMatch()

            // Cheater claims press at 19,950 ms host (50 ms BEFORE gate opened!), arrives at 20,020 ms host
            hostClock.nowNs = 20_025_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v2")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pB")
                            .put("tTouch", 19_950_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_020_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )
            assertFalse("Pre-gate cheater must NOT open pending window", server.engine.isPendingWindowOpen())
            assertNull(server.engine.snapshot().activeResponderId)

            // Honest player A presses after gate opened at 20,015 ms host
            hostClock.nowNs = 20_030_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v1")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pA")
                            .put("tTouch", 20_015_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_025_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )
            assertTrue(server.engine.isPendingWindowOpen())

            hostClock.nowNs = 20_070_000_000L
            val (_, snap) = server.engine.tick()
            assertEquals("pA", snap.activeResponderId)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `before first sync completes host falls back to local arrival time and drops tTouch`() {
        val (server, hostClock, sock) = setupOnlineMatchWithSyncedRelay()
        try {
            // Do NOT reply to SYNC — host is not yet clock-synced with relay
            hostClock.nowNs = 20_000_000_000L
            server.startMatch()

            // pA arrives FIRST on host local clock at 20,010 ms with a later claimed tTouch (20,025 ms)
            hostClock.nowNs = 20_010_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v1")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pA")
                            .put("tTouch", 20_025_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_030_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )

            // pB arrives SECOND on host local clock at 20,030 ms claiming an earlier tTouch (20,002 ms) & earlier rt
            hostClock.nowNs = 20_030_000_000L
            sock.listener.onMessage(
                JSONObject()
                    .put("type", "PEER_MSG")
                    .put("vid", "v2")
                    .put(
                        "msg",
                        JSONObject()
                            .put("type", "BUZZ")
                            .put("playerId", "pB")
                            .put("tTouch", 20_002_000_000L + RELAY_OFFSET_NS)
                    )
                    .put("rt", 20_015_000_000L + RELAY_OFFSET_NS)
                    .toString(),
                hostClock.nowNs
            )

            // Because sync has not completed, tTouch is dropped & rt is ignored; host arrival order wins (pA)
            hostClock.nowNs = 20_060_000_000L
            val (changed, snap) = server.engine.tick()
            assertTrue(changed)
            assertEquals("pA", snap.activeResponderId)
            assertEquals(listOf("pA", "pB"), snap.buzzOrder.map { it.playerId })
            assertEquals(20_000L, snap.buzzOrder[1].deltaMicros)
        } finally {
            server.stop()
        }
    }
}
