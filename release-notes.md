Launcher performance and lower background overhead
- Optimized, resource-shrunk release APK replaces the development build, using the same permanent signing key.
- Static console backdrop lets the GPU idle. Controller focus animations and browsing sounds remain.
- Shared 8 MiB decoded artwork cache, smaller cover thumbnails, and cancelled offscreen image requests reduce browsing allocations.
- Background screens release compositions, artwork and wallpaper references, then restore navigation on return.
- Reuse installed-app icons, catalogue snapshots and console groupings. Indexed ROM matching avoids repeated full-library searches and source hashing.
- Lightweight connection probes preserve live server/local switching. Full catalogue refresh is throttled to five minutes, or immediate with Refresh / Sync server.
- Device settings stop scanning storage/network on every volume or brightness adjustment.
- CI builds the production APK once and runs focused controller, verified-download and artwork-budget checks. Full native checks remain available manually; server checks run only for server changes.
