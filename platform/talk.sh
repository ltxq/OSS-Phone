#!/bin/sh
# Two games at once on this computer, Minecraft 1.21.11 and 26.2 (or 26.3: sh talk.sh 26.3), whose phones write, call
# and befriend each other over the internet.
cd "$(dirname "$0")/.." || exit 1
. tools/jdk.sh
A=1.21.11
B=${1:-26.2}
export TESTS=TalkTest TALK_HOME="$PWD/build/talk-home"
rm -rf "$TALK_HOME"
for v in $A $B; do rm -rf "${TEMP:-/tmp}/ossphone-test/$v/talk" versions/$v/build/run/clientGameTest/ossphone; mkdir -p versions/$v/build; done
mkdir -p "$TALK_HOME"
openssl genrsa 2048 2>/dev/null | openssl pkcs8 -topk8 -nocrypt -outform DER -out "$TALK_HOME/mojang.der"
openssl pkey -inform DER -in "$TALK_HOME/mojang.der" -pubout -outform DER -out "$TALK_HOME/mojang.pub"
# Built before the two start, so that they do not do it at the same time.
sh ./gradlew -q :$A:gametestClasses :$B:gametestClasses || exit 1
(TALK=PhoneA perl -e 'alarm 330; exec @ARGV' sh ./gradlew --no-daemon -q :$A:runClientGameTest > versions/$A/build/talk.out 2>&1) &
(TALK=PhoneB perl -e 'alarm 330; exec @ARGV' sh ./gradlew --no-daemon -q --project-cache-dir build/gradle-b :$B:runClientGameTest > versions/$B/build/talk.out 2>&1) &
wait
for v in $A $B; do echo "== $v"; grep "PHONETEST\|OSS Phone\|error:" "versions/$v/build/run/clientGameTest/logs/latest.log" | grep -v " shot \|Reloading" | cut -c1-230; grep -A3 "error:" versions/$v/build/talk.out; done
# Both must have worked out the very same table after each shot of pool.
for v in $A $B; do grep -o "\[POOL\] [0-9]* [0-9a-f]*" "versions/$v/build/run/clientGameTest/logs/latest.log" > "versions/$v/build/pool.out"; done
if [ -s versions/$B/build/pool.out ] && cmp versions/$A/build/pool.out versions/$B/build/pool.out; then echo "PASS the same table on both phones"; else echo "FAIL the tables differ"; fi
