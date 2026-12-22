#!/bin/sh
# Builds build/ossphone-<version>+mc<mc>.jar with plain javac (no Gradle needed).
#   sh build.sh          Minecraft 26.3 (classpath.txt)
#   sh build.sh 26.2     Minecraft 26.2 (classpath-26.2.txt)
#   sh build.sh 1.21.11  Minecraft 1.21.11 (Gradle + Loom in platform/mc1.21.11: 1.21.11 is obfuscated)
#   sh build.sh all      all three
# Code: src/main/java is shared; src/mc<mc>/java holds the version's own files (Mc.java and the mixins
# whose targets differ). For 26.2 the shared code is copied and its package names swapped (src/mc26.2/remap.txt).
set -e
cd "$(dirname "$0")"
# JDK 25: $JDK if set, else the one tools/setup_build.py downloaded, else the usual Windows place.
if [ -z "$JDK" ]; then
  if [ -d libs-cp/jdk-25/bin ]; then JDK="$PWD/libs-cp/jdk-25/bin"; else JDK="C:/Program Files/Java/jdk-25/bin"; fi
fi
MC="${1:-26.3}"
if [ "$MC" = all ]; then
  sh "$0" 26.3
  sh "$0" 26.2
  sh "$0" 1.21.11
  exit 0
fi
if [ -d "platform/mc$MC" ]; then
  (cd "platform/mc$MC" && JAVA_HOME="${JAVA_HOME:-$(dirname "$JDK")}" sh ./gradlew --no-daemon -q build)
  echo "built build/ossphone-*+mc$MC.jar"
  exit 0
fi
[ -d "src/mc$MC/java" ] || { echo "unknown Minecraft version $MC"; exit 1; }
CP_FILE=classpath.txt
[ "$MC" = 26.3 ] || CP_FILE="classpath-$MC.txt"
[ -f "$CP_FILE" ] || { echo "$CP_FILE is missing; run: python3 tools/setup_build.py $MC"; exit 1; }

OUT="build/mc$MC"
rm -rf "$OUT" && mkdir -p "$OUT/classes"
SRC=src/main/java
if [ -f "src/mc$MC/remap.txt" ]; then
  mkdir -p "$OUT/src" && cp -r src/main/java/. "$OUT/src/"
  SED=$(tr -d '\r' < "src/mc$MC/remap.txt" | grep -v '^#' | grep . | awk '{ f = $1; gsub(/\./, "\\.", f); printf "-e s/%s/%s/g ", f, $2 }')
  find "$OUT/src" -name '*.java' -exec sed -i.bak $SED {} +
  find "$OUT/src" -name '*.bak' -delete
  SRC="$OUT/src"
fi
"$JDK/javac" -nowarn -proc:none --release 25 -encoding UTF-8 -cp "$(cat "$CP_FILE")" -d "$OUT/classes" $(find "$SRC" "src/mc$MC/java" -name '*.java')
cp -r src/main/resources/. "$OUT/classes/"
BASE=$(sed -n 's/.*"version": "\([^"+]*\).*/\1/p' src/main/resources/fabric.mod.json)
VERSION="$BASE+mc$MC"
sed -i.bak -e "s/\"version\": \"[^\"]*\"/\"version\": \"$VERSION\"/" -e "s/\"minecraft\": \"[^\"]*\"/\"minecraft\": \"$MC\"/" "$OUT/classes/fabric.mod.json"
rm -f "$OUT/classes/fabric.mod.json.bak"
rm -f "build/ossphone-$VERSION.jar"
(cd "$OUT/classes" && "$JDK/jar" cf "../../ossphone-$VERSION.jar" .)
echo "built build/ossphone-$VERSION.jar"
