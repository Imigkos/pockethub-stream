# Console home and automatic updates

## Controller

| Control | Action |
| --- | --- |
| D-pad / left stick | Move focus and scroll to focused settings |
| A | Select; open a text editor before typing |
| B | Hide the keyboard, close a dialog or return home |
| X on an Android app | Pin/unpin |
| Select / Menu on an Android app | Open app actions; touch users can hold the tile |
| L1 / R1 | Home / Apps; previous / next category in Settings |
| Y on Home / Apps | Quick menu |
| Start on Home / Apps | Settings |
| Left / right on volume or brightness | Adjust the selected control |

Device includes volume, optional global brightness, Wi-Fi, Bluetooth, display/refresh rate, sound, battery saver and storage. Brightness needs a one-time Android special-access grant. Controls reserved by Android open the corresponding system screen. No root or accessibility service is used.

Appearance includes Midnight, Glacier and Ember, a JPEG/PNG/WebP background picker (8 MiB maximum), saved artwork dimming (20–85%, left/right in five-percent steps or A for touch buttons), and reduced motion. Image changes are serialized so the latest requested action remains effective on disk and after restart. URLs, accounts, Playnite launcher and tokens are under Advanced. Upgrades keep the existing imported .art launcher and update read token; do not uninstall.

Pinned apps can be arranged under Appearance → Arrange pinned apps. Left/right moves the focused app and A moves it later; touch arrows work too. A–Z resets the order. The same saved order appears on Home and the Pinned shelf, without changing All apps or Recent ordering.

Select/Menu or a long press on an Android app opens its action menu. It can launch the app, pin/unpin it, adjust its pinned position or open Android's app details screen. Android still controls permission changes and uninstall/storage actions on that screen. X continues to toggle pinning directly. Closing a menu restores controller focus to the selected tile.

## PocketHub 0.3 library

Search matches names and packages regardless of case/accents and keeps the selected shelf's order. A search applies to that shelf; Clear search removes the filter. All/Pinned/Recent shelf selection survives activity recreation and app restarts. L2/R2 cycles shelves; both analog and button trigger reports are supported, with held-trigger repeat and duplicate driver reports suppressed.

App actions include Hide from PocketHub. Hiding removes that launcher entry from Home and all shelves while retaining its pin, order and launch history. Appearance > Hidden apps restores entries individually or together. This is a layout preference, not access control; apps remain installed and accessible through Android. The controller guide is available from Device or the Y quick menu.

The 0.3 release keeps the existing signing key and uses increasing version codes, so normal installation preserves settings.

## Automatic Home / Remote

Configure the home PC LAN address and remote PC Tailscale address under Advanced. A bare IP uses port 47989 and /serverinfo; complete URLs keep custom ports. Automatic checks the home streaming service, then an authenticated home UpSnap device record. The latter confirms home connectivity while the PC is asleep. Configure and sign in to the home UpSnap URL for that case.

If the home route cannot be confirmed within two seconds, select Remote. A single configured profile stays selected instead of choosing a blank address. Manual overrides remain available. Detection reads status only; it never toggles Tailscale, wakes or launches. Each wake attempt selects one route and holds it until completion/cancellation. Artemis selects the actual stream address for its paired host; configure both addresses there.

## One-time automatic publishing upgrade

Run on the Windows PC with Tailscale connected:

```powershell
& "C:\Users\ilias\Desktop\COde\pockethub\scripts\Configure-HserverUpdater.ps1" -EnableAutoPublish -KeepCurrentRelease
```

This keeps the published APK, private server tokens and phone settings. Enter the SSH password, then a fine-grained GitHub token restricted to Imigkos/pockethub with Actions: read-only at the hidden server prompt. The GitHub token stays in hserver's permission-restricted .env, never in the app, source or transfer archive.

Setup verifies GitHub Actions read access before replacing the saved automatic-publishing configuration. A permission, expiry or connection failure keeps the existing configuration. To replace a saved/revoked GitHub token, run the same helper with `-KeepCurrentRelease -ReplaceGithubToken`; enter its replacement only at the hidden server prompt.

For a status report that does not restart services or print saved tokens:

```powershell
& "C:\Users\ilias\Desktop\COde\pockethub\scripts\Get-HserverUpdaterStatus.ps1"
```

hserver checks successful main push builds every two minutes. It verifies GitHub's artifact digest, the release source/version/permanent-certificate metadata and APK hash before publishing through the existing atomic endpoint. CI checks the actual APK signing certificate; Android validates the downloaded APK package/version/signature again. Failed, preview, foreign, corrupt and older builds cannot replace the current APK. GitHub outages or expired credentials leave the existing release available.

The publisher also requires a successful native Console UI workflow for that exact commit/repository. Pending, failed or cancelled controller checks keep the current APK. When a workflow is rerun, its newest attempt decides eligibility. UI checks run for every code push so server/workflow-only commits also receive a complete gate.

The phone can check for updates on foreground (at most once per 30 minutes per app process), shows an update badge and release notes, and reports automatic publisher status under Updates. Android still requires installation confirmation. The service remains bound privately over Tailscale. Existing UpSnap configuration is unchanged.

## Checks

Domain/JVM checks cover route selection, time limits, cancellation, settings migration and themes. Service tests cover authentication, atomic publication, source/digest validation, token handling, ordering and archive bounds. Setup tests ensure exact payload contents and no APK/credentials in a service-only upgrade. Console UI checks inject native controller keys on an emulator and retain native screenshots for review. Completed run results belong in VERIFICATION.md; physical handheld/OEM behaviour still needs device testing.
