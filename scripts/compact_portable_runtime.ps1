# Run once after extracting a Windows package, with the game and launcher closed.
param(
    [string]$BundleDir = $PSScriptRoot,
    [switch]$Undo
)
$ErrorActionPreference = 'Stop'
$root = (Get-Item -LiteralPath $BundleDir -Force).FullName
foreach ($marker in @('atw-launch.exe', 'atw-config.exe', 'runtime/java/lib/modules')) {
    if (!(Test-Path -LiteralPath (Join-Path $root $marker) -PathType Leaf)) {
        throw "Missing $marker. Specify the extracted ATW folder with -BundleDir."
    }
}

# Only large, read-mostly files that benefit from compression. Leave archives,
# game state, sign-in files, mods and resource packs alone.
$lunar = 'data/home/.lunarclient/textures/assets/lunar'
$targets = @{
    '.' = @('atw-launch.exe', 'atw-config.exe', 'Qt6*.dll', 'libstdc++-6.dll')
    'platforms' = @('qwindows.dll')
    'runtime/java/bin' = @('*.dll')
    'runtime/java/bin/server' = @('jvm.dll', 'classes.jsa')
    'runtime/java/lib' = @('modules')
    $lunar = @('cosmetics.json', 'jit_index')
    "$lunar/cosmetics" = @('index')
    "$lunar/emotes/models" = @('*.bobj')
}
$paths = foreach ($relative in $targets.Keys) {
    $dir = Join-Path $root $relative
    if (!(Test-Path -LiteralPath $dir -PathType Container)) { continue }
    $cursor = Get-Item -LiteralPath $dir -Force
    while ($cursor) {
        if ($cursor.Attributes -band [IO.FileAttributes]::ReparsePoint) {
            throw "Cannot compact a linked directory: $($cursor.FullName)"
        }
        if ($cursor.FullName -eq $root) { break }
        $cursor = $cursor.Parent
    }
    foreach ($pattern in $targets[$relative]) {
        Get-ChildItem -LiteralPath $dir -File -Filter $pattern | Where-Object {
            $_.Length -ge 512KB -and !($_.Attributes -band [IO.FileAttributes]::ReparsePoint)
        } | Select-Object -ExpandProperty FullName
    }
}
if (!$paths) { throw 'No large runtime files found.' }

# Windows can compact mapped DLLs, but an exclusive lock blocks even the hash.
# Work on readable files now. compact.exe skips completed files on a retry.
$paths = @(foreach ($path in $paths) {
    try {
        [IO.File]::OpenRead($path).Dispose()
        $path
    } catch [IO.IOException] {
        if (($_.Exception.HResult -band 0xffff) -notin @(32, 33)) { throw }
        Write-Warning "In use, skipped $path. Run again after closing ATW."
    }
})
if (!$paths.Count) { throw 'All runtime files are in use. Close ATW and retry.' }
$before = Get-FileHash -LiteralPath $paths -Algorithm SHA256
$options = if ($Undo) { @('/U', '/EXE') } else { @('/C', '/EXE:LZX') }
$result = & "$env:SystemRoot\System32\compact.exe" @options /Q @paths
$status = $LASTEXITCODE
$after = Get-FileHash -LiteralPath $paths -Algorithm SHA256
if (Compare-Object $before $after -Property Path, Hash) {
    throw 'Runtime contents changed during compression. Verify the package before playing.'
}
if ($status -ne 0) {
    $result | Write-Host
    throw "compact.exe failed ($status). Close ATW and retry on a local NTFS drive."
}
$result | Select-Object -Last 4 | Write-Host
Write-Host "Verified the SHA-256 hashes of $($paths.Count) runtime files."
