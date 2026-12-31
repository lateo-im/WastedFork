package me.lucky.wasted.admin.environment

import me.lucky.wasted.i18n.AppText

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

    private fun t(key: String, vararg args: Any?): String = AppText.text(key, *args)

    private fun deviceOwnerFinalWarning(): String = t("env_warning_do_final")
    private fun legacyAdminLimitedWarning(): String = t("env_warning_legacy_admin_limited")
    private fun shizukuBestEffortWarning(): String = t("env_warning_shizuku_best_effort")
    private fun shizukuReadOnlyCheckWarning(): String = t("env_warning_shizuku_read_only_check")
    private fun rootBestEffortWarning(): String = t("env_warning_root_best_effort")
    private fun manualNotFactoryResetWarning(): String = t("env_warning_manual_not_factory_reset")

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
                summary = t("env_do_ready_summary"),
                blockers = emptyList(),
                steps = listOf(t("env_do_ready_step")),
                warnings = listOf(deviceOwnerFinalWarning()),
            )
            admin.isOrgOwnedProfileOwner && snapshot.sdkInt >= ANDROID_14 ->
                EnvironmentPathAssessment(
                    path = EnvironmentPathId.DEVICE_OWNER,
                    state = EnvironmentCapabilityState.READY,
                    noWipePossibility = NoWipePossibility.READY,
                    summary = t("env_do_org_ready_summary"),
                    blockers = emptyList(),
                    steps = listOf(t("env_do_org_ready_step")),
                    warnings = listOf(t("env_do_org_ready_warning")),
                )
            admin.isOrgOwnedProfileOwner && snapshot.sdkInt < ANDROID_14 ->
                EnvironmentPathAssessment(
                    path = EnvironmentPathId.DEVICE_OWNER,
                    state = EnvironmentCapabilityState.UNSUPPORTED_API,
                    noWipePossibility = NoWipePossibility.NO_UNSUPPORTED_API,
                    summary = t("env_do_org_unsupported_summary", snapshot.androidVersion),
                    blockers = listOf(
                        t("env_do_org_unsupported_blocker", snapshot.androidVersion),
                    ),
                    steps = listOf(
                        t("env_do_org_unsupported_step_legacy"),
                        t("env_do_org_unsupported_step_modern"),
                    ),
                    warnings = listOf(deviceOwnerFinalWarning()),
                )
            admin.isProfileOwner -> EnvironmentPathAssessment(
                path = EnvironmentPathId.DEVICE_OWNER,
                state = EnvironmentCapabilityState.UNAVAILABLE,
                noWipePossibility = NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
                summary = t("env_do_profile_owner_summary"),
                blockers = listOf(t("env_do_profile_owner_blocker")),
                steps = listOf(t("env_do_profile_owner_step")),
                warnings = listOf(deviceOwnerFinalWarning()),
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
                summary = t("env_do_other_owner_summary"),
                blockers = listOf(t("env_do_other_owner_blocker")),
                steps = listOf(
                    t("env_do_other_owner_step_use_existing"),
                    t("env_do_other_owner_step_other_backends"),
                ),
                warnings = listOf(deviceOwnerFinalWarning()),
            )
        }

        val unknownBlocker = snapshot.accounts == BlockerState.UNKNOWN ||
            snapshot.managedProfiles == BlockerState.UNKNOWN ||
            snapshot.otherOwner == BlockerState.UNKNOWN
        val hasBlocker = snapshot.accounts == BlockerState.PRESENT ||
            snapshot.managedProfiles == BlockerState.PRESENT
        val blockers = buildList {
            add(t("env_do_provision_blocker_not_owner"))
            if (snapshot.accounts == BlockerState.PRESENT) {
                add(t("env_do_provision_blocker_accounts"))
            }
            if (snapshot.managedProfiles == BlockerState.PRESENT) {
                add(t("env_do_provision_blocker_profile"))
            }
            if (snapshot.accounts == BlockerState.UNKNOWN) {
                add(t("env_do_provision_blocker_accounts_unknown"))
            }
            if (snapshot.managedProfiles == BlockerState.UNKNOWN) {
                add(t("env_do_provision_blocker_profile_unknown"))
            }
            if (snapshot.otherOwner == BlockerState.UNKNOWN) {
                add(t("env_do_provision_blocker_other_unknown"))
            }
            if (!shizukuReady) {
                add(t("env_do_provision_blocker_shizuku"))
            }
        }
        val steps = buildList {
            if (!shizukuReady) {
                add(t("env_do_provision_step_shizuku_first"))
                addAll(shizukuSetupSteps(snapshot.shizuku, snapshot.sdkInt))
            }
            if (snapshot.accounts == BlockerState.PRESENT) {
                add(t("env_do_provision_step_accounts_manual"))
            }
            if (snapshot.managedProfiles == BlockerState.PRESENT) {
                add(t("env_do_provision_step_profile_manual"))
            }
            if (unknownBlocker) {
                add(t("env_do_provision_step_verify_unknown"))
            }
            add(t("env_do_provision_step_open_guide"))
            add(t("env_do_provision_step_final"))
        }
        val possibility = when {
            unknownBlocker -> NoWipePossibility.CONDITIONAL
            hasBlocker -> NoWipePossibility.YES_WITH_SETUP
            else -> NoWipePossibility.YES_WITH_SETUP
        }
        val summary = when {
            unknownBlocker -> t("env_do_provision_summary_unknown")
            hasBlocker -> t("env_do_provision_summary_accounts")
            !shizukuReady -> t("env_do_provision_summary_shizuku")
            else -> t("env_do_provision_summary_ready")
        }
        return EnvironmentPathAssessment(
            path = EnvironmentPathId.DEVICE_OWNER,
            state = EnvironmentCapabilityState.SETUP_NEEDED,
            noWipePossibility = possibility,
            summary = summary,
            blockers = blockers,
            steps = steps,
            warnings = listOf(deviceOwnerFinalWarning()),
        )
    }

    private fun evaluateLegacyAdmin(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.LEGACY_ADMIN
        return when {
            snapshot.sdkInt >= ANDROID_14 -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.UNSUPPORTED_API,
                noWipePossibility = NoWipePossibility.NO_UNSUPPORTED_API,
                summary = t("env_legacy_unsupported_summary"),
                blockers = listOf(t("env_legacy_unsupported_blocker", snapshot.androidVersion)),
                steps = listOf(
                    t("env_legacy_unsupported_step_do_not_enable"),
                    t("env_legacy_unsupported_step_use_other"),
                ),
                warnings = listOf(t("env_legacy_unsupported_warning")),
            )
            snapshot.admin.isDeviceAdminActive -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = t("env_legacy_ready_summary"),
                blockers = emptyList(),
                steps = listOf(t("env_legacy_ready_step")),
                warnings = listOf(legacyAdminLimitedWarning()),
            )
            else -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.SETUP_NEEDED,
                noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                summary = t("env_legacy_setup_summary"),
                blockers = listOf(t("env_legacy_setup_blocker")),
                steps = listOf(
                    t("env_legacy_setup_step_enable"),
                    t("env_legacy_setup_step_android13"),
                ),
                warnings = listOf(legacyAdminLimitedWarning()),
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
                summary = t("env_dhizuku_unsupported_summary", snapshot.androidVersion),
                blockers = listOf(t("env_dhizuku_unsupported_blocker", snapshot.androidVersion)),
                steps = listOf(t("env_dhizuku_unsupported_step")),
                warnings = listOf(t("env_dhizuku_unsupported_warning")),
            )
        }
        return when {
            dhizuku.initialized && dhizuku.permissionGranted -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = t("env_dhizuku_ready_summary"),
                blockers = emptyList(),
                steps = listOf(t("env_dhizuku_ready_step")),
                warnings = listOf(t("env_dhizuku_ready_warning")),
            )
            dhizuku.initialized && !dhizuku.permissionGranted -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.SETUP_NEEDED,
                noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                summary = t("env_dhizuku_permission_summary"),
                blockers = listOf(t("env_dhizuku_permission_blocker")),
                steps = listOf(
                    t("env_dhizuku_permission_step_open_guide"),
                    t("env_dhizuku_permission_step_allow"),
                ),
                warnings = listOf(t("env_dhizuku_permission_warning")),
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
                            t("env_dhizuku_installed_blocker")
                        } else {
                            t("env_dhizuku_missing_blocker")
                        },
                    )
                    if (otherOwnerPresent) {
                        add(t("env_dhizuku_other_owner_blocker"))
                    }
                }
                val steps = buildList {
                    if (!dhizuku.installed) {
                        add(t("env_dhizuku_step_install"))
                    }
                    add(t("env_dhizuku_step_external"))
                    if (otherOwnerPresent) {
                        add(t("env_dhizuku_step_other_owner"))
                    }
                    add(t("env_dhizuku_step_grant_after"))
                }
                EnvironmentPathAssessment(
                    path = path,
                    state = EnvironmentCapabilityState.UNAVAILABLE,
                    noWipePossibility = possibility,
                    summary = t("env_dhizuku_unavailable_summary"),
                    blockers = blockers,
                    steps = steps,
                    warnings = listOf(
                        t("env_dhizuku_unavailable_warning_install"),
                        t("env_dhizuku_unavailable_warning_appoint"),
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
                summary = t("env_root_ready_summary"),
                blockers = emptyList(),
                steps = listOf(t("env_root_ready_step")),
                warnings = listOf(rootBestEffortWarning()),
            )
            root.managerInstalled -> {
                val manager = root.managerName?.takeIf { it.isNotBlank() }
                    ?: t("env_root_default_manager")
                EnvironmentPathAssessment(
                    path = path,
                    state = EnvironmentCapabilityState.SETUP_NEEDED,
                    noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
                    summary = t("env_root_manager_summary", manager),
                    blockers = listOf(t("env_root_manager_blocker", manager)),
                    steps = listOf(
                        t("env_root_manager_step1", manager),
                        t("env_root_manager_step2"),
                    ),
                    warnings = listOf(t("env_root_manager_warning")),
                )
            }
            else -> EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.UNAVAILABLE,
                noWipePossibility = NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
                summary = t("env_root_unavailable_summary"),
                blockers = listOf(t("env_root_unavailable_blocker")),
                steps = listOf(
                    t("env_root_unavailable_step_other_manager"),
                    t("env_root_unavailable_step_bootloader"),
                ),
                warnings = listOf(
                    t("env_root_unavailable_warning"),
                    rootBestEffortWarning(),
                ),
            )
        }
    }

    private fun evaluateShizuku(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment {
        val path = EnvironmentPathId.SHIZUKU
        val shizuku = snapshot.shizuku
        val warnings = listOf(shizukuBestEffortWarning(), shizukuReadOnlyCheckWarning())
        if (shizuku.isReady) {
            return EnvironmentPathAssessment(
                path = path,
                state = EnvironmentCapabilityState.READY,
                noWipePossibility = NoWipePossibility.READY,
                summary = t("env_shizuku_ready_summary"),
                blockers = emptyList(),
                steps = listOf(t("env_shizuku_ready_step")),
                warnings = warnings,
            )
        }
        val blocker = when {
            !shizuku.installed && !shizuku.running -> t("env_shizuku_blocker_not_installed")
            !shizuku.running -> t("env_shizuku_blocker_not_running")
            !shizuku.permissionGranted -> t("env_shizuku_blocker_no_permission")
            else -> t("env_shizuku_blocker_not_connected")
        }
        val summary = when {
            !shizuku.installed && !shizuku.running -> t("env_shizuku_summary_not_installed")
            !shizuku.running -> t("env_shizuku_summary_not_running")
            !shizuku.permissionGranted -> t("env_shizuku_summary_no_permission")
            else -> t("env_shizuku_summary_waiting")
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
                add(t("env_shizuku_step_install"))
            }
            if (!shizuku.running) {
                if (sdkInt >= ANDROID_11) {
                    add(t("env_shizuku_step_enable_wireless"))
                    add(t("env_shizuku_step_start_wireless"))
                } else {
                    add(t("env_shizuku_step_old_adb"))
                }
                add(t("env_shizuku_step_confirm_running"))
            }
            if (shizuku.running && !shizuku.permissionGranted) {
                add(t("env_shizuku_step_grant_running"))
            } else if (!shizuku.running && !shizuku.permissionGranted) {
                add(t("env_shizuku_step_grant_after_start"))
            }
            if (shizuku.running && shizuku.permissionGranted && !shizuku.shellConnected) {
                add(t("env_shizuku_step_wait_shell"))
                add(t("env_shizuku_step_recheck"))
            }
            if (isEmpty()) {
                add(t("env_shizuku_step_last_recheck"))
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
                summary = t("env_manual_ready_summary", permission),
                blockers = emptyList(),
                steps = listOf(t("env_manual_ready_step")),
                warnings = listOf(manualNotFactoryResetWarning()),
            )
        }
        val steps = if (snapshot.sdkInt >= ANDROID_11) {
            listOf(
                t("env_manual_step_open_guide"),
                t("env_manual_step_allow_files"),
            )
        } else {
            listOf(
                t("env_manual_step_allow_storage_request"),
                t("env_manual_step_grant_legacy"),
            )
        }
        return EnvironmentPathAssessment(
            path = path,
            state = EnvironmentCapabilityState.SETUP_NEEDED,
            noWipePossibility = NoWipePossibility.YES_WITH_SETUP,
            summary = t("env_manual_setup_summary", permission),
            blockers = listOf(t("env_manual_setup_blocker", permission)),
            steps = steps,
            warnings = listOf(manualNotFactoryResetWarning()),
        )
    }

    private fun evaluateOwnData(snapshot: EnvironmentSnapshot): EnvironmentPathAssessment =
        EnvironmentPathAssessment(
            path = EnvironmentPathId.OWN_DATA,
            state = EnvironmentCapabilityState.READY,
            noWipePossibility = NoWipePossibility.READY,
            summary = t("env_own_summary", snapshot.androidVersion),
            blockers = emptyList(),
            steps = listOf(t("env_own_step")),
            warnings = listOf(t("env_own_warning")),
        )

    private fun storagePermissionLabel(sdkInt: Int): String =
        if (sdkInt >= ANDROID_11) {
            t("env_manual_permission_all_files")
        } else {
            t("env_manual_permission_legacy")
        }
}
