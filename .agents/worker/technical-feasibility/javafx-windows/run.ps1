param(
    [Parameter(Mandatory)][string]$JavaHome,
    [Parameter(Mandatory)][string]$JavaFxLib
)

$ErrorActionPreference = 'Stop'
$jdk = (Resolve-Path -LiteralPath $JavaHome).Path
$fx = (Resolve-Path -LiteralPath $JavaFxLib).Path
$scratch = Join-Path ([System.IO.Path]::GetTempPath()) ("escoria-javafx-" + [Guid]::NewGuid().ToString('N'))
$classes = Join-Path $scratch 'classes'
New-Item -ItemType Directory -Path $classes | Out-Null

& (Join-Path $jdk 'bin\javac.exe') --module-path $fx --add-modules javafx.controls -d $classes (Join-Path $PSScriptRoot 'DesktopProof.java')
if ($LASTEXITCODE -ne 0) {
    throw "javac failed ($LASTEXITCODE)"
}

$processes = foreach ($role in 'reference', 'dashboard') {
    $arguments = @('--module-path', ('"{0}"' -f $fx), '--add-modules', 'javafx.controls', '--enable-native-access=javafx.graphics',
        '-cp', ('"{0}"' -f $classes), 'DesktopProof', $role)
    Start-Process -FilePath (Join-Path $jdk 'bin\javaw.exe') -ArgumentList $arguments -WorkingDirectory $scratch `
        -WindowStyle Normal -PassThru -RedirectStandardOutput (Join-Path $scratch "$role.log") `
        -RedirectStandardError (Join-Path $scratch "$role.err")
}

[pscustomobject]@{ EvidenceDirectory = $scratch; ProcessIds = ($processes.Id -join ', ') }
