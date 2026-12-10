// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

import { MusicReadLimit } from './music-download.js';

const MAX_LIBRARIES = 16;
const MAX_LIBRARY_BYTES = 32 * 1024 * 1024;
const MISSING_LIBRARY = 'missing USF library: ';
const trimTag = (part) => part.replace(/^[ \t\r]+|[ \t\r]+$/g, '');
const foldTag = (part) => part.replace(/[A-Z]/g, (c) => c.toLowerCase());

export class UsfLibraryTooLarge extends Error {
  constructor(file) { super(`USF library exceeds byte budget: ${file}`); this.file = file; }
}

/** Read the PSF tag trailer before handing the track to the worklet. The decoder validates it too. */
export function usfLibraryNames(source) {
  const bytes = ArrayBuffer.isView(source)
    ? new Uint8Array(source.buffer, source.byteOffset, source.byteLength)
    : new Uint8Array(source);
  if (bytes.length < 16 || bytes[0] !== 80 || bytes[1] !== 83 || bytes[2] !== 70 || bytes[3] !== 0x21) return [];
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const tag = 16 + view.getUint32(4, true);
  if (view.getUint32(8, true) || tag + 5 > bytes.length || bytes.length - tag > 64 * 1024) return [];
  if (String.fromCharCode(...bytes.subarray(tag, tag + 5)) !== '[TAG]') return [];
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
      || /[\x00-\x1f\x7f/\\:]/.test(name)) return [];
    names.push(name);
  }
  return names;
}

/** Resolve only sibling files. The decoder applies their PSF overlay order after they arrive. */
export function fetchUsfCompanions(bytes, url, read, { signal } = {}) {
  const pending = usfLibraryNames(bytes);
  if (!pending.length || !url) return null;
  let base;
  try { base = new URL(url); } catch { return null; }
  if (base.protocol !== 'https:' && base.protocol !== 'http:') return null;
  return readLibraries(pending, base, read, signal);
}

async function readLibraries(pending, base, read, signal) {
  const seen = new Set(), companions = [];
  let total = 0;
  while (pending.length && seen.size < MAX_LIBRARIES) {
    signal?.throwIfAborted();
    const name = pending.shift();
    const key = foldTag(name);
    if (seen.has(key)) continue;
    seen.add(key);
    let data;
    try { data = await read(new URL(`./${encodeURIComponent(name)}`, base).href, { signal, maxBytes: MAX_LIBRARY_BYTES - total }); }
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

export function missingUsfLibrary(reason) {
  return reason?.startsWith(MISSING_LIBRARY) ? reason.slice(MISSING_LIBRARY.length) : null;
}
