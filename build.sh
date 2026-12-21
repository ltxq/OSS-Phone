#!/bin/sh
# Builds build/pocketphone-<version>.jar with plain javac (no Gradle needed).
# classpath.txt lists Minecraft 26.3, Fabric loader/API and libraries from the Prism Launcher install.
set -e
cd "$(dirname "$0")"
JDK="${JDK:-C:/Program Files/Java/jdk-25/bin}"
rm -rf build/classes && mkdir -p build/classes
"$JDK/javac.exe" -nowarn -proc:none --release 25 -encoding UTF-8 -cp "$(cat classpath.txt)" -d build/classes $(find src/main/java -name '*.java')
cp -r src/main/resources/. build/classes/
VERSION=$(sed -n 's/.*"version": "\(.*\)".*/\1/p' src/main/resources/fabric.mod.json)
rm -f "build/pocketphone-$VERSION.jar"
(cd build/classes && "$JDK/jar.exe" cf "../pocketphone-$VERSION.jar" .)
echo "built build/pocketphone-$VERSION.jar"
