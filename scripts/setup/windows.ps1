# ATW Client for Windows. Run the same line again to get the newest version; settings, accounts and worlds stay.
# scripts/versions/small.py fills in the address and the hashes.
& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'
    $base = '@BASE@'
    $sums = @{ app = '@WINDOWS-APP@'; first = '@WINDOWS-FIRST@' }
    $home_ = if ($env:ATW_FOLDER) { $env:ATW_FOLDER } else { Join-Path $env:LOCALAPPDATA 'ATW Client' }
    $work = Join-Path $home_ 'setup-files'

    function Get-Part($name) {
        $file = Join-Path $work "$name.zip"
        for ($try = 1; ; $try++) {
            try {
                Invoke-WebRequest "$base/windows-$name.zip" -OutFile $file -UseBasicParsing
                if ((Get-FileHash $file -Algorithm SHA256).Hash -eq $sums[$name]) { return $file }
                throw 'The download arrived damaged.'
            } catch { if ($try -ge 3) { throw }; Start-Sleep -Seconds 2 }
        }
    }

    try {
        if ([Environment]::OSVersion.Version.Build -lt 17763 -or -not [Environment]::Is64BitOperatingSystem) { throw 'ATW Client needs Windows 10 or 11 with 64 bit.' }
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $open = Get-Process | Where-Object { $_.Path -and $_.Path.StartsWith($home_ + '\', [StringComparison]::OrdinalIgnoreCase) }
        if ($open) { throw 'ATW Client is open. Close it and run this line again.' }
        New-Item -ItemType Directory -Force $work, $home_ | Out-Null
        $new = -not (Test-Path (Join-Path $home_ 'config\settings.json'))
        Write-Host 'Downloading ATW Client...'
        $app = Get-Part 'app'
        $first = if ($new) { Get-Part 'first' }
        Write-Host 'Setting it up...'
        $tar = Join-Path $env:SystemRoot 'System32\tar.exe'
        # Relative paths: tar cannot open one with letters the system's code page doesn't have, as in some users' names.
        Push-Location $home_
        try {
            foreach ($part in @($app, $first) | Where-Object { $_ }) {
                & $tar -xf ('setup-files\' + (Split-Path $part -Leaf))
                if ($LASTEXITCODE -ne 0) { throw "ATW Client could not be unpacked into $home_." }
            }
        } finally { Pop-Location }
        $program = Join-Path $home_ 'atw-config.exe'
        if (-not $env:ATW_QUIET) {
            $shell = New-Object -ComObject WScript.Shell
            foreach ($place in [Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs')) {
                $link = $shell.CreateShortcut((Join-Path $place 'ATW Client.lnk'))
                $link.TargetPath = $program
                $link.WorkingDirectory = $home_
                $link.IconLocation = (Join-Path $home_ 'icon-config.ico')
                $link.Save()
            }
            Start-Process $program -WorkingDirectory $home_
        }
        Write-Host 'Done. ATW Client is on your desktop.' -ForegroundColor Green
    } catch {
        Write-Host "ATW Client was not installed: $($_.Exception.Message)" -ForegroundColor Red
    } finally {
        Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
    }
}
