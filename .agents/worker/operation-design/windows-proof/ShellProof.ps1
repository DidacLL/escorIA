$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
$folder = (New-Object -ComObject Shell.Application).NameSpace('shell:AppsFolder')
$rows = @($folder.Items() | ForEach-Object { [pscustomobject]@{name=$_.Name; identity=$_.Path} })
$encoded = ConvertTo-Json -InputObject $rows -Compress
$decoded = ConvertFrom-Json -InputObject $encoded
if ($decoded.Count -ne $rows.Count) { throw 'Catalogue JSON count mismatch' }
"catalogue=" + $decoded.Count
foreach ($fixture in @(@('{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\charmap.exe','charmap'), @('Microsoft.WindowsCalculator_8wekyb3d8bbwe!App','CalculatorApp'))) {
  $id,$procName = $fixture
  $item = @($folder.Items() | Where-Object Path -CEQ $id)
  if ($item.Count -ne 1) { throw "Expected a single identity for $id" }
  if (Get-Process -Name $procName -ErrorAction SilentlyContinue) { "already active; skipping $id"; continue }
  $timer = [Diagnostics.Stopwatch]::StartNew()
  $item[0].InvokeVerb()
  $seen = $null
  while (-not $seen -and $timer.ElapsedMilliseconds -lt 10000) {
    Start-Sleep -Milliseconds 100
    $seen = Get-Process -Name $procName -ErrorAction SilentlyContinue | Where-Object StartTime -GE (Get-Date).AddMilliseconds(-$timer.ElapsedMilliseconds-500)
  }
  "$id dispatch returned; new matching process=" + [bool]$seen + " time_ms=" + $timer.ElapsedMilliseconds
  foreach ($owned in $seen) { if ($owned.MainWindowHandle -ne 0) { [void]$owned.CloseMainWindow() } }
}
if (@($folder.Items() | Where-Object Path -CEQ 'escoria-proof-absent').Count -ne 0) { throw 'absent fixture unexpectedly resolves' }
'missing identity rejected before activation'
