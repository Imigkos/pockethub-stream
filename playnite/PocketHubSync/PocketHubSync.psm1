# PocketHub library sync for Playnite.
# Playnite calls these functions. They only read your library and write a snapshot file;
# the upload runs in a separate, hidden PowerShell process so Playnite never waits on the network.

$script:StateDir = Join-Path $env:LOCALAPPDATA 'PocketHub'

function Get-PocketHubLocalPath([string]$value) {
    if ([string]::IsNullOrWhiteSpace($value) -or $value -match '^[a-zA-Z][a-zA-Z0-9+.-]*://') { return $null }
    $full = $PlayniteApi.Database.GetFullFilePath($value)
    if ($full -and [IO.File]::Exists($full)) { return $full }
    return $null
}

function Get-PocketHubDate($value) {
    if ($null -eq $value) { return $null }
    return ([DateTime]$value).ToUniversalTime().ToString('o')
}

function Start-PocketHubSync([string]$reason) {
    try {
        $config = Join-Path $env:APPDATA 'PocketHub\playnite-sync.json'
        if (-not [IO.File]::Exists($config)) {
            $__logger.Info("PocketHub sync skipped ($reason): run Configure-PlayniteSync.ps1 first")
            return
        }
        $games = New-Object System.Collections.ArrayList
        foreach ($game in $PlayniteApi.Database.Games) {
            if ($game.Hidden) { continue }
            $platform = $null
            if ($game.Platforms -and $game.Platforms.Count -gt 0) { $platform = $game.Platforms[0].Name }
            $source = $null
            if ($game.Source) { $source = $game.Source.Name }
            [void]$games.Add([ordered]@{
                id = $game.Id.ToString()
                name = $game.Name
                cover = Get-PocketHubLocalPath $game.CoverImage
                background = Get-PocketHubLocalPath $game.BackgroundImage
                platform = $platform
                source = $source
                lastPlayed = Get-PocketHubDate $game.LastActivity
                added = Get-PocketHubDate $game.Added
                playtimeMinutes = [long][Math]::Floor([double]$game.Playtime / 60)
                favorite = [bool]$game.Favorite
                installed = [bool]$game.IsInstalled
            })
        }
        [void][IO.Directory]::CreateDirectory($script:StateDir)
        $snapshot = Join-Path $script:StateDir 'playnite-snapshot.json'
        $temporary = $snapshot + '.tmp'
        $json = ConvertTo-Json -InputObject @{ games = $games.ToArray() } -Depth 4 -Compress
        [IO.File]::WriteAllText($temporary, $json, (New-Object System.Text.UTF8Encoding($false)))
        if ([IO.File]::Exists($snapshot)) { [IO.File]::Delete($snapshot) }
        [IO.File]::Move($temporary, $snapshot)

        $worker = Join-Path $PSScriptRoot 'Sync-PocketHubLibrary.ps1'
        $start = New-Object System.Diagnostics.ProcessStartInfo
        $start.FileName = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
        $start.Arguments = "-NoProfile -NonInteractive -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$worker`""
        $start.UseShellExecute = $false
        $start.CreateNoWindow = $true
        [void][System.Diagnostics.Process]::Start($start)
        $__logger.Info("PocketHub sync started ($reason, $($games.Count) games)")
    } catch {
        $__logger.Error("PocketHub sync could not start: $($_.Exception.Message)")
    }
}

function OnApplicationStarted() { Start-PocketHubSync 'Playnite started' }
function OnLibraryUpdated() { Start-PocketHubSync 'library updated' }
function OnGameStopped() { param($evnArgs) Start-PocketHubSync 'game stopped' }

function GetMainMenuItems() {
    param($getMainMenuItemsArgs)
    $sync = New-Object Playnite.SDK.Plugins.ScriptMainMenuItem
    $sync.Description = 'Sync library to PocketHub now'
    $sync.FunctionName = 'Invoke-PocketHubSyncNow'
    $sync.MenuSection = '@PocketHub'
    $log = New-Object Playnite.SDK.Plugins.ScriptMainMenuItem
    $log.Description = 'Show last PocketHub sync result'
    $log.FunctionName = 'Show-PocketHubSyncLog'
    $log.MenuSection = '@PocketHub'
    return @($sync, $log)
}

function Invoke-PocketHubSyncNow() {
    param($scriptMainMenuItemActionArgs)
    Start-PocketHubSync 'menu'
    $PlayniteApi.Dialogs.ShowMessage('PocketHub sync started in the background. Use "Show last PocketHub sync result" in a minute to check it.', 'PocketHub')
}

function Show-PocketHubSyncLog() {
    param($scriptMainMenuItemActionArgs)
    $log = Join-Path $script:StateDir 'playnite-sync.log'
    $text = if ([IO.File]::Exists($log)) { (Get-Content -LiteralPath $log -Tail 12) -join "`n" } else { 'No sync has run yet.' }
    $PlayniteApi.Dialogs.ShowMessage($text, 'PocketHub')
}
