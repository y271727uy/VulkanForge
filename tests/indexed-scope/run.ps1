param([string]$Javac='D:\java\jdk17\bin\javac.exe',[string]$Java='D:\java\jdk17\bin\java.exe',[string]$GradleUserHome='D:\document\dev\gradle\.gradle')
$ErrorActionPreference='Stop'
$repo=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$dependencies=@()
foreach($entry in @(@('lwjgl-opengl','lwjgl-opengl-3.3.1.jar'),@('lwjgl','lwjgl-3.3.1.jar'),@('lwjgl','lwjgl-3.3.1-natives-windows.jar'))) {
    $found=@(Get-ChildItem -LiteralPath (Join-Path $GradleUserHome ('caches/modules-2/files-2.1/org.lwjgl/'+$entry[0]+'/3.3.1')) -Recurse -File | Where-Object Name -eq $entry[1])
    if($found.Count -ne 1){throw "One cached $($entry[1]) required; no downloads attempted."}
    $dependencies+=$found[0].FullName
}
$classpath=$dependencies -join [IO.Path]::PathSeparator
$classes=Join-Path $repo ('build/indexed-scope-tests/classes-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $classes | Out-Null
Write-Host "Fresh indexed scope classes: $classes"
$inputs=@(Get-ChildItem (Join-Path $PSScriptRoot 'stubs') -Recurse -Filter '*.java' | ForEach-Object FullName)
$inputs+=@('src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java','src/main/java/net/vulkanmod/integration/opengl/GlVertexAttributeConstants.java','src/main/java/net/vulkanmod/integration/opengl/GlSmallState.java','src/main/java/net/vulkanmod/integration/opengl/GlCompatErrors.java','src/main/java/net/vulkanmod/integration/opengl/GlDrawStateVersion.java','src/main/java/net/vulkanmod/integration/opengl/GlSamplerParameters.java','src/main/java/net/vulkanmod/gl/GlSamplerObjects.java','src/main/java/net/vulkanmod/vulkan/DrawState.java','src/main/java/net/vulkanmod/integration/render/RenderStateSnapshot.java','tests/indexed-scope/IndexedScopeRegressionTest.java') | ForEach-Object {Join-Path $repo $_}
& $Javac --release 17 -encoding UTF-8 -cp $classpath -d $classes @inputs
if($LASTEXITCODE -ne 0){throw "Indexed scope compilation failed ($LASTEXITCODE)"}
& $Java -ea -Xverify:all -cp ($classes+';'+$classpath) test.indexedscope.IndexedScopeRegressionTest
if($LASTEXITCODE -ne 0){throw "Indexed scope regression failed ($LASTEXITCODE)"}
