#!/bin/sh
# Unattended mining on the local test server: tools/afk.sh <afk|afkshort> <minutes>. Writes run/<part>.txt at the end.
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$(cygpath -w "$PWD"/.jdk/jdk-25*)"
./gradlew --no-daemon --priority low :neoforge-26.1.2:runTestserver > "run/$1-server.log" 2>&1 &
for i in $(seq 1 90); do grep -q "Done (" "run/$1-server.log" && break; sleep 2; done
powershell -NoProfile -ExecutionPolicy Bypass -File tools/selftest.ps1 -Server 127.0.0.1:25599 -Parts "$1,stopserver" -Minutes "$2" -Log "run/$1.log"
powershell -NoProfile -ExecutionPolicy Bypass -File tools/stopserver.ps1
grep -E "SELFTEST (afk|hurt|wave|FAIL|done|abort|deaths)|AFK mining left|Shelter closed" "run/$1.log" | sed 's/^\[\([0-9:]*\)\][^:]*:/\1/' > "run/$1.txt"
grep -E "Testspieler (was|died|fell|drowned|burned|blew|hit|went|tried|starved|suffocated|discovered|froze)|kicked" "run/$1-server.log" | grep -v Removed | cut -c1-160 >> "run/$1.txt"
wait
