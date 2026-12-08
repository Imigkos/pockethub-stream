[CmdletBinding()]
param([ValidatePattern('^[a-zA-Z0-9._-]+@[a-zA-Z0-9.-]+$')][string]$Server = 'imigkos@100.96.25.125')
$ErrorActionPreference = 'Stop'
Get-Command ssh.exe -ErrorAction Stop | Out-Null
$statusScript = @'
set -eu
if [ ! -f "$HOME/pockethub-updater/compose.yaml" ]; then
  printf 'PocketHub updater is not installed at the expected location.\n'; exit 1
fi
cd "$HOME/pockethub-updater"
printf 'PocketHub updater containers\n'
docker compose -p pockethub-updater ps
docker compose -p pockethub-updater exec -T pockethub node --input-type=module -e '
const root="http://127.0.0.1:8092";
const headers={Authorization:`Bearer ${process.env.READ_TOKEN}`};
try {
  const health=await fetch(root+"/health", {signal:AbortSignal.timeout(5000)});
  console.log("Health HTTP: "+health.status);
  const manifest=await fetch(root+"/v1/update", {headers,signal:AbortSignal.timeout(5000)});
  console.log("Authenticated manifest HTTP: "+manifest.status);
  if(manifest.ok) {const meta=await manifest.json();console.log("Published APK: "+meta.versionName+" (code "+meta.versionCode+")");}
  const publisher=await fetch(root+"/v1/publishing", {headers,signal:AbortSignal.timeout(5000)});
  if(publisher.ok) {
    const state=await publisher.json();
    console.log("Automatic publishing: "+(state.enabled ? "enabled" : "disabled"));
    console.log("Last GitHub check: "+(state.lastChecked || "not checked yet"));
    console.log("GitHub sync: "+(state.error || "no reported error"));
  } else console.log("Publishing status HTTP: "+publisher.status+" (older services may not provide it)");
} catch {console.log("Could not read the running updater. Inspect container status above.");process.exitCode=1;}
'
'@
$encodedScript = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($statusScript))
Write-Output 'Reading updater status over SSH. No service changes or credentials are printed.'
& ssh.exe -t $Server "printf '%s' '$encodedScript' | base64 --decode | bash"
if ($LASTEXITCODE -ne 0) { throw 'Updater status check did not finish. The output above contains no saved tokens.' }
