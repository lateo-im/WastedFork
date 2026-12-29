# Review Register — WastedFork

Public-safe tracking register for code review findings. It records confirmed triage outcomes,
severity, area, owner dispositions, and the fix batch owned by [`ROADMAP.md`](../../ROADMAP.md).
Owner decisions are canonical in [`DECISIONS.md`](DECISIONS.md) (D10–D14, 2026-12-29).

## Scope and method

- Triage date: 2026-12-29 (owner dispositions recorded 2026-12-29).
- Reviewed evidence: `evidence/review-1.md` (review-1).
- Code reference: code tag `v4.0.0` = `61c8f51cd7abbd38fcbf0a30e4b1c8f086080f89`; triage HEAD
  `fe78663` (docs-only delta since `v4.0.0`). Every finding was re-checked against the current
  code at HEAD.
- Method: static, non-destructive inspection only. No source changes, no devices/emulators/ADB, no
  destructive operations, no Gradle/build/test execution, no CI or artifact/checksum verification.
- **Public-safe policy:** for unresolved security-sensitive findings, this register intentionally
  omits reproduction and exploit details. Only ID, severity, area, impact class, triage/disposition
  status, and fix batch are recorded until the fix is verified.

## Status summary

| Item | Count |
| --- | --- |
| Findings in review-1 | 16 |
| Confirmed (including qualified findings) | 16 |
| Additional code finding confirmed (review §5 item 7) | 1 |
| Total findings | 17 |
| Accepted risk / accepted limitation by owner decision | 2 (`HIGH-02`, `LOW-01`) |
| Policy resolved and documentation aligned | 1 (`MED-05`) |
| Findings with fix batches remaining | 14 |
| Rejected as false positive | 0 |
| Unresolved security-sensitive findings with details withheld | 1 (`CRIT-01`) |

## Findings

| ID | Severity | Area | Triage / disposition | Public-safe summary | Batch |
| --- | --- | --- | --- | --- | --- |
| CRIT-01 | Critical | Debug Mode / local triggers / direct boot | Confirmed; fix pending (D10/D11) | Debug Mode gate can be unreliable in direct-boot / device-protected storage scenarios because the pre-unlock mirror may be stale. Fix is write-through freshness, not protected storage. Details withheld until fixed. | F1 |
| HIGH-01 | High | Remote `force_reset` | Confirmed; fix pending | Best-effort server transitions are awaited before reset; a slow/offline server can delay or block a recognized wipe. | F4 |
| HIGH-02 | High | Remote `force_reset` / direct boot / idempotence | Confirmed; accepted limitation (D13) | Direct-boot command journal is memory-only; process death, reboot, a new engine instance, or redelivery can re-execute `force_reset`. Accepted for emergency erasure and documented; normal mode remains exactly-once. | F5 (docs) |
| HIGH-03 | High | Orchestration / local triggers / reliability | Confirmed; fix pending (D14 option A) | No per-backend timeout/isolation and local wipe runs synchronously on the caller/main thread; a hung backend can block fallbacks or cause ANR. | F7 |
| HIGH-04 | High | Dhizuku / Device Owner provisioning / compatibility | Confirmed (static defect; runtime matrix pending) | Hidden-API exemptions do not cover nested binder classes correctly and are not applied to one DPM bridge; privileged binder paths may fail on Android 9+. | F8 |
| HIGH-05 | High | Debug Mode / persistence / remote | Confirmed; fix pending | Debug Mode writes are not verified; failed persistence can mark `debug_mode_on` applied while the state is not durably ON (fail-open risk). | F2 |
| MED-01 | Medium | Orchestration / outcome honesty / P2P / remote | Confirmed; fix pending | Mid-sequence `DebugBlocked` discards an already-completed best-effort outcome; ACK/remote state may report "not executed" after partial destructive work. | F9 |
| MED-02 | Medium | Device Owner provisioning | Confirmed; fix pending | Setup-state snapshot exists only in memory; process death during provisioning can leave setup state altered without recovery. | F10 |
| MED-03 | Medium | Remote `force_reset` / journal concurrency | Confirmed; fix pending | Unconditional journal state updates and separate reconcile/processor locks allow a race that can resurrect an expired/superseded command. | F6 |
| MED-04 | Medium | Debug Mode / fail-closed / persistence | Confirmed (narrowed; platform XML behavior unverified); fix pending (D11 keeps fail-closed) | Missing state vs corrupt/lost state is not distinguishable; unexpected value types fall back to the build default instead of failing closed. | F3 |
| MED-05 | Medium | P2P setup UI / documentation | Policy resolved: option B (D12); docs aligned, optional UI/test hardening pending | P2P Device Owner setup retains legacy optional Shizuku-assisted profile/package helpers; documented as an explicit setup-only exception with equivalent manual Android Settings instructions. Provisioner itself never deletes. | F11 |
| MED-06 | Medium | Manual wipe backend / compatibility / tests | Confirmed (one sub-claim corrected); fix pending | Android manual-wipe port has untested app-data directory deletion semantics, API 29 scoped-storage risk, and skips loose files in the external root. | F12 |
| LOW-01 | Low | Security / local secret storage | Accepted risk (D10) | The local trigger secret is replicated into an unencrypted device-protected preference copy. Under the owner threat model this configuration/secret confidentiality is not a security goal; documented, no protected-storage dependency. | F1 (docs/tests) |
| LOW-02 | Low | Root backend / status UI | Confirmed; fix pending | Root readiness can report `READY` after a failed bind, timeout, or service disconnect. | F13 |
| LOW-03 | Low | Logging / privacy | Confirmed; fix pending | Full account diagnostic output is written to logcat (potentially personal identifiers). | F14 |
| LOW-04 | Low | UI / performance / ANR | Confirmed; fix pending | Expensive support/tier readiness queries run on the main thread in Home and Quick Settings tile. | F15 |
| LOW-05 | Low | P2P ACK / UX | Confirmed (new, from review §5 item 7); fix pending | Incoming P2P ACK status `debug_blocked` is ignored by `P2PController`; the sender receives no feedback. | F9 |

## False-positive and precision review

No finding was discarded as a false positive. The following scope corrections were applied:

- **HIGH-04:** the prefix and missing-exemption defects are confirmed statically. The exact
  failure rate across Android 9–16 still requires device validation (D9/D14); provisioning has a
  CLI fallback, while the Dhizuku full-reset path has no equivalent CLI fallback.
- **MED-04:** malformed-XML behavior could not be verified without a device. The confirmed data
  model gaps are: an unexpected decoded type returns the build default instead of failing closed,
  and an initialized store that is lost/emptied is indistinguishable from a fresh install. Owner
  decision D11 keeps fail-closed corrupt/unreadable handling; F3 closes the gap.
- **MED-06:** the review sub-claim that unknown directories under `Android/` are uncovered is
  inaccurate: external cleanup recursively removes every top-level directory not in the known
  list, which includes `Android/`. Confirmed issues remain: `dataDir.deleteRecursively()` root
  semantics, API 29 permission/scoped-storage behavior, loose files in the external root skipped,
  and no tests for the Android port.
- **MED-05:** `DeviceOwnerProvisioner` itself never calls profile/package cleanup methods. Owner
  decision D12 keeps the legacy P2P-screen setup helpers as an optional documented exception and
  requires equivalent manual Android Settings instructions.
- **HIGH-02 (review §5 item 3):** owner decision D13 accepts and documents the in-memory
  direct-boot journal limitation; normal credential-protected mode remains exactly-once.
- **LOW-01 (D10):** accepted risk under the emergency-erasure threat model; no protected-storage
  dependency is added to the pre-unlock path. A protected-store variant is deferred to a future
  branch only after tester/hardware validation.
- **Review §5 item 4 (outbox):** confirmed; `queueTransition` has no production callers and
  best-effort force-reset transitions are not queued. Folded into HIGH-01/F4.
- **Review §5 item 7 (ACK):** confirmed as a real code gap and registered as LOW-05.
- **Review §5 item 6 (CI/APK claims):** not contradicted, but not verified in this static triage
  (no build/test/CI/artifact execution). It is a verification limitation, not a code finding.

## Confirmed verification gaps

| # | Gap at triage HEAD | Covered by |
| --- | --- | --- |
| 1 | No direct-boot/unlocked→locked/local gate/storage-mirror freshness tests. | F1, F2, F3 |
| 2 | Direct-boot journal tests missing; limitation accepted by D13. Normal-mode persistent journal/redelivery remains exactly-once and tested. | D13/F5 docs |
| 3 | No hanging-backend timeout/isolation test and no check that local triggers execute reset off the main thread. | F7 |
| 4 | `DeviceOwnerBinderBridge` has no JVM tests; Dhizuku tests use a fake API; no hidden-API binder matrix tests. | F8 |
| 5 | Debug Mode tests cover pure `resolve` and happy-path boot policy only; no commit-failure, wrong-type, corrupt-store, or real `Preferences`/Tink tests. | F2, F3 |
| 6 | No "best-effort `COMPLETED` then Debug Mode ON" outcome/mapping test. | F9 |
| 7 | No provisioning test for process death between setup-state write and restore. | F10 |
| 8 | No `expireMissingPending` vs `executing` marker race test or multi-engine test. | F6 |
| 9 | `ManualWipeBackendTest` uses only `FakePort`; no `AndroidManualWipePort` filesystem tests. | F12 |
| 10 | P2P tests cover the handler and `isPairedPeer` helper only; no full `P2PController` ingress-gate test with revoked/unpaired/unauthenticated transport cases. | F16 |
| 11 | Root/Shizuku tests cover the dispatcher/structured shell, not real libsu bind/readiness, bind timeout/disconnect, or non-prompting readiness behavior. | F13, F16 |

## Owner decisions resolved (2026-12-29)

1. **Direct-boot triggers and storage (choice 1) → D10/D11:** keep pre-unlock triggers working with
   a synchronously fresh device-protected plaintext mirror (write-through on every relevant write
   from every writer); do not add a mandatory protected-storage dependency; LOW-01 accepted risk
   and documented; protected authoritative storage deferred to a future branch with tester
   validation. Debug Mode behavior (D3/requirement 6) stays unchanged, including fail-closed
   corrupt/unreadable state; document debug build vs Debug Mode.
2. **P2P Device Owner setup helpers (choice 2) → D12:** keep the legacy optional Shizuku-assisted
   profile/package helpers as a documented setup-only exception, with explicit confirmations and
   equivalent manual Android Settings instructions. `DeviceOwnerProvisioner` stays unchanged and
   never deletes accounts/profiles/packages. Optional guided setup automation is a future
   enhancement candidate (Déchaîner's audited flow does not automate account/profile removal).
3. **Hung backends (choice 3) → D14/F7:** option A — execute local wipe off the main thread, add
   per-backend timeout/watchdog and overall best-effort budget, continue after a hung backend,
   report outcomes honestly; process-per-backend isolation not adopted now.
4. **Direct-boot remote journal (choice 4) → D13/F5:** option C — accept and explicitly document
   at-least-once direct-boot `force_reset` re-execution; normal mode remains exactly-once.
5. **Tester validation (choice 5) → D14:** active call for testers with staged guidance:
   non-destructive debug-build checks on non-sacrificial hardware (Debug Mode ON only) and
   destructive matrix on sacrificial hardware with explicit consent; report template with required
   fields and redaction rules. See [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and
   [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md).
