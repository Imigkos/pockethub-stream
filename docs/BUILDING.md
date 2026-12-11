# Building

PocketHub Stream is a Kotlin and Jetpack Compose app for Android 8.0 (API 26) and later, targeting API 35. The repository has four parts:

| Folder | What it is |
| --- | --- |
| `app/` | The Android launcher |
| `core/` | Plain Kotlin logic: wake flow, routing, protocol parsing, status |
| `stream/` | The stream client (Java and native code) |
| `bridge/` | The Node.js home service: Playnite library, stream stats, wake |

## Cloud builds (no Android Studio needed)

Every pull request and every push to `main` runs the **Android** workflow's **Build and test** job: unit tests, lint and the optimised release build, in a few minutes and without an emulator. The run summary shows the APK size. Changes that can't affect the APK (Markdown, `docs/`, `bridge/`, `romm/`, `playnite/` and the server scripts) skip it.

Releases are started by hand with **Run workflow** on `main`; see [Updates](UPDATES.md#publishing-a-release). Only that run starts emulators: the console UI gate, a 60-second stream trial against Sunshine, and a smoke test of the signed release APK.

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

On Windows, `scripts/Build.ps1 -Install` runs the same checks, builds and installs over USB. A local debug build is signed with your machine's debug key, so it can't update a cloud-signed install (or the other way round) without uninstalling first.

## Versions

Versions are `MAJOR.MINOR.BUILD`, for example `0.9.130`. The series (`0.9`) is `RELEASE_SERIES` in `.github/workflows/android.yml`. The build number is the Actions run number, and the version code is `run × 100 + attempt`, so every build installs over the previous one. Bump the series for a release that adds something visible; fixes ship as new builds in the current series.

## Tests

| Command | What it covers |
| --- | --- |
| `./gradlew :core:test` | Wake state machine, routing, timeouts, cancellation, `.art` and `/serverinfo` parsing, private-network policy |
| `./gradlew :app:testDebugUnitTest` | Settings, themes, shelves, RomM client, PC library, downloads, update verification |
| `node --test bridge/test/*.test.mjs` | Home service: library sync, stream stats, wake (Node 22+, no npm packages) |

Set `POCKET_TEST_HTTP=true` to also run the service tests over real HTTP.

GitHub Actions also runs, only when their files change:

- **RomM server checks**: boots the pinned RomM stack and exercises pairing and the catalogue API.
- **Home service checks** and **Playnite sync checks**: the bridge service on the home server.
