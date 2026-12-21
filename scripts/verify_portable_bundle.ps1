param([string]$BundleDir = $PSScriptRoot, [switch]$Release, [switch]$Full)
$ErrorActionPreference = 'Stop'
$BundleDir = [IO.Path]::GetFullPath($BundleDir)
function Require-File([string]$Relative) {
    if (!(Test-Path -LiteralPath (Join-Path $BundleDir $Relative) -PathType Leaf)) {
        throw "Incomplete package: $Relative"
    }
}
foreach ($file in @('atw-launch.exe', 'atw-config.exe', 'Qt6Core.dll', 'Qt6Gui.dll', 'Qt6Widgets.dll',
    'Qt6Network.dll', 'Qt6Svg.dll', 'libgcc_s_seh-1.dll', 'libstdc++-6.dll', 'libwinpthread-1.dll',
    'platforms/qwindows.dll', 'runtime/java/bin/java.exe', 'runtime/java/bin/javaw.exe',
    'runtime/java/bin/ATW Client.exe', 'runtime/java/bin/server/jvm.dll', 'runtime/java/lib/modules', 'config/settings.json',
    'runtime/java/bin/msvcp140.dll', 'runtime/java/bin/vcruntime140.dll', 'runtime/java/bin/vcruntime140_1.dll',
    "agents (DON'T TOUCH)/NativesPrepare",
    'runtime/weave/Weave-Loader-Agent-1.4.1.jar', 'runtime/weave/vanilla-1.8.9.jar',
    'data/home/.weave/.maven-repository/net/weavemc/api/api-v1_8/1.4.1/api-v1_8-1.4.1.jar',
    "libs (DON'T TOUCH)/asm-9", "libs (DON'T TOUCH)/asm-tree-9",
    'data/home/.lunarclient/offline/multiver/genesis-0.1.0-SNAPSHOT-all.jar',
    'data/home/.lunarclient/offline/multiver/common-0.1.0-SNAPSHOT-all.jar',
    'data/home/.lunarclient/offline/multiver/legacy-0.1.0-SNAPSHOT-all.jar',
    'data/home/.lunarclient/offline/multiver/optifine-0.1.0-SNAPSHOT-all.jar',
    'data/home/.lunarclient/offline/multiver/lunar.jar',
    'data/home/.lunarclient/offline/multiver/OptiFine_v1_8.jar',
    'data/home/.lunarclient/offline/multiver/client-natives-win-x86-v1_8.zip')) { Require-File $file }
$settings = Get-Content -LiteralPath (Join-Path $BundleDir 'config/settings.json') -Raw | ConvertFrom-Json
if ($settings.version -ne '1.8.9') { throw 'This package requires Minecraft 1.8.9.' }
if (!$settings.useCustomJre -or !$settings.useCustomMinecraftDir) { throw 'Portable Java and game paths must be enabled.' }
foreach ($path in @($settings.customJrePath, $settings.customMinecraftDir) + @($settings.agents | ForEach-Object { $_.path })) {
    $resolved = [IO.Path]::GetFullPath((Join-Path $BundleDir $path))
    if ([IO.Path]::IsPathRooted($path) -or !$resolved.StartsWith($BundleDir.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Settings contain a path outside the package.'
    }
    if (!(Test-Path -LiteralPath $resolved)) { throw "Missing configured dependency: $path" }
}
if (@($settings.helpers).Count) { throw 'External helpers need explicit portable setup.' }
if ($settings.enableLunarEnable -ne $false) { Require-File "agents (DON'T TOUCH)/ATWLunarEnable" }
$links = @(Get-ChildItem -LiteralPath $BundleDir -Recurse -Force -Attributes ReparsePoint)
if ($links.Count) { throw 'Package contains links/junctions; use actual files.' }
$mods = @(Get-ChildItem -LiteralPath (Join-Path $BundleDir 'data/home/.weave/mods') -Filter '*.jar' -File)
if ($settings.useWeave -and !$mods.Count) { throw 'No bundled Weave mods.' }
if ($Full) {
    if (!$settings.useWeave -or !$settings.weaveOffline) { throw 'Full package requires offline Weave.' }
    foreach ($prefix in @('ATWLevelHead', 'ATWRebrand', 'RawInput', 'WeaveNoHitDelay', 'ATWOverlay',
                           'ATWRenderBoost', 'ATWSafeWalk')) {
        if (@($mods | Where-Object { $_.Name -like "$prefix-*.jar" }).Count -ne 1) {
            throw "Expected one enabled $prefix jar."
        }
    }
    $game = Join-Path $BundleDir $settings.customMinecraftDir
    $packLine = [IO.File]::ReadAllLines((Join-Path $game 'options.txt'), [Text.Encoding]::GetEncoding(1252)) |
        Where-Object { $_ -like 'resourcePacks:*' } | Select-Object -First 1
    if (!$packLine) { throw 'Missing enabled resource pack list.' }
    $packs = @($packLine.Substring('resourcePacks:'.Length) | ConvertFrom-Json)
    if ($packs.Count -ne 1 -or $packs[0] -notlike "*ATW's Pack*.zip" -or
        $packs[0].IndexOfAny([IO.Path]::GetInvalidFileNameChars()) -ge 0) {
        throw 'Expected the ATW pack as the only enabled resource pack.'
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $pack = [IO.Compression.ZipFile]::OpenRead((Join-Path $game "resourcepacks/$($packs[0])"))
    try {
        if (!$pack.GetEntry('pack.mcmeta') -or !($pack.Entries.FullName -clike 'assets/minecraft/textures/*')) {
            throw 'ATW pack metadata or textures missing.'
        }
    } finally { $pack.Dispose() }
}
if ($Release) {
    foreach ($old in @('runtime/java-zink', 'atw-lunar-vulkan.exe', 'Start ATW Lunar Vulkan.cmd')) {
        if (Test-Path -LiteralPath (Join-Path $BundleDir $old)) { throw "Duplicate Vulkan runtime: $old" }
    }
}
$pinned = @{
    'runtime/java/bin/opengl32.dll' = '3dee2306041540295002b30bb483ef6f48e34560426ce4d0eb56775e7c81fb87'
    'runtime/java/bin/libgallium_wgl.dll' = '147042aa7180b59697a026632c6e69f0a041a74d041a68332d281f787435f4cf'
    'runtime/weave/Weave-Loader-Agent-1.4.1.jar' = '9fbcada12fc031426eb80613b02b9be31d83add6a116720b7e17e4439d28b4c8'
    'runtime/weave/vanilla-1.8.9.jar' = '14f0d96d1a56fb4f5c3b2233d00699525893fe5ce3dcf181e7de59120595d298'
    'data/home/.weave/.maven-repository/net/weavemc/api/api-v1_8/1.4.1/api-v1_8-1.4.1.jar' = 'a536d86e37d61a7ac730e598368cf1c128662c44fc5ae18936f1e529eacea8c9'
}
foreach ($relative in $pinned.Keys) {
    Require-File $relative
    if ((Get-FileHash -LiteralPath (Join-Path $BundleDir $relative) -Algorithm SHA256).Hash -ine $pinned[$relative]) {
        throw "Pinned runtime hash mismatch: $relative"
    }
}
# Check every object referenced by the installed asset index, not just the index file.
$assetRoots = @((Join-Path $BundleDir ($settings.customMinecraftDir + '/assets')),
    (Join-Path $BundleDir 'data/home/AppData/Roaming/.minecraft/assets'))
$validAssets = $false
if ($Full) { $assetRoots = @($assetRoots[0]) }
foreach ($root in $assetRoots) {
    $index = Join-Path $root 'indexes/1.8.json'
    if (!(Test-Path -LiteralPath $index)) { continue }
    $objects = (Get-Content -LiteralPath $index -Raw | ConvertFrom-Json).objects
    # Background music is left out on purpose (create_portable_bundle.ps1 -IncludeMusic adds it);
    # every other referenced object, including all game sounds and records, must be present.
    if (!$objects -or !@($objects.PSObject.Properties).Count) { continue }
    $missing = @($objects.PSObject.Properties | Where-Object {
        $hash = $_.Value.hash
        if ($Full -or !$_.Name.StartsWith('minecraft/sounds/music/')) {
            $path = Join-Path $root ('objects/' + $hash.Substring(0,2) + '/' + $hash)
            !(Test-Path -LiteralPath $path -PathType Leaf) -or
                ($Full -and (Get-FileHash -LiteralPath $path -Algorithm SHA1).Hash -ine $hash)
        }
    })
    if (!$missing.Count) { $validAssets = $true; break }
}
if (!$validAssets) { throw 'Minecraft 1.8 asset index or referenced objects are incomplete.' }
# Without admin rights Windows cannot enable long paths, so keep room for the extraction folder.
$longest = Get-ChildItem -LiteralPath $BundleDir -Recurse -File -Force |
    ForEach-Object { $_.FullName.Substring($BundleDir.TrimEnd('\').Length + 1) } |
    Sort-Object Length -Descending | Select-Object -First 1
if ($longest.Length -gt 170) { throw "Package path too long for Windows without long-path support ($($longest.Length) chars): $longest" }
function Find-AccountFiles([string]$Root) {
    # Filter by name explicitly: Windows PowerShell 5.1 ignores -Include when it is
    # combined with -LiteralPath, which made every file look like an account file.
    $names = @('accounts.json', 'launcher_lc_msa.json', 'launcher_accounts.json', 'account.dat')
    @(Get-ChildItem -LiteralPath $Root -Recurse -File -Force | Where-Object { $names -contains $_.Name })
}
if ($Release) {
    # A shareable package must not contain any login token.
    # The one exception is config/account.dat in version 2 form: it is encrypted
    # with the owner's master password and unusable without it.
    $secrets = @(Find-AccountFiles $BundleDir | Where-Object {
        $isPasswordFile = $false
        if ($_.FullName -eq (Join-Path $BundleDir 'config\account.dat')) {
            try {
                $data = Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
                $isPasswordFile = $data.version -eq 2 -and $data.tag -and $data.salt -and !$data.refreshToken
            } catch { $isPasswordFile = $false }
        }
        -not $isPasswordFile
    })
    if ($secrets.Count) { throw "Package contains account files: $($secrets.FullName -join ', ')" }
}
& (Join-Path $BundleDir 'runtime/java/bin/java.exe') -version
if ($LASTEXITCODE -ne 0) { throw 'Bundled Java cannot run on this machine.' }
Write-Host 'Portable dependency checks passed.'
