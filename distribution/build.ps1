param(
    [Parameter(Mandatory)][string]$Jdk
)
$ErrorActionPreference = 'Stop'
$Jdk = (Resolve-Path $Jdk).Path
$env:JAVA_HOME = $Jdk
$root = Split-Path $PSScriptRoot -Parent
$build = Join-Path $root 'target\distribution'
$inputDir = Join-Path $build 'input'
$runtime = Join-Path $build 'runtime'
$image = Join-Path $build 'image'
$package = Join-Path $build 'package'
$bin = Join-Path $Jdk 'bin'

function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed with exit code $LASTEXITCODE" }
}

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory $inputDir -Force | Out-Null
Push-Location $root
try {
    Run 'mvn.cmd' @('-pl','core','-am','install','-DskipTests')
    Run 'mvn.cmd' @('-pl','core','dependency:copy-dependencies',
        '-DincludeScope=runtime',"-DoutputDirectory=$inputDir")
    $pom = [xml](Get-Content 'pom.xml' -Raw)
    $jar = "core-$($pom.project.version).jar"
    Copy-Item "core\target\$jar" $inputDir
    Run 'mvn.cmd' @('-pl','core','javadoc:javadoc',
        "-DreportOutputDirectory=$build\documentation")
    Run "$bin\jlink.exe" @('--add-modules',
        'java.se,jdk.management,jdk.compiler,jdk.charsets,jdk.localedata,jdk.zipfs,jdk.crypto.ec,jdk.unsupported',
        '--output',$runtime)
    Run "$bin\jpackage.exe" @('--type','app-image','--name','escorIA',
        '--input',$inputDir,'--main-jar',$jar,'--main-class','escoria.core.Core',
        '--runtime-image',$runtime,'--win-console',
        '--java-options','-Descoria.root=$ROOTDIR',
        '--java-options','--enable-native-access=ALL-UNNAMED','--dest',$image)

    $installedImage = Join-Path $image 'escorIA'
    $cfg = Join-Path $installedImage 'app\escorIA.cfg'
    $content = Get-Content $cfg -Raw
    if ($content -notmatch '(?m)^app\.classpath=') {
        throw 'Missing generated application classpath'
    }
    $content = $content.Replace('[Application]', "[Application]" + [Environment]::NewLine + 'app.classpath=$ROOTDIR/classes')
    Set-Content -LiteralPath $cfg -Value $content -Encoding utf8NoBOM
    New-Item -ItemType Directory "$installedImage\classes" -Force | Out-Null
    Copy-Item "$build\documentation\apidocs" "$installedImage\documentation" -Recurse
    Run "$bin\jpackage.exe" @('--type','msi','--name','escorIA',
        '--app-image',$installedImage,'--win-per-user-install',
        '--install-dir','escorIA','--dest',$package)
} finally {
    Pop-Location
}
