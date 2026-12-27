// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

import { MusicReadLimit } from './music-download.js';

const MAX_LIBRARIES = 16;
export const MAX_LIBRARY_BYTES = 32 * 1024 * 1024;
const MISSING_LIBRARY = 'missing USF library: ';
const trimTag = (part) => part.replace(/^[ \t\r]+|[ \t\r]+$/g, '');
const foldTag = (part) => part.replace(/[A-Z]/g, (c) => c.toLowerCase());

export class UsfLibraryTooLarge extends Error {
  constructor(file) { super(`USF library exceeds byte budget: ${file}`); this.name = 'UsfLibraryTooLarge'; this.file = file; }
}

export function isUsfName(name) { return /\.(?:miniusf|usf)$/i.test(name); }

export function isUsf(source) {
  const bytes = ArrayBuffer.isView(source)
    ? new Uint8Array(source.buffer, source.byteOffset, source.byteLength) : new Uint8Array(source);
  return bytes.length >= 16 && bytes[0] === 80 && bytes[1] === 83 && bytes[2] === 70 && bytes[3] === 0x21;
}

/** Read the PSF tag trailer before handing the track to the worklet. The decoder validates it too. */
export function usfLibraryNames(source) { return libraryNames(source) ?? []; }

function libraryNames(source) {
  const bytes = ArrayBuffer.isView(source)
    ? new Uint8Array(source.buffer, source.byteOffset, source.byteLength)
    : new Uint8Array(source);
  if (!isUsf(bytes)) return null;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const tag = 16 + view.getUint32(4, true);
  if (view.getUint32(8, true) || tag > bytes.length) return null;
  if (tag + 5 > bytes.length) return [];
  if (String.fromCharCode(...bytes.subarray(tag, tag + 5)) !== '[TAG]') return [];
  if (bytes.length - tag > 64 * 1024) return null;
  const tags = new Map();
  const trailer = new TextDecoder().decode(bytes.subarray(tag + 5));
  for (const line of trailer.split('\0', 1)[0].split(/\r\n?|\n/)) {
    const equals = line.indexOf('=');
    if (equals < 0) continue;
    const key = foldTag(trimTag(line.slice(0, equals)));
    if (!tags.has(key)) tags.set(key, trimTag(line.slice(equals + 1)));
  }
  const names = [];
  const encoder = new TextEncoder();
  for (let i = 1; i <= MAX_LIBRARIES + 1; i++) {
    const name = tags.get(i === 1 ? '_lib' : `_lib${i}`);
    if (!name) {
      if (i === 1) continue;
      break;
    }
    if (i > MAX_LIBRARIES || encoder.encode(name).length > 255 || name === '.' || name === '..'
      || /[\x00-\x1f\x7f/\\:]/.test(name)) return null;
    names.push(name);
  }
  return names;
}

/** Resolve only sibling files. The decoder applies their PSF overlay order after they arrive. */
export function fetchUsfCompanions(bytes, url, read, { signal, onLibrary } = {}) {
  const pending = usfLibraryNames(bytes);
  if (!pending.length || !url) return null;
  let base;
  try { base = new URL(url); } catch { return null; }
  if (base.protocol !== 'https:' && base.protocol !== 'http:') return null;
  return readLibraries(pending, base, read, signal, onLibrary);
}

async function readLibraries(pending, base, read, signal, onLibrary) {
  const seen = new Set(), companions = [];
  let total = 0;
  while (pending.length && seen.size < MAX_LIBRARIES) {
    signal?.throwIfAborted();
    const name = pending.shift();
    const key = foldTag(name);
    if (seen.has(key)) continue;
    seen.add(key);
    const address = new URL(`./${encodeURIComponent(name)}`, base).href;
    onLibrary?.(address);
    let data;
    try { data = await read(address, { signal, maxBytes: MAX_LIBRARY_BYTES - total }); }
    catch (error) {
      signal?.throwIfAborted();
      if (error instanceof MusicReadLimit) throw new UsfLibraryTooLarge(name);
    }
    if (!data) continue;
    total += data.byteLength;
    if (total > MAX_LIBRARY_BYTES) throw new UsfLibraryTooLarge(name);
    companions.push([name, data]);
    pending.push(...usfLibraryNames(data));
  }
  return companions;
}

/** A cache claim follows every named dependency and the current set of retained URLs. */
export async function cachedUsfDependencies(url, read) {
  const bytes = await read(url, { maxBytes: MAX_LIBRARY_BYTES });
  if (!isUsf(bytes)) return null;
  const dependencies = [];
  const files = await fetchUsfCompanions(bytes, url, read, { onLibrary: address => dependencies.push(address) }) ?? [];
  return hasUsfLibraries(bytes, files) ? dependencies : null;
}

export function hasUsfLibraries(bytes, files) {
  const libraries = new Map(files.filter(([, data]) => isUsf(data)).map(([name, data]) => [foldTag(name), data]));
  const active = new Set();
  let visited = 0;
  function complete(data) {
    const names = libraryNames(data);
    return names !== null && names.every(name => {
      const key = foldTag(name), library = libraries.get(key);
      if (!library || active.has(key) || ++visited > MAX_LIBRARIES) return false;
      active.add(key);
      const available = complete(library);
      active.delete(key);
      return available;
    });
  }
  return complete(bytes);
}

export function missingUsfLibrary(reason) {
  return reason?.startsWith(MISSING_LIBRARY) ? reason.slice(MISSING_LIBRARY.length) : null;
}
