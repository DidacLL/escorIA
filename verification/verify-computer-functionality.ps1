# Run from the repository root with Windows JDK 25.
# -Desktop launches test apps, captures a visible swatch and exercises the system clipboard (replaces current contents).
# -ClipboardOnly runs the ordinary system clipboard read/write witness (replaces current contents).
# -Dispatch opens a temporary text file and a loopback URL in their registered handlers.
param([string] $Maven = 'mvn', [string] $RecognitionFixtures = '', [string] $VoskLibrary = '',
    [switch] $Desktop, [switch] $Dispatch, [switch] $ClipboardOnly)

$ErrorActionPreference = 'Stop'
if ([bool] $RecognitionFixtures -ne [bool] $VoskLibrary) {
    throw 'Supply both RecognitionFixtures and VoskLibrary for the native checks.'
}
$root = Split-Path -Parent $PSScriptRoot
& $Maven -f "$root/pom.xml" -B -ntp verify dependency:copy-dependencies '-DincludeScope=runtime'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$separator = [IO.Path]::PathSeparator
$core = "$root/core/target/*${separator}$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*${separator}$root/dashboard/target/dependency/*"
$arguments = @('--enable-native-access=ALL-UNNAMED', '-cp', "$dashboard${separator}$core",
    "$PSScriptRoot/ComputerFunctionalityCheck.java", $core)
if ($RecognitionFixtures) {
    $arguments += (Resolve-Path -LiteralPath $RecognitionFixtures).Path
    $arguments += (Resolve-Path -LiteralPath $VoskLibrary).Path
}
if ($Desktop) { $arguments += '--desktop' }
if ($Dispatch) { $arguments += '--dispatch' }
if ($ClipboardOnly) { $arguments += '--clipboard-only' }
& java @arguments
exit $LASTEXITCODE
