# Roadmap — Emergency Wipe Orchestrator

Canonical execution plan for WastedFork. Read [`AGENTS.md`](AGENTS.md) first, then
[`docs/orchestrator/ARCHITECTURE.md`](docs/orchestrator/ARCHITECTURE.md) before implementing a
milestone.

**Current status (2026-12-28):** baseline published on `lateo-im/WastedFork` (`mod`).
**Milestone A complete and CI green**; **OPEN-1 resolved** (debug builds default Debug Mode ON /
wipe blocked, release builds default OFF; unreadable state still fails closed). **Milestone B
complete and CI green** (typed Device Owner provisioning, structured shell result; JVM tests,
debug build, and web tests verified). **Milestone C complete and CI green** (root + Dhizuku
backends, structured Shizuku backend; JVM tests, debug build, and web tests verified).
**Milestone D complete and CI green** (local trigger integration + isolated lock, tile backend
readiness, immediate paired P2P reset with best-effort ACK, journal-authoritative remote
`force_reset`; JVM tests, debug build, and web tests verified). All planned milestones A–D are
complete; on-device destructive validation remains deferred per `DECISIONS.md` (D9/OPEN-2).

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
- [ ] Optional tester on-device validation (deferred per OPEN-2; promote from pre-release when
      feedback is available).
