# From the repository root: ./verification/verify-dashboard.ps1 -CoreLauncher <packaged CoreMain launcher>
# Requires an interactive Windows JavaFX session and JDK 25. Uses a fresh temporary data directory.
param(
    [Parameter(Mandatory = $true)][string] $CoreLauncher,
    [string] $Maven = 'mvn'
)

$ErrorActionPreference = 'Stop'
$launcher = (Resolve-Path -LiteralPath $CoreLauncher).Path
& "$PSScriptRoot/verify-foundation.ps1" -Maven $Maven
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$root = Split-Path -Parent $PSScriptRoot
$separator = [IO.Path]::PathSeparator
$dashboard = "$root/dashboard/target/*${separator}$root/dashboard/target/dependency/*"
$witness = New-Item -ItemType Directory -Force -Path "$root/dashboard/target/verification"
& javac -encoding UTF-8 -cp $dashboard -d $witness.FullName "$PSScriptRoot/DashboardCheck.java"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& java --enable-native-access=ALL-UNNAMED -cp "$dashboard${separator}$($witness.FullName)" escoria.dashboard.DashboardCheck $launcher
exit $LASTEXITCODE
