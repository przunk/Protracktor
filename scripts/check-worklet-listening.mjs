// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
import assert from 'node:assert/strict';
globalThis.sampleRate = 48000;
let Processor;
globalThis.registerProcessor = (_name, constructor) => { Processor = constructor; };
globalThis.AudioWorkletProcessor = class { constructor() { this.port = { postMessage: () => {} }; } };
await import('../web/src/processor.js');
// Supply the decoder boundary directly; exercise the production audio callback and reply path.
const messages = [], processor = Object.create(Processor.prototype);
processor.port = { postMessage: (message) => messages.push(message) };
processor.scratchFrames = 0;
processor.handle = 1; processor.playing = true; processor.requestId = 17;
processor.engine = { HEAPF32: new Float32Array(1024), _malloc: () => 0, _pt_loudness_profile: () => 0,
  _pt_current_subsong: () => 0, _pt_position: () => 0.08, _pt_render: () => 1 };
const out = [[new Float32Array(128), new Float32Array(128)]];
processor.process([], out);
assert.deepEqual(messages.at(-1), { type: 'ended', seconds: 0.08, requestId: 17 }, 'a sub-poll short track must send its actual last position through the real EOF message');
assert.equal(processor.ended, true);
processor.process([], out); assert.equal(messages.filter((row) => row.type === 'ended').length, 1, 'EOF cannot be emitted twice');
let selected = false;
Object.assign(processor.engine, { _pt_position: () => selected ? 0 : 4.9,
  _pt_select_subsong: () => { selected = true; return 1; }, _pt_current_subsong: () => 1,
  _pt_set_normalization: () => {},
  _pt_duration: () => 60, _pt_describe: () => '', UTF8ToString: (text) => text });
processor.onMessage({ type: 'subsong', index: 1 });
assert.equal(messages.findLast((row) => row.type === 'subsong').previousSeconds, 4.9, 'the subsong reply carries the final old position before resetting it');

const steps = [];
Object.assign(processor.engine, {
  _pt_can_step_seek: () => 1,
  _pt_seek_step: (handle, seconds, frames) => {
    steps.push({ handle, seconds, frames });
    return seconds === 1 ? 1 : 0;
  },
  _pt_seek: () => assert.fail('USF seek must not run synchronously'),
  _pt_close: () => {},
});
processor.onMessage({ type: 'seek', seekId: 1, seconds: 66 });
assert.deepEqual(steps, [], 'receiving a seek never blocks on emulator work');
processor.process([], out);
processor.onMessage({ type: 'seek', seekId: 2, seconds: 1 });
processor.onMessage({ type: 'pause' });
processor.process([], out);
assert.deepEqual(steps.map(step => step.seconds), [66, 1]);
assert(steps.every(step => step.frames <= 1024));
assert.equal(messages.findLast(row => row.type === 'seeked').seekId, 2);
assert.equal(processor.playing, false);
processor.onMessage({ type: 'seek', seekId: 3, seconds: 66 });
processor.onMessage({ type: 'close' });
processor.process([], out);
assert.equal(steps.length, 2, 'closing retires the pending seek');
console.log('Final-position, subsong and interruptible seek worklet cases passed.');
