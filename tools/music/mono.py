"""Saves sounds as small mono OGG files that are heard as loud as their stereo originals. Needs numpy and soundfile.
   python3 tools/music/mono.py <out folder> <level 0..1, 1 is smallest> <file.pcm ...>     16 bit stereo, 44100 Hz
   Short sounds (fx_...) are recorded quietly and get 8 dB more, as the phone has had them from the start."""
import sys, os, numpy as np


def mono(x):
    """Both sides together, with the strength the two had; what goes over the top is bent, not cut."""
    m = x.mean(1); power = (m ** 2).mean()
    m = m * min(2.0, np.sqrt((x ** 2).sum(1).mean() / power)) if power > 1e-12 else m
    k = .75; a = np.abs(m); return np.where(a > k, np.sign(m) * (k + (.95 - k) * np.tanh((a - k) / (.95 - k))), m)


def save(path, x, rate, level):
    import soundfile as sf
    with sf.SoundFile(path, 'w', rate, 1, format='OGG', subtype='VORBIS', compression_level=level) as f:
        for i in range(0, len(x), 65536): f.write(x[i:i + 65536])


if __name__ == '__main__':
    out, level = sys.argv[1], float(sys.argv[2]); os.makedirs(out, exist_ok=True)
    for p in sys.argv[3:]:
        x = np.fromfile(p, '<i2').reshape(-1, 2) / 32768.0
        n = os.path.basename(p)[:-4]; n = n[5:] if n.startswith('song_') else 'x_' + n[3:] if n.startswith('fx_') else n
        save(f'{out}/{n}.ogg', mono(x * (10 ** .4 if n.startswith('x_') else 1)), 44100, level)
