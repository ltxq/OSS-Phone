#!/bin/sh
# Opens the phone in a window, without Minecraft, to try it. Needs a build first: sh build.sh
#   sh simulate.sh          the home screen
#   sh simulate.sh sports   straight into an app (sports, rush, chess, ...)
set -e
cd "$(dirname "$0")"
if [ -z "$JDK" ]; then
  if [ -d libs-cp/jdk-25/bin ]; then JDK="$PWD/libs-cp/jdk-25/bin"; else JDK="C:/Program Files/Java/jdk-25/bin"; fi
fi
case "$(uname)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
CP="build/mc26.3/classes$SEP$(cat classpath.txt)"
mkdir -p build/simulator/classes
"$JDK/javac" -nowarn -encoding UTF-8 -d build/simulator/classes -cp "$CP" tools/simulator/Simulator.java
exec "$JDK/java" --enable-native-access=ALL-UNNAMED -cp "build/simulator/classes$SEP$CP" Simulator build/simulator "$@"
