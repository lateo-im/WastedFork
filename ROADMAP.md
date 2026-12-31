# Roadmap — Emergency Wipe Orchestrator

Canonical execution plan for WastedFork. Read [`AGENTS.md`](AGENTS.md) first, then
[`docs/orchestrator/ARCHITECTURE.md`](docs/orchestrator/ARCHITECTURE.md) before implementing a
milestone.

**Current status (2026-12-28; post-review closure updated 2026-12-29):** baseline published on
`lateo-im/WastedFork` (`mod`). **Milestone A complete and CI green**; **OPEN-1 resolved** (debug
builds default Debug Mode ON / wipe blocked, release builds default OFF; unreadable state still
fails closed). **Milestone B complete and CI green** (typed Device Owner provisioning, structured
shell result; JVM tests, debug build, and web tests verified). **Milestone C complete and CI green**
(root + Dhizuku backends, structured Shizuku backend; JVM tests, debug build, and web tests
verified). **Milestone D complete and CI green** (local trigger integration + isolated lock, tile
backend readiness, immediate paired P2P reset with best-effort ACK, journal-authoritative remote
`force_reset`; JVM tests, debug build, and web tests verified). All planned milestones A–D are
complete; on-device destructive validation remains deferred per `DECISIONS.md` (D9/OPEN-2).

**Review triage (2026-12-29):** review-1 findings verified statically at HEAD `fe78663` (docs-only
delta from code tag `v4.0.0` / `61c8f51`): 17 findings confirmed (16 from review-1 plus LOW-05),
0 false positives. Owner decisions D10–D14 recorded in `DECISIONS.md`; public-safe register in
[`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md). Two findings are accepted
risk/limitations (`LOW-01`, `HIGH-02`); fix batches F1–F16 are tracked below and complete.
**Release 4.0.0 remains a pre-release**; stable promotion is gated by project-owner promotion
approval and tester coverage/sign-off (D9/D14/OPEN-2).

**Pre-stable gate (2026-12-29):** automated post-review batches F1–F16 are complete and verified
(local gates + CI green); project owner/tester sign-off is pending. `v4.0.0` stays a pre-release
and no tag, release, or release asset was changed by F16.

**Second review (review-2, 2026-12-29):** independent delta review of `v4.0.0` → `204d345`
(`evidence/review-2.md`, local gitignored) returned **NO-GO** for freezing v4.0.1: two High blockers
(NEW-01 startup Debug Mode reconciliation, NEW-02 local trigger process anchoring) plus
NEW-03–NEW-08 regressions. The GitHub `v4.0.0` pre-release is marked **OUTDATED** (its binaries
predate F1–F16). Fix batches **F17–F19** and the **F20 verification gate** must close before bumping
to v4.0.1, signing, and publishing a refreshed pre-release. F17 (Debug Mode startup reconciliation,
unlocked storage robustness, NEW-08 storage/test hardening) and F18 (NEW-02 local trigger process
anchor, NEW-03 P2P local reset off-main) are complete (2026-12-29); NEW-04 was reclassified — not a
defect — by owner D15, and F18-corr removes the dispatch rejection so duplicate local triggers are
accepted and queued sequentially. F19 (timeout outcome honesty, outbox chain blocking, tile
lifecycle/test closure) is complete (2026-12-29).

**Third review (review-3, 2026-12-29):** independent verification review of `204d345` → `412b0dc`
(`evidence/review-3.md`, local gitignored) returned **NO-GO** with residual findings R-1–R-5:
R-1 Recast per-field debounce regression (F17), R-2 trigger-service start/submit/idle-stop
concurrency race (F18/D15), R-3 P2P partial ACK timeout wording residue (F19), R-4 reconciliation
warning UI wording, R-5 architecture wording. All five are fixed in **F20-fix** (2026-12-29; see
below).

**Fourth review (review-4, 2026-12-29):** independent verification review of `412b0dc` → `950c6d4`
(`evidence/review-4.md`, local gitignored) returned **NO-GO** with two Low outcome-honesty
residuals and one documentation note: R-1, R-2, R-4 and R-5 were verified and the review-2
closures NEW-01/NEW-02/NEW-03/NEW-04(D15)/NEW-05/NEW-07/NEW-08 remained closed, but N-1 (mixed
full-reset `TIMED_OUT` + best-effort `COMPLETED` partial wording still claimed "full factory reset
was not initiated" in orchestrator/P2P/remote outputs), N-2 (remote `BestEffort` event with a
timed-out full reset used hardcoded "not initiated" wording) and N-3 (`RELEASE.md` not aligned to
review-3/F20-fix) remained. N-1/N-2/N-3 are fixed in **F20-fix2** (2026-12-29; see below) and
verified/closed by review-5.

**Fifth review (review-5, 2026-12-29):** focused final independent F20 re-verification comparing
review-2/review-3/review-4 (`204d345`, `412b0dc`, `950c6d4`) → `72c4c87`
(`evidence/review-5.md`, local gitignored) returned **GO** to freeze `72c4c87` and prepare `v4.0.1`.
N-1–N-3 verified/closed; R-1–R-5, NEW-01–NEW-08 and D15 closed; no Critical/High/Medium/Low finding
remains, only non-blocking Info-1/Info-2/Info-3 (received in the v4.0.1 preparation). The **F20
verification gate is closed**. **Release 4.0.1 is published as a pre-release** (`versionCode 46`,
`versionName 4.0.1`, tag `v4.0.1` at `57f8e11`; signed release `Wasted-v4.0.1.apk` SHA-256
`205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a`, debug `Wasted-v4.0.1-debug.apk`
SHA-256 `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7`, and `.sha256` files
attached): <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1>. `v4.0.0` remains
historical/**OUTDATED/SUPERSEDED** (binaries predate F1–F16 and are not for testing/installation).
Stable promotion still requires project-owner approval and tester coverage/sign-off
(D9/D14/OPEN-2); no stable promotion was performed.

**Post-v4.0.1 E1/E2/F21/F22 and v4.1.0 (2026-12-31):** owner request D16 (2026-12-30) added the
read-only environment capability verification core (E1), the in-app setup guide UI (E2), review-6
fixes (F21), and complete Italian localization (F22; 1024 keys, keyed `AppText`/`AppTextDefaults`).
Independent review-6 returned **NO-GO** on `7872d61`; F21 addressed R6-H1/M1/M2/L1/L2 + Info-1..4.
Independent review-7 (`evidence/review-7.md`, local gitignored) on `4144bb1` (F21 + F22; docs
`e453484`) returned **GO** to prepare the next feature release (E1 + E2 + F21 + F22): no
Critical/High/Medium finding, review-6 findings verified/closed, 2 non-blocking Low notes
(Low-1 `REVIEWS.md` alignment, Low-2 IT safety prompt wording) fixed in the v4.1.0 preparation, and
Info-1/Info-2/Info-3 documented non-blocking follow-ups. **WastedFork v4.1.0** (`versionCode 47`,
`versionName 4.1.0`, tag `v4.1.0` at commit `5713df8096793eced7ca62135de6701dba2b4ca2`, GitHub
pre-release id `505090452`:
<https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>) is **published as a new pre-release**
from that perimeter (signed release + debug APKs and checksums attached and re-hash verified; see
Release 4.1.0 section); `v4.0.1` remains historical/unchanged (507 JVM tests / 54 suites at
publication) and `v4.0.0` remains historical/OUTDATED/SUPERSEDED. D10–D16 unchanged; the parallel
wipe scheduler is deferred to the next release and not implemented in v4.1.0.

## Operating rules

- Execute milestones in order: **A → B → C → D**. Do not start a later milestone while an earlier
  one is incomplete unless the project owner explicitly re-sequences in `DECISIONS.md`.
- Slices within a milestone are encouraged: keep tests green after each slice.
- Tick a checkbox only when its work/tests pass and evidence is recorded. Update the milestone
  status and evidence block on completion (commit/test summary/date).
- If a requirement is ambiguous or conflicts with a decision, stop and record it in
  `DECISIONS.md`; do not silently pick a new policy.
- No destructive device/ADB/emulator operations, no dependency/build-stack upgrades outside the
  Milestone C allowance, no copied reference code, no Supabase/external service configuration.
- Verification commands and required test cases are in
  [`docs/orchestrator/VERIFICATION.md`](docs/orchestrator/VERIFICATION.md).

## M0 — Baseline publication and orchestration docs

- [x] Publish upstream Wasted `mod` baseline (`6a9df0cf35d2c253700b00395205e8908ff21602`) to public
      `lateo-im/WastedFork` with full Git history and `upstream` remote preserved.
- [x] Write self-contained orchestrator docs: `AGENTS.md`, `ROADMAP.md`,
      `docs/orchestrator/{README,ARCHITECTURE,BASELINE,DECISIONS,VERIFICATION}.md`.
- [x] Mark legacy upstream docs as historical and record baseline verification results.
- [x] Update GitHub Actions workflows for branch `mod` (web tests, JVM tests, debug APK, wrapper
      validation).
- Evidence: baseline web tests 94/94 (Node 24.20.0); local audit Gradle tests/build blocked by
  missing Android SDK / old default JDK, recorded in `VERIFICATION.md`. Published-baseline CI on
  `f48ac9a`: [Android CI run 52305465119](https://github.com/lateo-im/WastedFork/actions/runs/52305465119)
  succeeded for web tests, `testDebugUnitTest`, and `assembleDebug`;
  [wrapper validation run 52305465168](https://github.com/lateo-im/WastedFork/actions/runs/52305465168)
  succeeded.

---

## Milestone A — Orchestrator with independent native backends

**Status:** Completed (2026-12-28).

**Goal:** Replace the single sequential wipe chain with an attempt-based orchestrator so failure or
unsupported status of any path never blocks remaining paths.

**Files:**

- New under `app/src/main/java/me/lucky/wasted/admin/wipe/`:
  `WipeBackend.kt` (types/interface), `WipeOrchestrator.kt`, `DeviceOwnerWipeBackend.kt`,
  `LegacyAdminWipeBackend.kt`, `ManualWipeBackend.kt`, `ShizukuWipeBackend.kt`.
- Modify `admin/ResetExecutor.kt`: facade with single-flight lock, fail-closed Debug Mode gate,
  backend construction, orchestrator invocation, richer `ResetResult`/report.
- Modify `admin/DeviceAdminManager.kt`: keep admin/lock/flag/status queries; remove sequential
  `wipeData`/`hardReset`/`deepManualWipe`/`deleteUserFiles` chain.
- Update support/tier consumers: `fragment/MainFragment.kt`, `p2p/P2PNetworkFragment.kt`,
  `p2p/protocol/SettingsSyncManager.kt`, `remote/data/LocalRemoteStatusProvider.kt`,
  `remote/data/DirectBootRemoteStatusProvider.kt`, `remote/RemoteEngine.kt` (compile with new
  executor/support API; behavior wiring completed in D).
- Tests: new `app/src/test/java/me/lucky/wasted/admin/wipe/WipeOrchestratorTest.kt`; adapt
  `admin/ResetExecutorTest.kt`; add backend tests with fake ports as needed.

**Work items:**

- [x] Define domain types, `WipeBackend`/`WipeOrchestrator`, `ResetResult` variants (`Initiated`,
      `BestEffort`, `DebugBlocked`, `Failed`, `NotSupported`) and per-backend report.
- [x] Implement sequential attempts per `ARCHITECTURE.md`: full-reset backends until accepted, then
      every best-effort backend; per-backend exception isolation; backend construction before
      execution; single-flight duplicate rejection.
- [x] Re-read Debug Mode fail-closed before every backend attempt; ON/unreadable means zero
      destructive calls for blocked boundary.
- [x] Implement `DeviceOwnerWipeBackend` (DO all APIs / org-owned profile owner API 34+, flags,
      no `isActive` requirement), `LegacyAdminWipeBackend` (API < 34 active admin only),
      `ManualWipeBackend` (external files first when permitted, own data/cache last),
      `ShizukuWipeBackend` (self-checking, no silent success, structured outcome).
- [x] Update `getResetSupport`/`getProtectionTier` to reflect backend readiness (not only active
      Device Admin; tiers 1–4 preserved/extended); update UI/status consumers and remove
      `getResetSupport` aggregate veto from the wipe path.
- [x] Remove the old sequential wipe chain and `ResetPort`/`DeviceAdminResetPort` usage.

**Tests:**

- [x] `WipeOrchestratorTest`: debug ON/throw blocks with zero attempts; debug toggled mid-sequence
      blocks remaining backends; NOT_APPLICABLE/FAILED/exception continues in order; full-reset
      ACCEPTED stops sequence and returns `Initiated`; best-effort executed even after failures,
      Manual last; aggregate result/report correctness.
- [x] `ResetExecutorTest`: baseline guarantees preserved (zero calls on debug block, failure
      reported, concurrent duplicate rejected) plus best-effort vs initiated distinction.
- [x] Backend tests: API/flag selection, ownership without active admin, legacy API gating,
      manual deletion order/permissions, Shizuku unavailable/failure reporting, support/tier mapping.

**Completion criteria:**

- No wipe path depends on `getResetSupport()`/Device Admin aggregate support or a single backend.
- Every existing baseline fallback is still reachable; best-effort runs if no full reset is
  accepted; manual cleanup and own app data remain last.
- All new/extended JVM tests pass and `assembleDebug` succeeds in an environment with JDK 17+ and
  Android SDK 36; web tests remain green.

**Evidence (2026-12-28, local non-destructive verification):**

- Portable toolchain outside the repo: Temurin JDK 17.0.21.1, Android SDK platform 36 +
  build-tools 36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0. No device, emulator, ADB, DPM, package
  clear, TRIM, or wipe operation was invoked; JVM tests use fakes/failure injection only.
- `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL;
  195 tests, 0 failures/errors/skipped; 67 new Milestone A tests across `ResetExecutorTest`,
  `WipeOrchestratorTest`, `DeviceOwnerWipeBackendTest`, `LegacyAdminWipeBackendTest`,
  `ManualWipeBackendTest`, `ShizukuWipeBackendTest`, `WipeSupportTest`).
- `.\gradlew.bat assembleDebug --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL; debug APK
  built; D8 emitted non-fatal Kotlin metadata warnings). Incidental generated asset changes from
  the build were reverted so only Milestone A sources/tests/docs remain.
- `node --test tests/*.test.js` in `web/` — **PASS** (94/94).
- GitHub Actions on pushed commit `87fabec`: [Android CI run 52309544614](https://github.com/lateo-im/WastedFork/actions/runs/52309544614)
  **PASS** (web tests, `testDebugUnitTest`, `assembleDebug`); wrapper validation run `52309544555` **PASS**.

---

## Milestone B — Device Owner provisioning derived from Déchaîner concepts

**Status:** Completed (2026-12-28).

**Goal:** Make configuring Wasted as Device Owner reliable, idempotent, and reversible without
introducing any trigger dependency.

**Files:**

- New: `admin/DeviceOwnerProvisioner.kt`, `admin/DeviceOwnerBinderBridge.kt`,
  `admin/privilege/PrivilegedShell.kt` (structured shell result/contract and argv process runner
  shared with Milestone C), `aidl/me/lucky/wasted/admin/privilege/ShellResult.aidl`.
- Modify: `app/src/main/aidl/me/lucky/wasted/IRemoteShell.aidl`, `shizuku/ShizukuShell.kt`,
  `shizuku/ShizukuManager.kt` (structured shell result; remove text-parsing `setDeviceOwner()`),
  `fragment/MainFragment.kt`, `p2p/P2PNetworkFragment.kt` (call provisioner, show typed results).
- `app/build.gradle`: only if the isolated binder bridge requires `hiddenapibypass`; no upgrades
  to existing dependencies/AGP/Kotlin/Gradle/SDK. (Not changed: no new dependency was added;
  reflection/hidden-API failures return a typed fallback to the CLI path.)
- Tests: new `app/src/test/java/me/lucky/wasted/admin/DeviceOwnerProvisionerTest.kt`,
  `app/src/test/java/me/lucky/wasted/admin/privilege/ShellResultTest.kt`.

**Work items:**

- [x] Structured shell result in AIDL/`ShizukuShell` (exit code, stdout, stderr, timeout) with
      argument-safe execution; keep `ShizukuShell` in `:shizuku`, not exported.
- [x] `DeviceOwnerProvisioner`: idempotent `isDeviceOwnerApp` check; Shizuku/permission/shell
      preconditions; snapshot `secure user_setup_complete`; temporarily set `0`; privileged DPM
      binder attempt (`setActiveAdmin`/`setDeviceOwner` compat via `DeviceOwnerBinderBridge`);
      structured-shell `dpm set-device-owner` fallback; final DPM ownership verification.
- [x] Always restore snapshot in `finally`; best-effort `forceUpdateUserSetupComplete`; surface
      restore failures; no automatic account/profile/package deletion.
- [x] Typed provisioning result (`AlreadyDeviceOwner`, `Provisioned(method)`, `Failed(reason)`) and
      UI integration; provisioning never runs a wipe or depends on P2P/remote.

**Tests:**

- [x] `DeviceOwnerProvisionerTest`: already owner → no side effects; binder success → no fallback
      command; binder failure/exception → CLI fallback; CLI failure; DPM not owner after apparent
      success; snapshot/restore verified on success, failure, exception (including restore-failure
      surfaced); snapshot read failure makes zero mutations; no destructive cleanup calls.
- [x] Shell tests: structured output/exit code/timeout; no parsing of `ERROR:`/`EXCEPTION:` strings.
- [x] Existing JVM tests remain green; `assembleDebug` succeeds in the equipped environment.

**Completion criteria:**

- Old `ShizukuManager.setDeviceOwner()` text flow is gone; all provisioning outcomes are typed.
- Temporary setup-state changes are always restored/observed; ownership is confirmed via DPM.
- No trigger path calls the provisioner; build/test gates pass.

**Evidence (2026-12-28, local non-destructive verification):**

- Portable toolchain outside the repo: Temurin JDK 17.0.21.1, Android SDK platform 36 +
  build-tools 36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0. No device, emulator, ADB, DPM, `settings`
  mutation, package clear, TRIM, or wipe operation was invoked; JVM tests use fakes/failure
  injection only. No dependency/build-stack changes.
- `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL;
  235 tests, 0 failures/errors/skipped; 30 new Milestone B tests: `DeviceOwnerProvisionerTest`
  23 tests, `ShellResultTest` 7 tests).
- `.\gradlew.bat assembleDebug --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL; debug APK
  built; D8 emitted non-fatal Kotlin metadata warnings). Incidental generated asset changes from
  the build were reverted so only Milestone B sources/tests/docs remain.
- `node --test tests/*.test.js` in `web/` — **PASS** (94/94).
- GitHub Actions on pushed commit `4dbe033`: [Android CI run 52313080109](https://github.com/lateo-im/WastedFork/actions/runs/52313080109)
  **PASS** (web tests, `testDebugUnitTest`, `assembleDebug`); wrapper validation run `52313080186` **PASS**.

---

## Milestone C — ADB/root and Dhizuku backends derived from OwnDroid concepts

**Status:** Completed (2026-12-28).

**Goal:** Add independent privilege backends and include them in the orchestrator without
interactive prompts during wipe.

**Files:**

- New: `admin/privilege/RootShellService.kt` (libsu RootService, AIDL `IRootShell`, non-prompting
  root client and setup helper), `admin/privilege/HiddenApiExemptions.kt` (isolated exemption used
  only by the Dhizuku DPM bridge), `admin/wipe/RootWipeBackend.kt`,
  `admin/wipe/DhizukuWipeBackend.kt` (+ production status/api/setup helpers),
  `admin/wipe/ShellWipeOperationRunner.kt`, `aidl/me/lucky/wasted/admin/privilege/IRootShell.aidl`.
  `admin/privilege/PrivilegedShell.kt` (introduced in B) was extended with the shared bounded
  `WipeShellCommands` vocabulary/policy.
- Modify: `admin/wipe/ShizukuWipeBackend.kt` (structured shell, argv-safe commands, awaited TRIM,
  per-command results/timeouts, continuation), `admin/wipe/WipeBackends.kt`,
  `admin/wipe/WipeSupport.kt`, `AndroidManifest.xml` (non-exported root service, Dhizuku minSdk
  override), explicit privilege setup UI in `fragment/MainFragment.kt` + layout/strings,
  `app/build.gradle` and `settings.gradle` (dependency additions/repository only).
- Tests: `admin/wipe/ShizukuWipeBackendTest.kt`, `RootWipeBackendTest.kt`,
  `DhizukuWipeBackendTest.kt`; new `admin/privilege/RootShellServiceTest.kt`; extended
  `WipeOrchestratorTest.kt` and `WipeSupportTest.kt`.

**Dependency allowance (only here, no upgrades to existing deps):**

- Dhizuku client API (pinned `io.github.iamr0s:Dhizuku-API:2.5.4`; **no** server API; reference
  2.6.0 requires compileSdk 37).
- libsu `core` + `service` `6.0.0` for root service (JitPack group-restricted repository).
- `hiddenapibypass` pinned `6.1` (reference 6.2 requires compileSdk 37), isolated to the Dhizuku
  DPM binder reflection in `HiddenApiExemptions.kt`.
- Verified `minSdk 24` / `compileSdk 36` compatibility; chosen versions/differences documented in
  `DECISIONS.md` (D5).

**Work items:**

- [x] `PrivilegedShell` structured contract and `ShizukuWipeBackend` upgrade: ADB UID 2000 shell,
      `pm clear` per package/user, awaited `sm fstrim` (no `&`), per-command error tracking,
      timeouts, continue after individual errors.
- [x] `RootShellService` via libsu RootService in root context, UID 0 guard, non-prompting
      readiness check; `RootWipeBackend` with bounded best-effort operation set (app data/cache,
      external storage, awaited TRIM; no partition/recovery/bootloader/FRP/undocumented commands);
      no root prompt during wipe; explicit setup UI action/status.
- [x] `DhizukuWipeBackend`: client-only readiness (`Dhizuku.init` + `isPermissionGranted` without
      prompting; NOT_APPLICABLE if absent), owner-component Dhizuku DPM binder wrapper, API 34+
      `wipeDevice(flags)` / lower `wipeData(flags[, reason])` version guards, eUICC flag handling;
      explicit permission setup action/status outside triggers.
- [x] Compose order: Device Owner → legacy admin → Dhizuku (full reset), then root → Shizuku →
      manual (best-effort); failures/NOT_APPLICABLE continue.
- [x] Manifest/service registration (not exported, root service dedicated process); no Dhizuku
      server mode.

**Tests:**

- [x] Shizuku backend: disconnected/permission missing → NOT_APPLICABLE with zero commands;
      awaited TRIM; per-package failures continue; exit codes/timeouts surfaced.
- [x] Root backend: root not already granted → NOT_APPLICABLE, zero calls/prompts; non-root service
      rejected; per-operation results/timeout; forbidden command categories never emitted.
- [x] Dhizuku backend: init failure/permission missing → NOT_APPLICABLE without prompt; binder
      exception → FAILED; API 34+ `wipeDevice(flags)`, API 28–33 `wipeData(flags, reason)`,
      API 24–27 `wipeData(flags)`; eUICC flag.
- [x] Orchestrator tests cover C ordering and continuation through all combinations of
      unavailable/failing privileges.
- [x] Full JVM suite + `assembleDebug` green in equipped environment.

**Completion criteria:**

- Any combination of unavailable Device Admin, Shizuku, root, and Dhizuku still attempts every
  applicable backend; no backend requires user interaction during a trigger.
- Provisioning/setup UI is explicit; dependency/build-stack constraints respected.
- Tests/build gates pass.

**Evidence (2026-12-28, local non-destructive verification):**

- Portable toolchain outside the repo: Temurin JDK 17.0.21.1, Android SDK platform 36 +
  build-tools 36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0. No device, emulator, ADB, root service,
  DPM, `pm clear`, TRIM, or wipe operation was invoked; JVM tests use fakes/failure injection only.
  No existing dependency or build-stack upgrades.
- `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL;
  268 tests, 0 failures/errors/skipped; Milestone C coverage in `ShizukuWipeBackendTest` 14,
  `RootWipeBackendTest` 10, `DhizukuWipeBackendTest` 9, `RootShellServiceTest` 4,
  `WipeOrchestratorTest` 19, `WipeSupportTest` 9).
- `.\gradlew.bat assembleDebug --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL; debug APK
  built; D8 emitted non-fatal Kotlin metadata warnings). Incidental generated asset changes from
  the build were reverted so only Milestone C sources/tests/docs remain.
- `node --test tests/*.test.js` in `web/` — **PASS** (94/94).
- GitHub Actions on pushed commit `f261bef`: [Android CI run 52318040986](https://github.com/lateo-im/WastedFork/actions/runs/52318040986)
  **PASS** (web tests, `testDebugUnitTest`, `assembleDebug`); wrapper validation run `52318040803`
  **PASS**.

---

## Milestone D — Trigger, P2P, and remote integration

**Status:** Completed (2026-12-28); CI green.

**Goal:** Route every ingress through the orchestrator and remove mandatory local confirmation and
server/channel dependencies from recognized commands.

**Files:**

- Local triggers: `Utils.kt` (orchestrator direct call, lock isolated), `trigger/tile/TileService.kt`
  (availability from backend readiness), optional extracted seam
  `trigger/shared/TriggerAction.kt`, new trigger test.
- P2P: `p2p/protocol/RemoteControlManager.kt`, optional pure seam for reset command handling,
  `p2p/P2PController.kt` (keep paired/auth ingress gate unchanged), `p2p/P2PNetworkFragment.kt`,
  `p2p/protocol/SettingsSyncManager.kt` and wire models only as needed to keep legacy
  `remoteResetConfirmationEnabled` inert; new P2P reset handler tests.
- Remote: `remote/RemoteEngine.kt` (remove `resetSupported` gate, keep direct-boot composition),
  `remote/domain/RemoteCommandProcessor.kt` (server-independent force reset, local attempt marker
  and terminal state, best-effort notifications), possibly `RemoteDatabase`/DAO only if existing
  journal states cannot express terminal local consumed state (no server schema changes).
- Tests: `RemoteCommandProcessorTest.kt` updates, trigger/P2P tests above.

**Work items:**

- [x] Local triggers: isolate `lockNow()` so lock failure does not skip wipe/recast; call
      `ResetExecutor` directly; verify no P2P/remote objects constructed; keep prefs/trigger-bit/
      `isWipeData`/`safe` gates and recast; tile availability via backend readiness.
- [x] P2P: after existing paired/auth gate execute reset immediately; remove mandatory confirmation
      queue (`_pendingReset`/`confirmRemoteReset`/`declineRemoteReset`); keep legacy confirmation
      field inert if retained; ACK best-effort after local attempt; map all `ResetResult` variants.
- [x] Remote: remove `resetSupported` gate; for `force_reset` recognized in local journal, Debug
      Mode check → persist `executing` marker (failure prevents call) → call reset once without
      waiting for server transitions → persist terminal local state; server transitions/events
      best-effort only; no auto-resume; interrupted/redelivered commands never re-execute; direct
      boot uses `bootPolicy.debugMode`; other commands unchanged.
- [x] Update UI/settings copy/controls that promise mandatory confirmation or Device-Admin-only
      support; preserve compatibility fields needed by existing wire tests.

**Tests:**

- [x] Trigger seam: lock exception still runs wipe + recast; disabled/bit-off/no-wipe/unsafe cases;
      no P2P/remote construction.
- [x] P2P handler: paired command executes once with confirmation preference ON; ACK failure/delay
      irrelevant; debug blocked zero calls; unpaired gate still rejects.
- [x] Remote processor: server transitions all failing → reset still called once; Debug Mode ON
      blocks with zero calls/terminal state; marker write failure → zero calls; best-effort-only
      persists terminal; interrupted/redelivered never re-execute; direct-boot gate; other
      command tests unchanged.
- [x] Full JVM suite, `assembleDebug`, and web tests green in equipped environment.

**Completion criteria:**

- No local trigger constructs/consults P2P or remote objects.
- No recognized remote/P2P command requires local confirmation or server round-trip to start; ACK
  and server notifications never undo or block a local attempt.
- Every backend failure continues to fallbacks; full test/build/web gates pass.

**Evidence (2026-12-28, local non-destructive verification):**

- Portable toolchain outside the repo: Temurin JDK 17.0.21.1, Android SDK platform 36 +
  build-tools 36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0. No device, emulator, ADB, DPM, root
  service, `pm clear`, TRIM, or wipe operation was invoked; JVM tests use fakes/failure injection
  only. No dependency or build-stack changes.
- `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL;
  288 tests, 0 failures/errors/skipped; +20 Milestone D tests: `TriggerActionTest` 7,
  `P2PResetCommandHandlerTest` 6, `RemoteCommandProcessorTest` +7 = 27).
- `.\gradlew.bat assembleDebug --no-daemon --console=plain` — **PASS** (BUILD SUCCESSFUL; debug APK
  built; D8 emitted non-fatal Kotlin metadata warnings). Incidental generated asset changes from
  the build were reverted so only Milestone D sources/tests/docs remain.
- `node --test tests/*.test.js` in `web/` — **PASS** (94/94).
- User-facing `README.md` updated for orchestrator behavior, P2P immediate reset, remote
  journal-authoritative `force_reset`, and Debug Mode defaults.
- GitHub Actions on pushed commit `6624077`: [Android CI run 52321237293](https://github.com/lateo-im/WastedFork/actions/runs/52321237293)
  **PASS** (web tests, `testDebugUnitTest`, `assembleDebug`); wrapper validation run `52321237252`
  **PASS**.

---

## Release / follow-up gates (after D)

- [x] Resolve `OPEN-1` (Debug Mode default on fresh install) in `DECISIONS.md` and implement the
      chosen behavior with tests: debug builds default ON (wipe blocked), release builds default
      OFF, stored values win, unreadable/corrupt state fails closed (`DebugModePolicy`,
      `Preferences`, `RemoteBootPolicy`; see `DECISIONS.md`).
- [x] Decide on-device destructive validation (`OPEN-2`): deferred to testers when they exist and
      choose to run it; not a gate for Milestones A–D. Keep implementation tests non-destructive.
- [x] Update user-facing `README.md` for the full orchestrator behavior once implementation lands
      (Debug Mode default text already updated).

## Release 4.0.0 (2026-12-28)

App-only release; runbook, artifact checksums, and full checklist: [`docs/orchestrator/RELEASE.md`](docs/orchestrator/RELEASE.md).

- [x] Bump `versionCode` to 45 / `versionName` to `4.0.0`; update `web/package.json` and
      `web/env-config.mjs` version metadata to 4.0.0.
- [x] Add `WastedFork v4.0.0` entries to `CHANGELOG.md` and user-facing `README.md`; note SQL/schema
      unchanged at 3.0.0 / schema 1 (no database update or dashboard redeploy required).
- [x] Add release runbook (`docs/orchestrator/RELEASE.md`) covering signing, artifact verification,
      tag/GitHub Release, tester builds, and rollback.
- [x] Extend Android CI to assemble the unsigned release APK in addition to debug/JVM/web checks.
- [x] Signed release APK built and verified (`assembleSignedRelease` with local keystore, then
      signing files moved out before publication): `Wasted-v4.0.0.apk`, SHA-256
      `73b026afdef31827fc45403a18cd022b025d0b218a369d3e39af9ac03270f777`, certificate SHA-256
      `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`.
- [x] Tag `v4.0.0` (at `61c8f51`) pushed and GitHub Release published as **pre-release** with signed
      APK and `.sha256`: <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.0>.
- [x] Debug tester APK attached alongside the signed release APK:
      `Wasted-v4.0.0-debug.apk` (Debug Mode ON by default, wipe paths blocked; debuggable), SHA-256
      `bdfe6d502d58f79cff83d25791f72c6a4b12a312f577f20386fded49e5ae928c`, plus `.sha256`.
- [ ] Tester coverage/sign-off and project-owner stable-promotion approval (deferred per
      D9/D14/OPEN-2; `v4.0.0` remains a pre-release until then; not an F16 promotion).

---

## Post-release review triage (2026-12-29)

Source: [`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md) and review-1 evidence. Triage
was static and non-destructive; no source changes were made during triage. Owner decisions are in
`DECISIONS.md` (D10–D14). Fix batches are small, independently verifiable slices. **Keep `v4.0.0`
as pre-release until the pre-stable gate closes.** Suggested order: F1–F3 (gate/storage), F4–F6
(remote), F7–F8 (runtime/bridges), F9–F12, F13–F15, then F16 verification/tester closure.
Pre-stable automated gate: F1–F16 complete. The remaining pre-stable gate is project-owner
approval and tester coverage/sign-off (D9/D14/OPEN-2).
F1–F3 (gate/storage) are complete (2026-12-29, commit `8adf437`, CI green).
F4–F6 (remote) are complete (2026-12-29, commit `e813bab`, CI green).
F7–F8 (runtime/bridges) are complete (2026-12-29, commit `2fb8ec1`, CI green).
F9–F12 (outcome honesty, provisioning recovery, setup helper guard, manual wipe port) are complete
(2026-12-29, commit `e064d02`, CI green).
F13–F15 (root readiness, account diagnostics redaction, async support/tier status) are complete
(2026-12-29, commit `c8eb1b5`, CI green).
F16 (verification closure, tester program, pre-stable gate) is complete (2026-12-29, commit
`40426d9`, CI green). All automated post-review fix batches F1–F16 are complete;
`v4.0.0` remains a pre-release pending project-owner promotion approval and tester coverage/sign-off
(D9/D14/OPEN-2).

### F1 — Direct-boot configuration freshness and threat-model documentation (CRIT-01, LOW-01; D10/D11)

- Owner decisions: D10 (write-through DPS mirror, LOW-01 accepted risk, no mandatory protected
  storage) and D11 (Debug Mode policy/fail-closed unchanged).
- [x] Replace the one-time `copyTo` and per-instance listener mirroring with one synchronous
      write-through path: every write of `enabled`, `triggers`, `wipe_data`, `debug_mode`, recast
      settings, and secret from UI/`LocalSettingsApplier`/remote/P2P sync/engine/boot policy updates
      the DPS mirror before returning.
- [x] Make direct-boot trigger/gate reads use the fresh DPS mirror; keep Debug Mode ON/corrupt/
      unreadable fail-closed; document threat model (configuration/secret confidentiality accepted,
      best-effort erasure priority) and the debug-build vs Debug Mode distinction.
- [x] Tests: fake storage/user-lock seam covering writes through every writer → locked read sees
      fresh values; Debug Mode ON via each writer blocks with zero destructive calls; no
      protected-storage dependency in the pre-unlock path.
- Evidence (2026-12-29): `Preferences` write-through + shared plaintext DPS mirror with
  `RemoteBootPolicy` (no Tink in pre-unlock path); UI `copyTo`/mirror listeners removed;
  `PreferenceMirrorFreshnessTest` covers Preferences/LocalSettingsApplier/P2P snapshot/boot
  policy/remote writer locked reads and zero-call `DebugBlocked`; 321 JVM tests, `assembleDebug`,
  unsigned `assembleRelease`, 94 web tests passed locally. Commit `8adf437`;
  [Android CI run 52460389338](https://github.com/lateo-im/WastedFork/actions/runs/52460389338) and
  [wrapper validation run 52460389461](https://github.com/lateo-im/WastedFork/actions/runs/52460389461)
  succeeded.
- Future branch candidate (not a gate): protected authoritative DPS store only after tester
  validation on varied Android versions/OEMs.

### F2 — Verified Debug Mode persistence (HIGH-05)

- [x] Make `Preferences.isDebugMode` and `RemoteBootPolicy.debugMode` writes report success
      (commit result and/or read-back) and propagate failure; surface Tink `commit()` failure
      instead of silently swallowing it for this flag.
- [x] `RemoteEngine.setDebugMode` and `RemoteCommandProcessor.executeSetDebugMode` may mark a
      `debug_mode_*` command applied only after confirmed persistence; otherwise report
      `debug_mode_write_failed` with no applied/state claim and no partial silent success.
- [x] Tests: fake editor with `commit() == false`, throwing, and read-back mismatch; verify failed
      command state/events and no false applied state.
- Evidence (2026-12-29): commit+read-back verification with rollback in `DebugModePolicy`/
  `Preferences`/`RemoteBootPolicy`; `RemoteDebugModeWriter` propagates failure; processor checks
  read-back and fails with `debug_mode_write_failed` + failed state/event; tests in
  `RemoteBootPolicyTest`, `RemoteCommandProcessorTest`, `DebugModeStateModelTest`; local gates
  and CI runs `52460389338`/`52460389461` passed (321 JVM tests, builds, 94 web tests).

### F3 — Debug Mode fail-closed state model (MED-04; D11)

- [x] Add an explicit initialization/version marker distinguishing a fresh install from an
      initialized-but-missing/corrupt state; unexpected value type or decode/read failure must
      fail closed (ON) in every build type.
- [x] Align `Preferences` and `RemoteBootPolicy`; explicit stored values still win; fresh release
      install remains build default OFF.
- [x] Tests: wrong type, initialized-then-empty store, decode exception, absent store, fresh
      install, corrupt fallback.
- Evidence (2026-12-29): `debug_mode_state_version` marker plus separate plaintext DPS marker
  store detects cleared main store; `DebugModePolicy` shared reader/resolver aligned in
  `Preferences` and `RemoteBootPolicy`; `DebugModeStateModelTest`/`RemoteBootPolicyTest` cover
  wrong type/marker/version, initialized-empty, cleared main store, decode/read exception, absent
  store, fresh install defaults, corrupt fallback, legacy explicit migration; local gates and CI
  runs `52460389338`/`52460389461` passed.

### F4 — Remote `force_reset` non-blocking notifications (HIGH-01, review §5 item 4)

- [x] Call `reset()` immediately after the durable local marker; persist terminal local state
      before any server notification; remove the awaited `notifyExecutingBestEffort` from the
      destructive path.
- [x] Move transition/event notifications to a bounded best-effort/queued outbox path with
      production callers (`queueTransition`/`drainOutbox`) and no coupling to reset completion;
      update documentation claims accordingly.
- [x] Tests: transition fake that suspends/never returns → reset called once without waiting;
      terminal local state persisted; outbox timeout/error never blocks or alters local result.
- Evidence (2026-12-29): `RemoteCommandProcessor` re-reads the row, conditionally persists the
  `executing` marker, calls `reset()` immediately (no awaited force-reset server transition), and
  persists the conditional terminal state before local events or queued notifications. Force-reset
  transitions are queued after terminal state through `RemoteEngine` →
  `RemoteSyncCoordinator.queueTransition` and drained separately by `drainOutbox` with bounded
  attempts (`RemoteRetryPolicy.maxAttempts`) and per-call timeout; queue timeout/error and drain
  failures are isolated from the local result. Tests cover a suspending transition fake, immediate
  single reset, terminal-before-notification ordering, outbox queue error/timeout, bounded drain
  timeout, ordered retry chains, and debug-blocked queueing; README/ARCHITECTURE/CHANGELOG updated.
  337 JVM tests, `assembleDebug`, unsigned `assembleRelease`, 94 web tests passed locally.
  Commit `e813bab`;
  [Android CI run 52464241854](https://github.com/lateo-im/WastedFork/actions/runs/52464241854) and
  [wrapper validation run 52464241932](https://github.com/lateo-im/WastedFork/actions/runs/52464241932)
  succeeded.

### F5 — Direct-boot journal limitation documented (HIGH-02; D13)

- Owner decision D13 accepts the in-memory direct-boot journal and at-least-once `force_reset`
  re-execution; normal credential-protected mode remains exactly-once.
- [x] Update D7/DECISIONS, README, ARCHITECTURE, VERIFICATION, and release/tester docs to state the
      direct-boot limitation and remove exactly-once claims for direct boot (2026-12-29).
- [x] Confirmed in F16 verification review (2026-12-29): normal-mode idempotence/redelivery tests
      remain green and no canonical doc promises direct-boot exactly-once.
- F4–F6 verification note (2026-12-29): D13/D7 unchanged; no direct-boot exactly-once promise was
  introduced in the updated remote documentation; final confirmation completed in F16.

### F6 — Conditional journal updates and reconcile/processor serialization (MED-03)

- [x] Make journal state updates conditional on expected states (`queued`/`received`/`executing`)
      and check affected row count; serialize reconcile and processor or use a shared lock/
      transaction; re-read the row before writing the marker.
- [x] Tests: `expireMissingPending` between read and marker leaves the row expired and reset
      uncalled; concurrent terminal update/redelivery; existing journal tests updated.
- Evidence (2026-12-29): `RemoteCommandDao.updateCommandState` requires expected states and
  processor callers check affected row counts; force reset re-reads the row before its marker.
  `RemoteJournalLock` serializes `RemoteCommandProcessor.processPending` and
  `RemoteSyncCoordinator` reconcile across engines; `DirectBootCommandDao`/`FakeRemoteCommandDao`
  implement conditional updates and outbox deferral. Local Room DAO query changes only (no schema/
  migration or Supabase SQL changes); direct-boot in-memory behavior remains under D13. Tests cover
  `expireMissingPending` between read and marker, expired debug-blocked rows, concurrent terminal
  update/redelivery, multi-engine single execution, reconcile lock wait, and ordered/bounded outbox
  chains. 337 JVM tests, builds, and 94 web tests passed locally; commit `e813bab`; CI runs
  `52464241854`/`52464241932` passed.

### F7 — Off-main trigger execution and backend timeout/isolation (HIGH-03; D14 option A)

- Owner decision D14: option A (background execution + timeout/watchdog + overall budget); former
  option C (process-per-backend isolation) is not adopted now.
- [x] Dispatch local trigger reset off the caller/main thread (goAsync/executor/foreground service
      preserving lock isolation, recast, and no P2P/remote construction) with single-flight
      preserved.
- [x] Add per-backend timeout/watchdog and an overall best-effort budget so a hung backend cannot
      block remaining applicable backends; avoid overlapping destructive calls and report timed-out
      attempts honestly (never as accepted/confirmed).
- [x] Tests: blocking/sleeping fake backend proves later backends run and the sequence is bounded;
      trigger dispatch is not on the main thread; lock-failure/recast behavior unchanged.
- Evidence (2026-12-29): local triggers now dispatch `TriggerAction.executeAsync` through
  `BackgroundTriggerDispatcher`; `Utils.fire` preserves gates/lock isolation/recast and constructs
  no P2P/remote objects. Broadcast/USB receivers use `goAsync()` with completion hooks;
  `LockJobService` keeps the job alive via `jobFinished`. `WipeOrchestrator` runs each backend
  attempt on a bounded watchdog worker (`WipeTimeoutPolicy`: 20s full reset, 60s best effort, 150s
  overall best-effort budget), reports `WipeOutcome.TIMED_OUT` honestly (never accepted/confirmed),
  continues to later backends, and uses the process-wide `WipeAttemptRegistry` to skip duplicate
  overlapping attempts of a backend whose prior worker is still running. `WipeOrchestratorTest`
  proves hung full-reset/best-effort fakes do not block later backends, late full-reset completion
  is not reported accepted, the overall budget bounds and skips remaining attempts, duplicate
  overlap is skipped, and sequences are time-bounded; `TriggerActionTest` proves off-caller
  dispatch, prompt return while reset blocks, and unchanged lock-failure/recast behavior. 370 JVM
  tests, `assembleDebug`, unsigned `assembleRelease`, and 94 web tests passed locally. Commit
  `2fb8ec1`; [Android CI run 52467686937](https://github.com/lateo-im/WastedFork/actions/runs/52467686937)
  and [wrapper validation run 52467687008](https://github.com/lateo-im/WastedFork/actions/runs/52467687008)
  succeeded.

### F8 — Hidden-API exemptions and DPM binder bridges (HIGH-04)

- [x] Fix exemption prefixes to cover nested binder classes (`$Stub`/package scope) and apply
      exemptions in both the Dhizuku and Device Owner binder bridges; do not mark exemptions
      applied on failure; surface explicit Unsupported/Failed and keep CLI fallback for
      provisioning.
- [x] JVM tests with fake nested reflection targets for prefix selection and exemption failure;
      record API 28–36 device-matrix validation as a tester gate (no device run during
      implementation).
- Evidence (2026-12-29): `HiddenApiExemptions` now uses the package-scoped prefix
  `Landroid/app/admin/` (covers `DevicePolicyManager`, `IDevicePolicyManager`, and nested
  `$Stub`/`$Stub$Proxy`), checks the boolean result of `addHiddenApiExemptions`, and returns
  explicit `Applied`/`NotRequired`/`Unsupported`/`Failed` without marking failure as applied
  (failures remain retryable). Shared `DpmBinderReflection` resolves the nested `$Stub` for both
  bridges. Dhizuku applies exemptions before owner resolution and surfaces typed
  `HiddenApiExemptionFailed/UnsupportedException` (mapped to `FAILED`); the Device Owner bridge
  applies exemptions and returns explicit `BinderProvisioningOutcome.Failed`/`Unsupported`, while
  `DeviceOwnerProvisioner` keeps the structured-shell `dpm set-device-owner` CLI fallback. JVM
  tests: `HiddenApiExemptionsTest` (fake nested classes/prefix selection, failure not applied,
  retry, unsupported), `DpmBinderReflectionTest` (fake nested `$Stub`/manager field),
  `DeviceOwnerBinderBridgeTest` (exemption failure/unsupported, compatible signatures,
  false/throw/missing method), `DhizukuWipeBackendTest`, and `DeviceOwnerProvisionerTest`
  (explicit failure + CLI fallback). No device or emulator was used; the Dhizuku/Device Owner
  binder matrix on API 28–36 is recorded as a tester gate in `TESTER_GUIDE.md`. No dependency
  changes (`hiddenapibypass` remains 6.1). 370 JVM tests, builds, and 94 web tests passed locally.
  Commit `2fb8ec1`;
  [Android CI run 52467686937](https://github.com/lateo-im/WastedFork/actions/runs/52467686937) and
  [wrapper validation run 52467687008](https://github.com/lateo-im/WastedFork/actions/runs/52467687008)
  succeeded.

### F9 — Partial outcome honesty and P2P ACK mapping (MED-01, LOW-05)

- [x] When Debug Mode turns ON mid best-effort after any `COMPLETED` attempt, return a partial
      outcome preserving completion and the blocked-before-completion report. (`ResetResult.Partial`
      carries the earlier report and `blockedBackendIds`; the message names the blocked remainder;
      the gate still makes zero calls to blocked backends.)
- [x] Map P2P ACK, remote terminal state, and notifications honestly (never "not executed" after
      destructive work): `Partial` sends P2P `partial` ACK, remote terminal `failed` with
      `best_effort_partial`, and a partial notification; `debug_blocked` ACK is now handled by
      `P2PController` with visible UI feedback (LOW-05).
- [x] Tests: `WipeOrchestratorTest`/`ResetExecutorTest` cover best-effort `COMPLETED` then Debug
      Mode ON and zero remaining calls; `P2PResetCommandHandlerTest` covers mapping/partial ACK and
      receiver messages for all statuses; `RemoteCommandProcessorTest` covers partial/blocked
      terminal state and notifications.
- Evidence (2026-12-29): `ResetResult.Partial` + `WipeOrchestrator.debugBlockedMidSequence`;
  `P2PResetCommandHandler.resetAckMessage` maps `confirmed`/`best_effort`/`partial`/
  `debug_blocked`/`declined`/`failed`; remote `Partial` persists `failed`+`best_effort_partial`
  and emits an honest partial event (Debug Mode gate unchanged, zero calls at blocked boundaries).
  401 JVM tests, `assembleDebug`, unsigned `assembleRelease`, and 94 web tests passed locally.
  Commit `e064d02`;
  [Android CI run 52471523714](https://github.com/lateo-im/WastedFork/actions/runs/52471523714) and
  [wrapper validation run 52471523812](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)
  succeeded.

### F10 — Crash-safe Device Owner provisioning snapshot recovery (MED-02)

- [x] Persist a pending snapshot marker in durable storage before writing setup state; recover and
      restore a pending snapshot on the next provisioner start/UI flow, clearing the marker only
      after verified restore; keep snapshot-null and restore-failure handling.
- [x] Tests: simulated process death between write and restore with a new provisioner instance;
      restore failure/mismatch surfaced with marker retained; marker persisted before setup write;
      snapshot-null; no account/profile/package cleanup.
- Evidence (2026-12-29): `PendingSetupSnapshotStore` +
  `SharedPrefsPendingSetupSnapshotStore` (synchronous `commit()`); `DeviceOwnerProvisioner`
  recovers pending snapshots before the idempotency check, restores with read-back verification,
  clears only after verified restore, and keeps the marker on failure/mismatch. Tests in
  `DeviceOwnerProvisionerTest` cover process-death recovery on a new instance, restore/verification
  failures, persistence failures, null snapshot, and production store commit/read failures.
  Commit `e064d02`;
  [Android CI run 52471523714](https://github.com/lateo-im/WastedFork/actions/runs/52471523714) and
  [wrapper validation run 52471523812](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)
  succeeded.

### F11 — Device Owner setup helper policy and documentation (MED-05; D12)

- Owner decision D12: keep legacy `Remove Profile` / `Disable Account Packages` helpers as an
  optional, explicit, setup-only exception; `DeviceOwnerProvisioner` stays unchanged and never
  deletes accounts/profiles/packages.
- [x] Document the policy and exception in DECISIONS/README/ARCHITECTURE/REVIEWS and include
      equivalent manual Android Settings instructions and destructive-effect warnings
      (2026-12-29).
- [x] Align UI warning/manual-entry copy if needed; add a guard/static test that
      `DeviceOwnerProvisioner` and trigger paths never call `removeManagedProfile`/`disablePackage`;
      redact account diagnostics logs (also F14). Optional guided setup automation remains a future
      enhancement candidate (D12).
- Evidence (2026-12-29): P2P setup UI dialogs now label both helpers optional/setup-only, include
  manual Settings instructions and destructive warnings, and cover manual-entry copy;
  `SetupHelperPolicyGuardTest` statically verifies the provisioner/trigger/P2P-reset/remote/wipe
  paths contain no `removeManagedProfile`/`disablePackage` calls or equivalent shell commands and
  that legacy call sites stay confined to `P2PNetworkFragment`. Account diagnostic log redaction
  is covered separately by F14. Commit `e064d02`;
  [Android CI run 52471523714](https://github.com/lateo-im/WastedFork/actions/runs/52471523714) and
  [wrapper validation run 52471523812](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)
  succeeded.

### F12 — Manual wipe port correctness and filesystem tests (MED-06)

- [x] Delete the contents of app data/cache rather than the root directory itself and report
      per-item outcomes truthfully; define an API 29 scoped-storage strategy within minSdk 24 /
      compileSdk 36 (no dependency/build-stack upgrades); include loose files in the external root
      and document directory coverage.
- [x] Extract an injectable filesystem/port seam; JVM tests with temporary/fake directories for
      partial failures, empty/missing dirs, and API branches; defer device checks to the approved
      matrix.
- Evidence (2026-12-29): `ManualWipeLocalPort`/`ManualWipeFileSystem` pure seam with per-item
  `CLEARED`/`EMPTY`/`MISSING`/`SKIPPED`/`FAILED` results; preserves data/cache root directories
  (including cache inside data), clears contents of known public directories, deletes loose
  external-root files and other top-level entries (including `Android/`); documented coverage.
  API 24–28 legacy permission, API 29 `requestLegacyExternalStorage="true"` + WRITE/READ maxSdk 29
  with runtime request, API 30+ All Files Access (`ManualStoragePolicy`). Tests:
  `ManualWipeBackendTest`, `ManualWipeLocalPortTest` (temp dirs/fake failures/API branches,
  manifest strategy). Device checks remain in the approved tester matrix (`TESTER_GUIDE.md`).
  Commit `e064d02`;
  [Android CI run 52471523714](https://github.com/lateo-im/WastedFork/actions/runs/52471523714) and
  [wrapper validation run 52471523812](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)
  succeeded.

### F13 — Root readiness reflects connection errors (LOW-02)

- [x] Return `UNAVAILABLE` when bind failed/timed out or the service disconnected/died; reset
      error state on close/retry; keep readiness non-prompting.
- [x] Tests with an injectable bind/connection seam: bind failure, timeout, disconnect, retry,
      close.
- Evidence (2026-12-29): `RootShellClient` now exposes an injectable
  `RootShellBinder`/`RootShellSession` seam (production libsu binder preserved) and tracks
  bind/connection error state. Readiness stays non-prompting (no bind or command execution),
  returns `UNAVAILABLE` after bind failure, timeout, disconnect, binding death, or UID/IPC
  failure, and clears error state on `close()`/`retry()`. `RootShellClientTest` (13 tests) covers
  bind failure, async bind failure, timeout with late connect ignored, disconnect, binding death,
  close, retry, non-root rejection, UID/IPC failure, and non-prompting readiness. 425 JVM tests,
  `assembleDebug`, unsigned `assembleRelease`, and 94 web tests passed locally; generated assets
  inspected and restored. Commit `c8eb1b5`;
  [Android CI run 52476206626](https://github.com/lateo-im/WastedFork/actions/runs/52476206626) and
  [wrapper validation run 52476206472](https://github.com/lateo-im/WastedFork/actions/runs/52476206472)
  succeeded.

### F14 — Redact account diagnostics logging (LOW-03)

- [x] Log only account counts/redacted package identifiers; never full `dumpsys account list`
      output; add a formatter/redaction test and static grep check.
- Evidence (2026-12-29): added pure `AccountDiagnosticsFormatter` producing counts and
  redacted/reduced package identifiers plus redacted profile names. `ShizukuManager` logs only
  summaries/redacted identifiers; raw `dumpsys account list`, full `dumpsys user` lines, account
  names/emails, and profile names are never written to logcat. Legacy setup helper return
  values/commands are unchanged (D12). `AccountDiagnosticsFormatterTest` covers counts, empty and
  malformed input, identifier/profile redaction, and a static grep guard over main sources
  rejecting raw account diagnostic logging. 425 JVM tests, builds, and 94 web tests passed
  locally; generated assets inspected and restored. Commit `c8eb1b5`;
  [Android CI run 52476206626](https://github.com/lateo-im/WastedFork/actions/runs/52476206626) and
  [wrapper validation run 52476206472](https://github.com/lateo-im/WastedFork/actions/runs/52476206472)
  succeeded.

### F15 — Async support/tier status refresh (LOW-04)

- [x] Compute one support+tier snapshot off the main thread and reuse it for Home and the Quick
      Settings tile; avoid duplicate `WipeBackends` construction/readiness calls; keep lifecycle
      cancellation safe.
- [x] Test seam/threading proving UI/tile readiness is not invoked on main; behavior unchanged.
- Evidence (2026-12-29): `WipeStatusProvider` captures one support+tier snapshot (single
  `WipeBackends` construction and readiness pass) and `DeviceAdminManager.getWipeStatusSnapshot()`
  feeds `getResetSupport()`/`getProtectionTier()`. `WipeStatusRefresh` evaluates on its IO
  dispatcher (never the caller/main thread) with lifecycle-cancellation-safe `launchInto`;
  `WipeStatusPresentation` rules are shared by the Home protection card (`MainFragment`, job
  cancelled in `onDestroyView`) and the Quick Settings tile (`TileService`, scope cancelled in
  `onDestroy`). `WipeStatusRefreshTest` covers off-main evaluation, single snapshot reuse,
  callback threading, cancellation suppression, failure fallback, and a source guard for the
  shared async path. 425 JVM tests, builds, and 94 web tests passed locally; generated assets
  inspected and restored. Commit `c8eb1b5`;
  [Android CI run 52476206626](https://github.com/lateo-im/WastedFork/actions/runs/52476206626) and
  [wrapper validation run 52476206472](https://github.com/lateo-im/WastedFork/actions/runs/52476206472)
  succeeded.

### F16 — Verification closure, tester program, and pre-stable gate (all remaining findings)

**Status:** Complete (2026-12-29). **Pre-stable gate: automated batches F1–F16 complete; project
owner/tester sign-off pending.** `v4.0.0` remains a pre-release; F16 does not promote, tag, or
change release assets.

- [x] Create tester guidance and report template (`docs/orchestrator/TESTER_GUIDE.md`,
      `docs/orchestrator/TESTER_REPORT_TEMPLATE.md`): non-destructive debug-build checks on
      non-sacrificial hardware (Debug Mode ON only), destructive sacrificial-hardware matrix,
      required report fields, and redaction rules (D14; 2026-12-29).
- [x] Close remaining test gaps from `REVIEWS.md`: audit each F1–F15 gap; add full P2P ingress-gate
      coverage (revoked/unpaired/unauthenticated transport, message identity, paired pin checks)
      and Shizuku readiness coverage (pure non-prompting resolver/state/exception tests plus
      explicit `UNAVAILABLE` backend readiness); confirm normal-mode idempotence/redelivery tests
      and no direct-boot exactly-once documentation promise (F5/F16). Remaining device/binder
      checks stay in the approved tester matrix.
- [x] Align remaining documentation inconsistencies (outbox bounded retries only re-deliver server
      notifications and never retry the local wipe; manual port tests described as pure/local
      filesystem seam with device checks in the tester matrix; README/DECISIONS/ARCHITECTURE/
      RELEASE/AGENTS aligned with owner decisions D10–D14 and pre-stable status); update
      `REVIEWS.md` status/evidence.
- [x] Run equipped/CI gates: web tests, `testDebugUnitTest`, `assembleDebug`, unsigned
      `assembleRelease`; record evidence. Keep `v4.0.0` pre-release until the project owner
      approves stable promotion and tester coverage/sign-off (D9/D14/OPEN-2).
- Evidence (2026-12-29): non-destructive local gates — `testDebugUnitTest` 442/442 (48 suites; new
  `P2PIngressGateTest` 10, `ShizukuReadinessTest` 6, `ShizukuWipeBackendTest` +1), `assembleDebug`,
  unsigned `assembleRelease`, web tests 94/94; generated assets inspected and restored. F1–F15 gaps
  re-verified one by one (`PreferenceMirrorFreshnessTest`, `DebugModeStateModelTest`/
  `RemoteBootPolicyTest`, `WipeOrchestratorTest`/`TriggerActionTest`, hidden-API/bridge tests,
  `DeviceOwnerProvisionerTest`, `RemoteCommandProcessorTest`/`RemoteSyncCoordinatorTest`/
  `DirectBootCommandDaoTest`, `ManualWipeLocalPortTest`, `RootShellClientTest`, new
  `P2PIngressGateTest`/`ShizukuReadinessTest`); detailed evidence in `REVIEWS.md` F16 section.
  Docs aligned in README/DECISIONS/ARCHITECTURE/RELEASE/CHANGELOG/AGENTS/TESTER_GUIDE/
  VERIFICATION; `v4.0.0` remains pre-release with owner/tester sign-off pending. Commit `40426d9`;
  [Android CI run 52479500994](https://github.com/lateo-im/WastedFork/actions/runs/52479500994) and
  [wrapper validation run 52479500990](https://github.com/lateo-im/WastedFork/actions/runs/52479500990)
  succeeded.

## Second review (review-2) fix batches (2026-12-29)

Source: `evidence/review-2.md` (local gitignored full report) and public-safe register in
[`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md). Verdict: **NO-GO** for freezing
`204d345` / v4.0.1. `v4.0.0` is marked **OUTDATED**. Execute F17–F19 in order; then run the F20
verification gate before any version bump, signing, or refreshed pre-release. Do not promote to
stable; tester coverage/sign-off remains required (D9/D14/OPEN-2).

### F17 — Debug Mode startup reconciliation and unlocked storage robustness (NEW-01, NEW-07, NEW-08 storage/tests)

**Status:** Complete (2026-12-29); F20 verified — review-5 GO. `v4.0.0` remains historical marked
OUTDATED.

- [x] Fix startup/unlock reconciliation between credential-protected state and the DPS mirror:
      direct-boot `debug_mode_on`/`debug_mode_off` must survive unlock; conflicting valid values
      follow one explicit authority/order; corrupt, initialized-empty, wrong-type, or unreadable
      credential state must never be overwritten to `false` by a valid mirror value. Keep Debug Mode
      fail-closed and propagate failed reconciliation outcomes to callers/UI/logs.
- [x] Harden unlocked trigger/startup reads when the credential-protected store throws: use the
      fresh DPS mirror where safe or produce a controlled fail-closed/DebugBlocked outcome; never
      leak an unhandled exception from `Utils.fire` or `Application.initializeAfterUnlock`.
- [x] Storage/test hardening from NEW-08: add mirror-only rollback tests; handle/verify mirror write
      failures for non-Debug settings; reduce main-thread synchronous-commit jank where possible
      without weakening DPS write-through freshness.
- [x] Tests: direct-boot `debug_mode_on` then unlock preserves ON; symmetric direct-boot
      `debug_mode_off`; corrupt/initialized-empty/wrong-type CE plus valid DPS `false` stays
      fail-closed ON (or explicit failure, never `false`); credential-store `readThrows`;
      mirror-only rollback; startup ordering sequence.
- Evidence (2026-12-29): shared `UnlockReconciliation` startup sequence (reconcile Debug Mode with
  explicit DPS-mirror authority for valid explicit conflicts, safe apply/sync, returned/logged
  failure result and UI warning) wired into `Application`, `RestartReceiver`, and
  `ForegroundService`; `Preferences`/`RemoteBootPolicy` fail-closed reconciliation never overwrites
  corrupt/initialized-empty/wrong-type/unreadable credential state with `false`; unlocked non-Debug
  reads and credential-open failures fall back to the fresh DPS mirror while Debug Mode stays
  fail-closed ON; `Utils.fire` routes unreadable trigger configuration through controlled
  fail-closed parameters and the Debug Mode gate; non-Debug writes verify commit/read-back and
  surface mirror failures; Recast text writes debounce/flush and skip unchanged values. New tests:
  `UnlockReconciliationTest` (10: direct-boot on/off survival, initialized-empty/wrong-type/
  unreadable/construction-failure fail-closed, mirror-only and marker-only rollback, applyTo
  guard), `RobustPreferencesTest` (4: credential `readThrows` mirror fallback + DebugBlocked zero
  calls, trigger parameter fail-closed path, non-Debug mirror commit/read-back failure surfacing);
  456 JVM tests total (50 suites), `assembleDebug`, unsigned `assembleRelease`, 94 web tests passed
  locally; generated assets inspected and restored. Commit `2c9f19c`;
  [Android CI run 52545082351](https://github.com/lateo-im/WastedFork/actions/runs/52545082351) and
  [wrapper validation run 52545082163](https://github.com/lateo-im/WastedFork/actions/runs/52545082163)
  succeeded. Non-destructive only; device/binder gates remain per `TESTER_GUIDE.md`
  (D9/D14/OPEN-2).

### F18 — Local trigger process anchoring and P2P local reset off-main (NEW-02, NEW-03; NEW-04 reclassified)

**Status:** Complete (2026-12-29); NEW-04 rejection corrected in F18-corr below; F20 verified —
review-5 GO. `v4.0.0` remains historical marked OUTDATED.

- [x] Anchor the local-trigger destructive sequence to a foreground/process-important component
      (e.g. dedicated foreground service/action) instead of unanchored daemon threads; complete
      broadcast/USB `goAsync()` after handoff rather than after the whole multi-minute budget;
      Activity triggers start the anchor and finish; preserve gates, lock isolation, recast, and no
      P2P/remote object construction. Update tester gate for real lifecycle/ANR checks.
- [x] ~~Enforce single-flight/coalescing at trigger dispatch so a second local trigger arriving
      while one is active is rejected/coalesced and completes promptly, instead of queueing a
      second wipe after the first finishes.~~ **Superseded by D15/F18-corr:** owner decision D15
      reclassified NEW-04 as not a defect; duplicate local triggers are accepted and queued
      sequentially (see F18-corr below).
- [x] Move explicit P2P local reset (`P2PNetworkFragment`/`RemoteControlManager`) off the main
      thread with lifecycle-safe callback/result handling; keep the UI confirmation and message
      behavior; add threading/seam tests.
- Evidence (2026-12-29): dedicated non-exported direct-boot-aware `TriggerExecutionService`
      (`specialUse` FGS type on API 34+, `startForeground` before task consumption, no P2P/remote
      imports) with framework-free `TriggerTaskRegistry`/`AnchoredTriggerDispatcher`/
      `TriggerServiceRunner` and single background fallback only if the foreground launch is
      refused; `TriggerAction.executeAsync` adds `onHandoff` (receivers/USB/JobService complete
      `goAsync()`/`jobFinished` promptly at handoff); Activity triggers start the anchor then
      finish. (F18's initial NEW-04 `TriggerFlightGate` rejection was reclassified by D15 and
      removed in F18-corr below.) Explicit P2P local
      reset runs off-main via `P2PLocalResetRunner` (`lifecycleScope`/IO) with main-thread delivery
      only when the fragment is added and has a view; confirmation/messages unchanged. New tests:
      `TriggerExecutionAnchorTest` (6: single handoff/order, fallback once, failure propagation,
      service runner once/sequential idle, static anchor/lifecycle guard),
      `P2PLocalResetRunnerTest` (3: IO execute + main delivery, detached-host suppression, static
      guard), `TriggerActionTest` +4 (handoff prompt, ignored trigger handoff, duplicate trigger
      while first blocked on latch, dispatch failure prompt completion; duplicate test updated by
      F18-corr to sequential full execution), `ForegroundSubsystemsTest` +1
      (trigger FGS mask). 470 JVM tests total (52 suites), `assembleDebug`, unsigned
      `assembleRelease`, and 94 web tests passed locally; generated assets inspected and restored.
      Non-destructive only; real lifecycle/ANR/cached-process checks added to `TESTER_GUIDE.md`
      (D9/D14/OPEN-2). Commit `3457834`;
      [Android CI run 52552820371](https://github.com/lateo-im/WastedFork/actions/runs/52552820371)
      and [wrapper validation run 52552820497](https://github.com/lateo-im/WastedFork/actions/runs/52552820497)
      succeeded.

### F18-corr — Accept and queue duplicate local triggers (D15; corrects NEW-04)

**Status:** Complete (2026-12-29); F20 verified — review-5 GO. `v4.0.0` remains historical marked
OUTDATED.

- [x] Record owner decision D15 in `DECISIONS.md` (linked to D13/D14) and update the superseded part
      of D14: a double wipe is acceptable and preferable to a missed wipe, so a recognized local
      trigger is never rejected, suppressed, or coalesced merely because another local trigger is
      active. Remove `TriggerFlightGate`/`Outcome.duplicateRejected` and the related dispatch and
      `Utils.fire` handling; keep the foreground service anchor, prompt handoff, Debug Mode gate,
      lock isolation, recast, no P2P/remote dependency, and the process-wide `ResetExecutor` lock
      plus `WipeAttemptRegistry` unchanged.
- [x] Accept a second valid local trigger while the first is active and queue it on the
      foreground/fallback single-thread anchor so it runs its own complete lock/reset/recast
      sequence after the first (two sequential attempts, not one). Update tests: first action
      blocked on a latch, second dispatched with prompt handoff, and after release both complete
      (2 dispatch, 2 lock, 2 reset, 2 recast); add a static guard against reintroducing the
      rejection gate.
- [x] Reclassify REVIEWS NEW-04 as "Reclassified — not a defect (owner D15); F18 rejection removed
      in F18-corr; F20 verification pending" and align AGENTS/ARCHITECTURE/README/TESTER_GUIDE/
      CHANGELOG/VERIFICATION/REVIEWS.
- Evidence (2026-12-29): `TriggerFlightGate`/`Outcome.duplicateRejected` removed from
  `TriggerAction`/`TriggerDispatcher`/`Utils.fire`; `TriggerActionTest` proves a second valid local
  trigger while the first is blocked on a latch is accepted, dispatched with prompt handoff, and
  runs after release (2 dispatch, 2 lock, 2 reset, 2 recast, ordered
  first-lock → first-reset → first-recast → second-lock → second-reset → second-recast);
  `TriggerExecutionAnchorTest` static guard rejects reintroducing the gate. D15 recorded in
  DECISIONS (D14 updated only for the superseded dispatch-rejection part) and
  AGENTS/ARCHITECTURE/README/TESTER_GUIDE/CHANGELOG/VERIFICATION/REVIEWS aligned. Local gates:
  `testDebugUnitTest` 470/470 (52 suites, 0 failures/errors/skips), `assembleDebug`, unsigned
  `assembleRelease`, web tests 94/94; generated assets inspected and restored. Non-destructive only;
  sequential duplicate-trigger checks remain tester gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2).
  Commit `d9617ca`;
  [Android CI run 52557284568](https://github.com/lateo-im/WastedFork/actions/runs/52557284568) and
  [wrapper validation run 52557284375](https://github.com/lateo-im/WastedFork/actions/runs/52557284375)
  succeeded.

### F19 — Timeout outcome honesty, outbox chain blocking, remaining UI/test closure (NEW-05, NEW-06, NEW-08 remaining)

**Status:** Complete (2026-12-29); F20 verified — review-5 GO. `v4.0.0` remains historical marked
OUTDATED.

- [x] Treat `TIMED_OUT` attempts as possibly destructive for outcome wording: `TIMED_OUT` followed
      by Debug Mode ON must not report "no destructive work"; return an honest partial/neutral
      outcome and pass report/attempt details into P2P ACK mapping. Add root/ACK/remote tests.
- [x] Stop the outbox transition chain for a command after `Drop` or exhausted attempts; do not send
      later transitions out of order; add tests for fatal first transition and max-attempt
      exhaustion.
- [x] Complete remaining NEW-08 items: cancel tile status refresh in `onStopListening`/lifecycle,
      close leftover test gaps, update public-safe `REVIEWS.md`/`ROADMAP.md` evidence and any
      affected docs/CHANGELOG.
- Evidence (2026-12-29): `WipeOrchestrator` treats completed or timed-out attempts as possibly
  destructive at mid-sequence Debug Mode boundaries, returning `Partial` with the preserved report
  and blocked remaining backend IDs (including full-reset timeouts and all remaining full-reset +
  best-effort IDs) and timeout-safe wording; timed-out full resets in best-effort results report the
  factory reset as unconfirmed, and failure messages prefer timeout details. P2P
  `P2PResetCommandHandler.ExecutionResult` carries the `WipeReport`, attempted backend IDs/outcome
  summaries, and a possibly-destructive flag; `RemoteControlManager` sends these in `RESET_ACK` and
  `P2PController` passes them to `resetAckMessage`, which never claims "no destructive work"/"not
  executed" after timed-out attempts (defensive `DebugBlocked`+timeout mapping also becomes honest
  `partial`). Remote `force_reset` maps timeout `Partial` (and defensive timeout `DebugBlocked`) to
  terminal `failed` + `best_effort_partial` with honest events. `RemoteSyncCoordinator.drainOutbox`
  cancels and removes the rest of a command's transition chain on `Drop`, malformed entry, or
  exhausted `maxAttempts` and blocks later entries in the same drain; new query-only
  `RemoteCommandDao.deleteOutboxForCommand` implemented by Room/DirectBoot/Fake DAO (no schema
  change). NEW-08 tile lifecycle is handled by JVM-testable `TileStatusRefreshCoordinator`:
  `TileService` cancels the in-flight refresh in `onStopListening`/`onDestroy`, suppresses late
  results, gates apply on active listening lifecycle, and null-checks `qsTile` before updating.
  New tests: `WipeOrchestratorTest` +3 (best-effort timeout + Debug ON, full-reset timeout + Debug
  ON coherent blocked IDs, timeout best-effort wording), `ResetExecutorTest` +1,
  `P2PResetCommandHandlerTest` +2 (report propagation/ACK mapping, timeout report never "no
  destructive"), `RemoteCommandProcessorTest` +2 (timeout partial terminal/event, timeout
  DebugBlocked honest), `RemoteSyncCoordinatorTest` +2 (Drop chain stop, maxAttempts chain stop
  without out-of-order sends), `DirectBootCommandDaoTest` +1 (per-command outbox delete),
  `TileStatusRefreshCoordinatorTest` (5: delivery/failure, stop cancellation/late suppression,
  restart stale-result suppression, destroy suppression, static guard) and
  `WipeStatusRefreshTest` static guard extended for tile lifecycle/null checks. 486 JVM tests total
  (53 suites), `assembleDebug`, unsigned `assembleRelease`, web tests 94/94 passed locally;
  generated assets inspected and restored. Non-destructive only; device/tester gates remain per
  `TESTER_GUIDE.md` (D9/D14/OPEN-2). Commit `0d89bc4`;
  [Android CI run 52562204046](https://github.com/lateo-im/WastedFork/actions/runs/52562204046) and
  [wrapper validation run 52562203996](https://github.com/lateo-im/WastedFork/actions/runs/52562203996)
  succeeded.

### F20-fix — Review-3 residual fixes (R-1–R-5)

**Status:** Complete (2026-12-29); F20 verified — review-5 GO. `v4.0.0` remains historical marked
OUTDATED; no version bump, tag, or release by F20-fix.

- [x] **R-1 (Recast debounce):** replace the single pending text-write runnable with per-field
      pending writes so editing one Recast field within 250 ms cannot cancel another field's
      write; preserve flush on `onPause`/`onDestroyView` and synchronous DPS write-through; extract
      a pure JVM-testable helper and test two fields edited <250 ms persisted in order, flush on
      pause/destroy, and DPS write-through freshness.
- [x] **R-2 (TriggerExecutionService race):** serialize start-id registration, `runner.submit`,
      and idle `stopSelf` with one lock shared by the service lifecycle and runner so the service
      cannot stop/remove foreground while a second queued trigger (D15) is starting or active;
      handle `runner.submit` failure; preserve D15 (duplicates accepted/queued, no rejection/
      coalescing, no `TriggerFlightGate`) and the foreground anchor. Add JVM lifecycle/boundary
      tests and update the tester double-trigger gate for the first-finish/second-start boundary.
- [x] **R-3 (P2P partial ACK wording):** when a full-reset attempt is `TIMED_OUT`, never claim
      "full factory reset was not initiated"; use "not confirmed"/timeout-safe wording coherent
      with `WipeOrchestrator` and remote outcomes. Add a `Partial` + full-reset `TIMED_OUT` ACK
      mapping test asserting no "not initiated"/"not executed"/"no destructive work" and presence
      of "timed out"/"not confirmed".
- [x] **R-4 (reconciliation warning UI):** differentiate the `MainFragment` reconciliation warning
      by result Debug Mode state/failure type (or neutral wording) so it never says "Debug Mode
      stays ON" when that is not true; add a pure helper/test plus static wiring guard.
- [x] **R-5 (architecture wording):** replace `ARCHITECTURE.md` "ignored/rejected" with "ignored
      (disabled/bit off) or dispatch failed"; review related docs/tests for other residual D15/
      F18-corr rejection wording.
- Evidence (2026-12-29): `KeyedTextWriteDebouncer` + `RecastFragment` per-field wiring;
  `TriggerServiceRunner` shared-lock idle callback + `TriggerServiceLifecycle` (service delegates,
  submits failures handled under lock); `P2PResetCommandHandler` partial/best-effort timeout
  wording; `UnlockReconciliationWarning` helper + `MainFragment` wiring; ARCHITECTURE wording
  updated. New/extended tests: `RecastTextWriteDebounceTest` (5), `TriggerExecutionAnchorTest`
  (+5 lifecycle/boundary/failure/unknown-start tests, static guard updated),
  `P2PResetCommandHandlerTest` (+1 full-reset timeout partial ACK),
  `UnlockReconciliationTest` (+2 warning helper/static guard); 499 JVM tests (54 suites), 0
  failures/errors/skips, `assembleDebug`, unsigned `assembleRelease`, and 94 web tests passed
  locally; generated assets inspected and restored. Non-destructive only; device/tester gates
  remain per `TESTER_GUIDE.md` (D9/D14/OPEN-2). Commit `fd5e0f0`;
  [Android CI run 52570607008](https://github.com/lateo-im/WastedFork/actions/runs/52570607008) and
  [wrapper validation run 52570607005](https://github.com/lateo-im/WastedFork/actions/runs/52570607005)
  succeeded.

### F20-fix2 — Review-4 residual fixes (N-1–N-3)

**Status:** Complete (2026-12-29); F20 verified — review-5 GO. `v4.0.0` remains historical marked
OUTDATED; no version bump, tag, or release by F20-fix2.

- [x] **N-1 (timeout-aware mixed partial wording):** in `WipeOrchestrator.debugBlockedMidSequence`,
      never use the "full factory reset was not initiated" partial wording when attempts contain a
      `TIMED_OUT` (in particular a full-reset timeout); a mixed `TIMED_OUT` + `COMPLETED` sequence
      reports the completed best-effort work, the timeout/possibly destructive work, and "full
      factory reset was not confirmed". In `P2PResetCommandHandler.resetAckMessage` the `partial`
      branch filters misleading "not initiated"/"not executed"/"no destructive work" reasons when
      report/attempts are timeout or possibly destructive; `RemoteCommandProcessor.partialWipeMessage`
      applies the same filter. Tests cover the real mixed orchestrator path, P2P `mapResult` + ACK
      mapping, and the remote `COMMAND_FAILED` event.
- [x] **N-2 (remote BestEffort timeout wording):** `RemoteCommandProcessor.emitForceResetOutcome`
      for `ResetResult.BestEffort` now derives the event message from `result.message`/report via a
      timeout-aware helper so a best-effort result with a timed-out full reset says "timed
      out"/"full factory reset was not confirmed" and never "not initiated"/"not executed"/"no
      destructive work"; misleading messages fall back to timeout-safe wording. Terminal local state
      `failed` and outbox result code `best_effort` are preserved and documented. Tests cover the
      timeout event/terminal mapping and the misleading-message fallback.
- [x] **N-3 (documentation alignment):** `RELEASE.md` status table/banner/notes aligned to
      review-3/R-1–R-5, F20-fix, review-4/N-1–N-3 and F20-fix2 while `v4.0.0` remains OUTDATED and
      the F20 gate stays pending; no version/tag/release change.
- Evidence (2026-12-29): `WipeOrchestrator` timeout-aware mixed partial constant/selection; P2P
  partial ACK reason filtering; remote `partialWipeMessage` filter + `bestEffortWipeMessage`
  helper; `ARCHITECTURE.md` contracts and status docs aligned (D10–D15 unchanged). New/extended
  tests: `WipeOrchestratorTest` +1 (mixed full-reset timeout + best-effort completion + Debug Mode
  ON wording), `P2PResetCommandHandlerTest` +2 (real mixed orchestrator `mapResult`/ACK wording,
  misleading partial reason filter), `RemoteCommandProcessorTest` +4 (BestEffort timeout
  event/terminal, misleading BestEffort report fallback, real mixed Partial remote event,
  misleading Partial reason filter). 506 JVM tests (54 suites), 0 failures/errors/skips,
  `assembleDebug`, unsigned `assembleRelease`, and 94 web tests passed locally; generated assets
  inspected and restored. Non-destructive only; device/tester gates remain per `TESTER_GUIDE.md`
  (D9/D14/OPEN-2). Commit `d02d7d4`;
  [Android CI run 52579110989](https://github.com/lateo-im/WastedFork/actions/runs/52579110989) and
  [wrapper validation run 52579111132](https://github.com/lateo-im/WastedFork/actions/runs/52579111132)
  succeeded.

### F20 — Review-2/review-3/review-4 verification gate and v4.0.1 readiness (NEW-01–NEW-08, R-1–R-5, N-1–N-3)

**Status:** Complete (2026-12-29; review-5 **GO** on `72c4c87`). F17–F19, F18-corr, F20-fix and
F20-fix2 are complete and verified. `v4.0.0` remains historical marked OUTDATED/SUPERSEDED; v4.0.1
is published as a pre-release (see the Release 4.0.1 section below).

- [x] Run an independent focused verification review of F17–F19 + F18-corr + F20-fix + F20-fix2
      against `evidence/review-2.md`, `evidence/review-3.md` and `evidence/review-4.md`; triage any
      residual/new finding; all blockers, regressions, and residual findings R-1–R-5 and N-1–N-3
      closed or explicitly accepted by the owner and recorded in REVIEWS/DECISIONS. **Evidence:**
      review-5 (`evidence/review-5.md`, local gitignored) returned **GO** on `72c4c87`; N-1/N-2/N-3
      verified/closed; R-1–R-5 and NEW-01–NEW-08/D15 closed; no Critical/High/Medium/Low finding;
      only non-blocking Info-1/Info-2/Info-3 recorded and received in the v4.0.1 preparation.
- [x] Verify alignment with D15/F18-corr: duplicate local triggers are accepted and queued
      sequentially with no `TriggerFlightGate`/`duplicateRejected`, while the process-wide
      `ResetExecutor` lock and `WipeAttemptRegistry` remain for genuinely simultaneous or
      overlapping orchestration; verify the R-2 serialized service lifecycle and FGS anchor.
      Confirmed by review-5 (no production `TriggerFlightGate`/`duplicateRejected`; R-2 lifecycle
      and FGS anchor verified).
- [x] Confirm full gates green (web, JVM, debug APK, unsigned release APK, CI + wrapper validation)
      and update REVIEWS/ROADMAP before version bump. Only after F20 prepare `v4.0.1` (versionCode
      46), update CHANGELOG/README/RELEASE; signing with the local keystore, verification, tag, and
      publication of a new pre-release remain the release-owner's next steps; mark `v4.0.0`
      outdated/historical. Do not promote stable without owner approval and tester coverage/sign-off.
      **Evidence:** review-5 verified CI on `d02d7d4` (Android CI `52579110989`, wrapper validation
      `52579111132`) and `72c4c87` (Android CI `52580212649`, wrapper validation workflow run #45);
      v4.0.1 preparation local gates and CI evidence are in the section below and `RELEASE.md`.
- **F20 evidence:** review-5 GO (`evidence/review-5.md`, local gitignored); code base `72c4c87`;
  gates after the v4.0.1 preparation (Info-2/Info-3) — 507 JVM tests / 54 suites, 94 web tests,
  `assembleDebug`, unsigned `assembleRelease`; release preparation commit `b058487` passed Android CI
  run `52585823880` and wrapper validation run `52585823832`.

## Release 4.0.1 publication (2026-12-29)

**Status:** **Pre-release published.** Tag `v4.0.1` at `57f8e1188f13c9407282864df2dbe1f3e99bdd15`;
[GitHub pre-release WastedFork v4.0.1](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1)
with signed release APK, debug tester APK, and checksum files. `v4.0.0` is
historical/**OUTDATED/SUPERSEDED**; stable promotion remains gated by project-owner approval and
tester coverage/sign-off (D9/D14/OPEN-2). Review-5 GO closed F20 on `72c4c87`.

- [x] Record review-5/F20 closure (GO) in REVIEWS/ROADMAP/AGENTS/VERIFICATION/TESTER_GUIDE/
      docs index/DECISIONS; update NEW/R/N rows to Closed/Verified (F20, review-5 GO).
- [x] Bump `versionCode` 45→46 / `versionName` 4.0.0→4.0.1 in `app/build.gradle`; update
      `web/package.json` and `web/env-config.mjs` to 4.0.1. No change to applicationId, package,
      minSdk/compileSdk/targetSdk, dependencies, or build stack.
- [x] Consolidate `CHANGELOG.md` into `WastedFork v4.0.1` (December 29, 2026); update `README.md`
      title/lineage/release banner/hardening/upgrade/tester notes; rewrite
      `docs/orchestrator/RELEASE.md` for 4.0.1/versionCode 46 ("Prepared — awaiting
      signing/tag/publication"; Info-1 test count); keep SQL/schema unchanged (3.0.0/schema 1, no
      database update or dashboard redeploy).
- [x] Receive review-5 Info notes: Info-1 test count in RELEASE; Info-2 `Utils.logResetResult`
      partial prefix aligned to `Partial wipe outcome: <message>`; Info-3 non-timeout BestEffort
      wording regression test in `RemoteCommandProcessorTest`.
- [x] Local non-destructive gates: `testDebugUnitTest` 507/507 (54 suites, 0 failures/errors/skips),
      `assembleDebug` (`Wasted-v4.0.1-debug.apk`), unsigned `assembleRelease`
      (`Wasted-v4.0.1-unsigned.apk`), web tests 94/94; generated assets inspected and restored.
      Release preparation commit `b058487` passed
      [Android CI run 52585823880](https://github.com/lateo-im/WastedFork/actions/runs/52585823880)
      (web tests, JVM tests, debug APK, unsigned release APK) and
      [wrapper validation run 52585823832](https://github.com/lateo-im/WastedFork/actions/runs/52585823832).
- [x] Local-keystore signing (`assembleSignedRelease`), `apksigner`/`aapt2` verification, SHA-256
      checksums, tag `v4.0.1`, GitHub pre-release publication with signed release APK + debug tester
      APK and checksums. Signed release `Wasted-v4.0.1.apk` (20,814,592 bytes; SHA-256
      `205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a`; signer certificate SHA-256
      `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`, same key as v4.0.0;
      `apksigner` v2 verified; `aapt2` versionCode 46/versionName 4.0.1) and debug
      `Wasted-v4.0.1-debug.apk` (25,055,485 bytes; SHA-256
      `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7`; Android debug certificate)
      uploaded with `.sha256` files; downloaded assets re-hashed and matched. Keystore properties and
      keystore remained gitignored and were never committed or uploaded. `v4.0.0` release page marked
      SUPERSEDED/OUTDATED. Unsigned APK was not published.
- [ ] Tester coverage/sign-off and project-owner stable-promotion approval (D9/D14/OPEN-2);
      `v4.0.1` remains a published pre-release until then.

**Evidence (2026-12-29):** review-5 GO (`evidence/review-5.md`, local gitignored) closed F20;
release preparation commit `b058487` (`release: prepare v4.0.1 post-review hardening`) and docs
commit `57f8e11` (tagged `v4.0.1`) pushed to `origin/mod`. CI: Android CI `52585823880` / wrapper
`52585823832` on `b058487`; Android CI `52587512879` / wrapper `52587512901` on `57f8e11`, all
green. Local gates: 507 JVM tests / 54 suites, 94 web tests, `assembleDebug`, unsigned
`assembleRelease`; generated assets inspected and restored; `assembleSignedRelease`, certificate and
version verification, tag, pre-release and asset re-hash checks passed as recorded in `RELEASE.md`.
`v4.0.0` was marked SUPERSEDED/OUTDATED on its release page; no stable promotion occurred.

## Feature — Environment capability verification & setup guide (owner request 2026-12-30; D16)

**Status:** E1 (core) implemented (2026-12-30); E2 (in-app setup guide UI) implemented
(2026-12-31); independent review-6 (2026-12-31) returned **NO-GO** on `7872d61`, and fix batch
**F21** addresses all review-6 findings; Italian localization (owner request 2026-12-31) is
implemented (F22). Independent review-7 on `4144bb1` (F21 + F22) returned **GO** to prepare the
next feature release with no Critical/High/Medium finding (Low-1/Low-2 fixed in the v4.1.0
preparation; Info-1/Info-2/Info-3 documented non-blocking). E1 + E2 + F21 + F22 are included in
**WastedFork v4.1.0** (`versionCode 47`, `versionName 4.1.0`; published as a pre-release
2026-12-31, tag `v4.1.0` at `5713df8`, release id `505090452`; see Release 4.1.0 section below);
`v4.0.1` remains the historical, unchanged published pre-release. Local gates: 589 JVM tests / 61
suites, web 94/94, `assembleDebug`, unsigned/signed release builds. D10–D16 unchanged. The parallel
wipe/cancellation scheduler remains deferred to the next release (not implemented in v4.1.0).

**Goal:** show the user which wipe/setup backends are usable now and which can be
installed/activated without pre-formatting the device (Android/API, Device Owner/Profile
Owner/org-owned/Device Admin, Shizuku, Dhizuku, root, storage access, Device Owner blockers where
reliably detectable), as a reliable basis for the in-app setup guide. This is advisory
UI/guide/status only: **never an aggregate veto**, never consulted by `WipeOrchestrator`,
`ResetExecutor`, triggers, or backends; orchestration remains sequential and backends continue to
self-check in `readiness()`/`attempt()`.

**Files (E1):**

- New `app/src/main/java/me/lucky/wasted/admin/environment/`: `EnvironmentModel.kt`,
  `EnvironmentEvaluator.kt`, `EnvironmentBlockerParser.kt`, `EnvironmentProbe.kt`,
  `AndroidEnvironmentProbe.kt`.
- New tests under `app/src/test/java/me/lucky/wasted/admin/environment/`:
  `EnvironmentEvaluatorTest.kt`, `EnvironmentBlockerParserTest.kt`, `EnvironmentProbeTest.kt`,
  `EnvironmentProbeGuardTest.kt`.
- `app/src/main/AndroidManifest.xml`: package-visibility `<queries>` entries for Dhizuku and known
  root managers (no new permission or dependency).
- Docs: `DECISIONS.md` (D16), `ARCHITECTURE.md`, `README.md`, `CHANGELOG.md` (Unreleased),
  `TESTER_GUIDE.md`, `VERIFICATION.md`, `ROADMAP.md`.

**Files (E2):**

- New `app/src/main/java/me/lucky/wasted/admin/environment/EnvironmentGuidancePresenter.kt` (pure
  ordering/labels/recommended actions/callouts/details formatting) and `EnvironmentGuideRefresh.kt`
  (lifecycle-safe delivery wrapper matching `WipeStatusRefresh`).
- `fragment/MainFragment.kt`: Home setup-guide card consuming `AndroidEnvironmentProbe.load()` +
  `EnvironmentEvaluator.evaluate` + `EnvironmentGuidancePresenter`; Device Owner is the first,
  first-class card visible even when Shizuku is not ready; existing explicit setup actions kept.
- `p2p/P2PNetworkFragment.kt`: setup card aligned to the same assessment/presenter; legacy D12
  helpers remain in the P2P setup wizard (unchanged, setup-only).
- Layouts/strings: `fragment_main.xml`, new `item_environment_path.xml`,
  `fragment_p2p_network.xml`, `strings.xml`.
- New tests: `EnvironmentGuidancePresenterTest.kt`, `EnvironmentGuideRefreshTest.kt`; extended
  `EnvironmentProbeGuardTest.kt` (all trigger/backend files never reference environment guidance).
- Docs: `DECISIONS.md` (D16), `ARCHITECTURE.md` §6, `README.md`, `CHANGELOG.md` (Unreleased),
  `TESTER_GUIDE.md`, `VERIFICATION.md`, `AGENTS.md`, `ROADMAP.md`.

### E1 — Core model, pure evaluator, read-only probe, JVM tests

- [x] Define pure, testable `EnvironmentSnapshot`/model: SDK/Android version; Device Owner/Profile
      Owner/org-owned/Device Admin (Wasted plus other-owner signal); Shizuku
      installed/running/permission/shell connected; Dhizuku installed/initialized/permission
      (API < 26 unsupported); root granted plus detected root manager without prompt; external
      storage access; tri-state blockers (accounts, managed profiles, other owner) where `UNKNOWN`
      is never treated as absent.
- [x] Implement pure `EnvironmentEvaluator` (no Android framework): per path current state
      (`READY`/`SETUP_NEEDED`/`UNAVAILABLE`/`UNSUPPORTED_API`), no-wipe possibility
      (`READY`/`YES_WITH_SETUP`/`CONDITIONAL`/`NO_TYPICALLY_REQUIRES_WIPE`/`NO_UNSUPPORTED_API`),
      blockers/reasons, recommended steps, and warnings. Rules: legacy Device Admin full reset on
      API < 34 and `UNSUPPORTED_API` on API >= 34 (never told to activate for full reset); Dhizuku
      unsupported < API 26, permission-missing-with-active-owner setup without wipe, inactive
      Dhizuku never promised as no-wipe install (Wasted cannot appoint Dhizuku Device Owner, no
      false install grant); Device Owner already ready vs Shizuku provisioning prerequisites
      (manual account/profile removal without wipe, `CONDITIONAL` for unknown, other owner
      requires factory reset, finality warning); Shizuku installed/not-running/permission-missing/
      connected steps with Wireless Debugging on API 30+ vs ADB/PC/root below Android 11; root
      ready / detected manager setup / absent bootloader-wipe warning; manual storage permission
      without wipe plus always-ready own data.
- [x] Implement read-only, non-prompting probe with injectable port: existing managers
      (`DeviceAdminManager`, `ShizukuManager` read checks, `DhizukuSetup.status` without permission
      request, `RootAccess.isGranted` without root prompt), package-manager presence (Dhizuku and
      known root managers), storage checks; account/profile/other-owner checks only when Shizuku
      is already ready via read-only `dumpsys` diagnostics with redacted logging (F14); off-main
      `load()` on IO dispatcher; exception isolation to `UNKNOWN`/unavailable defaults.
- [x] JVM tests: API 24/28/29/33/34/36; DO/org-owned ready; legacy admin active/inactive < 34 and
      >= 34; Shizuku ready/installed-not-running/permission-missing/not-installed/not-connected;
      Dhizuku ready/permission-missing/inactive/API < 26/not-installed; root
      granted/manager-detected/absent; blockers unknown/present/absent; other owner present;
      storage permission yes/no; non-empty truthful texts/steps/warnings; static guards for no
      prompt/bind/provision/wipe calls, redacted diagnostics, and no orchestrator/executor/trigger
      coupling; existing orchestration tests unchanged.
- [x] Run full gates: `testDebugUnitTest`, `assembleDebug`, unsigned `assembleRelease`, web tests
      94/94; inspect/restore incidental generated assets.
- **E1 local evidence (2026-12-30):** portable JDK 17.0.21.1, Android SDK platform 36, Node 24.24.0,
  pnpm; non-destructive JVM tests only (no device/emulator/ADB/wipe). `testDebugUnitTest` — PASS
  557 tests / 58 suites, 0 failures/errors/skipped (+50 new E1 tests: `EnvironmentEvaluatorTest`
  27, `EnvironmentBlockerParserTest` 9, `EnvironmentProbeTest` 9, `EnvironmentProbeGuardTest` 5;
  existing 507 tests unchanged and green). `assembleDebug` and unsigned `assembleRelease` — PASS;
  web tests 94/94 — PASS; incidental generated assets inspected and restored. Commit `29b662a`;
  [Android CI run 52775397198](https://github.com/lateo-im/WastedFork/actions/runs/52775397198) and
  [wrapper validation run 52775397070](https://github.com/lateo-im/WastedFork/actions/runs/52775397070)
  succeeded.
- **E1 limitations/risks:** package visibility and OEM `dumpsys` output differ by device; the
  blocker parser stays conservative (`UNKNOWN` unless absence is clearly proven) and non-Shizuku
  other-owner detection is limited to DPM checks for known packages (Dhizuku). No device/ADB/
  destructive verification was run; on-device guide checks remain in `TESTER_GUIDE.md`.

### E2 — In-app environment & setup guide UI (complete 2026-12-31)

- [x] Consume `EnvironmentAssessment` in the Home setup guide (off-main via
      `AndroidEnvironmentProbe.load()` with lifecycle-safe `EnvironmentGuideRefresh` delivery and
      `environmentRefreshJob` cancellation in `onDestroyView`; refresh on `onResume`, Shizuku state
      changes, explicit Recheck, and after every setup action/return from Shizuku/Settings; no
      callbacks to destroyed views; no new prompts during the probe).
- [x] Render per-path current state, no-wipe possibility, blockers/reasons, recommended steps, and
      warnings (Device Owner finality and D12 manual cleanup guidance, Dhizuku external-owner
      caveat, legacy admin API cutoff, root bootloader/wipe warning, storage permission action) in
      a compact setup-guide card with per-path Details dialogs. Device Owner is the first,
      first-class item visible at startup even when Shizuku is not ready: its callout explains that
      automatic provisioning in Wasted uses Shizuku only as a setup bridge (Shizuku must be
      running, permitted, and connected during setup), and that once Wasted is Device Owner the
      wipe uses Android's `DevicePolicyManager` directly and works on Android 14+ without Shizuku,
      Dhizuku, or root. Already Device Owner/org-owned shows READY + finality warning; another owner
      or Wasted profile-owner enrollment shows UNAVAILABLE/limits with no provisioning action.
      Existing explicit actions remain wired: Device Owner provisioning confirm/Check Accounts/
      finality/typed results through `DeviceOwnerProvisioner` (D4/D12 unchanged), Shizuku
      download/open/grant/recheck, root grant/recheck, Dhizuku grant/check, and Files Access. The
      advisory note states the check is guidance/status only and never blocks a wipe; no toggle,
      wipe, or backend attempt is gated on `EnvironmentAssessment`.
- [x] Align the P2P Device Owner setup card with the same assessment/presenter (no impossible
      provisioning button; consistent Shizuku-setup-only/Android-14+ wording); legacy optional D12
      profile/package helpers remain confined to the explicit P2P setup wizard.
- [x] Extract pure `EnvironmentGuidancePresenter` (ordering with Device Owner first; state/
      possibility labels; recommended actions; callouts; details/prerequisite formatting) and
      `EnvironmentGuideRefresh`; add JVM tests (`EnvironmentGuidancePresenterTest`,
      `EnvironmentGuideRefreshTest`) and extend `EnvironmentProbeGuardTest` so all trigger/backend
      sources stay free of environment-guide references. No aggregate wipe veto, no orchestration/
      trigger/backend changes, no new permission/dependency/build-stack change.
- [x] Update public-safe docs and tester checks (DEVICE_OWNER card first/no probe prompts/DO
      provisioning on sacrificial hardware/absence of regressions); no version bump, tag, or
      release (`v4.0.1` remains the published pre-release).
- **E2 local evidence (2026-12-31):** portable JDK 17.0.21.1, Android SDK platform 36, Node
  24.24.0, pnpm; non-destructive JVM tests only (no device/emulator/ADB/wipe). `testDebugUnitTest`
  — PASS 578 tests / 60 suites, 0 failures/errors/skipped (+21 new E2 tests:
  `EnvironmentGuidancePresenterTest` 14, `EnvironmentGuideRefreshTest` 6,
  `EnvironmentProbeGuardTest` +1; existing 557 tests unchanged and green). `assembleDebug` and
  unsigned `assembleRelease` — PASS; web tests 94/94 — PASS; incidental generated assets
  (`dashboard-template.html`, `setup.sql`, `supabase/releases/*`) inspected and restored.
  Commit `16247ef`;
  [Android CI run 52913341303](https://github.com/lateo-im/WastedFork/actions/runs/52913341303) and
  [wrapper validation run 52913341427](https://github.com/lateo-im/WastedFork/actions/runs/52913341427)
  succeeded.
- **E2 limitations/risks:** package visibility and OEM `dumpsys` output differ by device (E1
  conservative `UNKNOWN` applies); non-Shizuku other-owner detection is limited to DPM checks for
  known packages (Dhizuku); no device/UI/ADB/DO-provisioning verification was run (tester gates in
  `TESTER_GUIDE.md`); the P2P setup card remains Android 14+ only and the legacy P2P wizard keeps
  the optional D12 helpers; the parallel wipe scheduler remains deferred until independent review.

### F21 — Review-6 fixes (2026-12-31)

**Status:** Fixes implemented and locally verified; verified/closed by review-7 GO on `4144bb1`;
included in WastedFork v4.1.0 (`versionCode 47`, `versionName 4.1.0`); `v4.0.1` remains historical
and unchanged. Review-6 (`evidence/review-6.md`, local gitignored) returned **NO-GO** on `7872d61`.

- [x] **R6-H1 (High) — AOSP managed-profile parsing:** `EnvironmentBlockerParser` now parses
      `UserInfo{id:name:flags}` flags as hexadecimal (AOSP `Integer.toHexString`, with optional
      `0x`), handles colons in display names via the last-colon split, and returns `UNKNOWN` if any
      `UserInfo{...}` line is malformed instead of silently returning `ABSENT`; `ShizukuManager`
      legacy helper aligned to the same hex/colon parsing. Tests use real AOSP fixtures
      (`UserInfo{0:Owner:13}`, `UserInfo{10:Work profile:30}`, `UserInfo{10:Work:corp:profile:3a30}`,
      malformed mixed lines).
- [x] **R6-M1 (Medium) — other-owner absence detection:** Android probe now also runs the read-only
      `dpm list-owners` diagnostic (`no owners` / owner lines) and merges it with the conservative
      `dumpsys device_policy` parser; the parser recognizes an explicitly complete DPM dump with no
      owner sections as `ABSENT` (truncated/OEM output stays `UNKNOWN`) and real AOSP owner blocks
      classify own/other correctly. Guard updated: only the three read-only `dumpsys` commands plus
      `dpm list-owners`, no provisioning `dpm` subcommands.
- [x] **R6-M2 (Medium) — P2P refresh cancellation:** `P2PNetworkFragment` now uses the same
      `EnvironmentGuideRefresh` lifecycle seam as Home; cancellation propagates without applying a
      stale/error card, delivery checks `isAdded`/view/`_binding`, and the static wiring guard
      requires `EnvironmentGuideRefresh`/`launchInto` and rejects swallowed probe exceptions.
- [x] **R6-L1 (Low) — legacy owner collection:** component references strip qualified class names
      after `/` before package comparison so Wasted's own `ComponentInfo` in `mProfileOwners` is
      not reported as `OTHER`; own/other legacy collection tests added.
- [x] **R6-L2 (Low) — docs/tester/release alignment:** E1/E2 tester checks now state they require
      an unpublished debug build from the current commit (not the published `v4.0.1-debug.apk`);
      `RELEASE.md` states next-feature-release prerequisites and clarifies the v4.0.1 count;
      `REVIEWS.md` records review-6/F21; ROADMAP/ARCHITECTURE/DECISIONS/README/CHANGELOG/
      VERIFICATION/AGENTS aligned. No version/tag/release change.
- [x] **Info-1..4:** P2P copy no longer says "steps below" without rendering steps; "Setup card"
      wording updated to "Setup guide"; root-absent action label clarified to
      "Grant Root (if already rooted)"; P2P API 14+ limitation remains documented.
- **F21 local evidence (2026-12-31):** `testDebugUnitTest` — PASS 584 tests / 60 suites, 0
      failures/errors/skipped (+6 parser tests; existing tests still green); `assembleDebug` and
      unsigned `assembleRelease` — PASS; web tests 94/94 — PASS; generated assets inspected and
      restored. No device/emulator/ADB/wipe was used. Commit
      `51d17cd201b3795a77d146be83b03afd1bdc1c19`; [Android CI run 52917922902](https://github.com/lateo-im/WastedFork/actions/runs/52917922902)
      and [wrapper validation run 52917922909](https://github.com/lateo-im/WastedFork/actions/runs/52917922909)
      succeeded. Independent re-verification pending; no version bump/tag/release.

### F22 — Italian localization (owner request 2026-12-31)

**Status:** Implemented and locally verified; verified/closed by review-7 GO (Low-1/Low-2 fixed in
the v4.1.0 preparation); included in WastedFork v4.1.0 (`versionCode 47`, `versionName 4.1.0`);
`v4.0.1` remains historical and unchanged.

- Completed `app/src/main/res/values-it/strings.xml` (1024 keys; placeholder parity with
  `values/strings.xml`; no missing/duplicate keys) and extracted remaining hardcoded user-visible
  UI strings into default and Italian resources across setup guide, provisioning, wipe/status,
  P2P, remote management, triggers, and settings.
- Added keyed `i18n/AppText` + `i18n/AppTextDefaults` for pure Android-free components:
  `Application.attachBaseContext` installs a resource resolver so Android runs show localized
  strings, while JVM tests/non-Android fallbacks keep English defaults. Localized wipe/P2P/remote
  outcome wording keeps timeout/partial honesty with English+Italian safety keywords; protocol
  status values and canonical internal reasons are unchanged.
- Added `LocalizationParityTest` (5 tests: Italian key/placeholder completeness, English default
  parity, resolver fallback/localization, Italian misleading-reason filtering for timeout ACKs,
  Italian clean Debug Mode blocked wording).
- Updated affected tests/guards for resource-backed copy (`SetupHelperPolicyGuardTest`,
  `P2PLocalResetRunnerTest`) without weakening coverage.
- **Local evidence (2026-12-31):** `testDebugUnitTest` — PASS 589 tests / 61 suites, 0
  failures/errors/skipped; `assembleDebug` and unsigned `assembleRelease` — PASS; web tests 94/94 —
  PASS; generated assets inspected and restored. No device/emulator/ADB/wipe was used. Commit
  `4144bb1`; [Android CI run 52925093964](https://github.com/lateo-im/WastedFork/actions/runs/52925093964)
  and [wrapper validation run 52925093981](https://github.com/lateo-im/WastedFork/actions/runs/52925093981)
  succeeded. No new permission/dependency/build-stack change; review-7 returned **GO** on `4144bb1`
  with Low-1/Low-2 fixed in the v4.1.0 preparation; `v4.0.1` remains historical/unchanged.

## Release 4.1.0 preparation and publication (2026-12-31)

**Status:** **Pre-release published (2026-12-31)** — `versionCode 47`, `versionName 4.1.0`,
annotated tag `v4.1.0` (object `e15f86952eaae837586d370fc69f079684b54d6a`) → commit
`5713df8096793eced7ca62135de6701dba2b4ca2`; GitHub pre-release id `505090452`
(<https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>, `prerelease=true`, `draft=false`)
with signed release + debug APKs and `.sha256` checksums attached and re-hash verified;
`v4.0.1` remains historical/unchanged; `v4.0.0` remains OUTDATED/SUPERSEDED. Review-7 GO on
`4144bb1` closed the E1+E2+F21+F22 review perimeter; stable promotion remains gated by
project-owner approval and tester coverage/sign-off (D9/D14/OPEN-2).

- [x] Review-7 (`evidence/review-7.md`, local gitignored) **GO** on `4144bb1` (E1+E2+F21+F22; 589
      JVM tests / 61 suites, 1024 localization keys, 94 web tests); F21 closes review-6 findings;
      Low-1/Low-2 addressed.
- [x] Low-1: `docs/orchestrator/REVIEWS.md` aligned to F22/1024 keys/589-61/review-7 GO (header,
      status summary, review-6 gate, new review-7 section, F22 evidence) without altering historical
      review-1..6 records.
- [x] Low-2: 5 Italian safety strings in `values-it/strings.xml` changed from "conferme" to
      "richieste di autorizzazione"/"richieste" for "prompt" (placeholders/meaning preserved).
- [x] Bump `versionCode` 46→47 / `versionName` 4.0.1→4.1.0 in `app/build.gradle`; web metadata
      (`web/package.json`, `web/env-config.mjs`) to 4.1.0. No change to applicationId/package/
      minSdk/compileSdk/targetSdk, dependencies, AGP/Kotlin/Gradle/wrapper/build stack, or manifest
      permissions; SQL/schema unchanged (3.0.0/schema 1).
- [x] `CHANGELOG.md` section `WastedFork v4.1.0 - December 31, 2026` (E1/E2/F21/F22, review-7 GO,
      Low-1/Low-2, app-only, pre-release state, parallel scheduler not included); historical v4.0.1/
      v4.0.0 sections retained.
- [x] Documentation updated for v4.1.0: README, AGENTS, ROADMAP, DECISIONS, REVIEWS, VERIFICATION,
      TESTER_GUIDE, RELEASE, docs index, ARCHITECTURE (E1/E2/F21/F22 status, review-7 GO, tester
      build note, parallel deferred to next release).
- [x] Local non-destructive verification: 589 JVM tests / 61 suites (0 failures/errors/skipped), 94
      web tests, `assembleDebug` (`Wasted-v4.1.0-debug.apk`, 25,717,467 bytes; SHA-256
      `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`), `assembleRelease`,
      `assembleSignedRelease` (`Wasted-v4.1.0.apk`, 21,443,720 bytes; SHA-256
      `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`); generated assets
      inspected and restored. `apksigner` release certificate SHA-256
      `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5` (same key as v4.0.0/v4.0.1,
      v2, RSA 4096); `aapt2` package `me.lucky.wasted`, versionCode 47, versionName 4.1.0; debug APK
      verified with debug certificate (`0e52cc24...`) and `application-debuggable`; `.sha256` files
      created alongside APKs (84/90 bytes).
- [x] Release preparation commit `5713df8096793eced7ca62135de6701dba2b4ca2`
      (`release: prepare v4.1.0`) pushed to `origin/mod`; Android CI run
      [`52927902588`](https://github.com/lateo-im/WastedFork/actions/runs/52927902588) **PASS**
      (web 94/94, JVM 589/61, `assembleDebug`, unsigned `assembleRelease`) and wrapper validation
      run [`52927902499`](https://github.com/lateo-im/WastedFork/actions/runs/52927902499)
      **PASS**; annotated tag `v4.1.0` object `e15f8695...` pushed on the verified commit; tag
      wrapper validation run [`52929013210`](https://github.com/lateo-im/WastedFork/actions/runs/52929013210)
      **PASS** (Android CI is branch-scoped to `mod`); GitHub pre-release id `505090452`
      (`prerelease=true`, `draft=false`) published with four assets:
      `Wasted-v4.1.0.apk` (21,443,720 bytes; SHA-256
      `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`),
      `Wasted-v4.1.0.apk.sha256` (84 bytes; asset SHA-256
      `be8e1f302ac315a81a47c096c4528f904ad48c318ed07c241381a66188acd4ec`),
      `Wasted-v4.1.0-debug.apk` (25,717,467 bytes; SHA-256
      `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`),
      `Wasted-v4.1.0-debug.apk.sha256` (90 bytes; asset SHA-256
      `9b021e79c287ce7fb27dc8e44fd5b6adc0c05a70a04395b1c87a44fe2ba920fb`). All four assets
      downloaded to a temp directory outside the repo matched their SHA-256 values/digests and
      APK signature/version checks; `v4.0.1` tag/release/assets confirmed unchanged (release id
      `502859755`, tag object `1b92e121...` → `57f8e11`); `v4.0.0` remains OUTDATED.
- [ ] Tester coverage/sign-off and project-owner stable-promotion approval (D9/D14/OPEN-2); `v4.1.0`
      remains a pre-release until then.

**Evidence (2026-12-31):** review-7 GO (`evidence/review-7.md`, local gitignored) on `4144bb1`;
release preparation commit `5713df8` amended docs/version/Low-1/Low-2; local gates 589 JVM tests /
61 suites, 94 web tests, `assembleDebug`, `assembleRelease`, `assembleSignedRelease` verified
(`apksigner` release cert `ed9953ed...`, `aapt2` package/version; debug cert `0e52cc24...`,
`application-debuggable`; `.sha256` files); CI runs Android `52927902588`, wrapper `52927902499`
(prep) and wrapper `52929013210` (tag); GitHub pre-release
<https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0> (id `505090452`) with four assets
verified after download; documentation evidence commit `1e96d12`
(`docs: record v4.1.0 release publication and CI evidence`) passed Android CI
[`52930723626`](https://github.com/lateo-im/WastedFork/actions/runs/52930723626) and wrapper
[`52930723594`](https://github.com/lateo-im/WastedFork/actions/runs/52930723594); `v4.0.1`
release id `502859755` and assets unchanged; `v4.0.0` OUTDATED; no stable promotion. Full details:
`RELEASE.md`, `VERIFICATION.md` §3.18.

**Sequencing:** independent review-7 of E1 + E2 + F21 + F22 (Italian localization) returned **GO** on
`4144bb1`, closing the review gate for v4.1.0. The parallel wipe/cancellation scheduler remains a
future enhancement for the next release and is not implemented in v4.1.0 (D16); owner direction is
recorded in Future enhancements below.

## Future enhancements (not pre-stable gates)

- **Parallel wipe/cancellation attempts (deferred per D16 to the next release — not in v4.1.0;
  E1 + E2 + F21 + F22 reviewed GO by review-7; owner request 2026-12-29; owner direction refined
  2026-12-31):** design and implement a future version (not `v4.1.0`; version to be decided with the
  owner) that stays faithful to the "maximize erasure" mission. Design is pending and requires a
  dedicated review/owner decision before implementation; do not implement now. Owner direction for
  the next release: keep full-reset attempts ordered (do not fan out DO/legacy/Dhizuku concurrently),
  and evaluate bounded overlap where **external public-file cleanup runs alongside a slow full-reset
  attempt** — especially when no full-reset method is available, so at least that part starts
  immediately and erases what it can; app own data/cache deletion still remains absolutely last.
  Constraints to preserve when designing:
  - Debug Mode is the global gate and is re-read before every backend attempt (ON/corrupt/
    unreadable blocks remaining backends with zero calls at that boundary).
  - Outcome honesty: `Initiated` only when a full-reset backend returns `ACCEPTED`; timeouts are
    never accepted/confirmed; an eventual late reset after a timeout is possible but must not be
    declared.
  - `ManualWipeBackend` (deleting the app's own data/cache) stays the last phase after a join/
    barrier of all other workers, so the process is not killed while other backends still work;
    any external-file cleanup split must keep own-app-data/cache strictly last.
  - Bounded executor/worker pool and overall budget; no unbounded threads.
  - Preserve the foreground-service process anchor, deterministic report ordered by backend, D15
    duplicate local triggers accepted/queued, and D13 direct-boot behavior unchanged.
  - Add JVM concurrency/failure-injection tests and a tester gate for contention across
    DPM/Shizuku/root/storage backends.
- **Guided/automated Device Owner setup prerequisites (D12):** optional explicit UI automation or
  guided handling of accounts/managed profiles using setup-only helpers; must remain explicit,
  confirmed, decoupled from triggers/wipe, and free of copied reference code. Déchaîner's audited
  provisioning flow does not automate account/profile removal.
- **Protected authoritative direct-boot store (D10):** revisit only in a separate branch after
  tester validation on varied Android versions/OEMs; must never risk blocking emergency triggers
  if protected storage is unreadable.
- **Durable direct-boot journal / stronger process isolation (D13/D14):** optional future hardening
  only if tester evidence justifies it; not required for stable under current owner decisions.
