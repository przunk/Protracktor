// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

const timer = (ms) => new Promise((done) => setTimeout(done, ms));

/** Steps a page is given after the time is up: opening a tune takes it some twenty, one after another. */
const STEPS = 40;

/**
 * Waits [ms], then until the page has had time to work in as well (`docs/STATUS.md` C133).
 *
 * The page answers in many short steps, each begun when the last has ended: storage, a fetch, a timer. On a
 * busy computer this process stands still for longer than the wait itself, and the wait is over before the
 * steps have been taken. So steps are counted too: every turn here lets everything that is ready take one.
 */
export const after = async (ms = 0) => {
  await timer(ms);
  for (let step = 0; step < STEPS; step++) {
    await new Promise((done) => setImmediate(done));
    await timer(0);
  }
};
