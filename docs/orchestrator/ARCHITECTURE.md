# Target Architecture — Emergency Wipe Orchestrator

This document is the implementation contract for Milestones A–D. It describes required behavior and
seams, not copied code. Exact class names may be refined during implementation only if the
semantics and test obligations remain unchanged.

Read [`AGENTS.md`](../../AGENTS.md) for non-negotiable requirements and [`ROADMAP.md`](../../ROADMAP.md)
for milestone order and acceptance criteria.

## Threat model and post-review policy (2026-12-29)

Owner decisions D10–D15 in [`DECISIONS.md`](DECISIONS.md) define the current policy:

- **Best-effort erasure priority (D10):** the primary adversary is someone who wants to read or
  retain user data, not someone who tries to sabotage trigger configuration or extract the local
  trigger secret. Trigger configuration and secret in the device-protected preference mirror are
  not treated as confidential against device/forensic compromise (LOW-01 accepted risk).
- **Pre-unlock configuration freshness (D10/D11):** the device-protected plaintext mirror is the
  pre-unlock configuration store; it is updated synchronously (commit write-through) by
  `Preferences` on every relevant write from every writer (`enabled`, `triggers`, `wipe_data`,
  `debug_mode`, recast settings, secret, and other settings), together with the credential store
  when unlocked. The old UI `copyTo`/per-instance listener mirroring is removed. Direct-boot
  trigger reads (`Preferences.new` before unlock) and the direct-boot remote gate (`RemoteBootPolicy`)
  read the same fresh plaintext DPS store; `RemoteBootPolicy` has no Tink/Keystore dependency and
  its lock/timer/trigger snapshot writes are synchronous. No mandatory protected/encrypted
  pre-unlock storage dependency may block trigger delivery or the wipe path; a protected
  authoritative store is a future hardening candidate only after tester validation. Non-Debug
  writes verify commit results and read-back on both stores; a mirror write failure is logged and
  surfaced through the `Preferences` failure hook instead of silently leaving stale direct-boot
  values. High-frequency text edits (Recast fields) are coalesced per field with a short debounce
  (per-field pending writes, so editing one field cannot cancel another field's write) and flushed
  on pause/destroy while each actual write remains a synchronous write-through (R-1).
- **Debug Mode (D11):** upstream Wasted feature retained as the single global suppression gate.
  ON or corrupt/unreadable state means zero destructive calls, re-read at boundaries; unset defaults
  to debug builds ON and release builds OFF; explicit stored value wins; Remote Management enable
  still forces ON. Documentation must distinguish the debug build from the runtime Debug Mode
  switch. A version marker (`debug_mode_state_version`, backed also by a separate DPS plaintext
  marker file) distinguishes a fresh install from initialized-but-missing/lost/corrupt state:
  wrong types, decode/read failures, and initialized-empty stores fail closed ON in every build
  type. Debug Mode writes use commit + read-back verification and propagate failure; remote
  `debug_mode_on`/`debug_mode_off` commands are marked `applied` only after confirmed persistence,
  otherwise they report `debug_mode_write_failed` with failed state/event and no applied claim.
  On unlock, `UnlockReconciliation` is the single startup sequence shared by `Application`,
  `RestartReceiver`, and `ForegroundService`: a valid explicit DPS mirror Debug Mode value is
  authoritative over a valid explicit credential value (so direct-boot `debug_mode_on` and
  `debug_mode_off` survive unlock), while corrupt, wrong-type, initialized-empty, or unreadable
  state in either store fails closed ON and is never overwritten with `false` from the other
  store. Failed reconciliation outcomes are returned/logged by callers and exposed for a
  differentiated UI warning (it never claims Debug Mode stays ON unless fail-closed ON is the
  effective state; other partial failures use a neutral prompt, R-4).
  When the credential store throws on unlocked non-Debug reads, getters fall back to the fresh DPS
  mirror; Debug Mode stays fail-closed ON, trigger parameter read failures become controlled
  fail-closed parameters routed through the Debug Mode gate, and `Application.initializeAfterUnlock`
  catches initialization errors without an unhandled exception.
- **Device Owner setup exception (D12):** `DeviceOwnerProvisioner` never deletes accounts, managed
  profiles, or packages. Legacy P2P-screen setup helpers (`Remove Profile`, `Disable Account
  Packages`) remain optional, explicitly confirmed setup-only actions documented with equivalent
  manual Android Settings instructions; never called by triggers, P2P reset, remote commands, or
  the provisioner.
- **Direct-boot remote journal (D13):** the normal credential-protected journal is exactly-once;
  the direct-boot journal is process-local/in-memory and `force_reset` may re-execute until the
  server marks it terminal/expired (accepted at-least-once limitation, not a bootloop).
- **Runtime robustness (D14/F7, F18; duplicate local triggers D15/F18-corr):** local trigger wipe
  execution runs off the caller/main thread and is anchored to the dedicated foreground
  `TriggerExecutionService` (promoted with `startForeground` before taking the prepared task; no
  P2P/remote dependencies). Broadcast/USB receivers and `LockJobService` complete
  `goAsync()`/`jobFinished` after the handoff, not after the multi-minute backend budget; Activity
  triggers start the anchor and finish. If the platform refuses a foreground launch (e.g. Android
  12+ background start restriction), the task falls back to the background executor so the trigger
  is not lost. Recognized duplicate local triggers are never rejected or coalesced at dispatch
  (D15): a second local trigger while one is active is accepted and queued on the foreground or
  fallback single-thread anchor, then runs its own complete lock/reset/recast sequence after the
  first (two sequential attempts; a double wipe is acceptable and preferable to a missed wipe).
  Service start-id registration, task submission, and idle `stopSelf` are serialized under one
  lock shared with the service runner, so the service cannot stop/remove foreground with the newest
  start id while a queued second trigger is starting or active; a failed task submission is
  reported and stops the service only when no task remains active (R-2).
  `WipeOrchestrator` enforces a per-backend timeout/watchdog and an overall best-effort budget,
  continues after a hung backend, reports timed-out attempts honestly as `TIMED_OUT` (never
  accepted/confirmed), and keeps the process-wide in-flight registry so a still-running timed-out
  worker is not duplicated by an overlapping attempt of the same backend (D14). Timed-out attempts
  are treated as possibly destructive (F19): a mid-sequence Debug Mode transition after a timeout
  returns an honest `Partial` with report/blocked IDs instead of claiming "not executed", and P2P
  ACK/remote outcomes propagate the attempt details.

## 1. Component map

```text
Local triggers (Utils.fire): Application, Broadcast, Notification, PanicKit, Shortcut, Tile, USB, Lock timer
        │
        ├── P2P RESET_COMMAND ── after existing paired-peer + transport authentication gate
        │
        └── Remote force_reset ── after command exists in the local encrypted journal

                              ▼
        ResetExecutor (single production entry point)
          - process-wide single-flight lock
          - fail-closed Debug Mode gate
          - builds backends BEFORE execution
                              ▼
        WipeOrchestrator (pure sequencing logic)
                              ▼
        WipeBackend.attempt() in order:
          full reset:  DeviceOwnerWipeBackend → LegacyAdminWipeBackend → DhizukuWipeBackend
          best-effort: RootWipeBackend → ShizukuWipeBackend → ManualWipeBackend (own data last)

Separate explicit setup flows (never invoked by a trigger):
        DeviceOwnerProvisioner (B)      Privilege setup UI: root / Dhizuku permission (C)
        Optional legacy P2P-screen Device Owner setup helpers (explicit confirmation only, D12)
```

P2P, pairing, channel authentication, remote enrollment/network/server, UI dialogs, and remote
notifications must never be constructed or consulted on the path from a local trigger to
`ResetExecutor`.

## 2. Core wipe contracts (Milestone A)

### 2.1 Domain types

Recommended shape in `admin/wipe/WipeBackend.kt` (package `me.lucky.wasted.admin.wipe`):

```kotlin
enum class WipeCapability { FULL_RESET, BEST_EFFORT }

enum class WipeAvailability { READY, UNAVAILABLE }

enum class WipeOutcome {
    ACCEPTED,        // FULL_RESET only: platform accepted the reset request (call returned normally)
    COMPLETED,       // BEST_EFFORT only: attempted; message may report partial per-item failures
    NOT_APPLICABLE,  // precondition/privilege absent; nothing destructive was attempted
    FAILED,          // applicable/attempted, but platform rejected or no operation succeeded
}

data class WipeAttemptResult(
    val backendId: String,
    val capability: WipeCapability,
    val outcome: WipeOutcome,
    val message: String? = null,
)

data class WipeReport(val attempts: List<WipeAttemptResult>)

interface WipeBackend {
    val id: String
    val capability: WipeCapability

    /** Read-only status for support/tier UI. Must never prompt or perform destructive work. */
    fun readiness(): WipeAvailability

    /** Self-checks and attempts the wipe. Never rely on readiness() having been called. */
    fun attempt(): WipeAttemptResult
}
```

Rules:

- `attempt()` must be self-contained: it re-checks its own preconditions and returns
  `NOT_APPLICABLE` if they are absent. `readiness()` exists only for UI/support queries and must
  **never** be used by the orchestrator to veto an attempt.
- `ACCEPTED` is valid only for `FULL_RESET` backends and means the platform call returned without
  throwing (the reset request was accepted). A full-reset backend that throws/rejects returns
  `FAILED`; missing privilege/API returns `NOT_APPLICABLE`.
- Best-effort attempts continue internally after individual command/file errors where practical and
  report `COMPLETED` if the attempt ran (message records partial errors) or `FAILED` if nothing
  could be done. They never claim factory reset.
- Backends must not let an exception escape; the orchestrator catches any `Throwable` anyway and
  records a synthetic `FAILED` result for that backend.

`ResetResult` in `ResetExecutor.kt` is extended while preserving existing fail-closed behavior:

```kotlin
sealed class ResetResult {
    data class Initiated(val message: String, val report: WipeReport) : ResetResult()
    data class BestEffort(val message: String, val report: WipeReport) : ResetResult()
    data class Partial(val message: String, val report: WipeReport) : ResetResult()
    data class DebugBlocked(val message: String, val report: WipeReport = WipeReport(emptyList())) : ResetResult()
    data class Failed(val message: String, val report: WipeReport = WipeReport(emptyList())) : ResetResult()
    data class NotSupported(val message: String) : ResetResult()
}
```

- `Initiated` is returned **only** when a `FULL_RESET` backend returned `ACCEPTED`.
- `BestEffort` is returned when no full reset was accepted and all best-effort backends ran, with
  at least one returning `COMPLETED`.
- `Partial` is returned when at least one backend already returned `COMPLETED` (best-effort work)
  or `TIMED_OUT` (possibly destructive work), and Debug Mode then turned ON mid-sequence and
  blocked the remaining backends. It preserves the earlier attempts and per-backend report, lists
  `blockedBackendIds` (remaining full-reset + best-effort backends if the boundary is in the
  full-reset phase, remaining best-effort backends otherwise), names the blocked remainder in
  `message`, and must never be mapped to "not executed"/`debug_blocked` in P2P ACK, remote state,
  or notifications. When any attempt is `TIMED_OUT` (including a mixed full-reset timeout +
  best-effort completion sequence), the wording reports the completed best-effort work if any,
  states that timed-out attempts may have performed destructive work, and says the factory reset
  was not confirmed; it never claims "not initiated"/"not executed"/"no destructive work". Only
  non-timeout completed-best-effort partials may say the full factory reset was not initiated.
- `DebugBlocked` is returned when Debug Mode is ON/unreadable at entry or before any backend (or
  after only `FAILED`/`NOT_APPLICABLE` attempts, i.e. no completed or timed-out possibly destructive
  attempt); it contains zero destructive calls for the blocked boundary (and any earlier attempts in
  `report`).
- `Failed` covers no full reset accepted and no best-effort completed, and concurrent duplicate
  `ResetExecutor.execute()` rejection ("A device reset is already in progress"); duplicate local
  triggers are queued/run sequentially instead of being rejected (D15).
- `NotSupported` is retained for the degenerate case of no registered/applicable backend; it must
  never be produced merely because Device Admin is inactive. `ManualWipeBackend` is normally always
  available (tier 4 at minimum).
- `ResetPort` / `DeviceAdminResetPort` are replaced by backend construction through
  `ResetExecutor.create(ctx)`; tests construct `ResetExecutor` directly with fake backends.

### 2.2 Orchestrator algorithm

`WipeOrchestrator(backends: List<WipeBackend>, isDebugModeOn: () -> Boolean)` is pure Kotlin,
synchronous, and contains no Android dependencies. `ResetExecutor` adds the single-flight lock and
maps the orchestrator report to `ResetResult`.

```text
execute():
  if (!singleFlightLock.tryLock()) return Failed("A device reset is already in progress")
  try:
    if (readDebugModeFailClosed()) return DebugBlocked(empty report)
    attempts = []
    for backend in backends.filter { capability == FULL_RESET }:
      if (readDebugModeFailClosed()):
        if any attempt in attempts is COMPLETED or TIMED_OUT:
          return Partial(attempts, remaining full-reset + all best-effort)  // F19
        else return DebugBlocked(attempts)
      result = try backend.attempt() catch Throwable -> FAILED result
      attempts += result
      if result.outcome == ACCEPTED: return Initiated(attempts)
    for backend in backends.filter { capability == BEST_EFFORT }:
      if (readDebugModeFailClosed()):
        if any attempt in attempts is COMPLETED or TIMED_OUT:
          return Partial(attempts, blocked remainder)   // F9/F19 partial outcome honesty
        else return DebugBlocked(attempts)
      result = try backend.attempt() catch Throwable -> FAILED result
      attempts += result
    if any best-effort result == COMPLETED: return BestEffort(attempts)
    else if all best-effort results == NOT_APPLICABLE (no backend attempted):
      return NotSupported(attempts)   // or Failed when at least one was attempted
    else return Failed(attempts)
  finally:
    singleFlightLock.unlock()
```

Additional requirements:

- Backends are constructed before execution begins, so deleting app data in the final backend
  cannot prevent construction or invocation of later work.
- `readDebugModeFailClosed()` returns `true` when the provider returns `true` or throws. Re-reading
  before **every** backend attempt is at least as strict as the baseline's two reads. If Debug Mode
  becomes ON mid-sequence, remaining backends are blocked and the report lists earlier attempts.
- Full-reset backends are tried until one is `ACCEPTED`; `NOT_APPLICABLE`/`FAILED`/exception moves
  to the next full-reset backend and then to best-effort backends.
- Every best-effort backend is attempted even if an earlier one succeeded, failed, or threw;
  `ManualWipeBackend` is always last. A full reset accepted earlier ends the sequence.
- The single-flight lock remains process-wide (as in baseline `ResetExecutor.companion.executionLock`)
  for genuinely simultaneous orchestration; duplicate local triggers are accepted and queued
  sequentially (D15), not rejected at dispatch. The orchestrator itself may stay lock-free so
  concurrency is tested through the facade.
- Post-review runtime hardening (D14/F7, F18): local triggers dispatch the wipe off the main
  thread through `TriggerAction.executeAsync` and its `TriggerDispatcher`. Production uses the
  dedicated foreground `TriggerExecutionService` anchor: `TriggerTaskRegistry` holds the prepared
  task once, `AnchoredTriggerDispatcher` starts the service, and `onStartCommand` calls
  `startForeground` before `TriggerServiceRunner` consumes the task on a service worker. Handoff
  completion (`onHandoff`) is separate from action completion (`onComplete`), so receivers,
  USB, and the lock JobService release `goAsync()`/`jobFinished` promptly after handoff while the
  foreground service keeps the process important for the whole budget. Activities start the anchor
  and then finish. If the platform refuses the foreground start, the task is removed from the
  registry and handed once to `BackgroundTriggerDispatcher` as a best-effort fallback.
  Start-id registration, task submission, and idle `stopSelf` are serialized with one lock shared
  with the runner, so the foreground anchor remains active for a second queued trigger (R-2).
  Recognized duplicate local triggers are accepted and queued, never rejected/coalesced at dispatch
  (D15/F18-corr): a second local trigger is handed off promptly and its task runs its own complete
  lock/reset/recast sequence on the single-thread anchor after the first finishes. Gates, lock
  isolation, recast, prompt handoff, and the process-wide `ResetExecutor` lock remain unchanged.
  `WipeOrchestrator` runs each attempt on a
  bounded watchdog worker (`WipeTimeoutPolicy` defaults: 20s per full-reset attempt, 60s per
  best-effort attempt, 150s overall best-effort budget). A hung backend is reported
  `WipeOutcome.TIMED_OUT` and later applicable backends still run; a full-reset call that completes
  later may still reset the device but is never reported accepted/confirmed after its timeout.
  Timed-out workers stay in `WipeAttemptRegistry` until they finish so a later trigger skips a
  duplicate overlapping attempt of the same backend while continuing other backends.
  Mid-sequence Debug Mode blocking after a completed best-effort attempt or a timed-out
  (possibly destructive) attempt returns `ResetResult.Partial` with the report and blocked
  remainder (F9/F19); timeout partial wording (including mixed full-reset timeout + best-effort
  completion) never claims "not initiated"/"not executed"/"no destructive work" and says the
  factory reset was not confirmed (F20-fix2). Best-effort outcomes that include a timed-out full
  reset report the factory reset as unconfirmed, and failure messages prefer timeout details. The
  Debug Mode gate still guarantees zero destructive calls for every blocked boundary.

### 2.3 Backend catalog and order

Composition order after Milestone C:
`DeviceOwnerWipeBackend`, `LegacyAdminWipeBackend`, `DhizukuWipeBackend` (full reset), then
`RootWipeBackend`, `ShizukuWipeBackend`, `ManualWipeBackend` (best-effort). Milestone A provides
the native/Shizuku/manual subset; C inserts root and Dhizuku.

| Backend | Capability | Self-check at attempt | Behavior |
| --- | --- | --- | --- |
| `DeviceOwnerWipeBackend` (A) | Full reset | `dpm.isDeviceOwnerApp(pkg)` OR (API 30+ `isProfileOwnerApp` and `isOrganizationOwnedDeviceWithManagedProfile` with full-wipe API); does **not** require `isActive()` | Device Owner: API 34+ `wipeDevice(buildWipeDeviceFlags())`; API 29–33 `wipeData(buildLegacyWipeFlags() or WIPE_RESET_PROTECTION_DATA)`; API 24–28 `wipeData(0)`. Org-owned profile owner: API 34+ `wipeDevice(buildWipeDeviceFlags())`, otherwise NOT_APPLICABLE. |
| `LegacyAdminWipeBackend` (A) | Full reset | API < 34 and `dpm.isAdminActive(adminComponent)`; otherwise NOT_APPLICABLE | `dpm.wipeData(buildLegacyWipeFlags())`. Kept for Android 7–13 devices; never replaced with file deletion. |
| `DhizukuWipeBackend` (C) | Full reset | Dhizuku owner available: `Dhizuku.init(ctx)` succeeds and `isPermissionGranted()` is true without prompting; otherwise NOT_APPLICABLE | Calls DPM through the Dhizuku binder wrapper using the Dhizuku owner component: API 34+ `wipeDevice(flags)`; below 34 `wipeData(flags[, reason])` with version guards. No Dhizuku server mode, no permission request during wipe. |
| `RootWipeBackend` (C, F13 readiness) | Best-effort | Root already granted (non-prompting check, e.g. libsu `isAppGrantedRoot() == true`) and root service UID 0; otherwise NOT_APPLICABLE; never triggers a root prompt during wipe. Readiness is non-prompting and returns `UNAVAILABLE` when a bind fails/times out or the service disconnects/dies (or UID/IPC fails); `close()`/`retry()` reset the error state for a fresh attempt. | Runs the root-scoped data/cache/external-storage/TRIM operation set via `RootShellService` with per-operation results and timeouts. No partition, recovery, bootloader, FRP, or undocumented commands. |
| `ShizukuWipeBackend` (A basic, C upgraded) | Best-effort | Shizuku binder connected, permission granted, shell available; otherwise NOT_APPLICABLE (no silent return) | ADB UID 2000 shell: awaited `sm fstrim`, `pm clear` per package (and users in C), per-command results, continues after individual failures. A must already surface `COMPLETED`/`FAILED`; C replaces text parsing with structured exit codes/timeouts. |
| `ManualWipeBackend` (A, F12 correctness) | Best-effort | Always READY (own data cleanup needs no privilege); external storage deletion only if `MANAGE_EXTERNAL_STORAGE`/legacy storage permission is granted | Deletes **contents** of external public directories first, then contents of own `dataDir`/`cacheDir` **last** while preserving their root directories (and preserving the `cache` root inside `dataDir` for its own step). Includes loose files in the external root and recursively removes other top-level entries (including `Android/` and OEM directories). Reports per-item `CLEARED`/`EMPTY`/`MISSING`/`SKIPPED`/`FAILED` outcomes truthfully. External strategy: API 24–28 legacy `WRITE_EXTERNAL_STORAGE`; API 29 scoped storage via `requestLegacyExternalStorage="true"` + runtime `WRITE_EXTERNAL_STORAGE` (maxSdk 29); API 30+ `MANAGE_EXTERNAL_STORAGE` (All Files Access). Filesystem access is behind the injectable `ManualWipeFileSystem`/`ManualWipePort` seam for JVM temp-dir/failure tests; device checks remain in the approved tester matrix. Always last backend in the list. |

Flags: keep `WIPE_SILENTLY` on API 29+ (`Q`) for legacy/device-owner flags; `WIPE_EUICC` only on
API 34+ when `prefs.isWipeEmbeddedSim` is true (`buildWipeDeviceFlags()`). Preserve existing flag
builders in `DeviceAdminManager` (or a shared flags helper) so behavior is not lost.

### 2.4 Support, tier, and status UI

- `DeviceAdminManager` keeps admin management (`isActive`, `isDeviceOwner`, `isProfileOwner`,
  `canUseFullDeviceWipeApi`, `isOrgOwnedProfileOwner`, `getManagementSummary`, `remove`),
  `lockNow()`, flags builders, and storage permission checks. Remove its sequential wipe chain
  (`wipeData`, `hardReset`, `deepManualWipe`, `deleteUserFiles`) once backends own those behaviors.
- `getResetSupport()` (facade/orchestrator registry) must not require Device Admin active. It uses
  read-only backend readiness: supported if any backend is READY (normally always true because of
  manual cleanup); messages prioritize a ready full-reset path, then strong best-effort, partial,
  or minimal cleanup.
- `getProtectionTier()` semantics preserved and extended:
  1 = a full-reset backend is ready (Device Owner/org-owned, legacy admin on API < 34, Dhizuku);
  2 = root or Shizuku best-effort ready; 3 = external-storage file deletion ready; 4 = own data only.
- Status/UI consumers must stop gating on `admin.isActive()` alone: `fragment/MainFragment.kt`
  (`showProtection`, protection text), `p2p/P2PNetworkFragment.kt`, `p2p/protocol/SettingsSyncManager.kt`,
  `remote/data/LocalRemoteStatusProvider.kt`, `remote/data/DirectBootRemoteStatusProvider.kt`, and
  `trigger/tile/TileService.kt` (tile availability in Milestone D). Preserve user-facing setup
  actions for Device Admin / Device Owner / Shizuku.
- **Single async status snapshot (F15/LOW-04):** `WipeStatusProvider` captures one support+tier
  snapshot with a single `WipeBackends` construction/readiness pass; `DeviceAdminManager` exposes
  it through `getWipeStatusSnapshot()` and `getResetSupport()`/`getProtectionTier()` delegate to
  it. Home (`MainFragment`) and the Quick Settings tile (`TileService`) load the same snapshot off
  the main thread via `WipeStatusRefresh` (IO dispatcher, lifecycle/service-scope cancellation)
  and apply the shared `WipeStatusPresentation` rules; pending refreshes are cancelled in
  `onDestroyView`/`onDestroy`. The tile lifecycle is additionally gated by
  `TileStatusRefreshCoordinator` (F19), which cancels the in-flight refresh on
  `onStopListening`/`onDestroy`, suppresses stale results, and exposes `canApply()`; tile updates
  null-check `qsTile`. A UI/tile refresh must not perform duplicate support/tier readiness queries
  or call readiness on the main thread.

### 2.5 Test seams

- Orchestrator tests use fake `WipeBackend`s (configurable readiness/outcome/exception, call logs)
  and a mutable debug provider; no Android framework needed.
- Android backends expose small injectable ports/lambdas (e.g. `DeviceOwnerStatus`, `WipeApi`,
  `ShizukuPort`, `RootPort`, `DhizukuPort`) so JVM tests assert API selection, flags, preconditions,
  and failure continuation without touching a device or DPM.
- `ResetExecutorTest` keeps the baseline guarantees (Debug Mode ON/throw, zero destructive calls,
  failure reporting, concurrent duplicate rejection) and adapts to the new constructor/report;
  `WipeOrchestratorTest` covers ordering/continuation.

## 3. Device Owner provisioning (Milestone B)

Files: `admin/DeviceOwnerProvisioner.kt`, `admin/DeviceOwnerBinderBridge.kt`; structured shell result
in `IRemoteShell.aidl` / `ShizukuShell.kt`; `ShizukuManager` drops its text-parsing
`setDeviceOwner()`; `MainFragment` and `P2PNetworkFragment` call the provisioner and show typed
results. Provisioning is explicit UI only, never invoked by a trigger, and never performs a wipe.

### 3.1 Provisioning contract

```kotlin
sealed class ProvisioningResult {
    data object AlreadyDeviceOwner : ProvisioningResult()
    data class Provisioned(val method: Method, val message: String) : ProvisioningResult()
    data class Failed(val reason: FailureReason, val message: String) : ProvisioningResult()
}
```

Flow:

1. **Recover pending snapshot (F10):** at the start of every provisioning flow, before the
   idempotent ownership check, read the durable pending snapshot marker
   (`PendingSetupSnapshotStore`, production `SharedPrefsPendingSetupSnapshotStore` using synchronous
   `commit()`). If one exists, restore the snapshotted value, verify it by a read-back matching the
   saved value, and clear the marker only after verified restore. Restore failure/mismatch surfaces
   a failure and keeps the marker for retry; snapshot `"null"` restores via `settings delete`.
2. **Idempotence:** if `dpm.isDeviceOwnerApp(packageName)` is already true, return
   `AlreadyDeviceOwner` without further side effects.
3. **Preconditions:** Shizuku running, permission granted, structured shell connected. If not,
   return `Failed` before mutating anything.
4. **Snapshot setup state:** read `settings --user <current-user> get secure user_setup_complete`
   via structured shell and keep the raw value for exact restoration. If the read fails, stop
   before changing it.
5. **Persist pending snapshot marker (F10):** save the raw snapshot value durably **before**
   writing setup state. If persisting the marker fails, stop with zero setup mutations.
6. **Temporarily set `secure user_setup_complete` to `0`** via the shell. On any failure from here
   on, restore the snapshot.
7. **Privileged binder attempt:** through `DeviceOwnerBinderBridge` (isolated reflection/private API
   access, version-guarded; applies the package-scoped `HiddenApiExemptions` prefix covering
   `DevicePolicyManager`, `IDevicePolicyManager`, and nested `$Stub`/`$Stub$Proxy` before
   reflection, returning explicit `Unsupported`/`Failed` when exemptions fail), call the compat
   signatures for `setActiveAdmin` and `setDeviceOwner` through a Shizuku-wrapped DPM binder.
   Verify ownership with DPM, never stdout.
8. **CLI fallback:** if binder attempt is unsupported/fails or DPM still reports not owner, run
   `dpm set-device-owner <package>/.admin.DeviceAdminReceiver` via structured shell and verify again
   with `dpm.isDeviceOwnerApp`. Exit code/output are only diagnostics; DPM is authoritative.
9. **Always restore** the snapshotted `user_setup_complete` value in `finally`, including
   exceptions, verify it by read-back, clear the pending marker only after verified restore, and
   best-effort call `forceUpdateUserSetupComplete` through the privileged DPM bridge
   (version-guarded) so the platform observes the restored value. A restore/verification failure
   must be logged and surfaced (result message/warning), keep the marker, and not be swallowed.
10. **No destructive cleanup in the provisioner:** never remove accounts, managed profiles, or
    packages automatically. Account/profile errors map to actionable user-readable messages; the
    user resolves them. The legacy P2P-screen setup UI may expose optional, explicitly confirmed
    Shizuku-assisted `Remove Profile` / `Disable Account Packages` helpers (documented in D12);
    they are setup-only, never called by this provisioner, triggers, P2P reset, or remote commands,
    and documentation must give equivalent manual Android Settings instructions and warnings.
11. Binder reflection/private API differences across Android versions are confined to
    `DeviceOwnerBinderBridge`; unsupported versions return a typed fallback signal to run the CLI
    path instead of crashing.

Structured shell result (used by B and C): exit code, stdout, stderr, timeout flag, and a clear
distinction between process-level failure and command-level failure. No control flow based on
`"ERROR:"`/`"EXCEPTION:"` text prefixes.

`DeviceOwnerProvisionerTest` uses fake `PrivilegedShell`, fake `DeviceOwnerBinder`, fake
`DeviceOwnerStatus`, a fake setup-state store/recorder, and a fake durable pending-snapshot store:
already owner (no writes); binder success (no CLI fallback); binder failure/exception → CLI fallback;
CLI failure; owner status not confirmed after apparent success; snapshot restored on
success/failure/exception; snapshot read failure makes zero mutations; marker persisted before
setup-state write and cleared only after verified restore; simulated process death recovered by a
new provisioner instance; restore failure/mismatch surfaced with marker retained; snapshot-null
handling; no account/profile deletion calls exist. `SetupHelperPolicyGuardTest` statically guards
that the provisioner and trigger/P2P-reset/remote/wipe paths never call
`removeManagedProfile`/`disablePackage` or equivalent shell commands.

## 4. Privilege execution (Milestone C)

- `admin/privilege/PrivilegedShell.kt`: common structured shell contract/result; command execution
  uses argument arrays/quoting-safe APIs, exit codes, stdout/stderr, timeout, no fire-and-forget
  background `&` for TRIM.
- `ShizukuShell` (existing AIDL user service, process `:shizuku`, ADB UID 2000) implements the
  structured result with `waitFor` + timeout and process cleanup. `ShizukuManager` keeps lifecycle,
  permission request, and account/profile inspection helpers; its `runWipeCommands()` is removed
  from the wipe path in favor of `ShizukuWipeBackend`. Account/profile setup diagnostics are logged
  only as counts and redacted/reduced package identifiers (`AccountDiagnosticsFormatter`, F14);
  raw `dumpsys account list`/`dumpsys user` output, account names/emails, and profile names are
  never written to logcat. Legacy setup helper return values/commands are unchanged (D12). A static
  grep test guards against reintroducing raw account diagnostic logging.
- Shizuku readiness (F16): `ShizukuManager.readiness()` delegates to the Android-free
  `ShizukuReadiness.resolve(isRunning, hasPermission, isConnected)` resolver (not running →
  permission missing → shell not connected → ready; any exception → `UNAVAILABLE`). Readiness only
  inspects those checks and never requests permission, binds the user service, or executes a
  command; `ShizukuReadinessTest` covers all states/exceptions and a source guard keeps
  `readiness()` non-prompting, while `ShizukuWipeBackendTest` covers every `ShellReadiness` state
  with zero commands. Physical Shizuku service/binder behavior remains device-validation scope.
- `admin/privilege/RootShellService.kt`: libsu `RootService` running in root context; rejects/returns
  failure unless `Process.myUid() == 0`; command set matches the bounded best-effort wipe operations
  (app data/cache, external storage, awaited TRIM) with per-operation results and timeouts. Root is
  requested only from explicit setup UI, never from `attempt()`; readiness uses a non-prompting
  grant check. `RootShellClient` takes an injectable `RootShellBinder`/`RootShellSession` seam
  (production libsu binder preserved) so JVM tests exercise bind failure, timeout, disconnect,
  binding death, retry, and close; connection errors make readiness `UNAVAILABLE` until
  `close()`/`retry()` resets the error state (F13). No partition/recovery/bootloader/FRP/undocumented
  commands.
- `DhizukuWipeBackend`: client-only Dhizuku integration; readiness checks `Dhizuku.init(ctx)` +
  `isPermissionGranted()` without prompting; DPM proxy via Dhizuku binder wrapper + owner component
  using the same package-scoped `HiddenApiExemptions` and nested `$Stub` reflection helper as the
  Device Owner bridge (exemption failure surfaces explicit `FAILED` detail); API 34+
  `wipeDevice(flags)`, below 34 `wipeData(flags[, reason])` with version guards; missing
  permission/init failure returns `NOT_APPLICABLE`; binder/call exceptions return `FAILED`.
- Setup UI: explicit actions to check/request root and Dhizuku permission and display readiness,
  alongside existing Shizuku/Device Owner setup. These are never required for local triggers to run.
- Dependency allowance (C only): add isolated Dhizuku client API and libsu `core`/`service` (OwnDroid
  reference versions `io.github.iamr0s:Dhizuku-API:2.6.0`, `com.github.topjohnwu.libsu:core:6.0.0`,
  `com.github.topjohnwu.libsu:service:6.0.0`; verify `minSdk 24`/`compileSdk 36` compatibility before
  pinning). Do not add `Dhizuku-SERVER_API` (no server mode), do not upgrade existing dependencies.
- Manifest: register `RootShellService` (not exported, dedicated process) while keeping
  `ShizukuShell` and `DeviceAdminReceiver`; no new component may be exported to other apps.

## 5. Trigger, P2P, and remote integration (Milestone D)

### 5.1 Local triggers

All local triggers converge on `Utils.fire(trigger, safe)`:

- Application (`ApplicationActivity`), Broadcast (`BroadcastReceiver`), Notification
  (`NotificationListenerService`), PanicKit (`PanicResponderActivity`), Shortcut (`ShortcutActivity`),
  Tile (`TileService`), USB (`UsbReceiver`), Lock timer (`TimerCoordinator`/`LockJobService`).
- Preserve existing configuration gates: `prefs.isEnabled`, matching trigger bit in `prefs.triggers`,
  `prefs.isWipeData`, and `safe` (non-wipe Tile passes `safe=false`; PanicKit can supply it).
- Put `admin.lockNow()` in its own `try/catch`; a lock failure (e.g., `SecurityException`) must never
  skip the wipe or recast. Wipe calls `ResetExecutor.create(ctx).execute()` directly.
- Make the decision/execution order unit-testable via a small extracted seam (e.g.
  `trigger/shared/TriggerAction.kt`) with injected `lock`, `reset`, and `recast` callbacks, or an
  equivalent pure helper; `Utils.fire` delegates to it. No P2P/remote/UI object is constructed.
- Dispatch the trigger action off the caller/main thread and anchor it to a process-important
  component (F7/F18): `Utils.fire` uses `TriggerAction.executeAsync` with the dedicated
  foreground `TriggerExecutionService` dispatcher (`TriggerExecutionService.dispatcher`). The
  service is `directBootAware`, not exported, uses the `specialUse` foreground type on API 34+,
  calls `startForeground` at the start of `onStartCommand` before consuming the single registered
  task (`TriggerTaskRegistry`/`TriggerServiceRunner`), and contains no P2P/remote/UI dependency.
  Broadcast/USB receivers complete `goAsync()` and `LockJobService` completes `jobFinished` via the
  `onHandoff` callback as soon as the service start/handoff is requested (or the trigger is ignored
  (disabled/bit off) or dispatch failed), not after the multi-minute budget; Activity triggers start
  the anchor and then `finishAndRemoveTask()`. If the platform refuses the foreground start,
  `AnchoredTriggerDispatcher` removes the registry entry and hands the task once to
  `BackgroundTriggerDispatcher` as a best-effort fallback. Recognized duplicate local triggers are
  accepted and queued sequentially (D15/F18-corr): a second local trigger while one is active
  completes its handoff promptly and is queued on the single-thread anchor to run its own complete
  lock/reset/recast sequence after the first; it is never rejected or coalesced. Service start-id
  registration, task submission, and idle `stopSelf` are serialized under one lock shared with the
  runner, so a second queued trigger keeps the foreground anchor until its task finishes and a
  failed submission is handled without leaking the foreground service (R-2). Local triggers preserve
  gates, lock isolation, recast, and no P2P/remote object construction. The synchronous
  `TriggerAction.execute` seam remains available for pure tests.
- `TileService`: tile availability reflects `prefs.isEnabled` and available wipe capability (any
  backend ready), not only `admin.isActive()`. The availability snapshot is loaded off the main
  thread through the shared `WipeStatusRefresh`/`WipeStatusProvider` path; its lifecycle is driven
  by `TileStatusRefreshCoordinator` so `onStopListening` and `onDestroy` cancel the refresh and
  suppress late results, `applyAvailability` requires an active listening lifecycle, and `update`
  null-checks `qsTile` (F15/F19). Keep the existing tile delay/non-wipe behavior.

### 5.2 P2P reset command

- Ingress gate stays in `P2PController`: only a paired peer (`pairedAt > 0`, paired/revoked checks)
  after existing transport authentication reaches `RemoteControlManager.handleResetCommandMessage`.
  Do not weaken pairing/authentication/revocation. The gate is expressed by the pure
  `P2PIngressGate` shared by `MessageServer` (TLS client certificate presence, handshake identity
  and certificate-hash match, paired-peer pinned-certificate check, message sender/recipient bound
  to the authenticated peer) and `P2PController` (revoked senders dropped; `RESET_COMMAND` admitted
  only for non-revoked paired peers). `P2PIngressGateTest` covers revoked, unpaired/missing, and
  unauthenticated-transport cases (missing client cert, timeout, malformed handshake, certificate
  mismatch, invalid identity, paired pin change, message identity mismatch) plus a static guard
  that both production paths use the gate (F16).
- After that gate, execute immediately. Remove the mandatory local confirmation path from
  `handleResetCommandMessage` (`_pendingReset` queue / `confirmRemoteReset` / `declineRemoteReset`).
  If `remoteResetConfirmationEnabled` remains in wire/settings models for backward compatibility, it
  is inert for wipe behavior and must not block execution. Update P2P UI/settings copy/controls that
  imply mandatory confirmation; keep wire models compatible where needed.
- `executeLocalReset()` maps all `ResetResult` variants (`Initiated`, `BestEffort`, `Partial`,
  `DebugBlocked`, `Failed`, `NotSupported`); `Initiated`/`BestEffort`/`Partial` count as executed
  for status/ACK, with `Partial` sending a `partial` ACK (never `debug_blocked`/not executed) and
  including the blocked-remainder reason. `ExecutionResult` carries the `WipeReport`,
  attempted-backend/outcome summaries, and a possibly-destructive flag; `RemoteControlManager`
  includes those fields in `RESET_ACK` and `P2PController` forwards them to `resetAckMessage`
  (F19), so a `debug_blocked` ACK with earlier timed-out/possibly destructive attempts never claims
  "no destructive work was executed"/"not executed". A defensive `DebugBlocked` result whose report
  contains a timed-out/completed attempt maps to an honest `partial` ACK instead of
  `debug_blocked`. The `partial` ACK wording says the full factory reset was not confirmed (never
  "not initiated") when a full-reset attempt timed out and may have been initiated late, matching
  the orchestrator/remote timeout wording (R-3); in addition, the `partial` branch drops any
  appended reason that claims "not initiated"/"not executed"/"no destructive work" when the
  report/attempts are timeout or possibly destructive (N-1/F20-fix2). The ACK receiver maps every
  status (`confirmed`, `best_effort`, `partial`, `debug_blocked`, `declined`, `failed`) to visible
  UI feedback, including `debug_blocked` (LOW-05).
- Send `RESET_ACK` after the local attempt as best-effort; a failed/slow/absent ACK must not change
  the local result or delay the next trigger. Extract a pure/testable handler seam (e.g.
  `P2PResetCommandHandler`) taking execute + ack callbacks so JVM tests can assert single execution
  with confirmation preference ON and with failing ACK, without Android networking.
- Explicit local reset from the P2P screen (`P2PNetworkFragment` → `RemoteControlManager` →
  `executeLocalReset`) runs off the main thread (F18/NEW-03) through `P2PLocalResetRunner` with
  `lifecycleScope`/`Dispatchers.IO`; the confirmation dialog and result message are preserved,
  delivery happens on the main thread, and the UI message is shown only while the fragment is
  still added and has a view. A detached fragment suppresses the UI update without affecting the
  local reset attempt.

### 5.3 Remote `force_reset`

In normal credential-protected mode, the local encrypted command journal is authoritative for
idempotency once a `force_reset` row exists locally. Enrollment/network is still how new commands
arrive; it is not a gate after recognition. Direct boot uses the in-memory
`DirectBootCommandDao` and has the accepted at-least-once re-execution limitation in item 8/D13.

Target `RemoteCommandProcessor.executeForceReset` behavior:

1. **No support pre-check gate.** Remove `resetSupported` from the processor/`RemoteEngine` wiring;
   `ResetExecutor`/orchestrator decides per backend.
2. **Debug Mode first.** If Debug Mode is ON/unreadable, persist local terminal `debug_blocked`
   first and enqueue the matching server notification (`queued` → `received` when needed, then
   `received`/`executing` → `debug_blocked`) in the bounded best-effort outbox; emit the local
   event; **zero** reset calls. No server transition is awaited; queue failure/timeout must not
   cause the row to remain pending for destructive retry.
3. **Attempt marker before the destructive call.** If Debug Mode is OFF, re-read the row and persist
   the local attempt marker (`executing` with its timestamp) synchronously and conditionally on the
   row still being `queued`/`received` **before** calling `reset()`. If the row is no longer pending
   (for example expired/superseded by reconcile) or persisting the marker fails, do **not** call the
   reset (no unmarked destructive attempt) and report failure without resurrecting a terminal or
   expired row. No server transition is sent or awaited before the destructive call.
4. **Execute immediately.** Invoke `reset()` immediately after the persisted marker (it re-reads
   Debug Mode at every backend boundary via `ResetExecutor`). Do not wait for, retry, or require
   any server transition (including `reset_initiated`) before or after the call.
5. **Persist terminal local state.** After `reset()` returns (or throws—`ResetExecutor` normally
   catches), persist a terminal, non-retryable local force-reset outcome conditional on the local
   `executing` state and before any server notification or event. Use existing journal states
   where compatible (`reset_initiated` when full reset was accepted; a non-retryable terminal state
   for best-effort-only/failed/debug-blocked; `Partial` maps to terminal `failed` with result code
   `best_effort_partial` and an honest partial notification, never `debug_blocked`/not executed
   after destructive work already completed or a timeout may have performed destructive work; a
   defensive `DebugBlocked` report containing a timed-out/completed attempt maps the same way
   (F19). The partial event wording filters misleading "not initiated"/"not executed"/"no
   destructive work" claims when the report/message signals a timeout or possibly destructive work
   (N-1/F20-fix2). `BestEffort` maps to terminal `failed` with result code `best_effort`; its
   notification event uses `result.message`/report with timeout-aware wording ("timed out"/"full
   factory reset was not confirmed", never "not initiated"/"not executed"/"no destructive work"
   when a full-reset attempt timed out; N-2/F20-fix2). The row must never return to
   `queued`/`received`/
   `executing` for another destructive attempt. Force-reset server transitions are queued in the
   encrypted outbox via `queueTransition` only after the local terminal state is persisted and are
   drained separately by `drainOutbox` with bounded attempts and a per-call timeout. Outbox retries
   re-deliver server transition notifications only and never invoke `reset()` again or cause a
   destructive retry; queue timeout/error and later drain failures never block, retry, or alter
   the local result. `drainOutbox` cancels and removes the rest of a command's transition chain on
   fatal `Drop`, malformed entry, or exhausted `maxAttempts`, blocking later transitions so they
   cannot be sent out of order (F19; query-only `deleteOutboxForCommand`, no schema change). Local
   events are emitted from the persisted local state. Server transition
   failure must not mark the local command failed or pending.
6. **No auto-resume.** On startup/processPending, any `force_reset` row left in `executing` was
   possibly already attempted: mark it terminal locally (`failed` / `interrupted_before_reset`) and
   enqueue its best-effort server notification chain in the outbox; never call `reset()` for it.
7. **Redelivery/idempotence and journal concurrency.** A repeated server delivery of the same
   command ID is ignored by the local journal (`insertCommand` IGNORE + terminal/non-pending
   state), never re-executed. Every journal state update is conditional on expected states
   (`queued`/`received`/`executing`) and callers check the affected row count; force reset re-reads
   the row before writing the marker so an expired/superseded row stays terminal. Reconcile
   (`RemoteSyncCoordinator`) and command processing (`RemoteCommandProcessor`) share a process-wide
   journal lock (`RemoteJournalLock`), serializing `expireMissingPending`/redelivery with marker and
   terminal writes across engines. Local Room DAO changes are query-only (no schema/migration).
8. **Direct boot (D13 accepted limitation).** Keep the direct-boot composition and
   `bootPolicy.debugMode` as the fail-closed gate in that mode; remove only the server/support
   pre-gates. Because the direct-boot journal is process-local in memory, a `force_reset` may be
   re-reconciled and re-executed after process death, reboot, a new engine instance, or redelivery
   until the server marks it terminal/expired. This is at-least-once by design under the emergency
   threat model and is not a bootloop. Normal credential-protected mode remains exactly-once; a
   durable direct-boot journal is only a future hardening candidate. Other remote command types
   (`reset_timer`, `lock_now`, `debug_mode_on/off`) keep their current behavior and tests;
   `debug_mode_on/off` additionally require verified commit+read-back persistence before reporting
   `applied` (F2, `debug_mode_write_failed` otherwise).

`RemoteCommandProcessorTest` covers: force reset executes once with all server transitions failing;
a suspending/non-returning server transition never delays reset and transitions are queued only
after terminal local state; outbox queue timeout/error never blocks or alters the local result;
debug ON blocks with zero calls; interrupted `executing` is never executed; redelivered/terminal
command is never executed; marker persistence failure prevents reset; `expireMissingPending` between
row read and marker leaves the row expired with no reset; concurrent terminal update/redelivery and
multi-engine runs execute once; reconcile waits on the shared journal lock; direct boot uses the
correct debug gate; timeout partial results and timeout reports under Debug Mode map honestly to
`failed`/`best_effort_partial` without "not executed"/"no destructive work" wording; mixed
full-reset timeout + best-effort partial results and the defensive misleading-reason fallback emit
timeout-safe events; `BestEffort` with a timed-out full-reset report keeps terminal
`failed`/`best_effort` and emits "timed out"/"not confirmed" wording without "not
initiated"/"not executed"/"no destructive work"; other command tests remain unchanged. `RemoteSyncCoordinator`/DAO tests cover bounded outbox retry/timeout,
ordered chains, deferred later transitions, and F19 chain cancellation/blocking after fatal `Drop`
or exhausted `maxAttempts` (no out-of-order sends); no server schema/migration changes are required.

## 6. Environment capability verification and setup guidance (D16/E1/E2/F21)

Owner request 2026-12-30 (D16): before a parallel wipe scheduler is considered, WastedFork provides a
read-only environment capability verification and an in-app setup guide. E1 implements the core and
probe; E2 implements the guide UI and pure presenter (2026-12-31); review-6 fixes F21 and Italian
localization F22 (2026-12-31) complete the perimeter, verified by review-7 **GO** on `4144bb1` and
included in the published WastedFork v4.1.0 pre-release (`versionCode 47`, `versionName 4.1.0`,
tag `v4.1.0` at `5713df8`, GitHub release id `505090452`, four assets verified). This feature is advisory
UI/guide/status only and is strictly separate from wipe orchestration and backend readiness: the
orchestrator, executor, triggers, and backends never read `EnvironmentAssessment` and backend
self-checks (`readiness()`/`attempt()`) remain authoritative.

### 6.1 Pure model and evaluator

- Package `me.lucky.wasted.admin.environment` (no Android framework in the model/evaluator/parser):
  - `EnvironmentModel.kt`: `EnvironmentSnapshot` with `sdkInt`/derived Android version, Wasted
    Device Owner/Profile Owner/org-owned/Device Admin flags, other-owner `BlockerState`, Shizuku
    installed/running/permission/shell-connected, Dhizuku installed/initialized/permission,
    root granted/detected manager, external storage access, and tri-state `accounts`/
    `managedProfiles`/`otherOwner` blockers. `BlockerState.UNKNOWN` is never treated as absent.
  - `EnvironmentEvaluator.evaluate(snapshot)` produces one `EnvironmentPathAssessment` per
    `EnvironmentPathId` (`device_owner`, `legacy_admin`, `dhizuku`, `root`, `shizuku`,
    `manual_files`, `own_data`) with current state (`READY`, `SETUP_NEEDED`, `UNAVAILABLE`,
    `UNSUPPORTED_API`), no-wipe possibility (`READY`, `YES_WITH_SETUP`, `CONDITIONAL`,
    `NO_TYPICALLY_REQUIRES_WIPE`, `NO_UNSUPPORTED_API`), summary, blockers/reasons, steps, and
    warnings.
- Required classifications:
  - Legacy Device Admin: full reset READY when active on API < 34; `UNSUPPORTED_API` /
    `NO_UNSUPPORTED_API` on API >= 34 (never instruct activation for full reset).
  - Device Owner: already Device Owner (all APIs) or org-owned profile owner (API 34+) -> READY;
    org-owned profile owner below API 34 -> `UNSUPPORTED_API`; otherwise provisioning via Shizuku
    requires no accounts, no managed profiles, and no other Device/Profile Owner. Accounts/profiles
    are manually removable without wipe (`YES_WITH_SETUP`, no automatic cleanup; D12 unchanged);
    another owner present -> `NO_TYPICALLY_REQUIRES_WIPE`; unknown prerequisite state ->
    `CONDITIONAL` with verification instructions; always warns that Device Owner is final
    (normal removal requires factory reset).
  - Dhizuku: API < 26 -> `UNSUPPORTED_API`; owner active + permission -> READY; owner active +
    permission missing -> `SETUP_NEEDED`/`YES_WITH_SETUP` (explicit permission grant, no wipe);
    inactive/not installed -> `UNAVAILABLE`, never promising a no-wipe install (`CONDITIONAL`, or
    `NO_TYPICALLY_REQUIRES_WIPE` when another owner is present). Installing Dhizuku alone grants
    nothing; Wasted cannot appoint Dhizuku as Device Owner; usable only once Dhizuku is already
    active as owner (external setup with Device Owner prerequisites) and permission is granted.
  - Shizuku: READY when running + permitted + shell connected; otherwise `SETUP_NEEDED`/
    `YES_WITH_SETUP` with install/start/permission steps (Wireless Debugging on Android 11+/API 30+;
    ADB from PC or root on Android 10 or earlier) and warnings that the check never starts Shizuku
    or prompts. Best-effort only, never a factory reset.
  - Root: granted -> READY; known root manager detected but not granted -> `SETUP_NEEDED`/
    `YES_WITH_SETUP` (explicit setup action; no wipe); absent -> `UNAVAILABLE`/
    `NO_TYPICALLY_REQUIRES_WIPE` with bootloader/unlock/flash wipe warning. No root prompt during
    verification.
  - Manual cleanup: external storage access granted -> `MANUAL_FILES` READY, otherwise
    `SETUP_NEEDED`/`YES_WITH_SETUP` (All Files Access on API 30+ or legacy storage permission
    below, no wipe); `OWN_DATA` is always READY. Both are partial/best-effort, never a factory
    reset.
- Distinction from `WipeSupport`/`readiness()`: `WipeSupport` only aggregates current backend
  `readiness()` into support/tier for UI/tile; backend `readiness()`/`attempt()` remain the
  authoritative wipe self-checks. `EnvironmentEvaluator` describes setup guidance and no-wipe
  possibilities and must **never** be consulted by `WipeOrchestrator`, `ResetExecutor`, triggers,
  or backends to veto or skip a wipe (static guard `EnvironmentProbeGuardTest` enforces this).

### 6.2 Read-only non-prompting probe

- `EnvironmentProbePort` is the injectable seam; `EnvironmentProbe` composes the snapshot with
  per-source exception isolation (`UNKNOWN`/unavailable defaults) and `suspend fun load()` runs off
  the main thread on the IO dispatcher. Tests use a fake port; no Android framework needed for
  probe logic tests.
- `AndroidEnvironmentProbe`/`AndroidEnvironmentProbePort` use existing read-only helpers only:
  `DeviceAdminManager` status queries, `ShizukuManager.isInstalled/isRunning/hasPermission/
  isConnected`, `DhizukuSetup.status` (no permission request), `RootAccess.isGranted` (no root
  prompt), `DeviceAdminManager.hasManageExternalStoragePermission`, package-manager presence for
  Dhizuku (`com.rosan.dhizuku`) and known root managers, and DPM `isDeviceOwnerApp`/
  `isProfileOwnerApp` checks for known extra packages. Manifest `<queries>` package visibility
  entries cover these packages (not permissions).
- Account/managed-profile/other-owner inspection runs only when Shizuku is already ready, through
  the existing structured shell with read-only `dumpsys account list`, `dumpsys user`,
  `dumpsys device_policy`, and `dpm list-owners` commands. `EnvironmentBlockerParser` parses
  AOSP `UserInfo{id:name:flags}` flags as hexadecimal (`Integer.toHexString`), handles colons in
  names, and treats any malformed `UserInfo` line as `UNKNOWN` rather than `ABSENT`. Other-owner
  detection combines explicit `dpm list-owners` (`no owners` / owner lines) with the conservative
  `dumpsys device_policy` parser, which recognizes an explicitly complete DPM dump without owner
  sections as `ABSENT` while truncated/OEM output stays `UNKNOWN`, parses real AOSP owner blocks,
  and strips component class suffixes before package comparison. Only redacted account summaries/
  state names are logged (F14), never raw `dumpsys`/`dpm` output.
- Static guards (`EnvironmentProbeGuardTest`) ensure environment sources contain no prompt/bind/
  provisioning/wipe calls, the Android probe uses only the three read-only `dumpsys` diagnostics
  plus `dpm list-owners` (no provisioning `dpm` subcommands) and redacted logging, and
  orchestration/executor/triggers/backends never reference the environment evaluator.

### 6.3 E1 test matrix

- `EnvironmentEvaluatorTest` (27): API 24/28/29/33/34/36 version labels and path behavior; DO/
  org-owned; legacy admin active/inactive below and at/above API 34; Dhizuku
  ready/permission-missing/inactive/API < 26/other-owner; Shizuku ready/not-installed/not-running/
  permission-missing/not-connected and API-appropriate steps; root granted/manager/absent; manual
  files/own data; Device Owner provisioning ready prerequisites/account/profile blockers/unknown/
  other owner/Shizuku-needed/profile-owner; non-empty truthful guidance across APIs.
- `EnvironmentBlockerParserTest` (15 after review-6/F21): conservative tri-state parsing of
  accounts, real AOSP hex managed-profile flags (including colon names, hex letters, malformed-line
  `UNKNOWN`), clean/full/truncated AOSP `device_policy` dumps, owner blocks, `dpm list-owners`
  output (no owners/own/other/count mismatch/unknown), and legacy owner collections with full
  `ComponentInfo` class suffixes. `EnvironmentProbeTest` (9: mapping, blockers only with ready
  Shizuku, conservative merging, Dhizuku API gate, exception isolation, off-main `load()`),
  `EnvironmentProbeGuardTest` (6; includes the three-read-only-`dumpsys` + `dpm list-owners`
  allowlist and no raw diagnostics logging).

### 6.4 E2 in-app setup guide UI, presenter, and refresh flow

- **Pure presenter (`EnvironmentGuidancePresenter`):** Android-free, testable presentation over
  `EnvironmentAssessment` (`EnvironmentGuidance`, `EnvironmentPathGuidance`,
  `EnvironmentGuideAction`): stable path ordering with Device Owner first even if input paths are
  shuffled, state labels (`Ready`/`Setup needed`/`Unavailable`/`Not supported on this Android
  version`), no-wipe possibility labels (`Available now`/`Can be set up without a wipe`/
  `Conditional — verify prerequisites`/`Typically requires a wipe`/`Not supported on this Android
  version`), compact summary/recommended-action texts, per-path action mapping, Device Owner
  callout, details dialog formatting, and the Device Owner Shizuku-prerequisite message. The
  advisory note explicitly states the check is read-only guidance/status and never a wipe veto,
  and that unavailable paths never stop remaining backends at attempt time.
- **Device Owner first-class and truthful:** Home (`MainFragment`) always shows the setup-guide card
  with the Device Owner inner card first, independent of Shizuku state. The card shows DO
  current state/prerequisites (blockers, steps, warnings, recommended action) and explains:
  automatic Device Owner provisioning in Wasted uses Shizuku only as a setup bridge and requires
  Shizuku running, permitted, and connected during setup; once Wasted is Device Owner the wipe uses
  Android's `DevicePolicyManager` directly and works on Android 14+ without Shizuku, Dhizuku, or
  root. Already Device Owner (or org-owned profile owner on API 34+) shows READY plus the finality
  warning. Another Device/Profile Owner, a Wasted profile-owner enrollment, or org-owned profile
  owner below API 34 shows UNAVAILABLE/UNSUPPORTED limits with **no** provisioning action. When
  Shizuku is not ready, the DO action is a prerequisite dialog explaining why provisioning is not
  yet executable (not an impossible provisioning attempt). Installing Dhizuku alone is never
  presented as making Wasted Device Owner.
- **Other paths:** legacy Device Admin (READY/SETUP on API < 34, UNSUPPORTED_API at 34+ with
  activation never recommended for full reset), Dhizuku (ready, explicit permission grant, external
  owner caveat/API < 26), root (best-effort; bootloader/wipe warning when absent), Shizuku
  (best-effort; download/open/grant/recheck actions; Wireless Debugging on API 30+ vs ADB/PC below
  Android 11), manual files access (grant Files Access), and own-data cleanup (always ready). Each
  path row shows title, state/possibility, summary, next action, and a Details dialog with all
  blockers/steps/warnings.
- **Lifecycle-safe refresh:** `EnvironmentGuideRefresh` mirrors `WipeStatusRefresh`:
  `AndroidEnvironmentProbe.load()` runs off-main on IO, delivery is tied to the view lifecycle
  scope, and cancellation suppresses stale callbacks. `MainFragment` cancels
  `environmentRefreshJob` in `onDestroyView`, checks `isAdded`/view before applying results to the
  UI, and refreshes on `onResume`, Shizuku state changes, explicit Recheck, and after setup actions
  or returns from Shizuku/Settings. Probe sources remain strictly read-only/non-prompting; the
  probe never triggers provisioning, permission/root prompts, or files access.
- **Existing explicit actions preserved:** Device Owner provisioning stays the explicit
  confirm → Check Accounts → `DeviceOwnerProvisioner` flow with finality warning and typed results
  (D4/D12 unchanged; no automatic account/profile/package cleanup); Shizuku/Root/Dhizuku/storage
  actions use the existing handlers. The guide never disables toggles, wipe options, or backend
  attempts based on `EnvironmentAssessment`.
- **P2P alignment:** the P2P Device Owner setup card (API 34+) consumes the same
  probe/evaluator/presenter and shows consistent copy/state; it offers no provisioning action when
  DO is unavailable/blocked, and opens the Home guide for unavailable states. The legacy optional
  D12 helpers stay confined to the explicit P2P setup wizard. Review-6/F21 aligned P2P refresh to
  the same `EnvironmentGuideRefresh` seam as Home (no swallowed `CancellationException` or stale
  error-card overwrite; checks `isAdded`/view/`_binding` before applying), removed the misleading
  "steps below" wording from the shared Shizuku-not-ready callout, and clarified the root-absent
  action label to "Grant Root (if already rooted)".
- **E2/F21 test matrix:** `EnvironmentGuidancePresenterTest` (14: DO ready/org-owned/unsupported/
  setup-needed/Shizuku prerequisite/account-profile blockers/other owner/profile owner; legacy
  admin API cutoff; Dhizuku ready/permission/unsupported/inactive caveats; Shizuku states; root
  states; manual/own data; ordering DO first for shuffled input; non-empty truthful texts with no
  destructive call references; details/prerequisite messages); `EnvironmentGuideRefreshTest` (6:
  one-shot load, off-main loader + lifecycle-scope delivery, cancellation suppression, failure
  containment, static MainFragment/P2P wiring guard requiring `EnvironmentGuideRefresh`/
  `launchInto` and no swallowed probe exceptions, environment source non-prompting/destructive
  guard); `EnvironmentBlockerParserTest` (15 after F21); `EnvironmentProbeGuardTest` (6: all
  trigger and backend files never reference the environment guide; orchestrator/executor/
  triggers/backends stay free of any aggregate veto; read-only diagnostics allowlist). Full suite
  after F21: 584 tests / 60 suites; after F22 Italian localization: 589 tests / 61 suites.
  Review-6 (`evidence/review-6.md`, local gitignored) returned NO-GO on `7872d61`; F21 addressed
  its findings and independent review-7 returned **GO** on `4144bb1` (F21 + F22), verifying/closing
  all review-6 findings without regression (Low-1/Low-2 fixed in release preparation commit
  `5713df8`; Info-1/Info-2/Info-3 documented non-blocking). E1+E2+F21+F22 are included in the
  published WastedFork v4.1.0 pre-release (`versionCode 47`, tag `v4.1.0` at `5713df8`, release id
  `505090452`); `v4.0.1` remains historical and unchanged. Parallel wipe scheduling is
  deferred to the next release and not implemented in v4.1.0 (D16); the owner's direction (ordered
  full-reset attempts with possible external-file cleanup overlap alongside a slow full-reset
  attempt, own data/cache last) is recorded in `ROADMAP.md`.

## 7. Localization / keyed UI text (F22, 2026-12-31)

- **Resources:** `app/src/main/res/values/strings.xml` is the default English source (1024 keys);
  `app/src/main/res/values-it/strings.xml` is the complete Italian translation with matching keys
  and positional placeholders. Remaining hardcoded user-visible strings in UI/provisioning/P2P/
  remote/trigger/status code were moved to resources; other locale files remain partial and fall
  back to English (lint `MissingTranslation` remains disabled as upstream).
- **Keyed seam for Android-free components:** `me.lucky.wasted.i18n.AppText` resolves a key
  through a process-wide resolver installed in `Application.attachBaseContext` (using
  `Resources.getIdentifier`/`getString` for the current locale) and falls back to
  `AppTextDefaults.english` (generated English mirror of the default resource map) for JVM tests
  and non-Android callers. Pure components (`WipeOrchestrator`, backends, environment evaluator/
  presenter, P2P/remote domain text) use `AppText.text(key, args...)`, keeping their logic
  testable without Android framework classes.
- **Safety semantics unchanged:** canonical protocol codes/statuses, `RemoteError.sanitizedReason`
  values, enum names, command argv/shell diagnostics and wire payload fields are not localized.
  User-visible wipe/P2P/remote outcome copy is localized; timeout/partial safety keyword checks
  accept canonical English and Italian wording so a localized reason cannot hide a timeout or
  "no destructive work" claim. No permission/dependency/build-stack change.
- **Tests/guards:** `LocalizationParityTest` (5) checks key/placeholder completeness, English
  defaults parity, resolver localization/fallback, Italian misleading-reason filtering for a
  timeout ACK, and Italian clean Debug Mode blocked wording. Existing static wiring guards were
  updated for resource-backed copy without weakening coverage. Full suite after F22: 589 tests /
  61 suites; web 94/94; `assembleDebug`/unsigned `assembleRelease` pass. Independent review-7
  returned **GO** on `4144bb1` (F21 + F22) with no Critical/High/Medium finding; Low-1
  (`REVIEWS.md` alignment) and Low-2 (5 IT safety strings now use "richieste di autorizzazione"/
  "richieste" for "prompt") were fixed in release preparation commit `5713df8`; Info-1/Info-2/
  Info-3 documented non-blocking. F22 is included in the published WastedFork v4.1.0 pre-release
  (`versionCode 47`, `versionName 4.1.0`, tag `v4.1.0` at `5713df8`, release id `505090452`);
  `v4.0.1` remains historical and unchanged.
