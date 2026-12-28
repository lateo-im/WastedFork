# Decisions and Open Questions

Settled decisions are canonical unless a later entry supersedes them. When a decision changes,
update this file and the affected docs/roadmap in the same commit. Open questions are not implicit
instructions; resolve them explicitly with the project owner.

## Accepted decisions

### D1 — Independent attempt-based orchestrator
- Status: accepted (applies to Milestones A–D).
- `ResetExecutor` remains the single production entry point for all triggers, delegating to a pure
  `WipeOrchestrator` that attempts ordered `WipeBackend`s.
- Each backend self-checks at `attempt()` time. Aggregate support/readiness queries exist only for
  status UI and may never veto an attempt. Unsupported, failed, throwing, or unavailable backends
  never stop later applicable backends.
- Backends are constructed before execution; manual cleanup (including own app data) is last.

### D2 — Full reset vs best-effort outcomes and ordering
- Status: accepted.
- Full-reset capability order: Device Owner/org-owned (`DeviceOwnerWipeBackend`), legacy Device
  Admin on API < 34 (`LegacyAdminWipeBackend`), then Dhizuku (`DhizukuWipeBackend`, Milestone C).
  First `ACCEPTED` ends the sequence.
- If no full reset is accepted, **all** best-effort backends are attempted: root (C), ADB/Shizuku,
  manual cleanup. `Initiated`/full reset is never reported for best-effort work; a distinct
  `BestEffort` result is used.
- `DeviceOwnerWipeBackend` does not require `isActive()`; ownership status from DPM is sufficient.

### D3 — Debug Mode gate
- Status: accepted; OPEN-1 resolved (see Resolved questions log).
- Debug Mode remains the only global suppression gate. ON state blocks, and corrupt/unreadable
  state fails closed (ON) with zero destructive calls. When unset, the default is build-type based:
  debug builds ON (wipe blocked), release builds OFF. An explicit stored value always wins. The
  orchestrator re-reads it before every backend attempt (at least as strict as the baseline's two
  checks); a mid-sequence transition to ON blocks remaining backends.
- Existing behavior where enabling Remote Management locally forces Debug Mode ON is unchanged;
  changing that would be a separate decision.

### D4 — Device Owner provisioning approach (Milestone B)
- Status: accepted.
- Explicit UI-only `DeviceOwnerProvisioner`: idempotent ownership check, snapshot and temporary
  `secure user_setup_complete=0`, privileged DPM binder attempt through Shizuku with
  version-guarded reflection, structured-shell `dpm set-device-owner` fallback, authoritative final
  `isDeviceOwnerApp` check, and unconditional snapshot restore in `finally` (plus best-effort
  `forceUpdateUserSetupComplete`).
- No automatic removal of accounts, managed profiles, or packages; errors map to user-actionable
  messages.
- Provisioning never runs a wipe and is never required by triggers.

### D5 — Privilege backends and dependencies (Milestone C)
- Status: accepted.
- ADB/Shizuku uses a structured shell (exit code/stdout/stderr/timeout, argv-safe, awaited TRIM,
  per-command continuation). Shizuku stays an ADB UID 2000 user service.
- Root uses libsu `RootService` in a root context with UID 0 guard, non-prompting readiness check,
  per-operation results/timeouts, and a bounded best-effort operation set (app data/cache, external
  storage, awaited TRIM). No partition/recovery/bootloader/FRP/undocumented commands. No root prompt
  during wipe; root is requested only from explicit setup UI.
- Dhizuku is client-only (no Dhizuku server mode): readiness requires `Dhizuku.init(ctx)` and
  `isPermissionGranted()` without prompting; owner-component DPM binder wrapper dispatches
  `wipeDevice(flags)` on API 34+ or `wipeData(flags[, reason])` below, version-guarded.
- Only Milestone C may add dependencies: isolated Dhizuku client API, libsu `core`/`service`, and
  `hiddenapibypass` only if required and isolated. Existing dependencies/build stack stay unchanged.
- Pinned Milestone C versions (compatibility-verified against `compileSdk 36` / AGP 8.13.2 /
  `minSdk 24`, without upgrading the build stack): `io.github.iamr0s:Dhizuku-API:2.5.4` and
  `org.lsposed.hiddenapibypass:hiddenapibypass:6.1` (the reference 2.6.0/6.2 AAR metadata requires
  `compileSdk 37`, so the latest compatible releases are used); `com.github.topjohnwu.libsu:core`
  and `:service` `6.0.0` from a JitPack repository restricted to the `com.github.topjohnwu.libsu`
  group. `hiddenapibypass` is isolated in `admin/privilege/HiddenApiExemptions.kt` to the
  `android.app.admin` DPM binder reflection used only by the Dhizuku client. Dhizuku-API declares
  library `minSdk 26`: Wasted keeps `minSdk 24`, declares `tools:overrideLibrary` for the Dhizuku
  package, and guards every Dhizuku call to API 26+ (below API 26 the backend reports
  `NOT_APPLICABLE`).

### D6 — Trigger independence and P2P behavior (Milestone D)
- Status: accepted.
- Local triggers never construct or consult P2P, pairing, channel authentication, remote network,
  enrollment, or UI. Locking is isolated so a lock failure cannot skip wipe/recast. Tile
  availability reflects available wipe backends rather than only active Device Admin.
- P2P `RESET_COMMAND` executes immediately after the existing paired-peer + transport auth gate.
  Mandatory local confirmation is removed from the destructive path; `remoteResetConfirmationEnabled`
  may remain only as an inert compatibility field and must not block. `RESET_ACK` is best-effort
  after the local attempt.

### D7 — Remote force reset idempotence and server notification (Milestone D)
- Status: accepted.
- Once a `force_reset` row exists locally, the local encrypted journal is authoritative. Debug Mode
  is checked first; an attempt marker (`executing`) is persisted synchronously **before** calling
  reset (if marker persistence fails, no reset call). Then reset runs once without requiring any
  server transition.
- Server transitions/events (including `reset_initiated`) and ACK-like notifications are
  best-effort; their failure never blocks the wipe, marks the local command failed/pending, or
  causes retry.
- A terminal non-retryable local state is persisted after the attempt. Startup recovery treats any
  interrupted `executing` force-reset row as consumed/failed and never re-executes it. Redelivered
  command IDs are ignored; no automatic resume. Direct boot keeps `bootPolicy.debugMode`.
- No remote server schema or migration changes are part of this work.

### D8 — Repository and documentation authority
- Status: accepted.
- Public fork `lateo-im/WastedFork`, default/working branch `mod`, with `upstream` pointing to
  `anonfaded/Wasted`. WastedFork docs (`AGENTS.md`, `ROADMAP.md`, `docs/orchestrator/*`) are
  authoritative. Upstream Supabase-era docs are preserved as legacy context; they are not active
  instructions for orchestrator work.
- Milestones execute in order A → B → C → D. Status and evidence live in `ROADMAP.md`; decisions
  live here.

### D9 — Testing boundary
- Status: accepted.
- All implementation verification uses non-destructive JVM unit tests, builds, and web tests with
  fakes/failure injection. No real/emulated device, ADB, DPM, package clearing, TRIM, or wipe
  operations during implementation. Destructive on-device validation is a separate future gate
  requiring explicit approval and sacrificial hardware.

## Open questions

No open product questions currently block Milestones A–D. See `Resolved questions log` for the
Debug Mode default decision; on-device destructive validation remains deferred to testers per D9.

## Resolved questions log

- Repository location/visibility (2026-12-28): public `lateo-im/WastedFork`; baseline is the latest
  upstream `mod` commit (`6a9df0cf35d2c253700b00395205e8908ff21602`) plus needed orchestrator docs
  and files; reference repository code is not copied.
- **OPEN-1 — Debug Mode default on fresh installs (resolved 2026-12-28):** implement build-type
  defaults without build-stack changes: debug builds (debuggable) have Debug Mode ON by default so
  wipe paths are blocked; release builds have Debug Mode OFF by default so fresh installations are
  armed. A stored explicit value always wins; missing keys initialize to the build-type default;
  corrupt/unreadable preference state still fails closed (ON) in every build type. Remote Boot
  Policy uses the same build-type default when its key is missing and fail-closed on read errors.
  Existing behavior where enabling Remote Management forces Debug Mode ON stays unchanged. Owner
  decision: project owner; implemented via `DebugModePolicy` + `Preferences` + `RemoteBootPolicy`
  with JVM tests.
- **OPEN-2 — On-device destructive validation (resolved/deferred 2026-12-28):** the project owner
  decided device tests will be performed by testers when testers exist and choose to run them. No
  destructive on-device validation is required for Milestones A–D; keep tests non-destructive.
