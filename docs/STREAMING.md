# Built-in streaming (trial)

PocketHub Stream is a separate edition of PocketHub that will stream games itself instead of handing off to the Artemis app. This repository is that edition. The regular PocketHub (`com.pockethub.launcher`) is untouched and keeps working; this one installs next to it as **PocketHub Stream** (`com.pockethub.stream`).

This is milestone **M2** of the plan: a trial build that answers whether Artemis's streaming code can be reused inside PocketHub. Nothing about the normal Home, wake or Playnite flow has changed yet: picking a game still opens it in Artemis.

## Your settings come with you

On its first start, PocketHub Stream asks the regular PocketHub for its settings. PocketHub shows a **Copy settings to PocketHub Stream?** dialog, and **Copy** brings over:

- the PC and server addresses, wake service and UpSnap PC
- saved tokens and sign-ins (bridge, update service, UpSnap, RomM)
- theme, sounds, motion and the other preferences
- pinned, hidden and recent apps
- the imported Playnite launcher `.art`, the RomM server and the background image

PocketHub Stream then restarts with them. Two things don't come across: the ROM folder (Android ties folder access to the app that picked it, so pick it again) and downloaded ROMs. The PC and RomM libraries are fetched again.

To copy again later, use **Settings › Advanced › Demo & troubleshooting › Copy settings from PocketHub**. This needs a PocketHub version with the matching export (pockethub PR "Let PocketHub Stream copy PocketHub's settings"). Nothing leaves the handheld: the settings go from one app straight to the other, and only after you confirm in PocketHub.

## Trying it on the handheld

1. Install the `PocketHubStream-preview` APK from the pull request's checks. It is signed with a temporary key, so it is for trying out only.
2. Open **Settings › Advanced › Demo & troubleshooting › Built-in streaming (trial)**.
3. This opens Artemis's own PC list, running inside PocketHub Stream. Your PC should appear by itself on the home network. Otherwise use **Add PC manually** with its LAN or Tailscale IP.
4. Select the PC. A PIN appears. Enter it in Apollo's web page (`https://<PC>:47990`, **PIN** tab). Pairing is separate from the Artemis app, so you pair once more for PocketHub Stream.
5. Pick a game or the Desktop. The stream screen, the in-stream menu and the stream settings are Artemis's.

## How it fits together

| Piece | Where | What it is |
| --- | --- | --- |
| `:stream` module | `stream/` | Artemis's client copied whole (Java, resources, Moonlight's C core, prebuilt OpenSSL and Opus), built as an Android library. See [stream/UPSTREAM.md](../stream/UPSTREAM.md). |
| Trial entry | `AdvancedSettingsScreen.kt` | One row that opens the copied PC list (`com.limelight.PcView`). |
| Stream trial test | `app/src/androidTest/.../StreamTrialTest.kt` | Pairs with a host, streams one app for 60 seconds, checks that frames were decoded, leaves the stream and quits the app on the host. |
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
