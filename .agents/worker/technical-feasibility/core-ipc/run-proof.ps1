$ErrorActionPreference = "Stop"

$jdk25 = Get-ChildItem "C:\Program Files\Eclipse Adoptium\jdk-25*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdk25) {
    throw "JDK 25 not found under C:\Program Files\Eclipse Adoptium\jdk-25*"
}

$javac = Join-Path $jdk25.FullName "bin\javac.exe"
$java = Join-Path $jdk25.FullName "bin\java.exe"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$srcDir = Join-Path $root "src"
$outDir = Join-Path $root "out"

if (Test-Path $outDir) {
    Remove-Item -Recurse -Force $outDir
}
New-Item -ItemType Directory -Path $outDir | Out-Null

& $javac -d $outDir (Get-ChildItem $srcDir -Filter *.java | ForEach-Object { $_.FullName })
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $java -cp $outDir ProofRunner
exit $LASTEXITCODE
