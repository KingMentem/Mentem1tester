'use strict';
const assert = require('assert');
const { server } = require('./server');

function open(url) {
  return new Promise((res, rej) => {
    const ws = new WebSocket(url); ws.q = []; ws.waiters = [];
    ws.onmessage = (e) => { const m = JSON.parse(e.data); const w = ws.waiters.shift(); if (w) w(m); else ws.q.push(m); };
    ws.onopen = () => res(ws); ws.onerror = (e) => rej(e);
  });
}
const next = (ws, ms = 1500) => new Promise((res, rej) => {
  if (ws.q.length) return res(ws.q.shift());
  const t = setTimeout(() => rej(new Error('timeout waiting message')), ms);
  ws.waiters.push((m) => { clearTimeout(t); res(m); });
});
const send = (ws, o) => ws.send(JSON.stringify(o));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  await new Promise((r) => server.listen(0, r));
  const port = server.address().port, url = 'ws://127.0.0.1:' + port + '/ws';

  // HTTP
  let r = await fetch('http://127.0.0.1:' + port + '/healthz'); assert.strictEqual(await r.text(), 'ok');
  r = await fetch('http://127.0.0.1:' + port + '/123456'); assert.ok((await r.text()).includes('player'));

  // referee clock sync against the relay
  const hs = await open(url); send(hs, { type: 'HOST_CREATE' }); await next(hs);
  send(hs, { type: 'SYNC', id: 7, c0: 11 });
  const hack = await next(hs); assert.strictEqual(hack.type, 'SYNC_ACK'); assert.strictEqual(hack.id, 7); assert.ok(hack.h2 >= hack.h1);

  // app update files
  r = await fetch('http://127.0.0.1:' + port + '/app/version.json'); const vj = await r.json(); assert.ok(vj.versionCode >= 1);
  r = await fetch('http://127.0.0.1:' + port + '/app/mentem.apk'); assert.strictEqual(r.status, 404); // none published yet
  r = await fetch('http://127.0.0.1:' + port + '/app/../server.js'); assert.strictEqual(r.status, 404); // no path traversal

  // referee creates room
  const host = await open(url); send(host, { type: 'HOST_CREATE' });
  const ready = await next(host); assert.strictEqual(ready.type, 'HOST_READY'); assert.match(ready.code, /^\d{6}$/);
  const code = ready.code;

  // player: SYNC works before binding
  const p1 = await open(url);
  send(p1, { type: 'SYNC', id: 1, c0: 5 });
  const ack = await next(p1); assert.strictEqual(ack.type, 'SYNC_ACK'); assert.ok(ack.h2 >= ack.h1 && ack.h1 > 0);

  // INFO with the code binds and reaches the referee with a relay timestamp
  send(p1, { type: 'INFO', code });
  const open1 = await next(host); assert.strictEqual(open1.type, 'PEER_OPEN');
  const info = await next(host); assert.strictEqual(info.type, 'PEER_MSG'); assert.strictEqual(info.msg.type, 'INFO'); assert.ok(info.rt > 0);
  send(host, { type: 'TO', vid: open1.vid, msg: { type: 'ROOM_INFO', roomName: 'x' } });
  assert.strictEqual((await next(p1)).type, 'ROOM_INFO');

  // not admitted yet -> BROADCAST must NOT reach it
  send(host, { type: 'BROADCAST', msg: { type: 'STATE', n: 1 } });
  await sleep(150); assert.strictEqual(p1.q.length, 0);
  send(host, { type: 'ADMIT', vid: open1.vid });
  send(host, { type: 'BROADCAST', msg: { type: 'STATE', n: 2 } });
  assert.strictEqual((await next(p1)).n, 2);

  // forwarded BUZZ keeps the client time and adds relay time; ordering of two players is by rt
  const p2 = await open(url); send(p2, { type: 'JOIN', code, name: 'b' });
  const open2 = await next(host); assert.strictEqual(open2.type, 'PEER_OPEN');
  await next(host); // JOIN message
  send(p1, { type: 'BUZZ', tTouch: 123 }); await sleep(5); send(p2, { type: 'BUZZ', tTouch: 456 });
  const b1 = await next(host), b2 = await next(host);
  assert.strictEqual(b1.msg.type, 'BUZZ'); assert.strictEqual(b1.msg.tTouch, 123); assert.strictEqual(b1.vid, open1.vid);
  assert.ok(b2.rt > b1.rt, 'relay timestamps are on one monotonic clock');

  // big frame (> 64KB) is delivered intact
  send(host, { type: 'ADMIT', vid: open2.vid });
  const big = 'x'.repeat(70000);
  send(host, { type: 'BROADCAST', msg: { type: 'STATE', big } });
  const g = await next(p1, 3000); assert.strictEqual(g.big.length, 70000);

  // wrong code -> DENIED, repeated -> locked out
  const bad = await open(url);
  send(bad, { type: 'JOIN', code: '000000x' });
  assert.strictEqual((await next(bad)).reason, 'NO_ROOM');
  for (let i = 0; i < 12; i++) { const c = await open(url); send(c, { type: 'INFO', code: '999999' }); await next(c); c.close(); }
  const locked = await open(url); send(locked, { type: 'INFO', code });
  assert.strictEqual((await next(locked)).reason, 'LOCKED');

  // referee drops -> players told; referee resumes -> players told, state kept
  host.close(); assert.strictEqual((await next(p1)).type, 'HOST_OFFLINE');
  const host2 = await open(url); send(host2, { type: 'HOST_RESUME', code, hostToken: ready.hostToken });
  assert.strictEqual((await next(host2)).type, 'PEER_OPEN');
  // (order: PEER_OPEN for existing peers first, then HOST_READY) drain until READY
  let m; do { m = await next(host2); } while (m.type !== 'HOST_READY');
  assert.strictEqual((await next(p1)).type, 'HOST_BACK');
  const bogus = await open(url); send(bogus, { type: 'HOST_RESUME', code, hostToken: 'f'.repeat(32) });
  assert.strictEqual((await next(bogus)).reason, 'NO_ROOM');

  // kick
  send(host2, { type: 'KICK', vid: open2.vid, msg: { type: 'KICKED' } });
  let k; do { k = await next(p2); } while (k.type !== 'KICKED');

  // relay "restart": referee re-creates the room with the same code; a taken code is refused (fresh one given)
  const h3 = await open(url); send(h3, { type: 'HOST_CREATE', code: '424242' });
  assert.strictEqual((await next(h3)).code, '424242');
  const h4 = await open(url); send(h4, { type: 'HOST_CREATE', code: '424242' });
  const r4 = await next(h4); assert.strictEqual(r4.type, 'HOST_READY'); assert.notStrictEqual(r4.code, '424242');

  console.log('ALL RELAY TESTS PASSED');
  process.exit(0);
})().catch((e) => { console.error('FAIL', e); process.exit(1); });
