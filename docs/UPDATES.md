# Updates

PocketHub Stream updates itself from this repository's GitHub releases. No server or token is needed.

## On the handheld

1. Open **Settings > Updates > Check for updates**. If a newer release is out, it shows the version and what's new. Choose **Download update**, then **Install update**.
2. The first time, Android asks you to allow PocketHub Stream to install apps. Allow it, come back and press Install again.

The app also checks when it comes to the foreground (at most every 30 minutes) and shows a badge when an update is waiting. Before offering an install it checks the APK's size, hash, package name, version and signing certificate. A verified download survives an app restart, and you can remove it from Updates.

After an update installed from here starts, Home shows its notes once (**What's new**).

Updates keep your settings, pins and tokens. Never uninstall to update: that wipes them. If you must reinstall, first use **Settings > Advanced > Back up settings**, then **Restore from backup** afterwards; sign-ins and tokens are not in the backup and are entered again. An APK signed with a different key can't install over the existing app.

## Publishing a release

Releases are made only by hand: in GitHub, open **Actions > Android > Run workflow** on `main`. The run:

1. Builds and unit-tests the app, runs the emulator UI gate, and streams for 60 seconds from a Sunshine host.
2. Builds the arm64 APK with the permanent signing key and smoke-tests the optimised build on the emulator.
3. Publishes a GitHub release with `PocketHubStream.apk`, its `release.json` manifest, and a short "what's new" list.

The list is made from the titles of the pull requests merged since the previous release. To word an entry for the handheld, add a line `Release note: <text>` to the PR description; `Release note: none` leaves the PR out.
