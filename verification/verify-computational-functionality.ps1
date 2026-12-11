# Run with JDK 25.
param([string] $Maven = 'mvn', [string] $CoreLauncher)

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

& java @arguments
exit $LASTEXITCODE