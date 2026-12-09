# PocketHub

Native Kotlin/Compose gaming launcher for an Android handheld, also usable on the POCO in landscape. Normal app first; eligible as a Home app only when you choose it in Android Settings.

The [roadmap to 1.0](docs/ROADMAP.md) covers handheld polish, migration, remote play, PC power controls and the release criteria.

Home is the only entry point for Playnite, Continue (your last emulated game), Browse apps and Emulation. There are no top tabs or global bumper shortcuts between sections. Battery and small menu/settings icons sit at the far right. Emulation opens a full-screen horizontal console picker with offline illustrations and Recently played first. Enter a console for a compact game list beside a larger screenshot preview. B returns through games, consoles and Home; Server/Local views, search, filters and per-console selection/scroll remain. Library setup and RetroArch cores live in Settings > Emulation.

Production updates use an optimized release build. See [launcher performance](docs/PERFORMANCE.md) for memory/cache behavior and the focused verification pipeline.

## Included

- Playnite-focused home with a large PC launch card, a Continue tile for the last emulated game, and Browse apps with an ordered Pinned shelf. X toggles pinning; Select/Menu or a long press opens app actions; L1/R1 jump by letter.
- Live foreground PC status, independently refreshed on return from Artemis; wake progress and Cancel/Retry stay separate. Battery percentage/charging and clock in the header.
- Automatic Home/Remote detection with manual overrides for LAN/Tailscale PC and UpSnap addresses, preserving existing settings and origin-bound sign-in tokens.
- Controller-first settings, quick menu and console navigation: D-pad/left stick, A/B/X/Y, Start and L1/R1, plus touch. Input handling runs only inside PocketHub.
- Midnight, Glacier, Ember and AMOLED (true black) themes, each with an accent for focus and a secondary colour for the current choice; see [themes](docs/THEMES.md). Optional background artwork with adjustable dimming, reduced motion and quiet navigation sounds with an Appearance mute switch.
- Device controls for media volume, optional brightness, keep awake and shortcuts to Android network/display/audio/power/storage settings. URLs and credentials live under Advanced.
- One imported `.art` game, an Artemis fallback, and a cancellable Wake & Play state machine.
- Tailscale connect/disconnect requests plus Open Tailscale. No claim that a request proves VPN connectivity.
- Configurable UpSnap wake or a fixed-target private bridge. Apollo readiness uses a valid GameStream `/serverinfo` response, not ping.
- Three isolated demo wake scenarios: already awake, waking then ready, and timeout.
- In-app APK checking/downloading/install handoff; optional private update/wake service and Windows publishing script.
- A curated Android library with name/package search, reversible hidden apps, remembered All/Pinned/Recent shelves, and L2/R2 shortcuts.
- A controller guide in Device settings and the quick menu, with live connected-device detection.
- A read-only connection report separates streaming readiness, UpSnap account/power status and updater access.
- Verified APK recovery after app restart; failed checks preserve pending installs, and saved downloads can be removed.

**Current release (0.7):** AMOLED theme, secondary theme colours, brief motion and the first batch of UI fixes, first shipped as 0.6.114. See the [changelog](CHANGELOG.md) for versioning and details.

**Previous verified build:** [PocketHub 0.6.112 APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48294989818/artifacts/16279977125), signed with the original permanent key. Home entry points replace top tabs; Emulation opens a full-screen illustrated console picker, then a compact game list beside a larger screenshot preview. B returns through games, consoles and Home. Unit tests, lint, signing/identity, production navigation and four focused functional checks passed. See [verification](docs/VERIFICATION.md). Install over the existing app or check Settings > Updates after hserver syncs.

## Build and install on the POCO

**No Android Studio needed with cloud builds:** open this project's [GitHub Actions](https://github.com/Imigkos/pockethub/actions), select **Android checks and APK**, and use **Run workflow**. Download the APK artifact from a successful run. `PocketHub-preview` is for testing with a temporary signing key; `PocketHub-installable` uses your permanent key after the optional one-time [signing setup](docs/CLOUD_BUILDS.md). Source commits to main and dedicated validation branches also trigger builds automatically.

For a local debug build instead:

1. Install [Android Studio](https://developer.android.com/studio). In SDK Manager install **Android SDK Platform 35**, **Build-Tools 34.0.0**, and **Platform-Tools**. Its bundled Java is usable; a separate JDK 17+ also works.
2. Enable Developer options and USB debugging on the POCO, connect it, and accept its authorization prompt. Keep your existing Home app selected.
3. From PowerShell in this project:

```powershell
.\scripts\Build.ps1 -Install
```

The script runs the core tests, Android unit tests, lint and debug build before installation. It finds the standard Android Studio Java/SDK locations; otherwise set `JAVA_HOME` and `ANDROID_HOME`. The APK is also copied to `dist/PocketHub-0.5.0.apk`. For multiple connected devices use `-Serial YOUR_DEVICE_SERIAL`.

Without USB, copy/download the first APK, open it on the phone and allow installation from the browser/file manager when Android asks. Later APKs can come through Pocket Hub itself.

## Try it now, without a server

Open Pocket Hub → Settings → leave Demo mode on → choose a scenario → Save settings → select the PC tile. Waking reaches a fake launch in about four seconds; timeout finishes in six seconds. Test Cancel and Retry. Open All Apps, use X or the app-actions menu to pin a tile, and launch it with networking off. Full steps: [testing](docs/TESTING.md).

## Connect your real setup

- **hserver / UpSnap:** prefilled as `http://100.96.25.125:8091`. This is the server, not the gaming PC.
- **Apollo:** enter its actual address in the Streaming service URL, normally `http://YOUR-PC-ADDRESS:47989/serverinfo`. This port/path is configurable.
- **Game:** export a real launcher `.art` file from Apollo/Artemis and import it through Settings. Artemis on the POCO is already paired, as reported by you. Pocket Hub passes the file unchanged to the verified upstream activity; it does not invent app IDs.
- **Wake:** sign in with an ordinary UpSnap user, load devices, select the actual Apollo device and save. Record the installed UpSnap version. This still needs live testing against that version.
- Turn Demo mode off and save. Tailscale → Connect sends the supported action; Open Tailscale lets you confirm the result. Pocket Hub never changes your VPN automatically.

Read [integrations](docs/INTEGRATIONS.md) for the exact upstream contracts and their limits.

## Update through the app

The private updater is deployed on hserver at port 8092. PocketHub retains its update URL and read token during normal app updates.

Automatic publishing pulls successful signed GitHub main builds after their matching controller checks pass. Setup and diagnostics are in [the server guide](docs/CONSOLE_UPDATE.md). The server checks every two minutes when enabled; the phone shows available updates and release notes.

On the phone: **Settings → Updates → Check for updates → Download update → Install update**. On the first in-app update Android asks you to allow PocketHub to install packages; return and tap Install again. Each installation requires Android confirmation. Connection addresses and read-token setup are under **Advanced → Update service**.

Keep the original signing key private and backed up. Standard local debug builds use `%USERPROFILE%\.android\debug.keystore`; losing/changing it prevents updates over the installed app. Cloud preview builds use temporary keys; cloud installable builds use your configured permanent key. Changing between different keys requires a one-time uninstall and loses that installation's settings. Normal updates using the same key preserve settings.

Metadata matching/scraping belongs to RomM. Cloud save sync, standalone-emulator adapters, SD cards, multi-disc installation and automatic default-Home switching remain outside this release.
