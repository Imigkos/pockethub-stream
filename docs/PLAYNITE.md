# Your Playnite library on the handheld

PocketHub can show every Playnite game as its own tile, with its cover, playtime and when you last played it. Picking a game wakes the PC if it's asleep, waits for Apollo, and streams that game.

The list lives on your home server and on the handheld, so it shows even while the gaming PC sleeps or you're offline.

## How it fits together

| Where | What | Job |
| --- | --- | --- |
| Gaming PC | [ApolloSync](https://github.com/sharkusmanch/playnite-apollo-sync) Playnite add-on | Adds the games you choose to Apollo as separate apps. Each app gets the Playnite game's ID as its Apollo UUID. |
| Gaming PC | PocketHub library sync (`playnite/PocketHubSync`) | Sends your game list and resized artwork to the bridge whenever Playnite starts, the library updates or a game stops. It only sends games that are in Apollo. |
| Home server | The PocketHub [bridge](../bridge/README.md) | Stores the list and artwork. The PC writes with the library token; the handheld reads with the read token. |
| Handheld | PocketHub Stream | Keeps a copy, shows the games, and streams the chosen one by its Apollo UUID. |

## Setup

You need the [home service](../bridge/README.md) on hserver and the Playnite launcher `.art` imported on the handheld ([Setup](SETUP.md), step 1). The app uses that file to identify your PC.

1. **Bridge.** Install or update the [home service](../bridge/README.md#install-or-update). `install.sh` prints the gaming PC's **library token**.

2. **ApolloSync.** In Playnite open **Add-ons > Browse**, search for ApolloSync and install it (or get the `.pext` from its [releases](https://github.com/sharkusmanch/playnite-apollo-sync/releases)). In its settings pick the filter presets for the games you want to stream and turn on the sync triggers.

3. **PocketHub library sync.** On the gaming PC, from the repository folder:

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\Configure-PlayniteSync.ps1
   ```

   It finds Apollo's `apps.json`, asks for the library token, checks it against the bridge, saves it for your Windows user only (DPAPI) and installs the add-on into Playnite. Options:

   - `-Url http://SERVER:8092` if your bridge isn't at the default address.
   - `-AppsJson PATH` if Apollo isn't in `Program Files\Apollo` (use the same path as ApolloSync).
   - `-PlayniteExtensions PATH` for a portable Playnite.
   - `-IncludeGamesNotInApollo` to list every Playnite game. Games that aren't in Apollo show a "Not in Apollo" badge and can't be started.

4. **Restart Playnite.** It syncs on start. **Main menu > Extensions > PocketHub** has *Sync library to PocketHub now* and *Show last PocketHub sync result*.

5. **Handheld.** Nothing new to enter: the app uses the home server address and read token in **Settings > Advanced > Home server**. The Playnite card on Home now shows your last played game and opens **PC games**.

## Using it

- **Home:** the Playnite card shows the game you played last and how many games you have. A opens PC games.
- **PC games:** move through the covers and press A to play. The panel on the left shows the focused game, its playtime and whether the PC is on. **Refresh** fetches the list again. B goes back.
- Away from home with Tailscale off, the page offers **Connect Tailscale**.
- The list refreshes when PocketHub comes to the front and when you open PC games. If the bridge can't be reached, the saved list stays.

## What gets sent

For each game: Playnite ID, name, platform, library source (for example Steam), last played date, date added, playtime in minutes, favourite and installed flags, and its cover and background resized to 480 × 720 and 1280 × 720 JPEG. Nothing else from Playnite leaves the PC, and nothing goes anywhere but your bridge.

Logs are in `%LOCALAPPDATA%\PocketHub\playnite-sync.log`; resized artwork is cached next to it. Settings are in `%APPDATA%\PocketHub\playnite-sync.json`.

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| "No games synced yet" on the handheld | Check the sync log on the PC. Run *Sync library to PocketHub now*. |
| Log says "Library token required" or "disabled" | The bridge has no `LIBRARY_TOKEN`, or the token differs. Repeat setup steps 1 and 3. |
| Log says "N Playnite games are not in Apollo yet" | Those games don't match ApolloSync's filter. Add them to a synced preset or use `-IncludeGamesNotInApollo`. |
| A game starts the wrong app or nothing | Restart Apollo after ApolloSync adds games, then try again. Apollo 0.3.6 or newer is needed to start apps by UUID. |
| "Import your Apollo .art export" | Import the Playnite launcher `.art` in Settings > Advanced. Any app's export works; PocketHub only takes the host from it. |

## Removing it

Delete `PocketHubSync` from Playnite's `Extensions` folder and `%APPDATA%\PocketHub\playnite-sync.json`. On the server, remove `LIBRARY_TOKEN` from `.env` and the `data/library` folder. On its next refresh the handheld finds no library on the bridge, removes its saved copy and shows the single Playnite card again.
