# End-to-end check of the Playnite add-on against a real bridge on this machine, with a fake
# Playnite API and synthetic artwork. Needs Windows PowerShell 5.1 (what Playnite uses) and Node 22.
# Touches only a temporary folder and this user's %APPDATA%\PocketHub and %LOCALAPPDATA%\PocketHub.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
foreach ($file in @('playnite\PocketHubSync\PocketHubSync.psm1', 'playnite\PocketHubSync\Sync-PocketHubLibrary.ps1', 'scripts\Configure-PlayniteSync.ps1')) {
    $errors = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile((Join-Path $root $file), [ref]$null, [ref]$errors)
    if ($errors.Count) { throw "$file has syntax errors: $($errors -join '; ')" }
}

$work = Join-Path ([IO.Path]::GetTempPath()) ('pockethub-playnite-' + [Guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($work)
$readToken = 'r' * 48; $libraryToken = 'l' * 48
$env:READ_TOKEN = $readToken; $env:PUBLISH_TOKEN = 'p' * 48; $env:LIBRARY_TOKEN = $libraryToken
$env:DATA_DIR = Join-Path $work 'data'; $env:LISTEN_HOST = '127.0.0.1'; $env:PORT = '18092'
$bridge = Start-Process node -ArgumentList (Join-Path $root 'bridge\server.mjs') -PassThru -NoNewWindow
try {
    $base = 'http://127.0.0.1:18092'
    for ($i = 0; $i -lt 30; $i++) { try { Invoke-RestMethod "$base/health" | Out-Null; break } catch { Start-Sleep -Milliseconds 500 } }

    # Synthetic Playnite library: one game in Apollo, one not, one hidden.
    Add-Type -AssemblyName System.Drawing
    $files = Join-Path $work 'library-files'
    [void][IO.Directory]::CreateDirectory($files)
    $bitmap = New-Object System.Drawing.Bitmap(900, 1200)
    [System.Drawing.Graphics]::FromImage($bitmap).Clear([System.Drawing.Color]::SteelBlue)
    $bitmap.Save((Join-Path $files 'cover.png'), [System.Drawing.Imaging.ImageFormat]::Png); $bitmap.Dispose()
    $streamable = [Guid]::NewGuid(); $notInApollo = [Guid]::NewGuid()
    function New-FakeGame($id, $name, $cover, $hidden) {
        [pscustomobject]@{ Id = $id; Name = $name; Hidden = $hidden; CoverImage = $cover; BackgroundImage = $null
            Platforms = @([pscustomobject]@{ Name = 'PC (Windows)' }); Source = [pscustomobject]@{ Name = 'Steam' }
            LastActivity = [DateTime]'2026-12-01T20:00:00'; Added = [DateTime]'2026-01-01T10:00:00'; Playtime = [uint64]38400
            Favorite = $true; IsInstalled = $true }
    }
    $database = [pscustomobject]@{ Games = @(
        (New-FakeGame $streamable 'Synthetic Quest' 'cover.png' $false),
        (New-FakeGame $notInApollo 'Not In Apollo' $null $false),
        (New-FakeGame ([Guid]::NewGuid()) 'Hidden Game' $null $true)) }
    $database | Add-Member ScriptMethod GetFullFilePath ([scriptblock]::Create("param(`$p) Join-Path '$files' `$p"))
    $global:PlayniteApi = [pscustomobject]@{ Database = $database }
    $global:__logger = [pscustomobject]@{}
    $global:__logger | Add-Member ScriptMethod Info { param($m) Write-Output "INFO $m" }
    $global:__logger | Add-Member ScriptMethod Error { param($m) Write-Output "ERROR $m" }

    $appsJson = Join-Path $work 'apps.json'
    [IO.File]::WriteAllText($appsJson, (ConvertTo-Json @{ apps = @(@{ name = 'Synthetic Quest'; uuid = $streamable.ToString().ToUpperInvariant() }, @{ name = 'Desktop' }) } -Depth 4))
    $configDir = Join-Path $env:APPDATA 'PocketHub'
    [void][IO.Directory]::CreateDirectory($configDir)
    $secure = ConvertTo-SecureString $libraryToken -AsPlainText -Force
    [IO.File]::WriteAllText((Join-Path $configDir 'playnite-sync.json'), (ConvertTo-Json ([ordered]@{ url = $base; token = (ConvertFrom-SecureString $secure); appsJson = $appsJson; onlyApolloGames = $true })))
    $log = Join-Path $env:LOCALAPPDATA 'PocketHub\playnite-sync.log'
    if (Test-Path $log) { Remove-Item $log }

    Import-Module (Join-Path $root 'playnite\PocketHubSync\PocketHubSync.psm1') -Force
    function Wait-SyncResult { for ($i = 0; $i -lt 120; $i++) { if ((Test-Path $log) -and (Get-Content $log -Raw) -match 'Synced|failed') { return }; Start-Sleep -Milliseconds 500 } }
    OnApplicationStarted
    Wait-SyncResult
    $result = Get-Content $log -Raw
    Write-Output $result
    if ($result -notmatch 'Synced 1 games \(1 new images\); 1 Playnite games are not in Apollo yet') { throw 'Sync did not report the expected result' }

    $library = Invoke-RestMethod "$base/v1/library" -Headers @{ Authorization = "Bearer $readToken" }
    $game = @($library.games)
    if ($game.Count -ne 1 -or $game[0].name -ne 'Synthetic Quest' -or $game[0].apolloUuid -ne $streamable.ToString().ToUpperInvariant() -or
        $game[0].playtimeMinutes -ne 640 -or -not $game[0].cover -or $game[0].platform -ne 'PC (Windows)') { throw "Unexpected library: $(ConvertTo-Json $library -Depth 4)" }
    $cover = Invoke-WebRequest "$base/v1/library/images/$($game[0].cover)" -Headers @{ Authorization = "Bearer $readToken" } -UseBasicParsing
    if ($cover.Headers['Content-Type'] -ne 'image/jpeg') { throw 'Cover was not resized to JPEG' }
    $image = [System.Drawing.Image]::FromStream((New-Object IO.MemoryStream(, $cover.Content)))
    if ($image.Width -ne 480 -or $image.Height -ne 640) { throw "Cover was not fitted to 480x720: $($image.Width)x$($image.Height)" }

    # A second run with nothing changed uploads no images.
    Remove-Item $log
    OnLibraryUpdated
    Wait-SyncResult
    if ((Get-Content $log -Raw) -notmatch 'Synced 1 games \(0 new images\)') { throw 'Unchanged artwork was uploaded again' }
    Write-Output 'PASS: Playnite add-on synced only Apollo games, resized artwork and skipped unchanged images.'
} finally {
    Stop-Process -Id $bridge.Id -Force -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
}
