$ErrorActionPreference = 'Stop'
foreach ($name in @('Configure-HserverRomm.ps1','Get-HserverRommStatus.ps1')) {
    $tokens = $null; $errors = $null
    [System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot $name), [ref]$tokens, [ref]$errors) | Out-Null
    if ($errors.Count) { throw ($errors | Out-String) }
}
$output = @(& (Join-Path $PSScriptRoot 'Configure-HserverRomm.ps1') -PrepareOnly)
$receipt = @($output | Where-Object { $_ -like 'Prepared bundle: *' })
if ($receipt.Count -ne 1) { throw 'Missing setup receipt' }
$bundle = $receipt[0].Substring('Prepared bundle: '.Length)
$tarTool = if (Get-Command tar.exe -ErrorAction SilentlyContinue) { 'tar.exe' } else { 'tar' }
$entries = @(& $tarTool -tzf $bundle)
if ($LASTEXITCODE -ne 0 -or @(Compare-Object $entries @('compose.yaml','config.yml','install.sh')).Count) { throw 'Unexpected RomM payload' }
$compose = (& $tarTool -xOzf $bundle compose.yaml) -join "`n"
if ($compose -notmatch 'rommapp/romm:5.5.2' -or $compose -notmatch 'ROMM_BIND_IP' -or $compose -match '8092') { throw 'Unexpected service image or binding' }
Write-Output 'PASS: PowerShell syntax, exact payload allowlist, pinned RomM and isolated port; no SSH or deployment.'
