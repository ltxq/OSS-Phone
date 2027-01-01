#!/bin/sh
# Builds build/ossphone-<version>+mc<mc>.jar.
#   sh build.sh          Minecraft 26.3
#   sh build.sh 26.2     another one of those in settings.gradle
#   sh build.sh all      all of them
# One code base for every version: src/, with Stonecutter's conditions where they differ (see docs/DEVELOPING.md).
set -e
cd "$(dirname "$0")"
. tools/jdk.sh
MC="${1:-26.3}"
if [ "$MC" = all ]; then
  sh ./gradlew -q build
else
  [ -d "versions/$MC" ] || { echo "unknown Minecraft version $MC; there are: $(ls versions | tr '\n' ' ')"; exit 1; }
  sh ./gradlew -q ":$MC:build"
fi
for f in $([ "$MC" = all ] && ls versions || echo "$MC"); do
  echo "built build/ossphone-$(sed -n 's/^mod.version=//p' gradle.properties | tr -d '\r')+mc$f.jar"
done
