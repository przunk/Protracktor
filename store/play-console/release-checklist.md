# Google Play release checklist

Follow in order. A checked repository build is not permission to publish; account, identity,
signing and rollout remain my actions.

**Data safety, 2026-12-30:** the form had said that nothing is collected; a corrected one, with **In-app search history** as in
`data-safety.md`, is sent, as I reported. Not yet seen on the store page.

## 1. Resolve legal and privacy gates

- [x] Resolve the sc68 replay-binary distribution question. *(2026-09-04: the APK ships sc68's own one
      routine; the rest are fetched by the device, `docs/LICENSES.md`.)*
- [x] Verify Oboe's licence and produce notices from every exact shipped dependency. *(0.7.0:
      `app/notices/components.tsv`, held to the build by `NoticesCoverTheBuildTest`.)*
- [x] Add an in-app legal surface containing the privacy link, GPL source link and notices. *(0.7.0:
      Settings → Licence, Open-source licences, Privacy policy; the policy shown is the published file.)*
- [x] Publish the privacy policy as a public, non-geofenced HTML page; no PDF or private-repository
      URL. *(The repository is public; checked 2026-09-22.)*
- [x] Make the exact corresponding source public and tag the release commit. *(Public; every release
      tagged by `scripts/release.sh`.)*
- [ ] Confirm the access terms for Modland, ASMA, HVSC and The Mod Archive. *(2026-10-07: UnExoticA approved the use. AMP serves
      its map and modules to the app and the page. The app takes SID lengths from DeepSID, as allowed; the page still takes
      them from HVSC's website. For Modland, ASMA and The Mod Archive no separate confirmation is recorded.)*
- [x] Re-audit network/data behaviour and reconcile the privacy policy with **Data safety**.
      *(2026-09-30 for 0.11.0: no new host, no answer changes; the policy's sharing paragraph now
      names Share as audio and Share with Protracktor, `data-safety.md`.)*

## 2. Complete the application record

- [x] In **Settings → Developer account**, confirm developer identity and public contact details. *(Done, as I reported, 2026-09-30.)*
- [x] Confirm `com.przunk.protracktor` is registered under Android developer verification. Package
      registration becomes mandatory on 30 September 2026. *(Done, as I reported, 2026-09-22.)*
- [x] In **Grow users → Store presence → Store settings**, enter my own support
      email, category **Music & Audio**, and required developer details. *(Done, as I reported, 2026-09-30.)*
- [x] In **Grow users → Store presence → Main store listing**, paste both locale packages from
      `store/listing/`. *(Done, as I reported, 2026-09-30.)*
- [x] Upload the real screenshots and feature graphic described in `store/graphics/README.md`. *(Done, as I reported, 2026-09-30.)*
- [x] Replace the screenshots after the redesign: the set in `store/graphics/README.md`, with captions in each
      listing's language. *(Done 2026-12-25.)*
- [x] Complete **Policy and programs → App content** from `app-content.md`. *(Done, as I reported, 2026-09-30.)*
- [x] Complete **Data safety** from `data-safety.md` and provide the hosted privacy URL. *(Done, as I reported, 2026-09-30.)*
- [x] Complete **Foreground service permissions → mediaPlayback**, including its video. *(Done, as I reported, 2026-09-30.)*
- [x] Complete the IARC content-rating questionnaire and archive its resulting certificate. *(Done, as I reported, 2026-09-30.)*

## 3. Prepare the release tree

`./scripts/release.sh X.Y.Z` does the repository half of §3 and §4 in this order and stops at the
first failure; `--check` runs its checks without changing anything (`docs/BUILD.md`). Since
2026-10-01 it releases from `master`: fast-forwarded to `develop` (or to a `hotfix/*` branch), tagged
and built there. The items
below stay as the record of what it does and what it cannot.

- [ ] Merge only approved branches into `develop` and run the complete final documentation
      pass.
- [ ] Run `./scripts/test-protracktor.sh --really` and confirm a non-zero test count.
- [ ] Run `./scripts/build-debug.sh` and work through `docs/TESTING.md` — the standing checks plus
      whatever section this build's fixes added. Nothing in the suite can see a process die, a
      foreground service survive, or audio in a real output.
- [ ] Build release and inspect R8/JNI/resources: `./scripts/build-release.sh`.
- [ ] **Nobody bumps `versionCode`.** It is `git rev-list --count HEAD`, decided when the build runs
      (`app/build.gradle.kts`), after it blocked an upload once by being a number a person had to
      remember. Set `versionName` by hand according to the release scope, per `docs/BUILD.md`.
- [ ] Commit any `versionName` change and create the immutable release tag. The tag is what ties the
      published `versionCode` to a commit, which is how the GPL obligation stays honest.

## 4. Build and inspect the Play artifact

- [ ] Configure my own upload keystore outside the repository.
- [ ] Run `./scripts/build-bundle.sh`; it must reject a debug-signed bundle.
- [ ] Record the AAB path, size, SHA-256, versionCode, commit, tag and printed signer identity.
- [ ] Enrol in **Play App Signing** and confirm which key is the app-signing key versus the upload
      key. Keep both certificate fingerprints with release evidence.
- [ ] Upload to **Test and release → Testing → Internal testing** first.
- [ ] Inspect **Latest releases and bundles**, generated APKs, permissions and supported devices.
- [ ] Install what Play generated on a real device, not merely the locally built APK.

## 5. Test and roll out

- [ ] Exercise local SAF playback, each online catalogue, download failure, offline behaviour,
      background/lock-screen playback, notification denial, sharing and session restore.
- [ ] Review the automated pre-launch report and fix confirmed crashes, ANRs and accessibility
      failures.
- [x] If the personal developer account was created after 13 November 2023, complete a closed test
      with at least 12 continuously opted-in testers for 14 days before requesting production
      access. *(Done, as I reported, 2026-09-30.)*
- [x] Apply for production access. *(First submitted 2026-10-02 after uploading 1.0.0,
      versionCode 1055, to closed testing. Google's additional-testing request was recorded 2026-10-06.
      Reapplied 2026-10-26 at 21:06 with 1.4.0 in closed testing; Play Console confirmed receipt,
      review pending. Submission does not confirm production access or rollout.)*
- [ ] Upload localized release notes matching the final versionCode.
- [ ] Watch **Android vitals** after a release. *(1.17.0, the first production release, went live 2026-12-30.)*

Current Play requirements checked 2026-09-03:

- API 36 is required for new phone/tablet submissions from 31 August 2026; the project already
  targets 36.
- New apps publish as Android App Bundles.
- Personal accounts created after 13 November 2023 may be subject to the 12-testers/14-days gate.
- Package registration is required by 30 September 2026.

Official references are collected in `store/README.md`.
