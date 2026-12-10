// Playnite library snapshot: the gaming PC pushes game metadata and artwork here so the
// handheld can show each game even while the PC is asleep. Nothing here runs commands or
// reaches other hosts; it only stores validated JSON and content-addressed images.
import { createHash, randomUUID } from 'node:crypto';
import { createReadStream } from 'node:fs';
import { mkdir, open, readdir, readFile, rename, rm, stat, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { pipeline } from 'node:stream/promises';

export const MAX_GAMES = 5000;
export const MAX_MANIFEST = 4 * 1024 * 1024;
export const MAX_IMAGE = 3 * 1024 * 1024;
const GUID = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;
const SHA = /^[a-f0-9]{64}$/;
const failure = (status, message) => Object.assign(new Error(message), { status });

const dirs = dataDir => ({ root: join(dataDir, 'library'), images: join(dataDir, 'library', 'images'), manifest: join(dataDir, 'library', 'library.json') });

/** PNG, JPEG or WebP, judged by content rather than by what the caller claims. */
export function imageType(bytes) {
  if (bytes.length >= 8 && bytes.subarray(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]))) return 'image/png';
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return 'image/jpeg';
  if (bytes.length >= 12 && bytes.toString('latin1', 0, 4) === 'RIFF' && bytes.toString('latin1', 8, 12) === 'WEBP') return 'image/webp';
  return null;
}

function text(value, field, max, { optional = true } = {}) {
  if (value === null || value === undefined || value === '') {
    if (optional) return null;
    throw failure(400, `Missing ${field}`);
  }
  if (typeof value !== 'string') throw failure(400, `Invalid ${field}`);
  const trimmed = value.trim();
  // No control characters: names end up in a line-based .art file on the handheld.
  if (!trimmed || trimmed.length > max || /[\u0000-\u001f\u007f]/.test(trimmed)) throw failure(400, `Invalid ${field}`);
  return trimmed;
}
function date(value, field) {
  if (value === null || value === undefined || value === '') return null;
  if (typeof value !== 'string' || value.length > 40 || Number.isNaN(Date.parse(value))) throw failure(400, `Invalid ${field}`);
  return new Date(value).toISOString();
}
function hash(value, field) {
  if (value === null || value === undefined) return null;
  if (typeof value !== 'string' || !SHA.test(value)) throw failure(400, `Invalid ${field}`);
  return value;
}

/** Validates the PC's upload and returns only known fields in a fixed shape. */
export function normalizeLibrary(input) {
  if (!input || typeof input !== 'object' || Array.isArray(input) || input.schema !== 1) throw failure(400, 'Library schema 1 required');
  if (!Array.isArray(input.games) || input.games.length > MAX_GAMES) throw failure(400, `Send at most ${MAX_GAMES} games`);
  const seen = new Set();
  const games = input.games.map((game, index) => {
    if (!game || typeof game !== 'object' || Array.isArray(game)) throw failure(400, `Invalid game ${index + 1}`);
    if (typeof game.id !== 'string' || !GUID.test(game.id)) throw failure(400, `Invalid id for game ${index + 1}`);
    const id = game.id.toLowerCase();
    if (seen.has(id)) throw failure(400, `Duplicate game ${id}`);
    seen.add(id);
    if (game.apolloUuid !== null && game.apolloUuid !== undefined && (typeof game.apolloUuid !== 'string' || !GUID.test(game.apolloUuid))) throw failure(400, `Invalid apolloUuid for game ${index + 1}`);
    const minutes = game.playtimeMinutes ?? 0;
    if (!Number.isSafeInteger(minutes) || minutes < 0 || minutes > 100_000_000) throw failure(400, `Invalid playtimeMinutes for game ${index + 1}`);
    return {
      id,
      name: text(game.name, `name for game ${index + 1}`, 200, { optional: false }),
      apolloUuid: game.apolloUuid ? game.apolloUuid.toUpperCase() : null,
      cover: hash(game.cover, `cover for game ${index + 1}`),
      background: hash(game.background, `background for game ${index + 1}`),
      platform: text(game.platform, `platform for game ${index + 1}`, 80),
      source: text(game.source, `source for game ${index + 1}`, 80),
      lastPlayed: date(game.lastPlayed, `lastPlayed for game ${index + 1}`),
      added: date(game.added, `added for game ${index + 1}`),
      playtimeMinutes: minutes,
      favorite: game.favorite === true,
      installed: game.installed === true,
    };
  });
  return { schema: 1, games };
}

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
async function exists(file) { return stat(file).then(() => true, () => false); }
const referenced = library => new Set(library.games.flatMap(g => [g.cover, g.background]).filter(Boolean));

export function libraryRoutes(config, { bearerMatches, send }) {
  let busy = false;
  const { root, images, manifest } = dirs(config.dataDir);
  const requireLibraryToken = request => {
    if (!config.libraryToken) throw failure(503, 'Library sync is disabled; set LIBRARY_TOKEN on the server');
    if (!bearerMatches(request, config.libraryToken)) throw failure(401, 'Library token required');
  };
  const requireRead = request => { if (!bearerMatches(request, config.readToken)) throw failure(401, 'Read token required'); };

  /** Returns true when the request was handled. */
  return async function handle(request, response, route) {
    if (!route.startsWith('/v1/library')) return false;
    const image = /^\/v1\/library\/images\/([a-f0-9]{64})$/.exec(route);
    if (request.method === 'GET' && route === '/v1/library') {
      requireRead(request);
      let body;
      try { body = await readFile(manifest); }
      catch (error) { if (error.code === 'ENOENT') throw failure(404, 'No library has been synced from the PC yet'); throw error; }
      const etag = `"${JSON.parse(body).revision}"`;
      if (request.headers['if-none-match'] === etag) { response.writeHead(304, { ETag: etag, 'Cache-Control': 'no-store' }); response.end(); return true; }
      response.writeHead(200, { 'Content-Type': 'application/json', 'Content-Length': body.length, ETag: etag, 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
      response.end(body);
      return true;
    }
    if (request.method === 'GET' && image) {
      requireRead(request);
      const file = join(images, image[1]);
      let info;
      try { info = await stat(file); } catch { throw failure(404, 'Image not found'); }
      const head = Buffer.alloc(12);
      const handleFile = await open(file);
      try { await handleFile.read(head, 0, 12, 0); } finally { await handleFile.close(); }
      response.writeHead(200, { 'Content-Type': imageType(head) || 'application/octet-stream', 'Content-Length': info.size,
        ETag: `"${image[1]}"`, 'Cache-Control': 'private, max-age=31536000, immutable', 'X-Content-Type-Options': 'nosniff' });
      await pipeline(createReadStream(file), response);
      return true;
    }
    if (request.method === 'POST' && route === '/v1/library/missing') {
      requireLibraryToken(request);
      const body = await readJson(request, 1024 * 1024);
      if (!body || !Array.isArray(body.images) || body.images.length > MAX_GAMES * 2 || body.images.some(h => typeof h !== 'string' || !SHA.test(h))) throw failure(400, 'Send {"images": [sha256, ...]}');
      const missing = [];
      for (const h of new Set(body.images)) if (!(await exists(join(images, h)))) missing.push(h);
      send(response, 200, { missing });
      return true;
    }
    if (request.method === 'PUT' && image) {
      requireLibraryToken(request);
      const bytes = await readBody(request, MAX_IMAGE);
      if (!imageType(bytes)) throw failure(415, 'Send a PNG, JPEG or WebP image');
      if (createHash('sha256').update(bytes).digest('hex') !== image[1]) throw failure(400, 'Image does not match its SHA-256 name');
      await mkdir(images, { recursive: true });
      const temp = join(root, `image-${randomUUID()}.part`);
      try {
        await writeFile(temp, bytes, { mode: 0o600, flag: 'wx' });
        await rename(temp, join(images, image[1]));
      } finally { await rm(temp, { force: true }).catch(() => {}); }
      send(response, 201, { stored: image[1] });
      return true;
    }
    if (request.method === 'PUT' && route === '/v1/library') {
      requireLibraryToken(request);
      if (busy) throw failure(409, 'Another library sync is in progress');
      busy = true;
      try {
        const library = normalizeLibrary(await readJson(request, MAX_MANIFEST));
        const needed = [...referenced(library)];
        const absent = [];
        for (const h of needed) if (!(await exists(join(images, h)))) absent.push(h);
        if (absent.length) throw failure(409, `Upload ${absent.length} missing image(s) first`);
        const canonical = JSON.stringify(library.games);
        const stored = { schema: 1, revision: createHash('sha256').update(canonical).digest('hex').slice(0, 32), updatedAt: new Date().toISOString(), games: library.games };
        await mkdir(images, { recursive: true });
        const temp = join(root, `library-${randomUUID()}.part`);
        try {
          await writeFile(temp, JSON.stringify(stored), { mode: 0o600, flag: 'wx' });
          await rename(temp, manifest);
        } finally { await rm(temp, { force: true }).catch(() => {}); }
        // Artwork no game refers to any more is removed, so the folder tracks the library.
        const keep = new Set(needed);
        let removed = 0;
        for (const name of await readdir(images)) if (SHA.test(name) && !keep.has(name)) { await rm(join(images, name), { force: true }); removed++; }
        send(response, 200, { revision: stored.revision, games: stored.games.length, images: keep.size, removedImages: removed });
        return true;
      } finally { busy = false; }
    }
    throw failure(404, 'Not found');
  };
}
