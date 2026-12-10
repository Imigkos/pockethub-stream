import { readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { join } from 'node:path';
// PocketHub Stream's own permanent key, separate from PocketHub's (bridge/auto-publisher.mjs).
const SIGNING_CERT = 'a481f532804fb6815d38f4215a592f5f8642f924ae208fe61d12faeb6d1b42ae';

const apkPath = 'app/build/outputs/apk/debug/app-debug.apk';
const apk = await readFile(apkPath);
const versionCode = Number(process.env.GITHUB_RUN_NUMBER) * 100 + Number(process.env.GITHUB_RUN_ATTEMPT);
const series = process.env.RELEASE_SERIES;
if (!/^\d+\.\d+$/.test(series ?? '')) throw Error('A major.minor release series is required');
const versionName = `${series}.${process.env.GITHUB_RUN_NUMBER}`;
// Verify the produced package rather than trusting two matching build strings.
const badging = execFileSync(join(process.env.ANDROID_HOME, 'build-tools', '34.0.0', 'aapt'), ['dump', 'badging', apkPath], { encoding: 'utf8' });
const identity = badging.match(/^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'/m);
if (!identity || identity[1] !== (process.env.PACKAGE_ID || 'com.pockethub.stream') || identity[2] !== String(versionCode) || identity[3] !== versionName)
  throw Error('APK package/version differs from the release manifest');
const permanentlySigned = process.env.HAS_SIGNING_KEY === 'true' && process.env.GITHUB_EVENT_NAME !== 'pull_request';
if (permanentlySigned && process.env.APK_SIGNING_CERT !== SIGNING_CERT) throw Error('Refusing to describe an APK with a different signing key');
const changelog = (await readFile('release-notes.md', 'utf8')).trim();
if (Buffer.byteLength(changelog) > 4000) throw Error('Release notes exceed 4000 bytes');
const manifest = { schemaVersion: 1, packageId: (process.env.PACKAGE_ID || 'com.pockethub.stream'), versionCode, versionName, size: apk.length,
  sha256: createHash('sha256').update(apk).digest('hex'), signingCertSha256: process.env.APK_SIGNING_CERT,
  permanentlySigned, repository: process.env.GITHUB_REPOSITORY, branch: process.env.GITHUB_REF_NAME,
  commit: process.env.GITHUB_SHA, runId: process.env.GITHUB_RUN_ID, changelog };
await writeFile('app/build/outputs/apk/debug/release.json', JSON.stringify(manifest), { mode: 0o600 });
console.log(`Release manifest ready: ${versionName} (${versionCode}), permanent signing: ${permanentlySigned}`);
