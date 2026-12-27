// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
import { joinUiText } from './ui-message.js';
import { setUiText, setUiAttribute, makeUiText } from './ui-text.js';
import { message as uiMessageText } from './i18n.js';
import { bindTrackGestures } from './row-gestures.js';
import { PendingReorder } from './queue-reorder.js';

/** Keyed presentation of the production plan; this component never owns transport or storage. */
export class QueueView {
  constructor({ root, list, source, empty, repeatNote, icon, sourceLabel, subtitle, displayTrack = (track) => track,
    titleOf = (track) => track.name, lengthOf = () => 0, clock = String,
    onPlaySource, onPlayManual, onAdd, onRemove, onInfo, onMove, onMenu }) {
    Object.assign(this, { root, list, source, empty, repeatNote, icon, sourceLabel, subtitle, displayTrack, titleOf, lengthOf, clock,
      onPlaySource, onPlayManual, onAdd, onRemove, onInfo, onMove, onMenu });
    this.nodes = new Map();
    this.currentKey = null;
    this.exitId = 0;
    this.plan = null;
    this.reorder = new PendingReorder({ list, generation: () => JSON.stringify([
      this.plan?.schedule.generation, this.plan?.schedule.current?.id,
      this.plan?.context.currentEntryId, this.plan?.context.visibleIndices.map((i) => this.plan.context.entryIds[i]),
    ]),
      rows: () => (this.plan?.schedule.pending ?? []).flatMap((request) => {
        const node = this.nodes.get(`manual:${request.id}`); return node && !node._exit ? [{ id: request.id, node }] : [];
      }), move: onMove, onStart: () => { for (const node of this.nodes.values()) node._animation?.cancel(); },
      onStop: ({ id, focus }) => { if (!this.rendering && this.plan) {
        const scroll = list.scrollTop; this.render(this.plan); list.scrollTop = scroll;
        if (focus && !root.hidden) this.nodes.get(`manual:${id}`)?._grip?.focus({ preventScroll: true });
      } } });
  }

  get dragging() { return this.reorder.active; }

  get reducedMotion() { return this.root.ownerDocument.defaultView.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches ?? false; }

  play(node) {
    if (node._exit || node._row.track.local) return;
    const row = node._row;
    if (row.kind === 'manual') this.onPlayManual(row.request.id);
    else this.onPlaySource(row.id, node._generation);
  }

  historyOrigin(row) { return row.kind === 'manual' ? row.request.fromHistory : this.plan.context.fromHistory; }

  menu(node, anchor = node) {
    if (node._exit) return;
    const row = node._row;
    const pending = this.plan.schedule.pending;
    const at = row.kind === 'manual' ? pending.findIndex((entry) => entry.id === row.request.id) : -1;
    const items = [
      [uiMessageText('Information'), () => this.onInfo(this.displayTrack(row.track)), !row.track.local, 'info'],
      [uiMessageText('Add to queue'), () => this.onAdd(this.displayTrack(row.track), this.historyOrigin(row)), !row.track.local, 'add'],
      [uiMessageText('Remove'), () => this.onRemove(row, node._generation), true, 'remove'],
    ];
    if (at >= 0) {
      items.push([uiMessageText('Move earlier'), () => this.onMove(row.request.id, pending[at - 1].id), at > 0, 'up']);
      items.push([uiMessageText('Move later'), () => this.onMove(row.request.id, pending[at + 1].id), at + 1 < pending.length, 'down']);
    }
    this.onMenu(items, anchor);
  }

  create(key) {
    const document = this.root.ownerDocument;
    const node = document.createElement('li');
    node.classList.add('track', 'queue-track');
    node.dataset.key = key;
    const origin = document.createElement('div'); origin.className = 'queue-origin';
    const text = document.createElement('div'); text.className = 'text'; text.tabIndex = 0; text.setAttribute('role', 'button');
    const title = document.createElement('div'); title.className = 'title';
    const meta = document.createElement('div'); meta.className = 'meta';
    const length = document.createElement('span'); length.className = 'length';
    text.append(title, meta); node.append(origin, text, length);
    node._elements = { origin, text, title, meta, length };
    node.onclick = () => this.play(node);
    node.oncontextmenu = (event) => { event.preventDefault(); this.menu(node); };
    text.onkeydown = (event) => {
      if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); this.play(node); }
      if (event.key === 'ContextMenu' || event.key === 'F10' && event.shiftKey) {
        event.preventDefault(); event.stopPropagation(); this.menu(node);
      }
    };
    node._disposeGesture = bindTrackGestures(node, {
      icon: this.icon, addLabel: uiMessageText('Add to queue'), removeLabel: uiMessageText('Remove'),
      onAdd: () => this.onAdd(this.displayTrack(node._row.track), this.historyOrigin(node._row)),
      onRemove: () => this.onRemove(node._row, node._generation),
      onLongPress: () => this.onInfo(this.displayTrack(node._row.track)),
      canSwipe: () => !node._exit && !this.dragging,
      canAdd: () => !node._row.track.local,
      canLongPress: () => !node._exit && !node._row.track.local && !this.dragging,
    });
    return node;
  }

  update(node, row, generation, hasSourceRows) {
    node._row = row; node._generation = generation;
    node.dataset.kind = row.kind;
    node.dataset.url = row.track.url;
    node.dataset.request = row.kind === 'manual' ? row.request.id : '';
    node.classList.toggle('playing', row.playing);
    node.classList.toggle('manual', row.kind === 'manual');
    node.classList.toggle('inserted', row.kind === 'manual' && hasSourceRows);
    node.classList.toggle('local', !!row.track.local);
    node.setAttribute('aria-current', row.playing ? 'true' : 'false');
    const { origin, text, title, meta, length } = node._elements;
    const shown = this.displayTrack(row.track), name = this.titleOf(shown), seconds = this.lengthOf(row.track);
    length.hidden = !(seconds > 0); if (seconds > 0) length.textContent = this.clock(seconds);
    origin.innerHTML = (row.playing ? this.icon('play') : '')
      + (row.kind === 'manual' ? this.icon('add') : !row.playing ? this.icon('source') : '');
    if (title.textContent !== name) title.textContent = name;
    const subtitle = this.subtitle(shown);
    if (meta.textContent !== subtitle) meta.textContent = subtitle;
    setUiAttribute(text, 'aria-label', joinUiText(name, row.kind === 'manual' ? joinUiText(" · ", uiMessageText('Manually queued')) : ''));
    text.setAttribute('aria-disabled', row.track.local ? 'true' : 'false');
    const at = row.kind === 'manual' ? this.plan.schedule.pending.findIndex((entry) => entry.id === row.request.id) : -1;
    if (at >= 0 && this.plan.schedule.pending.length > 1) {
      if (!node._grip) {
        const grip = node.ownerDocument.createElement('button');
        grip.className = 'queue-grip';
        grip.innerHTML = this.icon('grip'); grip.append(makeUiText(grip.ownerDocument, uiMessageText('Reorder')));
        grip.onclick = (event) => { event.stopPropagation(); this.menu(node, grip); };
        grip.onkeydown = (event) => {
          if (!['ArrowUp', 'ArrowDown'].includes(event.key)) return;
          event.preventDefault(); event.stopPropagation();
          const pending = this.plan.schedule.pending;
          const at = pending.findIndex((entry) => entry.id === node._row.request.id);
          const target = pending[at + (event.key === 'ArrowUp' ? -1 : 1)];
          if (at >= 0 && target) this.onMove(node._row.request.id, target.id);
        };
        node.querySelector('.swipe-surface').append(grip);
        node._grip = grip;
        node._disposeReorder = this.reorder.bind(grip, node, row.request.id);
      }
      setUiAttribute(node._grip, 'aria-label', uiMessageText('Reorder {name}', { name }));
    } else if (node._grip) { node._disposeReorder(); node._grip.remove(); node._grip = null; }
  }

  render(plan) {
    this.rendering = true;
    this.plan = plan;
    setUiText(this.source, () => this.sourceLabel(this.plan.context.source));
    const rows = plan.schedule.rows(plan.context);
    const hasSource = rows.some((row) => row.kind === 'source');
    const keyOf = (row) => row.kind === 'source' ? `${plan.schedule.generation}:${row.key}` : row.key;
    const wanted = new Set(rows.map(keyOf));
    const before = new Map([...this.nodes].map(([key, node]) => [key, node.getBoundingClientRect()]));
    this.reorder.validate();
    if (!this.reorder.active) this.reorder.clearPreview();
    const listRect = this.list.getBoundingClientRect();
    for (const [key, node] of this.nodes) {
      if (wanted.has(key) || node._exit) continue;
      const token = ++this.exitId;
      node._exit = token;
      node.inert = true;
      node.setAttribute('aria-hidden', 'true');
      node.setAttribute('aria-current', 'false');
      node._elements.text.tabIndex = -1;
      if (node._grip) node._grip.disabled = true;
      node.style.cssText = `position:absolute;top:${before.get(key).top - listRect.top + this.list.scrollTop}px;left:0;right:0;pointer-events:none`;
      const finish = () => {
        if (node._exit !== token) return;
        node._disposeReorder?.(); node._disposeGesture(); node.remove(); this.nodes.delete(key);
      };
      if (!this.reducedMotion && node.animate) {
        node._animation?.cancel();
        node._animation = node.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 160, fill: 'forwards' });
        node._animation.finished.catch(() => {}).then(finish);
      } else finish();
    }
    let cursor = this.list.firstElementChild;
    for (const row of rows) {
      const key = keyOf(row);
      let node = this.nodes.get(key);
      if (!node) { node = this.create(key); this.nodes.set(key, node); }
      if (node._exit) {
        node._exit = null; node._animation?.cancel(); node.style.cssText = '';
        node.inert = false;
        node.removeAttribute('aria-hidden'); node._elements.text.tabIndex = 0;
        if (node._grip) node._grip.disabled = false;
      }
      this.update(node, row, plan.schedule.generation, hasSource);
      if (!this.dragging) {
        while (cursor?._exit) cursor = cursor.nextElementSibling;
        if (cursor !== node) this.list.insertBefore(node, cursor);
        cursor = node.nextElementSibling;
      }
    }
    if (!this.reducedMotion && !this.dragging) for (const row of rows) {
      const key = keyOf(row), node = this.nodes.get(key), previous = before.get(key);
      if (!previous || !node.animate) continue;
      const y = previous.top - node.getBoundingClientRect().top;
      if (Math.abs(y) > 0.5) { node._animation?.cancel(); node._animation = node.animate(
        [{ transform: `translateY(${y}px)` }, { transform: 'translateY(0)' }], { duration: 220 });
        node._animation.finished.catch(() => {});
      }
    }
    this.empty.hidden = rows.length > 0;
    this.repeatNote.hidden = !(plan.context.order.repeat === 'one' && plan.schedule.pending.length);
    const current = rows.find((row) => row.playing);
    const key = current ? keyOf(current) : null;
    if (!this.dragging && !this.root.hidden && key && key !== this.currentKey) this.nodes.get(key)?.scrollIntoView?.({ block: 'nearest' });
    this.currentKey = key;
    this.rendering = false;
  }

  revealCurrent() {
    const current = this.nodes.get(this.currentKey);
    if (current) this.list.scrollTop = current.offsetTop;
  }
}
