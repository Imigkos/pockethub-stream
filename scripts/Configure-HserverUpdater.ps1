[CmdletBinding()]
param(
    [ValidatePattern('^[a-zA-Z0-9._-]+@[a-zA-Z0-9.-]+$')][string]$Server = 'imigkos@100.96.25.125',
    [string]$ArtifactZip,
    [string]$ReleaseMetadata,
    [switch]$EnableAutoPublish,
    [switch]$ReplaceGithubToken,
    [switch]$KeepCurrentRelease,
    [switch]$ShowLibraryToken,
    [switch]$PrepareOnly
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
foreach ($toolName in @('tar.exe', 'ssh.exe', 'scp.exe')) { Get-Command $toolName -ErrorAction Stop | Out-Null }
$setupId = 'pockethub-updater-setup-' + [Guid]::NewGuid().ToString('N')
$stage = Join-Path $projectRoot ('.tools\' + $setupId)
New-Item -ItemType Directory -Path $stage | Out-Null
if (-not $KeepCurrentRelease) {
if (-not $ReleaseMetadata) { $ReleaseMetadata = Join-Path $projectRoot '.tools\updater-release.json' }
if (-not (Test-Path -LiteralPath $ReleaseMetadata -PathType Leaf)) { throw 'Release metadata is missing. Use -KeepCurrentRelease for a service-only upgrade; manual APK publication needs metadata from a verified build.' }
$release = Get-Content -LiteralPath $ReleaseMetadata -Raw | ConvertFrom-Json
if ($release.version -notmatch '^[0-9]+\.[0-9]+\.[0-9]+$' -or $release.sha256 -notmatch '^[a-f0-9]{64}$' -or
    ($release.version_code -isnot [long] -and $release.version_code -isnot [int])) { throw 'Invalid release metadata' }
if ($release.version_code -lt 1 -or $release.version_code -gt 2100000000) { throw 'Invalid APK version code' }
if ($ArtifactZip) { $zipPath = (Resolve-Path -LiteralPath $ArtifactZip).Path }
else {
    if ([string]::IsNullOrWhiteSpace([string]$release.download_url)) {
        throw "Download the verified $($release.version) PocketHub-installable artifact ZIP from GitHub Actions, then run again with -ArtifactZip PATH-TO-ZIP. No direct APK transfer link is available."
    }
    $downloadUri = [Uri]$release.download_url
    if ($downloadUri.Scheme -ne 'https' -or $downloadUri.Host -notmatch '^sdmntpr[^.]*\.oaiusercontent\.com$') { throw 'Unexpected APK transfer host' }
    $zipPath = Join-Path $stage 'release.zip'
    try { Invoke-WebRequest -Uri $downloadUri.AbsoluteUri -OutFile $zipPath -MaximumRedirection 0 -TimeoutSec 120 -ErrorAction Stop }
    catch { throw "APK download failed or its temporary link expired. Download the verified $($release.version) artifact ZIP from GitHub and run again with -ArtifactZip PATH-TO-ZIP. No token or download URL was printed." }
}
if ((Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $release.sha256) { throw 'APK artifact checksum does not match the verified cloud build' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead($zipPath)
$embedded = $null
try {
    $entries = @($archive.Entries | Where-Object { $_.FullName -eq 'app-debug.apk' })
    if ($entries.Count -ne 1 -or $entries[0].Length -lt 4 -or $entries[0].Length -gt 157286400) { throw 'Expected one installable app-debug.apk in the artifact' }
    $inputStream = $entries[0].Open()
    try {
        $outputStream = [IO.File]::Open((Join-Path $stage 'seed.apk'), [IO.FileMode]::CreateNew)
        try { $inputStream.CopyTo($outputStream) } finally { $outputStream.Dispose() }
    } finally { $inputStream.Dispose() }
    $manifests = @($archive.Entries | Where-Object { $_.FullName -eq 'release.json' })
    if ($manifests.Count -gt 1) { throw 'Duplicate release manifests' }
    if ($manifests.Count -eq 1) {
        if ($manifests[0].Length -gt 16384) { throw 'Release manifest is too large' }
        $reader = New-Object IO.StreamReader($manifests[0].Open())
        try { $embedded = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
    }
} finally { $archive.Dispose() }
$seed = Join-Path $stage 'seed.apk'
$apkHash = (Get-FileHash -LiteralPath $seed -Algorithm SHA256).Hash.ToLowerInvariant()
if ($embedded -and ($embedded.sha256 -ne $apkHash -or $embedded.versionCode -ne $release.version_code -or $embedded.versionName -ne $release.version -or
    $embedded.signingCertSha256 -ne '106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463' -or $embedded.permanentlySigned -ne $true)) { throw 'Embedded APK release metadata does not match the verified build' }
}
foreach ($name in @('server.mjs', 'auto-publisher.mjs', 'artifact.mjs', 'library.mjs', 'package.json', 'Dockerfile', 'compose.yaml')) {
    Copy-Item -LiteralPath (Join-Path $projectRoot ('bridge\' + $name)) -Destination (Join-Path $stage $name)
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Install-HserverUpdater.sh') -Destination (Join-Path $stage 'install.sh')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Check-GitHubAccess.sh') -Destination (Join-Path $stage 'github-check.sh')
if (-not $KeepCurrentRelease) {
$utf8 = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $stage 'seed-release.json'), (@{
    versionCode = [long]$release.version_code; versionName = $release.version; sha256 = $apkHash
    changelog = if ($embedded) { $embedded.changelog } else { '' }
    commit = if ($embedded) { $embedded.commit } else { '' }
} | ConvertTo-Json -Compress), $utf8)
}
$bundle = Join-Path (Split-Path -Parent $stage) ($setupId + '.tar.gz')
# Only these reviewed payload files enter the archive. No keys, tokens or local settings.
$payload = @('server.mjs','auto-publisher.mjs','artifact.mjs','library.mjs','package.json','Dockerfile','compose.yaml','install.sh','github-check.sh')
if (-not $KeepCurrentRelease) { $payload += @('seed.apk','seed-release.json') }
& tar.exe -czf $bundle -C $stage @payload
if ($LASTEXITCODE -ne 0) { throw 'Could not package the updater' }
if ($KeepCurrentRelease) { Write-Output "Prepared service upgrade; keeping the published APK." }
else { Write-Output "Prepared verified APK $($release.version) (code $($release.version_code))." }
if ($PrepareOnly) { Write-Output "Prepared bundle: $bundle"; return }
Write-Output "Connecting to $Server. Enter the hserver SSH password when asked."
$remoteArchive = $setupId + '.tar.gz'
& scp.exe $bundle "${Server}:$remoteArchive"
if ($LASTEXITCODE -ne 0) { throw 'Transfer failed. Nothing was deployed.' }
# Names contain only generated ASCII letters/digits/hyphens, never user-supplied shell text.
$remoteCommand = "set -eu; umask 077; mkdir '$setupId'; tar -xzf '$remoteArchive' -C '$setupId'; bash '$setupId/install.sh'"
if ($ReplaceGithubToken) { $remoteCommand += ' auto-refresh' }
elseif ($EnableAutoPublish) { $remoteCommand += ' auto' }
if ($ShowLibraryToken) { $remoteCommand += ' library' }
& ssh.exe -t $Server $remoteCommand
if ($LASTEXITCODE -ne 0) { throw 'Server setup did not finish. Keep the output above; do not enter phone settings until it reports VERIFIED.' }
Write-Output 'Enter the printed update URL and READ TOKEN in PocketHub Settings, save, then check for updates.'
