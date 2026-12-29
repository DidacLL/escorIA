param([Parameter(Mandatory)][string]$Image)
$ErrorActionPreference = 'Stop'
$Image = (Resolve-Path -LiteralPath $Image).Path
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

# Keep the owner-authored Routine classes ahead of the installed launcher classpath.
foreach ($cfgName in @('escorIA.cfg', 'escorIA-core.cfg')) {
    $cfg = Join-Path $Image "app\$cfgName"
    $content = Get-Content -LiteralPath $cfg -Raw
    if ($content -notmatch '(?m)^app\.classpath=' -or $content -notmatch '(?m)^\[Application\]\r?$') {
        throw "Missing application classpath in $cfgName"
    }
    if ($content -notmatch '(?m)^app\.classpath=\$ROOTDIR/classes\r?$') {
        $content = $content.Replace('[Application]', "[Application]" + [Environment]::NewLine + 'app.classpath=$ROOTDIR/classes')
        [IO.File]::WriteAllText($cfg, $content, $utf8NoBom)
    }
}

foreach ($relative in @('javafx', 'documentation\index.html', 'classes')) {
    if (-not (Test-Path -LiteralPath (Join-Path $Image $relative))) {
        throw "Missing application content: $relative"
    }
}
