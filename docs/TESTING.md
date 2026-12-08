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
3. Focus a local app and press X, or hold the tile / press Select and choose Pin to home. It must appear in the pinned panel. Relaunch Pocket Hub: it must remain pinned. Repeat to unpin. Use Appearance → Arrange pinned apps to change its position; Home and the Pinned shelf must show the same order.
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

## Playnite home, live status and play locations

1. Update over the permanently signed 0.1.5 installation. Existing pins, imported Playnite launcher, Remote PC URL and UpSnap sign-in must survive.
2. In Settings, set Home PC to its LAN IP (e.g. 192.168.1.100) and Remote PC to its Tailscale IP. Bare addresses get port 47989 and /serverinfo; explicit service URLs/custom ports are preserved. Save and switch Home/Remote in the bottom dock. The selection survives a relaunch.
3. Set a Home UpSnap LAN URL if desired; leaving it blank reuses Remote UpSnap and needs Tailscale. Sign in once per different UpSnap address. Switching locations must not send a wake request, launch Artemis or toggle Tailscale.
4. Check an awake PC: PC ON and PLAY NOW when its streaming service responds. Stop only Apollo: UpSnap can still report PC ON, but streaming must be shown as unavailable. Put the PC to sleep: UpSnap reports PC OFF / ASLEEP. If neither source can be read, expect PC UNKNOWN rather than a false off state.
5. The status checks immediately on return, then every five seconds after each completed check while PocketHub is foregrounded. No background polling and no status-triggered wake or launch. Network/request timeouts can extend the interval.
6. Launch Playnite. Check that the wake strip retains Checking / Waking / Waiting / Launching and Cancel/Retry as appropriate. Return from Artemis: the completed handoff clears, status checks again and no second launch occurs. Completed wake-only results clear after 3.5 seconds; errors remain available for Retry.
7. Charge/unplug the handheld and confirm battery percentage/charging indicator updates. Test low battery, unavailable battery data and returning after time in another app.
8. Check both a landscape phone and handheld: one prominent Playnite card on the left, scrollable pinned apps on the right, clock/battery/Apps/Settings at the top and location/actions in a horizontally scrollable dock. Verify touch and controller navigation, pin/unpin, scroll, and focus restoration.

Home/Remote controls PocketHub's readiness and UpSnap addresses. The unchanged .art launcher identifies the paired PC by UUID/name; Artemis chooses its own saved stream route. Configure both LAN and Tailscale addresses in Artemis. PocketHub does not claim to force a streaming IP or edit Artemis's private database.

## PocketHub 0.3 library regression

1. Open Apps, cycle All/Pinned/Recent with L2/R2, and reopen PocketHub. The last shelf must remain selected. Hold a trigger: only one shelf change until released. If a controller emits both key and analog events, one press must still make one change.
2. Search by an app name or package. Case/accents should not matter; shelf ordering remains unchanged. Clear the query, try an unmatched query, and return with B.
3. Hide a pinned app using Select/Menu > Hide from PocketHub. It disappears from Home and every shelf but stays installed. Restore it from Appearance > Hidden apps; its pin/order/history must return. Restore all also clears hidden entries for uninstalled apps.
4. Open Controller guide from Device and from the quick menu. D-pad scrolls; B returns to the correct parent. On real hardware, connect/disconnect a controller and confirm the list updates without reopening. Verify analog trigger behavior on the handheld; emulator tests cannot establish the OEM driver mapping.
5. Update over the previous permanently signed release. Connection URLs/tokens, imported .art, theme, pins and verified pending APK state must survive. Never uninstall to test a same-key upgrade.
