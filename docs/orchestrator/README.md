# Orchestrator Documentation

Canonical, self-contained documentation for the WastedFork emergency wipe orchestrator. Everything
needed to continue the work without prior chat context is in this repository.

## Read in this order

1. [`../../AGENTS.md`](../../AGENTS.md) — operating contract, invariants, constraints, working loop.
2. [`../../ROADMAP.md`](../../ROADMAP.md) — milestones A–D, status, files, tests, completion criteria.
3. [`ARCHITECTURE.md`](ARCHITECTURE.md) — target design and behavioral contracts.
4. [`BASELINE.md`](BASELINE.md) — verified audit of upstream v3.0.0 and reference concepts.
5. [`DECISIONS.md`](DECISIONS.md) — settled decisions and open product questions.
6. [`VERIFICATION.md`](VERIFICATION.md) — commands, environment, non-destructive test matrix.
7. [`RELEASE.md`](RELEASE.md) — release 4.0.0 runbook, signing/publish checklist, tester builds.

## Source of truth

- `AGENTS.md` + `ROADMAP.md` + this directory are authoritative for orchestrator work.
- `plan.md`, `HANDOFF.md`, `docs/README.md`, `docs/architecture.md`, `docs/backend/*`, `supabase/*`
  and the existing `web/` remote dashboard are **legacy upstream artifacts** (Wasted v3.0.0
  Supabase/remote work). Read them only when a task explicitly touches that legacy functionality.
- The upstream code baseline was Wasted v3.0.0 (`6a9df0cf35d2c253700b00395205e8908ff21602`).
  Orchestrator **Milestones A–D are implemented on `mod`**; commits, CI runs, and verification
  evidence are recorded in [`../../ROADMAP.md`](../../ROADMAP.md).

## Quick orientation

- Upstream repository: <https://github.com/anonfaded/Wasted> (remote `upstream`, branch `mod`).
- Fork repository: <https://github.com/lateo-im/WastedFork> (remote `origin`, branch `mod`).
- Reference repositories (read-only, no code copying): Déchaîner
  (`aa8b45f70610dcd393b8c6b4ed5e9ddb934bc2bc`) and OwnDroid
  (`5f945cc78ca7ce3aaa355a4429429d71c649541f`). Details in [`BASELINE.md`](BASELINE.md).
- Current status: **Milestones A–D complete and CI green**; OPEN-1 resolved (debug builds default
  Debug Mode ON, release builds OFF; unreadable state fails closed). **Release 4.0.0 published as a
  pre-release** (`versionCode 45`, tag `v4.0.0`, app-only: SQL/schema unchanged at 3.0.0/schema 1);
  signed APK, checksums, and verification evidence are in [`RELEASE.md`](RELEASE.md). On-device
  destructive validation remains deferred to testers (OPEN-2).
