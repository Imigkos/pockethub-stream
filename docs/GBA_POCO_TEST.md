# First GBA iteration: POCO setup and test

This build adds a dedicated GBA tab. PocketHub lists local games and asks RetroArch to open them with mGBA. It does not contain an emulator, ROMs, BIOS files, server downloads, metadata scraping or cloud-save synchronization. Saves belong to RetroArch.

## Set up the phone

1. Update PocketHub over the existing installation using its updater or the signed installable APK from the successful main Actions build. Do not uninstall PocketHub.
2. On the POCO, open [RetroArch's official downloads](https://www.retroarch.com/?page=platforms). Install the Android **64-bit stable** APK. Libretro recommends its website/F-Droid builds over the outdated Play Store builds.
3. Open RetroArch once. Allow the game-file/storage access it requests. PocketHub's folder permission does not grant RetroArch access to the same files.
4. In RetroArch, choose **Main Menu > Online Updater > Core Downloader > Nintendo - Game Boy Advance (mGBA)**. Leave the core directory at its default. If Core Downloader is not shown, use the official website build and check its menu visibility settings.
5. In your file manager, create **Internal storage/ROMs/GBA**. Put one or two of your own extracted `.gba` files directly inside. ZIP archives, SD cards, cloud folders and nested folders are outside this first iteration.
6. In RetroArch, choose **Load Core > mGBA**, then **Load Content** and open one of those games. Confirm it runs, then use **Quick Menu > Close Content** and **Main Menu > Quit RetroArch**. This checks emulator/core/file access separately from the launcher.
7. Open PocketHub > **GBA > Choose GBA folder**. In Android's picker, select **Internal storage > ROMs > GBA > Use this folder > Allow**. If your file manager shows a different provider, use the system picker's Internal storage location. PocketHub only needs read access.
8. Select a game tile. It should open directly in RetroArch with mGBA. On POCO you can use the emulator's touchscreen controls. Configure a Bluetooth/USB controller inside RetroArch when available.

## Verify before adding more features

- **Local launch:** open a tile with touch; repeat with D-pad/stick + A/Enter if a controller is connected.
- **Save round trip:** make a normal in-game save, use RetroArch's Close Content and Quit RetroArch, reopen the same tile, then load that save. PocketHub never copies or changes it.
- **Return:** Android Home/app switching can return to PocketHub but does not prove RetroArch closed the game. Use RetroArch's close/quit commands when testing saving.
- **Offline:** after the emulator, core and ROM are installed, enable airplane mode and open the game again. No hserver or Apollo connection is required for GBA play.
- **Persistence:** close/reopen PocketHub, then reboot the phone. The chosen folder and scanned games should return when you open GBA. GBA is a separate tab; PocketHub still starts on Home normally.
- **Navigation:** L1/R1 cycles Home, Apps and GBA. B leaves GBA setup first, then goes Home. Existing Playnite, Android app shelves, settings and updates should still work.
- **Refresh:** add another `.gba` directly in the folder and tap Refresh. Rename/remove a test ROM and refresh; the list should match the folder.

## If something fails

| Symptom | Check |
| --- | --- |
| RetroArch not detected | Install/open the official Android build, return to PocketHub and refresh. If several editions are installed, choose the intended one in GBA setup. |
| No games listed | Extract ZIPs, use `.gba`, put files directly in the chosen internal-storage folder and refresh. Empty files are skipped. |
| Unsupported folder | Choose Internal storage/ROMs/GBA via Android's External Storage provider. This first adapter intentionally rejects SD/cloud/private Android folders. |
| Folder access lost | Choose the same GBA folder again. ROMs and saves are not deleted. |
| RetroArch opens but the game does not | Test the same file directly inside RetroArch. Confirm mGBA is downloaded, core directory is default, and RetroArch has its own file access. PocketHub cannot inspect its private core directory. |
| Controller works in PocketHub but not the game | Map it in RetroArch under Settings > Input; the launcher does not configure other apps' controls. |
| Save missing | Check RetroArch's Save Files directory, the same core and ROM filename. Do not change emulator editions or rename ROMs during the initial save test. |

Report which test failed, the RetroArch version/package, phone Android version and the exact message. Do not include passwords or updater tokens.

## Developer validation and boundaries

- Local storage enumeration uses Android's persisted, read-only document-tree grant. No broad PocketHub storage permission is added.
- Only the Android external-storage provider's `primary:` documents are translated to physical paths; path traversal/private directories, sibling-prefix escapes and nested content are rejected.
- Intent uses the documented exported RetroActivityFuture activity with `ROM` and `LIBRETRO`. No custom emulator config, forced quit-on-focus-loss, save manipulation or game success claim is made.
- Package/core path comes from the chosen installed RetroArch application's data directory. Core existence and access must be verified inside RetroArch; package detection alone is not a readiness check.
- Automated checks cover path validation, Android intent fields, GBA setup navigation, real Android folder grants/scanning/persistence, missing-emulator recovery and existing launcher regressions. They do not prove a GBA game runs on the POCO; that is the device test above.

References: [RetroArch Android launch contract](https://docs.libretro.com/guides/cli-intro/#on-android), [official Android installation](https://docs.libretro.com/guides/install-android/), [Android document-tree access](https://developer.android.com/training/data-storage/shared/documents-files).
