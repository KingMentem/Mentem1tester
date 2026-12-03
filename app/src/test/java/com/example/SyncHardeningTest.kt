package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.model.ConnectedDeviceInfo
import com.example.model.ExpiryLockScope
import com.example.model.GameMode
import com.example.model.MatchPhase
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.ConnectionStatus
import com.example.network.DefaultLanSocketNetworkHandle
import com.example.network.LanSocketNetworkHandle
import com.example.network.LanTransportPlatform
import com.example.network.PlayerConnectionHealth
import com.example.network.QuizClientConnection
import com.example.network.QuizHostServer
import com.example.network.RelaySocket
import com.example.network.RelaySocketConnector
import com.example.network.RelaySocketListener
import com.example.network.RoomInfoResult
import com.example.network.TimeProvider
import com.example.network.discoverLanHostByCode
import com.example.network.fetchRoomInfoTcp
import com.example.ui.screens.PlayerConnectionChip
import com.example.ui.screens.RefereeControlSheetContent
import com.example.ui.theme.QuizBuzzerTheme
import com.example.util.ltr
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncHardeningTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class MutableFakeClock(initialMs: Long = 1_000L) : TimeProvider {
        @Volatile
        var nowNs: Long = initialMs * 1_000_000L

        var nowMs: Long
            get() = nowNs / 1_000_000L
            set(value) {
                nowNs = value * 1_000_000L
            }

        override fun elapsedRealtime(): Long = nowNs / 1_000_000L
        override fun nanoTime(): Long = nowNs
    }

    private class FakeLanTransportPlatform(
        private val wifiAvailable: Boolean = true
    ) : LanTransportPlatform {
        val acquireWifiCalls = AtomicInteger(0)
        val releaseWifiCalls = AtomicInteger(0)
        val createTcpSocketCalls = AtomicInteger(0)
        val bindUdpSocketCalls = AtomicInteger(0)
        val multicastAcquireCalls = AtomicInteger(0)
        val multicastReleaseCalls = AtomicInteger(0)
        @Volatile
        var multicastCurrentlyHeld: Boolean = false

        override suspend fun acquireWifiNetwork(timeoutMs: Long): LanSocketNetworkHandle {
            acquireWifiCalls.incrementAndGet()
            if (!wifiAvailable) {
                return object : LanSocketNetworkHandle {
                    override val isWifiBound: Boolean = DefaultLanSocketNetworkHandle.isWifiBound
                    override fun createTcpSocket(): Socket = DefaultLanSocketNetworkHandle.createTcpSocket()
                    override fun bindUdpSocket(socket: DatagramSocket) = DefaultLanSocketNetworkHandle.bindUdpSocket(socket)
                    override fun release() {
                        releaseWifiCalls.incrementAndGet()
                    }
                }
            }
            return object : LanSocketNetworkHandle {
                override val isWifiBound: Boolean = true
                override fun createTcpSocket(): Socket {
                    createTcpSocketCalls.incrementAndGet()
                    return Socket()
                }

                override fun bindUdpSocket(socket: DatagramSocket) {
                    bindUdpSocketCalls.incrementAndGet()
                }

                override fun release() {
                    releaseWifiCalls.incrementAndGet()
                }
            }
        }

        override fun acquireMulticastLock(tag: String): AutoCloseable {
            multicastAcquireCalls.incrementAndGet()
            multicastCurrentlyHeld = true
            return AutoCloseable {
                multicastCurrentlyHeld = false
                multicastReleaseCalls.incrementAndGet()
            }
        }
    }

    private class FakeRelayConnector : RelaySocketConnector {
        val sockets = CopyOnWriteArrayList<FakeRelaySocket>()

        override fun open(wsUrl: String, listener: RelaySocketListener): RelaySocket {
            val socket = FakeRelaySocket(listener)
            sockets += socket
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
        assertTrue("Timed out waiting for condition after ${timeoutMs}ms", predicate())
    }

    @Test
    fun `manifest declares CHANGE_NETWORK_STATE and MulticastLock permissions`() {
        val manifestFile = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile }
            ?: error("AndroidManifest.xml not found from ${File(".").absolutePath}")

        val xml = manifestFile.readText(Charsets.UTF_8)
        assertTrue(xml.contains("android.permission.CHANGE_NETWORK_STATE"))
        assertTrue(xml.contains("android.permission.CHANGE_WIFI_MULTICAST_STATE"))
    }

    @Test
    fun `player discovery acquires MulticastLock and binds UDP socket to WiFi network then releases both`() =
        runBlocking {
            val fakePlatform = FakeLanTransportPlatform(wifiAvailable = true)

            val res = discoverLanHostByCode(
                code = "482915",
                timeoutMs = 320L,
                lanPlatform = fakePlatform
            )

            assertEquals(null, res)
            assertEquals(1, fakePlatform.multicastAcquireCalls.get())
            assertEquals(1, fakePlatform.multicastReleaseCalls.get())
            assertFalse(fakePlatform.multicastCurrentlyHeld)
            assertEquals(1, fakePlatform.acquireWifiCalls.get())
            assertEquals(1, fakePlatform.bindUdpSocketCalls.get())
            assertEquals(1, fakePlatform.releaseWifiCalls.get())
        }

    @Test
    fun `player TCP lookup and client connection use WiFi network binding and fall back to default network`() =
        runBlocking {
            val wifiPlatform = FakeLanTransportPlatform(wifiAvailable = true)
            val fallbackPlatform = FakeLanTransportPlatform(wifiAvailable = false)

            val ss = ServerSocket(0)
            val acceptThread = Thread {
                repeat(3) {
                    val s = runCatching { ss.accept() }.getOrNull() ?: return@repeat
                    Thread {
                        runCatching {
                            val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                            val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                            val line = r.readLine() ?: return@runCatching
                            val msg = JSONObject(line)
                            when (msg.optString("type")) {
                                "INFO" -> {
                                    w.write(
                                        """{"type":"ROOM_INFO","roomName":"غرفة الاختبار","phase":"LOBBY","allowTeamSwitch":true,"mode":"TEAMS","teamCount":2,"teams":[]}"""
                                    )
                                    w.newLine()
                                    w.flush()
                                }
                                "JOIN" -> {
                                    w.write(
                                        """{"type":"STATE","payload":{"roomName":"غرفة الاختبار","matchPhase":"IN_MATCH","seq":4,"epoch":2}}"""
                                    )
                                    w.newLine()
                                    w.flush()
                                    Thread.sleep(250L)
                                }
                            }
                        }
                        runCatching { s.close() }
                    }.start()
                }
            }.apply { start() }

            try {
                val infoWifi = fetchRoomInfoTcp("127.0.0.1", ss.localPort, "123456", wifiPlatform)
                assertTrue(infoWifi is RoomInfoResult.Ok)
                assertEquals(1, wifiPlatform.acquireWifiCalls.get())
                assertEquals(1, wifiPlatform.createTcpSocketCalls.get())
                assertEquals(1, wifiPlatform.releaseWifiCalls.get())

                // Fallback when Wi-Fi request returns unavailable -> still succeeds on default socket
                val infoFallback = fetchRoomInfoTcp("127.0.0.1", ss.localPort, "123456", fallbackPlatform)
                assertTrue(infoFallback is RoomInfoResult.Ok)
                assertEquals(1, fallbackPlatform.acquireWifiCalls.get())
                assertEquals(0, fallbackPlatform.createTcpSocketCalls.get())
                assertEquals(1, fallbackPlatform.releaseWifiCalls.get())

                // QuizClientConnection LAN TCP uses wifiPlatform.createTcpSocket() and releases on disconnect
                val clock = MutableFakeClock(5_000L)
                val client = QuizClientConnection(timeProvider = clock, lanPlatform = wifiPlatform)
                client.connect("127.0.0.1", ss.localPort, "123456", "p1", "عمر", TeamSide.RED)
                waitUntil { client.status.value == ConnectionStatus.CONNECTED && client.gameState.value.seq == 4L }
                assertEquals(PlayerConnectionHealth.CONNECTED, client.connectionHealth.value)

                // Silence > 4.5s marks health UPDATING; fresh message snaps back to CONNECTED
                clock.nowMs += 5_000L
                client.refreshConnectionHealth()
                assertEquals(PlayerConnectionHealth.UPDATING, client.connectionHealth.value)

                val c0 = clock.nanoTime() - 12_000_000L
                val h1 = clock.nanoTime() - 6_000_000L
                val h2 = clock.nanoTime() - 5_000_000L
                client.processInboundJson(
                    JSONObject()
                        .put("type", "SYNC_ACK")
                        .put("id", 1L)
                        .put("c0", c0)
                        .put("h1", h1)
                        .put("h2", h2)
                        .toString(),
                    "p1"
                )
                assertEquals(PlayerConnectionHealth.CONNECTED, client.connectionHealth.value)
                assertNotNull(client.measuredPingMs.value)
                assertEquals(11L, client.measuredPingMs.value)

                client.disconnect()
                waitUntil { wifiPlatform.releaseWifiCalls.get() >= 2 }
                assertEquals(PlayerConnectionHealth.DISCONNECTED, client.connectionHealth.value)
                assertTrue(wifiPlatform.createTcpSocketCalls.get() >= 2)
            } finally {
                runCatching { ss.close() }
                acceptThread.join(500L)
            }
        }

    @Test
    fun `host stores lastAck from PING resends STATE when behind over 1s and exposes device telemetry`() {
        val clock = MutableFakeClock(10_000L)
        val connector = FakeRelayConnector()
        val host = QuizHostServer(
            timeProvider = clock,
            htmlProvider = { "<!doctype html><html><body>ok</body></html>" },
            relayConnector = connector
        )

        try {
            host.start(
                roomName = "غرفة المزامنة",
                mode = GameMode.TEAMS,
                teamCount = 2,
                teamNames = emptyMap(),
                connectionMode = RoomConnectionMode.ONLINE,
                relayUrl = "https://relay.example.com"
            )
            waitUntil { connector.sockets.isNotEmpty() }
            val relaySock = connector.sockets.first()
            val code = host.security.code

            relaySock.listener.onMessage(
                """{"type":"HOST_READY","code":"$code","hostToken":"tok1"}""",
                clock.nanoTime()
            )
            host.simulateRelayPeerOpenForTest("v1")
            host.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"JOIN","code":"$code","playerId":"p1","name":"سارة","team":"RED"}""",
                clock.nanoTime()
            )
            host.startMatch()

            val currentSnap = host.gameState.value
            val staleSeq = (currentSnap.seq - 1L).coerceAtLeast(0L)

            // Answer initial ping probe after 24 ms so host records RTT pingMs
            val sentPingId = relaySock.sentFrames.asReversed().firstOrNull { frame ->
                val obj = JSONObject(frame)
                obj.optString("type") == "TO" && obj.optJSONObject("msg")?.optString("type") == "PING"
            }?.let { JSONObject(it).getJSONObject("msg").optLong("id", -1L) } ?: -1L
            if (sentPingId > 0L) {
                clock.nowMs += 24L
                host.simulateRelayPeerMessageForTest(
                    "v1",
                    """{"type":"PONG","id":$sentPingId}""",
                    clock.nanoTime()
                )
            }

            // Player sends PING carrying stale ackSeq at t0 -> marked behind, NOT yet resent (<= 1s)
            relaySock.sentFrames.clear()
            host.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"PING","ackSeq":$staleSeq,"epoch":${currentSnap.epoch}}""",
                clock.nanoTime()
            )
            val dev1 = host.connectedDevices.value.single { it.playerId == "p1" }
            assertEquals(currentSnap.epoch, dev1.lastAckEpoch)
            assertEquals(staleSeq, dev1.lastAckSeq)
            assertTrue(dev1.isBehind)
            assertFalse(dev1.isStale)
            if (sentPingId > 0L) {
                assertEquals(24L, dev1.pingMs)
            }

            fun countDirectStateResends(): Int = relaySock.sentFrames.count { frame ->
                val obj = JSONObject(frame)
                obj.optString("type") == "TO" && obj.optJSONObject("msg")?.optString("type") == "STATE"
            }

            // Still <= 1000ms (800ms elapsed): must NOT resend STATE yet
            clock.nowMs += 800L
            host.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"PING","ackSeq":$staleSeq,"epoch":${currentSnap.epoch}}""",
                clock.nanoTime()
            )
            assertEquals(0, countDirectStateResends())

            // Past > 1000ms (another 300ms -> total 1100ms): host MUST resend STATE automatically
            clock.nowMs += 300L
            host.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"PING","ackSeq":$staleSeq,"epoch":${currentSnap.epoch}}""",
                clock.nanoTime()
            )
            assertEquals(1, countDirectStateResends())

            // Once peer acknowledges current epoch + seq, isBehind turns false
            host.simulateRelayPeerMessageForTest(
                "v1",
                """{"type":"PING","ackSeq":${currentSnap.seq},"epoch":${currentSnap.epoch}}""",
                clock.nanoTime()
            )
            val caughtUpDev = host.connectedDevices.value.single { it.playerId == "p1" }
            assertFalse(caughtUpDev.isBehind)

            // Advancing clock > 5s without traffic flags isStale = true
            clock.nowMs += 6_000L
            host.checkBehindSessionsAndRefreshTelemetry()
            val staleDev = host.connectedDevices.value.single { it.playerId == "p1" }
            assertTrue(staleDev.isStale)
            assertTrue(staleDev.lastSeenAgeMs >= 6_000L)

            // "إعادة مزامنة الكل" broadcasts STATE and probes connected peers
            relaySock.sentFrames.clear()
            host.resyncAllDevices()
            assertTrue(
                relaySock.sentFrames.any { frame ->
                    val obj = JSONObject(frame)
                    obj.optString("type") == "BROADCAST" &&
                        obj.optJSONObject("msg")?.optString("type") == "STATE"
                }
            )
        } finally {
            host.stop()
        }
    }

    @Test
    fun `referee devices list is collapsed by default and expands to show metrics late badge and resync button`() {
        var resyncCalls = 0
        val devices = listOf(
            ConnectedDeviceInfo(
                playerId = "p1",
                playerName = "أحمد",
                team = TeamSide.RED,
                pingMs = 24L,
                lastSeenAgeMs = 7_000L,
                lastAckEpoch = 1L,
                lastAckSeq = 2L,
                isBehind = true,
                isStale = true,
                transport = "TCP"
            ),
            ConnectedDeviceInfo(
                playerId = "p2",
                playerName = "منى",
                team = TeamSide.BLUE,
                pingMs = 9L,
                lastSeenAgeMs = 1_000L,
                lastAckEpoch = 1L,
                lastAckSeq = 5L,
                isBehind = false,
                isStale = false,
                transport = "Web"
            )
        )

        composeRule.setContent {
            QuizBuzzerTheme {
                RefereeControlSheetContent(
                    roomName = "غرفة النهائي",
                    roomCode = "482915",
                    shareLink = "http://192.168.1.5:8990/482915",
                    connectionMode = RoomConnectionMode.LAN,
                    localIp = "192.168.1.5",
                    matchPhase = MatchPhase.IN_MATCH,
                    expiryLockScope = ExpiryLockScope.TEAM,
                    canUndo = false,
                    noAnimations = false,
                    refereeAudioEnabled = true,
                    refereeAudioMuted = false,
                    answerSec = 5,
                    targetThreshold = 10,
                    historyCount = 0,
                    connectedDevices = devices,
                    isCompactWidth = false,
                    onCopyRoomCode = {},
                    onCopyShareLink = {},
                    onSetExpiryLockScope = {},
                    onUndo = {},
                    onResetMatch = {},
                    onRequestExit = {},
                    onToggleNoAnimations = {},
                    onToggleRefereeAudio = {},
                    onToggleRefereeMute = {},
                    onOpenLiveRules = {},
                    onOpenHistory = {},
                    onNextQuestion = {},
                    onReturnToLobby = {},
                    onResyncAllDevices = { resyncCalls++ },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("referee_devices_section_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("الأجهزة").assertIsDisplayed()
        composeRule.onNodeWithTag("referee_resync_all_button").assertDoesNotExist()
        composeRule.onNodeWithTag("device_row_p1").assertDoesNotExist()

        composeRule.onNodeWithTag("referee_devices_section_toggle").performScrollTo().performClick()

        composeRule.onNodeWithTag("referee_resync_all_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("device_row_p1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("device_late_badge_p1").assertIsDisplayed()
        composeRule.onNodeWithText(ltr("24 ms")).assertIsDisplayed()
        composeRule.onNodeWithTag("device_row_p2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ltr("9 ms")).assertIsDisplayed()

        composeRule.onNodeWithTag("referee_resync_all_button").performScrollTo().performClick()
        assertEquals(1, resyncCalls)
    }

    @Test
    fun `player connection chip shows connected ping updating and disconnected reconnect states`() {
        var healthState by androidx.compose.runtime.mutableStateOf(PlayerConnectionHealth.CONNECTED)
        var pingState by androidx.compose.runtime.mutableStateOf<Long?>(18L)
        var reconnectClicks = 0

        composeRule.setContent {
            QuizBuzzerTheme {
                PlayerConnectionChip(
                    health = healthState,
                    pingMs = pingState,
                    onReconnect = { reconnectClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("متصل • ${ltr("18 ms")}").assertIsDisplayed()
        composeRule.onNodeWithTag("player_reconnect_button").assertDoesNotExist()

        composeRule.runOnUiThread {
            healthState = PlayerConnectionHealth.UPDATING
        }
        composeRule.onNodeWithText("بيحدّث").assertIsDisplayed()
        composeRule.onNodeWithTag("player_reconnect_button").assertDoesNotExist()

        composeRule.runOnUiThread {
            healthState = PlayerConnectionHealth.DISCONNECTED
        }
        composeRule.onNodeWithText("مفصول").assertIsDisplayed()
        composeRule.onNodeWithTag("player_reconnect_button").assertIsDisplayed().performClick()
        assertEquals(1, reconnectClicks)
    }
}
