# Run with JDK 25.
param([string] $Maven = 'mvn', [string] $CoreLauncher, [string] $E5ModelPath, [string] $E5TokenizerPath)

if ([bool] $E5ModelPath -ne [bool] $E5TokenizerPath) {
    throw 'Supply both E5ModelPath and E5TokenizerPath for the dense reuse check.'
}

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
& $Maven -f "$root/pom.xml" -B -ntp verify dependency:copy-dependencies '-DincludeScope=runtime'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$separator = [IO.Path]::PathSeparator
$core = "$root/core/target/*$($separator)$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*$($separator)$root/dashboard/target/dependency/*"
$classpath = "$dashboard$($separator)$core"
$arguments = @('--enable-native-access=ALL-UNNAMED', '-cp', $classpath,
    "$PSScriptRoot/ComputationalFunctionalityCheck.java")
if ($CoreLauncher) {
    $arguments += @((Resolve-Path -LiteralPath $CoreLauncher).Path, '--core-launcher')
} else {
    $arguments += @($core, '--classpath')
}

if ($E5ModelPath) {
    $arguments += @((Resolve-Path -LiteralPath $E5ModelPath).Path, (Resolve-Path -LiteralPath $E5TokenizerPath).Path)
}
& java @arguments
exit $LASTEXITCODE