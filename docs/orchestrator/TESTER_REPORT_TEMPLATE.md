# Tester Report Template — WastedFork

Copy this template into your report issue/message and fill every applicable field. Do not include
secrets or personal data (see redaction list in [`TESTER_GUIDE.md`](TESTER_GUIDE.md)).

## 1. Tester and device

- Date/time (with timezone):
- Tester name/handle (optional):
- Device maker/model/codename:
- Android version / API level:
- Build fingerprint (if available):
- OEM skin/ROM notes:

## 2. App build

- Wasted version / versionCode:
- Build type: `debug` / `release`
- Tag or commit (if known):
- APK filename:
- APK SHA-256:
- Install type: clean install / upgrade from (version) / other:

## 3. Configuration

- Test track: `A — non-sacrificial, non-destructive, debug + Debug Mode ON` / `B — sacrificial, destructive, consent confirmed`
- Privilege state: Device Owner / legacy Device Admin / Dhizuku / root / Shizuku / manual-only (list all and readiness status)
- Debug Mode state and how set: ON / OFF / blocked/unreadable; local UI / remote / default
- Storage permission (All Files Access / legacy): granted / denied / not applicable
- Remote/P2P configured: no / yes (mode; never include URLs, keys, tokens, or peer secrets)
- Sacrificial consent (Track B only): confirmed by / date / test plan reference:

## 4. Test case

- Test area/ID (trigger, P2P, remote force_reset, provisioning, manual wipe, direct boot, etc.):
- Preconditions:
- Steps performed:
- Expected behavior:
- Actual behavior:
- Result: `PASS` / `FAIL` / `BLOCKED` / `NOT RUN`
- Destructive operation occurred: `no` / `yes` — describe:
- Device state afterward: usable / factory reset / bootloop / other:

## 5. Evidence and observations

- Observed UI messages / result (`Initiated`, `BestEffort`, `Partial`, `Failed`, `DebugBlocked`, `NotSupported`):
- P2P ACK / remote command state (if applicable):
- Relevant sanitized logcat excerpt (redacted):
- Screenshots/attachments (redacted):
- Duration/timing and any timeouts/ANRs:
- Reproduced? `once` / `n times` / `not reproduced` — attempts:
- Anomalies or follow-up notes:

## 6. Privacy confirmation

- [ ] I removed trigger secrets, enrollment tokens, database URLs/keys, passwords, account
      names/emails, phone numbers, IMEI/serial numbers, private network details, and personal data.
- [ ] I confirm this test followed the track safety rules in `TESTER_GUIDE.md`.
- [ ] Security-sensitive findings were reported privately (not in this public report).
