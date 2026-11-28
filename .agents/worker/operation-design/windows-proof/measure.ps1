param([string]$Root)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $Root
$env:PATH = (Join-Path $Root 'native-speech/win32-x86-64') + ';' + $env:PATH
foreach ($case in 'ocr','speech','encoder1','encoder2','generator') {
    $argsList = @('--enable-native-access=ALL-UNNAMED','-Dai.djl.offline=true','-Dfile.encoding=UTF-8','-cp','.;lib/*')
    if ($case -eq 'generator') {$argsList += 'GeneratorProof'}
    elseif ($case.StartsWith('encoder')) {$argsList += @('EncoderProof',$case.Substring(7))}
    else {$argsList += @('RecognitionProof',$case)}
    $timer=[Diagnostics.Stopwatch]::StartNew()
    $proc=Start-Process -FilePath (Join-Path $Root 'linked/bin/java.exe') -ArgumentList $argsList -WindowStyle Hidden -PassThru -RedirectStandardOutput "$case.out" -RedirectStandardError "$case.err"
    $ws=0L;$priv=0L;$childWs=0L;$childPriv=0L;$cpu=0.0
    while (-not $proc.HasExited -and $timer.Elapsed.TotalSeconds -lt 150) {
        $proc.Refresh()
        $ws=[math]::Max($ws,$proc.PeakWorkingSet64);$priv=[math]::Max($priv,$proc.PrivateMemorySize64)
        $cpu=[math]::Max($cpu,$proc.TotalProcessorTime.TotalSeconds)
        if($case -eq 'generator' -and (Test-Path child.pid)){
            $server=Get-Process -Id ([int](Get-Content child.pid)) -ErrorAction SilentlyContinue
            if($server -and $server.Path -eq (Join-Path $Root 'llama\llama-server.exe')){
                $childWs=[math]::Max($childWs,$server.PeakWorkingSet64);$childPriv=[math]::Max($childPriv,$server.PrivateMemorySize64)
            }
        }
        Start-Sleep -Milliseconds 125
    }
    if(-not $proc.HasExited){throw "measurement deadline $case"}
    "$case exit=$($proc.ExitCode) elapsed_ms=$($timer.ElapsedMilliseconds) javaPeakWS=$ws sampledPrivate=$priv sampledJavaCPU_s=$cpu childPeakWS=$childWs childSampledPrivate=$childPriv"
    if($proc.ExitCode -ne 0){Get-Content "$case.err" -Tail 8;exit 1}
}