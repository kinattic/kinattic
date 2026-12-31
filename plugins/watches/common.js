// The engine keeps a const of a loop at its first value, so functions use let. It loses a let inside of a block of a
// generator while that waits, so generators use var, and it takes what follows a comma after yield as part of it, so a
// yield is the last thing of a statement.

// Work that waits for the watch is a generator. It yields what it waits for and goes on with the answer, or with
// null when none came in time; it can also yield another generator, and goes on with what that returns. (Not with
// yield*, through which the engine cannot pass errors on.)
//
// The app has one timer for a script, so these alarms share it.
let alarms = [];
let armed = 0;

function later(ms, run) {
  let alarm = { at: device.now() + ms, run: run };
  alarms.push(alarm);
  arm();
  return alarm;
}

function never(alarm) { alarms = alarms.filter(a => a !== alarm); }

function arm() {
  if (alarms.length === 0) return;
  let next = alarms.reduce((t, a) => Math.min(t, a.at), Infinity);
  // One that rings too early only looks around and is set again.
  if (armed !== 0 && armed <= next) return;
  let ms = Math.max(100, Math.min(60000, next - device.now()));
  armed = device.now() + ms;
  device.timer(ms);
}

function onTimer() {
  armed = 0;
  let now = device.now();
  let due = alarms.filter(a => a.at <= now);
  alarms = alarms.filter(a => a.at > now);
  due.forEach(a => a.run());
  arm();
}

const waits = {};

function until(what, ms) { return { what: what, ms: ms }; }
function sleep(ms) { return { what: "nothing", ms: ms }; }

function start(work) { go([work], undefined, false); }

// Goes on with the last of [work], which are generators that wait for each other, until it waits for the watch.
function go(work, answer, failed) {
  while (true) {
    let last = work[work.length - 1], next = null;
    try { next = failed ? last.throw(answer) : last.next(answer); } catch (e) { next = { done: true, value: e, failed: true }; }
    answer = next.value;
    failed = next.failed === true;
    if (next.done) {
      work.pop();
      if (work.length > 0) continue;
      if (failed) throw answer;
      return;
    }
    if (answer.what === undefined) { work.push(answer); answer = undefined; continue; }
    let wait = { work: work, what: answer.what };
    wait.alarm = later(answer.ms, () => { if (waits[wait.what] === wait) delete waits[wait.what]; go(work, null, false); });
    waits[wait.what] = wait;
    return;
  }
}

function tell(what, answer) {
  let wait = waits[what];
  if (!wait) return false;
  delete waits[what];
  never(wait.alarm);
  go(wait.work, answer, false);
  return true;
}

// What went wrong is thrown as { why: text }.
function problem(why) { return { why: why }; }

function reason(e) { return e && e.why ? e.why : String(e); }

// Does one thing; that it failed goes in the log and is not the end of the rest.
function* attempt(work) {
  try { return yield work; } catch (e) { device.log("not done: " + reason(e)); return null; }
}

function plainText(b) {
  try { return decodeURIComponent(b.map(x => "%" + (x < 16 ? "0" : "") + x.toString(16)).join("")).trim(); }
  catch (e) { return b.map(x => String.fromCharCode(x)).join("").trim(); }
}
