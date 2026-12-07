param(
    [string]$ClientDir = 'run/ui-libs-vulkan/client',
    [int]$TimeoutSeconds = 600
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
if (![IO.Path]::IsPathRooted($ClientDir)) { $ClientDir = Join-Path $repo $ClientDir }
$ClientDir = [IO.Path]::GetFullPath($ClientDir)
$evidence = Join-Path $ClientDir 'ui-libs-runtime.json'
$watchRoot = Split-Path -Parent $ClientDir
New-Item -ItemType Directory -Force -Path $watchRoot | Out-Null
$watcher = New-Object System.IO.FileSystemWatcher
$watcher.Path = $watchRoot
$watcher.IncludeSubdirectories = $true
$watcher.NotifyFilter = [IO.NotifyFilters]'FileName,DirectoryName,LastWrite'
$id = 'RealUiLibraries-' + [guid]::NewGuid().ToString('N')
try {
    foreach ($kind in @('Created', 'Changed', 'Renamed')) {
        $null = Register-ObjectEvent -InputObject $watcher -EventName $kind -SourceIdentifier "$id-$kind"
    }
    $watcher.EnableRaisingEvents = $true
    $deadline = [datetime]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([datetime]::UtcNow -lt $deadline) {
        if (Test-Path -LiteralPath $evidence -PathType Leaf) {
            $result = $null
            try { $result = [IO.File]::ReadAllText($evidence) | ConvertFrom-Json } catch { }
            if ($null -ne $result -and $null -ne $result.pass) {
                Write-Output "REAL_UI_LIBRARIES_OBSERVER evidence=$evidence"
                $result | ConvertTo-Json -Depth 16
                if ($result.pass -eq $true) { exit 0 }
                exit 1
            }
        }
        $remaining = [int][math]::Ceiling(($deadline - [datetime]::UtcNow).TotalSeconds)
        if ($remaining -le 0) { break }
        $event = Wait-Event -Timeout $remaining
        if ($null -ne $event) { Remove-Event -EventIdentifier $event.EventIdentifier }
    }
    throw "Timed out waiting for real LDLib/SDM UI evidence: $evidence; inspect launch/mod loading logs."
} finally {
    foreach ($kind in @('Created', 'Changed', 'Renamed')) {
        Unregister-Event -SourceIdentifier "$id-$kind" -ErrorAction SilentlyContinue
    }
    $watcher.Dispose()
}
