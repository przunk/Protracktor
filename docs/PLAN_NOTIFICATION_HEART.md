# B48 — notification playlist heart

> **A record, not the current state.** Last worked on 2026-11-08. What holds now is in [Status](STATUS.md) and
> [Architecture](ARCHITECTURE.md). "The owner" below is me, the author of the project.

## Current closeout — 2026-10-14

The owner reported no objections and authorized merging. B48 entered develop at `61886e7`,
followed by stacked B46 at `7111c47`. The merged tree matches `4c0a28b`; application sources match
the offered `ea04525` APK. The 852-test gate and lint recorded below apply to those same sources;
they were not rerun for tree-identical merges or documentation. Overall acceptance does not supply
individual phone checklist results or device/Android/installed-build details. No new APK, push,
master/tag/AAB or store changes. Pending entries below are historical checkpoints.

Selected 2026-10-13 from real app-user feedback relayed by the owner. Branch
`feature/notification-playlist-heart`, based on develop `debb00d`. B46 will use a second branch
starting here, explicitly approved by the owner so a single APK can test both. No merge before
owner acceptance.

## Selected behaviour

- Outlined heart adds the displayed current file to the selected playlist. Filled heart means
  membership; pressing it never removes a track or adds a duplicate.
- Immediately save the playlist's entire working contents, including prior unsaved edits. This
  exception is deliberate: notification use may happen in the background/on a locked screen.
  Normal Browse additions and the ordinary Save/Revert contract stay unchanged.
- Use existing `sameFileAs` identity, not title or subsong identity. Random/Browse playback does
  not change the destination: the selected playlist owns the saved tracks.
- Bind requests to the displayed track and playlist. Reject stale, loading/unrestored or missing
  targets with feedback. A pending save does not restart playback or accept overlapping presses.
- Preserve the C103 snapshot, serialization and invalidation guards. Confirm success only after
  persistence; failures retain the added working track as an unsaved edit for retry.
- Provide outlined/filled icons and PL/EN labels in both the legacy notification actions and the
  session custom action. Android 13+ derives media controls from PlaybackState; see
  [platform media-control behaviour](https://developer.android.com/about/versions/13/behavior-changes-13#media-controls)
  and [custom action builder](https://developer.android.com/reference/android/media/session/PlaybackState.CustomAction.Builder).
  Actual lock-screen placement remains a phone check, not guaranteed by the host.
- No new favourites collection, migration, dependency, WWW control or decoder change.

## Verification and handoff

Test the production workflow with fake persistence, including transient/results playback,
duplicates, prior edits, failures, pending work, stale actions and transport continuity. Test
actual Android PendingIntent/custom-action payloads and PL/EN labels on the host. Exercise the
real PlaylistSession completion path and its existing C103 safeguards. Deliberately disconnect
acceptance/persistence or payload binding and require test failures, then restore sources.

The full forced test/lint gate and clean-source minified release APK follow on the stacked B46
branch. Owner checks the expanded notification/lock screen while playing and paused, playlist
membership, restart durability, prior edit saving and unchanged playback. Installed build/device
and scenario outcomes must be recorded only when supplied. No phone result is established yet.

## App-language correction — 2026-10-13

Final inspection found that service/application contexts do not receive MainActivity's language
wrapper. Testing only a Polish resource configuration had missed the actual saved app selection.
A regression using `AppLocale.select` failed on both SDK 29 and 33 before the correction (2/14).
New labels and background feedback now resolve resources through `AppLocale.wrap` on invocation.
The new checks also switch back to English; no service restart is needed to resolve new text.
The original transport/channel labels are outside this feature's changes.

**Checked:** all 67 focused checks passed after correction: 10 domain, 16 SDK 29/33 adapter/locale
and 41 session checks, zero failures/errors/skips. The full combined gate passed again on rebased B46;
the final APK is recorded below. The earlier 1.3.0/1154 APK from `9583569` lacks this correction
and is not the final trial artifact. Actual service delivery and phone language behaviour remain
**not checked**. Only local unpublished feature history is updated; develop/master are unchanged.

## Host implementation checkpoint — 2026-10-13

Implemented the pure acceptance/save workflow, session write completion, two platform actions,
immutable URI payload binding and PL/EN feedback. Focused host checks passed 63 tests: 10 domain
checks, 12 Android action checks (six each on SDK 29/33), and 41 real PlaylistSession checks.
The latter include workflow-to-session persistence and earlier working edits. Removing stale/busy
acceptance, URI PendingIntent identity and truthful persistence completion failed 7/63 checks
(2 domain, 4 Android and 1 session). All three sources were restored and SHA-256 compared;
the final focused rerun again passed 63 with zero failures/errors/skips.

No actual PlaybackService lifecycle, real MediaController/SystemUI delivery, lock-screen layout or
phone persistence result is established by those host checks. Full gate and combined APK were prepared on
B46's explicitly approved stacked branch. Evidence: ignored `dist/evidence/notification-search-verification/`.

## Combined host verification — 2026-10-13

The approved stacked B46 branch passed the final forced gate in 331 s: 829 unit
tests in 111 suites, no failures/errors/skips, lint 0 errors/72 warnings, plus the existing web,
native audio, resources and loopback checks. It used temporary per-class worker isolation after
two interrupted shared-worker Compose timeout attempts; no JDK/repository settings or exclusions
changed. [Full evidence and limits](PLAN_RECENT_SEARCHES.md). This does not establish service or
notification behaviour on a phone. The combined clean-source release APK is ready; owner acceptance
remains pending. No merge or push.

Bypassing only feedback's app-language wrapper subsequently failed 2/16 adapter checks (SDK 29/33).
The production source was restored and SHA-256 compared; all 16 passed again. Final full-gate
sources are unchanged, and these checks still do not run the actual service/SystemUI lifecycle.

**Combined trial APK:** **1.3.0 (1154)** from clean source `1452309`, built in 35 s:
`dist/protracktor-release-1.3.0-1154-1452309-20261013-224501.apk`.
Non-debuggable, R8-minified, APK v2 test signature verified, matching the accepted stereo trial;
new heart/search resources survive shrinking. [Artifact checks](STATUS.md) and
[phone scenarios](TESTING.md) distinguish host construction from actual SystemUI/service use.
Develop/master, schema and store publication are unchanged; the subsequent handoff is docs-only.

## Owner-reported placement correction — 2026-10-13

After the combined trial handoff, the owner reported that the heart occupies the left-hand
Previous position when Previous is unavailable, then moves right when Previous becomes available.
The intended position is always after Next. Device/Android version and installed build were not
separately supplied; this is real owner feedback, not an agent reproduction on a phone.

Android 13+ fills unreserved transport slots with custom actions. The initial implementation
omitted both session slot reservations. Reserve Previous and Next through the production
MediaSession factory, without advertising unavailable skip commands or changing playback.
The documented wire keys work with the framework session and need no AndroidX media dependency.
Host SDK 29/33 checks record the production factory's actual `MediaSession.setExtras` call.
Robolectric does not deliver framework session extras/state to its controller, so the initial
controller-based checks were invalid host evidence and were replaced, not reported as a reproduced
phone failure. SystemUI's final layout remains a phone check. Full combined verification and a
replacement APK follow on B46.

**Checked:** 71 focused host checks passed (the previous 67 plus four factory checks on SDK
29/33). Removing the reservations from the same factory failed all four new checks. Sources
were restored and SHA-256 compared. These checks prove the session configuration call, not
SystemUI rendering or controller delivery on Android. The full combined gate remains pending.

**Corrected combined verification:** the stacked B46 branch passed the forced gate in 346 s:
835 unit tests in 112 suites, zero failures/errors/skips; lint 0 errors/72 warnings, plus all
existing web/native/resource/store/loopback checks. The production reservation source is restored
and is included in that gate. [Details](PLAN_RECENT_SEARCHES.md). The replacement minified release
**1.3.0 (1158)** from clean source `f289863` is ready; [artifact checks](STATUS.md) and
[corrected phone retest](TESTING.md). Earlier `1452309` trial is superseded. Slot placement on
SystemUI remains unverified until the owner checks it; no develop merge, push or store release.

## Owner-approved stable heart and shared presentation — 2026-10-13

After the 1.3.0 (1158) trial, the owner reported that saving briefly removes the heart, shifts
Next into its position and changes seek-bar geometry. A quick second tap can then skip a track.
The integrated search field was explicitly reported as acceptable; its implementation stays intact.
Exact device/Android/installed build were not separately supplied. This is real owner feedback.

Analysis found the pending-save branch returns no session custom action and disables the legacy
PendingIntent. The earlier transport reservations do not retain a removed custom action. The owner
approved keeping the same heart command/position throughout saving, with overlap rejection in
`PlaylistHeartSave`. Action names are accessibility/controller metadata, not new visible captions;
the existing notice/Toast is independent completion feedback. Before the correction, the revised
adapter regression failed on SDK 29 and 33 (2/16). Phone geometry remains a retest, not host proof.

The owner also selected a prominent bold title and the same author/platform/year subtitle as the
dock, truncated by the native notification rather than scrolling. `NowPlayingText` extracts the
existing dock policy for both consumers, including localised loading/idle statuses and existing
author/platform/format/year fallbacks. Unknown fields do not produce empty separators.
`PlaybackPresentation` is the actual service's notification/metadata/playback-state factory, so host
tests exercise production configuration without starting native decoding. Both session display
subtitle and ARTIST display fallback use the summary; original application artist metadata is
unchanged. Service lifecycle, payload identity, duration, artwork palette and transport rules stay
the same. The native template remains responsible for final typography, clipping and layout.

A dedicated 24 dp white-on-transparent P vector replaces the unrelated Play small icon. It uses
the existing logo geometry, generated with `--notification-only`, without changing launcher/web/store
assets. System tinting controls its eventual colour; no multi-colour guarantee or black background.
No schema, dependency, toolchain, WWW or search change. Combined gate/APK and phone retest follow.

**Checked, 2026-10-14:** 88 focused checks passed in seven suites, zero failures/errors/skips:
the previous 71 plus 7 shared-text rules, 8 production-presentation checks on SDK 29/33 and
2 real dock/Compose checks. The targeted generator was executed twice and its output SHA-256
matched. Launcher/web/store assets did not change. Negative proofs and combined verification follow.

**Negative proofs checked, 2026-10-14:** removing the year from the shared rule failed 6/17
checks, including the actual dock and both SDK notification projections. Reintroducing pending
action removal and the unrelated Play small icon failed 6/24 adapter/presentation checks.
All three production sources were restored and SHA-256 compared. The full generator also ran
headlessly on an ignored disposable project fixture: all 26 generated assets matched current
sources byte-for-byte, including the new P. The initial non-headless fixture attempt failed
before producing assets; its zero-output comparison is not counted as verification.
Evidence is in ignored `dist/notification-{shared-text,stable-heart-icon}-mutation*` and the
focused results. Full combined tests/lint and a replacement release APK still follow on B46.

**Restored combined gate checked, 2026-10-14:** 852 unit tests in 115 suites, zero
failures/errors/skips; lint 0 errors/72 warnings, all existing web/native/resource/store/loopback
checks passed. Forced run took 364 s with the same temporary worker isolation and existing JDK,
without exclusions or repository settings changed. Evidence:
`dist/evidence/notification-search-verification/full-gate-stable-heart*`. B46/search sources are unchanged
from the owner-tested field build. A replacement minified APK and corrected phone retest follow.

**Stable-heart release handoff, 2026-10-14:** minified **1.3.0 (1162)**, clean source `ea04525`,
built in 51 s: `dist/protracktor-release-1.3.0-1162-ea04525-20261014-001502.apk`.
Manifest/version/ABIs, APK v2 test signature and retained flat-P/heart/Saving resources checked.
[Size/hash/certificate and limits](STATUS.md); [rapid double-tap and text/icon phone checks](TESTING.md).
Earlier `f289863` APK is superseded. The handoff changes documentation only, not app/native sources.
No develop/master merge, push, tag, AAB or store publication. Corrected phone acceptance is pending.
