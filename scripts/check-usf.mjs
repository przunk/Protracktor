// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { basename } from 'node:path';
import createEngine from '../web/vendor/engine.mjs';
import { openDecoder } from '../web/src/decoder-input.js';
import { analyseLoudness } from '../web/src/loudness-worker.js';
import { cachedUsfDependencies, fetchUsfCompanions, hasUsfLibraries, MAX_LIBRARY_BYTES, UsfLibraryTooLarge, usfLibraryNames } from '../web/src/usf-companions.js';
import { MusicReadLimit } from '../web/src/music-download.js';
import { usfTone } from './fixtures/usf-tone.mjs';

function usf(tags = '', section = Buffer.alloc(0)) {
  const header = Buffer.alloc(16);
  header.write('PSF!');
  header.writeUInt32LE(section.length, 4);
  return Buffer.concat([header, section, Buffer.from('[TAG]' + tags)]);
}

const root = 'https://modland.com/pub/modules/Ultra64%20Sound%20Format/Game/track.miniusf?ref=1';
const base = new URL('./', root);
const track = usf('_lib=Base #1.usflib\r_lib2=ending.usflib\r');
const library = usf('_lib=nested.usflib\n');
const ending = usf('_lib=Base #1.usflib\n');
const files = new Map([
  [new URL('Base%20%231.usflib', base).href, library],
  [new URL('ending.usflib', base).href, ending],
]);
const requested = [];
const companions = await fetchUsfCompanions(track, root, (url) => {
  requested.push(url);
  return files.get(url);
});
assert.deepEqual(requested, [...files.keys(), new URL('nested.usflib', base).href]);
assert.deepEqual(companions.map(([name]) => name), ['Base #1.usflib', 'ending.usflib']);
assert.deepEqual(usfLibraryNames(usf('_LIB=../elsewhere.usflib')), []);
assert.deepEqual(usfLibraryNames(usf('_lib=https://example.com/audio.usflib')), []);
assert.deepEqual(usfLibraryNames(Buffer.from('PSF')), []);
const controller = new AbortController();
controller.abort();
await assert.rejects(fetchUsfCompanions(track, root, () => assert.fail('requested after abort'), {
  signal: controller.signal,
}), { name: 'AbortError' });
console.log('  ✓ USF references resolve encoded same-directory URLs, with bounded traversal and cancellation');

const first = new URL('first.miniusf', base).href;
const second = new URL('second.miniusf', base).href;
const shared = new URL('shared.usflib', base).href;
const sharedTrack = usf('_lib=shared.usflib');
const retained = new Map([[first, sharedTrack], [second, sharedTrack], [shared, usf()]]);
const readCached = address => retained.get(address);
assert.deepEqual(await cachedUsfDependencies(first, readCached), [shared]);
assert.deepEqual(await cachedUsfDependencies(second, readCached), [shared]);
assert.equal(hasUsfLibraries(sharedTrack, [['shared.usflib', usf()]]), true);
assert.equal(hasUsfLibraries(sharedTrack, [['shared.usflib', sharedTrack]]), false);
retained.delete(shared);
assert.equal(await cachedUsfDependencies(first, readCached), null);
assert.equal(await cachedUsfDependencies(second, readCached), null);
assert.equal(hasUsfLibraries(sharedTrack, []), false);
const caps = [];
await assert.rejects(fetchUsfCompanions(track, root, (_url, { maxBytes }) => {
  caps.push(maxBytes);
  if (caps.length === 2) throw new MusicReadLimit();
  return library;
}), { name: UsfLibraryTooLarge.name, file: 'ending.usflib' });
assert.deepEqual(caps, [MAX_LIBRARY_BYTES, MAX_LIBRARY_BYTES - library.byteLength]);
console.log('  ✓ Shared libraries control both offline claims and the remaining byte budget');

const engine = await createEngine();
const error = () => engine.UTF8ToString(engine._pt_last_error());
const refusal = (bytes, companions, message) => {
  assert.equal(openDecoder(engine, { bytes, name: 'track.miniusf', companions }), 0);
  assert.match(error(), message);
};
assert.match(engine.UTF8ToString(engine._pt_backends()), /(?:^|;)usf:/);
refusal(track, [], /missing USF library: Base #1\.usflib/);
refusal(track, companions, /missing USF library: nested\.usflib/);
refusal(usf('_lib=track.miniusf'), [['track.miniusf', library]], /cyclic/);
refusal(usf('_lib=../track.usflib'), [], /invalid USF library name/);
const invalidPatch = Buffer.alloc(16);
invalidPatch.write('SR64');
invalidPatch.writeUInt32LE(32, 4);
refusal(usf('', invalidPatch), [], /invalid USF patch range/);
console.log('  ✓ WASM refuses missing, cyclic and invalid inputs with the decoder’s reason');

// Optional real Modland fixtures, kept outside the repository. Pass a track followed by its libraries.
const [trackFile, ...libraries] = process.argv.length > 2 ? process.argv.slice(2)
  : process.env.PROTRACKTOR_USF_FIXTURE_DIR
    ? ['002 - main title.miniusf', 'bk64.usflib'].map(name => `${process.env.PROTRACKTOR_USF_FIXTURE_DIR}/${name}`)
    : [];
function verifyPlayback(input) {
  const handle = openDecoder(engine, input);
  assert(handle, error());
  const blockFrames = 1024, rate = 48000;
  const scratch = engine._malloc(blockFrames * 8);
  try {
    const duration = engine._pt_duration(handle);
    assert(duration > 0);
    assert.match(engine.UTF8ToString(engine._pt_describe(handle)), /format\tNintendo 64 \(USF\)/);
    let peak = 0;
    for (let i = 0; i < 48; i++) {
      assert.equal(engine._pt_render(handle, rate, blockFrames, scratch), blockFrames, error());
      const pcm = new Float32Array(engine.HEAPU8.buffer, scratch, blockFrames * 2);
      for (const sample of pcm) {
        assert(Number.isFinite(sample));
        peak = Math.max(peak, Math.abs(sample));
      }
    }
    assert(peak > 0.01);
    engine._pt_seek(handle, 0.5);
    assert(Math.abs(engine._pt_position(handle) - 0.5) < 0.001);
    assert.equal(engine._pt_can_step_seek(handle), 1);
    assert.equal(engine._pt_seek_step(handle, duration - 0.01, blockFrames), 0);
    assert(engine._pt_position(handle) < 1);
    let remainingSteps = Math.ceil(duration * rate / blockFrames) + 1;
    for (let result; (result = engine._pt_seek_step(handle, duration - 0.01, blockFrames)) !== 1;) {
      assert.equal(result, 0, error());
      assert(--remainingSteps > 0);
    }
    const tail = engine._pt_render(handle, rate, blockFrames, scratch);
    assert(tail > 0 && tail < blockFrames);
    assert.equal(engine._pt_render(handle, rate, blockFrames, scratch), 0);
    const loudness = analyseLoudness(engine, { ...input, subsong: 0, width: 100 });
    assert(loudness?.[0] > 0 && loudness[2] > 0);
    console.log(`  ✓ ${input.name} renders audible PCM, seeks, ends at ${duration}s and measures loudness`);
  } finally {
    engine._free(scratch);
    engine._pt_close(handle);
  }
}

verifyPlayback(usfTone());
if (trackFile) verifyPlayback({
  bytes: readFileSync(trackFile), name: basename(trackFile),
  companions: libraries.map((path) => [basename(path), readFileSync(path)]),
});
