param([string]$GradleUserHome='D:\document\dev\gradle\.gradle',[string]$Javac='D:\java\jdk17\bin\javac.exe',[string]$Java='D:\java\jdk17\bin\java.exe')
$ErrorActionPreference='Stop'
$repo=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$cache=Join-Path $GradleUserHome 'caches/modules-2/files-2.1'
$dependencies=@()
foreach($artifact in @('asm','asm-tree','asm-commons','asm-util','asm-analysis')) {
 $jars=@(Get-ChildItem (Join-Path $cache "org.ow2.asm/$artifact/9.8") -Recurse -File | Where-Object Name -eq "$artifact-9.8.jar")
 if($jars.Count -ne 1){throw "Missing/ambiguous offline ASM dependency $artifact"}
 $dependencies+=$jars[0].FullName
}
$jars=@(Get-ChildItem (Join-Path $cache 'org.openjdk.nashorn/nashorn-core/15.4') -Recurse -File | Where-Object Name -eq 'nashorn-core-15.4.jar')
if($jars.Count -ne 1){throw 'Missing/ambiguous offline Nashorn 15.4'}
$dependencies+=$jars[0].FullName
$sources=@(Get-ChildItem (Join-Path $cache 'net.minecraftforge/coremods/5.2.4') -Recurse -File | Where-Object Name -eq 'coremods-5.2.4-sources.jar')
if($sources.Count -ne 1){throw 'Forge ClassFilter source unavailable'}
$output=Join-Path $repo ('build/guideme-config-tests/classes-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $output | Out-Null
$inputs=@(Get-ChildItem (Join-Path $PSScriptRoot 'stubs') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$inputs+=Join-Path $repo 'tests/gl-redirect/stubs/net/minecraftforge/coremod/api/ASMAPI.java'
$inputs+=Join-Path $repo 'src/main/java/net/vulkanmod/integration/guideme/GuideMeConfigBridge.java'
$inputs+=Join-Path $PSScriptRoot 'GuideMeConfigRegressionTest.java'
$classpath=$dependencies -join [IO.Path]::PathSeparator
& $Javac '--release' '17' '-encoding' 'UTF-8' '-cp' $classpath '-d' $output @inputs
if($LASTEXITCODE -ne 0){throw "GuideME test compilation failed ($LASTEXITCODE)"}
& $Java '-ea' '-Xverify:all' '-cp' ($output+[IO.Path]::PathSeparator+$classpath) 'test.guideme.GuideMeConfigRegressionTest' $repo $sources[0].FullName
if($LASTEXITCODE -ne 0){throw "GuideME config/real JS regression failed ($LASTEXITCODE)"}
Write-Host "PASS isolated output $output"
