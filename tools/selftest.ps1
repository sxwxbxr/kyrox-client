# Runs the self test with low priority and ends its own game at once if that game ever gets a visible window.
param([string]$Parts = 'menu', [string]$Log = 'run/selftest.log', [int]$Minutes = 9, [string]$Game = '', [string]$Server = '', [ValidateSet('neoforge-26.1.2', 'neoforge-1.21.1', 'forge-1.20.1')][string]$Project = 'neoforge-26.1.2', [string]$Loader = '', [string]$Java = '')
Set-Location (Split-Path $PSScriptRoot)
$free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
if ($free -lt 8000) { "only $free MB free, not started"; exit 1 }
# A worktree has no JDK of its own.
$jdk = if (Test-Path '.jdk') { '.jdk' } else { '../../.jdk' }
$env:JAVA_HOME = (Resolve-Path "$jdk/jdk-25*").Path
$own = [regex]::Escape("$(Get-Location)\$Project")
$env:ALSOFT_DRIVERS = 'null'
# A fresh folder would show the loader's window and play sound.
$own1 = @{ 'forge-1.20.1' = 'run/selftest-1201'; 'neoforge-1.21.1' = 'run/selftest-1.21.1'; 'neoforge-26.1.2' = 'run/selftest' }[$Project]
$dir = if ($Game) { $Game } else { $own1 }
$quiet = (Select-String "$dir/config/fml.toml" -Pattern '^earlyWindowControl\s*=\s*false' -Quiet -ErrorAction SilentlyContinue) -and
    (Select-String "$dir/options.txt" -Pattern '^soundCategory_master:0\.0' -Quiet -ErrorAction SilentlyContinue) -and ((Test-Path "$dir/mods/hiddenwindow*.jar") -or $Project -eq 'forge-1.20.1')
if (-not $quiet) { "$dir is not prepared for a silent, hidden game, not started"; exit 1 }
$stop = if ($Game) { "$Game/selftest.stop" } else { "$own1/selftest.stop" }
if (Test-Path $stop) { Remove-Item $stop }
$status = Join-Path (Split-Path $stop) 'afk-status.txt'
if (Test-Path $status) { Remove-Item $status }
if ($Game) {
    $p = Start-Process "$(if ($Java) { $Java } else { "$env:JAVA_HOME\bin\java.exe" })" -ArgumentList '@launch.args' -WorkingDirectory $Game -WindowStyle Hidden -PassThru -RedirectStandardOutput $Log -RedirectStandardError "$Log.err"
} else {
    $p = Start-Process cmd -ArgumentList "/c .\gradlew.bat --no-daemon --priority low :${Project}:runSelftest -Pparts=$Parts $(if ($Loader) { "-Ploader=$Loader" }) $(if ($Server) { "-Pserver=$Server" }) > $($Log -replace '/','\') 2>&1" -WindowStyle Hidden -PassThru
}
$p.PriorityClass = 'BelowNormal'
$end = (Get-Date).AddMinutes($Minutes); $seen = $false
while (-not $p.HasExited) {
    $games = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { ($_.CommandLine -cmatch 'selftestRunVmArgs' -and $_.CommandLine.Replace('\\','\') -match $own) -or ($Game -and $_.ProcessId -eq $p.Id) }
    foreach ($g in $games) {
        $q = Get-Process -Id $g.ProcessId -ErrorAction SilentlyContinue
        if (-not $q) { continue }
        if (-not $seen) { $q.PriorityClass = 'BelowNormal'; "game $($q.Id), priority $($q.PriorityClass)"; $seen = $true }
        if ($q.MainWindowHandle -ne 0) { "VISIBLE WINDOW, ending my game $($q.Id)"; Stop-Process -Id $q.Id -Force }
        elseif ((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024 -lt 8000) { "less than 8000 MB free, ending my game $($q.Id)"; Stop-Process -Id $q.Id -Force }
        elseif ((Test-Path $status) -and (Get-Item $status).LastWriteTime -lt (Get-Date).AddMinutes(-8) -and (Get-Date) -lt $end) { "STUCK, no status for 8 minutes, asking my game to close"; $end = Get-Date }
        elseif ((Get-Date) -gt $end.AddSeconds(60)) { "does not close by itself, ending my game $($q.Id)"; Stop-Process -Id $q.Id -Force }
        elseif ((Get-Date) -gt $end -and -not (Test-Path $stop)) { 'time is up, asking the game to close'; New-Item $stop -ItemType File | Out-Null }
    }
    Start-Sleep -Milliseconds 700
}
if ($seen) { "finished" } else { "finished, but the watchdog never saw the game" }
