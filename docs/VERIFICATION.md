# Verification record · 2026-12-07

## Permanent signing verified

[Cloud run 47909149906](https://github.com/Imigkos/pockethub/actions/runs/47909149906) passed from commit `009c595c34ddcdfcf6c3e973e7e143494a44092d` with the user's signing secrets loaded. Version **0.1.5**, version code **501**, is the first permanently signed build.

[Download the installable APK artifact](https://github.com/Imigkos/pockethub/actions/runs/47909149906/artifacts/16099218714). It contains `app-debug.apk`. Android Build-Tools apksigner verified the APK's v2 signature and confirmed its certificate SHA-256 matches the original permanent key: `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`.

The extracted APK SHA-256 is `02dfefd75799dc0f51ff83c7ca4fcf2dd4170740b60f328baa15566b96465727`. The downloaded artifact ZIP checksum was also checked against GitHub's published digest before extraction.

The build, Android lint, 18 Kotlin domain/protocol tests and both modes of the 10 service tests passed. No device UI tests or live hserver/Apollo tests were performed. No server deployment or configuration changes were made.

Uninstall the temporary-key preview once before installing this build; this resets preview data. Later higher-version APKs signed with this same permanent key can be installed as normal updates without uninstalling. Source changes trigger cloud builds automatically; GitHub-backed in-app downloading is not implemented yet, and the existing in-app updater still expects the optional private hserver update service.

## Historical preview verification · 2026-12-06

## Successful cloud build

[GitHub Actions run 47692625630](https://github.com/Imigkos/pockethub/actions/runs/47692625630) completed successfully from commit `accccbb5ce4603ef0398b805991321321cbe4ff9`.

[Download PocketHub-preview](https://github.com/Imigkos/pockethub/actions/runs/47692625630/artifacts/16005702822). The artifact is a ZIP containing `app-debug.apk`. It is a temporary-key preview, as requested, not a permanently signed everyday-update build.

| Check | Actual result |
| --- | --- |
| Core Kotlin/JUnit tests | All 18 passed, including wake, timeout, cancellation, stale response, retry and single-launch checks |
| Android compilation / debug APK | `:app:assembleDebug` succeeded on the hosted SDK/Java environment |
| Android lint | Passed; remaining warnings concern newer dependency/target versions, landscape compatibility, modifier parameter style and backup configuration |
| App JVM unit-test task | NO-SOURCE: no separate Android-layer JVM tests exist; domain tests are in core |
| Private service handler tests | 10 passed, using real temporary file writes and fake UpSnap responses |
| Private service real HTTP tests | The same 10 tests also passed through actual HTTP sockets on the runner |
| XML / PowerShell syntax | Previously checked locally and passed |
| Wrapper integrity | Official Gradle wrapper JAR Git blob SHA verified; Gradle distribution SHA-256 pinned |
| Upstream integration contracts | Artemis, Tailscale and UpSnap source inspected; immutable references in INTEGRATIONS.md |

The GitHub workflow now installs explicit supported SDK packages instead of the removed legacy `tools` package. A theme attribute newer than minSdk was removed. Controller-generated navigation is dispatched only into the launcher's view tree. The inherited AndroidX compatibility wrapper around Activity.dispatchKeyEvent has a narrowly documented RestrictedApi lint exception for normal superclass event delegation; lint is not globally disabled or baselined.

## Not device/live-service verified

- No emulator or physical Android device was available for UI/controller/installer testing. Compilation does not prove the POCO or MANGMI runtime behaviour.
- No real `.art` export has been imported/tested in this session. The user reports Artemis is paired on the POCO; the actual one-game stream handoff still needs testing.
- A read-only connection to UpSnap at `100.96.25.125:8091` failed from this session. Its installed version, ordinary-user auth and actual Apollo device record remain unverified.
- No real wake, Tailscale connection change or Apollo operation was performed.
- No Docker container was built/deployed here; hserver and Apollo were not changed.
- In-app APK download/signature checks/system installation are implemented but still require device tests with real APKs and the optional private update service.
- A permanent password-protected signing key exists privately under `.tools/signing`, but no GitHub signing secrets were set. The user explicitly chose a preview. Later preview runs use different temporary keys and cannot update this installation without an uninstall; configure permanent signing before everyday updates.

## Install and test the preview

Download/extract the artifact on the POCO, open `app-debug.apk`, allow installation from the browser/file manager if Android prompts, and open Pocket Hub as a normal app. Keep the existing default Home app while testing. Leave Demo mode on first: try the three wake scenarios, Cancel and Retry, then offline All Apps/favorites. Follow TESTING.md for full steps. Android Studio is not needed for installation or these cloud builds.

The optional hserver service remains a deployment candidate. User approval is still required before deploying it.
