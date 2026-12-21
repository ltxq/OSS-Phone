// Pocket Phone calls and chat. Runs in a hidden Chrome page served from 127.0.0.1 (a secure context, so the mic works).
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
      local = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true }, video: false,
      });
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
      vcanvas.width = 270;
      vcanvas.height = 480;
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
    vctx.fillRect(0, 0, 270, 480);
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
      const mc = peer.call(id, stream, { metadata: { video: !!video } });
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
    sound('in');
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
    if (kind === 'in') {
      // Two short rising chirps, then a rest.
      a.frequency.value = 784; b.frequency.value = 1046;
      const beat = () => {
        const t = ac.currentTime;
        const v = 0.12 * (cfg.ringVolume == null ? 1 : cfg.ringVolume);
        for (const s of [0, 0.25]) {
          gain.gain.setValueAtTime(v, t + s);
          gain.gain.setValueAtTime(0, t + s + 0.18);
        }
      };
      beat(); timer = setInterval(beat, 1600);
    } else {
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

  // ------------------------------------------------------------ commands from the game

  window.pp = {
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
        mc.answer(stream);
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
    volume(v) {
      cfg.volume = v;
      const el = document.getElementById('remote');
      if (el) el.volume = v;
    },
  };

  toGame({ t: 'ready' });
})();
