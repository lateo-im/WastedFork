# Changelog

## Unreleased

- **Environment capability verification core (E1; D16, 2026-12-30):** added a pure
  Android-free environment snapshot/evaluator and a read-only, non-prompting Android probe with
  injectable seams. It reports per-path current state, no-wipe setup possibility, blockers/reasons,
  steps, and warnings for Device Owner/org-owned profile owner, legacy Device Admin (API cutoff),
  Dhizuku (API 26+ and external-owner caveats), Shizuku (Wireless Debugging vs ADB/PC below Android
  11), root (root manager detection and bootloader/wipe warning), manual storage access, and own
  data. Unknown Device Owner blockers stay `UNKNOWN`; account/profile/other-owner checks run only
  when Shizuku is already ready and log only redacted summaries. This is advisory UI/guide/status
  only, never an aggregate wipe veto; orchestration, triggers, and backend self-checks are
  unchanged. No new permission/dependency (package-visibility `<queries>` entries only); no version
  bump, tag, or release. E2 UI and review-6 fixes F21 are below; parallel wipe scheduling remains
  deferred until independent re-verification of E1 + E2 + F21 (D16). `v4.0.1` remains the published
  pre-release; D10–D15 unchanged.
- **In-app environment & setup guide UI (E2; D16, 2026-12-31):** Home now shows a read-only Setup
  guide card backed by the pure `EnvironmentGuidancePresenter` and lifecycle-safe
  `EnvironmentGuideRefresh` (off-main `AndroidEnvironmentProbe.load()`, job cancellation in
  `onDestroyView`, refresh on resume/Shizuku state/setup actions/Recheck, no stale callbacks).
  Device Owner is the first, first-class item at startup even when Shizuku is not ready: it shows
  state/prerequisites/blockers/steps/warnings and states truthfully that automatic provisioning
  uses Shizuku only as a setup bridge during setup, while once Wasted is Device Owner the wipe uses
  `DevicePolicyManager` directly and works on Android 14+ without Shizuku, Dhizuku, or root;
  already-owner/org-owned shows READY plus the finality warning, and another owner or Wasted
  profile-owner enrollment shows UNAVAILABLE/limits with no provisioning action. Other compact path
  rows cover legacy Device Admin API cutoff, Dhizuku external-owner/API 26 caveats, root
  bootloader/wipe warning, Shizuku setup states, manual Files Access, and always-ready own data,
  with per-path Details dialogs. Existing explicit setup actions are preserved (Device Owner
  confirm/Check Accounts/typed outcomes via `DeviceOwnerProvisioner` with no automatic cleanup,
  Shizuku/Root/Dhizuku/Files Access actions); the P2P Device Owner card is aligned to the same
  assessment/presenter while optional D12 helpers stay in the P2P wizard. The guide is advisory
  only, states it is not a wipe veto, and never disables toggles/wipe/backend attempts or changes
  orchestration/triggers/backends. No new permission/dependency/version bump/tag/release;
  `v4.0.1` remains the published pre-release; parallel wipe scheduling remains deferred until
  independent re-verification of E1 + E2 + F21.
- **Review-6 fixes (F21; 2026-12-31):** independent review-6 returned NO-GO on `7872d61`; F21
  addresses R6-H1/M1/M2/L1/L2 plus Info-1..4. Managed-profile parsing now matches real AOSP
  hexadecimal `UserInfo{id:name:flags}` output (colon-safe, optional `0x`, malformed lines ->
  `UNKNOWN`; legacy `ShizukuManager` helper aligned). Other-owner detection now combines read-only
  `dpm list-owners` (`no owners`/owner lines) with a conservative `dumpsys device_policy` parser
  that recognizes complete clean AOSP dumps while keeping truncated/OEM output `UNKNOWN`, handles
  real AOSP owner blocks, and strips component class suffixes before package comparison. P2P guide
  refresh now uses `EnvironmentGuideRefresh` (cancellation-safe delivery; no swallowed
  `CancellationException`/stale error card) and checks `isAdded`/view/`_binding`. Copy fixes:
  "Setup guide" wording, no misleading "steps below" in the shared Shizuku-not-ready callout,
  root-absent action labelled "Grant Root (if already rooted)". Tester docs now state E1/E2 checks
  need an unpublished debug build from the current commit, not `Wasted-v4.0.1-debug.apk`;
  RELEASE/REVIEWS/ROADMAP/ARCHITECTURE/DECISIONS/README/VERIFICATION/AGENTS aligned. Local gates:
  JVM 584 tests / 60 suites (0 failures/errors/skips), web 94/94, `assembleDebug` and unsigned
  `assembleRelease` pass; no new permission/dependency/version bump/tag/release; independent
  re-verification pending. `v4.0.1` remains the published pre-release.
- **Italian localization (2026-12-31):** completed `app/src/main/res/values-it/strings.xml`
  (1024 keys, placeholder parity with default resources) and extracted remaining hardcoded
  user-visible UI strings into default/Italian string resources across setup guide, provisioning,
  wipe/status, P2P, remote management, triggers and settings. Pure domain components use the new
  keyed `AppText`/`AppTextDefaults` seam: Android runs resolve localized resources via the
  Application-installed resolver, while JVM/non-Android fallbacks keep English defaults and all
  existing tests green. Localized wipe/P2P/remote outcome wording retains timeout/partial honesty
  with English+Italian safety-keyword handling; protocol status values and canonical internal
  reasons are unchanged. Added `LocalizationParityTest` (5 tests: key/placeholder completeness,
  English defaults parity, resolver/localization fallback, Italian misleading-reason filtering and
  clean debug-blocked wording). Local gates: JVM 589 tests / 61 suites (0 failures/errors/skips),
  web 94/94, `assembleDebug` and unsigned `assembleRelease` pass; no new permission/dependency/
  version bump/tag/release; independent review pending. `v4.0.1` remains the published pre-release.

## WastedFork v4.0.1 - December 29, 2026

App-only release: `versionCode` 46, `versionName` 4.0.1. This is the post-review hardening release
on top of v4.0.0: it consolidates all independent review fix batches F1–F20-fix2 (review-1 through
review-5). Database schema and SQL release are unchanged (release 3.0.0, schema version 1): no
database update bundle and no dashboard redeploy are required. `web/package.json` and
`web/env-config.mjs` only advance dashboard version metadata to 4.0.1.

**Release state:** **pre-release published on 2026-12-29** — tag `v4.0.1` at `57f8e11`, signed release APK `Wasted-v4.0.1.apk` (SHA-256 `205ca6c07594957a98c83ab2a19e21ca6b59cea86058104b35d1ae3bd32bdf3a`, signer certificate SHA-256 `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`) and debug tester APK `Wasted-v4.0.1-debug.apk` (SHA-256 `7734a7d84f2c91765417068665b586172e90ef2a9dff430b24a4c90657f6fed7`) attached with `.sha256` files: <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1>. `v4.0.0` is
historical/**OUTDATED** (its pre-release binaries predate F1–F16; do not use them for testing or
installation). The final F20 verification review (review-5) returned **GO** on `72c4c87`:
N-1–N-3 verified/closed, R-1–R-5 and NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low
findings, only three non-blocking Info notes (received in this preparation). Stable promotion is
still gated by project-owner approval and tester coverage/sign-off (D9/D14/OPEN-2). No parallel
wipe scheduling is implemented in v4.0.1 (future enhancement).

### Post-review hardening (F1–F16, review-1)

- **Direct-boot configuration freshness and threat model (F1; D10/LOW-01):** every relevant setting
  write (`enabled`, `triggers`, `wipe_data`, Debug Mode, recast settings, trigger secret) now writes
  synchronously through to the shared plaintext device-protected (DPS) mirror before returning;
  direct-boot trigger/gate reads use the fresh mirror. No mandatory protected-storage dependency is
  added to the pre-unlock path; configuration/secret confidentiality in the mirror is an accepted
  threat-model risk (D10). Debug Mode ON or corrupt/unreadable state still fails closed (D11).
- **Debug Mode persistence and fail-closed model (F2, F3; D11):** Debug Mode writes verify commit
  results and read-back across primary/mirror/marker stores and propagate failures
  (`debug_mode_write_failed`, failed state/event, no false applied claim). An explicit
  initialization/version marker plus a separate plaintext marker distinguishes fresh installs from
  initialized-but-empty/lost, wrong-type, or unreadable stores, which fail closed ON in every build
  type; explicit stored values win, fresh release installs remain OFF, and fresh debug builds remain
  ON.
- **Remote `force_reset` non-blocking notifications and journal safety (F4, F6; D13):** after the
  durable conditional `executing` marker, reset runs immediately once; terminal local state is
  persisted before any notification. Server transitions are queued in a bounded best-effort outbox
  and drained separately (retries only re-deliver notifications and never re-invoke the wipe).
  Journal updates are conditional on expected states with row-count checks, row re-read before the
  marker, and a shared process-wide journal lock serializing reconcile and processor across engines;
  interrupted/redelivered/terminal normal-mode commands never re-execute. Direct-boot journal
  remains in-memory with the accepted at-least-once `force_reset` limitation (D13).
- **Off-main trigger execution, timeouts, and isolation (F7; D14 option A):** local triggers dispatch
  off the caller/main thread; each backend attempt has a watchdog (20 s full reset, 60 s best
  effort) and the best-effort phase has a 150 s overall budget, so hung backends cannot block later
  fallbacks and timed-out attempts are reported honestly (never accepted/confirmed). Overlapping
  same-backend attempts are skipped via the process-wide `WipeAttemptRegistry`; the process-wide
  `ResetExecutor` lock is unchanged.
- **Hidden-API exemptions and DPM binder bridges (F8):** package-scoped `Landroid/app/admin/`
  exemptions cover `DevicePolicyManager`, `IDevicePolicyManager`, and nested `$Stub`/`$Stub$Proxy`
  in both Dhizuku and Device Owner binder bridges; exemption failures are never marked applied and
  surface explicit `Unsupported`/`Failed` (provisioning keeps its structured-shell CLI fallback).
  `hiddenapibypass` stays 6.1; API 28–36 binder behavior remains a tester gate.
- **Partial outcome honesty and P2P ACK mapping (F9; MED-01/LOW-05):** `ResetResult.Partial`
  preserves completed attempts/report and blocked backend IDs when Debug Mode turns ON mid-sequence
  (zero calls at blocked boundaries). P2P sends a `partial` ACK and visible feedback for every ACK
  status including `debug_blocked`; remote persists `failed` + `best_effort_partial` with honest
  events; best-effort cleanup is never presented as a factory reset.
- **Crash-safe provisioning snapshot recovery (F10; MED-02):** a durable pending snapshot marker is
  persisted before `user_setup_complete` writes and recovered/read-back verified by the next
  provisioner flow before the idempotency check; the marker is cleared only after verified restore.
  The provisioner never deletes accounts, profiles, or packages.
- **Legacy setup helper policy (F11; D12/MED-05):** legacy P2P-screen helpers (`Remove Profile`,
  `Disable Account Packages`) remain optional, explicitly confirmed setup-only actions with manual
  Android Settings instructions and destructive warnings; a static guard proves provisioner and
  trigger/P2P-reset/remote/wipe paths never call them.
- **Manual wipe port correctness (F12; MED-06):** clears the contents of app data/cache while
  preserving roots, clears known public-directory contents, includes loose external-root files and
  other top-level entries (including `Android/`), reports truthful per-item outcomes, and implements
  API 24–28 legacy permission / API 29 `requestLegacyExternalStorage` + runtime permission /
  API 30+ All Files Access strategies behind an injectable filesystem seam tested with temp/fake
  directories.
- **Root readiness, log redaction, async status/tile (F13–F15):** root readiness reports
  `UNAVAILABLE` after bind failure/timeout/disconnect/died and resets error state on close/retry
  (non-prompting); account diagnostics log only counts/redacted identifiers (raw
  `dumpsys account list`/`dumpsys user` output is never logged); one support+tier snapshot is
  computed off the main thread and shared by Home and the Quick Settings tile with lifecycle-safe
  cancellation.
- **Verification closure and P2P ingress gate (F16):** added pure shared `P2PIngressGate` coverage
  (revoked/unpaired/unauthenticated transport, certificate pin/identity/message binding), pure
  non-prompting `ShizukuReadiness` coverage, normal-mode idempotence/redelivery confirmation, and
  documentation alignment; device/binder/storage/UI checks stay in the approved tester matrix.

### Review-2/3/4 hardening (F17–F19, F18-corr, F20-fix, F20-fix2)

- **Startup/unlock Debug Mode reconciliation and unlocked storage robustness (F17; NEW-01/NEW-07/
  NEW-08):** shared `UnlockReconciliation` startup sequence used by Application, RestartReceiver,
  and ForegroundService; a valid explicit direct-boot DPS Debug Mode value (on/off) survives unlock
  and wins over a valid credential value, while corrupt/initialized-empty/wrong-type/unreadable
  state stays fail-closed ON and is never overwritten to false. Failed reconciliation results are
  returned/logged and surfaced with differentiated UI wording (R-4). Unlocked non-Debug reads fall
  back to the fresh DPS mirror when credential storage throws; trigger parameter failures become
  controlled fail-closed parameters; non-Debug writes verify commit/read-back and surface mirror
  failures.
- **Local trigger process anchor and P2P local reset (F18; NEW-02/NEW-03):** local-trigger wipe work
  is anchored to the dedicated non-exported direct-boot-aware foreground `TriggerExecutionService`
  (`startForeground` before task, no P2P/remote dependency); broadcast/USB/JobService handoff
  completes `goAsync()`/`jobFinished` promptly; Activity triggers start the anchor and finish.
  Explicit P2P local Reset runs off-main via a lifecycle-safe runner with main-thread delivery only
  while the fragment is attached. R-2 serializes start-id registration, task submission, and idle
  `stopSelf` under one lock shared with the runner so a queued second trigger keeps the foreground
  anchor active; submit failures are handled.
- **Duplicate local triggers accepted and queued (F18-corr/D15; NEW-04 reclassified):**
  `TriggerFlightGate`/`duplicateRejected` were removed. A second recognized local trigger is
  accepted and queued sequentially on the foreground/fallback single-thread anchor and runs its own
  complete lock/reset/recast sequence after the first; a double wipe is acceptable and preferable to
  a missed wipe (D15). The process-wide `ResetExecutor` lock and `WipeAttemptRegistry` remain.
- **Timeout outcome honesty and outbox chain blocking (F19; NEW-05/NEW-06/NEW-08):** `TIMED_OUT`
  attempts are treated as possibly destructive at mid-sequence Debug Mode boundaries; partial
  results preserve report/blocked IDs and use timeout-safe wording in orchestrator, P2P ACK, and
  remote terminal/events (never "not initiated"/"not executed"/"no destructive work" after a
  timeout, including the mixed full-reset timeout + best-effort completion path N-1 and the remote
  `BestEffort` timeout event N-2 fixed in F20-fix2). Outbox transition chains for a command stop and
  are removed after fatal `Drop`, malformed entry, or exhausted `maxAttempts` so later transitions
  are never sent out of order (query-only DAO delete; no schema change). Tile status refresh cancels
  in `onStopListening`/`onDestroy`, suppresses late results, and null-checks `qsTile`.
- **Recast debounce regression fix (F20-fix R-1):** pure per-field `KeyedTextWriteDebouncer` ensures
  editing one Recast field within 250 ms cannot cancel another field's write; pause/destroy flushes
  all pending fields in order while each write remains a synchronous DPS write-through.
- **Review-4 residual fixes (F20-fix2 N-1–N-3):** timeout-aware mixed partial wording in orchestrator,
  P2P ACK, and remote event; timeout-aware remote `BestEffort` event with terminal `failed` and
  result code `best_effort` preserved; release/status docs aligned.

### Info notes received in v4.0.1 preparation (review-5, non-blocking)

- **Info-1:** release runbook test count updated to the current actual suite (507 tests / 54 suites).
- **Info-2:** local `Utils.logResetResult` partial prefix aligned to `Partial wipe outcome:
  <message>` (matching `ResetExecutor`; diagnostics only).
- **Info-3:** added a `RemoteCommandProcessorTest` regression case proving a non-timeout `BestEffort`
  result keeps `full factory reset was not initiated` wording instead of being rewritten to "not
  confirmed".

### Owner decisions (D10–D15, 2026-12-29)

- **D10:** best-effort erasure priority; DPS plaintext mirror kept fresh by write-through; no
  mandatory protected-storage dependency; LOW-01 accepted risk; protected store deferred to future
  hardening after tester validation.
- **D11:** Debug Mode remains the single global fail-closed gate (D3/requirement 6 unchanged);
  debug build vs Debug Mode distinction documented.
- **D12:** legacy P2P-screen Device Owner setup helpers retained as optional, explicit, setup-only
  exception with manual Settings instructions; provisioner/triggers never delete accounts/profiles/
  packages.
- **D13:** direct-boot in-memory remote journal accepted at-least-once limitation for `force_reset`;
  normal credential-protected mode remains exactly-once.
- **D14:** background trigger execution + per-backend watchdog/overall budget (option A) and staged
  tester program; process-per-backend isolation not adopted now.
- **D15:** duplicate local triggers accepted and queued sequentially (no dispatch rejection/
  coalescing); process-wide `ResetExecutor` lock and `WipeAttemptRegistry` remain.

### Build and Testing

- No dependency, AGP, Kotlin, Gradle, SDK, applicationId, package-name, or app-name changes;
  `minSdk 24` / `compileSdk 36` and the Milestone C dependency pins are unchanged.
- Non-destructive local gates after Info-2/Info-3: 507 JVM unit tests (54 suites, 0 failures/errors/
  skipped), 94 web tests, `assembleDebug`, and unsigned `assembleRelease` passed; generated assets
  inspected and restored. CI (Android CI + Gradle wrapper validation) is recorded in `ROADMAP.md`
  and `RELEASE.md`.
- All gates use fakes/failure injection only. No device, emulator, ADB, DPM, package-clear, TRIM, or
  wipe operation was invoked.

### Upgrade Notes and Accepted Limitations

- **App-only release:** database schema/SQL remains 3.0.0 / schema 1; no database update bundle,
  migration, or dashboard redeploy is required.
- **Signing/upgrade:** installing the signed `Wasted-v4.0.1.apk` over an existing install requires
  the same signing key; otherwise uninstall first (removes local app data/ownership/enrollment as
  applicable). The unsigned APK is build verification only and must never be distributed. The debug
  APK is signed with the Android debug certificate and cannot update a release install.
- **`v4.0.0` is historical/OUTDATED:** its pre-release binaries predate F1–F16; do not use them for
  testing or installation. `v4.0.1` is published as a **pre-release** (signed release + debug APKs
  and checksums); stable promotion still requires owner approval and tester sign-off.
- **Debug Mode defaults:** release builds start OFF (armed); debug builds start ON (blocked);
  explicit saved values win; corrupt/unreadable state fails closed ON; enabling Remote Management
  locally still forces Debug Mode ON.
- **Accepted limitations (D10/D13):** configuration/secret confidentiality in the DPS mirror is not
  a security goal against device compromise; direct-boot `force_reset` may re-execute until the
  server marks it terminal/expired (normal mode remains exactly-once).
- **Tester gate:** on-device destructive validation remains deferred to the staged tester program
  (`TESTER_GUIDE.md` / `TESTER_REPORT_TEMPLATE.md`; D9/D14/OPEN-2). Stable promotion requires
  project-owner approval and tester coverage/sign-off; v4.0.1 remains a published pre-release until
  then.
- **Not in v4.0.1:** parallel wipe scheduling/cancellation is a recorded future enhancement only
  (design pending, dedicated review/owner decision required).

## WastedFork v4.0.0 - December 28, 2026 (historical — pre-release binaries OUTDATED)

Historical release: `versionCode` 45, `versionName` 4.0.0. Its published pre-release binaries predate
the post-review hardening batches F1–F16 and are marked **OUTDATED**; do not use them for testing or
installation. Database schema and SQL release are unchanged (release 3.0.0, schema version 1): no
database update bundle or dashboard redeploy is required.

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
