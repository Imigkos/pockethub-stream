# Uploads the Playnite snapshot that PocketHubSync.psm1 wrote to the PocketHub bridge on your
# home server. Runs hidden, one at a time. Also safe to run by hand to see what it does:
#   powershell -ExecutionPolicy Bypass -File Sync-PocketHubLibrary.ps1 -Verbose
[CmdletBinding()]
param(
    [string]$Snapshot = (Join-Path $env:LOCALAPPDATA 'PocketHub\playnite-snapshot.json'),
    [string]$ConfigPath = (Join-Path $env:APPDATA 'PocketHub\playnite-sync.json'),
    [switch]$DryRun
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$stateDir = Join-Path $env:LOCALAPPDATA 'PocketHub'
$logPath = Join-Path $stateDir 'playnite-sync.log'
$cacheDir = Join-Path $stateDir 'imagecache'
[void][IO.Directory]::CreateDirectory($cacheDir)

function Write-SyncLog([string]$message) {
    $line = '{0:yyyy-MM-dd HH:mm:ss}  {1}' -f (Get-Date), $message
    Write-Verbose $line
    $lines = @()
    if ([IO.File]::Exists($logPath)) { $lines = @(Get-Content -LiteralPath $logPath -Tail 199) }
    $lines += $line
    [IO.File]::WriteAllLines($logPath, [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))
}

# Only one sync at a time. A later run waits, then uploads the newest snapshot.
$mutex = New-Object System.Threading.Mutex($false, 'Local\PocketHubPlayniteSync')
try { if (-not $mutex.WaitOne([TimeSpan]::FromMinutes(5))) { Write-SyncLog 'Skipped: another sync is still running'; return } }
catch [System.Threading.AbandonedMutexException] { }
try {
    $config = Get-Content -LiteralPath $ConfigPath -Raw | ConvertFrom-Json
    $base = ([string]$config.url).TrimEnd('/')
    $uri = [Uri]$base
    if ($uri.Scheme -notin @('http', 'https') -or $uri.UserInfo -or $uri.AbsolutePath -ne '/') { throw 'The bridge URL in playnite-sync.json must look like http://SERVER:8092' }
    # The token is stored with Windows DPAPI for this Windows user only.
    $secure = ConvertTo-SecureString ([string]$config.token)
    $token = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
    $headers = @{ Authorization = "Bearer $token" }

    $snapshotData = Get-Content -LiteralPath $Snapshot -Raw -Encoding UTF8 | ConvertFrom-Json
    $games = @($snapshotData.games)

    # ApolloSync gives each Apollo app the Playnite game's id as its UUID, so a game is
    # streamable exactly when Apollo's apps.json has an entry with that UUID.
    $appsPath = [string]$config.appsJson
    $apollo = @{}
    if ($appsPath) {
        $apps = Get-Content -LiteralPath $appsPath -Raw -Encoding UTF8 | ConvertFrom-Json
        foreach ($app in @($apps.apps)) { if ($app.uuid) { $apollo[([string]$app.uuid).ToUpperInvariant()] = $true } }
    }
    $onlyApollo = $config.onlyApolloGames -ne $false

    Add-Type -AssemblyName System.Drawing
    $jpegCodec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq 'image/jpeg' }
    $sha256 = [System.Security.Cryptography.SHA256]::Create()
    $images = @{}   # sha256 -> file to upload

    # Shrinks artwork for a handheld screen and caches the result, keyed by the source file and its timestamp.
    function Get-Artwork([string]$path, [int]$maxWidth, [int]$maxHeight, [long]$quality) {
        if (-not $path -or -not [IO.File]::Exists($path)) { return $null }
        $info = New-Object IO.FileInfo($path)
        $keyBytes = [Text.Encoding]::UTF8.GetBytes("$($info.FullName)|$($info.LastWriteTimeUtc.Ticks)|$($info.Length)|${maxWidth}x${maxHeight}q$quality")
        $key = -join ($sha256.ComputeHash($keyBytes) | ForEach-Object { $_.ToString('x2') })
        $cached = Join-Path $cacheDir "$key.jpg"
        if (-not [IO.File]::Exists($cached)) {
            try {
                $bytes = [IO.File]::ReadAllBytes($path)
                $stream = New-Object IO.MemoryStream(, $bytes)
                $source = [System.Drawing.Image]::FromStream($stream)
                try {
                    $scale = [Math]::Min(1.0, [Math]::Min($maxWidth / $source.Width, $maxHeight / $source.Height))
                    $width = [Math]::Max(1, [int][Math]::Round($source.Width * $scale))
                    $height = [Math]::Max(1, [int][Math]::Round($source.Height * $scale))
                    $canvas = New-Object System.Drawing.Bitmap($width, $height)
                    try {
                        $graphics = [System.Drawing.Graphics]::FromImage($canvas)
                        try {
                            $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                            $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
                            $graphics.Clear([System.Drawing.Color]::Black)
                            $graphics.DrawImage($source, 0, 0, $width, $height)
                        } finally { $graphics.Dispose() }
                        $parameters = New-Object System.Drawing.Imaging.EncoderParameters(1)
                        $parameters.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, $quality)
                        $canvas.Save("$cached.tmp", $jpegCodec, $parameters)
                    } finally { $canvas.Dispose() }
                } finally { $source.Dispose(); $stream.Dispose() }
                [IO.File]::Move("$cached.tmp", $cached)
            } catch {
                if ([IO.File]::Exists("$cached.tmp")) { [IO.File]::Delete("$cached.tmp") }
                Write-SyncLog "Skipped artwork that Windows could not read: $([IO.Path]::GetFileName($path))"
                return $null
            }
        }
        $hash = -join ($sha256.ComputeHash([IO.File]::ReadAllBytes($cached)) | ForEach-Object { $_.ToString('x2') })
        $images[$hash] = $cached
        return $hash
    }

    $library = New-Object System.Collections.ArrayList
    foreach ($game in $games) {
        $uuid = ([string]$game.id).ToUpperInvariant()
        $streamable = $apollo.ContainsKey($uuid)
        if ($onlyApollo -and -not $streamable) { continue }
        [void]$library.Add([ordered]@{
            id = [string]$game.id
            name = ([string]$game.name -replace '[\x00-\x1f\x7f]', ' ').Trim()
            apolloUuid = if ($streamable) { $uuid } else { $null }
            cover = Get-Artwork $game.cover 480 720 85
            background = Get-Artwork $game.background 1280 720 80
            platform = $game.platform
            source = $game.source
            lastPlayed = $game.lastPlayed
            added = $game.added
            playtimeMinutes = [long]$game.playtimeMinutes
            favorite = [bool]$game.favorite
            installed = [bool]$game.installed
        })
    }
    $library = @($library | Where-Object { $_.name })
    if ($DryRun) { Write-SyncLog "Dry run: $($library.Count) games and $($images.Count) images ready; nothing uploaded"; return }

    $missingBody = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject @{ images = @($images.Keys) } -Compress))
    $missing = (Invoke-RestMethod -Uri "$base/v1/library/missing" -Method Post -Headers $headers -ContentType 'application/json' -Body $missingBody -TimeoutSec 30).missing
    foreach ($hash in @($missing)) {
        $body = [IO.File]::ReadAllBytes($images[$hash])
        Invoke-RestMethod -Uri "$base/v1/library/images/$hash" -Method Put -Headers $headers -ContentType 'image/jpeg' -Body $body -TimeoutSec 60 | Out-Null
    }
    $manifest = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject @{ schema = 1; games = @($library) } -Depth 4 -Compress))
    $result = Invoke-RestMethod -Uri "$base/v1/library" -Method Put -Headers $headers -ContentType 'application/json' -Body $manifest -TimeoutSec 60
    $skipped = $games.Count - $library.Count
    Write-SyncLog ("Synced $($result.games) games ($(@($missing).Count) new images)" + $(if ($skipped -gt 0) { "; $skipped Playnite games are not in Apollo yet" } else { '' }))
} catch {
    $detail = $_.Exception.Message
    if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $detail = $_.ErrorDetails.Message }
    Write-SyncLog "Sync failed: $detail"
    exit 1
} finally {
    $mutex.ReleaseMutex()
    $mutex.Dispose()
}
