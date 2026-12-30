#!/bin/sh
# Unattended mining on the local test server, whose port is in run/server/server.properties: tools/afk.sh <afk|afkshort> <minutes> [module]. Writes run/<part>.txt at the end.
cd "$(dirname "$0")/.." || exit 1
M=${3:-neoforge-26.1.2}
case $M in neoforge-1.21.1) S=run/server-1.21.1 ;; *) S=run/server ;; esac
export JAVA_HOME="$(cygpath -w "$(ls -d "$PWD"/.jdk/jdk-25* "$PWD"/../../.jdk/jdk-25* 2>/dev/null | head -1)")"
PORT=$(sed -n "s/^server-port=\([0-9]*\).*/\1/p" "$S/server.properties")
./gradlew --no-daemon --priority low :$M:runTestserver > "run/$1-server.log" 2>&1 &
for i in $(seq 1 90); do grep -q "Done (" "run/$1-server.log" && break; sleep 2; done
powershell -NoProfile -ExecutionPolicy Bypass -File tools/selftest.ps1 -Project $M -Server 127.0.0.1:$PORT -Parts "$1,stopserver" -Minutes "$2" -Log "run/$1.log"
powershell -NoProfile -ExecutionPolicy Bypass -File tools/stopserver.ps1 -Port $PORT
grep -E "SELFTEST (afk|hurt|wave|FAIL|done|abort|deaths)|AFK mining left|Shelter closed" "run/$1.log" | sed 's/^\[\([0-9:]*\)\][^:]*:/\1/' > "run/$1.txt"
grep -E "Testspieler (was|died|fell|drowned|burned|blew|hit|went|tried|starved|suffocated|discovered|froze)|kicked" "run/$1-server.log" | grep -v Removed | cut -c1-160 >> "run/$1.txt"
wait
