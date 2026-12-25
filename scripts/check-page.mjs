// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// The page, loaded and driven without a browser.
//
// **The web half had no test of any kind**, and the agent writing it cannot open a browser — which
// is a bad combination for a screen somebody else has to judge. This does what a probe does for a
// decoder: runs the real thing against real input and checks something specific came out.
//
// What it cannot do is see. It catches a script that throws on load, an element the script reaches
// for and the markup does not have, a queue that arrives and does not appear, and a control that
// stays disabled when it should not. It says nothing about whether the result looks like the app.
//
//   node scripts/check-page.mjs

import fs from 'fs';
import { webcrypto } from 'node:crypto';
import path from 'path';
import { zipFixture } from './fixtures/zip.mjs';
import { decoderOpenAfter } from './fixtures/page-playback.mjs';
import { JSDOM } from './../web/node_modules/jsdom/lib/api.js';

const failures = [];
const ok = (what) => console.log(`  ✓ ${what}`);
const check = (condition, what) => {
  if (condition) ok(what);
  else { failures.push(what); console.log(`  ✗ ${what}`); }
};

const html = fs.readFileSync('web/src/index.html', 'utf8');
const dom = new JSDOM(html, {
  url: 'http://localhost:8173/src/',
  runScripts: 'outside-only',
  pretendToBeVisual: true,
});
const { window } = dom;
// Canvas/font rasterization is outside jsdom. The artwork arithmetic/drawing contract has its own checks.
window.HTMLCanvasElement.prototype.getContext = () => ({
  fillRect() {}, fillText() {},
  measureText() { return { width: 100, actualBoundingBoxLeft: 50, actualBoundingBoxRight: 50,
    actualBoundingBoxAscent: 100, actualBoundingBoxDescent: 0 }; },
});
window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,host-rendering-adapter';
window.__browserErrors = [];
dom.virtualConsole.on('jsdomError', (error) => window.__browserErrors.push(error));

// The engine, the audio device and the network are not what this checks, so they are stubbed
// exactly as far as the page touches them.
window.qrcode = () => ({ addData() {}, make() {}, createTableTag: () => '<table></table>', createSvgTag: () => '<svg></svg>' });
window.AudioContext = class extends window.EventTarget {
  constructor() { super(); this.state = 'suspended'; this.audioWorklet = { addModule: async () => {} }; }
  // Refused while `__audioBlocked` is set: a browser will not resume audio without a click on the
  // page, and a link opened from another app has had none.
  async resume() { if (!window.__audioBlocked) this.state = 'running'; }
  get destination() { return {}; }
  get currentTime() { return 0; }
  // The page routes the worklet through a gain for its volume slider. Stubbed far enough to be
  // set and connected, which is all the page does with it.
  createGain() { return { gain: { value: 1, setTargetAtTime() {} }, connect() {} }; }
};
// Recorded rather than dropped: several checks below are about *what the page tells the worklet*,
// which is the only observable a page has for a decision it made.
window.__toWorklet = [];
window.AudioWorkletNode = class {
  constructor(_context, _name, options) {
    window.__workletOptions = options;
    this.port = {
      onmessage: null,
      // **`structuredClone` with the transfer list, not a push.** A real `MessagePort` detaches
      // everything it is handed, and a stub that quietly does not is a stub that cannot see the
      // defect in `docs/review-round-8.md` R1 -- the page handing away the queue's own bytes. The
      // first version of this check passed with and without the fix, which is the play-glyph
      // lesson again: a check that reads the wrong thing is worse than no check.
      postMessage: (message, transfer) => window.__toWorklet.push(
        transfer ? structuredClone(message, { transfer }) : message,
      ),
    };
    window.__workletPort = this.port;
  }
  connect() {}
};
// jsdom serves this page from http://localhost, which the real page treats as secure; the flag is
// not set in jsdom, so it is set here rather than weakening the check the page makes.
Object.defineProperty(window, 'isSecureContext', { value: true, configurable: true });
// The operating system's media controls, recorded rather than performed.
const handlers = {};
window.__mediaHandlers = handlers;
window.__mediaPositions = [];
let metadata = null;
window.MediaMetadata = class { constructor(fields) { Object.assign(this, fields); } };
window.navigator.mediaSession = {
  playbackState: 'none',
  setPositionState(value) { window.__mediaPositions.push(structuredClone(value)); },
  set metadata(value) { metadata = value; },
  get metadata() { return metadata; },
  setActionHandler(name, fn) { handlers[name] = fn; },
};

const posted = [];
let holdTrackFetch = false;
const heldTrackFetches = new Map();
const releaseHeldTrackFetch = (url) => { const release = heldTrackFetches.get(url); heldTrackFetches.delete(url); release?.(); };
const reachPageState = async (predicate) => { for (let n = 0; n < 300; n++) { if (await predicate()) return true; await new Promise((done) => setTimeout(done, 10)); } return false; };
window.fetch = async (url, options) => {
  const u = String(url);
  if (u.endsWith('/pair/host') && window.__staticHost) return { ok: false, status: 404, json: async () => { throw new SyntaxError('not JSON'); } };
  if (u.endsWith('/pair/host')) return { ok: true, json: async () => ({ base: 'https://example.test' }) };
  if (u.includes('/next?')) return new Promise(() => {});   // a poll that never answers
  if (u.endsWith('engine.wasm')) return { ok: true, arrayBuffer: async () => new ArrayBuffer(8) };
  // songdb's metadata (W5), as a test writes it; no body stream, so the page reads it whole.
  if (u.endsWith('/metadata.tsv')) {
    const bytes = new TextEncoder().encode(window.__songdbTsv ?? '');
    return { ok: true, headers: { get: () => String(bytes.length) }, arrayBuffer: async () => bytes.buffer };
  }
  // What the page shows about itself (W4), off disk where the staging takes it from.
  if (u.endsWith('vendor/notices/sources.tsv')) return { ok: true, text: async () => fs.readFileSync('app/notices/sources.tsv', 'utf8') };
  if (u.endsWith('vendor/notices/components.tsv')) return { ok: true, text: async () => fs.readFileSync('app/notices/components.tsv', 'utf8') };
  if (u.endsWith('vendor/legal/privacy-policy.md')) return { ok: true, text: async () => fs.readFileSync('store/privacy-policy.md', 'utf8') };
  if (u.includes('vendor/notices/')) return { ok: true, text: async () => `licence text of ${u.slice(u.lastIndexOf('/') + 1)}` };
  // The real list, off disk: the page reads it at load, and a stub of it would test nothing.
  if (u.endsWith('formats.tsv')) return { ok: true, text: async () => fs.readFileSync('web/src/formats.tsv', 'utf8') };
  // ASMA's archive, answering ranges as asma.atari.org does -- or ignoring them, as a server may.
  if (u === 'https://asma.atari.org/asmadb/asma.zip') {
    const zip = window.__asmaZip;
    const range = options?.headers?.Range;
    const copy = (b) => b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);
    const headers = { get: (name) => (name.toLowerCase() === 'content-length' ? String(zip.length) : null) };
    if (options?.method === 'HEAD') return { ok: true, status: 200, headers };
    // **What the real server does to a browser**: a range the browser must ask about first -- the
    // suffix form, or any range where it safelists none -- is refused, because asma.atari.org
    // answers the question without `Access-Control-Allow-Headers`. curl never asks, so it passes
    // there and fails in a browser.
    if (range && (range.startsWith('bytes=-') || window.__asmaNoSafeRange)) throw new TypeError('Failed to fetch');
    if (!range || window.__asmaIgnoreRange) return { ok: true, status: 200, headers, arrayBuffer: async () => copy(zip) };
    window.__asmaRanges.push(range);
    const [, from, to] = /^bytes=(\d*)-(\d*)$/.exec(range);
    const slice = from === '' ? zip.subarray(Math.max(0, zip.length - Number(to))) : zip.subarray(Number(from), Number(to) + 1);
    return { ok: true, status: 206, arrayBuffer: async () => copy(slice) };
  }
  posted.push(u);
  if (holdTrackFetch) {
    // A download that never finishes, so the press that calls one off can be tested at all.
    return new Promise((resolve, reject) => {
      heldTrackFetches.set(u, () => resolve({ ok: true, arrayBuffer: async () => new ArrayBuffer(64) }));
      options?.signal?.addEventListener('abort', () => {
        const error = new Error('aborted');
        error.name = 'AbortError';
        reject(error);
      });
    });
  }
  return { ok: true, arrayBuffer: async () => new ArrayBuffer(64) };
};

// **`rules.js` is inlined rather than stripped.** Everything else the page imports is a browser's
// business, but the rules are the page's own code -- dropping the import would leave the functions
// undefined and the checks would test a page that cannot run, which is the failure this harness has
// already shipped once (the worklet stub that ignored transfers, `docs/review-round-8.md` R1).
// A real IndexedDB, because jsdom has none and the page's playlists are the point of S2. The
// package is a dependency of `web/`, like jsdom, and for the same reason: a stub of storage would
// let a broken store pass.
// By path, the way jsdom is imported above: the package lives in `web/node_modules` and this
// script runs from the repository root.
await import('./../web/node_modules/fake-indexeddb/auto/index.mjs');
globalThis.indexedDB = indexedDB;
window.indexedDB = indexedDB;
// Read by key range: the page's search asks for every title shard by prefix.
window.IDBKeyRange = IDBKeyRange;
// And a Modland address escapes a name byte by byte, as the phone's URLEncoder does.
window.TextEncoder ??= TextEncoder;
// And ASMA's list names its files in bytes, read back with a decoder.
window.TextDecoder ??= TextDecoder;
// Links are deflated and inflated through streams, as a browser does it.
window.CompressionStream ??= CompressionStream;
window.DecompressionStream ??= DecompressionStream;
window.Response ??= Response;
// jsdom has URL parsing but no object-URL registry; timers must still have browser-shaped cleanup.
let nextObjectUrl = 0;
const objectUrls = new Map();
window.URL.createObjectURL ??= (blob) => { const url = `blob:http://localhost:8173/${++nextObjectUrl}`; objectUrls.set(url, blob); return url; };
window.URL.revokeObjectURL ??= (url) => objectUrls.delete(url);
if (!window.crypto.subtle) Object.defineProperty(window.crypto, 'subtle', { value: webcrypto.subtle });
window.navigator.storage ??= { persist: async () => true, persisted: async () => true,
                               estimate: async () => ({ usage: 1_000_000, quota: 500_000_000_000 }) };
// The legacy adapter shares the production classes and injects its own settings connection.
window.__normalizationModules = { ...await import('../web/src/normalization-preferences.js'),
  ...await import('../web/src/playback-normalization.js'), ...await import('../web/src/loudness-cache.js') };

const queryTextSource = fs.readFileSync('web/src/query-text.js', 'utf8').replace(/^export /gm, '');
const historyFilterSource = fs.readFileSync('web/src/history-filter.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const rulesSource = fs.readFileSync('web/src/rules.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '') + queryTextSource;
const lengthsSource = fs.readFileSync('web/src/songlengths.js', 'utf8').replace(/^export /gm, '');
const songdbSource = fs.readFileSync('web/src/songdb.js', 'utf8').replace(/^export /gm, '');
const historyWritesSource = fs.readFileSync('web/src/history-writes.js', 'utf8').replace(/^export /gm, '');
const savedPlacesSource = fs.readFileSync('web/src/saved-places.js', 'utf8').replace(/^export /gm, '');
const cacheBudgetSource = fs.readFileSync('web/src/cache-budget.js', 'utf8').replace(/^export /gm, '');
const catalogueUrlsSource = fs.readFileSync('web/src/catalogue-urls.js', 'utf8').replace(/^export /gm, '');
const musicDownloadSource = catalogueUrlsSource + fs.readFileSync('web/src/music-download.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const storeSource = `const { MUSIC_CACHE_CEILING, cacheEvictions, totalCacheBytes, freedCacheBytes } = (() => { ${cacheBudgetSource}; return { MUSIC_CACHE_CEILING, cacheEvictions, totalCacheBytes, freedCacheBytes }; })();`
  + `const { historyMatches, HistoryPageScan } = (() => { ${historyFilterSource}; return { historyMatches, HistoryPageScan }; })();`
  + `const { HistoryWrites } = (() => { ${historyWritesSource}; return { HistoryWrites }; })();`
  + `const { savedPlaceId, immutablePlace, compareSavedPlaces, savedPlaceReason } = (() => { ${savedPlacesSource}; return { savedPlaceId, immutablePlace, compareSavedPlaces, savedPlaceReason }; })();`
  + fs.readFileSync('web/src/store.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
// The language module and its Polish table, inlined as the others are (W6). The table first: the
// module's own import of it is the line that goes.
const uiTextSource = `const { uiMessage, isUiMessage, renderUiValue, joinUiText, setUiText, makeUiText, setUiAttribute, refreshUiText } = (() => {
  ${fs.readFileSync('web/src/ui-message.js', 'utf8').replace(/^export /gm, '')}
  ${fs.readFileSync('web/src/ui-text.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}
  return { uiMessage, isUiMessage, renderUiValue, joinUiText, setUiText, makeUiText, setUiAttribute, refreshUiText };
})();`;
const i18nSource = uiTextSource + fs.readFileSync('web/src/i18n-pl.js', 'utf8').replace(/^export /gm, '')
  + fs.readFileSync('web/src/i18n.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const playbackSource = fs.readFileSync('web/src/playback-context.js', 'utf8').replace(/^export /gm, '');
const scheduleSource = fs.readFileSync('web/src/playback-schedule.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const stepsSource = fs.readFileSync('web/src/playback-steps.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
window.__systemMediaModules = { ...await import('../web/src/system-media.js'), ...await import('../web/src/track-artwork.js') };
window.__learnedTitleModules = await import('../web/src/learned-titles.js');

const gesturesSource = fs.readFileSync('web/src/row-gestures.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const reorderSource = fs.readFileSync('web/src/row-reorder.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const queueViewSource = fs.readFileSync('web/src/queue-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const sourceNavigationSource = fs.readFileSync('web/src/source-navigation.js', 'utf8').replace(/^export /gm, '');
const randomHistorySource = fs.readFileSync('web/src/random-history.js', 'utf8').replace(/^export /gm, '');
const randomDiceSource = fs.readFileSync('web/src/random-dice.js', 'utf8').replace(/^export /gm, '');
const randomScopeSource = fs.readFileSync('web/src/random-scope.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const platformDataSource = fs.readFileSync('web/src/platforms.js', 'utf8').replace(/^export /gm, '');
const randomCatalogueSource = fs.readFileSync('web/src/random-catalogue.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const randomFiltersViewSource = fs.readFileSync('web/src/random-filters-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
const source = fs.readFileSync('web/src/app.js', 'utf8')
  .replace("import { PlaylistSearchView, playlistMatches } from './playlist-search.js';",
    () => `const { PlaylistSearchView, playlistMatches } = (() => { ${fs.readFileSync('web/src/playlist-search.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { PlaylistSearchView, playlistMatches }; })();`)
  .replace("import { BrowseFilters, belowPlace, browseRowMatches, filterablePath } from './browse-filter.js';",
    () => `const { BrowseFilters, belowPlace, browseRowMatches, filterablePath } = (() => { ${fs.readFileSync('web/src/browse-filter.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { BrowseFilters, belowPlace, browseRowMatches, filterablePath }; })();`)
  .replace("import { SystemMedia } from './system-media.js';", 'const { SystemMedia } = window.__systemMediaModules;')
  .replace("import { TrackArtwork } from './track-artwork.js';", 'const { TrackArtwork } = window.__systemMediaModules;')
  .replace("import { LibraryDownloads } from './library-downloads.js';",
    () => `const { LibraryDownloads, DOWNLOAD_CHOICES, downloadSteps, downloadMegabytes, missingDownloads } = (() => { ${fs.readFileSync('web/src/library-downloads.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { LibraryDownloads, DOWNLOAD_CHOICES, downloadSteps, downloadMegabytes, missingDownloads }; })();`)
  .replace("import { DownloadPickerView, downloadStepLabel } from './download-picker-view.js';",
    () => `const { DownloadPickerView, downloadStepLabel } = (() => { ${fs.readFileSync('web/src/download-picker-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { DownloadPickerView, downloadStepLabel }; })();`)
  .replace("import { checkDownload, waitForDownload } from './dataset-download.js';",
    () => `const { checkDownload, downloadSnapshot, commitDownload, waitForDownload } = (() => { ${fs.readFileSync('web/src/dataset-download.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { checkDownload, downloadSnapshot, commitDownload, waitForDownload }; })();`)
  .replace("import { PlaybackReadAhead, readAheadCandidates, READ_AHEAD_COUNT } from './playback-read-ahead.js';",
    () => `const { PlaybackReadAhead, readAheadCandidates, READ_AHEAD_COUNT } = (() => { ${fs.readFileSync('web/src/playback-read-ahead.js', 'utf8').replace(/^export /gm, '')}; return { PlaybackReadAhead, readAheadCandidates, READ_AHEAD_COUNT }; })();`)
  .replace("import { FolderPrefetch, CacheAheadPreferences } from './folder-prefetch.js';",
    () => `const { FolderPrefetch, CacheAheadPreferences } = (() => { ${fs.readFileSync('web/src/folder-prefetch.js', 'utf8').replace(/^export /gm, '')}; return { FolderPrefetch, CacheAheadPreferences }; })();`)
  .replace("import { StereoMixPreferences, stereoMode, stereoWidth } from './stereo-mix.js';",
    () => `const { StereoMixPreferences, stereoMode, stereoWidth } = (() => { ${fs.readFileSync('web/src/stereo-mix.js', 'utf8').replace(/^export /gm, '')}; return { StereoMixPreferences, stereoMode, stereoWidth }; })();`)
  .replace("import { NormalizationPreferences } from './normalization-preferences.js';", 'const { NormalizationPreferences } = window.__normalizationModules;')
  .replace("import { PlaybackNormalization } from './playback-normalization.js';", 'const { PlaybackNormalization } = window.__normalizationModules;')
  .replace("import { LoudnessProfiles } from './loudness-cache.js';", 'const { LoudnessProfiles } = window.__normalizationModules;')
  .replace("import { PlaybackPreferences } from './playback-preferences.js';",
    () => `const { PlaybackPreferences } = (() => { ${fs.readFileSync('web/src/playback-preferences.js', 'utf8').replace(/^export /gm, '')}; return { PlaybackPreferences }; })();`)
  .replace("import { SubsongStripView } from './subsong-strip-view.js';",
    () => `const { SubsongStripView } = (() => { ${fs.readFileSync('web/src/subsong-strip.js', 'utf8').replace(/^export /gm, '')}; ${fs.readFileSync('web/src/subsong-strip-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { SubsongStripView }; })();`)
  .replace("import { BrowseScroll } from './browse-scroll.js';",
    () => `const { BrowseScroll } = (() => { ${fs.readFileSync('web/src/browse-scroll.js', 'utf8').replace(/^export /gm, '')}; return { BrowseScroll }; })();`)
  .replace("import { BrowseScrollView } from './browse-scroll-view.js';",
    () => `const { BrowseScrollView } = (() => { ${fs.readFileSync('web/src/browse-scroll-view.js', 'utf8').replace(/^export /gm, '')}; return { BrowseScrollView }; })();`)
  .replace("import { TrackSelection } from './track-selection.js';",
    () => `const { TrackSelection } = (() => { ${fs.readFileSync('web/src/track-selection.js', 'utf8').replace(/^export /gm, '')}; return { TrackSelection }; })();`)
  .replace("import { BrowseSelectionView } from './browse-selection-view.js';",
    () => `const { BrowseSelectionView } = (() => { ${fs.readFileSync('web/src/browse-selection-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { BrowseSelectionView }; })();`)

  .replace("import { playlistReference, networkPlaylistUrl, hydratePlaylistReference } from './playlist-file.js';",
    () => `const { playlistReference, networkPlaylistUrl, hydratePlaylistReference, playlistSize, playlistFileName, importedPlaylistName, readPlaylistFile, writePlaylistFile } = (() => { ${fs.readFileSync('web/src/playlist-file.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { playlistReference, networkPlaylistUrl, hydratePlaylistReference, playlistSize, playlistFileName, importedPlaylistName, readPlaylistFile, writePlaylistFile }; })();`)
  .replace("import { PlaylistTransfer } from './playlist-transfer.js';",
    () => `const { PlaylistTransfer } = (() => { ${fs.readFileSync('web/src/playlist-transfer.js', 'utf8').replace(/^import .*$/gm, '').replace(/^  playlistSize, playlistReference, networkPlaylistUrl } from .*$/gm, '').replace(/^export /gm, '')}; return { PlaylistTransfer }; })();`)
  .replace("import { RowReorder } from './row-reorder.js';", '')
  .replace("import { moveItems, moveEditorTrack } from './list-reorder.js';",
    () => `const { moveItems, moveEditorTrack } = (() => { ${fs.readFileSync('web/src/list-reorder.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { moveItems, moveEditorTrack }; })();`)
  .replace("import { LibrarySearch, SEARCH_SOURCE_LIMIT, savedSearchTracks, searchScope, searchScopeKey, searchesPlaylists } from './library-search.js';",
    () => `const { LibrarySearch, SEARCH_SOURCE_LIMIT, savedSearchTracks, searchScope, searchScopeKey, searchesPlaylists, SearchSelection } = (() => { ${fs.readFileSync('web/src/library-search.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { LibrarySearch, SEARCH_SOURCE_LIMIT, savedSearchTracks, searchScope, searchScopeKey, searchesPlaylists, SearchSelection }; })();`)
  .replace("import { SearchBrowser } from './search-browser.js';",
    () => `const { SearchBrowser } = (() => { ${fs.readFileSync('web/src/search-browser.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { SearchBrowser }; })();`)
  .replace("import * as librarySearchStore from './library-search-store.js';",
    () => `const librarySearchStore = (() => { ${fs.readFileSync('web/src/library-search-store.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { searchCatalogueTracks, searchCatalogueTracksWithin, searchScopeAvailability }; })();`)
  .replace("import { SearchScopesView, searchScopeLabel } from './search-scopes-view.js';",
    () => `const { SearchScopesView, searchScopeLabel } = (() => { ${fs.readFileSync('web/src/search-scopes-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { SearchScopesView, searchScopeLabel }; })();`)

  .replace("import { HistoryBrowser } from './history-browser.js';",
    () => `const { HistoryBrowser } = (() => { ${fs.readFileSync('web/src/history-browser.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { HistoryBrowser }; })();`)
  .replace("import { RecentSearchHistory } from './recent-searches.js';",
    () => `const { RecentSearchHistory } = (() => { ${fs.readFileSync('web/src/recent-searches.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { RecentSearchHistory }; })();`)
  .replace("import { SearchSuggestions } from './search-suggestions.js';",
    () => `const { SearchSuggestions } = (() => { ${fs.readFileSync('web/src/search-suggestions.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { SearchSuggestions }; })();`)
  .replace("import { learnedDisplay, learnedSourceLine } from './learned-titles.js';",
    'const { learnedDisplay, learnedSourceLine } = window.__learnedTitleModules;')
  .replace("import { SavedPlaces, saveablePlace, savedPlaceId } from './saved-places.js';",
    `const { SavedPlaces, saveablePlace } = (() => { ${savedPlacesSource}; return { SavedPlaces, saveablePlace }; })();`)
  .replace("import { SavedPlacesView } from './saved-places-view.js';",
    `const { SavedPlacesView } = (() => { ${fs.readFileSync('web/src/saved-places-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { SavedPlacesView }; })();`)
  .replace("import * as savedCatalogue from './saved-places-catalogue.js';",
    `const savedCatalogue = (() => { ${fs.readFileSync('web/src/saved-places-catalogue.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { savedPlaceRows, resolveSavedPlace }; })();`)
  .replace("import { ListeningSession } from './listening-session.js';",
    `const { ListeningSession } = (() => { ${fs.readFileSync('web/src/listening-session.js', 'utf8').replace(/^export /gm, '')}; return { ListeningSession }; })();`)
  .replace("import { HistoryPresentationReads } from './history-presentation.js';",
    `const { HistoryPresentationReads } = (() => { ${fs.readFileSync('web/src/history-presentation.js', 'utf8').replace(/^export /gm, '')}; return { HistoryPresentationReads }; })();`)
  .replace("import { RandomFilterState, storedRandomScope, platformById } from './random-scope.js';",
    `const { RandomFilterState, storedRandomScope, platformById, PLATFORMS, PLATFORM_FINGERPRINT, countPlatformBucket, platformForCatalogueRow, platformForFileName, parseModlandFavourites } = (() => { ${platformDataSource}; ${randomScopeSource}; return { RandomFilterState, storedRandomScope, platformById, PLATFORMS, PLATFORM_FINGERPRINT, countPlatformBucket, platformForCatalogueRow, platformForFileName, parseModlandFavourites }; })();`)
  .replace("import * as randomCatalogue from './random-catalogue.js';",
    `const randomCatalogue = (() => { const { downloadMusic } = (() => { ${musicDownloadSource}; return { downloadMusic }; })(); ${randomCatalogueSource}; return { randomAvailability, scopedRandomTable, downloadFavourites, clearFavourites, favouritesMeta }; })();`)
  .replace("import { RandomFiltersView } from './random-filters-view.js';",
    `const { RandomFiltersView } = (() => { ${randomFiltersViewSource}; return { RandomFiltersView }; })();`)
  .replace("import { RemoteMusic } from './remote-music.js';",
    `const { RemoteMusic } = (() => { ${musicDownloadSource.replace(/\bcancelled\b/g, 'downloadCancelled')}; ${fs.readFileSync('web/src/remote-music.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { RemoteMusic }; })();`)
  .replace(/^import \{ .* \} from '\.\/usf-companions\.js';$/m,
    'const { cachedUsfDependencies, fetchUsfCompanions, hasUsfLibraries, isUsf, isUsfName, missingUsfLibrary, UsfLibraryTooLarge } = window.__usfModules;')
  .replace("import { OfflineAsma } from './offline-asma.js';",
    `const { OfflineAsma } = (() => { ${fs.readFileSync('web/src/zip-archive.js', 'utf8').replace(/^export /gm, '').replace(/\bcancelled\b/g, 'zipCancelled')}; const archiveReadZipMember = readZipMember; ${fs.readFileSync('web/src/offline-asma.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '').replace(/readZipMember\(/g, 'archiveReadZipMember(')}; return { OfflineAsma }; })();`)
  .replace("import { AsmaView } from './asma-view.js';",
    `const { AsmaView } = (() => { ${fs.readFileSync('web/src/asma-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { AsmaView }; })();`)
  .replace("import { MusicCacheView } from './music-cache-view.js';",
    `const { MusicCacheView } = (() => { ${fs.readFileSync('web/src/music-cache-view.js', 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '')}; return { MusicCacheView }; })();`)
  .replace("import { RandomHistory } from './random-history.js';",
    `const { RandomHistory } = (() => { ${randomHistorySource}; return { RandomHistory }; })();`)
  .replace("import { bindRandomDice } from './random-dice.js';",
    `const { bindRandomDice } = (() => { ${randomDiceSource}; return { bindRandomDice }; })();`)
  .replace("import { hasSourceView, sameSourceView, sourceDestination, captureSourceRoute, restoreSourceRoute } from './source-navigation.js';",
    `const { hasSourceView, sameSourceView, sourceDestination, captureSourceRoute, restoreSourceRoute } = (() => { ${sourceNavigationSource}; return { hasSourceView, sameSourceView, sourceDestination, captureSourceRoute, restoreSourceRoute }; })();`)
  .replace("import { bindTrackGestures } from './row-gestures.js';",
    `const { bindTrackGestures } = (() => { ${gesturesSource}; return { bindTrackGestures }; })();`)
  .replace("import { QueueView } from './queue-view.js';",
    `const { RowReorder } = (() => { ${reorderSource}; return { RowReorder }; })(); const PendingReorder = RowReorder;
     const { QueueView } = (() => { ${queueViewSource}; return { QueueView }; })();`)
  .replace("import { PlaybackSchedule, PlaybackPlan } from './playback-schedule.js';",
    `const { PlaybackSchedule, PlaybackPlan } = (() => { ${scheduleSource}; return { PlaybackSchedule, PlaybackPlan }; })();`)
  .replace("import { applyPlaybackStep, removeManualRequest, removeSourceOccurrence, undoQueueRemoval } from './playback-steps.js';",
    `const { applyPlaybackStep, removeManualRequest, removeSourceOccurrence, undoQueueRemoval } = (() => { ${stepsSource}; return { applyPlaybackStep, removeManualRequest, removeSourceOccurrence, undoQueueRemoval }; })();`)
  .replace("import { PlayOrder, PlaybackContext, PlaybackWorkspace } from './playback-context.js';", playbackSource)
  .replace(/^import .*from '\.\/rules\.js';$/gm, () => rulesSource)
  .replace(/^import .*from '\.\/songlengths\.js';$/gm, lengthsSource)
  .replace(/^import .*from '\.\/store\.js';$/gm, storeSource)
  .replace(/^import .*from '\.\/i18n\.js';$/gm, i18nSource + '\nconst uiMessageText = message, uiPluralText = pluralMessage;')
  // `catalogue.js` imports the store, which is already inlined above, so its own import line goes
  // and the rest is spliced in under the name `app.js` uses for it.
  .replace(/^import \* as archive from '\.\/catalogue\.js';$/gm,
    'const archive = (() => {' + lengthsSource + songdbSource + catalogueUrlsSource
      + `const { zipDirectory, validateZip } = (() => { ${fs.readFileSync('web/src/zip-archive.js', 'utf8').replace(/^export /gm, '').replace(/\bcancelled\b/g, 'zipCancelled')}; return { zipDirectory, validateZip }; })();`
      + `const { downloadMusic } = (() => { ${musicDownloadSource.replace(/\bcancelled\b/g, 'downloadCancelled')}; return { downloadMusic }; })();` + fs.readFileSync('web/src/catalogue.js', 'utf8')
      .replace(/^import .*$/gm, '')
      .replace(/^export function (\w+)/gm, 'function $1')
      .replace(/^export async function (\w+)/gm, 'async function $1')
    + '\nreturn { toRecords, downloadModland, meta, formats, authors, tracksIn, urlFor, fileUrlFor, asmaFileUrl, searchTitles, '
    + 'searchAuthors, parseFormats, absentDecoders, playable, onPhone, indexFingerprint, refreshPlayable, stampIndex, '
    + 'buildRandomTable, drawTrack, sampleRandom, platformOf, downloadAsma, sources, sourceName, '
    + 'downloadSongLengths, songLengthsFor, songLengthsMeta, clearSongLengths, '
    + 'downloadSongMetadata, songMetadataFor, songMetadataMeta, clearSongMetadata, forgetIndex, modlandFormatOf }; })();')
  .replace(/^import .*$/gm, '')                       // no module loader here
  .replace(/\bawait /g, 'await ');                    // kept: the harness wraps it

const startupCase = process.env.PROTRACKTOR_STARTUP_CASE;
if (startupCase) await (await import('./check-page-playback-startup.mjs')).prepare({ window, rulesSource, storeSource, name: startupCase });
const systemMediaOnly = process.env.PROTRACKTOR_SYSTEM_MEDIA === '1';
const systemPcmOnly = process.env.PROTRACKTOR_SYSTEM_PCM === '1';
const loudnessBridge = process.env.PROTRACKTOR_LOUDNESS_BRIDGE === '1';
if (loudnessBridge || systemPcmOnly) await (await import('./check-page-loudness-bridge.mjs')).prepare({ window });

const pageCapture = "globalThis.__exportWorker = () => exportWorker; globalThis.__bookmarks = bookmarks; globalThis.__savedPlaces = savedPlaces; globalThis.__played = played; globalThis.__archive = archive; globalThis.__i18n = { t, tn, useLanguage, resolveLanguage, translateStatic, staticTexts, hasPolish, language }; globalThis.__api = { downloadsNow: () => libraryDownloads, aheadNow: () => readAhead, folderAheadNow: () => folderPrefetch, musicNow: () => remoteMusic, musicStore: musicCache, asmaNow: () => offlineAsma, asmaStore: asmaArchive, bytesOf, browseSelectionNow: () => ({ owner: browseSelection.owner, count: browseSelection.count, urls: browseSelection.capture().map((track) => track.url) }), dropImportedHeld: () => retainedPlaylistTracks.clear(), searchNow: () => searchBrowser.state, searchLibraryNow: librarySearch, searchAvailabilityNow: () => searchAvailability, historyNow: () => historyBrowser.state, openHistory, recentReady: recentSearches.ready, recentQueriesNow: () => recentSearches.queries, submittedSearchNow: () => submittedSearchQuery, settingsNow: settings, pair, setQueue, entryFor, informAbout, shareAsAudio, render, receive, showPanel, onWorklet, orderLength: () => order.length, playAt, playFromBrowse, renderBrowse, switchTo, runSearch, browseTo: (p) => { browsePath = p; return p[0] === 'history' ? openHistory() : renderBrowse(); }, openRandom, rerollRandom, setRandomScope, randomScopeNow: () => randomScope, refreshRandomAvailability, randomFilterStateNow: () => randomFiltersState.state, rememberedRandomNow: () => rememberedRandom, visibleTracksNow: visibleTracks, visibleIndexNow: visibleIndex, endRandom, removeRandomAt, openAway, endSession, awayState: () => away, choosePlaylist, saveEdits, discardEdits, dirtyNow: () => workspace.editor.dirty, enqueueTrack, playManualRequest, playSourceOccurrence, clearPlaybackQueue, undoPlaybackQueue, removeQueueOccurrence, scheduleNow: () => schedule, planNow: playbackPlan, actualNow: currentTrack, editorNow: () => workspace.editor, editorShown: () => editorShown, sourceNow: () => captureTransport().source, storeNow: playlists, randomState: () => random, queueNow: () => queue.map((e) => e.url), indexNow: () => index, useRandomSource: (fn) => { randomSource = fn; }, releaseYear, describeFields, sendToWeb, canSendToWeb, inflateFragment, downloadAsmaArchive, archiveMeta: (s) => archive.meta(s), catalogueStore: catalogue, searchTitlesNow: (q) => archive.searchTitles(q), randomTable: () => archive.buildRandomTable(), lastSentLink: () => lastSentLink, contextNow: () => context, afterOf: (i) => { const context = i === index ? workspace.context : workspace.context.jump(i); adoptPlan(new PlaybackPlan(context, schedule.contextSelected(context, 'append'))); return afterCurrent(); }, finishedNow: () => finished, endedByClockNow: () => endedByClock, beforeOf: (i) => { const context = i === index ? workspace.context : workspace.context.jump(i); adoptPlan(new PlaybackPlan(context, schedule.contextSelected(context, 'append'))); return beforeCurrent(); } };";

console.log('page:');
try {
  window.__usfModules = await import('../web/src/usf-companions.js');
  if (process.env.PROTRACKTOR_PAGE_MODULES === '1') {
    window.__loadedModuleCount = await (await import('./page-module-loader.mjs')).loadPageModules({ dom, capture: pageCapture });
  } else window.eval(`(async () => { ${source} \n ${pageCapture} })()`);
} catch (error) {
  failures.push(`the script throws on load: ${error.message}`);
  console.log(`  ✗ the script throws on load: ${error.message}`);
}

await new Promise((r) => setTimeout(r, 200));
const $ = (id) => window.document.getElementById(id);

// A decoder reply must follow the actual open command, not race its fetching continuation.
async function acknowledgeOpen(action, details) {
  const opens = () => window.__toWorklet.filter(message => message.type === 'open');
  const before = opens().length;
  await action();
  for (let n = 0; n < 400 && opens().length === before; n++)
    await new Promise(resolve => setTimeout(resolve, 5));
  if (opens().length === before) throw Error('The fixture never reached its decoder open command');
  window.__api.onWorklet({ type: 'opened', requestId: opens().at(-1).requestId, ...details });
}

check($('status').textContent.length > 0, 'the status line says something');

// **Every button carries an icon and its name** -- the standing rule for this app, on the phone
// and on the page alike.
// Checked across the whole page so the next button cannot be added bare. The subsong chips are the
// one exception, numbers in circles exactly as the phone draws them.
{
  const bare = [...window.document.querySelectorAll('button')]
    .filter((b) => !b.classList.contains('subsong') && !b.querySelector('svg'))
    .map((b) => b.id || b.textContent.trim() || b.className);
  check(bare.length === 0, `every button on the page has an icon${bare.length ? ` (bare: ${bare.join(', ')})` : ''}`);
}

// **Hidden means not shown** (`docs/STATUS.md` C38). jsdom lays nothing out, but it does run the
// page's own stylesheet through `getComputedStyle` -- which is enough to catch an element whose
// `display: flex` outranks `hidden`. The Random heading did exactly that and showed over every panel,
// through 211 checks that all read the attribute and never what it did.
{
  const leaking = [...window.document.querySelectorAll('[hidden]')]
    .filter((el) => window.getComputedStyle(el).display !== 'none')
    .map((el) => el.id || el.className || el.tagName);
  check(leaking.length === 0, `every element marked hidden is not displayed${leaking.length ? ` (still showing: ${leaking.join(', ')})` : ''}`);
  // And one that is only hidden later: History's heading hides Random's Filter.
  $('random-filter').hidden = true;
  check(window.getComputedStyle($('random-filter')).display === 'none', "and a button hidden later is too");
  $('random-filter').hidden = false;
}
// **Only Now Playing's squares grow to share their row** (the owner's screenshots, 2026-09-24). A
// bare `.action` rule for them made every labelled button on the page stretch: the top bar's became
// tall slabs and squeezed the playlist's name to "Se…".
{
  const grows = (id) => Number(window.getComputedStyle($(id)).flexGrow || 0) > 0;
  const stretched = ['tab-browse', 'tab-pair', 'tab-paste', 'random-leave', 'sel-add'].filter(grows);
  check(stretched.length === 0, `the top bar's and the headings' buttons keep their own size${stretched.length ? ` (growing: ${stretched.join(', ')})` : ''}`);
  check(grows('np-show'), 'while Now Playing\'s squares share their row');
  check(window.getComputedStyle(window.document.querySelector('#settings .sheet')).overflowY === 'auto',
    'a sheet taller than the screen scrolls inside itself, since the page does not move');
}
check(!!window.__api, 'the script finished loading');
if (process.env.PROTRACKTOR_PAGE_MODULES === '1') check(window.__loadedModuleCount > 20, 'the production ESM dependency graph was evaluated without flattened module scopes');

if (process.env.PROTRACKTOR_PLAYLIST_SEARCH === '1') {
  await (await import('./check-page-playlist-search.mjs')).default({ window, check });
  check(!window.__browserErrors.length, 'playlist Search events leave no browser exceptions');
  process.exit(failures.length ? 1 : 0);
}

if (startupCase) {
  await (await import('./check-page-playback-startup.mjs')).verify({ window, check, name: startupCase });
  window.close(); process.exit(failures.length ? 1 : 0);
}
if (process.env.PROTRACKTOR_NAVIGATION === '1') {
  await (await import('./check-page-navigation.mjs')).verify({ window, check });
  window.close(); process.exit(failures.length ? 1 : 0);
}
if (process.env.PROTRACKTOR_PLAYLIST_EDIT === '1') {
  await (await import('./check-page-playlist-edit.mjs')).verify({ window, check });
  window.close(); process.exit(failures.length ? 1 : 0);
}
if (systemMediaOnly || systemPcmOnly) {
  const test = await import(systemPcmOnly ? './check-page-system-pcm.mjs' : './check-page-system-media.mjs');
  await test.verify({ window, check });
  window.close(); process.exit(failures.length ? 1 : 0);
}
if (loudnessBridge) {
  await (await import('./check-page-loudness-bridge.mjs')).verify({ window, check });
  window.close(); process.exit(failures.length ? 1 : 0);
}

if (window.__api) {
  // A queue arriving from the phone, in the shape WebRemote sends.
  window.__api.showPanel('nowplaying');
  check(window.document.querySelectorAll('#fields dd').length === 1
    && window.document.querySelector('#fields dd').textContent.includes('nothing has played'),
    'Now Playing says so before anything has played, rather than opening onto nothing');

  window.__api.showPanel('pair');
  check($('pair').hidden === false, 'the code is up before anything arrives');
  window.__api.receive({
    queue: [
      { url: 'https://modland.com/pub/modules/Protracker/4-Mat/hi%20there.mod', title: 'hi there' },
      { url: 'https://api.modarchive.org/downloads.php?moduleid=42#lotus.mod', title: 'L3_CD6' },
    ],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 100));

  const rows = window.document.querySelectorAll('#queue li.track');
  check($('pair').hidden === true, 'and the code steps aside once a queue arrives');
  check(rows.length === 2, 'two tracks arrive as two rows');
  check(rows[0]?.querySelector('.title')?.textContent === 'hi there', 'the phone\'s title is used, not the filename');
  check(rows[0]?.querySelector('.meta')?.textContent === 'Modland/Protracker/4-Mat',
    'the subtitle says where the track came from');
  check(rows[1]?.querySelector('.title')?.textContent === 'L3_CD6',
    'a Mod Archive row is named by its title rather than downloads.php');
  check($('count').textContent === '2 tracks', 'the header counts them');
  // Four row states, which must not look alike. A queue that has arrived is
  // *selected*: pointed at, not started, because a browser will not make a sound unasked.
  check(rows[0]?.classList.contains('selected'), 'the row the phone was on is marked selected');
  check(!rows[0]?.classList.contains('playing'), 'and not as playing, because nothing has started');
  check($('playpause').disabled === false, 'play becomes available');
  check($('next').disabled === false, 'next becomes available');

  window.__api.showPanel('paste');
  check($('paste').hidden === false && $('pair').hidden === true, 'the panels switch');
  check($('paste').classList.contains('overlay'), 'and they are dialogs over the page, not sections under it');

  // Now Playing, driven the way the worklet drives it.
  window.__api.onWorklet({
    type: 'opened',
    describe: 'title\tCrazy Comets\nartist\tRob Hubbard\nformat\tCommodore 64 (SID)\nyear\t1985',
    duration: 0,
    subsongs: 3,
    canSeek: false,
    preferredRate: 44100,
    rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 50));
  const labels = [...window.document.querySelectorAll('#fields dt')].map((n) => n.textContent);
  const values = [...window.document.querySelectorAll('#fields dd')].map((n) => n.textContent);
  // The phone's rows (`ui/NowPlaying.kt`): where the file is, the year, then the file's own fields.
  check(labels.join(',') === 'File,Year,Format,Artist',
    'Now Playing shows the fields in the phone\'s order, under the phone\'s names');
  check(values[0] === 'Modland/Protracker/4-Mat/hi there.mod',
    'starting with where the file lives, read off the address of a row the phone sent');
  check(values.includes('Rob Hubbard'), 'and their values');
  check(window.document.querySelectorAll('.subsong').length === 3,
    'a file with three tunes gets three subsong buttons');

  // --- C56: a tune whose length nothing knows still ends ----------------------------------------
  //
  // The tune opened just above is a SID with `duration: 0`, which is what the engine really reports
  // for one -- nothing in the file says when to stop. Before this, `render` never ran short, `ended`
  // was never posted, and the page played it for ever while the phone ended it from HVSC's
  // database. These four checks fail against that page.
  check($('fallback').value === '3' && $('fallbackvalue').textContent === '3 minutes',
    'the fallback length starts at the phone\'s default of three minutes');
  window.__api.onWorklet({ type: 'position', seconds: 60 });
  check(window.__api.endedByClockNow() === false,
    'a tune with no length of its own is left alone before the fallback');

  // **Standing at the end of the queue with repeat off**, so that running out has nowhere to go and
  // `trackEnded` takes its last branch -- which sets `finished`, the state that turns the play
  // button into "again". That flag is the observable: it is only ever set by the end-of-tune path,
  // so seeing it proves the fallback went through the same door a real `ended` does.
  const wasAt = window.__api.indexNow();
  const last = window.__api.queueNow().length - 1;
  check(window.__api.afterOf(last) == null, 'and the queue has nothing after the last track');
  window.__api.onWorklet({ type: 'position', seconds: 3 * 60 });
  check(window.__api.endedByClockNow() === true && window.__api.finishedNow() === true,
    'and ends, through the same path a real end of tune takes, once the fallback is reached');
  // **And a length HVSC supplied ends the tune too**, which gating on `duration <= 0` would miss:
  // that assumes a format knowing its own length runs out of audio, which is true of a tracker
  // module and false of the one format this was written for. A SID never runs out, it loops -- so
  // its music fades at 3:38, it begins again at 4:05, and the bar sits pinned at the end.
  window.__api.onWorklet({
    type: 'opened',
    describe: 'title\tNormal People\tformat\tCommodore 64 (SID)',
    duration: 245,
    subsongs: 1,
    canSeek: false,
    preferredRate: 44100,
    rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 20));
  window.__api.afterOf(last);
  window.__api.onWorklet({ type: 'position', seconds: 244 });
  check(window.__api.endedByClockNow() === false,
    'a tune with a known length is left alone before it');
  window.__api.onWorklet({ type: 'position', seconds: 245 });
  check(window.__api.endedByClockNow() === true,
    'and ends when that length is reached, rather than looping for ever');

  // **And the guard survives the next track being started**, which is the bug that shipped between
  // the two: `playAt` cleared the flag, but `playAt` only begins *loading* the next tune -- the
  // worklet plays the old one until the bytes arrive. Its position messages kept coming, `duration`
  // had just been zeroed for the bar so the limit fell back to three minutes, and the queue walked
  // on once per message -- a SID ending and the list jumping forward four tracks.
  await window.__api.playAt(wasAt);
  check(window.__api.endedByClockNow() === true,
    'and starting the next track does not reopen the guard while the old one is still playing');

  // **Put back what these four checks moved.** `afterOf` sets the index as well as reading past it,
  // and the tune above is now finished -- both of which the checks after this one depend on. The
  // open is the same message the block started with, which clears `finished` and the fallback's own
  // flag and leaves Now Playing showing exactly what it showed before.
  window.__api.afterOf(wasAt);
  window.__api.onWorklet({
    type: 'opened',
    describe: 'title\tCrazy Comets\nartist\tRob Hubbard\nformat\tCommodore 64 (SID)\nyear\t1985',
    duration: 0,
    subsongs: 3,
    canSeek: false,
    preferredRate: 44100,
    rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 50));
  // Author · machine · year, the phone's dock line; the machine is the file's, from its name.
  check($('sub').textContent === 'Rob Hubbard · Amiga · 1985', 'the dock card says who, for what, and when');
  check($('seek').disabled === true, 'a backend that cannot seek disables the slider');

  // The two modes, whose rules are PlayQueue.kt's rather than invented here.
  const api = window.__api;
  check($('next').disabled === false && $('prev').disabled === true,
    'at the first of two tracks, next works and previous does not');

  const plainRepeatGlyph = $('repeat').querySelector('path').getAttribute('d');
  $('repeat').click();                       // off -> all
  check($('prev').disabled === false, 'repeat-all gives the first track a previous');
  check($('repeat').classList.contains('on'), 'and the button shows it');
  $('repeat').click();                       // all -> one
  check($('repeat').title === 'Repeat one', 'a second press means repeat one');
  check($('repeat').querySelector('path').getAttribute('d') !== plainRepeatGlyph,
    'and the glyph changes, so the mode survives being read without colour');
  $('repeat').click();                       // one -> off
  check($('prev').disabled === true, 'off puts previous back where it was');

  $('shuffle').click();
  check($('shuffle').classList.contains('on'), 'shuffle lights up');
  check(api.orderLength() === 2, 'and a permutation covers the queue');
  $('shuffle').click();
  check(!$('shuffle').classList.contains('on'), 'and turns off again');

  // What the operating system is told, which is how a media key reaches a buried tab.
  check(metadata?.title === 'Crazy Comets', 'the system media controls learn the title');
  check(metadata?.artist === $('sub').textContent && metadata.artist === 'Rob Hubbard · Amiga · 1985', 'and the same author platform and year summary as the dock');
  check(metadata?.album === 'Modland/Protracker/4-Mat', 'and the actual source path in the album field');

  // **The author where the file is silent.** A plain .mod has nowhere to record one; Modland
  // files it under a folder that names them.
  window.__api.onWorklet({
    type: 'opened',
    describe: 'title\tzoolook\nformat\tProTracker MOD (M.K.)\nartist\t\nchannels\t4\nmessage\tgreetings to\n  all  the scene\n',
    duration: 0, subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 50));
  check($('sub').textContent === '4-Mat · Amiga', 'a silent file is credited to the folder it is filed under');
  const silent = [...window.document.querySelectorAll('#fields dt')].map((n) => n.textContent);
  const said = [...window.document.querySelectorAll('#fields dd')].map((n) => n.textContent);
  check(said[silent.indexOf('Artist')] === '4-Mat' && silent.includes('Channels'),
    'and Now Playing says so too, with the rest of what the file holds');
  check(!$('np-message').hidden && $('np-message-text').textContent === 'greetings to\n  all  the scene',
    'the module\'s message is shown whole, every line and its spacing');
  check(!silent.some((label) => label.includes('the scene')), 'and none of its lines is taken for a field');
  // The phone's `DescribeBlockTest` cases, the same rule on this side.
  const read = api.describeFields('comment\tmessage\there\nartist\tRob Hubbard\nmessage\tthe real one\n  second line');
  check(read.comment === 'message\there' && read.artist === 'Rob Hubbard' && read.message === 'the real one\n  second line',
    'the word message inside another value is only a word, and the real message after it is found');
  check(api.describeFields('title\tx\nmessage\tname\tsize\nloop\t0012').loop === undefined,
    'a line of the message holding a tab is not taken for a field');

  // The year, by the phone's `ReleaseYear` rules.
  const yearOf = (describe) => api.releaseYear(api.describeFields(describe));
  check(yearOf('year\t0\ndate\t\ncopyright\t1987-1989 Rob Hubbard') === '1987\u20131989', 'a range is kept as a range');
  check(yearOf('copyright\t1987 Rob Hubbard 1989') === '1987', 'two years in a sentence are not a range');
  check(yearOf('copyright\tKMCA-1234') === '', 'and a catalogue number is not a year');
  check(yearOf('date\t2004-05-01T10:00') === '2004', 'an ISO date gives its year');
  check(typeof handlers.play === 'function' && typeof handlers.nexttrack === 'function',
    'and the media keys are wired to the transport');
  // **Two playAt calls a millisecond apart**, which is what a queue arriving from the phone does.
  // The old `start()` returned early on the second and left `node` null; the next line posted to it.
  window.__api.playAt(0);
  window.__api.playAt(0);
  await new Promise((r) => setTimeout(r, 80));
  check($('error').textContent === '', 'two tracks started at once do not race the engine up');

  check(window.document.title.startsWith('hi there'),
    'the tab says what is playing, for a page among twenty');

  // **A local file, handed over rather than fetched.** Its identity is a grant to one app on one
  // phone, so no URL can carry it -- the bytes come with the queue instead.
  const before = posted.length;
  window.__api.receive({
    queue: [{
      url: 'content://com.android.externalstorage.documents/document/primary%3AMusic%2Ftune.mod',
      title: 'a local tune',
      data: 'AAAA',
    }],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 40));
  check(window.document.querySelector('#queue .meta')?.textContent === 'from the phone',
    'a file from the phone says so rather than showing a document URI');
  window.__api.playAt(0);
  await new Promise((r) => setTimeout(r, 60));
  check(posted.length === before, 'and nothing is fetched for it');
  check($('error').textContent === '', 'and it does not fail');

  // Last, because it replaces the queue everything above was reading -- and into one of the
  // reader's own playlists, because pasting does not write into "From the phone".
  await window.__api.switchTo('p-paste');
  window.__api.showPanel('paste');
  $('urls').value = 'https://modland.com/pub/modules/AHX/M0d/sundown.ahx';
  $('load').click();
  check($('paste').hidden === true, 'loading closes the paste dialog');
  // A paste is an edit of the list and waits for Save now, as on the phone. Saved here, so what
  // follows starts from the state it always started from.
  await window.__api.saveEdits();
  check(window.document.querySelectorAll('#queue li.track').length === 1, 'and loads what was in it');
  await new Promise((r) => setTimeout(r, 60));   // let that load finish before starting another

  // **A download that will not finish, and the press that calls it off.** Pressing play on
  // something not cached must not mean ten seconds of a button that still says "play" and cannot
  // be taken back.
  holdTrackFetch = true;
  window.document.querySelector('#queue li.track').click();
  await new Promise((r) => setTimeout(r, 80));
  check($('playglyph').getAttribute('d') === 'M6 6h12v12H6z',
    'while a track is fetching, the button offers to stop');
  check($('playpause').title === 'Stop loading', 'and says so');
  $('playpause').click();
  await new Promise((r) => setTimeout(r, 80));
  check($('playglyph').getAttribute('d') !== 'M6 6h12v12H6z', 'pressing it puts the button back');
  check($('sub').textContent === 'stopped', 'and the dock says the load was stopped');
  const stoppedFile = window.__api.actualNow().url, stoppedOpens = window.__toWorklet.filter((message) => message.type === 'open').length;
  holdTrackFetch = false; releaseHeldTrackFetch(stoppedFile);
  check(await reachPageState(() => window.__api.musicNow().has(stoppedFile)), 'a stopped waiter lets its shared completed transfer publish the cache');
  check(window.__toWorklet.filter((message) => message.type === 'open').length === stoppedOpens, 'finishing the background transfer cannot reopen a stopped foreground occurrence');

  // **The load is not over when the fetch is.** Otherwise the dock says "opening…" while the
  // button shows a play arrow that does something other than what it shows.
  window.__api.playAt(0);
  check(await reachPageState(() => window.__toWorklet.filter((message) => message.type === 'open').length > stoppedOpens), 'an explicit replay opens the retained completed bytes');
  // The engine says "ready" in the real page; the harness never runs one, so the wording is the
  // one for an engine that has not answered yet. Either way the bytes have left.
  check($('sub').textContent.includes('opening') || $('sub').textContent.includes('waiting for the engine'),
    'the bytes reach the worklet');
  check($('playglyph').getAttribute('d') === 'M6 6h12v12H6z',
    'and the button still offers to stop while it opens them');
  window.__api.onWorklet({ type: 'failed', reason: 'nothing claimed it' });
  await new Promise((r) => setTimeout(r, 30));
  check(window.document.querySelector('#queue li.track')?.classList.contains('failed'),
    'a refused track is marked in the list');
  check(window.document.querySelector('#fields dd')?.textContent.includes('nothing has played'),
    'and Now Playing stops describing whatever worked last');
  check($('playglyph').getAttribute('d') !== 'M6 6h12v12H6z',
    'a refusal ends the load rather than leaving the button stuck');
  check($('error').textContent.startsWith('nothing claimed it.'), 'and says what the decoder said');
  // The queued file is Modland's, so the refusal also names the directory it is filed under (A51).
  check(/ Modland lists it as \S[^.]*\.$/.test($('error').textContent),
    'and what Modland lists it as, after a full stop');

  // The keys somebody at a desk will try, and the one place they must not fire.
  const beforeKeyboard = window.__toWorklet.filter((m) => m.type === 'open').length;
  window.document.body.dispatchEvent(new window.KeyboardEvent('keydown', { key: ' ', bubbles: true }));
  check(await reachPageState(() => window.__toWorklet.filter((m) => m.type === 'open').length === beforeKeyboard + 1),
    'space starts the selected source through the shared transport');
  const afterKeyboard = window.__toWorklet.length;
  $('urls').dispatchEvent(new window.KeyboardEvent('keydown', { key: ' ', bubbles: true }));
  await new Promise((done) => setTimeout(done, 10));
  check(window.__toWorklet.length === afterKeyboard, 'and a space typed into the paste box stays a space');

  // --- volume ---------------------------------------------------------------------------------
  //
  // The page's own level, because a browser tab has none of its own and the phone this mirrors has
  // hardware keys instead. Checked for the same reason the play glyph is: the icon is the only
  // thing that says whether it worked, and the play button already taught what happens when a
  // check reads the wrapper instead of the shape.
  console.log('\nvolume:');
  const LOUD = 'M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z';
  check($('volume').value === '100' && $('volglyph').getAttribute('d') === LOUD,
    'it starts at full and looks it');
  $('mute').click();
  check($('volglyph').getAttribute('d') !== LOUD, 'muting changes the icon, not only the sound');
  $('mute').click();
  check($('volglyph').getAttribute('d') === LOUD, 'and unmuting puts it back');

  window.document.body.dispatchEvent(
    new window.KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
  check($('volume').value === '95', 'down turns it down');
  $('urls').dispatchEvent(new window.KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
  check($('volume').value === '95', 'and an arrow typed into the paste box does not');

  $('volume').value = '0';
  $('volume').dispatchEvent(new window.Event('input'));
  check($('volglyph').getAttribute('d') !== LOUD, 'dragging to zero shows silence without a mute');
  // Muting something already silent would do nothing visible, which is a control that looks broken.
  $('mute').click();
  check($('volume').value === '100', 'and the speaker winds it back up rather than doing nothing');

  // --- a line about one track must not stay under the next (C28) ----------------------------------
  console.log('\nstatus line:');
  $('shuffle').click();                                 // any control writes the line
  check($('status').textContent.startsWith('Shuffle'), 'a control writes the machine\'s line');
  window.__api.onWorklet({
    type: 'opened', describe: 'title\tNext One', duration: 30, subsongs: 1, current: 0,
    canSeek: true, preferredRate: 44100, rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 20));
  check(!$('status').textContent.startsWith('Shuffle'),
    'and opening a track replaces it rather than leaving it standing');
  check($('status').textContent.includes('44100'), 'with what the engine said about this file');
  $('shuffle').click();

  // --- a track from the phone plays more than once (review-round-8 R1) ----------------------------
  //
  // The page transfers the bytes to the worklet, and a transfer detaches the buffer it was given.
  // Handing over the queue's own copy therefore emptied it: the second play sent nothing.
  console.log('\nbytes from the phone:');
  const module16k = Buffer.alloc(16 * 1024, 7).toString('base64');
  window.__api.receive({
    queue: [{ url: 'content://x/1', title: 'From The Phone', file: 'a.mod', data: module16k }],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 20));
  window.__toWorklet.length = 0;
  await window.__api.playAt(0);
  const first = window.__toWorklet.find((m) => m.type === 'open');
  check(first?.bytes?.byteLength === 16 * 1024, 'the first play hands over sixteen kilobytes');

  window.__toWorklet.length = 0;
  await window.__api.playAt(0);
  const second = window.__toWorklet.find((m) => m.type === 'open');
  check(second?.bytes?.byteLength === 16 * 1024,
    'and so does the second, because the queue kept its own copy');

  // C157: a file of several tunes may start where it says, unless every tune of it is to play.
  check(second?.fromFirst === false, 'with "every tune" off, the decoder leaves a file at its own start');
  $('allsubsongs').click();
  window.__toWorklet.length = 0;
  await window.__api.playAt(0);
  check(window.__toWorklet.find((m) => m.type === 'open')?.fromFirst === true, 'with it on, the decoder is asked for the first');
  $('allsubsongs').click();

  const usf = tags => Buffer.concat([Buffer.from('PSF!'), Buffer.alloc(12), Buffer.from(`[TAG]${tags}`)]).toString('base64');
  const localUsf = { url: 'content://x/tune.miniusf', title: 'Local USF', file: 'tune.miniusf', data: usf('_lib=score.usflib') };
  window.__api.receive({ queue: [{ ...localUsf, companions: [['score.usflib', usf('')]] }, localUsf], index: 0 });
  for (let replay = 0; replay < 2; replay++) {
    window.__toWorklet.length = 0;
    await window.__api.playAt(0);
    const message = window.__toWorklet.find(m => m.type === 'open');
    check(message?.companions?.[0]?.[0] === 'score.usflib' && message.companions[0][1].byteLength > 0,
      'each local USF replay hands the worklet its own copy of the library');
  }
  check(window.__api.visibleTracksNow()[1]?.local === true, 'a local USF sent without its library stays unavailable');

  // --- what a row and the panel can do with a track (A27) -----------------------------------------
  console.log('\nactions:');
  window.__api.receive({
    queue: [
      { url: 'https://modland.com/pub/modules/Protracker/4-Mat/one.mod', title: 'One', file: 'one.mod' },
      { url: 'content://x/2', title: 'A Local Tune', file: 'local.mod', local: true },
    ],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 20));
  const menus = [...window.document.querySelectorAll('#queue .rowmenu')];
  check(menus.length === 2, 'every row carries its own menu, including one that cannot play');

  menus[0].click();
  const open = [...window.document.querySelectorAll('#menu button')];
  check($('menu').hidden === false, 'the three dots open it');
  // **The rest dimmed, and a press beside the menu only closes it** (the owner, 2026-09-26).
  check(!$('menuspot').hidden && !$('menublock').hidden, 'and the rest of the screen dims around the row');
  const playingBefore = window.__api.indexNow();
  $('menublock').click();
  check($('menu').hidden && $('menuspot').hidden && $('menublock').hidden
        && window.__api.indexNow() === playingBefore,
    'a press beside the menu closes it, lifts the dimming, and starts nothing');
  menus[0].click();
  // Select stands first: it is the way into ticking rows, which a mouse has no long press to
  // find. The rest are in a fixed order, and the four ways to share are one Share (2026-09-25).
  check(open.map((b) => b.textContent).join(',')
        === 'Select,Information,Add to playlist,Add to queue,More from this author,Share',
    'browser selection and the current Android track actions share one menu');
  check(open.every((b) => !b.disabled), 'all live for a track with an address');

  // Share turns the menu into the four ways, the same list Now Playing's Share opens, with Back.
  open.find((b) => b.textContent === 'Share').click();
  await new Promise((r) => setTimeout(r, 20));
  const ways = [...window.document.querySelectorAll('#menu button')];
  check($('menu').hidden === false && ways.map((b) => b.textContent).join(',')
        === 'Back,Save the file,Share as audio,Copy a link,Share with Protracktor',
    'Share turns the menu into the four ways to share, and a way back');
  ways[0].click();
  await new Promise((r) => setTimeout(r, 20));
  check([...window.document.querySelectorAll('#menu button')].map((b) => b.textContent).join(',')
        === 'Select,Information,Add to playlist,Add to queue,More from this author,Share',
    'and Back is the row\'s menu again');
  [...window.document.querySelectorAll('#menu button')].find((b) => b.textContent === 'Share').click();
  await new Promise((r) => setTimeout(r, 20));

  // **Share as audio where the browser cannot encode AAC** (A62): jsdom has no WebCodecs, as
  // Firefox has no AAC encoder. The row stays in its place, greyed, and a press says why.
  const audioRow = [...window.document.querySelectorAll('#menu button')].find((b) => b.textContent === 'Share as audio');
  check(audioRow?.getAttribute('aria-disabled') === 'true' && !audioRow.disabled,
    'Share as audio is greyed where this browser cannot make the file, and still answers a press');
  audioRow?.click();
  check($('snacktext').textContent.includes('Chrome, Edge and Safari') && $('snackbar').hidden === false,
    'and the press says why and where it would work, rather than doing nothing');

  menus[1].click();
  const ghostMenu = [...window.document.querySelectorAll('#menu button')];
  check(ghostMenu.every((b) => b.disabled),
    'and all dead for one that stayed on the phone -- no file, no address, nothing to read');

  window.document.body.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
  check($('menu').hidden === true, 'escape closes it');

  // The panel acts on what it is describing, so it follows the selection.
  // One Share, and the ways to share behind it, as on the phone (A62).
  $('np-share').click();
  const shareMenu = [...window.document.querySelectorAll('#menu button')];
  check(shareMenu.map((b) => b.textContent).join(',') === 'Save the file,Share as audio,Copy a link,Share with Protracktor'
        && !shareMenu[0].disabled && !shareMenu[2].disabled && !shareMenu[3].disabled,
    'the panel\'s Share opens the ways to share the track it describes');
  check(shareMenu[1].getAttribute('aria-disabled') === 'true', 'and Share as audio in it is greyed here, as in the row\'s menu');
  window.document.body.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
  window.__api.receive({ queue: [{ url: 'content://x/1', title: 'Only Local', local: true }], index: 0 });
  await new Promise((r) => setTimeout(r, 20));
  check($('np-share').disabled === true, 'and goes dead when there is nothing behind it');

  // The limit, kept per browser as the phone keeps it.
  const five = window.document.querySelector('input[name="shareaudio"][value="5"]');
  check(window.document.querySelector('input[name="shareaudio"][value="3"]')?.checked === true,
    'the length for sharing as audio starts at three minutes');
  five.checked = true;
  five.dispatchEvent(new window.Event('change'));
  check(window.localStorage.getItem('protracktor.shareaudio') === '5', 'and a choice is kept');

  // --- the files that stayed on the phone (A28) ---------------------------------------------------
  //
  // The defect this answers is not the missing music, it is the missing rows: two people whose
  // lists number themselves differently cannot talk about them.
  console.log('\nfiles that stayed on the phone:');
  window.__api.receive({
    queue: [
      { url: 'https://modland.com/pub/modules/Protracker/4-Mat/one.mod', title: 'One', file: 'one.mod' },
      { url: 'content://x/2', title: 'A Local Tune', file: 'local.mod', local: true },
      { url: 'https://modland.com/pub/modules/Protracker/4-Mat/three.mod', title: 'Three', file: 'three.mod' },
    ],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 20));
  const ghostRows = [...window.document.querySelectorAll('#queue li.track')];
  check(ghostRows.length === 3, 'a file that could not travel still takes a place in the list');
  check(ghostRows[1]?.classList.contains('local'), 'and is marked as one that stayed behind');
  check(!ghostRows[1]?.classList.contains('failed'),
    'grey rather than red, because nothing refused it -- it never arrived');
  check(ghostRows[2]?.querySelector('.n')?.textContent === '3',
    'so the numbering matches the phone, which is the whole point');
  check(ghostRows[1]?.onclick === null, 'it does not answer a click');

  // The transport steps over it rather than stopping on a row that can never play.
  check(window.__api.afterOf(0) === 2, 'next skips it');
  check(window.__api.beforeOf(2) === 0, 'and so does previous');

  // A phone paused on one of its own files would otherwise select a row the page cannot start.
  window.__api.receive({
    queue: [
      { url: 'content://x/1', title: 'Local', file: 'a.mod', local: true },
      { url: 'https://modland.com/pub/modules/Protracker/4-Mat/two.mod', title: 'Two', file: 'two.mod' },
    ],
    index: 0,
  });
  await new Promise((r) => setTimeout(r, 20));
  check($('title').textContent === 'Two',
    'and the mark moves off a row the page could never start');

  // --- the tunes inside one file (C23) ------------------------------------------------------------
  //
  // **At the end, and with its own queue.** These press transport buttons and post messages to the
  // worklet, which moves the index and the queue; running them in the middle of the sequence above
  // made four unrelated checks fail, which is a fixture problem rather than a defect and cost ten
  // minutes to see.
  console.log('\nsubsongs:');
  window.__api.setQueue(['https://modland.com/pub/modules/Protracker/4-Mat/a.mod',
                         'https://modland.com/pub/modules/Protracker/4-Mat/b.mod']);
  await acknowledgeOpen(() => window.__api.playAt(0), {
    describe: 'title\tThree Tunes', duration: 60, subsongs: 3, current: 0,
    canSeek: true, preferredRate: 44100, rate: 44100,
  });
  await new Promise((r) => setTimeout(r, 20));
  check($('subsongbar').hidden === false, 'a file with several tunes offers the switch');
  check($('allsubsongs').getAttribute('aria-checked') === 'false', 'and it starts off');

  window.__toWorklet.length = 0;
  await acknowledgeOpen(() => $('next').click(), {
    describe: 'title\tThree Tunes', duration: 60, subsongs: 3, current: 0,
    canSeek: true, preferredRate: 44100, rate: 44100,
  });
  check(!window.__toWorklet.some((m) => m.type === 'subsong'),
    'with it off, next is the queue\'s business and the file is not walked');

  $('allsubsongs').click();
  check($('allsubsongs').getAttribute('aria-checked') === 'true', 'the switch turns on');
  window.__toWorklet.length = 0;
  $('next').click();
  check(window.__toWorklet.some((m) => m.type === 'subsong' && m.index === 1),
    'and now next asks for the second tune instead of the second file');

  // The worklet answers with the tune's own length and title -- one file, three durations.
  window.__api.onWorklet({
    type: 'subsong', index: 1, duration: 42, describe: 'title\tSecond Tune',
  });
  await new Promise((r) => setTimeout(r, 20));
  check($('np-title').textContent === 'Second Tune', 'and the panel follows it');
  check(window.document.querySelectorAll('.subsong')[1]?.getAttribute('aria-pressed') === 'true',
    'with the right chip marked, from the answer rather than from the click');

  window.__toWorklet.length = 0;
  window.__api.onWorklet({ type: 'ended' });
  await new Promise((r) => setTimeout(r, 20));
  check(window.__toWorklet.some((m) => m.type === 'subsong' && m.index === 2),
    'and the end of a tune moves to the next one inside the file');

  // **The loop that made next play the second tune for ever** (`docs/STATUS.md` C30). The page
  // takes its position from the worklet's answer, and a backend that always answered zero left it
  // asking for tune 2 on every press. The answer is what is checked here, not the request.
  window.__api.onWorklet({ type: 'subsong', index: 2, duration: 30, describe: 'title\tThird' });
  await new Promise((r) => setTimeout(r, 20));
  check(window.document.querySelectorAll('.subsong')[2]?.getAttribute('aria-pressed') === 'true',
    'the chip follows the answer, so the third tune is lit while it plays');
  window.__toWorklet.length = 0;
  $('next').click();
  check(!window.__toWorklet.some((m) => m.type === 'subsong'),
    'and next off the last tune leaves the file rather than replaying it');

  // **Back walks the file too**, which it did not (`docs/STATUS.md` C31). The phone has done this
  // since subsongs existed; the page only ever had the forward half.
  window.__api.onWorklet({ type: 'subsong', index: 2, duration: 30, describe: 'title\tThird' });
  window.__toWorklet.length = 0;
  $('prev').click();
  check(window.__toWorklet.some((m) => m.type === 'subsong' && m.index === 1),
    'back steps to the tune before, not out of the file');

  // And a long press means the opposite of a short one -- past the file -- exactly as
  // `ui/PlayerDock.kt` binds it. This page had the two the wrong way round.
  window.__toWorklet.length = 0;
  $('next').dispatchEvent(new window.Event('pointerdown'));
  await new Promise((r) => setTimeout(r, 600));
  check(!window.__toWorklet.some((m) => m.type === 'subsong'),
    'holding next leaves the file rather than stepping inside it');
  $('next').dispatchEvent(new window.Event('pointerup'));

  $('allsubsongs').click();

  // --- the sliders fill in behind the handle (C21) ------------------------------------------------
  console.log('\nsliders:');
  // A new actual open retires the preceding test's pending subsong command.
  window.__api.setQueue(['https://modland.com/pub/modules/Protracker/4-Mat/slider.mod']);
  await acknowledgeOpen(() => window.__api.playAt(0), {
    describe: 'title\tOnly', duration: 60, subsongs: 1, current: 0,
    canSeek: true, preferredRate: 44100, rate: 44100,
  });
  window.__api.onWorklet({ type: 'position', seconds: 15 });
  await new Promise((r) => setTimeout(r, 20));
  check($('seek').style.getPropertyValue('--fill') === '25%',
    'a quarter through the tune is a quarter of the track coloured');
  check($('volume').style.getPropertyValue('--fill') === '100%',
    'and the volume slider is painted the same way');

  // --- play, on a track that has reached its end (C24) ---------------------------------------------
  console.log('\nreplay:');
  window.__api.setQueue(['https://modland.com/pub/modules/Protracker/4-Mat/only.mod']);
  window.__api.onWorklet({
    type: 'opened', describe: 'title\tOnly', duration: 10, subsongs: 1, current: 0,
    canSeek: true, preferredRate: 44100, rate: 44100,
  });
  window.__api.onWorklet({ type: 'ended' });
  await new Promise((r) => setTimeout(r, 20));
  check($('playglyph').getAttribute('d') !== 'M6 5h4v14H6zm8 0h4v14h-4z',
    'one track, no repeat: reaching the end stops it');
  window.__toWorklet.length = 0;
  $('playpause').click();
  await new Promise((r) => setTimeout(r, 40));
  check(window.__toWorklet.some((m) => m.type === 'rewind'),
    'and pressing play then starts it again instead of doing nothing');
}

// --- the engine's shape, if it has been built -------------------------------------------------
//
// **This catches the failure that costs an hour every time**: the page or the worklet calls a
// function the engine does not export, because the engine was not rebuilt after the C changed. It
// is a grep, and it is the difference between "silence in the browser" and a line of output here.
if (fs.existsSync('web/vendor/engine.mjs')) {
  console.log('\nengine:');
  const glue = fs.readFileSync('web/vendor/engine.mjs', 'utf8');
  const callers = ['web/src/processor.js', 'web/src/decoder-input.js', 'web/src/app.js', 'scripts/probe-web.mjs'];
  const wanted = new Set();
  for (const file of callers) {
    for (const m of fs.readFileSync(file, 'utf8').matchAll(/\b_(pt_\w+)\b/g)) wanted.add(m[1]);
  }
  const missing = [...wanted].filter((name) => !glue.includes(`_${name}`));
  check(wanted.size > 0, `${wanted.size} engine functions are called`);
  check(missing.length === 0,
    missing.length ? `the built engine is missing: ${missing.join(', ')}` : 'and the built engine exports all of them');
}

// --- playlists that survive a reload (PLAN_WEB_LIBRARY S2) --------------------------------------
//
// Driven through the page's own store rather than through the DOM, because what S2 promises is not
// a dialog -- it is that the queue comes back. A real IndexedDB is behind it (fake-indexeddb), so
// a broken store fails here rather than in a browser.
{
  console.log('\nplaylists:');
  const store = await import(path.resolve('web/src/store.js'));

  // A handoff writes the phone's playlist, and it is the one that cannot be deleted.
  await store.playlists.save({ id: store.PHONE, name: 'From the phone', tracks: [{ url: 'a', name: 'A' }], index: 0 });
  await store.playlists.remove(store.PHONE);
  check((await store.playlists.get(store.PHONE))?.tracks.length === 1,
    'the phone\'s playlist cannot be deleted — it is a view, not a document');

  await store.playlists.save({ id: 'p-zebra', name: 'Zebra', tracks: [], index: 0 });
  await store.playlists.save({ id: 'p-alpha', name: 'Alpha', tracks: [], index: 0 });
  // **Checked for what they are, not for what else is there.** These counted every playlist in the
  // database and expected exactly their own, which held only while nothing earlier had saved one yet
  // -- a timing the paste check's Save changed. The order and the deletion are the point.
  const names = (await store.playlists.all()).map((p) => p.name);
  const rest = names.slice(1);
  check(names[0] === 'From the phone', 'and it sorts first, whatever it is called');
  check(rest.join() === [...rest].sort((x, y) => x.localeCompare(y)).join() && rest.indexOf('Alpha') < rest.indexOf('Zebra'),
    'with the rest by name');

  const before = (await store.playlists.all()).length;
  await store.playlists.remove('p-zebra');
  check(!(await store.playlists.get('p-zebra')) && (await store.playlists.all()).length === before - 1,
    'a playlist somebody made can be deleted');

  // The bytes a phone sent are deliberately not kept: they are somebody else's music, they are the
  // largest thing in a queue by far, and a page that hoards them quietly is not what this is.
  await store.playlists.save({
    id: 'p-bytes', name: 'With bytes', index: 0,
    tracks: [{ url: 'x', name: 'X', file: 'x.mod' }],
  });
  const back = await store.playlists.get('p-bytes');
  check(back.tracks[0].data === undefined, 'and a saved track carries no audio with it');

  await store.settings.set('active', 'p-alpha');
  check((await store.settings.get('active')) === 'p-alpha', 'the page remembers which one was showing');
  check((await store.settings.get('nothing', 'fallback')) === 'fallback', 'and answers for what it has never been told');
}

// --- the index, as buckets (PLAN_WEB_LIBRARY S3) ------------------------------------------------
{
  console.log('\ncatalogue:');
  const archive = await import(path.resolve('web/src/catalogue.js'));

  // A slice of Modland's real shape, including the two things that make its paths awkward: an
  // author with a slash in it, and a name that is nothing but punctuation.
  const index = [
    '20000\tProtracker/4-Mat/elysium.mod',
    '30000\tProtracker/4-Mat/another.mod',
    '40000\tProtracker/Jester (Volker Tripp)/elysium.mod',
    '50000\tImpulsetracker/Wayfinder/!!uu !! !!.it',
    '60000\tCoop/Alice & Bob/together.mod',
    '70000\tOctamed/Unknown/x.med',
  ].join('\n');

  // --- the zip, whose tail is what Firefox refused (C33) ----------------------------------------
  //
  // Node's DecompressionStream ignores what follows a deflate stream and Firefox does not, so
  // asking node cannot reproduce the failure a browser sees.
  // What *can* be checked anywhere is that the member's bounds are computed rather than guessed.
  {
    const zlib = await import('zlib');
    const payload = Buffer.from('12345\tProtracker/4-Mat/elysium.mod\n');
    const deflated = zlib.deflateRawSync(payload);
    const name = Buffer.from('allmods.txt');

    const build = (sizeInLocalHeader) => {
      const local = Buffer.alloc(30);
      local.writeUInt32LE(0x04034b50, 0);
      local.writeUInt16LE(sizeInLocalHeader ? 0 : 0x08, 6);      // bit 3: "the size is elsewhere"
      local.writeUInt32LE(sizeInLocalHeader ? deflated.length : 0, 18);
      local.writeUInt32LE(payload.length, 22);
      local.writeUInt16LE(name.length, 26);
      const central = Buffer.alloc(46);
      central.writeUInt32LE(0x02014b50, 0);
      central.writeUInt32LE(deflated.length, 20);
      central.writeUInt32LE(payload.length, 24);
      central.writeUInt16LE(name.length, 28);
      const eocd = Buffer.alloc(22);
      eocd.writeUInt32LE(0x06054b50, 0);
      eocd.writeUInt16LE(1, 8);
      eocd.writeUInt16LE(1, 10);
      eocd.writeUInt32LE(central.length + name.length, 12);
      eocd.writeUInt32LE(30 + name.length + deflated.length, 16);
      return Buffer.concat([local, name, deflated, central, name, eocd]);
    };

    for (const [where, zip] of [['in the local header', build(true)], ['only in the central directory', build(false)]]) {
      const buffer = zip.buffer.slice(zip.byteOffset, zip.byteOffset + zip.byteLength);
      const { start, end } = archive.memberBounds(buffer);
      const got = zlib.inflateRawSync(Buffer.from(buffer.slice(start, end))).toString();
      check(end === start + deflated.length && got === payload.toString(),
        `the member's bytes are found when its length is ${where}`);
      check(end < zip.byteLength,
        `and the ${zip.byteLength - end} bytes of zip after it are not fed to the decompressor`);
    }
  }

  const { records, tracks, buckets, formats } = archive.toRecords(index);
  // Stored, then searched, through a real IndexedDB -- because search reads by key range and a
  // range query is the one thing a plain object could not have stood in for.
  const { catalogue: store } = await import(path.resolve('web/src/store.js'));
  await store.clear('modland:');
  await store.putAll(records, 100);
  check(tracks === 6, 'every row becomes a track');
  check(buckets === 5, 'and rows sharing a format and author share a bucket');
  check(formats === 4, 'with the formats counted');
  // 5 buckets + 4 author lists + 1 format list + the title shards, one per two-character start.
  const titleShards = records.filter((r) => r.key.startsWith('modland:titles:'));
  check(records.length === 10 + titleShards.length, 'stored as buckets, the lists, and nothing else');
  check(titleShards.length === 5,
    'titles are sharded by their first two characters — el, an, !!, to, x (one is a single letter, padded)');
  const bang = titleShards.find((r) => r.key === 'modland:titles:!!');
  check(bang?.entries[0][0] === '!!uu !! !!.it',
    'and a shard carries the title, its format and its author — no second lookup to play a hit');

  const formatList = records.find((r) => r.key === 'modland:formats').formats.map((f) => f.name);
  check(formatList.join(',') === 'Coop,Impulsetracker,Octamed,Protracker', 'formats come out sorted');
  const fourMat = records.find((r) => r.key === 'modland:tracks:Protracker/4-Mat');
  check(fourMat.tracks.length === 2, 'a bucket holds its own tracks');
  check(fourMat.tracks[0].s === 20000, 'with the size the index gave');

  check(archive.urlFor('Coop', 'Alice & Bob', 'together.mod')
        === 'https://modland.com/pub/modules/Coop/Alice%20%26%20Bob/together.mod',
    'and an author with a space and an ampersand still addresses');

  console.log('\nsearch:');
  const { hits } = await archive.searchTitles('elysium');
  check(hits.length === 2, 'a title is found wherever it lives');
  check(hits.every((h) => h.url.startsWith('https://modland.com/')), 'and comes back playable');
  // The reason every shard is read rather than one: a person typing a name means the middle of it
  // as often as the start.
  const inside = await archive.searchTitles('gether');
  check(inside.hits[0]?.name === 'together.mod', 'including from the middle of a name');
  check((await archive.searchTitles('!!uu')).hits[0]?.name === '!!uu !! !!.it',
    'and a name that is mostly punctuation');
  check((await archive.searchTitles('e')).hits.length === 0, 'one letter is not a search');

  const people = await archive.searchAuthors('mat');
  check(people.length === 1 && people[0].author === '4-Mat', 'an author is found by part of a name');
  check(people[0].format === 'Protracker' && people[0].count === 2,
    'with where they are filed and how much is there');
}

// --- Browse plays without touching the playlist -------------------------------------------------
//
// **The phone's model.** Without it, searching and pressing one tune turns the playlist into every
// result on the screen. On the phone a result plays with the playlist left alone, and only what is
// added stays -- so that is what is checked: search answers with tunes, a press plays one from a
// list that is not the playlist, and Add is the only way in.
if (window.__api) {
  console.log('\nBrowse plays without touching the playlist:');
  const { catalogue: store, playlists: saved } = await import(path.resolve('web/src/store.js'));
  await store.putAll([{ key: 'modland:meta', tracks: 6, total: 6, formats: 4, buckets: 5, fingerprint: 'x' }]);
  const settle = () => new Promise((r) => setTimeout(r, 20));
  const rows = () => [...$('browselist').children];
  const button = (li, cls) => li.querySelector(`.${cls}`);

  // The phone's list is showing, which is where a fresh page starts.
  window.__api.receive({
    queue: [{ url: 'https://modland.com/pub/modules/Protracker/4-Mat/one.mod', title: 'One' }],
    index: 0,
  });
  await settle();

  // Browsing writes into nothing now, so it is not shut on the phone's list.
  window.__api.showPanel('browse');
  await window.__api.browseTo([]);
  // The search field is Search's (the owner, 2026-09-23), so the root offers the row, not the field.
  check($('browsesearch').hidden && rows().some((li) => li.textContent.startsWith('Online catalogues'))
        && rows().some((li) => li.textContent.startsWith('Search')),
    'Browse opens whole on the phone\'s list, search and archive both -- the field only in Search');
  rows().find((li) => li.textContent.startsWith('Search')).click();
  await settle();
  check(!$('browsesearch').hidden && $('browsetitle').textContent === 'Search',
    'choosing Search shows the field, as on the phone');
  await window.__api.browseTo([]);
  check(!$('browse').hidden && window.document.querySelector('main').hidden && !window.document.querySelector('footer').hidden,
    'and stands where the list stands, with the dock still under it');

  await window.__api.runSearch('mat');
  check(rows().length === 2 && rows().every((li) => li.classList.contains('btrack') && li.dataset.url),
    'a search answers with tunes, never with a folder');
  check(rows().map((li) => li.querySelector('.bname').textContent).sort().join() === 'another.mod,elysium.mod',
    'and an author found by name brings their tunes, the ones whose titles do not match included');
  check(rows().every((li) => li.querySelector('.bmeta')?.textContent === 'Protracker/4-Mat'),
    'each saying where it lives');
  check(rows().every((li) => button(li, 'badd')?.querySelector('svg') && button(li, 'badd').textContent === 'Add'
                             && button(li, 'bmore')?.querySelector('svg')),
    'with Add, icon and label, and the tune\'s menu beside it');

  // Add on the phone's list asks where, and closing that goes back to Browse.
  button(rows()[0], 'badd').click();
  await settle();
  check(!$('addto').hidden && $('browse').hidden, 'Add on the phone\'s list asks which playlist, since that one is never written');
  $('addto').querySelector('[data-close]').click();
  check($('addto').hidden && !$('browse').hidden, 'and closing the question goes back to Browse, results and all');
  check(rows().length === 2, 'which kept its results');
  const phoneBefore = window.__api.queueNow().join();

  // One of the reader's own playlists, with one tune in it.
  const mine = 'https://modland.com/pub/modules/Coop/Alice%20%26%20Bob/together.mod';
  await saved.save({ id: 'p-browse', name: 'Mine', tracks: [{ url: mine, name: 'together.mod' }], index: 0 });
  await window.__api.switchTo('p-browse');
  window.__api.showPanel('browse');
  await window.__api.runSearch('elysium');
  check(rows().length === 2, 'searching again, from a playlist of his own');

  rows()[0].click();
  await settle();
  const session = window.__api.awayState();
  check(session?.kind === 'browse' && window.__api.queueNow().length === 2
        && window.__api.queueNow().join() === rows().map((li) => li.dataset.url).join(),
    'pressing a tune plays it from the results, which are what next and previous walk');
  check(session.stash.queue.map((t) => t.url).join() === mine && !window.__api.dirtyNow(),
    'and the playlist is untouched, with nothing waiting to be saved');
  check(!$('browse').hidden && rows()[0].classList.contains('playing'),
    'Browse stays open on the results, marking the one playing');
  check($('playlistname').textContent === 'Browse', 'the name at the top says where the music comes from');
  check(window.__api.queueNow().join() !== phoneBefore, 'nothing of this reached the phone\'s list either');

  button(rows()[1], 'badd').click();
  await settle();
  check(session.stash.queue.map((t) => t.url).join() === `${mine},${rows()[1].dataset.url}`,
    'Add appends the tune to the playlist waiting underneath');
  check(window.__api.dirtyNow(), 'as an edit waiting for Save, the phone\'s rule');
  check(button(rows()[1], 'badd').disabled && button(rows()[1], 'badd').textContent === 'Added'
        && button(rows()[1], 'badd').querySelector('svg'),
    'and the row says it is in there now');
  check(window.__api.queueNow().length === 2, 'while the results playing are left as they were');

  // The tune's menu.
  button(rows()[0], 'bmore').click();
  const menu = [...$('menu').children];
  check(menu.map((b) => b.textContent).join('|')
        === "Select|Add to another playlist|Add to queue|Information|More from this author|Share",
    'the tune\'s menu has the phone\'s actions');
  check(menu.every((b) => b.querySelector('svg')), 'each with its icon');
  // The icon beside its word, centred on it: a later rule once made every item a block and left the
  // icons floating above the text.
  const item = window.getComputedStyle(menu[0]);
  check(item.display === 'flex' && item.alignItems === 'center' && item.gap === '12px',
    'laid out as a row, the icon centred beside its word');
  menu.find((b) => b.textContent === 'Share').click();
  await new Promise((r) => setTimeout(r, 20));
  check([...$('menu').children].map((b) => b.textContent).join('|')
        === 'Back|Save the file|Share as audio|Copy a link|Share with Protracktor',
    'and its Share opens the same four ways as a playlist row\'s');
  $('menu').hidden = true;
  menu.find((button) => button.textContent === 'More from this author').click();
  await settle();
  check($('browsetitle').textContent === 'Protracker / 4-Mat' && !$('browsesearch').value,
    'More from this author walks to their folder, out of the search');
  check(rows().every((li) => li.classList.contains('btrack')) && rows().length === 2,
    'whose tunes are rows of the same kind');
  // W9: a jump lands three levels deep without passing through them, so the first Back leaves
  // Browse for where you were -- the phone's `browseBack` -- even when the jump was made from inside
  // Browse, as here from a search (W-D4 a).
  $('browseback').click();
  await settle();
  check($('browse').hidden && !window.document.querySelector('main').hidden,
    'Back after More from this author leaves Browse in one press, not one level per press');
  // Walked there by hand, the same folder climbs one level at a time, as it always did.
  window.__api.showPanel('browse');
  await window.__api.browseTo(['modland', 'Protracker', '4-Mat']);
  $('browseback').click();
  await settle();
  check(!$('browse').hidden && $('browsetitle').textContent === 'Protracker',
    'a folder reached by hand is climbed out of one level at a time');
  window.__api.showPanel('browse');
  await window.__api.browseTo(['modland', 'Protracker', '4-Mat']);

  // Out of Browse and back to the playlist: the added tune is there, and Save is offered.
  window.__api.showPanel(null);
  check(!window.document.querySelector('main').hidden && !$('randomhead').hidden,
    'closing Browse leaves the music playing, under a heading that says where from');
  window.__api.endSession();
  await settle();
  check(window.__api.awayState()?.kind === 'browse' && window.__api.editorShown()
        && window.__api.editorNow().order.tracks.length === 2 && window.__api.editorNow().order.tracks[0].url === mine,
    'returning reveals the selected playlist without replacing the Browse playback source');
  check(!$('tab-save').hidden, 'and Save offered for it');

  // Adding with nothing played from Browse goes straight into the list on screen.
  window.__api.showPanel('browse');
  await window.__api.browseTo(['modland', 'Protracker', '4-Mat']);
  const other = rows().find((li) => !button(li, 'badd').disabled);
  const inList = rows().map((li) => window.__api.editorNow().order.tracks.some((track) => track.url === li.dataset.url));
  check(rows().every((li, i) => button(li, 'badd').disabled === inList[i]) && other,
    'a folder shows which of its tunes the playlist already has');
  button(other, 'badd').click();
  check(window.__api.editorNow().order.tracks.length === 3 && window.__api.editorNow().order.tracks[2].url === other.dataset.url,
    'Add appends to the selected playlist while Browse keeps its source');
  await window.__api.discardEdits();
  await settle();
  check(window.__api.editorNow().order.tracks.map((track) => track.url).join() === mine, 'Discard restores only the selected playlist');
  check(rows().filter((li) => button(li, 'badd').disabled).length === 0,
    'and Browse\'s rows stop saying they are in it');

  $('browseback').click();
  await settle();
  check($('browsetitle').textContent === 'Protracker', 'Back goes up one level');
  $('browsesearch').value = 'elysium';
  await window.__api.runSearch('elysium');
  check($('browsetitle').textContent === 'Search' && !$('browseback').hidden
        && $('browsenote').textContent.startsWith('2 matching tracks.'),
    'a search says what it found, and offers Back');
  // Native Everywhere search leaves in one step and retains the query/result for reentry.
  const retainedSearch = window.__api.searchNow().result;
  $('browseback').click();
  await settle();
  check($('browsesearch').value === 'elysium' && $('browsetitle').textContent === 'Browse' && $('browsesearch').hidden,
    'Back leaves Everywhere Search without destroying its query');
  [...$('browselist').children].find((li) => li.textContent.startsWith('Search')).click();
  await settle();
  check(!$('browsesearch').hidden && window.__api.searchNow().result === retainedSearch,
    'Search reentry shows the retained result without a hidden rerun');
  await window.__api.browseTo([]);
  window.__api.showPanel(null);
  await saved.remove('p-browse');
  await window.__api.switchTo('phone');

  // Pasting still replaces the list on screen, so on the phone's list it is still refused.
  const beforePaste = $('title').textContent;
  $('urls').value = 'https://modland.com/pub/modules/Protracker/Other/y.mod';
  $('load').click();
  await settle();
  check($('title').textContent === beforePaste,
    'a pasted address leaves the phone\'s queue alone');
  check($('pastenote').textContent.includes('Switch to one of your own'), 'and says so');
  $('urls').value = '';
  window.__api.showPanel(null);
  await store.clear('modland:meta');
}

// --- only what this browser can play ------------------------------------------------------------
//
// The list is the phone's (`SupportedFormatsFileTest` holds them together); what these check is the
// page's half: that it reads the real file, drops exactly what the engine says it lacks, counts
// what it drops, and **says so**, which is the condition on which anything is left out at all.
{
  console.log('\nonly what this browser can play:');
  const archive = await import(path.resolve('web/src/catalogue.js'));
  const table = archive.parseFormats(fs.readFileSync('web/src/formats.tsv', 'utf8'));
  const browser = 'openmpt:0.8.9;sc68:3.0.0b;asap:8.0.0;gme:0.6.5;sidplayfp:3.1.1;minimp3:ea99364;zxtune:none;uade:none';
  const phone = browser.replace(';zxtune:none', '').replace(';uade:none', '');

  check(table.extensions.size > 100 && table.prefixes.size > 10, 'the real list is read, extensions and prefixes');
  // C148: the phone's catalogue-only prefixes are read apart, and make no file a tune on the page.
  check(table.cataloguePrefixes.has('xm') && !table.prefixes.has('xm') && !table.extensions.has('catalogue-prefix')
    && !archive.playable(table, new Set())('it.jpg'), 'catalogue-only prefixes are kept apart from the page\'s rules');
  // C88: a directory whose files nothing here plays is not offered, whatever the names say -- and the
  // same name elsewhere still is. The index keeps the rows; only the verdict changes.
  {
    const decide = archive.playable(table, archive.absentDecoders(phone));
    check(table.directories.has('FamiTracker') && table.directories.has('Deflemask') && table.directories.has('Music Editor'),
      'the refused directories are read from the list');
    check(!decide('route_19.ftm', 'FamiTracker') && !decide('sms.dmf', 'Deflemask') && !decide('minirave.med', 'Music Editor'),
      'a file in a refused directory is not offered');
    check(decide('tune.med', 'OctaMED MMD1') && decide('route_19.ftm', undefined),
      'the same names elsewhere, or with no directory to go by, still are');
    const { records } = archive.toRecords('100\tFamiTracker/A-KouZ1/route_19.ftm\n200\tProtracker/4-Mat/elysium.mod\n', 'modland', decide);
    const held = records.filter((r) => r.tracks).flatMap((r) => r.tracks.map((e) => `${r.key}:${e.t}=${e.p}`));
    check(held.some((h) => h.endsWith('route_19.ftm=0')) && held.some((h) => h.endsWith('elysium.mod=1')),
      'an index keeps the refused row, unoffered, beside the rest');
    const without = { ...table, directories: new Set() };
    check(archive.indexFingerprint(phone, table) !== archive.indexFingerprint(phone, without),
      'and a change to the refused directories changes the fingerprint, so stored indexes re-decide');
  }
  check([...archive.absentDecoders(browser)].sort().join() === 'uade,zxtune', 'the browser engine lacks exactly ZXTune and UADE');
  check(archive.platformOf(table, 'zoolook.mod') === 'Amiga' && archive.platformOf(table, 'mod.zoolook') === 'Amiga',
    'a file\'s machine comes from its extension or its Amiga prefix');
  check(archive.platformOf(table, 'Commando.sid') === 'Commodore 64' && archive.platformOf(table, 'a.pt3') === 'ZX Spectrum',
    'for every machine the list names');
  check(archive.platformOf(table, 'notes.txt') === null && archive.platformOf(table, 'README') === null,
    'and nothing for a name no machine claims');
  check(archive.absentDecoders(phone).size === 0 && archive.absentDecoders('').size === 0,
    'and absence is only ever what the engine says, never inferred from silence');

  const here = archive.playable(table, archive.absentDecoders(browser));
  const there = archive.playable(table, archive.absentDecoders(phone));
  check(!here('bomb.pt3') && there('bomb.pt3'), 'a Spectrum tune is dropped without ZXTune and kept with it');
  check(!here('warhawk remix.ym'), 'and so is a YM, which the old hand-kept list missed');
  check(here('epic.psm'), 'psm is kept: libopenmpt plays it, whatever ZXTune does');
  check(here('fast.ahx'), 'ahx is kept: HivelyTracker is never named in the fingerprint and is always there');
  check(here('mod.title') && here('ELYSIUM.MOD'), 'an Amiga prefix name and an upper-case extension are both kept');
  check(!here('holiday.jpg') && !archive.onPhone(table)('holiday.jpg'), 'and a photograph is kept by neither');
  check(archive.onPhone(table)('bomb.pt3'), 'the phone would keep the Spectrum tune the browser drops');
  check(!here('mdat.turrican') && there('mdat.turrican') && !here('alfred chicken.dw') && there('alfred chicken.dw'),
    'an Amiga custom tune is the phone\'s alone: UADE is a second process and the page cannot start one');
  check(archive.platformOf(table, '5th gear.soc') === 'Atari ST', 'and an ST replay UADE plays is still an Atari ST tune');

  // **The index keeps every row now** (`docs/ROADMAP_FORMATS.md` step 0), and what plays is decided
  // where it is read. This used to check `filterIndex`, which dropped rows at download time and
  // made the index a function of the format list — so one format added cost every user the whole
  // 5.76 MB again.
  const built = archive.toRecords([
    '1\tProtracker/4-Mat/elysium.mod', '2\tSpectrum/PT3/x/bomb.pt3', '3\tYM/Hippel/zynaps.ym',
    '4\tPictures/me/holiday.jpg', '', 'no tab here',
  ].join('\n'), 'modland', here);
  check(built.total === 4, 'every listed tune is stored, and blank or malformed lines are not');
  check(built.tracks === 1, 'and only one of the four counts as playable here');
  const bucketed = built.records
    .filter((r) => r.tracks)
    .flatMap((r) => r.tracks.map((e) => `${e.t}:${e.p}`))
    .sort();
  check(bucketed.join(',') === 'bomb.pt3:0,elysium.mod:1,holiday.jpg:0,zynaps.ym:0',
    'every row is kept, each carrying whether this build can open it', bucketed.join(','));
  // The derived records are the ones Browse and search read, and they hold only what plays.
  const titles = built.records.filter((r) => r.entries).flatMap((r) => r.entries.map((e) => e[0]));
  check(titles.join(',') === 'elysium.mod', 'the searchable titles are only the playable ones',
    titles.join(','));
  check(built.records.filter((r) => r.authors).flatMap((r) => r.authors).length === 1,
    'and an author with nothing playable is not offered');

  check(archive.indexFingerprint(browser, table) !== archive.indexFingerprint(phone, table),
    'an index built by another engine reads as another index');
  const grown = archive.parseFormats(fs.readFileSync('web/src/formats.tsv', 'utf8') + '\nextension\tnew\topenmpt\n');
  check(archive.indexFingerprint(browser, table) !== archive.indexFingerprint(browser, grown),
    'and so does one built by another list — the phone lost 5,558 files to that once');

  if (window.__api) {
    const { catalogue: store } = await import(path.resolve('web/src/store.js'));
    await window.__api.switchTo('p-test');

    // An index from before step 0: it holds only what the build of the day accepted.
    await store.putAll([{ key: 'modland:meta', tracks: 315294, total: 516107,
                          formats: 90, buckets: 32212, fingerprint: 'x' }]);
    await window.__api.browseTo(['catalogues']);
    check($('browsenote').textContent.includes("holds 315,294 of Modland's 516,107"),
      'Browse says how much of Modland a partial index holds');

    // And one written since, which holds the archive and offers what it can open. The distinction
    // is the point of step 0 and the page has to state it, or "the other 200,813" reads as a
    // download somebody still owes.
    await store.putAll([{ key: 'modland:meta', tracks: 342169, total: 516107, complete: true,
                          formats: 90, buckets: 32212, fingerprint: 'x' }]);
    await window.__api.browseTo(['catalogues']);
    check($('browsenote').textContent.includes("holds all 516,107 of Modland's tunes and can play 342,169"),
      'a whole index says it holds everything and plays some of it',
      $('browsenote').textContent);
    check($('browsenote').textContent.includes('already here if it learns one'),
      'and that a format arriving later needs no download');

    // An index from before the page filtered at all: no counts, every row.
    await store.putAll([{ key: 'modland:meta', tracks: 516107, formats: 339, buckets: 43721, fingerprint: 'x' }]);
    await window.__api.browseTo(['catalogues']);
    // Under Modland's own row now, in the error colour and in words (W8, the phone's catalogue_stale).
    check([...$('browselist').querySelectorAll('.bwarn')].some((n) => n.textContent.includes('Downloading it again (5.76 MB)')),
      'an index built before the filter says why it should be downloaded again, before it is');

    await store.clear('modland:');
    await window.__api.switchTo('phone');
  }
}

// --- every list behaves like the phone's ---------------------------------------------------------
//
// jsdom lays nothing out, so where a row ends up cannot be checked here; **whether the page asks to
// scroll, and how**, can. Each call is recorded by a stand-in for `scrollIntoView`.
if (window.__api) {
  console.log('\nlists keep the playing row in view:');
  const scrolls = [];
  const original = window.HTMLElement.prototype.scrollIntoView;
  // **Where the row was, recorded when it is asked for.** `playAt` draws the playlist again once the
  // tune opens, replacing every row -- so an element kept for later is detached by the time it is
  // looked at, and its list reads as none. The first version of this check failed on exactly that.
  window.HTMLElement.prototype.scrollIntoView = function (options) {
    const list = this.parentElement;
    scrolls.push({ list: list?.id, at: list ? [...list.children].indexOf(this) : -1, options });
  };
  const { catalogue: store } = await import(path.resolve('web/src/store.js'));
  try {
    await window.__api.switchTo('p-lists');
    const name = (n) => `t${n}.mod`;
    const url = (n) => `https://modland.com/pub/modules/Protracker/Lister/${name(n)}`;
    window.__api.setQueue([1, 2, 3, 4].map((n) => ({ url: url(n), name: name(n), file: name(n),
                                                     meta: 'Modland/Protracker/Lister' })), 0);
    window.__api.render();
    check(scrolls.length === 0, 'arriving at a list does not scroll it');

    await window.__api.playAt(2);
    const inQueue = scrolls.filter((s) => s.list === 'queue');
    check(inQueue.length === 1 && inQueue[0].at === 2 && inQueue[0].options?.block === 'nearest',
      'a new playing row is revealed once, by the least scroll that shows it');

    scrolls.length = 0;
    window.__api.render();
    check(scrolls.length === 0, 'drawing the list again does not scroll it');

    await store.putAll([{ key: 'modland:tracks:Protracker/Lister',
                          tracks: [1, 2, 3, 4].map((n) => ({ t: name(n), s: 1000 })) }]);
    window.__api.showPanel('browse');
    await window.__api.browseTo(['modland', 'Protracker', 'Lister']);
    const marked = [...$('browselist').children].filter((r) => r.classList.contains('playing'));
    check(marked.length === 1 && marked[0] === $('browselist').children[2],
      'Browse marks the tune that is playing, and only that one');
    check(scrolls.length === 0, 'and opening it does not scroll to it');

    await window.__api.playAt(3);
    const inBrowse = scrolls.filter((s) => s.list === 'browselist');
    check(inBrowse.length === 1 && inBrowse[0].at === 3
          && $('browselist').children[3].classList.contains('playing')
          && !$('browselist').children[2].classList.contains('playing'),
      'when the tune changes with Browse open, Browse moves the mark and follows it by the same rule');

    window.__api.showPanel(null);
    scrolls.length = 0;
    await window.__api.playAt(1);
    check(!scrolls.some((s) => s.list === 'browselist'),
      'and a closed Browse is left alone');
  } finally {
    if (original) window.HTMLElement.prototype.scrollIntoView = original;
    else delete window.HTMLElement.prototype.scrollIntoView;
    await store.clear('modland:');
    await window.__api.switchTo('phone');
  }
}

// --- Random, in the shape the phone has ----------------------------------------------------------
if (window.__api) {
  console.log('\nrandom:');
  const archive = await import(path.resolve('web/src/catalogue.js'));
  const { catalogue: store, playlists } = await import(path.resolve('web/src/store.js'));
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));

  // One author with one tune, another with three: "uniform over tunes" and "uniform over authors"
  // give the lone author one draw in four and one in two, so the difference is visible.
  const sample = ['1\tProtracker/Solo/only.mod', '1\tProtracker/Trio/a.mod',
                  '1\tProtracker/Trio/b.mod', '1\tProtracker/Trio/c.mod'].join('\n');
  const built = archive.toRecords(sample);
  await store.clear('modland:');
  await store.putAll(built.records, 100);
  await store.putAll([{ key: 'modland:meta', tracks: built.tracks, total: built.tracks, phoneOnly: 0,
                        buckets: built.buckets, formats: built.formats, fingerprint: 'x' }]);
  const table = await archive.buildRandomTable();
  check(table.total === 4, 'the table counts every tune once');
  const draw = async (r) => (await archive.drawTrack(table, () => r))?.name;
  check(await draw(0) === 'only.mod' && await draw(0.3) === 'a.mod' && await draw(0.99) === 'c.mod',
    'a roll is uniform over tunes: the lone author gets one draw in four, not one in two');

  // A known sequence, so the record is predictable: only, a, b, c, only, a, …
  let step = 0;
  const cycle = [0, 0.3, 0.55, 0.8];
  window.__api.useRandomSource(() => cycle[step++ % cycle.length]);

  const one = 'https://example.test/one.mod';
  const two = 'https://example.test/two.mod';
  await window.__api.switchTo('p-random');
  window.__api.setQueue([one, two], 1);
  await settle(700);   // let the playlist's own save land first
  const before = JSON.stringify((await playlists.get('p-random'))?.tracks);

  await acknowledgeOpen(() => window.__api.openRandom(), {
    duration: 60, subsongs: 1, current: 0, describe: '', rate: 44100, canSeek: true,
  });
  await settle();
  check(window.__api.randomState() != null && !$('randomhead').hidden, 'Browse → Random opens the record, with its heading');
  check(window.__api.queueNow().length === 1 && window.__api.indexNow() === 0,
    'and entering plays one, with no second press');
  check($('shuffle').disabled, 'shuffle is shut while the dice runs');
  // The phone hides the chip here; the page's stays usable, because it looks like a way out.
  check($('playlistname').textContent === 'Random' && !$('playlistchip').disabled,
    'the playlist chip says where the music is coming from, and stays usable');

  window.__api.onWorklet({ type: 'ended' });
  window.__api.onWorklet({ type: 'ended' });
  await settle();
  check(window.__api.queueNow().length === 2, 'two "ended" in a row advance once — the C35 lesson');

  // Each file the engine opens reports how many tunes it holds. Nothing here opens files, so a
  // count left by an earlier check would stand -- and with "play every tune" on, next would move
  // inside that phantom file instead of along the record.
  window.__api.onWorklet({ type: 'opened', duration: 60, subsongs: 1, current: 0, describe: '' });
  // **A tap, not a bare `.click()`.** `holdToSkipFile` swallows the click that follows a long press
  // and only forgets it on the next `pointerdown` -- so a bare click after an earlier check's long
  // press on the same button is eaten, which is what this check first ran into. A finger always
  // sends `pointerdown` first; the keyboard's arrow and a media key do not, which is `docs/STATUS.md`
  // C36.
  const tap = (button) => {
    button.dispatchEvent(new window.Event('pointerdown'));
    button.dispatchEvent(new window.Event('pointerup'));
    button.click();
  };
  tap($('prev'));
  await settle();
  check(window.__api.indexNow() === 0, 'previous walks back through the record');
  tap($('next'));
  await settle();
  check(window.__api.indexNow() === 1 && window.__api.queueNow().length === 2,
    'next walks the record while there is a row ahead');
  tap($('next'));
  await settle();
  check(window.__api.queueNow().length === 3 && window.__api.indexNow() === 2, 'and rolls only at its end');
  check(new Set(window.__api.queueNow()).size === 3, 'no tune repeats while the pool has others');

  window.__api.removeRandomAt(0);
  check(window.__api.queueNow().length === 2 && window.__api.indexNow() === 1,
    'a row can be removed from the record, and the cursor keeps its tune');

  await settle(700);   // any save a mistake had queued would have landed by now
  check(JSON.stringify((await playlists.get('p-random'))?.tracks) === before,
    'nothing the dice did was written into the playlist');

  // A pick that will not open is walked past and leaves the record, as on the phone.
  const beforeSkip = window.__api.queueNow();
  const failedUrl = beforeSkip[beforeSkip.length - 1];
  window.__api.onWorklet({ type: 'failed', reason: 'nothing claimed it' });
  await settle();
  const afterSkip = window.__api.queueNow();
  check(!afterSkip.slice(0, -1).includes(failedUrl) && afterSkip.length === beforeSkip.length
        && window.__api.indexNow() === afterSkip.length - 1,
    'a pick that will not open is walked past, and leaves the record — it did not play');
  check($('error').textContent === '', 'without leaving a red error behind the music that followed');

  // The bar starts again with the tune, not when the engine first reports a position.
  window.__api.onWorklet({ type: 'opened', duration: 120, subsongs: 1, current: 0, describe: '' });
  window.__api.onWorklet({ type: 'position', seconds: 67 });
  const wasAt = $('elapsed').textContent;
  // A download that never finishes, so "before it is done" is something that can be looked at.
  holdTrackFetch = true;
  tap($('prev'));
  await settle(20);
  check(wasAt === '1:07' && $('elapsed').textContent === '0:00' && Number($('seek').value) === 0,
    'choosing another tune puts the bar back to the start while it is still downloading');
  holdTrackFetch = false;
  const heldUrl = window.__api.actualNow()?.url;
  $('playpause').click();   // Stop this waiter; the shared transfer may finish independently.
  releaseHeldTrackFetch(heldUrl);
  await settle();

  window.__api.endRandom();
  await settle();
  check(window.__api.randomState() != null && $('randomhead').hidden && window.__api.editorShown(), 'leaving reveals the playlist while Random remains active');
  check(window.__api.editorNow().order.tracks.map((track) => track.url).join() === `${one},${two}`
        && window.__api.editorNow().order.currentIndex === 1, 'the playlist draft keeps its original track and position');
  check($('shuffle').disabled && !$('playlistchip').disabled, 'transport still belongs to Random while playlist selection remains available');

  // Choosing a playlist from the sheet in the middle of a session leaves it for that playlist.
  await window.__api.openRandom();
  await settle();
  window.__api.choosePlaylist('p-random');
  await settle();
  check(window.__api.randomState() != null && window.__api.editorShown()
        && window.__api.editorNow().order.tracks.map((track) => track.url).join() === `${one},${two}`,
    'choosing a playlist displays its contents without ending Random');

  // "From the phone" is never written into -- by Browse, the paste box, and now by the dice.
  await window.__api.switchTo('phone');
  const phoneBefore = JSON.stringify((await playlists.get('phone'))?.tracks);
  await window.__api.openRandom();
  window.__api.onWorklet({ type: 'ended' });
  await settle(700);
  check(JSON.stringify((await playlists.get('phone'))?.tracks) === phoneBefore,
    '"From the phone" is left alone while the dice runs over it');

  // A queue arriving from elsewhere ends the session rather than landing in the record.
  window.__api.receive({ queue: [{ url: one, title: 'One' }], index: 0 });
  await settle();
  check(window.__api.randomState() == null && window.__api.queueNow().join() === one,
    'a queue from the phone ends the session and becomes what is showing');

  window.__api.useRandomSource(Math.random);
  await store.clear('modland:');
}

// --- History, the same stream kept ---------------------------------------------------------------
if (window.__api) {
  console.log('\nhistory:');
  const { catalogue: store, playlists, played } = await import(path.resolve('web/src/store.js'));
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));

  await played.clear();
  const entry = (n, name = `Tune ${n}`) => ({ url: `https://example.test/h${n}.mod`, name, meta: 'm',
                                              file: `h${n}.mod`, replayable: true });
  await played.record(entry(1));
  await played.record(entry(2));
  await played.record(entry(1, 'What it calls itself'));
  let rows = await played.recent();
  check(rows.length === 2, 'one row per tune, not per play');
  check(rows[0].url.endsWith('h1.mod') && rows[0].playCount === 2 && rows[0].name === 'What it calls itself',
    'a replay moves to the top, is counted, and takes the better title');

  // **Nothing is forgotten** (the owner, 2026-09-26): it used to keep the last 500.
  for (let n = 3; n <= 520; n++) await played.record(entry(n));
  rows = await played.recent();
  check(rows.length === 520 && rows.some((r) => r.url.endsWith('h2.mod')), 'past the 500 it used to stop at, nothing is forgotten');
  // One page read along the order of play, not the store sorted whole (review F2).
  const second = await played.page(100, 100);
  check(second.length === 100 && second.every((r, i) => r.url === rows[100 + i].url) && await played.count() === 520,
    'a page of History is its hundred, in the order they were played, and the count is all of them');
  check((await played.page(500, 100)).length === 20 && (await played.page(0, 100))[0].url === rows[0].url,
    'the last page holds what is left, and the first starts at the newest');

  // A hundred at a time, with the way on above the list rather than in it.
  await window.__api.browseTo(['history']);
  const pager = $('historypager');
  check(!pager.hidden && $('historyrange').textContent === '1–100 of 520' && $('history-newer').disabled
        && !$('history-older').disabled && $('browselist').children.length === 101,
    'History shows the newest hundred, says which, and offers the older ones');
  $('history-older').click();
  await reachPageState(() => $('historyrange').textContent === '101–200 of 520');
  check($('historyrange').textContent === '101–200 of 520' && !$('history-newer').disabled,
    'Older shows the next hundred');
  for (let page = 2; page <= 5; page++) {
    $('history-older').click();
    await reachPageState(() => $('historyrange').textContent.startsWith(`${page * 100 + 1}–`));
  }
  check($('historyrange').textContent === '501–520 of 520' && $('history-older').disabled,
    'and stops at the last page, which holds what is left');
  check([pager.querySelector('#history-newer'), pager.querySelector('#history-older')].every((b) => b.querySelector('svg')),
    'each way with its icon');

  await played.clear();
  check((await played.recent()).length === 0, 'and clearing empties it');

  // Recorded at the one place every play arrives, under the name the tune gives itself.
  await window.__api.switchTo('p-history');
  const h1 = 'https://example.test/list1.mod';
  const h2 = 'https://example.test/list2.mod';
  window.__api.setQueue([h1, h2], 0);
  await settle(700);
  const before = JSON.stringify((await playlists.get('p-history'))?.tracks);
  await window.__api.playAt(1);
  window.__api.onWorklet({ type: 'opened', duration: 10, subsongs: 1, current: 0,
                           describe: 'title\tThe Name It Gives Itself\n', canSeek: true });
  await settle();
  rows = await played.recent();
  check(rows[0]?.url === h2 && rows[0].name === 'The Name It Gives Itself',
    'a play is recorded once the engine has opened it, under its own name');

  window.__api.showPanel('browse');
  await window.__api.browseTo(['history']);
  const first = $('browselist').children[0];
  check(first?.textContent.includes('The Name It Gives Itself'), 'Browse → History lists it');
  check(first?.classList.contains('playing'), 'and marks it, by the same rule as every list');

  first.click();
  await settle();
  check(window.__api.awayState() != null && $('sessiontitle').textContent === 'Playing from your history',
    'playing from History says where it is playing from');
  await settle(700);
  check(JSON.stringify((await playlists.get('p-history'))?.tracks) === before,
    'playing from History leaves the playlist alone');
  window.__api.endSession();
  check(window.__api.awayState()?.kind === 'history' && window.__api.editorShown()
        && window.__api.editorNow().order.tracks.map((track) => track.url).join() === `${h1},${h2}`,
    'the way back reveals the playlist without replacing the History context');

  // A tune the phone handed over as bytes: kept in History, not offered for a replay it cannot keep.
  await played.record({ url: 'content://phone/owned.mod', name: 'Owned', meta: 'from the phone',
                        file: 'owned.mod', replayable: false });
  window.__api.showPanel('browse');
  await window.__api.browseTo(['history']);
  const gone = [...$('browselist').children].find((li) => li.textContent.includes('Owned'));
  check(gone?.classList.contains('gone') && gone.onclick == null,
    'a tune the page cannot play again is listed, and not offered');

  const clear = [...$('browselist').children].find((li) => li.textContent.includes('Clear the history'));
  clear.click();
  await settle();
  check((await played.recent()).length === 0, 'Clear the history empties it');

  // C37: Browse on "From the phone" with an index downloaded threw, because a helper was read
  // before its declaration. This is that state.
  await window.__api.switchTo('phone');
  await store.putAll([{ key: 'modland:meta', tracks: 3, total: 3, phoneOnly: 0, formats: 1, buckets: 1,
                        fingerprint: 'x' }]);
  let threw = null;
  try { await window.__api.browseTo([]); } catch (error) { threw = error; }
  const labels = [...$('browselist').children].map((li) => li.textContent);
  check(!threw, `Browse on the phone's list with an index held does not throw${threw ? ` (${threw.message})` : ''}`);
  // An index from before the filter: no counts, every row. This panel is all of Browse there is
  // while the phone's list shows, so if it does not say so, nothing does.
  await store.putAll([{ key: 'modland:meta', tracks: 516107, formats: 339, buckets: 43721, fingerprint: 'x' }]);
  await window.__api.browseTo(['catalogues']);
  check([...$('browselist').querySelectorAll('.bwarn')].some((n) => n.textContent.includes('Downloading it again (5.76 MB)')),
    'and an index from before the filter is called out there too, where it will be seen');
  await window.__api.browseTo([]);
  check(labels.some((t) => t.includes('Random')) && labels.some((t) => t.includes('History')),
    'and still offers Random and History, which write into no playlist');
  await window.__api.browseTo(['history']);
  check($('browsetitle').textContent === 'History', 'History opens even there');

  await store.clear('modland:');
  window.__api.showPanel(null);
}

// --- the buttons the page builds as it goes also carry icons -------------------------------------
if (window.__api) {
  console.log('\nicons on what the page builds:');
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));
  await window.__api.switchTo('p-icons');
  $('playlistchip').click();
  await settle();
  const drops = [...$('playlistlist').querySelectorAll('button')];
  check(drops.length > 0 && drops.every((b) => b.querySelector('svg')), 'every button in the playlist sheet has an icon');
  window.__api.showPanel(null);
  const { catalogue: store } = await import(path.resolve('web/src/store.js'));
  await store.putAll([{ key: 'modland:meta', tracks: 3, total: 3, phoneOnly: 0, formats: 1, buckets: 1, fingerprint: 'x' }]);
  await window.__api.browseTo([]);
  const actions = [...$('browselist').children];
  check(actions.length > 0 && actions.every((li) => li.querySelector('svg')),
    'every row at the root of Browse does something, and has an icon');
  await store.clear('modland:');
}

// --- the playlist sheet, in the phone's shape ----------------------------------------------------
if (window.__api) {
  console.log('\nthe playlist sheet:');
  const { playlists } = await import(path.resolve('web/src/store.js'));
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));
  const answers = { prompt: null, confirm: false };
  window.prompt = () => answers.prompt;
  window.confirm = () => answers.confirm;

  await playlists.save({ id: 'p-sheet', name: 'Sheet test', tracks: [{ url: 'https://example.test/s.mod', name: 's' }], index: 0 });
  await window.__api.switchTo('p-sheet');
  $('playlistchip').click();
  await settle();
  const rows = [...$('playlistlist').children];
  const mine = rows.find((li) => li.textContent.includes('Sheet test'));
  const phone = rows.find((li) => li.textContent.includes('From the phone'));
  check(mine?.firstElementChild?.className === 'pcount' && mine.firstElementChild.textContent === '1',
    'each row starts with its size, as the phone\'s does');
  check(mine?.getAttribute('aria-current') === 'true', 'and the one showing is marked');
  phone?.querySelector('.pmenu')?.click();
  check(phone && [...$('menu').querySelectorAll('button')].map((button) => button.textContent.trim()).join() === 'Export', '"From the phone" permits only read-only Export, never Rename or Delete');

  mine.querySelector('.pmenu').click();
  const items = [...$('menu').querySelectorAll('button')].map((b) => b.textContent.trim());
  check(items.join() === 'Export,Rename,Delete' && [...$('menu').querySelectorAll('button')].every((b) => b.querySelector('svg')),
    'its three dots hold Export, Rename and Delete, each with its icon');

  answers.prompt = 'Renamed';
  [...$('menu').querySelectorAll('button')].find((b) => b.textContent.includes('Rename')).click();
  await settle();
  check((await playlists.get('p-sheet'))?.name === 'Renamed' && $('playlistname').textContent === 'Renamed',
    'Rename renames it, and the chip follows');

  [...$('playlistlist').children].find((li) => li.textContent.includes('Renamed')).querySelector('.pmenu').click();
  answers.confirm = false;
  [...$('menu').querySelectorAll('button')].find((b) => b.textContent.includes('Delete')).click();
  await settle();
  check(!!(await playlists.get('p-sheet')), 'Delete asks first, and a no keeps it');
  [...$('playlistlist').children].find((li) => li.textContent.includes('Renamed')).querySelector('.pmenu').click();
  answers.confirm = true;
  [...$('menu').querySelectorAll('button')].find((b) => b.textContent.includes('Delete')).click();
  await settle();
  check(!(await playlists.get('p-sheet')) && $('playlistname').textContent === 'From the phone',
    'and a yes deletes it, leaving the phone\'s list showing');
  $('menu').hidden = true;
  window.__api.showPanel(null);
}

// --- editing one of the reader's own playlists, as on the phone ----------------------------------
if (window.__api) {
  console.log('\nediting a playlist:');
  const { playlists } = await import(path.resolve('web/src/store.js'));
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));
  const saved = async (id) => ((await playlists.get(id))?.tracks ?? []).map((t) => t.url).join();
  const menuOf = (row) => { row.querySelector('.rowmenu').click(); return [...$('menu').querySelectorAll('button')]; };

  const a = 'https://example.test/e1.mod';
  const b = 'https://example.test/e2.mod';
  const c = 'https://example.test/e3.mod';
  await window.__api.switchTo('p-edit');
  window.__api.setQueue([a, b, c], 0);
  await settle(700);

  let items = menuOf($('queue').children[1]);
  check(items.some((x) => x.textContent.trim() === 'Remove from this playlist'),
    'a row of a playlist of his own offers removal');
  check(items.every((x) => x.querySelector('svg')), 'and every item in the row menu has an icon');
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle(700);
  check(window.__api.queueNow().join() === `${a},${c}`, 'removing takes the row out, with no question first');
  check(!$('snackbar').hidden && $('snacktext').textContent.includes('Removed'), 'with the way back offered');
  check(!!$('snackundo').querySelector('svg'), 'which has an icon too');

  // As on the phone: an edit waits for Save, and Save and Discard appear only while it waits.
  check(await saved('p-edit') === `${a},${b},${c}`, 'nothing is written until Save');
  check(!$('tab-save').hidden && !$('tab-discard').hidden, 'Save and Discard appear while an edit waits');
  await window.__api.discardEdits();
  await settle();
  check(window.__api.queueNow().join() === `${a},${b},${c}` && $('tab-save').hidden,
    'Discard reads the saved list back');

  items = menuOf($('queue').children[1]);
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle();
  $('snackundo').click();
  await settle();
  check(window.__api.queueNow().join() === `${a},${b},${c}` && $('snackbar').hidden,
    'undo puts it back where it was');
  items = menuOf($('queue').children[1]);
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle();
  $('tab-save').click();
  await settle();
  check(await saved('p-edit') === `${a},${c}` && $('tab-save').hidden, 'Save writes it, and Save goes away');

  // A switch with an edit waiting asks first -- the phone's "Unsaved changes".
  await playlists.save({ id: 'p-other', name: 'Other', tracks: [], index: 0 });
  items = menuOf($('queue').children[0]);
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle();
  const choosing = window.__api.choosePlaylist('p-other');
  await settle();
  check(!$('unsaved').hidden && window.__api.queueNow().join() === c,
    'a switch with an edit waiting asks first, and has not switched');
  check([...$('unsaved').querySelectorAll('button')].every((x) => x.querySelector('svg')), 'the question\'s buttons have icons');
  window.__api.showPanel(null);
  await choosing;
  check($('unsaved').hidden && window.__api.dirtyNow() && window.__api.queueNow().join() === c,
    'closing the question keeps editing, where it was');
  const choosingAgain = window.__api.choosePlaylist('p-other');
  await settle();
  $('unsaved-save').click();
  await choosingAgain;
  await settle();
  check(await saved('p-edit') === c && $('playlistname').textContent === 'Other',
    'Save in the question writes the edit and then switches');

  // Closing the tab with an edit waiting is the browser's question, the only one there is.
  await window.__api.switchTo('p-edit');
  window.__api.setQueue([a, b, c], 0);
  await settle(700);
  items = menuOf($('queue').children[1]);
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle();
  const leaving = new window.Event('beforeunload', { cancelable: true });
  window.dispatchEvent(leaving);
  check(leaving.defaultPrevented, 'closing the tab with an edit waiting asks the browser to ask');
  await window.__api.discardEdits();
  await settle();

  // Removing what is playing stops it, rather than starting something else.
  await window.__api.playAt(0);
  items = menuOf($('queue').children[0]);
  items.find((x) => x.textContent.includes('Remove')).click();
  await settle();
  check($('playpause').title === 'Play' && window.__api.queueNow().join() === `${b},${c}`,
    'removing the tune that is playing stops it, and starts nothing else');
  $('snackundo').click();
  await settle(700);

  // "From the phone" is what the phone sent, and is never edited here.
  await window.__api.switchTo('phone');
  window.__api.receive({ queue: [{ url: a, title: 'A' }], index: 0 });
  await settle();
  const phoneItems = menuOf($('queue').children[0]).map((x) => x.textContent.trim());
  check(!phoneItems.some((t) => t.includes('Remove')), '"From the phone" offers no removal');
  $('menu').hidden = true;
}

// --- ticking rows, as on the phone ---------------------------------------------------------------
if (window.__api) {
  console.log('\nticking rows:');
  const { playlists } = await import(path.resolve('web/src/store.js'));
  const settle = (ms = 80) => new Promise((r) => setTimeout(r, ms));
  const urls = [1, 2, 3, 4].map((n) => `https://example.test/sel${n}.mod`);
  const menuItem = (row, label) => {
    row.querySelector('.rowmenu').click();
    return [...$('menu').querySelectorAll('button')].find((b) => b.textContent.trim() === label);
  };
  window.prompt = () => 'Picked';

  await playlists.save({ id: 'p-target', name: 'Target', tracks: [{ url: urls[3], name: 'already' }], index: 0 });
  await window.__api.switchTo('p-sel');
  window.__api.setQueue(urls, 0);
  await settle(700);

  menuItem($('queue').children[0], 'Select').click();
  await settle();
  check(!$('selectbar').hidden && $('selectcount').textContent === '1 selected', 'Select in the row menu starts ticking');
  check($('queue').children[0].querySelector('.tick')?.checked, 'and the row shows its box, where its number was');
  $('queue').children[2].click();
  await settle();
  check($('selectcount').textContent === '2 selected' && window.__api.indexNow() === 0,
    'a tap then ticks a row rather than playing it');

  // B59: Select all in the playlist's bar, then Select none, and back to the two ticked rows.
  const all = $('sel-all'), rows = $('queue').children.length;
  check(!all.hidden && all.querySelector('svg') && all.textContent.trim() === 'Select all',
    'the playlist bar offers Select all, with its icon (B59)');
  all.click(); await settle();
  check($('selectcount').textContent === `${rows} selected` && all.textContent.trim() === 'Select none',
    'Select all ticks every row and becomes Select none');
  all.click(); await settle();
  check($('selectbar').hidden, 'Select none lets every row go');
  menuItem($('queue').children[0], 'Select').click(); await settle();
  $('queue').children[2].click(); await settle();

  check(!$('sel-delete').hidden, 'Delete is offered in a playlist of his own');
  $('sel-delete').click();
  await settle();
  check(window.__api.queueNow().join() === `${urls[1]},${urls[3]}` && $('selectbar').hidden,
    'Delete takes every ticked row out, as one edit');
  check($('snacktext').textContent === 'Removed 2 tracks' && window.__api.dirtyNow(), 'waiting for Save, with one undo for both');
  $('snackundo').click();
  await settle();
  check(window.__api.queueNow().join() === urls.join(), 'undo brings them all back, each where it was');
  await window.__api.discardEdits();
  await settle();

  menuItem($('queue').children[1], 'Select').click();
  $('queue').children[3].click();
  await settle();
  $('sel-add').click();
  await settle();
  const targets = [...$('addtolist').children].map((li) => li.textContent);
  check(!$('addto').hidden && targets.some((t) => t.includes('Target')) && !targets.some((t) => t.includes('From the phone')),
    'Add to playlist offers his other playlists, never the phone\'s');
  [...$('addtolist').children].find((li) => li.textContent.includes('Target')).click();
  await settle();
  const target = (await playlists.get('p-target')).tracks.map((t) => t.url);
  check(target.join() === `${urls[3]},${urls[1]}`, 'and adds what it did not already have, once');
  check($('selectbar').hidden && $('addto').hidden, 'then the ticks and the sheet go');

  // A long press starts ticking, and the click that ends it does not tick the row off again.
  const row = $('queue').children[2];
  row.dispatchEvent(new window.Event('pointerdown'));
  await settle(560);
  row.dispatchEvent(new window.Event('pointerup'));
  $('queue').children[2].click();
  await settle();
  check($('selectcount').textContent === '1 selected' && $('queue').children[2].classList.contains('ticked'),
    'a long press starts ticking, and the click at its end is not counted twice');
  window.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape' }));
  await settle();
  check($('selectbar').hidden, 'Escape leaves the ticking');

  // On "From the phone" the ticked rows can be copied elsewhere, and nothing else.
  await window.__api.switchTo('phone');
  window.__api.receive({ queue: [{ url: urls[0], title: 'A' }], index: 0 });
  await settle();
  menuItem($('queue').children[0], 'Select').click();
  await settle();
  check($('sel-delete').hidden && !$('sel-add').hidden, 'on the phone\'s list only Add is offered');
  $('sel-cancel').click();
  await settle();
  $('menu').hidden = true;
}

// --- Share with Protracktor ----------------------------------------------------------------------
//
// One tune, from any list, as a link that opens this page playing it. **The phone makes the link
// too**, so the page must open what `QueueLink.trackLink` packs -- checked by packing the same line
// the way the JVM does (zlib deflate, URL-safe base64) and handing it over as the address.
if (window.__api) {
  console.log('\nShare with Protracktor:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 30));
  const zlib = await import('zlib');
  const { playlists: saved } = await import(path.resolve('web/src/store.js'));
  const kept = 'https://modland.com/pub/modules/Coop/Alice%20%26%20Bob/together.mod';
  await saved.save({ id: 'p-send', name: 'Kept', tracks: [{ url: kept, name: 'together.mod' }], index: 0 });
  await api.switchTo('p-send');
  const tune = { url: 'https://modland.com/pub/modules/Protracker/Jogeir%20Liljedahl/zoolook.mod',
                 name: 'zoolook', file: 'zoolook.mod', meta: 'Modland/Protracker/Jogeir Liljedahl' };

  // A clipboard that accepts, as a browser's does after a click; jsdom has none.
  const copied = [];
  Object.defineProperty(window.navigator, 'clipboard',
    { value: { writeText: async (text) => { copied.push(text); } }, configurable: true });
  await api.sendToWeb(tune);
  const link = api.lastSentLink();
  check(copied.at(-1) === link && !$('snackbar').hidden && $('snacktext').textContent === 'Link copied'
        && $('snackundo').hidden,
    'the link is copied, and a snackbar says so, with nothing to press');
  await new Promise((r) => setTimeout(r, 2600));
  check($('snackbar').hidden, 'and goes by itself after two and a half seconds');
  check(link?.startsWith('https://przunk.github.io/Protracktor/src/#play:'),
    'the link points at the public page, wherever this one is served from, marked as one tune to play');
  const line = 'Protracker/Jogeir Liljedahl/zoolook.mod\tzoolook';
  check(await api.inflateFragment(link.split('#play:')[1]) === line,
    'and carries the tune the way the phone packs it: a Modland path, and the title the path lacks');
  check(!api.canSendToWeb({ url: null, local: true, name: 'mine.mod' })
        && !api.canSendToWeb({ url: 'https://example.org/live set.mp3', name: 'live set.mp3' })
        && !api.canSendToWeb({ url: 'asma://asma/Games/tune.sap', name: 'tune.sap' }),
    'a file on the phone, an MP3 and an address no browser can fetch make no link');

  // The phone's link, as the address of this page. A browser keeps its audio suspended until the
  // page is touched, which is what a link opened from another app is.
  api.contextNow().state = 'suspended';
  window.__audioBlocked = true;
  const sharedOpen = await decoderOpenAfter(window, () => {
    window.location.hash = `play:${zlib.deflateSync(Buffer.from(line)).toString('base64url')}`;
  });
  const session = api.awayState();
  check(session?.kind === 'link' && api.queueNow().join() === tune.url,
    'a link sent here plays that one tune');
  check(session.stash.queue.map((t) => t.url).join() === kept && !api.dirtyNow(),
    'and leaves the playlist that was showing exactly as it was');
  // Folded: the dock and the heading say what it is.
  check($('nowplaying').hidden && $('pair').hidden && $('title').textContent === 'zoolook',
    'nothing is drawn over it: Now Playing stays folded and the dock names the tune');
  check($('count').textContent === '1 sent to you', 'the line under the name says the tune was sent, not that it came from history');
  check($('sessiontitle').textContent === 'Playing a tune sent to you' && $('playlistname').textContent === 'Sent'
        && $('sessionicon').querySelector('path'),
    'under a heading that says where it came from');

  api.onWorklet({ type: 'opened', requestId: sharedOpen.requestId, describe: 'title\tzoolook\nformat\tProTracker MOD\n', duration: 200,
                  subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100 });
  await settle();
  check($('playpause').title === 'Play' && $('sub').textContent === 'Tap anywhere to play',
    'opened with no click on the page, the dock asks for a tap, rather than showing pause for a silent tune');
  // **Any touch starts it**, not only Play: the first use of the page is the permission the
  // browser was waiting for.
  window.__audioBlocked = false;
  const sent = window.__toWorklet.length;
  $('title').dispatchEvent(new window.Event('pointerdown', { bubbles: true }));
  await settle();
  check(api.contextNow().state === 'running' && $('playpause').title === 'Pause'
        && window.__toWorklet.slice(sent).map((m) => m.type).join() === 'play',
    'and the first touch anywhere on the page starts it, once');
  check($('sub').textContent !== 'Tap anywhere to play', 'after which the dock says what is playing again');

  // Play itself, as that first touch: its own click starts the tune, and must not be the second
  // press that pauses what the touch began.
  api.contextNow().state = 'suspended';
  window.__audioBlocked = true;
  api.onWorklet({ type: 'opened', describe: 'title\tzoolook\n', duration: 200,
                  subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100 });
  await settle();
  window.__audioBlocked = false;
  const before = window.__toWorklet.length;
  $('playpause').dispatchEvent(new window.Event('pointerdown', { bubbles: true }));
  $('playpause').dispatchEvent(new window.Event('pointerup', { bubbles: true }));
  $('playpause').click();
  await settle();
  check($('playpause').title === 'Pause' && window.__toWorklet.slice(before).map((m) => m.type).join() === 'play',
    'and Play pressed as that touch starts it, rather than starting and pausing it');

  // **Chrome's order**: it runs no worklet while the context is suspended, so the tune is not
  // opened until the touch -- the dock must ask for one while it is still loading, and the button
  // must not offer to stop, or the page fetches and then sits silent with nothing to say.
  api.contextNow().state = 'suspended';
  window.__audioBlocked = true;
  await api.playAt(0);
  await settle();
  check($('sub').textContent === 'Tap anywhere to play' && $('playpause').title === 'Play',
    'with the tune not yet opened, the dock asks for a tap and Play is offered, not Stop');
  window.__audioBlocked = false;
  $('title').dispatchEvent(new window.Event('pointerdown', { bubbles: true }));
  await settle();
  check(api.contextNow().state === 'running' && $('playpause').title === 'Stop loading',
    'the touch lets the worklet run, and the load it was holding carries on');
  api.onWorklet({ type: 'opened', describe: 'title\tzoolook\n', duration: 200,
                  subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100 });
  await settle();
  check($('playpause').title === 'Pause', 'and the tune plays the moment it opens');

  // Offered on every list: the queue's row menu here, Browse's in its own checks above.
  window.document.querySelector('#queue li .rowmenu').click();
  [...$('menu').children].find((b) => b.textContent === 'Share').click();
  await settle();
  const item = [...$('menu').children].find((b) => b.textContent === 'Share with Protracktor');
  check(item && !item.disabled && item.querySelector('svg'), 'a row\'s menu offers it, with its icon');
  // Copy a link says so the same way.
  [...$('menu').children].find((b) => b.textContent === 'Copy a link').click();
  await settle();
  check(copied.at(-1) === tune.url && $('snacktext').textContent === 'Link copied' && !$('snackbar').hidden,
    'Copy a link confirms itself in the same snackbar');
  $('menu').hidden = true;
  delete window.navigator.clipboard;

  api.endSession();
  await settle();
  check(api.editorShown() && api.editorNow().order.tracks.map((track) => track.url).join() === kept
        && api.awayState()?.kind === 'link', 'leaving reveals the playlist while the shared track stays active');

  // **Several tunes, one link** (`docs/BACKLOG.md` A38).
  const second = { url: 'https://modland.com/pub/modules/AHX/Pink/frog.ahx', name: 'frog.ahx',
                   file: 'frog.ahx', meta: 'Modland/AHX/Pink' };
  check($('sel-share') && $('sel-share').querySelector('svg')
        && $('sel-share').textContent.trim() === 'Share',
    'the selection bar offers Share for what is ticked, with its icon (B59)');
  await api.sendToWeb([tune, second]);
  const many = api.lastSentLink();
  check(await api.inflateFragment(many.split('#play:')[1])
        === 'Protracker/Jogeir Liljedahl/zoolook.mod\tzoolook\nAHX/Pink/frog.ahx',
    'and the link carries them both, packed as the phone packs a queue');

  api.contextNow().state = 'suspended';
  window.location.hash = many.slice(many.indexOf('#') + 1);
  await settle();
  check(api.awayState()?.kind === 'link' && api.queueNow().length === 2
        && api.queueNow()[1] === second.url,
    'a link of several tunes plays the lot, not only the first');
  check($('sessiontitle').textContent === 'Playing tunes sent to you' && $('count').textContent === '2 sent to you',
    'and says so over the list');
  check(api.awayState().stash.queue.map((t) => t.url).join() === kept && !api.dirtyNow(),
    'with the playlist left as it was');
  api.endSession();
  await settle();

  // A queue's link, into a tab showing the code: the code steps aside, as it does for pairing,
  // rather than standing in the middle of the screen over the tune that is arriving.
  api.showPanel('pair');
  window.location.hash = zlib.deflateSync(Buffer.from('Protracker/4-Mat/hi there.mod')).toString('base64url');
  await settle();
  check($('pair').hidden && api.queueNow().join() === 'https://modland.com/pub/modules/Protracker/4-Mat/hi%20there.mod',
    'a queue that comes by link closes the pairing code');
  window.history.replaceState(null, '', window.location.pathname);
  await saved.remove('p-send');
  await api.switchTo('phone');
}

// --- ASMA in the browser -------------------------------------------------------------------------
//
// A complete real ZIP fixture, retained independently from its derived catalogue rows.
if (window.__api) {
  console.log('\nASMA:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 30));
  const { catalogue: store } = await import(path.resolve('web/src/store.js'));
  const names = [['asma/', ''], ['asma/Composers/', ''], ['asma/Composers/Aki/Robots.sap', 'SAP Robots'],
                 ['asma/Composers/Aki/Atari_Style.sap', 'SAP Style'], ['asma/Games/Boulder Dash (Tune 1).sap', 'SAP Boulder'],
                 ['asma/Docs/STIL.txt', 'text']];
  window.__asmaZip = Buffer.from(zipFixture(names.map(([name, body]) => ({name, body}))));
  window.__asmaRanges = [];
  // The engine says hello, as the worklet does once it has compiled: the list is filtered by what
  // it can open, and a download waits for it to say (`whenEngineReady`).
  api.onWorklet({ type: 'ready', backends: 'openmpt:0.8.9;sc68:3.0.0b;asap:8.0.0;gme:0.6.5;sidplayfp:3.1.1;minimp3:ea99364;zxtune:none' });

  await api.downloadAsmaArchive();
  await settle();
  check(window.__asmaRanges.length === 0 && api.asmaNow().state.bytes === window.__asmaZip.length,
    'the explicit download retains the complete archive without partial Range requests');
  const held = await api.archiveMeta('asma');
  check(held?.tracks === 3 && held.formats === 2, 'every .sap is listed and nothing else, under its section');
  // The row's spinner is the progress (the owner, 2026-09-23): the note narrates no download, so
  // two started at once cannot write over each other there.
  check(!/ASMA: |storing |fetching |sections\./.test($('browsenote').textContent),
    'a download does not narrate itself in the note -- its row has the spinner');
  await api.browseTo(['catalogues']);
  const asmaRow = [...$('browselist').children].find((li) => li.querySelector('.bname')?.textContent === 'ASMA');
  check(asmaRow && asmaRow.querySelector('.bmeta').textContent.includes('3 tunes') && asmaRow.querySelector('.bmeta').textContent.includes('available offline') && asmaRow.querySelector('.bheld.yes'),
    'Browse offers ASMA beside Modland, held, with how many tunes');

  await api.browseTo(['asma']);
  check([...$('browselist').children].map((li) => li.querySelector('.bname').textContent).join() === 'Composers,Games',
    'its sections are the first level');
  await api.browseTo(['asma', 'Composers', 'Aki']);
  const rows = [...$('browselist').children];
  check(rows.length === 2 && rows.every((li) => li.classList.contains('btrack')), 'an author\'s tunes are tunes, with Add and the menu');
  const robots = rows.find((li) => li.querySelector('.bname').textContent === 'Robots.sap');
  check(robots?.dataset.url === 'https://asma.atari.org/asma/Composers/Aki/Robots.sap',
    'and each plays from its own address on asma.atari.org');

  $('browsesearch').value = 'aki';
  await api.runSearch('aki');
  const hits = [...$('browselist').children];
  check(hits.some((li) => li.dataset.url === 'https://asma.atari.org/asma/Composers/Aki/Robots.sap'
                         && li.querySelector('.bmeta').textContent === 'ASMA/Composers/Aki'),
    'search finds ASMA\'s tunes by author, saying which archive they are from');
  await api.runSearch('boulder');
  check([...$('browselist').children][0]?.dataset.url === 'https://asma.atari.org/asma/Games/Boulder%20Dash%20%28Tune%201%29.sap',
    'and by title, a tune filed with no author included');
  check($('browsenote').textContent.includes('ASMA') && window.__api.searchNow().result.held.every(({ source }) => $('browsenote').textContent.includes(window.__archive.sourceName(source))),
    'the note says which archives it looked in');
  $('browsesearch').value = '';

  const table = await api.randomTable();
  check(table.entries.some((e) => e.source === 'asma'), 'the dice picks from ASMA too');

  await window.__archive.forgetIndex('asma');
  await api.browseTo([]);
  window.__api.showPanel(null);
}

// --- no pinch to zoom ----------------------------------------------------------------------------
if (window.__api) {
  console.log('\nno pinch to zoom:');
  const viewport = window.document.querySelector('meta[name="viewport"]').content;
  check(viewport.includes('maximum-scale=1') && viewport.includes('user-scalable=no'),
    'the viewport does not let the page be zoomed');
  check([...window.document.querySelectorAll('style')].some((s) => /html\s*{\s*touch-action:\s*pan-x pan-y;/.test(s.textContent)),
    'and touch keeps scrolling but not pinching');
  const gesture = new window.Event('gesturestart', { cancelable: true });
  window.dispatchEvent(gesture);
  const pinch = new window.WheelEvent('wheel', { ctrlKey: true, cancelable: true, deltaY: -10 });
  window.dispatchEvent(pinch);
  const scroll = new window.WheelEvent('wheel', { cancelable: true, deltaY: -10 });
  window.dispatchEvent(scroll);
  check(gesture.defaultPrevented && pinch.defaultPrevented && !scroll.defaultPrevented,
    'Safari\'s pinch and a touchpad\'s are refused, and an ordinary scroll is not');
}

// --- the playlist sheet on a fresh browser, and on a phone's width -------------------------------
if (window.__api) {
  console.log('\nthe playlist sheet, on a phone:');
  // Straight out of the database: `playlists.remove` refuses "From the phone" on purpose, and the
  // state wanted is a browser the phone has never sent anything to.
  await new Promise((resolve, reject) => {
    const open = window.indexedDB.open('protracktor');
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      const tx = db.transaction('playlists', 'readwrite');
      tx.objectStore('playlists').delete('phone');
      tx.oncomplete = () => { db.close(); resolve(); };
      tx.onerror = () => reject(tx.error);
    };
  });
  $('playlistchip').click();
  await new Promise((r) => setTimeout(r, 30));
  const first = $('playlistlist').children[0];
  check(first?.querySelector('.pname')?.textContent === 'From the phone' && first.querySelector('.pcount').textContent === '0',
    'with nothing stored, "From the phone" is still a choice rather than an empty sheet');
  check(window.getComputedStyle($('newlist').parentElement).flexWrap === 'wrap',
    'and the two buttons under the list may take a line each, where one line is too narrow for both');
  window.__api.showPanel(null);
}

// --- instrument and sample names (docs/PLAN_INSTRUMENT_NAMES.md) ------------------------------------
if (window.__api) {
  console.log('\ninstrument and sample names:');
  const api = window.__api;
  const us = String.fromCharCode(0x1f);
  const open = (describe) => api.onWorklet({ type: 'opened', describe, duration: 100, subsongs: 1,
                                             canSeek: true, preferredRate: 44100, rate: 44100 });
  const sections = () => [...$('np-names').querySelectorAll('details')];

  open(`title\tnames\nformat\tProTracker MOD\nsamples\t3\nsample_names\tgreetings${us}${us}  to all\nmessage\tline one\n  line two`);
  await new Promise((r) => setTimeout(r, 30));
  let found = sections();
  check(found.length === 1 && found[0].querySelector('summary').textContent === 'Sample names (3)'
        && found[0].querySelector('summary svg') && !found[0].open,
    'a MOD\'s sample names are one folded section, with an icon and how many');
  check(found[0].querySelector('pre').textContent === '01 greetings\n02 \n03   to all',
    'numbered as a tracker numbers them, the empty one inside kept and the spacing intact');
  check($('np-message-text').textContent === 'line one\n  line two', 'the message after them is still whole');
  const labels = [...window.document.querySelectorAll('#fields dt')].map((n) => n.textContent);
  check(labels.includes('Samples') && !labels.some((l) => l.toLowerCase().includes('names')),
    'and the field list keeps its count of samples and gains no names');

  open(`title\tx\ninstrument_names\tbass${us}lead\nsample_names\tbass${us}lead\nmessage\t`);
  await new Promise((r) => setTimeout(r, 30));
  check(sections().length === 1 && sections()[0].textContent.startsWith('Instrument names (2)'),
    'one list where instruments and samples say the same');
  open(`title\tx\ninstrument_names\tbass${us}lead\nsample_names\tkick${us}snare${us}hat\nmessage\t`);
  await new Promise((r) => setTimeout(r, 30));
  check(sections().map((d) => d.querySelector('summary').textContent).join() === 'Instrument names (2),Sample names (3)',
    'both where they differ, instruments first');
  open(`title\tsid\nformat\tPSID\nsample_names\t ${us} \nmessage\t`);
  await new Promise((r) => setTimeout(r, 30));
  check(sections().length === 0, 'and nothing at all where every name is blank or there are none');
  api.onWorklet({ type: 'failed', reason: 'x' });
  check(sections().length === 0, 'a refusal clears them with the rest of Now Playing');
}

// Android showNeighboursOf: navigation must not transfer playback ownership.
if (window.__api) {
  console.log('\nbrowsing an author preserves playback context:');
  const api = window.__api;
  const settle = (ms = 80) => new Promise((resolve) => setTimeout(resolve, ms));
  const archive = await import(path.resolve('web/src/catalogue.js'));
  const { catalogue: store, playlists: saved } = await import(path.resolve('web/src/store.js'));
  const kept = 'https://example.test/kept.mod';
  const built = archive.toRecords(['1\tProtracker/Trio/a.mod', '1\tProtracker/Trio/b.mod', '1\tProtracker/Trio/c.mod'].join('\n'));
  await store.clear('modland:');
  await store.putAll(built.records, 100);
  await store.putAll([{ key: 'modland:meta', tracks: built.tracks, total: built.tracks,
    phoneOnly: 0, buckets: built.buckets, formats: built.formats, fingerprint: 'x' }]);
  await saved.save({ id: 'p-dig', name: 'Mine', tracks: [{ url: kept, name: 'kept.mod' }], index: 0 });
  await api.switchTo('p-dig');
  api.setQueue([{ url: kept, name: 'kept.mod' }]);
  if ($('shuffle').classList.contains('on')) $('shuffle').click();
  for (let i = 0; i < 3 && $('repeat').title !== 'Repeat off'; i++) $('repeat').click();
  api.useRandomSource(() => 0.1);
  await api.rerollRandom();
  await settle();
  const record = api.queueNow();
  const cursor = api.indexNow();
  check(api.randomState() != null && record.length > 0, 'Random starts with an actual source record');
  check(!$('nowkeep').hidden && $('nowkeep').querySelector('svg'), 'the dock offers to keep the random track');
  const height = window.getComputedStyle($('nowcard')).height;
  $('nowkeep').click();
  await settle();
  check(api.editorNow().order.tracks.map((track) => track.url).join() === `${kept},${record[cursor]}`,
    'keeping the random track changes only the selected playlist draft');
  check(api.dirtyNow(), 'the addition waits for Save');
  check(window.getComputedStyle($('nowcard')).height === height, 'keeping does not change dock height');
  await api.saveEdits();
  const before = window.__toWorklet.length;
  const scrolls = [];
  const originalScroll = window.HTMLElement.prototype.scrollIntoView;
  window.HTMLElement.prototype.scrollIntoView = function () { scrolls.push(this.dataset.url); };
  const openAuthor = async () => {
    window.document.querySelector('#queue li .rowmenu').click();
    [...$('menu').children].find((button) => button.textContent === 'More from this author').click();
    await settle();
  };
  try {
    await openAuthor();
    check(!$('browse').hidden && $('browsetitle').textContent === 'Protracker / Trio', 'the author menu opens the requested folder');
    check(scrolls.includes(record[cursor]), 'the requested track is brought into view');
    check(api.randomState() != null && api.awayState() == null && api.sourceNow().kind === 'random',
      'merely opening an author leaves Random as the playback owner');
    check(api.queueNow().join() === record.join() && api.indexNow() === cursor, 'the Random record and cursor are untouched');
    check(window.__toWorklet.length === before, 'author navigation sends no playback command');
    check(!$('browseclose').hidden && $('browsesearch').hidden, 'the folder can be closed without a resume action');
    $('browseback').click();
    await settle();
    check($('browse').hidden && api.randomState() != null, 'Back closes the author jump without replacing Random');
    check(window.__toWorklet.length === before, 'Back does not pause or reopen the source');
    await openAuthor();
    const folder = [...$('browselist').querySelectorAll('li.btrack')].map((row) => row.dataset.url);
    $('browselist').querySelector('li.btrack').click();
    await settle();
    check(api.sourceNow().kind === 'collection' && api.queueNow().join() === folder.join(),
      'only an explicit author-track tap transfers the source to that folder');
    check($('random-leave').textContent.includes('Playlist'), 'the view exit returns to the playlist without a Resume Random control');
    const authorQueue = api.queueNow().join();
    const authorIndex = api.indexNow();
    const commands = window.__toWorklet.length;
    $('browseback').click();
    await settle();
    check($('browse').hidden && api.queueNow().join() === authorQueue && api.indexNow() === authorIndex,
      'Back from the playing author leaves the author context active');
    check(window.__toWorklet.length === commands, 'closing the playing author view sends no decoder command');
    await api.choosePlaylist('p-dig');
    check(api.editorShown() && api.editorNow().id === 'p-dig', 'the selected playlist is available normally');
    check(api.sourceNow().kind === 'collection' && api.queueNow().join() === authorQueue,
      'choosing that playlist still does not replace the author source');
    check(api.editorNow().order.tracks.map((track) => track.url).join() === `${kept},${record[cursor]}`,
      'the playlist contains only its original track and the explicitly kept track');
  } finally {
    if (originalScroll) window.HTMLElement.prototype.scrollIntoView = originalScroll;
    else delete window.HTMLElement.prototype.scrollIntoView;
  }
  await store.clear('modland:');
  await saved.remove('p-dig');
  await api.switchTo('phone');
  api.useRandomSource(Math.random);
}

// --- the gear, left of shuffle -------------------------------------------------------------------
if (window.__api) {
  console.log('\nthe page\'s settings:');
  const gear = $('tab-settings');
  const transportButtons = $('shuffle').parentElement;
  check(gear && gear.parentElement === transportButtons.previousElementSibling
    && gear.querySelector('svg') && gear.title === 'Settings',
    'a gear stands left of shuffle, with its icon');
  check(!gear.disabled, 'and answers whether or not anything is playing');
  gear.click();
  await new Promise((r) => setTimeout(r, 40));
  check(!$('settings').hidden, 'pressing it opens the settings');
  const labels = [...$('settingsfields').querySelectorAll('dt')].map((n) => n.textContent);
  check(labels[0] === 'Decoders in this build' && labels.includes('Modland index') && labels.includes('ASMA index and archive')
        && labels.includes('Song metadata') && labels.includes('Stored here'),
    'which say what this build plays, what is indexed, and what the browser is holding');
  // W4: what the page carries and what it keeps, each a button with its mark and its words.
  const notices = $('open-notices');
  const privacy = $('open-privacy');
  check(notices?.querySelector('svg') && notices.textContent.trim() === 'Open-source licences'
        && privacy?.querySelector('svg') && privacy.textContent.trim() === 'Privacy policy',
    'they offer the open-source licences and the privacy policy, each with its icon and its name');
  // Feedback, as on the phone: an email prefilled with the page and browser, and the testers' group.
  const mail = $('feedback-email'), group = $('feedback-group');
  mail.onclick();
  const mailUrl = new URL(mail.href);
  check(mail.querySelector('svg') && mail.textContent.trim() === 'Email'
        && mailUrl.protocol === 'mailto:' && mailUrl.pathname === 'przunk@gmail.com'
        && mailUrl.searchParams.get('subject') === 'Protracktor web player — feedback'
        && mailUrl.searchParams.get('body').includes('Protracktor web player')
        && group?.querySelector('svg') && group.textContent.trim() === 'Group'
        && group.href === 'https://groups.google.com/g/protracktor' && group.target === '_blank',
    'feedback goes by a prefilled email or to the testers\' group, each with its icon and its name');
  // B41: who the music comes from, from the table the phone reads, each website a labelled link.
  const sourcesButton = $('open-sources');
  check(sourcesButton?.querySelector('svg') && sourcesButton.textContent.trim() === 'Music sources',
    'Music sources is offered with its icon and its name');
  sourcesButton.click();
  await new Promise((r) => setTimeout(r, 40));
  const webSources = (await import(path.resolve('web/src/rules.js')))
    .parseSources(fs.readFileSync('app/notices/sources.tsv', 'utf8'), false, 'web');
  const sourceRows = [...$('legalbody').querySelectorAll('.source')];
  const links = sourceRows.map((r) => r.querySelector('a'));
  check(!$('legal').hidden && $('legaltitle').textContent === 'Music sources' && webSources.length > 0
        && sourceRows.length === webSources.length
        && sourceRows.some((r) => r.textContent.startsWith('High Voltage SID Collection'))
        && !sourceRows.some((r) => r.textContent.startsWith('DeepSID'))
        && links.every((a, i) => a?.querySelector('svg') && a.textContent.trim() === 'Website'
          && a.href === webSources[i].url && a.target === '_blank'),
    `Music sources lists the page's ${webSources.length} sources, each with a Website link carrying its mark`);
  $('legal').querySelector('[data-close]').click();
  gear.click();
  await new Promise((r) => setTimeout(r, 40));
  notices.click();
  await new Promise((r) => setTimeout(r, 40));
  const table = fs.readFileSync('app/notices/components.tsv', 'utf8');
  const webRows = (await import(path.resolve('web/src/rules.js'))).parseNotices(table, 'web');
  const rows = [...$('legalbody').querySelectorAll('.component')];
  check(!$('legal').hidden && $('settings').hidden && rows.length === webRows.length
        && rows.some((r) => r.textContent.startsWith('libopenmpt')) && !rows.some((r) => r.textContent.startsWith('UADE')),
    `the licences list what the page carries -- ${webRows.length} components, UADE not among them`);
  rows.find((r) => r.textContent.startsWith('Emscripten')).click();
  await new Promise((r) => setTimeout(r, 40));
  check($('legalbody').querySelectorAll('pre').length === 3 && !$('legalback').hidden
        && $('legalback').querySelector('svg') && $('legalback').textContent.trim() === 'Back',
    'a component shows each of its licence texts, with Back to the list');
  $('legalback').click();
  await new Promise((r) => setTimeout(r, 40));
  check($('legalbody').querySelectorAll('.component').length === webRows.length && $('legalback').hidden,
    'and Back returns to the list');
  $('legal').querySelector('[data-close]').click();
  check($('legal').hidden, 'Close shuts the licences');
  gear.click();
  await new Promise((r) => setTimeout(r, 40));
  $('open-privacy').click();
  await new Promise((r) => setTimeout(r, 40));
  const headings = [...$('legalbody').querySelectorAll('h3')].map((h) => h.textContent);
  check(!$('legal').hidden && $('legaltitle').textContent === 'Privacy policy'
        && headings[0] === 'Who is responsible' && headings.at(-1) === 'Changes'
        && $('legalbody').querySelectorAll('li').length > 0,
    'the privacy policy reads from who is responsible down to Changes, its lists as lists');
  $('legal').querySelector('[data-close]').click();
  check($('legal').hidden, 'and Close shuts it');
  gear.click();
  await new Promise((r) => setTimeout(r, 40));
  $('settings').querySelector('[data-close]').click();
  check($('settings').hidden, 'and Close shuts the settings');
}

// --- songdb's metadata (W5) ----------------------------------------------------------------------
//
// The phone's "Song metadata": the parser on the rows `SongDbMetadataTest` uses, the rule that fills
// gaps and never overwrites, and the whole way from a download to a tune's bytes finding their row.
if (window.__api) {
  console.log('\nsongdb metadata:');
  const rulesModule = await import(path.resolve('web/src/rules.js'));
  const { parseSongDbMetadata, songDbKey } = await import(path.resolve('web/src/songdb.js'));
  const { md5 } = await import(path.resolve('web/src/songlengths.js'));
  const full = parseSongDbMetadata('00000b104a70\tDevastator\tShrimps Design\tCrunched Chips #5\t1995');
  check(full.length === 1 && full[0].author === 'Devastator' && full[0].publisher === 'Shrimps Design'
        && full[0].album === 'Crunched Chips #5' && full[0].year === '1995',
    "a full row gives author, publisher, album and year, in songdb's order");
  check(parseSongDbMetadata('004340d8fba1\t4-Mat')[0]?.author === '4-Mat', 'a row that stops early is still a row');
  check(parseSongDbMetadata('00002cf7031f\t\t\t\t').length === 0, 'a row that says nothing is dropped');
  check(['0009c3ef4c4c58f5d597a21df3fbb6d7\tSomebody', 'zzzzzzzzzzzz\tSomebody', '# a comment\tSomebody']
    .every((line) => parseSongDbMetadata(line).length === 0), 'only twelve hex characters count as a key');
  check(songDbKey('0009C3EF4C4C58F5D597A21DF3FBB6D7') === '0009c3ef4c4c', 'the key is the published prefix, not the whole hash');

  const hasYear = (fields) => window.__api.releaseYear(fields) !== '';
  const found = { author: 'Devastator', publisher: 'Shrimps Design', album: 'Crunched Chips #5', year: '1995' };
  const filled = rulesModule.fillFromSongDb({ artist: 'Own Name', title: 'x' }, found, hasYear);
  check(filled.artist === 'Own Name' && filled.album === 'Crunched Chips #5' && filled.publisher === 'Shrimps Design'
        && filled.year === '1995', 'songdb fills the gaps and never overwrites what the tune says');
  check(rulesModule.fillFromSongDb({ year: '0' }, found, hasYear).year === '1995', "a year of 0 is no year, and songdb's takes its place");
  check(rulesModule.fillFromSongDb({ year: '1992' }, found, hasYear).year === '1992', 'a year the file states stays');
  check(rulesModule.fillFromSongDb({ title: 't' }, null, hasYear).title === 't', 'nothing found changes nothing');

  const bytes = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8]);
  const key = songDbKey(md5(bytes));
  window.__songdbTsv = `${key}\tSomeone\tSome Group\tSome Disk\t1993\nzzzz\tbad\n`;
  const archive = window.__archive;
  await archive.downloadSongMetadata();
  check((await archive.songMetadataMeta())?.tunes === 1, 'the download stores what the file holds, and drops what it cannot read');
  const got = await archive.songMetadataFor(bytes);
  check(got?.author === 'Someone' && got.album === 'Some Disk' && got.year === '1993',
    "a tune's bytes find their row by the first twelve characters of their MD5");

  await window.__api.browseTo(['catalogues']);
  const offer = [...$('browselist').children].find((li) => li.querySelector('.bname')?.textContent === 'Song metadata');
  check(offer && offer.querySelector('.bheld svg') && offer.querySelector('.bdl svg'),
    'Browse offers the song metadata under the catalogues, with its mark and its button');
  $('tab-settings').click();
  await new Promise((r) => setTimeout(r, 40));
  const labels = [...$('settingsfields').querySelectorAll('dt')].map((n) => n.textContent);
  // W10: Settings lists it with the other downloads, and deletes it -- after asking, as the phone does.
  const settingsRow = () => [...$('settingsfields').querySelectorAll('dt')].find((n) => n.textContent === 'Song metadata');
  const remove = settingsRow()?.nextElementSibling.querySelector('button');
  check(labels.includes('Song metadata') && remove?.querySelector('svg') && remove.textContent.trim() === 'Delete'
        // One tune, not "1 tunes": counts take their form since W6, in both languages.
        && settingsRow().nextElementSibling.textContent.startsWith('1 tune ·'),
    'Settings says it is held, and offers Delete with an icon and a word');
  let asked = '';
  window.confirm = (text) => { asked = text; return false; };
  remove.click();
  await new Promise((r) => setTimeout(r, 60));
  check(asked.startsWith('Delete the Song metadata?') && asked.includes('no length, author or year')
        && (await archive.songMetadataMeta())?.tunes === 1,
    'Delete asks first, saying what will be missing, and No keeps it');
  window.confirm = () => true;
  settingsRow().nextElementSibling.querySelector('button').click();
  await new Promise((r) => setTimeout(r, 60));
  check(!(await archive.songMetadataMeta()) && (await archive.songMetadataFor(bytes)) === null
        && $('snacktext').textContent === 'Song metadata deleted'
        && settingsRow().nextElementSibling.textContent.startsWith('not downloaded'),
    'and Yes deletes it, says so once, and the row says it is gone');
  $('settings').querySelector('[data-close]').click();
  window.__api.showPanel(null);
}

// --- add to playlist, from one row ---------------------------------------------------------------
//
// The phone's row menu opens the picker for that one track. Adding by ticking rows first would be
// the gesture for many rows spent on one.
if (window.__api) {
  console.log('\nadd to playlist, from one row:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 30));
  const { playlists: saved } = await import(path.resolve('web/src/store.js'));
  await saved.save({ id: 'p-target-row', name: 'Elsewhere', tracks: [], index: 0 });
  await saved.save({ id: 'p-source-row', name: 'Here', tracks: [], index: 0 });
  await api.switchTo('p-source-row');
  const url = 'https://modland.com/pub/modules/Protracker/4-Mat/one.mod';
  api.setQueue([{ url, name: 'one.mod', file: 'one.mod', meta: 'Modland/Protracker/4-Mat' }], 0);
  api.render();

  window.document.querySelector('#queue li .rowmenu').click();
  const add = [...$('menu').children].find((b) => b.textContent === 'Add to playlist');
  check(add && !add.disabled && add.querySelector('svg'), 'a row offers it without ticking anything first');
  add.click();
  await settle();
  check(!$('addto').hidden && $('addtonote').textContent.startsWith('1 track'),
    'and the picker opens for that one track');
  const target = [...$('addtolist').children].find((li) => li.textContent.includes('Elsewhere'));
  check(target && ![...$('addtolist').children].some((li) => li.textContent.includes('Here')),
    'offering his other playlists, never the one the row is already in');
  target.click();
  await settle();
  check((await saved.get('p-target-row')).tracks.map((t) => t.url).join() === url,
    'choosing one puts the track in it');
  check(api.queueNow().join() === url, 'and leaves the playlist the row was in alone');
  await saved.remove('p-target-row');
  await saved.remove('p-source-row');
  await api.switchTo('phone');
}

// --- more from this author -----------------------------------------------------------------------
//
// Offered on every list, as on the phone, not in Browse alone. From a row, and from the tune
// playing, it opens the folder the tune came from -- read off where the row says it lives, which a
// pasted Modland address gives as well.
if (window.__api) {
  console.log('\nmore from this author:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 30));
  const item = () => [...$('menu').children].find((b) => b.textContent === 'More from this author');

  api.setQueue([{ url: 'https://modland.com/pub/modules/Protracker/4-Mat/one.mod', name: 'one.mod',
                  file: 'one.mod', meta: 'Modland/Protracker/4-Mat' }], 0);
  api.render();
  window.document.querySelector('#queue li .rowmenu').click();
  check(item() && !item().disabled && item().querySelector('svg'),
    'a row in the playlist offers it, with its icon');
  check(!$('np-folder').disabled && $('np-folder').querySelector('svg') && $('np-folder').querySelector('span'),
    'and so does Now Playing, for the tune it is describing');
  item().click();
  await settle();
  check(!$('browse').hidden && $('browsetitle').textContent === 'Protracker / 4-Mat',
    'pressing it opens Browse on that author, wherever the row was');
  api.showPanel(null);

  // A pasted Modland address carries no `meta`, and the folder comes out of the address instead.
  api.setQueue(['https://modland.com/pub/modules/AHX/Pink/frog.ahx'], 0);
  api.render();
  window.document.querySelector('#queue li .rowmenu').click();
  check(item() && !item().disabled, 'a pasted Modland address knows its folder too');
  $('menu').hidden = true;

  // Nothing to open for a file that stayed on the phone, or an address from anywhere else.
  api.setQueue([{ url: 'https://example.org/tunes/x.mod', name: 'x.mod' }], 0);
  api.render();
  window.document.querySelector('#queue li .rowmenu').click();
  check(item() && item().disabled && $('np-folder').disabled,
    'and an address outside the archives offers it greyed, in the row and in Now Playing');
  $('menu').hidden = true;
}

// --- the rules, from the file the Kotlin tests read (PLAN_WEB_LIBRARY S1) -----------------------
//
// **The point is not that these pass.** It is that they are the same cases `RuleCasesTest.kt`
// drives, so a rule changed on one side and not the other fails on the side that did not change.
// C23, C30 and C31 were each one screen doing what the other did not, and none of the three was
// caught by a test.
{
  console.log('\nshared rules:');
  const rules = await import(path.resolve('web/src/rules.js'));
  const text = fs.readFileSync('docs/rules/queue-cases.tsv', 'utf8');

  const groups = {};
  let group = null;
  let header = null;
  for (const raw of text.split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    if (line.startsWith('[') && line.endsWith(']')) { group = line.slice(1, -1); header = null; groups[group] = []; continue; }
    const cells = raw.split('\t').map((c) => c.trim());
    if (!header) { header = cells; continue; }
    groups[group].push(Object.fromEntries(header.map((h, i) => [h, cells[i]])));
  }

  const number = (v) => (v === '-' ? null : Number(v));
  const yes = (v) => v === 'yes';
  // A group that is empty is an agreement that quietly stopped being one -- the failure this whole
  // file exists to prevent, wearing a green tick.
  const each = (name, run) => {
    const list = groups[name] ?? [];
    check(list.length > 0, `'${name}' has cases to check`);
    let wrong = 0;
    for (const c of list) if (!run(c)) { wrong++; console.log(`    ✗ ${c.why}`); }
    check(wrong === 0, `${name}: ${list.length} cases from the shared file`);
  };

  each('next', (c) =>
    rules.nextIndex({ tracks: +c.tracks, at: +c.at, repeat: c.repeat }) === number(c.expect));
  each('previous', (c) =>
    rules.previousIndex({ tracks: +c.tracks, at: +c.at, repeat: c.repeat }) === number(c.expect));
  each('subsong', (c) =>
    rules.nextSubsong({ playAll: yes(c.playAll), subsong: +c.subsong, count: +c.count,
                        repeatOne: yes(c.repeatOne) }) === number(c.expect));
  each('playFromEnd', (c) =>
    rules.shouldRestart({ engineFinished: yes(c.engineFinished), position: +c.position,
                          duration: +c.duration }) === yes(c.expect));
  // Random's three: the web's half only, for the reason the file gives next to them.
  each('randomNext', (c) =>
    rules.randomNext({ length: +c.length, at: +c.at }) === (c.expect === 'roll' ? 'roll' : number(c.expect)));
  each('randomPrevious', (c) => rules.randomPrevious({ at: +c.at }) === number(c.expect));
  // ASMA's address, from the zip entry's path, by the page's own rule (`catalogue.js` urlFor).
  const catalogueModule = await import(path.resolve('web/src/catalogue.js'));
  each('asmaUrl', (c) => {
    const [, format, ...rest] = c.path.split('/');
    const title = rest.pop();
    return catalogueModule.urlFor(format, rest.join('/'), title, 'asma') === `https://asma.atari.org/${c.expect}`;
  });
  // The format a refusal names (A51), the same rows `RuleCasesTest` runs against `OpenFailure`.
  each('refusalFormat', (c) => catalogueModule.modlandFormatOf(c.url) === (c.expect === '-' ? null : c.expect));
  each('shareAudioPlan', (c) => {
    const plan = rules.shareAudioPlan(Number(c.known), Number(c.limit));
    return plan.seconds === Number(c.seconds) && plan.fade === yes(c.fade);
  });
  each('shareAudioFade', (c) =>
    Math.abs(rules.fadeGain(Number(c.frame), Number(c.total), Number(c.fadeFrames)) - Number(c.gain)) < 0.001);
  each('shareAudioLimit', (c) => rules.shareAudioMinutes(c.stored) === Number(c.expect));
  each('shareAudioName', (c) => {
    const blank = (v) => (v === '-' ? '' : v);
    return rules.shareAudioName(blank(c.title), blank(c.author)) === c.expect;
  });
  // Shuffle from a tune chosen by hand, through the page's own row and its own next -- the path a
  // click takes, not a copy of the rule.
  {
    // Not `each`: a click starts the tune after an await, so every case waits for it.
    const cases = groups.shuffleFromTap ?? [];
    check(cases.length > 0, "'shuffleFromTap' has cases to check");
    let wrong = 0;
    for (const c of cases) {
      const count = Number(c.tracks);
      window.__api.receive({ queue: Array.from({ length: count }, (_, i) => ({ url: `https://example.org/shuffle/${i}.mod`, title: `t${i}` })), index: 0 });
      await new Promise((r) => setTimeout(r, 20));
      const want = c.repeat === 'all' ? 'Repeat all' : 'Repeat off';
      for (let i = 0; i < 3 && $('repeat').title !== want; i++) $('repeat').click();
      if (!$('shuffle').classList.contains('on')) $('shuffle').click();
      // Something played before the tap, so "back stops at the tapped tune" has something to refuse.
      const rows = () => window.document.querySelectorAll('#queue li');
      rows()[(Number(c.tapped) + 1) % count].click();
      await new Promise((r) => setTimeout(r, 20));
      rows()[Number(c.tapped)].click();
      await new Promise((r) => setTimeout(r, 20));
      const tapTransport = async (id) => {
        $(id).dispatchEvent(new window.Event('pointerdown'));
        $(id).dispatchEvent(new window.Event('pointerup'));
        $(id).click();
        await new Promise((resolve) => setTimeout(resolve, 5));
      };
      const firstBack = $('prev').disabled ? null : true;
      const second = $('next').disabled ? null : true;
      if (second != null) await tapTransport('next');
      if (second != null) await tapTransport('prev');
      const backToTapped = second == null || window.__api.indexNow() === Number(c.tapped);
      // A new explicit start establishes the permutation being walked in this scenario.
      rows()[Number(c.tapped)].click();
      await new Promise((resolve) => setTimeout(resolve, 10));
      const played = [Number(c.tapped)];
      while (!$('next').disabled && played.length < count * 3) {
        await tapTransport('next');
        played.push(window.__api.indexNow());
      }
      const stops = played.length < count * 3;
      const ok = firstBack == null && backToTapped
        && (c.played === '-' ? !stops : stops && played.length === Number(c.played))
        && new Set(played.slice(0, count)).size === Number(c.distinct);
      if (!ok) { wrong++; console.log(`    ✗ ${c.why}\n      played ${played.join(',')}`); }
    }
    check(wrong === 0, `shuffleFromTap: ${cases.length} cases from the shared file`);
  }
  if ($('shuffle').classList.contains('on')) $('shuffle').click();
  for (let i = 0; i < 3 && $('repeat').title !== 'Repeat off'; i++) $('repeat').click();
  each('historyPages', (c) => {
    const total = Number(c.total);
    const range = rules.historyPageRange(Number(c.page), total);
    return rules.historyPageCount(total) === Number(c.pages)
      && rules.historyPageClamp(Number(c.page), total) === Number(c.shown)
      && (c.first === '-' ? range === null : range?.first === Number(c.first) && range?.last === Number(c.last));
  });
  each('randomFresh', (c) =>
    rules.freshPick({ drawn: c.drawn.split(','), seen: c.seen === '-' ? [] : c.seen.split(',') }) === c.expect);
  // --- the page in Polish, and in a light theme (W6, W7) ------------------------------------------
  //
  // **Every text has its Polish, or the check fails** -- the language table's exhaustive `when`.
  // Three sources of text, each read from the files rather than from what one run happened to draw:
  // the `t(...)` and `tn(...)` calls in `app.js`, the markup in `index.html`, and nothing else --
  // a sentence left outside `t()` is caught by the third check.
  {
    const i18n = window.__i18n;
    check(i18n.language() === 'en', 'a browser that speaks English gets the page in English');
    const cases = [
      [['system', ['pl-PL', 'en']], 'pl', 'the browser says Polish first: Polish'],
      [['system', ['de-DE', 'en-GB']], 'en', 'the first language the page has wins, not the first listed'],
      [['system', ['fr']], 'en', 'none it has: English'],
      [['en', ['pl-PL']], 'en', 'a choice beats the browser'],
      [['pl', ['en-US']], 'pl', 'and the other way round'],
      [['system', []], 'en', 'a browser that says nothing: English'],
    ];
    for (const [[choice, list], want, what] of cases) check(i18n.resolveLanguage(choice, list) === want, what);

    const appSource = fs.readdirSync('web/src').filter((file) => file.endsWith('.js'))
      .map((file) => fs.readFileSync(`web/src/${file}`, 'utf8')).join('\n');
    const keys = new Set();
    for (const m of appSource.matchAll(/\b(?:t|uiMessageText|message)\(\s*(['"])((?:\\.|(?!\1).)*)\1/g)) keys.add(m[2].replace(/\\(['"\\])/g, '$1'));
    for (const m of appSource.matchAll(/\b(?:tn|uiPluralText|pluralMessage)\([^,]+,\s*(['"])(?:\\.|(?!\1).)*\1\s*,\s*(['"])((?:\\.|(?!\2).)*)\2/g)) {
      keys.add(m[3].replace(/\\(['"\\])/g, '$1'));
    }
    const untranslated = [...keys].filter((k) => !i18n.hasPolish(k));
    check(keys.size > 150 && untranslated.length === 0,
      `every one of the page modules' ${keys.size} texts has its Polish` + (untranslated.length ? ` -- missing: ${untranslated.slice(0, 5).join(' | ')}` : ''));

    const markup = new JSDOM(fs.readFileSync('web/src/index.html', 'utf8')).window.document;
    // Names that are names in both languages, and so have no entry to find.
    const sameInBoth = new Set(['Protracktor', 'Modland', 'ASMA']);
    const staticMissing = [...i18n.staticTexts(markup.body)].filter((text) => !sameInBoth.has(text) && !i18n.hasPolish(text));
    check(staticMissing.length === 0,
      'every text in index.html has its Polish' + (staticMissing.length ? ` -- missing: ${staticMissing.slice(0, 5).join(' | ')}` : ''));

    // A sentence written into app.js without `t()` is English on a Polish page. What is left outside
    // is data or plumbing, named here one by one so a new one has to be argued for.
    const plumbing = new Set([
      'insecure context', 'From the phone', 'fetching the list',
      'fetching the whole archive (20 MB), this browser will not ask for part of it',
      'bheld yes', 'bmeta bwarn', '${named} — Protracktor web',
      "${PUBLIC_PAGE}#${PLAY_PREFIX}${await deflateFragment(lines.join('\\n'))}",
    ]);
    const sentenceSources = ['app.js', 'queue-view.js', 'random-filters-view.js', 'saved-places-view.js']
      .map((file) => fs.readFileSync(`web/src/${file}`, 'utf8')).join('\n');
    const code = sentenceSources.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '')
      .replace(/\b(?:t|tn|uiMessageText|uiPluralText|message|pluralMessage)\((?:[^()'"`]|'(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"|`[^`]*`|\((?:[^()]|\([^()]*\))*\))*\)/g, 'T()');
    const loose = [];
    for (const m of code.matchAll(/'((?:[^'\\\n]|\\.)*)'|`([^`]*)`|"((?:[^"\\\n]|\\.)*)"/g)) {
      const text = m[1] ?? m[2] ?? m[3] ?? '';
      if (/[A-Za-z]{3,} [a-z]{2,}/.test(text) && !/^(https?:|[#.]\w|\w+\(|M\d|<)/.test(text) && !plumbing.has(text)) loose.push(text);
    }
    check(loose.length === 0, 'no sentence in app.js is left outside t()' + (loose.length ? ` -- ${loose.slice(0, 3).join(' | ')}` : ''));

    // The same page, drawn in Polish: the markup's texts and the three read attributes change, and a
    // count takes the Polish form its number asks for.
    const polish = new JSDOM(fs.readFileSync('web/src/index.html', 'utf8')).window.document;
    i18n.useLanguage('pl');
    i18n.translateStatic(polish.body);
    check(polish.getElementById('tab-browse')?.textContent.includes('Przeglądaj'), 'in Polish, Browse reads Przeglądaj, as in the app');
    check(polish.getElementById('seek')?.getAttribute('aria-label') === 'Pozycja'
      && polish.getElementById('next')?.getAttribute('title') === 'Następny',
      'and what a screen reader or a tooltip says is translated too');
    check(i18n.tn(1, '{n} track', '{n} tracks') === '1 utwór'
      && i18n.tn(3, '{n} track', '{n} tracks') === '3 utwory'
      && i18n.tn(5, '{n} track', '{n} tracks') === '5 utworów'
      && i18n.tn(22, '{n} track', '{n} tracks') === '22 utwory',
      'a count takes its Polish form: 1 utwór, 3 utwory, 5 utworów, 22 utwory');
    check(i18n.t('Nothing playing') === 'Nic nie gra', 'and a sentence its Polish');
    i18n.useLanguage('en');
    check(i18n.t('Nothing playing') === 'Nothing playing' && i18n.tn(2, '{n} track', '{n} tracks') === '2 tracks',
      'back in English, English again');
  }

  // The theme (W7): the choice is written where the page reads it before the first frame, and
  // "System" hands the decision back to the browser.
  {
    const html = window.document.documentElement;
    const pick = (value) => {
      const input = window.document.querySelector(`input[name="theme"][value="${value}"]`);
      input.checked = true;
      input.onchange();
    };
    pick('light');
    check(html.dataset.theme === 'light' && window.localStorage.getItem('protracktor.theme') === 'light',
      'Theme → Light pins the page light, and remembers it');
    pick('dark');
    check(html.dataset.theme === 'dark', 'Theme → Dark pins it dark');
    pick('system');
    check(!('theme' in html.dataset) && window.localStorage.getItem('protracktor.theme') === 'system',
      'Theme → System lets the browser decide again');

    // **Contrast in both themes**, from the tokens themselves: every pair the page sets text in,
    // at 4.5:1, the WCAG level for body text. A light theme that nobody can read is not a theme.
    const css = fs.readFileSync('web/src/index.html', 'utf8');
    const token = {};
    for (const m of css.matchAll(/--([a-z-]+): light-dark\((#[0-9A-Fa-f]{6}), (#[0-9A-Fa-f]{6})\)/g)) token[m[1]] = { light: m[2], dark: m[3] };
    const luminance = (hex) => {
      const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
        .map((v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
      return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    };
    const ratio = (a, b) => { const [x, y] = [luminance(a), luminance(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };
    const pairs = [
      ['on-surface', 'bg'], ['on-surface-variant', 'bg'], ['on-surface', 'surface-container'],
      ['on-surface-variant', 'surface-container'], ['on-secondary-container', 'secondary-container'],
      ['on-primary', 'primary'], ['primary', 'bg'], ['error', 'bg'],
    ];
    const weak = [];
    for (const theme of ['light', 'dark']) {
      for (const [fg, bg] of pairs) {
        if (!token[fg] || !token[bg]) { weak.push(`${fg} or ${bg} has no light-dark token`); continue; }
        const r = ratio(token[fg][theme], token[bg][theme]);
        if (r < 4.5) weak.push(`${theme}: ${fg} on ${bg} is ${r.toFixed(2)}:1`);
      }
    }
    check(weak.length === 0, 'text meets 4.5:1 in both themes' + (weak.length ? ` -- ${weak.join('; ')}` : ''));
  }

  // --- what the page carries and says about itself (W4) ---------------------------------------
  //
  // **The page's engine links nothing it does not name.** The web build is `native/CMakeLists.txt`
  // configured by `build-web-engine.sh`'s own flags, plus what Emscripten brings (its runtime, and
  // zlib when asked for) and the scripts in `web/lib/`. Derived from those files rather than listed,
  // so a decoder switched on for the browser without a notice fails here -- the page's
  // `NoticesCoverTheBuildTest`.
  {
    const table = fs.readFileSync('app/notices/components.tsv', 'utf8');
    const listed = new Set(rules.parseNotices(table, 'web').map((c) => c.id));
    const cmake = fs.readFileSync('native/CMakeLists.txt', 'utf8');
    const script = fs.readFileSync('scripts/build-web-engine.sh', 'utf8');
    const defaults = Object.fromEntries([...cmake.matchAll(/option\((\w+)\s+"[^"]*"\s+(ON|OFF)\)/g)].map((m) => [m[1], m[2] === 'ON']));
    const set = Object.fromEntries([...script.matchAll(/-D(PROTRACKTOR_\w+)=(ON|OFF)/g)].map((m) => [m[1], m[2] === 'ON']));
    const on = (flag) => set[flag] ?? defaults[flag] ?? false;
    const built = new Set();
    const open = [];
    for (const line of cmake.split('\n')) {
      const ifMatch = line.match(/^\s*if\((\w+)\)/);
      if (ifMatch) { open.push(ifMatch[1]); continue; }
      if (/^\s*endif\(/.test(line)) { open.pop(); continue; }
      const sub = line.match(/^\s*add_subdirectory\((?:backends\/)?(\w+)\)/);
      if (sub && sub[1] !== 'engine' && open.every(on)) built.add(sub[1]);
    }
    check(built.size >= 8 && !built.has('uade') && built.has('zxtune'),
      `the web build is read as what it is: ${[...built].join(', ')}`);
    const required = new Set(['protracktor', 'emscripten', ...built]);
    if (built.has('zxtune')) required.add('fmt');
    if (/-sUSE_ZLIB=1/.test(script)) required.add('zlib');
    for (const file of fs.readdirSync('web/lib')) if (file.endsWith('.js')) required.add(file.replace(/\.js$/, ''));
    const unlisted = [...required].filter((id) => !listed.has(id));
    check(unlisted.length === 0, `everything the page links has a notice${unlisted.length ? `: missing ${unlisted.join(', ')}` : ''}`);
    check(!listed.has('uade') && !listed.has('oboe') && !listed.has('androidx'),
      'and the page names nothing it does not carry -- no UADE, nothing of Android');
    for (const c of rules.parseNotices(table, 'web')) {
      check(c.files.length > 0, `${c.id} names at least one licence file`);
    }
  }
  {
    const blocks = rules.privacyBlocks(fs.readFileSync('store/privacy-policy.md', 'utf8'));
    // And in Polish, the phone's same rule: the date first, then the Polish section's own headings.
    const polishBlocks = rules.privacyBlocks(fs.readFileSync('store/privacy-policy.md', 'utf8'), true);
    check(polishBlocks[0]?.text.startsWith('Effective date:') && polishBlocks[1]?.kind === 'heading'
      && polishBlocks[1]?.text === 'Administrator',
      'the Polish page shows the policy\'s Polish section, under the same date');
    const english = fs.readFileSync('store/privacy-policy.md', 'utf8').split('## Polski')[0];
    const headings = [...english.matchAll(/^### (.+)$/gm)].map((m) => rules.cleanLegal(m[1]));
    check(blocks[0]?.text.startsWith('Effective date:'), 'the privacy policy opens with its date');
    check(JSON.stringify(blocks.filter((b) => b.kind === 'heading').map((b) => b.text)) === JSON.stringify(headings),
      'every English heading of the policy is shown, in order, and no Polish one');
    check(blocks.every((b) => !b.text.includes('**') && !b.text.includes('`')), 'with its Markdown taken off');
    check(blocks.at(-1)?.kind !== 'heading' && headings.at(-1) === 'Changes', 'down to its last section, Changes, and its text');
  }

  // What History records (A56), the same rows `RuleCasesTest` runs against `HistoryRecording`.
  each('historyRecords', (c) =>
    rules.recordsPlay({ walkingResults: yes(c.walkingResults), fromHistory: yes(c.fromHistory) }) === yes(c.expect));
  // A length as the time display shows it, the same rows `RuleCasesTest` runs against `formatTotal`.
  each('lengthTotal', (c) => rules.clockTotal(Number(c.seconds)) === c.expect);
  // The number at the bar's end and the room it gets, the same rows `RuleCasesTest` runs (A58).
  each('barLabel', (c) => {
    const label = rules.barTotalText(Number(c.seconds), yes(c.approximate));
    return label === c.label && rules.fitsBarLabel(label) === yes(c.fits);
  });
  // When a now-playing line may scroll, the same rows `RuleCasesTest` runs against `DockMarquee`.
  each('lineScrolls', (c) =>
    rules.lineScrolls({ animationsOn: yes(c.animationsOn), isStatus: yes(c.isStatus) }) === yes(c.expect));
  check(rules.lineScrollPass(0) === null && rules.lineScrollPass(-5) === null, 'a line that fits does not move');
  {
    const pass = rules.lineScrollPass(60);
    check(pass && pass.duration === 4000 && pass.pauseShare === 0.5,
      'a line 60 px too long: two seconds still, two seconds moving at 30 px a second');
  }
  // How far the seek bar runs, the same rows `RuleCasesTest` runs against `BarLength`.
  each('barLength', (c) => {
    const bar = rules.barLength({ duration: Number(c.duration), endsAt: c.endsAt === '-' ? 0 : Number(c.endsAt), fallback: Number(c.fallback) });
    return Math.abs(bar.seconds - Number(c.seconds)) < 0.001 && bar.approximate === yes(c.approximate);
  });
  // What a search matches, the same rows `RuleCasesTest` runs against `SearchTerms`.
  each('searchMatch', (c) =>
    rules.searchMatches(c.query, c.title, c.author === '-' ? '' : c.author) === (c.expect === 'yes'));
  // HVSC's time tokens, the same rows `RuleCasesTest` runs against `SongLengths.parseTime`. A SID's
  // whole length comes from reading these right; there is nothing in the file to fall back on.
  const lengthsModule = await import(path.resolve('web/src/songlengths.js'));
  each('songLengthTime', (c) => {
    const got = lengthsModule.parseSongLengthTime(c.token);
    return c.expect === '-' ? got === null : got === Number(c.expect);
  });
}

// --- a format learnt after the download costs nothing ------------------------------------------
//
// **The whole of `docs/ROADMAP_FORMATS.md` step 0, checked end to end.** An index holds every row
// the archive lists; what this build can open is decided where it is read and re-decided locally.
// Before this, one format added meant every user fetching Modland's 5.76 MB again — and the
// roadmap has four items that would each have charged it.
if (window.__api?.catalogueStore) {
  const store = window.__api.catalogueStore;
  const archiveApi = window.__archive;
  await store.clear('modland:');

  const lines = [
    '1\tProtracker/4-Mat/elysium.mod',
    '2\tSpectrum/PT3/x/bomb.pt3',
    '3\tSpectrum/PT3/x/lasers.pt3',
  ].join('\n');
  const canPlayMod = (name) => name.endsWith('.mod');
  const built = archiveApi.toRecords(lines, 'modland', canPlayMod);
  await store.putAll(built.records);
  await store.putAll([{ key: 'modland:meta', tracks: built.tracks, total: built.total,
                        complete: true, formats: built.formats, buckets: built.buckets,
                        fingerprint: 'before' }]);

  check(built.total === 3 && built.tracks === 1,
    'three rows stored, one of them playable', `${built.total}/${built.tracks}`);
  check((await archiveApi.tracksIn('Spectrum', 'PT3/x', 'modland')).length === 0,
    'the folder of a format this build cannot open lists nothing');
  check((await archiveApi.formats('modland')).length === 1,
    'and that format is not offered at the top level');

  // The build learns the format. No fetch, no network, one pass over what is already here.
  const offered = await archiveApi.refreshPlayable('modland', () => true);
  check(offered === 3, 'learning a format re-decides the stored rows', String(offered));
  check((await archiveApi.tracksIn('Spectrum', 'PT3/x', 'modland')).length === 2,
    'the folder fills in, from rows that were downloaded months ago');
  check((await archiveApi.formats('modland')).map((f) => f.name).sort().join(',') === 'Protracker,Spectrum',
    'the format appears at the top level');
  const hits = (await archiveApi.searchTitles('lasers', 20, 'modland')).hits;
  check(hits.length === 1, 'and search finds it, which means the title shards were rebuilt');

  // And the other direction: a format lost must disappear from every derived record, not just from
  // the folder. A stale title shard is a tune findable in search and absent from Browse.
  await archiveApi.refreshPlayable('modland', canPlayMod);
  check((await archiveApi.searchTitles('lasers', 20, 'modland')).hits.length === 0,
    'losing a format empties the search as well as the folder');

  // A partial index -- written before any of this -- cannot be repaired locally and must say so.
  await store.putAll([{ key: 'modland:meta', tracks: 1, total: 3, complete: false }]);
  check((await archiveApi.refreshPlayable('modland', () => true)) === null,
    'and an index from before step 0 is left alone, because its rows were never downloaded');
  await store.clear('modland:');
}

// --- the dice never draws what this build cannot open ------------------------------------------
//
// The index holds the whole archive since `docs/ROADMAP_FORMATS.md` step 0, so every reader has to
// ask for the playable part. **The dice is the reader where getting it wrong costs most**: it would
// fetch a file nothing can decode and move on, which a listener experiences as the dice skipping.
// The phone proves the same thing in `CataloguePlayableTest`.
if (window.__api?.catalogueStore && window.__archive) {
  const store = window.__api.catalogueStore;
  const archiveApi = window.__archive;
  await store.clear('modland:');
  await store.clear('asma:');

  const lines = [];
  for (let i = 0; i < 20; i++) lines.push(`1\tProtracker/4-Mat/good${i}.mod`);
  for (let i = 0; i < 80; i++) lines.push(`1\tProtracker/4-Mat/bad${i}.zzzznope`);
  const built = archiveApi.toRecords(lines.join('\n'), 'modland', (n) => n.endsWith('.mod'));
  await store.putAll(built.records);
  await store.putAll([{ key: 'modland:meta', tracks: built.tracks, total: built.total,
                        complete: true, formats: built.formats, buckets: built.buckets }]);

  const table = await archiveApi.buildRandomTable();
  check(table.total === 20, 'the pool counts only what can be played', String(table.total));
  const drawn = [];
  for (let i = 0; i < 40; i++) {
    // Spread across the whole pool rather than trusting Math.random to.
    const at = (i + 0.5) / 40;
    drawn.push(await archiveApi.drawTrack(table, () => at));
  }
  check(drawn.every((t) => t && t.name.endsWith('.mod')),
    'and forty draws across the pool are all playable',
    drawn.filter((t) => !t || !t.name.endsWith('.mod')).map((t) => t?.name ?? 'null').join(','));
  // Every one of the twenty is reachable: an off-by-one in the bucket arithmetic would show as a
  // pool that only ever hands back its first or last tune.
  check(new Set(drawn.map((t) => t.name)).size === 20,
    'and every playable tune in the pool can come up', String(new Set(drawn.map((t) => t.name)).size));
  await store.clear('modland:');
}

// --- clearing one archive's rows ----------------------------------------------------------------
//
// **Re-indexing is ninety times slower than indexing** if `catalogue.clear` walks a cursor
// deleting record by record: 281 ms to write 20,000 rows and 26 seconds to delete them again. From
// the outside that is two or three seconds the first time and twenty the second, apparently stuck
// on "sorting" -- the first time there is nothing to clear. One `delete` over the key range
// instead.
//
// Speed is not what these check; a benchmark in a test suite measures the machine it runs on. They
// check the thing that made the fast version worth trusting: **that the range still deletes exactly
// the right rows**. `modlandish:` is the case that matters, because a prefix scan written by hand
// gets it wrong.
if (window.__api?.catalogueStore) {
  const store = window.__api.catalogueStore;
  await store.putAll([
    { key: 'modland:a', v: 1 },
    { key: 'modland:z', v: 2 },
    { key: 'asma:a', v: 3 },
    { key: 'modlandish:a', v: 4 },
  ]);
  await store.clear('modland:');
  const left = (await store.byPrefix('')).map((r) => r.key).sort();
  check(!left.includes('modland:a') && !left.includes('modland:z'),
    'clearing an archive removes its rows', left.join(', '));
  check(left.includes('asma:a'), 'and leaves another archive alone', left.join(', '));
  check(left.includes('modlandish:a'),
    'and leaves an archive whose name merely starts the same way', left.join(', '));
  await store.clear('asma:');
  await store.clear('modlandish:');
}

// --- searching for two words -------------------------------------------------------------------
//
// The rule is checked from the shared file above; this checks that the **search actually uses it**,
// through the real store and the real shard layout. The case that matters is the second row: a
// file named `space_ninja.mod`, typed as `space ninja`.
if (window.__api?.catalogueStore) {
  const store = window.__api.catalogueStore;
  const entries = [
    ['space_ninja.mod', 'Protracker', '4-Mat'],
    ['spaceninja.mod', 'Protracker', '4-Mat'],
    ['space-robot.mod', 'Protracker', '4-Mat'],
  ];
  await store.putAll([{ key: 'modland:titles:sp', entries }]);
  const found = async (q) => (await window.__api.searchTitlesNow(q)).hits.map((h) => h.name).sort();

  check((await found('space ninja')).join(',') === 'space_ninja.mod,spaceninja.mod',
    'two words find a separator and no separator alike, and nothing else',
    (await found('space ninja')).join(','));
  check((await found('ninja space')).join(',') === 'space_ninja.mod,spaceninja.mod',
    'and the order they were typed in does not matter');
  check((await found('SPACE NINJA')).length === 2, 'nor does their case');
  check((await found('ninja')).length === 2, 'one word still works as it always did');
  // The direction this deliberately does not cover, stated as a check so that the day somebody
  // decides to pay for it, a passing test says what changed.
  check((await found('spaceninja')).join(',') === 'spaceninja.mod',
    'and a run-on query still misses the separated name, which is the measured trade in rules.js');
  await store.clear('modland:titles:');
}

// --- MD5, and the lookup it is the key to ---------------------------------------------------------
//
// **Written out rather than fetched from anywhere**, because `crypto.subtle` does not offer MD5 and
// never will: it is broken as a *security* hash. Nothing here is security -- HVSC chose it as a
// key twenty years ago, and a lookup has to use the key the database was written with.
//
// So it is checked against the vectors published with the algorithm. An MD5 that is subtly wrong
// finds nothing and looks exactly like a database that has never heard of the tune.
{
  const lengths = await import(path.resolve('web/src/songlengths.js'));
  const encode = (text) => new TextEncoder().encode(text);
  const vectors = [
    ['', 'd41d8cd98f00b204e9800998ecf8427e'],
    ['a', '0cc175b9c0f1b6a831c399e269772661'],
    ['abc', '900150983cd24fb0d6963f7d28e17f72'],
    ['message digest', 'f96b697d7cb7938d525a2f31aaf161d0'],
    ['abcdefghijklmnopqrstuvwxyz', 'c3fcd3d76192e4007dfb496cca67e13b'],
    ['12345678901234567890123456789012345678901234567890123456789012345678901234567890',
      '57edf4a22be3c955ac49da2e2107b67a'],
  ];
  const wrong = vectors.filter(([text, want]) => lengths.md5(encode(text)) !== want);
  check(wrong.length === 0, 'MD5 agrees with the vectors published with the algorithm',
    wrong.map(([t]) => JSON.stringify(t)).join(', '));

  // **A block boundary and the length field above 2^32 bits.** 56 bytes is the last size that fits
  // its padding in one block and 64 is the first that does not, which is where a hand-written MD5
  // goes wrong. Checked against the same implementation at a size the page will really meet.
  const long = new Uint8Array(200_000);
  for (let i = 0; i < long.length; i++) long[i] = (i * 7) & 0xff;
  check(/^[0-9a-f]{32}$/.test(lengths.md5(long)), 'and hashes a file-sized buffer');
  check(lengths.md5(new Uint8Array(56)) !== lengths.md5(new Uint8Array(64)),
    'and 56 bytes and 64 bytes hash differently, which is where padding goes wrong');

  // The parse, the shard and the lookup, end to end through the real store.
  if (window.__api?.catalogueStore) {
    const parsed = lengths.parseSongLengths(
      '[Database]\n; /MUSICIANS/H/Hubbard_Rob/Commando.sid\n' +
      '6d019ecba831a9f853675aac29a61c10=3:55.594 1:01.288 0:06\n' +
      'ffffffffffffffffffffffffffffffff=bad\n',
    );
    check(parsed.length === 1, 'a line with an unreadable time is dropped whole', `${parsed.length} kept`);
    check(parsed[0].seconds.join(',') === '235.594,61.288,6', 'and every subsong is kept',
      parsed[0].seconds.join(','));
  }
}

// --- the empty playlist (W11) --------------------------------------------------------------------
//
// The phone's EmptyPlaylist: nothing said until it is known what is held, then the download when
// nothing is and Browse when something is. Last, because it empties the stored indexes.
if (window.__api) {
  console.log('\nthe empty playlist:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 60));
  const store = api.catalogueStore;
  if (api.awayState()) api.endSession();
  if (api.randomState()) api.endRandom();
  await store.clear('modland:');
  await store.clear('asma:');
  api.setQueue([]);
  api.showPanel(null);
  await settle();
  const box = $('emptyplaylist');
  const action = $('emptyaction');
  check(!box.hidden && $('emptybody').textContent.startsWith('Nothing to browse yet')
        && action.textContent === 'Get some music to browse' && action.querySelector('svg'),
    'with nothing held, the empty list offers the download, with its icon and its words');
  action.click();
  await settle();
  check(!$('downloads').hidden && $('downloads').querySelectorAll('input:checked').length >= 2,
    'which opens the native-style missing-data picker without starting downloads');
  api.showPanel(null);
  await store.putAll([{ key: 'modland:meta', tracks: 3, formats: 1 }]);
  api.render();
  await settle();
  check(!box.hidden && action.textContent === 'Browse' && action.querySelector('svg'),
    'with a catalogue held, it offers Browse instead');
  api.setQueue(['https://modland.com/pub/modules/Protracker/4-Mat/a.mod']);
  await settle();
  check(box.hidden, 'and says nothing once the list has something in it');
  await store.clear('modland:');
}

// --- a tune whose length nobody knows still has a bar (variant (a), 2026-09-22) ---------------------
if (window.__api) {
  console.log('\na bar to where playback stops:');
  const api = window.__api;
  api.setQueue(['https://modland.com/pub/modules/Nintendo%20Sound%20Format/3-108/new%20rally-x.nsf']);
  api.onWorklet({ type: 'opened', duration: 0, subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100,
                  describe: 'title\tnew rally-x\nseekable\t1\nends_at\t158', current: 0 });
  api.onWorklet({ type: 'position', seconds: 10 });
  check(!$('seek').disabled && $('remaining').textContent === '~2:38',
    'a looping NSF can be seeked, over a bar that ends where playback will stop, marked ~',
    `${$('seek').disabled ? 'disabled' : 'enabled'}, "${$('remaining').textContent}"`);
  api.onWorklet({ type: 'opened', duration: 30.5, subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100,
                  describe: 'title\tjingle\nseekable\t1', current: 0 });
  api.onWorklet({ type: 'position', seconds: 10 });
  check($('remaining').textContent === '0:30', 'and a measured one is a length, with no ~', $('remaining').textContent);
}

// --- a seek that takes a while (Q11) --------------------------------------------------------------
//
// A SID seeks by running its machine there. Until the worklet says it has landed the bar stays where
// it was let go, a stale position cannot pull it back, and after 300 ms a spinner stands where the
// elapsed time was -- the phone's SeekProgress.
if (window.__api) {
  console.log('\na seek that takes a while:');
  const api = window.__api;
  api.setQueue(['https://modland.com/pub/modules/Protracker/4-Mat/seek.mod']);
  api.onWorklet({ type: 'opened', duration: 240, subsongs: 1, canSeek: true, preferredRate: 44100, rate: 44100,
                  describe: 'title\tseek test\nseekable\t1', current: 0 });
  await new Promise((r) => setTimeout(r, 30));
  $('seek').value = 750;
  $('seek').onchange();
  api.onWorklet({ type: 'position', seconds: 12 });
  check($('seek').value === '750' && !$('elapsed').classList.contains('seeking'),
    'the bar stays where it was let go, and a quick seek shows no spinner');
  await new Promise((r) => setTimeout(r, 350));
  check($('elapsed').classList.contains('seeking') && $('elapsed').getAttribute('aria-label') === 'Seeking',
    'a seek still running after 300 ms shows a spinner where the time was, named for a screen reader');
  api.onWorklet({ type: 'seeked', seconds: 180 });
  check(!$('elapsed').classList.contains('seeking') && $('elapsed').textContent === '3:00',
    'and when it lands the time comes back, at the new place');
  api.onWorklet({ type: 'position', seconds: 181 });
  check($('elapsed').textContent === '3:01', 'and positions are followed again');

  // Ten clicks while a seek runs: only the last is sent, and only once the running one lands.
  // A seek of its own first, so one is running when the ten clicks arrive.
  $('seek').value = 50;
  $('seek').onchange();
  const before = window.__toWorklet.length;
  for (const value of [100, 200, 300, 400, 500, 600, 700, 800, 900, 950]) {
    $('seek').value = value;
    $('seek').onchange();
  }
  const posted = () => window.__toWorklet.slice(before).filter((m) => m?.type === 'seek').map((m) => m.seconds);
  check(posted().length === 0, 'ten clicks while a seek runs send nothing yet', JSON.stringify(posted()));
  api.onWorklet({ type: 'seeked', seconds: 12 });
  check(posted().length === 1 && Math.abs(posted()[0] - 228) < 0.01,
    'and when it lands, only the last place asked for is sent', JSON.stringify(posted()));
  api.onWorklet({ type: 'seeked', seconds: 228 });
  check($('elapsed').textContent === '3:48', 'which is where it ends up');
}

// --- the page's source, and what pairing sends (2026-09-22) -------------------------------------
if (window.__api) {
  console.log('\nsource and pairing notices:');
  const settle = () => new Promise((r) => setTimeout(r, 60));
  const source = $('open-source');
  check(source?.querySelector('svg') && source.textContent.trim() === 'Source code'
        && source.href.startsWith('https://github.com/przunk/protracktor'),
    'Settings offers the source code, icon and word, linked to the repository');
  const sending = $('sendingnote').textContent.replace(/\s+/g, ' ');
  check(sending.includes('pass through the server that hosts this page') && sending.includes('nothing is written to disk'),
    'and says what passes through the page\'s server when a phone sends');
  check($('pairprivacy').textContent.replace(/\s+/g, ' ').includes('Pair only with a page you')
        && $('pair-privacy').querySelector('svg') && $('pair-privacy').textContent.trim() === 'Privacy policy',
    'the pairing code says the same beside it, with the privacy policy one press away');
  $('pair-privacy').click();
  await settle();
  check(!$('legal').hidden && $('legaltitle').textContent === 'Privacy policy', 'which opens the policy');
  window.__api.showPanel(null);
  window.__staticHost = true;
  await window.__api.pair();
  check($('pairnote').textContent.startsWith('This page is served without its pairing service')
        && !$('qr').children.length,
    'on a static host with no pairing service, the pairing sheet says so instead of showing a dead code');
  window.__staticHost = false;
}

// --- decoder filenames survive display titles (C121) --------------------------------------------
if (window.__api) {
  console.log('\ndecoder filenames:');
  const api = window.__api;
  const { played } = await import(path.resolve('web/src/store.js'));
  const cases = [
    { url: 'https://modland.com/pub/modules/Spectrum/Pro%20Tracker%203/Mr.%20Beeper/african.pt3',
      name: '+AFRICAN SONG+', expected: 'african.pt3' },
    { url: 'https://asma.atari.org/asma/Composers/Rogers_Charles/Quest_For_Cool.sap',
      name: 'The Quest For Cool', expected: 'Quest_For_Cool.sap' },
    { url: 'https://asma.atari.org/asma/Composers/Rogers_Charles/Quest_For_Cool.sap',
      name: 'The Quest For Cool with an empty file field', file: '', expected: 'Quest_For_Cool.sap' },
    { url: 'https://api.modarchive.org/downloads.php?moduleid=42#original%20file.mod',
      name: 'Visible archive title', expected: 'original file.mod' },
    { url: 'content://phone/document/42', name: 'Visible local title', file: 'original.sap',
      data: new ArrayBuffer(64), expected: 'original.sap' },
  ];
  const OriginalWorker = window.Worker;
  const exports = [];
  window.Worker = class {
    postMessage(message, transfer) {
      exports.push(structuredClone(message, { transfer }));
      this.onmessage({ data: { ok: false, reason: 'filename boundary check' } });
    }
  };
  try {
    for (const { expected, ...entry } of cases) {
      api.setQueue([entry]);
      window.__toWorklet.length = 0;
      await api.playAt(0);
      const opened = window.__toWorklet.find((message) => message.type === 'open');
      check(opened?.name === expected, `playback uses ${expected} instead of the display title`);
      check($('title').textContent === entry.name, `the display title stays visible for ${expected}`);
      api.onWorklet({ type: 'opened', describe: `title\t${entry.name}`, duration: 30,
        subsongs: 1, current: 0, preferredRate: 44100, rate: 44100, canSeek: true });
      await new Promise((resolve) => setTimeout(resolve, 20));
      const recorded = (await played.recent()).find((row) => row.url === entry.url);
      check(recorded?.file === expected, `History retains the decoder filename ${expected}`);

      window.__toWorklet.length = 0;
      const informing = api.informAbout(entry);
      // Storage latency varies; the request itself is the synchronization point.
      await reachPageState(() => window.__toWorklet.some((message) => message.type === 'describe'));
      const described = window.__toWorklet.find((message) => message.type === 'describe');
      check(described?.name === expected, `Information uses the decoder filename ${expected}`);
      if (described) api.onWorklet({ type: 'described', id: described.id, ok: false, reason: 'filename boundary check' });
      await informing;

      await api.shareAsAudio(entry);
      check(exports.at(-1)?.name === expected, `audio export uses the decoder filename ${expected}`);
    }
  } finally {
    window.Worker = OriginalWorker;
  }
}

// --- Browse as the phone draws it (W8) -------------------------------------------------------------
//
// The root's four rows, the catalogues with their held marks and one button each, the grouped Song
// metadata row, and a download that shows itself in its row rather than emptying the screen. Last,
// because the download it starts is held open on purpose and never finishes.
if (window.__api) {
  console.log('\nBrowse as the phone draws it:');
  const api = window.__api;
  const settle = () => new Promise((r) => setTimeout(r, 60));
  const store = api.catalogueStore;
  await store.clear('modland:');
  await store.clear('asma:');
  await window.__archive.clearSongLengths();
  await window.__archive.clearSongMetadata();
  api.showPanel('browse');
  await api.browseTo([]);
  const root = [...$('browselist').children];
  check(root.map((li) => li.querySelector('.bname').textContent).join('|') === 'Online catalogues|Saved places|Random|History|Search'
        && root.every((li) => li.querySelector('svg') && li.querySelector('.bmeta').textContent),
    "the root is the phone's: online catalogues, Saved places, Random, History and Search, each with its icon and one line");
  root[0].click();
  await settle();
  const rowsNow = () => [...$('browselist').children];
  const named = (name) => rowsNow().find((li) => li.querySelector('.bname')?.textContent === name);
  check($('browsetitle').textContent === 'Online catalogues' && named('Modland') && named('ASMA') && named('Song metadata'),
    'which opens on Modland, ASMA and the song metadata');
  const modland = named('Modland');
  check(!modland.querySelector('.bheld.yes') && modland.querySelector('.bheld svg')
        && modland.querySelector('.bdl').getAttribute('aria-label') === 'Download the index for Modland'
        && modland.querySelector('.bmeta').textContent.startsWith('Not indexed yet'),
    'a catalogue that is not here: a dimmed cloud, Download, and a line that says so');
  modland.click();
  await settle();
  check($('browsetitle').textContent === 'Online catalogues', 'and it does not open onto nothing');

  await store.putAll([{ key: 'modland:meta', tracks: 3, total: 3, complete: true, formats: 1, buckets: 1, fingerprint: 'x' }]);
  await api.browseTo(['catalogues']);
  const held = named('Modland');
  check(held.querySelector('.bheld.yes') && held.querySelector('.bmeta').textContent === '3 tunes'
        && held.querySelector('.bdl').getAttribute('aria-label') === 'Update the index for Modland',
    'a catalogue that is here: the tick, how many tunes, and Refresh instead of Download');
  held.click();
  await settle();
  check($('browsetitle').textContent === 'Modland', 'and it opens');

  await api.browseTo(['catalogues']);
  check(!named('Song metadata').querySelector('.bheld.yes'), 'the song metadata is one row with no tick while either half is missing');
  await store.putAll([{ key: 'lengths:meta', tunes: 2 }, { key: 'songdb:meta', tunes: 5 }]);
  await api.browseTo(['catalogues']);
  check(named('Song metadata').querySelector('.bheld.yes') && named('Song metadata').querySelector('.bmeta').textContent === '7 tunes',
    'and one tick, counting both, once the SID lengths and songdb are here');

  // A download in progress, held open: it shows in its own row, and the list stays.
  holdTrackFetch = true;
  api.onWorklet({ type: 'ready', backends: 'openmpt:0.8.9;sc68:3.0.0b;asap:8.0.0;gme:0.6.5;sidplayfp:3.1.1;minimp3:ea99364;zxtune:none' });
  named('Modland').querySelector('.bdl').click();
  await settle();
  check(named('Modland')?.querySelector('.bbusy .spinner') && named('ASMA') && named('Song metadata'),
    'a download shows a spinner in its own row, and the other rows stay where they are');
  // **Nothing jumps** (the owner, 2026-09-23): the spinner says nothing on screen -- a word under it
  // made it twice the button's width -- and a redraw of the catalogues swaps the list in one go, so
  // at no moment is it empty. Asked synchronously, before any read the redraw waits for.
  const busy = named('Modland')?.querySelector('.bbusy');
  check(busy && busy.textContent.trim() === '' && busy.getAttribute('aria-label'),
    'the spinner stands in the button\'s place with no word beside it, and says it to a screen reader');
  const before = $('browselist').children.length;
  const note = $('browsenote').textContent;
  const redraw = api.renderBrowse();
  check(before > 0 && $('browselist').children.length === before && $('browsenote').textContent === note,
    'a redraw of the catalogues never empties the list or the note on the way');
  await redraw;
  holdTrackFetch = false;
  api.showPanel(null);
}

// W01: ported ownership/save scenarios from ActiveQueueTest and PlaylistSessionTest.
if (window.__api?.editorNow) {
  console.log('\nindependent editor and playback:');
  const api = window.__api;
  const store = api.storeNow;
  const settle = (ms = 70) => new Promise((resolve) => setTimeout(resolve, ms));
  const tap = (button) => {
    button.dispatchEvent(new window.Event('pointerdown'));
    button.dispatchEvent(new window.Event('pointerup'));
    button.click();
  };
  const urls = (tracks) => tracks.map((entry) => entry.url).join();
  const editorUrls = () => urls(api.editorNow().order.tracks);
  const rows = () => [...$('queue').querySelectorAll('li.track')];
  const remove = (index) => {
    rows()[index].querySelector('.rowmenu').click();
    [...$('menu').querySelectorAll('button')].find((button) => button.textContent === 'Remove from this playlist').click();
  };
  const opened = (title) => api.onWorklet({ type: 'opened', describe: `title\t${title}\nformat\tProTracker MOD`,
    duration: 90, subsongs: 1, current: 0, canSeek: true, rate: 44100 });
  const a = [1, 2].map((n) => ({ url: `https://example.test/ownership/a${n}.mod`, name: `a${n}.mod` }));
  const b = [1, 2].map((n) => ({ url: `https://example.test/ownership/b${n}.mod`, name: `b${n}.mod` }));
  const c = [1, 2].map((n) => ({ url: `https://example.test/ownership/c${n}.mod`, name: `c${n}.mod` }));
  if (api.dirtyNow()) await api.saveEdits();
  for (const [id, tracks] of [['own-A', a], ['own-B', b], ['own-C', c]])
    await store.save({ id, name: id, tracks, index: 0 });
  await api.choosePlaylist('own-A');
  rows()[0].click();
  await settle();
  opened('Playing A');
  api.onWorklet({ type: 'position', seconds: 17 });
  const closes = window.__toWorklet.filter((message) => message.type === 'close').length;
  const opens = window.__toWorklet.filter((message) => message.type === 'open').length;
  check(opens > 0, 'the ownership checks observe real commands sent to the worklet');
  $('playlistchip').click();
  await settle();
  [...$('playlistlist').children].find((row) => row.querySelector('.pname')?.textContent === 'own-B').click();
  await settle();
  check(api.editorNow().id === 'own-B' && editorUrls() === urls(b), 'choosing B through the sheet shows B');
  check(api.queueNow().join() === urls(a) && api.sourceNow().id === 'own-A', 'the actual source stays A');
  check($('title').textContent === 'Playing A' && $('elapsed').textContent === '0:17', 'view selection preserves title and elapsed position');
  check(window.__toWorklet.filter((message) => message.type === 'close').length === closes
    && window.__toWorklet.filter((message) => message.type === 'open').length === opens, 'view selection neither closes nor opens a decoder');
  check(rows().length === 2 && rows().every((row) => !row.classList.contains('playing')
    && !row.classList.contains('loading') && !row.classList.contains('selected')), 'B has no active-source highlight');
  if ($('shuffle').classList.contains('on')) $('shuffle').click();
  for (let i = 0; i < 3 && $('repeat').title !== 'Repeat off'; i++) $('repeat').click();
  tap($('next'));
  await settle();
  opened('Playing A2');
  check(api.indexNow() === 1 && api.queueNow().join() === urls(a), 'Next still walks A while B is visible');
  remove(1);
  check(editorUrls() === b[0].url && api.queueNow().join() === urls(a), 'editing B leaves playing A untouched');
  $('tab-save').click();
  await settle();
  check(urls((await store.get('own-B')).tracks) === b[0].url && !api.dirtyNow(), 'Save persists B rather than the active source');
  check(urls((await store.get('own-A')).tracks) === urls(a), 'saving B cannot overwrite A');
  remove(0);
  $('tab-discard').click();
  await settle();
  check(editorUrls() === b[0].url && !api.dirtyNow(), 'Discard restores B from its own saved data');
  check(api.sourceNow().id === 'own-A' && $('title').textContent === 'Playing A2', 'Discard does not change the independently playing source');
  rows()[0].click();
  await settle();
  opened('Playing B');
  check(api.sourceNow().id === 'own-B' && api.queueNow().join() === b[0].url, 'only tapping B transfers playback ownership');
  check(rows()[0].classList.contains('playing'), 'the selected source playlist now shows its active row');

  const historyTracks = [1, 2].map((n) => ({ url: `https://modland.com/pub/modules/Protracker/Ownership/history${n}.mod`,
    name: `history${n}.mod` }));
  api.playFromBrowse(historyTracks, 0, 'history');
  await settle();
  opened('History source');
  const collection = api.queueNow().join();
  const beforeLeaving = window.__toWorklet.filter((message) => message.type === 'close').length;
  $('random-leave').click();
  await settle();
  check(api.editorShown() && editorUrls() === b[0].url, 'returning to the playlist reveals its selected draft');
  check(api.awayState()?.kind === 'history' && api.queueNow().join() === collection,
    'returning to the playlist retains the History playback context');
  check(window.__toWorklet.filter((message) => message.type === 'close').length === beforeLeaving,
    'returning to the playlist does not close the collection decoder');
  tap($('next'));
  await settle();
  check(api.indexNow() === 1 && api.queueNow().join() === collection, 'Next continues History after leaving its view');

  const originalGet = store.get;
  let releaseA;
  const held = new Promise((resolve) => { releaseA = resolve; });
  store.get = async (id) => { if (id === 'own-A') await held; return originalGet(id); };
  try {
    const old = api.choosePlaylist('own-A');
    await settle(10);
    await api.choosePlaylist('own-C');
    releaseA();
    await old;
    check(api.editorNow().id === 'own-C' && editorUrls() === urls(c), 'a late A read cannot replace the newer selected C');
    check(api.sourceNow().origin === 'history' && api.indexNow() === 1, 'late editor reads cannot change playback');
  } finally { releaseA(); store.get = originalGet; }

  store.get = async (id) => { if (id === 'own-A') throw new Error('Controlled playlist read failure'); return originalGet(id); };
  try {
    const result = await api.choosePlaylist('own-A');
    check(result === false && api.editorNow().id === 'own-C', 'a failed read retains the selected editor');
    check(!$('snackbar').hidden && $('snacktext').textContent.includes('Controlled playlist read failure'),
      'a failed read explains itself at the action');
  } finally { store.get = originalGet; }

  await api.choosePlaylist('own-B');
  remove(0);
  const originalSave = store.save;
  let releaseSave;
  let enteredSave;
  const savedEntered = new Promise((resolve) => { enteredSave = resolve; });
  const saveGate = new Promise((resolve) => { releaseSave = resolve; });
  store.save = async (playlist) => {
    if (playlist.id === 'own-B') { enteredSave(); await saveGate; }
    return originalSave(playlist);
  };
  try {
    const pending = api.saveEdits();
    await savedEntered;
    // Publication is exercised directly here; the sheet's real gesture path is checked above.
    await api.switchTo('own-C');
    remove(0);
    releaseSave();
    await pending;
    check(api.editorNow().id === 'own-C' && api.dirtyNow(), 'a late B save cannot clear newer unsaved C edits');
    check((await store.get('own-B')).tracks.length === 0 && urls((await store.get('own-C')).tracks) === urls(c),
      'the delayed write retains B identity and cannot write C contents');
    check(api.sourceNow().origin === 'history' && api.indexNow() === 1, 'asynchronous saves do not change the active source');
  } finally { releaseSave(); store.save = originalSave; }
  store.save = async () => { throw new Error('Controlled save failure'); };
  try {
    const pendingChoice = api.choosePlaylist('own-A');
    await settle();
    $('unsaved-save').click();
    await settle();
    check(!$('unsaved').hidden && api.editorNow().id === 'own-C' && api.dirtyNow(),
      'a failed Save leaves the unsaved-change decision open and preserves the draft');
    check($('snacktext').textContent.includes('Controlled save failure'), 'a failed Save reports the storage error');
    $('unsaved').querySelector('[data-close]').click();
    await pendingChoice;
  } finally { store.save = originalSave; }
  await api.saveEdits();
  const beforeCopy = api.queueNow().join();
  const copyTracks = editorUrls();
  const promptBeforeCopy = window.prompt;
  try {
    window.prompt = () => 'Copy selected C';
    $('saveas').click();
    await settle(120);
    check(api.editorNow().name === 'Copy selected C' && editorUrls() === copyTracks,
      'Save as copies the selected editor rather than the independently playing collection');
    check(api.queueNow().join() === beforeCopy && api.sourceNow().origin === 'history',
      'Save as selects the new document without replacing the playing source');
  } finally { window.prompt = promptBeforeCopy; }
  api.showPanel(null);
}

if (window.__api?.editorNow) {
  console.log('\neditor failures and incoming source ownership:');
  const api = window.__api;
  const store = api.storeNow;
  const settle = (ms = 80) => new Promise((resolve) => setTimeout(resolve, ms));
  const mine = [{ url: 'https://example.test/ownership/kept.mod', name: 'kept.mod' }];
  await store.save({ id: 'own-failure', name: 'Keep this playlist', tracks: mine, index: 0 });
  await api.choosePlaylist('own-failure');
  $('queue').querySelector('li.track').click();
  await settle();
  $('queue').querySelector('.rowmenu').click();
  [...$('menu').children].find((button) => button.textContent === 'Remove from this playlist').click();
  const originalGet = store.get;
  store.get = async (id) => {
    if (id === 'own-failure') throw new Error('Controlled discard failure');
    return originalGet(id);
  };
  let rejected = false;
  try { await api.discardEdits(); } catch { rejected = true; }
  finally { store.get = originalGet; }
  check(!rejected && api.dirtyNow() && api.editorNow().order.tracks.length === 0,
    'a failed Discard retains the unsaved editor without an unhandled rejection');
  check(!$('snackbar').hidden && $('snacktext').textContent.includes('Controlled discard failure'),
    'a failed Discard explains why the draft was retained');
  await api.discardEdits();
  $('queue').querySelector('li.track').click();
  await settle();
  api.onWorklet({ type: 'opened', describe: 'title\tKeep this playing', duration: 90,
    rate: 44100, subsongs: 1, current: 0, canSeek: true });
  const closed = window.__toWorklet.filter((message) => message.type === 'close').length;
  const sent = 'Protracker/Ownership/received.mod';
  const zlib = await import('node:zlib');
  window.location.hash = zlib.deflateSync(Buffer.from(sent)).toString('base64url');
  await settle(180);
  check(api.editorNow().id === 'phone' && api.editorNow().order.tracks.length === 1
    && api.editorNow().order.tracks[0].url.endsWith('/received.mod'),
    'a queue link selects the phone document before publishing its contents');
  check(api.sourceNow().id === 'phone' && api.queueNow()[0]?.endsWith('/received.mod'),
    'a queue link cannot associate its transport with the previously selected playlist');
  check(window.__toWorklet.filter((message) => message.type === 'close').length === closed + 1,
    'receiving a replacement queue closes the previous decoder and waits for Play');
  await settle(550);
  check((await store.get('own-failure')).tracks[0].url === mine[0].url,
    'automatic persistence of a received queue cannot overwrite the previous playlist');
  const persistedSettings = (await import(path.resolve('web/src/store.js'))).settings;
  check(await persistedSettings.get('active') === 'phone', 'receiving a full queue persists the selected phone document');
  window.location.hash = '';
  await settle();

  const latest = [1, 2].map((n) => ({ url: `https://example.test/ownership/load${n}.mod`, name: `load${n}.mod` }));
  api.setQueue(latest);
  const originalFetch = window.fetch;
  let releaseFetch;
  let fetchEntered = false;
  const delayedResponse = new Promise((resolve) => { releaseFetch = resolve; });
  window.fetch = (url, options) => {
    if (url === latest[0].url) { fetchEntered = true; return delayedResponse; }
    return originalFetch(url, options);
  };
  const beforeOpen = window.__toWorklet.filter((message) => message.type === 'open').length;
  try {
    $('queue').querySelectorAll('li.track')[0].click();
    await settle();
    check(fetchEntered, 'the older selection is waiting in the actual download path');
    $('queue').querySelectorAll('li.track')[1].click();
    await settle();
    releaseFetch({ ok: true, arrayBuffer: async () => new ArrayBuffer(64) });
    await settle();
    const commands = window.__toWorklet.filter((message) => message.type === 'open').slice(beforeOpen);
    check(commands.length === 1 && commands[0].name === 'load2.mod' && api.indexNow() === 1,
      'an obsolete download cannot open its decoder after a newer row was selected');
    check($('title').textContent === 'load2.mod', 'an obsolete download leaves the new title intact');
    const currentRequest = commands.at(-1)?.requestId;
    api.onWorklet({ type: 'opened', requestId: currentRequest, describe: 'title\tCurrent source',
      duration: 90, subsongs: 1, current: 0, canSeek: true, rate: 44100 });
    api.onWorklet({ type: 'position', requestId: currentRequest, seconds: 8 });
    api.onWorklet({ type: 'opened', requestId: currentRequest - 1, describe: 'title\tObsolete source',
      duration: 1, subsongs: 8, current: 2, rate: 44100 });
    api.onWorklet({ type: 'position', requestId: currentRequest - 1, seconds: 99 });
    api.onWorklet({ type: 'failed', requestId: currentRequest - 1, reason: 'Obsolete decoder failure' });
    check(Number.isInteger(currentRequest) && $('title').textContent === 'Current source'
      && $('elapsed').textContent === '0:08' && !$('error').textContent,
      'obsolete worklet replies cannot replace the current source metadata, clock or error');
  } finally {
    releaseFetch({ ok: true, arrayBuffer: async () => new ArrayBuffer(64) });
    window.fetch = originalFetch;
  }
}

if (window.__api?.editorNow) {
  console.log('\nplaylist document actions during pending writes:');
  const api = window.__api;
  const store = api.storeNow;
  const settle = () => new Promise((resolve) => setTimeout(resolve, 100));
  const tracks = [1, 2, 3].map((n) => ({ url: `https://example.test/document/${n}.mod`, name: `${n}.mod` }));
  await store.save({ id: 'own-document', name: 'Before rename', tracks, index: 0 });
  await api.choosePlaylist('own-document');
  const removeFirst = () => {
    $('queue').querySelector('.rowmenu').click();
    [...$('menu').children].find((button) => button.textContent === 'Remove from this playlist').click();
  };
  const documentMenu = async (action) => {
    $('playlistchip').click();
    await settle();
    [...$('playlistlist').children].find((row) => row.getAttribute('aria-current') === 'true').querySelector('.pmenu').click();
    [...$('menu').children].find((button) => button.textContent === action).click();
    await settle();
  };
  const originalSave = store.save;
  const originalPrompt = window.prompt;
  const originalConfirm = window.confirm;
  const holdSave = () => {
    let release, entered;
    const gate = new Promise((resolve) => { release = resolve; });
    const waiting = new Promise((resolve) => { entered = resolve; });
    store.save = async (playlist) => {
      if (playlist.id === 'own-document') { entered(); await gate; }
      return originalSave(playlist);
    };
    return { release, waiting };
  };
  let held;
  try {
    removeFirst();
    held = holdSave();
    const pending = api.saveEdits();
    await held.waiting;
    window.prompt = () => 'After rename';
    await documentMenu('Rename');
    held.release();
    await pending;
    await settle();
    const renamed = await store.get('own-document');
    check(renamed.name === 'After rename' && renamed.tracks.map((track) => track.url).join() === tracks.slice(1).map((track) => track.url).join(),
      'Rename and a pending Save retain both the new name and saved contents');
    store.save = originalSave;
    api.showPanel(null);
    removeFirst();
    held = holdSave();
    const deleting = api.saveEdits();
    await held.waiting;
    window.confirm = () => true;
    await documentMenu('Delete');
    held.release();
    await deleting;
    await settle();
    check((await store.get('own-document')) == null && api.editorNow().id === 'phone',
      'Delete cannot be undone by an earlier pending Save finishing afterwards');
  } finally {
    held?.release();
    store.save = originalSave;
    window.prompt = originalPrompt;
    window.confirm = originalConfirm;
  }
}

await (await import('./check-page-fixtures.mjs')).default({ window, check });

await (await import('./check-page-manual-queue.mjs')).default({ window, check });
await (await import('./check-page-queue-view.mjs')).default({ window, check });
await (await import('./check-page-queue-load.mjs')).default({ window, check });
await (await import('./check-page-source-navigation.mjs')).default({ window, check });
await (await import('./check-page-source-save.mjs')).default({ window, check });
await (await import('./check-page-source-routes.mjs')).default({ window, check });
await (await import('./check-page-random.mjs')).default({ window, check });
await (await import('./check-page-random-filters.mjs')).default({ window, check });
await (await import('./check-page-played-before.mjs')).default({ window, check });
await (await import('./check-page-saved-places.mjs')).default({ window, check });
await (await import('./check-page-learned-titles.mjs')).default({ window, check });
await (await import('./check-page-recent-searches.mjs')).default({ window, check });
await (await import('./check-page-history-search.mjs')).default({ window, check });
await (await import('./check-page-search-scopes.mjs')).default({ window, check });

await (await import('./check-page-list-reorder.mjs')).default({ window, check });

await (await import('./check-page-playlist-transfer.mjs')).default({ window, check });

await (await import('./check-page-browse-selection.mjs')).default({ window, check });

await (await import('./check-page-browse-filter.mjs')).default({ window, check });

await (await import('./check-page-dock.mjs')).default({ window, check });

await (await import('./check-page-browse-scroll.mjs')).default({ window, check });

await (await import('./check-page-subsong-strip.mjs')).default({ window, check });

await (await import('./check-page-playback-preferences.mjs')).default({ window, check });

await (await import('./check-page-live-language.mjs')).default({ window, check });
await (await import('./check-page-live-language-views.mjs')).default({ window, check });
await (await import('./check-page-music-cache.mjs')).default({ window, check });
await (await import('./check-page-offline-asma.mjs')).default({ window, check });
await (await import('./check-page-modland-recovery.mjs')).default({ window, check });
await (await import('./check-page-read-ahead.mjs')).default({ window, check });
await (await import('./check-page-folder-prefetch.mjs')).default({ window, check });
await (await import('./check-page-downloads.mjs')).default({ window, check });
await (await import('./check-page-stereo.mjs')).default({ window, check });
await (await import('./check-page-normalization.mjs')).default({ window, check });

await (await import('./check-page-playlist-search.mjs')).default({ window, check });

check(!window.__browserErrors.some((error) => error.type === 'unhandled exception'), 'page interactions leave no uncaught UI exceptions');
console.log(failures.length ? `\n❌ ${failures.length} failed` : '\n✅ page checks passed');
process.exit(failures.length ? 1 : 0);
