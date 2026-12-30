# B43 — Played before

> **A record, not the current state.** Last worked on 2026-12-20. What holds now is in [Status](STATUS.md) and
> [Architecture](ARCHITECTURE.md). "The owner" below is me, the author of the project.

Status: retained after owner phone acceptance; merged into `develop` with C100, 2026-10-11.
Recorded: 2026-10-07. Original wishlist entry: 2026-10-05.

The owner accepted the combined B43/B42/C100/C101 trial and authorised merging on 2026-10-11.
The original experimental criteria below remain the decision history, not a pending merge gate.

## User feedback and purpose

User-requested improvement, relayed and refined by the owner. On 2026-10-07 the owner explicitly
asked that this and B42 be recorded as user feedback being addressed. No individual reporter,
closed-test membership or completed implementation/test is inferred from that attribution.

Listeners want to recognise music they have already tried, including tracks they rejected after
a short listen. This is an informational status, not a rating, favourite or instruction to skip.
Keep the existing B43 identity in [WISHLIST.md](WISHLIST.md); do not create a duplicate feature.

## Experimental status — owner decision, 2026-10-07

The owner selected B43 for implementation as a trial of a user request, not a commitment to keep
the feature permanently. A technically correct implementation may still prove unhelpful and be
rejected. B42 remains unselected and is not part of this work.

Evaluate two distinct outcomes:

- **Technical correctness:** qualification, clearing, migration and rendering meet the agreed
  contract without regressions. Passing tests does not establish that the feature is useful.
- **Usefulness:** during ordinary listening, the owner/users can recognise previously explored
  tracks without distracting row decoration, confusing the marker with favourites/cache status,
  or needing more effort than the indication saves. The phone report determines this outcome;
  no positive verdict or testing duration is assumed in advance.

After the release-APK trial, record the actual feedback and the owner's decision: retain, revise,
or abandon as not useful. An abandoned experiment is a valid outcome, not a reason to invent
favourable feedback or quietly expand the feature. Record the feedback-to-decision trail even if
the code never merges. No telemetry or collection of listening data outside the device is added.

Keep the implementation isolated on its task branch and avoid coupling other features to it.
If it is abandoned before merge, leave it unmerged. A phone that has already received a newer
database schema must not be sent an older APK as a casual rollback: prefer a forward-compatible
build disabling/removing the experimental behaviour while preserving History, playlists and all
other user data. Do not lower the schema version or clear data to end the experiment. Any later
schema cleanup is a separate, tested migration. Merge and publication still require owner approval.

## Confirmed requirements

- Five seconds of actual playback or natural completion is enough to mark a track as listened to.
  The completion alternative was requested through user feedback on 2026-10-11 (C100).
- The indicator must be genuinely discreet. A small non-interactive icon or another subtle
  treatment is possible; do not add a prominent badge or extra button to every row.
- Do not skip, suppress, rank down or filter previously played tracks in Random. Its selection,
  heard queue, speculative preparation and navigation remain unchanged. **Amended 2026-12-18 (B76):** this
  stays the default; "Not heard yet" in Random's filter leaves them out while I have it on.
- Existing persistent History entries seed the status on the first run of the new version.
- Clearing History also clears the listened status; it must not survive in a separate hidden store.
- Hide the mark in playlist views only; show it in Browse/search and Random regardless of
  whether the track also belongs to a saved playlist.

## What the baseline code established (before B43)

- `data/HistoryStore.kt` stores one `play_history` row per `track_id`, with last-play time/count,
  metadata and no listened-duration field. History is not limited to its first visible page.
- `PlaybackController.recordPlayed` runs after opening the decoder and reading metadata, without
  waiting five seconds. It is also called when `opened.start()` returns false. Consequently, row
  presence alone cannot enforce the new five-second rule for future plays.
- `player/HistoryRecording.kt` deliberately avoids updating/reordering History while playing
  from History itself. Preserve that behaviour.
- `HistoryStore.clear` deletes the History rows. `RandomHistory` is a separate navigation queue,
  not the persistent evidence source for this feature.
- Baseline schema is 21; version **22 is reserved for B43** on `feature/played-before` (2026-10-07).

Existing rows have no evidence of their listening duration. Accept them as legacy listened
entries because the owner requested seeding from History; do not claim that they met five seconds.

## Recommended implementation shape

Keep History as the single persistent source. Add a qualification field to its existing row,
rather than an independently maintained duplicate list. A transactional one-time migration marks
existing rows as qualified; new rows start unqualified. Preserve qualification when the current
History upsert refreshes metadata, time and count. Do not silently change when entries appear in
History merely to implement the marker.

Use a small framework-independent playback qualification state machine, with an injected
monotonic clock and a playback-generation token. Feed it playback start/progress, pause/resume,
stop/failure, track changes and History-clear events. Count elapsed active playback, not download
time, time paused, elapsed time since selecting a row, or the seek position. Background/screen-off
playback counts. Prefetch and decoder opening alone never qualify a track.

Mark a row once when the threshold is reached, without changing its last-play time/count or
reordering an open History screen. Queries should resolve status for visible track IDs in batches
off the main thread, with invalidation after qualification and clearing; no query per composed row,
whole-history reload every playback tick, or network fetch to decide the marker.

Serialize History recording, qualification and clearing, or use an equivalent generation guard:
a write queued before Clear must not restore a cleared status afterwards. Clear also invalidates
in-memory indicators and pending bootstrap/read results. Never seed again merely because the
qualified set is empty. Keep playlists, favourites, bookmarks and the Random queue intact.

## Rules confirmed by the owner — 2026-10-07

1. **Outside the playlist:** hidden in playlist views, visible in Browse, search and Random
   regardless of playlist membership.
2. **Short tracks:** the original five-second-only rule was superseded by user feedback on
   2026-10-11: a naturally completed short track also qualifies. A skip, failed start, empty audio
   or seek to the end is not evidence of completion listening.
3. **Accumulation and identity:** cumulative active time within one playback occurrence
   (pause/resume keeps it; moving to a different track resets it), a file-level mark using existing
   track identity, no per-subsong marks and no cross-source hash deduplication.
4. **Clear during playback:** cancel the current occurrence's eligibility until a
   new playback begins, so the clear action is not immediately undone by the still-playing track.
5. **Visual treatment:** a small neutral history glyph with a localised accessibility description
   and an explanation in track details. The owner requested trying it below the cache phone in
   Browse and below the ordinal/play symbol in Random (2026-10-07), instead of beside metadata. It is a
   status, not an icon-only action. Do not dim the whole row or rely solely on colour. Approve its
   appearance on a release APK in both themes; the final visual design is not settled here.

## Work stages and acceptance evidence

1. **Analysis and agreed contract:** resolve the choices above, inspect every playback entry point
   and identity mapping, and reserve a schema version against current develop before changing it.
   Record expectations for clear/late-write ordering and old History imports.
2. **Storage and qualification:** implement the pure state machine and History qualification.
   Test 4.999/5 seconds, pause/resume, seek, stop/failure, rapid switching, repeated playback,
   background progression, History-origin playback and clear while a write is pending. Verify
   the tests fail when the threshold/generation protections are deliberately broken.
3. **Migration:** test against real SQLite with existing rows, empty History and repeated database
   opens. Preserve timestamps/counts/metadata and unrelated user data. A qualified row must stay
   qualified after a metadata upsert. Export schemas; never use destructive migration/downgrade.
4. **Presentation:** add batched status reads and discreet PL/EN presentation only in the agreed
   views. Test updates without reopening, clearing while the view is open, accessibility, long
   titles and both themes. Prove Random selection/navigation and playlist behaviour are unchanged.
5. **Handoff:** full project tests and lint, minified test-signed release APK in `dist/`, local PR
   description with the feedback, mechanism, implementation and evidence. The owner checks the
   release on a phone; record the actual result before requesting merge approval.

Phone scenarios: an old History item is marked after upgrade; a fresh item skipped before five
seconds is not; five seconds qualifies it; pausing/seeking does not fake listening; Clear removes
marks without deleting playlists; restart does not resurrect cleared legacy marks; Random still
draws previously heard tracks normally. Short-track and playlist scenarios follow the decisions above.

## Boundaries and workflow

Android only in this task; web parity, listened-only filters, automatic Random exclusions, manual
ratings and favourites changes are not included. The owner has selected this task as an experiment;
the remaining rule choices were confirmed before coding. Use its own `feature/played-before` branch from
current develop, independently of B42. Keep a feedback → analysis → implementation → PR/handoff →
user test record, with separate commits for verified stages. Push/publication remain the owner's
actions; merge requires explicit approval. Update this plan, WISHLIST and STATUS truthfully.

Relative effort/risk: higher than B42 because playback timing, existing History semantics,
migration and clearing races all meet in this change.

## Implementation evidence — 2026-10-07

The candidate adds schema 22 and a qualification flag in History, a pure listening-time state
machine, serialized writes and guarded batched reads. Browse/Random use a neutral 12 dp history
glyph with PL/EN accessibility text; track details explain the rule. Playlist views omit it.
The second visual trial moves the glyph to a fixed lower slot in the leading column, keeping its
position when the cache phone is absent. Selection replaces the status column with a checkbox.
No Random selection or navigation rules were changed. Exported schemas 1–22 are checked against
real SQLite; the new migration additionally checks populated user data.

The local [PR/handoff](https://github.com/przunk/protracktor/blob/2c35319cfa8b665398a36141248b45544bd68ebe/docs/PR_B43_PLAYED_BEFORE.md) records verification and the phone checklist.
Host tests and render inspection cannot settle phone behaviour or usefulness. Both trial outcomes
remain pending; no retention decision, merge approval or publication is implied.
