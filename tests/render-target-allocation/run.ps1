param([string]$Javac='D:\java\jdk17\bin\javac.exe', [string]$Java='D:\java\jdk17\bin\java.exe')
$ErrorActionPreference='Stop'
$repo=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$output=Join-Path $repo ('build/render-target-allocation-tests/classes-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $output | Out-Null
& $Javac '--release' '17' '-encoding' 'UTF-8' '-d' $output (Join-Path $repo 'src/main/java/net/vulkanmod/integration/render/RenderTargetAllocationScope.java') (Join-Path $PSScriptRoot 'RenderTargetAllocationScopeTest.java')
if($LASTEXITCODE -ne 0){throw 'Lifecycle test compilation failed'}
& $Java '-ea' '-cp' $output 'net.vulkanmod.integration.render.RenderTargetAllocationScopeTest'
if($LASTEXITCODE -ne 0){throw 'Lifecycle test failed'}
