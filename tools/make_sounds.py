"""
Alcove's UI sounds, rendered offline into app/src/main/assets/ui/sounds/<style>/*.wav.

    python tools/make_sounds.py

Three styles, picked in Settings > Sounds:
  soft     round droplet pops, playful; bubbles rising into a warm swell on launch (the default: the user's pick)
  tactile  a premium physical object: muted thocks, a deep whoom on launch
  retro    warm chip voices (filtered pulse + triangle) with a short original jingle on launch
Rules for all three, so they never wear on you: the step sound is short (<60 ms), low and dry with no
ringing tail, varies a little every time (playback jitter), and sits well under everything else; the
characterful sounds are kept for rare moments (launch, return).

(Below: the shared toolkit, originally written for the first set.)

One family, one key (D major pentatonic: D E F# A B), so every sound agrees with every other:
  - a soft mallet: a warm fundamental with marimba-like overtones that die away fast
  - glass: the same mallet with bright, slightly inharmonic partials that ring
  - air: filtered noise that sweeps, for movement between places
  - a small, dark room shared by everything (synthetic impulse response)
Moving is barely more than a touch; confirming rings; the launch is the signature: air rising
into a struck chord with a low bloom under it, timed to the cover opening into the game.
"""
import os
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
from scipy.io import wavfile

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'assets', 'ui', 'sounds')
rng = np.random.default_rng(7)   # fixed seed: the same files every time

NOTE = {'D3': 146.83, 'A3': 220.0, 'D4': 293.66, 'E4': 329.63, 'F#4': 369.99, 'A4': 440.0, 'B4': 493.88,
        'D5': 587.33, 'E5': 659.25, 'F#5': 739.99, 'A5': 880.0, 'B5': 987.77, 'D6': 1174.66, 'E6': 1318.51,
        'F#6': 1479.98, 'A6': 1760.0}


def t_(dur):
    return np.arange(int(dur * SR)) / SR


def env(dur, attack, decay, curve=1.0):
    """Linear attack, exponential decay (decay = time constant in seconds)."""
    t = t_(dur)
    a = np.clip(t / max(attack, 1e-4), 0, 1) ** curve
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def bp(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo, hi], 'bandpass', fs=SR, output='sos'), x)


def lp(x, f, order=2):
    return sosfilt(butter(order, f, 'lowpass', fs=SR, output='sos'), x)


def hp(x, f, order=2):
    return sosfilt(butter(order, f, 'highpass', fs=SR, output='sos'), x)


def mallet(f, dur=0.6, bright=0.5, decay=0.22, glass=0.0):
    """A soft struck tone. bright: how much overtone; glass: adds ringing inharmonic partials."""
    t = t_(dur)
    x = np.sin(2 * np.pi * f * t) * env(dur, 0.002, decay)
    # marimba-style overtones (≈4× and ≈10×), short-lived
    x += bright * 0.32 * np.sin(2 * np.pi * f * 3.98 * t) * env(dur, 0.001, decay * 0.18)
    x += bright * 0.12 * np.sin(2 * np.pi * f * 9.9 * t) * env(dur, 0.0007, decay * 0.07)
    if glass:
        for ratio, lvl, dk in ((2.76, 0.34, 0.55), (5.40, 0.18, 0.35), (8.93, 0.08, 0.2)):
            x += glass * lvl * np.sin(2 * np.pi * f * ratio * t + ratio) * env(dur, 0.0015, decay * dk * 1.6)
    # the felt of the mallet: a tiny filtered noise tick at the strike
    n = bp(rng.standard_normal(len(t)), min(f * 2, 6000), min(f * 8, 16000)) * env(dur, 0.0004, 0.004)
    return x + 0.25 * bright * n


def air(dur, f0, f1, q=0.9, attack=0.4, release=0.3):
    """Noise through a band that sweeps from f0 to f1 (log), swelling in and out."""
    n = int(dur * SR)
    noise = rng.standard_normal(n)
    out = np.zeros(n)
    blk = 512
    freqs = np.geomspace(f0, f1, n // blk + 1)
    zi = None
    for k in range(0, n, blk):
        fc = freqs[k // blk]
        lo, hi = fc / (1 + q), min(fc * (1 + q), SR / 2 - 100)
        sos = butter(2, [lo, hi], 'bandpass', fs=SR, output='sos')
        seg = noise[k:k + blk]
        if zi is None:
            zi = np.zeros((sos.shape[0], 2))
        y, zi = sosfilt(sos, seg, zi=zi)
        out[k:k + blk] = y
    t = t_(dur)
    shape = np.minimum(np.clip(t / attack, 0, 1), np.clip((dur - t) / release, 0, 1)) ** 1.6
    return out * shape


def thump(f, dur=0.25, drop=0.5, decay=0.08):
    """A low, soft body: a sine that falls a little in pitch."""
    t = t_(dur)
    ph = 2 * np.pi * np.cumsum(f * (1 - drop * (1 - np.exp(-t / 0.05)))) / SR
    return np.sin(ph) * env(dur, 0.003, decay)


def room(seconds=1.1, dark=5200):
    """A small, dark stereo room: a few early reflections, then a soft decaying tail."""
    n = int(seconds * SR)
    t = t_(seconds)
    ir = np.zeros((n, 2))
    for ch in range(2):
        tail = lp(rng.standard_normal(n), dark) * np.exp(-t / (seconds / 6.9)) * np.clip(t / 0.012, 0, 1)
        ir[:, ch] = tail * 0.5
        for d, g in ((0.011, .5), (0.017, .35), (0.023, .3), (0.031, .22), (0.043, .15)):
            k = int((d + ch * 0.0023) * SR)
            ir[k, ch] += g
    return ir / np.abs(ir).sum(axis=0).max() * 6


ROOM = room()
BIG = room(2.4, 4200)


def place(total, *parts):
    """Mix (start_seconds, signal, gain, pan) parts into a stereo buffer of `total` seconds."""
    out = np.zeros((int(total * SR), 2))
    for start, sig, gain, pan in parts:
        k = int(start * SR)
        sig = sig[:max(0, len(out) - k)]
        l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
        out[k:k + len(sig), 0] += sig * gain * l
        out[k:k + len(sig), 1] += sig * gain * r
    return out


def wet(dry, amount, ir=None):
    ir = ROOM if ir is None else ir
    rev = np.stack([fftconvolve(dry[:, c], ir[:, c])[:len(dry)] for c in range(2)], axis=1)
    return dry + amount * rev


PACK = ''


def finish(name, x, peak_db=-3.0, fade=0.02):
    if x.ndim == 1:
        x = np.stack([x, x], axis=1)
    x = hp(x.T, 70).T                                  # a handheld speaker can't play lower; it only muddies
    n = int(fade * SR)
    x[-n:] *= np.linspace(1, 0, n)[:, None]
    x *= 10 ** (peak_db / 20) / max(1e-9, np.abs(x).max())
    d = os.path.join(OUT, PACK)
    os.makedirs(d, exist_ok=True)
    wavfile.write(os.path.join(d, name + '.wav'), SR, (x * 32767).astype(np.int16))
    m = x.mean(axis=1); spec = np.abs(np.fft.rfft(m)); fr = np.fft.rfftfreq(len(m), 1 / SR)
    centroid = (spec * fr).sum() / max(1e-9, spec.sum())
    print(f'{PACK:8s}{name:8s} {len(x) / SR:5.2f}s  centroid {centroid:6.0f} Hz')



# ---------------------------------------------------------------- extra voices
def noise(dur):
    return rng.standard_normal(int(dur * SR))


def res(f, dur, decay, phase=0.0):
    """A damped resonance: what a small body rings at when struck."""
    t = t_(dur)
    return np.sin(2 * np.pi * f * t + phase) * np.exp(-t / decay)


def thock(dur=0.06, body=170, mid=620, dark=2000, decay=1.0):
    """A muted key bottoming out: a dull transient, a short woody middle, a little weight."""
    click = lp(noise(dur), dark) * env(dur, 0.0003, 0.0022 * decay)
    return (0.9 * click + 0.55 * res(mid, dur, 0.007 * decay) + 0.5 * res(mid * 1.71, dur, 0.0035 * decay, 1)
            + 0.75 * res(body, dur, 0.016 * decay) * np.clip(t_(dur) / 0.0015, 0, 1))


def pop(f0, f1, dur=0.05, decay=0.022, round_=0.15):
    """A droplet: a sine whose pitch glides f0 → f1 (exponentially), with a soft rounded attack."""
    t = t_(dur)
    f = f1 + (f0 - f1) * np.exp(-t / (dur * 0.35))
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(ph) + round_ * np.sin(2 * ph)
    return x * env(dur, 0.0015, decay)


def pulse(f, dur, duty=0.25, decay=0.08, attack=0.001, dark=3000):
    """A chip voice, softened: pulse wave through a low-pass so it's warm, not buzzy."""
    t = t_(dur)
    x = np.where((f * t) % 1 < duty, 1.0, -1.0) - (2 * duty - 1)
    return lp(x, dark, 2) * env(dur, attack, decay)


def tri(f, dur, decay=0.1, attack=0.002):
    t = t_(dur)
    return (2 * np.abs(2 * ((f * t) % 1) - 1) - 1) * env(dur, attack, decay)


def swell(freqs, dur, attack, decay, dark=2400):
    """A soft pad: stacked sines, slow in, slow out, gently detuned."""
    t = t_(dur)
    x = sum(np.sin(2 * np.pi * f * t) + 0.6 * np.sin(2 * np.pi * f * 1.004 * t + 1) for f in freqs)
    shape = np.clip(t / attack, 0, 1) ** 2 * np.exp(-np.maximum(t - attack, 0) / decay)
    return lp(x * shape, dark)


def tail(x, start):
    """Fade everything after `start` seconds to silence."""
    k = int(start * SR)
    x[k:] *= np.linspace(1, 0, len(x) - k)[:, None] ** 1.5
    return x


N = lambda n: NOTE[n]


# ================================================================ TACTILE
def tactile():
    finish('move', wet(place(0.06, (0, thock(0.06), 1, 0)), 0.04), peak_db=-12)
    sel = place(0.25, (0, thock(0.12, body=120, mid=520, dark=1800, decay=1.6), 1, 0),
                (0.004, lp(res(N('D4'), 0.2, 0.05), 2000), 0.35, 0))
    finish('select', wet(sel, 0.12), peak_db=-6)
    finish('back', wet(place(0.12, (0, lp(thock(0.1, body=140, mid=480, dark=1800, decay=1.2), 2200), 1, 0)), 0.08), peak_db=-8)
    tb = place(0.2, (0, lp(air(0.11, 500, 1800, q=0.7, attack=0.06, release=0.04), 3000), 0.8, -0.3), (0.09, thock(0.06), 0.6, 0.3))
    finish('tab', wet(tb, 0.08), peak_db=-11)
    op = place(0.3, (0, lp(air(0.14, 300, 1400, q=0.7, attack=0.1, release=0.04), 2500), 0.7, 0),
               (0.11, thock(0.12, body=110, mid=460, dark=2000, decay=1.5), 0.9, 0))
    finish('open', wet(op, 0.12), peak_db=-9)
    tg = place(0.1, (0, thock(0.04, body=240, mid=900, dark=2400, decay=0.7), 0.8, 0), (0.028, thock(0.05, body=200, mid=760, dark=2000, decay=0.8), 0.6, 0))
    finish('toggle', wet(tg, 0.05), peak_db=-11)
    finish('heavy', wet(place(0.3, (0, thump(95, 0.25, 0.35, 0.07), 0.9, 0), (0, thock(0.1, body=90, mid=380, dark=1500, decay=1.8), 0.6, 0)), 0.12), peak_db=-7)
    er = place(0.3, (0, lp(thock(0.08, body=110, mid=300, dark=1200, decay=1.4), 1500), 1, 0),
               (0.12, lp(thock(0.08, body=105, mid=290, dark=1100, decay=1.4), 1400), 0.85, 0))
    finish('error', wet(er, 0.08), peak_db=-8)
    # launch: air drawn in (0–0.3 s), a deep soft impact as the art fills the screen (~0.3 s),
    # a low warm swell under it that dissolves before the game appears (gone by ~1.25 s)
    la = place(1.7, (0, lp(air(0.36, 140, 1600, q=0.8, attack=0.3, release=0.06), 2600), 0.8, 0),
               (0.3, thump(78, 0.7, 0.45, 0.18), 1.0, 0), (0.3, lp(noise(0.3) * env(0.3, 0.002, 0.05), 700), 0.5, 0),
               (0.28, swell([N('D3') / 2, N('A3') / 2, N('D3')], 1.3, 0.12, 0.35, 900), 0.22, 0))
    finish('launch', tail(wet(la, 0.4, BIG), 1.2), peak_db=-4)
    rt = place(1.2, (0, lp(air(0.45, 1800, 200, q=0.8, attack=0.06, release=0.3), 2400), 0.7, 0),
               (0.88, thock(0.12, body=110, mid=440, dark=1800, decay=1.6), 0.9, 0), (0.88, thump(90, 0.2, 0.3, 0.05), 0.5, 0))
    finish('return', wet(rt, 0.25, BIG), peak_db=-7)


# ================================================================ SOFT
def tap(f0, f1, dur=0.06, decay=0.016, dark=2200, atk=0.003, round_=0.1):
    """The soft voice: a low droplet with a rounded-off start, muffled so nothing in it is bright."""
    t = t_(dur)
    f = f1 + (f0 - f1) * np.exp(-t / (dur * 0.35))
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = (np.sin(ph) + round_ * np.sin(2 * ph)) * env(dur, atk, decay)
    return lp(x, dark)


def soft():
    # Everything is the same family as the step click: one low, muted tap, small pitch differences only.
    # (v1 had chirpy two-note pops rising to ~900 Hz; the user found select grating: "make the sound for everything soft".)
    finish('move', wet(place(0.05, (0, lp(pop(640, 470, 0.045, 0.012), 2500), 1, 0)), 0.04), peak_db=-12)
    sel = place(0.12, (0, tap(560, 450, 0.09, 0.024, 2000), 1, 0), (0, tap(230, 200, 0.09, 0.03, 900), 0.35, 0))
    finish('select', wet(sel, 0.06), peak_db=-12)
    finish('back', wet(place(0.11, (0, tap(470, 380, 0.09, 0.022, 1800), 1, 0)), 0.05), peak_db=-13)
    finish('tab', wet(place(0.08, (0, tap(520, 470, 0.06, 0.015, 2000), 1, 0)), 0.05), peak_db=-14)
    op = place(0.16, (0, tap(480, 430, 0.08, 0.02, 1900), 1, -0.1), (0.035, tap(600, 540, 0.08, 0.02, 1900), 0.45, 0.1))
    finish('open', wet(op, 0.08), peak_db=-13)
    finish('toggle', wet(place(0.08, (0, tap(600, 520, 0.06, 0.014, 2100), 1, 0)), 0.04), peak_db=-14)
    finish('heavy', wet(place(0.2, (0, tap(240, 170, 0.18, 0.05, 900, 0.004, 0.3), 1, 0)), 0.08), peak_db=-10)
    er = place(0.26, (0, tap(330, 290, 0.1, 0.03, 1400), 1, 0), (0.11, tap(280, 240, 0.12, 0.04, 1300), 0.9, 0))
    finish('error', wet(er, 0.06), peak_db=-12)
    # launch: a few muted taps rise, then a low, warm swell as the art fills the screen
    steps = ['D4', 'F#4', 'A4', 'D5']
    bub = [(k * 0.07, tap(N(n) * 0.95, N(n), 0.12, 0.035, 1600), 0.5, -0.45 + k * 0.3) for k, n in enumerate(steps)]
    la = place(1.7, *bub, (0.3, swell([N('D3'), N('A3'), N('D4'), N('F#4')], 1.3, 0.15, 0.4, 1500), 0.35, 0),
               (0.3, tap(220, 160, 0.3, 0.09, 800, 0.004, 0.3), 0.5, 0))
    finish('launch', tail(wet(la, 0.4, BIG), 1.2), peak_db=-8)
    desc = [(0.34 + k * 0.07, tap(N(n), N(n) * 0.95, 0.12, 0.035, 1600), 0.45, 0.45 - k * 0.3) for k, n in enumerate(['D5', 'A4', 'F#4', 'D4'])]
    rt = place(1.0, *desc, (0.7, tap(300, 230, 0.12, 0.035, 1100), 0.5, 0))
    finish('return', wet(rt, 0.3, BIG), peak_db=-10)


# ================================================================ RETRO
def retro():
    finish('move', place(0.045, (0, pulse(N('A4'), 0.04, 0.125, 0.012, dark=2200), 1, 0)), peak_db=-14)
    sel = place(0.16, (0, pulse(N('D5'), 0.05, 0.25, 0.03), 0.8, 0), (0.05, pulse(N('A5'), 0.1, 0.25, 0.05), 0.8, 0))
    finish('select', wet(sel, 0.08), peak_db=-9)
    bk = place(0.16, (0, pulse(N('A5'), 0.05, 0.25, 0.03), 0.7, 0), (0.05, pulse(N('D5'), 0.1, 0.25, 0.05), 0.8, 0))
    finish('back', wet(bk, 0.06), peak_db=-10)
    t = t_(0.09); f = 300 * (4 ** (t / 0.09))
    finish('tab', wet(place(0.1, (0, lp(2 * np.abs(2 * ((np.cumsum(f) / SR) % 1) - 1) - 1, 3000) * env(0.09, 0.002, 0.05), 1, 0)), 0.06), peak_db=-12)
    op = place(0.2, *[(k * 0.035, pulse(N(n), 0.07, 0.25, 0.04), 0.75, 0) for k, n in enumerate(['D5', 'F#5', 'A5'])])
    finish('open', wet(op, 0.08), peak_db=-11)
    finish('toggle', place(0.08, (0, pulse(N('D5'), 0.06, 0.25, 0.025, dark=2400), 1, 0)), peak_db=-14)
    hv = place(0.25, (0, tri(N('D3'), 0.22, 0.08), 1, 0), (0, lp(noise(0.05) * env(0.05, 0.001, 0.012), 1500), 0.4, 0))
    finish('heavy', hv, peak_db=-8)
    er = place(0.3, (0, pulse(N('D4'), 0.1, 0.5, 0.06, dark=1600), 0.8, 0), (0.12, pulse(277.18, 0.14, 0.5, 0.08, dark=1500), 0.8, 0))
    finish('error', wet(er, 0.05), peak_db=-10)
    # launch: an original rising run that lands (~0.3 s) on a held chord over a triangle bass
    run = [(k * 0.055, pulse(N(n), 0.09, 0.25, 0.05), 0.55, 0) for k, n in enumerate(['D5', 'F#5', 'A5', 'B5', 'D6'])]
    la = place(1.6, *run, (0.3, pulse(N('A5'), 0.9, 0.25, 0.3, attack=0.004), 0.38, -0.3), (0.3, pulse(N('D6'), 0.9, 0.125, 0.3, attack=0.004), 0.34, 0.3),
               (0.3, tri(N('D3'), 0.9, 0.35), 0.7, 0))
    finish('launch', tail(wet(la, 0.3, BIG), 1.15), peak_db=-6)
    rt = place(1.1, *[(0.34 + k * 0.055, pulse(N(n), 0.09, 0.25, 0.05), 0.55, 0) for k, n in enumerate(['D6', 'A5', 'F#5', 'D5'])],
               (0.88, tri(N('D4'), 0.15, 0.05), 0.7, 0))
    finish('return', wet(rt, 0.2, BIG), peak_db=-9)


import sys
only = sys.argv[1:]
for PACK, make in (('tactile', tactile), ('soft', soft), ('retro', retro)):
    if only and PACK not in only: continue
    make()
