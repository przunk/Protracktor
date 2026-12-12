// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

/** The AudioWorklet scope has no TextEncoder. */
function utf8(text) {
  const bytes = [];
  for (const character of text) {
    const code = character.codePointAt(0);
    if (code < 0x80) bytes.push(code);
    else if (code < 0x800) bytes.push(0xc0 | (code >> 6), 0x80 | (code & 63));
    else if (code < 0x10000) bytes.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
    else bytes.push(0xf0 | (code >> 18), 0x80 | ((code >> 12) & 63), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
  }
  return Uint8Array.from(bytes);
}

export function withDecoderInput(engine, { bytes, name = '', companions = [] }, call) {
  const data = new Uint8Array(bytes);
  const label = utf8(`${name ?? ''}\0`);
  const files = companions.map(([name, data]) => [utf8(name), new Uint8Array(data)]);
  const fileSize = files.reduce((total, [name, data]) => total + 8 + name.length + data.length, 0);
  const pointer = engine._malloc(data.length + label.length + fileSize);
  if (!pointer) throw new Error('there is no memory for the track');
  try {
    const memory = engine.HEAPU8;
    const namePointer = pointer + data.length;
    const filePointer = namePointer + label.length;
    memory.set(data, pointer);
    memory.set(label, namePointer);
    const view = new DataView(memory.buffer);
    let offset = filePointer;
    for (const [name, data] of files) {
      view.setUint32(offset, name.length, true);
      view.setUint32(offset + 4, data.length, true);
      offset += 8;
      memory.set(name, offset);
      offset += name.length;
      memory.set(data, offset);
      offset += data.length;
    }
    return call(pointer, data.length, namePointer, filePointer, fileSize);
  } finally {
    engine._free(pointer);
  }
}

export function openDecoder(engine, input) {
  return withDecoderInput(engine, input, (...args) => engine._pt_open(...args));
}
