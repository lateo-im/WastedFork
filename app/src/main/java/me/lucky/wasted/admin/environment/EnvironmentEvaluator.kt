package me.lucky.wasted.admin.environment

/**
 * Pure environment capability evaluator for UI/status and the in-app setup guide (D16/E1).
 *
 * It contains no Android framework dependencies and never performs I/O. Its output is advisory:
 * it is never consulted by the wipe orchestrator/executor, triggers, or backends to veto or skip
 * a wipe. Each backend still self-checks in `attempt()`/readiness.
 */
object EnvironmentEvaluator {
    private const val ANDROID_14 = 34
    private const val ANDROID_11 = 30
    private const val ANDROID_8 = 26

    private const val DEVICE_OWNER_FINAL_WARNING =
        "Device Owner is final for this installation: Android blocks normal uninstall and " +
            "ownership cannot be removed from Settings; removing it normally requires a factory reset."
    private const val LEGACY_ADMIN_LIMITED_WARNING =
        "Legacy Device Admin full factory reset works only on Android 13 (API 33) or earlier; " +
            "on Android 14+ use Device Owner or Dhizuku for full reset."
    private const val SHIZUKU_BEST_EFFORT_WARNING =
        "Shizuku provides best-effort cleanup (app data clears and TRIM), not a full factory reset."
    private const val SHIZUKU_READ_ONLY_CHECK_WARNING =
        "The environment check is read-only and never starts Shizuku or requests permission; " +
            "permission is prompted only by the explicit setup action."
    private const val ROOT_BEST_EFFORT_WARNING =
        "Root provides best-effort cleanup only (app data/cache, external storage, TRIM), not a " +
            "full factory reset, and never prompts during a wipe."
    private const val MANUAL_NOT_FACTORY_RESET_WARNING =
        "Manual cleanup is partial and best-effort, not a factory reset; it does not erase other " +
            "apps' private data."

    fun evaluate(snapshot: EnvironmentSnapshot): EnvironmentAssessment =
        EnvironmentAssessment(
            snapshot = snapshot,
            paths = listOf(
                evaluateDeviceOwner(snapshot),
                evaluateLegacyAdmin(snapshot),
                evaluateDhizuku(snapshot),
                evaluateRoot(snapshot),
                evaluateShizuku(snapshot),
                evaluateManualFiles(snapshot),
                evaluateOwnData(snapshot),
            ),
        )

    private fun evaluateDeviceOwner(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val admin = snapshot.admin
        return when {
            admin.isDeviceOwner -> EnvironmentPathAssessment(
                path = EnvironmentPathId.DEVICE_OWNER,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "Wasted is Device Owner: full factory reset is available on any Android " +
                    "version supported by the app.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — Wasted is already Device Owner."),
                warnings = listOf(DEVICE_OWNER_FINAL_WARNING),
            )
            admin.isOrgOwnedProfileOwner && snapshot.sdkInt >= ANDROID_14 ->
                EnvironmentPathAssessment(
                    path = EnvironmentPathId.DEVICE_OWNER,
                    state = EnvironmentCapabilityState.READY,
                    noWipePossibility = NoWipePossibility.READY,
                    summary = "Wasted is an organization-owned profile owner: full factory reset is " +
                        "available on Android 14+.",
                    blockers = emptyList(),
                    steps = listOf(
                        "No setup is needed — Wasted is already an organization-owned profile owner.",
                    ),
                    warnings = listOf(
                        "Organization-owned profile owner management cannot be removed normally " +
                            "without removing the work profile or a factory reset.",
                    ),
                )
            admin.isOrgOwnedProfileOwner && snapshot.sdkInt < ANDROID_14 ->
                EnvironmentPathAssessment(
                    path = EnvironmentPathId.DEVICE_OWNER,
                    state = EnvironmentCapabilityState.UNSUPPORTED_API,
                    noWipePossibility = NoWipePossibility.NO_UNSUPPORTED_API,
                    summary = "Organization-owned profile owner full reset requires Android 14 " +
                        "(API 34) or newer; it is not available on ${snapshot.androidVersion}.",
                    blockers = listOf(
                        "${snapshot.androidVersion} does not support full wipe for an " +
                            "organization-owned profile owner; Device Owner is required on this API.",
                    ),
                    steps = listOf(
                        "On Android 13 or earlier, an active legacy Device Admin can still " +
                            "provide full factory reset.",
                        "On Android 14+, set up Wasted as Device Owner or use an active Dhizuku owner.",
                    ),
                    warnings = listOf(DEVICE_OWNER_FINAL_WARNING),
                )
            admin.isProfileOwner -> EnvironmentPathAssessment(
                path = EnvironmentPathId.DEVICE_OWNER,
                state = EnvironmentCapabilityState.UNAVAILABLE,
                noWipePossibility = NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
                summary = "Wasted is already a profile owner, not Device Owner; it cannot become " +
                    "Device Owner while an existing profile-owner enrollment is present.",
                blockers = listOf(
                    "Wasted is enrolled as a profile owner; an existing Device/Profile Owner " +
                        "cannot be replaced without removing the profile or a factory reset.",
                ),
                steps = listOf(
                    "Use the available best-effort/profile cleanup, or remove the managed profile " +
                        "or factory reset before setting Wasted as Device Owner.",
                ),
                warnings = listOf(DEVICE_OWNER_FINAL_WARNING),
            )
            else -> evaluateDeviceOwnerProvisioning(snapshot)
        }
    }

    private fun evaluateDeviceOwnerProvisioning(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val shizukuReady = snapshot.shizuku.isReady
        val otherOwnerPresent = snapshot.otherOwner == BlockerState.PRESENT
        if (otherOwnerPresent) {
            return EnvironmentPathAssessment(
                path = EnvironmentPathId.DEVICE_OWNER,
                state = EnvironmentCapabilityState.UNAVAILABLE,
                noWipePossibility = NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
                summary = "Another Device or Profile Owner is already active; Wasted cannot become " +
                    "Device Owner without a factory reset.",
                blockers = listOf(
                    "Another Device or Profile Owner is already present; Android does not allow " +
                        "replacing it without a factory reset.",
                ),
                steps = listOf(
                    "Use the existing owner's management, or factory reset the device if you want " +
                        "Wasted as Device Owner.",
                    "Other wipe backends (legacy admin on Android 13 or earlier, root, Shizuku, " +
                        "manual cleanup) remain available independently.",
                ),
                warnings = listOf(DEVICE_OWNER_FINAL_WARNING),
            )
        }

        val unknownBlocker = snapshot.accounts == BlockerState.UNKNOWN ||
            snapshot.managedProfiles == BlockerState.UNKNOWN ||
            snapshot.otherOwner == BlockerState.UNKNOWN
        val hasBlocker = snapshot.accounts == BlockerState.PRESENT ||
            snapshot.managedProfiles == BlockerState.PRESENT
        val blockers = buildList {
            add("Wasted is not Device Owner yet.")
            if (snapshot.accounts == BlockerState.PRESENT) {
                add("Accounts are present on this device; remove them manually before provisioning.")
            }
            if (snapshot.managedProfiles == BlockerState.PRESENT) {
                add("A managed/work profile is present; remove it manually before provisioning.")
            }
            if (snapshot.accounts == BlockerState.UNKNOWN) {
                add(
                    "Account presence could not be verified without ready Shizuku; Android " +
                        "requires no accounts before Device Owner provisioning.",
                )
            }
            if (snapshot.managedProfiles == BlockerState.UNKNOWN) {
                add(
                    "Managed-profile presence could not be verified without ready Shizuku; " +
                        "Android requires no managed profiles before provisioning.",
                )
            }
            if (snapshot.otherOwner == BlockerState.UNKNOWN) {
                add(
                    "Another Device/Profile Owner could not be ruled out; Android rejects Device " +
                        "Owner provisioning if another owner exists.",
                )
            }
            if (!shizukuReady) {
                add("Shizuku is not ready; Device Owner provisioning requires Shizuku running, " +
                    "permitted, and connected.")
            }
        }
        val steps = buildList {
            if (!shizukuReady) {
                add("Set up Shizuku first:")
                addAll(shizukuSetupSteps(snapshot.shizuku, snapshot.sdkInt))
            }
            if (snapshot.accounts == BlockerState.PRESENT) {
                add(
                    "Remove all accounts manually under Settings → Accounts (including Google/work " +
                        "accounts), then reboot; Wasted never removes them automatically (D12).",
                )
            }
            if (snapshot.managedProfiles == BlockerState.PRESENT) {
                add(
                    "Remove the work/managed profile manually from Android Settings; Wasted never " +
                        "removes them automatically (D12).",
                )
            }
            if (unknownBlocker) {
                add(
                    "Verify there are no accounts, managed profiles, or other Device/Profile Owners; " +
                        "Wasted never removes them automatically (D12).",
                )
            }
            add("Open the in-app Device Owner setup guide and run the explicit provisioning flow.")
            add("Remember that Device Owner is final: normal removal requires a factory reset.")
        }
        val possibility = when {
            unknownBlocker -> NoWipePossibility.CONDITIONAL
            hasBlocker -> NoWipePossibility.YES_WITH_SETUP
            else -> NoWipePossibility.YES_WITH_SETUP
        }
        val summary = when {
            unknownBlocker ->
                "Device Owner setup via Shizuku is conditional: prerequisite state could not be " +
                    "fully verified."
            hasBlocker ->
                "Device Owner setup requires manually removing accounts/managed profiles first " +
                    "(no automatic cleanup), then provisioning via Shizuku."
            !shizukuReady ->
                "Device Owner can be set up after enabling Shizuku; no wipe is normally required " +
                    "when the prerequisites are met."
            else ->
                "Device Owner can be set up via Shizuku if there are no accounts, managed " +
                    "profiles, or other Device/Profile Owners."
        }
        return EnvironmentPathAssessment(
            path = EnvironmentPathId.DEVICE_OWNER,
            state = EnvironmentCapabilityState.SETUP_NEEDED,
            noWipePossibility = possibility,
            summary = summary,
            blockers = blockers,
            steps = steps,
            warnings = listOf(DEVICE_OWNER_FINAL_WARNING),
        )
    }

    private fun evaluateLegacyAdmin(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.LEGACY_ADMIN
        return when {
            snapshot.sdkInt >= ANDROID_14 -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.UNSUPPORTED_API,
                noWipePossibility = NoWipePossibility.NO_UNSUPPORTED_API,
                summary = "Legacy Device Admin cannot perform a full factory reset on Android 14 " +
                    "(API 34) or newer.",
                blockers = listOf(
                    "${snapshot.androidVersion} rejects full factory reset from a legacy Device " +
                        "Admin; Device Owner or Dhizuku is required for full reset.",
                ),
                steps = listOf(
                    "Do not enable legacy Device Admin for full factory reset on Android 14+.",
                    "Use Device Owner or Dhizuku for full reset; root, Shizuku, and manual cleanup " +
                        "remain best-effort backends.",
                ),
                warnings = listOf(
                    "Activating legacy Device Admin on Android 14+ still allows lock/management " +
                        "but does not provide a full factory reset.",
                ),
            )
            snapshot.admin.isDeviceAdminActive -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "Legacy Device Admin is active: full factory reset is available on " +
                    "Android 13 or earlier.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — legacy Device Admin is already active."),
                warnings = listOf(LEGACY_ADMIN_LIMITED_WARNING),
            )
            else -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.SETUP_NEEDED,
                noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                summary = "Legacy Device Admin can be activated without a wipe to enable full " +
                    "factory reset on Android 13 or earlier.",
                blockers = listOf("Wasted legacy Device Admin is not active."),
                steps = listOf(
                    "Enable Wasted as a Device Admin from the app Setup guide/switch.",
                    "On Android 13 or earlier an active legacy Device Admin can request a full " +
                        "factory reset.",
                ),
                warnings = listOf(LEGACY_ADMIN_LIMITED_WARNING),
            )
        }
    }

    private fun evaluateDhizuku(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.DHIZUKU
        val dhizuku = snapshot.dhizuku
        if (snapshot.sdkInt < ANDROID_8) {
            return EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.UNSUPPORTED_API,
                noWipePossibility = NoWipePossibility.NO_UNSUPPORTED_API,
                summary = "Dhizuku requires Android 8.0 (API 26) or newer; it is not supported on " +
                    "${snapshot.androidVersion}.",
                blockers = listOf(
                    "${snapshot.androidVersion} is below Dhizuku's minimum API 26.",
                ),
                steps = listOf(
                    "Use legacy Device Admin on Android 13 or earlier, or another available backend; " +
                        "Dhizuku cannot be used on this Android version.",
                ),
                warnings = listOf(
                    "Do not install or activate Dhizuku for this device running an unsupported API.",
                ),
            )
        }
        return when {
            dhizuku.initialized && dhizuku.permissionGranted -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "Dhizuku owner is active and Wasted permission is granted: full factory " +
                    "reset is available through Dhizuku.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — Dhizuku is already active and permitted."),
                warnings = listOf(
                    "Dhizuku is an external Device Owner; keep it active. Wasted only uses the " +
                        "granted permission and never prompts during a wipe.",
                ),
            )
            dhizuku.initialized && !dhizuku.permissionGranted -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.SETUP_NEEDED,
                noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                summary = "Dhizuku is active as owner; grant Wasted permission to arm full factory " +
                    "reset (no wipe needed).",
                blockers = listOf("Wasted does not have Dhizuku permission."),
                steps = listOf(
                    "Open the app Setup guide and tap Grant Dhizuku Permission.",
                    "Allow the Dhizuku permission dialog; no wipe or reinstallation is required.",
                ),
                warnings = listOf(
                    "Dhizuku permission must be granted explicitly by the user and is never " +
                        "requested by the environment check or during a wipe.",
                ),
            )
            else -> {
                val otherOwnerPresent = snapshot.otherOwner == BlockerState.PRESENT
                val possibility = if (otherOwnerPresent) {
                    NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE
                } else {
                    NoWipePossibility.CONDITIONAL
                }
                val blockers = buildList {
                    add(
                        if (dhizuku.installed) {
                            "Dhizuku is installed but not active as Device Owner (or its service " +
                                "is unavailable) and Wasted permission is missing."
                        } else {
                            "Dhizuku is not installed or not active as Device Owner and Wasted " +
                                "permission is missing."
                        },
                    )
                    if (otherOwnerPresent) {
                        add(
                            "An existing Device/Profile Owner (or an inactive Dhizuku owner) is " +
                                "present; ownership cannot be replaced without a factory reset.",
                        )
                    }
                }
                val steps = buildList {
                    if (!dhizuku.installed) {
                        add(
                            "Install Dhizuku only if you intend to use it; installing it alone " +
                                "does not make Wasted owner or grant any privilege.",
                        )
                    }
                    add(
                        "Dhizuku must already be Device Owner through its own external setup on a " +
                            "device with no accounts, no managed profiles, and no other " +
                            "Device/Profile Owner; Wasted cannot appoint Dhizuku as Device Owner.",
                    )
                    if (otherOwnerPresent) {
                        add(
                            "If another owner is present, a factory reset is typically required " +
                                "before Dhizuku can become Device Owner. If Dhizuku is already the " +
                                "owner, open Dhizuku and make sure it is running, then retry.",
                        )
                    }
                    add(
                        "After Dhizuku is active as owner, open the Wasted Setup guide and grant " +
                            "Dhizuku permission explicitly.",
                    )
                }
                EnvironmentPathAssessment(
                    path = path,
                    state = EnvironmentCapabilityState.UNAVAILABLE,
                    noWipePossibility = possibility,
                    summary = "Dhizuku is not active as Device Owner; installing Dhizuku alone does " +
                        "not grant privileges and Wasted cannot make Dhizuku Device Owner.",
                    blockers = blockers,
                    steps = steps,
                    warnings = listOf(
                        "Installing Dhizuku alone does not make Wasted owner or grant privileges; " +
                            "Dhizuku is usable only once it is already active as owner and Wasted " +
                            "permission is granted.",
                        "Wasted cannot appoint Dhizuku as Device Owner; external Dhizuku setup " +
                            "requires Device Owner prerequisites.",
                    ),
                )
            }
        }
    }

    private fun evaluateRoot(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.ROOT
        val root = snapshot.root
        return when {
            root.granted -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "Root access is already granted: best-effort root cleanup (app data/cache, " +
                    "external storage, TRIM) is available.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — root access is already granted."),
                warnings = listOf(ROOT_BEST_EFFORT_WARNING),
            )
            root.managerInstalled -> {
                val manager = root.managerName?.takeIf { it.isNotBlank() } ?: "root manager"
                EnvironmentPathAssessment(
                    path = path,
                    state = EnvironmentCapabilityState.SETUP_NEEDED,
                    noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                    summary = "A root manager ($manager) is detected, but Wasted root access is not " +
                        "granted; grant it explicitly without a wipe.",
                    blockers = listOf("Root access is not granted for Wasted ($manager detected)."),
                    steps = listOf(
                        "Open the app Setup guide and tap Grant Root to request access from $manager.",
                        "Allow root access for Wasted in the root manager prompt; no wipe is required.",
                    ),
                    warnings = listOf(
                        "Granting root is an explicit setup action; the environment check itself " +
                            "never prompts. " + ROOT_BEST_EFFORT_WARNING,
                    ),
                )
            }
            else -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.UNAVAILABLE,
                noWipePossibility = NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
                summary = "Root is not granted and no known root manager was detected.",
                blockers = listOf(
                    "Root access is not granted and no known root manager (Magisk, KernelSU, or " +
                        "APatch) was detected.",
                ),
                steps = listOf(
                    "If this device is already rooted with another manager, open the app Setup guide " +
                        "and grant root explicitly.",
                    "Otherwise obtaining root typically requires unlocking the bootloader and " +
                        "flashing a custom boot image, which usually wipes user data.",
                ),
                warnings = listOf(
                    "Getting root typically requires an unlocked bootloader/flash that wipes the " +
                        "device; it is not a no-wipe installation path. The environment check " +
                        "never prompts for root.",
                    ROOT_BEST_EFFORT_WARNING,
                ),
            )
        }
    }

    private fun evaluateShizuku(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.SHIZUKU
        val shizuku = snapshot.shizuku
        val warnings = listOf(SHIZUKU_BEST_EFFORT_WARNING, SHIZUKU_READ_ONLY_CHECK_WARNING)
        if (shizuku.isReady) {
            return EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "Shizuku is running, permitted, and the shell is connected: best-effort " +
                    "cleanup (app data clears + TRIM) is available.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — Shizuku shell is ready."),
                warnings = warnings,
            )
        }
        val blocker = when {
            !shizuku.installed && !shizuku.running -> "Shizuku is not installed."
            !shizuku.running -> "Shizuku is installed but not running."
            !shizuku.permissionGranted -> "Wasted lacks Shizuku permission."
            else -> "Shizuku shell is not connected yet."
        }
        val summary = when {
            !shizuku.installed && !shizuku.running ->
                "Shizuku is not installed; installing and activating it does not require a wipe."
            !shizuku.running ->
                "Shizuku is installed but not running; starting it does not require a wipe."
            !shizuku.permissionGranted ->
                "Shizuku is running but Wasted permission is not granted; grant it without a wipe."
            else ->
                "Shizuku is running and permitted; waiting for the shell connection."
        }
        return EnvironmentPathAssessment(
            path = path,
            state = EnvironmentCapabilityState.SETUP_NEEDED,
            noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
            summary = summary,
            blockers = listOf(blocker),
            steps = shizukuSetupSteps(shizuku, snapshot.sdkInt),
            warnings = warnings,
        )
    }

    private fun shizukuSetupSteps(shizuku: ShizukuEnvironment, sdkInt: Int): List<String> =
        buildList {
            if (!shizuku.installed && !shizuku.running) {
                add("Install Shizuku from the Play Store or the official GitHub releases.")
            }
            if (!shizuku.running) {
                if (sdkInt >= ANDROID_11) {
                    add("Enable Developer Options and Wireless Debugging in Android Settings.")
                    add(
                        "Open Shizuku and start it via Wireless Debugging, following the pairing " +
                            "steps.",
                    )
                } else {
                    add(
                        "On Android 10 or earlier there is no Wireless Debugging: start Shizuku " +
                            "via ADB from a PC (or with root if available).",
                    )
                }
                add("Open the Shizuku app to confirm the service is running.")
            }
            if (shizuku.running && !shizuku.permissionGranted) {
                add(
                    "Open the Wasted Setup guide and tap Grant Permission, then allow the Shizuku " +
                        "permission dialog.",
                )
            } else if (!shizuku.running && !shizuku.permissionGranted) {
                add(
                    "After Shizuku is running, open the Wasted Setup guide and grant Wasted " +
                        "permission in the Shizuku dialog.",
                )
            }
            if (shizuku.running && shizuku.permissionGranted && !shizuku.shellConnected) {
                add(
                    "Wait a moment for the Shizuku shell to connect; if it does not, open Shizuku " +
                        "and restart its service.",
                )
                add("Return to the Wasted Setup guide and re-check Shizuku status.")
            }
            if (isEmpty()) {
                add("Open the Wasted Setup guide and check Shizuku status again.")
            }
        }

    private fun evaluateManualFiles(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.MANUAL_FILES
        val permission = storagePermissionLabel(snapshot.sdkInt)
        if (snapshot.hasExternalStorageAccess) {
            return EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = "External storage access ($permission) is granted: partial manual " +
                    "deletion of public files is available.",
                blockers = emptyList(),
                steps = listOf("No setup is needed — external storage access is already granted."),
                warnings = listOf(MANUAL_NOT_FACTORY_RESET_WARNING),
            )
        }
        val steps = if (snapshot.sdkInt >= ANDROID_11) {
            listOf(
                "Open the app Setup guide and tap Grant Files Access.",
                "Allow All Files Access in Android Settings for Wasted; no wipe is required.",
            )
        } else {
            listOf(
                "Open the app Setup guide and allow the storage permission request.",
                "Grant the legacy storage permission (WRITE_EXTERNAL_STORAGE); no wipe is required.",
            )
        }
        return EnvironmentPathAssessment(
            path = path,
            state = EnvironmentCapabilityState.SETUP_NEEDED,
            noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
            summary = "External storage access is not granted; $permission can be enabled " +
                "without a wipe for partial manual file cleanup.",
            blockers = listOf("External storage access ($permission) is not granted."),
            steps = steps,
            warnings = listOf(MANUAL_NOT_FACTORY_RESET_WARNING),
        )
    }

    private fun evaluateOwnData(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment =
        EnvironmentPathAssessment(
            path = EnvironmentPathId.OWN_DATA,
            state = EnvironmentCapabilityState.READY,
            noWipePossibility = NoWipePossibility.READY,
            summary = "Wasted's own app data and cache cleanup is always available without any " +
                "privilege on ${snapshot.androidVersion}.",
            blockers = emptyList(),
            steps = listOf("No setup is needed — own app data cleanup is always available."),
            warnings = listOf(
                "Own-data cleanup only removes Wasted's own data/cache and is best-effort, not a " +
                    "factory reset.",
            ),
        )

    private fun storagePermissionLabel(sdkInt: Int): String =
        if (sdkInt >= ANDROID_11) {
            "All Files Access (MANAGE_EXTERNAL_STORAGE)"
        } else {
            "legacy storage permission (WRITE_EXTERNAL_STORAGE)"
        }
}
