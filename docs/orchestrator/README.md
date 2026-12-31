# Orchestrator Documentation

Canonical, self-contained documentation for the WastedFork emergency wipe orchestrator. Everything
needed to continue the work without prior chat context is in this repository.

## Read in this order

1. [`../../AGENTS.md`](../../AGENTS.md) — operating contract, invariants, constraints, working loop.
2. [`../../ROADMAP.md`](../../ROADMAP.md) — milestones A–D, status, files, tests, completion criteria.
3. [`ARCHITECTURE.md`](ARCHITECTURE.md) — target design and behavioral contracts.
4. [`BASELINE.md`](BASELINE.md) — verified audit of upstream v3.0.0 and reference concepts.
5. [`DECISIONS.md`](DECISIONS.md) — settled decisions and open product questions.
6. [`REVIEWS.md`](REVIEWS.md) — public-safe review register, owner dispositions, fix-batch mapping.
7. [`VERIFICATION.md`](VERIFICATION.md) — commands, environment, non-destructive test matrix.
8. [`RELEASE.md`](RELEASE.md) — release 4.0.1 runbook (pre-release published), signing/publish checklist, tester builds.
9. [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md)
   — staged tester program and required report format.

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
  Debug Mode ON, release builds OFF; unreadable state fails closed). **Release 4.0.1 is published as
  a pre-release** (`versionCode 46`, `versionName 4.0.1`, tag `v4.0.1`, app-only: SQL/schema
  unchanged at 3.0.0/schema 1; signed release + debug APKs and checksums in the
  [`v4.0.1` GitHub Release](https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1)); release
  evidence is in [`RELEASE.md`](RELEASE.md). The historical `v4.0.0` pre-release (`versionCode 45`,
  tag `v4.0.0`) is marked **OUTDATED/SUPERSEDED** on GitHub (binaries predate F1–F16; do not use them
  for testing).
  Post-review triage and owner decisions D10–D15 are recorded in [`REVIEWS.md`](REVIEWS.md) and
  [`DECISIONS.md`](DECISIONS.md); automated post-review fix batches F1–F16 are complete (2026-12-29),
  and review-2 F17–F19/F18-corr, review-3 F20-fix (R-1–R-5) and review-4 F20-fix2 (N-1–N-3) are
  complete. The fifth independent verification review (review-5) returned **GO** on `72c4c87`:
  N-1–N-3 verified/closed, R-1–R-5 and NEW-01–NEW-08/D15 closed, no Critical/High/Medium/Low
  findings, only non-blocking Info-1–Info-3 (received in the v4.0.1 preparation). **F20 is closed.**
  Stable promotion remains gated by project-owner approval and tester coverage/sign-off
  (D9/D14/OPEN-2); see [`TESTER_GUIDE.md`](TESTER_GUIDE.md). No parallel wipe scheduling is
  implemented in v4.0.1 (future enhancement only).
- Post-v4.0.1 work (D16): E1 environment capability verification core (2026-12-30), E2 in-app setup
  guide UI (2026-12-31), and review-6 fixes F21 (2026-12-31) are implemented but **unreleased**.
  Review-6 returned NO-GO on `7872d61`; F21 addresses R6-H1/M1/M2/L1/L2 + Info-1..4; F22 adds a
  complete Italian localization (`values-it` + keyed `AppText` UI text for Android-free components;
  local 589 JVM tests / 61 suites, 94 web tests, builds green). Independent review/re-verification
  of E1 + E2 + F21 + F22 is pending; no version bump/tag/release. The parallel wipe scheduler
  remains deferred until that review; the owner's next-release direction (ordered full-reset
  attempts with possible external-file cleanup overlap, own data/cache last) is recorded in
  `ROADMAP.md` and is not implemented. See [`REVIEWS.md`](REVIEWS.md), [`RELEASE.md`](RELEASE.md),
  and [`VERIFICATION.md`](VERIFICATION.md).
