import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { extractReleaseArchive, MAX_ARCHIVE } from './artifact.mjs';

export const SIGNING_CERT = '106cd5380df50d30f0860f0bdf92698443c830d5c8cecf7caf353c5a9261a463';
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
const jsonLimit = 1024 * 1024;

export function autoConfigFromEnv(env = process.env) {
  const enabled = env.AUTO_PUBLISH_ENABLED === 'true';
  const repo = env.GITHUB_REPOSITORY || 'Imigkos/pockethub';
  const branch = env.GITHUB_BRANCH || 'main';
  const token = env.GITHUB_READ_TOKEN || '';
  const interval = Number(env.AUTO_PUBLISH_INTERVAL || 120);
  if (enabled && (!/^[\w.-]+\/[\w.-]+$/.test(repo) || !/^[\w./-]{1,100}$/.test(branch) || token.length < 20 || /\s/.test(token))) throw Error('Configure a repository-only GitHub Actions read token and valid source branch');
  if (!Number.isInteger(interval) || interval < 60 || interval > 3600) throw Error('AUTO_PUBLISH_INTERVAL must be 60-3600 seconds');
  return { enabled, repo, branch, token, intervalMs: interval * 1000 };
}

async function boundedBody(response, limit) {
  if (Number(response.headers.get('content-length')) > limit) throw Error('GitHub response exceeds the allowed size');
  const chunks = []; let size = 0;
  for await (const chunk of response.body) {
    size += chunk.length;
    if (size > limit) { await response.body.cancel?.().catch(() => {}); throw Error('GitHub response exceeds the allowed size'); }
    chunks.push(Buffer.from(chunk));
  }
  return Buffer.concat(chunks);
}

export function validateRelease(manifest, apk, run, source) {
  const expectedCode = run.run_number * 100 + run.run_attempt;
  if (manifest.schemaVersion !== 1 || manifest.packageId !== 'com.pockethub.launcher' || manifest.permanentlySigned !== true || manifest.signingCertSha256 !== SIGNING_CERT) throw Error('Release is not verified with the permanent PocketHub key');
  if (manifest.repository !== source.repo || manifest.branch !== source.branch || manifest.commit !== run.head_sha || String(manifest.runId) !== String(run.id)) throw Error('Release source does not match the successful build');
  if (!Number.isSafeInteger(expectedCode) || expectedCode < 1 || expectedCode > 2100000000 || manifest.versionCode !== expectedCode || !/^[\w.+-]{1,64}$/.test(manifest.versionName)) throw Error('Release version does not match the build');
  if (manifest.size !== apk.length || manifest.sha256 !== hash(apk) || !apk.subarray(0, 4).equals(Buffer.from([0x50, 0x4b, 3, 4]))) throw Error('APK does not match its release manifest');
  if (typeof manifest.changelog !== 'string' || Buffer.byteLength(manifest.changelog) > 4000) throw Error('Invalid release notes');
  return manifest;
}

export class AutoPublisher {
  constructor(source, { dataDir, publish, fetchImpl = fetch, readCurrent } = {}) {
    this.source = source; this.publish = publish; this.fetch = fetchImpl;
    this.readCurrent = readCurrent || (async () => {
      try { return JSON.parse(await readFile(join(dataDir, 'latest.json'), 'utf8')); }
      catch (error) { if (error.code === 'ENOENT') return null; throw error; }
    });
    this.state = { enabled: source.enabled, lastChecked: null, version: null, error: null };
    this.running = false; this.controller = new AbortController();
  }
  status() { return { ...this.state }; }
  start() {
    if (!this.source.enabled || this.timer) return;
    this.timer = setInterval(() => { void this.poll(); }, this.source.intervalMs);
    this.timer.unref(); void this.poll();
  }
  stop() { clearInterval(this.timer); this.timer = null; this.controller.abort(); }
  async request(path, binary = false) {
    const api = new URL(`https://api.github.com/repos/${this.source.repo}/${path}`);
    const options = { redirect: 'manual', signal: AbortSignal.any([this.controller.signal, AbortSignal.timeout(60_000)]),
      headers: { Accept: 'application/vnd.github+json', Authorization: `Bearer ${this.source.token}`, 'X-GitHub-Api-Version': '2022-11-28', 'User-Agent': 'PocketHub-hserver-updater' } };
    let response = await this.fetch(api, options);
    if (!binary) {
      if (!response.ok) throw Error(`GitHub returned ${response.status}. Check the token's Actions read permission and expiry.`);
      return JSON.parse((await boundedBody(response, jsonLimit)).toString('utf8'));
    }
    for (let redirect = 0; [301, 302, 303, 307, 308].includes(response.status); redirect++) {
      if (redirect >= 3) throw Error('Too many artifact redirects');
      const target = new URL(response.headers.get('location') || '');
      if (target.protocol !== 'https:' || target.username || target.password ||
          !['.blob.core.windows.net', '.githubusercontent.com'].some(suffix => target.hostname.endsWith(suffix))) throw Error('Unexpected artifact download host');
      // GitHub credentials must never be forwarded to signed artifact storage URLs.
      response = await this.fetch(target, { redirect: 'manual', signal: options.signal });
    }
    if (!response.ok) throw Error(`Artifact download returned ${response.status}`);
    return boundedBody(response, MAX_ARCHIVE);
  }
  async poll() {
    if (!this.source.enabled || this.running || this.controller.signal.aborted) return;
    this.running = true;
    try {
      // GitHub's status=success filter can lag finished runs by many minutes, so filter here instead.
      const feed = await this.request(`actions/workflows/android.yml/runs?branch=${encodeURIComponent(this.source.branch)}&event=push&per_page=10`);
      const runs = (feed.workflow_runs || []).filter(run => run.event === 'push' && run.status === 'completed' && run.conclusion === 'success' && run.head_branch === this.source.branch &&
          run.repository?.full_name === this.source.repo && run.head_repository?.full_name === this.source.repo && run.path?.split('@')[0] === '.github/workflows/android.yml')
        .sort((a, b) => b.run_number - a.run_number || b.run_attempt - a.run_attempt);
      const current = await this.readCurrent();
      if (current) this.state.version = current.versionName;
      for (const run of runs) {
        if (!Number.isSafeInteger(run.id) || !/^[a-f0-9]{40}$/.test(run.head_sha)) continue;
        if (current && run.run_number * 100 + run.run_attempt <= current.versionCode) { this.state.error = null; break; }
        // Current builds run the controller gate as jobs inside this same run. Older builds used a separate workflow.
        const jobs = await this.request(`actions/runs/${run.id}/attempts/${run.run_attempt}/jobs?per_page=100`);
        const gates = (jobs.jobs || []).filter(job => job.run_id === run.id && typeof job.name === 'string' && job.name.startsWith('Console UI gate'));
        if (gates.length) {
          if (!gates.every(job => job.status === 'completed' && job.conclusion === 'success')) {
            this.state.error = 'Controller checks did not pass. The published APK was kept.'; break;
          }
        } else {
        const checks = await this.request(`actions/runs?head_sha=${run.head_sha}&event=push&per_page=100`);
        const consoleCheck = (checks.workflow_runs || []).filter(check => check.head_sha === run.head_sha && check.head_branch === this.source.branch &&
            check.event === 'push' && check.repository?.full_name === this.source.repo && check.head_repository?.full_name === this.source.repo &&
            check.path?.split('@')[0] === '.github/workflows/console-ui.yml')
          .sort((a, b) => b.run_number - a.run_number || b.run_attempt - a.run_attempt)[0];
        if (!consoleCheck || consoleCheck.status !== 'completed') {
          this.state.error = 'Waiting for controller checks before publishing this build.'; break;
        }
        if (consoleCheck.conclusion !== 'success') {
          this.state.error = 'Controller checks did not pass. The published APK was kept.'; break;
        }
        }
        const artifacts = await this.request(`actions/runs/${run.id}/artifacts?name=PocketHub-installable&per_page=20`);
        const artifact = artifacts.artifacts?.find(item => item.name === 'PocketHub-installable' && item.expired === false);
        if (!artifact) continue;
        if (!Number.isSafeInteger(artifact.id) || artifact.size_in_bytes > MAX_ARCHIVE || !/^sha256:[a-f0-9]{64}$/.test(artifact.digest)) throw Error('Invalid artifact metadata');
        const bytes = await this.request(`actions/artifacts/${artifact.id}/zip`, true);
        if (`sha256:${hash(bytes)}` !== artifact.digest) throw Error('GitHub artifact checksum mismatch');
        const { apk, manifest } = extractReleaseArchive(bytes);
        validateRelease(manifest, apk, run, this.source);
        await this.publish(manifest, apk);
        this.state.version = manifest.versionName; this.state.error = null;
        break;
      }
      this.state.lastChecked = new Date().toISOString();
    } catch (error) {
      // Only fixed messages from our validation/HTTP checks are exposed; never URLs or headers.
      this.state.error = /^(GitHub returned|Artifact download returned|Invalid artifact|GitHub artifact|Release |APK does not|Invalid release|Artifact does not|Unexpected artifact|Too many artifact|Unsupported artifact|Invalid ZIP|Invalid compressed|Invalid local|Artifact entry|Unsupported or duplicate)/.test(error.message || '')
        ? error.message : 'Automatic publishing could not finish. Check GitHub access and the updater logs.';
      this.state.lastChecked = new Date().toISOString();
    } finally { this.running = false; }
  }
}
