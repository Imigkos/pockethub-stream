# Built-in streaming

PocketHub Stream is a separate edition of PocketHub that streams PC games itself instead of handing off to the Artemis app. This repository is that edition. The regular PocketHub (`com.pockethub.launcher`) is untouched and keeps working; this one installs next to it as **PocketHub Stream** (`com.pockethub.stream`).

Picking a PC game works as before (wake the PC, launch screen), but the stream now opens inside PocketHub: there is one PC, so there is no PC list, app grid or separate stream settings. Artemis's other screens are left out of the app; only its stream screen remains, dressed in PocketHub's theme.

## Your settings come with you

On its first start, PocketHub Stream asks the regular PocketHub for its settings. PocketHub shows a **Copy settings to PocketHub Stream?** dialog, and **Copy** brings over:

- the PC and server addresses, wake service and UpSnap PC
- saved tokens and sign-ins (bridge, update service, UpSnap, RomM)
- theme, sounds, motion and the other preferences
- pinned, hidden and recent apps
- the imported Playnite launcher `.art`, the RomM server and the background image

PocketHub Stream then restarts with them. Two things don't come across: the ROM folder (Android ties folder access to the app that picked it, so pick it again) and downloaded ROMs. The PC and RomM libraries are fetched again.

To copy again later, use **Settings › Advanced › Demo & troubleshooting › Copy settings from PocketHub**. This needs a PocketHub version with the matching export (pockethub PR "Let PocketHub Stream copy PocketHub's settings"). Nothing leaves the handheld: the settings go from one app straight to the other, and only after you confirm in PocketHub.

## Playing

1. Pick a PC game or the Desktop on Home, as before. PocketHub wakes the PC if needed and shows the game's launch screen.
2. **First time only:** the launch screen shows a 4-digit PIN. Enter it in Apollo's web page on your PC (`https://<PC>:47990`, **Pairing** tab). PocketHub remembers the pairing; a PC already paired from the earlier trial screen needs no PIN.
3. The launch screen stays up while the stream connects, then fades into the game with PocketHub's ready sound.
4. The in-stream menu (Select + Start, or Back) and any error message use your PocketHub theme. Ending the stream fades back to PocketHub.

The PC is the one in **Settings › Connection › PC & network setup**: the Apollo address for the current play location (Home or Remote). If another game is already running on the PC, PocketHub closes it before starting the new one.

### Stream settings

**Settings › Connection** ends with a **Stream** group. ◀▶ changes a value in place; it applies from the next stream.

| Row | Choices | Default |
| --- | --- | --- |
| Resolution | Native (this screen), 720p, 1080p, 1440p, 4K | Native |
| Custom resolution | Any width x height, typed (such as `2400x1080`) | — |
| Frame rate | Native (this screen's refresh rate), 30, 60, 90, 120, 144 | 60 |
| Bitrate | Auto, 5–150 Mbps | Auto |
| Custom bitrate | Any whole number from 1 to 500 Mbps, typed | — |
| Video codec | Auto, H.264, HEVC, AV1 | Auto |
| Frame pacing | Lowest latency, Balanced, Cap FPS, Smoothest | Lowest latency |
| Picture fit | Fit, Fill, Stretch | Fit |
| HDR | On, Off | Off |
| Audio | Stereo, 5.1, 7.1 | Stereo |
| Play audio on the PC too | On, Off | Off |
| Apollo virtual display | On, Off | Off |
| Controller rumble, Controller motion | On, Off | On |
| Swap A/B and X/Y | On, Off | Off |
| Stream stats | On, Off | Off |

Artemis's other options (touch and mouse modes, on-screen controls, and similar) keep Artemis's defaults.

### Fallback to the Artemis app

**Settings › Advanced › Demo & troubleshooting › Stream with the Artemis app** hands games to the separate Artemis app the old way. It is off by default and only there in case the built-in stream misbehaves. With it on, **Open Artemis** returns to the quick menu.

## Updates

**Settings › Updates** checks this repository's latest GitHub release (no hserver or token needed), downloads `PocketHubStream.apk`, checks its size, SHA-256 and signing key against the installed app, and hands it to Android's installer. The hserver address in **Update service setup** is still used for the Playnite library.

CI's **Publish release** job makes a release for every push to `main` where all checks pass, only when the `POCKET_KEYSTORE_BASE64` and `POCKET_KEYSTORE_PASSWORD` secrets are set, so every release is signed with the same permanent key and installs over the last one. Preview builds from pull requests use a temporary key and can't be updated in place.

## How it fits together

| Piece | Where | What it is |
| --- | --- | --- |
| `:stream` module | `stream/` | Artemis's client copied whole (Java, resources, Moonlight's C core, prebuilt OpenSSL and Opus), built as an Android library. See [stream/UPSTREAM.md](../stream/UPSTREAM.md). |
| Launch | `stream/BuiltInStream.kt`, `HubViewModel.play` | After the wake, pairs once with the saved PC, finds the game by Apollo's app UUID (or Desktop by name) and opens the stream screen. Copies the quality rows into the client's preferences. |
| Look | `stream/StreamSkin.kt`, `res/values/stream_themes.xml` | Gives the stream screen's dialogs and menu the current theme, covers the connection with the launch curtain, plays the ready sound and fades in and out. |
| Removed screens | `app/src/main/AndroidManifest.xml` | Artemis's PC list, app grid, settings, profiles, help, discovery and shortcut screens are removed from the app with `tools:node="remove"`. |
| Stream test | `app/src/androidTest/.../StreamTrialTest.kt` | Runs PocketHub's launch code against a host (pairing with the PIN it shows), streams for 60 seconds through the dressed stream screen, checks that frames were decoded, leaves the stream and quits the app on the host. |
| Test host | `scripts/Start-SunshineHost.sh` | Sunshine on the CI runner with a virtual X display and software H.264. |
| CI | `.github/workflows/android.yml` | The usual checks, plus the **Stream trial (emulator + Sunshine)** job. |

## What the trial found

- **The trial passes in CI.** On the GitHub runner, the emulator (Android 11, x86_64) paired with Sunshine 2026.914 by PIN, streamed its desktop for 60 seconds with 3,099 frames decoded (about 52 fps, software decoding, 1 Mbps), then closed the stream and quit the app on the host. The whole test took 68 seconds.
- **Current Sunshine changed its PIN API.** Since 2026, `POST /api/pin` needs the waiting request's `pairing_id`, which `GET /api/pin` lists. The CI test sends it when the host offers one and falls back to the PIN alone for older Sunshine and Apollo. The app itself is unaffected: on a real host you type the PIN in the host's web page as usual.
- **The preview build is about 95 MB zipped**, because of the items below.
- **The client can't be cut down to `nvstream` and `binding` yet.** The stream screen (`Game.java`) reaches 143 of Artemis's 152 classes, and `binding` itself depends on `Game`, `GameMenu` and the preferences. So the whole client was copied, unmodified, and only the build file and manifest were changed. Shrinking it, and replacing Artemis's screens with PocketHub's, is M3 work.
- **The package stays `com.limelight`.** The native library's JNI functions are named after `com.limelight.nvstream.jni.MoonBridge`, so renaming would mean editing the C side too. The library's namespace is `com.limelight`; the app's install ID is `com.pockethub.stream`.
- **The APK is larger.** Artemis brings LiteRT, OpenCV and a 17 MB depth model for its 3D and upscaling features, plus native code for two ABIs (arm64-v8a for the handheld, x86_64 for the emulator). These can be dropped once the stream screen is trimmed.
- **Build changes for the whole app:** Android Gradle Plugin 8.7.3 → 8.13.0, Gradle 8.9 → 8.13, compile SDK 35 → 36 and NDK 27.0.12077973, matching Artemis. Target SDK stays 35.

## What CI can and can't check

| Checked in CI | Needs the real Pocket Max and PC |
| --- | --- |
| The module and app build, with native code, for arm64-v8a and x86_64 | Hardware video decoding on the handheld's chip, and its latency |
| Pairing with a PIN against a GameStream host (Sunshine) | Pairing with Apollo itself, and Apollo's OTP pairing and client permissions |
| RTSP handshake, video decoding (software, in the emulator), and a clean exit | Apollo's virtual display at the handheld's resolution, HDR |
| The existing console UI tests and the release smoke check, under the new package ID | The Mangmi controller's buttons, rumble and gyro in the stream |
| | Audio quality, battery and heat during a stream |
| | Streaming over Tailscale away from home, and Wake-on-LAN before a stream |

## Licence

Artemis, Moonlight and moonlight-common-c are GPLv3, so PocketHub Stream as a whole is GPLv3 (see [LICENSE](../LICENSE)). For your own use there is nothing else to do. If you ever give the APK to someone, you must offer them the full source of this repository. The Moonlight and Artemis names and logos are not used for the app.
