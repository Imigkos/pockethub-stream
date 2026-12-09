# Updates

PocketHub updates itself from a small private service on your home server. The service lives in [`bridge/`](../bridge/README.md). It stores the latest APK, and PocketHub checks it, downloads the APK, verifies it and hands it to Android's installer. Android still asks you to confirm every install.

## On the handheld

1. Open **Settings > Advanced > Update service**. Enter the service URL, for example `http://192.168.1.20:8092`, and the service's **read token**. Save with Start.
2. Open **Settings > Updates > Check for updates**. If a newer build is there, PocketHub shows its version and release notes. Choose **Download update**, then **Install update**.
3. The first time, Android asks you to allow PocketHub to install apps. Allow it, come back and press Install again.

PocketHub also checks when it comes to the foreground (at most every 30 minutes) and shows a badge when an update is waiting. Before offering an install it checks the APK's size, hash, package name, version and signing certificate. A verified download survives an app restart, and you can remove it from Updates.

Updates keep your settings, pins, tokens and imported launcher. Never uninstall to update: that wipes them. An APK signed with a different key can't install over the existing app.

## On the server

Deploy the service by following [the bridge guide](../bridge/README.md). In short: copy `bridge/` to the server, create `.env` from `.env.example` with a private bind address and three separately generated tokens, then `docker compose up -d --build`.

| Token | Who has it | What it allows |
| --- | --- | --- |
| `READ_TOKEN` | The handheld | Check for and download updates |
| `PUBLISH_TOKEN` | Whoever publishes builds | Upload a new APK |
| `WAKE_TOKEN` | The handheld, only if you use bridge wake | Wake the one configured PC |

## Publishing a build

**By hand**, from a PC with PowerShell:

```powershell
.\scripts\Publish-Update.ps1 -Apk path\to\app.apk -VersionCode 13001 -VersionName 0.9.130 -Url http://192.168.1.20:8092
```

It prompts for the publish token. The service only accepts a higher version code than the current one.

**Automatically**, the service can pull new builds from GitHub Actions. Set these in its `.env`:

```
AUTO_PUBLISH_ENABLED=true
GITHUB_REPOSITORY=owner/pockethub
GITHUB_BRANCH=main
GITHUB_READ_TOKEN=...   # fine-grained token: this repository only, Actions read-only
AUTO_PUBLISH_INTERVAL=120
```

Every two minutes it looks for the newest successful **Android checks and APK** run on `main` that was started by a push. It publishes that build only if every **Console UI gate** job in that run passed (builds from before December 2026 used a separate **Console UI checks** workflow, which it still accepts). It then checks GitHub's artifact digest, the release's source, version and signing-certificate metadata, and the APK hash. Failed, preview, foreign or older builds never replace the current APK, and a GitHub outage or expired token leaves the current release in place. The GitHub token stays on the server and never goes on the handheld.

The release notes shown on the handheld come from [`release-notes.md`](../release-notes.md) in the build that was published.
