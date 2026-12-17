// The theme store: image themes whose artwork lives only on hserver, never in the app or the public repository.
// Each theme is a folder data/themes/<ID>/ holding theme.json, preview.jpg (a small thumbnail) and backdrop.jpg
// (the full picture). The handheld lists them, shows the previews and downloads a backdrop when one is chosen.
// Read-only: nothing here writes, runs commands or reaches other hosts.
import { createReadStream } from 'node:fs';
import { readdir, readFile, stat } from 'node:fs/promises';
import { join } from 'node:path';
import { pipeline } from 'node:stream/promises';

const failure = (status, message) => Object.assign(new Error(message), { status });
export const THEME_ID = /^[A-Z][A-Z0-9_]{0,39}$/;
export const THEME_FILES = { 'preview.jpg': 'image/jpeg', 'backdrop.jpg': 'image/jpeg' };
const MAX_IMAGE = 12 * 1024 * 1024;
const clean = (value, max) => typeof value === 'string' && value.length <= max && !/[\u0000-\u001f\u007f]/.test(value) ? value : '';

async function size(path) {
  try { const info = await stat(path); return info.isFile() && info.size > 0 && info.size <= MAX_IMAGE ? info.size : 0; }
  catch { return 0; }
}

/** Every complete theme folder (theme.json, preview and backdrop), sorted by its order then name. Broken folders are left out. */
export async function listThemes(dataDir) {
  const root = join(dataDir, 'themes');
  let entries;
  try { entries = await readdir(root, { withFileTypes: true }); } catch { return []; }
  const themes = [];
  for (const entry of entries) {
    if (!entry.isDirectory() || !THEME_ID.test(entry.name)) continue;
    const folder = join(root, entry.name);
    let meta;
    try { meta = JSON.parse(await readFile(join(folder, 'theme.json'), 'utf8')); } catch { continue; }
    if (!meta || typeof meta !== 'object' || Array.isArray(meta)) continue;
    const previewBytes = await size(join(folder, 'preview.jpg'));
    const backdropBytes = await size(join(folder, 'backdrop.jpg'));
    if (!previewBytes || !backdropBytes) continue;
    themes.push({
      id: entry.name,
      name: clean(meta.name, 60) || entry.name,
      tagline: clean(meta.tagline, 200),
      game: clean(meta.game, 80),
      version: Number.isSafeInteger(meta.version) && meta.version > 0 ? meta.version : 1,
      order: Number.isSafeInteger(meta.order) ? meta.order : 1000,
      previewBytes, backdropBytes,
    });
  }
  return themes.sort((a, b) => a.order - b.order || a.name.localeCompare(b.name));
}

export function themeRoutes(config, { bearerMatches, send }) {
  return async (request, response, route) => {
    if (!route.startsWith('/v1/themes')) return false;
    if (request.method !== 'GET') throw failure(405, 'Themes are read-only');
    if (!bearerMatches(request, config.readToken)) throw failure(401, 'Read token required');
    if (route === '/v1/themes') { send(response, 200, { schema: 1, themes: await listThemes(config.dataDir) }); return true; }
    const match = /^\/v1\/themes\/([^/]+)\/([^/]+)$/.exec(route);
    if (!match || !THEME_ID.test(match[1]) || !Object.hasOwn(THEME_FILES, match[2])) throw failure(404, 'Not found');
    const path = join(config.dataDir, 'themes', match[1], match[2]);
    const bytes = await size(path);
    if (!bytes) throw failure(404, 'No such theme file');
    response.writeHead(200, { 'Content-Type': THEME_FILES[match[2]], 'Content-Length': bytes, 'Cache-Control': 'private, max-age=3600', 'X-Content-Type-Options': 'nosniff' });
    await pipeline(createReadStream(path), response);
    return true;
  };
}
