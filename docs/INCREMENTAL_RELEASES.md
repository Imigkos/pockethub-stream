# Incremental PocketHub releases — 2026-12-08

Baseline: main `9bc9342def733973292c44e193b5307011045941`, signed 0.2.34. Android build, native controller/touch tests and updater setup checks passed.

## Release 1: update recovery

Verified downloads keep a private recovery record with version, digest and release notes; no token is written to it. Recovery verifies size, hash, package identity, version and signing key again. Interrupted or invalid downloads are discarded. Successful installation retires the old cached APK. Server check failures and cancellation preserve a valid pending installation, and Updates can remove it explicitly.

Seven file-based regression cases cover restart, same-size corruption, wrong signature, already-installed versions, interrupted records, newer-file replacement, cancellation and credential-bearing metadata rejection. Cloud Android/JVM/lint and native controller results will be recorded after completion.

The requested account usage check returned a host-tool error. Remaining percentage is unavailable; this is not interpreted as zero remaining or as an approval. Checks will be retried between releases. No server setup, token rotation, wake or VPN changes are performed without a working connection.
