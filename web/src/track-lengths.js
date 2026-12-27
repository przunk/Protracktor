// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

const KEY = 'protracktor.lengths', KEPT = 4000;

/**
 * How long the tunes heard here are, by address, for the lists to say (B77): what the decoder or HVSC's
 * lengths told when a tune was opened, never the length the page stops an endless one at.
 *
 * The browser's small storage and not its database: a few numbers read at once with the first list. The
 * oldest go when there are more than KEPT; a browser that refuses to store keeps them for the visit.
 */
export class TrackLengths {
  #known = new Map();
  constructor(storage) {
    this.storage = storage;
    try {
      for (const [url, seconds] of JSON.parse(storage?.getItem(KEY) ?? '[]')) if (seconds > 0) this.#known.set(url, seconds);
    } catch { /* somebody else's, or cut short: as if nothing were known */ }
  }
  of(url) { return this.#known.get(url) ?? 0; }
  /** Answers whether anything new was learned. */
  learn(url, seconds) {
    const rounded = Math.round(seconds * 10) / 10;
    if (!url || !(rounded > 0) || !Number.isFinite(rounded) || this.#known.get(url) === rounded) return false;
    this.#known.delete(url); this.#known.set(url, rounded);
    while (this.#known.size > KEPT) this.#known.delete(this.#known.keys().next().value);
    try { this.storage?.setItem(KEY, JSON.stringify([...this.#known])); } catch { /* full or refused */ }
    return true;
  }
}
