# B50 — First-run introduction and tutorial

> **A record, not the current state.** Last worked on 2026-11-22. What holds now is in [Status](STATUS.md) and
> [Architecture](ARCHITECTURE.md). "The owner" below is me, the author of the project.

Rewritten 2026-11-20. Status: **built 2026-11-21, checked on my phone and merged into `develop` 2026-11-22 (`bb42f14d`).**
The first version of this document (2026-10-21) was written before the redesign of 1.10.0–1.12.0
and described an app that no longer exists; it is in git history. What it got right is kept below
and marked as such.

[Wishlist entry](WISHLIST.md#b50-animated-first-run-tutorial--built-as-a-welcome-screen-and-hints-checked-on-the-phone-and-merged-2026-11-22-recorded-2026-10-21).

## 1. Why again, and what changed

An app user asked on 2026-10-21 for a short multi-page introduction with animated pointers,
available on first launch and from Settings. I raised it again on 2026-11-11 during the redesign,
as a welcome page or tutorial, on first launch and on request from Settings.

Since the first analysis the app was rebuilt around a different shell, so most of what an
introduction would show is new (checked in the code on 2026-11-20):

| then (2026-10-21) | now (1.12.0) |
|---|---|
| top bar with actions | a **navigation bar**: Playlist, Browse, two places I choose in Settings (Search and Random by default), More |
| one dock form | a **dock** that collapses by a swipe down and expands by a swipe up; its seek bar on its top edge; a swipe sideways on the collapsed dock changes the tune; on a short screen it starts collapsed (C144) |
| Queue reached from the dock | **Queue** as a button on the dock with a badge counting what was added by hand; its header says how many tunes follow |
| Settings as one list | Settings **in sections**: Playback, Controls, Sharing, Appearance and language, Storage |
| actions in a grid | Now Playing's actions in **one scrolling row** |
| plain delete | **holding for three seconds** for what cannot be undone |
| — | **Alarms**, **WEB** (pairing with a browser), **Saved places**, **History** search, AMP, links that ask before fetching from unknown servers |

Animated previews of the old screens would by now be wrong twice over. That is the strongest
lesson for the choice below: **whatever teaches the interface must be cheap to keep true when the
interface changes.**

## 2. What a new user actually meets

From the code, not from observation; nobody has watched a first-time user. Ordered by how much
each stops someone:

1. **An empty app.** A fresh install has an empty playlist ("Nothing here yet", with Browse) and
   nothing indexed. Random says there is nothing to pick from. Search finds nothing. Until a
   catalogue is downloaded or a folder added, every screen is a dead end. This is A46's problem,
   partly solved by the download picker and the empty-playlist offer.
2. **Index versus music.** Downloading a catalogue fetches a list, not the music; tunes are
   fetched when played and need a connection then. Without this, "download Modland" sounds like
   gigabytes, and an offline failure later looks like a bug.
3. **Hidden gestures.** None of these is visible on screen:
   - swipe a row right to add it to the queue (playlist, Browse, Queue);
   - swipe the dock down to collapse it, up to expand it; sideways on the collapsed dock to change
     the tune; tap the tune to open Now Playing;
   - swipe a Queue row left to remove it, hold a row for information, drag a grip to reorder;
   - double-tap the dice to roll a new Random list; hold Random for a platform;
   - hold for three seconds to delete for good.
4. **Playlist, queue and what is playing.** Browsing a list does not change what plays; playing
   one of its rows does. Tunes added by hand play first, then the source continues. This is the
   app's one genuinely unusual idea and the one the Queue's Help already explains.
5. **Where things are.** Alarms, WEB and Settings live under More; two places on the bar are
   choosable.

Items 1 and 2 are about getting to music at all; items 3–5 are about using it well. They call for
different tools.

## 3. Options

**A. A welcome screen that gets to music.** One screen, or two, on first launch: what the app
plays, then the choice of a first source -- download a catalogue (the existing picker) or add a
folder -- with one sentence on what an index is. Skippable. Solves items 1–2, which are the ones
that make people give up. Cheap to keep true: it shows no interface, only a choice.

**B. A paged tutorial with animated previews** (the first analysis's recommendation). Five or six
pages, each animating one part of the interface on sample data, replayable from Settings. Covers
items 3–5. Expensive: every page is a small copy of a screen to keep in step with the real one,
and three redesign rounds in two weeks would have outdated it each time. Read once and forgotten
by the time the gesture is needed.

**C. One-time hints where things happen.** A short line, shown once, at the moment it applies:
the first time the dock appears ("swipe down to make it smaller, sideways to change the tune"),
the first time a list of tunes appears ("swipe right to queue a tune"), the first time Queue
opens, the first Random list (the dice hint exists already). Covers item 3 at the moment it
matters, with no copy of the interface to maintain. Each hint is text beside the real control.

**D. A guided overlay on live screens** (rejected in the first analysis, still rejected): fragile
against scroll state, data, permissions and every layout change.

**Recommendation: A, then C; B not now.** A removes the reason people leave on day one; C teaches
gestures where they are used and costs a line of text each when the interface changes. B can come
later if A and C leave a gap that users report -- its content would then be what is still not
understood, not everything. Items 4 and 5 are left to the Queue's Help and to the screens
themselves, as they are now.

## 4. Proposed content

### A. Welcome (first launch)

1. **What it is.** One sentence: a player for music made on old computers and consoles, from
   your own files and from online archives. An image of the app, not an animation.
2. **Where to start.** Three choices, icon and name each:
   - *Online catalogues* -- opens the existing download picker; one sentence underneath: the app
     downloads the list of tunes, and a tune itself when you play it.
   - *Music on this phone* -- the existing folder picker.
   - *Later* -- straight to the app.

   Nothing downloads without a press (A46's rule). The picker already says sizes.

### C. Hints (each once)

| where | when | text (draft) |
|---|---|---|
| dock | the first time something plays | Swipe down to make the player smaller, sideways to change the tune. Tap it for details. |
| a list of tunes | the first time one is shown | Swipe a tune to the right to play it next. |
| Queue | the first time it opens | Tunes you add by hand play first; then the list goes on. Help explains the rest. |
| Random | first list (exists: `random_double_tap_hint`) | Double-tap the dice for a new list. |
| hold-to-delete | the first held action | Hold until the bar fills: what is deleted cannot be brought back. |

A hint is dismissed by its own Got it (icon and name) or by doing what it describes, and never
shows twice. **While it shows, the rest of the screen is dimmed** (decided 2026-11-21, after the
first hint was checked on the phone), as the playlist search dims it: the hint and its control
stay bright and live, and the first press on the dimmed part only puts the hint away. Settings gets **Show tips again** and **Show the welcome
again**.

## 5. Interaction and accessibility (kept from the first analysis)

- Every control is an icon with its name, the welcome's included.
- No automatic advance, no meaning by motion or colour alone; text carries it.
- TalkBack: the welcome's choices are buttons with full names; a hint is announced politely
  when it appears and is reachable by focus.
- Large text: the welcome scrolls; a hint wraps rather than truncates.
- PL and EN from the first commit.

## 6. Technical direction and risks

- **State is a small preference**, not the music database: "welcome seen" and a set of hint ids
  seen. No schema change (schema stays 23; 24 is reserved).
- **One hint mechanism**, not one per screen: a registry of hint ids, a composable that shows a
  hint beside its anchor when its id is unseen, and one place that marks it seen. Adding a hint is
  one entry and one string. This follows the "one mechanism, specifics per case" rule; the Queue's
  Help and the Alarms' Info stay as they are and keep their own wording, which the hints point to.
- **Start-up sequencing.** The welcome must not compete with what can already appear at start:
  the notification question (asked once since RV-B034), a file or link opened from outside (the
  link question of RV-B001 included), the database gate's errors. Proposed rule: the welcome shows
  only on a plain launch with nothing opened from outside; an outside open postpones it to the
  next plain launch.
- **Existing installs** are not first launches: the welcome is not shown to them automatically.
  A preference that does not exist yet would make every current user "new" on update -- so the
  first version writes "welcome seen" for any install that already has a playlist row or an
  indexed catalogue.
- **Tests** go the production way: the shell harness (`PlaybackShellTest`) on a fresh database for
  the welcome; a hint test that presses the real control and checks the hint is gone and stays
  gone after recreation; negative controls for "shown twice" and "shown to an existing install".

## 7. Decisions for me

**Decided 2026-11-21, all five as recommended:** A + C, no animated tutorial for now; the welcome
automatic on a first launch and skippable; nothing automatic for existing installs, Settings only;
the five hints of §4; Show the welcome again and Show tips again in Settings' About section.
Hints are not welcome pages: they appear once to everyone, existing installs included, since each
is one line beside a control people already use.


1. **Shape:** A + C (recommended), A only, or B as first proposed.
2. **Welcome on first launch:** automatic and skippable (recommended), or only an invitation.
3. **Existing users:** nothing automatic, Settings only (recommended), or one optional
   invitation after the update.
4. **Which hints:** the five in §4, fewer, or others.
5. **Settings entry:** Show the welcome again and Show tips again in the existing About section,
   beside the privacy policy and licences (recommended: it is where people look for "how does
   this work"), or a new Help section of their own.

## 8. Stages once chosen

1. The hint mechanism and one hint (the dock), with its tests and negative controls; APK for the
   phone.
   **Built on `feature/b50-welcome-hints`, 2026-11-21:** `ui/Hints.kt` (`Hint`, `Hints`, `HintCard`),
   the seen set in preferences, and the dock's hint above the dock the first time it has a tune,
   put away by Got it, by changing the dock's size or by opening Now Playing. Checked:
   `DockHintTest` through the real shell (none before a tune, shown once, gone after Got it and
   after the app starts again, gone after collapsing) and `HintsTest`, each failing with the
   storing or the dismissal by gesture removed. **Checked on my phone, 2026-11-21:** the dock's
   hint works. Then, the same day: the rest of the screen dimmed while a hint shows (`DockHintTest`:
   the first press on the dimmed navigation bar only puts the hint away, the dock's Queue stays
   live) and Settings → About → Tips with Show again, brought forward from stage 3 so the dimming
   can be seen after the hint was put away (`TipsSettingTest`; not reachable in the shell harness,
   where About's decoder row needs the native engine).
2. The welcome with its two choices, start-up sequencing and the existing-install rule.
   **Built 2026-11-21:** `ui/Welcome.kt` -- `WelcomeRule` (shown on a plain first launch once
   what the phone holds is known; an install with a playlist of tunes, an indexed catalogue or a
   folder is recorded as seen and never greeted; a launch that opened a file or link from outside
   leaves it for the next plain launch, unrecorded), `WelcomeScreen` (the sentence, Online
   catalogues → the download picker, Music on this phone → the folder picker, Later; Back is
   Later), and Settings → About → Welcome screen → Show again. Seen is written only by a choice,
   Later or Back, and the open screen survives recreation. **Taken in my absence:** the
   notification question waits until the welcome is decided and put away (the welcome first, the
   question after), and an empty default playlist does not make an install "in use". Checked:
   `WelcomeRuleTest`, `WelcomeShellTest` (fresh install greeted; Later stored and not greeted
   after a restart; Online catalogues opens the picker), `WelcomeInUseShellTest`,
   `WelcomeFromOutsideShellTest`, `WelcomeSettingTest`; each rule broken once to see its test
   fail. Not checked: the phone; the notification order (the host tests run below Android 13,
   where the question is not asked).
3. The remaining hints and the Settings entries.
   **Built 2026-11-21:** the mechanism now works by anchors: a control marks itself with
   `Modifier.hintAnchor(hint)` while its hint applies; the shell shows **one hint at a time, the
   first in `Hint`'s order** whose control is in view, its card in the one place above the dock and
   its control kept bright in the dimming. The dock's hint moved onto it. New hints: **swipe to
   queue** (the first row of a playlist or of a Browse list; put away also by a swipe that queues),
   **the Queue** (its header, the first time it opens), **Random's dice** (the permanent line of
   text under Random's header is gone; the hint keeps its wording and a double tap puts it away),
   **hold to delete** (a hold-to-confirm control in the main window; put away also by a completed
   hold). **Taken in my absence:** the card stays in its one place above the dock rather than
   beside each control -- the bright control in the dimming connects them, and one place cannot
   fall off screen; a hold inside a sheet or dialog (deleting a playlist, stored data) does not
   anchor the hint, because the card would sit under that window's scrim -- the first such hold
   in the main window is History's Clear all. Checked: `HintsShellTest` (order: the swipe hint on
   a playlist of tunes, the dock's first once something plays, never two; a swipe that queues puts
   it away; the Queue's and the dice's, the dice's put away by a double tap), `HoldHintWindowTest`
   (anchored in the main window, not in a dialog), `DockHintTest`; each rule broken once -- order,
   swipe, dice, window, the Queue's anchor -- to see its test fail. Partially checked: a completed
   hold putting the hint away is from reading. Not checked: the phone.
4. Full suite, lint, release APK; on the phone: fresh install, update over 1.12.0, a link opened
   on first launch, Skip, each hint once, Show again, PL/EN, large text, TalkBack.
   **Done 2026-11-21 up to the phone:** full suite after `clean` (1,697 tests, 1,431 page checks)
   and lint clean at `f3b24aab`; release APK built for the phone check. Along the way two
   intermittent tests failed once each under the full suite's load and passed alone straight
   after (C139 again, and `QueuePresentationTest`, the same family; recorded in `STATUS.md`).
   **Checked on my phone, 2026-11-22**, with APK 1656 (`90f371e6`): the welcome screen and its
   three choices, Back, a turn while it is open; each hint in its turn with the dimming, put away
   by Got it, by the dimmed part and by doing what it says; none in Settings, Now Playing or the
   welcome; Polish texts. Everything worked.

## 9. Relationship to other work

- **A46** (nobody knew they had to index anything): the welcome's second page is A46's answer
  given at the right moment; its picker and wording are reused, not copied.
- **Queue's Help** and **Alarms' Info** stay; hints point to them rather than repeating them.
- **Web** onboarding, analytics, automatic catalogue downloads and a tour of every format are not
  part of this.

**Verification of this document:** written from the code on `develop` at `05b22d4f` and from the
first analysis; nothing was run, and no first-time user was observed. Every claim about what a
new user meets is a reading of the code.
