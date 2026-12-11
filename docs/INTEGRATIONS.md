# Integrations

The upstream contracts PocketHub Stream relies on, checked against each project's source at the commits linked below. If you run a much newer or older version of one of these apps, check that these contracts still hold.

## Apollo

The stream client in `stream/` speaks GameStream to Apollo directly (see [streaming](STREAMING.md)). The app pairs once with a PIN shown on the launch screen and keeps Apollo's certificate; later streams and the running-game check use that pinned certificate. Games are found in Apollo's app list by app UUID (ApolloSync gives each Playnite game its Playnite ID), or by name for Desktop. Apollo refuses a new game while another runs, so the app closes the running one first.

The imported `.art` launcher is the line-based file Apollo exports: bracketed key/value lines with `host_uuid`, `host_name`, `app_uuid`, `app_name` and `app_id`. The app reads the host UUID from it to check that `/serverinfo` answers from the right PC, and the app for the Playnite card.

## Tailscale

Inspected tailscale/tailscale-android commit `b110133640ceb2b250582c18be9e99bd54bb6b8d`:

- [AndroidManifest.xml](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/AndroidManifest.xml)
- [AutomationActivity.kt](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/java/com/tailscale/ipn/AutomationActivity.kt)
- [IPNReceiver.java](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/java/com/tailscale/ipn/IPNReceiver.java)

The package is `com.tailscale.ipn`; exported actions are `com.tailscale.ipn.CONNECT_VPN` and `com.tailscale.ipn.DISCONNECT_VPN`. PocketHub first resolves the exported activity, falling back to the verified exported receiver for older installed versions. If neither exists it opens Tailscale. Login/VPN consent must happen in Tailscale. A sent request is not labelled Connected/Disconnected; no reliable completion callback is assumed. The user explicitly chooses each action. No force-stop, accessibility service, root command or background auto-toggle is used.

## UpSnap

Inspected seriousm4x/UpSnap commit `14b9e031d5a97728820fd978dac2fd78fc457005` and the [REST API wiki](https://github.com/seriousm4x/UpSnap/wiki/Rest-API):

- [pb.go](https://github.com/seriousm4x/UpSnap/blob/14b9e031d5a97728820fd978dac2fd78fc457005/backend/pb/pb.go) registers the wake route and its permission check.
- [handlers.go](https://github.com/seriousm4x/UpSnap/blob/14b9e031d5a97728820fd978dac2fd78fc457005/backend/pb/handlers.go) implements wake and the `async=true` query parameter. Asynchronous mode returns after accepting the request; it does not establish streaming readiness.

Used contracts:

| Operation | Contract |
| --- | --- |
| Ordinary-user login | `POST /api/collections/users/auth-with-password`, JSON identity/password |
| Read device records | `GET /api/collections/devices/records?page=N&perPage=100`, authenticated |
| Wake configured device | `GET /api/upsnap/wake/ACTUAL_RECORD_ID?async=true`, authenticated |

Wake is a GET mutation in UpSnap; PocketHub never calls it for status and never automatically retries it. The optional bridge exposes an authenticated POST and maps it to exactly one configured UpSnap record. No caller-supplied command or target is accepted.

Loading the device list proves sign-in and read access only. Test a real wake against your UpSnap version before relying on it.

## Readiness and transport

Apollo readiness is an HTTP(S) GameStream `serverinfo` response whose root status is 200 and whose streaming version and unique host ID are present. When a game export supplies a host UUID, it must match. Host/service URL, total timeout, poll interval and per-request timeout are configurable. This does not prove pairing, encoder availability or successful playback; the stream client checks those when it connects.

Network clients permit only resolved private LAN, loopback, link-local or Tailscale addresses, reject redirects, and use normal TLS verification. Literal IPs and the actual connection route are checked as well. HTTP is supported for existing private UpSnap/GameStream endpoints, without a global TLS trust bypass. Tokens are held encrypted with Android Keystore and backups are disabled. UpSnap passwords are not persisted.

## Home/Remote and live status

UpSnap's documented read-only record route is GET /api/collections/devices/records/:id; its status field reports online/offline (see the [REST API wiki](https://github.com/seriousm4x/UpSnap/wiki/Rest-API)). Foreground status first checks Apollo's validated serverinfo response, then falls back to this authenticated read route when streaming is unavailable. A missing/failed/unauthorized status response becomes Unknown, never Off. A valid Apollo response proves On + streaming readiness; an UpSnap online record can prove On without streaming readiness. Off means off/asleep as reported by UpSnap, subject to UpSnap's own monitoring configuration and update delay. Status checks never call wake or launch.

Home/Remote persists separate readiness endpoints and optional separate UpSnap URLs. Existing readinessUrl/upsnapUrl migrate unchanged to Remote; Home starts blank rather than guessing a live IP. A bare PC IP/hostname uses HTTP port 47989 and /serverinfo; explicit URLs are preserved. Tokens are encrypted under per-origin keys with a legacy-token fallback. Neither selecting a profile nor returning to PocketHub toggles the VPN. The private bridge URL stays shared across locations.
