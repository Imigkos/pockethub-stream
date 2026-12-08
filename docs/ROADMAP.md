# PocketHub roadmap to 1.0

Starting point: verified 0.3.59. PocketHub centres on one Playnite launch card, a curated Android app library, and controller navigation on the MANGMI Pocket Max, with the POCO as a second supported device.

Advance by passing each milestone's exit checks. Deliver its work in smaller builds rather than holding all changes for one large release.

## Finish 0.3.x: verify delivery

- Confirm hserver can read the private repository after the Actions permission correction.
- Confirm it publishes a successful signed main build and the phone downloads/installs it through PocketHub.
- Validate the current server publisher against the controller-check gate; update its software if necessary.
- Preserve the existing phone update URL/read token, imported Playnite launcher and settings.

Exit: a complete GitHub -> hserver -> phone update succeeds and retains user data. The permission change has been reported; the resulting successful sync still needs status output.

## 0.4.x: first local GBA integration and handheld polish

- First emulation increment: one main ROM folder with automatic GBA child-folder preparation, console browser/recent games, RetroArch/mGBA launch adapter, controller game tiles and POCO setup/test guide. Saves remain local in RetroArch.
- Local launch now works on the POCO after fixing RetroArch video settings. Verify the in-game save round trip separately.
- RomM catalogue, cached metadata/art, verified GBA downloads, favorites and protected local removal are implemented; validate the server installation and real-device download/play flow next. Cloud-save synchronization remains a later milestone.

- Test on the actual MANGMI at its native landscape resolution, alongside the POCO.
- Fix clipping, focus and system-bar issues across supported densities and font scales.
- Make stick dead zone/repeat speed configurable with safe defaults and a reset action.
- Add button-label layout choices and verify consistent A/B behaviour across screens, dialogs and text entry.
- Cover controller connection/disconnection and returning from Android panels/Artemis.
- Measure startup time, frame pacing, memory and idle power use; establish device-specific budgets.

Exit: the primary flows work with a controller end to end; touch remains a recovery path. Record real-device results separately from emulator tests.

## 0.5.x: setup and device migration

- Add a controller-friendly first-run setup for Playnite import, Home/Remote addresses, UpSnap account and update service.
- Show a short setup checklist with a read-only connection test and a clear next action for each failure.
- Export/import preferences, pins/order, hidden apps and supported launcher/artwork files with an import preview.
- Exclude credentials from ordinary exports; request fresh sign-in/read-token entry on the destination device.
- Keep setup available later under Advanced.

Exit: move a configured POCO installation to the MANGMI without rebuilding its library/preferences by hand. Invalid imports leave the existing setup usable.

## 0.6.x: dependable remote-play automation

- Refresh connectivity promptly when Wi-Fi/VPN/network availability changes.
- Improve Home/Remote selection stability and retain a fixed route throughout each wake attempt.
- Request Tailscale connection during remote launch when configured; verify service reachability and surface any Android/user action needed.
- Provide clear reconnect, timeout and retry paths after interrupted launches or network loss.
- Show whether PC status is current, checking or stale, with the last successful observation.

Exit: exercise home Wi-Fi, remote access, an asleep PC, unavailable services, network changes and return from Artemis. Status observations remain read-only; a client launch alone never proves an active stream.

## 0.7.x: PC power controls

- Add configured Sleep, Restart and Shut down actions with deliberate confirmation.
- Enable actions through verified UpSnap command support or a small authenticated Windows helper.
- Bind actions to the configured Apollo host and fixed operations.
- Show supported/available actions and report command acceptance separately from the observed power state.
- Verify sleep -> wake -> Playnite recovery and interruption handling.

Exit: supported operations work on the real host, accidental activation is prevented, and unsupported operations remain unavailable. Wake & Play stays the primary home action.

## 0.8.x: finish the daily console experience

- Add useful home options: app-tile sizing/density, hero artwork and quick-menu ordering.
- Add an OLED-oriented black theme and refine contrast/readability.
- Improve update/download progress and actionable recovery messages.
- Add an optional diagnostic export with tokens, passwords and credential-bearing URLs removed.
- Finish offline guidance, empty states and accessibility feedback.

Exit: personalization stays consistent across restarts/upgrades, diagnostic exports are checked for secret leakage, and the launcher remains usable with the PC/server offline.

## 0.9.x: daily-use beta and release candidates

- Freeze the feature list and concentrate on reproducible bugs, performance and migration.
- Run a daily-use beta on the MANGMI and POCO; include repeated launch/return, sleep/wake, controller reconnect and update cycles.
- Audit permissions, network timeouts, lifecycle behaviour, storage cleanup and redacted errors.
- Exercise fresh installation and upgrades from older supported builds, including interrupted updates and settings migration.
- Finish recovery/setup documentation and record remaining hardware limitations.

Exit: the beta has no known critical blockers, data-loss regressions, unintended launches/wakes or focus dead ends in primary flows. Performance meets the budgets established on the target devices.

## 1.0: stable daily launcher

Release when:

- Wake -> Playnite/Artemis -> return works reliably on Home and Remote routes.
- Primary flows work with the handheld controller and recover cleanly from external Android screens.
- Signed in-app updates and migration preserve settings, pins, launcher imports and artwork.
- Offline/server-unavailable states remain clear and local Android apps remain accessible.
- The real-device beta, security review and documented recovery paths are complete.

## Future track: emulation and server library

Add native-emulator launching, a server ROM/metadata library, offline downloads and optional local/server save synchronization. Evaluate RomM as the backend and integrate emulators one at a time, with verified Android file access and save lifecycle handling.

Delivery order: local launch prototype -> server catalogue/downloads -> manual save backup -> conflict-safe synchronization -> additional emulator adapters. Release placement remains open while the launcher milestones progress. See the [emulation integration plan](EMULATION_PLAN.md) for architecture, compatibility constraints and acceptance checks.

## Integration and release rules

- Verify Apollo/Artemis capabilities before integrating new launch/session/streaming controls. Streaming presets belong on the roadmap only when a supported client interface is confirmed.
- Keep status monitoring independent of wake commands and appearance preferences.
- Validate source on a branch before promoting main, retain the original signing key and increasing version codes, and require matching main controller checks before automatic publication.
- Follow the existing [verification record](VERIFICATION.md) and [test guide](TESTING.md). Track shipped work in [incremental releases](INCREMENTAL_RELEASES.md).
