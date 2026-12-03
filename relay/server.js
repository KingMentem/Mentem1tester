'use strict';
/**
 * Mentem Relay — a tiny, dependency-free WebSocket relay so players and the referee can be on
 * ANY network (home Wi-Fi, mobile data, another city).
 *
 * The referee app stays the single source of truth (rules, scores, who buzzed first). The relay is
 * a dumb pipe plus one shared clock:
 *   - hands out a random 6-digit room code to the referee,
 *   - routes each player's messages to the referee and the referee's messages back,
 *   - stamps every forwarded message with ITS OWN high-resolution time ("rt"), and answers
 *     SYNC probes with the same clock, so the referee can judge "who pressed first" on ONE timeline,
 *   - serves the web player page (works on iPhone Safari / any browser, nothing to install).
 *
 * Protocol (JSON text frames over WebSocket at /ws)
 *  Referee -> relay : HOST_CREATE | HOST_RESUME{code,hostToken} | TO{vid,msg} | BROADCAST{msg}
 *                     | ADMIT{vid} | KICK{vid,msg?}
 *  Relay -> referee : HOST_READY{code,hostToken} | PEER_OPEN{vid} | PEER_MSG{vid,msg,rt} | PEER_CLOSE{vid}
 *  Player -> relay  : INFO{code} | JOIN{code,...} | any other message (forwarded once bound) | SYNC | PING
 *  Relay -> player  : whatever the referee sends | SYNC_ACK | PONG | DENIED{reason} | HOST_OFFLINE | HOST_BACK
 */
const http = require('http');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PORT = parseInt(process.env.PORT || '8080', 10);
const MAX_ROOMS = parseInt(process.env.MAX_ROOMS || '300', 10);
const MAX_PEERS_PER_ROOM = parseInt(process.env.MAX_PEERS || '40', 10);
const MAX_FRAME = 16 * 1024;          // players
const HOST_MAX_FRAME = 512 * 1024;    // referee
const ROOM_GRACE_MS = 30 * 60 * 1000;      // keep a room alive this long after the referee drops
const ROOM_MAX_AGE_MS = 12 * 60 * 60 * 1000;
const PEER_MSGS_PER_SEC = 40;
const STRIKE_LIMIT = 12;                    // wrong-code attempts per IP per window
const STRIKE_WINDOW_MS = 60 * 1000;
const STRIKE_BLOCK_MS = 5 * 60 * 1000;

const rooms = new Map();    // code -> room
const strikes = new Map();  // ip -> {n, first, blockedUntil}
let nextVid = 1;

const nowNs = () => Number(process.hrtime.bigint());   // monotonic, same clock for everyone
const PLAYER_HTML_PATH = path.join(__dirname, 'public', 'player.html');

function newCode() {
  for (let i = 0; i < 50; i++) {
    const c = String(crypto.randomInt(0, 1000000)).padStart(6, '0');
    if (!rooms.has(c)) return c;
  }
  return null;
}

// ---------- minimal RFC 6455 ----------
function wsAccept(key) {
  return crypto.createHash('sha1').update(key + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
}

function encodeFrame(text) {
  const payload = Buffer.from(text, 'utf8');
  const n = payload.length;
  let header;
  if (n <= 125) { header = Buffer.from([0x81, n]); }
  else if (n <= 65535) { header = Buffer.alloc(4); header[0] = 0x81; header[1] = 126; header.writeUInt16BE(n, 2); }
  else { header = Buffer.alloc(10); header[0] = 0x81; header[1] = 127; header.writeBigUInt64BE(BigInt(n), 2); }
  return Buffer.concat([header, payload]);
}

class Conn {
  constructor(socket, ip) {
    this.socket = socket; this.ip = ip; this.buf = Buffer.alloc(0);
    this.closed = false; this.onmessage = null; this.onclose = null;
    this.msgCount = 0; this.msgWindowStart = Date.now(); this.maxFrame = MAX_FRAME;
    this.lastSeen = Date.now();
    socket.on('data', (d) => this._data(d));
    socket.on('close', () => this._close());
    socket.on('error', () => this._close());
    socket.setNoDelay(true);
    socket.setKeepAlive(true, 20000);
  }
  send(obj) {
    if (this.closed) return false;
    try { this.socket.write(encodeFrame(typeof obj === 'string' ? obj : JSON.stringify(obj))); return true; }
    catch (_) { this._close(); return false; }
  }
  close() { try { this.socket.end(); this.socket.destroy(); } catch (_) {} this._close(); }
  _close() { if (this.closed) return; this.closed = true; if (this.onclose) this.onclose(); }
  _data(chunk) {
    this.buf = Buffer.concat([this.buf, chunk]);
    if (this.buf.length > this.maxFrame * 4) return this.close();
    for (;;) {
      if (this.buf.length < 2) return;
      const b1 = this.buf[0], b2 = this.buf[1];
      const opcode = b1 & 0x0f, masked = (b2 & 0x80) !== 0;
      let len = b2 & 0x7f, off = 2;
      if (len === 126) { if (this.buf.length < 4) return; len = this.buf.readUInt16BE(2); off = 4; }
      else if (len === 127) { if (this.buf.length < 10) return; len = Number(this.buf.readBigUInt64BE(2)); off = 10; }
      if (len > this.maxFrame) return this.close();
      const need = off + (masked ? 4 : 0) + len;
      if (this.buf.length < need) return;
      let payload = this.buf.subarray(off + (masked ? 4 : 0), need);
      if (masked) {
        const mask = this.buf.subarray(off, off + 4);
        const out = Buffer.alloc(len);
        for (let i = 0; i < len; i++) out[i] = payload[i] ^ mask[i & 3];
        payload = out;
      }
      this.buf = this.buf.subarray(need);
      this.lastSeen = Date.now();
      if (opcode === 0x8) return this.close();
      if (opcode === 0x9) { try { this.socket.write(Buffer.concat([Buffer.from([0x8a, payload.length]), payload])); } catch (_) {} continue; }
      if (opcode === 0x1) {
        // simple per-connection rate limit
        const t = Date.now();
        if (t - this.msgWindowStart > 1000) { this.msgWindowStart = t; this.msgCount = 0; }
        if (++this.msgCount > PEER_MSGS_PER_SEC) continue;
        if (this.onmessage) this.onmessage(payload.toString('utf8'));
      }
    }
  }
}

// ---------- abuse control ----------
function isBlocked(ip) {
  const s = strikes.get(ip);
  return !!s && s.blockedUntil > Date.now();
}
function addStrike(ip) {
  const t = Date.now();
  let s = strikes.get(ip);
  if (!s || t - s.first > STRIKE_WINDOW_MS) { s = { n: 0, first: t, blockedUntil: 0 }; strikes.set(ip, s); }
  if (++s.n >= STRIKE_LIMIT) s.blockedUntil = t + STRIKE_BLOCK_MS;
}

// ---------- rooms ----------
function destroyRoom(room, why) {
  for (const p of room.peers.values()) { p.conn.send({ type: 'DENIED', reason: why || 'ROOM_CLOSED' }); p.conn.close(); }
  rooms.delete(room.code);
}

function attachHost(conn, room) {
  if (room.host && room.host !== conn) { try { room.host.close(); } catch (_) {} }
  room.host = conn;
  room.hostGoneAt = 0;
  conn.role = 'host';
  conn.maxFrame = HOST_MAX_FRAME;   // full snapshots of a big room are larger than player messages
  conn.room = room;
  for (const p of room.peers.values()) p.conn.send({ type: 'HOST_BACK' });
  // tell the (re)connected referee who is already connected
  for (const p of room.peers.values()) conn.send({ type: 'PEER_OPEN', vid: p.vid });
}

function handleHostMessage(conn, text) {
  const rt = nowNs();
  let m; try { m = JSON.parse(text); } catch (_) { return; }
  const room = conn.room;
  if (!room) return;
  switch (m.type) {
    // The referee also syncs to the relay clock, so relay time can be converted to its own clock.
    case 'SYNC': conn.send({ type: 'SYNC_ACK', id: m.id, c0: m.c0, h1: rt, h2: nowNs() }); break;
    case 'TO': { const p = room.peers.get(m.vid); if (p && m.msg) p.conn.send(m.msg); break; }
    case 'BROADCAST': {
      if (!m.msg) break;
      const frame = encodeFrame(JSON.stringify(m.msg));       // encode once, send to all admitted peers
      for (const p of room.peers.values()) if (p.admitted && !p.conn.closed) { try { p.conn.socket.write(frame); } catch (_) {} }
      break;
    }
    case 'ADMIT': { const p = room.peers.get(m.vid); if (p) p.admitted = true; break; }
    case 'KICK': { const p = room.peers.get(m.vid); if (p) { if (m.msg) p.conn.send(m.msg); setTimeout(() => p.conn.close(), 200); } break; }
    case 'CLOSE_ROOM': destroyRoom(room, 'ROOM_CLOSED'); break;
    case 'PING': conn.send({ type: 'PONG' }); break;
  }
}

function handlePeerMessage(conn, text) {
  let m; try { m = JSON.parse(text); } catch (_) { return; }
  if (!m || typeof m.type !== 'string') return;
  const rt = nowNs();

  // Local answers (never need the referee): clock sync and pings
  if (m.type === 'SYNC') {
    conn.send({ type: 'SYNC_ACK', id: m.id, c0: m.c0, h1: rt, h2: nowNs() });
    return;
  }
  if (m.type === 'PING') { conn.send({ type: 'PONG' }); }

  if (!conn.room) {
    // not bound yet: only INFO / JOIN with a code can bind
    if (m.type !== 'INFO' && m.type !== 'JOIN') return;
    if (isBlocked(conn.ip)) { conn.send({ type: 'DENIED', reason: 'LOCKED', lockSec: 300 }); return; }
    const code = String(m.code || '').replace(/\D/g, '');
    const room = rooms.get(code);
    if (!room) { addStrike(conn.ip); conn.send({ type: 'DENIED', reason: 'NO_ROOM' }); return; }
    if (room.peers.size >= MAX_PEERS_PER_ROOM) { conn.send({ type: 'DENIED', reason: 'FULL' }); return; }
    const vid = 'v' + (nextVid++);
    conn.room = room; conn.vid = vid;
    room.peers.set(vid, { vid, conn, admitted: false });
    if (room.host) room.host.send({ type: 'PEER_OPEN', vid });
  }
  const room = conn.room;
  if (m.type === 'PING') {
    if (room.host) room.host.send({ type: 'PEER_MSG', vid: conn.vid, msg: m, rt });
    return;
  }
  if (!room.host) { conn.send({ type: 'HOST_OFFLINE' }); return; }
  room.host.send({ type: 'PEER_MSG', vid: conn.vid, msg: m, rt });
}

function onWebSocket(conn) {
  conn.room = null; conn.role = null; conn.vid = null;
  conn.onmessage = (text) => {
    if (conn.role === 'host') return handleHostMessage(conn, text);
    // first message decides the role
    if (!conn.role) {
      let m; try { m = JSON.parse(text); } catch (_) { return; }
      if (m && m.type === 'HOST_CREATE') {
        if (rooms.size >= MAX_ROOMS) return conn.send({ type: 'DENIED', reason: 'SERVER_FULL' });
        // After a relay restart the referee can ask for the SAME code back, so players just reconnect.
        const wanted = String(m.code || '');
        const code = (/^\d{6}$/.test(wanted) && !rooms.has(wanted)) ? wanted : newCode();
        if (!code) return conn.send({ type: 'DENIED', reason: 'SERVER_FULL' });
        const room = { code, hostToken: crypto.randomBytes(16).toString('hex'), host: null, peers: new Map(), createdAt: Date.now(), hostGoneAt: 0 };
        rooms.set(code, room);
        attachHost(conn, room);
        return conn.send({ type: 'HOST_READY', code, hostToken: room.hostToken });
      }
      if (m && m.type === 'HOST_RESUME') {
        const room = rooms.get(String(m.code || ''));
        if (!room || !m.hostToken || m.hostToken.length !== room.hostToken.length ||
            !crypto.timingSafeEqual(Buffer.from(m.hostToken), Buffer.from(room.hostToken))) {
          addStrike(conn.ip);
          return conn.send({ type: 'DENIED', reason: 'NO_ROOM' });
        }
        attachHost(conn, room);
        return conn.send({ type: 'HOST_READY', code: room.code, hostToken: room.hostToken });
      }
      conn.role = 'peer';
    }
    handlePeerMessage(conn, text);
  };
  conn.onclose = () => {
    const room = conn.room;
    if (!room) return;
    if (conn.role === 'host') {
      if (room.host === conn) {
        room.host = null; room.hostGoneAt = Date.now();
        for (const p of room.peers.values()) p.conn.send({ type: 'HOST_OFFLINE' });
      }
    } else if (conn.vid) {
      room.peers.delete(conn.vid);
      if (room.host) room.host.send({ type: 'PEER_CLOSE', vid: conn.vid });
    }
  };
}

// ---------- HTTP ----------
const server = http.createServer((req, res) => {
  const url = req.url.split('?')[0];
  if (url === '/healthz') { res.writeHead(200, { 'Content-Type': 'text/plain' }); return res.end('ok'); }
  if (url === '/stats') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    return res.end(JSON.stringify({ rooms: rooms.size }));
  }
  // App updates: the Android app checks /app/version.json and downloads /app/mentem.apk
  if (url === '/app/version.json' || url === '/app/mentem.apk') {
    const file = path.join(__dirname, 'public', 'app', url === '/app/mentem.apk' ? 'mentem.apk' : 'version.json');
    fs.stat(file, (err, st) => {
      if (err || !st.isFile()) { res.writeHead(404); return res.end('not found'); }
      const isApk = url.endsWith('.apk');
      res.writeHead(200, {
        'Content-Type': isApk ? 'application/vnd.android.package-archive' : 'application/json; charset=utf-8',
        'Content-Length': st.size,
        'Cache-Control': isApk ? 'public, max-age=300' : 'no-cache',
        'Access-Control-Allow-Origin': '*'
      });
      fs.createReadStream(file).pipe(res);
    });
    return;
  }
  if (url === '/' || url === '/index.html' || /^\/\d{6}$/.test(url)) {
    fs.readFile(PLAYER_HTML_PATH, (err, data) => {
      if (err) { res.writeHead(500); return res.end('player page missing'); }
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-cache', 'Referrer-Policy': 'no-referrer' });
      res.end(data);
    });
    return;
  }
  res.writeHead(404); res.end('not found');
});

server.on('upgrade', (req, socket) => {
  const ip = (req.headers['x-forwarded-for'] || '').split(',')[0].trim() || req.socket.remoteAddress || 'unknown';
  const key = req.headers['sec-websocket-key'];
  if (req.url.split('?')[0] !== '/ws' || !key || (req.headers.upgrade || '').toLowerCase() !== 'websocket') {
    socket.destroy(); return;
  }
  socket.write('HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ' + wsAccept(key) + '\r\n\r\n');
  onWebSocket(new Conn(socket, ip));
});

// housekeeping: expire abandoned rooms, drop dead sockets (clients ping every ~4s)
setInterval(() => {
  const t = Date.now();
  for (const room of rooms.values()) {
    if (t - room.createdAt > ROOM_MAX_AGE_MS) { destroyRoom(room, 'ROOM_CLOSED'); continue; }
    if (!room.host && room.hostGoneAt && t - room.hostGoneAt > ROOM_GRACE_MS) { destroyRoom(room, 'ROOM_CLOSED'); continue; }
    for (const p of [...room.peers.values()]) if (t - p.conn.lastSeen > 25000) p.conn.close();
    if (room.host && t - room.host.lastSeen > 45000) room.host.close();
  }
  for (const [ip, s] of strikes) if (s.blockedUntil < t && t - s.first > STRIKE_WINDOW_MS) strikes.delete(ip);
}, 5000).unref();

if (require.main === module) {
  server.listen(PORT, () => console.log('Mentem relay listening on ' + PORT));
}
module.exports = { server, rooms };
