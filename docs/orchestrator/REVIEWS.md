# Review Register — WastedFork

Public-safe tracking register for code review findings. It records confirmed triage outcomes,
severity, area, owner dispositions, and the fix batch owned by [`ROADMAP.md`](../../ROADMAP.md).
Owner decisions are canonical in [`DECISIONS.md`](DECISIONS.md) (D10–D15, 2026-12-29; D16,
2026-12-30).

**Pre-stable gate (2026-12-29, updated after v4.0.1 publication; post-v4.0.1 E1/E2/F21/F22 review
and v4.1.0 publication added 2026-12-31):** **F20 closed with GO; v4.0.1 pre-release published;
v4.1.0 pre-release published (tag `v4.1.0` at `5713df8`, release id `505090452`).** The fifth independent
verification review (review-5, `evidence/review-5.md`, local and gitignored) of `72c4c87` returned
**GO**: N-1, N-2 and N-3 are verified/closed, R-1–R-5 remain closed, NEW-01–NEW-08 and D15 remain
closed, and no Critical/High/Medium/Low finding remains (only three non-blocking Info notes,
Info-1–Info-3, received in the v4.0.1 preparation). Batches F1–F16 from review-1 are complete and
verified; F17–F19/F18-corr from review-2, F20-fix from review-3 and F20-fix2 from review-4 are
complete. Release `v4.0.1` (`versionCode 46`, `versionName 4.0.1`, tag `v4.0.1` at `57f8e11`) is
**published as a pre-release** with signed release `Wasted-v4.0.1.apk` (SHA-256
`205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a`, signer certificate SHA-256
`ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`), debug tester
`Wasted-v4.0.1-debug.apk` (SHA-256 `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7`),
and `.sha256` files: <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1>. The GitHub
`v4.0.0` pre-release is historical/**OUTDATED/SUPERSEDED** (its binaries predate F1–F16). Stable
promotion remains gated by project-owner approval and tester coverage/sign-off (D9/D14/OPEN-2);
device/tester gates remain per `TESTER_GUIDE.md`. **Post-v4.0.1:** independent review-6
(`evidence/review-6.md`, local gitignored) of E1+E2 (`7872d61`) returned **NO-GO**; fix batch
**F21** addressed all review-6 findings and **F22** completed Italian localization (1024 keys in
`values` and `values-it`, keyed `AppText`/`AppTextDefaults`; local 589 JVM tests / 61 suites, 94 web
tests). The seventh independent review (review-7, `evidence/review-7.md`, local gitignored) on
`4144bb1` (F21 + F22; docs `e453484`) returned **GO** to prepare the next feature release
(E1 + E2 + F21 + F22) with no Critical/High/Medium finding, 2 non-blocking Low notes (`Low-1`
REVIEWS alignment for F22; `Low-2` IT wording of "prompt" as "conferme" in 5 safety strings) and
Info-1/Info-2/Info-3 non-blocking notes. Both Low notes are fixed in the **v4.1.0** preparation
(this register aligned; safety copy corrected without placeholder/logic changes); Info-1/Info-2/
Info-3 remain documented non-blocking follow-up notes. `v4.1.0` (`versionCode 47`,
`versionName 4.1.0`, tag `v4.1.0` at commit `5713df8096793eced7ca62135de6701dba2b4ca2`) is
**published as a pre-release** from this perimeter (GitHub release id `505090452`,
<https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>; signed release + debug APKs and
`.sha256` verified after download; see `ROADMAP.md`/`RELEASE.md`/`VERIFICATION.md`); `v4.0.1`
remains historical and unchanged.

## Scope and method

- Triage date: 2026-12-29 (owner dispositions recorded 2026-12-29).
- Reviewed evidence: `evidence/review-1.md` (review-1).
- Code reference: code tag `v4.0.0` = `61c8f51cd7abbd38fcbf0a30e4b1c8f086080f89`; triage HEAD
  `fe78663` (docs-only delta since `v4.0.0`). Every finding was re-checked against the current
  code at HEAD.
- Method: static, non-destructive inspection only at triage time. No source changes, devices,
  emulators, ADB, destructive operations, or Gradle/build/test execution were used for triage.
  Subsequent F1–F16 fix-batch verification (JVM tests/builds, web tests, CI) is recorded below and
  remained non-destructive.
- **Public-safe policy:** for unresolved security-sensitive findings, this register intentionally
  omits reproduction and exploit details. Only ID, severity, area, impact class, triage/disposition
  status, and fix batch are recorded until the fix is verified.

## Status summary

| Item | Count |
| --- | --- |
| Findings in review-1 | 16 |
| Confirmed (including qualified findings) | 16 |
| Additional code finding confirmed (review §5 item 7) | 1 |
| Total findings | 17 |
| Accepted risk / accepted limitation by owner decision | 2 (`HIGH-02`, `LOW-01`) |
| Policy resolved, docs/UI and guard aligned | 1 (`MED-05`) |
| Fixed in post-review fix batches | 14 (`CRIT-01`, `HIGH-01`, `HIGH-03`, `HIGH-04`, `HIGH-05`, `MED-01`, `MED-02`, `MED-03`, `MED-04`, `MED-06`, `LOW-02`, `LOW-03`, `LOW-04`, `LOW-05`; F1–F4, F6–F15) |
| Findings with fix batches remaining | 0 |
| Confirmed verification gaps open | 0 (all closed by F1–F15 + F16; device/binder gates tracked in `TESTER_GUIDE.md`) |
| Automated post-review batches complete | F1–F16 (2026-12-29); F20 verification gate closed by review-5 GO (2026-12-29) |
| Review-2 fix batches complete | F17–F19, F18-corr complete (2026-12-29); F20 verification closed — review-5 GO (2026-12-29) |
| Review-3 residual findings | 5 (`R-1`–`R-5`); all Closed/Verified (F20, review-5 GO) |
| Review-4 residual findings | 3 (`N-1`–`N-3`), fixed in F20-fix2 (N-3 docs-only); all Closed/Verified (F20, review-5 GO) |
| Review-5 findings | 0 Critical/High/Medium/Low; 3 non-blocking Info notes (Info-1–Info-3) received in the v4.0.1 preparation |
| Review-6 findings (E1+E2) | 1 High (`R6-H1`), 2 Medium (`R6-M1`, `R6-M2`), 2 Low (`R6-L1`, `R6-L2`), 4 Info notes; **NO-GO** on `7872d61`; all fixed in F21, verified/closed by review-7 GO |
| Review-7 findings (E1+E2+F21+F22) | **GO** on `4144bb1`; no Critical/High/Medium finding; 2 non-blocking Low notes (`Low-1` REVIEWS alignment, `Low-2` IT safety wording) fixed in the v4.1.0 preparation; Info-1/Info-2/Info-3 non-blocking/documented |
| Pre-stable gate | Automated batches complete through F20-fix2; F20 closed by review-5 GO; v4.0.1 pre-release published (tag `v4.0.1`, signed release + debug APKs/checksums, unchanged); project-owner approval and tester coverage/sign-off pending (D9/D14/OPEN-2). Post-v4.0.1 E1+E2+F21+F22 reviewed **GO** by review-7 (589 JVM tests / 61 suites, 1024 localization keys); v4.1.0 (versionCode 47) pre-release published (tag `v4.1.0` at `5713df8`, release id `505090452`, four assets verified); parallel wipe scheduler deferred to a later release |
| Rejected as false positive | 0 |
| Unresolved security-sensitive findings with details withheld | 0 |

## Second independent review (review-2, 2026-12-29)

- **Evidence:** `evidence/review-2.md` (gitignored, local only); reviewed delta `v4.0.0`
  (`61c8f51`) → `mod` (`204d345`); static, read-only, no source changes and no device/ADB/build
  execution.
- **Verdict:** **NO-GO** to freeze `204d345` for v4.0.1. F1–F16 closures are substantially verified;
  two High blockers and related regressions remain in the delta.
- **Public-safe policy:** no exploit/reproduction details for unresolved security-sensitive findings
  are recorded here; full details are in the local evidence report and will be added to batch work.

| ID | Severity | Area | Status | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| NEW-01 | High | Debug Mode / direct boot / startup reconciliation | Closed/Verified (F20, review-5 GO) | Startup/unlock reconciliation now uses one explicit authority: a valid explicit direct-boot DPS Debug Mode value (on/off) wins over a valid credential value, while corrupt, initialized-empty, wrong-type, or unreadable state stays fail-closed ON and is never overwritten with false. Failed outcomes are returned/logged and surfaced to UI with differentiated wording that only claims Debug Mode stays ON when fail-closed ON is effective (R-4). Covered by `UnlockReconciliationTest`/`RobustPreferencesTest`. | F17, F20-fix |
| NEW-02 | High | Local triggers / async lifecycle | Closed/Verified (F20, review-5 GO) | Local-trigger wipe is anchored to the dedicated foreground `TriggerExecutionService` (startForeground before task, no P2P/remote dependency); receivers/USB/JobService complete `goAsync()`/`jobFinished` at handoff, Activity triggers start the anchor and finish, and platform-refused foreground launches fall back once to the background dispatcher. F20-fix serializes start-id registration, task submission, and idle `stopSelf` under one lock shared with the runner so a queued second trigger (D15) keeps the foreground anchor active; submit failure is handled (R-2). Covered by `TriggerExecutionAnchorTest`/`TriggerActionTest`; device lifecycle/ANR checks are a tester gate. | F18, F20-fix |
| NEW-03 | Medium | P2P local reset / UI thread | Closed/Verified (F20, review-5 GO) | Explicit local reset from the P2P screen runs off the main thread via `P2PLocalResetRunner`/`lifecycleScope`+IO; result delivery and message update occur on the main thread only while the fragment is added and has a view, preserving the confirmation dialog/messages. Covered by `P2PLocalResetRunnerTest`. | F18 |
| NEW-04 | Medium | Local trigger dispatcher / duplicate triggers | Closed/Verified (F20, review-5 GO); reclassified — not a defect (owner D15) | The earlier finding treated queued duplicate local triggers as a single-flight bypass. Owner D15 clarifies that an accidental double wipe is acceptable and preferable to a missed wipe: a recognized local trigger must not be rejected/coalesced because another is active. F18-corr removes `TriggerFlightGate`/`duplicateRejected`; a second local trigger is accepted and queued on the foreground/fallback single-thread anchor and runs its own complete lock/reset/recast sequence after the first (two sequential attempts). The process-wide `ResetExecutor` lock and `WipeAttemptRegistry` remain (D14). Covered by `TriggerActionTest`/`TriggerExecutionAnchorTest`. | F18-corr |
| NEW-05 | Low | Remote outbox ordering | Closed/Verified (F20, review-5 GO) | Outbox transition chain is stopped and removed for a command after fatal `Drop`, malformed entry, or exhausted `maxAttempts`; later transitions are blocked instead of sent out of order (server notification only; never retries the wipe). Covered by `RemoteSyncCoordinatorTest` and `DirectBootCommandDaoTest`. | F19 |
| NEW-06 | Low | Outcome honesty after timeout | Closed/Verified (F20, review-5 GO) | `TIMED_OUT` attempts are treated as possibly destructive: timeout followed by Debug Mode ON returns an honest `Partial` with report and coherent blocked backend IDs and timeout-safe wording, never "not executed"/"no destructive work". P2P ACK mapping propagates the report/attempt summaries and possibly-destructive flag through `RESET_ACK`; partial/timeout ACK wording says the full factory reset was not confirmed instead of "not initiated" when a full-reset attempt timed out (R-3). F20-fix2 makes the mixed full-reset timeout + best-effort completion partial wording timeout-safe in the orchestrator, P2P ACK and remote event (never "not initiated"/"not executed"/"no destructive work" after timeout) and makes the remote `BestEffort` event timeout-aware while keeping terminal `failed`/`best_effort` result code (N-1/N-2). Remote `force_reset` maps timeout partial outcomes to terminal `failed` + `best_effort_partial` with honest events. Covered by `WipeOrchestratorTest`, `ResetExecutorTest`, `P2PResetCommandHandlerTest`, and `RemoteCommandProcessorTest`. | F19, F20-fix, F20-fix2 |
| NEW-07 | Low | Unlocked storage read robustness | Closed/Verified (F20, review-5 GO) | Unlocked non-Debug reads fall back to the fresh DPS mirror when the credential store throws; Debug Mode remains fail-closed ON; credential-open failures are handled without crashing startup; trigger parameter read failures become controlled fail-closed parameters routed through the Debug Mode gate. Covered by `RobustPreferencesTest`. | F17 |
| NEW-08 | Info/Low | Storage performance, Tile lifecycle, tests | Closed/Verified (F20, review-5 GO) | F17 adds mirror-only/marker-only rollback tests, verifies/surfaces non-Debug mirror write failures, and debounces/flushed Recast text writes without weakening synchronous write-through freshness. F20-fix fixes the debounce regression (R-1): per-field pending writes via `KeyedTextWriteDebouncer` preserve edits to multiple Recast fields within 250 ms and flush all pending fields on pause/destroy in order. F19 adds the `TileStatusRefreshCoordinator` lifecycle seam, cancels tile status refresh in `onStopListening`/`onDestroy`, suppresses late results, gates apply on active listening lifecycle, null-checks `qsTile`, and closes the related test gaps. Covered by `RecastTextWriteDebounceTest`, `TileStatusRefreshCoordinatorTest`, and `WipeStatusRefreshTest`. | F17, F19, F20-fix |

**Review-2 fix gate:** F17–F19, F18-corr, F20-fix and F20-fix2 are complete; the F20 independent
verification review (review-5, **GO** on `72c4c87`) confirmed NEW-01–NEW-08 closed (NEW-04
reclassified — not a defect — by owner D15), R-1–R-5 closed, and D15 alignment (queued duplicate
local triggers, no dispatch rejection). The gate is closed; `v4.0.1` is published as a pre-release
(see `ROADMAP.md` and `RELEASE.md`). Tester/device gates remain per `TESTER_GUIDE.md`.

## Third independent review (review-3, 2026-12-29)

- **Evidence:** `evidence/review-3.md` (gitignored, local only); reviewed delta `204d345` →
  `412b0dc` (F17–F19 and F18-corr); static, read-only review; no source changes, device/ADB, or
  build/test execution in that review.
- **Verdict:** **NO-GO** to freeze `412b0dc` and prepare the `v4.0.1` pre-release. NEW-01–NEW-08
  and D15 closures were substantially verified, but the review confirmed two regressions introduced
  by F17/F18 (R-1, R-2) and a timeout wording residue in F19 (R-3), plus non-blocking R-4/R-5. All
  five findings were fixed in F20-fix and later verified/closed by the F20 re-verification (review-5,
  GO on `72c4c87`).
- **Public-safe policy:** summaries below omit reproduction details; full details remain in the
  local evidence report.

| ID | Severity | Area | Status | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| R-1 | Low (F17 regression) | Recast UI / text write debounce | Closed/Verified (F20, review-5 GO) | The single pending text-write runnable could drop one field's write when another Recast field was edited within the 250 ms debounce window, including pause/destroy flush. F20-fix extracts pure `KeyedTextWriteDebouncer` with per-field pending writes and ordered `flushAll`; Recast uses distinct keys for the four fields, keeps flush on pause/destroy, and each write remains a synchronous DPS write-through. Covered by `RecastTextWriteDebounceTest` (order, coalescing, flush, DPS freshness, static wiring guard). | F20-fix |
| R-2 | Low/Medium (F18/D15 race) | TriggerExecutionService foreground anchor | Closed/Verified (F20, review-5 GO) | Start-id update could overlap with task completion and `onIdle` → `stopSelf(newStartId)`, stopping/removing foreground while a second queued trigger (D15) was starting or active. F20-fix extracts pure `TriggerServiceLifecycle` that serializes start-id registration, task submission, and idle `stopSelf` with one lock shared with `TriggerServiceRunner`; failed submission reports the error and stops only when idle; duplicate local triggers remain accepted/queued sequentially and the FGS anchor is preserved. Covered by `TriggerExecutionAnchorTest` (queued second task, finish-first/start-second boundary, submission failures, unknown start) and updated tester gate. | F20-fix |
| R-3 | Low (F19 residue) | P2P ACK outcome wording | Closed/Verified (F20, review-5 GO) | Partial ACK wording could claim "full factory reset was not initiated" even when a full-reset attempt was `TIMED_OUT` and might have been initiated later. F20-fix uses "full factory reset was not confirmed" and names timed-out possibly-destructive attempts (also for timeout best-effort ACKs), consistent with orchestrator/remote wording; never "not initiated"/"not executed"/"no destructive work" after timeout. F20-fix2 extends the timeout-safe wording to the mixed full-reset timeout + best-effort completion partial path and filters misleading partial reasons in the P2P ACK and remote event (N-1). Covered by `P2PResetCommandHandlerTest`. | F20-fix, F20-fix2 |
| R-4 | Info | Reconciliation warning UI wording | Closed/Verified (F20, review-5 GO) | Reconciliation failure toast always said "Debug Mode stays ON" even for non-Debug failures (e.g. only mirror sync failed with Debug Mode reconciled OFF). F20-fix adds pure `UnlockReconciliationWarning.message`: claims fail-closed ON only when Debug Mode actually remained ON; other failures use differentiated/neutral wording, and MainFragment uses the helper. Covered by `UnlockReconciliationTest` + static guard. | F20-fix |
| R-5 | Info | Architecture documentation wording | Closed/Verified (F20, review-5 GO) | ARCHITECTURE.md still described local-trigger handoff as "ignored/rejected" after D15 removed dispatch rejection. F20-fix updates it to "ignored (disabled/bit off) or dispatch failed" and reviews related D15/F18-corr wording. No runtime change. | F20-fix |

**Review-3 fix gate:** R-1–R-5 were fixed in F20-fix (2026-12-29); review-4 verified R-1, R-2,
R-4 and R-5 and confirmed the R-3 mixed-path residual N-1, fixed in F20-fix2. The F20 re-verification
(review-5, **GO** on `72c4c87`) verified the fixes and the unchanged D15/FGS/timeout-honesty
contracts; all five are Closed/Verified (F20, review-5 GO). `v4.0.1` is published as a pre-release
(see `ROADMAP.md`/`RELEASE.md`).

## Fourth independent review (review-4, 2026-12-29)

- **Evidence:** `evidence/review-4.md` (gitignored, local only); reviewed delta `412b0dc` →
  `950c6d4` (F20-fix `fd5e0f0` plus verification docs); static, read-only review with no source
  changes, device/ADB, or build/test execution in that review.
- **Verdict:** **NO-GO** to freeze `950c6d4` and prepare the `v4.0.1` pre-release. F20-fix closures
  for R-1, R-2, R-4 and R-5 were verified, no new Critical/High/Medium finding emerged, and the
  review-2 closures remained verified. Two Low outcome-honesty residuals (N-1, N-2) on timeout
  wording and one documentation note (N-3) remained; all three were addressed in F20-fix2 and later
  verified/closed by review-5 (**GO** on `72c4c87`).
- **Public-safe policy:** summaries below omit reproduction details; full details remain in the
  local evidence report.

| ID | Severity | Area | Status | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| N-1 | Low (R-3/NEW-06 residual) | Outcome honesty / mixed timeout partial wording | Closed/Verified (F20, review-5 GO) | After a full-reset `TIMED_OUT` plus best-effort `COMPLETED` and a mid-sequence Debug Mode ON, the partial wording could still claim "full factory reset was not initiated" in orchestrator, P2P ACK and remote outcomes. F20-fix2 selects timeout-safe wording in `WipeOrchestrator.debugBlockedMidSequence` (completed best-effort work, timeout/possibly destructive work, "full factory reset was not confirmed") and filters misleading "not initiated"/"not executed"/"no destructive work" reasons from partial P2P ACKs and remote partial events when the report/attempts are timeout or possibly destructive. Covered by real mixed-path tests in `WipeOrchestratorTest`, `P2PResetCommandHandlerTest`, and `RemoteCommandProcessorTest`. | F20-fix2 |
| N-2 | Low (NEW-06 residual) | Remote `force_reset` / BestEffort timeout event | Closed/Verified (F20, review-5 GO) | Remote `force_reset` for `ResetResult.BestEffort` ignored the timeout-aware result message/report and emitted a hardcoded "full factory reset was not initiated" event. F20-fix2 derives the event from `result.message`/report via a timeout-aware helper ("timed out"/"full factory reset was not confirmed", never "not initiated"/"not executed"/"no destructive work") while preserving terminal `failed` state and `best_effort` result code; misleading messages fall back to timeout-safe wording. Covered by `RemoteCommandProcessorTest`. | F20-fix2 |
| N-3 | Info | Release documentation alignment | Closed/Verified (F20, review-5 GO) | `RELEASE.md` status table/banner referenced only review-2 and F17–F19/F20 pending, omitting review-3/R-1–R-5 and F20-fix. F20-fix2 aligns `RELEASE.md` with review-3, F20-fix, review-4/N-1–N-3 and F20-fix2 while keeping `v4.0.0` OUTDATED and F20 pending; no version/tag/release change. | F20-fix2 |

**Review-4 fix gate:** N-1–N-3 were fixed in F20-fix2 (2026-12-29); the F20 independent
verification review (review-5, **GO** on `72c4c87`) re-verified F17–F19 + F18-corr + F20-fix +
F20-fix2, confirmed R-1–R-5 and N-1–N-3 closed and NEW-01–NEW-08 closed (NEW-04 reclassified by
D15). The gate is closed; `v4.0.1` is published as a pre-release (see `ROADMAP.md`/`RELEASE.md`).

## Fifth independent review (review-5, 2026-12-29)

- **Evidence:** `evidence/review-5.md` (gitignored, local only); focused final F20 re-verification
  comparing review-2 (`204d345`), review-3 (`412b0dc`) and review-4 (`950c6d4`) → `72c4c87`
  (F20-fix2 `d02d7d4` plus evidence docs `72c4c87`); static, read-only review with no source
  changes, device/ADB, or build/test execution in that review. Static count at `72c4c87`: 506
  `@Test` annotations in 54 `*Test.kt` suites; clean `mod` worktree.
- **Verdict:** **GO** to freeze `72c4c87` and prepare the `v4.0.1` pre-release (`versionCode 45→46`,
  `versionName 4.0.0→4.0.1`, docs, local-keystore signing, tag, new pre-release). N-1, N-2 and N-3
  are verified/closed; R-1–R-5, NEW-01–NEW-08 and D15 remain closed and F20-fix2 introduces no
  regressions. No Critical/High/Medium/Low finding remains; only three non-blocking Info notes were
  recorded.
- **Closure table:**

| Item | Review-5 result | Register status |
| --- | --- | --- |
| N-1 mixed full-reset timeout + best-effort completion partial wording | Verified (orchestrator, P2P ACK, remote event; no misleading wording) | Closed/Verified (F20, review-5 GO) |
| N-2 remote `BestEffort` timeout event | Verified (timeout-safe event; terminal `failed`/`best_effort` preserved; misleading-message fallback) | Closed/Verified (F20, review-5 GO) |
| N-3 release documentation alignment | Verified (F20 gate/docs aligned; historical count handled by Info-1) | Closed/Verified (F20, review-5 GO) |
| R-1–R-5 | Verified closed with no regression | Closed/Verified (F20, review-5 GO) |
| NEW-01–NEW-08 / D15 | Verified closed (NEW-04 reclassified — not a defect — by D15) | Closed/Verified (F20, review-5 GO) |

- **Info notes received in the v4.0.1 preparation (non-blocking):**
  - **Info-1 (RELEASE test count):** `RELEASE.md` rewritten for v4.0.1 with the current actual
    non-destructive suite count (507 tests / 54 suites after the Info-3 test; 506/54 at the reviewed
    `72c4c87`).
  - **Info-2 (`Utils.logResetResult` prefix):** local partial-result log prefix aligned to
    `Partial wipe outcome: <message>` (matching `ResetExecutor`); diagnostics only, no user-facing
    or protocol change.
  - **Info-3 (non-timeout `BestEffort` wording test):** added a `RemoteCommandProcessorTest` case
    asserting a non-timeout `BestEffort` result preserves `full factory reset was not initiated`
    without rewriting to "not confirmed".
- **Local gates after Info-2/Info-3 (2026-12-29):** `testDebugUnitTest` 507/507 tests (54 suites, 0
  failures/errors/skips), `assembleDebug`, unsigned `assembleRelease`, web tests 94/94; generated
  assets inspected and restored. Release preparation commit `b058487` passed
  [Android CI run 52585823880](https://github.com/lateo-im/WastedFork/actions/runs/52585823880) and
  [wrapper validation run 52585823832](https://github.com/lateo-im/WastedFork/actions/runs/52585823832).
- **Release state:** `v4.0.1` is published as a pre-release (tag `v4.0.1` at `57f8e11`; signed
  release + debug APKs/checksums attached); `v4.0.0` remains historical/OUTDATED/SUPERSEDED. Stable
  promotion is not approved (D9/D14/OPEN-2).

## Sixth independent review (review-6, 2026-12-31 — E1 + E2 / D16)

- **Evidence:** `evidence/review-6.md` (gitignored, local only); reviewed delta `f7f098b..7872d61`
  (E1 `29b662a` + docs `9ecf39a`; E2 `16247ef` + docs `7872d61`); static read-only inspection with
  local non-destructive JVM/web verification (578/60 and 94/94) and public CI/tag/release API
  checks; no source changes, device/emulator/ADB/DPM/wipe.
- **Verdict:** **NO-GO** to freeze `7872d61` and prepare the next feature release. The E1/E2
  architecture and the owner invariant "environment check is advisory only, never an orchestrator
  veto" were respected; the findings were concentrated in AOSP blocker parsing, P2P refresh
  cancellation, legacy owner component parsing, and docs/release alignment.
- **Public-safe policy:** summaries below omit reproduction details; full details remain in the
  local evidence report.

| ID | Severity | Area | Status | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| R6-H1 | High | E1 blocker parser / managed profiles | Fixed in F21; re-verification pending | `UserInfo{id:name:flags}` flags are hexadecimal in AOSP, but parser read decimal and ignored malformed lines; a real managed profile (`UserInfo{10:Work profile:30}`) was misclassified `ABSENT`. F21 parses hex (optional `0x`), takes flags after the last colon (colon-safe names), returns `UNKNOWN` for any malformed `UserInfo` line, aligns the legacy `ShizukuManager` helper, and adds real-AOSP fixtures (15 parser tests total). | F21 |
| R6-M1 | Medium | E1 blocker parser / other owner | Fixed in F21; re-verification pending | Clean AOSP `dumpsys device_policy` omits owner headers when no owner exists, so `otherOwner` stayed `UNKNOWN` and Device Owner showed `CONDITIONAL`; the parser also required both markers even for real owner blocks. F21 adds read-only `dpm list-owners` (`no owners`/owner lines) merged with a conservative `device_policy` parser that recognizes complete clean AOSP dumps as `ABSENT`, keeps truncated/OEM output `UNKNOWN`, and handles real AOSP owner blocks; guard allowlists only the three read-only `dumpsys` diagnostics + `dpm list-owners`. | F21 |
| R6-M2 | Medium | E2 P2P refresh / cancellation | Fixed in F21; re-verification pending | P2P setup-card refresh caught `Throwable` around the suspend probe, swallowing `CancellationException`/stale results and potentially overwriting the card with the error state after a newer refresh. F21 uses `EnvironmentGuideRefresh`/`launchInto` (same as Home), checks `isAdded`/view/`_binding`, and hardens the static guard against swallowed probe exceptions/stale callbacks. | F21 |
| R6-L1 | Low | E1 legacy owner collection | Fixed in F21; re-verification pending | `classifyOwnersCollection` extracted both package and qualified class suffix from legacy `mProfileOwners` `ComponentInfo`, reporting Wasted's own owner as `OTHER`/`PRESENT`. F21 strips `/class` via a component-reference regex before comparing packages; own/other legacy collection tests added. | F21 |
| R6-L2 | Low | Docs / tester guide / release readiness | Fixed in F21; re-verification pending | Tester guide presented E1/E2 checks as applying to published `v4.0.1-debug.apk` (which predates E1/E2); `RELEASE.md` lacked next-feature-release prerequisites/count clarification; `REVIEWS.md`/ROADMAP/ARCHITECTURE/CHANGELOG lacked review-6/F21 state and some copy said "complete". F21 aligns docs, states E1/E2 checks require an unpublished debug build from the current commit, records review-6/F21, and adds next-release prerequisites. | F21 |
| Info-1 | Info | P2P callout wording | Fixed in F21 | Shared Shizuku-not-ready callout said "complete the Shizuku steps below" while the P2P card does not render steps; wording now says "complete the Shizuku setup before provisioning". | F21 |
| Info-2 | Info | Setup wording | Fixed in F21 | Residual "Setup card" copy updated to "Setup guide" (evaluator/tests). | F21 |
| Info-3 | Info | P2P API visibility | Documented | P2P setup card remains Android 14+ only while Home shows Device Owner on all APIs; existing documented limitation, not a defect. | — |
| Info-4 | Info | Root absent action label | Fixed in F21 | Root-absent path now labels the explicit action "Grant Root (if already rooted)" to avoid implying a no-wipe root install; warning remains. | F21 |

**Review-6 fix gate:** F21 fixes R6-H1/M1/M2/L1/L2 and Info-1/2/4; F22 completed Italian
localization (1024 keys, local 589 JVM tests / 61 suites, 94 web tests, builds green; see
`ROADMAP.md`/`VERIFICATION.md`). Independent review-7 returned **GO** on `4144bb1` verifying/closing
all review-6 findings (R6-H1/M1/M2/L1/L2 + Info-1/2/4; Info-3 documented) without regression;
`v4.0.1` remains historical and unchanged, and `v4.1.0` (`versionCode 47`, `versionName 4.1.0`) is
published as a pre-release from this perimeter (tag `v4.1.0` at `5713df8`, release id `505090452`,
assets verified).

## Seventh independent review (review-7, 2026-12-31 — E1 + E2 + F21 + F22)

- **Evidence:** `evidence/review-7.md` (gitignored, local only); reviewed commit `4144bb1`
  (`feat: complete Italian localization and keyed UI text (F22)`), parent `47db9a0`; reviewed delta
  `7872d61..4144bb1` (F21 `51d17cd` + docs `47db9a0`, F22 `4144bb1`) and docs `e453484`
  (documentation/verification delta only: `AGENTS.md`, `ROADMAP.md`, `VERIFICATION.md`); static
  read-only inspection with local non-destructive JVM/web/build verification (589/61, 94/94),
  AOSP source/compiled-parser checks, and public CI/tag/release API checks; no source changes,
  device/emulator/ADB/DPM/wipe.
- **Verdict:** **GO** to prepare the next feature release (E1 + E2 + F21 + F22). No
  Critical/High/Medium finding. F21 verifiably closes R6-H1, R6-M1, R6-M2, R6-L1, R6-L2 and
  Info-1/2/4 without regressions; F22 introduces no security, outcome-honesty, or protocol risk and
  does not alter orchestration/trigger/backend semantics. Remaining: 2 non-blocking Low notes
  (`Low-1`, `Low-2`) and non-blocking Info-1/Info-2/Info-3.
- **Public-safe policy:** summaries below omit reproduction details; full details remain in the
  local evidence report.

### Review-6 closure verified by review-7

| Finding | Review-7 result | Register status |
| --- | --- | --- |
| R6-H1 managed-profile hex parsing | Verified (hex flags, last-colon split, malformed -> `UNKNOWN`; AOSP fixtures; compiled parser runner) | Closed/Verified (review-7 GO) |
| R6-M1 clean AOSP other-owner detection | Verified (`dpm list-owners` merged with complete-dump/owner parser; guard read-only allowlist) | Closed/Verified (review-7 GO) |
| R6-M2 P2P refresh cancellation | Verified (`EnvironmentGuideRefresh`/`launchInto`, `isAdded`/view/`_binding`, static guard) | Closed/Verified (review-7 GO) |
| R6-L1 legacy component class suffix | Verified (component-reference package extraction; own/other legacy tests) | Closed/Verified (review-7 GO) |
| R6-L2 docs/tester/release alignment | Verified (F21 docs + F22/CI docs; Low-1 residue fixed in v4.1.0 preparation) | Closed/Verified (review-7 GO) |
| Info-1/Info-2/Info-4 copy fixes | Verified (no "steps below"/"Setup card" residue; root action label truthful) | Closed/Verified (review-7 GO) |
| Info-3 P2P API<34 visibility | Documented (existing limitation, not a defect) | Documented |

### Review-7 notes and disposition

| ID | Severity | Area | Status | Public-safe summary | Disposition |
| --- | --- | --- | --- | --- | --- |
| Low-1 | Low (non-blocking) | Docs / review register | Fixed in v4.1.0 preparation | `REVIEWS.md` still said F21 awaited re-verification and did not mention F22 localization (1024 keys, 589/61) or the E1+E2+F21+F22 perimeter. | Header/status summary/review-6 gate updated, review-7 section added, F22/release-prep state recorded; historical review-1..6 records unchanged. |
| Low-2 | Low (non-blocking) | Italian safety copy | Fixed in v4.1.0 preparation | 5 safety strings (`env_warning_root_best_effort`, `env_dhizuku_ready_warning`, `env_root_manager_warning` twice, `main_root_granted_message`, `main_dhizuku_ready_message`) translated "prompt" as "conferme"; meaning was still "no interactive request" but wording was imprecise. | Replaced with "richieste di autorizzazione"/"richieste" preserving meaning and placeholders (none in these strings); grep confirms no remaining improper "conferme" for "prompt" in IT safety strings. |
| Info-1 | Info | Localization test coverage | Documented (non-blocking follow-up) | `LocalizationParityTest` covers key/placeholder parity, defaults keys, resolver/fallback, Italian misleading-reason filter, clean IT debug-blocked wording; does not assert default text content vs XML, `Application.attachBaseContext` wiring, Italian remote messages, or attribute-bearing `<string>` parsing; review independently confirmed 0 content differences across 1024 keys. | Not required now; recorded as future test-hardening candidate. |
| Info-2 | Info | P2P message→logic coupling | Documented (non-blocking follow-up) | `hasAccountError` uses `message.contains("account")` and `isNoAccountsResult` detects the "✓" prefix; currently works in IT/EN, could drift on future translation edits. | Not a current defect; recorded as future typed-result hardening candidate. |
| Info-3 | Info | AOSP/OEM DPM dump heuristic | Documented (non-blocking limitation) | `isCompleteDpmDump` uses generic markers; clean/truncated AOSP behavior is correct/conservative, OEM reformatting could theoretically yield `ABSENT` instead of `UNKNOWN`; merged `dpm list-owners` gives explicit authoritative absence. | Accepted documented limitation; future hardening only if OEM dumps are observed. |

- **Verification/CI evidence recorded by review-7:** local `testDebugUnitTest` 589 tests / 61 suites
  (0 failures/errors/skips), web 94/94, `assembleDebug`, unsigned `assembleRelease`; generated assets
  inspected/restored; F22 `4144bb1` passed Android CI run
  [`52925093964`](https://github.com/lateo-im/WastedFork/actions/runs/52925093964) and wrapper
  validation run [`52925093981`](https://github.com/lateo-im/WastedFork/actions/runs/52925093981);
  docs `e453484` passed Android CI run
  [`52925168430`](https://github.com/lateo-im/WastedFork/actions/runs/52925168430) and wrapper
  validation run [`52925168451`](https://github.com/lateo-im/WastedFork/actions/runs/52925168451).
- **Release state:** `v4.0.1` (tag `v4.0.1` at `57f8e11`) remains the historical published
  pre-release and is unchanged; a new **v4.1.0** pre-release (`versionCode 47`, `versionName
  4.1.0`, tag `v4.1.0` object `e15f8695...` → commit `5713df8`, GitHub release id `505090452`,
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>) is **published** from
  E1+E2+F21+F22: release prep commit `5713df8` passed Android CI `52927902588` / wrapper
  `52927902499`; tag wrapper validation `52929013210` passed (Android CI branch-scoped); four
  assets uploaded and downloaded/re-hash verified (`Wasted-v4.1.0.apk` 21,443,720 bytes SHA-256
  `070eda2c...`; `Wasted-v4.1.0-debug.apk` 25,717,467 bytes SHA-256 `9051a925...`; both `.sha256`).
  Stable promotion remains gated by project-owner approval and tester coverage/sign-off
  (D9/D14/OPEN-2); no parallel wipe scheduler is included.

## Findings

| ID | Severity | Area | Triage / disposition | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| CRIT-01 | Critical | Debug Mode / local triggers / direct boot | Fixed (F1; verified) | Confirmed; fixed by synchronous write-through to the fresh device-protected plaintext mirror on every relevant write from every writer; direct-boot triggers/gate read the fresh mirror. Fix is write-through freshness, not protected storage (D10/D11). | F1 |
| HIGH-01 | High | Remote `force_reset` | Fixed (F4; verified) | Confirmed; fixed by persisting the conditional marker, invoking reset immediately without awaited server transitions, persisting terminal local state before any notification, and queuing force-reset transitions in a bounded best-effort outbox drained separately (`queueTransition`/`drainOutbox`). Outbox timeout/error never blocks or alters the local result. | F4 |
| HIGH-02 | High | Remote `force_reset` / direct boot / idempotence | Confirmed; accepted limitation (D13) | Direct-boot command journal is memory-only; process death, reboot, a new engine instance, or redelivery can re-execute `force_reset`. Accepted for emergency erasure and documented; normal mode remains exactly-once. | F5 (docs) |
| HIGH-03 | High | Orchestration / local triggers / reliability | Fixed (F7; verified) | Confirmed; fixed by off-main trigger dispatch (background dispatcher plus `goAsync`/`jobFinished` lifecycle hooks) and per-backend watchdog/overall best-effort budget. A hung backend is reported `TIMED_OUT` (never accepted/confirmed), later backends still run, and the process-wide in-flight registry skips duplicate overlapping attempts while a timed-out worker is still alive (D14 option A; no process-per-backend). | F7 |
| HIGH-04 | High | Dhizuku / Device Owner provisioning / compatibility | Fixed (F8; JVM verified; API 28–36 device matrix pending tester gate) | Confirmed; fixed with package-scoped hidden-API exemptions covering nested `$Stub`/`$Stub$Proxy`, applied in both Dhizuku and Device Owner binder bridges; failures are not marked applied and surface explicit `Unsupported`/`Failed` (provisioning keeps its CLI fallback). Device validation across API 28–36 remains a tester gate. | F8 |
| HIGH-05 | High | Debug Mode / persistence / remote | Fixed (F2; verified) | Confirmed; fixed with verified Debug Mode writes (commit + read-back, failure propagation); failed persistence now reports `debug_mode_write_failed` with failed state/event and no false `applied` claim. | F2 |
| MED-01 | Medium | Orchestration / outcome honesty / P2P / remote | Fixed (F9; verified) | Confirmed; fixed with `ResetResult.Partial` preserving completed attempts/report and blocked backend IDs; P2P `partial` ACK, remote `failed`+`best_effort_partial` terminal/event, and notifications are honest and never say "not executed" after completed destructive work. | F9 |
| MED-02 | Medium | Device Owner provisioning | Fixed (F10; verified) | Confirmed; fixed with a durable pending-snapshot marker persisted before setup-state writes, recovered and read-back verified by the next provisioner flow (before idempotency), and cleared only after verified restore; restore/verification failures surface and keep the marker. | F10 |
| MED-03 | Medium | Remote `force_reset` / journal concurrency | Fixed (F6; verified) | Confirmed; fixed with expected-state conditional journal updates and row-count checks, row re-read before the marker, and a shared process-wide journal lock serializing reconcile and processor across engines; expired/superseded rows are not resurrected. | F6 |
| MED-04 | Medium | Debug Mode / fail-closed / persistence | Fixed (F3; verified) | Confirmed; fixed with an explicit initialization/version marker (plus separate plaintext marker store): wrong type, decode/read failure, and initialized-but-missing/lost state fail closed ON in every build type; explicit stored values win; fresh release install remains OFF. Platform XML behavior remains device-validation scope. | F3 |
| MED-05 | Medium | P2P setup UI / documentation | Policy resolved: option B (D12); UI copy aligned and static guard added (F11; verified) | P2P Device Owner setup retains legacy optional Shizuku-assisted profile/package helpers; documented and labeled in UI as an explicit setup-only exception with manual Android Settings instructions/warnings. `DeviceOwnerProvisioner` and trigger/P2P-reset/remote/wipe paths never call them (static guard). | F11 |
| MED-06 | Medium | Manual wipe backend / compatibility / tests | Fixed (F12; JVM verified; device matrix pending tester gate) | Confirmed (one sub-claim corrected); fixed by clearing app data/cache contents while preserving roots, truthful per-item outcomes, API 29 `requestLegacyExternalStorage` + permission strategy, loose external-root files and documented directory coverage, injectable filesystem seam and temp/fake JVM tests. | F12 |
| LOW-01 | Low | Security / local secret storage | Accepted risk (D10); documented and covered by F1 write-through tests | The local trigger secret is replicated into an unencrypted device-protected preference mirror. Under the owner threat model this configuration/secret confidentiality is not a security goal; documented, no protected-storage dependency. | F1 (docs/tests) |
| LOW-02 | Low | Root backend / status UI | Fixed (F13; verified) | Confirmed; fixed with an injectable root bind/connection seam and tracked connection error state: non-prompting readiness returns `UNAVAILABLE` after bind failure, timeout, disconnect, binding death, or UID/IPC failure, and `close()`/`retry()` reset the error state. | F13 |
| LOW-03 | Low | Logging / privacy | Fixed (F14; verified) | Confirmed; fixed with a redaction formatter that logs only account counts and redacted/reduced package identifiers (and redacted profile names); raw `dumpsys account list`/`dumpsys user` output is never logged, with a static grep guard. Legacy setup helper behavior unchanged (D12). | F14 |
| LOW-04 | Low | UI / performance / ANR | Fixed (F15; verified) | Confirmed; fixed with one support+tier snapshot captured off the main thread and shared by Home and the Quick Settings tile, eliminating duplicate `WipeBackends` construction/readiness calls; lifecycle cancellation is safe and presentation behavior is unchanged. | F15 |
| LOW-05 | Low | P2P ACK / UX | Fixed (F9; verified) | Confirmed (new, from review §5 item 7); `P2PResetCommandHandler.resetAckMessage` maps every ACK status to visible feedback, including `debug_blocked` and `partial`, used by `P2PController`. | F9 |

## False-positive and precision review

No finding was discarded as a false positive. The following scope corrections were applied:

- **HIGH-04:** the prefix and missing-exemption defects are confirmed statically and fixed in F8
  with JVM coverage of prefix selection, nested `$Stub` reflection, exemption failure, and the
  resulting explicit outcomes/CLI fallback. The exact binder behavior across Android 9–16 still
  requires device validation (D9/D14) and is recorded as an API 28–36 tester gate; provisioning
  has a CLI fallback, while the Dhizuku full-reset path has no equivalent CLI fallback.
- **MED-04:** malformed-XML behavior could not be verified without a device. The confirmed data
  model gaps were: an unexpected decoded type returned the build default instead of failing closed,
  and an initialized store that is lost/emptied was indistinguishable from a fresh install. Owner
  decision D11 keeps fail-closed corrupt/unreadable handling; F3 closes the data-model gap (JVM
  tests cover wrong type, decode/read failure, initialized-empty/lost store, and marker store).
- **MED-06:** the review sub-claim that unknown directories under `Android/` are uncovered is
  inaccurate: external cleanup recursively removes every top-level directory not in the known
  list, which includes `Android/`. Confirmed issues remain: `dataDir.deleteRecursively()` root
  semantics, API 29 permission/scoped-storage behavior, loose files in the external root skipped,
  and no tests for the Android port.
- **MED-05:** `DeviceOwnerProvisioner` itself never calls profile/package cleanup methods. Owner
  decision D12 keeps the legacy P2P-screen setup helpers as an optional documented exception and
  requires equivalent manual Android Settings instructions.
- **HIGH-02 (review §5 item 3):** owner decision D13 accepts and documents the in-memory
  direct-boot journal limitation; normal credential-protected mode remains exactly-once.
- **LOW-01 (D10):** accepted risk under the emergency-erasure threat model; no protected-storage
  dependency is added to the pre-unlock path. A protected-store variant is deferred to a future
  branch only after tester/hardware validation.
- **Review §5 item 4 (outbox):** confirmed; fixed by F4: force-reset transitions now use
  `queueTransition` from production wiring and are drained separately by `drainOutbox` with bounded
  attempts/timeouts; queue or drain failures never gate or alter the local wipe result.
- **Review §5 item 7 (ACK):** confirmed as a real code gap and registered as LOW-05.
- **Review §5 item 6 (CI/APK claims):** not contradicted during static triage (no build/test/CI/
  artifact execution at triage time). F16 verification closure ran the local JVM/build/web gates and
  recorded green Android CI and wrapper-validation runs for the final F16 commit below; historical
  release artifact/checksum evidence remains in `RELEASE.md`.

## Confirmed verification gaps

| # | Gap at triage HEAD | Covered by |
| --- | --- | --- |
| 1 | No direct-boot/unlocked→locked/local gate/storage-mirror freshness tests. | Closed by F1–F3 (2026-12-29) |
| 2 | Direct-boot journal tests missing; limitation accepted by D13. Normal-mode persistent journal/redelivery remains exactly-once and tested. | Closed by D13/F5 docs and F16 verification (2026-12-29): normal-mode interrupted/redelivered/concurrent/multi-engine tests remain green; `DirectBootCommandDaoTest` covers conditional updates/deferral; F16 documents check confirms no direct-boot exactly-once promise. |
| 3 | No hanging-backend timeout/isolation test and no check that local triggers execute reset off the main thread. | Closed by F7 (2026-12-29; hung/late/budget/overlap fake tests + off-caller async dispatch test) |
| 4 | `DeviceOwnerBinderBridge` has no JVM tests; Dhizuku tests use a fake API; no hidden-API binder matrix tests. | Closed by F8 for JVM/prefix/bridge tests (2026-12-29); API 28–36 device binder matrix remains a tester gate in `TESTER_GUIDE.md` |
| 5 | Debug Mode tests cover pure `resolve` and happy-path boot policy only; no commit-failure, wrong-type, corrupt-store, or real `Preferences`/Tink tests. | Closed by F1–F3 (2026-12-29; fake storage/editor/Tink commit seam tests) |
| 6 | No "best-effort `COMPLETED` then Debug Mode ON" outcome/mapping test. | Closed by F9 (2026-12-29; orchestrator partial outcome + P2P/remote mapping + ACK receiver all statuses) |
| 7 | No provisioning test for process death between setup-state write and restore. | Closed by F10 (2026-12-29; durable pending marker recovery on new instance, failure/mismatch tests) |
| 8 | No `expireMissingPending` vs `executing` marker race test or multi-engine test. | Closed by F6 (2026-12-29) |
| 9 | `ManualWipeBackendTest` uses only `FakePort`; no filesystem port tests (triage mentioned Android manual port). | Closed by F12 for pure/local filesystem tests via `ManualWipeLocalPort`/`ManualWipeFileSystem` (2026-12-29; temp/fake dirs, partial failures, empty/missing dirs, API 24/28/29/30/36 and manifest branches); `ManualWipeBackendTest` remains fake-port orchestration coverage; real Android storage/device checks remain in the approved tester matrix. |
| 10 | P2P tests cover the handler and `isPairedPeer` helper only; no full `P2PController` ingress-gate test with revoked/unpaired/unauthenticated transport cases. | Closed by F16 (2026-12-29): pure `P2PIngressGate` shared by `MessageServer`/`P2PController` with `P2PIngressGateTest` (10 tests) covering missing client certificate, timeout/malformed handshake, certificate mismatch, invalid identity, paired-peer pin change, message identity mismatch, revoked paired peer, unpaired/missing/blank peer, full accepted path, and a static production-path guard; `P2PResetCommandHandlerTest` retains handler/ACK coverage. |
| 11 | Root/Shizuku tests cover the dispatcher/structured shell, not real libsu bind/readiness, bind timeout/disconnect, or non-prompting readiness behavior. | Closed by F13 for the injectable root bind/connection seam and non-prompting readiness (2026-12-29; bind failure, timeout, disconnect/died, retry, close tests) and by F16 for Shizuku readiness (`ShizukuReadiness` pure non-prompting resolver used by `ShizukuManager`; `ShizukuReadinessTest` 6 tests for not running/missing permission/disconnected/ready/exception + source guard; `ShizukuWipeBackendTest` 15 tests covering every `ShellReadiness` state with zero commands). Physical libsu/binder and live Shizuku service behavior remain device-validation scope per D9/D14. |

## Owner decisions resolved (2026-12-29)

1. **Direct-boot triggers and storage (choice 1) → D10/D11:** keep pre-unlock triggers working with
   a synchronously fresh device-protected plaintext mirror (write-through on every relevant write
   from every writer); do not add a mandatory protected-storage dependency; LOW-01 accepted risk
   and documented; protected authoritative storage deferred to a future branch with tester
   validation. Debug Mode behavior (D3/requirement 6) stays unchanged, including fail-closed
   corrupt/unreadable state; document debug build vs Debug Mode.
2. **P2P Device Owner setup helpers (choice 2) → D12:** keep the legacy optional Shizuku-assisted
   profile/package helpers as a documented setup-only exception, with explicit confirmations and
   equivalent manual Android Settings instructions. `DeviceOwnerProvisioner` stays unchanged and
   never deletes accounts/profiles/packages. Optional guided setup automation is a future
   enhancement candidate (Déchaîner's audited flow does not automate account/profile removal).
3. **Hung backends (choice 3) → D14/F7:** option A — execute local wipe off the main thread, add
   per-backend timeout/watchdog and overall best-effort budget, continue after a hung backend,
   report outcomes honestly; process-per-backend isolation not adopted now.
4. **Direct-boot remote journal (choice 4) → D13/F5:** option C — accept and explicitly document
   at-least-once direct-boot `force_reset` re-execution; normal mode remains exactly-once.
5. **Tester validation (choice 5) → D14:** active call for testers with staged guidance:
   non-destructive debug-build checks on non-sacrificial hardware (Debug Mode ON only) and
   destructive matrix on sacrificial hardware with explicit consent; report template with required
   fields and redaction rules. See [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and
   [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md).
6. **Duplicate local triggers (NEW-04) → D15/F18-corr:** accepted and queued sequentially on the
   foreground/fallback anchor after the first completes; a double wipe is acceptable and preferable
   to a missed wipe, so recognized local triggers are not rejected or coalesced at dispatch. The
   process-wide `ResetExecutor` lock and `WipeAttemptRegistry` remain for genuinely simultaneous
   orchestrations and overlapping same-backend attempts (D14).

## Fix batch evidence

### F1–F3 (2026-12-29)

- **F1:** `PreferenceMirrorFreshnessTest` covers synchronous write-through from `Preferences`,
  `LocalSettingsApplier`, P2P snapshot apply, boot policy sync, and the remote engine writer into
  the shared DPS plaintext mirror; locked reads see fresh values and Debug Mode ON blocks with zero
  destructive calls; no protected-storage provider is opened before unlock. Threat model (D10/LOW-01
  accepted risk; best-effort erasure priority; no protected-storage dependency) and debug build vs
  Debug Mode distinction documented in README/ARCHITECTURE/CHANGELOG.
- **F2:** fake editor commit=false, throwing commit, and read-back mismatch tests in
  `RemoteBootPolicyTest`/`RemoteCommandProcessorTest`/`DebugModeStateModelTest`; failed
  `debug_mode_on/off` (including interrupted recovery) reports `debug_mode_write_failed`, local
  `failed` state, and failure event with no false applied state/event.
- **F3:** `DebugModeStateModelTest`/`RemoteBootPolicyTest` cover wrong value/marker types, unknown
  marker version, initialized-then-empty store, decode/read exception, absent store, fresh
  install/legacy defaults, corrupt fallback, legacy explicit migration, and cleared main store
  detection via the separate marker store; `Preferences` and `RemoteBootPolicy` share the aligned
  resolver.
- **Gates:** local `testDebugUnitTest` 321/321, `assembleDebug`, unsigned `assembleRelease`, web
  tests 94/94; generated assets restored after inspection. Commit `8adf437`;
  [Android CI run 52460389338](https://github.com/lateo-im/WastedFork/actions/runs/52460389338) and
  [wrapper validation run 52460389461](https://github.com/lateo-im/WastedFork/actions/runs/52460389461)
  succeeded.

### F4–F6 (2026-12-29)

- **F4:** `RemoteCommandProcessor` invokes `reset()` immediately after the durable conditional
  `executing` marker, persists terminal local state before events or server notifications, emits
  local events from that state, and queues force-reset transition chains after it. `RemoteEngine`
  wires production `RemoteSyncCoordinator.queueTransition`; `drainOutbox` bounds attempts/timeouts
  and defers chained transitions on retry. `RemoteCommandProcessorTest`/`RemoteSyncCoordinatorTest`
  cover a suspending transition fake (reset called once without waiting), terminal-state ordering,
  outbox queue error/timeout isolation, bounded drain timeout, and ordered retry chains.
- **F5:** D13/D7 unchanged; no direct-boot exactly-once promise was added in updated docs; final
  confirmation completed in F16 verification closure below.
- **F6:** expected-state conditional journal updates with row-count checks in
  `RemoteCommandDao`/`DirectBootCommandDao`/`FakeRemoteCommandDao`; row re-read before the marker;
  shared `RemoteJournalLock` serializes reconcile and processor across engines; query-only local
  Room DAO changes (no schema/migration or server SQL changes). Tests cover
  `expireMissingPending` between read and marker (row stays expired, reset uncalled), expired
  debug-blocked rows, concurrent terminal update/redelivery, multi-engine single execution,
  reconcile lock wait, and direct-boot DAO conditional/defer behavior.
- **Gates:** local `testDebugUnitTest` 337/337, `assembleDebug`, unsigned `assembleRelease`, web
  tests 94/94; generated assets inspected and restored. Commit `e813bab`;
  [Android CI run 52464241854](https://github.com/lateo-im/WastedFork/actions/runs/52464241854) and
  [wrapper validation run 52464241932](https://github.com/lateo-im/WastedFork/actions/runs/52464241932)
  succeeded.

### F9–F12 (2026-12-29)

- **F9:** `ResetResult.Partial` preserves completed attempts/report and blocked backend IDs when
  Debug Mode turns ON mid best-effort after a `COMPLETED` attempt; P2P sends `partial` ACK,
  remote persists `failed`/`best_effort_partial` + honest partial event, and
  `P2PResetCommandHandler.resetAckMessage` (used by `P2PController`) covers all statuses incl.
  `debug_blocked`/`partial` with visible UI feedback. Tests cover orchestrator/executor partial
  outcome, P2P mapping/ACK receiver, and remote partial/blocked mapping; blocked boundaries still
  make zero destructive calls.
- **F10:** `DeviceOwnerProvisioner` persists the `user_setup_complete` snapshot through
  `PendingSetupSnapshotStore` (production SharedPreferences synchronous `commit()`) before setup
  writes, recovers/restores with read-back verification before the idempotency check on the next
  flow, and clears the marker only after verified restore; restore/verification failures surface and
  keep the marker; snapshot-null and production-store commit/read failures are tested. Tests include
  simulated process death recovered by a new provisioner instance and no cleanup calls.
- **F11:** D12 policy unchanged; P2P setup UI copy now labels both legacy helpers optional/setup-only
  with manual Settings instructions, destructive warnings, and updated manual-entry copy.
  `SetupHelperPolicyGuardTest` statically guards provisioner/trigger/P2P-reset/remote/wipe paths
  against `removeManagedProfile`/`disablePackage`/equivalent shell commands and confines call sites
  to `P2PNetworkFragment`; F14 account-log redaction was completed separately.
- **F12:** `ManualWipeLocalPort`/`ManualWipeFileSystem` seam clears contents of app data/cache while
  preserving roots (including cache inside data), clears known external public-directory contents,
  deletes loose external-root files and other top-level entries (including `Android/`), and reports
  per-item `CLEARED`/`EMPTY`/`MISSING`/`SKIPPED`/`FAILED` outcomes. API 29 strategy documented and
  implemented (`requestLegacyExternalStorage` + READ/WRITE maxSdk 29 + runtime request; API 30+
  All Files Access; API 24–28 legacy permission). Tests use temp dirs/fake failure filesystem for
  partial failures, empty/missing dirs, manifest/API branches; device checks remain in the approved
  tester matrix.
- **Gates:** local `testDebugUnitTest` 401/401, `assembleDebug`, unsigned `assembleRelease`, web
  tests 94/94; generated assets inspected and restored. Commit `e064d02`;
  [Android CI run 52471523714](https://github.com/lateo-im/WastedFork/actions/runs/52471523714) and
  [wrapper validation run 52471523812](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)
  succeeded.

### F7–F8 (2026-12-29)

- **F7:** `TriggerAction.executeAsync`/`BackgroundTriggerDispatcher` move local trigger lock/reset/
  recast off the caller/main thread; `Utils.fire` keeps gates/lock isolation/recast and builds no
  P2P/remote objects; broadcast/USB receivers use `goAsync()` and `LockJobService` completes via
  `jobFinished`. `WipeOrchestrator` adds `WipeTimeoutPolicy` (per-backend watchdog: 20s full reset,
  60s best effort; 150s best-effort overall budget), honest `WipeOutcome.TIMED_OUT`, continuation
  after hung backends, and `WipeAttemptRegistry` to skip duplicate overlapping attempts while a
  timed-out worker is alive. `WipeOrchestratorTest` covers hung full-reset/best-effort fakes,
  late full-reset completion not reported accepted, budget skipping/bounded duration, and duplicate
  overlap skipping (D14 option A; no process-per-backend). `TriggerActionTest` covers off-caller
  dispatch, prompt return while reset blocks, and unchanged lock-failure/recast behavior.
- **F8:** `HiddenApiExemptions` uses package scope `Landroid/app/admin/` for DPM, interface, and
  nested `$Stub`/`$Stub$Proxy`; `addHiddenApiExemptions` result is verified and failures are never
  marked applied (`Applied`/`NotRequired`/`Unsupported`/`Failed`, retryable). Shared
  `DpmBinderReflection` resolves the nested `$Stub` for both Dhizuku and Device Owner bridges;
  Dhizuku applies exemptions before owner resolution with typed failed/unsupported exceptions
  mapped to `FAILED`; `DeviceOwnerBinderBridge` applies exemptions and returns explicit
  `Failed`/`Unsupported` while `DeviceOwnerProvisioner` keeps the CLI fallback. JVM tests:
  `HiddenApiExemptionsTest`, `DpmBinderReflectionTest`, `DeviceOwnerBinderBridgeTest`,
  `DhizukuWipeBackendTest`, `DeviceOwnerProvisionerTest` (fake nested targets, prefix selection,
  exemption failure/unsupported, CLI fallback). No device run; API 28–36 binder matrix is a tester
  gate in `TESTER_GUIDE.md`; dependency version unchanged (`hiddenapibypass` 6.1).
- **Gates:** local `testDebugUnitTest` 370/370, `assembleDebug`, unsigned `assembleRelease`, web
  tests 94/94; generated assets inspected and restored. Commit `2fb8ec1`;
  [Android CI run 52467686937](https://github.com/lateo-im/WastedFork/actions/runs/52467686937) and
  [wrapper validation run 52467687008](https://github.com/lateo-im/WastedFork/actions/runs/52467687008)
  succeeded.

### F13–F15 (2026-12-29)

- **F13:** `RootShellClient` uses an injectable `RootShellBinder`/`RootShellSession` seam
  (libsu production binder preserved). Non-prompting readiness returns `UNAVAILABLE` after bind
  failure, timeout, disconnect, binding death, or UID/IPC failure; `close()`/`retry()` reset error
  state. `RootShellClientTest` covers bind failure, async failure, timeout + late connect ignored,
  disconnect, binding death, close, retry, non-root rejection, UID/IPC failure, and non-prompting
  readiness.
- **F14:** `AccountDiagnosticsFormatter` logs only counts and redacted/reduced package identifiers
  plus redacted profile names; `ShizukuManager` never writes raw `dumpsys account list`/`dumpsys
  user` output or account/profile identifiers to logcat. Legacy setup helper functional behavior
  is unchanged (D12). `AccountDiagnosticsFormatterTest` includes a static grep guard over main
  sources.
- **F15:** `WipeStatusProvider` captures one support+tier snapshot with a single `WipeBackends`
  construction/readiness pass; `DeviceAdminManager.getWipeStatusSnapshot()` feeds
  `getResetSupport()`/`getProtectionTier()`. `WipeStatusRefresh` evaluates off the main thread with
  lifecycle-cancellation-safe delivery; `WipeStatusPresentation` rules are shared by Home
  (`MainFragment`) and the Quick Settings tile (`TileService`). `WipeStatusRefreshTest` covers
  off-main evaluation, single snapshot reuse, callback threading, cancellation suppression,
  failure fallback, and the shared-path source guard.
- **Gates:** local `testDebugUnitTest` 425/425, `assembleDebug`, unsigned `assembleRelease`, web
  tests 94/94; generated assets inspected and restored. Commit `c8eb1b5`;
  [Android CI run 52476206626](https://github.com/lateo-im/WastedFork/actions/runs/52476206626) and
  [wrapper validation run 52476206472](https://github.com/lateo-im/WastedFork/actions/runs/52476206472)
  succeeded.

### F16 (2026-12-29)

**Pre-stable gate:** automated post-review batches F1–F16 complete; project-owner promotion
approval and tester coverage/sign-off pending. `v4.0.0` remains a pre-release; no tag, release, or
release asset changed.

- **Gap-by-gap verification of F1–F15 closures (all green):**
  1. Direct-boot freshness/no protected-storage dependency — `PreferenceMirrorFreshnessTest`
     (write-through from Preferences/LocalSettingsApplier/P2P snapshot/boot policy/remote writer;
     locked reads; DebugBlocked zero calls; locked path never opens protected storage).
  2. Journal/direct-boot limitation (D13/F5) — normal-mode idempotence/redelivery tests in
     `RemoteCommandProcessorTest` remain green (interrupted `executing` never re-executed; terminal
     redelivery ignored; concurrent terminal/redelivery; multi-engine single execution;
     `expireMissingPending` vs marker race); `DirectBootCommandDaoTest` covers conditional
     updates/deferral; canonical docs contain no direct-boot exactly-once promise.
  3. Hanging backend/off-main triggers — `WipeOrchestratorTest` (timeout, late completion never
     accepted, overall budget, duplicate overlap skip) and `TriggerActionTest` (off-caller async
     dispatch, prompt return, lock failure isolation).
  4. Hidden-API bridge — `HiddenApiExemptionsTest`, `DpmBinderReflectionTest`,
     `DeviceOwnerBinderBridgeTest`, `DhizukuWipeBackendTest`/`DeviceOwnerProvisionerTest` (API 28–36
     device binder matrix remains in `TESTER_GUIDE.md`).
  5. Debug Mode store failure/corruption — `DebugModeStateModelTest`, `RemoteBootPolicyTest`,
     `RemoteCommandProcessorTest` (commit false/throw/read-back, wrong type/marker, initialized
     empty/lost store, decode/read exception, fresh defaults).
  6. Partial outcome honesty — `WipeOrchestratorTest`/`ResetExecutorTest` partial completion,
     `P2PResetCommandHandlerTest` ACK mapping/receiver, `RemoteCommandProcessorTest` honest partial
     terminal state/event.
  7. Provisioning interruption — `DeviceOwnerProvisionerTest` (process death recovered by new
     instance, marker retained on restore/verification failure, snapshot-null, no cleanup calls).
  8. Journal race/multi-engine — `RemoteCommandProcessorTest` + `RemoteSyncCoordinatorTest` +
     `DirectBootCommandDaoTest` (conditional updates, row re-read, shared journal lock,
     expire/marker race, multi-engine, bounded/ordered outbox retry/timeout).
  9. Manual port — `ManualWipeLocalPortTest` temp/fake dirs, partial failures, API/manifest branches;
     `ManualWipeBackendTest` fake-port orchestration; device storage checks remain tester matrix.
  10. Full P2P ingress gate — new pure `P2PIngressGate` used by `MessageServer` and `P2PController`;
      `P2PIngressGateTest` (10 tests) covers revoked peer, unpaired/missing/blank peer,
      unauthenticated transport (no client cert, handshake timeout/malformed/certificate mismatch/
      invalid identity, paired certificate pin change, message identity mismatch) and a static
      production-path guard.
  11. Root/Shizuku readiness — `RootShellClientTest` (13 tests) for F13; new `ShizukuReadiness` pure
      non-prompting resolver wired into `ShizukuManager.readiness()` with `ShizukuReadinessTest`
      (6 tests: not running, missing permission, disconnected, ready, each check throwing, source
      guard against prompt/bind/execute); `ShizukuWipeBackendTest` (15 tests) covers every
      `ShellReadiness` state with zero commands. Physical libsu/binder/live Shizuku behavior remains
      device-validation scope per D9/D14.
- **Docs alignment:** outbox retries clarified as bounded server-notification retries only (never
  re-invoking the local wipe) in README/ARCHITECTURE/DECISIONS/CHANGELOG; manual port tests
  described as pure/local filesystem seam with device checks in the tester matrix; README/
  DECISIONS/ARCHITECTURE/RELEASE/AGENTS/ROADMAP/docs index aligned with D10–D14 and pre-stable
  status; `TESTER_GUIDE.md`/`TESTER_REPORT_TEMPLATE.md` updated (revoked/unpaired P2P check,
  pre-stable status, `Partial`/`NotSupported` outcome field). `REVIEWS.md` and `ROADMAP.md`
  status/evidence aligned.
- **Gates:** local `testDebugUnitTest` 442/442 (48 suites), `assembleDebug`, unsigned
  `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit `40426d9`;
  [Android CI run 52479500994](https://github.com/lateo-im/WastedFork/actions/runs/52479500994) and
  [wrapper validation run 52479500990](https://github.com/lateo-im/WastedFork/actions/runs/52479500990)
  succeeded.

### F17 (2026-12-29)

- **NEW-01:** shared `UnlockReconciliation` startup sequence (Debug Mode reconciliation, safe
  direct-boot snapshot apply, DPS mirror sync) used by `Application`, `RestartReceiver`, and
  `ForegroundService`; valid explicit direct-boot DPS Debug Mode value wins over valid credential
  value (direct-boot `debug_mode_on`/`debug_mode_off` survive unlock); corrupt/initialized-empty/
  wrong-type/unreadable credential or mirror state stays fail-closed ON without overwrite; failed
  results are returned/logged and exposed for UI warning. `UnlockReconciliationTest` covers both
  direct-boot directions, corrupt-state variants, construction failure, rollback, and applyTo
  guard.
- **NEW-07:** `Preferences` non-Debug reads fall back to the fresh DPS mirror when the credential
  store throws; Debug Mode stays fail-closed ON; `Preferences.create`/`Application` handle credential
  open/initialization exceptions without crashing; `TriggerAction.parametersFromPreferences` routes
  unreadable trigger configuration through controlled fail-closed parameters and the Debug Mode
  gate. `RobustPreferencesTest` covers credential `readThrows` fallback + zero-call `DebugBlocked`,
  controlled parameter failure, and startup open failure.
- **NEW-08 (F17 part):** mirror-only/marker-only rollback tests plus non-Debug write commit/read-back
  verification and failure surfacing in `Preferences`/`RemoteBootPolicy`; Recast text edits
  debounce/flush and unchanged string/timer values are skipped without weakening synchronous
  write-through freshness. Tile refresh cancellation and remaining NEW-08 closure were completed
  in F19 below.
- **Gates:** local `testDebugUnitTest` 456/456 (50 suites), `assembleDebug`, unsigned
  `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit `2c9f19c`;
  [Android CI run 52545082351](https://github.com/lateo-im/WastedFork/actions/runs/52545082351) and
  [wrapper validation run 52545082163](https://github.com/lateo-im/WastedFork/actions/runs/52545082163)
  succeeded.

### F18 (2026-12-29)

- **NEW-02:** dedicated non-exported, direct-boot-aware `TriggerExecutionService` (`specialUse`
  foreground type on API 34+, no P2P/remote imports) calls `startForeground` at the start of
  `onStartCommand` before consuming a single prepared task registered by
  `AnchoredTriggerDispatcher`/`TriggerTaskRegistry`; `TriggerServiceRunner` executes it on the
  service worker and stops the service when idle. `TriggerAction.executeAsync` separates
  `onHandoff` (receivers/USB/`LockJobService` complete `goAsync()`/`jobFinished` promptly after the
  handoff) from `onComplete`; Activity triggers start the anchor and finish. If the platform
  refuses the foreground launch, the task is removed from the registry and handed once to
  `BackgroundTriggerDispatcher` as best-effort fallback. Gates, lock isolation, recast, and no
  P2P/remote object construction are preserved. `TriggerExecutionAnchorTest` (6) covers single
  handoff/order, fallback once, failure propagation, sequential runner/idle, and static
  anchor/lifecycle guards; `ForegroundSubsystemsTest` (+1) covers the trigger foreground mask.
- **NEW-03:** `P2PNetworkFragment`'s explicit local Reset action uses the JVM-testable
  `P2PLocalResetRunner` to run `RemoteControlManager.executeLocalReset()` on `Dispatchers.IO` from
  `viewLifecycleOwner.lifecycleScope`, delivers the result on the main thread, and shows the
  existing message only if the fragment is still added and has a view; confirmation dialog and
  messages are unchanged. `P2PLocalResetRunnerTest` (3) covers off-main execution, main delivery,
  detached-host suppression, and a static guard.
- **NEW-04 (superseded by D15/F18-corr):** F18 originally added a process-wide `TriggerFlightGate`
  acquired at dispatch in `TriggerAction.executeAsync`; a second local trigger while one was active
  was rejected/coalesced immediately with `Outcome.duplicateRejected` and `onHandoff`/`onComplete`
  promptly, never queued on the dispatcher, and never ran a second lock/reset/recast after the
  first finished. That rejection/coalescing policy was reclassified — not a defect — by owner D15;
  F18-corr removes `TriggerFlightGate`/`duplicateRejected` so a recognized duplicate local trigger
  is accepted and queued sequentially (see F18-corr evidence below). The process-wide
  `ResetExecutor` lock remains for genuinely simultaneous orchestrations (D14).
- **Gates:** local `testDebugUnitTest` 470/470 (52 suites), `assembleDebug`, unsigned
  `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit `3457834`;
  [Android CI run 52552820371](https://github.com/lateo-im/WastedFork/actions/runs/52552820371) and
  [wrapper validation run 52552820497](https://github.com/lateo-im/WastedFork/actions/runs/52552820497)
  succeeded. Non-destructive only; real receiver/Activity lifecycle, cached/frozen process, ANR and
  sequential duplicate-trigger checks are recorded in `TESTER_GUIDE.md` (D9/D14/OPEN-2).

### F19 (2026-12-29)

- **NEW-06 (outcome honesty after timeout):** `WipeOrchestrator` treats `COMPLETED` and
  `TIMED_OUT` attempts as possibly destructive at every mid-sequence Debug Mode boundary. A
  timeout followed by Debug Mode ON now returns `ResetResult.Partial` with the preserved report,
  coherent blocked remaining backend IDs (including remaining full-reset + best-effort after a
  full-reset timeout), and timeout-safe wording that never claims "not executed"/"no destructive
  work". Best-effort results containing a timed-out full reset report the factory reset as
  unconfirmed, and failure messages prefer timeout details. `P2PResetCommandHandler.ExecutionResult`
  now carries the `WipeReport`, attempted backend IDs/outcome summaries, and a possibly-destructive
  flag; `RemoteControlManager` includes them in `RESET_ACK`, `P2PController` forwards them to
  `resetAckMessage`, and defensive `DebugBlocked`+timeout mapping becomes honest `partial`.
  Remote `force_reset` maps timeout `Partial` (and defensive timeout `DebugBlocked`) to terminal
  `failed` + `best_effort_partial` with honest events. Tests cover real best-effort timeout + Debug
  Mode ON, full-reset timeout blocked IDs, P2P ACK mapping, and remote terminal/event mapping.
- **NEW-05 (outbox chain blocking):** `RemoteSyncCoordinator.drainOutbox` stops a command's
  transition chain on fatal `Drop`, malformed entry, or exhausted `maxAttempts`, marks the command
  blocked for the rest of the drain, and removes its pending chain via the new query-only
  `RemoteCommandDao.deleteOutboxForCommand` (implemented by Room, `DirectBootCommandDao`, and
  `FakeRemoteCommandDao`; no schema change). Later transitions are never sent out of order; outbox
  retries remain server-notification-only and never retry the local wipe. Tests cover fatal first
  transition with chain cancellation and maxAttempts exhaustion without out-of-order sends.
- **NEW-08 remaining (tile lifecycle/tests):** `TileStatusRefreshCoordinator` provides a pure
  JVM-testable lifecycle seam; `TileService` cancels the in-flight status refresh in
  `onStopListening`/`onDestroy`, suppresses stale/late results, gates apply on the active listening
  lifecycle, and null-checks `qsTile` before updating. `TileStatusRefreshCoordinatorTest` covers
  delivery/failure, stop cancellation/late suppression, restart stale-result suppression, destroy
  suppression, and a static guard; `WipeStatusRefreshTest` static guard covers tile lifecycle/null
  wiring. Leftover review-2 gap tests for NEW-05/NEW-06/NEW-08 are closed; F17/F18/F18-corr coverage
  remains intact and D15 duplicate-trigger behavior is unchanged.
- **Gates:** local `testDebugUnitTest` 486/486 (53 suites, 0 failures/errors/skips), `assembleDebug`,
  unsigned `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit
  `0d89bc4`;
  [Android CI run 52562204046](https://github.com/lateo-im/WastedFork/actions/runs/52562204046) and
  [wrapper validation run 52562203996](https://github.com/lateo-im/WastedFork/actions/runs/52562203996)
  succeeded. Non-destructive only; device/tester gates remain per `TESTER_GUIDE.md`
  (D9/D14/OPEN-2).

### F18-corr (2026-12-29)

- **D15 / NEW-04 reclassification:** owner decision D15 records that an accidental double wipe is
  acceptable and preferable to a missed wipe; a recognized local trigger must not be rejected,
  suppressed, or coalesced merely because another local trigger is active. Removed
  `TriggerFlightGate`, `Outcome.duplicateRejected`, and the related dispatch/`Utils.fire` handling.
  A second valid local trigger is accepted and queued on the foreground/fallback single-thread
  anchor and runs its own complete lock/reset/recast sequence after the first (two sequential
  attempts). The FGS anchor, prompt handoff, Debug Mode gate, lock isolation, recast, no P2P/remote
  dependency, and the process-wide `ResetExecutor` lock plus `WipeAttemptRegistry` remain (D14).
- **Tests/docs:** `TriggerActionTest` proves a second valid trigger while the first is blocked on a
  latch is accepted, dispatched with prompt handoff, and after release completes sequentially after
  the first (2 dispatch, 2 lock, 2 reset, 2 recast; no rejection); `TriggerExecutionAnchorTest`
  static guard keeps `TriggerFlightGate`/`duplicateRejected` out. D15 recorded in `DECISIONS.md`
  (D14 updated only for the superseded dispatch-rejection part); AGENTS/ARCHITECTURE/README/
  TESTER_GUIDE/CHANGELOG/VERIFICATION/ROADMAP aligned.
- **Gates:** local `testDebugUnitTest` 470/470 (52 suites), `assembleDebug`, unsigned
  `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit `d9617ca`;
  [Android CI run 52557284568](https://github.com/lateo-im/WastedFork/actions/runs/52557284568) and
  [wrapper validation run 52557284375](https://github.com/lateo-im/WastedFork/actions/runs/52557284375)
  succeeded. Non-destructive only; sequential duplicate-trigger lifecycle checks remain tester
  gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2).

### F20-fix (2026-12-29)

- **R-1 (Recast debounce):** added pure `KeyedTextWriteDebouncer` with per-field pending writes,
  timed callbacks, ordered `flushAll`/`cancelAll`, and stale-callback identity check.
  `RecastFragment` now uses distinct keys for action/receiver/extraKey/extraValue, preserves flush
  in `onPause`/`onDestroyView`, and keeps each actual write a synchronous DPS write-through.
  `RecastTextWriteDebounceTest` covers two fields edited <250 ms persisted in order, same-field
  coalescing to latest, pause/destroy flush without duplicates, locked-mirror write-through, and
  static Recast wiring guards.
- **R-2 (trigger-service anchor race):** `TriggerServiceRunner` accepts a shared state lock and
  invokes `onIdle` under it; new pure `TriggerServiceLifecycle` serializes start-id registration,
  task submission, and idle `stopSelf` under that same lock, handles failed `runner.submit`
  (reports error, stops only when idle), and handles unknown start commands without stopping active
  tasks. `TriggerExecutionService` delegates to it and still calls `promoteToForeground()` before
  submission, with no P2P/remote imports and unchanged D15 accept/queue behavior.
  `TriggerExecutionAnchorTest` adds queued-second-task ordering, deterministic finish-first/
  start-second boundary (no premature stop; stop only with latest id after second task), submission
  failure idle/active cases, unknown-start handling, and updated static anchor guard.
  `TESTER_GUIDE.md` adds the boundary duplicate-trigger device check.
- **R-3 (P2P ACK timeout wording):** `P2PResetCommandHandler.resetAckMessage` now detects
  timed-out attempts/reason and uses "full factory reset was not confirmed" with timed-out
  possibly-destructive wording for `partial` (also timeout `best_effort`), never "not initiated"/
  "not executed"/"no destructive work". `P2PResetCommandHandlerTest` covers `Partial` with a
  full-reset `TIMED_OUT` report.
- **R-4 (reconciliation warning):** added pure `UnlockReconciliationWarning.message(result)` and
  wired `MainFragment` to it; only fail-closed Debug Mode reconciliation failure claims "Debug Mode
  stays ON", other failures use differentiated/neutral wording. `UnlockReconciliationTest` covers
  success, sync-only failure with Debug Mode OFF/ON, fail-closed case, and static MainFragment
  guard.
- **R-5 (docs wording):** fixed `ARCHITECTURE.md` to "ignored (disabled/bit off) or dispatch
  failed" and aligned the related service anchor/R-1/R-2/R-3/R-4 contract text; related docs
  reviewed for residual "ignored/rejected" wording.
- **Gates:** local `testDebugUnitTest` 499/499 (54 suites, 0 failures/errors/skips), `assembleDebug`,
  unsigned `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit
  `fd5e0f0`;
  [Android CI run 52570607008](https://github.com/lateo-im/WastedFork/actions/runs/52570607008) and
  [wrapper validation run 52570607005](https://github.com/lateo-im/WastedFork/actions/runs/52570607005)
  succeeded. Non-destructive only; F20 independent re-verification was pending at this commit and is
  closed by review-5 GO in F20 below; `v4.0.0` remains historical/OUTDATED and no version
  bump/tag/release was performed by F20-fix.

### F20-fix2 (2026-12-29)

- **N-1 (mixed timeout partial wording):** `WipeOrchestrator.debugBlockedMidSequence` now selects
  timeout-safe wording whenever any attempt is `TIMED_OUT`; a mixed full-reset `TIMED_OUT` +
  best-effort `COMPLETED` sequence reports the completed best-effort work, the timeout/possibly
  destructive work, and "full factory reset was not confirmed" instead of "not initiated".
  `P2PResetCommandHandler.resetAckMessage` filters partial reason text containing "not
  initiated"/"not executed"/"no destructive work" when the report/attempts are timeout or possibly
  destructive, and `RemoteCommandProcessor.partialWipeMessage` applies the same filter. Tests cover
  the real mixed orchestrator path, P2P `mapResult` + ACK mapping and the remote
  `COMMAND_FAILED` event, plus defensive misleading-reason filters.
- **N-2 (remote BestEffort timeout event):** `RemoteCommandProcessor.emitForceResetOutcome` for
  `ResetResult.BestEffort` now derives the event message via `bestEffortWipeMessage(result.message,
  report)`: timeout-aware wording ("timed out"/"full factory reset was not confirmed") without
  "not initiated"/"not executed"/"no destructive work", with a timeout-safe fallback for
  misleading messages. Terminal local state `failed` and outbox result code `best_effort` are
  unchanged and documented; tests cover the timeout terminal/event and fallback.
- **N-3 (release runbook alignment):** updated `docs/orchestrator/RELEASE.md` status table,
  OUTDATED banner and closure notes for review-3/R-1–R-5, F20-fix, review-4/N-1–N-3 and F20-fix2,
  keeping F20 pending and `v4.0.0` OUTDATED; no version bump, signing, tag, or release.
- **Docs/state:** `ARCHITECTURE.md` contracts and P2P/remote timeout wording updated; `AGENTS.md`,
  `README.md`, `CHANGELOG.md`, `ROADMAP.md`, `TESTER_GUIDE.md`, `VERIFICATION.md`,
  `docs/orchestrator/README.md`, and `DECISIONS.md` status records aligned (D10–D15 unchanged).
  New tests: `WipeOrchestratorTest` +1 mixed timeout/completion partial wording;
  `P2PResetCommandHandlerTest` +2 (real mixed `mapResult`/ACK, misleading partial reason filter);
  `RemoteCommandProcessorTest` +4 (BestEffort timeout terminal/event, misleading BestEffort report
  fallback, real mixed Partial remote event, misleading Partial reason filter).
- **Gates:** local `testDebugUnitTest` 506/506 (54 suites, 0 failures/errors/skips), `assembleDebug`,
  unsigned `assembleRelease`, web tests 94/94; generated assets inspected and restored. Commit
  `d02d7d4`;
  [Android CI run 52579110989](https://github.com/lateo-im/WastedFork/actions/runs/52579110989) and
  [wrapper validation run 52579111132](https://github.com/lateo-im/WastedFork/actions/runs/52579111132)
  succeeded. Non-destructive only; F20 independent re-verification was pending at this commit and is
  closed by review-5 GO in F20 below; `v4.0.0` remains historical/OUTDATED and no version
  bump/tag/release was performed by F20-fix2.

### F20 — review-5 verification gate and v4.0.1 readiness (2026-12-29)

- **Review-5 GO:** focused independent static re-verification (`evidence/review-5.md`, local
  gitignored) of review-2/review-3/review-4 → `72c4c87` returned **GO** to freeze `72c4c87` and
  prepare `v4.0.1`. N-1/N-2/N-3 verified/closed; R-1–R-5 and NEW-01–NEW-08/D15 closed; no
  Critical/High/Medium/Low finding remains; only Info-1/Info-2/Info-3 (non-blocking) were recorded
  and received in the v4.0.1 preparation. The F20 verification gate is closed; device/tester gates
  remain per `TESTER_GUIDE.md` (D9/D14/OPEN-2).
- **v4.0.1 preparation:** `versionCode 45→46` / `versionName 4.0.0→4.0.1` in `app/build.gradle`;
  `web/package.json` and `web/env-config.mjs` to `4.0.1`; CHANGELOG consolidated into
  `WastedFork v4.0.1`; README/RELEASE/AGENTS/VERIFICATION/TESTER_GUIDE/docs index/ROADMAP/REVIEWS/
  DECISIONS status updates; no changes to applicationId/package/minSdk/compileSdk/targetSdk,
  dependencies, or build stack; SQL/schema unchanged (3.0.0/schema 1); no SQL/dashboard update; no
  parallel wipe scheduling implemented (future enhancement only).
- **Info notes received:** Info-1 RELEASE test count updated (actual 507/54 after the Info-3 test);
  Info-2 `Utils.logResetResult` partial log prefix aligned to `Partial wipe outcome: <message>`;
  Info-3 `RemoteCommandProcessorTest` non-timeout `BestEffort` wording regression test added.
- **Gates:** local `testDebugUnitTest` 507/507 (54 suites, 0 failures/errors/skips), `assembleDebug`,
  unsigned `assembleRelease`, web tests 94/94; generated assets inspected and restored. Release
  preparation commit `b058487` passed
  [Android CI run 52585823880](https://github.com/lateo-im/WastedFork/actions/runs/52585823880) and
  [wrapper validation run 52585823832](https://github.com/lateo-im/WastedFork/actions/runs/52585823832).
- **v4.0.1 publication:** `assembleSignedRelease` built and verified `Wasted-v4.0.1.apk` (20,814,592
  bytes; SHA-256 `205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a`; signer
  certificate SHA-256 `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`; APK
  Signature Scheme v2; `aapt2` versionCode 46/versionName 4.0.1) and debug `Wasted-v4.0.1-debug.apk`
  (25,055,485 bytes; SHA-256 `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7`;
  Android debug certificate). Tag `v4.0.1` pushed at `57f8e11`; GitHub pre-release
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1> published with both APKs and `.sha256`
  files; downloaded assets matched their SHA-256 values; `v4.0.0` marked
  SUPERSEDED/OUTDATED. No stable promotion occurred (D9/D14/OPEN-2).

### F21 — Review-6 fixes (2026-12-31)

- **R6-H1 (AOSP hex managed profiles):** `EnvironmentBlockerParser.classifyManagedProfiles` parses
  `UserInfo{id:name:flags}` with the flags after the last colon as hexadecimal (optional `0x`
  prefix), handling colons in names; any malformed `UserInfo` line yields `UNKNOWN` unless a
  managed profile is positively found. Legacy `ShizukuManager.getManagedProfiles` aligned to the
  same format. `EnvironmentBlockerParserTest` raised from 9 to 15 tests with real AOSP hex fixtures
  (`13`, `30`, `1030`, `3a30`, `4c13`, `1f`), colon names, malformed/mixed lines.
- **R6-M1 (other-owner absence):** `AndroidEnvironmentProbePort` also invokes read-only
  `dpm list-owners` and merges its state with `classifyOtherOwner`; `EnvironmentBlockerParser`
  adds `classifyListedOwners` (`no owners`, owner lines with count mismatch/malformed -> `UNKNOWN`,
  non-own -> `PRESENT`) and recognizes complete AOSP `Current Device Policy Manager state:` dumps
  without owner sections as `ABSENT`; real AOSP owner block and legacy own/other component tests
  added. `EnvironmentProbeGuardTest` allowlists only the three read-only `dumpsys` diagnostics plus
  `dpm list-owners` and rejects provisioning `dpm` subcommands/raw diagnostics logging.
- **R6-M2 (P2P refresh):** `P2PNetworkFragment` uses lazy `AndroidEnvironmentProbe` +
  `EnvironmentGuideRefresh` and `environmentRefresh.launchInto`; checks `isAdded`/view/`_binding`
  before applying; `EnvironmentGuideRefreshTest` static guard now requires `EnvironmentGuideRefresh`/
  `launchInto` and `_binding` guard in P2P and rejects swallowed probe exceptions.
- **R6-L1 (legacy owner collection):** `classifyOwnersCollection` extracts package before `/` from
  `ComponentInfo`/`ComponentName` references via `COMPONENT_REFERENCE_REGEX`, with own-only and
  other legacy collection tests.
- **R6-L2 + Info-1/2/4 (docs/copy):** `TESTER_GUIDE.md` states E1/E2 checks require an unpublished
  debug build from the current commit (not `Wasted-v4.0.1-debug.apk`); `RELEASE.md` adds next
  feature release prerequisites and clarifies v4.0.1 vs post-v4.0.1 test counts; `REVIEWS.md`,
  `ROADMAP.md`, `ARCHITECTURE.md`, `DECISIONS.md`, `README.md`, `CHANGELOG.md`, `VERIFICATION.md`,
  `AGENTS.md`, and docs index aligned; P2P Shizuku-not-ready callout no longer says "steps below",
  "Setup card" -> "Setup guide", root-absent action label "Grant Root (if already rooted)".
- **Gates:** local `testDebugUnitTest` 584/584 (60 suites, 0 failures/errors/skips),
  `assembleDebug`, unsigned `assembleRelease`, web tests 94/94; generated assets inspected and
  restored. Commit `51d17cd`; [Android CI run 52917922902](https://github.com/lateo-im/WastedFork/actions/runs/52917922902)
  and [wrapper validation run 52917922909](https://github.com/lateo-im/WastedFork/actions/runs/52917922909)
  succeeded. Non-destructive only (no device/emulator/ADB/wipe); independent re-verification
  pending; no version bump, tag, or release (`v4.0.1` remains the published pre-release).

### F22 — Italian localization and review-7 (2026-12-31)

- **F22 implementation:** complete `values-it/strings.xml` (1024 keys, placeholder parity with
  `values/strings.xml`), remaining hardcoded user-visible strings extracted to resources, keyed
  `AppText`/`AppTextDefaults` seam installed via `Application.attachBaseContext`, localized
  wipe/P2P/remote outcome wording preserving timeout/partial honesty with English+Italian safety
  keywords, canonical protocol statuses/reasons unchanged, `LocalizationParityTest` (5 tests).
- **Review-7 GO:** independent review `evidence/review-7.md` (local gitignored) on `4144bb1`
  returned **GO** to prepare the next feature release (E1+E2+F21+F22): no Critical/High/Medium
  finding; 2 Low notes (`Low-1` REVIEWS alignment, `Low-2` IT safety wording) fixed in the v4.1.0
  preparation; Info-1/Info-2/Info-3 non-blocking/documented. Review-6 findings verified/closed.
- **Gates:** local `testDebugUnitTest` 589/589 (61 suites, 0 failures/errors/skips), `assembleDebug`,
  unsigned `assembleRelease`, web 94/94; generated assets inspected and restored. F22 commit
  `4144bb1`: Android CI run `52925093964` / wrapper `52925093981` succeeded; docs commit `e453484`:
  Android CI `52925168430` / wrapper `52925168451` succeeded. Non-destructive only; no version
  bump/tag/release at F22; `v4.0.1` unchanged. v4.1.0 release preparation commit `5713df8`
  (`release: prepare v4.1.0`) passed Android CI `52927902588` / wrapper `52927902499`; tag
  `v4.1.0` (object `e15f8695...` → `5713df8`) wrapper `52929013210` passed; GitHub pre-release id
  `505090452` published with four downloaded/re-hash verified assets; documentation evidence
  commit `1e96d12` passed Android CI `52930723626` / wrapper `52930723594` (details in
  `ROADMAP.md`/`RELEASE.md`/`VERIFICATION.md`).
