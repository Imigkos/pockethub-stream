# Verification record

## Latest verified release - 0.3.59 (2026-12-08)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48034768697) from `40ab5e63669f970717a1becc6e77e98a241dbf46` passed with version 0.3.59, code 5901 and the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48034768697/artifacts/16155673216). Artifact ZIP SHA-256: `7fc1d69f3f8feea7b703592c754ffcfafcb2fe8e767448ae2fdf7855eb33adc1`.

All 32 core and 42 app JVM tests, Android lint/build, signing verification, actual APK package/version verification and 22 service tests in each transport mode passed. [Native Android UI checks](https://github.com/Imigkos/pockethub/actions/runs/48034768703) passed all ten scenarios on the same commit, after the source passed its validation branch.

The native suite covers settings/quick-menu focus, persisted themes and protected address editors, app shelves/pinning/history, read-only connection checks, artwork ordering/dimming, persistent pin arrangement, app actions via Select/long press, the controller guide, curated-library search/hide/restore/shelf persistence through activity recreation, and restoring a non-first hidden app/restore-all with retained focus and pins. Active/inactive shelf semantics are asserted. Final search/count and hidden-focus screenshots reviewed.

The 0.3 library filters by normalized app name/package, hides launcher entries reversibly without erasing pins/order/history, remembers its shelf, and accepts digital/analog shelf triggers with per-device hysteresis and duplicate-report suppression. Eight new domain cases cover filtering/order/search, legacy pin fallback, safe shelf restore and trigger behavior. Trigger keys are exercised natively; actual analog/OEM mappings and physical controller hot-plug detection still require device verification.

The most recent [hserver setup checks](https://github.com/Imigkos/pockethub/actions/runs/47968013591) passed protected GitHub preflight, rejection/cleanup/redaction cases, PowerShell syntax, exact transfer contents, offline ZIP guidance, release metadata and checksum rejection. Hserver setup/status scripts are unchanged. The local build script default was updated to 0.3.0 and parsed successfully; cloud APK and manifest share the release-series setting and the manifest generator checks the produced APK identity/version.

The sequence and intermediate builds are in [INCREMENTAL_RELEASES.md](INCREMENTAL_RELEASES.md). Normal same-key installation preserves app settings and the imported Playnite launcher; do not uninstall. No live PC wake or VPN change was performed. Live hserver automatic publishing remains unconfirmed: a read-only SSH connection attempt was denied from this workspace before any remote command ran. Account usage reporting continues to return a host-tool error, so no remaining percentage or 10% cutoff can be asserted.

## Console release verification — 2026-12-08

[Signed build 47945575269](https://github.com/Imigkos/pockethub/actions/runs/47945575269) passed for commit `1b2457ca52f77be388218e447e68f6899ecd499e`: version 0.2.31, code 3101. The build verified the original permanent certificate. All 32 core and 6 app JVM tests, Android lint/compilation/APK generation, and 20 private-service tests in both in-process and real HTTP modes passed. [Updater setup checks](https://github.com/Imigkos/pockethub/actions/runs/47937404830) passed, covering exact Windows transfer payload, checksum rejection, a service-only upgrade with no seed APK, PowerShell syntax and Bash syntax.

[Native console UI run 47945575266](https://github.com/Imigkos/pockethub/actions/runs/47945575266) passed both scenarios on the same commit, using landscape Android 11 AOSP on Ubuntu 22.04. Android-dispatched controller keys and touch taps verify Settings entry, focus and volume adjustment; quick-menu dialogs and A/B navigation; Glacier/Ember persistence; Advanced with no exposed text fields; and explicitly opening an address editor. Native screenshots were retained and reviewed for Midnight, Glacier, Ember, Device, Advanced and Quick menu. Physical rendering gets a short settling interval only for screenshot capture; assertions keep their own bounded waits.

The existing 0.1.7 private updater deployment and phone installation work, as reported by the user. The automatic-publishing server upgrade was reported failed; no diagnostic output has been supplied yet, so automatic publishing is not confirmed enabled. No live PC wake or VPN change was performed by the agent for this release. Real hardware still needs controller/OEM brightness/system-panel checks. Existing route, launcher and update settings are preserved by migration.


## Playnite, profiles and live status · 0.1.7

[Cloud run 47918155812](https://github.com/Imigkos/pockethub/actions/runs/47918155812) passed from commit `dd33a1d313081c8d510f625fc7406f765ca7c25d`. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47918155812/artifacts/16105235692): version 0.1.7, code 701. The build verified the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`.

All 27 core tests, 5 app JVM tests, Android lint/compilation/APK build, and the 10 service tests in each transport mode passed. Regression coverage includes clearing the Artemis handoff without another launch, preserving in-progress wake/error states, foreground status updates/stopping/recovery, rejection of stale profile responses, old-settings migration, Home/Remote routing, address normalization, read-only UpSnap polling, unknown status on auth/network failure and an awake PC whose streaming service is stopped.

The local Windows sandbox rejected loopback socket connections (EACCES) in real-HTTP service tests; the same tests passed on the cloud runner. No global lint suppressions or test exclusions were added. An unused BoxWithConstraints wrapper found by the initial lint run was replaced with Box before this successful build.

The user reports the existing ordinary UpSnap account and wake integration work. The new UI, battery updates, both real network routes and stream return behaviour still require physical-device checks. No hserver/Apollo configuration was changed. Home/Remote selects PocketHub check/wake URLs; Artemis controls its paired host's actual stream route. The imported .art file is passed unchanged.

The APK ZIP remains available in the private GitHub artifact linked above. Direct transfer into the local Windows workspace was unavailable during this session.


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
