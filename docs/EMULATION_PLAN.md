# Emulation and server-library integration

Status: the user confirmed local GBA video/play on POCO and configured RomM metadata on hserver. The 0.5 update rebuilds Emulation for landscape, discovers server consoles, separates Server/Local views, adds cached screenshot/details previews and supports one-game GBA ZIPs. Core presets cover common cartridge consoles; discovery does not guarantee emulator compatibility. Save synchronization remains future work. See [server setup](ROMM_SETUP.md) and [POCO tests](GBA_POCO_TEST.md).

## Architecture and future save support

| Component | Responsibility |
| --- | --- |
| PocketHub | Controller library, cached metadata/art, download management, emulator selection/launch and supported save-sync status/actions. |
| Android emulators | Run games on the handheld and write their local saves. |
| hserver | Store ROMs, metadata/artwork and versioned save assets, with persistent storage/backups and authenticated access. |

Implemented backend: RomM 5.5.2 in its own Docker Compose project, accessible over the existing LAN/Tailscale network. Its API and metadata providers supply the server library; PocketHub remains the native handheld interface. The pinned API and authentication contracts are exercised in CI; recheck them before upgrading RomM.

Keep the Playnite entry available and add a dedicated emulation/system-library view. Server emulation is not required for this local-emulator design.

## ROM and metadata workflow

1. Index the server collection by platform and ROM identity; retain variant/revision information and content hashes.
2. Obtain metadata/artwork on the server and cache a useful subset on the handheld for offline browsing.
3. Show Download & Play for server-only entries and Play for verified local copies.
4. Support cancellable transfers, free-space checks and checksum verification before launch. Retry currently starts from zero; resumable transfers remain future work.
5. Launch through a tested adapter for the chosen emulator/core. Check package/core availability and its supported path/URI handoff.
6. Make removing a local download independent of saves, metadata and the server ROM.

Downloaded ROMs run locally, so the server can be unavailable during offline play. Multi-file games need a complete verified set. Firmware/core requirements belong in the adapter's setup checklist.

## Save modes

| Mode | Behaviour |
| --- | --- |
| Local only | Save on the device; server sync is disabled. |
| Local + server sync | Keep a local playable copy and synchronize supported saves when access is available. |
| Manual backup/restore | Explicit transfer for users/emulators that need it. |

Assign each save folder one sync owner: either the emulator's supported native sync or PocketHub-managed sync. Evaluate native RetroArch/RomM WebDAV integration for supported builds; validate the Android build and launch behaviour on the actual device.

For PocketHub-managed saves:

- Associate saves with user, ROM identity/variant, emulator/core and format. Match filenames/paths required by the emulator.
- Establish a safe local/server baseline when first enabling sync.
- Compare content hashes and server revisions with the last acknowledged sync. Keep both versions when both sides changed.
- Pull an accepted server revision before starting the game and upload only after a supported close/flush workflow.
- Queue pending uploads offline and show Local, Pending, Synced, Conflict or Needs setup accurately.
- Preserve server history and provide explicit restore. Stage complete multi-file save sets before committing them.

Returning to PocketHub does not prove that the emulator closed its content or flushed its save. A folder watcher alone cannot establish that it is safe to replace a running emulator's files.

## Compatibility gates

- **Android access:** user-selected shared folders, emulator-provided access or native/export integration must be verified. Android 11+ restricts document-picker access to Android/data and Android/obb; save sync cannot assume access to every emulator's private folders.
- **In-game saves versus states:** support normal game saves first. State snapshots require compatible emulator/core builds; synchronization does not convert formats.
- **Native cloud sync:** the current RomM guide requires RetroArch 1.22+ with Cloud Sync/WebDAV. Its documented frontend launch race can load the old local save before startup sync finishes. Verify a safe prelaunch workflow before offering one-button cloud resume.
- **API visibility:** show native-sync state only when a reliable supported signal exists. Surface a manual sync/setup step when the integration cannot report completion.
- **Credentials:** keep metadata-provider keys server-side and use a restricted library/save account for the handheld. Use separate credentials/storage from the APK updater.

## Incremental delivery

1. **Local launch prototype:** one tested emulator, a small ROM set, folder setup and controller launch/return.
2. **Server library:** RomM connection, platform shelves, metadata/artwork cache and verified offline downloads.
3. **Save backup:** local-only mode plus manual versioned upload/restore for a supported emulator.
4. **Safe synchronization:** prelaunch/close handling, offline queue, conflicts, history and a second-device round trip.
5. **Additional emulators:** expand a compatibility matrix covering launch, ROM access, save access, native sync and state compatibility.

Exit checks include server offline, interrupted downloads/uploads, a still-running emulator, conflicting saves, an emulator/core update, ROM variants, folder-permission loss and device migration. Keep the existing Playnite/update regression suite throughout.

## Primary references checked on 2026-12-08

- [RomM API](https://docs.romm.app/latest/developers/api-reference/) and [metadata providers](https://docs.romm.app/latest/getting-started/metadata-providers/).
- [RetroArch Android launch interface](https://docs.libretro.com/guides/cli-intro/#on-android) and [directory configuration](https://docs.libretro.com/guides/change-directories/).
- [Android document/folder access restrictions](https://developer.android.com/training/data-storage/shared/documents-files).
- [RetroArch Cloud Sync](https://docs.libretro.com/guides/retroarch-cloud-sync/) and [RomM integration/known frontend-launch issue](https://docs.romm.app/latest/ecosystem/retroarch-cloud-sync/).
- [Save-file and state compatibility](https://docs.romm.app/latest/using/saves-and-states/).
