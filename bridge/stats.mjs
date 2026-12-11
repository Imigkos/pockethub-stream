// Stream session stats: PocketHub Stream sends one record per finished stream (game, resolution, codec,
// latency, dropped frames...) so stream settings can be tuned later from real sessions. Append-only JSON lines,
// validated to a fixed shape; nothing here runs commands or reaches other hosts.
import { appendFile, mkdir, readFile, stat } from 'node:fs/promises';
import { join } from 'node:path';

export const MAX_BATCH = 200;
export const MAX_FILE = 20 * 1024 * 1024;
const failure = (status, message) => Object.assign(new Error(message), { status });

async function readBody(request, limit) {
  const declared = Number(request.headers['content-length']);
  if (request.headers['transfer-encoding'] || !Number.isSafeInteger(declared) || declared < 1 || declared > limit) throw failure(413, `Send a body with a Content-Length of 1 byte to ${limit} bytes`);
  const chunks = [];
  let total = 0;
  for await (const chunk of request) {
    total += chunk.length;
    if (total > declared) throw failure(413, 'Body exceeds its Content-Length');
    chunks.push(chunk);
  }
  if (total !== declared) throw failure(400, 'Body is shorter than its Content-Length');
  return Buffer.concat(chunks);
}
export async function readJson(request, limit) {
  try { return JSON.parse((await readBody(request, limit)).toString('utf8')); }
  catch (error) { throw error.status ? error : failure(400, 'Body is not valid JSON'); }
}

const TEXT = { startedAt: 40, game: 200, resolution: 20, codec: 20, network: 20, device: 80 };
const NUMBERS = ['durationSec', 'fps', 'bitrateKbps', 'rttAvgMs', 'rttPeakMs', 'endToEndAvgMs', 'decodeAvgMs', 'hostLatencyAvgMs',
  'hostLatencyPeakMs', 'framesTotal', 'framesReceived', 'framesRendered', 'framesLostNetwork', 'networkLossEvents', 'framesDroppedDecoder', 'endCode'];

/** Keeps only known fields, each checked, in a fixed shape. */
export function normalizeSession(input, index = 0) {
  if (!input || typeof input !== 'object' || Array.isArray(input) || input.schema !== 1) throw failure(400, `Session ${index + 1}: schema 1 required`);
  const out = { schema: 1 };
  for (const [field, max] of Object.entries(TEXT)) {
    const value = input[field] ?? '';
    if (typeof value !== 'string' || value.length > max || /[\u0000-\u001f\u007f]/.test(value)) throw failure(400, `Session ${index + 1}: invalid ${field}`);
    out[field] = value;
  }
  if (out.startedAt && Number.isNaN(Date.parse(out.startedAt))) throw failure(400, `Session ${index + 1}: invalid startedAt`);
  for (const field of NUMBERS) {
    const value = input[field] ?? 0;
    if (typeof value !== 'number' || !Number.isFinite(value) || Math.abs(value) > 1e10) throw failure(400, `Session ${index + 1}: invalid ${field}`);
    out[field] = value;
  }
  out.hdr = input.hdr === true;
  return out;
}

export function statsRoutes(config, { bearerMatches, send }) {
  const dir = join(config.dataDir, 'stream-stats');
  const file = join(dir, 'sessions.jsonl');
  const requireRead = request => { if (!bearerMatches(request, config.readToken)) throw failure(401, 'Read token required'); };

  /** Returns true when the request was handled. */
  return async function handle(request, response, route) {
    const url = new URL(route, 'http://local');
    if (url.pathname !== '/v1/stream-stats') return false;
    requireRead(request);
    if (request.method === 'POST') {
      const body = await readJson(request, 1024 * 1024);
      if (!body || !Array.isArray(body.sessions) || body.sessions.length < 1 || body.sessions.length > MAX_BATCH) throw failure(400, `Send {"sessions": [...]} with 1 to ${MAX_BATCH} sessions`);
      const received = new Date().toISOString();
      const lines = body.sessions.map((s, i) => JSON.stringify({ ...normalizeSession(s, i), receivedAt: received })).join('\n') + '\n';
      await mkdir(dir, { recursive: true });
      const size = await stat(file).then(info => info.size, () => 0);
      if (size + lines.length > MAX_FILE) throw failure(507, 'Stream stats are full; move sessions.jsonl aside on hserver');
      await appendFile(file, lines, { mode: 0o600 });
      send(response, 201, { stored: body.sessions.length });
      return true;
    }
    if (request.method === 'GET') {
      const limit = Math.min(Math.max(Number(url.searchParams.get('limit')) || 100, 1), 5000);
      let text = '';
      try { text = await readFile(file, 'utf8'); } catch (error) { if (error.code !== 'ENOENT') throw error; }
      const sessions = text.split('\n').filter(Boolean).slice(-limit).map(line => JSON.parse(line));
      send(response, 200, { sessions });
      return true;
    }
    throw failure(405, 'Use GET or POST');
  };
}
