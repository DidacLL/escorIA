param([Parameter(Mandatory)][string]$EvidenceDir)

$ErrorActionPreference = 'Stop'

function Median([double[]]$Values) {
    $sorted = @($Values | Sort-Object)
    $middle = [int][math]::Floor($sorted.Count / 2)
    if ($sorted.Count % 2) { return $sorted[$middle] }
    return ($sorted[$middle - 1] + $sorted[$middle]) / 2
}

function MiB([double]$Bytes) {
    return [math]::Round($Bytes / 1MB, 2)
}

function Summarize($Rows, $Heap) {
    $first = $Rows[0]
    $last = $Rows[-1]
    $duration = [long]$last.ElapsedMs - [long]$first.ElapsedMs
    if ($duration -le 0) { throw "Missing sample interval for $($first.Phase)/$($first.Role)" }
    $cpuMs = ([long]$last.CpuTicks - [long]$first.CpuTicks) / [TimeSpan]::TicksPerMillisecond
    $within = @($Heap | Where-Object {
        [long]$_.UnixMs -ge [long]$first.UnixMs -and [long]$_.UnixMs -le [long]$last.UnixMs
    })
    if ($first.Role -ne 'core+dashboard' -and $within.Count -eq 0) {
        throw "Missing heap samples for $($first.Phase)/$($first.Role)"
    }
    [pscustomobject]@{
        Trial = $first.Trial
        Phase = $first.Phase
        Role = $first.Role
        OsSamples = $Rows.Count
        DurationMs = $duration
        CpuMs = [math]::Round($cpuMs, 2)
        CpuPctOneLogicalProcessor = [math]::Round(100 * $cpuMs / $duration, 2)
        WorkingSetMedianMiB = MiB (Median $Rows.WorkingSetBytes)
        WorkingSetMaxSampleMiB = MiB (($Rows.WorkingSetBytes | Measure-Object -Maximum).Maximum)
        LifetimePeakWorkingSetAtEndMiB = if ($first.Role -ne 'core+dashboard') { MiB $last.PeakWorkingSetBytes }
        PrivateMedianMiB = MiB (Median $Rows.PrivateBytes)
        PrivateMaxSampleMiB = MiB (($Rows.PrivateBytes | Measure-Object -Maximum).Maximum)
        HeapSamples = $within.Count
        HeapUsedMedianMiB = if ($within.Count) { MiB (Median $within.HeapUsedBytes) }
        HeapUsedMaxSampleMiB = if ($within.Count) { MiB (($within.HeapUsedBytes | Measure-Object -Maximum).Maximum) }
        HeapCommittedMaxSampleMiB = if ($within.Count) { MiB (($within.HeapCommittedBytes | Measure-Object -Maximum).Maximum) }
        HeapMaxMiB = if ($within.Count) { MiB $within[0].HeapMaxBytes }
        NonHeapUsedMaxSampleMiB = if ($within.Count) { MiB (($within.NonHeapUsedBytes | Measure-Object -Maximum).Maximum) }
    }
}

foreach ($trialDir in Get-ChildItem -LiteralPath $EvidenceDir -Directory -Filter 'trial-*' | Sort-Object Name) {
    $osRows = @(Import-Csv -LiteralPath (Join-Path $trialDir.FullName 'process.csv'))
    $heapByRole = @{}
    foreach ($role in 'core', 'dashboard', 'compiler') {
        $heapByRole[$role] = @(Import-Csv -LiteralPath (Join-Path $trialDir.FullName "$role-heap.csv"))
    }
    foreach ($phase in $osRows | Group-Object Phase) {
        foreach ($role in $phase.Group | Group-Object Role) {
            Summarize @($role.Group) $heapByRole[$role.Name]
        }
        $roles = @($phase.Group.Role | Sort-Object -Unique)
        if ($roles.Count -eq 2 -and $roles -contains 'core' -and $roles -contains 'dashboard') {
            $combined = @(foreach ($time in $phase.Group | Group-Object ElapsedMs) {
                if ($time.Count -ne 2) { throw "Unpaired dashboard and core sample at $($time.Name)" }
                $sameTick = $time.Group
                [pscustomobject]@{
                    Trial = $sameTick[0].Trial
                    Phase = $phase.Name
                    Role = 'core+dashboard'
                    ElapsedMs = $sameTick[0].ElapsedMs
                    UnixMs = $sameTick[0].UnixMs
                    WorkingSetBytes = ([long]$sameTick[0].WorkingSetBytes + [long]$sameTick[1].WorkingSetBytes)
                    PrivateBytes = ([long]$sameTick[0].PrivateBytes + [long]$sameTick[1].PrivateBytes)
                    CpuTicks = ([long]$sameTick[0].CpuTicks + [long]$sameTick[1].CpuTicks)
                }
            })
            Summarize @($combined | Sort-Object { [long]$_.ElapsedMs }) @()
        }
    }
}
