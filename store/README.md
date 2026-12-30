# Google Play package

The texts, pictures and Play Console answers of the store page. **In production since 2026-12-30** with 1.17.0. A store listing
is the easiest thing in a repository to let go stale, because nothing breaks when it does: read it again before
each release.

## Contents

| Path | Purpose |
| --- | --- |
| `listing/en-US/` | English title, descriptions and release notes |
| `listing/pl-PL/` | Polish title, descriptions and release notes |
| `privacy-policy.md` | **the** privacy policy, bilingual — one copy, to publish as a static web page; `docs/PRIVACY.md` points here |
| `play-console/data-safety.md` | conservative Data safety answers tied to the code |
| `play-console/app-content.md` | remaining **Policy and programs → App content** answers |
| `play-console/foreground-service.md` | copy and video script for `mediaPlayback` declaration |
| `play-console/gpl-and-notices.md` | source-code and third-party-notice obligations |
| `play-console/release-checklist.md` | ordered hand-off from repository to testing track |
| `graphics/README.md` | exact asset requirements and the device screenshot plan |

`./scripts/check-store-metadata.sh` checks that listing fields stay within Play's character limits
and that both locales contain the same required files. `./scripts/test-protracktor.sh` runs that
check after the unit and resource checks.

## Release gates

Those that stood before the first public release are closed; `play-console/release-checklist.md` has each with its date. Open
on 2026-12-30: the published Data safety answer differs from `play-console/data-safety.md`, and whether the
foreground-service declaration names the alarm is not recorded.

Nothing in this directory authorizes publishing, changes `versionCode`, accesses a keystore or
uploads an artifact.

## Official requirements checked

These links were checked on 2026-09-03; re-check them for every release because Play policy changes
outside the repository.

- [Store listing fields and character limits](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en)
- [Release preparation and the 500-character release-note limit](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en)
- [Preview assets and screenshot requirements](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en)
- [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en)
- [Preparing an app for review](https://support.google.com/googleplay/android-developer/answer/9859455?hl=en)
- [Foreground-service declaration](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en)
- [Target API requirements](https://developer.android.com/google/play/requirements/target-sdk)
- [Testing requirements for newer personal accounts](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en)
- [Package registration and developer verification](https://support.google.com/googleplay/android-developer/answer/16984799?hl=en)
- [Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756?hl=en)
