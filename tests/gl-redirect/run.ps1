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
$script = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js'
$mapping = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json'
$profiles = Join-Path $repo 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_profiles.json'
$exclusions = Join-Path $repo 'GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_exclusions.json'
# Launcher-independent service core only; the ModLauncher/FML-facing classes are compiled by Gradle.
$serviceCore = @('MiniJson', 'GlRedirectRules', 'GlCallRewriter', 'GlCandidateScanner', 'GlSourceCoverage') | ForEach-Object {
    Join-Path $repo "GLRedirectService/src/service/java/net/vulkanmod/glredirect/$_.java"
}
foreach ($required in (@($production, $launchState, $script, $mapping, $profiles, $exclusions) + $serviceCore)) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing production input: $required" }
}
$output = Join-Path $repo 'build/gl-redirect-tests'
$classes = Join-Path $output ('classes-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$fixtures = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$tests = @('GlRedirectRegressionTest.java', 'DispatchRegressionTest.java', 'ServiceRegressionTest.java') | ForEach-Object { Join-Path $PSScriptRoot $_ }
$compileClasspath = $dependencies -join [IO.Path]::PathSeparator
Write-Host 'Compiling isolated tests and REAL GlCallsiteDispatch with cached ASM 9.8 / Nashorn 15.4...'
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $compileClasspath '-d' $classes @fixtures $production $launchState @serviceCore @tests
if ($LASTEXITCODE -ne 0) { throw "GL redirect regression compilation failed ($LASTEXITCODE)" }
$runtimeClasspath = (@($classes) + $dependencies) -join [IO.Path]::PathSeparator
Write-Host 'Executing real production JavaScript under the Forge-equivalent ClassFilter...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'test.glredirect.GlRedirectRegressionTest' $script $mapping $coremodSources $profiles
$jsExit = $LASTEXITCODE
Write-Host 'Executing real dispatch snapshot-delta regressions without Forge, native GL or a game...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'net.vulkanmod.integration.opengl.DispatchRegressionTest'
$dispatchExit = $LASTEXITCODE
Write-Host 'Executing ModLauncher service core regressions (rules, all-or-nothing rewriter, scanner)...'
& $Java '-ea' '-Xverify:all' '-cp' $runtimeClasspath 'net.vulkanmod.glredirect.ServiceRegressionTest' $mapping $exclusions
$serviceExit = $LASTEXITCODE
Write-Host "Isolated classes retained at $classes"
if ($jsExit -ne 0 -or $dispatchExit -ne 0 -or $serviceExit -ne 0) { throw "Regression failure: real JS/JVM=$jsExit, real dispatch=$dispatchExit, service=$serviceExit" }
Write-Host 'PASS all GL redirect regressions'
