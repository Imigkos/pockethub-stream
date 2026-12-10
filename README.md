# PocketHub Stream

> **This is PocketHub Stream**, a separate GPLv3 edition of PocketHub that is gaining built-in game streaming from Artemis's open-source client. It installs next to the regular PocketHub as `com.pockethub.stream`. The streaming work is a trial for now: see [Built-in streaming](docs/STREAMING.md). Everything below describes PocketHub as a whole.

PocketHub is a controller-first Android launcher for gaming handhelds. It puts PC game streaming, local emulation and your Android apps behind one console-style Home screen, and it talks to a small home server so you can wake your gaming PC and stream from it whether you are at home or away.

**Latest version: 0.9.130** (0.9 series, "Console-style Settings"). See the [changelog](CHANGELOG.md) for what changed in each release.

PocketHub runs as a normal app. It only becomes your Home app if you pick it in Android's default-apps settings, and it never switches that on its own.

## What it does

- **Play on your PC.** A large Playnite card wakes your gaming PC, waits until its game-streaming service (Apollo or Sunshine) is really ready, and then opens your game in Artemis. Live status shows whether the PC is on, asleep or ready to stream.
- **Every Playnite game on its own.** With the Playnite add-on syncing through your home server, Home shows the game you played last and a PC games page lists your whole library with covers and playtime. Pick one and PocketHub wakes the PC and starts that game. See [Playnite library](docs/PLAYNITE.md).
- **Home or away, automatically.** PocketHub checks whether it can reach your PC on the local network. If not, it switches to the Tailscale route. You can force Home or Remote at any time. When you are away and Tailscale is off, the main button offers to connect Tailscale instead of a wake that can't reach the PC.
- **Emulation library.** Browse your RomM server's consoles and games with covers, screenshots and descriptions, download games to the handheld with checksum verification, and play them offline in RetroArch. Local ROMs in your own folder show up too.
- **Continue.** Home shows your last emulated game, ready with one press.
- **Android apps.** A curated app library with All, Pinned and Recent shelves, search, letter jump, reversible hiding, and a pinned order you arrange yourself.
- **Quick menu.** A side panel with volume and brightness sliders, Tailscale, the controller guide and Settings.
- **Console-style Settings.** Sections on L1 / R1, one-line rows with a description pane, values changed in place with left and right, and a button legend.
- **Themes.** Midnight, Glacier, Ember and AMOLED (true black), optional background artwork with dimming, reduced motion and navigation sounds. See [themes](docs/THEMES.md).
- **In-app updates.** PocketHub can check your own private update service, show release notes, download a verified APK and hand it to Android's installer.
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
| L2 / R2 | Switch app shelves |

Touch works everywhere as well. The full button map is in **Settings > About** and in the controller guide.

## What you need

PocketHub works on its own for Android apps and local emulation. The PC and server features use these services, all of which are optional:

| Where | Service | Used for |
| --- | --- | --- |
| Handheld | [Artemis](https://github.com/ClassicOldSong/moonlight-android) | Streaming games from your PC |
| Handheld | [Tailscale](https://tailscale.com/download/android) | Reaching home when you are away |
| Handheld | [RetroArch](https://www.retroarch.com/?page=platforms) | Running emulated games |
| Gaming PC | [Apollo](https://github.com/ClassicOldSong/Apollo) (or Sunshine) and Playnite | Game streaming |
| Home server | [UpSnap](https://github.com/seriousm4x/UpSnap) | Waking the PC (Wake-on-LAN) |
| Home server | [RomM](https://github.com/rommapp/romm) | Emulation library, metadata and downloads |
| Home server | PocketHub update service ([bridge](bridge/README.md)) | In-app updates, and optionally a fixed wake endpoint |

The home server can be any always-on Linux machine with Docker. Keep every service private to your LAN and Tailscale network; none of them should be exposed to the internet.

## Set it up

1. **Install PocketHub** from an APK (see [building](docs/BUILDING.md)). Later versions can arrive through the app itself.
2. **Try Demo mode first.** Open **Settings > Advanced > Demo & troubleshooting**, turn Demo mode on, pick a scenario, save with Start and select the Playnite card. No server is needed.
3. **Connect your PC.** Follow [setup](docs/SETUP.md) to pair Artemis with Apollo, import a game launcher file, and enter your Home (LAN) and Remote (Tailscale) addresses.
4. **Add wake.** Sign in under **Settings > Advanced > UpSnap account** and pick your PC.
5. **Add emulation.** Install RetroArch, choose a ROM folder and optionally connect RomM. See [emulation](docs/EMULATION.md).
6. **Add updates.** Point PocketHub at your update service. See [updates](docs/UPDATES.md).

Turn Demo mode off again when your real setup is in place.

## Documentation

- [Setup](docs/SETUP.md): server services, Home and Remote addresses, wake and streaming.
- [Emulation](docs/EMULATION.md): RetroArch, ROM folders and the RomM library.
- [Updates](docs/UPDATES.md): the private update service and automatic publishing.
- [Building](docs/BUILDING.md): cloud and local builds, signing, versioning and tests.
- [Integrations](docs/INTEGRATIONS.md): the exact Artemis, Tailscale, UpSnap and Apollo contracts PocketHub relies on.
- [Themes](docs/THEMES.md): palettes and colour rules.
- [Update service](bridge/README.md): deploying the bridge container.

## Not included yet

Cloud save sync, SD-card libraries, multi-disc games, 7z/RAR archives and resumable downloads.
