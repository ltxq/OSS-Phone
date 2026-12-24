"""Converts a phone .glb into OSS Phone's compact model (decimated, logo removed, scaled to real size).
Usage: python -I glb2phone.py in.glb out.bin [cell_mm]
Run clean_back.py on the result: this grid leaves the round lenses jagged.
Output: int32 partCount, then per part: int32 partId, int32 triCount, triCount*3 vertices of 6 float32 (x y z nx ny nz).
Units are millimetres: x right, y up (length), z out of the screen."""
import sys, struct, json
import numpy as np

W, H, T = 71.5, 146.7, 7.8
# part ids, kept in step with PhoneModel.Part
FRAME, BACK, GLASS, BUMP, LENS_RING, LENS, FLASH, BUTTON = range(8)
SCREEN = 8  # the lit display: kept exactly (not simplified) so the picture fits the body
PARTS = {'base': FRAME, 'material': FRAME, 'besel': GLASS, 'screen': SCREEN, 'glass': GLASS, 'backglass': BACK,
         'logo': None, 'lidar': LENS, 'flash': FLASH, 'material_10': LENS, 'cams': BUMP, 'lens': LENS, 'cam_glass': None}

d = open(sys.argv[1], 'rb').read()
jl = struct.unpack('<I', d[12:16])[0]
j = json.loads(d[20:20 + jl]); bin0 = 20 + jl + 8
cell = float(sys.argv[3]) if len(sys.argv) > 3 else 0.45

def acc(i):
    a = j['accessors'][i]; bv = j['bufferViews'][a['bufferView']]
    n = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]
    dt = {5126: np.float32, 5125: np.uint32, 5123: np.uint16}[a['componentType']]
    off = bin0 + bv.get('byteOffset', 0) + a.get('byteOffset', 0)
    x = np.frombuffer(d, dt, a['count'] * n, off)
    return x.reshape(-1, n).astype(np.float64) if n > 1 else x.astype(np.int64)

def local(n):
    if 'matrix' in n: return np.array(n['matrix']).reshape(4, 4).T
    m = np.eye(4)
    if 'scale' in n: m = np.diag(list(n['scale']) + [1]) @ m
    if 'rotation' in n:
        x, y, z, w = n['rotation']
        r = np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]])
        r4 = np.eye(4); r4[:3, :3] = r; m = r4 @ m
    if 'translation' in n: t = np.eye(4); t[:3, 3] = n['translation']; m = t @ m
    return m

parts = {}  # part -> list of (P, N, I)
logo_raw = []
def walk(ni, parent):
    n = j['nodes'][ni]; m = parent @ local(n)
    if 'mesh' in n:
        for p in j['meshes'][n['mesh']]['primitives']:
            name = j['materials'][p['material']]['name']
            part = PARTS.get(name)
            if name == 'logo':
                logo_raw.append((acc(p['attributes']['POSITION']), m))
            if part is None: continue
            P = acc(p['attributes']['POSITION']); N = acc(p['attributes']['NORMAL']); I = acc(p['indices']).reshape(-1, 3)
            P = (np.c_[P, np.ones(len(P))] @ m.T)[:, :3]
            N = N @ np.linalg.inv(m[:3, :3]).T; N /= np.linalg.norm(N, axis=1, keepdims=True) + 1e-12
            parts.setdefault(part, []).append((P, N, I))
    for c in n.get('children', []): walk(c, m)
for r in j['scenes'][j.get('scene', 0)]['nodes']: walk(r, np.eye(4))

allp = np.vstack([P for v in parts.values() for P, _, _ in v])
lo, hi = allp.min(0), allp.max(0); ext = hi - lo
print('extent', ext.round(3), file=sys.stderr)
# The longest axis is the length, the shortest the thickness; the screen (part GLASS) faces the thick side's max.
ax_len, ax_thk = int(np.argmax(ext)), int(np.argmin(ext)); ax_w = 3 - ax_len - ax_thk
body = np.vstack([P for P, _, _ in parts[FRAME]]); blo, bhi = body.min(0), body.max(0); bext = bhi - blo
glass_z = np.vstack([P for P, _, _ in parts[GLASS]])[:, ax_thk].mean()
back_z = np.vstack([P for P, _, _ in parts[BACK]])[:, ax_thk].mean()
front_sign = 1.0 if glass_z > back_z else -1.0
lens_len = np.vstack([P for P, _, _ in parts[LENS]])[:, ax_len].mean()
top_sign = 1.0 if lens_len > (blo[ax_len] + bhi[ax_len]) / 2 else -1.0
c = (blo + bhi) / 2
scale = np.array([W / bext[ax_w], H / bext[ax_len], T / bext[ax_thk]])

def to_mm(P, N):
    x = (P[:, ax_w] - c[ax_w]); y = (P[:, ax_len] - c[ax_len]) * top_sign; z = (P[:, ax_thk] - c[ax_thk]) * front_sign
    nx, ny, nz = N[:, ax_w], N[:, ax_len] * top_sign, N[:, ax_thk] * front_sign
    # Keep a right-handed frame: if the mapping mirrored, flip x.
    flip = top_sign * front_sign * (1 if (ax_w, ax_len, ax_thk) in ((0, 1, 2), (1, 2, 0), (2, 0, 1)) else -1)
    if flip < 0: x, nx = -x, -nx
    Q = np.c_[x * scale[0], y * scale[1], z * scale[2]]
    M = np.c_[nx / scale[0], ny / scale[1], nz / scale[2]]; M /= np.linalg.norm(M, axis=1, keepdims=True) + 1e-12
    return Q, M, flip < 0

def decimate(Q, M, I, cell):
    # Vertex clustering; the key also holds the normal's direction so creases stay sharp.
    nk = np.round(M * 2.0).astype(np.int64)
    gk = np.floor(Q / cell).astype(np.int64)
    key = np.c_[gk, nk]
    _, inv = np.unique(key, axis=0, return_inverse=True); inv = inv.ravel()
    k = inv.max() + 1
    cnt = np.bincount(inv, minlength=k)[:, None]
    Pc = np.zeros((k, 3)); np.add.at(Pc, inv, Q); Pc /= cnt
    Nc = np.zeros((k, 3)); np.add.at(Nc, inv, M); Nc /= np.linalg.norm(Nc, axis=1, keepdims=True) + 1e-12
    J = inv[I]
    J = J[(J[:, 0] != J[:, 1]) & (J[:, 1] != J[:, 2]) & (J[:, 0] != J[:, 2])]
    J = np.unique(np.sort(J, axis=1) * 0 + J, axis=0) if len(J) else J
    return Pc, Nc, J

logo_pts = []
for P, m in logo_raw:
    P = (np.c_[P, np.ones(len(P))] @ m.T)[:, :3]
    Q, _, _ = to_mm(P, np.ones_like(P)); logo_pts.append(Q)
out = []; total = 0
# All parts are simplified together on ONE grid: a vertex on the seam between two parts (frame and
# bezel, frame and back) lands on the same point in both, so no cracks open between them.
allQ, allM, allPart, allI, screen_tris = [], [], [], [], []
base = 0
for part, lst in sorted(parts.items()):
    for P, N, I in lst:
        Q, M, mirrored = to_mm(P, N)
        if mirrored: I = I[:, ::-1]
        if part == SCREEN:
            TT = np.stack([np.c_[Q[I[:, i]], np.tile([0.0, 0.0, 1.0], (len(I), 1))] for i in range(3)], axis=1)
            fn = np.cross(TT[:, 1, :3] - TT[:, 0, :3], TT[:, 2, :3] - TT[:, 0, :3])
            TT[fn[:, 2] < 0] = TT[fn[:, 2] < 0][:, ::-1]
            screen_tris.append(TT); continue
        allQ.append(Q); allM.append(M); allPart.append(np.full(len(Q), part)); allI.append((part, I + base)); base += len(Q)
Q = np.vstack(allQ); M = np.vstack(allM); VP = np.concatenate(allPart)
# Finer cells on the small round camera parts, coarser on big flat ones; cells nest (powers of two
# of a base) so seams between parts still snap to shared points.
# Detail goes where it shows: points within RIM mm of the phone's outline (rounded corners, side profile,
# buttons) get the finest cells, the camera block medium ones, big flat areas (glass, back) coarse ones.
# The level depends only on the position, so two parts meeting at a seam always snap to the same point.
fine = cell * 0.5
RIM, CORNER = 3.5, 11.5
hw, hh = W * 0.5, H * 0.5
ax_, ay_ = np.abs(Q[:, 0]), np.abs(Q[:, 1])
cx_ = np.maximum(ax_ - (hw - CORNER), 0.0); cy_ = np.maximum(ay_ - (hh - CORNER), 0.0)
in_corner = (cx_ > 0) & (cy_ > 0)
to_edge = np.where(in_corner, CORNER - np.hypot(cx_, cy_), np.minimum(hw - ax_, hh - ay_))
camera = (Q[:, 2] < 0) & (Q[:, 0] < -2.0) & (Q[:, 1] > 30.0)
lvl = np.where(to_edge < RIM, 1, np.where(camera, 2, 4))
# Along a straight side nothing bends, so cells there are long in the edge's direction (fine across it).
L = np.repeat(lvl[:, None], 3, axis=1)
straight = (to_edge < RIM) & ~in_corner
side = straight & (hw - ax_ < hh - ay_)
L[side, 1] = 8
L[straight & ~side, 0] = 8
g = np.floor(Q / (fine * L)).astype(np.int64) * L
pk = np.c_[g, L]
_, pinv = np.unique(pk, axis=0, return_inverse=True); pinv = pinv.ravel()
kp = pinv.max() + 1; cnt = np.bincount(pinv, minlength=kp)[:, None]
Pc = np.zeros((kp, 3)); np.add.at(Pc, pinv, Q); Pc /= cnt
nk = np.round(M * 2.0).astype(np.int64)
vk = np.c_[pinv, nk, VP]
_, vinv = np.unique(vk, axis=0, return_inverse=True); vinv = vinv.ravel()
kv = vinv.max() + 1
Vpos = np.zeros((kv, 3)); Vpos[vinv] = Pc[pinv]
Vn = np.zeros((kv, 3)); np.add.at(Vn, vinv, M); Vn /= np.linalg.norm(Vn, axis=1, keepdims=True) + 1e-12
byPart = {}
for part, I in allI:
    J = vinv[I]; Jp = pinv[I]
    keep = (Jp[:, 0] != Jp[:, 1]) & (Jp[:, 1] != Jp[:, 2]) & (Jp[:, 0] != Jp[:, 2])
    byPart.setdefault(part, []).append(J[keep])
for part in sorted(byPart):
    J = np.unique(np.vstack(byPart[part]), axis=0)
    TT = np.stack([np.c_[Vpos[J[:, i]], Vn[J[:, i]]] for i in range(3)], axis=1)
    cen = TT[:, :, :3].mean(1); vn = TT[:, :, 3:].mean(1)
    out_dir = cen * np.array([1 / 35.0, 1 / 73.0, 1 / 3.9]) ** 2
    flipn = (vn * out_dir).sum(1) < 0
    TT[flipn, :, 3:] *= -1
    fn = np.cross(TT[:, 1, :3] - TT[:, 0, :3], TT[:, 2, :3] - TT[:, 0, :3])
    wrong = (fn * TT[:, :, 3:].mean(1)).sum(1) < 0
    TT[wrong] = TT[wrong][:, ::-1]
    T3 = TT.astype(np.float32)
    c3 = T3[:, :, :3].mean(1)
    inside = (np.abs(c3[:, 0]) < 15.0) & (c3[:, 1] > 58.0) & (c3[:, 1] < 70.6) & (c3[:, 2] > 3.0)
    T3 = T3[~inside]
    out.append((part, T3)); total += len(T3)
    print('part', part, 'tris', len(T3), file=sys.stderr)
if screen_tris:
    T3 = np.vstack(screen_tris).astype(np.float32); out.append((SCREEN, T3)); total += len(T3)
# Cover the logo: a flat patch of back colour just behind the back, over where the logo was.
lg = [pp for pp in logo_pts]
if lg:
    L = np.vstack(lg); x0, y0 = L[:, :2].min(0) - 3.0; x1, y1 = L[:, :2].max(0) + 3.0
    back = np.vstack([t.reshape(-1, 6) for pid, t in out if pid in (FRAME, BACK)])
    m = (np.abs(back[:, 0]) < 20) & (np.abs(back[:, 1] - (y0 + y1) / 2) < 25)
    z = back[m, 2].min() - 0.03
    q = np.array([[x0, y0], [x1, y0], [x1, y1], [x0, y1]])
    v = lambda i: [q[i][0], q[i][1], z, 0, 0, -1]
    patch = np.array([[v(0), v(2), v(1)], [v(0), v(3), v(2)]], dtype=np.float32)
    out = [(pid, np.vstack([t, patch]) if pid == BACK else t) for pid, t in out]
    print('logo patch', (x0, y0, x1, y1, z), file=sys.stderr)
print('front z', max(t[:, :, 2].max() for pid, t in out if pid == GLASS), file=sys.stderr)
print('total tris', total, file=sys.stderr)
with open(sys.argv[2], 'wb') as f:
    f.write(struct.pack('>i', len(out)))
    for part, T3 in out:
        f.write(struct.pack('>ii', part, len(T3)))
        f.write(T3.astype('>f4').tobytes())
