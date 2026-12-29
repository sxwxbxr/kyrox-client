#!/bin/sh
# Runs the hidden checks one after another, never two clients at once.
free() { for i in $(seq 1 200); do netstat -ano | grep -q ":25599 .*LISTEN" || return 0; sleep 3; done; exit 1; }
free; sleep 5
powershell -NoProfile -ExecutionPolicy Bypass -File tools/selftest.ps1 -Game testinstanz-ftb -Log run/ftb.log -Minutes 14 > run/ftb.txt 2>&1
sleep 5
W=worktrees/forge-1.20.1
powershell -NoProfile -ExecutionPolicy Bypass -File $W/forge-1.20.1/tools/selftest.ps1 -Game $W/testinstanz/fn/game -Minutes 14 > run/fn.txt 2>&1
