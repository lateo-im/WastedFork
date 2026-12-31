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
  package-scoped `android.app.admin` DPM binder reflection used by the Dhizuku and Device Owner
  bridges (F8; version stays 6.1). Dhizuku-API declares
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
- Status: accepted (normal-mode exactly-once); direct-boot exception superseded by D13.
- In normal credential-protected mode, once a `force_reset` row exists locally, the local
  encrypted journal is authoritative. Debug Mode is checked first; an attempt marker (`executing`)
  is persisted synchronously **before** calling reset (if marker persistence fails, no reset call).
  Then reset runs once without requiring any server transition.
- Server transitions/events (including `reset_initiated`) and ACK-like notifications are
  best-effort; their failure never blocks the wipe, marks the local command failed/pending, or
  causes a destructive retry (bounded outbox retries only re-deliver server transition
  notifications and never re-invoke reset).
- A terminal non-retryable local state is persisted after the attempt. In normal mode, startup
  recovery treats any interrupted `executing` force-reset row as consumed/failed and never
  re-executes it. Redelivered command IDs are ignored; no automatic resume.
- Direct boot keeps `bootPolicy.debugMode` as its fail-closed gate, but its command journal is
  process-local/in-memory: see D13 for the accepted at-least-once re-execution limitation.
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

### D10 — Threat model, best-effort erasure priority, and direct-boot freshness (post-review, 2026-12-29)
- Status: accepted (owner decision after review-1 triage; resolves choice 1 and LOW-01 disposition).
- The primary goal is best-effort erasure of user data on a recognized trigger, using every
  applicable backend. The primary adversary is someone who wants to read or retain user data, not
  someone who tries to sabotage trigger configuration or extract the local trigger secret.
- Trigger configuration and the trigger secret in the device-protected preference mirror are not
  treated as confidential against device/forensic compromise (LOW-01 accepted risk, documented).
  No mandatory dependency on protected/encrypted pre-unlock storage is added: an unreadable
  protected store could block triggers or the gate exactly when an emergency wipe is needed. A
  protected authoritative direct-boot store remains a future hardening candidate only, requiring
  validation with testers on varied hardware before adoption.
- To keep direct-boot triggers reliable and to fix CRIT-01, the device-protected plaintext mirror
  is the pre-unlock configuration store and must be kept fresh by synchronous write-through on
  every relevant write from every writer (`enabled`, `triggers`, `wipe_data`, `debug_mode`,
  recast settings, secret). Reliance on a one-time copy or per-instance listeners is removed.
  Direct-boot paths read this fresh mirror. Debug Mode ON or corrupt/unreadable still fails closed
  per D3 and requirement 6.
- The threat model and best-effort erasure priority must be documented in README, ARCHITECTURE,
  and tester guidance.

### D11 — Debug Mode policy unchanged (post-review, 2026-12-29)
- Status: accepted (owner decision; preserves D3 and requirement 6).
- Debug Mode is an upstream Wasted feature retained as the single global suppression gate. Current
  behavior stays: ON or corrupt/unreadable means zero destructive calls (re-read at boundaries);
  unset defaults to debug builds ON (wipe blocked) and release builds OFF; an explicit stored value
  always wins; enabling Remote Management locally still forces Debug Mode ON.
- Documentation must clearly distinguish the debug build (`debuggable`, default Debug Mode ON for
  safe trigger testing) from Debug Mode (runtime safety/test switch present in all builds; release
  default OFF). Testers use the debug build with Debug Mode ON; explicit ON remains a supported
  runtime switch, including remote `debug_mode_on`/`debug_mode_off`.
- Fail-closed store handling must continue to treat corrupt/unreadable state as ON, including
  wrong-type and initialized-but-lost detection in the review follow-up; a fresh release install
  still defaults OFF.

### D12 — Device Owner setup legacy helpers retained as documented optional exception (post-review, 2026-12-29)
- Status: accepted (owner decision; resolves MED-05 disposition).
- The legacy upstream P2P-screen Device Owner setup helpers (`Remove Profile` via Shizuku
  `pm remove-user`; `Disable Account Packages` via Shizuku `pm disable-user`) are retained as
  optional, explicit, setup-only actions. They are never invoked automatically by
  `DeviceOwnerProvisioner`, triggers, P2P reset, or remote commands; each requires explicit user
  confirmation.
- The new `DeviceOwnerProvisioner` (Milestone B, Déchaîner-inspired concepts, no code copying)
  remains unchanged and does not delete accounts, managed profiles, or packages. Android still
  requires those prerequisites to be resolved before Device Owner can be set; whether the user
  resolves them manually or with an assisted helper does not change the provisioning concept.
- Documentation must describe the exception precisely and give equivalent step-by-step manual
  Android Settings instructions; document destructive effects and warnings (work-profile data
  loss, package disabling and reboot) and keep the provisioner and trigger paths free of cleanup
  calls.
- Future enhancement candidate (not required for current scope or pre-stable promotion): optional
  guided or automated prerequisite handling in the explicit setup flow; evaluate reference designs
  without copying code. Déchaîner's audited provisioning flow does not automate account/profile
  removal.

### D13 — Direct-boot remote journal at-least-once limitation accepted (post-review, 2026-12-29)
- Status: accepted (owner decision; supersedes D7 direct-boot exactly-once expectation and
  disposes of HIGH-02).
- In normal credential-protected mode, the local encrypted journal remains authoritative and the
  `force_reset` marker/terminal/redelivery behavior in D7 stays exactly-once.
- In direct boot, `DirectBootCommandDao` remains process-local/in-memory (Room/SQLCipher requires
  credential storage unavailable before first unlock). If the process dies, the device reboots,
  a new engine starts, or the server redelivers while transitions are unrecorded, the same
  `force_reset` may be executed again until the server marks it terminal/expired. This
  at-least-once direct-boot limitation is accepted for the emergency-erasure use case: repeated
  best-effort wipe is preferable to a missed wipe and is not a bootloop. No durable direct-boot
  journal is required now; a durable DPS tombstone/journal remains a future hardening candidate.
- Document the limitation in README, ARCHITECTURE, and release/tester docs; keep normal-mode
  idempotence tests and ensure docs do not promise direct-boot exactly-once.

### D14 — Trigger execution, timeout policy, and tester validation program (post-review, 2026-12-29)
- Status: accepted; superseded in part by D15 (duplicate local triggers are accepted and queued,
  not rejected/coalesced at dispatch; the process-wide `ResetExecutor` lock and
  `WipeAttemptRegistry` remain).
- Local trigger wipe execution moves off the caller/main thread (preserving lock isolation,
  recast, and no P2P/remote construction). Each backend attempt gets a timeout/watchdog and the
  best-effort sequence an overall budget; a hung backend must not block later applicable backends.
  A stronger full-reset call that completes later is fine and may still reset the device; timeouts
  are not reported as accepted/confirmed, and duplicate overlapping destructive calls of the same
  backend are avoided by the process-wide `ResetExecutor` lock and `WipeAttemptRegistry`; duplicate
  local triggers are accepted and queued sequentially per D15.
  Process-per-backend isolation (former option C) is not adopted now; revisit only if device
  testing shows process-level hangs or resource leaks.
- Tester validation program: non-destructive checks on non-sacrificial hardware use the debug build
  with Debug Mode ON (never disable it); destructive checks require sacrificial hardware, explicit
  consent, no personal data/accounts/SIM, and follow the tester guide. Reports use the repository
  template and redact secrets/personal data. The call for testers is active; stable promotion waits
  for the review fix batches and the owner's agreed coverage/sign-off. Guides:
  `TESTER_GUIDE.md`, `TESTER_REPORT_TEMPLATE.md`.

### D15 — Duplicate local triggers accepted and queued (owner decision, 2026-12-29)
- Status: accepted (owner decision; supersedes the NEW-04 rejection/coalescing policy and the
  dispatch-level single-flight part of D14/F18; links to D13/D14 and the best-effort erasure
  priority in D10).
- The accidental double wipe is not a problem for this application: it is acceptable and preferable
  to the risk of a missed wipe ("better 2 than 0; better that it wipes than risk failing to do
  so"). A recognized local trigger must not be rejected, suppressed, or coalesced merely to avoid a
  second wipe because another local trigger is already active.
- A second valid local trigger while the first is active is accepted and queued on the existing
  foreground/fallback single-thread anchor; after the first finishes, the second executes its own
  complete lock/reset/recast sequence (two sequential attempts, not one). No `duplicateRejected`
  outcome is produced.
- Unchanged: the fail-closed Debug Mode gate, `lockNow()` isolation from the wipe, recast, the
  foreground-service anchor (FGS; no unanchored daemon execution), prompt receiver/job handoff, and
  no P2P/remote dependency on local triggers. For now, keep the process-wide `ResetExecutor` lock
  (protects against genuinely simultaneous orchestrations) and `WipeAttemptRegistry` for overlapping
  attempts of the same backend (D14); do not modify those without a new owner decision.
- F18-corr removes `TriggerFlightGate`/`duplicateRejected`; REVIEWS NEW-04 is reclassified — not a
  defect. The same best-effort erasure preference motivates D13's accepted repeated `force_reset`
  in direct boot.

### D16 — Environment capability verification and in-app setup guide before parallel wipe scheduler (owner request, 2026-12-30)
- Status: accepted; E1 core implemented (2026-12-30), E2 in-app setup guide UI implemented
  (2026-12-31); review-6 (2026-12-31) returned NO-GO on `7872d61` and fix batch F21 addresses
  R6-H1/M1/M2/L1/L2 + Info-1..4; F22 Italian localization implemented (2026-12-31; 1024 keys,
  keyed `AppText`/`AppTextDefaults`). Independent review-7 on `4144bb1` (F21 + F22) returned **GO**
  to prepare the next feature release (E1+E2+F21+F22; 589 JVM tests / 61 suites, 94 web tests) with
  no Critical/High/Medium finding; Low-1 (REVIEWS alignment) and Low-2 (IT safety prompt wording)
  fixed in release preparation commit `5713df8`; Info-1/Info-2/Info-3 documented non-blocking.
  E1+E2+F21+F22 are included in WastedFork v4.1.0 (`versionCode 47`, `versionName 4.1.0`),
  published as a pre-release on 2026-12-31 (tag `v4.1.0` at `5713df8`, release id `505090452`,
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>, four assets verified).
- Owner request (2026-12-30): before any parallel wipe scheduling, provide a read-only environment
  capability verification and an in-app setup guide showing which backends are usable now and which
  can be installed/activated without pre-formatting (Android/API version, Device Owner/Profile
  Owner/org-owned/Device Admin, Shizuku, Dhizuku, root, storage access, and Device Owner blockers
  where reliably detectable).
- Verification is for UI/guide/status only. It is never an aggregate veto and must never be
  consulted by `WipeOrchestrator`, `ResetExecutor`, triggers, or backends; sequential
  orchestration/trigger behavior and backend self-checks (`readiness()`/`attempt()`) are unchanged.
- The check is read-only and non-prompting. Account/profile/other-owner diagnostics run only when
  Shizuku is already ready and log only redacted summaries (F14); unknown blocker state stays
  `UNKNOWN` and is never reported as absent. Account/profile cleanup remains manual; D12 is
  unchanged (no automatic cleanup).
- No new permission or dependency and no build-stack change; package-visibility `<queries>` entries
  are not permissions. No version bump, tag, or release for E1/E2; `v4.0.1` remains the published
  pre-release. D10–D15 are unchanged.
- Batch E1 (pure model/evaluator, read-only probe with injectable seams, JVM tests, docs) is
  implemented (2026-12-30). Batch E2 (in-app setup guide UI, pure presenter/refresh, Home Device
  Owner-first card visible even when Shizuku is not ready, aligned P2P setup card, static/JVM
  wiring guards, tester/docs, 2026-12-31) is implemented and verified by non-destructive JVM/build/
  web gates. E2 confirms truthfully in the UI that once Wasted is Device Owner the wipe uses
  Android's `DevicePolicyManager` directly and works on Android 14+ without Shizuku, Dhizuku, or
  root, while automatic provisioning still requires Shizuku only during setup as a setup bridge;
  installing Dhizuku alone never makes Wasted owner, and the guide offers no provisioning action
  when another owner or Wasted profile-owner enrollment blocks it. Environment verification remains
  advisory UI/guide/status only, never an aggregate veto; no orchestration/trigger/backend changes.
  Review-6 (2026-12-31) returned NO-GO on `7872d61`; F21 fixes AOSP hex managed-profile flags,
  clean AOSP other-owner detection (`dpm list-owners` + complete DPM dump fallback), P2P refresh
  cancellation via `EnvironmentGuideRefresh`, legacy owner component parsing, and docs/release
  alignment (see `REVIEWS.md`/`ROADMAP.md`); review-7 subsequently verified/closed all review-6
  findings. The parallel wipe/cancellation scheduler is deferred to the next release and is not
  implemented in v4.1.0 (see `ROADMAP.md`).

## Open questions

No open product questions remain after the post-review owner decisions (2026-12-29) and the
2026-12-30 environment-guide sequencing decision (D16). See `Resolved questions log` for the Debug
Mode defaults, on-device testing program, review-1 dispositions (D10–D15), and D16. On-device
destructive validation remains restricted to approved tester hardware per D9/D14. Automated
post-review fix batches F1–F16, review-2 F17–F19/F18-corr, review-3 F20-fix, and review-4
F20-fix2 are complete (2026-12-29); F18-corr implements D15; the F20 independent verification gate
is closed by review-5 GO (2026-12-29). E1+E2+F21+F22 reviewed **GO** by review-7 (2026-12-31) and
included in WastedFork **v4.1.0** (`versionCode 47`, `versionName 4.1.0`, published as a new
pre-release on 2026-12-31: tag `v4.1.0` at `5713df8`, release id `505090452`, four assets verified);
`v4.0.1` remains historical/unchanged; `v4.0.0` remains historical/OUTDATED; stable promotion
remains a project-owner decision after tester coverage/sign-off (D9/D14/OPEN-2) and does not change
D10–D16. The parallel wipe scheduler is deferred to the next release and is not implemented in
v4.1.0.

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
- **OPEN-2 — On-device destructive validation (resolved/deferred 2026-12-28; tester program
  documented 2026-12-29):** the project owner decided device tests will be performed by testers
  when testers exist and choose to run them. No destructive on-device validation is required for
  Milestones A–D; keep implementation tests non-destructive. The active call for testers is split
  into safe non-destructive debug-build checks on everyday hardware and destructive checks on
  sacrificial hardware only; see `TESTER_GUIDE.md`, `TESTER_REPORT_TEMPLATE.md`, and D14. Stable
  promotion waits for owner-approved tester coverage/sign-off.
- **Post-review owner decisions (resolved 2026-12-29):** D10 threat model/best-effort priority and
  direct-boot freshness (write-through DPS mirror; protected storage deferred; LOW-01 accepted
  risk); D11 Debug Mode/D3/requirement 6 unchanged and documented; D12 legacy Device Owner setup
  helpers retained and documented as optional setup-only exception (Déchaîner-style provisioner
  unchanged; future guided automation candidate); D13 direct-boot remote journal at-least-once
  limitation accepted and documented; D14 background/timeout policy (option A) and structured
  tester program. Public-safe register: `REVIEWS.md`.
- **Post-review F16 verification closure (2026-12-29):** automated fix batches F1–F16 complete;
  F1–F15 verification gaps audited, P2P ingress gate and Shizuku readiness covered with JVM tests,
  normal-mode idempotence/redelivery confirmed, and canonical docs aligned with D10–D14. `v4.0.0`
  remains a pre-release pending project-owner promotion approval and tester coverage/sign-off
  (D9/D14/OPEN-2); D10–D14 unchanged.
- **Duplicate local triggers (resolved 2026-12-29, owner decision D15):** duplicate local triggers
  are accepted and queued sequentially on the foreground/fallback anchor instead of being
  rejected/coalesced at dispatch; a double wipe is acceptable and preferable to a missed wipe.
  F18-corr removes `TriggerFlightGate`/`duplicateRejected`; the process-wide `ResetExecutor` lock and
  `WipeAttemptRegistry` remain for genuinely simultaneous orchestrations and overlapping same-backend
  attempts (D14).
- **Environment capability verification and setup guide (owner request 2026-12-30, D16):** the
  parallel wipe scheduler is deferred until the read-only environment capability verification core
  (E1, 2026-12-30), the in-app setup guide UI (E2, 2026-12-31) and the review-6 fixes (F21,
  2026-12-31) receive an independent re-verification. Review-6 returned NO-GO on `7872d61` with
  R6-H1/M1/M2/L1/L2 + Info-1..4; F21 addresses them. Review-7 returned **GO** on `4144bb1`
  (F21+F22) with Low-1/Low-2 fixed in release preparation commit `5713df8`; E1+E2+F21+F22 are
  included in WastedFork v4.1.0 (`versionCode 47`, pre-release published 2026-12-31, release id
  `505090452`). The verification is advisory UI/guide/status only, never an aggregate wipe veto;
  no new permission/dependency; D10–D15 unchanged; `v4.0.1` remains historical/unchanged.
- **Next-release parallel direction (owner, 2026-12-31):** for the release after the current
  E1/E2/F21 work, evaluate a narrower parallel design: keep full-reset attempts ordered and allow
  external public-file cleanup to run alongside a slow full-reset attempt (especially when no
  full-reset method is available, so at least that part starts immediately), while app own
  data/cache deletion remains strictly last after the worker barrier. Recorded as a future
  enhancement in `ROADMAP.md`; design pending and not implemented.
- **Italian localization (owner request, 2026-12-31, F22):** complete `values-it` translation
  (1024 keys, placeholder parity) and keyed `AppText`/`AppTextDefaults` UI text for Android-free
  components; Android resolves localized resources, JVM fallbacks stay English; canonical protocol
  statuses/reasons and wire formats are unchanged; no new permission/dependency. Independent
  review-7 returned **GO** on `4144bb1`; Low-2 fixed in release preparation commit `5713df8` (5 IT
  safety strings "conferme" -> "richieste di autorizzazione"/"richieste" for "prompt"); F22 is
  included in WastedFork v4.1.0 (`versionCode 47`, pre-release published 2026-12-31, release id
  `505090452`). `v4.0.1` remains historical/unchanged.
- **Review-7 GO and v4.1.0 preparation/publication (2026-12-31):** independent review-7
  (`evidence/review-7.md`, local gitignored) on `4144bb1` (F21 + F22; docs `e453484`) returned
  **GO** to prepare the next feature release (E1+E2+F21+F22); no Critical/High/Medium finding;
  review-6 findings verified/closed; Low-1 (`REVIEWS.md` alignment) and Low-2 (IT safety prompt
  wording) fixed in release preparation commit `5713df8`; Info-1/Info-2/Info-3 documented
  non-blocking. WastedFork **v4.1.0** (`versionCode 47`, `versionName 4.1.0`, tag `v4.1.0` object
  `e15f8695...` → `5713df8`, GitHub release id `505090452`,
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>) is published as a new pre-release
  with SQL/schema unchanged (3.0.0/schema 1), four downloaded/re-hash verified assets, and no
  parallel wipe scheduler (deferred to the next release); prep Android CI `52927902588`/wrapper
  `52927902499` and tag wrapper `52929013210` passed; D10–D16 unchanged; `v4.0.1`
  historical/unchanged, `v4.0.0` OUTDATED.
- **Review-3 / F20-fix, review-4 / F20-fix2 and review-5 / F20 closure (2026-12-29):** the third
  independent verification review returned NO-GO on `412b0dc` with residual findings R-1–R-5 (see
  `REVIEWS.md`); F20-fix fixed all five without changing D10–D15 or the release policy. The fourth
  independent verification review returned NO-GO on `950c6d4`: R-1/R-2/R-4/R-5 verified, with
  residual outcome-honesty findings N-1/N-2 and docs note N-3 fixed in F20-fix2 without changing
  D10–D15 or the release policy. The fifth independent verification review (review-5) returned
  **GO** on `72c4c87`: N-1–N-3 verified/closed, R-1–R-5 and NEW-01–NEW-08/D15 closed, no
  Critical/High/Medium/Low findings, only non-blocking Info-1–Info-3 (received in the v4.0.1
  preparation). F20 is closed; `v4.0.1` is prepared — awaiting local-keystore signing, tag, and
  publication; `v4.0.0` remains historical/OUTDATED and no stable promotion was performed. The
  owner request (2026-12-29) for a future parallel wipe/cancellation feature release is recorded
  only as a future enhancement in `ROADMAP.md` with design pending and a dedicated review/decision
  required; it is not a decision and not part of v4.0.1.
