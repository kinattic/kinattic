// How Xiaomi watches talk over classic Bluetooth (Watch S5, S4, S3 and others with the same "protobuf" protocol),
// ported to JavaScript from Gadgetbridge (AGPL-3.0-or-later). The watch only lets in who knows its auth key, which the
// Mi Fitness app made when it was paired. Everything goes through one serial port, in frames of one of two kinds:
// older watches use the first (BA DC FE ...), newer ones switch to the second (A5 A5 ...) when asked for their version.
// Commands are protocol buffers, encrypted with keys both sides work out from the auth key and two random numbers.
// What the watch saved comes as files, which the phone asks for one at a time.

const ANSWER_MS = 25000, FETCH_MS = 15000, VERSION_MS = 5000, RESEND_MS = 10000;
const DAY_S = 86400;

const ASK_KEY = "Type your watch's auth key: 32 letters and digits from the Mi Fitness app. The guide shows how to get it.";
const BAD_KEY = "That isn't an auth key. It has 32 letters (a to f) and digits, sometimes with 0x in front. Tap Try again and type it again.";
const NO_KEY = "KinAttic doesn't know the auth key of this watch. Forget the watch here and pair it again.";
const WRONG_KEY = "The watch refused the auth key. Get it again from Mi Fitness: it changes when the watch is reset or paired again in Mi Fitness. Then forget the watch here and pair it again.";
const NO_ANSWER = "The watch didn't answer. Keep it near the phone, and make sure the Mi Fitness app isn't connected to it.";
const UNKNOWN = "The watch answered in a way KinAttic doesn't know.";
const SYNC_FAILED = "The sync didn't finish. Keep the watch near the phone and try again.";

// ---- numbers, least significant byte first ----

function le(b, at, n) { let v = 0; for (let i = n - 1; i >= 0; i--) v = v * 256 + b[at + i]; return v; }
function signed(v, bits) { return v >= Math.pow(2, bits - 1) ? v - Math.pow(2, bits) : v; }
function le16(v) { return [v & 255, (v >> 8) & 255]; }
function le32(v) { return [v & 255, (v >>> 8) & 255, (v >>> 16) & 255, (v >>> 24) & 255]; }
function seconds() { return Math.floor(device.now() / 1000); }
function same(a, b) { if (a.length !== b.length) return false; for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false; return true; }
function xor(a, b) { let out = []; for (let i = 0; i < a.length; i++) out.push(a[i] ^ b[i]); return out; }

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

function float32(v) {
  let e = (v >>> 23) & 255, m = v & 0x7FFFFF, sign = v >>> 31 ? -1 : 1;
  if (e === 255) return NaN;
  return sign * (e === 0 ? m * Math.pow(2, -149) : (1 + m / 8388608) * Math.pow(2, e - 127));
}

// The four bytes of a number as a float, for the few the watch wants that way.
function floatBytes(x) {
  if (!isFinite(x) || x === 0) return [0, 0, 0, 0];
  let sign = x < 0 ? 0x80000000 : 0, a = Math.abs(x), e = Math.floor(Math.log(a) / Math.LN2);
  if (a / Math.pow(2, e) >= 2) e++;
  if (a / Math.pow(2, e) < 1) e--;
  let m = Math.round((a / Math.pow(2, e) - 1) * 8388608);
  if (m >= 8388608) { m = 0; e++; }
  return le32((sign | ((e + 127) << 23) | m) >>> 0);
}

// ---- protocol buffers ----

// Read: { field: [value, ...] }, where a value is a number, or the bytes of text or of a nested message.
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

function one(m, n) { return m && m[n] ? m[n][0] : undefined; }
function part(m, n) { let v = one(m, n); return Array.isArray(v) ? protobuf(v) : {}; }

function varintBytes(v) {
  let out = [];
  v = Math.floor(v);
  if (v < 0) v += 18446744073709551616;
  do { let low = v % 128; v = Math.floor(v / 128); out.push(v > 0 ? low | 128 : low); } while (v > 0);
  return out;
}

// Written: [[field, value], ...]; a value is a number, text, bytes (an array), { float: x } or { zigzag: x }.
function message(fields) {
  let out = [];
  fields.forEach(f => {
    let n = f[0], v = f[1];
    if (v === undefined || v === null) return;
    if (typeof v === "number") out = out.concat(varintBytes(n * 8), varintBytes(v));
    else if (typeof v === "string") { let t = bytes.text(v); out = out.concat(varintBytes(n * 8 + 2), varintBytes(t.length), t); }
    else if (Array.isArray(v)) out = out.concat(varintBytes(n * 8 + 2), varintBytes(v.length), v);
    else if (v.float !== undefined) out = out.concat(varintBytes(n * 8 + 5), floatBytes(v.float));
    else if (v.zigzag !== undefined) out = out.concat(varintBytes(n * 8), varintBytes(v.zigzag >= 0 ? 2 * v.zigzag : -2 * v.zigzag - 1));
  });
  return out;
}

function command(type, subtype, more) { return message([[1, type], [2, subtype]].concat(more || [])); }

// ---- encryption ----

let encKey = null, decKey = null, encNonce = null, decNonce = null, secure = false;

// AES in CCM mode with a 12 byte nonce and a 4 byte tag, built from single blocks as Bouncy Castle does it.
function ccmBlocks(key, nonce, n) {
  let blocks = [];
  for (let i = 1; i <= n; i++) blocks = blocks.concat([2], nonce, [0, (i >> 8) & 255, i & 255]);
  return blocks.length ? bytes.aesEncrypt(key, blocks) : [];
}

function ccmTag(key, nonce, plain) {
  let x = bytes.aesEncrypt(key, [10].concat(nonce, [(plain.length >> 16) & 255, (plain.length >> 8) & 255, plain.length & 255]));
  for (let at = 0; at < plain.length; at += 16) {
    let block = plain.slice(at, at + 16);
    while (block.length < 16) block.push(0);
    x = bytes.aesEncrypt(key, xor(x, block));
  }
  let s0 = bytes.aesEncrypt(key, [2].concat(nonce, [0, 0, 0]));
  return xor(x.slice(0, 4), s0);
}

function ccmEncrypt(key, nonce, plain) {
  let stream = ccmBlocks(key, nonce, Math.ceil(plain.length / 16));
  return xor(plain, stream).concat(ccmTag(key, nonce, plain));
}

function ccmDecrypt(key, nonce, sealed) {
  if (sealed.length < 4) throw problem("a message is too short");
  let body = sealed.slice(0, sealed.length - 4);
  let plain = xor(body, ccmBlocks(key, nonce, Math.ceil(body.length / 16)));
  if (!same(ccmTag(key, nonce, plain), sealed.slice(sealed.length - 4))) throw problem("a message doesn't match its tag");
  return plain;
}

function encryptV1(plain, counter) { return ccmEncrypt(encKey, encNonce.concat([0, 0, 0, 0], le32(counter)), plain); }
function decryptV1(sealed) { return ccmDecrypt(decKey, decNonce.concat([0, 0, 0, 0, 0, 0, 0, 0]), sealed); }
// The newer frames use plain counter mode, with the key as the first counter.
function encryptV2(plain) { return plain.length ? bytes.encrypt("CTR", encKey, encKey, plain) : []; }
function decryptV2(sealed) { return sealed.length ? bytes.decrypt("CTR", decKey, decKey, sealed) : []; }

// The keys of this connection, from the auth key and both random numbers.
function deriveKeys(secret, phoneNonce, watchNonce) {
  let key = bytes.hmacSha256(phoneNonce.concat(watchNonce), secret);
  let label = bytes.text("miwear-auth"), out = [], tmp = [];
  for (let n = 1; out.length < 64; n++) {
    tmp = bytes.hmacSha256(key, tmp.concat(label, [n]));
    out = out.concat(tmp);
  }
  decKey = out.slice(0, 16);
  encKey = out.slice(16, 32);
  decNonce = out.slice(32, 36);
  encNonce = out.slice(36, 40);
}

// ---- frames ----

// Where things go: commands, files the watch sends, and the version question.
const PROTOBUF = "protobuf", AUTH = "auth", ACTIVITY = "activity", VERSION = "version";
let v2 = false, frameSerial = 0, counter = 0, rx = [];
// The newer frames are numbered, and each is answered with an ack; those not yet answered are sent again.
let sequence = 0, unacked = [], resends = 0, resendAlarm = null;

function sendV1(channel, payload) {
  let raw = channel === VERSION ? 0 : 2, opcode = channel === VERSION ? 0 : 2, type = channel === AUTH ? 2 : channel === VERSION ? 0 : 1;
  let body = payload;
  if (type === 1) {
    counter = (counter + 1) & 0xFFFF;
    body = le16(counter).concat(encryptV1(payload, counter));
  }
  let flags = channel === VERSION ? 0xC0 : 0x80;
  let frame = [0xBA, 0xDC, 0xFE, raw, flags].concat(le16(body.length + 3), [opcode, channel === VERSION ? 0 : frameSerial, type], body, [0xEF]);
  if (channel !== VERSION) frameSerial = (frameSerial + 1) & 255;
  device.write("socket", frame);
}

function frameV2(type, seq, payload) {
  return [0xA5, 0xA5, type & 15, seq & 255].concat(le16(payload.length), le16(payload.length ? bytes.crc16("arc", payload) : 0), payload);
}

function sendV2(channel, payload) {
  let encrypted = channel === PROTOBUF;
  let frame = frameV2(3, sequence, [1, encrypted ? 2 : 1].concat(encrypted ? encryptV2(payload) : payload));
  unacked.push({ seq: sequence, frame: frame });
  if (unacked.length > 64) unacked.shift();
  sequence = (sequence + 1) & 255;
  device.write("socket", frame);
  armResend();
}

function armResend() {
  if (resendAlarm !== null || unacked.length === 0) return;
  resendAlarm = later(RESEND_MS, () => {
    resendAlarm = null;
    if (unacked.length === 0) { resends = 0; return; }
    if (++resends >= 3) { device.reconnect(NO_ANSWER); return; }
    device.log("no ack for " + unacked[0].seq + ", sending again");
    unacked.forEach(u => device.write("socket", u.frame));
    armResend();
  });
}

function acked(seq) {
  let at = -1;
  for (let i = 0; i < unacked.length; i++) if (unacked[i].seq === seq) at = i;
  if (at < 0) return;
  unacked = unacked.slice(at + 1);
  resends = 0;
  if (resendAlarm !== null) { never(resendAlarm); resendAlarm = null; }
  armResend();
}

function send(channel, payload) { if (v2) sendV2(channel, payload); else sendV1(channel, payload); }
function sendCommand(bytesOfCommand, isAuth) { send(isAuth ? AUTH : PROTOBUF, bytesOfCommand); }

// Pieces of frames as they come from the serial port.
function heard(chunk) {
  rx = rx.concat(chunk);
  for (let guard = 0; rx.length > 0 && guard < 200; guard++) {
    let used = v2 ? takeV2() : takeV1();
    if (used === 0) break;
    rx = rx.slice(used);
  }
  if (rx.length > 70000) rx = [];
}

// How many bytes of rx a frame used; 0 while one is still coming, and at least 1 to skip rubbish.
function skipTo(start) {
  for (let i = 1; i < rx.length; i++) if (rx[i] === start) return i;
  return rx.length;
}

function takeV1() {
  if (rx[0] !== 0xBA) return skipTo(0xBA);
  if (rx.length < 11) return 0;
  if (rx[1] !== 0xDC || rx[2] !== 0xFE) return skipTo(0xBA);
  let length = le(rx, 5, 2), size = length + 8;
  if (length < 3) return skipTo(0xBA);
  if (rx.length < size) return 0;
  if (rx[size - 1] !== 0xEF) return skipTo(0xBA);
  let raw = rx[3] & 15, type = rx[9], payload = rx.slice(10, size - 1);
  try {
    if (type === 1 && secure) payload = decryptV1(payload);
    arrived(raw === 0 ? VERSION : raw === 3 ? ACTIVITY : raw === 1 || raw === 2 ? PROTOBUF : "other", payload);
  } catch (e) { device.log("frame: " + reason(e)); }
  return size;
}

function takeV2() {
  if (rx[0] !== 0xA5) return skipTo(0xA5);
  if (rx.length < 8) return 0;
  if (rx[1] !== 0xA5) return skipTo(0xA5);
  let type = rx[2] & 15, seq = rx[3], length = le(rx, 4, 2), size = length + 8;
  if (rx.length < size) return 0;
  let payload = rx.slice(8, size);
  if (length > 0 && bytes.crc16("arc", payload) !== le(rx, 6, 2)) { device.log("frame " + seq + ": wrong checksum"); return size; }
  try {
    if (type === 2) tell("session", payload);
    else if (type === 1) acked(seq);
    else if (type === 0) acked((seq - 1) & 255);
    else if (type === 3 && payload.length >= 2) {
      let raw = payload[0] & 15, data = payload.slice(2);
      if (payload[1] === 2) data = decryptV2(data);
      device.write("socket", frameV2(1, seq, []));
      arrived(raw === 1 ? PROTOBUF : raw === 5 ? ACTIVITY : "other", data);
    }
  } catch (e) { device.log("frame " + seq + ": " + reason(e)); }
  return size;
}

// ---- what arrives ----

function arrived(channel, b) {
  if (channel === VERSION) tell("version", b);
  else if (channel === PROTOBUF) { if (b.length) answered(protobuf(b)); }
  else if (channel === ACTIVITY) fileChunk(b);
}

let battery = null;

function answered(c) {
  let type = one(c, 1), sub = one(c, 2);
  if (type === 1) tell("auth", c);
  else if (type === 2 && sub === 1) {
    let level = one(part(part(part(c, 4), 2), 1), 1);
    if (level !== undefined && level <= 100) { battery = level; if (!tell("battery", level) && ready) watch.battery(level); }
  }
  else if (type === 2 && sub === 2) tell("info", part(part(c, 4), 3));
  else if (type === 8 && (sub === 1 || sub === 2)) tell("list" + sub, one(part(c, 10), 2) || []);
  else if (type === 8 && sub === 47) beat(part(part(c, 10), 39));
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
  device.paired();
}

let ready = false, syncing = false;

function onConnect() {
  if (cleanKey(device.recall("authKey")) === null) { device.fail(NO_KEY); return; }
  ready = false; syncing = false; secure = false; v2 = false; frameSerial = 0; counter = 0; rx = []; battery = null; beating = false;
  sequence = 0; unacked = []; resends = 0; resendAlarm = null; fetching = null; ringing = null; shownApps = {};
  device.subscribe("socket");
  start(connect());
}

// ---- the phone's notifications (XiaomiNotificationService in Gadgetbridge): command 7 ----

const NOTIFY = 7, NOTE_SEND = 0, NOTE_DISMISS = 1;
let ringing = null; // The notification of the call that rings on the wrist.
let shownApps = {}; // The package of each notification it shows, which it needs to take one away.

// When it was posted, in the phone's time: 20270101T093000.
function noteStamp(s) {
  let d = new Date((s + device.clock(s).offset) * 1000), two = v => (v < 10 ? "0" : "") + v;
  return d.getUTCFullYear() + two(d.getUTCMonth() + 1) + two(d.getUTCDate()) + "T" + two(d.getUTCHours()) + two(d.getUTCMinutes()) + two(d.getUTCSeconds());
}

function dismiss(id, app) { sendCommand(command(NOTIFY, NOTE_DISMISS, [[9, message([[4, message([[1, message([[1, id], [2, app]])]])]])]])); }

function onNotification(n) {
  if (!ready) return;
  let call = n.kind === "call";
  // A call is always number 0 of the app "phone", as the watch expects it.
  let shown = call
    ? message([[1, "phone"], [2, "phone"], [3, n.title || "?"], [4, ""], [5, n.text || "?"], [6, noteStamp(n.time)], [7, 0], [8, 1], [11, 0]])
    : message([[1, n.app], [2, n.appName || "UNKNOWN"], [3, n.title || n.appName], [4, ""], [5, n.text], [6, noteStamp(n.time)], [7, n.id]]);
  if (call) ringing = n.id;
  else {
    shownApps[n.id] = n.app;
    let ids = Object.keys(shownApps);
    if (ids.length > 128) delete shownApps[ids[0]];
  }
  sendCommand(command(NOTIFY, NOTE_SEND, [[9, message([[3, message([[1, shown]])]])]]));
}

function onNotificationGone(id) {
  if (!ready) return;
  if (id === ringing) { ringing = null; dismiss(0, "phone"); return; }
  let app = shownApps[id];
  if (app === undefined) return;
  delete shownApps[id];
  dismiss(id, app);
}

// A name of the time zone such as GMT-05:00: the script only knows the offset.
function zoneName(offset) {
  let m = Math.round(Math.abs(offset) / 60), two = n => (n < 10 ? "0" : "") + n;
  return "GMT" + (offset < 0 ? "-" : "+") + two(Math.floor(m / 60)) + ":" + two(m % 60);
}

// The phone's clock as the watch keeps it, with its offset from universal time in quarter hours.
function clockCommand() {
  let now = device.now(), offset = device.clock(Math.floor(now / 1000)).offset, d = new Date(now + offset * 1000);
  let clock = message([
    [1, message([[1, d.getUTCFullYear()], [2, d.getUTCMonth() + 1], [3, d.getUTCDate()]])],
    [2, message([[1, d.getUTCHours()], [2, d.getUTCMinutes()], [3, d.getUTCSeconds()], [4, d.getUTCMilliseconds()]])],
    [3, message([[1, { zigzag: Math.round(offset / 900) }], [2, { zigzag: 0 }], [3, zoneName(offset)]])],
    [4, 0]
  ]);
  return command(2, 3, [[4, message([[4, clock]])]]);
}

// Height, weight and age, which the watch uses for its calories.
function userCommand() {
  let p = device.person();
  if (!p) return null;
  let age = new Date(device.now()).getUTCFullYear() - p.birthYear;
  let max = Math.round(age <= 40 ? 220 - age : 207 - 0.7 * age);
  let info = message([[1, p.heightCm], [2, { float: p.weightKg }], [3, p.birthYear * 10000 + 101], [4, p.male ? 1 : 2], [5, max < 100 || max > 220 ? 175 : max]]);
  return command(8, 0, [[10, message([[1, info]])]]);
}

function* connect() {
  try {
    var secret = bytes.from(device.recall("authKey"));
    // Which kind of frames: an old watch doesn't answer, or answers with version 1.
    sendV1(VERSION, []);
    var version = yield until("version", VERSION_MS);
    if (version && version.length > 0 && version[0] >= 2) {
      v2 = true;
      device.write("socket", frameV2(2, 0, [1, 1, 3, 0, 1, 0, 0, 2, 2, 0, 0, 0xFC, 3, 2, 0, 0x20, 0, 4, 2, 0, 0x10, 0x27]));
      var session = yield until("session", ANSWER_MS);
      if (!session) { device.reconnect(NO_ANSWER); return; }
    }
    var phoneNonce = bytes.random(16);
    sendCommand(command(1, 26, [[3, message([[30, message([[1, phoneNonce]])]])]]), true);
    var a = yield until("auth", ANSWER_MS);
    if (!a) { device.reconnect(NO_ANSWER); return; }
    var verify = part(part(a, 3), 31), watchNonce = one(verify, 1), hmac = one(verify, 2);
    if (one(a, 2) !== 26 || !Array.isArray(watchNonce) || !Array.isArray(hmac)) { device.log("auth step 1: " + one(a, 2) + " " + one(part(a, 3), 8)); device.fail(WRONG_KEY); return; }
    deriveKeys(secret, phoneNonce, watchNonce);
    if (!same(bytes.hmacSha256(decKey, watchNonce.concat(phoneNonce)), hmac)) { device.fail(WRONG_KEY); return; }
    var phone = device.phone();
    var info = message([[1, 0], [2, { float: 34 }], [3, phone.model || "Android"], [4, 224], [5, "EN"]]);
    var confirm = message([[1, bytes.hmacSha256(encKey, phoneNonce.concat(watchNonce))], [2, encryptV1(info, 0)]]);
    sendCommand(command(1, 27, [[3, message([[32, confirm]])]]), true);
    var b = yield until("auth", ANSWER_MS);
    if (!b) { device.reconnect(NO_ANSWER); return; }
    if (one(b, 2) !== 27) { device.log("auth step 2: " + one(b, 2)); device.fail(WRONG_KEY); return; }
    secure = true;

    sendCommand(clockCommand());
    var user = userCommand();
    if (user) sendCommand(user);
    sendCommand(command(2, 2));
    var about = yield until("info", ANSWER_MS);
    sendCommand(command(2, 1));
    var charge = battery;
    if (charge === null) charge = yield until("battery", 3000);
    ready = true;
    var model = about && Array.isArray(one(about, 4)) ? plainText(one(about, 4)) : null;
    var software = about && Array.isArray(one(about, 2)) ? plainText(one(about, 2)) : null;
    watch.ready({ model: model || "Xiaomi watch", software: software, battery: charge });
    if (wantBeat) startBeating();
  } catch (e) { device.log("connect: " + reason(e)); device.reconnect(UNKNOWN); }
}

// ---- live heart rate ----

let beating = false, wantBeat = false;

function sensible(bpm) { return bpm >= 25 && bpm <= 250 ? bpm : null; }

function startBeating() { beating = true; sendCommand(command(8, 45)); }

function onWanted(wanted) {
  wantBeat = wanted.indexOf("HEART_RATE") >= 0;
  if (!ready) return;
  if (wantBeat && !beating) startBeating();
  if (!wantBeat && beating) { beating = false; sendCommand(command(8, 46)); }
}

function beat(stats) {
  let bpm = sensible(one(stats, 4));
  if (beating && bpm !== null) device.sensor("HEART_RATE", bpm);
}

function onNotify(from, p) {
  try { if (from === "socket") heard(p); } catch (e) { device.log("packet: " + reason(e)); }
}

// ---- files: each is asked for by its id of 7 bytes and comes in numbered pieces ----

let fetching = null;

// An id: time, time zone in quarter hours, version, and one byte of type (1 bit), subtype (5) and detail (2).
function fileId(b, at) {
  let flags = b[at + 6];
  return { bytes: b.slice(at, at + 7), time: le(b, at, 4), zone: signed(b[at + 4], 8), version: b[at + 5], type: (flags >> 7) & 1, subtype: (flags & 127) >> 2, detail: flags & 3 };
}

function fileKey(id) { return "file/" + bytes.hex(id.bytes); }

function fileChunk(b) {
  if (fetching === null || b.length < 4) return;
  let total = le(b, 0, 2), n = le(b, 2, 2);
  if (n === 1) { files.begin("fetch"); fetching.next = 1; }
  if (n !== fetching.next) { fetching.broken = true; return; }
  fetching.next = n + 1;
  files.add("fetch", b.slice(4));
  if (n === total) tell("file", true);
}

// The whole file in "fetch", checked; false when it didn't come.
function* fetchFile(id) {
  files.begin("fetch");
  fetching = { next: 1, broken: false };
  sendCommand(command(8, 3, [[10, message([[2, id.bytes]])]]));
  // As long as pieces keep coming, it is waited for.
  var done = false, had = 0;
  while (!done) {
    var got = yield until("file", FETCH_MS);
    if (got === true) done = true;
    else if (files.size("fetch") > had) had = files.size("fetch");
    else break;
  }
  var broken = fetching.broken;
  fetching = null;
  var size = files.size("fetch");
  if (!done || broken || size < 13) { device.log(fileKey(id) + ": " + (done ? "incomplete" : "no answer")); return false; }
  var all = files.part("fetch", 0, 65536), crc = null;
  if (size <= 65536) crc = crc32(0, all.slice(0, size - 4));
  else {
    crc = 0;
    for (var at = 0; at < size - 4; at += 32768) { crc = crc32(crc, files.part("fetch", at, Math.min(32768, size - 4 - at))); yield sleep(100); }
  }
  if (crc !== le(files.part("fetch", size - 4, 4), 0, 4)) { device.log(fileKey(id) + ": wrong checksum"); return false; }
  return true;
}

function keepOnWatch() { return settings.keepOnWatch === 1; }

// The watch forgets what it gave, unless the person keeps it there for the Mi Fitness app.
function handled(id) {
  if (!keepOnWatch()) sendCommand(command(8, 5, [[10, message([[3, id.bytes]])]]));
  // Files of today and yesterday can still grow while they stay on the watch.
  if (!keepOnWatch() || id.time < seconds() - 2 * DAY_S) watch.copied(fileKey(id));
}

// The ids the watch has, the new ones of today first, then the older ones.
function* fileList() {
  var ids = [];
  sendCommand(command(8, 1, [[10, message([[5, message([[1, 0]])]])]]));
  var today = yield until("list1", ANSWER_MS);
  sendCommand(command(8, 2));
  var past = yield until("list2", ANSWER_MS);
  [today || [], past || []].forEach(list => {
    for (var at = 0; at + 7 <= list.length; at += 7) {
      var id = fileId(list, at);
      if (id.time === 0 && id.version === 0) continue;
      if (!ids.some(x => same(x.bytes, id.bytes))) ids.push(id);
    }
  });
  // Summary before details before the route, as Gadgetbridge fetches them.
  var order = d => d === 1 ? 0 : d === 0 ? 1 : d === 2 ? 2 : 3;
  ids.sort((x, y) => x.time - y.time || x.type - y.type || x.subtype - y.subtype || order(x.detail) - order(y.detail) || x.version - y.version);
  return ids;
}


// ---- minutes of a day: a header says which groups of bits each minute has ----

function* readMinutes(id, size) {
  var headerSize = { 1: 4, 2: 4, 3: 5, 4: 6 }[id.version];
  if (!headerSize) { device.log("daily details version " + id.version); return; }
  var header = files.part("fetch", 8, headerSize), end = size - 4, at = 8 + headerSize, time = id.time, out = [];
  var b = files.part("fetch", 0, 65536), base = 0;
  let byte = i => { if (i - base >= b.length) { base = i; b = files.part("fetch", i, 65536); } return b[i - base]; };
  let get = n => { let v = 0, scale = 1; for (let i = 0; i < n; i++) { v += byte(at + i) * scale; scale *= 256; } at += n; return v; };
  while (at < end && out.length < 20000) {
    var group = -1, m = { time: time }, extra = 0;
    // A group is there when the top bit of its half byte is set; the other three say which of its parts hold a value.
    let next = bits => {
      group++;
      // Past the header Gadgetbridge still takes the bytes, so that the rest doesn't go wrong.
      if (group >= headerSize * 2) { get(bits / 8); return null; }
      let nibble = group % 2 === 0 ? header[group >> 1] >> 4 : header[group >> 1] & 15;
      if (!(nibble & 8)) return null;
      return { v: get(bits / 8), has: i => (nibble & (1 << (2 - i))) !== 0, bits: bits };
    };
    let field = (g, i, n) => Math.floor(g.v / Math.pow(2, g.bits - i - n)) % Math.pow(2, n);
    var g = next(16);
    if (g) { if (g.has(1)) extra = field(g, 1, 1); if (g.has(2)) m.steps = field(g, 2, 14); }
    next(8); next(8);
    g = next(16);
    if (g && g.has(0)) m.distanceM = g.v;
    g = next(8);
    if (g && g.has(0) && sensible(g.v)) m.heartRate = g.v;
    next(8); next(16);
    if (id.version >= 3) {
      g = next(8);
      if (g && g.has(0) && g.v >= 70 && g.v <= 100) m.oxygen = g.v;
      g = next(8);
      if (g && g.has(0) && g.v <= 100) m.stress = g.v;
    }
    if (extra === 1) at++;
    if (id.version >= 4) { next(16); next(16); }
    if (!m.steps) delete m.steps;
    if (!m.distanceM) delete m.distanceM;
    if (Object.keys(m).length > 1) out.push(m);
    time += 60;
    if (out.length % 500 === 499) yield sleep(50);
  }
  if (out.length) watch.minutes(out);
}

// The resting heart rate of a day, after steps, calories and a reserved byte.
function readDay(id) {
  var headerSize = { 3: 3, 4: 3, 5: 4 }[id.version];
  if (!headerSize) return;
  var b = files.part("fetch", 0, 8 + headerSize + 8);
  if ((b[8] & 0x10) === 0) return;
  var resting = b[8 + headerSize + 7];
  if (sensible(resting)) watch.day({ time: id.time, restingHeartRate: resting });
}

// Sleep stages as the watch numbers them.
const STAGES = { 0: "AWAKE", 1: "LIGHT", 2: "DEEP", 3: "REM" };
const OLD_STAGES = { 2: "DEEP", 3: "LIGHT", 4: "REM", 5: "AWAKE" };

function nights(changes, end) {
  let out = [];
  changes.forEach((c, i) => {
    let until = i + 1 < changes.length ? changes[i + 1][0] : end;
    if (c[1] && until > c[0] && until - c[0] < DAY_S) out.push({ start: c[0], end: until, stage: c[1] });
  });
  if (out.length) watch.sleep(out);
}

// The older kind: a summary, then changes of stage, five bytes each.
function readSleepStages(id, size) {
  if (id.version !== 2) return;
  var b = files.part("fetch", 0, Math.min(size, 65536));
  var bed = le(b, 17, 4), wake = le(b, 21, 4);
  if (!bed || !wake) return;
  var changes = [];
  for (var at = 37; at + 5 <= size - 4; at += 5) changes.push([le(b, at, 4), OLD_STAGES[b[at + 4]]]);
  nights(changes, wake);
}

// The newer kind: a summary, some series, then packets marked FB FA FC FF, of which type 17 has the stages.
function readSleep(id, size) {
  var headerSize = id.version >= 1 && id.version <= 4 ? 1 : id.version === 5 ? 2 : 0;
  if (!headerSize) { device.log("sleep version " + id.version); return; }
  var b = files.part("fetch", 0, Math.min(size, 65536));
  var header = b.slice(8, 8 + headerSize), at = 8 + headerSize + 1, index = 1;
  let valid = i => (header[i >> 3] & (1 << (7 - (i & 7)))) !== 0;
  var bed = le(b, at, 4), wake = le(b, at + 4, 4);
  at += 8; index += 2;
  if (id.version >= 4) { if (valid(index)) at++; index++; }
  if (id.version >= 5) { at += 17; index += 5; }
  for (var s = 0; s < (id.version >= 3 ? 3 : 2); s++) {
    if (valid(index)) {
      var count = signed(le(b, at + 2, 2), 16);
      at += 4;
      if (count > 0) at += (id.version >= 2 ? 4 : 0) + count * (s === 2 ? 4 : 1);
    }
    index++;
  }
  var changes = [];
  while (at + 17 <= b.length) {
    if (!(b[at] === 0xFB && b[at + 1] === 0xFA && b[at + 2] === 0xFC && b[at + 3] === 0xFF)) { at++; continue; }
    var ts = le(b, at + 5, 4) + le(b, at + 9, 4) * 4294967296, type = b[at + 14], length = b[at + 15] * 256 + b[at + 16];
    at += 17;
    if ([2, 3, 9, 12, 13, 14, 15, 18].indexOf(type) >= 0) continue;
    if (type === 17) {
      var t = ts;
      for (var i = 0; i + 1 < length && at + i + 1 < b.length; i += 2) {
        var v = b[at + i] * 256 + b[at + i + 1];
        changes.push([t, STAGES[v >> 12]]);
        t += (v & 0xFFF) * 60;
      }
    }
    at += length;
  }
  if (changes.length) nights(changes, wake);
  else if (bed && wake > bed && wake - bed < DAY_S) watch.sleep([{ start: bed, end: wake, stage: "SLEEPING" }]);
}

// ---- workouts: a summary whose fields depend on the sport and the version, then the route ----

// Xiaomi's workout types, with what KinAttic makes of them. In the third place: on a treadmill.
const SPORTS = {
  1: ["RUNNING", "Run"], 2: ["WALKING", "Walk"], 3: ["HIKING", "Hike"], 4: ["HIKING", "Trekking"], 5: ["RUNNING", "Trail run"],
  6: ["CYCLING", "Cycling"], 7: ["CYCLING_INDOOR", "Indoor cycling"], 8: ["OTHER", "Workout"], 9: ["SWIMMING", "Pool swim"],
  10: ["SWIMMING", "Open water swim"], 11: ["OTHER", "Elliptical"], 12: ["OTHER", "Yoga"], 13: ["OTHER", "Rowing machine"],
  14: ["OTHER", "Jump rope"], 15: ["WALKING", "Walk"], 16: ["OTHER", "HIIT"], 17: ["OTHER", "Triathlon"], 200: ["OTHER", "Rock climbing"],
  207: ["WALKING", "Race walking"], 300: ["OTHER", "Stair climber"], 301: ["OTHER", "Stair climber"], 303: ["STRENGTH", "Core training"],
  304: ["OTHER", "Stretching"], 305: ["OTHER", "Pilates"], 307: ["OTHER", "Stretching"], 308: ["STRENGTH", "Strength training"],
  309: ["OTHER", "Cross training"], 310: ["OTHER", "Aerobics"], 313: ["STRENGTH", "Strength training"], 314: ["STRENGTH", "Strength training"],
  315: ["STRENGTH", "Strength training"], 319: ["STRENGTH", "Functional training"], 320: ["STRENGTH", "Strength training"],
  321: ["STRENGTH", "Strength training"], 324: ["CYCLING_INDOOR", "Spinning"], 333: ["WALKING", "Walk"], 399: ["OTHER", "Workout"],
  499: ["OTHER", "Dance"], 500: ["OTHER", "Boxing"], 502: ["OTHER", "Martial arts"], 600: ["OTHER", "Soccer"],
  601: ["OTHER", "Basketball"], 602: ["OTHER", "Volleyball"], 607: ["OTHER", "Table tennis"], 608: ["OTHER", "Badminton"],
  609: ["OTHER", "Tennis"], 613: ["OTHER", "Squash"], 616: ["OTHER", "Soccer"], 619: ["OTHER", "Golf"], 621: ["OTHER", "Futsal"],
  709: ["OTHER", "Skiing"]
};

// The sport of a subtype of file, until the summary says better.
const SUBTYPES = { 1: 1, 2: 2, 3: 1, 6: 6, 7: 7, 8: 8, 9: 9, 11: 11, 13: 13, 14: 14, 16: 16, 22: 2, 23: 6 };

function layout() {
  let l = { header: 0, fields: [] };
  ["int", "short", "byte", "float"].forEach((type, i) => { l[type] = key => l.fields.push([type, key, [4, 2, 1, 4][i]]); });
  l.skip = n => l.fields.push(["skip", null, n]);
  l.skipIf = (n, test) => l.fields.push(["skipIf", test, n]);
  return l;
}

function summaryLayout(id) {
  switch (id.subtype) {
    case 2: case 1: return getOutdoorWalkingV1Parser(id);
    case 7: return getIndoorCyclingParser(id);
    case 8: return getFreestyleParser(id);
    case 9: return getPoolSwimmingParser(id);
    case 16: return getHiitParser(id);
    case 11: return getEllipticalParser(id);
    case 22: return getOutdoorWalkingV2Parser(id);
    case 6: return getOutdoorCyclingV2Parser(id);
    case 23: return getOutdoorCyclingParser(id);
    case 3: return getTreadmillParser(id);
    case 13: return getRowingParser(id);
    case 14: return getJumpRopingParser(id);
  }
  return null;
}

function readSummary(id, size) {
  var b = files.part("fetch", 0, Math.min(size, 65536)), l = summaryLayout(id), v = {};
  if (l !== null) {
    var at = 8 + l.header;
    l.fields.forEach(f => {
      if (f[0] === "skipIf") { if (f[1](b[at - 1])) at += f[2]; return; }
      if (f[0] !== "skip" && at + f[2] <= b.length - 4) {
        let raw = le(b, at, f[2]);
        v[f[1]] = f[0] === "float" ? float32(raw) : f[0] === "int" ? signed(raw, 32) : raw;
      }
      at += f[2];
    });
  } else device.log("no summary layout for " + id.subtype + " v" + id.version);
  var type = v.XIAOMI_WORKOUT_TYPE || SUBTYPES[id.subtype] || 8;
  var sport = SPORTS[type] || ["OTHER", "Workout"];
  var end = v.TIME_END > id.time && v.TIME_END - id.time < 2 * DAY_S ? v.TIME_END : id.time + Math.max(60, v.ACTIVE_SECONDS || 0);
  var w = { start: id.time, end: end, sport: sport[0], name: sport[1], treadmill: id.subtype === 3, route: [] };
  let positive = x => x !== undefined && x > 0 && isFinite(x) ? x : undefined;
  w.activeS = positive(v.ACTIVE_SECONDS);
  if (w.activeS > end - id.time) delete w.activeS;
  w.kcal = positive(v.CALORIES_BURNT);
  w.distanceM = positive(v.DISTANCE_METERS);
  w.steps = positive(v.STEPS);
  w.heartRateAvg = sensible(v.HR_AVG) || undefined;
  w.heartRateMax = sensible(v.HR_MAX) || undefined;
  w.climbM = positive(v.ELEVATION_GAIN);
  w.cadenceAvg = positive(v.STEP_RATE_AVG || v.CADENCE_AVG);
  Object.keys(w).forEach(k => { if (w[k] === undefined) delete w[k]; });
  device.log("workout " + id.time + ": type " + type + ", " + (end - id.time) + " s");
  return w;
}

// Points of 12, 18 or 26 bytes: time, longitude, latitude (floats), then accuracy, speed, altitude and more.
function readRoute(id, size, w) {
  var sizes = { 1: 12, 2: 18, 3: 26 }, n = sizes[id.version];
  if (!n || !w) return;
  var fields = [[0, "UINT32"], [4, "FLOAT32"], [8, "FLOAT32"]];
  if (id.version === 3) fields.push([18, "FLOAT32"]);
  files.rows("fetch", 9, n, Math.floor((size - 13) / n), fields).forEach(r => {
    let lat = r[2], lon = r[1];
    if (Math.abs(lat) > 90 || Math.abs(lon) > 180 || (Math.abs(lat) < 0.01 && Math.abs(lon) < 0.01)) return;
    let p = [r[0], lat, lon];
    if (r.length > 3 && isFinite(r[3]) && Math.abs(r[3]) < 9000) p.push(r[3]);
    w.route.push(p);
  });
}

// ---- syncing ----

function* sync() {
  try {
    watch.progress(0);
    var ids = (yield fileList()).filter(id => !watch.isCopied(fileKey(id)));
    device.log(ids.length + " files to copy");
    var workouts = {};
    for (var i = 0; i < ids.length; i++) {
      var id = ids[i];
      var ok = yield fetchFile(id);
      if (!ok) continue;
      var size = files.size("fetch");
      try {
        // Like Gadgetbridge, it takes every file, also those it doesn't read (the details of workouts, single measurements).
        if (id.type === 1 && id.detail === 1) workouts[id.time] = readSummary(id, size);
        else if (id.type === 1 && id.detail === 2) readRoute(id, size, workouts[id.time]);
        else if (id.type === 0 && id.subtype === 0 && id.detail === 0) yield readMinutes(id, size);
        else if (id.type === 0 && id.subtype === 0 && id.detail === 1) readDay(id);
        else if (id.type === 0 && id.subtype === 3 && id.detail === 0) readSleepStages(id, size);
        else if (id.type === 0 && id.subtype === 8) readSleep(id, size);
        handled(id);
      } catch (e) { device.log(fileKey(id) + ": " + reason(e)); }
      watch.progress(0.9 * (i + 1) / ids.length);
      yield sleep(50);
    }
    Object.keys(workouts).forEach(t => {
      let w = workouts[t];
      if (w.route.length < 2) delete w.route;
      if (!watch.isCopied("workout/" + w.start)) { watch.workout(w); watch.copied("workout/" + w.start); }
    });
    sendCommand(command(2, 1));
    watch.synced();
  } catch (e) {
    fetching = null;
    device.log("sync: " + reason(e));
    watch.syncFailed(SYNC_FAILED);
  }
  syncing = false;
}

function onSync(since) {
  if (syncing || !ready) return;
  syncing = true;
  start(sync());
}

// ---- which fields a workout summary has, by sport and version (from Gadgetbridge's WorkoutSummaryParser) ----
function getFreestyleParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 5:
    headerSize = 3;
    break;
    case 7:
    headerSize = 5;
    break;
    case 8:
    case 9:
    case 10:
    headerSize = 6;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.short("CALORIES_BURNT");
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(1);
  if (version > 5) {
    builder.skip(6);
  }
  builder.skip(4);
  if (version > 6) {
    builder.skip(1);
  }
  builder.skip(23);
  if (version == 5) {
    builder.skip(10);
    builder.short("XIAOMI_WORKOUT_TYPE");
    builder.skip(8);
  } else {
    builder.skip(11);
    builder.short("XIAOMI_WORKOUT_TYPE");
    builder.skip(11);
    if (version > 7) {
      builder.skip(16);
    }
    if (version >= 10) {
      builder.skip(7);
    }
  }
  return builder;
}
function getIndoorCyclingParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 8:
    headerSize = 7;
    break;
    case 9:
    headerSize = 8;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.skip(4);
  builder.short("CALORIES_BURNT");
  builder.skip(4);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  return builder;
}
function getOutdoorWalkingV1Parser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 3:
    return getOutdoorV3Parser(true);
    case 4:
    headerSize = 4;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.int("DISTANCE_METERS");
  builder.int("CALORIES_BURNT");
  builder.skip(12);
  builder.int("STEPS");
  builder.skip(2);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  return builder;
}
function getOutdoorWalkingV2Parser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 1:
    headerSize = 5;
    break;
    case 2:
    headerSize = 6;
    break;
    case 4:
    headerSize = 7;
    break;
    case 5:
    case 6:
    headerSize = 9;
    break;
    case 9:
    headerSize = 13;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.short("XIAOMI_WORKOUT_TYPE");
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.skip(4);
  builder.int("DISTANCE_METERS");
  builder.skip(2);
  builder.short("CALORIES_BURNT");
  if (version >= 5) {
    builder.skip(4);
  }
  builder.skip(8);
  if (version >= 5) {
    builder.skip(4);
  }
  builder.skip(4);
  builder.int("STEPS");
  if (version >= 5) {
    builder.skip(2);
    builder.short("STEP_RATE_AVG");
  }
  builder.skip(2);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(25);
  if (version == 1) {
    builder.skip(9);
  } else {
    builder.skip(5);
    if (version >= 9) {
      builder.skip(6);
    } else {
      builder.skip(1);
    }
    builder.skip(6);
  }
  builder.skip(20);
  if (version == 6) {
    builder.skip(68);
  }
  if (version >= 9) {
    builder.skip(102);
  }
  return builder;
}
function getOutdoorCyclingParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 4:
    case 5:
    headerSize = 6;
    break;
    case 6:
    headerSize = 7;
    break;
    case 8:
    headerSize = 8;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.short("XIAOMI_WORKOUT_TYPE");
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.skip(4);
  builder.int("DISTANCE_METERS");
  builder.skip(2);
  builder.short("CALORIES_BURNT");
  builder.skip(8);
  if (version >= 5) {
    builder.skip(4);
  }
  builder.skip(4);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(1);
  builder.float("ELEVATION_GAIN");
  builder.skip(26);
  if (version >= 7) {
    builder.skip(5);
  }
  builder.skip(26);
  if (version >= 6) {
    if (version >= 7) {
      builder.skip(5);
    }
    builder.skip(15);
    builder.skipIf(8, route => route == 0xFC || route == 0xFD || route == 0xFF);
    builder.skip(23);
    if (version >= 7) {
      builder.skip(2);
    }
    if (version >= 8) {
      builder.skip(1);
    }
  }
  return builder;
}
function getHiitParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 5:
    case 6:
    headerSize = 4;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.short("CALORIES_BURNT");
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  return builder;
}
function getPoolSwimmingParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 6:
    headerSize = 4;
    break;
    case 7:
    headerSize = 5;
    break;
    case 8:
    headerSize = 8;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.int("DISTANCE_METERS");
  builder.short("CALORIES_BURNT");
  if (version >= 7) {
    builder.skip(4);
  }
  builder.skip(14);
  if (version >= 7) {
    builder.skip(1);
  }
  return builder;
}
function getEllipticalParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 3:
    case 4:
    case 5:
    case 6:
    headerSize = 4;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.short("CALORIES_BURNT");
  builder.int("STEPS");
  if (version >= 6) {
    builder.short("CADENCE_AVG");
  }
  builder.skip(2);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(5);
  if (version >= 4) {
    builder.skip(1);
  }
  return builder;
}
function getRowingParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 4:
    headerSize = 4;
    break;
    case 6:
    case 7:
    headerSize = 5;
    break;
    case 8:
    headerSize = 6;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.short("CALORIES_BURNT");
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(1);
  if (version >= 7) {
    builder.skip(8);
  } else {
    builder.skip(7);
    if (version > 4) {
      builder.skip(1);
    }
  }
  builder.skip(20);
  if (version >= 8) {
    builder.skip(5);
  }
  if (version >= 7) {
    builder.skip(2);
  } else {
    builder.skip(2);
  }
  builder.skip(8);
  if (version >= 7) {
    builder.skip(40);
  } else {
    builder.skip(4);
  }
  return builder;
}
function getTreadmillParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 5:
    headerSize = 4;
    break;
    case 9:
    headerSize = 6;
    break;
    case 10:
    headerSize = 8;
    break;
    case 11:
    headerSize = 9;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.int("DISTANCE_METERS");
  builder.short("CALORIES_BURNT");
  if (version >= 10) {
    builder.skip(4);
  }
  builder.skip(8);
  builder.int("STEPS");
  if (version >= 10) {
    builder.skip(2);
    builder.short("CADENCE_AVG");
  }
  builder.skip(2);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(5);
  if (version == 9) {
    builder.skip(4);
  } else {
    if (version >= 10) {
      builder.skip(1);
    }
    builder.skip(1);
    if (version >= 10) {
      builder.skip(1);
    }
    builder.skip(1);
  }
  builder.skip(22);
  if (version == 9) {
    builder.skip(49);
  }
  if (version >= 11) {
    builder.skip(86);
  }
  return builder;
}
function getOutdoorCyclingV2Parser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 3:
    return getOutdoorV3Parser(false);
    case 4:
    headerSize = 5;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.int("DISTANCE_METERS");
  builder.short("CALORIES_BURNT");
  builder.skip(12);
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  return builder;
}
function getOutdoorV3Parser(withSteps) {
  let builder = layout();
  builder.header = 4;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.int("DISTANCE_METERS");
  builder.short("CALORIES_BURNT");
  builder.skip(12);
  if (withSteps) {
    builder.int("STEPS");
    builder.skip(2);
  }
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(1);
  builder.float("ELEVATION_GAIN");
  return builder;
}
function getJumpRopingParser(fileId) {
  let version = fileId.version;
  let headerSize;
  switch (version) {
    case 3:
    case 5:
    headerSize = 5;
    break;
    default:
    return null;
  }
  let builder = layout();
  builder.header = headerSize;
  builder.skip(4);
  builder.int("TIME_END");
  builder.int("ACTIVE_SECONDS");
  builder.short("CALORIES_BURNT");
  builder.byte("HR_AVG");
  builder.byte("HR_MAX");
  builder.skip(5);
  if (version == 3) {
    builder.skip(3);
  } else {
    builder.skip(4);
  }
  builder.skip(32);
  if (version == 3) {
    builder.skip(47);
  } else {
    builder.skip(52);
  }
  return builder;
}
