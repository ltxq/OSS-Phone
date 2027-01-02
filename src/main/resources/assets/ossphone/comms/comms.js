// OSS Phone calls and chat. Runs in a hidden Chrome page served from 127.0.0.1 (a secure context, so the mic works).
// Signaling goes through a PeerJS server; voice and data are peer to peer (WebRTC). The game (Java) does identity:
// this page reports every data message to it and only lets calls through for peers the game marked verified.
// Also used as the desktop tester page (tester.html): there `window.__dsSend` is missing and a local stub is used.
(() => {
  'use strict';
  const toGame = (o) => {
    const s = JSON.stringify(o);
    try {
      if (window.__dsSend) window.__dsSend(s);
      else if (window.ppLocal) window.ppLocal(o);
    } catch (e) { /* the game is gone */ }
  };
  const log = (m) => toGame({ t: 'log', m: String(m) });

  let cfg = null;
  let peer = null;
  let hostIndex = 0;
  let backoff = 2000;
  let retryTimer = null;
  /** peerId -> { conn, outgoing, verified } */
  const links = new Map();
  /** The server the game is on carries for us (OSS Link): links go through the game, not from computer to computer. */
  let relayOn = false;
  const relayed = new Map(); // peerId -> what stands in for PeerJS's DataConnection
  let net = { s: 'connecting', host: '' };
  let call = null;          // the MediaConnection in progress
  let answering = null;     // the one that was answered, until the microphone is open
  let placed = 0;           // counts the calls that were placed or ended, to tell a call from the one before it
  let callPeer = null;
  let incoming = null;      // a ringing MediaConnection not answered yet
  let callTo = null;        // a call waiting for the link to be verified
  let early = null;         // { mc, timer }: a call that came in before its link finished the identity check
  let tries = 0;            // links that came to nothing since the call began
  let callVideo = false;    // the call we are placing starts with the camera on
  let local = null;         // our mic stream
  let muted = false;
  let tone = null;
  // Video: our picture is drawn on a canvas (frames come from the game) and sent as the call's video track. Every
  // call carries the track; it is simply off until the camera is turned on, so no renegotiation is needed.
  let vcanvas = null;
  let vsize = { w: 432, h: 768, rate: 900000 };
  let vctx = null;
  let vtrack = null;
  let camOn = false;
  let pattern = null;
  let away = false;         // the app on the player's real phone has our place on the network, for a call of its own
  let vwriter = null;       // takes our pictures straight into the track, where the browser has that
  let known = null;         // whom the player knows, by their names on the network; null: the game does not say
  let near = new Set();     // those of them who are only in a group with the player

  /** What the game shows: with the server's help everything but calls works without the signaling server too. */
  function status(s, host, detail) {
    if (s) net = { s, host, detail };
    if (away) { toGame({ t: 'status', s: 'idtaken', host: net.host }); return; }
    toGame(relayOn && net.s !== 'online' ? { t: 'status', s: 'online', host: 'this server' } : { t: 'status', ...net });
  }

  // ------------------------------------------------------------ signaling server

  function connect() {
    clearTimeout(retryTimer);
    if (away) return;
    if (peer) { try { peer.destroy(); } catch (e) {} peer = null; }
    const hosts = cfg.hosts && cfg.hosts.length ? cfg.hosts : [{ host: '0.peerjs.com', port: 443, secure: true, path: '/' }];
    const h = hosts[hostIndex % hosts.length];
    status('connecting', h.host);
    const p = new Peer(cfg.id, {
      host: h.host, port: h.port, secure: h.secure, path: h.path || '/', key: h.key || 'peerjs',
      config: { iceServers: cfg.iceServers }, debug: 1,
    });
    peer = p;
    let wasOpen = false;
    p.on('open', () => { if (p !== peer) return; wasOpen = true; backoff = 2000; status('online', h.host); });
    p.on('connection', (conn) => {
      if (p !== peer) return;
      const note = conn.metadata && conn.metadata.friend;
      if (note !== undefined) {
        if (typeof note === 'string' && note.length <= NOTE_MAX) toGame({ t: 'friend', peer: conn.peer, note });
        refuse(conn);
      } else if (stranger(conn.peer)) refuse(conn, !(conn.metadata && conn.metadata.group)); // of a group we know nothing of yet: that asks for no friendship
      else adopt(conn, false);
    });
    p.on('call', (mc) => { if (p !== peer) return; if (stranger(mc.peer)) refuse(mc, true); else ring(mc); });
    p.on('disconnected', () => {
      // Only a link that worked drops this way; a failed first connect comes as an error.
      if (p !== peer || p.destroyed || !wasOpen) return;
      status('connecting', h.host);
      later(() => { if (p === peer && !p.destroyed) p.reconnect(); });
    });
    p.on('error', (err) => {
      if (p !== peer) return;
      const type = err && err.type;
      if (type === 'peer-unavailable') {
        const m = /peer\s+(\S+)/i.exec(String(err.message));
        const who = m ? m[1] : null;
        // The answer to an earlier try comes seconds late: it says nothing about one that has just begun.
        const l = who && links.get(who);
        if (l && (l.conn.open || performance.now() - l.at < 2500)) return;
        if (who) {
          drop(who);
          toGame({ t: 'unavailable', peer: who });
          if (callTo === who) { callTo = null; ended(who, 'offline'); }
        }
        return;
      }
      // One connection came to nothing (perhaps one we refused): we are still there for all the others.
      if (type === 'webrtc' && p.open) { log('connection: ' + err); return; }
      if (type === 'unavailable-id') {
        status('idtaken', h.host);
        // Mostly our own app, in a call of its own: soon after that we want to be back.
        backoff = Math.min(backoff, 8000);
      } else {
        status('offline', h.host, String(type || err));
        hostIndex++;
      }
      later(connect);
    });
  }

  /** Retries with a growing wait: 2, 4, 8 ... 60 s. */
  function later(fn) {
    clearTimeout(retryTimer);
    retryTimer = setTimeout(fn, backoff);
    backoff = Math.min(60000, backoff * 2);
  }

  /**
   * The certificate a side of a link has, as its description names it; empty if it names none, or more than one: then
   * nobody can say which of them the link really uses.
   */
  function print(description) {
    const all = new Set([...((description && description.sdp) || '').matchAll(/^a=fingerprint:(.+?)\s*$/gmi)].map((m) => m[1].toLowerCase()));
    return all.size === 1 ? [...all][0] : '';
  }

  // ------------------------------------------------------------ who may come near

  // To answer a connection is to show our network address. So strangers get no answer, only a note may come from them: it
  // rides along with a connection request that offers no address either (as Air does it), and is all there is to it.

  const stranger = (id) => !!known && !known.has(id);

  /** At once, before PeerJS has answered: that takes it a moment. */
  function refuse(conn, tell) {
    conn.on('error', () => {});
    try { conn.close(); } catch (e) {}
    if (tell) toGame({ t: 'stranger', peer: conn.peer });
  }

  /** A note about friendship, which shows them nothing of ours but what is written in it. */
  function friendNote(id, note) {
    const p = peer;
    if (away || !p || p.destroyed || !p.open) return;
    const usual = p.options.config;
    let conn;
    try {
      p.options.config = QUIET;
      conn = p.connect(id, { metadata: { friend: note }, serialization: 'json' });
    } finally { p.options.config = usual; }
    if (!conn) return;
    conn.on('error', () => {});
    setTimeout(() => { try { conn.close(); } catch (e) {} }, 6000);
  }

  // ------------------------------------------------------------ data links

  function open(id) {
    const l = links.get(id);
    if (away || l && (l.conn.open || l.pending)) return;
    if (!relayOn) { direct(id); return; }
    adopt(relayConn(id), true);
    toGame({ t: 'relayopen', to: id });
  }

  /** From computer to computer. */
  function direct(id) {
    if (!peer || peer.destroyed || !peer.open) return;
    const conn = peer.connect(id, near.has(id) ? { reliable: true, serialization: 'json', metadata: { group: true } } : { reliable: true, serialization: 'json' });
    adopt(conn, true);
  }

  /** A link through the server, for the rest of this page like any other. The game does the encryption. */
  function relayConn(id) {
    const on = { open: [], data: [], close: [], error: [] };
    const conn = {
      peer: id, open: false, relay: true,
      on(what, f) { on[what].push(f); },
      fire(what, x) { on[what].forEach((f) => f(x)); },
      send(d) { if (conn.open) toGame({ t: 'relay', to: id, d }); },
      up() { conn.open = true; conn.fire('open'); },
      close() {
        if (relayed.get(id) === conn) { relayed.delete(id); toGame({ t: 'relayclose', to: id }); }
        conn.lost();
      },
      lost() { if (conn.open) { conn.open = false; conn.fire('close'); } },
    };
    relayed.set(id, conn);
    return conn;
  }

  function adopt(conn, outgoing) {
    const id = conn.peer;
    const old = links.get(id);
    if (old && old.conn !== conn && (old.conn.open || old.pending)) {
      // Both sides dialed at once: keep the link started by the smaller id, so both keep the same one. If ours is older
      // than that, they have lost it (a new game, another network): then only the new one is any good.
      const keepOld = performance.now() - old.at < 5000 && (old.outgoing ? cfg.id < id : id < cfg.id);
      if (keepOld) { try { conn.close(); } catch (e) {} return; }
      clearTimeout(old.timer);
      try { old.conn.close(); } catch (e) {}
    }
    const link = { conn, outgoing, verified: false, bound: false, prints: new Map(), pending: true, at: performance.now() };
    links.set(id, link);
    // A link that never opens does not say so: left alone it would be in the way of every later one.
    link.timer = setTimeout(() => failed(id, link), LINK_MS);
    conn.on('open', () => {
      if (links.get(id) !== link) return;
      clearTimeout(link.timer);
      link.pending = false;
      if (conn.relay) { toGame({ t: 'open', peer: id, relay: true }); return; } // the game knows what makes it this very link
      quicken(id, link);
      const pc = conn.peerConnection;
      toGame({ t: 'open', peer: id, mine: print(pc.localDescription), theirs: print(pc.remoteDescription) });
    });
    conn.on('data', (d) => {
      if (links.get(id) !== link || !d || typeof d !== 'object') return;
      if (d.k === 'cam') {
        if (callPeer === id) toGame({ t: 'remotecam', peer: id, on: !!d.on });
        return;
      }
      if (d.k === 'callfp') {
        // Can come before the call does, and before the game has checked who this is.
        if (link.prints.size >= 8) link.prints.clear();
        link.prints.set(String(d.cid), String(d.fp));
        if (call && call.peer === id) confirm(call, id);
        meshSure(id);
        return;
      }
      if (d.k === 'hangup' || d.k === 'decline' || d.k === 'busy') {
        if (callPeer === id || (incoming && incoming.peer === id)) {
          if (incoming && incoming.peer === id) { try { incoming.close(); } catch (e) {} incoming = null; }
          ended(id, d.k === 'hangup' ? 'hangup' : d.k);
        }
        if (early && early.mc.peer === id) dropEarly();
        return;
      }
      toGame({ t: 'data', peer: id, d });
    });
    conn.on('close', () => {
      if (links.get(id) !== link) return;
      links.delete(id);
      toGame({ t: 'closed', peer: id });
      if (call && call.peer === id) alive(call, id);
      else if (incoming && incoming.peer === id) awaited(incoming, id);
    });
    conn.on('error', (e) => { log('link ' + id + ': ' + e); if (link.pending) failed(id, link); });
  }

  /** How long a link may take to open. */
  const LINK_MS = 12000;

  /** This link came to nothing. A call that waits for it tries again, and then says why it can't be. */
  function failed(id, link) {
    if (links.get(id) !== link || !link.pending) return;
    // They answered, so they are there, but there is no way through to them; or nobody answered at all.
    const pc = link.conn.peerConnection;
    const there = !!(pc && pc.remoteDescription);
    log('link ' + id + ' did not open' + (there ? ', though they answered' : ''));
    drop(id);
    if (callTo !== id) return;
    if (++tries < 3) open(id);
    else { callTo = null; ended(id, there ? 'ice' : 'offline'); }
  }

  function drop(id) {
    const l = links.get(id);
    if (l) { clearTimeout(l.timer); links.delete(id); try { l.conn.close(); } catch (e) {} }
  }

  /**
   * A second way beside the first: what gets lost there is not sent again, so nothing behind it has to wait. For where
   * somebody is right now in a game. Both sides open it without asking, and it is used once something came through;
   * an older version never says anything there, and all goes the first way.
   */
  function quicken(id, link) {
    let ch;
    try {
      ch = link.conn.peerConnection.createDataChannel('quick', { negotiated: true, id: 200, ordered: false, maxRetransmits: 0 });
    } catch (e) { log('no quick way: ' + e); return; }
    link.quick = ch;
    let hellos = 0;
    const hello = () => {
      if (links.get(id) !== link || ch.readyState === 'closed' || hellos++ > 8) return;
      if (ch.readyState === 'open') { try { ch.send('hi'); } catch (e) {} }
      if (!link.quickOk) setTimeout(hello, 700);
    };
    ch.onopen = hello;
    if (ch.readyState === 'open') hello();
    ch.onmessage = (e) => {
      if (links.get(id) !== link || typeof e.data !== 'string' || e.data.length > 4000) return;
      if (!link.quickOk) { link.quickOk = true; log('quick way open'); try { ch.send('hi'); } catch (x) {} }
      if (e.data === 'hi') return;
      let d;
      try { d = JSON.parse(e.data); } catch (x) { return; }
      if (d && d.k === 'sports') toGame({ t: 'data', peer: id, d });
    };
  }

  function sendQuick(id, d) {
    const l = links.get(id);
    if (!l || !l.conn.open) return;
    const ch = l.quick;
    if (l.quickOk && ch && ch.readyState === 'open') {
      // A line that is full: what waits here would be old when it gets there.
      if (ch.bufferedAmount < 6000) { try { ch.send(JSON.stringify(d)); return; } catch (e) {} } else return;
    }
    l.conn.send(d);
  }

  function sendTo(id, d) {
    const l = links.get(id);
    if (l && l.conn.open) { l.conn.send(d); return true; }
    return false;
  }

  // ------------------------------------------------------------ calls

  /**
   * What we ask of the other side's voice: 48 kbit/s (a browser's usual is about 30), and every packet carrying the
   * one before it as well ("red"), so that a packet lost on the way is not heard. Works with older versions too.
   */
  function clearVoice(sdp) {
    sdp = quickPicture(sdp);
    const red = /^a=rtpmap:(\d+) red\/48000\/2/mi.exec(sdp);
    const opus = /^a=rtpmap:(\d+) opus\/48000\/2/mi.exec(sdp);
    if (!opus) return sdp;
    if (red) {
      sdp = sdp.replace(/^(m=audio \d+ \S+ )([\d ]+)/m, (all, head, list) =>
        head + [red[1], ...list.trim().split(' ').filter((n) => n !== red[1])].join(' '));
    }
    return sdp.replace(new RegExp('^(a=fmtp:' + opus[1] + ' )(.*)$', 'm'), (all, head, rest) =>
      head + rest.trim().split(';').filter((x) => !/^(maxaveragebitrate|stereo)=/.test(x)).concat('maxaveragebitrate=48000', 'stereo=0').join(';'));
  }

  /**
   * Names a speed to begin with for every way to code the picture. Left alone the browser guesses a very slow line, and
   * takes half a minute to find out how good it is: until then a call is a blur, or stands still.
   */
  const START = 'x-google-start-bitrate=1500';
  function quickPicture(sdp) {
    if (!/^m=video/m.test(sdp) || sdp.includes('x-google-start-bitrate')) return sdp;
    return sdp.split('\r\n').flatMap((l) => {
      const m = /^a=rtpmap:(\d+) (?:VP8|VP9|H264|AV1)\//.exec(l);
      if (m && !new RegExp('^a=fmtp:' + m[1] + ' ', 'm').test(sdp)) return [l, 'a=fmtp:' + m[1] + ' ' + START];
      return [/^a=fmtp:\d+ .*(?:profile|level|tier)/.test(l) ? l + ';' + START : l];
    }).join('\r\n');
  }
  // What the other side sends decides how we begin, so this works with a friend who has an older version as well.
  const setRemote = RTCPeerConnection.prototype.setRemoteDescription;
  RTCPeerConnection.prototype.setRemoteDescription = function (d, ...rest) {
    return setRemote.call(this, d && d.sdp ? { type: d.type, sdp: quickPicture(d.sdp) } : d, ...rest);
  };

  /**
   * The voice goes first; the picture takes what is left. When that is little, or the device is too slow, the picture gets
   * smaller, but goes on moving: a face that jerks is worse than one that is less sharp.
   */
  function voiceFirst(pc) {
    for (const s of pc.getSenders()) {
      if (!s.track) continue;
      const p = s.getParameters();
      if (!p.encodings || !p.encodings.length) continue;
      const voice = s.track.kind === 'audio';
      p.encodings[0].priority = voice ? 'high' : 'low';
      p.encodings[0].networkPriority = voice ? 'high' : 'low';
      if (!voice) {
        p.encodings[0].maxBitrate = vsize.rate;
        p.degradationPreference = 'maintain-framerate';
      }
      s.setParameters(p).catch((e) => log('call quality: ' + e));
    }
  }

  // ------------------------------------------------------------ which microphone

  const HEADSET = /bluetooth|hands-?free/i;
  const OWN = /built-?in|internal|microphone array/i;
  const micName = (d) => d.label.replace(/^(Default|Communications) - /, '');

  /**
   * The one the player chose; else the computer's usual one. A Bluetooth headset drops to telephone sound (for all it
   * plays, the game too) as soon as its microphone is used, so then the computer's own is taken if it has one.
   */
  async function chooseMic() {
    const all = (await navigator.mediaDevices.enumerateDevices()).filter((d) => d.kind === 'audioinput');
    const real = all.filter((d) => d.deviceId !== 'default' && d.deviceId !== 'communications');
    const usual = all.find((d) => d.deviceId === 'default') || real[0];
    const wanted = cfg.mic && real.find((d) => micName(d) === cfg.mic);
    const own = usual && HEADSET.test(usual.label) && real.find((d) => OWN.test(d.label) && !HEADSET.test(d.label));
    const used = wanted || own || usual;
    // The usual one is listed as "Default - its name", in the computer's language.
    const shown = used && (real.find((d) => d.label && used.label.endsWith(d.label)) || used);
    toGame({ t: 'mics', list: [...new Set(real.map(micName).filter(Boolean))], using: shown ? micName(shown) : '' });
    return used;
  }

  async function openMic() {
    if (farMic) return new MediaStream([farMic.clone()]);
    const audio = { channelCount: 1, echoCancellation: true, noiseSuppression: cfg.noise !== false, autoGainControl: true };
    const d = await chooseMic().catch(() => null);
    if (d && d.deviceId) {
      try {
        return await navigator.mediaDevices.getUserMedia({ audio: { ...audio, deviceId: { exact: d.deviceId } }, video: false });
      } catch (e) { log('microphone: ' + e); }
    }
    return navigator.mediaDevices.getUserMedia({ audio, video: false });
  }

  // The page in Settings: how loud the microphone is now, and four seconds of it played back.
  let trial = null;         // { stream, own, ac, timer }
  let trialWanted = 0;
  let trialRec = null;
  let trialOn = false;       // the page is open

  function trialEnd() {
    trialWanted++;
    if (trialRec) { const r = trialRec; trialRec = null; r.stop(); }
    if (!trial) return;
    const t = trial;
    trial = null;
    clearInterval(t.timer);
    if (t.own) t.stream.getTracks().forEach((x) => x.stop());
    t.ac.close().catch(() => {});
  }

  async function trialStart() {
    trialEnd();
    const mine = trialWanted;
    const own = !local;
    let stream;
    try { stream = own ? await openMic() : local; if (!own) await chooseMic(); } catch (e) { toGame({ t: 'miclevel', v: -1 }); return; }
    if (mine !== trialWanted) { if (own) stream.getTracks().forEach((x) => x.stop()); return; }
    const ac = new AudioContext();
    const look = ac.createAnalyser();
    look.fftSize = 2048;
    ac.createMediaStreamSource(stream).connect(look);
    const x = new Float32Array(look.fftSize);
    const timer = setInterval(() => {
      look.getFloatTimeDomainData(x);
      let sum = 0;
      for (const v of x) sum += v * v;
      const db = 10 * Math.log10(sum / x.length + 1e-10);
      toGame({ t: 'miclevel', v: Math.round(Math.max(0, Math.min(1, (db + 60) / 50)) * 20) / 20 });
    }, 100);
    trial = { stream, own, ac, timer };
  }

  function trialHear() {
    if (!trial || trialRec) return;
    const parts = [];
    const rec = new MediaRecorder(trial.stream, { audioBitsPerSecond: 48000 });
    trialRec = rec;
    let keep = false;
    rec.ondataavailable = (e) => parts.push(e.data);
    rec.onstop = () => {
      if (!keep) { toGame({ t: 'mictest', s: '' }); return; }
      const url = URL.createObjectURL(new Blob(parts, { type: rec.mimeType }));
      const a = new Audio(url);
      const limit = setTimeout(() => rec.stop(), 6000);
      const done = () => { clearTimeout(limit); a.onended = null; URL.revokeObjectURL(url); if (trialRec === rec) trialRec = null; toGame({ t: 'mictest', s: '' }); };
      rec.stop = () => { a.pause(); done(); };
      a.onended = done;
      toGame({ t: 'mictest', s: 'playing' });
      a.play().catch(done);
    };
    rec.start();
    toGame({ t: 'mictest', s: 'recording' });
    setTimeout(() => { if (trialRec === rec && rec.state === 'recording') { keep = true; rec.stop(); } }, 4000);
  }

  // ------------------------------------------------------------ voice messages

  let note = null;          // being recorded: { stream, ac, rec, parts, levels, secs, timer }
  let noteWanted = 0;
  let heard = null;         // being played: { id, a, url, timer }

  function noteDrop() {
    noteWanted++;
    if (!note) return;
    const n = note;
    note = null;
    clearInterval(n.timer);
    n.rec.onstop = null;
    try { n.rec.stop(); } catch (e) {}
    n.stream.getTracks().forEach((t) => t.stop());
    n.ac.close().catch(() => {});
  }

  async function noteRecord(most) {
    noteDrop();
    noteStop();
    const mine = noteWanted;
    let stream;
    try { stream = await openMic(); } catch (e) { log('voice message: ' + e); toGame({ t: 'note', s: 'nomic' }); return; }
    if (mine !== noteWanted) { stream.getTracks().forEach((t) => t.stop()); return; }
    const ac = new AudioContext();
    const look = ac.createAnalyser();
    look.fftSize = 2048;
    ac.createMediaStreamSource(stream).connect(look);
    const rec = new MediaRecorder(stream, { mimeType: 'audio/webm;codecs=opus', audioBitsPerSecond: 32000 });
    const n = note = { stream, ac, rec, parts: [], levels: [], secs: 0 };
    rec.ondataavailable = (e) => n.parts.push(e.data);
    rec.start();
    const x = new Float32Array(look.fftSize);
    n.timer = setInterval(() => {
      if (rec.state !== 'recording') return;
      look.getFloatTimeDomainData(x);
      let sum = 0;
      for (const v of x) sum += v * v;
      const v = Math.round(Math.max(0, Math.min(1, (10 * Math.log10(sum / x.length + 1e-10) + 55) / 45)) * 15);
      n.levels.push(v);
      n.secs = n.levels.length / 10;
      toGame({ t: 'note', s: 'level', secs: n.secs, v: v.toString(16) });
      // Full: it waits to be sent or thrown away.
      if (n.secs >= most) { rec.pause(); stream.getTracks().forEach((t) => { t.enabled = false; }); }
    }, 100);
  }

  function noteFinish(url) {
    const n = note;
    if (!n) return;
    n.rec.onstop = async () => {
      let wave = '';
      const steps = Math.min(40, Math.max(1, n.levels.length));
      for (let i = 0; i < steps; i++) {
        const part = n.levels.slice(Math.floor(i * n.levels.length / steps), Math.max(1, Math.floor((i + 1) * n.levels.length / steps)));
        wave += Math.max(0, ...part).toString(16);
      }
      try { await fetch(url, { method: 'POST', body: new Blob(n.parts) }); } catch (e) { log('voice message: ' + e); }
      toGame({ t: 'note', s: 'done', secs: Math.max(1, n.secs), wave });
    };
    note = null;
    noteWanted++;
    clearInterval(n.timer);
    n.rec.stop();
    n.stream.getTracks().forEach((t) => t.stop());
    n.ac.close().catch(() => {});
  }

  function noteStop() {
    if (!heard) return;
    const h = heard;
    heard = null;
    clearInterval(h.timer);
    h.a.onended = h.a.onerror = null;
    h.a.pause();
    URL.revokeObjectURL(h.url);
    toGame({ t: 'note', s: 'end', id: h.id });
  }

  async function notePlay(id, from) {
    noteStop();
    let url;
    try { url = URL.createObjectURL(await (await fetch(from)).blob()); } catch (e) { toGame({ t: 'note', s: 'end', id }); return; }
    noteStop();
    const a = new Audio(url);
    const h = heard = { id, a, url };
    a.onended = a.onerror = () => { if (heard === h) noteStop(); };
    h.timer = setInterval(() => { if (!a.paused) toGame({ t: 'note', s: 'play', id, at: a.currentTime }); }, 100);
    a.play().catch((e) => { log('voice message: ' + e); if (heard === h) noteStop(); });
  }

  // ------------------------------------------------------------ the recorder app

  let tape = null;          // being recorded: { id, stream, ac, rec, sent, count, timer }
  let tapeWanted = 0;
  let tapeHeard = null;     // being played: { id, a, url, timer }

  function tapeOff(t) {
    clearInterval(t.timer);
    t.stream.getTracks().forEach((x) => x.stop());
    t.ac.close().catch(() => {});
  }

  function tapeDrop() {
    tapeWanted++;
    if (!tape) return;
    const t = tape;
    tape = null;
    t.rec.onstop = t.rec.ondataavailable = null;
    try { t.rec.stop(); } catch (e) {}
    tapeOff(t);
  }

  async function tapeRecord(id, to, most) {
    tapeDrop();
    tapeStop();
    noteDrop();
    noteStop();
    const mine = tapeWanted;
    let stream;
    try { stream = await openMic(); } catch (e) { log('recorder: ' + e); toGame({ t: 'tape', n: id, s: 'nomic' }); return; }
    if (mine !== tapeWanted) { stream.getTracks().forEach((x) => x.stop()); return; }
    const ac = new AudioContext();
    const look = ac.createAnalyser();
    look.fftSize = 2048;
    ac.createMediaStreamSource(stream).connect(look);
    const rec = new MediaRecorder(stream, { mimeType: 'audio/webm;codecs=opus', audioBitsPerSecond: 64000 });
    const t = tape = { id, stream, ac, rec, sent: Promise.resolve(), count: 0 };
    // One after the other: the pieces belong together.
    rec.ondataavailable = (e) => {
      if (e.data.size) t.sent = t.sent.then(() => fetch(to, { method: 'POST', body: e.data })).catch((x) => log('recorder: ' + x));
    };
    rec.onstop = async () => { tapeOff(t); await t.sent; toGame({ t: 'tape', n: id, s: 'done' }); if (tape === t) tape = null; };
    // Unplugged.
    stream.getAudioTracks()[0].onended = () => { if (rec.state !== 'inactive') rec.stop(); };
    rec.start(2000);
    const x = new Float32Array(look.fftSize);
    const from = performance.now();
    let paused = 0;
    let last = from;
    t.timer = setInterval(() => {
      const now = performance.now();
      if (rec.state !== 'recording') { paused += now - last; last = now; return; }
      last = now;
      look.getFloatTimeDomainData(x);
      let sum = 0;
      for (const v of x) sum += v * v;
      const v = Math.round(Math.max(0, Math.min(1, (10 * Math.log10(sum / x.length + 1e-10) + 55) / 45)) * 15).toString(16);
      // A busy page comes late now and then: as many as there should be by now.
      const due = Math.floor((now - from - paused) / 100);
      while (t.count < due && t.count < most * 10) { t.count++; toGame({ t: 'tape', n: id, s: 'level', v }); }
    }, 100);
  }

  function tapePause(on) {
    if (!tape) return;
    if (on && tape.rec.state === 'recording') tape.rec.pause();
    if (!on && tape.rec.state === 'paused') tape.rec.resume();
    tape.stream.getTracks().forEach((x) => { x.enabled = !on; });
  }

  function tapeFinish() {
    tapeWanted++;
    if (tape && tape.rec.state !== 'inactive') tape.rec.stop();
  }

  function tapeStop() {
    if (!tapeHeard) return;
    const h = tapeHeard;
    tapeHeard = null;
    clearInterval(h.timer);
    h.a.onended = h.a.onerror = null;
    h.a.pause();
    URL.revokeObjectURL(h.url);
  }

  async function tapePlay(id, from, speed) {
    tapeStop();
    noteStop();
    const end = () => toGame({ t: 'tape', n: id, s: 'end' });
    const h = tapeHeard = { id, a: new Audio(), url: '' };
    h.a.playbackRate = h.a.defaultPlaybackRate = speed;
    try { h.url = URL.createObjectURL(await (await fetch(from)).blob()); } catch (e) { if (tapeHeard === h) { tapeHeard = null; end(); } return; }
    if (tapeHeard !== h) { URL.revokeObjectURL(h.url); return; }
    h.a.src = h.url;
    h.a.onended = h.a.onerror = () => { if (tapeHeard === h) { tapeStop(); end(); } };
    h.timer = setInterval(() => { if (!h.a.paused) toGame({ t: 'tape', n: id, s: 'at', at: h.a.currentTime }); }, 100);
    if (!h.still) h.a.play().catch((e) => { log('recorder: ' + e); if (tapeHeard === h && !h.still) { tapeStop(); end(); } });
  }

  function tapeStill(on) {
    if (!tapeHeard) return;
    tapeHeard.still = on;
    if (on) tapeHeard.a.pause(); else if (tapeHeard.url) tapeHeard.a.play().catch((e) => log('recorder: ' + e));
  }

  function tapeSpeed(to) {
    if (tapeHeard) tapeHeard.a.playbackRate = tapeHeard.a.defaultPlaybackRate = to;
  }

  // ------------------------------------------------------------ videos of the camera app

  // An MP4 file, as small as one can be: one track of pictures (H.264), one of sound.
  const bytes = (...parts) => {
    const all = parts.map((p) => typeof p === 'string' ? Uint8Array.from(p, (c) => c.charCodeAt(0)) : p instanceof Uint8Array ? p : Uint8Array.from(p));
    const out = new Uint8Array(all.reduce((n, p) => n + p.length, 0));
    let at = 0;
    for (const p of all) { out.set(p, at); at += p.length; }
    return out;
  };
  const u32 = (...v) => { const b = new Uint8Array(v.length * 4); const d = new DataView(b.buffer); v.forEach((x, i) => d.setUint32(i * 4, x)); return b; };
  const u16 = (...v) => { const b = new Uint8Array(v.length * 2); const d = new DataView(b.buffer); v.forEach((x, i) => d.setUint16(i * 2, x)); return b; };
  const box = (type, ...parts) => { const body = bytes(...parts); return bytes(u32(body.length + 8), type, body); };
  const MATRIX = u32(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000);

  /** track: { kind, scale, entry, samples: [{ data, dur, key }], w, h } */
  function mp4(tracks) {
    const secs = (t) => t.samples.reduce((n, x) => n + x.dur, 0) / t.scale;
    const total = Math.round(Math.max(...tracks.map(secs)) * 1000);
    const trak = (t, id, offsets) => {
      const video = t.kind === 'vide';
      const dur = t.samples.reduce((n, x) => n + x.dur, 0);
      const runs = [];
      for (const x of t.samples) {
        const last = runs[runs.length - 1];
        if (last && last[1] === x.dur) last[0]++; else runs.push([1, x.dur]);
      }
      const keys = t.samples.flatMap((x, i) => x.key ? [i + 1] : []);
      return box('trak',
        box('tkhd', u32(3, 0, 0, id, 0, Math.round(dur / t.scale * 1000), 0, 0), u16(0, 0, video ? 0 : 0x100, 0), MATRIX, u32((t.w || 0) << 16, (t.h || 0) << 16)),
        box('mdia',
          box('mdhd', u32(0, 0, 0, t.scale, dur), u16(0x55c4, 0)),
          box('hdlr', u32(0, 0), t.kind, u32(0, 0, 0), video ? 'Video' : 'Sound', [0]),
          box('minf',
            video ? box('vmhd', u32(1, 0, 0)) : box('smhd', u32(0, 0)),
            box('dinf', box('dref', u32(0, 1), box('url ', u32(1)))),
            box('stbl',
              box('stsd', u32(0, 1), t.entry),
              box('stts', u32(0, runs.length), u32(...runs.flat())),
              video ? box('stss', u32(0, keys.length), u32(...keys)) : [],
              box('stsc', u32(0, 1, 1, 1, 1)),
              box('stsz', u32(0, 0, t.samples.length), u32(...t.samples.map((x) => x.data.length))),
              box('co64', u32(0, offsets.length), u32(...offsets.flatMap((o) => [Math.floor(o / 2 ** 32), o >>> 0])))))));
    };
    const ftyp = box('ftyp', 'isom', u32(0x200), 'isomiso2avc1mp41');
    // Pictures and sound that belong together lie next to each other.
    const order = tracks.flatMap((t, k) => { let at = 0; return t.samples.map((x, i) => { const o = { k, i, at: at / t.scale }; at += x.dur; return o; }); }).sort((a, b) => a.at - b.at || a.k - b.k);
    const moov = (base) => {
      const offsets = tracks.map((t) => new Array(t.samples.length));
      let at = base;
      for (const o of order) { offsets[o.k][o.i] = at; at += tracks[o.k].samples[o.i].data.length; }
      return box('moov',
        box('mvhd', u32(0, 0, 0, 1000, total, 0x10000), u16(0x100, 0), u32(0, 0), MATRIX, u32(0, 0, 0, 0, 0, 0, tracks.length + 1)),
        ...tracks.map((t, k) => trak(t, k + 1, offsets[k])));
    };
    const size = order.reduce((n, o) => n + tracks[o.k].samples[o.i].data.length, 0);
    const head = ftyp.length + moov(0).length + 16;
    return new Blob([ftyp, moov(head), u32(1), 'mdat', u32(Math.floor((size + 16) / 2 ** 32), (size + 16) >>> 0), ...order.map((o) => tracks[o.k].samples[o.i].data)], { type: 'video/mp4' });
  }

  function videoEntry(w, h, config) {
    return box('avc1', u32(0), u16(0, 1), u32(0, 0, 0, 0), u16(w, h), u32(0x480000, 0x480000, 0), u16(1), new Uint8Array(32), u16(24, 0xffff), box('avcC', config), box('colr', 'nclx', u16(1, 1, 6), [0]));
  }

  function soundEntry(opus, rate, config) {
    const head = [u32(0), u16(0, 1), u32(0, 0), u16(2, 16, 0, 0), u32(rate * 65536 >>> 0)];
    if (opus) {
      // What the browser tells is the head of an Ogg file: the same facts, numbers the other way round.
      const d = new DataView(config.buffer, config.byteOffset);
      return box('Opus', ...head, box('dOps', [0, config[9]], u16(d.getUint16(10, true)), u32(d.getUint32(12, true)), u16(d.getUint16(16, true)), [0]));
    }
    const tag = (t, ...parts) => { const b = bytes(...parts); return bytes([t, 0x80, 0x80, 0x80, b.length], b); };
    return box('mp4a', ...head, box('esds', u32(0), tag(3, u16(2), [0], tag(4, [0x40, 0x15, 0, 0, 0], u32(160000, 128000), tag(5, config)), tag(6, [2]))));
  }

  let film = null;          // { w, h, fps, enc, chunks, config, queue, waiting, error }

  async function filmStart(w, h, fps, bitrate, mic) {
    filmDrop();
    const f = film = { w, h, fps, chunks: [], config: null, waiting: 0, error: null, count: 0, got: 0, queue: null, from: performance.now(), voices: [], voice: null };
    if (mic) filmMic(true);
    f.queue = (async () => {
      let config = null;
      for (const codec of ['avc1.64002a', 'avc1.4d002a', 'avc1.640028', 'avc1.4d0028', 'avc1.42e028', 'avc1.42001f']) {
        const c = { codec, width: w, height: h, bitrate, framerate: fps, latencyMode: 'realtime', avc: { format: 'avc' } };
        if ((await VideoEncoder.isConfigSupported(c).catch(() => ({}))).supported) { config = c; break; }
      }
      if (!config) throw new Error('no H.264 encoder');
      f.enc = new VideoEncoder({
        output: (chunk, meta) => {
          if (meta && meta.decoderConfig && meta.decoderConfig.description) {
            const d = meta.decoderConfig.description;
            f.config = f.config || new Uint8Array(d.buffer ? d.buffer.slice(d.byteOffset, d.byteOffset + d.byteLength) : d.slice(0));
          }
          const data = new Uint8Array(chunk.byteLength);
          chunk.copyTo(data);
          f.chunks.push({ data, at: chunk.timestamp, key: chunk.type === 'key' });
        },
        error: (e) => { f.error = e; },
      });
      f.enc.configure(config);
    })().catch((e) => { f.error = e; });
  }

  /** A picture (I420) of the camera; they are encoded one after the other. */
  function filmFrame(b, w, h, at) {
    const f = film;
    // Too slow for this computer: rather fewer pictures than a longer and longer queue.
    if (!f) return;
    f.got++;
    if (f.error || f.waiting > 24) return;
    f.waiting++;
    const frame = new VideoFrame(b, { format: 'I420', codedWidth: w, codedHeight: h, timestamp: at, colorSpace: { matrix: 'smpte170m', primaries: 'bt709', transfer: 'bt709', fullRange: false } });
    f.queue = f.queue.then(async () => {
      if (f.error || !f.enc) return;
      while (f.enc.encodeQueueSize > 6 && f.enc.state === 'configured') await new Promise((ok) => { const t = setTimeout(ok, 50); f.enc.addEventListener('dequeue', () => { clearTimeout(t); ok(); }, { once: true }); });
      f.enc.encode(frame, { keyFrame: f.count++ % (f.fps * 2) === 0 });
    }).catch((e) => { f.error = e; }).finally(() => { frame.close(); f.waiting--; });
  }

  let pipeFrom = '';
  /** The game's pictures: all in one answer that never ends, each with a head of 32 bytes (PagePipe.java). */
  async function pipe(from) {
    if (pipeFrom === from) return;
    pipeFrom = from;
    while (pipeFrom === from) {
      try {
        const r = (await fetch(from)).body.getReader();
        const head = new Uint8Array(32);
        const said = new DataView(head.buffer);
        let got = 0;
        let all = new Uint8Array(0);
        let size = 0;
        for (;;) {
          const { value: v, done } = await r.read();
          if (done) break;
          for (let i = 0; i < v.length;) {
            const to = got < 32 ? head : all;
            const at = got < 32 ? got : got - 32;
            const n = Math.min(v.length - i, (got < 32 ? 32 : size) - at);
            to.set(n === v.length ? v : v.subarray(i, i + n), at);
            i += n;
            got += n;
            if (got === 32) { size = said.getInt32(0, true) - 28; if (all.length < size) all = new Uint8Array(size); }
            if (got < 32 || got < 32 + size) continue;
            got = 0;
            try { picture(said.getInt32(4, true), all.subarray(0, size), said.getInt32(8, true), said.getInt32(12, true), said.getFloat64(16, true)); } catch (e) { log('picture: ' + e); }
          }
        }
      } catch (e) { /* the game closes, or begins anew */ }
      await new Promise((ok) => setTimeout(ok, 300));
    }
  }
  /** The bytes are only good until this returns. */
  function picture(kind, b, w, h, at) {
    if (kind === 0) window.ppr.picture(b, w, h, at);
    else if (kind === 2) filmFrame(b, w, h, at);
    else if (vtrack && camOn) show(b, w, h, at);
  }

  /** The player's voice, from here on or no longer. The microphone is only open while it is on. */
  async function filmMic(on) {
    const f = film;
    if (!f) return;
    if (f.voice) { f.voice.end(); f.voice = null; }
    if (!on) return;
    const v = f.voice = { at: 0, parts: [], done: null, rec: null, ended: false, end() { v.ended = true; if (v.rec && v.rec.state !== 'inactive') v.rec.stop(); } };
    let tracks = [];
    try {
      // In a call its own microphone, whether they hear it or not.
      const stream = local ? new MediaStream(local.getAudioTracks().map((t) => t.clone())) : cfg.testTone && !farMic ? toneMic() : await openMic();
      tracks = stream.getTracks();
      tracks.forEach((t) => { t.enabled = true; });
      if (v.ended) { tracks.forEach((t) => t.stop()); return; }
      const rec = v.rec = new MediaRecorder(stream, { audioBitsPerSecond: 128000 });
      v.done = new Promise((ok) => { rec.onstop = () => { tracks.forEach((t) => t.stop()); ok(); }; });
      rec.ondataavailable = (e) => { if (e.data.size) v.parts.push(e.data); };
      rec.onstart = () => { v.at = (performance.now() - f.from) / 1000; };
      rec.start();
      f.voices.push(v);
    } catch (e) {
      tracks.forEach((t) => t.stop());
      log('no voice in the video: ' + e);
      if (f.voice === v) { f.voice = null; toGame({ t: 'film', s: 'nomic' }); }
    }
  }

  /** The game's sound with the voice in it: 16 bit, left and right. */
  async function filmMix(pcm, rate, secs, voices) {
    const n = Math.round(secs * rate);
    const all = new Float32Array(n * 2);
    // While somebody speaks the game is a little softer.
    const soft = voices.length ? 0.75 : 1;
    for (let i = Math.min(pcm.length, all.length) - 1; i >= 0; i--) all[i] = pcm[i] / 32768 * soft;
    for (const v of voices) {
      await v.done;
      if (!v.parts.length) continue;
      const b = await new OfflineAudioContext(1, 1, rate).decodeAudioData(await new Blob(v.parts).arrayBuffer());
      const d = b.getChannelData(0);
      const at = Math.max(0, Math.round(v.at * rate));
      for (let i = 0; i < d.length && at + i < n; i++) {
        // No click at either end.
        const x = d[i] * 1.2 * Math.min(1, i / 400, (d.length - i) / 400);
        all[(at + i) * 2] += x;
        all[(at + i) * 2 + 1] += x;
      }
    }
    const out = new Int16Array(all.length);
    for (let i = 0; i < all.length; i++) {
      const a = Math.abs(all[i]);
      out[i] = Math.sign(all[i]) * (a > 0.8 ? 0.8 + 0.2 * (1 - Math.exp((0.8 - a) / 0.2)) : a) * 32767;
    }
    return out;
  }

  function filmDrop() {
    const f = film;
    film = null;
    if (f && f.voice) f.voice.end();
    if (f && f.enc && f.enc.state !== 'closed') f.enc.close();
  }

  async function filmSound(url, rate, secs, voices) {
    let pcm = url ? new Int16Array(await (await fetch(url)).arrayBuffer()) : new Int16Array(0);
    if (voices.length) {
      try { pcm = await filmMix(pcm, rate, secs, voices); } catch (e) { log('video without the voice: ' + e); if (!url) throw e; }
    }
    const n = pcm.length / 2;
    let opus = false;
    let config = { codec: 'mp4a.40.2', sampleRate: rate, numberOfChannels: 2, bitrate: 128000 };
    if (!(await AudioEncoder.isConfigSupported(config).catch(() => ({}))).supported) { opus = true; config = { ...config, codec: 'opus', sampleRate: 48000 }; }
    let from = pcm;
    let count = n;
    if (opus) {
      const ac = new OfflineAudioContext(2, Math.ceil(n * 48000 / rate), 48000);
      const b = ac.createBuffer(2, n, rate);
      for (let c = 0; c < 2; c++) { const d = b.getChannelData(c); for (let i = 0; i < n; i++) d[i] = pcm[i * 2 + c] / 32768; }
      const src = ac.createBufferSource();
      src.buffer = b; src.connect(ac.destination); src.start();
      const r = await ac.startRendering();
      count = r.length;
      from = new Int16Array(count * 2);
      for (let c = 0; c < 2; c++) { const d = r.getChannelData(c); for (let i = 0; i < count; i++) from[i * 2 + c] = Math.max(-1, Math.min(1, d[i])) * 32767; }
    }
    const samples = [];
    let about = null;
    let error = null;
    const enc = new AudioEncoder({
      output: (chunk, meta) => {
        if (meta && meta.decoderConfig && meta.decoderConfig.description && !about) {
          const d = meta.decoderConfig.description;
          about = new Uint8Array(d.buffer ? d.buffer.slice(d.byteOffset, d.byteOffset + d.byteLength) : d.slice(0));
        }
        const data = new Uint8Array(chunk.byteLength);
        chunk.copyTo(data);
        samples.push({ data, dur: opus ? Math.round((chunk.duration || 20000) * 48 / 1000) : 1024, key: true });
      },
      error: (e) => { error = e; },
    });
    enc.configure(config);
    const step = 4096;
    for (let i = 0; i < count; i += step) {
      const k = Math.min(step, count - i);
      const a = new AudioData({ format: 's16', sampleRate: config.sampleRate, numberOfFrames: k, numberOfChannels: 2, timestamp: Math.round(i * 1e6 / config.sampleRate), data: from.subarray(i * 2, (i + k) * 2) });
      enc.encode(a);
      a.close();
    }
    await enc.flush();
    enc.close();
    if (error || !samples.length || !about) throw error || new Error('no sound came out');
    return { kind: 'soun', scale: config.sampleRate, samples, entry: soundEntry(opus, config.sampleRate, about) };
  }

  async function filmEnd(soundUrl, rate, to, pictures) {
    const f = film;
    try {
      if (!f) throw new Error('nothing was recorded');
      if (f.voice) { f.voice.end(); f.voice = null; }
      // The last ones come by another way than this word, and may still be on it.
      for (let i = 0; i < 200 && f.got < pictures && film === f; i++) await new Promise((ok) => setTimeout(ok, 10));
      if (film === f) film = null;
      await f.queue;
      if (f.error) throw f.error;
      await f.enc.flush();
      f.enc.close();
      if (f.error || !f.chunks.length || !f.config) throw f.error || new Error('no pictures came out');
      const scale = 90000;
      // The first picture stands from the very beginning, where the sound begins as well.
      const at = f.chunks.map((c, i) => i ? Math.round(c.at * scale / 1e6) : 0);
      const samples = f.chunks.map((c, i) => ({ data: c.data, key: c.key, dur: i + 1 < at.length ? Math.max(1, at[i + 1] - at[i]) : Math.round(scale / f.fps) }));
      const tracks = [{ kind: 'vide', scale, samples, w: f.w, h: f.h, entry: videoEntry(f.w, f.h, f.config) }];
      const secs = samples.reduce((n, x) => n + x.dur, 0) / scale;
      if (soundUrl || f.voices.length) {
        try { tracks.push(await filmSound(soundUrl, rate, secs, f.voices)); } catch (e) { log('video without sound: ' + e); }
      }
      const r = await fetch(to, { method: 'POST', body: mp4(tracks) });
      if (!r.ok) throw new Error('not taken: ' + r.status);
      toGame({ t: 'film', s: 'done', secs });
    } catch (e) {
      toGame({ t: 'film', s: 'error', m: String(e) });
    }
  }

  let clip = null;          // being played: { n, v, url, timer }

  function clipStop() {
    if (!clip) return;
    const c = clip;
    clip = null;
    clearInterval(c.timer);
    c.v.pause();
    c.v.removeAttribute('src');
    c.v.load();
    URL.revokeObjectURL(c.url);
  }

  async function clipPlay(n, from, to) {
    clipStop();
    noteStop();
    const url = URL.createObjectURL(await (await fetch(from)).blob());
    clipStop();
    const v = document.createElement('video');
    const c = clip = { n, v, url };
    const say = (s) => { if (clip === c) toGame({ t: 'clip', n, s, at: v.currentTime || 0, of: Number.isFinite(v.duration) ? v.duration : 0 }); };
    v.playsInline = true;
    let shown = -1;
    let told = 0;
    let under = 0;
    // Looks often: a picture is there whenever the browser has decoded one, at a time of its own.
    const show = () => {
      if (clip !== c || under > 3 || v.readyState < 2 || v.seeking) return;
      const f = new VideoFrame(v);
      if (f.timestamp === shown) { f.close(); return; }
      shown = f.timestamp;
      under++;
      giveFrame(f, to).catch(() => {}).finally(() => { under--; });
      if (performance.now() - told > 200) { told = performance.now(); say('at'); }
    };
    v.onended = () => say('end');
    v.onerror = () => say('error');
    v.onloadeddata = () => say('at');
    v.src = url;
    c.timer = setInterval(show, 5);
    v.play().catch((e) => { log('video: ' + e); });
  }

  /** Another microphone (or other handling of it), in the middle of a call too. */
  async function changeMic(far) {
    if (local && (far || !cfg.testTone)) {
      const old = local;
      const now = await (cfg.testTone && !farMic ? toneMic() : openMic());
      if (local !== old) { now.getTracks().forEach((t) => t.stop()); return; }
      local = now;
      const track = now.getAudioTracks()[0];
      gate();
      const pc = call && call.peerConnection;
      const s = pc && pc.getSenders().find((x) => x.track && x.track.kind === 'audio');
      if (s) await s.replaceTrack(track);
      if (mesh) for (const one of mesh.with.values()) await meshTrack(one);
      old.getTracks().forEach((t) => t.stop());
    }
    if (trialOn) await trialStart();
  }

  // The app on a real phone may take the place of the microphone, of the camera and of the loudspeaker (remote.js).
  let farMic = null;        // its microphone: a track
  let farEar = null;        // gets the other side's voice
  let farCam = null;        // our copy of its camera's track, while that is what we send

  function sender(kind) {
    const pc = call && call.peerConnection;
    return pc && pc.getSenders().find((x) => x.track && x.track.kind === kind);
  }

  /** Hands one decoded picture to the game, in the way FriendPicture.java reads; also for remote.js. */
  window.ppFrame = (frame, to) => giveFrame(frame, to);
  window.ppCall = {
    mic(track, ear) {
      farMic = track;
      farEar = ear;
      hear();
      if (local) changeMic(true).catch((e) => log('microphone: ' + e));
    },
    cam(track) {
      const s = sender('video');
      const old = farCam;
      farCam = track && callPeer ? track.clone() : null;
      gate();
      if (s && (farCam || vtrack)) s.replaceTrack(farCam || vtrack).catch((e) => log('camera: ' + e));
      if (old) old.stop();
    },
  };

  /**
   * As loud as a voice can be without breaking up: a quiet one is lifted a lot, a loud one hardly, and a limit catches what
   * would be too much. So nobody needs a volume of its own for calls. The app on the real phone uses it as well.
   */
  window.ppLouder = (ac, from) => {
    const lift = ac.createGain();
    const even = ac.createDynamicsCompressor();
    const more = ac.createGain();
    const limit = ac.createDynamicsCompressor();
    lift.gain.value = 3;
    even.threshold.value = -30; even.knee.value = 10; even.ratio.value = 6; even.attack.value = 0.004; even.release.value = 0.25;
    more.gain.value = 1.4;
    limit.threshold.value = -5; limit.knee.value = 0; limit.ratio.value = 20; limit.attack.value = 0.001; limit.release.value = 0.12;
    from.connect(lift); lift.connect(even); even.connect(more); more.connect(limit);
    return limit;
  };

  let plain = null;         // their voice as it comes
  let louder = null;        // the sound machine that makes it louder
  /** Plays their voice there, louder; as it comes where that does not work. */
  function loudly(el, stream) {
    plain = stream;
    if (louder) { louder.close().catch(() => {}); louder = null; }
    el.srcObject = stream;
    if (!stream || !stream.getAudioTracks().length) return;
    try {
      const ac = louder = new AudioContext({ latencyHint: 'interactive' });
      const to = ac.createMediaStreamDestination();
      window.ppLouder(ac, ac.createMediaStreamSource(stream)).connect(to);
      ac.resume().then(() => {
        if (louder !== ac || ac.state !== 'running') return;
        el.srcObject = to.stream;
        el.play().catch(() => {});
      }, () => {});
    } catch (e) { log('louder: ' + e); }
  }

  /** Their voice is heard in one place only. */
  function hear() {
    const v = voice();
    v.muted = !!farEar;
    // It makes them as loud as it needs by itself.
    const t = plain && plain.getAudioTracks()[0];
    if (farEar) farEar(t || null);
  }

  async function mic() {
    if (!local && cfg.testTone && !farMic) local = toneMic();
    if (!local) {
      // Without a microphone one can still listen, and be seen.
      local = await openMic().catch((e) => {
        log('microphone: ' + e);
        toGame({ t: 'nomic' });
        return silence();
      });
    }
    gate();
    return local;
  }

  /** Tester only: a quiet 330 Hz tone instead of a microphone. */
  function toneMic() {
    const ac = new AudioContext();
    const osc = ac.createOscillator();
    const gain = ac.createGain();
    gain.gain.value = 0.05;
    osc.frequency.value = 330;
    const dest = ac.createMediaStreamDestination();
    osc.connect(gain); gain.connect(dest); osc.start();
    return dest.stream;
  }

  function silence() {
    const ac = new AudioContext();
    const stream = ac.createMediaStreamDestination().stream;
    const track = stream.getAudioTracks()[0];
    const stop = track.stop.bind(track);
    track.stop = () => { stop(); ac.close().catch(() => {}); };
    return stream;
  }

  function stopMic() {
    if (local) { local.getTracks().forEach((t) => t.stop()); local = null; }
    if (vtrack) { vtrack.stop(); vtrack = null; vwriter = null; }
    if (farCam) { farCam.stop(); farCam = null; }
    if (pattern) { clearInterval(pattern); pattern = null; }
    camOn = false;
  }

  /** Mic plus our video track (off until the camera is on). */
  async function media() {
    const audio = await mic();
    if (!vcanvas) {
      vcanvas = document.createElement('canvas');
      vcanvas.width = vsize.w;
      vcanvas.height = vsize.h;
      vctx = vcanvas.getContext('2d');
    }
    if (!vtrack) {
      vctx.fillStyle = '#000';
      vctx.fillRect(0, 0, vcanvas.width, vcanvas.height);
      if (window.MediaStreamTrackGenerator && !cfg.testPattern) {
        vtrack = new MediaStreamTrackGenerator({ kind: 'video' });
        vwriter = vtrack.writable.getWriter();
      } else {
        // Each picture goes out when it is drawn: by a clock of the browser's own they would be uneven.
        vtrack = vcanvas.captureStream(0).getVideoTracks()[0];
        drawn();
      }
    }
    gate();
    if (cfg.testPattern && !pattern) pattern = setInterval(drawPattern, 33);
    return new MediaStream([...audio.getAudioTracks(), farCam || vtrack]);
  }

  /** The canvas has a new picture. */
  function drawn() {
    if (vtrack && vtrack.requestFrame) vtrack.requestFrame();
  }

  /** One of our pictures, brightness and colours apart as a video has them, goes out. */
  function show(b, w, h, at) {
    const frame = new VideoFrame(b, { format: 'I420', codedWidth: w, codedHeight: h, timestamp: at, colorSpace: { matrix: 'smpte170m', primaries: 'bt709', transfer: 'bt709', fullRange: false } });
    if (vwriter) { vwriter.write(frame).catch(() => {}); return; }
    // Of another size: the quality was changed just now, the next one fits.
    if (vcanvas.width === w && vcanvas.height === h) { vctx.drawImage(frame, 0, 0); drawn(); }
    frame.close();
  }

  /** Tester only: a moving picture instead of game frames. */
  function drawPattern() {
    if (!vctx || !camOn) return;
    const t = performance.now() / 1000;
    vctx.fillStyle = 'hsl(' + ((t * 40) % 360) + ',60%,45%)';
    vctx.fillRect(0, 0, vcanvas.width, vcanvas.height);
    vctx.fillStyle = '#fff';
    vctx.beginPath();
    vctx.arc(135 + Math.sin(t * 2) * 90, 240 + Math.cos(t * 1.5) * 160, 34, 0, Math.PI * 2);
    vctx.fill();
    vctx.font = 'bold 28px sans-serif';
    vctx.fillText('TEST ' + t.toFixed(1), 40, 60);
    drawn();
  }

  function setCam(on) {
    camOn = !!on;
    gate();
    if (callPeer) sendTo(callPeer, { k: 'cam', on: camOn });
  }

  async function startCall(id, video) {
    callTo = null;
    const mine = ++placed;
    const bound = !!(links.get(id) && links.get(id).bound);
    try {
      camOn = !!video;
      const stream = await media();
      if (placed !== mine || callPeer !== id) { unused(); return; } // hung up meanwhile
      const mc = peer.call(id, stream, { metadata: { video: !!video }, sdpTransform: clearVoice });
      if (!mc) throw new Error('not online');
      mc.bound = bound;
      watch(mc, id);
    } catch (e) {
      log('call: ' + e);
      if (placed === mine && callPeer === id) ended(id, 'error');
    }
  }

  /** The microphone opened too late, for a call that is over: let go of it, unless the next one has it already. */
  function unused() {
    if (!callPeer && !call && !mesh) stopMic();
  }

  function dropEarly() {
    const mc = early.mc;
    clearTimeout(early.timer);
    early = null;
    try { mc.close(); } catch (e) {}
  }

  function ring(mc) {
    const id = mc.peer;
    if (mc.metadata && mc.metadata.group !== undefined) { meshKnock(mc); return; }
    const l = links.get(id);
    if (l && l.only) { try { mc.close(); } catch (e) {} return; }
    if (!l || !l.verified) {
      // The offer comes through the server and can beat the check on the data link: wait for it a moment. No link at
      // all: it broke on this side only, and they do not know it yet.
      if (!early) {
        early = { mc, timer: setTimeout(() => { if (early && early.mc === mc) dropEarly(); }, 10000) };
        if (!l && !stranger(id)) open(id);
        return;
      }
      try { mc.close(); } catch (e) {}
      return;
    }
    if (call || incoming || callPeer || mesh) { sendTo(id, { k: 'busy' }); try { mc.close(); } catch (e) {} return; }
    incoming = mc;
    mc.bound = l.bound;
    muted = false; // as the game has it for every new call
    callPeer = id;
    // The game rings: with one of its own sounds, which the player picks in Settings.
    toGame({ t: 'incoming', peer: id, video: !!(mc.metadata && mc.metadata.video) });
    mc.on('close', () => {
      if (incoming === mc) { incoming = null; ended(id, 'missed'); }
      else if (answering === mc) ended(id, 'hangup');
    });
  }

  /**
   * The other side's voice. It has a player of its own: one that also has the picture waits for the first frame before
   * it plays anything, so with the camera off nobody would hear a word.
   */
  function voice() {
    let el = document.getElementById('voice');
    if (!el) {
      el = document.createElement('audio');
      el.id = 'voice';
      el.autoplay = true;
      document.body.appendChild(el);
    }
    return el;
  }

  // A call has an encryption of its own, set up by way of the server. So each side says over the link that was checked
  // which certificate it uses there, and until that fits what is seen, no sound or picture leaves or is played.

  /** How long the other side may take to say so. */
  const CONFIRM_MS = 10000;

  /** Lets our sound and picture out, as far as the player and the check allow. */
  function gate() {
    const ok = !call || call.safe;
    if (local) local.getAudioTracks().forEach((t) => { t.enabled = !muted && ok; });
    if (vtrack) vtrack.enabled = camOn && ok;
    if (farCam) farCam.enabled = camOn && ok;
    if (mesh) for (const one of mesh.with.values()) one.track.enabled = !muted && !!one.mc.safe;
  }

  function tellPrint(mc, id) {
    const l = links.get(id);
    const fp = mc.peerConnection && print(mc.peerConnection.localDescription);
    if (!mc.bound || !fp || !l || mc.toldOn === l) return;
    if (sendTo(id, { k: 'callfp', cid: mc.connectionId, fp })) mc.toldOn = l;
  }

  function confirm(mc, id) {
    if (call !== mc) return;
    const l = links.get(id);
    const pc = mc.peerConnection;
    const said = !mc.safe && l && l.verified && l.bound && l.prints.get(mc.connectionId);
    if (said && pc && pc.remoteDescription) {
      if (said !== print(pc.remoteDescription)) {
        log('call ' + id + ': somebody else is on the line');
        sendTo(id, { k: 'hangup' });
        ended(id, 'error');
        return;
      }
      mc.safe = true;
      gate();
    }
    if (mc.safe && mc.remote && !mc.begun) { mc.begun = true; begin(mc, id, mc.remote); }
  }

  function follow(mc, id) {
    const pc = mc.peerConnection;
    if (!pc || mc.followed) return;
    mc.followed = true;
    pc.addEventListener('signalingstatechange', () => { if (call === mc) { tellPrint(mc, id); confirm(mc, id); } });
    pc.addEventListener('iceconnectionstatechange', () => {
      if (call === mc && pc.iceConnectionState === 'failed') ended(id, 'ice');
    });
  }

  function watch(mc, id) {
    call = mc;
    mc.safe = !mc.bound;
    gate();
    mc.on('stream', (remote) => {
      if (call !== mc) return;
      if (!mc.remote && !mc.safe) setTimeout(() => {
        if (call !== mc || mc.safe) return;
        log('call ' + id + ': not confirmed');
        sendTo(id, { k: 'hangup' });
        ended(id, 'error');
      }, CONFIRM_MS);
      mc.remote = remote;
      if (mc.begun) begin(mc, id, remote);
      else confirm(mc, id);
    });
    mc.on('close', () => { if (call === mc) ended(id, 'hangup'); });
    mc.on('error', (e) => { if (call === mc) ended(id, e && e.type === 'negotiation-failed' ? 'ice' : 'error'); });
    follow(mc, id);
  }

  const LOOK_MS = 3000;

  /**
   * The link broke in the middle of a call. That may be all, or their game is gone without a word: then nothing of the
   * call arrives any more either. The browser itself may take a minute to notice.
   */
  function alive(mc, id) {
    let had = -1;
    let silent = 0;
    let fine = 0;
    const look = async () => {
      if (call !== mc) return;
      let got = 0;
      try { for (const x of (await mc.peerConnection.getStats()).values()) if (x.type === 'inbound-rtp') got += x.packetsReceived || 0; } catch (e) {}
      if (call !== mc) return;
      if (got > had) { silent = 0; fine++; } else { silent++; fine = 0; }
      had = got;
      if (silent >= 3) { log('call ' + id + ': they are gone'); ended(id, 'hangup'); }
      else if (fine < 10) setTimeout(look, LOOK_MS);
    };
    look();
  }

  /** The link broke while they ring here: unless it is back soon, nobody is there to be answered. */
  function awaited(mc, id) {
    let turns = 0;
    const look = () => {
      if (incoming !== mc || links.get(id) && links.get(id).verified) return;
      if (++turns > 3) {
        incoming = null;
        try { mc.close(); } catch (e) {}
        ended(id, 'missed');
      } else setTimeout(look, LOOK_MS);
    };
    look();
    // It may only have been the way through the server that is gone.
    open(id);
  }

  // ------------------------------------------------------------ their picture, for the game

  let framesTo = '';        // where the game wants it
  let reading = null;       // { track, to, reader }
  let frameNo = 0;

  /** Hands every picture of the call's video to the game as it is decoded, while the game wants them. */
  function giveFrames() {
    const track = framesTo && call && call.begun && call.remote.getVideoTracks()[0];
    if (reading && reading.track === track && reading.to === framesTo) return;
    if (reading) { reading.reader.cancel().catch(() => {}); reading = null; }
    if (!track) return;
    if (!window.MediaStreamTrackProcessor) { toGame({ t: 'noframes' }); return; }
    const r = { track, to: framesTo, reader: new MediaStreamTrackProcessor({ track, maxBufferSize: 1 }).readable.getReader() };
    reading = r;
    readFrames(r).catch((e) => {
      if (reading !== r) return;
      log('their picture: ' + e);
      toGame({ t: 'noframes' });
    });
  }

  async function readFrames(r) {
    let under = 0;
    let bad = 0;
    for (;;) {
      const { done, value } = await r.reader.read();
      if (done || reading !== r) { if (value) value.close(); return; }
      // The game is behind: a newer one comes soon.
      if (under >= 2) { value.close(); continue; }
      if (bad > 5) { value.close(); throw new Error('cannot be handed over'); }
      under++;
      giveFrame(value, r.to).then(() => { bad = 0; }, () => { bad++; }).finally(() => { under--; });
    }
  }

  async function giveFrame(frame, to) {
    try {
      const HEAD = 32;
      const w = frame.visibleRect.width;
      const h = frame.visibleRect.height;
      const cw = (w + 1) >> 1;
      const ch = (h + 1) >> 1;
      const kind = frame.format === 'I420' ? 0 : frame.format === 'NV12' ? 1 : 2;
      const options = kind === 0 ? { layout: [{ offset: HEAD, stride: w }, { offset: HEAD + w * h, stride: cw }, { offset: HEAD + w * h + cw * ch, stride: cw }] }
        : kind === 1 ? { layout: [{ offset: HEAD, stride: w }, { offset: HEAD + w * h, stride: cw * 2 }] }
          : { format: 'RGBA', layout: [{ offset: HEAD, stride: w * 4 }] };
      const buf = new ArrayBuffer(HEAD + (kind === 2 ? w * h * 4 : w * h + cw * ch * 2));
      const color = frame.colorSpace || {};
      new Int32Array(buf, 0, 6).set([w, h, ++frameNo, kind, color.matrix === 'bt709' ? 1 : 0, color.fullRange ? 1 : 0]);
      new DataView(buf).setFloat64(24, frame.timestamp / 1000, true);
      await frame.copyTo(buf, options);
      const answer = await fetch(to, { method: 'POST', body: buf });
      if (!answer.ok && to === framesTo) throw answer.status;
    } finally { frame.close(); }
  }

  /** The other side is there: its voice and picture. */
  function begin(mc, id, remote) {
    const el = document.getElementById('remote');
    el.muted = true;
    el.srcObject = remote;
    el.play().catch(() => {});
    const v = voice();
    loudly(v, new MediaStream(remote.getAudioTracks()));
    v.play().catch((e) => log('voice: ' + e));
    hear();
    sound(null);
    if (mc.peerConnection) voiceFirst(mc.peerConnection);
    toGame({ t: 'callstate', s: 'active', peer: id });
    giveFrames();
    sendTo(id, { k: 'cam', on: camOn });
  }

  function ended(id, reason) {
    const old = [call, answering];
    call = null;
    answering = null;
    callPeer = null;
    callTo = null;
    placed++;
    for (const mc of old) if (mc) { try { mc.close(); } catch (e) {} }
    giveFrames();
    const el = document.getElementById('remote');
    if (el) el.srcObject = null;
    loudly(voice(), null);
    hear();
    stopMic();
    sound(null);
    toGame({ t: 'callstate', s: 'ended', peer: id, reason });
  }

  // ------------------------------------------------------------ calls of a group

  // Everybody sends their voice to everybody else: one connection for each two, placed by the one whose id is smaller. Who
  // is in the call the game knows (GroupCalls.java), here is only the sound. Each connection is checked like any other call:
  // no voice leaves and none is played until its certificate is the one they named over the link that was checked.

  let mesh = null;          // { id, want: Set, with: Map peerId -> one, ready, timer, ac, mix, out }
  const knocks = new Map(); // peerId -> { mc, timer }: a voice that came before the game said that they are in the call
  /** How long a connection may take. */
  const MESH_MS = 15000;

  async function meshIn(id, ringback) {
    meshOut();
    if (call || callPeer || incoming || away || !cfg) { toGame({ t: 'group', s: 'over' }); return; }
    const m = mesh = { id, want: new Set(), with: new Map(), ready: false, timer: setInterval(meshLook, 3000) };
    muted = false;
    if (ringback) sound('out');
    m.ac = new AudioContext({ latencyHint: 'interactive' });
    m.out = m.ac.createMediaStreamDestination();
    // Several who talk at once must not break up.
    m.mix = m.ac.createDynamicsCompressor();
    m.mix.threshold.value = -5; m.mix.knee.value = 0; m.mix.ratio.value = 20; m.mix.attack.value = 0.001; m.mix.release.value = 0.12;
    m.mix.connect(m.out);
    m.ac.resume().catch((e) => log('group sound: ' + e));
    await mic();
    if (mesh !== m) { unused(); return; } // left meanwhile
    const v = voice();
    plain = m.out.stream;
    v.srcObject = plain;
    v.play().catch((e) => log('voice: ' + e));
    hear();
    m.ready = true;
    meshLook();
  }

  function meshOut() {
    for (const id of [...knocks.keys()]) meshForget(id);
    const m = mesh;
    if (!m) return;
    clearInterval(m.timer);
    for (const id of [...m.with.keys()]) meshDrop(id);
    mesh = null;
    m.ac.close().catch(() => {});
    loudly(voice(), null);
    hear();
    stopMic();
    sound(null);
  }

  function meshForget(id) {
    const k = knocks.get(id);
    if (!k) return;
    knocks.delete(id);
    clearTimeout(k.timer);
    try { k.mc.close(); } catch (e) {}
  }

  /** Somebody's voice of a group call wants in. It waits a moment for the game to say that they belong there. */
  function meshKnock(mc) {
    const id = mc.peer;
    meshForget(id);
    const k = { mc, timer: setTimeout(() => { if (knocks.get(id) === k) meshForget(id); }, 10000) };
    knocks.set(id, k);
    mc.on('error', () => {});
    mc.on('close', () => { if (knocks.get(id) === k) meshForget(id); });
    if (!links.get(id)) open(id);
    meshLook();
  }

  /** Makes what is missing, and takes down what is not wanted any more. */
  function meshLook() {
    const m = mesh;
    if (!m || !m.ready) return;
    for (const one of [...m.with.values()]) if (!m.want.has(one.id) || !one.begun && performance.now() - one.at > MESH_MS) meshDrop(one.id);
    for (const id of m.want) {
      const l = links.get(id);
      if (!l) open(id);
      if (!l || !l.verified || !l.bound) continue;
      const k = knocks.get(id);
      if (k && k.mc.metadata.group === m.id) {
        // Also if there is one already: they only call again when theirs is broken.
        knocks.delete(id);
        clearTimeout(k.timer);
        meshJoin(id, k.mc);
      } else if (!m.with.has(id) && cfg.id < id) meshJoin(id, null);
    }
  }

  /** mc: what they placed; null: it is on us. */
  function meshJoin(id, mc) {
    const theirs = !!mc;
    if (!theirs && (!peer || peer.destroyed || !peer.open)) return;
    meshDrop(id);
    const track = local.getAudioTracks()[0].clone();
    track.enabled = false;
    const stream = new MediaStream([track]);
    if (!theirs) mc = peer.call(id, stream, { metadata: { group: mesh.id }, sdpTransform: clearVoice });
    if (!mc) { track.stop(); return; }
    mc.bound = true;
    mc.safe = false;
    const one = { id, mc, track, at: performance.now(), begun: false };
    mesh.with.set(id, one);
    const gone = () => { if (mesh && mesh.with.get(id) === one) meshDrop(id); };
    mc.on('stream', (remote) => { one.remote = remote; meshSure(id); });
    mc.on('close', gone);
    mc.on('error', (e) => { log('group ' + id + ': ' + e); gone(); });
    if (theirs) mc.answer(stream, { sdpTransform: clearVoice });
    const pc = mc.peerConnection;
    if (!pc) return;
    pc.addEventListener('signalingstatechange', () => meshSure(id));
    pc.addEventListener('iceconnectionstatechange', () => { if (pc.iceConnectionState === 'failed') gone(); });
    meshSure(id);
  }

  /** Says which certificate is ours, and looks whether theirs is the right one. */
  function meshSure(id) {
    const one = mesh && mesh.with.get(id);
    if (!one) return;
    const mc = one.mc;
    const l = links.get(id);
    const pc = mc.peerConnection;
    tellPrint(mc, id);
    const said = !mc.safe && l && l.verified && l.bound && l.prints.get(mc.connectionId);
    if (said && pc && pc.remoteDescription) {
      if (said !== print(pc.remoteDescription)) { log('group ' + id + ': somebody else is on the line'); meshDrop(id); return; }
      mc.safe = true;
      gate();
    }
    if (mc.safe && one.remote && !one.begun) meshHear(one);
  }

  function meshHear(one) {
    one.begun = true;
    const stream = new MediaStream(one.remote.getAudioTracks());
    // The browser only gives a voice to the sound machine while a player has it too.
    const el = one.el = document.createElement('audio');
    el.muted = true;
    el.srcObject = stream;
    el.play().catch(() => {});
    try {
      one.from = mesh.ac.createMediaStreamSource(stream);
      one.loud = window.ppLouder(mesh.ac, one.from);
      one.loud.connect(mesh.mix);
    } catch (e) { log('group sound: ' + e); el.muted = false; }
    sound(null);
    if (one.mc.peerConnection) voiceFirst(one.mc.peerConnection);
    toGame({ t: 'group', s: 'voice', peer: one.id, on: true });
  }

  function meshDrop(id) {
    const one = mesh && mesh.with.get(id);
    if (!one) return;
    mesh.with.delete(id);
    try { one.mc.close(); } catch (e) {}
    one.track.stop();
    if (one.el) { one.el.pause(); one.el.srcObject = null; }
    if (one.from) one.from.disconnect();
    if (one.loud) one.loud.disconnect();
    if (one.begun) toGame({ t: 'group', s: 'voice', peer: id, on: false });
  }

  /** Another microphone. */
  async function meshTrack(one) {
    const old = one.track;
    one.track = local.getAudioTracks()[0].clone();
    gate();
    const pc = one.mc.peerConnection;
    const s = pc && pc.getSenders().find((x) => x.track && x.track.kind === 'audio');
    if (s) await s.replaceTrack(one.track).catch((e) => log('group microphone: ' + e));
    old.stop();
  }

  // ------------------------------------------------------------ tones (made here, no recorded sounds)

  function sound(kind) {
    if (tone) { tone.stop(); tone = null; }
    if (!kind) return;
    const ac = new AudioContext();
    const gain = ac.createGain();
    gain.gain.value = 0;
    gain.connect(ac.destination);
    const a = ac.createOscillator();
    const b = ac.createOscillator();
    a.connect(gain); b.connect(gain);
    let timer;
    {
      // Ringback: a soft double tone, 2 s on, 4 s off.
      a.frequency.value = 440; b.frequency.value = 480;
      const beat = () => {
        const t = ac.currentTime;
        gain.gain.setValueAtTime(0.05, t);
        gain.gain.setValueAtTime(0, t + 2);
      };
      beat(); timer = setInterval(beat, 6000);
    }
    a.start(); b.start();
    tone = { stop() { clearInterval(timer); try { a.stop(); b.stop(); ac.close(); } catch (e) {} } };
  }

  // ------------------------------------------------------------ Air: players close by
  // A second peer, named after this player on this server, that only ever passes notes: each note rides along with a
  // connection request (its metadata). The request itself offers no network address at all (relay only, and no relay),
  // so greeting a stranger does not tell them our IP. Files go over a separate one-time connection, after both agreed.

  const QUIET = { iceServers: [], iceTransportPolicy: 'relay' };
  const NOTE_MAX = 12000;
  // The signaling server cuts a line that sends more than 16 notes in ten seconds, or one of more than some 4060 bytes
  // (measured on 0.peerjs.com, 2027-01-01). The game keeps to less; this is for whatever slips through.
  const AIR_MOST = 15;
  const AIR_WINDOW = 10500;
  const AIR_LONGEST = 4000;
  // The same for every connection of this page: a name that we still hold ourselves is given to us again at once.
  const airToken = Math.random().toString(36).slice(2) + Math.random().toString(36).slice(2);
  let airId = null;
  let airPeer = null;
  // The names this player goes by here, one for each way to be found: { id, peer, timer, wait, sent }. The first is airId.
  let airs = [];
  /** transfer id -> { peer, timer } */
  const moves = new Map();

  function hostOptions(config) {
    const hosts = cfg.hosts && cfg.hosts.length ? cfg.hosts : [{ host: '0.peerjs.com', port: 443, secure: true, path: '/' }];
    const h = hosts[hostIndex % hosts.length];
    return { host: h.host, port: h.port, secure: h.secure, path: h.path || '/', key: h.key || 'peerjs', config, debug: 0 };
  }

  function airStart(id, ...also) {
    // Names that stay keep their connection: through a portal only one of them changes.
    const old = airs;
    airs = [id, ...also].map((name) => old.find((a) => a.id === name) || { id: name, peer: null, timer: null, wait: 2000, sent: [] });
    airId = id;
    airPeer = airs[0].peer;
    old.filter((a) => !airs.includes(a)).forEach(airEnd);
    if (relayOn || (airPeer && airPeer.open)) toGame({ t: 'air', s: 'on', id });
    airs.forEach((a) => { if (!a.peer && !a.timer) airConnect(a); });
  }

  function airEnd(a) {
    clearTimeout(a.timer);
    a.timer = null;
    const p = a.peer;
    a.peer = null;
    if (p) { try { p.destroy(); } catch (e) {} }
  }

  function airStop() {
    const old = airs;
    airs = [];
    airId = null;
    airPeer = null;
    old.forEach(airEnd);
  }

  // Found under a second name too (the id a server made up): whoever comes there is told the real one.
  let alias = null;         // { id, note, peer, timer, wait }

  function aliasStop() {
    if (!alias) return;
    const a = alias;
    alias = null;
    clearTimeout(a.timer);
    if (a.peer) { try { a.peer.destroy(); } catch (e) {} }
  }

  function aliasConnect(a) {
    const p = a.peer = new Peer(a.id, hostOptions({ iceServers: cfg.iceServers }));
    p.on('open', () => { a.wait = 2000; });
    p.on('connection', (conn) => {
      const note = conn.metadata && conn.metadata.friend;
      if (note !== undefined) {
        // Somebody wants to be our friend, and only knows this name: they hear the real one, by a note as well.
        let n = '';
        try { n = String(JSON.parse(note).n).slice(0, 64); } catch (e) {}
        refuse(conn);
        friendNote(conn.peer, JSON.stringify({ w: 'moved', re: n, d: a.note }));
        return;
      }
      if (stranger(conn.peer)) { refuse(conn, true); return; }
      conn.on('open', () => { conn.send(a.note); setTimeout(() => { try { conn.close(); } catch (e) {} }, 4000); });
      conn.on('error', () => {});
    });
    const again = () => {
      if (alias !== a || a.peer !== p) return;
      a.peer = null;
      try { p.destroy(); } catch (e) {}
      a.timer = setTimeout(() => { if (alias === a) aliasConnect(a); }, a.wait);
      a.wait = Math.min(60000, a.wait * 2);
    };
    p.on('disconnected', again);
    p.on('error', (err) => { if (!err || err.type !== 'peer-unavailable') again(); });
  }

  function airConnect(a) {
    a.timer = null;
    a.sent = [];
    const p = a.peer = new Peer(a.id, { ...hostOptions(QUIET), token: airToken });
    if (a === airs[0]) airPeer = p;
    const again = () => {
      if (p !== a.peer) return;
      const first = a === airs[0];
      if (first && !relayOn) toGame({ t: 'air', s: 'off' });
      a.peer = null;
      if (first) airPeer = null;
      try { p.destroy(); } catch (e) {}
      clearTimeout(a.timer);
      a.timer = setTimeout(() => { if (airs.includes(a) && !a.peer) airConnect(a); }, a.wait);
      // Not longer: as long as it is gone nobody sees this player's phone, nor they anybody's.
      a.wait = Math.min(15000, a.wait * 2);
    };
    p.on('open', () => { if (p === a.peer) { a.wait = 2000; if (a === airs[0]) toGame({ t: 'air', s: 'on', id: p.id }); } });
    p.on('connection', (conn) => {
      const note = conn.metadata && conn.metadata.air;
      if (p === a.peer && typeof note === 'string' && note.length <= NOTE_MAX) toGame({ t: 'air', s: 'note', from: conn.peer, note });
      conn.on('error', () => {});
      setTimeout(() => { try { conn.close(); } catch (e) {} }, 1000);
    });
    p.on('disconnected', again);
    p.on('error', (err) => {
      if (err && err.type === 'peer-unavailable') {
        const m = /peer\s+(\S+)/i.exec(String(err.message));
        if (m) toGame({ t: 'air', s: 'nobody', from: m[1] });
        return;
      }
      again();
    });
  }

  function airSay(to, note, from) {
    const a = from ? airs.find((o) => o.id === from) : airs[0];
    const p = a && a.peer;
    // Our own line is missing or has to rest: that says nothing about whether they are there.
    const now = performance.now();
    if (a) a.sent = a.sent.filter((t) => now - t < AIR_WINDOW);
    if (!p || !p.open || a.sent.length >= AIR_MOST) { toGame({ t: 'air', s: 'late', from: to }); return; }
    if (new TextEncoder().encode(JSON.stringify(note)).length > AIR_LONGEST) { log('air: a note too long for the network'); return; }
    a.sent.push(now);
    const conn = p.connect(to, { metadata: { air: note }, serialization: 'json' });
    if (!conn) return;
    conn.on('error', () => {});
    setTimeout(() => { try { conn.close(); } catch (e) {} }, 6000);
  }

  function moveEnd(xid, ok, why) {
    const m = moves.get(xid);
    if (!m) return;
    moves.delete(xid);
    clearTimeout(m.timer);
    clearInterval(m.beat);
    toGame({ t: 'air', s: 'moved', xid, ok, why: why || '' });
    // The last bytes still have to leave.
    setTimeout(() => { try { m.peer.destroy(); } catch (e) {} }, ok ? 1500 : 0);
  }

  function moveStart(xid, id) {
    const m = { peer: new Peer(id, hostOptions({ iceServers: cfg.iceServers })), timer: null };
    moves.set(xid, m);
    m.peer.on('error', (e) => moveEnd(xid, false, String(e && e.type)));
    m.wait = (ms, why) => { clearTimeout(m.timer); m.timer = setTimeout(() => moveEnd(xid, false, why), ms); };
    m.wait(30000, 'ice');
    return m;
  }

  /** Waits for the other phone under a one-time name, takes the file and hands it to the game. */
  function airTake(xid, id, key, size, url) {
    const m = moveStart(xid, id);
    m.peer.on('open', () => { if (moves.has(xid)) toGame({ t: 'air', s: 'waiting', xid }); });
    m.peer.on('connection', (conn) => {
      if (m.conn || !conn.metadata || conn.metadata.key !== key) { try { conn.close(); } catch (e) {} return; }
      m.conn = conn;
      const parts = [];
      let got = 0;
      conn.on('data', async (d) => {
        if (!moves.has(xid) || got >= size) return;
        const b = d instanceof ArrayBuffer ? d : (ArrayBuffer.isView(d) ? d.buffer.slice(d.byteOffset, d.byteOffset + d.byteLength) : null);
        if (!b) return;
        parts.push(b);
        got += b.byteLength;
        m.wait(40000, 'stalled');
        if (got > size) { moveEnd(xid, false, 'size'); return; }
        toGame({ t: 'air', s: 'progress', xid, part: got / size });
        if (got === size) {
          try {
            const r = await fetch(url, { method: 'POST', body: new Blob(parts) });
            conn.send(r.ok ? 'ok' : 'bad');
            moveEnd(xid, r.ok, r.ok ? '' : 'refused');
          } catch (e) { moveEnd(xid, false, 'save'); }
        }
      });
      conn.on('close', () => moveEnd(xid, false, 'closed'));
      conn.on('error', () => moveEnd(xid, false, 'link'));
    });
  }

  /** Sends the file the game serves at url to the phone waiting under the one-time name. */
  async function airGive(xid, id, key, url) {
    const m = moveStart(xid, undefined);
    let data;
    try { data = await (await fetch(url)).arrayBuffer(); } catch (e) { moveEnd(xid, false, 'read'); return; }
    const go = () => {
      if (!moves.has(xid)) return;
      const conn = m.peer.connect(id, { metadata: { key }, serialization: 'raw', reliable: true });
      conn.on('open', async () => {
        const dc = conn.dataChannel;
        dc.bufferedAmountLowThreshold = 1 << 17;
        let at = 0;
        let out = 0;
        // Only what has really left counts: a slow line takes long, and that is not a stalled one.
        m.wait(40000, 'stalled');
        m.beat = setInterval(() => {
          const now = at - dc.bufferedAmount;
          if (now <= out) return;
          out = now;
          m.wait(40000, 'stalled');
          toGame({ t: 'air', s: 'progress', xid, part: out / data.byteLength });
        }, 400);
        while (at < data.byteLength && moves.has(xid)) {
          if (dc.bufferedAmount > 1 << 19) await new Promise((r) => { dc.addEventListener('bufferedamountlow', r, { once: true }); dc.addEventListener('close', r, { once: true }); });
          if (dc.readyState !== 'open') return;
          dc.send(data.slice(at, at + 16384));
          at = Math.min(data.byteLength, at + 16384);
        }
      });
      conn.on('data', (d) => {
        const s = typeof d === 'string' ? d : new TextDecoder().decode(d);
        moveEnd(xid, s === 'ok', s === 'ok' ? '' : 'refused');
      });
      conn.on('close', () => moveEnd(xid, false, 'closed'));
      conn.on('error', () => moveEnd(xid, false, 'link'));
    };
    if (m.peer.open) go(); else m.peer.on('open', go);
  }

  // ------------------------------------------------------------ commands from the game

  window.pp = {
    airStart, airStop, airSay, airTake, airGive,
    airCancel(xid) { moveEnd(xid, false, 'cancelled'); },
    alias(id, note) {
      aliasStop();
      if (id) { alias = { id, note, peer: null, timer: null, wait: 2000 }; aliasConnect(alias); }
    },
    /** Somebody is found under another name: the call that is being placed goes there. */
    moved(from, to) {
      if (callPeer === from) callPeer = to;
      if (callTo === from) callTo = to;
      drop(from);
      const l = links.get(to);
      if (callTo === to && l && l.verified && l.conn.open) startCall(to, callVideo);
      else if (callTo === to) open(to);
    },
    /** From now on only these get an answer from this computer; from anybody else no more than a note is taken. */
    know(ids, group) { known = ids ? new Set(ids) : null; near = new Set(group || []); },
    /** In the call of a group from now on, with those the game names. */
    groupIn(id, ringback) { meshIn(id, ringback).catch((e) => { log('group: ' + e); meshOut(); toGame({ t: 'group', s: 'over' }); }); },
    groupWith(ids) { if (mesh) { mesh.want = new Set(ids); meshLook(); } },
    groupOut() { meshOut(); },
    friendNote,
    /** The server carries for us from now on, or no longer does. */
    relay(on) {
      relayOn = on;
      status();
      if (airId) toGame({ t: 'air', s: on || (airPeer && airPeer.open) ? 'on' : 'off', id: airId });
      if (!on) return;
      // Who is here as well is moved over; the old link stays until the new one is there.
      for (const [id, l] of links) if (l.conn.open && !l.conn.relay && id !== callPeer && !(mesh && mesh.with.has(id))) toGame({ t: 'relayopen', to: id });
    },
    /** A server that carries calls where two computers can't reach each other; null: none. For connections from now on. */
    between(server) {
      if (!cfg) return;
      const all = cfg.iceServers;
      const at = all.findIndex((s) => s.between);
      if (at >= 0) all.splice(at, 1);
      if (server) all.push({ ...server, between: true });
    },
    relayUp(id) {
      // Closed at once, or they would wait for our greeting on a way that stays silent.
      if (away) { toGame({ t: 'relayclose', to: id }); return; }
      const l = links.get(id);
      if (l && l.conn.relay && relayed.get(id) === l.conn) { if (!l.conn.open) l.conn.up(); return; }
      const conn = relayConn(id);
      adopt(conn, false);
      const now = links.get(id);
      if (now && now.conn === conn) conn.up();
    },
    relayDown(id) {
      const conn = relayed.get(id);
      relayed.delete(id);
      if (conn) conn.lost();
    },
    /** They are not on this server, or have no phone there. */
    relayGone(id) {
      const conn = relayed.get(id);
      relayed.delete(id);
      const l = links.get(id);
      if (!conn || !l || l.conn !== conn) return;
      clearTimeout(l.timer);
      links.delete(id);
      conn.open = false;
      direct(id);
      if (!links.has(id)) {
        toGame({ t: 'unavailable', peer: id });
        if (callTo === id) { callTo = null; ended(id, 'offline'); }
      }
    },
    relayed(id, s) {
      const conn = relayed.get(id);
      let d;
      try { d = JSON.parse(s); } catch (e) { return; }
      if (conn && conn.open) conn.fire('data', d);
    },
    start(c) {
      aliasStop();
      // The game has said goodbye on the server already.
      const old = [...relayed.values()];
      relayed.clear();
      old.forEach((conn) => { clearTimeout((links.get(conn.peer) || {}).timer); links.delete(conn.peer); });
      cfg = c;
      known = c.friends ? new Set(c.friends) : null;
      near = new Set(c.group || []);
      hostIndex = 0;
      backoff = 2000;
      connect();
    },
    /** Off the network, until it is started again. */
    stop() {
      if (callPeer) this.hangup();
      if (mesh) { meshOut(); toGame({ t: 'group', s: 'over' }); }
      clearTimeout(retryTimer);
      for (const id of [...links.keys()]) drop(id);
      const p = peer;
      peer = null;
      if (p) { try { p.destroy(); } catch (e) {} }
    },
    /**
     * Two with one number don't go: the app on the player's real phone gets ours while it calls by itself, and we take it
     * back after that. Says whether the app may have it.
     */
    handOver(on) {
      if (on) {
        if (callPeer || mesh || !cfg) return false;
        away = true;
        const gone = [...links.keys()];
        this.stop();
        for (const id of gone) toGame({ t: 'closed', peer: id });
        status('idtaken', net.host);
        return true;
      }
      // Never during a call: that goes on without the server, and a new line to it would end it.
      if (cfg && !callPeer && !mesh && (away || net.s !== 'online')) {
        away = false;
        // The server needs a moment to notice that the other one is gone.
        backoff = 1000;
        status('connecting', net.host);
        clearTimeout(retryTimer);
        retryTimer = setTimeout(connect, 400);
      }
      return true;
    },
    open,
    quick: sendQuick,
    send(id, d) { if (!sendTo(id, d)) toGame({ t: 'unsent', peer: id, d }); },
    /**
     * bound: they proved who they are for this very link, so what they say over it is theirs. only: no friend, but in a
     * group with us; good for the calls of the group and for nothing else.
     */
    verified(id, ok, bound, only) {
      const l = links.get(id);
      if (!l) return;
      l.verified = ok;
      l.bound = !!bound;
      l.only = !!only;
      if (!ok) { drop(id); return; }
      meshSure(id);
      meshLook();
      if (only) return;
      if (call && call.peer === id) { tellPrint(call, id); confirm(call, id); }
      if (callTo === id) startCall(id, callVideo);
      if (early && early.mc.peer === id) { const mc = early.mc; clearTimeout(early.timer); early = null; ring(mc); }
    },
    call(id, video) {
      if (callPeer || mesh) return;
      if (away) { toGame({ t: 'callstate', s: 'ended', peer: id, reason: 'away' }); return; }
      callPeer = id;
      callVideo = !!video;
      muted = false;
      tries = 0;
      sound('out');
      toGame({ t: 'callstate', s: 'outgoing', peer: id });
      const l = links.get(id);
      if (l && l.verified && l.conn.open) startCall(id, callVideo);
      else { callTo = id; open(id); }
    },
    async answer(video) {
      const mc = incoming;
      if (!mc) return;
      incoming = null;
      answering = mc;
      sound(null);
      try {
        camOn = !!video;
        const stream = await media();
        if (answering !== mc) { unused(); return; } // hung up meanwhile
        answering = null;
        watch(mc, mc.peer);
        mc.answer(stream, { sdpTransform: clearVoice });
        follow(mc, mc.peer);
      } catch (e) {
        log('answer: ' + e);
        if (answering !== mc && call !== mc) return;
        // They would go on ringing.
        sendTo(mc.peer, { k: 'hangup' });
        ended(mc.peer, 'error');
      }
    },
    hangup() {
      const id = callPeer || (call && call.peer);
      if (!id) return;
      if (incoming) { sendTo(id, { k: 'decline' }); try { incoming.close(); } catch (e) {} incoming = null; }
      else sendTo(id, { k: 'hangup' });
      ended(id, 'local');
    },
    /** The game thinks there is a call with them: it is told if there is none. */
    still(id) {
      if (callPeer) return;
      log('call ' + id + ': the game did not know that it is over');
      toGame({ t: 'callstate', s: 'ended', peer: id, reason: 'hangup' });
    },
    camera(on) { setCam(on); },
    /** Where the game takes their picture; '' while it wants none. */
    frames(to) { framesTo = to; giveFrames(); },
    /** The picture we send from now on; also in the middle of a call. */
    quality(w, h, rate) {
      vsize = { w, h, rate };
      if (vcanvas && (vcanvas.width !== w || vcanvas.height !== h)) { vcanvas.width = w; vcanvas.height = h; }
      if (call && call.peerConnection) voiceFirst(call.peerConnection);
    },
    /** Where the game's pictures come from. */
    pipe(from) { pipe(from); },
    mute(on) {
      muted = !!on;
      gate();
    },
    mic(name, noise) {
      cfg.mic = name;
      cfg.noise = noise;
      changeMic().catch((e) => log('microphone: ' + e));
    },
    noteRecord, noteFinish, noteDrop, notePlay, noteStop,
    tapeRecord, tapePause, tapeFinish, tapeDrop, tapePlay, tapeStill, tapeSpeed, tapeStop,
    filmStart, filmMic, filmDrop, filmEnd, clipPlay, clipStop,
    clipPause(on) { if (clip) { if (on) clip.v.pause(); else { if (clip.v.ended) clip.v.currentTime = 0; clip.v.play().catch(() => {}); } } },
    clipSeek(at) { if (clip) clip.v.currentTime = at; },
    notePause(on) { if (heard) { if (on) heard.a.pause(); else heard.a.play().catch(noteStop); } },
    /** Paints one emoji with the computer's own font. */
    emoji(e) {
      const c = document.createElement('canvas');
      c.width = 96;
      c.height = 96;
      const g = c.getContext('2d', { willReadFrequently: true });
      let px = 78;
      const font = () => { g.font = px + 'px "Apple Color Emoji", "Segoe UI Emoji", "Noto Color Emoji", sans-serif'; };
      font();
      let m = g.measureText(e);
      const big = Math.max(m.actualBoundingBoxLeft + m.actualBoundingBoxRight, m.actualBoundingBoxAscent + m.actualBoundingBoxDescent);
      if (big > 0) { px = Math.min(110, px * 92 / big); font(); m = g.measureText(e); }
      g.fillText(e, 48 - (m.actualBoundingBoxRight - m.actualBoundingBoxLeft) / 2, 48 + (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2);
      toGame({ t: 'emoji', e, png: c.toDataURL('image/png').split(',')[1] });
    },
    tryMic(on) { trialOn = !!on; if (on) trialStart(); else trialEnd(); },
    hearMic() { trialHear(); },
  };

  toGame({ t: 'ready' });
})();
