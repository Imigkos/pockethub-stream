[CmdletBinding()]
param([ValidatePattern('^[a-zA-Z0-9._-]+@[a-zA-Z0-9.-]+$')][string]$Server = 'imigkos@100.96.25.125')
$ErrorActionPreference = 'Stop'
Write-Output 'Reading RomM status. No service changes or credentials are printed.'
& ssh.exe $Server 'cd ~/pockethub-romm && docker compose ps && curl --silent --output /dev/null --write-out "RomM API HTTP: %{http_code}\n" --max-time 10 http://100.96.25.125:8093/openapi.json'
if ($LASTEXITCODE -ne 0) { throw 'Could not read RomM status.' }
