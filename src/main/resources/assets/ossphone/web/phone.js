// Runs in every page the phone shows (dev.ossphone.web.PhonePage), before the page's own scripts.
(() => {
  if (window.__phone) return;
  Object.defineProperty(window, '__phone', { value: true });
  const top = window.top === window;
  const send = o => { try { window.__dsSend(JSON.stringify(o)); } catch (e) {} };

  // ---- Typing: the phone sends what is typed on the keyboard once a field was tapped. Fields that a page chooses
  // by itself do not count, as on a real phone.
  const inner = () => {
    let e = document.activeElement;
    while (e && e.shadowRoot && e.shadowRoot.activeElement) e = e.shadowRoot.activeElement;
    return e;
  };
  const isField = e => !!e && !e.disabled && !e.readOnly && (e.isContentEditable || e.tagName === 'TEXTAREA'
    || e.tagName === 'INPUT' && !/^(button|checkbox|radio|submit|reset|range|color|file|image|hidden)$/i.test(e.type));
  let typing = false;
  let tapped = -1e9;
  const look = () => {
    const on = isField(inner()) && (typing || performance.now() - tapped < 1200);
    if (on !== typing) {
      typing = on;
      send({ k: 'field', on });
    }
  };
  addEventListener('mouseup', () => {
    tapped = performance.now();
    for (const wait of [0, 60, 300, 800]) setTimeout(look, wait);
  }, true);
  addEventListener('focusin', () => setTimeout(look), true);
  addEventListener('focusout', () => setTimeout(look, 30), true);
  window.__phoneBlur = () => { const e = inner(); if (e) e.blur(); };

  // ---- Lists open on the phone: the system's own would open somewhere on the computer's screen.
  let list = null;
  addEventListener('mousedown', e => {
    const t = e.composedPath()[0];
    const at = t instanceof Element ? t : null;
    const select = at && at.closest('select');
    if (select && !select.multiple && select.size < 2) {
      e.preventDefault();
      if (!select.disabled) {
        list = select;
        send({ k: 'select', at: select.selectedIndex,
          options: [...select.options].slice(0, 400).map(o => ({ t: (o.label || o.text).slice(0, 120), off: o.disabled })) });
      }
    } else if (at && at.closest('input[type=color],input[type=file]')) {
      e.preventDefault();
    }
  }, true);
  window.__phoneSelect = i => {
    if (!list) return;
    list.selectedIndex = i;
    for (const type of ['input', 'change']) list.dispatchEvent(new Event(type, { bubbles: true }));
    list = null;
  };

  // ---- One page at a time: what would open a new window opens here.
  window.open = url => {
    if (url) {
      try { (top ? window : window.top).location.href = new URL(url, location.href).href; } catch (e) {}
    }
    return null;
  };
  addEventListener('click', e => {
    const a = e.target instanceof Element ? e.target.closest('a[target]') : null;
    if (a && !/^_(self|top|parent)$/.test(a.target)) a.target = '_self';
    if (e.target instanceof Element && e.target.closest('input[type=file]')) e.preventDefault();
  }, true);

  // ---- No camera, microphone, place or notifications for pages.
  const no = () => Promise.reject(new DOMException('Not allowed on this phone', 'NotAllowedError'));
  const put = (o, key, value) => { try { Object.defineProperty(o, key, { value, configurable: true }); } catch (e) {} };
  if (navigator.mediaDevices) {
    put(navigator.mediaDevices, 'getUserMedia', no);
    put(navigator.mediaDevices, 'getDisplayMedia', no);
  }
  if (navigator.geolocation) {
    const refuse = (ok, fail) => { if (fail) setTimeout(() => fail({ code: 1, message: 'Not allowed on this phone', PERMISSION_DENIED: 1 })); return 0; };
    put(navigator.geolocation, 'getCurrentPosition', refuse);
    put(navigator.geolocation, 'watchPosition', refuse);
  }

  // ---- The computer's own dialogs would wait for someone who can not see them.
  window.alert = text => send({ k: 'alert', text: String(text).slice(0, 300) });
  window.confirm = () => false;
  window.prompt = () => null;

  // ---- WebView2: out of sight, what plays stops, and later goes on.
  if (window.chrome && window.chrome.webview) {
    let paused = [];
    document.addEventListener('visibilitychange', () => {
      if (document.hidden) {
        paused = [...document.querySelectorAll('video,audio')].filter(m => !m.paused);
        paused.forEach(m => m.pause());
      } else {
        paused.forEach(m => Promise.resolve(m.play()).catch(() => {}));
        paused = [];
      }
    });
  }

  // ---- A finger held on the page (PagePictures): what is there, and the bytes of a picture for the phone's photos.
  if (!top) return;
  const get = window.fetch.bind(window);
  const MOST = 30000000;
  let held = null;
  let heldAt = '';
  const under = (root, x, y) => {
    const all = [];
    for (const e of root.elementsFromPoint(x, y).slice(0, 12)) {
      if (e.shadowRoot && root !== e.shadowRoot && all.length < 40) all.push(...under(e.shadowRoot, x, y));
      if (!all.includes(e)) all.push(e);
    }
    return all;
  };
  const pictureOf = e => {
    if (e.tagName === 'IMG') return e.naturalWidth > 16 || !e.complete ? e.currentSrc || e.src : '';
    if (e.tagName === 'INPUT' && e.type === 'image') return e.src;
    if (e.tagName === 'VIDEO') return e.poster;
    if (e.localName === 'image' && e.href && e.href.baseVal) return new URL(e.href.baseVal, document.baseURI).href;
    if (e === document.body || e === document.documentElement) return '';
    const back = /url\((["']?)(.*?)\1\)/.exec(getComputedStyle(e).backgroundImage);
    return back ? new URL(back[2], document.baseURI).href : '';
  };
  window.__phoneHold = (x, y, t) => {
    let img = '';
    let link = '';
    held = null;
    heldAt = '';
    try {
      const all = under(document, x, y);
      const a = all.length && all[0].closest('a[href]') || all.find(e => e.localName === 'a' && e.href);
      if (a && typeof a.href === 'string') link = a.href;
      for (const e of all) {
        const s = pictureOf(e);
        if (s && /^(https?|data|blob):/i.test(s)) {
          held = e;
          heldAt = s;
          // One made by the page can be very long, and only means something here.
          img = /^https?:/i.test(s) ? s : 'page:';
          break;
        }
      }
    } catch (e) {}
    send({ k: 'held', t, img: img.slice(0, 8000), link: link.length > 8000 ? '' : link });
  };
  const base64 = blob => new Promise((ok, fail) => {
    const r = new FileReader();
    r.onload = () => ok(String(r.result).replace(/^[^,]*,/, ''));
    r.onerror = fail;
    r.readAsDataURL(blob);
  });
  const drawn = (what, w, h) => {
    if (!w || !h || w * h > 40000000) return '';
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    c.getContext('2d').drawImage(what, 0, 0);
    return c.toDataURL('image/png').replace(/^[^,]*,/, '');
  };
  window.__phonePicture = async (t, url) => {
    const from = url || heldAt;
    let data = '';
    try {
      const stop = new AbortController();
      setTimeout(() => stop.abort(), 8000);
      const r = await get(from, { signal: stop.signal });
      const b = r.ok ? await r.blob() : null;
      if (b && b.size <= MOST) data = await base64(b);
    } catch (e) {}
    // Not every page may ask for its own pictures again. One of another site can't be drawn: the phone gets it itself.
    try { if (!data && held && held.tagName === 'IMG' && from === heldAt) data = drawn(held, held.naturalWidth, held.naturalHeight); } catch (e) {}
    send({ k: 'picture', t, data });
  };
  window.__phoneTurn = async (t, data, type) => {
    let png = '';
    try {
      const p = await createImageBitmap(new Blob([Uint8Array.from(atob(data), c => c.charCodeAt(0))], { type }));
      png = drawn(p, p.width, p.height);
    } catch (e) {}
    send({ k: 'picture', t, data: png });
  };

  // ---- "Full screen" fills the phone and turns it.
  // The hidden Chrome does not tell where the page is; the system's engines do.
  if (!(window.webkit && window.webkit.messageHandlers) && !(window.chrome && window.chrome.webview)) {
    let told = '';
    const tell = () => {
      const now = JSON.stringify({ k: 'doc', url: location.href, title: document.title, loading: document.readyState === 'loading' });
      if (now !== told) {
        told = now;
        send(JSON.parse(now));
      }
    };
    tell();
    setInterval(tell, 250);
    // Back on a page that was kept as it was: tell again.
    addEventListener('pageshow', e => { if (e.persisted) { told = ''; tell(); } });
  }

  let full = null;
  const style = document.createElement('style');
  style.textContent = `.phone-full { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important;
    max-width: none !important; max-height: none !important; margin: 0 !important; z-index: 2147483647 !important; background: #000 !important; }
    video.phone-full { object-fit: contain !important; }`;
  const setFull = el => {
    if (full) full.classList.remove('phone-full');
    full = el;
    if (el) {
      if (!style.isConnected) (document.head || document.documentElement).appendChild(style);
      el.classList.add('phone-full');
    }
    send({ k: 'full', on: !!el });
    (el || document).dispatchEvent(new Event('fullscreenchange', { bubbles: true }));
    dispatchEvent(new Event('resize'));
  };
  const enter = function () { setFull(this); return Promise.resolve(); };
  const leave = () => { if (full) setFull(null); return Promise.resolve(); };
  for (const name of ['requestFullscreen', 'webkitRequestFullscreen', 'webkitRequestFullScreen']) put(Element.prototype, name, enter);
  for (const name of ['webkitEnterFullscreen', 'webkitEnterFullScreen']) put(HTMLVideoElement.prototype, name, enter);
  for (const name of ['exitFullscreen', 'webkitExitFullscreen', 'webkitCancelFullScreen']) put(Document.prototype, name, leave);
  for (const name of ['fullscreenEnabled', 'webkitFullscreenEnabled']) {
    try { Object.defineProperty(Document.prototype, name, { get: () => true, configurable: true }); } catch (e) {}
  }
  for (const name of ['fullscreenElement', 'webkitFullscreenElement']) {
    try { Object.defineProperty(Document.prototype, name, { get: () => full, configurable: true }); } catch (e) {}
  }
  window.__phoneLeaveFull = leave;
})();
