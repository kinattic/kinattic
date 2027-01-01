// The training screen: what the workout on the phone shows, and a button for each of its actions.
// Protocol: see ../README.md. Everything it shows comes from the phone, already in the person's language.
import { createWidget, widget, prop, align, text_style } from '@zos/ui'
import { createConnect, disConnect, send, connectStatus, addListener } from '@zos/ble'
import { setPageBrightTime, resetPageBrightTime, pauseDropWristScreenOff, resetDropWristScreenOff } from '@zos/display'
import { getText } from '@zos/i18n'
import { Vibrator } from '@zos/sensor'

const APP_ID = 9100001
const DEVICE_PORT = 20
const SHAKE = 1, CLOSE = 2, DATA = 4
const MAX_BUTTONS = 12

const W = 480
const WHITE = 0xffffff, GREY = 0x9aa0a6, DIM = 0x2a2d33, BLUE = 0x3b82f6, BLUE_PRESSED = 0x1d4ed8, AMBER = 0xfbbf24

// ---- bytes ----

function utf8(text) {
  const out = []
  for (let i = 0; i < text.length; i++) {
    let c = text.charCodeAt(i)
    if (c >= 0xd800 && c < 0xdc00 && i + 1 < text.length) c = 0x10000 + ((c - 0xd800) << 10) + (text.charCodeAt(++i) - 0xdc00)
    if (c < 0x80) out.push(c)
    else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63))
    else if (c < 0x10000) out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63))
    else out.push(0xf0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63))
  }
  return out
}

function text(b, from) {
  let s = ''
  for (let i = from; i < b.length; ) {
    let c = b[i++]
    if (c >= 0xf0) c = ((c & 7) << 18) | ((b[i++] & 63) << 12) | ((b[i++] & 63) << 6) | (b[i++] & 63)
    else if (c >= 0xe0) c = ((c & 15) << 12) | ((b[i++] & 63) << 6) | (b[i++] & 63)
    else if (c >= 0xc0) c = ((c & 31) << 6) | (b[i++] & 63)
    if (c >= 0x10000) { c -= 0x10000; s += String.fromCharCode(0xd800 + (c >> 10), 0xdc00 + (c & 1023)) }
    else s += String.fromCharCode(c)
  }
  return s
}

function le(b, at, n) { let v = 0; for (let i = n - 1; i >= 0; i--) v = v * 256 + b[at + i]; return v }

// ---- the link to the phone ----

let sidePort = 0
let shakeTimer = null

function frame(type, payload) {
  const head = [1, 1, type & 255, type >> 8, DEVICE_PORT & 255, DEVICE_PORT >> 8, sidePort & 255, sidePort >> 8,
    APP_ID & 255, (APP_ID >> 8) & 255, (APP_ID >> 16) & 255, (APP_ID >>> 24) & 255, 0, 0, 0, 0]
  const all = head.concat(payload)
  const buf = new Uint8Array(all.length)
  for (let i = 0; i < all.length; i++) buf[i] = all[i]
  try { send(buf.buffer, buf.length) } catch (e) { console.log('send failed: ' + e) }
}

function tell(message) { if (sidePort !== 0) frame(DATA, utf8(JSON.stringify(message))) }

function shake() {
  if (sidePort !== 0) return
  if (connectStatus()) frame(SHAKE, [APP_ID & 255])
  shakeTimer = setTimeout(shake, 3000)
}

// ---- the screen ----

const ui = {}
let shown = null, shownAt = 0, ticker = null, vibrator = null

function label(x, y, w, h, size, color) {
  return createWidget(widget.TEXT, { x, y, w, h, text: '', text_size: size, color, align_h: align.CENTER_H, align_v: align.CENTER_V, text_style: text_style.ELLIPSIS })
}

function clock(s) {
  s = Math.max(0, Math.floor(s))
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60
  const mm = (h > 0 && m < 10 ? '0' : '') + m, ss = (sec < 10 ? '0' : '') + sec
  return (h > 0 ? h + ':' : '') + mm + ':' + ss
}

function build() {
  createWidget(widget.FILL_RECT, { x: 0, y: 0, w: W, h: W, color: 0x000000 })
  ui.ring = createWidget(widget.ARC, { x: 6, y: 6, w: W - 12, h: W - 12, start_angle: -90, end_angle: 270, color: DIM, line_width: 10 })
  ui.part = createWidget(widget.ARC, { x: 6, y: 6, w: W - 12, h: W - 12, start_angle: -90, end_angle: -90, color: BLUE, line_width: 10 })
  ui.title = label(90, 34, 300, 34, 24, GREY)
  ui.time = label(90, 66, 300, 40, 32, WHITE)
  ui.main = label(40, 106, 400, 100, 86, WHITE)
  ui.mainLabel = label(60, 204, 360, 30, 22, GREY)
  ui.small = [0, 1].map((i) => ({ value: label(70 + i * 175, 238, 165, 44, 34, WHITE), label: label(70 + i * 175, 280, 165, 26, 18, GREY) }))
  ui.step = label(50, 312, 380, 38, 28, BLUE)
  ui.next = label(70, 350, 340, 30, 20, GREY)
  ui.status = label(70, 384, 340, 34, 24, AMBER)
  ui.more = label(130, 420, 220, 26, 18, GREY)
  ui.buttons = []
  for (let i = 0; i < MAX_BUTTONS; i++) {
    const b = createWidget(widget.BUTTON, {
      x: 70, y: W + 10 + i * 92, w: W - 140, h: 80, radius: 40, normal_color: BLUE, press_color: BLUE_PRESSED,
      text: '', text_size: 28, color: WHITE, click_func: () => tap(i),
    })
    b.setProperty(prop.VISIBLE, false)
    ui.buttons.push(b)
  }
  // Room under the last button, so that it can be scrolled to the middle.
  ui.end = createWidget(widget.FILL_RECT, { x: 0, y: W, w: W, h: 1, color: 0x000000 })
}

function set(w, t) { w.setProperty(prop.TEXT, t == null ? '' : String(t)) }

function tap(i) {
  const a = shown && shown.a && shown.a[i]
  if (!a) return
  try { if (!vibrator) vibrator = new Vibrator(); vibrator.start() } catch (e) {}
  tell({ m: 'act', id: a[0] })
}

function draw() {
  const w = shown
  if (sidePort === 0 || !w) {
    ;[ui.title, ui.time, ui.main, ui.mainLabel, ui.step, ui.next, ui.more].forEach((x) => set(x, ''))
    ui.small.forEach((s) => { set(s.value, ''); set(s.label, '') })
    ui.part.setProperty(prop.MORE, { end_angle: -90 })
    set(ui.status, getText(sidePort === 0 ? 'waiting' : 'idle'))
    ui.buttons.forEach((b) => b.setProperty(prop.VISIBLE, false))
    return
  }
  set(ui.title, w.t)
  tick()
  const v = w.v || []
  const main = v[0]
  set(ui.main, main ? main[1] : '')
  set(ui.mainLabel, main ? [main[0], main[2]].filter((x) => x).join(' · ') + (main[3] ? ' → ' + main[3] : '') : '')
  ui.small.forEach((s, i) => {
    const x = v[i + 1]
    set(s.value, x ? x[1] + (x[2] ? ' ' + x[2] : '') : '')
    set(s.label, x ? x[0] : '')
  })
  const st = w.st
  set(ui.next, st && st.n ? st.n : '')
  ui.part.setProperty(prop.MORE, { end_angle: -90 + 360 * Math.max(0, Math.min(1, st && st.f != null ? st.f : 0)) })
  set(ui.status, w.p ? getText('paused') : '')
  const actions = w.a || []
  set(ui.more, actions.length ? getText('more') : '')
  ui.buttons.forEach((b, i) => {
    const a = actions[i]
    if (a) set(b, a[1])
    b.setProperty(prop.VISIBLE, !!a)
  })
  ui.end.setProperty(prop.MORE, { y: W + 10 + actions.length * 92 + 140 })
}

// The clock and the countdown go on between messages.
function tick() {
  const w = shown
  if (!w || sidePort === 0) return
  const gone = w.p ? 0 : (Date.now() - shownAt) / 1000
  set(ui.time, clock(w.s + gone))
  const st = w.st
  set(ui.step, st ? st.l + (st.r != null ? ' · ' + clock(st.r - gone) : '') : '')
}

function heard(b) {
  if (b.length < 16 || b[0] !== 1 || le(b, 8, 4) !== APP_ID) return
  const type = le(b, 2, 2)
  if (type === SHAKE) {
    sidePort = le(b, 6, 2) || 1
    if (shakeTimer) { clearTimeout(shakeTimer); shakeTimer = null }
    tell({ m: 'hello' })
  } else if (type === CLOSE) {
    sidePort = 0
    shown = null
    draw()
    shake()
  } else if (type === DATA) {
    let m = null
    try { m = JSON.parse(text(b, 16)) } catch (e) { return }
    if (m && m.m === 'workout') {
      shown = m.w || null
      shownAt = Date.now()
      draw()
    }
  }
}

Page({
  onInit() {
    setPageBrightTime({ brightTime: 600000 })
    try { pauseDropWristScreenOff({ duration: 600000 }) } catch (e) {}
  },

  build() {
    build()
    draw()
    createConnect((index, data, size) => {
      const all = new Uint8Array(data)
      const n = typeof size === 'number' && size < all.length ? size : all.length
      const b = []
      for (let i = 0; i < n; i++) b.push(all[i])
      heard(b)
    })
    addListener((up) => {
      if (up) shake()
      else { sidePort = 0; shown = null; draw() }
    })
    shake()
    ticker = setInterval(tick, 1000)
  },

  onDestroy() {
    if (ticker) clearInterval(ticker)
    if (shakeTimer) clearTimeout(shakeTimer)
    if (sidePort !== 0) frame(CLOSE, [APP_ID & 255])
    try { disConnect() } catch (e) {}
    try { resetDropWristScreenOff() } catch (e) {}
    resetPageBrightTime()
  },
})
