# Volume normalization — Android playback

Selected 2026-10-22 after Queue-source acceptance, implemented on `feature/volume-normalization`
from develop 9c44fc9, and retained for develop on 2026-10-23. Integrated as **4aab46e**.
Prepared release [1.4.0 (1304)](RELEASE_NOTES_1.4.0.md) retains the original -23 LUFS policy. Earlier
integration/build checkpoints below preserve their original 1.3.0 version and Git states.

## Track volume review on 2026-12-12

I heard a large difference between Neil Biggin's *Night Train* and Dubmood's *Tempest
fjortisfacials vs Zabutom* in the car with **Maximised**. The second file is
the Atari ST SNDH in the test set. The earlier limiter trial used a different
recording, *fjortis mpeg* in MOD format.

### What changes the level

The agent reproduced the difference on the host at `770bb959`. The table gives
integrated LUFS in Original stereo with balance centred. Peak is the decoded
sample peak in dBFS. The last three columns use complete profiles.

| Recording | Decoded | Peak | Maximised gain | Maximised | Even | Trial at −14 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Night Train (MOD) | −11.48 | +0.59 | −1.59 dB | −13.07 | −18.00 | −14.00 |
| Tempest fjortisfacials (SNDH) | −11.64 | −2.80 | +1.80 dB | −9.84 | −18.00 | −14.00 |
| Metal Machine (MOD) | −10.33 | −0.06 | −0.94 dB | −11.27 | −18.00 | −14.00 |
| Lotus 3 (MOD) | −10.81 | +0.30 | −1.30 dB | −12.11 | −18.00 | −14.00 |
| Top Gear 2 Title (SPC) | −10.33 | −0.54 | −0.46 dB | −10.79 | −18.00 | −14.00 |

`VolumeNormalizer::maximisedGainFor` takes the highest sample to −1 dBFS,
subject to a +20 dB boost cap. A high transient in a float MOD can exceed
0 dBFS before output processing. Matching both peaks turns a 0.16 LU advantage
for Night Train into a 3.23 LU advantage for Tempest. The gap rises to 3.88 LU
in Narrow and 4.09 LU in Mono. The first two seconds in Original differ by
7.27 LU and seconds 40–60 by 4.07 LU. A 250 Hz high-pass applied only to the
measured output widens the full-track gap to 5.15 LU. This shows how the two
mixes differ in bass content. The car's frequency response remains unknown.

### First play and later playback

The audio probe ran each full file through the branch's WASM decoders at
44.1 kHz for SNDH and SPC and the default 48 kHz for MOD. Treating
the SNDH as 48 kHz, as in the earlier four-file comparison, shortens the
measured duration from 181.13 to 166.41 seconds. The host fed the decoded
PCM to Android's native analysis and `Player` through its JNI gain setter
with 192-frame callbacks on a simulated Oboe device. All 15 file and mix
combinations finished. The 52 player and 16 loudness checks passed.

- In a first-play simulation, the initial 20-second profile was replaced
  after two seconds. Maximised differed from the cached full-profile run by
  less than 0.01 LU over each reported song. The timing was chosen for the
  probe. Android scheduling, the physical output and the car remain untested.
- `PlaybackController.measureWholeSong` only runs in Maximised. With an empty
  cache, Even can keep the opening measurement for an entire play. The two
  tracks reached −17.49 and −15.38 LUFS that way. Both reached −18.00 with
  full profiles. The cache holds input measurements shared across modes.
- A repeatable sample of 48 of the 6,335 SAP files in the local ASMA archive
  reached natural EOF at 44.1 kHz. Eight opening measurements differed from
  the full song by over 2 LU. The largest difference was 5.10 LU. Earlier
  figures for 48 tracker modules came from 47 roughly 30-second excerpts and
  one shorter render. They describe a separate sample.

### Open implementation issues

1. A late profile can undo a peak reduction. `configureGain` replaces
   `target_` even when live playback has seen a larger peak. In a synthetic
   test a live peak of 0.90 followed by a profile peak of 0.45 raised the
   gain by 6.02 dB. Keep the highest observed peak for the same tune and
   width when refining a profile. Separate deliberate mode changes from
   background updates. A surprise peak can also invoke the per-frame guard
   while the gain ramps down. The Settings text promises to turn every
   track up without limiting it. Four of the five files actually lost gain.
2. Cancellation in `LoudnessPreparation.whole` is checked around a blocking
   JNI call. A skipped song can occupy `wholeMutex` for the rest of the
   native budget (60 seconds or 900 seconds of audio, checked between blocks).
   Let the worker check cancellation between chunks. Keep prefix preparation
   independent. An incomplete result can also be returned to playback even
   if `LoudnessProfiles.write` kept a longer cached profile.
3. `NativeEngine.measureLoudness` passes `false` for VBlank while playback
   passes `trackFiles.vblank(ref)`. Use the same timing hint for both and
   include it in the cache identity. Night Train matches the AMP catalogue
   by MD5 and uses CIA timing, so this issue does not explain the report.

### Proposed listening trial

Keep As decoded and Even available. Try a loudness target of −14 LUFS with
a sample ceiling of −1 dBFS in the louder mode. Use the smaller of the gain
to target, the gain allowed by the peak, and +20 dB. Use one fixed gain
when the full profile is available. Preserve dynamics and accept a lower
level on material that runs out of headroom. The full-profile host trial
reached the target within 0.01 LU in all 15 mixes. The same calculation
would reach it in 44 of 48 complete SAPs and 25 of the 48 older tracker
excerpts. For comparison, −16 would reach 47 and 40 respectively.

For this pair the main benefit would come from turning Tempest down by
4.16 dB relative to Maximised. Night Train has no extra peak headroom.
Prioritise full analysis of the known next track during read-ahead for
safe decoders. Use a bounded opening measurement on a cache miss, with
gradual correction when a better profile arrives. Test fresh and cached
playback, quick skips, mix changes and subsongs. This remains a proposal.

Local measurements, probe sources and the listening comparison are in
`dist/evidence/b74-volume-review-770bb959/`. The comparison uses local
12-second excerpts, full-profile gains and equal browser output headroom.
The agent checked controls and timing in muted Chromium. Listening quality
still needs a device check.

### Review note: the level can jump during a first play

*Claude (Claude Code), 2026-12-12. Written after reading this review, `523d0ec6`
and the uncommitted changes on top of it. Code reading and the host results in
`dist/evidence/b74-loudness-trial/`; nothing was run or heard for this note.*

On a cache miss a track starts with the gain of its opening measurement. The
whole-song profile then replaces that gain while the track is playing. For
Tempest fjortisfacials the two gains are +0.26 dB and −2.36 dB, a drop of
2.6 dB. `VolumeNormalizer::process` moves the gain by a full 1.0 in 100 ms, so
this drop takes about 30 ms. It may be heard as a sudden step in the music.

- The step can now go up as well, when the opening is louder than the rest
  of the song. The observed peak limits how far it can rise.
- Even has the same step, because it now measures the whole song too.
- The size depends on the track: 0.5 dB for Night Train, and up to 5.1 LU
  between opening and full song in the ASMA sample above.
- Integrated LUFS over the whole song does not show it. First play and cached
  play agree within 0.02 LU for all five files.

The proposal above already names both remedies, and neither is in the code yet:

1. Measure the whole of the known next track during read-ahead, for decoders
   that are safe beside playback. Read-ahead still calls `prepare`, which
   measures the opening only.
2. When a better profile arrives during playback, move to the new gain
   gradually, over several seconds. Keep the fast reduction for a live peak
   above the ceiling, and for a change of setting.

I recommend doing the second before the next APK, since it covers every first
play. The first can follow. A host test can hold it: start from the opening
gain, deliver the full profile after two seconds, and require the gain to
change slowly, while a live peak is still held at the ceiling at once.

— Claude, 2026-12-12

*Status on 2026-12-14, from the commit messages and one search of the code:*
remedy 2 is in `d41534c7`, which eases same-mode profile corrections over three
seconds and keeps the immediate sample protection. Remedy 1 is still open: the
read-ahead calls `prepare` only, so the next track's first play still starts
from its opening measurement.

## Louder target integration — 2026-10-27

The -18 LUFS policy is accepted after listening comparisons and merged as **641b875**.
Studium Fałszu becomes louder as intended; another track, Tempest Fjortisfacials, becomes quieter.
Its levels have not been measured, so this does not establish a decoder or normalization defect.
The general listening outcome supports retaining -18 LUFS; the installed build and individual
regression/quality cases were not separately confirmed. Merge sources match the checked trial;
no additional build/test run or store release was performed for this integration.

A separate disposable slider experiment was authorized, from -40 to -5 LUFS, step 1, default -18.
Its subsequent disposition is recorded below.

## Slider experiment disposition — 2026-10-28

Retain the fixed -18 LUFS policy. The trial did not answer the intended listening question about
higher targets: conservative boost caps and available peak headroom frequently prevented any
further gain increase. For the retained twenty-second Studium Fałszu measurement, requested
targets -18, -12 and -5 LUFS all computed the same +6 dB gain. This is host evidence for that
profile, not an identification of every track or setting used on the phone.

Park the experiment without adding a limit indicator, changing the gain caps or introducing
new dynamics processing. Keep `feature/normalization-target-slider` at `141780a`, unmerged;
do not delete it. Return the working checkout to develop. This changes source selection only;
the installed test APK is unaffected and no replacement build is requested for this step.

## Louder target trial — 2026-10-27, unmerged

The initial trial used **-18 LUFS** on `feature/louder-normalization`, from develop `141a084`.
Its unmerged verification record below is historical; integration is recorded above. Listening feedback reports that another player
sounds substantially louder; with normalization Off, Protracktor was estimated to remain
10–15% quieter. This is a subjective comparison, not a measured gain ratio. The other player,
its processing and exact test material have not been identified.

Change only the normalization target. Keep the existing Off/On preference, default Off,
+6 dB partial/+12 dB complete boost caps, -2 dBFS sample-peak headroom, fixed trim, ramps,
focus ducking and export behaviour. No global gain or additional Settings control is introduced.
Existing profiles hold input measurements, not output gain, so they remain valid and use the
new target when playback configures normalization. There is no schema/cache-format change.

The target increase requests up to 5 dB more gain than the released policy; a gain cap or measured
peak can prevent that increase. Reused 20-second decoded prefixes measured through the actual
native meter/normalizer show the following. These are host DSP measurements of stored PCM,
not a fresh Android decoder run or phone listening results:

| Prefix | Input LUFS | Released -23 target, partial | Trial -18 target, partial |
| --- | ---: | ---: | ---: |
| IT, battle of honour | -26.25 | -23.00 | -20.25 |
| SPC, top gear 2 title | -10.43 | -23.00 | -18.00 |
| AdLib S3M, totally nuts | -18.55 | -23.00 | -18.00 |
| Megadrive VGZ, ending theme | -31.57 | -25.57 | -25.57 |

Partial-profile spread grows from 2.57 to 7.57 LU for this small sample. The two quiet prefixes
reach the unchanged +6 dB cap; no measurement here justifies raising it. A separate **synthetic
complete-profile check of the same prefixes**, not an assertion that their full tracks were
measured, produces -18 LUFS for IT/SPC/S3M and -19.94 LUFS for VGZ, where peak headroom wins.
All measured output sample peaks remain at or below the existing ceiling.

Fresh downloads of [Studium Fałszu](https://modland.com/pub/modules/Fasttracker%202/Jakim/studium%20falszu.xm)
and [Lotus 3 Space Ninja](https://modland.com/pub/modules/Protracker/Patrick%20Phelan/l3_cd4-spaceninja.mod)
were decoded to natural EOF through the existing WASM/libopenmpt engine, then processed by the
production native DSP. Both open subsong 0, Original stereo, at 48 kHz. These identify the current
Modland files, not necessarily the exact bytes used in earlier listening feedback.

| Reference | Raw whole-song LUFS | Trial output for its 20-second prefix | Trial output with a complete whole-song profile |
| --- | ---: | ---: | ---: |
| Studium Fałszu, 206.412 s | -23.64 | -19.44 | -18.00 |
| Space Ninja, 153.700 s | -10.64 | -18.00 | -18.00 |

A further first-play simulation processes each whole track using only its 20-second partial
profile, in callback-sized blocks. Trial output measures -17.64/-16.35 LUFS respectively,
versus -21.21/-21.35 with the released policy. The trial pair differs by 1.29 LU; measured peaks
remain within the ceiling. A fixed prefix can overestimate or underestimate the whole track,
and the app's cooperative preparation budget may yield less than twenty seconds. Complete
offline profiles above do not establish that the app has already cached such measurements.
None of these host results establishes Android output or listening quality.

Before the target change, strengthened DSP tests fail on the requested output level/complete
gain, and a production JNI/Player assertion fails on the final ducked sample. After the change,
41 Player/analysis and 13 DSP checks pass, including both sample rates, unchanged caps,
peak protection, Off bypass, mix transitions and route recovery. All 54 also pass ASan/UBSan.

Clean candidate **fbf2958883af4e94a80ad2a338534ea7dc336293** passed the forced full gate in
**652 s**: **1217 tests / 159 suites**, zero failures/errors/skips. All 31 unit-stage tasks
executed, **459.4 s**; all companion checks passed. Fresh lint ran in **90.2 s**, with
**0 errors / 79 warnings**. All 603 tracked non-document input hashes matched before APK creation.

Minified, test-signed release **1.4.0 (1330)**, built from that clean candidate in **190 s**:
[protracktor-release-1.4.0-1330-fbf2958-20261027-223550.apk](../dist/protracktor-release-1.4.0-1330-fbf2958-20261027-223550.apk),
**11,973,003 bytes**, SHA-256
`00d0d4cc9aa7dc5e37ac9705bfdabe705b495fa5fe1d0a7a2ad2161607655b1e`.
Independent inspection checked the package version, embedded source SHA, v2 test signature,
non-debuggable manifest, ZIP CRCs, 16 KiB alignment and the three packaged engine libraries
against the newly built stripped outputs. R8 executed; its mapping is retained.

**Checked:** host evidence and artifact properties above. **Unchecked:** device sound,
interaction and acceptance. No merge or publication. Local measurements, provenance, failure
logs and full verification reports remain ignored under `user/louder-normalization-verification/`.

For this trial, [EBU R 128 s2](https://tech.ebu.ch/docs/r/r128s2.pdf) provides context for adapting
playback levels to mobile conditions. This implementation's existing sample-peak protection is
not the true-peak limiter described there, and no standard-compliance claim is made.

## Acceptance and integration — 2026-10-23

Phone feedback reports comparable perceived loudness for Studium Fałszu (Jakim) and Lotus 3
Space ninja with normalization enabled. It does not identify an exact installed build or
establish every regression, accessibility or power scenario. Keep the existing Off/On control,
default Off and fixed -23 LUFS policy; no manual target slider is included in this integration.

Settings now uses regular labels and shorter PL/EN help, retaining first-play/export limits
and the existing layout/accessibility. All audio/cache code remains byte-identical
to reviewed source 9b99bb4. Cleanup source **d68bfade78c1166b4f4acef561e16960b6ee9328** passed
the forced full gate: **1163 tests / 152 suites**, zero failures/errors/skips, **656 s** overall.
All 31 unit-stage tasks executed (**433.4 s**); all companion checks passed, including 53 native/
DSP cases. Lint: **102.9 s**, **0 errors / 73 unchanged warnings**. The copy regression failed
before cleanup; physical-switch, visible-copy and both-language checks pass afterward.

Merge **4aab46e** has exactly the checked source tree. No APK was built during that integration
step, as requested. The later [develop test APK](STATUS.md#latest-develop-test-apk--2026-10-23)
includes the final copy and was built without repeating long tests. Earlier artifact 1.3.0
(1297), source 9b99bb4, retains its original experimental caption and hash below. Final copy
on a phone and unreported device scenarios remain unchecked.
VersionName stays 1.3.0 and schema 23; master/tag remain d456fa7. No push or store release.
Earlier checkpoint records below retain their original pre-acceptance and unmerged states.

## Playback contract

- Settings offers Off/On, default Off. Schema stays 23; versionName follows the release procedure.
- Measure perceived stereo loudness using BS.1770 K weighting and gated 400 ms blocks. Use
  a bounded 0.1-LU histogram, not an unbounded allocation in the audio callback.
- Develop uses a fixed -18 LUFS target; release 1.4.0 uses -23 LUFS. Apply one measured trim per subsong, with at most
  +6 dB for partial analysis and +12 dB for complete analysis; peak headroom may reduce either.
- A disposable measurement cache is independent of History and playlists. Identity includes
  source content, companion content, subsong, stereo mode and algorithm/decoder revision.
- Analyse a limited prefix using a separate decoder, never seek/advance the playing decoder.
  Prefetch may warm measurements; explicit play must have a cooperative work budget. It is
  not a hard deadline for an individual decoder open/render call. Report actual host timings.
- Collect a fuller measurement while listening. Unknown/partial/complete and silence must not
  be confused. No automatic scan of every subsong or catalogue and no downloaded PCM cache.
- Keep stereo mixing, normalization and transient focus ducking separate. Pause/seek/BT output
  recovery must not reset the active correction. Another subsong must not inherit it.
  Another subsong is measured before it plays, like a newly opened file: from the cache when it
  has been heard, otherwise by the same prefix analysis, silent in between (C131, 2026-11-07).
- A stereo-linked emergency sample-peak guard catches transients outside a measured prefix;
  reserve -2 dBFS headroom. This is not an oversampled true-peak limiter or a guarantee after
  hardware/resampler processing. It may alter an unexpected transient; document that limitation.
- Fixed trim avoids chasing quiet intros/outros. A previously unknown fallback can settle once
  after sufficient audio; there is no promise of perfect first-play normalization without cost.
- Android first. Web playback stays unchanged and normalization does not process exported audio.
  DSP stays Android-free.

## Verification plan

Check calibrated tones at 44.1/48 kHz, relative/absolute gates, silence, short tracks, stereo
linkage, gain caps, unforeseen peaks, disabled exact bypass, subsong reset, live settings,
ducking and BT recovery. Exercise production JNI/Player paths with the existing host harness.
Check cache invalidation/corruption and stale asynchronous results. Demonstrate a failing
regression/mutation, then force full tests/lint and inspect the minified release APK.

The reported phone comparison supports integration, not every individual checklist outcome.
Host checks and artifact inspection below are separate from unreported device behaviour.

## First host checkpoint

Eight pure DSP checks pass: calibrated tones at both rates, gates, silence/short clips, copy
equalization within the boost cap, exact Off bypass, linked peak protection and non-finite input.
Deliberately replacing the gain policy with unity breaks copy equalization; the real policy
was restored and all eight checks passed again. These checks do not establish audio quality.

Existing WASM decoding of four real local examples rendered non-silent audio: IT 279x realtime,
SPC 191x, AdLib S3M 72x and Megadrive VGZ 16x. These are host decoder baselines, not Android or
normalizer benchmarks. They justify a cooperative work budget rather than always rendering
the same long prefix. Evidence is ignored under `user/volume-normalization-verification/`.

The first -18 LUFS trial left the quiet VGZ prefix at -25.57 LUFS because partial profiles
permit only +6 dB. Select -23 LUFS for this experiment instead: reduce loud examples further
without raising the partial-analysis boost cap. This is a playback policy, not a requirement
to match a streaming service. The system volume remains adjustable independently.

## Integration safeguards

Normalization control is one atomic packet (gain, enabled/prepared flags, revision), consumed
by the existing callback. Settings and best-effort measurement snapshots never wait behind
an emulator seek. All native DSP state remains decoder-guard owned; no disk, JNI, allocation
or waiting is added to the audio callback. A changed output sample rate invalidates whole-song
completeness but preserves trim. Seek/restart and mid-song mode changes remain partial.

The read-ahead -1 alias only skips repeated warming; audible playback resolves the actual
initial subsong and reads its own identity. Discard optional measurement failures and cancelled
results without preventing playback. Disk cache entries are bounded to 512 small profiles;
no schema migration, external audio effect or new dependency is required.

The native production-path checks initially covered 37 cases, plus 12 pure DSP checks; ASan/UBSan
passed. Deliberately bypassing callback normalization fails three integration checks. Replacing
the best-effort snapshot with a blocking lock fails the controlled concurrent-seek regression.
Both mutations were restored. The Kotlin focused set passed 17 tests / 5 suites (129.1 s),
including the physical Settings switch, preference persistence, cache identity/corruption,
initial audible subsong, cancellation and optional-analysis failure. An initial UI fixture
failed because the unrelated storage overview asked for an Android decoder library absent
on the host; only that fingerprint supplier is substituted, not the new setting path.

Four 20-second real decoded prefixes (Original stereo) reduce a 21.14 LU spread to 2.57 LU:
IT -26.25 to -23, S3M -18.55 to -23, SPC -10.43 to -23, VGZ -31.57 to -25.57 LUFS. These are
prefix measurements, not complete-song results or listening tests. Three meter/DSP passes over
each 20-second input took about 33–38 ms on this host; no Android CPU claim follows.

Final hardening adds a fixed-size checksum-validated cache record and retains the existing
cancel-on-second-press rule while optional analysis is in flight. Its full verification and
artifact are recorded below. No phone behaviour, merge or store release is established.

Additional guards: a relative-gate regression uses quiet but audible material above the absolute
gate (silence alone would not distinguish the two). Disabling the relative gate fails it.
Bypassing the cache checksum also fails on a one-bit mantissa change which remains finite and
in range. Both mutations were restored. The final DSP set contains 12 cases.

The first full gate was interrupted intentionally after 370 s (not a passing gate): some
backends open their nonzero default subsong but omit that text field. Guessing zero would bind
normalization to another melody. A new production Player regression fails before publishing
`Backend::currentSubsong()` in Android metadata. Prefix it before the multiline message, which
consumes the remainder of the block; a parser regression protects that boundary. Both the initial
Android indicator and normalization now follow the real initial tune, as do existing consumers
of that selection. This Android-only metadata fix does not apply normalization to exports or
change web metadata. Native Player checks now number 38; final ASan/UBSan passed all 50 native/
DSP cases and the full gate below was rerun after this correction.

## Final verification and APK — 2026-10-23

Clean source **48466de589f533397527c405c51ad0c8284d5183** passed
`./scripts/test-protracktor.sh --really --no-configuration-cache` in **685 s**:
**1158 tests / 152 suites**, zero failures/errors/skips. All 31 unit-stage tasks executed
(489.0 s). All companion checks passed. Fresh lint ran in **103.7 s**, **0 errors / 73 warnings**;
the extra advisory versus the previous 72 is UseKtx in unchanged RecentSearchPreferences.kt.

Minified test-signed release **1.3.0 (1295)** built in **231 s** (233.3 s supervised):
[protracktor-release-1.3.0-1295-48466de-20261023-001631.apk](../dist/protracktor-release-1.3.0-1295-48466de-20261023-001631.apk),
**11,960,131 bytes**, SHA-256
`8f4974e5e81940f2243f412bf0411400e9715a4f4ffa1f7c6124d3818b8eef5f`.
Independent inspection checked the v2 test signature, version/code, full embedded source revision,
non-debuggable manifest, ZIP CRCs/alignment, minSdk 29/targetSdk 36, engine/UADE libraries and
the three new JNI exports in arm64-v8a, armeabi-v7a and x86_64. R8 executed and its mapping is
retained alongside logs, reports, decoded examples and mutation evidence under ignored
`user/volume-normalization-verification/`. No store release, push or merge is implied.

**Checked:** host evidence above. **Unchecked:** actual Android sound, settling/transition
comfort, UI/accessibility and device CPU/battery cost. Settings defaults Off; enable manually
and start with modest device volume. [Phone checklist](TESTING.md#b52-volume-normalization--accepted-and-merged-2026-10-23).
Develop stays 9c44fc9; master/tag stay d456fa7; AMP untouched. VersionName 1.3.0, schema 23.

References: [ITU BS.1770](https://www.itu.int/rec/R-REC-BS.1770/en),
[EBU metering](https://tech.ebu.ch/loudness/),
[EBU streaming/headroom guidance](https://tech.ebu.ch/docs/r/r128s2.pdf).

## Code review and hardening — 2026-10-23

Initial listening established an audible difference, not sound-quality acceptance. Keep the
experiment Off by default and unmerged. The agent reviewed the branch's DSP, analysis, JNI,
controller lifecycle, cache, setting and regression tests; no redesign of the loudness policy
or new dependency is justified by this review.

### Findings and corrections

1. **Live mix changes discarded the current trim.** Resetting the whole normalizer also reset
   its smoothing state, so the first callback could jump directly to a different cached gain.
   Reset only the measurement on a live mix change; retain the audible gain and ramp to the
   new target. A new subsong still starts with fresh conservative state. The production Player
   regression failed before this correction and passes afterward.
2. **Mix and gain commands could cross callback boundaries.** Width and normalization are
   separate atomic updates. A callback could observe a width with a profile prepared for another
   width; alternatively, resetting the width could discard an already-consumed matching profile.
   The normalization command now carries its mix identity. Use the unknown fallback for a
   mismatch and reconsider the same command when the matching width arrives. Named packet
   fields replace the repeated bit positions. A controlled production Player regression fails
   the previous implementation and passes both sides of the crossed-update case after the fix.
3. **Preparation exposed the native track too early.** The controller assigned its playable
   handle before optional analysis suspended. Subsong controls could then start/change that
   decoder while opening still assumed exclusive access for metadata and known lengths.
   Keep the handle private until preparation completes, acquire audio focus afterward, then
   adopt it. Capture the actual decoder inside the opening worker too: cancellation at the
   dispatcher handoff previously could discard its result without closing the native allocation,
   including with normalization Off. One small `prepareOrClose` guard closes private resources
   on failure/cancellation without touching a later playback's focus or track. Tests exercise
   successful adoption, failure and both cancellation handoffs; the complete Android loading
   and control interaction still requires phone retesting.
4. **A non-default initial mix falsely prevented complete measurements.** The first callback
   treated initial Mono/Narrow as a mid-song change from Original, invalidating completeness
   even though no audio had been measured. Invalidate continuity only after samples exist.
   A regression failed for the initial mode before the fix; it also checks that an actual
   mid-song mix change still cannot claim a complete measurement.

### Review assessment

The fixed trim, bounded meter and disposable cache remain separate from queue rules and system
volume. Keep them together as an optional trial; do not add a continuous compressor, full-library
scanner or additional persistent state to improve the first-play approximation. The principal
remaining trade-offs are preview/opening latency, conservative first-play matching, possible
alteration of unexpected peaks and unmeasured device power cost. None is settled by green host
tests or by the initial listening feedback.

### Review verification and replacement APK

All three native regressions failed before their corrections. The final **41 Player/analysis
plus 12 DSP** checks pass, including ASan/UBSan outside the ptrace sandbox. Bypassing cleanup
failed three of the eight Kotlin preparation tests; cleanup was restored. All eight pass in
the forced full gate: **1162 tests / 152 suites**, zero failures/errors/skips, **703 s** overall.
All 31 unit-stage tasks executed (**453.0 s**). The last correction was native-only and completed
before the native stage; JVM inputs remained byte-identical throughout the forced unit stage.
All companion checks pass. Fresh lint: **134.6 s**, **0 errors / 73 warnings**, with no diagnostic
added or removed versus the previous report. The four real decoded-prefix measurements are
unchanged; these are still host numbers, not listening or device-power evidence.

Clean reviewed source **9b99bb45cfee63a4746ee3cc60187337de2a22f6** produced minified,
test-signed release **1.3.0 (1297)** in **225 s** (226.2 s supervised):
[protracktor-release-1.3.0-1297-9b99bb4-20261023-005024.apk](../dist/protracktor-release-1.3.0-1297-9b99bb4-20261023-005024.apk),
**11,963,575 bytes**, SHA-256
`457acdd507adf773d0ecc7778b0a8ddce52b559c2a0bb98663775d112b398887`.
Independent inspection confirms the v2 test signature, exact source/version/code, non-debuggable
manifest, ZIP CRCs/16 KB alignment, minSdk 29/targetSdk 36 and engine/UADE libraries in all three
ABIs. All three normalization JNI exports exist in each ABI. R8 executed; its mapping, reports,
logs and mutation evidence remain under ignored `user/volume-normalization-verification/`.

**Unchecked:** this replacement APK's Android sound, transition comfort, loading/control
interaction, UI/accessibility and power cost. No merge, push or quality acceptance. VersionName
1.3.0 and schema 23 are unchanged; develop remains 9c44fc9 and master/tag remain d456fa7.
The original APK 1295/source above is historical evidence, not a build of these review fixes.

---

*Evidence folders under `user/` that this document names were removed on 2026-11-24, when `user/`
was cleaned up; the record above is what remains of them.*
