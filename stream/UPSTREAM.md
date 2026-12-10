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

Only what it takes to run the code as a library inside PocketHub. The C sources are unmodified; the Java changes are items 4 and 5.

1. **Build file.** Artemis's `app/build.gradle` became `build.gradle.kts` for an Android *library*. Only the non-root flavour is kept (no `evdev_reader`). `BuildConfig.APPLICATION_ID`, `VERSION_NAME` and `ROOT_BUILD`, which an app module generates, are declared by hand. ABIs are limited to `arm64-v8a` (the handheld) and `x86_64` (the CI emulator).
2. **Manifest.**
   - The `<application>` element keeps only Artemis's `Application` class (it loads streaming profiles) and its network security config. PocketHub owns the icon, label, theme and backup settings.
   - `PcView` has no launcher intent filter, so there is still one PocketHub Stream icon.
   - `ShortcutTrampoline` no longer opens `.art` files and `AddComputerManually` no longer opens `art://` links, so an installed Artemis keeps those.
   - Activities that relied on the application theme now name Artemis's `AppTheme` themselves.
   - Artemis's file provider is declared as `com.pockethub.stream.StreamFileProvider`, an empty subclass of androidx's `FileProvider` (the only Java file added). PocketHub already declares androidx's class, and a manifest can declare each provider class only once. The authority is unchanged.
3. **Removed from the app.** PocketHub's own manifest removes Artemis's PC list, app grid, settings, profiles, help, debug, discovery, computer manager, shortcut, keyboard service and poster provider with `tools:node="remove"`. The classes are still compiled; nothing can open them.
4. **`Game.java`.** A `PocketHubHosted` intent extra hides Artemis's "Establishing connection" progress dialog (PocketHub draws its own connecting screen) and a public `connectionStage` field reports the current connection stage to it. Two `spinner` calls gained null checks. Search for `PocketHub` in the file.
5. **Trimmed for a handheld.** `GameMenu.java` draws its menus in the stream screen's PocketHub theme and offers a short list (the advanced touch menu is gone, and the send-keys list is shorter). The AI 3D mode is removed: `Stereo3DRenderer.java`, `ReflectivePaddingInt8Minimal.java` and the MiDaS model are deleted, `StreamContainer` always uses a plain `SurfaceView`, and the LiteRT, OpenCV, MPAndroidChart and SearchPreference dependencies are dropped. The app keeps English resources only.
6. **Reconnects.** When PocketHub started the stream and it drops (not a quit), `Game.java` opens the same stream again, up to four times in a row, 1.5 s further apart each time. If the screen goes off mid-stream, it keeps the stream's intent so PocketHub reopens it when you come back.
5. **Not copied:** the `root` flavour, Artemis's unit tests, Play Store and F-Droid metadata, and the launcher icon source image.

## Why the whole client was copied and not just `nvstream` and `binding`

The plan hoped to copy only the protocol (`com.limelight.nvstream`) and the decoders and input (`com.limelight.binding`), about 22,000 lines. In practice the stream screen, `Game.java`, reaches 143 of Artemis's 152 classes, and `binding` itself imports `Game`, `GameMenu`, `PreferenceConfiguration` and Artemis's resources. Cutting it down before anything runs would mean rewriting code we can't yet test, so the trial build copies the client whole and starts it from PocketHub. Shrinking it is milestone M3 work, once a stream is proven to run.

## Updating from upstream

1. Check out the new Artemis commit and its `moonlight-common-c` submodule.
2. Copy `app/src/main` over `src/main`, then redo the manifest changes listed above (a diff against the previous Artemis commit shows exactly what moved).
3. Copy the submodule's files into `src/main/jni/moonlight-core/moonlight-common-c`, including its own `enet` submodule, without any `.git`.
4. Update the commit hashes in this file and in `build.gradle.kts`.
