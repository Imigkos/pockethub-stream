# Pocket Hub · v0.1

Native Kotlin/Compose gaming launcher for an Android handheld, also usable on the POCO in landscape. Normal app first; eligible as a Home app only when you choose it in Android Settings.

## Included

- Favorites and All Apps, real installed app icons/launching, persistent pins (long press or controller X).
- D-pad, left stick, A/Enter, B/Back and touch. Input handling runs only inside Pocket Hub.
- One imported `.art` game, an Artemis fallback, and a cancellable Wake & Play state machine.
- Tailscale connect/disconnect requests plus Open Tailscale. No claim that a request proves VPN connectivity.
- Configurable UpSnap wake or a fixed-target private bridge. Apollo readiness uses a valid GameStream `/serverinfo` response, not ping.
- Three isolated demo wake scenarios: already awake, waking then ready, and timeout.
- In-app APK checking/downloading/install handoff; optional private update/wake service and Windows publishing script.

**Current verification:** the [permanently signed 0.1.5 cloud build passed](https://github.com/Imigkos/pockethub/actions/runs/47909149906), including all 18 Kotlin tests, Android lint/compilation/APK generation, APK certificate verification, and 10 private-service tests in both in-process and real HTTP modes. [Download the installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47909149906/artifacts/16099218714). Uninstall the temporary preview once before this first permanent installation; later same-key updates preserve data. POCO/MANGMI runtime, real `.art` handoff, live UpSnap and in-app installation still need device tests. No hserver/Apollo changes were made. See [verification](docs/VERIFICATION.md).

## Build and install on the POCO

**No Android Studio needed with cloud builds:** open this project's [GitHub Actions](https://github.com/Imigkos/pockethub/actions), select **Android checks and APK**, and use **Run workflow**. Download the APK artifact from a successful run. `PocketHub-preview` is for testing with a temporary signing key; `PocketHub-installable` uses your permanent key after the optional one-time [signing setup](docs/CLOUD_BUILDS.md). New source commits also trigger builds automatically.

For a local build instead:

1. Install [Android Studio](https://developer.android.com/studio). In SDK Manager install **Android SDK Platform 35**, **Build-Tools 34.0.0**, and **Platform-Tools**. Its bundled Java is usable; a separate JDK 17+ also works.
2. Enable Developer options and USB debugging on the POCO, connect it, and accept its authorization prompt. Keep your existing Home app selected.
3. From PowerShell in this project:

```powershell
.\scripts\Build.ps1 -Install
```

The script runs the core tests, Android unit tests, lint and debug build before installation. It finds the standard Android Studio Java/SDK locations; otherwise set `JAVA_HOME` and `ANDROID_HOME`. The APK is also copied to `dist/PocketHub-0.1.0.apk`. For multiple connected devices use `-Serial YOUR_DEVICE_SERIAL`.

Without USB, copy/download the first APK, open it on the phone and allow installation from the browser/file manager when Android asks. Later APKs can come through Pocket Hub itself.

## Try it now, without a server

Open Pocket Hub → Settings → leave Demo mode on → choose a scenario → Save settings → select the PC tile. Waking reaches a fake launch in about four seconds; timeout finishes in six seconds. Test Cancel and Retry. Open All Apps, hold an app tile to pin it, and launch it with networking off. Full steps: [testing](docs/TESTING.md).

## Connect your real setup

- **hserver / UpSnap:** prefilled as `http://100.96.25.125:8091`. This is the server, not the gaming PC.
- **Apollo:** enter its actual address in the Streaming service URL, normally `http://YOUR-PC-ADDRESS:47989/serverinfo`. This port/path is configurable.
- **Game:** export a real launcher `.art` file from Apollo/Artemis and import it through Settings. Artemis on the POCO is already paired, as reported by you. Pocket Hub passes the file unchanged to the verified upstream activity; it does not invent app IDs.
- **Wake:** sign in with an ordinary UpSnap user, load devices, select the actual Apollo device and save. Record the installed UpSnap version. This still needs live testing against that version.
- Turn Demo mode off and save. Tailscale → Connect sends the supported action; Open Tailscale lets you confirm the result. Pocket Hub never changes your VPN automatically.

Read [integrations](docs/INTEGRATIONS.md) for the exact upstream contracts and their limits.

## Update through the app

The optional service in [bridge](bridge/README.md) must first be reviewed and deployed on hserver. **It has not been deployed.** Configure its private URL and **read** token in Pocket Hub and save. Build and publish the next version from the same signing setup:

```powershell
.\scripts\Build.ps1 -VersionCode 2 -VersionName 0.1.1 -Publish -UpdateUrl http://100.96.25.125:8092
```

Enter the separate publish token when prompted. On the phone: **Settings → Check for updates → Download update → Install update**. On the first in-app update Android asks you to allow Pocket Hub to install packages; return and tap Install again. Each installation requires Android confirmation. No file transfer is needed.

Keep the original signing key private and backed up. Standard local debug builds use `%USERPROFILE%\.android\debug.keystore`; losing/changing it prevents updates over the installed app. Cloud preview builds use temporary keys; cloud installable builds use your configured permanent key. Changing between different keys requires a one-time uninstall and loses that installation's settings. Normal updates using the same key preserve settings.

RomM, save sync, artwork scraping, streaming implementation and automatic default-Home switching are outside v0.1.
