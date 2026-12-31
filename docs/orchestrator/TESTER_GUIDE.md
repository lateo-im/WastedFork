# Tester Guide — WastedFork Emergency Wipe

This guide defines the staged volunteer tester program decided in D14 (2026-12-29). It separates
**safe non-destructive checks on everyday hardware** from **explicitly approved destructive checks
on sacrificial hardware**. It complements the non-destructive JVM/CI gates in
[`VERIFICATION.md`](VERIFICATION.md) and the release artifacts in [`RELEASE.md`](RELEASE.md).

Use [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md) for every report.

> **v4.1.0 pre-release is published (2026-12-31):** use the [`v4.1.0` GitHub pre-release](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0)
> (release id `505090452`, tag `v4.1.0` at commit `5713df8`):
> `Wasted-v4.1.0.apk` signed release for sacrificial Track B (21,443,720 bytes; SHA-256
> `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`),
> `Wasted-v4.1.0-debug.apk` debug tester build for Track A (25,717,467 bytes; SHA-256
> `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`), and both `.sha256` files.
> `v4.1.0` (`versionCode 47`, `versionName 4.1.0`) adds the E1 environment capability verification
> core, the E2 in-app Setup guide UI, review-6 fixes F21, and complete Italian localization F22.
> Independent review-7 returned **GO** on `4144bb1` (E1+E2+F21+F22) with no Critical/High/Medium
> finding; Low-1/Low-2 fixed; Info-1..3 documented non-blocking; F21 closes the review-6 findings.
> The E1/E2 Environment capability check / setup guide and Italian localization checks below apply
> to the published `Wasted-v4.1.0-debug.apk` (the historical `Wasted-v4.0.1-debug.apk` predates
> E1/E2/F21/F22 and must not be used for those checks). The **v4.0.1 pre-release is historical and
> unchanged** (unchanged tag/assets, superseded by v4.1.0); the **v4.0.0 pre-release is
> historical/OUTDATED — do not use its APKs for testing** (those binaries predate F1–F16). Stable
> promotion remains gated by owner approval and tester coverage/sign-off (D9/D14/OPEN-2).

## Safety rules (mandatory)

1. Never disable Debug Mode on a primary/everyday device. Never use the release APK for
   non-destructive checks on a device you care about: release builds start **armed** (Debug Mode
   OFF) and can really wipe.
2. Never run destructive checks on a non-sacrificial device. A destructive check requires a
   dedicated sacrificial device, explicit owner consent, and acceptance that the device will be
   erased (including Device Owner removal requiring factory reset).
3. Use a sacrificial device with **no personal accounts, SIM, SD card, photos, or data**. Disconnect
   backups/sync accounts first.
4. Never test becoming Device Owner on a primary device: Device Owner is intentionally not
   removable without a factory reset and cannot be uninstalled normally.
5. Redact all secrets and personal data from logs, screenshots, and reports: trigger secret,
   enrollment tokens, database URLs/keys, passwords, account names/emails, phone numbers, IMEI/serial
   numbers, and private network details.
6. If a device shows unexpected behavior (wipe without a trigger, repeated wipe/bootloop, encryption
   or system errors), stop testing, record what happened, and report it privately if it looks
   security-sensitive (see README security note).

## Builds and Debug Mode

- **Debug APK (`Wasted-v4.1.0-debug.apk`, generic `Wasted-v<version>-debug.apk`)** — for
  non-destructive checks. Debug Mode defaults **ON**, so destructive calls are blocked while
  triggers, locks, recast, UI, P2P, and remote flows can still be exercised. Debug Mode remains a
  runtime switch: do not turn it OFF on a non-sacrificial device.
- **Signed release APK (`Wasted-v4.1.0.apk`, generic `Wasted-v<version>.apk`)** — the real armed
  build (Debug Mode defaults **OFF**). Use only on sacrificial hardware for approved destructive
  tests; verify `versionCode 47` / `versionName 4.1.0`, package `me.lucky.wasted`, the release
  signer certificate fingerprint (`ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`,
  same key as v4.0.0/v4.0.1), and the published SHA-256 checksum before installing.
- Debug Mode is an upstream Wasted feature retained as the single global suppression gate
  (D11/requirement 6). No build-type or Default Mode behavior change is implied by testing.

## Track A — Non-sacrificial hardware (non-destructive, debug APK, Debug Mode ON)

Run only checks that cannot destroy user data. Helpful coverage:

- **Install/upgrade/identity:** clean install or upgrade with the same signing key; confirm version,
  versionCode, package ID, APK SHA-256; launch, navigate all tabs, settings persistence across
  restart.
- **Trigger delivery with Debug Mode ON:** configure a test secret (never a real one), enable and
  exercise local triggers where safe: Quick Settings tile delay/non-wipe mode, shortcut, application
  trigger, broadcast with test secret, notification listener test notification with test secret,
  lock timer, USB attach (if available), PanicKit if installed. Verify the trigger is recognized
  and blocked by Debug Mode with no data loss (observe UI/log output; never disable Debug Mode).
- **Trigger anchor lifecycle and duplicate local triggers (F18/F18-corr, D15):** while keeping
  Debug Mode **ON**, exercise each local trigger and confirm the app stays responsive (no
  ANR/freeze): Activity/shortcut trigger closes while the dedicated foreground execution
  notification appears and the trigger is blocked; broadcast/USB/notification/tile triggers
  complete promptly without holding the receiver for a long timeout; the foreground anchor
  notification disappears after the blocked/fast action finishes. Fire the same or another local
  trigger twice in quick succession (for example two broadcasts/shortcuts): both triggers must be
  accepted and queued sequentially on the foreground anchor (no rejection/coalescing), so with
  Debug Mode ON each runs its own lock/reset-blocked/recast sequence one after the other and the
  second completes after the first; both handoffs are prompt and the anchor notification is not
  stacked. Also test the boundary where the second trigger arrives just as the first is finishing
  (R-2): the anchor notification must remain while the second runs, the second trigger must still
  run its own full sequence, and the foreground service must not stop between the two. Leave/rotate
  or navigate away from the P2P tab during the explicit local Reset flow (Debug Mode ON) and
  confirm the UI does not freeze and no message is shown after the fragment is gone. Record
  notification visibility, UI responsiveness, both sequence timings, and any ANR/process restart in
  the report.
- **Direct boot/locked state:** configure a trigger, reboot the phone, and exercise a trigger before
  first unlock (where the trigger is available). Confirm it is blocked by Debug Mode and that no
  destructive work occurs; record whether the trigger was delivered before/after unlock. This is
  the most important safe check for the D10/D11 direct-boot behavior. Also verify that a direct-boot
  Debug Mode safety state cannot be lost at unlock (F17 startup reconciliation) and that an
  unreadable/corrupt app preference store stays fail-closed ON rather than enabling wipes.
- **UI/status/readiness:** protection card, tier/support text, Quick Settings tile availability,
  root/Shizuku/Dhizuku status displays without prompting; Debug Mode ON/OFF confirmation dialog can
  be opened and cancelled without toggling OFF.
- **Environment capability check / setup guide (E1 + E2, D16; applies to the published
  `Wasted-v4.1.0-debug.apk`, not the historical `Wasted-v4.0.1-debug.apk`):** with the v4.1.0 debug
  APK and Debug Mode **ON**, open Home and verify the **Setup guide** card is visible at startup and
  that **Device
  Owner is the first, first-class item even when Shizuku is not ready** (no hiding behind Shizuku
  readiness). Verify the guide never starts Shizuku, binds a user service, prompts for
  Shizuku/Dhizuku permission or root, or performs any wipe/provisioning action; refresh it with
  **Recheck**, on returning to Home, and after returning from Shizuku/Android Settings, and rotate
  or leave the screen while a refresh is running (no crash, no stale update after leaving).
  Compare reported values with the device: Android version/API; Wasted Device Owner/Profile
  Owner/org-owned/Device Admin; Shizuku installed/running/permission/shell-connected; Dhizuku
  installed/initialized/permission (and API < 26 unsupported); root granted and detected root
  manager; external storage permission. Verify Device Owner copy/state:
  - While not Device Owner, the card states that automatic provisioning in Wasted uses Shizuku only
    as a setup bridge (Shizuku must be running, permitted, and connected during setup) and never
    promises provisioning without Shizuku; once Wasted is Device Owner, the wipe uses
    `DevicePolicyManager` directly and works on Android 14+ without Shizuku, Dhizuku, or root.
  - If Shizuku is not ready, the Device Owner action explains the prerequisite (does not attempt
    provisioning); Shizuku download/open/grant actions still work.
  - Already Device Owner/org-owned READY shows the finality warning; another Device/Profile Owner
    or Wasted profile-owner enrollment shows UNAVAILABLE/limits with **no** provisioning action.
  - The advisory note clearly says the check is guidance/status only and never blocks a wipe;
    toggles, wipe options, and backend behavior are unchanged by the check.
  - Inactive Dhizuku is not shown as a simple no-wipe install and the copy states installing alone
    grants nothing / Wasted cannot appoint Dhizuku Device Owner; Dhizuku owner active with
    permission missing offers the explicit permission-grant setup without wipe; on Android 14+
    legacy Device Admin is `UNSUPPORTED_API` for full factory reset (never instructed to activate
    for full reset); Device Owner provisioning with unknown accounts/profiles/other owner is
    conditional and asks to verify rather than claiming no blockers; root absent shows the
    bootloader/unlock/flash wipe warning and its action is labelled "Grant Root (if already
    rooted)"; All Files Access/legacy storage permission is shown as grantable without wipe for
    partial cleanup; own-data cleanup is always ready; each path has a **Details** dialog with
    blockers/steps/warnings and non-empty truthful copy.
  - With Shizuku already ready, verify managed-profile detection on a device with a work profile
    and clean/no-owner detection on a device without owners (review-6/F21: AOSP `UserInfo` flags
    are hexadecimal; `dpm list-owners` and complete `dumpsys device_policy` output are read-only
    diagnostics). A clean device with no accounts, no managed profiles and no other owner should
    report "Can be set up without a wipe" rather than a generic "could not rule out another owner"
    when `dpm list-owners` reports `no owners`; truncated/OEM output should remain "conditional /
    unknown" conservatively. Verify P2P refresh on rapid resume/cancel does not replace a valid
    card with the error card after leaving/recreating the view.
  - Existing explicit actions still work/are reachable: Device Owner confirm dialog (finality
    warning + Check Accounts; cancel leaves state unchanged), Shizuku download/open/grant, root
    grant/recheck, Dhizuku grant/check, Files Access. Do not complete Device Owner provisioning on
    non-sacrificial hardware; verify on sacrificial hardware per Track B. Check the P2P Device
    Owner card matches the same state/copy and hides provisioning when unavailable; legacy
    optional helpers remain accessible in the P2P wizard. If Shizuku is already ready (optional on
    non-sacrificial hardware), confirm account/managed-profile/other-owner diagnostics log only
    redacted counts/state identifiers and never raw `dumpsys` output, account names, or emails.
    Record which blockers were reported as unknown (expected when Shizuku is not ready or OEM
    `dumpsys` output is not recognized).
- **Italian localization (F22, applies to the published `Wasted-v4.1.0-debug.apk`):** with the
  device language set to Italiano and Debug Mode **ON**, verify Home/toggle/labels, the Setup
  guide (Device Owner first; Shizuku-only-setup-bridge/Android-14+ wording; details/steps/warnings),
  root/Dhizuku/Files Access dialogs, P2P pairing/reset wording, Remote Management setup/status and
  notification strings are Italian and placeholders/plural values display correctly. Trigger
  blocked/local reset flows must still show honest timeout/partial/Debug Mode wording (never a
  clean "no destructive work" claim after a timed-out or possibly destructive attempt); canonical
  task/manifest labels (`nav_*`, notification channels) and untranslated technical names
  (Shizuku, Dhizuku, Device Owner, ADB, P2P, Debug Mode) may remain as designed. Compare strings
  with `app/src/main/res/values-it/strings.xml`; report untranslated/ambiguous strings without
  sharing personal data. Do not disable Debug Mode or run destructive checks on non-sacrificial
  hardware.
- **P2P pairing (no real reset):** pair/unpair two test phones if available; send settings; verify
  pairing/revocation gates (a revoked, unpaired, or unauthenticated/uncertified peer reset command
  is rejected); send a reset command between paired devices while the receiving device has Debug
  Mode **ON** and verify the blocked result/ACK path. Never use a release build or turn Debug Mode
  OFF for this check.
- **Remote Management (if configured):** enrollment/sync/status and a remote `force_reset` to a
  device with Debug Mode ON should return blocked with zero destructive work. Do not issue
  `debug_mode_off` to a non-sacrificial device.
- **Device Owner/privilege setup UI (without provisioning):** inspect setup cards/dialogs but do not
  execute final Device Owner provisioning on a non-sacrificial phone.

## Track B — Sacrificial hardware (destructive, explicit consent)

Only on dedicated hardware with no personal data, after owner approval and a documented test plan.
Record every wipe/reboot and stop if the device behaves unexpectedly.

### Minimum matrix to agree with the owner

- **Android versions:** 7–16 (API 24–36) with as much OEM coverage as available.
- **Install/update:** clean install and upgrade from v3.x/v4.0.0/v4.0.1 (same signing key) to
  v4.1.0; verify `versionName=4.1.0` / `versionCode=47`.
- **Privilege combinations:** manual-only; Device Owner (Android 14+ full reset; verify eUICC flag
  behavior when enabled); legacy Device Admin (API < 34); Dhizuku (API 26+); root; Shizuku; and
  combinations where one backend is unavailable/failing while others remain available.
- **Debug Mode:** ON blocks with zero destructive calls in both debug and release builds; OFF allows
  the armed path; corrupt/unreadable state fails closed (do not deliberately corrupt unrelated
  system storage; use app-level documented steps only).
- **Triggers:** each local trigger, paired P2P reset, remote `force_reset` (including offline/server
  transition failure cases and Debug Mode blocked cases), lock isolation and recast.
- **Outcomes:** full factory reset (`Initiated`) vs best-effort (`BestEffort`) vs `Partial`
  (best-effort completed or a timed-out possibly destructive attempt before Debug Mode blocked
  remaining backends) vs `Failed` vs `DebugBlocked`; verify P2P ACK and remote terminal state
  reflect the local outcome honestly and never report "not initiated"/"not executed"/"no
  destructive work" after a full-reset timeout, destructive work completed, or a timeout occurred.
  Include the mixed full-reset timeout + best-effort completion partial path and remote
  `BestEffort` with a timed-out full reset (N-1/N-2).
- **Remote/direct boot (D13):** direct-boot `force_reset` before first unlock; process death/reboot
  or engine restart after transitions fail may lead to re-execution (accepted at-least-once
  limitation; record occurrences and ensure no bootloop). Normal credential-protected mode must not
  re-execute interrupted/redelivered/terminal commands.
- **Device Owner provisioning:** binder vs CLI fallback paths, snapshot restore of
  `user_setup_complete`, accounts/managed-profile error messaging, and the optional legacy setup
  helpers (explicit confirmations, manual Settings alternative); before/after provisioning the
  Home setup guide and P2P card should transition from setup-needed to READY with the finality
  warning and reflect that Shizuku is no longer needed for the wipe on Android 14+.
- **Manual storage:** with/without All Files Access on API 29 and API 30+ (scoped storage), own data
  and cache last, loose files in external root and directory coverage.
- **Hidden API/binder (F8 tester gate):** Dhizuku and Device Owner binder paths on Android 9–16
  (API 28–36); confirm package-scoped hidden-API exemptions cover nested `$Stub` access, explicit
  `Unsupported`/`Failed` / CLI fallback reporting works, and record OEM differences. No device run
  was performed during implementation.
- **Robustness (F7/F18/F18-corr):** a backend hanging/blocked should not prevent later fallbacks
  (within the agreed timeout budget), timed-out attempts must never be reported
  accepted/confirmed, duplicate overlapping attempts of the same backend are skipped (the
  process-wide `ResetExecutor` lock and `WipeAttemptRegistry` remain, D14), and main thread should
  not ANR. On local triggers, confirm the dedicated foreground execution service anchors the
  destructive sequence: Activity triggers finish while the wipe continues,
  broadcast/USB/JobService handoffs do not hold the receiver/job for the whole multi-minute budget,
  and the process survives cached/background/FGS-freezer conditions without ANR or premature kill.
  Fire duplicate local triggers while one slow/blocked action is active: both must be accepted and
  queued sequentially on the anchor; the second handoff completes promptly and its own complete
  lock/reset/recast sequence runs after the first finishes (two sequential attempts; a double wipe
  is acceptable and preferable to a missed wipe per D15). Test both mid-first timing and the
  boundary where the second trigger arrives as the first finishes (R-2): the foreground anchor
  must stay active for the second trigger's complete sequence and must not stop between the two.
  Confirm the P2P screen's explicit
  local Reset runs off the main thread (UI remains responsive during a long/blocked attempt) and
  shows its result message only while the screen is still visible. Record duration, backend
  attempt outcomes, notification behavior, and any process death/ANR.
- **Provisioning interruption:** only if explicitly included in the approved plan and recoverable on
  sacrificial hardware; record setup-state outcome and recovery.

## Reporting

Use [`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md). Every report must include:

- device maker/model/codename, Android version/API, build fingerprint if available;
- app version/versionCode, build type (debug/release), commit/tag if known, APK filename and SHA-256;
- install type (clean/upgrade/from version), privilege setup and state, Debug Mode state and how it
  was set;
- test track (A non-sacrificial or B sacrificial), test area/ID, preconditions, steps, expected vs
  actual behavior, result (`PASS`/`FAIL`/`BLOCKED`/`NOT RUN`);
- observed UI messages, P2P ACK/remote command state, whether any destructive operation occurred,
  device state afterward (usable/reset/bootloop), timestamps/duration and any anomalies;
- sanitized logs/screenshots with a confirmation that secrets/personal data were removed;
- for destructive tests, explicit confirmation of consent/sacrificial hardware and what was wiped.

Reports with unresolved security details should follow the private reporting path in the README
instead of a public issue with exploit steps.

## Stable promotion

**Pre-stable gate (updated 2026-12-31):** the fifth independent review (review-5) returned **GO** on
`72c4c87`, closing the F20 verification gate for the historical v4.0.1 release. Independent
review-7 (`evidence/review-7.md`, local gitignored) returned **GO** on `4144bb1` for the
E1+E2+F21+F22 perimeter: no Critical/High/Medium finding; F21 closes the review-6 findings
(R6-H1/M1/M2/L1/L2 + Info-1/2/4; Info-3 documented); 2 non-blocking Low notes (Low-1 REVIEWS
alignment, Low-2 IT safety prompt wording) fixed in release preparation commit `5713df8`;
Info-1/Info-2/Info-3 documented non-blocking. **`v4.1.0` is the current published pre-release**
(`versionCode 47`, `versionName 4.1.0`, tag `v4.1.0` at `5713df8`, GitHub release id `505090452`;
signed release + debug APKs and `.sha256` checksums attached and re-hash verified): see
<https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0>. The historical `v4.0.1` pre-release is
**unchanged/superseded** (507 JVM tests / 54 suites at publication); the historical `v4.0.0`
pre-release is **OUTDATED — do not use its APKs for testing**. Use `v4.1.0` for the staged tester
program; the E1/E2/F22 checks above apply to `Wasted-v4.1.0-debug.apk` (not `Wasted-v4.0.1-debug.apk`).

The call for testers is active; stable promotion is not automatic. The owner decides when tester
coverage/sign-off is sufficient, or explicitly records risk acceptance. Until then `v4.1.0` remains
a pre-release (D9/D14/OPEN-2). Accepted limitations remain D10 (DPS mirror confidentiality / no
protected-storage dependency) and D13 (direct-boot `force_reset` at-least-once; normal mode
exactly-once); no parallel wipe scheduling is included in v4.1.0 (owner direction recorded in
`ROADMAP.md`: external-file cleanup alongside a slow full-reset attempt, own data/cache last;
deferred to the next release). E1+E2+F21+F22 are included in v4.1.0 and verified by review-7 GO;
D10–D16 unchanged.
