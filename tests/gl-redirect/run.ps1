param(
    [string]$Javac = 'javac',
    [string]$Java = 'java',
    [string]$GradleUserHome = 'D:\document\dev\gradle\.gradle'
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
# Offline discovery only: never invoke Gradle or a package manager to resolve a missing jar.
$cache = Join-Path $GradleUserHome 'caches/modules-2/files-2.1'
$dependencies = @()
foreach ($artifact in @('asm', 'asm-tree', 'asm-commons', 'asm-util', 'asm-analysis')) {
    $coordinate = Join-Path $cache "org.ow2.asm/$artifact/9.8"
    $matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File -ErrorAction Stop | Where-Object Name -eq "$artifact-9.8.jar")
    if ($matches.Count -ne 1) { throw "Expected exactly one cached $artifact 9.8 runtime jar; found $($matches.Count). No downloads attempted." }
    $dependencies += $matches[0].FullName
}
$coordinate = Join-Path $cache 'org.lwjgl/lwjgl-opengl/3.3.1'
$matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File -ErrorAction Stop | Where-Object Name -eq 'lwjgl-opengl-3.3.1.jar')
if ($matches.Count -ne 1) { throw "Expected exactly one cached lwjgl-opengl 3.3.1 jar; found $($matches.Count). No downloads attempted." }
# Read as data only (capability honesty guard); never put on the classpath, the GL stubs stand in for it.
$lwjglOpengl = $matches[0].FullName
$coordinate = Join-Path $cache 'org.openjdk.nashorn/nashorn-core/15.4'
$matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File -ErrorAction Stop | Where-Object Name -eq 'nashorn-core-15.4.jar')
if ($matches.Count -ne 1) { throw "Expected exactly one cached Nashorn 15.4 runtime jar; found $($matches.Count). No downloads attempted." }
$dependencies += $matches[0].FullName
# coremods 5.2.4 is deliberately NOT on the runtime classpath: ASMAPI is the isolated test stub.
$coremods = Join-Path $cache 'net.minecraftforge/coremods/5.2.4'
$matches = @(Get-ChildItem -LiteralPath $coremods -Recurse -File -ErrorAction Stop | Where-Object Name -eq 'coremods-5.2.4-sources.jar')
if ($matches.Count -ne 1) { throw 'Forge 5.2.4 source jar is required to verify the ClassFilter contract offline.' }
$coremodSources = $matches[0].FullName
$production = Join-Path $repo 'GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java'
$launchState = Join-Path $repo 'GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlRedirectLaunchState.java'
$capabilities = Join-Path $repo 'GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCompatCapabilities.java'
$script = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js'
$mapping = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json'
$profiles = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_profiles.json'
$exclusions = Join-Path $repo 'GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_exclusions.json'
# Launcher-independent service core only; the ModLauncher/FML-facing classes are compiled by Gradle.
$serviceCore = @('MiniJson', 'GlRedirectRules', 'GlCallRewriter', 'GlCandidateScanner', 'GlSourceCoverage') | ForEach-Object {
    Join-Path $repo "GLRedirectService/src/service/java/net/vulkanmod/glredirect/$_.java"
}
foreach ($required in (@($production, $launchState, $capabilities, $script, $mapping, $profiles, $exclusions) + $serviceCore)) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing production input: $required" }
}
$output = Join-Path $repo 'build/gl-redirect-tests'
$classes = Join-Path $output ('classes-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$fixtures = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$tests = @('GlRedirectRegressionTest.java', 'DispatchRegressionTest.java', 'ServiceRegressionTest.java') | ForEach-Object { Join-Path $PSScriptRoot $_ }
$compileClasspath = $dependencies -join [IO.Path]::PathSeparator
Write-Host 'Compiling isolated tests and REAL GlCallsiteDispatch with cached ASM 9.8 / Nashorn 15.4...'
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $compileClasspath '-d' $classes @fixtures $production $launchState $capabilities @serviceCore @tests
if ($LASTEXITCODE -ne 0) { throw "GL redirect regression compilation failed ($LASTEXITCODE)" }
$runtimeClasspath = (@($classes) + $dependencies) -join [IO.Path]::PathSeparator
Write-Host 'Executing real production JavaScript under the Forge-equivalent ClassFilter...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'test.glredirect.GlRedirectRegressionTest' $script $mapping $coremodSources $profiles
$jsExit = $LASTEXITCODE
Write-Host 'Executing real dispatch snapshot-delta regressions without Forge, native GL or a game...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'net.vulkanmod.integration.opengl.DispatchRegressionTest'
$dispatchExit = $LASTEXITCODE
Write-Host 'Executing ModLauncher service core regressions (rules, all-or-nothing rewriter, scanner)...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'net.vulkanmod.glredirect.ServiceRegressionTest' $mapping $exclusions $lwjglOpengl
$serviceExit = $LASTEXITCODE
Write-Host "Isolated classes retained at $classes"
if ($jsExit -ne 0 -or $dispatchExit -ne 0 -or $serviceExit -ne 0) { throw "Regression failure: real JS/JVM=$jsExit, real dispatch=$dispatchExit, service=$serviceExit" }
# Separate compilation unit: real CPU stores and real UBO.update, never the dispatch service stubs above.
# Only cached LWJGL memory utilities/natives are used; no GL function, context, renderer or game is initialized.
$bufferDependencies = @($lwjglOpengl)
foreach ($filename in @('lwjgl-3.3.1.jar', 'lwjgl-3.3.1-natives-windows.jar')) {
    $coordinate = Join-Path $cache 'org.lwjgl/lwjgl/3.3.1'
    $matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File -ErrorAction Stop | Where-Object Name -eq $filename)
    if ($matches.Count -ne 1) { throw "Expected exactly one cached $filename; found $($matches.Count). No downloads attempted." }
    $bufferDependencies += $matches[0].FullName
}
$coordinate = Join-Path $cache 'org.lwjgl/lwjgl-vulkan/3.3.1'
$matches = @(Get-ChildItem -LiteralPath $coordinate -Recurse -File | Where-Object Name -eq 'lwjgl-vulkan-3.3.1.jar')
if ($matches.Count -ne 1) { throw 'Expected one cached lwjgl-vulkan jar; no downloads attempted.' }
$bufferDependencies += $matches[0].FullName
$bufferClasses = Join-Path $output ('buffer-classes-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $bufferClasses -Force | Out-Null
$bufferSources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'buffer-stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$bufferSources += @('src/main/java/net/vulkanmod/gl/VkGlBuffer.java',
    'src/main/java/net/vulkanmod/gl/GlBufferLimits.java',
    'src/main/java/net/vulkanmod/gl/VkGlVertexArray.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlVertexDraw.java',
    'src/main/java/net/vulkanmod/vulkan/shader/VertexInputLayout.java',
    'tests/gl-redirect/VertexSemanticRegressionTest.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlCompatErrors.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlCompatStrings.java',
    'src/main/java/net/vulkanmod/integration/opengl/GlBufferUniformBlock.java',
    'src/main/java/net/vulkanmod/integration/opengl/shader/GlUniformBlocks.java',
    'tests/gl-redirect/UniformBlockLayoutRegressionTest.java',
    'tests/gl-redirect/BufferSemanticRegressionTest.java') | ForEach-Object { Join-Path $repo $_ }
$bufferClasspath = $bufferDependencies -join [IO.Path]::PathSeparator
Write-Host 'Compiling REAL CPU buffer and UBO upload semantics with cached LWJGL memory utilities...'
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $bufferClasspath '-d' $bufferClasses @bufferSources
if ($LASTEXITCODE -ne 0) { throw "Buffer semantic regression compilation failed ($LASTEXITCODE)" }
& $Java '-ea' '-Xverify:all' '-cp' ($bufferClasses + [IO.Path]::PathSeparator + $bufferClasspath) 'test.glredirect.BufferSemanticRegressionTest'
if ($LASTEXITCODE -ne 0) { throw "Buffer semantic regression execution failed ($LASTEXITCODE)" }
Write-Host "Real buffer classes retained at $bufferClasses"
& $Java '-ea' '-Xverify:all' '-cp' $bufferClasses 'net.vulkanmod.integration.opengl.shader.UniformBlockLayoutRegressionTest'
if ($LASTEXITCODE -ne 0) { throw "Uniform block layout regression failed ($LASTEXITCODE)" }
& $Java '-ea' '-Xverify:all' '-cp' ($bufferClasses + [IO.Path]::PathSeparator + $bufferClasspath) 'test.glredirect.VertexSemanticRegressionTest'
if ($LASTEXITCODE -ne 0) { throw "Vertex semantic regression failed ($LASTEXITCODE)" }
& (Join-Path $repo 'tests/gl-sync/run.ps1') -Javac $Javac -Java $Java -GradleUserHome $GradleUserHome
& (Join-Path $repo 'tests/gl-native-draw/run.ps1') -Javac $Javac -Java $Java -GradleUserHome $GradleUserHome
Write-Host 'PASS all GL redirect, buffer/UBO, vertex and sync semantic regressions'
