package com.example.network

import android.util.Base64
import com.example.model.GameConstants
import com.example.model.GameStateSnapshot
import com.example.model.TeamSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight embedded HTTP + RFC 6455 WebSocket + HTTP-polling fallback server
 * so ANY device on the same Wi-Fi/Hotspot (iPhone Safari, iPad, Chrome, Laptop)
 * can join the Referee's room and participate with full sound and real-time buzzer sync
 * without needing to install any app.
 */
class WebBuzzerServer(
    private val engine: QuizGameEngine,
    private val onStateMutated: (GameStateSnapshot) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _webPort = MutableStateFlow(GameConstants.WEB_SERVER_PORT)
    val webPort: StateFlow<Int> = _webPort.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val wsClients = CopyOnWriteArrayList<WebSocketSession>()

    private inner class WebSocketSession(
        val socket: Socket,
        val output: OutputStream
    ) {
        @Volatile
        var playerId: String? = null
        private val writeLock = Any()

        fun sendText(text: String): Boolean {
            return synchronized(writeLock) {
                try {
                    val payload = text.toByteArray(Charsets.UTF_8)
                    val header = when {
                        payload.size <= 125 -> byteArrayOf(0x81.toByte(), payload.size.toByte())
                        payload.size <= 65535 -> byteArrayOf(
                            0x81.toByte(),
                            126.toByte(),
                            ((payload.size ushr 8) and 0xFF).toByte(),
                            (payload.size and 0xFF).toByte()
                        )
                        else -> return@synchronized false
                    }
                    output.write(header)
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
                    launch { handleHttpOrWsConnection(socket) }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun broadcastSnapshot(snapshot: GameStateSnapshot) {
        if (wsClients.isEmpty()) return
        val envelope = JSONObject()
            .put("type", "STATE")
            .put("payload", JSONObject(snapshot.toJsonString()))
            .toString()

        val dead = mutableListOf<WebSocketSession>()
        for (client in wsClients) {
            if (!client.sendText(envelope)) {
                dead.add(client)
            }
        }
        if (dead.isNotEmpty()) {
            wsClients.removeAll(dead.toSet())
            for (d in dead) d.closeQuietly()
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

            val requestHead = readHttpHeaders(input) ?: return
            val lines = requestHead.split("\r\n")
            if (lines.isEmpty()) return
            val requestParts = lines[0].split(" ")
            if (requestParts.size < 2) return
            val method = requestParts[0].uppercase()
            val path = requestParts[1].substringBefore("?")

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
                runWebSocketLoop(socket, input, output)
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
            val body = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                readFully(input, buf)
                String(buf, Charsets.UTF_8)
            } else ""

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    writeHttpResponse(
                        output,
                        status = "200 OK",
                        contentType = "text/html; charset=utf-8",
                        body = WEB_PLAYER_HTML
                    )
                }
                method == "GET" && path == "/api/state" -> {
                    writeHttpResponse(
                        output,
                        status = "200 OK",
                        contentType = "application/json; charset=utf-8",
                        body = engine.snapshot().toJsonString()
                    )
                }
                method == "POST" && path == "/api/action" -> {
                    val snap = handleClientJsonCommand(body, session = null)
                    writeHttpResponse(
                        output,
                        status = "200 OK",
                        contentType = "application/json; charset=utf-8",
                        body = snap.toJsonString()
                    )
                }
                else -> {
                    writeHttpResponse(
                        output,
                        status = "404 Not Found",
                        contentType = "text/plain; charset=utf-8",
                        body = "Not Found"
                    )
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

    private fun runWebSocketLoop(socket: Socket, input: InputStream, output: OutputStream) {
        val session = WebSocketSession(socket, output)
        wsClients.add(session)
        try {
            val initEnvelope = JSONObject()
                .put("type", "STATE")
                .put("payload", JSONObject(engine.snapshot().toJsonString()))
                .toString()
            session.sendText(initEnvelope)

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
                        handleClientJsonCommand(msg, session)
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            wsClients.remove(session)
            session.closeQuietly()
            session.playerId?.let { pid ->
                val updated = engine.setPlayerConnected(pid, false)
                onStateMutated(updated)
            }
        }
    }

    private fun handleClientJsonCommand(raw: String, session: WebSocketSession?): GameStateSnapshot {
        return try {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "JOIN" -> {
                    val pid = json.getString("playerId")
                    val name = json.optString("name", "لاعب ويب")
                    val team = TeamSide.valueOf(json.optString("team", TeamSide.RED.name))
                    session?.playerId = pid
                    val snap = engine.registerOrReconnectPlayer(pid, name, team, isManual = false)
                    onStateMutated(snap)
                    snap
                }
                "BUZZ" -> {
                    val pid = session?.playerId ?: json.optString("playerId")
                    if (pid.isNotBlank()) {
                        val (accepted, snap) = engine.buzz(pid)
                        if (accepted || snap.buzzOrder.any { it.playerId == pid }) {
                            onStateMutated(snap)
                        } else if (session != null) {
                            val env = JSONObject()
                                .put("type", "STATE")
                                .put("payload", JSONObject(snap.toJsonString()))
                                .toString()
                            session.sendText(env)
                        }
                        snap
                    } else engine.snapshot()
                }
                "CHANGE_TEAM" -> {
                    val pid = session?.playerId ?: json.optString("playerId")
                    val team = TeamSide.valueOf(json.optString("team", TeamSide.RED.name))
                    if (pid.isNotBlank()) {
                        val snap = engine.movePlayerTeam(pid, team)
                        onStateMutated(snap)
                        snap
                    } else engine.snapshot()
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
        return Base64.encodeToString(sha1, Base64.NO_WRAP)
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
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    companion object {
        private val WEB_PLAYER_HTML = """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
<title>جرس التحدي — ويب</title>
<style>
  :root { --bg:#060913; --card:rgba(16,25,45,0.82); --border:rgba(148,163,184,0.28); --red:#EF4444; --blue:#38BDF8; --green:#22C55E; --gold:#FACC15; }
  *{box-sizing:border-box;-webkit-tap-highlight-color:transparent;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Tahoma,sans-serif;}
  html,body{margin:0;padding:0;height:100%;background:radial-gradient(circle at 30% 20%,#122347,#060913 70%);color:#F8FAFC;overflow:hidden;}
  .wrap{height:100dvh;max-width:540px;margin:0 auto;padding:12px 14px calc(12px + env(safe-area-inset-bottom));display:flex;flex-direction:column;gap:10px;}
  .card{background:rgba(13,21,40,0.92);border:1px solid var(--border);border-radius:20px;padding:12px;}
  .title{font-size:20px;font-weight:800;margin:0;text-align:center;}
  .sub{font-size:13px;color:#94A3B8;text-align:center;margin:4px 0 0;}
  .row{display:flex;gap:8px;align-items:center;}
  .col{display:flex;flex-direction:column;gap:8px;}
  input{width:100%;padding:12px 14px;border-radius:14px;border:1px solid var(--border);background:rgba(6,9,19,0.75);color:#fff;font-size:16px;outline:none;}
  .btn{border:none;border-radius:14px;padding:12px;font-size:15px;font-weight:700;color:#fff;cursor:pointer;flex:1;transition:transform .12s;}
  .btn:active{transform:scale(0.96);}
  .team-btn{background:rgba(15,23,42,0.85);border:1.5px solid var(--border);}
  .team-red.sel{background:rgba(153,27,27,0.7);border-color:var(--red);}
  .team-blue.sel{background:rgba(14,116,144,0.7);border-color:var(--blue);}
  .sound-btn{font-size:12px;padding:8px 6px;background:rgba(15,23,42,0.75);border:1px solid var(--border);color:#CBD5E1;}
  .sound-btn.sel{border-color:var(--gold);color:var(--gold);background:rgba(250,204,21,0.16);}
  .scores{display:grid;grid-template-columns:1fr 1fr;gap:10px;}
  .sc-card{border-radius:18px;padding:10px;text-align:center;border:1.5px solid;}
  .sc-red{background:rgba(46,15,27,0.82);border-color:rgba(239,68,68,0.65);}
  .sc-blue{background:rgba(14,33,61,0.82);border-color:rgba(56,189,248,0.65);}
  .sc-val{font-size:30px;font-weight:900;font-variant-numeric:tabular-nums;}
  .buzzer{flex:1;min-height:46dvh;border-radius:30px;border:3px solid #94A3B8;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;padding:18px;user-select:none;transition:background .15s,border-color .15s,transform .1s;}
  .buzzer:active{transform:scale(0.97);}
  .st-gray{background:radial-gradient(circle,#7C8BA1,#4B5565);border-color:#CBD5E1;}
  .st-green{background:radial-gradient(circle,#22C55E,#15803D);border-color:#86EFAC;box-shadow:0 0 36px rgba(34,197,94,0.55);}
  .st-red{background:radial-gradient(circle,#EF4444,#991B1B);border-color:#FCA5A5;}
  .big-timer{font-size:58px;font-weight:900;font-variant-numeric:tabular-nums;line-height:1.05;}
  .buzz-title{font-size:24px;font-weight:800;margin-top:6px;}
  .pill{display:inline-block;padding:5px 12px;border-radius:999px;background:rgba(0,0,0,0.28);font-size:13px;margin-top:8px;}
  .hidden{display:none!important;}
</style>
</head>
<body>
<div class="wrap">
  <div id="joinView" class="card col" style="margin:auto 0;">
    <h1 class="title">جرس التحدي — دخول مباشر</h1>
    <p class="sub">مناسب للآيفون وأي جهاز بدون تحميل تطبيق</p>
    <input id="nameInput" placeholder="اكتب اسمك هنا..." maxlength="24" />
    <div class="row">
      <button class="btn team-btn team-red sel" id="pickRed" onclick="pickTeam('RED')">الفريق الأحمر</button>
      <button class="btn team-btn team-blue" id="pickBlue" onclick="pickTeam('BLUE')">الفريق الأزرق</button>
    </div>
    <div style="font-size:13px;color:#CBD5E1;font-weight:700;">نغمة الجرس (اضغط للمعاينة):</div>
    <div class="row">
      <button class="btn sound-btn sel" data-st="CLASSIC" onclick="pickStyle('CLASSIC',true)">كلاسيك</button>
      <button class="btn sound-btn" data-st="LASER" onclick="pickStyle('LASER',true)">ليزر</button>
      <button class="btn sound-btn" data-st="WHISTLE" onclick="pickStyle('WHISTLE',true)">صفارة</button>
      <button class="btn sound-btn" data-st="HORN" onclick="pickStyle('HORN',true)">بوق</button>
    </div>
    <button class="btn" style="background:#38BDF8;color:#060913;padding:14px;font-size:17px;" onclick="joinGame()">دخول الغرفة الآن</button>
  </div>

  <div id="playView" class="col hidden" style="height:100%;">
    <div class="card row" style="padding:8px 12px;justify-content:space-between;">
      <div>
        <div id="hdrRoom" style="font-weight:800;font-size:15px;">جرس التحدي</div>
        <div id="hdrMe" style="font-size:12px;color:#94A3B8;">متصل</div>
      </div>
      <div class="row" style="gap:6px;">
        <button class="btn" style="flex:0;padding:6px 10px;background:rgba(250,204,21,0.18);color:#FACC15;font-size:12px;" onclick="cycleStyle()">النغمة</button>
        <button class="btn" style="flex:0;padding:6px 10px;background:rgba(56,189,248,0.18);color:#38BDF8;font-size:12px;" onclick="swapTeam()">تبديل</button>
      </div>
    </div>

    <div class="scores">
      <div class="sc-card sc-red">
        <div id="redName" style="font-size:13px;font-weight:700;">الأحمر</div>
        <div id="redScore" class="sc-val">0</div>
      </div>
      <div class="sc-card sc-blue">
        <div id="blueName" style="font-size:13px;font-weight:700;">الأزرق</div>
        <div id="blueScore" class="sc-val">0</div>
      </div>
    </div>

    <div class="card row" style="justify-content:space-around;padding:8px;">
      <div style="text-align:center;"><div style="font-size:11px;color:#94A3B8;">مساهمتك</div><div id="myContrib" style="font-weight:800;font-size:17px;">0</div></div>
      <div style="text-align:center;"><div style="font-size:11px;color:#94A3B8;">مشاركاتك</div><div id="myCount" style="font-weight:800;font-size:17px;">0</div></div>
    </div>

    <div id="buzzerPad" class="buzzer st-gray" onclick="sendBuzz()">
      <div id="buzzTimer" class="big-timer hidden">5.0</div>
      <div id="buzzTitle" class="buzz-title">اضغط للإجابة</div>
      <div id="buzzSub" class="pill">متاح الآن • منور رمادي</div>
    </div>
  </div>
</div>
<script>
const pid = 'web_' + Math.random().toString(36).slice(2, 11);
let myTeam = 'RED';
let soundStyle = 'CLASSIC';
let snap = null;
let snapRecvAt = 0;
let ws = null;
let lastVis = 'READY_GRAY';
let audioCtx = null;
let joined = false;

function ensureAudio() {
  if (!audioCtx) {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (Ctx) audioCtx = new Ctx();
  }
  if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume().catch(()=>{});
}

function playTone(freq1, freq2, dur, type='triangle', gainVal=0.45) {
  try {
    ensureAudio();
    if (!audioCtx) return;
    const now = audioCtx.currentTime;
    const osc = audioCtx.createOscillator();
    const g = audioCtx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freq1, now);
    if (freq2 !== freq1) osc.frequency.exponentialRampToValueAtTime(freq2, now + dur);
    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(gainVal, now + 0.015);
    g.gain.exponentialRampToValueAtTime(0.001, now + dur);
    osc.connect(g); g.connect(audioCtx.destination);
    osc.start(now); osc.stop(now + dur + 0.02);
  } catch(_){}
}

function playStartSound() {
  if (soundStyle === 'LASER') playTone(1450, 420, 0.28, 'sawtooth', 0.42);
  else if (soundStyle === 'WHISTLE') { playTone(1700, 2150, 0.14, 'sine', 0.4); setTimeout(()=>playTone(2100, 2400, 0.16, 'sine', 0.4), 140); }
  else if (soundStyle === 'HORN') playTone(370, 395, 0.36, 'sawtooth', 0.45);
  else { playTone(740, 880, 0.13, 'triangle', 0.45); setTimeout(()=>playTone(1046, 1175, 0.22, 'triangle', 0.45), 110); }
}

function playTimeUpSound() {
  playTone(460, 250, 0.38, 'sawtooth', 0.42);
}

function fmtUnits(u) {
  if (!u) return '0';
  const sign = u < 0 ? '-' : '+';
  const a = Math.abs(u);
  const w = Math.floor(a / 100);
  const f = a % 100;
  if (f === 0) return sign + w;
  if (f % 10 === 0) return sign + w + '.' + (f / 10);
  return sign + w + '.' + String(f).padStart(2, '0');
}

function pickTeam(t) {
  myTeam = t;
  document.getElementById('pickRed').classList.toggle('sel', t === 'RED');
  document.getElementById('pickBlue').classList.toggle('sel', t === 'BLUE');
}

function pickStyle(st, preview) {
  soundStyle = st;
  document.querySelectorAll('.sound-btn').forEach(b => b.classList.toggle('sel', b.dataset.st === st));
  if (preview) playStartSound();
}

function cycleStyle() {
  const arr = ['CLASSIC', 'LASER', 'WHISTLE', 'HORN'];
  soundStyle = arr[(arr.indexOf(soundStyle) + 1) % arr.length];
  playStartSound();
}

function joinGame() {
  ensureAudio();
  const name = (document.getElementById('nameInput').value || '').trim();
  if (!name) { alert('اكتب اسمك أولاً'); return; }
  joined = true;
  document.getElementById('joinView').classList.add('hidden');
  document.getElementById('playView').classList.remove('hidden');
  connectWs(name);
}

function connectWs(name) {
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  ws = new WebSocket(proto + '//' + location.host + '/ws');
  ws.onopen = () => {
    ws.send(JSON.stringify({ type: 'JOIN', playerId: pid, name: name, team: myTeam }));
  };
  ws.onmessage = (ev) => {
    try {
      const msg = JSON.parse(ev.data);
      if (msg.type === 'STATE') {
        snap = msg.payload;
        snapRecvAt = performance.now();
        renderStatic();
      }
    } catch(_){}
  };
  ws.onclose = () => {
    if (joined) setTimeout(() => connectWs(name), 1200);
  };
  // HTTP fallback sync every 1.2s in case WS sleeps on iOS background
  setInterval(() => {
    if (!joined) return;
    if (!ws || ws.readyState !== 1) {
      fetch('/api/state').then(r=>r.json()).then(s=>{ snap=s; snapRecvAt=performance.now(); renderStatic(); }).catch(()=>{});
    }
  }, 1200);
}

function sendAction(obj) {
  if (ws && ws.readyState === 1) {
    ws.send(JSON.stringify(obj));
  } else {
    fetch('/api/action', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify(obj) })
      .then(r=>r.json()).then(s=>{ snap=s; snapRecvAt=performance.now(); renderStatic(); }).catch(()=>{});
  }
}

function sendBuzz() {
  ensureAudio();
  sendAction({ type: 'BUZZ', playerId: pid });
}

function swapTeam() {
  myTeam = myTeam === 'RED' ? 'BLUE' : 'RED';
  sendAction({ type: 'CHANGE_TEAM', playerId: pid, team: myTeam });
}

function renderStatic() {
  if (!snap) return;
  document.getElementById('hdrRoom').textContent = snap.roomName || 'جرس التحدي';
  document.getElementById('redName').textContent = snap.teamRedName;
  document.getElementById('blueName').textContent = snap.teamBlueName;
  document.getElementById('redScore').textContent = fmtUnits(snap.teamRedScoreUnits);
  document.getElementById('blueScore').textContent = fmtUnits(snap.teamBlueScoreUnits);
  const me = (snap.players || []).find(p => p.id === pid);
  if (me) {
    myTeam = me.team;
    document.getElementById('hdrMe').textContent = me.name + ' • ' + (me.team === 'RED' ? snap.teamRedName : snap.teamBlueName);
    document.getElementById('myContrib').textContent = fmtUnits(me.contributionUnits);
    document.getElementById('myCount').textContent = me.contributionCount || 0;
  }
}

let lastUiKey = '';
function tickUi() {
  if (snap && joined) {
    const dt = Math.max(0, Math.min(35000, performance.now() - snapRecvAt));
    const cdDur = snap.cooldownDurationMs || 3000;
    const adjAns = Math.max(0, (snap.answerRemainingMs || 0) - dt);
    const rawCd = (snap.cooldowns && snap.cooldowns[pid]) ? snap.cooldowns[pid] : 0;
    const adjCd = Math.max(0, rawCd - dt);
    const over = Math.max(0, dt - (snap.answerRemainingMs || 0));

    let vis = 'READY_GRAY', rem = 0;
    const g = snap.gateMode || 'OPEN_ALL';
    const blockedByGate = (g === 'LOCKED_ALL') || (g === 'RED_ONLY' && myTeam !== 'RED') || (g === 'BLUE_ONLY' && myTeam !== 'BLUE');

    if (snap.activeResponderId === pid && adjAns > 0) { vis = 'ANSWERING_GREEN'; rem = adjAns; }
    else if (snap.activeResponderId === pid && (snap.answerRemainingMs || 0) > 0 && over < cdDur) { vis = 'COOLDOWN_RED'; rem = cdDur - over; }
    else if (snap.activeResponderId && adjAns > 0) { vis = 'LOCKED_RED'; rem = adjAns; }
    else if (adjCd > 0) { vis = 'COOLDOWN_RED'; rem = adjCd; }
    else if (blockedByGate) { vis = 'LOCKED_RED'; rem = 0; }

    if (vis === 'ANSWERING_GREEN' && lastVis !== 'ANSWERING_GREEN') playStartSound();
    else if (vis === 'COOLDOWN_RED' && lastVis === 'ANSWERING_GREEN') playTimeUpSound();
    lastVis = vis;

    const remTenths = (rem / 1000).toFixed(1);
    const uiKey = (snap.resultStatus || '') + '|' + vis + '|' + remTenths + '|' + g + '|' + (snap.activeResponderName || '');
    if (uiKey !== lastUiKey) {
      lastUiKey = uiKey;
      const pad = document.getElementById('buzzerPad');
      const tEl = document.getElementById('buzzTimer');
      const titleEl = document.getElementById('buzzTitle');
      const subEl = document.getElementById('buzzSub');

      pad.className = 'buzzer ' + (vis === 'READY_GRAY' ? 'st-gray' : vis === 'ANSWERING_GREEN' ? 'st-green' : 'st-red');

      if (snap.resultStatus && snap.resultStatus !== 'PLAYING') {
        tEl.classList.add('hidden');
        titleEl.textContent = 'انتهت المباراة';
        subEl.textContent = 'بانتظار الحكم لجولة جديدة';
      } else if (vis === 'READY_GRAY') {
        tEl.classList.add('hidden');
        titleEl.textContent = 'اضغط للإجابة';
        subEl.textContent = 'متاح الآن • منور رمادي';
      } else if (vis === 'ANSWERING_GREEN') {
        tEl.classList.remove('hidden');
        tEl.textContent = remTenths;
        titleEl.textContent = 'دورك! جاوب الآن';
        subEl.textContent = 'الجرس أخضر لك';
      } else if (vis === 'COOLDOWN_RED') {
        tEl.classList.remove('hidden');
        tEl.textContent = remTenths;
        titleEl.textContent = 'انتهى وقتك — انتظر';
        subEl.textContent = 'أحمر مؤقتاً';
      } else {
        if (rem > 0) {
          tEl.classList.remove('hidden');
          tEl.textContent = remTenths;
          titleEl.textContent = (snap.activeResponderName || 'لاعب') + ' يجاوب الآن';
          subEl.textContent = 'مغلق مؤقتاً';
        } else {
          tEl.classList.add('hidden');
          titleEl.textContent = g === 'LOCKED_ALL' ? 'الجرس مقفل من الحكم' : 'مقفل على فريقك';
          subEl.textContent = g === 'LOCKED_ALL' ? 'بانتظار فتح الحكم للأزرار' : 'مفتوح للفريق الآخر فقط';
        }
      }
    }
  }
  requestAnimationFrame(tickUi);
}
requestAnimationFrame(tickUi);
</script>
</body>
</html>
""".trimIndent()
    }
}
