// How Amazfit watches with Zepp OS talk (Active Max, Active 2, Balance, T-Rex 3, Bip 5 and others), ported to
// JavaScript from Gadgetbridge (AGPL-3.0-or-later). The watch only lets in who knows its auth key, which the Zepp app
// made when it was paired. Messages go in chunks on one pair of characteristics, most of them encrypted with a key
// both sides work out from the auth key and an elliptic curve key exchange. What the watch saved is fetched on two
// other characteristics, one kind at a time, from a time on.

const SERVICES = 0x0000, CONNECTION = 0x0015, HEART = 0x001D, NOTIFY = 0x001E, BATTERY = 0x0029, AUTH = 0x0082, APPS = 0x00A0;
const ANSWER_MS = 10000, FETCH_MS = 20000;
const DAY_S = 86400, FIRST_DAYS = 7;

const ASK_KEY = "Type your watch's auth key: 32 letters and digits from your Zepp account. The guide shows how to get it.";
const BAD_KEY = "That isn't an auth key. It has 32 letters (a to f) and digits, sometimes with 0x in front. Tap Try again and type it again.";
const NO_KEY = "KinAttic doesn't know the auth key of this watch. Forget the watch here and pair it again.";
const WRONG_KEY = "The watch refused the auth key. Get it again from your Zepp account: it changes when the watch is reset or paired again in Zepp. Then forget the watch here and pair it again.";
const NOT_ZEPP = "This watch doesn't speak the Zepp OS protocol.";
const NO_ANSWER = "The watch didn't answer. Keep it near the phone, and make sure the Zepp app isn't connected to it.";
const UNKNOWN = "The watch answered in a way KinAttic doesn't know.";
const SYNC_FAILED = "The sync didn't finish. Keep the watch near the phone and try again.";

// ---- numbers, least significant byte first ----

function le(b, at, n) { let v = 0; for (let i = n - 1; i >= 0; i--) v = v * 256 + b[at + i]; return v; }
function signed(v, bits) { return v >= Math.pow(2, bits - 1) ? v - Math.pow(2, bits) : v; }
function le16(v) { return [v & 255, (v >> 8) & 255]; }
function le32(v) { return [v & 255, (v >>> 8) & 255, (v >>> 16) & 255, (v >>> 24) & 255]; }
function seconds() { return Math.floor(device.now() / 1000); }

let crcTable = null;
function crc32(crc, b) {
  if (crcTable === null) {
    crcTable = [];
    for (let n = 0; n < 256; n++) {
      let c = n;
      for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1;
      crcTable.push(c);
    }
  }
  let c = ~crc;
  for (let i = 0; i < b.length; i++) c = crcTable[(c ^ b[i]) & 255] ^ (c >>> 8);
  return ~c >>> 0;
}

// ---- the key exchange: elliptic curve Diffie-Hellman on NIST B-163 ----
// Numbers of the field GF(2^163) are six 32-bit words, least significant first, as Gadgetbridge's ECDH_B163 keeps them.
// Points are worked out with the Montgomery ladder of Lopez and Dahab, which needs one division at the end only.

const CURVE_B = [0x4a3205fd, 0x512f7874, 0x1481eb10, 0xb8c953ca, 0x0a601907, 0x00000002].map(w => w | 0);
const BASE_X = [0xe8343e36, 0xd4994637, 0xa0991168, 0x86a2d57e, 0xf0eba162, 0x00000003].map(w => w | 0);
const BASE_Y = [0x797324f1, 0xb11c5c0c, 0xa2cdd545, 0x71a0094f, 0xd51fbc6c, 0x00000000].map(w => w | 0);
// Bits of the ladder worked out in one go: the app gives a call a few seconds at most.
const LADDER_BITS = 8;

function fadd(a, b) { return [a[0] ^ b[0], a[1] ^ b[1], a[2] ^ b[2], a[3] ^ b[3], a[4] ^ b[4], a[5] ^ b[5]]; }
function fzero(a) { return (a[0] | a[1] | a[2] | a[3] | a[4] | a[5]) === 0; }

// Multiplies four bits at a time (the comb method), then reduces by z^163 + z^7 + z^6 + z^3 + 1.
function fmul(a, b) {
  let t = new Array(16);
  t[0] = [0, 0, 0, 0, 0, 0];
  t[1] = a;
  for (let u = 2; u < 16; u += 2) {
    let h = t[u >> 1];
    t[u] = [h[0] << 1, (h[1] << 1) | (h[0] >>> 31), (h[2] << 1) | (h[1] >>> 31), (h[3] << 1) | (h[2] >>> 31), (h[4] << 1) | (h[3] >>> 31), (h[5] << 1) | (h[4] >>> 31)];
    t[u + 1] = fadd(t[u], a);
  }
  let c = [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0];
  for (let k = 28; k >= 0; k -= 4) {
    for (let j = 0; j < 6; j++) {
      let u = (b[j] >>> k) & 15;
      if (u !== 0) {
        let v = t[u];
        c[j] ^= v[0]; c[j + 1] ^= v[1]; c[j + 2] ^= v[2]; c[j + 3] ^= v[3]; c[j + 4] ^= v[4]; c[j + 5] ^= v[5];
      }
    }
    if (k !== 0) {
      for (let i = 11; i > 0; i--) c[i] = (c[i] << 4) | (c[i - 1] >>> 28);
      c[0] = c[0] << 4;
    }
  }
  return reduce(c);
}

// Reduces a product of up to 325 bits.
function reduce(c) {
  for (let i = 10; i >= 6; i--) {
    let w = c[i];
    c[i - 6] ^= w << 29;
    c[i - 5] ^= (w << 4) ^ (w << 3) ^ w ^ (w >>> 3);
    c[i - 4] ^= (w >>> 28) ^ (w >>> 29);
  }
  let w = c[5] >>> 3;
  c[0] ^= (w << 7) ^ (w << 6) ^ (w << 3) ^ w;
  c[1] ^= (w >>> 25) ^ (w >>> 26);
  return [c[0], c[1], c[2], c[3], c[4], c[5] & 7];
}

// Squaring only spreads the bits apart: 1011 becomes 1000101.
const SPREAD = [];
for (let i = 0; i < 256; i++) { let v = 0; for (let j = 0; j < 8; j++) if (i & (1 << j)) v |= 1 << (2 * j); SPREAD.push(v); }

function fsq(a) {
  let c = new Array(12);
  for (let j = 0; j < 6; j++) {
    let w = a[j];
    c[2 * j] = SPREAD[w & 255] | (SPREAD[(w >>> 8) & 255] << 16);
    c[2 * j + 1] = SPREAD[(w >>> 16) & 255] | (SPREAD[w >>> 24] << 16);
  }
  return reduce(c);
}

// 1 / a as a^(2^163 - 2), with the chain of Itoh and Tsujii: b(k) = a^(2^k - 1), b(i + j) = b(i)^(2^j) * b(j).
function finv(a) {
  let up = (x, n) => { for (let i = 0; i < n; i++) x = fsq(x); return x; };
  let b2 = fmul(up(a, 1), a);
  let b4 = fmul(up(b2, 2), b2);
  let b5 = fmul(up(b4, 1), a);
  let b10 = fmul(up(b5, 5), b5);
  let b20 = fmul(up(b10, 10), b10);
  let b40 = fmul(up(b20, 20), b20);
  let b80 = fmul(up(b40, 40), b40);
  let b81 = fmul(up(b80, 1), a);
  return fsq(fmul(up(b81, 81), b81));
}

function words(b, at) {
  let w = [];
  for (let i = 0; i < 6; i++) w.push(b[at + 4 * i] | (b[at + 4 * i + 1] << 8) | (b[at + 4 * i + 2] << 16) | (b[at + 4 * i + 3] << 24));
  return w;
}
function wordBytes(w) { let b = []; w.forEach(v => { b = b.concat(le32(v)); }); return b; }
function bit(k, i) { return (k[i >> 5] >>> (i & 31)) & 1; }
function degree(k) { for (let i = 191; i >= 0; i--) if (bit(k, i)) return i + 1; return 0; }

// The private key as Gadgetbridge uses it: 24 bytes, of which bit 162 and up are left out.
function scalar(priv) { let k = words(priv, 0); k[5] &= 3; return k; }

// k * (x, y): [x] or, with needY, [x, y]. Waits a little between parts.
function* multiply(k, x, y, needY) {
  var top = degree(k) - 1;
  var x1 = x, z1 = [1, 0, 0, 0, 0, 0], z2 = fsq(x), x2 = fadd(fsq(z2), CURVE_B);
  for (var i = top - 1; i >= 0; i--) {
    var t1, t2, zz, xx;
    if (bit(k, i)) {
      t1 = fmul(x1, z2); t2 = fmul(x2, z1);
      z1 = fsq(fadd(t1, t2)); x1 = fadd(fmul(x, z1), fmul(t1, t2));
      xx = fsq(x2); zz = fsq(z2);
      z2 = fmul(xx, zz); x2 = fadd(fsq(xx), fmul(CURVE_B, fsq(zz)));
    } else {
      t1 = fmul(x2, z1); t2 = fmul(x1, z2);
      z2 = fsq(fadd(t1, t2)); x2 = fadd(fmul(x, z2), fmul(t1, t2));
      xx = fsq(x1); zz = fsq(z1);
      z1 = fmul(xx, zz); x1 = fadd(fsq(xx), fmul(CURVE_B, fsq(zz)));
    }
    if (i % LADDER_BITS === 0 && i > 0) yield sleep(100);
  }
  if (fzero(z1)) throw problem("the key exchange gave no point");
  var x3 = fmul(x1, finv(z1));
  if (!needY) return [x3];
  yield sleep(100);
  // y from x, as Lopez and Dahab show: y3 = (x + x3) [(X1 + x Z1)(X2 + x Z2) + (x^2 + y) Z1 Z2] / (x Z1 Z2) + y
  var z12 = fmul(z1, z2);
  var sum = fadd(fmul(fadd(x1, fmul(x, z1)), fadd(x2, fmul(x, z2))), fmul(fadd(fsq(x), y), z12));
  return [x3, fadd(fmul(fmul(fadd(x, x3), sum), finv(fmul(x, z12))), y)];
}

// Our own key pair, made once at pairing and kept.
function* ownKeys() {
  var priv = device.recall("private"), pub = device.recall("public");
  if (priv && pub && priv.length === 48 && pub.length === 96) return { priv: bytes.from(priv), pub: bytes.from(pub) };
  var p = bytes.random(24);
  for (var tries = 0; degree(scalar(p)) < 82 && tries < 10; tries++) p = bytes.random(24);
  var point = yield multiply(scalar(p), BASE_X, BASE_Y, true);
  var mine = { priv: p, pub: wordBytes(point[0]).concat(wordBytes(point[1])) };
  device.remember("private", bytes.hex(mine.priv));
  device.remember("public", bytes.hex(mine.pub));
  return mine;
}

// ---- chunks: 03, flags, 00, handle, count, (length, endpoint), data ----

let handle = 0, sequence = 0, session = null, secured = {}, watchMtu = 23;
let incoming = null;

function room() { return Math.max(24, Math.min(device.packetSize(), watchMtu - 3)); }
function messageKey(h) { return session.map(b => b ^ h); }

function send(endpoint, data) {
  handle = (handle + 1) & 255;
  let secure = session !== null && secured[endpoint] === true, body = data;
  if (secure) {
    // The message, a running number and a checksum of both, padded to whole blocks.
    let plain = data.concat(le32(sequence));
    sequence = (sequence + 1) >>> 0;
    plain = plain.concat(le32(crc32(0, plain)));
    while (plain.length % 16 !== 0) plain.push(0);
    body = bytes.aesEncrypt(messageKey(handle), plain);
  }
  let head = 11;
  for (let at = 0, count = 0; at < body.length; count++) {
    let n = Math.min(body.length - at, room() - head);
    let flags = (secure ? 8 : 0) | (count === 0 ? 1 : 0) | (at + n >= body.length ? 6 : 0);
    let p = [3, flags, 0, handle, count & 255];
    if (count === 0) p = p.concat(le32(data.length), le16(endpoint));
    device.write("write", p.concat(body.slice(at, at + n)));
    at += n;
    head = 5;
  }
}

function chunk(p) {
  // 04 is the watch saying it got ours.
  if (p.length < 5 || p[0] !== 3) return;
  let flags = p[1], h = p[3], count = p[4], at = 5;
  if (flags & 1) {
    if (p.length < 11) return;
    incoming = { handle: h, length: le(p, 5, 4), endpoint: le(p, 9, 2), secure: (flags & 8) !== 0, data: [] };
    at = 11;
  } else if (incoming === null || incoming.handle !== h) return;
  incoming.data = incoming.data.concat(p.slice(at));
  if (flags & 4) device.write("read", [4, 0, h, 1, count]);
  if (incoming.data.length > 65536) { incoming = null; return; }
  if (!(flags & 2)) return;
  let m = incoming, body = m.data;
  incoming = null;
  if (m.secure) {
    if (session === null || body.length === 0 || body.length % 16 !== 0) return;
    body = bytes.aesDecrypt(messageKey(m.handle), body).slice(0, m.length);
  }
  arrived(m.endpoint, body);
}

let battery = null;

function arrived(endpoint, b) {
  if (b.length === 0) return;
  if (endpoint === AUTH) tell("auth", b);
  else if (endpoint === SERVICES && b[0] === 4 && b.length >= 3) {
    let list = [];
    for (let i = 3; i + 3 <= b.length && list.length < le(b, 1, 2); i += 3) list.push([le(b, i, 2), b[i + 2] === 1]);
    tell("services", list);
  } else if (endpoint === CONNECTION && b[0] === 2 && b.length >= 3) watchMtu = Math.max(23, le(b, 1, 2) + 3);
  else if (endpoint === CONNECTION && b[0] === 3) send(CONNECTION, [4]);
  else if (endpoint === NOTIFY) notifyArrived(b);
  else if (endpoint === APPS) appsArrived(b);
  else if (endpoint === BATTERY && b[0] === 4 && b.length >= 3 && b[2] <= 100) {
    battery = b[2];
    if (!tell("battery", battery) && ready) watch.battery(battery);
  }
}

// ---- pairing and logging in ----

function cleanKey(text) {
  let k = String(text || "").replace(/\s/g, "").toLowerCase();
  if (k.indexOf("0x") === 0) k = k.slice(2);
  return /^[0-9a-f]{32}$/.test(k) ? k : null;
}

function onPair() { device.ask(ASK_KEY); }

function onAnswer(text) {
  let key = cleanKey(text);
  if (key === null) { device.fail(BAD_KEY); return; }
  device.remember("authKey", key);
  // The phone's own key is made on the first connection, which logs in with both.
  device.paired();
}

let ready = false, syncing = false, fetching = null;

function onConnect() {
  if (!["write", "read", "fetch", "data"].every(c => device.has(c))) { device.fail(NOT_ZEPP); return; }
  if (cleanKey(device.recall("authKey")) === null) { device.fail(NO_KEY); return; }
  ready = false; syncing = false; fetching = null; noteVersion = -1; notePictures = false; noteKey = false; ringing = null; appPort = 0; installing = false; session = null; secured = {}; handle = 0; watchMtu = 23; incoming = null; battery = null; beating = false;
  ["read", "fetch", "data", "heart"].forEach(c => { if (device.has(c)) device.subscribe(c); });
  start(connect());
}

// The time as the watch keeps it: its own fields, the day of the week from Sunday on, and the offset in quarter hours.
function timeNow() {
  let now = seconds(), offset = device.clock(now).offset, d = new Date((now + offset) * 1000);
  return le16(d.getUTCFullYear()).concat([d.getUTCMonth() + 1, d.getUTCDate(), d.getUTCHours(), d.getUTCMinutes(), d.getUTCSeconds(), d.getUTCDay(), 0, 8, Math.round(offset / 900) & 255]);
}

function* readText(name) {
  if (!device.has(name)) return null;
  device.read(name);
  var b = yield until("read:" + name, ANSWER_MS);
  return b && b.length ? plainText(b) : null;
}

function* connect() {
  try {
    var authKey = bytes.from(device.recall("authKey"));
    var mine = yield ownKeys();
    send(AUTH, [4, 2, 0, 2].concat(mine.pub));
    var a = yield until("auth", ANSWER_MS);
    if (!a) { device.reconnect(NO_ANSWER); return; }
    if (a.length < 67 || a[0] !== 0x10 || a[1] !== 4 || a[2] !== 1) { device.log("auth step 1: " + bytes.hex(a.slice(0, 8))); device.reconnect(UNKNOWN); return; }
    var random = a.slice(3, 19);
    var shared = yield multiply(scalar(mine.priv), words(a, 19), null, false);
    var secret = wordBytes(shared[0]);
    sequence = le(secret, 0, 4);
    var key = [];
    for (var i = 0; i < 16; i++) key.push(secret[i + 8] ^ authKey[i]);
    session = key;
    send(AUTH, [5].concat(bytes.aesEncrypt(authKey, random), bytes.aesEncrypt(session, random)));
    var b = yield until("auth", ANSWER_MS);
    if (b && b.length >= 3 && b[0] === 0x10 && b[1] === 5 && b[2] === 0x25) { device.fail(WRONG_KEY); return; }
    if (!b || b.length < 3 || b[2] !== 1) { device.reconnect(b ? UNKNOWN : NO_ANSWER); return; }

    if (device.has("time")) device.write("time", timeNow());
    send(CONNECTION, [1]);
    // Which endpoints want encryption, before anything goes to one.
    send(SERVICES, [3]);
    var list = yield until("services", ANSWER_MS);
    (list || []).forEach(s => { secured[s[0]] = s[1]; });
    // What its notifications can show; the answer comes by itself.
    if ((list || []).some(s => s[0] === NOTIFY)) send(NOTIFY, [1]);
    send(BATTERY, [3]);
    var charge = battery;
    if (charge === null) charge = yield until("battery", 3000);
    var model = yield readText("name");
    var software = yield readText("software");
    ready = true;
    watch.ready({ model: model || "Amazfit", software: software, battery: charge });
    if (wantBeat) startBeating();
    if (watch.app() !== null) start(checkApp(false));
  } catch (e) { device.log("connect: " + reason(e)); device.reconnect(UNKNOWN); }
}

// ---- live heart rate ----

const HEART_MS = 10000;
let beating = false, wantBeat = false, keeping = null;

function sensible(bpm) { return bpm >= 25 && bpm <= 250 ? bpm : null; }

// The watch measures for a while and stops unless it is told to go on.
function startBeating() {
  beating = true;
  send(HEART, [4, 1]);
  keeping = later(HEART_MS, function more() {
    if (!beating || !ready) return;
    send(HEART, [4, 2]);
    keeping = later(HEART_MS, more);
  });
}

function onWanted(wanted) {
  wantBeat = wanted.indexOf("HEART_RATE") >= 0;
  if (!ready) return;
  if (wantBeat && !beating) startBeating();
  if (!wantBeat && beating) { beating = false; if (keeping) never(keeping); send(HEART, [4, 0]); }
}

function beat(p) {
  if (!beating || p.length < 2) return;
  let bpm = sensible(p[0] & 1 ? (p.length >= 3 ? le(p, 1, 2) : 0) : p[1]);
  if (bpm !== null) device.sensor("HEART_RATE", bpm);
}

// ---- the phone's notifications (ZeppOsNotificationService in Gadgetbridge) ----
// 03, the number, the type, 00 to show or 02 to take away, then texts that each end in a zero byte.

const NOTE_NORMAL = 0xFA, NOTE_CALL = 0x03, NOTE_SHOW = 0x00, NOTE_REMOVE = 0x02;
const NOTE_TEXT = 512; // Gadgetbridge's longest text.
let noteVersion = -1, notePictures = false, noteKey = false;
let ringing = null; // The number of the call that rings on the wrist.

// A text as the watch takes it: UTF-8 and a zero byte, with no zero inside.
function zero(text, most) {
  let t = String(text || "").replace(/\u0000/g, "");
  if (most && t.length > most) t = t.slice(0, most - 1) + "\u2026";
  return bytes.text(t).concat([0]);
}

function notifyArrived(b) {
  if (b[0] === 2 && b.length >= 2) {
    // 02 version [unknown(2) unknown(1) hasList [count(2) list]] [pictures key ...]: which fields a notification has.
    noteVersion = b[1];
    let at = 2;
    if (noteVersion >= 4 && b.length >= at + 4) { let list = b[at + 3]; at += 4; if (list !== 0 && b.length >= at + 2) at += 2 + le(b, at, 2); }
    if (noteVersion >= 5 && b.length >= at + 2) { notePictures = b[at] !== 0; noteKey = b[at + 1] !== 0; }
    device.log("notifications: version " + noteVersion + (notePictures ? ", pictures" : "") + (noteKey ? ", keys" : ""));
  }
  // 05 is the person dismissing it on the wrist (03), muting (02) or rejecting a call (01); 10 asks for the app's icon,
  // which it then leaves out. Neither can be done from here yet.
  else if (b[0] === 5 && b.length >= 2) device.log("notifications: dismissed on the watch (" + b[1] + ")");
  else if (b[0] === 0x10) device.log("notifications: the watch asks for an icon");
}

function call(n, rings) {
  // The number of a call is always 0: there is one at a time. Then the caller, two zero bytes, the phone number (none
  // here) and whether it can be answered with a message (not without a number).
  send(NOTIFY, [3].concat(le32(0), [NOTE_CALL, rings ? 0 : 2, 0], zero(n ? n.title || n.appName : "", 100), [0, 0], zero(""), [0]));
}

function onNotification(n) {
  if (!ready) return;
  // A ringing alarm rings as a call does, until it is stopped on the phone.
  if (n.kind === "call" || n.kind === "alarm") { ringing = n.id; call(n, true); return; }
  let b = [3].concat(le32(n.id), [NOTE_NORMAL, NOTE_SHOW], zero(n.app, 100), zero(n.title || n.appName, 100), zero(n.text, NOTE_TEXT), zero(n.appName, 100), [0]);
  if (noteVersion >= 5) b.push(0); // 1 would be silent.
  if (notePictures) b.push(0);
  if (noteKey) b = b.concat(zero(String(n.id)));
  send(NOTIFY, b);
}

function onNotificationGone(id) {
  if (!ready) return;
  if (id === ringing) { ringing = null; call(null, false); return; }
  send(NOTIFY, [3].concat(le32(id), [NOTE_NORMAL, NOTE_REMOVE, 0, 0, 0, 0, 0]));
}

// ---- what arrives ----

function onNotify(from, p) {
  try {
    if (from === "read") chunk(p);
    else if (from === "fetch") { if (p.length >= 2 && p[0] === 0x10) tell("fetch", p); }
    else if (from === "data") fetched(p);
    else if (from === "heart") beat(p);
    else if (from === "fwctl") { if (p.length >= 2 && p[0] === 0x10) tell("fw", p); }
  } catch (e) { device.log("packet on " + from + ": " + reason(e)); }
}

function onRead(from, p) { tell("read:" + from, p); }

// ---- fetching: 01 kind from-when, the watch says how much; 02 sends it on "data"; 03 says it was kept ----

const ACTIVITY = 0x01, SUMMARY = 0x05, DETAILS = 0x06, STRESS = 0x13, OXYGEN = 0x25, RESTING = 0x3A;

// The time as the watch takes it for a fetch: its own date and time to the minute, and the offset in quarter hours.
function fetchTime(t) {
  let offset = device.clock(t).offset, d = new Date((t + offset) * 1000);
  return le16(d.getUTCFullYear()).concat([d.getUTCMonth() + 1, d.getUTCDate(), d.getUTCHours(), d.getUTCMinutes(), 0, Math.round(offset / 900) & 255]);
}

function watchTime(b, at) {
  let t = Date.UTC(le(b, at, 2), b[at + 2] - 1, b[at + 3], b[at + 4], b[at + 5], b[at + 6]) / 1000;
  return b.length > at + 7 ? t - signed(b[at + 7], 8) * 900 : t;
}

function fetched(p) {
  if (fetching === null || p.length < 2) return;
  if (p[0] !== ((fetching.counter + 1) & 255)) { fetching.broken = true; return; }
  fetching.counter = p[0];
  let d = p.slice(1);
  files.add("fetch", d);
  fetching.crc = crc32(fetching.crc, d);
}

// What the watch saved of a kind from a time on, in the file "fetch": { start, size, ok }, or null when it has none.
function* fetch(kind, from) {
  files.begin("fetch");
  fetching = { counter: -1, crc: 0, broken: false };
  device.write("fetch", [1, kind].concat(fetchTime(from)));
  var a = yield until("fetch", FETCH_MS);
  if (!a || a[1] !== 1) { fetching = null; throw problem("no answer to fetch " + kind); }
  if (a[2] !== 1 || a.length < 15) { fetching = null; device.log("fetch " + kind + ": " + bytes.hex(a.slice(0, 3))); return null; }
  var size = le(a, 3, 4), start = watchTime(a, 7);
  if (size === 0) { fetching = null; yield done(true); return null; }
  device.write("fetch", [2]);
  var end = null;
  // As long as data keeps coming, it is waited for.
  for (var had = -1; end === null && had < files.size("fetch");) {
    had = files.size("fetch");
    end = yield until("fetch", FETCH_MS);
  }
  var got = fetching;
  fetching = null;
  if (end === null || end[1] !== 2 || end[2] !== 1) { yield attempt(done(true)); throw problem("fetch " + kind + " ended with " + (end ? bytes.hex(end.slice(0, 3)) : "nothing")); }
  // Gadgetbridge does not check the sum of activity minutes: it seems not to fit.
  var ok = !got.broken && (end.length < 7 || kind === ACTIVITY || le(end, 3, 4) === got.crc);
  if (!ok) device.log("fetch " + kind + ": " + (got.broken ? "a packet went missing" : "wrong checksum"));
  return { start: start, size: files.size("fetch"), ok: ok };
}

// Tells the watch that this was copied (it can forget it), or, with keep, that it was not.
function* done(keep) {
  device.write("fetch", [3, keep ? 9 : 1]);
  yield until("fetch", ANSWER_MS);
}

function since(kind, from) { let s = Number(device.recall("since." + kind)); return s > from ? s : from; }
function moved(kind, to) { device.remember("since." + kind, String(Math.floor(to))); }

// Minutes of eight bytes: kind, intensity, steps, heart rate, ?, sleep, deep sleep, REM sleep.
const NOT_WORN = [115, 118], SLEEP = 120, ROWS = 2880;

function* copyActivity(from, to) {
  var cursor = since(ACTIVITY, from);
  for (var round = 0; round < 30 && cursor < to - 60; round++) {
    var got = yield fetch(ACTIVITY, cursor);
    if (!got) return;
    if (!got.ok) { yield done(true); return; }
    var count = Math.floor(got.size / 8);
    for (var at = 0; at < count; at += ROWS) {
      minutes(got.start + at * 60, files.rows("fetch", at * 8, 8, Math.min(ROWS, count - at), [[0, "UINT8"], [2, "UINT8"], [3, "UINT8"], [6, "UINT8"], [7, "UINT8"]]));
      yield sleep(100);
    }
    yield done(false);
    var next = got.start + count * 60;
    if (next <= cursor) return;
    cursor = next;
    moved(ACTIVITY, cursor);
  }
}

function minutes(t0, rows) {
  let out = [], nights = [], last = null;
  rows.forEach((r, i) => {
    let time = t0 + i * 60, kind = r[0];
    if (NOT_WORN.indexOf(kind) >= 0) { last = null; return; }
    let m = { time: time };
    if (r[1] > 0) m.steps = r[1];
    if (sensible(r[2])) m.heartRate = r[2];
    if (m.steps !== undefined || m.heartRate !== undefined) out.push(m);
    // Gadgetbridge's guess of the stage, which seems to match what the watch shows.
    let stage = kind !== SLEEP ? null : (r[4] & 127) > 55 ? "REM" : (r[3] & 127) > 42 ? "DEEP" : "LIGHT";
    if (stage === null) { last = null; return; }
    if (last && last.stage === stage && last.end === time) last.end = time + 60;
    else { last = { start: time, end: time + 60, stage: stage }; nights.push(last); }
  });
  if (out.length) watch.minutes(out);
  if (nights.length) watch.sleep(nights);
}

// One byte a minute; 255 is none.
function* copyStress(from, to) {
  var cursor = since(STRESS, from);
  for (var round = 0; round < 10 && cursor < to - 60; round++) {
    var got = yield fetch(STRESS, cursor);
    if (!got) return;
    if (!got.ok) { yield done(true); return; }
    var out = [];
    files.rows("fetch", 0, 1, Math.min(got.size, 20000), [[0, "UINT8"]]).forEach((r, i) => { if (r[0] <= 100) out.push({ time: got.start + i * 60, stress: r[0] }); });
    if (out.length) watch.minutes(out);
    yield done(false);
    var next = got.start + got.size * 60;
    if (next <= cursor) return;
    cursor = next;
    moved(STRESS, cursor);
  }
}

// A version byte (2), then 65 bytes each: the time, the value (+128 when measured by itself) and 60 more.
function* copyOxygen(from, to) {
  var got = yield fetch(OXYGEN, since(OXYGEN, from));
  if (!got) return;
  var b = files.part("fetch", 0, 1);
  if (!got.ok || b[0] !== 2) { yield done(true); return; }
  var out = [], last = 0;
  files.rows("fetch", 1, 65, 2000, [[0, "UINT32"], [4, "UINT8"]]).forEach(r => {
    let value = r[1] & 127;
    if (value >= 70 && value <= 100) out.push({ time: r[0] - r[0] % 60, oxygen: value });
    last = Math.max(last, r[0]);
  });
  if (out.length) watch.minutes(out);
  yield done(false);
  if (last) moved(OXYGEN, last + 60);
}

// Six bytes each: the time, the offset of its time zone and the resting heart rate of that day.
function* copyResting(from, to) {
  var got = yield fetch(RESTING, since(RESTING, from));
  if (!got) return;
  if (!got.ok) { yield done(true); return; }
  var rows = files.rows("fetch", 0, 6, 2000, [[0, "UINT32"], [5, "UINT8"]]);
  yield done(false);
  // One a day; a call may do only so many things.
  for (var i = 0; i < rows.length; i++) {
    if (sensible(rows[i][1])) watch.day({ time: rows[i][0], restingHeartRate: rows[i][1] });
    if (i % 50 === 49) yield sleep(100);
  }
  if (rows.length) moved(RESTING, rows[rows.length - 1][0] + 60);
}

// ---- workouts: a summary (two bytes, then protocol buffers), then the details with the route and heart rate ----

// Zepp OS sport types, with what KinAttic makes of them. In the third place: on a treadmill.
const SPORTS = {
  0x01: ["RUNNING", "Run"], 0x02: ["RUNNING", "Treadmill run", true], 0x03: ["WALKING", "Walk"], 0x04: ["CYCLING", "Cycling"],
  0x05: ["OTHER", "Workout"], 0x06: ["SWIMMING", "Pool swim"], 0x07: ["SWIMMING", "Open water swim"], 0x08: ["CYCLING_INDOOR", "Indoor cycling"],
  0x09: ["OTHER", "Elliptical"], 0x0F: ["HIKING", "Hike"], 0x11: ["OTHER", "Tennis"], 0x15: ["OTHER", "Jump rope"],
  0x17: ["OTHER", "Rowing machine"], 0x18: ["OTHER", "Workout"], 0x31: ["OTHER", "HIIT"], 0x32: ["STRENGTH", "Core training"],
  0x34: ["STRENGTH", "Strength training"], 0x35: ["OTHER", "Stretching"], 0x36: ["OTHER", "Stair climber"], 0x3C: ["OTHER", "Yoga"],
  0x3D: ["OTHER", "Pilates"], 0x4C: ["OTHER", "Dance"], 0x55: ["OTHER", "Basketball"], 0x58: ["OTHER", "Volleyball"],
  0x59: ["OTHER", "Table tennis"], 0x5C: ["OTHER", "Badminton"], 0x61: ["OTHER", "Boxing"], 0x6D: ["OTHER", "Aerobics"],
  0x82: ["OTHER", "Cross training"], 0x83: ["WALKING", "Race walking"], 0x8F: ["CYCLING_INDOOR", "Spinning"], 0xA4: ["OTHER", "Futsal"],
  0xBF: ["OTHER", "Soccer"]
};

// Protocol buffers: { field: [value, ...] }, where a value is a number, or for a nested message its bytes.
function protobuf(b) {
  let out = {}, at = 0;
  let varint = () => {
    // The low 32 bits are enough for every number read here, and exact.
    let low = 0, scale = 1, byte;
    do { if (at >= b.length) throw problem("a number is cut off"); byte = b[at++]; if (scale < 4294967296) low += (byte & 127) * scale; scale *= 128; } while (byte & 128);
    return low % 4294967296;
  };
  while (at < b.length) {
    let tag = varint(), field = Math.floor(tag / 8), type = tag & 7, v;
    if (type === 0) v = varint();
    else if (type === 1) { v = b.slice(at, at + 8); at += 8; }
    else if (type === 2) { let n = varint(); v = b.slice(at, at + n); at += n; }
    else if (type === 5) { v = le(b, at, 4); at += 4; }
    else throw problem("a field of type " + type);
    if (at > b.length) throw problem("a field is cut off");
    (out[field] = out[field] || []).push(v);
  }
  return out;
}

function float32(v) {
  let e = (v >>> 23) & 255, m = v & 0x7FFFFF, sign = v >>> 31 ? -1 : 1;
  if (e === 255) return NaN;
  return sign * (e === 0 ? m * Math.pow(2, -149) : (1 + m / 8388608) * Math.pow(2, e - 127));
}

function summary(raw, start) {
  let top = protobuf(raw.slice(2));
  let part = n => top[n] && Array.isArray(top[n][0]) ? protobuf(top[n][0]) : {};
  let one = (m, n) => m[n] ? m[n][0] : undefined;
  let int = v => v === undefined ? undefined : signed(v, 32);
  let type = int(one(part(3), 1)), time = part(7), steps = part(11), heart = part(19);
  let sport = SPORTS[type] || ["OTHER", "Workout"];
  let total = int(one(time, 1)) || 0;
  let w = { start: start, end: start + Math.max(total, 1), sport: sport[0], name: sport[1], treadmill: sport[2] === true, heartRate: [] };
  let positive = v => v !== undefined && v > 0 && isFinite(v) ? v : undefined;
  w.activeS = positive(int(one(time, 2)));
  if (w.activeS > total) delete w.activeS;
  w.distanceM = positive(float32(one(part(4), 1) || 0));
  w.steps = positive(int(one(steps, 4)));
  let cadence = positive(float32(one(steps, 1) || 0));
  if (cadence) w.cadenceAvg = Math.round(cadence * 60);
  w.heartRateAvg = sensible(int(one(heart, 1))) || undefined;
  w.heartRateMax = sensible(int(one(heart, 2))) || undefined;
  w.kcal = positive(int(one(part(16), 1)));
  let gain = positive(int(one(part(13), 5)));
  if (gain) w.climbM = gain / 100;
  Object.keys(w).forEach(k => { if (w[k] === undefined) delete w[k]; });
  device.log("workout " + start + ": type " + type + ", " + total + " s");
  return w;
}

// Entries of type, length and value. Times are a time in ms, then offsets from it in ms; positions in 1/3,000,000 degree.
const DETAIL_LENGTHS = { 1: 12, 2: 20, 3: 8, 4: 4, 5: 8, 7: 6, 8: 3 };
const PART = 16384;

function* details(w, size) {
  var state = { time: w.start * 1000, offset: 0, lat: null, lon: null, alt: null, point: null };
  w.route = [];
  var b = [], read = 0;
  while (read < size || b.length >= 2) {
    if (read < size && b.length < PART) {
      b = b.concat(files.part("fetch", read, PART));
      read = Math.min(size, read + PART);
    }
    var used = entries(b, w, state, read >= size);
    b = b.slice(used);
    if (used === 0 && read >= size) break;
    yield sleep(100);
  }
  if (w.route.length < 2) delete w.route;
}

// Reads whole entries of b; returns how many bytes it used.
function entries(b, w, s, last) {
  let at = 0;
  while (at + 2 <= b.length) {
    let type = b[at], n = b[at + 1];
    if (at + 2 + n > b.length) break;
    let v = b.slice(at + 2, at + 2 + n);
    at += 2 + n;
    if (DETAIL_LENGTHS[type] !== n) continue;
    if (type === 1) { s.time = le(v, 4, 4) + le(v, 8, 4) * 4294967296; s.offset = 0; continue; }
    if (type !== 2) s.offset = signed(le(v, 0, 2), 16);
    let t = Math.round((s.time + s.offset) / 1000);
    if (type === 2) { s.lon = signed(le(v, 6, 4), 32); s.lat = signed(le(v, 10, 4), 32); point(w, s, t); }
    else if (type === 3 && s.lat !== null) { s.lon += signed(le(v, 2, 2), 16); s.lat += signed(le(v, 4, 2), 16); point(w, s, t); }
    else if (type === 7) { s.alt = signed(le(v, 2, 4), 32) / 100; if (s.point && Math.abs(s.point[0] - t) <= 1) s.point[3] = s.alt; }
    else if (type === 8 && sensible(v[2])) w.heartRate.push([t, v[2]]);
  }
  return last ? b.length : at;
}

function point(w, s, t) {
  let lat = s.lat / 3000000, lon = s.lon / 3000000;
  if (Math.abs(lat) > 90 || Math.abs(lon) > 180 || (Math.abs(lat) < 0.01 && Math.abs(lon) < 0.01)) return;
  if (s.point && s.point[1] === lat && s.point[2] === lon) return;
  s.point = [t, lat, lon, s.alt === null ? undefined : s.alt];
  if (s.alt === null) s.point.pop();
  w.route.push(s.point);
}

function* copyWorkouts(from) {
  var cursor = since(SUMMARY, from), lastStart = null;
  for (var n = 0; n < 20; n++) {
    var got = yield fetch(SUMMARY, cursor);
    if (!got) return;
    if (!got.ok || got.size < 2 || got.start === lastStart) { yield done(true); return; }
    lastStart = got.start;
    var w = summary(files.part("fetch", 0, 65536), got.start);
    yield done(false);
    if (!watch.isCopied("workout/" + w.start)) yield copyWorkout(w);
    cursor = Math.max(w.end, cursor + 60);
    moved(SUMMARY, cursor);
  }
}

function* copyWorkout(w) {
  // The route and heart rate are an extra: a workout without them is still worth having, and is asked for again next time.
  var complete = false;
  try {
    var got = yield fetch(DETAILS, w.start);
    if (got && got.ok) {
      yield details(w, got.size);
      complete = true;
    }
    if (got) yield done(!complete);
  } catch (e) { device.log("details of " + w.start + ": " + reason(e)); }
  if (!w.heartRate.length) delete w.heartRate;
  device.log("workout " + w.start + ": " + (w.heartRate || []).length + " heart rates, " + (w.route || []).length + " route points");
  watch.workout(w);
  if (complete) watch.copied("workout/" + w.start);
}

// ---- syncing ----

function* sync(since) {
  try {
    var to = seconds(), from = since > 0 ? Math.floor(since) : to - FIRST_DAYS * DAY_S;
    watch.progress(0);
    yield copyActivity(from, to);
    watch.progress(0.4);
    yield attempt(copyStress(from, to));
    yield attempt(copyOxygen(from, to));
    yield attempt(copyResting(from, to));
    watch.progress(0.6);
    yield copyWorkouts(from);
    send(BATTERY, [3]);
    watch.synced();
  } catch (e) {
    fetching = null;
    device.log("sync: " + reason(e));
    watch.syncFailed(SYNC_FAILED);
  }
  syncing = false;
  tell("synced", true);
}

function onSync(since) {
  if (syncing || !ready) return;
  syncing = true;
  start(sync(since));
}

// ---- the watch app: KinAttic's own training screen on the watch (user, Jan 1 2027) ----
// It is sent like an app from the Zepp store, on the firmware characteristics (Gadgetbridge's ZeppOsFirmwareUpdateOperation),
// and talks over the apps endpoint with the 16-byte header of every Zepp OS mini program: flag 1, version 1, type,
// device port, side port, app id, 0. See app/README.md.

const APP_ID = 9100001, SIDE_PORT = 1, APP_SHAKE = 1, APP_CLOSE = 2, APP_DATA = 4;
const FW_ASK = 0xD0, FW_INFO = 0xD2, FW_START = 0xD3, FW_PROGRESS = 0xD4, FW_DONE = 0xD5, FW_FINISH = 0xD6, FW_APP = 0x08;
const INSTALL_MS = 60000, WRITES_AT_ONCE = 150;
const APP_LOW_BATTERY = "The watch's battery is too low to install the KinAttic app. Charge it and tap Install the watch app again.";
const APP_NO_ROOM = "The watch has no room for the KinAttic app. Remove an app or watch face on the watch and tap Install the watch app again.";
const APP_NOT_SENT = "The KinAttic app couldn't be sent to the watch. Keep it near the phone and tap Install the watch app again.";
const APP_CANT = "This watch can't take apps from KinAttic.";

let appPort = 0, installing = false, shownWorkout = null;

function appHeader(type, port) {
  return [1, 1].concat(le16(type), le16(port), le16(SIDE_PORT), le32(APP_ID), le32(0));
}

function toApp(message) {
  if (appPort === 0 || !ready) return;
  send(APPS, appHeader(APP_DATA, appPort).concat(bytes.text(JSON.stringify(message))));
}

function appsArrived(b) {
  if (b.length < 16) return;
  // 02 00 01: the apps on the watch, as "id-version;" in hex.
  if (b[0] === 2) { if (b[1] === 0 && b[2] === 1) tell("apps", plainText(b.slice(16, b.indexOf(0, 16) < 0 ? b.length : b.indexOf(0, 16)))); return; }
  if (b[0] !== 1 || le(b, 8, 4) !== APP_ID) return;
  let type = le(b, 2, 2);
  if (type === APP_SHAKE) {
    appPort = le(b, 4, 2) || 20;
    send(APPS, appHeader(APP_SHAKE, appPort).concat([APP_ID & 255]));
    device.log("watch app opened");
  } else if (type === APP_CLOSE) { appPort = 0; device.log("watch app closed"); }
  else if (type === APP_DATA) {
    let m = null;
    try { m = JSON.parse(plainText(b.slice(16))); } catch (e) { return; }
    if (!m || typeof m !== "object") return;
    if (m.m === "hello") toApp({ m: "workout", w: shownWorkout });
    else if (m.m === "act" && typeof m.id === "string" && shownWorkout !== null) watch.act(m.id);
  }
}

// What the phone's workout shows, kept small: the watch gets it about once a second.
function onWorkout(w) {
  shownWorkout = w === null ? null : {
    t: w.title, p: w.paused, s: w.seconds,
    v: w.values.map(v => [v.label, v.value, v.unit, v.target]),
    st: w.step === null ? null : { l: w.step.label, r: w.step.secondsLeft, f: w.step.part, n: w.step.next },
    a: w.actions.map(a => [a.id, a.label]),
  };
  toApp({ m: "workout", w: shownWorkout });
}

function onInstallApp() {
  if (!ready || installing || watch.app() === null) return;
  start(checkApp(true));
}

// Installs the app unless the watch has this version already.
function* checkApp(again) {
  var app = watch.app();
  if (installing) return;
  if (!device.has("fwctl") || !device.has("fwdata")) { if (again) watch.appFailed(APP_CANT); return; }
  var had = Number(device.recall("appVersion")) === app.version;
  if (!again) {
    send(APPS, [2, 1, 1, 0].concat(le32(0), le32(0), le32(0)));
    var list = yield until("apps", 5000);
    var there = list === null ? had : list.split(";").some(e => parseInt(e.split("-")[0], 16) === APP_ID);
    if (had && there) { watch.appInstalled(app.version); return; }
    if (syncing) { device.log("watch app: sent after the sync"); yield until("synced", 600000); }
  }
  yield install(app);
}

function fwAnswer(p, command) { return p !== null && p.length >= 3 && p[1] === command; }

function* install(app) {
  installing = true;
  try {
    device.log("watch app " + app.version + ": sending " + app.size + " bytes");
    watch.appProgress(0);
    device.subscribe("fwctl");
    device.write("fwctl", [FW_ASK]);
    var p = yield until("fw", 10000);
    if (!fwAnswer(p, FW_ASK) || p[2] !== 1) throw problem(APP_CANT);
    var chunk = p.length >= 6 ? le(p, 4, 2) : 0;
    if (chunk <= 0) chunk = 2048;
    var crc = 0;
    for (var at = 0; at < app.size; at += 65536) crc = crc32(crc, files.part("app", at, 65536));
    device.write("fwctl", [FW_INFO, FW_APP].concat(le32(app.size), le32(crc), le16(chunk), [0, 0xFF]));
    p = yield until("fw", 10000);
    if (fwAnswer(p, FW_INFO) && p[2] === 0x22) throw problem(APP_LOW_BATTERY);
    if (!fwAnswer(p, FW_INFO) || p[2] !== 1) throw problem(APP_NOT_SENT);
    device.write("fwctl", [FW_START, 1]);
    p = yield until("fw", 10000);
    if (fwAnswer(p, FW_START) && p[2] === 0x47) throw problem(APP_NO_ROOM);
    if (!fwAnswer(p, FW_START) || p[2] !== 1) throw problem(APP_NOT_SENT);
    var offset = 0;
    while (offset < app.size) {
      var part = files.part("app", offset, Math.min(chunk, app.size - offset));
      var room = Math.min(device.packetSize(), 512);
      for (var i = 0, n = 0; i < part.length; i += room, n++) {
        if (n > 0 && n % WRITES_AT_ONCE === 0) yield sleep(100);
        device.write("fwdata", part.slice(i, i + room), false);
      }
      watch.appProgress((offset + part.length) / app.size);
      p = yield until("fw", 30000);
      if (!fwAnswer(p, FW_PROGRESS) || p.length < 6) throw problem(APP_NOT_SENT);
      var next = le(p, 2, 4);
      if (next <= offset || next > app.size) throw problem(APP_NOT_SENT);
      offset = next;
    }
    device.write("fwctl", [FW_DONE]);
    p = yield until("fw", 30000);
    if (!fwAnswer(p, FW_DONE) || p[2] !== 1) throw problem(APP_NOT_SENT);
    device.write("fwctl", [FW_FINISH]);
    p = yield until("fw", INSTALL_MS);
    if (!fwAnswer(p, FW_FINISH) || p[2] !== 1) throw problem(APP_NOT_SENT);
    device.remember("appVersion", String(app.version));
    watch.appInstalled(app.version);
  } catch (e) {
    device.log("watch app: " + reason(e) + (p ? " (" + bytes.hex(p.slice(0, 8)) + ")" : ""));
    watch.appFailed(e && e.why ? e.why : APP_NOT_SENT);
  }
  installing = false;
}
