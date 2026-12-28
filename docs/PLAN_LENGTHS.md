<!--
SPDX-FileCopyrightText: 2026 Przunk
SPDX-License-Identifier: GPL-3.0-or-later
-->

# Our own database of tune lengths

*Written 2026-12-28 after a trial the same night. **A plan only: I decided on 2026-12-28 not to build it for now.**
`docs/WISHLIST.md` B36 is the entry, `docs/inventory/LENGTHS.md` the count of what is missing.*

## What is missing

About 8,900 of the 342,000 Modland files measured in September have no length before they are played, and 7,900 of them are
console music: NSF and SPC some 3,400 each, GBS 640, HES 230, KSS 160. Such a tune shows no length in the lists (B77), its bar
ends at an approximate 2:38, and it is faded there whether or not it has been round once.

## The trial

**The idea.** A console has little memory. If all of it is as it was at an earlier moment, everything after is a repeat: the
tune has looped, and where and how long is known exactly. Nothing has to be judged by ear or by likeness.

A small program around the game-music-emu in this repository looked at the console's memory and memory banks each time the
tune's play routine was called, and noted what was written to the sound chip. Where the memory never came back, because
something in it only counts up, a repeat of the writes alone was looked for.

**60 NSF files drawn at random from Modland's 5,015, 494 tunes, up to 25 minutes of each:**

| What was found | Tunes |
| --- | ---: |
| ends by itself | 318 |
| loops, memory came back and the sound with it | 127 |
| loops by the writes alone, heard three times or more | 12 |
| loops by the writes alone, heard twice | 3 |
| not known | 34 |

- 460 of 494 tunes have a length, 93%. In 40 of the 60 files every tune has one; of the 44 files with one tune, 14 stay unknown.
- 296 of the 318 that end do so within ten seconds: effects and jingles, not music.
- Once through, a looping tune lasts 51 s at the median, and 33 of the 142 last longer than the 2:30 they are cut at today.
- It took 82 seconds on four processes. All 5,015 files would take about two hours, and 104 MB fetched once.

**What the trial taught:** the stack's part of the memory has to be looked at too. Left out at first, it gave false repeats, seen
because the sound did not repeat with them. So a repeat of the memory counts only if the writes repeat as well.

**Not checked:** any figure against a source other than ourselves. The hand-timed playlists of `nsf.joshw.info` would be that
source, but its `robots.txt` asks programs to stay away, so nothing was fetched from it beyond two pages of listings, before
that was read. A few games downloaded there by hand would do. The 34 unknown tunes were not looked into.

The program, the list of files and the figures are in `dist/evidence/b36/`, which git does not keep.

## To be decided before building

| | Question | Recommended |
| --- | --- | --- |
| D1 | How long is a tune that loops? | **Once through**: what comes before the loop, and the loop once. That is what libopenmpt gives for a module, so all lists would mean the same |
| D2 | A loop of a few seconds? | Go round until a minute has passed, or it ends as soon as it starts. The table keeps the start and the loop apart, so this rule can change without measuring again |
| D3 | What finds a tune in the table? | The first twelve characters of the file's MD5, as songdb's tables do. **And the path as well**, for the length to stand in Browse before the file is fetched |
| D4 | Loops heard only twice, or not proven? | Heard three times or more: accepted. Twice: left unknown. A wrong length is worse than none |
| D5 | Which formats? | NSF first, then GBS, HES and KSS, played by the same library. SPC last: 36,869 files and 2.4 GB for the one in eleven that says no length |
| D6 | Where does it live, under what licence? | In this repository, downloaded with the song metadata under the same tick. The figures are our own; the licence is mine to choose |

## Steps, when it is taken up

1. **Check against others.** About ten games from the hand-timed playlists, downloaded by hand, and the 34 unknown tunes looked
   at one by one. *Goes on only if the lengths agree to within a second, or each difference is explained.*
2. **The program in the repository,** with tests on tunes made for them: one that ends, one that loops with and without a start,
   one with a counter that never comes back. It measures with the library the app plays with.
3. **The run over Modland's NSF:** one file at a time with a pause between, able to stop and go on, answers kept by file so that
   a second run asks for nothing again.
4. **The table,** 300 KB for NSF by the trial's figures, some 130 KB compressed, without paths. Its date, the library's version
   and the count of unknown tunes are written in it.
5. **The app and the page:** one more source in `LengthSource`, after the file's own word and before the approximate end. The
   lists, the playlist's total, the bar and the fade follow from it. A tune without a figure stays as it is today.
6. **GBS, HES and KSS** the same way, each with a trial of its own first: another console, another memory. Then SPC, if still wanted.

Each step ends with something that can be looked at, and stopping after any of them leaves nothing half done in the app.

## Not the same work as sorting by year (B88)

It seemed that one walk over the archive could give both. It need not: for years nothing has to be fetched. songdb's lists of
Modland's and AMP's files carry each file's MD5 beside its path (`songdb/sources/site/modland.tsv` and `amp.tsv`; the first
rows of Modland's looked at on 2026-12-28), and its metadata gives the year by that MD5. So a table from path to year can be
made from what is already published. Fetching Modland whole would be 99 GB.
