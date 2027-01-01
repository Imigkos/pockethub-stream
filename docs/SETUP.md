# Setup

This guide connects PocketHub Stream to your gaming PC and home server. Everything here is optional: without it the app still works as a launcher for Android apps and local emulation.

Addresses below are examples. Use your own LAN and Tailscale addresses.

## The pieces

| Machine | What runs there | Default port |
| --- | --- | --- |
| Gaming PC | Apollo (or Sunshine), Playnite | 47989 (GameStream `/serverinfo`) |
| Home server | UpSnap | 8091 in the examples here |
| Home server | RomM, optional | 8093 |
| Home server | Home service (bridge), optional | 8092 |
| Handheld | PocketHub Stream, Tailscale, RetroArch | |

The home server is a separate, always-on machine. It stays awake so it can wake the gaming PC with Wake-on-LAN. Any small Linux box with Docker works.

Put the handheld, the gaming PC and the home server on the same [Tailscale](https://tailscale.com/) network so the Remote route works away from home. Keep every service bound to LAN or Tailscale addresses only. Don't forward ports or use Tailscale Funnel.

## 1. Streaming: Apollo

1. Install [Apollo](https://github.com/ClassicOldSong/Apollo) on the gaming PC and add Playnite (or the games you want) as an app.
2. Export a launcher (`.art` file) for the app you want on the PC card, and in the app open **Settings > Advanced > Playnite launcher** and import it. It names your PC and the app the card starts.
3. Enter the PC's addresses (step 2 below). The first stream shows a 4-digit PIN: enter it in Apollo's web page on the PC (**Pairing** tab). The pairing is kept.
4. Optional: to see each Playnite game on the handheld, turn on Apollo's Playnite sync on the PC. PocketHub lists every app in Apollo, with its box art, on the PC games page. For total playtime, genres and installed state, also click **Add to Playnite** in the PocketHub PC window and restart Playnite.

## 2. Home and Remote addresses

Open **Settings > Advanced > PC & network addresses**:

| Setting | Example | Meaning |
| --- | --- | --- |
| Home PC IP / serverinfo URL | `192.168.1.50` | The gaming PC on your LAN |
| Remote PC IP / serverinfo URL | `100.64.0.10` | The gaming PC's Tailscale address |
| Home UpSnap URL | `http://192.168.1.20:8091` | UpSnap on the server, by LAN address |
| Remote UpSnap URL | `http://100.64.0.20:8091` | UpSnap on the server, by Tailscale address |

A bare IP or hostname becomes `http://ADDRESS:47989/serverinfo`. A full URL keeps a custom port or path.

**Settings > Connection > Play location** chooses the route:

- **Automatic** tries the Home PC first, then the home UpSnap record (which proves you are home even while the PC sleeps). If neither answers within about two seconds, it uses Remote.
- **Home** and **Remote** always use that route.

Changing the route never wakes the PC, launches a game or toggles Tailscale. Away from home with Tailscale off, the PC card offers **Connect Tailscale** instead.

## 3. Wake: UpSnap

1. Run [UpSnap](https://github.com/seriousm4x/UpSnap) on the home server and add the gaming PC with its MAC address. Enable Wake-on-LAN in the PC's BIOS and network adapter.
2. Create an ordinary (non-admin) UpSnap user for PocketHub.
3. In PocketHub open **Settings > Advanced > UpSnap account**, choose the Home or Remote sign-in address, sign in, load devices and select the gaming PC. Sign in once for each address you use. PocketHub keeps a token, not your password, and renews it when you open the app. UpSnap ends sign-ins after 14 days, so sign in again if you leave PocketHub unopened for longer.

With wake set up, pressing the PC card does this: check whether Apollo answers, send one wake request if not, wait until Apollo's `/serverinfo` is valid, then start the stream. Cancel stops waiting, though a wake already sent can't be undone. Timeouts are in **Advanced > Demo & troubleshooting**.

As an alternative to UpSnap sign-in on the handheld, the [home service](../bridge/README.md) can expose a fixed wake endpoint for one PC. Pick **Private bridge** as the Wake service and enter its URL and wake token.

## 4. Check the connection

**Settings > Connection > Run connection check** gives a read-only report. It checks Apollo, PocketHub PC (once paired), the UpSnap record and the home server on the current route, and tells sign-in problems apart from unreachable services. It never wakes or launches anything.

PC status on Home reads:

- **PC on**: Apollo answered with a valid `/serverinfo`, or PocketHub PC or UpSnap sees the PC on. With PocketHub PC paired, the line also says why Apollo can't stream, when the PC will sleep (or that a download holds sleep off), and when Windows still waits for a sign-in: start Desktop and sign in first.
- **Off or asleep**: UpSnap reports the PC offline.
- **Status unknown**: neither could be read. PocketHub never guesses Off.
- **Setup needed**: no address is configured for the current route.

**Wake PC** in the same section wakes the PC without opening a stream.

## 5. Emulation and updates

- [Emulation](EMULATION.md): RetroArch, your ROM folder and the RomM server library.
- [Updates](UPDATES.md): in-app updates from GitHub releases.

## 6. PocketHub as the system

PocketHub handles the handheld's own screens so Android's rarely show. Under **Settings > Device > Permissions**, allow each once:

- **Notification access:** the notification panel (status bar bell), app badges and the lock screen's notifications.
- **Usage access:** the recent apps switcher also lists apps opened outside PocketHub.
- **Change system settings:** brightness, auto brightness and screen timeout.
- **Nearby devices** (Android 12 and later): the Bluetooth page lists paired devices.

Then turn on **PocketHub controls** (same page; it opens Android's accessibility settings). With it on:

- Hold **Select + Start** for half a second in any app or game to open the quick panel. Change or turn off the combo under **Quick panel combo**.
- The recent apps key opens PocketHub's switcher.
- **Sleep** turns the screen off, and PocketHub's lock screen shows when it wakes. A unlocks. Set Android's own screen lock to None, or its PIN or pattern still asks after PocketHub's.

PocketHub controls reads button presses only (to spot the combo), never what is on screen, and stores nothing. Android keeps a few things to itself: switching Wi-Fi opens its small Wi-Fi panel over PocketHub, and pairing, display modes, date and time and app permissions open its own pages.

## Demo mode

**Settings > Advanced > Demo & troubleshooting > Demo mode** simulates the PC flow with no network requests. Scenarios: already awake, waking then ready (about four seconds), and timeout (about six seconds). Use it to try Cancel and Retry, then turn it off for real use.
