// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// The main thread: fetches bytes, drives the worklet, draws the queue. It never touches audio.

import { nextSubsong, randomNext, randomPrevious, barLength, barTotalText, BAR_LABEL_TEMPLATE, parseNotices, parseSources, privacyBlocks, fillFromSongDb, clock, clockTotal, lineScrolls, lineScrollPass, shareAudioMinutes, shareAudioName, SHARE_AUDIO_MINUTES, historyPageCount, historyPageRange } from './rules.js';
import { PHONE, playlists, settings, makePersistent, estimate, played, bookmarks, catalogue, musicCache, asmaArchive } from './store.js';
import * as archive from './catalogue.js';
import { RemoteMusic } from './remote-music.js';
import { cachedUsfDependencies, fetchUsfCompanions, hasUsfLibraries, isUsf, isUsfName, missingUsfLibrary, UsfLibraryTooLarge } from './usf-companions.js';
import { OfflineAsma } from './offline-asma.js';
import { AsmaView } from './asma-view.js';
import { MusicCacheView } from './music-cache-view.js';
import { selectionLinks, uniqueNames } from './selection-share.js';
import { PlaybackReadAhead, readAheadCandidates, READ_AHEAD_COUNT } from './playback-read-ahead.js';
import { FolderPrefetch, CacheAheadPreferences } from './folder-prefetch.js';
import { LibraryDownloads } from './library-downloads.js';
import { DownloadPickerView, downloadStepLabel } from './download-picker-view.js';
import { checkDownload, waitForDownload } from './dataset-download.js';
import { freedCacheBytes } from './cache-budget.js';
import { PlayOrder, PlaybackContext, PlaybackWorkspace } from './playback-context.js';
import { PlaybackSchedule, PlaybackPlan } from './playback-schedule.js';
import { applyPlaybackStep, removeManualRequest, removeSourceOccurrence, undoQueueRemoval } from './playback-steps.js';
import { QueueView } from './queue-view.js';
import { PlaylistSearchView, playlistMatches } from './playlist-search.js';
import { BrowseFilters, belowPlace, browseRowMatches, filterablePath } from './browse-filter.js';
import { RowReorder } from './row-reorder.js';
import { moveItems, moveEditorTrack } from './list-reorder.js';
import { hasSourceView, sameSourceView, sourceDestination, captureSourceRoute, restoreSourceRoute } from './source-navigation.js';
import { bindTrackGestures } from './row-gestures.js';
import { RandomHistory } from './random-history.js';
import { bindRandomDice } from './random-dice.js';
import { RandomFilterState, storedRandomScope, platformById } from './random-scope.js';
import * as randomCatalogue from './random-catalogue.js';
import { RandomFiltersView } from './random-filters-view.js';
import { ListeningSession } from './listening-session.js';
import { HistoryPresentationReads } from './history-presentation.js';
import { SavedPlaces, saveablePlace, savedPlaceId } from './saved-places.js';
import { SavedPlacesView } from './saved-places-view.js';
import * as savedCatalogue from './saved-places-catalogue.js';
import { learnedDisplay } from './learned-titles.js';
import { rowLines, needFileName, titleFrom, labelFor, listTotal } from './track-row-text.js';
import { TrackLengths } from './track-lengths.js';
import { morphTitle } from './title-morph.js';
import { RecentSearchHistory } from './recent-searches.js';
import { SearchSuggestions } from './search-suggestions.js';
import { HistoryBrowser } from './history-browser.js';
import { trimQuery } from './query-text.js';
import { playlistReference, networkPlaylistUrl, hydratePlaylistReference } from './playlist-file.js';
import { PlaylistTransfer } from './playlist-transfer.js';
import { TrackSelection } from './track-selection.js';
import { BrowseSelectionView } from './browse-selection-view.js';
import { BrowseScroll } from './browse-scroll.js';
import { BrowseScrollView } from './browse-scroll-view.js';
import { SubsongStripView } from './subsong-strip-view.js';
import { PlaybackPreferences } from './playback-preferences.js';
import { StereoMixPreferences, stereoMode, stereoWidth } from './stereo-mix.js';
import { NormalizationPreferences } from './normalization-preferences.js';
import { PlaybackNormalization } from './playback-normalization.js';
import { LoudnessProfiles } from './loudness-cache.js';
import { SystemMedia } from './system-media.js';
import { TrackArtwork } from './track-artwork.js';
import { LibrarySearch, SEARCH_SOURCE_LIMIT, savedSearchTracks, searchScope, searchScopeKey, searchesPlaylists } from './library-search.js';
import { SearchBrowser } from './search-browser.js';
import * as librarySearchStore from './library-search-store.js';
import { SearchScopesView, searchScopeLabel } from './search-scopes-view.js';
import { message as uiMessageText, pluralMessage as uiPluralText, t, tn, useLanguage, resolveLanguage, translateStatic, language, LANGUAGE_CHOICES } from './i18n.js';

import { uiMessage, joinUiText } from './ui-message.js';
import { setUiText, setUiAttribute, makeUiText } from './ui-text.js';

const $ = (id) => document.getElementById(id);
const status = (text) => { setUiText($('status'), text); };
let searchSuggestions = null;
let playlistSearch = null;
// Browse's Search, per level, for one visit to Browse (2026-11-09).
const browseFilters = new BrowseFilters();
let remoteMusic = null, musicCacheView = null, offlineAsma = null, asmaView = null;
let readAhead = null, folderPrefetch = null, browsedFolder = null;
let libraryDownloads = null, downloadPicker = null;
let downloadPickerReturn = null;

/**
 * The language, before anything is drawn over the markup (W6): the one chosen in Settings, or the
 * browser's -- the phone's rule. Read from `localStorage` because it is needed now, not after an
 * IndexedDB round trip; a private window that refuses it gets the browser's language.
 */
let languageChoice = 'system';
try { languageChoice = localStorage.getItem('protracktor.language') || 'system'; } catch { /* the browser's */ }
if (!LANGUAGE_CHOICES.includes(languageChoice)) languageChoice = 'system';
useLanguage(resolveLanguage(languageChoice, navigator.languages?.length ? navigator.languages : [navigator.language]));
translateStatic(document.body);

/**
 * Colours the part of a slider's track that is behind its handle.
 *
 * A range input has no portable way to say this in CSS alone, so the track is a gradient and this
 * moves its stop. Called wherever a value changes — including the places that set `.value`
 * directly, since assigning to it fires no event.
 */
function paint(el) {
  const min = Number(el.min || 0);
  const max = Number(el.max || 100);
  const span = max - min;
  el.style.setProperty('--fill', span > 0 ? `${((Number(el.value) - min) / span) * 100}%` : '0%');
}

let systemMedia = null;
const trackArtwork = new TrackArtwork(document);
let context = null;
const audioRunning = () => context?.state === 'running';
let node = null;
/**
 * The one node between the decoder and the speakers.
 *
 * A page has no volume of its own the way a phone does — Android has hardware keys and every app
 * rides the system level, and a browser tab has neither. So the level lives here, and it is the
 * only thing in this file that touches audio without going through the worklet.
 */
let gain = null;
let queue = [];
let index = -1;
/**
 * Play order and the two modes that change it, mirroring `player/PlayQueue.kt`.
 *
 * **The rules are the app's, not invented here**, because a control that behaves differently on the
 * two screens is worse than one that is missing. With shuffle on, *back* returns to the track that
 * was actually played before — there is no other sensible reading of "previous" in a random order.
 * With shuffle off, back means the row above, every time: the list is on screen and a button that
 * disagrees with it looks broken however defensible its bookkeeping.
 */
const playbackPreferences = new PlaybackPreferences(() => localStorage);
const restoredPlaybackPreferences = playbackPreferences.read();
const stereoMixPreferences = new StereoMixPreferences(() => localStorage);
const restoredStereoMix = stereoMixPreferences.read();
let stereoMix = restoredStereoMix.value;
const normalizationPreferences = new NormalizationPreferences(() => localStorage);
const restoredNormalization = normalizationPreferences.read();
const playbackNormalization = new PlaybackNormalization({ enabled: restoredNormalization.value,
  width: stereoWidth(stereoMix), cache: new LoudnessProfiles(settings), crypto: globalThis.crypto,
  send: (message) => node?.port.postMessage(message) });
const cacheAheadPreferences = new CacheAheadPreferences(() => localStorage);
const restoredCacheAhead = cacheAheadPreferences.read();
let shuffle = restoredPlaybackPreferences.value.shuffle;
let repeat = restoredPlaybackPreferences.value.repeat; // off -> all -> one
const REPEAT_GLYPH = 'M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z';
const REPEAT_ONE_GLYPH = 'M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z';
let history = [];                 // what was really played, for `previous` under shuffle
let order = [];                   // the permutation `next` walks when shuffle is on
let duration = 0;
// Whether the decoder can move to a position at all; `allowSeeking` adds the other half.
let tuneCanSeek = false;
let tuneCanStepSeek = false;

/**
 * The bar takes a drag only when there is somewhere to drag to: a decoder that can seek **and** a
 * length. A position is asked for as a fraction of the length, and with none the bar would put
 * the thumb at the far end while the time counted up beside it -- the phone's `SeekBar` (`bb385c7`).
 */
function allowSeeking() {
  $('seek').disabled = !(tuneCanSeek && bar().seconds > 0 && !subsongPending);
}

/** Where the decoder itself ends a tune whose length is unknown (`ends_at`), or 0. */
let endsAt = 0;

/**
 * How far the bar runs: the length, or where playback will stop when nothing knows it, marked
 * approximate -- the phone's `BarLength` (the owner's variant (a)).
 */
const bar = () => barLength({ duration, endsAt, fallback: fallbackSeconds });

/** The number at the bar's end: the length, or `~` and where playback will stop. */
function barTotal() {
  const b = bar();
  return barTotalText(b.seconds, b.approximate);
}

/**
 * Both times beside the bar get the room of `BAR_LABEL_TEMPLATE`, measured in their own font, so
 * the bar is the same length for every tune (A58). A minimum, not a width: a time past 99:59 still
 * shows whole. Measured again once the fonts are in, since a fallback font measures differently.
 */
function holdBarLabels() {
  const row = $('elapsed').parentElement;
  const probe = document.createElement('span');
  probe.textContent = BAR_LABEL_TEMPLATE;
  probe.style.cssText = 'position:absolute;visibility:hidden;white-space:nowrap';
  row.appendChild(probe);
  const width = Math.ceil(probe.getBoundingClientRect().width);
  probe.remove();
  if (!(width > 0)) return;
  for (const id of ['elapsed', 'remaining']) $(id).style.minWidth = `${width}px`;
}
let playing = false;
// Loading can display Pause=false while still intending to play; late resumes must not win Pause.
let playWanted = false, playIntent = 0, playResuming = false, systemStopped = false;
function wantPlayback(on) {
  playWanted = on; playResuming = false;
  return ++playIntent;
}
let seeking = false;
const listening = new ListeningSession(() => performance.now());
let audioPosition = 0;
let listeningTrack = null;
let openingHistoryTicket = 0;
let historyPresentation = new Map();
let learnedTitles = new Map();
let historyRefreshQueued = false;
let infoPresentation = null;
let descriptionGeneration = 0;
const historyReads = new HistoryPresentationReads({
  query: (ids, signal) => played.presentationAmong(ids, signal),
  currentRevision: () => played.revision,
  show: (rows) => {
    historyPresentation = rows;
    learnedTitles = new Map([...rows].flatMap(([id, row]) => row.name?.trim() ? [[id, row.name.trim()]] : []));
    repaintHistoryPresentation();
  },
  failed: (error) => status(uiMessageText('Could not read History: {reason}', { reason: error.message })),
});

function sampleListening(completed = false) {
  const running = playing && !seeking && !seekPending;
  const qualified = listening.sample(audioPosition, running, { completed: completed && running });
  if (qualified) played.qualify(qualified);
}

function beginListeningAgain() {
  const entry = listeningTrack ?? currentTrack();
  if (!entry) return;
  const ticket = played.generation;
  if (!listeningTrack) recordPlay(entry, dockFields, ticket);
  listeningTrack = entry;
  audioPosition = 0;
  listening.begin(entry.url, ticket, 0, true);
}

/** Clear retires the audible candidate before queuing the erase; playback itself continues. */
async function clearHistory() {
  listening.forget();
  listeningTrack = null;
  sourceBrowseRoute = null;
  await historyBrowser.clear(() => played.clear(),
    (error) => showProblem(uiMessageText('Could not clear History: {reason}', { reason: error.message })));
}

function requestHistoryPresentation() {
  if (historyRefreshQueued) return;
  historyRefreshQueued = true;
  queueMicrotask(() => {
    historyRefreshQueued = false;
    const ids = new Set(rememberedRandom?.history.playedPicks.map((entry) => entry.url) ?? []);
    for (const row of $('browselist').querySelectorAll('[data-url]')) ids.add(row.dataset.url);
    if (infoPresentation) ids.add(infoPresentation.url);
    repaintHistoryPresentation();
    historyReads.refresh(ids, played.revision);
  });
}

function playedBadge() {
  const badge = document.createElement('span');
  badge.className = 'played-before';
  badge.hidden = true;
  badge.setAttribute('role', 'img');
  setUiAttribute(badge, 'aria-label', uiMessageText('Played before'));
  setUiAttribute(badge, 'title', uiMessageText('Played before'));
  badge.textContent = '✓';
  return badge;
}

function browseLeading(url) {
  const leading = document.createElement('span'); leading.className = 'track-leading';
  leading.dataset.cacheUrl = url;
  const primary = document.createElement('span'); primary.className = 'leading-primary';
  const badge = playedBadge(); badge.dataset.playedUrl = url;
  paintPlayedBadge(badge);
  leading.append(primary, badge);
  return leading;
}

const displayTrack = (track) => learnedDisplay(track, learnedTitles, fileOf(track));
const mainDisplay = (track) => editorShown ? track : displayTrack(track);

// --- what a row says, by the app's rules (`track-row-text.js`) ---
const trackLengths = new TrackLengths((() => { try { return localStorage; } catch { return null; } })());
const lengthOf = (track) => track?.url ? trackLengths.of(track.url) : 0;
/** What a tune is called on screen: its title, or its file's name without the format (B86). */
function titleOf(track) {
  if (!track?.url || track.local) return track?.name ?? '';
  const file = fileOf(track);
  return track.name && track.name !== file ? track.name : titleFrom(formatTable, file);
}
/** The words of one tune's row; the author as learned by playing it, or whose folder it is in. */
function rowOf(track) {
  const path = whereOf(track), file = fileOf(track);
  return { id: track.url ?? track, title: titleOf(track), file, path, format: track.url && !track.url.startsWith('content://') ? labelFor(formatTable, file) : '',
    author: historyPresentation.get(track.url)?.author || authorOf(track, {}), place: path.split('/')[0].trim() };
}
/** The second line of each of [tracks], which are together one mixed list. */
const linesOf = (tracks) => { const lines = rowLines(tracks.map(rowOf)); return new Map(tracks.map((track, i) => [track, lines[i]])); };
// Titles read during this visit: History's are asked for only for the rows on screen.
const heardTitles = new Map();
const knownTitle = (track) => track ? learnedTitles.get(track.url) || heardTitles.get(track.url) || titleOf(track) : '';

/** The title just read out of a file that was only a name until now, and what stood in its place (B80). */
let justLearned = null;
function learnTitle(track, title) {
  const node = $('title'), before = knownTitle(track), known = track?.url && (learnedTitles.has(track.url) || heardTitles.has(track.url) || track.name !== fileOf(track));
  justLearned = track?.url && !known && before !== title ? { url: track.url, to: title, until: performance.now() + 3000 } : null;
  if (track?.url) heardTitles.set(track.url, title);
  node.textContent = title;
  if (justLearned) morphTitle(node, before, title, { view: window, reduced: reducedMotion?.matches });
}
/** Writes a row's title; the one just learned turns into it before one's eyes, any other is simply there. */
function writeTitle(node, track, title) {
  const before = node.textContent;
  if (before === title) return;
  node.textContent = title;
  if (before && justLearned?.url === track.url && justLearned.to === title && performance.now() < justLearned.until) {
    morphTitle(node, before, title, { view: window, reduced: reducedMotion?.matches });
  }
}
let shownLines = new Map(), queueLines = new Map();
/** A row's length, before its menu; empty where nobody has timed the tune (B77). */
function lengthNode(track) {
  const node = document.createElement('span'); node.className = 'length';
  node.repaint = (entry = track) => {
    const seconds = lengthOf(entry); node.hidden = !(seconds > 0);
    if (seconds > 0) { node.textContent = clock(seconds); setUiAttribute(node, 'aria-label', uiMessageText('Length {time}', { time: clock(seconds) })); }
  };
  node.repaint(); return node;
}
/** ` · 56 min (2 without length)`, or nothing where no row is timed: a zero would be wrong, not empty. */
function totalText(tracks) {
  const total = listTotal(tracks.map(lengthOf));
  if (!total.shown) return '';
  const long = total.underAMinute ? uiMessageText('{n} s', { n: total.seconds }) : total.hours
    ? uiMessageText('{h} h {m} min', { h: total.hours, m: total.minutes }) : uiMessageText('{n} min', { n: total.minutes });
  return joinUiText(' · ', long, total.untimed ? joinUiText(' ', uiMessageText('({n} without length)', { n: total.untimed })) : '');
}
/** When a tune in History was played, as short as the app says it: `21:14`, yesterday, `19 Dec`. */
function playedWhen(at, now = Date.now()) {
  if (!at) return '';
  const played = new Date(at), today = new Date(now), yesterday = new Date(now); yesterday.setDate(today.getDate() - 1);
  const locale = document.documentElement.lang || undefined;
  if (played.toDateString() === today.toDateString()) return played.toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
  if (played.toDateString() === yesterday.toDateString()) return t('Yesterday');
  return played.toLocaleDateString(locale, played.getFullYear() === today.getFullYear() ? { day: 'numeric', month: 'short' } : undefined);
}

function paintPlayedBadge(badge) {
  badge.hidden = played.revision.clearing || historyPresentation.get(badge.dataset.playedUrl)?.listened !== true;
}

/** The playlist's or Random's lines, worked out together, since rows that look alike say more. */
function refreshShownLines(tracks = visibleTracks()) {
  const shown = tracks.map((entry) => editorShown ? entry : displayTrack(entry)), lines = linesOf(shown);
  shownLines = new Map(tracks.map((entry, i) => [entry, lines.get(shown[i])]));
}

function repaintHistoryPresentation() {
  refreshShownLines();
  const clearing = played.revision.clearing;
  for (const badge of document.querySelectorAll('[data-played-url]')) {
    paintPlayedBadge(badge);
  }
  const note = $('np-played');
  note.hidden = clearing || !infoPresentation || historyPresentation.get(infoPresentation.url)?.listened !== true;
  if (!note.hidden) setUiText(note, uiMessageText('Listened to for at least 5 seconds or through to the end without seeking, or present in History before this feature was added. Clearing History removes this mark.'));
  for (const row of [...$('queue').children, ...$('browselist').children]) row.repaintTitle?.();
  if (queueView && !$('playback-panel').hidden) renderQueue();
  browseSelectionView?.render();
}
/**
 * Which playlist the queue on screen belongs to.
 *
 * **`PHONE` is not a document.** It is a view of the last thing the phone sent, replaced whole by
 * every handoff and never deleted — the same bargain the phone's own default playlist has, from the
 * other end. Everything else here was made in this browser and is the browser's to keep.
 */
const initialOrder = new PlayOrder({ shuffle, repeat });
let workspace = new PlaybackWorkspace({ editor: {
  id: PHONE, name: t('From the phone'), order: initialOrder, dirty: false, revision: 0,
}, context: new PlaybackContext({ order: initialOrder }) });
let editorShown = true;
let sourcePlaylistId = PHONE;
let sourcePlaylistName = t('From the phone');
let editorAsked = 0;
let playAsked = 0;
let selectionWrites = Promise.resolve();
const playlistWrites = new Map();
const writeVersions = new Map();
const deletedPlaylists = new Set();
let schedule = new PlaybackSchedule();
let scheduleIntent = 0;
let nextRandomSession = 0;
let drawing = false;
let undoAction = null;
let noticeId = 0;
let queueView = null;
let playlistReorder = null;
let browseSelectionView = null;
let browseScrollView = null;
let subsongStripView = null;
let playlistRows = [], nextPlaylistRow = 0, renderingPlaylist = false;
const retainedPlaylistTracks = new Map();
let savedPlaces = null;
let savedPlacesView = null;
let queueUnderlying = null;
let sourceNavigationAsked = 0;
let sourceBrowseRoute = null;
let browseFromSource = false;

const playbackPlan = () => new PlaybackPlan(workspace.context, schedule);
const currentTrack = () => schedule.current?.track ?? workspace.context.current;
const manualCurrent = () => schedule.current?.manual === true;
const fromHistory = () => schedule.current?.fromHistory ?? workspace.context.fromHistory;

function canNextFile() {
  const context = workspace.context;
  if (schedule.pending.length || context.source.kind === 'random') return true;
  return ['playlist', 'collection'].includes(context.source.kind)
    && context.finiteAvailable(true, (at) => !queue[at].local);
}

function canPreviousFile() {
  const context = workspace.context;
  if (manualCurrent() && context.currentAvailable && !context.current.local) return true;
  if (context.source.kind === 'random') return context.visibleIndices.some((at) => at < index && !queue[at].local);
  return ['playlist', 'collection'].includes(context.source.kind)
    && context.finiteAvailable(false, (at) => !queue[at].local);
}

function adoptPlan(plan) {
  workspace = workspace.activate(plan.context);
  schedule = plan.schedule;
  applyTransportOrder();
  const source = plan.context.source;
  random = source.kind === 'random' && rememberedRandom?.sessionId === source.session ? rememberedRandom : null;
  if (random) {
    const at = plan.context.order.currentIndex ?? -1;
    if (at >= 0 && random.history.cursor !== at) random.history.select(at);
  }
}

function activateContext(context, placement = 'replace', autoPlay = true) {
  return executeStep({ kind: 'context', step: { kind: 'play', context }, placement }, autoPlay);
}

function playableStep(step, forward, completed = false) {
  if (step.kind !== 'context') return step;
  let action = step.step;
  const bound = workspace.context.order.maxTraversalSteps;
  for (let tries = 0; action.kind === 'play' && action.context.current?.local && tries < bound; tries++)
    action = forward ? action.context.next() : action.context.previous();
  if (action.kind === 'play' && action.context.current?.local)
    action = { kind: completed ? 'stop' : 'unchanged' };
  return { ...step, step: action };
}

function executeStep(step, autoPlay = true) {
  const intent = ++scheduleIntent;
  const result = applyPlaybackStep(playbackPlan(), step, { autoPlay });
  return applyPlaybackResult(result, intent);
}

function applyPlaybackResult(result, intent = null) {
  adoptPlan(result.plan);
  const effect = result.effect;
  intent ??= effect.kind === 'none' ? scheduleIntent : ++scheduleIntent;
  let task;
  switch (effect.kind) {
    case 'select':
      drawing = false;
      remember();
      task = openActualTrack(effect.track, { autoPlay: effect.autoPlay });
      if (random) fillAhead(random).catch(() => {});
      break;
    case 'random-next': case 'random-previous': {
      const forward = effect.kind === 'random-next';
      const context = workspace.context;
      const candidates = context.visibleIndices.filter((at) => !queue[at].local && (forward ? at > index : at < index));
      const at = forward ? candidates[0] : candidates.at(-1);
      if (at != null) task = activateContext(context.jump(at), effect.placement, effect.autoPlay);
      else if (forward) task = rollRandom({ intent, placement: effect.placement, autoPlay: effect.autoPlay });
      break;
    }
    case 'replay':
      wantPlayback(true); systemStopped = false;
      finished = false;
      endedByClock = false;
      beginListeningAgain();
      node?.port.postMessage({ type: 'rewind' });
      setPlaying(true);
      break;
    case 'stop':
      wantPlayback(false);
      node?.port.postMessage({ type: 'pause' });
      finished = true;
      setPlaying(false);
      break;
    case 'clear-current':
      stopForLeaving();
      rowState = null;
      renderNothingPlaying();
      setUiText($('title'), uiMessageText('Nothing playing'));
      $('sub').textContent = '—';
      setPlaying(false);
      break;
    case 'none': break;
    default: throw new TypeError(effect.kind);
  }
  render();
  return task;
}

function enqueueTrack(entry, historyOrigin = false) {
  if (!entry || entry.local) return false;
  schedule = schedule.enqueue(entry, historyOrigin);
  render();
  setPlaying(playing);
  showNote(uiMessageText('Added to queue: {name}', { name: entry.name }));
  prefetchUpcoming();
  return true;
}

function playManualRequest(id) {
  if (schedule.current?.request?.id === id && !schedule.consumed) {
    ++scheduleIntent;
    openActualTrack(schedule.current.track);
    return;
  }
  const step = schedule.playRequest(id, workspace.context);
  if (step) executeStep(step);
}

function playSourceOccurrence(id, generation) {
  const context = workspace.context;
  if (generation !== schedule.generation || context.omitted.includes(id)) return;
  const at = context.entryIds.indexOf(id);
  if (at >= 0 && !context.order.tracks[at].local) activateContext(context.jump(at), 'append');
}

function removeQueueOccurrence(row, generation) {
  const options = { autoPlay: playing || !!loading || drawing };
  const result = row.kind === 'manual' ? removeManualRequest(playbackPlan(), row.request.id, options)
    : removeSourceOccurrence(playbackPlan(), row.id, generation, options);
  if (!result.undo) return;
  applyPlaybackResult(result);
  prefetchUpcoming();
  showUndo(uiMessageText('Removed {name}', { name: row.track.name }), () => undoPlaybackQueue({ kind: 'remove', token: result.undo }));
}

function clearPlaybackQueue() {
  const token = playbackPlan().clear();
  if (!token) { showNote(uiMessageText('Queue is already clear.')); return; }
  ++scheduleIntent;
  const runtime = { random, away };
  readAhead?.clear();
  if (random) {
    invalidateRandomWork(random);
  }
  if (drawing) { drawing = false; setPlaying(false); }
  random = null;
  away = null;
  adoptPlan(token.after);
  render();
  setPlaying(playing);
  showUndo(uiMessageText('Queue cleared'), () => undoPlaybackQueue({ kind: 'clear', token, runtime }));
}

function undoPlaybackQueue(undo) {
  if (!undo) return false;
  let restored = undo.kind === 'clear' ? undo.token.undo(playbackPlan()) : undoQueueRemoval(playbackPlan(), undo.token);
  hideUndo();
  if (!restored) { showNote(uiMessageText('Playback changed; this action can no longer be undone.')); return true; }
  if (undo.kind === 'clear') {
    random = undo.runtime.random;
    away = undo.runtime.away;
    if (restored.context.belongsTo(workspace.editor.id)) {
      const order = workspace.editor.order.withRepeat(restored.context.order.repeat).withShuffle(restored.context.order.shuffle);
      restored = new PlaybackPlan(restored.context.withOrder(order), restored.schedule);
    }
  }
  adoptPlan(restored);
  render();
  setPlaying(playing);
  if (random) fillAhead(random).catch(() => {}); else prefetchUpcoming();
  return true;
}

function rememberEditorSelection(id) {
  selectionWrites = selectionWrites.catch(() => {}).then(() => settings.set('active', id));
  return selectionWrites;
}

function writePlaylist(id, write) {
  const pending = playlistWrites.get(id) ?? Promise.resolve();
  const operation = pending.catch(() => {}).then(write);
  playlistWrites.set(id, operation);
  return operation;
}

function captureTransport() { return workspace.context;
}

function editorTracks() { return workspace.editor.order.tracks; }
function visibleTracks() { return editorShown ? editorTracks() : randomView ? randomView.history.playedPicks : queue; }
function visibleFromHistory() { return !editorShown && !randomView && workspace.context.fromHistory; }
function editorOwnsPlayback() { return captureTransport().belongsTo(workspace.editor.id); }
function visibleIndex() {
  if (randomView && (!random || randomView !== random)) return -1;
  return !editorShown || editorOwnsPlayback() ? schedule.sourcePlaybackIndex(workspace.context) ?? -1 : -1;
}

function editorStash() {
  const draft = workspace.editor;
  return { queue: draft.order.tracks, index: draft.order.currentIndex ?? -1,
    history: draft.order.history, order: draft.order.indices, name: draft.name };
}

function refreshStashes() {
  const stash = editorStash();
  if (random) random.stash = stash;
  if (away) away.stash = stash;
  if (away?.dice) away.dice.session.stash = stash;
}

function applyTransportOrder() {
  const state = workspace.context.order;
  queue = [...state.tracks];
  index = state.currentIndex ?? -1;
  history = [...state.history];
  order = [...state.indices];
  shuffle = state.shuffle;
  repeat = state.repeat;
}

function changeEditorTracks(tracks, { dirty = true, positions } = {}) {
  const owns = editorOwnsPlayback();
  workspace = workspace.editTracks(tracks, { dirty, positions });
  if (owns) applyTransportOrder();
  if (owns && dirty && (playing || loading || $('seek').dataset.opened === '1')) prefetchUpcoming();
  refreshStashes();
  setDirty(dirty);
}

function retainPlaylistTracks(tracks) {
  for (const track of tracks) if (track.url && track.data?.byteLength > 0) retainedPlaylistTracks.set(track.url, track);
}

function freshPlaylistId() {
  return `p${Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('')}`;
}

function heldPlaylistTracks() {
  return [...retainedPlaylistTracks.values(), ...editorTracks(), ...workspace.context.order.tracks,
    ...schedule.pending.map((entry) => entry.track), ...(schedule.current ? [schedule.current.track] : [])];
}

function hydratePlaylistTracks(tracks) {
  const held = new Map(heldPlaylistTracks().filter((track) => track.data?.byteLength > 0).map((track) => [track.url, track]));
  return tracks.map((track) => {
    const source = track.data?.byteLength > 0 ? track : held.get(track.url);
    const hydrated = hydratePlaylistReference(track, source?.data);
    return source?.companions ? { ...hydrated, companions: source.companions } : hydrated;
  });
}

function playlistReorderOwner() {
  return `${workspace.editor.id}:${editorAsked}:${editorShown}:${!!randomView}:${selected.size}:${document.querySelector('main').hidden}`;
}

function canReorderPlaylist() {
  return editorShown && workspace.editor.id !== PHONE && !randomView && !selected.size && !playlistSearch?.filtering;
}

function movePlaylistRow(id, target) {
  if (!canReorderPlaylist()) return;
  const from = playlistRows.findIndex((row) => row.id === id), to = playlistRows.findIndex((row) => row.id === target);
  const next = moveEditorTrack(workspace, from, to);
  if (next === workspace) return;
  const owns = editorOwnsPlayback();
  playlistRows = moveItems(playlistRows, from, to);
  workspace = next;
  if (owns) applyTransportOrder();
  refreshStashes(); setDirty(true); render();
}

function playlistMoveMenu(row, anchor) {
  const at = playlistRows.indexOf(row);
  showMenu([
    [uiMessageText('Move earlier'), () => movePlaylistRow(row.id, playlistRows[at - 1].id), at > 0, ICON.up],
    [uiMessageText('Move later'), () => movePlaylistRow(row.id, playlistRows[at + 1].id), at + 1 < playlistRows.length, ICON.down],
  ], anchor);
}

function showEditor() {
  showSessionView(null);
  render();
  setPlaying(playing);
}

/** Only the protected phone view has a live app label; editable playlist names are literal. */
function playlistCaption(id, name) { return id === PHONE ? uiMessageText('From the phone') : name; }

function showPlaybackList() {
  showSessionView(random ? 'random' : away?.kind ?? null);
  editorShown = false;
  if (!random && !away) setUiText($('playlistname'), playlistCaption(sourcePlaylistId, sourcePlaylistName));
  setDirty(workspace.editor.dirty);
  render();
}

function playEditorAt(at) {
  if (!editorTracks()[at] || editorTracks()[at].local) return;
  random = null;
  away = null;
  sourcePlaylistId = workspace.editor.id;
  sourcePlaylistName = workspace.editor.name;
  const order = workspace.editor.order.withRepeat(repeat).withShuffle(shuffle).startAt(at);
  showSessionView(null);
  activateContext(new PlaybackContext({ source: { kind: 'playlist', id: sourcePlaylistId, name: sourcePlaylistName }, order }));
}

/** How many tunes are inside the open file, and which one is sounding. */
let subsongCount = 1;
let currentSubsong = 0;
// Only the latest requested tune owns the UI while commands wait for the audio thread.
let subsongPending = null;
/**
 * Whether the file's other tunes are part of the queue, mirroring the phone's setting.
 *
 * **One `.kss` holds 256 tunes and one `.sndh` holds three.** With this off, `next` means the next
 * file and the rest of this one is reachable only by tapping a chip; with it on, `next` walks the
 * file first and moves on when it runs out. Kept per browser, like the volume.
 */
let playAllSubsongs = restoredPlaybackPreferences.value.playAllSubsongs;

/**
 * How long to play a tune whose length nothing knows, in seconds (`docs/STATUS.md` C56).
 *
 * **The page had no such limit at all and the phone did**, which is why a SID played here for ever
 * and ended there: a SID carries no length, the engine reports none, `render` never runs short, and
 * so `ended` was never posted. The phone asks HVSC's database and stops when the position passes
 * what it says; this page has no such database, so this is the whole of its answer for now.
 *
 * Same range and same default as the phone -- three to ten minutes, three by default -- because
 * `docs/SPEC_RANDOM.md` settled that the two players behave alike, and a setting that differs by
 * platform is the kind of difference nobody remembers which way round it goes.
 */
const FALLBACK_MIN_SECONDS = 3 * 60;
const FALLBACK_MAX_SECONDS = 10 * 60;
let fallbackSeconds = FALLBACK_MIN_SECONDS;
/**
 * Whether the clock has already ended the tune now playing.
 *
 * **Not `finished`**, which means something else: "played to its end with nothing after it", the
 * state that turns the play button into "again". A tune the clock moves on from is not finished in
 * that sense at all -- something else is playing a moment later -- and borrowing the flag would
 * leave the transport claiming so for as long as the next open took. Cleared wherever a tune
 * starts, which is `opened` and `subsong`.
 *
 * Named for the clock rather than for the fallback, because it is not only about the fallback: a
 * length from HVSC ends a tune through the same door.
 */
let endedByClock = false;

/**
 * HVSC's lengths for the tune being opened, one per subsong, or empty.
 *
 * **A SID is the only format here whose length comes from outside the file**, and the database that
 * holds it is an optional download -- so this is empty far more often than not, and the fallback
 * length is what answers then.
 */
let openLengths = [];

/**
 * What songdb says about the tune being opened -- author, publisher, album, year -- or null (W5).
 * Read with the bytes, before they go to the worklet, and used to fill the gaps in what the tune
 * says about itself, never to overwrite it (`rules.fillFromSongDb`).
 */
let openMetadata = null;

/** Hashes the file only when there is a database to look it up in: no metadata, no hashing. */
async function songMetadataFor(bytes) {
  try {
    if (!(await archive.songMetadataMeta())?.tunes) return null;
    return await archive.songMetadataFor(new Uint8Array(bytes));
  } catch {
    return null;
  }
}

/** A tune's fields, completed from songdb where it said nothing. */
const withSongDb = (fields) => fillFromSongDb(fields, openMetadata, (f) => releaseYear(f) !== '');

/**
 * The stored lengths for a file, if it is one HVSC could know about.
 *
 * The name is the filter and the hash is the lookup. `.sid`, `.psid` and `.rsid` are the three
 * `formats.tsv` files to `sidplayfp`, and HVSC is a C64 collection: nothing else can be in it, so
 * nothing else is hashed.
 */
async function songLengthsFor(name, bytes) {
  const dot = String(name ?? '').toLowerCase().lastIndexOf('.');
  const extension = dot >= 0 ? name.toLowerCase().slice(dot + 1) : '';
  if (!['sid', 'psid', 'rsid'].includes(extension)) return [];
  try {
    return (await archive.songLengthsFor(new Uint8Array(bytes))) ?? [];
  } catch {
    // A lookup that fails is a length we do not have, which is the normal case anyway.
    return [];
  }
}
try {
  const stored = Number(localStorage.getItem('protracktor.fallback'));
  // NaN fails every comparison, so an absent or damaged value keeps the default without a test of
  // its own.
  if (stored >= FALLBACK_MIN_SECONDS && stored <= FALLBACK_MAX_SECONDS) fallbackSeconds = stored;
} catch { /* a private window */ }
/**
 * Whether the current track has played to its end with nothing after it.
 *
 * **Play then means "again", not "resume".** A transport whose button offers to play and does
 * nothing is worse than one that is disabled (`docs/STATUS.md` C24).
 */
let finished = false;
/**
 * The fetch of the track being loaded, so it can be called off.
 *
 * **Pressing play on something not cached starts a download**, and on a slow connection that is ten
 * seconds during which the button said "play" and a second press would have started the same
 * download again. A press while loading means "not now", and the only honest answer is to abort.
 */
let loading = null;
/**
 * Which row is doing what: `null`, `'loading'`, `'playing'` or `'failed'`.
 *
 * **Separate from `index`**, because they answer different questions. `index` is which track the
 * page is *on*; this is whether that track has actually started. Conflated, they light a row as
 * though it were playing while a fetch is still running.
 */
let rowState = null;
/** Set when the bytes go to the worklet, cleared when it answers. See the watchdog in `playAt`. */
let openWatchdog = null;

/**
 * Everything a queue entry needs, from a URL alone.
 *
 * The name matters and is not decoration: four backends choose a loader by the file's extension,
 * so a URL whose last segment is lost would arrive as a nameless blob and be declined by all of
 * them (`docs/PLAN_HANDOFF.md` §5a).
 */
/**
 * A row for a file that could not travel.
 *
 * It holds a place and a name and nothing else: no address, so nothing can try to fetch it, and
 * `local` so the transport steps over it rather than stopping on a row that can never play.
 */
function ghost(name) {
  return { url: null, name: name || t('a file on the phone'), local: true, meta: t('on the phone — not sent') };
}

function entryFor(url) {
  let name = url;
  try {
    const parsed = new URL(url, location.href);
    // **The fragment first, and that is not a nicety.** The Mod Archive addresses a file as
    // `downloads.php?moduleid=123#tune.mod`: the path is a script, the query is a number, and the
    // *fragment* is the only place the filename appears. Reading the path gives "downloads.php" for
    // every one of them -- which is not merely an ugly row, because four backends identify a format
    // by its extension and would be handed a name that has none.
    const fromHash = parsed.hash ? decodeURIComponent(parsed.hash.slice(1)) : '';
    name = fromHash || decodeURIComponent(parsed.pathname.split('/').pop()) || url;
  } catch { /* a malformed URL is still worth showing; it will fail loudly when played */ }
  return { url, name };
}

let starting = null;

/**
 * Brings the engine up, once.
 *
 * **`if (context) return` would be a race.** `context` is assigned before the awaits that follow,
 * so a second call while the first is still loading the wasm returns immediately with `node` still
 * null — and the next line posts to it. `TypeError: node is null`, from two `playAt` calls a
 * millisecond apart, which is exactly what a queue arriving from the phone produces. Holding the
 * promise makes the second caller wait for the first rather than overtake it.
 */
function start() {
  starting ??= begin();
  return starting;
}

async function begin() {
  // **A worklet needs a secure context**, and that is not a detail on this page: `localhost` counts,
  // `https://` counts, and a plain `http://192.168.x.x` does not. Without this the failure is
  // `audioWorklet` being undefined three lines down, which reads as a broken engine rather than as
  // the wrong address (`docs/PLAN_HANDOFF.md` §4).
  if (!isSecureContext) {
    setUiText($('error'), uiMessageText('audio needs https or localhost — this address cannot start a decoder'));
    status(uiMessageText('open this page on localhost, or through a tunnel with https'));
    throw new Error('insecure context');
  }
  // Created on a click, because a browser will not let audio start without one. The *first* tune
  // pushed to a fresh tab therefore cannot play by itself, and saying so beats looking broken
  // (`docs/PLAN_HANDOFF.md` §4).
  // **44,100, and not because it is traditional.** Six of the seven backends emulate a machine with
  // a fixed clock and produce 44.1 kHz whatever they are asked for. A browser's default context is
  // usually 48 kHz and there is no resampler between a worklet and the speakers, so those samples
  // would play 8.8% fast and about a semitone and a half sharp -- audible as a tune that sounds
  // quicker than it should. Android asks the backend and tells Oboe, which resamples; this is the
  // same answer by the only route a page has.
  // WebKit needs a playback session to keep Web Audio active when the screen locks.
  // Other browsers may not expose this API; session setup must not prevent playback.
  try {
    if ('audioSession' in navigator) navigator.audioSession.type = 'playback';
  } catch (error) {
    console.warn('audioSession.type=playback', error);
  }
  context = new AudioContext({ sampleRate: 44100 });
  context.addEventListener('statechange', publishToSystem);
  status(uiMessageText('loading the engine…'));
  // Born suspended: no click has reached this page yet -- a link opened from another app. Chrome
  // does not even run the worklet until the context does, so this is said now rather than when a
  // tune opens, which there it would not do -- the page would fetch and then sit silent.
  if (context.state === 'suspended') waitForTouch();

  const wasm = await fetch('../vendor/engine.wasm').then((r) => r.arrayBuffer());
  playbackNormalization.setEngine(wasm);
  await context.audioWorklet.addModule('./processor.js');
  node = new AudioWorkletNode(context, 'protracktor', {
    numberOfInputs: 0,
    outputChannelCount: [2],
    processorOptions: { wasmBinary: wasm, stereoWidth: stereoWidth(stereoMix), normalizationEnabled: playbackNormalization.enabled },
  });
  // Through the gain, not straight to the speakers. Created here rather than at load, because
  // there is no AudioContext to create it in until the first click.
  gain = context.createGain();
  gain.gain.value = amplitude();
  node.connect(gain);
  gain.connect(context.destination);
  node.port.onmessage = (event) => onWorklet(event.data);
}

/**
 * Whether the engine has said hello.
 *
 * **The one fact the page needed and did not have.** A track posted to a worklet whose engine is
 * still compiling is queued there and answered later; a track posted to one that never compiled is
 * queued for ever, and the screen sits on "opening…" with nothing to say. Knowing which of those is
 * happening is the difference between a bug report and a shrug.
 */
let engineReady = false;
// A fresh install must capture its guard after earlier local compatibility writes.
let indexReconsideration = Promise.resolve();

/** Which decoders this build carries. An index is only as good as the set that filtered it. */
let engineFingerprint = '';

/**
 * Resolves once the engine has said which decoders it has.
 *
 * **Downloading the index needs that answer**, and `start()` does not wait for it: it builds the
 * worklet and returns, and the hello arrives later. Filtering before it arrived would keep every
 * Spectrum row, because nothing would yet say ZXTune is missing. Bounded, because an engine that
 * never compiles would otherwise leave the download waiting in silence.
 */
const readyWaiters = [];
function whenEngineReady(ms = 30000) {
  if (engineReady) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(t('the engine did not start'))), ms);
    readyWaiters.push(() => { clearTimeout(timer); resolve(); });
  });
}

function onWorklet(message) {
  // A replaced decoder still owns its final measurement; route it before current-view filtering.
  if (message.type === 'loudness') { void playbackNormalization.measured(message); return; }
  if (message.type === 'closed') { playbackNormalization.closed(message.requestId); return; }
  // An old decoder may answer after another source was selected or loading was stopped.
  if (message.requestId != null && message.requestId !== playAsked) return;
  switch (message.type) {
    case 'decoded': return playbackNormalization.decoded(message);
    case 'normalization-context': void playbackNormalization.context(message); break;
    case 'ready':
      engineReady = true;
      // Recorded when an index is built and compared when one is read, exactly as the phone does.
      engineFingerprint = message.backends;
      status(uiMessageText('engine ready — {backends}', { backends: message.backends }));
      readyWaiters.splice(0).forEach((resolve) => resolve());
      indexReconsideration = indexReconsideration.then(reconsiderStoredIndexes);
      break;
    case 'opened': {
      playbackNormalization.opened(message.requestId);
      loading = null;
      rowState = 'playing';
      render();
      $('seek').dataset.opened = '1';
      clearTimeout(openWatchdog);
      // **The engine first, HVSC only when the engine has nothing.** A format that knows its own
      // length knows it better than a lookup on a hash could; a SID has none to know.
      duration = message.duration > 0
        ? message.duration
        : (openLengths[message.current ?? 0] ?? openLengths[0] ?? 0);
      finished = false;
      endedByClock = false;
      subsongCount = message.subsongs ?? 1;
      currentSubsong = message.current ?? 0;
      if (trackLengths.learn(currentTrack()?.url, duration)) render();
      const fields = withSongDb(describeFields(message.describe));
      endsAt = Number(fields.ends_at) || 0;
      allowSeeking();
      dockFields = fields;
      // **Recorded here and only here.** The playlist's plays, Browse's, Random's and History's
      // own replays all arrive at this one message -- History's to be left out by `recordPlay`
      // (A56) -- so there is one recording path rather than one per list -- and it is after the engine opened the file, so what
      // is recorded is a tune that played, under the name it gives itself.
      audioPosition = 0;
      recordPlay(currentTrack(), fields, openingHistoryTicket);
      if (openingHistoryTicket === played.generation && currentTrack()) {
        listeningTrack = currentTrack();
        listening.begin(listeningTrack.url, openingHistoryTicket, 0, false);
      } else { listening.forget(); listeningTrack = null; }
      if (random) random.failures = 0;
      if (fields.title) learnTitle(currentTrack(), fields.title);
      renderCurrentNowPlaying();
      // A backend that wants a rate this context cannot give would play sharp and say nothing.
      // Today they all want 44,100; if one ever does not, this says so instead of transposing it.
      if (message.preferredRate > 0 && message.preferredRate !== message.rate) {
        status(uiMessageText('⚠ this decoder wants {wanted} Hz and the page is running at {rate} Hz — it will play {ratio}× fast', {
          wanted: message.preferredRate, rate: message.rate, ratio: (message.rate / message.preferredRate).toFixed(3),
        }));
      } else {
        // **Overwritten, not left standing.** This line is the machine talking about the track in
        // front of it, so it has to be replaced when the track changes -- otherwise "Tune 2 of
        // 2" from a `.sndh` two files ago sits under a tune that has one (`docs/STATUS.md` C28).
        // A sentence about the wrong file is worse than no sentence.
        status(joinUiText(`${message.rate} Hz`, subsongCount > 1 ? joinUiText(" · ", uiPluralText(subsongCount, '{n} tune in this file', '{n} tunes in this file')) : ''));
      }
      $('sub').textContent = describeLine(fields);
      tuneCanSeek = !!message.canSeek;
      tuneCanStepSeek = !!message.canStepSeek;
      allowSeeking();
      $('error').textContent = '';
      // **Open, and silent until the page is touched.** A link opened from another app starts the
      // tune with no click on this page, and a browser keeps the audio suspended until there is one
      // -- so the button says play, which is the press that makes the sound, rather than pause,
      // which would have stopped a tune nobody could hear yet.
      prefetchUpcoming();
      if (context?.state === 'suspended') {
        setPlaying(false);
        waitForTouch();
        break;
      }
      setPlaying(playWanted && message.playing !== false);
      break;
    }
    case 'failed':
      seekLanded();
      wantPlayback(false);
      if (message.requestId == null) playbackNormalization.cancelPending();
      else playbackNormalization.closed(message.requestId);
      listening.forget();
      listeningTrack = null;
      loading = null;
      delete $('seek').dataset.opened;
      tuneCanSeek = false;
      finished = false;
      allowSeeking();
      clearTimeout(openWatchdog);
      // A fresh Random pick that will not open is walked past, as on the phone.
      if (random && !manualCurrent() && index === queue.length - 1 && skipFailedPick(message.reason)) break;
      rowState = 'failed';
      render();
      // Errors stay above the transport. The status line moved into Now Playing because it is the
      // machine talking to itself; a decoder refusing a file is the machine talking to the listener.
      setUiText($('error'), explainFailure(message.reason, currentTrack()));
      $('sub').textContent = '—';
      // **And Now Playing stops describing the last file that worked.** A refusal that leaves
      // the panel showing another track's fields reads as the wrong tune playing.
      renderNothingPlaying();
      setPlaying(false);
      break;
    case 'seeked':
      if (!seekPending) break;
      if (tuneCanStepSeek && message.seekId !== latestSeekId) break;
      if (seekNext !== null) {
        // A newer place was asked for while this one ran: go there now, spinner and all.
        node?.port.postMessage({ type: 'seek', seconds: seekNext });
        seekNext = null;
        break;
      }
      seekLanded();
      audioPosition = message.seconds;
      listening.baseline(audioPosition, playing);
      $('elapsed').textContent = clock(message.seconds);
      publishToSystem();
      break;
    case 'position':
      // Not while a seek is under way: a position sent before it landed would pull the bar back.
      if (!seeking && !seekPending && !subsongPending) {
        audioPosition = message.seconds;
        sampleListening();
        const range = bar().seconds;
        $('seek').value = range > 0 ? Math.round((message.seconds / range) * 1000) : 0;
        paint($('seek'));
        $('elapsed').textContent = clock(message.seconds);
        $('remaining').textContent = barTotal();
        publishToSystem();
      }
      // **A tune ends when its length says so, whoever supplied the length.**
      //
      // Not `duration <= 0`, which would assume that a format knowing its own length says so by
      // running out of audio. That is true of a tracker module and **false of the one format this
      // was written for**: a SID never runs out, it loops. Gated on an unknown duration, this
      // would stop firing for exactly the tunes it exists to stop, the moment HVSC's lengths gave
      // them a duration.
      //
      // The engine's own length still wins over the fallback; what changed is that a known length
      // is now a reason to stop rather than a reason not to look.
      const limit = duration > 0 ? duration : fallbackSeconds;
      if (!seeking && !seekPending && !subsongPending && limit > 0 && !endedByClock && message.seconds >= limit) {
        endedByClock = true;
        trackEnded(duration > 0);
      }
      break;
    // A subsong is a different tune: its own length, often its own title.
    case 'subsong': {
      const pending = subsongPending;
      if (message.selectionId != null && message.selectionId !== pending?.intent) break;
      if (pending && (message.requestedIndex ?? message.index) !== pending.index) break;
      subsongPending = null;
      if (message.selected === false) {
        if (pending?.intent === playIntent) wantPlayback(pending.previousWanted);
        allowSeeking();
        setPlaying(playWanted && message.playing !== false);
        setUiText($('error'), uiMessageText('could not select this tune'));
        break;
      }
      if (Number.isFinite(message.previousSeconds) && !seeking && !seekPending) {
        audioPosition = message.previousSeconds;
        sampleListening();
      }
      audioPosition = 0;
      listening.baseline(0, playing);
      finished = false;
      endedByClock = false;
      currentSubsong = message.index;
      seekLanded();
      $('seek').value = 0; paint($('seek'));
      $('elapsed').textContent = clock(0);
      // HVSC times every subsong separately, so switching tune switches length too.
      duration = message.duration > 0 ? message.duration : (openLengths[message.index] ?? 0);
      {
        const described = describeFields(message.describe);
        endsAt = Number(described.ends_at) || 0;
      }
      allowSeeking();
      const fields = withSongDb(describeFields(message.describe));
      dockFields = fields;
      $('title').textContent = fields.title || knownTitle(currentTrack()) || 'Protracktor';
      $('sub').textContent = describeLine(fields);
      renderCurrentNowPlaying();
      $('remaining').textContent = barTotal();
      $('error').textContent = '';
      setPlaying(playWanted && message.playing !== false);
      break;
    }
    case 'described': {
      const resolve = describePending.get(message.id);
      if (resolve) { describePending.delete(message.id); resolve(message); }
      break;
    }
    case 'ended':
      if (subsongPending) break;
      if (Number.isFinite(message.seconds) && !seeking && !seekPending) audioPosition = message.seconds;
      trackEnded(true);
      break;
  }
}

/**
 * What happens when a tune runs out.
 *
 * **Its own function because there are two ways to run out**, and they must behave identically: the
 * engine returning no audio, and the fallback limit for a tune whose length nothing knows
 * (`docs/STATUS.md` C56). Inlined in the `ended` case, the second one would have been a copy of
 * this, and a copy is where repeat, shuffle, subsongs and Random start to disagree with each other.
 * The phone calls one `handleTrackEnded` for the same reason.
 */
function trackEnded(confirmedEnd = false) {
  if (drawing || loading || subsongPending || $('seek').dataset.opened !== '1') return;
  // An EOF queued before Pause must not consume another request. A later Play rewinds it.
  if (!playWanted || !playing) { finished = true; return; }
  sampleListening(confirmedEnd);
  const inside = nextSubsong({ playAll: playAllSubsongs, subsong: currentSubsong,
    count: subsongCount, repeatOne: repeat === 'one' });
  if (inside != null) { goToSubsong(inside); return; }
  executeStep(playableStep(schedule.next(workspace.context, true), true, true));
}

/**
 * Asks every stored index again what it can offer, now that the engine has said what it is.
 *
 * **What a format learnt since the download costs: one local pass** (`docs/ROADMAP_FORMATS.md`
 * step 0). An index holds every row its archive lists, so this is a question already answered by
 * rows that are here — where it used to mean fetching Modland's 5.76 MB again on every device.
 *
 * Only when the stamp actually moved, and only for indexes written since step 0: an older one is
 * missing rows no local pass can supply, and Browse offers it the one download that ends that.
 *
 * Quiet, and deliberately: nothing the listener did caused this and nothing they can see changes
 * unless a format really did arrive. Failures are swallowed for the same reason — a browser with
 * no index has nothing to reconsider, and saying so would be noise.
 */
async function reconsiderStoredIndexes() {
  try {
    const table = await formatsReady();
    const current = archive.indexFingerprint(engineFingerprint, table);
    const isPlayable = archive.playable(table, absentHere());
    for (const source of archive.sources()) {
      const held = await archive.meta(source);
      if (!held?.complete || held.fingerprint === current) continue;
      await archive.refreshPlayable(source, isPlayable, { fingerprint: current });
    }
    if (!$('browse').hidden) await renderBrowse();
  } catch { /* no index, or no engine yet; either way there is nothing to reconsider */ }
}

/**
 * The engine's `describe` block, which is tab-separated key/value lines.
 *
 * The dock's card wants one line of it; Now Playing wants all of it. Parsed once, used twice.
 */
function describeFields(describe) {
  // **The message is the last field and the only one with lines in it** -- the engine writes it
  // last for that reason, and a module's message is its greetings, laid out for a tracker's screen.
  // Split with everything else, all but its first line became keys of their own and were lost.
  // At the start of a line only, and the first such line: the word inside another value -- a
  // comment reading "message<TAB>…" -- is not the field, and must not hide the real one after it.
  // The phone's `DescribeBlock` reads the block by the same rule.
  const at = describe.startsWith('message\t') ? 0
    : describe.indexOf('\nmessage\t') < 0 ? -1 : describe.indexOf('\nmessage\t') + 1;
  const head = at >= 0 ? describe.slice(0, at) : describe;
  const fields = Object.fromEntries(
    head.split('\n').filter(Boolean).map((line) => {
      const tab = line.indexOf('\t');
      return tab < 0 ? [line, ''] : [line.slice(0, tab), line.slice(tab + 1)];
    })
  );
  if (head !== describe) fields.message = describe.slice(at + 'message\t'.length).replace(/\s+$/, '');
  return fields;
}

/**
 * Who wrote it: what the file says, or failing that the folder it is filed under -- the phone's
 * `TrackRef.displayAuthor`. A plain `.mod` has nowhere to record an author, and Modland files it
 * under one anyway: `Modland/Protracker/Jogeir Liljedahl`.
 */
function authorOf(entry, fields) {
  const said = fields.artist?.trim() || fields.composer?.trim();
  if (said) return said;
  const where = whereOf(entry);
  // Only a path names a folder; "The Mod Archive" or a bare host name is a source, not a person.
  if (!where.includes('/')) return '';
  return where.slice(where.lastIndexOf('/') + 1).split(' · ').pop().trim();
}

/**
 * The year a tune came out, from whichever field its format keeps it in -- the phone's
 * `ReleaseYear`, rule for rule: `year`, then `date`, then `copyright`; a year is 1970..2099, so a
 * catalogue number in a copyright line is not one; and two years joined by nothing but a dash are
 * a range, kept as one.
 */
/** The unit separator the engine joins names with, so a list stays one line of the block. */
const NAME_SEPARATOR = String.fromCharCode(0x1f);

/** A names value as its names, empty ones inside kept; none when every one is blank. */
function namesOf(value) {
  const names = (value ?? '').split(NAME_SEPARATOR);
  return names.some((name) => name.trim()) ? names : [];
}

/**
 * Instrument and sample names, **folded**, and only where there is something to read
 * (`docs/PLAN_INSTRUMENT_NAMES.md`): a MOD's 31 sample names are where its author wrote, and a SID
 * has none. One list where the two say the same. Numbered as a tracker numbers them; a fresh
 * `<details>` for every tune, so each starts closed.
 */
function renderNames(fields) {
  const box = $('np-names');
  box.replaceChildren();
  const instruments = namesOf(fields.instrument_names);
  const samples = namesOf(fields.sample_names);
  const lists = [];
  if (instruments.length) lists.push([uiMessageText('Instrument names'), instruments]);
  if (samples.length && samples.join(NAME_SEPARATOR) !== instruments.join(NAME_SEPARATOR)) {
    lists.push([uiMessageText('Sample names'), samples]);
  }
  for (const [label, names] of lists) {
    const details = document.createElement('details');
    const summary = document.createElement('summary');
    summary.innerHTML = iconSvg(ICON.expand);
    summary.append(makeUiText(document, joinUiText(label, ` (${names.length})`)));
    const digits = Math.max(2, String(names.length).length);
    const pre = document.createElement('pre');
    pre.textContent = names.map((name, i) => `${String(i + 1).padStart(digits, '0')} ${name}`).join('\n');
    details.append(summary, pre);
    box.append(details);
  }
}

function releaseYear(fields) {
  for (const key of ['year', 'date', 'copyright']) {
    const value = fields[key]?.trim() ?? '';
    if (!value || value === '0') continue;
    const years = [...value.matchAll(/(?<!\d)(19[7-9]\d|20\d\d)(?!\d)/g)];
    if (!years.length) continue;
    const [first, second] = years;
    if (second) {
      const between = value.slice(first.index + 4, second.index).trim();
      if (['-', '–', '—'].includes(between)) return `${first[0]}\u2013${second[0]}`;
    }
    return first[0];
  }
  return '';
}

/**
 * Where a row came from and what its file is called. A row the phone sent, or one pasted, carries
 * neither -- only an address and, from the phone, the tune's title -- so both are read off the
 * address, the way the playlist row's second line already is.
 */
function whereOf(entry) { return entry?.meta ?? (entry?.url ? sourceOf(entry.url) : ''); }
/** Decoder names retain extensions even when a handoff supplies a different display title. */
function fileOf(entry) { return entry?.file || (entry?.url ? entryFor(entry.url).name : entry?.name) || ''; }

/**
 * The archive folder a tune came from, as a Browse path, or null: the phone's "Show neighbours",
 * which is "more from this author". Read from where the row says it lives --
 * `Modland/Protracker/4-Mat`, `ASMA/Composers/Aki` -- which a pasted Modland address gives as well,
 * since `sourceOf` builds the same line from the URL. A file from the phone has no folder here.
 */
function authorFolderOf(entry) {
  if (!entry || entry.local) return null;
  const [label, format, ...author] = (whereOf(entry) || '').split('/');
  const source = archive.sources().find((s) => archive.sourceName(s) === label);
  const who = author.join('/');
  return source && format && who ? [source, format, who] : null;
}

/** Opens Browse on that folder: what else this author left in the archive. */
/**
 * Where a jump put Browse, while Browse is still there (W9). **A jump is a place you were put, not
 * one you walked to**: More from this author lands three levels deep without passing through them,
 * so the first Back leaves Browse for where you were, rather than climbing a hierarchy you never
 * climbed into -- the phone's `arrivedByJump`. Any other Back, or walking elsewhere, ends it.
 */
let jumpedTo = null;
const arrivedByJump = () => !!jumpedTo && jumpedTo.join('\u0000') === browsePath.join('\u0000');

async function showAuthorFolder(entry) {
  browseFromSource = false; sourceBrowseRoute = null;
  const folder = authorFolderOf(entry);
  if (!folder) return;
  $('browsesearch').value = '';
  browsePath = folder;
  jumpedTo = folder.slice();
  showPanel('browse');
  await renderBrowse();
  revealRow(markPlayingIn($('browselist'), entry.url));
}

/** The machine the file is for, from its name, or '' -- the phone's `Platforms.forFileName`. */
function machineOf(entry) {
  return archive.platformOf(formatTable, fileOf(entry)) ?? '';
}

/**
 * The dock's second line, the phone's: **author · machine · year**. With no author the machine
 * stands in for it rather than joining it, and with no machine either the format does -- "MOD ·
 * Amiga" would say one thing twice.
 */
function describeLine(fields, entry = currentTrack()) {
  const author = authorOf(entry, fields);
  const machine = machineOf(entry);
  return [author || machine || fields.format, author ? machine : '', releaseYear(fields)]
    .filter(Boolean).join(' · ') || '—';
}

/**
 * Now Playing: the phone's rows, in the phone's order (`ui/NowPlaying.kt`). The year first, being
 * the one fact about the tune rather than about the file; the machine's own vocabulary last.
 */
const FIELD_ORDER = [
  ['format', uiMessageText('Format')], ['tracker', uiMessageText('Tracker')], ['artist', uiMessageText('Artist')], ['album', uiMessageText('Album')],
  ['publisher', uiMessageText('Publisher')], ['composer', uiMessageText('Composer')], ['hardware', uiMessageText('Hardware')],
  ['channels', uiMessageText('Channels')], ['patterns', uiMessageText('Patterns')], ['instruments', uiMessageText('Instruments')],
  ['samples', uiMessageText('Samples')], ['subsongs', uiMessageText('Subsongs')],
];

/**
 * `web/src/formats.tsv`: every name a catalogue index keeps, and which decoders open it.
 *
 * **The same list the phone indexes by** (`SupportedFormatsFileTest` holds the two together), read
 * once and kept. A hand-kept list drifts: one here lacked `ym` and `vtx`, listed `psm`, which
 * libopenmpt plays, and put the cost at 3,639 files where the measurement says 26,537.
 */
let formatTable = null;
let formatTableLoading = null;

function formatsReady() {
  formatTableLoading ??= fetch('./formats.tsv')
    .then((response) => {
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return response.text();
    })
    .then((text) => { formatTable = archive.parseFormats(text); publishToSystem(); repaintHistoryPresentation(); return formatTable; })
    // Forgotten on failure, so the next caller asks again instead of inheriting a rejection for ever.
    .catch((error) => { formatTableLoading = null; throw error; });
  return formatTableLoading;
}

/** What the engine in hand cannot open, from its own fingerprint. */
function absentHere() { return archive.absentDecoders(engineFingerprint); }

function explainFailure(reason, entry) {
  const missingLibrary = missingUsfLibrary(reason);
  if (missingLibrary) {
    return uiMessageText('Could not read the required USF library {file}.', { file: missingLibrary });
  }
  // A name the phone keeps and this engine cannot open: say so, rather than the decoder's own
  // "nothing claimed it", which is true and useless when the phone plays the file perfectly.
  if (formatTable && entry?.name && archive.onPhone(formatTable)(entry.name)
      && !archive.playable(formatTable, absentHere())(entry.name)) {
    return uiMessageText('{name}: this browser build has no decoder for this format — it plays on the phone', { name: entry.name });
  }
  // A file this build claims and a decoder still refused: say what Modland calls it (A51), the
  // phone's `open_failed_modland_lists`.
  const listedAs = archive.modlandFormatOf(entry?.url);
  if (!listedAs) return reason;
  const closed = /[.!?]$/.test(reason.trimEnd()) || !reason.trim() ? reason.trimEnd() : `${reason.trimEnd()}.`;
  return joinUiText(closed.trim() ? closed.trim() + ' ' : '', uiMessageText('Modland lists it as {format}.', { format: listedAs }));
}

/**
 * Now Playing, before anything has played.
 *
 * A panel that expands onto an empty list looks identical to one that did not open at all. A
 * screen with nothing to say has to say that.
 */
function renderNothingPlaying() {
  ++descriptionGeneration;
  infoPresentation = null;
  repaintHistoryPresentation();
  setUiText($('np-title'), currentTrack()?.name || uiMessageText('Nothing playing'));
  $('np-message').hidden = true;
  $('np-names').replaceChildren();
  const list = $('fields');
  list.replaceChildren();
  const dt = document.createElement('dt');
  dt.textContent = '—';
  const dd = document.createElement('dd');
  setUiText(dd, uiMessageText('nothing has played yet'));
  list.append(dt, dd);
  subsongStripView?.clear();
  $('subsongbar').hidden = true;
}

function renderCurrentNowPlaying() {
  ++descriptionGeneration;
  if ($('seek').dataset.opened === '1' && currentTrack()) renderNowPlaying(dockFields ?? {}, subsongCount, currentSubsong);
  else renderNothingPlaying();
}

function renderNowPlaying(fields, subsongs, current, entry = currentTrack(), { playedBefore = false } = {}) {
  infoPresentation = playedBefore ? entry : null;
  requestHistoryPresentation();
  setUiText($('np-title'), fields.title || titleOf(entry) || uiMessageText('Nothing playing'));
  $('np-sub').textContent = entry ? describeLine(fields, entry) : '';
  setUiText($('np-tune'), subsongs > 1 && current >= 0 ? uiMessageText('Tune {n} of {count}', { n: current + 1, count: subsongs }) : '');
  const list = $('fields');
  list.replaceChildren();
  const rows = [];
  // Where it came from and what the file is called, which the title stops showing once the tune's
  // own name has been read out of it.
  if (entry) rows.push([uiMessageText('File'), [whereOf(entry), fileOf(entry)].filter(Boolean).join('/')]);
  const year = releaseYear(fields);
  if (year) rows.push([uiMessageText('Year'), year]);
  // The author where the file is silent, as the phone fills it from its song database: the folder
  // Modland files the tune under. What the file says always wins.
  const known = { ...fields, artist: authorOf(entry, fields) };
  for (const [key, label] of FIELD_ORDER) {
    const value = known[key]?.trim();
    if (value && value !== '0') rows.push([label, value]);
  }
  for (const [label, value] of rows) {
    const dt = document.createElement('dt');
    setUiText(dt, label);
    const dd = document.createElement('dd');
    dd.textContent = value;
    list.append(dt, dd);
  }
  // Monospaced, as on the phone: these were written for a tracker's fixed-width screen, and the
  // alignment is part of what they say.
  $('np-message').hidden = !fields.message?.trim();
  $('np-message-text').textContent = fields.message ?? '';
  renderNames(fields);

  // **Subsongs are not decoration.** One `.kss` holds 256 tunes and one `.sndh` holds three; a
  // player that only ever plays the first is playing a fraction of the file (`docs/PLAN_FORMATS.md`).
  // The switch that decides what `next` means, shown only where it decides anything.
  $('subsongbar').hidden = subsongs <= 1 || current < 0;
  renderPlaybackModes();

  subsongStripView?.render({ key: entry?.url, count: subsongs, current });
}

/** One actual-source snapshot for optional browser controls; the editor never supplies it. */
function systemPlayback() {
  const entry = currentTrack(), opened = $('seek').dataset.opened === '1' && !loading;
  const active = !!entry && opened && !systemStopped && !!context && context.state !== 'closed';
  return {
    active, playing: playing && audioRunning(), positionRevision: playIntent,
    canPlay: !!entry || !!schedule.pending.length || workspace.context.source.kind === 'random',
    canPause: opened || !!loading || drawing || playResuming,
    canNext: !drawing && (canNextFile() || playAllSubsongs && hasNextSubsong()),
    canPrevious: canPreviousFile() || playAllSubsongs && hasPreviousSubsong(),
    canSeek: opened && tuneCanSeek && !subsongPending, seekLimit: bar().seconds,
    duration, position: pendingSeekTarget ?? (seeking ? Number($('seek').value) / 1000 * bar().seconds : audioPosition),
    metadata: active ? {
      title: dockFields?.title || entry.name || 'Protracktor',
      artist: describeLine(dockFields ?? {}, entry), album: whereOf(entry),
      artwork: trackArtwork.forTrack(fileOf(entry), dockFields?.title || entry.name, entry.url, formatTable),
    } : null,
  };
}

function publishToSystem() { systemMedia?.publish(); }

/** The tab's name, so a page among twenty says what it is playing. */
function nameTheTab(entry) {
  document.title = entry ? `${entry.name} — Protracktor` : 'Protracktor';
}

function playAt(next) {
  const context = workspace.context;
  if (!context.order.tracks[next] || context.order.tracks[next].local) return;
  return activateContext(new PlaybackContext({ source: context.source, order: context.order.startAt(next) }));
}

async function openActualTrack(entry, { autoPlay = true } = {}) {
  if (!entry) return;
  subsongPending = null;
  ++descriptionGeneration;
  sampleListening();
  listening.forget();
  listeningTrack = null;
  if (!autoPlay) {
    stopForLeaving();
    rowState = 'selected';
    duration = 0;
    endsAt = 0;
    subsongCount = 1;
    currentSubsong = 0;
    dockFields = {};
    renderNothingPlaying();
    $('title').textContent = knownTitle(entry);
    setUiText($('sub'), uiMessageText('press play'));
    $('seek').value = 0;
    $('elapsed').textContent = clock(0);
    $('remaining').textContent = barTotal();
    setPlaying(false);
    render();
    return;
  }
  // Take before startup can yield: Clear must not discard the selected load's buffer.
  const ready = !heldBytesOf(entry) ? readAhead?.take(entry.url) : null;
  const asked = ++playAsked;
  wantPlayback(true); systemStopped = false;
  loading?.abort();
  playbackNormalization.cancelPending();
  clearTimeout(openWatchdog);
  // Selecting playback transfers audio ownership immediately, before the new file is fetched.
  node?.port.postMessage({ type: 'close' });
  const abort = new AbortController();
  loading = abort;
  rowState = 'loading';
  openingHistoryTicket = played.generation;
  delete $('seek').dataset.opened;
  subsongCount = 1;
  currentSubsong = 0;
  subsongStripView?.clear(); $('subsongbar').hidden = true;
  tuneCanSeek = false;
  allowSeeking();
  setPlaying(false);
  try {
    await start();
  } catch (error) {
    // `start` has already said what went wrong; this stops the queue walking on regardless.
    if (asked !== playAsked) return;
    if (loading === abort) loading = null;
    wantPlayback(false);
    setPlaying(false);
    $('sub').textContent = '—';
    return;
  }
  if (asked !== playAsked) return;
  remember();
  render();
  followPlaying();
  // **The bar starts again with the tune**, not when the engine first reports a position. The phone
  // zeroes it the instant a track is chosen; left alone, the page's bar stays on the last tune's
  // 1:07 through the whole of the next download.
  duration = 0;
  endsAt = 0;
  openLengths = [];
  // C59: only opened/subsong may release the completion latch and establish the new clock.
  $('seek').value = 0;
  paint($('seek'));
  seekLanded();
  $('elapsed').textContent = clock(0);
  $('remaining').textContent = clockTotal(0);
  nameTheTab(entry);
  $('title').textContent = knownTitle(entry);
  setUiText($('sub'), uiMessageText('fetching…'));
  $('error').textContent = '';

  let bytes, companions = [];
  render();
  setPlaying(false);
  try {
    setUiText($('sub'), heldBytesOf(entry) ? uiMessageText('from the phone…') : uiMessageText('fetching…'));
    bytes = await bytesOf(entry, { signal: abort.signal, ready });
    companions = await decoderCompanions(entry, bytes, { signal: abort.signal }) ?? [];
  } catch (e) {
    if (asked !== playAsked || abort.signal.aborted) return;
    // **Only the load that is still current clears the flag.** Two quick track changes overlap:
    // the older fetch finishes after the newer one has started, and clearing unconditionally would
    // wipe the newer controller -- leaving a download nobody can call off and a button that lies
    // about what it will do.
    if (loading === abort) { loading = null; wantPlayback(false); setPlaying(false); }
    if (e.name === 'AbortError') { setUiText($('sub'), uiMessageText('stopped')); return; }
    if (random && !manualCurrent() && index === queue.length - 1 && skipFailedPick(e.message)) return;
    // A fetch that fails here is usually CORS or a network that blocks the archive, and those are
    // different problems from a file the decoders refuse. Say which.
    setUiText($('error'), e instanceof UsfLibraryTooLarge
      ? uiMessageText('The USF library {file} exceeds the remaining size limit.', { file: e.file })
      : uiMessageText('could not fetch it: {reason}', { reason: e.message }));
    $('sub').textContent = '—';
    return;
  }
  if (asked !== playAsked || abort.signal.aborted) return;
  // **The load is not over when the fetch is.** The bytes still have to reach the worklet and be
  // opened. In that gap the dock says "opening…" while the button would otherwise be back to a
  // play arrow, and pressing it would do something else entirely. The controller stays until the
  // worklet answers, so "stop" means the whole operation and the glyph agrees with it.
  //
  // Handed over, and the page now waits for the worklet to say `opened` or `failed`. It says which
  // it is waiting for, because "fetching…" left standing after the fetch finished is a lie.
  setUiText($('sub'), engineReady
    ? uiMessageText('{size} KB — opening…', { size: (bytes.byteLength / 1024).toFixed(0) })
    : uiMessageText('{size} KB — waiting for the engine…', { size: (bytes.byteLength / 1024).toFixed(0) }));

  // **Asked before the bytes are handed over, because handing them over detaches them** -- the
  // postMessage below transfers the buffer, and a moment later this page does not have it. The
  // phone hashes at the same point and for the same reason (`docs/STATUS.md` C56).
  //
  // Only for the three names HVSC could possibly know. Hashing every file would cost a pass over a
  // five-megabyte MP3 to learn that a C64 database has never heard of it.
  const decoderName = fileOf(entry);
  const lengths = await songLengthsFor(decoderName, bytes);
  const metadata = await songMetadataFor(bytes);
  if (asked !== playAsked || abort.signal.aborted) return;
  openLengths = lengths;
  openMetadata = metadata;

  playbackNormalization.register(asked, bytes, decoderName, { signal: abort.signal, companions });
  node.port.postMessage({ type: 'open', requestId: asked, bytes, name: decoderName, companions, fromFirst: playAllSubsongs },
    [bytes, ...companions.map(([, data]) => data)]);
  setPlaying(false);
  announceGesture();

  // **A worklet that never answers is the failure with no symptom.** It has happened twice on this
  // page -- once when a message was dropped before the engine had compiled, once when the engine
  // did not load at all -- and both times the screen simply sat there. Ten seconds is far past any
  // honest open; after that the page says so rather than waiting for ever.
  clearTimeout(openWatchdog);
  openWatchdog = setTimeout(function expire() {
    if (loading !== abort) return;
    // Waiting for a touch is not a worklet that never answered: Chrome runs none until then.
    if (context?.state === 'suspended') { openWatchdog = setTimeout(expire, 10_000); return; }
    // A timeout retires this request too: a late decode/preparation must not start it afterwards.
    stopForLeaving({ preserveReadAhead: true });
    rowState = 'failed';
    render();
    setPlaying(false);
    setUiText($('error'), engineReady
      ? uiMessageText('the decoder took the file and never answered — check the browser console')
      : uiMessageText('the engine never finished loading, so nothing can be opened — check the browser console'));
    $('sub').textContent = '—';
  }, 10_000);
}

/**
 * Says out loud that a browser will not start audio by itself.
 *
 * **This is the failure that looks like a broken feature.** A queue arrives from the phone, the page
 * fills in, the decoder opens the file — and nothing is heard, because an `AudioContext` created
 * without a click starts suspended and `process()` is never called. `docs/PLAN_HANDOFF.md` §4 listed
 * this as one of four things that would look like bugs, and then the page did not mention it.
 *
 * The resume is attempted anyway: if the tab has ever been clicked, it succeeds and there is
 * nothing to say.
 */
async function announceGesture() {
  if (!context) return;
  if (context.state === 'suspended') {
    try { await context.resume(); } catch { /* needs a gesture; the message below is the answer */ }
  }
  if (context.state === 'suspended') waitForTouch();
}

const PLAY_GLYPH = 'M8 5v14l11-7z';
const PAUSE_GLYPH = 'M6 5h4v14H6zM14 5h4v14h-4z';
const STOP_GLYPH = 'M6 6h12v12H6z';

/**
 * Keeps the playing row on screen.
 *
 * The phone has a button for this, and it has to be subtle. A page has room to simply do it: a
 * queue of fifty is a scrollbar, and a playing row three screens up is the same complaint in a
 * different medium.
 */
function followPlaying() {
  // Not while rows are being ticked: a list that moves under a working finger fights it.
  if (!playlistReorder?.active && !selected.size && visibleIndex() >= 0) {
    const row = $('queue').children[visibleIndex()];
    if (row && !row.hidden) revealRow(row);
  }
  // Browse too, when it is open on the tune: the phone keeps every list of tracks in step, and a
  // folder somebody is reading while the music moves on is the list that most needs it.
  if (!$('browse').hidden) {
    const row = markPlayingIn($('browselist'), currentTrack()?.url);
    if (!browseSelection.active) revealRow(row);
  }
}

/**
 * Puts a row on screen by the least scroll that shows it, and does nothing if it is already there.
 *
 * **The phone's `KeepRowInView`, which a browser has natively.** `block: 'nearest'` is exactly the
 * rule: never while the row is visible, one row's worth when it is not, off the top to the top
 * edge and off the bottom to the bottom edge. One function for every list, because a second copy
 * would have to get all four right again.
 *
 * The phone's worst defect cannot happen here: its dock was drawn over the list, so a row behind it
 * counted as visible. The page's dock is `main`'s sibling in the column, not a layer over it, so
 * nothing a list considers on screen can be covered.
 */
function revealRow(row) {
  if (row?.scrollIntoView) row.scrollIntoView({ block: 'nearest' });
}

/** The address of what is playing, or null. A tune only *selected* by the phone is not playing. */
function playingUrl() {
  return rowState && rowState !== 'selected' ? currentTrack()?.url ?? null : null;
}

/**
 * Marks the row of [url] in a list of tracks and answers it. **Marks only** — arriving at a list
 * never scrolls it, which on the phone was a decision rather than a default: every return to a list
 * would otherwise throw you back to the playing row and lose the place you were reading.
 */
/**
 * Browse's rows say where a tune is, and its file only where the row says too little without it (B83): two that
 * would look the same, or one the words typed found by its file's name.
 */
function nameFilesIn(list) {
  if (list !== $('browselist') || browsePath[0] === 'history') return;
  const rows = [...list.children].filter((row) => row._selectionRow);
  const said = rows.map((row) => rowOf(row._selectionRow.shown()));
  const named = needFileName(said, browsePath[0] === 'search' ? submittedSearchQuery : browseFilters.queryAt(browseFilterLevel()) ?? '');
  rows.forEach((row, i) => { row.line = named.has(said[i].id) ? `${said[i].file} · ${said[i].path}` : null; row.repaintTitle(); });
}

function markPlayingIn(list, url = playingUrl()) {
  let found = null;
  const fetching = rowState === 'loading';
  for (const row of list.children) {
    const playing = !!url && row.dataset.url === url;
    row.classList.toggle('playing', playing);
    // **And breathes while its tune is being fetched** (`docs/WISHLIST.md` B32), here as in the
    // playlist: these are the lists a tune is most often started from.
    row.classList.toggle('loading', playing && fetching);
    if (playing && !found) found = row;
  }
  return found;
}

function setPlaying(on) {
  if (on !== playing) {
    sampleListening();
    listening.baseline(audioPosition, on && !seeking && !seekPending);
  }
  playing = on;
  // Offered for anything playing that is not the playlist: a dice pick, a Browse result, a tune
  // sent by link. Deciding to keep it is what you do after hearing it.
  paintHeart();
  const tune = $('dock-tune');
  tune.hidden = !currentTrack() || $('seek').dataset.opened !== '1' || subsongCount <= 1;
  setUiText(tune, tune.hidden ? '' : uiMessageText('Tune {n} of {count}', { n: currentSubsong + 1, count: subsongCount }));
  // Three states, not two: a track being fetched is not "paused", and a button that would restart
  // the same download is the one press nobody wants twice.
  // Play, not stop, while the page waits for a touch: the press it wants is the one that plays.
  const stopping = (loading || drawing) && !firstTouch;
  $('playglyph').setAttribute('d', stopping ? STOP_GLYPH : on ? PAUSE_GLYPH : PLAY_GLYPH);
  setUiAttribute($('playpause'), 'title', stopping ? uiMessageText('Stop loading') : on ? uiMessageText('Pause') : uiMessageText('Play'));
  $('playpause').disabled = !currentTrack() && !schedule.pending.length && workspace.context.source.kind !== 'random';
  // Asked of the modes rather than of the position, exactly as `PlayerState.canGoNext` is: under
  // repeat-all the last track does have a next, and under shuffle the row above is not the previous.
  $('prev').disabled = !canPreviousFile() && !(playAllSubsongs && hasPreviousSubsong());
  // Available while the *file* has more in it too, not only the queue: with the switch on, that is
  // what the button will do.
  $('next').disabled = drawing || !canNextFile() && !(playAllSubsongs && hasNextSubsong());
  // Shut while the dice runs: shuffle reorders the playlist, and Random plays from neither.
  $('shuffle').disabled = (!queue.length && !currentTrack()) || !!random;
  $('repeat').disabled = !queue.length && !currentTrack();
  renderPlaybackModes();
  // The panel's actions are about the track it is describing, so they go dead with it.
  const entry = currentTrack();
  $('np-show').disabled = !entry;
  $('np-folder').disabled = !authorFolderOf(entry);
  $('np-add').disabled = !entry || !!entry.local;
  // Dead only when nothing behind it can be done or explained -- a tune that stayed on the phone.
  $('np-share').disabled = !entry || shareItems(entry).every(([, , enabled, , refusal]) => !enabled && !refusal?.());
  publishToSystem();
}

/**
 * The empty playlist's offer (W11), the phone's `EmptyPlaylist`: **nothing is said until it is known
 * what is held**, then Browse when a catalogue is here and the download when none is. Asked again
 * whenever the list or the panels change; a later ask supersedes an earlier one still reading.
 */
let emptyAsked = 0;
async function renderEmpty() {
  const asked = ++emptyAsked;
  const box = $('emptyplaylist');
  const showing = () => editorShown && !editorTracks().length;
  if (!showing()) { box.hidden = true; return; }
  let held = false;
  try {
    const [modland, asma] = await Promise.all([archive.meta('modland'), archive.meta('asma')]);
    held = !!(modland?.tracks || asma?.tracks);
  } catch { /* nothing readable is nothing held */ }
  if (asked !== emptyAsked || !showing()) { if (!showing()) box.hidden = true; return; }
  setUiText($('emptybody'), held
    ? uiMessageText('Browse the catalogues this browser holds, send tunes from your phone with the pairing code, or paste some links.')
    : uiMessageText('Nothing to browse yet. Download a catalogue and half a million tracks are yours to look through, offline — or send tunes from your phone with the pairing code.'));
  const action = $('emptyaction');
  action.innerHTML = iconSvg(held ? ICON.cloud : ICON.download);
  action.append(makeUiText(document, held ? uiMessageText('Browse') : uiMessageText('Get some music to browse')));
  action.onclick = async () => {
    if (!held) { await openDownloadPicker(action); return; }
    browsePath = [];
    showPanel('browse');
    await renderBrowse();
  };
  box.hidden = false;
}

function render() {
  const focusedRow = playlistRows.find(row => row.node?.querySelector('.text') === document.activeElement)?.id;
  requestHistoryPresentation();
  captureTransport();
  renderEmpty();
  const tracks = visibleTracks();
  const shownIndex = visibleIndex();
  const list = $('queue');
  refreshShownLines(tracks);
  // Browse's Add buttons say whether a tune is in this list, and this is where the list changed.
  for (const row of $('browselist').children) row.repaintAdd?.();
  // And its rows follow what is playing and what is being fetched, since the list on screen during
  // a digression is Browse's rather than this one.
  if (!$('browse').hidden) markPlayingIn($('browselist'));
  if (selected.size) selected = new Set([...selected].filter((entry) => tracks.includes(entry)
    && (!playlistSearch?.filtering || playlistMatches(entry, playlistSearch.query))));
  renderingPlaylist = true;
  if (playlistReorder?.active && (!canReorderPlaylist() || playlistRows.length !== tracks.length
    || playlistRows.some((row, i) => row.entry !== tracks[i]))) playlistReorder.cancel();
  playlistReorder?.validate();
  if (!playlistReorder?.active) {
    const byEntry = new Map(), byUrl = new Map(), used = new Set();
    for (const row of playlistRows) for (const [table, key] of [[byEntry, row.entry], [byUrl, row.entry.url]]) {
      if (!table.has(key)) table.set(key, { rows: [], at: 0 });
      table.get(key).rows.push(row);
    }
    const take = (bag) => {
      while (bag && bag.at < bag.rows.length) {
        const row = bag.rows[bag.at++];
        if (!used.has(row)) { used.add(row); return row; }
      }
      return null;
    };
    // Reserve exact objects first, so a metadata replacement cannot steal another duplicate's key.
    const rows = tracks.map((entry) => take(byEntry.get(entry)));
    tracks.forEach((entry, i) => {
      rows[i] ??= take(byUrl.get(entry.url)) ?? { id: ++nextPlaylistRow };
      rows[i].entry = entry;
    });
    for (const row of playlistRows) row.dispose?.();
    playlistRows = rows;
    list.replaceChildren(...tracks.map((entry, i) => {
    const descriptor = playlistRows[i];
    const li = document.createElement('li');
    descriptor.node = li; li.dataset.occurrence = descriptor.id;
    li.className = i === shownIndex && rowState ? `track ${rowState}` : 'track';
    // Grey rather than red: `.failed` means a decoder refused this, and nothing here broke -- the
    // bytes simply never left the phone. A different state, and one that does not answer a click.
    if (entry.local) li.classList.add('local');

    const n = document.createElement('span');
    n.className = 'n';
    n.innerHTML = `<span class="num"></span>${iconSvg(ICON.play)}`;
    n.firstElementChild.textContent = String(i + 1);
    // **While ticking, the box stands where the number was** -- the same slot, so the row does not
    // move when selection starts under the finger that started it (the phone's reason too).
    if (selected.size && !entry.local) {
      const tick = document.createElement('input');
      tick.type = 'checkbox';
      tick.className = 'tick';
      tick.checked = selected.has(entry);
      setUiAttribute(tick, 'aria-label', uiMessageText('Select {name}', { name: entry.name }));
      n.replaceChildren(tick);
    }
    if (randomView && !selected.size) {
      n.classList.add('track-leading');
      const primary = document.createElement('span');
      primary.className = 'leading-primary'; primary.innerHTML = `<span class="num">${i + 1}</span>${iconSvg(ICON.play)}`;
      const badge = playedBadge(); badge.dataset.playedUrl = entry.url;
      n.replaceChildren(primary, badge);
    }
    li.classList.toggle('ticked', selected.has(entry));

    const text = document.createElement('div');
    text.className = 'text';
    const title = document.createElement('div');
    title.className = 'title';
    title.textContent = titleOf(entry);
    const meta = document.createElement('div');
    meta.className = 'meta';
    text.append(title, meta);
    const length = lengthNode(entry);

    const menu = document.createElement('button');
    menu.className = 'rowmenu';
    setUiAttribute(menu, 'title', uiMessageText('More'));
    setUiAttribute(menu, 'aria-label', uiMessageText('More for {name}', { name: entry.name }));
    menu.innerHTML = '<svg viewBox="0 0 24 24"><path d="M12 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zm0 2a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 6a2 2 0 1 0 0 4 2 2 0 0 0 0-4z"/></svg>';
    // Stopped here, or opening the menu would also start the track underneath it.
    menu.onclick = (event) => { playlistSearch?.finishEditing(); event.stopPropagation(); openRowMenu(descriptor.entry, menu, playlistRows.indexOf(descriptor)); };

    const transient = !editorShown;
    li.repaintTitle = () => {
      const entry = descriptor.entry;
      const shown = transient ? displayTrack(entry) : entry, name = titleOf(shown);
      writeTitle(title, entry, name);
      const line = entry.local ? entry.meta ?? '' : shownLines.get(entry) ?? '';
      if (meta.textContent !== line) meta.textContent = line;
      length.repaint(entry);
      setUiAttribute(menu, 'aria-label', uiMessageText('More for {name}', { name }));
    };
    li.repaintTitle();

    li.append(n, text, length, menu);
    if (!entry.local) {
      text.tabIndex = 0;
      text.setAttribute('role', 'button');
      text.onkeydown = (event) => {
        if (event.key !== 'Enter' && event.key !== ' ') return;
        event.preventDefault(); event.stopPropagation(); li.click();
      };
      li.onclick = () => {
        const entry = descriptor.entry, i = playlistRows.indexOf(descriptor);
        if (swallowRowClick) { swallowRowClick = false; return; }
        if (!li.isConnected || descriptor.node !== li) return;
        if (selected.size) { toggleSelected(entry); return; }
        // **A tune chosen by hand deals the shuffle again, starting at it** (the owner, 2026-09-25):
        // next walks the order from where the current tune stands in it, so a tune in the middle of
        // an order dealt earlier played only what came after it -- the same tunes from any start,
        // and the ones before it never. And it is the first: back stops at it, since what played
        // before belonged to another order. The phone's `PlayQueue.startAt` does the same.
        if (editorShown) { playlistSearch?.finishEditing(); playEditorAt(i); }
        else if (randomView) playRememberedRandomAt(i, randomView, tracks);
        else playAt(i);
      };
      descriptor.disposeGesture = holdToSelect(li, () => descriptor.entry);
    }
    let disposeReorder;
    if (canReorderPlaylist() && tracks.length > 1) {
      const grip = document.createElement('button');
      grip.className = 'queue-grip'; grip.classList.add('playlist-grip'); grip.innerHTML = iconSvg(ICON.grip); grip.append(makeUiText(grip.ownerDocument, uiMessageText('Reorder')));
      setUiAttribute(grip, 'aria-label', uiMessageText('Reorder {name}', { name: entry.name }));
      grip.onclick = (event) => { event.stopPropagation(); playlistMoveMenu(descriptor, grip); };
      grip.onkeydown = (event) => {
        if (!['ArrowUp', 'ArrowDown'].includes(event.key)) return;
        event.preventDefault(); event.stopPropagation();
        const at = playlistRows.indexOf(descriptor), target = playlistRows[at + (event.key === 'ArrowUp' ? -1 : 1)];
        if (target) {
          const viewport = list.parentElement, scroll = viewport.scrollTop; movePlaylistRow(descriptor.id, target.id); viewport.scrollTop = scroll;
          playlistRows.find((row) => row.id === descriptor.id)?.node.querySelector('.playlist-grip')?.focus({ preventScroll: true });
        }
      };
      (li.querySelector('.swipe-surface') ?? li).append(grip);
      disposeReorder = playlistReorder.bind(grip, li, descriptor.id);
    }
    descriptor.dispose = () => { disposeReorder?.(); descriptor.disposeGesture?.(); };
    return li;
  }));
  } else for (const [i, row] of playlistRows.entries()) {
    row.node.querySelector('.n .num').textContent = String(i + 1);
    for (const state of ['playing', 'paused', 'selected', 'loading', 'failed']) row.node.classList.toggle(state, i === shownIndex && rowState === state);
    row.node.repaintTitle();
  }
  renderingPlaylist = false;
  playlistSearch?.apply(playlistRows);
  updateSelectBar();
  setUiText($('count'), tracks.length
    ? joinUiText(uiPluralText(tracks.length, '{n} track', '{n} tracks'), totalText(tracks))
    : uiMessageText('nothing yet'));
  if (randomView) setUiText($('count'), uiPluralText(tracks.length, '{n} played at random', '{n} played at random'));
  // What the session is, not always History's words: a tune sent here said "1 from your history".
  if (away && !editorShown && !randomView) {
    setUiText($('count'), {
      history: uiPluralText(queue.length, '{n} from your history', '{n} from your history'),
      browse: uiPluralText(queue.length, '{n} from Browse', '{n} from Browse'),
      link: uiPluralText(queue.length, '{n} sent to you', '{n} sent to you'),
    }[away.kind] ?? String(queue.length));
  }
  if (randomView) renderRandomHeading();
  paintQueueCount(); paintHeart();
  if (queueView) renderQueue();
  if (queueView) renderQueueSourceAction();
  if (randomFiltersView) requestRandomFilterRefresh();
  if (focusedRow != null && !document.querySelector('main').hidden)
    playlistRows.find(row => row.id === focusedRow)?.node.querySelector('.text[role="button"]')?.focus({ preventScroll: true });
}

/**
 * The bytes of a row, from wherever they are.
 *
 * A paired queue carries them; a link does not, so they are fetched. Either way this is what the
 * two actions that need bytes are built on, and it is why they are disabled for a row that stayed
 * on the phone: there is nothing to go and get.
 */
function heldBytesOf(entry) {
  if (entry.data?.byteLength > 0) return entry.data;
  return heldPlaylistTracks().find((track) => track.url === entry.url && track.data?.byteLength > 0)?.data ?? null;
}

async function bytesOf(entry, { signal, ready } = {}) {
  if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
  // Handoff bytes retain their tab lifetime and bypass every persistent-cache writer.
  const held = heldBytesOf(entry);
  if (held) return held.slice(0);
  if (!entry.url) return null;
  const prepared = ready ? await ready : null;
  if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
  if (prepared) return prepared.slice(0);
  const archived = await offlineAsma.bytes(entry.url, { signal });
  return archived ?? remoteMusic.bytes(entry.url, { signal });
}

function decoderCompanions(entry, bytes, opts) {
  const held = entry.companions ?? heldPlaylistTracks().find(track => track.url === entry.url && track.companions)?.companions;
  if (held) return held.map(([name, data]) => [name, data.slice(0)]);
  if (!isUsf(bytes)) return null;
  const read = opts?.readLibrary ?? ((url, options) => remoteMusic.bytes(url, options));
  return fetchUsfCompanions(bytes, entry.url, read, opts);
}

const usfCache = new Map(), inspectingUsfCache = new Set();
const usfUrl = (url) => isUsfName(entryFor(url).name);
function cachedMusicTrack(url) {
  if (!remoteMusic?.has(url)) return false;
  if (!usfUrl(url)) return true;
  return usfCache.get(url)?.every(dependency => remoteMusic.has(dependency)) === true;
}

function inspectUsfCache(url) {
  if (inspectingUsfCache.has(url) || !remoteMusic?.has(url) || cachedMusicTrack(url)) return;
  inspectingUsfCache.add(url);
  void cachedUsfDependencies(url, (address, options) => remoteMusic.cachedBytes(address, options))
    .catch(() => null).then(dependencies => {
      if (dependencies) usfCache.set(url, dependencies);
      else usfCache.delete(url);
      paintDownloadedMusic(false);
    }).finally(() => inspectingUsfCache.delete(url));
}

/** Presence decorates the reserved Browse slot; source rows and selection stay put. */
function paintDownloadedMusic(inspect = true) {
  const held = new Set(heldPlaylistTracks().filter((track) => track.data?.byteLength > 0).map((track) => track.url));
  for (const leading of document.querySelectorAll('[data-cache-url]')) {
    const primary = leading.querySelector('.leading-primary');
    if (!primary) continue; // Selection owns the whole slot.
    const url = leading.dataset.cacheUrl;
    if (inspect && usfUrl(url)) inspectUsfCache(url);
    const state = folderPrefetch?.state.fetching.includes(url) ? 'fetching'
      : cachedMusicTrack(url) || offlineAsma?.has(url) ? 'retained' : held.has(url) ? 'tab' : '';
    if (primary.dataset.copy === state) continue;
    primary.dataset.copy = state;
    if (state === 'fetching') {
      primary.innerHTML = '<span class="spinner" aria-hidden="true"></span>'; primary.setAttribute('role', 'img');
      setUiAttribute(primary, 'aria-label', uiMessageText('Caching ahead'));
    } else if (state) {
      primary.innerHTML = iconSvg(ICON.onPhone); primary.setAttribute('role', 'img');
      setUiAttribute(primary, 'aria-label', state === 'retained' ? uiMessageText('Downloaded copy — available offline') : uiMessageText('Available in this tab'));
    } else {
      primary.replaceChildren(); primary.removeAttribute('role'); primary.removeAttribute('aria-label');
    }
  }
}


/**
 * Hands the file to the browser to save.
 *
 * A blob and a click, which is the only way a page can offer a file. The name matters more than it
 * looks: it is what the person ends up with on disk, and `entry.file` is the decoder's name for it
 * where there is one.
 */
async function saveFile(entry) {
  try {
    const bytes = await bytesOf(entry);
    if (!bytes) { status(uiMessageText('that one stayed on the phone — there is nothing here to save')); return; }
    const url = URL.createObjectURL(new Blob([bytes], { type: 'application/octet-stream' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = entry.file || entry.name || 'tune';
    a.click();
    // Revoked on a timer rather than immediately: the click is asynchronous inside the browser and
    // revoking in the same tick has been known to hand the user a zero-byte file.
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
    status(uiMessageText('Saved {name}', { name: a.download }));
  } catch (e) {
    status(uiMessageText('could not save it: {reason}', { reason: e.message }));
  }
}

/**
 * Copies the track's own address.
 *
 * **The track's, not the page's.** A link to this page carries the whole queue and is what the
 * phone already sends; what is useful from a row is the one file, at an address anybody can open —
 * which for Modland and The Mod Archive is a real URL and for a row that stayed on the phone is
 * nothing at all.
 */
async function copyLink(entry) {
  if (!entry.url) { status(uiMessageText('that one stayed on the phone — it has no address')); return; }
  try {
    await navigator.clipboard.writeText(entry.url);
    showNote(uiMessageText('Link copied'));
  } catch {
    // A browser that refuses the clipboard without a gesture it recognises, or an insecure context.
    // Showing the address is worse than copying it and much better than silence.
    showProblem(uiMessageText('The browser would not copy it — the address is in Now Playing'));
    status(entry.url);
  }
}

/** Scrolls the list to a row and marks it, which is what the phone's "Show in playlist" does. */
function showInPlaylist(i) {
  showPlaybackList();
  const row = $('queue').children[i];
  if (row) revealRow(row);
  showPanel(null);
}

/**
 * Describes a file that is not playing, through the worklet.
 *
 * Opens a **second** decoder handle beside the one making sound, describes it and closes it. The
 * cost is opening a decoder on the audio thread; the median module here is 20 KB and that is
 * nothing, but a very large file would be the thing to blame if this ever glitches.
 */
let describeAsk = 0;
const describePending = new Map();
async function informAbout(entry, { playedBefore = true } = {}) {
  const generation = ++descriptionGeneration;
  const owns = () => generation === descriptionGeneration && !$('nowplaying').hidden;
  subsongStripView?.clear(); $('subsongbar').hidden = true;
  infoPresentation = playedBefore ? entry : null;
  requestHistoryPresentation();
  repaintHistoryPresentation();
  showPanel('nowplaying');
  $('np-title').textContent = titleOf(entry); $('np-sub').textContent = '';
  $('fields').replaceChildren();
  status(uiMessageText('reading it…'));
  try {
    const bytes = await bytesOf(entry);
    if (!owns()) return;
    if (!bytes) { status(uiMessageText('that one stayed on the phone — there is nothing to read')); return; }
    const companions = await decoderCompanions(entry, bytes) ?? [];
    await start();
    if (!owns()) return;
    const id = ++describeAsk;
    // **With the watchdog `playAt` has.** A worklet that takes a message and never answers is a
    // failure this page has met twice, and without a deadline this promise is simply never settled:
    // the panel sits on "reading it…" for ever (`docs/review-round-8.md` R5).
    const answer = new Promise((resolve) => {
      const timer = setTimeout(() => { describePending.delete(id); resolve(null); }, 10_000);
      describePending.set(id, (message) => { clearTimeout(timer); resolve(message); });
    });
    node.port.postMessage({ type: 'describe', id, name: fileOf(entry), bytes, companions },
      [bytes, ...companions.map(([, data]) => data)]);
    const described = await answer;
    if (!owns()) return;
    if (!described) { status(uiMessageText('the decoder took the file and never answered')); return; }
    if (!described.ok) { status(explainFailure(described.reason, entry)); return; }
    renderNowPlaying(describeFields(described.describe), described.subsongs, -1, entry, { playedBefore });
    $('np-title').textContent = describeFields(described.describe).title || titleOf(entry);
    status(uiMessageText('{name} — not playing, just described', { name: entry.name }));
  } catch (e) {
    if (owns()) status(e instanceof UsfLibraryTooLarge
      ? uiMessageText('The USF library {file} exceeds the remaining size limit.', { file: e.file })
      : uiMessageText('could not read it: {reason}', { reason: e.message }));
  }
}

/** "Modland/Protracker/4-Mat", the way the phone's subtitle reads. */
function sourceOf(url) {
  // A document URI is a grant to one app on one phone; showing it would be showing plumbing.
  if (url.startsWith('content://')) return t('from the phone');
  try {
    const parsed = new URL(url, location.href);
    if (parsed.hostname.endsWith('modland.com')) {
      const path = decodeURIComponent(parsed.pathname.replace('/pub/modules/', ''));
      return `Modland/${path.split('/').slice(0, -1).join('/')}`;
    }
    if (parsed.hostname === 'asma.atari.org' && parsed.pathname.startsWith('/asma/')) {
      const path = decodeURIComponent(parsed.pathname.replace('/asma/', ''));
      return ['ASMA', ...path.split('/').slice(0, -1)].join('/');
    }
    if (parsed.hostname.endsWith('modarchive.org')) return 'The Mod Archive';
    return parsed.hostname;
  } catch {
    return '';
  }
}

/** Whether row [i] holds music this page can actually play. */
const playable = (i) => i >= 0 && i < queue.length && !queue[i].local;

/**
 * The row's own menu, anchored under its three dots.
 *
 * **The two that need bytes are disabled for a row that stayed on the phone**, and the third with
 * them: there is no file to save, no address to copy and nothing to read. A menu that offers three
 * things and does none of them is worse than one with three things greyed.
 */
function openRowMenu(entry, anchor, at = visibleTracks().indexOf(entry)) {
  const menu = $('menu');
  menu.replaceChildren();
  const historyOrigin = visibleFromHistory();
  const record = randomView, tracks = visibleTracks();
  const items = [
    // A mouse has no long press to discover, so the way into ticking rows is here as well.
    [uiMessageText('Select'), () => startSelecting(entry), !entry.local, ICON.check],
    [uiMessageText('Information'), () => informAbout(mainDisplay(entry), { playedBefore: !!randomView }), !entry.local, ICON.info],
    // **One row, one press**, as the phone's row menu has it: ticking the row first would be a
    // gesture meant for many rows spent on one.
    [uiMessageText('Add to playlist'), () => openAddTo([plain(mainDisplay(entry))]), !entry.local, ICON.playlistAdd],
    [uiMessageText('Add to queue'), () => enqueueTrack(mainDisplay(entry), historyOrigin), !entry.local, ICON.playlistAdd],
    // On every list, as on the phone, not in Browse alone.
    [uiMessageText('More from this author'), () => showAuthorFolder(entry), !!authorFolderOf(entry), ICON.folder],
    // Share uses the same actions as Now Playing.
    shareEntry(() => mainDisplay(entry), anchor, () => openRowMenu(entry, anchor, at)),
  ];
  // Pruning the record before keeping the rest, as the phone's rows allow.
  if (record) items.push([uiMessageText('Remove from this list'), () => removeRememberedRandomAt(at, record, tracks), true, ICON.remove]);
  // **A playlist of the user's own can lose a row**, as on the phone. "From the phone" is what
  // the phone sent and is never edited here; a session's list is not a playlist.
  if (editorShown && workspace.editor.id !== PHONE) {
    items.push([uiMessageText('Remove from this playlist'), () => removeFromPlaylist(editorTracks().indexOf(entry)), true, ICON.remove]);
  }
  showMenu(items, anchor);
}

/**
 * Draws a menu under [anchor] from `[label, act, enabled, icon]` rows. Shared by a track's three dots
 * and a playlist's, so the two menus cannot come to look or behave differently.
 */
function showMenu(items, anchor) {
  const menu = $('menu');
  menu.replaceChildren();
  for (const [label, act, enabled, icon, refusal] of items) {
    const button = document.createElement('button');
    // An icon and its name, never the name alone -- the phone's menu has both, and so must this.
    button.innerHTML = iconSvg(icon);
    button.append(makeUiText(document, label));
    // **A row this browser cannot do answers with why** rather than going dead: greyed like the
    // rest, and a press says what is missing (`refusal`, a function, since the reason is known
    // only once asked). Rows with nothing to explain are plainly disabled.
    if (!enabled && refusal?.()) {
      button.setAttribute('aria-disabled', 'true');
      button.onclick = () => { closeRowMenu(); showNote(refusal()); };
    } else {
      button.disabled = !enabled;
      button.onclick = () => { closeRowMenu(); act(); };
    }
    menu.append(button);
  }
  const box = anchor.getBoundingClientRect();
  spotlight(anchor.closest('li') ?? anchor);
  menu.hidden = false;
  // Placed after it is shown, because a hidden element measures zero and would be pinned to the
  // top left on the first open of every session.
  const height = menu.offsetHeight;
  menu.style.left = `${Math.max(8, box.right - menu.offsetWidth)}px`;
  menu.style.top = `${box.bottom + height > innerHeight ? Math.max(8, box.top - height) : box.bottom}px`;
}

function closeRowMenu() {
  $('menu').hidden = true;
  $('menublock').hidden = true;
  $('menuspot').hidden = true;
}

/** Dims all but [element] -- the row a menu came from -- while the menu is open. */
function spotlight(element) {
  const box = element.getBoundingClientRect();
  Object.assign($('menuspot').style, {
    left: `${box.left}px`, top: `${box.top}px`, width: `${box.width}px`, height: `${box.height}px`,
  });
  $('menuspot').hidden = false;
  $('menublock').hidden = false;
}
// A press beside the menu closes it and does nothing else: the rows under the block never see it.
$('menublock').addEventListener('click', (event) => { event.stopPropagation(); closeRowMenu(); });
addEventListener('click', (event) => {
  if (!$('menu').hidden && !$('menu').contains(event.target)) closeRowMenu();
});
addEventListener('keydown', (event) => { if (event.key === 'Escape') closeRowMenu(); });
addEventListener('scroll', closeRowMenu, true);

/**
 * Writes the queue on screen into whichever playlist it belongs to.
 *
 * **Debounced, because the things that call it are the transport.** Moving to the next track is a
 * write, and a listening session is hundreds of them; a playlist is a few hundred rows and writing
 * it on every one would be work nobody asked for. Half a second is under a person's notice and far
 * above a button press.
 */
let saveTimer = null;
function remember() {
  captureTransport();
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => { saveTimer = null; saveQueue(); }, 500);
}

/**
 * Writes the queue into its playlist, **reading everything before the first `await`**.
 *
 * Reading the name first and the tracks after awaiting it is harmless while the queue only ever
 * holds one playlist, and a hole the moment Random swaps it: a save still pending when the dice
 * takes over would write the dice's picks into the playlist it had just left.
 */
async function saveQueue({ explicit = false } = {}) {
  captureTransport();
  if ((workspace.editor.dirty && !explicit) || deletedPlaylists.has(workspace.editor.id)) return false;
  const snapshot = workspace.saveSnapshot();
  const name = workspace.editor.name;
  const at = workspace.editor.order.currentIndex ?? 0;
  const tracks = snapshot.tracks.map(plain);
  const version = (writeVersions.get(snapshot.playlistId) ?? 0) + 1;
  writeVersions.set(snapshot.playlistId, version);
  const operation = writePlaylist(snapshot.playlistId, async () => {
    if (writeVersions.get(snapshot.playlistId) !== version) return false;
    const stored = await playlists.get(snapshot.playlistId);
    if (writeVersions.get(snapshot.playlistId) !== version) return false;
    await playlists.save({ id: snapshot.playlistId, name: stored?.name ?? name, tracks, index: at });
    if (snapshot.playlistId !== PHONE) retainPlaylistTracks(snapshot.tracks);
    if (explicit) workspace = workspace.markSaved(snapshot);
    setDirty(workspace.editor.dirty);
    return true;
  });
  try { return await operation; }
  catch (error) {
    showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message }));
    return false;
  }
}

/** A fresh permutation. A new lap is a new shuffle; replaying one order forever is not shuffle. */


/** The next row from [from] in [step] that can play, or null. Never wraps; the callers decide that. */


/** Retained Random is a viewable heard record, even while another source owns transport. */
let random = null;
let rememberedRandom = null;
let randomView = null;
let randomScope = 'everything';
let randomScopeAsked = 0;
let randomScopeWrites = Promise.resolve();
let randomResourcesVersion = 0;
let randomFiltersView = null;
let randomFilterRefreshQueued = false;
const deletingCatalogues = new Set();
const randomFiltersState = new RandomFilterState();
const randomScopeReady = settings.get('randomScope', 'everything').then((saved) => {
  if (randomScopeAsked === 0) randomScope = storedRandomScope(saved);
  if (randomView) renderRandomHeading();
  renderRandomFilters();
}).catch(() => {});

function randomScopeLabel() {
  if (randomScope === 'favourites') return t('Favourites');
  return platformById(randomScope.slice(9))?.name ?? t('Everything');
}
function renderRandomFilters() {
  randomFiltersView?.render(randomScope, randomFiltersState.state, downloading.has('modland-favourites'));
  $('random-filter').setAttribute('aria-expanded', String(!$('randomfilter').hidden));
}
function refreshRandomAvailability(force = false) {
  const active = !!randomView && !document.querySelector('main').hidden;
  const key = JSON.stringify([randomResourcesVersion, [...downloading].sort(), [...deletingCatalogues].sort()]);
  return randomFiltersState.refresh({ active, blocked: deletingCatalogues.size > 0, key, force },
    (signal) => randomCatalogue.randomAvailability({ signal }), renderRandomFilters);
}
function requestRandomFilterRefresh() {
  if (randomFilterRefreshQueued) return;
  randomFilterRefreshQueued = true;
  queueMicrotask(() => { randomFilterRefreshQueued = false; refreshRandomAvailability(); });
}
function prepareChangedRandom() {
  const r = rememberedRandom;
  if (!r) return;
  const wasDrawing = drawing && random === r;
  invalidateRandomWork(r);
  r.table = null;
  if (random === r) {
    prefetchUpcoming();
    if (wasDrawing) { ++scheduleIntent; drawing = false; rollRandom(); }
    else fillAhead(r).catch(() => {});
  }
}
function setRandomScope(value) {
  const next = storedRandomScope(value);
  const changed = next !== randomScope;
  const asked = ++randomScopeAsked;
  randomScope = next;
  if (changed) prepareChangedRandom();
  if (randomView) renderRandomHeading();
  renderRandomFilters();
  randomScopeWrites = randomScopeWrites.catch(() => {}).then(() => settings.set('randomScope', next))
    .catch((error) => { if (asked === randomScopeAsked) showProblem(uiMessageText('Could not save the Random filter: {reason}', { reason: error.message })); });
}
async function downloadRandomFavourites() { return runIndividualDownloads('favourites', ['favourites']); }

const RANDOM_AHEAD = READ_AHEAD_COUNT;
const RANDOM_DRAWS = 4;   // Android OVERDRAW
const RANDOM_FAILURES = 8;
let randomSource = Math.random;

/**
 * The heading over a list the page is playing from without it being a playlist -- Random's record,
 * or History (item 4). One heading for both, because they are one idea: music playing from
 * somewhere the playlist is not, and a way back to it.
 */
const SESSION = {
  random: { title: uiMessageText('Playing at random'), chip: uiMessageText('Random'), icon: () => ICON.dice },
  history: { title: uiMessageText('Playing from your history'), chip: uiMessageText('History'), icon: () => ICON.history },
  // The phone's "Playing from search", widened to every Browse list: a folder plays the same way.
  browse: { title: uiMessageText('Playing from Browse'), chip: uiMessageText('Browse'), icon: () => ICON.search },
  // A tune sent here as a link (Share with Protracktor): shown to you, not yet yours.
  link: { title: uiMessageText('Playing a tune sent to you'), chip: uiMessageText('Sent'), icon: () => ICON.web },
};

function showSessionView(kind) {
  editorShown = !kind;
  randomView = kind === 'random' ? rememberedRandom : null;
  $('sessionbar').hidden = !kind;
  $('random-back').hidden = kind !== 'random';
  $('randomhead').hidden = !kind;
  $('randomfilter').hidden = true;
  $('random-filter').setAttribute('aria-expanded', 'false');
  $('randomnote').hidden = true;
  // Keep the author's name visible after an explicit choice from its folder.
  const digressing = kind === 'browse' && !!away?.dice;
  if (kind) {
    const { title, icon } = SESSION[kind];
    setUiText($('session-view-title'), SESSION[kind].chip);
    setUiText($('sessiontitle'), digressing ? uiMessageText('Browsing author') : title);
    $('sessionicon').innerHTML = iconSvg(digressing ? ICON.detour : icon())
      .replace(/^<svg[^>]*>|<\/svg>$/g, '');
  }
  $('sessionicon').toggleAttribute('hidden', kind === 'random');
  $('random-dice').hidden = kind !== 'random';
  $('randomhint').hidden = kind !== 'random';
  // The line under the heading: what the dice picks from, or whose folder this is -- the same shape
  // for both, rather than a name after a dash.
  if (digressing) $('randomscope').textContent = away.author;
  $('randomscope').hidden = kind !== 'random' && !digressing;
  $('random-filter').hidden = kind !== 'random';
  // Selecting a playlist changes the editor; transport keeps its current source.
  setUiText($('playlistname'), kind ? (digressing ? uiMessageText('Browsing') : SESSION[kind].chip) : playlistCaption(workspace.editor.id, workspace.editor.name));
  setDirty(workspace.editor.dirty);
  paintNavigation();
}

function showRandomView(on) { showSessionView(on ? 'random' : null); }

/** Browse → Random. Closes the panel first, and starts the session inside the same click. */
function enterRandomFromBrowse() {
  showPanel(null);
  openRandom();
}

/** First entry starts inside the user gesture; later entries only reveal the remembered record. */
async function openRandom() {
  if (rememberedRandom) {
    showRandomView(true);
    render();
    setPlaying(playing);
    return;
  }
  return rerollRandom();
}

function renderRandomHeading() {
  const r = randomView;
  if (!r) return;
  setUiText($('sessiontitle'), random === r && !manualCurrent() ? uiMessageText('Playing at random') : uiMessageText('Random'));
  setUiText($('randomscope'), randomScopeLabel);
  const empty = !r.history.playedPicks.length;
  $('randomnote').hidden = !empty;
  if (empty) setUiText($('randomnote'), random === r && drawing ? uiMessageText('Picking a tune…')
    : r.exhausted ? uiMessageText('Nothing to pick from. Index a catalogue, or widen the filter.')
    : uiMessageText('No tracks in this Random list yet.'));
}

function invalidateRandomWork(r) {
  r.history.changeScope();
  r.fillController.abort();
  r.fillController = new AbortController();
}

/** Dice resets the session, unlike RandomHistory.reroll, which only prepares a fresh tail. */
async function rerollRandom() {
  const engine = start().catch(() => null);
  if (saveTimer) { clearTimeout(saveTimer); saveTimer = null; saveQueue(); }
  if (rememberedRandom) invalidateRandomWork(rememberedRandom);
  ++scheduleIntent;
  drawing = false;
  stopForLeaving();
  away = null;
  const r = rememberedRandom = { sessionId: ++nextRandomSession, stash: editorStash(), history: new RandomHistory(),
    table: null, fillController: new AbortController(), exhausted: false };
  const context = new PlaybackContext({ source: { kind: 'random', session: r.sessionId },
    order: new PlayOrder({ shuffle, repeat, random: randomSource }) });
  adoptPlan(new PlaybackPlan(context, schedule.contextSelected(context)));
  rowState = null;
  showRandomView(true);
  drawing = true;
  renderNothingPlaying();
  setPlaying(false);
  render();
  const intent = scheduleIntent;
  await engine;
  await randomScopeReady;
  if (random === r && intent === scheduleIntent) await rollRandom();
}

async function fillRandom(r, ahead) {
  const signal = r.fillController.signal;
  const scope = randomScope;
  await r.history.fill(ahead, RANDOM_DRAWS, async (count) => {
    const table = r.table ?? await randomCatalogue.scopedRandomTable(scope, { signal });
    if (signal.aborted) return [];
    r.table = table;
    return archive.sampleRandom(table, count, randomSource, signal);
  }, { signal });
}

/** Prepare the native pending-FIFO/source order without adopting it or touching History. */
function prefetchUpcoming() {
  if (!readAhead) return;
  let wanted = [];
  switch (workspace.context.source.kind) {
    case 'random': wanted = random?.history.upcoming(READ_AHEAD_COUNT) ?? []; break;
    case 'playlist': case 'collection': {
      const next = playableStep({ kind: 'context', step: workspace.context.next() }, true);
      if (next.step.kind === 'play') wanted = [next.step.context.current];
      break;
    }
    case 'none': case 'external': break;
    default: throw new TypeError(workspace.context.source.kind);
  }
  void readAhead.prepare(readAheadCandidates(schedule.pending.map((request) => request.track), wanted)).catch(() => {});
}

function renderCacheAhead() {
  if (!folderPrefetch) return;
  for (const radio of document.querySelectorAll('input[name="cacheahead"]')) radio.checked = radio.value === folderPrefetch.mode;
  const note = $('folder-prefetch-note'), blocked = folderPrefetch.state.blocked;
  note.hidden = !blocked;
  setUiText(note, blocked === 'unknown'
    ? uiMessageText('Wi-Fi only is paused because this browser cannot check network data limits. Choose Always in Settings to download folders ahead.')
    : blocked === 'metered' ? uiMessageText('Folder downloads are paused on a metered network.') : '');
}

function refreshFolderPrefetch(preserveBrowse = false) {
  if (!folderPrefetch) return;
  const visible = preserveBrowse || !$('browse').hidden || !$('playback-panel').hidden && queueUnderlying === 'browse';
  const folder = visible && browsedFolder?.key === JSON.stringify(browsePath) ? browsedFolder : null;
  folderPrefetch.setFolder(folder?.key ?? null, folder?.tracks ?? []);
  renderCacheAhead();
}

/** The heard record is never extended by speculation. Inactive views do not fetch music. */
async function fillAhead(r = random) {
  if (!r) return;
  const generation = r.history.generation;
  await fillRandom(r, RANDOM_AHEAD);
  if (random !== r || generation !== r.history.generation) return;
  prefetchUpcoming();
}

function playRememberedRandomAt(at, r, tracks) {
  if (r !== rememberedRandom || r.history.playedPicks !== tracks) {
    showNote(uiMessageText('This Random list has changed. Try again.')); return;
  }
  if (!r.history.select(at)) return;
  away = null;
  const order = new PlayOrder({ tracks, shuffle, repeat, random: randomSource }).startAt(at);
  activateContext(new PlaybackContext({ source: { kind: 'random', session: r.sessionId }, order }));
}

/** Foreground Next adopts one heard occurrence; repeated completion cannot launch another draw. */
async function rollRandom({ intent = ++scheduleIntent, placement = 'append', autoPlay = true } = {}) {
  const r = random;
  if (!r || drawing && r.advanceIntent === intent) return;
  const generation = r.history.generation;
  r.advanceIntent = intent;
  drawing = true;
  schedule = schedule.finishCurrent();
  stopForLeaving({ preserveReadAhead: true });
  setPlaying(false);
  render();
  let pick;
  try {
    // Keep completion coalescing asynchronous even when the prepared pick is already available.
    await (r.history.hasNext ? Promise.resolve() : fillRandom(r, 1));
    if (random !== r || scheduleIntent !== intent || r.history.generation !== generation) return;
    const context = workspace.context;
    do { pick = r.history.advance(); }
    while (pick && context.omitted.includes(context.entryIds[r.history.cursor]));
    if (!pick) {
      r.exhausted = true;
      return;
    }
    r.exhausted = false;
    const tracks = r.history.playedPicks;
    const order = context.order.copy({ tracks, indices: tracks.map((_, i) => i) }).jumpTo(r.history.cursor);
    return activateContext(context.withOrder(order), placement, autoPlay);
  } catch (error) {
    if (random === r && scheduleIntent === intent && error.name !== 'AbortError')
      showProblem(uiMessageText('could not read it: {reason}', { reason: error.message }));
  } finally {
    // An old session must not dismiss a newer foreground draw's busy state.
    if (random === r && (scheduleIntent === intent || !drawing)) {
      drawing = false;
      setPlaying(playing);
      render();
    }
  }
}

/**
 * Whether the list on screen differs from the one on disk -- the phone's `dirty`.
 *
 * Saving works as it does on the phone. Removing a row, or replacing the list from Browse or the
 * paste box, changes what is on screen and not what is stored;
 * **Save** writes it, **Discard** reads the stored one back, and a switch with edits still waiting
 * asks which. Where playback has got to is the app's own business and is saved as it goes -- but
 * only while the list is the saved one, because a place in an unsaved list means nothing on disk.
 * "From the phone" is never edited, so it is never dirty.
 */

let unsavedAnswer = null;
let discardUnsaved = () => discardEdits();
let unsavedPending = null;

function setDirty(value) {
  workspace = workspace.copy({ editor: { ...workspace.editor, dirty: value } });
  const show = value && editorShown;
  $('tab-save').hidden = !show;
  $('tab-discard').hidden = !show;
}

async function saveEdits() {
  const saved = await saveQueue({ explicit: true });
  if (saved) status(uiMessageText('Saved'));
  return saved;
}

/** Reads the stored playlist back, throwing the edits away. */
async function discardEdits() {
  const id = workspace.editor.id;
  const asked = ++editorAsked;
  clearTimeout(saveTimer);
  saveTimer = null;
  writeVersions.set(id, (writeVersions.get(id) ?? 0) + 1);
  await (playlistWrites.get(id) ?? Promise.resolve()).catch(() => {});
  try {
    const saved = await playlists.get(id);
    if (asked !== editorAsked || workspace.editor.id !== id) return false;
    changeEditorTracks(hydratePlaylistTracks(saved?.tracks ?? []), { dirty: false });
    render();
    status(uiMessageText('Changes discarded'));
    return true;
  } catch (error) {
    if (asked === editorAsked) showProblem(uiMessageText('could not read it: {reason}', { reason: error.message }));
    return false;
  }
}

/**
 * Asks about edits that a switch would throw away, and answers whether to go on.
 *
 * True at once when there is nothing unsaved. Otherwise the phone's dialog: Save them or Discard
 * them, both of which go on; closing it keeps editing, which does not.
 */
function settleUnsaved({ discard = () => discardEdits() } = {}) {
  if (!workspace.editor.dirty) return Promise.resolve(true);
  if (!unsavedPending) {
    discardUnsaved = discard;
    unsavedPending = new Promise((resolve) => { unsavedAnswer = resolve; });
  }
  $('unsaved').hidden = false;
  return unsavedPending;
}

function answerUnsaved(go) {
  $('unsaved').hidden = true;
  const resolve = unsavedAnswer;
  unsavedAnswer = null;
  unsavedPending = null;
  discardUnsaved = () => discardEdits();
  resolve?.(go);
}

/** The phone's icons, the same paths, for controls the page builds rather than declares. */
const ICON = {
  onPhone: 'M19 1H9c-1.1 0-2 .9-2 2v3h2V4h10v16H9v-2H7v3c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-2-2-2zM7.01 13.47l-2.55-2.55-1.27 1.27L7 16l7.19-7.19-1.27-1.27z',
  bookmark: 'M5 3H19V22L12 18L5 22ZM7 5V18.55L12 15.69L17 18.55V5Z',
  bookmarkFilled: 'M5 3H19V22L12 18L5 22Z',
  save: 'M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z',
  back: 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z',
  // A file with a note on it: the tune sent as sound (A62). The phone's `AudioFile`.
  audio: 'M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 11h-3v3.75c0 1.24-1.01 2.25-2.25 2.25S8.5 17.99 8.5 16.75s1.01-2.25 2.25-2.25c.46 0 .89.14 1.25.38V11h4v2zm-3-4V3.5L18.5 9H13z',
  share: 'M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z',
  link: 'M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z',
  info: 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z',
  remove: 'M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z',
  add: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  rename: 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34a.9959.9959 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z',
  expand: 'M12 8l-6 6 1.4 1.4L12 10.8l4.6 4.6L18 14z',
  web: 'M19 4H5c-1.11 0-2 .9-2 2v12c0 1.1.89 2 2 2h4v-2H5V8h14v10h-4v2h4c1.1 0 2-.9 2-2V6c0-1.1-.89-2-2-2zm-7 6l-4 4h3v6h2v-6h3l-4-4z',
  playlistAdd: 'M14 10H2v2h12v-2zm0-4H2v2h12V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM2 16h8v-2H2v2z',
  search: 'M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z',
  // A digression: the way you were going, and the turn you took off it.
  detour: 'M3 5h7a5 5 0 0 1 5 5v6h3l-4.5 5.5L9 16h3v-6a2 2 0 0 0-2-2H3V5z',
  // The way back to the playlist, the same glyph the heading's button was drawn with.
  playlist: 'M3 9h10v2H3V9zm0-4h10v2H3V5zm0 8h6v2H3v-2zm11-1v6l5-3-5-3z',
  joystick: { d: 'M5,16 L19,16 A2,2 0 0,1 21,18 L21,20 A2,2 0 0,1 19,22 L5,22 A2,2 0 0,1 3,20 L3,18 A2,2 0 0,1 5,16 Z M10.6,16 L10.6,8.75 A3,3 0 1,1 13.4,8.75 L13.4,16 Z M5.2,19 A1.8,1.8 0 1,1 8.8,19 A1.8,1.8 0 1,1 5.2,19 Z', hollow: true },
  folder: 'M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z',
  more: 'M12 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zm0 2a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 6a2 2 0 1 0 0 4 2 2 0 0 0 0-4z',
  grip: 'M4 7h16v2H4V7zm0 8h16v2H4v-2z',
  up: 'M4 12l1.4 1.4L11 7.8V21h2V7.8l5.6 5.6L20 12l-8-8-8 8z',
  down: 'M4 12l1.4-1.4 5.6 5.6V3h2v13.2l5.6-5.6L20 12l-8 8-8-8z',
  play: 'M8 5v14l11-7L8 5z',
  check: 'M19 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.11 0 2-.9 2-2V5c0-1.1-.89-2-2-2zm-9 14l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z',
  download: 'M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z',
  // A tick in a disc: this set is here. The phone's `Downloaded`.
  downloaded: 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zM10 17l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z',
  // Fetch again what is already here. The phone's `Refresh`.
  refresh: 'M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z',
  cloud: 'M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96z',
  // Hollow shapes on the phone, so they need the even-odd rule to keep their holes.
  dice: { d: 'M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM5 5v14h14V5H5zM7.2 8.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0zM14.2 8.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0zM10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0zM7.2 15.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0zM14.2 15.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z', hollow: true },
  history: { d: 'M5,4 L19,4 A2,2 0 0,1 21,6 L21,19 A2,2 0 0,1 19,21 L5,21 A2,2 0 0,1 3,19 L3,6 A2,2 0 0,1 5,4 Z M5.5,9.5 L18.5,9.5 L18.5,18.5 L5.5,18.5 Z M7,2 L9,2 L9,4 L7,4 Z M15,2 L17,2 L17,4 L15,4 Z M8,12 L11,12 L11,15 L8,15 Z', hollow: true },
};
const iconSvg = (icon) => {
  const { d, hollow } = typeof icon === 'string' ? { d: icon, hollow: false } : icon;
  return `<svg viewBox="0 0 24 24" aria-hidden="true"><path${hollow ? ' fill-rule="evenodd"' : ''} d="${d}"/></svg>`;
};

/**
 * Takes a row out of one of the user's own playlists, with the way back offered.
 *
 * The phone's rules (`PlaybackController.removeTracks`): **no question first** -- undo costs nothing
 * when it was meant -- and **removing what is playing stops it** rather than starting something
 * else, because no reading of "remove" asks for a different tune. The page saves as it goes where
 * the phone waits for Save, so the undo is the whole of the safety net here.
 */
let lastRemoval = null;
let undoTimer = null;

function removeFromPlaylist(at) { removeRows([at]); }

/**
 * Takes any number of rows out as **one edit, with one undo** -- the phone's `removeTracks`: what
 * changed for a group is that undo has to bring all of it back, each to where it was.
 */
function removeRows(ats) {
  if (!editorShown || workspace.editor.id === PHONE) return;
  const rows = editorTracks();
  const sorted = [...new Set(ats)].filter((at) => at >= 0 && at < rows.length).sort((a, b) => a - b);
  if (!sorted.length) return;
  const owns = editorOwnsPlayback() && !manualCurrent();
  const currentIndex = workspace.editor.order.currentIndex;
  const removed = sorted.map((at) => ({ at, track: rows[at] }));
  const wasCurrent = owns && sorted.includes(index);
  const positions = rows.map((_, i) => i).filter(i => !sorted.includes(i));
  changeEditorTracks(positions.map(i => rows[i]), { positions });
  if (wasCurrent) {
    parkEditedSourceAt(Math.min(sorted[0], queue.length - 1));
  }
  lastRemoval = { removed, playlist: workspace.editor.id, wasCurrent, currentIndex };
  render();
  showUndo(removed.length === 1 ? uiMessageText('Removed {name}', { name: removed[0].track.name })
    : uiPluralText(removed.length, 'Removed {n} track', 'Removed {n} tracks'));
}

function undoRemoval() {
  const removal = lastRemoval;
  hideUndo();
  if (!removal || removal.playlist !== workspace.editor.id || !editorShown) return;
  const tracks = [...editorTracks()];
  const positions = tracks.map((_, index) => index);
  let restoredCurrent = -1;
  for (const { at, track } of removal.removed) {
    const target = Math.min(at, tracks.length);
    if (restoredCurrent >= target) restoredCurrent++;
    tracks.splice(target, 0, track);
    positions.splice(target, 0, null);
    if (at === removal.currentIndex) restoredCurrent = target;
  }
  const owns = editorOwnsPlayback();
  changeEditorTracks(tracks, { positions });
  if (removal.wasCurrent && owns) {
    parkEditedSourceAt(restoredCurrent);
  }
  render();
}

function parkEditedSourceAt(at) {
  const context = workspace.context;
  const order = at >= 0 ? context.order.startAt(at) : context.order.withoutPosition();
  const parked = context.withOrder(order);
  adoptPlan(new PlaybackPlan(parked, schedule.contextSelected(parked, 'append')));
  if (currentTrack()) openActualTrack(currentTrack(), { autoPlay: false });
  else applyPlaybackResult({ plan: playbackPlan(), effect: { kind: 'clear-current' } });
}

/**
 * Ticking rows, as the phone has it: a long press starts it, a tap then ticks rather than plays,
 * and a bar says what can be done with what is ticked. Held by entry rather than by index, so a row
 * that moves keeps its tick; a row that leaves the list takes its tick with it (`render`).
 */
let selected = new Set();
const browseSelection = new TrackSelection({ changed: () => browseSelectionView?.render() });
const browseScroll = new BrowseScroll();
function forgetHistoryPositions() {
  browseScroll.forgetWhere((key) => JSON.parse(key)[0][0] === 'history');
}
let pendingAdd = null;
let addAsked = 0, panelVisit = 0, addingRequest = null;

function browseSelectionOwner() {
  const detail = browsePath[0] === 'search' ? [searchBrowser.state.result?.query,
    searchBrowser.state.result && searchScopeKey(searchBrowser.state.result.scope)]
    : browsePath[0] === 'history' ? [historyBrowser.state.query, historyBrowser.state.page] : null;
  return JSON.stringify([browsePath, detail]);
}

function syncBrowseSelection() {
  // What Search hides is out of the selection: Add and Share act on what the header counts.
  browseSelectionView?.sync(browseSelectionOwner(), [...$('browselist').children]
    .filter((node) => !node.hidden).map((node) => node._selectionRow).filter(Boolean));
}

/** The level Browse's Search belongs to, or null where there is no list to narrow. */
function browseFilterLevel() { return filterablePath(browsePath) ? JSON.stringify(browsePath) : null; }

/** Shows the bar's button or field for this level and narrows its rows; the rows stay in place. */
function applyBrowseFilter() {
  const level = browseFilterLevel();
  const query = level == null ? null : browseFilters.queryAt(level);
  const open = query != null;
  $('browsefilter-open').hidden = level == null || open;
  $('browsefilter-open').setAttribute('aria-expanded', String(open));
  $('browsefilter-form').hidden = !open;
  $('browsetitle').hidden = open;
  if (open && $('browsefilter-input').value !== query) $('browsefilter-input').value = query;
  const filtering = open && !!trimQuery(query);
  let rows = 0, shown = 0;
  for (const node of $('browselist').children) {
    // The tunes below are the answer to these words already; narrowing them again by another rule
    // could only hide some of it.
    if (node.dataset.below) continue;
    if (!node._selectionRow && !node.dataset.browseKey?.startsWith('folder:')) continue;
    rows++;
    node.hidden = filtering && !browseRowMatches(node, query);
    if (!node.hidden) shown++;
  }
  levelFilterCounts = { filtering, rows, shown };
  if (rows) nameFilesIn($('browselist'));
  refreshTunesBelow(level, filtering ? query : null);
  paintFilterEmpty();
}

/** What the level's own rows came to, for the note that says nothing matches. */
let levelFilterCounts = { filtering: false, rows: 0, shown: 0 };
/** Nothing matching is said once what is below has answered too, and found nothing either. */
function paintFilterEmpty() {
  const { filtering, rows, shown } = levelFilterCounts;
  const below = !!$('browselist').querySelector('[data-below="track"]');
  $('browsefilter-empty').hidden = !filtering || !rows || shown > 0 || below || !!tunesBelow.waiting;
}

/** Long enough to be between words, short enough not to read as waiting -- the phone's pause. */
const BELOW_PAUSE_MS = 250;
/**
 * The tunes below the level that match (`belowPlace`): `shown` is the answer on screen with the
 * level and words it belongs to, `waiting` the newer words still being asked about.
 */
const tunesBelow = { shown: null, waiting: null, asked: 0, timer: 0, controller: null };

/**
 * Asks for the tunes below whenever the words change, a moment after typing stops. The older
 * answer stays while newer words wait, so the section does not blink per letter, and never
 * outlives its level: another list must not borrow the tunes of the one it was opened from.
 */
function refreshTunesBelow(level, query) {
  const place = level == null ? null : belowPlace(browsePath);
  const ask = place && query != null ? { level, query } : null;
  const same = (a, b) => a && b && a.level === b.level && a.query === b.query;
  if (same(ask, tunesBelow.waiting)) return;
  if (same(ask, tunesBelow.shown)) {
    retireTunesBelow();
    if (!$('browselist').querySelector('[data-below]')) renderTunesBelow();
    return;
  }
  retireTunesBelow();
  if (tunesBelow.shown?.level !== level || !ask) { tunesBelow.shown = null; removeTunesBelow(); }
  if (!ask) return;
  const asked = ++tunesBelow.asked;
  tunesBelow.waiting = ask;
  tunesBelow.timer = setTimeout(async () => {
    const controller = tunesBelow.controller = new AbortController();
    try {
      const rows = await librarySearchStore.searchCatalogueTracksWithin(query, place.source, place.format,
        SEARCH_SOURCE_LIMIT, controller.signal);
      if (asked !== tunesBelow.asked) return;
      tunesBelow.waiting = null;
      tunesBelow.shown = { ...ask, rows };
      renderTunesBelow();
      syncBrowseSelection();
    } catch (error) {
      if (asked !== tunesBelow.asked || error?.name === 'AbortError') return;
      tunesBelow.waiting = null;
      showProblem(uiMessageText('could not search: {reason}', { reason: error.message }));
    } finally {
      if (asked === tunesBelow.asked) paintFilterEmpty();
    }
  }, BELOW_PAUSE_MS);
}

function retireTunesBelow() {
  tunesBelow.asked++;
  clearTimeout(tunesBelow.timer);
  tunesBelow.controller?.abort();
  tunesBelow.controller = null;
  tunesBelow.waiting = null;
}

function removeTunesBelow() {
  for (const node of [...$('browselist').querySelectorAll('[data-below]')]) node.remove();
}

/** The section: a heading, then each tune, which plays the tunes found rather than its folder. */
function renderTunesBelow() {
  removeTunesBelow();
  const rows = tunesBelow.shown?.rows ?? [];
  if (!rows.length) return;
  const list = $('browselist');
  const heading = document.createElement('li');
  heading.className = 'bbelow'; heading.dataset.below = 'heading';
  setUiText(heading, rows.length >= SEARCH_SOURCE_LIMIT
    ? uiMessageText('In folders below: the first {n}', { n: rows.length.toLocaleString() })
    : uiMessageText('In folders below'));
  list.append(heading);
  const route = captureBrowseRoute(rows);
  rows.forEach((track, at) => {
    trackRow(list, track, track.meta, () => playFromBrowse(rows, at, 'browse', route));
    list.lastElementChild.dataset.below = 'track';
  });
  nameFilesIn(list); markPlayingIn(list);
}

function closeBrowseFilter() {
  const level = browseFilterLevel();
  if (level == null || browseFilters.queryAt(level) == null) return false;
  browseFilters.close(level);
  $('browsefilter-input').blur();
  applyBrowseFilter(); syncBrowseSelection();
  return true;
}
/** Hold/swipe suppression survives row replacement; fresh input resets it to avoid C36. */
let swallowRowClick = false;

function holdToSelect(row, currentEntry) {
  row.addEventListener('pointerdown', () => { swallowRowClick = false; });
  row.addEventListener('keydown', () => { swallowRowClick = false; }, true);
  return bindTrackGestures(row, {
    onAdd: () => { swallowRowClick = true; enqueueTrack(mainDisplay(currentEntry()), visibleFromHistory()); },
    onLongPress: () => { swallowRowClick = true; startSelecting(currentEntry()); },
    canSwipe: () => selected.size === 0 && !playlistReorder?.active,
    canLongPress: () => !playlistReorder?.active,
    icon: (kind) => iconSvg(ICON[kind]), addLabel: uiMessageText('Add to queue'),
  });
}

function startSelecting(entry) {
  selected.add(entry);
  render();
}

function toggleSelected(entry) {
  if (selected.has(entry)) selected.delete(entry); else selected.add(entry);
  render();
}

function clearSelection() {
  if (!selected.size) return;
  selected = new Set();
  render();
}

function updateSelectBar() {
  const browsing = !$('browse').hidden;
  const count = browsing ? browseSelection.count : selected.size;
  $('selectbar').hidden = !count || !browsing && document.querySelector('main').hidden;
  // As in the app: the selection's actions stand where the bar was.
  $('bottomnav').hidden = !$('selectbar').hidden;
  setUiText($('selectcount'), uiPluralText(count, '{n} selected', '{n} selected'));
  const direct = $('sel-add-current');
  direct.hidden = !browsing || workspace.editor.id === PHONE;
  setUiText(direct.querySelector('span'), uiMessageText('Add to {name}', { name: workspace.editor.name }));
  // Delete only where rows can go: one of the user's own playlists, not the phone's, not a
  // session's list.
  $('sel-delete').hidden = browsing || !editorShown || workspace.editor.id === PHONE;
  // Browse has its own Select all above its list; this one is the playlist's.
  $('sel-all').hidden = browsing;
  if (!browsing) setUiText($('sel-all').querySelector('span'),
    uiMessageText(selected.size && selected.size === visibleTracks().length ? 'Select none' : 'Select all'));
}

/**
 * The playlists tracks can go to: the user's own, never the phone's, and not the one they are in.
 * Ticked
 * rows by default; Browse passes the tune it was asked about, and is gone back to afterwards.
 */
let addFromBrowse = false;
function setAddBusy(busy) {
  $('addtolist').inert = busy; $('addto-new').disabled = busy;
  $('addto').setAttribute('aria-busy', String(busy));
}
async function openAddTo(tracks = visibleTracks().filter((entry) => selected.has(entry) && !entry.local).map(mainDisplay), { browse = false } = {}) {
  if (!tracks.length) return;
  const asked = ++addAsked, panel = panelVisit, owner = browse ? browseSelectionOwner() : null;
  const snapshot = Object.freeze(tracks.map((track) => Object.freeze({ ...track })));
  pendingAdd = snapshot; addFromBrowse = browse; addingRequest = null; setAddBusy(false);
  let targets;
  try {
    const inSession = browse || !editorShown;
    targets = (await playlists.all())
      .filter((p) => p.id !== PHONE && (inSession || p.id !== workspace.editor.id))
      .sort((a, b) => Number(b.id === workspace.editor.id) - Number(a.id === workspace.editor.id));
  } catch (error) {
    if (pendingAdd === snapshot) pendingAdd = null;
    if (asked === addAsked && panel === panelVisit && (!browse || owner === browseSelectionOwner())) {
      showProblem(uiMessageText('Could not read playlists: {reason}', { reason: error.message }));
    }
    return;
  }
  if (asked !== addAsked || panel !== panelVisit || browse && owner !== browseSelectionOwner()) {
    if (pendingAdd === snapshot) pendingAdd = null;
    return;
  }
  const list = $('addtolist'); list.replaceChildren();
  for (const target of targets) {
    const li = document.createElement('li');
    const count = document.createElement('div'); count.className = 'pcount'; count.textContent = String(target.tracks?.length ?? 0);
    const name = document.createElement('div'); name.className = 'pname'; name.textContent = target.name;
    li.append(count, name); li.tabIndex = 0; li.setAttribute('role', 'button');
    li.onclick = () => addTracksTo(target.id);
    li.onkeydown = (event) => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); li.click(); } };
    list.append(li);
  }
  setUiText($('addtonote'), addToCaption(tracks.length, targets.length > 0));
  showPanel('addto', { preserveBrowse: browse });
}

/**
 * Appends the ticked tracks to a playlist, or to a new one. **What is already there is not added
 * twice** -- the phone's `appendTracks` rule. Another playlist is written at once, as the phone
 * writes it; the one a session was started from is an edit of it and waits for Save like any other.
 */
function addToCaption(count, haveTargets) {
  return joinUiText(uiPluralText(count, '{n} track to add.', '{n} tracks to add.'), haveTargets ? ''
    : joinUiText(' ', uiMessageText('There is no other playlist yet — make one.')));
}

async function addTracksTo(id, newName = null) {
  const tracks = pendingAdd, asked = addAsked, fromBrowse = addFromBrowse;
  if (!tracks?.length || addingRequest === tracks) return;
  addingRequest = tracks; setAddBusy(true);
  const haveTargets = $('addtolist').childElementCount > 0;
  setUiText($('addtonote'), uiMessageText('Adding…'));
  try {
    if (id && id === workspace.editor.id) addToShowing(tracks);
    else {
      const targetId = id ?? freshPlaylistId();
      await writePlaylist(targetId, async () => {
        const target = id ? await playlists.get(id) : { id: targetId, name: newName, tracks: [], index: 0 };
        if (!target || deletedPlaylists.has(targetId)) throw new Error(t('That playlist no longer exists.'));
        const have = new Set((target.tracks ?? []).map((track) => track.url));
        const adding = tracks.filter((track) => {
          if (have.has(track.url)) return false; have.add(track.url); return true;
        }).map(plain);
        const next = { ...target, tracks: [...(target.tracks ?? []), ...adding] };
        if (id) await playlists.save(next); else await playlists.create(next);
        retainPlaylistTracks(tracks);
        status(joinUiText(uiMessageText('Added {n} to {name}', { n: adding.length, name: target.name }), adding.length < tracks.length ? uiMessageText(', {n} already there', { n: tracks.length - adding.length }) : ''));
      });
    }
    if (asked === addAsked && pendingAdd === tracks) { closeAddTo(); if (!fromBrowse) clearSelection(); }
  } catch (error) {
    if (asked === addAsked) showProblem(uiMessageText('Could not add tracks: {reason}', { reason: error.message }));
  } finally {
    if (asked === addAsked && addingRequest === tracks) {
      addingRequest = null; setAddBusy(false);
      setUiText($('addtonote'), addToCaption(tracks.length, haveTargets));
    }
  }
}

/** Out of the picker, and back to Browse if that is where it was opened from. */
function closeAddTo() {
  ++addAsked; addingRequest = null; setAddBusy(false);
  const back = addFromBrowse;
  addFromBrowse = false;
  pendingAdd = null;
  showPanel(back ? 'browse' : null);
}

const plain = playlistReference;

/**
 * Appends to the playlist that is showing -- or waiting under a session -- and answers how many
 * went in. **An edit, waiting for Save like every other** (the phone's rule); what is already there
 * is not added twice (the phone's `appendTracks`).
 */
function addToShowing(tracks) {
  const target = editorTracks();
  const have = new Set(target.map((track) => track.url));
  const adding = hydratePlaylistTracks(tracks.filter((track) => {
    if (have.has(track.url)) return false;
    have.add(track.url);
    return true;
  }));
  if (adding.length) { changeEditorTracks([...target, ...adding]); render(); }
  status(joinUiText(uiMessageText('Added {n} to {name}', { n: adding.length, name: workspace.editor.name }), adding.length < tracks.length ? uiMessageText(', {n} already there', { n: tracks.length - adding.length }) : ''));
  return adding.length;
}

/** Whether the playlist that is showing, or waiting under a session, holds [url] already. */
function showingHas(url) {
  return editorTracks().some((track) => track.url === url);
}

// --- what the page carries, and what it keeps (W4) -----------------------------------------------
//
// The files are staged beside the engine by `scripts/stage-web-legal.mjs`: the licence table, the
// texts its `web` rows name, and the privacy policy. Fetched when asked for, never before.

// Read-only policy prose changes from its already fetched bilingual source.
let refreshLegalLanguage = null;

/** Says, in the sheet, that something the page should carry is not there -- never a blank sheet. */
function legalMissing(what) {
  const p = document.createElement('p');
  setUiText(p, uiMessageText("{what} is not beside this page's engine. Run scripts/stage-web-legal.mjs, or build the engine again.", { what }));
  $('legalbody').replaceChildren(p);
}

/**
 * Points Source code at the exact version this page was built from (the GPL's offer of source), when
 * the staging recorded one; the repository's front page otherwise.
 */
/** The commit this page was built from, once `build.json` has said; feedback names it. */
let pageCommit = '';
async function pointSourceAtBuild() {
  try {
    const build = await fetch('../vendor/legal/build.json').then((r) => (r.ok ? r.json() : null));
    if (build?.commit) $('open-source').href = `https://github.com/przunk/protracktor/tree/${build.commit}`;
    pageCommit = build?.commit ?? '';
  } catch { /* the front page is still the source */ }
}

/**
 * Feedback by email, prefilled as the phone's is: which page and which browser, so a report arrives
 * with what it needs. Built when pressed, so it is in the language in use; the email app shows all
 * of it before anything is sent.
 */
function feedbackMailto(commit = pageCommit, agent = navigator.userAgent) {
  const subject = t('Protracktor web player — feedback');
  const page = [t('Protracktor web player'), commit.slice(0, 8)].filter(Boolean).join(' ');
  const body = ['', '', '—', page, agent].join('\n');
  return `mailto:przunk@gmail.com?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
}
$('feedback-email').onclick = () => { $('feedback-email').href = feedbackMailto(); };

/**
 * Where the music comes from, with thanks (docs/WISHLIST.md B41): the phone's Music sources, from
 * the same table. Each website is a link with its mark and its word, as every action here is.
 */
async function renderSources() {
  refreshLegalLanguage = null;
  setUiText($('legaltitle'), uiMessageText('Music sources'));
  $('legalback').hidden = true;
  const table = await fetch('../vendor/notices/sources.tsv').then((r) => (r.ok ? r.text() : null)).catch(() => null);
  if (table === null) { legalMissing(uiMessageText('The music sources table')); return; }
  const body = $('legalbody');
  body.replaceChildren();
  const polish = new Map(parseSources(table, true).map((source) => [source.id, source.text]));
  for (const source of parseSources(table, false)) {
    const row = document.createElement('div');
    row.className = 'source';
    const name = document.createElement('strong');
    name.textContent = source.name;
    const text = document.createElement('small');
    setUiText(text, () => language() === 'pl' ? polish.get(source.id) ?? source.text : source.text);
    const link = document.createElement('a');
    link.className = 'outlined';
    link.href = source.url;
    link.target = '_blank';
    link.rel = 'noopener';
    link.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 4H5c-1.11 0-2 .9-2 2v12c0 1.1.89 2 2 2h4v-2H5V8h14v10h-4v2h4c1.1 0 2-.9 2-2V6c0-1.1-.89-2-2-2zm-7 6l-4 4h3v6h2v-6h3l-4-4z"/></svg>';
    link.append(makeUiText(link.ownerDocument, uiMessageText('Website')));
    row.append(name, text, link);
    body.append(row);
  }
  body.scrollTop = 0;
}

async function renderLicences() {
  refreshLegalLanguage = null;
  setUiText($('legaltitle'), uiMessageText('Open-source licences'));
  $('legalback').hidden = true;
  const table = await fetch('../vendor/notices/components.tsv').then((r) => (r.ok ? r.text() : null)).catch(() => null);
  if (table === null) { legalMissing(uiMessageText('The licence table')); return; }
  const body = $('legalbody');
  body.replaceChildren();
  for (const component of parseNotices(table, 'web')) {
    const row = document.createElement('button');
    row.className = 'component';
    row.textContent = component.name;
    const detail = document.createElement('small');
    detail.textContent = [component.version, component.licence].filter((s) => s && s !== '—').join(' · ');
    row.append(detail);
    row.onclick = () => renderComponent(component);
    body.append(row);
  }
}

/** One component's licence files, as written. Back returns to the list. */
async function renderComponent(component) {
  refreshLegalLanguage = null;
  $('legaltitle').textContent = component.name;
  const back = $('legalback');
  back.hidden = false;
  back.onclick = () => renderLicences();
  const body = $('legalbody');
  body.replaceChildren();
  for (const file of component.files) {
    const text = await fetch(`../vendor/${file}`).then((r) => (r.ok ? r.text() : null)).catch(() => null);
    const pre = document.createElement('pre');
    setUiText(pre, text ?? uiMessageText('({file} is missing beside the engine)', { file: file.slice(file.lastIndexOf('/') + 1) }));
    body.append(pre);
  }
  body.scrollTop = 0;
}

async function renderPrivacy() {
  refreshLegalLanguage = null;
  setUiText($('legaltitle'), uiMessageText('Privacy policy'));
  $('legalback').hidden = true;
  const markdown = await fetch('../vendor/legal/privacy-policy.md').then((r) => (r.ok ? r.text() : null)).catch(() => null);
  if (markdown === null) { legalMissing(uiMessageText('The privacy policy')); return; }
  const body = $('legalbody');
  const draw = () => {
    const scroll = body.scrollTop;
    body.replaceChildren();
    let list = null;
    for (const block of privacyBlocks(markdown, language() === 'pl')) {
      if (block.kind === 'bullet') {
        if (!list) { list = document.createElement('ul'); body.append(list); }
        const li = document.createElement('li'); li.textContent = block.text; list.append(li);
      } else {
        list = null;
        const el = document.createElement(block.kind === 'heading' ? 'h3' : 'p');
        el.textContent = block.text; body.append(el);
      }
    }
    body.scrollTop = scroll;
  };
  refreshLegalLanguage = draw;
  draw();
  body.scrollTop = 0;
}

/**
 * The page's settings, drawn each time they open, behind the gear left of shuffle. **What is in
 * them is what the page already knew and nobody could read**: which decoders this browser's engine
 * carries -- the reason a Spectrum tune plays on the phone and not here -- which archives are
 * indexed, and how much the browser is holding.
 */
async function renderSettings() {
  const list = $('settingsfields');
  list.replaceChildren();
  const row = (label, value) => {
    const dt = document.createElement('dt');
    setUiText(dt, label);
    const dd = document.createElement('dd');
    setUiText(dd, value);
    list.append(dt, dd);
  };
  row(uiMessageText('Decoders in this build'), engineFingerprint || uiMessageText('the engine has not started yet'));
  // **Storage in this browser** (W10), the phone's storage section: each download, what it holds,
  // and a way to let go of it -- nothing downloaded here is undeletable, and saying how much there
  // is without saying how to be rid of it is half an answer. Asked before, because each can be
  // fetched again but not in a moment; answered at the press, and said once (C76, C77).
  const heading = document.createElement('dt');
  heading.className = 'storagehead';
  setUiText(heading, uiMessageText('Storage in this browser'));
  list.append(heading);
  let noticeTicket = noticeId;
  musicCacheView = new MusicCacheView({ root: list, icon: (kind) => iconSvg(ICON[kind]), state: remoteMusic.state,
    onClear: () => { noticeTicket = noticeId; return remoteMusic.clear(); },
    onRetry: async () => {
      noticeTicket = noticeId; await remoteMusic.retry();
      if (remoteMusic.state.failed) throw remoteMusic.state.failed;
    },
    notice: (event) => {
      if (noticeTicket !== noticeId) return;
      if (event.kind === 'failed') { showProblem(uiMessageText('This browser could not update downloaded music: {reason}', { reason: event.error.message })); return; }
      const freed = freedCacheBytes(event.bytes);
      switch (freed.kind) {
        case 'nothing': showNote(uiMessageText('There is no downloaded music to clear.')); break;
        case 'under-megabyte': showNote(uiMessageText('Freed less than 1 MB.')); break;
        case 'megabytes': showNote(uiMessageText('Freed {n} MB.', { n: freed.count })); break;
        default: throw new TypeError(`CacheFreed(${freed.kind})`);
      }
    } });
  await offlineAsma.refresh();
  const INDEX_GONE = uiMessageText('It can be downloaded again from Browse. Until then, this catalogue cannot be browsed or searched. Saved tracks can still play when their file is available.');
  const sets = [];
  for (const source of archive.sources()) {
    const held = await archive.meta(source);
    sets.push({
      key: source,
      label: source === 'asma' ? uiMessageText('ASMA index and archive') : uiMessageText('{source} index', { source: archive.sourceName(source) }),
      asmaIndex: source === 'asma' ? held : null,
      held: held?.tracks ? uiPluralText(held.tracks, '{count} tune', '{count} tunes', { count: held.tracks.toLocaleString() }) : null,
      absent: uiMessageText('not downloaded — Browse offers it'),
      consequence: source === 'asma' ? joinUiText(INDEX_GONE, ' ', uiMessageText('This also removes the offline ASMA archive.')) : INDEX_GONE,
      remove: () => archive.forgetIndex(source),
    });
  }
  const favourites = await randomCatalogue.favouritesMeta();
  sets.push({ key: 'modland-favourites', label: uiMessageText('Modland favourites'),
    held: favourites?.listed ? uiPluralText(favourites.listed, '{count} tune', '{count} tunes', { count: favourites.listed.toLocaleString() }) : null,
    absent: uiMessageText('not downloaded — Random offers it'),
    consequence: uiMessageText('It can be downloaded again from Random. Until then the Favourites filter is unavailable.'),
    remove: async () => { await randomCatalogue.clearFavourites(); if (randomScope === 'favourites') setRandomScope('everything'); },
  });
  const lengths = await archive.songLengthsMeta();
  const metadata = await archive.songMetadataMeta();
  const songTunes = (lengths?.tunes ?? 0) + (metadata?.tunes ?? 0);
  sets.push({
    key: 'song-metadata',
    label: uiMessageText('Song metadata'),
    held: songTunes ? uiPluralText(songTunes, '{count} tune', '{count} tunes', { count: songTunes.toLocaleString() }) : null,
    absent: uiMessageText('not downloaded — Browse offers it; until then a SID stops at the length below'),
    consequence: uiMessageText('It can be downloaded again from Browse. Until then tunes show no length, author or year unless the file itself says.'),
    remove: async () => { await archive.clearSongLengths(); await archive.clearSongMetadata(); },
  });
  for (const set of sets) {
    const dt = document.createElement('dt');
    setUiText(dt, set.label);
    const dd = document.createElement('dd');
    if (set.held || set.key === 'asma') {
      if (set.key === 'asma') {
        const detail = document.createElement('span'); detail.dataset.asmaStorageDetail = ''; dd.append(detail, ' · ');
      } else dd.append(makeUiText(document, joinUiText(set.held, ' · ')));
      const remove = document.createElement('button');
      remove.className = 'plain';
      remove.innerHTML = iconSvg(ICON.remove);
      remove.append(makeUiText(remove.ownerDocument, uiMessageText('Delete')));
      remove.onclick = async () => {
        if (set.key === 'asma' && (remove.disabled || !remove.isConnected)) return;
        if (!confirm(`${uiMessageText('Delete the {what}?', { what: set.label })}\n\n${set.consequence}`)) return;
        setUiText(dd, uiMessageText('deleting…'));
        deletingCatalogues.add(set.key);
        refreshRandomAvailability();
        try {
          await set.remove();
          showNote(uiMessageText('{what} deleted', { what: set.label }));
        } catch (error) {
          showProblem(uiMessageText('Could not delete {what}: {reason}', { what: set.label, reason: error.message }));
        } finally {
          deletingCatalogues.delete(set.key);
          refreshRandomAvailability();
          await renderSettings();
        }
      };
      dd.append(remove);
    } else {
      setUiText(dd, set.absent);
    }
    if (set.key === 'asma') asmaView.storage(dd, set.asmaIndex);
    list.append(dt, dd);
  }

  const { usage, quota } = await estimate();
  row(uiMessageText('Stored here'), usage
    ? uiMessageText('{used} MB of {quota} GB this browser offered', { used: (usage / 1e6).toFixed(1), quota: (quota / 1e9).toFixed(0) })
    : uiMessageText('nothing yet'));
}

// What the page has to say stands in the dock, in the tune's own place, so it covers nothing one is
// using (B79). The app's times: three seconds, and five where there is something to press, to put right,
// or simply to read (`player/NoticeTime.kt`). It ends with a sideways push and on leaving the place.
const NOTICE_MS = 3000, LONG_NOTICE_MS = 5000, LONG_NOTICE_TEXT = 70;

function showNotice(text, { undo = false, send = false, problem = false, ms } = {}) {
  const bar = $('snackbar');
  setUiText($('snacktext'), text);
  $('snackundo').hidden = !undo; $('snacksend').hidden = !send;
  bar.classList.toggle('problem', problem); bar.classList.remove('whole'); bar.style.transform = '';
  bar.hidden = false; $('nowcard').classList.add('noticed');
  clearTimeout(undoTimer);
  undoTimer = setTimeout(hideUndo, ms
    ?? (undo || problem || $('snacktext').textContent.length > LONG_NOTICE_TEXT ? LONG_NOTICE_MS : NOTICE_MS));
}

function showUndo(text, action = undoRemoval) {
  const id = ++noticeId;
  undoAction = () => { if (id === noticeId) action(); };
  showNotice(text, { undo: true });
}

/** Something that happened, with nothing to press -- "Link copied". */
function showNote(text) { hideUndo(); showNotice(text); }

/** Something that did not work: in the error colour, with its sign, and for longer. */
function showProblem(text) { hideUndo(); showNotice(text, { problem: true }); }

/**
 * A made audio file, and the press that sends it (A62). Longer than an undo: the file took a
 * while, and it is the thing the person came for.
 */
function showSend(text) { hideUndo(); showNotice(text, { send: true, ms: 30_000 }); }

function hideUndo() {
  ++noticeId;
  undoAction = null;
  clearTimeout(undoTimer);
  lastRemoval = null;
  $('snackbar').hidden = true; $('nowcard').classList.remove('noticed');
  setUiText($('snacktext'), '');
}

/** A press on a notice opens the rest of one cut short, and is otherwise the dock's own press. */
function pressNotice() {
  const bar = $('snackbar'), text = $('snacktext');
  if (!bar.classList.contains('whole') && text.scrollHeight > text.clientHeight + 1) { bar.classList.add('whole'); clearTimeout(undoTimer); return; }
  if (bar.classList.contains('whole')) { hideUndo(); return; }
  $('nowcard').click();
}

{ // Pushed sideways past a quarter of its width, or with a flick, it goes; short of that it comes back.
  const bar = $('snackbar'); let from = null, pushed = false;
  bar.addEventListener('pointerdown', (event) => {
    pushed = false;
    if (!event.target.closest('button')) from = { id: event.pointerId, x: event.clientX, at: event.timeStamp };
  });
  bar.addEventListener('pointermove', (event) => {
    if (event.pointerId !== from?.id) return;
    const x = event.clientX - from.x;
    if (!pushed && Math.abs(x) < 8) return;
    if (!pushed) { pushed = true; try { bar.setPointerCapture?.(event.pointerId); } catch { /* the pointer is gone already */ } }
    bar.style.transform = `translateX(${x}px)`;
  });
  const done = (event) => {
    if (event.pointerId !== from?.id) return;
    const x = event.clientX - from.x, speed = Math.abs(x) / Math.max(1, event.timeStamp - from.at); from = null;
    if (!pushed) return;
    if (event.type === 'pointerup' && (Math.abs(x) > bar.offsetWidth / 4 || speed > .6)) hideUndo(); else bar.style.transform = '';
  };
  bar.addEventListener('pointerup', done); bar.addEventListener('pointercancel', done);
  bar.addEventListener('click', (event) => { if (!event.target.closest('button') && !pushed) pressNotice(); });
}
$('bottomnav').addEventListener('click', (event) => { if (event.target.closest('button') && !event.target.closest('#nav-more')) hideUndo(); }, true);
document.addEventListener('visibilitychange', () => { if (document.hidden) hideUndo(); });

// --- the dock's heart (B78): offered while the tune that plays is not on the playlist ---
let heartBurst = null;
function paintHeart() {
  const track = currentTrack();
  $('nowkeep').hidden = !heartBurst && (!track || workspace.editor.id === PHONE || showingHas(track.url));
}
/** The heart is blown to pieces, a tick stays for a moment, and the button goes: that says it was added. */
function burstHeart() {
  clearTimeout(heartBurst);
  $('nowkeep').classList.add('burst'); setUiAttribute($('nowkeep'), 'aria-label', uiMessageText('Added'));
  heartBurst = setTimeout(() => {
    heartBurst = null; $('nowkeep').classList.remove('burst');
    setUiAttribute($('nowkeep'), 'aria-label', uiMessageText('Add this tune to the playlist')); paintHeart();
  }, 1500);
}

/**
 * Walks past a Random pick that would not open, and answers whether it did.
 *
 * The index keeps only formats this engine can play, but a file can still be refused, packed, or
 * gone from the server -- and the phone
 * has always walked past those (`skipFailedRandomPick`), because a pick nobody chose should not stop
 * the music. **The pick leaves the record**: the record is what has played, and this did not.
 *
 * Bounded, as on the phone: eight in a row and it stops and says so, rather than spinning through an
 * index that has somehow filled with things it cannot open.
 */
function skipFailedPick(reason) {
  const r = random;
  if (!r) return false;
  r.failures = (r.failures ?? 0) + 1;
  if (r.failures > RANDOM_FAILURES) {
    r.failures = 0;
    status(uiMessageText('Several picks in a row would not open. Stopping here.'));
    return false;
  }
  const failed = currentTrack();
  removeRandomAt(index, r);
  rowState = index >= 0 ? 'selected' : null;
  render();
  status(uiMessageText('skipped {name} — {reason}', { name: failed?.name ?? uiMessageText('a pick'), reason }));
  $('error').textContent = '';
  nextFile();
  return true;
}

/**
 * Drops a row from the record. Not a queue edit -- pruning what you are looking at before keeping
 * the rest. The one playing may go and goes on playing; the cursor row then says "selected" rather
 * than claim a tune that is no longer in the list.
 */
function removeRememberedRandomAt(at, r, tracks) {
  if (r !== rememberedRandom || tracks !== r.history.playedPicks) {
    showNote(uiMessageText('This Random list has changed. Try again.')); return;
  }
  removeRandomAt(at, r);
}

function removeRandomAt(at, r = randomView ?? random) {
  if (!r || at < 0 || at >= r.history.playedPicks.length) return;
  r.history.remove(at);
  if (random === r) {
    const context = workspace.context;
    const tracks = r.history.playedPicks;
    const ids = context.entryIds.filter((_, i) => i !== at);
    let order = new PlayOrder({ tracks, shuffle, repeat, random: randomSource });
    if (r.history.cursor >= 0) order = order.startAt(r.history.cursor);
    adoptPlan(new PlaybackPlan(context.copy({ order, entryIds: ids,
      omitted: context.omitted.filter((id) => ids.includes(id)) }), schedule));
    fillAhead(r).catch(() => {});
  }
  render();
}

/**
 * Writes one play into the history. Never fatal: a page that cannot keep a history still plays.
 *
 * A tune the phone handed over as bytes cannot be played again after a reload -- the bytes are
 * never kept (`saveQueue` says why). It is recorded anyway, so "what was that" still has an answer,
 * and marked, so History does not offer a replay it cannot deliver.
 */
function recordPlay(entry, fields, ticket = played.generation) {
  if (!entry?.url) return;
  // A play History itself started leaves History as it is (A56, `rules.recordsPlay`).
  if (fromHistory()) return;
  played.record({
    url: entry.url,
    name: fields.title || entry.name,
    meta: entry.meta ?? sourceOf(entry.url),
    file: fileOf(entry),
    author: authorOf(entry, fields),
    replayable: !entry.data && !entry.local && /^https?:\/\//.test(entry.url),
  }, ticket).catch(() => {});
}

/**
 * Playing from a Browse list or from History: **transient, like Random, and for the same reason**
 * -- it writes into no playlist (`docs/BACKLOG.md` A33). Without it, searching and pressing one
 * tune replaces the playlist with every result on the screen. The phone has never done that: its
 * results become the queue while you are in them and the playlist is left alone.
 */
let away = null;

function openAway(tracks, at, kind = 'history', snapshot = captureBrowseRoute(tracks)) {
  if (!tracks.length) return;
  if (saveTimer) { clearTimeout(saveTimer); saveTimer = null; saveQueue(); }
  const dice = random ? { session: random, queue, index, history, order } : away?.dice ?? null;
  const author = dice ? (away?.author ?? browsePath[2] ?? '') : null;
  random = null;
  away = { stash: editorStash(), kind, dice, author };
  const sourceOrder = new PlayOrder({ tracks, shuffle, repeat, random: randomSource }).startAt(Math.min(Math.max(at, 0), tracks.length - 1));
  showSessionView(kind);
  const source = { kind: 'collection', origin: kind, path: snapshot.path.join('/'),
    query: kind === 'history' ? snapshot.historyQuery : trimQuery(snapshot.query),
    scope: snapshot.searchScope ? searchScopeKey(snapshot.searchScope) : undefined };
  activateContext(new PlaybackContext({ source, route: captureSourceRoute(source, snapshot), order: sourceOrder }));
}

/** Explicit replacement/removal cancels loading as well as an already open decoder. */
function stopForLeaving({ preserveReadAhead = false } = {}) {
  wantPlayback(false);
  subsongPending = null;
  seekLanded();
  if (!preserveReadAhead) readAhead?.clear();
  playbackNormalization.cancelPending();
  sampleListening();
  listening.forget();
  listeningTrack = null;
  playAsked++;
  loading?.abort();
  loading = null;
  clearTimeout(openWatchdog);
  node?.port.postMessage({ type: 'close' });
  delete $('seek').dataset.opened;
  finished = false;
}

/** Returning to the editor does not replace its independently playing source. */
function endRandom() {
  if (randomView || random) showEditor();
}

function endAway() {
  if (away) showEditor();
}

/** The heading's way back, whichever session it is heading. */
function endSession() { if (randomView || random) endRandom(); else endAway(); }

/** Playlist is a destination; Back follows the producing view without replacing playback. */
function returnToPlaylist() {
  showPanel(null); showEditor();
  $('playlistchip').focus({ preventScroll: true });
}

/** A queue arrived from elsewhere: nothing to restore, the new queue wins. */
function dropSession() {
  const session = random ?? away;
  if (!session) return;
  random = null;
  away = null;
  showSessionView(null);
  setUiText($('playlistname'), playlistCaption(workspace.editor.id, session.stash.name));
}


/**
 * What `next` should play, or null at the end.
 *
 * **The rule comes from `rules.js`, which `docs/rules/queue-cases.tsv` checks against the phone's.**
 * What is left here is the two things that cannot be shared: the shuffled order, whose permutation
 * differs between the two runtimes by construction, and stepping over rows that stayed on the phone,
 * which only this side has.
 */
function afterCurrent() {
  if (schedule.pending.length) return 'manual';
  const step = playableStep(schedule.next(workspace.context), true);
  if (step.kind === 'select') return 'manual';
  if (step.step.kind === 'random-next') return randomNext({ length: queue.length, at: index });
  return step.step.kind === 'play' ? step.step.context.order.currentIndex : null;
}

/** What `previous` should play, or null. */
function beforeCurrent() {
  const step = playableStep(schedule.previous(workspace.context), false);
  if (step.step.kind === 'random-previous') return randomPrevious({ at: index });
  return step.step.kind === 'play' ? step.step.context.order.currentIndex : null;
}

/**
 * A queue arrives.
 *
 * **It does not start playing.** Music beginning on a page nobody has touched is startling: the
 * press that sent the queue happened on the phone, not here. The list appears, the dock names what
 * is first, and the next press is the reader's.
 *
 * @param at which track to select, if the sender knows. Selected, not played.
 */
function setQueue(urls, at = 0, { persist = true } = {}) {
  ++editorAsked;
  ++scheduleIntent;
  drawing = false;
  stopForLeaving();
  const wasDirty = workspace.editor.dirty;
  dropSession();
  sourcePlaylistId = workspace.editor.id;
  sourcePlaylistName = workspace.editor.name;
  hideUndo();
  rowState = 'selected';
  const tracks = urls.map((url) => typeof url === 'string' ? entryFor(url) : url);
  let selected = tracks.length ? Math.min(Math.max(at, 0), tracks.length - 1) : -1;
  if (selected >= 0 && tracks[selected].local) {
    const ahead = tracks.findIndex((track, i) => i >= selected && !track.local);
    selected = ahead >= 0 ? ahead : tracks.findIndex((track) => !track.local);
  }
  let order = new PlayOrder({ tracks, shuffle, repeat, random: randomSource });
  if (selected >= 0) order = order.startAt(selected);
  const context = new PlaybackContext({ source: { kind: 'playlist', id: sourcePlaylistId, name: sourcePlaylistName }, order });
  adoptPlan(new PlaybackPlan(context, schedule.contextSelected(context)));
  setDirty(wasDirty);
  showSessionView(null);
  if (persist) rememberEditorSelection(workspace.editor.id).catch((error) => showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message })));
  render();
  setPlaying(false);
  if (persist) remember();
  const entry = currentTrack();
  setUiText($('title'), knownTitle(entry) || uiMessageText('Nothing playing'));
  setUiText($('sub'), entry ? uiMessageText('press play') : '—');
  nameTheTab(entry);
}

/**
 * The two interruptions and the one panel.
 *
 * Pair and Paste are dialogs over the page; Now Playing is a panel under the queue, because it is
 * something you read alongside the list rather than instead of it.
 */
function showPanel(which, { preserveBrowse = false } = {}) {
  if (which) playlistSearch?.close({ restoreFocus: false });
  if (which !== 'nowplaying') { ++descriptionGeneration; subsongStripView?.hide(); }
  ++panelVisit;
  if (which !== 'addto' && !$('addto').hidden) {
    ++addAsked; addingRequest = null; pendingAdd = null; addFromBrowse = false; setAddBusy(false);
  }
  playlistReorder?.cancel();
  if (which !== 'browse') {
    if (!preserveBrowse) browseSelection.clear();
    searchSuggestions?.close(true);
    if (!preserveBrowse) { historyBrowser.leave(); searchBrowser.leave(); retireSearchAvailability(); $('historysearch').blur(); browseFilters.clear(); }
  }
  if (which !== 'browse') savedPlaces?.cancelOpening();
  closePlaybackQueue();
  if (!$('unsaved').hidden) answerUnsaved(false);
  $('browse').hidden = which !== 'browse';
  // Browse stands where the list stands, with the dock still under it.
  document.querySelector('main').hidden = which === 'browse';
  $('pair').hidden = which !== 'pair';
  $('paste').hidden = which !== 'paste';
  $('playlists').hidden = which !== 'playlists';
  $('addto').hidden = which !== 'addto';
  $('settings').hidden = which !== 'settings';
  $('downloads').hidden = which !== 'downloads';
  if (which !== 'downloads') downloadPickerReturn = null;
  $('legal').hidden = which !== 'legal';
  $('nowplaying').hidden = which !== 'nowplaying';
  if (which === 'nowplaying') subsongStripView?.show();
  $('nowcard').setAttribute('aria-expanded', String(which === 'nowplaying'));
  if (which === 'browse') browseScrollView?.reveal(browseSelectionOwner());
  $('more').hidden = which !== 'more';
  if (which === 'paste') $('urls').focus();
  // Back to the list: a download made meanwhile may have changed what the empty list offers.
  if (!which) renderEmpty();
  if (randomFiltersView) requestRandomFilterRefresh();
  updateSelectBar();
  paintNavigation();
  refreshFolderPrefetch(preserveBrowse);
}

/** Which place of the bar is on screen; a sheet or the queue over it changes nothing, as in the app. */
function paintNavigation() {
  const browsing = !$('browse').hidden || queueUnderlying === 'browse';
  const at = browsing ? browsePath[0] === 'search' ? 'nav-search' : 'tab-browse' : randomView ? 'nav-random' : 'nav-playlist';
  for (const id of ['nav-playlist', 'tab-browse', 'nav-random', 'nav-search']) {
    if (id === at) $(id).setAttribute('aria-current', 'page'); else $(id).removeAttribute('aria-current');
  }
}

function renderQueue() {
  const plan = playbackPlan(), shown = plan.schedule.rows(plan.context).map((row) => displayTrack(row.track)), lines = linesOf(shown);
  queueLines = new Map(shown.map((track) => [track.url, lines.get(track)]));
  queueView.render(plan);
  const byHand = schedule.pending.length;
  setUiText($('queue-total'), !shown.length ? '' : joinUiText(uiPluralText(shown.length, '{n} track', '{n} tracks'),
    byHand ? joinUiText(' · ', uiPluralText(byHand, '{n} added by hand', '{n} added by hand')) : ''));
}

/** How many tunes wait that were added by hand, on the dock's Queue button, as in the app. */
function paintQueueCount() {
  const waiting = schedule.pending.length, badge = $('queue-count');
  badge.hidden = !waiting; badge.textContent = waiting > 99 ? '99+' : String(waiting);
  if (waiting) setUiAttribute($('showqueue'), 'aria-description', uiPluralText(waiting, '{n} waiting', '{n} waiting'));
  else $('showqueue').removeAttribute('aria-description');
}

function openPlaybackQueue() {
  if (!$('playback-panel').hidden) { closePlaybackQueue({ focus: true }); return; }
  const underlying = !$('browse').hidden ? 'browse' : null;
  showPanel(null, { preserveBrowse: underlying === 'browse' });
  queueUnderlying = underlying;
  $('playback-panel').hidden = false;
  $('browse').hidden = true;
  document.querySelector('main').hidden = true;
  $('showqueue').setAttribute('aria-pressed', 'true');
  renderQueue();
  renderQueueSourceAction();
  requestRandomFilterRefresh();
  updateSelectBar();
  queueView.revealCurrent();
  ($('playback-list').querySelector('[aria-current="true"] .text') ?? $('queue-title')).focus({ preventScroll: true });
}

function closePlaybackQueue({ focus = false } = {}) {
  if ($('playback-panel').hidden) return;
  queueView?.reorder.cancel();
  ++sourceNavigationAsked;
  $('playback-panel').hidden = true;
  $('browse').hidden = queueUnderlying !== 'browse';
  document.querySelector('main').hidden = queueUnderlying === 'browse';
  $('showqueue').setAttribute('aria-pressed', 'false');
  queueUnderlying = null;
  if (!$('browse').hidden) browseScrollView?.reveal(browseSelectionOwner());
  updateSelectBar();
  if (focus) $('showqueue').focus();
  if (focus && !$('browse').hidden && browsePath[0] === 'search') void refreshSearchAvailability();
  requestRandomFilterRefresh();
  refreshFolderPrefetch();
}


function renderQueueSourceAction() {
  const source = workspace.context.source;
  const navigable = hasSourceView(source);
  $('queue-source').hidden = !navigable;
  $('queue-source-plain').hidden = navigable;
  setUiText($('queue-source-plain'), () => playbackSourceLabel(source));
  setUiAttribute($('queue-source'), 'aria-label', () => t('Go to source: {name}', { name: playbackSourceLabel(source) }));
}

/** One History presenter is shared by a live page and a captured playback-source view. */
function renderHistoryRows(list, note, rows, total, row, savedRoute = null) {
  setUiText($('browsetitle'), uiMessageText('History'));
  const phrase = trimQuery(historyBrowser.state.query);
  if (!total && !rows.length) setUiText(note, phrase ? uiMessageText('No History entries match this phrase.')
    : uiMessageText('Nothing played yet. What the page plays is kept here, one row a tune.'));
  else setUiText(note, '');
  if (historyPageCount(total) > 1) {
    const { first, last } = historyPageRange(historyBrowser.state.page, total);
    $('historypager').hidden = false;
    setUiText($('historyrange'), uiMessageText('{first}–{last} of {total}', { first: first.toLocaleString(), last: last.toLocaleString(), total: total.toLocaleString() }));
    $('history-newer').disabled = historyBrowser.state.page === 0;
    $('history-older').disabled = historyBrowser.state.page >= historyPageCount(total) - 1;
  }
  const tracks = rows.filter((entry) => entry.replayable).map(({ url, name, meta, file }) => ({ url, name, meta, file }));
  const route = savedRoute ?? captureBrowseRoute(tracks, { historyRows: rows, historyTotal: total });
  const lines = linesOf(tracks);
  for (const entry of rows) {
    const at = tracks.findIndex((track) => track.url === entry.url);
    if (at >= 0) trackRow(list, tracks[at], [playedWhen(entry.playedAt), lines.get(tracks[at])].filter(Boolean).join(' · '),
      () => playFromBrowse(tracks, at, 'history', route));
    else {
      row(entry.name, entry.playCount > 1 ? `×${entry.playCount}` : '', null);
      const node = list.lastElementChild; node.dataset.url = entry.url; node.classList.add('gone');
      node.prepend(browseLeading(entry.url));
      setUiAttribute(node, 'title', uiMessageText("Played from the phone's copy — the page does not keep those"));
    }
  }
  nameFilesIn(list); markPlayingIn(list);
  requestHistoryPresentation();
  if (total || phrase) row(uiMessageText('Clear the history'), null, clearHistory, ICON.remove);
}

/** Capture route fields only; transport and live index/cache/download ownership stay separate. */
function captureBrowseRoute(results, extra = {}) {
  return Object.freeze({ path: Object.freeze([...browsePath]), query: browsePath[0] === 'search' ? $('browsesearch').value : '',
    searchScope: browsePath[0] === 'search' ? searchBrowser.state.scope : null,
    historyPage: historyBrowser.state.page, historyQuery: historyBrowser.state.query, returnToSavedPlaces: !!savedParentKey, results: Object.freeze([...results]), title: $('browsetitle').textContent,
    note: $('browsenote').textContent, ...extra });
}

async function openQueueSource() {
  const expected = workspace.context.source;
  if (!hasSourceView(expected)) return;
  const request = ++sourceNavigationAsked;
  const current = () => request === sourceNavigationAsked && !$('playback-panel').hidden
    && sameSourceView(workspace.context.source, expected);
  const unavailable = () => { if (current()) showProblem(uiMessageText('The playback source is no longer available.')); };
  if (expected.kind === 'playlist') {
    let known;
    try { known = await playlists.get(expected.id); }
    catch (error) { if (current()) showProblem(uiMessageText('could not read it: {reason}', { reason: error.message })); return; }
    if (!current()) return;
    const ids = known ? [known.id] : expected.id === PHONE ? [PHONE] : [];
    if (sourceDestination(expected, { playlistIds: ids }) !== 'playlist') { unavailable(); return; }
    if (workspace.editor.id !== expected.id) {
      // Discard authorizes abandoning this draft; do not erase it before a guarded destination read.
      if (!(await settleUnsaved({ discard: () => Promise.resolve(true) })) || !current()) return;
      const opened = await switchTo(expected.id, { preservePlayback: true, requireExisting: true, canActivate: current, onMissing: unavailable });
      if (!current()) return;
      if (!opened) return;
    }
    showEditor();
    showPanel(null);
    $('playlistchip').focus({ preventScroll: true });
    return;
  }
  const destination = sourceDestination(expected, { randomSession: random?.sessionId ?? 0, snapshot: workspace.context.route });
  if (!destination) { unavailable(); return; }
  clearTimeout(searchTimer); ++searchAsked; jumpedTo = null; browseFromSource = true;
  if (destination === 'random') {
    browsePath = []; $('browsesearch').value = ''; sourceBrowseRoute = null;
    showPlaybackList();
    showPanel(null);
    $('sessiontitle').focus({ preventScroll: true });
    return;
  }
  const restoredRoute = restoreSourceRoute(workspace.context.route, { navigationVisit: searchAsked });
  sourceBrowseRoute = restoredRoute;
  browsePath = [...restoredRoute.path];
  if (browsePath[0] === 'history') historyBrowser.restore(restoredRoute);
  if (browsePath[0] === 'search') { submittedSearchQuery = restoredRoute.query; searchBrowser.restore(restoredRoute); }
  savedParentKey = restoredRoute.returnToSavedPlaces ? saveablePlace(browsePath, archive.sources()) : null;
  $('browsesearch').value = restoredRoute.query;
  showPanel('browse');
  if (browsePath[0] === 'history') $('browselist').scrollTop = 0;
  await renderBrowse();
  if (!$('browse').hidden && sourceBrowseRoute === restoredRoute) $('browsetitle').focus({ preventScroll: true });
  if (browsePath[0] === 'search') void refreshSearchAvailability();
}

function playbackSourceLabel(source) {
  switch (source.kind) {
    case 'playlist': return source.id === PHONE ? t('From the phone') : source.id === workspace.editor.id ? workspace.editor.name
      : source.id === sourcePlaylistId ? sourcePlaylistName : source.name;
    case 'random': return t('Random');
    case 'collection': return source.path === 'search' ? source.query || t('Search') : source.origin === 'link' ? t('Sent to you') : source.origin === 'history' ? t('History') : source.query || source.path || t('Browse');
    case 'external': return t('Sent to you');
    default: return t('Manually queued');
  }
}
/**
 * The playlist sheet: what there is, which one is showing, and what may be done to it.
 *
 * Drawn fresh each time it opens rather than kept in step, because it is a dialog somebody opens
 * for a moment and the alternative is a second copy of the truth.
 */
async function renderPlaylists() {
  const list = $('playlistlist');
  list.replaceChildren();
  const all = await playlists.all();
  // **"From the phone" is always a choice**, stored or not. It is written only once the phone sends
  // something, so a fresh browser -- a phone opening a shared tune -- drew an empty sheet under a
  // page whose own heading has just named that list.
  if (!all.some((p) => p.id === PHONE)) all.unshift({ id: PHONE, name: 'From the phone', tracks: [] });
  for (const playlist of all) {
    const li = document.createElement('li');
    li.setAttribute('aria-current', String(playlist.id === workspace.editor.id));

    // The size first, as the phone has it: which of these has anything in it (BACKLOG A21).
    const count = document.createElement('div');
    count.className = 'pcount';
    count.textContent = String(playlist.tracks?.length ?? 0);
    const name = document.createElement('div');
    name.className = 'pname';
    name.tabIndex = 0;
    name.setAttribute('role', 'button');
    name.onkeydown = async (event) => {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault(); event.stopPropagation();
      if (!await choosePlaylist(playlist.id) || workspace.editor.id !== playlist.id || !editorShown
        || document.querySelector('main').hidden) return;
      const at = workspace.editor.order.currentIndex ?? 0;
      const target = playlistRows[at]?.node.querySelector('.text[role="button"]')
        ?? $('queue').querySelector('.text[role="button"]') ?? $('playlistchip');
      target.focus({ preventScroll: true });
    };
    // "From the phone" is named by the page, in its language; its stored name is the English one.
    setUiText(name, playlist.id === PHONE ? uiMessageText('From the phone') : playlist.name);
    li.append(count, name);

    // Everything that can be done *to* a playlist, behind the same three dots a track row uses.
    // From the phone permits only read-only export; its ownership stays with the phone.
    {
      const more = document.createElement('button');
      more.className = 'pmenu';
      more.innerHTML = iconSvg(ICON.more);
      setUiAttribute(more, 'aria-label', uiMessageText('More for {name}', { name: playlistCaption(playlist.id, playlist.name) }));
      more.onclick = (event) => { event.stopPropagation(); openPlaylistMenu(playlist, more); };
      li.append(more);
    }

    li.onclick = () => choosePlaylist(playlist.id);
    list.append(li);
  }

  const { usage, quota } = await estimate();
  setUiText($('storageline'), usage
    ? uiMessageText('This browser is holding {used} MB of {quota} GB it offered.', { used: (usage / 1e6).toFixed(1), quota: (quota / 1e9).toFixed(0) })
    : uiMessageText('Nothing stored yet.'));
}

/** Export is read-only; renaming and deleting remain limited to browser-owned lists. */
function openPlaylistMenu(playlist, anchor) {
  const items = [
    [uiMessageText('Export'), () => exportPlaylist(playlist.id, playlist.id === PHONE ? t('From the phone') : playlist.name), true, ICON.save],
  ];
  if (playlist.id !== PHONE) items.push(
    [uiMessageText('Rename'), () => renamePlaylist(playlist), true, ICON.rename],
    [uiMessageText('Delete'), () => deletePlaylist(playlist), true, ICON.remove],
  );
  showMenu(items, anchor);
}

const playlistTransfer = new PlaylistTransfer({
  selection: () => ({ id: workspace.editor.id, name: workspace.editor.name, tracks: editorTracks() }),
  read: (id) => playlists.get(id), known: async () => savedSearchTracks(await savedSearchRecords()), held: heldPlaylistTracks,
  remote: (id) => archive.asmaFileUrl(id) ?? networkPlaylistUrl(id),
  presentRemote: (track) => ({ ...track, meta: sourceOf(track.url) || track.meta }),
  newId: freshPlaylistId,
  save: (playlist) => playlists.create(playlist),
});

async function exportPlaylist(id, label) {
  try {
    const result = await playlistTransfer.export(id, label);
    if (result.kind === 'empty') { showNote(uiMessageText('There is nothing in this playlist.')); return; }
    downloadFile(new File([result.text], result.filename, { type: 'audio/x-mpegurl;charset=utf-8' }));
  } catch (error) { showProblem(uiMessageText('Could not export the playlist: {reason}', { reason: error.message })); }
}

function readPlaylistInput(file) {
  if (typeof file.text === 'function') return file.text();
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(reader.error ?? new Error(t('Could not read the playlist file.')));
    reader.onabort = () => reject(new Error(t('Could not read the playlist file.')));
    reader.readAsText(file, 'UTF-8');
  });
}

$('playlist-import').onclick = () => $('playlist-file').click();
$('playlist-file').onchange = async () => {
  const file = $('playlist-file').files?.[0];
  $('playlist-file').value = '';
  if (!file) return;
  try {
    const result = await playlistTransfer.import(await readPlaylistInput(file), file.name);
    if (result.kind === 'unreadable') { showProblem(uiMessageText('Could not read the playlist file.')); return; }
    if (result.kind === 'no-tracks') { showNote(uiMessageText('The file contains no tracks.')); return; }
    retainPlaylistTracks(result.tracks);
    let refreshFailure = null;
    try { if (!$('playlists').hidden) await renderPlaylists(); }
    catch (error) { refreshFailure = error; }
    const message = result.found < result.offered
      ? uiMessageText('Imported {found} of {offered} into “{name}”; the rest are not available in this browser.', result)
      : uiPluralText(result.found, 'Imported {n} track into “{name}”.', 'Imported {n} tracks into “{name}”.', result);
    (refreshFailure ? showProblem : showNote)(refreshFailure ? joinUiText(message, ' ', uiMessageText('Could not refresh playlists: {reason}', { reason: refreshFailure.message })) : message);
  } catch (error) { showProblem(uiMessageText('Could not import the playlist: {reason}', { reason: error.message })); }
};

async function renamePlaylist(playlist) {
  const name = prompt(t('Call it what?'), playlist.name)?.trim();
  if (!name || name === playlist.name) return;
  try {
    const renamed = await writePlaylist(playlist.id, async () => {
      const stored = await playlists.get(playlist.id);
      if (!stored || deletedPlaylists.has(playlist.id)) return false;
      await playlists.save({ ...stored, name });
      return true;
    });
    if (!renamed) return;
  } catch (error) {
    showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message }));
    return;
  }
  if (sourcePlaylistId === playlist.id) sourcePlaylistName = name;
  if (workspace.editor.id === playlist.id) {
    workspace = workspace.copy({ editor: { ...workspace.editor, name } });
    refreshStashes();
    if (editorShown) $('playlistname').textContent = name;
  }
  renderPlaylists();
}

/**
 * Deletes a playlist -- **asking first**, where removing a track does not. The phone makes the same
 * distinction on purpose: undoing a deleted playlist from a snackbar that lives six seconds is not
 * an escape route, and asking is.
 */
async function deletePlaylist(playlist) {
  if (!confirm(tn(playlist.tracks?.length ?? 0, 'Delete “{name}”? Its {n} track goes with it.', 'Delete “{name}”? Its {n} tracks go with it.', { name: playlist.name }))) return;
  deletedPlaylists.add(playlist.id);
  writeVersions.set(playlist.id, (writeVersions.get(playlist.id) ?? 0) + 1);
  try { await writePlaylist(playlist.id, () => playlists.remove(playlist.id)); }
  catch (error) {
    deletedPlaylists.delete(playlist.id);
    showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message }));
    return;
  }
  // Its unsaved edits went with it; there is nothing left to ask about.
  if (workspace.editor.id === playlist.id) { setDirty(false); choosePlaylist(PHONE); }
  renderPlaylists();
}

/** Settle the selected draft before choosing a different editor, without stopping playback. */
async function choosePlaylist(id) {
  if (!(await settleUnsaved())) return false;
  const switched = await switchTo(id);
  if (switched) showPanel(null);
  return switched;
}

/** Load a selected editor while retaining the independently playing source and cursor. */
async function switchTo(id, { preservePlayback = false, requireExisting = false, canActivate = () => true, onMissing = () => {} } = {}) {
  playlistSearch?.close({ restoreFocus: false });
  const asked = ++editorAsked;
  let playlist;
  try { playlist = await playlists.get(id); }
  catch (error) {
    if (asked === editorAsked) showProblem(uiMessageText('could not read it: {reason}', { reason: error.message }));
    return false;
  }
  if (asked !== editorAsked || !canActivate()) return false;
  if (requireExisting && !playlist && id !== PHONE) { onMissing(); return false; }
  captureTransport();
  workspace = workspace.selectPlaylist({ id, name: id === PHONE ? t('From the phone')
    : playlist?.name ?? t('Playlist'), tracks: hydratePlaylistTracks(playlist?.tracks ?? []) }, { preservePlayback });
  if (workspace.context.belongsTo(id)) applyTransportOrder();
  selected = new Set();
  hideUndo();
  refreshStashes();
  showEditor();
  try { await rememberEditorSelection(id); }
  catch (error) { showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message })); }
  return asked === editorAsked;
}

/*
  Browsing an archive.

  **Four levels and one way through them**, so the state is a stack rather than a router: `[]` is
  the catalogue, `[format]` its authors, `[format, author]` its tracks. Back pops. The phone's
  `BrowseNavigation.kt` is the same three fields and the same reason -- what a person walks down
  they expect to walk back up.
*/
let browsePath = [];
let savedParentKey = null;
let searchTimer = null;
/** Bumped by every search and every redraw, so a slow answer cannot land on a newer screen. */
let searchAsked = 0;
let submittedSearchQuery = null;
let searchScopesView = null;
let renderedSearchResult = null;
let searchAvailability = { value: null, loading: false, failed: false };
let searchAvailabilityAsked = 0;
let searchAvailabilityController = null;

async function savedSearchRecords() {
  const stored = await playlists.all();
  return stored.map((playlist) => ({ ...playlist, tracks: hydratePlaylistTracks(playlist.tracks ?? [])
    .map((track) => ({ ...track, file: fileOf(track) })) }));
}
const librarySearch = new LibrarySearch({ playlists: savedSearchRecords,
  catalogues: librarySearchStore.searchCatalogueTracks });
const searchBrowser = new SearchBrowser({
  run: (request, signal) => librarySearch.run(request, signal),
  changed: () => {
    if (browsePath[0] === 'search') void renderBrowse().catch((error) =>
      showProblem(uiMessageText('could not search: {reason}', { reason: error.message })));
  },
  failed: (error) => showProblem(uiMessageText('could not search: {reason}', { reason: error.message })),
});
function retireSearchAvailability() {
  ++searchAvailabilityAsked; searchAvailabilityController?.abort(); searchAvailabilityController = null;
  searchAvailability = { ...searchAvailability, loading: false };
}
function renderSearchScopes() {
  searchScopesView?.render(searchBrowser.state.scope, searchAvailability);
}
async function refreshSearchAvailability() {
  if (browsePath[0] !== 'search' || !searchBrowser.active) return;
  const asked = ++searchAvailabilityAsked;
  searchAvailabilityController?.abort();
  const controller = searchAvailabilityController = new AbortController();
  searchAvailability = { ...searchAvailability, loading: true, failed: false }; renderSearchScopes();
  try {
    const saved = savedSearchTracks(await savedSearchRecords()).filter((track) => !track.local);
    const value = await librarySearchStore.searchScopeAvailability(saved, controller.signal);
    if (asked === searchAvailabilityAsked) searchAvailability = { value, loading: false, failed: false };
  } catch (error) {
    if (asked === searchAvailabilityAsked && error.name !== 'AbortError') searchAvailability = { ...searchAvailability, loading: false, failed: true };
  } finally { if (asked === searchAvailabilityAsked) { searchAvailabilityController = null; renderSearchScopes(); } }
}
searchScopesView = new SearchScopesView($('search-scopes'), { icon: (name) => iconSvg(ICON[name]), sourceName: archive.sourceName, sourceIds: archive.sources(),
  onScope: (kind) => {
    sourceBrowseRoute = null;
    searchBrowser.setScope(searchScope(searchBrowser.state.scope.kind === kind ? 'everywhere' : kind));
    void refreshSearchAvailability();
  },
  onToggle: (id) => { sourceBrowseRoute = null; searchBrowser.toggleId(id); },
  onRetry: () => refreshSearchAvailability(),
});
const historyBrowser = new HistoryBrowser({
  read: (query, page, signal) => played.read(query, page, signal),
  changed: () => {
    if (browsePath[0] === 'history') void renderBrowse().catch((error) =>
      showProblem(uiMessageText('Could not read History: {reason}', { reason: error.message })));
  },
  failed: (error) => showProblem(uiMessageText('Could not read History: {reason}', { reason: error.message })),
});
$('historysearch').oninput = () => {
  if (browsePath[0] !== 'history') return;
  sourceBrowseRoute = null;
  forgetHistoryPositions();
  $('browselist').scrollTop = 0;
  void historyBrowser.setQuery($('historysearch').value);
};
$('historysearch').onkeydown = (event) => {
  if (event.key === 'Enter') { event.preventDefault(); $('historysearch').blur(); }
};
const recentSearches = new RecentSearchHistory({
  read: () => settings.get('recentSearches', []),
  write: (queries) => settings.set('recentSearches', queries),
  onChange: () => searchSuggestions?.refresh(),
});
$('browsesubmit').innerHTML = iconSvg(ICON.search);
searchSuggestions = new SearchSuggestions({
  root: $('browsequery'), input: $('browsesearch'), submit: $('browsesubmit'), list: $('search-suggestions'),
  suggestions: (typed) => recentSearches.suggestions(typed), inputLabel: searchInputLabel,
  onInput: () => {
    clearTimeout(searchTimer); ++searchAsked;
    submittedSearchQuery = null; sourceBrowseRoute = null;
    searchBrowser.setQuery($('browsesearch').value);
  },
  onSubmit: submitSearch,
  onFocus: () => recentSearches.ready.then(() => {
    if (recentSearches.readError && !$('browsequery').hidden && document.activeElement === $('browsesearch')) {
      showProblem(uiMessageText('could not read recent searches: {reason}', { reason: recentSearches.readError.message }));
    }
  }),
});

function showSearchQuery(visible) { searchSuggestions.setVisible(visible); }

function searchInputLabel() {
  return uiMessageText('Search: {scope}', { scope: searchScopeLabel(searchBrowser.state.scope, archive.sourceName, archive.sources()) });
}

function submitSearch(query) {
  recentSearches.record(query).catch((error) => showProblem(uiMessageText('could not save recent searches: {reason}', { reason: error.message })));
  const task = runSearch(query);
  const asked = searchAsked;
  return task.catch((error) => {
    if (asked === searchAsked && browsePath[0] === 'search') {
      setUiText($('browsenote'), uiMessageText('could not search: {reason}', { reason: error.message }));
    }
  });
}

function renderSavedPlaces() {
  if (!savedPlacesView || !savedPlaces) return;
  const inList = !$('browse').hidden && browsePath[0] === 'saved';
  const visit = inList ? browseScrollView?.begin(browseSelectionOwner()) : null;
  savedPlacesView.render({ state: savedPlaces.state,
    key: !$('browse').hidden ? saveablePlace(browsePath, archive.sources()) : null,
    inList });
  if (inList) browseScrollView?.finish(visit, { loading: savedPlaces.state.loading });
}

function openSavedPlaces() {
  savedPlaces.cancelOpening();
  browsePath = ['saved']; savedParentKey = null;
  sourceBrowseRoute = null; jumpedTo = null; browseFromSource = false;
  showPanel('browse');
  return renderBrowse();
}

async function renderBrowse(resolved = null) {
  // Whatever a search still running would draw is no longer wanted.
  const visit = ++searchAsked;
  const selectionOwner = browseSelectionOwner();
  const folderKey = browsePath[0] === 'modland' && browsePath.length === 3 ? JSON.stringify(browsePath) : null;
  if (browsedFolder?.key !== folderKey) { browsedFolder = null; refreshFolderPrefetch(); }
  const scrollVisit = browseScrollView?.begin(selectionOwner);
  if (browseSelection.owner !== selectionOwner) browseSelectionView?.sync(selectionOwner, []);
  try {
  if (browsePath[0] !== 'history') historyBrowser.leave();
  if (browsePath[0] !== 'search') { searchBrowser.leave(); retireSearchAvailability(); }
  const key = saveablePlace(browsePath, archive.sources());
  if (!key || !savedParentKey || savedPlaceId(key) !== savedPlaceId(savedParentKey)) savedParentKey = null;
  if (browsePath[0] !== 'saved' && savedPlaces?.state.opening) savedPlaces.cancelOpening();
  if (sourceBrowseRoute && (JSON.stringify(sourceBrowseRoute.path) !== JSON.stringify(browsePath)
      || browsePath[0] === 'search' && (sourceBrowseRoute.query !== searchBrowser.state.query
        || searchScopeKey(sourceBrowseRoute.searchScope ?? searchScope()) !== searchScopeKey(searchBrowser.state.scope))
      || browsePath[0] === 'history' && (sourceBrowseRoute.historyPage !== historyBrowser.state.page
        || sourceBrowseRoute.historyQuery !== historyBrowser.state.query))) sourceBrowseRoute = null;
  const list = $('browselist');
  const note = $('browsenote');
  $('download-data-offer').hidden = browsePath[0] !== 'catalogues';
  // These presenters preserve complete catalogue rows and unchanged Search results in place.
  const inPlace = browsePath[0] === 'catalogues' || browsePath[0] === 'search';
  if (browsePath[0] !== 'search') renderedSearchResult = null;
  if (!inPlace) list.replaceChildren();
  if (savedPlaces && (key || browsePath[0] === 'saved')) savedPlaces.refresh();
  renderSavedPlaces();
  const digressing = !browseFromSource && !!away?.dice && arrivedByJump();
  $('browsedigression').hidden = !digressing;
  if (digressing) {
    $('browsedigression').innerHTML = iconSvg(ICON.detour)
      + '<div class="text"><div class="title"></div><div class="meta"></div></div>';
    setUiText($('browsedigression').querySelector('.title'), uiMessageText('Browsing author'));
    $('browsedigression').querySelector('.meta').textContent = away.author;
  }
  $('browseback').hidden = false;
  if (!inPlace) note.textContent = '';
  // An author detour keeps Back to its origin and a separate Playlist exit, as in Android.
  // **The field belongs to Search**, as on the phone (the owner, 2026-09-23): shown when Search is
  // chosen, not over every list in Browse. Never inside a digression, whose way out is Back.
  showSearchQuery(!digressing && browsePath[0] === 'search');
  $('search-scopes').hidden = digressing || browsePath[0] !== 'search';
  if (browsePath[0] === 'search') {
    if ($('browsesearch').value !== searchBrowser.state.query) $('browsesearch').value = searchBrowser.state.query;
    setUiAttribute($('browsesearch'), 'aria-label', searchInputLabel);
    setUiAttribute($('browsesearch'), 'placeholder', searchInputLabel); renderSearchScopes();
  }
  paintNavigation();
  $('historypager').hidden = true;
  $('historyquery').hidden = browsePath[0] !== 'history';
  if (browsePath[0] === 'history') {
    setUiText($('browsetitle'), uiMessageText('History'));
    const input = $('historysearch');
    if (input.value !== historyBrowser.state.query) input.value = historyBrowser.state.query;
    setUiAttribute(input, 'aria-label', uiMessageText('Search History'));
    setUiAttribute(input, 'placeholder', uiMessageText('Search History'));
    list.setAttribute('aria-busy', String(historyBrowser.state.loading));
  } else list.removeAttribute('aria-busy');

  // **Declared before anything uses it**, because the "From the phone" branch below calls it: a
  // `const` read before its declaration throws when Browse is opened on the phone's list with an
  // index downloaded, and jsdom does not reach that state (`docs/STATUS.md` C37).
  // An icon for the rows that do something -- Random, History, a download -- as the phone's Browse
  // rows have one; rows that are data (a format, an author, a tune) are drawn as the phone draws them.
  const row = (name, count, onclick, icon = null, identity = name) => {
    const li = document.createElement('li');
    li.dataset.browseKey = `folder:${identity}`;
    const label = document.createElement('div');
    label.className = 'bname';
    setUiText(label, name);
    const number = document.createElement('div');
    number.className = 'bcount';
    number.textContent = count == null ? '' : count.toLocaleString();
    li.append(label, number);
    if (icon) li.insertAdjacentHTML('afterbegin', iconSvg(icon));
    li.onclick = onclick ? () => {
      if (browsePath[0] !== 'history') browseScrollView?.remember(li.dataset.browseKey);
      onclick();
    } : null;
    if (onclick) {
      li.tabIndex = 0; li.setAttribute('role', 'button');
      li.onkeydown = (event) => {
        if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); li.click(); }
      };
    }
    list.append(li);
  };
  // A row of the root: its name over one line of what it is, as the phone's DomainRow.
  const domainRow = (name, detail, onclick, icon, identity) => {
    const li = document.createElement('li');
    li.className = 'bdomain';
    li.dataset.browseKey = `domain:${identity}`;
    li.tabIndex = 0;
    li.setAttribute('role', 'button');
    li.onkeydown = (event) => {
      if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); li.click(); }
    };
    const text = document.createElement('div');
    text.className = 'btext';
    const label = document.createElement('div');
    label.className = 'bname';
    setUiText(label, name);
    const meta = document.createElement('div');
    meta.className = 'bmeta';
    setUiText(meta, detail);
    text.append(label, meta);
    li.append(text);
    li.insertAdjacentHTML('afterbegin', iconSvg(icon));
    li.onclick = () => { browseScrollView?.remember(li.dataset.browseKey); onclick(); };
    list.append(li);
  };

  if (sourceBrowseRoute) {
    const route = sourceBrowseRoute;
    if (folderKey) browsedFolder = { key: folderKey, tracks: route.results };
    if (browsePath[0] === 'search') renderSearchRows(list, note, route);
    else if (browsePath[0] === 'history') renderHistoryRows(list, note, route.historyRows ?? route.results.map((track) => ({ ...track, replayable: true })), route.historyTotal, row, route);
    else {
      setUiText($('browsetitle'), browsePath.length >= 3
        ? joinUiText(browsePath[1], ' / ', browsePath[2] || uiMessageText('(no author)')) : route.title);
      note.textContent = route.note;
      route.results.forEach((track, at) => trackRow(list, track, track.meta ?? sourceOf(track.url),
        () => playFromBrowse(route.results, at, 'browse', route), { folder: browsePath[0] === 'search' }));
      nameFilesIn(list); markPlayingIn(list);
    }
    return;
  }

  if (browsePath.length === 0) {
    // **The phone's Browse** (W8): where the music is, then the two ways through it that are not
    // places -- the dice and the record of what played -- then search. No local folders: a browser
    // cannot list a phone's storage, and the page's ways in for those are the pairing code and
    // pasted links.
    setUiText($('browsetitle'), uiMessageText('Browse'));
    domainRow(uiMessageText('Online catalogues'), uiMessageText('Browse the archives — indexed once, then browsable offline'), async () => {
      browsePath = ['catalogues'];
      await renderBrowse();
    }, ICON.cloud, 'catalogues');
    domainRow(uiMessageText('Saved places'), uiMessageText('Author and game folders to return to later.'), openSavedPlaces, ICON.bookmarkFilled, 'saved');
    domainRow(uiMessageText('Random'), uiMessageText('Play something from the indexed catalogues'), enterRandomFromBrowse, ICON.dice, 'random');
    domainRow(uiMessageText('History'), uiMessageText('Tunes you have played, most recent first'), openHistory, ICON.history, 'history');
    domainRow(uiMessageText('Search'), uiMessageText('Across the catalogues this browser holds'), async () => {
      browsePath = ['search'];
      await renderBrowse();
      $('browsesearch').focus();
    }, ICON.search, 'search');
    return;
  }

  if (browsePath[0] === 'saved') {
    setUiText($('browsetitle'), uiMessageText('Saved places'));
    renderSavedPlaces();
    return;
  }

  if (browsePath[0] === 'catalogues') {
    await renderCatalogues(list, note, () => visit === searchAsked);
    return;
  }

  if (browsePath[0] === 'search') {
    if (!searchBrowser.active) { searchBrowser.open(); void refreshSearchAvailability(); return; }
    renderSearchRows(list, note);
    return;
  }

  if (browsePath[0] === 'history') {
    if (!historyBrowser.active) { await historyBrowser.open(); return; }
    const state = historyBrowser.state;
    if (state.loading) { setUiText(note, uiMessageText('Loading History…')); return; }
    if (state.failed) {
      setUiText(note, uiMessageText('Could not load History. Please try again.'));
      row(uiMessageText('Retry'), null, () => historyBrowser.setQuery(state.query), ICON.refresh);
      if (trimQuery(state.query) || state.total) row(uiMessageText('Clear the history'), null, clearHistory, ICON.remove);
      return;
    }
    renderHistoryRows(list, note, state.rows, state.total, row);
    return;
  }

  // `[archive, group, author]`: Modland's groups are formats, ASMA's are its sections.
  const source = browsePath[0];
  if (browsePath.length === 1) {
    $('browsetitle').textContent = archive.sourceName(source);
    const formats = await archive.formats(source);
    if (visit !== searchAsked) return;
    for (const { name, count } of formats) {
      row(name, count, async () => { browsePath = [source, name]; await renderBrowse(); });
    }
    return;
  }

  if (browsePath.length === 2) {
    const format = browsePath[1];
    $('browsetitle').textContent = format;
    const authors = await archive.authors(format, source);
    if (visit !== searchAsked) return;
    for (const { name, count } of authors) {
      row(name || uiMessageText('(no author)'), count, async () => {
        browsePath = [source, format, name];
        await renderBrowse();
      }, null, name);
    }
    return;
  }

  const [, format, author] = browsePath;
  setUiText($('browsetitle'), joinUiText(format, " / ", author || uiMessageText('(no author)')));
  const tracks = resolved?.key && savedPlaceId(resolved.key) === savedPlaceId(key)
    ? resolved.tracks : await archive.tracksIn(format, author, source);
  if (visit !== searchAsked) return;
  if (folderKey) browsedFolder = { key: folderKey, tracks };
  const route = captureBrowseRoute(tracks);
  tracks.forEach((track, i) => {
    // **The whole author is what next and previous walk**, which is what the phone does: a person
    // who opened a folder and pressed a tune meant that folder, not that one file.
    trackRow(list, track, whereOf(track), () => playFromBrowse(tracks, i, 'browse', route), { folder: false });
  });
  nameFilesIn(list); markPlayingIn(list);
  } finally {
    if (visit === searchAsked) {
      applyBrowseFilter();
      syncBrowseSelection();
      const loading = !sourceBrowseRoute && (browsePath[0] === 'history' ? historyBrowser.state.loading
        : browsePath[0] === 'search' ? searchBrowser.state.loading : false);
      browseScrollView?.finish(scrollVisit, { loading });
      refreshFolderPrefetch();
    }
  }
}

/**
 * One tune in a Browse list: pressed, it plays; beside it, **Add** and the tune's menu -- the phone's
 * `BrowseTrackRow`, where finding out what something is comes before deciding to keep it.
 *
 * Add goes to the playlist that is showing (or waiting under a session) and waits for Save there.
 * "From the phone" is never written to, so with it showing Add asks which playlist instead.
 */
function trackRow(list, track, meta, onplay, { folder = true } = {}) {
  const li = document.createElement('li');
  li.className = 'btrack';
  li.dataset.url = track.url;
  const owner = browseSelectionOwner();
  const text = document.createElement('div');
  text.className = 'btext'; text.tabIndex = 0; text.setAttribute('role', 'button');
  const name = document.createElement('div');
  name.className = 'bname';
  name.textContent = titleOf(track);
  const length = lengthNode(track);
  text.append(name);
  const where = document.createElement('div');
  where.className = 'bmeta';
  text.append(where);
  const historyOrigin = browsePath[0] === 'history';
  const shown = () => historyOrigin ? track : displayTrack(track);
  const add = document.createElement('button');
  add.className = 'badd';
  const paintAdd = () => {
    const there = workspace.editor.id !== PHONE && showingHas(track.url);
    add.disabled = there;
    add.innerHTML = iconSvg(there ? ICON.check : ICON.playlistAdd);
    add.append(makeUiText(add.ownerDocument, there ? uiMessageText('Added') : uiMessageText('Add')));
    const into = workspace.editor.name;
    setUiAttribute(add, 'title', there ? uiMessageText('Already in {name}', { name: into })
      : workspace.editor.id === PHONE ? uiMessageText('Add to one of your playlists') : uiMessageText('Add to {name}', { name: into }));
  };
  paintAdd();
  li.repaintAdd = paintAdd;
  add.onclick = (event) => {
    event.stopPropagation();
    if (workspace.editor.id === PHONE) { openAddTo([plain(shown())], { browse: true }); return; }
    addToShowing([shown()]);
    paintAdd();
  };
  const more = document.createElement('button');
  more.className = 'bmore';
  more.innerHTML = iconSvg(ICON.more);
  setUiAttribute(more, 'aria-label', uiMessageText('More for {name}', { name: track.name }));
  more.onclick = (event) => {
    event.stopPropagation();
    openBrowseMenu(track, more, folder, shown, owner);
  };
  li.repaintTitle = () => {
    const display = shown(), title = titleOf(display);
    writeTitle(name, track, title);
    const source = li.line ?? meta ?? '';
    setUiText(where, source);
    where.hidden = !String(source);
    length.repaint();
    setUiAttribute(more, 'aria-label', uiMessageText('More for {name}', { name: title }));
  };
  li.repaintTitle();
  li.append(browseLeading(track.url), text, length, add, more);
  li.onclick = () => {
    if (!browseSelection.accepts(owner, track.url)) return;
    if (browseSelection.active) browseSelection.toggle(owner, track.url);
    else onplay();
  };
  text.onkeydown = (event) => {
    if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); li.click(); }
    if (event.key === 'ContextMenu' || event.key === 'F10' && event.shiftKey) {
      event.preventDefault(); event.stopPropagation();
      if (!browseSelection.active) openBrowseMenu(track, more, folder, shown, owner);
    }
  };
  li.oncontextmenu = (event) => {
    event.preventDefault(); if (!browseSelection.active) openBrowseMenu(track, more, folder, shown, owner);
  };
  list.append(li);
  requestHistoryPresentation();
  const dispose = bindTrackGestures(li, { onAdd: () => enqueueTrack(shown(), historyOrigin),
    onLongPress: () => browseSelection.start(owner, track.url),
    canSwipe: () => !browseSelection.active,
    canLongPress: () => browseSelection.accepts(owner, track.url),
    icon: (kind) => iconSvg(ICON[kind]), addLabel: uiMessageText('Add to queue') });
  li._selectionRow = { owner, track, node: li, add, more, shown, text, dispose };
}

/** A Browse tune's menu: the phone's, less sharing, which a page does as saving and copying. */
function openBrowseMenu(track, anchor, folder, shown = () => displayTrack(track), owner = browseSelectionOwner()) {
  const historyOrigin = browsePath[0] === 'history';
  const items = [
    [uiMessageText('Select'), () => browseSelection.start(owner, track.url), browseSelection.accepts(owner, track.url), ICON.check],
    [uiMessageText('Add to another playlist'), () => openAddTo([plain(shown())], { browse: true }), true, ICON.playlistAdd],
    [uiMessageText('Add to queue'), () => enqueueTrack(shown(), historyOrigin), true, ICON.playlistAdd],
    [uiMessageText('Information'), () => informAbout(shown()), true, ICON.info],
  ];
  // Where the tune lives, and what else is there. Pointless from inside that very folder.
  if (folder && authorFolderOf(track)) {
    items.push([uiMessageText('More from this author'), () => showAuthorFolder(track), true, ICON.folder]);
  }
  items.push(shareEntry(shown, anchor, () => openBrowseMenu(track, anchor, folder, shown, owner)));
  showMenu(items, anchor);
}

/** Browse → History. */
async function openHistory() {
  forgetHistoryPositions();
  browsePath = ['history']; sourceBrowseRoute = null;
  $('browselist').scrollTop = 0;
  await historyBrowser.open();
}

$('history-newer').onclick = () => turnHistory(-1);
$('history-older').onclick = () => turnHistory(1);
async function turnHistory(delta) {
  if (!historyBrowser.active || historyBrowser.state.loading) return;
  sourceBrowseRoute = null;
  await historyBrowser.turn(historyBrowser.state.page + delta);
}

/**
 * Plays a tune found by browsing, **without touching the playlist**. The list it came from is
 * what next and previous walk while you are in it; Browse stays open so the next tune
 * can be tried, and Add is how anything gets kept. The phone's `playFromResults`.
 */
function playFromBrowse(tracks, at, kind = 'browse', route = captureBrowseRoute(tracks)) {
  openAway(tracks.map((track) => ({ ...plain(track), ...(track.data ? { data: track.data, companions: track.companions } : {}) })), at, kind, route);
}

/**
 * Why a stored index should be downloaded again, or nothing if it need not be.
 *
 * An index is filtered by the list and the decoders it was built with, so one built by another set
 * holds the wrong rows and looks current -- the phone learnt this by losing 60,572 C64 tunes. One
 * built before the page filtered at all has no `total`, and holds a third this browser cannot open.
 */
async function staleSentence(held) {
  if (!held?.tracks) return '';
  const table = await formatsReady().catch(() => null);
  // **Only an index from before step 0 can be stale this way.** One written since holds every row
  // the archive lists, so a format added later is answered from what is already stored — there is
  // nothing to fetch and nothing to say.
  const partial = !held.complete;
  const moved = held.total === undefined
    || (table && engineFingerprint && held.fingerprint !== archive.indexFingerprint(engineFingerprint, table));
  return partial && moved
    ? uiMessageText('This index was built for a different set of formats than this page now plays, and was built before indexes kept everything. Downloading it again (5.76 MB) is the last time that will be needed: what it stores then no longer depends on which formats this build can open.')
    : '';
}

/**
 * How much of Modland this browser holds, and why the rest is not here, in one sentence.
 *
 * Said out loud in Browse and in search, which is the condition on which leaving anything out of
 * the index is acceptable at all. Silent for an index that predates the counts.
 */
function holding({ tracks, total, complete } = {}) {
  if (!total || !tracks) return '';
  const rest = total - tracks;
  if (rest <= 0) return uiMessageText("This browser holds all {total} of Modland's tunes.", { total: total.toLocaleString() });
  // **"Holds" and "offers" became different numbers** at `docs/ROADMAP_FORMATS.md` step 0: the
  // index keeps the whole archive and the page offers what it can open. Said that way round
  // because it is the useful half — a format arriving later needs no download, and the sentence
  // should not imply one.
  const numbers = { total: total.toLocaleString(), tracks: tracks.toLocaleString(), rest: rest.toLocaleString() };
  return complete
    ? uiMessageText("This browser holds all {total} of Modland's tunes and can play {tracks} of them. The other {rest} are in formats it cannot open yet — they are already here if it learns one.", numbers)
    : uiMessageText("This browser holds {tracks} of Modland's {total} tunes. The other {rest} are in formats it cannot open.", numbers);
}

/** Download-only setup waits may be cancelled without stopping the shared live engine. */
async function downloadFormatPolicy({ signal } = {}) {
  if (!engineReady) { await waitForDownload(start(), signal); await waitForDownload(whenEngineReady(), signal); }
  const table = await waitForDownload(formatsReady(), signal);
  await waitForDownload(indexReconsideration, signal);
  checkDownload(signal);
  return { fingerprint: archive.indexFingerprint(engineFingerprint, table), isPlayable: archive.playable(table, absentHere()) };
}

function reportDownloads(result) {
  const done = result.rows.filter((row) => row.status === 'done').length;
  const failed = result.rows.filter((row) => row.status === 'failed');
  const pending = result.rows.length - done - failed.length;
  const summary = result.phase === 'stopped'
    ? uiMessageText('Downloads stopped: {done} completed, {pending} unfinished.', { done, pending: pending + failed.length })
    : failed.length || pending
      ? uiMessageText('Downloads finished: {done} completed, {failed} failed, {pending} unfinished.', { done, failed: failed.length, pending })
      : uiPluralText(done, 'Downloaded {count} dataset.', 'Downloaded {count} datasets.', { count: done });
  showNote(failed.length ? joinUiText(summary, ' ', downloadStepLabel(failed[0].id), ': ', failed[0].error.message) : summary);
}

async function runSelectedDownloads(selected, { retry = false } = {}) {
  const job = retry ? libraryDownloads.retry() : libraryDownloads.start(selected);
  if (!job) { showNote(uiMessageText('Downloads are already running, or nothing is selected.')); return; }
  const result = await job;
  if (!libraryDownloads.running && !$('downloads').hidden) await dismissDownloadPicker();
  reportDownloads(result);
}

const individualDownloadGroups = new Set();
async function runIndividualDownloads(group, ids, { dependent = false } = {}) {
  if (individualDownloadGroups.has(group)) { showNote(uiMessageText('Already downloading')); return; }
  individualDownloadGroups.add(group);
  try {
    const rows = [];
    for (const id of ids) {
      const { completion, ...result } = await libraryDownloads.executeStep(id);
      rows.push({ id, ...result });
      if (dependent && result.status !== 'done') break;
    }
    reportDownloads({ phase: 'finished', rows });
  } finally { individualDownloadGroups.delete(group); }
}

async function downloadIndex() { return runIndividualDownloads('modland', ['modland', 'favourites'], { dependent: true }); }
async function downloadAsmaArchive() {
  if (deletingCatalogues.has('asma')) { showNote(uiMessageText('ASMA is being deleted. Try again.')); return; }
  return runIndividualDownloads('asma', ['asma']);
}
async function downloadSongMetadata() { return runIndividualDownloads('songmetadata', ['songlengths', 'trackmetadata']); }

let downloadPickerAsked = 0;
async function openDownloadPicker(opener) {
  const asked = ++downloadPickerAsked, visit = panelVisit;
  try {
    const [modland, asma, lengths, credits] = await Promise.all([archive.meta('modland'), archive.meta('asma'),
      archive.songLengthsMeta(), archive.songMetadataMeta()]);
    if (asked !== downloadPickerAsked || visit !== panelVisit) return;
    downloadPicker.selectMissing({ modland: !!modland?.tracks, asma: !!asma?.tracks,
      songmetadata: !!(lengths?.tunes && credits?.tunes) });
    downloadPickerReturn = { view: $('browse').hidden ? null : 'browse', opener };
    showPanel('downloads');
    $('downloads').querySelector('input:not(:disabled),button:not(:disabled)')?.focus();
  } catch (error) { showProblem(uiMessageText('Could not read downloaded data: {reason}', { reason: error.message })); }
}

async function dismissDownloadPicker() {
  if ($('downloads').hidden) return;
  const origin = downloadPickerReturn;
  showPanel(origin?.view ?? null);
  const visit = panelVisit;
  if (origin?.view === 'browse') await renderBrowse();
  if (visit === panelVisit && origin?.opener?.isConnected && !origin.opener.closest('[hidden]'))
    origin.opener.focus({ preventScroll: true });
}

function reflectDownloadBusy(keys) {
  downloading.clear();
  for (const id of keys) {
    downloading.add(id === 'favourites' ? 'modland-favourites' : id);
    if (id === 'songlengths' || id === 'trackmetadata') downloading.add(SONG_METADATA);
  }
  requestRandomFilterRefresh();
  void redrawCatalogues();
}

// --- the catalogues, as the phone draws them (W8) ------------------------------------------------

/** The key the grouped "Song metadata" download runs under, beside the catalogues' own names. */
const SONG_METADATA = 'song-metadata';

/** What is downloading now, by key: a catalogue's name, or `SONG_METADATA`. */
const downloading = new Set();

/** Redraws the catalogues if they are on screen; the list stays, only its rows change. */
async function redrawCatalogues() {
  if (!$('browse').hidden && browsePath[0] === 'catalogues') await renderBrowse();
}

/**
 * Whether a downloadable set is here, as the row's first mark: a tick in a disc, in the accent
 * colour, or a dimmed cloud. Shape, colour and the line under it all say the same thing, so none of
 * them carries it alone -- the phone's `HeldIcon`.
 */
function heldMark(held) {
  const span = document.createElement('span');
  span.className = held ? 'bheld yes' : 'bheld';
  span.innerHTML = iconSvg(held ? ICON.downloaded : ICON.cloud);
  return span;
}

/**
 * The one button of a downloadable row, drawn as what it will do: **Download** when the set is not
 * here, **Refresh** when it is -- two marks, because one arrow for both made one button look like
 * two offers merged. While it runs, a spinner and what it is doing, in the button's place.
 */
function downloadButton(key, held, label, onclick) {
  if (downloading.has(key)) {
    const busy = document.createElement('span');
    busy.className = 'bbusy';
    // **The button's own box, and nothing else in it** (the owner, 2026-09-23): a spinner with a
    // word under it was twice the button's width, so the row's text narrowed and rewrapped the
    // moment a download started. The word is for a screen reader now.
    busy.innerHTML = '<span class="spinner" aria-hidden="true"></span>';
    busy.setAttribute('role', 'status');
    setUiAttribute(busy, 'aria-label', uiMessageText('indexing…'));
    return busy;
  }
  const button = document.createElement('button');
  button.className = 'bdl';
  button.innerHTML = iconSvg(held ? ICON.refresh : ICON.download);
  setUiAttribute(button, 'aria-label', label);
  setUiAttribute(button, 'title', label);
  button.onclick = (event) => { event.stopPropagation(); onclick(); };
  return button;
}

/** A row that may be downloaded: the held mark, a name over its detail, and its one button. */
function heldRow(list, { name, detail, warning = '', held, key, label, ondownload, onopen = null }) {
  const li = document.createElement('li');
  li.className = 'bheldrow';
  li.dataset.browseKey = `catalogue:${key}`;
  const text = document.createElement('div');
  text.className = 'btext';
  const title = document.createElement('div');
  title.className = 'bname';
  setUiText(title, name);
  text.append(title);
  // **Nothing drawn before it is known** (the phone's C74): a detail of null is "not read yet".
  if (detail != null) {
    const meta = document.createElement('div');
    meta.className = 'bmeta';
    setUiText(meta, detail);
    text.append(meta);
  }
  if (warning) {
    const warn = document.createElement('div');
    warn.className = 'bmeta bwarn';
    setUiText(warn, warning);
    text.append(warn);
  }
  li.append(heldMark(held), text, downloadButton(key, held, label, ondownload));
  // Only openable once it is here: an empty catalogue opened teaches nothing about why.
  if (onopen) {
    li.onclick = () => { browseScrollView?.remember(li.dataset.browseKey); onopen(); };
    text.tabIndex = 0; text.setAttribute('role', 'button');
    text.onkeydown = (event) => {
      if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); li.click(); }
    };
  } else li.classList.add('closed');
  list.append(li);
  return li;
}

async function renderCatalogues(list, note, canRender = () => true) {
  setUiText($('browsetitle'), uiMessageText('Online catalogues'));
  // Everything is read first, then drawn at once: no row appears and then changes its mind.
  const held = {};
  for (const source of archive.sources()) held[source] = await archive.meta(source);
  const lengths = await archive.songLengthsMeta();
  const metadata = await archive.songMetadataMeta();
  // Read before anything is drawn too, so no row waits in the middle of the list for it.
  const stale = await staleSentence(held.modland);
  await offlineAsma.refresh();
  if (browsePath[0] !== 'catalogues' || !canRender()) return;
  // Built aside and put in place at once: the list is never seen empty or half drawn.
  const rows = document.createDocumentFragment();

  const sizes = { modland: '5.76 MB' };
  const about = {
    modland: uiMessageText('Modland is half a million tunes; its index is kept in this browser, and browsing is then offline.'),
    asma: uiMessageText('ASMA is Atari 8-bit music. Download its full archive (about 20 MB) to browse and play offline.'),
  };
  const said = joinUiText(...[
    held.modland?.tracks ? holding(held.modland) : about.modland,
    held.asma?.tracks ? '' : about.asma,
  ].filter(Boolean).flatMap((text, index) => index ? [' ', text] : [text]));

  for (const source of archive.sources()) {
    const here = held[source];
    const name = archive.sourceName(source);
    const catalogueRow = heldRow(rows, {
      name,
      detail: here?.tracks ? uiPluralText(here.tracks, '{count} tune', '{count} tunes', { count: here.tracks.toLocaleString() })
        : uiMessageText('Not indexed yet — tap the arrow to download its index ({size})', { size: sizes[source] ?? uiMessageText('a download') }),
      warning: source === 'modland' ? stale : '',
      held: !!here?.tracks,
      key: source,
      label: source === 'asma' ? asmaView.label()
        : here?.tracks ? uiMessageText('Update the index for {name}', { name }) : uiMessageText('Download the index for {name}', { name }),
      ondownload: source === 'asma' ? downloadAsmaArchive : downloadIndex,
      onopen: here?.tracks ? async () => { browsePath = [source]; await renderBrowse(); } : null,
    });
    if (source === 'asma') asmaView.catalogue(catalogueRow, here);
  }

  // **One row for what files cannot say about themselves** (the phone's A52 D1): the SID lengths
  // and songdb's metadata, one tick for both. No replay routines row: neither sc68's nor UADE's can
  // reach a browser (`docs/PLAN_WEB_PARITY.md`).
  const complete = !!(lengths?.tunes && metadata?.tunes);
  const group = heldRow(rows, {
    name: uiMessageText('Song metadata'),
    detail: complete
      ? uiPluralText(lengths.tunes + metadata.tunes, '{count} tune', '{count} tunes', { count: (lengths.tunes + metadata.tunes).toLocaleString() })
      : uiMessageText('Not downloaded — no lengths, authors or years (5.2 + 14.8 MB)'),
    held: complete,
    key: SONG_METADATA,
    label: complete ? uiMessageText('Update the song metadata') : uiMessageText('Download the song metadata'),
    ondownload: downloadSongMetadata,
  });
  group.classList.add('groupstart');
  // A note that says the same thing is left alone rather than rewritten.
  setUiText(note, said);
  list.replaceChildren(rows);
}

/** Explicit submission; the model retains producing results independently of pending edits. */
async function runSearch(query) {
  submittedSearchQuery = query; sourceBrowseRoute = null;
  browsePath = ['search'];
  return searchBrowser.submit(query);
}

function renderSearchRows(list, note, savedRoute = null) {
  setUiText($('browsetitle'), uiMessageText('Search'));
  const state = searchBrowser.state;
  list.setAttribute('aria-busy', String(state.loading));
  if (!state.result || state.loading || state.failed) { list.replaceChildren(); renderedSearchResult = null; }
  if (state.loading) { setUiText(note, uiMessageText('searching…')); return; }
  if (state.failed) { setUiText(note, uiMessageText('could not search: {reason}', { reason: state.failed.message })); return; }
  const result = state.result;
  if (!result) { setUiText(note, uiMessageText('Press Search or Enter to search.')); return; }
  if (renderedSearchResult !== result) {
    list.replaceChildren();
    const tracks = result.tracks.filter((track) => !track.local);
    const summary = Object.freeze({ catalogueMatches: result.catalogueMatches, playlistCapped: result.playlistCapped,
      held: result.held, fallbackNote: result.fallbackNote });
    const route = savedRoute ?? captureBrowseRoute(result.tracks, { query: result.query, searchScope: result.scope, searchSummary: summary });
    for (const track of result.tracks) {
      if (!track.local) trackRow(list, track, track.meta ?? sourceOf(track.url),
        () => playFromBrowse(tracks, tracks.indexOf(track), 'browse', route));
      else {
        const row = document.createElement('li'); row.className = 'gone'; row.dataset.url = track.url;
        const title = document.createElement('div'); title.className = 'bname'; title.textContent = track.name;
        const reason = document.createElement('div'); reason.className = 'bmeta';
        setUiText(reason, uiMessageText("Played from the phone's copy — the page does not keep those"));
        row.append(title, reason); list.append(row);
      }
    }
    renderedSearchResult = result;
  }
  for (const row of list.children) { row.repaintAdd?.(); row.repaintTitle?.(); }
  nameFilesIn(list); markPlayingIn(list); requestHistoryPresentation();
  let description = result.fallbackNote ?? (result.tracks.length
    ? uiPluralText(result.tracks.length, '{n} matching track.', '{n} matching tracks.') : uiMessageText('No tracks match this search.'));
  const sources = [...(searchesPlaylists(result.scope) ? [uiMessageText('Saved playlists')] : []), ...result.held.map(({ source }) => archive.sourceName(source))];
  if (sources.length) description = joinUiText(description, ' ', uiMessageText('Searched: {sources}.', {
    sources: joinUiText(...sources.flatMap((value, index) => index ? [', ', value] : [value])) }));
  if (result.catalogueMatches) description = joinUiText(description, ' ', uiMessageText('{n} catalogue entries match; showing up to 2000.', { n: result.catalogueMatches.toLocaleString() }));
  if (result.playlistCapped) description = joinUiText(description, ' ', uiMessageText('Showing up to 2000 saved tracks. Narrow the search for more.'));
  if (!result.held.length && state.scope.kind === 'online') description = joinUiText(description, ' ', uiMessageText('No catalogue index is held. Download one in Online catalogues.'));
  if (searchBrowser.staleAnswer) description = joinUiText(description, ' ', uiMessageText('Filters changed. Press Search to update the results.'));
  setUiText(note, description);
}

/** Browse from the bar opens at its top, wherever it was left. */
async function openBrowseAt(path) {
  browseScrollView?.reset();
  browsePath = path;
  browseFromSource = false; sourceBrowseRoute = null;
  jumpedTo = null; savedParentKey = null;
  showPanel('browse');
  await renderBrowse();
}
$('tab-browse').onclick = () => openBrowseAt([]);
$('nav-search').onclick = async () => { await openBrowseAt(['search']); $('browsesearch').focus({ preventScroll: true }); };
$('nav-random').onclick = () => { if (randomView && $('browse').hidden && $('playback-panel').hidden) showPanel(null); else enterRandomFromBrowse(); };
$('nav-playlist').onclick = returnToPlaylist;
/** The sheet lies over whatever is on screen and changes nothing under it. */
$('nav-more').onclick = () => {
  playlistSearch?.close({ restoreFocus: false }); closeRowMenu();
  $('more').hidden = false; $('tab-pair').focus({ preventScroll: true });
};
/** Settings, Pair and Paste are opened over a place and are left for it, Browse included. */
let sheetOverBrowse = false;
function openOverPlace(which) {
  sheetOverBrowse = !$('browse').hidden || queueUnderlying === 'browse';
  showPanel(which, { preserveBrowse: sheetOverBrowse });
}
function leaveSheet() {
  const back = sheetOverBrowse; sheetOverBrowse = false;
  if (back) showPanel('browse'); else showPanel(null);
}
$('browseback').onclick = async () => {
  if (browseSelection.active) { browseSelection.clear(); return; }
  // Search before the level, as the phone's Back does.
  if (closeBrowseFilter()) return;
  if (!browsePath.length) { returnToPlaylist(); return; }
  if (browsePath[0] === 'history') {
    sourceBrowseRoute = null; browsePath = [];
    await renderBrowse(); return;
  }
  if (savedParentKey) { await openSavedPlaces(); return; }
  if (browsePath[0] === 'saved') {
    savedPlaces.cancelOpening(); browsePath = []; sourceBrowseRoute = null;
    await renderBrowse(); return;
  }
  if (browsePath[0] === 'search') {
    if (searchBrowser.state.scope.kind !== 'everywhere') {
      sourceBrowseRoute = null; searchBrowser.setScope(searchScope(), { rerun: false }); return;
    }
    // Native BrowseWorkflow leaves an Everywhere search without destroying its query/results.
    clearTimeout(searchTimer);
    sourceBrowseRoute = null;
    browsePath = [];
    jumpedTo = null;
    await renderBrowse();
    return;
  }
  // Out of a search, back to where it was typed; otherwise one level up. **Except above the folder
  // a digression came from** (`docs/BACKLOG.md` A41): there the way back is the dice, not the
  // archive, which is what "one level of digression" means.
  if (
    !browseFromSource && away?.dice && arrivedByJump()
  ) {
    showPanel(null);
    return;
  } else if (arrivedByJump()) {
    // Out of Browse in one press, wherever the jump was made from (W-D4 a, as the phone does).
    jumpedTo = null;
    showPanel(null);
    return;
  } else browsePath = browsePath.slice(0, -1);
  jumpedTo = null;
  await renderBrowse();
};
$('browsefilter-open').onclick = () => {
  const level = browseFilterLevel();
  if (level == null) return;
  browseFilters.open(level);
  applyBrowseFilter(); syncBrowseSelection();
  $('browsefilter-input').focus({ preventScroll: true });
};
$('browsefilter-input').addEventListener('input', () => {
  const level = browseFilterLevel();
  if (level == null) return;
  browseFilters.change(level, $('browsefilter-input').value);
  $('browselist').scrollTop = 0;
  applyBrowseFilter(); syncBrowseSelection();
});
$('browsefilter-clear').onclick = () => {
  $('browsefilter-input').value = '';
  $('browsefilter-input').dispatchEvent(new Event('input'));
  $('browsefilter-input').focus({ preventScroll: true });
};
$('browsefilter-form').addEventListener('submit', (event) => { event.preventDefault(); $('browsefilter-input').blur(); });
// Escape: the keyboard first, then Search -- after the selection, whose handler runs before this one.
addEventListener('keydown', (event) => {
  if (event.key !== 'Escape' || $('browse').hidden || browseSelection.active) return;
  // Whatever is open over Browse answers Escape first: a row's menu, the queue, a question.
  if (!$('menu').hidden || !$('playback-panel').hidden || !$('unsaved').hidden) return;
  const input = $('browsefilter-input');
  if (document.activeElement === input) { event.preventDefault(); event.stopImmediatePropagation(); input.blur(); return; }
  if (closeBrowseFilter()) { event.preventDefault(); event.stopImmediatePropagation(); }
}, true);

playlistSearch = new PlaylistSearchView({
  root: document.querySelector('.app'), heading: $('playlist-heading'), input: $('playlist-search-input'),
  opener: $('playlist-search-open'), closer: $('playlist-search-close'), clear: $('playlist-search-clear'),
  chooser: $('playlist-chooser'), form: $('playlist-search-form'), list: $('queue'),
  viewport: document.querySelector('main'), empty: $('playlist-search-empty'), changed: render,
  handlesBack: () => $('menu').hidden && !selected.size,
});

$('playlistchip').onclick = () => {
  renderPlaylists();
  showPanel($('playlists').hidden ? 'playlists' : null);
};

/**
 * Makes an empty playlist and switches to it. Answers whether one was made.
 *
 * Kept apart from the sheet's button that calls it, so "what a new playlist is" has one home.
 */
async function newPlaylist() {
  if (!(await settleUnsaved())) return false;
  const name = prompt(t('Call it what?'), t('New playlist'));
  if (!name) return false;
  const asked = ++editorAsked;
  const id = `p${Date.now().toString(36)}`;
  try { await playlists.save({ id, name, tracks: [], index: 0 }); }
  catch (error) {
    showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message }));
    return false;
  }
  if (asked !== editorAsked) return false;
  await switchTo(id);
  status(uiMessageText('{name} — empty. Browse for something to put in it.', { name }));
  return true;
}

$('newlist').onclick = async () => { if (await newPlaylist()) renderPlaylists(); };

$('saveas').onclick = async () => {
  if (!visibleTracks().length) { status(uiMessageText('there is nothing in the queue to save')); return; }
  if (!(await settleUnsaved())) return;
  const name = prompt(t('Call it what?'), t('My playlist'));
  if (!name) return;
  const runtimeTracks = visibleTracks();
  const tracks = runtimeTracks.map(plain);
  const at = Math.max(visibleIndex(), 0);
  const asked = ++editorAsked;
  const id = `p${Date.now().toString(36)}`;
  try { await playlists.save({ id, name, tracks, index: at }); }
  catch (error) {
    showProblem(uiMessageText('could not save the playlist: {reason}', { reason: error.message }));
    return;
  }
  retainPlaylistTracks(runtimeTracks);
  if (asked !== editorAsked) return;
  await switchTo(id);
  renderPlaylists();
  status(uiMessageText('Saved as {name}', { name }));
};

$('nowcard').onclick = () => {
  const opening = $('nowplaying').hidden;
  if (opening) renderCurrentNowPlaying();
  showPanel(opening ? 'nowplaying' : null);
};
$('nowcard').onkeydown = (event) => {
  if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) {
    event.preventDefault(); event.stopPropagation(); $('nowcard').click();
  }
};
// Keeping what is playing, without leaving what it is playing from — the phone's `keepTransient`.
$('nowkeep').onclick = (event) => {
  event.stopPropagation();
  const entry = currentTrack();
  if (entry && !heartBurst && addToShowing([plain(entry)])) burstHeart();
  paintHeart();
};
$('tab-settings').onclick = async () => {
  const opening = $('settings').hidden;
  if (!opening) { leaveSheet(); return; }
  await renderSettings(); await pointSourceAtBuild();
  openOverPlace('settings');
};
$('open-sources').onclick = () => renderSources().then(() => showPanel('legal'));
$('open-notices').onclick = () => renderLicences().then(() => showPanel('legal'));
$('open-privacy').onclick = () => renderPrivacy().then(() => showPanel('legal'));
$('pair-privacy').onclick = () => renderPrivacy().then(() => showPanel('legal'));
$('tab-pair').onclick = () => openOverPlace('pair');
$('tab-paste').onclick = () => openOverPlace('paste');

// A dialog closes on its own button, on the scrim behind it, and on Escape. All three, because
// people reach for all three and a dialog that only answers one of them feels stuck.
for (const overlay of document.querySelectorAll('.overlay')) {
  overlay.addEventListener('click', (event) => {
    if (event.target === overlay || event.target.closest?.('[data-close]')) {
      if (overlay.id === 'unsaved') answerUnsaved(false);
      else if (overlay.id === 'downloads') void dismissDownloadPicker();
      else if (overlay.id === 'more') $('more').hidden = true;
      else if (overlay.id === 'addto') closeAddTo(); else leaveSheet();
    }
  });
}
addEventListener('keydown', (event) => {
  if (event.key !== 'Escape') return;
  if (!$('unsaved').hidden) { answerUnsaved(false); return; }
  if (!$('more').hidden) { $('more').hidden = true; $('nav-more').focus({ preventScroll: true }); return; }
  if (!$('downloads').hidden) { void dismissDownloadPicker(); return; }
  if (!$('playback-panel').hidden) { closePlaybackQueue({ focus: true }); return; }
  if (!$('addto').hidden) closeAddTo(); else leaveSheet();
});

$('load').onclick = () => {
  const urls = $('urls').value.split('\n').map((s) => s.trim()).filter(Boolean);
  if (!urls.length) { showPanel(null); return; }
  // **"From the phone" is not written into**, and pasting writes into the playlist that is
  // showing, and the next handoff replaces "From the phone" wholesale -- so the paste would be
  // thrown away, silently, and until then the screen would show a queue the phone does not have.
  // The same holds for every function that writes into the showing list.
  if (workspace.editor.id === PHONE) {
    setUiText($('pastenote'), uiMessageText('This would replace what the phone sent. Switch to one of your own playlists first, or make an empty one — the name at the top left opens them.'));
    return;
  }
  $('pastenote').textContent = '';
  changeEditorTracks(urls.map(entryFor));
  render();
  showPanel(null);
};
/** Explicit intents are shared by page/keyboard/system controls, never synthetic clicks. */
async function playPlayback() {
  if (playing && audioRunning() || playResuming) return;
  const intent = wantPlayback(true);
  systemStopped = false; playResuming = true;
  try {
    if (firstTouch) await firstTouch({ target: document.body });
    if (intent !== playIntent || !playWanted || playing && audioRunning()) return;
    // Play while loading is idempotent. Pause/Stop, rather than a second Play, cancels it.
    if (loading || drawing) return;
    if (workspace.context.source.kind === 'none' && schedule.consumed && schedule.pending.length) return nextFile();
    if (!$('seek').dataset.opened) {
      if (currentTrack()) { schedule = schedule.resumeCurrent(); return openActualTrack(currentTrack()); }
      if (schedule.pending.length || random) return nextFile();
      const at = workspace.context.visibleIndices.find((i) => !queue[i].local);
      if (at != null) return activateContext(workspace.context.jump(at), 'append');
      return;
    }
    await start();
    if (context.state !== 'running') await context.resume();
    if (intent !== playIntent || !playWanted) return;
    if (context.state !== 'running') { waitForTouch(); return; }
    if (finished) {
      finished = false;
      endedByClock = false;
      beginListeningAgain();
      node?.port.postMessage({ type: 'rewind' });
    } else node?.port.postMessage({ type: 'play' });
    setPlaying(true);
  } catch (error) {
    if (intent !== playIntent) return;
    setPlaying(false);
    setUiText($('error'), uiMessageText('could not start audio: {reason}', { reason: error.message }));
  } finally {
    if (intent === playIntent) playResuming = false;
    publishToSystem();
  }
}

function pausePlayback() {
  wantPlayback(false);
  if (loading || drawing) {
    ++scheduleIntent; drawing = false;
    stopForLeaving();
    setUiText($('sub'), uiMessageText('stopped'));
    status(uiMessageText('Stopped loading.'));
  } else node?.port.postMessage({ type: 'pause' });
  setPlaying(false);
}

function stopPlayback() {
  pausePlayback();
  systemStopped = true;
  publishToSystem();
}

function togglePlayback() {
  if (firstTouch) return playPlayback();
  if (playing || playWanted && (loading || drawing || playResuming)) return pausePlayback();
  if (loading || drawing) return pausePlayback();
  return playPlayback();
}

$('playpause').onclick = togglePlayback;

/*
  The transport, and **the phone is the specification** — both halves of it, which this did not have.

  Short press: with "play every tune in this file" on, the tunes inside are walked before the queue
  moves, forwards *and backwards*. `previous` did not do that at all, so on a `.sndh` back left the
  file (`docs/STATUS.md` C31).

  Long press: **past the file**, to the next or previous one, whatever is left inside this one. This
  page had it the other way round — a long press stepped *within* the file — which is the opposite
  of `ui/PlayerDock.kt`, where the long click is `onNextFile` and `onPreviousFile`. A transport whose
  gestures mean opposite things on the two screens is worse than one that is missing them.
*/

/** Whether there is another tune inside the open file, ahead or behind. */
const selectedSubsong = () => subsongPending?.index ?? currentSubsong;
const hasNextSubsong = () => selectedSubsong() + 1 < subsongCount;
const hasPreviousSubsong = () => selectedSubsong() > 0;

async function goToSubsong(index) {
  if (!node || loading || $('seek').dataset.opened !== '1' || !Number.isInteger(index)
    || index < 0 || index >= subsongCount || subsongPending?.index === index && playWanted) return;
  sampleListening();
  seekLanded(); seeking = false;
  const previousWanted = playWanted;
  const pending = { index, previousWanted, intent: wantPlayback(true) };
  subsongPending = pending;
  systemStopped = false;
  allowSeeking(); setPlaying(playing);
  status(uiMessageText('Tune {n} of {count}', { n: index + 1, count: subsongCount }));
  // With normalization on, the tune is measured first and selected with its profile, silent in
  // between -- the phone's order. Selecting first played it at the fallback gain and raised it
  // after three seconds. Play or pause pressed meanwhile is what the selection carries.
  let measured = null;
  if (playbackNormalization.enabled) {
    const asked = playAsked;
    node.port.postMessage({ type: 'hold' });
    measured = await playbackNormalization.subsongProfile(index);
    if (subsongPending !== pending || asked !== playAsked || !node) return;
  }
  node.port.postMessage({ type: 'subsong', index, selectionId: pending.intent, play: playWanted,
    profile: measured?.profile ?? null, width: measured?.width });
}

/** The next file, past whatever is left inside this one. What a long press means. */
function nextFile() {
  if (drawing) return;
  executeStep(playableStep(schedule.next(workspace.context), true));
}

function previousFile() {
  executeStep(playableStep(schedule.previous(workspace.context), false));
}

bindRandomDice($('random-dice'), { onReroll: () => rerollRandom(), canReroll: () => !!randomView && !$('queue').closest('main').hidden });
$('random-filter').onclick = () => {
  $('randomfilter').hidden = !$('randomfilter').hidden;
  renderRandomFilters();
  requestRandomFilterRefresh();
};
$('snackundo').onclick = () => undoAction?.();
$('tab-save').onclick = () => saveEdits();
$('sel-add').onclick = () => !$('browse').hidden
  ? openAddTo(browseSelection.take(), { browse: true }) : openAddTo();
$('sel-add-current').onclick = () => {
  if ($('browse').hidden || workspace.editor.id === PHONE) return;
  addToShowing(browseSelection.take());
};
// Share for the whole selection (B59): the phone's menu -- the files, the links, or a Share with
// Protracktor list; one ticked tune keeps the one-tune menu, audio included. The selection is let go
// once something is chosen, not when the menu opens, so closing the menu loses nothing.
$('sel-share').onclick = () => {
  const browsing = !$('browse').hidden;
  const tracks = browsing ? browseSelection.capture() : visibleTracks().filter((entry) => selected.has(entry));
  const done = () => (browsing ? browseSelection.clear() : clearSelection());
  showMenu(selectionShareItems(tracks).map(([label, act, ...rest]) => [label, () => { done(); return act(); }, ...rest]),
    $('sel-share'));
};
// Select all, or none once all are ticked -- the playlist's bar had no way to it (B59).
$('sel-all').onclick = () => {
  const rows = visibleTracks();
  selected = selected.size === rows.length ? new Set() : new Set(rows);
  render();
};
$('sel-delete').onclick = () => {
  const ats = visibleTracks().map((entry, i) => (selected.has(entry) ? i : -1)).filter((i) => i >= 0);
  selected = new Set();
  removeRows(ats);
};
$('sel-cancel').onclick = () => !$('browse').hidden ? browseSelection.clear() : clearSelection();
$('addto-new').onclick = async () => {
  const name = prompt(t('Call it what?'), t('New playlist'))?.trim();
  if (name) addTracksTo(null, name);
};
// Escape leaves the ticking first, the way Back does on the phone -- before it closes anything else.
addEventListener('keydown', (event) => { if (event.key === 'Escape' && selected.size) clearSelection(); });
addEventListener('keydown', (event) => {
  if (event.key === 'Escape' && !$('browse').hidden && browseSelection.active) {
    event.preventDefault(); event.stopImmediatePropagation(); browseSelection.clear();
  }
}, true);
$('tab-discard').onclick = () => discardEdits();
$('unsaved-save').onclick = async () => { if (await saveEdits()) answerUnsaved(true); };
$('unsaved-discard').onclick = async () => { if (await discardUnsaved()) answerUnsaved(true); };
// **Closing the tab** is the one switch the page cannot ask about in its own words; the browser's
// question is the only one available, and losing edits silently is worse than a plain dialog.
addEventListener('beforeunload', (event) => {
  if (!workspace.editor.dirty) return;
  event.preventDefault();
  event.returnValue = '';
});
$('random-back').onclick = async () => {
  if (randomView) {
    showEditor(); browsePath = []; browseFromSource = false; sourceBrowseRoute = null;
    showPanel('browse'); await renderBrowse();
    if (!$('browse').hidden && !browsePath.length) $('browsetitle').focus({ preventScroll: true });
  } else endSession();
};

function nextPlayback() {
  if (drawing || !canNextFile() && !(playAllSubsongs && hasNextSubsong())) return;
  if (playAllSubsongs && hasNextSubsong()) { goToSubsong(selectedSubsong() + 1); return; }
  return nextFile();
}

function previousPlayback() {
  if (!canPreviousFile() && !(playAllSubsongs && hasPreviousSubsong())) return;
  if (playAllSubsongs && hasPreviousSubsong()) { goToSubsong(selectedSubsong() - 1); return; }
  return previousFile();
}
$('next').onclick = nextPlayback;
$('prev').onclick = previousPlayback;

/**
 * A long press on either skips the rest of the file.
 *
 * `pointerdown` rather than `mousedown`, so a finger works; the click that follows is swallowed, or
 * the press would count twice. Half a second, which is what Android's own long-press timeout is.
 */
function holdToSkipFile(button, act) {
  let timer = null;
  let held = false;
  button.addEventListener('pointerdown', () => {
    held = false;
    timer = setTimeout(() => { held = true; act(); }, 500);
  });
  for (const event of ['pointerup', 'pointercancel', 'pointerleave']) {
    button.addEventListener(event, () => clearTimeout(timer));
  }
  button.addEventListener('click', (event) => {
    if (held) { event.stopImmediatePropagation(); event.preventDefault(); held = false; }
  }, true);
}
holdToSkipFile($('next'), nextFile);
holdToSkipFile($('prev'), previousFile);

/**
 * The fallback length slider (`docs/STATUS.md` C56).
 *
 * Minutes on the control, seconds in the variable: the phone's slider has one notch per minute and
 * this one must not be able to produce a value that one cannot.
 */
function showFallback() {
  const minutes = Math.round(fallbackSeconds / 60);
  $('fallback').value = String(minutes);
  setUiText($('fallbackvalue'), uiPluralText(minutes, '{n} minute', '{n} minutes'));
}
/**
 * Language updates owned UI messages in place. Theme colours follow data-theme independently.
 */
function showChoices() {
  for (const input of document.querySelectorAll('input[name="language"]')) input.checked = input.value === languageChoice;
  let theme = 'system';
  try { theme = localStorage.getItem('protracktor.theme') || 'system'; } catch { /* the system's */ }
  for (const input of document.querySelectorAll('input[name="theme"]')) input.checked = input.value === theme;
}
for (const input of document.querySelectorAll('input[name="language"]')) {
  input.onchange = () => {
    const choice = LANGUAGE_CHOICES.includes(input.value) ? input.value : 'system';
    if (choice === languageChoice) return;
    languageChoice = choice;
    let failure = null;
    try { localStorage.setItem('protracktor.language', choice); } catch (error) { failure = error; }
    refreshLanguage();
    for (const radio of document.querySelectorAll('input[name="language"]')) radio.checked = radio.value === choice;
    if (failure) showProblem(uiMessageText('Could not save language choice: {reason}', { reason: failure.message }));
  };
}
function refreshLanguage() {
  const resolved = resolveLanguage(languageChoice, navigator.languages?.length ? navigator.languages : [navigator.language]);
  if (resolved === language()) return;
  useLanguage(resolved);
  translateStatic(document.body);
  publishToSystem();
  if (!$('legal').hidden) refreshLegalLanguage?.();
}
window.addEventListener('languagechange', () => { if (languageChoice === 'system') refreshLanguage(); });
for (const input of document.querySelectorAll('input[name="theme"]')) {
  input.onchange = () => {
    try { localStorage.setItem('protracktor.theme', input.value); } catch { /* private window */ }
    if (input.value === 'system') delete document.documentElement.dataset.theme;
    else document.documentElement.dataset.theme = input.value;
  };
}
showChoices();

$('fallback').oninput = () => {
  const minutes = Number($('fallback').value);
  fallbackSeconds = Math.min(FALLBACK_MAX_SECONDS, Math.max(FALLBACK_MIN_SECONDS, minutes * 60));
  showFallback();
  try { localStorage.setItem('protracktor.fallback', String(fallbackSeconds)); } catch { /* private window */ }
  // A tune already past the new limit ends at the next position message, which is what somebody
  // dragging the slider down is asking for -- so the flag is cleared rather than left standing.
  endedByClock = false;
};
showFallback();

function stereoMixLabel(mode) {
  switch (mode) {
    case 'narrow': return uiMessageText('Narrow');
    case 'mono': return uiMessageText('Mono');
    default: return uiMessageText('Original');
  }
}

function renderStereoMix() {
  for (const radio of document.querySelectorAll('input[name="stereomix"]')) radio.checked = radio.value === stereoMix;
  setUiText($('stereo-current'), uiMessageText('Current: {mode}', { mode: stereoMixLabel(stereoMix) }));
}

function setStereoMix(value) {
  const mode = stereoMode(value);
  if (mode === stereoMix) return;
  stereoMix = mode;
  const failure = stereoMixPreferences.write(mode);
  playbackNormalization.setWidth(stereoWidth(mode));
  renderStereoMix();
  if (failure) showProblem(uiMessageText('Could not save playback settings: {reason}', { reason: failure.message }));
}
for (const radio of document.querySelectorAll('input[name="stereomix"]')) radio.onchange = () => setStereoMix(radio.value);
renderStereoMix();

$('settings-normalization').checked = playbackNormalization.enabled;
$('settings-normalization').onchange = () => {
  const enabled = $('settings-normalization').checked;
  playbackNormalization.setEnabled(enabled);
  const failure = normalizationPreferences.write(enabled);
  if (failure) showProblem(uiMessageText('Could not save playback settings: {reason}', { reason: failure.message }));
};

function repeatCaption(mode) {
  return mode === 'one' ? uiMessageText('Repeat one') : mode === 'all' ? uiMessageText('Repeat all') : uiMessageText('Repeat off');
}

function renderPlaybackModes() {
  $('allsubsongs').setAttribute('aria-checked', String(playAllSubsongs));
  $('settings-allsubsongs').checked = playAllSubsongs;
  $('shuffle').classList.toggle('on', shuffle);
  $('shuffle').setAttribute('aria-pressed', String(shuffle));
  setUiAttribute($('shuffle'), 'title', shuffle ? uiMessageText('Shuffle on') : uiMessageText('Shuffle off'));
  $('repeat').classList.toggle('on', repeat !== 'off');
  $('repeat').setAttribute('aria-pressed', String(repeat !== 'off'));
  $('repeat').querySelector('path').setAttribute('d', repeat === 'one' ? REPEAT_ONE_GLYPH : REPEAT_GLYPH);
  setUiAttribute($('repeat'), 'title', repeatCaption(repeat));
}

function savePlaybackPreference(name, value) {
  const failure = playbackPreferences.write(name, value);
  if (failure) showProblem(uiMessageText('Could not save playback settings: {reason}', { reason: failure.message }));
}

function setPlayAllSubsongs(on) {
  if (on === playAllSubsongs) return;
  playAllSubsongs = on;
  savePlaybackPreference('playAllSubsongs', on);
  setPlaying(playing);
  status(playAllSubsongs ? uiMessageText('Next walks this file first') : uiMessageText('Next moves to the next file'));
}
$('allsubsongs').onclick = () => setPlayAllSubsongs(!playAllSubsongs);
$('settings-allsubsongs').onchange = () => setPlayAllSubsongs($('settings-allsubsongs').checked);
renderPlaybackModes();

$('shuffle').onclick = () => {
  const context = workspace.context.withOrder(workspace.context.order.withShuffle(!shuffle));
  workspace = workspace.copy({ editor: { ...workspace.editor,
    order: workspace.editor.order.withShuffle(context.order.shuffle) } });
  adoptPlan(new PlaybackPlan(context, schedule));
  savePlaybackPreference('shuffle', shuffle);
  setPlaying(playing);
  status(shuffle ? uiMessageText('Shuffle on') : uiMessageText('Shuffle off'));
  prefetchUpcoming();
};

$('repeat').onclick = () => {
  const mode = repeat === 'off' ? 'all' : repeat === 'all' ? 'one' : 'off';
  workspace = workspace.copy({ editor: { ...workspace.editor, order: workspace.editor.order.withRepeat(mode) } });
  adoptPlan(new PlaybackPlan(workspace.context.withOrder(workspace.context.order.withRepeat(mode)), schedule));
  savePlaybackPreference('repeat', repeat);
  setPlaying(playing);
  prefetchUpcoming();
  status(repeatCaption(repeat));
};
/*
  Volume. The slider is a **percentage of loudness, not of amplitude** -- halving the amplitude of
  a signal does not sound half as loud, so a linear slider spends its top half doing almost nothing
  and its bottom quarter doing everything. Squaring is the cheap approximation everyone uses and it
  is close enough that the middle of the slider sounds like the middle.
*/
const VOLUME_ON = 'M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z';
const VOLUME_OFF = 'M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51A8.8 8.8 0 0 0 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3 3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06a8.9 8.9 0 0 0 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4 9.91 6.09 12 8.18V4z';

/** 0…100, kept per browser. Not a preference anybody else needs to know about. */
let level = 100;
let muted = false;
try {
  // **The raw string first.** `Number(null)` is 0, not NaN, so reading the value straight into a
  // number made a first-time visitor arrive muted -- which the page checks caught before anybody
  // opened it. Nothing stored means nothing stored, and that is full volume.
  const stored = localStorage.getItem('protracktor.volume');
  const value = stored === null ? NaN : Number(stored);
  if (Number.isFinite(value) && value >= 0 && value <= 100) level = value;
} catch { /* a private window, or site data turned off. The default is a fine answer. */ }

/** What the gain node should be set to, given the slider and the mute. */
const amplitude = () => (muted ? 0 : (level / 100) ** 2);

function applyVolume() {
  $('volume').value = String(level);
  paint($('volume'));
  const silent = muted || level === 0;
  $('volglyph').setAttribute('d', silent ? VOLUME_OFF : VOLUME_ON);
  setUiAttribute($('mute'), 'title', silent ? uiMessageText('Unmute') : uiMessageText('Mute'));
  // `setTargetAtTime` rather than an assignment: a gain that jumps clicks, and a slider dragged
  // across produces a hundred jumps. 15 ms is under a frame and above the click.
  if (gain) gain.gain.setTargetAtTime(amplitude(), context.currentTime, 0.015);
  try { localStorage.setItem('protracktor.volume', String(level)); } catch { /* see above */ }
}

function setVolume(value) {
  level = Math.max(0, Math.min(100, Math.round(value)));
  // Moving the slider away from zero is the same gesture as unmuting, and leaving it silent would
  // look like the control had stopped working.
  if (level > 0) muted = false;
  applyVolume();
  status(uiMessageText('Volume {level}%', { level }));
}

$('volume').oninput = () => setVolume(Number($('volume').value));
$('mute').onclick = () => {
  // Muting at zero would do nothing visible, so it winds back up instead -- which is what a
  // speaker icon means when the sound is already off.
  if (level === 0) { level = 100; muted = false; } else { muted = !muted; }
  applyVolume();
  status(muted || level === 0 ? uiMessageText('Muted') : uiMessageText('Volume {level}%', { level }));
};
applyVolume();

// The panel's actions act on whatever is playing, which is the one thing the panel is about.
$('np-show').onclick = () => { if (index >= 0) showInPlaylist(index); };
$('np-folder').onclick = () => showAuthorFolder(currentTrack());
$('np-add').onclick = () => { const entry = currentTrack(); if (entry && !entry.local) openAddTo([plain(mainDisplay(entry))]); };
$('np-share').onclick = (event) => {
  // Kept from the page's click-away, which would otherwise close the menu this opens.
  event.stopPropagation();
  const e = currentTrack();
  if (e) showMenu(shareItems(e), $('np-share'));
};
$('snacksend').onclick = () => sendAudio();

// --- the now-playing lines scroll when they do not fit (A54) --------------------------------------
//
// The title and the line under it are written from a dozen places, so they are watched rather than
// each write being taught to measure: whenever either's text changes, it is measured once, and a
// line wider than its box is wrapped in a span that moves -- two seconds still, then left at the
// phone's pace until its end shows, and round again (`rules.lineScrollPass`). A line that fits is
// left alone, with its `…` for the moment it no longer does.
const reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)') ?? null;

function fitLine(el, again = false) {
  const text = el.textContent;
  // Our own wrapping is a change too; the same text already running is not a new line.
  if (!again && el.scrollRun?.text === text) return;
  el.scrollRun?.animation?.cancel();
  el.scrollRun = null;
  if (el.firstElementChild?.classList.contains('run')) el.textContent = text;
  el.classList.remove('scrolling');
  const isStatus = el.id === 'sub' && loading !== null;
  if (!lineScrolls({ animationsOn: !reducedMotion?.matches, isStatus })) return;
  const pass = lineScrollPass(el.scrollWidth - el.clientWidth);
  if (!pass) return;
  const run = document.createElement('span');
  run.className = 'run';
  run.textContent = text;
  el.scrollRun = { text };
  el.replaceChildren(run);
  el.classList.add('scrolling');
  if (typeof run.animate !== 'function') return;
  el.scrollRun.animation = run.animate([
    { transform: 'translateX(0)', offset: 0 },
    { transform: 'translateX(0)', offset: pass.pauseShare },
    { transform: `translateX(${-pass.distance}px)`, offset: 1 },
  ], { duration: pass.duration, iterations: Infinity });
}

for (const id of ['title', 'sub']) {
  const el = $(id);
  new MutationObserver(() => fitLine(el)).observe(el, { childList: true, characterData: true, subtree: true });
}
// A narrower window, or motion turned down while playing, asks every line again.
const refitLines = () => { fitLine($('title'), true); fitLine($('sub'), true); };
window.addEventListener('resize', refitLines);
reducedMotion?.addEventListener?.('change', refitLines);

$('seek').oninput = () => { sampleListening(); listening.seeking(audioPosition); seeking = true; paint($('seek')); };
$('seek').onchange = () => seekPlayback(Number($('seek').value) / 1000 * bar().seconds);

function seekPlayback(seconds) {
  const limit = bar().seconds;
  if (loading || subsongPending || !$('seek').dataset.opened || !tuneCanSeek || !(limit > 0) || !Number.isFinite(seconds)) return false;
  if (!seeking) { sampleListening(); listening.seeking(audioPosition); }
  seeking = false;
  // **The bar stays where it was let go** until the worklet says the seek has landed, and a seek
  // that takes long enough to be seen waiting shows a spinner in place of the elapsed time -- the
  // phone's `SeekProgress` (Q11). A SID seeks by running its machine there, for seconds.
  const target = Math.max(0, Math.min(limit, seconds));
  pendingSeekTarget = target;
  $('seek').value = target / limit * 1000; paint($('seek'));
  publishToSystem();
  if (tuneCanStepSeek) node?.port.postMessage({ type: 'seek', seconds: target, seekId: ++latestSeekId });
  // Synchronous decoders can only pick up their latest queued target after the current seek.
  if (seekPending) {
    if (!tuneCanStepSeek) seekNext = target;
    return true;
  }
  seekPending = true;
  clearTimeout(seekSpinner);
  seekSpinner = setTimeout(() => {
    if (!seekPending) return;
    $('elapsed').classList.add('seeking');
    setUiAttribute($('elapsed'), 'aria-label', uiMessageText('Seeking'));
  }, SEEK_SPINNER_AFTER_MS);
  if (!tuneCanStepSeek) node?.port.postMessage({ type: 'seek', seconds: target });
  return true;
}

/** A seek asked for while another ran: only the latest is kept, and sent when that one lands. */
let seekNext = null;
let latestSeekId = 0;
let pendingSeekTarget = null;

/** Whether a seek is under way, and the timer that shows its spinner if it takes a while. */
let seekPending = false;
let seekSpinner = null;
/** A seek shorter than this shows nothing, as on the phone. */
const SEEK_SPINNER_AFTER_MS = 300;

/** The seek has landed, or the tune it was made on is gone: the time comes back. */
function seekLanded() {
  seekPending = false;
  seekNext = null;
  pendingSeekTarget = null;
  clearTimeout(seekSpinner);
  $('elapsed').classList.remove('seeking');
  $('elapsed').removeAttribute('aria-label');
}

systemMedia = new SystemMedia({ navigator, Metadata: window.MediaMetadata, read: systemPlayback,
  commands: { play: playPlayback, pause: pausePlayback, stop: stopPlayback, next: nextPlayback,
    previous: previousPlayback, seek: seekPlayback },
  onError: (operation, error) => console.warn(`Media Session ${operation}`, error),
});
publishToSystem();

/**
 * A queue handed over in the URL's fragment.
 *
 * The fragment is **never sent to the server**, so the page's own host learns nothing about what is
 * being played -- which is what makes the first handoff design need no server at all
 * (`docs/PLAN_HANDOFF.md` §3 H1). Fifty tracks compress to under two thousand characters.
 */
let fragmentAsked = 0;
async function fromFragment() {
  const asked = ++fragmentAsked;
  const raw = location.hash.slice(1);
  if (!raw) return;
  // **One tune to play**, not a queue to take over: Share with Protracktor (`QueueLink.PLAY_PREFIX`).
  const one = raw.startsWith(PLAY_PREFIX);
  try {
    const lines = (await inflateFragment(one ? raw.slice(PLAY_PREFIX.length) : raw))
      .split('\n').map((s) => s.trim()).filter(Boolean);
    // `address` or `address<tab>title`. The title is sent only when the address does not already
    // carry it -- which is most of Modland and none of The Mod Archive, whose URLs are a script and
    // a number (`QueueLink.withTitle`).
    const entries = lines.map((line) => {
      // **A file that stayed on the phone**, sent as a name so its place in the list survives.
      // Its bytes are a storage grant to one app on one device and could never have come; the
      // *position* could, and two people cannot talk about a list that numbers itself differently
      // at each end (`docs/BACKLOG.md` A28).
      if (line.startsWith('phone:')) return ghost(line.slice('phone:'.length));
      const [address, title] = line.split('\t');
      const url = address.includes('://') ? address
        : MODLAND_FILES + address.split('/').map(encodeURIComponent).join('/');
      const entry = entryFor(url);
      return title ? { ...entry, name: title } : entry;
    });
    if (asked !== fragmentAsked) return;
    if (one) { playSentTune(entries.filter((e) => !e.local)); return; }
    if (!(await settleUnsaved()) || asked !== fragmentAsked) return;
    // The code steps aside for a queue that came by link, as it does for one that came by pairing
    // (`applyReceive`) -- in a tab that was already open on it, `hashchange` brings us here.
    if (!$('pair').hidden) showPanel(null);
    workspace = workspace.selectPlaylist({ id: PHONE, name: t('From the phone'), tracks: [] });
    setQueue(entries);
    setUiText($('playlistname'), uiMessageText('From the phone'));
    const ghosts = lines.filter((l) => l.startsWith('phone:')).length;
    status(joinUiText(uiPluralText(lines.length - ghosts, '{n} track from the link', '{n} tracks from the link'), ghosts ? uiPluralText(ghosts, ', and {n} that stayed on the phone', ', and {n} that stayed on the phone') : ''));
  } catch (e) {
    if (asked === fragmentAsked) status(uiMessageText('the link could not be read: {reason}', { reason: e.message }));
  }
}

const PLAY_PREFIX = 'play:';
const MODLAND_FILES = 'https://modland.com/pub/modules/';

/** URL-safe base64 of zlib deflate, back to text -- `QueueLink.encode`, from the other side. */
async function inflateFragment(fragment) {
  const packed = Uint8Array.from(atob(fragment.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));
  return new Response(new Response(packed).body.pipeThrough(new DecompressionStream('deflate'))).text();
}

async function deflateFragment(text) {
  const bytes = new Uint8Array(await new Response(
    new Response(new TextEncoder().encode(text)).body.pipeThrough(new CompressionStream('deflate'))
  ).arrayBuffer());
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/**
 * A tune somebody sent here to be played (`QueueLink.trackLink`): **played, not filed**. It goes
 * through the session a Browse result plays through, so whatever list this page was showing is
 * left alone -- the link may well have come from somebody else, and a tune shown to you is not
 * one you asked to keep. **Now Playing stays folded**: the dock names the tune
 * and the heading says where it came from, and a panel over both was one more thing to close.
 */
function playSentTune(tracks) {
  if (!tracks.length) { status(uiMessageText('the link names nothing this page can play')); return; }
  openAway(tracks, 0, 'link');
  // The heading names what arrived: one tune, or the list of them (`docs/BACKLOG.md` A38).
  if (tracks.length > 1) setUiText($('sessiontitle'), uiMessageText('Playing tunes sent to you'));
  showPanel(null);
  status(tracks.length === 1
    ? uiMessageText('{name} — sent to this player', { name: tracks[0].name })
    : uiPluralText(tracks.length, '{n} tune — sent to this player', '{n} tunes — sent to this player'));
}

/**
 * Starts the tune waiting on a suspended context at the first touch or key **anywhere** on the page
 * rather than only at Play. Straight away is the browser's to allow, not the page's: it keeps
 * audio suspended until the page is used, and a site given leave to
 * autoplay never gets here. What the page can do is make any use of it count, not just Play.
 *
 * **Play itself and the space bar are left alone**, because they already start it: taking the
 * pointerdown first would make their click the second press, and pause what had just begun.
 */
let firstTouch = null;
let dockFields = null;
const TAP_HINT = uiMessageText('Tap anywhere to play');

/**
 * Waiting for the page to be used, **said in the dock**: the status line lives in Now Playing,
 * which is folded, so a sentence there was one nobody read while the dock sat on "fetching…".
 */
function waitForTouch() {
  startOnFirstTouch();
  setUiText($('sub'), TAP_HINT);
  status(uiMessageText('A browser starts no sound until the page is touched.'));
  setPlaying(playing);
}

function startOnFirstTouch() {
  if (firstTouch) return;
  const events = ['pointerdown', 'keydown', 'click'];
  const unlock = firstTouch = async (event) => {
    if ($('playpause').contains(event.target) || event.key === ' ') return;
    const intent = playIntent, audio = context;
    try { await audio.resume(); } catch { return; }
    if (audio !== context || context.state !== 'running' || firstTouch !== unlock) return;
    for (const type of events) removeEventListener(type, unlock, true);
    firstTouch = null;
    if (intent !== playIntent || !playWanted) { setPlaying(playing); return; }
    const opened = !!$('seek').dataset.opened && !loading;
    if (opened && !playing) {
      setPlaying(true);
      node.port.postMessage({ type: 'play' });
    } else setPlaying(playing);
    if ($('sub').textContent === String(TAP_HINT)) {
      setUiText($('sub'), opened && dockFields ? describeLine(dockFields) : uiMessageText('opening…'));
    }
    status(uiMessageText('Playing'));
  };
  for (const type of events) addEventListener(type, firstTouch, true);
}

/** Where Share with Protracktor points: the public page, `src/` since the root's refresh drops a fragment. */
const PUBLIC_PAGE = 'https://przunk.github.io/Protracktor/src/';

/** Whether a row can go as a one-tune link: `QueueLink.canSend`, the page's side of it. */
function canSendToWeb(entry) {
  return !!entry?.url && !entry.local && /^https?:\/\//.test(entry.url)
    && !/\.mp3$/i.test(fileOf(entry)) && !/\.mp3$/i.test(entry.name ?? '');
}

/**
 * Share with Protracktor: the link that opens this page playing [entry], shared where the browser
 * can share and copied where it cannot. **Packed exactly as the phone packs it**, so a link from
 * either side opens the same way (`QueueLink.withTitle`: Modland as a path, the title only when
 * the address does not already say it).
 */
async function sendToWeb(entries) {
  const tunes = (Array.isArray(entries) ? entries : [entries]).filter(canSendToWeb);
  if (!tunes.length) { status(uiMessageText('none of those have an address another browser could open')); return; }
  const lines = tunes.map((entry) => {
    const address = entry.url.startsWith(MODLAND_FILES)
      ? entry.url.slice(MODLAND_FILES.length).split('/').map(decodeURIComponent).join('/')
      : entry.url;
    const file = address.slice(address.lastIndexOf('/') + 1).split('#')[0].split('?')[0];
    const title = entry.name?.trim() ?? '';
    return !title || title.toLowerCase() === file.toLowerCase() ? address : `${address}\t${title}`;
  });
  const entry = tunes[0];
  // **The public page, wherever this one is served from** (the owner, 2026-09-25): the link is
  // for somebody else, and this page's own address -- a computer at home, a tunnel -- opens
  // nowhere on theirs. The phone's `QueueLink.PUBLIC_BASE`.
  const link = `${PUBLIC_PAGE}#${PLAY_PREFIX}${await deflateFragment(lines.join('\n'))}`;
  lastSentLink = link;
  try {
    const named = tunes.length === 1 ? entry.name : tn(tunes.length, '{n} tune', '{n} tunes');
    if (navigator.share) { await navigator.share({ title: `${named} — Protracktor web`, url: link }); return; }
  } catch (error) {
    if (error?.name === 'AbortError') return;   // the share sheet was closed; nothing to say
  }
  try {
    await navigator.clipboard.writeText(link);
    showNote(uiMessageText('Link copied'));
  } catch {
    showProblem(uiMessageText('The browser would not copy it — the link is in Now Playing'));
    status(link);
  }
}
let lastSentLink = null;

// --- share as audio (`docs/BACKLOG.md` A62) ------------------------------------------------------
//
// The phone's "Share as audio": the tune rendered and encoded to an `.m4a` a chat app plays. Done
// in `audio-export.js`, a worker with an engine of its own, so what plays goes on playing.

/**
 * Whether this browser can encode AAC, asked once. **Firefox cannot** -- it has WebCodecs and no AAC
 * encoder -- and there the action stays on screen, greyed, and says so when pressed (the owner's
 * choice, 2026-09-24), rather than making a WebM the phone's Messenger may not play.
 */
let aacSupport = null;   // null: not yet known; then true or false
(async () => {
  try {
    const answer = typeof AudioEncoder === 'undefined' ? null
      : await AudioEncoder.isConfigSupported({ codec: 'mp4a.40.2', sampleRate: 44100, numberOfChannels: 2, bitrate: 128000 });
    aacSupport = !!answer?.supported;
  } catch {
    aacSupport = false;
  }
  setPlaying(playing);
})();
function audioShareWorks() { return aacSupport !== false; }
function audioShareRefusal() {
  return aacSupport === false ? uiMessageText('This browser cannot make an audio file. Chrome, Edge and Safari can.') : '';
}

/** How long a shared tune may run: the phone's setting, kept per browser. */
let shareMinutes = 3;
try { shareMinutes = shareAudioMinutes(localStorage.getItem('protracktor.shareaudio')); } catch { /* a private window */ }

for (const input of document.querySelectorAll('input[name="shareaudio"]')) {
  input.checked = Number(input.value) === shareMinutes;
  input.onchange = () => {
    shareMinutes = shareAudioMinutes(input.value);
    try { localStorage.setItem('protracktor.shareaudio', String(shareMinutes)); } catch { /* private window */ }
  };
}

let exportWorker = null;
let exporting = false;
/** The last file made, waiting for a press: a browser shares only straight after one. */
let madeAudio = null;

/**
 * The ways to share a tune, behind Now Playing's one Share -- the phone's menu, in the page's
 * words: saving the file, the tune as audio, and its address.
 */
function shareItems(entry, back = null) {
  return [
    // Back to the menu this came from, where there was one: a row's menu, not Now Playing.
    ...(back ? [[uiMessageText('Back'), back, true, ICON.back]] : []),
    [uiMessageText('Save the file'), () => saveFile(entry), !entry.local, ICON.save],
    // A row that stayed on the phone has no bytes to render, which is not this browser's fault.
    [uiMessageText('Share as audio'), () => shareAsAudio(entry), !entry.local && audioShareWorks(), ICON.audio, entry.local ? null : audioShareRefusal],
    [uiMessageText('Copy a link'), () => copyLink(entry), !!entry.url, ICON.link],
    [uiMessageText('Share with Protracktor'), () => sendToWeb(entry), canSendToWeb(entry), ICON.web],
  ];
}

/** Several tunes' files, saved one after another under names unique in the batch (B59). */
async function saveFiles(entries) {
  const names = uniqueNames(entries.map((entry) => entry.file || entry.name || 'tune'));
  let saved = 0;
  for (const [i, entry] of entries.entries()) {
    try {
      const bytes = await bytesOf(entry);
      if (!bytes) continue;
      const url = URL.createObjectURL(new Blob([bytes], { type: 'application/octet-stream' }));
      const a = document.createElement('a');
      a.href = url; a.download = names[i]; a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
      saved++;
    } catch { /* counted below */ }
  }
  const missed = entries.length - saved;
  status(missed ? uiMessageText('Saved {saved} of {all}; {missed} could not be read', { saved, all: entries.length, missed })
    : uiPluralText(saved, 'Saved {n} file', 'Saved {n} files'));
}

/** Several tunes' addresses, one per line; a row from the phone has none and is counted (B59). */
async function copyLinks(entries) {
  const { text, shared, without } = selectionLinks(entries);
  if (!shared) { status(uiMessageText('that one stayed on the phone — it has no address')); return; }
  const said = without ? uiMessageText('{n} links copied; {without} from the phone have none', { n: shared, without })
    : uiPluralText(shared, '{n} link copied', '{n} links copied');
  try {
    await navigator.clipboard.writeText(text);
    showNote(said);
  } catch {
    showProblem(uiMessageText('The browser would not copy it — the address is in Now Playing'));
    status(text);
  }
}

/**
 * Share for a selection: one ticked tune keeps [shareItems]; several get the same list in the
 * plural, without Share as audio, which renders each tune and would take a while per tune.
 */
function selectionShareItems(entries) {
  if (entries.length === 1) return shareItems(entries[0]);
  return [
    [uiMessageText('Save the files'), () => saveFiles(entries), entries.some((entry) => !entry.local), ICON.save],
    [uiMessageText('Copy the links'), () => copyLinks(entries), entries.some((entry) => !!entry.url), ICON.link],
    [uiMessageText('Share with Protracktor'), () => sendToWeb(entries.map(plain)), entries.some(canSendToWeb), ICON.web],
  ];
}

/**
 * A row menu's Share: it turns the menu into [shareItems], in the same place, with Back to [reopen]
 * the rest. Live while any of the four can be done or explained.
 */
function shareEntry(entry, anchor, reopen) {
  const shown = typeof entry === 'function' ? entry : () => entry;
  const ways = shareItems(shown());
  const live = ways.some(([, , enabled, , refusal]) => enabled || refusal?.());
  // Drawn on the next turn: the press that chose Share is still on its way up to the page's
  // click-away, which would close a menu drawn now under a button that is no longer in it.
  const next = (draw) => () => setTimeout(draw);
  return [uiMessageText('Share'), next(() => showMenu(shareItems(shown(), next(reopen)), anchor)), live, ICON.share];
}

async function shareAsAudio(entry) {
  if (exporting) { showNote(uiMessageText('Still preparing the previous tune as audio.')); return; }
  exporting = true;
  const name = entry.name || entry.file || 'tune';
  showNote(uiMessageText('Preparing {name} as audio…', { name }));
  try {
    const bytes = await bytesOf(entry);
    if (!bytes) { showNote(uiMessageText('that one stayed on the phone — there is nothing here to save')); return; }
    const decoderName = fileOf(entry);
    const companions = await decoderCompanions(entry, bytes) ?? [];
    const knownLengths = await songLengthsFor(decoderName, bytes);
    // The subsong playing, when this is the tune that plays; else the one the file opens at.
    const subsong = entry.url && entry.url === currentTrack()?.url ? currentSubsong : null;
    exportWorker ??= new Worker('./audio-export.js', { type: 'module' });
    const answer = await new Promise((resolve) => {
      exportWorker.onmessage = ({ data }) => resolve(data);
      exportWorker.onerror = (event) => resolve({ ok: false, reason: event.message || t('the worker failed') });
      exportWorker.postMessage({ bytes, name: decoderName, subsong, knownLengths, limitMinutes: shareMinutes, companions },
        [bytes, ...companions.map(([, data]) => data)]);
    });
    if (!answer.ok) {
      showProblem(uiMessageText('Could not turn {name} into audio.', { name }));
      status(answer.reason);
      return;
    }
    const meta = entry.meta ?? {};
    const fileName = shareAudioName(meta.title || entry.name || entry.file, meta.artist || meta.author || '');
    madeAudio = new File([answer.bytes], fileName, { type: 'audio/mp4' });
    // **Where the browser can share a file, a press does it**; the one that started this is spent
    // by now -- rendering takes seconds, and a share sheet opened without a fresh press is refused.
    // Where it cannot, the file is saved, as "Save the file" saves one.
    if (navigator.canShare?.({ files: [madeAudio] })) {
      showSend(uiMessageText('Ready to send: {name}', { name: fileName }));
    } else {
      downloadFile(madeAudio);
      showNote(uiMessageText('Saved {name}', { name: fileName }));
    }
  } catch (error) {
    showProblem(uiMessageText('Could not turn {name} into audio.', { name }));
    status(String(error?.message ?? error));
  } finally {
    exporting = false;
  }
}

async function sendAudio() {
  const file = madeAudio;
  hideUndo();
  if (!file) return;
  try {
    await navigator.share({ files: [file], title: file.name });
  } catch (error) {
    if (error?.name === 'AbortError') return;   // the share sheet was closed; nothing to say
    downloadFile(file);
    showNote(uiMessageText('Saved {name}', { name: file.name }));
  }
}

function downloadFile(file) {
  const url = URL.createObjectURL(file);
  const a = document.createElement('a');
  a.href = url;
  a.download = file.name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

/**
 * The pairing panel: a code that is always there, and a loop that is always asking.
 *
 * **A page cannot expose an endpoint**, which is the fact this design turns on. The phone does not
 * post a playlist "to the page"; it posts to the server the page is listening to, and the QR
 * carries that server's address. The room id is 128 bits and travels only in the code on screen;
 * nothing flows back to the phone, so a stolen code buys a noise in somebody's tab.
 *
 * **Long polling, not an event stream, and that was measured rather than chosen.** A Cloudflare
 * quick tunnel buffers `text/event-stream`: the server reported delivering and this page received
 * nothing, through anti-buffering headers and two kilobytes of padding
 * (`docs/PLAN_HANDOFF.md` §5c). A complete HTTP response is the one thing every proxy forwards.
 */
async function pair() {
  // **The room outlives a reload**, which is what lets the phone scan once and send many times. It
  // is this browser's identity, kept here and nowhere else.
  let id = localStorage.getItem('protracktor.room');
  if (!id || !/^[0-9a-f]{32}$/.test(id)) {
    id = Array.from(crypto.getRandomValues(new Uint8Array(16)))
      .map((b) => b.toString(16).padStart(2, '0')).join('');
    localStorage.setItem('protracktor.room', id);
  }

  let base;
  try {
    base = (await fetch('/pair/host').then((r) => r.json())).base;
  } catch {
    // **Said, not left blank**: a page on a static host (GitHub Pages, say) has no pairing service
    // at all -- everything else works there, and this is the one thing that cannot.
    setUiText($('pairnote'), uiMessageText('This page is served without its pairing service, so a phone cannot send to it here. A page run with scripts/serve-web.mjs has one.'));
    $('pairurl').textContent = '';
    $('qr').replaceChildren();
    return;
  }
  const post = `${base}/pair/${id}`;
  $('pairurl').textContent = post;

  const qr = qrcode(0, 'M');
  qr.addData(post);
  qr.make();
  // Scalable, so the sheet decides its size: a fixed 5-pixel cell ran past a phone's width.
  $('qr').innerHTML = qr.createSvgTag({ cellSize: 5, margin: 0, scalable: true });

  const ready = uiMessageText('Scan this with Protracktor on your phone to send it a playlist.');
  setUiText($('pairnote'), ready);

  let since = 0;
  let failures = 0;
  for (;;) {
    try {
      // A little above the server's own hold, so a request that is answered normally is never the
      // one that times out here -- and one that vanishes into a dead connection still ends.
      const abort = new AbortController();
      const bell = setTimeout(() => abort.abort(), 35_000);
      const answer = await fetch(`/pair/${id}/next?since=${since}`, { signal: abort.signal });
      clearTimeout(bell);
      if (!answer.ok) throw new Error(`HTTP ${answer.status}`);
      const body = await answer.json();
      failures = 0;
      setUiText($('pairnote'), ready);
      if (typeof body.seq === 'number') since = body.seq;
      if (body.message) receive(JSON.parse(body.message));
    } catch (error) {
      // **Backing off matters more here than it looks.** A page left open on a laptop that has lost
      // the server would otherwise ask several times a second for as long as the tab is open --
      // which is how a small convenience becomes somebody's battery.
      failures += 1;
      const wait = Math.min(1000 * 2 ** Math.min(failures, 4), 15_000);
      setUiText($('pairnote'), uiMessageText('Not reaching the pairing service — trying again in {seconds}s.', { seconds: Math.round(wait / 1000) }));
      await new Promise((resume) => setTimeout(resume, wait));
    }
  }
}

/** A queue from the phone. */
function receive(message) {
  if (!message.queue?.length) return;
  // A queue from the phone replaces what is showing, so edits not yet written are asked about first,
  // as a switch asks. Kept editing, the queue is not loaded -- and the page says so.
  if (workspace.editor.dirty) {
    settleUnsaved().then((go) => {
      if (go) applyReceive(message);
      else status(uiMessageText('A queue arrived from the phone and was not loaded, to keep your unsaved changes.'));
    });
    return;
  }
  applyReceive(message);
}

function applyReceive(message) {
  workspace = workspace.selectPlaylist({ id: PHONE, name: t('From the phone'), tracks: [] });
  setDirty(false);
  // The code did its job, so it stops standing in front of the music.
  if (!$('pair').hidden) showPanel(null);
  // The phone says which one it was on, and that is where the list opens -- selected rather than
  // started, so nothing makes a noise until somebody asks.
  const decode = (value) => Uint8Array.from(atob(value), c => c.charCodeAt(0)).buffer;
  let remaining = 8 * 1024 * 1024, stranded = 0;
  setQueue(
    message.queue.map((row) => {
      // The phone marks what it could not send: a file whose bytes stayed there, or one too big
      // for the message. Drawn greyed in its own place rather than as a row that fails on the
      // first touch — the same answer a link's `phone:` line gets (`docs/BACKLOG.md` A28).
      const unavailable = () => { stranded++; return ghost(row.title || row.file); };
      if (row.local) return unavailable();
      let data, companions;
      if (row.data) {
        try {
          const libraryRows = row.companions ?? [];
          if (!Array.isArray(libraryRows) || libraryRows.length > 16) return unavailable();
          if (typeof row.data !== 'string' || row.data.length > Math.ceil(remaining / 3) * 4) return unavailable();
          data = decode(row.data);
          let budget = remaining - data.byteLength;
          if (budget < 0) return unavailable();
          companions = [];
          for (const [name, encoded] of libraryRows) {
            if (typeof name !== 'string' || typeof encoded !== 'string' || encoded.length > Math.ceil(budget / 3) * 4) return unavailable();
            const library = decode(encoded);
            budget -= library.byteLength;
            if (budget < 0) return unavailable();
            companions.push([name, library]);
          }
          if (isUsf(data) && !hasUsfLibraries(data, companions)) return unavailable();
          remaining = budget;
        } catch { return unavailable(); }
      }
      return {
        ...entryFor(row.url),
        name: row.title || entryFor(row.url).name,
        // The decoder is handed this, not the title: four backends choose a loader by extension.
        file: row.file || undefined,
        // Base64 in, bytes out, once -- decoding at play time would do it again on every replay.
        data,
        ...(companions?.length ? { companions } : {}),
      };
    }),
    message.index ?? 0,
  );
  // A handoff is always the phone's playlist, whatever was showing. It replaces it whole.
  refreshStashes();
  setUiText($('playlistname'), uiMessageText('From the phone'));
  status(joinUiText(uiPluralText(message.queue.length - stranded, '{n} track from the phone — press play', '{n} tracks from the phone — press play'), stranded ? uiPluralText(stranded, ', and {n} that stayed on it', ', and {n} that stayed on it') : ''));
}

/**
 * The keys somebody at a desk will try.
 *
 * Space for play, arrows for the transport — and nothing clever. They are ignored while a field has
 * focus, because a space typed into the paste box must be a space; that is the bug every page with
 * shortcuts ships once.
 */
addEventListener('keydown', (event) => {
  const target = event.target;
  if (event.defaultPrevented || target instanceof HTMLTextAreaElement || target instanceof HTMLInputElement ||
      target?.closest?.('button,a,select,[role="button"],[contenteditable="true"]')) return;
  if (event.metaKey || event.ctrlKey || event.altKey) return;
  const act = {
    ' ': togglePlayback,
    ArrowRight: nextPlayback,
    ArrowLeft: previousPlayback,
    // Up and down for volume, because that is what they do everywhere else and because the slider
    // is the one control that disappears on a narrow screen. Five per press: twenty presses from
    // silence to full is a fair trade against having to aim at an 84-pixel slider.
    ArrowUp: () => setVolume(level + 5),
    ArrowDown: () => setVolume(level - 5),
    m: () => $('mute').click(),
  }[event.key];
  if (!act) return;
  event.preventDefault();
  act();
});

// **No pinch to zoom**, in the places the viewport and `touch-action` do not
// reach: Safari's own gesture events, which ignore `user-scalable=no`, and a touchpad's pinch on a
// computer, which a browser delivers as a wheel with Ctrl held.
//
// **And a second finger, refused where it lands.** A Safari tab still zoomed with only the gesture
// events refused (a friend's iPhone, 2026-09-24): `user-scalable=no` is ignored there on purpose,
// and a pinch is a two-finger `touchmove` before it is a gesture. Refusing that move is what a tab
// cannot overrule, and it has to be said non-passively or the refusal is ignored. One finger is
// never touched, so every list still scrolls.
addEventListener('gesturestart', (event) => event.preventDefault());
addEventListener('gesturechange', (event) => event.preventDefault());
document.addEventListener('touchmove', (event) => {
  if (event.touches.length > 1) event.preventDefault();
}, { passive: false });
addEventListener('wheel', (event) => { if (event.ctrlKey) event.preventDefault(); }, { passive: false });

// Open on the code: on a fresh page the first useful act is to point a phone at it. It closes
// itself the moment a queue arrives.
//
// **Not when the page was opened by a link.** A link is the queue already arriving, and the code
// would sit in the middle of the screen while it did -- the hash is read after an await, so the
// first thing anybody opening a tune sent to them would see is a QR code meant for somebody else.
browseSelectionView = new BrowseSelectionView({ model: browseSelection,
  header: $('browse-selection-head'), count: $('browse-selection-count'), all: $('browse-select-all'),
  leading: browseLeading, changed: () => { updateSelectBar(); paintDownloadedMusic(); } });
browseScrollView = new BrowseScrollView({ model: browseScroll, viewport: $('browselist'), visible: () => !$('browse').hidden });
subsongStripView = new SubsongStripView({ strip: $('subsongs'), visible: () => !$('nowplaying').hidden,
  onSelect: goToSubsong });
playlistReorder = new RowReorder({ list: document.querySelector('main'), rows: () => playlistRows,
  generation: playlistReorderOwner, move: movePlaylistRow, clampEdges: false,
  onStop: ({ id, generation, focus }) => {
    if (renderingPlaylist) return;
    const viewport = document.querySelector('main'), scroll = viewport.scrollTop;
    render(); viewport.scrollTop = scroll;
    if (focus && generation === playlistReorderOwner()) playlistRows.find((row) => row.id === id)?.node.querySelector('.playlist-grip')?.focus({ preventScroll: true });
  },
});
queueView = new QueueView({ root: $('playback-panel'), list: $('playback-list'), source: $('playback-source'),
  empty: $('queue-empty'), repeatNote: $('queue-repeat-note'),
  icon: (kind) => iconSvg(ICON[kind === 'source' ? 'playlist' : kind]),
  sourceLabel: (source) => source.kind === 'playlist' && source.id !== PHONE
    ? t('Playlist: {name}', { name: playbackSourceLabel(source) }) : playbackSourceLabel(source), displayTrack, subtitle: (track) => queueLines.get(track.url) ?? '', titleOf, lengthOf, clock,
  onPlaySource: playSourceOccurrence, onPlayManual: playManualRequest, onAdd: enqueueTrack,
  onRemove: removeQueueOccurrence, onInfo: informAbout,
  onMove: (id, target) => { const before = schedule; schedule = schedule.moveRequest(id, target);
    render(); setPlaying(playing); if (schedule !== before) prefetchUpcoming(); },
  onMenu: (items, anchor) => showMenu(items.map(([label, action, enabled, icon]) =>
    [label, action, enabled, ICON[icon]]), anchor),
});
libraryDownloads = new LibraryDownloads({
  modland: async (options) => archive.downloadModland({ ...await downloadFormatPolicy(options), ...options }),
  favourites: (options) => randomCatalogue.downloadFavourites(options),
  asma: async (options) => {
    if (deletingCatalogues.has('asma')) throw new Error(String(uiMessageText('ASMA is being deleted. Try again.')));
    return archive.downloadAsma({ ...await downloadFormatPolicy(options), ...options });
  },
  songlengths: (options) => archive.downloadSongLengths(options),
  trackmetadata: (options) => archive.downloadSongMetadata(options),
}, { busyChanged: reflectDownloadBusy });
downloadPicker = new DownloadPickerView({ root: $('download-picker-body'), runner: libraryDownloads,
  icon: (name) => iconSvg(name === 'stop' ? STOP_GLYPH : ICON[name]),
  onStart: (selected) => void runSelectedDownloads(selected), onStop: () => libraryDownloads.stop(),
  onRetry: () => void runSelectedDownloads([], { retry: true }),
});
$('choose-downloads').onclick = () => void openDownloadPicker($('choose-downloads'));

randomFiltersView = new RandomFiltersView($('randomfilter'), {
  icon: (kind) => iconSvg(ICON[kind]),
  onPick: (scope) => { setRandomScope(scope); $('randomfilter').hidden = true; renderRandomFilters(); },
  onRetry: () => refreshRandomAvailability(true), onDownload: downloadRandomFavourites,
});
renderRandomFilters();
savedPlacesView = new SavedPlacesView({ header: $('saved-place-header'), tools: $('saved-place-tools'),
  list: $('browselist'), note: $('browsenote'), icon: (name) => iconSvg(ICON[name]),
  onToggle: (key, saved) => saved ? savedPlaces.remove(key) : savedPlaces.save({ key,
    catalogueName: archive.sourceName(key.catalogueId), savedAt: Date.now() }),
  onOpen: (key) => {
    if ($('browse').hidden || browsePath[0] !== 'saved') return;
    browseScrollView.remember(savedPlaceId(key)); savedPlaces.open(key);
  },
  onRemove: (key) => savedPlaces.remove(key),
  onPrepare: () => { savedPlaces.cancelOpening(); browsePath = ['catalogues']; sourceBrowseRoute = null; renderBrowse(); },
  onRetry: () => savedPlaces.refresh() });
savedPlaces = new SavedPlaces({ store: bookmarks, availability: savedCatalogue.savedPlaceRows,
  resolve: savedCatalogue.resolveSavedPlace, isShowingList: () => !$('browse').hidden && browsePath[0] === 'saved',
  changed: renderSavedPlaces,
  show: (key, destination) => {
    browsePath = [key.catalogueId, key.format, key.author]; savedParentKey = key;
    sourceBrowseRoute = null; browseFromSource = false; jumpedTo = null;
    showPanel('browse'); renderBrowse({ key, tracks: destination.tracks });
  },
  notice: (notice) => {
    switch (notice) {
      case 'saved': showNote(uiMessageText('Place saved for later.')); break;
      case 'already-saved': showNote(uiMessageText('This place is already saved.')); break;
      case 'removed': showNote(uiMessageText('Bookmark removed. Music and playlists are unchanged.')); break;
      case 'unavailable': showProblem(uiMessageText('This saved place is unavailable. Its bookmark has been kept.')); break;
      case 'failed': showProblem(uiMessageText('Could not update saved places. Please try again.')); break;
      default: throw new TypeError(`SavedPlaces.notice(${notice})`);
    }
  },
  removed: (undo) => {
    const text = uiMessageText('Bookmark removed. Music and playlists are unchanged.');
    if (undo) showUndo(text, undo); else showNote(text);
  } });
savedPlaces.refresh();
catalogue.subscribe(({ prefixes }) => {
  if (prefixes.some((prefix) => ['modland:', 'asma:'].includes(prefix))
      && !$('browse').hidden && (browsePath[0] === 'saved' || saveablePlace(browsePath, archive.sources()))) savedPlaces.refresh();
  if (!prefixes.some((prefix) => ['modland:', 'asma:', 'modland-favourites:'].includes(prefix))) return;
  ++randomResourcesVersion;
  if (prefixes.some((prefix) => prefix !== 'modland-favourites:') || randomScope === 'favourites') prepareChangedRandom();
  requestRandomFilterRefresh();
});
addEventListener('focus', () => { if (randomView) refreshRandomAvailability(true); });
$('showqueue').onclick = openPlaybackQueue;
$('queue-source').onclick = () => openQueueSource();
$('queue-close').onclick = () => closePlaybackQueue({ focus: true });
$('queue-clear').onclick = clearPlaybackQueue;
$('queue-help').onclick = () => {
  $('queue-instructions').hidden = !$('queue-instructions').hidden;
  $('queue-help').setAttribute('aria-expanded', String(!$('queue-instructions').hidden));
};

played.subscribe(() => {
  if (played.revision.clearing) { historyPresentation = new Map(); learnedTitles = new Map(); heardTitles.clear(); }
  repaintHistoryPresentation();
  requestHistoryPresentation();
});
played.onFailure((error) => status(uiMessageText('Could not save History: {reason}', { reason: error.message })));
playlists.subscribe(() => { if (!$('browse').hidden && browsePath[0] === 'search') void refreshSearchAvailability(); });
catalogue.subscribe(() => { if (!$('browse').hidden && browsePath[0] === 'search') void refreshSearchAvailability(); });
window.addEventListener('focus', () => { if (!$('browse').hidden && browsePath[0] === 'search') void refreshSearchAvailability(); });

offlineAsma = new OfflineAsma({ storage: asmaArchive,
  urlForPath: (path) => archive.fileUrlFor(path.slice('asma/'.length), 'asma'),
  changed: (notify) => catalogue.subscribe(({ prefixes }) => { if (prefixes.includes('asma:')) notify(); }) });
asmaView = new AsmaView({ document, snapshot: () => offlineAsma.state, readIndex: () => archive.meta('asma'),
  icon: (kind) => iconSvg(ICON[kind]), open: (row) => { browseScrollView?.remember(row.dataset.browseKey); browsePath = ['asma']; void renderBrowse(); } });
offlineAsma.subscribe(() => { paintDownloadedMusic(); void asmaView.refresh(); });
window.addEventListener('focus', () => { void offlineAsma.refresh(); });
document.addEventListener('visibilitychange', () => { if (!document.hidden) void offlineAsma.refresh(); });

remoteMusic = new RemoteMusic({ cache: musicCache, fetch: (...args) => fetch(...args),
  inUse: () => [currentTrack()?.url, ...(readAhead?.ids ?? [])].filter(Boolean) });
readAhead = new PlaybackReadAhead(async (track, options) => {
  try {
    const bytes = await bytesOf(track, options);
    if (bytes) {
      const companions = await decoderCompanions(track, bytes, options) ?? [];
      await playbackNormalization.warm({ bytes, name: fileOf(track), companions }, options);
    }
    return bytes;
  } catch (error) { if (options.signal.aborted) throw error; return null; }
});
folderPrefetch = new FolderPrefetch({ mode: restoredCacheAhead.value,
  cached: (url) => cachedMusicTrack(url) || !!heldBytesOf({ url }),
  readLibrary: (url, options, cacheOnly) => cacheOnly ? remoteMusic.cachedBytes(url, options) : remoteMusic.bytes(url, options),
  fetch: async (track, options) => {
    const bytes = await bytesOf(track, options);
    if (!bytes) return false;
    if (!isUsf(bytes)) return true;
    await decoderCompanions(track, bytes, options);
    inspectUsfCache(track.url);
    return true;
  },
  changed: () => { paintDownloadedMusic(); renderCacheAhead(); } });
for (const radio of document.querySelectorAll('input[name="cacheahead"]')) radio.onchange = () => {
  folderPrefetch.setMode(radio.value);
  const failure = cacheAheadPreferences.write(folderPrefetch.mode);
  renderCacheAhead();
  if (failure) showProblem(uiMessageText('Could not save folder download settings: {reason}', { reason: failure.message }));
};
renderCacheAhead();
remoteMusic.subscribe(() => {
  for (const url of usfCache.keys()) if (!remoteMusic.has(url)) usfCache.delete(url);
  paintDownloadedMusic();
  if (musicCacheView?.body.isConnected) musicCacheView.render(remoteMusic.state);
});
window.addEventListener('focus', () => { void remoteMusic.refresh(); });
document.addEventListener('visibilitychange', () => { if (!document.hidden) void remoteMusic.refresh(); });

renderNothingPlaying();
holdBarLabels();
document.fonts?.ready.then(holdBarLabels);
if (!location.hash.slice(1)) showPanel('pair');

status(uiMessageText('ready — press Play or load some URLs'));
if (restoredStereoMix.failure) showProblem(uiMessageText('Could not restore playback settings: {reason}', { reason: restoredStereoMix.failure.message }));
if (restoredNormalization.failure) showProblem(uiMessageText('Could not restore playback settings: {reason}', { reason: restoredNormalization.failure.message }));
if (restoredPlaybackPreferences.failure) showProblem(uiMessageText('Could not restore playback settings: {reason}', { reason: restoredPlaybackPreferences.failure.message }));
if (restoredCacheAhead.failure) showProblem(uiMessageText('Could not restore folder download settings: {reason}', { reason: restoredCacheAhead.failure.message }));
pair();

/**
 * What was showing last time.
 *
 * **After `pair()` and before `fromFragment()`, and the order is the whole of it.** A link in the
 * address bar is somebody asking for *that* queue right now; anything restored from storage is
 * what they were doing yesterday, and yesterday must not win. So the restore runs first and the
 * fragment, if there is one, replaces it.
 */
// Read early so a refusal can be explained with it, and never fatal: without it the page still
// plays; it only cannot filter an index or say why a file will not open.
formatsReady().catch(() => {});

(async () => {
  const asked = editorAsked;
  try {
    await makePersistent();
    const id = await settings.get('active', PHONE);
    const playlist = await playlists.get(id);
    if (asked !== editorAsked) return;
    // **An empty playlist is restored too.** Requiring tracks holds only while every playlist
    // arrives full from the phone; one made empty on purpose would be dropped on reload, putting
    // "From the phone" back in front of the reader -- and that is the one list Browse will not
    // write into, so the tab they had just unblocked shuts again.
    if (playlist && id !== PHONE) {
      const tracks = hydratePlaylistTracks(playlist.tracks ?? []);
      workspace = workspace.selectPlaylist({ id, name: playlist.name, tracks });
      $('playlistname').textContent = playlist.name;
      setQueue(tracks, playlist.index ?? 0, { persist: false });
      showPanel(null);
      status(playlist.tracks?.length
        ? uiMessageText('{name} — where you left it', { name: playlist.name })
        : uiMessageText('{name} — empty. Browse for something to put in it.', { name: playlist.name }));
    }
  } catch (e) {
    // A private window, storage turned off, a second tab holding an old version. The page works
    // without any of this and saying so is better than a dialog nobody can act on.
    if (asked === editorAsked) status(uiMessageText('this browser is not keeping playlists: {reason}', { reason: e.message }));
  }
  fromFragment();
})();

// **A link opened in a tab that already has this page does not reload it.** Only the fragment
// changes, and the browser fires `hashchange` instead -- so without this, sending a second queue
// from the phone to an open tab appears to do nothing at all until the tab is reloaded.
addEventListener('hashchange', fromFragment);
