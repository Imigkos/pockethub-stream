# Where the `:stream` module comes from

This module is the streaming client from **Artemis** (ClassicOldSong/moonlight-android), itself a fork of Moonlight for Android. Both are licensed under the GNU GPL version 3, so PocketHub Stream as a whole is GPLv3 (see `LICENSE` at the repository root).

| Part | Upstream | Commit | Path here |
| --- | --- | --- | --- |
| Java client, resources, manifest | https://github.com/ClassicOldSong/moonlight-android | `c5cf27f4dc822db0e863c4691e7a70c74bea977a` (9 Sep 2026) | `src/main/java`, `src/main/res`, `src/main/assets`, `src/main/AndroidManifest.xml` |
| Moonlight C core | https://github.com/ClassicOldSong/moonlight-common-c | `c999436858471dfefa7617af3b7dc03ec1644ce4` (1 Sep 2025), the submodule commit of the Artemis commit above | `src/main/jni/moonlight-core/moonlight-common-c` (vendored, not a submodule) |
| ENet (MIT) | https://github.com/cgutman/enet, the submodule of moonlight-common-c | `115a10baa1d7f291ff5b870765610fd3b4a6e43c` (4 Jul 2025) | `src/main/jni/moonlight-core/moonlight-common-c/enet` (vendored) |
| Prebuilt OpenSSL and Opus | https://github.com/cgutman/moonlight-mobile-deps, as shipped in Artemis | same Artemis commit | `src/main/jni/moonlight-core/openssl`, `.../libopus` |
| ProGuard rules | Artemis `app/proguard-rules.pro` | same | `consumer-rules.pro` |

Copyright in all of the above stays with its authors: Cameron Gutman and the Moonlight contributors, ClassicOldSong and the Artemis contributors.

## What was changed from upstream

Only the stream screen and what it needs are kept. The C sources are unmodified.

1. **Build file.** Artemis's `app/build.gradle` became `build.gradle.kts` for an Android *library*. Only the non-root flavour is kept (no `evdev_reader`). `BuildConfig.VERSION_NAME` and `ROOT_BUILD`, which an app module generates, are declared by hand. Only `arm64-v8a` is built, plus `x86_64` for CI emulators (`-PpocketAbis=x86_64`); the other ABIs' prebuilt OpenSSL and Opus are deleted.
2. **Manifest.** Declares only the stream screen (`Game`), the external-display touchpad, the USB controller driver and their receiver, with Artemis's network security config. `ArtemisApplication` is `StreamApplication`. The app module owns the icon, label, theme and backup settings.
3. **Removed.** Artemis's PC list, app grid, settings and profile screens, help and debug screens, mDNS discovery, the computer manager service, Wake-on-LAN, launcher and TV shortcuts, the keyboard accessibility service and the poster provider, with their layouts, menus, icons, strings and the translations. The jmDNS, CardView, RecyclerView and ShieldControllerExtensions dependencies went with them. The error dialog's Help button (Moonlight's online troubleshooting page) is gone.
4. **`Game.java`.** No "Establishing connection" progress dialog: the app draws its own connecting screen, and a public `connectionStage` field reports the current connection stage to it. Search for `PocketHub` in the file for the other additions (stream stats, reconnects, the quick menu button).
5. **Trimmed for a handheld.** `GameMenu.java` draws its menus in the app's theme and offers a short list (the advanced touch menu is gone, and the send-keys list is shorter). The AI 3D mode is removed: `Stereo3DRenderer.java`, `ReflectivePaddingInt8Minimal.java` and the MiDaS model are deleted, `StreamContainer` always uses a plain `SurfaceView`, and the LiteRT, OpenCV, MPAndroidChart and SearchPreference dependencies are dropped.
6. **Reconnects.** When the app started the stream and it drops (not a quit), `Game.java` opens the same stream again, up to four times in a row, 1.5 s further apart each time. If the screen goes off mid-stream, it keeps the stream's intent so the app reopens it when you come back.
7. **GPU upscaling (SGSR or FSR 1).** `binding/video/StreamUpscaler.java` (new) runs Qualcomm's Snapdragon Game Super Resolution v1 (BSD-3-Clause; shader and licence in `src/main/assets/sgsr/`, adapted for an OpenGL ES 3.1 context) or AMD FidelityFX Super Resolution 1 (EASU then RCAS; MIT; shaders and licence in `src/main/assets/fsr/`, written for GLSL ES 3.00) between the decoder and the window, as the `pockethub_upscaler` preference says (`SGSR`, `FSR` or `OFF`; `pockethub_sharpness` 0–10 is FSR's RCAS strength). `Game.java` routes the decoder to it and falls back to the window when GL can't start.
8. **Not copied:** the `root` flavour, Artemis's unit tests, Play Store and F-Droid metadata, and the launcher icon source image.

## Updating from upstream

1. Check out the new Artemis commit and its `moonlight-common-c` submodule.
2. Apply the upstream diff between the two Artemis commits to the files kept here (`git diff OLD NEW -- app/src/main`); files removed above stay removed.
3. Copy the submodule's files into `src/main/jni/moonlight-core/moonlight-common-c`, including its own `enet` submodule, without any `.git`.
4. Update the commit hashes in this file and in `build.gradle.kts`.
