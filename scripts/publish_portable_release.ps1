param(
    # Defaults to the newest package archive in releases/.
    [string]$ZipPath,
    [string]$Repo = 'alextyhwang/ATW-Client-Portable',
    [string]$Tag
)
# Uploads an account-free portable package to the PRIVATE release repository.
# The package contains Lunar Client and Minecraft files, so never publish it publicly.
$ErrorActionPreference = 'Stop'
if (!$ZipPath) {
    $ZipPath = (Get-ChildItem (Join-Path $PSScriptRoot '../releases') -Filter 'ATW-Portable-*.zip' -File |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
}
if (!$ZipPath -or !(Test-Path -LiteralPath $ZipPath)) { throw 'No package archive found; run create_portable_bundle.ps1 -Zip first.' }
$zip = Get-Item -LiteralPath $ZipPath
$checksum = "$($zip.FullName).sha256"
if (!(Test-Path -LiteralPath $checksum)) { throw "Missing checksum: $checksum" }
if ($zip.Length -ge 2GB) { throw 'GitHub release assets are limited to 2 GiB.' }

$visibility = gh repo view $Repo --json visibility --jq .visibility
if ($LASTEXITCODE -ne 0) { throw "Cannot read $Repo" }
if ($visibility -ne 'PRIVATE') { throw "$Repo is $visibility; refusing to upload Lunar/Minecraft files." }

# Refuse to upload an archive that contains any login file.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead($zip.FullName)
try {
    $secrets = @($archive.Entries | Where-Object { $_.Name -in @('accounts.json', 'launcher_lc_msa.json', 'launcher_accounts.json', 'account.dat', 'unlock.dat') })
} finally { $archive.Dispose() }
if ($secrets.Count) { throw "Archive contains account files: $($secrets.FullName -join ', ')" }

if (!$Tag) { $Tag = $zip.BaseName -replace '^ATW-Portable-', 'v' }
$hash = (Get-Content -LiteralPath $checksum -Raw).Split(' ')[0]
$notes = @"
ATW Client portable package for Minecraft 1.8.9 (Lunar + Weave). No installer and no administrator rights needed.

1. Download **$($zip.Name)**, then right-click it and choose **Extract All** into a folder you own (Desktop, Documents or Downloads, not Program Files).
2. Open the extracted folder and double-click **Start ATW.cmd**. If Windows shows "Windows protected your PC", choose **More info** > **Run anyway**. This is not an admin prompt.
3. The ATW window opens and shows you around: your color, your settings from Minecraft or Lunar, sign-in with Microsoft in the browser, versions and resource packs. Then press **LAUNCH**.
4. On a shared PC, open **atw-config.exe** and choose **Sign out** before you leave, then delete the folder.

SHA-256: ``$hash``
"@
gh release create $Tag $zip.FullName $checksum --repo $Repo --title "ATW Portable $Tag" --notes $notes
if ($LASTEXITCODE -ne 0) { throw 'Release upload failed.' }
Write-Host "Published $Tag to https://github.com/$Repo/releases/tag/$Tag"
