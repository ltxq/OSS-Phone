// The scripts of the TokTok page, in a hidden Chrome or Edge with a stand-in for the site: node --test tools/tests
// Nothing is loaded from TikTok, every request is answered here.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');

const DIR = path.join(__dirname, '../../src/main/resources/assets/ossphone/tiktok/bridge');
const SRC = 'window.__dsConfig={showCaption:true,autoScroll:true,muted:true};\n' + ['common.js', 'tiktok.js'].map((f) => fs.readFileSync(path.join(DIR, f), 'utf8')).join('\n');
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

function browser() {
  const env = process.env;
  const win = [env['ProgramFiles'], env['ProgramFiles(x86)'], env['LOCALAPPDATA']].filter(Boolean)
    .flatMap((d) => [path.join(d, 'Google/Chrome/Application/chrome.exe'), path.join(d, 'Microsoft/Edge/Application/msedge.exe')]);
  return [...win, '/usr/bin/google-chrome', '/usr/bin/chromium', '/usr/bin/chromium-browser', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome']
    .find((f) => fs.existsSync(f));
}
const EXE = browser();

// A picture that moves, so that there is a video that plays.
const PLAYING = `<video id="v" muted autoplay style="width:240px;height:500px"></video><script>
  const c=document.createElement('canvas'); c.width=90; c.height=160; const g=c.getContext('2d'); let n=0;
  setInterval(()=>{g.fillStyle=n++%2?'#a33':'#3a3';g.fillRect(0,0,90,160)},50);
  const v=document.getElementById('v'); v.srcObject=c.captureStream(); v.play();
</script>`;
const FEED = '<title>For you</title><main><div id="column-list-container" style="height:700px;overflow-y:scroll"><article style="height:700px">one</article><article style="height:700px">two</article></div></main>';
const DRAMA = '<title>Drama</title><nav data-e2e="side-nav-shell-new">menu of the big site</nav>' + PLAYING;

async function site(pages, start) {
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'ossphone-toktok-test-'));
  const child = spawn(EXE, ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + profile, '--no-first-run', '--no-default-browser-check',
    '--disable-sync', '--disable-extensions', '--disable-background-networking', '--disable-component-update', '--autoplay-policy=no-user-gesture-required', '--mute-audio', 'about:blank'], { stdio: 'ignore' });
  let port;
  for (let i = 0; i < 150 && !port; i++) {
    await wait(100);
    try { port = fs.readFileSync(path.join(profile, 'DevToolsActivePort'), 'utf8').split('\n')[0]; } catch { }
  }
  const target = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === 'page');
  const ws = new WebSocket(target.webSocketDebuggerUrl);
  await new Promise((r) => { ws.onopen = r; });
  let last = 0;
  const waiting = new Map();
  const visits = [];
  const send = (method, params = {}) => new Promise((r) => { waiting.set(++last, r); ws.send(JSON.stringify({ id: last, method, params })); });
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.id) { waiting.get(m.id)(m.result || m); return; }
    if (m.method !== 'Fetch.requestPaused') return;
    const p = new URL(m.params.request.url).pathname;
    const page = m.params.resourceType === 'Document' ? pages[p] : null;
    if (page) visits.push(p);
    send('Fetch.fulfillRequest', { requestId: m.params.requestId, responseCode: page ? 200 : 404, responseHeaders: [{ name: 'content-type', value: 'text/html' }],
      body: Buffer.from('<!doctype html><body>' + (page || '')).toString('base64') });
  };
  await send('Page.enable');
  await send('Fetch.enable', { patterns: [{ urlPattern: '*' }] });
  await send('Emulation.setDeviceMetricsOverride', { width: 360, height: 768, deviceScaleFactor: 1, mobile: false });
  // What the phone hears from the page.
  await send('Page.addScriptToEvaluateOnNewDocument', { source: SRC });
  await send('Page.navigate', { url: 'https://www.tiktok.com' + start });
  const ev = async (expression) => ((await send('Runtime.evaluate', { expression, returnByValue: true })).result || {}).value;
  const until = async (expression, ms) => {
    for (const end = Date.now() + ms; Date.now() < end; await wait(50)) if (await ev(expression)) return true;
    return false;
  };
  return {
    ev, until, visits,
    // Whether a person sees anything of the page itself.
    bare: () => ev('document.body.checkVisibility({opacityProperty:true,visibilityProperty:true})'),
    async close() {
      const gone = new Promise((r) => child.once('exit', r));
      send('Browser.close');
      await Promise.race([gone, wait(5000)]);
      ws.close();
      try { fs.rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }); } catch { }
    }
  };
}

const opts = { skip: !EXE ? 'no Chrome or Edge here' : typeof WebSocket === 'undefined' ? 'needs Node.js 22' : false, timeout: 60000 };
// Two at once: each has a browser of its own.
test.describe('TokTok page', { concurrency: 2 }, () => {

test('the site wanders off to its drama page: the phone goes back to the feed and does not show the big site', opts, async () => {
  const s = await site({ '/foryou': FEED, '/shortdrama': DRAMA }, '/foryou');
  try {
    assert.ok(await s.until('document.documentElement.getAttribute("data-ds-tt")==="1"', 5000), 'the feed is up');
    // The site does it without loading a new page.
    await s.ev(`history.pushState({},'','/shortdrama'); document.body.innerHTML='<nav>menu of the big site</nav><video id="v"></video>'; 1`);
    await wait(260);
    if (await s.ev('location.pathname') === '/shortdrama') assert.equal(await s.bare(), false, 'the big site is not shown');
    assert.ok(await s.until('location.pathname==="/foryou" && document.title==="For you"', 4000), 'back in the feed');
    assert.equal(await s.bare(), true, 'the feed shows');
  } finally { await s.close(); }
});

test('a page with a video that plays is no feed either', opts, async () => {
  const s = await site({ '/foryou': FEED, '/shortdrama': DRAMA }, '/shortdrama');
  try {
    assert.ok(await s.until('location.pathname==="/foryou"', 5000), 'back in the feed');
  } finally { await s.close(); }
});

test('when the site always leaves the feed, it is tried a few times and then given up; a swipe tries again', opts, async () => {
  const away = FEED + '<script>setTimeout(()=>{location.href="/shortdrama"},30)</script>';
  const s = await site({ '/foryou': away, '/shortdrama': DRAMA }, '/foryou');
  try {
    await wait(9000);
    const n = s.visits.filter((p) => p === '/foryou').length;
    assert.ok(n >= 2 && n <= 5, 'tried ' + n + ' times');
    await wait(1500);
    assert.equal(s.visits.filter((p) => p === '/foryou').length, n, 'no more tries by itself');
    assert.equal(await s.ev('location.pathname'), '/shortdrama');
    assert.equal(await s.bare(), false, 'the big site stays hidden');
    await s.ev('window.__doomscrolling.next(); 1');
    await wait(1200);
    assert.ok(s.visits.filter((p) => p === '/foryou').length > n, 'the swipe tried again');
  } finally { await s.close(); }
});

test('sign in and the check for people are left alone', opts, async () => {
  const s = await site({ '/foryou': FEED, '/login/qrcode': '<title>Log in</title><h1>Scan</h1>', '/explore': '<title>Explore</title><div id="captcha_container" style="width:300px;height:300px">Slide</div>' }, '/login/qrcode');
  try {
    await wait(3000);
    assert.equal(await s.ev('location.pathname'), '/login/qrcode');
    assert.equal(await s.bare(), true, 'the code to scan shows');
    await s.ev('location.href="/explore"; 1');
    await wait(3000);
    assert.equal(await s.ev('location.pathname'), '/explore', 'a check is not run away from');
    assert.equal(await s.bare(), true, 'the check shows');
  } finally { await s.close(); }
});
});
