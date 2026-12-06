# From the repository root: ./verification/verify-resident.ps1
# Use JDK 25. Supply -CoreLauncher to exercise an already packaged CoreMain.
param([string] $Maven = 'mvn', [string] $CoreLauncher = '')

$ErrorActionPreference = 'Stop'
& "$PSScriptRoot/verify-foundation.ps1" -Maven $Maven
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$root = Split-Path -Parent $PSScriptRoot
$separator = [IO.Path]::PathSeparator
$core = "$root/core/target/*${separator}$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*${separator}$root/dashboard/target/dependency/*"
$arguments = @('-cp', $dashboard, "$PSScriptRoot/ResidentCoreCheck.java", $core)
if ($CoreLauncher) { $arguments += (Resolve-Path -LiteralPath $CoreLauncher).Path }
& java @arguments
exit $LASTEXITCODE
