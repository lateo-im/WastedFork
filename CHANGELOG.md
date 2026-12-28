# Changelog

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
- Remote `force_reset`: once recognized in the local encrypted journal, Debug Mode is checked first,
  an `executing` attempt marker is persisted before the reset call, and the reset runs once without
  waiting for server transitions. Server transitions/notifications are best-effort; interrupted,
  redelivered, or terminal commands are never re-executed automatically. Direct-boot behavior uses
  the boot-policy Debug Mode gate.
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