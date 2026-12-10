// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// C148: would the engine play a file named the AMP way, `XM.title`? Reads a JSON list of
// {file, name} on stdin, opens each file's bytes under `name` with the WASM build of the app's own
// engine, renders three seconds and prints one JSON verdict per line:
// full (sound), silent (opened, nothing audible), refused (no decoder took it), crash.
//
//   node scripts/probe-amp-prefixes.mjs < list.json
import fs from 'fs';
import path from 'path';

globalThis.sampleRate ??= 48000;
globalThis.currentFrame ??= 0;
globalThis.currentTime ??= 0;

const M = await (await import(path.resolve('web/vendor/engine.mjs'))).default();
const cstr = (s) => { const b = Buffer.from(s + '\0', 'utf8'); const p = M._malloc(b.length); M.HEAPU8.set(b, p); return p; };
const list = JSON.parse(fs.readFileSync(0, 'utf8'));
const FRAMES = 4096;
for (const { file, name } of list) {
  let verdict = 'crash', detail = '';
  try {
    const bytes = fs.readFileSync(file);
    const buf = M._malloc(bytes.length); M.HEAPU8.set(bytes, buf);
    const n = cstr(name);
    const h = M._pt_open(buf, bytes.length, n);
    M._free(buf); M._free(n);
    if (!h) { verdict = 'refused'; detail = M.UTF8ToString(M._pt_last_error()); }
    else {
      const out = M._malloc(FRAMES * 2 * 4);
      let peak = 0, frames = 0;
      while (frames < 48000 * 3) {
        const got = M._pt_render(h, 48000, FRAMES, out);
        if (got <= 0) break;
        const samples = new Float32Array(M.HEAPF32.buffer, out, got * 2);
        for (const s of samples) peak = Math.max(peak, Math.abs(s));
        frames += got;
      }
      M._free(out);
      detail = M.UTF8ToString(M._pt_describe(h)).split('\n').find((l) => l.startsWith('format\t'))?.slice(7) ?? '';
      M._pt_close(h);
      verdict = peak > 1e-3 ? 'full' : 'silent';
    }
  } catch (e) { detail = String(e); }
  console.log(JSON.stringify({ name, verdict, detail }));
}
