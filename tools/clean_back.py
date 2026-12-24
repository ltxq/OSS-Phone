"""Rebuilds the back of phone.bin: glb2phone.py's grid left the lens rings jagged and the glass wavy.
Usage: python3 -I tools/clean_back.py in.bin out.bin      (in = what glb2phone.py wrote)
Keeps the frame, buttons, front glass and screen; the back glass and the whole camera are made anew."""
import math
import struct
import sys
from collections import defaultdict

FRAME, BACK, GLASS, BUMP, LENS_RING, LENS, FLASH = range(7)
LENSES = ((23.94, 61.74), (12.54, 50.53))
LIGHT, SENSOR, MIC = (26.0, 48.5), (9.9, 66.1), (9.9, 59.7)
GLASS_Z, PLATE_Z = -3.92, -4.5  # the back glass, and the raised plate the lenses stand on

data = open(sys.argv[1], 'rb').read()
at, parts = 4, {}
for _ in range(struct.unpack('>i', data[:4])[0]):
    pid, n = struct.unpack('>ii', data[at:at + 8])
    v = struct.unpack('>%df' % (n * 18), data[at + 8:at + 8 + n * 72])
    at += 8 + n * 72
    parts[pid] = [[v[t * 18 + k * 6:t * 18 + k * 6 + 6] for k in range(3)] for t in range(n)]


def pieces(tris):
    """Groups of triangles that hang together."""
    up = {}

    def top(a):
        while up[a] != a:
            up[a] = up[up[a]]
            a = up[a]
        return a

    key = lambda q: tuple(round(c * 50) for c in q[:3])
    for t in tris:
        ks = [key(q) for q in t]
        for k in ks:
            up.setdefault(k, k)
        for k in ks[1:]:
            up[top(k)] = top(ks[0])
    out = defaultdict(list)
    for t in tris:
        out[top(key(t[0]))].append(t)
    return list(out.values())


def low(m, axis=2):
    return min(q[axis] for t in m for q in t)


# The frame is one big piece; the others are walls and floors of the old camera and logo.
parts[FRAME] = max(pieces(parts[FRAME]), key=len)
parts[GLASS] = [t for m in pieces(parts[GLASS]) if low(m) > 0 for t in m]
parts[LENS] = [t for m in pieces(parts[LENS]) if low(m) > 0 for t in m]
def rim(q):
    """How far a point lies inside the phone's outline."""
    x, y = abs(q[0]), abs(q[1])
    cx, cy = max(x - 24.25, 0), max(y - 61.85, 0)
    return 11.5 - math.hypot(cx, cy) if cx and cy else min(35.75 - x, 73.35 - y)


# Of the old back glass only what lies in the rim stays (the frame's bands).
parts[BACK] = [t for t in parts[BACK] if max(q[2] for q in t) > -3.4 and max(map(rim, t)) < 4 or max(map(rim, t)) < 1.5]
parts[BUMP], parts[LENS_RING], parts[FLASH] = [], [], []


def tri(part, a, b, c):
    u, w = [b[i] - a[i] for i in range(3)], [c[i] - a[i] for i in range(3)]
    n = (u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0])
    size = math.sqrt(sum(x * x for x in n))
    if size > 1e-9:
        n = tuple(x / size for x in n)
        parts[part].append([tuple(p) + n for p in (a, b, c)])


def lathe(part, rings):
    """Closed rings of points, counter-clockwise seen from the front, joined in order (outer to inner for a face to the back)."""
    for r, s in zip(rings, rings[1:]):
        for k in range(len(r)):
            j = (k + 1) % len(r)
            tri(part, r[k], s[k], s[j])
            tri(part, r[k], s[j], r[j])


def lid(part, ring, z):
    """Closes a ring towards the back."""
    c = (sum(p[0] for p in ring) / len(ring), sum(p[1] for p in ring) / len(ring), z)
    for k in range(len(ring)):
        tri(part, c, ring[(k + 1) % len(ring)], ring[k])


def circle(at, r, z, n=40):
    return [(at[0] + r * math.cos(k / n * 2 * math.pi), at[1] + r * math.sin(k / n * 2 * math.pi), z) for k in range(n)]


def box(cx, cy, hw, hh, r, p, z, seg):
    """A rectangle with rounded (superellipse) corners."""
    out = []
    for c, (x, y) in enumerate(((hw - r, hh - r), (r - hw, hh - r), (r - hw, r - hh), (hw - r, r - hh))):
        for i in range(seg + 1):
            t = (c + i / seg) * math.pi / 2
            co, si = math.cos(t), math.sin(t)
            out.append((cx + x + r * math.copysign(abs(co) ** (2 / p), co), cy + y + r * math.copysign(abs(si) ** (2 / p), si), z))
    return out


# The back glass: flat, with a crisp drop into the frame, so nothing bends its shading.
edge = lambda z: box(0, 0, 35.55 - 0.35, 73.3 - 0.35, 12.8, 2.6, z, 12)
lathe(BACK, [edge(-3.4), edge(GLASS_Z)])
flat = edge(GLASS_Z)
half = len(flat) // 2
for k in range(half - 1):  # a ladder from side to side
    a, b, c, d = flat[k], flat[k + 1], flat[half * 2 - 2 - k], flat[half * 2 - 1 - k]
    tri(BACK, a, c, b)
    tri(BACK, a, d, c)

# The raised plate, its edge rounded.
plate = lambda inset, z: box(18.24, 56.13, 14.0 - inset, 13.9 - inset, 8.0 - inset, 2.3, z, 9)
R = 0.42
lathe(BUMP, [plate(0, -3.8)] + [plate(R - R * math.cos(a), PLATE_Z + R - R * math.sin(a)) for a in (0, math.pi / 6, math.pi / 3, math.pi / 2)])
lid(BUMP, plate(R, PLATE_Z), PLATE_Z)

for c in LENSES:
    lathe(BUMP, [circle(c, r, z) for r, z in ((6.55, -4.4), (6.55, -5.2), (6.45, -5.36), (6.25, -5.42), (5.75, -5.42), (5.62, -5.34), (5.6, -5.1))])
    lathe(LENS_RING, [circle(c, r, z) for r, z in ((5.6, -5.2), (3.7, -5.2), (3.05, -4.95))])
    lathe(LENS, [circle(c, r, z) for r, z in ((3.05, -4.93), (2.3, -5.08), (1.2, -5.17))])
    lid(LENS, circle(c, 1.2, -5.17), -5.19)
for c, r, part, n in ((LIGHT, 2.5, FLASH, 28), (SENSOR, 2.5, LENS, 28), (MIC, 0.55, LENS, 12)):
    lathe(BUMP, [circle(c, r + 0.28, -4.45, n), circle(c, r + 0.24, -4.6, n), circle(c, r, -4.6, n), circle(c, r, -4.52, n)])
    lid(part, circle(c, r, -4.55, n), -4.55)

with open(sys.argv[2], 'wb') as f:
    f.write(struct.pack('>i', len(parts)))
    for pid in sorted(parts):
        f.write(struct.pack('>ii', pid, len(parts[pid])))
        for t in parts[pid]:
            f.write(struct.pack('>18f', *[x for q in t for x in q]))
print({k: len(v) for k, v in sorted(parts.items())}, 'total', sum(map(len, parts.values())))
