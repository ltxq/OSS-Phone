#!/bin/sh
# Two games of Minecraft 26.3 at once: PhoneB joins the world of PhoneA, which has OSS Link (../OSS-Link, build it first
# with sh build.sh all).
cd "$(dirname "$0")/.." || exit 1
. tools/jdk.sh
MC=${1:-26.3}
LINKJAR=$(ls "$PWD"/../OSS-Link/build/OSSLink-*-fabric.jar | tail -1)
export TESTS="${TESTS:-ServerTest}" TALK_HOME="$PWD/build/talk-home"
D="versions/$MC/build"
# The second game has folders of its own (GAME=b).
for g in "" -b; do rm -rf $D/run/clientGameTest$g/ossphone $D/run/clientGameTest$g/logs "${TEMP:-/tmp}/ossphone-test/$MC$g"; done
rm -rf "$TALK_HOME" && mkdir -p "$TALK_HOME" "$D"
# NOLINK=1: the server has no OSS Link.
[ -z "$NOLINK" ] || LINKJAR=
sh ./gradlew -q :$MC:gametestClasses || exit 1
(LINK="$LINKJAR" TALK=PhoneA perl -e 'alarm shift; exec @ARGV' "${LIMIT:-400}" sh ./gradlew --no-daemon -q :$MC:runClientGameTest > $D/talk.out 2>&1) &
(GAME=b TALK=PhoneB perl -e 'alarm shift; exec @ARGV' "${LIMIT:-400}" sh ./gradlew --no-daemon -q --project-cache-dir build/gradle-b :$MC:runClientGameTest > $D/talk-b.out 2>&1) &
wait
for g in "" -b; do echo "== game$g"; grep "PHONETEST\|OSS Phone\|osslink\|OSS Link" "$D/run/clientGameTest$g/logs/latest.log" | grep -v " shot \|Reloading" | cut -c1-230; grep -A3 "error:" $D/talk$g.out; done
[ "$TESTS" = ServerTest ] || exit 0
for g in "" -b; do grep -o "\[POOL\] [0-9]* [0-9a-f]*" "$D/run/clientGameTest$g/logs/latest.log" > "$D/pool$g.out"; done
if [ -s $D/pool.out ] && cmp $D/pool.out $D/pool-b.out; then echo "PASS the same table on both phones"; else echo "FAIL the tables differ"; fi
