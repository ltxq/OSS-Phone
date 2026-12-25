"""Makes phone.bin small: what glb2phone.py and clean_back.py wrote, about a third of the size in the jar.
Usage: python3 -I tools/pack_phone.py in.bin out.bin   (a packed one is unpacked again, for the other tools)
Points once each, in 1/440 mm, as steps from the one before, high bytes apart from low bytes; triangles as numbers
of points, counted back from the newest. No normals: PhoneModel works them out, and only needs to know the few
triangles that wind against theirs. Of the screen only the outline is used, so only that is kept."""
import struct
import sys

SCREEN = 8
STEPS = 440.0


def unpack(d, to):
    """Back to what preview.py and clean_back.py read."""
    count, steps = struct.unpack('>if', d[4:12])
    at, out = 12, struct.pack('>i', count)

    def halves(n):
        nonlocal at
        r = [d[at + i] << 8 | d[at + n + i] for i in range(n)]
        at += n * 2
        return r

    for _ in range(count):
        pid, tris, points, against = struct.unpack('>iiii', d[at:at + 16])
        at += 16
        axes = []
        for _ in range(3):
            now, axis = 0, []
            for s in halves(points):
                now += -(s >> 1) - 1 if s & 1 else s >> 1
                axis.append(((now + 0x8000 & 0xFFFF) - 0x8000) / steps)
            axes.append(axis)
        seen, corner = 0, []
        for c in halves(tris * 3):
            corner.append([a[seen - c if c else seen] for a in axes])
            seen += not c
        turned = set(struct.unpack('>%di' % against, d[at:at + 4 * against]))
        at += 4 * against
        out += struct.pack('>ii', pid, tris)
        for t in range(tris):
            a, b, c = corner[t * 3:t * 3 + 3]
            u, w = [b[k] - a[k] for k in range(3)], [c[k] - a[k] for k in range(3)]
            n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]
            size = (sum(x * x for x in n) ** 0.5 or 1.0) * (-1 if t in turned else 1)
            for p in (a, b, c):
                out += struct.pack('>6f', *p, *(x / size for x in n))
    open(to, 'wb').write(out)


data = open(sys.argv[1], 'rb').read()
if data[:4] == b'OPH2':
    unpack(data, sys.argv[2])
    sys.exit()
at, out = 4, []
for _ in range(struct.unpack('>i', data[:4])[0]):
    pid, n = struct.unpack('>ii', data[at:at + 8])
    v = struct.unpack('>%df' % (n * 18), data[at + 8:at + 8 + n * 72])
    at += 8 + n * 72
    out.append((pid, [[v[t * 18 + k * 6:t * 18 + k * 6 + 6] for k in range(3)] for t in range(n)]))


def hull(points):
    pts = sorted(set(points))
    cross = lambda o, a, b: (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    ends = []
    for order in (pts, pts[::-1]):
        side = []
        for p in order:
            while len(side) > 1 and cross(side[-2], side[-1], p) <= 0:
                side.pop()
            side.append(p)
        ends += side[:-1]
    return ends


def planes(values):
    """Steps from one to the next, as 16 bits."""
    last, high, low = 0, bytearray(), bytearray()
    for x in values:
        d = (x - last) & 0xFFFF
        last = x
        d = ((d << 1) ^ (0xFFFF if d & 0x8000 else 0)) & 0xFFFF  # small ones, up or down, are small numbers
        high.append(d >> 8)
        low.append(d & 0xFF)
    return bytes(high + low)


with open(sys.argv[2], 'wb') as f:
    f.write(b'OPH2' + struct.pack('>if', len(out), STEPS))
    for pid, tris in out:
        if pid == SCREEN:
            top = max(p[2] for t in tris for p in t)
            rim = [(x, y, top) for x, y in hull([(p[0], p[1]) for t in tris for p in t])]
            tris = [[rim[(i + k) % len(rim)] for k in range(3)] for i in range(0, len(rim), 3)]
        number, points, corners, against = {}, [], [], []
        for i, t in enumerate(tris):
            if pid != SCREEN:
                a, b, c = t
                u, w = [b[k] - a[k] for k in range(3)], [c[k] - a[k] for k in range(3)]
                n = (u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0])
                if sum(n[k] * (a[3 + k] + b[3 + k] + c[3 + k]) for k in range(3)) < 0:
                    against.append(i)
            for p in t:
                q = tuple(round(x * STEPS) for x in p[:3])
                if q not in number:
                    number[q] = len(points)
                    points.append(q)
                    corners.append(0)
                else:
                    corners.append(len(points) - number[q])
        f.write(struct.pack('>iiii', pid, len(tris), len(points), len(against)))
        for k in range(3):
            f.write(planes([q[k] for q in points]))
        f.write(bytes(c >> 8 for c in corners) + bytes(c & 0xFF for c in corners))
        f.write(struct.pack('>%di' % len(against), *against))
