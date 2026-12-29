# Runs the self test with low priority and ends its own game at once if that game ever gets a visible window.
param([string]$Parts = 'menu', [string]$Log = 'run/selftest.log', [int]$Minutes = 9)
Set-Location $PSScriptRoot
$free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
if ($free -lt 8000) { "only $free MB free, not started"; exit 1 }
$env:JAVA_HOME = (Resolve-Path '../../../.jdk/jdk-25*').Path
$env:GRADLE_USER_HOME = Join-Path (Split-Path $PSScriptRoot) '.gradle\home'
$env:ALSOFT_DRIVERS = 'null'
$stop = 'run/obfuscated/selftest.stop'
if (Test-Path $stop) { Remove-Item $stop }
New-Item -ItemType Directory -Force run | Out-Null
$p = Start-Process cmd -ArgumentList "/c ..\gradlew.bat -p . --no-daemon --priority low --max-workers=3 runObfClient -Pselftest=$Parts > $($Log -replace '/','\') 2>&1" -WindowStyle Hidden -PassThru
$p.PriorityClass = 'BelowNormal'
$end = (Get-Date).AddMinutes($Minutes); $seen = $false
while (-not $p.HasExited) {
    $games = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -cmatch [regex]::Escape("hausclient.selftest=$Parts") -and $_.CommandLine -cmatch 'launchwrapper' }
    foreach ($g in $games) {
        $q = Get-Process -Id $g.ProcessId -ErrorAction SilentlyContinue
        if (-not $q) { continue }
        if (-not $seen) { $q.PriorityClass = 'BelowNormal'; "game $($q.Id), priority $($q.PriorityClass)"; $seen = $true }
        if ($q.MainWindowHandle -ne 0) { "VISIBLE WINDOW, ending my game $($q.Id)"; Stop-Process -Id $q.Id -Force }
        elseif ((Get-Date) -gt $end.AddSeconds(60)) { "does not close by itself, ending my game $($q.Id)"; Stop-Process -Id $q.Id -Force }
        elseif ((Get-Date) -gt $end -and -not (Test-Path $stop)) { 'time is up, asking the game to close'; New-Item $stop -ItemType File | Out-Null }
    }
    Start-Sleep -Milliseconds 700
}
if ($seen) { "finished" } else { "finished, but the watchdog never saw the game" }
