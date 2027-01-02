<p align="center"><img src="docs/logo-round.png" alt="OSS Phone logo" width="160"></p>

<h1 align="center">OSS Phone</h1>

<p align="center"><b>A real phone in your hand, inside Minecraft.</b><br>Call your friends, take selfies, play pool, watch short videos. All without leaving your world.</p>

<p align="center">
<img src="https://img.shields.io/badge/Minecraft-1.20.1_%7C_1.21_to_26.4.1-3C8527?style=for-the-badge" alt="Minecraft 1.20.1 and 1.21 to 26.4.1">
<img src="https://img.shields.io/badge/Fabric-client--side-DBB69B?style=for-the-badge" alt="Fabric, client-side">
<img src="https://img.shields.io/badge/Languages-8-0A84FF?style=for-the-badge" alt="8 languages">
<a href="LICENSE"><img src="https://img.shields.io/badge/License-MPL_2.0-8E8E93?style=for-the-badge" alt="License: MPL 2.0"></a>
</p>

<p align="center">
<a href="https://github.com/ltxq/OSS-Phone/releases"><img src="https://img.shields.io/github/downloads/ltxq/OSS-Phone/total?style=for-the-badge&logo=github&label=Downloads&color=2EA44F" alt="Downloads on GitHub, all versions"></a>
<a href="https://github.com/ltxq/OSS-Phone/releases/latest"><img src="https://img.shields.io/github/v/release/ltxq/OSS-Phone?style=for-the-badge&logo=github&label=Latest&color=2EA44F" alt="Latest version"></a>
<a href="https://github.com/ltxq/OSS-Phone/releases/latest"><img src="https://img.shields.io/github/downloads/ltxq/OSS-Phone/latest/total?style=for-the-badge&logo=github&label=Latest%20downloads&color=2EA44F" alt="Downloads of the latest version"></a>
</p>

<p align="center"><img src="docs/pictures/home.jpg" alt="The phone in the hand, with its home screen"></p>

Press **Y** and a 3D smartphone comes out. It has a lock screen, a home screen, apps, and calls to other players. The server needs nothing: put the mod in your game and go.

<p align="center"><a href="https://github.com/ltxq/OSS-Phone/releases/latest"><b>⬇️ Download</b></a> · <a href="docs/GUIDE.md"><b>📖 Full guide</b></a> · <a href="https://github.com/ltxq/OSS-Phone/issues"><b>🐞 Report a problem</b></a> · <a href="docs/DEVELOPING.md"><b>🛠️ Build it yourself</b></a></p>

---

## 📞 Talk to your friends

Free voice calls, video calls and chat with other players who have the mod. Send photos, voice messages and emoji, and answer a certain message. Groups of friends have a chat of their own.

Hold the phone out with **U** and players near you see what is on your screen.

## 📷 Take pictures

| Camera | Selfie |
|:---:|:---:|
| ![Taking a photo of a villager](docs/pictures/camera.jpg) | ![A selfie with the front camera](docs/pictures/selfie.jpg) |

Photos, portraits, panoramas, videos and time-lapses, with an editor for afterwards.

## 🎮 Play

| Cue Sports | Golf | Minecart Rush |
|:---:|:---:|:---:|
| ![A pool table on the phone](docs/pictures/cue-sports.jpg) | ![Golf on the phone](docs/pictures/golf.jpg) | ![A running game on the phone](docs/pictures/rush.jpg) |

Pool, snooker, golf, chess and more. Play against a bot or a friend, even if your friend is on another Minecraft version.

- **NiaMania:** a rhythm game for your own `.osz` songs and `.osk` skins, with 29 mods. Play in a room with others, or watch them play live. No songs come with it
- **Brain Box:** sudoku, 2048, falling blocks, mines, pairs, make ten, mazes and echo in one app

## 🎨 Make it yours

| Case and strap | Widgets |
|:---:|:---:|
| ![Designing a case with stickers and beads](docs/pictures/case.jpg) | ![Choosing widgets for the home screen](docs/pictures/widgets.jpg) |

Design your own case with stickers and a bead strap. Set the wallpaper, widgets, folders and themes. Wear headphones in your colors: in-ear, clip-on or wireless.

## 📱 And the rest

- **Atelier:** a drawing app with 83 brushes, layers, filters and pen pressure, in the whole window if you like
- **Music:** your own songs, and a remote for Spotify, with moving lyrics
- **TokTok, MeTube and Browser:** short videos, YouTube and the web
- **Everyday apps:** Maps, Notes with photos and a lock, a voice recorder, Clock, Calendar, Translate, Weather, a scientific calculator with graphs, and a converter for over 400 units
- **Your real Android phone:** see its screen in the game and control it, with the free app [OSS Link](https://github.com/ltxq/OSS-Link/releases)
- **Help built in:** Phone Check shows what works and what to do if something does not, and Backup puts everything into one file

---

## 🎹 Keys

| Key | What it does |
|:---:|---|
| **Y** | Take the phone out, or put it away |
| **J** | Keep holding the phone while you play |
| **Z** | Bring the phone closer |
| **F** | Fill the whole window with the app |
| **U** | Show your screen to players near you |
| **Esc** | Back, or home |

Change them in Options > Controls > Key Binds. Everything else the phone can do is in the [full guide](docs/GUIDE.md).

## 📦 Install

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) and put [Fabric API](https://modrinth.com/mod/fabric-api) in `mods`.
2. Get the file for **exactly your Minecraft version** from the [latest release](https://github.com/ltxq/OSS-Phone/releases/latest): the end of its name says which one it is, such as `+mc26.3.jar`.
3. Put it in `mods`, start the game and press **Y**.

| Minecraft | Java |
|:---:|:---:|
| 26.1 to 26.4.1 | 25 |
| 1.21 to 1.21.11 | 21 |
| 1.20.1 | 17 |

Calls, TokTok and recording videos also need Google Chrome or Microsoft Edge on the computer.

## ⚠️ Good to know

- **Shaders:** with an Iris shader pack on, the phone in your hand shows since 0.9.0 (tried on Minecraft 26.3).
- **Calls go directly between players**, so the other player's computer can see your IP address.
- The newest things in 1.1.1 were checked outside the game, not yet played in it. Something looks wrong? [Tell us](https://github.com/ltxq/OSS-Phone/issues), with your version and the log.

<details>
<summary><b>What the phone sends over the internet</b></summary>

There is no telemetry. This is what the phone talks to:

- **Finding each other:** once you take the phone out, it signs on to the public PeerJS server (`0.peerjs.com`) with a random phone id, so that friends and players near you can reach it. A Google STUN server helps with the connection.
- **Calls and chat** go directly between the players (WebRTC).
- **On servers with [OSS Link](https://github.com/ltxq/OSS-Link)**, chat goes through that server instead, encrypted between the two phones.
- **Names:** Mojang's servers are asked for the account that belongs to a player name.
- **Lyrics:** the title, artist, album and length of a song go to [LRCLIB](https://lrclib.net) when you open its lyrics.
- **TokTok, MeTube and Browser** open the real websites, which get what any browser sends them.
- **NiaMania rooms:** the list of open rooms goes through the same PeerJS server. Inside a room everything goes directly to and from the player who opened it, so that player and each guest can see each other's IP address. Songs are never sent.
- **Newer versions:** now and then the phone asks GitHub if there is a newer version. It downloads nothing and can be turned off in Settings.
- **Your real phone:** its screen comes straight from the OSS Link app on your Android phone, only after you allow it there.
- **Downloads:** parts of MeTube's player come from Maven Central when they are first needed. If you have no Chrome or Edge, the phone offers to download Chrome from Google and asks first.

</details>

---

## 📄 License

[Mozilla Public License 2.0](LICENSE).

<details>
<summary><b>Parts made by others, with their own licenses</b></summary>

- Browser engine and page scripts from [Doomscroll](https://github.com/FlxmeMC/doomscroll), MIT
  (`META-INF/LICENSE-doomscroll.txt`)
- The letters of NiaMania, and the Thai letters of the whole phone, are [Kanit](https://github.com/cadsondemak/kanit) by the Kanit Project Authors, SIL Open Font License 1.1
  (`assets/ossphone/niamania/KANIT-LICENSE.txt`)
- Most unit names of the Converter in other languages come from the Unicode CLDR by way of ICU, Unicode License V3
  (`assets/ossphone/convert/UNICODE-LICENSE.txt`)
- [PeerJS](https://github.com/peers/peerjs) 1.5.5, MIT (`assets/ossphone/comms/PEERJS-LICENSE.txt`)
- The phone body is converted from "iphone 14" by Asher Dipprey
  (https://sketchfab.com/3d-models/iphone-14-adc4ea80bf314a14b8addcb687e6506a), CC BY 4.0. It was simplified,
  the logo was removed, it was recoloured and scaled to 146.7 x 71.5 x 7.8 mm. `tools/glb2phone.py` does the
  conversion, and `tools/pack_phone.py` makes the file small.

- The music of Cue Sports: "Lobby Time" and "Bossa Antigua" by Kevin MacLeod (incompetech.com),
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). They were shortened, mixed to mono, and made equally loud and
  smaller (`assets/ossphone/sounds/pool/CREDITS.txt`).
- The music of Sports Hub was written for it, and is played by `tools/music/compose.py` without samples of others.

</details>

There are three sets of app icons (Settings ▸ App Icons): Glass, Craft and Neon. They are drawn in code; no official logos are used. The
items in Craft come from the Minecraft you run, in the look of your resource pack. The Minecraft font (Settings ▸ Font) is made
from the running game's letters too; none of it comes with the mod.

Not made by or connected to Mojang, Microsoft, Apple, TikTok, YouTube, Spotify, osu! or ppy. Minecraft is a trademark of Mojang.
