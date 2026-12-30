# GPL source and third-party notices

This is an engineering checklist, not legal advice. The shipped application declares
GPL-3.0-or-later. Publishing an AAB conveys object code and therefore makes the corresponding-source
and notice obligations part of the release. The app is public since 2026-12-30 and the source is at
`https://github.com/przunk/protracktor`, with every release tagged.

## Required before distribution

1. Make `https://github.com/przunk/protracktor` public, or provide another no-charge public source
   location, before recipients can obtain the binary.
2. Tag the exact commit used for the Play release and keep the tag immutable.
3. Publish a source archive for that tag containing the application source, build scripts,
   generated configuration sources and the complete corresponding source for shipped native code.
   A fetch script alone is fragile if an upstream archive disappears; retain the verified source
   inputs for each release.
4. Include a clear source link in the store listing and in an in-app legal/about surface.
5. Generate third-party notices from the exact artifacts used by the release, not from expected
   licence names. Make those notices accessible to recipients.
6. Preserve copyright and licence texts required by libopenmpt, sc68, libsidplayfp, ASAP,
   game-music-emu, Oboe, AndroidX, Compose and the Kotlin runtime as applicable.

GPLv3 section 6 permits network distribution of object code when equivalent access to the
Corresponding Source is offered without further charge. The exact release source, not merely the
latest branch, is what a recipient must be able to retrieve.

## What was open once, and how it was settled

- **sc68 replay binaries:** settled 2026-09-04. The APK ships one, sc68's own; the device fetches the others from sc68's
  SourceForge (`docs/LICENSES.md`).
- **Oboe:** its licence is verified and listed with every other component in `app/notices/components.tsv`, which
  `NoticesCoverTheBuildTest` holds to the build.
- **Notices in the app:** Settings → Licence, Open-source licences and Privacy policy, since 0.7.0.
- **UADE:** shipped since 0.7.0, on the readings I accepted on 2026-09-21 (`docs/LICENSES.md`). Its replay
  routines are not in the APK; the device downloads them when the user asks.

Primary source: [GNU GPL version 3, section 6](https://www.gnu.org/licenses/gpl-3.0.html#section6).
