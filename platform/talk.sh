#!/bin/sh
# Two games at once on this computer, Minecraft 1.21.11 and 26.2 (or 26.3: sh talk.sh 26.3), whose phones write, call
# and befriend each other over the internet. Build first: sh build.sh 26.2
cd "$(dirname "$0")" || exit 1
MC=${1:-26.2}
export JAVA_HOME="${JAVA_HOME:-$PWD/../libs-cp/jdk-25}" TESTS=TalkTest TALK_HOME="$PWD/test26/build/talk-home"
rm -rf "$TALK_HOME" mc1.21.11/build/test-appdata/talk mc1.21.11/build/run/clientGameTest/ossphone test26/build/run/clientGameTest/ossphone
mkdir -p "$TALK_HOME"
openssl genrsa 2048 2>/dev/null | openssl pkcs8 -topk8 -nocrypt -outform DER -out "$TALK_HOME/mojang.der"
openssl pkey -inform DER -in "$TALK_HOME/mojang.der" -pubout -outform DER -out "$TALK_HOME/mojang.pub"
(cd mc1.21.11 && TALK=PhoneA perl -e 'alarm 330; exec @ARGV' sh ./gradlew --no-daemon -q runClientGameTest > build/talk.out 2>&1) &
(cd test26 && TALK=PhoneB perl -e 'alarm 330; exec @ARGV' sh ./gradlew --no-daemon -q runClientGameTest "-Pmc=$MC" > build/talk.out 2>&1) &
wait
for d in mc1.21.11 test26; do echo "== $d"; grep "PHONETEST\|OSS Phone\|error:" "$d/build/run/clientGameTest/logs/latest.log" | grep -v " shot \|Reloading" | cut -c1-230; grep -A3 "error:" $d/build/talk.out; done
# Both must have worked out the very same table after each shot of pool.
for d in mc1.21.11 test26; do grep -o "\[POOL\] [0-9]* [0-9a-f]*" "$d/build/run/clientGameTest/logs/latest.log" > "$d/build/pool.out"; done
if [ -s test26/build/pool.out ] && cmp mc1.21.11/build/pool.out test26/build/pool.out; then echo "PASS the same table on both phones"; else echo "FAIL the tables differ"; fi
