"""Builds the narrated, captioned quick start video from the DocsScreenshots renders.

Usage: python3 tools/make_quick_start_video.py en <out.mp4> [screenshots dir]

The screenshots dir defaults to /tmp/shots, as written by
  ./gradlew :app:testDebugUnitTest --tests 'app.fittrack.app.DocsScreenshots' -Pscreenshots=/tmp/shots
Scenes and their words live in tools/quick_start_scenes.py. Captions are burnt in and also
written next to the video as <out>.srt. The video is published in English only; the Piper
code below is kept for other languages should TEXT gain them again.

Voice, offline: Kokoro v1.0 (voice af_heart, US English) through sherpa-onnx (pip install sherpa-onnx).
  curl -LO https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2
  and unpack into /tmp/tts (or set KOKORO_DIR). Kokoro skips words missing from its lexicon:
  add them to EXTRA_LEXICON.
Also needs Pillow, numpy, soundfile, ffmpeg and the Inter font (/usr/share/fonts/opentype/inter).
"""
import glob, hashlib, json, os, re, subprocess, sys
import numpy as np, soundfile as sf
from PIL import Image, ImageDraw, ImageFont, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from quick_start_scenes import LAYOUT, TEXT, SPOKEN

LANG, OUT = sys.argv[1], sys.argv[2]
SH = (sys.argv[3] if len(sys.argv) > 3 else '/tmp/shots' + ('' if LANG == 'en' else '/' + LANG)).rstrip('/') + '/'
REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCENES = [dict(lay, **txt) for lay, txt in zip(LAYOUT, TEXT[LANG])]
assert len(LAYOUT) == len(TEXT[LANG])

W, H, FPS = 1920, 1080, 30
TABS = 8  # bottom bar tabs in the screenshots (default order, see quick_start_scenes.py)
BG = (10, 10, 13)
F = '/usr/share/fonts/opentype/inter/'
def font(w, s): return ImageFont.truetype(F + f'Inter-{w}.otf', s)
fStep, fTitle, fBody, fBig, fSmall, fCap = font('SemiBold', 30), font('Bold', 64), font('Regular', 34), font('Bold', 92), font('Medium', 28), font('Medium', 38)
ACC = {'home': (90, 110, 255), 'food': (46, 204, 113), 'ride': (110, 90, 255), 'run': (140, 220, 60),
       'train': (255, 70, 130), 'plan': (190, 90, 255), 'hist': (90, 110, 255), 'src': (60, 180, 255)}

def ease(t): t = max(0.0, min(1.0, t)); return t * t * (3 - 2 * t)

_measure = ImageDraw.Draw(Image.new('RGB', (1, 1)))
def wrap(text, f, width):
    out, cur = [], ''
    for w in text.split():
        t = (cur + ' ' + w).strip()
        if _measure.textlength(t, font=f) <= width: cur = t
        else: out.append(cur); cur = w
    out.append(cur); return out

def fade(lay, a):
    """lay with its alpha scaled by a (0..1), uint8 throughout."""
    if a >= 1: return lay
    arr = np.asarray(lay).copy(); arr[..., 3] = (arr[..., 3].astype(np.uint16) * int(a * 255) // 255).astype(np.uint8)
    return Image.fromarray(arr, 'RGBA')

def rounded_mask(size, r):
    m = Image.new('L', size, 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], r, fill=255); return m

# --- static pieces, drawn once ---
SCR_H = 820; SCR_W = round(1200 / 2580 * SCR_H); BZ = 14
PX, PY = 420, 40
SCR_MASK = rounded_mask((SCR_W, SCR_H), 38)
_shots = {}
def shot(n):
    if n not in _shots: _shots[n] = Image.open(SH + n + '.png').convert('RGB').resize((SCR_W, SCR_H), Image.LANCZOS)
    return _shots[n]

PHONE = Image.new('RGBA', (SCR_W + 2 * BZ + 120, SCR_H + 2 * BZ + 120), (0, 0, 0, 0))
_sh = Image.new('RGBA', (PHONE.width // 4, PHONE.height // 4), (0, 0, 0, 0))
ImageDraw.Draw(_sh).rounded_rectangle([15, 17, 15 + (SCR_W + 2 * BZ) // 4, 17 + (SCR_H + 2 * BZ) // 4], 12, fill=(0, 0, 0, 200))
PHONE.alpha_composite(_sh.filter(ImageFilter.GaussianBlur(8)).resize(PHONE.size, Image.BILINEAR))
ImageDraw.Draw(PHONE).rounded_rectangle([60, 60, 60 + SCR_W + 2 * BZ - 1, 60 + SCR_H + 2 * BZ - 1], 50,
                                        fill=(36, 36, 44, 255), outline=(70, 70, 82, 255), width=2)
PHONE_AT = (PX - BZ - 60, PY - BZ - 60)

_ic = Image.open(os.path.join(REPO, 'docs/images/app-icon-preview.png')).convert('RGBA').crop((2, 2, 574, 574))
ICON = Image.new('RGBA', _ic.size, (0, 0, 0, 0)); ICON.paste(_ic, (0, 0), rounded_mask(_ic.size, _ic.size[0] // 2))
ICON_BIG, ICON_SMALL = ICON.resize((220, 220), Image.LANCZOS), ICON.resize((120, 120), Image.LANCZOS)

def glow_bg(acc, cx, cy, r, a):
    """Background with a soft glow, blurred at quarter size."""
    small = Image.new('RGBA', (W // 4, H // 4), BG + (255,))
    g = Image.new('RGBA', small.size, (0, 0, 0, 0))
    ImageDraw.Draw(g).ellipse([(cx - r) / 4, (cy - r) / 4, (cx + r) / 4, (cy + r) / 4], fill=acc + (a,))
    small.alpha_composite(g.filter(ImageFilter.GaussianBlur(r / 8)))
    return small.resize((W, H), Image.BILINEAR)
_bg = {}
def background(key):
    if key not in _bg:
        _bg[key] = glow_bg((90, 110, 255), W // 2, 420, 380, 60) if key == 'title' else glow_bg(ACC[key], PX + 250, H // 2, 420, 55)
    return _bg[key]

# --- per-scene layers, built once and then faded/offset per frame ---
def text_layers(sc, x, maxw):
    """[(layer, y, delay)] for the tag, title and body of a scene."""
    acc = ACC[sc['acc']]; out = []; y = 250
    if sc.get('step'):
        w = int(_measure.textlength(sc['step'].upper(), font=fStep)) + 40
        lay = Image.new('RGBA', (w, 52), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
        d.rounded_rectangle([0, 0, w - 1, 51], 26, fill=acc + (255,)); d.text((20, 9), sc['step'].upper(), font=fStep, fill=(255, 255, 255))
        out.append((lay, x, y, 0.0)); y += 88
    lines = wrap(sc['title'], fTitle, maxw)
    lay = Image.new('RGBA', (maxw, 80 * len(lines)), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
    for i, ln in enumerate(lines): d.text((0, 80 * i), ln, font=fTitle, fill=(255, 255, 255))
    out.append((lay, x, y, 0.08)); y += lay.height + 24
    if 'lines' in sc:
        rows = []
        for i, ln in enumerate(sc['lines']):
            rows.append((i + 1, wrap(ln, fBody, maxw - 60)))
        hgt = sum(48 * len(r[1]) + 22 for r in rows)
        lay = Image.new('RGBA', (maxw, hgt), (0, 0, 0, 0)); d = ImageDraw.Draw(lay); yy = 0
        for n, ls in rows:
            d.ellipse([0, yy + 8, 34, yy + 42], fill=acc); d.text((17, yy + 25), str(n), font=fSmall, fill=(255, 255, 255), anchor='mm')
            for l2 in ls: d.text((56, yy), l2, font=fBody, fill=(200, 200, 210)); yy += 48
            yy += 22
    else:
        ls = wrap(sc['body'], fBody, maxw)
        lay = Image.new('RGBA', (maxw, 50 * len(ls)), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
        for i, ln in enumerate(ls): d.text((0, 50 * i), ln, font=fBody, fill=(200, 200, 210))
    out.append((lay, x, y, 0.16))
    return out

def card_layers(sc):
    big = Image.new('RGBA', (W, 420), (0, 0, 0, 0)); d = ImageDraw.Draw(big)
    big.alpha_composite(ICON_BIG, ((W - 220) // 2, 0))
    d.text((W // 2, 330), sc['title'], font=fBig, fill=(255, 255, 255), anchor='mm')
    sub = Image.new('RGBA', (W, 260), (0, 0, 0, 0)); d = ImageDraw.Draw(sub)
    for i, ln in enumerate(sc['lines']): d.text((W // 2, 28 + 54 * i), ln, font=fBody, fill=(200, 200, 210), anchor='mm')
    if sc.get('foot'): d.text((W // 2, 215), sc['foot'], font=fSmall, fill=(130, 130, 145), anchor='mm')
    return big, sub

def prepare(sc):
    if sc.get('kind') in ('intro', 'outro'): sc['_card'] = card_layers(sc)
    elif sc.get('kind') == 'text': sc['_text'] = text_layers(sc, 360, 1200)
    else: sc['_text'] = text_layers(sc, 980, 820)

def put(img, lay, x, y, a, rise=30, t0=0.0):
    if a <= 0: return
    img.alpha_composite(fade(lay, a), (int(x), int(y + (1 - a) * rise)))

def ripple(img, cx, cy, tt):
    if not 0 < tt < 1.6: return
    d = ImageDraw.Draw(img)
    for k in (0, 0.35):
        p = (tt - k) / 1.0
        if 0 < p < 1:
            r = 18 + 40 * p; d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(255, 255, 255, int(230 * (1 - p))), width=4)
    if tt < 0.5: d.ellipse([cx - 16, cy - 16, cx + 16, cy + 16], fill=(255, 255, 255, int(150 * (1 - tt / 0.5))))

def bar_hint(img, t, dy):
    """Long-press and drag on the bottom bar: a dot that holds, then slides along the bar."""
    cy = PY + dy + SCR_H * (2470 / 2580); x0 = PX + SCR_W * 1.5 / TABS; x1 = PX + SCR_W * 4.5 / TABS
    p = (t - 1.0) % 3.2
    d = ImageDraw.Draw(img)
    if p < 0.8: cx, r = x0, 16 + 10 * min(1, p / 0.8)
    elif p < 2.2: cx, r = x0 + (x1 - x0) * ease((p - 0.8) / 1.4), 26
    else: cx, r = x1, 26 * max(0, 1 - (p - 2.2) / 0.6)
    if t > 1.0 and r > 1:
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255, 120), outline=(255, 255, 255, 230), width=3)
    bx0, bx1 = PX + 8, PX + SCR_W - 8; by0, by1 = cy - 46, cy + 40
    al = int(120 + 100 * abs(np.sin(t * 2.5)))
    d.rounded_rectangle([bx0, by0, bx1, by1], 22, outline=ACC['home'] + (al,), width=4)

def still(sc, t):
    """Nothing in the scene itself moves at t, so its picture can be reused."""
    if t < 2.0 or sc.get('bar'): return False
    return len(sc.get('shots', [])) < 2 or not 0 <= t - sc['cut_at'] <= CUT

def frame(sc, t):
    kind = sc.get('kind')
    if kind in ('intro', 'outro'):
        img = background('title').copy(); big, sub = sc['_card']
        put(img, big, 0, 230, ease(t / 0.4)); put(img, sub, 0, 640, ease((t - 0.1) / 0.4))
        return img
    img = background(sc['acc']).copy()
    if kind == 'text':
        put(img, ICON_SMALL, 360, 120, ease(t / 0.35), rise=0)
    else:
        a = ease(t / 0.35); dy = int((1 - a) * 60)
        shots = sc['shots']
        if len(shots) == 1: scr = shot(shots[0])
        else:
            k = ease((t - sc['cut_at']) / CUT)
            scr = shot(shots[0]) if k <= 0 else shot(shots[1]) if k >= 1 else Image.blend(shot(shots[0]), shot(shots[1]), k)
        lay = PHONE.copy(); lay.paste(scr, (60 + BZ, 60 + BZ), SCR_MASK)
        put(img, lay, PHONE_AT[0], PHONE_AT[1], a, rise=60)
        if 'tab' in sc: ripple(img, PX + SCR_W * (sc['tab'] + 0.5) / TABS, PY + dy + SCR_H * (2470 / 2580), t - 0.9)
        if sc.get('bar'): bar_hint(img, t, dy)
    for lay, x, y, delay in sc['_text']:
        put(img, lay, x, y, ease((t - delay) / 0.35))
    return img

# --- narration ---
CACHE = '/tmp/tts/cache/'
KOKORO = os.environ.get('KOKORO_DIR', '/tmp/tts/kokoro-multi-lang-v1_0').rstrip('/') + '/'
PIPER_DIR = os.environ.get('PIPER_DIR', '/tmp/tts').rstrip('/') + '/'
PIPER_PYTHON = os.environ.get('PIPER_PYTHON', '/tmp/piperenv/bin/python')
# The 'mms' engine (a Colombian MMS voice, ylacombe/mms-spa-finetuned-colombian-monospeaker) also works, but
# sounded rough, so Spanish uses the Mexican Piper voice with Colombian wording.
# (engine, voice, length scale: under 1 speaks faster; the Mexican voice is slow by default)
VOICES = {'en': ('kokoro', 3, 1.0), 'es': ('piper', 'es_MX-claude-high', 0.85), 'de': ('piper', 'de_DE-thorsten-high', 1.0)}
MMS_DIR = os.environ.get('MMS_DIR', '/tmp/tts/mms-co').rstrip('/') + '/'
SR = 24000   # everything is resampled to this
# Words Kokoro's lexicon lacks (it skips unknown words), in its phoneme alphabet.
EXTRA_LEXICON = """apk ˌ A p ˌ i k ˈ A
band's b ˈ æ n d z
puts p ˈ ʊ t s
plugins p l ˈ ʌ ɡ ˌ ɪ n z
results ɹ ə z ˈ ʌ l t s
minutes m ˈ ɪ n ə t s
whatsapp w ˈ ʌ t s ˌ æ p
what's w ˈ ʌ t s
gps ʤ ˌ i p ˌ i ˈ ɛ s
depends d ə p ˈ ɛ n d z
devices d ə v ˈ I s ᵻ z
fittrack f ˈ ɪ t t ɹ ˌ æ k
kinattic k ˈ ɪ n ˌ æ ɾ ɪ k
amazfit ˈ æ m ə z f ˌ ɪ t
gets ɡ ˈ ɛ t s
suggests s ə ɡ ʤ ˈ ɛ s t s
here's h ˈ ɪ ɹ z
that's ð ˈ æ t s
limits l ˈ ɪ m ə t s
openai ˌ O p ᵊ n ˌ A ˈ I
openrouter ˈ O p ᵊ n ɹ ˌ W ɾ ə ɹ
plugin p l ˈ ʌ ɡ ˌ ɪ n
releases ɹ ə l ˈ i s ᵻ z
workouts w ˈ ɜ ɹ k ˌ W t s
tabs t ˈ æ b z
backups b ˈ æ k ˌ ʌ p s
kilometres k ə l ˈ ɑ m ə ɾ ə ɹ z
ftp ˌ ɛ f t ˌ i p ˈ i
api ˌ A p ˌ i ˈ I
tokens t ˈ O k ə n z
requests ɹ ə k w ˈ ɛ s t s
weigh-ins w ˈ A ˌ ɪ n z
weigh-in w ˈ A ˌ ɪ n
long-press l ˈ ɔ ŋ p ɹ ˌ ɛ s
erg ˈ ɜ ɹ ɡ
auto-pause ˈ ɔ ɾ O p ˌ ɔ z
opens ˈ O p ᵊ n z
phone's f ˈ O n z
run's ɹ ˈ ʌ n z
favorites f ˈ A v ɹ ə t s
gadgetbridge ɡ ˈ æ ʤ ə t b ɹ ˌ ɪ ʤ
garmin ɡ ˈ ɑ ɹ m ə n
huawei w ˈ ɑ w ˌ A
maker's m ˈ A k ə ɹ z
makes m ˈ A k s
repeats ɹ ə p ˈ i t s
remembers ɹ ə m ˈ ɛ m b ə ɹ z
routes ɹ ˈ u t s
strap's s t ɹ ˈ æ p s
strava s t ɹ ˈ ɑ v ə
"""

def spoken(text):
    m = SPOKEN.get(LANG, {})
    for k in sorted(m, key=len, reverse=True):
        text = re.sub(r'(?<![\w-])' + re.escape(k) + r'(?![\w-])', m[k], text)
    return text

_kokoro = []
def kokoro(text, sid):
    if not _kokoro:
        import sherpa_onnx
        lex = '/tmp/tts/lexicon-kinattic.txt'
        with open(lex, 'w') as f: f.write(EXTRA_LEXICON + open(KOKORO + 'lexicon-us-en.txt').read())
        cfg = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
            kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(model=KOKORO + 'model.onnx', voices=KOKORO + 'voices.bin',
                tokens=KOKORO + 'tokens.txt', lexicon=lex, data_dir=KOKORO + 'espeak-ng-data', lang='en-us'), num_threads=4))
        _kokoro.append(sherpa_onnx.OfflineTts(cfg))
    a = _kokoro[0].generate(text, sid=sid, speed=1.0)
    return np.array(a.samples, dtype=np.float32), a.sample_rate

PIPER_SCRIPT = r'''
import sys, json, numpy as np, soundfile as sf
from piper_tts import PiperVoice, SynthesisConfig
model, jobs, scale = sys.argv[1], json.load(open(sys.argv[2])), float(sys.argv[3])
v = PiperVoice.load(model, config_path=model + '.json')
for text, path in jobs:
    chunks = list(v.synthesize(text, syn_config=SynthesisConfig(length_scale=scale)))
    sf.write(path, np.concatenate([c.audio_float_array for c in chunks]), chunks[0].sample_rate)
'''

MMS_SCRIPT = r'''
import sys, json, re, unicodedata, numpy as np, onnxruntime as ort, soundfile as sf
d, jobs = sys.argv[1], json.load(open(sys.argv[2]))
vocab = json.load(open(d + 'vocab.json')); s = ort.InferenceSession(d + 'model.onnx')
def ids(text):
    out = [0]
    for c in unicodedata.normalize('NFC', text.lower()):
        if c in vocab: out += [vocab[c], 0]
    return np.array([out], dtype=np.int64)
def trim(w, sr=16000):
    # the model pads every phrase with long silences: keep the voiced part plus 40 ms each side
    level = np.sqrt(np.convolve(w ** 2, np.ones(400) / 400, 'same')); on = np.nonzero(level > 0.01)[0]
    if not len(on): return w[:0]
    return w[max(0, on[0] - 640):on[-1] + 640]
for text, path in jobs:
    parts = [p.strip() for p in re.split(r'[,;:]', text) if p.strip()]
    audio = []
    for p in parts:
        i = ids(p); w = s.run(None, {'input_ids': i, 'attention_mask': np.ones_like(i)})[0][0]
        audio += [trim(w), np.zeros(int(16000 * 0.16), np.float32)]
    sf.write(path, np.concatenate(audio[:-1]), 16000)
'''

def resample(x, sr):
    if sr == SR: return x
    n = int(round(len(x) * SR / sr)); return np.interp(np.linspace(0, len(x) - 1, n), np.arange(len(x)), x).astype(np.float32)

def cache_path(text):
    return CACHE + hashlib.sha1(f'{VOICES[LANG]}|{text}'.encode()).hexdigest() + '.wav'

def synthesize_all(texts):
    """Fills the cache for every sentence (piper runs once, as a batch)."""
    os.makedirs(CACHE, exist_ok=True)
    todo = [(spoken(t), cache_path(spoken(t))) for t in texts if not os.path.exists(cache_path(spoken(t)))]
    if not todo: return
    engine, voice, scale = VOICES[LANG]
    if engine == 'kokoro':
        for text, path in todo:
            x, sr = kokoro(text, voice); assert len(x), f'TTS failed for: {text}'
            sf.write(path, resample(x, sr), SR)
    elif engine == 'mms':
        jobs = '/tmp/tts/mms-jobs.json'; json.dump(todo, open(jobs, 'w'))
        subprocess.run([PIPER_PYTHON, '-c', MMS_SCRIPT, MMS_DIR, jobs], check=True)
        for _, path in todo:
            x, sr = sf.read(path, dtype='float32'); sf.write(path, resample(x, sr), SR)
    else:
        model = glob.glob(f'{PIPER_DIR}vits-piper-{voice}.d/*/{voice}.onnx')[0]
        jobs = '/tmp/tts/piper-jobs.json'; json.dump(todo, open(jobs, 'w'))
        subprocess.run([PIPER_PYTHON, '-c', PIPER_SCRIPT, model, jobs, str(scale)], check=True)
        for _, path in todo:
            x, sr = sf.read(path, dtype='float32'); sf.write(path, resample(x, sr), SR)

def speak(text): return sf.read(cache_path(spoken(text)), dtype='float32')[0]

def sentences(text): return [x for x in re.split(r'(?<=[.!?])\s+', text.strip()) if x]

CAP_W = 1560
def split_caption(text):
    """A sentence as one or more cues of at most two lines, split at commas where possible."""
    if len(wrap(text, fCap, CAP_W)) <= 2: return [text]
    parts = re.split(r'(?<=[,:])\s+', text); best = None
    for k in range(1, len(parts)):
        a, b = ' '.join(parts[:k]), ' '.join(parts[k:])
        if len(wrap(a, fCap, CAP_W)) <= 2 and len(wrap(b, fCap, CAP_W)) <= 2:
            cost = abs(len(a) - len(b))
            if best is None or cost < best[0]: best = (cost, a, b)
    if best: return [best[1], best[2]]
    words = text.split(); h = len(words) // 2
    return split_caption(' '.join(words[:h])) + split_caption(' '.join(words[h:]))

# Pauses are silence as heard, so what the voice model leaves empty around a sentence is cut off first. A new scene gets
# a slightly longer breath than a new sentence, no more: LEAD + TAIL is the pause between two scenes.
LEAD, TAIL, MIN_DUR = 0.4, 0.4, 3.0
LAST_TAIL = 1.6   # after the last word of the video
CUT = 0.3         # crossfade between the two pictures of a scene

def pause_after(text):
    """Silence between this sentence and the next of the same scene: short ones run on."""
    return 0.32 if len(text.split()) <= 4 else 0.45

def trimmed(clip):
    """The clip without the silence at its ends; a little is kept, so no sound is cut."""
    on = np.nonzero(np.abs(clip) > 0.01)[0]; pad = int(0.015 * SR)
    return clip[max(0, on[0] - pad):on[-1] + pad]

def cut_time(sc, says, starts):
    """When the second picture takes over: with the sentence that "cut" begins, else with the one nearest the middle."""
    if 'cut' in sc:
        i = next((i for i, x in enumerate(says) if x.startswith(sc['cut'])), None)
        assert i, f"no later sentence starts with {sc['cut']!r}"
    elif len(says) > 1: i = min(range(1, len(says)), key=lambda i: abs(starts[i] - sc['dur'] / 2))
    else: return sc['dur'] / 2
    return starts[i] - CUT / 2

synthesize_all([s for sc in SCENES for s in sentences(sc['say'])])
audio, cues, t0 = [], [], 0.0
for sc in SCENES:
    says = sentences(sc['say']); clips = [trimmed(speak(x)) for x in says]
    starts, pos = [], LEAD
    for text, c in zip(says, clips): starts.append(pos); pos += len(c) / SR + pause_after(text)
    talk_end = starts[-1] + len(clips[-1]) / SR
    sc['dur'] = max(MIN_DUR, talk_end + (LAST_TAIL if sc is SCENES[-1] else TAIL))
    if len(sc.get('shots', [])) > 1: sc['cut_at'] = cut_time(sc, says, starts)
    buf = np.zeros(int(round(sc['dur'] * FPS)) * SR // FPS, dtype=np.float32)
    for n, (text, c) in enumerate(zip(says, clips)):
        i = int(starts[n] * SR); buf[i:i + len(c)] = c[:len(buf) - i]
        # A caption stays until the next one of its scene, so it doesn't blink in the pauses.
        until = starts[n + 1] if n + 1 < len(says) else talk_end + 0.15
        chunks = split_caption(text); total = sum(len(x) for x in chunks); cp = starts[n]
        for k, ch in enumerate(chunks):
            d = len(c) / SR * len(ch) / total
            cues.append((t0 + cp, t0 + (until if k == len(chunks) - 1 else cp + d), ch)); cp += d
    audio.append(buf); t0 += len(buf) / SR
    prepare(sc)

wav = OUT + '.narration.wav'
sf.write(wav, np.concatenate(audio), SR)

def stamp(x):
    ms = int(round(x * 1000)); return f'{ms // 3600000:02}:{ms // 60000 % 60:02}:{ms // 1000 % 60:02},{ms % 1000:03}'
srt = os.path.splitext(OUT)[0] + '.srt'
with open(srt, 'w') as f:
    for n, (a, b, text) in enumerate(cues, 1): f.write(f'{n}\n{stamp(a)} --> {stamp(b)}\n{text}\n\n')

_caps = {}
def caption_layer(text):
    if text not in _caps:
        lines = wrap(text, fCap, CAP_W); lw = max(_measure.textlength(l, font=fCap) for l in lines); lh = 52
        lay = Image.new('RGBA', (int(lw) + 56, lh * len(lines) + 26), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
        d.rounded_rectangle([0, 0, lay.width - 1, lay.height - 1], 18, fill=(0, 0, 0, 190))
        for k, l in enumerate(lines): d.text((lay.width / 2, 13 + lh * k + lh / 2), l, font=fCap, fill=(255, 255, 255), anchor='mm')
        _caps[text] = lay
    return _caps[text]

XF = 0.2   # out to black and in again, all inside the pause between two scenes
black = Image.new('RGBA', (W, H), BG + (255,))
ff = subprocess.Popen(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                       '-i', wav, '-c:v', 'libx264', '-preset', 'slow', '-crf', '24', '-pix_fmt', 'yuv420p',
                       '-af', 'loudnorm=I=-16:TP=-1.5:LRA=11', '-ar', '48000', '-c:a', 'aac', '-b:a', '128k',
                       '-shortest', '-movflags', '+faststart', OUT], stdin=subprocess.PIPE)
clock = 0.0
for i, sc in enumerate(SCENES):
    n = int(round(sc['dur'] * FPS)); held = None
    for f in range(n):
        t = f / FPS
        if still(sc, t):
            if held is None: held = frame(sc, t)
            img = held.copy()
        else: held = None; img = frame(sc, t)
        # fade through black between scenes
        if i + 1 < len(SCENES) and t > sc['dur'] - XF: img = Image.blend(img, black, ease((t - (sc['dur'] - XF)) / XF))
        if i > 0 and t < XF: img = Image.blend(black, img, ease(t / XF))
        now = clock + t
        cue = next((c for c in cues if c[0] - 0.02 <= now < c[1]), None)
        if cue:
            lay = caption_layer(cue[2]); img.alpha_composite(lay, ((W - lay.width) // 2, H - 40 - lay.height))
        ff.stdin.write(img.convert('RGB').tobytes())
    clock += n / FPS
ff.stdin.close(); ff.wait()
os.remove(wav)
print('%s: %.1f s, %d captions -> %s' % (LANG, clock, len(cues), srt))
