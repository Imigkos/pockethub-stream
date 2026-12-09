# Launcher performance

This update distributes an optimized, resource-shrunk release APK with the original permanent signing key. The archive retains the historical `app-debug.apk` filename solely for compatibility with installed hserver updaters; the package inside is a release build.

The console backdrop is static. Short focus animations and navigation sounds remain. The clock updates only when visible, at minute boundaries. Background screen work and artwork requests stop. The decoded artwork cache and wallpaper model reference are cleared, while navigation and view models are retained for return. The optional wallpaper reloads on return.

ROM covers decode to at most 256 pixels per edge; screenshots to at most 768. Decodes share an 8 MiB LRU cache. Currently visible images and the optional full-screen wallpaper are additional to that cache budget. Screen exit/backgrounding cancels artwork requests and clears the decoded cache. Disk artwork remains available offline.

App icons are reused until package changes. Catalogue snapshots are reused instead of rereading the entire JSON after every sync. Catalogue writes serialize one game at a time, and local/remote matching uses indexes instead of repeatedly scanning all local games and recalculating the source hash. Console groupings are reused while focus moves. Returning from a game reuses recent folder scans; Refresh forces a new scan and full server sync.

Server reachability remains live while browsing Emulation. A full catalogue sync occurs when stale by five minutes, platforms change, or Refresh / Sync server is selected. Device level adjustments read volume/brightness only, avoiding storage/network scans on every button press.

## Checks and measurements

One Gradle build produces the optimized release APK plus a source-matched debug target and instrumentation package. Console checks download these packages without compiling again. The actual release APK gets an external navigation check through Home, Apps, Emulation and Settings. Four functional checks run on the test target: controller settings, verified ROM download/offline/removal, background/return behavior, and bounded/shared artwork decoding. This keeps test-framework APIs out of the optimized production dependency graph. Full native coverage remains available manually on the validated source branch. Dedicated server checks run only for server-side changes. Unit tests, full launcher lint, package/version identity and permanent signing checks remain. Test harness sources and the duplicate packaging-time lint pass are excluded.

The one-off `Measure-Launcher.sh` comparison uses the previous installed APK and the new release on the same landscape API 30 emulator, without test instrumentation loaded in the app process. It records process PSS after cold Home, eight Home/Apps/Emulation round trips, and backgrounding, plus idle rendered frames over eight seconds. These are emulator observations with an empty library, not physical-device RAM or battery-life guarantees. Artwork allocation is separately exercised with thirty 1600x1200 generated images.

The validated comparison recorded Home PSS 83.7 -> 30.6 MiB, post-navigation PSS 74.6 -> 35.7 MiB, and background PSS 69.4 -> 33.1 MiB. Idle redraws fell from 138 to zero over eight seconds; APK size fell from 10.55 to 1.57 MiB. See [raw evidence and limitations](VERIFICATION.md). These measurements compare 0.5.90 with validated 0.5.99; the final launcher source is identical apart from version metadata and CI cleanup. Android's task-cleaner estimate is not equivalent to this app's measured process PSS. To compare on a connected device, use `adb shell dumpsys meminfo com.pockethub.launcher` before and after the same browsing session.
