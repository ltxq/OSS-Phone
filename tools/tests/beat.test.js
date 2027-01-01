// The page of NiaMania that plays the song, without a browser: node --test tools/tests/beat.test.js
// Only what makes a sound longer or shorter without changing how high it is.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const node = () => ({ connect() {}, gain: {} });
const window = { AudioContext: function () { return { createGain: node }; }, __dsSend() {} };
vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../src/main/resources/assets/ossphone/music/beat.js'), 'utf8'), { window, performance, Date, Math, Float32Array, JSON, Infinity });
const { stretch } = window.beat;
const HZ = 44100;

const crossings = (a, from, to) => {
  let n = 0;
  for (let i = from + 1; i < to; i++) if (a[i - 1] < 0 && a[i] >= 0) n++;
  return n / ((to - from) / HZ);
};

for (const rate of [0.5, 0.75, 1.25, 1.5, 2]) {
  test(`${rate} times as fast: as long as it should be, as high and as loud as before`, () => {
    const tone = Float32Array.from({ length: HZ * 4 }, (_, i) => 0.5 * Math.sin(2 * Math.PI * 440 * i / HZ));
    const [a, b] = stretch([tone, tone], HZ, rate);
    assert.strictEqual(a.length, Math.round(HZ * 4 / rate));
    assert.deepStrictEqual(a[5000], b[5000]);
    const hz = crossings(a, 4000, a.length - 8000);
    assert.ok(Math.abs(hz - 440) < 6, `${hz} Hz`);
    const loud = Math.sqrt(a.subarray(4000, a.length - 8000).reduce((s, v) => s + v * v, 0) / (a.length - 12000));
    assert.ok(Math.abs(loud - 0.5 / Math.SQRT2) < 0.03, `loud ${loud}`);
  });

  test(`${rate} times as fast: beats stay where the notes are`, () => {
    const clicks = Float32Array.from({ length: HZ * 6 }, (_, i) => 0.12 * Math.sin(2 * Math.PI * 110 * i / HZ) + 0.1 * Math.sin(2 * Math.PI * 277 * i / HZ));
    const at = [];
    for (let t = 0.5; t < 5.5; t += 0.37) {
      at.push(t);
      for (let i = 0; i < 900; i++) clicks[Math.round(t * HZ) + i] += Math.exp(-i / 200) * Math.sin(i * 0.3);
    }
    const [out] = stretch([clicks], HZ, rate);
    let worst = 0;
    for (const t of at) {
      const mid = Math.round(t / rate * HZ);
      let best = 0;
      let where = 0;
      for (let i = mid - 3000; i < mid + 3000; i++) if (Math.abs(out[i] || 0) > best) { best = Math.abs(out[i]); where = i; }
      worst = Math.max(worst, Math.abs(where - mid) / HZ * 1000);
    }
    console.log(`${rate}: a beat is off by ${worst.toFixed(1)} ms at most`);
    assert.ok(worst < 8, `off by ${worst} ms`);
  });
}

test('a whole song does not take long', () => {
  const long = Float32Array.from({ length: HZ * 120 }, (_, i) => Math.sin(i * 0.05) * Math.sin(i * 0.0003));
  const t = performance.now();
  stretch([long, long], HZ, 1.5);
  const ms = performance.now() - t;
  console.log(`two minutes in ${Math.round(ms)} ms`);
  assert.ok(ms < 6000);
});
