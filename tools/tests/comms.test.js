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
  getSenders() { return this.senders || []; }
  async setRemoteDescription(d) { this.remoteDescription = d; }
  async getStats() { return new Map([['a', { type: 'inbound-rtp', packetsReceived: this.packets || 0 }]]); }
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
  const w = { msgs: [], timers: [], dialed: [], voice: { play: () => Promise.resolve() } };
  const track = (kind) => ({ kind, enabled: true, stop() {} });
  w.mic = track('audio');
  w.cam = track('video');
  class Stream { constructor(t) { this.t = t || []; } getTracks() { return this.t; } getAudioTracks() { return this.t.filter((x) => x.kind === 'audio'); } getVideoTracks() { return this.t.filter((x) => x.kind === 'video'); } }
  class Peer extends Emitter {
    constructor(id) { super(); this.id = id; this.open = true; w.peer = this; }
    destroy() {}
    connect(id) { const c = new Conn(id, new Pc()); w.dialed.push(c); return c; }
    call(id, stream, options) { w.media = new Media(id); w.callOptions = options; w.media.peerConnection = new Pc(null, null); return w.media; }
  }
  const ctx = {
    Peer, RTCPeerConnection: class extends Pc {}, console, TextEncoder, performance: { now: () => 0 }, MediaStream: Stream,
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
  w.Pc = ctx.RTCPeerConnection;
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

test('the number is lent to the app, and taken back', () => {
  const w = page();
  w.peer.emit('open');
  w.link();
  assert.equal(w.pp.handOver(true), true);
  assert.deepEqual(w.told('closed').map((m) => m.peer), ['friend']);
  assert.equal(w.told('status').at(-1).s, 'idtaken');
  const before = w.peer;
  w.pp.call('friend', false);
  assert.equal(w.told('callstate').at(-1).reason, 'away');
  w.pp.open('friend');
  assert.equal(w.dialed.length, 0);
  w.pp.handOver(false);
  w.timers.filter((t) => t && t.ms === 400).forEach((t) => t.f());
  assert.notEqual(w.peer, before);
  w.peer.emit('open');
  assert.equal(w.told('status').at(-1).s, 'online');
});

test('a friend on the same server is turned away meanwhile, not left waiting', () => {
  const w = page();
  w.peer.emit('open');
  w.pp.handOver(true);
  w.pp.relayUp('friend');
  assert.deepEqual(w.told('relayclose').map((m) => m.to), ['friend']);
});

test('an app that goes away does not end a call that lost the server', async () => {
  const { w } = await placed(true);
  w.peer.emit('disconnected');
  const before = w.peer;
  const waiting = w.timers.filter((t) => t && t.ms === 400).length;
  w.pp.handOver(false);
  assert.equal(w.timers.filter((t) => t && t.ms === 400).length, waiting);
  assert.equal(w.peer, before);
});

test('but not during a call', async () => {
  const { w } = await placed(true);
  assert.equal(w.pp.handOver(true), false);
  assert.notEqual(w.told('status').at(-1).s, 'idtaken');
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

test('a call does not start muted because the one before was', async () => {
  const { w } = await placed(false);
  w.pp.mute(true);
  assert.equal(w.mic.enabled, false);
  w.pp.hangup();
  w.pp.call('friend', false);
  await settle();
  assert.equal(w.mic.enabled, true);
  w.pp.mute(true);
  w.pp.hangup();
  w.media = new Media('friend');
  w.peer.emit('call', w.media);
  w.pp.answer(false);
  await settle();
  assert.equal(w.mic.enabled, true);
  w.pp.mute(true);
  assert.equal(w.mic.enabled, false);
});

/** The next look at whether a call still lives. */
async function look(w) {
  const due = w.timers.filter((t) => t && t.ms === 3000);
  due.forEach((t) => { w.timers[w.timers.indexOf(t)] = null; t.f(); });
  await settle();
  return due.length;
}

test('a call ends when the friend is gone without a word', async () => {
  const { w, c, pc } = await placed(false);
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  pc.packets = 100;
  c.close();
  for (let i = 0; i < 4; i++) await look(w);
  assert.equal(w.told('callstate').at(-1).s, 'ended');
});

test('a call goes on when only the link beside it broke', async () => {
  const { w, c, pc } = await placed(false);
  pc.remoteDescription = sdp('FRIEND2');
  w.sounds();
  c.close();
  for (let i = 0; i < 30; i++) { pc.packets = (i + 1) * 50; await look(w); }
  assert.equal(w.told('callstate').at(-1).s, 'active');
  assert.equal(await look(w), 0);
});

test('it stops ringing when the caller is gone', async () => {
  const w = page();
  const c = w.link();
  w.pp.verified('friend', true, true);
  w.peer.emit('call', new Media('friend'));
  assert.equal(w.told('incoming').length, 1);
  c.close();
  for (let i = 0; i < 4; i++) await look(w);
  assert.equal(w.told('callstate').at(-1).reason, 'missed');
});

test('the game learns that there is no call', async () => {
  const w = page();
  w.link();
  w.pp.verified('friend', true, true);
  w.pp.still('friend');
  assert.equal(w.told('callstate').at(-1).s, 'ended');
  w.pp.call('friend', false);
  const before = w.told('callstate').length;
  w.pp.still('friend');
  assert.equal(w.told('callstate').length, before);
});

test('it goes on ringing when only the way through the server is lost', async () => {
  const w = page();
  w.pp.relay(true);
  w.pp.relayUp('friend');
  w.pp.verified('friend', true, true);
  w.peer.emit('call', new Media('friend'));
  w.pp.relay(false);
  w.pp.relayDown('friend');
  assert.ok(w.dialed.length, 'the other way is tried at once');
  const c = w.dialed.at(-1);
  c.open = true;
  c.emit('open');
  w.pp.verified('friend', true, true);
  for (let i = 0; i < 5; i++) await look(w);
  assert.equal(w.told('callstate').some((m) => m.s === 'ended'), false);
});

const VIDEO = ['v=0', 'm=audio 9 UDP/TLS/RTP/SAVPF 111', 'a=rtpmap:111 opus/48000/2', 'a=fmtp:111 minptime=10', 'm=video 9 UDP/TLS/RTP/SAVPF 96 97 102', 'a=rtpmap:96 VP8/90000',
  'a=rtpmap:97 rtx/90000', 'a=fmtp:97 apt=96', 'a=rtpmap:102 H264/90000', 'a=fmtp:102 packetization-mode=1;profile-level-id=42e01f', ''].join('\r\n');

test('the picture of a call does not begin as if the line were slow', async () => {
  const { w } = await placed(true);
  const pc = new w.Pc();
  await pc.setRemoteDescription({ type: 'offer', sdp: VIDEO });
  for (const s of [pc.remoteDescription.sdp, w.callOptions.sdpTransform(VIDEO)]) {
    assert.match(s, /^a=fmtp:96 x-google-start-bitrate=1500$/m);
    assert.match(s, /^a=fmtp:102 .*;x-google-start-bitrate=1500$/m);
    assert.match(s, /^a=fmtp:97 apt=96$/m);
    assert.doesNotMatch(s, /^a=fmtp:111 .*x-google/m);
    assert.equal(s.match(/x-google-start/g).length, 2);
  }
  const link = sdp('ME');
  await pc.setRemoteDescription({ type: 'offer', ...link });
  assert.equal(pc.remoteDescription.sdp, link.sdp);
});

test('on a poor line the picture gets smaller, but goes on moving', async () => {
  const { w, c, pc } = await placed(true);
  const p = { encodings: [{}] };
  pc.senders = [{ track: w.cam, getParameters: () => p, setParameters: async () => {} }];
  pc.remoteDescription = sdp('FRIEND2');
  c.emit('data', { k: 'callfp', cid: 'mc_1', fp: 'sha-256 friend2' });
  w.sounds();
  await settle();
  assert.equal(p.degradationPreference, 'maintain-framerate');
});

// ------------------------------------------------------------ friends

/** The page as the game starts it since 0.9: it says who is known. */
function shy(...friends) {
  const w = page();
  w.pp.start({ id: 'me', iceServers: ['stun'], friends });
  w.peer.options = { config: { iceServers: ['stun'] } };
  const main = w.peer;
  const connect = w.peer.connect.bind(w.peer);
  w.asked = [];
  w.peer.connect = (id, o) => { w.asked.push({ id, o, config: main.options.config }); return connect(id); };
  w.come = (id, metadata) => {
    const c = new Conn(id, new Pc(sdp('ME'), sdp('THEM')));
    c.metadata = metadata;
    c.closed = 0;
    c.close = () => { c.closed++; };
    w.peer.emit('connection', c);
    return c;
  };
  return w;
}

test('a stranger gets no connection, and so no address of ours', () => {
  const w = shy('friend');
  const c = w.come('mallory');
  assert.equal(c.closed, 1);
  assert.deepEqual(w.told('stranger').map((m) => m.peer), ['mallory']);
  c.open = true;
  c.emit('open');
  assert.equal(w.told('open').length, 0);
});

test('a friend does', () => {
  const w = shy('friend');
  const c = w.come('friend');
  c.open = true;
  c.emit('open');
  assert.equal(c.closed, 0);
  assert.equal(w.told('open').length, 1);
  assert.equal(w.told('stranger').length, 0);
});

test('a stranger who calls is not called back', () => {
  const w = shy('friend');
  const mc = new Media('mallory');
  w.peer.emit('call', mc);
  assert.equal(mc.closed, true);
  assert.equal(w.dialed.length, 0);
  assert.equal(w.told('incoming').length, 0);
  assert.deepEqual(w.told('stranger').map((m) => m.peer), ['mallory']);
});

test('who has been removed is a stranger from then on, who was added is not', () => {
  const w = shy('friend');
  w.pp.know(['other']);
  assert.equal(w.come('friend').closed, 1);
  assert.equal(w.come('other').closed, 0);
});

test('a note is taken from anybody, and the connection it came with is not answered', () => {
  const w = shy();
  const c = w.come('ann', { friend: '{"w":"ask"}' });
  assert.equal(c.closed, 1);
  assert.deepEqual(w.told('friend').map((m) => [m.peer, m.note]), [['ann', '{"w":"ask"}']]);
  assert.equal(w.told('stranger').length, 0);
  w.come('ann', { friend: 'x'.repeat(20000) });
  w.come('ann', { friend: { w: 'ask' } });
  assert.equal(w.told('friend').length, 1);
});

test('our own note goes out without an address, and later connections have theirs', () => {
  const w = shy();
  w.pp.friendNote('bob', 'hello');
  assert.equal(w.asked[0].o.metadata.friend, 'hello');
  assert.equal(w.asked[0].config.iceTransportPolicy, 'relay');
  assert.equal(w.asked[0].config.iceServers.length, 0);
  assert.deepEqual(w.peer.options.config, { iceServers: ['stun'] });
});

test('a connection that failed does not take the phone off the network', () => {
  const w = shy();
  w.peer.emit('open');
  const before = w.peer;
  w.peer.emit('error', { type: 'webrtc' });
  assert.equal(w.told('status').at(-1).s, 'online');
  assert.equal(w.peer, before);
});

test('asked under the id of a server, the phone says by a note where it is', () => {
  const w = shy();
  const main = w.peer;
  w.pp.alias('shown', { k: 'moved', id: 'me' });
  const alias = w.peer;
  const c = new Conn('ann', new Pc());
  c.metadata = { friend: '{"w":"ask","n":"n1"}' };
  let closed = 0;
  c.close = () => { closed++; };
  alias.emit('connection', c);
  assert.equal(closed, 1);
  assert.notEqual(alias, main);
  assert.equal(w.asked[0].id, 'ann');
  assert.deepEqual(JSON.parse(w.asked[0].o.metadata.friend), { w: 'moved', re: 'n1', d: { k: 'moved', id: 'me' } });
});

test('strangers may come by way of a server, which hides the address: the game decides', () => {
  const w = shy();
  w.pp.relay(true);
  w.pp.relayUp('ann');
  assert.deepEqual(w.told('open').map((m) => [m.peer, m.relay]), [['ann', true]]);
  const mc = new Media('ann');
  w.peer.emit('call', mc);
  assert.equal(w.told('incoming').length, 0);
});

// ------------------------------------------------------------ Air: players close by

const lastAir = (w) => w.told('air').at(-1);

test('air: a line of our own that is not there does not count as nobody', () => {
  const w = page();
  w.pp.airStart('air1', 'air2');
  const second = w.peer;
  second.open = false;
  w.pp.airSay('them', 'x', 'air2');
  assert.deepStrictEqual({ ...lastAir(w) }, { t: 'air', s: 'late', from: 'them' });
});

test('air: never more notes than the network takes, nor longer ones', () => {
  const w = page();
  w.pp.airStart('air1');
  const n = w.dialed.length;
  w.pp.airSay('them', '"'.repeat(3000), '');
  assert.strictEqual(w.dialed.length, n);
  for (let i = 0; i < 30; i++) w.pp.airSay('them', 'x', '');
  assert.strictEqual(w.dialed.length, n + 15);
  assert.strictEqual(lastAir(w).s, 'late');
});

test('air: through a portal the names that stay keep their connection', () => {
  const w = page();
  w.pp.airStart('air1', 'world1');
  const old = w.peer;
  let gone = 0;
  old.destroy = () => { gone++; };
  w.pp.airStart('air1', 'world2');
  assert.strictEqual(gone, 1);
  assert.strictEqual(w.peer.id, 'world2');
  assert.deepStrictEqual({ ...lastAir(w) }, { t: 'air', s: 'on', id: 'air1' });
});
