# Changelog

## Unreleased — second/third/fourth review fixes pending (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change yet. The second
independent delta review of `v4.0.0..204d345` (`evidence/review-2.md`, local) returned **NO-GO** for
freezing v4.0.1: two High blockers (NEW-01 startup Debug Mode reconciliation, NEW-02 local trigger
process anchoring) and regressions NEW-03–NEW-08 required fix batches **F17–F19** and the **F20**
verification gate. F17–F19 (including F18-corr/D15) are complete. The third independent verification
review of `204d345..412b0dc` (`evidence/review-3.md`, local) returned **NO-GO** with residual
findings R-1–R-5, all fixed in **F20-fix**. The fourth independent verification review of
`412b0dc..950c6d4` (`evidence/review-4.md`, local) verified R-1/R-2/R-4/R-5 but returned **NO-GO**
with residuals N-1/N-2 (timeout outcome wording) and documentation note N-3, all fixed in
**F20-fix2** (see below). The **F20** independent verification gate remains pending. The published
`v4.0.0` pre-release is marked **OUTDATED** (its binaries predate F1–F16) and must not be used for
testing; a refreshed `v4.0.1` pre-release will follow after F20. Details:
[`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md) and `ROADMAP.md`.

## Unreleased — review-4 fix batch F20-fix2 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F20-fix2 addresses the residual findings N-1/N-2 and documentation
note N-3 from the fourth independent review (review-4). F20 independent re-verification remains
pending.

- **N-1 (mixed timeout partial wording):** `WipeOrchestrator.debugBlockedMidSequence` now selects
  timeout-safe wording whenever any attempt is `TIMED_OUT`; a mixed full-reset `TIMED_OUT` +
  best-effort `COMPLETED` sequence reports completed best-effort work, the timeout/possibly
  destructive work, and "full factory reset was not confirmed" instead of "not initiated".
  `P2PResetCommandHandler.resetAckMessage` filters partial reasons containing "not initiated"/"not
  executed"/"no destructive work" when report/attempts are timeout or possibly destructive, and
  `RemoteCommandProcessor.partialWipeMessage` applies the same filter.
- **N-2 (remote BestEffort timeout event):** `RemoteCommandProcessor.emitForceResetOutcome` for
  `ResetResult.BestEffort` now uses a timeout-aware message derived from `result.message`/report
  ("timed out"/"full factory reset was not confirmed", never "not initiated"/"not executed"/"no
  destructive work"), with a timeout-safe fallback for misleading messages; terminal `failed`
  state and `best_effort` result code are unchanged.
- **N-3 (release runbook alignment):** `docs/orchestrator/RELEASE.md` status table, banner and
  closure notes now reference review-3/R-1–R-5, F20-fix, review-4/N-1–N-3 and F20-fix2 while F20
  remains pending and `v4.0.0` remains OUTDATED; no version bump, signing, tag, or release.
- **Tests/docs:** new tests in `WipeOrchestratorTest` (+1 mixed timeout/completion wording),
  `P2PResetCommandHandlerTest` (+2 real mixed mapping/ACK and misleading-reason filter), and
  `RemoteCommandProcessorTest` (+4 BestEffort timeout event/terminal and fallback, real mixed
  Partial event, misleading Partial reason filter); 506 JVM tests total across 54 suites;
  `ARCHITECTURE.md` and status docs aligned (D10–D15 unchanged). Local gates:
  `testDebugUnitTest` 506/506, `assembleDebug`, unsigned `assembleRelease`, web tests 94/94;
  generated assets inspected and restored. Commit `d02d7d4` passed Android CI (run `52579110989`)
  and Gradle wrapper validation (run `52579111132`).
  Non-destructive only; F20 independent re-verification pending.

## Unreleased — review-3 fix batch F20-fix (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F20-fix addresses the residual findings R-1–R-5 from the third
independent review (review-3) of the F17–F19 delta. F20 independent re-verification remains
pending.

- **R-1 (Recast debounce regression):** extracted pure `KeyedTextWriteDebouncer` with per-field
  pending writes, ordered flush-all, and stale-callback guard. `RecastFragment` now uses distinct
  keys for action/receiver/extraKey/extraValue so editing one field within 250 ms no longer cancels
  another field's write; flush on `onPause`/`onDestroyView` persists every pending field in order,
  and each actual write remains a synchronous DPS write-through.
- **R-2 (trigger-service anchor race):** `TriggerServiceRunner` now accepts a shared state lock and
  invokes its idle callback under that lock; new pure `TriggerServiceLifecycle` serializes start-id
  registration, task submission, and idle `stopSelf` with the same lock. A second queued trigger
  (D15) can no longer be left with the service stopped/removed from foreground while it is starting
  or active; failed `runner.submit` reports the error and stops only when idle. The foreground
  anchor and D15 accept/queue behavior are unchanged.
- **R-3 (P2P ACK timeout wording):** `P2PResetCommandHandler.resetAckMessage` now uses "full factory
  reset was not confirmed" (and names timed-out possibly-destructive attempts) for `partial` and
  timeout `best_effort` ACKs instead of claiming "full factory reset was not initiated"; never
  "not initiated"/"not executed"/"no destructive work" after a timeout.
- **R-4 (reconciliation warning wording):** added pure `UnlockReconciliationWarning.message`;
  `MainFragment` now shows fail-closed "Debug Mode stays ON" only when that is actually the
  resulting state, and differentiated/neutral wording for other reconciliation failures.
- **R-5 (architecture wording):** updated `ARCHITECTURE.md` from "ignored/rejected" to "ignored
  (disabled/bit off) or dispatch failed" and aligned related D15/F18-corr/R-1–R-4 contract text.
- **Tests/docs:** new `RecastTextWriteDebounceTest` (5), `TriggerExecutionAnchorTest` +5
  lifecycle/boundary/submit-failure/unknown-start tests (static guard updated),
  `P2PResetCommandHandlerTest` +1 full-reset timeout partial ACK, `UnlockReconciliationTest` +2
  warning helper/static guard; 499 JVM tests total across 54 suites; `TESTER_GUIDE.md` adds the
  first-finish/second-start duplicate-trigger boundary check. Local gates: `testDebugUnitTest`
  499/499, `assembleDebug`, unsigned `assembleRelease`, web tests 94/94; generated assets inspected
  and restored. Commit `fd5e0f0` passed Android CI (run `52570607008`) and Gradle wrapper validation
  (run `52570607005`). Non-destructive only; F20 independent re-verification pending.

## Unreleased — review-2 fix batch F19 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F19 addresses review-2 findings NEW-06 (timeout outcome honesty),
NEW-05 (outbox chain blocking), and the remaining NEW-08 tile lifecycle/test closure. F20 remains
pending.

- **Timeout outcome honesty (NEW-06):** `WipeOrchestrator` now treats `TIMED_OUT` attempts as
  possibly destructive at mid-sequence Debug Mode boundaries. `TIMED_OUT` followed by Debug Mode ON
  returns `ResetResult.Partial` with the preserved report, coherent blocked backend IDs (remaining
  full-reset + best-effort when blocked in the full-reset phase), and timeout-safe wording that
  never claims "not executed"/"no destructive work". Best-effort results containing a timed-out
  full reset report the factory reset as unconfirmed, and failure messages prefer timeout details.
  `P2PResetCommandHandler.ExecutionResult` propagates the `WipeReport`, attempt summaries, and a
  possibly-destructive flag; `RemoteControlManager` sends them in `RESET_ACK` and `P2PController`
  passes them to `resetAckMessage`, which uses honest wording when attempts exist (and a defensive
  `DebugBlocked` result with timed-out/completed attempts maps to an honest `partial` ACK). Remote
  `force_reset` maps timeout `Partial` (and defensive timeout `DebugBlocked`) to terminal `failed`
  with result code `best_effort_partial` and honest events.
- **Outbox chain blocking (NEW-05):** `RemoteSyncCoordinator.drainOutbox` cancels and removes the
  rest of a command's transition chain after a fatal `Drop`, malformed entry, or exhausted
  `maxAttempts`, and blocks later transitions for that command in the same drain so they are never
  sent out of order. Added query-only `RemoteCommandDao.deleteOutboxForCommand` (Room,
  `DirectBootCommandDao`, `FakeRemoteCommandDao`; no schema/migration change). Outbox retries remain
  server-notification-only and never retry the local wipe.
- **Tile lifecycle/tests (NEW-08 remaining):** added JVM-testable `TileStatusRefreshCoordinator`;
  `TileService` cancels the status refresh in `onStopListening`/`onDestroy`, suppresses late
  results, gates apply on active listening lifecycle, and null-checks `qsTile` before updating.
  Closed leftover NEW-05/NEW-06/NEW-08 test gaps; D15/F18-corr duplicate local trigger behavior is
  unchanged (no `TriggerFlightGate`/`duplicateRejected`).
- **Verification:** 486 non-destructive JVM unit tests (53 suites; 0 failures/errors/skips), 94 web
  tests, `assembleDebug`, and unsigned `assembleRelease` passed locally; generated assets inspected
  and restored. Commit `0d89bc4` passed Android CI (run `52562204046`) and Gradle wrapper validation
  (run `52562203996`).

## Unreleased — review-2 fix batch F18-corr (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F18-corr implements owner decision D15: review-2 finding NEW-04 is
reclassified — not a defect — and the F18 dispatch rejection/coalescing is removed. F19 and the F20
verification gate remain pending.

- **Duplicate local triggers accepted and queued (D15; corrects NEW-04):** removed
  `TriggerFlightGate`, `Outcome.duplicateRejected`, and the related dispatch/`Utils.fire` handling
  from `TriggerAction.executeAsync`/`TriggerDispatcher`. A second recognized local trigger while
  the first is active is accepted and queued on the existing foreground-service/fallback
  single-thread anchor; after the first completes, the second runs its own complete
  lock/reset/recast sequence (two sequential attempts, not one). The accidental double wipe is
  acceptable and preferable to a missed wipe. The fail-closed Debug Mode gate, `lockNow()`
  isolation, recast, foreground anchor, prompt handoff, no P2P/remote dependency, and the
  process-wide `ResetExecutor` lock plus `WipeAttemptRegistry` remain unchanged (D13/D14).
- **Tests/docs:** `TriggerActionTest` now proves two triggers with the first blocked on a latch
  produce 2 dispatches, 2 locks, 2 resets, and 2 recasts sequentially with prompt handoff for both
  and no rejection; `TriggerExecutionAnchorTest` adds a static guard against reintroducing
  `TriggerFlightGate`/`duplicateRejected`. Recorded D15 in `DECISIONS.md`, updated the superseded
  part of D14, and aligned AGENTS/ARCHITECTURE/README/TESTER_GUIDE/VERIFICATION/REVIEWS/ROADMAP.
- **Verification:** 470 non-destructive JVM unit tests (52 suites; 0 failures/errors/skips), 94 web
  tests, `assembleDebug`, and unsigned `assembleRelease` passed locally; generated assets
  inspected and restored. Commit `d9617ca` passed Android CI (run `52557284568`) and Gradle wrapper
  validation (run `52557284375`).

## Unreleased — review-2 fix batch F18 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F18 addresses review-2 findings NEW-02 (local trigger process
anchor), NEW-03 (P2P local reset off-main), and NEW-04 (local dispatch single-flight; the NEW-04
rejection below was superseded by F18-corr/D15 — see above); F19 and the
F20 verification gate remain pending.

- **Local trigger process anchor (NEW-02):** added dedicated, non-exported, direct-boot-aware
  `TriggerExecutionService` (`specialUse` foreground type on API 34+) that calls `startForeground`
  before consuming a single prepared trigger task on its worker thread. It has no P2P/remote/UI
  dependency. `AnchoredTriggerDispatcher`/`TriggerTaskRegistry`/`TriggerServiceRunner` provide the
  framework-free handoff seam and a one-time background fallback only when the platform refuses
  the foreground launch. Receivers/USB and `LockJobService` complete `goAsync()`/`jobFinished`
  through `TriggerAction`'s new `onHandoff` callback right after handoff instead of after the
  multi-minute budget; Activity triggers start the anchor and finish. Gates, lock isolation,
  recast, and no P2P/remote object construction are preserved.
- **Local dispatch single-flight (NEW-04):** `TriggerFlightGate` is acquired at dispatch in
  `TriggerAction.executeAsync`; a second local trigger while one is active is rejected/coalesced
  immediately (`Outcome.duplicateRejected`, `onHandoff`/`onComplete` promptly) and never queued
  behind the first one, so no second lock/reset/recast sequence runs after the first completes.
  The process-wide `ResetExecutor` lock is unchanged for non-local paths.
- **P2P local reset off-main (NEW-03):** the explicit local Reset action in `P2PNetworkFragment`
  runs `RemoteControlManager.executeLocalReset()` off the main thread through the JVM-testable
  `P2PLocalResetRunner` (`lifecycleScope`/`Dispatchers.IO`), delivers the result on the main
  thread, and shows the existing message only while the fragment is still added and has a view;
  the confirmation dialog and messages are unchanged.
- **Verification:** 470 non-destructive JVM unit tests (52 suites; 0 failures/errors/skips), 94 web
  tests, `assembleDebug`, and unsigned `assembleRelease` passed locally; generated assets inspected
  and restored. New coverage: `TriggerExecutionAnchorTest` (6), `P2PLocalResetRunnerTest` (3),
  `TriggerActionTest` (+4 handoff/duplicate/dispatch-failure cases), `ForegroundSubsystemsTest`
  (+1 trigger foreground mask). Commit `3457834` passed Android CI (run `52552820371`) and Gradle
  wrapper validation (run `52552820497`). Device lifecycle/ANR/cached-process checks remain
  approved tester gates (D9/D14/OPEN-2).

## Unreleased — review-2 fix batch F17 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release marked **OUTDATED**. F17 addresses review-2 findings NEW-01 (startup Debug Mode
reconciliation), NEW-07 (unlocked credential-store read robustness), and the F17 storage/test part
of NEW-08; F18–F19 and the F20 verification gate remain pending.

- **Startup/unlock Debug Mode reconciliation (NEW-01):** `UnlockReconciliation` is the single
  startup sequence in `Application`, `RestartReceiver`, and `ForegroundService`. A valid explicit
  DPS mirror Debug Mode value (including direct-boot `debug_mode_on` and symmetric `debug_mode_off`)
  is authoritative over a valid credential value; corrupt, initialized-empty, wrong-type, or
  unreadable credential state stays fail-closed ON and is never overwritten with `false` from the
  mirror; failed reconciliation results are returned/logged and exposed to UI warning.
- **Unlocked storage robustness (NEW-07):** unlocked non-Debug preference reads fall back to the
  fresh DPS mirror when the credential store throws; Debug Mode remains fail-closed ON; credential
  store construction failure is handled without crashing startup; trigger parameter read failures
  become controlled fail-closed parameters routed through the Debug Mode gate (`Utils.fire` and
  `Application.initializeAfterUnlock` never leak unhandled exceptions).
- **Storage/test hardening (NEW-08 F17):** `DebugModePolicy.writeVerified` rollback is covered when
  only the mirror commit/drop or marker commit fails; non-Debug writes verify commit and read-back
  on both stores and surface mirror failures (logged/hook) instead of silently staling the mirror;
  Recast text edits are debounced with flush on pause/destroy and unchanged values are skipped
  without weakening synchronous write-through freshness.
- **Verification:** 456 non-destructive JVM unit tests (50 suites; 0 failures/errors/skips), 94 web
  tests, `assembleDebug`, and unsigned `assembleRelease` passed locally; generated assets inspected
  and restored. Commit `2c9f19c` passed Android CI (run `52545082351`) and Gradle wrapper validation
  (run `52545082163`); evidence is recorded in `ROADMAP.md`/`REVIEWS.md`/`VERIFICATION.md`.
  Device/binder checks remain approved tester gates (D9/D14/OPEN-2).

## Unreleased — post-review closure F16 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
**pre-release** pending project-owner promotion approval and tester coverage/sign-off
(D9/D14/OPEN-2). F16 does not promote, tag, or change release assets. **Pre-stable gate: automated
batches F1–F16 complete; owner/tester sign-off pending.**

- **P2P ingress gate (verification gap 10):** added the Android-free `P2PIngressGate` shared by
  `MessageServer` and `P2PController`. Transport authentication checks client-certificate presence,
  handshake timeout/format, certificate-hash match, identity validity, paired-peer pinned
  certificate, and message sender/recipient binding; controller admission drops revoked senders and
  requires a paired peer for `RESET_COMMAND`. `P2PIngressGateTest` (10 tests) covers revoked,
  unpaired/missing/blank, and unauthenticated-transport cases plus a static production-path guard;
  pairing/authentication/revocation behavior is unchanged.
- **Shizuku readiness (verification gap 11 follow-up):** `ShizukuManager.readiness()` now delegates
  to the pure non-prompting `ShizukuReadiness.resolve(isRunning, hasPermission, isConnected)`
  resolver (not running → permission missing → shell not connected → ready; any exception →
  `UNAVAILABLE`). `ShizukuReadinessTest` (6 tests) covers all states/exceptions and a source guard
  against prompting/binding/executing in readiness; `ShizukuWipeBackendTest` now covers the generic
  `UNAVAILABLE` state too (15 tests).
- **F1–F15 gap audit / F5–F16 confirmation:** re-verified direct-boot freshness/no protected
  storage, hanging backend/off-main triggers, hidden-API bridges, Debug Mode failure/corruption,
  partial outcomes, provisioning interruption, journal races/multi-engine, manual port tests, and
  root readiness; confirmed normal-mode idempotence/redelivery tests remain green and canonical
  docs contain no direct-boot exactly-once promise (D13/F5). All verification gaps are closed;
  device/binder matrices remain approved tester gates.
- **Documentation alignment:** outbox retries are documented as bounded server-notification
  retries only (never re-invoking/retrying the local wipe); manual port tests are described as the
  pure/local filesystem seam with device storage checks in the tester matrix; README/DECISIONS/
  ARCHITECTURE/RELEASE/AGENTS/TESTER_GUIDE/TESTER_REPORT_TEMPLATE/VERIFICATION/ROADMAP/REVIEWS
  aligned with owner decisions D10–D14 and the pre-stable gate status (no D10–D14 changes).
- **Verification:** 442 non-destructive JVM unit tests (48 suites; 0 failures/errors/skips), 94 web
  tests, `assembleDebug`, and unsigned `assembleRelease` passed locally; generated assets
  inspected and restored. Commit `40426d9` passed Android CI (run `52479500994`) and Gradle wrapper
  validation (run `52479500990`); evidence is recorded in `ROADMAP.md`/`REVIEWS.md`/`VERIFICATION.md`.

## Unreleased — post-review fixes F13–F15 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- **F13 — root readiness reflects connection errors (LOW-02):** `RootShellClient` now uses an
  injectable bind/connection seam (libsu production binder preserved) and tracks connection error
  state. Non-prompting readiness returns `UNAVAILABLE` after bind failure, timeout, disconnect,
  binding death, or UID/IPC failure, and `close()`/`retry()` reset the error state for a fresh
  attempt. `RootShellClientTest` covers all cases with a fake binder/session.
- **F14 — account diagnostics log redaction (LOW-03):** added `AccountDiagnosticsFormatter` so
  setup diagnostics log only counts and redacted/reduced package identifiers (and redacted profile
  names); raw `dumpsys account list`/`dumpsys user` output is never written to logcat. Legacy
  setup helper return values/commands are unchanged (D12). `AccountDiagnosticsFormatterTest`
  includes redaction/count tests and a static grep guard.
- **F15 — async support/tier status refresh (LOW-04):** one support+tier snapshot is captured off
  the main thread via `WipeStatusProvider`/`WipeStatusRefresh` (single `WipeBackends` construction
  and readiness pass) and reused by Home and the Quick Settings tile with shared
  `WipeStatusPresentation` rules and lifecycle-cancellation-safe delivery. `WipeStatusRefreshTest`
  proves off-main evaluation, single snapshot reuse, cancellation suppression, and unchanged
  behavior.
- **Verification:** 425 non-destructive JVM unit tests, 94 web tests, `assembleDebug`, and unsigned
  `assembleRelease` passed locally; generated assets inspected and restored; commit `c8eb1b5`
  passed Android CI (run `52476206626`) and Gradle wrapper validation (run `52476206472`); evidence
  is recorded in `ROADMAP.md`/`REVIEWS.md`.

## Unreleased — post-review fixes F9–F12 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- **F9 — partial outcome honesty and P2P ACK mapping (MED-01, LOW-05):** `ResetResult.Partial`
  preserves completed best-effort attempts/report and blocked backend IDs when Debug Mode turns ON
  mid best-effort after a `COMPLETED` attempt; the Debug Mode gate still makes zero destructive
  calls at every blocked boundary. P2P maps `Partial` to a `partial` ACK, remote `force_reset`
  persists `failed` + `best_effort_partial` with an honest partial notification (never
  `debug_blocked`/not executed), and `P2PResetCommandHandler.resetAckMessage` gives `P2PController`
  visible feedback for every ACK status including `debug_blocked`.
- **F10 — crash-safe Device Owner provisioning snapshot recovery (MED-02):** the
  `user_setup_complete` snapshot is persisted through a durable pending marker (production
  SharedPreferences synchronous `commit()`) before setup-state writes; the next provisioner flow
  recovers and read-back verifies the pending snapshot before idempotency, clears the marker only
  after verified restore, and surfaces restore/verification failures while keeping the marker.
  Snapshot-null and restore-failure behavior remain covered; no account/profile/package cleanup.
- **F11 — Device Owner setup helper copy and static guard (MED-05; D12):** policy unchanged; P2P
  setup UI labels both legacy helpers optional/setup-only with manual Settings instructions,
  destructive warnings, and manual-entry copy. `SetupHelperPolicyGuardTest` statically proves the
  provisioner/trigger/P2P-reset/remote/wipe paths never call
  `removeManagedProfile`/`disablePackage` or equivalent shell commands and that call sites stay in
  the explicit setup UI. Account diagnostic log redaction is covered in F14.
- **F12 — manual wipe port correctness and filesystem tests (MED-06):** manual cleanup now clears
  the contents of app data/cache while preserving their root directories, clears known external
  public-directory contents, includes loose files and other top-level entries (including
  `Android/`), and reports truthful per-item statuses. API 29 uses
  `requestLegacyExternalStorage="true"` with READ/WRITE maxSdk 29 and runtime request; API 30+
  uses All Files Access; API 24–28 use the legacy permission. Added injectable
  `ManualWipeFileSystem`/`LocalManualWipePort` seam and JVM tests with temp/fake directories for
  partial failures, empty/missing directories, and API/manifest branches; device checks remain in
  the approved tester matrix.
- **Verification:** 401 non-destructive JVM unit tests, 94 web tests, `assembleDebug`, and unsigned
  `assembleRelease` passed locally; generated assets restored after inspection; commit `e064d02`
  passed Android CI (run `52471523714`) and Gradle wrapper validation (run `52471523812`); evidence
  is recorded in `ROADMAP.md`/`REVIEWS.md`.

## Unreleased — post-review fixes F7–F8 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- **F7 — off-main trigger execution and backend timeout/isolation (HIGH-03; D14 option A):** local
  triggers now dispatch `TriggerAction.executeAsync` through the background
  `BackgroundTriggerDispatcher` (with `goAsync()` completion hooks for broadcast/USB receivers and
  `jobFinished` for `LockJobService`), preserving trigger gates, lock-failure isolation, recast,
  single-flight duplicate rejection, and construction of no P2P/remote/UI objects. `WipeOrchestrator`
  runs each backend attempt under a watchdog (`WipeTimeoutPolicy`: 20s full-reset attempt, 60s
  best-effort attempt, 150s overall best-effort budget), continues to later backends after a hung
  attempt, reports `WipeOutcome.TIMED_OUT` honestly (never accepted/confirmed, including a
  full-reset call that completes late), and uses a process-wide in-flight registry so a later
  trigger skips duplicate overlapping attempts of a still-running backend. No process-per-backend
  isolation was added.
- **F8 — hidden-API exemptions and DPM binder bridges (HIGH-04):** `HiddenApiExemptions` now uses
  the package-scoped prefix `Landroid/app/admin/`, covering `DevicePolicyManager`,
  `IDevicePolicyManager`, and nested `$Stub`/`$Stub$Proxy`; `addHiddenApiExemptions` results are
  checked and failures (false/throw) are never marked applied. Exemptions are applied by the shared
  `DpmBinderReflection` flow in both the Dhizuku and Device Owner binder bridges; Dhizuku surfaces
  typed failed/unsupported exemption errors as `FAILED` and Device Owner returns explicit
  `Unsupported`/`Failed` while keeping the structured-shell `dpm set-device-owner` CLI fallback.
  JVM tests use fake nested reflection targets/prefix selection and exemption failures; API 28–36
  device binder validation is recorded as a tester gate (no device run during implementation).
  `hiddenapibypass` stays at 6.1; no dependency changes.
- **Verification:** 370 non-destructive JVM unit tests, 94 web tests, `assembleDebug`, and unsigned
  `assembleRelease` passed locally; generated assets restored after inspection; commit `2fb8ec1`
  passed Android CI (run `52467686937`) and Gradle wrapper validation (run `52467687008`); evidence
  is recorded in `ROADMAP.md`/`REVIEWS.md`.

## Unreleased — post-review fixes F4–F6 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- **F4 — non-blocking remote `force_reset` notifications (HIGH-01):** after the durable conditional
  `executing` marker, `RemoteCommandProcessor` calls reset immediately; terminal local state is
  persisted before local events or any server notification. Force-reset server transitions are
  queued after terminal state through `RemoteEngine` → `RemoteSyncCoordinator.queueTransition` and
  drained separately by `drainOutbox` with bounded attempts and per-call timeout, so queue or
  drain failures/timeouts never block or alter the local wipe result. Awaited force-reset
  transitions (`notifyExecutingBestEffort`) were removed; docs now describe the outbox behavior.
- **F5 — direct-boot journal limitation (HIGH-02, D13):** unchanged; no direct-boot exactly-once
  promise was added. Normal credential-protected mode remains exactly-once; final confirmation
  completed in F16 (2026-12-29).
- **F6 — conditional journal updates and shared journal lock (MED-03):** journal state updates are
  conditional on expected states with affected-row checks; force reset re-reads the row before its
  marker; reconcile and processor share a process-wide journal lock across engines; outbox chains
  are ordered and deferred on retry. Local Room DAO query changes only (no schema/migration or
  Supabase SQL change); direct-boot in-memory behavior remains under D13.
- **Verification:** 337 non-destructive JVM unit tests, 94 web tests, `assembleDebug`, and unsigned
  `assembleRelease` passed locally; commit `e813bab` passed Android CI (run `52464241854`) and
  Gradle wrapper validation (run `52464241932`); evidence is recorded in `ROADMAP.md`/`REVIEWS.md`.

## Unreleased — post-review fixes F1–F3 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- **F1 — pre-unlock configuration freshness:** replaced the UI one-time `copyTo` and per-instance
  mirror listeners with synchronous write-through from `Preferences` to the shared device-protected
  plaintext mirror for every relevant write from UI, `LocalSettingsApplier`, remote/P2P sync, engine,
  and boot policy. Direct-boot trigger/gate reads use the fresh mirror; `RemoteBootPolicy` uses the
  same plaintext DPS store and has no Tink/Keystore dependency. Threat model and debug-build vs Debug
  Mode distinction stay documented (D10/LOW-01 accepted; no protected-storage dependency).
- **F2 — verified Debug Mode persistence:** Debug Mode writes (primary, DPS mirror, marker) verify
  commit results and read-back and propagate failure. `RemoteEngine`/`RemoteCommandProcessor` mark
  `debug_mode_on`/`debug_mode_off` applied only after confirmed persistence; failures report
  `debug_mode_write_failed` with failed state/event and no false applied claim.
- **F3 — Debug Mode fail-closed state model:** added `debug_mode_state_version` plus a separate DPS
  plaintext marker file so fresh installs use the build default while initialized-but-empty/lost,
  wrong-type, or decode/read-failed stores fail closed (ON) in every build type. Explicit stored
  values win; fresh release installs remain OFF; `Preferences` and `RemoteBootPolicy` are aligned.
- **Verification:** 321 non-destructive JVM unit tests, 94 web tests, `assembleDebug`, and unsigned
  `assembleRelease` passed locally; commit `8adf437` passed Android CI (run `52460389338`) and
  Gradle wrapper validation (run `52460389461`); evidence is recorded in `ROADMAP.md`/`REVIEWS.md`.

## Unreleased — post-review documentation (December 29, 2026)

Documentation-only update; no app version, code, or release artifact change. `v4.0.0` remains a
pre-release pending project-owner promotion approval and tester coverage/sign-off (F1–F16 automated
batches complete 2026-12-29).

- Added the public-safe review register (`docs/orchestrator/REVIEWS.md`) with triage dispositions,
  accepted risks/limitations, verification gaps, and owner resolutions D10–D14.
- Documented the threat model and best-effort erasure priority: configuration/trigger secret in the
  device-protected mirror is not treated as confidential against device compromise; no mandatory
  protected-storage dependency may block pre-unlock triggers or wipe paths (D10); Debug Mode/D3/
  requirement 6 remain unchanged and debug build vs Debug Mode is clarified (D11).
- Clarified that `DeviceOwnerProvisioner` never deletes accounts/profiles/packages, while the
  legacy P2P-screen setup wizard retains optional explicitly confirmed Shizuku-assisted helpers as a
  documented setup-only exception with manual Android Settings instructions (D12).
- Documented the accepted direct-boot remote journal limitation: `force_reset` may re-execute in
  direct boot until the server marks it terminal/expired; normal credential-protected mode remains
  exactly-once (D13).
- Added staged tester guidance and report template (`docs/orchestrator/TESTER_GUIDE.md`,
  `docs/orchestrator/TESTER_REPORT_TEMPLATE.md`): non-destructive debug-build checks on
  non-sacrificial hardware and approved destructive checks on sacrificial hardware only (D14).

## WastedFork v4.0.0 - December 28, 2026

App-only release: `versionCode` 45, `versionName` 4.0.0. Database schema and SQL release are
unchanged (release 3.0.0, schema version 1): no database update bundle or dashboard redeploy is
required.

### New Features
- Independent emergency wipe orchestrator: every recognized trigger attempts ordered, isolated
  backends. Full-reset backends run first (Device Owner / org-owned profile owner, legacy Device
  Admin on Android 13 and below, Dhizuku); if none accepts, all best-effort backends are attempted
  (root, Shizuku/ADB, manual cleanup with Wasted's own app data last). A failing or unsupported
  backend never blocks the remaining applicable paths.
- Typed wipe outcomes distinguish a full factory reset accepted (`Initiated`) from best-effort-only
  cleanup (`BestEffort`), with per-backend reports and process-wide duplicate suppression.
- Device Owner provisioning through Shizuku: idempotent ownership check, privileged DPM binder
  attempt with version-guarded fallback to structured `dpm set-device-owner`, temporary
  `user_setup_complete` bypass always restored from a snapshot, and authoritative DPM verification.
- Root backend via libsu root service (UID 0 guard, non-prompting readiness, bounded best-effort
  operations) and client-only Dhizuku backend (owner-component DPM binder, API-versioned
  `wipeDevice` / `wipeData` dispatch). Explicit setup actions show and request root/Dhizuku
  permission; neither prompts during a wipe.

### Enhancements
- Shizuku shell now returns structured results (exit code, stdout, stderr, timeout) with argv-safe
  execution, awaited TRIM, per-command error tracking, and continuation after individual failures.
- Device Admin / protection status and Quick Settings tile availability reflect any applicable wipe
  backend instead of requiring an active Device Admin.
- Local triggers isolate screen locking from the wipe: a lock failure never skips reset or recast.
- P2P `RESET_COMMAND` from an already paired and authenticated peer executes immediately without a
  mandatory local confirmation dialog; `RESET_ACK` is best-effort and never gates the wipe.
- Remote `force_reset`: in normal credential-protected mode, once recognized in the local encrypted
  journal, Debug Mode is checked first, an `executing` attempt marker is persisted before the reset
  call, and the reset runs once without waiting for server transitions. Server
  transitions/notifications are best-effort; interrupted, redelivered, or terminal commands are
  never re-executed automatically. Direct boot uses the boot-policy Debug Mode gate and an
  in-memory journal, so `force_reset` may re-execute until the server marks it terminal/expired
  (accepted at-least-once limitation, D13).
- Remote Management and P2P UI copy updated for the new reset behavior.

### Behavior Changes
- Debug Mode defaults are build-type specific: **debug builds start ON** (wipe paths blocked, useful
  for safe smoke testing); **release builds start OFF** (armed on a fresh install). An explicit saved
  setting always wins, and corrupt/unreadable settings still fail closed (ON). Enabling Remote
  Management locally still forces Debug Mode ON.
- Force Reset no longer depends on a Device Admin support pre-check or on server transition success
  after the command is recognized in the local journal.
- P2P remote reset no longer waits for local confirmation; pairing/authentication/revocation gates
  are unchanged.

### Build and Testing
- Added pinned, compileSdk-36-compatible privilege dependencies: Dhizuku-API 2.5.4, libsu core/service
  6.0.0 (group-restricted JitPack repository), and isolated hiddenapibypass 6.1. No existing
  dependency, AGP, Kotlin, Gradle, or SDK was upgraded.
- Verification: 288 JVM unit tests (all non-destructive, fakes/failure injection), 94 web tests, and
  debug APK build verified in CI.
- Release assets include both `Wasted-v4.0.0.apk` (signed release build; Debug Mode defaults OFF, so
  it can really wipe) and `Wasted-v4.0.0-debug.apk` (debug build; Debug Mode defaults ON, wipe paths
  blocked for non-destructive tester trigger/UI checks), each with a SHA-256 checksum file.

### Upgrade Notes
- Install the signed release APK over an existing installation only with the same signing key;
  otherwise uninstall first (which removes local app data and ownership/enrollment state as
  applicable). An unsigned release APK is for build verification only and must not be distributed.
- Release builds are armed by default (Debug Mode OFF). Debug builds remain blocked by default.
- No device/emulator destructive testing is performed in CI; tester device validation is tracked
  separately in `docs/orchestrator/DECISIONS.md`.

## Wasted v3.0.0 - October 22, 2026

### New Features
- Self-hosted Remote Management with a private dashboard, per-device settings overrides, battery and charging display, all-or-selected command targets, and latest-command replacement per device.
- Biometric app unlock setting, so the launch prompt can be turned off.

### Enhancements
- P2P security now uses certificate pinning and an encrypted peer database (re-pair existing peers once).
- Home screen Help explains the secret code, wipe options, protection level, and setup.