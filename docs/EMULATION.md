# Emulation

PocketHub's Emulation section lists your games by console, with covers, screenshots and descriptions. Games run locally in RetroArch, so they work offline once they are on the handheld. A [RomM](https://github.com/rommapp/romm) server is optional: it adds a server library with metadata and verified downloads. Saves stay in RetroArch; cloud save sync isn't included yet.

## 1. RetroArch on the handheld

1. Install RetroArch from the [official downloads](https://www.retroarch.com/?page=platforms) (Android 64-bit stable). The website and F-Droid builds are newer than the Play Store one.
2. Open RetroArch once and allow the file access it asks for. PocketHub's folder permission doesn't cover RetroArch.
3. For each console, install a core with **Main Menu > Online Updater > Core Downloader**. PocketHub's defaults are `mgba` for GBA, `gambatte` for GB/GBC, `fceumm` for NES, `snes9x` for SNES and `genesis_plus_gx` for Sega cartridge systems. You can change the core per console in **Settings > Emulation**. Keep RetroArch's default core directory.
4. Check a game runs when opened directly in RetroArch before launching it through PocketHub.

## 2. Your ROM folder

1. Create a main folder in internal storage or on the SD card, such as `ROMs`.
2. In PocketHub open **Settings > Emulation > Choose main folder** and select that folder (not a console subfolder). PocketHub creates console folders such as `ROMs/GBA` and `ROMs/SNES` as needed.
3. Put your own ROMs in the matching console folder and press **Refresh**. Existing files are found in place, never copied or overwritten.

GBA accepts `.gba` files or ZIPs that hold exactly one `.gba` game. Other consoles take extracted ROMs. A disc game with several files goes in a folder of its own inside the console folder, such as `ROMs/PSX/Game/Game.cue`. Collection archives, deeper folders and 7z/RAR aren't supported.

## 3. RomM server (optional)

The `romm/` folder has a Docker Compose project pinned to RomM 5.5.2 with MariaDB, and `scripts/Install-HserverRomm.sh` installs it. On the server (Linux with Docker, `openssl`, `curl` and `python3`), put `romm/compose.yaml`, `romm/config.yml` and the installer, renamed `install.sh`, in one folder and run:

```sh
ROMM_SETUP_BIND_IP=192.168.1.20 bash install.sh
```

Use the server's own LAN or Tailscale IPv4 address. The installer creates `~/pockethub-romm`, generates database and auth secrets into a private `.env`, starts the stack and waits until the API answers at `http://SERVER-ADDRESS:8093`. Rerunning it keeps your credentials, library and database. Back up the whole folder and its Docker volumes, not only the ROMs. Open RomM and create the first administrator.

Then, in RomM:

1. Add platforms and upload games into the right platform. Server folders use RomM platform IDs under `library/roms`, such as `gba` and `snes`. Multi-file and multi-disc games download when all their files are side by side in the game's folder and have hashes.
2. Scan with hash calculation enabled. Configure a metadata provider (for example ScreenScraper or IGDB) and match any game that is missing artwork. PocketHub shows the metadata RomM already has.
3. In your RomM user settings, create a client API token for PocketHub with `platforms.read` and `roms.read`, or generate a one-time pairing code (valid for five minutes). Use a separate token for each device.

In PocketHub open **Settings > Emulation > RomM connection**, enter `http://SERVER-ADDRESS:8093` and the code or token, then **Connect & sync**. This credential is separate from the update service.

## Browse and play

- **Server** shows games from RomM. **Local** shows only ROM files on the device. An authenticated server check runs while the library is visible; a failed check falls back to Local automatically and shows an offline bar with **Retry**. While RomM is offline, **Server** still opens the saved catalogue to browse, and downloads wait until it is back. Cached metadata and previously viewed images remain available for downloaded games. Unseen images use a placeholder. Local scanning completes before background server checks, so an offline server does not block local play.
- Scroll the horizontal console rail, then press **A** to enter its games. The focused cover updates the right-hand screenshot and metadata panel. **B** returns to the console rail, then Home. Touch is supported too.
- **A / Play** starts a local game. **Download & play** verifies and installs a server game first. **Select/Menu, long press, or More** opens actions including **Download only** and **Remove download**. **X** toggles a favorite. Recently played appears when games have been launched successfully through PocketHub.
- Inside a console, **All / Favorites / Downloaded** filter, **Search** matches titles and file names, and **Sort** cycles A–Z, Last played and Newest. The details show when a game was last played and the playtime from this handheld (time spent away from PocketHub after starting it, at most 8 hours a session).
- **Refresh** rescans local files and refreshes the server catalogue. PocketHub does not silently download the full server collection. Other server consoles are discoverable even if their emulator is not configured; discovery does not install an emulator or guarantee that a RetroArch core exists.
- Downloads verify size and SHA-1 (or MD5), stage the copy and check it again before giving it a playable extension. For GBA ZIPs the checksum belongs to the inner game, matching RomM's archive hashing; PocketHub streams and validates the archive without extracting it to disk, then passes the ZIP to RetroArch. Limits: one GBA per ZIP, at most 64 entries and 64 MiB total expanded data; catalogue up to 5,000 games.
- Managed files use `PH-...` names with their original playable extension. Existing ROMs are never overwritten. Matching local originals are adopted only after a filename/size/checksum match and remain protected from removal. Do not rename managed downloads if you want ownership tracking to continue.
- **Remove download** confirms deletion of only the verified managed ROM copy. RetroArch saves, server files and existing local ROMs are kept. Changed or unreadable files are kept. Disconnecting RomM retains downloaded ROMs, titles and removal ownership; the active server metadata cache is cleared.
- A dropped connection continues where it stopped; what arrived is kept for 3 days for the next try. Cancel discards it. No 7z/RAR or cloud saves yet.

If the game works when opened directly in RetroArch but loses video, controls or directory settings when launched through PocketHub:

1. In **Settings > Emulation**, select the same RetroArch installation you normally use. Its package is shown there; different editions have separate configurations.
2. Fully Quit any running RetroArch session first. Then open that RetroArch normally from Android. Confirm the working video/controls, choose **Main Menu > Configuration File > Save Current Configuration**, then **Quit RetroArch** fully. Returning Home alone can leave the old native session running.
3. Leave PocketHub **RetroArch configuration** on **Saved config**, then launch the same game again. PocketHub now passes the existing configuration and that installation's own data/APK/storage/input context. It never rewrites the config or chooses a video driver.
4. If you deliberately keep your config elsewhere, set its existing absolute .cfg path under **Custom**. **Automatic** omits CONFIGFILE for builds that resolve their own default correctly. Quit RetroArch before testing a changed selection.

If video is also black when running the game directly in RetroArch, fix the renderer there first: close content, try a supported `vulkan` or `gl` driver, save configuration, quit and restart RetroArch. Keep the driver that already works; PocketHub does not override it.

The right-hand preview uses a larger screenshot backdrop, title and compact facts. **More > Game details** displays the uncropped image and full description; D-pad up/down scrolls that view and B closes it. Browsing sounds use media volume and can be disabled under **Settings > Appearance > Navigation sounds**. Initial/restored focus and duplicate reports are quiet; no sound plays while PocketHub is in the background.

## References

Reference contracts: [RomM 5.5.2](https://github.com/rommapp/romm/releases/tag/5.5.2), [mGBA](https://docs.libretro.com/library/mgba/), [RetroArch archive loading](https://docs.libretro.com/guides/launch-content/) and the installed `/openapi.json`. The adapter requests all platforms, explicit `with_files=true`, file hashes, a single `file_ids` content request and origin-bound resource URLs. Artwork and screenshots never send the client token to third-party hosts.
