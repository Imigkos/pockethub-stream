# Built-in streaming

PC games stream inside the app. Picking a game wakes the PC if needed, shows the game's launch screen, and the stream fades in over it. There is one PC, so there is no PC list, app grid or separate stream settings screen.

## Playing

1. Pick a PC game or the Desktop on Home. The app wakes the PC if needed and shows the game's launch screen.
2. **First time only:** the launch screen shows a 4-digit PIN. Enter it in Apollo's web page on your PC (`https://<PC>:47990`, **Pairing** tab). **Open Apollo's page** opens it in the handheld's browser instead; come back to PocketHub afterwards. The pairing is kept.
3. The launch screen stays up while the stream connects and the game loads, then fades into the game with the ready sound. With PocketHub PC paired it waits until the game fills the PC's screen, so the desktop and splash windows stay hidden; without it (or with an older version) it lifts at the first picture. After 8 seconds of loading, A shows the PC straight away. B goes back to PocketHub at any point.
4. The in-stream menu (Select + Start, or Back) and any error message use your theme. Ending the stream fades back to Home.

The PC is the one in **Settings › Connection › PC & network setup**: the Apollo address for the current play location (Home or Remote). If another game is already running on the PC, the app closes it before starting the new one.

### Stream settings

**Settings › Connection** ends with a **Stream** group. ◀▶ changes a value in place; it applies from the next stream.

**Presets.** Resolution, frame rate and bitrate come in two presets: **Home Wi-Fi** (the rows below) and **Remote** (Remote resolution, Remote frame rate, Remote bitrate; 720p, 60 fps, 10 Mbps on a fresh install, or your existing values after an update). The **Preset** row picks Auto, Always Home Wi-Fi or Always Remote. Auto uses the route the PC was last found on: Home Wi-Fi when it answers at its home address, Remote over Tailscale.

**Per game.** A game's page in PC games shows its resolution, frame rate and bitrate under Play. A steps a value, and the change is kept for that game on the current route only (so a game tuned at home doesn't overload Tailscale). Reset returns it to the preset.

**Stats.** Stream stats show one compact line (fps, network latency, decode time, bitrate, loss). It adds "Weak connection: try a lower bitrate" when latency is over 60 ms, loss over 2 % or the frame rate falls well below the target. A chosen bitrate also applies on metered networks, where the client would otherwise quarter it.

| Row | Choices | Default |
| --- | --- | --- |
| Resolution | Native (this screen), 720p, 1080p, 1440p, 4K | Native |
| Custom resolution | Any width x height, typed (such as `2400x1080`) | — |
| Frame rate | Native (this screen's refresh rate), 30, 60, 90, 120, 144 | 60 |
| Bitrate | Auto, 5–150 Mbps | Auto |
| Custom bitrate | Any whole number from 1 to 500 Mbps, typed | — |
| Video codec | Auto, H.264, HEVC, AV1 | Auto |
| Play audio on the PC too | On, Off | Off |
| Swap A/B and X/Y | On, Off | Off |
| Quick menu button | Any spare controller button (press it to set), or Off | Off |
| Stream stats | On, Off | Off |

These are fixed for the handheld and have no row: lowest-latency frame pacing, picture fit, HDR off, stereo audio, Apollo's virtual display on, and controller rumble and motion on. The stream client's other options (touch and mouse modes, on-screen controls, and similar) keep their defaults.

## How it fits together

| Piece | Where | What it is |
| --- | --- | --- |
| Stream client | `stream/` | The stream screen and GameStream client from Artemis (Moonlight for Android), with Moonlight's C core and prebuilt OpenSSL and Opus, built as an Android library. Only the stream screen and what it needs are kept. See [stream/UPSTREAM.md](../stream/UPSTREAM.md). |
| Launch | `stream/BuiltInStream.kt`, `controller/LaunchController.kt` | After the wake, pairs once with the PC, finds the game by Apollo's app UUID (or Desktop by name) and opens the stream screen. Copies the quality rows into the client's preferences. |
| Look | `stream/StreamSkin.kt`, `res/values/stream_themes.xml` | Gives the stream screen's dialogs and menu the current theme, covers the connection with the launch curtain, plays the ready sound and fades in and out. |
| Stream stats | `data/StreamStatsUploader.kt` | Sends each finished stream's numbers to the home service. |
| Stream test | `app/src/androidTest/.../StreamTrialTest.kt` | Runs the app's launch code against a host (pairing with the PIN it shows), streams for 60 seconds, checks that frames were decoded, leaves the stream and quits the app on the host. If the host drops the stream, the test follows the app's automatic reconnect: one recovered drop passes and shows in the job summary, a second fails. Runs on pull requests that change the app or the stream client, and before each release. |
| Test host | `scripts/Start-SunshineHost.sh` | Sunshine on the CI runner with a virtual X display and software H.264. |

The client keeps its `com.limelight` package because the native library's JNI functions are named after `com.limelight.nvstream.jni.MoonBridge`.

## What CI can and can't check

| Checked in CI | Needs the real Pocket Max and PC |
| --- | --- |
| The module and app build, with native code (arm64-v8a ships; x86_64 for the emulator) | Hardware video decoding on the handheld's chip, and its latency |
| Pairing with a PIN against a GameStream host (Sunshine) | Pairing with Apollo itself, and Apollo's OTP pairing and client permissions |
| RTSP handshake, video decoding (software, in the emulator), and a clean exit | Apollo's virtual display at the handheld's resolution, HDR |
| The console UI tests and the release smoke check | The Mangmi controller's buttons, rumble and gyro in the stream |
| | Audio quality, battery and heat during a stream |
| | Streaming over Tailscale away from home, and Wake-on-LAN before a stream |

## Licence

Artemis, Moonlight and moonlight-common-c are GPLv3, so PocketHub Stream as a whole is GPLv3 (see [LICENSE](../LICENSE)). If you ever give the APK to someone, you must offer them the full source of this repository. The Moonlight and Artemis names and logos are not used for the app.
