# Setup

This guide connects PocketHub to your gaming PC and home server. Everything here is optional: without it PocketHub still works as a launcher for Android apps and local emulation.

Addresses below are examples. Use your own LAN and Tailscale addresses.

## The pieces

| Machine | What runs there | Default port |
| --- | --- | --- |
| Gaming PC | Apollo (or Sunshine), Playnite | 47989 (GameStream `/serverinfo`) |
| Home server | UpSnap | 8091 in the examples here |
| Home server | RomM, optional | 8093 |
| Home server | PocketHub update service, optional | 8092 |
| Handheld | PocketHub, Artemis, Tailscale, RetroArch | |

The home server is a separate, always-on machine. It stays awake so it can wake the gaming PC with Wake-on-LAN. Any small Linux box with Docker works.

Put the handheld, the gaming PC and the home server on the same [Tailscale](https://tailscale.com/) network so the Remote route works away from home. Keep every service bound to LAN or Tailscale addresses only. Don't forward ports or use Tailscale Funnel.

## 1. Streaming: Apollo and Artemis

1. Install [Apollo](https://github.com/ClassicOldSong/Apollo) on the gaming PC and add Playnite (or the games you want) as an app.
2. Install [Artemis](https://github.com/ClassicOldSong/moonlight-android) on the handheld and pair it with Apollo. Add the PC in Artemis by both its LAN address and its Tailscale address, because Artemis picks its own stream route.
3. In Artemis, export a launcher shortcut (`.art` file) for the app you want on the Playnite card.
4. In PocketHub open **Settings > Advanced > Playnite launcher** and import that file. PocketHub hands it to Artemis unchanged.
5. Optional: to see each Playnite game on the handheld instead of one Playnite entry, follow [Playnite library](PLAYNITE.md).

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

Changing the route never wakes the PC, launches a game or toggles Tailscale. Away from home with Tailscale off, the Playnite card offers **Connect Tailscale** instead.

## 3. Wake: UpSnap

1. Run [UpSnap](https://github.com/seriousm4x/UpSnap) on the home server and add the gaming PC with its MAC address. Enable Wake-on-LAN in the PC's BIOS and network adapter.
2. Create an ordinary (non-admin) UpSnap user for PocketHub.
3. In PocketHub open **Settings > Advanced > UpSnap account**, choose the Home or Remote sign-in address, sign in, load devices and select the gaming PC. Sign in once for each address you use. PocketHub keeps a token, not your password.

With wake set up, pressing the Playnite card does this: check whether Apollo answers, send one wake request if not, wait until Apollo's `/serverinfo` is valid, then open Artemis. Cancel stops waiting, though a wake already sent can't be undone. Timeouts are in **Advanced > Demo & troubleshooting**.

As an alternative to UpSnap sign-in on the handheld, the [update service](../bridge/README.md) can expose a fixed wake endpoint for one PC. Pick **Private bridge** as the Wake service and enter its URL and wake token.

## 4. Check the connection

**Settings > Connection > Run connection check** gives a read-only report. It checks the streaming service, the UpSnap record and the update service on the current route, and tells sign-in problems apart from unreachable services. It never wakes or launches anything.

PC status on Home reads:

- **PC on**: Apollo answered with a valid `/serverinfo`, or UpSnap sees the PC online.
- **Off or asleep**: UpSnap reports the PC offline.
- **Status unknown**: neither could be read. PocketHub never guesses Off.
- **Setup needed**: no address is configured for the current route.

**Wake PC** in the same section wakes the PC without opening a stream.

## 5. Emulation and updates

- [Emulation](EMULATION.md): RetroArch, your ROM folder and the RomM server library.
- [Updates](UPDATES.md): the private update service and automatic publishing.

## Demo mode

**Settings > Advanced > Demo & troubleshooting > Demo mode** simulates the PC flow with no network requests. Scenarios: already awake, waking then ready (about four seconds), and timeout (about six seconds). Use it to try Cancel and Retry, then turn it off for real use.
