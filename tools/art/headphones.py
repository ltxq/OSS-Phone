"""Takes headphones.png, drawn after the pictures of ModelShots.java, apart for HeadPictures.java: red is the body, green
the tips and cushions, blue the cord and the other parts. Each kind becomes one picture of two halves. Left: how much of body, tip and cord a point is (r g b), and
whether there is anything. Right: how much of the other parts, white shine, and whether it goes away with the cord;
on the clip-on ones, where the mark is.
The cord itself is left out: HeadCord.java lays a softer one.
Run from the project's folder; needs pillow and numpy."""
import numpy as np
from PIL import Image

SIZE = 256
def light(name):
    return (np.asarray(Image.open('tools/art/' + name).convert('RGB')) / 255.0) ** 2.2


def blur(v, r=3):
    for axis in (0, 1):
        v = sum(np.roll(v, i, axis) for i in range(-r, r + 1)) / (2 * r + 1)
    return v


def unmarked(body, x, y):
    ink = np.zeros_like(body)
    disc = np.zeros(body.shape, bool)
    body = body.copy()
    for cx, cy in MARKS:
        far = np.hypot((x - cx) / 0.1, (y - cy) / 0.097)
        ring = (far > 1.0) & (far < 1.25) & (body > 0.25)
        fit = np.linalg.lstsq(np.column_stack([x[ring], y[ring], np.ones(ring.sum())]), body[ring], rcond=None)[0]
        metal = fit[0] * x + fit[1] * y + fit[2]
        inside = far <= 1.0
        ink = np.where(inside, np.clip((1 - body / metal - 0.12) / 0.7, 0, 1), ink)
        body = np.where(inside, metal, body)
        disc |= inside
    return body, ink, disc


# The middles of the marks on the clip-on ones.
MARKS = ((0.1694, 0.286), (0.8335, 0.286))
full = light('headphones.png')
solid = full.max(2) > 0.01
# The three stand apart: split where nothing is.
cols = np.where(solid.any(0))[0]
cuts = np.split(cols, np.where(np.diff(cols) > 8)[0] + 1)
cuts = [c for c in cuts if len(c) > 100]
assert len(cuts) == 3, [(c[0], c[-1]) for c in cuts]
basis = []
for k in range(3):
    o = [i for i in range(3) if i != k]
    pure = (full[..., k] > 0.35) & (full[..., o[0]] < full[..., k] * 0.3) & (full[..., o[1]] < full[..., k] * 0.3)
    c = np.median(full[pure], 0)
    basis.append(c / c[k])
back = np.linalg.inv(np.array(basis).T)
white = back @ np.ones(3)
# The third, the wireless ones, WirelessBake.java makes from the model itself.
for name, c in zip(('in', 'clip'), cuts):
    a = full[:, c[0]:c[-1] + 1]
    rows = np.where((a.max(2) > 0.01).any(1))[0]
    a = a[rows[0]:rows[-1] + 1]
    h, w = a.shape[:2]
    m = a @ back.T
    shine = np.clip((m / white).min(2), 0, 1)
    m = np.clip(m - shine[..., None] * white, 0, None)
    y, x = np.mgrid[0:h, 0:w]
    y, x = y / h, x / w
    gone = np.zeros((h, w))
    part = np.zeros((h, w))
    # Where the cords begin, and where nothing but them is left.
    first, last = (0.36, 0.508) if name == 'in' else (0.5, 0.545)
    corded = (y > first) & (blur(m[..., 2]) > blur(m[..., 0] + m[..., 1]))
    if name == 'clip':
        part = np.where(y < 0.5, m[..., 2], 0.0)
        a[corded] = 0
    else:
        gone = corded.astype(float)
    a[y > last] = 0
    if name == 'clip':
        # The mark comes off the discs into a plane of its own: how much darker it is than the metal round it.
        m[..., 0], gone, disc = unmarked(m[..., 0], x, y)
        shine[disc] = np.median(shine[disc & (gone < 0.1)])
        m[disc, 1:] = 0
        part[disc] = 0
        a[disc] = 1
    cord = np.where(part > 0, 0, m[..., 2])
    norm = lambda v: np.clip(v / max(1e-6, np.percentile(v[v > 0.1], 80)), 0, 1.15) / 1.15 if (v > 0.1).any() else v * 0
    alpha = np.clip(a.max(2) / 0.006, 0, 1)
    code = lambda v: np.clip(v, 0, 1) ** (1 / 2.2)
    left = np.dstack([code(norm(m[..., 0])), code(norm(m[..., 1])), code(norm(cord)), alpha])
    right = np.dstack([code(norm(part)), code(shine), gone, np.ones((h, w))])
    k = (SIZE - 4) / max(w, h)
    nw, nh = round(w * k), round(h * k)
    out = Image.new('RGBA', (SIZE * 2, SIZE))
    for i, t in enumerate((left, right)):
        # Plane by plane: pillow would drop what stands where nothing is.
        planes = [Image.fromarray((t[..., q] * 255).round().astype('uint8')).resize((nw, nh), Image.LANCZOS) for q in range(4)]
        out.paste(Image.merge('RGBA', planes), (i * SIZE + (SIZE - nw) // 2, (SIZE - nh) // 2))
    out.save('src/main/resources/assets/ossphone/headphones/%s.png' % name, optimize=True)
    print(name, w, h)
print(np.round(basis, 3))
