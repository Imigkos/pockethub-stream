# Changelog

Versions are `MAJOR.MINOR.BUILD`. The release series (`0.21`) is `RELEASE_SERIES` in `.github/workflows/android.yml`; the build number is the release run's number, and the version code is `run × 100 + attempt`, so every release installs over the last one. Releases are published by hand from GitHub Actions ([Updates](docs/UPDATES.md#publishing-a-release)); the handheld shows the merged PRs' notes under Settings > Updates.

Bump the minor version (`RELEASE_SERIES`) for each release that adds something you can see or use, such as a theme, a screen or a feature. Fixes ship as new builds in the current series.

## PocketHub Stream 0.35

### Added
- **Seamless launch.** Play grows the game's cover into a loading screen in your theme, which stays up while the PC wakes, connects and loads the game, then fades into it. With PocketHub PC paired and updated, it waits until the game fills the PC's screen, so the Windows desktop, launchers and splash windows stay hidden. After 8 seconds of loading, A shows the PC straight away; B goes back. Without PocketHub PC, or with an older version, it lifts at the first picture.

### Fixed
- **Wake no longer stops working after two weeks.** UpSnap sign-ins expire after 14 days and PocketHub never renewed them. It now does when you open it. After two weeks without opening PocketHub you still sign in once, and the message says where.
- **No black flash before the game.** The loading screen waits for a picture, not just for the connection.
- **A PC at the Windows sign-in screen says so,** instead of opening a stream that can't start the game.
- **Force close and starting games on the PC no longer give up after 5 seconds** while the PC is still working on it. Force close shows that it's busy, and says so when only Apollo could close the game.
- **PC games stay listed when PocketHub PC can't read Apollo's list,** such as during an Apollo update. A list change that arrives during a refresh is no longer missed, a cover keeps its old art until the new art is here, and a PC that goes to sleep halfway no longer holds up the refresh.
- **Live updates follow you out of the door.** When the PC is reached another way (home Wi-Fi or Tailscale), games starting and stopping show at once again instead of after up to a minute.
- **Home's PC line says more.** It shows right away when the PC goes to sleep, that a download holds its sleep off, and that Windows still waits for a sign-in after a boot.
- **Run connection check** also checks PocketHub PC once paired, and explains each result in plain words.

## PocketHub Stream 0.34

### Added
- **ROMs on the microSD card.** Settings > Emulation > Choose main folder accepts a folder on the SD card.
- **Large and multi-file RomM downloads.** The 512 MB limit is gone, and disc games made of several files (a .cue with its tracks, or one image per disc) download into a folder of their own. Discs without a playlist get one.
- **Downloads continue.** There's no 5 minute limit any more. A dropped connection picks up where it stopped, also when you press Download again later.
- **Pair with only the handheld.** The launch screen shows the PIN with an Open Apollo's page button, and pairing goes on while you're in the browser.

### Fixed
- **Starting a PC game asks before closing another one.** Quit on PC (X on Home) needs a second press, like Force close.
- **A network hiccup no longer asks for a first-time PIN.** PocketHub retries and says the PC didn't answer; it only pairs again when Apollo says the pairing is gone.
- **RomM covers keep loading.** Covers not looked at for longest make room for new ones.
- **A failed move to a new handheld keeps that handheld's data** and says what went wrong.
- **The UpSnap password goes through Tailscale when it's connected,** also at home. Without Tailscale PocketHub says the password wasn't encrypted.

## PocketHub Stream 0.33

### Added
- **What Playnite knows about your PC games.** With PocketHub's add-on in Playnite (added from the PocketHub PC window), PC games shows each game's total playtime, including at your desk, when it was last played anywhere, its genres, and whether it's installed or installing. Genre and Installed filters sit next to Sort, and Recent and Most played count play on the PC too.
- **Bad connection mode.** Settings > Stream options. When a stream keeps losing frames for about 12 seconds, it reconnects at a 30% lower bitrate (not under 3 Mbps) and remembers that for the network (home or remote). After a clean stream of 2 minutes or more it steps back up by 25% until it reaches your bitrate. Apollo can't change bitrate during a stream, so the change is a quick reconnect.
- **Test connection speed.** Settings > Stream times a few seconds of download from the PC itself, shows whether Tailscale is direct or relayed, and suggests a bitrate (60% of the measured speed); A uses it. Needs PocketHub PC paired and updated. If the PC is asleep or can't be tested, it says why and times the home server instead (needs the updated home server).

## PocketHub Stream 0.32

### Added
- **Type a bitrate.** The game page's bitrate slider has a Type a bitrate row below it for any value from 1 to 500 Mbps, such as 2 or 3 on a weak connection.
- **Stream settings from a running game.** While a game runs, the PC card on Home shows a gear next to Resume, Quit on PC and Force close. The gear (or Select) opens Settings > Stream with the cursor on the stream rows; B returns to Home to resume.

## PocketHub Stream 0.31

### Added
- **Lower upscale sources for weak connections.** With Upscale on SGSR or FSR, a Source row in Settings > Stream picks what the PC streams at: 720p (default), 540p or 360p, which scale to 1080p by exactly 2x and 3x. On a game's page, the Resolution chip steps the same three while upscaling.

## PocketHub Stream 0.30

### Added
- **FSR upscaling.** Upscale is now Off, SGSR or FSR, in Settings > Stream and on a game's Upscale chip. FSR is AMD FidelityFX Super Resolution 1: an edge-aware upscale, then sharpening. With FSR chosen, a Sharpness row appears (0 to 10, default 8; A opens a slider, ◀▶ steps it). Stream stats show "FSR 1280x720→1920x1080 · sharpness 8". An Upscale that was On before is SGSR.

## PocketHub Stream 0.29

### Added
- **Bitrate slider.** On a game's page, A on Bitrate opens a slider from 5 to 150 Mbps in steps of 5, with an Auto bitrate check below it that locks the slider.

### Changed
- **One set of stream settings.** The Home Wi-Fi and Remote presets and the Preset row are gone: the Stream rows in Settings are used at home and away, and a game's page changes those.
- **Fewer resolutions.** A game's page steps through 720p, 1080p, 1440p and Native only.

### Fixed
- **Stream values jumping.** Frame rate and bitrate on a game's page no longer flip while you browse (they switched between the Home and Remote presets on every connection check).

## PocketHub Stream 0.28

### Added
- **Sound volume.** Settings > Appearance > Sound volume sets how loud interface sounds are (10–100%, ◀▶).

### Changed
- **One stream setup for every game.** A game's page shows the Settings stream values and A/B X/Y swap and changes them for every game; per-game Home/Remote profiles are gone.
- **Calmer One Ring cursor.** The animated inscription is replaced by a still gold band with a small gem.

### Fixed
- **Theme picture after reopening.** A game theme's picture no longer drops to the drawn backdrop when PocketHub comes back from the background.
- **Quieter game page.** The "Stream · Home Wi-Fi / Remote" line above a game's stream settings is gone.
- **Lock screen picture.** The lock screen shows the theme's picture (or your custom background) instead of the drawn backdrop.
- **HEVC fallback.** A failed HEVC stream now switches to H.264 only for streams in the next 15 minutes, and a normal stream clears it, instead of until the next update.

## PocketHub Stream 0.27

### Added
- **The One Ring and Hallownest themes.** Two new game themes in Settings > Appearance > Choose theme. The One Ring: gold on ember-cracked charcoal, Uncial Antiqua titles over EB Garamond, arched panels, a cursor whose inscription writes itself in glowing gold, and struck-gold and harp sounds. Hallownest: inky blues and white, thin Cormorant capitals, shell-shaped panels, a soul-lit cursor with curling hooks and rising motes, and soft echoing chimes. Their pictures come from hserver's theme store.

## PocketHub Stream 0.26

### Added
- **Upscale shows in Stream stats.** With Stream stats on, the stats line says "SGSR 1280x720→1920x1080" while upscaling, or that it fell back (bilinear, or GPU unavailable).

## PocketHub Stream 0.25

### Added
- **Upscale (SGSR).** A new On/Off row in each stream preset (Home Wi-Fi and Remote) and an Upscale chip in a game's quick settings. With it on, the PC streams at 720p and the handheld sharpens it to the full screen on the GPU with Qualcomm's Snapdragon Game Super Resolution. Resolution is locked at 720p while it's on; frame rate and bitrate stay adjustable. Off by default. If the GPU path can't start, the stream plays normally without it.

## PocketHub Stream 0.24

### Fixed
- **Apply in the theme store applied Wolf School.** The card that had the cursor took the preview back whenever the theme changed, so Apply acted on it instead of the theme you picked. The preview now only follows a real move of the cursor.
- **Wolf School's picture under other themes.** A picture picked by hand for a theme in 0.20 to 0.22 counted as that theme's download. Only pictures the store downloaded count now; the others are deleted, so each game theme shows only its own picture (download it again in Choose theme). A game theme left without its picture switches to Midnight.

### Changed
- **Picking a theme card only previews it.** Apply (or Download & apply) on the preview is what changes the theme; A on a card jumps to it.

## PocketHub Stream 0.23

### Changed
- **Choose theme is the only theme picker.** Settings › Appearance opens on it; the old Theme row and the Theme artwork rows are gone. Built-in themes apply at once from the store.
- **Pictures are locked to their theme.** A game theme only applies with its own picture (it downloads first) and never shows your background artwork; built-in themes never show a game picture. Deleting the applied theme's picture switches to Midnight.

### Fixed
- **Tapping a theme card picked the wrong theme.** Tapping now selects the card too, so the preview and its Download & apply button match the theme you tapped instead of the one the cursor was on.

## PocketHub Stream 0.22

### Added
- **Theme store.** Settings › Appearance › Choose theme shows every theme as a card in its own look, with a live preview of the focused one (its font, corners, cursor and sounds). Game themes keep their pictures on hserver, not in the app: A downloads the picture and applies the theme, X deletes the download to free space. Needs hserver's home service updated (see bridge/README.md › Theme store).
- **Seaside Town theme.** A sunny harbour town: sky and sea, bubbly Fredoka letters, speech-bubble corners, a life-ring red cursor with a bobbing menu arrow, and toy-like chimes.
- **Night City theme.** Acid yellow on black: Rajdhani HUD letters, chamfered panels, a cursor that glitches in with cyan and red ghosts, and synth clicks.
- **Wolf School** now downloads its picture from the theme store and plays its own sounds: ringing steel and a bell.

## PocketHub Stream 0.21

### Added
- **A/B X/Y swap per game.** A PC game's page now has a button-layout chip under the stream settings: press it to swap A/B and X/Y for that game alone (for Nintendo-layout games), at home and away. Settings › Stream › Swap A/B and X/Y stays the default for every other game, and pressing the chip back to match it makes the game follow Settings again.

## PocketHub Stream 0.20

### Added
- **Wolf School theme.** Charcoal and steel with a blood red cursor that glows like a lit eye, blade-cut corners and carved Cinzel capitals for titles. Until you give it a picture it draws drifting smoke, an ember glow and falling ash.
- **Theme artwork.** Settings › Appearance › Theme artwork gives the current theme its own picture from the handheld. It comes back whenever you switch to that theme and shows in place of your background artwork; Artwork dimming works on it, and Remove theme artwork takes it off.

## PocketHub Stream 0.19

### Added
- **One-tap launch with PocketHub PC.** Pick a game and PocketHub PC starts it on your PC first, at your stream's resolution and frame rate on Apollo's virtual display; the launch screen says "Starting Hades on your PC…" and the stream opens once the game's window is up, resuming the game instead of starting it. Needs PocketHub PC with Apollo's web login saved (Apollo web login in its window). If anything goes wrong it falls back to the usual start. Settings > Advanced > PocketHub PC > Start games on the PC first turns it off.
- **Force close a frozen game.** With PocketHub PC paired, the running-game card on Home gains Y Force close: press Y twice within 4 seconds and PocketHub PC ends the game's process and closes it in Apollo. The card says "Not responding on your PC" when Windows does.
- **Stop the PC's sleep from Home.** While PocketHub PC counts down to sleep after a stream, the PC card shows Stop sleep at hh:mm (X, or tap it). The PC then stays awake until after the next stream. Needs PocketHub PC with `POST /v1/sleep/cancel`; an older one says to update it.

### Changed
- PocketHub PC: Test connection now checks the pairing too ("Remote: paired with GAMING-PC"), and ends it with the usual "pair again" message if the PC removed this handheld. Forget this PC unpairs on the PC as well (needs PocketHub PC 0.1.x with `DELETE /v1/pair`); if the PC can't be reached it still forgets here and says to remove the handheld on the PC.

### Fixed
- **Long game titles no longer push the stream preset off the game page.** A title now takes at most two lines and shrinks to fit, so Play, Back and the Stream preset line always show.
- **HEVC on the Mangmi and other newer handhelds.** Streaming no longer says "No HEVC decoder found" when the chip has one: PocketHub now reads the GPU name itself and trusts any hardware HEVC decoder. If HEVC fails to start, or crashes twice in a row, later streams use H.264 automatically (with a notice) until the next update.

## PocketHub Stream 0.18

### Added
- **Move to a new handheld.** Settings > Advanced > Move to a new handheld copies this PocketHub to another handheld 1:1: settings, home and remote addresses, UpSnap, RomM, the Apollo pairing, PocketHub PC, themes, artwork, app names, hidden and pinned apps, libraries, downloads and history. On the old one press Send everything and it shows a code; on the new one pick it (found automatically on the same Wi-Fi, or type its address, Tailscale works too), type the code and Copy everything. Save as a file works when the two can't reach each other.
- The copy is encrypted with the code, which never crosses the network. Sign-ins are re-encrypted with the new handheld's own keystore key. PocketHub restarts as the copy, then lists what Android won't let an app carry over (home app, PocketHub controls, notification and usage access, system settings, installs, ROM and APK folders), each one press away.

## PocketHub Stream 0.17

### Added
- **PocketHub PC.** Settings > Advanced > PocketHub PC pairs the handheld with the companion app on your gaming PC (port 47880 by default): click Pair a handheld on the PC and type the 6-digit code. Forget unpairs; if the PC removes the handheld, PocketHub says so and goes back to Apollo and UpSnap.
- Once paired, Home's PC status says why Apollo can't stream yet (restarting, stopped, not installed, going to sleep), shows "PC sleeps at hh:mm" while idle sleep counts down, and the running-game card comes from the PC app, including a game that is paused (still running, nobody streaming).
- Sleep goes through PocketHub PC first (the route in use, then the other), and UpSnap's Sleep-On-LAN stays as the fallback. Wake still uses UpSnap or the bridge.

## PocketHub Stream 0.16

### Added
- **PocketHub as the system.** Settings > Device now handles the handheld itself: auto brightness, screen timeout, Wi-Fi and internet (in Android's small pop-up panel, the only way Android allows), Bluetooth with paired devices, battery details, notifications and date and time, plus a Permissions list that shows each one-time Android grant and opens it.
- **Notifications.** A bell in the status bar opens PocketHub's notification panel (A opens, X clears, Clear all), and app tiles show unread badges. Needs Notification access once.
- **Recent apps switcher.** Big cards, newest first; A switches, X closes. Opens from the quick menu, and from the recent apps key with PocketHub controls. Usage access adds apps opened outside PocketHub.
- **Quick panel over any app.** With PocketHub controls on (Android's accessibility settings, once), hold Select + Start for half a second in any app or game to open a themed side panel: volume, brightness, Wi-Fi, Bluetooth, notifications, recent apps, sleep, screenshot and battery. The combo can be changed or turned off; inside PocketHub it opens the quick menu even without PocketHub controls.
- **Lock screen and Sleep.** PocketHub's own lock screen (time, date, battery, newest notifications; A or a swipe up unlocks) appears when the screen turns off, and Sleep turns the screen off from the quick menu, the quick panel or Settings.
- The launcher's quick menu (Y) gains the same system tiles.
- **App management.** An app's actions (Select or hold) now also rename it in PocketHub, give it artwork from any screenshot or picture, and uninstall it. Search still finds an app by Android's name; names are in backups.
- **Storage.** Settings > Device > Storage shows free space on the internal storage and SD card, your ROMs by console with their sizes (play or delete), and the APKs in a folder you choose (install or delete).
- **Screenshots.** Settings > Device > Screenshots sorts your captures by game: PC streams, emulated games and Android apps started from PocketHub are recognised by when you played them, and RetroArch's and Android's file names fill in the rest. Browse full screen and delete.
- **When PocketHub starts.** Settings > Device picks the page PocketHub opens on, or resumes your last PC or emulated game once after the handheld turns on.

## PocketHub Stream 0.15

### Added
- **What's new.** After an update from Settings > Updates starts, Home shows its notes once.
- **Backup and reset.** Settings > Advanced backs up settings, pins, hidden and recent apps, per-game stream values and play history to a file, restores them, and resets look and stream settings to defaults (addresses and sign-ins stay).

### Changed
- **Faster artwork and Apps.** Covers decode a few at a time instead of one by one, and app icons load in parallel on a cold start.
- **Docs** describe the PC card, Sleep-only power, themes, presets, offline RomM browsing, sort and playtime.

## PocketHub Stream 0.14

### Added
- **Stream presets.** Home Wi-Fi and Remote presets for resolution, frame rate and bitrate; Auto picks one from the route the PC was found on (home network or Tailscale).
- **Per-game quick settings.** Resolution, frame rate and bitrate under Play on a game's page, kept per game and per route, with Reset.
- **Compact stream stats** with a weak-connection hint.
- **PC games search, sort and playtime.** Search and sort the PC games list, see playtime on a game's page, and keep browsing the saved list offline with Retry.

## PocketHub Stream 0.3 (unreleased)

### Changed
- **New look.** Home is now three bays: a large PC card with the game you last played, the last emulated game, and your pinned apps. PC games, Emulation and Apps share one header with the clock and battery, a spotlight or preview for the selected game, and empty states that say what to do next. Settings, the quick menu and dialogs have an icon on every row, section headings, and button glyphs drawn like the handheld's (A/B/X/Y, L1/R1, L2/R2, D-pad). Starting a stream shows the game's art with a progress bar. The PC, RomM and Android libraries stay separate, and the stream settings are unchanged.
- **PC games come from Apollo.** The PC games page reads Apollo's app list and box art straight from the paired PC (Apollo's Playnite sync puts every Playnite game there) and keeps a copy for when the PC sleeps. The Playnite add-on, its library token and the bridge's library endpoints are gone; `bridge/install.sh` removes the old token and saved list. Home's card shows the game you last started from the handheld.
- **Sleep only.** The quick menu's PC power menu is now just **Sleep**; Shut down and Restart are gone. Sleep now waits for UpSnap's answer and shows Sleep-On-LAN's actual error, works whichever wake method is chosen, and falls back to the other saved UpSnap address when the current route has no sign-in.
- **Wake PC only wakes.** The quick menu's Wake PC sends one wake request and stops, without waiting for Apollo.
- **One app, not a fork.** The leftovers from the old PocketHub and the Artemis app are gone: the "Stream with the Artemis app" fallback, Copy settings from PocketHub, the hserver APK update service, and the stream client's unused PC list, app grid, settings, profiles, help, discovery and shortcut code (about 22,000 lines). The stream error dialog no longer has a Help button to Moonlight's website.
- **Home server.** Settings › Advanced › *Update service* is now **Home server** (same address and token, used for stream stats). The connection check tests it with a stats read. The bridge drops its APK update and auto-publish endpoints; `bridge/install.sh` installs or updates it on hserver.
- **One look everywhere.** Every dialog, menu and notice in the stream uses the PocketHub theme: rounded cards, theme colours and the same focus ring as Home. Notices appear as a themed bar at the bottom of the stream instead of grey system toasts. Text fields, menus and other stock controls in the app now take their colours from the theme, and popups no longer pick up a tint.
- **Leaner releases.** Smaller arm64-only APK, Opus interface sounds; releases are published by hand from GitHub Actions with notes from the merged PRs.

- **Offline.** With no network, Home says so and stops checking the PC, then checks again the moment a network is back. Play, Wake PC, Sleep, update checks and the connection check say there's no network instead of waiting for a timeout, and stream stats wait for the next time.
- **Clearer network errors.** When the PC, UpSnap, the home server or GitHub can't be reached, messages say what happened (address not found, no answer, too slow) and what to check, instead of showing raw connection text.

### Added
- **Four new themes: Prism, Blueprint, Cartridge and Aurora** (20 in all). A theme now sets the type, corner shape, focus cursor and background as well as the colours, using bundled open fonts (Barlow, Nunito, Pixelify Sans, VT323). Settings › Appearance › Theme shows every theme as a live swatch; left and right still browse them.
- **Stay in the game.** Switch to another app (or let the screen turn off) mid-game and come back within 15 minutes: PocketHub goes straight back into the game, which kept running on the PC. Reconnecting after a dropped connection now reliably reopens the stream too.
- **PC sleep.** Home's quick menu (Y) › Sleep puts the PC to sleep through UpSnap's Sleep-On-LAN, after a confirm.
- **Resume or quit what's running on the PC.** When Apollo is running a game, Home's PC card shows it: A resumes the stream, X closes the game on the PC.
- **Instant start.** While Home shows a ready PC, PocketHub keeps Apollo's answers (pairing, PC details, app list) fresh in the background and lists the device's decoders once, so Play goes straight into the stream. Nothing is kept while the app is in the background or the PC is off.
- **Quick menu button.** Settings › Connection › Quick menu button: press any spare controller button (a back paddle, L3, Select) to open the in-stream menu with it. Swiping still works.

### Fixed
- Stream stats that couldn't be sent are tried again the next time you return to PocketHub, not only after the next stream.
- The in-stream quick menu's focus ring no longer overlaps the text of the highlighted item.
- **Keyboard** in the in-stream menu opens the full PC keyboard overlay (what a four-finger tap shows) instead of Android's text keyboard.
- The focus outline on buttons such as Play and Wake & Play now fits the button instead of sitting outside it.
- Play no longer flips to Wake & Play when one status check misses; the PC must miss three in a row.
- The quick menu's focus outline no longer touches the text. Quit game and Back to PocketHub are now the first two options.
- The app no longer freezes for a moment, and sometimes hangs, when it goes to the background while interface sounds are still loading.

## PocketHub Stream 0.2 (unreleased)

### Changed
- **PC games stream inside PocketHub.** Playing a PC game or the Desktop wakes the PC as before, then streams it with the built-in client instead of opening the Artemis app. The PC is the one in Settings; the first stream shows a one-time PIN on the launch screen to enter in Apollo.
- **One app.** Artemis's PC list, app grid, stream settings, profiles, help and discovery screens are gone. The stream screen, its menu and its messages use your PocketHub theme, the launch screen stays up while the stream connects, and the stream fades in with PocketHub's ready sound and fades back out.
- **In-stream menu.** Shorter and drawn in your theme, with large rows and a focus ring for the D-pad: Resume, Keyboard, Send keys, Mouse mode, Stream stats, PC commands, Back to PocketHub and Quit game. Artemis's touch, zoom, rotation, clipboard and on-screen controller options are gone.
- **Waking screen.** The wake strip names each step (looking for the PC, waking it, waiting for it to boot, starting the game), counts the seconds and shows a four-step track.
- **Smaller app.** Artemis's AI 3D mode is removed, with its depth model, TensorFlow Lite and OpenCV, as are two unused libraries and every language but English.
- The trial entry in Settings › Advanced is gone. **Open Artemis** leaves the quick menu unless the fallback below is on.

### Added
- **Stream settings** in Settings › Connection: resolution (Native, presets or a custom size), frame rate (Native or 30–144), bitrate (Auto, presets or a custom value), video codec, PC audio, swapped face buttons and stream stats. Frame pacing (lowest latency), picture fit, HDR (off), audio (stereo), Apollo's virtual display, rumble and motion are fixed for the handheld.
- **Updates from GitHub.** Settings › Updates checks PocketHub Stream's public GitHub releases, downloads the APK, verifies its size, SHA-256 and signing key, and installs it over the app. CI publishes a release for every green push to `main` signed with the permanent key.
- **Stream with the Artemis app**, a fallback in Settings › Advanced › Demo & troubleshooting, off by default.

## PocketHub Stream 0.1 (trial, unreleased)

The first build of the separate PocketHub Stream edition. It is based on PocketHub 0.12 plus the unreleased streaming handoff below, and installs next to PocketHub.

### Added
- **Built-in streaming trial.** Artemis's streaming client (commit `c5cf27f`) with the Moonlight C core runs inside the app. Open it from Settings › Advanced › Demo & troubleshooting › Built-in streaming (trial) to add a PC, pair with Apollo and stream. See [docs/STREAMING.md](docs/STREAMING.md).
- **Copy settings from PocketHub.** On first start PocketHub Stream asks the regular PocketHub for its settings. You confirm in PocketHub, and addresses, tokens, theme, pins, the Playnite launcher, RomM and the background come across. The same option is in Settings › Advanced.
- **Stream test in CI.** An emulator pairs with a Sunshine host, streams for 60 seconds, checks for decoded frames and quits the app on the host.

### Changed
- App ID `com.pockethub.stream`, named "PocketHub Stream". Licence GPLv3.
- Build tools: Android Gradle Plugin 8.13, Gradle 8.13, compile SDK 36, NDK 27.

### Known limits
- Not yet tested on the Mangmi Pocket Max or with Apollo itself (CI uses Sunshine).
- The APK is larger than PocketHub's, because Artemis brings its 3D and upscaling libraries.
- In-app updates still check the regular PocketHub's update service, and they refuse its APKs because the app ID differs.

## Unreleased: Seamless streaming handoff

### Changed
- **Play goes straight into the stream.** PocketHub now opens Artemis in a fresh task, so only the stream is there: no Artemis PC list or app grid left over from an earlier visit, and when the stream ends you land back in PocketHub instead of in Artemis's menus.
- **Launch screen.** When the PC is ready, a full-screen card with the game's artwork, its name and a progress line fades in, and Artemis fades in over it. Desktop gets its monitor art. Reduced motion skips the fades.
- **Welcome back.** Returning from a stream shows a short "Welcome back from …" note and refreshes the PC status and Playnite list.
- **Artemis is checked first.** If Artemis is missing or can't take launch files, PocketHub says so before waking the PC.

## 0.12: Theme pack

### Added
- **12 new themes**, for 16 in all. Each has its own palette, and several have their own backdrop or typeface:
  - **Neon**: hot pink focus and cyan selection over a synthwave grid.
  - **Phosphor**: a green CRT terminal with scanlines, dark tube corners and monospace text.
  - **Dot Matrix**: a light olive LCD with a pixel grid and monospace text.
  - **Paper**: light theme, warm paper with ink blue focus.
  - **Sakura**: cherry blossom pink and mint over soft bokeh.
  - **Moss**: forest green with a golden cursor.
  - **Abyss**: deep sea waves, aqua focus, gold selection.
  - **Sunset**: a striped retro sun on violet dusk.
  - **Crimson**: competitive red on charcoal.
  - **Grape**: purple handheld shell with lemon highlights, over bokeh.
  - **Mocha**: coffee browns with a latte cursor.
  - **Volt**: hazard yellow and electric blue over diagonal stripes.

### Changed
- **Theme picker.** Left / right on Settings > Appearance > Theme still applies each theme as you pass it, so the whole console is the preview. The side pane names the theme's character, and the swatches wrap onto several lines, each in its theme's own colours and typeface.
- Light themes use a light Material scheme, so dialogs and progress bars match.
- A unit test checks every theme's text, focus, selection and warning contrast on both its background and its panels.

## 0.11: Polish pass

### Added
- **Interface sounds.** Besides the focus tick: a select blip on A, a softer back tone on B (only when B goes somewhere), a page sound on L1 / R1 / L2 / R2, a chime when the PC is ready and a low tone when something fails. All follow Settings > Appearance > Navigation sounds. The focus tick drifts slightly in pitch so long scrolls don't sound mechanical, and the tick that follows a press is folded into the press sound.
- **Clock** beside the battery on every page and in Settings, in the system's 12 / 24 hour style.

### Changed
- **Directional page transitions.** Going deeper (Home to a page, a page to Settings, a game's page, a console's games, an Advanced page) slides in from the right; going back slides in from the left. Settings sections slide the way L1 / R1 move.
- **Focus rings ease in** instead of snapping, on tiles, buttons, settings rows and dialog buttons. Tiles dip briefly when you press A.
- **Dialogs pop in** with a short scale and fade; the Quick menu panel slides and fades in.
- **Dialog buttons** (OK, Close, Back, Save…) now show the same focus ring and tick as the rest of the console, so the cursor is never lost in a dialog.
- **Artwork fades in** once loaded: covers, game pages, the Playnite card and your background image.
- **Status lights breathe** while the PC is starting or being checked, and the wake strip grows in and folds away instead of popping.
- **Idle hints** use the same button glyphs as Settings' legend, on a quiet pill that stays readable over artwork.
- The selected Settings tab's underline grows from its centre.
- Reduced motion turns every one of these animations off.

### Faster
- Cached artwork no longer waits behind another image's decode, and PC games keep more decoded artwork (20 MB) so scrolling back through the grid and opening a game's page reuse it.
- Server game covers recompose only when the server goes on or offline, not on every sync.
- PocketHub's own code is compiled ahead of time at install (baseline profile), for smoother first scrolls and page changes after an update.

## 0.10: Your Playnite library, game by game

### Added
- **PC games.** Each Playnite game gets its own tile with its cover, platform, playtime and last played date. Pick one and PocketHub wakes the PC if needed, waits for Apollo and starts that game in Artemis.
- **The Playnite card shows your last game.** Once your library has synced, the card shows the game you played last over its artwork and opens PC games.
- **Works while the PC sleeps.** The list and artwork are kept on your home server and on the handheld, and refresh when PocketHub comes to the front.
- **Playnite add-on and setup script** for the gaming PC, plus library endpoints on the update service with their own token. See [Playnite library](docs/PLAYNITE.md).

## 0.9: Console-style Settings

### Added
- **Section tabs on the shoulder buttons.** Settings sections sit in a tab bar between L1 and R1 glyphs, like a console's system menu. L1 / R1 switch sections; the tabs are tappable but never take D-pad focus, so the cursor always stays on a setting.
- **Cursor memory.** The cursor starts on the first setting and each section remembers the last row you used. Switching sections, coming back from an Advanced page or closing a dialog puts it back there.
- **Description pane.** Rows are one line: name on the left, current value on the right. The focused row's full description and value show in a pane beside the list, so more fits on screen without scrolling.
- **Change in place.** On / Off settings, Theme, Play location, Wake service, Sign-in address and Demo scenario change with ◀ / ▶ (A still works). Adjustable rows show ‹ › while focused.
- **Theme row.** Left / right steps through the themes and applies each at once; swatches below it stay for touch.
- **Button legend.** A bottom bar shows L1 R1 Section, Start Close, ◀▶ Change (on adjustable rows), A Select and B Back. Start and B are also touch buttons. Settings no longer shows the idle hint.
- **Start closes Settings**, as it opens it. On an Advanced page Start saves.
- **Advanced pages** use the same layout with a breadcrumb, and address fields show their current value on the row.
- About lists the button map with the same glyphs.

## 0.8: Continue on Home, quicker controls and a cleanup

### Fixed in 0.8
- Server covers and screenshots load again if the app's emulation folder is removed while PocketHub is running (for example after clearing storage).

### Added
- **Continue on Home.** The pinned-apps grid on Home is replaced by a Continue tile: the last emulated game with its cover, ready with one press. Before any game is played it opens Emulation. Pinned apps still live on the Pinned shelf in Browse apps.
- **Quick menu side panel.** Y opens a panel on the right edge instead of a centred dialog. Volume and brightness adjust inline with ← / → and show a level bar; the − / + buttons stay for touch. The separate adjust dialogs are gone, here and in Settings > Device.
- **Connect Tailscale on the Playnite card.** Away from home with no VPN on, the main action reads "Connect Tailscale" instead of a wake that cannot reach the PC.
- **Letter jump.** L1 / R1 in Browse apps jump to the next or previous starting letter.
- **Ready buzz.** A short vibration when the PC is ready, so you can put the handheld down during a long wake.
- **Idle hints.** Button hints for the current page fade in after six idle seconds and fade out again, so they never hold the same OLED pixels.

### Faster
- PC status checks run only on Home and Settings, and slow from every 5 s to every 30 s after three identical readings. Any change speeds them up again.
- Volume, brightness and network reads run off the main thread.

### Cleaned up
- One controller path: START, Y, L1 and R1 reach screens only through MainActivity's shortcut events. The duplicate per-screen key handlers are removed.
- Home, Settings and the app root each keep one overlay or dialog state instead of a flag per dialog.
- View-model actions share one error helper instead of repeated try / catch blocks.
- Home moved to its own file; unused parameters, functions and branches removed.

## 0.7: AMOLED theme and UI polish

First shipped as build 0.6.114; 0.7 builds carry the same work plus fixes.

### Fixed in 0.7
- The console position row (L2, dots, R2) is no longer clipped on short landscape screens.

### Added
- **AMOLED theme.** `#000000` background so unlit pixels stay off, a pearl accent for focus and a violet secondary for selection. The backdrop glow is skipped entirely.
- **Secondary colour on every theme.** Accent marks focus and the main action; secondary marks the current choice: selected theme, filters, settings category, pinned star, progress and charging. Theme swatches preview both. Palette reference: [docs/THEMES.md](docs/THEMES.md).
- **Motion.** Theme colours crossfade (280 ms), screens and settings categories rise in (200 ms), focused tiles use a quick spring, settings rows ease their focus wash (120 ms) and confirmations slide in. Each runs only in response to input and then stops, so idle frames cost nothing. Reduced motion turns all of it off.
- **Console position.** The console picker shows a dot per console, with the current one stretched, between L2 and R2 hints.

### Fixed
- PC status kept its last reading when you return to Home, instead of flashing "Checking". It still resets when connection settings change.
- Appearance and device preferences apply while a wake is running. Connection changes show a message to finish or cancel the wake first, instead of being ignored.
- "Settings saved", imports, UpSnap sign-in and Tailscale results are short confirmations that clear themselves. Errors keep the OK dialog.
- App tiles fill their grid cells on Home and in Browse apps.
- Quick menu and other dialogs use the screen height before scrolling (the 300 dp cap was removed).
- Small labels are 11 to 12 sp and in sentence case; tile borders and placeholder icons follow the theme.
- Storage shows Android's units (for example "820 MB"), not whole GiB rounded down.
- Play location reads "Auto", "Home" or "Remote" everywhere, and the app is named "PocketHub" throughout.

### Not changed
- No permanent button-hint bar: the bottom edge stays clear, because static bars hold the same OLED pixels for hours.
- The volume, brightness and dimming adjust dialogs stay, because touch needs their − / + buttons.
- No new dependencies. The APK only grows by the code above.
