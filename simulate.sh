#!/bin/sh
# Opens the phone in a window, without Minecraft, to try it. Needs a build first: sh build.sh
#   sh simulate.sh          the home screen
#   sh simulate.sh sports   straight into an app (sports, rush, chess, ...)
set -e
cd "$(dirname "$0")"
. tools/jdk.sh
case "$(uname)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
CP="$(cat build/classpath-mc26.3.txt)"
mkdir -p build/simulator/classes
"$JDK/javac" -nowarn -encoding UTF-8 -d build/simulator/classes -cp "$CP" tools/simulator/Simulator.java
exec "$JDK/java" --enable-native-access=ALL-UNNAMED -cp "build/simulator/classes$SEP$CP" Simulator build/simulator "$@"
