#!/bin/sh
# Two games of Minecraft 26.3 at once: PhoneB joins the world of PhoneA, which has OSS Link (../OSS-Link, build it first
# with sh build.sh all). Build the phone first too: sh build.sh 26.3
cd "$(dirname "$0")" || exit 1
MC=${1:-26.3}
LINKJAR=$(ls "$PWD"/../../OSS-Link/build/OSSLink-*-fabric.jar | tail -1)
export JAVA_HOME="${JAVA_HOME:-$PWD/../libs-cp/jdk-25}" TESTS="${TESTS:-ServerTest}" TALK_HOME="$PWD/test26/build/talk-home"
# The second game needs folders of its own.
mkdir -p test26b && cp -r test26/build.gradle test26/settings.gradle test26/gradle.properties test26/gradle test26/gradlew test26/src test26b/
for d in test26 test26b; do rm -rf $d/build/run/clientGameTest/ossphone $d/build/run/clientGameTest/logs $d/build/test-appdata; mkdir -p $d/build; done
rm -rf "$TALK_HOME" && mkdir -p "$TALK_HOME"
# NOLINK=1: the server has no OSS Link.
[ -z "$NOLINK" ] || LINKJAR=
(cd test26 && LINK="$LINKJAR" TALK=PhoneA perl -e 'alarm shift; exec @ARGV' "${LIMIT:-400}" sh ./gradlew --no-daemon -q runClientGameTest "-Pmc=$MC" > build/talk.out 2>&1) &
(cd test26b && TALK=PhoneB perl -e 'alarm shift; exec @ARGV' "${LIMIT:-400}" sh ./gradlew --no-daemon -q runClientGameTest "-Pmc=$MC" > build/talk.out 2>&1) &
wait
for d in test26 test26b; do echo "== $d"; grep "PHONETEST\|OSS Phone\|osslink\|OSS Link" "$d/build/run/clientGameTest/logs/latest.log" | grep -v " shot \|Reloading" | cut -c1-230; grep -A3 "error:" $d/build/talk.out; done
[ "$TESTS" = ServerTest ] || exit 0
for d in test26 test26b; do grep -o "\[POOL\] [0-9]* [0-9a-f]*" "$d/build/run/clientGameTest/logs/latest.log" > "$d/build/pool.out"; done
if [ -s test26/build/pool.out ] && cmp test26/build/pool.out test26b/build/pool.out; then echo "PASS the same table on both phones"; else echo "FAIL the tables differ"; fi
