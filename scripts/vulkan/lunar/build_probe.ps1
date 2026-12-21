#Requires -Version 7.0
# Build only. Keep this jar out of any real instance and all release trees.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../../..").Path
$lab = Join-Path $root 'build/vk-lab'
$classes = Join-Path $lab 'probe-classes'
$cache = Join-Path $root 'build/dependencies/gradle-home/caches/modules-2/files-2.1'
$game = Join-Path $root 'weave-mods/optimal-zone/.gradle/weave/client-mcp-named.jar'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$jars = foreach ($name in 'api-1.4.1.jar','api-v1_8-1.4.1.jar','authlib-1.5.21.jar','kotlin-stdlib-*.jar','lwjgl-2*.jar','asm-9*.jar','asm-tree-9*.jar') {
    $jar = Get-ChildItem $cache -Filter $name -Recurse | Select-Object -First 1
    if (!$jar) { throw "Build optimal-zone first. Missing $name" }
    $jar.FullName
}
& "$root/runtime/java/bin/javac.exe" --release 17 -proc:none -cp "$game;$($jars -join ';')" -d $classes "$PSScriptRoot/Probe.java"
if ($LASTEXITCODE) { throw 'Probe compilation failed' }
'{"name":"ATW Lab","modId":"atw-lab","entryPoints":[],"hooks":["lab.Probe"],"namespace":"mcp-named","compiledFor":"1.8.9"}' |
    Set-Content -Encoding utf8NoBOM "$classes/weave.mod.json"
& "$root/runtime/java/bin/jar.exe" cf "$lab/ATWLab.jar" -C $classes weave.mod.json -C $classes lab
if ($LASTEXITCODE) { throw 'Probe packaging failed' }
