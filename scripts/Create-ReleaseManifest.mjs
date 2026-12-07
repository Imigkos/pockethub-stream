import { readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { SIGNING_CERT } from '../bridge/auto-publisher.mjs';

const apkPath = 'app/build/outputs/apk/debug/app-debug.apk';
const apk = await readFile(apkPath);
const versionCode = Number(process.env.GITHUB_RUN_NUMBER) * 100 + Number(process.env.GITHUB_RUN_ATTEMPT);
const versionName = `0.2.${process.env.GITHUB_RUN_NUMBER}`;
const permanentlySigned = process.env.HAS_SIGNING_KEY === 'true' && process.env.GITHUB_EVENT_NAME !== 'pull_request';
if (permanentlySigned && process.env.APK_SIGNING_CERT !== SIGNING_CERT) throw Error('Refusing to describe an APK with a different signing key');
const changelog = (await readFile('release-notes.md', 'utf8')).trim();
if (Buffer.byteLength(changelog) > 4000) throw Error('Release notes exceed 4000 bytes');
const manifest = { schemaVersion: 1, packageId: 'com.pockethub.launcher', versionCode, versionName, size: apk.length,
  sha256: createHash('sha256').update(apk).digest('hex'), signingCertSha256: process.env.APK_SIGNING_CERT,
  permanentlySigned, repository: process.env.GITHUB_REPOSITORY, branch: process.env.GITHUB_REF_NAME,
  commit: process.env.GITHUB_SHA, runId: process.env.GITHUB_RUN_ID, changelog };
await writeFile('app/build/outputs/apk/debug/release.json', JSON.stringify(manifest), { mode: 0o600 });
console.log(`Release manifest ready: ${versionName} (${versionCode}), permanent signing: ${permanentlySigned}`);
