import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createHash } from 'node:crypto';
import { Readable, Writable } from 'node:stream';
import { finished } from 'node:stream/promises';
import { createPocketServer, configFromEnv, isPrivateIp, upstream } from '../server.mjs';

const tokens = { readToken: 'r'.repeat(48), publishToken: 'p'.repeat(48), wakeToken: 'w'.repeat(48), libraryToken: 'l'.repeat(48) };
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
  } });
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
  return { url, calls };
}
const auth = token => ({ Authorization: `Bearer ${token}` });
const apk = Buffer.concat([Buffer.from([0x50, 0x4b, 0x03, 0x04]), Buffer.from('synthetic ZIP payload, NOT a valid Android APK')]);
const publish = (url, code, body = apk) => fetch(`${url}/v1/apk`, { method: 'PUT', headers: { ...auth(tokens.publishToken), 'X-Version-Code': String(code), 'X-Version-Name': `0.1.${code}`, 'Content-Type': 'application/vnd.android.package-archive' }, body });

test('update reader cannot publish, wake, or read with no token', async t => {
  const { url, calls } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/update`)).status, 401);
  assert.equal((await fetch(`${url}/v1/apk/latest.apk`)).status, 401);
  assert.equal((await fetch(`${url}/v1/apk`, { method: 'PUT', headers: auth(tokens.readToken), body: apk })).status, 401);
  assert.equal((await fetch(`${url}/v1/wake`, { method: 'POST', headers: auth(tokens.readToken) })).status, 401);
  assert.equal(calls.length, 0);
});

test('publication status is read-authenticated and release notes survive publication', async t => {
  const { url } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/publishing`)).status, 401);
  assert.equal((await fetch(`${url}/v1/publishing`, { headers: auth(tokens.readToken) })).status, 200);
  const changelog = 'Console home\nController settings';
  const headers = { ...auth(tokens.publishToken), 'X-Version-Code': '1501', 'X-Version-Name': '0.2.15',
    'X-Release-Notes-Base64': Buffer.from(changelog).toString('base64'), 'X-Source-Commit': 'a'.repeat(40) };
  assert.equal((await fetch(`${url}/v1/apk`, { method: 'PUT', headers, body: apk })).status, 201);
  const release = await (await fetch(`${url}/v1/update`, { headers: auth(tokens.readToken) })).json();
  assert.equal(release.changelog, changelog); assert.equal(release.sourceCommit, 'a'.repeat(40));
  assert.equal((await fetch(`${url}/v1/apk`, { method: 'PUT', headers: { ...headers, 'X-Release-Notes-Base64': '!bad!' }, body: apk })).status, 400);
});
test('publishes atomically, advertises a SHA-256, and downloads the same bytes', async t => {
  const { url } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/update`, { headers: auth(tokens.readToken) })).status, 404);
  const publication = await publish(url, 2);
  assert.equal(publication.status, 201);
  const release = await publication.json();
  assert.equal(release.packageId, 'com.pockethub.launcher');
  assert.equal(release.sha256, createHash('sha256').update(apk).digest('hex'));
  const feed = await (await fetch(`${url}/v1/update`, { headers: auth(tokens.readToken) })).json();
  assert.deepEqual(feed, release);
  const download = await fetch(`${url}/v1/apk/latest.apk`, { headers: { ...auth(tokens.readToken), 'If-Match': `"${release.sha256}"` } });
  assert.equal(download.status, 200);
  assert.deepEqual(Buffer.from(await download.arrayBuffer()), apk);
  assert.equal((await fetch(`${url}/v1/apk/latest.apk`, { headers: { ...auth(tokens.readToken), 'If-Match': '"old"' } })).status, 412);
});
test('rejects duplicate/lower versions and retains the current release', async t => {
  const { url } = await fixture(t);
  assert.equal((await publish(url, 5)).status, 201);
  assert.equal((await publish(url, 5)).status, 409);
  assert.equal((await publish(url, 4)).status, 409);
  assert.equal((await publish(url, 6)).status, 201);
  const feed = await (await fetch(`${url}/v1/update`, { headers: auth(tokens.readToken) })).json();
  assert.equal(feed.versionCode, 6);
});
test('rejects invalid files and version metadata', async t => {
  const { url } = await fixture(t);
  assert.equal((await publish(url, 1, Buffer.from('bad file'))).status, 400);
  assert.equal((await publish(url, 0)).status, 400);
  assert.equal((await publish(url, 1.5)).status, 400);
  assert.equal((await publish(url, 2147483647)).status, 400);
  assert.equal((await fetch(`${url}/v1/update`, { headers: auth(tokens.readToken) })).status, 404);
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
test('updates-only configuration never reaches UpSnap', async t => {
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
  assert.throws(() => configFromEnv({ READ_TOKEN: tokens.readToken, PUBLISH_TOKEN: tokens.readToken }), /different/);
  assert.throws(() => configFromEnv({ READ_TOKEN: tokens.readToken, PUBLISH_TOKEN: tokens.publishToken, POCKET_BIND_IP: '0.0.0.0' }), /private/);
  assert.equal(configFromEnv({ READ_TOKEN: tokens.readToken, PUBLISH_TOKEN: tokens.publishToken }).wakeEnabled, false);
});

const png = Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.from('synthetic cover')]);
const jpeg = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.from('synthetic background')]);
const sha = bytes => createHash('sha256').update(bytes).digest('hex');
const gameId = '0f8fad5b-d9cb-469f-a165-70867728950e';
const libraryGame = (extra = {}) => ({ id: gameId, name: 'Hades', apolloUuid: '0F8FAD5B-D9CB-469F-A165-70867728950E', cover: sha(png),
  background: sha(jpeg), platform: 'PC (Windows)', source: 'Steam', lastPlayed: '2026-12-01T20:00:00Z', playtimeMinutes: 640, favorite: true, installed: true, ...extra });
const putLibrary = (url, body, token = tokens.libraryToken) => fetch(`${url}/v1/library`, { method: 'PUT', headers: { ...auth(token), 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
const putImage = (url, bytes, name = sha(bytes), token = tokens.libraryToken) => fetch(`${url}/v1/library/images/${name}`, { method: 'PUT', headers: auth(token), body: bytes });

test('library sync: PC uploads artwork then the list, handheld reads both with the read token', async t => {
  const { url } = await fixture(t);
  assert.equal((await fetch(`${url}/v1/library`, { headers: auth(tokens.readToken) })).status, 404);
  const missing = await fetch(`${url}/v1/library/missing`, { method: 'POST', headers: auth(tokens.libraryToken), body: JSON.stringify({ images: [sha(png), sha(jpeg)] }) });
  assert.deepEqual((await missing.json()).missing, [sha(png), sha(jpeg)]);
  assert.equal((await putLibrary(url, { schema: 1, games: [libraryGame()] })).status, 409); // artwork must arrive first
  assert.equal((await putImage(url, png)).status, 201);
  assert.equal((await putImage(url, jpeg)).status, 201);
  const stored = await putLibrary(url, { schema: 1, games: [libraryGame({ unknownField: 'dropped' })] });
  assert.equal(stored.status, 200);
  const response = await fetch(`${url}/v1/library`, { headers: auth(tokens.readToken) });
  assert.equal(response.status, 200);
  const library = await response.json();
  assert.equal(library.games.length, 1);
  assert.equal(library.games[0].name, 'Hades');
  assert.equal(library.games[0].lastPlayed, '2026-12-01T20:00:00.000Z');
  assert.equal(library.games[0].unknownField, undefined);
  assert.match(library.revision, /^[a-f0-9]{32}$/);
  assert.equal((await fetch(`${url}/v1/library`, { headers: { ...auth(tokens.readToken), 'If-None-Match': `"${library.revision}"` } })).status, 304);
  const cover = await fetch(`${url}/v1/library/images/${sha(png)}`, { headers: auth(tokens.readToken) });
  assert.equal(cover.status, 200);
  assert.deepEqual(Buffer.from(await cover.arrayBuffer()), png);
});
test('library sync: tokens are separate and artwork is verified', async t => {
  const { url } = await fixture(t);
  assert.equal((await putImage(url, png, sha(png), tokens.readToken)).status, 401);
  assert.equal((await putLibrary(url, { schema: 1, games: [] }, tokens.publishToken)).status, 401);
  assert.equal((await fetch(`${url}/v1/library`, { headers: auth(tokens.libraryToken) })).status, 401);
  assert.equal((await putImage(url, Buffer.from('<svg/>'), sha(Buffer.from('<svg/>')))).status, 415);
  assert.equal((await putImage(url, png, sha(jpeg))).status, 400);
  assert.equal((await fetch(`${url}/v1/library/images/../../latest.json`, { headers: auth(tokens.readToken) })).status, 404);
});
test('library sync: rejects malformed games and removes artwork no game uses', async t => {
  const { url } = await fixture(t);
  await putImage(url, png); await putImage(url, jpeg);
  for (const bad of [{ id: 'not-a-guid' }, { name: 'Line\nbreak' }, { name: '' }, { apolloUuid: 'x' }, { playtimeMinutes: -1 }, { cover: 'abc' }, { lastPlayed: 'yesterday' }])
    assert.equal((await putLibrary(url, { schema: 1, games: [libraryGame(bad)] })).status, 400, JSON.stringify(bad));
  assert.equal((await putLibrary(url, { schema: 1, games: [libraryGame(), libraryGame()] })).status, 400);
  assert.equal((await putLibrary(url, { schema: 2, games: [] })).status, 400);
  const result = await (await putLibrary(url, { schema: 1, games: [libraryGame({ background: null })] })).json();
  assert.equal(result.removedImages, 1);
  assert.equal((await fetch(`${url}/v1/library/images/${sha(jpeg)}`, { headers: auth(tokens.readToken) })).status, 404);
});
test('library sync is off unless the server has a library token', async t => {
  const { url } = await fixture(t, { config: { libraryToken: '' } });
  assert.equal((await putLibrary(url, { schema: 1, games: [] })).status, 503);
  assert.throws(() => configFromEnv({ READ_TOKEN: tokens.readToken, PUBLISH_TOKEN: tokens.publishToken, LIBRARY_TOKEN: tokens.readToken }), /LIBRARY_TOKEN/);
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
