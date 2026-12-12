# From the repository root: ./verification/verify-resident.ps1
# Use JDK 25. Supply -CoreLauncher to exercise an already packaged CoreMain.
# Supply both -RecognitionFixtures and -VoskLibrary to run the optional native checks.
param([string] $Maven = 'mvn', [string] $CoreLauncher = '',
      [string] $RecognitionFixtures = '', [string] $VoskLibrary = '', [string] $QaSettings = '')

$ErrorActionPreference = 'Stop'
if ([bool]$RecognitionFixtures -ne [bool]$VoskLibrary) {
    throw 'Supply both -RecognitionFixtures and -VoskLibrary for recognition checks.'
}
& "$PSScriptRoot/verify-foundation.ps1" -Maven $Maven
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$root = Split-Path -Parent $PSScriptRoot
$separator = [IO.Path]::PathSeparator
$core = "$root/core/target/*${separator}$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*${separator}$root/dashboard/target/dependency/*"
$arguments = @('-cp', $dashboard, "$PSScriptRoot/ResidentCoreCheck.java", $core)
if ($CoreLauncher) { $arguments += (Resolve-Path -LiteralPath $CoreLauncher).Path }
if ($RecognitionFixtures) {
    if (!$CoreLauncher) { $arguments += '-' }
    $arguments += @((Resolve-Path -LiteralPath $RecognitionFixtures).Path,
                    (Resolve-Path -LiteralPath $VoskLibrary).Path)
}
if ($QaSettings) {
    if (!$RecognitionFixtures) {
        if (!$CoreLauncher) { $arguments += '-' }
        $arguments += @('-', '-')
    }
    $arguments += (Resolve-Path -LiteralPath $QaSettings).Path
}
& java @arguments
exit $LASTEXITCODE
