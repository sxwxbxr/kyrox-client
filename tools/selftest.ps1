# Runs the self test with low priority and ends its own game at once if that game ever gets a visible window.
param([string]$Parts = 'menu', [string]$Log = 'run/selftest.log', [int]$Minutes = 9, [switch]$Atm, [string]$Server = '')
Set-Location (Split-Path $PSScriptRoot)
$free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
if ($free -lt 8000) { "only $free MB free, not started"; exit 1 }
$env:JAVA_HOME = (Resolve-Path '.jdk/jdk-25*').Path
$env:ALSOFT_DRIVERS = 'null'
$stop = if ($Atm) { 'testinstanz/selftest.stop' } else { 'run/selftest/selftest.stop' }
if (Test-Path $stop) { Remove-Item $stop }
if ($Atm) {
    $p = Start-Process "$env:JAVA_HOME\bin\java.exe" -ArgumentList '@launch.args' -WorkingDirectory testinstanz -WindowStyle Hidden -PassThru -RedirectStandardOutput $Log -RedirectStandardError "$Log.err"
} else {
    $p = Start-Process cmd -ArgumentList "/c .\gradlew.bat --no-daemon --priority low :neoforge-26.1.2:runSelftest -Pparts=$Parts $(if ($Server) { "-Pserver=$Server" }) > $($Log -replace '/','\') 2>&1" -WindowStyle Hidden -PassThru
}
$p.PriorityClass = 'BelowNormal'
$end = (Get-Date).AddMinutes($Minutes); $seen = $false
while (-not $p.HasExited) {
    $games = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -cmatch 'selftestRunVmArgs' -or ($Atm -and $_.ProcessId -eq $p.Id) }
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
