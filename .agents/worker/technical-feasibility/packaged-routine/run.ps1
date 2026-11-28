param([Parameter(Mandatory=$true)][string]$Jdk)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$build = Join-Path $env:TEMP ('escoria-packaged-routine-' + [guid]::NewGuid())
New-Item -ItemType Directory -Force $build | Out-Null
function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed with exit code $LASTEXITCODE" }
}
$bin = Join-Path $Jdk 'bin'
Run (Join-Path $bin 'javac.exe') @('-encoding','UTF-8','-d',"$build\classes","$root\src\proof\Proof.java")
New-Item -ItemType Directory -Force "$build\input" | Out-Null
Run (Join-Path $bin 'jar.exe') @('--create','--file',"$build\input\proof.jar",'-C',"$build\classes",'.')

Run (Join-Path $bin 'jlink.exe') @('--add-modules','java.base,java.compiler,jdk.compiler,jdk.zipfs','--output',"$build\runtime")
Run (Join-Path $bin 'jpackage.exe') @('--type','app-image','--name','RoutineProof','--input',"$build\input",'--main-jar','proof.jar','--main-class','proof.Proof','--runtime-image',"$build\runtime",'--dest',"$build\dist",'--win-console')
# Start the packaged Windows launcher with no developer JDK on PATH or JAVA_HOME.
$oldPath = $env:PATH; $oldJavaHome = $env:JAVA_HOME; $oldJavaOptions = $env:JAVA_TOOL_OPTIONS; $oldJdkOptions = $env:JDK_JAVA_OPTIONS; $oldClassPath = $env:CLASSPATH
try {
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"; Remove-Item Env:JAVA_HOME,Env:JAVA_TOOL_OPTIONS,Env:JDK_JAVA_OPTIONS,Env:CLASSPATH -ErrorAction SilentlyContinue
    Run "$build\dist\RoutineProof\RoutineProof.exe" @("$build\owner")
} finally {
    $env:PATH = $oldPath; $env:JAVA_HOME = $oldJavaHome; $env:JAVA_TOOL_OPTIONS = $oldJavaOptions; $env:JDK_JAVA_OPTIONS = $oldJdkOptions; $env:CLASSPATH = $oldClassPath
}
Write-Host "Artifacts: $build"
