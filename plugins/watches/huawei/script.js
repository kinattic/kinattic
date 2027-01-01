// How Huawei and Honor bands talk, ported to JavaScript from Gadgetbridge (AGPL-3.0-or-later).
// Every message has a service, a command and a list of tagged values, goes out in frames with a checksum, and is
// encrypted once the two know each other.

const DEVICE = 0x01, NOTIFY = 0x02, FITNESS = 0x07, FILES = 0x0A, WORKOUT = 0x17, PHONE_GPS = 0x18, HEART = 0x19, SATELLITES = 0x1F;
const RESULT = 0x7F, OK = 100000, NO_NETWORK = 100007;
const ANSWER_MS = 8000, CONFIRM_MS = 45000;

// ---- numbers and values; most significant byte first ----

function number(b, at, n) { let v = 0; for (let i = at; i < at + n; i++) v = v * 256 + b[i]; return v; }
function int(v) { return [(v >> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255]; }
function short(v) { return [(v >> 8) & 255, v & 255]; }

// A value: its tag, its length in 7 bits per byte, and its bytes. A value can be a list of values again.
function put(tag, value) {
  let b = value || [], length = [b.length & 127];
  for (let rest = b.length >> 7; rest > 0; rest >>= 7) length.unshift((rest & 127) | 128);
  return [tag].concat(length, b);
}
function flag(tag, on) { return put(tag, [on ? 1 : 0]); }
function list() { return Array.prototype.concat.apply([], arguments); }

function values(b) {
  let items = [];
  for (let i = 0; i < b.length;) {
    let tag = b[i++];
    if (tag === 0 && i === b.length) break; // Some bands pad a message with one zero byte.
    let length = 0, more = 128;
    for (let n = 0; more; n++) {
      if (i >= b.length || n === 4) throw problem("bad length of a value");
      more = b[i] & 128;
      length = (length << 7) | (b[i++] & 127);
    }
    if (length > b.length - i) throw problem("a value is cut off");
    items.push([tag, b.slice(i, i + length)]);
    i += length;
  }
  let v = {
    has: tag => items.some(t => t[0] === tag),
    bytes: tag => { let f = items.filter(t => t[0] === tag)[0]; return f ? f[1] : null; },
    number: tag => { let f = v.bytes(tag); return f && f.length > 0 && f.length < 5 ? number(f, 0, f.length) : null; },
    text: tag => { let f = v.bytes(tag); return f && plainText(f) || null; },
    list: tag => { let f = v.bytes(tag); return f && values(f); },
    lists: tag => items.filter(t => t[0] === tag).map(t => values(t[1])),
    all: () => items,
    toString: () => items.map(t => bytes.hex([t[0]]) + ":" + bytes.hex(t[1])).join(" ")
  };
  return v;
}

// ---- frames: 5A, length, slice, service, command, values, checksum ----

let slice = 0xF4; // Longest frame until the band names its own limit.
let pending = [];
let sliced = [];

function send(service, command, content) {
  let m = [service, command].concat(secure(content || []));
  let room = slice - 7, frames = [];
  if (m.length <= room) frames.push([0].concat(m));
  else for (let at = 0, i = 0; at < m.length; at += room, i++) frames.push([i === 0 ? 1 : at + room >= m.length ? 3 : 2, i & 255].concat(m.slice(at, at + room)));
  frames.forEach(f => {
    let head = [0x5A].concat(short(f.length), f), whole = head.concat(short(bytes.crc16("xmodem", head)));
    for (let at = 0; at < whole.length; at += device.packetSize()) device.write("write", whole.slice(at, at + device.packetSize()), false);
  });
}

function onNotify(from, p) {
  pending = pending.concat(p);
  while (true) {
    let begin = pending.indexOf(0x5A);
    if (begin < 0) { pending = []; return; }
    if (begin > 0) pending = pending.slice(begin);
    if (pending.length < 3) return;
    let length = number(pending, 1, 2), end = 3 + length;
    if (length < 3) { pending = pending.slice(1); continue; }
    if (pending.length < end + 2) return;
    if (number(pending, end, 2) !== bytes.crc16("xmodem", pending.slice(0, end))) {
      // Not a frame after all, or a damaged one: look for the next.
      device.log("bad checksum, " + pending.length + " bytes");
      pending = pending.slice(1);
      continue;
    }
    let f = pending.slice(3, end);
    pending = pending.slice(end + 2);
    if (f[0] === 0) arrived(f.slice(1));
    else {
      sliced = (f[0] === 1 ? [] : sliced).concat(f.slice(2));
      if (f[0] === 3) { let whole = sliced; sliced = []; arrived(whole); }
      else if (sliced.length > 60000) sliced = [];
    }
  }
}

function arrived(m) {
  if (m.length < 2) return;
  let got = { service: m[0], command: m[1], body: m.slice(2) };
  if (tell(m[0] + "/" + m[1], got)) return;
  try { said(got); } catch (e) { device.log("unreadable " + bytes.hex(m.slice(0, 2)) + ": " + reason(e)); }
}

// ---- encryption ----

let keys = null;

// 12 random bytes and a counter the band also checks: used once per message.
function nonce(counter) { return bytes.random(12).concat(int(counter)); }

function secure(content) {
  if (!keys) return content;
  keys.counter = keys.counter >= 0xFFFFFFFF ? 1 : keys.counter + 1;
  let iv = nonce(keys.counter);
  return list(put(0x7C, [1]), put(0x7D, iv), put(0x7E, bytes.encrypt(keys.mode, keys.secret, iv, content)));
}

// The bytes of a message as they are, or null when it was not encrypted.
function decrypted(body) {
  if (body.length < 3 || body[0] !== 0x7C) return null; // 7C 01 01 starts every encrypted message.
  if (!keys) throw problem("encrypted before login");
  let v = values(body), iv = v.bytes(0x7D), data = v.bytes(0x7E);
  return iv && data ? bytes.decrypt(keys.mode, keys.secret, iv, data) : null;
}
function opened(m) { return values(decrypted(m.body) || m.body); }

// ---- asking: one question at a time ----

let asking = false;
let queue = [];
let tickets = 0;

// The band's answer to the same command, or null when none comes in time.
function* askOrNull(service, command, content, ms) {
  if (asking) { var ticket = "turn" + tickets++; queue.push(ticket); while ((yield until(ticket, 60000)) === null); }
  asking = true;
  send(service, command, content);
  var a = yield until(service + "/" + command, ms || ANSWER_MS);
  asking = false;
  if (queue.length) tell(queue.shift(), true);
  return a && opened(a);
}
function* ask(service, command, content, ms) {
  var a = yield askOrNull(service, command, content, ms);
  if (!a) throw problem("no answer to " + bytes.hex([service, command]));
  return a;
}

// ---- login ----

// These are the same in every band of a generation: they prove that the other side speaks the protocol. What
// protects the data is the random key made when pairing.
const DIGESTS = ["70FB6C24035FDB552F38898AEEDE3F69", "93ACDEF76ACB09857DBFE5261AABCD78", "9C2763A9CCE134766DE3FF6118200553"].map(bytes.from);
const MIX_1 = [bytes.text("oujymwq4clv9378y"), bytes.text("b10jgfd9y7vsuda9")];
const MIX_23 = ["555386FC632007AA86493522B86AE25C", "33079BC57A886D3CF56137096F228000"].map(bytes.from);
const CHALLENGE = [1, 0], CHALLENGE_4 = [4, 0], ANSWER = [1, 0x10];

const REFUSED = "The band refused the login. It may still belong to another app: remove it there, or reset the band to factory settings.";
const NOT_ACCEPTED = "The band didn't accept KinAttic. If it shows a pairing question, confirm it, then try again. If it still belongs to another app, remove it there first.";
const NEWER = "This band uses Huawei's newer pairing, which KinAttic can't do yet. Use Gadgetbridge and Health Connect for it.";
const UNKNOWN = "The band answered in a way KinAttic doesn't know.";

function digest(version) { return DIGESTS[version === 1 || version === 4 ? 0 : version === 2 ? 1 : 2]; }
function upper(b) { return bytes.hex(b).toUpperCase(); }

// The login every band since the Band 2 Pro has: 32 bytes that sign both nonces.
function proof(kind, version, nonces) { return bytes.hmacSha256(bytes.hmacSha256(digest(version).concat(kind), nonces), nonces); }

// The "HiChain Lite" login of newer bands, with the band's own code mixed in.
function liteProof(kind, version, algo, code, nonces) {
  if (version === 2) return bytes.hmacSha256(code.concat(kind), nonces);
  let hash = bytes.sha256(bytes.text(upper(code)));
  let secret = digest(version).map((d, i) => d ^ hash[i]).concat(kind);
  let middle = algo === 1 ? bytes.pbkdf2(upper(secret), bytes.text(upper(nonces)), 1000) : bytes.hmacSha256(secret, nonces);
  return bytes.hmacSha256(middle, nonces);
}

// The key that wraps our own one while pairing, made from the band's Bluetooth address.
function wrappingKey(version) {
  let mix = version === 1 ? MIX_1 : MIX_23, address = bytes.text(device.address().replace(/:/g, "") + "0000");
  let mixed = bytes.sha256(mix[0].map((a, i) => ((a << 4) ^ mix[1][i]) & 255));
  return bytes.sha256(mixed.slice(0, 16).map((m, i) => (m >> 6) ^ address[i])).slice(0, 16);
}

// Who we are to one band. Made once when pairing; the band lets the same identity back in without asking.
function identity() {
  let saved = device.recall("keys");
  if (saved) try { return JSON.parse(saved); } catch (e) { device.log("the saved key is damaged"); }
  let made = { secret: bytes.hex(bytes.random(16)), phoneAddress: "FF:FF:FF" + bytes.random(3).map(b => ":" + upper([b])).join(""), phoneId: upper(bytes.random(16)) };
  device.remember("keys", JSON.stringify(made));
  return made;
}

// For good: trying again and again would only make the band buzz.
function refuse(why) { return { why: why, refused: true }; }

function* logIn(me) {
  var secret = bytes.from(me.secret), serial = bytes.text(me.phoneAddress.replace(/:/g, "").slice(-6));
  var link = yield ask(DEVICE, 0x01, list(put(1), put(2), put(3), put(4)));
  if (link.number(2) > 32) slice = link.number(2);
  var hello = link.bytes(5);
  if (!hello || hello.length < 18) throw problem(UNKNOWN);
  var version = hello[1], bandNonce = hello.slice(2, 18), support = link.number(7) || 0, algo = link.number(8) || 0;
  var mode = link.number(0x0C) === 1 ? "GCM" : "CBC", lite = support >= 1 && support <= 4;
  device.log("login: version " + version + ", support " + support + ", algo " + algo + ", " + mode + ", slice " + slice);

  // Newer bands name the login they want. Only the "Lite" one works without Huawei's servers or a code typed in.
  if (lite) {
    var kind = support === 4 ? 4 : 2;
    var offer = yield ask(DEVICE, 0x33, list(
      put(1, [kind]), put(2, [1]), put(5, bytes.text(me.phoneId)), put(3, [1]), put(4, [0]),
      kind === 4 ? list(put(6), put(7, bytes.text("FitTrack"))) : [], mode === "GCM" ? put(0x0D, [1]) : []));
    var type = offer.number(1) === 1 ? OK : -1;
    if (offer.number(2) !== null) type = offer.number(1) === 4 ? offer.number(2) ^ 4 : offer.number(2);
    if (offer.number(RESULT) !== null) type = offer.number(RESULT);
    device.log("login type " + type);
    if (type !== 1 && type !== 2) throw refuse(NEWER);
  }
  // They sign with a code they show us first; version 2 with the key itself.
  var code = secret;
  if (lite && version !== 2) {
    var shown = yield ask(DEVICE, 0x2C, put(1));
    if (!shown.bytes(1) || !shown.bytes(2)) throw refuse(REFUSED);
    code = bytes.decrypt(mode, digest(version), shown.bytes(2), shown.bytes(1));
  }
  var mine = bytes.random(16), nonces = bandNonce.concat(mine);
  var sign = kind => lite ? liteProof(kind, version, algo, code, nonces) : proof(kind, version, nonces);
  var challenge = sign(!lite && version === 4 ? CHALLENGE_4 : CHALLENGE);
  var reply = yield askOrNull(DEVICE, 0x13, list(put(1, challenge), put(2, short(version).concat(mine)), lite ? put(3, [algo]) : []));
  if (!reply || !reply.bytes(1) || bytes.hex(reply.bytes(1)) !== bytes.hex(sign(ANSWER))) throw refuse(REFUSED);

  var bond = yield ask(DEVICE, 0x0F, list(put(1), put(3, serial), put(4, [2]), put(5), put(7, bytes.text(me.phoneAddress)), put(9)));
  var counter = bond.number(9) || 0, known = bond.number(1) === 1;
  device.log("bond: known " + known);
  if (lite || !known) {
    var iv = nonce(counter + 1);
    var wrapped = bytes.encrypt(mode, lite ? challenge.slice(0, 16) : wrappingKey(version), iv, secret);
    // The band can ask its wearer to confirm the first time. Not every band answers this; whether the key was
    // taken shows with the next question.
    var done = yield askOrNull(DEVICE, 0x0E, list(put(1), put(3, [0]), put(5, serial), put(6, wrapped), put(7, iv)), known ? ANSWER_MS : CONFIRM_MS);
    device.log("bond: " + (done || "no answer"));
  }
  keys = { secret: secret, mode: mode === "GCM" || support === 4 ? "GCM" : "CBC", counter: counter + 1 };
}

// ---- what the band can do ----

const SERVICES = [
  0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B,
  0x1D, 0x20, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x2A, 0x2B, 0x2D, 0x2E, 0x30, 0x32, 0x33, 0x34, 0x35];
// Asked about in this order; the band answers with one byte for each.
const COMMANDS = [
  [FITNESS, [0x01, 0x03, 0x05, 0x07, 0x08, 0x09, 0x0A, 0x0E, 0x10, 0x13, 0x16, 0x15, 0x17, 0x18, 0x1B, 0x1C, 0x1D, 0x1E, 0x21, 0x22, 0x23, 0x24, 0x25, 0x28, 0x29, 0x06, 0x1F]],
  [FILES, [0x01, 0x09, 0x0A]],
  [WORKOUT, [0x01, 0x04, 0x06, 0x07, 0x0B, 0x0C, 0x10, 0x12, 0x15, 0x17]],
  [HEART, [0x01, 0x04]]];
let services = [];
const commands = {};

function can(service, command) { return (commands[service] || []).indexOf(command) >= 0; }

function* readCapabilities() {
  var a = yield askOrNull(DEVICE, 0x02, put(1, SERVICES));
  var flags = a && a.bytes(2) || [];
  services = SERVICES.filter((s, i) => flags[i] === 1);
  for (var c of COMMANDS) {
    if (services.length && services.indexOf(c[0]) < 0) continue;
    var b = yield askOrNull(DEVICE, 0x03, put(0x81, list(put(2, [c[0]]), put(3, c[1]))));
    var box = b && b.list(0x81), on = box && box.bytes(4);
    if (on) commands[c[0]] = c[1].filter((x, i) => on[i] === 1);
  }
  device.log("services " + bytes.hex(services) + "; " + Object.keys(commands).map(s => bytes.hex([Number(s)]) + ": " + bytes.hex(commands[s])).join(" "));
}

// ---- settings ----

const AUTO_HEART_RATE = 0x17, LIVE_HEART_RATE = 0x1C, AUTO_OXYGEN = 0x24;
const OFF = 0, ALWAYS = 2; // Of "dayHeartRate"; 1 is every 10 minutes at rest, every second in intense exercise.
let oxygen = false;

function* set(command, on) { yield askOrNull(FITNESS, command, flag(1, on)); }

// What the band does by itself between workouts. The two switches are Huawei's "Real-time" and "Smart" modes.
function* setDayHeartRate() {
  if (can(FITNESS, LIVE_HEART_RATE)) yield set(LIVE_HEART_RATE, settings.dayHeartRate === ALWAYS);
  if (can(FITNESS, AUTO_HEART_RATE)) yield set(AUTO_HEART_RATE, settings.dayHeartRate !== OFF);
}

// Some bands measure blood oxygen by themselves without listing it: they say so when it is switched. The answer is
// kept; one that stays silent is asked three times in all, as waiting holds up the connection.
function* setOxygen() {
  var before = device.recall("oxygen") || "";
  if (can(FITNESS, AUTO_OXYGEN) || before === "yes") { oxygen = true; yield set(AUTO_OXYGEN, settings.autoOxygen === 1); return; }
  if (before === "no" || before.length >= 3) return;
  var a = yield askOrNull(FITNESS, AUTO_OXYGEN, flag(1, settings.autoOxygen === 1), 3000);
  oxygen = a !== null && a.number(RESULT) === OK;
  device.remember("oxygen", a ? (oxygen ? "yes" : "no") : before + "-");
  device.log("blood oxygen by itself: " + (a || "no answer"));
}

function* tellPerson() {
  var p = device.person();
  if (!p) return;
  yield askOrNull(FITNESS, 0x02, list(
    put(1, [p.heightCm]), put(2, [p.weightKg]), put(3, [new Date(device.now()).getUTCFullYear() - p.birthYear]), put(4, int(p.birthYear * 65536 + 257)),
    put(5, [p.male ? 1 : 2]), put(6, [Math.round(0.42 * p.heightCm)]), put(7, [Math.round(0.83 * p.heightCm)])));
}

function* battery() {
  var a = yield askOrNull(DEVICE, 0x08, put(1));
  var b = a && a.bytes(1);
  return b && b.length && b[0] <= 100 ? b[0] : null;
}

// ---- connecting ----

let ready = false;

function* connect() {
  var known = device.recall("known") === "1";
  var info = null;
  try {
    yield logIn(identity());
    // The first question that needs our key: a band that kept another one stays silent here, one that is far away does too.
    info = yield askOrNull(DEVICE, 0x07, list.apply(null, [0x01, 0x02, 0x07, 0x09, 0x0A, 0x11, 0x12, 0x16, 0x1A, 0x1D, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23].map(t => put(t))));
  } catch (e) {
    device.log("login: " + reason(e));
    if (e && e.refused) device.fail(e.why); else device.reconnect(e && e.why || UNKNOWN);
    return;
  }
  if (!info) {
    var failures = Number(device.recall("failures") || 0) + 1, over = !known || failures >= 3;
    device.remember("failures", String(over ? 0 : failures));
    if (over) device.fail(NOT_ACCEPTED); else device.reconnect(NOT_ACCEPTED);
    return;
  }
  if (device.recall("failures")) device.remember("failures", "0");
  if (!known) device.remember("known", "1");
  try {
    var now = Math.floor(device.now() / 1000), minutes = Math.trunc(device.clock(now).offset / 60);
    yield askOrNull(DEVICE, 0x05, list(put(1, int(now)), put(2, [Math.trunc(Math.abs(minutes) / 60) + (minutes < 0 ? 128 : 0), Math.abs(minutes) % 60])));
    var charge = yield battery();
    yield readCapabilities();
    // With Huawei's TruSleep on, the band keeps the stages in a file only Huawei can read; off, it hands over light and deep sleep.
    if (can(FITNESS, 0x16)) yield set(0x16, false);
    if (can(FITNESS, 0x23)) yield askOrNull(FITNESS, 0x23, put(1, int(1)));
    if (can(WORKOUT, 0x17)) yield askOrNull(WORKOUT, 0x17, put(1, int(3)));
    // Also ends a live measurement a lost connection left running.
    yield closeLive();
    yield setOxygen();
    yield tellPerson();
    // Asking what positions it takes, as Gadgetbridge does on connecting, tells the band this phone can give it some;
    // it then says when it turns its GPS on (18/02), which starts the head start.
    if (services.indexOf(PHONE_GPS) >= 0) {
      var gps = yield askOrNull(PHONE_GPS, 0x01, put(0x81));
      if (gps && gps.list(0x81)) { gpsBits = gps.list(0x81).number(2) || 0; device.log("the band takes positions from the phone: " + String(gps.list(0x81)).slice(0, 40)); }
    }
    yield setUpNotifications();
    ready = true;
    watch.ready({ model: info.text(0x0A), software: info.text(0x07), battery: charge });
  } catch (e) { device.log("setup: " + reason(e)); device.reconnect(UNKNOWN); }
}

function onConnect() {
  if (!device.has("write") || !device.has("notify")) { device.fail("This device doesn't speak the Huawei band protocol."); return; }
  device.subscribe("notify");
  ringing = null;
  start(connect());
}

// ---- the phone's notifications (Notifications.java and SendNotificationRequest.java in Gadgetbridge) ----

const NOTE_CALL = 0x01, NOTE_STOP = 0x0C, NOTE_EMAIL = 0x0F, NOTE_GENERIC = 0x7F;
const TEXT = 0x01, SENDER = 0x02, TITLE = 0x03;
let noteFormat = 2, noteLength = 0, noteNumber = 0, ringing = null;

// How long a text may be and how it is written, then notifications on, as Gadgetbridge does while connecting.
function* setUpNotifications() {
  if (services.length && services.indexOf(NOTIFY) < 0) return;
  var a = yield askOrNull(NOTIFY, 0x02, put(1));
  var box = a && a.list(0x81), inner = box && box.list(0x82), all = inner && inner.list(0x90);
  (all ? all.lists(0x91) : []).forEach(c => { if (c.number(0x12) === 1) { noteLength = c.number(0x14) || noteLength; } });
  yield askOrNull(NOTIFY, 0x04, put(0x81, list(flag(2, true), flag(3, true))));
  device.log("notifications: texts up to " + (noteLength || "?") + " characters");
}

// One text of a notification: what it is, how it is written and, unless empty, the words.
function textOf(type, words) {
  let t = String(words || "").replace(/\u0000/g, "");
  return put(0x8D, list(put(0x0E, [type]), put(0x0F, [noteFormat]), t ? put(0x10, bytes.text(t)) : []));
}

function notify(type, texts, app) {
  noteNumber = noteNumber >= 255 ? 1 : noteNumber + 1;
  send(NOTIFY, 0x01, list(put(1, short(noteNumber)), put(2, [type]), flag(3, true), put(0x84, put(0x8C, list.apply(null, texts))), app ? put(0x11, bytes.text(app.slice(0, 127))) : []));
}

function onNotification(n) {
  if (!ready) return;
  if (n.kind === "call") { ringing = n.id; notify(NOTE_CALL, [textOf(TEXT, n.title || n.appName)], null); return; }
  // The band cuts nothing itself: as Gadgetbridge, leave room and end with three dots.
  let most = noteLength > 20 ? noteLength - 13 : 200, body = n.text.length > most ? n.text.slice(0, most) + "..." : n.text;
  notify(n.kind === "email" ? NOTE_EMAIL : NOTE_GENERIC, [textOf(TITLE, n.title || n.appName), textOf(SENDER, ""), textOf(TEXT, body)], n.app);
}

function onNotificationGone(id) {
  // The band takes away a call that stopped ringing; other notifications stay until read on it.
  if (!ready || id !== ringing) return;
  ringing = null;
  notify(NOTE_STOP, [textOf(TEXT, "")], null);
}

// ---- live heart rate and steps ----

const HEART_SWITCH = 0x01, HEART_REPORT = 0x03, QUIET_MS = 45000, STEPS_MS = 10000;
let beating = false, counting = 0, rounds = 0, lastBeat = 0;

function sensible(bpm) { return bpm >= 25 && bpm <= 250 ? bpm : null; }

// Newer bands have a heart rate service for it, older ones a switch in the fitness service; the band ignores the one it doesn't know.
function openLive() {
  send(HEART, HEART_SWITCH, list(put(1, [1]), put(2, [2])));
  if (can(FITNESS, LIVE_HEART_RATE) || !can(HEART, HEART_SWITCH)) send(FITNESS, LIVE_HEART_RATE, flag(1, true));
}

// Goes back to what the band does by itself, as both can share one switch.
function* closeLive() {
  send(HEART, HEART_SWITCH, list(put(1, [2]), put(2, [2])));
  if (!can(FITNESS, LIVE_HEART_RATE) && !can(HEART, HEART_SWITCH)) send(FITNESS, LIVE_HEART_RATE, flag(1, false));
  yield setDayHeartRate();
}

let watching = null;
// A band that went silent is asked again.
function watchOver() {
  watching = later(QUIET_MS, () => {
    if (device.now() - lastBeat >= QUIET_MS) { device.log("no live heart rate for a while, asking again"); openLive(); }
    watchOver();
  });
}

function* countSteps(round) {
  // A band that does not know the question is not asked forever.
  for (var silent = 0; counting === round && silent < 5;) {
    var a = yield attempt(askOrNull(FITNESS, 0x03, put(1)));
    var box = a && a.list(0x81);
    // Walking and running are counted apart.
    var parts = box ? box.lists(0x83).map(p => p.number(5)).filter(n => n !== null) : [];
    if (parts.length) { silent = 0; if (counting === round) device.sensor("STEPS", parts.reduce((s, n) => s + n, 0)); } else silent++;
    yield sleep(STEPS_MS);
  }
}

function onWanted(wanted) {
  if (!ready) return;
  let beat = wanted.indexOf("HEART_RATE") >= 0, steps = wanted.indexOf("STEPS") >= 0;
  if (beat && !beating) { lastBeat = device.now(); openLive(); watchOver(); }
  if (!beat && beating) { never(watching); start(attempt(closeLive())); }
  beating = beat;
  if (steps && !counting) { counting = ++rounds; start(countSteps(rounds)); }
  if (!steps) counting = 0;
}

function onSettings() {
  if (!ready) return;
  // While someone watches the live value the band measures anyway; it gets the new setting when that ends.
  if (!beating) start(attempt(setDayHeartRate()));
  if (oxygen) start(attempt(set(AUTO_OXYGEN, settings.autoOxygen === 1)));
}

// ---- what the band says by itself ----

// When the band starts its GPS, the phone's position goes to it for two minutes, so that it finds its own sooner
// (user, Dec 29: "the band gets an updated position to get the gps fix expedited"). Only that long: after that the
// phone is often left on the bench, and its position would be a wrong route. As Gadgetbridge sends it (18/01, 18/03, 18/07).
const HEAD_START_MS = 120000;
let headStart = null; // Until when, while it runs.
let gpsAnswered = false, gpsBits = 0;
const HEAD_START_GAP_MS = 600000;
let lastHeadStart = -HEAD_START_GAP_MS, asks = [];

function* giveHeadStart() {
  var until = device.now() + HEAD_START_MS;
  headStart = until;
  var bits = gpsBits;
  if (!bits) { var p = yield askOrNull(PHONE_GPS, 0x01, put(0x81)); var box = p && p.list(0x81); bits = gpsBits = box ? box.number(2) || 0 : 0; }
  device.log("the band starts its GPS, the phone's position goes to it for 2 minutes");
  var sent = 0, told = false;
  while (headStart === until && device.now() < until) {
    var at = device.position((until - device.now()) / 1000);
    if (at) {
      // Without a word on what it takes, the one position it can always have, every 10 s.
      // 18/07 only when the band said nothing of what it takes: the user's band refuses it (100003) and takes 18/03.
      if (!(bits & 0x10) && sent % 10 === 0) { send(PHONE_GPS, 0x07, list(put(1, int(Math.floor(at.time / 1000))), put(2, bytes.double(at.lon)), put(3, bytes.double(at.lat)))); told = true; }
      if (bits & 0x10) {
        var one = list(put(9, bytes.double(at.lat)), put(0x0A, bytes.double(at.lon)));
        if (bits & 0x04 && at.altitude !== null && at.altitude !== undefined) one = list(one, put(5, short(Math.round(at.altitude))));
        if (bits & 0x80) one = list(one, put(0x0E, bytes.double(at.accuracy)));
        send(PHONE_GPS, 0x03, put(0x81, put(0x82, one)));
      }
      sent++;
    }
    yield sleep(1000);
  }
  device.log("the phone's position went to the band " + sent + " times" + (sent ? "" : ", none was there") + (headStart === until ? "" : ", stopped early"));
  if (headStart === until) headStart = null;
}

let satellites = 0;

let block = null; // Of a file that is arriving.

function said(m) {
  if (m.service === NOTIFY && m.command === 0x01) { let r = opened(m).number(RESULT); if (r !== null && r !== OK) device.log("the band refused a notification: " + r); return; }
  if (m.service === FILES && m.command === 0x05) { fileData(m); return; }
  if (m.service === SATELLITES && m.command === 0x01) {
    // The band asks while it looks for its position: right after a workout starts (02: 2 on the user's Band 4 Pro,
    // Dec 29), or again and again every 5 s (seen with 02: 1 during an indoor workout, Dec 30). Either way the phone's
    // position goes to it as a head start, at most once in 10 minutes so the phone's GPS stays off otherwise.
    var box = opened(m).list(0x81), why = box ? box.number(2) : null, now = device.now();
    asks = asks.filter(t => now - t < 20000).concat([now]);
    if (satellites < 5) device.log("the band asks for GPS satellite data (" + String(opened(m)).slice(0, 40) + ")");
    if ((why === 2 || asks.length >= 3) && !headStart && now - lastHeadStart > HEAD_START_GAP_MS) {
      lastHeadStart = now;
      device.log("the band looks for its position");
      start(giveHeadStart());
    }
    // Before it looks for GPS the band wants satellite data the phone fetches from Huawei, and repeats itself until
    // it gets an answer. There is none, as with a phone without a network; the band then finds its position alone.
    ++satellites;
    if (satellites <= 100) send(SATELLITES, 0x01, put(RESULT, int(NO_NETWORK)));
    return;
  }
  if (m.service === PHONE_GPS && m.command === 0x02) {
    // The band starts (01: 1) or stops (01: 0) its GPS and would take the phone's position.
    let on = opened(m).number(1) === 1;
    device.log("the band turns its GPS " + (on ? "on" : "off") + (headStart ? " while it gets the phone's position" : ""));
    send(PHONE_GPS, 0x02, put(RESULT, int(OK)));
    if (on && !headStart) start(giveHeadStart()); else if (!on) headStart = null;
    return;
  }
  if (m.service === PHONE_GPS && m.command === 0x03) {
    let answer = opened(m).number(RESULT);
    if (answer !== null && answer !== OK) { device.log("the band wants no more positions: " + answer); headStart = null; }
    else if (!gpsAnswered) { gpsAnswered = true; device.log("the band takes the phone's position: " + answer); }
    return;
  }
  let v = opened(m);
  let bpm = null;
  if (m.service === HEART && m.command === HEART_REPORT) {
    v.lists(0x81).forEach(box => box.lists(0x82).forEach(r => { bpm = sensible(r.number(3)) || bpm; }));
  } else if (m.service === FITNESS && m.command === LIVE_HEART_RATE) {
    if (!v.has(RESULT)) v.all().forEach(t => { if (bpm === null && t[1].length === 1) bpm = sensible(t[1][0]); });
  } else device.log("the band says " + bytes.hex([m.service, m.command]) + " " + String(v).slice(0, 120));
  if (bpm !== null) { lastBeat = device.now(); device.sensor("HEART_RATE", bpm); }
}

// ---- the minutes of the day, and sleep ----

let odd = null;

// Which values follow is said by a map of bits, and by a second one when the first has its high bit set.
function minute(time, b) {
  if (!b.length) return null;
  let m = { time: time }, first = b[0], second = first & 0x80 && b.length > 1 ? b[1] : 0;
  let i = first & 0x80 && b.length > 1 ? 2 : 1;
  for (let bit = 0; bit < 7; bit++) {
    if (!(first >> bit & 1)) continue;
    let size = bit === 5 || bit === 6 ? 1 : 2;
    if (i + size > b.length) return m;
    let v = number(b, i, size);
    i += size;
    if (bit === 1) m.steps = v; else if (bit === 3) m.distanceM = v; else if (bit === 6 && sensible(v)) m.heartRate = v;
  }
  for (let bit = 0; bit < 8; bit++) {
    if (!(second >> bit & 1)) continue;
    if (i >= b.length) return m;
    let v = b[i++];
    if (bit === 0 && v >= 50 && v <= 100) m.oxygen = v;
    else if (bit === 1) { if (sensible(v)) m.restingHeartRate = v; }
    else odd = bytes.hex(b);
  }
  return m;
}

function* blocks(command, from, to) {
  var a = yield ask(FITNESS, command, list(put(0x81), put(3, int(from)), put(4, int(to))));
  var box = a.list(0x81);
  return box && box.number(2) || 0;
}

function* copyMinutes(from, to) {
  var count = yield blocks(0x0A, from, to);
  var all = [], measured = 0;
  odd = null;
  for (var i = 0; i < count; i++) {
    var a = yield ask(FITNESS, 0x0B, put(0x81, put(2, short(i))));
    var box = a.list(0x81), base = box && box.number(3);
    if (base) box.lists(0x84).forEach(m => {
      var at = m.number(5), data = m.bytes(6), got = at !== null && data ? minute(base + 60 * at, data) : null;
      if (got) { all.push(got); if (got.oxygen) measured++; }
    });
    // Saved now and then, so a lost connection does not cost everything so far.
    if (all.length >= 500) { watch.minutes(all); all = []; }
    watch.progress((i + 1) / count);
  }
  if (all.length) watch.minutes(all);
  device.log("minutes: " + count + " blocks, blood oxygen: " + measured + (odd ? ", not understood: " + odd : ""));
}

function* copySleep(from, to) {
  var count = yield blocks(0x0C, from, to);
  var out = [];
  for (var i = 0; i < count; i++) {
    var a = yield ask(FITNESS, 0x0D, put(0x81, put(2, short(i))));
    var box = a.list(0x81);
    if (box) box.lists(0x83).forEach(s => {
      var type = s.number(4), b = s.bytes(5);
      if (!b || b.length < 6 || (type !== 6 && type !== 7)) return;
      var begin = number(b, 0, 4), minutes = number(b, 4, 2);
      if (minutes) out.push({ start: begin, end: begin + 60 * minutes, stage: type === 7 ? "DEEP" : "LIGHT" });
    });
  }
  if (out.length) watch.sleep(out);
  device.log("sleep: " + count + " blocks");
}

// ---- workouts ----

// The band's own numbers. In the third place: on a treadmill.
const SPORTS = {
  1: ["RUNNING", "Run"], 2: ["WALKING", "Walk"], 3: ["CYCLING", "Cycling"], 4: ["HIKING", "Hike"], 5: ["RUNNING", "Treadmill run", true],
  6: ["SWIMMING", "Pool swim"], 7: ["CYCLING_INDOOR", "Indoor cycling"], 8: ["SWIMMING", "Open water swim"], 11: ["RUNNING", "Trail run"],
  13: ["WALKING", "Indoor walk"], 14: ["HIKING", "Hike"], 21: ["OTHER", "Jump rope"], 128: ["OTHER", "Table tennis"], 129: ["OTHER", "Badminton"],
  130: ["OTHER", "Tennis"], 131: ["OTHER", "Soccer"], 132: ["OTHER", "Basketball"], 133: ["OTHER", "Volleyball"], 134: ["OTHER", "Elliptical"],
  135: ["OTHER", "Rowing machine"], 137: ["OTHER", "Yoga"], 138: ["OTHER", "Pilates"], 139: ["OTHER", "Aerobics"], 140: ["STRENGTH", "Strength training"],
  141: ["CYCLING_INDOOR", "Spinning"], 143: ["OTHER", "HIIT"], 145: ["OTHER", "CrossFit"], 146: ["STRENGTH", "Functional training"], 149: ["OTHER", "Boxing"], 167: ["OTHER", "Dance"]
};

function* copyWorkouts(from, to) {
  var a = yield ask(WORKOUT, 0x07, put(0x81, list(put(3, int(from)), put(4, int(to)))));
  var box = a.has(RESULT) ? null : a.list(0x81);
  for (var ref of box ? box.lists(0x85) : []) {
    var n = ref.number(6);
    if (n === null) continue;
    var b = yield ask(WORKOUT, 0x08, put(0x81, put(2, short(n))));
    var totals = b.has(RESULT) ? null : b.list(0x81);
    var begin = totals && totals.number(4), end = totals && totals.number(5);
    if (!begin || !end || end <= begin || watch.isCopied("workout/" + begin)) continue;
    yield copyWorkout(n, ref.number(7) || 0, begin, end, totals);
  }
}

function* copyWorkout(n, count, begin, end, totals) {
  // -1 stands for "not measured".
  var value = tag => { var v = totals.number(tag); return v > 0 && v < 0x80000000 ? v : undefined; };
  var sport = SPORTS[totals.number(0x14)] || ["OTHER", "Workout"];
  var w = { start: begin, end: end, sport: sport[0], name: sport[1], treadmill: sport[2] === true, kcal: value(6), distanceM: value(7), steps: value(8), heartRate: [], speed: [] };
  if (value(0x0B)) w.climbM = value(0x0B) / 10;
  // Seconds, or milliseconds when that cannot be.
  var active = value(0x12) || value(9) || 0, seconds = active > 2 * (end - begin) ? Math.floor(active / 1000) : active;
  if (seconds >= 1 && seconds <= end - begin) w.activeS = seconds;
  for (var i = 0; i < count; i++) {
    var a = yield ask(WORKOUT, 0x0A, put(0x81, list(put(2, short(n)), put(3, short(i)), put(7))));
    var box = a.has(RESULT) ? null : a.list(0x81);
    if (box) samples(box, w);
  }
  // The route is an extra: a workout without it is still worth having, and is asked for again next time.
  var complete = true;
  try {
    var route = yield copyRoute(n);
    var first = route[0];
    // A file read wrongly starts at another time or at 0° 0°: then the band's own speeds count, and it is asked for again.
    if (first && (first[0] < begin - 600 || first[0] > end + 600 || Math.abs(first[1]) < 0.01 && Math.abs(first[2]) < 0.01)) {
      device.log("route of " + begin + ": " + route.length + " points from " + first[0] + " at " + first[1] + "," + first[2] + ", not used; " +
        files.size("route") + " bytes, start " + files.part("route", 0, 80).join(","));
      route = [];
      complete = false;
    }
    if (route.length) { w.route = route; w.speed = []; } // Speeds are worked out from the route.
  } catch (e) { device.log("route of " + begin + ": " + reason(e)); complete = false; }
  device.log("workout " + begin + ": type " + totals.number(0x14) + ", " + w.heartRate.length + " heart rates, " + (w.route || []).length + " route points");
  watch.workout(w);
  if (complete) watch.copied("workout/" + begin);
}

// Bytes per value, by bit of the map in the header; the seventh is a block of its own with the length in tag 08.
const SAMPLE_BYTES = [1, 2, 1, 2, 2, 4, -1, 2, 2, 2];

function samples(box, w) {
  let head = box.bytes(4), data = box.bytes(5);
  if (!head || head.length < 14 || !data) return;
  let begin = number(head, 4, 4), interval = head[8], map = number(head, 12, 2);
  let expected = SAMPLE_BYTES.reduce((s, n, i) => s + (map >> i & 1 ? (n < 0 ? box.number(8) || 0 : n) : 0), 0);
  // The heart rate comes first, so unknown values behind it do no harm as long as the length is right.
  let size = head[11] || expected;
  if (size <= 0) return;
  for (let i = 0, count = Math.min(number(head, 9, 2), Math.floor(data.length / size)); i < count; i++) {
    let time = begin + i * interval, at = i * size;
    if (map & 1 && sensible(data[at])) w.heartRate.push([time, data[at]]);
    // In tenths of a metre per second, right behind the heart rate. More than 25 m/s stands for "not measured".
    if (map & 2 && at + (map & 1) + 1 < data.length) { let v = number(data, at + (map & 1), 2); if (v <= 250) w.speed.push([time, v / 10]); }
  }
}

// ---- files: the route of a workout ----

function fileData(m) {
  if (!block) return;
  let data = null;
  // Some bands send file data bare.
  try { data = decrypted(m.body); } catch (e) { data = null; }
  if (data === null) data = m.body;
  if (!data.length || data[0] >= block.parts.length || block.parts[data[0]]) return;
  block.parts[data[0]] = data.slice(1);
  if (++block.got === block.parts.length) tell("block", true);
}

// One block: asked for once, then the band sends it in numbered packets.
function* fileBlock(name, offset, size, packet) {
  block = { parts: [], got: 0 };
  for (var i = 0; i < Math.ceil(size / packet); i++) block.parts.push(null);
  try {
    var a = yield askOrNull(FILES, 0x04, list(put(1, bytes.text(name)), put(2, int(offset)), put(3, int(size))));
    if (a && a.number(RESULT) !== null && a.number(RESULT) !== OK) throw problem("file block " + offset + " refused");
    if (block.got < block.parts.length && (yield until("block", 20000)) === null) throw problem("file block " + offset + " missing");
    var data = Array.prototype.concat.apply([], block.parts).slice(0, size);
    if (data.length !== size) throw problem("file block " + offset + " too short");
    files.add("route", data);
  } finally { block = null; }
}

function* copyRoute(n) {
  if (!(commands[FILES] || []).length && services.length && services.indexOf(FILES) < 0) return [];
  var a = yield askOrNull(FILES, 0x01, list(put(2, [2]), put(0x86, list(put(7, [1]), put(0x88, put(9, short(n)))))));
  if (!a || a.has(RESULT)) return [];
  var box = a.list(0x8B), inner = box && box.list(0x8C), names = a.text(1) || inner && inner.text(0x0D) || "";
  var name = names.split(";").filter(s => s.indexOf("_gps.bin") >= 0)[0];
  if (!name) return [];
  var sizes = yield ask(FILES, 0x02, list(put(6, [2]), put(7, [3])));
  var packet = sizes.number(3), most = sizes.number(4);
  var about = yield ask(FILES, 0x03, put(1, bytes.text(name)));
  var length = about.number(2);
  if (!packet || !most || most / packet > 256 || !length || length > 4194304) return [];
  files.begin("route");
  for (var at = 0; at < length; at += most) yield fileBlock(name, at, Math.min(most, length - at), packet);
  send(FILES, 0x06, flag(6, true));
  return yield route(length);
}

function double(b) { // Least significant byte first.
  let sign = b[7] >> 7 ? -1 : 1, exponent = (b[7] & 127) * 16 + (b[6] >> 4);
  let m = b[6] & 15;
  for (let i = 5; i >= 0; i--) m = m * 256 + b[i];
  return exponent === 0 || exponent === 2047 ? 0 : sign * (1 + m / 4503599627370496) * Math.pow(2, exponent - 1023);
}

const RAD = Math.PI / 180, EARTH_M = 6378245; // The radius the band's metres are based on (Krasovsky 1940).

// Where the start of the route is told: as Gadgetbridge reads it, or 15 bytes later, as on a Band 4 Pro with
// firmware 1.5.0.66 (Dec 29: the time at 0x30, the place at 0x34 and 0x3C, rows from 77). Null when neither makes sense.
function routeStart(head) {
  for (var shift of [0, 15]) {
    var at = 0x20 + shift;
    if (head.length < at + 21) continue;
    var time = head[at + 1] + head[at + 2] * 256 + head[at + 3] * 65536 + head[at + 4] * 16777216;
    var lon = double(head.slice(at + 5, at + 13)), lat = double(head.slice(at + 13, at + 21));
    if (time < 1e9 || time > 4e9 || !(Math.abs(lat) <= 90 && Math.abs(lon) <= 180) || Math.abs(lat) < 0.01 && Math.abs(lon) < 0.01) continue;
    var high = (head[at] & 3) === 3;
    return { time: time, lon: lon, lat: lat, high: high, from: (high ? 70 : 62) + shift };
  }
  return null;
}

// A starting point, then small steps in metres.
function* route(length) {
  if (length < 70) return [];
  var head = files.part("route", 0, 90), start = routeStart(head);
  // Told in the connection log, so that the next kind of file can be read too.
  if (!start) throw problem(length + " bytes, start not understood: " + head.join(","));
  var high = start.high, from = start.from, size = high ? 19 : 15;
  var lon0 = start.lon * RAD, lat0 = start.lat * RAD, shrink = EARTH_M * Math.cos(lat0);
  var count = Math.floor((length - from) / size), out = [];
  var time = start.time, x = 0, y = 0;
  var fields = [[0, "INT16"], [4, "FLOAT32"], [8, "FLOAT32"]].concat(high ? [[15, "INT16"]] : []);
  for (var done = 0; done < count; done += 3000) {
    files.rows("route", from + done * size, size, Math.min(3000, count - done), fields).forEach(r => {
      time += r[0]; x += r[1]; y += r[2];
      var lat = (y / EARTH_M + lat0) / RAD, lon = (x / shrink + lon0) / RAD;
      if (lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180) out.push(high ? [time, lat, lon, r[3]] : [time, lat, lon]);
    });
    yield sleep(100); // A long route is more than one piece of work.
  }
  return out;
}

// ---- copying what is new ----

let syncing = false;

function* sync(since) {
  try {
    var from = Math.floor(since), to = Math.floor(device.now() / 1000) + 60;
    yield copyMinutes(from, to);
    yield copySleep(from, to);
    yield copyWorkouts(from, to);
    var charge = yield battery();
    if (charge !== null) watch.battery(charge);
    watch.synced();
  } catch (e) {
    device.log("sync: " + reason(e));
    watch.syncFailed("The sync didn't finish. Keep the band near the phone and try again.");
  }
  syncing = false;
}

function onSync(since) {
  if (syncing || !ready) return;
  syncing = true;
  start(sync(since));
}
