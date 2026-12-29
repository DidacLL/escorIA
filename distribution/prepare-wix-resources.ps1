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
$anchor = '    <InstallExecuteSequence>'
if (($template.Split([string[]]@($anchor), [StringSplitOptions]::None)).Length -ne 2) {
    throw 'The JDK WiX template no longer has the expected InstallExecuteSequence anchor'
}
$template = $template.Replace($anchor, "$finishLaunch$([Environment]::NewLine)$anchor")
[IO.File]::WriteAllText((Join-Path $outputDir.FullName 'main.wxs'), $template)
