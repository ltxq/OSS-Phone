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
    if (run.even) {
      run.at = performance.now();
      run.pos = place + (wall() - apart - begun * 1000) * speed;
    }
    send({ k: 'zero', id, n: turn, at: apart + begun * 1000, ms: place, r: speed });
  };
  // The video behind the song: without sound, and always where the song is.
  let film = null;
  let frameNo = 0;
  // Where the song was at which time of this page's clock.
  const run = { pos: 0, at: 0, even: true };
  const give = async (frame, to) => {
    try {
      const w = frame.visibleRect.width;
      const h = frame.visibleRect.height;
      const cw = (w + 1) >> 1;
      const ch = (h + 1) >> 1;
      const kind = frame.format === 'I420' ? 0 : frame.format === 'NV12' ? 1 : 2;
      const options = kind === 0 ? { layout: [{ offset: 32, stride: w }, { offset: 32 + w * h, stride: cw }, { offset: 32 + w * h + cw * ch, stride: cw }] }
        : kind === 1 ? { layout: [{ offset: 32, stride: w }, { offset: 32 + w * h, stride: cw * 2 }] }
          : { format: 'RGBA', layout: [{ offset: 32, stride: w * 4 }] };
      const buf = new ArrayBuffer(32 + (kind === 2 ? w * h * 4 : w * h + cw * ch * 2));
      const color = frame.colorSpace || {};
      new Int32Array(buf, 0, 6).set([w, h, ++frameNo, kind, color.matrix === 'bt709' ? 1 : 0, color.fullRange ? 1 : 0]);
      new DataView(buf).setFloat64(24, frame.timestamp / 1000, true);
      await frame.copyTo(buf, options);
      await fetch(to, { method: 'POST', body: buf });
    } finally { frame.close(); }
  };
  const follow = () => {
    const f = film;
    const now = performance.now();
    const rate = source ? source.playbackRate.value * squeezed : 0;
    run.pos += (now - run.at) * rate;
    run.at = now;
    const v = f.v;
    if (v.readyState < 1) return;
    // A picture needs this long until it is seen in the game.
    const want = (run.pos + 65 * rate - f.start) / 1000;
    if (!source || !f.seen || want < 0 || want >= v.duration) {
      if (!v.paused) v.pause();
      if (source && want < 0 && v.currentTime > 0.05 && !v.seeking) v.currentTime = 0;
      return;
    }
    if (v.seeking) return;
    const off = v.currentTime - want;
    if (Math.abs(off) > 0.3) {
      if (now - f.sought > 700) { f.sought = now; v.currentTime = Math.min(v.duration, want + 0.05); }
    } else {
      const r = Math.max(0.1, Math.min(8, rate * (1 - (Math.abs(off) < 0.012 ? 0 : off * 1.5))));
      if (Math.abs(r - v.playbackRate) > 0.004) v.playbackRate = r;
    }
    if (v.paused) v.play().catch(() => {});
    // Thirty pictures in a second are enough behind notes.
    if (v.readyState < 2 || f.under > 1 || now - f.gave < 28) return;
    let p = new VideoFrame(v);
    if (p.timestamp === f.shown) { p.close(); return; }
    f.shown = p.timestamp;
    f.gave = now;
    const w = p.displayWidth;
    const h = p.displayHeight;
    if (w * h > 1280 * 800) {
      const k = Math.sqrt(1280 * 720 / (w * h));
      if (!f.small) f.small = new OffscreenCanvas(Math.round(w * k / 2) * 2, Math.round(h * k / 2) * 2);
      f.small.getContext('2d', { alpha: false }).drawImage(p, 0, 0, f.small.width, f.small.height);
      const t = p.timestamp;
      p.close();
      p = new VideoFrame(f.small, { timestamp: t });
    }
    f.under++;
    give(p, f.to).catch(() => {}).finally(() => { f.under--; });
  };
  const filmEnd = () => {
    if (!film) return;
    const f = film;
    film = null;
    clearInterval(f.timer);
    f.v.pause();
    f.v.removeAttribute('src');
    f.v.load();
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
      run.even = plan.length === 1;
      run.at = performance.now();
      run.pos = ms - 80 * speed;
      source = s;
      apart = null;
      // The sound's clock needs a moment until it says something true.
      setTimeout(() => { if (source === s) tell(); }, 60);
      timer = setInterval(tell, 500);
    },
    film(n, url, start, to, seen) {
      filmEnd();
      if (!url) return;
      const v = document.createElement('video');
      const f = film = { v, start, to, seen, sought: -1e9, gave: 0, shown: -1, under: 0 };
      v.muted = true;
      v.playsInline = true;
      v.preload = 'auto';
      v.disableRemotePlayback = true;
      v.onloadedmetadata = () => { if (film === f) send({ k: 'film', id: n, ms: Number.isFinite(v.duration) ? v.duration * 1000 : 0 }); };
      v.onerror = () => { if (film === f) { filmEnd(); send({ k: 'film', id: n, ms: 0 }); } };
      v.src = url;
      f.timer = setInterval(follow, 6);
    },
    seen(on) { if (film) film.seen = on; },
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
