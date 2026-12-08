# Incremental PocketHub releases — 2026-12-08

Baseline: main `9bc9342def733973292c44e193b5307011045941`, signed 0.2.34. Android build, native controller/touch tests and updater setup checks passed.

## Release 1: update recovery

Verified downloads keep a private recovery record with version, digest and release notes; no token is written to it. Recovery verifies size, hash, package identity, version and signing key again. Interrupted or invalid downloads are discarded. Successful installation retires the old cached APK. Server check failures and cancellation preserve a valid pending installation, and Updates can remove it explicitly.

Seven file-based regression cases cover restart, same-size corruption, wrong signature, already-installed versions, interrupted records, newer-file replacement, cancellation and credential-bearing metadata rejection. [Signed 0.2.35 build](https://github.com/Imigkos/pockethub/actions/runs/47954156283) and [native UI checks](https://github.com/Imigkos/pockethub/actions/runs/47954156331) passed. [APK ZIP](https://github.com/Imigkos/pockethub/actions/runs/47954156283/artifacts/16121171201).

The requested account usage check repeatedly returned a host-tool error. Remaining percentage is unavailable. Checks will be retried between releases. No live server setup, token rotation, wake or VPN changes are performed without a working connection.

## Release 2: Android app shelves

All, Pinned and Recent filters use large controller-focusable buttons. PocketHub records only apps successfully launched from its own UI, keeps at most twelve recent entries, and can clear history. No app-usage permission or background monitoring is added. Recent ordering ignores missing/uninstalled apps and duplicate records. Unit checks cover malformed/bounded history and shelf ordering; a native scenario covers recent order, controller X pinning, shelf filtering, clear and B back.
