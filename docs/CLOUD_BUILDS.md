# GitHub cloud builds

Repository: https://github.com/Imigkos/pockethub (private).

Permanent signing was verified in cloud run 47909149906 on 2026-12-07. The first signed installation is version 0.1.5 (code 501), with artifact PocketHub-installable. The temporary preview must be uninstalled once before this first signed installation. Later builds using the same secrets update it normally.

Source changes pushed to main automatically run the Android checks and APK workflow. It can also be started in Actions with Run workflow. Java, Android SDK packages, Gradle tests/lint/build and both private-service test modes run on a hosted machine, not your PC or hserver.

Download the APK artifact from a successful run. `PocketHub-preview` uses a temporary CI debug key and is for disposable testing only. `PocketHub-installable` uses the permanent private key configured below. Test-report artifacts contain no APK or signing key.

## One-time permanent signing setup

GitHub's connected API can upload project files but cannot set Actions secrets. Enter these two repository secrets using GitHub Settings → Secrets and variables → Actions → New repository secret:

| Secret name | Local file whose entire contents are the value |
| --- | --- |
| `POCKET_KEYSTORE_BASE64` | `.tools/signing/POCKET_KEYSTORE_BASE64.txt` |
| `POCKET_KEYSTORE_PASSWORD` | `.tools/signing/POCKET_KEYSTORE_PASSWORD.txt` |

These files are private, ignored by source uploads, and must never be committed. A password-protected RSA-3072 PKCS#12 signing key was generated locally at `.tools/signing/pocket-hub.p12`. Keep an independent private backup of the key and password. Its public certificate SHA-256 is `106CD5380DF50D30F0860F0BDF92698443C830D5C8CECF7CAF353C5A9261A463`.

After saving both secrets, run the workflow again. It restores the private key only into the runner's temporary directory, detects its alias, signs the debug APK, and removes that temporary file at cleanup. It does not publish keys/passwords as build artifacts. Fork/PR builds never restore the signing key.

Version codes are derived from workflow run number and attempt, increasing across new runs. Download the first permanently signed APK for your everyday installation. If a temporary preview APK was installed, uninstall that preview before the first permanently signed installation; preview app data is lost during this one-time transition. Subsequent installs signed with the permanent key preserve app data normally.

## In-app distribution

Cloud builds produce the APK; they do not automatically reach the private hserver update service. After that service has been approved/deployed, download the APK and use `scripts/Publish-Update.ps1` with the exact version code/name shown in the build. Private Tailscale publishing from Actions would require additional network credentials and is not configured in v0.1.

The phone can then check, download and install through Pocket Hub. Android still requires confirmation; no Android Studio installation is needed for this workflow.
