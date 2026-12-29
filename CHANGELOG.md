# Changelog

## Unreleased — post-review fixes F1–F3 (December 29, 2026)

No app version, package, dependency, build-stack, or release artifact change; `v4.0.0` remains a
pre-release until the remaining review fix batches and tester coverage close.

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
pre-release until the remaining review fix batches and tester coverage close.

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