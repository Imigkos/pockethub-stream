[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Apk,
    [Parameter(Mandatory)][ValidateRange(1, 2100000000)][int]$VersionCode,
    [Parameter(Mandatory)][ValidatePattern('^[0-9A-Za-z][0-9A-Za-z._+-]{0,63}$')][string]$VersionName,
    [Parameter(Mandatory)][string]$Url,
    [System.Security.SecureString]$PublishToken
)
$ErrorActionPreference = 'Stop'
$resolvedApk = (Resolve-Path -LiteralPath $Apk).Path
if (-not (Test-Path -LiteralPath $resolvedApk -PathType Leaf)) { throw 'APK not found' }
$uri = [Uri]$Url
if ($uri.Scheme -notin @('http','https') -or $uri.UserInfo -or $uri.Query -or $uri.Fragment) { throw 'Use a private http:// or https:// service URL without credentials or query strings.' }
$addresses = [Net.Dns]::GetHostAddresses($uri.DnsSafeHost)
foreach ($address in $addresses) {
    $bytes = $address.GetAddressBytes()
    $private = [Net.IPAddress]::IsLoopback($address) -or $address.IsIPv6LinkLocal -or $address.IsIPv6SiteLocal
    if ($bytes.Length -eq 4) {
        $private = $private -or $bytes[0] -eq 10 -or ($bytes[0] -eq 192 -and $bytes[1] -eq 168) -or ($bytes[0] -eq 172 -and $bytes[1] -ge 16 -and $bytes[1] -le 31) -or ($bytes[0] -eq 100 -and $bytes[1] -ge 64 -and $bytes[1] -le 127)
    } else { $private = $private -or (($bytes[0] -band 254) -eq 252) }
    if (-not $private) { throw 'The update service must resolve only to LAN/Tailscale addresses.' }
}
if (-not $PublishToken) { $PublishToken = Read-Host 'Private publish token (never use the phone read token)' -AsSecureString }
$tokenPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($PublishToken)
try {
    $tokenText = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($tokenPointer)
    $headers = @{ Authorization = "Bearer $tokenText"; 'X-Version-Code' = "$VersionCode"; 'X-Version-Name' = $VersionName }
    $result = Invoke-RestMethod -Uri ($Url.TrimEnd('/') + '/v1/apk') -Method Put -Headers $headers -InFile $resolvedApk -ContentType 'application/vnd.android.package-archive' -MaximumRedirection 0 -TimeoutSec 120
    Write-Output "Published $($result.versionName) (code $($result.versionCode)). On the phone: Settings > Check for updates."
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($tokenPointer)
    $tokenText = $null
    $headers = $null
}
