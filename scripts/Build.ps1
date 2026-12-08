[CmdletBinding()]
param(
    [ValidateRange(1, 2100000000)][int]$VersionCode = 1,
    [ValidatePattern('^[0-9A-Za-z][0-9A-Za-z._+-]{0,63}$')][string]$VersionName = '0.3.0',
    [switch]$Install,
    [string]$Serial,
    [switch]$Publish,
    [string]$UpdateUrl
)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
if (-not $env:JAVA_HOME) {
    $studioJava = 'C:\Program Files\Android\Android Studio\jbr'
    if (Test-Path -LiteralPath (Join-Path $studioJava 'bin\java.exe')) { $env:JAVA_HOME = $studioJava }
}
if (-not $env:JAVA_HOME -and -not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw 'Install Android Studio (includes Java), open its SDK Manager, install Android SDK Platform 35 and Build-Tools 34.0.0, then run this script again.'
}
if (-not $env:ANDROID_HOME) {
    $candidateSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path -LiteralPath $candidateSdk) { $env:ANDROID_HOME = $candidateSdk }
}
if (-not $env:ANDROID_HOME -and -not (Test-Path -LiteralPath 'local.properties')) { throw 'Set ANDROID_HOME to your Android SDK folder, or set sdk.dir in local.properties.' }
& .\gradlew.bat ':core:test' ':app:testDebugUnitTest' ':app:lintDebug' ':app:assembleDebug' "-PpocketVersionCode=$VersionCode" "-PpocketVersionName=$VersionName"
if ($LASTEXITCODE -ne 0) { throw 'Android build or checks failed. No APK will be installed or published.' }
New-Item -ItemType Directory -Force -Path 'dist' | Out-Null
$apk = Join-Path (Get-Location) "dist\PocketHub-$VersionName.apk"
Copy-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk' -Destination $apk
Write-Output "Built: $apk"
if ($Install) {
    $adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' } else { (Get-Command adb -ErrorAction Stop).Source }
    $adbArgs = @()
    if ($Serial) { $adbArgs += @('-s', $Serial) }
    & $adb @adbArgs install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'ADB installation failed. Check USB/wireless debugging and device authorization.' }
}
if ($Publish) {
    if (-not $UpdateUrl) { throw 'Pass -UpdateUrl for your private hserver update service.' }
    & (Join-Path $PSScriptRoot 'Publish-Update.ps1') -Apk $apk -VersionCode $VersionCode -VersionName $VersionName -Url $UpdateUrl
}
