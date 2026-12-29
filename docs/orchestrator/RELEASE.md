# Release Runbook — WastedFork 4.0.0

## Release identity

| Field | Value |
| --- | --- |
| App version / versionCode | `4.0.0` / `45` |
| Branch | `mod` |
| Release type | App-only (orchestrator A–D). Database schema is unchanged. |
| Database / SQL release | `3.0.0`, schema version `1`; no migrations, no update bundle, no dashboard redeploy |
| Package / SDK | `me.lucky.wasted`; minSdk 24, compile/target SDK 36 |
| License | GPL-3.0 |
| Status | **OUTDATED pre-release (marked 2026-12-29). Do not use v4.0.0 APKs for testing/installation. Review-2, review-3 (R-1–R-5 fixed in F20-fix) and review-4 (N-1–N-3 fixed in F20-fix2) returned NO-GO for freezing v4.0.1; F17–F19, F18-corr, F20-fix and F20-fix2 complete, F20 verification gate pending** |
| Tag / commit | `v4.0.0` → `61c8f51cd7abbd38fcbf0a30e4b1c8f086080f89` |
| Signed APK SHA-256 | `73b026afdef31827fc45403a18cd022b025d0b218a369d3e39af9ac03270f777` (20,748,416 bytes) |
| Signer certificate SHA-256 | `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5` |
| Debug APK SHA-256 | `bdfe6d502d58f79cff83d25791f72c6a4b12a312f577f20386fded49e5ae928c` (24,956,549 bytes) |
| Debug certificate | Android debug certificate (`CN=Android Debug`), not the release key |

> **OUTDATED PRE-RELEASE (2026-12-29):** the published v4.0.0 APKs predate the F1–F16 fixes, and
> successive independent reviews returned **NO-GO** for freezing v4.0.1: review-2 (NEW-01–NEW-08),
> review-3 (R-1–R-5 fixed in F20-fix) and review-4 (N-1–N-3 fixed in F20-fix2; see `REVIEWS.md` and
> `ROADMAP.md` F17–F20). F17–F19, F18-corr, F20-fix and F20-fix2 are complete; the F20 independent
> verification gate remains pending. The GitHub release page is marked OUTDATED; do not use those
> binaries for testing or installation. This runbook will be updated for the refreshed `v4.0.1`
> pre-release only after the F20 verification gate; F20-fix2 performs no version bump, signing,
> tag, or release.

4.0.0 is a major bump because wipe orchestration, P2P reset handling, remote `force_reset`
semantics, and Debug Mode defaults (release builds start armed) are behavior changes; see the README
comparison table and `CHANGELOG.md`. It remains an app-only release with no database changes.

**Published artifact:** [WastedFork v4.0.0 pre-release](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.0).

- Signed APK: [Wasted-v4.0.0.apk](https://github.com/lateo-im/WastedFork/releases/download/v4.0.0/Wasted-v4.0.0.apk),
  with attached [Wasted-v4.0.0.apk.sha256](https://github.com/lateo-im/WastedFork/releases/download/v4.0.0/Wasted-v4.0.0.apk.sha256).
  This is the build that can really wipe: Debug Mode defaults **OFF** (armed).
- Tester debug APK: [Wasted-v4.0.0-debug.apk](https://github.com/lateo-im/WastedFork/releases/download/v4.0.0/Wasted-v4.0.0-debug.apk),
  with attached [Wasted-v4.0.0-debug.apk.sha256](https://github.com/lateo-im/WastedFork/releases/download/v4.0.0/Wasted-v4.0.0-debug.apk.sha256).
  Debug Mode defaults **ON** (wipe paths blocked); debuggable and signed with the Android debug
  certificate. Debug Mode can still be disabled manually with a danger confirmation.
- `assembleSignedRelease` succeeded; `apksigner verify --verbose --print-certs` passed (APK Signature
  Scheme v2; RSA 4096; certificate DN `CN=Lateo Software, OU=Lateo, O=Lateo, L=Unknown, ST=Unknown, C=Unknown`);
  `aapt2` confirmed `me.lucky.wasted`, `versionCode=45`, `versionName=4.0.0`; the downloaded release
  asset's SHA-256 matches the value above.
- `assembleDebug` succeeded; `apksigner` confirms the Android debug certificate; `aapt2` confirms
  `application-debuggable` and the same package/version; the downloaded debug asset's SHA-256
  matches the value above.
- CI on `61c8f51`: [Android CI run 52336371600](https://github.com/lateo-im/WastedFork/actions/runs/52336371600)
  passed web tests, JVM tests (288), debug APK, and unsigned release APK; wrapper validation
  `52336371489` passed.
- The signing keystore and `keystore.properties` are intentionally absent from the repository and
  from the release assets; the release owner moved them out before publication.
- On-device destructive validation is deferred to testers when available (see
  [`DECISIONS.md`](DECISIONS.md), OPEN-2/D14) and is not performed by CI; the release remains a
  pre-release until the project owner approves stable promotion and tester coverage/sign-off
  (D9/D14/OPEN-2).

> **Post-review closure (2026-12-29):** review findings, dispositions, and fix batches are tracked
> in [`REVIEWS.md`](REVIEWS.md), [`DECISIONS.md`](DECISIONS.md) (D10–D15), and `ROADMAP.md`
> (F1–F20). Automated fix batches F1–F16 are complete and verified in local gates and CI on commit
> `40426d9` (Android CI run `52479500994`, wrapper validation run `52479500990`); review-2 F17–F19
> + F18-corr, review-3 F20-fix (R-1–R-5), and review-4 F20-fix2 (N-1–N-3) are complete too, while
> the independent F20 verification gate remains pending. Stable promotion remains gated by
> project-owner approval and owner-approved tester coverage/sign-off (D9/D14/OPEN-2). `v4.0.0`
> remains a pre-release; no release tag or asset was changed by F1–F20-fix2. The staged tester
> program is in [`TESTER_GUIDE.md`](TESTER_GUIDE.md) with reports in
> [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md). Accepted limitations under D13:
> direct-boot `force_reset` may re-execute until the server marks it terminal/expired; normal mode
> remains exactly-once.

## What ships

- **Signed release APK:** `Wasted-v4.0.0.apk` (Debug Mode defaults **OFF**, i.e. wipe paths armed on
  a fresh install — **this is the build that can really wipe**). This is the APK to publish after
  signing verification.
- **Debug APK for tester checks:** `Wasted-v4.0.0-debug.apk` (Debug Mode defaults **ON**, so wipe
  paths are blocked unless explicitly disabled). Attached alongside the signed APK in the release
  for testers who want to exercise triggers, UI, provisioning, pairing, and remote flows without
  destructive wipes. Debug Mode remains a runtime switch and can be disabled with a danger
  confirmation; keep it ON for non-destructive testing.
- Source for the release (tag `v4.0.0`, created only at publish time).
- **No database update and no dashboard redeploy:** SQL remains release 3.0.0 / schema 1. Existing
  self-hosted Supabase projects stay compatible without running SQL. `web/package.json` and
  `web/env-config.mjs` only advance the dashboard version metadata to 4.0.0.

Release highlights and upgrade warnings live in [`../../CHANGELOG.md`](../../CHANGELOG.md)
(`WastedFork v4.0.0` section).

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

- JVM suite: 442 tests, 0 failures/errors/skipped (48 suites). Web suite: 94 tests, 0 failures.
- Debug APK: `app/build/outputs/apk/debug/Wasted-v4.0.0-debug.apk`.
- Unsigned release APK (no `keystore.properties`): `app/build/outputs/apk/release/Wasted-v4.0.0-unsigned.apk`.
  This exists only for build verification and **must not be published**.
- Signed release APK (with `keystore.properties` + keystore):
  `app/build/outputs/apk/release/Wasted-v4.0.0.apk`. `assembleSignedRelease` runs
  `verifyReleaseSigning` first and fails closed if any signing input is missing.

Build tasks regenerate tracked dashboard/SQL assets in place. For this app-only release no new SQL
release folder or generated SQL change is intended: inspect `git status --short` afterwards and revert
incidental regenerated asset changes (as done for Milestones A–D) so the release commit does not
carry unrelated legacy SQL/template churn. The APK itself always packages regenerated assets.

### Signing verification

```bash
# Locate apksigner in the Android SDK build-tools, then:
apksigner verify --verbose --print-certs \
  app/build/outputs/apk/release/Wasted-v4.0.0.apk
```

- [ ] APK verifies as signed (not `-unsigned`).
- [ ] Certificate SHA-256 matches the release keystore's expected certificate; record it in the
      release notes/evidence.
- [ ] `versionName=4.0.0` / `versionCode=45` observed via `apksigner`/`aapt2 dump badging` or the
      Android installer app info.
- [ ] SHA-256 checksum of `Wasted-v4.0.0.apk` recorded for the release notes.

## 3. Tag and GitHub Release

Only after the signed APK is verified and the owner approves publication:

1. Create and push the tag: `git tag -a v4.0.0 -m "WastedFork v4.0.0"` and
   `git push origin v4.0.0`. Do not move or rewrite a published tag.
2. Create a GitHub Release titled **WastedFork v4.0.0** targeting the tag (do not attach the unsigned
   APK).
3. Attach `Wasted-v4.0.0.apk` and its SHA-256 checksum; include the signing certificate fingerprint
   and the relevant `CHANGELOG.md` section.
4. State clearly in the release notes:
   - app-only release: no Supabase SQL/database update; SQL stays at 3.0.0 / schema 1;
   - debug builds default Debug Mode **ON** (safe smoke testing), release builds default **OFF**
     (armed); explicit saved settings win; corrupt/unreadable settings fail closed; enabling Remote
     Management locally still forces Debug Mode **ON**;
   - P2P reset from a paired/authenticated peer no longer asks for local confirmation and the ACK is
     best-effort; remote `force_reset` is journal-authoritative as described in the CHANGELOG;
   - on-device destructive validation was not performed in CI and is deferred to testers.
5. Mark the Release **pre-release** if tester validation is still pending; promote only when the
   project owner approves stable promotion and tester coverage/sign-off (D9/D14/OPEN-2). The
   published `v4.0.0` release remains a pre-release under this gate.

## 4. Tester builds and device testing

Follow [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and report with
[`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md).

- **Track A — non-sacrificial hardware, debug build (`Wasted-v4.0.0-debug.apk`):** default Debug
  Mode ON blocks wipe paths. Use only for non-destructive smoke checks: install/upgrade, UI,
  tile/protection status, trigger delivery blocked by Debug Mode (including pre-unlock/direct-boot
  checks where safe), P2P pairing and blocked reset flow, remote enrollment/sync/blocked commands
  where configured. Keep Debug Mode ON; never toggle it OFF on a primary device; do not perform
  final Device Owner provisioning on a primary device.
- **Track B — sacrificial hardware, release build (`Wasted-v4.0.0.apk`) or approved destructive
  debug checks:** default Debug Mode OFF makes it armed. Provide only to testers using sacrificial
  hardware with no personal data/accounts/SIM, explicit owner consent, and a documented test plan.
  Never run destructive wipe checks on primary devices or in CI.
- Suggested device matrix (when testers run it): Android 7–16 (API 24–36), clean install vs upgrade
  from v3.0.0 with the same signing key, Device Owner / legacy Device Admin / Dhizuku / root /
  Shizuku / manual-only privilege combinations, Local triggers / P2P paired command / Remote
  `force_reset` (including server-unavailable behavior and accepted direct-boot repeat behavior
  D13), provisioning/restore, hidden API/Device Owner and Dhizuku binder paths on API 28–36 (F8),
  hanging-backend timeout/budget behavior (F7), manual storage API 29+ scoped storage. Record
  device/OS/privilege/outcome and sanitized logs; do not attach secrets or personal data.
- Updating over an existing Wasted v3.0.0 install requires the **same signing key**. If the existing
  install used a different key, Android rejects the update; uninstall first and clean install
  (which removes local app data and ownership/enrollment state as applicable).

## 5. Rollback / withdrawal

- If a release is defective, mark the GitHub Release as pre-release or add a withdrawal notice; do
  not silently replace the APK under the same version/checksum.
- No database rollback is needed for 4.0.0 (no SQL changes). Reinstalling the previous APK requires
  the same signing key; local debug mode and app state remain local.
- Signing keys and `keystore.properties` must never be committed or attached to releases.

## 6. Checklist summary

Prepared in the repository:

- [x] `versionCode 45` / `versionName 4.0.0` in `app/build.gradle`; web metadata version 4.0.0.
- [x] `CHANGELOG.md` entry for `WastedFork v4.0.0` (features, behavior changes, upgrade notes).
- [x] This release runbook and tester guidance.
- [x] User-facing README updated with release status and app-only SQL note.
- [x] Local non-destructive verification prepared (JVM 442, web 94, debug and unsigned release APK;
      F16 re-verified 2026-12-29 with generated assets inspected and restored; commit `40426d9`
      passed Android CI run `52479500994` and wrapper validation run `52479500990`).
- [x] Signed APK built and verified: `Wasted-v4.0.0.apk`, SHA-256 `73b026af...`, certificate SHA-256
      `ed9953ed...`; signing files moved out before publication.
- [x] Tag `v4.0.0` and GitHub Release published as pre-release with signed APK + checksum, plus the
      debug APK + checksum for non-destructive tester checks.
- [x] Post-review triage register, owner decisions D10–D14, fix batches, and staged tester
      guide/report template documented (2026-12-29); `v4.0.0` remains pre-release.
- [x] Automated post-review fix batches F1–F16 complete and verified in local gates/CI (2026-12-29;
      commit `40426d9`, Android CI run `52479500994`, wrapper validation run `52479500990`); no tag,
      release, or release asset changed by F16.
- [x] Review-2 F17–F19/F18-corr, review-3 F20-fix (R-1–R-5), and review-4 F20-fix2 (N-1–N-3)
      automated fixes complete with non-destructive local gates (2026-12-29); F20 independent
      verification remains pending, `v4.0.0` stays OUTDATED, and no version bump/tag/release was
      performed.
- [ ] Tester coverage/sign-off recorded per `TESTER_GUIDE.md` and project owner approves stable
      promotion (D9/D14/OPEN-2); `v4.0.0` remains pre-release until then.
