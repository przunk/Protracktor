// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// What a row says of a tune, by the app's rules: `player/TrackRowText.kt`, `SupportedFormats.titleFrom`
// and `labelFor` (B76, B83, B86). `docs/rules/track-row-cases.tsv` holds the two to one answer.
//
// Nothing here touches the page: the table of formats and the tunes come in, words go out.

import { foldText, searchTerms } from './rules.js';

const endOf = (name) => { const at = name.lastIndexOf('.'); return at < 0 ? '' : name.slice(at + 1).toLowerCase(); };
const frontOf = (name) => { const at = name.indexOf('.'); return at < 0 ? '' : name.slice(0, at).toLowerCase(); };

/** A short label for what a file is: `SAP`, `MOD`, from either end of its name. */
export function labelFor(table, fileName) {
  const name = String(fileName ?? ''), end = endOf(name), front = frontOf(name);
  if (end && table?.extensions.has(end)) return end.toUpperCase();
  if (front && (table?.prefixes.has(front) || table?.cataloguePrefixes.has(front))) return front.toUpperCase();
  return end.toUpperCase();
}

/** What a tune is called when its file gives no title: the file's name without its format. */
export function titleFrom(table, fileName) {
  const name = String(fileName ?? '');
  if (!table) return name;
  let title = name;
  if (table.extensions.has(endOf(name))) {
    title = name.slice(0, name.lastIndexOf('.'));
    // Only these two: in `ice.98k.mod` the ice is the tune's.
    if (['mod', 'med'].includes(frontOf(title))) title = title.slice(title.indexOf('.') + 1) || title;
  } else if (table.prefixes.has(frontOf(name))) title = name.slice(name.indexOf('.') + 1);
  return title.trim() || name;
}

const join = (...parts) => {
  const said = new Set();
  return parts.map((part) => String(part ?? '').trim()).filter((part) => {
    const key = part.toLowerCase();
    if (!part || said.has(key)) return false;
    said.add(key); return true;
  }).join(' \u00b7 ');
};

/** Whether [words] need the file's name to be found on a row that shows [title] and [line]. */
function foundByFile(words, { title, file }, line) {
  if (!words.length) return false;
  const seen = foldText(`${title}\n${line}`);
  const missing = words.filter((word) => !seen.includes(word));
  return missing.length > 0 && missing.every((word) => foldText(file).includes(word));
}

/**
 * One line for each of [rows] of a mixed list -- `Macros · PT3 · Modland` -- where a row is
 * `{ id, title, file, author, format, place, path }`. Rows that would look the same name their file first,
 * and rows whose files have one name too say the whole place; a row [query] found by its file's name
 * alone names it as well.
 */
export function rowLines(rows, query = '') {
  const short = rows.map((row) => join(row.author, row.format, row.place));
  const groups = new Map();
  rows.forEach((row, i) => {
    const key = `${row.title}\u0000${short[i]}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(i);
  });
  const named = new Set(), whole = new Set(), words = searchTerms(query);
  for (const alike of groups.values()) {
    if (new Set(alike.map((i) => rows[i].id)).size < 2) continue;
    for (const i of alike) {
      const same = alike.filter((j) => rows[j].file === rows[i].file);
      (new Set(same.map((j) => rows[j].id)).size > 1 ? whole : named).add(i);
    }
  }
  return rows.map((row, i) => whole.has(i) ? join(row.author, `${row.path.replace(/\/+$/, '')}/${row.file}`)
    : named.has(i) || foundByFile(words, row, short[i]) ? join(row.file, short[i]) : short[i]);
}

/** Of Browse's and Search's rows, whose second line is their [path], those that have to name the file too. */
export function needFileName(rows, query = '') {
  const groups = new Map();
  for (const row of rows) {
    const key = `${row.title}\u0000${row.path}`;
    if (!groups.has(key)) groups.set(key, new Set());
    groups.get(key).add(row.id);
  }
  const words = searchTerms(query);
  return new Set(rows.filter((row) => groups.get(`${row.title}\u0000${row.path}`).size > 1 || foundByFile(words, row, row.path))
    .map((row) => row.id));
}

/** How long a list lasts as far as its rows know: a sum of what is known, the rest counted, never estimated. */
export function listTotal(seconds) {
  const known = seconds.filter((value) => value > 0);
  const sum = known.reduce((a, b) => a + b, 0), minutes = Math.floor((sum + 30) / 60);
  return { shown: sum > 0, seconds: Math.floor(sum), underAMinute: sum < 60, hours: Math.floor(minutes / 60), minutes: minutes % 60,
    untimed: seconds.length - known.length };
}
