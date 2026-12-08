param(
    [string]$Javac = 'javac',
    [string]$Java = 'java'
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$output = Join-Path $repo 'build/gui-render-tests'
$classes = Join-Path $output 'classes'
New-Item -ItemType Directory -Force -Path $classes | Out-Null

# Enumerate fixture inputs only. Production inputs are intentionally explicit: no copied state machine.
$fixtures = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$production = @(
    'GuiBufferSourceAccess.java',
    'GuiRenderBatchState.java',
    'GuiRenderScope.java',
    'GuiItemRenderState.java',
    'GuiEntityRenderState.java',
    'RenderStateSnapshot.java'
) | ForEach-Object { Join-Path $repo "src/main/java/net/vulkanmod/integration/render/$_" }
$inputs = @($fixtures) + @($production) + @(Join-Path $repo 'src/main/java/net/vulkanmod/integration/opengl/GlSmallState.java') + @(Join-Path $PSScriptRoot 'GuiRenderRegressionTest.java')
$compilerArgs = @('--release', '17', '-encoding', 'UTF-8', '-d', $classes) + $inputs
Write-Host 'Compiling six real production GUI state classes and minimal test fixtures...'
& $Javac @compilerArgs
if ($LASTEXITCODE -ne 0) { throw "GUI regression compilation failed ($LASTEXITCODE)" }
Write-Host 'Running production GUI state behavior regressions (no game / GL context / Gradle)...'
$resultLog = Join-Path $output 'results.log'
& $Java '-ea' '-cp' $classes 'net.vulkanmod.integration.render.GuiRenderRegressionTest' | Tee-Object -Variable testOutput
$javaExit = $LASTEXITCODE
$testOutput | Set-Content -LiteralPath $resultLog -Encoding UTF8
if ($javaExit -ne 0) { throw "GUI regression execution failed ($javaExit)" }
Write-Host "Results saved to $resultLog"
