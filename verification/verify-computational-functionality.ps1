# Run with JDK 25. Optional model checks use explicitly supplied local assets.
param([string] $Maven = 'mvn', [string] $E5ModelDirectory, [string] $NliModelDirectory,
    [string] $TokenizerLibrary, [string] $LlamaServer, [string] $LlamaModel)

$ErrorActionPreference = 'Stop'
if ([bool] $E5ModelDirectory -ne [bool] $NliModelDirectory) {
    throw 'Supply both E5ModelDirectory and NliModelDirectory for the encoder and NLI checks.'
}
if ([bool] $LlamaServer -ne [bool] $LlamaModel) {
    throw 'Supply both LlamaServer and LlamaModel for the criterion choice and reformulation checks.'
}

$root = Split-Path -Parent $PSScriptRoot
& $Maven -f "$root/pom.xml" -B -ntp verify dependency:copy-dependencies '-DincludeScope=runtime'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$separator = [IO.Path]::PathSeparator
$core = "$root/core/target/*$($separator)$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*$($separator)$root/dashboard/target/dependency/*"
$classpath = "$dashboard$($separator)$core"
$arguments = @('--enable-native-access=ALL-UNNAMED', '-cp', $classpath,
    "$PSScriptRoot/ComputationalFunctionalityCheck.java", $core)

if ($E5ModelDirectory) {
    $arguments += (Resolve-Path -LiteralPath $E5ModelDirectory).Path
    $arguments += (Resolve-Path -LiteralPath $NliModelDirectory).Path
} elseif ($LlamaServer) {
    $arguments += @('-', '-')
}
if ($LlamaServer) {
    $arguments += (Resolve-Path -LiteralPath $LlamaServer).Path
    $arguments += (Resolve-Path -LiteralPath $LlamaModel).Path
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
