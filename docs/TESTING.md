# Exact test steps

## Automated

With Java 17+ and the Android SDK installed:

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

`core` contains 18 JUnit tests. Wake tests cover already awake, a single wake followed by readiness, timeout, cancellation while checking/waking/polling, repeated activation, stale responses after cancel/retry, wake without launch, launch failure and all demo scenarios. Protocol tests cover `.art` parsing, missing/duplicate/invalid identifiers, non-GameStream responses, wrong host UUID, DTD rejection, response limits and private network policy.

With Node 22+ (no npm packages needed):

```powershell
node --test bridge/test/*.test.mjs
```

Default service tests use the exact production handler and real temporary disk writes, with fake UpSnap responses and no sockets. They test role separation, publishing/downloading/hash metadata, monotonically increasing versions, invalid uploads, fixed-target wake, one wake with cooldown, disabled wake, failure handling, private addresses and required credentials.

On an unrestricted computer, also test real HTTP transport:

```powershell
$env:POCKET_TEST_HTTP = 'true'
node --test bridge/test/*.test.mjs
Remove-Item Env:POCKET_TEST_HTTP
```

The included GitHub workflow builds/tests and uploads a debug artifact only if this source is later placed in a GitHub repository. No repository was created and no workflow has run here.

## Emulator or POCO: offline launcher

1. Install and launch from the existing launcher. Do not select Pocket Hub as Home yet.
2. Disable Wi-Fi/mobile data. Favorites and All Apps must remain usable. All Apps must contain real launchable apps, excluding Pocket Hub itself.
3. Long press a local app tile, or focus it and press X. It must appear in Favorites. Relaunch Pocket Hub: it must remain pinned. Repeat to unpin.
4. Open an app, then use Back to return. Previously selected tile should regain focus. Install/uninstall another app and return; its list entry should update.
5. Connect a controller, or use emulator arrow keys. Verify arrows/D-pad and left-stick traversal, visible focus, A/Enter to select, B/Back to return, and scrolling to offscreen tiles. Verify holding a stick repeats after a short initial delay.
6. Open Settings → Android Settings. Return. Manually choose Pocket Hub under default Home app settings, then manually switch back. Pocket Hub must never switch automatically.
7. Test a landscape phone window and a 1920×1080 landscape emulator. Physical MANGMI buttons, density and OEM Home behaviour still need testing on the handheld.

## Demo Wake & Play: no server required

Keep Demo mode ON. No game export or real PC configuration is required.

| Scenario | Action | Expected |
| --- | --- | --- |
| Already awake | Save scenario, select PC tile | Checking, then fake handoff; no real wake/Artemis launch |
| Waking → ready | Save scenario, select PC tile | Waking, then fake handoff in roughly four seconds |
| Timeout | Save scenario, select PC tile | Waking, then Timed out at roughly six seconds; Retry available |
| Cancel | Start waking, press Cancel or B | Cancelled; no later fake/real launch |
| Leave app | Start waking, press Home | Polling cancelled; returning does not restart or launch |
| Repeated input | Press A repeatedly during an attempt | One attempt and one fake handoff |
| Wake PC | Use dock action | Readiness result with no game launch |
| Tailscale demo | Open its dialog | Connect/disconnect disabled; Open Tailscale is a separate explicit real-app action |

The generic All Apps list and explicit Open Artemis/Open Tailscale buttons open real installed apps even while the simulated PC flow is selected. They are never invoked by the demo state machine.

## Live integration: only after configuring real details

1. Verify the installed UpSnap image/version on hserver (see bridge README). Sign in and load its real device list from Pocket Hub. Confirm Apollo's record ID.
2. Import one actual `.art` export and verify its displayed game/host names. Enter Apollo's separate streaming-service URL. Disable Demo mode and save.
3. With Apollo already on and its service working, select the PC tile. Expect no UpSnap wake; Artemis opens the selected game exactly once. Check in Artemis that streaming really starts.
4. Return to Pocket Hub. It must not relaunch the game automatically. If Artemis reports pairing/host/app errors, use Open Artemis; Pocket Hub cannot receive those internal errors as a result callback.
5. With your permission and the PC in a known wakeable state, use Wake PC. Observe one UpSnap request and poll the streaming service until Ready. A ping/UpSnap online status is insufficient.
6. Repeat with the PC tile to test Wake & Play. Cancel midway: no Artemis launch should follow, although the PC may still wake from the request already sent.
7. Disable the path to Apollo or stop its streaming service yourself; expect Timed out or a clear request error, Cancel/Retry, and no game launch.
8. Test Tailscale Connect/Disconnect manually. Confirm the actual state in Tailscale and service reachability; the upstream actions do not provide a reliable result callback.

No live wake, host sleep, service stop, configuration change or server deployment was performed during development in this session.

## In-app APK updates

1. Install a locally built code-1 APK. Keep its signing key.
2. Deploy the reviewed optional service privately, and set its URL/read token in Pocket Hub.
3. Build and publish a code-2 APK using the same key. Check → Download → Install in the app. Expect the Android confirmation and version 0.1.1 after reopening; pins/settings must remain.
4. Try an incorrect read token: a visible HTTP error. It must not publish/wake anything.
5. Try publishing the same/lower version code: server returns 409 and retains the current release.
6. Publish a build signed with another key: the app must reject it before opening the installer. Restore the original key and publish a higher code to recover.
7. Cancel a download: no installer should open and the partial file should be removed. Retry a normal download.
8. Replace the latest release between check and download: download must fail with a changed-release message (HTTP 412), then a fresh check should offer the new version.

The service checks container shape and publishes hashes; Android's APK parser/signature checks and the system installer are responsible for validating the actual Android package.
