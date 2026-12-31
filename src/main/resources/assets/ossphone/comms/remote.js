// The app on a real phone (OSS Link Remote): it shows this phone's screen, touches it, and may lend its microphone and
// camera to a call. Runs beside comms.js in the same hidden page. The app finds us by a random name on the signaling
// server and has to know a key: the one-time one of the QR code, or the one that was made from it when it was paired.
// Both sides prove it over the link itself together with the link's certificates, so nobody in between can take part.
(() => {
  'use strict';
  const toGame = (o) => { try { window.__dsSend(JSON.stringify({ t: 'remote', ...o })); } catch (e) { /* the game is gone */ } };
  const log = (m) => { try { window.__dsSend(JSON.stringify({ t: 'log', m: 'remote: ' + m })); } catch (e) {} };
  const TAG = 'osslink-remote-1|';
  const text = new TextEncoder();
  const FLUSH_MS = 400;
  const START = 'x-google-start-bitrate=6000';

  let cfg = null;           // { id, name, devices: [{ id, name, key }], host, iceServers }
  let peer = null;
  let timer = null;
  let wait = 2000;
  let secret = null;        // of the QR code that is shown now
  let app = null;           // the one that is connected: { conn, device, pc, screen, voice, cam, micIn, camIn }
  let waiting = 0;
  let last = null;          // the newest picture
  let lastAt = 0;
  let lastTime = 0;         // when it was drawn, by our clock
  let off = NaN;            // our clock minus that of the game
  let callNow = { s: 'idle' };
  let typing = false;
  let mineTo = '';          // where the pictures of the real phone's own screen go; empty: nobody looks
  let lineBack = null;      // takes our place on the network back
  const asked = new Set();  // so that nobody can ask twice with the same words

  const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');
  const nonce = () => hex(crypto.getRandomValues(new Uint8Array(16)));
  const bytes = (h) => new Uint8Array(h.match(/../g).map((x) => parseInt(x, 16)));
  async function mac(key, s) {
    const k = await crypto.subtle.importKey('raw', bytes(key), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
    return hex(await crypto.subtle.sign('HMAC', k, text.encode(TAG + s)));
  }
  function same(a, b) {
    if (typeof a !== 'string' || a.length !== b.length) return false;
    let d = 0;
    for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
    return d === 0;
  }
  /** The one certificate a description names; empty: none, or more than one. */
  function print(d) {
    const all = new Set([...((d && d.sdp) || '').matchAll(/^a=fingerprint:(.+?)\s*$/gmi)].map((m) => m[1].toLowerCase()));
    return all.size === 1 ? [...all][0] : '';
  }

  function connect() {
    clearTimeout(timer);
    if (peer) { const p = peer; peer = null; try { p.destroy(); } catch (e) {} }
    if (!cfg) return;
    const p = peer = new Peer(cfg.id, { ...cfg.host, config: { iceServers: cfg.iceServers }, debug: 0 });
    const again = () => {
      if (p !== peer) return;
      clearTimeout(timer);
      // Whoever is connected stays so: only new ones need the signaling server.
      timer = setTimeout(() => { if (p !== peer) return; if (p.destroyed) connect(); else p.reconnect(); }, wait);
      // Not longer: as long as we wait, the app looks for a game that is not there.
      wait = Math.min(15000, wait * 2);
    };
    p.on('open', () => { wait = 2000; toGame({ s: 'net', on: true }); });
    p.on('connection', greet);
    p.on('disconnected', () => { toGame({ s: 'net', on: false }); again(); });
    p.on('error', (e) => { log((e && e.type) || e); if (p.destroyed) again(); });
  }

  /**
   * To the signaling server once more, at once. After this computer slept or changed its network the old line there is dead,
   * but nobody says so for up to minutes; until then the app finds nobody. Whoever is connected stays so.
   */
  function renew(why) {
    if (!peer || !cfg) return;
    log('to the server once more: ' + why);
    wait = 500;
    if (peer.destroyed) connect();
    else if (!peer.disconnected) peer.disconnect(); // which tells 'disconnected': it goes on there
    else { clearTimeout(timer); peer.reconnect(); }
  }
  window.addEventListener('online', () => renew('the network is back'));
  let ticked = Date.now();
  setInterval(() => {
    const now = Date.now();
    const slept = now - ticked > 30000;
    ticked = now;
    if (slept) renew('the computer slept');
  }, 5000);

  /**
   * The app wants to call by itself, but finds no way through to this computer to say so. So it says it by way of the
   * signaling server, signed with its key. Nobody tells us when it is done: we look now and then.
   */
  async function knock(d) {
    const known = cfg && cfg.devices.find((x) => x.id === d.id);
    if (!known || app || typeof d.n !== 'string' || asked.has(d.n) || !(Math.abs(Date.now() - d.at) < 600000)) return;
    if (!same(d.mac, await mac(known.key, 'line|' + d.id + '|' + d.n + '|' + d.at))) return;
    if (asked.size > 200) asked.clear();
    asked.add(d.n);
    if (callNow.s !== 'idle' || !window.pp.handOver(true)) return;
    log('the app has the line, from outside');
    clearTimeout(lineBack);
    lineBack = setTimeout(() => window.pp.handOver(false), 25000);
  }

  /** Somebody knocks: they have ten seconds to show that they know a key. */
  function greet(conn) {
    if (conn.metadata && conn.metadata.line) { knock(conn.metadata.line).catch((e) => log(e)); conn.on('open', () => conn.close()); return; }
    if (waiting >= 6) { conn.on('open', () => conn.close()); return; }
    waiting++;
    const mine = nonce();
    let asked = false;
    let left = false;
    const leave = () => { if (!left) { left = true; waiting--; clearTimeout(slow); } };
    const slow = setTimeout(() => { leave(); try { conn.close(); } catch (e) {} }, 15000);
    conn.on('open', () => conn.send({ t: 'hello', v: 1, n: mine }));
    conn.on('close', leave);
    conn.on('error', leave);
    conn.on('data', async (d) => {
      if (app && app.conn === conn) { heard(d); return; }
      if (asked || left || !d || d.t !== 'auth') return;
      asked = true;
      const no = (why) => { leave(); conn.send({ t: 'no', why }); setTimeout(() => { try { conn.close(); } catch (e) {} }, 500); };
      try {
        const known = d.id ? cfg.devices.find((x) => x.id === d.id) : null;
        const key = d.id ? known && known.key : secret;
        const pc = conn.peerConnection;
        const us = print(pc.localDescription);
        const them = print(pc.remoteDescription);
        const name = String(d.name || 'Phone').slice(0, 40);
        if (!key) { no(d.id ? 'forgotten' : 'late'); return; }
        const all = [mine, d.n, them, us, name].join('|');
        if (!us || !them || !/^[0-9a-f]{32}$/.test(d.n) || !same(d.mac, await mac(key, 'app|' + all))) { no('key'); return; }
        let device = known;
        if (!device) {
          if (secret !== key) { no('late'); return; }
          secret = null;
          device = { id: nonce(), name, key: await mac(key, 'key|' + all) };
          cfg.devices.push(device);
          toGame({ s: 'paired', id: device.id, name, key: device.key });
        }
        leave();
        conn.send({ t: 'ok', id: device.id, name: cfg.name, mac: await mac(key, 'game|' + all) });
        take(conn, device);
      } catch (e) { log(e); no('error'); }
    });
  }

  function take(conn, device) {
    if (app) { app.conn.send({ t: 'taken' }); drop(app); }
    const pc = new RTCPeerConnection({ iceServers: cfg.iceServers });
    const me = app = { conn, device, pc, early: [], sent: 0 };
    const gen = new MediaStreamTrackGenerator({ kind: 'video' });
    me.gen = gen;
    me.out = gen.writable.getWriter();
    // The quick way for the screen; an app that can't take it gets the video instead.
    const ch = me.ch = pc.createDataChannel('screen');
    ch.binaryType = 'arraybuffer';
    ch.bufferedAmountLowThreshold = 8000;
    ch.onbufferedamountlow = () => { if (me.fast && me.fast.dirty) paint(me); };
    pc.ondatachannel = (e) => { if (app === me && e.channel.label === 'mine') theirs(me, e.channel); };
    const screen = pc.addTransceiver(gen, { direction: 'sendonly' });
    me.voice = pc.addTransceiver('audio', { direction: 'sendrecv' });
    me.camera = pc.addTransceiver('video', { direction: 'recvonly' });
    pc.onicecandidate = (e) => { if (app === me) conn.send({ t: 'ice', c: e.candidate }); };
    pc.onconnectionstatechange = () => {
      if (app !== me) return;
      if (pc.connectionState === 'failed') { conn.send({ t: 'again' }); drop(me); }
      if (pc.connectionState === 'connected') repeat();
    };
    // The decoder of a real phone often keeps the newest few pictures back until more come. On a screen that stands still
    // again, what was touched would show a second late: so the same picture follows at once a few times.
    me.repeat = setInterval(() => {
      const now = performance.now();
      if (me.fast) {
        // Nothing is kept back on that way: a few more only make the picture sharp.
        if (me.fast.dirty) paint(me); else if (me.fast.more > 0 && now - me.sent > 40) { me.fast.more--; paint(me); }
      } else if (now - me.sent > (now - lastAt < FLUSH_MS ? 25 : 300)) repeat();
    }, 33);
    me.alive = performance.now();
    // An app that is gone without a word would keep the phone awake.
    me.watch = setInterval(() => { if (performance.now() - me.alive > 15000) drop(me); }, 3000);
    conn.on('close', () => drop(me));
    (async () => {
      await pc.setLocalDescription();
      conn.send({ t: 'sdp', d: pc.localDescription.toJSON() });
      const p = screen.sender.getParameters();
      p.degradationPreference = 'maintain-resolution';
      if (p.encodings[0]) p.encodings[0].maxBitrate = 12000000;
      await screen.sender.setParameters(p).catch(() => {});
    })().catch((e) => log(e));
    clearTimeout(lineBack);
    window.pp.handOver(false);
    toGame({ s: 'on', id: device.id });
    rate = 60;
    conn.send({ t: 'call', ...callNow });
    conn.send({ t: 'typing', on: typing });
    // An app that can show its phone's own screen answers with 'share'.
    conn.send({ t: 'can', share: 1 });
    if (mineTo) conn.send({ t: 'watch', on: true });
  }

  function drop(me) {
    if (app !== me) return;
    app = null;
    // The app may be in a call of its own still: then we get our place back when it is over.
    clearTimeout(lineBack);
    lineBack = setTimeout(() => window.pp.handOver(false), 4000);
    lend(me, false, 'mic');
    lend(me, false, 'cam');
    clearInterval(me.repeat);
    clearInterval(me.watch);
    slow(me);
    blind(me);
    try { me.gen.stop(); } catch (e) {}
    try { me.pc.close(); } catch (e) {}
    setTimeout(() => { try { me.conn.close(); } catch (e) {} }, 300);
    toGame({ s: 'off' });
  }

  // ------------------------------------------------------------ the real phone's own screen

  /** It comes as ours goes: VP8 in parts, the first of each picture with its time in tenths of a millisecond. */
  function theirs(me, ch) {
    ch.binaryType = 'arraybuffer';
    let parts = [];
    let size = 0;
    let time = 0;
    ch.onmessage = (e) => {
      if (app !== me || !(e.data instanceof ArrayBuffer) || e.data.byteLength < 2) return;
      const m = new Uint8Array(e.data);
      if (m[0] & 4) {
        if (m.length < 5) return;
        parts = [];
        size = 0;
        time = new DataView(e.data).getUint32(1, true) / 10;
      }
      const part = m.subarray(m[0] & 4 ? 5 : 1);
      size += part.length;
      if (size > 4000000) { parts = []; size = 0; return; }
      parts.push(part);
      if (!(m[0] & 2)) return;
      const all = new Uint8Array(size);
      let at = 0;
      for (const x of parts) { all.set(x, at); at += x.length; }
      parts = [];
      size = 0;
      if (mineTo) decode(me, all, !!(m[0] & 1), time);
    };
  }

  function whole(me) {
    const t = performance.now();
    if (t - (me.askedAt || -1e9) < 500) return;
    me.askedAt = t;
    me.conn.send({ t: 'whole' });
  }

  function decode(me, data, key, time) {
    let d = me.eyes;
    if (d && d.dec.decodeQueueSize > 10) { blind(me); d = null; }
    if (!d) {
      // Each picture builds on the one before: it begins with a whole one.
      if (!key) { whole(me); return; }
      d = me.eyes = { under: 0 };
      const mine = d;
      const over = (e) => { if (me.eyes !== mine) return; log('its screen: ' + e); blind(me); whole(me); };
      d.dec = new VideoDecoder({
        output: (f) => {
          // The game is behind: a newer one comes soon.
          if (me.eyes !== mine || !mineTo || mine.under >= 2) { f.close(); return; }
          mine.under++;
          window.ppFrame(f, mineTo).catch(() => {}).finally(() => { mine.under--; });
        },
        error: over,
      });
      try { d.dec.configure({ codec: 'vp8', optimizeForLatency: true }); } catch (e) { over(e); return; }
    }
    try { d.dec.decode(new EncodedVideoChunk({ type: key ? 'key' : 'delta', timestamp: Math.round(time * 1000), data })); } catch (e) { log('its screen: ' + e); blind(me); whole(me); }
  }

  function blind(me) {
    const d = me.eyes;
    if (!d) return;
    me.eyes = null;
    try { d.dec.close(); } catch (e) {}
  }

  // The screen without what a video call does to its pictures: there they wait, so that they come evenly. Here each one is
  // on its way as soon as it is there, and the app shows it as soon as it has it. If the way is full, only the newest counts.
  const FULL = 30000;
  const PART = 16000;
  const MOST_BITS = 16000000;

  function quick2(me, time) {
    if (me.fast || typeof VideoEncoder === 'undefined') return;
    const f = me.fast = { w: 0, h: 0, bits: 6000000, dirty: false, more: 0, full: 0, fine: performance.now(), key: true, time, stamp: 0, from: performance.now(), tried: 0, late: 0 };
    f.enc = new VideoEncoder({
      output: (c) => {
        if (me.fast !== f || me.ch.readyState !== 'open') return;
        const all = new Uint8Array(c.byteLength);
        c.copyTo(all);
        for (let at = 0; at < all.length; at += PART) {
          const part = all.subarray(at, at + PART);
          // The first one says when the picture was drawn, in tenths of a millisecond: so the app can show them evenly.
          const head = f.time && !at ? 5 : 1;
          const m = new Uint8Array(part.length + head);
          m[0] = (c.type === 'key' ? 1 : 0) | (at + PART >= all.length ? 2 : 0) | (head > 1 ? 4 : 0);
          if (head > 1) new DataView(m.buffer).setUint32(1, Math.round((c.timestamp / 1000 - f.from) * 10), true);
          m.set(part, head);
          try { me.ch.send(m); } catch (e) { log('screen: ' + e); slow(me); return; }
        }
      },
      error: (e) => { log('screen: ' + e); slow(me); },
    });
    f.enc.ondequeue = () => { if (me.fast === f && f.dirty) paint(me); };
    log('the screen goes straight');
    paint(me);
  }

  /** Back to the video. */
  function slow(me) {
    const f = me.fast;
    if (!f) return;
    me.fast = null;
    try { f.enc.close(); } catch (e) {}
    if (app === me) repeat();
  }

  function setBits(f, w, h) {
    f.enc.configure({ codec: 'vp8', width: w, height: h, bitrate: Math.round(f.bits), framerate: rate, latencyMode: 'realtime' });
  }

  /** Pictures a second: as many as the real phone shows, as long as they get through. */
  let rate = 60;
  function pace(n) {
    if (n === rate) return;
    rate = n;
    toGame({ s: 'rate', n });
    const f = app && app.fast;
    if (f && f.w) { try { setBits(f, f.w, f.h); } catch (e) { log('screen: ' + e); slow(app); } }
  }
  function shows(hz) {
    if (!(hz > 20 && hz < 1000) || !app) return;
    // More than 120 is too much for the way: every second one, so that they still come evenly.
    while (hz > 125) hz /= 2;
    // Measured, so never quite right: the next one that screens have.
    app.hz = [60, 72, 80, 90, 100, 120].reduce((a, b) => (Math.abs(b - hz) < Math.abs(a - hz) ? b : a));
    log('the app shows ' + app.hz + ' pictures a second');
    if (!app.tired) pace(app.hz);
  }
  /** Many that found the way full: from now on fewer, but evenly. */
  function tired(me) {
    if (me.tired || rate <= 60) return;
    me.tired = true;
    log('60 pictures a second are enough');
    pace(60);
  }

  /** The newest picture, if there is room on the way. {@code fresh}: it was not on its way before. */
  function paint(me, fresh) {
    const f = me.fast;
    if (!last || me.ch.readyState !== 'open') return;
    const now = performance.now();
    const full = me.ch.bufferedAmount > FULL || f.enc.encodeQueueSize > 1;
    if (fresh) {
      f.tried++;
      if (full) f.late++;
      if (f.tried >= 200) { if (f.late > 30) tired(me); f.tried = f.late = 0; }
    }
    try {
      if (full) {
        if (!f.dirty) f.full = now;
        f.dirty = true;
        return;
      }
      if (f.dirty) {
        f.dirty = false;
        if (now - f.full > 70 && f.w) { f.bits = Math.max(500000, f.bits * 0.6); setBits(f, f.w, f.h); f.fine = now; }
      } else if (now - f.fine > 3000 && f.bits < MOST_BITS && f.w) { f.bits = Math.min(MOST_BITS, f.bits * 1.4); setBits(f, f.w, f.h); f.fine = now; }
      if (last.codedWidth !== f.w || last.codedHeight !== f.h) { f.w = last.codedWidth; f.h = last.codedHeight; f.key = true; setBits(f, f.w, f.h); }
      f.stamp = Math.max(f.stamp + 0.1, f.sent === last ? now : lastTime);
      f.sent = last;
      const p = new VideoFrame(last, { timestamp: Math.round(f.stamp * 1000) });
      f.enc.encode(p, { keyFrame: f.key });
      f.key = false;
      p.close();
      me.sent = now;
    } catch (e) { log('screen: ' + e); slow(me); }
  }

  /** What the app says. */
  function heard(d) {
    const me = app;
    me.alive = performance.now();
    const num = (x) => typeof x === 'number' && isFinite(x);
    switch (d && d.t) {
      case 'sdp': answer(me, d.d).catch((e) => log(e)); break;
      case 'ice': if (me.pc.remoteDescription) me.pc.addIceCandidate(d.c || undefined).catch(() => {}); else me.early.push(d.c); break;
      case 'beat': me.conn.send({ t: 'beat', at: d.at }); break;
      case 'd': case 'm': case 'u': if (num(d.x) && num(d.y)) toGame({ s: d.t, x: d.x, y: d.y, ...(num(d.at) ? { at: d.at } : {}) }); break;
      case 'w': if (num(d.x) && num(d.y) && num(d.by)) toGame({ s: 'w', x: d.x, y: d.y, by: d.by }); break;
      case 'text': if (typeof d.s === 'string') toGame({ s: 'text', text: d.s.slice(0, 4000) }); break;
      case 'key': toGame({ s: 'key', k: String(d.k) }); break;
      case 'dial': if (callNow.s === 'idle') toGame({ s: 'dial', id: String(d.id), video: !!d.video }); break;
      case 'hangup': toGame({ s: 'hangup' }); break;
      case 'share': if (!d.on) blind(me); toGame({ s: 'share', on: !!d.on, hand: !!d.hand }); break;
      case 'write': toGame({ s: 'write', on: !!d.on }); break;
      case 'see': me.away = !d.on; toGame({ s: 'see', on: !!d.on }); break;
      case 'friends': toGame({ s: 'friends' }); break;
      case 'line':
        if (d.on) me.conn.send({ t: 'line', on: callNow.s === 'idle' && window.pp.handOver(true) });
        else window.pp.handOver(false);
        break;
      case 'fast': if (d.on) quick2(me, !!d.time); else slow(me); break;
      case 'hz': if (num(d.hz)) shows(d.hz); break;
      case 'tired': tired(me); break;
      case 'stat': if (typeof d.s === 'string') log('the app: ' + d.s.replace(/[^\x20-\x7e]/g, '').slice(0, 300)); break;
      case 'mic': case 'cam': if (d.t === 'cam') me.front = !!d.front; if (callNow.s !== 'idle' || !d.on) lend(me, !!d.on, d.t); break;
      default:
    }
  }

  /** Names the speed to begin with for every way to code the screen, also for one that has no line for such things (VP8). */
  function quick(sdp) {
    let screen = false;
    let first = true;
    return sdp.split('\r\n').flatMap((l) => {
      if (l.startsWith('m=')) { screen = first && l.startsWith('m=video'); if (screen) first = false; }
      const m = screen && /^a=rtpmap:(\d+) (?:VP8|VP9|H264|AV1)\//.exec(l);
      if (m && !new RegExp('^a=fmtp:' + m[1] + ' ', 'm').test(sdp)) return [l, 'a=fmtp:' + m[1] + ' ' + START];
      return [screen && /^a=fmtp:\d+ (?!apt=)/.test(l) ? l + ';' + START : l];
    }).join('\r\n');
  }

  async function answer(me, d) {
    // The first seconds would be a blur otherwise.
    const sdp = quick(d.sdp);
    await me.pc.setRemoteDescription({ type: d.type, sdp });
    for (const c of me.early.splice(0)) me.pc.addIceCandidate(c || undefined).catch(() => {});
  }

  /** The real microphone or camera takes the place of ours in the call, or no longer does. */
  function lend(me, on, what) {
    if (!!me[what] === on) return;
    me[what] = on;
    if (what === 'mic') {
      window.ppCall.mic(on ? me.voice.receiver.track : null, on ? (t) => me.voice.sender.replaceTrack(t).catch(() => {}) : null);
      if (!on) me.voice.sender.replaceTrack(null).catch(() => {});
    } else window.ppCall.cam(on ? me.camera.receiver.track : null);
    toGame({ s: what, on });
    if (app === me) me.conn.send({ t: what, on });
  }

  /** What the real camera sees, small, for the player's own corner of the call. */
  let mirrorTo = '';
  async function mirror(to) {
    mirrorTo = to;
    if (!to || !app || typeof MediaStreamTrackProcessor === 'undefined') return;
    const me = app;
    const track = me.camera.receiver.track.clone();
    const reader = new MediaStreamTrackProcessor({ track, maxBufferSize: 1 }).readable.getReader();
    let c = null;
    let g = null;
    let at = 0;
    let busy = false;
    try {
      for (;;) {
        const { value: f, done: over } = await reader.read();
        if (over) break;
        if (mirrorTo !== to || app !== me) { f.close(); break; }
        const t = performance.now();
        if (busy || t - at < 28) { f.close(); continue; }
        at = t;
        const k = 384 / Math.max(f.displayWidth, f.displayHeight);
        const w = Math.max(2, Math.round(f.displayWidth * k));
        const h = Math.max(2, Math.round(f.displayHeight * k));
        if (!c || c.width !== w || c.height !== h) { c = new OffscreenCanvas(w, h); g = c.getContext('2d', { willReadFrequently: true }); }
        g.setTransform(me.front ? -1 : 1, 0, 0, 1, me.front ? w : 0, 0);
        g.drawImage(f, 0, 0, w, h);
        f.close();
        const all = new Uint8Array(8 + w * h * 4);
        new DataView(all.buffer).setInt32(0, w, true);
        new DataView(all.buffer).setInt32(4, h, true);
        all.set(g.getImageData(0, 0, w, h).data, 8);
        busy = true;
        fetch(to, { method: 'POST', body: all }).catch(() => {}).finally(() => { busy = false; });
      }
    } catch (e) { log('own picture: ' + e); }
    reader.cancel().catch(() => {});
    track.stop();
  }

  function repeat() {
    if (app && app.away) return;
    if (app && last) app.sent = performance.now();
    if (app && last) app.out.write(new VideoFrame(last, { timestamp: Math.round(performance.now() * 1000) })).catch(() => {});
  }

  window.ppr = {
    start(c) {
      const same = cfg && cfg.id === c.id && peer && !peer.destroyed;
      cfg = c;
      if (!same) connect();
    },
    stop() {
      if (app) { app.conn.send({ t: 'no', why: 'off' }); drop(app); }
      cfg = null;
      secret = null;
      connect();
    },
    /** Lets one new app in that knows this; null: none any more. */
    pair(s) { secret = s; },
    forget(id) {
      if (cfg) cfg.devices = cfg.devices.filter((x) => x.id !== id);
      if (app && app.device.id === id) { app.conn.send({ t: 'no', why: 'forgotten' }); drop(app); }
    },
    ice(servers) {
      if (!cfg) return;
      cfg.iceServers = servers;
      if (peer && peer.options) peer.options.config = { iceServers: servers };
    },
    /** The screen, I420; at: when it was drawn, in millionths of a second by the game's clock. */
    picture(b, w, h, at) {
      lastAt = performance.now();
      // Two clocks: the quickest way from there to here counts, slowly forgotten.
      const by = lastAt - at / 1000;
      off = !(Math.abs(by - off) < 1000) || by < off ? by : off + 0.005;
      lastTime = at / 1000 + off;
      const f = new VideoFrame(b, { format: 'I420', codedWidth: w, codedHeight: h, timestamp: Math.round(lastAt * 1000), colorSpace: { matrix: 'smpte170m', primaries: 'bt709', transfer: 'bt709', fullRange: false } });
      if (last) last.close();
      last = f.clone();
      if (app && app.fast) { f.close(); app.fast.more = 4; paint(app, true); return; }
      if (app) app.sent = lastAt;
      if (app) app.out.write(f).catch(() => {}); else f.close();
    },
    call(o) {
      callNow = o;
      if (!app) return;
      if (o.s === 'idle') { lend(app, false, 'mic'); lend(app, false, 'cam'); }
      if (!o.real) lend(app, false, 'cam');
      app.conn.send({ t: 'call', ...o });
    },
    /** What the app needs to call without the game; empty: it may not, and forgets what it had. */
    calls(o) { if (app) app.conn.send({ t: 'calls', c: o.key ? o : null }); },
    /** Which friends are online: { their name on the network: true or false }. */
    there(o) { if (app) app.conn.send({ t: 'there', c: o }); },
    mirror(to) { mirror(to); },
    /** The pictures of the real phone's own screen go there; empty: nobody looks at it. */
    mine(to) {
      if (!!to !== !!mineTo && app) app.conn.send({ t: 'watch', on: !!to });
      mineTo = to;
      if (!to && app) blind(app);
    },
    /** What the player does on it. */
    hand(o) { if (app) app.conn.send({ ...o, t: 'hand' }); },
    /** Back was pressed where there is nothing to go back from. */
    home() { if (app) app.conn.send({ t: 'home' }); },
    typing(on) { typing = on; if (app) app.conn.send({ t: 'typing', on }); },
  };
})();
