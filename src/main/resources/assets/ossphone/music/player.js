// The page that plays the songs of the Music app (dev.ossphone.music.MusicPlayer). Nobody sees it.
(() => {
  const audio = new Audio();
  audio.preload = 'auto';
  const send = o => window.__dsSend(JSON.stringify(o));
  let id = 0;
  let last = '';
  const tell = () => {
    const now = JSON.stringify({ k: 'music', id, t: Math.round(audio.currentTime * 10) / 10,
      d: isFinite(audio.duration) ? audio.duration : 0, on: !audio.paused && !audio.ended });
    if (now !== last) {
      last = now;
      send(JSON.parse(now));
    }
  };
  for (const e of ['play', 'playing', 'pause', 'seeked', 'durationchange', 'timeupdate']) audio.addEventListener(e, tell);
  audio.addEventListener('ended', () => { tell(); send({ k: 'ended', id }); });
  audio.addEventListener('error', () => { if (audio.error && id) send({ k: 'bad', id }); });
  const go = () => Promise.resolve(audio.play()).catch(e => { if (e.name === 'NotSupportedError') send({ k: 'bad', id }); });
  window.phoneMusic = {
    load(newId, url, at, on, title, artist) {
      id = newId;
      audio.src = url;
      if (at > 0) audio.addEventListener('loadedmetadata', () => { audio.currentTime = at; }, { once: true });
      if (navigator.mediaSession) navigator.mediaSession.metadata = new MediaMetadata({ title, artist });
      if (on) go();
      tell();
    },
    play: go,
    pause() { audio.pause(); },
    seek(t) { audio.currentTime = t; tell(); },
    volume(v) { audio.volume = v; }
  };
  // The media keys of the keyboard, while this is what plays.
  if (navigator.mediaSession) {
    const keys = { play: go, pause: () => audio.pause(), nexttrack: () => send({ k: 'next' }), previoustrack: () => send({ k: 'previous' }) };
    for (const [name, action] of Object.entries(keys)) {
      try { navigator.mediaSession.setActionHandler(name, action); } catch (e) {}
    }
  }
  send({ k: 'ready' });
})();
