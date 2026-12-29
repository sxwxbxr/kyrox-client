#!/bin/sh
# Runs hidden pack checks one after another, never two clients at once. usage: tools/queue.sh ftb|fn|bmc4 ...
W=worktrees/forge-1.20.1
PS="powershell -NoProfile -ExecutionPolicy Bypass -File"
for pack in "$@"; do
  for i in $(seq 1 200); do netstat -ano | grep -q ":25599 .*LISTEN" || break; sleep 3; done
  sleep 4
  case $pack in
    ftb) $PS tools/selftest.ps1 -Game testinstanz-ftb -Log run/ftb.log -Minutes 14 > run/ftb.txt 2>&1 ;;
    *) $PS $W/forge-1.20.1/tools/selftest.ps1 -Game $W/testinstanz/$pack/game -Minutes 14 > run/$pack.txt 2>&1
       cp $W/testinstanz/$pack/game/selftest.log run/$pack.log ;;
  esac
  echo "== $pack"; cat run/$pack.txt; grep SELFTEST run/$pack.log | grep -v " screen " | sed 's/.*SELFTEST/SELFTEST/' | cut -c1-240
done
