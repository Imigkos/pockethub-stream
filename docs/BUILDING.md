# Building

PocketHub is a Kotlin and Jetpack Compose app for Android 8.0 (API 26) and later, targeting API 35. The repository has three parts:

| Folder | What it is |
| --- | --- |
| `app/` | The Android launcher |
| `core/` | Plain Kotlin logic: wake flow, routing, protocol parsing, status |
| `bridge/` | The Node.js update and wake service for your home server |

## Cloud builds (no Android Studio needed)

Every push to `main` runs the **Android checks and APK** workflow in GitHub Actions. You can also start it by hand with **Run workflow**. It runs the unit tests, lint and the service tests, then builds a release APK. Download it from the run's artifacts:

- `PocketHub-installable` is signed with your permanent key (see below). Use this one day to day.
- `PocketHub-preview` uses a temporary key and is for throwaway testing only. Pull-request builds are always previews.

The artifact keeps the file name `app-debug.apk` for compatibility with existing update services, but the APK inside is an optimized release build.

### Permanent signing key

Android only installs an update over an app signed with the same key, so create one key and keep it forever:

1. Generate a password-protected PKCS#12 keystore, for example with `keytool -genkeypair -storetype PKCS12 -keyalg RSA -keysize 3072 -validity 10000 -keystore pockethub.p12 -alias pockethub`.
2. In the repository, open **Settings > Secrets and variables > Actions** and add `POCKET_KEYSTORE_BASE64` (the keystore file, base64-encoded) and `POCKET_KEYSTORE_PASSWORD`.
3. Run the workflow again. The key is restored only into the runner's temporary folder and removed afterwards; it's never uploaded as an artifact.

Back up the keystore and password somewhere private. Never commit them. If you lose the key, the next install needs an uninstall, which wipes PocketHub's settings.

## Local builds

Install [Android Studio](https://developer.android.com/studio) (or JDK 17+ and the Android SDK) with **Android SDK Platform 35**, **Build-Tools 34.0.0** and **Platform-Tools**. Then:

```sh
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, `scripts/Build.ps1 -Install` runs the same checks, builds and installs over USB. A local debug build is signed with your machine's debug key, so it can't update a cloud-signed install (or the other way round) without uninstalling first.

## Versions

Versions are `MAJOR.MINOR.BUILD`, for example `0.9.130`. The series (`0.9`) is `RELEASE_SERIES` in `.github/workflows/android.yml`. The build number is the Actions run number, and the version code is `run × 100 + attempt`, so every build installs over the previous one. Bump the series for a release that adds something visible; fixes ship as new builds in the current series. Record each release in [CHANGELOG.md](../CHANGELOG.md) and put the short notes the handheld shows in [release-notes.md](../release-notes.md).

## Tests

| Command | What it covers |
| --- | --- |
| `./gradlew :core:test` | Wake state machine, routing, timeouts, cancellation, `.art` and `/serverinfo` parsing, private-network policy |
| `./gradlew :app:testDebugUnitTest` | Settings migration, themes, shelves, RomM client, downloads, update verification |
| `node --test bridge/test/*.test.mjs` | Update service and auto-publisher (Node 22+, no npm packages) |

Set `POCKET_TEST_HTTP=true` to also run the service tests over real HTTP.

GitHub Actions also runs:

- **Console UI checks**: installs the build on an Android emulator and drives it with real controller key events and touch. The update service only publishes builds that pass it.
- **RomM server checks**: boots the pinned RomM stack and exercises pairing and the catalogue API.
- **Updater service checks** and **Updater setup checks**: the bridge service and its setup scripts.

Documentation-only changes (`docs/**`, `README.md`) skip the APK and Console UI checks.
