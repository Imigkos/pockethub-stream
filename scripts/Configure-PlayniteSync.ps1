# Sets up the PocketHub library sync on the gaming PC: saves the bridge address and library
# token for this Windows user and installs the Playnite add-on. Run it from the repository:
#   powershell -ExecutionPolicy Bypass -File scripts\Configure-PlayniteSync.ps1
[CmdletBinding()]
param(
    [string]$Url = 'http://100.96.25.125:8092',
    # Apollo's app list; ApolloSync writes here too. Detected when left out.
    [string]$AppsJson,
    # Playnite's Extensions folder. Leave out for an installed Playnite; give the folder for a portable one.
    [string]$PlayniteExtensions = (Join-Path $env:APPDATA 'Playnite\Extensions'),
    # Also list Playnite games that are not in Apollo yet (they show on the handheld but can't be started).
    [switch]$IncludeGamesNotInApollo
)
$ErrorActionPreference = 'Stop'
$base = $Url.Trim().TrimEnd('/')
$uri = [Uri]$base
if ($uri.Scheme -notin @('http', 'https') -or $uri.UserInfo -or $uri.AbsolutePath -ne '/') { throw 'Use the bridge address without a path, like http://100.96.25.125:8092' }

if (-not $AppsJson) {
    $candidates = @(
        (Join-Path $env:ProgramFiles 'Apollo\config\apps.json'),
        (Join-Path $env:ProgramFiles 'Sunshine\config\apps.json')
    )
    $AppsJson = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
    if (-not $AppsJson) { throw "Could not find Apollo's apps.json. Pass -AppsJson with its full path (the same path ApolloSync uses)." }
}
$apps = Get-Content -LiteralPath $AppsJson -Raw -Encoding UTF8 | ConvertFrom-Json
Write-Output "Apollo app list: $AppsJson ($(@($apps.apps).Count) apps)"

$secure = Read-Host 'Library token printed by the bridge installer (hidden input)' -AsSecureString
$plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
if ($plain -notmatch '^[A-Za-z0-9_-]{32,}$') { throw 'That does not look like a library token. Nothing was saved.' }
try {
    $check = Invoke-RestMethod -Uri "$base/v1/library/missing" -Method Post -Headers @{ Authorization = "Bearer $plain" } `
        -ContentType 'application/json' -Body ([Text.Encoding]::UTF8.GetBytes('{"images":[]}')) -TimeoutSec 15
    if ($null -eq $check.missing) { throw 'unexpected answer' }
} catch {
    $detail = if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $_.ErrorDetails.Message } else { $_.Exception.Message }
    throw "The bridge did not accept the token: $detail. Check Tailscale, the URL and the token. Nothing was saved."
}
$plain = $null

$configDir = Join-Path $env:APPDATA 'PocketHub'
[void][IO.Directory]::CreateDirectory($configDir)
$config = [ordered]@{
    url = $base
    # DPAPI: only this Windows user on this PC can decrypt it.
    token = ConvertFrom-SecureString $secure
    appsJson = (Resolve-Path -LiteralPath $AppsJson).Path
    onlyApolloGames = -not $IncludeGamesNotInApollo
}
[IO.File]::WriteAllText((Join-Path $configDir 'playnite-sync.json'), (ConvertTo-Json $config), (New-Object System.Text.UTF8Encoding($false)))
Write-Output "Saved sync settings to $configDir\playnite-sync.json"

if (-not (Test-Path -LiteralPath $PlayniteExtensions -PathType Container)) { throw "Playnite's Extensions folder was not found at $PlayniteExtensions. Pass -PlayniteExtensions for a portable Playnite." }
$target = Join-Path $PlayniteExtensions 'PocketHubSync'
[void][IO.Directory]::CreateDirectory($target)
$source = Join-Path (Split-Path -Parent $PSScriptRoot) 'playnite\PocketHubSync'
foreach ($name in @('extension.yaml', 'PocketHubSync.psm1', 'Sync-PocketHubLibrary.ps1')) {
    Copy-Item -LiteralPath (Join-Path $source $name) -Destination (Join-Path $target $name) -Force
    Unblock-File -LiteralPath (Join-Path $target $name)
}
Write-Output "Installed the Playnite add-on to $target"
Write-Output 'Restart Playnite. It syncs on start, after library updates and after each game. Use Main menu > Extensions > PocketHub to sync now or see the last result.'
