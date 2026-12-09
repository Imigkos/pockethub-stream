# Changelog

PocketHub versions are `MAJOR.MINOR.BUILD`. The release series (`0.6`) is set in `.github/workflows/android.yml` as `RELEASE_SERIES`; the build number is the GitHub Actions run number, and the version code is `run × 100 + attempt`, so every main build installs over the last one. hserver's publisher picks up a signed main build once its console checks pass, and the phone shows it under Settings > Updates with the text from `release-notes.md`.

Bump `RELEASE_SERIES` when a roadmap milestone starts (0.7 for emulation and offline libraries). UI and polish work stays in the current series.

## 0.6 series: AMOLED theme and UI polish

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
- No permanent button-hint bar: the roadmap keeps the bottom edge clear and static bars hold the same OLED pixels for hours.
- The volume, brightness and dimming adjust dialogs stay, because touch needs their − / + buttons.
- No new dependencies. The APK only grows by the code above.
