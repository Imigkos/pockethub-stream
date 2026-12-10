import http from 'node:http';
import https from 'node:https';
import dns from 'node:dns/promises';
import net from 'node:net';
import { createHash, randomUUID, timingSafeEqual } from 'node:crypto';
import { createReadStream, createWriteStream } from 'node:fs';
import { mkdir, readFile, rename, rm, stat } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { pipeline } from 'node:stream/promises';
import { Transform } from 'node:stream';
import { AutoPublisher, autoConfigFromEnv } from './auto-publisher.mjs';
import { libraryRoutes } from './library.mjs';
import { statsRoutes } from './stats.mjs';

const PACKAGE = 'com.pockethub.launcher';
const MAX_APK = 150 * 1024 * 1024;
const privateAddresses = new net.BlockList();
for (const [address, bits] of [['10.0.0.0', 8], ['172.16.0.0', 12], ['192.168.0.0', 16], ['100.64.0.0', 10], ['127.0.0.0', 8], ['169.254.0.0', 16]]) privateAddresses.addSubnet(address, bits, 'ipv4');
for (const [address, bits] of [['fc00::', 7], ['fe80::', 10]]) privateAddresses.addSubnet(address, bits, 'ipv6');
privateAddresses.addAddress('::1', 'ipv6');
export const isPrivateIp = ip => {
  const family = net.isIP(ip);
  return family !== 0 && privateAddresses.check(ip, family === 4 ? 'ipv4' : 'ipv6');
};
const failure = (status, message) => Object.assign(new Error(message), { status });
const bearerMatches = (request, token) => {
  const supplied = Buffer.from(request.headers.authorization || '');
  const expected = Buffer.from(`Bearer ${token}`);
  return token.length >= 32 && supplied.length === expected.length && timingSafeEqual(supplied, expected);
};
export function configFromEnv(env = process.env) {
  if (env.POCKET_BIND_IP && !isPrivateIp(env.POCKET_BIND_IP)) throw new Error('POCKET_BIND_IP must be a private LAN or Tailscale IP');
  const config = {
    dataDir: resolve(env.DATA_DIR || './data'),
    readToken: env.READ_TOKEN || '',
    publishToken: env.PUBLISH_TOKEN || '',
    wakeToken: env.WAKE_TOKEN || '',
    libraryToken: env.LIBRARY_TOKEN || '',
    wakeEnabled: env.WAKE_ENABLED === 'true',
    upsnapUrl: env.UPSNAP_URL || '',
    upsnapIdentity: env.UPSNAP_IDENTITY || '',
    upsnapPassword: env.UPSNAP_PASSWORD || '',
    targetId: env.UPSNAP_DEVICE_ID || '',
    configuredVersion: env.UPSNAP_VERSION || 'not recorded',
  };
  if ([config.readToken, config.publishToken].some(t => t.length < 32)) throw new Error('READ_TOKEN and PUBLISH_TOKEN must each contain at least 32 characters');
  if (config.readToken === config.publishToken) throw new Error('Read and publish tokens must be different');
  if (config.libraryToken && (config.libraryToken.length < 32 || [config.readToken, config.publishToken, config.wakeToken].includes(config.libraryToken))) throw new Error('LIBRARY_TOKEN must be at least 32 characters and different from other tokens');
  if (config.wakeEnabled) {
    if (config.wakeToken.length < 32 || [config.readToken, config.publishToken, config.libraryToken].includes(config.wakeToken)) throw new Error('WAKE_TOKEN must be at least 32 characters and different from other tokens');
    if (!/^[a-zA-Z0-9_-]{1,80}$/.test(config.targetId)) throw new Error('Configure one fixed UPSNAP_DEVICE_ID');
    if (!config.upsnapIdentity || !config.upsnapPassword) throw new Error('Configure ordinary UpSnap user credentials');
    const url = new URL(config.upsnapUrl);
    if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) throw new Error('Invalid UPSNAP_URL');
  }
  return config;
}

/** Pinned private DNS resolution, no redirects, no commands and no caller-selected targets. */
export async function upstream(url, { method = 'GET', token, body } = {}) {
  const parsed = new URL(url);
  if (!['http:', 'https:'].includes(parsed.protocol) || parsed.username || parsed.password) throw failure(502, 'Invalid upstream URL');
  const hostname = parsed.hostname.replace(/^\[|\]$/g, '');
  const addresses = net.isIP(hostname) ? [{ address: hostname, family: net.isIP(hostname) }] : await dns.lookup(hostname, { all: true });
  if (!addresses.length || addresses.some(a => !isPrivateIp(a.address))) throw failure(502, 'UpSnap must resolve only to LAN/Tailscale addresses');
  const chosen = addresses[0];
  return new Promise((resolveResponse, reject) => {
    const transport = parsed.protocol === 'https:' ? https : http;
    const bytes = body === undefined ? null : Buffer.from(JSON.stringify(body));
    const request = transport.request(parsed, {
      method,
      lookup: (_host, options, callback) => options.all ? callback(null, [chosen]) : callback(null, chosen.address, chosen.family),
      headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(bytes ? { 'Content-Type': 'application/json', 'Content-Length': bytes.length } : {}), 'Cache-Control': 'no-store' },
    }, response => {
      const chunks = [];
      let total = 0;
      response.on('data', chunk => {
        total += chunk.length;
        if (total > 262144) { response.destroy(); reject(failure(502, 'Oversized UpSnap response')); }
        else chunks.push(chunk);
      });
      response.on('error', () => reject(failure(502, 'UpSnap response failed')));
      response.on('end', () => {
        if (response.statusCode < 200 || response.statusCode >= 300) return reject(failure(502, `UpSnap returned HTTP ${response.statusCode}`));
        try { resolveResponse(JSON.parse(Buffer.concat(chunks).toString('utf8'))); }
        catch { reject(failure(502, 'UpSnap returned invalid JSON')); }
      });
    });
    const deadline = setTimeout(() => request.destroy(new Error('deadline')), 10_000);
    request.on('close', () => clearTimeout(deadline));
    request.on('error', () => reject(failure(502, 'Cannot reach UpSnap; check private networking and credentials')));
    if (bytes) request.write(bytes);
    request.end();
  });
}

function send(response, status, value) {
  response.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
  response.end(JSON.stringify(value));
}
async function loadRelease(config) {
  try {
    const release = JSON.parse(await readFile(join(config.dataDir, 'latest.json'), 'utf8'));
    if (release.packageId !== PACKAGE || !Number.isSafeInteger(release.versionCode) || !/^[a-f0-9]{64}$/.test(release.sha256)) throw new Error('Invalid release metadata');
    return release;
  } catch (error) {
    if (error.code === 'ENOENT') return null;
    throw error;
  }
}
function releaseFile(config, release) { return join(config.dataDir, 'releases', `${release.versionCode}-${release.sha256}.apk`); }

export function createPocketServer(config, { requestUpstream = upstream, publishingStatus = () => ({ enabled: false }) } = {}) {
  let publishing = false;
  let waking = false;
  let lastWake = -Infinity;
  const library = libraryRoutes(config, { bearerMatches, send });
  const stats = statsRoutes(config, { bearerMatches, send });
  return http.createServer({ requestTimeout: 120_000, headersTimeout: 15_000 }, async (request, response) => {
    let temp;
    try {
      const route = request.url;
      if (await library(request, response, route)) return;
      if (await stats(request, response, route)) return;
      if (request.method === 'GET' && route === '/health') return send(response, 200, { service: 'pocket-hub', ready: true });
      if (request.method === 'GET' && route === '/v1/publishing') {
        if (!bearerMatches(request, config.readToken)) throw failure(401, 'Update read token required');
        return send(response, 200, publishingStatus());
      }
      if (request.method === 'GET' && route === '/v1/update') {
        if (!bearerMatches(request, config.readToken)) throw failure(401, 'Update read token required');
        const release = await loadRelease(config);
        if (!release) throw failure(404, 'No APK has been published yet');
        return send(response, 200, release);
      }
      if (request.method === 'GET' && route === '/v1/apk/latest.apk') {
        if (!bearerMatches(request, config.readToken)) throw failure(401, 'Update read token required');
        const release = await loadRelease(config);
        if (!release) throw failure(404, 'No APK has been published yet');
        if (request.headers['if-match'] && request.headers['if-match'] !== `"${release.sha256}"`) throw failure(412, 'Release changed; check for updates again');
        const file = releaseFile(config, release);
        const info = await stat(file);
        response.writeHead(200, { 'Content-Type': 'application/vnd.android.package-archive', 'Content-Length': info.size,
          'Content-Disposition': 'attachment; filename="PocketHub.apk"', ETag: `"${release.sha256}"`, 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
        await pipeline(createReadStream(file), response);
        return;
      }
      if (request.method === 'PUT' && route === '/v1/apk') {
        if (!bearerMatches(request, config.publishToken)) throw failure(401, 'Publish token required');
        if (publishing) throw failure(409, 'Another publication is in progress');
        const rawCode = request.headers['x-version-code'];
        const versionCode = Number(rawCode);
        const versionName = request.headers['x-version-name'];
        const encodedNotes = request.headers['x-release-notes-base64'] || '';
        if (typeof encodedNotes !== 'string' || encodedNotes.length > 5340 || (encodedNotes && !/^[A-Za-z0-9+/]*={0,2}$/.test(encodedNotes))) throw failure(400, 'Invalid release notes');
        const notesBytes = Buffer.from(encodedNotes, 'base64');
        if (notesBytes.length > 4000 || notesBytes.toString('base64') !== encodedNotes) throw failure(400, 'Invalid release notes');
        const sourceCommit = request.headers['x-source-commit'] || '';
        if (typeof sourceCommit !== 'string' || (sourceCommit && !/^[a-f0-9]{40}$/.test(sourceCommit))) throw failure(400, 'Invalid source commit');
        if (typeof rawCode !== 'string' || !/^[1-9][0-9]{0,9}$/.test(rawCode) || !Number.isSafeInteger(versionCode) || versionCode > 2100000000) throw failure(400, 'Invalid version code');
        if (typeof versionName !== 'string' || !/^[a-zA-Z0-9._+ -]{1,64}$/.test(versionName)) throw failure(400, 'Invalid version name');
        const length = Number(request.headers['content-length']);
        if (!Number.isSafeInteger(length) || length < 4 || length > MAX_APK) throw failure(413, 'Send an APK with a Content-Length of 4 bytes to 150 MiB');
        publishing = true;
        try {
          const previous = await loadRelease(config);
          if (previous && versionCode <= previous.versionCode) throw failure(409, 'Version code must increase');
          await mkdir(join(config.dataDir, 'releases'), { recursive: true });
          temp = join(config.dataDir, `upload-${randomUUID()}.part`);
          const digest = createHash('sha256');
          let received = 0;
          let magic = Buffer.alloc(0);
          const meter = new Transform({ transform(chunk, _encoding, callback) {
            received += chunk.length;
            if (received > length || received > MAX_APK) return callback(failure(413, 'APK exceeds size limit'));
            if (magic.length < 4) magic = Buffer.concat([magic, chunk]).subarray(0, 4);
            digest.update(chunk);
            callback(null, chunk);
          } });
          await pipeline(request, meter, createWriteStream(temp, { flags: 'wx', mode: 0o600 }));
          if (received !== length || !magic.equals(Buffer.from([0x50, 0x4b, 0x03, 0x04]))) throw failure(400, 'Upload is not an APK/ZIP container');
          const release = { packageId: PACKAGE, versionCode, versionName, size: received, sha256: digest.digest('hex'), apkPath: '/v1/apk/latest.apk', changelog: notesBytes.toString('utf8'), sourceCommit };
          await rename(temp, releaseFile(config, release));
          temp = join(config.dataDir, `release-${randomUUID()}.part`);
          const { writeFile } = await import('node:fs/promises');
          await writeFile(temp, JSON.stringify(release), { mode: 0o600 });
          await rename(temp, join(config.dataDir, 'latest.json'));
          temp = undefined;
          return send(response, 201, release);
        } finally { publishing = false; }
      }
      if (request.method === 'POST' && route === '/v1/wake') {
        if (!config.wakeEnabled) throw failure(503, 'Wake integration is disabled');
        if (!bearerMatches(request, config.wakeToken)) throw failure(401, 'Wake token required');
        if (request.headers['transfer-encoding'] || Number(request.headers['content-length'] || 0) !== 0) throw failure(400, 'Wake accepts no body, commands or target parameters');
        if (waking || Date.now() - lastWake < 15_000) throw failure(429, 'A wake request was already sent; wait before retrying');
        waking = true;
        lastWake = Date.now();
        try {
          const base = config.upsnapUrl.replace(/\/$/, '');
          const auth = await requestUpstream(`${base}/api/collections/users/auth-with-password`, { method: 'POST', body: { identity: config.upsnapIdentity, password: config.upsnapPassword } });
          if (typeof auth.token !== 'string' || !auth.token) throw failure(502, 'UpSnap did not return an authentication token');
          await requestUpstream(`${base}/api/upsnap/wake/${config.targetId}?async=true`, { token: auth.token });
          return send(response, 202, { accepted: true, detail: 'Wake requested. Apollo readiness must be checked from the handheld.' });
        } finally { waking = false; }
      }
      throw failure(404, 'Not found');
    } catch (error) {
      if (!response.headersSent && !response.destroyed) send(response, error.status || 500, { error: error.status ? error.message : 'Private service request failed' });
      else response.destroy();
    } finally { if (temp) await rm(temp, { force: true }).catch(() => {}); }
  });
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const config = configFromEnv();
  const port = Number(process.env.PORT || 8092);
  const host = process.env.LISTEN_HOST || '127.0.0.1';
  if (!isPrivateIp(host) && !(host === '0.0.0.0' && isPrivateIp(process.env.POCKET_BIND_IP || ''))) throw new Error('Bind privately, or use the supplied Compose file with POCKET_BIND_IP');
  if (!(port >= 1 && port <= 65535)) throw new Error('Invalid PORT');
  const source = autoConfigFromEnv();
  const publisher = new AutoPublisher(source, { dataDir: config.dataDir, publish: async (release, apk) => {
    const localHost = host === '0.0.0.0' ? '127.0.0.1' : host;
    const origin = `http://${net.isIP(localHost) === 6 ? `[${localHost}]` : localHost}:${port}`;
    const response = await fetch(origin + '/v1/apk', { method: 'PUT', signal: AbortSignal.timeout(120_000),
      headers: { Authorization: `Bearer ${config.publishToken}`, 'Content-Type': 'application/vnd.android.package-archive',
        'X-Version-Code': String(release.versionCode), 'X-Version-Name': release.versionName,
        'X-Release-Notes-Base64': Buffer.from(release.changelog).toString('base64'), 'X-Source-Commit': release.commit }, body: apk });
    if (!response.ok) throw Error(`Local publication returned ${response.status}`);
  } });
  createPocketServer(config, { publishingStatus: () => publisher.status() }).listen(port, host, () => {
    console.log(`Pocket Hub private service listening on ${host}:${port}; wake ${config.wakeEnabled ? 'enabled' : 'disabled'}; library sync ${config.libraryToken ? 'enabled' : 'disabled'}; automatic publishing ${source.enabled ? 'enabled' : 'disabled'}`);
    publisher.start();
  });
}
