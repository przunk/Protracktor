# Nintendo 64 USF review follow-up

> **A record, not the current state.** Last worked on 2026-12-23. What holds now is in [Status](STATUS.md) and
> [Architecture](ARCHITECTURE.md). "The owner" below is me, the author of the project.

2026-12-10 · Working plan for `fix/n64-usf-review`, based on the [PR #4][pr] head `0843b7d3`.
The two PR commits are the starting point. Implement and verify the corrections on this branch,
then prepare it for integration with the latest `develop`. Keep the author’s commits intact.

## Implementation record

- The branch carries the decoder budget, bounded library reads, interruptible WEB seek, complete
  cache checks and paired handoff. The local `develop` changes are integrated on the review branch.
- The real `Main Title` fixture passed PCM, seek, EOF and loudness checks against the rebuilt engine.
  A headless Chromium worklet test also replaced an active seek with a one-second target and opened
  another track while a second seek was pending. Audio output was muted in that test.
- The usual WASM gate decodes an original generated test tone. Real catalogue fixtures stay outside
  git and can be added to the gate through `PROTRACKTOR_USF_FIXTURE_DIR`, as described in
  [format notes](PLAN_FORMATS.md).
- **Checked on 2026-12-10, after the work above** (logs and tools in `dist/evidence/n64-review/claude/`):
  - the full suite forced with `--really` on `621a71a1`, with the web engine rebuilt from this branch:
    1,771 tests, 1,436 page checks, 57 engine checks, lint clean. The five page failures in
    `dist/evidence/n64-review/page-esm.log` did not recur in the suite's own ESM run of the same checks;
    they read as the known intermittent page checks (`docs/STATUS.md` C133), not as a USF regression.
    The documented default `node scripts/check-page.mjs` passes, 1,435 checks.
  - **The emulator budget against real music**: LazyUSF2 built on the host with a counting stand-in for
    `execution_limit.h`, all 229 Banjo-Kazooie tracks from Modland opened with `bk64.usflib` through the
    real `usf_backend.cpp` and played for up to a minute in 1,024-frame calls. Most dispatches in one
    call: 56,349 to open, 960,150 to render, against a budget of 8,388,608 -- about 8.7 times the
    worst; none refused. One game only; other drivers may need more.
  - **An existing checkout gets LazyUSF2**: a copy of ZXTune at the pinned revision with the sparse list
    from before the PR and no `3rdparty/lazyusf2`, run through `scripts/fetch-zxtune.py`, ends with the
    emulator and all seven substitutions, byte-identical to the build tree.
  - The release APK (1728, `621a71a1`) carries the work limit and the rate check in all three ABIs;
    the web package was built from the same commit.
- **On the phone, 2026-12-11, APK 1728** (Banjo-Kazooie from Modland, as I reported it):
  first play and a change of tune, a long seek, information about another tune during playback and
  an ordinary MOD all work. Played from an author's folder, USF works and its tunes are marked as on
  the phone. Played from Search results (Modland, Ultra64, a search for the composer), the first
  tune of a game often stayed silent with no message until tapped many times, and the on-phone
  marks were inconsistent, also for Donkey Kong 64 tunes that had been played. The local-file
  check (SAF, a `.miniusf` beside its library) was not done on the phone; the browser checks are
  still to come.
- **Why, read from the code** (not reproduced on a phone): an author's folder fetches its tunes
  ahead with their libraries, so a tap there finds `bk64.usflib` already cached; Search fetches
  nothing ahead (only folders do), so the first tap fetches the library -- 970 KB, 1.8 s from this
  machine and far longer at the Modland speeds measured on a phone before. The loading indicator
  went off when the track arrived, before the library, so that wait looked like a tap that did
  nothing, and each further tap started waiting again while the shared download carried on. The
  marks were refreshed only by the opening that reached its library; one abandoned for another
  tune never refreshed them, so a library that arrived late left its tunes unmarked. Tunes in
  Search that were never played or fetched in their folder are unmarked by design.
- **Fixed on 2026-12-11:**
  - `TrackFiles.readForOpening` keeps loading on until the libraries are in (also for a
    read-ahead USF copy) and ends it on every failure (since 2026-12-23 the opening as a whole does this, in
    `PlaybackController.load`; `docs/STATUS.md` C155);
  - `RemoteFiles` reports each file it stores, from the shared download itself, and a stored
    `.usflib` refreshes the on-phone marks;
  - a host test reads a local track's library from its folder and reports a missing one as
    incomplete.
  Each rule was broken once and its test failed (`dist/evidence/n64-review/claude/breaks.txt`),
  including the old order of the loading indicator. Not checked: the controller lines that pass
  loading to the screen and wire the stored-file report (no test opens a real tune), and the
  Android lookup of a sibling document, which needs a real document provider.
- **On the phone, 2026-12-11, APK 1730** (as I reported it): playing Diddy Kong Racing's first tune
  from its folder still took about 15 s to start, with the play icon showing and no loading
  indicator, while the screen stayed responsive. That does not match the code of this build, which
  shows loading for the whole library fetch; the cause is **not known**. On a second try, USF marks
  did appear in Search, but 4-5 s after the tune could already be played, and fetching ahead in
  folders worked. MOD files found in Search are marked as before. Search results are not fetched
  ahead, by design.
- **The late marks, read from the code and measured in part:** every on-phone pass read the whole
  cached library again for each USF row whose tune was cached, one row after another -- 229 reads of
  the same megabyte for Banjo-Kazooie -- and the marks are published only when the pass ends.
  Naming a library's own libraries is not the cost: under 0.01 ms on the host for both games'
  libraries. **Fixed:** `TrackFiles.UsfCacheCheck` lets one pass read and name each library once
  for all its tunes; a new pass starts fresh, so a library that arrives later is seen. Each part was
  broken once and its test failed (`dist/evidence/n64-review/claude/breaks-2.txt`). How long a pass
  now takes on the phone is not measured.
- **On the phone, 2026-12-11, APK 1731** (as I reported it): USF marks in Modland's Search and
  folders show correctly now; no new problem seen. Whether the 15-second start recurs was not
  reported.
- Device acceptance for the 15-second start, SAF, offline playback and paired handoff remains open.

## 1. Bound emulator work and recover playback (P1)

[`usf_backend.cpp`][backend] runs the emulator during open and render. LazyUSF2 can wait for audio
indefinitely if emulation keeps running without returning samples or an error. On the web,
[`processor.js`][worklet] opens and describes files in the AudioWorklet. The current page watchdog
can report a timeout while the worklet is still occupied. Android also calls the decoder from its
audio callback during playback.

- Start by evaluating a work budget inside the interpreter. It must take effect during startup and
  when rendering produces no samples. A timeout wrapped around the native call cannot enforce this
  on its own. If the required change is too invasive, evaluate isolation in a worker that can be
  stopped and replaced. Cover the Android and web callers explicitly.
- Return a clear decoder error on exhaustion. Make sure transport, Random and metadata inspection
  recover cleanly. Inspection of another track must preserve the currently playing track.
- Verify that a test with a stand-in that produces no audio exercises the budget and the error
  path. A normal USF plays afterward without restarting the app or reloading the tab. Measure
  startup and render work on working USF files to verify that the budget allows normal playback.

## 2. Enforce the library byte budget at the read boundary (P2)

[`TrackFiles.kt`][files] and [`usf-companions.js`][companions] apply the 32 MiB total after a library
has been fully read. The new library lookup can read from the network, disk cache, Android document
providers or catalogue archives.

- Pass the remaining budget into each read. Check the size of cached files or blobs before
  materializing them. Stream network responses, SAF documents and archive entries with a bounded read.
  Check bytes as they arrive, including when a source cannot report its size. Close rejected streams
  and avoid publishing incomplete cache entries. Preserve cancellation and shared-download ownership.
- Distinguish exceeding the limit from a missing library. Keep the existing sibling-name checks and
  library-count limit. Leave unrelated media reads on their current path.
- Test exact-budget success, a single library larger than the remainder, and several
  individually valid libraries that exceed it together. Confirm that missing and oversized files
  produce distinct outcomes on both hosts.

## 3. Make USF seeking interruptible in WEB (P2)

[`UsfBackend::seek`][backend] emulates the intervening audio synchronously. A WASM probe took about
2.35 seconds to seek from 0.5 s to near the end of *Banjo-Kazooie — Main Title* (68 s). The web
worklet cannot process other transport messages during one call. Android already has a mechanism to
abandon a seek when a newer request replaces it.

- Reuse the web transport's request ownership and keep the latest seek target. Divide USF seek work
  into bounded steps that allow control messages to run, or run the seek away from the AudioWorklet.
  Publish the result only for the current decoder and request. Keep the existing progress indicator.
- On a longer real USF, use two seeks in quick succession, then exercise `Pause`, `Next`
  and closing the track while a seek is in progress. The most recent valid request determines the
  position. Commands act without waiting for the discarded seek to finish. Check seeks forward and
  backward, playback on resume and ordinary seeking in another format.

## 4. Correct the offline indicator and folder download (P2)

[`BrowseCache.kt`][browse-cache] and the [web cache indicator][web-cache] currently treat the primary
file as the unit of availability. A cached `.miniusf` may still need one or more libraries.

- Reuse library resolution to determine the complete dependency set. Include it in folder prefetch
  within the existing budget and network settings. Deduplicate libraries shared by multiple tracks.
  Report offline availability only while the primary file and all required libraries are retained.
  Refresh that result after eviction or clearing the cache. Use the same notion of a ready track
  when prefetching for playback and normalization.
- On Android and WEB, prefetch a soundtrack with two tracks sharing one library and
  play both offline. Repeat with the library absent or evicted. The badge must reflect whether the
  complete track is retained in each case.

## 5. Handle local USF in the paired browser handoff (P2)

[`PlaybackController.kt`][controller] and [`WebRemote.kt`][handoff] send the primary bytes of a local
file with no libraries. The [web resolver][companions] cannot load those libraries from the phone's
`content:` URI. Confirmed with a real `.miniusf` file and the web resolver.

- Resolve the required libraries from the same authorized source before packing the handoff. Send a
  complete set within the existing 8 MiB raw-byte budget when the protocol supports it safely.
  Otherwise use the existing unavailable-row and partial-transfer feedback instead of reporting
  delivery as playable. Keep old payloads readable and leave URL-only catalogue transfer intact.
- Pair Android and WEB and send a local `.miniusf` with its library, then try with the
  library missing or with the package over budget. Check a self-contained `.usf`, an ordinary local
  MOD, and a Modland URL in the same transfer. A row is playable only when the browser has what its
  decoder needs.

## 6. Restore the documented page test and cover successful USF playback (P3)

- Restore `node scripts/check-page.mjs`. The default path strips the USF import and throws
  `missingUsfLibrary is not defined`. Prefer a single ESM entry point if the supported Node version
  and callers allow it. Run the default invocation and the project suite invocation.
- Extend [`check-usf.mjs`][usf-check] beyond refusal tests. Give the usual native/WASM test run a
  reproducible positive case that checks library resolution, finite audible PCM, seek, EOF and
  loudness measurement. Use a fixture with clear redistribution permission in the repository. Keep
  Modland fixtures outside git and use them for the separate real-catalogue check.

## Integration and acceptance

1. Implement in focused commits. For each change, show that its regression check detects the failure
   and then passes with the fix. Record device and browser checks at their actual verification level.
2. Test against the current `develop` before handoff. Run the full project suite and lint with a
   freshly built web engine that includes USF. Build the release test APK and the web package into
   `dist/`. Confirm that an existing Android checkout can refresh the ZXTune dependency to obtain
   LazyUSF2. Keep the application version on the normal release schedule.
3. Use *Banjo-Kazooie — Nintendo & Rare Logo* and *Main Title* from [Modland][banjo] with
   `bk64.usflib` for the phone and browser check. Cover first play, track changes, long seek, offline
   playback, information while another track plays, and local file transfer. Include a short smoke
   check of an existing format on both platforms.
4. Transfer lasting build and behavior notes to the relevant project docs. This working plan can
   leave the integration branch after its acceptance checks have been recorded. Merge and deployment
   are separate steps after acceptance.

[pr]: https://github.com/przunk/Protracktor/pull/4
[banjo]: https://modland.com/pub/modules/Ultra64%20Sound%20Format/Grant%20Kirkhope/Banjo%20Kazooie/
[backend]: ../native/backends/usf/usf_backend.cpp
[worklet]: ../web/src/processor.js
[files]: ../app/src/main/kotlin/com/przunk/protracktor/player/TrackFiles.kt
[companions]: ../web/src/usf-companions.js
[browse-cache]: ../app/src/main/kotlin/com/przunk/protracktor/player/BrowseCache.kt
[web-cache]: ../web/src/app.js#L1980
[controller]: ../app/src/main/kotlin/com/przunk/protracktor/player/PlaybackController.kt
[handoff]: ../app/src/main/kotlin/com/przunk/protracktor/net/WebRemote.kt
[usf-check]: ../scripts/check-usf.mjs
