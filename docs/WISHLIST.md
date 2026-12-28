# Wishlist

Ideas, not defects. A thing that does not work as intended belongs in `docs/STATUS.md`.

Numbered so a choice can be made unambiguously. The order is the order they were raised, newest
first — it is not a priority.

Each says who raised it and when. Stale reasoning is worse than no reasoning, so where a wish has
been overtaken by work already done, it says so.

---

## B88. Tunes in the online catalogues sorted by when they were made — raised 2026-12-28, not started

Raised by me on 2026-12-28: in an online catalogue, sort the tunes by the date they were made.

**What is known today.** A year comes from the file itself (SID, SAP, SNDH, some IT and S3M) or, for the formats that cannot
carry one, from the song metadata, which is looked up by a hash of the file's contents (B20). A catalogue's index gives
a path and a size, no hash, so the app learns a year only after it has the file. In a folder that was never opened no
row could be placed.

**Ways to do it, to be decided:**

1. **A table from path to year,** made on the computer and downloaded with the song metadata. No music has to be fetched for
   it: songdb's lists of Modland's and AMP's files carry each file's MD5 beside its path, and its metadata gives the year by
   that MD5 (first rows looked at on 2026-12-28). Every folder sorts at once. It does not depend on B36.
2. **Only from what the phone has,** the rest after it, without a year. No new data, but the order changes as files arrive.

The first is recommended. Even so most tunes have no year: on 2026-09-07 the song metadata gave one to 67,601 of the Modland
files the app plays, and it is a year, not a day. Those without one need a place of their own, at the end and marked.

**Open:** a year alone, or author and then year; newest or oldest first; whether it is a choice in each folder or a setting;
and whether Search and History get it too.

## B87. The web page looks and works like the app — merged into develop 2026-12-27, asked for 2026-12-27

I asked for the page to be brought to the app's behaviour and appearance: it had kept the layout from before the redesign
(B63), and its lists still showed paths and file names.

**Now on the page, by the app's rules:**
- **B63:** the bar under the dock, More with Pair, Paste and Settings, one header row, rows of one height.
- **B76, B83, B86:** rows say author, format and archive; a tune without a title is called by its file, without the format.
- **B77:** lengths in the lists and a playlist's total. The page learns a length when it opens a tune, and only since this build.
- **B78, B79, B80:** the heart and its burst in the dock, notices in the tune's place, the title that comes out of the file's name.
- **B66, B69, B68:** the queue's head and count, Now Playing's order and small actions, playlists as cards. Settings in sections.

`docs/rules/track-name-cases.tsv` holds the names and format labels of both to one answer.

**Different from the app, on purpose or for now:** the dock stays under Now Playing and does not collapse; volume has on and off,
not the app's three choices; a file kept in the browser gets its title when it is played, not when its folder is opened (B85);
a queued tune is not marked in its list (B82). The floating controls and the alarms are the app's alone.

**Checked on the computer:** the page's checks, among them `check-page-app-shell.mjs` and `check-track-row.mjs`, and pictures
from Chromium in five sizes, light and dark, in English and Polish. The whole run on `411c0cce`: 2,042 app tests, lint and
90 checks. Of 15 deliberate breakages 14 were caught; the last is harmless, a second guard stops the same case. Packaged from
that commit. Published from `2ee489e0`: the agent found the new layout and this build's engine at the public address on
2026-12-28. I have looked the page over roughly. **Not checked:** a phone's browser, touch, the installed page.

## B86. A tune whose file has no title is called by its file's name without the format — merged into develop 2026-12-25, checked on the phone, raised 2026-12-25

Raised by me on 2026-12-25 at `time.xm` (Modland, Fasttracker 2, Abe): some files have no title. This one's field for it is
empty; the author wrote the title into the instruments' names, where others wrote greetings, addresses or the samples' own
names, so no title is taken from there. **Decided by me the same day:** the file's name counts as the title and its format is
taken off, and I noted that the format is sometimes in front.

**Rule** (`SupportedFormats.titleFrom`), with Modland's index of 2026-12-25 looked through:

- at the end in 351,740 names, `time.xm`: taken off, once, because in `forget.it.it` the first "it" is a word;
- in front in 461, `mdat.turrican 3 intro`: taken off;
- on both sides in 12: a `mod.` or `med.` in front goes too, any other word stays (`ice.98k.mod`);
- on AMP always in front, `MOD.more juice`, and there nothing is taken from the end (`IT.forget.it`).

Only what is shown changes: lists, both docks, Now Playing, the floating controls, the notification, notices, alarms and what
is shared. What is stored stays the file's name, which is how the app knows that no title was found, so a title found later
still replaces it and still comes out of it (B80). The whole file name stays in Now Playing, in a row's information and in
messages about a failure. A row says it as well where two would look the same (`time.xm` and `time.mod` in one folder of
Browse) or where a search was for the format (B83). The page has the same since B87.

**Checked:** the rule on names from the index and AMP (`SupportedFormatsTest`), the rows (`TrackRowTextTest`), the dock, the
playlist, the queue and Browse drawn (`TitleMorphShellTest`), the notification, the floating controls and alarms; 11
breakages, every one noticed; the full suite and lint on `a507a675` (2019 unit tests). APK:
`protracktor-release-1.15.0-1818-a507a675-20261225-173224.apk`, which has B83, B84, B85 and C157 in it too.
**On the phone** (that APK, 2026-12-25) I found all of it in order.

## B85. The titles of tunes already on the phone, without playing them — merged into develop 2026-12-25, checked on the phone, raised 2026-12-24

Raised by me on 2026-12-24: once a row in Browse or Search has the phone icon, its file is here, so its title can stand
there instead of the file's name without playing the tune, and it may come out of the file name as elsewhere (B80).

**Built:**

- Rows on the screen whose file is on the phone and whose title nobody knows are opened one at a time in the
  background, their title, author and length read, and closed. Nothing is ever downloaded for this, from any archive.
- The title comes out of the file name as when a tune is played, each row in its own way, and the length arrives with it.
- What was read is kept (database version 26, `file_titles`), also that a file has no title, so each file is read
  once and known titles are there at once the next time. A new set of decoders reads them again. Clearing the cache
  under Settings → Storage clears them too.
- It waits while a tune is being opened. Formats only UADE plays are left out: it starts a program for each file, about
  160 ms, and most of them hold no title. So are files over 32 MB.
- A tune added to a playlist from such a row arrives there with its title.
- A damaged file can take a decoder down, and the app with it. A list would do that each time its folder is opened, so the
  file being opened is written down first, and one the app did not come back from is not opened for a list again. An app
  that the system ends at that very moment counts the same: such a file keeps its name in the lists until it is played.
- The rows' second lines are worked out again as titles arrive, up to four times a second. For 3,000 rows that took 10 ms
  on this computer, nearly all of it comparing with the phrase typed; now 2 ms, and 4 with a phrase.

**With it, not asked for:** the background pass over playlists (B77) reads the same way, so tunes from AMP and UnExoticA
that are on the phone get their lengths there as well.

**Checked:** the decoders beside one another, three threads at once under ThreadSanitizer
(`scripts/probe-decoders-together.sh`: HivelyTracker, ZXTune, libopenmpt, the console, SID, SAP and Nintendo 64 decoders,
and an MP3 made for this): no report, and a deliberate race gave 31. The rule and the real controller with a stand-in for
the decoders (`FileTitlesTest`, `FileTitlesControllerTest`), the migration on real SQLite, and the moments of it drawn in
Browse and Search in both languages (`ShellScreensTest`); the full run is under B83. On the phone it was found in order on 2026-12-25 (build 1818).

**The full suite found a defect in it, fixed 2026-12-25 before any APK:** with History cleared just while the list was
asking which titles are known, the late answer counted the tune as known, and its file stayed unread until the app was
started again.

**Found beside it by the agent, not changed:** the older pass that opens a playlist's untitled files while nothing plays
(`resolveMetadataInBackground`) has no such record of the file being opened. A file that takes its decoder down there would
end the app at each start for as long as it is on the open playlist. No such file is known.

## B84. A NES or Game Boy file's own name as its title — found by the agent 2026-12-23, decided 2026-12-24, merged into develop 2026-12-25, checked on the phone

A played NSF keeps its file's name as its title in every list, `wizzy does it.nsf`, when other formats show the title
from inside the file. An NSF has a name in its header too, but the decoder reports it as the game's name, not the
tune's (`info_->game` in `native/engine/engine.cpp`), and the app takes only the tune's. By its header a GBS should be
the same; not tried. Modland has 5,015 NSF and 918 GBS files (index of 2026-12-23).

Of 62 NSF files looked at, 55 have a name in the header: in 44 it is the file's name without `.nsf`, in seven a little
different, and in four worse, the competition's name or just "Test" (`kfine.nsf`: "Famicompo mini vol.3").

**Decided by me on 2026-12-24:** Game Boy, Nintendo and the others get their names as well. Which others was measured
first, with the page's engine on files from Modland, up to five of each of 101 formats: a name inside that the app does
not show was found only in GBS, NSF, HES and SPC. All 40 GBS looked at have a sensible one, 2 of 30 HES do.

**Rule:** a format whose file holds the music of a whole game (NSF, NSFE, GBS, HES, KSS, AY) takes the header's name when
the tune has none of its own. SPC, VGM and GYM hold one tune each, so there the game's name would name every tune of a
game the same: they keep the file's name.

**Built 2026-12-24.** Checked with the page's engine: an NSF takes the header's name, an SPC does not take
its game's; the full run is under B83. On the phone it was found in order on 2026-12-25 (build 1818).

## B83. No file name in the lists — merged into develop 2026-12-25, checked on the phone, raised 2026-12-23

Raised by me on 2026-12-23: a row reads `ALX · MOD · AMP · MOD.more juice`, and the file's name is not important
there. Whoever wants it opens Now Playing.

**Built:** no list names the file of a tune whose title is known. Random no longer adds it to the line, and Browse,
Search and History show the place alone, as they do for a tune not played yet. So in Browse nothing under a title moves
any more when the title is learned. A tune whose title is not known still shows its file's name as the title.

**Two exceptions, proposed by the agent**, because the row would say too little:

- tunes that would look the same, with one title in one place (the playlist, the queue and Random have had this since
  B76);
- a result of Search, of Browse's Search or of History's that was found by the file's name and nothing else on the row.

Such a row says the file's name first (2026-12-24): after the place a phone's width cut it off, as the drawings showed.

Now Playing and a row's information name the file and its place, as before. The page has the same since B87.

**History, found by me on 2026-12-24:** its rows do not agree with one another. After the time each shows the place as
its source wrote it down when the tune was played: `AMP (Amiga Music Preservation)/…`, `The Mod Archive/MOD`, a folder,
nothing at all for a file sent from another app, an address for a row from before C143. And the time takes nearly the
whole line, so author and format are never seen. **Built 2026-12-24:** a short time (the hour today, "yesterday", then
the date), then what the playlist, the queue and Random say: author, format, archive. The full date and time are in the
row's information. The time is no longer written into the tune's place, where it went along into a playlist. Where a
length stands on the right, the archive's name is often cut off at the end of the line.

Checked: eleven tunes, every kind of source among them, drawn through the real controller in both languages, with a search
(`HistoryRowsScreensTest`), the row's information, and the rule (`TrackRowTextTest`, `PlayedWhenTest`);
the full suite and lint on `d2163569` (2012 unit tests), with B84, B85 and C157 in it; 41 rules of the four broken
once each in the app and six more in the engine, the phone's player and the page, every one noticed. APK:
`protracktor-release-1.15.0-1816-d2163569-20261225-163052.apk`. On the phone History was found in order on 2026-12-25
(build 1818).

**Checked:** `TrackRowTextTest` (the rule), `PlayedBeforeUiTest` (Random, History and Search drawn),
`BrowseFilterUiTest` (a folder's Search in the whole shell), `TitleMorphShellTest` (the line stands still in Browse).
**On the phone** (1.15.0 build 1807, `3e3185dc`, 2026-12-24) I found Random and Browse right. I did not know how to try
Search and took it as done.

## B82. A queued tune marked in the list it came from — merged into develop 2026-12-27, raised 2026-12-23, accepted 2026-12-26

Raised by me on 2026-12-23: a playlist highlights the row that plays, and the highlight moves on with Next. When Next
takes a tune from the queue, nothing in the playlist is highlighted any more, only the row in the queue. If the tune
was queued from the list on the screen, its row there could be highlighted.

**Before**, on purpose since the queue was built in October 2026 (`docs/QUEUE_EXPERIMENT.md`): a highlight said two
things at once, what plays and that playback goes on from there, so only the list that drives playback had one.

**Now:**

- The row the tune was queued from has the playing row's colours and the queue's icon in place of the triangle, so it
  does not read as the place playback goes on from. The list scrolls to it as to any next tune.
- Only in the list it was queued from: the playlist, Random, or Browse at the same place. A list that merely holds the
  same file stays as it is. The queued tune remembers its list (`ManualRequest.list`); typing on in Search does not make
  the results another list, but a new search that finds the tune again shows it too.
- The row the playlist or Random goes on from keeps its icon and says "Goes on from here", at the start of its line;
  "Context position" stood at the end, where a narrow row cut it off.

If Random's record holds the tune twice, the first of the two rows is marked. The web page is as it was. **On the phone,
2026-12-27:** it looks and works well, as I reported.

## B81. AMP's next tunes fetched ahead, like the other archives' — merged into develop 2026-12-23, checked on the phone, decided 2026-12-23

Follows C155 (a tune in Random was shown loading though it was already here). While one tune plays, the app fetches
the next one of a playlist and the next three of Random, from every archive but AMP; an AMP tune still loads when its
turn comes.

**I decided on 2026-12-23** that AMP's tunes are fetched ahead as well. Three weigh on the archive no more than one:
every tune I get to is downloaded anyway, and at most three are fetched that I never reach (285 KB each on average in
AMP's list of 2026-11-22, against about 10 MB for one refresh of that list). The limit was this project's own, set when
AMP was added; AMP has been open and welcoming to the app since, and no separate request is needed.

The privacy policy and the store text are corrected with it. Both said that music is not fetched ahead, which was not
true of the other archives either.

**Stays as it was:** AMP's folders are not fetched ahead, and nothing is fetched from it for titles or lengths. Since B85
both are read from its files that are on the phone already.

## B80. A title that comes out of the file name like code — merged into develop 2026-12-23, checked on the phone, raised 2026-12-22

Raised by me on 2026-12-22: a tune added earlier or drawn by Random often shows its file name until it is played,
and then the real title replaces it in one frame, which looks odd. I would like it to morph in about a second,
in the manner of the Matrix's letters, the title emerging from the code.

**Proposed by the agent, agreed on 2026-12-23:**

- The letters of the file name turn into changing signs in the accent colour, and the title settles out of them
  from left to right, while the length runs to the new one. Latin letters, digits and symbols only: Japanese signs
  are much wider and would make the line jump.
- The author on the second line fades in. (Since C156 only what the line did not say before.)
- Only when the same tune learns its title while it is on screen: in both docks, the playlist, Random, the Queue,
  Browse and Now Playing. Not on moving to another tune, scrolling, or coming back to a screen.
- With animations off in the phone the title changes at once; a screen reader hears the final title at once.
- Left out: the floating controls, and the notification, which Android draws.

A tune playing from a list morphs in the dock and in its row at the same time; on the phone that turned out fine.

## B79. Notices in the dock instead of a snackbar — merged into develop 2026-12-23, checked on the phone, raised 2026-12-22

Raised by me on 2026-12-22: the snackbar covers what I use, and it stays. I removed a row, went to the
settings for twenty minutes, came back to the list and it was still there, as if its time had stopped when I
left. **The cause is not known**: in the code one snackbar serves the whole app, so its time should run on.

**Agreed, 2026-12-22:** an experiment on its own branch, which may be thrown away; it stays only if it turns out
really good. Until then `develop` keeps the snackbar. Pictures of both docks come first, then a small trial on
the phone with the commonest notices, and the other notices only if I like it.

**Proposed by the agent:**

- *Say nothing* where the screen already shows it, such as changes discarded or a tune added by the dock's heart.
- *What can be undone* takes the dock's title and author, with Undo where the heart stands, for about 8 seconds.
- *What has to be said* takes the same place for about 4 seconds, a failure for about 8. A long text is shortened
  there and shown whole on a tap.
- The time runs by the clock, and changing the tab ends a notice, Undo with it.
- Android's own toast after a tap on the floating heart stays only for a failure.

**After the first build on the phone, 2026-12-22:** I like the mechanism very much. A notice stays too long, so
it is 3 seconds, and 5 where there is a button, a failure or a long text; and it can be pushed away to the left or
the right.

The cost: the tune's title is hidden for those seconds. Considered instead: a strip above the dock, which
shortens the list and makes its end jump; Undo in the top bar, which is already full.

## B78. A heart and a heart with a minus, as in Google's Now Playing — merged into develop 2026-12-22, checked on the phone, raised 2026-12-21

Raised by me on 2026-12-21: Google's Now Playing has a heart and a heart with a minus, and I would like the
same pair in the floating controls. Built on 2026-12-22 as below; what was checked is in `docs/STATUS.md`.

**Decided, 2026-12-22:**

- **Floating controls: a heart with a plus adds, a heart with a minus removes**, whichever fits the tune now.
- **Both take two taps**, as Keep does since B71. Holding to remove was proposed and declined: holding is for
  deleting a database or a playlist, not for one tune I do not like.
- **The button shows that it needs two taps.**
- **Adding resets the count**, so that further taps do not remove the tune by accident. The worry is tapping
  blindly while driving.
- **After removing, the tune plays on** and the button turns back to the plus. Adding it again while it still
  plays puts it back where it was, not at the end.
- **Dock: a heart with a plus in place of the plus**, for consistency. It only adds.

**Changed after seeing it on the phone (APK 1768), 2026-12-22:**

- **No `2×` / `1×`.** It read as if the tune would be added twice. Instead the first tap gives the button the
  strong colour Play has in the dock, for as long as the second tap is awaited; the caption still asks "Add?" /
  "Remove?", so colour is not the only sign.
- **The dock's heart bursts when pressed**: it swells and is blown to pieces all around, lines fly out, a tick
  takes its place, and then it is gone, so that it is plain the tune was added. For it to stay gone, the heart shows only while the tune
  playing is not on the playlist; the plus used to stay after adding, as long as the tune played from Random or
  Search. A tune added elsewhere takes the heart away without the show. (In APK 1770 it cracked in two, which
  read as a broken heart.)

**Proposed by the agent and accepted, 2026-12-22:**

- *Resetting the count:* starting again from zero is not enough, because four quick taps would add and then
  remove. After adding or removing, the button shows a tick with "Added" / "Removed" and takes no tap until
  about two seconds have passed without one. Then the other heart appears.
- *Saving:* removing saves the playlist at once with its other unsaved edits, as adding there does.
- *Notification:* a heart with a plus adds; a filled heart says the tune is on the playlist. It still removes
  nothing (Q16), because one tap on a locked screen is enough there.

**How it behaves beside the rest.** Removing the playing tune in the app still stops playback, on purpose; the
floating heart does not. Next then plays the tune that followed, Previous the one before. With shuffle on, the
rest is dealt again, as at any change of the list. The place to return a tune to is kept only while it plays,
and the dock's heart and the notification's use it too. While such a tune plays, the dock shows its heart.

**The icons.** They match `heart_minus` and `heart_plus` in Google's Material Symbols, listed there under
Apache-2.0, outlined and filled ([minus](https://composables.com/icons/icon-libraries/material-symbols/heart_minus),
[plus](https://composables.com/icons/icon-libraries/material-symbols/heart_plus)). That Now Playing draws
exactly these is not confirmed: the two 9to5Google articles the agent read name the favourite but do not
describe its icon. Using them needs an entry in the licence list; a minus drawn onto the app's own heart
needs none.

**What the app did before**, from the code:

| where | icon | a tap |
|---|---|---|
| floating controls | outlined heart; filled when the tune is on the open playlist | two taps (B71): adds and saves the playlist with every earlier unsaved edit; when filled, only saves |
| notification | the same two hearts | the same, in one tap |
| dock | a plus, only while the tune plays from outside the playlist | one tap: adds; saved at once unless the playlist has unsaved edits, which it then joins |

No heart removes anything. That was chosen for the notification (Q16), so that a tap on a locked screen
cannot take music off a playlist.

## B77. A tune's length in the lists — merged into develop 2026-12-22, agreed 2026-12-21

Raised by me in December among the next topics (the date is not recorded): the lists say nothing of how long
a tune lasts. Talked through and agreed on 2026-12-21, to be judged on the phone:

- **Where.** The playlist, Queue, Random and History rows always have room for it; Browse and Search show it
  only where it is known. At the right of the row, small, in the form `3:42`, before the menu and the handle.
  It stays while rows are ticked.
- **Which length.** A file of several tunes is timed by the tune it starts at; its line already says
  "3 tunes".
- **Unknown is nothing.** No `?:??` and no dashes, and not the length Settings stops an endless tune at,
  which is the player's rule and not the tune's.
- **Where it comes from.** Playing a tune keeps its length with the tune, in every playlist and in History,
  as C154 does for its title (schema 25). A length found while it plays -- UADE's measurement (A50), or GME
  and ASAP finding where an NSF or an AY ends -- is kept the same way when it is the starting tune's. A
  playlist file already on the phone is timed in the background from the length databases (HVSC, songdb
  and this phone's own measurements), by its MD5, without opening it or fetching anything. A folder's scan
  times its files from the same databases, not from the decoder alone.
- **The header.** The playlist's count line adds the sum of what is known and how many it could not time:
  `42 utwory · 1 h 23 min (5 bez długości)`. Nothing is added while no row is timed.

**Built on `feature/b77-list-lengths`, 2026-12-21; checked on the phone and merged into `develop` on
2026-12-22.** A format no length database
covers is timed when it is played: a MOD or an XM as it opens, an NSF or an AY once its end is found. A
catalogue tune not yet fetched has no length anywhere. What the agent checked, and how, is in
`docs/STATUS.md` under B77.

**Schema 25, with 24 left empty.** 24 is B51's, reserved on its shelved branch (below). Rather than hold B77
until B51 resumes, 24 is an empty step here and the length columns are 25. A phone at 25 never runs a 24, so
B51, if resumed, takes the next free version for its migration.

## B76. Interface changes from the December review — merged into develop 2026-12-21, planned 2026-12-18

From a friend's review of the interface, made with Codex. First steps for a new listener, the track's details
and the queue's rows, the playing row's contrast, and "not heard yet" in Random, in three stages:
[the plan](PLAN_UX_2026-12.md), with what was declined. For later, not planned: a whole playlist downloaded
for offline use; recently visited authors and games.

**All three stages were merged into `develop` on 2026-12-21**, with C152, C153 and C154 (a played tune's details
kept in every playlist), after a review of the whole branch and my check of APK 1754 (`961d8c45`).

**Stage 1 was built on `feature/b76-first-steps`, 2026-12-18.** I checked it on the phone on 2026-12-20; it
stays as built. The check showed C152 (a local folder left over in Search), fixed on the same branch and
checked on the phone the same day.

**Stage 2 was built on `feature/b76-track-details`, 2026-12-20**, on top of stage 1. My check of APK 1752 the
same day found the authors wrong in the details and the queue, and the playlist wording rows differently
(C153); corrected on the branch, it passed my check of APK 1754.

**Stage 3 was built on `feature/b76-random-unheard`, 2026-12-20**, on top of stage 2. On the phone I saw its
switch; what it leaves out is checked on the host only, since by ear it would take hearing a whole catalogue.

## B74. Track volume: each track maximised — accepted 2026-12-14, raised 2026-12-04

Raised by me on 2026-12-04: other apps play louder. A louder normalisation (B73, -14 LUFS with a
limiter, on `feature/b73-louder-normalization`) was tried first: on the phone a loud SNDH (Jess, Snow
Leopard Overture, -13.4 LUFS as decoded) played quieter with it than without, and a MOD (Tempest, fjortis
mpeg) crackled where the limiter, cutting at once on 0.6% of its samples, worked hard. Analysed on
2026-12-06: the engine leaves only about 3 dB unused (their peaks -2.9 and -3.5 dBFS); what sounds louder
elsewhere is music with less dynamic range. Decided 2026-12-06: no limiter; each track turned up to its
own peak instead. B73 stays unmerged.

**Built on `feature/b74-track-volume`, 2026-12-06.** Settings → Track volume replaced the
normalisation switch. **Maximised** (the default) adjusts each track to a −1 dBFS
sample peak, with a +20 dB boost cap. **Even** retains the −18 LUFS target.
**As decoded** bypasses normalisation. The earlier switch maps On to Even and
Off or unset to Maximised. The player measures up to twenty seconds before
playback. Maximised requests a longer profile in the background for eligible
filenames. A later peak can reduce gain and trigger a per-frame guard.
For the 48 module previews in `dist/evidence/loudness-2026-12/`, the median
computed from their peaks rose from −17.2 to −14.0 LUFS, with half
between −15.3 and −12.3. Snow Leopard gained 1.9 dB and fjortis mpeg 2.5 dB.
**Checked:** host checks of the real normaliser and player through JNI (the peak to -1 dBFS, the 20 dB
cap, one gain, no guess from three seconds, a later peak held at -1 dBFS) and of the whole-song
measurement finding a peak the start misses; Kotlin tests of the setting, its carrying over and the
whole-song cache; each rule broken once. **Not checked:** the lines in `PlaybackController` that start the
whole-song measurement and hand its gain over, the page (unchanged), and the
phone at that checkpoint.

**2026-12-12** — I heard a level jump between Night Train and Tempest
fjortisfacials in the car. The [track volume review](VOLUME_NORMALIZATION.md#track-volume-review-on-2026-12-12)
records the host reproduction, first-play differences and a proposed listening trial.

**2026-12-13 — Android listening experiment.** The −14 LUFS trial matched the
two tracks but turned Tempest down below its decoded level. Maximised now
sets gain separately for each mix and subsong. It measures the highest sample
in each active 100 ms span, rounds up to 0.25 dB and skips the highest 1%
of spans. With fewer than 100 spans it uses the absolute peak. The extra lift
is capped at 3 dB over peak matching, with a total boost cap of 20 dB.
A stereo limiter looks ahead about 5 ms and releases over a 100 ms time
constant. The −1 dBFS ceiling applies to samples. Inter-sample peaks and
distortion already in the source can remain. Even still targets −18 LUFS.
Both modes can refine the opening profile in the background. Corrections
take three seconds unless a live peak needs faster protection. Android
uses a new disposable cache to include the recurring peak.

The host probe ran 103 decoded recordings through the native Android player
with simulated output and complete profiles in Original stereo. The set
included 48 ASMA tracks, 50 older test files and the five listening examples.
All stayed within the sample ceiling. Median added gain over peak matching
was 0.68 dB. Night Train measured −12.48 LUFS and Tempest fjortisfacials
−9.14 LUFS. The gap grew from 3.23 to 3.34 LU. A more aggressive alternative
tested on the first 53 files increased the gap to 3.62 LU and kept the
limiter active longer, so it was discarded. Maximised does not equalise
tracks. Local measurements are in `dist/evidence/b74-adaptive/`.

**2026-12-14 — accepted for develop.** The initial phone listen with APK
1.14.0 (1740, `1bcb4fc5`) sounded acceptable. The source material made
crackling hard to distinguish. Listening in the car is still pending.
Track any further playback issues separately. The automated checks passed
with 1,785 unit tests, 75 native audio checks and no lint errors.

## B75. A thin progress line under the floating controls — built on its branch, raised 2026-12-06

Raised by me on 2026-12-06: a minimal line, about 1 px, under the floating panel's buttons, showing how
far the tune has played. Decided 2026-12-12: 2 dp rather than 1 px, which on a phone is thinner than a
hair; at the bottom of the panel; only to look at, with seeking left to the app.

**Built on `feature/b75-floating-progress`, 2026-12-14:** a 2 dp line under the buttons, inset like the
tune's name. The played part is in the theme's primary colour, as on the collapsed dock's edge line, and
the rest is faint. It runs against the same length as the dock's bar, so a tune nobody knows the length
of runs to where playback will stop. It is empty while a tune loads, and absent with no tune. It has
nothing to press, a finger on it drags the panel, and TalkBack does not stop on it. The panel is redrawn
when the line moves by one of 400 steps, not on every position tick.
**Checked:** `FloatingControlsStateTest` (the fraction, the bar's length, loading, no tune, the steps),
`FloatingControlsPanelTest` (2 dp, under the buttons, inside the panel, drags, no action),
`FloatingProgressLineTest` (the played part's drawn length at 0, a half and 0.9, from pixels),
`FloatingPanelColoursTest` (played against the panel and the rest at least 3:1, four schemes, over black
and white); each of ten rules broken once (`dist/evidence/b75-floating-progress/`); the full forced suite
on `fdbf7e56`, 1790 tests and lint clean. **On my phone**, APK 1744 (`fdbf7e56`), 2026-12-14: it looks
good and I found no problems.

## B72. Left and right volume (balance) — merged into develop 2026-12-05, raised 2026-12-04

Raised by me on 2026-12-04: in the car, sitting at the wheel on the left, the left speaker drowns the rest.
Narrow stereo helped, because Amiga modules put whole instruments on one side; what was left is only the
nearer speaker being louder. Decided 2026-12-05: a balance slider first; remembering the stereo mix and
balance per audio output (the car's Bluetooth by its name) stays an idea until the slider has been used.

**Built on `feature/b72-balance`, 2026-12-05:** Settings → Balance, under the stereo mix: -100 to 100 in
steps of 5, heard while dragging, stored as it moves; towards a side, the other side gets quieter and
this one keeps its level; the far ends silence a side; Centre resets it. The value is said in words, also
to TalkBack ("Right: left side 30% quieter"). The engine applies it after the loudness normaliser, so
normalisation still measures the music, with a 10 ms ramp and no work at the centre. Every tune opened
takes it. **Not applied** to shared audio or to alarms, which are files, not this listening place.
**Checked:** host audio checks on the real `player_oboe.cpp` through JNI (each side, the clamp, the centre
leaving samples untouched, the ramp; each broken once), `BalancePreferencesTest`, the Settings slider in
`SettingsStereoMixTest`; seven Kotlin rules broken once each. **Not checked:** the two lines that hand it to
a tune when it opens (no test opens a real tune), the web player (no balance there), and the phone.

**On the phone, 2026-12-05** (APK 1713, `87141aee`): I reported it working. **Not yet:** the car. Merged into `develop` on
2026-12-05 at my word, before the car.

**In the car, 2026-12-06**, as I reported: with the balance 40% to the right the stereo is even from the
driver's seat. The per-output profile stays an idea; nothing asks for it now.

## B71. Floating controls: Keep asks twice, a line with the tune, the app's colours — merged into develop 2026-12-01, raised 2026-11-30

Raised by me on 2026-11-30 for the floating panel (Previous, Play, Next, Keep). Nothing built.

- **Keep is easy to hit by mistake**, so it should ask for a second tap. What a stray tap does today,
  from the code: it adds the tune to the open playlist and saves the playlist **with every earlier
  unsaved edit**; a tap never removes. A plain double tap would leave the first tap doing and saying
  nothing, so the agent proposes two steps instead: the first tap turns the button into "Tap again"
  for about three seconds, the second saves; a change of tune cancels it. **Decided 2026-11-30:** two steps,
  the first tap arms, the second confirms.
  **Built on `feature/b71-floating-controls`, 2026-11-30:** the armed button shows a tick, an outline and
  "Keep?" / "Zapis?"; it lapses after 3 s (10 s with touch exploration, or longer by the phone's own
  setting) and is taken back by another tune, playlist or membership, another button, a drag, the screen
  going off and closing. A tune already on the playlist asks too. The notification's heart is unchanged.
  **Taken in my absence:** "Tap again" / "Jeszcze raz" need 52 and 64 dp where a button has 51, so the
  captions are the short questions; the whole sentence is said to TalkBack. **Checked:** `KeepConfirmTest`,
  `FloatingControlsPanelTest`, and the real overlay window in `FloatingControlsWindowTest`, 14 rules broken
  once each, the caption on Android 10, 13 and 15 at text sizes to 200%. The first version disarmed only
  once the panel was drawn again; the armed state now lives outside the drawing. **Not checked:** the phone, TalkBack.
- **One subtle line above the controls with the tune playing**, as low as possible. Feasible from the
  code: the panel is the app's own overlay window drawn in Compose, sized to its content, 288 dp wide;
  its state (`FloatingControlsState`) carries no title yet. One `labelSmall` line, title and author,
  cut with an ellipsis; it adds about 16 dp at normal text size and grows with enlarged text.
  **Built on `feature/b71-floating-controls`, 2026-11-30**, so: title and author as the dock names them, a
  little quieter than the captions, no press of its own (a finger there drags the panel), and no line or gap
  without a tune. While a tune loads the line names the tune the dock names. **Checked:** the state, the
  panel (one line for long, enlarged and right-to-left titles, 10-20 dp added) and the window staying on
  screen when it grows; six rules broken once each. **Not checked:** the phone.
- **The theme's colours, perhaps.** I want to see it first. Today the panel is dark whatever the app's
  theme: `ProtracktorTheme(DARK, dynamicColour = false)` over a fixed translucent `0xDC101820` with
  white text, for legibility over a busy map. The app's own choice (theme, and wallpaper colours on
  Android 12 and later) can be used instead; the background has to stay opaque enough for the same
  legibility. The **next step** was pictures of
  today's panel beside variants, light and dark, over a map.
  **Drawn and built on `feature/b71-floating-controls`, 2026-11-30**, as a commit of its own that can be
  reverted alone. Pictures of the real panel (`FloatingColoursScreensTest`, in `dist/evidence/1.14/b71/`):
  today; **A** the app's theme and colours; **B** dark with coloured buttons; **C** dark with only the tune
  coloured, which cannot be read with the light theme. **A is built**, as the one that follows the app;
  which stays is my choice after the phone. The panel lets 6% through, the buttons nothing, and it follows
  a change of theme or wallpaper colours while it shows. **Checked:** text at 4.5:1 or more over black and
  over white in four schemes (`FloatingPanelColoursTest`), the window following the settings, seven rules
  broken once each. **Not checked:** the phone, real wallpaper colours, the system's own dark mode changing
  while the panel shows. The × target for dragging the panel away keeps its colours.

**On the phone, 2026-11-30** (APK 1697, `02689aa3`): I reported Keep in two steps working, and the line and
the colours fine, with the line to start at the left instead of the centre. That is done since and not yet
seen. Not reported apart: TalkBack, a theme change while the panel shows. Merged into `develop` on 2026-12-01
(`c31520e4`) at my word.

## B70. AMP's own knowledge: the right replay timing, and the real authors — merged into develop 2026-11-25, raised 2026-11-19

Raised by Ben (AMP) on 2026-11-19, with two problems the daily module map cannot solve:

- **CIA or VBL timing.** A few Protracker modules -- under one percent of AMP's -- were written for
  VBL timing and play far too slowly under CIA, which is what the app uses. The file cannot say
  which it is; AMP measures both durations with its own tool, listens where they differ, and records
  the right replay per module. Ben's own Komeplipop is the example he offered: the version under
  S/Superbee runs over 14 minutes with CIA and about 6 with VBL, and the later Komeplipop-5.0 under
  M/Monty was rewritten for CIA. The right replay is part of a module's details in AMP's API.
- **Authors.** AMP's folders are only where the download routine finds a file; the module's number
  is its identity, and who wrote it -- including co-authors -- lives in AMP's database. Taking the
  author from the folder files some modules under the wrong artist, splits one artist across several
  folders, and never shows co-authors. Ben suggests remapping by the authors listed in the catalogue
  file, which could be heavy for a phone, and recommends the API.

Both, and AMP on the website, point to the same piece of work: reading AMP's API. Open questions
before any of it: what access the API allows an app (keys, limits), whether UADE or libopenmpt can be
told to use VBL timing for one file, and whether the per-module details can be fetched in bulk.

**2026-11-22, what the code says and what I asked Ben for.** The data first: AMP's daily map
(177,875 modules, read on 2026-11-19) already has an `authors` list per module, which the app
ignores in favour of the folder; 5,393 modules name several authors, and in 51,969 the folder is
not among them. But the names carry no ids, and different people share a name -- the modules in
`Powerslave(UK)` and `Powerslave(S)` both list only "Powerslave" -- so grouping by name would merge
composers. The timing: ProTracker modules are played by libopenmpt, which guesses VBL only for
M.K./M!K! modules that would last eight minutes or more under CIA, and offers no public switch to
force it for one file (a small patch in `native/patches` would); UADE, our last resort, has a
per-file `vblank` option. Neither can know which modules need VBL. I wrote to Ben on 2026-11-22
asking for two additions to the daily map: an id for each author, and the replay timing of the
modules that need VBL; and, if he prefers the API, its terms for an app. **Waiting for his answer.**
The claim that libopenmpt's guess misses Komeplipop rests on Ben's report, not on a test here.

**2026-11-23, Ben's answer: both are in the daily map.** Each module's `authors` is now a list of
AMP's people with their ids, `{id, name}`, and each has `replay_timing`: `CIA`, `VBL` or null. In the
map I read (generated 2026-11-22 23:59 UTC, 177,958 modules): 17,084 composer ids against 15,135 names, 1,180
names shared by several people; 115,847 modules CIA, 62,106 null, **5 VBL** -- the three Komeplipops
under S/Superbee and two of Monty's. No API is needed for either.

**Corrected 2026-11-30.** This entry dated that map 2026-11-23 and said null means "not measured".
The map was generated on 2026-11-22, probably before the file Ben announced for 14:00 UTC the next
day, so its counts may be out of date. And null is on no MOD, STK or FST: all 110,687 MODs, 3,297
STKs and 1,868 FSTs carry CIA or VBL, and every null is another format (XM, IT, S3M, MED...), so it
looks like "does not apply". The app was right either way: it asks for VBlank only on `VBL`.

**2026-11-24, built on `feature/b70-amp-authors-vbl`** (from `fix/c146-search-caption`, so one APK
carries both):

- **Authors.** Browse files an AMP module under AMP's composers, not its folder (`AmpComposers`). Ids
  decide who is who. A name nobody else has stays as it is. Namesakes are told apart by the folder
  AMP itself files each one's own modules under when it extends the name (`Powerslave(UK)`,
  `Powerslave(S)`, `Mark(NL)`); where no folder tells them apart, by AMP's id (`Brainiac (AMP 789)`); of
  namesakes only one without a folder of their own keeps the bare name. A folder label that is
  another person's real name gives way to the id. Co-authors go under one label, in alphabetical
  order (`Monty & Superbee`), because AMP lists a pair in either order. A map without composers keeps
  the folder. On the real map: 18,841 author groups against 16,948 folders, 2,628 of them co-authors,
  461 told apart by id. Search finds co-authors too, since it searches the author column.
- **Timing.** A module AMP marks `VBL` is played by libopenmpt with VBlank timing. libopenmpt had no
  switch for one file, so a second patch (`native/patches/libopenmpt/0002`) adds a load setting,
  `load.mod_vblank_timing`, applied before the length is measured so the duration is the VBlank one.
  The marked paths are kept in a small file beside AMP's module numbers (`amp-vblank.txt`), written
  with the index -- five lines, so no column on 177,000 rows and no database migration. Every open
  asks it: playing, describing, sharing as audio and the alarm. Not the loudness measurement, which
  still measures with CIA; that this barely changes the level for the five modules is an
  assumption, not measured.
- **Read once more after the update.** An unchanged map was not read again (B67), so the new reading
  would have waited for AMP's next map. The stored sum now carries the reading that stored it; one
  from an older build no longer matches, and the map is read once.
- **Two passes over the map**, because who is who needs every module first and holding 177,000
  entries until then is what RV-B012 removed: 5.2 s on the host for both passes over the real map
  (the single pass before was not timed); on the phone, the time is not measured.

**Checked:** `AmpComposersTest` (composers over folders, co-authors in one order, namesakes by folder
and by id, the clash, old map shapes, `VBL`/`CIA`/null, the VBlank file), `TrackFilesTest` (only
AMP's modules ask), `LibraryDownloadsTest` (a sum kept by an older reading is read again); each of
eight rules broken once to see its test fail. `scripts/check-openmpt-vblank.sh` builds the patched
libopenmpt on the host: a synthetic M.K. module with `F40` lasts 15.00 s with CIA and 81.92 s with the
setting; with the patch reverted the setting is ignored and the check fails (15.00 s both ways).
The real map read through the new parser once (a temporary test, not kept): the five VBL modules
marked, `Powerslave(UK)`/`Powerslave(S)` and the four Marks apart. The release APK's engine carries
the setting for all three ABIs.

**Checked on the phone** (APK 1679, `4b9b1370`, 2026-11-25): AMP's index downloaded again after the
update rather than reported up to date; AMP → MOD lists "Monty & Superbee" and two Powerslaves; the
Komeplipop under Superbee lasts about 6 minutes. Merged into `develop` on 2026-11-25. **Not
checked:** the time the two passes take on the phone; whether tunes added to playlists before the
update still show the folder as author (from the code, "More from this author" reads the current index,
so it goes to the composer either way). **Found afterwards, 2026-11-30:** bookmarks of renamed AMP
authors break (`docs/STATUS.md` C147, AMP bookmarks after B70).

**Labels, 2026-11-30, merged into `develop` 2026-12-01 before I tried them on the phone.** Of namesakes no folder tells apart, the one with
more than three times the modules of the next keeps the bare name ("Brainiac" with 177, and
"Brainiac (AMP 790)" with 4); with nobody so far ahead all keep the id. Co-authored modules count for
each author. On the map generated 2026-11-22: labels with an id 461 before, 313 after (908 modules).
The map is read once more after the update (`READING`). **Checked:** `AmpComposersTest`, four rules
broken once each. **Not checked:** the phone. **Known:** a label can change when AMP's counts do.

**Asked Ben on 2026-11-30** (I sent the mail that day; the text as sent is not recorded): whether the five VBL modules are the complete list or measuring continues;
and whether the order of a module's authors means anything (the first being the main author), which
would replace the alphabetical order: 176 of 2,452 sets of co-authors appear in more than one order.

**Ben's answer, received 2026-11-30.** (1) The five VBL modules are ones he made and knew needed it; AMP has
an analysis of every module whose length differs much between the two replays, and will listen to each and
mark it, which will take time. The app reads whatever the map marks at each index refresh, so nothing
changes here. (2) The order of a module's authors says nothing: it is who was registered first, not who
started it or did most. He adds that Modland's "x" with "y" makes no sense to AMP. So the alphabetical order
stays. **Open:** whether that remark is about the order only, or whether a co-authored module should be
listed under each of its authors instead of under a joint label. He plans a short AMP news item about
Protracktor in the days after. I answered by mail, as I reported on 2026-12-01; the text as sent is not recorded.


## B69. Now Playing's actions in one scrolling row — merged into develop 2026-11-15

Raised 2026-11-14 before new store screenshots: the actions in Now Playing were too large for the
room they took. Settled on pictures the same day: one row of small buttons (slim pills, icon above
label), all as wide as the longest of their short labels (In playlist / Na playliście, Author /
Autor, Add / Dodaj, Alarm / Budzik, Share / Udostępnij), their full names said to TalkBack. When
they do not fit, the edge they continue past fades into the sheet and carries an arrow that moves
the row that way; when they fit, neither. About 56 dp instead of about 156. Built on
`feature/now-playing-actions` and merged on 2026-11-15 after I checked APK 1594 on the phone.

**Checked:** `ScrollingActionRowTest` (the arrow only on the side with more, moving the row, to the
end and back; none when everything fits; equal widths with labels of different lengths; the full
name said; Now Playing's actions in the row), each guard broken once to see it fail -- the width
test first passed with its guard broken, its labels all being one length, and was made to tell.
Pictures in `dist/evidence/now-playing-actions/`, in a sheet frame drawn by the screenshot test.

## B68. The playlists sheet as cards — merged into develop 2026-11-14

Raised 2026-11-14: the list of playlists (a tap on the playlist's name) looked out of step with the
rest of the app. Shaped on pictures the same day after the alarms' cards: one rounded, contrasting
card per playlist with little air between them; a cover with the playlist sign, a tick on the open
one, which also says Open beside its count, so it is not told by colour alone (it was before); the
count in words where a bare number read as a row number; New and Import as small labelled actions
beside the title instead of outlined buttons under the list; the list grows with the sheet. What a
card and its menu do is unchanged. Built on `feature/playlist-sheet` and merged on 2026-11-14 after
I checked APK 1588 on the phone, all of it.

**Checked:** `PlaylistSwitcherTest` (cards with their size in words; the open one marked and saying
so; a tap opens that playlist; New and Import beside the title; the menu still exports), each
guard broken once to see it fail; the menu's delete dialog in `HoldToConfirmDialogsTest`. Pictures
in `dist/evidence/playlist-sheet/`, the sheet's frame drawn by the screenshot test as Material draws
it (the sheet's own window is beyond its capture). New's naming dialog cannot be driven in this
harness (its blinking cursor never lets it settle); I checked it on the phone.

## B67. AMP's map fetched only when its MD5 has changed — merged into develop 2026-11-14

AMP publishes `/download/amp_modules.md5` beside its module map (2026-11-12, `PLAN_AMP.md`). Built
on `feature/amp-md5` and merged on 2026-11-14, to be lived with for a few days before a release
(APK 1585): refreshing AMP asks for that file first (a few dozen bytes) and
fetches the map (about 10 MB over the wire, 45 MB unpacked) only when the sum differs from the one
kept with the stored index, or the index is gone or built by other decoders; otherwise it says AMP
is up to date. The sum kept is that of the map actually stored, and only once it is stored. A sum
that cannot be read changes nothing: the map is fetched as before. Same host as the map, so the
privacy policy and data safety answers are unchanged.

**Checked:** `AmpMapSumTest` (reading AMP's file, the MD5); `LibraryDownloadsTest` (unchanged map not
fetched and said; changed map fetched, stored, its sum kept; no readable sum fetches; a gone or
stale index fetches; a map that did not land keeps no sum), each broken once to see it fail. The test
class now runs under Robolectric, since AMP's map is read with Android's JsonReader. **Not
checked:** the phone, against AMP's live server.

## B66. How many tunes are in the queue — merged into develop 2026-11-14

Raised 2026-11-11: it would help to see how many tunes are waiting in the queue. Meant, as I made
clear on 2026-11-14: **in the Queue view, how long its list is** -- the source's tunes with those
queued by hand, the latter going as they play. Built on `feature/queue-count` and merged on
2026-11-14 after I checked APK 1591 (`908fc6cc`) on the phone:

- **The Queue view's header** says under the source how many rows its list has, and how many of them
  were added by hand: "11 tracks · 3 added by hand", or "8 tracks" with none. It is the count of the
  rows shown, so a tune queued by hand drops out of it once it has played.
- **Also kept, built first on a reading of the wish I liked as it was:** a count on the corner of
  Queue's button, on the full dock and the collapsed one, of the tunes queued by hand only, shown
  while something waits, "99+" past two digits, and said to TalkBack as the button's state.

**Checked:** `QueueExperimentUiTest` (the header's count with and without tunes queued by hand, and
falling as one is gone); `QueueCountTest` (nothing for none, the number, 99+); `DockCollapseUiTest`
(the badge and TalkBack's state on both forms of the dock, absent with nothing waiting), each broken
once to see it fail. Pictures in `dist/evidence/queue-count/`.

## B65. ~~Stereo mix in Settings as a three-part pill~~ — done, merged 2026-11-12

Raised 2026-11-11: the stereo mix choice in Settings should be one three-part segmented pill, as
the language choice is, rather than separate buttons. Built in the redesign's round 3 (B63) on the
control the theme and the language use, each part with its icon; checked on the phone by me on
2026-11-12 (APK 1561) and merged with the redesign.

## B64. A more compact History, Browse's scrollbar, holding to delete — merged into develop 2026-11-13

Raised 2026-11-11, shaped 2026-11-12 on pictures from the whole app; built on
`feature/browse-history` and merged into `develop` on 2026-11-13 on my word, after the full suite
passed on the branch (APK 1575). Checked on the phone by me on 2026-11-13 (APK 1575): all of it
works, the hold inside the delete dialogs included.

- **History:** the list straight under the top bar. Search is on the top bar as on every Browse
  level; selecting is said on the top bar (the way out, how many, Select all) instead of a row over
  the list; the paging (two arrows, the range between) and **Clear all history** sit at the foot,
  always in view, far from Search. The rows themselves were not what took the room; the rows above
  them were.
- **Holding to delete:** Clear all history is held for three seconds, not tapped (one tap used to
  clear it all with no way back); the dialogs deleting a playlist, a catalogue's index, song data
  and replay routines keep saying what goes, and their yes is held too. TalkBack's click asks first,
  or confirms inside a dialog that has asked. The rule is in [ARCHITECTURE.md](ARCHITECTURE.md).
- **Browse's scrollbar:** a catalogue's formats and authors have the scrollbar the tunes have; while
  the thumb is held a bubble says where the list is (position and count, or an author's first
  letter), in Browse and in the playlist.

**Checked:** `HistoryBrowseUiTest` (the foot, paging, the hold let go early and held to the end, a
tap's hint, TalkBack's dialog), `ShellNavigationUiTest` (History's search on the top bar and Back
closing it; selecting on the top bar, in English and Polish), `HoldToConfirmDialogsTest` (each
dialog's yes is the hold; a tap deletes nothing; TalkBack confirms), `ScrollbarBubbleTest` (the
bubble while held and gone after; no bar on a list that fits; the authors' bar and letter); each
broken once to see it fail. On the host the hold inside a dialog could not be driven; the phone
showed it working.

## B63. Redesign: bottom navigation, a collapsible dock, one header row — merged into develop 2026-11-12

Raised by testers (pointing at Spotify) and decided 2026-11-11 with the playlist kept as the home
screen: [UI_REDESIGN.md](UI_REDESIGN.md) holds the plan, the decisions and what was built. Built
unattended on `ui/redesign` (stages E1–E4 merged into it without a phone check, as agreed; E0
merged after one); merged into `develop` on 2026-11-12 after my phone checks of each round.

**Checked:** `ShellStateTest` (the stack, Back, tabs, the saver), `ShellNavigationUiTest` (each tab
opens its place and marks itself; Back from a tab; a tab replaces the stack; More's History, Saved
places, Settings, WEB, and WEB held opening the scanner, which hides the bar), `DockDragTest`,
`DockCollapseUiTest` (grip, swipes and their TalkBack actions, the collapsed bar seeking, Play,
Queue, + at the right edge), `DockShellUiTest` (the grip dragged in the real shell; the form
remembered across a new shell), `ShellSelectionUiTest` (the bar steps aside while selecting, in the
playlist and in Browse); each failed once its guard was broken. Existing tests changed where the
shape did on purpose (named in each stage's commit). Screenshots at 360 dp, EN and PL, light and
dark, of the playlist, collapsed dock, selecting, editing, Browse, Search and Random:
`dist/evidence/ui-redesign/`.
**Not checked:** the phone; closing More with Back or a tap beside it and opening it again (the
host cannot send Back to the sheet's window); TalkBack.

**After the first phone check (APK 1548):** the grip went, the collapsed dock took the shape of my
sketch (seek bar along the top, scrolling tune and author, +, a smaller Play, Queue as an icon),
History and Saved places went back under Browse, floating controls stay; the crash on a swipe back
was C140. **Checked:** `DockCollapseUiTest` (a drag down collapses with no grip drawn; the dock's
TalkBack actions; + before Play before Queue; the seek bar above the tune), `DockShellUiTest` (the
dock dragged in the real shell), `ShellNavigationUiTest` (More without History and Saved places;
History opened from Browse marks Browse and Back returns to Browse's start). **Not checked:** the
phone.

**Rounds 2 and 3 (2026-11-11/12, APKs 1559 and the next):** Search with the magnifier again; the
collapsed dock's swipes on its whole row; its seek bar on the top edge with a ▲; two places on the
bar chosen in Settings; Settings in titled sections; B65's stereo pill; the share length as a
slider; the collapsed dock's content centred; Queue with a background; WEB keeping both bars.
Details in [UI_REDESIGN.md](UI_REDESIGN.md). **Checked:** host tests of each (shell tests for the
bar's places, Back and WEB; Settings order and the slider; the dock's edge bar, swipes and drags),
each guarding test broken once to see it fail; the dock's centring and the full dock's dot measured
on screenshots. Rounds 2 and 3 checked on the phone by me on 2026-11-12 (APKs 1559 and 1561); Play
and Queue then sat too close and were moved 12 dp apart. **Not checked:** that gap on the phone;
TalkBack.

## B62. Alarms: add music from the editor, a floating New, better screens — done and merged 2026-11-11

Raised 2026-11-10: add tunes to an alarm from the alarm's own editor; a floating button at the
bottom right for a new alarm; the alarm screens made better to use in general. Analysis and the
selected shape: [ALARM_UX.md](ALARM_UX.md).

**Built on `feature/alarm-ux`, 2026-11-10, unattended; phone check of APK 1.8.0 (1522), `0aeeb051`, reported working, and merged 2026-11-11.**
- **Add music** (icon and label) in the editor's Music section, and as the Music tab's floating
  button, opens a picker inside Alarms: a search field, Playlists (each opened to its tunes) and
  History; typing searches the saved playlists and the catalogues on the phone (every word, title,
  file name or author). Each tune has **Add**; picks are prepared one at a time
  (`AlarmMusicQueue`) and each row says *Waiting*, *Preparing…*, *Added*, or why it failed with
  *Try again*. A bar at the bottom counts them and has *Done*. Tunes added from the editor are
  ticked in the alarm being edited, which still needs *Save*. The library's 64-tune limit is said.
  Preparation uses the player's own loader and `MusicAlarms.prepare`, which now hands back the
  prepared tune's id; the wake-up path is unchanged. Opening Alarms on its own and adding music
  starts the player's controller, which loads its state and plays nothing.
- **Floating button**, bottom right: *New alarm* on Alarms, *Add music* on Music; *New alarm* left
  the header. At 32 alarms it says why instead of opening an editor. The list keeps room at its end.
- **List:** the next alarm first, with how long until it (within a day). Cards say values: the
  name as a title, the days as *Weekdays*, *Weekends*, *Every day*, *Once* or the days, the music
  by its first tune and *+n*, the status as *Rings …* or why not. The whole card opens the editor;
  its actions are *Test alarm* and *Delete*, in the smaller row. An alarm that is off is faded.
- **Editor:** *New alarm* or *Edit alarm*; *Rings …* under the time, as time and days change;
  why *Save* cannot be pressed while no ready tune is ticked; Back with changes asks *Discard* or
  *Keep editing*; the section is *Music*.
- **Music tab:** *Used by n alarms*; deleting a tune in use names the alarms that lose it.
- Not done: marking tunes already in the library as *Added* before they are picked (the library
  knows a tune by the subsong it rendered, which is not known until it is opened); adding a tune
  again only refreshes its facts, as *Use for alarms* does.

**Checked:** `AlarmSummariesTest`, `AlarmCandidatesTest`, `AlarmMusicQueueTest` (one at a time,
states, retry, the limit), `AlarmMusicSourcesTest` (real SQLite: playlists, History, catalogue
search), `AlarmUxUiTest` (floating button per tab and at the limit, a tune added from the editor
ticked and saved only with Save, Discard / Keep editing, why Save is off, the card values and the
next alarm, Used by and the delete warning); each failed once its guard was broken. Writing it
found that the editor's *Rings* line crashed for an alarm with no music, and that the floating
button did not carry its label for a screen reader; and lint, that the next alarm's wait used a
call Android 10 and 11 do not have (`Duration.toSeconds`); all three fixed. The existing alarm tests changed
where the shape did on purpose: *New alarm* is the floating button, a card opens by tapping it.
Screenshots at 360 dp, English and Polish, dark and light: `dist/evidence/b62-alarm-ux/`.
On the phone (APK 1522) it was reported working. **Not checked:** TalkBack.

## B61. Search in Browse finds the tunes below too — done and merged 2026-11-09

Raised 2026-11-09, right after B60 merged: Search in Browse should find a matching folder on the
level ("mod" finds a folder called MOD) and, at the same time, every file further down with the
words in its name. Agreed the same day, on the condition that it takes little room.

**Built on `feature/browse-filter-below` 2026-11-09; after two rounds of changes below, the phone
check of APK 1.7.0 (1515), `7de56daa`, was reported working and it merged the same day as
`db3d8b01`.** No second mode and no switch: while Search
is open with words in it, the matching rows of the level come first and, under one heading ("In
folders below"), the tunes further down that match. Below an archive's formats that is the whole
archive; below a format's authors, that format; below a folder on the phone, its subfolders. An
author's own tunes have nothing below them. The rule is Browse → Search's (every word, in the title
or the author, so an author's name also finds that author's tunes); for the phone's folders, the
playlist's. File extensions are part of the name, as in both of those, so "mod" also finds `.mod`
files. Nothing new is stored: no column, no index, no schema change; the rows the archive's download
already put on the phone are asked. Asked a moment after typing stops, capped at Search's 2,000
(the heading says when it is cut). A tune below plays the tunes found, from it; Select all, Add
and Share take the level's tunes and those below. WEB: the same, from the catalogue this browser
holds.

**After the first phone check, 2026-11-09 (APK 1514, `80f6987c`)**, these were reported and
changed on the branch:
- *Back to source* from the queue said the source was gone after playing a tune found below. The
  queue had been named as a search with no words, which no Browse state could match. It is now a
  source of its own, the place and the words (`Modland / Protracker: "lotus"`), and the way back
  reopens that level with its Search and what it found. The tunes found are kept in the Browse
  state for that, not only on the screen.
- Back while the queue covered Browse closed Browse's Search underneath instead of the queue (a
  B60 defect: Browse's own Back steps were registered after the queue's). Search and a selection now
  leave Back alone while the queue or Now Playing is in front.
- *More from this author* from a narrowed level came back to the playlist; it now comes back to
  the level, Search and all, as it already did from Browse → Search.
- The count of tunes appeared above the folders a moment after them and pushed them down. It is
  now in the "In folders below" heading, which arrives with the tunes; the header above is only
  for a level's own tunes. With none of those, ticking starts in that heading too.
- Asked the same day whether the on-phone and played-before marks belong on these rows: they do,
  and the tunes below now get them, and learned titles, like the level's own rows.

**After the second phone check (APK 1514, `3db6579e`):** the on-phone mark was still missing on
the tunes below -- the set of marks is recomputed for the rows on screen and replaced whole, and
it counted only the level's own rows, so it dropped theirs; it now counts both. And coming back
from a folder found by Search left the list a row lower than it was: the way back always put the
tapped row at the top, which in a short list moves it. It now moves only as far as needed to show
the row, which is not at all when it is already in view.

**Checked:** `BrowseFilterTest` (where "below" is; a folder's own files and a neighbour named alike
are not below it), `CatalogueSearchWithinTest` (one archive or one format, title or author, nothing
typed asks nothing), `BrowseFilterUiTest` (the real shell: the heading and rows in a format and in a
folder, Select all, a tune below playing as found), the page check `check-page-browse-filter.mjs`
(both levels, playing, Select all, the older answer staying while new words wait, nothing below an
author); each failed once its guard was broken. After the phone check: `QueueSourceNavigationTest` (back to the
place with its Search and tunes; Back with the queue in front closes the queue),
`BrowseNavigationTest` (a jump from a level comes back to it, one from elsewhere does not),
`BrowseFilterUiTest` (no header above the folders; History marks for the tunes below); each failed
once its guard was broken; so did `BrowseFilterUiTest`'s way back from a folder leaving the
list in place. The UI's wiring of the jump from Browse, the on-phone mark for the tunes below, and the page's way back to the source and jump from a narrowed level are not tested. Screenshots at 360 dp, English and Polish, in
`dist/evidence/b61-browse-search-below/`. On the phone (APK 1515, `7de56daa`) it was reported
working. **Not checked:** the time a search below takes on all of Modland, measured rather than
felt, and the page in a real browser.

## B60. Search in Browse, as in the playlist — done and merged 2026-11-09

Raised 2026-11-09, before 1.8.0: AMP's formats hold thousands of authors, and scrolling for one is
slow. Wanted: a Search button in Browse that works exactly like the playlist's, narrowing whatever
the level lists -- folders when it lists folders, files when it lists files. Decided the same day:
on the page too, and in 1.8.0.

**Built on `feature/browse-filter` 2026-11-09; phone check reported working and merged the same day as 7208d8b5.** *Search* (icon and label) in Browse's bar on an
archive's formats, a format's authors, an author's tunes and a folder on the phone (its folders and
files); not on Browse's own start, the list of archives, Search or History, which have nothing to
narrow or their own field. The field takes the title's place. Matching is the playlist's rule (every
word, any order, case and accents aside; tunes by `PlaylistSearch` itself, by the title they show).
Each level keeps its own query while Browse is open, so narrowing authors, opening one and coming
back finds them still narrowed; leaving Browse forgets them. Back (and the bar's arrow) drops the
keyboard, then Search, then the level; a selection goes first. Playing a match plays the whole level
from it, as the playlist does; Select all, Add and Share take only what is shown. Nothing matching
says so. WEB: the same in its Browse bar, Escape and Back included (`browse-filter.js`). Not copied:
the playlist's dimming of the rest of the screen while typing.

**Checked:** `BrowseFilterTest` (the rule), `BrowseFilterUiTest` (the real shell: the button, the
field, narrowing, per-level memory, Back order, where it is absent), the page check
`check-page-browse-filter.mjs`; each test failed once its guard was broken. The bar rendered at
360 dp in English and Polish, Search closed and open, fits (`dist/evidence/b60-browse-search/`).
On the phone (1.7.0 build 1510, `e9685faa`) it was reported working. **Not checked:** the page in a
real browser.

## B59. Select all, and Share for a selection — done and merged 2026-11-09

**Built 2026-11-09 (Android and WEB); phone check reported working and merged the same day.** The playlist and Random selection bar
has *Select all* / *Select none*, and **Share** replaces *Share with Protracktor* there and in Browse.
Share opens the one-tune share list in the plural: *Share the files* (one share with every file,
fetched if not cached, names made unique in the batch, unreadable ones counted), *Share the links*
(one per line, files on the phone counted), *Share with Protracktor* (the list link). One ticked tune
keeps the one-tune menu, *Share as audio* included; several do not get it. The playlist bar now
puts the count on its own line over four equal actions, which the Polish labels needed. WEB: *Select
all* in the playlist bar; Share offers *Save the files*, *Copy the links* and *Share with
Protracktor*. Rules shared by name and tested on both sides (`SelectionShare`, `selection-share.js`).


With tracks selected:

- **Select all** somewhere in selection mode.
- The bottom action **Share with Protracktor** becomes **Share**, offering for the whole selection:
  the links one per line, a *Share with Protracktor* link carrying the list, and the files
  themselves. *Share as audio* for many tracks probably not: it renders each file and takes a while
  per track. Same options as the one-track share menu otherwise (`ShareMenuItems`).

## B58. Reorganize the application UI and playlist view — discussion

User feedback recorded on 2026-11-05: reconsider the overall interface, playlist view and
organization of application views. Discuss the design before implementation; no replacement
layout is selected by this request. Keep the broader redesign separate from the small pre-release
Browse ordering and Settings navigation adjustment.

## B57. Music alarm clock — integrated experiment

Requested by a real tester on 2026-11-03: multiple music alarms, prepared track selections and
an animated three-choice recognition challenge. Selected for Android; subsequent feedback adds
artist/year questions and refines editing, delivery and dismissal. Architecture hardening selected
on 2026-11-04 keeps the feature reversible through one build policy, with no new database schema.

Integration into develop was approved on 2026-11-05; the feature remains enabled by default.
The latest architecture still has an outstanding physical-device checklist.
See [architecture](ARCHITECTURE.md#music-alarms), [build policy](BUILD.md#music-alarm-build-policy),
[testing](TESTING.md#music-alarm-phone-trial) and [current status](STATUS.md). It is outside tagged 1.5.0.

## B56. Consider searching while typing — discussion, recorded 2026-10-31

**Decision, 2026-11-07: not now.** The WEB catalogue search does not search while typing either; History,
playlist search and suggestions do, on both. Revisit after measuring index search speed on a phone.

Request recorded 2026-10-31: consider updating music search results as the query is entered,
instead of requiring explicit submission. This concerns result retrieval, not the existing
recent-query dropdown (B46/W09); live filtering in History (B49/W10) already exists.

Before selecting implementation, discuss affected views and sources, minimum query length,
debounce, cancellation of stale work and interaction with explicit submission and suggestions.
Keep B55's search within an open playlist distinct from catalogue search. Filter changes that
currently clear results are a related, separate discussion in
[Q17](OPEN_QUESTIONS.md#q17--search-results-after-changing-the-filter).
No timing policy, platform scope or implementation is selected by recording this request.

## ~~B55. Search within the open playlist~~ — completed and accepted, 2026-11-01

User request recorded 2026-10-31; compact-header interaction selected 2026-11-01. Search replaces
its existing chooser row with an animated field. Focus keeps the field/results bright and dims
surrounding controls; playing a match restores normal brightness while retaining the filter.
Closing search restores the full list and previous viewport. Match title, author, filename and
path with the existing word/accent rule, including unsaved edits, while retaining the full playlist
as playback context.

Implemented on Android and WEB through `feature/playlist-search`. Corrected result emphasis and
overall appearance received positive phone feedback on 2026-11-01; integration into `develop` is
approved. Automated checks passed; APK 1.4.0 (1417), source `c884b4c`, retains its original identity.
Detailed physical-browser and device checklist outcomes are recorded separately.
History search (B49/W10), cross-playlist search (W11) and B56 remain separate.
[Selected behaviour, constraints and verification](PLAYLIST_SEARCH.md).

## B54. Floating playback controls — Settings opt-in selected for 1.5.0

Selected 2026-11-01: replace the compile-time gate with a saved default-Off Settings choice.
Enable the existing dock hold without automatic panel display; Off hides the panel without
pausing, and process restart preserves availability without restoring an overlay. Implementation
is on `feature/floating-controls-settings`; the combined AMP/controls candidate 2794a1db passes
the full gate/lint and APK inspection. Integration is approved and merged as **3519f05b**,
2026-11-02; detailed device/checklist outcomes remain separately unreported.
[Current artifact and results](RELEASE_1.5.0_PREPARATION.md). Earlier experiment handoffs below retain their source identity and are historical.

### Original experimental integration — 2026-10-26

Decision, 2026-10-26: retain the satisfactory phone trial in develop with
`FloatingControls.ENABLED = false`. This is experimental integration only; public availability
requires a later explicit decision. Merged as **afab610** after 54 focused checks/lint and a
verified minified Off build, source 0e9d361; the full suite was not repeated. The latest
enabled trial APK remains 1.4.0 (1313), source 2497632; individual device scenarios were not
separately reported. The description below applies when the experiment is compiled On.

Selected for implementation after discussion on 2026-10-25: optional controls above other Android
apps, motivated by Random playback with Google Maps visible. The horizontal panel has Previous,
Play/Pause, Next and the existing add-and-save playlist heart. The 2026-10-26 follow-up replaces
the drag handle/Hide buttons with whole-panel dragging, animated edge docking and a temporary
bottom **× Hide** drop target. Previous/Next holds skip files exactly as in the dock.
Activation is manual by holding the dock Play/Pause control, with an explicit overlay grant. Pause retains
the panel; Hide leaves audio playing; normalized placement is remembered. Use the same playback
controller and save guards as the notification. Implementation is on
`feature/floating-playback-controls`, approved for integration with the compile-time gate Off.
[Analysis, selected scope and verification](FLOATING_CONTROLS.md).

## B53. Integrate a free music library — idea, recorded 2026-10-25

New feature proposal: connect an additional free music library. The intended service and URL
have not yet been identified. Establish those before assessing catalogue access, playback and
download options, metadata, supported formats and integration terms. No provider, access method
or implementation has been selected.

## B52. ~~Consistent perceived loudness between tracks~~ — DONE 2026-10-23

Retained and merged as **4aab46e** after phone feedback reported comparable perceived loudness
for Studium Fałszu (Jakim) and Lotus 3 Space ninja with normalization enabled. Android Off/On,
default Off, bounded pre-analysis, content/subsong/mix cache and fixed trim with sample-peak
headroom. Settings now uses regular, concise PL/EN wording. Cleanup source d68bfad passed
1163 tests/full host gate/lint; all 53 native/DSP checks pass. No APK was requested for the
integration step; later device builds are recorded in the contract. Individual device scenarios and
power/accessibility remain unreported. [Contract and integration](VOLUME_NORMALIZATION.md).

Listening feedback, 2026-10-22: playback levels vary considerably between tracks, making a quiet
track followed by a loud one unpleasant. This was selected as a separate experiment after
Queue's return-to-source navigation, not part of that earlier change.

The goal is consistent perceived track-to-track loudness, not a louder global volume setting.
The implementation combines bounded prefix measurement with fuller listening statistics and conservative
fixed trim, accounting for loops, unknown lengths, stereo modes and focus ducking. It does not
promise perfect first-play matching or certified true-peak limiting. The original report did not
identify a pair; the follow-up comparison above supports keeping the feature without a target
slider. It does not establish catalogue-wide matching or measured device power cost.

## B51. Save an individual subsong in a playlist — SHELVED until production access, 2026-11-07

**Shelved on 2026-11-07, not abandoned.** An implementation exists on the unmerged branch
`feature/subsong-playlist-entries` (head `01a8bde0`, based on develop `eb568c3c`): Android and WEB,
schema 24 with a tested migration, M3U/JSON/handoff support, host checks passing; never tried on a
phone. It is held back because it changes playlist entry identity across queue, heart, History,
search, export, handoff and alarms, and its schema migration is one-way, while the closed test needs
testers using the app daily without regressions in its core. Resume after production access is
granted: rebase onto develop (conflicts expected in the controller, worklet and `app.js` after
C131), rerun the full gate, then a phone trial with playlists exported beforehand. Schema 24
remains reserved for it. The requester was not recorded.

**Its schema number moves when it resumes** (2026-12-21): B77 took 25 and left 24 empty here, so a phone
that ran B77 is past 24 and would never run B51's migration under that number. B51's migration takes the
next free version instead; what it changes does not touch B77's columns.


Request recorded 2026-10-21: allow adding a selected subsong to a playlist rather than only the
whole music file, which may contain hundreds of subsongs, including files reporting 256.
The saved entry should identify the wanted subsong so it can be replayed directly. This is
explicit selection, not a request to expand every multi-subsong file into hundreds of rows.

No equivalent playlist request was found. B40 concerns measured lengths and B12 gapless transitions;
[A2](BACKLOG.md) describes the existing file-level subsong model. Before implementation, discuss
entry identity/duplicates, presentation, transport and queue semantics, persistence/export and
compatibility with existing whole-file playlist entries. Preserve existing saved data if a future
migration is needed; A2's historical disposable-test-data assumption no longer applies. No UI,
schema migration or implementation schedule is selected by this wishlist entry.

## B50. Animated first-run tutorial — built as a welcome screen and hints, checked on the phone and merged 2026-11-22, recorded 2026-10-21

**Built on `feature/b50-welcome-hints`, 2026-11-21, checked on my phone 2026-11-22:** a welcome screen on
a fresh install (Online catalogues, Music on this phone, Later), and five one-time hints shown
where their gesture is used, one at a time, with the rest of the screen dimmed -- the dock, swipe
to queue, the Queue, Random's dice, hold to delete. Settings → About shows either again. No
animated tutorial, as decided. Details and what was checked: [the analysis](TUTORIAL_ANALYSIS.md) §8.



Raised again 2026-11-11, during the redesign: a welcome page or tutorial on first launch, and on
request from Settings. Still to be done; the redesign changes what it would show.

An app user requested a short multi-page introduction with animated pointers demonstrating
app usage, available on first launch and/or manually from Settings. Record it as future work;
implementation and the final design have not been approved. A skippable introduction with
Settings replay and safe animated previews is the initial recommendation, not a selected design.
Cover sources/indexes, Search/Random, playlists, the unified queue, gestures and Now Playing
without operating on real music or user data. Accessibility and EN/PL content are part of the
scope to evaluate. Reuse A46's index explanation rather than duplicating that requirement.
[Analysis, alternatives, risks and open choices](TUTORIAL_ANALYSIS.md), rewritten 2026-11-20 for the
redesigned app: the recommendation is now a welcome screen that gets to music, then one-time
hints where gestures are used, and no animated tutorial for now.

## B49. Search in History — owner accepted and merged, 2026-10-15

Requested by the owner on 2026-10-15: search previously played tracks from the History view.
This is playback History search, not B46's recent search-query suggestions. No separate existing
request was found. The owner selected live literal phrase filtering over title/author/filename,
case-insensitive, across all History, with 200 ms debounce and paged newest-first results.
Clearing the input restores full History; filtering must not change the active playback queue.
Implemented on `feature/history-live-search`; 897 tests and lint passed (zero errors/72 warnings).
After the minified trial APK **1.4.0 (1185)** handoff, the owner reported satisfactory operation
and authorized merging at `ef8cd39`. Individual device/checklist details were not separately
supplied. Play release remains a separate owner-driven step; nothing was published here.
[Contract and verification](PLAN_HISTORY_SEARCH.md).

## B48. Add the playing track from the notification — owner accepted and merged, 2026-10-14

Merged into develop at `61886e7`, followed by the accepted combined B46 trial at `7111c47`.
The owner gave overall acceptance; individual checklist/device/build details were not separately
reported. The dated pending checkpoints below are historical. [Closeout](STATUS.md).

An app user requested a heart action in the player notification to add the playing track directly
to a playlist, relayed by the owner after testing on 2026-10-13. The owner asked how the action
should behave when the track is already present. The destination was initially open; the owner
selected the active playlist in the decision below on 2026-10-13.

Initial recommendation: an outlined heart adds a missing track; a filled heart indicates
membership in the destination playlist. A repeat press must not add a duplicate or remove the
track unexpectedly; explain that it is already present. A destructive favourite toggle is an
alternative that was not selected. The contract below resolves destination, background feedback,
playlist switching, persistence and track identity.
See [Q16](OPEN_QUESTIONS.md#q16--notification-heart-destination-and-existing-membership).
**Owner decision, 2026-10-13:** implement add-only to the currently selected playlist. Save that
playlist's entire working contents immediately, including earlier unsaved edits: the action is
expected to work while the app is hidden or the screen is locked. A filled heart does not remove
anything. Use existing file identity; bind the displayed track/playlist safely against stale actions
and report rejection or saving failure. B6 has been accepted; B48 can proceed on its own branch.
**Implementation checkpoint:** on `feature/notification-playlist-heart`; 67 focused host checks
passed after the saved-app-language correction. Initial guard/payload/completion mutations failed
7/63; app-selection regressions failed 2/14 before correction and feedback bypass failed 2/16.
The final joint gate passed 829 tests with lint
0 errors/72 warnings on the approved stacked B46 branch. Combined minified release 1.3.0 (1154),
source `1452309`, was offered. Owner trial feedback now requires a stable heart position after
Next; B48 `029c943` reserves both transport slots (71 focused checks, four reservation regressions
fail when removed). The corrected combined gate passed 835 tests in 112 suites, lint 0 errors/72
warnings. Replacement APK **1.3.0 (1158)**, clean source `f289863`, is ready; phone retest is
pending. No merge or store release.
[Plan](PLAN_NOTIFICATION_HEART.md).

**Owner-approved follow-up, recorded 2026-10-13 and implemented 2026-10-14:** the saving heart
must stay present to prevent a second tap reaching a shifted Next button. Share the dock's
author/platform/year policy with native notification/session text, use a bold title and a flat P
small icon. B48 `6b4efca` is integrated into B46's trial branch. 88 focused checks passed; negative
proofs fail as recorded in the plan. Restored combined gate passed 852 tests/115 suites, lint
0 errors/72 warnings; replacement **1.3.0 (1162)** APK, clean source `ea04525`, is ready.
Corrected phone acceptance is pending; no merge or store release.
The search field's appearance was reported acceptable; its implementation remains unchanged.

## B47. Bluetooth playback controls — owner request recorded 2026-10-13; verification TODO

The owner requested control from Bluetooth devices, including Next, Previous, Play/Pause and Stop.
The Android `PlaybackService` already registers these transport callbacks with `MediaSession`;
the 2026-09-01 implementation record also names Bluetooth/headphone controls. This is therefore
a request to verify practical device support and address demonstrated gaps, not evidence that
all Bluetooth transport is missing or permission to replace the session architecture.

Check a current release with actual receiver/headset buttons in playlist, Browse and Random,
including background/screen-off use and reconnection. Record the installed build, phone/Android
version, Bluetooth device, supported buttons and outcomes. Stop/resume expectations must be
made explicit if a device differs from the current callback behaviour. No device test or new
implementation is claimed here. This is separate from B44 Android Auto and from the reported
audio-route transition problem in `STATUS.md` C102.

**Owner clarification, 2026-10-13:** headset buttons appear to work in current Android testing;
exact build/headset/buttons and background scenarios were not supplied. The outstanding request
concerns the WWW player, where the owner reports that headset buttons do not work. Existing web
MediaSession handlers are not device evidence. Record the defect as C104 and defer web investigation
and implementation; no new Android transport implementation is selected.

## B46. Recent searches from the search field — owner accepted and merged, 2026-10-14

Merged into develop at `7111c47`, after B48 `61886e7`. The owner gave overall acceptance, without
separately reporting every history/restart scenario. Dated pending checkpoints below are historical.
The accepted sources passed the 852-test gate; no new APK was built for merging. [Closeout](STATUS.md).

Real app-user request, relayed by the owner on 2026-10-13: tapping/focusing the search field
should offer previously submitted searches for reuse. Suggested presentation: show the three
most recent entries, either as the entire list or as a scrollable preview of a longer history.
List size, persistence, clearing, duplicate handling and scope were initially open; the Android
contract selected below resolves the implementation scope.
See [Q15](OPEN_QUESTIONS.md#q15--recent-searches-presentation-and-retention).
**Owner decision, 2026-10-13:** implement on Android. Persist the 20 latest unique submitted queries,
show the latest three when the field is empty, and while typing show at most three recent queries
matching the prefix (`startsWith`, ignoring case). Selecting a suggestion immediately submits it
in the current search scope. Keep queries separate from playback History. No web history or
new clearing control is selected. Remaining implementation/phone checks stay on its task branch.
**Implementation checkpoint, 2026-10-13:** implemented on `feature/recent-search-suggestions`,
stacked on B48 with owner approval. 42 focused host tests passed; deliberate mutations failed
11/42 and sources were restored. The final combined full gate passed 829 tests with lint 0 errors/72
warnings; combined minified release 1.3.0 (1154), source `1452309`, was offered. Owner trial feedback
selected the original integrated magnifier and plain text dropdown without suggestion icons/heading.
The general labelled-action rule does not apply to this specialised input. The corrected combined
gate passed 835 tests in 112 suites, lint 0 errors/72 warnings; replacement APK **1.3.0 (1158)**,
clean source `f289863`, is ready. Phone retest is pending. No merge or store release.
This is search-query history, separate from playback History and B43's listened markers.

## B45. Active playback queue independent of the visible playlist — accepted and merged, 2026-10-21

**Return-to-source follow-up, selected 2026-10-22:** open the originating view from Queue's
existing source name for every source type, not only Random. Preserve transport and normal-size
header geometry; protect dirty playlist drafts and handle missing sources. Practical phone
operation was accepted and `feature/queue-source-navigation` merged as **70e1a61**, 2026-10-22.
Source b225ff9 passed 1147 host tests/full gate/lint; minified APK 1.3.0 (1290) remains the accepted
artifact. Granular checklist/accessibility outcomes were not separately supplied. This does not reopen the
accepted manual-queue baseline. [Contract and verification](QUEUE_SOURCE_NAVIGATION.md).

The complete manual-queue follow-up is accepted after phone testing and merged as **3bc5a98**,
2026-10-21, including shared swipes, pending-only reorder, Info, Clear and C113–C117. Its accepted
baseline APK is **1.2.0 (1261), source 1a1503f**, with 1096 tests/full gates/lint passed.
[Integration record](QUEUE_BRANCH_REVIEW.md#acceptance-and-integration--2026-10-21).
Earlier pending/unmerged records below describe their own stages, not the current merge state.
Further usage feedback, 2026-10-21: the queue has proved useful dozens of times during normal
listening, enabling practical workflows unavailable before the implementation. This is reported
real-use value, not a separately executed checklist or an agent-run phone test.

Real app-user request, relayed by the owner on 2026-10-13: returning to the playlist after playing
from search or an author should not interrupt playback. The owner selected an isolated, reversible
experiment on `feature/playback-queue-experiment` on 2026-10-18. The latest candidate passed 956
host tests and lint. On 2026-10-19 the owner confirmed the intended behaviour and authorized
integration. Normal-version cleanup passed another 956-test full gate (lint 0 errors/72 warnings),
and the feature was merged into develop as `7cab210`. A minified normal-code APK 1.2.0 (1228) is
prepared; the owner later reported startup, not a separate detailed checklist. Subsequent
colleague/owner feedback distinguishes this context from a manual FIFO, raises context-position
visibility and requests swipe removal. [Complete follow-up analysis](QUEUE_CONTEXT_ANALYSIS.md).
On 2026-10-19 the owner authorized a new task branch and delegated unsettled choices to the agent,
with questions retained for evaluation after implementation. The audited analysis is the provisional
contract. The extension is implemented on unmerged `feature/manual-playback-queue`; the first
1011-test/lint-verified APK is intermediate. The requested second iteration is now complete:
1013 host tests/lint and final APK 1.2.0 (1239), pending phone testing and acceptance;
see [the audit](MANUAL_QUEUE_SECOND_ITERATION.md). On 2026-10-20 owner/app-user testing selected
the [unified-list third iteration](QUEUE_UNIFIED_LIST.md): one-shot requests, context-only Previous,
session-only source removal, marked duplicates and shared enqueue gestures. The prior two-tab APK
is historical, not the current test candidate. Third-iteration source `613b154` passed 1028 host
tests/full gates and lint; minified APK 1.2.0 (1245) is ready, with phone acceptance pending.
The later owner-selected waiting-block reorder/long-press Info follow-up passed 1037 host tests/
full gates and lint; [APK 1.2.0 (1248)](QUEUE_MANUAL_REORDER.md#final-verification-and-apk) records
that handoff. Subsequent user feedback selected animated departures, explicit Info haptics and
on-demand Help. [Presentation source 6043902](QUEUE_PRESENTATION_POLISH.md) passed 1043 host
tests/full gates and lint; **APK 1.2.0 (1250)** records that handoff. Further user feedback selected
[scroll-first swipes](QUEUE_SWIPE_INTENT.md): source **f6a5ee4**, 1056 tests/full gates/lint passed,
**APK 1.2.0 (1252)** records that unmerged handoff. Earlier handoffs remain historical.
The owner subsequently approved [Clear queue](QUEUE_CLEAR.md) as a manual-only starting point;
source **1aec1aa** passed 1080 tests/full gates and lint, with release **APK 1.2.0 (1255)** ready
on the same unmerged branch. [Historical Clear handoff](QUEUE_CLEAR.md#final-verification-and-apk).
The next owner report selected C113–C115: standalone Clear alignment, full-width manual highlight
and saved-playlist drag ownership/layering/viewport corrections. Source **aca3cd6** passed
**1090 tests / 141 suites**, full gates and lint; **APK 1.2.0 (1258)** records that historical
handoff. C116 then corrects auto-follow flashing; the [complete branch audit](QUEUE_BRANCH_REVIEW.md)
also corrects C117's omitted-history traversal bound and Help wording. Accepted artifact source
**1a1503f**, **APK 1.2.0 (1261)**, passed **1096 tests / 142 suites**, all forced gates/lint.
[Artifact handoff](QUEUE_BRANCH_REVIEW.md#final-verification-and-apk); overall phone acceptance
and merge are recorded above, while detailed device outcomes remain unreported.
AMP remains deferred.

In the accepted baseline, one context owns transport; navigation and playlist selection only change what is shown.
Playing a row changes the queue source. Its dedicated full-height sheet is read-only apart from
playback selection and information. Random preserves its remembered record; only a dice double
tap resets the list, with help/animation and an equivalent accessibility action. First entry starts
Random as before. No automatic return/resume control transfers audio when a source view is reopened.

[Consolidated contract and implementation plan](QUEUE_EXPERIMENT.md); [Q13](OPEN_QUESTIONS.md#q13--playback-queue-and-navigation).
The accepted baseline supersedes A61's session-ending Playlist action. Its acceptance and merge
do not establish store publication or approval of all proposed manual-queue rules. Swipe removal
of pending manual entries is a renewed B25 request, not part of the merged baseline.

**Related renewed user request:** stereo/headphone mixing is tracked in existing
[B6](#b6-fold-hard-panned-channels-together)
below, without creating a duplicate wishlist item.

## B44. Android Auto support — noted 2026-10-06; not scheduled

Requested by a tester and relayed by the owner on 2026-10-06: add Android Auto support.
The car-facing browsing and playback scope, requirements and implementation remain to be
discussed. This entry records the request; it does not approve implementation.

## B43. A track's listened status — accepted and merged, 2026-10-11

Raised by the owner on 2026-10-05: consider a persistent indication that a track has been
listened to, so it is easier to distinguish explored music from tracks still to try.

On 2026-10-07 the owner identified this as user feedback being addressed and refined the scope:
five seconds of playback, a discreet indication outside the playlist, initial seeding from
existing History, and clearing the status together with History. Random must not exclude heard
tracks. Current History records decoder opening, not five seconds, so future qualification needs
an explicit rule without losing the existing History behaviour. (Since B76, 2026-12-18, leaving them out is an
option in Random's filter, off by default.)

[Task plan](PLAN_PLAYED_BEFORE.md): requirements, current-code evidence, migration/clear semantics,
implementation stages and test criteria. The owner confirmed the remaining rules: hiding is
playlist-view-only, qualification is file-level within one occurrence,
and clearing cancels that occurrence's eligibility. On 2026-10-07 the owner selected implementation as a trial of
the user request, explicitly allowing rejection if it proves unhelpful. Technical correctness
and user-perceived usefulness are separate acceptance criteria. Implementation is host-verified on
`feature/played-before` (schema 22), subsequently combined with B42 (schema 23).
On 2026-10-11 the owner confirmed the combined trial works and approved merging: retain the feature.
This is overall acceptance, not a claim that every checklist case was reported individually.

Follow-up user feedback relayed on 2026-10-11 (C100) revises the original strict threshold:
five active seconds **or natural completion**, so short tracks can qualify. The owner reported
acceptable use so far on 2026-10-08 but explicitly withheld acceptance at that time;
the correction belongs to `feature/played-before`, as requested by the owner on 2026-10-11,
the later combined acceptance covers B43/C100, B42 and C101. All are now on local `develop`.

## B42. Saved places / Save for later — accepted and merged, 2026-10-11

Raised by the owner on 2026-10-05: bookmark an artist's folder and provide a list of saved
artists/folders to return to later, without adding every track to a playlist. This is one idea,
not separate favourites and listen-later features.

On 2026-10-07 the owner identified this as user feedback being addressed and accepted saving an
exact author/game location with **Save for later**, then reopening it from **Saved places** in
Browse. No automatic music download, duplicate bookmarks or global artist merging. B2 already
supports jumping to the current
track's neighbours, but does not provide a saved collection of artist folders; track favourites
and B27's curated Modland list are also separate. No duplicate of this wish was found in the
wishlist, backlog or open questions when this entry was added.

[Task plan](PLAN_SAVED_PLACES.md): user flow, route identity, persistence, unavailable locations,
implementation stages and test criteria. Selected on 2026-10-07 for implementation on
`feature/saved-places`, explicitly based on the unmerged B43 candidate for a combined APK trial.
Schema 23 implements the bookmarks; the two features remain separately reviewable.
Implementation and full host verification are complete. On 2026-10-11 the owner accepted the
combined phone trial and approved merging; B42 is now on local `develop` with B43/C100 and C101.
See [the local PR/handoff](https://github.com/przunk/protracktor/blob/2c35319cfa8b665398a36141248b45544bd68ebe/docs/PR_B42_SAVED_PLACES.md) for evidence and the trial checklist.

## B41. A "Music sources" screen crediting every archive -- **noted 2026-10-01, the owner: "ok"; BUILT and merged 2026-10-02; checked on the phone by the owner**

*Claude and the owner, 2026-10-01, asked whether the right people are credited in the app.* Not
quite: the archives are named where they are used (the catalogue list, "SID song lengths (HVSC, via
DeepSID)", "(songdb)") and a shared tune carries its archive's address, but nothing thanks them in
one place, the Open-source licences screen lists code only, and the web page credits nobody.
DeepSID's author asked for a credit or a link, and the owner promised one.

A **Music sources** screen in Settings beside the licences, in the app and on the page: each source
with its name, one sentence of what it gives, and a link (icon and label) -- Modland, ASMA, The Mod
Archive, UnExoticA / ExoticA, HVSC, DeepSID, songdb (audacious-uade-tools), sc68's and UADE's
replay files -- and a thank-you for the permissions given (HVSC, DeepSID). ZXArt and an HVSC
catalogue join it when they are built.

*Built:* one table, `app/notices/sources.tsv`, read by both -- copied into the APK by the build and
beside the page's engine by `stage-web-legal.mjs`. Settings → **Music sources** above the licences in
the app; a **Music sources** button beside the licences on the page, which shows only its own rows
(no Mod Archive, no DeepSID). Each source has its website behind an icon-and-label button.
`MusicSourcesTest` fails when an archive catalogue the app offers, or the host the song lengths come
from, has no row -- checked by deleting two rows. The page check fails when a link loses its label.
Thanks are written without names: the HVSC crew, DeepSID's author.

## B40. A SAP's measured lengths, remembered for every subsong — **noted 2026-09-28 from review F3; not planned**

`AsapBackend` keeps one measured length, for the subsong last measured (C91 b). Switching back and
forth between two subsongs that state no `TIME` measures each again every time -- a second or so of
one core on a phone, nothing that breaks. A small map by subsong would keep them for as long as the
file is open; the learnt-lengths store (A50) could keep them across plays, as it does for UADE.
Worth it only if someone notices.

## B39. Screenshots made and checked without a phone — **noted 2026-09-26, the owner: "worth adding"; BUILT and merged 2026-09-30; the slim Stop confirmed on the phone**

The owner asked whether I can make screenshots myself and look at them, as Kratkoza does (read with
his leave, 2026-09-26). Kratkoza renders Compose screens in JVM tests through **Robolectric** with
native graphics (`@GraphicsMode(NATIVE)`, a size such as `w360dp-h800dp-xhdpi`), draws the window's
view straight onto a bitmap and writes a PNG -- no emulator. I can read the PNGs, so a layout that
does not fit, a label cut short or a dimming that does not dim is caught before an APK goes out.

What it would take here: **Robolectric and Compose `ui-test` as test-only dependencies** (nothing in
the APK; the owner agreed they are worth adding), a small render helper copied in rather than shared,
and first screens -- the row menu with its dimming, History's pager, both themes, both languages.
Limits: a dropdown menu is a separate window, which drawing the main view misses, so the render has
to draw the popups too; fonts and dynamic colour may differ from a phone; the page is not covered (a
headless browser would be another dependency and another conversation). The phone stays the last
word.

**As built (2026-09-30).** Robolectric 4.16.1 and Compose `ui-test` as test dependencies,
`robolectric.properties` pinned to SDK 35 (already on this machine), and a `render` helper under
`app/src/test/.../screenshot/` that composes at a fixed size and draws the window's view onto a
bitmap. `CaptureProbeTest` proves real pixels come back; `ScreensTest` draws pieces of the app at
360 dp, both themes, into `app/build/screenshots/` (ignored by git). **Run by
`./scripts/screenshots.sh`, not by the suite**: Robolectric's own Android took the suite from about
70 s to about 400 s, and pictures are wanted when a screen changes; the three pictures take about
five minutes. Two things learnt on the first pictures: a Material `Surface` draws through a layer of
its own, which drawing the view onto a bitmap leaves out, so the pictures give the background and
text colour a screen gets without one; and the first real use -- the scan's Stop, which the owner
called narrow and tall -- showed the full pill standing twice the height of the bar beside it, and
the top bar's slim pill fits.

## B38. Pairing on the public page — **noted 2026-09-25, later: the owner accepts no pairing on GitHub Pages for now**

The owner asked why the public copy (https://przunk.github.io/Protracktor/) has no pairing, and
whether a static page can pair at all. **Why not:** pairing is `serve-web.mjs` relaying between the
phone and the page, a running process; GitHub Pages serves files only. And what the phone sends
passes through that process -- today only ever one the user runs.

What exists without a server of ours:
- **(A) A public relay, end-to-end encrypted** -- ntfy.sh, a public MQTT broker: the page listens on a
  random channel, the QR code carries the channel and a key, the phone posts the queue encrypted.
  No new library on either side; a dependency on somebody's service and its limits -- titles and
  addresses fit, files from the phone's storage do not.
- **(B) WebRTC**, phone to page directly: the offer and answer still have to be exchanged (a QR code
  only goes one way), the APK would carry a WebRTC library of more than ten megabytes, and away from
  one network a public STUN server is needed.
- **(C) The phone as a server on the LAN**: refused by browsers -- an `https://` page may not fetch
  from `http://192.168…`.
- **(D) What already works**: *Share with Protracktor* sends a link that carries the queue, and it
  opens on the public page with no server at all.

**Or a server of our own** -- a small VPS (1 vCPU, 512 MB-1 GB, EU, about 5 EUR a month) and a
domain, Caddy with Let's Encrypt in front of `serve-web.mjs`, long polls held 25 s and bodies up to
about 11 MB allowed through. **Consequence to settle first:** phones pairing with the owner's server
put what they send through it, so the privacy policy and Play's Data safety answers would change.

Decided 2026-09-25: later; the public copy stays without pairing, and nothing changes.

## B37. Google Cast and AirPlay — **noted 2026-09-23, not planned: the owner asked whether it can be done and whether it is worth it**

**AirPlay: no.** A closed Apple protocol with no official SDK for Android; what exists are
unofficial reimplementations, with the legal and breakage risk that comes with them.

**Google Cast: possible, and expensive.** A Cast device plays what it can fetch and decode itself --
MP3, AAC, Opus, a stream -- and none of this app's formats. So the phone would decode as it does now,
**encode the audio live** into a stream, and **serve it on the local network** for the Cast device
to read, while Cast's own controls stay in step with pause, seek and next. Measured in parts: a
small HTTP server on the phone, a live encoder, background work that survives the screen going off,
and the Cast SDK (`play-services-cast-framework`) -- a closed Google library, a large new
dependency, and an awkward one beside GPL-3.0. Latency of a second or more on every action.

**What already does most of it:** the web player on a computer or a TV browser, paired or sent a
link with *Share with Protracktor*, plays on whatever that device is connected to; Bluetooth
works as it is.

**If it is ever wanted:** Cast only, after the launch, as its own plan -- the local stream first,
proven with a plain URL in a browser, then the SDK.

## B36. Protracktor's own length database, measured by its own engines — **planned, tried on 60 files 2026-12-28, not being built for now**

**2026-12-28:** a trial found a length for 460 of 494 NES tunes, 127 of them by a proven loop. The plan, with what is to be
decided first, is `docs/PLAN_LENGTHS.md`. I decided the same day not to build it for now.

Raised by the owner on 2026-09-22, after asking whether NSF could have lengths and a seek bar:
*"a project of our own metadata. We already have the engines; we only need to measure every tune
and store the results. It could run in the background for 72 hours from a script if it takes that
long."*

**Why it is needed.** NSF has nowhere to store a length, songdb does not cover it (checked on two
Modland files), and HVSC is the C64's only. What exists elsewhere is scattered: NSFe collections as
RAR files on MediaFire, MEGA and Dropbox, with no terms stated and different files from Modland's;
`nsf.joshw.info`'s 1,634 per-game `.7z` archives with hand-timed NEZplug M3U playlists, no CORS and
no single index (whether its NSFs are byte-identical to Modland's is **not yet checked** -- no 7z
tool here).

**The cost is not the problem.** game-music-emu renders an NSF about 2,500 times faster than it
plays (2026-09-22): Modland's 5,015 NSFs with their tracks are hours, not days.

**The problem is loops.** Game music plays in a loop and never falls silent; played to its end, a
looping NSF stops at game-music-emu's default of 2:30 plus fade -- both files measured did, at
158.1 s. So measuring means **detecting the loop**: for the NES, the sequence of writes to the sound
chip starting to repeat. That needs a hook in game-music-emu (a patch, kept in `native/patches/` as
libopenmpt's is) and is a piece of research, which is why it is its own project. songdb did the same
for the Amiga -- its end codes `l` and `p` are detected loops.

**The shape, when it is taken up:**
1. loop detection in game-music-emu for NSF (then GBS, HES, KSS, which share the approach);
2. a host script that walks a catalogue index, fetches each file, measures every track, and writes
   a table keyed like songdb's (the first 48 bits of the MD5), resumable, safe to run for days;
3. the joshw playlists as a check: where the same file exists, the measured and the hand-timed
   lengths should agree;
4. the table committed and downloaded by both players with the song metadata, under the same tick;
5. its licence and provenance written down: our own measurements of files, not anybody's list.

**Beyond NSF, and in what order — agreed 2026-09-22.** The owner asked whether the database should
cover every format that lacks a length, not only NSF. Where lengths come from today: libopenmpt
computes them for tracker modules; songdb covers much of UADE's Amiga formats; HVSC keeps its own
song lengths for SID (whether the app already reads them is **not checked**); SNDH, SAP and VGM carry
a length in some files and not in others (**not checked** how many). The real gap is the looping
console formats -- NSF, GBS, HES, KSS, AY. After the launch, in two steps, with a decision between
them:

1. **Inventory -- DONE 2026-09-23, `docs/inventory/LENGTHS.md`:** about 8,900 of 342,000 measured
   files have no length before playing, 7,900 of them game-music-emu's (NSF and SPC ~3,400 each,
   GBS ~650, HES and KSS ~400); ZXTune, sc68, libopenmpt and HivelyTracker none. The plan as written:
   A script walks Modland's index and counts, per format, the tunes with no length
   from any source. It says whether this is a database of 5,000 NSFs or of 50,000 files in many
   formats. Less than a day; nothing in the app changes.
2. **An NSF pilot.** Loop detection on about 50 games, compared with joshw's hand-timed playlists.
   A wrongly detected loop gives a wrong length, which is worse than an honest `~`, so the whole
   run (steps 1–5 above) and other formats follow only if the pilot's lengths agree.

Expected size: some 100,000 rows (tune and subsong), about 1 MB. A file not in the table (another
dump of the same tune) falls back to today's behaviour.

Until then, variant (a) of 2026-09-22 (merged the same day, confirmed on the phone) covers the everyday case: a tune that falls silent gets its measured
length when it plays, and a looping one a seek bar up to the fallback length, shown as `~3:00`.

## B35. Old files' text as Central European, as a setting — **not planned, 2026-09-21**

Raised by the owner on 2026-09-21: `Fasttracker 2/Jakim/studium falszu.xm` shows "Studium Fa³szu".
The title holds `0xB3`, which is `ł` in Windows-1250 and ISO-8859-2 (Polish Windows) and `³` in
Windows-1252, the encoding libopenmpt reads a FastTracker 2 XM in. The file does not say which, and
the same byte is a different letter in a Polish title and a German one, so no rule can tell them
apart without guessing the language — and switching everyone to Central European would turn `ö`,
`ä` and `å` in western titles into other letters.

The option, if it is ever wanted: a setting, *Old file text: Western / Central European*, default
Western, applied where the engine and the libopenmpt patch choose ISO-8859-1 / Windows-1252 today
(`docs/STATUS.md` C79). **The owner's decision, 2026-09-21: not to be built; kept as an option.**

## B32. A row being fetched breathes — DONE 2026-09-14

Marking says "this one"; what a download has to add is "still working", and a network fetch is
seconds. Both runtimes now breathe the row at about a second a cycle — the page in CSS, the phone
with an animation on the row that is only allocated while one is being fetched, the same guard the
drag layer has.

**Browse's rows breathe too**, since 2026-09-14: the id of the tune being fetched follows the id of
the tune playing, which that list already took. It changes when a fetch starts and stops, not five
times a second, so the recomposition the screen is careful about is not disturbed.

## B34. Hiding the file extension in a name, as a setting — **shelved, 2026-09-18**

**Do not build it, and do not bring it up.** Not in a round's plan, not as a suggestion beside a
related change, not as "while we are in this file anyway". If it is ever wanted the owner will say
so; until then this entry exists to answer the question, not to keep asking it.

The reasoning below is kept because it is the useful part — it says what any future version would
have to survive, and two of the alternatives are worth doing on their own terms if the subject ever
comes back.

**Where the extension even comes from.** A row shows the tune's own title when the app knows one —
which it does for a local file after a scan, and for a catalogue row only once the file has been
opened. Until then the title *is* the filename, so `elysium.mod` is not decoration around a name, it
is the whole of what is known. Hiding part of it hides part of the only fact in hand.

**Three things the switch would have to survive:**

1. **A name without its extension is often not unique.** Modland holds the same tune in several
   formats under one author — `elysium.mod` beside `elysium.ahx`. Hide the suffix and the folder
   shows two identical rows, and the one thing that told them apart is the thing that was hidden.
2. **Half this archive marks the format at the front, not the back.** `mod.elysium`, `hip.something`
   — thirteen prefixes in `SupportedFormats`, and an Amiga listing is full of them. "Hide the
   extension" really means "hide the format marker wherever it is", and a setting that tidies
   suffixes while leaving prefixes is a setting that looks broken on the Amiga half.
3. **Search matches what is stored, not what is drawn.** Type `mod` with the setting on and rows
   come back with nothing visible to explain the match.

**What would be better than a setting**, in increasing order of effort:

- **Hide it where it is redundant and cannot collide**: inside one catalogue folder every row shares
  a format, the header already says which, and if no two names collide once stripped, the suffix
  earns nothing. That is a rule, not a preference, and it needs no screen in Settings.
- **Show the tune's real name instead.** The songdb metadata already downloaded for A34 answers
  "what is this called" by hash — for a file that has been fetched. Every row whose title is really
  a filename is a row waiting for that answer, and the extension question disappears with it.

**If it is wanted as a switch anyway**, it must strip prefixes as well as suffixes, must leave a
name alone when stripping would make it a duplicate of a sibling, and must not change what search
matches. Those three are the whole of the work; the checkbox is the easy part.

## B33. Modland's `/incoming/` is not in `allmods.zip`, and neither app can see it

**Not a search defect — a data one.** `allmods.zip` is the whole of what both apps know about
Modland, and it describes exactly one tree. Checked, rather than assumed:

- 516,107 lines, each `size ⇥ Format/Author/path`;
- **339 top-level names, every one of them a format** (AHX, Ace Tracker, Ad Lib…). None is
  `incoming`, none is `pub`;
- every path is relative to `https://modland.com/pub/modules/`;
- "incoming" appears 12 times in the index and "warehouse" 29 — all of them **tune titles**
  (`Fasttracker 2/Cons/warehouse.xm`), never path segments.

`/incoming/` is Modland's staging area: uploaded, not yet filed into the collection. The file is
real and reachable — 146,324 bytes, HTTP 200, `Access-Control-Allow-Origin: *`, so a browser may
read it directly — it is simply not in anything we download.

**What indexing it would take — measured, and the measurement is the argument.** There is no index
file for this tree, so it means walking Apache directory listings: `<a href>` per level, recursing
on the ones ending in `/`. A crawl capped at 600 directory requests was run once, breadth-first:

- **600 requests, 389.7 s** — about 0.65 s each, and it **hit its cap rather than the end**;
- it had found **23,880 files** and still had **4,997 directories queued**, having reached only
  depth 3 and 4. So it saw something like a tenth of the tree, and every number here is a floor;
- five areas, by files seen: `delivery bay` 11,825, `warehouse` 7,315, `laboratory` 3,306,
  `vault` 1,002, `workshop` 431;
- by extension: `.spc` 8,907, `.orc` 3,451, `.xm` 3,073, `.it` 2,818, **`.zip` 2,793**, `.s3m`
  1,386, `.rar` 113. The archives are a second problem — Modland's own tree has none, so nothing
  in the app unpacks one.

**Finishing that crawl would be roughly an hour of continuous requests against somebody else's
server, as a lower bound, with nothing to say when it needs doing again.** Against `allmods.zip`:
one request, 5.7 MB, 516,107 tracks, versioned. That is the whole comparison, and it is why this
stays a wish:

- the shape is not `Format/Author/file`, so it does not fit the catalogue's three-level browse —
  `warehouse/MOD/games/<Game>/<file>` is closer to how UnExoticA is filed than to Modland;
- a scrape has no version and no size column, so nothing tells us it went stale, and the only way
  to find out is to do the whole hour again;
- it is one request per directory against somebody else's server, which is the sort of thing the
  letter to ExoticA was written to avoid doing thoughtlessly. See `docs/PLAN_WEB_LIBRARY.md` S7.
  The bounded crawl above was run once, to answer the cost question, and should not be repeated
  casually.

**Cheaper first step, and possibly enough**: a way to type or paste an address into the APK. The
web page already has one (and now obeys the playlist rule when using it); the phone has no such
field at all, only the `http(s)` + `*.mod` intent filter in the manifest, which works but requires
starting from a browser. One field would make every unindexed corner of every archive reachable
without indexing any of them.

## B31. Drag a file onto the web player to add it

**The one way of getting a file into a page that everybody already knows.** The page takes music
from a phone link, a pasted address and Browse; a file sitting on the desk of the machine the page
is open on has no way in at all short of that machine being the phone.

What it would be: a drop target over the whole page (`dragover` / `drop`, `DataTransfer.files`),
each dropped file read once into an `ArrayBuffer` and appended to the playlist that is showing —
which means the same rule Browse just grew, that "From the phone" is not a list the page writes
into. A folder dropped from a desktop browser arrives as `webkitGetAsEntry`, so recursing into it
is a second, larger step and should not hold up the first.

Two things to settle before writing it:

- **Where the bytes live.** A dropped file is a local file with no address, so it is the same shape
  as the phone's `data:` entries — kept in the queue as bytes, gone on reload unless the playlist
  stores them. Storing them means playlists in IndexedDB stop being a few kilobytes of URLs.
- **MP3 stays info-only when it arrives by QR** (`docs/STATUS.md` C33), but a file dropped on the
  page by the person sitting at it is not the QR path, and there is no reason it should not play.

Cheap, obvious, and the sort of thing whose absence gets noticed on the first day somebody else
uses the page.

## B30. ASMA ships a STIL, and we do not read it

**266 KB, and it is exactly the thing this app keeps having to go elsewhere for.** 1,973 entries
keyed by the same path our ASMA index already holds — `/Composers/Aki/Robots.sap` — carrying what
the file itself cannot say:

```
/Composers/Aki/Robots.sap
  TITLE: Die Roboter (The Robots) [from The Man Machine (Die Mensch-Maschine)]
 ARTIST: Kraftwerk
```

Three shapes in it. **`TITLE`/`ARTIST` name what a tune is a cover *of*** — the SAP says "Robots" by
Aki, and the truth is that Aki arranged Kraftwerk. **`COMMENT`** is provenance a listener would
actually want: *"1st place at Forever 16 music compo"*. And some entries point at another file as
the same tune in another form, which is the beginnings of a duplicate map.

**Why it is cheap.** It joins on a path, not a hash, so it needs none of `SongDbMetadata`'s
machinery — the same shape as `modland_favourites.tsv`, which was a day's work. And ASMA is already
downloaded whole, so the file arrives with everything else rather than being a new thing to fetch.

**Why it is not obvious.** The fields do not mean what the same words mean everywhere else in this
app: `ARTIST` here is the *original* artist, not the person who made the file. Putting Kraftwerk in
the artist column of a tune by Aki would be wrong in the one place the app states who wrote
something. It probably wants a line of its own — "after Kraftwerk" — which is a UI decision before
it is a parsing one.

Counted 2026-09-10: 883 lines carry one of those field names across 1,973 entries.

## B29. The documents need a list a person can read at a glance

**Every list needs a human-readable state at the top**: what is to do and what is done, without
reading the whole file. A change to `AGENTS.md` as much as to the files, because the rule has to
hold for whoever writes the next entry.

`docs/STATUS.md` is now past a thousand lines and `docs/WISHLIST.md` and `docs/BACKLOG.md` are not
far behind. Everything in them is findable and nothing in them is **scannable**: to learn what is
open you read every heading, and the strikethrough that marks a finished entry only shows once you
are level with it.

**Clarified 2026-09-10: only what is open.** Ten open items in ten lines, not a search through two
thousand. Not a checklist with
`[x]` beside the finished ones — those should not be on the list at all. A done entry keeps its
struck-through heading where it is, because the reasoning in it is the point of keeping it; it simply
stops appearing at the top.

**The numbers say the idea works.** Counted 2026-09-10: **2 open defects, 7 open backlog items, 12
wishes** — twenty-one lines for the whole project, against three files totalling some three thousand.

**One list or three?** The request named the wishlist and the status file, but the same argument makes one list at the top of
`docs/STATUS.md` covering C, A and B better than three: the state of the project on one screen rather
than on three. Worth deciding before it is written.

Two things to decide, and neither is hard:

- **It has to be maintained by whoever adds an entry**, or it becomes the stalest thing in the repo
  — which is worse than not having it. That is an `AGENTS.md` rule, and `AGENTS.md` already carries
  rules of exactly this kind about how these files are written.
- **Generated or written?** A script that rebuilds the list from the headings cannot fall out of step
  and needs somewhere to run; a hand-written list is one more line per entry and no machinery. The
  headings already carry everything needed — the number, the title, and `~~struck through~~` for
  done — so generating is a dozen lines of Python and the honest answer is probably to generate it
  and check the result in.

**Not just a table of contents.** The point is the state, not the navigation: what is open, what is
done, and how many of each.

## B28. The Mod Archive gives us no artist

*Found 2026-09-08 while working out why "more from this author" did nothing for one of its tracks
(`docs/STATUS.md` C19). Not part of the request — a consequence somebody has to decide about.*

**Every tune from The Mod Archive has an empty author, everywhere in the app.** The parser sets
`author = ""` and it is not being lazy: a search result row carries a title, a format icon and a
module id, and the artist is simply not in the HTML it returns. So the playlist row, the information
panel and the Now Playing screen all show nothing for those tracks, and no amount of care elsewhere
changes that.

**The name is on the module's own page**, at `index.php?request=view_by_moduleid&query=<id>` — which
means a second request and a second HTML parse **per track**, against a page nobody publishes a
contract for. That is the whole cost, and it is worth stating plainly before anyone starts:

- **Not during search.** Twenty results would be twenty page fetches before the list could be drawn,
  on somebody's mobile connection. The list has to appear first.
- **On demand, then.** Either when a track is opened — the information panel is where an absent
  author is most visible — or when it is played, filling the field a moment late.
- **Cached, once fetched**, in the same table as the songdb metadata or beside it. The answer does
  not change, and asking twice for one module is asking their site to do our bookkeeping.

**The alternative is to leave it blank and say why.** "The Mod Archive does not publish the artist
in its search results" is a true sentence and costs nothing to show, and there is an argument that a
player has no business scraping a page per track to fill a field. Worth deciding before building,
because the scraping version is the kind of thing that works for a year and then breaks silently on
a redesign.

**A third option exists and is better if it holds:** the songdb metadata table is keyed by MD5 and
covers around 400 archives. If it names artists for modules The Mod Archive serves, the answer is
already on the device after one download the app already offers — no scraping, no second request.
That should be measured before either of the above is built.

---

## B27. ~~Random, but only tunes considered good~~ — DONE 2026-09-08

**The app has no opinion, and inventing one would be worse than having none.** It records no plays
that mean anything yet, no ratings, no skips-as-signal; a "good" score derived from what happens to
be indexed would be a number with nothing behind it, and it would look authoritative on screen. The
honest reading of the wish is *somebody else's judgement, published* — and Modland keeps a
favourites list, republished by `audacious-uade-tools` as one 142 KB tab-separated file, the same
repository and licence as the metadata table B20 already brought in.

### The numbers, measured rather than estimated

**991 favourites. 891 still at the path Modland publishes today. 835 that an index built by this
build keeps.**

The first figure written here on the morning of the 8th was "991 of which this build plays 924",
and it was an estimate from format names. Checking it properly against `allmods.txt` moved it twice:
a hundred of the paths have been renamed or removed since the list was compiled, and the extension
filter drops another fifty-six — `.aon`, `.dw`, `.dm2`, `.hip`, `.cus`, formats no backend here
claims. The difference is not large and it is the whole difference between a number and a guess.

### It is a join, not a table of tunes

The list is paths, and `catalogue_tracks.path` holds the identical string, so `modland_favourites`
is one column and the query is one `IN`. That is also what makes it self-correcting: **the join
silently drops the hundred that moved**, so the dice never hands out a download that 404s, and the
count the app shows is the playable one rather than the published one. Showing 991 beside a dice
that draws from 835 is the kind of small lie that costs somebody an evening.

**Keyed by path, unlike its two neighbours.** `song_lengths` and `track_metadata` answer questions
about a file the user already holds, so they key on its digest. This one answers "what should I
play", which is a question about the catalogue — and keying it by hash would mean downloading a
tune to find out whether it was worth downloading.

### One scope, not two filters

`Favourites` sits beside `Everything` rather than among the platform chips, because it is not a
platform: it cuts across all of them. It is deliberately not combinable with one either — the list
is Amiga tracker music almost entirely (562 ProTracker, 198 Fasttracker 2, 46 AHX of the 835), so
`Favourites ∩ C64` would be a chip that returns nothing.

### Found on the first run: the chip was dead

**The same mistake as the platform chips, two commits later.** `favouriteCount` was set by
`refreshCatalogues`, which the Browse *root* does not call — and the scope sheet opens from the
root. Anyone who had not visited the catalogue list in that session saw a chip that read "not
downloaded" whatever was on the device. The root now recounts it, unguarded: it is one `COUNT` over
a thousand rows rather than the grouped scan of half a million the platform counts need, and zero is
a real answer here, so a guard on emptiness could never tell "no favourites" from "not asked yet".

**And a disabled chip has to say why** — asked for once already, about the search
filter. Here it can do better than explain, because what it needs is a 142 KB download the sheet can
start: the line under the chips offers it, turns to "Downloading…", and disappears when the chip
comes alive. Zero has two causes, so there are two sentences — list not downloaded, or downloaded
and Modland not indexed, which is why `favouritesListed` is tracked beside the playable count.
Offering "Download" to somebody who has already downloaded it would send them round a loop.

### What the download says

The message after fetching reports the **playable** count, and says something different when it is
zero: "$n favourites downloaded. Index Modland to play them." A list that arrives and reaches
nothing otherwise reads as a download that worked and a chip that stayed dead.

---

## B21. ~~The player notification is grey, tall and belongs to nothing~~ — DONE 2026-09-06

**Both complaints have the same cause, and it is one we can fix.** Since Android 12 a `MediaStyle`
notification takes its colour from the artwork it is given — `setColorized` on its own does nothing
without one — and reserves the tall media layout whether artwork arrives or not. We give it none:
`PlaybackService` sets a title, an artist, an album and a duration, and no
`METADATA_KEY_ALBUM_ART`. So the platform draws the large player it always draws, in the default
surface grey, around a hole where the cover would be.

**These formats have no cover art and never will**, which is the interesting part rather than the
obstacle. What could fill it:

- **Something generated per track.** A deterministic image from the file's own identity — the format
  name over a colour derived from a hash of the title, say. Every tune gets a stable, distinct
  square, and it costs one bitmap per track change.
- **Something generated per *format*.** Twelve or so images, one per backend or format family, drawn
  once and reused. Cheaper, and arguably truer: what a `.sndh` looks like is a real fact about it,
  where a colour from its title is decoration.
- **The launcher icon.** Cheapest and worst — every tune identical, which tells the user nothing and
  makes the notification look like a mistake.

**The height is the platform's and cannot be argued with**, but a filled artwork slot is what that
layout is for, so filling it is the closest thing to a fix.

**Worth measuring before choosing:** whether `setColorized(true)` plus artwork actually recolours on
the Android version in use, and how a generated bitmap looks at the two sizes the shade and the
lock screen use. Both are questions a device answers in ten minutes and a document cannot.

**Related:** `docs/STATUS.md` C12, where the same notification lost its skip buttons because Android
13 takes them from `PlaybackState` rather than from the actions we add — this part of the platform
rewards checking over assuming.

### Built 2026-09-06 — the format over a colour taken from the file

**A hybrid of the first two options rather than either.** The glyph is the format — `AHX`, `SNDH`,
`SID` — because that is a fact about the file; the colour is per-tune, because it is what makes a
track change visible and what stops the bar being grey. Split that way each half answers one of the
two complaints, and neither option alone did.

`TrackArtwork` holds the arithmetic and is Android-free; `TrackArtworkBitmaps` draws the 512-pixel
square and caches one, which matters because the media session republishes five times a second.

**Two things the tests found that no amount of looking would have.**

*The colour was illegible on a sixth of the wheel.* At one fixed HSL lightness a yellow and a blue
have wildly different perceived brightness — 2.6:1 and 12:1 against the same label. Each hue is now
given the lightness that lands it at a fixed **luminance**, so all 360 read at 5.6:1. The test sweeps
every one rather than sampling, and asserts the range is narrow rather than merely above the bar:
uniformity is what tells a working construction from one that passes today.

*The hash put similar names next to each other.* `part 1`, `part 2`, `part 3` — the normal case in
these archives, and the covers a listener sees one after another. Java's `hashCode` gives them
consecutive hues, 344/345/346; plain FNV-1a fixed the neighbours and left every *second* one two
degrees apart, so the alternation was the hash's pattern rather than the music's. An avalanche step
on the end of FNV scatters them, and the hue distribution was checked over 20,000 names before that
was believed.

**Not proven, and it needs a phone:** whether `setColorized(true)` is honoured on that
Android version. Several manufacturers ignore it. The design does not depend on it — the square is
coloured either way — but the "grey" half of the complaint does.

## B26. ~~The cache belongs in Settings, not in Browse~~ — DONE, and the premise had gone stale

**We do, and that is the finding.** Browse has a **Storage on this phone** screen: it reports the
fetched-music cache against its 512 MB ceiling, each catalogue's index, any downloaded archive, the
sc68 replay routines and the database, and it can throw away everything that can be fetched again.
`CacheBudget` and `Q5` settled the policy behind it — oldest deleted first.

**So this is not a missing feature, it is a misplaced one.** Settings is where it was looked for, and where a
person looks for "how much room is this app taking", and found nothing. Storage is filed under
Browse because that is where downloading happens, which is our reasoning rather than his.

Three ways out, and the third is probably right:

- **Move it.** Settings gains a real second section; Browse loses a screen that arguably never
  belonged in a *browser*.
- **Duplicate the entry point.** Two doors to one screen. Cheap and slightly confusing.
- **A one-line summary in Settings that opens the existing screen.** "Storage — 210 MB" leading to
  what already exists. Settings answers the question, Browse keeps the tool, and nothing is built
  twice.

### Checked 2026-09-08 before starting: it had already moved

`StorageSection` is called from `SettingsScreen` and from nowhere else. The screen this entry says
lives in Browse lives in Settings, which is where it was looked for and where it belongs;
the entry describes a state that no longer existed when it was written down.

**What was actually missing was smaller and worse.** The two newest downloads — the songdb metadata
(15 MB, 380,282 rows) and Modland's favourites — had no row: no size, no delete, nothing on the one
screen that answers "what is this app keeping". And the song-lengths delete quietly cleared the
metadata table as well, while reporting only "Song lengths deleted": the metadata had been hung on
the nearest existing hook rather than given its own. Three separate clears now, each naming what it
removed, and deleting the favourites puts Random back to `Everything` — a scope pointing at a list
that has just gone would draw nothing, and the chip that set it is disabled the moment it goes.

## B25. A swipe on a track row — accepted and merged, 2026-10-21

Right enqueue on track lists and left session-removal/Undo in the unified list are accepted
and merged as **3bc5a98**, together with pending-only grips and long-press Info. No source
reordering, storage deletion or new folder/header gesture is selected. Earlier proposals below
retain historical context; [integration](QUEUE_BRANCH_REVIEW.md#acceptance-and-integration--2026-10-21).

**Updated owner/app-user request, 2026-10-20:** right swipe adds a manual copy from every track
list; the unified context/queue also supports left swipe removal of either occurrence origin,
without editing source storage. Red/green reveals include icon/text, Undo restores rows without
rewinding audio, and accessibility equivalents remain. Source-row reordering is excluded.
The owner additionally selected drag reordering only within waiting manual rows and Info on
long-press; [follow-up](QUEUE_MANUAL_REORDER.md).
[Third-iteration contract and evidence](QUEUE_UNIFIED_LIST.md); new phone acceptance is pending.

**Historical request, 2026-10-19:** swipe to remove a pending occurrence from the experimental
manual queue. This does not select a gesture for ordinary playlist, context, Browse or Search
rows. The owner subsequently authorized implementation with agent-selected details: pending-only
end-to-start swipe, Material threshold, short snackbar Undo and a labelled Remove equivalent.
These are provisional choices for later evaluation, not broader source-list gestures. Reordering
remains excluded. Pending-only swipe and visible Undo restoration are implemented on the unmerged
manual-queue branch, with second-iteration host evidence; phone usability/acceptance remain pending.
[Final audit/evidence](MANUAL_QUEUE_SECOND_ITERATION.md).
[Queue/context analysis and gesture scope](QUEUE_CONTEXT_ANALYSIS.md).

**Original rationale before B45, retained as history:** the following description predates the
independent playback context. The accepted develop baseline has no manual FIFO (the extension is
implemented separately on an unmerged branch), but the current context
is no longer necessarily the selected playlist.

**Two things make this a conversation rather than a task.**

*There is no queue to add to.* In Protracktor the queue **is** the playlist — `PlayQueue` holds what
the playlist holds, and there is no separate "up next" list. Adding a gesture would mean inventing
that concept first, which is doing it backwards: the gesture would be justifying the feature rather
than the other way round.

*The playlist row has no gesture budget left.* Tap plays, long press selects, drag reorders, and
three dots hold everything else. A fourth is where these systems start misfiring — an accidental
horizontal swipe during a vertical scroll is the common failure, and this row is one somebody uses
in a car.

**Where a swipe would earn its place is Browse and search results**, and for a different reason:
those rows do not reorder, so they carry two gestures rather than four, and "add to playlist" is
genuinely the dominant action there. The same gesture is right in one list and wrong in another
because the lists differ in both respects.

**Deferred on the day it was raised.** Recorded so the reasoning survives the
conversation.

## B22. ~~Random, but within something~~ — DONE 2026-09-08

**Most of this already exists in the query.** `CatalogueStore.randomSample` takes a set of catalogue
ids and appends `ORDER BY RANDOM() LIMIT n`; the rows it draws from carry `catalogue_id`, `format`
and `author` as columns, and `formats()` and `authors()` already group by them. Narrowing the sample
is another `WHERE` clause, not a new index.

**The question is the interface, and it is the same question as B23 below.** "Random within this"
needs somewhere to say what *this* is. Three shapes, and they are not equal:

- **From where you already are.** Random inside the folder, author or format currently open in
  Browse — no new screen, no new vocabulary, and it reads as "more of what I am looking at".
  Cheapest, and it covers the common case.
- **A scope the dice button remembers.** Set it once, and Random keeps meaning that. More powerful
  and it introduces a mode with no obvious place to display itself, which is how a dice button
  stops being a dice button.
- **Ask each time.** Rejected before it is built: Random exists to be pressed without thinking.

**Worth deciding with B23**, because "platform" as a way of narrowing Random and "platform" as a way
of narrowing search want the same list of platforms to exist.

### Built 2026-09-08 — the first of the three shapes, and the idiom was already here

**"From where you already are" won**, as this entry guessed it would, but the deciding argument
arrived later than this was written. By the time it was built the app had two idioms it did not have
when the question was asked: **press does the plain thing, hold does the qualified one** (the
transport gained it that morning), and **the control states its own scope in words** (the search
field's label, which is what made an empty selection safe again).

So: tap the dice to play something, **hold it to choose where from**, and the row says which —
`Random · Amiga`. Nothing new appears at rest, which matters in a screen already
called cluttered once; and the scope cannot become an invisible mode, because the row is where you
would go to press it anyway.

**The picker is the search filter's chips, whole** — same `Platforms` table, same counts, same rule
that a platform with nothing indexed is drawn disabled. One vocabulary for "which machine".

`RandomScope` is a type rather than a nullable platform id, because **the other wish that
day is another case of it**: "random, but only tunes considered good" wants Modland's own
favourites, and that arrives as a second scope rather than a second mechanism. Built the same day —
B27 above, which also corrects the figure this paragraph first carried: 835 playable, not 924.

**Not persisted, deliberately — and then reversed on 2026-09-10.** The rule was that after a restart
the dice meant anything again, because a scope outliving the session is an invisible mode and the
subtitle only defends against that while somebody is looking at it. The Random view took that
argument away: the scope stands on its own screen beside a Filter button, in words, whether or not
anybody is looking for it. So it is stored with the rest of the player state and survives a restart
(`docs/PLAN_RANDOM.md`, `docs/SPEC_RANDOM.md` §1).

### Two things found on the first run

**The chips were all disabled**, because the counts they read are fetched when the *search* screen
opens and this sheet opens from the Browse root. Every platform read as "nothing indexed" and the
whole picker was dead. Fetched on the root too now, but only when they are absent — this is a
grouped scan of every catalogue row and the root is returned to on every step back out of a folder
— and dropped whenever `refreshCatalogues` runs, which is what every path that changes an index
already ends in. Without that last part a chip would stay dead for the rest of a session after the
index that would have lit it.

**Nothing said the hold existed.** The subtitle only mentioned it once a scope was already set,
which is exactly backwards: the state you need telling about is the one you have not discovered.
The default row now says so.

**One thing that would have looked like a bug.** Random reads three picks ahead so a track can be
fetched before it is wanted. Choosing "Amiga" without discarding those would play three C64 tunes
first — a change that looks ignored. `setRandomScope` throws the read-ahead away.

## B23. ~~Search by platform, not by service~~ — DONE 2026-09-06

**This is the better model and it is worth saying why.** A person looking for C64 music does not
care which archive holds it; the service names are our plumbing showing through. The current filter
asks the user to know that ASMA is Atari 8-bit and that Modland has everything — which is knowledge
about *us*, not about music.

**What exists already:** every catalogue row carries a `format` string, and `formats()` groups by
it. What does not exist is the map from format to platform. Modland alone has 339 format
directories; the app's own backends already imply a grouping — sc68 is Atari ST, libsidplayfp is
C64, ASAP is Atari 8-bit, game-music-emu is consoles, libopenmpt is trackers across everything —
but that is a grouping by *decoder*, and decoder is not platform. AHX is Amiga and libopenmpt does
not play it (`docs/PLAN_FORMATS.md` §0b); `.mod` is Amiga by origin and plays everywhere.

**So the work is a table, and the table is the decision.** Which platforms exist as choices, and
which of Modland's 339 directories belongs to each. It can be wrong in two directions — a platform
nobody picks, or a format filed under the wrong one — and the second is worse because it hides
music rather than merely failing to offer it.

**Two things make it cheaper than it sounds.** The set of formats actually present is known from the
index rather than guessed, so the table only has to cover what is really there. And it does not have
to be complete to be useful: the six or seven platforms that cover most of the archive are worth
having even if a long tail stays filed under "other".

**Related:** B22 wants the same list to exist, and `docs/BACKLOG.md` A7 records that every catalogue
except The Mod Archive is blocked on a decoder — so the platform list is also a way of showing what
is *not* playable yet without pretending otherwise.

### Built 2026-09-06 — one scope, said out loud

**The design changed shape in conversation and came out better than either starting point.** The
objection was that the filter was cluttered — up to five chips in two rows — and the
answer was three large tiles: `LOCAL LIBRARY`, `ONLINE CATALOGUES`, `BY PLATFORM`. The design's real
move, though, was the second one: **the search field's own label states the scope** — `Everywhere`,
`Amiga`, `Online: Modland, Aminet`.

That is what made the rest fall out. The earlier sketches kept running into "what does ONLINE *and*
BY PLATFORM mean", because the tiles were two different axes wearing one shape. Once the scope is a
single value displayed in one place, there is no conjunction to resolve, and `SearchScope` is a
sealed type with four cases rather than three booleans and a set.

It also made an empty selection safe again. "No catalogue ticked means all of them" had to be
reversed once, because unticking Modland searched Modland anyway and the filter looked broken. It is
back — tapping `ONLINE CATALOGUES` with nothing ticked searches everything — for the one reason it
was not safe before: **the label says so out loud.**

**The tiles shrink rather than disappear.** At rest they are large and share the width; once a scope
is set they collapse to a row of icons with the active one lit and the chips appear below. An earlier
version replaced the tiles with the chip list and needed a small back arrow to escape; keeping the
icons means switching from platforms to catalogues is one tap, there is nothing to go back from, and
the system back button keeps a single meaning.

**Back.** Inside search there is one level and it is the scope: back widens it to `Everywhere`, and
a second press leaves. It must never destroy the typed query or the results, and `browseBack` used
to clear `tracks` on the way out of any domain — right for a folder you walked out of, wrong for a
search you are coming straight back to. Back always meaning "leave" is only safe because leaving
costs nothing.

### The table, and what measuring it found

`Platforms` maps thirteen machines to Modland's directory names *and* to file extensions, because a
catalogue row carries a `format` column and a local file carries only its name. One table, keyed by
platform, so B22 can use it unchanged.

`./scripts/probe-platforms.py` measures it against the archive: **98.2% of Modland's 515,509 files
land on a platform**, and the largest unmapped directory holds 486. That is the number the design
rested on — 339 directories sounds like a research project until you see that the top twenty are 84%
and 240 of them hold under a hundred files each.

Two things it caught that reading would not have:

- **FMP, PMD and S98 had been filed under Sharp X68000.** They are NEC PC-98 sound drivers — 22,513
  files under the wrong machine. Nothing on screen would have looked wrong, because neither platform
  plays anything yet.
- **`gtk` and `mms` belonged to no platform at all**, having been added to `SupportedFormats` a day
  earlier. A test now asserts that every name the app claims belongs to some platform, because the
  failure is silent: picking a platform would drop files the app can play and say nothing.

`.ftm` is the honest awkward case, and it is recorded rather than smoothed over: 1,779 of Modland's
1,874 are FamiTracker and 95 are Face The Music. The directories are certain and are mapped
separately; the *extension* has to pick one, and it goes with the majority — while libopenmpt is the
one that plays the minority.

### Three corrections from the first device run

**Results outlived their scope.** Switching to `Online` left the local files on screen, looking like
an answer — with the label already saying `Online`, so two things on one screen disagreed about what
you were looking at. A scope change now clears them. That is not a contradiction of "back keeps the
results": what has to survive is *leaving and returning*, not a list that no longer matches the
question.

**The chips are one scrolling row after all.** They were a wrapping grid on the argument that a
horizontal row hides its own contents. The argument lost to a phone: thirteen platforms wrap to four
rows, and with the field and the tiles above them **two results were left visible**. A filter that
costs you the answer is worse than one you have to drag. The fixed order earns its keep here — the
biggest platforms are the ones reachable without dragging.

**An empty query means "everything in scope".** It used to return silently. `%%` matches every row,
the per-source cap and the count beside it were already built for exactly this answer, and "show me
everything on the Amiga" is a scope with nothing typed — which is how anyone would ask it. The Mod
Archive is skipped for it, being a live search against somebody else's server with no index here to
list; and the playlist source, which had never needed a cap because a typed query is its own limit,
got one.

**Greyed for a measured reason.** A platform chip is disabled when the user's indexes hold nothing
for it. That is a real count, not a hard-coded support list: a catalogue index only ever contains
files this build claims, because `Catalogue.parseIndex` is handed a `keep` predicate, so a count of
rows is a count of tunes that will open. A hard-coded flag would have been wrong the day after AHX
landed — and one did land the day before.

## B24. ~~Open a chiptune link with Protracktor~~ — DONE 2026-09-08, the file half

*Raised 2026-09-05: somebody sends a link to `Nukes_Chiptune.sndh`, it is tapped, and this player opens
and plays it.*

**The playing half is nearly free.** `RemoteFiles.fetch` already takes any URL and `playTransient`
already plays something that is in no playlist — that is what Random and a search result do. A URL
arriving from outside is the same shape of thing.

**The recognising half is where the work and the disappointment live**, so both are worth knowing
before this is started.

`MainActivity` declares only `MAIN`/`LAUNCHER` today. Adding an `ACTION_VIEW` filter is the
mechanism, and it splits into two cases that behave nothing alike:

- **A file** — tapped in a file manager, a chat app, a download. Arrives as `content://` with a mime
  type, and the mime type is almost always `application/octet-stream`, so it identifies nothing.
  Matching has to be by extension.
- **A web link** — the case actually described. Arrives as `https://…/Nukes_Chiptune.sndh`.

**Android's `pathPattern` is not a regular expression**, and this is the trap: its `.*` does not
backtrack, so the natural `.*\.sndh` fails on any path containing an earlier dot — which a real
URL usually has. The workarounds are a pattern per dot-count, or `pathAdvancedPattern`, which is
API 31+ and `minSdk` here is 29.

**And the web-link case cannot do what it looks like it should, on any modern Android.** Since Android 12 an
unverified web link opens the browser without offering a chooser at all. Being offered requires
App Links — an `assetlinks.json` served from the domain — and we do not own `modland.com` or
anybody else's archive. What remains is the user going into *Open by default → Add link* for the
app once, per domain. That is a real feature for somebody who wants it and it is not "tap and it
plays".

**So the honest shape of this is probably the file case first**: a tune saved or received opens in
Protracktor from the share sheet and the file manager, which needs no domain, no verification and no
`assetlinks.json`. The web link is the same intent filter with a caveat attached, and the caveat
belongs in whatever text offers it.

**Worth checking on a device before committing to either**, because both claims above are about
platform behaviour that varies with version and manufacturer: whether a `content://` open reaches us
with a usable name, and what a tapped `.sndh` link actually does on a phone today.

### Built 2026-09-08 — and the entry's own advice was taken

**The file case, as this entry recommended.** `ACTION_VIEW` and `ACTION_SEND` for `content://` and
`file://`, matched by mime type — `audio/*` and `application/octet-stream`, because a document URI
usually carries no extension anywhere in it and octet-stream is what a chiptune is nearly always
labelled. That is as good as the platform allows, and it means Protracktor appears for some files it
cannot play. It says so plainly when it opens one, which is the honest half of that trade.

The link case is there too, with three `pathPattern`s per extension for the dot-counting trap this
entry described, and with no illusion attached: on Android 12 and later an unverified web link opens
the browser with no chooser, so what this buys is *Open by default → Add link*, once, per domain.

**The playing half was free, as predicted; the name was not.** `loadBytes` already reads a
`content://` through the resolver, so nothing new was needed to get the bytes. But four backends
choose a loader by the file's *name*, and a document URI often has none — so the app asks the
provider for `OpenableColumns.DISPLAY_NAME` first. Without that a perfectly good `.sndh` arrives as
a nameless blob and is declined by everything.

**What was not free: a transient track had meant one thing.** `randomMode` was literally
`transient != null`, so a file handed to us would have put the app in Random — next rolling the
dice, and a scrim over the playlist reading "Next picks another" when nothing follows at all. There
is an `externalOpen` flag beside the transient now, and next, previous, the read-ahead and the
end-of-track handler each ask it. One file arrived; that is the whole of it.

**Not done, and deliberately:** no `assetlinks.json`, because we own none of these domains, and no
uppercase `pathPattern`s, which would double the largest block in the manifest to catch `.MOD`.

## B20. ~~The year a tune was released~~ — DONE 2026-09-06 for Now Playing and the dock

Raised 2026-09-04: show a tune's release year — in its information, in a list, or in search.

**Half of this is nearly free and the other half is not, and the difference is worth stating before
anyone starts.**

`Sc68Backend::describe()` **already emits a `year` field**, and `NowPlaying`'s `FIELDS` list does
not include it — so for every SNDH and `.sc68` the year is read out of the file, carried across JNI
and then dropped on the floor. Showing it in Now Playing is one entry in that list and one string.

The other backends can supply one too, none of them do yet, and each needs a line:

| backend | where the year is |
| --- | --- |
| sc68 | `info_.year` — **already emitted**, just not shown |
| ASAP | `ASAPInfo_GetYear` / `ASAPInfo_GetDate` |
| libsidplayfp | the tune's "released" line, `infoString(2)` — usually `1987 Rob Hubbard` |
| game-music-emu | `gme_info_t::copyright`, which normally starts with the year |
| libopenmpt | `get_metadata("date")`, present in IT and MPTM and rare elsewhere |

Two of those are not a year but a string that usually contains one, so this ends in a small parser
and a decision about what to show when it says `1987-1989` or nothing at all.

**"In the list or in search" is the expensive half.** A row is drawn from the index, not from an
open file, so a year would have to be *stored* — a column in `library_index` and in
`catalogue_tracks`, a schema migration, and a re-index to fill it. Worth doing if the year is wanted
for sorting or filtering; not worth it to decorate a row.

**Suggested order:** show it in Now Playing first, from whatever the backend already knows. That is
an afternoon, it answers the question for the file you are listening to, and it says how often a
year is actually there before anything is stored.

### Built 2026-09-06 — Now Playing and the dock, nothing stored

**Four of the five backends were already sending something across.** The table above says sc68's
`year` was being dropped on the floor; in fact ASAP's `date`, game-music-emu's `copyright` and
libsidplayfp's `copyright` were all crossing JNI too and being ignored just as quietly. Only
libopenmpt's `date` was genuinely not sent, and that is one line of C++.

`ReleaseYear` is the parser this always needed. It reads `year`, then `date`, then `copyright` — in
that order because sc68 states a year, ASAP states a date, and a copyright line is prose that
happens to contain one. **The four-digit search is bounded to 1970..2099 rather than being `\d{4}`**,
because game-music-emu's copyright carries whatever the ripper typed and `KMCA-1234` must not become
1234.

A range is kept as a range: `1987-1989` is what the file says, and picking its first year would be
us deciding something the composer did not. Two years separated by anything but a dash are two
numbers in a sentence, not a span — `1987 Rob Hubbard, remastered 2019` is 1987.

**In the dock it joins the author line rather than adding one.** `4-Mat · Amiga · 1992`, ellipsised
from the right, so a long author pushes out the decoration instead of the title growing a third row
— the dock's height has been argued about once already. With no author the platform *replaces* the
format, because "MOD · Amiga" says one thing twice. The machine comes from `Platforms`, which the
search filter built the day before and which needs no backend to answer.

### Why most tunes have no year, and it is not our doing

The first observation on using it: plenty of tracks show nothing. That is the format, not the
reading, and it is worth writing down so nobody investigates it twice.

**The formats that can carry a date are the minority.** libopenmpt's `date` is the module's
last-saved stamp, and grepping the vendored loaders for the file-history structure that produces it
gives exactly five: **DMF, GT2, IT, PT36 and S3M**. Plain `.mod` and `.xm` have nowhere in the file
to put one — between them that is about 125,000 of Modland's files, the two biggest directories in
the archive. No parser can find what was never written.

Where a year does exist it is usually reliable: SID's released line, SAP's `DATE`, SNDH's `YEAR`,
and IT/S3M's save date. So the field is worth showing and worth leaving blank.

**Getting a year for a `.mod` means an external database**, keyed by something like the file's hash —
which is the same shape as HVSC's song lengths and would be its own piece of work, not an extension
of this one.

### The other half, 2026-09-07 — a year for the formats that cannot carry one

`mvtiaine/audacious-uade-tools` publishes author, publisher, album and
year for 380,282 hashes. **67,601 of the Modland files this app claims gain a release year** — and
the formats that gain most are exactly the ones with nowhere in the file to record it: 40,161
ProTracker, 11,733 Fasttracker 2, 5,920 Impulsetracker.

It is the shape this item predicted: *"an external database keyed by something like the file's hash
— the same shape as HVSC's song lengths"*. So it is built the same way: `SongDbMetadata` parses,
`TrackMetadataStore` keeps and asks, one download beside the song lengths, and the storage screen
can throw it away.

**The file wins every field it fills.** A lookup on a hash is a good guess about a tune; what the
tune says about itself is not a guess. The database fills gaps and never overwrites, which also
makes a wrong row harmless rather than authoritative.

**Still not in lists or search**, so the genuinely expensive half stands: the hash is known only
after the bytes arrive, and a list is drawn from an index that has none. Using it in Now
Playing is what will say whether that is worth it.

## B19. Server-hosted periodically updated catalogue indexes (Cloudflare / Google Cloud)

Instead of relying solely on archives providing their own monolithic index files or querying third-party
APIs directly from every device, maintain a server worker/job (e.g. on Google Cloud or Cloudflare Workers/R2)
that aggregates, scrapes, or indexes archives (like The Mod Archive, Aminet, etc.) and exposes clean,
pre-compressed index files that the phone downloads once and browses offline.

Benefits:
- Solves archives that lack one-file indexes (e.g. The Mod Archive, Aminet).
- Keeps API keys private on the server backend rather than embedding them in an open-source client.
- Fast, bandwidth-efficient downloads cached globally via Cloudflare.

**Observation (owner, 2026-09-02):** In apps like ZXTune that attempt live online hierarchy browsing
of The Mod Archive without a monolithic index, opening directories takes ages (each level requires
real-time HTTP fetches and remote scraping). Full offline index caching (Variant 3) is therefore
**necessary** rather than optional if directory-based browsing of The Mod Archive is to be usable and
fast. Live search provides immediate utility, but full browsing requires the server index pipeline.

## B13. ~~Tapping the player bar scrolls the list to that track~~ — DONE 2026-09-02

The dock says what is playing; the list does not say where it is. Tapping the identity row — or the
Now Playing it opens — should take you to that row in the playlist.

Cheap: `LazyListState.animateScrollToItem` on the index the queue already knows. It shares its
mechanism with B14 and with `docs/BACKLOG.md` A3.

**Built** as the locate button in Now Playing. Not confirmed on a device.

## B14. ~~A follow-the-playing-track toggle~~ — DONE 2026-09-02, **REPLACED 2026-09-10**

Asked 2026-09-01 and settled 2026-09-02.

**Replaced by `KeepRowInView`, and the button is gone**, withdrawn on 2026-09-10 as no longer
needed. It came out of the Random view: there the playing
row is kept on screen as next and previous move it — one row at a time, and only when the row would
otherwise leave — and that is wanted on every list. Once every list does it unasked, a button to
switch it on has nothing left to do.

**This reverses the principle the entry below was built on**, and that should be said rather than
left for the next reader to notice. The FAB's whole argument was *"nothing ever steals the view"*:
following was opt-in, and the first drag switched it off. The replacement does move the view when
the track changes. What keeps it from being the thing that argument feared is how little it moves:
never while the row is visible, one row when it is not, and **never on arrival** — coming back to the
playlist from Browse leaves you where you were reading, and "Show in playlist" in Now Playing stays
as the deliberate jump.

What follows is the entry as it was, kept because the two problems it names are real and the second
of them is exactly what `KeepRowInView` had to solve again.

The wish: press next on shuffle and the playing track is somewhere off screen.

**The agreed design, and it is better than the chip first proposed.** A floating button, bottom-right
over the list, labelled to say what it does — *follow track on list*. Off by default. Tap it and the
list starts following playback, and the button disappears because it has nothing left to offer.
Scroll the list by hand and following stops and the button comes back.

Why it beats the chip: mine was a one-shot jump, so a user who *wants* to follow along has to keep
asking. This is a mode you opt into, and the gesture that cancels it is exactly the gesture that
means "I want to look somewhere else". Nothing ever steals the view, and nobody has to keep pressing.
It composes with B13 (tap the player bar to jump once) rather than replacing it.

**Two things that will bite, worth knowing before starting:**

- **Telling our scrolling from the user's.** When following is on, *we* scroll the list — and that
  must not be mistaken for the user scrolling and switch following off. `isScrollInProgress` alone
  cannot tell them apart; the distinction is in `LazyListState.interactionSource`, where a real drag
  arrives as a `DragInteraction`.
- **How far to scroll.** `animateScrollToItem` across three hundred rows is a long, silly animation.
  Animate when the target is near, jump when it is far.

**Built**, both bites included: a real drag is told from our own scrolling through `DragInteraction`,
and a far target jumps rather than animating. The button was then asked to be subtler,
which was done the same day. Not confirmed on a device.

## B1. ~~Play a track from the search results~~ — DONE 2026-09-02

Already written up in `docs/BACKLOG.md` A1; repeated here because it has been asked for twice, which is a signal about
priority rather than a duplicate. **Built** — the results become the queue while you are in them, so
next and previous walk what you found and the playlist is untouched.

## B2. ~~Jump to a tune's neighbours~~ — DONE 2026-09-02 for catalogue tracks

Something plays at random, it is good, and the question is "what else did they write". An action — from the row's overflow menu or from the
Now Playing — that opens the browser **at the place the track came from**: the author's folder
in Modland, the folder on disk.

The refinement is the good part: for a **local** file this should not open the browser at all, it
should just show the path. There is nothing to browse to that the user does not already have.

Depends on knowing where a track came from, which `TrackRef.subtitle` already carries for both
sources, though in two different shapes — see the note under A1 about what a result line owes the
reader.

## B3. ~~Show the catalogue path in Information~~ — DONE 2026-09-02

A Modland track's information should read `Modland/Przunk/name.mod`. Today the dialog shows what is in `subtitle`, which for a
catalogue track is `format · author` — right for a row, wrong for an information panel. Same
underlying inconsistency as the wish above.

## B15. ~~History should say when~~ — DONE 2026-09-03

The list says what was played and in what order, and not **when**. "That tune two days ago" is the
question history exists to answer, and a date and time is most of the answer — the ordering alone
only says "before that other one".

Cheap: `played_at` is already stored, to the millisecond. What needs deciding is the *form* —
"yesterday, 21:14" reads better than a date for anything recent and worse for anything old, and
grouping the list under day headings may be better than putting a timestamp on every row.

**Raised again 2026-09-03**, and it is what history is for: asked whether
replaying should reorder the list (`docs/BACKLOG.md` A18) the answer was no, and *"what I care about more
is the date and time in history."*

**Built** with `DateUtils.getRelativeDateTimeString`, so it reads "yesterday, 21:14" while that is
useful and becomes a date when it is not — and is translated by the system into languages this
project does not ship. It shares the source line rather than adding a third. **Day headings remain
the open half**: they may well read better than a stamp on every row, and nothing here forecloses
them.

## B16. ~~The share-file and share-link icons are the same~~ — DONE 2026-09-02

Both used `PlayerIcons.Share`. The link has its own now — two actions that do
different things should not be told apart only by their labels.

## B17. A mis-tap in an online list now costs a download

Once tapping a row plays it, tapping the wrong row in a Modland folder fetches a file. These are
kilobytes so it is not a disaster, and before the change a mis-tap cost nothing at all.

Worth thinking about rather than fixing: the honest options are a short delay before the fetch
starts, cancelling the fetch when another row is tapped within a moment, or simply accepting it.
The middle one is probably right and is nearly free — `openJob` is already cancelled on a new load.

## B18. ~~Add a track to a *different* playlist, from its menu~~ — DONE 2026-09-02

Every row now has a three-dot menu whose **Add to the playlist** means the active one. This is the
other half: put this tune in one of the others without leaving what you are doing to switch
playlists and come back.

**Built** with a destination picker (`AddToPlaylistDialog`) accessible from the three-dot menu in both
the active playlist and Browse, in bulk selection mode, and in Now Playing. Adding to a different
playlist commits to disk immediately without affecting the active playlist's draft, and confirms with
a snackbar message naming the destination playlist (`docs/ARCHITECTURE.md` §17). Users can also create
a new playlist on the fly from the picker.

**Related:** `docs/BACKLOG.md` A4 candidate bulk actions share this picker machinery.

## B19. Should an export carry the music, not just the list?

Today an export is a list of references (`docs/BACKLOG.md` A25). A **zip holding the actual files**
would make a playlist self-contained: it would open on a phone that has never seen those tunes, and
survive the library being reorganised, both of which the reference form cannot do.

**The reason it is a wish and not a task** is that it stops being a file-format question. Exporting a
list of names is describing music; exporting a zip of the files **is distributing it**. Most of this
is demoscene and game music of uncertain ownership — the same uncertainty already recorded for
sc68's replay binaries in `docs/LICENSES.md` — and a button that quietly turns a personal library
into a shareable archive deserves to be a decision rather than a side effect.

Worth weighing when it is:

- **Size.** These formats are kilobytes, so a hundred-track playlist is a few megabytes. That is the
  argument *for*: unlike most music, this can actually travel.
- **Which files.** A catalogue track is a URL that anyone can fetch, so including its bytes adds
  weight for nothing. Local files are the ones that cannot travel otherwise — so a mixed export
  would sensibly carry the local files and reference the rest.
- **Import would need to unpack somewhere**, which means the app owns a copy of music the user
  already had. That is a storage question on top of a licensing one (`docs/BACKLOG.md` A13).

## B4. ~~Play MP3 too~~ — MOVED to `docs/BACKLOG.md` A29 on 2026-09-09

*Raised 2026-09-01 as a wish and promoted to work on 2026-09-09 — it is a requirement, not a wish.
The reasoning below moved with it and is kept here only so the number is not a dead link.*

Likely simple, and there is a neat route: `minimp3` is a
single public-domain header, which is a fourth backend of about fifty lines rather than a whole
library. (Android's own decoder is not the easy answer here — the engine is native from the file
to the speaker, and routing one format through the platform instead would mean two playback paths
to keep in step.)

Worth a thought before doing it: this app is a retro chiptune player, and MP3 is the format its
whole point is *not*. Handy for a rip of something, out of place in a browse tree. Probably belongs
behind "play this file" rather than in the library scan.

## B5. A web player, with favourites and history synced to an account

The same music in a browser, sharing state with the phone through a Google or Cloudflare account. Recorded
as a thought to return to, not a plan.

Worth noting now, because it would change decisions we are making today: the decoders are C and
would need WebAssembly builds (libopenmpt already ships one; sc68 does not), and syncing state to
an account means a server, accounts, and somebody's data in someone else's hands — which is a
different kind of project from an app that reads files off a phone. The parts that would carry
over unchanged are the ones already kept free of Android: `PlayQueue`, and the schema in
`SchemaSql`.

**Expanded 2026-09-08 into `docs/PLAN_WEB.md`**, and two of the sentences above
did not survive it. Left standing rather than edited, because the plan explains what was wrong:

- **sc68 does have a WebAssembly build** — and one based on 3.0.0b, the version we moved to two days
  after this was written.
- **"`PlayQueue` and `SchemaSql`" was far too modest.** `PlaybackController` is nearly three
  thousand lines and imports Android six times; roughly 5,000 lines would carry over, not a few
  hundred. (The first version of this correction said 5,400 and counted imports alone. Portability
  turned out to be a property of the *graph*: that file imports 26 project types, ten of them
  Android-bound, and holds a `Context` it uses 41 times. `PLAN_WEB.md` §3 has the revision.)
- The third sentence — that an account is a different kind of project — was right, and the plan's
  §8 is about the part of it nobody had looked at: **a playlist that mixes a local file with a
  catalogue track cannot arrive intact in a browser**, and the obvious implementation loses rows
  without saying so.

The plan also finds that five of the seven hosts we fetch from already permit a browser to read them
directly, which was expected to be the wall and is not. It remains a wish; nothing is decided.

**And the account may not be needed at all** — `docs/PLAN_HANDOFF.md`, 2026-09-08, written after the
owner said what the wish was actually for: *play it in a browser at work, and be able to send music
to it from the phone, ideally with shallow pairing and no accounts.* What has to cross is a
**pointer, not a sound**: a fifty-track playlist is 1,992 characters compressed into a URL fragment,
against a megabyte of audio, and the browser may fetch the audio itself. So the first useful step has
no server in it at all, and the account this entry is named after turns out to be a thing the phone
already is.

## B6. Fold hard-panned channels together

**Renewed real user feedback recorded 2026-10-13; Android trial accepted and merged at `f4d304c`.**

Strongly separated tracker channels can be uncomfortable on headphones. The original entry
suggested stereo narrowing/mono mixing in the common render callback, beside gain. A phone-speaker
explanation previously suggested here was not established by a supplied device/track example.

Real app-user feedback, relayed by the owner on 2026-10-13: music perceived in one ear should
be mixed so it can be heard in both. This renews the existing B6 request. No example track,
decoder, device, headphones or installed build was supplied, so a decoder/output fault or
the cause of that channel separation has not been established.

The owner also raised a possible headphone-processing mode, mentioning Dolby Headphones as
a direction to explore. This is an optional idea, not an approved named mode or a selected
implementation. Discuss stereo narrowing, mono downmix and headphone crossfeed separately,
including the default, strength control, supported playback paths and actual listening tests.
See [Q14](OPEN_QUESTIONS.md#q14--stereo-mixing-and-headphone-mode).
**Owner selection, 2026-10-13:** test three modes in Android Settings, not a slider. Work is on
`feature/stereo-mix-modes`: Original (default), Narrow (50% width for this trial) and Mono.
The choice is global and remembered, applied live and before new playback through common output
processing, including MP3. Narrow strength and the unchanged default are agent trial assumptions.
Crossfeed/Dolby, web and exported/shared audio processing are outside this trial. The owner can
revise the trial after longer-term use. Positive feedback after the APK handoff was followed by
explicit merge approval on 2026-10-13; the three modes are now on develop.
[Trial plan and evidence](PLAN_STEREO_MIX.md). Installed build/device details and individual
remaining phone-check results were not separately supplied; general acceptance does not replace them.

## B7. Full metadata for any supported file

An info button or a long press, showing everything the backend knows about a track rather than the handful of fields the player
screen has room for. Should work on any file the current version can open, not only on what is
playing.

## B8. ~~A history of what was played~~ — DONE 2026-09-02

Somewhere in settings. Note that `PlayQueue` already keeps a history, but only within a session and only for the active playlist;
a real one is a table of plays with timestamps, which is a small schema change and a screen.
There is no settings screen yet either.

## B9. Optional visualiser on the main screen

R4 makes metadata the default; the visualiser returns as something the user switches on. Worth doing properly (a real scope or
per-channel VU driven by the render callback) rather than the "stiff" one being replaced.

## B10. ~~Online catalogue browsing — the rest of the archives~~ — SAME AS A7, folded 2026-09-02

*Spotted as a duplicate on 2026-09-02, correctly.*

This and `docs/BACKLOG.md` A7 are one item under two names: I raised it here as a wish on 2026-08-31
and it became agreed work as A7 the next day, without anyone striking the wish. **A7 is the live
one**, and it carries what this entry said — that these archives are how people actually get this
music, and streaming straight from them removes the "download and unpack it yourself" step.

Kept rather than deleted so the number is not reused and the duplication stays visible: a wishlist
and a backlog that share a topic will do this again.

## B11. Per-format playback settings

*Claude, 2026-08-31.*

Interpolation and stereo separation for trackers, SID model (6581 vs 8580) and filter curve, Amiga LED filter. This audience cares, and
it is cheap once the backend facade exposes it.

## B12. Gapless / crossfade between subsongs

*Claude, 2026-08-31.*
