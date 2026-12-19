import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Readable, Writable } from 'node:stream';
import { finished } from 'node:stream/promises';
import { createPocketServer, configFromEnv, isPrivateIp, upstream } from '../server.mjs';
import { describeRelease } from '../pcupdate.mjs';

const tokens = { readToken: 'r'.repeat(48), wakeToken: 'w'.repeat(48) };
const handlers = new Map();
let nextFixture = 0;
// Default: exercise the exact production handler and its real disk writes without sockets.
// Set POCKET_TEST_HTTP=true on an unrestricted machine to run through real HTTP instead.
async function fetch(url, options = {}) {
  if (process.env.POCKET_TEST_HTTP === 'true') return globalThis.fetch(url, options);
  const parsed = new URL(url);
  const handler = handlers.get(parsed.origin);
  assert.ok(handler, 'Known in-process test service');
  const body = options.body === undefined ? Buffer.alloc(0) : Buffer.from(options.body);
  const request = Readable.from(body.length ? [body] : []);
  request.method = options.method || 'GET';
  request.url = parsed.pathname + parsed.search;
  request.headers = Object.fromEntries(new Headers(options.headers || {}).entries());
  if (options.body !== undefined) request.headers['content-length'] = String(body.length);
  const chunks = [];
  const response = new Writable({ write(chunk, _encoding, callback) { chunks.push(Buffer.from(chunk)); callback(); } });
  response.headersSent = false;
  response.writeHead = (status, headers) => { response.statusCode = status; response.headers = headers; response.headersSent = true; return response; };
  const completion = finished(response);
  await handler(request, response);
  await completion;
  const result = Buffer.concat(chunks);
  return { status: response.statusCode, json: async () => JSON.parse(result.toString('utf8')), text: async () => result.toString('utf8'), arrayBuffer: async () => result };
}
async function fixture(t, options = {}) {
  const dataDir = await mkdtemp(join(tmpdir(), 'pockethub-test-'));
  const config = { ...tokens, dataDir, wakeEnabled: true, upsnapUrl: 'http://127.0.0.1:8091', targetId: 'fixedApolloId', upsnapIdentity: 'test-user', upsnapPassword: 'fake-password', ...options.config };
  const calls = [];
  const server = createPocketServer(config, { requestUpstream: async (url, args) => {
    calls.push({ url, args });
    if (options.upstreamError) throw new Error('test failure');
    return url.includes('auth-with-password') ? { token: 'fake-jwt' } : { status: 'pending' };
  }, githubGet: options.githubGet });
  let url;
  if (process.env.POCKET_TEST_HTTP === 'true') {
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    url = `http://127.0.0.1:${server.address().port}`;
  } else {
    url = `http://fixture-${++nextFixture}.test`;
    handlers.set(url, server.listeners('request')[0]);
  }
  t.after(async () => {
    handlers.delete(url);
    if (server.listening) { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)); }
    await rm(dataDir, { recursive: true, force: true });
  });
  return { url, calls, dataDir };
}
const auth = token => ({ Authorization: `Bearer ${token}` });
test('no token reaches wake, and the read token cannot wake', async t => {
  const { url, calls } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST' })).status, 401);
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.readToken) })).status, 401);
  assert.equal(calls.length, 0);
});
test('one authenticated wake targets only the configured PC, with no retry', async t => {
  const { url, calls } = await fixture(t);
  const wake = await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.wakeToken) });
  assert.equal(wake.status, 202);
  assert.equal(calls.length, 2); // one login plus exactly one wake
  assert.equal(calls[0].args.method, 'POST');
  assert.equal(calls[1].url, 'http://127.0.0.1:8091/api/upsnap/wake/fixedApolloId?async=true');
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.wakeToken) })).status, 429);
  assert.equal(calls.length, 2);
});
test('caller cannot choose a target or execute commands', async t => {
  const { url, calls } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/wake?target=other`, { method: 'POST', headers: auth(tokens.wakeToken) })).status, 404);
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.wakeToken), body: JSON.stringify({ command: 'anything', target: 'other' }) })).status, 400);
  assert.equal((await fetch(`${url}/../../etc/passwd`, { headers: auth(tokens.readToken) })).status, 404);
  assert.equal(calls.length, 0);
});
test('with wake off, nothing reaches UpSnap', async t => {
  const { url, calls } = await fixture(t, { config: { wakeEnabled: false } });
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.wakeToken) })).status, 503);
  assert.equal(calls.length, 0);
});
test('upstream failure is reported without exposing secrets or retrying', async t => {
  const { url, calls } = await fixture(t, { upstreamError: true });
  const response = await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.wakeToken) });
  assert.equal(response.status, 500);
  const body = await response.text();
  assert.ok(!body.includes('fake-password'));
  assert.equal(calls.length, 1);
});
test('private IP validation includes Tailscale and rejects public destinations', async () => {
  for (const ip of ['100.96.25.125', '192.168.1.1', '127.0.0.1', 'fd7a:115c:a1e0::1', '::1']) assert.ok(isPrivateIp(ip), ip);
  for (const ip of ['8.8.8.8', '100.63.255.255', '100.128.0.0', '2001:4860:4860::8888', '0.0.0.0']) assert.ok(!isPrivateIp(ip), ip);
  await assert.rejects(() => upstream('http://8.8.8.8:8091'), /LAN\/Tailscale/);
});
test('configuration requires separate high-entropy tokens and private host binding', () => {
  assert.throws(() => configFromEnv({}), /32/);
  assert.throws(() => configFromEnv({ READ_TOKEN: tokens.readToken, POCKET_BIND_IP: '0.0.0.0' }), /private/);
  assert.equal(configFromEnv({ READ_TOKEN: tokens.readToken }).wakeEnabled, false);
});


const session = (extra = {}) => ({ schema: 1, startedAt: '2026-12-10T20:00:00Z', durationSec: 1800, game: 'Hades', resolution: '2400x1080', fps: 120,
  bitrateKbps: 40000, codec: 'HEVC', hdr: false, network: 'HOME', rttAvgMs: 4, rttPeakMs: 19, endToEndAvgMs: 9, decodeAvgMs: 3,
  hostLatencyAvgMs: 2.5, hostLatencyPeakMs: 7.1, framesTotal: 216000, framesReceived: 215900, framesRendered: 215880,
  framesLostNetwork: 100, networkLossEvents: 4, framesDroppedDecoder: 20, endCode: 0, device: 'Pocket Max', ...extra });
const postStats = (url, body, token = tokens.readToken) => fetch(`${url}/v1/stream-stats`, { method: 'POST', headers: { ...auth(token), 'Content-Type': 'application/json' }, body: JSON.stringify(body) });

test('stream stats: the handheld appends sessions with the read token and reads them back', async t => {
  const { url } = await fixture(t);
  assert.equal((await postStats(url, { sessions: [session()] }, 'x'.repeat(48))).status, 401);
  const stored = await postStats(url, { sessions: [session(), session({ game: 'Desktop', network: 'REMOTE', extra: 'dropped' })] });
  assert.equal(stored.status, 201);
  assert.deepEqual(await stored.json(), { stored: 2 });
  const read = await fetch(`${url}/v1/stream-stats?limit=1`, { headers: auth(tokens.readToken) });
  assert.equal(read.status, 200);
  const { sessions } = await read.json();
  assert.equal(sessions.length, 1);
  assert.equal(sessions[0].game, 'Desktop');
  assert.equal(sessions[0].extra, undefined);
  assert.ok(sessions[0].receivedAt);
});

test('stream stats: malformed sessions are refused whole', async t => {
  const { url } = await fixture(t);
  assert.equal((await postStats(url, { sessions: [] })).status, 400);
  assert.equal((await postStats(url, { sessions: [session(), session({ fps: '120' })] })).status, 400);
  assert.equal((await postStats(url, { sessions: [session({ game: 'bad\nname' })] })).status, 400);
  const read = await fetch(`${url}/v1/stream-stats`, { headers: auth(tokens.readToken) });
  assert.deepEqual(await read.json(), { sessions: [] });
});

// ---------- PocketHub PC updates ----------

const exeBytes = Buffer.from('MZ fake PocketHub PC executable');
const sha = 'a'.repeat(64);
const release = { tag_name: 'pc-v0.1.9', body: 'Fixes', assets: [{ id: 11, name: 'PocketHubPc.exe', size: exeBytes.length }, { id: 12, name: 'release.json', size: 100 }] };
const manifest = { schemaVersion: 1, product: 'pockethub-pc', version: '0.1.9', size: exeBytes.length, sha256: sha };
function fakeGitHub(calls, overrides = {}) {
  return async (url, options) => {
    calls.push({ url, options });
    if (url.endsWith('/releases/latest')) return new Response(JSON.stringify(overrides.release ?? release));
    if (url.endsWith('/releases/assets/12')) return new Response(JSON.stringify(overrides.manifest ?? manifest));
    if (url.endsWith('/releases/assets/11')) return new Response(exeBytes, { headers: { 'content-length': String(exeBytes.length) } });
    throw new Error(`unexpected ${url}`);
  };
}
const updateConfig = { pcUpdateRepo: 'Imigkos/pockethub-pc', pcUpdateGithubToken: 'github_pat_test' };

test('pc update: needs the read token', async t => {
  const { url } = await fixture(t, { config: updateConfig, githubGet: fakeGitHub([]) });
  assert.equal((await fetch(`${url}/v1/pc-update/latest`)).status, 401);
  assert.equal((await fetch(`${url}/v1/pc-update/latest`, { headers: auth(tokens.wakeToken) })).status, 401);
});

test('pc update: works without a GitHub token for the public repository', async t => {
  const calls = [];
  const { url } = await fixture(t, { githubGet: fakeGitHub(calls) });
  const response = await fetch(`${url}/v1/pc-update/latest`, { headers: auth(tokens.readToken) });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).version, '0.1.9');
  assert.ok(calls.every(c => c.options.token === ''));
});

test('pc update: latest describes the release, and the GitHub token stays on hserver', async t => {
  const calls = [];
  const { url } = await fixture(t, { config: updateConfig, githubGet: fakeGitHub(calls) });
  const response = await fetch(`${url}/v1/pc-update/latest`, { headers: auth(tokens.readToken) });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.deepEqual(body, { version: '0.1.9', tag: 'pc-v0.1.9', notes: 'Fixes', size: exeBytes.length, sha256: sha });
  assert.ok(!JSON.stringify(body).includes('github_pat'));
  assert.ok(calls.every(c => c.url.startsWith('https://api.github.com/repos/Imigkos/pockethub-pc/')));
  assert.ok(calls.every(c => c.options.token === 'github_pat_test'));
  // Cached: a second check doesn't call GitHub again.
  await fetch(`${url}/v1/pc-update/latest`, { headers: auth(tokens.readToken) });
  assert.equal(calls.length, 2);
});

test('pc update: download passes the exact file through', async t => {
  const { url } = await fixture(t, { config: updateConfig, githubGet: fakeGitHub([]) });
  const response = await fetch(`${url}/v1/pc-update/download`, { headers: auth(tokens.readToken) });
  assert.equal(response.status, 200);
  assert.deepEqual(Buffer.from(await response.arrayBuffer()), exeBytes);
});

test('pc update: a manifest that does not match the release is refused', async t => {
  const { url } = await fixture(t, { config: updateConfig, githubGet: fakeGitHub([], { manifest: { ...manifest, size: 5 } }) });
  assert.equal((await fetch(`${url}/v1/pc-update/latest`, { headers: auth(tokens.readToken) })).status, 502);
});

test('pc update: release rules', () => {
  assert.equal(describeRelease(release, manifest).assetId, 11);
  assert.throws(() => describeRelease({ ...release, assets: [] }, manifest), /no PocketHubPc.exe/);
  assert.throws(() => describeRelease(release, { ...manifest, product: 'other' }), /not a PocketHub PC/);
  assert.throws(() => describeRelease(release, { ...manifest, sha256: 'xyz' }), /sha256/);
  assert.throws(() => describeRelease(release, { ...manifest, version: '1.0' }), /version/);
});

test('pc update: configuration accepts only owner/name repositories', () => {
  const base = { READ_TOKEN: 'r'.repeat(48) };
  assert.equal(configFromEnv(base).pcUpdateRepo, 'Imigkos/pockethub-pc');
  assert.equal(configFromEnv({ ...base, PC_UPDATE_GITHUB_TOKEN: 'x' }).pcUpdateGithubToken, 'x');
  assert.throws(() => configFromEnv({ ...base, PC_UPDATE_REPO: 'https://evil.example/x' }), /owner\/name/);
});

test('themes: listed and served with the read token only, from fixed file names', async t => {
  const { url, dataDir } = await fixture(t);
  const { mkdir, writeFile } = await import('node:fs/promises');
  const folder = join(dataDir, 'themes', 'NIGHT_CITY');
  await mkdir(folder, { recursive: true });
  await writeFile(join(folder, 'theme.json'), JSON.stringify({ name: 'Night City', tagline: 'Neon rain', version: 2, order: 5 }));
  await writeFile(join(folder, 'preview.jpg'), Buffer.from('small'));
  await writeFile(join(folder, 'backdrop.jpg'), Buffer.from('a bigger picture'));
  await mkdir(join(dataDir, 'themes', 'BROKEN'), { recursive: true }); // no files: left out
  assert.equal((await fetch(`${url}/v1/themes`)).status, 401);
  const list = await fetch(`${url}/v1/themes`, { headers: auth(tokens.readToken) });
  assert.equal(list.status, 200);
  const { themes } = await list.json();
  assert.deepEqual(themes.map(theme => [theme.id, theme.name, theme.version, theme.backdropBytes]), [['NIGHT_CITY', 'Night City', 2, 16]]);
  const image = await fetch(`${url}/v1/themes/NIGHT_CITY/backdrop.jpg`, { headers: auth(tokens.readToken) });
  assert.equal(image.status, 200);
  assert.equal(Buffer.from(await image.arrayBuffer()).toString(), 'a bigger picture');
  for (const path of ['NIGHT_CITY/theme.json', '..%2F..%2F.env/preview.jpg', 'night_city/preview.jpg', 'NIGHT_CITY/../../.env'])
    assert.equal((await fetch(`${url}/v1/themes/${path}`, { headers: auth(tokens.readToken) })).status, 404, path);
  assert.equal((await fetch(`${url}/v1/themes`, { method: 'POST', headers: auth(tokens.readToken), body: '{}' })).status, 405);
});

test('speedtest needs the read token and sends exactly the asked size', async t => {
  const { url } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/speedtest?mb=1`)).status, 401);
  assert.equal((await fetch(`${url}/v1/speedtest?mb=99`, { headers: auth(tokens.readToken) })).status, 400);
  const ok = await fetch(`${url}/v1/speedtest?mb=2`, { headers: auth(tokens.readToken) });
  assert.equal(ok.status, 200);
  assert.equal((await ok.arrayBuffer()).byteLength, 2 * 1048576);
});
