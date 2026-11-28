param(
    [Parameter(Mandatory)][string]$JavaHome,
    [Parameter(Mandatory)][string]$JavaFxLib,
    [ValidateRange(1, 10)][int]$Trials = 2
)

$ErrorActionPreference = 'Stop'
$bin = Join-Path (Resolve-Path -LiteralPath $JavaHome).Path 'bin'
$fx = (Resolve-Path -LiteralPath $JavaFxLib).Path
$proofs = Split-Path -Parent $PSScriptRoot
$root = Join-Path ([IO.Path]::GetTempPath()) ("escoria-resource-proof-" + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $root 'classes'
$compilerImage = Join-Path $root 'compiler-image'
$compilerJar = Join-Path $root 'compiler-proof.jar'
New-Item -ItemType Directory -Path $classes | Out-Null
Write-Host "Evidence directory: $root"

function Build([string]$Tool, [string[]]$Arguments) {
    & (Join-Path $bin "$Tool.exe") @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Tool exited $LASTEXITCODE"
    }
}

function Start-Child([string]$Role, [string]$Executable, [string[]]$Arguments, [switch]$Visible) {
    $quoted = $Arguments | ForEach-Object { '"{0}"' -f $_ }
    $style = if ($Visible) { 'Normal' } else { 'Hidden' }
    $options = @{
        FilePath = $Executable
        ArgumentList = $quoted
        WorkingDirectory = $trialDir
        WindowStyle = $style
        PassThru = $true
        RedirectStandardOutput = Join-Path $trialDir "$Role-stdout.txt"
        RedirectStandardError = Join-Path $trialDir "$Role-stderr.txt"
    }
    $process = Start-Process @options
    $children.Add($process)
    return $process
}

function Assert-Live([Diagnostics.Process]$Process) {
    if ($Process.HasExited) {
        throw "Proof process $($Process.Id) exited $($Process.ExitCode); see $trialDir"
    }
}

function Wait-Ready([Diagnostics.Process]$Process, [string]$File, [string]$Pattern) {
    $path = Join-Path $trialDir $File
    $timer = [Diagnostics.Stopwatch]::StartNew()
    while ($timer.Elapsed.TotalSeconds -lt 20) {
        Assert-Live $Process
        if (Test-Path -LiteralPath $path) {
            if (!$Pattern -or (Select-String -LiteralPath $path -Pattern $Pattern -Quiet)) {
                return
            }
        }
        Start-Sleep -Milliseconds 50
    }
    throw "Timed out waiting for $File; see $trialDir"
}

function Signal([string]$Name) {
    New-Item -ItemType File -Path (Join-Path $trialDir $Name) | Out-Null
}

function Add-Sample([string]$Phase, [string[]]$Roles) {
    $sampleMs = $clock.ElapsedMilliseconds
    $unixMs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    foreach ($role in $Roles) {
        $process = $targets[$role]
        Assert-Live $process
        $process.Refresh()
        $samples.Add([pscustomobject]@{
            Trial = $trial
            Phase = $Phase
            ElapsedMs = $sampleMs
            UnixMs = $unixMs
            Role = $role
            Pid = $process.Id
            WorkingSetBytes = $process.WorkingSet64
            PrivateBytes = $process.PrivateMemorySize64
            PeakWorkingSetBytes = $process.PeakWorkingSet64
            CpuTicks = $process.TotalProcessorTime.Ticks
        })
    }
}

function Measure-Phase(
    [string]$Phase, [string[]]$Roles, [int]$Seconds,
    [string]$StartMarker, [string]$EndMarker, [Diagnostics.Process]$Controller
) {
    Write-Host "Trial $trial - $Phase"
    $timer = [Diagnostics.Stopwatch]::StartNew()
    Add-Sample $Phase $Roles
    if ($StartMarker) { Signal $StartMarker }
    do {
        Start-Sleep -Milliseconds 100
        Add-Sample $Phase $Roles
        if ($EndMarker) {
            Assert-Live $Controller
            if (Test-Path -LiteralPath (Join-Path $trialDir $EndMarker)) {
                return
            }
        }
    } while ($timer.Elapsed.TotalSeconds -lt $Seconds)
    if ($EndMarker) { throw "Timed out waiting for $EndMarker; see $trialDir" }
}

$javaVariables = 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'CLASSPATH'
$savedVariables = @{}
foreach ($variable in $javaVariables) {
    $savedVariables[$variable] = [Environment]::GetEnvironmentVariable($variable, 'Process')
    Remove-Item -LiteralPath "Env:$variable" -ErrorAction SilentlyContinue
}

try {
    $machine = Get-CimInstance Win32_ComputerSystem
    $os = Get-CimInstance Win32_OperatingSystem
    $cpu = Get-CimInstance Win32_Processor | Select-Object Name, NumberOfCores, NumberOfLogicalProcessors
    $ram = Get-CimInstance Win32_PhysicalMemory | Measure-Object Capacity -Sum
    $edition = Get-ItemProperty -LiteralPath 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion'
    $hostInfo = [ordered]@{
        RecordedUtc = [DateTimeOffset]::UtcNow.ToString('o')
        Manufacturer = $machine.Manufacturer
        Model = $machine.Model
        Cpu = @($cpu)
        InstalledRamBytes = $ram.Sum
        OsVisibleRamKiB = $os.TotalVisibleMemorySize
        FreePhysicalMemoryKiBAtSetup = $os.FreePhysicalMemory
        Os = $os.Caption
        OsVersion = $os.Version
        OsBuild = "$($os.BuildNumber).$($edition.UBR)"
        OsArchitecture = $os.OSArchitecture
        WindowsDisplayVersion = $edition.DisplayVersion
        PowerScheme = (powercfg.exe /GetActiveScheme | Out-String).Trim()
        PowerShell = $PSVersionTable.PSVersion.ToString()
        Javac = (& (Join-Path $bin 'javac.exe') -version | Out-String).Trim()
    }
    $hostInfo | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $root 'host.json') -Encoding utf8

    $sources = @((Get-ChildItem -LiteralPath (Join-Path $proofs 'core-ipc/src') -Filter '*.java').FullName) + @(
        (Join-Path $proofs 'javafx-windows/DesktopProof.java'),
        (Join-Path $proofs 'packaged-routine/src/proof/Proof.java'),
        (Join-Path $PSScriptRoot 'ResourceRun.java')
    )
    Build 'javac' (@('--release', '25', '-encoding', 'UTF-8', '--module-path', $fx,
            '--add-modules', 'javafx.controls', '-d', $classes) + $sources)
    Build 'jar' @('--create', '--file', $compilerJar, '-C', $classes, 'ResourceRun.class', '-C', $classes, 'proof')
    Build 'jlink' @('--add-modules', 'java.base,java.compiler,jdk.compiler,jdk.zipfs,java.management',
        '--output', $compilerImage)

    for ($trial = 1; $trial -le $Trials; $trial++) {
        $trialDir = Join-Path $root ('trial-{0:D2}' -f $trial)
        New-Item -ItemType Directory -Path $trialDir | Out-Null
        $samples = [Collections.Generic.List[object]]::new()
        $children = [Collections.Generic.List[Diagnostics.Process]]::new()
        $targets = @{}
        $clock = [Diagnostics.Stopwatch]::StartNew()
        try {
            $java = Join-Path $bin 'java.exe'
            $targets.core = Start-Child 'core' $java @('-cp', $classes, 'ResourceRun', 'core', $trialDir)
            Wait-Ready $targets.core 'core-data/core.json'
            Start-Sleep -Seconds 3
            Measure-Phase 'core_idle' @('core') 8

            $targets.dashboard = Start-Child 'dashboard' (Join-Path $bin 'javaw.exe') @('--module-path', $fx,
                '--add-modules', 'javafx.controls', '--enable-native-access=javafx.graphics', '-Dprism.verbose=true',
                '-cp', $classes, 'ResourceRun', 'dashboard', $trialDir) -Visible
            Measure-Phase 'dashboard_start' @('core', 'dashboard') 3
            Wait-Ready $targets.dashboard 'dashboard-stdout.txt' 'ENV Java='
            Measure-Phase 'co_idle' @('core', 'dashboard') 10

            $calls = Start-Child 'calls' $java @('-cp', $classes, 'ResourceRun', 'calls', $trialDir, $classes)
            Wait-Ready $calls 'calls-waiting'
            Measure-Phase 'waiting' @('core', 'dashboard') 8
            Measure-Phase 'ipc_active' @('core', 'dashboard') 20 'burst-go' 'burst-done' $calls
            Measure-Phase 'owner_reply' @('core', 'dashboard') 8 'reply-go' 'reply-done' $calls
            Measure-Phase 'core_post' @('core', 'dashboard') 10
            Signal 'core-stop'
            if (!$calls.WaitForExit(5000) -or $calls.ExitCode -ne 0 -or !$targets.core.WaitForExit(5000) -or
                $targets.core.ExitCode -ne 0) {
                throw "Core or its controller did not exit cleanly; see $trialDir"
            }
            $targets.dashboard.Kill()
            if (!$targets.dashboard.WaitForExit(5000)) { throw "Dashboard still running; see $trialDir" }

            $targets.compiler = Start-Child 'compiler' (Join-Path $compilerImage 'bin/java.exe') @(
                '-cp', $compilerJar, 'ResourceRun', 'compiler', $trialDir)
            Wait-Ready $targets.compiler 'compiler-ready'
            Measure-Phase 'compiler_idle' @('compiler') 5
            Measure-Phase 'compile_load' @('compiler') 20 'compile-go' 'compile-done' $targets.compiler
            Measure-Phase 'compiler_post' @('compiler') 10
            Signal 'compiler-stop'
            if (!$targets.compiler.WaitForExit(5000) -or $targets.compiler.ExitCode -ne 0) {
                throw "Compiler proof did not exit cleanly; see $trialDir"
            }
        } finally {
            foreach ($child in $children) {
                if (!$child.HasExited) { $child.Kill() }
                $child.Dispose()
            }
            if ($samples.Count -gt 0) {
                $samples | Export-Csv -LiteralPath (Join-Path $trialDir 'process.csv') -NoTypeInformation -Encoding utf8
            }
        }
    }
} finally {
    foreach ($variable in $javaVariables) {
        if ($null -ne $savedVariables[$variable]) {
            Set-Item -LiteralPath "Env:$variable" -Value $savedVariables[$variable]
        }
    }
}
