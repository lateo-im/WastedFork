# AGENTS.md — WastedFork Orchestrator Contract

This file is the operating contract for every agent and contributor working in this repository.
It is authoritative for this fork and overrides legacy upstream guidance.

## Mission

WastedFork turns Wasted (Modded) v3.0.0 into an **emergency wipe orchestrator**: on a recognized
trigger, attempt to erase as much user data as possible using every applicable, independent
privilege path.

- The goal is maximum erasure, not minimum action. Failure or unsupported status of one path is the
  main danger.
- Device Owner factory reset is the preferred path, but it is not a prerequisite for the others.
- Baseline code is upstream Wasted v3.0.0 at commit `6a9df0cf35d2c253700b00395205e8908ff21602`
  (`anonfaded/Wasted`, branch `mod`, tag `v3.0.0`).
- Implementation status: **Milestones A–D complete and CI green** (commits and evidence in
  [`ROADMAP.md`](ROADMAP.md)). **Release 4.0.0 is historical and marked OUTDATED** (`versionCode 45`,
  tag `v4.0.0`, published as a pre-release; its binaries predate F1–F16 and must not be used for
  testing or installation) — see [`docs/orchestrator/RELEASE.md`](docs/orchestrator/RELEASE.md).
  On-device destructive validation remains deferred to testers per
  [`docs/orchestrator/DECISIONS.md`](docs/orchestrator/DECISIONS.md) (D9/OPEN-2); the staged tester
  program is documented in [`docs/orchestrator/TESTER_GUIDE.md`](docs/orchestrator/TESTER_GUIDE.md).
- Post-review owner decisions D10–D15 (2026-12-29) are recorded in `DECISIONS.md`: threat model and
  best-effort erasure priority, direct-boot configuration freshness without a protected-storage
  dependency, unchanged Debug Mode policy, legacy Device Owner setup helpers documented as an
  optional setup-only exception, accepted direct-boot remote journal at-least-once limitation,
  background/timeout policy, the tester program, and accepted/queued duplicate local triggers
  (D15: no dispatch rejection/coalescing; double wipe is acceptable and preferable to a missed
  wipe). Automated post-review fix batches F1–F16 are complete (2026-12-29); review-2 F17–F19 +
  F18-corr, review-3 F20-fix (R-1–R-5), and review-4 F20-fix2 (N-1–N-3) are complete and verified.
  The fifth independent review (review-5, 2026-12-29) returned **GO** on `72c4c87`: N-1–N-3
  verified/closed, R-1–R-5 and NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low findings, only
  non-blocking Info-1/Info-2/Info-3 (received in the v4.0.1 preparation). **F20 is closed.**
  **Release 4.0.1 is a historical published pre-release and remains unchanged** (`versionCode 46`,
  `versionName 4.0.1`, tag `v4.0.1` at `57f8e11`; signed release + debug APKs and checksums
  attached): see `docs/orchestrator/RELEASE.md` and
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1>. Do not promote stable without owner
  approval and tester coverage/sign-off (D9/D14/OPEN-2). `v4.0.0` remains historical/OUTDATED and
  is superseded on its release page.
- Post-v4.0.1 owner request D16 (2026-12-30): environment capability verification and in-app setup
  guide core (E1, 2026-12-30), the setup guide UI (E2, 2026-12-31), review-6 fixes (F21,
  2026-12-31), and complete Italian localization (F22, 2026-12-31) are implemented and included
  in the published **WastedFork v4.1.0** pre-release (`versionCode 47`, `versionName 4.1.0`). Device Owner card first and
  visible at startup even before Shizuku is ready; Shizuku is a setup-only bridge for automatic
  provisioning, and once Wasted is Device Owner the wipe uses DPM directly on Android 14+ without
  Shizuku/Dhizuku/root. The environment check is read-only UI/guide/status only, never an aggregate
  wipe veto; D10–D16 unchanged. Independent review-6 (2026-12-31) returned **NO-GO** on `7872d61`;
  fix batch **F21** addresses R6-H1/M1/M2/L1/L2 plus Info-1..4, and F22 adds complete `values-it`
  resources (1024 keys) and keyed `AppText`/`AppTextDefaults` UI text for pure components (local
  589 JVM tests / 61 suites, 94 web tests, builds green). Independent review-7 (`evidence/review-7.md`,
  local gitignored) on `4144bb1` (F21 + F22) returned **GO** to prepare `v4.1.0`: no
  Critical/High/Medium finding; review-6 findings verified/closed; 2 non-blocking Low notes
  (Low-1 REVIEWS alignment, Low-2 IT safety prompt wording) fixed in release preparation commit
  `5713df8`; Info-1/Info-2/Info-3 documented non-blocking follow-ups. **WastedFork v4.1.0** is
  **published as a new pre-release** (annotated tag `v4.1.0` object `e15f8695...` → commit
  `5713df8096793eced7ca62135de6701dba2b4ca2`; GitHub release id `505090452`,
  <https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>; signed release + debug APKs and
  `.sha256` files attached and re-hash verified; prep CI Android `52927902588`/wrapper
  `52927902499`, tag wrapper `52929013210` all green), keeping `v4.0.1` historical and unchanged.
  The parallel wipe scheduler remains deferred to the next release (D16); the owner's next-release
  direction (external-file cleanup alongside a slow full-reset attempt, own data/cache still last)
  is recorded in `ROADMAP.md` and is not implemented.

## Threat model and priority

- The primary goal is best-effort erasure of user data on a recognized trigger using every
  applicable backend. The primary adversary is someone who wants to read or retain user data, not
  someone who tries to sabotage trigger configuration or extract the local trigger secret.
- Trigger configuration and the trigger secret in the device-protected preference mirror are not
  treated as confidential against device/forensic compromise (LOW-01 accepted risk, documented).
  The pre-unlock configuration mirror must stay fresh via write-through on every relevant write and
  must remain reliably readable; no mandatory protected/encrypted storage dependency may block
  trigger delivery or the wipe path. A protected direct-boot store is only a future hardening
  candidate after tester validation (D10).
- Debug Mode is an upstream Wasted feature retained as the single global suppression gate under
  requirement 6/D3/D11. Documentation must distinguish the debug build (debuggable, default Debug
  Mode ON for safe trigger testing) from Debug Mode (runtime safety/test switch present in all
  builds; release default OFF).

## Read order (keep context small)

1. This file.
2. [`ROADMAP.md`](ROADMAP.md) — milestones, status, evidence, completion criteria.
3. [`docs/orchestrator/ARCHITECTURE.md`](docs/orchestrator/ARCHITECTURE.md) — implemented design and
   contracts; read before changing behavior or APIs.
4. [`docs/orchestrator/VERIFICATION.md`](docs/orchestrator/VERIFICATION.md) — environment, commands,
   test rules, baseline results; read before running or adding tests.
5. [`docs/orchestrator/DECISIONS.md`](docs/orchestrator/DECISIONS.md) — settled decisions and open
   product questions.
6. [`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md) — public-safe review register,
   dispositions, and fix batches.
7. [`docs/orchestrator/BASELINE.md`](docs/orchestrator/BASELINE.md) — verified audit of the upstream
   baseline; read when touching baseline internals or reviewing provenance.

Do **not** load `plan.md`, `HANDOFF.md`, `docs/backend/*`, `docs/architecture.md`, `docs/README.md`,
or `supabase/*` unless the task explicitly concerns the legacy v3.0.0 Supabase/dashboard work. They
are archived upstream context, not active instructions for the orchestrator work.

## Non-negotiable product requirements

1. **Maximize erasure.** On a recognized trigger, every applicable backend must be attempted.
2. **Independent fallbacks.** An unsupported, failing, throwing, or hanging backend must never
   prevent the remaining applicable backends from being attempted. No aggregate pre-check may veto
   individual backends.
3. **Device Owner preferred, never required.** The Device Owner factory-reset path is attempted
   first when available. All other fallback paths stay available and continue if it is unsupported
   or fails.
4. **No trigger coupling.** Local triggers must not construct, start, or consult P2P, pairing,
   channel authentication, remote networking, enrollment, or server state.
5. **No mandatory local confirmation.** After a command is recognized, P2P and remote commands
   execute without a local confirmation dialog. Server acknowledgements, P2P ACKs, notifications,
   and remote state transitions are best-effort and must never gate or undo the local wipe attempt.
6. **Debug Mode is the only global suppression gate.** ON or corrupt/unreadable state means zero
   destructive calls, re-read at the final boundary. When unset, the default is build-type based:
   debug builds ON (wipe paths blocked), release builds OFF. An explicit stored value always wins.
   Do not change these defaults or the fail-closed read behavior silently.
7. **Outcome honesty.** Report full factory reset accepted separately from best-effort/partial
   wipe or failure. Never present best-effort cleanup as a factory reset.
8. **Best-effort erasure priority.** Outside Debug Mode, no optional storage-protection or
   confidentiality hardening may veto trigger delivery or a wipe attempt. The device-protected
   pre-unlock configuration mirror must stay fresh and reliably readable; its configuration/secret
   confidentiality is not a security goal against device compromise (D10).

## Safety, scope, and repository constraints

- **No destructive testing in normal work.** Never run `adb`, emulators, physical-device flows,
  `dpm`, `pm clear`, `settings put`, `sm fstrim`, reboot/recovery, `wipeData`, `wipeDevice`, or any
  other destructive operation against a real or emulated device while implementing/testing JVM
  logic. Use fakes and failure injection in JVM tests. Any on-device destructive test needs
  separate explicit approval and sacrificial hardware (see `VERIFICATION.md`).
- **Reference repositories are read-only design references.** Do not copy code from Déchaîner or
  OwnDroid. Reimplement concepts in Wasted's architecture and style; keep this repository
  GPL-3.0. Exact reference commits and licenses are in `BASELINE.md`.
- **No dependency or build-stack upgrades.** Do not update AGP, Kotlin, Gradle, compile/target/min
  SDK, or existing dependencies. Milestone C is the only place new dependencies are allowed, limited
  to the privilege backends listed in `ROADMAP.md` and compatible with `minSdk 24` / `compileSdk 36`.
- **Do not change** `applicationId`, package name, app name, or existing user-facing features.
- **Do not configure** Supabase, dashboard hosting, or any external service. Do not commit secrets,
  keystores, local SDK paths, or device data.
- **Git hygiene.** Work on `mod` (or a short-lived branch merged back to it). Do not push to
  `upstream` (`anonfaded/Wasted`). Do not force-push or rewrite history. Commit only after checks
  pass or with an honest note about environment blockers.
- Stay inside the active milestone/slice. Record notable decisions or blockers in `DECISIONS.md`
  instead of silently pivoting.

## Architecture at a glance

```text
local triggers ─┐
P2P RESET_COMMAND (after paired/auth gate) ─┤
remote force_reset (after local recognition) ─┤
                                              ▼
                         ResetExecutor (facade: debug gate, single-flight)
                                              ▼
                         WipeOrchestrator ── attempts in order:
                           1. full-reset backends: Device Owner/org-owned, legacy admin (<34), Dhizuku
                           2. best-effort backends: root, ADB/Shizuku, manual cleanup (own data last)
```

Rules (details and contracts in `ARCHITECTURE.md`):

- `ResetExecutor` stays the single entry point for triggers. `WipeOrchestrator` executes ordered
  `WipeBackend` attempts; each backend self-checks and returns a structured outcome. Backends are
  constructed before execution starts.
- A full-reset backend returning `ACCEPTED` ends the sequence. Otherwise all best-effort backends
  are attempted, continuing after failures. Manual cleanup (including own app data) is always last.
- The process-wide `ResetExecutor` single-flight lock stays (genuinely simultaneous orchestrations),
  and `WipeAttemptRegistry` skips overlapping same-backend attempts (D14). Duplicate local triggers
  are not rejected or coalesced at dispatch: a second recognized local trigger is accepted and
  queued/run sequentially after the first (D15). Locking the screen is isolated from the wipe
  attempt; a lock failure must not skip the wipe.
- Provisioning (`DeviceOwnerProvisioner`) and privilege setup UI are explicit user actions, never
  part of the trigger path, and never prompt during a wipe. The provisioner never deletes
  accounts/profiles/packages; legacy P2P-screen setup helpers (`Remove Profile`, `Disable Account
  Packages`) remain optional, explicitly confirmed setup-only actions and are documented as an
  exception with manual Android Settings instructions (D12).
- Direct boot keeps `bootPolicy.debugMode` as its fail-closed gate; its remote command journal is
  in-memory, so `force_reset` has an accepted at-least-once re-execution limitation until the
  server marks it terminal/expired. Normal credential-protected mode remains exactly-once (D13).
- Support/status queries (`getResetSupport`, `getProtectionTier`) must reflect any applicable
  backend, not only an active Device Admin.

## Working loop

1. Read only the docs needed for the task (read order above). Check `git status --short` and the
   active milestone in `ROADMAP.md`.
2. Plan the smallest vertical slice. Add or adapt fakes/ports before wiring Android-specific code.
3. Implement, keeping Kotlin style and logging consistent with the surrounding package.
4. Run the verification available in the environment (`VERIFICATION.md`). Never claim a check passed
   if it was skipped or blocked; record the exact command and error.
5. Update `ROADMAP.md` checkboxes/status with evidence (commit/test results) only for what is done.
   Update `DECISIONS.md` if a decision changed. Keep docs concise; do not duplicate content that
   already lives in another canonical doc.
6. Commit with a focused message. Report what changed, test evidence, and remaining blockers.

## Verification snapshot

- Android: JDK 17+ (Gradle wrapper 8.14.4; source/target 17), Android SDK platform 36. Tasks:
  `./gradlew testDebugUnitTest --no-daemon --console=plain` and
  `./gradlew assembleDebug --no-daemon --console=plain` (`gradlew.bat` on Windows).
- Web: Node >= 20; `cd web && node --test tests/*.test.js` (or `pnpm test`). APK asset generation
  also needs pnpm (`NODE_BIN` / `PNPM_BIN` can override executables).
- Baseline audit: web tests pass 94/94. In the local audit environment JVM tests and debug build
  were blocked by missing JDK 17+ / Android SDK; GitHub Actions Android CI on the published
  baseline (`f48ac9a`, no source changes) passed web tests, `testDebugUnitTest`, and
  `assembleDebug` (run 52305465119). Wrapper validation passed (run 52305465168).
- Current v4.0.1 local/published verification (2026-12-29): 507 JVM tests / 54 suites (0
  failures/errors/skipped), 94 web tests, `assembleDebug`, and unsigned `assembleRelease` passed;
  generated assets inspected and restored; review-5 GO closed F20; signed release APK verified with
  the expected release certificate. Release preparation commit `b058487` passed
  [Android CI run 52585823880](https://github.com/lateo-im/WastedFork/actions/runs/52585823880) and
  wrapper `52585823832`; tag commit `57f8e11` passed
  [Android CI run 52587512879](https://github.com/lateo-im/WastedFork/actions/runs/52587512879) and
  wrapper `52587512901`. Tag `v4.0.1` and GitHub pre-release published with all four assets.
- CI (`.github/workflows/android.yml`) runs web tests, JVM unit tests, `assembleDebug`, and unsigned
  `assembleRelease` on push/PR to `mod`; use a green CI run as evidence when local SDK is
  unavailable. Signing/tag/publication are release-owner steps, not CI actions.
- Current v4.1.0 preparation/publication verification (2026-12-31): E1 + E2 + F21 + F22 pass 589 JVM
  tests / 61 suites (0 failures/errors/skipped), 94 web tests, `assembleDebug`
  (`Wasted-v4.1.0-debug.apk`, 25,717,467 bytes; SHA-256
  `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`), `assembleRelease`, and
  signed `assembleSignedRelease` (`Wasted-v4.1.0.apk`, 21,443,720 bytes; SHA-256
  `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`; release certificate SHA-256
  `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`, same key as v4.0.0/v4.0.1;
  `aapt2` package `me.lucky.wasted`, versionCode 47, versionName 4.1.0; debug cert `0e52cc24...`,
  `application-debuggable`; `.sha256` files 84/90 bytes); generated assets inspected and restored.
  F22 commit `4144bb1` passed Android CI `52925093964` and wrapper `52925093981`; docs commit
  `e453484` passed Android CI `52925168430` and wrapper `52925168451`. Review-7 returned **GO** on
  `4144bb1`. Release preparation commit `5713df8096793eced7ca62135de6701dba2b4ca2`
  (`release: prepare v4.1.0`) passed Android CI `52927902588` and wrapper `52927902499`;
  annotated tag `v4.1.0` (object `e15f86952eaae837586d370fc69f079684b54d6a` → commit `5713df8`)
  passed wrapper `52929013210` (Android CI is branch-scoped to `mod`). GitHub pre-release
  [`WastedFork v4.1.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0) (id
  `505090452`, `prerelease=true`, `draft=false`) published with four assets downloaded to a temp
  directory and verified (`Wasted-v4.1.0.apk` 21,443,720 bytes SHA-256 `070eda2c...f928a980`;
  `Wasted-v4.1.0.apk.sha256` 84 bytes; `Wasted-v4.1.0-debug.apk` 25,717,467 bytes SHA-256
  `9051a925...dbccb85`; `Wasted-v4.1.0-debug.apk.sha256` 90 bytes); downloaded APKs re-verified
  with `apksigner`/`aapt2`. Documentation evidence commit `1e96d128d15ac4b3a052f724ccfa7197fa7bb7ef`
  (`docs: record v4.1.0 release publication and CI evidence`) passed Android CI `52930723626` and
  wrapper `52930723594`. `v4.0.1` remains the historical published pre-release (release id
  `502859755`, 507 JVM tests / 54 suites at publication) and was not modified; `v4.0.0` remains
  OUTDATED. Full evidence in `RELEASE.md`, `ROADMAP.md`, and `VERIFICATION.md`.
- Current environment prerequisites, test matrices, and on-device gates: `VERIFICATION.md`.
- Current release state: `v4.1.0` pre-release published 2026-12-31 (`versionCode 47`, tag `v4.1.0`
  at `5713df8`, release id `505090452`); `v4.0.1` historical pre-release unchanged; `v4.0.0`
  historical/OUTDATED; stable promotion gated by owner approval and tester coverage/sign-off
  (D9/D14/OPEN-2); parallel scheduler not implemented.

## Documentation map

| File | Purpose |
| --- | --- |
| `AGENTS.md` | This operating contract. |
| `ROADMAP.md` | Canonical milestone plan, checkboxes, status, acceptance criteria. |
| `docs/orchestrator/README.md` | Index of canonical orchestrator docs. |
| `docs/orchestrator/ARCHITECTURE.md` | Target architecture, backend contracts, sequencing, remote/P2P semantics. |
| `docs/orchestrator/BASELINE.md` | Verified baseline code map, defects, reference concepts, audit results. |
| `docs/orchestrator/DECISIONS.md` | Settled decisions and open product questions. |
| `docs/orchestrator/REVIEWS.md` | Public-safe review register, dispositions, fix-batch mapping, owner resolutions. |
| `docs/orchestrator/TESTER_GUIDE.md` | Staged tester program: safe debug-build checks and sacrificial destructive matrix. |
| `docs/orchestrator/TESTER_REPORT_TEMPLATE.md` | Required fields and redaction checklist for tester reports. |
| `docs/orchestrator/VERIFICATION.md` | Commands, environment, test matrix, definition of done. |
| `docs/orchestrator/RELEASE.md` | Release 4.1.0 runbook (pre-release published) plus signing, artifact naming, publication checklist, tester builds, and historical v4.0.1/v4.0.0 artifacts. |
| `README.md` | User-facing upstream Wasted guide plus fork-status banner. |

Legacy files (`plan.md`, `HANDOFF.md`, `docs/README.md`, `docs/architecture.md`, `docs/backend/*`,
`supabase/*`, `web/*` remote dashboard) belong to the upstream v3.0.0 Supabase work. They are kept
for provenance and only matter if a task explicitly touches that legacy functionality.

## Definition of done

A change is done only when:

- The active milestone slice's behavior and completion criteria are met.
- Non-destructive JVM tests cover the new behavior and failure paths; existing tests stay green.
- `assembleDebug` succeeds in an environment with JDK 17+ and the Android SDK (or the blocker is
  reported explicitly).
- Relevant docs (`ROADMAP.md`, `DECISIONS.md`, architecture/verification docs) are updated.
- No forbidden changes, destructive operations, copied reference code, or secret material are
  included.
