#!/bin/sh
# Short view of a mining run: waves, damage, shelter, result. usage: tools/hurt.sh <log>
echo "waves $(grep -c 'SELFTEST wave' "$1"), hits $(grep -c 'SELFTEST hurt' "$1"), ignored while hit $(grep 'SELFTEST hurt' "$1" | grep -c 'Kein Gegner')"
grep -E "SELFTEST (hurt|afk|FAIL|done|deaths)|Shelter|AFK mining" "$1" | sed -E 's/^\[([0-9:]+)\].*(SELFTEST|Shelter|AFK)/\1 \2/; s/SELFTEST hurt ([0-9.]+) -> ([0-9.]+) by ([a-z._]+)( of ([a-z_]+))?, bunker ([a-z]+) closed ([a-z]+), fight: ([^,]*).*hand minecraft:([a-z_]+).*/\1 > \2 \5 bunker=\6 \8 | \9/' | cut -c1-190 | tail -${2:-25}
