# Google Play

First written 2026-09-04, before anything was published; brought up to date 2026-12-30, the day the app went into
production. The account, the upload key and every press in Play Console are mine, not an agent's.

| What | Where |
| --- | --- |
| Data safety answers | [`store/play-console/data-safety.md`](../store/play-console/data-safety.md) |
| App content answers | [`store/play-console/app-content.md`](../store/play-console/app-content.md) |
| Checklist of the release steps | [`store/play-console/release-checklist.md`](../store/play-console/release-checklist.md) |
| Prepared bundles and their hashes | [`store/play-console/releases.md`](../store/play-console/releases.md) |
| Privacy policy, the single copy, in both languages | [`store/privacy-policy.md`](../store/privacy-policy.md) |

## The GPL and the store

**Distributing GPL-3 software through Google Play is fine**, and this is written down once so it is
not re-litigated every time it comes up.

The GPL's obligation is to the people who receive the binary: they must be offered the corresponding
source under the same licence. A public repository at the address in the listing discharges that,
and every recipient can find it. That is the whole of it.

Two things people worry about here, and why neither applies:

- **Play's Developer Distribution Agreement does not conflict.** It asks for the right to
  distribute; it does not claim exclusivity and does not forbid the user's GPL rights. The often-
  cited problem is with the *Apple* App Store's terms, which impose device limits the GPL forbids
  passing on. Play imposes no such limit.
- **Signing does not restrict anything.** The upload key proves who published a build. It does not
  stop anyone building the source themselves and installing it, which is what the GPL requires be
  possible.

**The one real obligation to keep**: whatever version is published must correspond to source that is
actually available. `versionCode` is the commit count (`docs/BUILD.md`), so a published build names
the commit it came from — which is the cheapest possible way to keep that promise honest.

### The replay binaries

Settled 2026-09-04 for sc68 and UADE alike: the APK carries only sc68's own routine, and the device downloads the rest
(`docs/LICENSES.md`).

## What may be published

**Quote what a project publishes; report only what a private reply established, never how it said it.** Quoting a project's own
licence text is ordinary practice. A reply sent to one person is not public, so its words, and what else it
says, stay out of the repository. A contact address is repeated only where the project itself publishes it. `docs/letters/`
is git-ignored and was taken out of the whole history on 2026-09-05, before the repository was public.

**The history is not rewritten, decided again 2026-12-30.** It still holds what was
removed from the files later, such as old screenshots, a game tune and passages that retold private replies too closely.
None of it is a password or a key. A rewrite would change every
commit and tag, and the released versions would no longer name their source, which the GPL asks for; and copies made since
the repository became public would keep it anyway. A thing worth removing is worth removing before it is pushed.

## Where the app stands in Play's search

Measured by the agent with `curl`, without signing in; a place is the app's place among those the results page lists. It
varies with the country, the account and the day.

| Search | 2026-12-14 (US) | 2026-12-26 (US) | 2026-12-26 (Polish, PL) |
| --- | --- | --- | --- |
| protracktor | corrected to "protractor", absent | the same | **1** |
| chiptune player | absent from 30 | **2**, after ZXTune | **2** |
| chiptune | not measured | 21-22 of 30 | 18 of 50 |
| mod player, module player, sid player, tracker music player, amiga music | absent | absent | not measured |
| odtwarzacz chiptune | not measured | not measured | absent |

**2026-12-30, the day production went live**, five measurements within minutes for "chiptune player", one for the rest:
"chiptune player" **11** of 30 in the USA (2 four days before), 10-11 in the UK, **3** of 50 in Poland; "chiptune" 18 of 30 in
the USA, 19 of 50 in Poland; "protracktor" 1 in Poland, absent in the USA; "protracker", "mod player", "sid player", "tracker
music player" and "amiga music" absent in both. Why the place in the USA fell is not known: the descriptions and the
track both changed in between. To be measured again in about two weeks before anything in the texts is changed for it.

**Changed in between:** the name, from "Protracktor" to "Protracktor: Chiptune Player" and "Protracktor: Chiptune i
Retro", new screenshots and descriptions, and three releases. That the name did it is likely, not proven.

**A success, 2026-12-26:** the app can be found on Play by what it is, not only by a link: second for "chiptune player".
Besides Poland I see two people from the USA, one from Italy and one from Brazil in Play Console.

**The descriptions:** on 2026-12-26 the page still showed the old short description, and a full one with neither "chiptune"
nor "retro". The new texts, those in `store/listing/`, were published later that day. There are no public ratings: feedback
from testers is [visible only to the developer](https://support.google.com/googleplay/android-developer/answer/9845334).
