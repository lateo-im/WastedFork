# Verification and Test Gates

All implementation checks in this repository are **non-destructive**. Do not use a real device,
emulator, ADB, `dpm`, `pm clear`, `settings put`, `sm fstrim`, reboot/recovery, or any wipe API
while implementing or testing. JVM tests use fakes/failure injection only.

## 1. Environment prerequisites

| Tool | Requirement | Why |
| --- | --- | --- |
| JDK | 17 or newer (`JAVA_HOME` set to it) | Gradle 8.14.4, AGP 8.13.2; app source/target is Java 17. Default Java 8 is too old. |
| Android SDK | Platform 36 + build tools; set `ANDROID_HOME`/`ANDROID_SDK_ROOT` or gitignored `local.properties` | Required for any Gradle Android task. Never commit `local.properties` or SDK paths. |
| Node.js | >= 20 (audit used v24.20.0) | Web tests and generated dashboard/SQL assets. `NODE_BIN` can override the binary. |
| pnpm | 12.18.0 (matches `web/packageManager`), or `PNPM_BIN` override | APK asset generation runs `pnpm install --frozen-lockfile` and web build scripts. |

The local audit environment lacked an Android SDK (and had Java 8 as default), so local Gradle
tasks were blocked there. The GitHub Actions baseline run above proves the Gradle tasks work on a
JDK 17 + Android SDK runner; use CI (or an equivalently equipped machine) to prove Android changes.

CI: `.github/workflows/android.yml` runs on pushes/PRs to `mod` (and manual dispatch) with JDK 17,
Node 24, pnpm 12.18.0, `pnpm test`, `testDebugUnitTest`, `assembleDebug`, and unsigned
`assembleRelease`. `.github/workflows/gradle-wrapper-validation.yml` validates the Gradle wrapper.
Treat CI as the verification environment when local Android SDK is unavailable; still never claim a
task passed until the corresponding CI run is green. Signing and publishing steps are release-owner
actions in [`RELEASE.md`](RELEASE.md), not CI actions.

## 2. Commands

Run from the repository root unless noted. Use `gradlew.bat` on Windows PowerShell.

```powershell
# JVM unit tests (non-destructive)
.\gradlew.bat testDebugUnitTest --no-daemon --console=plain

# Debug APK build
.\gradlew.bat assembleDebug --no-daemon --console=plain

# Unsigned release APK build (build verification only; never publish)
.\gradlew.bat assembleRelease --no-daemon --console=plain

# Signed release APK (requires local keystore.properties + keystore; see RELEASE.md)
.\gradlew.bat assembleSignedRelease --no-daemon --console=plain

# Web dashboard tests (no Android SDK needed)
Set-Location web
node --test tests/*.test.js
# or, when pnpm is installed:
pnpm test
```

Notes:

- `assembleDebug` / `assembleRelease` run `generateDashboardTemplate` (requires Node + pnpm + `web`
  deps) and `generateSetupSql`; generated assets are tracked. After building, run
  `git status --short`; do not commit incidental generated changes unless the task intentionally
  changes those sources. Release 4.1.0 (like the historical 4.0.1 and 4.0.0) is app-only: no
  generated SQL change belongs to it.
- A failed/blocked command is never reported as passing. Record the exact command and error.
- Never use `./gradlew connectedAndroidTest` or invoke app flows on a device for these milestones.

## 3. Baseline results (audit date 2026-12-28)

Audit ran on clean read-only copies of upstream `6a9df0cf35d2c253700b00395205e8908ff21602`:

| Check | Status | Evidence |
| --- | --- | --- |
| Web tests, local audit (`node --test tests/*.test.js`, Node 24.20.0) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. `pnpm` was not on PATH, so the exact script command was run directly. |
| Local audit `testDebugUnitTest` | **BLOCKED (environment)** | Java 8 default: "Dependency requires at least JVM runtime version 11". With JDK 20: "SDK location not found" (no Android SDK installed). Not a source/test failure. |
| Local audit `assembleDebug` | **BLOCKED (environment)** | Same missing Android SDK; configuration stopped before compilation. |
| GitHub Actions Android CI, run [`52305465119`](https://github.com/lateo-im/WastedFork/actions/runs/52305465119) | **PASS** | On published baseline `f48ac9a` (docs/workflows only; upstream source unchanged): web tests, `testDebugUnitTest`, `assembleDebug` all succeeded (JDK 17, Node 24, pnpm 12.18.0, Android SDK runner). |
| GitHub Actions wrapper validation, run [`52305465168`](https://github.com/lateo-im/WastedFork/actions/runs/52305465168) | **PASS** | `gradle/actions/wrapper-validation@v4` succeeded. |
| On-device checks | **NOT RUN** | Prohibited during planning/implementation; no devices/emulators/ADB used. |

## 3.1 Post-review F1–F3 local verification (2026-12-29)

Equipped local environment: JDK 17, Android SDK platform 36, Node 24; no device, emulator, ADB, or
destructive operation used. Commands were run from the repository root (web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 321 tests, 0 failures/errors/skips (37 suites), including new F1–F3 mirror/write-through, persistence-failure, and fail-closed state tests. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `8adf437` ([run `52460389338`](https://github.com/lateo-im/WastedFork/actions/runs/52460389338)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `8adf437` ([run `52460389461`](https://github.com/lateo-im/WastedFork/actions/runs/52460389461)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; tester program remains separate (D9/D14). |

## 3.2 Post-review F4–F6 local verification (2026-12-29)

Equipped local environment: JDK 17, Android SDK platform 36, Node 24; no device, emulator, ADB, or
destructive operation used. Commands were run from the repository root (web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 337 tests, 0 failures/errors/skips (38 suites), including new F4/F6 outbox, ordering, race, concurrency, multi-engine, and direct-boot DAO tests. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `e813bab` ([run `52464241854`](https://github.com/lateo-im/WastedFork/actions/runs/52464241854)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `e813bab` ([run `52464241932`](https://github.com/lateo-im/WastedFork/actions/runs/52464241932)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; tester program remains separate (D9/D14). |

## 3.3 Post-review F7–F8 local verification (2026-12-29)

Equipped local environment: JDK 17, Android SDK platform 36, Node 24; no device, emulator, ADB, or
destructive operation used. Commands were run from the repository root (web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 370 tests, 0 failures/errors/skips (41 suites), including new F7 timeout/budget/overlap/off-main tests and F8 fake nested-target prefix/reflection/exemption-failure tests. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `2fb8ec1` ([run `52467686937`](https://github.com/lateo-im/WastedFork/actions/runs/52467686937)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `2fb8ec1` ([run `52467687008`](https://github.com/lateo-im/WastedFork/actions/runs/52467687008)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; F8 API 28–36 binder matrix and F7 robustness checks remain tester gates (`TESTER_GUIDE.md`, D9/D14). |

## 3.4 Post-review F9–F12 local verification (2026-12-29)

Equipped local environment: JDK 17, Android SDK platform 36, Node 24; no device, emulator, ADB, or
destructive operation used. Commands were run from the repository root (web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 401 tests, 0 failures/errors/skips (43 suites), including new F9 partial/P2P/remote/ACK tests, F10 process-death snapshot recovery tests, F11 static helper guard, and F12 temp/fake filesystem/API branch tests. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `e064d02` ([run `52471523714`](https://github.com/lateo-im/WastedFork/actions/runs/52471523714)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `e064d02` ([run `52471523812`](https://github.com/lateo-im/WastedFork/actions/runs/52471523812)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; F12 manual storage API 29/30+ and provisioning interruption checks remain in the approved tester matrix (`TESTER_GUIDE.md`, D9/D14). |

## 3.5 Post-review F13–F15 local verification (2026-12-29)

Equipped local environment: JDK 17, Android SDK platform 36, Node 24; no device, emulator, ADB, or
destructive operation used. Commands were run from the repository root (web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 425 tests, 0 failures/errors/skips, including new F13 root bind/connection seam tests, F14 redaction/formatter/static grep tests, and F15 off-main snapshot/threading/cancellation tests. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `c8eb1b5` ([run `52476206626`](https://github.com/lateo-im/WastedFork/actions/runs/52476206626)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `c8eb1b5` ([run `52476206472`](https://github.com/lateo-im/WastedFork/actions/runs/52476206472)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; real libsu bind behavior remains device/tester scope (D9/D14). |

## 3.6 Post-review F16 local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 442 tests, 0 failures/errors/skips (48 suites), including new `P2PIngressGateTest` (10), `ShizukuReadinessTest` (6), and `ShizukuWipeBackendTest` (+1 = 15); F1–F15 gap tests re-verified. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `40426d9` ([run `52479500994`](https://github.com/lateo-im/WastedFork/actions/runs/52479500994)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded (4m 16s). |
| GitHub Actions wrapper validation on commit `40426d9` ([run `52479500990`](https://github.com/lateo-im/WastedFork/actions/runs/52479500990)) | **PASS** | Gradle wrapper validation succeeded (31s). |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/binder checks remain approved tester gates (D9/D14/OPEN-2). |

## 3.7 Post-review F17 local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 456 tests, 0 failures/errors/skips (50 suites), including new `UnlockReconciliationTest` (10) and `RobustPreferencesTest` (4); existing F1–F16 and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `2c9f19c` ([run `52545082351`](https://github.com/lateo-im/WastedFork/actions/runs/52545082351)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `2c9f19c` ([run `52545082163`](https://github.com/lateo-im/WastedFork/actions/runs/52545082163)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; F17 direct-boot unlock Debug Mode checks remain approved tester gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.8 Post-review F18 local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 470 tests, 0 failures/errors/skips (52 suites), including new `TriggerExecutionAnchorTest` (6), `P2PLocalResetRunnerTest` (3), `TriggerActionTest` (+4 handoff/duplicate/dispatch-failure cases), and `ForegroundSubsystemsTest` (+1 trigger foreground mask); existing F1–F17 and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. The NEW-04 duplicate-rejection test was later updated by F18-corr/D15 to sequential full execution. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `3457834` ([run `52552820371`](https://github.com/lateo-im/WastedFork/actions/runs/52552820371)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded (3m 20s). |
| GitHub Actions wrapper validation on commit `3457834` ([run `52552820497`](https://github.com/lateo-im/WastedFork/actions/runs/52552820497)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; F18 real lifecycle/ANR/cached-process and sequential duplicate-trigger checks remain in the approved tester matrix (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.9 Post-review F18-corr local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 470 tests, 0 failures/errors/skips (52 suites), including updated `TriggerActionTest` sequential duplicate-trigger coverage (2 dispatch/lock/reset/recast, prompt handoff for both, first blocked on a latch) and `TriggerExecutionAnchorTest` static D15 guard against `TriggerFlightGate`/`duplicateRejected`; existing F1–F18 and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `d9617ca` ([run `52557284568`](https://github.com/lateo-im/WastedFork/actions/runs/52557284568)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `d9617ca` ([run `52557284375`](https://github.com/lateo-im/WastedFork/actions/runs/52557284375)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; sequential duplicate-trigger lifecycle checks remain approved tester gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.10 Post-review F19 local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 486 tests, 0 failures/errors/skips (53 suites), including new F19 timeout-outcome/P2P-ACK/remote tests, outbox Drop/maxAttempts chain tests, `TileStatusRefreshCoordinatorTest` (5), and extended tile static guards; existing F1–F18-corr and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `0d89bc4` ([run `52562204046`](https://github.com/lateo-im/WastedFork/actions/runs/52562204046)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `0d89bc4` ([run `52562203996`](https://github.com/lateo-im/WastedFork/actions/runs/52562203996)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/tester checks remain approved gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.11 Post-review F20-fix local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 499 tests, 0 failures/errors/skips (54 suites), including review-3 residual fixes: `RecastTextWriteDebounceTest` (5: two-field order, same-field coalescing, pause/destroy flush, locked DPS write-through, static wiring guard), `TriggerExecutionAnchorTest` (+5 lifecycle/boundary/submit-failure/unknown-start tests; static guard updated), `P2PResetCommandHandlerTest` (+1 full-reset `TIMED_OUT` partial ACK wording), `UnlockReconciliationTest` (+2 warning helper/static guard); existing F1–F19/F18-corr and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `fd5e0f0` ([run `52570607008`](https://github.com/lateo-im/WastedFork/actions/runs/52570607008)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `fd5e0f0` ([run `52570607005`](https://github.com/lateo-im/WastedFork/actions/runs/52570607005)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/tester gates remain approved gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.12 Post-review F20-fix2 local verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 506 tests, 0 failures/errors/skips (54 suites), including review-4 residual fixes: `WipeOrchestratorTest` +1 (real mixed full-reset `TIMED_OUT` + best-effort `COMPLETED` + Debug Mode ON partial wording), `P2PResetCommandHandlerTest` +2 (real mixed orchestrator `mapResult`/ACK wording, misleading partial reason filter), `RemoteCommandProcessorTest` +4 (BestEffort full-reset timeout event/terminal, misleading BestEffort report fallback, real mixed Partial remote event, misleading Partial reason filter); existing F1–F20-fix/F18-corr and all orchestration/trigger/P2P/remote/provisioning/manual-wipe tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `d02d7d4` ([run `52579110989`](https://github.com/lateo-im/WastedFork/actions/runs/52579110989)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `d02d7d4` ([run `52579111132`](https://github.com/lateo-im/WastedFork/actions/runs/52579111132)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/tester gates remain approved gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). |

## 3.13 Review-5/F20 closure, v4.0.1 preparation and publication verification (2026-12-29)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`). Review-5 (`evidence/review-5.md`, local gitignored) returned **GO** on
`72c4c87`, closing F20 (N-1–N-3 verified/closed, R-1–R-5 and NEW-01–NEW-08/D15 closed; Info-1–Info-3
non-blocking and received in this preparation).

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 507 tests, 0 failures/errors/skips (54 suites), including the Info-3 non-timeout `BestEffort` wording regression test and Info-2 `Utils.logResetResult` prefix alignment to `Partial wipe outcome: <message>`; existing F1–F20-fix2 tests remained green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK `Wasted-v4.0.1-debug.apk` assembled; generated assets inspected and restored because they were incidental line-ending/hash churn only. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK `Wasted-v4.0.1-unsigned.apk` assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on release preparation commit `b058487` ([run `52585823880`](https://github.com/lateo-im/WastedFork/actions/runs/52585823880)) | **PASS** | Web tests, JVM unit tests (507), `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on release preparation commit `b058487` ([run `52585823832`](https://github.com/lateo-im/WastedFork/actions/runs/52585823832)) | **PASS** | Gradle wrapper validation succeeded. |
| GitHub Actions Android CI on tag commit `57f8e11` ([run `52587512879`](https://github.com/lateo-im/WastedFork/actions/runs/52587512879)) | **PASS** | Web tests, JVM unit tests, `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on tag commit `57f8e11` ([run `52587512901`](https://github.com/lateo-im/WastedFork/actions/runs/52587512901)) | **PASS** | Gradle wrapper validation succeeded. |
| `.\gradlew.bat assembleSignedRelease --no-daemon --console=plain` (local gitignored keystore) | **PASS** | Signed `Wasted-v4.0.1.apk` built (20,814,592 bytes); `apksigner` **Verifies** (v2, RSA 4096, `CN=Lateo Software...`, cert SHA-256 `ed9953ed...` matching v4.0.0 key); `aapt2` confirms `me.lucky.wasted`, `versionCode=46`, `versionName=4.0.1`; SHA-256 `205ca6af...`; debug `Wasted-v4.0.1-debug.apk` (25,055,485 bytes; SHA-256 `7734a7d8...`) built and verified with debug certificate. Generated assets inspected and restored; signing files stayed ignored. |
| Tag `v4.0.1` + GitHub pre-release publication | **PASS** | Tag pushed at `57f8e11`; pre-release <https://github.com/lateo-im/WastedFork/releases/tag/v4.0.1> (`prerelease=true`, `draft=false`) with signed release APK + `.sha256` and debug APK + `.sha256`; downloaded release and debug APKs re-hashed and matched (see `RELEASE.md`). `v4.0.0` marked SUPERSEDED/OUTDATED. |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/tester gates remain approved gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2). `v4.0.1` remains a pre-release pending owner approval/tester sign-off. |

## 3.14 Environment capability verification E1 local verification (2026-12-30)

Equipped local environment: portable JDK 17, Android SDK platform 36, Node 24, pnpm 12.18.0; no
device, emulator, ADB, or destructive operation used. Commands were run from the repository root
(web tests from `web/`). This post-v4.0.1 E1 work does not bump the version or change the published
`v4.0.1` pre-release; D10–D16 unchanged.

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 557 tests, 0 failures/errors/skips (58 suites), including the 50 new E1 tests: `EnvironmentEvaluatorTest` (27), `EnvironmentBlockerParserTest` (9), `EnvironmentProbeTest` (9), `EnvironmentProbeGuardTest` (5); existing 507 tests (including all orchestration/executor/backend tests) unchanged and green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; incidental generated assets (`dashboard-template.html`, `setup.sql`, `supabase/releases/*`) inspected and restored. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `29b662a` ([run `52775397198`](https://github.com/lateo-im/WastedFork/actions/runs/52775397198)) | **PASS** | Web tests, JVM unit tests (557), `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `29b662a` ([run `52775397070`](https://github.com/lateo-im/WastedFork/actions/runs/52775397070)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; environment/setup guide checks added to `TESTER_GUIDE.md` (D9/D14/OPEN-2, D16). |

## 3.15 Environment & setup guide UI E2 local verification (2026-12-31)

Equipped local environment: portable JDK 17.0.21.1, Android SDK platform 36, Node 24.24.0, pnpm
12.18.0; no device, emulator, ADB, or destructive operation used. Commands were run from the
repository root (web tests from `web/`). This post-v4.0.1 E2 work does not bump the version
(remains 4.0.1/46), create a tag/release, or change the published `v4.0.1` pre-release; D10–D16
unchanged.

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 578 tests, 0 failures/errors/skips (60 suites), including 21 new E2 tests: `EnvironmentGuidancePresenterTest` (14), `EnvironmentGuideRefreshTest` (6), `EnvironmentProbeGuardTest` (+1 all-trigger/backend guard = 6); existing 557 tests (including all orchestration/executor/backend/trigger/P2P/remote/provisioning tests) unchanged and green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; incidental generated assets (`dashboard-template.html`, `setup.sql`, `supabase/releases/*`) inspected and restored. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `16247ef` ([run `52913341303`](https://github.com/lateo-im/WastedFork/actions/runs/52913341303)) | **PASS** | Web tests, JVM unit tests (578), `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `16247ef` ([run `52913341427`](https://github.com/lateo-im/WastedFork/actions/runs/52913341427)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; Home setup-guide/P2P-card/P2P-wizard checks added to `TESTER_GUIDE.md` (D9/D14/OPEN-2, D16); DO provisioning remains sacrificial-hardware-only. |

## 3.16 Review-6/F21 fix verification (2026-12-31)

Equipped local environment: portable JDK 17.0.21.1, Android SDK platform 36, Node 24.24.0, pnpm
12.18.0; no device, emulator, ADB, or destructive operation used. Commands were run from the
repository root (web tests from `web/`). Review-6 returned NO-GO on `7872d61`; F21 fixes
R6-H1/M1/M2/L1/L2 + Info-1..4. This post-v4.0.1 work does not bump the version (still 4.0.1/46),
create a tag/release, or change the published `v4.0.1` pre-release; D10–D16 unchanged.

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 584 tests, 0 failures/errors/skips (60 suites), including `EnvironmentBlockerParserTest` raised from 9 to 15 tests (AOSP hex flags, colon names, malformed-line UNKNOWN, clean/full/truncated AOSP owner dumps, `dpm list-owners`, legacy component collections) and strengthened P2P/read-only diagnostics guards; existing tests remain green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; incidental generated assets (`dashboard-template.html`, `setup.sql`, `supabase/releases/*`) inspected and restored. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `51d17cd` ([run `52917922902`](https://github.com/lateo-im/WastedFork/actions/runs/52917922902)) | **PASS** | Web tests, JVM unit tests (584), `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `51d17cd` ([run `52917922909`](https://github.com/lateo-im/WastedFork/actions/runs/52917922909)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; E1/E2 tester checks require an unpublished debug build from the current commit, not the published `v4.0.1-debug.apk`; DO provisioning remains sacrificial-hardware-only (D9/D14/OPEN-2, D16). |

## 3.17 Italian localization local verification (2026-12-31)

Equipped local environment: portable JDK 17.0.21.1, Android SDK platform 36, Node 24.24.0, pnpm
12.18.0; no device, emulator, ADB, or destructive operation used. Commands were run from the
repository root (web tests from `web/`). This post-v4.0.1 work does not bump the version (still
4.0.1/46), create a tag/release, or change the published `v4.0.1` pre-release; D10–D16 unchanged.

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` | **PASS** | 589 tests, 0 failures/errors/skips (61 suites), including new `LocalizationParityTest` (5 tests) and all existing 584 tests green. |
| `.\gradlew.bat assembleDebug --no-daemon --console=plain` | **PASS** | Debug APK assembled; incidental generated assets (`dashboard-template.html`, `setup.sql`, `supabase/releases/*`) inspected and restored. |
| `.\gradlew.bat assembleRelease --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `node --test tests/*.test.js` (`web/`) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| GitHub Actions Android CI on commit `4144bb1` ([run `52925093964`](https://github.com/lateo-im/WastedFork/actions/runs/52925093964)) | **PASS** | Web tests, JVM unit tests (589), `assembleDebug`, and unsigned `assembleRelease` succeeded. |
| GitHub Actions wrapper validation on commit `4144bb1` ([run `52925093981`](https://github.com/lateo-im/WastedFork/actions/runs/52925093981)) | **PASS** | Gradle wrapper validation succeeded. |
| On-device checks | **NOT RUN** | Prohibited during implementation; Italian-locale smoke checks added to `TESTER_GUIDE.md`; E1/E2 checks require an unpublished debug build from the current commit, not `Wasted-v4.0.1-debug.apk`. The v4.1.0 debug APK now packages E1/E2/F21/F22 (see 3.18). |

## 3.18 Review-7 / v4.1.0 preparation and publication verification (2026-12-31)

Equipped local environment: portable JDK 17.0.21.1, Android SDK platform 36 + build-tools
36.0.0/35.0.0, Node 24.24.0, pnpm 12.18.0; no device, emulator, ADB, DPM, TRIM, or destructive
operation used. Commands were run from the repository root (web tests from `web/`). Independent
review-7 (`evidence/review-7.md`, local gitignored) returned **GO** on `4144bb1` (F21 + F22; docs
`e453484`) for E1+E2+F21+F22 with no Critical/High/Medium finding; Low-1 (`REVIEWS.md` alignment)
and Low-2 (5 IT safety strings "conferme" -> "richieste di autorizzazione"/"richieste") were fixed
in the v4.1.0 preparation; Info-1/Info-2/Info-3 documented non-blocking. Version bump
`versionCode 46→47` / `versionName 4.0.1→4.1.0`; web metadata 4.1.0; no change to applicationId/
package/minSdk 24/compileSdk 36/targetSdk 36/dependencies/build stack/manifest permissions; SQL/
schema unchanged (3.0.0/schema 1); `v4.0.1` tag/release/assets unchanged; `v4.0.0` OUTDATED.

| Check | Result | Evidence |
| --- | --- | --- |
| `.\gradlew.bat testDebugUnitTest --offline --no-daemon --console=plain` | **PASS** | 589 tests, 0 failures/errors/skips (61 suites), including `LocalizationParityTest` 5, E1/E2/F21 tests, Low-2 copy fix does not change placeholder parity, all existing tests green. |
| `node --test tests/*.test.js` (`web/`, Node 24.24.0) | **PASS** | 94 tests, 94 passed, 0 failed, 0 skipped. |
| `.\gradlew.bat assembleDebug --offline --no-daemon --console=plain` (portable `NODE_BIN`/`PNPM_BIN`) | **PASS** | Debug APK `Wasted-v4.1.0-debug.apk` assembled; incidental generated assets inspected and restored. |
| `.\gradlew.bat assembleRelease --offline --no-daemon --console=plain` | **PASS** | Unsigned release APK assembled for verification only (not published). |
| `.\gradlew.bat assembleSignedRelease --offline --no-daemon --console=plain` (local gitignored keystore) | **PASS** | Signed `Wasted-v4.1.0.apk` built (21,443,720 bytes; SHA-256 `070eda2ca9b4e2788b51a6ec06f70aad2dce037ee112b07c0585c876f928a980`); `apksigner` **Verifies** (v2, RSA 4096, cert SHA-256 `ed9953edf912c616b4acdc4d12ee873522cc0aa202b6c6da250aa50d2e3caca5`, same release key as v4.0.0/v4.0.1); `aapt2` confirms package `me.lucky.wasted`, `versionCode=47`, `versionName=4.1.0`; debug `Wasted-v4.1.0-debug.apk` (25,717,467 bytes; SHA-256 `9051a92500815848eeb91c7cae61f61e6545611c8046fbed666984ddadbccb85`) verified with Android debug certificate (`0e52cc24...`) and `application-debuggable`; `.sha256` files created next to APKs (84/90 bytes). Generated assets inspected and restored; signing files stayed ignored. Exact details in `RELEASE.md`. |
| Release preparation commit + CI | **PASS** | Commit `5713df8096793eced7ca62135de6701dba2b4ca2` (`release: prepare v4.1.0`) pushed to `origin/mod`; Android CI run [`52927902588`](https://github.com/lateo-im/WastedFork/actions/runs/52927902588) **PASS** (web 94/94, JVM 589/61, `assembleDebug`, unsigned `assembleRelease`); wrapper validation run [`52927902499`](https://github.com/lateo-im/WastedFork/actions/runs/52927902499) **PASS**. |
| Tag `v4.1.0` + CI | **PASS** | Annotated tag `v4.1.0` object `e15f86952eaae837586d370fc69f079684b54d6a` → commit `5713df8...` pushed; tag wrapper validation run [`52929013210`](https://github.com/lateo-im/WastedFork/actions/runs/52929013210) **PASS** (Android CI is branch-scoped to `mod` and did not run on the tag; prep commit run covers the same commit). |
| GitHub pre-release publication | **PASS** | [`WastedFork v4.1.0`](https://github.com/lateo-im/WastedFork/releases/tag/v4.1.0) release id `505090452`, `tag_name=v4.1.0`, target commit `5713df8...`, `prerelease=true`, `draft=false`; four assets uploaded (`Wasted-v4.1.0.apk` 21,443,720 bytes SHA-256 `070eda2c...f928a980`; `Wasted-v4.1.0.apk.sha256` 84 bytes asset SHA-256 `be8e1f30...88acd4ec`; `Wasted-v4.1.0-debug.apk` 25,717,467 bytes SHA-256 `9051a925...dbccb85`; `Wasted-v4.1.0-debug.apk.sha256` 90 bytes asset SHA-256 `9b021e79...fe2ba920fb`). Downloaded all four assets to `C:\Users\Daniele\AppData\Local\Temp\opencode\wastedfork-v4.1.0-download-check` (outside repo): hashes matched API digests/local builds, `.sha256` content matched each APK, downloaded release APK `apksigner` verified with cert `ed9953ed...` and `aapt2` confirmed `me.lucky.wasted`/versionCode 47/versionName 4.1.0, downloaded debug APK verified with debug cert `0e52cc24...`/`application-debuggable`; details/asset table in `RELEASE.md`. |
| Documentation evidence commit + CI | **PASS** | Commit `1e96d128d15ac4b3a052f724ccfa7197fa7bb7ef` (`docs: record v4.1.0 release publication and CI evidence`) pushed to `origin/mod`; Android CI run [`52930723626`](https://github.com/lateo-im/WastedFork/actions/runs/52930723626) **PASS**; wrapper validation run [`52930723594`](https://github.com/lateo-im/WastedFork/actions/runs/52930723594) **PASS**; docs-only delta after the verified release commit, no version change. |
| Historical `v4.0.1` / `v4.0.0` | **UNCHANGED** | `v4.0.1` tag object `1b92e121...` → `57f8e11`, release id `502859755`, `prerelease=true`, 4 assets with unchanged SHA-256 digests; `v4.0.0` release id `501444385` remains OUTDATED with unchanged assets; upstream remote untouched. |
| On-device checks | **NOT RUN** | Prohibited during implementation; device/tester gates remain per `TESTER_GUIDE.md` (D9/D14/OPEN-2); `v4.1.0` remains a pre-release pending owner approval/tester sign-off. |

## 4. Required test coverage by milestone

Use pure JVM JUnit tests with fakes; existing helpers (`InMemorySharedPreferences`,
`FakeRemoteCommandDao`, etc.) are in `app/src/test/java/me/lucky/wasted/`. New Android-facing
behaviors must be placed behind small pure seams/ports so tests never need Android framework
classes or real privileges.

### Milestone A — Orchestrator and native backends

- New `WipeOrchestratorTest` (fake backends + mutable debug provider):
  - Debug Mode ON or throwing at entry → `DebugBlocked`, zero backend attempts.
  - Debug Mode becomes ON before a later backend → remaining backends not called, earlier attempts
    reported.
  - `NOT_APPLICABLE`, `FAILED`, and thrown exception in a full-reset backend → next full-reset
    backend then best-effort backends still called in order.
  - Full-reset `ACCEPTED` → stop sequence, `Initiated`; no best-effort calls after acceptance.
  - No full reset accepted → every best-effort backend attempted (including after an earlier
    best-effort failure/exception), manual cleanup last; `BestEffort` when at least one
    `COMPLETED`.
  - No full reset and no best-effort completed → `Failed`/`NotSupported` as specified, never
    `Initiated`.
  - Backend construction/order assumptions and report contents.
- Adapt `ResetExecutorTest`:
  - Keep baseline guarantees: Debug Mode ON/throw → zero calls; failure reported; concurrent
    duplicate rejected with zero calls on the second executor.
  - Update to new backend/report API; `Initiated` only from full reset; best-effort distinct.
- Backend unit tests with fake ports (no DPM/device):
  - `DeviceOwnerWipeBackend`: ownership without active admin; org-owned profile owner API 34+;
    API 34+ `wipeDevice` flags including eUICC preference; API 29–33 DO flags; API 24–28 `wipeData(0)`;
    exception → `FAILED`.
  - `LegacyAdminWipeBackend`: API < 34 + active admin calls `wipeData(flags)`; API 34+ or inactive
    admin → `NOT_APPLICABLE`; no file-deletion fallback on API < 34.
  - `ShizukuWipeBackend`: disconnected/permission missing → `NOT_APPLICABLE` with no shell calls;
    command failures → `FAILED` / partial reporting without silent success.
  - `ManualWipeBackend`: external deletion only with storage permission; own data/cache deletion
    last; per-item errors do not crash.
- Support/tier tests (fake readiness): no active admin does not force unsupported; tier mapping
  1–4; readiness never prompts.

### Milestone B — Device Owner provisioning

- New `DeviceOwnerProvisionerTest` (fake shell/binder/status/setup store):
  - Already Device Owner → no mutations/commands.
  - Shizuku/permission/shell unavailable → `Failed`, no setup-state writes.
  - Snapshot read failure → no `user_setup_complete` writes.
  - Binder success → owned verified by DPM; no shell fallback command.
  - Binder throws/unsupported → structured `dpm set-device-owner` fallback; final DPM check decides
    success, not stdout.
  - CLI failure / owner still false after apparent success → `Failed`, setup state restored.
  - Snapshot restored on success, failure, and exception (including restore-failure reporting).
  - Account/profile/package cleanup methods are never called.
- Structured shell tests: exit code/stdout/stderr captured separately; timeout kills/returns
  result; no control flow based on `ERROR:`/`EXCEPTION:` text.

### Milestone C — Privilege backends

- `ShizukuWipeBackendTest` via `PrivilegedShell` fake: awaited TRIM, per-package `pm clear`,
  per-command exit codes, continues after individual failures, timeout handling.
- `RootWipeBackendTest` via fake root shell/port: non-granted root → `NOT_APPLICABLE` with zero
  calls/prompts; UID check rejects non-root service; per-operation results; timeout; no forbidden
  command categories.
- `DhizukuWipeBackendTest` via fake Dhizuku/DPM port: init failure/permission missing →
  `NOT_APPLICABLE`, no prompt; binder exception → `FAILED`; API 34+ `wipeDevice(flags)`;
  API 28–33 `wipeData(flags, reason)`; API 24–27 `wipeData(flags)`; eUICC flag handling.
- Extend orchestrator tests for the C order: DO → legacy → Dhizuku (full reset), then root →
  Shizuku → manual; failures/not-applicable continue; accepted full reset stops.

### Milestone D — Trigger, P2P, remote integration

- Trigger seam test (`TriggerActionTest` or equivalent): lock throwing `SecurityException` still
  calls reset and recast; disabled/trigger-bit-off does nothing; wipe disabled or `safe=false`
  locks but skips reset; no P2P/remote dependency is constructed.
- P2P reset handler test: paired command executes exactly once even with confirmation preference
  ON; ACK failure/delay does not change result; debug blocked → no ACK success claim; unpaired
  command is still rejected by the existing ingress gate test/seam.
- `RemoteCommandProcessorTest` updates:
  - Force reset executes exactly once even when every server transition fails (queued/received
    and executing/reset_initiated notifications).
  - Debug Mode ON blocks with zero reset calls and terminal local state despite server failures.
  - Marker persistence failure → zero reset calls.
  - Best-effort-only result persists terminal local state and is never retried.
  - Interrupted `executing` force reset is marked terminal and never executed.
  - Redelivery/terminal command never executes again.
  - Direct boot uses `bootPolicy.debugMode` as gate and removes server/support gates.
  - `resetSupported` no longer gates force reset.
  - All non-force-reset command tests (`reset_timer`, `lock_now`, debug mode commands, retries)
    remain passing.
- Existing JVM suite (`./gradlew testDebugUnitTest`) and web tests (`web`: 94+) stay green;
  `assembleDebug` succeeds in an equipped environment.

### Post-review fix batches F1–F16 (2026-12-29)

Use [`ROADMAP.md`](../../ROADMAP.md) for batch details and [`REVIEWS.md`](REVIEWS.md) for
dispositions. Required non-destructive JVM coverage includes:

- F1: write-through direct-boot mirror freshness across every writer (unlocked toggle → locked read
  → `DebugBlocked`, zero destructive calls); no protected-storage dependency in the pre-unlock path.
- F2/F3: Debug Mode write failures (`commit() == false`, throw, read-back mismatch), wrong type,
  initialized-but-empty/corrupt/lost state, absent store, fresh-install default, fail-closed ON;
  Debug Mode policy/D3/requirement 6 unchanged.
- F4: remote `force_reset` with a suspending/never-returning transition still calls reset once,
  persists terminal state, and uses bounded outbox/notification behavior.
- F6: journal race (`expireMissingPending` vs marker) and conditional state updates.
- F7: hung/sleeping fake backend proves later backends run within the overall budget; local trigger
  dispatch is off the main thread; lock-failure/recast behavior unchanged.
- F8: fake nested reflection targets/prefix selection/exemption failure; no device run in tests.
- F9: best-effort `COMPLETED` then Debug Mode ON preserves partial outcome (`Partial` report and
  blocked backend IDs); P2P/remote mapping (`partial` ACK / honest remote terminal state and
  notification, never "not executed"); ACK receiver maps every status incl. `debug_blocked`.
- F10: provisioning process-death recovery from durable pending snapshot with a new provisioner
  instance (marker persisted before setup write, cleared only after verified restore); restore
  failure/mismatch surfaced with marker retained; snapshot-null; no account/profile/package cleanup
  in provisioner/trigger paths (plus F11 static guard).
- F11: static guard proves `DeviceOwnerProvisioner` and trigger/P2P-reset/remote/wipe paths never
  call `removeManagedProfile`/`disablePackage` or equivalent shell commands; legacy helper calls
  remain confined to explicit setup UI copy with manual Settings alternative and warnings.
- F12: manual port filesystem tests with injectable temporary/fake directories for partial failures,
  empty/missing directories, loose files/external root coverage, root-directory preservation, and
  API 24/28/29/30/36 branches (including manifest `requestLegacyExternalStorage` and maxSdk 29
  permissions); device checks remain in the approved tester matrix.
- F13: injectable root bind/connection seam tests for bind failure, timeout, disconnect/died,
  retry, close, non-root/UID/IPC failure, and non-prompting readiness.
- F14: account diagnostic formatter/redaction tests (counts and redacted/reduced package
  identifiers; no raw dumpsys/account/profile output) plus static grep guard.
- F15: single off-main support+tier snapshot seam/threading test proving UI/tile readiness is not
  invoked on the main thread, single `WipeBackends`/readiness pass, shared Home/tile behavior,
  and lifecycle-cancellation-safe result delivery.
- F16: audited F1–F15 verification gaps; full P2P ingress-gate seam/tests (revoked, unpaired/
  missing, unauthenticated transport: no client cert, timeout, malformed handshake, certificate
  mismatch, invalid identity, paired pin change, message identity mismatch, static production
  guard); Shizuku non-prompting readiness resolver/tests + every backend readiness state; normal-
  mode idempotence/redelivery confirmation and no direct-boot exactly-once doc promise; docs
  alignment (outbox retries are server-notification-only, manual port tests pure/local seam with
  device checks in tester matrix) and equipped/CI gates; `v4.0.0` remains pre-release pending
  owner/tester sign-off.

### Second review fix batches (review-2; F17 required here, F18–F20 in ROADMAP)

- F17: startup/unlock Debug Mode reconciliation with one explicit authority and fail-closed corrupt
  handling (direct-boot `debug_mode_on`/`debug_mode_off` survive unlock; corrupt/initialized-empty/
  wrong-type/unreadable credential plus valid mirror `false` stays fail-closed ON, never `false`);
  failed reconciliation outcomes propagated/logged; credential-store `readThrows` mirror fallback
  for non-Debug reads with Debug Mode fail-closed and controlled trigger parameters; mirror-only
  and marker-only rollback; non-Debug mirror write failure verification/visibility; Recast text
  write coalescing without weakening synchronous DPS write-through freshness.
- F18: foreground-service trigger anchor seam (`TriggerExecutionAnchorTest`: task registered before
  launch, single consumption, fallback once on launch failure, failure propagation, sequential
  runner/idle, static anchor/lifecycle/foreground declarations plus D15 guard against
  `TriggerFlightGate`/`duplicateRejected`); `TriggerActionTest`: handoff completes before action
  end, ignored trigger handoff, dispatch failure prompt completion; `P2PLocalResetRunnerTest`:
  P2P local reset executes off main, delivers on the caller/main dispatcher, suppresses delivery
  when the fragment host is detached, static guard; `ForegroundSubsystemsTest`: trigger foreground
  type mask (specialUse on API 34+).
- F18-corr (D15): second valid local trigger while the first is blocked on a latch is accepted,
  dispatched with prompt handoff, and after release executes its own complete lock/reset/recast
  sequence sequentially after the first (2 dispatch, 2 lock, 2 reset, 2 recast); no duplicate
  rejection; process-wide `ResetExecutor` lock and `WipeAttemptRegistry` tests remain green. Real
  receiver/Activity lifecycle, cached/frozen process, ANR and sequential duplicate-trigger checks
  remain tester gates (`TESTER_GUIDE.md`, D9/D14/OPEN-2).
- F19: timeout outcome honesty (`WipeOrchestrator` best-effort/full-reset `TIMED_OUT` + Debug Mode
  ON returns `Partial` with report/blocked IDs and no "not executed"/"no destructive work" wording;
  timeout best-effort wording; `ResetExecutor` timeout partial; P2P `ExecutionResult`/ACK mapping
  carries report/attempt summaries/possibly-destructive flag and honest `resetAckMessage`; remote
  timeout `Partial` and defensive timeout `DebugBlocked` map to `failed` + `best_effort_partial`
  with honest events); outbox chain blocking (`RemoteSyncCoordinator.drainOutbox` stops/removes and
  blocks later transitions after fatal `Drop` or exhausted `maxAttempts`, no out-of-order sends;
  `DirectBootCommandDao` per-command delete); NEW-08 tile lifecycle (`TileStatusRefreshCoordinator`
  stop/restart/destroy cancellation and late-result suppression, tile null guard, static guards).
  D15/F18-corr duplicate-trigger tests remain green.
- F20-fix (review-3 R-1–R-5): Recast per-field debounce seam/tests (two fields edited <250 ms
  persisted in order, same-field coalescing, flush on pause/destroy without duplicates, locked
  DPS write-through, static Recast wiring); trigger-service lifecycle seam/tests (serialized
  start/submit/idle-stop, queued second task, deterministic first-finish/second-start boundary
  without premature stop, submission failure idle/active, unknown start, static anchor guard);
  P2P partial/timeout ACK wording test (full-reset `TIMED_OUT` -> no "not initiated"/"not
  executed"/"no destructive work"; contains "timed out"/"not confirmed"); reconciliation warning
  helper tests (fail-closed ON vs neutral/differentiated non-Debug failure, static MainFragment
  guard); ARCHITECTURE wording update and residual D15/F18-corr wording search. Tester guide adds
  the duplicate-trigger first-finish/second-start boundary gate.
- F20-fix2 (review-4 N-1–N-3): real mixed full-reset `TIMED_OUT` + best-effort `COMPLETED` +
  Debug Mode ON partial wording test (`WipeOrchestratorTest`); P2P `mapResult` + ACK mapping on the
  real mixed `Partial` and misleading partial reason filter (`P2PResetCommandHandlerTest`); remote
  `COMMAND_FAILED` event on the real mixed `Partial`, misleading partial reason filter,
  `BestEffort` with timed-out full-reset report event/terminal (`failed`/`best_effort`, "timed
  out"/"not confirmed", never "not initiated"/"not executed"/"no destructive work") and misleading
  BestEffort report fallback (`RemoteCommandProcessorTest`); RELEASE.md/status docs alignment.
- Review-5/F20 closure and v4.0.1 preparation Info notes: review-5 GO verified N-1–N-3, R-1–R-5 and
  NEW-01–NEW-08/D15; Info-1 test count updated in `RELEASE.md`; Info-2 `Utils.logResetResult`
  partial prefix aligned to `Partial wipe outcome: <message>`; Info-3 `RemoteCommandProcessorTest`
  non-timeout `BestEffort` wording preservation test (`full factory reset was not initiated`, no
  `not confirmed` rewrite). Final suite 507 tests / 54 suites.

### Environment capability verification E1 (D16, 2026-12-30)

Use [`ROADMAP.md`](../../ROADMAP.md) for batch details and [`ARCHITECTURE.md`](ARCHITECTURE.md) §6
for contracts. Required non-destructive JVM coverage (all new tests in
`app/src/test/java/me/lucky/wasted/admin/environment/`):

- `EnvironmentEvaluatorTest` (27): pure evaluator over `EnvironmentSnapshot` for API
  24/28/29/33/34/36; Android version labels; Device Owner ready on all APIs; org-owned profile owner
  READY only on API 34+ and `UNSUPPORTED_API` below; legacy Device Admin active/inactive below API
  34 (READY / `SETUP_NEEDED`+`YES_WITH_SETUP`) and `UNSUPPORTED_API`/`NO_UNSUPPORTED_API` at API
  34+ (never instructed to activate for full reset); Dhizuku API < 26 unsupported, ready,
  permission-missing-with-active-owner setup without wipe, inactive never promised as no-wipe
  install (install alone grants nothing; Wasted cannot appoint Dhizuku owner), other owner
  requires factory reset; Shizuku ready/not-installed/installed-not-running/permission-missing/
  shell-connecting with Wireless Debugging (API 30+) vs ADB/PC/root (API < 30) steps and
  non-prompting warning; root granted/detected manager setup/absent bootloader-wipe warning; manual
  files permission READY/setup without wipe per API and always-ready own data; Device Owner
  provisioning via Shizuku with blockers absent, accounts/profiles present (manual removal, D12 no
  automatic cleanup), blockers unknown (`CONDITIONAL`), other owner present
  (`NO_TYPICALLY_REQUIRES_WIPE`), Shizuku not ready, Wasted non-org profile owner; stable path
  order and non-empty truthful summary/steps/warnings/blockers across APIs.
- `EnvironmentBlockerParserTest` (9 originally; 15 after review-6/F21): conservative tri-state
  parsing of `dumpsys account list` (present/absent zero/no-accounts/unknown), `dumpsys user`
  managed-profile flags in real AOSP hexadecimal format (including colon names, hex letters,
  malformed-line `UNKNOWN`), clean/full/truncated AOSP `dumpsys device_policy` dumps, owner blocks,
  explicit `dpm list-owners` output (no owners/own/other/count mismatch/unknown), and legacy
  owner collections with full `ComponentInfo` class suffixes (own vs other).
- `EnvironmentProbeTest` (9): injectable fake port snapshot mapping across APIs 24/28/29/33/34/36;
  privileged blockers called only when Shizuku is ready; conservative blocker merging; Dhizuku
  status mapping and API < 26 skip; exception isolation to unavailable/UNKNOWN defaults; `load()`
  runs off the caller thread on the injected IO dispatcher; slow source completion.
- `EnvironmentProbeGuardTest` (5 originally; 6 with E2; hardened in F21): static guards that
  environment sources contain no prompt/bind/provision/wipe calls, the Android probe uses only the
  three read-only `dumpsys` diagnostics plus read-only `dpm list-owners` (no provisioning `dpm`
  subcommands) with redacted account/owner logging and no `pm`/`sm`/`settings`/`am`/`cmd` execution,
  orchestrator/executor/triggers/backends never reference the environment evaluator (no aggregate
  veto; E2 extends this to every file under `admin/wipe/` and `trigger/`), and manifest `<queries>`
  declares package visibility for Shizuku, Dhizuku, and known root managers without new permissions.
- Existing 557 tests (507 pre-E1 + 50 E1, including `WipeOrchestratorTest`, `ResetExecutorTest`,
  backend tests, `SetupHelperPolicyGuardTest`, `AccountDiagnosticsFormatterTest`) remain unchanged
  and green.

### Environment & setup guide UI E2 (D16, 2026-12-31)

Use [`ROADMAP.md`](../../ROADMAP.md) for batch details and [`ARCHITECTURE.md`](ARCHITECTURE.md)
§6.4 for contracts. Required non-destructive JVM coverage (new tests in
`app/src/test/java/me/lucky/wasted/admin/environment/`):

- `EnvironmentGuidancePresenterTest` (14): pure presenter over `EnvironmentEvaluator` output for
  Device Owner ready (direct `DevicePolicyManager`/Shizuku-setup-only callout, finality warning,
  no action), org-owned profile owner ready on API 34+ vs unsupported below, DO setup-needed with
  Shizuku ready (provisioning action + setup-bridge requirement), DO setup-needed with Shizuku not
  ready (prerequisite action/dialog message, truthful "requires Shizuku during setup"), DO account/
  profile blockers and unknown conditional state with manual removal/D12 wording, another owner or
  Wasted profile owner (UNAVAILABLE, no provisioning action), legacy admin below/at API 34,
  Dhizuku ready/permission/unsupported/inactive caveats (no no-wipe install promise; installing
  alone does not make Wasted owner), Shizuku all states/actions/API-appropriate steps, root granted/
  manager/absent (bootloader/wipe caveat), manual files/own data, ordering with DO first for
  shuffled input, non-empty truthful texts across APIs with no destructive call references, and
  details/prerequisite message sections.
- `EnvironmentGuideRefreshTest` (6; P2P guard hardened in F21): one-shot loader delegation; loader
  runs off-main with delivery on the lifecycle scope; cancellation suppresses late result delivery;
  loader failure contained as failed result; static wiring guard that `MainFragment` uses
  `AndroidEnvironmentProbe.load()` + `EnvironmentEvaluator.evaluate` +
  `EnvironmentGuidancePresenter.present` + `EnvironmentGuideRefresh`, cancels
  `environmentRefreshJob` in `onDestroyView`, guards `isAdded`/view, and never calls
  prompts/provisioning from the probe/refresh blocks or disables toggles/wipe from the assessment;
  static guard that P2P uses `EnvironmentGuideRefresh`/`launchInto` for its refresh (no swallowed
  probe exception/stale error card; checks `isAdded`/view/`_binding`) and environment sources
  contain no prompt/bind/provision/wipe calls.
- `EnvironmentProbeGuardTest` (+1 = 6): all `admin/wipe/` and `trigger/` sources (plus
  `ResetExecutor`/`Utils`) never reference `EnvironmentAssessment`/`EnvironmentEvaluator`/
  `EnvironmentGuidance`/`EnvironmentProbe`/`admin.environment` (no aggregate wipe veto).
- Full suite: 578 tests / 60 suites at E2 completion (2026-12-31); 584 tests / 60 suites after F21
  review-6 fixes (2026-12-31); 589 tests / 61 suites after F22 Italian localization (2026-12-31),
  0 failures/errors/skips; existing tests remain green.
- `LocalizationParityTest` (F22, 5 tests): `values/strings.xml` and `values-it/strings.xml` key
  equality/no duplicates, non-blank values and matching positional placeholders; `AppTextDefaults`
  covers every resource key; `AppText` resolver returns localized text/args and falls back to
  English when uninstalled; Italian misleading "not initiated" reason is filtered when a timeout
  attempt is present and the ACK reports "not confirmed"; Italian clean Debug Mode blocked wording
  still reports no destructive work.

## 5. Milestone completion checklist

Before marking a milestone complete in `ROADMAP.md`:

- [ ] New/updated tests cover success, unsupported, failure, exception, and debug-blocked paths.
- [ ] `./gradlew testDebugUnitTest --no-daemon --console=plain` passes.
- [ ] `./gradlew assembleDebug --no-daemon --console=plain` passes in an environment with JDK 17+
      and Android SDK 36 (CI can provide this if local SDK is unavailable).
- [ ] Web tests pass if any web/generated asset inputs were touched (run them regardless when
      possible).
- [ ] No source/build-stack/dependency changes outside the milestone allowance; no copied code; no
      destructive operation or device use.
- [ ] `ROADMAP.md` checkboxes and evidence updated; `DECISIONS.md`/architecture docs updated for
      any semantic change.
- [ ] `git diff --stat` reviewed; generated build artifacts/local paths/secrets not staged.

## 6. On-device verification and tester program (approved tracks only)

No on-device wipe verification is part of Milestones A–D implementation/CI. The staged tester
program is defined in [`TESTER_GUIDE.md`](TESTER_GUIDE.md) and
[`TESTER_REPORT_TEMPLATE.md`](TESTER_REPORT_TEMPLATE.md) (D14/OPEN-2):

- **Track A — non-sacrificial hardware, non-destructive:** debug APK only, keep Debug Mode **ON**;
  verify triggers are blocked, direct-boot/locked-state behavior, UI/status, P2P pairing/blocked
  reset, remote blocked/status flows, and sanitized reports. Never become Device Owner on a primary
  device; do not disable Debug Mode.
- **Track B — sacrificial hardware, destructive:** explicit owner approval, dedicated device with no
  personal data/accounts/SIM, documented consent/plan, and the matrix across Android 7–16
  (API 24–36) and privilege combinations (Device Owner, legacy admin, Dhizuku, root, Shizuku,
  manual), including normal-mode idempotence and the accepted direct-boot at-least-once limitation
  (D13). Reports use the template and redact secrets/personal data.
- Until approved tester results are recorded, all device-specific confidence comes from fakes/unit
  tests plus `assembleDebug` compilation in CI. Automated post-review fix batches F1–F16, review-2
  F17–F19/F18-corr, review-3 F20-fix, and review-4 F20-fix2 are complete; the F20 independent
  verification gate is closed by review-5 **GO** (2026-12-29). The historical `v4.0.1` pre-release
  (tag `v4.0.1` at `57f8e11`; signed release + debug APKs/checksums) is unchanged; `v4.0.0` remains
  historical/OUTDATED/SUPERSEDED. Post-v4.0.1 E1 environment capability verification core, E2
  in-app setup guide UI, review-6 fixes F21 (D16), and F22 Italian localization are reviewed
  **GO** by review-7 on `4144bb1` (no Critical/High/Medium finding; Low-1/Low-2 fixed; Info-1..3
  documented non-blocking) and included in **v4.1.0** (`versionCode 47`, `versionName 4.1.0`;
  local 589 tests / 61 suites, 94 web tests, builds/signing/CI/publication evidence in 3.18 and
  `RELEASE.md`). `v4.1.0` is published as a GitHub pre-release (tag `v4.1.0` at `5713df8`, release id
  `505090452`, four assets verified after download). Parallel wipe scheduling is deferred to the
  next release (owner direction: external-file cleanup alongside a slow full-reset attempt, own
  data/cache last; recorded in `ROADMAP.md` and not implemented in v4.1.0). Stable promotion remains
  gated by the project owner's approval and owner-approved tester coverage/sign-off (D9/D14/OPEN-2);
  no stable promotion was performed; `v4.1.0` remains a pre-release.
