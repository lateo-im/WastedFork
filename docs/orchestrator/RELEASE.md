# Release Runbook — WastedFork 4.0.1

## Release identity

| Field | Value |
| --- | --- |
| App version / versionCode | `4.0.1` / `46` |
| Branch | `mod` |
| Release type | App-only (orchestrator A–D plus post-review hardening F1–F20-fix2). Database schema is unchanged. |
| Database / SQL release | `3.0.0`, schema version `1`; no migrations, no update bundle, no dashboard redeploy |
| Package / SDK | `me.lucky.wasted`; minSdk 24, compile/target SDK 36 |
| License | GPL-3.0 |
| Status | **Pre-release published 2026-12-29.** Review-5 returned **GO** on `72c4c87` closing F20; signed release + debug APKs and checksums attached to the v4.0.1 pre-release; awaiting owner approval and tester coverage/sign-off for stable promotion (D9/D14/OPEN-2). `v4.0.0` is historical/OUTDATED/SUPERSEDED. |
| Tag / commit | `v4.0.1` → `57f8e1188f13c9407282864df2dbe1f3e99bdd15` (release preparation commit `b058487` = `b0584879ec76da09cdcfefdb6e19ff6bce0103fd`) |
| Signed APK SHA-256 | `205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a` (20,814,592 bytes; `Wasted-v4.0.1.apk`) |
| Signer certificate SHA-256 | `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5` (confirmed same release key as v4.0.0; RSA 4096; APK Signature Scheme v2) |
| Debug APK SHA-256 | `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7` (25,055,485 bytes; `Wasted-v4.0.1-debug.apk`) |
| Debug certificate | Android debug certificate (`CN=Android Debug`, SHA-256 `0e52cc24e025cefc841285457ebc78b41e55a73e79937aaab992aef10328941a`), not the release key |

> **PRE-RELEASE PUBLISHED (2026-12-29):** [`WastedFork v4.0.1`](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1)
> (`versionCode 46`, `versionName 4.0.1`, tag `v4.0.1` at `57f8e11`) is published as a pre-release
> with `Wasted-v4.0.1.apk` (signed release, SHA-256 `205ca6af...`, signer certificate SHA-256
> `ed9953ed...`), `Wasted-v4.0.1-debug.apk` (SHA-256 `7734a7d8...`), and both `.sha256` files. The
> final F20 verification review (review-5) returned **GO** on `72c4c87` — N-1–N-3 verified,
> R-1–R-5 and NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low finding, Info-1–Info-3 received.
> `assembleSignedRelease` succeeded; `apksigner` verified the APK with the same release certificate
> as v4.0.0; `aapt2` confirmed package `me.lucky.wasted`, `versionCode=46`, `versionName=4.0.1`; both
> downloaded release assets matched their SHA-256 values. The historical **v4.0.0** pre-release is
> **OUTDATED/SUPERSEDED** (its binaries predate F1–F16) — do not use its APKs for testing or
> installation. Stable promotion remains gated by project-owner approval and tester coverage/sign-off
> (D9/D14/OPEN-2). The signing keystore and `keystore.properties` remain gitignored and were not
> committed or attached to the release.

## Next feature release (E1 + E2 + F21 + F22) — not yet released

This runbook remains the published `v4.0.1` runbook. The `mod` branch after `v4.0.1` contains
unreleased E1 environment capability verification, E2 in-app setup guide UI, review-6 fixes F21
(D16) and F22 Italian localization; version metadata is still `4.0.1` / `46` and no tag/release has
been created for them. Current source local gates after F21 + F22: **589 JVM tests / 61 suites**,
94 web tests, `assembleDebug`, unsigned `assembleRelease`; `Wasted-v4.0.1-debug.apk` does **not**
contain E1/E2/F21/F22, so E1/E2/F22 tester checks require an unpublished debug build from the
current commit.

Before preparing the next feature release (version number/versionCode to be decided with the
owner, e.g. `4.1.0` / `47`):

1. Review-6 (`evidence/review-6.md`, local gitignored) returned **NO-GO** on `7872d61`; F21 fixes
   R6-H1/M1/M2/L1/L2 + Info-1..4; F22 adds Italian localization. Obtain an independent **review/
   re-verification GO** of E1 + E2 + F21 + F22 and update `REVIEWS.md`/`ROADMAP.md`/`VERIFICATION.md`
   with commit/CI evidence.
2. Bump `versionCode`/`versionName` in `app/build.gradle` and web metadata
   (`web/package.json`, `web/env-config.mjs`) only after that GO; update `CHANGELOG.md` (move
   Unreleased entries into the release section), `README.md`, `AGENTS.md`, `TESTER_GUIDE.md`,
   `VERIFICATION.md`, `ROADMAP.md`, `REVIEWS.md` and this runbook (test counts, tag/commit, status).
3. Keep `v4.0.1` tag/release/assets unchanged; publish the next feature release as a new
   pre-release with signed release + debug APKs and `.sha256` files, preserving tester/stable gates
   (D9/D14/OPEN-2). Do not reuse or overwrite `v4.0.1` artifacts.
4. The owner's next-release parallel direction (ordered full-reset attempts with possible
   external-file cleanup overlap while own data/cache remains last) is recorded in `ROADMAP.md`
   as a future enhancement; it is not part of the E1/E2/F21/F22 release.

## What ships

- **Signed release APK (published):** [`Wasted-v4.0.1.apk`](https://github.com/lateo-im/WastedFork/releases/download/v4.0.1/Wasted-v4.0.1.apk),
  with [`Wasted-v4.0.1.apk.sha256`](https://github.com/lateo-im/WastedFork/releases/download/v4.0.1/Wasted-v4.0.1.apk.sha256).
  Debug Mode defaults **OFF**, i.e. wipe paths armed on a fresh install — **this is the build that
  can really wipe**.
- **Debug APK for tester checks (published):** [`Wasted-v4.0.1-debug.apk`](https://github.com/lateo-im/WastedFork/releases/download/v4.0.1/Wasted-v4.0.1-debug.apk),
  with [`Wasted-v4.0.1-debug.apk.sha256`](https://github.com/lateo-im/WastedFork/releases/download/v4.0.1/Wasted-v4.0.1-debug.apk.sha256).
  Debug Mode defaults **ON**, so wipe paths are blocked unless explicitly disabled; attached
  alongside the signed APK for testers who want to exercise triggers, UI, provisioning, pairing,
  and remote flows without destructive wipes. Debug Mode remains a runtime switch and can be
  disabled with a danger confirmation; keep it ON for non-destructive testing.
- Source for the release: tag `v4.0.1` at `57f8e1188f13c9407282864df2dbe1f3e99bdd15`.
- **No database update and no dashboard redeploy:** SQL remains release 3.0.0 / schema 1. Existing
  self-hosted Supabase projects stay compatible without running SQL. `web/package.json` and
  `web/env-config.mjs` only advance the dashboard version metadata to 4.0.1.

Release highlights, all post-review hardening fixes (F1–F20-fix2), owner decisions D10–D15, accepted
limitations, and upgrade warnings live in [`../../CHANGELOG.md`](../../CHANGELOG.md)
(`WastedFork v4.0.1` section). Review findings and dispositions are in
[`REVIEWS.md`](REVIEWS.md); decisions are in [`DECISIONS.md`](DECISIONS.md).

## 1. Preconditions

- [ ] Clean `mod` worktree at the release commit; `git status --short --branch` shows no local
      changes and the upstream `mod` commit history is intact.
- [ ] CI green on the release commit (web tests, JVM unit tests, debug APK, unsigned release APK,
      Gradle wrapper validation).
- [ ] JDK 17+, Android SDK platform 36 + build tools, Node.js >= 20, pnpm 12.18.0 (or `NODE_BIN` /
      `PNPM_BIN`).
- [ ] Signing inputs exist locally and are gitignored: `keystore.properties` copied from
      `keystore.properties.example` and the keystore file it points to. Never commit either file.
- [ ] Release owner has decided whether testers have validated the build yet, and whether the GitHub
      Release should be marked **pre-release** until they do.

## 2. Verify and build

Run from the repository root (`gradlew.bat` on Windows):

```bash
git pull --ff-only
./gradlew testDebugUnitTest --no-daemon --console=plain
./gradlew assembleDebug --no-daemon --console=plain
cd web && pnpm test && cd ..
./gradlew assembleRelease --no-daemon --console=plain
./gradlew assembleSignedRelease --no-daemon --console=plain
```

Expected:

- JVM suite for **v4.0.1**: **507 tests**, 0 failures/errors/skipped (**54 suites**). Web suite:
  **94 tests**, 0 failures. (Review-5 statically counted 506/54 at `72c4c87`; the Info-3
  non-timeout `BestEffort` regression test raises the suite to 507/54.) The unreleased post-v4.0.1
  source after E1/E2/F21/F22 is **589 JVM tests / 61 suites**; it does not change these v4.0.1
  artifacts. Use the next-feature-release section above before bumping/tagging.
- Debug APK: `app/build/outputs/apk/debug/Wasted-v4.0.1-debug.apk`.
- Unsigned release APK (no `keystore.properties`): `app/build/outputs/apk/release/Wasted-v4.0.1-unsigned.apk`.
  This exists only for build verification and **must not be published**.
- Signed release APK (with `keystore.properties` + keystore):
  `app/build/outputs/apk/release/Wasted-v4.0.1.apk`. `assembleSignedRelease` runs
  `verifyReleaseSigning` first and fails closed if any signing input is missing.

Build tasks regenerate tracked dashboard/SQL assets in place. For this app-only release no new SQL
release folder or generated SQL change is intended: inspect `git status --short` afterwards and
revert incidental regenerated asset changes (as done for Milestones A–D and the v4.0.1 preparation)
so the release commit does not carry unrelated legacy SQL/template churn. The APK itself always
packages regenerated assets.

### Signing verification

```bash
# Locate apksigner in the Android SDK build-tools, then:
apksigner verify --verbose --print-certs \
  app/build/outputs/apk/release/Wasted-v4.0.1.apk
```

- [ ] APK verifies as signed (not `-unsigned`).
- [ ] Certificate SHA-256 matches the release keystore's expected certificate (same release key as
      v4.0.0, expected fingerprint
      `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`; verify and record the
      confirmed value in the release notes/evidence).
- [ ] `versionName=4.0.1` / `versionCode=46` observed via `apksigner`/`aapt2 dump badging` or the
      Android installer app info; package `me.lucky.wasted`.
- [ ] SHA-256 checksum of `Wasted-v4.0.1.apk` recorded for the release notes.
- [ ] Debug APK verified as debug-signed (`CN=Android Debug`, not the release key),
      `application-debuggable`, same package/version; SHA-256 checksum of
      `Wasted-v4.0.1-debug.apk` recorded.

## 3. Tag and GitHub Release

Only after the signed APK is verified and the owner approves publication:

1. Create and push the tag: `git tag -a v4.0.1 -m "WastedFork v4.0.1"` and
   `git push origin v4.0.1`. Do not move or rewrite a published tag.
2. Create a GitHub Release titled **WastedFork v4.0.1** targeting the tag (do not attach the unsigned
   APK).
3. Attach `Wasted-v4.0.1.apk` and its SHA-256 checksum; include the signing certificate fingerprint
   and the relevant `CHANGELOG.md` section. Attach `Wasted-v4.0.1-debug.apk` and its `.sha256`
   checksum for non-destructive tester checks.
4. State clearly in the release notes:
   - app-only release: no Supabase SQL/database update; SQL stays at 3.0.0 / schema 1; no dashboard
     redeploy is required;
   - independent review-5 returned GO on `72c4c87` closing F20 (N-1–N-3 verified, R-1–R-5 and
     NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low findings); all post-review hardening
     F1–F20-fix2 and owner decisions D10–D15 are included;
   - debug builds default Debug Mode **ON** (safe smoke testing), release builds default **OFF**
     (armed); explicit saved settings win; corrupt/unreadable settings fail closed; enabling Remote
     Management locally still forces Debug Mode **ON**;
   - P2P reset from a paired/authenticated peer no longer asks for local confirmation and the ACK is
     best-effort with honest partial/timeout wording; remote `force_reset` is journal-authoritative
     as described in the CHANGELOG; duplicate local triggers are accepted and queued sequentially
     (D15);
   - accepted limitations: D10 (DPS mirror/no mandatory protected storage) and D13 (direct-boot
     `force_reset` at-least-once; normal mode exactly-once);
   - on-device destructive validation was not performed in CI and is deferred to the staged tester
     program; no parallel wipe scheduling is included in v4.0.1.
5. Mark the Release **pre-release** if tester validation is still pending; promote only when the
   project owner approves stable promotion and tester coverage/sign-off (D9/D14/OPEN-2). Meanwhile
   mark the historical `v4.0.0` release as historical/**OUTDATED** (its binaries predate F1–F16; do
   not use them for testing/installation).

## 4. Tester builds and device testing

Follow [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and report with
[`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md).

- **Track A — non-sacrificial hardware, debug build (`Wasted-v4.0.1-debug.apk`):** default Debug
  Mode ON blocks wipe paths. Use only for non-destructive smoke checks: install/upgrade, UI,
  tile/protection status, trigger delivery blocked by Debug Mode (including pre-unlock/direct-boot
  checks where safe), startup/unlock reconciliation warning, P2P pairing and blocked reset flow,
  remote enrollment/sync/blocked commands where configured, lifecycle/ANR/duplicate-trigger checks.
  Keep Debug Mode ON; never toggle it OFF on a primary device; do not perform final Device Owner
  provisioning on a primary device.
- **Track B — sacrificial hardware, release build (`Wasted-v4.0.1.apk`) or approved destructive
  debug checks:** default Debug Mode OFF makes it armed. Provide only to testers using sacrificial
  hardware with no personal data/accounts/SIM, explicit owner consent, and a documented test plan.
  Never run destructive wipe checks on primary devices or in CI.
- Suggested device matrix (when testers run it): Android 7–16 (API 24–36), clean install vs upgrade
  from v4.0.0 with the same signing key, Device Owner / legacy Device Admin / Dhizuku / root /
  Shizuku / manual-only privilege combinations, Local triggers / P2P paired command / Remote
  `force_reset` (including server-unavailable behavior and accepted direct-boot repeat behavior
  D13), provisioning/restore, hidden API/Device Owner and Dhizuku binder paths on API 28–36 (F8),
  hanging-backend timeout/budget behavior (F7), timeout/partial ACK and remote event wording
  (including mixed timeout + best-effort N-1 and remote BestEffort timeout N-2), sequential duplicate
  local triggers including the first-finish/second-start boundary (R-2/D15), manual storage API 29+
  scoped storage, startup/unlock Debug Mode reconciliation and corrupt-store fail-closed behavior.
  Record device/OS/privilege/outcome and sanitized logs; do not attach secrets or personal data.
- Updating over an existing Wasted v3.0.0 or v4.0.0 install requires the **same signing key**. If
  the existing install used a different key, Android rejects the update; uninstall first and clean
  install (which removes local app data and ownership/enrollment state as applicable).

## 5. Rollback / withdrawal

- If a release is defective, mark the GitHub Release as pre-release or add a withdrawal notice; do
  not silently replace the APK under the same version/checksum.
- No database rollback is needed for 4.0.1 (no SQL changes). Reinstalling the previous APK requires
  the same signing key; local debug mode and app state remain local.
- Signing keys and `keystore.properties` must never be committed or attached to releases.

## 6. Checklist summary

Prepared in the repository (2026-12-29):

- [x] Review-5 **GO** on `72c4c87`; F20 verification gate closed (N-1–N-3 verified, R-1–R-5 and
      NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low findings; Info-1–Info-3 received).
- [x] `versionCode 46` / `versionName 4.0.1` in `app/build.gradle`; web metadata version 4.0.1.
- [x] `CHANGELOG.md` entry for `WastedFork v4.0.1` (post-review hardening F1–F20-fix2, D10–D15,
      Info notes, accepted limitations, tester gate, upgrade notes).
- [x] This release runbook (rewritten for v4.0.1/versionCode 46; Info-1 current test count 507/54)
      and tester guidance.
- [x] User-facing README updated with v4.0.1 pre-release status, hardening summary, and app-only SQL
      note; historical v4.0.0 marked OUTDATED/SUPERSEDED.
- [x] Local non-destructive verification: JVM 507/507 tests (54 suites), web 94/94, `assembleDebug`
      (`Wasted-v4.0.1-debug.apk`), unsigned `assembleRelease` (`Wasted-v4.0.1-unsigned.apk`);
      generated assets inspected and restored. Release preparation commit `b058487` passed Android CI
      run `52585823880` and wrapper validation run `52585823832` (see evidence below).
- [x] Signed APK built and verified: `Wasted-v4.0.1.apk` (SHA-256 `205ca6c0...`), `apksigner`/`aapt2`
      checks passed, certificate SHA-256 `ed9953ed...` confirmed; debug APK `Wasted-v4.0.1-debug.apk`
      (SHA-256 `7734a7d8...`) verified; signing files stayed gitignored and were never committed.
- [x] Tag `v4.0.1` pushed at `57f8e11` and [GitHub pre-release](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1)
      published with signed APK + `.sha256`, debug APK + `.sha256`; historical `v4.0.0` marked
      OUTDATED/SUPERSEDED on its release page; downloaded assets matched their SHA-256 values.
- [ ] Tester coverage/sign-off recorded per `TESTER_GUIDE.md` and project owner approves stable
      promotion (D9/D14/OPEN-2); `v4.0.1` remains a pre-release until then.

### Release evidence

- Review-5 GO (`evidence/review-5.md`, local gitignored) on `72c4c87`; previous batch evidence in
  [`REVIEWS.md`](REVIEWS.md) and `ROADMAP.md`.
- Release preparation commit `b058487` (`b0584879ec76da09cdcfefdb6e19ff6bce0103fd`,
  "release: prepare v4.0.1 post-review hardening") and docs evidence commit `57f8e11`
  (`57f8e1188f13c9407282864df2dbe1f3e99bdd15`, tagged `v4.0.1`) pushed to `origin/mod`.
- [Android CI run 52585823880](https://github.com/lateo-im/WastedFork/actions/runs/52585823880) on
  `b058487`: **PASS** (web tests, JVM tests 507/507, `assembleDebug`, unsigned `assembleRelease`).
- [Wrapper validation run 52585823832](https://github.com/lateo-im/WastedFork/actions/runs/52585823832)
  on `b058487`: **PASS** (Validate Gradle Wrapper).
- Tag commit `57f8e11`: [Android CI run 52587512879](https://github.com/lateo-im/WastedFork/actions/runs/52587512879)
  and [wrapper validation run 52587512901](https://github.com/lateo-im/WastedFork/actions/runs/52587512901)
  **PASS**.
- `assembleSignedRelease` **PASS** with the local keystore (gitignored, never committed/uploaded);
  `apksigner verify --verbose --print-certs` **Verifies** on `Wasted-v4.0.1.apk` (APK Signature
  Scheme v2, RSA 4096, certificate DN `CN=Lateo Software, OU=Lateo, O=Lateo, L=Unknown, ST=Unknown,
  C=Unknown`, SHA-256 `ed9953ed...`); `aapt2` confirmed `me.lucky.wasted`, `versionCode=46`,
  `versionName=4.0.1`. Debug APK `Wasted-v4.0.1-debug.apk` verified with `CN=Android Debug` and
  `application-debuggable`.
- GitHub pre-release [`WastedFork v4.0.1`](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1)
  (`prerelease=true`, `draft=false`, release id `502859755`) published with four assets:
  `Wasted-v4.0.1.apk` (20,814,592 bytes; SHA-256 `205ca6af...`), `Wasted-v4.0.1-debug.apk`
  (25,055,485 bytes; SHA-256 `7734a7d8...`), and both `.sha256` files. Downloaded assets were
  re-hashed and matched. Historical `v4.0.0` release page was updated with a SUPERSEDED pointer to
  `v4.0.1` and remains OUTDATED; no stable promotion occurred.

### Historical v4.0.0 artifacts (OUTDATED — do not use)

The previous [`v4.0.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.0) pre-release
(`versionCode 45`, tag `v4.0.0` at `61c8f51cd7abbd38fcbf0a30e4b1c8f086080f89`) is historical and
**OUTDATED**: its binaries predate F1–F16. Its recorded artifacts were
`Wasted-v4.0.0.apk` (SHA-256 `73b026afdef31827fc45403a18cd022b025d0b218a369d3e39af9ac03270f777`)
and `Wasted-v4.0.0-debug.apk` (SHA-256
`bdfe6d502d58f79cff83d25791f72c6a4b12a312f577f20386fded49e5ae928c`, Android debug certificate).
Do not use those APKs for testing or installation.
