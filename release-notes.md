PocketHub 0.4 - GBA local-play first iteration

- New Game Boy Advance tab with controller-friendly game tiles and in-app setup steps.
- Choose an internal-storage folder and scan extracted .gba files directly inside it; folder access persists across restarts.
- Direct RetroArch + mGBA handoff with installed-package detection and a choice when multiple RetroArch editions are installed.
- Refresh the game list after returning from the emulator; report missing ROMs or lost folder permission.
- L1/R1 cycles Home, Apps and GBA. B leaves GBA setup, then returns Home.
- Compact header accommodates the additional tab on phone-sized layouts.

This iteration plays local GBA files only. RetroArch owns saves and controller mappings. Server ROM downloads, cover metadata and cloud saves are not included yet. No ROMs, BIOS files or emulator binaries are bundled.
