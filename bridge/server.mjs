import http from 'node:http';
import https from 'node:https';
import dns from 'node:dns/promises';
import net from 'node:net';
import { timingSafeEqual } from 'node:crypto';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { statsRoutes } from './stats.mjs';
import { pcUpdateConfig, pcUpdateRoutes } from './pcupdate.mjs';
import { themeRoutes } from './themes.mjs';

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
    wakeToken: env.WAKE_TOKEN || '',
    wakeEnabled: env.WAKE_ENABLED === 'true',
    upsnapUrl: env.UPSNAP_URL || '',
    upsnapIdentity: env.UPSNAP_IDENTITY || '',
    upsnapPassword: env.UPSNAP_PASSWORD || '',
    targetId: env.UPSNAP_DEVICE_ID || '',
    configuredVersion: env.UPSNAP_VERSION || 'not recorded',
    ...pcUpdateConfig(env),
  };
  if (config.readToken.length < 32) throw new Error('READ_TOKEN must contain at least 32 characters');
  if (config.wakeEnabled) {
    if (config.wakeToken.length < 32 || config.wakeToken === config.readToken) throw new Error('WAKE_TOKEN must be at least 32 characters and different from other tokens');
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
const SPEEDTEST_CHUNK = Buffer.alloc(65536, 0x5a);
/** Sends N MiB (1-64, default 16) of filler so the handheld can time its download from home: a bitrate hint for streaming. */
function speedtest(request, response, route, config) {
  if (!bearerMatches(request, config.readToken)) throw failure(401, 'Read token required');
  const asked = Number(new URL(route, 'http://local').searchParams.get('mb') || 16);
  if (!Number.isInteger(asked) || asked < 1 || asked > 64) throw failure(400, 'mb must be 1-64');
  let left = asked * 16;
  response.writeHead(200, { 'Content-Type': 'application/octet-stream', 'Content-Length': asked * 1048576, 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
  const pump = () => { while (left > 0) { left--; if (!response.write(SPEEDTEST_CHUNK)) return response.once('drain', pump); } response.end(); };
  response.on('close', () => { left = 0; });
  pump();
}
export function createPocketServer(config, { requestUpstream = upstream, githubGet } = {}) {
  let waking = false;
  let lastWake = -Infinity;
  const stats = statsRoutes(config, { bearerMatches, send });
  const themes = themeRoutes(config, { bearerMatches, send });
  const pcUpdate = pcUpdateRoutes({ pcUpdateRepo: 'Imigkos/pockethub-pc', pcUpdateGithubToken: '', ...config }, { bearerMatches, send, ...(githubGet ? { get: githubGet } : {}) });
  return http.createServer({ requestTimeout: 120_000, headersTimeout: 15_000 }, async (request, response) => {
    try {
      const route = request.url;
      if (await stats(request, response, route)) return;
      if (await pcUpdate(request, response, route)) return;
      if (await themes(request, response, route)) return;
      if (request.method === 'GET' && route === '/health') return send(response, 200, { service: 'pocket-hub', ready: true });
      if (request.method === 'GET' && route.split('?')[0] === '/v1/speedtest') return speedtest(request, response, route, config);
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
    }
  });
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const config = configFromEnv();
  const port = Number(process.env.PORT || 8092);
  const host = process.env.LISTEN_HOST || '127.0.0.1';
  if (!isPrivateIp(host) && !(host === '0.0.0.0' && isPrivateIp(process.env.POCKET_BIND_IP || ''))) throw new Error('Bind privately, or use the supplied Compose file with POCKET_BIND_IP');
  if (!(port >= 1 && port <= 65535)) throw new Error('Invalid PORT');
  createPocketServer(config).listen(port, host, () => {
    console.log(`PocketHub home service listening on ${host}:${port}; wake ${config.wakeEnabled ? 'enabled' : 'disabled'}; PC updates from ${config.pcUpdateRepo}${config.pcUpdateGithubToken ? ' (with token)' : ''}`);
  });
}
