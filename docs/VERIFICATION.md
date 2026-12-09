# Verification record

## Latest verified release - 0.6.112 (2026-12-09, Europe/Athens)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48294989818) from source commit `910d28c025e8d2b0a226e8483527ed71c643daf9` produced **0.6.112**, code **11201**, with the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48294989818/artifacts/16279977125). ZIP SHA-256: `99d78aa2c7ffa71d1fcc604f61f823b27841c9a4ad095e0cff1e0f7b0f3addb2`.

Home is the entry point for Playnite, pinned apps, Browse apps and Emulation. Top tabs and global section-switching bumpers are removed. Only battery and small menu/settings icons occupy the right side of the header; updates use a settings badge. Emulation opens a full-screen horizontal console picker with offline vector illustrations and Recently played first. Entering a console opens a compact vertical game list beside a larger uncropped screenshot preview. B returns through games, consoles and Home. Per-console selection/scroll, filters/search and Settings return are retained; missing cover art uses the console illustration.

Unit tests, launcher lint, APK build, original signing key and actual package/version verification passed. [Main console checks](https://github.com/Imigkos/pockethub/actions/runs/48294989807) passed the optimized APK's Home -> Apps -> Home and Home -> consoles -> games -> consoles -> Home navigation, plus four source-matched functional checks covering settings; catalogue, downloads, search/filters, vertical selection, offline/removal and original/save preservation; background/return; and bounded/shared artwork decoding. The same source first passed [branch Android checks](https://github.com/Imigkos/pockethub/actions/runs/48289258383) and [branch console checks](https://github.com/Imigkos/pockethub/actions/runs/48289258251). Home, console and game screenshots were reviewed.

The static backdrop and shared 8 MiB artwork cache remain. No server code changed, so server checks and the one-off performance comparison were not repeated. Physical POCO/MANGMI rendering and controller behavior still need normal device use. Main release eligibility is verified; live hserver publication could not be read because this workspace's SSH connection was denied before authentication. This subsequent documentation commit changes no app or server code.

## Historical release - 0.6.106 (2026-12-09, Europe/Athens)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48279878220) from source commit `68989621398428ba4c46cc2fe6d1020c3868ca7c` produced **0.6.106**, code **10601**, with the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48279878220/artifacts/16271127956). ZIP SHA-256: `4013c7489b9d8d7be39faa165fa54a91ae351804b2e3e6553bf327a8d1f6263f`.

The console browser has a thinner header and console rail, cover-focused cards with two-line titles and compact status badges, and an uncropped preview with a separate title, facts, short description and stable action row. Emulation adds accent-insensitive title/filename search and All / Favorites / Downloaded filters. L2/R2 switches consoles; selection and scroll state are retained separately per console and Server/Local view, including Settings return. Touch reopening the current console and applying search explicitly restore game focus.

Release unit tests, launcher lint, APK build, signing and package/version verification passed. [Main console checks](https://github.com/Imigkos/pockethub/actions/runs/48279878362) passed optimized-APK navigation through Home, Apps, Emulation and Settings, plus four source-matched functional checks covering settings controls; verified ROM downloads, filters/search, console switching, restored selection and offline/removal behavior; background/return; and bounded/shared artwork decoding. The same source first passed [branch Android checks](https://github.com/Imigkos/pockethub/actions/runs/48277747680) and [branch console checks](https://github.com/Imigkos/pockethub/actions/runs/48277747578). Preview and search screenshots were reviewed.

The static backdrop, shared 8 MiB artwork cache and foreground-only work remain. No server code changed, so server checks and the one-off performance comparison were not repeated. The new layout and input still need daily use on the physical POCO and MANGMI; emulator checks do not establish device-specific memory or battery measurements. This subsequent documentation commit changes no app or server code.

## Historical release - 0.5.101 (2026-12-09, Europe/Athens)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48191036583) from source commit `c9475db776beb86bd9f4e4b6ffa650ffef8462c9` produced **0.5.101**, code **10101**, with the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48191036583/artifacts/16229754956). ZIP SHA-256: `8608671c84cc04bd589c81d5c55d5bde5030cc6b8e653ee65e29dca9d9e64df1`.

Release unit tests, full launcher lint, APK build, signing and actual package/version verification passed. [Main console verification](https://github.com/Imigkos/pockethub/actions/runs/48191036621) passed production navigation through Home, Apps, Emulation and Settings, plus four source-matched functional checks: controller settings, verified ZIP/server catalogue/offline/removal behavior, background/return with wallpaper and app-icon reuse, and bounded/shared artwork decoding. [Updater-service checks](https://github.com/Imigkos/pockethub/actions/runs/48191036648) and [RomM server checks](https://github.com/Imigkos/pockethub/actions/runs/48191036622) passed.

The app source first passed [branch Android checks](https://github.com/Imigkos/pockethub/actions/runs/48189134907) and [branch navigation/functional checks](https://github.com/Imigkos/pockethub/actions/runs/48189134893). The only subsequent source-commit difference bounds failure-log cleanup. The final source also passed [branch Android](https://github.com/Imigkos/pockethub/actions/runs/48190080445) and [branch console checks](https://github.com/Imigkos/pockethub/actions/runs/48190080497).

The one-off comparison used the 0.5.90 APK and the validated 0.5.99 release APK with identical launcher source to the final release, except version metadata and CI cleanup. Both ran outside instrumentation on the same landscape API 30 emulator, with normal animator duration scale and an empty ROM library:

| Observation | 0.5.90 | Optimized release |
| --- | ---: | ---: |
| Home process PSS | 83.7 MiB | 30.6 MiB |
| PSS after eight Home/Apps/Emulation round trips | 74.6 MiB | 35.7 MiB |
| Background process PSS | 69.4 MiB | 33.1 MiB |
| Frames rendered during eight idle seconds | 138 | 0 |
| APK size | 10.55 MiB | 1.57 MiB |

Raw PSS values in KiB were 85664/76393/71064 and 31305/36558/33927; APK sizes were 11067603 and 1645587 bytes. These are single-run emulator observations, not POCO memory measurements or battery-life guarantees. Physical graphics memory, installed apps, wallpaper and large catalogues can change the total. The artwork check independently loads thirty 1600x1200 images, verifies shared bitmap reuse and decode dimensions, and asserts the decoded cache stays within 8 MiB and clears successfully. Visible images and wallpaper are additional to the cache budget. See [performance behavior and check policy](PERFORMANCE.md).

The production APK is optimized and resource-shrunk. The historical `app-debug.apk` archive filename is retained for compatibility with installed hserver updaters; the contained package is a release build. Functional instrumentation runs on a separate debug target because shrinking shared Kotlin/AndroidX APIs breaks the UI runner. The optimized APK gets its own external navigation smoke check and profiling, without shipping test-framework retention rules. Normal changes use four functional checks instead of all 18; the full suite remains a manual option on the validated source branch. Server workflows are restricted to server-side changes. This subsequent documentation commit changes no app or server code.

## Historical release - 0.5.90 (2026-12-09, Europe/Athens)


[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48171270079) from source commit `695d9c0eb506a6492432ea59e4f1312acd7a54db` passed with **0.5.90**, code **9001**, and the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48171270079/artifacts/16223760049). ZIP SHA-256: `059c9d69f60d031ba1a04b1edc9a2967d1f0da3c93e9256f5e4dd536ed138be8`.

JVM checks, Android lint/build, signing, actual package/version verification and all 22 private-service cases in each transport mode passed. [Main native checks](https://github.com/Imigkos/pockethub/actions/runs/48171270484) passed all **16 scenarios**; [main RomM checks](https://github.com/Imigkos/pockethub/actions/runs/48171270517) passed. The same source first passed [branch Android](https://github.com/Imigkos/pockethub/actions/runs/48169589831), [branch native](https://github.com/Imigkos/pockethub/actions/runs/48169589751) and [branch RomM](https://github.com/Imigkos/pockethub/actions/runs/48169589868). The revised preview and full-details screenshots were reviewed. This subsequent documentation commit changes no app/server code.

The RetroArch handoff now explicitly supplies the selected installation's existing CONFIGFILE and its own DATADIR, APK, SDCARD, EXTERNAL and system IME alongside ROM and the absolute core path. The default saved configuration follows the Android external-files path used by [RetroArch 1.21's own launcher](https://github.com/libretro/RetroArch/blob/v1.21.0/pkg/android/phoenix/src/com/retroarch/browser/mainmenu/MainMenuActivity.java) and [UserPreferences](https://github.com/libretro/RetroArch/blob/v1.21.0/pkg/android/phoenix-common/src/com/retroarch/browser/preferences/util/UserPreferences.java). Automatic config selection and a validated custom existing path are available. PocketHub does not read or rewrite RetroArch's configuration, force a driver, quit on focus loss or modify saves.

The Android intent regression covers all three supported packages, Android-user-specific data/storage paths, APK and keyboard context, normal/custom/automatic configuration selection, and absence of forced video/quit overrides. Pure path tests reject unsupported packages, relative/traversing/control-bearing paths and non-CFG files. These checks verify the launch contract; they do not prove the user's installed RetroArch engine renders correctly.

Navigation audio uses one small generated PCM effect with a lifecycle-managed SoundPool and media volume. Focus policy cases cover silent initial focus, repeated reports, rapid changes, mute, background and resume. Settings migration/round-trip retains the new preference without erasing connection values. The native theme/settings scenario toggles the sound setting and checks persistence. The generated mono PCM16/22050-Hz asset's header and length were checked; audible level still needs the actual device.

The server-library scenario exercises the redesigned screenshot/title/facts panel, opens full details through the menu, scrolls with D-pad and returns with B while retaining game focus. Existing ZIP/checksum, cross-console installation, offline metadata, managed removal/save preservation and other launcher cases remain covered.

Device follow-up: fully Quit any old RetroArch session, open the correct installation normally, confirm its working settings, Save Current Configuration, Quit again and launch the same game from PocketHub. The user's direct RetroArch playback already works; launch video, directory warnings and audible cue level need POCO confirmation. See [configuration steps](ROMM_SETUP.md). No live hserver deployment or configuration change was performed for this app update.

## Historical release - 0.5.88 (2026-12-08)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48145508037) from source commit `60546426026bb79b98cf6b06322931588d2d2795` passed with version **0.5.88**, code **8801** and the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48145508037/artifacts/16205714819). ZIP SHA-256: `99ebdf331e0e6e0d87d3d180faa53bc8dc8dfa4421034b2d6b33a0a2700a8fa5`.

JVM tests, lint, APK build, original signing certificate, actual APK identity/version and 22 service cases in each transport mode passed. [Main controller checks](https://github.com/Imigkos/pockethub/actions/runs/48145507915) passed all **16 scenarios**. The identical source first passed [validation Android](https://github.com/Imigkos/pockethub/actions/runs/48144245072), [validation controller checks](https://github.com/Imigkos/pockethub/actions/runs/48144245049) and the pinned RomM checks before main was fast-forwarded. Landscape and offline screenshots were reviewed. This subsequent documentation commit changes no app/server code.

The expanded Android scenario discovers GBA, SNES and PS2 from authenticated HTTP responses; separates Server/Local views; retains controller focus/favorites; shows a screenshot and description for the focused game; downloads a GBA ZIP while verifying its inner-ROM hash; recognizes a known copy after ZIP transfer-size changes; creates the SNES folder and verifies its downloaded document's size and checksum; falls back to local-only entries on HTTP failure; retains cached metadata through activity recreation; and removes a managed download while keeping a pre-existing ROM, save marker and the server original. All server requests in this scenario are GET. Bad-checksum rejection and all existing launcher/settings/theme/legacy-folder cases also passed.

New domain checks cover console paths/core identifiers, server/local filtering, old-cache compatibility, multi-platform catalogue parsing, and ZIP validation/downloads. ZIP cases include CRC/stream validation, inner SHA-1/MD5 hashing, collections, traversal, nested archives, empty content, expanded-size limits, cancellation and retention of compressed bytes. The library stays usable while background connection checks run; successful local refreshes retain selection.

[Main RomM checks](https://github.com/Imigkos/pockethub/actions/runs/48145507929) passed installer packaging, a clean pinned Docker stack, the actual API contract, restricted client-token authentication and one-time pairing. No live hserver credentials or services were used by CI. This app update needs no RomM reinstall; existing server provider configuration remains under the user's control.

Device boundary: the user confirmed local GBA video/play on POCO and configured RomM metadata on hserver. CI uses generated byte/image fixtures and does not run a real game or RetroArch engine. Test one ZIP launch and a save round trip on the POCO before bulk use. Other server platforms remain browsable, with common cartridge-core presets and per-console core selection; discovery does not install an emulator or establish device compatibility. SD cards, multi-disc installation, 7z/RAR and cloud saves remain future work. See [RomM/library setup](ROMM_SETUP.md) and [POCO tests](GBA_POCO_TEST.md).

## Historical release - 0.4.79 (2026-12-08)

[Signed main build](https://github.com/Imigkos/pockethub/actions/runs/48113649499) from source commit `0fc4aa29ff2e00fe1ef1c198734fc614436e4099` passed with version 0.4.79, code 7901 and the original permanent certificate SHA-256 `106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463`. [Installable APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48113649499/artifacts/16191787065). ZIP SHA-256: `da4c9c2c704c3e74c406871e21bf88fb680dc80ec9dceb4ef744c9c65ffeb481`.

JVM tests, lint, build, permanent signing, actual APK identity/version and 22 service tests in each transport mode passed. [Main native checks](https://github.com/Imigkos/pockethub/actions/runs/48113649561) passed all 16 scenarios. The same source passed all checks on its validation branch before main was fast-forwarded. This documentation update changes no app or server code.

The GBA server scenario exercises controller A/X navigation, retained focus, real HTTP requests with delayed bodies, an Android main-folder grant, verified staged document installation, cached metadata/art, activity recreation without a server, disconnecting while retaining local ownership/titles, confirmation focus and removal of the managed ROM while keeping an original ROM and save marker. A second case rejects a bad checksum without adding a playable file. Generated byte fixtures are used; CI does not run a real game or RetroArch engine. Existing launcher, settings, themes, apps, local/legacy GBA and recent-game scenarios also passed.

[RomM server checks](https://github.com/Imigkos/pockethub/actions/runs/48113649377) passed PowerShell syntax/exact payload packaging, Bash syntax, a clean RomM 5.5.2 + MariaDB 11.4 boot, actual API/schema paths, first-account setup in the disposable stack, restricted client-token authentication, anonymous one-time pairing exchange and rejection of user administration with the read token. User hserver services and credentials were not used. APK updater code is unchanged.

Real-device status: the user confirmed local GBA video/play works on the POCO after changing RetroArch video settings. A save round trip, hserver installation, actual metadata matching and server download/play still need user verification. A read-only SSH attempt from this workspace was denied before any remote command ran. Run [the prepared server installer](ROMM_SETUP.md) from the Windows PC; do not treat Docker CI as a deployment to hserver. Save sync, archives, more consoles and SD-card launches remain outside this iteration.

## Historical release - 0.3.59 (2026-12-08)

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
