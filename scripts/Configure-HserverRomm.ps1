[CmdletBinding()]
param(
    [ValidatePattern('^[a-zA-Z0-9._-]+@[a-zA-Z0-9.-]+$')][string]$Server = 'imigkos@100.96.25.125',
    [switch]$PrepareOnly
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$tarTool = if (Get-Command tar.exe -ErrorAction SilentlyContinue) { 'tar.exe' } else { 'tar' }
Get-Command $tarTool -ErrorAction Stop | Out-Null
$setupId = 'pockethub-romm-setup-' + [Guid]::NewGuid().ToString('N')
$stage = Join-Path $projectRoot ('.tools/' + $setupId)
New-Item -ItemType Directory -Path $stage | Out-Null
Copy-Item -LiteralPath (Join-Path $projectRoot 'romm/compose.yaml') -Destination (Join-Path $stage 'compose.yaml')
Copy-Item -LiteralPath (Join-Path $projectRoot 'romm/config.yml') -Destination (Join-Path $stage 'config.yml')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Install-HserverRomm.sh') -Destination (Join-Path $stage 'install.sh')
$bundle = Join-Path (Split-Path -Parent $stage) ($setupId + '.tar.gz')
# Exact allowlist: no credentials, ROMs, saves or local configuration enter this archive.
& $tarTool -czf $bundle -C $stage compose.yaml config.yml install.sh
if ($LASTEXITCODE -ne 0) { throw 'Could not package RomM setup.' }
Write-Output "Prepared bundle: $bundle"
if ($PrepareOnly) { return }
$sshTool = if (Get-Command ssh.exe -ErrorAction SilentlyContinue) { 'ssh.exe' } else { 'ssh' }
$scpTool = if (Get-Command scp.exe -ErrorAction SilentlyContinue) { 'scp.exe' } else { 'scp' }
Get-Command $sshTool, $scpTool -ErrorAction Stop | Out-Null
Write-Output "Connecting to $Server. Enter the hserver SSH password when asked."
$remoteArchive = $setupId + '.tar.gz'
& $scpTool $bundle "${Server}:$remoteArchive"
if ($LASTEXITCODE -ne 0) { throw 'Transfer failed. No service changes were made.' }
# Remote shell paths contain generated ASCII only.
& $sshTool -t $Server "set -eu; umask 077; mkdir '$setupId'; tar -xzf '$remoteArchive' -C '$setupId'; bash '$setupId/install.sh'"
if ($LASTEXITCODE -ne 0) { throw 'RomM setup did not finish. Send the error without credentials.' }
