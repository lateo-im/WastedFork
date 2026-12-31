package me.lucky.wasted.admin.environment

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
        get() = "$title — $stateLabel · $possibilityLabel"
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
    const val ADVISORY_NOTE: String =
        "This check is read-only guidance and status only; it is not a wipe veto. When a trigger " +
            "fires, every applicable backend still performs its own self-check and is attempted " +
            "in order, so unavailable paths never stop the remaining ones."

    const val DEVICE_OWNER_PREFERRED_NOTE: String =
        "Device Owner is the preferred full-reset path. Once Wasted is Device Owner, a trigger " +
            "uses Android's DevicePolicyManager directly and works on Android 14+ without Shizuku, " +
            "Dhizuku, or root. Shizuku is only needed as a setup bridge during provisioning setup."

    const val DEVICE_OWNER_READY_NOTE: String =
        "Device Owner is active. On a trigger, the wipe uses Android's DevicePolicyManager " +
            "directly and works on Android 14+ without Shizuku, Dhizuku, or root. Shizuku is only " +
            "a setup bridge for provisioning and is not needed for the wipe."

    const val DEVICE_OWNER_ORG_READY_NOTE: String =
        "Wasted is an organization-owned profile owner. On Android 14+, a trigger uses Android's " +
            "DevicePolicyManager directly and works without Shizuku, Dhizuku, or root. Shizuku is " +
            "not needed for the wipe."

    const val DEVICE_OWNER_SETUP_BRIDGE_NOTE: String =
        "Device Owner is the preferred full-reset path. Automatic provisioning in Wasted uses " +
            "Shizuku only as a setup bridge: Shizuku must be running, permitted, and connected " +
            "during setup. Once Wasted is Device Owner, a trigger uses Android's " +
            "DevicePolicyManager directly and works on Android 14+ without Shizuku, Dhizuku, or " +
            "root."

    const val DEVICE_OWNER_SETUP_BRIDGE_SHIZUKU_NOT_READY_NOTE: String =
        "$DEVICE_OWNER_SETUP_BRIDGE_NOTE Shizuku is not ready yet; complete the Shizuku setup " +
            "before provisioning."

    const val DEVICE_OWNER_OTHER_OWNER_BLOCKED_NOTE: String =
        "Wasted cannot become Device Owner while another Device or Profile Owner is present. " +
            "Replacing an existing owner typically requires a factory reset. Other available " +
            "backends remain independent."

    const val DEVICE_OWNER_PROFILE_OWNER_BLOCKED_NOTE: String =
        "Wasted is already a profile owner, not Device Owner, and cannot become Device Owner " +
            "while this enrollment exists. Removing the profile or resetting the device is " +
            "typically required."

    const val DEVICE_OWNER_ORG_UNSUPPORTED_NOTE: String =
        "Wasted is an organization-owned profile owner; full reset through this path requires " +
            "Android 14+ (API 34). On this Android version, use Device Owner or another available " +
            "path."

    private val PATH_ORDER = listOf(
        EnvironmentPathId.DEVICE_OWNER,
        EnvironmentPathId.LEGACY_ADMIN,
        EnvironmentPathId.DHIZUKU,
        EnvironmentPathId.ROOT,
        EnvironmentPathId.SHIZUKU,
        EnvironmentPathId.MANUAL_FILES,
        EnvironmentPathId.OWN_DATA,
    )

    private val PATH_TITLES = mapOf(
        EnvironmentPathId.DEVICE_OWNER to "Device Owner (preferred full reset)",
        EnvironmentPathId.LEGACY_ADMIN to "Legacy Device Admin (full reset on Android 13 or earlier)",
        EnvironmentPathId.DHIZUKU to "Dhizuku (full reset via external owner)",
        EnvironmentPathId.ROOT to "Root (best-effort cleanup)",
        EnvironmentPathId.SHIZUKU to "Shizuku / ADB (best-effort cleanup)",
        EnvironmentPathId.MANUAL_FILES to "Manual file access (partial cleanup)",
        EnvironmentPathId.OWN_DATA to "Wasted's own data (minimal cleanup)",
    )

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
        EnvironmentCapabilityState.READY -> "Ready"
        EnvironmentCapabilityState.SETUP_NEEDED -> "Setup needed"
        EnvironmentCapabilityState.UNAVAILABLE -> "Unavailable"
        EnvironmentCapabilityState.UNSUPPORTED_API -> "Not supported on this Android version"
    }

    fun possibilityLabel(possibility: NoWipePossibility): String = when (possibility) {
        NoWipePossibility.READY -> "Available now"
        NoWipePossibility.YES_WITH_SETUP -> "Can be set up without a wipe"
        NoWipePossibility.CONDITIONAL -> "Conditional — verify prerequisites"
        NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE -> "Typically requires a wipe"
        NoWipePossibility.NO_UNSUPPORTED_API -> "Not supported on this Android version"
    }

    fun formatListSection(title: String, items: List<String>): String =
        if (items.isEmpty()) {
            ""
        } else {
            "$title\n" + items.joinToString("\n") { "• $it" }
        }

    fun formatDetails(guidance: EnvironmentPathGuidance): String = buildString {
        appendLine("${guidance.stateLabel} — ${guidance.possibilityLabel}")
        appendLine()
        appendLine(guidance.summary)
        if (guidance.blockers.isNotEmpty()) {
            appendLine()
            appendLine("Blockers / reasons:")
            guidance.blockers.forEach { appendLine("• $it") }
        }
        if (guidance.steps.isNotEmpty()) {
            appendLine()
            appendLine("Recommended steps:")
            guidance.steps.forEach { appendLine("• $it") }
        }
        if (guidance.warnings.isNotEmpty()) {
            appendLine()
            appendLine("Warnings:")
            guidance.warnings.forEach { appendLine("• $it") }
        }
        appendLine()
        append("Recommended action: ${guidance.recommendedAction}")
    }

    fun deviceOwnerPreconditionMessage(guidance: EnvironmentGuidance): String {
        val path = guidance.deviceOwner
        return buildString {
            appendLine(
                "Device Owner is the preferred full-reset path, but automatic provisioning in " +
                    "Wasted requires Shizuku to be running, permitted, and connected during setup.",
            )
            appendLine(
                "Shizuku is only a setup bridge: once Wasted is Device Owner, a trigger uses " +
                    "Android's DevicePolicyManager directly and works on Android 14+ without " +
                    "Shizuku, Dhizuku, or root.",
            )
            if (path.blockers.isNotEmpty()) {
                appendLine()
                appendLine("Current blockers:")
                path.blockers.forEach { appendLine("• $it") }
            }
            if (path.steps.isNotEmpty()) {
                appendLine()
                appendLine("Steps:")
                path.steps.forEach { appendLine("• $it") }
            }
            appendLine()
            append(
                "Complete Shizuku setup, then return to this guide and tap Set up Device Owner.",
            )
        }
    }

    private fun presentPath(
        path: EnvironmentPathAssessment,
        snapshot: EnvironmentSnapshot,
    ): EnvironmentPathGuidance {
        val action = actionFor(path, snapshot)
        return EnvironmentPathGuidance(
            path = path.path,
            title = PATH_TITLES[path.path] ?: path.path.key,
            state = path.state,
            stateLabel = stateLabel(path.state),
            possibilityLabel = possibilityLabel(path.noWipePossibility),
            summary = path.summary.ifBlank { "No summary is available for this path." },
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
                EnvironmentGuideAction.DHIZUKU_GRANT_PERMISSION to "Grant Dhizuku Permission"
            else -> EnvironmentGuideAction.DHIZUKU_CHECK to "Check Dhizuku"
        }
        EnvironmentPathId.ROOT -> EnvironmentGuideAction.ROOT_ACTION to when {
            snapshot.root.granted -> "Recheck Root"
            snapshot.root.managerInstalled -> "Grant Root"
            else -> "Grant Root (if already rooted)"
        }
        EnvironmentPathId.SHIZUKU -> when {
            path.state == EnvironmentCapabilityState.READY -> EnvironmentGuideAction.NONE to null
            !snapshot.shizuku.installed && !snapshot.shizuku.running ->
                EnvironmentGuideAction.SHIZUKU_DOWNLOAD to "Download Shizuku"
            !snapshot.shizuku.running ->
                EnvironmentGuideAction.SHIZUKU_OPEN to "Open Shizuku"
            !snapshot.shizuku.permissionGranted ->
                EnvironmentGuideAction.SHIZUKU_GRANT_PERMISSION to "Grant Permission"
            else -> EnvironmentGuideAction.SHIZUKU_RECHECK to "Recheck"
        }
        EnvironmentPathId.MANUAL_FILES -> if (path.state == EnvironmentCapabilityState.READY) {
            EnvironmentGuideAction.NONE to null
        } else {
            EnvironmentGuideAction.FILES_ACCESS_REQUEST to "Grant Files Access"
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
                EnvironmentGuideAction.DEVICE_OWNER_PROVISION to "Set up Device Owner"
            else ->
                EnvironmentGuideAction.DEVICE_OWNER_SHIZUKU_PREREQ to "Set up Shizuku first"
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
                    !snapshot.admin.isDeviceOwner ->
                    "No setup needed — organization-owned profile owner is active."
                path.state == EnvironmentCapabilityState.READY ->
                    "No setup needed — Device Owner is active."
                path.state == EnvironmentCapabilityState.UNSUPPORTED_API ->
                    "Not supported on this Android version; use another available full-reset path."
                path.state == EnvironmentCapabilityState.UNAVAILABLE ->
                    "Not available while another owner or profile-owner enrollment exists; other " +
                        "available paths remain usable."
                snapshot.shizuku.isReady ->
                    "Set up Device Owner; Shizuku is used only during setup."
                else ->
                    "Complete Shizuku setup first; Device Owner provisioning requires it during " +
                        "setup."
            }
            EnvironmentPathId.LEGACY_ADMIN -> when (path.state) {
                EnvironmentCapabilityState.READY -> "No setup needed — Device Admin is active."
                EnvironmentCapabilityState.SETUP_NEEDED ->
                    "Turn Wasted ON to enable Device Admin; full reset works only on Android 13 " +
                        "or earlier."
                else -> "Do not rely on legacy Device Admin for full reset on Android 14+; use " +
                    "Device Owner or Dhizuku."
            }
            EnvironmentPathId.DHIZUKU -> when {
                path.state == EnvironmentCapabilityState.READY ->
                    "No setup needed — Dhizuku is active and permitted."
                path.state == EnvironmentCapabilityState.SETUP_NEEDED ->
                    "Grant Dhizuku permission explicitly."
                path.state == EnvironmentCapabilityState.UNSUPPORTED_API ->
                    "Not supported on this Android version."
                else ->
                    "Installing Dhizuku alone does not make Wasted Device Owner; check Dhizuku " +
                        "guidance."
            }
            EnvironmentPathId.ROOT -> when {
                snapshot.root.granted -> "No setup needed — root access is granted (best effort)."
                snapshot.root.managerInstalled -> "Grant Root explicitly; best effort only."
                else -> "Grant Root only if already rooted; obtaining root typically wipes data."
            }
            EnvironmentPathId.SHIZUKU -> when {
                path.state == EnvironmentCapabilityState.READY ->
                    "No setup needed — Shizuku shell is ready (best effort)."
                !snapshot.shizuku.installed && !snapshot.shizuku.running ->
                    "Download and start Shizuku."
                !snapshot.shizuku.running -> "Open Shizuku and start it."
                !snapshot.shizuku.permissionGranted -> "Grant Shizuku permission."
                else -> "Wait for the Shizuku shell connection and recheck."
            }
            EnvironmentPathId.MANUAL_FILES -> if (path.state == EnvironmentCapabilityState.READY) {
                "No setup needed — external storage access is granted."
            } else {
                "Grant Files Access; no wipe is required."
            }
            EnvironmentPathId.OWN_DATA -> "No setup needed — own-data cleanup is always available."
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
        summary = "Device Owner status is unavailable in this check.",
        blockers = listOf("Device Owner status could not be read."),
        steps = listOf("Retry the environment check."),
        warnings = listOf("Device Owner is final: normal removal requires a factory reset."),
    )

    private const val ANDROID_14 = 34
}
