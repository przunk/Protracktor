# Protracktor — project-specific rules

`/mnt/workspace/AGENTS.md` governs this project too. This file records only where Protracktor
deviates from it, and per that document's §1 the more specific rule wins here.

## Documentation language: English

| what | language |
| --- | --- |
| code, comments, KDoc | English (unchanged) |
| branch names, commit messages, PR descriptions | English (unchanged) |
| **documents in `docs/` and the project root** | **English** — aligned with workspace §4 |
| conversation with the owner | Polish (unchanged) |
| strings in the app | Polish + English (R10) |

English documentation was selected for this project on 2026-08-31. The current workspace §4
also defaults to English for project documentation; this project retains that language.

## Merging waits for the owner

**Finish an item on its branch and stop there.** Build it, test it, commit it, say it is ready — and
leave it unmerged until he has run it on his phone and said so. This applies to `develop`, not only
to `master`, which was already his call.

**Why it is not a formality.** Everything built here is verified by compiling and by unit tests, and
neither of those can tell whether a gesture feels right, whether a list jumps under a thumb, or
whether pressing a button appears to do anything. Those are the defects this project actually
produces, and every one of them so far has been found by the owner on a device. Merging before he
looks puts them in `develop` as though they had passed something.

**The exception** is an unattended run against `GOAL.md`, where the whole point is that he is not
there: those rules stay as written in that file. Say plainly, when he comes back, what was merged
without his having seen it.

## Documents go straight to `develop`

**This overrides, for this project, the workspace rule that nobody commits to `develop`
directly** (`/mnt/workspace/AGENTS.md` §5).

**A change that is only documents is committed on `develop` itself** — a noted defect, a backlog
item, a plan, an open question, a corrected record. No branch, no merge. Documents waited on
branches for approval nobody needed to give, and a second branch touching `STATUS.md` then collided
with the first.

**Except a document describing code that is still on a branch.** That goes on the branch with the
code: `develop` saying a defect is fixed while the fix waits for the phone is a document that lies
(`/mnt/workspace/AGENTS.md` §9). Once the branch merges, its record is corrected on `develop` like any
other document.

## An action is an icon with a label, not a word

Stated by the owner on 2026-09-03, after asking for the same thing three times in two days: the way
out of Browse, the actions on a track, and the way into Browse.

**Any control that performs an action is drawn as an icon with its name underneath.** Use
`LabelledAction`; do not reach for a bare `TextButton`. The name is not optional — an icon alone does
not say where it goes — and neither is the icon, because a word alone does not read as a control and
several words in a row do not read as a set.

**Why it is a rule and not a preference.** Text buttons are what everyone reaches for out of habit,
including me: I built `LabelledAction` and then used a `TextButton` for the selection bar two hours
later. Written down, it is one line to check in review rather than a thing the owner has to notice
again.

**Where it does not apply:** a dialogue's confirm and cancel, which are Material's own convention and
where a row of icons would be worse; and the transport controls in the dock, which are icons without
labels because everyone alive knows what a triangle does.

## Performance is judged on a release build

Learned on 2026-09-03, expensively. The owner reported the playlist stuttering for the first ten to
twenty seconds after launch. Four explanations followed, each plausible, each a real problem, none of
them the cause — and then the release build turned out to have none of it.

A **debug** APK is `debuggable=true`. That gives up a great deal of ART's optimisation, holds the JIT
back, and skips R8 entirely. It is the right build for *does this work* and the wrong one for *is
this fast*.

**So: before investigating anything that feels slow, build release and check there.** It costs one
command. It came fifth, after four rounds of the owner testing builds that could not have answered
the question.

A useful tell, and the one that should have prompted it: **it gets better the more the app is used.**
Warm-up curves — more items making it faster, repeated scrolling curing it — are about compilation,
not about the code being wrong.

### So the build handed over is the release build

Asked for by the owner on 2026-09-03, immediately after the above: **build release, not debug, when
handing work over for testing.**

- **While iterating** — a compile error, a quick check that something links — use
  `./scripts/build-debug.sh`. It is two to three times faster and nobody is judging anything by it.
- **When handing an APK to the owner** — use `./scripts/build-release.sh`. It is what he will
  actually experience, it goes through R8, and it is a quarter of the size.

It also catches a class of problem debug cannot: a missing `keep` rule, a stripped resource, a JNI
symbol renamed. Those only exist in a minified build, and finding them at hand-over is better than
finding them at a release.

**The one thing to remember:** when something *crashes* and a stack trace matters, a debug build is
the readable one. Diagnose on debug, judge on release.

## The suite before a release runs once per commit

Decided 2026-11-07: the full suite and lint run in `./scripts/release.sh X.Y.Z --check`, and the
release itself does not repeat them **for the exact commit that check passed on, with a clean
tree**. Any other state runs the full suite again. This is how the workspace rule that the full
suite and lint precede every release (`/mnt/workspace/AGENTS.md` §6) is met here: they have passed
on the code being released, once. The reason is time: a forced suite is about fifteen minutes, and
running it twice on the same commit only doubled the wait.

## A small interface fix during a round runs its own tests, not the whole suite

Decided 2026-11-12. **This narrows, for this project, the workspace rule that every change to the
app's code runs the full suite and lint before it is reported ready** (`/mnt/workspace/AGENTS.md`
§6).

While a round of interface work is under way on a branch, **a small fix of how something is laid
out or drawn** — a margin, a gap, a size, a colour, an icon — **runs the tests of the area it
touches, with a negative control where a test guards it, and lint.** The full suite then runs
**once, before the APK built for my phone check, and always before anything is merged into
`develop`.**

**Why.** A gap between two dock buttons sent the full suite through twelve minutes twice; it said
nothing about the gap, which its own test and control had already shown, and stopped only on an
unrelated intermittent test (C141). The full suite earns its time where a change can reach far, and
at the points where a build leaves the branch.

**Where it does not apply:** anything that changes behaviour — a gesture, navigation, what a tap does,
playback, data, a migration — and any change to shared code that other screens use (a common
control, a theme, a helper). Those run the full suite as before. When in doubt, the full suite.

## Evidence goes in `dist/evidence/`

Decided 2026-11-08. **`dist/` itself holds only what can be installed or uploaded**: APKs, AABs,
the web package and their checksums — what the workspace rule (`/mnt/workspace/AGENTS.md` §11) puts
there. **Everything kept as evidence goes in a folder under `dist/evidence/<name>/`**: test logs and
XML, mutation runs, screenshots, inspected builds, release-preparation work. Name the folder after
the task and, where several runs are kept, the run (`c131-full-gate-results`,
`web-visual-<sha>-<time>`). `scripts/web-visual/capture.mjs` writes there already.

Loose logs and reports go in `dist/evidence/logs/`. A `.build.json` describing an artifact stays
beside it in `dist/`.

On 2026-11-08, 95 such folders were moved from `dist/` to `dist/evidence/` and 123 loose logs,
lint/test XML and similar files to `dist/evidence/logs/`; every path to them in the repository was
rewritten to match. Like the rest of `dist/`, none of it is in git.

## Versions

`docs/BUILD.md` has the scheme. The short of it:

- **`versionCode` is the commit count** and nobody touches it. It moves on every merge by itself.
- **`versionName` changes only in the release procedure**, using `scripts/release.sh` with the
  owner-selected release version. Keep the latest prepared release's name during feature/fix work
  and test APK handoffs. Do not advance it for a branch, merge or test build. Patch/minor/major
  describe releases, not individual development iterations.
- **Test APK identity is versionCode + source SHA**, with timestamp and `dirty` marker in the
  artifact name where applicable. Historical built APK versions and hashes remain evidence;
  never relabel them after a history rewrite.

Owner decision, 2026-10-15: this replaces the previous handoff-bump rule. The cleanup restored
baseline 1.1.0 and selected 1.2.0 as the next feature release. Only the release procedure creates
its release-version commit and tag. A prepared tag/AAB does not establish GitHub push or Play
publication; those states are recorded separately.

The owner asked for a minor bump per merge. It was talked through and rejected for a reason worth
keeping: twenty merges in a day would put it at 0.22.0 by evening and say nothing a timestamp does
not. The half of the instinct that was right — *something* must move on every merge — is the
versionCode, which now does.
