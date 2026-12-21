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
- **TokTok**: a short-video feed (TikTok's website in a hidden Chrome/Edge), **Weather**, **Maps**, **Clock**, **Calendar**, **Notes**,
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
Needs JDK 25. Create `classpath.txt` (see `classpath.example.txt`): Minecraft 26.3, Fabric loader 0.20.1,
sponge-mixin and the Fabric API modules. Then:

    sh build.sh

The jar is written to `build/`. Set `JDK` to your JDK's `bin` folder if it is not at
`C:/Program Files/Java/jdk-25/bin`.

## Code
- `render/PhoneModel`, `PhoneMesh`: the phone body; `render/PhoneRenderer`: first-person drawing, the up/zoom
  animation, mapping the mouse to the screen; `render/ScreenCanvas`: the display texture;
  `render/SelfieCam`: the front camera for video calls
- `os/PhoneOS`: home screen, status bar, island, app switching; apps in `os/apps`; `os/CallScreen`: calls
- `comms/`: calls and chat (identity, contacts store, local web page host); page code in
  `assets/ossphone/comms`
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
