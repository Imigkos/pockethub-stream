# Integrations

The upstream contracts PocketHub relies on, checked against each project's source at the commits linked below. If you run a much newer or older version of one of these apps, check that these contracts still hold.

## Artemis

Inspected ClassicOldSong/moonlight-android commit `c5cf27f4dc822db0e863c4691e7a70c74bea977a`:

- [AndroidManifest.xml](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/AndroidManifest.xml): exported `com.limelight.ShortcutTrampoline` accepts `ACTION_VIEW` with a `.art` content/file URI.
- [ShortcutTrampoline.java](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/java/com/limelight/ShortcutTrampoline.java): opens the URI via ContentResolver, reads bracketed key/value lines, resolves the existing paired host, and handles game launch internally.
- [ShortcutHelper.java](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/src/main/java/com/limelight/utils/ShortcutHelper.java): field names `host_uuid`, `host_name`, `app_uuid`, `app_name`, `app_id`; name/UUID fallbacks supported upstream.
- [app/build.gradle](https://github.com/ClassicOldSong/moonlight-android/blob/c5cf27f4dc822db0e863c4691e7a70c74bea977a/app/build.gradle): official non-root release application ID is `com.limelight.noir`.

PocketHub imports through Android's Storage Access Framework, validates content/size, copies the original bytes into private storage and shares one `content://` FileProvider URI with a temporary read grant. It explicitly targets the verified exported activity, passes `application/octet-stream`, and supplies no guessed extras or IDs. Only one imported game exists; reimport replaces it.

Artemis must already know/pair with the host. A successful `startActivity` proves handoff only. Artemis may later display its own pairing, game, host or streaming error without informing PocketHub. The launcher shows handoff honestly and provides Open Artemis at all times. Before handoff, missing/unsupported activities and invalid/missing imports are reported locally.

### Seamless handoff

The same commit shows how the trampoline behaves once the host is online and paired: for an app it adds only the stream activity (`com.limelight.Game`, `singleTask`, `noHistory`) to Artemis's task and finishes itself; with no app it rebuilds `PcView → AppView`. `Game` is not exported, so the trampoline (and its short "Establishing connection" spinner) is the only supported way in. PocketHub builds on that:

- It starts the trampoline with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`. Without the clear, the trampoline joins whatever Artemis task is already there, so a PC list opened earlier would appear when the stream ends. With it, the stream is alone in its task and ending it returns to PocketHub. Launching while another stream is still open in Artemis replaces that stream activity; Apollo resumes the same app if it is the one you picked, and Artemis asks before quitting a different running app.
- It waits until Apollo answers `serverinfo` before handing off, so the trampoline's own wake-on-LAN retries and offline dialog are normally skipped.
- It shows a full-screen launch screen (artwork, title, progress) for a short beat (450 ms, none with reduced motion) and opens Artemis with a fade, so Artemis appears over that screen rather than over Home.
- It checks that the installed Artemis exports the trampoline before sending any wake request.
- Stream quality, resolution and other stream settings are Artemis's own; there is no supported intent extra to set them, so PocketHub does not try.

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

Apollo readiness is an HTTP(S) GameStream `serverinfo` response whose root status is 200 and whose streaming version and unique host ID are present. When a game export supplies a host UUID, it must match. Host/service URL, total timeout, poll interval and per-request timeout are configurable. This does not prove pairing, encoder availability or successful playback; Artemis owns those checks.

Network clients permit only resolved private LAN, loopback, link-local or Tailscale addresses, reject redirects, and use normal TLS verification. Literal IPs and the actual connection route are checked as well. HTTP is supported for existing private UpSnap/GameStream endpoints, without a global TLS trust bypass. Tokens are held encrypted with Android Keystore and backups are disabled. UpSnap passwords are not persisted; update publisher credentials never belong on the phone.

## Home/Remote and live status

UpSnap's documented read-only record route is GET /api/collections/devices/records/:id; its status field reports online/offline (see the [REST API wiki](https://github.com/seriousm4x/UpSnap/wiki/Rest-API)). Foreground status first checks Apollo's validated serverinfo response, then falls back to this authenticated read route when streaming is unavailable. A missing/failed/unauthorized status response becomes Unknown, never Off. A valid Apollo response proves On + streaming readiness; an UpSnap online record can prove On without streaming readiness. Off means off/asleep as reported by UpSnap, subject to UpSnap's own monitoring configuration and update delay. Status checks never call wake or launch.

Home/Remote persists separate readiness endpoints and optional separate UpSnap URLs. Existing readinessUrl/upsnapUrl migrate unchanged to Remote; Home starts blank rather than guessing a live IP. A bare PC IP/hostname uses HTTP port 47989 and /serverinfo; explicit URLs are preserved. Tokens are encrypted under per-origin keys with a legacy-token fallback. Neither selecting a profile nor returning to PocketHub toggles the VPN. The private bridge URL stays shared across locations.

ShortcutTrampoline reads the imported host UUID/name and looks up the paired PC in Artemis; it has no verified override to force a stream IP. PocketHub does not add unsupported extras or modify the .art bytes. Configure both saved routes inside Artemis.
