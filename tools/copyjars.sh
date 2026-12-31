#!/bin/sh
# Puts the freshly built test jars into the pack copies (never into a real instance). usage: tools/copyjars.sh <worktree>
cd "$(dirname "$0")/.." || exit 1
K=$1 V=$(sed -n "s/^version *= *.\([0-9.]*\).*/\1/p;s/^ *version *= *.\([0-9.]*\).*/\1/p" "$1/build.gradle" | head -1)
swap() { g=$1; shift; rm -f "$g"/mods/kyrox-client-*.jar; cp "$@" "$g/mods/"; }
swap testinstanz $K/neoforge-26.1.2/build/libs/kyrox-client-*-selftest.jar
swap testinstanz-ftb $K/neoforge-26.1.2/build/libs/kyrox-client-*-selftest.jar
for p in bmc4 fn plain; do swap worktrees/forge-1.20.1/testinstanz/$p/game $K/forge-1.20.1/build/libs/kyrox-client-*-$V.jar $K/forge-1.20.1/build/libs/kyrox-client-*-selftest.jar; done
swap worktrees/forge-1.12.2/testinstanz/rl/game $K/forge-1.12.2/build/libs/kyrox-client-forge-1.12.2-$V.jar $K/forge-1.12.2/build/libs/kyrox-client-forge-1.12.2-$V-selftest.jar
