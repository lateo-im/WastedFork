# Verified Baseline Audit

Audit date: 2026-12-28. The workspace was empty at audit time; analysis and checks ran on clean
shallow clones at the exact commits below. No source files were changed, no devices/emulators/ADB
were used, and no destructive operation was executed. The published repository starts from these
upstream sources plus documentation only.

## 1. Provenance

| Project | Repository | Commit | Branch/tag | License |
| --- | --- | --- | --- | --- |
| Wasted (baseline) | <https://github.com/anonfaded/Wasted> | `6a9df0cf35d2c253700b00395205e8908ff21602` | `mod`, tag `v3.0.0` | GPL-3.0 |
| Déchaîner (reference) | <https://github.com/warleysr/dechainer> | `aa8b45f70610dcd393b8c6b4ed5e9ddb934bc2bc` | `main` | Apache-2.0 |
| OwnDroid (reference) | <https://github.com/BinTianqi/OwnDroid> | `5f945cc78ca7ce3aaa355a4429429d71c649541f` | `master` | GPL-3.0 |

Reference repositories were inspected read-only for architectural concepts. No code has been
copied into WastedFork. WastedFork itself is GPL-3.0 (`LICENSE`).

Baseline app configuration: `applicationId` / namespace `me.lucky.wasted`, `minSdk 24`,
`compileSdk 36`, `targetSdk 36`, version `3.0.0` (versionCode 44), Gradle wrapper 8.14.4,
AGP 8.13.2, Kotlin 2.4.21, Java/Kotlin target 17. Existing dependencies include Shizuku API/provider
13.1.5, Room, Tink, OkHttp, Supabase/Ktor, WorkManager, SQLCipher. Do not upgrade these.

## 2. Baseline behavior map

### 2.1 Reset gate and executor

- `app/src/main/java/me/lucky/wasted/admin/ResetExecutor.kt`
  - `ResetResult`: `Initiated`, `DebugBlocked`, `NotSupported`, `Failed`.
  - `ResetPort`: `getResetSupport()` + `wipeData()`; production adapter `DeviceAdminResetPort` wraps
    `DeviceAdminManager`.
  - `ResetExecutor` has a process-wide static `ReentrantLock` (`executionLock`), returns `Failed`
    for a concurrent duplicate, re-reads Debug Mode fail-closed, returns `DebugBlocked` with zero
    destructive calls if ON/unreadable, aborts with `NotSupported` when the aggregate port support
    is false, calls `wipeData()` exactly once, maps `IllegalStateException`/exceptions to `Failed`.
  - `ResetExecutor.create(ctx)` builds the single `DeviceAdminResetPort`.
- `app/src/main/java/me/lucky/wasted/admin/DeviceAdminManager.kt`
  - `getResetSupport()` returns unsupported whenever `!isActive()`, even if Shizuku or another path
    is available. On API < 34 active admin is supported; on API 34+ `canUseFullDeviceWipeApi()`
    (Device Owner or org-owned profile owner) is supported; otherwise it reports tiered best-effort
    support.
  - `getProtectionTier()`: 1 = API < 34 active admin or API 34+ Device Owner/org-owned profile
    owner; 2 = Shizuku connected; 3 = `MANAGE_EXTERNAL_STORAGE`; 4 = own data only.
  - `wipeData()` is one sequential chain:
    - `canUseFullDeviceWipeApi()` → `hardReset()`: API 34+ `dpm.wipeDevice(buildWipeDeviceFlags())`;
      API 29–33 branch `wipeData(flags | WIPE_RESET_PROTECTION_DATA)`; API < 29 `wipeData(0)` (the
      latter two are unreachable through `canUseFullDeviceWipeApi()` today because it requires
      API 34+).
    - API 14+ (UPSIDE_DOWN_CAKE/34+) not full-wipe-eligible: if Shizuku connected,
      `WastedApp.shizuku.runWipeCommands()` inside `try/catch`; then always `deepManualWipe()`
      (own `dataDir`/`cacheDir`, external public directories when `MANAGE_EXTERNAL_STORAGE`).
      Any uncaught exception in the Shizuku/manual steps aborts the rest of the chain.
    - API < 34: `dpm.wipeData(buildLegacyWipeFlags())` (does not call `hardReset()`).
  - Flags: `buildLegacyWipeFlags()` adds `WIPE_SILENTLY` on API 29+; `buildWipeDeviceFlags()` adds
    `WIPE_EUICC` on API 34+ when `prefs.isWipeEmbeddedSim` is true.
  - `lockNow()`: tries `lockPrivilegedNow()` then falls back to `dpm.lockNow()`.
  - `isOrgOwnedProfileOwner()`: API 30+, profile owner, and
    `isOrganizationOwnedDeviceWithManagedProfile`.
- `admin/DeviceAdminReceiver.kt`, `admin/DevicePolicyBootstrap.kt`, `admin/AdminProvisioningActivity.kt`
  handle active-admin bootstrap/messages and Android provisioning-mode activities; they do not wipe.

### 2.2 Shizuku and provisioning

- `app/src/main/java/me/lucky/wasted/shizuku/ShizukuManager.kt`
  - Lifecycle: `isRunning`, `hasPermission`, `isConnected`, `requestPermission`, `bindShell`,
    `unbindShell`.
  - `runWipeCommands()`: if shell is null it logs and returns silently; runs `sm fstrim &`
    fire-and-forget; enumerates non-system packages excluding Wasted and runs `pm clear <pkg>`
    ignoring individual exceptions and outputs; returns `Unit` with no failure status.
  - `setDeviceOwner()`: checks Shizuku/permission/shell, runs
    `dpm set-device-owner <component>` through the text shell, parses output strings
    (`Success`, `account`, `already`/`owner`, blank) into exceptions; no setup-complete bypass, no
    structured exit code, no final DPM ownership verification.
  - Account/profile helpers (`getAccountProviderPackages`, `disablePackage`, `enablePackage`,
    `getManagedProfiles`) are setup diagnostics, not to be used for automatic destructive cleanup.
- `app/src/main/java/me/lucky/wasted/shizuku/ShizukuShell.kt` and
  `app/src/main/aidl/me/lucky/wasted/IRemoteShell.aidl`
  - AIDL exposes a single `String executeNow(String command)`.
  - Shell runs `sh -c` and returns combined text prefixed with `ERROR:` or `EXCEPTION:`; no exit
    code, no timeout, no argv separation.
- Device Owner setup UI currently lives in `fragment/MainFragment.kt` and
  `p2p/P2PNetworkFragment.kt` and calls `ShizukuManager.setDeviceOwner()`. Existing
  `AdminProvisioningActivity`/receiver handle Android's provisioning intents. Manifest has
  `ShizukuProvider` and `ShizukuShell` (`:shizuku`, not exported) but no root service or Dhizuku
  components.

### 2.3 Local triggers

All local triggers converge on `Utils.fire(trigger, safe)` in `app/src/main/java/me/lucky/wasted/Utils.kt`:

- `trigger/application/ApplicationActivity.kt`, `trigger/broadcast/BroadcastReceiver.kt`,
  `trigger/notification/NotificationListenerService.kt`, `trigger/panic/PanicResponderActivity.kt`,
  `trigger/shortcut/ShortcutActivity.kt`, `trigger/tile/TileService.kt`, `trigger/usb/UsbReceiver.kt`,
  `trigger/lock/TimerCoordinator.kt` + `LockJobService.kt` (via `LockJobManager`/services), with
  `trigger/shared/ForegroundService.kt`/`ForegroundSubsystems.kt`/`RestartReceiver.kt` supporting
  the same flow. Trigger enum: `PANIC_KIT`, `TILE`, `SHORTCUT`, `BROADCAST`, `NOTIFICATION`, `LOCK`,
  `USB`, `APPLICATION`.
- `fire()` returns unless `prefs.isEnabled` and the trigger bit is set. It then constructs
  `DeviceAdminManager`, calls `admin.lockNow()` and (if `prefs.isWipeData && safe`) creates and
  executes `ResetExecutor` inside the **same `try` block**; `catch (SecurityException)` swallows
  both. Recast runs after the block if `prefs.isRecastEnabled && safe`.
- `TileService.onStartListening()` shows `STATE_INACTIVE` only if `prefs.isEnabled && admin.isActive()`,
  otherwise `STATE_UNAVAILABLE`; tile reset uses a delayed `fire(Trigger.TILE)`, while non-wipe tile
  calls `fire(Trigger.TILE, false)` immediately.

### 2.4 P2P

- `p2p/P2PController.kt` gates incoming message types on `isPairedPeer` (`peer.pairedAt > 0`) after
  existing transport/authentication and revocation handling; `RESET_COMMAND` calls
  `RemoteControlManager.handleResetCommandMessage(message)`.
- `p2p/protocol/RemoteControlManager.kt`
  - `handleResetCommandMessage`: if `prefs.remoteResetConfirmationEnabled` is false, calls
    `executeLocalReset()` and sends ACK; if true, stores `_pendingReset` and waits for
    `confirmRemoteReset()` / `declineRemoteReset()` (local confirmation blocks wipe).
  - `executeLocalReset()` maps `ResetExecutor` results to `ResetExecutionResult` with
    `ackStatus` (`confirmed`, `debug_blocked`, `failed`); only `confirmed` is success.
  - `sendResetAck()` sends `RESET_ACK` via `sendToPeerWithRetry` after execution; failures are
    logged/ignored for local outcome.
- `p2p/protocol/SettingsSyncManager.kt`, `p2p/P2PNetworkFragment.kt` display/sync reset support,
  admin status, and the confirmation setting; `P2PNetworkFragment` also hosts Device Owner setup.

### 2.5 Remote management

- `remote/RemoteEngine.kt` wires `RemoteCommandProcessor` with:
  `resetSupported = { DeviceAdminManager(ctx).getResetSupport().isSupported }`;
  Debug Mode from `Preferences.new(ctx).isDebugMode` (normal) or `bootPolicy.debugMode`
  (direct boot); `reset` = `ResetExecutor.create(ctx)` or direct-boot `ResetExecutor` with
  `DeviceAdminResetPort`.
- `remote/domain/RemoteCommandProcessor.kt` (`force_reset`, `reset_timer`, `lock_now`,
  `debug_mode_on/off`):
  - `processPending()` runs under a mutex, calls `recoverInterrupted()` first (force-reset rows in
    `executing` are marked local `failed` with result `interrupted_before_reset`, never re-run),
    then processes `queued`/`received` rows.
  - Generic path sends server transition `queued → received` before handling; failures leave/fail
    the row.
  - `executeForceReset`: Debug Mode check → server transition `received → debug_blocked` and local
    terminal state if blocked; then `resetSupported()` gate (`rejected`/`reset_unsupported`);
    persist local `executing`; **require** server `received → executing`; re-read Debug Mode;
    **require** server `executing → reset_initiated`; persist local `reset_initiated`; emit event;
    call `reset()` once; return. Server failures mark local failed or leave pending, so a
    recognized command can be blocked by server state.
  - `recoverInterrupted` sends server transition on recovery; `RemoteEngine` direct-boot path
    uses boot-policy debug state.
- Support/status consumers found by search: `fragment/MainFragment.kt`,
  `p2p/P2PNetworkFragment.kt`, `p2p/protocol/SettingsSyncManager.kt`,
  `remote/data/LocalRemoteStatusProvider.kt`, `remote/data/DirectBootRemoteStatusProvider.kt`,
  `remote/RemoteEngine.kt`.

### 2.6 Debug Mode

- `Preferences.isDebugMode` defaults to `true` when missing, corrupt, or unreadable;
  `initializeDebugModeIfMissing()` writes `true` if absent. Baseline `ResetExecutorTest` verifies
  ON/unreadable blocks with zero wipe calls and "enabled before boundary" blocks the second check.
- `RemoteCommandProcessorTest` verifies Debug Mode blocks remote force reset before and at the
  boundary, and debug_mode commands are never gated by current Debug Mode.

### 2.7 Baseline unit tests

- JVM tests in `app/src/test/java/me/lucky/wasted/`: admin (`ResetExecutorTest`, 7 tests), remote
  (`RemoteCommandProcessorTest` and data/domain tests), P2P DB/pairing/security tests, testing
  helpers (`InMemorySharedPreferences`, `FakeRemoteCommandDao`, etc.). `testOptions.unitTests
  .returnDefaultValues = true`; tests are pure JUnit (no Robolectric dependency).
- Web dashboard tests in `web/tests/*.test.js` (16 files); baseline run passed 94/94.
- No instrumentation tests were run; none are needed for the JVM-test milestones.

## 3. Baseline defects the roadmap fixes

1. **Single chain / aggregate gate.** `ResetExecutor` calls one port; `DeviceAdminManager.wipeData()`
   holds the whole fallback chain in one method. `getResetSupport()` requires active Device Admin
   and is checked before any wipe, so Shizuku/root/Dhizuku/manual paths are blocked or never
   attempted when Device Admin is inactive; an exception in one branch skips later branches.
2. **Shizuku is unreliable and silent.** `runWipeCommands()` returns silently without a shell,
   launches `sm fstrim &`, ignores `pm clear` failures, and returns no status. `ShizukuShell`
   returns text (`ERROR:`/`EXCEPTION:`) instead of structured results; no timeouts.
3. **Device Owner provisioning is CLI-only and not verified.** Only `dpm set-device-owner` text
   output is parsed; no setup-complete handling/restoration, no privileged binder attempt, no final
   `isDeviceOwnerApp` confirmation, no idempotent already-owner path.
4. **Lock failure can skip wipe.** `Utils.fire()` wraps `lockNow()` and `ResetExecutor` in one
   `try`; a `SecurityException` from lock skips the wipe and recast.
5. **Tile and status are tied to Device Admin.** `TileService` marks the tile unavailable when
   Device Admin is inactive even if another wipe backend is ready; `MainFragment` only shows
   protection when `admin.isActive()`.
6. **P2P local confirmation blocks wipe.** `remoteResetConfirmationEnabled` queues reset and waits
   for a local UI decision; ACK is best-effort but the confirmation is mandatory.
7. **Remote server transitions gate a recognized command.** `executeForceReset` requires server
   transitions before invoking reset and marks/leaves commands failed/pending when they fail;
   `resetSupported` pre-rejects devices without Device Admin before the orchestrator can try
   fallbacks.
8. **No independent root or Dhizuku path.** Baseline has no root service, no Dhizuku client
   integration, no structured shell, and no best-effort fallback beyond Shizuku + manual cleanup.

## 4. Reference concepts (no code copying)

### 4.1 Déchaîner — Device Owner provisioning

Inspected `app/src/main/java/io/github/warleysr/dechainer/data/DeviceOwnerRepository.kt` (plus
`ShizukuRunner`, `DeviceAdmin`, build/test files) at commit `aa8b45f...`:

- Idempotent ownership check via `DevicePolicyManager.isDeviceOwnerApp`.
- Shizuku-wrapped DPM: reflect the DPM binder (`mService`) and wrap it with a Shizuku binder wrapper;
  invoke version-specific `setActiveAdmin`/`setDeviceOwner` signatures through the wrapped DPM.
- Snapshot `settings --user <userId> get secure user_setup_complete`, set it to `0` temporarily,
  restore it in `finally` and best-effort call `forceUpdateUserSetupComplete` through the wrapped
  DPM so the change is observed. Uses private/reflection APIs (`hiddenapibypass` in its build), so
  WastedFork must isolate/version-guard this and use the CLI fallback when unsupported.
- Fallback command `dpm set-device-owner <package>/.<Receiver>` via Shizuku shell; final
  authoritative check is `isDeviceOwnerApp`, not CLI text.

### 4.2 OwnDroid — privilege modes and Dhizuku

Inspected `feature/privilege/WorkingModesViewModel.kt`, `ActivationService.kt`, `PrivilegeHelper.kt`,
`DpmUtils.kt`, `feature/system/SystemViewModel.kt`, `WorkingModesScreen.kt`, manifest and version
catalog at commit `5f945cc...`:

- Activation via Shizuku UserService (`ActivationService`) or libsu `RootService` (`MyRootService`);
  activation service checks caller UID is 0 or 2000; uses `user_setup_complete` bypass and restore
  during Device Owner activation.
- Dhizuku mode: `Dhizuku.init(context)`, `Dhizuku.isPermissionGranted()`, owner component via
  `Dhizuku.getOwnerComponent()`, DPM binder wrapper through Dhizuku; client-only path in WastedFork.
- Wipe dispatch: API 34+ `dpm.wipeDevice(flags)`; otherwise `dpm.wipeData(flags, reason)` on API 28+
  or `dpm.wipeData(flags)`.
- Reference dependency coordinates/versions (candidates to verify in Milestone C, not added in A/B):
  `io.github.iamr0s:Dhizuku-API:2.6.0`, `com.github.topjohnwu.libsu:core:6.0.0`,
  `com.github.topjohnwu.libsu:service:6.0.0`, `org.lsposed.hiddenapibypass:hiddenapibypass:6.2`
  (hidden-API bypass only if strictly needed and isolated). OwnDroid also uses
  `Dhizuku-SERVER_API`; WastedFork explicitly does not adopt server mode.

## 5. Baseline verification results

| Check | Result | Notes |
| --- | --- | --- |
| Web tests (local audit) | **PASS 94/94** | `web/`: `node --test tests/*.test.js` with Node v24.20.0; 0 failed/skipped. Equivalent to `pnpm test`; pnpm was not on PATH in audit env. |
| Local audit `testDebugUnitTest` | **BLOCKED (environment)** | Default Java 8 fails configuration ("Dependency requires at least JVM runtime version 11"). With JDK 20 it stops at "SDK location not found" (no `ANDROID_HOME`, `local.properties`, `android.jar`, or `sdkmanager`). Not a diagnosed source/test failure. |
| Local audit `assembleDebug` | **BLOCKED (environment)** | Same missing Android SDK, failing at `:app:compileDebugJavaWithJavac` dependency resolution. Not a diagnosed source failure. |
| GitHub Actions Android CI [`52305465119`](https://github.com/lateo-im/WastedFork/actions/runs/52305465119) | **PASS** | Published baseline `f48ac9a` (docs/workflows only; upstream source unchanged): web tests, `testDebugUnitTest`, `assembleDebug` all succeeded. |
| GitHub Actions wrapper validation [`52305465168`](https://github.com/lateo-im/WastedFork/actions/runs/52305465168) | **PASS** | Gradle wrapper checksum validation succeeded. |

Commands, prerequisites, and the test matrix for new work are in [`VERIFICATION.md`](VERIFICATION.md).
