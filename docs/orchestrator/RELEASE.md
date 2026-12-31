# Release Runbook — WastedFork 4.1.0

## Release identity

| Field | Value |
| --- | --- |
| App version / versionCode | `4.1.0` / `47` |
| Branch | `mod` |
| Release type | App-only feature release: environment capability verification core (E1) + in-app setup guide UI (E2) + Italian localization (F22) + review-6 fixes (F21), all D16 work; review-7 **GO**. Database schema is unchanged. No parallel wipe scheduler is included. |
| Database / SQL release | `3.0.0`, schema version `1`; no migrations, no update bundle, no dashboard redeploy |
| Package / SDK | `me.lucky.wasted`; minSdk 24, compile/target SDK 36 |
| License | GPL-3.0 |
| Status | **Pre-release published 2026-12-31** (GitHub release id `505090452`, tag `v4.1.0`, signed release + debug APKs and `.sha256` files attached and re-hash verified; publication evidence below). Awaiting project-owner approval and tester coverage/sign-off for stable promotion (D9/D14/OPEN-2). `v4.0.1` is historical/unchanged; `v4.0.0` is historical/OUTDATED/SUPERSEDED. |
| Tag / commit | Annotated tag `v4.1.0` object `e15f86952eaae837586d370fc69f079684b54d6a` → release preparation commit `5713df8096793eced7ca62135de6701dba2b4ca2` (`release: prepare v4.1.0`); `v4.0.1` remains at `57f8e1188f13c9407282864df2dbe1f3e99bdd15` |
| Signed APK SHA-256 | `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980` (21,443,720 bytes; `Wasted-v4.1.0.apk`) |
| Signer certificate SHA-256 | `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5` (confirmed same release key as v4.0.0/v4.0.1; RSA 4096; APK Signature Scheme v2) |
| Debug APK SHA-256 | `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85` (25,717,467 bytes; `Wasted-v4.1.0-debug.apk`) |
| Debug certificate | Android debug certificate (`CN=Android Debug`, SHA-256 `0e52cc24e025cefc841285457ebc78b41e55a73e79937aaab992aef10328941a`, verified on the v4.1.0 debug APK), not the release key |
| Local gates | **589 JVM tests / 61 suites** (0 failures/errors/skipped), **94 web tests** (94/94 passed), `assembleDebug`, unsigned `assembleRelease`, `assembleSignedRelease` |

> **PRE-RELEASE PUBLISHED (2026-12-31):** [`WastedFork v4.1.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0)
> (GitHub release id `505090452`, `versionCode 47`, `versionName 4.1.0`, annotated tag `v4.1.0`
> `e15f8695...` at commit `5713df8096793eced7ca62135de6701dba2b4ca2`, `prerelease=true`,
> `draft=false`) is published as a **pre-release**. It ships the **signed release APK**
> `Wasted-v4.1.0.apk` (Debug Mode **OFF** by default — armed; 21,443,720 bytes; SHA-256
> `070eda2c...`), the **debug tester APK** `Wasted-v4.1.0-debug.apk` (Debug Mode **ON** by default
> — wipe paths blocked; 25,717,467 bytes; SHA-256 `9051a925...`), and both `.sha256` files (all
> four uploaded assets were downloaded to a temp directory outside the repo and their SHA-256
> values/signatures/versions matched). It includes E1/E2 environment verification and setup guide
> (Device Owner first, Shizuku only as a setup bridge, Android 14+ without Shizuku/Dhizuku/root
> once Device Owner), F21 review-6 fixes, and F22 complete Italian localization (1024 keys +
> timeout/partial honesty in EN/IT). Independent review-7 returned **GO** on `4144bb1`
> (E1+E2+F21+F22) with no Critical/High/Medium finding; Low-1/Low-2 are fixed in this release and
> Info-1/Info-2/Info-3 are documented non-blocking notes. The historical **v4.0.1** pre-release
> (tag `v4.0.1` at `57f8e11`, release id `502859755`) and its assets are **unchanged** and remain
> available as a historical pre-release; the **v4.0.0** pre-release is **OUTDATED/SUPERSEDED** (do
> not use its APKs). Stable promotion remains gated by project-owner approval and tester
> coverage/sign-off (D9/D14/OPEN-2); no parallel wipe scheduling is included in v4.1.0 (deferred to
> the next release per owner direction). The signing keystore and `keystore.properties` remain
> gitignored and are never committed or attached to any release.

## What ships

- **Signed release APK (published):** `Wasted-v4.1.0.apk` from the
  `https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0` pre-release, with
  `Wasted-v4.1.0.apk.sha256`. Debug Mode defaults **OFF**, i.e. wipe paths armed on a fresh
  install — **this is the build that can really wipe**.
- **Debug APK for tester checks (published):** `Wasted-v4.1.0-debug.apk`, with
  `Wasted-v4.1.0-debug.apk.sha256`. Debug Mode defaults **ON**, so wipe paths are blocked unless
  explicitly disabled; attached alongside the signed APK for testers who want to exercise
  triggers, UI, provisioning, pairing, environment/setup guide (E1/E2/F21), Italian localization
  (F22), and remote flows without destructive wipes. Debug Mode remains a runtime switch and can be
  disabled with a danger confirmation; keep it ON for non-destructive testing.
- Source for the release: tag `v4.1.0` on the verified release preparation commit (recorded in
  the evidence section below).
- **No database update and no dashboard redeploy:** SQL remains release 3.0.0 / schema 1. Existing
  self-hosted Supabase projects stay compatible without running SQL. `web/package.json` and
  `web/env-config.mjs` only advance the dashboard version metadata to 4.1.0.
- **Not included in v4.1.0:** parallel wipe scheduling/cancellation (owner direction recorded in
  `ROADMAP.md`: ordered full-reset attempts with possible external-file cleanup overlap alongside a
  slow full-reset attempt while own data/cache deletion remains strictly last; deferred to the next
  release; design/review pending). Guided/automated Device Owner prerequisite handling (D12 future
  candidate), protected authoritative direct-boot store (D10 future hardening), and durable
  direct-boot journal/stronger process isolation (D13/D14 optional future hardening) are also not
  included.

Release highlights (E1 environment verification core, E2 setup guide UI, F21 review-6 fixes, F22
Italian localization, review-7 GO/Low fixes, D10–D16 unchanged, accepted limitations, upgrade
warnings) live in [`../../CHANGELOG.md`](../../CHANGELOG.md) (`WastedFork v4.1.0` section). Review
findings and dispositions are in [`REVIEWS.md`](REVIEWS.md); decisions are in
[`DECISIONS.md`](DECISIONS.md).

## 1. Preconditions

- [ ] Clean `mod` worktree at the release commit; `git status --short --branch` shows no local
      changes and the upstream `mod` commit history is intact (no force-push/rebase).
- [ ] CI green on the release preparation commit (web tests, JVM unit tests 589/61, debug APK,
      unsigned release APK, Gradle wrapper validation).
- [ ] JDK 17+, Android SDK platform 36 + build tools, Node.js >= 20, pnpm 12.18.0 (or `NODE_BIN` /
      `PNPM_BIN`).
- [ ] Signing inputs exist locally and are gitignored: `keystore.properties` copied from
      `keystore.properties.example` and the keystore file it points to. Never commit either file.
- [ ] Review-7 GO on `4144bb1` (E1+E2+F21+F22) received; Low-1/Low-2 fixes included in the release
      preparation.
- [ ] Release owner has decided whether testers have validated the build yet, and whether the
      GitHub Release should remain marked **pre-release** until they do.

## 2. Verify and build

Run from the repository root (`gradlew.bat` on Windows; add `--offline` when using the portable
toolchain cache):

```bash
git pull --ff-only
./gradlew testDebugUnitTest --no-daemon --console=plain
./gradlew assembleDebug --no-daemon --console=plain
cd web && node --test tests/*.test.js && cd ..
./gradlew assembleRelease --no-daemon --console=plain
./gradlew assembleSignedRelease --no-daemon --console=plain
```

Expected:

- JVM suite for **v4.1.0**: **589 tests**, 0 failures/errors/skipped (**61 suites**), including
  `LocalizationParityTest` (5), `EnvironmentEvaluatorTest` (27),
  `EnvironmentBlockerParserTest` (15), `EnvironmentProbeTest` (9),
  `EnvironmentProbeGuardTest` (6), `EnvironmentGuidancePresenterTest` (14),
  `EnvironmentGuideRefreshTest` (6), plus all existing orchestration/executor/backend/trigger/P2P/
  remote/provisioning/manual-wipe tests. Web suite: **94 tests**, 94/94 passed, 0 failed/skipped.
- Debug APK: `app/build/outputs/apk/debug/Wasted-v4.1.0-debug.apk`.
- Unsigned release APK (no `keystore.properties`): `app/build/outputs/apk/release/Wasted-v4.1.0-unsigned.apk`.
  This exists only for build verification and **must not be published**.
- Signed release APK (with `keystore.properties` + keystore):
  `app/build/outputs/apk/release/Wasted-v4.1.0.apk`. `assembleSignedRelease` runs
  `verifyReleaseSigning` first and fails closed if any signing input is missing.
- SHA-256 files `Wasted-v4.1.0.apk.sha256` and `Wasted-v4.1.0-debug.apk.sha256` are generated next
  to the APKs for upload (same standard `<hex>  <filename>` content format as v4.0.1 assets).

Build tasks regenerate tracked dashboard/SQL assets in place. For this app-only release no new SQL
release folder or generated SQL change is intended: inspect `git status --short` afterwards and
revert incidental regenerated asset changes (`app/src/main/assets/dashboard-template.html`,
`app/src/main/assets/setup.sql`, `supabase/releases/*`, `supabase/setup.sql`, etc.) so the release
commit does not carry unrelated legacy SQL/template churn. The APK itself always packages
regenerated assets. Never commit APKs, `.sha256` files, the keystore, `keystore.properties`, or
`evidence/`.

### Signing verification

```bash
# Locate apksigner/aapt2 in the Android SDK build-tools, then:
apksigner verify --verbose --print-certs \
  app/build/outputs/apk/release/Wasted-v4.1.0.apk
aapt2 dump badging app/build/outputs/apk/release/Wasted-v4.1.0.apk
apksigner verify --verbose --print-certs \
  app/build/outputs/apk/debug/Wasted-v4.1.0-debug.apk
aapt2 dump badging app/build/outputs/apk/debug/Wasted-v4.1.0-debug.apk
```

- [ ] Signed release APK verifies as signed (not `-unsigned`).
- [ ] Certificate SHA-256 matches the release keystore's expected certificate (same release key as
      v4.0.0/v4.0.1, expected fingerprint
      `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`; verify and record the
      confirmed value in the release notes/evidence).
- [ ] `versionName=4.1.0` / `versionCode=47` observed via `apksigner`/`aapt2 dump badging` or the
      Android installer app info; package `me.lucky.wasted`.
- [ ] SHA-256 checksum of `Wasted-v4.1.0.apk` recorded for release notes/evidence.
- [ ] Debug APK verified as debug-signed (`CN=Android Debug`, not the release key),
      `application-debuggable`, same package/version; SHA-256 checksum of
      `Wasted-v4.1.0-debug.apk` recorded.

## 3. Tag and GitHub Release

Only after the signed APK is verified and the owner approves publication:

1. Commit the focused release preparation (`release: prepare v4.1.0`, including Low-1/Low-2 fixes,
   version bump, and documentation), push to `origin/mod`, and wait for Android CI + Gradle wrapper
   validation to pass on that commit. Record both run IDs/URLs.
2. Create and push the annotated tag on that verified commit:
   `git tag -a v4.1.0 -m "WastedFork v4.1.0"` and `git push origin v4.1.0`. Do not move or rewrite
   a published tag. Verify whether CI runs for the tag push (Android CI is branch-scoped; wrapper
   validation triggers on any push) and record the run ID/URL if it runs.
3. Create a GitHub Release titled **WastedFork v4.1.0** targeting tag `v4.1.0` with
   `prerelease=true`, `draft=false` (do not attach the unsigned APK).
4. Attach `Wasted-v4.1.0.apk` + `Wasted-v4.1.0.apk.sha256` and `Wasted-v4.1.0-debug.apk` +
   `Wasted-v4.1.0-debug.apk.sha256`; include the signing certificate fingerprint and the relevant
   `CHANGELOG.md` section.
5. State clearly in the release notes:
   - pre-release; app-only release: no Supabase SQL/database update; SQL stays at 3.0.0 / schema 1;
     no dashboard redeploy is required;
   - included features: E1 environment capability verification core and E2 in-app setup guide UI
     (Device Owner first/visible at startup; Shizuku only as setup bridge; once Wasted is Device
     Owner the wipe uses DPM directly and works on Android 14+ without Shizuku, Dhizuku, or root;
     advisory only, never an aggregate wipe veto); F21 review-6 fixes (AOSP hex managed profiles,
     clean other-owner detection via `dpm list-owners`/complete DPM dump, P2P refresh cancellation
     safety, legacy component parsing, copy/docs alignment); F22 complete Italian localization
     (1024 keys, keyed `AppText`/`AppTextDefaults`, EN+IT timeout/partial outcome honesty, canonical
     protocol/status values unchanged); review-7 **GO** on `4144bb1` (E1+E2+F21+F22) with no
     Critical/High/Medium finding; Low-1 (REVIEWS alignment) and Low-2 (5 IT safety strings
     "richieste di autorizzazione"/"richieste") fixed; Info-1/Info-2/Info-3 documented non-blocking;
   - debug builds default Debug Mode **ON** (safe smoke testing), release builds default **OFF**
     (armed); explicit saved settings win; corrupt/unreadable settings fail closed; enabling Remote
     Management locally still forces Debug Mode **ON**;
   - P2P reset from a paired/authenticated peer executes without local confirmation with
     best-effort honest ACK; remote `force_reset` is journal-authoritative; duplicate local triggers
     are accepted and queued sequentially (D15); D10–D16 unchanged;
   - accepted limitations: D10 (DPS mirror/no mandatory protected storage) and D13 (direct-boot
     `force_reset` at-least-once; normal mode exactly-once);
   - on-device destructive validation was not performed in CI and is deferred to the staged tester
     program; device/tester gates remain pending per `TESTER_GUIDE.md` (D9/D14/OPEN-2);
   - **no parallel wipe scheduling is included** in v4.1.0 (deferred to the next release per owner
     direction: external-file cleanup alongside a slow full-reset attempt, own data/cache last);
   - `v4.0.1` is a historical pre-release and remains unchanged/superseded by v4.1.0; `v4.0.0` is
     OUTDATED (do not use its binaries).
6. Do not modify or delete any `v4.0.1` tag, release, or asset. After publication download all four
   `v4.1.0` assets into a temporary directory outside the repository, verify their SHA-256 values
   and structure, and record release id/URL/tag commit/asset names+sizes+SHA-256 in the evidence
   section below (then commit documentation evidence on `mod`).

## 4. Tester builds and device testing

Follow [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and report with
[`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md).

- **Track A — non-sacrificial hardware, debug build (`Wasted-v4.1.0-debug.apk`):** default Debug
  Mode ON blocks wipe paths. Use only for non-destructive checks: install/upgrade, UI,
  tile/protection status, trigger delivery blocked by Debug Mode (including pre-unlock/direct-boot
  checks where safe), startup/unlock reconciliation warning, **E1/E2 setup guide (Device Owner card
  first even before Shizuku, advisory note, details, no prompts)**, **Italian localization (set
  device language to Italiano; verify safety timeout/partial honest wording)**, P2P pairing and
  blocked reset flow, remote enrollment/sync/blocked commands where configured, lifecycle/ANR/
  duplicate-trigger checks. Keep Debug Mode ON; never toggle it OFF on a primary device; do not
  perform final Device Owner provisioning on a primary device.
- **Track B — sacrificial hardware, release build (`Wasted-v4.1.0.apk`) or approved destructive
  debug checks:** default Debug Mode OFF makes it armed. Provide only to testers using sacrificial
  hardware with no personal data/accounts/SIM, explicit owner consent, and a documented test plan.
  Include the E1/E2 setup guide Device Owner transition (setup-needed -> READY after provisioning;
  Shizuku not needed for the wipe on Android 14+), Italian locale, and review-6/F21 managed-profile/
  clean-owner checks when Shizuku is ready. Never run destructive wipe checks on primary devices or
  in CI.
- Suggested device matrix (when testers run it): Android 7–16 (API 24–36), clean install vs upgrade
  from v4.0.0/v4.0.1 with the same signing key, Device Owner / legacy Device Admin / Dhizuku / root
  / Shizuku / manual-only privilege combinations, Local triggers / P2P paired command / Remote
  `force_reset` (including server-unavailable behavior and accepted direct-boot repeat behavior
  D13), provisioning/restore, hidden API/Device Owner and Dhizuku binder paths on API 28–36 (F8),
  hanging-backend timeout/budget behavior (F7), timeout/partial ACK and remote event wording
  (including mixed timeout + best-effort N-1 and remote BestEffort timeout N-2), sequential
  duplicate local triggers including the first-finish/second-start boundary (R-2/D15), manual
  storage API 29+ scoped storage, startup/unlock Debug Mode reconciliation and corrupt-store
  fail-closed behavior, E1/E2 environment/setup-guide states (AOSP hex managed profiles, clean
  no-owner via `dpm list-owners`, P2P refresh cancellation), and Italian localization smoke checks.
  Record device/OS/privilege/outcome and sanitized logs; do not attach secrets or personal data.
- Updating over an existing Wasted v3.0.0/v4.0.0/v4.0.1 install requires the **same signing key**.
  If the existing install used a different key, Android rejects the update; uninstall first and
  clean install (which removes local app data and ownership/enrollment state as applicable).

## 5. Rollback / withdrawal

- If a release is defective, mark the GitHub Release as pre-release or add a withdrawal notice; do
  not silently replace the APK under the same version/checksum.
- No database rollback is needed for 4.1.0 (no SQL changes). Reinstalling the previous APK requires
  the same signing key; local debug mode and app state remain local.
- Signing keys and `keystore.properties` must never be committed or attached to releases.

## 6. Checklist summary

Prepared in the repository (2026-12-31):

- [x] Review-7 **GO** on `4144bb1` (E1+E2+F21+F22; 589 JVM tests / 61 suites, 1024 localization
      keys, 94 web tests); review-6 findings verified/closed; Low-1/Low-2 fixed; Info-1/Info-2/
      Info-3 documented non-blocking.
- [x] `versionCode 47` / `versionName 4.1.0` in `app/build.gradle`; web metadata version 4.1.0.
- [x] `CHANGELOG.md` section `WastedFork v4.1.0 - December 31, 2026` (E1/E2/F21/F22, review-7 GO,
      Low-1/Low-2, D10–D16, accepted limitations, upgrade notes, parallel not included); historical
      v4.0.1/v4.0.0 sections retained.
- [x] This release runbook rewritten for v4.1.0/versionCode 47 (expected 589/61, web 94/94, SQL
      unchanged, signing/tag/publication checklist, tester builds, historical v4.0.1/v4.0.0
      artifacts) and tester guidance aligned.
- [x] User-facing README updated with v4.1.0 pre-release status, E1/E2/F21/F22 + Italian UI
      highlights, app-only SQL note; `v4.0.1` historical/unchanged, `v4.0.0` OUTDATED/SUPERSEDED.
- [x] Local non-destructive verification: JVM 589/61 (0 failures/errors/skipped), web 94/94,
      `assembleDebug` (`Wasted-v4.1.0-debug.apk`, 25,717,467 bytes, SHA-256 `9051a925...`),
      `assembleRelease`, signed `assembleSignedRelease` (`Wasted-v4.1.0.apk`, 21,443,720 bytes,
      SHA-256 `070eda2c...`); `apksigner`/`aapt2` verification (release cert `ed9953ed...`, package
      `me.lucky.wasted`, versionCode 47/versionName 4.1.0; debug cert `0e52cc24...`,
      `application-debuggable`), `.sha256` files generated next to APKs; generated assets inspected
      and restored; signing files stayed gitignored.
- [x] Release preparation commit `5713df8` (`release: prepare v4.1.0`) pushed to `origin/mod`;
      Android CI run `52927902588` + wrapper validation run `52927902499` green; annotated tag
      `v4.1.0` (object `e15f8695...`) pushed on the verified commit; tag wrapper validation run
      `52929013210` green (Android CI is branch-scoped to `mod` and did not run on the tag);
      GitHub pre-release id `505090452` published with signed release + debug APKs and `.sha256`
      files; all four downloaded assets re-hashed and matched; historical `v4.0.1`
      tag/release/assets unchanged; `v4.0.0` OUTDATED.
- [ ] Tester coverage/sign-off recorded per `TESTER_GUIDE.md` and project owner approves stable
      promotion (D9/D14/OPEN-2); `v4.1.0` remains a pre-release until then.

### Release evidence

- Review-7 GO (`evidence/review-7.md`, local gitignored) on `4144bb1` (F21 + F22; docs `e453484`);
  previous review/batch evidence in [`REVIEWS.md`](REVIEWS.md) and `ROADMAP.md`.
- F22 commit `4144bb1` passed Android CI run `52925093964` and wrapper validation run
  `52925093981`; docs commit `e453484` passed Android CI `52925168430` and wrapper `52925168451`.
- Local non-destructive gates (2026-12-31, portable toolchain JDK 17.0.21.1, Android SDK platform 36
  + build-tools 36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0; no device/emulator/ADB/DPM/TRIM/wipe):
  `testDebugUnitTest` **589 tests / 61 suites**, 0 failures/errors/skipped (61 XML suites);
  web **94/94**; `assembleDebug`, `assembleRelease`, `assembleSignedRelease` pass; generated assets
  inspected and restored; signing files stayed gitignored.
  - `Wasted-v4.1.0.apk`: 21,443,720 bytes; SHA-256
    `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`;
    `apksigner verify --verbose --print-certs` **Verifies** (v2, RSA 4096, DN
    `CN=Lateo Software, OU=Lateo, O=Lateo, L=Unknown, ST=Unknown, C=Unknown`, cert SHA-256
    `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`); `aapt2 dump badging`:
    package `me.lucky.wasted`, versionCode 47, versionName 4.1.0.
  - `Wasted-v4.1.0-debug.apk`: 25,717,467 bytes; SHA-256
    `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`; `apksigner` **Verifies**
    (v2, Android debug certificate `CN=Android Debug`, cert SHA-256
    `0e52cc24e025cefc841285457ebc78b41e55a73e79937aaab992aef10328941a`); `aapt2` confirms package
    `me.lucky.wasted`, versionCode 47, versionName 4.1.0, `application-debuggable`.
  - `.sha256` files `Wasted-v4.1.0.apk.sha256` (84 bytes) and `Wasted-v4.1.0-debug.apk.sha256`
    (90 bytes) created next to the APKs with the standard `<hex>  <filename>` content.
- **Release preparation commit/CI/tag/publication (2026-12-31):**
  - Release preparation commit `5713df8096793eced7ca62135de6701dba2b4ca2`
    (`release: prepare v4.1.0`) pushed to `origin/mod`. Android CI run
    [`52927902588`](https://github.com/lateo-im/WastedFork/actions/runs/52927902588) **PASS**
    (web tests 94/94, JVM tests 589/61, `assembleDebug`, unsigned `assembleRelease`); wrapper
    validation run [`52927902499`](https://github.com/lateo-im/WastedFork/actions/runs/52927902499)
    **PASS**.
  - Annotated tag `v4.1.0` object `e15f86952eaae837586d370fc69f079684b54d6a` → commit
    `5713df8096793eced7ca62135de6701dba2b4ca2`, pushed to `origin`. Tag wrapper validation run
    [`52929013210`](https://github.com/lateo-im/WastedFork/actions/runs/52929013210) **PASS**
    (Android CI is branch-scoped to `mod`, so no separate Android CI run is created for a tag).
  - GitHub pre-release [`WastedFork v4.1.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0)
    (GitHub release id `505090452`, `tag_name=v4.1.0`, `target_commitish=5713df8...`,
    `prerelease=true`, `draft=false`, release notes length 6859 chars containing SQL/review-7/
    parallel/v4.0.1 notes) published with four assets:

| Asset | Size (bytes) | SHA-256 | GitHub asset digest (API) |
| --- | --- | --- | --- |
| `Wasted-v4.1.0.apk` | 21,443,720 | `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980` | `sha256:070eda2c...f928a980` (match) |
| `Wasted-v4.1.0.apk.sha256` | 84 | `be8e1f302ac315a81a47c096c4528f904ad48c318ed07c241381a66188acd4ec` (asset file bytes) | `sha256:be8e1f30...88acd4ec` (match) |
| `Wasted-v4.1.0-debug.apk` | 25,717,467 | `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85` | `sha256:9051a925...dbccb85` (match) |
| `Wasted-v4.1.0-debug.apk.sha256` | 90 | `9b021e79c287ce7fb27dc8e44fd5b6adc0c05a70a04395b1c87a44fe2ba920fb` (asset file bytes) | `sha256:9b021e79...fe2ba920fb` (match) |

  - Downloaded all four assets from
    `https://github.com/lateo-im/WastedFork/releases/download/v4.1.0/<name>` into
    `C:\Users\Daniele\AppData\Local\Temp\opencode\wastedfork-v4.1.0-download-check` (outside the
    repo): downloaded APK SHA-256s matched the local signed/debug builds and API digests; `.sha256`
    file contents matched `<hex>  <filename>` for each APK; `apksigner verify --verbose --print-certs`
    on downloaded release APK confirmed v2/RSA 4096/cert SHA-256
    `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`; `aapt2 dump badging` confirmed
    package `me.lucky.wasted`, versionCode 47, versionName 4.1.0; downloaded debug APK verified with
    Android debug certificate `0e52cc24...`, `application-debuggable`, same package/version.
- **Documentation evidence commit:** `1e96d128d15ac4b3a052f724ccfa7197fa7bb7ef`
  (`docs: record v4.1.0 release publication and CI evidence`) pushed to `origin/mod`; Android CI
  run [`52930723626`](https://github.com/lateo-im/WastedFork/actions/runs/52930723626) **PASS**
  and wrapper validation run
  [`52930723594`](https://github.com/lateo-im/WastedFork/actions/runs/52930723594) **PASS**.
  No further version changes were made after the release preparation commit.
- `v4.0.1` historical tag/release/assets were not modified: tag `v4.0.1` object `1b92e121...` →
  `57f8e11`, release id `502859755`, `prerelease=true`, four assets with unchanged SHA-256 digests
  (`Wasted-v4.0.1.apk` `205ca6af...`, debug `7734a7d8...`, `.sha256` files). `v4.0.0` release id
  `501444385` remains OUTDATED with unchanged assets. `upstream` remote untouched.

### Historical v4.0.1 artifacts (PUBLISHED pre-release — historical, unchanged)

The previous [`v4.0.1`](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1) pre-release was
published 2026-12-29 (`versionCode 46`, `versionName 4.0.1`, tag `v4.0.1` at
`57f8e1188f13c9407282864df2dbe1f3e99bdd15`; release preparation commit `b058487` =
`b0584879ec76da09cdcfefdb6e19ff6bce0103fd`; GitHub release id `502859755`, `prerelease=true`,
`draft=false`). It remains historical and **unchanged**; `v4.1.0` supersedes it as the new
pre-release. Its four assets:

| Asset | Size (bytes) | SHA-256 |
| --- | --- | --- |
| `Wasted-v4.0.1.apk` | 20,814,592 | `205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a` |
| `Wasted-v4.0.1.apk.sha256` | 85 | `5caeb46f972241af40e0ddf9a35604117bc936e2a4c08aa4879fcae6a7e9f27b` |
| `Wasted-v4.0.1-debug.apk` | 25,055,485 | `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7` |
| `Wasted-v4.0.1-debug.apk.sha256` | 91 | `e2c34d7cae40e5350c90edf2a406d27361bcf1af91ef8f2c49a2cd491d5bb8f6` |

Signer certificate SHA-256: `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`
(same release key as v4.0.0 and v4.1.0). The v4.0.1 assets, tag, and release page must not be
modified or deleted. Review-5 GO closed F20 (507 JVM tests / 54 suites at publication).

### Historical v4.0.0 artifacts (OUTDATED — do not use)

The older [`v4.0.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.0) pre-release
(`versionCode 45`, `versionName 4.0.0`, tag `v4.0.0` at
`61c8f51cd7abbd38fcbf0a30e4b1c8f086080f89`, GitHub release id `501444385`) is historical and
**OUTDATED**: its binaries predate F1–F16. Its recorded artifacts were
`Wasted-v4.0.0.apk` (20,748,416 bytes; SHA-256
`73b026afdef31827fc45403a18cd022b025d0b218a369d3e39af9ac03270f777`) and
`Wasted-v4.0.0-debug.apk` (24,956,549 bytes; SHA-256
`bdfe6d502d58f79cff83d25791f72c6a4b12a312f577f20386fded49e5ae928c`, Android debug certificate).
Do not use those APKs for testing or installation.
