# From the repository root: ./verification/verify-foundation.ps1
# Supply -Maven <path-to-mvn> when Maven is outside PATH. Run with JDK 25.
param([string] $Maven = 'mvn')

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
& $Maven -f "$root/pom.xml" -B -ntp clean verify dependency:copy-dependencies '-DincludeScope=runtime'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$separator = [IO.Path]::PathSeparator
& java -cp "$root/callable-api/target/classes${separator}$root/callable-api/target/test-classes" escoria.callable.TypedCompositions
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$core = "$root/core/target/*${separator}$root/core/target/dependency/*"
$dashboard = "$root/dashboard/target/*${separator}$root/dashboard/target/dependency/*"
$witness = New-Item -ItemType Directory -Force -Path "$root/core/target/verification"
& javac -encoding UTF-8 -cp $core -d $witness.FullName "$PSScriptRoot/CoreCheckServer.java"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& java -cp $dashboard "$PSScriptRoot/FoundationCheck.java" "$core${separator}$($witness.FullName)"
exit $LASTEXITCODE
