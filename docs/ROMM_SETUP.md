# RomM console library

PocketHub uses RomM 5.5.2 for server consoles, titles, descriptions, covers and screenshots. Games download to the phone and run locally in RetroArch. Saves remain in the emulator; cloud synchronization is not included yet. Apollo, Playnite and the APK updater use their existing settings.

Install new PocketHub builds over the existing app; do not uninstall. Your main folder, tokens, favorites and managed downloads are retained.

## Existing hserver installation

If RomM already works, no server reinstall is needed for the landscape library update. Keep your metadata provider settings, including ScreenScraper, as configured. After adding server games, scan the affected platform with hash calculation enabled and confirm the artwork is present in RomM.

For a fresh server installation, keep Tailscale connected and run from the project folder on the Windows PC:

```powershell
& 'C:\Users\ilias\Desktop\COde\pockethub\scripts\Configure-HserverRomm.ps1'
```

Wait for `VERIFIED: RomM API is responding`. The separate Compose project lives in `/home/imigkos/pockethub-romm` and binds `100.96.25.125:8093`. Reruns preserve credentials, library and database. Back up the entire installation and Docker volumes, not only ROMs. Do not delete `.env` or its database volume independently.

## Upload games

1. Open [RomM on hserver](http://100.96.25.125:8093). Add platforms now or later, then upload games into their correct platform. Server folders use RomM platform identifiers under `library/roms`, for example `gba` and `snes`.
2. GBA accepts an extracted `.gba` or an individual `.zip` containing exactly one `.gba` game. Keep one game per ZIP. No need to unpack an entire collection; whole-collection archives, 7z/RAR and nested ZIPs are outside this update.
3. Other local console adapters accept extracted single-file ROMs. Multi-disc/multi-file games remain visible in the server browser but cannot be downloaded by this iteration.
4. Scan with hashes enabled. Configure a metadata provider and match the game if its cover, description or screenshots are missing. Hash identification alone does not guarantee artwork from a provider. PocketHub displays the metadata already present in RomM.

## Pair PocketHub

1. In RomM user settings, create a **PocketHub** client API token with `platforms.read` and `roms.read`. Copy its `rmm_...` secret or generate a one-time pairing code. Pairing codes expire after five minutes and exchange rotates the token secret; use a different token for each client.
2. In PocketHub open **Settings > Emulation > RomM connection**. Enter `http://100.96.25.125:8093` and the code or token, then **Connect & sync**. This credential is separate from updater and GitHub tokens. Do not paste it into chat.
3. **Choose main folder** once in internal storage, such as `ROMs`. Downloads create their console folder automatically: `ROMs/GBA`, `ROMs/SNES`, and so on. Existing files are kept. A previous direct GBA-folder grant remains readable until you choose its parent.
4. Install RetroArch, grant it file access, and install the core for each console through **Online Updater > Core Downloader**. GBA defaults to `mgba`, GB/GBC to `gambatte`, NES to `fceumm`, SNES to `snes9x`, and the supported Sega cartridge systems to `genesis_plus_gx`. Each platform's core can be changed in PocketHub **Settings > Emulation**. Keep RetroArch's default core directory.

## Browse and play

- **Server** shows games from the reachable server. **Local** shows only ROM files on the device. An authenticated server check runs while the library is visible; a failed check falls back to Local automatically. Cached metadata and previously viewed images remain available for downloaded games. Unseen images use a placeholder. Local scanning completes before background server checks, so an offline server does not block local play.
- Scroll the horizontal console rail, then press **A** to enter its games. The focused cover updates the right-hand screenshot and metadata panel. **B** returns to the console rail, then Home. Touch is supported too.
- **A / Play** starts a local game. **Download & play** verifies and installs a server game first. **Select/Menu, long press, or More** opens actions including **Download only** and **Remove download**. **X** toggles a favorite. Recently played appears when games have been launched successfully through PocketHub.
- **Refresh** rescans local files and refreshes the server catalogue. PocketHub does not silently download the full server collection. Other server consoles are discoverable even if their emulator is not configured; discovery does not install an emulator or guarantee that a RetroArch core exists.
- Downloads verify size and SHA-1 (or MD5), stage the copy and check it again before giving it a playable extension. For GBA ZIPs the checksum belongs to the inner game, matching RomM's archive hashing; PocketHub streams and validates the archive without extracting it to disk, then passes the ZIP to RetroArch. Limits: one GBA per ZIP, at most 64 entries and 64 MiB total expanded data; normal single-file downloads up to 512 MiB; catalogue up to 5,000 games.
- Managed files use `PH-...` names with their original playable extension. Existing ROMs are never overwritten. Matching local originals are adopted only after a filename/size/checksum match and remain protected from removal. Do not rename managed downloads if you want ownership tracking to continue.
- **Remove download** confirms deletion of only the verified managed ROM copy. RetroArch saves, server files and existing local ROMs are kept. Changed or unreadable files are kept. Disconnecting RomM retains downloaded ROMs, titles and removal ownership; the active server metadata cache is cleared.
- Cancel discards an incomplete transfer. Retry starts again. No SD-card launch, resumable transfer, 7z/RAR, multi-disc installation or cloud saves yet.

If the game works when opened directly in RetroArch but loses video, controls or directory settings when launched through PocketHub:

1. In **Settings > Emulation**, select the same RetroArch installation you normally use. Its package is shown there; different editions have separate configurations.
2. Fully Quit any running RetroArch session first. Then open that RetroArch normally from Android. Confirm the working video/controls, choose **Main Menu > Configuration File > Save Current Configuration**, then **Quit RetroArch** fully. Returning Home alone can leave the old native session running.
3. Leave PocketHub **RetroArch configuration** on **Saved config**, then launch the same game again. PocketHub now passes the existing configuration and that installation's own data/APK/storage/input context. It never rewrites the config or chooses a video driver.
4. If you deliberately keep your config elsewhere, set its existing absolute .cfg path under **Custom**. **Automatic** omits CONFIGFILE for builds that resolve their own default correctly. Quit RetroArch before testing a changed selection.

If video is also black when running the game directly in RetroArch, fix the renderer there first: close content, try a supported `vulkan` or `gl` driver, save configuration, quit and restart RetroArch. Keep the driver that already works; PocketHub does not override it.

The right-hand preview uses a larger screenshot backdrop, title and compact facts. **More > Game details** displays the uncropped image and full description; D-pad up/down scrolls that view and B closes it. Browsing sounds use media volume and can be disabled under **Settings > Appearance > Navigation sounds**. Initial/restored focus and duplicate reports are quiet; no sound plays while PocketHub is in the background.

Read-only server status from the Windows PC:

```powershell
& 'C:\Users\ilias\Desktop\COde\pockethub\scripts\Get-HserverRommStatus.ps1'
```

Reference contracts: [RomM 5.5.2](https://github.com/rommapp/romm/releases/tag/5.5.2), [mGBA](https://docs.libretro.com/library/mgba/), [RetroArch archive loading](https://docs.libretro.com/guides/launch-content/) and the installed `/openapi.json`. The adapter requests all platforms, explicit `with_files=true`, file hashes, a single `file_ids` content request and origin-bound resource URLs. Artwork and screenshots never send the client token to third-party hosts.
