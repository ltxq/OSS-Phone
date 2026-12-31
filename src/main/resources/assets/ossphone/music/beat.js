// The page that plays songs to the millisecond (dev.ossphone.music.BeatSound). Nobody sees it.
(() => {
  const ctx = new (window.AudioContext || window.webkitAudioContext)({ latencyHint: 'interactive' });
  const gain = ctx.createGain();
  gain.connect(ctx.destination);
  const send = o => window.__dsSend(JSON.stringify(o));
  let id = 0;
  let song = null;
  let source = null;
  let begun = 0;
  let timer = 0;
  let told = null;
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
    const at = heard(begun);
    // Small steps back and forth are the measuring, not the song.
    if (told === null) told = at;
    else if (Math.abs(at - told) > 25) told = at;
    else told += (at - told) * 0.1;
    send({ k: 'zero', id, n: turn, at: told });
  };
  const stop = () => {
    clearInterval(timer);
    if (source) {
      try { source.stop(); } catch (e) {}
      source.disconnect();
      source = null;
    }
  };
  window.beat = {
    async load(n, url) {
      stop();
      id = n;
      song = null;
      try {
        const data = await (await fetch(url)).arrayBuffer();
        const got = await new Promise((ok, no) => { const p = ctx.decodeAudioData(data, ok, no); if (p) p.then(ok, no); });
        if (id !== n) return;
        song = got;
        send({ k: 'loaded', id });
      } catch (e) {
        if (id === n) send({ k: 'bad', id });
      }
    },
    async play(n, ms, t) {
      if (n !== id || !song) return;
      stop();
      turn = t;
      if (ctx.state !== 'running') await ctx.resume();
      if (n !== id || !song || turn !== t) return;
      const s = ctx.createBufferSource();
      s.buffer = song;
      s.connect(gain);
      const now = ctx.currentTime + 0.08;
      s.start(now + Math.max(0, -ms / 1000), Math.max(0, ms / 1000));
      begun = now - ms / 1000;
      source = s;
      told = null;
      // The sound's clock needs a moment until it says something true.
      setTimeout(() => { if (source === s) tell(); }, 60);
      timer = setInterval(tell, 500);
    },
    stop() { turn = -1; stop(); },
    volume(v) { gain.gain.value = v; }
  };
  send({ k: 'ready' });
})();
