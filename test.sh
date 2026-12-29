#!/bin/sh
# Quick checks without the game: saving, reminders, reactions, identity, lyrics, languages, the call page and the TokTok page (needs Node.js 18 or newer; the TokTok page 22 and Chrome or Edge).
# Needs a build first: sh build.sh
set -e
cd "$(dirname "$0")"
. tools/jdk.sh
case "$(uname)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
OUT=build/tests
mkdir -p "$OUT/classes"
# In a file: the class path is too long for a Windows command line.
printf -- '-cp "%s"\n' "$OUT/classes$SEP$(cat build/classpath-mc26.3.txt)" > "$OUT/cp.txt"
"$JDK/javac" -nowarn -encoding UTF-8 "@$OUT/cp.txt" -d "$OUT/classes" tools/tests/dev/ossphone/comms/Checks.java tools/tests/dev/ossphone/comms/SmoothChecks.java tools/tests/dev/ossphone/comms/FriendChecks.java tools/tests/dev/ossphone/air/HeadChecks.java tools/tests/dev/ossphone/camera/ClipChecks.java tools/tests/dev/ossphone/music/MusicChecks.java tools/tests/dev/ossphone/os/PhoneChecks.java tools/tests/dev/ossphone/os/HomeChecks.java tools/tests/dev/ossphone/os/LetterChecks.java tools/tests/dev/ossphone/os/LangChecks.java tools/tests/dev/ossphone/os/apps/TranslateChecks.java tools/tests/dev/ossphone/web/SaveChecks.java
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.comms.Checks
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.comms.FriendChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.air.HeadChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.comms.SmoothChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.camera.ClipChecks
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.music.MusicChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.PhoneChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.HomeChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LetterChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LangChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.apps.TranslateChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks system
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.web.SaveChecks chrome
node --test tools/tests/comms.test.js tools/tests/tiktok.test.js
