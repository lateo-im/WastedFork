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
8. [`RELEASE.md`](RELEASE.md) — release 4.0.0 runbook, signing/publish checklist, tester builds.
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
  Debug Mode ON, release builds OFF; unreadable state fails closed). **Release 4.0.0 published as a
  pre-release** (`versionCode 45`, tag `v4.0.0`, app-only: SQL/schema unchanged at 3.0.0/schema 1);
  signed APK, checksums, and verification evidence are in [`RELEASE.md`](RELEASE.md). Post-review
  triage and owner decisions D10–D15 are recorded in [`REVIEWS.md`](REVIEWS.md) and
  [`DECISIONS.md`](DECISIONS.md); post-review fix batches F1–F16 are complete (2026-12-29), but
  the second independent delta review (review-2) returned **NO-GO** for freezing v4.0.1. F17
  (Debug Mode startup reconciliation, unlocked storage robustness, NEW-08 storage/tests), F18
  (NEW-02 foreground-service trigger anchor, NEW-03 P2P local reset off-main), F18-corr (D15:
  duplicate local triggers accepted and queued sequentially; NEW-04 reclassified — not a defect) and
  F19 (NEW-06 timeout outcome honesty, NEW-05 outbox chain blocking, remaining NEW-08 tile
  lifecycle/tests) are complete (2026-12-29). The third independent verification review (review-3)
  returned **NO-GO** with residual findings R-1–R-5; **F20-fix** (Recast per-field debounce,
  trigger-service start/submit/idle-stop serialization, P2P partial timeout ACK wording,
  reconciliation warning wording, architecture wording) is complete (2026-12-29). The fourth
  independent verification review (review-4) verified R-1/R-2/R-4/R-5 but returned **NO-GO** with
  residuals N-1/N-2 (timeout outcome wording) and documentation note N-3, all fixed in **F20-fix2**
  (2026-12-29); F20 independent re-verification remains pending (R-3/NEW-06 partial until then).
  The `v4.0.0`
  pre-release is marked **OUTDATED** on GitHub and
  its APKs predate F1–F16; do not use them for testing. A refreshed `v4.0.1` pre-release will
  follow only after F20. Stable promotion remains gated by project-owner approval and tester
  coverage/sign-off (D9/D14/OPEN-2); see [`TESTER_GUIDE.md`](TESTER_GUIDE.md).
