# Incremental PocketHub releases — 2026-12-08

Baseline: main `9bc9342def733973292c44e193b5307011045941`, signed 0.2.34. Android build, native controller/touch tests and updater setup checks passed.

## Release 1: update recovery

Verified downloads keep a private recovery record with version, digest and release notes; no token is written to it. Recovery verifies size, hash, package identity, version and signing key again. Interrupted or invalid downloads are discarded. Successful installation retires the old cached APK. Server check failures and cancellation preserve a valid pending installation, and Updates can remove it explicitly.

Seven file-based regression cases cover restart, same-size corruption, wrong signature, already-installed versions, interrupted records, newer-file replacement, cancellation and credential-bearing metadata rejection. [Signed 0.2.35 build](https://github.com/Imigkos/pockethub/actions/runs/47954156283) and [native UI checks](https://github.com/Imigkos/pockethub/actions/runs/47954156331) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47954156283/artifacts/16121171201).

The requested account usage check repeatedly returned a host-tool error. Remaining percentage is unavailable. Checks will be retried between releases. No live server setup, token rotation, wake or VPN changes are performed without a working connection.

## Release 2: Android app shelves

All, Pinned and Recent filters use large controller-focusable buttons. PocketHub records only apps successfully launched from its own UI, keeps at most twelve recent entries, and can clear history. No app-usage permission or background monitoring is added. Recent ordering ignores missing/uninstalled apps and duplicate records. Unit checks cover malformed/bounded history and shelf ordering; a native scenario covers recent order, controller X pinning, shelf filtering, clear and B back.

[Signed 0.2.36 build](https://github.com/Imigkos/pockethub/actions/runs/47955170121) and [all three native UI scenarios](https://github.com/Imigkos/pockethub/actions/runs/47955170264) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47955170121/artifacts/16121515560). Recent/Pinned screenshots reviewed.

## Release 3: read-only connection checks

Connection settings can check the selected route's streaming identity, authenticated UpSnap record and optional update manifest concurrently. Offline/asleep is a valid UpSnap result; sign-in rejection and unavailable services have separate messages. Checks are cancellable, never issue a wake/launch/VPN action, and suppress old results after dismissal or backgrounding. Demo makes no live requests. Five network/domain cases verify GET-only traffic, origin-scoped headers, rejected auth without credential/body echo, missing configuration, demo isolation and wrong-host detection. A native scenario covers opening the report and controller B dismissal.

[Signed 0.2.38 build](https://github.com/Imigkos/pockethub/actions/runs/47957235083) and [all four native scenarios, attempt 2](https://github.com/Imigkos/pockethub/actions/runs/47957235205) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47957235083/artifacts/16121687272). The first 0.2.37 candidate exposed missing focus in touch-opened dialogs; 0.2.38 waits for the dialog window to gain focus before requesting it. Its first UI attempt then hit a theme-persistence timeout; the same source passed on retry. Future tests use Compose waitUntil while preferences settle, followed by a persisted-value assertion, rather than blocking its clock waiting for a future state. See Android's [synchronization guidance](https://developer.android.com/develop/ui/compose/testing/synchronization).

## Release 4: safer automatic publishing and server setup

The publisher requires the latest native controller check for the exact build commit/repository to pass before fetching an APK. GitHub token permissions/connectivity are checked with a protected temporary curl configuration before replacing saved automatic-publishing settings. A replacement token can be entered privately with -ReplaceGithubToken; a separate read-only status helper reports container, manifest and publisher status without printing credentials. [Signed 0.2.39 build](https://github.com/Imigkos/pockethub/actions/runs/47959225810), [four native scenarios](https://github.com/Imigkos/pockethub/actions/runs/47959225464) and [Linux preflight/Windows packaging checks](https://github.com/Imigkos/pockethub/actions/runs/47959226260) passed. Service tests: 22 cases in each transport mode. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47959225810/artifacts/16123590947).

## Release 5: device-control and cache polish

Brightness conversions round to the nearest hardware value, retaining exact five-percent steps rather than losing a percent on each conversion. Volume adjustment no longer queries storage/network information before each key press. Device/Connection settings show the current Android transport and VPN presence using the existing network-state permission; they do not claim a detected VPN is necessarily Tailscale. Recovery records use a portable file replacement operation for Windows/JVM checks as well as Android. [Signed 0.2.40 build](https://github.com/Imigkos/pockethub/actions/runs/47967072291) and [all four native scenarios](https://github.com/Imigkos/pockethub/actions/runs/47967072108) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47967072291/artifacts/16126761777).

## Release 6: controllable artwork and ordered image changes

Appearance adds saved artwork dimming with controller left/right and touch controls. Old settings retain 50%; invalid future values clamp without erasing connection profiles. Startup loading, import and removal now share one queue/lock, so a clear request cannot be undone by an earlier asynchronous import. The UI shows image work in progress. A native test uses a small private image fixture to verify import/clear ordering, deletion on disk, a second successful import, controller adjustment, persistence and the home render. No user image is exported. Manual-publish metadata can omit a short-lived download link and provide a clear offline ZIP instruction instead. [Signed 0.2.41 build](https://github.com/Imigkos/pockethub/actions/runs/47968013505), [all five native scenarios](https://github.com/Imigkos/pockethub/actions/runs/47968013404) and [updater setup checks](https://github.com/Imigkos/pockethub/actions/runs/47968013591) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47968013505/artifacts/16127265731). Final artwork/settings screenshots reviewed.


## First-session handoff

Six incremental feature releases are verified: 0.2.35, 0.2.36, 0.2.38, 0.2.39, 0.2.40 and 0.2.41. Latest source commit: `97e97d96b5cf066c12257d6b793d4a8f53ea4cc1`; package version code 4101, using the original permanent signing certificate. Final checks: 32 core tests, 25 Android-layer JVM tests, 22 service tests in each transport mode, Android lint/build/signing, five native controller/touch scenarios, and Linux/Windows updater setup checks.

Live hserver automatic publishing has not been confirmed or reconfigured in this session. Existing phone settings and secrets are preserved. To inspect it without exposing tokens, run scripts/Get-HserverUpdaterStatus.ps1. To replace a revoked/expired GitHub token privately, use scripts/Configure-HserverUpdater.ps1 -KeepCurrentRelease -ReplaceGithubToken. The hidden prompt requires a repository-only token with Actions read permission.

Account usage reporting repeatedly failed. The alternative usage-screen lookup hung and was cancelled. No remaining percentage or 10% threshold could be verified; the work stops at this tested checkpoint without claiming the account allowance was exhausted.

## Release 7: arrange pinned apps

Appearance adds a controller/touch arrangement screen. Left/right moves the focused app while retaining focus; arrow buttons provide touch access; A–Z restores the default. Home and the Pinned shelf use the same persistent order. Existing pins retain alphabetical fallback until arranged, missing apps remain hidden without losing their stored position, and fresh pins append without resetting custom order. Four unit cases cover migration/fallback, missing entries, boundaries and malformed saved order. [Signed 0.2.42 build](https://github.com/Imigkos/pockethub/actions/runs/48018827774) and [all six native scenarios](https://github.com/Imigkos/pockethub/actions/runs/48018827788) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48018827774/artifacts/16149116680). Arrangement/Home screenshots reviewed.

## Release 8: controller app actions

Select/Menu or a touch long press opens a contextual Android app menu. It supports launch, pin/unpin, inline pinned-position adjustments, a selected-app arrangement view, and Android app details. X remains direct pin/unpin. Tile focus is restored when its window regains focus after a dialog. A seventh native scenario verifies Select, pin/unpin, retained tile focus, inline movement, arrangement focus and long-press entry. No runtime permission or background app monitoring is added. [Signed 0.2.46 build](https://github.com/Imigkos/pockethub/actions/runs/48023593485) and [all seven native scenarios](https://github.com/Imigkos/pockethub/actions/runs/48023593280) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48023593485/artifacts/16150926852). Controller and arrangement checks passed in the first compiled candidate; its hold test released before advancing Compose's gesture timer and tapped the app. The corrected test keeps a native pointer down while advancing that timer. An omitted test import was fixed before this successful run. Menu/arrangement screenshots reviewed.

## Release 9: independent status and update monitoring

PC status restarts only for its actual route, address, timeout, device, host identity, authentication or foreground inputs. Appearance, artwork and update preferences no longer reset it. Automatic update checks have a separate source/opt-in/demo observer and a per-source thirty-minute monotonic gate; skipped checks do not consume the gate, a new source checks immediately, and replacing the read token permits a retry. Five JVM cases cover filtered settings, demo isolation, throttle boundaries, source changes, skipped checks and invalidation/clock rollback. The wake route and pending-APK recovery behavior are unchanged. [Signed 0.2.47 build](https://github.com/Imigkos/pockethub/actions/runs/48024440600) and [all seven native scenarios](https://github.com/Imigkos/pockethub/actions/runs/48024440511) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/48024440600/artifacts/16150194599). Final count: 66 JVM cases and 22 service cases in each transport mode; Home/arrangement screenshots reviewed.

## Second-session handoff

Three more feature releases are verified: 0.2.42 (pin arrangement), 0.2.46 (app actions) and 0.2.47 (independent status/update monitoring). The intermediate app-actions candidates were held by failing native checks and were not accepted as verified releases. Latest source is `2c621a030756083644c8a6c734ad73eb2fe74913`, version code 4701, signed with the original key. Local source matches the repository.

Live hserver automatic publishing remains unconfirmed and was not changed. The read-only status/hidden-token setup helpers remain available. Account usage reporting still returns a host-tool error; no remaining percentage or 10% cutoff can be asserted. Work stops at this verified checkpoint.

## Release 10: controller guide and connected devices

Device settings and the quick menu include a D-pad-scrollable guide with live Android game-controller names and basic capabilities. The input-device listener exists only while the guide is collected and is removed when the guide closes or its lifecycle stops. Virtual input devices and ordinary keyboards/mice are excluded. Controls are scoped to PocketHub; no pairing, remapping, permissions or input history are introduced. A native scenario covers both entry points, body focus/scroll and B returning to the correct parent. Physical hot-plug detection still requires hardware verification. Results pending.

## Release 11: PocketHub 0.3 console library

A curated app library adds case/accent-insensitive name/package search, reversible hiding across Home and every shelf, and an individual/all restore view in Appearance. Hiding preserves pins, order and launch history, including unavailable app entries. The chosen shelf persists independently of connection settings. L2/R2 cycles shelves using atomic preference edits; analog/button reports share a hysteresis latch so duplicate driver reports and held triggers cannot double-step. Modal views suppress shortcuts. Seven domain cases cover filtering/order/search, safe preference fallback and trigger thresholds/deduplication. A ninth native scenario covers search, hide/restore without pin loss, rapid shelf steps, persisted preferences and activity recreation. CI shares one release-series setting between APK and manifest and checks the produced APK identity/version. Results pending.
