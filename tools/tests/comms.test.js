// The call page (comms.js) with a stand-in for PeerJS and the browser: node --test tools/tests
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const SRC = fs.readFileSync(path.join(__dirname, '../../src/main/resources/assets/ossphone/comms/comms.js'), 'utf8');

const sdp = (...prints) => ({ sdp: ['v=0', ...prints.map((p) => 'a=fingerprint:sha-256 ' + p)].join('\r\n') + '\r\n' });
const settle = () => new Promise((r) => setImmediate(() => setImmediate(r)));

class Emitter {
  constructor() { this.on_ = {}; }
  on(k, f) { (this.on_[k] ??= []).push(f); }
  emit(k, ...a) { (this.on_[k] || []).forEach((f) => f(...a)); }
}
class Pc {
  constructor(mine, theirs) { this.l = {}; this.localDescription = mine; this.remoteDescription = theirs; }
  addEventListener(k, f) { (this.l[k] ??= []).push(f); }
  fire(k) { (this.l[k] || []).forEach((f) => f()); }
  getSenders() { return []; }
  createDataChannel() { return { readyState: 'connecting' }; }
}
class Conn extends Emitter {
  constructor(peer, pc) { super(); this.peer = peer; this.peerConnection = pc; this.open = false; this.sent = []; }
  send(d) { this.sent.push(d); }
  close() { const was = this.open; this.open = false; if (was) this.emit('close'); }
}
class Media extends Emitter {
  constructor(peer) { super(); this.peer = peer; this.connectionId = 'mc_1'; this.metadata = {}; this.peerConnection = null; this.closed = false; }
  answer() { this.peerConnection = new Pc(sdp('ME2'), sdp('FRIEND2')); }
  close() { this.closed = true; }
}

function page() {
  const w = { msgs: [], timers: [], voice: { play: () => Promise.resolve() } };
  const track = (kind) => ({ kind, enabled: true, stop() {} });
  w.mic = track('audio');
  w.cam = track('video');
  class Stream { constructor(t) { this.t = t || []; } getTracks() { return this.t; } getAudioTracks() { return this.t.filter((x) => x.kind === 'audio'); } getVideoTracks() { return this.t.filter((x) => x.kind === 'video'); } }
  class Peer extends Emitter {
    constructor(id) { super(); this.id = id; this.open = true; w.peer = this; }
    destroy() {}
    connect(id) { return new Conn(id, new Pc()); }
    call(id) { w.media = new Media(id); w.media.peerConnection = new Pc(null, null); return w.media; }
  }
  const ctx = {
    Peer, console, performance: { now: () => 0 }, MediaStream: Stream,
    setTimeout: (f, ms) => { w.timers.push({ f, ms }); return w.timers.length; }, clearTimeout: (i) => { if (i) w.timers[i - 1] = null; },
    setInterval: () => 0, clearInterval() {},
    AudioContext: class { createOscillator() { return { frequency: {}, connect() {}, start() {}, stop() {} }; } createGain() { return { gain: { setValueAtTime() {} }, connect() {} }; } close() { return Promise.resolve(); } },
    navigator: { mediaDevices: { enumerateDevices: async () => [], getUserMedia: async () => new Stream([w.mic]) } },
    document: {
      getElementById: (id) => (id === 'voice' ? w.voice : { play: () => Promise.resolve() }),
      createElement: () => ({ getContext: () => ({ fillRect() {} }), captureStream: () => new Stream([w.cam]) }),
    },
  };
  ctx.window = ctx;
  ctx.__dsSend = (s) => w.msgs.push(JSON.parse(s));
  vm.runInNewContext(SRC, ctx);
  w.pp = ctx.pp;
  w.Stream = Stream;
  w.told = (t) => w.msgs.filter((m) => m.t === t);
  w.pp.start({ id: 'me', iceServers: [] });
  w.link = (mine = sdp('ME'), theirs = sdp('FRIEND')) => {
    const c = new Conn('friend', new Pc(mine, theirs));
    w.peer.emit('connection', c);
    c.open = true;
    c.emit('open');
    return c;
  };
  w.sounds = () => { w.media.emit('stream', new Stream([track('audio')])); };
  return w;
}

test('the game is told both ends of the encryption of a link', () => {
  const w = page();
  w.link();
  assert.deepStrictEqual([w.told('open')[0].mine, w.told('open')[0].theirs], ['sha-256 me', 'sha-256 friend']);
});

test('a link that names two certificates has none', () => {
  const w = page();
  w.link(sdp('ME'), sdp('FRIEND', 'MALLORY'));
  assert.equal(w.told('open')[0].theirs, '');
});

async function placed(bound) {
  const w = page();
  const c = w.link();
  w.pp.verified('friend', true, bound);
  w.pp.call('friend', true);
  await settle();
  const pc = w.media.peerConnection;
  pc.localDescription = sdp('ME2');
  pc.fire('signalingstatechange');
  return { w, c, pc };
}

test('a call is silent until the friend confirmed its encryption', async () => {
  const { w, c, pc } = await placed(true);
  assert.deepEqual(JSON.parse(JSON.stringify(c.sent.filter((d) => d.k === 'callfp'))), [{ k: 'callfp', cid: 'mc_1', fp: 'sha-256 me2' }]);
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  assert.equal(w.mic.enabled, false);
  assert.equal(w.cam.enabled, false);
  assert.equal(w.voice.srcObject, undefined);
  assert.equal(w.told('callstate').some((m) => m.s === 'active'), false);
  c.emit('data', { k: 'callfp', cid: 'mc_1', fp: 'sha-256 friend2' });
  assert.equal(w.mic.enabled, true);
  assert.equal(w.cam.enabled, true);
  assert.ok(w.voice.srcObject);
  assert.equal(w.told('callstate').filter((m) => m.s === 'active').length, 1);
});

test('unmuting and the camera do not get round that', async () => {
  const { w } = await placed(true);
  w.pp.mute(true);
  w.pp.mute(false);
  w.pp.camera(true);
  assert.equal(w.mic.enabled, false);
  assert.equal(w.cam.enabled, false);
});

test('a call that somebody else took over ends', async () => {
  const { w, c, pc } = await placed(true);
  pc.remoteDescription = sdp('MALLORY');
  c.emit('data', { k: 'callfp', cid: 'mc_1', fp: 'sha-256 friend2' });
  w.sounds();
  assert.equal(w.media.closed, true);
  assert.equal(w.told('callstate').some((m) => m.s === 'active'), false);
  assert.equal(w.told('callstate').at(-1).s, 'ended');
});

test('a call that is never confirmed ends', async () => {
  const { w, pc } = await placed(true);
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  w.timers.filter((t) => t && t.ms === 10000).forEach((t) => t.f());
  assert.equal(w.told('callstate').at(-1).s, 'ended');
});

test('friends with an older version can still be called', async () => {
  const { w, c, pc } = await placed(false);
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  assert.equal(w.mic.enabled, true);
  assert.equal(w.told('callstate').filter((m) => m.s === 'active').length, 1);
  assert.equal(c.sent.some((d) => d.k === 'callfp'), false);
});

test('answering: what the caller confirmed before it rang counts', async () => {
  const w = page();
  const c = w.link();
  w.pp.verified('friend', true, true);
  c.emit('data', { k: 'callfp', cid: 'mc_1', fp: 'sha-256 friend2' });
  w.media = new Media('friend');
  w.peer.emit('call', w.media);
  w.pp.answer(false);
  await settle();
  w.media.peerConnection.fire('signalingstatechange');
  assert.equal(c.sent.filter((d) => d.k === 'callfp').at(-1).fp, 'sha-256 me2');
  w.sounds();
  assert.equal(w.mic.enabled, true);
  assert.equal(w.told('callstate').filter((m) => m.s === 'active').length, 1);
});

test('a link made anew during the call hears it again', async () => {
  const { w } = await placed(true);
  const c = new Conn('friend', new Pc(sdp('ME'), sdp('FRIEND')));
  w.pp.verified('friend', false);
  w.peer.emit('connection', c);
  c.open = true;
  c.emit('open');
  w.pp.verified('friend', true, true);
  assert.equal(c.sent.filter((d) => d.k === 'callfp').length, 1);
});

test('a call over a link through the server (OSS Link) is confirmed over it', async () => {
  const w = page();
  w.pp.relay(true);
  w.pp.relayUp('friend');
  assert.deepEqual(w.told('open').map((m) => [m.peer, m.relay]), [['friend', true]]);
  w.pp.verified('friend', true, true);
  w.pp.call('friend', true);
  await settle();
  const pc = w.media.peerConnection;
  pc.localDescription = sdp('ME2');
  pc.fire('signalingstatechange');
  assert.equal(w.told('relay').filter((m) => m.d.k === 'callfp')[0].d.fp, 'sha-256 me2');
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  assert.equal(w.mic.enabled, false);
  w.pp.relayed('friend', JSON.stringify({ k: 'callfp', cid: 'mc_1', fp: 'sha-256 friend2' }));
  assert.equal(w.mic.enabled, true);
  assert.equal(w.told('callstate').filter((m) => m.s === 'active').length, 1);
});
