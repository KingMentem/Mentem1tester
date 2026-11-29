package com.example.network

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
import java.net.InetSocketAddress
import java.net.Socket

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

class QuizClientConnection(
    private val timeProvider: TimeProvider = SystemTimeProvider
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _gameState = MutableStateFlow(GameStateSnapshot())
    val gameState: StateFlow<GameStateSnapshot> = _gameState.asStateFlow()

    private val _lastReceivedElapsedMs = MutableStateFlow(0L)
    val lastReceivedElapsedMs: StateFlow<Long> = _lastReceivedElapsedMs.asStateFlow()

    private var connectionJob: Job? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val writeLock = Any()

    @Volatile
    private var shouldKeepConnected = false

    fun connect(
        host: String,
        port: Int,
        playerId: String,
        playerName: String,
        team: TeamSide
    ) {
        disconnect()
        shouldKeepConnected = true
        _errorMessage.value = null
        _status.value = ConnectionStatus.CONNECTING

        connectionJob = scope.launch {
            var retryCount = 0
            while (isActive && shouldKeepConnected) {
                try {
                    val s = Socket()
                    s.tcpNoDelay = true
                    s.keepAlive = true
                    s.connect(InetSocketAddress(host, port), 3500)
                    socket = s
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    writer = w

                    // Immediately send JOIN
                    val joinJson = JSONObject()
                        .put("type", "JOIN")
                        .put("playerId", playerId)
                        .put("name", playerName)
                        .put("team", team.name)
                        .toString()
                    sendLineLocked(w, joinJson)

                    _status.value = ConnectionStatus.CONNECTED
                    _errorMessage.value = null
                    retryCount = 0

                    while (isActive && shouldKeepConnected) {
                        val line = r.readLine() ?: break
                        if (line.isBlank()) continue
                        val json = JSONObject(line)
                        if (json.optString("type") == "STATE") {
                            val payload = json.getJSONObject("payload").toString()
                            val snapshot = GameStateSnapshot.fromJsonString(payload)
                            _lastReceivedElapsedMs.value = timeProvider.elapsedRealtime()
                            _gameState.value = snapshot
                        }
                    }
                } catch (t: Throwable) {
                    if (!shouldKeepConnected) break
                    retryCount++
                    if (retryCount == 1 && _status.value == ConnectionStatus.CONNECTING) {
                        _errorMessage.value = "تعذّر الاتصال بالغرفة ($host:$port). تأكد أنكم على نفس شبكة الواي فاي أو الهوتسبوت."
                        _status.value = ConnectionStatus.ERROR
                        shouldKeepConnected = false
                        break
                    } else {
                        _status.value = ConnectionStatus.CONNECTING
                        delay(800L)
                    }
                } finally {
                    closeSocketQuietly()
                }
            }
        }
    }

    fun sendBuzz(playerId: String) {
        scope.launch {
            val payload = JSONObject()
                .put("type", "BUZZ")
                .put("playerId", playerId)
                .toString()
            writer?.let { sendLineLocked(it, payload) }
        }
    }

    fun changeTeam(playerId: String, team: TeamSide) {
        scope.launch {
            val payload = JSONObject()
                .put("type", "CHANGE_TEAM")
                .put("playerId", playerId)
                .put("team", team.name)
                .toString()
            writer?.let { sendLineLocked(it, payload) }
        }
    }

    private fun sendLineLocked(w: BufferedWriter, line: String) {
        synchronized(writeLock) {
            try {
                w.write(line)
                w.newLine()
                w.flush()
            } catch (_: Throwable) {
            }
        }
    }

    private fun closeSocketQuietly() {
        writer = null
        try {
            socket?.close()
        } catch (_: Throwable) {
        }
        socket = null
    }

    fun disconnect() {
        shouldKeepConnected = false
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
        _lastReceivedElapsedMs.value = 0L
        _gameState.value = GameStateSnapshot()
        _errorMessage.value = null
        _status.value = ConnectionStatus.DISCONNECTED
    }
}
