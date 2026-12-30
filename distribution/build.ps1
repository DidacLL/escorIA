param(
    [Parameter(Mandatory)][string]$Jdk,
    [string]$Mvn = 'mvn.cmd',
    [switch]$SkipMsi,
    [string]$AppVersion = '1.0.2',
    [string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
$Jdk = (Resolve-Path $Jdk).Path
$env:JAVA_HOME = $Jdk
$root = Split-Path $PSScriptRoot -Parent
$build = if ($OutputDirectory) { [IO.Path]::GetFullPath($OutputDirectory) } else { Join-Path $root 'target\distribution' }
if (Test-Path -LiteralPath $build) {
    if ($OutputDirectory) { throw "Output directory already exists: $build" }
    $build = Join-Path $root ('target\distribution-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
}
$icon = (Join-Path $PSScriptRoot 'escoria.ico').Replace('\', '/')
Write-Host "Building escorIA in $build"
$inputDir = Join-Path $build 'input'
$javafxDir = Join-Path $build 'javafx'
$runtime = Join-Path $build 'runtime'
$image = Join-Path $build 'image'
$package = Join-Path $build 'package'
$bin = Join-Path $Jdk 'bin'

function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed with exit code $LASTEXITCODE" }
}

New-Item -ItemType Directory $inputDir -Force | Out-Null
New-Item -ItemType Directory $javafxDir -Force | Out-Null
Push-Location $root
try {
    Run $Mvn @('install','-DskipTests')
    Run $Mvn @('-pl','core','dependency:copy-dependencies',
        '-DincludeScope=runtime',"-DoutputDirectory=$inputDir")
    foreach ($frontend in @('dashboard', 'companion')) {
        Run $Mvn @('-pl',$frontend,'dependency:copy-dependencies',
            '-DincludeScope=runtime','-DincludeGroupIds=org.openjfx',
            "-DoutputDirectory=$javafxDir")
        Run $Mvn @('-pl',$frontend,'dependency:copy-dependencies',
            '-DincludeScope=runtime','-DexcludeGroupIds=org.openjfx',
            "-DoutputDirectory=$inputDir")
    }

    $pom = [xml](Get-Content 'pom.xml' -Raw)
    $version = $pom.project.version
    $coreJar = "core-$version.jar"
    $dashboardJar = "dashboard-$version.jar"
    $companionJar = "companion-$version.jar"
    $mcpJar = "mcp-$version.jar"
    Copy-Item "core\target\$coreJar" $inputDir
    Copy-Item "dashboard\target\$dashboardJar" $inputDir
    Copy-Item "companion\target\$companionJar" $inputDir
    Copy-Item "mcp\target\$mcpJar" $inputDir

    # Keep only platform-classified JavaFX jars on the module path (empty aggregator jars have duplicate module names).
    Get-ChildItem $javafxDir -Filter 'javafx-*.jar' |
        Where-Object { $_.BaseName -notmatch '-(win|linux|mac)' } |
        Remove-Item -Force

    Run $Mvn @('-pl','core','javadoc:javadoc')
    $documentation = Join-Path $build 'documentation'
    Copy-Item 'core\target\reports\apidocs' $documentation -Recurse
    Run "$bin\jlink.exe" @('--add-modules',
        'java.se,jdk.management,jdk.compiler,jdk.charsets,jdk.localedata,jdk.zipfs,jdk.crypto.ec,jdk.unsupported',
        '--output',$runtime)

    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    $coreLauncher = Join-Path $build 'core.properties'
    [System.IO.File]::WriteAllText($coreLauncher, @"
main-jar=$coreJar
main-class=escoria.application.Application
win-console=false
win-menu=false
win-shortcut=false
icon=$icon
java-options=--enable-native-access=ALL-UNNAMED
"@, $utf8NoBom)

    $dashboardLauncher = Join-Path $build 'dashboard.properties'
    [System.IO.File]::WriteAllText($dashboardLauncher, @"
main-jar=$dashboardJar
main-class=escoria.dashboard.Main
win-console=false
win-menu=false
win-shortcut=false
icon=$icon
java-options=--enable-native-access=ALL-UNNAMED --enable-native-access=javafx.graphics --module-path `$ROOTDIR/javafx --add-modules javafx.controls
"@, $utf8NoBom)

    $companionLauncher = Join-Path $build 'companion.properties'
    [System.IO.File]::WriteAllText($companionLauncher, @"
main-jar=$companionJar
main-class=escoria.companion.Main
win-console=false
win-menu=false
win-shortcut=false
icon=$icon
java-options=--enable-native-access=ALL-UNNAMED --enable-native-access=javafx.graphics --module-path `$ROOTDIR/javafx --add-modules javafx.controls
"@, $utf8NoBom)

    $cliLauncher = Join-Path $build 'cli.properties'
    [System.IO.File]::WriteAllText($cliLauncher, @"
main-jar=$mcpJar
main-class=escoria.mcp.EscoriaCli
win-console=true
win-menu=false
win-shortcut=false
icon=$icon
java-options=--enable-native-access=ALL-UNNAMED
"@, $utf8NoBom)

    $applicationOptions = @('--name','escorIA','--app-version',$AppVersion,
        '--input',$inputDir,'--main-jar',$coreJar,'--main-class','escoria.application.Launcher',
        '--add-launcher',"escorIA-core=$coreLauncher",
        '--add-launcher',"escorIA-dashboard=$dashboardLauncher",
        '--add-launcher',"escorIA-companion=$companionLauncher",
        '--add-launcher',"escorIA-cli=$cliLauncher",
        '--runtime-image',$runtime,'--icon',$icon,
        '--app-content',$javafxDir,
        '--app-content',$documentation,
        '--java-options','--enable-native-access=ALL-UNNAMED')
    Run "$bin\jpackage.exe" (@('--type','app-image') + $applicationOptions + @('--dest',$image))

    foreach ($relative in @('javafx', 'documentation\index.html')) {
        if (-not (Test-Path -LiteralPath (Join-Path (Join-Path $image 'escorIA') $relative))) {
            throw "Missing application content: $relative"
        }
    }

    if (-not $SkipMsi) {
        Run "$bin\jpackage.exe" (@('--type','msi') + $applicationOptions + @(
            '--win-per-user-install',
            '--win-menu','--win-menu-group','escorIA','--win-shortcut','--win-shortcut-prompt',
            '--install-dir','escorIA','--dest',$package))
    }
} finally {
    Pop-Location
}
