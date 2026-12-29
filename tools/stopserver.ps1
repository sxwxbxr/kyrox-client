# Ends the local test server of this project, and nothing else.
param([int]$Port = 25599)
$c = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
if ($c) {
    $p = Get-CimInstance Win32_Process -Filter "ProcessId=$($c.OwningProcess)"
    if ($p.CommandLine -match 'testserver') { Stop-Process -Id $p.ProcessId -Force; "test server $($p.ProcessId) stopped" } else { 'port belongs to another program, left alone' }
}
