// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// A file's name turning into the tune's title, letter by letter, when the page has just read it (B80).
// The same rule as the app's `player/TitleMorph.kt`: a second, twenty signs a second, settling from the left.

export const MORPH_MS = 1000;
const SIGN_MS = 50, SIGNS = '0123456789ABCDEFHKNPRSTUXZ#$%&*+=<>?/', BROKEN_BY = .22, SETTLES_FROM = .22, SETTLES_BY = .94, SEEN = 32;

const clamp = (value) => Math.min(1, Math.max(0, value));
/** Scattered, and the same each time, so that a moment can be drawn and tested. */
function mix(a, b) {
  let h = (Math.imul(a, 374761393) + Math.imul(b, 668265263)) | 0;
  h = Math.imul(h ^ (h >>> 13), 1274126177);
  return (h ^ (h >>> 16)) & 0x7fffffff;
}
const hash = (text) => { let h = 0; for (let i = 0; i < text.length; i++) h = (Math.imul(h, 31) + text.charCodeAt(i)) | 0; return h; };
function settles(to, index) {
  const last = Math.min(to.length, SEEN) - 1;
  return last <= 0 ? SETTLES_BY : SETTLES_FROM + (SETTLES_BY - SETTLES_FROM) * Math.min(index, last) / last;
}

/** One moment, 0 to 1: the part of the title that has settled, and what still stands after it. */
export function morphFrame(from, to, progress) {
  if (progress >= 1 || from === to) return { settled: to, rest: '' };
  const at = Math.max(0, progress), name = hash(from);
  let count = 0;
  while (count < to.length && at >= settles(to, count)) count++;
  if (count > 0 && count < to.length && /[\ud800-\udbff]/.test(to[count - 1])) count--;
  const growth = clamp((at - BROKEN_BY) / (SETTLES_BY - BROKEN_BY));
  const length = Math.max(count, Math.round(from.length + (to.length - from.length) * growth));
  let rest = '';
  for (let i = count; i < length; i++) {
    const breaks = BROKEN_BY * (mix(i, name + 7) % 100) / 100;
    if (i < from.length && at < breaks) rest += from[i];
    else if (at >= BROKEN_BY && to[i] === ' ') rest += ' ';
    else rest += SIGNS[mix(i, name + 100 + Math.floor((Math.floor(at * MORPH_MS) + mix(i, name + 3) % SIGN_MS) / SIGN_MS)) % SIGNS.length];
  }
  return { settled: to.slice(0, count), rest };
}

/**
 * Plays the change over [node], whose text is [to] already: what is drawn comes from attributes, so whoever
 * reads the page -- a screen reader, a search -- has the title from the first moment.
 */
export function morphTitle(node, from, to, { view = globalThis, reduced = false } = {}) {
  if (reduced || !from || from === to || !view.requestAnimationFrame) return false;
  const token = {}; node._morph = token;
  node.style.setProperty('--morph-size', view.getComputedStyle(node).fontSize);
  let started = null;
  const step = (now) => {
    if (node._morph !== token) return;
    started ??= now;
    const progress = (now - started) / MORPH_MS;
    if (progress >= 1 || !node.isConnected || node.textContent !== to) { endMorph(node); return; }
    const { settled, rest } = morphFrame(from, to, progress);
    if (node.dataset.settled !== settled) node.dataset.settled = settled;
    if (node.dataset.rest !== rest) node.dataset.rest = rest;
    view.requestAnimationFrame(step);
  };
  node.dataset.settled = ''; node.dataset.rest = from; node.classList.add('morphing');
  view.requestAnimationFrame(step);
  return true;
}

export function endMorph(node) {
  node._morph = null; node.classList.remove('morphing'); node.style.removeProperty('--morph-size');
  delete node.dataset.settled; delete node.dataset.rest;
}
