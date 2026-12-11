param(
    [string]$GradleUserHome='D:\document\dev\gradle\.gradle',
    [string]$Javac='D:\java\jdk17\bin\javac.exe',
    [string]$Java='D:\java\jdk17\bin\java.exe'
)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$cache=Join-Path $GradleUserHome 'caches/modules-2/files-2.1/org.lwjgl'
$dependencies=@()
foreach($artifact in @('lwjgl','lwjgl-shaderc')) {
    $directory=Join-Path $cache "$artifact/3.3.1"
    foreach($filename in @("$artifact-3.3.1.jar","$artifact-3.3.1-natives-windows.jar")) {
        $found=@(Get-ChildItem $directory -Recurse -File | Where-Object Name -eq $filename)
        if($found.Count -ne 1){throw "Missing cached dependency $filename; no download attempted"}
        $dependencies+=$found[0].FullName
    }
}
$output=Join-Path $repo ('tests/gl-program/output/classes-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $output -Force | Out-Null
$sources=@(Get-ChildItem (Join-Path $repo 'src/main/java/net/vulkanmod/integration/opengl/shader') -File -Filter '*.java' | ForEach-Object FullName)
$sources+=Join-Path $repo 'src/main/java/net/vulkanmod/gl/GlObjectNames.java'
$sources+=Join-Path $repo 'src/main/java/net/vulkanmod/gl/GlBufferLimits.java'
$sources+=Join-Path $PSScriptRoot 'GlProgramNativeTest.java'
$sources+=Join-Path $PSScriptRoot 'FlywheelShaderTest.java'
$classpath=$dependencies -join [IO.Path]::PathSeparator
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $classpath '-d' $output @sources
if($LASTEXITCODE -ne 0){throw 'Native shader regression compilation failed'}
& $Java '-ea' '-cp' ($output+[IO.Path]::PathSeparator+$classpath) 'test.glprogram.GlProgramNativeTest' (Join-Path $repo 'libs/ldlib-forge-1.20.1-1.0.52.a.jar')
if($LASTEXITCODE -ne 0){throw 'Native shader regression execution failed'}
& $Java '-ea' '-cp' ($output+[IO.Path]::PathSeparator+$classpath) 'test.glprogram.FlywheelShaderTest' (Join-Path $repo 'libs/flywheel-forge-1.20.1-1.0.6.jar') (Join-Path $repo 'libs/create-1.20.1-6.0.8.jar')
if($LASTEXITCODE -ne 0){throw 'Flywheel shader regression failed'}
Write-Host "PASS native shader regression; classes=$output"
