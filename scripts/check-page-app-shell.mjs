// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
import { after } from './fixtures/page-wait.mjs';
import { decoderOpenAfter } from './fixtures/page-playback.mjs';

/** The bar under the dock, the sheet behind More, what the dock says, its heart and its count: as in the app. */
export async function verify({ window, check }) {
  const { document } = window, api = window.__api, $ = (id) => document.getElementById(id);
  const until = async (predicate) => { for (let n = 0; n < 200; n++) { if (await predicate()) return true; await after(15); } return false; };
  const marked = () => [...document.querySelectorAll('#bottomnav [aria-current="page"]')].map((node) => node.id).join();
  const tracks = ['one', 'two', 'three'].map((name) => ({ url: `https://example.test/shell/${name}.mod`, name, file: `${name}.mod` }));
  await api.discardEdits(); api.clearPlaybackQueue();
  await api.storeNow.save({ id: 'shell', name: 'Shell', tracks: tracks.slice(0, 2) });
  await api.choosePlaylist('shell'); api.showPanel(null);

  check(marked() === 'nav-playlist' && $('bottomnav').closest('footer') && !$('bottomnav').hidden, 'the bar stands under the dock and marks the playlist');
  check([...document.querySelectorAll('.navitem')].every((node) => node.querySelector('svg') && node.textContent.trim()), 'every place on it has an icon and a name');
  $('tab-browse').click(); check(await until(() => marked() === 'tab-browse' && !$('browse').hidden), 'Browse is marked while it is open');
  $('nav-search').click(); check(await until(() => marked() === 'nav-search' && $('browsetitle').textContent === 'Search'), 'Search is its own place');
  $('tab-browse').click(); check(await until(() => marked() === 'tab-browse' && $('browsetitle').textContent === 'Browse'), 'and Browse from there is Browse at its top');

  $('nav-more').click(); check(!$('more').hidden && ['tab-pair', 'tab-paste', 'tab-settings'].every((id) => $('more').contains($(id))), 'More holds Pair, Paste and Settings');
  $('tab-paste').click(); check(await until(() => $('more').hidden && !$('paste').hidden), 'and opening one of them closes More');
  document.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
  check(await until(() => $('paste').hidden && !$('browse').hidden && marked() === 'tab-browse'), 'leaving it returns to the place it was opened over');
  $('nav-more').click(); document.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
  check($('more').hidden && !$('browse').hidden, 'Escape closes More alone');
  $('nav-playlist').click();

  // Notices, over the tune and in its place.
  api.showUndoNow('Removed one', () => {});
  check(!$('snackbar').hidden && $('snackbar').closest('.dock-summary') && $('nowcard').classList.contains('noticed') && !$('snackundo').hidden, 'a notice stands in the dock, over the tune');
  $('nav-more').click(); check(!$('snackbar').hidden, 'More leaves no place, so the notice stays'); $('more').hidden = true;
  $('tab-browse').click(); check($('snackbar').hidden && !$('nowcard').classList.contains('noticed'), 'going to another place ends it, and the tune is back');
  $('nav-playlist').click();
  api.showProblemNow('Could not'); check($('snackbar').classList.contains('problem'), 'what did not work is in the error colour');
  const push = (type, x, at) => { const event = new window.MouseEvent(type, { bubbles: true, clientX: x }); Object.defineProperty(event, 'pointerId', { value: 7 }); Object.defineProperty(event, 'timeStamp', { value: at }); $('snacktext').dispatchEvent(event); };
  Object.defineProperty($('snackbar'), 'offsetWidth', { value: 300, configurable: true });
  push('pointerdown', 0, 0); push('pointermove', 30, 400); push('pointerup', 30, 500); check(!$('snackbar').hidden && $('snackbar').style.transform === '', 'pushed a little, a notice comes back');
  push('pointerdown', 0, 0); push('pointermove', -120, 400); push('pointerup', -120, 500); check($('snackbar').hidden, 'pushed a quarter of its width either way, it goes');
  api.showProblemNow('Again'); check(!$('snackbar').classList.contains('whole'), 'the next one starts afresh'); api.hideUndoNow();

  // The heart: only for a tune the playlist has not, and it says it was added by itself.
  api.playFromBrowse([tracks[2]], 0); await until(() => api.actualNow()?.url === tracks[2].url);
  check(await until(() => !$('nowkeep').hidden), 'the heart is offered for a tune that is not on the playlist');
  $('nowkeep').click(); $('nowkeep').click();
  check(api.editorNow().order.tracks.filter((track) => track.url === tracks[2].url).length === 1 && $('nowkeep').classList.contains('burst') && $('nowkeep').getAttribute('aria-label') === 'Added',
    'pressed, twice too, it adds the tune once and says so');
  check($('snackbar').hidden, 'with no notice beside it');
  check(await until(() => $('nowkeep').hidden && !$('nowkeep').classList.contains('burst')), 'and goes once it has burst');
  await api.discardEdits(); check(await until(() => !$('nowkeep').hidden), 'the tune off the playlist again, the heart is back');

  check($('queue-count').hidden, 'nothing waits, nothing is counted');
  api.enqueueTrack(tracks[0]); api.enqueueTrack(tracks[1]);
  check(!$('queue-count').hidden && $('queue-count').textContent === '2' && $('showqueue').getAttribute('aria-description') === '2 waiting', 'the Queue button counts what was added by hand');
  api.clearPlaybackQueue(); check($('queue-count').hidden, 'and stops when it is cleared'); api.hideUndoNow();

  // A title just read turns into itself from the file's name; one already known is simply there (B80).
  const fresh = { url: 'https://example.test/shell/elysium.mod', name: 'elysium.mod', file: 'elysium.mod' };
  await decoderOpenAfter(window, () => api.playFromBrowse([fresh], 0));
  check($('title').textContent === 'elysium', 'an unknown tune is called by its file, without the format');
  const opened = () => api.onWorklet({ type: 'opened', requestId: window.__toWorklet.filter((message) => message.type === 'open').at(-1)?.requestId,
    describe: 'title\tElysium (remix)', subsongs: 1, current: 0, duration: 187, rate: 44100, canSeek: true });
  opened();
  check($('title').textContent === 'Elysium (remix)' && $('title').classList.contains('morphing'), 'its title is there at once, and is drawn turning into itself');
  check(await until(() => !$('title').classList.contains('morphing')) && !$('title').dataset.rest, 'and a second later nothing of that is left');
  check(await until(async () => (await window.__played.recent()).some((row) => row.url === fresh.url)), 'History keeps the title');
  await after(120);
  await decoderOpenAfter(window, () => api.playFromBrowse([fresh], 0));
  check($('title').textContent === 'Elysium (remix)', 'played again, its title is there before the file is opened');
  opened(); check(!$('title').classList.contains('morphing'), 'and a known title does not play the change again');
  await api.storeNow.save({ id: 'shell-2', name: 'Shell 2', tracks: [fresh] }); await api.choosePlaylist('shell-2'); api.showPanel(null);
  const row = document.querySelector('#queue li.track');
  check(await until(() => row.isConnected ? row.querySelector('.length').textContent === '3:07' : document.querySelector('#queue .length')?.textContent === '3:07'), 'a tune heard here has its length in every list');
  check($('count').textContent.replace(/\s+/g, ' ') === '1 track · 3 min', 'and the playlist says how long it lasts');
}
