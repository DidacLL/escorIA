$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName WindowsBase, UIAutomationTypes, UIAutomationClient

$point = [Windows.Point]::new($px, $py)
try {
    $element = [Windows.Automation.AutomationElement]::FromPoint($point)
    $walker = [Windows.Automation.TreeWalker]::RawViewWalker
    for ($depth = 0; $null -ne $element -and $depth -lt 20; $depth++) {
        if ($element.Current.IsPassword) { return }
        $pattern = $null
        if ($element.TryGetCurrentPattern([Windows.Automation.TextPattern]::Pattern, [ref]$pattern)) {
            foreach ($range in $pattern.GetSelection()) {
                foreach ($rectangle in $range.GetBoundingRectangles()) {
                    if ($rectangle.IsEmpty -or $rectangle.Width -le 0 -or $rectangle.Height -le 0) {
                        continue
                    }
                    if ($rectangle.Contains($point)) {
                        $selection = $range.GetText(2048)
                        if (-not [string]::IsNullOrWhiteSpace($selection)) {
                            [Console]::Write([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($selection)))
                            return
                        }
                    }
                }
            }
            return
        }
        $element = $walker.GetParent($element)
    }
} catch [Windows.Automation.ElementNotAvailableException] {
    # The window or text element disappeared while processing the pointer sample.
}
