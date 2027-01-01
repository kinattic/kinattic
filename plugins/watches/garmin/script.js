// How Garmin watches and bike computers talk, ported to JavaScript from Gadgetbridge (AGPL-3.0-or-later).
// Three layers: packets carry streams (several of them on newer watches), one stream carries messages framed by
// zeros, and some messages carry protocol buffers. Files come as they are; the app reads what is in them.

// ---- numbers and bytes ----

const EPOCH = 631065600; // Garmin counts seconds from the last day of 1989.

function u16(v) { return [v & 255, (v >> 8) & 255]; }
function u32(v) { return [v & 255, (v >> 8) & 255, (v >> 16) & 255, (v >> 24) & 255]; }
function text(s) { let b = bytes.text(s).slice(0, 255); return [b.length].concat(b); }

// Reads values one after the other, least significant byte first.
function reader(b) {
  let at = 0;
  let r = {
    left: () => b.length - at,
    bytes: n => {
      if (n < 0 || b.length - at < n) throw problem("message too short");
      at += n;
      return b.slice(at - n, at);
    },
    number: n => r.bytes(n).reduceRight((v, x) => v * 256 + x, 0),
    u8: () => r.number(1),
    u16: () => r.number(2),
    u32: () => r.number(4),
    text: () => plainText(r.bytes(r.u8()))
  };
  return r;
}

// ---- protocol buffers: [field, value] pairs, a value being a number or bytes ----

function varint(v) {
  let out = [];
  while (v > 127) { out.push(v % 128 + 128); v = Math.floor(v / 128); }
  out.push(v);
  return out;
}
function pbNumber(n, v) { return varint(n * 8).concat(varint(v)); }
function pbFixed(n, v) { return varint(n * 8 + 1).concat(u32(v), u32(0)); }
function pbBytes(n, b) { return varint(n * 8 + 2).concat(varint(b.length), b); }

function pbRead(b) {
  let r = reader(b);
  let long = () => {
    let v = 0;
    for (let k = 1, i = 0; i < 10; i++, k *= 128) { let x = r.u8(); v += (x & 127) * k; if (x < 128) return v; }
    throw problem("number too long");
  };
  let out = [];
  while (r.left() > 0) {
    let key = long(), n = Math.floor(key / 8);
    switch (key % 8) {
      case 0: out.push([n, long()]); break;
      case 1: out.push([n, r.bytes(8)]); break;
      case 2: out.push([n, r.bytes(long())]); break;
      case 5: out.push([n, r.u32()]); break;
      default: throw problem("unknown field");
    }
  }
  return out;
}
function pbAll(m, n) { return m.filter(f => f[0] === n).map(f => f[1]); }
function pbLast(m, n, isNumber) { let l = pbAll(m, n).filter(v => (typeof v === "number") === isNumber); return l.length ? l[l.length - 1] : null; }
function pbNum(m, n) { return pbLast(m, n, true); }
function pbRaw(m, n) { return pbLast(m, n, false); }
function pbMessage(m, n) { let b = pbRaw(m, n); return b === null ? null : pbRead(b); }

// ---- packets and streams ----

const MESSAGES = 1, LIVE_HEART_RATE = 6, LIVE_STEPS = 7;
const FILE_SERVICES = [0x2018, 0x4018, 0x6018, 0xA018, 0xC018, 0xE018]; // Any of them can carry a file.
const REGISTER = 0, CLOSE = 2, CLOSE_ALL = 5; // Answers have the number after the question's.
const CLIENT = [2, 0, 0, 0, 0, 0, 0, 0]; // Tells apps on the same phone apart.

let port = null; // Where packets go.
let services = false; // Several streams, on newer watches.
let wanted = {}; // Streams by service.
let open = {}; // And by the handle the watch gave them.
let closingAll = false;
let send = null; // Of the stream of messages.

function pieces(b, size) { let out = []; for (let at = 0; at < b.length; at += size) out.push(b.slice(at, at + size)); return out; }
function write(b) { device.write(port, b, false); }
function manage(type, service, extra) { write([0, type].concat(CLIENT, u16(service), [extra])); }

function openStream(service, stream, reliable) {
  if (wanted[service]) return false;
  wanted[service] = stream;
  manage(REGISTER, service, reliable ? 2 : 0);
  return true;
}

function closeStream(service) {
  if (!wanted[service]) return;
  delete wanted[service];
  let handle = Object.keys(open).filter(h => open[h].service === service)[0];
  if (handle !== undefined) manage(CLOSE, service, Number(handle));
}

function forget(handle) {
  let was = open[handle];
  delete open[handle];
  if (was && was.link) was.link.stop();
  return was;
}

function closeAll() {
  let streams = Object.keys(wanted).map(s => wanted[s]);
  Object.keys(open).forEach(forget);
  wanted = {};
  streams.forEach(s => s.closed());
}

function managed(r) {
  let type = r.u8();
  if (r.bytes(8)[0] !== CLIENT[0]) return;
  if (type === REGISTER + 1) {
    let service = r.u16(), status = r.u8(), stream = wanted[service];
    if (status !== 0) {
      device.log("service " + service + " refused (" + status + ")");
      delete wanted[service];
      if (stream) stream.closed();
      return;
    }
    let handle = r.u8(), reliable = r.left() > 0 && r.u8() !== 0;
    // Closed again before the watch had answered.
    if (!stream) { manage(CLOSE, service, handle); return; }
    forget(handle);
    let link = reliable ? reliableLink(handle, stream.data) : null;
    open[handle] = { service: service, stream: stream, link: link };
    stream.opened(b => link ? link.send(b) : pieces(b, device.packetSize() - 1).forEach(p => write([handle].concat(p))));
  } else if (type === CLOSE + 1) {
    let service = r.u16(), was = forget(r.u8());
    if (closingAll || !was) return;
    if (wanted[service] === was.stream) delete wanted[service]; // One opened anew meanwhile stays wanted.
    was.stream.closed();
    if (service === MESSAGES && !wanted[MESSAGES]) openStream(MESSAGES, messages, false);
  } else if (type === CLOSE_ALL + 1) {
    closingAll = false;
    closeAll();
    openStream(MESSAGES, messages, false);
  }
}

function received(p) {
  if (!services) { messages.data(p); return; }
  if (p.length === 0) return;
  if (p[0] === 0) { managed(reader(p.slice(1))); return; }
  let linked = p[0] & 0x80 ? open[((p[0] & 0x70) >> 4) | 0x80] : null;
  if (linked && linked.link) linked.link.received(p);
  else if (open[p[0]]) open[p[0]].stream.data(p.slice(1));
}

// A stream on which both sides count their packets and send again what the other did not receive.
function reliableLink(handle, onData) {
  let COUNT = 64, ACK_AFTER = 5, ACK_MS = 250;
  let between = (from, to) => (to - from + COUNT) % COUNT;
  let queue = [], sent = {}, nextOut = 0, confirmed = 0, nextIn = 0, told = 0;
  let most = 32, patience = 1000, stopped = false, ackLater = null, repeat = null;

  let packet = (ack, number, data) => [0x80 | ((handle & 7) << 4) | (ack >> 2), ((ack & 3) << 6) | number].concat(data);
  function confirm() {
    never(ackLater);
    write(packet(nextIn, 0, []));
    told = nextIn;
  }
  function repeatLater() {
    never(repeat);
    repeat = later(patience, () => {
      patience = Math.min(patience * 2, 20000);
      most = Math.max(1, most >> 1);
      for (let i = confirmed; i !== nextOut; i = (i + 1) % COUNT) write(packet(sent[i].ack, i, sent[i].data));
      repeatLater();
    });
  }
  function flush() {
    while (queue.length > 0 && between(confirmed, nextOut) < most) {
      let data = queue.shift(), first = confirmed === nextOut;
      sent[nextOut] = { data: data, ack: nextIn };
      write(packet(nextIn, nextOut, data));
      nextOut = (nextOut + 1) % COUNT;
      if (first) repeatLater();
    }
  }
  return {
    send: b => { queue = queue.concat(pieces(b, device.packetSize() - 2)); flush(); },
    stop: () => { stopped = true; never(ackLater); never(repeat); },
    received: p => {
      if (stopped || p.length < 2) return;
      let ack = ((p[0] & 15) << 2) | (p[1] >> 6);
      // One outside of what is on its way is old.
      if (ack !== confirmed && between(confirmed, ack) <= between(confirmed, nextOut)) {
        while (confirmed !== ack) { delete sent[confirmed]; confirmed = (confirmed + 1) % COUNT; }
        never(repeat);
        if (confirmed !== nextOut) repeatLater();
      }
      if (p.length > 2) {
        if ((p[1] & 63) === nextIn) {
          nextIn = (nextIn + 1) % COUNT;
          never(ackLater);
          if (between(told, nextIn) >= ACK_AFTER) confirm(); else ackLater = later(ACK_MS, confirm);
          onData(p.slice(2));
        } else confirm();
      }
      if (!stopped) flush();
    }
  };
}

// ---- messages ----

const RESPONSE = 5000, DOWNLOAD = 5002, FILE_DATA = 5004, FILTER = 5007, FILE_AVAILABLE = 5009, FIT_DEFINITION = 5011, FIT_DATA = 5012;
const WEATHER = 5014, BATTERY = 5023, DEVICE_INFORMATION = 5024, DEVICE_SETTINGS = 5026, SYSTEM_EVENT = 5030, FILE_TYPES = 5031;
const NOTE_UPDATE = 5033, NOTE_CONTROL = 5034, NOTE_DATA = 5035;
const NOTIFICATIONS = 5036, SYNCHRONIZATION = 5037, PROTOBUF_REQUEST = 5043, PROTOBUF_RESPONSE = 5044, CONFIGURATION = 5050, CURRENT_TIME = 5052, AUTH = 5101;
const SYNC_COMPLETE = 0, PAIR_COMPLETE = 4, SYNC_READY = 8, SETUP_COMPLETE = 14, TIME_UPDATED = 16; // Events the phone reports.
const OK = 0, UNSUPPORTED = 2, ABORT = 2;
// What Garmin's app says it can do, one bit each; a watch keeps to itself what is missing here.
const CAN_DO = [255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 0, 3];

const START_MS = 30000, SILENT_MS = 20000;
let held = []; // Pieces of a message that is still arriving.
let about = null; // What the watch said of itself.
let settled = false;

function say(type, body) {
  if (!send) { device.log("no stream for message " + type); return; }
  let m = u16(body.length + 6).concat(u16(type), body);
  send(bytes.cobs(m.concat(u16(bytes.crc16("arc", m)))));
}
function answer(type, status, more) { say(RESPONSE, u16(type).concat([status], more || [])); }
function event(type) { say(SYSTEM_EVENT, [type, 0]); }

const messages = {
  opened: to => { send = to; },
  closed: () => { send = null; },
  data: p => {
    let from = 0;
    for (let zero = p.indexOf(0); zero >= 0; zero = p.indexOf(0, from)) {
      let block = held.concat(p.slice(from, zero));
      held = [];
      from = zero + 1;
      if (block.length > 0) framed(bytes.uncobs(block));
    }
    held = held.concat(p.slice(from));
    if (held.length > 60000) held = [];
  }
};

function framed(b) {
  if (b.length < 6) return;
  let end = b.length - 2, size = b[0] + b[1] * 256;
  if (size !== b.length || bytes.crc16("arc", b.slice(0, end)) !== b[end] + b[end + 1] * 256) { device.log("damaged message of " + b.length + " bytes"); return; }
  let code = b[2] + b[3] * 256, type = code & 0x8000 ? (code & 255) + 5000 : code;
  try { message(type, reader(b.slice(4, end))); } catch (e) { device.log("message " + type + ": " + reason(e)); }
}

function message(type, r) {
  switch (type) {
    case RESPONSE: response(r.u16(), r); break;
    case FILE_DATA: fileData(r); break;
    case DEVICE_INFORMATION: introduce(r); break;
    case CONFIGURATION:
      answer(type, OK);
      say(CONFIGURATION, [CAN_DO.length].concat(CAN_DO));
      settle();
      break;
    case AUTH: { let kind = r.u8(), flags = r.bytes(4); answer(type, OK, [0, kind].concat(flags)); break; }
    case CURRENT_TIME: tellTime(r.bytes(4)); break;
    // The watch wants the phone's notifications (1) or not (0); KinAttic says yes, and sends those the person chose.
    case NOTIFICATIONS: { subscribed = r.u8() === 1; answer(type, OK, [0, subscribed ? 1 : 0, r.left() > 0 ? r.u8() : 0]); break; }
    case NOTE_CONTROL: noteControl(r); break;
    case SYNCHRONIZATION: {
      r.u8();
      let bits = r.bytes(Math.min(r.u8(), 8));
      answer(type, OK);
      // Workouts, activities, their summaries, sleep.
      if ([3, 5, 21, 26].some(n => (bits[n >> 3] >> (n & 7)) & 1)) say(FILTER, [3]);
      break;
    }
    case PROTOBUF_REQUEST: case PROTOBUF_RESPONSE: protobuf(type, r); break;
    case BATTERY: case SYSTEM_EVENT: case FILE_AVAILABLE: case FIT_DEFINITION: case FIT_DATA: case WEATHER: answer(type, OK); break;
    default: device.log("the watch says " + type + ", " + r.left() + " bytes"); answer(type, UNSUPPORTED);
  }
}

function response(type, r) {
  let status = r.left() > 0 ? r.u8() : OK;
  if (type === DOWNLOAD) {
    if (!transfer) return;
    let why = r.left() > 0 ? r.u8() : 0;
    if (status !== OK || why !== 0) { transfer.failed = "download refused (" + status + ", " + why + ")"; tell("file", true); return; }
    transfer.size = r.u32();
    if (transfer.at >= transfer.size) tell("file", true);
  } else if (type === FILTER) { if (status === OK) watch.news(); }
  else if (type === NOTE_DATA) noteSent(status, r.left() > 0 ? r.u8() : 0);
  else if (type === PROTOBUF_REQUEST || type === PROTOBUF_RESPONSE) protobufKept(status, r);
  else if (status !== OK) device.log("the watch refused " + type + " (" + status + ")");
}

// ---- the phone's notifications (NotificationsHandler in Gadgetbridge), as Apple's ANCS does it ----
// The phone says a notification is new, changed or gone; the watch then asks for the texts it shows, and gets them
// in pieces of 300 bytes with a running checksum.

const NOTE_ADD = 0, NOTE_MODIFY = 1, NOTE_REMOVE = 2;
const NOTE_FLAGS = 2 | 16; // In the foreground, with a button to dismiss it.
const CATEGORIES = { call: 1, missedCall: 2, event: 5, email: 6, message: 12, other: 0 };
let subscribed = false;
let notes = []; // The newest 64, oldest first.
let upload = null; // { data, at, crc } of what the watch asked for.

function noteCount(category) { return notes.filter(n => CATEGORIES[n.kind] === category).length; }

function noteUpdate(kind, n) {
  let category = CATEGORIES[n.kind] || 0;
  say(NOTE_UPDATE, [kind, NOTE_FLAGS, category, noteCount(category)].concat(u32(n.id), [0]));
}

function onNotification(n) {
  if (!settled || !subscribed) return;
  let known = notes.some(o => o.id === n.id);
  notes = notes.filter(o => o.id !== n.id).concat([n]);
  if (notes.length > 64) notes.shift();
  noteUpdate(known ? NOTE_MODIFY : NOTE_ADD, n);
}

function onNotificationGone(id) {
  let n = notes.filter(o => o.id === id)[0];
  if (!n) return;
  notes = notes.filter(o => o.id !== id);
  if (settled && subscribed) noteUpdate(NOTE_REMOVE, n);
}

// When a notification was posted, in the phone's time: 20270101T093000.
function noteDate(s) {
  let d = new Date((s + device.clock(s).offset) * 1000), two = v => (v < 10 ? "0" : "") + v;
  return d.getUTCFullYear() + two(d.getUTCMonth() + 1) + two(d.getUTCDate()) + "T" + two(d.getUTCHours()) + two(d.getUTCMinutes()) + two(d.getUTCSeconds());
}

function cut(t, most) { return most > 0 && t.length > most ? t.slice(0, most) : t; }

function noteControl(r) {
  let command = r.u8();
  answer(NOTE_CONTROL, OK, [0, 0]);
  if (command === 0) {
    // Which texts of notification id, each with the longest it shows.
    let id = r.u32(), n = notes.filter(o => o.id === id)[0], out = [0].concat(u32(id)), size = null;
    if (!n) return;
    while (r.left() > 0) {
      let code = r.u8(), most = 0;
      if (code >= 1 && code <= 3) most = r.u16();
      else if (code === 127) { most = r.u16(); r.u8(); }
      let value = code === 0 ? n.app : code === 1 ? n.title || n.appName : code === 3 ? n.text : code === 4 ? String(n.text.length) : code === 5 ? noteDate(n.time) : "";
      let b = bytes.text(cut(value, most));
      if (code === 4) size = [code].concat(u16(b.length), b); else out = out.concat([code], u16(b.length), b);
    }
    startUpload(size ? out.concat(size) : out);
  } else if (command === 1) {
    // The name of an app, by its package.
    let name = [];
    for (let c = r.u8(); c !== 0; c = r.u8()) name.push(c);
    let app = plainText(name), same = notes.filter(o => o.app === app), label = same.length ? same[same.length - 1].appName : app;
    let out = [1].concat(bytes.text(app), [0]);
    while (r.left() > 0) { let code = r.u8(); if (code !== 0) return; let b = bytes.text(label || app); out = out.concat([0], u16(b.length), b); }
    startUpload(out);
  }
  // 2 and 128 are the person's answer on the wrist, which KinAttic can't pass on yet.
}

function startUpload(data) { upload = { data: data, at: 0, crc: 0 }; nextPiece(); }

function nextPiece() {
  let u = upload, piece = u.data.slice(u.at, u.at + 300);
  u.crc = bytes.crc16("arc", piece, u.crc);
  say(NOTE_DATA, u16(u.data.length).concat(u16(u.crc), u16(u.at), piece));
  u.at += piece.length;
}

function noteSent(status, transfer) {
  if (!upload) return;
  if (status !== OK || transfer !== 0) { device.log("the watch refused a notification (" + status + ", " + transfer + ")"); upload = null; return; }
  if (upload.at >= upload.data.length) upload = null; else nextPiece();
}

function introduce(r) {
  let protocol = r.u16(), product = r.u16();
  r.u32();
  let software = r.u16();
  r.u16();
  let name = r.text();
  r.text();
  let model = r.left() > 0 ? r.text() : name;
  let minor = software % 100;
  about = { model: model, software: Math.floor(software / 100) + "." + (minor < 10 ? "0" : "") + minor };
  device.log(model + ", product " + product + ", software " + about.software + ", protocol " + protocol);
  let phone = device.phone();
  answer(DEVICE_INFORMATION, OK, u16(150).concat(u16(-1), u32(-1), u16(7791), u16(-1), text(phone.model), text(phone.maker), text(phone.model), [Math.floor(protocol / 100) === 1 ? 1 : 0]));
}

// What a watch waits for before it counts the phone as connected.
function settle() {
  if (settled || !about) return;
  settled = true;
  say(FILE_TYPES, []);
  // Copy files when there are new ones; no weather, as nobody here knows it.
  say(DEVICE_SETTINGS, [3, 6, 1, 1, 7, 1, 0, 8, 1, 0]);
  event(TIME_UPDATED);
  event(SYNC_READY);
  askBattery();
  if (device.recall("met") !== "1") {
    event(PAIR_COMPLETE); event(SYNC_COMPLETE); event(SETUP_COMPLETE);
    device.remember("met", "1");
  }
  watch.ready(about);
}

function tellTime(reference) {
  let now = Math.floor(device.now() / 1000), clock = device.clock(now);
  let next = clock.changes, after = next === null ? null : device.clock(next).changes;
  let garmin = s => u32(s === null ? 0 : s - EPOCH);
  answer(CURRENT_TIME, OK, reference.concat(garmin(now), u32(clock.offset), garmin(after), garmin(next)));
}

// ---- protocol buffers in messages, cut into chunks ----

const CHUNK = 375, DEVICE_STATUS = 8, FILE_SYNC = 43, KNOWN = [DEVICE_STATUS, FILE_SYNC, 12, 42];
let requests = 0;
let leaving = {};
let arriving = {};

function askBattery() { sendProtobuf(pbBytes(DEVICE_STATUS, pbBytes(2, []))); }

function sendProtobuf(b) {
  requests = (requests + 1) % 65536;
  if (b.length > CHUNK) leaving[requests] = b;
  protobufPiece(requests, b, 0);
}
function protobufPiece(id, b, from) {
  let piece = b.slice(from, from + CHUNK);
  say(PROTOBUF_REQUEST, u16(id).concat(u32(from), u32(b.length), u32(piece.length), piece));
}
function protobufKept(status, r) {
  if (r.left() < 8) return;
  let id = r.u16(), from = r.u32() + CHUNK, kept = r.u8() === 0, code = r.u8(), b = leaving[id];
  if (!b) return;
  if (status !== OK || !kept || code !== 0 || from >= b.length) delete leaving[id]; else protobufPiece(id, b, from);
}

function protobuf(type, r) {
  let id = r.u16(), offset = r.u32(), total = r.u32(), piece = r.bytes(r.u32());
  let took = known => answer(type, OK, u16(id).concat(u32(offset), known ? [0, 0] : [1, 100]));
  let whole = piece;
  if (offset !== 0 || piece.length !== total) {
    if (offset === 0) arriving[id] = [];
    // Out of order, too long, or for something that began before we listened.
    if (!arriving[id] || arriving[id].length !== offset || offset + piece.length > 65000) { delete arriving[id]; took(false); return; }
    arriving[id] = arriving[id].concat(piece);
    if (arriving[id].length < total) { took(true); return; }
    whole = arriving[id];
    delete arriving[id];
  }
  let smart = pbRead(whole), known = smart.some(f => KNOWN.indexOf(f[0]) >= 0);
  took(known);
  let status = pbMessage(smart, DEVICE_STATUS);
  if (status) {
    let battery = pbMessage(status, 3), percent = battery && pbNum(battery, 2);
    if (percent !== null) watch.battery(percent);
    if (pbAll(status, 1).length) askBattery();
  }
  let files = pbMessage(smart, FILE_SYNC);
  if (files) {
    let list = pbMessage(files, 10), handle = pbMessage(files, 2);
    if (list) tell("list", list);
    if (handle) tell("handle", { failed: pbNum(handle, 1) || 0, handle: pbNum(handle, 3) || 0 });
    if (pbAll(files, 12).length) watch.news();
  }
}

// ---- files, the usual way ----

const WORKOUT = 4;
const TYPES = [WORKOUT, 15, 28, 32, 44, 49, 68]; // Workouts, the values of the day (three kinds), metrics, sleep, heart rate variability.
const TYPE_NAMES = { ACTIVITY: 4, MONITOR_A: 15, MONITOR_DAILY: 28, MONITOR: 32, METRICS: 44, SLEEP: 49, HRV_STATUS: 68 };
let transfer = null;

function fileData(r) {
  r.u8();
  let crc = r.u16(), offset = r.u32(), chunk = r.bytes(r.left()), t = transfer;
  let reply = (status, at) => answer(FILE_DATA, OK, [status].concat(u32(at)));
  if (!t || t.size === null) { reply(ABORT, offset); return; }
  // Said before: the watch missed that we have it.
  if (offset + chunk.length <= t.at) { reply(0, t.at); return; }
  let sum = bytes.crc16("arc", chunk, t.crc);
  if (offset !== t.at || t.at + chunk.length > t.size || sum !== crc) {
    reply(ABORT, t.at);
    t.failed = "piece of a file damaged at " + offset;
    tell("file", true);
    return;
  }
  t.at = files.add("file", chunk);
  t.crc = sum;
  reply(0, t.at);
  if (t.at >= t.size) tell("file", true);
}

// Waits as long as something still arrives.
function* patiently(what, size) {
  for (var before = -1; ; before = size()) {
    var got = yield until(what, SILENT_MS);
    if (got !== null) return got;
    if (size() === before) throw problem("nothing more arrives");
  }
}

function* download(index) {
  var t = transfer = { size: null, at: 0, crc: 0, failed: null };
  files.begin("file");
  say(DOWNLOAD, u16(index).concat(u32(0), [1], u16(0), u32(0)));
  try { yield patiently("file", () => t.at); } finally { transfer = null; }
  if (t.failed) throw problem(t.failed);
}

// The files worth keeping. Asking for them also makes the watch write down what it measured last.
function* listFiles() {
  yield download(0);
  var out = [], others = {};
  files.rows("file", 0, 16, 2000, [[0, "UINT16"], [2, "UINT8"], [3, "UINT8"], [4, "UINT16"], [8, "UINT32"], [12, "UINT32"]]).forEach(f => {
    var index = f[0], type = f[2], size = f[4], time = f[5];
    if (f[1] === 128 && TYPES.indexOf(type) >= 0 && index !== 0) out.push({ key: [type, index, f[3], time, size].join("/"), type: type, size: size, time: time ? time + EPOCH : 0, index: index });
    else { var kind = f[1] + "/" + type; others[kind] = (others[kind] || 0) + 1; }
  });
  device.log(out.length + " files, others: " + JSON.stringify(others));
  return out;
}

// ---- files, as the newest watches want it ----

const SYNCED = pbFixed(1, 42405).concat(pbFixed(2, 42405));

function* listNewer() {
  var from = device.recall("nextPage"), out = [], names = {};
  var next = from, cursor = null;
  for (var pages = 0; pages < 50; pages++) {
    var place = cursor !== null ? pbNumber(1, cursor) : from ? pbNumber(2, Number(from)) : [];
    // Leaves out what another app has marked as copied, months of it.
    sendProtobuf(pbBytes(FILE_SYNC, pbBytes(9, place.concat(pbBytes(4, SYNCED), pbBytes(5, SYNCED)))));
    var list = yield until("list", SILENT_MS);
    if (list === null) throw problem("no list of files");
    pbAll(list, 4).forEach(raw => {
      var f = pbRead(raw), id = pbMessage(f, 1), kind = pbMessage(f, 2), code = kind && pbNum(kind, 3);
      if (!id || code === null) return;
      // Only the first file of a kind says what the kind is called.
      var name = pbRaw(kind, 2);
      if (name) names[code] = plainText(name).replace("FIT_TYPE_", "");
      var type = names[code] === undefined ? 0 : TYPE_NAMES[names[code]] || Number(names[code]), size = pbNum(f, 3) || 0;
      if (TYPES.indexOf(type) >= 0) out.push({ key: "n/" + pbAll(id, 1).concat(pbAll(id, 2)).map(v => typeof v === "number" ? v : bytes.hex(v)).join("/") + "/" + size, type: type, size: size, time: 0, raw: raw });
    });
    if (pbNum(list, 3) !== null) next = String(pbNum(list, 3));
    cursor = pbNum(list, 2);
    if (cursor === null) break;
  }
  device.log(out.length + " files on the newer list, kinds: " + JSON.stringify(names));
  return { files: out, next: next };
}

function* readNewer(file) {
  sendProtobuf(pbBytes(FILE_SYNC, pbBytes(1, pbBytes(1, file.raw).concat(pbNumber(2, 24), pbNumber(3, 0), pbNumber(4, 0), pbNumber(5, 15)))));
  var a = yield until("handle", SILENT_MS);
  if (a === null || a.failed) throw problem(a === null ? "no answer about a file" : "file refused (" + a.failed + ")");
  files.begin("file");
  var begun = false;
  var stream = {
    opened: to => to([0, 0].concat(u16(a.handle), [0, 0])),
    data: b => { if (begun) files.add("file", b); begun = true; },
    closed: () => tell("file", true)
  };
  var service = FILE_SERVICES.filter(s => openStream(s, stream, true))[0];
  if (!service) throw problem("no way to copy a file");
  try { yield patiently("file", () => files.size("file")); } finally { closeStream(service); }
  if (!files.inflate("file")) throw problem("compressed file is damaged");
}

// ---- copying what is new ----

const GIVE_UP = 3, FIRST_DAYS = 30;
let syncing = false;

// Answers how many did not come over. Workouts first, then the newest days.
function* copy(list) {
  var total = list.reduce((s, f) => s + f.size + 1000, 0);
  var sofar = 0, failed = 0, good = 0;
  list.sort((a, b) => (a.type !== WORKOUT) - (b.type !== WORKOUT) || b.time - a.time);
  for (var f of list) {
    var done = yield attempt(f.raw ? readNewer(f) : download(f.index));
    if (done === null) failed++; else { good++; watch.fit("file", f.key); }
    sofar += f.size + 1000;
    watch.progress(sofar / total);
    // Not a single one: this is not the way.
    if (good === 0 && failed >= GIVE_UP) return list.length;
  }
  return failed;
}

// Nothing is deleted or marked on the watch, so Garmin's own app still finds everything.
function* copyNew(since) {
  // Also with the newer way: being asked makes the watch write its last minutes into files.
  var listed = yield attempt(listFiles());
  if (!settings.newer && listed && listed.length) {
    var list = listed.filter(f => (!f.time || f.time >= since) && !watch.isCopied(f.key));
    var failed = yield copy(list);
    if (failed < list.length || !list.length) return;
    if (!services) throw problem("none of the files could be copied");
  }
  if (!services) { if (!listed) throw problem("no list of files"); return; }
  var newer = yield attempt(listNewer());
  // A watch that knows only the usual way and is empty has answered already.
  if (!newer) { if (!listed || settings.newer) throw problem("no list of files"); return; }
  var failed = yield copy(newer.files.filter(f => !watch.isCopied(f.key)));
  if (failed === 0 && newer.next !== null) device.remember("nextPage", newer.next);
}

function* sync(since) {
  try {
    yield copyNew(since);
    event(SYNC_COMPLETE);
    watch.synced();
  } catch (e) {
    device.log("sync: " + reason(e));
    watch.syncFailed("The sync didn't finish. Keep the watch near the phone and try again.");
  }
  syncing = false;
}

// ---- what the app calls ----

function onPair() { device.bond(); }
function onBonded() { device.paired(); }

function onConnect() {
  let newer = [0, 1, 2, 3, 4].filter(n => device.has("in" + n) && device.has("out" + n));
  let older = ["1", "0"].filter(n => device.has("plainIn" + n) && device.has("plainOut" + n));
  if (!newer.length && !older.length) { device.fail("This device doesn't speak the Garmin protocol."); return; }
  services = newer.length > 0;
  subscribed = false; notes = []; upload = null;
  port = services ? "out" + newer[0] : "plainOut" + older[0];
  device.subscribe(services ? "in" + newer[0] : "plainIn" + older[0]);
  if (services) {
    // Whatever an earlier connection left open.
    closingAll = true;
    manage(CLOSE_ALL, 0, 0);
  } else send = b => pieces(b, device.packetSize()).forEach(write);
  later(START_MS, () => { if (!settled) device.reconnect("The watch doesn't answer. Check that it is on, near the phone, and not connected to Garmin's app."); });
}

function onNotify(from, p) {
  try { received(p); } catch (e) { device.log("not understood: " + reason(e)); }
}

function live(service, on, read) {
  if (on) openStream(service, { opened: () => {}, closed: () => {}, data: read }, false); else closeStream(service);
}

function onWanted(list) {
  if (!services || !settled) return;
  live(LIVE_HEART_RATE, list.indexOf("HEART_RATE") >= 0, b => { if (b[1] > 0 && b[1] < 255) device.sensor("HEART_RATE", b[1]); });
  live(LIVE_STEPS, list.indexOf("STEPS") >= 0, b => device.sensor("STEPS", reader(b).u32()));
}

function onSync(since) {
  if (syncing || !settled) return;
  syncing = true;
  // A file that did not come over earlier is asked for again; one that did is known by its key.
  start(sync(Math.min(since, device.now() / 1000 - FIRST_DAYS * 86400)));
}
