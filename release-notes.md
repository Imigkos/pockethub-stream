Reliable updates, console home and controller settings

- Changing themes, artwork dimming or update preferences no longer restarts PC status monitoring.
- Automatic update checks observe their own settings, retry when the read token is replaced, and check a new update source immediately.

- Select/Menu or a long press on an Android app opens its action menu: Open, Pin/Unpin, pinned position and Android app settings.
- Closing an app menu restores controller focus to the same tile. X remains the quick pin shortcut.

- Arrange pinned Android apps from Appearance. Home and the Pinned shelf share the saved order.
- Controller left/right or touch arrows move an app; A–Z restores the default order. Removed apps do not disrupt your remaining pins.

- Custom artwork has a saved dimming control, adjustable with the controller or touch.
- Background load/import/remove operations run in order, so an earlier load cannot restore a removed image.

- Brightness adjustments keep accurate 5% steps without rounding drift; volume adjustments do less work per press.
- Device/Connection settings show the current network type and Android VPN presence without requesting location access.

- Touch-opened dialogs gain controller focus when their window is ready, so B closes them reliably.

- Automatic publishing waits for successful controller checks for the same commit, including the latest rerun attempt.
- Server setup checks GitHub read access before replacing its saved configuration; token replacement uses a hidden prompt.

- Connection checks report Apollo streaming readiness, UpSnap sign-in/power status and updater access separately.
- Checks show response times and never send a wake command, open a stream or change Tailscale.

- Android Apps now has All apps, Pinned and Recent shelves.
- Recent apps keep launch order across restarts, with a one-button history clear.
- Controller X pins/unpins across every shelf; uninstalled apps disappear from the visible recent list.

- Verified APK downloads survive an app restart and are checked again before recovery.
- Failed update checks and cancellation keep an already verified download available to install.
- Remove a downloaded APK from Updates to free storage without losing your settings.

- New Playnite home with background artwork, ambient lighting and clear controller focus.
- Midnight, Glacier and Ember themes, plus a custom background picker.
- Settings now use console categories. URLs, accounts and tokens live under Advanced.
- Media volume and optional device brightness controls, Wi-Fi/Bluetooth panels and other useful device options.
- Y opens quick controls; Start opens Settings; L1/R1 switch Home/Apps or settings categories.
- Automatic Home/Remote detection with manual overrides and a fixed route during each wake attempt.
- Update badge on startup and release notes in the Updates menu.
- Private hserver automatic publishing support for successful, permanently signed GitHub builds.
