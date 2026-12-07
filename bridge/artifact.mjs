import { inflateRawSync } from 'node:zlib';

export const MAX_ARCHIVE = 40 * 1024 * 1024;
export const MAX_AUTO_APK = 64 * 1024 * 1024;
const crcTable = Array.from({ length: 256 }, (_, n) => {
  for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1;
  return n >>> 0;
});
export function crc32(bytes) {
  let crc = 0xffffffff;
  for (const byte of bytes) crc = crcTable[(crc ^ byte) & 255] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}

/** Read two fixed entries into memory. Archive paths are never used as filesystem paths. */
export function extractReleaseArchive(bytes) {
  if (!Buffer.isBuffer(bytes) || bytes.length < 22 || bytes.length > MAX_ARCHIVE) throw Error('Invalid artifact size');
  let end = -1;
  for (let i = bytes.length - 22; i >= Math.max(0, bytes.length - 65557); i--) {
    if (bytes.readUInt32LE(i) === 0x06054b50 && i + 22 + bytes.readUInt16LE(i + 20) === bytes.length) { end = i; break; }
  }
  if (end < 0 || bytes.readUInt16LE(end + 4) !== 0 || bytes.readUInt16LE(end + 6) !== 0) throw Error('Unsupported artifact ZIP');
  const count = bytes.readUInt16LE(end + 10);
  const directorySize = bytes.readUInt32LE(end + 12);
  let cursor = bytes.readUInt32LE(end + 16);
  if (count > 20 || cursor + directorySize !== end) throw Error('Invalid ZIP directory');
  const found = new Map();
  for (let i = 0; i < count; i++) {
    if (cursor + 46 > end || bytes.readUInt32LE(cursor) !== 0x02014b50) throw Error('Invalid ZIP entry');
    const flags = bytes.readUInt16LE(cursor + 8), method = bytes.readUInt16LE(cursor + 10);
    const expectedCrc = bytes.readUInt32LE(cursor + 16), compressed = bytes.readUInt32LE(cursor + 20), size = bytes.readUInt32LE(cursor + 24);
    const nameSize = bytes.readUInt16LE(cursor + 28), extraSize = bytes.readUInt16LE(cursor + 30), commentSize = bytes.readUInt16LE(cursor + 32);
    const offset = bytes.readUInt32LE(cursor + 42), next = cursor + 46 + nameSize + extraSize + commentSize;
    if (next > end) throw Error('Invalid ZIP name bounds');
    const name = bytes.subarray(cursor + 46, cursor + 46 + nameSize).toString('utf8');
    if (name === 'app-debug.apk' || name === 'release.json') {
      if (found.has(name) || flags & 1 || ![0, 8].includes(method) || size > (name === 'release.json' ? 16_384 : MAX_AUTO_APK)) throw Error('Unsupported or duplicate release entry');
      if (offset + 30 > bytes.length || bytes.readUInt32LE(offset) !== 0x04034b50) throw Error('Invalid local ZIP header');
      const start = offset + 30 + bytes.readUInt16LE(offset + 26) + bytes.readUInt16LE(offset + 28);
      if (start + compressed > bytes.readUInt32LE(end + 16)) throw Error('Invalid compressed entry bounds');
      const input = bytes.subarray(start, start + compressed);
      const output = method === 0 ? Buffer.from(input) : inflateRawSync(input, { maxOutputLength: name === 'release.json' ? 16_384 : MAX_AUTO_APK });
      if (output.length !== size || crc32(output) !== expectedCrc) throw Error('Artifact entry checksum mismatch');
      found.set(name, output);
    }
    cursor = next;
  }
  if (cursor !== end || !found.has('app-debug.apk') || !found.has('release.json')) throw Error('Artifact does not contain a compatible PocketHub release');
  return { apk: found.get('app-debug.apk'), manifest: JSON.parse(found.get('release.json').toString('utf8')) };
}
