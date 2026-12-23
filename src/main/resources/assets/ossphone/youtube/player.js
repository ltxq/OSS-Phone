// The player window of MeTube (dev.ossphone.youtube.LongPlayer): YouTube's embedded player in an ordinary browser.
// The page shares its own tab, cropped to the video, and sends the pictures to the phone. In the player without a
// window (address ends in ?embed, see EmbedMain) the pictures are taken from outside: only the video is shown.
(() => {
  const base = location.href.replace(/[^/]*$/, '');
  const box = document.getElementById('box');
  const button = document.getElementById('go');
  const hint = document.getElementById('hint');
  let player = null;
  let ready = false;
  const embed = location.search === '?embed';
  let sharing = embed;
  let playing = true;
  let error = 0;
  let wanted = null;
  let volume = null;

  const run = {
    load(id, start) {
      error = 0;
      wanted = [id, start];
      playing = true;
      if (ready && sharing) player.loadVideoById({ videoId: id, startSeconds: start });
    },
    play() { playing = true; if (ready) player.playVideo(); },
    pause() { playing = false; if (ready) player.pauseVideo(); },
    volume(v) { volume = v; if (ready) player.setVolume(v); },
    seek(t) { if (ready) player.seekTo(t, true); }
  };

  window.onYouTubeIframeAPIReady = () => {
    player = new YT.Player('player', {
      width: 854, height: 480,
      playerVars: { playsinline: 1, controls: 0, rel: 0, origin: location.origin },
      events: {
        onReady() {
          ready = true;
          if (volume !== null) player.setVolume(volume);
          // Asked for while this page was still loading.
          if (sharing && wanted) {
            const go = playing;
            run.load(...wanted);
            if (!go) run.pause();
          }
        },
        onError(e) { error = e.data; } }
    });
  };

  // The phone answers at once when there is something to do, else after a moment. Browsers slow down the timers of a
  // page nobody sees, so none is used here.
  const round = async () => {
    try {
      const on = ready && player.getVideoData ? player.getVideoData() : null;
      const state = {
        ready, sharing, error, id: on && on.video_id || '',
        st: ready ? player.getPlayerState() : -1,
        t: ready && player.getCurrentTime() || 0, d: ready && player.getDuration() || 0
      };
      const answer = await fetch(base + 'state', { method: 'POST', body: JSON.stringify(state) });
      for (const [name, ...args] of await answer.json()) run[name](...args);
    } catch (e) {
      // The phone is gone or busy; the next round tries again.
      await new Promise(done => setTimeout(done, 500));
    }
    round();
  };
  round();

  // Pictures are made in a worker, no bigger than the phone's screen, and dropped while two are on their way.
  const work = `onmessage = async e => {
    const { frames, url, w, h } = e.data;
    const reader = frames.getReader();
    let sending = 0, n = 0, canvas = null, g = null;
    for (;;) {
      const { value: f, done } = await reader.read();
      if (done) break;
      if (sending > 1) { f.close(); continue; }
      const k = Math.min(1, w / f.displayWidth, h / f.displayHeight);
      const cw = Math.round(f.displayWidth * k), ch = Math.round(f.displayHeight * k);
      sending++;
      if (!canvas || canvas.width !== cw || canvas.height !== ch) {
        canvas = new OffscreenCanvas(cw, ch);
        g = canvas.getContext('2d', { alpha: false });
      }
      g.drawImage(f, 0, 0, cw, ch);
      f.close();
      const at = ++n;
      canvas.convertToBlob({ type: 'image/jpeg', quality: 0.8 })
        .then(b => fetch(url + '?n=' + at, { method: 'POST', body: b })).catch(() => {}).finally(() => sending--);
    }
  }`;

  const stopped = () => {
    sharing = false;
    if (ready) player.pauseVideo();
    button.style.display = '';
    hint.textContent = '';
  };

  if (embed) document.body.className = 'embed';

  button.onclick = async () => {
    try {
      const size = { width: { max: 910 }, height: { max: 512 }, frameRate: { ideal: 30, max: 30 } };
      const stream = await navigator.mediaDevices.getDisplayMedia({
        video: size, audio: false, preferCurrentTab: true, selfBrowserSurface: 'include'
      });
      const track = stream.getVideoTracks()[0];
      // Only the video may leave this window. Another tab or screen picked by mistake can not be cropped: stop then.
      try {
        await track.cropTo(await CropTarget.fromElement(box));
      } catch (e) {
        track.stop();
        hint.textContent = 'Please choose "This tab" / โปรดเลือก "แท็บนี้"';
        return;
      }
      track.onended = stopped;
      const frames = new MediaStreamTrackProcessor({ track }).readable;
      const worker = new Worker(URL.createObjectURL(new Blob([work], { type: 'text/javascript' })));
      worker.postMessage({ frames, url: base + 'frame', w: 910, h: 512 }, [frames]);
      sharing = true;
      button.style.display = 'none';
      hint.textContent = 'Playing on your phone. Keep this window open behind the game, do not minimize it. / '
        + 'กำลังเล่นบนมือถือในเกม เปิดหน้าต่างนี้ไว้หลังเกม อย่าย่อ';
      if (wanted) run.load(...wanted);
    } catch (e) {
      hint.textContent = 'Not shared yet / ยังไม่ได้แชร์';
    }
  };
})();
