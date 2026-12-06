# Verification record · 2026-12-06

## Executed successfully

- `node --test bridge/test/*.test.mjs`: **10 passed, 0 failed** using Node v24.21.0. Tests exercised the production HTTP request handler in process, with real temporary file writes and fake UpSnap responses. They made no real wake requests.
- `node --check bridge/server.mjs` and the test file: JavaScript syntax passed.
- PowerShell AST parsing of Build.ps1 and Publish-Update.ps1: passed.
- Android manifest, style, drawable and FileProvider XML: parsed successfully.
- Gradle 8.9 wrapper JAR retrieved from the official Gradle repository and verified against Git blob SHA `2c3521197d7c4586c843d1d3e9090525f1898cde`. The distribution SHA-256 is pinned in the wrapper properties.
- Upstream Artemis exported activity, `.art` format and package ID, Tailscale automation actions, and UpSnap auth/read/wake/async contracts inspected. Immutable source references are in INTEGRATIONS.md.

## Blocked or not executed

| Check | Actual result |
| --- | --- |
| Gradle/Kotlin tests and Android build | `gradlew.bat --version` stopped because JAVA_HOME is unset and no java command is installed. No Android SDK detected in standard locations. |
| APK delivery | No APK built. Source/build scripts are delivered; this must not be described as a successful Android build. |
| 18 Kotlin core tests | Written but not run, because Gradle cannot start without Java. |
| Android lint / app unit tests | Not run for the same reason. |
| Emulator / physical UI and controller behaviour | Not run. No Android device/emulator connection was available. |
| Real `.art` import and stream handoff | No real export was supplied. Only format/source inspection and synthetic test fixtures exist. |
| Running UpSnap at 100.96.25.125:8091 | Read-only connection attempt failed. Installed version, auth and Apollo record ID could not be verified. |
| Service tests through real HTTP sockets | The execution sandbox rejected localhost connections with EACCES. In-process production-handler tests passed instead. Real HTTP mode remains available using POCKET_TEST_HTTP=true. |
| Container build / deployment | Docker unavailable here; Compose not executed. No hserver/Apollo changes made. |
| In-app APK installation / signature rejection | Implemented but not device-tested. Requires two actual builds and Android's installer. |
| Tailscale on the POCO | Upstream contract verified; installed-version handling not device-tested. |

## Next concrete validation

Install Android Studio with SDK Platform 35, Build-Tools 34.0.0 and Platform-Tools. Run `scripts/Build.ps1 -Install` with the authorized POCO connected. Fix any compiler/lint issues revealed by that first build before treating v0.1 as device-verified. Then follow TESTING.md in demo mode, import the real game export, and configure/test the actual UpSnap installation.

The optional service is a reviewed deployment candidate, not an already deployed service. A user decision is still required before deploying it on hserver.
