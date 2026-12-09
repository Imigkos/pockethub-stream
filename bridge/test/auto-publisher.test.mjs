import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { AutoPublisher, SIGNING_CERT, validateRelease, autoConfigFromEnv } from '../auto-publisher.mjs';
import { crc32, extractReleaseArchive } from '../artifact.mjs';

const source = { enabled: true, repo: 'Imigkos/pockethub', branch: 'main', token: 'private-test-token-never-forwarded', intervalMs: 120000 };
const run = { id: 101, run_number: 13, run_attempt: 1, head_sha: 'a'.repeat(40), event: 'push', status: 'completed', conclusion: 'success', head_branch: 'main',
  repository: { full_name: source.repo }, head_repository: { full_name: source.repo }, path: '.github/workflows/android.yml' };
const apk = Buffer.from('PK\x03\x04unit-test-only-not-an-Android-APK');
const consoleCheck = { ...run, id: 202, path: '.github/workflows/console-ui.yml', run_number: 10 };
const sha = bytes => createHash('sha256').update(bytes).digest('hex');
const manifest = { schemaVersion: 1, packageId: 'com.pockethub.launcher', permanentlySigned: true, signingCertSha256: SIGNING_CERT,
  repository: source.repo, branch: 'main', commit: run.head_sha, runId: String(run.id), versionCode: 1301, versionName: '0.2.13', size: apk.length, sha256: sha(apk), changelog: 'Console home\nController settings' };

function zip(entries) {
  const locals = [], directory = []; let offset = 0;
  for (const [name, data] of entries) {
    const bytes = Buffer.from(data), filename = Buffer.from(name), local = Buffer.alloc(30), central = Buffer.alloc(46);
    local.writeUInt32LE(0x04034b50); local.writeUInt16LE(20, 4); local.writeUInt32LE(crc32(bytes), 14); local.writeUInt32LE(bytes.length, 18); local.writeUInt32LE(bytes.length, 22); local.writeUInt16LE(filename.length, 26);
    central.writeUInt32LE(0x02014b50); central.writeUInt16LE(20, 4); central.writeUInt16LE(20, 6); central.writeUInt32LE(crc32(bytes), 16);
    central.writeUInt32LE(bytes.length, 20); central.writeUInt32LE(bytes.length, 24); central.writeUInt16LE(filename.length, 28); central.writeUInt32LE(offset, 42);
    locals.push(local, filename, bytes); directory.push(central, filename); offset += local.length + filename.length + bytes.length;
  }
  const dir = Buffer.concat(directory), end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50); end.writeUInt16LE(entries.length, 8); end.writeUInt16LE(entries.length, 10); end.writeUInt32LE(dir.length, 12); end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, dir, end]);
}
function fixture({ candidate = run, release = manifest, current = null, corrupt = false, responseError = false, checks = [consoleCheck], jobs = [] } = {}) {
  const archive = zip([['app-debug.apk', apk], ['release.json', JSON.stringify(release)]]);
  const calls = [], published = [];
  const fetchImpl = async (value, options = {}) => {
    const url = new URL(value); calls.push({ url, options });
    if (responseError) return new Response('{}', { status: 401 });
    if (url.hostname.endsWith('.blob.core.windows.net')) {
      assert.equal(options.headers?.Authorization, undefined);
      return new Response(archive);
    }
    assert.equal(url.hostname, 'api.github.com'); assert.equal(options.headers.Authorization, `Bearer ${source.token}`);
    if (url.pathname.endsWith('/actions/workflows/android.yml/runs')) return Response.json({ workflow_runs: [candidate] });
    if (url.pathname.endsWith('/actions/runs/101/attempts/1/jobs')) return Response.json({ jobs });
    if (url.pathname.endsWith('/actions/runs')) {
      assert.equal(url.searchParams.get('head_sha'), run.head_sha);
      return Response.json({ workflow_runs: checks });
    }
    if (url.pathname.endsWith('/actions/runs/101/artifacts')) return Response.json({ artifacts: [{ id: 900, name: 'PocketHub-installable', expired: false, size_in_bytes: archive.length, digest: `sha256:${corrupt ? '0'.repeat(64) : sha(archive)}` }] });
    if (url.pathname.endsWith('/actions/artifacts/900/zip')) return new Response(null, { status: 302, headers: { Location: 'https://test.blob.core.windows.net/signed-artifact' } });
    throw Error('Unexpected request');
  };
  const publisher = new AutoPublisher(source, { fetchImpl, readCurrent: async () => current, publish: async (meta, data) => published.push({ meta, data }) });
  return { publisher, published, calls };
}

test('pulls one successful signed main build and never forwards the GitHub token to storage', async () => {
  const f = fixture(); await f.publisher.poll();
  assert.equal(f.published.length, 1); assert.equal(f.published[0].meta.versionCode, 1301); assert.deepEqual(f.published[0].data, apk);
  assert.equal(f.publisher.status().version, '0.2.13'); assert.equal(f.publisher.status().error, null);
  assert.equal(f.calls.at(-1).options.headers, undefined);
});
test('failed builds, pull requests and foreign repositories never publish', async () => {
  for (const candidate of [{ ...run, conclusion: 'failure' }, { ...run, event: 'pull_request' }, { ...run, head_branch: 'another-branch' }, { ...run, head_repository: { full_name: 'someone/fork' } }]) {
    const f = fixture({ candidate }); await f.publisher.poll(); assert.equal(f.published.length, 0); assert.equal(f.calls.length, 1);
  }
});
test('older builds never replace an equal or newer published version', async () => {
  const f = fixture({ current: { versionCode: 1401, versionName: '0.2.14' } }); await f.publisher.poll();
  assert.equal(f.published.length, 0); assert.equal(f.calls.length, 1); assert.equal(f.publisher.status().version, '0.2.14');
});
test('artifact digest or manifest tampering cannot reach publication', async () => {
  for (const options of [{ corrupt: true }, { release: { ...manifest, sha256: '0'.repeat(64) } }, { release: { ...manifest, commit: 'b'.repeat(40) } }, { release: { ...manifest, permanentlySigned: false } }, { release: { ...manifest, signingCertSha256: '0'.repeat(64) } }]) {
    const f = fixture(options); await f.publisher.poll(); assert.equal(f.published.length, 0); assert.ok(f.publisher.status().error);
  }
});
test('private token errors expose a useful message without credentials', async () => {
  const f = fixture({ responseError: true }); await f.publisher.poll();
  assert.match(f.publisher.status().error, /401/); assert.ok(!JSON.stringify(f.publisher.status()).includes(source.token));
});
test('overlapping polls do not duplicate a publication', async () => {
  const f = fixture(); await Promise.all([f.publisher.poll(), f.publisher.poll()]); assert.equal(f.published.length, 1);
});
test('controller checks must finish successfully for the exact commit and repository', async () => {
  for (const checks of [[], [{ ...consoleCheck, status: 'in_progress', conclusion: null }], [{ ...consoleCheck, conclusion: 'failure' }],
    [{ ...consoleCheck, conclusion: 'cancelled' }], [{ ...consoleCheck, head_sha: 'b'.repeat(40) }],
    [{ ...consoleCheck, head_repository: { full_name: 'someone/fork' } }], [{ ...consoleCheck, event: 'pull_request' }]]) {
    const f = fixture({ checks }); await f.publisher.poll();
    assert.equal(f.published.length, 0);
    assert.ok(f.publisher.status().error);
    assert.ok(!f.calls.some(call => call.url.pathname.endsWith('/artifacts')));
  }
});
test('the latest controller rerun decides publication even when an older attempt passed', async () => {
  const failed = { ...consoleCheck, run_attempt: 2, conclusion: 'failure' };
  const blocked = fixture({ checks: [consoleCheck, failed] }); await blocked.publisher.poll();
  assert.equal(blocked.published.length, 0);
  const recovered = fixture({ checks: [failed, { ...consoleCheck, run_attempt: 3 }] }); await recovered.publisher.poll();
  assert.equal(recovered.published.length, 1);
});
const gateJob = { run_id: 101, name: 'Console UI gate', status: 'completed', conclusion: 'success' };
test('a controller gate inside the build run decides publication without the legacy workflow', async () => {
  const f = fixture({ jobs: [{ run_id: 101, name: 'Unit tests and lint', status: 'completed', conclusion: 'success' }, gateJob], checks: [] }); await f.publisher.poll();
  assert.equal(f.published.length, 1);
  assert.ok(!f.calls.some(call => call.url.searchParams.has('head_sha')));
  for (const jobs of [[{ ...gateJob, conclusion: 'failure' }], [gateJob, { ...gateJob, name: 'Console UI gate (2/3)', conclusion: 'cancelled' }],
    [{ ...gateJob, status: 'in_progress', conclusion: null }], [{ ...gateJob, conclusion: 'skipped' }]]) {
    const blocked = fixture({ jobs }); await blocked.publisher.poll();
    assert.equal(blocked.published.length, 0); assert.ok(blocked.publisher.status().error);
    assert.ok(!blocked.calls.some(call => call.url.pathname.endsWith('/artifacts')));
  }
});
test('a gate job from another run is ignored and the legacy check still applies', async () => {
  const f = fixture({ jobs: [{ ...gateJob, run_id: 999 }], checks: [] }); await f.publisher.poll();
  assert.equal(f.published.length, 0); assert.match(f.publisher.status().error, /Waiting/);
});
test('ZIP bounds, duplicate names and CRC are validated without extracting paths', () => {
  assert.equal(crc32(Buffer.from('123456789')), 0xcbf43926);
  assert.throws(() => extractReleaseArchive(Buffer.from('bad zip')));
  assert.throws(() => extractReleaseArchive(zip([['app-debug.apk', apk], ['app-debug.apk', apk], ['release.json', '{}']])));
  const corrupted = zip([['app-debug.apk', apk], ['release.json', '{}']]); corrupted[30 + 'app-debug.apk'.length + 4] ^= 255;
  assert.throws(() => extractReleaseArchive(corrupted), /checksum/);
  const parsed = extractReleaseArchive(zip([['../../never-created', 'irrelevant'], ['app-debug.apk', apk], ['release.json', JSON.stringify(manifest)]]));
  assert.deepEqual(parsed.apk, apk);
});
test('manifest binds package, source, version and release notes', () => {
  assert.equal(validateRelease(manifest, apk, run, source), manifest);
  assert.throws(() => validateRelease({ ...manifest, versionCode: 9999 }, apk, run, source));
  assert.throws(() => validateRelease({ ...manifest, changelog: 'a'.repeat(4001) }, apk, run, source));
});
test('automatic publishing is opt-in and requires narrow source configuration', () => {
  assert.equal(autoConfigFromEnv({}).enabled, false);
  assert.throws(() => autoConfigFromEnv({ AUTO_PUBLISH_ENABLED: 'true' }));
  assert.throws(() => autoConfigFromEnv({ AUTO_PUBLISH_INTERVAL: '1' }));
});
