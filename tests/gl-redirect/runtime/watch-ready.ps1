param(
    [string]$Evidence = 'run/coremod-active-probe/client/coremod-live-probe.json',
    [int]$TimeoutSeconds = 300
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
if (![IO.Path]::IsPathRooted($Evidence)) { $Evidence = Join-Path $repo $Evidence }
$watchRoot = Join-Path $repo 'run/coremod-active-probe'
New-Item -ItemType Directory -Force -Path $watchRoot | Out-Null
$watcher = New-Object System.IO.FileSystemWatcher
$watcher.Path = $watchRoot
$watcher.IncludeSubdirectories = $true
$watcher.NotifyFilter = [IO.NotifyFilters]'FileName,DirectoryName,LastWrite'
$id = 'CoremodLiveProbe-' + [guid]::NewGuid().ToString('N')
$events = @()
try {
    foreach ($kind in @('Created', 'Changed', 'Renamed')) {
        $events += Register-ObjectEvent -InputObject $watcher -EventName $kind -SourceIdentifier "$id-$kind"
    }
    $watcher.EnableRaisingEvents = $true
    $deadline = [datetime]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([datetime]::UtcNow -lt $deadline) {
        if (Test-Path -LiteralPath $Evidence -PathType Leaf) {
            $result = $null
            try { $result = [IO.File]::ReadAllText($Evidence) | ConvertFrom-Json } catch { }
            if ($null -ne $result -and $null -ne $result.pass) {
                Write-Output "COREMOD_LIVE_OBSERVER evidence=$Evidence"
                $result | ConvertTo-Json -Depth 12
                if ($result.pass -eq $true) { exit 0 }
                exit 1
            }
        }
        $remaining = [int][math]::Ceiling(($deadline - [datetime]::UtcNow).TotalSeconds)
        if ($remaining -le 0) { break }
        # File-system notifications wake this process; no sleep/poll loop against the client job.
        $event = Wait-Event -Timeout $remaining
        if ($null -ne $event) { Remove-Event -EventIdentifier $event.EventIdentifier }
    }
    throw "Timed out waiting for runtime evidence: $Evidence; inspect the managed launch output."
} finally {
    foreach ($kind in @('Created', 'Changed', 'Renamed')) {
        Unregister-Event -SourceIdentifier "$id-$kind" -ErrorAction SilentlyContinue
    }
    $watcher.Dispose()
}
