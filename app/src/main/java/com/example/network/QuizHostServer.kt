package com.example.network

import com.example.model.BuzzerGateMode
import com.example.model.GameConstants
import com.example.model.GameStateSnapshot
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
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Ultra-low-latency TCP JSON-line server hosted on the Referee's phone.
 * Uses TCP_NODELAY=true so buzz events and state broadcasts arrive in <5ms on Wi-Fi/Hotspot.
 */
class QuizHostServer(
    private val nsdHelper: NsdDiscoveryHelper
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val engine = QuizGameEngine()

    private val _gameState = MutableStateFlow(engine.snapshot())
    val gameState: StateFlow<GameStateSnapshot> = _gameState.asStateFlow()

    private val _serverPort = MutableStateFlow(GameConstants.SERVER_PORT)
    val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val webBuzzerServer = WebBuzzerServer(
        engine = engine,
        onStateMutated = { snap -> broadcastSnapshot(snap) }
    )
    val webPort: StateFlow<Int> = webBuzzerServer.webPort

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var tickerJob: Job? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()

    private inner class ClientSession(
        val socket: Socket,
        val writer: BufferedWriter
    ) {
        @Volatile
        var playerId: String? = null
        private val writeLock = Any()

        fun sendLine(line: String): Boolean {
            return synchronized(writeLock) {
                try {
                    writer.write(line)
                    writer.newLine()
                    writer.flush()
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }

        fun closeQuietly() {
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun start(
        roomName: String,
        redTeamName: String,
        blueTeamName: String,
        answerDurationMs: Long = GameConstants.DEFAULT_ANSWER_DURATION_MS,
        cooldownDurationMs: Long = GameConstants.DEFAULT_COOLDOWN_DURATION_MS,
        targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD
    ) {
        stop()
        engine.configureRoom(
            roomName = roomName,
            redName = redTeamName,
            blueName = blueTeamName,
            answerDurationMs = answerDurationMs,
            cooldownDurationMs = cooldownDurationMs,
            targetThreshold = targetThreshold
        )
        val snap = engine.resetMatch(keepPlayers = false)
        _gameState.value = snap

        val ip = RoomCodeUtil.getLocalIpv4Address()
        _localIp.value = ip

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
                nsdHelper.registerService(roomName, boundPort)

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

        tickerJob = scope.launch {
            while (isActive) {
                val (shouldBroadcast, snapshot) = engine.tick()
                if (shouldBroadcast) {
                    broadcastSnapshot(snapshot)
                }
                delay(if (engine.hasActiveTimers()) 50L else 120L)
            }
        }
    }

    private fun launchClientReader(socket: Socket) {
        scope.launch {
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val session = ClientSession(socket, writer)
            clients.add(session)

            try {
                // Send immediate current state on connect
                sendStateToSession(session, engine.snapshot())

                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    handleClientMessage(session, line)
                }
            } catch (_: Throwable) {
                // Client disconnected
            } finally {
                clients.remove(session)
                session.closeQuietly()
                session.playerId?.let { pid ->
                    val updated = engine.setPlayerConnected(pid, false)
                    broadcastSnapshot(updated)
                }
            }
        }
    }

    private fun handleClientMessage(session: ClientSession, rawLine: String) {
        try {
            val json = JSONObject(rawLine)
            when (json.optString("type")) {
                "JOIN" -> {
                    val pid = json.getString("playerId")
                    val name = json.optString("name", "لاعب")
                    val team = TeamSide.valueOf(json.optString("team", TeamSide.RED.name))
                    session.playerId = pid
                    val snap = engine.registerOrReconnectPlayer(pid, name, team, isManual = false)
                    broadcastSnapshot(snap)
                }
                "BUZZ" -> {
                    val pid = session.playerId ?: json.optString("playerId")
                    if (pid.isNotBlank()) {
                        val (accepted, snap) = engine.buzz(pid)
                        if (accepted || snap.buzzOrder.any { it.playerId == pid }) {
                            broadcastSnapshot(snap)
                        } else {
                            sendStateToSession(session, snap)
                        }
                    }
                }
                "CHANGE_TEAM" -> {
                    val pid = session.playerId ?: json.optString("playerId")
                    val team = TeamSide.valueOf(json.optString("team", TeamSide.RED.name))
                    if (pid.isNotBlank()) {
                        val snap = engine.movePlayerTeam(pid, team)
                        broadcastSnapshot(snap)
                    }
                }
                "PING" -> {
                    val pong = JSONObject().put("type", "PONG").toString()
                    session.sendLine(pong)
                }
            }
        } catch (_: Throwable) {
            // Malformed message ignored
        }
    }

    fun refreshLocalIp() {
        _localIp.value = RoomCodeUtil.getLocalIpv4Address()
    }

    fun adjustPlayerAndTeamScoreUnits(playerId: String, deltaUnits: Int) {
        val snap = engine.adjustPlayerAndTeamScoreUnits(playerId, deltaUnits)
        broadcastSnapshot(snap)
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
        val snap = engine.adjustTeamOnlyScoreUnits(team, deltaUnits)
        broadcastSnapshot(snap)
    }

    fun undoLastScore() {
        val snap = engine.undoLastScore()
        broadcastSnapshot(snap)
    }

    fun resetBuzzers() {
        val snap = engine.resetBuzzers()
        broadcastSnapshot(snap)
    }

    fun setGateMode(mode: BuzzerGateMode) {
        val snap = engine.setGateMode(mode)
        broadcastSnapshot(snap)
    }

    fun setAutoLockAfterTurn(enabled: Boolean) {
        val snap = engine.setAutoLockAfterTurn(enabled)
        broadcastSnapshot(snap)
    }

    fun lockOutTeamForSteal(wrongTeam: TeamSide) {
        val snap = engine.lockOutTeamForSteal(wrongTeam)
        broadcastSnapshot(snap)
    }

    fun clearStealLock() {
        val snap = engine.clearStealLock()
        broadcastSnapshot(snap)
    }

    fun resetMatch() {
        val snap = engine.resetMatch(keepPlayers = true)
        broadcastSnapshot(snap)
    }

    fun addManualPlayer(name: String, team: TeamSide) {
        val id = "manual_${System.nanoTime()}"
        val snap = engine.registerOrReconnectPlayer(id, name, team, isManual = true)
        broadcastSnapshot(snap)
    }

    fun movePlayerTeam(playerId: String, team: TeamSide) {
        val snap = engine.movePlayerTeam(playerId, team)
        broadcastSnapshot(snap)
    }

    fun removePlayer(playerId: String) {
        val snap = engine.removePlayer(playerId)
        broadcastSnapshot(snap)
    }

    fun updateTeamNames(redName: String, blueName: String) {
        engine.configureRoom(_gameState.value.roomName, redName, blueName)
        broadcastSnapshot(engine.snapshot())
    }

    private fun sendStateToSession(session: ClientSession, snapshot: GameStateSnapshot) {
        val envelope = JSONObject()
            .put("type", "STATE")
            .put("payload", JSONObject(snapshot.toJsonString()))
            .toString()
        session.sendLine(envelope)
    }

    private fun broadcastSnapshot(snapshot: GameStateSnapshot) {
        _gameState.value = snapshot
        webBuzzerServer.broadcastSnapshot(snapshot)
        val envelope = JSONObject()
            .put("type", "STATE")
            .put("payload", JSONObject(snapshot.toJsonString()))
            .toString()

        val dead = mutableListOf<ClientSession>()
        for (client in clients) {
            if (!client.sendLine(envelope)) {
                dead.add(client)
            }
        }
        if (dead.isNotEmpty()) {
            clients.removeAll(dead.toSet())
            for (d in dead) d.closeQuietly()
        }
    }

    fun stop() {
        nsdHelper.unregisterService()
        webBuzzerServer.stop()
        acceptJob?.cancel()
        acceptJob = null
        tickerJob?.cancel()
        tickerJob = null
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        for (client in clients) {
            client.closeQuietly()
        }
        clients.clear()
        _isRunning.value = false
    }
}
