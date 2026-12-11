# Run with JDK 25. Optional model checks use explicitly supplied local assets.
param([string] $Maven = 'mvn', [string] $E5ModelDirectory, [string] $NliModelDirectory,
    [string] $TokenizerLibrary, [string] $CompletionProgram, [string] $RewriteModel,
    [string] $CoreLauncher)

$ErrorActionPreference = 'Stop'
if ([bool] $E5ModelDirectory -ne [bool] $NliModelDirectory) {
    throw 'Supply both E5ModelDirectory and NliModelDirectory for the encoder and NLI checks.'
}

if ([bool] $CompletionProgram -ne [bool] $RewriteModel) {
    throw 'Supply both CompletionProgram and RewriteModel for the optional local wording check.'
}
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

if ($E5ModelDirectory) {
    $arguments += (Resolve-Path -LiteralPath $E5ModelDirectory).Path
    $arguments += (Resolve-Path -LiteralPath $NliModelDirectory).Path
} elseif ($CompletionProgram) {
    $arguments += @('-', '-')
}
if ($CompletionProgram) {
    $arguments += (Resolve-Path -LiteralPath $CompletionProgram).Path
    $arguments += (Resolve-Path -LiteralPath $RewriteModel).Path
}

$previousLibrary = $env:RUST_LIBRARY_PATH
try {
    if ($TokenizerLibrary) {
        $env:RUST_LIBRARY_PATH = (Resolve-Path -LiteralPath $TokenizerLibrary).Path
    }
    & java @arguments
    $result = $LASTEXITCODE
} finally {
    $env:RUST_LIBRARY_PATH = $previousLibrary
}
exit $result
