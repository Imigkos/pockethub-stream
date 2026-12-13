# Building

PocketHub Stream is a Kotlin and Jetpack Compose app for Android 8.0 (API 26) and later, targeting API 35. The repository has four parts:

| Folder | What it is |
| --- | --- |
| `app/` | The Android launcher |
| `core/` | Plain Kotlin logic: wake flow, routing, protocol parsing, status |
| `stream/` | The stream client (Java and native code) |
| `bridge/` | The Node.js home service: stream stats and wake |

Inside `app/`, `HubViewModel` only connects the screens to the rest. What Home does lives in plain-Kotlin controllers under `controller/`: PC status, Wake & Play, Wake and Sleep, the game running on the PC, the PC game list, the connection check and updates. They reach Apollo, UpSnap and the bridge through small interfaces (`PcLinks`, `PcHost`, `UpdateSource`, `Credentials`), so their unit tests use fakes instead of a PC. A network monitor tells them when the handheld is offline; they then send nothing and say so.

## Cloud builds (no Android Studio needed)

Every pull request and every push to `main` runs the **Android** workflow. Its jobs run side by side and take a few minutes:

| Job | What it checks |
| --- | --- |
| **Unit tests** | `:core:test` and `:app:testReleaseUnitTest`. The run summary has a table per module and lists any failed test. |
| **Lint and release build** | Android lint and the optimised release build. The summary shows the APK size against the latest release; the R8 mapping and the list of removed code are kept with the run. |
| **Static analysis** | detekt on core and the app's non-UI code (see below). |
| **Workflow and script checks** | The Gradle wrapper's checksum, actionlint on the workflows, ShellCheck on `scripts/*.sh` and the tests of the CI scripts. |

Pull requests that change the app, the stream client or their build also run the **Console UI gate** and the **Stream trial** on an emulator, so a broken screen or stream shows up before merging. Changes that can't affect the APK (Markdown, `docs/`, `bridge/`, `romm/` and the server scripts) skip the workflow.

Releases are started by hand with **Run workflow** on `main`; see [Updates](UPDATES.md#publishing-a-release). That run does every check above, the console UI gate, a 60-second stream trial against Sunshine, and a smoke test of the signed release APK.

The shipped APK contains arm64 native code only, for the Pocket Max. Emulator builds add `-PpocketAbis=x86_64`.

### Permanent signing key

Android only installs an update over an app signed with the same key, so create one key and keep it forever:

1. Generate a password-protected PKCS#12 keystore, for example with `keytool -genkeypair -storetype PKCS12 -keyalg RSA -keysize 3072 -validity 10000 -keystore pockethub.p12 -alias pockethub`.
2. In the repository, open **Settings > Secrets and variables > Actions** and add `POCKET_KEYSTORE_BASE64` (the keystore file, base64-encoded) and `POCKET_KEYSTORE_PASSWORD`.
3. Releases can now be published. The key is restored only into the runner's temporary folder and removed afterwards; it's never uploaded as an artifact.

Back up the keystore and password somewhere private. Never commit them. If you lose the key, the next install needs an uninstall, which wipes PocketHub's settings.

## Local builds

Install [Android Studio](https://developer.android.com/studio) (or JDK 17+ and the Android SDK) with **Android SDK Platform 35**, **Build-Tools 34.0.0** and **Platform-Tools**. Then:

```sh
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`bash scripts/Run-Detekt.sh` runs the static analysis; it downloads detekt's command-line tool once.

On Windows, `scripts/Build.ps1 -Install` runs the same checks, builds and installs over USB. A local debug build is signed with your machine's debug key, so it can't update a cloud-signed install (or the other way round) without uninstalling first.

## Versions

Versions are `MAJOR.MINOR.BUILD`, for example `0.9.130`. The series (`0.9`) is `RELEASE_SERIES` in `.github/workflows/android.yml`. The build number is the Actions run number, and the version code is `run × 100 + attempt`, so every build installs over the previous one. Bump the series for a release that adds something visible; fixes ship as new builds in the current series.

## Tests

| Command | What it covers |
| --- | --- |
| `./gradlew :core:test` | Wake state machine, routing, timeouts, cancellation, `.art` and `/serverinfo` parsing, private-network policy |
| `./gradlew :app:testDebugUnitTest` | Settings, themes, shelves, RomM client, PC library, downloads, update verification, the UpSnap, Apollo and bridge clients, private-network HTTP, stream stats, and every controller behind Home (offline, demo, failures, polling, cancellation) |
| `bash scripts/Run-Detekt.sh` | Static analysis for bug-prone Kotlin: coroutines, exception handling, likely bugs, empty blocks. Style is left to review. Rules are in `config/detekt/detekt.yml`; `config/detekt/baseline.xml` lists the existing findings in the GBA and RomM code. |
| `node --test scripts/test/*.test.mjs` | The CI scripts, such as the test summary |
| `node --test bridge/test/*.test.mjs` | Home service: stream stats, wake (Node 22+, no npm packages) |

Set `POCKET_TEST_HTTP=true` to also run the service tests over real HTTP.

GitHub Actions also runs, only when their files change:

- **RomM server checks**: boots the pinned RomM stack and exercises pairing and the catalogue API.
- **Home service checks**: the bridge service on the home server.
