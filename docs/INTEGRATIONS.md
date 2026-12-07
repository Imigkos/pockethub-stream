# Verified upstream contracts, not claimed device tests

These are source inspections, not evidence that the installed versions on the POCO/hserver have been exercised.

## Artemis

Inspected ClassicOldSong/moonlight-android commit `c5cf27f4dc822db0e863c4691e7a70c74bea977a`:

- [AndroidManifest.xml](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/AndroidManifest.xml): exported `com.limelight.ShortcutTrampoline` accepts `ACTION_VIEW` with a `.art` content/file URI.
- [ShortcutTrampoline.java](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/java/com/limelight/ShortcutTrampoline.java): opens the URI via ContentResolver, reads bracketed key/value lines, resolves the existing paired host, and handles game launch internally.
- [ShortcutHelper.java](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/java/com/limelight/utils/ShortcutHelper.java): field names `host_uuid`, `host_name`, `app_uuid`, `app_name`, `app_id`; name/UUID fallbacks supported upstream.
- [app/build.gradle](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/build.gradle): official non-root release application ID is `com.limelight.noir`.

Pocket Hub imports through Android's Storage Access Framework, validates content/size, copies the original bytes into private storage and shares one `content://` FileProvider URI with a temporary read grant. It explicitly targets the verified exported activity, passes `application/octet-stream`, and supplies no guessed extras or IDs. Only one imported game exists; reimport replaces it. Synthetic test fixtures never stand in for the user's real export.

Artemis must already know/pair with the host. A successful `startActivity` proves handoff only. Artemis may later display its own pairing, game, host or streaming error without informing Pocket Hub. The launcher shows handoff honestly and provides Open Artemis at all times. Before handoff, missing/unsupported activities and invalid/missing imports are reported locally.

## Tailscale

Inspected tailscale/tailscale-android commit `b110133640ceb2b250582c18be9e99bd54bb6b8d`:

- [AndroidManifest.xml](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/AndroidManifest.xml)
- [AutomationActivity.kt](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/java/com/tailscale/ipn/AutomationActivity.kt)
- [IPNReceiver.java](https://github.com/tailscale/tailscale-android/blob/b110133640ceb2b250582c18be9e99bd54bb6b8d/android/src/main/java/com/tailscale/ipn/IPNReceiver.java)

The package is `com.tailscale.ipn`; exported actions are `com.tailscale.ipn.CONNECT_VPN` and `com.tailscale.ipn.DISCONNECT_VPN`. Pocket Hub first resolves the exported activity, falling back to the verified exported receiver for older installed versions. If neither exists it opens Tailscale. Login/VPN consent must happen in Tailscale. A sent request is not labelled Connected/Disconnected; no reliable completion callback is assumed. The user explicitly chooses each action. No force-stop, accessibility service, root command or background auto-toggle is used.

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

Wake is a GET mutation in UpSnap; Pocket Hub never calls it for status and never automatically retries it. The optional bridge exposes an authenticated POST and maps it to exactly one configured UpSnap record. No caller-supplied command or target is accepted.

The user's UpSnap URL is `http://100.96.25.125:8091`. The installed version and Apollo device ID are still unknown. A connection attempt here failed; the running API has NOT been verified. Successful device-list loading verifies read/auth routes only; a real wake test is needed before claiming wake compatibility.

## Readiness and transport

Apollo readiness is an HTTP(S) GameStream `serverinfo` response whose root status is 200 and whose streaming version and unique host ID are present. When a game export supplies a host UUID, it must match. Host/service URL, total timeout, poll interval and per-request timeout are configurable. This does not prove pairing, encoder availability or successful playback; Artemis owns those checks.

Network clients permit only resolved private LAN, loopback, link-local or Tailscale addresses, reject redirects, and use normal TLS verification. Literal IPs and the actual connection route are checked as well. HTTP is supported for existing private UpSnap/GameStream endpoints, without a global TLS trust bypass. Tokens are held encrypted with Android Keystore and backups are disabled. UpSnap passwords are not persisted; update publisher credentials never belong on the phone.

## Home/Remote and live status

UpSnap's documented read-only record route is GET /api/collections/devices/records/:id; its status field reports online/offline (see the [REST API wiki](https://github.com/seriousm4x/UpSnap/wiki/Rest-API)). Foreground status first checks Apollo's validated serverinfo response, then falls back to this authenticated read route when streaming is unavailable. A missing/failed/unauthorized status response becomes Unknown, never Off. A valid Apollo response proves On + streaming readiness; an UpSnap online record can prove On without streaming readiness. Off means off/asleep as reported by UpSnap, subject to UpSnap's own monitoring configuration and update delay. Status checks never call wake or launch.

Home/Remote persists separate readiness endpoints and optional separate UpSnap URLs. Existing readinessUrl/upsnapUrl migrate unchanged to Remote; Home starts blank rather than guessing a live IP. A bare PC IP/hostname uses HTTP port 47989 and /serverinfo; explicit URLs are preserved. Tokens are encrypted under per-origin keys with a legacy-token fallback. Neither selecting a profile nor returning to PocketHub toggles the VPN. The private bridge URL stays shared across locations.

ShortcutTrampoline reads the imported host UUID/name and looks up the paired PC in Artemis; it has no verified override to force a stream IP. PocketHub does not add unsupported extras or modify the .art bytes. Configure both saved routes inside Artemis.
