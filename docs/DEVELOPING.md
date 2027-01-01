# Building and changing OSS Phone

- [Build](#build)
- [More Minecraft versions](#more-minecraft-versions)
- [Code](#code)

## Build
Works with every Minecraft from 26.1 to 26.4.1, from 1.21 to 1.21.11, and with 1.20.1; each has its own jar. Needs JDK 25 (the jars for 1.21 target Java 21, that
for 1.20.1 Java 17); where there is none,
`python3 tools/setup_build.py` downloads it into `libs-cp/`. Set `JDK` to your JDK's `bin` folder if it is not at
`C:/Program Files/Java/jdk-25/bin`. Gradle, with Fabric Loom and [Stonecutter](https://stonecutter.kikugie.dev), gets
everything else by itself:

    sh build.sh          # Minecraft 26.3
    sh build.sh 26.2     # another one
    sh build.sh all      # all of them

The jars (`ossphone-<version>+mc26.3.jar` and so on) are written to `build/`. The mod's version is in `gradle.properties`.

`sh test.sh` runs the quick checks that need no game (`tools/tests`; needs `sh build.sh` first and Node.js).

In-game tests (`src/gametest`): `gradlew :26.3:runClientGameTest`, or `:26.3:runReleasedJar` for the finished jar; with
`TESTS=CallTest,ChatTest` only those. `sh platform/talk.sh` runs two versions at once and lets their phones write, call
and befriend each other.

## More Minecraft versions
`src/` is one code base, written for 26.3. Where another version differs, [Stonecutter](https://stonecutter.kikugie.dev)
turns that version's lines on and the others off:

    //? if >=26.2 {
    return Minecraft.getInstance().gui.screen();
    //?} else {
    /*return Minecraft.getInstance().screen;
    *///?}

- To add a version: put it in `settings.gradle`, copy the `gradle.properties` of the nearest one in `versions/` and set its
  Fabric loader, Fabric API and Java; then `gradlew :<version>:compileJava` lists what is different there. It starts with
  the code of the range it falls in, so only what changed needs a condition. Newer games may need a newer Loom (in
  `stonecutter.gradle`).
- A class that only has another name: add it to the replacements in `stonecutter.gradle` instead.
- To see and edit the code as another version has it: `gradlew "Set active project to 26.2"`. Before a commit always
  `gradlew "Reset active project"`.
- Write a new condition with its code as it is, then run `gradlew "Refresh active project"`: that puts the other versions'
  lines in comments. A block that holds nothing but a comment does not work; put the comment outside.
- Up to 1.21.11 the game is obfuscated: Loom gives it Mojang's names and turns the finished jar back.

## Code
- The few game calls that differ between versions are in `mc/` (`Mc`: small calls); shared code calls only these. The other
  places with conditions are the mixins, `render/Kept`, `PhoneMesh`, `SelfieCam`, and a few single calls in `game/`.
- Drawing changed in 26.2 (26.1.2 draws like 1.21.11), names in 26, 1.21.11 and 26.4. Going back: 1.21.9 collects what is
  to be drawn (`mc/SubmitNodeCollector` draws at once before), 1.21.6 has other buffers, before 1.21.5 the mod draws with OpenGL
  itself (`mc/Gl`, `mc/GlShape`), and before 1.21.2 there are no render states (`mc/state/AvatarRenderState`).
- 1.20.1 is played with Java 17, so shared code uses nothing newer: no patterns in `switch`, no `getLast`. Virtual threads and the
  emoji test come from `mc/Quick` and `mc/Emojis` there. Corners are ended by hand (`mc/Corner`), and the world is drawn already turned
  by the camera: `SubmitNodeCollector.inWorld` takes that off and puts it back when something is drawn.
- Fabric's library for in-game tests begins with 1.21.4; `build.gradle` gives that one to the older versions too, except 1.20.1,
  which has none of these tests.
- 26.4 no longer tells the players of a server the world's seed: maps are then kept by the server's address alone, and phones
  nearby find each other by the world's spawn point.
- `render/PhoneModel`, `PhoneMesh`: the phone body; `render/PhoneRenderer`: first-person drawing, the up/zoom
  animation, mapping the mouse to the screen; `render/ScreenCanvas`: the display texture;
  `render/SelfieCam`: the front camera for video calls, `render/BehindCam`: what is behind the player in them
- `Backup`, `Troubles` with `TroubleTap` (what the log says of the phone), `Updates`: the pages in Settings for them are in `os/apps`;
  `os/Welcome`: the first pages; `brain/`: Brain Box, a `Table` for each game and its rules beside it
- `render/HandPhone`: the phone in the hands of players' bodies; what others hold comes from `air/Air` (`heldBy`)
- `camera/`: what the camera app needs from the game (frames, depth, zoom), looks, videos and their sound
- `os/PhoneOS`: home screen, status bar, island, app switching; apps in `os/apps`; `os/CallScreen`: calls
- `comms/`: calls and chat (identity, contacts store, local web page host); page code in
  `assets/ossphone/comms`
- `air/`: Air: finding phones close by, friend requests, sharing (`Air`), and putting away what arrives (`AirInbox`);
  its network half is in `comms.js`. `comms/AccountProof` and `game/MojangAccount`: proof of the Minecraft account
- `maps/`: the remembered map (`Atlas`) and pins (`Places`); `game/MapRecorder` and `game/Ground` read the world
- `rush/`: the running game: rules (`Run`), a small 3D painter in plain Java (`Raster`), the places
  (`Place`, drawn by `Track`), what can be picked up (`Power`) and the body made from the player's skin (`Runner`). Pictures
  and sounds are the game's own, none are in the jar; `game/GameLooks` reads the skin and block pictures from the game
- `pool/`: Cue Sports: how balls move (`Table`), the games (`Mode`), rules and turns (`Game`, `Rules`), the bot (`Bot`), its
  pictures (`Look`), the 3D hall of the first page (`Hall`), the lessons (`Lesson`, `Coach`), and asking and playing friends (`Pool`, over the link of `comms/`). Both phones work out every shot themselves, so `Table`
  must give the same numbers on every computer; `platform/talk.sh` compares them between two versions
- `beat/`: NiaMania: reading a song's notes (`Chart`), one go at it with its score (`Play`), the mods (`Mod`, `Mods`, how fast a song runs: `Tempo`), and the songs that were put in
  (`Shelf`), and the looks of others (`Skin`, read out of its file). `music/BeatSound` plays them in a hidden page and knows to the millisecond what is heard. No code, picture or
  sound of another game is in it
- `chess/`: rules (`Board`), the bot (`Bot`), a game as it goes (`Match`), the pieces (`Pieces`), and asking and playing
  friends (`Chess`). Each phone checks the other's moves by the rules; what gets lost on the way is sent again
- `sport/`: Sports Hub: one class of rules and physics for each sport (`Bowling`, `Archery`, `Golf`, `Tennis`), the clubs and
  the courses (`Club`, `Hole`), how all of it is drawn (`Stage`, `Island`), how people move (`Poses`), and playing with a friend (`Sports`)
- Light and dark: colors that differ are made with `Ui.shade` (`Ui.PAGE`, `Ui.CARD`, `Ui.LABEL`...) and change by
  themselves; use them instead of `Color.WHITE` for anything that is not white on purpose
- `game/Quiet`: Do Not Disturb, and when a fight is on
- `simulate.sh` opens the phone in a window without Minecraft (`sh simulate.sh sports` starts in a game)
- `web/`: web pages for apps. `PhonePage` is one page: pictures of it, and taps, typing and commands for it. It runs in
  the system's browser engine (`SystemWeb`): WebKit on macOS (`MacWebKit`), WebView2 on Windows (`WindowsWebView`), in
  a process of its own with a window beyond the edge of the screen; or, where that does not work, in the hidden
  Chrome/Edge of `tiktok/web`. `PageKeeper` lets a page rest and closes it when its app is not used. `phone.js` runs
  in every page. What the engine says is in `system/player.log` in the app's data folder.
  `-Dossphone.nosystemweb=true` skips the system's engine
- `music/`: the Music app's player (a page nobody sees, `music/player.js`), song tags, and `MediaRemote`;
  `Spotify` with `WindowsMedia` (the media sessions of Windows, called directly), and `LyricsBook`, which finds and keeps lyrics
  (`<minecraft>/ossphone/lyrics`)
- `youtube/`: MeTube. It shows YouTube's mobile site in a `PhonePage` (page script `youtube/page.js`). That site does
  not play in the system's engine, and stops after a minute in the hidden Chrome, so videos play in YouTube's embedded
  player (`LongPlayer`, `player.html`), in the first of these that works on the computer:
  1. the system's own browser engine, nothing to download;
  2. if that is missing or gives no picture, the phone offers a download: an embeddable Chromium (`EmbedMain`, JCEF)
     from Maven Central, once, 146-175 MB (`EmbedFiles`; about 340 MB on disk) into the `MeTubeEngine` folder next to
     MeTube's data; delete that folder to remove it;
  3. or, without the download, an ordinary Chrome window behind the game: press its red button and "Share this tab"
     once, and keep the window open, not minimized.

  Google does not let people sign in inside such an engine, so with an account MeTube uses the hidden Chrome/Edge
- `tiktok/`: the TokTok short-video feed; `tiktok/web` and the page scripts come from Doomscroll (MIT)

- `SafeFile` saves and reads the player's data. What can't be read is kept beside it as `<name>.broken`
