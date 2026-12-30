#!/bin/sh
# Runs hidden pack checks one after another; may run beside the long run. Waits for 14 GB of free memory. usage: tools/queue.sh atm|ftb|fn|bmc4|rl ...
W=worktrees/forge-1.20.1
PS="powershell -NoProfile -ExecutionPolicy Bypass -File"
for pack in "$@"; do
  until [ "$(powershell -NoProfile -Command "[int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1024)" | tr -d "\r")" -gt 14000 ]; do sleep 20; done
  case $pack in
    ftb) $PS tools/selftest.ps1 -Game testinstanz-ftb -Log run/ftb.log -Minutes 22 > run/ftb.txt 2>&1 ;;
    atm) $PS tools/selftest.ps1 -Game testinstanz -Log run/atm.log -Minutes 22 > run/atm.txt 2>&1 ;;
    rl) $PS worktrees/forge-1.12.2/forge-1.12.2/packtest.ps1 -Target worktrees/forge-1.12.2/testinstanz/rl -Minutes 22 > run/rl.txt 2>&1
       cp worktrees/forge-1.12.2/testinstanz/rl/game/selftest.log run/rl.log ;;
    *) $PS $W/forge-1.20.1/tools/selftest.ps1 -Game $W/testinstanz/$pack/game -Minutes 22 > run/$pack.txt 2>&1
       cp $W/testinstanz/$pack/game/selftest.log run/$pack.log ;;
  esac
  echo "== $pack"; cat run/$pack.txt; grep SELFTEST run/$pack.log | grep -v " screen " | sed 's/.*SELFTEST/SELFTEST/' | cut -c1-240
done
