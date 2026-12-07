param(
    [string]$Javac = 'D:\java\jdk17\bin\javac.exe',
    [string]$Java = 'D:\java\jdk17\bin\java.exe',
    [string]$GradleUserHome = 'D:\document\dev\gradle\.gradle'
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$cache = Join-Path $GradleUserHome 'caches/modules-2/files-2.1/org.lwjgl'
$dependencies = @()
# Cached jars only; never resolve dependencies, launch a game, or create a GL context.
foreach ($entry in @(
    @('lwjgl-opengl', 'lwjgl-opengl-3.3.1.jar'),
    @('lwjgl', 'lwjgl-3.3.1.jar'),
    @('lwjgl', 'lwjgl-3.3.1-natives-windows.jar')
)) {
    $coordinate = Join-Path $cache ($entry[0] + '/3.3.1')
    $matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File | Where-Object Name -eq $entry[1])
    if ($matches.Count -ne 1) { throw "Expected one cached $($entry[1]); no downloads attempted." }
    $dependencies += $matches[0].FullName
}
$classes = Join-Path $repo ('build/gl-sync-tests/classes-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$sources += @(
    'src/main/java/net/vulkanmod/integration/opengl/GlSyncObjects.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlCompatErrors.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlNativeKind.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlNativeCall.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlNativeSignature.java',
    'tests/gl-sync/NativeAbiRegressionTest.java',
    'tests/gl-sync/SyncSemanticRegressionTest.java'
) | ForEach-Object { Join-Path $repo $_ }
$classpath = $dependencies -join [IO.Path]::PathSeparator
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $classpath '-d' $classes @sources
if ($LASTEXITCODE -ne 0) { throw "Sync semantic compilation failed ($LASTEXITCODE)" }
& $Java '-ea' '-Xverify:all' '-cp' ($classes + [IO.Path]::PathSeparator + $classpath) 'test.glsync.SyncSemanticRegressionTest'
if ($LASTEXITCODE -ne 0) { throw "Sync semantic regression failed ($LASTEXITCODE)" }
Write-Host "Isolated sync classes retained at $classes"

& $Java '-ea' '-Xverify:all' '-cp' ($classes + [IO.Path]::PathSeparator + $classpath) 'net.vulkanmod.integration.opengl.NativeAbiRegressionTest'
if ($LASTEXITCODE -ne 0) { throw "Native sync ABI regression failed ($LASTEXITCODE)" }
