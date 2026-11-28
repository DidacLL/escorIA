param(
    [string]$MavenCmd = "C:\Users\SCVRI\AppData\Local\Programs\IntelliJ IDEA Ultimate\plugins\maven-plugin\lib\maven3\bin\mvn.cmd",
    [switch]$KeepImages
)

$ErrorActionPreference = "Stop"
$ProofDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Push-Location $ProofDir

try {
    if (Get-Command mvn -ErrorAction SilentlyContinue) {
        $MavenExe = (Get-Command mvn).Source
    } elseif (Test-Path $MavenCmd) {
        $MavenExe = $MavenCmd
    } else {
        throw "Maven not found on PATH or at '$MavenCmd'"
    }

    Write-Output "=== ENVIRONMENT ==="
    Write-Output "ProofDir: $ProofDir"
    Write-Output "MavenExe: $MavenExe"
    & $MavenExe -version
    java -version

    Write-Output "`n=== 1. MAVEN BUILD (clean package) ==="
    & $MavenExe -B clean package
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed with exit code $LASTEXITCODE" }
    Write-Output "MVN_PACKAGE_EXIT=$LASTEXITCODE"

    $appJar = (Get-ChildItem "target\dashboard-candidate-proofs-*.jar" | Select-Object -First 1).FullName
    $winJars = Get-ChildItem "target\modules\*-win.jar" | ForEach-Object { $_.FullName }
    $modulePath = (@($appJar) + $winJars) -join ";"

    Write-Output "`n=== 2. CP-1: CodeArea + jdk.compiler Diagnostic Mapping ==="
    & java --enable-native-access=javafx.graphics --module-path $modulePath -m escoria.dashboard.proofs/escoria.proofs.cp1.Cp1CodeAreaProofApp
    if ($LASTEXITCODE -ne 0) { throw "CP-1 failed with exit code $LASTEXITCODE" }
    Write-Output "CP1_EXIT=$LASTEXITCODE"

    Write-Output "`n=== 3. CP-1 JLINK PACKAGING & LINKED EXECUTION ==="
    $jlinkModsDir = "target\jlink-modules"
    Remove-Item -Recurse -Force $jlinkModsDir -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Path $jlinkModsDir | Out-Null
    Copy-Item $appJar $jlinkModsDir
    Copy-Item "target\modules\*-win.jar" $jlinkModsDir

    $javaHome = (Get-Command java).Source | Split-Path | Split-Path
    $jlinkMp = (Join-Path $javaHome "jmods") + ";" + $jlinkModsDir

    $imgFeIncubator = "target\jlink-frontend-incubator"
    Remove-Item -Recurse -Force $imgFeIncubator -ErrorAction SilentlyContinue
    & jlink --module-path $jlinkMp `
        --add-modules java.base,javafx.controls,jfx.incubator.richtext,jfx.incubator.input `
        --output $imgFeIncubator --strip-debug --no-header-files --no-man-pages --compress=zip-6
    if ($LASTEXITCODE -ne 0) { throw "jlink frontend-incubator failed with exit code $LASTEXITCODE" }
    $feIncSizeMb = [Math]::Round(((Get-ChildItem -Recurse $imgFeIncubator | Measure-Object -Property Length -Sum).Sum / 1MB), 2)
    Write-Output "JLINK_FE_INCUBATOR_EXIT=0|SIZE_MB=$feIncSizeMb"
    & "$imgFeIncubator\bin\java.exe" --list-modules

    $imgFeControls = "target\jlink-frontend-controls"
    Remove-Item -Recurse -Force $imgFeControls -ErrorAction SilentlyContinue
    & jlink --module-path $jlinkMp `
        --add-modules java.base,javafx.controls `
        --output $imgFeControls --strip-debug --no-header-files --no-man-pages --compress=zip-6
    if ($LASTEXITCODE -ne 0) { throw "jlink frontend-controls failed with exit code $LASTEXITCODE" }
    $feCtrlSizeMb = [Math]::Round(((Get-ChildItem -Recurse $imgFeControls | Measure-Object -Property Length -Sum).Sum / 1MB), 2)
    Write-Output "JLINK_FE_CONTROLS_EXIT=0|SIZE_MB=$feCtrlSizeMb"

    $imgCp1 = "target\jlink-cp1-image"
    Remove-Item -Recurse -Force $imgCp1 -ErrorAction SilentlyContinue
    & jlink --module-path $jlinkMp `
        --add-modules escoria.dashboard.proofs,java.base,javafx.controls,jfx.incubator.richtext,jfx.incubator.input,java.compiler,jdk.compiler `
        --launcher cp1=escoria.dashboard.proofs/escoria.proofs.cp1.Cp1CodeAreaProofApp `
        --output $imgCp1 --strip-debug --no-header-files --no-man-pages --compress=zip-6
    if ($LASTEXITCODE -ne 0) { throw "jlink cp1-image failed with exit code $LASTEXITCODE" }
    $cp1ImgSizeMb = [Math]::Round(((Get-ChildItem -Recurse $imgCp1 | Measure-Object -Property Length -Sum).Sum / 1MB), 2)
    Write-Output "JLINK_CP1_EXIT=0|SIZE_MB=$cp1ImgSizeMb"

    $oldJavaHome = $env:JAVA_HOME
    $env:JAVA_HOME = $null
    try {
        & "$imgCp1\bin\java.exe" --enable-native-access=javafx.graphics -m escoria.dashboard.proofs/escoria.proofs.cp1.Cp1CodeAreaProofApp
        if ($LASTEXITCODE -ne 0) { throw "jlink CP-1 execution failed with exit code $LASTEXITCODE" }
        Write-Output "JLINK_CP1_RUN_EXIT=$LASTEXITCODE"
    } finally {
        $env:JAVA_HOME = $oldJavaHome
    }

    Write-Output "`n=== 4. CP-2: Virtualized TreeTableView + Coalesced FX Updates ==="
    & java --enable-native-access=javafx.graphics --module-path $modulePath -m escoria.dashboard.proofs/escoria.proofs.cp2.Cp2TreeTableProofApp
    if ($LASTEXITCODE -ne 0) { throw "CP-2 failed with exit code $LASTEXITCODE" }
    Write-Output "CP2_EXIT=$LASTEXITCODE"

    Write-Output "`n=== 5. CP-3: Complex ValueEditor + ImageView/Canvas OCR Overlay ==="
    & java --enable-native-access=javafx.graphics --module-path $modulePath -m escoria.dashboard.proofs/escoria.proofs.cp3.Cp3ValueEditorOverlayProofApp
    if ($LASTEXITCODE -ne 0) { throw "CP-3 failed with exit code $LASTEXITCODE" }
    Write-Output "CP3_EXIT=$LASTEXITCODE"

    if (-not $KeepImages) {
        Remove-Item -Recurse -Force $imgFeIncubator, $imgFeControls, $imgCp1, $jlinkModsDir -ErrorAction SilentlyContinue
        Write-Output "`nCleaned temporary jlink image directories (pass -KeepImages to retain)."
    }

    Write-Output "`nALL CANDIDATE PROOFS PASSED."
} finally {
    Pop-Location
}
