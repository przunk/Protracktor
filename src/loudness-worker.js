// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
import EngineModule from '../vendor/engine.mjs';
import { withDecoderInput } from './decoder-input.js';

/** One separate decoder, through the same native analysis helper Android calls. */
export function analyseLoudness(engine, input) {
  const { subsong, width } = input;
  const output = engine._malloc(40);
  if (!output) return null;
  try {
    return withDecoderInput(engine, input, (bytes, length, name, files, fileLength) => {
      if (!engine._pt_measure_loudness(bytes, length, name, subsong, width, output, files, fileLength)) return null;
      return [...new Float64Array(engine.HEAPU8.buffer, output, 5)];
    });
  } finally {
    engine._free(output);
  }
}

export function createLoudnessAnalyser(factory = EngineModule) {
  let engine = null;
  return async (request) => {
    engine ??= Promise.resolve().then(() => factory({ wasmBinary: request.wasmBinary, locateFile: (path) => path }))
      .catch((error) => { engine = null; throw error; });
    return analyseLoudness(await engine, request);
  };
}

if (typeof WorkerGlobalScope !== 'undefined' && globalThis instanceof WorkerGlobalScope) {
  const analyse = createLoudnessAnalyser();
  globalThis.onmessage = async ({ data }) => {
    try { globalThis.postMessage({ id: data.id, values: await analyse(data) }); }
    catch { globalThis.postMessage({ id: data.id, values: null }); }
  };
}
