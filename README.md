<p align="center"><img src="docs/logo.png" alt="OSS Phone logo" width="160"></p>

# OSS Phone

A client-side Fabric mod for Minecraft 26.3 (Java 25): a 3D smartphone you hold in your hand, running its own
little phone OS: home screen, apps, a short-video feed, and free peer-to-peer voice/video calls and chat
between players.

Formerly called Pocket Phone. Updating from it keeps your settings, notes, call identity, contacts, chats and
TokTok sign-in: they are moved to the new names on first start. Remove the old `pocketphone-*.jar` from `mods`.

## Keys (change them in Options > Controls > Key Binds > OSS Phone)
- **Y**: take the phone out / put it away
- **J**: keep holding the phone and play; press again to use it
- **Z**: bring the phone to the middle of the screen, bigger; press again to put it back
- **Esc**: back inside an app, or go home; at the home screen it puts the phone away
- Click to tap, drag to swipe, mouse wheel to scroll; drag the bar at the bottom up (or click it) to go home

## Apps
- **Phone**: recent calls, contacts, network status; voice and video calls
- **Contacts**: add players by their Minecraft name, or with one tap from the players on your server
- **Messages**: chat; messages are kept on your computer and delivered when both players are online
- **Camera** and **Photos**: take pictures of the world or selfies
- **TokTok**: a short-video feed (TikTok's website in a hidden Chrome/Edge), **MeTube** (YouTube: search, full videos, full screen sideways), **Weather**, **Maps**, **Clock**, **Calendar**, **Notes**,
  **Calculator**, **Store** (install/remove optional apps), **Settings**

### Calls and chat
- Peer-to-peer WebRTC through a hidden headless Chrome/Edge page, using the free public PeerJS server
  (`0.peerjs.com`) only to find each other, plus Google STUN. No account and no paid server.
- Each player has an Ed25519 key (`<minecraft>/ossphone/comms/identity.json`). Contacts are trusted on first
  use; if a contact's key changes, the phone warns you and stops talking to them until you trust the new key.
  Each contact page shows a safety code you can compare.
- Video calls: the front camera draws your own character into a separate picture, so the game view never turns
  around; once a call connects, the mouse and keys go back to the game and you can keep playing.
- Some networks need a TURN server; add your own in Phone > Network.
- `assets/ossphone/comms/tester.html` is a second "player" in a browser, for testing calls without a second
  Minecraft account.

## Build
Works with Minecraft 26.3, 26.2 and 1.21.11. Needs JDK 25 (the 1.21.11 jar targets Java 21). On a new computer (Windows, macOS or Linux) run
`python3 tools/setup_build.py` once (add `26.2` for that version): it downloads JDK 25 and every jar needed into
`libs-cp/` and writes `classpath.txt`. Or make `classpath.txt` by hand (see `classpath.example.txt`):
Minecraft 26.3, Fabric loader 0.20.1, sponge-mixin and the Fabric API modules. For 26.2, make
`classpath-26.2.txt` the same way with the 26.2 client jar. Then:

    sh build.sh          # Minecraft 26.3
    sh build.sh 26.2     # Minecraft 26.2
    sh build.sh 1.21.11  # Minecraft 1.21.11 (Gradle + Fabric Loom, downloads what it needs)
    sh build.sh all      # all three

The jars (`ossphone-<version>+mc26.3.jar`, `+mc26.2.jar`, `+mc1.21.11.jar`) are written to `build/`.
1.21.11 is obfuscated, so it is built with Loom in `platform/mc1.21.11` (Mojang names, remapped on build).
In this first 1.21.11 version the phone body is drawn the slower per-frame way and video calls send the
game view instead of the front camera. Set `JDK` to your JDK's `bin` folder if it is not at
`C:/Program Files/Java/jdk-25/bin`.

## Code
- One code base for every Minecraft version: `src/main/java` is shared. Each version has its own folder,
  `src/mc<version>/java`, for the few things that differ: `mc/Mc.java` (small game calls) and the mixins whose
  targets changed. Shared code is written against 26.3; the 26.2 build copies it and swaps the renderer's
  package names (`src/mc<version>/remap.txt`). A file under `src/mc<version>/java` with the same path as a
  shared file replaces it for that version.
- `render/PhoneModel`, `PhoneMesh`: the phone body; `render/PhoneRenderer`: first-person drawing, the up/zoom
  animation, mapping the mouse to the screen; `render/ScreenCanvas`: the display texture;
  `render/SelfieCam`: the front camera for video calls
- `os/PhoneOS`: home screen, status bar, island, app switching; apps in `os/apps`; `os/CallScreen`: calls
- `comms/`: calls and chat (identity, contacts store, local web page host); page code in
  `assets/ossphone/comms`
- `youtube/`: MeTube. Searching, short clips and Shorts use YouTube's mobile site in the same hidden browser (page
  script `assets/ossphone/youtube/page.js`). YouTube stops videos there after a minute, so longer ones play in YouTube's
  embedded player (`LongPlayer`, `player.html`), in the first of these that works on the computer:
  1. the system's own browser engine, nothing to download (`SystemPlayer`): WebKit on macOS (`MacWebKit`), WebView2 on
     Windows (`WindowsWebView`), in a window beyond the edge of the screen;
  2. if that is missing (WebView2 was removed, Linux) or gives no picture, the phone offers a download: an embeddable
     Chromium (`EmbedMain`, JCEF) from Maven Central, once, 146-175 MB (`EmbedFiles`; about 340 MB on disk) into the
     `MeTubeEngine` folder next to MeTube's data; delete that folder to remove it;
  3. or, without the download, an ordinary Chrome window behind the game: press its red button and "Share this tab"
     once, and keep the window open, not minimized.

  1 and 2 are processes of their own that send their pictures to the game; what they say is in `player.log` in
  `MeTubeSystem` or `MeTubeEngine`. `-Dossphone.metube.nosystem=true` skips 1
- `tiktok/`: the TokTok short-video feed; `tiktok/web` and the page scripts come from Doomscroll (MIT)

## License
Mozilla Public License 2.0 (see `LICENSE`).

Third-party parts keep their own licenses:
- Browser engine and page scripts from [Doomscroll](https://github.com/FlxmeMC/doomscroll), MIT
  (`META-INF/LICENSE-doomscroll.txt`)
- [PeerJS](https://github.com/peers/peerjs) 1.5.5, MIT (`assets/ossphone/comms/PEERJS-LICENSE.txt`)
- The phone body is converted from "iphone 14" by Asher Dipprey
  (https://sketchfab.com/3d-models/iphone-14-adc4ea80bf314a14b8addcb687e6506a), CC BY 4.0. It was simplified,
  the logo was removed, it was recoloured and scaled to 146.7 x 71.5 x 7.8 mm. `tools/glb2phone.py` does the
  conversion.

All app icons are drawn in code; no official logos are used. Not affiliated with Mojang, Microsoft, Apple or
ByteDance. Minecraft is a trademark of Mojang.
