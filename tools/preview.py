"""Software render of phone.bin to PNGs (front, back, three-quarter) to check the conversion."""
import sys, struct, numpy as np
from PIL import Image
f = open(sys.argv[1], 'rb').read(); o = 4; parts = []
for _ in range(struct.unpack('>i', f[:4])[0]):
    pid, n = struct.unpack('>ii', f[o:o+8]); o += 8
    parts.append((pid, np.frombuffer(f, '>f4', n*18, o).reshape(n, 3, 6).astype(np.float64))); o += n*72
COL = {0: (200, 200, 210), 1: (60, 70, 120), 2: (12, 12, 14), 3: (70, 80, 130), 4: (40, 40, 48), 5: (20, 25, 40), 6: (240, 230, 200), 7: (180, 180, 190), 8: (250, 160, 150)}
def render(yaw, pitch, name, S=900, zoom=1.0, cx=0.0, cy=0.0):
    cy, sy, cp, sp = np.cos(yaw), np.sin(yaw), np.cos(pitch), np.sin(pitch)
    R = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]) @ np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]])
    img = np.full((S, S, 3), 235.0); zb = np.full((S, S), -1e9); k = S / 170.0 * zoom
    L = np.array([0.3, 0.5, 0.8]); L /= np.linalg.norm(L)
    for pid, T in parts:
        P = T[:, :, :3] @ R.T; N = T[:, :, 3:] @ R.T
        for t in range(len(P)):
            v = P[t]; x = (v[:, 0]-cx)*k + S/2; y = S/2 - (v[:, 1]-cy)*k; z = v[:, 2]
            x0, x1 = int(max(0, np.floor(x.min()))), int(min(S-1, np.ceil(x.max()))); y0, y1 = int(max(0, np.floor(y.min()))), int(min(S-1, np.ceil(y.max())))
            if x1 < x0 or y1 < y0: continue
            d = (x[1]-x[0])*(y[2]-y[0]) - (x[2]-x[0])*(y[1]-y[0])
            if abs(d) < 1e-9: continue
            X, Y = np.meshgrid(np.arange(x0, x1+1)+0.5, np.arange(y0, y1+1)+0.5)
            w1 = ((X-x[0])*(y[2]-y[0]) - (x[2]-x[0])*(Y-y[0]))/d; w2 = ((x[1]-x[0])*(Y-y[0]) - (X-x[0])*(y[1]-y[0]))/d; w0 = 1-w1-w2
            m = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
            if not m.any(): continue
            Z = w0*z[0] + w1*z[1] + w2*z[2]; n = N[t].mean(0); n /= np.linalg.norm(n)+1e-9
            sh = 0.35 + 0.65*max(0.0, n @ L)
            sub = zb[y0:y1+1, x0:x1+1]; im = img[y0:y1+1, x0:x1+1]
            m &= Z > sub; sub[m] = Z[m]; im[m] = np.array(COL[pid]) * sh
    Image.fromarray(img.clip(0, 255).astype(np.uint8)).save(name)
out = sys.argv[2]
if len(sys.argv) > 3:
    render(0, 0, out + '_corner.png', 900, 6.0, -28.0, 63.0); render(0.5, -0.2, out + '_corner34.png', 900, 5.0, -28.0, 63.0); sys.exit()
render(0, 0, out + '_front.png'); render(np.pi, 0, out + '_back.png'); render(0.7, -0.3, out + '_34.png'); render(np.pi*0.5, 0, out + '_side.png')
