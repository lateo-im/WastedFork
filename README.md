# Wasted (Modded v4.1.0) — WastedFork

[![Android CI](https://github.com/lateo-im/WastedFork/actions/workflows/android.yml/badge.svg?branch=mod)](https://github.com/lateo-im/WastedFork/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/lateo-im/WastedFork?include_prereleases&label=release)](https://github.com/lateo-im/WastedFork/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

**Quick links:** [Releases](https://github.com/lateo-im/WastedFork/releases) · [CI workflow](https://github.com/lateo-im/WastedFork/actions/workflows/android.yml) · [Roadmap](ROADMAP.md) · [Orchestrator docs](docs/orchestrator/README.md) · [Tester guide](docs/orchestrator/TESTER_GUIDE.md) · [Changelog](CHANGELOG.md) · [Contributing](#contributing) · [Donate](#supporting-the-project-optional)

WastedFork is a fork of [Wasted (Modded)](https://github.com/anonfaded/Wasted) v3.0.0, itself a modded version of the original [Wasted](https://github.com/x13a/Wasted) by [@x13a](https://github.com/x13a). It keeps Wasted's emergency lock-and-wipe features and turns the wipe path into an independent, fallback-safe emergency orchestrator.

**Lineage:** `x13a/Wasted` → `anonfaded/Wasted` (`mod`, v3.0.0, commit `6a9df0c`) → `lateo-im/WastedFork` (`mod`, v4.0.0 historical → v4.0.1 historical pre-release → v4.1.0 pre-release).

> **Release 4.1.0 — pre-release published (2026-12-31).** The [`v4.1.0` GitHub Release](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0) (release id `505090452`, `versionCode 47`, `versionName 4.1.0`, annotated tag `v4.1.0` at commit `5713df8`) includes the **signed release APK** `Wasted-v4.1.0.apk` (armed: Debug Mode **OFF** by default — it can really wipe; 21,443,720 bytes; SHA-256 `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`; signer certificate SHA-256 `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`, same key as v4.0.0/v4.0.1), the **debug tester APK** `Wasted-v4.1.0-debug.apk` (Debug Mode **ON** by default — wipe paths blocked; 25,717,467 bytes; SHA-256 `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`), and their `.sha256` checksums (all four downloaded assets re-hash verified). `v4.1.0` adds the read-only **environment capability verification and in-app setup guide** (E1 + E2, D16: Device Owner card first and visible at startup even before Shizuku; Shizuku only as a setup bridge; once Wasted is Device Owner the wipe uses Android's `DevicePolicyManager` directly and works on Android 14+ without Shizuku, Dhizuku, or root), review-6 fixes (F21: AOSP hex managed-profile parsing, clean other-owner detection via `dpm list-owners`/complete DPM dump, P2P refresh cancellation safety, legacy component parsing, copy/docs alignment), and **complete Italian localization** (F22: 1024 keys in `values-it`, keyed `AppText`/`AppTextDefaults`, English+Italian timeout/partial outcome honesty). Independent review-7 returned **GO** on `4144bb1` (E1+E2+F21+F22) with no Critical/High/Medium finding; Low-1 (REVIEWS alignment) and Low-2 (5 IT safety strings no longer say "conferme" for "prompt") are fixed in release preparation commit `5713df8`, and Info-1/Info-2/Info-3 remain documented non-blocking follow-ups. `v4.0.1` remains an unchanged historical pre-release and `v4.0.0` remains **OUTDATED** (do not use its APKs). Database schema/SQL remains unchanged (SQL release 3.0.0, schema 1); no database update or dashboard redeploy is required. `v4.1.0` remains a pre-release until project-owner approval and tester coverage/sign-off (D9/D14/OPEN-2); no parallel wipe scheduling is included.

## Why this fork exists

In an emergency, the worst failure is not an overly aggressive wipe — it is a wipe that silently does not happen because one privilege path is unavailable, a UI dialog is waiting, or a server call failed. WastedFork is built around three rules:

1. **Maximize erasure on a recognized trigger.** Attempt every applicable path, with full factory reset first.
2. **Never let one path block another.** Unsupported, failing, throwing, or slow backends are isolated; the remaining applicable backends still run.
3. **Keep triggers independent.** Local triggers never depend on P2P, remote networking, or UI; recognized P2P and remote commands do not wait for local confirmation or a server round-trip. Debug Mode remains the single global fail-closed safety gate.
4. **Best-effort erasure over configuration secrecy.** The threat model prioritizes destroying user data on a recognized trigger over keeping trigger configuration/secret confidential against device compromise. Pre-unlock settings live in a reliably readable device-protected mirror kept fresh on every write; no protected-storage dependency may block triggers or the wipe path (D10). Debug Mode remains the only global suppression gate (requirement 6/D3/D11).

## What changed from the upstream project, and why

Compared with upstream **Wasted (Modded) v3.0.0** (`anonfaded/Wasted`, `mod` at `6a9df0c`):

| Area | What changed in WastedFork | Why |
| --- | --- | --- |
| **Wipe orchestration** | Every local, P2P, and remote trigger goes through one `ResetExecutor` / `WipeOrchestrator`. Local triggers dispatch off the main thread to a dedicated foreground execution service (promoted with `startForeground` before the work starts; receivers/USB/JobService complete their handoff promptly instead of holding `goAsync()` for the whole budget; Activities start the anchor and finish), and recognized duplicate local triggers are accepted and queued sequentially on that single-thread anchor (two complete lock/reset/recast sequences, not one, per owner decision D15); each backend has a timeout/watchdog and the best-effort phase has an overall budget, so a hung backend cannot block later ones; timed-out attempts are reported honestly (never accepted/confirmed) and duplicate overlapping attempts of the same backend are skipped. Full-reset backends are tried in order (Device Owner / org-owned profile owner, legacy Device Admin on Android 13 and below, Dhizuku); if none is accepted, every best-effort backend is tried (root, Shizuku/ADB, manual cleanup with Wasted's own data last). Results distinguish `Initiated` (full factory reset accepted) from `BestEffort`, `Partial` (best-effort work completed or an attempt timed out possibly destructively before Debug Mode blocked the remaining backends, with report and blocked backend IDs), `DebugBlocked`, `Failed`, and `NotSupported`, with per-backend reports and duplicate overlapping same-backend attempt suppression. Timed-out attempts are never reported `Initiated` and are treated as possibly destructive in outcome wording. | Upstream used one sequential chain that stopped on exceptions and aborted entirely when Device Admin was inactive. WastedFork treats failure of one path as the main danger and keeps every fallback reachable, and keeps the process anchored while long-running fallbacks execute. A duplicate local trigger is never dropped just because another is active: a double wipe is acceptable and preferable to a missed wipe (D15). |
| **Device Owner provisioning** | Structured Shizuku shell, idempotent ownership check, privileged DPM binder attempt with package-scoped hidden-API exemptions for nested `$Stub` binder classes and explicit failure reporting, version-guarded fallback to `dpm set-device-owner`, snapshot/restore of `user_setup_complete` with a durable pending-snapshot marker recovered and verified before later provisioning, and authoritative DPM verification. The provisioner never deletes accounts, managed profiles, or packages. The legacy P2P-screen setup wizard still offers optional, explicitly confirmed Shizuku-assisted `Remove Profile` / `Disable Account Packages` helpers; documentation and UI copy give equivalent manual Android Settings instructions and destructive warnings (D12). | Upstream parsed CLI text with no setup-state restore or final verification, and process death could leave setup state altered. Device Owner is the preferred full-reset path, so provisioning must be reliable and reversible without becoming a trigger dependency. Prerequisite cleanup is a separate explicit setup step, never a trigger or automatic action. |
| **Manual cleanup backend** | Clears the contents of app data/cache while preserving their root directories, includes loose files in the external root and unknown top-level entries (including `Android/`), reports per-item `CLEARED`/`EMPTY`/`MISSING`/`SKIPPED`/`FAILED` outcomes, and uses a filesystem seam tested with temporary/fake directories. API 24–28 use legacy storage permission, API 29 opts into `requestLegacyExternalStorage` with runtime permission, and API 30+ use All Files Access. | Upstream deleted app data root directories, could report partial failures as all-or-nothing, and skipped loose external-root files; Android 10 scoped storage needed an explicit strategy. |
| **Root and Dhizuku backends** | Added a root backend (libsu root service, UID 0 guard, non-prompting readiness, bounded best-effort operations) and a client-only Dhizuku backend (owner-component DPM binder with the same package-scoped hidden-API exemptions, explicit failure detail, and API-versioned `wipeDevice`/`wipeData`), plus explicit setup actions and status UI. Root readiness reports `UNAVAILABLE` after bind failure/timeout/disconnect/died and resets error state on close/retry. Shizuku readiness is non-prompting and resolves not running/missing permission/shell not connected/unavailable without requesting permission, binding, or executing a command. Neither prompts during a wipe. | More independent privilege paths mean more data erased when Device Owner is unavailable. A permission prompt during an emergency trigger would block the wipe; stale readiness could misreport a dead root transport as usable. |
| **Shizuku shell** | Structured results (exit code, stdout, stderr, timeout), argv-safe commands, awaited `sm fstrim`, per-command error tracking, and continuation after individual failures. Account setup diagnostics are logged only as counts and redacted/reduced package identifiers (raw `dumpsys account list`/`dumpsys user` output and profile names are never logged). | Fire-and-forget TRIM and swallowed `pm clear` errors made the upstream path look successful even when nothing happened; full account diagnostics in logcat could expose personal identifiers. |
| **Local triggers and tile** | Local triggers dispatch wipe work off the main thread to a dedicated foreground service anchor while preserving gates, lock-failure isolation, and recast; recognized duplicate local triggers are accepted and queued sequentially on the same single-thread anchor instead of being rejected/coalesced (D15); receivers complete `goAsync()` after handoff and Activity triggers start the anchor then finish. The Quick Settings tile and protection status reflect any available wipe backend instead of only an active Device Admin, sharing one support+tier snapshot computed off the main thread with lifecycle-cancelled refresh; the tile cancels and gates its status refresh on `onStopListening`/`onDestroy` and null-checks `qsTile` before updating. | A lock failure or slow backend must never skip the wipe or freeze the caller or be cut off by cached-process freezing; duplicate local triggers must not be silently dropped, and running a second sequential wipe is acceptable and preferable to a missed wipe (D15); capability status should not hide usable fallback paths, and expensive readiness queries on the main thread risk ANRs. |
| **P2P reset command** | From an already paired and authenticated peer, `RESET_COMMAND` executes immediately without a mandatory local confirmation dialog. The P2P screen's explicit local Reset button also runs the reset off the main thread with lifecycle-gated UI updates. `RESET_ACK` is best-effort and never gates the wipe; ACK statuses (`confirmed`, `best_effort`, `partial`, `debug_blocked`, `declined`, `failed`) all produce visible feedback, and a partial wipe or timed-out attempt is never reported as not executed/no destructive work. The ACK carries per-attempt summaries and a possibly-destructive flag so peers can distinguish a clean Debug Mode block from earlier timed-out or completed attempts. Pairing, authentication, and revocation gates are unchanged. | Upstream's optional local confirmation could leave a recognized remote wipe waiting indefinitely, and the ACK receiver ignored `debug_blocked` with no user feedback. Trust is enforced at the pairing/channel gate, not through an extra fragile dialog, and the explicit local reset must not block the UI thread. |
| **Remote `force_reset`** | In normal credential-protected mode, once recognized in the local encrypted journal, Debug Mode is checked first, an `executing` marker is persisted before calling reset once immediately, then a terminal state is saved before any notification. Server transitions are queued in a bounded best-effort outbox and drained separately (never awaited on the destructive path); outbox retries only re-deliver server transition notifications and never re-invoke the local reset; a fatal `Drop` or exhausted `maxAttempts` cancels the rest of that command's transition chain so later notifications are never sent out of order; interrupted, redelivered, or terminal commands are never re-executed. Partial/possibly-destructive (including timeout) results persist an honest terminal local state (`failed` + `best_effort_partial`) and notification, never `debug_blocked`/not executed. Direct boot keeps its Debug Mode gate; its in-memory journal has an accepted at-least-once limitation, so `force_reset` may re-execute until the server marks it terminal/expired (D13). | Upstream required successful server transitions before wiping, so a network or server failure could block an already-recognized emergency command. The local journal is the right idempotency authority; in direct boot a repeated best-effort wipe is preferable to a missed wipe and is not a bootloop. |
| **Debug Mode defaults** | Debug builds default **ON** (wipe blocked); release builds default **OFF** (armed). Explicit saved settings always win; wrong types, decode/read failures, and initialized-but-missing/corrupt state fail closed (ON) in every build (version marker plus separate plaintext marker). Writes are commit/read-back verified and write through to the DPS mirror; remote toggles report success only after confirmed persistence (`debug_mode_write_failed` otherwise). On unlock, a valid direct-boot DPS Debug Mode value (including `debug_mode_on`/`debug_mode_off`) wins over a valid credential value, while corrupt/unreadable credential state stays fail-closed ON and is never overwritten; reconciliation failures are logged, surfaced to callers/UI, and unreadable unlocked reads fall back to the fresh DPS mirror for non-Debug settings with Debug Mode fail-closed. Enabling Remote Management locally still forces Debug Mode ON. | Safe developer and tester builds without silently suppressing real emergency use in release. Fail-closed read behavior, pre-unlock freshness, direct-boot safety updates surviving unlock, and existing remote-management safety remain intact. |
| **Post-review hardening (v4.0.1, historical)** | Independent reviews 1–5 drove fix batches F1–F20-fix2: synchronous DPS write-through freshness; fail-closed initialized/corrupt Debug Mode state model; startup/unlock reconciliation; credential-store read fallback; conditional journal updates with shared reconcile/processor lock; bounded outbox with chain blocking and no out-of-order transitions; per-field Recast debounce; serialized trigger-service lifecycle; timeout-aware outcome/ACK/remote wording (including the mixed full-reset timeout + best-effort completion partial path and the remote `BestEffort` timeout event); truthful manual-wipe per-item outcomes; provisioning snapshot crash recovery; package-scoped hidden-API exemptions; root/Shizuku readiness; redacted account diagnostics; async status/tile lifecycle; shared P2P ingress gate; and review-5 Info-2/Info-3 hardening (local partial log prefix and non-timeout `BestEffort` wording regression test). | Each fix closes a verified review finding or regression (details in [`docs/orchestrator/REVIEWS.md`](docs/orchestrator/REVIEWS.md) and [`ROADMAP.md`](ROADMAP.md)). Review-5 returned **GO** on `72c4c87` with no Critical/High/Medium/Low finding; v4.0.1 was the post-review hardening release (historical, unchanged; v4.1.0 supersedes it as the new pre-release). |
| **Environment setup guide and Italian localization (v4.1.0)** | Read-only environment capability verification (E1) and Device Owner-first in-app Setup guide (E2, D16): per-path state/no-wipe possibility/blockers/warnings, non-prompting probe, Shizuku-only-as-setup-bridge and Android-14+-without-Shizuku/Dhizuku/root Device Owner wording, never an aggregate wipe veto. Review-6 fixes (F21): AOSP hexadecimal managed-profile flags, `dpm list-owners` + complete DPM dump other-owner detection, `EnvironmentGuideRefresh` P2P cancellation safety, legacy component parsing, copy/docs alignment. Complete Italian localization (F22): `values-it/strings.xml` 1024 keys with placeholder parity, keyed `AppText`/`AppTextDefaults` with Application resolver, English+Italian timeout/partial safety-keyword handling, canonical protocol/status/wire values unchanged. Review-7 GO on `4144bb1`; Low-1/2 fixed. | Users need reliable setup guidance before a parallel scheduler is considered, while keeping the check advisory-only (orchestration/trigger/backend self-checks unchanged, D16). Device Owner is the preferred full-reset path and must be usable without Shizuku/Dhizuku/root after provisioning on Android 14+. Italian users get complete UI and safety wording, and review-6/7 findings are closed. Local gates: 589 JVM tests / 61 suites, 94 web tests, `assembleDebug`, unsigned `assembleRelease`, and signed release verification (CI/publication recorded in `ROADMAP.md`/`RELEASE.md`). |
| **Docs, roadmap, CI** | Added `AGENTS.md`, `ROADMAP.md`, and `docs/orchestrator/*` (architecture, baseline audit, decisions, review register, verification, release runbook), plus CI gates for web tests, JVM tests, debug APK, and unsigned release APK. | Work should not depend on chat context: behavior, rationale, tests, and release steps stay in the repository. All implementation tests remain non-destructive. |

### Device Owner setup on the P2P screen

The primary setup guide is on **Home** (the Device Owner card is always first and visible even
before Shizuku is ready). The P2P tab contains two distinct things: **P2P pairing** between two
phones (settings sync and paired reset commands), and an aligned **Device Owner setup** card/wizard
(shown on Android 14+, also beside Dhizuku). The card uses the same read-only environment
assessment as Home; the setup wizard uses Shizuku only as a setup bridge with the structured
`DeviceOwnerProvisioner`, which never deletes accounts, managed profiles, or packages. Once Wasted
is Device Owner, the wipe works on Android 14+ without Shizuku, Dhizuku, or root.

Android still refuses Device Owner while accounts or a managed/work profile exist. You can resolve
those prerequisites manually in Android Settings (recommended):

1. Remove accounts under **Settings → Accounts** (including Google/email/work accounts).
2. Remove any work/managed profile under **Settings → Apps** or **Settings → Passwords & accounts /
   Work profile** (wording varies by OEM).
3. Reboot if the wizard still reports accounts/profile present, then retry **Set up Device Owner**.

The legacy setup wizard also offers optional Shizuku-assisted helpers when it detects those
blockers: **Fix Accounts / Disable Account Packages** (`dumpsys account list`, then
`pm disable-user --user 0 <package>`, including optional manual package entry) and **Remove Profile**
(`pm remove-user <userId>`). These run **only after explicit confirmation** in the setup UI, never
automatically, and are never called by `DeviceOwnerProvisioner`, triggers, P2P reset, or remote
commands. Be aware: **Remove Profile deletes that profile and its data**; **Disable Package** can
break that package's accounts/apps and requires a reboot. Use the manual Settings path instead if
you do not want Wasted to perform those actions.

### Environment capability verification and setup guide (E1 + E2 + F21, D16 — in v4.1.0)

The Home screen now has a read-only **Setup guide** card (E1 core: pure model/evaluator +
non-prompting Android probe; E2 UI: pure presenter, lifecycle-safe refresh, Device Owner-first
layout). It shows which backends are usable now and which can be installed/activated without
pre-formatting: Android version/API, Device Owner/Profile Owner/org-owned/Device Admin, Shizuku,
Dhizuku, root, storage access, and Device Owner blockers (unknown blocker state stays "unknown").
Each path shows a state, no-wipe possibility, summary, blockers/reasons, recommended steps,
warnings (per-path **Details** dialog), and explicit setup actions where available.

**Device Owner is the first, first-class item at startup**, even when Shizuku is not ready. The
guide states truthfully that:

- Wasted's automatic Device Owner provisioning uses Shizuku **only as a setup bridge** and requires
  Shizuku running, permitted, and connected during setup; provisioning is not promised without
  Shizuku.
- Once Wasted is Device Owner, a trigger uses Android's `DevicePolicyManager` directly and works on
  Android 14+ **without Shizuku, Dhizuku, or root** (Shizuku is not needed for the wipe).
- Device Owner is final: normal removal requires a factory reset; Device Owner/org-owned READY
  states carry that warning. Another Device/Profile Owner, a Wasted profile-owner enrollment, or
  org-owned profile owner below API 34 is shown as unavailable/unsupported with no provisioning
  action.
- Installing Dhizuku alone does not make Wasted Device Owner or grant privileges; Wasted cannot
  appoint Dhizuku as Device Owner.

Existing explicit setup flows are preserved (Device Owner confirm → Check Accounts → typed
`DeviceOwnerProvisioner` results without automatic account/profile/package cleanup, D4/D12; Shizuku
download/open/grant; root grant/recheck; Dhizuku grant/check; Files Access). The P2P Device Owner
card is aligned to the same assessment/presenter, while the optional legacy D12 setup-only helpers
stay in the P2P wizard. The check is read-only guidance/status only: it never prompts, never binds
services, never performs a wipe, and is **not an aggregate wipe veto** — toggles, wipe options, and
backend attempts are unchanged and every backend keeps its own self-check (`readiness()`/`attempt()`).

Independent review-6 (2026-12-31) returned **NO-GO** on `7872d61`; fix batch **F21** addresses its
findings: AOSP hexadecimal managed-profile flags and malformed-line `UNKNOWN`, clean AOSP other-owner
detection via read-only `dpm list-owners` plus complete DPM-dump fallback, P2P refresh using the
same `EnvironmentGuideRefresh` lifecycle seam (no swallowed cancellation/stale error card), legacy
owner component parsing, and docs/tester/release alignment. Independent review-7 subsequently
verified/closed all review-6 findings. Local gates after F21 + F22: 589 JVM tests / 61 suites, 94
web tests, `assembleDebug`, unsigned/signed `assembleRelease`. This work is included in the
published `v4.1.0` pre-release (tag `v4.1.0` at `5713df8`, release id `505090452`); the historical
`v4.0.1` pre-release remains unchanged. Parallel wipe scheduling is deferred to the next release
(D16); the owner's direction — ordered full-reset attempts with possible external-file cleanup
overlap while app own data/cache remains strictly last — is recorded in `ROADMAP.md` and is not
implemented.

### Italian localization (v4.1.0, 2026-12-31)

The app now ships a complete Italian translation in `values-it/strings.xml` (1024 keys with
placeholder parity with the default English resources), including the Setup guide, Device Owner
provisioning, wipe/status messages, P2P and Remote Management screens. Remaining hardcoded
user-visible strings were moved to resources. Pure domain components use the keyed
`AppText`/`AppTextDefaults` seam: Android resolves localized resources through the
Application-installed resolver, while JVM/test fallbacks use English defaults. Safety wording keeps
timeout/partial honesty (canonical protocol statuses/codes unchanged; localized outcome checks
cover English and Italian keywords). `LocalizationParityTest` guards key/placeholder parity, English
defaults, resolver fallback and localized misleading-reason filtering. Independent review-7
returned **GO** on `4144bb1`; its Low-2 note was fixed in release preparation commit `5713df8` by
replacing "conferme" with "richieste di autorizzazione"/"richieste" in 5 Italian safety strings
(prompt wording preserved, placeholders unchanged). Local gates: 589 JVM tests / 61 suites, 94 web
tests, builds green. Included in the published `v4.1.0` pre-release (tag `v4.1.0` at `5713df8`,
release id `505090452`); `v4.0.1` remains historical/unchanged.

**Version history:** 4.0.0 was a major bump because the wipe path, P2P reset behavior, remote Force Reset semantics, and Debug Mode defaults (especially release builds starting armed) are behavior changes that existing users and testers should review before upgrading. **4.0.1** is the post-review hardening patch on top of 4.0.0 (app-only; no SQL/schema change; historical). **4.1.0** adds the environment capability verification/setup guide, review-6 fixes, and complete Italian localization (app-only; no SQL/schema change). The original Wasted feature set remains available.

### Upgrade notes at a glance

- **Release builds start with Debug Mode OFF** (armed); debug builds start with it ON (blocked). Check the Debug Mode switch after updating if you want wipes blocked.
- **Tester builds:** use the published `v4.1.0` pre-release ([`v4.1.0` GitHub Release](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0): `Wasted-v4.1.0.apk` armed — Debug Mode **OFF** by default and can really wipe; sacrificial hardware only — and `Wasted-v4.1.0-debug.apk` with Debug Mode **ON** so wipe paths are blocked for trigger/UI/provisioning/setup-guide/P2P/remote/Italian-locale testing; verify the published SHA-256 checksums). The historical `v4.0.1` pre-release is unchanged (superseded by v4.1.0); the old `v4.0.0` APKs are **OUTDATED — do not use them for testing**. Debug Mode is a runtime switch: keep it ON if you do not want real wipes. Duplicate local triggers are accepted and queued sequentially by design (D15): a second recognized trigger does not cancel the first and runs its own lock/wipe/recast after it completes, so use Debug Mode ON for non-destructive duplicate-trigger checks. Do not treat any unsigned artifact as distributable.
- **P2P reset no longer waits for local confirmation** from a paired and authenticated peer.
- **Remote Force Reset runs from the local journal** without waiting for server transitions; transitions are queued in a bounded best-effort outbox after the local terminal state and drained separately. Outbox retries only re-deliver server transition notifications and never retry the local wipe. In normal mode it is exactly-once; in direct boot the in-memory journal accepts rare repeated `force_reset` execution until the server marks it terminal/expired (D13).
- **The same signing key is required** to update over an existing install; unsigned release artifacts are never for distribution.
- **Database/SQL and dashboard:** unchanged (SQL release 3.0.0, schema 1); no database update bundle or dashboard redeploy is required.
- **Not in v4.1.0:** parallel wipe scheduling/cancellation is a future enhancement only (owner direction 2026-12-31: ordered full-reset attempts with possible external-file cleanup overlap, own data/cache last; deferred to the next release, design/review pending, D16). The E1 environment-check core, E2 in-app setup guide UI, review-6/F21 fixes and F22 Italian localization are included in v4.1.0 (review-7 GO on `4144bb1`; Low-1/2 fixed in `5713df8`; Info-1/2/3 documented non-blocking). `v4.1.0` is published as a pre-release (tag `v4.1.0` at `5713df8`, release id `505090452`, four assets verified); the historical `v4.0.1` pre-release is unchanged and `v4.0.0` remains OUTDATED. Accepted limitations remain D10 (DPS mirror confidentiality/no protected-storage dependency) and D13 (direct-boot `force_reset` at-least-once); tester gates remain per [`docs/orchestrator/TESTER_GUIDE.md`](docs/orchestrator/TESTER_GUIDE.md).

For the full design and verification details start with [`docs/orchestrator/README.md`](docs/orchestrator/README.md); milestone evidence is in [`ROADMAP.md`](ROADMAP.md), and release mechanics are in [`docs/orchestrator/RELEASE.md`](docs/orchestrator/RELEASE.md). Release notes: [`CHANGELOG.md`](CHANGELOG.md).

---

> [!WARNING]
> This is a modded version. For the original app, see [x13a/Wasted](https://github.com/x13a/Wasted).

Lock a device and wipe its data on emergency.

[<img 
     src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/me.lucky.wasted/)
[<img 
      src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png" 
      alt="Get it on Google Play" 
      height="80">](https://play.google.com/store/apps/details?id=me.lucky.wasted)

<img 
     src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" 
     width="30%" 
     height="30%">

You can use [PanicKit](https://guardianproject.info/code/panickit/), tile, shortcut or send a 
message with a secret code. On trigger, using 
[Device Administration API](https://developer.android.com/guide/topics/admin/device-admin), it 
locks a device and optionally runs wipe (factory reset). Or it can send a broadcast message 
instead of the wipe.

Also you can:
* fire when a device was not unlocked for X time
* fire when a USB data connection is made while a device is locked
* fire when a fake messenger app is launched
* fire when a duress password is entered (companion app: [Duress](https://github.com/x13a/Duress))

The app works in `Work Profile` too, but with limitations. Use it to install risky apps and 
`Wasted` in it. Then you can wipe this profile data with one click without wiping the whole device.

For base security take a look at: [Sentry](https://github.com/x13a/Sentry).  
Only encrypted device may guarantee that the data will not be recoverable.

Be aware that the app does not work in _safe mode_.

## Remote Management

This fork adds optional remote management through your own Supabase project. It is disabled by default and performs no network work until it is configured, enrolled, and enabled. Full backend documentation is indexed in [`docs/README.md`](docs/README.md); the six-step setup is [`docs/backend/quickstart.md`](docs/backend/quickstart.md).

### Backend setup

1. Create a free Supabase project and open **SQL Editor**.
2. Paste `supabase/setup.sql` and press **Run** once. It creates the tables, RLS policies, RPCs, grants, Realtime publication, and cleanup jobs. No CLI or Docker is required.
3. In **Authentication → Providers**, enable **Allow anonymous sign-ins** (per-device identities). Keep the **Email provider ON** for email/password sign-in, but turn **Confirm email OFF**. Then open **Authentication → Hooks → Before User Created**: turn the hook ON, set **Hook type: Postgres**, **Postgres schema: public**, select **Postgres function: `hook_single_owner_signup`**, and click **Save**. The first account becomes the owner immediately; later email/password accounts are rejected, while anonymous devices remain allowed. This prevents another person who finds the dashboard URL from creating a second owner account. In **Authentication → Rate Limits**, set anonymous sign-ins to 10/hour/IP and sign-in/sign-up to 10 per 5 minutes/IP (or verify your chosen values). CAPTCHA is optional.
4. Run `supabase/verify.sql`; every row should say PASS.
5. The app setup wizard provides the same SQL and instructions. Developers can instead use the CLI/MCP path documented in `supabase/README.md`.

The app and dashboard store only the project URL and a publishable key. Never use a secret or service-role key.

### Android setup

1. Open **Remote Management** and use **Open setup wizard** (or enter the project URL, publishable key, and dashboard URL manually); save the configuration.
2. In the dashboard, create an enrollment token (valid for the configured enrollment lifetime; default 10 minutes).
3. Enable Remote Management (this forces Debug Mode ON), enter the token, and claim it. The device appears in the dashboard after the first sync.

On Android 14+, full factory reset requires Device Owner/org-owned profile owner or Dhizuku; if no full-reset backend is available, Remote Management shows a setup hint. Remote and local resets still attempt root, Shizuku, and manual best-effort cleanup even without Device Owner. Tap **Go to Home setup** to configure Device Owner or another privilege backend.

> [!IMPORTANT]
> Making Wasted Device Owner is final for that installation. Android blocks uninstalling the app while it owns the device, and Device Owner cannot be removed from Settings. The normal way to remove ownership or uninstall Wasted is a factory reset.

### Keep remote management working after reboot

Wasted registers a boot receiver, a foreground service, a persisted JobScheduler job, and a WorkManager recovery path. Many Android manufacturers still block background auto-start until the user allows the app once. This is enforced by the phone's vendor power manager, not by Wasted.

Common locations (names vary by model and OS version):

- **Google Pixel / AOSP / Motorola / Nokia / Sony / Asus / Nothing:** normally no vendor auto-start switch is needed; leave Wasted unrestricted in battery settings if the option exists.
- **TECNO / Infinix / itel:** Phone Master → Tools → **Auto-start management** → allow Wasted; also set Wasted battery usage to unrestricted.
- **Xiaomi / Redmi / POCO:** enable **Autostart** and set battery saver to **No restrictions**.
- **Samsung:** remove Wasted from **Sleeping apps / Deep sleeping apps**; set battery to **Unrestricted**.
- **OPPO / Realme / OnePlus:** enable **Auto Launch** and unrestricted background activity.
- **Vivo / iQOO:** enable **Autostart** and allow high background power usage.
- **Huawei / Honor:** App launch → manage Wasted manually; allow background activity.

After allowing it, reboot the phone and do **not** open Wasted. The foreground notification should appear and the dashboard's last-contact time should update within about a minute. If it does not, the vendor auto-start rule is still blocking the app.

### Hosting the dashboard

The dashboard package is generated **by the app**, already configured with your own Supabase project URL and publishable key. There is no file editing and no dashboard server: the page talks directly to your Supabase project over HTTPS/WSS.

1. In the app: **Remote Management → Open setup wizard**.
2. Create a free Supabase project, then paste its **Project URL** and **publishable key** into the wizard.
3. In Supabase, open **SQL Editor**, run the setup SQL copied from the wizard, then under **Authentication → Providers** enable **anonymous sign-ins**, keep the **Email provider ON**, and turn **Confirm email OFF**. Enable **Authentication → Hooks → Before User Created** with Hook type **Postgres**, Postgres schema **public**, and Postgres function **`hook_single_owner_signup`**; click Save. Anonymous sign-ins give each device its own private identity; the first email/password account becomes the owner and later email accounts are rejected. If you do not want Remote Management, you can leave anonymous sign-ins off; the rest of the app and the dashboard still work, but devices cannot enroll or sync. Under **Authentication → Rate Limits**, set anonymous sign-ins to 10/hour/IP and sign-in/sign-up to 10 per 5 minutes/IP (or verify your chosen values). CAPTCHA is optional.
4. In the wizard, use **Save dashboard ZIP**. It contains `index.html`,
   `manifest.webmanifest`, `sw.js`, `icons/`, and `_headers`. The package installs as a standalone
   app and provides the offline app shell on supported browsers.
5. In Netlify, sign in and choose **Add new project → Deploy manually**, then upload the ZIP.
   Copy the project’s HTTPS URL. If the project starts private, make it public.
   No Supabase Auth URL configuration is needed for owner signup.
6. Open the hosted URL, create your account, then paste that URL into Remote Management, Save, and
   Enable. Create an enrollment token in the dashboard and claim it in the app. The account name is
   saved to Supabase and appears on every browser; change it under **Account**. The **Account** tab
   also changes your password. The sign-in email is changed from the Supabase dashboard instead
   (**Authentication → Users → Edit user**), because an email change sends confirmation mail and is
   easy to get wrong; the new address works for sign-in immediately.

To update an existing dashboard, open that **same Netlify project → project menu → Deploys**, and
upload the new ZIP there. Do not create another project; that changes the URL and requires updating
Remote Management.

### Install as an app (PWA)

After deploying the ZIP over HTTPS, the dashboard can be installed like an app:

- **Chrome/Edge (Android, Windows, macOS, desktop):** use the browser install icon or the **Install
  app** action in the header menu.
- **Safari (iOS/iPadOS 16.4+, macOS 14+):** use **Share → Add to Home Screen** or **File → Add to
  Dock**. The app icon comes from the included Apple touch icon.
- **Firefox desktop:** Firefox does not install manifest-based PWAs natively; it needs a PWA
  extension. Firefox Android adds a browser-badged home-screen shortcut rather than a standalone
  app. This is a browser limitation, not a dashboard setting.
- **Local preview:** service workers are skipped on `localhost`; append `?pwa=1` to a production
  build preview if you need to test them locally.

### Local dashboard preview

For UI work, you do not need the APK or a redeploy. Use the Vite dev server:

1. Copy `.env.example` to `.env` at the repo root and fill in `SUPABASE_URL`,
   `SUPABASE_PUBLISHABLE_KEY`, and optionally `DASHBOARD_URL=http://localhost:5173/`.
2. `cd web && pnpm install` once.
3. `pnpm dev`, then open <http://localhost:5173/>.
4. Edit `web/index.html`, `web/src/`, or `web/styles/`; Vite reloads automatically
   (HMR for JavaScript, live CSS updates, full reload for HTML).

`.env` is gitignored. The dashboard reads only those three public values; the other
`.env.example` entries are optional local reference for Supabase CLI/database work,
are not read by the app or dashboard, and can remain empty. Production ZIPs generated
by the app still contain that user's own project configuration.

### Building the APK

`./gradlew assembleSignedRelease` (or `assembleDebug` for development) requires Node.js 20+. The
signed task fails unless `keystore.properties` and the keystore exist; unsigned release APKs are
named `Wasted-v<version>-unsigned.apk`. Gradle regenerates the dashboard template,
`supabase/setup.sql`, and the release update bundles from the tracked sources before packaging, so
the APK never contains stale assets; set `NODE_BIN`/`PNPM_BIN` if Node or pnpm is not on `PATH`.
Release 4.1.0 signing, publication, and tester-build guidance is in
[`docs/orchestrator/RELEASE.md`](docs/orchestrator/RELEASE.md).
Developers can verify the linked database against the migrations with `./gradlew :app:verifyRemoteSchema`
(requires Supabase CLI, Docker, and `supabase link`).

Release updates are organized by `supabase/releases.json`: each app release lists its cumulative
migrations and schema version, and the build emits a folder per release
(`supabase/releases/<version>/`) with `setup.sql`, cumulative update bundles, `verify.sql`, a
checksummed manifest, and generated apply instructions. There is no automatic update check; release
notes name the exact bundle to run after a backup.

WastedFork 4.1.0 (like the historical 4.0.1 and 4.0.0) is an app-only release: the database schema
and SQL release remain 3.0.0 (schema 1), so no database update bundle or dashboard redeploy is
required.

No CORS setup or build step is needed at the host. Updating the dashboard means uploading the new
ZIP to the same Netlify project through **Deploys**; do not replace only `index.html` or create a
new site.

The publishable key is public by design and safe to expose. Never embed a secret/service-role key or the database password. The generated package contains no secret. Anyone who can open the hosted page can attempt to sign up, but only the first owner can initialize the dashboard; extra Auth users cannot access account data.

* Sign In and Create Account are explicit; a failed sign-in never creates an account. Signup is direct, the first account becomes the owner, and the Before User Created hook rejects later email accounts while allowing anonymous devices.
* The account name is stored in Supabase auth metadata at signup and saved to `public.accounts` on first sign-in. It appears on every browser and can be edited under **Account**. Browser storage is not used.
* The page ships a restrictive CSP meta policy (`default-src 'none'`, Supabase-only connections, inline scripts/styles) and `no-referrer`. Meta policies cannot set `frame-ancestors`; production hosting must send `frame-ancestors 'none'` (or `X-Frame-Options: DENY`) via response headers. Use the app's deployable ZIP (`index.html` + `manifest.webmanifest` + `sw.js` + `icons/` + `_headers`) on a header-capable host, or configure the headers there. The page also has a frame-busting fallback.

### Behavior and limits

* Device cards show reported state; Realtime only triggers a refetch and never executes payloads directly. The app uses one process-wide Supabase client/session so the foreground service, worker, and UI cannot race refresh-token rotation. A device counts as "Active" when it contacted the server within the fixed 150-second dashboard window; timers are extrapolated locally.
* Lock trigger / Lock delay / USB Trigger have global defaults plus optional per-device overrides, both revision-protected. The dashboard and app resolve effective values from the server; a device override wins until cleared with “Inherit global”. A local phone change is reported as the device value and does not rewrite either target. Wipe data remains a phone-local setting; it is not a remote setting. When the local flag is ON, a completed Lock trigger starts the reset; Force Reset still runs its own explicit reset.
* Device cards show reported battery percentage and charging state, plus whether the latest global/device settings revisions are current or pending. App and Android versions come directly from the phone; inactive devices show their last-known battery as stale rather than as live data. Each card can be folded and its ID hidden; both choices persist in the browser. Private device notes are stored owner-only in Supabase, never sent to the phone.
* When the countdown completes, Wasted fires the Lock trigger: it locks the phone; if Wipe data is on, it starts the orchestrated reset, subject to Debug Mode. Lock failure never skips the wipe or recast. Reset Timer restarts the active countdown; it does nothing while the phone is unlocked or the Lock trigger is OFF. Lock Devices targets only the devices you select (or all enrolled devices) and locks the screen only, requires two confirmations, and waits for the configured offline time (default 5 minutes) if a device is offline. Force Reset sends a reset command to the selected targets (typed confirmation in the dashboard). In normal credential-protected mode, once a `force_reset` command is recognized in the device's local encrypted journal, Debug Mode is checked first; if OFF, Wasted re-reads the row and persists an `executing` marker conditionally before calling reset once immediately, then persists a non-retryable local terminal state before any notification. Server transitions are queued in a bounded best-effort outbox and drained separately, so they never block or alter the local attempt; outbox retries only re-deliver server notifications and never re-invoke the local reset; interrupted, redelivered, or already-terminal commands are never re-executed automatically. In direct boot (before first unlock) the journal is in-memory, so `force_reset` may re-execute until the server marks it terminal/expired (accepted at-least-once limitation, D13).
* Force Reset is reachable from three places that queue the identical command: **Controls → Targeted actions** (selected devices or all), a **Reset every device** block at the top of the **Devices** tab (all enrolled devices), and a **Reset** button on each device card (that one device). All three use the same typed `RESET` confirmation, the same expiry, and the same Debug Mode gate; only the entry point and the target scope differ. The **Reset every device** block can be hidden from the header menu (**Dashboard → Reset every device banner**, on by default); that switch is a per-browser display preference stored in `localStorage` and never changes what a device can do.
* Debug Mode starts ON in debug builds and OFF in release builds; enabling Remote Management locally forces it ON. When ON it blocks destructive remote commands. The dashboard asks for confirmation in both directions; the device applies remote toggles without a local dialog. Turning it OFF waits for the configured offline time (default 10 minutes) if the device stays offline, and supersedes any pending Force Reset.
* Local notifications (on by default, `remote_events` channel) cover settings applied, Reset Timer, Force Reset, blocked or failed commands, the first sync, and sync restored after a reconnect. Repeated notices replace each other instead of stacking, and ordinary 60-second heartbeats stay silent.
* The header menu offers **System**, **Light**, and **Dark** appearance. The choice is stored per browser and applies immediately; System follows the operating system preference.
* The section tabs sit in a sticky bar that docks directly under the header: a vertical sidebar on wide screens, a full-width bar with centred tabs on narrow ones. Its top corners square off while docked so it reads as part of the header rather than a floating card.
* Device cards support search by name or ID, Active/Inactive/Debug/Low battery/With notes filters, sorting (including enrollment date), and a persisted Cards/List layout. Each card shows its enrollment date and last-contact time.
* Delivery is not push: an online device syncs over Realtime, otherwise at the next 60-second heartbeat or WorkManager recovery run. Command and enrollment limits are configurable under **Controls → Command & enrollment limits**; defaults are Reset Timer 24 hours, Force Reset and Debug Mode OFF 10 minutes, Lock 5 minutes, Debug Mode ON 24 hours, and enrollment 10 minutes. Changes apply to new commands and tokens only.
* Free-plan guardrails: the dashboard subscribes to status for live updates, polls only visible tabs as a fallback, fetches one latest command per device, and keeps command history/action rows for 180 days. Stale enrollment tokens are removed after 30 days. The measured real-time envelope is in [`docs/backend/capacity.md`](docs/backend/capacity.md).
* Sign-in persists in browser storage and auto-refreshes; refresh tokens do not expire by default. Sign out asks for confirmation and ends only the current browser session, so other devices stay signed in. Signing out of the dashboard does not stop device sync; existing settings, timers, and queued commands remain on the backend.
* The always-visible header menu shows the configured Supabase Project URL, publishable key, and the real hosted Dashboard URL with copy buttons. The first two come from the generated page config; the Dashboard URL is derived from the hosted address (or an optional local-preview value). Viewing or copying them makes no network request.

### Troubleshooting and rollback

* "Device is not enrolled" — claim a fresh token after enabling Remote Management.
* Access-denied or RLS errors — confirm the owner is a normal (non-anonymous) account and the device still belongs to it.
* Reset enrollment clears the device session and encrypted journal, rotates the installation ID, and disables Remote Management. Local settings, timers, Device Admin, and P2P are untouched.

### Design system

The dashboard uses shadcn-compatible semantic CSS tokens (background, card, primary, muted, destructive, border, input, ring, radius, and shadows) without React, Radix, Tailwind, or a component runtime. It keeps the mono dossier labels and restrained red accents as a hybrid skin. System/Light/Dark themes use the same token contract, so a future shadcn theme can be mapped to the existing `[data-theme]` scopes without rewriting markup or behavior.

## Broadcast

* action: `me.lucky.wasted.action.TRIGGER`
* receiver: `me.lucky.wasted/.TriggerReceiver`
* also you have to send a secret code from Wasted with the key: `code`

## Permissions

* DEVICE_ADMIN - lock and optionally wipe a device
* FOREGROUND_SERVICE - receive lock and USB state events
* RECEIVE_BOOT_COMPLETED - persist lock job and foreground service across reboots

## Localization

[<img 
     height="51" 
     src="https://badges.crowdin.net/badge/dark/crowdin-on-light@2x.png" 
     alt="Crowdin">](https://crwd.in/me-lucky-wasted)

## Contributing

Contributions are welcome: testing on real devices, clear bug reports, focused pull requests, and
documentation fixes all help. WastedFork is a safety-critical, GPL-3.0 project, so please read the
short rules below before opening an issue or pull request.

### Testing on a device (testers)

Device testing is volunteer-driven; the staged call for testers is defined in
[`docs/orchestrator/TESTER_GUIDE.md`](docs/orchestrator/TESTER_GUIDE.md), with a required report
format in [`docs/orchestrator/TESTER_REPORT_TEMPLATE.md`](docs/orchestrator/TESTER_REPORT_TEMPLATE.md).
Destructive on-device testing is never required for CI or for a contribution. Pick the build and
track that matches the risk:

- **Track A — non-sacrificial hardware, debug APK (`Wasted-v<version>-debug.apk`), Debug Mode ON
  only.** Debug builds start with Debug Mode **ON**, so wipe paths are blocked while triggers (tile,
  shortcut, broadcast, application, lock, USB, PanicKit), lock/recast, UI, P2P pairing, and remote
  sync/command-blocked flows can be exercised. Keep Debug Mode ON. It is a runtime switch that can
  be disabled with a danger confirmation: the debug build is **not** a hard wipe lock. Do not
  perform final Device Owner provisioning on a primary device (Device Owner is intentionally not
  removable without a factory reset).
- **Track B — sacrificial hardware, signed release APK (`Wasted-v<version>.apk`) or approved
  destructive debug checks.** Release builds start with Debug Mode **OFF** by default and can really
  wipe. Use only on dedicated sacrificial hardware with no personal data/accounts/SIM, explicit
  owner consent, and a documented test plan; never on a primary device or in CI.
- **Verify downloads:** install only from the official GitHub Releases page and compare the
  SHA-256 checksum (and signer certificate fingerprint for release builds) published with the
  release. The debug APK is signed with the Android debug certificate and cannot update a release
  install.
- **Updating:** installing a release APK over an existing Wasted/WastedFork install requires the
  same signing key; otherwise uninstall first (which removes local app data and
  ownership/enrollment state as applicable).
- **What to report:** use the template. At minimum: device model, Android version/API level, app
  version/build type/APK checksum, privilege setup (Device Owner, Device Admin, Shizuku, root,
  Dhizuku, manual-only), trigger or flow tested, expected vs actual behavior, result, sanitized logs
  or screenshots. Never include trigger secrets, keystores, passwords, enrollment tokens, private
  keys, account credentials, or personal data.
- **Useful test matrix:** Android 7–16 (API 24–36); clean install and update with the same signing
  key; combinations of Device Owner, legacy Device Admin, Dhizuku, root, Shizuku, and manual-only;
  local triggers, paired P2P reset, remote `force_reset` (including offline/server-error cases and
  direct-boot repeated-execution behavior), Debug Mode blocking, and Device Owner
  provisioning/restore.

### Reporting issues and requesting features

- Search existing issues first and open **one issue per bug or feature request**.
- Bug reports: include the information listed under “What to report” above, plus clear reproduction
  steps and the affected trigger, backend, or component.
- Feature requests: describe the problem and use case, and how it interacts with the non-negotiable
  rules in [`AGENTS.md`](AGENTS.md) (independent fallbacks, trigger independence, Debug Mode,
  no mandatory local confirmation).
- **Security-sensitive reports** (wipe bypass, P2P/channel authentication flaw, remote-control
  auth/RLS flaw, secret exposure): do not open a public issue with exploit details. Use the
  repository’s private vulnerability reporting under **Security** if available, or contact the
  maintainer privately first.

### Pull requests

- Read [`AGENTS.md`](AGENTS.md) (operating contract), [`ROADMAP.md`](ROADMAP.md), and the relevant
  documents in [`docs/orchestrator/`](docs/orchestrator/README.md) before changing behavior. For
  large or architectural changes, open an issue first so the approach can be agreed.
- Branch from `mod`, keep each PR focused, and avoid mixing unrelated refactors with behavior
  changes.
- Preserve the project invariants: independent backend attempts; honest `Initiated` vs
  `BestEffort` outcomes; Debug Mode fail-closed reads and build-type defaults; no trigger coupling
  to P2P/remote/UI and no mandatory local confirmation; no dependency/build-stack upgrades; keep
  `me.lucky.wasted`, `minSdk 24`, and GPL-3.0. Reference projects are read-only design references:
  do not copy code from them.
- Add non-destructive JVM tests with fakes/failure injection when behavior changes. Never add or
  run real wipe, ADB, DPM, package-clear, TRIM, or device/emulator destructive flows in tests or
  CI; on-device checks follow the tester guidance above.
- Run the checks locally when your environment has JDK 17+ and the Android SDK 36 (otherwise rely on
  CI): `./gradlew testDebugUnitTest --no-daemon --console=plain`,
  `./gradlew assembleDebug --no-daemon --console=plain`,
  `./gradlew assembleRelease --no-daemon --console=plain`, and `pnpm test` in `web/`. Full details:
  [`docs/orchestrator/VERIFICATION.md`](docs/orchestrator/VERIFICATION.md).
- Update `ROADMAP.md`, `DECISIONS.md`, and the relevant docs when you change behavior or make a
  decision. Leave version bumps, `CHANGELOG.md` entries, release tags, and generated SQL/release
  assets to release preparation unless the change is specifically release prep.
- Never commit `keystore.properties`, keystores, passwords, tokens, local SDK paths, or personal
  data. Make sure `git status` does not include generated build artifacts or incidental regenerated
  assets.
- By submitting a pull request you agree that your contribution is licensed under GPL-3.0. CI must
  be green before merge.

### Supporting the project (optional)

WastedFork is free software and every feature stays available without donations. If you find it
useful, you can support development through one of the official channels below; these are the only
donation details published by the project.

**Ko-fi (card/PayPal, one-time or monthly):** <https://ko-fi.com/lateoim>

**Bitcoin (BTC, on-chain):**

```text
bc1q5an2eshmakhxwwdffgv2380w50lxmqqxws07mt
```

**Monero (XMR, mainnet):**

```text
49DGWwud4KCjFCrH1BZm4kW7MfwVLv1HjBfpF5xGATC7LgyoM6Qc2kbgH49nbvL3z2Nhwk7RxGUX35LPDYgQh1EzKwdtgT1
```

Donations are voluntary gifts, not payment for support, features, or a service level, and are not
tax-deductible unless stated otherwise. No feature is gated behind a donation. Copy the addresses or
links directly from this README and be cautious of look-alike accounts or addresses sent via DM.
Bitcoin transactions are public on-chain; Monero is designed for privacy. Thank you for supporting
the project!

## License

[![GNU GPLv3 Image](https://www.gnu.org/graphics/gplv3-127x51.png)](https://www.gnu.org/licenses/gpl-3.0.en.html)
