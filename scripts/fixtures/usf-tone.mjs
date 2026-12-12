// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

const word = (value) => {
  const bytes = Buffer.alloc(4);
  bytes.writeUInt32LE(value);
  return bytes;
};

function usfFile(tags, ...patches) {
  const section = patches.length ? Buffer.concat([
    word(0), // No ROM. The save state contains the program and samples.
    Buffer.from('SR64'),
    ...patches.flatMap(([offset, data]) => [word(data.length), word(offset), data]),
    word(0),
  ]) : Buffer.alloc(0);
  return Buffer.concat([Buffer.from('PSF!'), word(section.length), Buffer.alloc(8), section, Buffer.from(`[TAG]${tags}\n`)]);
}

/** An original two-second test tone, with no game ROM or third-party audio. */
export function usfTone() {
  const rdramOffset = 0x75c;
  const state = Buffer.alloc(rdramOffset);
  state.writeUInt32LE(0x23d8a6c8, 0); // Project64 state signature.
  state.writeUInt32LE(0x400000, 4); // 4 MiB RDRAM.
  state.writeUInt32LE(1000000, 0x48); // VI timer.
  state.writeUInt32LE(0x80001000, 0x4c); // Initial program counter in RDRAM.
  state.writeUInt32LE(1000000, 0x27c); // CP0 Compare.
  state.writeUInt32LE(0x34000000, 0x280); // CP0 Status.
  state.writeUInt32LE(525, 0x400); // VI vertical sync.

  // The R4300 repeatedly sends the same stereo PCM buffer to the Audio Interface.
  const program = Buffer.concat([
    word(0x3c08a450), // lui t0, 0xa450   (Audio Interface registers)
    word(0x24091000), // addiu t1, zero, 4096
    word(0x240a2000), // addiu t2, zero, 8192
    word(0xad0a0000), // sw t2, 0(t0)    (DMA address)
    word(0x08000403), // j 0x8000100c
    word(0xad090004), // sw t1, 4(t0)    (DMA length, in the branch delay slot)
  ]);
  const samples = Buffer.alloc(4096);
  for (let frame = 0; frame < 1024; frame++) {
    const sample = Math.round(Math.sin(2 * Math.PI * 10 * frame / 1024) * 12000);
    samples.writeInt16LE(sample, frame * 4);
    samples.writeInt16LE(sample, frame * 4 + 2);
  }
  const name = 'tone.miniusf', library = 'tone.usflib';
  const bytes = usfFile(`_lib=${library}\ntitle=Test tone\nlength=0:02.00`);
  const libraryBytes = usfFile('', [0, state], [rdramOffset + 0x1000, program], [rdramOffset + 0x2000, samples]);
  return { name, bytes, companions: [[library, libraryBytes]] };
}
