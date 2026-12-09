# PocketHub roadmap to 1.0

Updated after verified 0.6.112 (2026-12-09). These are proposed milestone scopes, not dates. Ship each as small, useful updates; avoid making one release depend on every feature in a milestone.

## Shipped baseline

- Playnite-focused Home, curated Android apps, controller navigation, device shortcuts, three themes, wallpaper and navigation sounds.
- Home/Remote routing, live foreground PC status, separate wake progress, Artemis handoff and signed in-app updates through hserver.
- Landscape Emulation with server-discovered consoles, separate Server/Local views, recent games, favorites, metadata/artwork and verified offline downloads.
- Local GBA launching, individual one-game GBA ZIP support, and RetroArch configuration/launch context. Additional core presets exist; catalogue discovery and a preset do not establish tested console compatibility.
- Optimized release APK, static backdrop, shared 8 MiB decoded artwork cache, reused icons/catalogues and reduced polling. Emulator measurements improved; establish physical-device budgets on POCO and MANGMI separately.

## Version plan

| Milestone | Main outcome | Ready when |
| --- | --- | --- |
| Remaining 0.5.x | Fix reported regressions and protect the performance gain. | Current launch, return, download and update flows stay reliable; no unnecessary UI churn or background polling. |
| 0.6.x | Finish the landscape console UI and controller experience. | Browsing, details, menus and return focus feel consistent on POCO and MANGMI; short landscape screens remain readable without a permanent footer. |
| 0.7.x | Make emulation and offline libraries dependable. | Each advertised adapter is tested for launch/return and ROM access; queued downloads, storage management and failure recovery preserve files and saves. |
| 0.8.x | Save protection, device migration and remaining PC controls. | Supported saves can be backed up/restored safely, settings move between devices, and configured PC actions have deliberate confirmation and observed outcomes. |
| 0.9.x | Daily-use beta and release candidates. | Repeated real-device use, upgrades, offline operation, network changes and controller reconnects pass with no critical blockers. |
| 1.0 | Stable daily launcher for remote play and supported local emulation. | Main controller flows, updates, recovery and supported save handling work on both target devices with documented limits. |

## 0.6.x: Home and immersive console browsing

Shipped in 0.6.112:

- Home contains the Playnite action, pinned apps, Browse apps and Emulation entry points. Global tabs and section-switching bumpers are removed.
- Battery and small menu/settings icons occupy the far right; update availability appears as a badge on Settings.
- Emulation starts with a full-screen horizontal console picker. Recently played is always first, followed by discovered consoles with offline vector illustrations. Server/Local switching shares the compact control row.
- Entering a console opens a separate games screen with a compact cover/title list and a larger, uncropped screenshot preview. Search, filters, favorites and game actions remain available there.
- B returns from games to consoles, then Home. Settings return, per-console selections and scroll positions are retained. A dedicated Home button remains a later decision.

Shipped next in the 0.6 series (see [changelog](../CHANGELOG.md)): AMOLED true-black theme, a secondary colour on every theme, brief selection-driven motion, steady PC status on return, non-blocking confirmations, settings that apply during a wake, even app grids, full-height dialogs, readable small text and a console position cue.

Then address remaining clipping/font-scale issues, controller disconnect/reconnect, configurable stick dead zone/repeat speed with reset, and button-label layout choices. A restrained artwork-accent theme can follow; keep animation brief and selection-driven, with static backgrounds as the default. Do not add a permanent bottom button bar or fill Home with dashboards.

Shipped as app version 0.8 (release versions no longer follow these milestone numbers): Home's favorites area became a Continue tile for the last emulated game, the quick menu became a side panel with inline volume and brightness, the Playnite card offers Connect Tailscale when away without VPN, L1/R1 letter jump, idle-only button hints, and status polling that pauses off-screen and backs off when stable.

Home should retain one dominant Playnite action and a Continue tile; pinned apps live in Browse apps. Show accurate PC readiness/connection information; do not infer a live stream or current PC game merely because Artemis opened. Custom Playnite hero artwork is useful without requiring a new streaming API.

## 0.7.x: emulation and offline library

- Maintain an explicit console/emulator/core compatibility matrix. Verify additional cartridge-console adapters individually before calling them supported.
- Add emulator/core profiles per console, with configuration and setup guidance that use signals Android actually exposes.
- Queue downloads, allow browsing during transfers, and provide cancel/retry and per-console storage views. Resume transfers only after server range support and identity/checksum handling are verified.
- Keep downloaded-ROM removal separate from saves and server originals. Make downloaded, server-only and setup-needed states clear.
- Improve large-library search/filtering and ROM-variant details without crowding every tile.
- Preserve main-folder selection with console subfolders. Treat larger archives, disc images, multi-file games and additional standalone emulators as individually tested increments.

Exit: GBA has a verified real-device server -> download -> local play -> return -> offline play loop, and every additional advertised adapter has its own recorded checks. A server-discovered platform may remain browsing-only.

## 0.8.x: save protection, migration and PC control

Deliver in this order rather than as one large update:

1. **Manual GBA save backup/restore.** Verify an accessible save folder for the selected emulator, map saves to ROM identity and keep versioned server backups. Start with normal in-game saves; save states require matching emulator/core versions.
2. **Device migration.** Controller-friendly setup plus export/import of preferences, pins/order, hidden apps and supported launcher/artwork files. Preview imports; exclude credentials and ask for fresh sign-in on the destination device.
3. **Optional save synchronization.** Add Local only / Local + server choices for verified integrations, offline pending uploads, hashes/revisions, history and explicit conflict resolution. Preserve both changed copies. Returning to PocketHub does not prove that the emulator closed or flushed its save. Defer unsupported private-folder integrations instead of claiming universal sync.
4. **Remote-play recovery and PC actions.** React to network/VPN changes, stabilize route selection during wake, and report stale status/retry paths clearly. Add Sleep/Restart/Shut down only through verified fixed-target commands or an authenticated helper, with confirmation and command acceptance distinct from observed PC state.

Exit: perform a POCO -> server -> MANGMI save round trip for a supported setup, restore an older revision, exercise offline/conflict cases, migrate preferences, and verify any advertised PC sleep/wake/power actions on Apollo. See [the emulation integration plan](EMULATION_PLAN.md) for access and save lifecycle constraints.

## 0.9.x: daily-use beta

- Freeze new features and fix reproducible bugs on the actual MANGMI and POCO.
- Exercise controller-only operation, reconnects, external Android panels, repeated Artemis/emulator return, Home/Remote changes and sleep/wake cycles.
- Validate fresh install, upgrades from supported builds, interrupted downloads/updates and lost folder permissions.
- Measure startup/return latency, frame pacing, memory with real artwork/catalogues, and idle power. Keep cache limits and performance regressions visible.
- Audit permissions, storage cleanup, timeouts and redacted diagnostic exports; finish recovery/setup documentation.

## 1.0 release criteria

- Playnite/Artemis and supported local emulation work end to end with a controller.
- PC status stays honest, wake progress stays useful and network failures have clear recovery.
- Updates and migration preserve settings, pins, imported launchers, ROMs and supported save data.
- Local apps and downloaded games remain usable offline.
- Supported save backup/restore works; optional sync has a safe, documented close/conflict workflow.
- No known critical data-loss issue, unintended wake/launch, focus dead end or sustained performance regression in primary flows.

Additional emulator adapters, advanced multi-file/disc workflows, universal cross-emulator saves, PC-side emulation streaming and rich live Playnite session metadata remain optional expansion work. Verify integration capabilities before promising them; do not hold a stable launcher release for an inaccessible emulator's saves.

## Delivery policy

Keep Playnite central, preserve controller/touch recovery and the recent performance gain. Keep monitoring read-only and separate from wake/power actions. Use the original signing key and increasing version codes. Test what a change affects: normal app changes use unit checks, launcher lint, release navigation and four focused functional checks; full native coverage is manual, server checks run for server-side changes, and documentation-only changes do not need a new APK. Follow [verification](VERIFICATION.md), [performance behavior](PERFORMANCE.md) and [incremental releases](INCREMENTAL_RELEASES.md).
