param(
    [Parameter(Mandatory)][string]$Jdk,
    [Parameter(Mandatory)][string]$Output
)
$ErrorActionPreference = 'Stop'
$outputDir = New-Item -ItemType Directory -Path $Output
$extract = Join-Path $outputDir.FullName 'jdk-template'
& (Join-Path $Jdk 'bin\jimage.exe') extract --dir $extract '--include=glob:**/main.wxs' (Join-Path $Jdk 'lib\modules')
if ($LASTEXITCODE -ne 0) { throw 'Cannot extract the JDK WiX template' }

$templates = @(Get-ChildItem -LiteralPath $extract -Filter 'main.wxs' -File -Recurse)
if ($templates.Count -ne 1) { throw 'Expected one JDK WiX template' }
$template = Get-Content -LiteralPath $templates[0].FullName -Raw
$binary = '<Binary Id="EscoriaOwnerFiles" SourceFile="' +
    [Security.SecurityElement]::Escape((Join-Path $PSScriptRoot 'owner-files.js')) + '"/>'
$actions = @'
    <CustomAction Id="EscoriaBackupOwnerFiles" BinaryKey="EscoriaOwnerFiles"
        JScriptCall="backupOwnerFiles" Execute="immediate" Return="check"/>
    <CustomAction Id="EscoriaRestoreOwnerFiles" BinaryKey="EscoriaOwnerFiles"
        JScriptCall="restoreOwnerFiles" Execute="deferred" Return="check"/>
'@
$finishLaunch = @'
    <Property Id="WIXUI_EXITDIALOGOPTIONALCHECKBOXTEXT" Value="Launch escorIA"/>
    <Property Id="WIXUI_EXITDIALOGOPTIONALCHECKBOX" Value="1"/>
    <CustomAction Id="EscoriaLaunchOnFinish" Directory="INSTALLDIR"
        ExeCommand="&quot;[INSTALLDIR]escorIA.exe&quot;" Execute="immediate" Return="asyncNoWait"/>
    <UI>
      <Publish Dialog="ExitDialog" Control="Finish" Event="DoAction"
          Value="EscoriaLaunchOnFinish" Order="1">
        WIXUI_EXITDIALOGOPTIONALCHECKBOX = 1 AND NOT Installed
      </Publish>
    </UI>
'@
$sequence = @'
      <Custom Action="EscoriaBackupOwnerFiles" Before="RemoveExistingProducts">
        NOT Installed AND (JP_UPGRADABLE_FOUND OR JP_DOWNGRADABLE_FOUND)
      </Custom>
      <Custom Action="EscoriaRestoreOwnerFiles" Before="InstallFinalize">
        NOT Installed AND (JP_UPGRADABLE_FOUND OR JP_DOWNGRADABLE_FOUND)
      </Custom>
'@
$anchor = '    <InstallExecuteSequence>'
if (($template.Split([string[]]@($anchor), [StringSplitOptions]::None)).Length -ne 2 -or
    $template -notmatch '<RemoveExistingProducts\b') {
    throw 'The JDK WiX template no longer has the expected upgrade sequence'
}
$template = $template.Replace($anchor, "$binary$([Environment]::NewLine)$actions$([Environment]::NewLine)$finishLaunch$([Environment]::NewLine)$anchor$([Environment]::NewLine)$sequence")
[IO.File]::WriteAllText((Join-Path $outputDir.FullName 'main.wxs'), $template)
