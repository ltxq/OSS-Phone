#!/bin/sh
# Quick checks without the game: saving, reminders, reactions, identity, seeing each other, lyrics, languages, the scientific calculator, the real phone's screen, the call page, NiaMania and its rooms, broken apps and files, group chats, the backup, the list of faults, the brain games, the windows for cases and headphones, the first pages, and the TokTok page (needs Node.js 18 or newer; the TokTok page 22 and Chrome or Edge).
# Needs a build first: sh build.sh
set -e
cd "$(dirname "$0")"
. tools/jdk.sh
case "$(uname)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
OUT=build/tests
mkdir -p "$OUT/classes"
# In a file: the class path is too long for a Windows command line.
printf -- '-cp "%s"\n' "$OUT/classes$SEP$(cat build/classpath-mc26.3.txt)" > "$OUT/cp.txt"
"$JDK/javac" -nowarn -encoding UTF-8 "@$OUT/cp.txt" -d "$OUT/classes" tools/tests/dev/ossphone/comms/Checks.java tools/tests/dev/ossphone/comms/SmoothChecks.java tools/tests/dev/ossphone/comms/FriendChecks.java tools/tests/dev/ossphone/air/HeadChecks.java tools/tests/dev/ossphone/air/NetChecks.java tools/tests/dev/ossphone/camera/ClipChecks.java tools/tests/dev/ossphone/music/MusicChecks.java tools/tests/dev/ossphone/os/PhoneChecks.java tools/tests/dev/ossphone/os/HomeChecks.java tools/tests/dev/ossphone/os/LetterChecks.java tools/tests/dev/ossphone/os/LangChecks.java tools/tests/dev/ossphone/os/apps/TranslateChecks.java tools/tests/dev/ossphone/web/SaveChecks.java tools/tests/dev/ossphone/os/BackChecks.java tools/tests/dev/ossphone/os/BeatChecks.java tools/tests/dev/ossphone/os/FullChecks.java tools/tests/dev/ossphone/os/ModChecks.java tools/tests/dev/ossphone/os/BeatListChecks.java tools/tests/dev/ossphone/os/BeatGuideChecks.java tools/tests/dev/ossphone/note/NoteChecks.java tools/tests/dev/ossphone/maps/AtlasChecks.java tools/tests/dev/ossphone/maps/GroundChecks.java tools/tests/dev/ossphone/voice/RecorderChecks.java tools/tests/dev/ossphone/beat/RoomChecks.java tools/tests/dev/ossphone/beat/WatchChecks.java tools/tests/dev/ossphone/render/LevelChecks.java tools/tests/dev/ossphone/render/CallCordChecks.java tools/tests/dev/ossphone/maths/MathsChecks.java tools/tests/dev/ossphone/os/ScienceChecks.java tools/tests/dev/ossphone/os/RealPhoneChecks.java tools/tests/dev/ossphone/convert/ConvertChecks.java tools/tests/dev/ossphone/Offline.java tools/tests/dev/ossphone/BackupChecks.java tools/tests/dev/ossphone/TroubleShots.java tools/tests/dev/ossphone/TroubleChecks.java tools/tests/dev/ossphone/comms/GroupChatChecks.java tools/tests/dev/ossphone/brain/BrainChecks.java tools/tests/dev/ossphone/brain/BrainAppChecks.java tools/tests/dev/ossphone/cases/WindowChecks.java tools/tests/dev/ossphone/os/WelcomeChecks.java tools/tests/dev/ossphone/draw/DrawChecks.java tools/tests/dev/ossphone/draw/StudioChecks.java
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.comms.Checks
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.comms.FriendChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.air.HeadChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.air.NetChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.comms.SmoothChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.camera.ClipChecks
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.music.MusicChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.PhoneChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.HomeChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LetterChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LangChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.apps.TranslateChecks
"$JDK/java" -Djava.awt.headless=true "-Dpicture=$OUT/broken.png" "@$OUT/cp.txt" dev.ossphone.os.BackChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.BeatChecks "$OUT/beat" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.FullChecks "$OUT/full-apps" apps
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.FullChecks "$OUT/full-beat" beat
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.BeatListChecks "$OUT/songs" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.BeatGuideChecks "$OUT/guide" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.ModChecks rules
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.ModChecks "$OUT/mods" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.ModChecks "$OUT/modsplay" en AT,HD,DT SD,FL AS
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.ModChecks "$OUT/modsplay2" en AT,BL,WU,LB CN,NC
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.beat.RoomChecks "$OUT/rooms" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.beat.WatchChecks rules
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.beat.WatchChecks "$OUT/watch" en
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.render.LevelChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.render.CallCordChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.maths.MathsChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.ScienceChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.RealPhoneChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.convert.ConvertChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.BackupChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.TroubleChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.comms.GroupChatChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.brain.BrainChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.brain.BrainAppChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.DrawChecks engine
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.DrawChecks files
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.DrawChecks fingers
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.DrawChecks layers
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.DrawChecks touched
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.StudioChecks engine
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.draw.StudioChecks window
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.note.NoteChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.maps.AtlasChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.maps.GroundChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.voice.RecorderChecks tools/tests/tones.webm "$OUT/tones"
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.cases.WindowChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.WelcomeChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks system
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks chrome
node --test tools/tests/comms.test.js tools/tests/tiktok.test.js tools/tests/beat.test.js
