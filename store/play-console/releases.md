# Release evidence

One section per artifact handed to Google Play. The point of the file is that a published
`versionCode` can be tied back to the exact source it was built from, which is what the GPL
obligation in `gpl-and-notices.md` rests on.

Record a build here **before** uploading it, and never edit a section afterwards.

## 1.17.0 — versionCode 1860

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.17.0`.

**Published to production on 2026-12-30**, the app's first production release: active in 178 countries and regions, as Play Console
shows it. Its production notes introduce the app and are not the file above; they are on the public store page.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.17.0-1860.aab` |
| Size | 24170970 bytes |
| SHA-256 | `211bc3ff82816dbec23ddb26ed4ccaaffd789483ab1496cdaf3715967c5ff433` |
| versionCode | 1860 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.17.0 |
| Commit | `f8bafff7` |
| Tag | `v1.17.0` |
| Built | 2026-12-27 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.16.1**: `git log --oneline v1.16.1..v1.17.0`, and
`docs/STATUS.md` for the defects by number.

## 1.16.1 — versionCode 1837

Uploaded to Google Play, as I reported on 2026-12-26; and published that day; the track is not recorded. Notes:
`store/listing/*/release-notes/default.txt` at `v1.16.1`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.16.1-1837.aab` |
| Size | 24160891 bytes |
| SHA-256 | `1f1e64e9abf903b857bb32371a10232b1bdbd3cbc6f38c8cf5ac05fa1e346f80` |
| versionCode | 1837 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.16.1 |
| Commit | `58f90061` |
| Tag | `v1.16.1` |
| Built | 2026-12-26 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.16.0**: `git log --oneline v1.16.0..v1.16.1`, and
`docs/STATUS.md` for the defects by number.

## 1.16.0 — versionCode 1827

In testing on Google Play since 2026-12-25 ("Available to unlimited testers"); the public store page showed these notes on
2026-12-26. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.16.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.16.0-1827.aab` |
| Size | 24140692 bytes |
| SHA-256 | `e4c9037091234ece91b72327d8ee281d4216b3174b54f8e5f4e5874fc17b3908` |
| versionCode | 1827 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.16.0 |
| Commit | `8424c168` |
| Tag | `v1.16.0` |
| Built | 2026-12-25 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.15.0**: `git log --oneline v1.15.0..v1.16.0`, and
`docs/STATUS.md` for the defects by number.

## 1.15.0 — versionCode 1799

Internal testing and open testing, uploaded 2026-12-23; the public store page showed these notes that evening.
Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.15.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.15.0-1799.aab` |
| Size | 24111095 bytes |
| SHA-256 | `97085cea1e3744ce37009ef3b0899c403c268f7d2a931982633e5d183d300d3b` |
| versionCode | 1799 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.15.0 |
| Commit | `286a1dbd` |
| Tag | `v1.15.0` |
| Built | 2026-12-23 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.14.0**: `git log --oneline v1.14.0..v1.15.0`, and
`docs/STATUS.md` for the defects by number.

## 1.14.0 — versionCode 1705

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.14.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.14.0-1705.aab` |
| Size | 23097355 bytes |
| SHA-256 | `96cf8b038ef26ed4cbf79a1c28f66b64cd7709174425482f209ac53d15b0c890` |
| versionCode | 1705 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.14.0 |
| Commit | `9745a107` |
| Tag | `v1.14.0` |
| Built | 2026-12-02 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.13.0**: `git log --oneline v1.13.0..v1.14.0`, and
`docs/STATUS.md` for the defects by number.

## 1.13.0 — versionCode 1673

Closed testing, then open testing from 2026-11-30 (178 countries or regions; the track was first left
paused, and the public page worked that day). Production: inactive. Notes as uploaded:
`store/listing/*/release-notes/default.txt` at `v1.13.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.13.0-1673.aab` |
| Size | 23057590 bytes |
| SHA-256 | `ebfa4192d59a934d39a04af83c72afabfcf9cbc0cdc53c1466faa16f80619007` |
| versionCode | 1673 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.13.0 |
| Commit | `aa8fd4fe` |
| Tag | `v1.13.0` |
| Built | 2026-11-23 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.12.0**: `git log --oneline v1.12.0..v1.13.0`, and
`docs/STATUS.md` for the defects by number.

## 1.12.0 — versionCode 1645

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.12.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.12.0-1645.aab` |
| Size | 23022083 bytes |
| SHA-256 | `b7cc29991ecde1e87284c44aef50c71996b0d3a6e031afd9c85d717314c946f0` |
| versionCode | 1645 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.12.0 |
| Commit | `d84bd216` |
| Tag | `v1.12.0` |
| Built | 2026-11-20 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.11.0**: `git log --oneline v1.11.0..v1.12.0`, and
`docs/STATUS.md` for the defects by number.

## 1.11.0 — versionCode 1610

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.11.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.11.0-1610.aab` |
| Size | 22997010 bytes |
| SHA-256 | `9ede9296a3df91a8c162fb239ccfb6481cfacf09b63898f6f1641443e7429e99` |
| versionCode | 1610 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.11.0 |
| Commit | `99cda740` |
| Tag | `v1.11.0` |
| Built | 2026-11-18 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.10.0**: `git log --oneline v1.10.0..v1.11.0`, and
`docs/STATUS.md` for the defects by number.

## 1.10.0 — versionCode 1580

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.10.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.10.0-1580.aab` |
| Size | 22971252 bytes |
| SHA-256 | `8307ee936ce67214bb211155201562d36357fcc897e1288d8b720063b63777a2` |
| versionCode | 1580 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.10.0 |
| Commit | `c61d9fce` |
| Tag | `v1.10.0` |
| Built | 2026-11-13 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.9.0**: `git log --oneline v1.9.0..v1.10.0`, and
`docs/STATUS.md` for the defects by number.

## 1.9.0 — versionCode 1529

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.9.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.9.0-1529.aab` |
| Size | 22867038 bytes |
| SHA-256 | `0157b1d274a38be62defc3c937cc04c1a2450c0965fa948c1cde53cf1f30d504` |
| versionCode | 1529 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.9.0 |
| Commit | `3deb6258` |
| Tag | `v1.9.0` |
| Built | 2026-11-11 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.8.0**: `git log --oneline v1.8.0..v1.9.0`, and
`docs/STATUS.md` for the defects by number.

## 1.8.0 — versionCode 1518

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.8.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.8.0-1518.aab` |
| Size | 22792918 bytes |
| SHA-256 | `e90a6199d27dfd9c4b30ec0c3564da31d9fa94cd502287af2f18a97582efc368` |
| versionCode | 1518 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.8.0 |
| Commit | `82999218` |
| Tag | `v1.8.0` |
| Built | 2026-11-09 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.7.0**: `git log --oneline v1.7.0..v1.8.0`, and
`docs/STATUS.md` for the defects by number.

## 1.7.0 — versionCode 1496

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.7.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.7.0-1496.aab` |
| Size | 22742179 bytes |
| SHA-256 | `217214b5e90d3fdaa556324d771e674a718cde384ec3ef9330cda0de0350784e` |
| versionCode | 1496 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.7.0 |
| Commit | `3692557d` |
| Tag | `v1.7.0` |
| Built | 2026-11-08 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.6.0**: `git log --oneline v1.6.0..v1.7.0`, and
`docs/STATUS.md` for the defects by number.

## 1.6.0 — published on Google Play, 2026-11-07

1.6.0 (1467) is published on Google Play for closed testing; production access has still not been
granted (refused 2026-10-27). Publication was confirmed in Play Console on 2026-11-07; the agent did
not inspect Play Console. Earlier artifact and GitHub records remain unchanged.

## 1.6.0 — GitHub publication verified, 2026-11-06

[Protracktor 1.6.0](https://github.com/przunk/Protracktor/releases/tag/v1.6.0) was published on
2026-11-05 at 22:57:35 UTC. Agent-run downloads verify the signed APK and its checksum file,
version **1.6.0 (1467)**, source **ca854cb1**, size **12,410,702 bytes** and SHA-256
`73dee47b2587892f35c1cd3886b8fe4be08096f2b88d7d69b0f6352aaf075eef`.
The signature matches the existing GitHub certificate, and the payload matches the checked
unsigned build. This records GitHub publication; Play upload, tester availability and Play
publication remain unconfirmed. Earlier artifact and preparation records remain unchanged.

## 1.6.0 — release references verified on GitHub, 2026-11-05

Agent-run public origin reads confirm master and the peeled tag `v1.6.0` at
`ca854cb1305989c6e7567d0be5ea2816cb81b4d0`, and develop at `54ed2e6d`.
The release push is verified; later documentation commits have a separate push state.
This confirms neither Play upload/availability nor a published GitHub Release with signed APK
assets. The original preparation and artifact evidence below remains unchanged.

## 1.6.0 — artifact preparation verified, 2026-11-05

The release procedure completed for `dist/protracktor-1.6.0-1467.aab`. Agent-run checks confirm
the size and SHA-256 recorded below, ZIP integrity, JAR signature and the existing upload signer.
Tag `v1.6.0` and master point to `ca854cb1305989c6e7567d0be5ea2816cb81b4d0`; the source commit
count is 1467. The current PL/EN release notes match the tag and fit the Play limits.

The confirmed state is **artifact prepared** for closed testing. Upload to Play Console,
availability to testers, publication and the GitHub push have not been confirmed. The generated
artifact section below identifies the intended testing track and prepared release-note paths.

## 1.6.0 — versionCode 1467

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.6.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.6.0-1467.aab` |
| Size | 22728548 bytes |
| SHA-256 | `2a16a80e726e098be6c394170713cde8926c88afe123f68980b51fbb4ce4fe01` |
| versionCode | 1467 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.6.0 |
| Commit | `ca854cb1` |
| Tag | `v1.6.0` |
| Built | 2026-11-05 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.5.0**: `git log --oneline v1.5.0..v1.6.0`, and
`docs/STATUS.md` for the defects by number.

## 1.5.0 — release refs verified on GitHub, 2026-11-03

Agent-run public GitHub API reads verify master and tag v1.5.0 at
`b1bd8632870b09ee58bcea33e11c83391be82565`, and develop at
`78d797e9131c634735e09947e7d1a518de2889e4`. The release push is verified; later documentation
commits have a separate push state. This does not confirm Play publication or availability
to testers. The original artifact and upload evidence below remains unchanged.

## 1.5.0 — upload confirmed, 2026-11-02

Upload of `dist/protracktor-1.5.0-1439.aab` to Play Console is confirmed on 2026-11-02.
The artifact retains versionCode 1439 and SHA-256
`7986ebc27ee099dd11813c2b5089b2639a4791e7cbbb2ec214469926438f0a75`.
Availability to testers, publication and Git push have not been confirmed. This lifecycle event
is separate from the unchanged preparation evidence below.

## 1.5.0 — versionCode 1439

**Artifact prepared** for Google Play closed testing on 2026-11-02. Upload to Play Console and
publication are not yet confirmed. Release notes: `store/listing/*/release-notes/default.txt`
at `v1.5.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.5.0-1439.aab` |
| Size | 22398574 bytes |
| SHA-256 | `7986ebc27ee099dd11813c2b5089b2639a4791e7cbbb2ec214469926438f0a75` |
| versionCode | 1439 — `git rev-list --count v1.5.0`, not written by hand |
| versionName | 1.5.0 |
| Commit | `b1bd8632870b09ee58bcea33e11c83391be82565` |
| Tag | `v1.5.0` |
| Built | 2026-11-02 |

**Signer**, read from the bundle by the agent using `keytool -printcert -jarfile`:
`E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.
It matches the previous releases. The agent verified the reported file hash, size, ZIP integrity
and JAR signature; this does not establish Play upload or device behaviour.

The release procedure created the version commit, fast-forwarded master and created the tag,
then stopped during bundle signing. The bundle was successfully rebuilt manually from the
unchanged tag using `scripts/build-bundle.sh`; the reported retry took 17 seconds. This evidence
is committed on develop; master and the tag remain at the artifact source.

**What changed since v1.4.0**: `git log --oneline v1.4.0..v1.5.0`,
`docs/RELEASE_NOTES_1.5.0.md` and `docs/STATUS.md`.

## 1.4.0 — versionCode 1304

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.4.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.4.0-1304.aab` |
| Size | 22224341 bytes |
| SHA-256 | `3c78300eb5074f50a1409c61c75b62e3db519904178fbd8418b5544e0099d67a` |
| versionCode | 1304 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.4.0 |
| Commit | `5b6936e` |
| Tag | `v1.4.0` |
| Built | 2026-10-24 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.3.0**: `git log --oneline v1.3.0..v1.4.0`, and
`docs/STATUS.md` for the defects by number.

## 1.3.0 — versionCode 1269

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.3.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.3.0-1269.aab` |
| Size | 22154124 bytes |
| SHA-256 | `3f63164fb1256160696fd374615e7bb21d6be41f029997177c2860eccafec8db` |
| versionCode | 1269 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.3.0 |
| Commit | `d456fa7` |
| Tag | `v1.3.0` |
| Built | 2026-10-21 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.2.0**: `git log --oneline v1.2.0..v1.3.0`, and
`docs/STATUS.md` for the defects by number.

## 1.2.0 — versionCode 1207

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.2.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.2.0-1207.aab` |
| Size | 22033917 bytes |
| SHA-256 | `5bb70f1d1718980605b5f1aa2379851fa32aac741d2e809285f15467b61ce188` |
| versionCode | 1207 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.2.0 |
| Commit | `794d8f9` |
| Tag | `v1.2.0` |
| Built | 2026-10-15 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.1.0**: `git log --oneline v1.1.0..v1.2.0`, and
`docs/STATUS.md` for the defects by number.

## 1.1.0 — versionCode 1130

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.1.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.1.0-1130.aab` |
| Size | 21945198 bytes |
| SHA-256 | `2f9787c911c2cf6ce76242aaf5f4b693f92237d640cf92feeb4a80773f5fedb6` |
| versionCode | 1130 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.1.0 |
| Commit | `da4569b` |
| Tag | `v1.1.0` |
| Built | 2026-10-11 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v1.0.0**: `git log --oneline v1.0.0..v1.1.0`, and
`docs/STATUS.md` for the defects by number.

## 1.0.0 — versionCode 1055

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v1.0.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-1.0.0-1055.aab` |
| Size | 21825976 bytes |
| SHA-256 | `f6383ac778cc9cbef0f2ad3d71bc2cdaae4fd3c12747fc4d5a2f521b8af89d67` |
| versionCode | 1055 — `git rev-list --count HEAD`, not written by hand |
| versionName | 1.0.0 |
| Commit | `2aaeeeb` |
| Tag | `v1.0.0` |
| Built | 2026-10-02 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.11.1**: `git log --oneline v0.11.1..v1.0.0`, and
`docs/STATUS.md` for the defects by number.

## 0.11.1 — versionCode 1021

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.11.1`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.11.1-1021.aab` |
| Size | 21818057 bytes |
| SHA-256 | `15e7a799589574ae33fbf505ff46bd023638de968e917ce182c5733188273a73` |
| versionCode | 1021 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.11.1 |
| Commit | `4f031ee` |
| Tag | `v0.11.1` |
| Built | 2026-10-01 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.11.0**: `git log --oneline v0.11.0..v0.11.1`, and
`docs/STATUS.md` for the defects by number.

## 0.11.0 — versionCode 1000

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.11.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.11.0-1000.aab` |
| Size | 21817246 bytes |
| SHA-256 | `23dc27cbf691a2f835470e8d9659a3ab1578531a120a33fdf222439491a39404` |
| versionCode | 1000 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.11.0 |
| Commit | `0da5c18` |
| Tag | `v0.11.0` |
| Built | 2026-09-29 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.10.0**: `git log --oneline v0.10.0..v0.11.0`, and
`docs/STATUS.md` for the defects by number.

## 0.10.0 — versionCode 960

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.10.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.10.0-960.aab` |
| Size | 21760189 bytes |
| SHA-256 | `7b11d46ec619335efdc9b97d71a8a09f3f7e2e72b07993a180aabb0c6a9de109` |
| versionCode | 960 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.10.0 |
| Commit | `038039b` |
| Tag | `v0.10.0` |
| Built | 2026-09-25 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.9.2**: `git log --oneline v0.9.2..v0.10.0`, and
`docs/STATUS.md` for the defects by number.

## 0.9.2 — versionCode 931

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.9.2`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.9.2-931.aab` |
| Size | 21718291 bytes |
| SHA-256 | `9d918eeede8593d6e0f0b602bae497f76e6e5a6acd90a909568acea57b78a932` |
| versionCode | 931 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.9.2 |
| Commit | `4dadbf2` |
| Tag | `v0.9.2` |
| Built | 2026-09-24 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.9.1**: `git log --oneline v0.9.1..v0.9.2`, and
`docs/STATUS.md` for the defects by number.

## 0.9.1 — versionCode 918

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.9.1`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.9.1-918.aab` |
| Size | 21711041 bytes |
| SHA-256 | `b598437ca03306633e1ac36e7f0da483ed601067cd059a4f741e0f4792f15f26` |
| versionCode | 918 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.9.1 |
| Commit | `49fc395` |
| Tag | `v0.9.1` |
| Built | 2026-09-24 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.9.0**: `git log --oneline v0.9.0..v0.9.1`, and
`docs/STATUS.md` for the defects by number.

## 0.9.0 — versionCode 905

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.9.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.9.0-905.aab` |
| Size | 21710362 bytes |
| SHA-256 | `fec4e2dc0878abbdba4dc6ea98f4fe95b7fc3fd706384545a7c2d0399f62a8a0` |
| versionCode | 905 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.9.0 |
| Commit | `84d9fad` |
| Tag | `v0.9.0` |
| Built | 2026-09-23 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.8.0**: `git log --oneline v0.8.0..v0.9.0`, and
`docs/STATUS.md` for the defects by number.

## 0.8.0 — versionCode 844

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.8.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.8.0-844.aab` |
| Size | 21655370 bytes |
| SHA-256 | `39f432c9b17a7f0eae864bb92837e6b3363b396a44e6b7d28f93d07c3b1d9c97` |
| versionCode | 844 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.8.0 |
| Commit | `afb628b` |
| Tag | `v0.8.0` |
| Built | 2026-09-22 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.7.0**: `git log --oneline v0.7.0..v0.8.0`, and
`docs/STATUS.md` for the defects by number.

## 0.7.0 — versionCode 788

Closed testing. Notes as uploaded: `store/listing/*/release-notes/default.txt` at `v0.7.0`.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.7.0-788.aab` |
| Size | 21632456 bytes |
| SHA-256 | `bd6a32a48fbdf137d9407e7e8f61bd47b73814aad756929af6649215df766b57` |
| versionCode | 788 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.7.0 |
| Commit | `83b9f4e` |
| Tag | `v0.7.0` |
| Built | 2026-09-21 |

**Signer**, read from the bundle by `release.sh`: `E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**What changed since v0.6.0**: `git log --oneline v0.6.0..v0.7.0`, and
`docs/STATUS.md` for the defects by number.

## 0.6.0 — versionCode 731

Closed testing. Round 12: the index stops depending on what this build can play.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.6.0-731.aab` |
| Size | 19,046,727 bytes |
| SHA-256 | `0aa47152c827e72e97a08f287941ff4b5384f4a70c34379abc9eebb6d0a60433` |
| versionCode | 731 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.6.0 |
| Commit | `15bc8d9` |
| Tag | `v0.6.0` |
| Built | 2026-09-18 |

**Signer**: the same upload key as 0.4.0 and 0.5.0 —
`E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D`.

**Checked in the bundle rather than assumed**: versionCode 731, versionName 0.6.0,
`com.przunk.protracktor`, minSdk 29, targetSdk 36, not debuggable, `allowBackup` false, the same six
permissions as before, and every 64-bit library aligned to 16 KB pages.

**Schema 14 → 16, and it is the first release that migrates a database anybody else is holding.**
The migration adds `ext`, `pre` and `playable` to `catalogue_tracks`, rebuilds the two browse
indexes as partial ones, and backfills `archive_count` with a `COUNT(*)` per catalogue — which on a
full Modland index is a few seconds of first launch. The release notes say so in both languages.

**It also carries three defects found after the tag was first written.** C66: the previous-track
button drew a wedge on a tester's phone and correctly on every device here — six icon paths in both
players depended on a reading of the SVG close that renderers disagree about. C67: every console
tune whose file states no length claimed exactly 2:30, because game-music-emu's `play_length` is a
default when nothing is known and we read it as a measurement. C68: with that gone, the bar and the
total had to learn what an unknown length looks like.

**Nothing new is shipped inside the APK**: round 12 touched one host probe (`native/probe/zxtune`,
never packaged) and no dependency. `docs/LICENSES.md` is unchanged, and UADE is still a
recommendation awaiting a decision (`docs/BACKLOG.md` A44), not code.

## 0.5.0 — versionCode 702

Closed testing, the second build. What the first round of testers found.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.5.0-702.aab` |
| Size | 19,038,987 bytes |
| SHA-256 | `aa8c41c19e319ce5430f28c8d478547d99460ed8ff88167492076b58875489b6` |
| versionCode | 702 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.5.0 |
| Commit | `66b6700` |
| Tag | `v0.5.0` |
| Built | 2026-09-17 |

**Signer** (the same upload key as 0.4.0, printed by `build-bundle.sh` from the bundle itself):

```
Owner:   CN=Przunk, OU=Przunk, O=Przunk, L=Wejherowo, ST=Pomorskie, C=PL
Valid:   2026-09-02 to 2054-01-18
SHA-256: E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D
Algorithm: SHA256withRSA
```

**What the bundle contains**, checked rather than assumed: `com.przunk.protracktor`, minSdk 29,
targetSdk 36, not debuggable, three ABIs with every 64-bit library aligned to 16 KB pages, and the
same six permissions as 0.4.0 — `DUMP` still from `androidx.profileinstaller` and `androidx.work`,
still never granted to an app installed from Play.

**`android:allowBackup` is `false` in the shipped manifest** and `dataExtractionRules` is present,
which is C64. Worth saying here because it is the one change in this release that cannot be seen by
using the app: an upgrade over 0.4.0 keeps what is on the phone, but from now on an *uninstall*
takes it.

**Content of the release**: C61, C62, C63, C64, C65 and A46 — see `docs/STATUS.md` and the tag's own
message. No schema change, so an upgrade keeps every index a tester has downloaded.

## 0.4.0 — versionCode 679

Closed testing. The first build offered to testers outside the workshop.

| | |
| --- | --- |
| Artifact | `dist/protracktor-0.4.0-679.aab` |
| Size | 19,019,022 bytes |
| SHA-256 | `4524de07c9b5b9041d05321ed8cea9628f2fbeef9edf00237bbfb101ba9adb66` |
| versionCode | 679 — `git rev-list --count HEAD`, not written by hand |
| versionName | 0.4.0 |
| Commit | `d7a153c` |
| Tag | `v0.4.0` |
| Built | 2026-09-17 |

**Signer** (upload key, printed by `build-bundle.sh` from the bundle itself):

```
Owner:   CN=Przunk, OU=Przunk, O=Przunk, L=Wejherowo, ST=Pomorskie, C=PL
Issuer:  same (self-signed)
Serial:  1b7a8a96
Valid:   2026-09-02 to 2054-01-18
SHA-256: E2:02:EF:AD:A7:48:70:F0:8D:A3:63:28:D4:E0:74:00:04:93:EC:9E:FF:AA:43:39:95:84:13:60:D9:CC:A9:9D
Algorithm: SHA256withRSA
```

Play App Signing signs what users install with a different key. Both fingerprints belong here once
Play shows them: the upload key above, and the app-signing key Play holds.

**What the bundle contains**

- `com.przunk.protracktor`, minSdk 29, targetSdk 36, one `classes.dex`.
- Native code for `arm64-v8a`, `armeabi-v7a` and `x86_64` — 16.4 MB uncompressed, six libraries
  including `libprotracktor_engine.so` and `liboboe.so`.
- `base/assets/sc68/Replay/…`, the sc68 replay binaries (`docs/LICENSES.md` has the open question).
- Permissions: `INTERNET`, `CAMERA` (the pairing code), `POST_NOTIFICATIONS`,
  `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, and `DUMP`.
- `DUMP` is declared by `androidx.profileinstaller` and `androidx.work`, not by this app. It is
  `signature|privileged`, so it is never granted to an app installed from Play; it appears in the
  permission list Play shows and needs no declaration form.
- Not debuggable.

**Content of the release**: `docs/BACKLOG.md` A37 — comments cut back to implementation facts.
No behaviour changed since versionCode 666, which was built before that cleanup and was never
uploaded.
