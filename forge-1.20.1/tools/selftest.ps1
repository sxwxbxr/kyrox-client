# Starts a prepared pack copy (tools/pack.py) with low priority and ends its own game at once if it ever gets a visible window.
param([Parameter(Mandatory)][string]$Game, [int]$Minutes = 20, [int]$FreeMB = 10000, [string]$Java = 'java')
$Game = (Resolve-Path $Game).Path
if (-not (Test-Path "$Game\launch.args")) { "no launch.args in $Game, run tools/pack.py first"; exit 1 }
if (-not (Select-String -Path "$Game\config\fml.toml" -Pattern '^earlyWindowControl\s*=\s*false' -Quiet)) { "earlyWindowControl is not false, run tools/quiet.sh first"; exit 1 }
$free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
if ($free -lt $FreeMB) { "only $free MB free, not started"; exit 1 }
$env:ALSOFT_DRIVERS = 'null'
$stop = "$Game\selftest.stop"
if (Test-Path $stop) { Remove-Item $stop }
$p = Start-Process $Java -ArgumentList '@launch.args' -WorkingDirectory $Game -WindowStyle Hidden -PassThru -RedirectStandardOutput "$Game\selftest.log" -RedirectStandardError "$Game\selftest.err"
$p.PriorityClass = 'BelowNormal'
"game $($p.Id), log $Game\selftest.log"
$end = (Get-Date).AddMinutes($Minutes)
while (-not $p.HasExited) {
    $p.Refresh()
    if ($p.MainWindowHandle -ne 0) { "VISIBLE WINDOW, ending my game $($p.Id)"; Stop-Process -Id $p.Id -Force }
    elseif ((Get-Date) -gt $end.AddSeconds(60)) { "does not close by itself, ending my game $($p.Id)"; Stop-Process -Id $p.Id -Force }
    elseif ((Get-Date) -gt $end -and -not (Test-Path $stop)) { 'time is up, asking the game to close'; New-Item $stop -ItemType File | Out-Null }
    Start-Sleep -Milliseconds 700
}
"finished with $($p.ExitCode)"
Select-String -Path "$Game\selftest.log" -Pattern 'SELFTEST (FAIL|done)' | ForEach-Object Line
