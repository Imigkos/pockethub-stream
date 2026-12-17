# PocketHub Stream

PocketHub Stream is a controller-first Android launcher for a gaming handheld (a Mangmi Pocket Max) that streams games from your PC right inside the app. It puts PC streaming, local emulation and your Android apps behind one console-style Home screen, and talks to a small home server so you can wake your gaming PC and play whether you're at home or away.

> [!IMPORTANT]
> **Personal project, shared as is.** It is built for one person's own handheld, gaming PC and home server. There is no support and no promise that it works on your setup. Use it at your own risk.
>
> **Not affiliated** with Moonlight, Artemis, Apollo, Sunshine, LizardByte, NVIDIA or Mangmi. Their names appear only to describe compatibility and credit their work.

It runs as a normal app. It only becomes your Home app if you pick it in Android's default-apps settings, and never switches that on its own.

## What it does

- **Play on your PC.** The PC card on Home wakes your gaming PC, waits until Apollo is ready and streams the game inside the app. The first stream shows a one-time PIN to enter in Apollo. Live status shows whether the PC is on, asleep or ready. See [streaming](docs/STREAMING.md).
- **Every PC game on its own.** The PC games page reads Apollo's app list and box art straight from the PC (Apollo's Playnite sync puts every Playnite game there), keeps a copy for when the PC sleeps, and Home shows the game you last started. Search, sort (recent, A–Z, most played), and each game's page shows when you last played it and your playtime from the handheld.
- **Stream presets.** A Home Wi-Fi and a Remote preset for resolution, frame rate and bitrate, picked automatically by route, plus per-game values next to Play.
- **Resume or quit what's running.** When Apollo is already running a game, Home's PC card offers to resume it or close it.
- **Home or away, automatically.** The app checks whether it can reach your PC on the local network and otherwise uses the Tailscale route. You can force Home or Remote. Away with Tailscale off, the main button offers to connect Tailscale.
- **PC power.** Wake the PC, or put it to sleep from the quick menu, through UpSnap.
- **Emulation library.** Browse your RomM server's consoles and games, with search, filters and sort, download games with checksum verification and play them offline in RetroArch. Local ROMs in your own folder show up too. When RomM is unreachable, the saved catalogue stays browsable.
- **Android apps.** A curated app library with All, Pinned and Recent shelves, search, letter jump, reversible hiding, and a pinned order you arrange yourself.
- **Quick menu.** Volume and brightness, play location, wake, PC power, Tailscale, the controller guide and Settings.
- **Themes.** Twenty-one console themes (palette, type, corners, cursor and backdrop), optional background artwork and per-theme artwork, reduced motion and navigation sounds. The stream's menu and messages follow the theme. See [themes](docs/THEMES.md).
- **Updates.** Settings > Updates installs new releases from this repository, verified against the app's signing key, and shows what's new once the update starts. See [updates](docs/UPDATES.md).
- **Backup.** Settings > Advanced backs up settings, pins, stream values and play history to a file and restores them, and resets look and stream settings to defaults.
- **Demo mode.** Try the whole wake-and-play flow without any server.

## Controls

| Button | Action |
| --- | --- |
| D-pad / left stick | Move focus |
| A | Select |
| B | Back |
| X | Pin or unpin an app; favourite a game |
| Y | Quick menu |
| Start | Open or close Settings (saves on Advanced pages) |
| Select / Menu, or long press | Actions for the focused app or game |
| L1 / R1 | Letter jump in Browse apps; switch sections in Settings |
| L2 / R2 | Switch app shelves; switch consoles in Emulation |

Touch works everywhere as well. The full button map is in **Settings > About** and in the controller guide.

## What you need

The app works on its own for Android apps and local emulation. The PC and server features use these services, all optional:

| Where | Service | Used for |
| --- | --- | --- |
| Handheld | [Tailscale](https://tailscale.com/download/android) | Reaching home when you are away |
| Handheld | [RetroArch](https://www.retroarch.com/?page=platforms) | Running emulated games |
| Gaming PC | [Apollo](https://github.com/ClassicOldSong/Apollo) and Playnite | Game streaming |
| Home server | [UpSnap](https://github.com/seriousm4x/UpSnap) | Waking the PC (Wake-on-LAN) |
| Home server | [RomM](https://github.com/rommapp/romm) | Emulation library, metadata and downloads |
| Home server | The home service ([bridge](bridge/README.md)) | Stream stats, optional wake endpoint |

Keep every service private to your LAN and Tailscale network; none of them should be exposed to the internet.

## Set it up

1. **Install** the APK from the latest [release](https://github.com/Imigkos/pockethub-stream/releases). Later versions arrive through Settings > Updates.
2. **Try Demo mode first.** **Settings > Advanced > Demo & troubleshooting**, turn Demo mode on, save with Start and select the PC card.
3. **Connect your PC.** Follow [setup](docs/SETUP.md) for Apollo, the launcher file, and your Home (LAN) and Remote (Tailscale) addresses.
4. **Add wake.** Sign in under **Settings > Advanced > UpSnap account** and pick your PC.
5. **Add emulation.** Install RetroArch, choose a ROM folder and optionally connect RomM. See [emulation](docs/EMULATION.md).

Turn Demo mode off again when your real setup is in place.

## Documentation

- [Setup](docs/SETUP.md): server services, Home and Remote addresses, wake and streaming.
- [Streaming](docs/STREAMING.md): playing, stream settings and how the stream client fits in.
- [Emulation](docs/EMULATION.md): RetroArch, ROM folders and the RomM library.
- [Updates](docs/UPDATES.md): in-app updates and publishing a release.
- [Building](docs/BUILDING.md): cloud and local builds, signing, versioning and tests.
- [Integrations](docs/INTEGRATIONS.md): the Apollo, Tailscale and UpSnap contracts the app relies on.
- [Themes](docs/THEMES.md): palettes and colour rules.
- [Home service](bridge/README.md): installing the bridge on hserver.
- [Changelog](CHANGELOG.md).

## Licence and credits

PocketHub Stream is licensed under the **GNU General Public License v3** ([LICENSE](LICENSE)), because it contains GPLv3 code:

- The streaming client in [`stream/`](stream/) comes from **Artemis** (ClassicOldSong/moonlight-android), a fork of **Moonlight for Android** by Cameron Gutman and the Moonlight contributors. [stream/UPSTREAM.md](stream/UPSTREAM.md) lists what was changed.
- **Snapdragon Game Super Resolution** v1 by Qualcomm Innovation Center (BSD-3-Clause, [licence](stream/src/main/assets/sgsr/LICENSE.txt)) for the optional stream upscaling.
- **moonlight-common-c** (ClassicOldSong's fork of the Moonlight core), with **ENet** (MIT), and prebuilt **OpenSSL** and **Opus** from moonlight-mobile-deps.

**No Apollo or Sunshine code is in this app.** [Apollo](https://github.com/ClassicOldSong/Apollo) and [Sunshine](https://github.com/LizardByte/Sunshine) (both GPLv3) are the streaming hosts it talks to over the network. CI downloads an unmodified Sunshine release to test against, and none of it is redistributed here.

The GPL lets anyone use, study, change and share this code under its terms. "Personal use" above describes how the project is meant and maintained, not an extra licence restriction. If you share a build, share its source under the GPL too.
