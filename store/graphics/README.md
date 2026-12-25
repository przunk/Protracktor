# Store graphics

Screenshots show the final application as it runs on my phone. The icon and the feature graphic are
generated from the launcher's own geometry and are not drawn by hand.

## What goes where in Play Console

| File here | Play Console field |
| --- | --- |
| `play-store-icon-512.png` | **Grow users → Store presence → Main store listing → App icon** |
| `feature-graphic-1024x500.png` | the same page, **Feature graphic** |
| `en-US/*.png`, `pl-PL/*.png` | the same page, **Phone screenshots**, in each language its own |
| `store/listing/<locale>/*.txt` | title, short and full description, on the same page per language |

## The icon and the feature graphic are generated

```sh
java -Djava.awt.headless=true scripts/GenerateLauncherIcons.java .
```

One run writes the adaptive vectors, the ten raster fallbacks, `artwork/`, and both store files
here. **The mark is defined once**, in that generator, so the icon on the phone and the icon in the
store cannot drift apart — which is what happens the moment somebody exports a second version by
hand.

**The store icon is the launcher icon, on the same near-black `#05070C`.** Cyan `#00E7E8` on white
is a contrast ratio of **1.54:1** and the mark disappears into the card; on the app's own background
it is **13.05:1**. Play rounds the corners and casts the shadow itself, so the file carries neither,
and it is written without an alpha channel because Play refuses transparency here.

**The feature graphic carries no text, deliberately.** Play crops it differently on every surface it
appears on and overlays a play button on some of them, a word would have to exist in both listing
languages, and a brand should not depend on whichever font a build machine happens to have. What is
on it is the mark and the tracker pattern the letter is built from, fading east.

## Required assets

**A phone screenshot is not a store screenshot, and the gap is invisible until Play says no.** The
owner's device captures **864×1920**: 2.22:1 and 864 on the short side. Google's page allows up to 2.3:1 (read on
2026-12-23; this file said 2:1 until then), but the recommendation surfaces want 9:16 and at least 1080×1920, and
nothing on the device says so.

A capture under a caption (below) meets both. For one without a caption,
`node scripts/fit-store-screenshots.mjs <files>` writes a `-store.png` beside each: padded to 1080 wide, never scaled, with
the bars filled from the image's own top-left pixel.

- **Feature graphic:** exactly 1024×500 px, JPEG or 24-bit PNG without alpha.
- **Screenshots:** at least two to publish; JPEG or 24-bit PNG without alpha, dimensions from 320 to
  3840 px, with the long side no more than 2.3 times the short side (read on 2026-12-23).
- **Recommended phone set:** at least four portrait screenshots at 1080×1920 px or greater for
  eligibility in screenshot-led recommendation surfaces.

Source:
[Google Play preview-asset requirements](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en).

## Current set — captured and uploaded 2026-12-25

I captured these on the phone with build 1818: the app in English and dark, playing `chiptune-mix.m3u8`, sixteen tunes in
ten formats, all on Modland, from the demo scene rather than from commercial games. The same eight pictures serve both
listings; the caption above each is in the listing's own language. They are in Play in both languages.

| # | file, in `en-US/` and `pl-PL/` | screen |
|---|---|---|
| 1 | `1-playlist.png` | a playlist of tunes from several machines, with their lengths, and the full dock |
| 2 | `2-archives.png` | Browse → Online catalogues |
| 3 | `3-now-playing.png` | Now Playing for a file that holds several tunes |
| 4 | `4-random.png` | Random with a full list |
| 5 | `5-search.png` | Search |
| 6 | `6-floating.png` | floating controls over the phone's home screen, without the row of other companies' icons |
| 7 | `7-queue.png` | the Queue with two tunes added by hand |
| 8 | `8-alarms.png` | Alarms |

`./scripts/frame-store-screenshots.sh <folder with the captures>` makes them, 1080×1920 without alpha; the captions are in
that script. By [Google's page](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en) (read on
2026-12-23) a caption takes at most a fifth of the picture, claims no rank or price and does not ask anybody to install;
the text over a picture is translated, the app's own need not be.

**For the next set:** no notification banners, network-provider names or personal folder names, and the status bar cut off
or clean. The sets before this one (2026-09-24 and 2026-11-15) are in git history.

## Feature-graphic brief

Use the launcher's cyan tracker bars on the dark indigo field as the visual anchor, with generous
safe space because Play may crop or overlay the image. Communicate “retro music player”, not a
specific manufacturer's machine. Do not use platform logos, archive logos, screenshots too small
to read, ranking claims or a duplicate enlarged launcher icon.
