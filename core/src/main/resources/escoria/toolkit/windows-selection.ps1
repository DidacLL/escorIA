$ErrorActionPreference = 'Stop'
$WarningPreference = 'SilentlyContinue'
$ProgressPreference = 'SilentlyContinue'
$InformationPreference = 'SilentlyContinue'
$VerbosePreference = 'SilentlyContinue'

Add-Type -MemberDefinition @'
[DllImport("user32.dll")] public static extern IntPtr SetProcessDpiAwarenessContext(IntPtr dpiContext);
[DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
[DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
'@ -Name Dpi -Namespace Escoria -ErrorAction SilentlyContinue

try {
    if ([Escoria.Dpi]::SetProcessDpiAwarenessContext([IntPtr](-4)) -eq [IntPtr]::Zero) {
        [void][Escoria.Dpi]::SetProcessDPIAware()
    }
} catch {
    try { [void][Escoria.Dpi]::SetProcessDPIAware() } catch {}
}

Add-Type -AssemblyName WindowsBase, UIAutomationTypes, UIAutomationClient
[Console]::InputEncoding = [System.Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$rawWalker = [Windows.Automation.TreeWalker]::RawViewWalker
$controlWalker = [Windows.Automation.TreeWalker]::ControlViewWalker
$textPatternId = [Windows.Automation.TextPattern]::Pattern

function Encode-Text([string]$value) {
    return [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($value))
}

function Write-Reply([string]$line) {
    [Console]::Out.WriteLine($line)
    [Console]::Out.Flush()
}

function Get-ElementSelection($element, [bool]$requirePoint, $point) {
    if ($null -eq $element) { return $null }
    if ($element.Current.IsPassword) { return [pscustomobject]@{ IsPassword = $true; Text = $null } }
    $pattern = $null
    if (-not $element.TryGetCurrentPattern($textPatternId, [ref]$pattern)) { return $null }
    foreach ($range in $pattern.GetSelection()) {
        if ($requirePoint) {
            $matched = $false
            foreach ($rectangle in $range.GetBoundingRectangles()) {
                if ($rectangle.IsEmpty -or $rectangle.Width -le 0 -or $rectangle.Height -le 0) { continue }
                if ($rectangle.Contains($point)) {
                    $matched = $true
                    break
                }
            }
            if (-not $matched) { continue }
        }
        $selection = $range.GetText(-1)
        if (-not [string]::IsNullOrWhiteSpace($selection)) {
            return [pscustomobject]@{ IsPassword = $false; Text = $selection }
        }
    }
    return $null
}

function Find-SelectionUpwards($element, [bool]$requirePoint, $point) {
    for ($depth = 0; $null -ne $element -and $depth -lt 24; $depth++) {
        $result = Get-ElementSelection $element $requirePoint $point
        if ($null -ne $result) { return $result }
        $element = $rawWalker.GetParent($element)
    }
    return $null
}

function Invoke-Point([double]$px, [double]$py) {
    $point = [Windows.Point]::new($px, $py)
    $element = [Windows.Automation.AutomationElement]::FromPoint($point)
    $result = Find-SelectionUpwards $element $true $point
    if ($null -ne $result -and $result.IsPassword) { return 'PWD' }
    if ($null -ne $result) { return 'OK ' + (Encode-Text $result.Text) }
    return 'OK'
}

function Invoke-Focus([long]$hwnd, [long]$hwndFocus, [int]$isForeground) {
    if ($isForeground -eq 1 -and $hwnd -ne 0 -and [Escoria.Dpi]::GetForegroundWindow() -eq [IntPtr]$hwnd) {
        try {
            $root = [Windows.Automation.AutomationElement]::FromHandle([IntPtr]$hwnd)
            if ($null -ne $root) {
                $targetPid = $root.Current.ProcessId
                $focused = [Windows.Automation.AutomationElement]::FocusedElement
                if ($null -ne $focused -and $focused.Current.ProcessId -eq $targetPid) {
                    $result = Find-SelectionUpwards $focused $false $null
                    if ([Escoria.Dpi]::GetForegroundWindow() -eq [IntPtr]$hwnd) {
                        if ($null -ne $result -and $result.IsPassword) { return 'PWD' }
                        if ($null -ne $result) { return 'OK ' + (Encode-Text $result.Text) }
                    }
                }
            }
        } catch [Windows.Automation.ElementNotAvailableException] {
        } catch [System.InvalidOperationException] {
        } catch [System.Runtime.InteropServices.COMException] {
        }
    }
    if ($hwndFocus -ne 0) {
        $focused = [Windows.Automation.AutomationElement]::FromHandle([IntPtr]$hwndFocus)
        $result = Find-SelectionUpwards $focused $false $null
        if ($null -ne $result -and $result.IsPassword) { return 'PWD' }
        if ($null -ne $result) { return 'OK ' + (Encode-Text $result.Text) }
    }
    return 'OK'
}

function Invoke-Tree([long]$hwnd) {
    if ($hwnd -eq 0) { return 'OK' }
    $root = [Windows.Automation.AutomationElement]::FromHandle([IntPtr]$hwnd)
    if ($null -eq $root) { return 'OK' }

    $maxNodes = 400
    $maxDepth = 16
    $budgetMs = 900
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $nodes = [System.Collections.Generic.Queue[Windows.Automation.AutomationElement]]::new()
    $depths = [System.Collections.Generic.Queue[int]]::new()
    $nodes.Enqueue($root)
    $depths.Enqueue(0)
    $visited = 0

    while ($nodes.Count -gt 0 -and $visited -lt $maxNodes -and $sw.ElapsedMilliseconds -lt $budgetMs) {
        $el = $nodes.Dequeue()
        $depth = $depths.Dequeue()
        $visited++

        try {
            if ($el.Current.IsPassword) { continue }
            $result = Get-ElementSelection $el $false $null
            if ($null -ne $result -and $result.IsPassword) { continue }
            if ($null -ne $result) { return 'OK ' + (Encode-Text $result.Text) }

            if ($depth -lt $maxDepth) {
                $child = $controlWalker.GetFirstChild($el)
                while ($null -ne $child -and ($visited + $nodes.Count) -lt ($maxNodes * 2) -and $sw.ElapsedMilliseconds -lt $budgetMs) {
                    $nodes.Enqueue($child)
                    $depths.Enqueue($depth + 1)
                    $child = $controlWalker.GetNextSibling($child)
                }
            }
        } catch [Windows.Automation.ElementNotAvailableException] {
            continue
        } catch [System.InvalidOperationException] {
            continue
        } catch [System.Runtime.InteropServices.COMException] {
            continue
        }
    }
    return 'OK'
}

Write-Reply 'READY'

while ($null -ne ($line = [Console]::In.ReadLine())) {
    $trimmed = $line.Trim()
    if ($trimmed.Length -eq 0) { continue }
    if ($trimmed -eq 'EXIT') { break }
    $parts = $trimmed.Split(' ', [StringSplitOptions]::RemoveEmptyEntries)
    try {
        switch ($parts[0]) {
            'PING' {
                Write-Reply 'OK'
            }
            'POINT' {
                Write-Reply (Invoke-Point ([double]$parts[1]) ([double]$parts[2]))
            }
            'FOCUS' {
                Write-Reply (Invoke-Focus ([long]$parts[1]) ([long]$parts[2]) ([int]$parts[3]))
            }
            'TREE' {
                Write-Reply (Invoke-Tree ([long]$parts[1]))
            }
            default {
                Write-Reply ('ERR ' + (Encode-Text "Unknown command: $($parts[0])"))
            }
        }
    } catch [Windows.Automation.ElementNotAvailableException] {
        Write-Reply 'OK'
    } catch [System.InvalidOperationException] {
        Write-Reply 'OK'
    } catch [System.Runtime.InteropServices.COMException] {
        Write-Reply 'OK'
    } catch {
        Write-Reply ('ERR ' + (Encode-Text $_.Exception.Message))
    }
}
