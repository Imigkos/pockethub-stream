$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$tokens = $null
$errors = $null
[System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'Configure-HserverUpdater.ps1'), [ref]$tokens, [ref]$errors) | Out-Null
if ($errors.Count) { throw ($errors | Out-String) }
[System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'Get-HserverUpdaterStatus.ps1'), [ref]$tokens, [ref]$errors) | Out-Null
if ($errors.Count) { throw ($errors | Out-String) }
$fixture = Join-Path $projectRoot ('.tools/setup-test-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $fixture -Force | Out-Null
# Harmless container bytes for packaging only, never published or installed.
$zipPath = Join-Path $fixture 'fixture.zip'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open($zipPath, [IO.Compression.ZipArchiveMode]::Create)
try {
    $stream = $zip.CreateEntry('app-debug.apk').Open()
    try { $stream.Write([byte[]](80,75,3,4,0,0,0,0), 0, 8) } finally { $stream.Dispose() }
} finally { $zip.Dispose() }
$metaPath = Join-Path $fixture 'release.json'
$meta = @{ version = '0.1.7'; version_code = 701; sha256 = (Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant() }
$meta | ConvertTo-Json | Set-Content -LiteralPath $metaPath -Encoding utf8
# On Linux supply the Windows command names used by the desktop setup helper.
if ($PSVersionTable.Platform -eq 'Unix') {
    foreach ($name in @('tar','ssh','scp')) { Set-Alias -Name ($name + '.exe') -Value $name -Scope Global }
}
$missingLinkRejected = $false
try { & (Join-Path $PSScriptRoot 'Configure-HserverUpdater.ps1') -ReleaseMetadata $metaPath -PrepareOnly }
catch { if ($_.Exception.Message -like '*No direct APK transfer link*') { $missingLinkRejected = $true } else { throw } }
if (-not $missingLinkRejected) { throw 'Missing direct transfer metadata did not provide an offline ZIP instruction' }
$output = @(& (Join-Path $PSScriptRoot 'Configure-HserverUpdater.ps1') -ArtifactZip $zipPath -ReleaseMetadata $metaPath -PrepareOnly)
$bundleLine = @($output | Where-Object { $_ -like 'Prepared bundle: *' })
if ($bundleLine.Count -ne 1) { throw 'Missing setup bundle receipt' }
$bundle = $bundleLine[0].Substring('Prepared bundle: '.Length)
$entries = @(& tar.exe -tzf $bundle)
if ($LASTEXITCODE -ne 0) { throw 'Unreadable setup archive' }
$expected = @('server.mjs','auto-publisher.mjs','artifact.mjs','library.mjs','package.json','Dockerfile','compose.yaml','install.sh','github-check.sh','seed.apk','seed-release.json')
if (@(Compare-Object $entries $expected).Count) { throw 'Unexpected bundle contents (possibly private files)' }
$manifest = ((& tar.exe -xOzf $bundle seed-release.json) -join "`n") | ConvertFrom-Json
if ($manifest.versionCode -ne 701 -or $manifest.versionName -ne '0.1.7' -or $manifest.sha256 -notmatch '^[a-f0-9]{64}$') { throw 'Seed release metadata differs from verified input' }
$meta.sha256 = '0' * 64
$meta | ConvertTo-Json | Set-Content -LiteralPath $metaPath -Encoding utf8
$rejected = $false
try { & (Join-Path $PSScriptRoot 'Configure-HserverUpdater.ps1') -ArtifactZip $zipPath -ReleaseMetadata $metaPath -PrepareOnly }
catch { if ($_.Exception.Message -like '*checksum*') { $rejected = $true } else { throw } }
if (-not $rejected) { throw 'An unverified APK artifact was accepted' }
$upgrade = @(& (Join-Path $PSScriptRoot 'Configure-HserverUpdater.ps1') -KeepCurrentRelease -EnableAutoPublish -PrepareOnly -ReleaseMetadata (Join-Path $fixture 'missing.json'))
$upgradePath = @($upgrade | Where-Object { $_ -like 'Prepared bundle: *' })[0].Substring('Prepared bundle: '.Length)
$upgradeEntries = @(& tar.exe -tzf $upgradePath)
if (@(Compare-Object $upgradeEntries @('server.mjs','auto-publisher.mjs','artifact.mjs','library.mjs','package.json','Dockerfile','compose.yaml','install.sh','github-check.sh')).Count) { throw 'Service-only upgrade included an APK, token or unexpected file' }
Write-Output 'PASS: syntax, exact payload contents, release metadata and artifact checksum rejection; no SSH or deployment.'
