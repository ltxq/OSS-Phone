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
  let call = null;          // the MediaConnection in progress
  let callPeer = null;
  let incoming = null;      // a ringing MediaConnection not answered yet
  let callTo = null;        // a call waiting for the link to be verified
  let early = null;         // { mc, timer }: a call that came in before its link finished the identity check
  let callVideo = false;    // the call we are placing starts with the camera on
  let local = null;         // our mic stream
  let muted = false;
  let tone = null;
  // Video: our picture is drawn on a canvas (frames come from the game) and sent as the call's video track. Every
  // call carries the track; it is simply off until the camera is turned on, so no renegotiation is needed.
  let vcanvas = null;
  let vctx = null;
  let vtrack = null;
  let camOn = false;
  let pattern = null;
  let frameBusy = false;

  // ------------------------------------------------------------ signaling server

  function connect() {
    clearTimeout(retryTimer);
    if (peer) { try { peer.destroy(); } catch (e) {} peer = null; }
    const hosts = cfg.hosts && cfg.hosts.length ? cfg.hosts : [{ host: '0.peerjs.com', port: 443, secure: true, path: '/' }];
    const h = hosts[hostIndex % hosts.length];
    toGame({ t: 'status', s: 'connecting', host: h.host });
    const p = new Peer(cfg.id, {
      host: h.host, port: h.port, secure: h.secure, path: h.path || '/', key: h.key || 'peerjs',
      config: { iceServers: cfg.iceServers }, debug: 1,
    });
    peer = p;
    let wasOpen = false;
    p.on('open', () => { if (p !== peer) return; wasOpen = true; backoff = 2000; toGame({ t: 'status', s: 'online', host: h.host }); });
    p.on('connection', (conn) => { if (p === peer) adopt(conn, false); });
    p.on('call', (mc) => { if (p === peer) ring(mc); });
    p.on('disconnected', () => {
      // Only a link that worked drops this way; a failed first connect comes as an error.
      if (p !== peer || p.destroyed || !wasOpen) return;
      toGame({ t: 'status', s: 'connecting', host: h.host });
      later(() => { if (p === peer && !p.destroyed) p.reconnect(); });
    });
    p.on('error', (err) => {
      if (p !== peer) return;
      const type = err && err.type;
      if (type === 'peer-unavailable') {
        const m = /peer\s+(\S+)/i.exec(String(err.message));
        const who = m ? m[1] : null;
        if (who) {
          drop(who);
          if (callTo === who) { callTo = null; ended(who, 'offline'); }
          toGame({ t: 'unavailable', peer: who });
        }
        return;
      }
      if (type === 'unavailable-id') {
        toGame({ t: 'status', s: 'idtaken', host: h.host });
      } else {
        toGame({ t: 'status', s: 'offline', host: h.host, detail: String(type || err) });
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

  // ------------------------------------------------------------ data links

  function open(id) {
    if (!peer || peer.destroyed || !peer.open) return;
    const l = links.get(id);
    if (l && (l.conn.open || l.pending)) return;
    const conn = peer.connect(id, { reliable: true, serialization: 'json' });
    adopt(conn, true);
  }

  function adopt(conn, outgoing) {
    const id = conn.peer;
    const old = links.get(id);
    if (old && old.conn !== conn && (old.conn.open || old.pending)) {
      // Both sides dialed at once: keep the link started by the smaller id, so both keep the same one.
      const keepOld = old.outgoing ? cfg.id < id : id < cfg.id;
      if (keepOld) { try { conn.close(); } catch (e) {} return; }
      try { old.conn.close(); } catch (e) {}
    }
    const link = { conn, outgoing, verified: false, pending: true };
    links.set(id, link);
    conn.on('open', () => {
      if (links.get(id) !== link) return;
      link.pending = false;
      toGame({ t: 'open', peer: id });
    });
    conn.on('data', (d) => {
      if (links.get(id) !== link || !d || typeof d !== 'object') return;
      if (d.k === 'cam') {
        if (callPeer === id) toGame({ t: 'remotecam', peer: id, on: !!d.on });
        return;
      }
      if (d.k === 'hangup' || d.k === 'decline' || d.k === 'busy') {
        if (callPeer === id || (incoming && incoming.peer === id)) {
          if (incoming && incoming.peer === id) { try { incoming.close(); } catch (e) {} incoming = null; }
          ended(id, d.k === 'hangup' ? 'hangup' : d.k);
        }
        return;
      }
      toGame({ t: 'data', peer: id, d });
    });
    conn.on('close', () => {
      if (links.get(id) !== link) return;
      links.delete(id);
      toGame({ t: 'closed', peer: id });
    });
    conn.on('error', (e) => log('link ' + id + ': ' + e));
  }

  function drop(id) {
    const l = links.get(id);
    if (l) { links.delete(id); try { l.conn.close(); } catch (e) {} }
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

  /** The voice goes first; the picture takes what is left. */
  function voiceFirst(pc) {
    for (const s of pc.getSenders()) {
      if (!s.track) continue;
      const p = s.getParameters();
      if (!p.encodings || !p.encodings.length) continue;
      const voice = s.track.kind === 'audio';
      p.encodings[0].priority = voice ? 'high' : 'low';
      p.encodings[0].networkPriority = voice ? 'high' : 'low';
      if (!voice) p.encodings[0].maxBitrate = 900000;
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
      a.volume = cfg.volume == null ? 1 : cfg.volume;
      toGame({ t: 'mictest', s: 'playing' });
      a.play().catch(done);
    };
    rec.start();
    toGame({ t: 'mictest', s: 'recording' });
    setTimeout(() => { if (trialRec === rec && rec.state === 'recording') { keep = true; rec.stop(); } }, 4000);
  }

  /** Another microphone (or other handling of it), in the middle of a call too. */
  async function changeMic() {
    if (local && !cfg.testTone) {
      const old = local;
      const now = await openMic();
      if (local !== old) { now.getTracks().forEach((t) => t.stop()); return; }
      local = now;
      const track = now.getAudioTracks()[0];
      track.enabled = !muted;
      const pc = call && call.peerConnection;
      const s = pc && pc.getSenders().find((x) => x.track && x.track.kind === 'audio');
      if (s) await s.replaceTrack(track);
      old.getTracks().forEach((t) => t.stop());
    }
    if (trialOn) await trialStart();
  }

  async function mic() {
    if (!local && cfg.testTone) {
      // Tester only: a quiet 330 Hz tone instead of a microphone.
      const ac = new AudioContext();
      const osc = ac.createOscillator();
      const gain = ac.createGain();
      gain.gain.value = 0.05;
      osc.frequency.value = 330;
      const dest = ac.createMediaStreamDestination();
      osc.connect(gain); gain.connect(dest); osc.start();
      local = dest.stream;
    }
    if (!local) {
      local = await openMic();
    }
    local.getAudioTracks().forEach((t) => { t.enabled = !muted; });
    return local;
  }

  function stopMic() {
    if (local) { local.getTracks().forEach((t) => t.stop()); local = null; }
    if (vtrack) { vtrack.stop(); vtrack = null; }
    if (pattern) { clearInterval(pattern); pattern = null; }
    camOn = false;
  }

  /** Mic plus our video track (off until the camera is on). */
  async function media() {
    const audio = await mic();
    if (!vcanvas) {
      vcanvas = document.createElement('canvas');
      vcanvas.width = 432;
      vcanvas.height = 768;
      vctx = vcanvas.getContext('2d');
    }
    if (!vtrack) {
      vctx.fillStyle = '#000';
      vctx.fillRect(0, 0, vcanvas.width, vcanvas.height);
      vtrack = vcanvas.captureStream(15).getVideoTracks()[0];
    }
    vtrack.enabled = camOn;
    if (cfg.testPattern && !pattern) pattern = setInterval(drawPattern, 66);
    return new MediaStream([...audio.getAudioTracks(), vtrack]);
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
  }

  function setCam(on) {
    camOn = !!on;
    if (vtrack) vtrack.enabled = camOn;
    if (callPeer) sendTo(callPeer, { k: 'cam', on: camOn });
  }

  async function startCall(id, video) {
    callTo = null;
    try {
      camOn = !!video;
      const stream = await media();
      if (callPeer !== id) return; // hung up meanwhile
      const mc = peer.call(id, stream, { metadata: { video: !!video }, sdpTransform: clearVoice });
      watch(mc, id);
    } catch (e) {
      ended(id, 'mic');
    }
  }

  function ring(mc) {
    const id = mc.peer;
    const l = links.get(id);
    if (!l || !l.verified) {
      // The offer comes through the server and can beat the check on the data link: wait for it a moment.
      if (l && !early) {
        early = { mc, timer: setTimeout(() => { if (early && early.mc === mc) { early = null; try { mc.close(); } catch (e) {} } }, 4000) };
        return;
      }
      try { mc.close(); } catch (e) {}
      return;
    }
    if (call || incoming || callPeer) { sendTo(id, { k: 'busy' }); try { mc.close(); } catch (e) {} return; }
    incoming = mc;
    callPeer = id;
    // The game rings: with one of its own sounds, which the player picks in Settings.
    toGame({ t: 'incoming', peer: id, video: !!(mc.metadata && mc.metadata.video) });
    mc.on('close', () => { if (incoming === mc) { incoming = null; ended(id, 'missed'); } });
  }

  function watch(mc, id) {
    call = mc;
    mc.on('stream', (remote) => {
      if (call !== mc) return;
      const el = document.getElementById('remote');
      el.srcObject = remote;
      el.volume = cfg.volume == null ? 1 : cfg.volume;
      el.play().catch(() => {});
      sound(null);
      if (mc.peerConnection) voiceFirst(mc.peerConnection);
      toGame({ t: 'callstate', s: 'active', peer: id });
      sendTo(id, { k: 'cam', on: camOn });
    });
    mc.on('close', () => { if (call === mc) ended(id, 'hangup'); });
    mc.on('error', (e) => { if (call === mc) ended(id, 'error'); });
    const pc = mc.peerConnection;
    if (pc) {
      pc.addEventListener('iceconnectionstatechange', () => {
        if (call === mc && pc.iceConnectionState === 'failed') ended(id, 'ice');
      });
    }
  }

  function ended(id, reason) {
    const mc = call;
    call = null;
    callPeer = null;
    callTo = null;
    if (mc) { try { mc.close(); } catch (e) {} }
    const el = document.getElementById('remote');
    if (el) el.srcObject = null;
    stopMic();
    sound(null);
    toGame({ t: 'callstate', s: 'ended', peer: id, reason });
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
  let airId = null;
  let airPeer = null;
  let airTimer = null;
  let airWait = 2000;
  /** transfer id -> { peer, timer } */
  const moves = new Map();

  function hostOptions(config) {
    const hosts = cfg.hosts && cfg.hosts.length ? cfg.hosts : [{ host: '0.peerjs.com', port: 443, secure: true, path: '/' }];
    const h = hosts[hostIndex % hosts.length];
    return { host: h.host, port: h.port, secure: h.secure, path: h.path || '/', key: h.key || 'peerjs', config, debug: 0 };
  }

  function airStart(id) {
    if (id === airId && airPeer && !airPeer.destroyed) return;
    airStop();
    airId = id;
    airWait = 2000;
    airConnect();
  }

  function airStop() {
    clearTimeout(airTimer);
    airId = null;
    if (airPeer) { const p = airPeer; airPeer = null; try { p.destroy(); } catch (e) {} }
  }

  function airConnect() {
    const p = new Peer(airId, hostOptions(QUIET));
    airPeer = p;
    const again = () => {
      if (p !== airPeer) return;
      toGame({ t: 'air', s: 'off' });
      airPeer = null;
      try { p.destroy(); } catch (e) {}
      clearTimeout(airTimer);
      airTimer = setTimeout(() => { if (airId && !airPeer) airConnect(); }, airWait);
      airWait = Math.min(60000, airWait * 2);
    };
    p.on('open', () => { if (p === airPeer) { airWait = 2000; toGame({ t: 'air', s: 'on', id: p.id }); } });
    p.on('connection', (conn) => {
      const note = conn.metadata && conn.metadata.air;
      if (p === airPeer && typeof note === 'string' && note.length <= NOTE_MAX) toGame({ t: 'air', s: 'note', from: conn.peer, note });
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

  function airSay(to, note) {
    const p = airPeer;
    if (!p || !p.open) return;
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
        m.wait(20000, 'stalled');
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
        dc.bufferedAmountLowThreshold = 1 << 19;
        for (let at = 0; at < data.byteLength && moves.has(xid); at += 16384) {
          if (dc.bufferedAmount > 1 << 21) await new Promise((r) => { dc.addEventListener('bufferedamountlow', r, { once: true }); dc.addEventListener('close', r, { once: true }); });
          if (dc.readyState !== 'open') return;
          dc.send(data.slice(at, at + 16384));
          m.wait(20000, 'stalled');
          if ((at / 16384) % 8 === 0) toGame({ t: 'air', s: 'progress', xid, part: at / data.byteLength });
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
    start(c) {
      cfg = c;
      hostIndex = 0;
      backoff = 2000;
      connect();
    },
    open,
    send(id, d) { if (!sendTo(id, d)) toGame({ t: 'unsent', peer: id, d }); },
    verified(id, ok) {
      const l = links.get(id);
      if (!l) return;
      l.verified = ok;
      if (!ok) { drop(id); return; }
      if (callTo === id) startCall(id, callVideo);
      if (early && early.mc.peer === id) { const mc = early.mc; clearTimeout(early.timer); early = null; ring(mc); }
    },
    call(id, video) {
      if (callPeer) return;
      callPeer = id;
      callVideo = !!video;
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
      sound(null);
      try {
        camOn = !!video;
        const stream = await media();
        watch(mc, mc.peer);
        mc.answer(stream, { sdpTransform: clearVoice });
      } catch (e) {
        ended(mc.peer, 'mic');
      }
    },
    hangup() {
      const id = callPeer;
      if (!id) return;
      if (incoming) { sendTo(id, { k: 'decline' }); try { incoming.close(); } catch (e) {} incoming = null; }
      else sendTo(id, { k: 'hangup' });
      ended(id, 'local');
    },
    camera(on) { setCam(on); },
    /** A JPEG frame (base64) of the game's view, drawn into the outgoing video. */
    frame(b64) {
      if (!vctx || !camOn || frameBusy) return;
      frameBusy = true;
      const bytes = Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
      createImageBitmap(new Blob([bytes], { type: 'image/jpeg' })).then((img) => {
        vctx.drawImage(img, 0, 0, vcanvas.width, vcanvas.height);
        img.close();
      }).catch(() => {}).finally(() => { frameBusy = false; });
    },
    mute(on) {
      muted = !!on;
      if (local) local.getAudioTracks().forEach((t) => { t.enabled = !muted; });
    },
    mic(name, noise) {
      cfg.mic = name;
      cfg.noise = noise;
      changeMic().catch((e) => log('microphone: ' + e));
    },
    tryMic(on) { trialOn = !!on; if (on) trialStart(); else trialEnd(); },
    hearMic() { trialHear(); },
    volume(v) {
      cfg.volume = v;
      const el = document.getElementById('remote');
      if (el) el.volume = v;
    },
  };

  toGame({ t: 'ready' });
})();
