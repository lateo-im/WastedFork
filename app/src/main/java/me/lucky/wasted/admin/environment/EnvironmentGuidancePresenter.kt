package me.lucky.wasted.admin.environment

import me.lucky.wasted.i18n.AppText

/**
 * Pure presentation logic for the in-app environment and setup guide (D16/E2).
 *
 * It consumes an [EnvironmentAssessment] produced by [EnvironmentEvaluator] and produces ordered,
 * compact, testable guidance for the UI. It performs no I/O and has no Android framework
 * dependencies. The guide is advisory only: it never vetoes a wipe attempt and is never consulted
 * by orchestration, triggers, or backends.
 */
enum class EnvironmentGuideAction {
    NONE,
    DEVICE_OWNER_PROVISION,
    DEVICE_OWNER_SHIZUKU_PREREQ,
    SHIZUKU_DOWNLOAD,
    SHIZUKU_OPEN,
    SHIZUKU_GRANT_PERMISSION,
    SHIZUKU_RECHECK,
    DHIZUKU_GRANT_PERMISSION,
    DHIZUKU_CHECK,
    ROOT_ACTION,
    FILES_ACCESS_REQUEST,
}

data class EnvironmentPathGuidance(
    val path: EnvironmentPathId,
    val title: String,
    val state: EnvironmentCapabilityState,
    val stateLabel: String,
    val possibilityLabel: String,
    val summary: String,
    val blockers: List<String>,
    val steps: List<String>,
    val warnings: List<String>,
    val recommendedAction: String,
    val actionLabel: String?,
    val action: EnvironmentGuideAction,
) {
    val compactLine: String
        get() = AppText.text(
            "env_compact_line",
            title,
            stateLabel,
            possibilityLabel,
        )
}

data class EnvironmentGuidance(
    val snapshot: EnvironmentSnapshot,
    val deviceOwner: EnvironmentPathGuidance,
    val otherPaths: List<EnvironmentPathGuidance>,
    val allPaths: List<EnvironmentPathGuidance>,
    val deviceOwnerCallout: String,
    val advisoryNote: String = EnvironmentGuidancePresenter.ADVISORY_NOTE,
)

object EnvironmentGuidancePresenter {
    private fun t(key: String, vararg args: Any?): String = AppText.text(key, *args)

    val ADVISORY_NOTE: String
        get() = t("env_advisory_note")

    val DEVICE_OWNER_PREFERRED_NOTE: String
        get() = t("env_do_preferred_note")

    val DEVICE_OWNER_READY_NOTE: String
        get() = t("env_do_ready_note")

    val DEVICE_OWNER_ORG_READY_NOTE: String
        get() = t("env_do_org_ready_note")

    val DEVICE_OWNER_SETUP_BRIDGE_NOTE: String
        get() = t("env_do_setup_bridge_note")

    val DEVICE_OWNER_SETUP_BRIDGE_SHIZUKU_NOT_READY_NOTE: String
        get() = t("env_do_setup_bridge_shizuku_not_ready_note")

    val DEVICE_OWNER_OTHER_OWNER_BLOCKED_NOTE: String
        get() = t("env_do_other_owner_blocked_note")

    val DEVICE_OWNER_PROFILE_OWNER_BLOCKED_NOTE: String
        get() = t("env_do_profile_owner_blocked_note")

    val DEVICE_OWNER_ORG_UNSUPPORTED_NOTE: String
        get() = t("env_do_org_unsupported_note")

    private val PATH_ORDER = listOf(
        EnvironmentPathId.DEVICE_OWNER,
        EnvironmentPathId.LEGACY_ADMIN,
        EnvironmentPathId.DHIZUKU,
        EnvironmentPathId.ROOT,
        EnvironmentPathId.SHIZUKU,
        EnvironmentPathId.MANUAL_FILES,
        EnvironmentPathId.OWN_DATA,
    )

    private fun pathTitle(path: EnvironmentPathId): String = when (path) {
        EnvironmentPathId.DEVICE_OWNER -> t("env_path_title_do")
        EnvironmentPathId.LEGACY_ADMIN -> t("env_path_title_legacy")
        EnvironmentPathId.DHIZUKU -> t("env_path_title_dhizuku")
        EnvironmentPathId.ROOT -> t("env_path_title_root")
        EnvironmentPathId.SHIZUKU -> t("env_path_title_shizuku")
        EnvironmentPathId.MANUAL_FILES -> t("env_path_title_manual")
        EnvironmentPathId.OWN_DATA -> t("env_path_title_own")
    }

    fun present(assessment: EnvironmentAssessment): EnvironmentGuidance {
        val order = PATH_ORDER.withIndex().associate { (index, id) -> id to index }
        val ordered = assessment.paths.sortedBy { order[it.path] ?: Int.MAX_VALUE }
        val guidancePaths = ordered.map { presentPath(it, assessment.snapshot) }
        val deviceOwner = guidancePaths.firstOrNull { it.path == EnvironmentPathId.DEVICE_OWNER }
            ?: presentPath(missingDeviceOwnerPath(), assessment.snapshot)
        val all = if (guidancePaths.any { it.path == EnvironmentPathId.DEVICE_OWNER }) {
            guidancePaths
        } else {
            listOf(deviceOwner) + guidancePaths
        }
        return EnvironmentGuidance(
            snapshot = assessment.snapshot,
            deviceOwner = deviceOwner,
            otherPaths = all.filter { it.path != EnvironmentPathId.DEVICE_OWNER },
            allPaths = all,
            deviceOwnerCallout = deviceOwnerCallout(assessment.snapshot, deviceOwner),
        )
    }

    fun stateLabel(state: EnvironmentCapabilityState): String = when (state) {
        EnvironmentCapabilityState.READY -> t("env_state_ready")
        EnvironmentCapabilityState.SETUP_NEEDED -> t("env_state_setup_needed")
        EnvironmentCapabilityState.UNAVAILABLE -> t("env_state_unavailable")
        EnvironmentCapabilityState.UNSUPPORTED_API -> t("env_state_unsupported")
    }

    fun possibilityLabel(possibility: NoWipePossibility): String = when (possibility) {
        NoWipePossibility.READY -> t("env_possibility_ready")
        NoWipePossibility.YES_WITH_SETUP -> t("env_possibility_yes_with_setup")
        NoWipePossibility.CONDITIONAL -> t("env_possibility_conditional")
        NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE -> t("env_possibility_requires_wipe")
        NoWipePossibility.NO_UNSUPPORTED_API -> t("env_possibility_unsupported")
    }

    fun formatListSection(title: String, items: List<String>): String =
        if (items.isEmpty()) {
            ""
        } else {
            "$title\n" + items.joinToString("\n") { "• $it" }
        }

    fun formatDetails(guidance: EnvironmentPathGuidance): String = buildString {
        appendLine(t("env_details_state_line", guidance.stateLabel, guidance.possibilityLabel))
        appendLine()
        appendLine(guidance.summary)
        if (guidance.blockers.isNotEmpty()) {
            appendLine()
            appendLine(t("env_details_blockers_header"))
            guidance.blockers.forEach { appendLine("• $it") }
        }
        if (guidance.steps.isNotEmpty()) {
            appendLine()
            appendLine(t("env_details_steps_header"))
            guidance.steps.forEach { appendLine("• $it") }
        }
        if (guidance.warnings.isNotEmpty()) {
            appendLine()
            appendLine(t("env_details_warnings_header"))
            guidance.warnings.forEach { appendLine("• $it") }
        }
        appendLine()
        append(t("env_details_recommended_action", guidance.recommendedAction))
    }

    fun deviceOwnerPreconditionMessage(guidance: EnvironmentGuidance): String {
        val path = guidance.deviceOwner
        return buildString {
            appendLine(t("env_precondition_intro"))
            appendLine(t("env_precondition_bridge"))
            if (path.blockers.isNotEmpty()) {
                appendLine()
                appendLine(t("env_precondition_current_blockers"))
                path.blockers.forEach { appendLine("• $it") }
            }
            if (path.steps.isNotEmpty()) {
                appendLine()
                appendLine(t("env_precondition_steps"))
                path.steps.forEach { appendLine("• $it") }
            }
            appendLine()
            append(t("env_precondition_finish"))
        }
    }

    private fun presentPath(
        path: EnvironmentPathAssessment,
        snapshot: EnvironmentSnapshot,
    ): EnvironmentPathGuidance {
        val action = actionFor(path, snapshot)
        return EnvironmentPathGuidance(
            path = path.path,
            title = pathTitle(path.path),
            state = path.state,
            stateLabel = stateLabel(path.state),
            possibilityLabel = possibilityLabel(path.noWipePossibility),
            summary = path.summary.ifBlank { t("env_no_summary") },
            blockers = path.blockers,
            steps = path.steps,
            warnings = path.warnings,
            recommendedAction = recommendedAction(path, snapshot),
            actionLabel = action.second,
            action = action.first,
        )
    }

    private fun actionFor(
        path: EnvironmentPathAssessment,
        snapshot: EnvironmentSnapshot,
    ): Pair<EnvironmentGuideAction, String?> = when (path.path) {
        EnvironmentPathId.DEVICE_OWNER -> deviceOwnerAction(path, snapshot)
        EnvironmentPathId.LEGACY_ADMIN -> EnvironmentGuideAction.NONE to null
        EnvironmentPathId.DHIZUKU -> when (path.state) {
            EnvironmentCapabilityState.SETUP_NEEDED ->
                EnvironmentGuideAction.DHIZUKU_GRANT_PERMISSION to t("env_action_grant_dhizuku")
            else -> EnvironmentGuideAction.DHIZUKU_CHECK to t("env_action_check_dhizuku")
        }
        EnvironmentPathId.ROOT -> EnvironmentGuideAction.ROOT_ACTION to when {
            snapshot.root.granted -> t("env_action_recheck_root")
            snapshot.root.managerInstalled -> t("env_action_grant_root")
            else -> t("env_action_grant_root_if_rooted")
        }
        EnvironmentPathId.SHIZUKU -> when {
            path.state == EnvironmentCapabilityState.READY -> EnvironmentGuideAction.NONE to null
            !snapshot.shizuku.installed && !snapshot.shizuku.running ->
                EnvironmentGuideAction.SHIZUKU_DOWNLOAD to t("env_action_download_shizuku")
            !snapshot.shizuku.running ->
                EnvironmentGuideAction.SHIZUKU_OPEN to t("env_action_open_shizuku")
            !snapshot.shizuku.permissionGranted ->
                EnvironmentGuideAction.SHIZUKU_GRANT_PERMISSION to t("env_action_grant_permission")
            else -> EnvironmentGuideAction.SHIZUKU_RECHECK to t("env_action_recheck")
        }
        EnvironmentPathId.MANUAL_FILES -> if (path.state == EnvironmentCapabilityState.READY) {
            EnvironmentGuideAction.NONE to null
        } else {
            EnvironmentGuideAction.FILES_ACCESS_REQUEST to t("env_action_grant_files_access")
        }
        EnvironmentPathId.OWN_DATA -> EnvironmentGuideAction.NONE to null
    }

    private fun deviceOwnerAction(
        path: EnvironmentPathAssessment,
        snapshot: EnvironmentSnapshot,
    ): Pair<EnvironmentGuideAction, String?> {
        val admin = snapshot.admin
        val blockedByOwnership =
            (admin.isProfileOwner && !admin.isOrgOwnedProfileOwner) ||
                (admin.isOrgOwnedProfileOwner && snapshot.sdkInt < ANDROID_14) ||
                snapshot.otherOwner == BlockerState.PRESENT
        return when {
            path.state == EnvironmentCapabilityState.READY -> EnvironmentGuideAction.NONE to null
            path.state == EnvironmentCapabilityState.UNSUPPORTED_API ||
                path.state == EnvironmentCapabilityState.UNAVAILABLE ||
                blockedByOwnership -> EnvironmentGuideAction.NONE to null
            snapshot.shizuku.isReady ->
                EnvironmentGuideAction.DEVICE_OWNER_PROVISION to t("env_action_set_up_device_owner")
            else ->
                EnvironmentGuideAction.DEVICE_OWNER_SHIZUKU_PREREQ to
                    t("env_action_set_up_shizuku_first")
        }
    }

    private fun recommendedAction(
        path: EnvironmentPathAssessment,
        snapshot: EnvironmentSnapshot,
    ): String {
        return when (path.path) {
            EnvironmentPathId.DEVICE_OWNER -> when {
                path.state == EnvironmentCapabilityState.READY &&
                    snapshot.admin.isOrgOwnedProfileOwner &&
                    !snapshot.admin.isDeviceOwner -> t("env_recommended_do_org_active")
                path.state == EnvironmentCapabilityState.READY -> t("env_recommended_do_active")
                path.state == EnvironmentCapabilityState.UNSUPPORTED_API ->
                    t("env_recommended_do_unsupported")
                path.state == EnvironmentCapabilityState.UNAVAILABLE ->
                    t("env_recommended_do_unavailable")
                snapshot.shizuku.isReady -> t("env_recommended_do_setup")
                else -> t("env_recommended_do_complete_shizuku")
            }
            EnvironmentPathId.LEGACY_ADMIN -> when (path.state) {
                EnvironmentCapabilityState.READY -> t("env_recommended_legacy_active")
                EnvironmentCapabilityState.SETUP_NEEDED -> t("env_recommended_legacy_turn_on")
                else -> t("env_recommended_legacy_unsupported")
            }
            EnvironmentPathId.DHIZUKU -> when {
                path.state == EnvironmentCapabilityState.READY -> t("env_recommended_dhizuku_active")
                path.state == EnvironmentCapabilityState.SETUP_NEEDED ->
                    t("env_recommended_dhizuku_grant")
                path.state == EnvironmentCapabilityState.UNSUPPORTED_API ->
                    t("env_recommended_dhizuku_unsupported")
                else -> t("env_recommended_dhizuku_unavailable")
            }
            EnvironmentPathId.ROOT -> when {
                snapshot.root.granted -> t("env_recommended_root_granted")
                snapshot.root.managerInstalled -> t("env_recommended_root_grant")
                else -> t("env_recommended_root_absent")
            }
            EnvironmentPathId.SHIZUKU -> when {
                path.state == EnvironmentCapabilityState.READY -> t("env_recommended_shizuku_ready")
                !snapshot.shizuku.installed && !snapshot.shizuku.running ->
                    t("env_recommended_shizuku_download")
                !snapshot.shizuku.running -> t("env_recommended_shizuku_open")
                !snapshot.shizuku.permissionGranted -> t("env_recommended_shizuku_grant")
                else -> t("env_recommended_shizuku_wait")
            }
            EnvironmentPathId.MANUAL_FILES -> if (path.state == EnvironmentCapabilityState.READY) {
                t("env_recommended_files_ready")
            } else {
                t("env_recommended_files_grant")
            }
            EnvironmentPathId.OWN_DATA -> t("env_recommended_own_ready")
        }
    }

    private fun deviceOwnerCallout(
        snapshot: EnvironmentSnapshot,
        path: EnvironmentPathGuidance,
    ): String {
        val admin = snapshot.admin
        return when {
            admin.isDeviceOwner && path.state == EnvironmentCapabilityState.READY ->
                DEVICE_OWNER_READY_NOTE
            admin.isOrgOwnedProfileOwner &&
                snapshot.sdkInt >= ANDROID_14 &&
                path.state == EnvironmentCapabilityState.READY ->
                DEVICE_OWNER_ORG_READY_NOTE
            admin.isOrgOwnedProfileOwner && snapshot.sdkInt < ANDROID_14 ->
                DEVICE_OWNER_ORG_UNSUPPORTED_NOTE
            admin.isProfileOwner && !admin.isOrgOwnedProfileOwner ->
                DEVICE_OWNER_PROFILE_OWNER_BLOCKED_NOTE
            snapshot.otherOwner == BlockerState.PRESENT ->
                DEVICE_OWNER_OTHER_OWNER_BLOCKED_NOTE
            path.state == EnvironmentCapabilityState.SETUP_NEEDED ->
                if (snapshot.shizuku.isReady) {
                    DEVICE_OWNER_SETUP_BRIDGE_NOTE
                } else {
                    DEVICE_OWNER_SETUP_BRIDGE_SHIZUKU_NOT_READY_NOTE
                }
            else -> DEVICE_OWNER_SETUP_BRIDGE_NOTE
        }
    }

    private fun missingDeviceOwnerPath(): EnvironmentPathAssessment = EnvironmentPathAssessment(
        path = EnvironmentPathId.DEVICE_OWNER,
        state = EnvironmentCapabilityState.UNAVAILABLE,
        noWipePossibility = NoWipePossibility.CONDITIONAL,
        summary = t("env_missing_do_summary"),
        blockers = listOf(t("env_missing_do_blocker")),
        steps = listOf(t("env_missing_do_step")),
        warnings = listOf(t("env_missing_do_warning")),
    )

    private const val ANDROID_14 = 34
}
