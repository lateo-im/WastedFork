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
  [`ROADMAP.md`](ROADMAP.md)). **Release 4.0.0 is published as a pre-release** (`versionCode 45`,
  tag `v4.0.0`, signed APK and checksums attached) — see
  [`docs/orchestrator/RELEASE.md`](docs/orchestrator/RELEASE.md).
  On-device destructive validation remains deferred to testers per
  [`docs/orchestrator/DECISIONS.md`](docs/orchestrator/DECISIONS.md) (D9/OPEN-2).

## Read order (keep context small)

1. This file.
2. [`ROADMAP.md`](ROADMAP.md) — milestones, status, evidence, completion criteria.
3. [`docs/orchestrator/ARCHITECTURE.md`](docs/orchestrator/ARCHITECTURE.md) — implemented design and
   contracts; read before changing behavior or APIs.
4. [`docs/orchestrator/VERIFICATION.md`](docs/orchestrator/VERIFICATION.md) — environment, commands,
   test rules, baseline results; read before running or adding tests.
5. [`docs/orchestrator/DECISIONS.md`](docs/orchestrator/DECISIONS.md) — settled decisions and open
   product questions.
6. [`docs/orchestrator/BASELINE.md`](docs/orchestrator/BASELINE.md) — verified audit of the upstream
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
- Single-flight duplicate suppression stays. Locking the screen is isolated from the wipe attempt;
  a lock failure must not skip the wipe.
- Provisioning (`DeviceOwnerProvisioner`) and privilege setup UI are explicit user actions, never
  part of the trigger path, and never prompt during a wipe.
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
- CI (`.github/workflows/android.yml`) runs web tests, JVM unit tests, `assembleDebug`, and unsigned
  `assembleRelease` on push/PR to `mod`; use a green CI run as evidence when local SDK is
  unavailable.
- Current environment prerequisites, test matrices, and on-device gates: `VERIFICATION.md`.

## Documentation map

| File | Purpose |
| --- | --- |
| `AGENTS.md` | This operating contract. |
| `ROADMAP.md` | Canonical milestone plan, checkboxes, status, acceptance criteria. |
| `docs/orchestrator/README.md` | Index of canonical orchestrator docs. |
| `docs/orchestrator/ARCHITECTURE.md` | Target architecture, backend contracts, sequencing, remote/P2P semantics. |
| `docs/orchestrator/BASELINE.md` | Verified baseline code map, defects, reference concepts, audit results. |
| `docs/orchestrator/DECISIONS.md` | Settled decisions and open product questions. |
| `docs/orchestrator/VERIFICATION.md` | Commands, environment, test matrix, definition of done. |
| `docs/orchestrator/RELEASE.md` | Release 4.0.0 runbook: signing, artifact naming, publication checklist, tester builds. |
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
