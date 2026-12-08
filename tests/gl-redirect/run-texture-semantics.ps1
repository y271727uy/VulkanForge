param(
    [string]$GradleUserHome='D:\document\dev\gradle\.gradle',
    [string]$Javac='D:\java\jdk17\bin\javac.exe',
    [string]$Java='D:\java\jdk17\bin\java.exe'
)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$cache=Join-Path $GradleUserHome 'caches/modules-2/files-2.1'
$dependencies=@()
foreach($artifact in @('lwjgl','lwjgl-opengl','lwjgl-vulkan')) {
    $found=@(Get-ChildItem (Join-Path $cache "org.lwjgl/$artifact/3.3.1") -Recurse -File | Where-Object Name -eq "$artifact-3.3.1.jar")
    if($found.Count -ne 1){throw "Expected one cached $artifact 3.3.1 runtime jar; no download attempted"}
    $dependencies+=$found[0].FullName
}
foreach($coordinate in @(@('org.lwjgl/lwjgl/3.3.1','lwjgl-3.3.1-natives-windows.jar'),@('it.unimi.dsi/fastutil/8.5.9','fastutil-8.5.9.jar'))) {
    $found=@(Get-ChildItem (Join-Path $cache $coordinate[0]) -Recurse -File | Where-Object Name -eq $coordinate[1])
    if($found.Count -ne 1){throw "Expected one cached $($coordinate[1]); no download attempted"}
    $dependencies+=$found[0].FullName
}
$output=Join-Path $repo ('build/texture-runtime-tests/classes-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $output -Force | Out-Null
$sources=@(Get-ChildItem (Join-Path $PSScriptRoot 'texture-stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$sources+=@('src/main/java/net/vulkanmod/integration/opengl/GlFramebufferPlan.java','src/main/java/net/vulkanmod/integration/opengl/GlClearPlan.java','src/main/java/net/vulkanmod/integration/opengl/GlBlitPlan.java','src/main/java/net/vulkanmod/gl/VkGlTexture.java','src/main/java/net/vulkanmod/gl/GlTextureObjectState.java',
    'src/main/java/net/vulkanmod/gl/GlSamplerObjects.java','src/main/java/net/vulkanmod/integration/opengl/GlSamplerParameters.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java','src/main/java/net/vulkanmod/integration/opengl/GlVertexAttributeConstants.java','src/main/java/net/vulkanmod/integration/opengl/GlSmallState.java','src/main/java/net/vulkanmod/integration/opengl/GlCompatErrors.java','src/main/java/net/vulkanmod/integration/opengl/GlDrawStateVersion.java',
    'src/main/java/net/vulkanmod/vulkan/texture/GlCompressedFormats.java','tests/gl-redirect/TextureRuntimeSemanticRegressionTest.java',
    'tests/gl-redirect/TextureObjectSemanticRegressionTest.java') | ForEach-Object {Join-Path $repo $_}
$classpath=$dependencies -join [IO.Path]::PathSeparator
& $Javac --release 17 -encoding UTF-8 -cp $classpath -d $output @sources
if($LASTEXITCODE -ne 0){throw 'Real texture runtime regression compilation failed'}
foreach($test in @('TextureObjectSemanticRegressionTest','TextureRuntimeSemanticRegressionTest')) {
    & $Java -ea -Xverify:all -cp ($output+[IO.Path]::PathSeparator+$classpath) "test.glredirect.$test"
    if($LASTEXITCODE -ne 0){throw "$test failed"}
}
Write-Host "PASS real texture semantics; classes=$output"
