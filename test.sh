#!/bin/sh
# Quick checks without the game: saving, reminders, reactions, identity, lyrics, languages, and the call page (needs Node.js 18 or newer).
# Needs a build first: sh build.sh
set -e
cd "$(dirname "$0")"
if [ -z "$JDK" ]; then
  if [ -d libs-cp/jdk-25/bin ]; then JDK="$PWD/libs-cp/jdk-25/bin"; else JDK="C:/Program Files/Java/jdk-25/bin"; fi
fi
case "$(uname)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
OUT=build/tests
mkdir -p "$OUT/classes"
# In a file: the class path is too long for a Windows command line.
printf -- '-cp "%s"\n' "$OUT/classes${SEP}build/mc26.3/classes$SEP$(tr '\\' '/' < classpath.txt)" > "$OUT/cp.txt"
"$JDK/javac" -nowarn -encoding UTF-8 "@$OUT/cp.txt" -d "$OUT/classes" tools/tests/dev/ossphone/comms/Checks.java tools/tests/dev/ossphone/comms/SmoothChecks.java tools/tests/dev/ossphone/camera/ClipChecks.java tools/tests/dev/ossphone/music/MusicChecks.java tools/tests/dev/ossphone/os/PhoneChecks.java tools/tests/dev/ossphone/os/HomeChecks.java tools/tests/dev/ossphone/os/LetterChecks.java tools/tests/dev/ossphone/os/LangChecks.java tools/tests/dev/ossphone/os/apps/TranslateChecks.java
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.comms.Checks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.comms.SmoothChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.camera.ClipChecks
"$JDK/java" "@$OUT/cp.txt" dev.ossphone.music.MusicChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.PhoneChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.HomeChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LetterChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.LangChecks
"$JDK/java" -Djava.awt.headless=true "@$OUT/cp.txt" dev.ossphone.os.apps.TranslateChecks
node --test tools/tests/comms.test.js
