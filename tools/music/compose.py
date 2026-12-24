"""The music of Sports Hub: written and played by this file alone, without samples. Needs numpy and soundfile.
   python3 tools/music/compose.py <folder> [name ...]     writes <name>.ogg; every piece goes round without a seam"""
import sys, os, re, numpy as np

R = 32000
rng = np.random.default_rng(7)
NOTE = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
KIND = {'': [0, 4, 7], 'm': [0, 3, 7], '6': [0, 4, 7, 9], 'm6': [0, 3, 7, 9], '7': [0, 4, 7, 10], 'm7': [0, 3, 7, 10], 'maj7': [0, 4, 7, 11],
        'maj9': [0, 4, 7, 11, 14], 'm9': [0, 3, 7, 10, 14], '9': [0, 4, 7, 10, 14], '13': [0, 4, 10, 14, 21], 'add9': [0, 4, 7, 14],
        '7sus': [0, 5, 7, 10], '9sus': [0, 5, 7, 10, 14], 'dim7': [0, 3, 6, 9]}


def key(s):
    m = re.fullmatch(r'([A-G])([#b]?)(\d)', s)
    return NOTE[m[1]] + (m[2] == '#') - (m[2] == 'b') + 12 * int(m[3]) + 12


def chord(s):
    m = re.fullmatch(r'([A-G][#b]?)([^/]*)(?:/([A-G][#b]?))?', s)
    pc = lambda n: (NOTE[n[0]] + ('#' in n) - ('b' in n)) % 12
    return pc(m[1]), [(pc(m[1]) + i) % 12 for i in KIND[m[2]]], pc(m[3] or m[1])


def hz(k): return 440.0 * 2 ** ((k - 69) / 12)
def env(n, a, r):
    e = np.ones(n); a = max(2, min(n // 2, int(a * R))); r = max(2, min(n // 2, int(r * R)))
    e[:a] = np.sin(np.linspace(0, np.pi / 2, a)) ** 2; e[-r:] *= np.cos(np.linspace(0, np.pi / 2, r)) ** 2
    return e


def rows(f, n, ratios, amps, decays):
    """Sines that die away, each at its own pace."""
    t = np.arange(n) / R; o = np.zeros(n)
    for q, a, d in zip(ratios, amps, decays):
        if f * q < R * .46: o += a * np.sin(2 * np.pi * f * q * t + q) * np.exp(-t * d)
    return o


def piano(k, d, v):
    f = hz(k); n = int((d + .35) * R); h = np.arange(1, 15); b = 3e-4
    am = np.abs(np.sin(np.pi * h / 7.6)) / h ** (1.55 - .45 * v); dc = (1.0 + f / 500) * (1 + .22 * h)
    o = rows(f * .9994, n, h * np.sqrt(1 + b * h * h), am, dc) + rows(f * 1.0006, n, h * np.sqrt(1 + b * h * h), am, dc * 1.1)
    return o * env(n, .002, .3) * .42 * v


def epiano(k, d, v):
    f = hz(k); n = int((d + .3) * R); t = np.arange(n) / R
    o = np.sin(2 * np.pi * f * t + (1.6 * v) * np.exp(-t * 3) * np.sin(2 * np.pi * f * t)) + .25 * v * np.sin(2 * np.pi * f * 7 * t) * np.exp(-t * 18) * (f * 7 < R * .45)
    return o * np.exp(-t * 1.5) * env(n, .003, .25) * (1 + .12 * np.sin(2 * np.pi * 5 * t)) * .5 * v


def mallet(k, d, v):
    n = int(.9 * R); f = hz(k)
    return rows(f, n, [1, 3.93, 9.3, 2.0], [1, .33 * v, .12 * v, .08], [5.5 + f / 260, 16, 45, 9]) * env(n, .0015, .1) * .8 * v


def vibes(k, d, v):
    n = int((d + 1.1) * R); f = hz(k); t = np.arange(n) / R
    return rows(f, n, [1, 4, 10, 2], [1, .28, .06, .05], [1.7, 4.5, 16, 3]) * (1 + .22 * np.sin(2 * np.pi * 4.6 * t)) * env(n, .002, .9) * .6 * v


def pluck(k, d, v, spot=.23, ring=1.0, soft=1.5):
    n = int((min(d, 1.2) * .9 + .3) * R); f = hz(k); h = np.arange(1, 20)
    return rows(f, n, h * (1 + 6e-5 * h * h), np.sin(np.pi * h * spot) / h ** soft * 1.6, (2.2 + .42 * h ** 1.25 + f / 330) / ring) * env(n, .0012, .22) * .6 * v


def uke(k, d, v): return pluck(k, d, v, .31, .75, 1.35)
def pizz(k, d, v): return pluck(k, .25, v, .16, .26, 1.6) * 1.25


def flute(k, d, v):
    n = int((d + .06) * R); f = hz(k); t = np.arange(n) / R; vib = np.clip((t - .16) * 5, 0, 1) * np.sin(2 * np.pi * 5.2 * t)
    ph = 2 * np.pi * f * np.cumsum(1 + .0045 * vib - .012 * np.exp(-t * 38)) / R
    o = np.sin(ph) + .30 * np.sin(2 * ph) + .11 * np.sin(3 * ph) + .035 * np.sin(4 * ph)
    air = band(rng.standard_normal(n), f * .9, min(f * 3.2, 12000)) * (.05 + .22 * np.exp(-t * 26))
    return (o * (1 + .07 * vib) + air) * env(n, .035, .07) * .42 * v


def brass(k, d, v):
    n = int((d + .05) * R); f = hz(k); t = np.arange(n) / R; o = np.zeros(n); vib = np.clip((t - .22) * 4, 0, 1) * np.sin(2 * np.pi * 5.4 * t)
    open_ = (1 - np.exp(-t * 34)) * (.62 + .38 * np.exp(-t * 5)) * (3.2 + 4.2 * v)
    for c in (.9975, 1.0028):
        ph = 2 * np.pi * f * c * np.cumsum(1 + .004 * vib - .018 * np.exp(-t * 45)) / R
        for h in range(1, 13):
            if f * h < R * .45: o += np.sin(h * ph + h * c) * np.exp(-h / (open_ + 1e-3)) / h ** .35
    return o * env(n, .014, .06) * .30 * v


def strings(k, d, v):
    n = int((d + .28) * R); f = hz(k); t = np.arange(n) / R; o = np.zeros(n)
    for c, w in ((.996, 4.7), (1.0, 5.3), (1.0045, 5.9)):
        ph = 2 * np.pi * f * c * np.cumsum(1 + .003 * np.sin(2 * np.pi * w * t + c * 900)) / R
        for h in range(1, 12):
            if f * h < R * .4: o += np.sin(h * ph + h * h) / h ** 1.35
    return o * env(n, .09, .26) * .16 * v


def lead(k, d, v):
    n = int((d + .05) * R); f = hz(k); t = np.arange(n) / R; vib = np.clip((t - .18) * 5, 0, 1) * np.sin(2 * np.pi * 5.6 * t); o = np.zeros(n)
    for c in (.997, 1.003):
        ph = 2 * np.pi * f * c * np.cumsum(1 + .005 * vib) / R
        for h in range(1, 14, 2):
            if f * h < R * .45: o += np.sin(h * ph) / h ** 1.25
        o += .35 * np.sin(2 * ph)
    return o * env(n, .008, .05) * (.7 + .3 * np.exp(-t * 6)) * .33 * v


def bass(k, d, v, bright=.8):
    n = int((d + .05) * R); f = hz(k); h = np.arange(1, 14)
    o = rows(f, n, h, 1 / h ** (1.9 - bright * .6), 1.1 + .9 * h * (1.25 - bright * .5)) + .1 * rows(f, n, [1.0], [1], [40])
    return np.tanh(o * 1.25) * env(n, .003, .045) * .62 * v


def band(x, lo, hi):
    F = np.fft.rfft(x); q = np.fft.rfftfreq(len(x), 1 / R)
    return np.fft.irfft(F * (1 / (1 + (lo / np.maximum(q, 1)) ** 6)) ** .5 * (1 / (1 + (q / hi) ** 6)) ** .5, len(x))


def noise(s, lo, hi, d):
    n = int(s * R); return band(rng.standard_normal(n), lo, hi) * np.exp(-np.arange(n) / R * d) * env(n, .0008, .01)


def drum(c):
    t = np.arange(int(.4 * R)) / R
    if c == 'K': return np.sin(2 * np.pi * (47 * t + 95 / 30 * (1 - np.exp(-30 * t)))) * np.exp(-t * 9.5) * env(len(t), .001, .1) * 1.05 + np.pad(noise(.012, 900, 6000, 320), (0, len(t) - int(.012 * R))) * .35
    if c == 'S': return noise(.4, 1300, 9500, 21) * .85 + np.sin(2 * np.pi * (185 * t + 1.5 * (1 - np.exp(-60 * t)))) * np.exp(-t * 26) * .6
    if c == 'C':
        o = np.zeros(int(.3 * R))
        for s, a in ((0, .6), (.011, .7), (.023, 1)): x = noise(.25, 900, 5200, 26 if a == 1 else 130) * a; i = int(s * R); o[i:i + len(x)] += x
        return o * .95
    if c == 'h': return noise(.07, 7200, 15000, 75) * .42
    if c == 'o': return noise(.3, 6800, 15000, 13) * .36
    if c == 's': n = int(.085 * R); return band(rng.standard_normal(n), 4800, 12500) * np.sin(np.linspace(0, np.pi, n)) ** 1.6 * .3
    if c == 'r': return (np.sin(2 * np.pi * 1700 * t) + .7 * np.sin(2 * np.pi * 2480 * t)) * np.exp(-t * 95) * .4
    if c == 'w': return (np.sin(2 * np.pi * 880 * t) + .4 * np.sin(2 * np.pi * 2350 * t)) * np.exp(-t * 48) * .42
    if c == 'W': return (np.sin(2 * np.pi * 660 * t) + .4 * np.sin(2 * np.pi * 1790 * t)) * np.exp(-t * 44) * .42
    if c == 'T': return np.sin(2 * np.pi * (105 * t + 1.6 * (1 - np.exp(-18 * t)))) * np.exp(-t * 11) * .8
    if c == 't': return np.sin(2 * np.pi * (160 * t + 1.9 * (1 - np.exp(-18 * t)))) * np.exp(-t * 13) * .7
    if c == 'g': return rows(4300, int(.9 * R), [1, 1.49, 2.3], [1, .6, .4], [5, 7, 9]) * .13
    if c == 'X': return noise(1.6, 3600, 14500, 2.8) * .5


class Song:
    def __init__(s, bpm, bars, swing=0.0, front=1.5):
        s.front = front; s.beat = 60 / bpm; s.bars = bars; s.swing = swing; s.n = int(round(bars * 4 * s.beat * R)); s.dry = np.zeros((s.n, 2)); s.wet = np.zeros((s.n, 2)); s.parts = {}

    def when(s, b):
        """Off-beats come a little late when the piece swings."""
        w = b % 1.0; return (b - w + (w * (1 + s.swing) if w <= .5 else .5 * (1 + s.swing) + (w - .5) * (1 - s.swing))) * s.beat

    def put(s, name, b, x, pan=0.0, room=.2, loose=.004):
        i = int((s.when(b) + rng.normal(0, loose)) * R) % s.n; a = (pan + 1) * np.pi / 4
        at = (i + np.arange(len(x))) % s.n; y = np.outer(x, (np.cos(a) * 1.41, np.sin(a) * 1.41))
        np.add.at(s.dry, at, y); s.wet[at] += y * room if len(x) < s.n else 0
        s.parts[name] = s.parts.get(name, 0.0) + float((x ** 2).sum())

    def tune(s, bar, text, play, vol=1.0, up=0, pan=0.0, room=.25, legato=.94, also=None):
        """Bars of notes: pitch:beats, r is a rest."""
        for i, one in enumerate(text.strip().split('|')):
            b = 0.0
            for w in one.split():
                p, d = w.split(':'); d = float(d)
                if p != 'r':
                    v = s.front * vol * (1.0 if b % 1 == 0 else .88) * rng.uniform(.94, 1.04)
                    for f, u, g in [(play, up, 1.0)] + (also or []): s.put(f.__name__, (bar + i) * 4 + b, f(key(p) + u, d * s.beat * legato, 1.0) * v * g, pan, room)
                b += d
            assert abs(b - 4) < 1e-9, (one, b)

    def harmony(s, bar, text):
        """The chord of every half bar: (beat, root, tones, bass)."""
        o = []
        for i, one in enumerate(text.split('|')):
            c = one.split()
            for j, x in enumerate(c): o.append(((bar + i) * 4 + j * 4 / len(c), 4 / len(c), *chord(x)))
        return o

    def comp(s, har, rhythm, play, vol, middle=62, many=4, pan=0.0, room=.2, strum=0.0, short=.8):
        """Chords in a rhythm of sixteenths, one voice moving to the next as little as it can."""
        was = None
        for b0, ln, root, tones, _ in har:
            t = tones[1:] if len(tones) > many else tones; t = t[:many]; best = None
            for turn in range(len(t)):
                for o in range(3, 7):
                    q = []; k = o * 12 + t[turn]
                    for x in t[turn:] + t[:turn]:
                        while k % 12 != x: k += 1
                        q.append(k)
                    cost = abs(np.mean(q) - middle) * .6 + (np.abs(np.array(q) - was).mean() if was is not None and len(was) == len(q) else 0)
                    if best is None or cost < best[0]: best = (cost, q)
            was = np.array(best[1]); r = [c for c in rhythm]
            for i, c in enumerate(r):
                b = i / 4
                if c in '.-' or not (b0 % 4) <= b < (b0 % 4) + ln: continue
                d = 1
                while i + d < len(r) and r[i + d] == '-': d += 1
                for j, k in enumerate(best[1] if c != 'u' else best[1][::-1]):
                    s.put(play.__name__, b0 - b0 % 4 + b + j * strum / s.beat, play(int(k), d / 4 * s.beat * short, 1.0) * vol * (1.0 if c == 'X' else .72) * rng.uniform(.9, 1.05), pan, room, .002)

    def low(s, har, rhythm, vol, bright=.8, play=bass):
        """Bass: 1 root, 5 fifth, 8 octave, 3 third, 7 the seventh or sixth, n a half step below the next root."""
        for x, (b0, ln, root, tones, bot) in enumerate(har):
            nxt = har[(x + 1) % len(har)][4]; base = 28 + (bot - 28) % 12
            for i, c in enumerate(rhythm):
                b = i / 4
                if c in '.-' or not (b0 % 4) <= b < (b0 % 4) + ln: continue
                d = 1
                while i + d < len(rhythm) and rhythm[i + d] == '-': d += 1
                up = lambda pc: base + (pc - bot) % 12
                third = tones[1]; fifth = next((t for t in tones if (t - root) % 12 in (6, 7)), (root + 7) % 12); sev = next((t for t in tones if (t - root) % 12 in (9, 10, 11)), fifth)
                k = {'1': base, '8': base + 12, '5': up(fifth), '3': up(third), '7': up(sev), 'n': 28 + (nxt - 28 - 1) % 12}[c]
                s.put('bass', b0 - b0 % 4 + b, play(int(k), d / 4 * s.beat * .92, 1.0, bright) * vol * rng.uniform(.93, 1.03), 0, .03, .002)

    def beats(s, bar, bars, lines, vol=1.0):
        """Drums, a line of sixteenths each: capital X loud, x soft."""
        for c, (text, v, pan) in lines.items():
            for i in range(bars):
                p = text.split('|'); p = p[i % len(p)]
                for j, h in enumerate(p):
                    if h != '.': s.put('drum ' + c, (bar + i) * 4 + j / 4, drum(c) * vol * v * {'X': 1.0, 'x': .55, 'o': .3}[h] * rng.uniform(.88, 1.06), pan, .06 if c in 'Khs' else .16, .0015)

    def finish(s):
        n = s.n; m = int(1.5 * R); t = np.arange(m) / R; out = s.dry.copy()
        for c in (0, 1):
            ir = band(rng.standard_normal(m), 250, 7000) * np.exp(-t * 4.6) * np.clip(t / .012, 0, 1); ir /= np.sqrt((ir ** 2).sum())
            x = s.wet[:, c] * .75 + s.wet[:, 1 - c] * .25; out[:, c] += np.fft.irfft(np.fft.rfft(x) * np.fft.rfft(np.pad(ir, (0, n - m))), n) * .85
        for c in (0, 1):
            F = np.fft.rfft(out[:, c]); q = np.fft.rfftfreq(n, 1 / R); out[:, c] = np.fft.irfft(F * (1 / (1 + (38 / np.maximum(q, 1)) ** 4)) ** .5 * (1 + .75 / (1 + (2600 / np.maximum(q, 1)) ** 2)), n)
        # Loud places are held back a little, going round the seam too.
        w = int(.12 * R); p = (out ** 2).mean(1); c = np.cumsum(np.concatenate([p[-w:], p, p[:w]])); e = np.sqrt((c[2 * w:] - c[:-2 * w])[:n] / (2 * w)) + 1e-9
        ref = np.sqrt((p).mean()); out *= (np.minimum(1, (ref * 1.05 / e)) ** .45)[:, None]
        out *= 10 ** (-17 / 20) / np.sqrt((out ** 2).mean()); out = np.tanh(out * 1.05) / 1.05
        return out * min(1, .93 / np.abs(out).max())


def island():
    """Welcome: ukulele, marimba and a flute in the sun."""
    A = 'Cmaj9|Am7|Dm9|G13|Em7|A7|Dm7 G7|C6 G7sus'; B = 'Fmaj7|Em7|Dm7 G7|Cmaj7 C7|Fmaj7|F#dim7|C/G A7|Dm7 G7sus'
    a = 'G4:.5 C5:.5 E5:.5 r:.5 D5:.5 E5:1 C5:.5|A4:.5 C5:.5 E5:1 r:.5 D5:.5 C5:.5 A4:.5|F5:.5 E5:.5 D5:.5 r:.5 F5:1 A5:1|G5:1.5 r:.5 B4:.5 D5:.5 F5:.5 D5:.5|' \
        'E5:.5 G5:.5 B5:1 r:.5 A5:.5 G5:.5 E5:.5|C#5:.5 E5:.5 A5:1 r:.5 G5:.5 E5:.5 C#5:.5|D5:.5 F5:.5 A5:.5 F5:.5 G5:.5 F5:.5 D5:.5 B4:.5|C5:1 G5:.5 C6:1 r:1.5'
    b = 'A5:1.5 G5:.5 F5:.5 E5:.5 F5:1|G5:1.5 E5:.5 B4:.5 D5:.5 E5:1|F5:1 D5:.5 A4:.5 B4:.5 D5:.5 G5:1|E5:2 r:.5 C5:.5 E5:.5 G5:.5|' \
        'A5:1.5 G5:.5 F5:.5 A5:.5 C6:1|C6:1.5 A5:.5 Eb5:.5 F#5:.5 A5:1|G5:1 E5:.5 C5:.5 A5:1 G5:.5 E5:.5|D5:1.5 E5:.5 F5:1 G5:1'
    s = Song(118, 32, .12, 1.65); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, A, B, A))), [])
    s.comp(h, 'X...x.u.x.u.X.u.', uke, .34, 67, 4, -.38, .18, .012); s.comp(h[len(s.harmony(0, A)):], '..x...x..x....x.', piano, .30, 62, 4, .34, .2, 0, .7)
    s.low(h, '1-----5-1---5-n-', .62, .55)
    s.tune(0, a, mallet, .66, 0, .12, .28, also=[(mallet, 12, .22)]); s.tune(8, a, flute, .62, 0, -.05, .34); s.tune(8, a, mallet, .28, 0, .3, .25)
    s.tune(16, b, flute, .62, 0, -.05, .36); s.tune(16, b, strings, .42, -12, .25, .4); s.tune(24, a, flute, .58, 0, -.1, .34, also=[(piano, 0, .55), (mallet, 12, .22)])
    for i in (3, 11, 27): s.tune(i, 'r:2 G5:.25 A5:.25 B5:.25 D6:.25 F6:.5 r:.5', mallet, .3, 0, .5, .3)
    s.beats(0, 8, {'s': ('x.X.x.X.x.X.x.X.', .9, .35), 'K': ('X.......X.......', .6, 0), 'r': ('....X.......X...', .55, -.2)})
    s.beats(8, 24, {'s': ('x.X.x.X.x.X.x.X.', .9, .35), 'K': ('X.....x.X.......', .72, 0), 'C': ('....X.......X...', .62, -.1), 'h': ('..x...x...x...x.', .7, -.3)})
    s.beats(15, 1, {'t': ('........X.x.....', .5, -.3), 'T': ('............X.X.', .5, .3)}); s.beats(16, 1, {'X': ('X...............', .42, .2)}); s.beats(24, 1, {'X': ('X...............', .42, -.2)})
    return s


def bowling():
    """Ten in a Row: a warm, funky evening."""
    A = 'Bbmaj9|Am7|Gm9 C13|Fmaj9 F7|Bbmaj9|Am7|Gm9 C13|F6'; B = 'Dm7|G9|Dm7|G9|Gm7|Am7|Bbmaj7|C9sus'
    a = 'r:.5 F5:.5 D5:.5 F5:.5 A5:.75 G5:.75 F5:.5|E5:1 C5:.5 E5:.5 G5:.75 E5:.75 C5:.5|D5:.5 F5:.5 A5:.5 Bb5:.5 A5:.75 G5:.75 E5:.5|C5:1.5 r:.5 C5:.5 D5:.5 Eb5:.5 E5:.5|' \
        'r:.5 F5:.5 D5:.5 F5:.5 A5:.75 G5:.75 F5:.5|E5:1 G5:.5 A5:.5 C6:.75 A5:.75 G5:.5|F5:.5 G5:.5 A5:.5 Bb5:.5 C6:.75 Bb5:.75 G5:.5|A5:.5 r:.5 F5:.5 r:.5 F5:1 r:1'
    b = 'D5:.5 r:.5 D5:.5 F5:1 r:1.5|B4:.5 r:.5 D5:.5 F5:1 r:1.5|A5:.5 r:.5 A5:.5 C6:1 r:1.5|B5:.75 A5:.75 F5:.5 D5:1 r:1|' \
        'Bb5:1 A5:.5 G5:.5 F5:1 D5:1|C6:1 A5:.5 G5:.5 E5:1 C5:1|D5:.5 F5:.5 A5:.5 C6:.5 D6:1 C6:1|Bb5:.5 A5:.5 G5:.5 F5:.5 G5:1 r:1'
    say = 'r:2.5 A5:.25 C6:.25 D6:.5 r:.5|r:2.5 B5:.25 D6:.25 F6:.5 r:.5|r:2.5 C6:.25 D6:.25 F6:.5 r:.5|r:4'
    s = Song(112, 24, .06, 1.25); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, B, A))), [])
    s.comp(h, 'X--.x..X-..x.x..', epiano, .36, 62, 4, -.3, .2); s.comp(h, '..x...xx..x..x.x', uke, .2, 70, 3, .5, .12, .004, .45)
    s.low(h, '1..1..8.1.5.7.8.', .66, 1.0)
    s.tune(0, a, lead, .5, 0, .05, .3); s.tune(0, a, epiano, .3, 12, .2, .3)
    s.tune(8, b, brass, .55, 0, .1, .28, .8, [(brass, -12, .6)]); s.tune(8, say, vibes, .5, 0, -.35, .4)
    s.tune(16, a, brass, .48, 0, .1, .28, .85); s.tune(16, a, lead, .3, 0, -.1, .3); s.tune(16, a, vibes, .26, 12, -.3, .35)
    s.beats(0, 24, {'K': ('X..x..X...x.....|X..x..X...x...x.', .82, 0), 'S': ('....X.......X..o', .55, .05), 'C': ('....X.......X...', .4, -.1), 'h': ('x.x.x.x.x.x.x.x.|x.xxx.x.x.xxx.x.', .85, .3), 'o': ('..............X.', .6, .3)})
    s.beats(7, 1, {'t': ('..........X.X...', .5, -.3), 'T': ('..............X.', .55, .3)}); s.beats(15, 1, {'S': ('..........x.xxXX', .5, 0)})
    for i in (8, 16): s.beats(i, 1, {'X': ('X...............', .42, .2)})
    return s


def archery():
    """Steady Hand: plucked strings that hold their breath, and a flute."""
    A = 'Dadd9|E/D|Gmaj7|A7sus|Bm7|F#m7|Gmaj7|A7sus A'; B = 'Bm|A/C#|D|Gmaj7|Em7|F#m7|Gmaj7|A7sus'
    a = 'F#5:1.5 E5:.5 D5:1 A4:1|E5:1 G#5:1 B5:1.5 r:.5|B5:.5 A5:.5 G5:1 F#5:.5 D5:.5 B4:1|E5:2.5 r:.5 A4:.5 D5:.5|F#5:1.5 D5:.5 B5:1 A5:1|C#6:1 A5:.5 F#5:.5 E5:1 C#5:1|D5:.5 F#5:.5 G5:.5 B5:.5 A5:1 F#5:1|E5:1.5 D5:.5 C#5:1 E5:1'
    b = 'D5:1 F#5:1 B5:2|A5:1 E5:1 C#6:2|D6:1.5 C#6:.5 A5:1 F#5:1|G5:1 B5:1 A5:1 F#5:1|E5:.5 G5:.5 B5:1 G5:1 E5:1|F#5:.5 A5:.5 C#6:1 A5:1 F#5:1|G5:1 A5:1 B5:1 D6:1|E6:2 r:2'
    s = Song(102, 24, 0, 1.45); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, B, A))), [])
    for b0, ln, root, tones, _ in h:
        up = sorted(62 + (t - 62) % 12 for t in tones[:4]); run = up + [up[0] + 12] + up[::-1]
        for i in range(int(ln * 2)): s.put('pizz', b0 + i / 2, pizz(run[i % len(run)], .2, 1.0) * (.62 if i % 4 == 0 else .44), -.35 + .1 * (i % 4), .3)
    s.comp(h, 'X---------------', strings, .36, 60, 4, .2, .42, 0, 1.0); s.low(h, '1-------5---1---', .5, .3); s.comp(h, 'X-----..x---..x.', pluck, .24, 57, 3, .4, .22, .02)
    s.tune(0, a, flute, .62, 0, .0, .42); s.tune(8, b, strings, .8, 0, -.15, .42); s.tune(8, b, flute, .42, 0, .15, .42); s.tune(16, a, flute, .58, 0, 0, .42); s.tune(16, a, mallet, .36, 0, .35, .36)
    s.beats(0, 24, {'w': ('X.....x.....x...', .5, .4), 'W': ('....x.....x.....', .5, -.4), 's': ('x...x...x...x...', .8, .25), 'g': ('................|............X...', .8, .5)})
    s.beats(8, 16, {'T': ('X.........x.....', .55, -.1), 't': ('......x.......x.', .4, .15), 'C': ('....x.......x...', .32, 0)}); s.beats(16, 1, {'X': ('X...............', .3, .2)})
    return s


def golf():
    """Fairway Breeze: a slow walk over cut grass."""
    A = 'Gmaj9|Gmaj9|Am9|D13|Bm7|E9|Am7|D9sus'; B = 'Cmaj7|Cm6|Bm7|E9|Am7|D9|Gmaj7|D9sus'
    a = 'D5:1.5 B4:.5 F#5:1.5 E5:.5|D5:1 B4:.5 A4:.5 B4:1.5 r:.5|C5:1.5 E5:.5 G5:1.5 F#5:.5|E5:1 F#5:.5 E5:.5 B4:1.5 r:.5|A5:1.5 F#5:.5 D5:1.5 F#5:.5|G#5:1.5 F#5:.5 E5:1 B4:1|C5:.5 E5:.5 G5:1 B5:1 A5:1|A5:2 r:1 D5:.5 E5:.5'
    b = 'E5:1.5 G5:.5 B5:2|A5:1 G5:.5 Eb5:.5 C5:2|D5:1.5 F#5:.5 A5:2|G#5:1 F#5:.5 E5:.5 B4:2|C5:.5 D5:.5 E5:.5 G5:.5 C6:1 B5:1|A5:1 F#5:.5 E5:.5 C5:1 A4:1|B4:.5 D5:.5 F#5:.5 A5:.5 B5:1.5 r:.5|A5:1 G5:1 E5:1 D5:1'
    s = Song(106, 24, 0, 1.35); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, B, A))), [])
    s.comp(h, 'X-..x-..x..X-.x-', pluck, .34, 62, 4, -.3, .2, .006, .8); s.low(h, '1-----5-5-----1-', .56, .4); s.comp(h, 'X---------------', strings, .3, 64, 4, .3, .45, 0, 1.0)
    s.tune(0, a, vibes, .66, 0, .15, .36); s.tune(8, b, flute, .56, 0, -.05, .4); s.tune(8, b, vibes, .26, 0, .35, .36); s.tune(16, a, piano, .78, 0, .1, .32, also=[(piano, 12, .45)]); s.tune(16, a, flute, .5, 0, -.2, .4)
    for i in (1, 17): s.tune(i, 'r:3 B5:.25 D6:.25 F#6:.5', vibes, .3, 0, -.4, .45)
    s.beats(0, 24, {'s': ('X.x.x.x.X.x.x.x.', .85, .35), 'r': ('X..x..X...x..X..|..X...X..x..X...', .42, -.3), 'K': ('X.....x.X.....x.', .5, 0), 'g': ('................|................|................|........X.......', .8, .5)})
    s.beats(8, 16, {'h': ('..x...x...x...x.', .6, -.2)})
    return s


def tennis():
    """Rally: quick feet and a bright horn section."""
    A = 'A|E/G#|F#m7|Dmaj7|A/E|Bm7|Dmaj7/E|E7'; B = 'D|E|C#m7|F#m7|Bm7|E7|A|A7'
    a = 'C#5:.5 E5:.5 A5:1 r:.5 G#5:.5 A5:.5 B5:.5|G#5:1 E5:.5 B4:.5 r:.5 E5:.5 F#5:.5 G#5:.5|A5:1 F#5:.5 C#5:.5 r:.5 F#5:.5 G#5:.5 A5:.5|F#5:1.5 E5:.5 D5:1 r:1|' \
        'C#5:.5 E5:.5 A5:1 r:.5 A5:.5 B5:.5 C#6:.5|D6:1 B5:.5 F#5:.5 r:.5 F#5:.5 A5:.5 B5:.5|C#6:.5 B5:.5 A5:.5 F#5:.5 A5:1 B5:1|G#5:1 B5:.5 E6:1 r:1.5'
    b = 'F#5:1.5 A5:.5 D6:2|E5:1.5 G#5:.5 B5:2|G#5:1 E5:1 C#6:1 B5:1|A5:2 F#5:1 A5:1|B5:1.5 A5:.5 F#5:1 D5:1|E5:.5 F#5:.5 G#5:.5 B5:.5 D6:1 B5:1|C#6:2 A5:1 E5:1|G5:1.5 E5:.5 E5:1 C#5:1'
    s = Song(146, 32, 0, 1.75); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, A, B, A))), [])
    s.comp(h, 'X..x..X...X..x..', piano, .36, 64, 4, -.3, .16, 0, .7); s.comp(h, 'X-------X-------', strings, .34, 66, 3, .35, .35, 0, 1.0); s.low(h, '1.1.8.1.1.5.8.5.', .58, .9)
    s.comp(h, 'xxxxxxxxxxxxxxxx', uke, .13, 71, 3, .55, .1, .002, .5)
    s.tune(0, a, lead, .46, 0, 0, .28); s.tune(0, a, piano, .32, 0, .2, .25); s.tune(8, a, brass, .52, 0, .08, .28, .86, [(brass, -12, .5)]); s.tune(8, a, lead, .24, 12, -.2, .3)
    s.tune(16, b, strings, .8, 0, -.1, .38); s.tune(16, b, flute, .4, 12, .2, .36); s.tune(16, b, brass, .26, -12, .2, .3); s.tune(24, a, brass, .5, 0, .08, .28, .86, [(brass, -12, .5)]); s.tune(24, a, strings, .36, 12, -.25, .36)
    s.beats(0, 32, {'K': ('X...X...X...X...|X...X...X...X.x.', .74, 0), 'S': ('....X.......X...', .5, .05), 'C': ('....X.......X...', .42, -.1), 'o': ('..x...x...x...x.', .7, .3), 'h': ('x.xxx.xxx.xxx.xx', .55, -.3)})
    for i in (7, 15, 23, 31): s.beats(i, 1, {'S': ('........x.x.xxXX', .5, 0), 't': ('........X..X....', .45, -.3), 'T': ('............X.X.', .5, .3)})
    for i in (0, 8, 16, 24): s.beats(i, 1, {'X': ('X...............', .4, .2)})
    return s


def karts():
    """Flat Out: everything at once, and faster on the way back."""
    A = 'D|C|G|D|Bm7|C|G|A7'; B = 'G|A|F#m7|Bm7|Em7|A7|D|D7'
    a = 'D5:.5 D5:.5 F#5:.5 A5:1 F#5:.5 A5:.5 B5:.5|C6:1 B5:.5 G5:1 E5:.5 G5:.5 A5:.5|B5:.5 B5:.5 A5:.5 G5:1 D5:.5 G5:.5 B5:.5|A5:1.5 F#5:.5 D5:1 r:1|' \
        'B4:.5 D5:.5 F#5:.5 B5:1 A5:.5 F#5:.5 D5:.5|E5:.5 G5:.5 C6:1 B5:.5 G5:.5 E5:1|D5:.5 G5:.5 B5:.5 D6:1 B5:.5 G5:.5 B5:.5|C#6:1 A5:.5 E5:.5 A5:1 r:1'
    b = 'D6:1.5 B5:.5 G5:2|C#6:1.5 A5:.5 E5:2|A5:1 C#6:1 E6:1 C#6:1|D6:2 B5:1 F#5:1|G5:1 B5:1 E6:1.5 D6:.5|C#6:1 B5:.5 A5:.5 G5:1 E5:1|F#5:.5 A5:.5 D6:1 A5:.5 F#5:.5 D5:1|F#5:1 A5:1 C6:1 D6:1'
    say = 'r:3 A5:.25 B5:.25 D6:.5|r:3 G5:.25 B5:.25 C6:.5|r:3 G5:.25 A5:.25 B5:.5|r:2 D6:.5 A5:.5 F#5:.5 A5:.5'
    s = Song(164, 32, 0, 1.3); h = sum((s.harmony(8 * i, c) for i, c in enumerate((A, A, B, A))), [])
    s.comp(h, 'X..X..X.X..X..X.', piano, .32, 62, 4, -.35, .12, 0, .6); s.comp(h, 'xxXxxxXxxxXxxxXx', uke, .15, 69, 3, .5, .1, .002, .45); s.comp(h[len(s.harmony(0, A)):], 'X-------X-------', strings, .3, 66, 3, .35, .35, 0, 1.0)
    s.low(h, '1.1.1.8.1.1.5.8.', .62, 1.0)
    s.tune(0, a, brass, .5, 0, .06, .24, .85, [(brass, -12, .5)]); s.tune(0, a, lead, .26, 0, -.15, .26); s.tune(8, a, lead, .5, 0, 0, .26); s.tune(8, a, mallet, .3, 12, .3, .26); s.tune(8, say, brass, .34, 0, .35, .26, .7)
    s.tune(16, b, strings, .78, 0, -.12, .36); s.tune(16, b, lead, .3, 0, .1, .3); s.tune(16, b, flute, .32, 12, .25, .34); s.tune(24, a, brass, .5, 0, .06, .24, .85, [(brass, -12, .5)]); s.tune(24, a, lead, .3, 12, -.2, .28); s.tune(24, say, vibes, .4, 0, -.4, .36)
    s.beats(0, 32, {'K': ('X...X...X...X...|X...X...X..xX.x.', .78, 0), 'S': ('....X.......X...|....X..o....X.o.', .58, .05), 'o': ('..x...x...x...x.', .7, .3), 'h': ('x.xxx.xxx.xxx.xx', .5, -.3), 's': ('x.x.X.x.x.x.X.x.', .5, .35)})
    for i in (7, 15, 23, 31): s.beats(i, 1, {'S': ('....x.x.x.xxxXXX', .5, 0), 't': ('........X.X.....', .45, -.3), 'T': ('............X.XX', .5, .3)})
    for i in (0, 8, 16, 24): s.beats(i, 1, {'X': ('X...............', .42, .2 if i % 16 else -.2)})
    return s


ALL = {'island': island, 'bowling': bowling, 'archery': archery, 'golf': golf, 'tennis': tennis, 'karts': karts}

if __name__ == '__main__':
    import soundfile as sf
    out = sys.argv[1]; os.makedirs(out, exist_ok=True)
    for name in sys.argv[2:] or ALL:
        s = ALL[name](); x = s.finish(); p = f'{out}/{name}.ogg'
        with sf.SoundFile(p, 'w', R, 2, format='OGG', subtype='VORBIS', compression_level=1.0) as f:
            for i in range(0, len(x), 65536): f.write(x[i:i + 65536])
        loud = 10 * np.log10(sum(s.parts.values()))
        print(f'{name}: {len(x) / R:.2f} s, {os.path.getsize(p) // 1024} KB, peak {np.abs(x).max():.2f}; ' + ', '.join(f'{k} {10 * np.log10(v) - loud:.0f}' for k, v in s.parts.items()), flush=True)
