param(
    [Parameter(Mandatory)][string]$Jdk,
    [Parameter(Mandatory)][string]$JavaFxJmods,
    [Parameter(Mandatory)][string]$Maven,
    [Parameter(Mandatory)][string]$Wix,
    [Parameter(Mandatory)][string]$OperationAssets,
    [switch]$AppImageOnly
)
$ErrorActionPreference = 'Stop'
$app = 'EscoriaWitness81-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$build = New-Item -ItemType Directory (Join-Path $env:TEMP $app)
$data = New-Item -ItemType Directory (Join-Path $env:LOCALAPPDATA "$app-data")
$installed = Join-Path $env:LOCALAPPDATA $app
$msiexec = Join-Path $env:SystemRoot 'System32\msiexec.exe'
$priorProof = Join-Path $PSScriptRoot '../../operation-design/windows-proof'
$bin = Join-Path $Jdk 'bin'
$inputDir = Join-Path $build.FullName 'input'
$package = Join-Path $build.FullName 'package'
$runtime = Join-Path $build.FullName 'runtime'
$manifest = @{}
foreach ($line in Get-Content (Join-Path $priorProof 'SHA256.txt')) {
    if ($line -match '^(\S+) (\S+)$') { $manifest[$Matches[2]] = $Matches[1] }
}

function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed with exit code $LASTEXITCODE" }
}

function Compile([string]$module, [string[]]$flags, [string[]]$extra) {
    $out = New-Item -ItemType Directory (Join-Path $build.FullName $module)
    $source = @(Get-ChildItem (Join-Path $PSScriptRoot "src/$module") -Filter *.java -Recurse |
        ForEach-Object FullName)
    Run "$bin\javac.exe" (@('-encoding', 'UTF-8', '-d', $out.FullName) + $flags + $source + $extra)
    Run "$bin\jar.exe" @('--create', '--file', "$inputDir\witness-$module.jar", '-C', $out.FullName, '.')
}

function WaitFor([scriptblock]$condition, [string]$what) {
    $until = [DateTime]::UtcNow.AddSeconds(35)
    while ([DateTime]::UtcNow -lt $until) {
        if (& $condition) { return }
        Start-Sleep -Milliseconds 100
    }
    throw "Timed out waiting for $what"
}

function Launch([string]$exe, [string]$argument, [string]$working, [string]$label) {
    $parameters = @{
        FilePath = $exe; WorkingDirectory = $working; PassThru = $true; WindowStyle = 'Hidden'
        RedirectStandardOutput = (Join-Path $build.FullName "$label.out")
        RedirectStandardError = (Join-Path $build.FullName "$label.err")
    }
    if ($argument) { $parameters.ArgumentList = $argument }
    Start-Process @parameters
}

function Finish($process, [string]$label) {
    if (!$process.WaitForExit(45000)) {
        Stop-Process -Id $process.Id
        throw "$label did not exit"
    }
    Get-Content (Join-Path $build.FullName "$label.out")
    Get-Content (Join-Path $build.FullName "$label.err")
    if ($process.ExitCode -ne 0) { throw "$label failed with exit code $($process.ExitCode)" }
}

function SaveBody([string]$body) {
    @{body=$body} | ConvertTo-Json | Set-Content (Join-Path $data.FullName 'routine.json') -Encoding utf8NoBOM
}

function ImageSnapshot {
    @(Get-ChildItem $installed -Recurse -File | Sort-Object FullName |
        ForEach-Object { "$($_.FullName) $((Get-FileHash -LiteralPath $_.FullName).Hash)" })
}

Write-Host "Build and logs: $($build.FullName)"
Write-Host "User data: $($data.FullName)"
Run $Maven @('-B', '-f', "$PSScriptRoot\pom.xml", 'dependency:copy-dependencies',
    "-DoutputDirectory=$inputDir", '-DincludeScope=runtime')
Run $Maven @('-B', '-f', "$PSScriptRoot\pom.xml", 'dependency:tree',
    "-DoutputFile=$($build.FullName)\dependencies.txt")
$classpath = @("$inputDir\*", "$inputDir\witness-api.jar", "$inputDir\witness-protocol.jar") -join ';'
Compile 'api' @() @()
Compile 'protocol' @('-cp', "$inputDir\*") @()
Compile 'core' @('-cp', $classpath) @((Join-Path $priorProof 'RecognitionProof.java'),
    (Join-Path $priorProof 'EncoderProof.java'))
$modules = 'java.se,jdk.management,jdk.compiler,jdk.charsets,jdk.localedata,jdk.zipfs,jdk.crypto.ec,jdk.unsupported,javafx.controls'
Run "$bin\jlink.exe" @('--module-path', "$Jdk\jmods;$JavaFxJmods", '--add-modules', $modules, '--output', $runtime)
Compile 'dashboard' @('-cp', $classpath, '--system', $runtime, '--add-modules', 'javafx.controls') @()
function StageDlls([string]$jar, [string]$entry, [string]$destination) {
    $out = New-Item -ItemType Directory (Join-Path $inputDir $destination)
    $extract = New-Item -ItemType Directory (Join-Path $build.FullName $destination)
    Push-Location $extract.FullName
    try {
        Run "$bin\jar.exe" @('--extract', '--file', $jar, $entry)
        Get-ChildItem $entry -Filter *.dll | Copy-Item -Destination $out.FullName
        Get-ChildItem $out.FullName -Filter *.dll | Get-FileHash |
            ForEach-Object { "$(Split-Path $_.Path -Leaf) $($_.Hash)" }
    } finally {
        Pop-Location
    }
}
$voskJar = Join-Path $inputDir 'vosk-0.3.45.jar'
StageDlls $voskJar 'win32-x86-64' 'native-speech'
# The JNA binding needs only the DLLs. Keep Vosk's resource tree off Tess4J's extraction classpath.
Move-Item -LiteralPath $voskJar -Destination $build.FullName
StageDlls (Join-Path $inputDir 'tokenizers-0.34.0.jar') 'native/lib/win-x86_64/cpu' 'native-tokenizer'
$nativeData = New-Item -ItemType Directory (Join-Path $data.FullName 'models-and-fixtures')
foreach ($asset in @('eng.traineddata', 'test.wav', 'e5.onnx', 'tokenizer.json', 'vosk-model-small-en-us-0.15.zip')) {
    $source = Join-Path $OperationAssets $asset
    if ((Get-FileHash $source).Hash -ne $manifest[$asset]) { throw "Unexpected hash for $asset" }
    if ($asset.EndsWith('.zip')) {
        Expand-Archive -LiteralPath $source -DestinationPath $nativeData.FullName
    } else {
        Copy-Item -LiteralPath $source -Destination $nativeData.FullName
    }
}
$launcher = Join-Path $build.FullName 'core.properties'
@(
    'main-jar=witness-core.jar'
    'main-class=InstalledCore'
    'win-console=true'
    'java-options=--enable-native-access=ALL-UNNAMED -Dai.djl.offline=true'
) | Set-Content $launcher
$imageDir = Join-Path $build.FullName 'image'
Run "$bin\jpackage.exe" @('--type', 'app-image', '--name', $app, '--input', $inputDir,
    '--runtime-image', $runtime, '--main-jar', 'witness-dashboard.jar', '--main-class', 'InstalledDashboard',
    '--win-console', '--java-options', '--add-modules=javafx.controls',
    '--java-options', '--enable-native-access=javafx.graphics',
    '--add-launcher', "WitnessCore=$launcher", '--dest', $imageDir)
if ($AppImageOnly) {
    $installed = Join-Path $imageDir $app
} else {
    $env:PATH = "$Wix;$env:SystemRoot\System32;$env:SystemRoot"
    Run "$bin\jpackage.exe" @('--verbose', '--type', 'msi', '--name', $app, '--app-image', "$imageDir\$app",
        '--win-per-user-install', '--install-dir', $app, '--dest', $package)
    $msi = (Get-ChildItem $package -Filter '*.msi' | Select-Object -First 1).FullName
    $installLog = Join-Path $build.FullName 'msi-install.log'
    $msiInstall = Start-Process $msiexec -WindowStyle Hidden -Wait -PassThru -ArgumentList @(
        '/i', ('"{0}"' -f $msi), '/qn', '/norestart', '/l*v', ('"{0}"' -f $installLog))
    if ($msiInstall.ExitCode -ne 0) { throw "MSI install exit $($msiInstall.ExitCode); see $installLog" }
}
$dashboard = Join-Path $installed "$app.exe"
$core = Join-Path $installed 'WitnessCore.exe'
try {
    if (!(Test-Path -LiteralPath $dashboard) -or !(Test-Path -LiteralPath $core)) {
        throw "Launchers missing from $installed; see $installLog"
    }
    $before = ImageSnapshot
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
    Remove-Item Env:JAVA_HOME,Env:JDK_HOME,Env:JAVA_TOOL_OPTIONS,Env:JDK_JAVA_OPTIONS,Env:_JAVA_OPTIONS,Env:CLASSPATH,
        Env:RUST_LIBRARY_PATH,Env:RUST_FLAVOR,Env:ENGINE_CACHE_DIR,Env:DJL_OFFLINE -ErrorAction SilentlyContinue
    $env:ESCORIA_WITNESS_RUN = $data.Name
    $env:TEMP = $env:TMP = (New-Item -ItemType Directory (Join-Path $data.FullName 'temp')).FullName
    $env:DJL_CACHE_DIR = Join-Path $data.FullName 'unused-djl-cache'
    [IO.File]::WriteAllBytes((Join-Path $data.FullName 'fixture.bin'), [byte[]](104, 105))
    Add-Type -AssemblyName System.Drawing
    $bitmap = [Drawing.Bitmap]::new(3, 2)
    try {
        $bitmap.SetPixel(1, 0, [Drawing.Color]::FromArgb(255, 34, 136, 68))
        $bitmap.Save((Join-Path $data.FullName 'input.png'), [Drawing.Imaging.ImageFormat]::Png)
    } finally { $bitmap.Dispose() }
    '{"port":0}' | Set-Content (Join-Path $data.FullName 'core.json')
    SaveBody (@(
        'var release = input.path().resolveSibling("release");'
        'for (int attempt = 0; !java.nio.file.Files.exists(release) && attempt < 400; attempt++) {'
        '    Thread.sleep(50);'
        '}'
        'if (!java.nio.file.Files.exists(release)) throw new IllegalStateException("release not received");'
        'var text = new String(read.call(input.path()), java.nio.charset.StandardCharsets.UTF_8);'
        'return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(text + input.suffix());'
    ) -join [Environment]::NewLine)
    Finish (Launch $dashboard 'first' $data.FullName 'first') 'first'
    $first = Get-Content (Join-Path $data.FullName 'first.json') -Raw | ConvertFrom-Json
    $calls = Join-Path $data.FullName 'calls.jsonl'
    WaitFor { (Test-Path $calls) -and (Select-String -Quiet -SimpleMatch '"event":"entry"' -Path $calls) } 'Routine entry'
    if (Select-String -Quiet -SimpleMatch '"event":"result"' -Path $calls) { throw 'Work ended before releasing' }
    Get-Process -Id $first.pid -ErrorAction Stop | Out-Null
    Finish (Launch $core '' $data.FullName 'second-core') 'second-core'
    if (!(Select-String -Quiet -SimpleMatch 'SECOND CORE EXCLUDED' "$($build.FullName)\second-core.out")) {
        throw 'Second core did not demonstrate lock exclusion'
    }
    New-Item -ItemType File (Join-Path $data.FullName 'release') | Out-Null
    WaitFor { Select-String -Quiet -SimpleMatch '\"hi!\"' -Path $calls } 'detached Routine result'
    Finish (Launch $dashboard 'reattach' $data.FullName 'reattach') 'reattach'
    WaitFor { !(Test-Path (Join-Path $data.FullName 'core.json')) } 'first core cleanup'
    SaveBody 'return input.suffix().missingMethod();'
    Finish (Launch $dashboard 'invalid' $data.FullName 'invalid') 'invalid'
    WaitFor { !(Test-Path (Join-Path $data.FullName 'core.json')) } 'second core cleanup'
    SaveBody 'return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(new String(read.call(input.path())).toUpperCase(java.util.Locale.ROOT) + input.suffix());'
    Finish (Launch $dashboard 'edited' $data.FullName 'edited') 'edited'
    WaitFor { !(Test-Path (Join-Path $data.FullName 'core.json')) } 'third core cleanup'

    foreach ($order in @('encoder-first', 'speech-first')) {
        $env:TEMP = $env:TMP = (New-Item -ItemType Directory (Join-Path $data.FullName "temp-$order")).FullName
        Finish (Launch $core $order $nativeData.FullName $order) $order
        $output = Get-Content "$($build.FullName)\$order.out" -Raw
        if ($output -notmatch 'OCR eng text=Invoice number 123 exact=true boxes=3' -or
                $output -notmatch 'words=15\b' -or $output -notmatch 'E5 dims=384') {
            throw ('Unexpected fixture values: ' + $order)
        }
    }
    if (Compare-Object $before (ImageSnapshot)) { throw 'Installed image changed' }
    Write-Host "LAUNCHERS, USER DATA AND BOTH NATIVE ORDERS PASSED"
} finally {
    $descriptor = Join-Path $data.FullName 'core.json'
    if (Test-Path $descriptor) {
        Get-Process -Name 'WitnessCore' -ErrorAction SilentlyContinue |
            Where-Object Path -EQ $core | Stop-Process
    }
    if (!$AppImageOnly) {
        $removeLog = Join-Path $build.FullName 'msi-uninstall.log'
        $remove = Start-Process $msiexec -WindowStyle Hidden -Wait -PassThru -ArgumentList @(
            '/x', ('"{0}"' -f $msi), '/qn', '/norestart', '/l*v', ('"{0}"' -f $removeLog))
        Write-Host "MSI uninstall exit: $($remove.ExitCode). User data retained: $(Test-Path $data.FullName)"
        if ($remove.ExitCode -ne 0) { throw "MSI uninstall failed; see $removeLog" }
    }
}
