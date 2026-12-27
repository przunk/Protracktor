// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
// What the page's rows say of a tune, against the cases the app answers and the app's own examples.
import fs from 'node:fs';
import { parseFormats } from '../web/src/catalogue.js';
import { titleFrom, labelFor, rowLines, needFileName, listTotal } from '../web/src/track-row-text.js';
import { morphFrame } from '../web/src/title-morph.js';
import { TrackLengths } from '../web/src/track-lengths.js';

let failed = 0, passed = 0;
const check = (ok, what) => { if (ok) passed++; else { failed++; console.log(`  ✗ ${what}`); } };
const table = parseFormats(fs.readFileSync(new URL('../web/src/formats.tsv', import.meta.url), 'utf8'));
const cases = fs.readFileSync(new URL('../docs/rules/track-name-cases.tsv', import.meta.url), 'utf8').split('\n').filter((line) => line && !line.startsWith('#'));
check(cases.length > 5, 'the shared file holds cases');
for (const line of cases) {
  const [file, called, label] = line.split('\t');
  check(titleFrom(table, file) === called, `${file} is called "${called}", not "${titleFrom(table, file)}"`);
  check(labelFor(table, file) === label, `${file} is labelled "${label}", not "${labelFor(table, file)}"`);
}
check(titleFrom(null, 'time.xm') === 'time.xm', 'before the table of formats is here a name stays whole');

const row = (id, title, file, author = 'Abe', path = 'Modland/Fasttracker 2/Abe') => ({ id, title, file, author, path, place: 'Modland', format: labelFor(table, file) });
check(rowLines([row('1', 'Time', 'time.xm')])[0] === 'Abe · XM · Modland', 'who, on what, from where');
check(rowLines([row('1', 'Time', 'time.xm', 'Modland')])[0] === 'Modland · XM', 'nothing is said twice');
check(rowLines([row('1', 'time', 'time.xm'), row('2', 'time', 'time2.xm')]).join('|') === 'time.xm · Abe · XM · Modland|time2.xm · Abe · XM · Modland', 'two that would look the same name their files, first');
check(rowLines([row('1', 'time', 'time.xm', 'Abe', 'Modland/A'), row('2', 'time', 'time.xm', 'Abe', 'Modland/B')]).join('|') === 'Abe · Modland/A/time.xm|Abe · Modland/B/time.xm', 'and two with one name say the whole place');
check(rowLines([row('1', 'time', 'time.xm'), row('1', 'time', 'time.xm')])[0] === 'Abe · XM · Modland', 'the same file twice is left alone');
check(rowLines([row('1', 'Klisje', 'klisje_final.xm')], 'final')[0].startsWith('klisje_final.xm'), 'a row found by its file says so');
check(needFileName([row('1', 'Klisje', 'a.xm'), row('2', 'Time', 'b.xm')]).size === 0, "Browse names no file it need not");
check([...needFileName([row('1', 'Klisje', 'a.xm'), row('2', 'Klisje', 'b.xm')])].join() === '1,2', 'and both of two alike');

check(!listTotal([0, 0]).shown && listTotal([100, 0, 3500]).untimed === 1, 'a total counts what it leaves out');
check(listTotal([3600, 125]).hours === 1 && listTotal([3600, 125]).minutes === 2 && listTotal([12]).underAMinute, 'in hours, minutes, or seconds alone');

const kept = new Map(), storage = { getItem: (key) => kept.get(key) ?? null, setItem: (key, value) => kept.set(key, value) };
const lengths = new TrackLengths(storage);
check(lengths.learn('u', 12.34) && !lengths.learn('u', 12.34) && !lengths.learn('u', 0) && !lengths.learn('', 5), 'a length is learned once, and nothing is not one');
check(new TrackLengths(storage).of('u') === 12.3, 'and known at the next visit');
for (let i = 0; i < 4100; i++) lengths.learn(`n${i}`, i + 1);
check(lengths.of('u') === 0 && lengths.of('n4099') === 4100 && JSON.parse(kept.get('protracktor.lengths')).length === 4000, 'the oldest make room');
kept.set('protracktor.lengths', '{broken'); check(new TrackLengths(storage).of('n4099') === 0, 'a broken memory is an empty one');
const refusing = new TrackLengths({ getItem() { throw Error('no'); }, setItem() { throw Error('no'); } });
check(refusing.learn('u', 9) && refusing.of('u') === 9, 'a browser that will not store still remembers for the visit');

const whole = (at) => { const { settled, rest } = morphFrame('elysium.mod', 'Elysium (remix)', at); return settled + rest; };
check(whole(0).length === 11 && whole(1) === 'Elysium (remix)' && morphFrame('a', 'b', 1).rest === '', 'a morph starts from the file name and ends at the title');
let last = 0, grows = true; for (let i = 0; i <= 100; i++) { const { settled } = morphFrame('elysium.mod', 'Elysium (remix)', i / 100); grows &&= settled.length >= last && 'Elysium (remix)'.startsWith(settled); last = settled.length; }
check(grows && whole(.5) === whole(.5) && whole(.5) !== whole(.6), 'the title settles from the left and never goes back, over signs that change');

console.log(failed ? `❌ ${failed} failed` : `✓ ${passed} checks of the rows' words passed`);
process.exit(failed ? 1 : 0);
