// Runs in every page of the MeTube app (dev.ossphone.youtube.MeTube), after phone.js.
(() => {
  if (window.top !== window || window.__metube) return;
  window.__metube = true;
  const send = o => { try { window.__dsSend(JSON.stringify(o)); } catch (e) {} };

  if (location.hostname === 'accounts.google.com') {
    // Nothing can be typed into the hidden browser: the phone opens a normal window for signing in instead.
    const t = setInterval(() => {
      if (document.querySelector('input[type=email],input[type=password]')) {
        clearInterval(t);
        send({ k: 'login' });
      }
    }, 300);
    return;
  }
  if (!/(^|\.)youtube\.com$/.test(location.hostname)) return;

  // In the system's browser engine YouTube's mobile site shows everything but does not play. There every video, Shorts
  // too, plays in the phone's own player, and the page is told that it may not start one by itself.
  const all = !!(window.webkit && window.webkit.messageHandlers || window.chrome && window.chrome.webview);
  if (all) HTMLMediaElement.prototype.play = () => Promise.reject(new DOMException('Not allowed', 'NotAllowedError'));

  // The phone has its own bar on top. "mt-wide" is the sideways screen: only the player, over everything.
  const css = `
    ytm-mobile-topbar-renderer, yt-top-bar-view-model, #video-preview-portal, ytm-video-preview { display: none !important; }
    ytm-app { padding-top: 0 !important; }
    #player-container-id { top: 0 !important; }
    html.mt-wide, html.mt-wide body { overflow: hidden !important; }
    html.mt-wide ytm-pivot-bar-renderer { display: none !important; }
    html.mt-wide #player-container-id { position: fixed !important; inset: 0 !important; width: 100vw !important;
      height: 100vh !important; max-width: none !important; margin: 0 !important; padding: 0 !important;
      z-index: 2147483000 !important; background: #000 !important; }
    html.mt-wide #player-container-id #player, html.mt-wide #player-container-id #movie_player,
    html.mt-wide #player-container-id .html5-video-container { position: absolute !important; inset: 0 !important;
      width: 100% !important; height: 100% !important; max-width: none !important; padding: 0 !important; }
    html.mt-wide #player-container-id video { left: 0 !important; top: 0 !important; width: 100% !important;
      height: 100% !important; object-fit: contain !important; }`;
  const style = document.createElement('style');
  style.textContent = css;
  const keepStyle = () => {
    const at = document.head || document.documentElement;
    if (at && !style.isConnected) at.appendChild(style);
  };

  // YouTube's own full screen button turns the phone.
  const full = () => { send({ k: 'fullscreen' }); return Promise.resolve(); };
  for (const [of, name] of [[Element, 'requestFullscreen'], [Element, 'webkitRequestFullscreen'], [HTMLVideoElement, 'webkitEnterFullscreen']]) {
    Object.defineProperty(of.prototype, name, { value: full, configurable: true });
  }

  // YouTube's own search box: typing happens in the phone's field.
  const searchBox = e => {
    const t = e.target instanceof Element ? e.target : null;
    if (t && t.closest('ytm-search-bar-entry-point-view-model')) {
      e.preventDefault();
      e.stopImmediatePropagation();
      if (e.type === 'click') send({ k: 'type' });
    }
  };
  for (const type of ['mousedown', 'click']) addEventListener(type, searchBox, true);

  window.__metubeWide = on => {
    document.documentElement.classList.toggle('mt-wide', on);
    if (on) scrollTo(0, 0);
    dispatchEvent(new Event('resize'));
  };

  // Shorts only change with a finger's swipe, so the phone's scrolling is turned into one.
  let swiping = false;
  window.__metubeSwipe = down => {
    const el = document.elementFromPoint(innerWidth / 2, innerHeight / 2);
    if (!el || swiping) return;
    swiping = true;
    const x = innerWidth / 2;
    let y = innerHeight * (down ? 0.8 : 0.2);
    const touch = type => {
      const at = { identifier: 1, target: el, clientX: x, clientY: y, pageX: x, pageY: y, screenX: x, screenY: y };
      const own = typeof TouchEvent === 'function' && typeof Touch === 'function';
      const t = own ? new Touch(at) : at;
      const on = type === 'touchend' ? [] : [t];
      const lists = { touches: on, targetTouches: on, changedTouches: [t] };
      const options = { bubbles: true, cancelable: true, composed: true };
      // WebKit on a Mac has no touch events to make: an ordinary one with the same fields does.
      el.dispatchEvent(own ? new TouchEvent(type, { ...options, ...lists }) : Object.assign(new Event(type, options), lists));
    };
    touch('touchstart');
    let left = 12;
    const timer = setInterval(() => {
      y += (down ? -1 : 1) * innerHeight * 0.045;
      touch('touchmove');
      if (--left === 0) {
        clearInterval(timer);
        touch('touchend');
        swiping = false;
      }
    }, 16);
  };

  // Now and then YouTube asks to open its app instead. It pauses the video until it is closed, covers Shorts, and
  // sideways it is out of sight behind the player: closed with its own button, which also lets the video go on.
  // Only the one that leads to the app; anything else YouTube says stays.
  const closeAppOffer = () => {
    for (const box of document.querySelectorAll('yt-enforcement-message-view-model')) {
      const toApp = [...box.querySelectorAll('a[href]')].some(a => /^(intent|vnd\.youtube|youtube):/.test(a.getAttribute('href')));
      const close = box.querySelector('button[aria-label]');
      if (toApp && close && close.getClientRects().length) close.click();
    }
  };

  // The phone's volume. YouTube's own mobile page has none.
  let volume = -1;
  window.__metubeVolume = v => { volume = v; };

  let last = '';
  let heard = '';
  let longId = '';
  setInterval(() => {
    keepStyle();
    closeAppOffer();
    const watch = location.pathname === '/watch';
    const shorts = location.pathname.startsWith('/shorts/');
    const id = watch ? new URLSearchParams(location.search).get('v') || '' : shorts ? location.pathname.split('/')[2] : '';
    const player = document.querySelector('#player-container-id #movie_player');
    const video = player && player.querySelector('video');
    // YouTube ends a video after a minute in this browser: longer ones play in the phone's player window instead.
    if (!all && watch && id && video && longId !== id && player.getDuration) {
      const data = player.getVideoData && player.getVideoData();
      if (data && data.video_id === id && (player.getDuration() > 55 || data.isLive)) longId = id;
    }
    const long = id !== '' && (all || watch && longId === id);
    if (long && !all && !video?.paused) video?.pause();
    // Videos start without sound in a browser nobody has clicked in. Once per video, so muting by hand stays.
    if (id && video && !long && heard !== id && (!watch || video.duration > 0) && !video.paused && video.readyState > 2) {
      heard = id;
      if (video.muted) {
        if (player.unMute) player.unMute();
        video.muted = false;
      }
    }
    if (volume >= 0 && player && player.getVolume && Math.round(player.getVolume()) !== volume) player.setVolume(volume);
    const state = {
      k: 'state', vol: volume, watch, shorts, id, long,
      start: watch ? parseInt(new URLSearchParams(location.search).get('t')) || 0 : 0, home: location.pathname === '/',
      // Signed in? Not known before the page has told.
      user: window.ytcfg && ytcfg.get ? !!ytcfg.get('LOGGED_IN') : null,
      wide: document.documentElement.classList.contains('mt-wide'),
      // Every few seconds is enough to come back to the same place.
      t: watch && video ? Math.floor(video.currentTime / 3) * 3 : 0
    };
    const json = JSON.stringify(state);
    if (json !== last) {
      last = json;
      send(state);
    }
  }, 200);
})();
