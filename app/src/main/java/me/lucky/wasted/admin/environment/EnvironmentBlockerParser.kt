package me.lucky.wasted.admin.environment

import me.lucky.wasted.shizuku.AccountDiagnosticsFormatter

/**
 * Pure parsers for the read-only Shizuku diagnostics used to detect Device Owner blockers.
 *
 * They classify into [BlockerState] conservatively: [BlockerState.ABSENT] is only returned when
 * the command output clearly proves absence; otherwise the result is [BlockerState.UNKNOWN].
 * Raw `dumpsys` output is never logged by this object or by callers (F14).
 */
object EnvironmentBlockerParser {
    private val ACCOUNTS_ZERO_REGEX = Regex("""\bAccounts:\s*0\b""", RegexOption.IGNORE_CASE)
    private val ACCOUNT_ENTRY_REGEX = Regex("""\bAccount\s*\{""")
    private val NO_ACCOUNTS_REGEX = Regex("""No accounts""", RegexOption.IGNORE_CASE)
    private val USER_INFO_REGEX = Regex("""UserInfo\{([^}]*)\}""")
    private val DEVICE_OWNER_LINE_REGEX = Regex("""(?im)^\s*Device Owner:\s*(.*)$""")
    private val PROFILE_OWNER_LINE_REGEX =
        Regex("""(?im)^\s*Profile Owner\s*\(User\s*\d+\):\s*(.*)$""")
    private val M_DEVICE_OWNER_LINE_REGEX = Regex("""(?im)^\s*mDeviceOwner\s*[=:]\s*(.*)$""")
    private val M_PROFILE_OWNERS_LINE_REGEX = Regex("""(?im)^\s*mProfileOwners\s*[=:]\s*(.*)$""")
    private val COMPONENT_PACKAGE_REGEX =
        Regex("""ComponentInfo\{\s*([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)\s*/""")
    private val PLAIN_COMPONENT_PACKAGE_REGEX =
        Regex("""^\s*([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)\s*/""")
    private val PACKAGE_REGEX = Regex("""[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+""")

    fun classifyAccounts(output: String): BlockerState {
        if (output.isBlank()) return BlockerState.UNKNOWN
        val hasEntries = ACCOUNT_ENTRY_REGEX.containsMatchIn(output)
        val count = AccountDiagnosticsFormatter.countAccounts(output)
        return when {
            count > 0 || hasEntries -> BlockerState.PRESENT
            ACCOUNTS_ZERO_REGEX.containsMatchIn(output) ||
                NO_ACCOUNTS_REGEX.containsMatchIn(output) -> BlockerState.ABSENT
            else -> BlockerState.UNKNOWN
        }
    }

    fun classifyManagedProfiles(output: String): BlockerState {
        if (output.isBlank()) return BlockerState.UNKNOWN
        val matches = USER_INFO_REGEX.findAll(output).toList()
        if (matches.isEmpty()) return BlockerState.UNKNOWN
        var parsedAny = false
        for (match in matches) {
            val parts = match.groupValues[1].split(":")
            if (parts.size < 3) continue
            val flags = parts[2].trim().toIntOrNull() ?: continue
            parsedAny = true
            if ((flags and 0x20) != 0 || (flags and 0x30) == 0x30) {
                return BlockerState.PRESENT
            }
        }
        return if (parsedAny) BlockerState.ABSENT else BlockerState.UNKNOWN
    }

    /**
     * Classifies whether a Device/Profile Owner other than [ownPackage] is present in
     * `dumpsys device_policy` output. ABSENT requires both device-owner and profile-owner fields
     * to be recognized and to reference only [ownPackage] or `null`; OEM-specific output without
     * those recognizable fields stays UNKNOWN.
     */
    fun classifyOtherOwner(output: String, ownPackage: String): BlockerState {
        if (output.isBlank()) return BlockerState.UNKNOWN
        var sawDeviceMarker = false
        var sawProfileMarker = false
        var sawOther = false
        var sawUnknownValue = false

        for (match in DEVICE_OWNER_LINE_REGEX.findAll(output)) {
            sawDeviceMarker = true
            when (classifyOwnerValue(match.groupValues[1], ownPackage)) {
                OwnerValue.OTHER -> sawOther = true
                OwnerValue.UNKNOWN -> sawUnknownValue = true
                OwnerValue.NULL, OwnerValue.OWN -> Unit
            }
        }
        for (match in M_DEVICE_OWNER_LINE_REGEX.findAll(output)) {
            sawDeviceMarker = true
            when (classifyOwnerValue(match.groupValues[1], ownPackage)) {
                OwnerValue.OTHER -> sawOther = true
                OwnerValue.UNKNOWN -> sawUnknownValue = true
                OwnerValue.NULL, OwnerValue.OWN -> Unit
            }
        }
        for (match in PROFILE_OWNER_LINE_REGEX.findAll(output)) {
            sawProfileMarker = true
            when (classifyOwnerValue(match.groupValues[1], ownPackage)) {
                OwnerValue.OTHER -> sawOther = true
                OwnerValue.UNKNOWN -> sawUnknownValue = true
                OwnerValue.NULL, OwnerValue.OWN -> Unit
            }
        }
        for (match in M_PROFILE_OWNERS_LINE_REGEX.findAll(output)) {
            sawProfileMarker = true
            when (classifyOwnersCollection(match.groupValues[1], ownPackage)) {
                OwnerValue.OTHER -> sawOther = true
                OwnerValue.UNKNOWN -> sawUnknownValue = true
                OwnerValue.NULL, OwnerValue.OWN -> Unit
            }
        }

        return when {
            sawOther -> BlockerState.PRESENT
            sawUnknownValue -> BlockerState.UNKNOWN
            sawDeviceMarker && sawProfileMarker -> BlockerState.ABSENT
            else -> BlockerState.UNKNOWN
        }
    }

    private enum class OwnerValue { NULL, OWN, OTHER, UNKNOWN }

    private fun classifyOwnerValue(raw: String, ownPackage: String): OwnerValue {
        val value = raw.trim().trimEnd(',', ';').trim()
        if (value.isEmpty() || value.equals("null", ignoreCase = true)) return OwnerValue.NULL
        if (value.contains("{}", ignoreCase = true) || value.equals("{}")) return OwnerValue.NULL
        val packageName = extractPackage(value)
        return when {
            packageName == null -> OwnerValue.OTHER
            packageName == ownPackage -> OwnerValue.OWN
            else -> OwnerValue.OTHER
        }
    }

    private fun classifyOwnersCollection(raw: String, ownPackage: String): OwnerValue {
        val value = raw.trim().trimEnd(',', ';').trim()
        if (value.isEmpty() || value.equals("null", ignoreCase = true)) return OwnerValue.NULL
        if (value == "{}" || value.equals("{ }")) return OwnerValue.NULL
        val packages = PACKAGE_REGEX.findAll(value).map { it.value }.toList()
        if (packages.isEmpty()) return OwnerValue.UNKNOWN
        return if (packages.any { it != ownPackage }) OwnerValue.OTHER else OwnerValue.OWN
    }

    private fun extractPackage(value: String): String? {
        COMPONENT_PACKAGE_REGEX.find(value)?.let { return it.groupValues[1] }
        PLAIN_COMPONENT_PACKAGE_REGEX.find(value)?.let { return it.groupValues[1] }
        return PACKAGE_REGEX.find(value)?.value
    }
}
