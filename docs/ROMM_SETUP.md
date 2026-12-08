# Server GBA library

PocketHub uses RomM 5.5.2 for server ROMs, titles, descriptions and covers. GBA runs locally through RetroArch/mGBA after a verified download. This does not change Apollo, Playnite or the APK updater. Save synchronization is not included yet.

First update PocketHub using its existing updater or the signed installable APK from the successful main Actions build. Install over the existing app; do not uninstall. Keep the existing APK updater URL and token unchanged.

## 1. Install on hserver from your Windows PC

Keep Tailscale connected. From the updated project folder, run:

```powershell
& 'C:\Users\ilias\Desktop\COde\pockethub\scripts\Configure-HserverRomm.ps1'
```

Enter the server SSH password when prompted. Wait for `VERIFIED: RomM API is responding`. The first image pull may take several minutes. This installs a separate Docker Compose project in `/home/imigkos/pockethub-romm`, binds only `100.96.25.125:8093`, and enables restart after reboot. Reruns preserve credentials, library, metadata and database. Do not delete `.env` or the database volume: they must remain together. Back up the entire installation and Docker volumes, not just ROMs.

## 2. Add games and metadata

1. Open [RomM on hserver](http://100.96.25.125:8093) from a Tailscale-connected device. Create the first administrator immediately.
2. Put extracted `.gba` files under `/home/imigkos/pockethub-romm/library/roms/gba` using your normal file transfer, or upload them through RomM's web interface to the GBA platform. No ZIPs or multi-file games in this iteration.
3. Run a full library scan with hash calculation enabled. The supplied configuration keeps hash calculation on. Hasheous is enabled without an API key; recognised ROM hashes can supply metadata and artwork. Unmatched games may need manual matching or another provider configured in RomM.
4. Confirm the games and covers appear in RomM. Scan again after adding or replacing server files.

## 3. Pair PocketHub

1. In RomM's user settings, find **Client API tokens**, create **PocketHub** and select only `platforms.read` and `roms.read`. Set an expiry that suits your use. If the owner account's permissions change, check the token again.
2. Copy the `rmm_...` token, or generate its one-time pairing code. Pairing codes expire after five minutes; exchanging one rotates that token's secret. Do not reuse the same client token on another app/device if you plan to rotate it.
3. In PocketHub open **Emulation > Library setup > RomM connection**.
4. Set `http://100.96.25.125:8093` and enter the code or token. Choose **Connect & sync**. This token is separate from the APK updater and GitHub tokens. Do not paste credentials into chat.
5. Choose your main internal-storage ROM folder once, if you have not already. PocketHub creates its GBA child. RetroArch still needs its own file access and installed mGBA core.
6. Open **Emulation > Game Boy Advance**. A server game opens details with **Download only** and **Download & play**. PocketHub checks free space, exact byte count and SHA-1 (or MD5 when SHA-1 is unavailable), then verifies the copied document before making it playable. Missing hashes block downloads until a server scan supplies them.

## Daily use and limits

- **A:** play a local game; open details for a server-only game. **Select/Menu or long press:** details. **X:** favorite. Filter All / On device / Server / Favorites.
- **Sync** refreshes metadata. Previously cached catalogue and viewed artwork remain available offline; unseen covers use placeholders. Downloaded games can play without hserver. PocketHub does not silently download your entire server collection.
- Downloads use app-owned `PH-...gba` filenames so existing games cannot be replaced. Display titles come from the cached catalogue. Do not rename managed downloads if you want PocketHub to track ownership. A same-name/size local original is adopted only after its checksum matches, and it remains protected from removal.
- Cancel works during transfer; retry starts again. Temporary bytes never appear as playable games. Installation finishes after verification. A process kill during document installation can leave a hidden `.part` file in GBA; it is ignored by scanning and can be removed with a file manager.
- Details > **Remove download** confirms deletion of that one app-owned local ROM only. Close the game in RetroArch first. Saves, server originals and artwork are kept. Changed local ROMs are protected from removal. PocketHub does not delete server files or synchronize saves.
- RetroArch saves may use the ROM basename. Managed names remain stable across removal/re-download when the server address, ROM ID and hash remain unchanged. Moving a ROM between filenames or changing its hash is not a save migration; back up saves separately before doing that.
- If a downloaded ROM was changed outside PocketHub, move the changed file out of GBA with your file manager, refresh the library, then download a matching copy again. PocketHub keeps changed files rather than overwriting or deleting them.
- **Emulator settings** opens RetroArch. PocketHub does not change its private configuration. For audio with no picture, close content, try another supported video driver (`gl`/`vulkan`), save the configuration, quit and restart RetroArch, then test the game directly there first. Re-pairing PocketHub will not fix a RetroArch renderer issue.
- Up to 5,000 catalogue entries, raw `.gba` files up to 64 MiB, internal phone storage, official RetroArch packages and mGBA only. No SD-card launch, archives, resumable transfer, automatic scans or cloud saves yet.

Read-only server status from the PC:

```powershell
& 'C:\Users\ilias\Desktop\COde\pockethub\scripts\Get-HserverRommStatus.ps1'
```

Reference contracts: [RomM 5.5.2](https://github.com/rommapp/romm/releases/tag/5.5.2), [metadata providers](https://docs.romm.app/latest/getting-started/metadata-providers/), and the installed `/openapi.json`. The adapter uses platform slug `gba`, explicit `with_files=true`, file hashes, a single `file_ids` content request and origin-bound resource URLs.
