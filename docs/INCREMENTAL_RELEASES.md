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

The publisher requires the latest native controller check for the exact build commit/repository to pass before fetching an APK. GitHub token permissions/connectivity are checked with a protected temporary curl configuration before replacing saved automatic-publishing settings. A replacement token can be entered privately with -ReplaceGithubToken; a separate read-only status helper reports container, manifest and publisher status without printing credentials. Local checks: 22 service cases passed; PowerShell syntax, exact payload, metadata and checksum rejection passed. Linux preflight cases and full cloud checks are pending.
