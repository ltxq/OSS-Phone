// NiaMania's rooms, where anybody can play along. Runs beside comms.js in the same hidden page.
// There is no server of ours. Whoever comes first takes a name that every phone knows (the hall) and keeps the list of
// open rooms until they go; then the next one does. What goes to the hall and back rides along with a connection request
// that offers no network address (relay only, and no relay): looking at the list tells nobody our IP. Only going into a
// room connects the two computers directly, with the one that opened it and with nobody else.
(() => {
  'use strict';
  const toGame = (o) => { try { window.__dsSend(JSON.stringify({ t: 'rooms', ...o })); } catch (e) { /* the game is gone */ } };
  const QUIET = { iceServers: [], iceTransportPolicy: 'relay' };
  const ASK_MS = 5000;
  const TELL_MS = 14000;
  const OLD_MS = 40000;
  const MOST_ROOMS = 60;
  const MOST_CARD = 600;
  const MOST_IN = 24;       // links to a room; the game says who of them may stay
  const MOST_SAID = 24000;
  const MOST_A_SECOND = 40;

  let cfg = null;           // { hall, hosts, iceServers }
  let notes = null;         // our own quiet peer: { peer, timer, wait }
  let hall = null;          // the hall, if we keep it: { peer, open }
  let claiming = null;
  const list = new Map();   // the hall's rooms: id -> { by, card, at }
  let looking = false;
  let card = null;          // of our own room: { id, text }
  let lastTold = 0;
  let lastAsked = 0;
  let room = null;          // { peer, id, own, links: Map(id -> conn) }
  let clock = null;

  const random = () => [...crypto.getRandomValues(new Uint8Array(10))].map((x) => x.toString(16).padStart(2, '0')).join('');

  function options(config) {
    // Always the first server: everybody has to come to the same one.
    const h = (cfg.hosts && cfg.hosts[0]) || { host: '0.peerjs.com', port: 443, secure: true, path: '/' };
    return { host: h.host, port: h.port, secure: h.secure, path: h.path || '/', key: h.key || 'peerjs', config, debug: 0 };
  }

  const gone = (p) => { if (p) { try { p.destroy(); } catch (e) {} } };

  function note(from, to, o) {
    if (!from || !from.open) return;
    const conn = from.connect(to, { metadata: { nia: o }, serialization: 'json' });
    if (!conn) return;
    conn.on('error', () => {});
    setTimeout(() => { try { conn.close(); } catch (e) {} }, 6000);
  }

  function heardNote(conn, then) {
    const o = conn.metadata && conn.metadata.nia;
    conn.on('error', () => {});
    setTimeout(() => { try { conn.close(); } catch (e) {} }, 800);
    if (o && typeof o === 'object') then(o);
  }

  // ------------------------------------------------------------ the hall

  function rooms() {
    const now = Date.now();
    const out = [];
    let size = 0;
    for (const [id, r] of list) {
      if (now - r.at > OLD_MS) { list.delete(id); continue; }
      size += r.card.length + id.length + 20;
      if (size < 11000) out.push({ id, card: r.card });
    }
    return out;
  }

  function atHall(from, o) {
    if (o.q === 'list') return { rooms: rooms() };
    if (typeof o.id !== 'string' || !/^ossnia1-r-[0-9a-f]{20}$/.test(o.id)) return null;
    const had = list.get(o.id);
    if (had && had.by !== from) return null;
    if (o.q === 'gone') list.delete(o.id);
    else if (o.q === 'tell' && typeof o.card === 'string' && o.card.length <= MOST_CARD && (had || list.size < MOST_ROOMS)) {
      // One room for each phone.
      for (const [id, r] of list) if (r.by === from && id !== o.id) list.delete(id);
      list.set(o.id, { by: from, card: o.card, at: Date.now() });
    }
    return null;
  }

  function claim() {
    if (hall || claiming || !cfg) return;
    claiming = setTimeout(() => {
      claiming = null;
      if (hall || !wanted()) return;
      const h = hall = { peer: new Peer(cfg.hall, options(QUIET)), open: false };
      const lost = () => { if (hall === h) hall = null; gone(h.peer); };
      h.peer.on('open', () => { if (hall !== h) return; h.open = true; list.clear(); lastTold = lastAsked = 0; beat(); });
      h.peer.on('connection', (conn) => heardNote(conn, (o) => {
        if (hall !== h) return;
        const back = atHall(conn.peer, o);
        if (back) note(h.peer, conn.peer, back);
      }));
      h.peer.on('disconnected', lost);
      // Mostly: somebody else was quicker.
      h.peer.on('error', (e) => { if (!e || e.type !== 'peer-unavailable') { lost(); lastAsked = lastTold = 0; } });
    }, Math.random() * 1500);
  }

  const wanted = () => looking || card !== null;

  function say(o) {
    if (hall) {
      if (!hall.open) return;
      const back = atHall('me', o);
      if (back) toGame({ s: 'list', rooms: back.rooms });
    } else note(notes && notes.peer, cfg.hall, o);
  }

  function beat() {
    if (!cfg || !wanted()) return;
    if (!notes) quietPeer();
    if (!(hall && hall.open) && !(notes && notes.peer.open)) return;
    const now = Date.now();
    if (card && now - lastTold > TELL_MS) { lastTold = now; say({ q: 'tell', id: card.id, card: card.text }); }
    if (looking && now - lastAsked > ASK_MS) { lastAsked = now; say({ q: 'list' }); }
  }

  function quietPeer() {
    const n = notes = { peer: new Peer('ossnia1-n-' + random(), options(QUIET)) };
    const again = (s) => {
      if (notes !== n) return;
      gone(n.peer);
      toGame({ s: 'net', on: false, why: s });
      setTimeout(() => { if (notes === n) notes = null; }, 3000);
    };
    n.peer.on('open', () => { if (notes === n) { toGame({ s: 'net', on: true }); lastAsked = lastTold = 0; beat(); } });
    n.peer.on('connection', (conn) => heardNote(conn, (o) => {
      if (notes === n && conn.peer === cfg.hall && Array.isArray(o.rooms)) toGame({ s: 'list', rooms: o.rooms.slice(0, MOST_ROOMS) });
    }));
    n.peer.on('disconnected', () => again('lost'));
    n.peer.on('error', (e) => { if (e && e.type === 'peer-unavailable') claim(); else if (!e || e.type !== 'webrtc') again(String(e && e.type)); });
  }

  function rest() {
    if (wanted()) return;
    clearTimeout(claiming);
    claiming = null;
    if (hall) { const h = hall; hall = null; gone(h.peer); }
    if (notes) { const n = notes; notes = null; gone(n.peer); }
    clearInterval(clock);
    clock = null;
  }

  function wake() { if (!clock) clock = setInterval(beat, 1000); beat(); }

  // ------------------------------------------------------------ in a room

  function link(r, conn) {
    let second = 0;
    let n = 0;
    conn.on('open', () => { if (room !== r) { conn.close(); return; } r.links.set(conn.peer, conn); toGame({ s: 'in', id: conn.peer }); });
    conn.on('data', (d) => {
      if (room !== r || r.links.get(conn.peer) !== conn || !d || typeof d !== 'object') return;
      const now = Math.floor(Date.now() / 1000);
      n = now === second ? n + 1 : 1;
      second = now;
      if (n > MOST_A_SECOND || JSON.stringify(d).length > MOST_SAID) return;
      toGame({ s: 'said', id: conn.peer, d });
    });
    const over = () => {
      if (room !== r) return;
      if (r.links.get(conn.peer) === conn) { r.links.delete(conn.peer); toGame({ s: 'out', id: conn.peer }); }
      else if (!r.own) toGame({ s: 'shut', why: 'gone' });
    };
    conn.on('close', over);
    conn.on('error', over);
  }

  function enter(id, own) {
    leave();
    const r = room = { peer: new Peer(own ? id : 'ossnia1-p-' + random(), options({ iceServers: cfg.iceServers })), id, own, links: new Map() };
    let first = true;
    r.peer.on('open', () => {
      if (room !== r || !first) return;
      first = false;
      if (own) toGame({ s: 'made' });
      else {
        link(r, r.peer.connect(id, { reliable: true, serialization: 'json' }));
        r.timer = setTimeout(() => { if (room === r && !r.links.size) toGame({ s: 'shut', why: 'slow' }); }, 20000);
      }
    });
    r.peer.on('connection', (conn) => {
      if (room !== r || !own || r.links.size >= MOST_IN) { conn.on('open', () => conn.close()); conn.on('error', () => {}); return; }
      link(r, conn);
    });
    r.peer.on('disconnected', () => {
      // Those who are in stay in; without the server nobody new finds the way.
      setTimeout(() => { if (room === r && !r.peer.destroyed && r.peer.disconnected) { try { r.peer.reconnect(); } catch (e) {} } }, 3000);
    });
    r.peer.on('error', (e) => {
      if (room !== r) return;
      const type = e && e.type;
      if (type === 'peer-unavailable') { if (!own) toGame({ s: 'shut', why: 'gone' }); }
      else if (first) toGame({ s: 'shut', why: 'net' });
    });
  }

  function leave() {
    const r = room;
    room = null;
    if (!r) return;
    clearTimeout(r.timer);
    for (const c of r.links.values()) { try { c.close(); } catch (e) {} }
    // What was said last still has to get out.
    setTimeout(() => gone(r.peer), 400);
  }

  window.nia = {
    start(o) { cfg = o; },
    look(on) { looking = on; if (on) { lastAsked = 0; wake(); } else rest(); },
    make() { enter('ossnia1-r-' + random(), true); },
    join(id) { enter(id, false); },
    /** What the list says about our room. */
    card(text) {
      if (!room || !room.own) return;
      card = { id: room.id, text };
      lastTold = 0;
      wake();
    },
    say(id, d) { const c = room && room.links.get(id); if (c && c.open) c.send(d); },
    all(d) { if (room) for (const c of room.links.values()) if (c.open) c.send(d); },
    drop(id) { const c = room && room.links.get(id); if (c) setTimeout(() => { try { c.close(); } catch (e) {} }, 300); },
    leave() {
      if (card) { say({ q: 'gone', id: card.id }); card = null; }
      leave();
      setTimeout(rest, 1500);
    },
    /** For checks. */
    keeps: () => !!(hall && hall.open),
  };
})();
