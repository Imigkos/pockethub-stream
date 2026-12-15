// PocketHub PC updates: hserver reads the newest release of the PocketHub PC repository from GitHub and passes it
// through to the PC, which checks the SHA-256 before installing. The repository is public, so no token is needed;
// PC_UPDATE_GITHUB_TOKEN (read-only) is only for a private repository or a higher rate limit. Only the configured
// repository is ever read, and GitHub is the only outside host this reaches.
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';

export const EXE_ASSET = 'PocketHubPc.exe';
export const MANIFEST_ASSET = 'release.json';
export const MAX_EXE_BYTES = 256 * 1024 * 1024;
const MAX_MANIFEST_BYTES = 16 * 1024;
const CACHE_MS = 10 * 60 * 1000;
const API = 'https://api.github.com';
// The API answers asset downloads with a redirect to one of these, carrying a short-lived signed URL.
const DOWNLOAD_HOSTS = new Set(['objects.githubusercontent.com', 'release-assets.githubusercontent.com', 'github-releases.githubusercontent.com']);
const failure = (status, message) => Object.assign(new Error(message), { status });

export function pcUpdateConfig(env = process.env) {
  const repo = env.PC_UPDATE_REPO || 'Imigkos/pockethub-pc';
  if (!/^[A-Za-z0-9_.-]{1,100}\/[A-Za-z0-9_.-]{1,100}$/.test(repo)) throw new Error('PC_UPDATE_REPO must be owner/name');
  return { pcUpdateRepo: repo, pcUpdateGithubToken: env.PC_UPDATE_GITHUB_TOKEN || '' };
}

/**
 * GET from GitHub, following at most three redirects by hand. The token goes only to api.github.com; redirects may
 * only lead to GitHub's own download hosts.
 */
export async function githubGet(url, { token, accept, timeoutMs }) {
  let current = url;
  for (let hop = 0; hop < 4; hop++) {
    const host = new URL(current).hostname;
    const isApi = current.startsWith(`${API}/`);
    if (!isApi && !DOWNLOAD_HOSTS.has(host)) throw failure(502, 'GitHub redirected somewhere unexpected');
    const response = await fetch(current, {
      redirect: 'manual',
      signal: AbortSignal.timeout(timeoutMs),
      headers: isApi
        ? { ...(token ? { Authorization: `Bearer ${token}` } : {}), Accept: accept, 'User-Agent': 'pockethub-bridge', 'X-GitHub-Api-Version': '2022-11-28' }
        : { Accept: accept, 'User-Agent': 'pockethub-bridge' },
    });
    if (response.status >= 300 && response.status < 400) {
      const location = response.headers.get('location');
      await response.body?.cancel();
      if (!location) throw failure(502, 'GitHub redirect without a location');
      current = new URL(location, current).toString();
      continue;
    }
    if (!response.ok) {
      await response.body?.cancel();
      throw failure(502, response.status === 404 || response.status === 401
        ? 'GitHub has no PocketHub PC release yet (or check PC_UPDATE_REPO, and PC_UPDATE_GITHUB_TOKEN for a private repository)'
        : response.status === 403 || response.status === 429
          ? 'GitHub rate limit reached; try again later, or set PC_UPDATE_GITHUB_TOKEN'
          : `GitHub returned HTTP ${response.status}`);
    }
    return response;
  }
  throw failure(502, 'Too many GitHub redirects');
}

async function readLimited(response, limit) {
  const chunks = [];
  let total = 0;
  for await (const chunk of response.body) {
    total += chunk.length;
    if (total > limit) throw failure(502, 'GitHub answer too large');
    chunks.push(Buffer.from(chunk));
  }
  return Buffer.concat(chunks);
}

/** Checks a release and its manifest; returns what the PC needs, or throws. Pure, so each rule is tested. */
export function describeRelease(release, manifest) {
  const assets = Array.isArray(release?.assets) ? release.assets : [];
  const exe = assets.find(a => a?.name === EXE_ASSET);
  if (!exe || !Number.isSafeInteger(exe.id) || !Number.isSafeInteger(exe.size)) throw failure(502, `The latest release has no ${EXE_ASSET}`);
  if (manifest?.schemaVersion !== 1 || manifest.product !== 'pockethub-pc') throw failure(502, 'release.json is not a PocketHub PC manifest');
  const { version, size, sha256 } = manifest;
  if (typeof version !== 'string' || !/^\d+\.\d+\.\d+$/.test(version)) throw failure(502, 'release.json has an invalid version');
  if (typeof sha256 !== 'string' || !/^[a-f0-9]{64}$/.test(sha256)) throw failure(502, 'release.json has an invalid sha256');
  if (!Number.isSafeInteger(size) || size < 1 || size > MAX_EXE_BYTES || size !== exe.size) throw failure(502, 'release.json size does not match the release file');
  const notes = typeof release.body === 'string' ? release.body.replace(/[\u0000-\u0008\u000b-\u001f\u007f]/g, '').slice(0, 4000) : '';
  return { version, tag: String(release.tag_name ?? '').slice(0, 80), notes, size, sha256, assetId: exe.id };
}

export function pcUpdateRoutes(config, { bearerMatches, send, get = githubGet }) {
  let cached = null;
  const requireRead = request => { if (!bearerMatches(request, config.readToken)) throw failure(401, 'Read token required'); };
  const repoApi = `${API}/repos/${config.pcUpdateRepo}`;
  const token = () => config.pcUpdateGithubToken;

  async function latest() {
    if (cached && Date.now() - cached.at < CACHE_MS) return cached.value;
    const release = await (await get(`${repoApi}/releases/latest`, { token: token(), accept: 'application/vnd.github+json', timeoutMs: 15_000 })).json();
    const manifestAsset = (release.assets || []).find(a => a?.name === MANIFEST_ASSET);
    if (!manifestAsset || !Number.isSafeInteger(manifestAsset.id)) throw failure(502, `The latest release has no ${MANIFEST_ASSET}`);
    const manifestResponse = await get(`${repoApi}/releases/assets/${manifestAsset.id}`, { token: token(), accept: 'application/octet-stream', timeoutMs: 15_000 });
    let manifest;
    try { manifest = JSON.parse((await readLimited(manifestResponse, MAX_MANIFEST_BYTES)).toString('utf8')); }
    catch (error) { throw error.status ? error : failure(502, 'release.json is not valid JSON'); }
    const value = describeRelease(release, manifest);
    cached = { at: Date.now(), value };
    return value;
  }

  /** Returns true when the request was handled. */
  return async function handle(request, response, route) {
    const path = new URL(route, 'http://local').pathname;
    if (path !== '/v1/pc-update/latest' && path !== '/v1/pc-update/download') return false;
    requireRead(request);
    if (request.method !== 'GET') throw failure(405, 'Use GET');
    const release = await latest();
    if (path === '/v1/pc-update/latest') {
      const { assetId: _ignored, ...answer } = release;
      send(response, 200, answer);
      return true;
    }

    const file = await get(`${repoApi}/releases/assets/${release.assetId}`, { token: token(), accept: 'application/octet-stream', timeoutMs: 10 * 60_000 });
    const declared = Number(file.headers.get('content-length'));
    if (Number.isFinite(declared) && declared > 0 && declared !== release.size) {
      await file.body?.cancel();
      cached = null;
      throw failure(502, 'The release file changed; try again');
    }
    response.writeHead(200, {
      'Content-Type': 'application/octet-stream',
      'Content-Length': release.size,
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'X-PocketHub-Version': release.version,
      'X-PocketHub-Sha256': release.sha256,
    });
    let sent = 0;
    const counted = Readable.fromWeb(file.body).map(chunk => {
      sent += chunk.length;
      if (sent > release.size) throw new Error('Release file is larger than announced');
      return chunk;
    });
    await pipeline(counted, response);
    return true;
  };
}
