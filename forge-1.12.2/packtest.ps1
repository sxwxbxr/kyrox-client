# Starts a prepared pack copy (pack.py) with low priority and ends its own game at once if it ever gets a visible window.
param([Parameter(Mandatory)][string]$Target, [int]$Minutes = 14, [int]$FreeMB = 10000)
$Target = (Resolve-Path $Target).Path; $Game = "$Target\game"
$java = (Resolve-Path "$PSScriptRoot\..\.jdk\jdk8*\bin\java.exe").Path
$free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
if ($free -lt $FreeMB) { "only $free MB free, not started"; exit 1 }
$env:ALSOFT_DRIVERS = 'null'
$stop = "$Game\selftest.stop"
if (Test-Path $stop) { Remove-Item $stop }
$p = Start-Process $java -ArgumentList (Get-Content "$Target\launch.txt" -Raw) -WorkingDirectory $Game -WindowStyle Hidden -PassThru -RedirectStandardOutput "$Game\selftest.log" -RedirectStandardError "$Game\selftest.err"
$p.PriorityClass = 'BelowNormal'
"game $($p.Id)"
$end = (Get-Date).AddMinutes($Minutes)
while (-not $p.HasExited) {
    $p.Refresh()
    if ($p.MainWindowHandle -ne 0) { "VISIBLE WINDOW '$($p.MainWindowTitle)', ending my game $($p.Id)"; Stop-Process -Id $p.Id -Force }
    elseif ((Get-Date) -gt $end.AddSeconds(60)) { "does not close by itself, ending my game $($p.Id)"; Stop-Process -Id $p.Id -Force }
    elseif ((Get-Date) -gt $end -and -not (Test-Path $stop)) { 'time is up, asking the game to close'; New-Item $stop -ItemType File | Out-Null }
    Start-Sleep -Milliseconds 300
}
'finished'
