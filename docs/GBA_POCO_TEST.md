# GBA on POCO: setup and test

This build adds an Emulation tab with console browsing and recently played games. GBA uses RetroArch/mGBA; the landscape library also discovers other consoles from RomM. Choose one main ROM folder; PocketHub automatically creates its GBA subfolder. PocketHub lists local games and asks RetroArch to open them with mGBA. It does not contain an emulator, ROMs, BIOS files or cloud-save synchronization. Optional server catalogue, metadata and downloads are covered in [RomM setup](ROMM_SETUP.md). Saves belong to RetroArch.

## Set up the phone

1. Update PocketHub over the existing installation using its updater or the signed installable APK from the successful main Actions build. Do not uninstall PocketHub.
2. On the POCO, open [RetroArch's official downloads](https://www.retroarch.com/?page=platforms). Install the Android **64-bit stable** APK. Libretro recommends its website/F-Droid builds over the outdated Play Store builds.
3. Open RetroArch once. Allow the game-file/storage access it requests. PocketHub's folder permission does not grant RetroArch access to the same files.
4. In RetroArch, choose **Main Menu > Online Updater > Core Downloader > Nintendo - Game Boy Advance (mGBA)**. Leave the core directory at its default. If Core Downloader is not shown, use the official website build and check its menu visibility settings.
5. In your file manager, create **Internal storage/ROMs** if you do not already have a main ROM folder.
6. Open PocketHub > **Settings > Emulation > Choose main folder**. In Android's picker, select **Internal storage > ROMs > Use this folder > Allow**. Select the main folder, not GBA. PocketHub prepares a **GBA** subfolder automatically. Read/write folder access is used to create supported console folders; Existing ROMs and saves stay in place; only PocketHub-owned downloads have a confirmed removal action.
7. Put one or two of your own .gba files or individual one-game GBA ZIPs directly in **Internal storage/ROMs/GBA**, then tap **Refresh** in PocketHub. Existing files in GBA are discovered without being copied. Each ZIP must contain one .gba game. Collection archives, nested game folders, 7z/RAR, SD cards and cloud providers are not supported.
8. Test the same file directly inside RetroArch with **Load Core > mGBA**, then **Load Content**. Confirm it runs, then use **Quick Menu > Close Content** and **Main Menu > Quit RetroArch**.
9. In PocketHub, select **Emulation > Game Boy Advance > your game**. It should open directly in RetroArch with mGBA. On POCO you can use touchscreen controls; configure a controller inside RetroArch when available.

If you selected a GBA folder in 0.4.63, that selection remains usable. In Settings > Emulation, choose its parent ROMs folder once to switch to the new layout. Files and saves stay in place.

## Verify before adding more features

- **Local launch:** open Emulation > Game Boy Advance and a game tile with touch; repeat with D-pad/stick + A/Enter if a controller is connected.
- **Save round trip:** make a normal in-game save, use RetroArch's Close Content and Quit RetroArch, reopen the same tile, then load that save. PocketHub never copies or changes it.
- **Return:** Android Home/app switching can return to PocketHub but does not prove RetroArch closed the game. Use RetroArch's close/quit commands when testing saving.
- **Offline:** after the emulator, core and ROM are installed, enable airplane mode and open the game again. No hserver or Apollo connection is required for GBA play.
- **Persistence:** close/reopen PocketHub, then reboot the phone. The main folder, console games and recent launches should return when you open Emulation. PocketHub still starts on Home normally.
- **Navigation:** L1/R1 cycles Home, Apps and Emulation. B leaves setup first, then goes from a console game list to the console browser, then Home. Existing Playnite, Android app shelves, settings and updates should still work.
- **Recent games:** after a successful handoff through PocketHub, return to Emulation and check Recently played. It records launches, not measured playtime. Failed attempts and files no longer present in the library should not appear.
- **Refresh:** add another `.gba` directly in the folder and tap Refresh. Rename/remove a test ROM and refresh; the list should match the folder.

## If something fails

| Symptom | Check |
| --- | --- |
| RetroArch not detected | Install/open the official Android build, return to PocketHub and refresh. If several editions are installed, choose the intended one in Settings > Emulation. |
| No games listed | Choose Local to see on-device games. Put .gba files or one-game GBA ZIPs directly in the GBA subfolder and refresh. Empty files are skipped. |
| Unsupported folder | Choose the main Internal storage/ROMs folder via Android's External Storage provider. This first adapter intentionally rejects SD/cloud/private Android folders. |
| Folder access lost | Choose the same main ROM folder again. ROMs and saves are not deleted. |
| RetroArch opens but the game does not | Test the same file directly inside RetroArch. Confirm mGBA is downloaded, core directory is default, and RetroArch has its own file access. PocketHub cannot inspect its private core directory. |
| Controller works in PocketHub but not the game | Map it in RetroArch under Settings > Input; the launcher does not configure other apps' controls. |
| Save missing | Check RetroArch's Save Files directory, the same core and ROM filename. Do not change emulator editions or rename ROMs during the initial save test. |

Report which test failed, the RetroArch version/package, phone Android version and the exact message. Do not include passwords or updater tokens.

## Developer validation and boundaries

- Local storage enumeration uses Android's persisted document-tree grant (read/write for supported console-folder creation). No broad PocketHub storage permission is added.
- Only the Android external-storage provider's `primary:` documents are translated to physical paths; path traversal/private directories, sibling-prefix escapes, content outside the supported GBA child folder and nested game content are rejected.
- Intent uses the exported RetroActivityFuture activity with ROM, absolute LIBRETRO core, the selected existing CONFIGFILE and the chosen installation's DATADIR/APK/SDCARD/EXTERNAL/IME context. Saved config is the default; automatic and custom existing paths are available. PocketHub never generates or rewrites RetroArch configuration, forces a video driver or quit-on-focus-loss, or manipulates saves. Quit an old RetroArch session once after updating before testing the new handoff.
- Package/core path comes from the chosen installed RetroArch application's data directory. Core existence and access must be verified inside RetroArch; package detection alone is not a readiness check.
- Automated checks cover path validation, Android intent fields, Settings > Emulation navigation, real Android root grants, automatic console-folder creation, scanning/persistence, legacy read-only folder access, recent games and missing-emulator recovery and existing launcher regressions. They do not prove a GBA game runs on the POCO; that is the device test above.

For direct-only video/configuration problems, follow the [saved configuration steps](ROMM_SETUP.md). Audio and the actual RetroArch engine need a physical-device test; CI verifies focus/mute policy, saved preferences and launch fields across package/user paths.

References: [RetroArch Android launch contract](https://docs.libretro.com/guides/cli-intro/#on-android), [official Android installation](https://docs.libretro.com/guides/install-android/), [Android document-tree access](https://developer.android.com/training/data-storage/shared/documents-files).
