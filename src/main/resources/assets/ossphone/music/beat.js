// The page that plays songs to the millisecond (dev.ossphone.music.BeatSound). Nobody sees it.
(() => {
  const ctx = new (window.AudioContext || window.webkitAudioContext)({ latencyHint: 'interactive' });
  const gain = ctx.createGain();
  gain.connect(ctx.destination);
  const fade = ctx.createGain();
  fade.connect(gain);
  const send = o => window.__dsSend(JSON.stringify(o));
  let id = 0;
  let song = null;
  // How much shorter the song was made than it is.
  let squeezed = 1;
  let source = null;
  // At this time of the sound's clock the song was at this place, and ran so fast.
  let begun = 0;
  let place = 0;
  let speed = 1;
  let timer = 0;
  let apart = null;
  let turn = 0;
  const base = () => Date.now() - performance.now();
  const wall = () => base() + performance.now();
  // At which time of the computer's clock a time of the sound's clock is heard.
  const heard = t => {
    const s = ctx.getOutputTimestamp ? ctx.getOutputTimestamp() : null;
    if (s && s.performanceTime > 0 && s.contextTime > 0) {
      return base() + s.performanceTime + (t - s.contextTime) * 1000;
    }
    return wall() + (t - ctx.currentTime + (ctx.outputLatency || ctx.baseLatency || 0)) * 1000;
  };
  const tell = () => {
    if (!source) return;
    const now = heard(begun) - begun * 1000;
    // Small steps back and forth are the measuring, not the song.
    if (apart === null || Math.abs(now - apart) > 25) apart = now;
    else apart += (now - apart) * 0.1;
    send({ k: 'zero', id, n: turn, at: apart + begun * 1000, ms: place, r: speed });
  };
  const stop = () => {
    clearInterval(timer);
    if (source) {
      try { source.stop(); } catch (e) {}
      source.disconnect();
      source = null;
    }
  };

  // Makes a sound shorter or longer and leaves it as high as it is: pieces of it are laid over each other, each moved a
  // little so that its waves go on from those of the one before. At t of the new one is what was at t * rate.
  const stretch = (parts, hz, rate) => {
    const half = Math.round(hz * 0.018);
    const size = half * 2;
    const seek = Math.round(hz * 0.006);
    const long = parts[0].length;
    const out = Math.max(1, Math.round(long / rate));
    const win = new Float32Array(size);
    for (let i = 0; i < size; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / size);
    const mono = new Float32Array(long);
    for (const p of parts) for (let i = 0; i < long; i++) mono[i] += p[i];
    const made = parts.map(() => new Float32Array(out));
    // How well b goes on from a, 1 at most; the farther it is from where it should be, the better it has to fit, or the
    // beats would leave their notes.
    const alike = (a, b, step, away) => {
      let sum = 0;
      let one = 1e-9;
      let two = 1e-9;
      for (let i = 0; i < half; i += step) {
        const x = mono[a + i] || 0;
        const y = mono[b + i] || 0;
        sum += x * y;
        one += x * x;
        two += y * y;
      }
      return sum / Math.sqrt(one * two) - 0.35 * Math.abs(away) / seek;
    };
    let goes = null;
    for (let to = -half; to < out; to += half) {
      const should = Math.round((to + half) * rate) - half;
      let from = should;
      if (goes !== null) {
        let best = -Infinity;
        for (let d = -seek; d <= seek; d += 8) {
          const v = alike(goes, should + d, 8, d);
          if (v > best) { best = v; from = should + d; }
        }
        const near = from;
        best = -Infinity;
        for (let d = -7; d <= 7; d++) {
          const v = alike(goes, near + d, 3, near + d - should);
          if (v > best) { best = v; from = near + d; }
        }
      }
      for (let c = 0; c < parts.length; c++) {
        const p = parts[c];
        const m = made[c];
        const a = Math.max(0, -to, -from);
        const b = Math.min(size, out - to, long - from);
        for (let i = a; i < b; i++) m[to + i] += p[from + i] * win[i];
      }
      goes = from + half;
    }
    return made;
  };

  // A bass drum and a clap in turn, and something light between them.
  const drum = (parts, hz, beats) => {
    const hit = (ms, secs, f) => {
      const from = Math.round(ms / 1000 * hz);
      const n = Math.round(secs * hz);
      for (let i = Math.max(0, -from); i < n; i++) {
        const v = f(i / hz);
        for (const p of parts) if (from + i < p.length) p[from + i] += v;
      }
    };
    beats.forEach((at, i) => {
      if (i % 2 === 0) hit(at, 0.16, t => 0.42 * Math.exp(-t * 22) * Math.sin(2 * Math.PI * (48 * t + 3.2 * (1 - Math.exp(-t * 34)))));
      else hit(at, 0.12, t => 0.2 * Math.exp(-t * 30) * (Math.random() * 2 - 1));
      if (i + 1 < beats.length && beats[i + 1] - at < 1500) hit((at + beats[i + 1]) / 2, 0.03, t => 0.07 * Math.exp(-t * 120) * (Math.random() * 2 - 1));
    });
  };

  window.beat = {
    stretch,
    // squeeze: made so much shorter, not higher; beats: drums are laid over it there.
    async load(n, url, squeeze, beats) {
      stop();
      id = n;
      song = null;
      try {
        const data = await (await fetch(url)).arrayBuffer();
        const got = await new Promise((ok, no) => { const p = ctx.decodeAudioData(data, ok, no); if (p) p.then(ok, no); });
        if (id !== n) return;
        const parts = () => Array.from({ length: got.numberOfChannels }, (_, i) => got.getChannelData(i));
        let now = got;
        if (beats) drum(parts(), got.sampleRate, beats);
        if (squeeze !== 1) {
          const made = stretch(parts(), got.sampleRate, squeeze);
          now = ctx.createBuffer(made.length, made[0].length, got.sampleRate);
          made.forEach((m, i) => now.copyToChannel(m, i));
        }
        song = now;
        squeezed = squeeze;
        send({ k: 'loaded', id });
      } catch (e) {
        if (id === n) send({ k: 'bad', id });
      }
    },
    // wait: seconds until the song's beginning. plan: [seconds from now, speed, 1 if it changes evenly until then].
    async play(n, ms, t, wait, plan) {
      if (n !== id || !song) return;
      stop();
      turn = t;
      if (ctx.state !== 'running') await ctx.resume();
      if (n !== id || !song || turn !== t) return;
      const s = ctx.createBufferSource();
      s.buffer = song;
      s.connect(fade);
      const now = ctx.currentTime + 0.08;
      fade.gain.cancelScheduledValues(0);
      fade.gain.value = 1;
      const r = s.playbackRate;
      for (const [at, v, evenly] of plan) {
        if (evenly) r.exponentialRampToValueAtTime(v / squeezed, now + at);
        else r.setValueAtTime(v / squeezed, now + at);
      }
      s.start(now + Math.max(0, wait), Math.max(0, ms / 1000) / squeezed);
      begun = now;
      place = ms;
      speed = plan[0][1];
      source = s;
      apart = null;
      // The sound's clock needs a moment until it says something true.
      setTimeout(() => { if (source === s) tell(); }, 60);
      timer = setInterval(tell, 500);
    },
    // From a moment on so fast; only where the speed did not change by itself.
    rate(n, v) {
      if (!source || turn !== n) return;
      const at = Math.max(ctx.currentTime + 0.05, begun);
      place += (at - begun) * 1000 * speed;
      begun = at;
      speed = v;
      source.playbackRate.setValueAtTime(v / squeezed, at);
      tell();
    },
    // It runs down and is gone.
    fall(secs) {
      const s = source;
      if (!s) return;
      clearInterval(timer);
      turn = -1;
      const now = ctx.currentTime;
      const r = s.playbackRate;
      const v = r.value;
      r.cancelScheduledValues(0);
      r.setValueAtTime(v, now);
      r.exponentialRampToValueAtTime(v * 0.12, now + secs);
      fade.gain.setValueAtTime(1, now);
      fade.gain.linearRampToValueAtTime(0, now + secs);
      setTimeout(() => { if (source === s) stop(); }, secs * 1000);
    },
    stop() { turn = -1; stop(); },
    volume(v) { gain.gain.setTargetAtTime(v, ctx.currentTime, 0.03); }
  };
  send({ k: 'ready' });
})();
