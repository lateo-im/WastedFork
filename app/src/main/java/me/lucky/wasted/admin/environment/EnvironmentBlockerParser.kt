package me.lucky.wasted.admin.environment

import me.lucky.wasted.shizuku.AccountDiagnosticsFormatter

/**
 * Pure parsers for the read-only Shizuku diagnostics used to detect Device Owner blockers.
 *
 * They classify into [BlockerState] conservatively: [BlockerState.ABSENT] is only returned when
 * the command output clearly proves absence; otherwise the result is [BlockerState.UNKNOWN].
 * Raw `dumpsys`/`dpm` output is never logged by this object or by callers (F14).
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
        Regex("""Component(?:Info|Name)\{\s*([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)\s*/""")
    private val PLAIN_COMPONENT_PACKAGE_REGEX =
        Regex("""^\s*([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)\s*/""")
    private val COMPONENT_REFERENCE_REGEX =
        Regex("""([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)(?:/[A-Za-z0-9_.$]+)?""")
    private val PACKAGE_REGEX = Regex("""[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+""")
    private val NO_OWNERS_COMMAND_REGEX = Regex("""(?im)^\s*no\s+owners\s*$""")
    private val OWNER_COUNT_HEADER_REGEX = Regex("""(?im)^\s*(\d+)\s+owners?\s*:?\s*$""")
    private val LISTED_OWNER_REGEX =
        Regex("""(?im)^\s*User\s+\d+\s*:\s*admin=([^\s,]+)""")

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

    /**
     * Classifies managed profiles from `dumpsys user` output.
     *
     * AOSP prints `UserInfo{id:name:flags}` with `flags` as hexadecimal
     * (`Integer.toHexString(flags)`), and the display name may itself contain `:`. Each line is
     * parsed by taking the last colon as the flags separator. If any `UserInfo{...}` line is
     * malformed the result is UNKNOWN rather than silently treating it as unmanaged.
     */
    fun classifyManagedProfiles(output: String): BlockerState {
        if (output.isBlank()) return BlockerState.UNKNOWN
        val matches = USER_INFO_REGEX.findAll(output).toList()
        if (matches.isEmpty()) return BlockerState.UNKNOWN
        var sawManaged = false
        var sawMalformed = false
        for (match in matches) {
            val flags = parseUserInfoFlags(match.groupValues[1])
            if (flags == null) {
                sawMalformed = true
                continue
            }
            if ((flags and MANAGED_PROFILE_FLAG) != 0 ||
                (flags and MANAGED_PROFILE_TYPE_MASK) == MANAGED_PROFILE_TYPE_MASK
            ) {
                sawManaged = true
            }
        }
        return when {
            sawManaged -> BlockerState.PRESENT
            sawMalformed -> BlockerState.UNKNOWN
            else -> BlockerState.ABSENT
        }
    }

    /**
     * Classifies whether a Device/Profile Owner other than [ownPackage] is present in
     * `dumpsys device_policy` output. ABSENT requires either an explicitly recognized complete
     * DPM dump with no owner sections, or both device-owner and profile-owner fields to be
     * recognized and to reference only [ownPackage] or `null`; OEM/truncated output without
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
            isCompleteDpmDump(output) -> BlockerState.ABSENT
            sawDeviceMarker && sawProfileMarker -> BlockerState.ABSENT
            else -> BlockerState.UNKNOWN
        }
    }

    /**
     * Classifies explicit `dpm list-owners` output.
     *
     * AOSP prints `no owners` when none exist, otherwise `<n> owner(s):` followed by one
     * `User <id>: admin=<package>/<class>,...` line per owner. Any malformed owner line or a
     * count mismatch keeps the result UNKNOWN; a non-own package is PRESENT.
     */
    fun classifyListedOwners(output: String, ownPackage: String): BlockerState {
        if (output.isBlank()) return BlockerState.UNKNOWN
        if (NO_OWNERS_COMMAND_REGEX.containsMatchIn(output)) return BlockerState.ABSENT
        val ownerLines = LISTED_OWNER_REGEX.findAll(output).toList()
        if (ownerLines.isEmpty()) return BlockerState.UNKNOWN
        val packages = ownerLines.mapNotNull { extractPackage(it.groupValues[1]) }
        if (packages.size != ownerLines.size) return BlockerState.UNKNOWN
        if (packages.any { it != ownPackage }) return BlockerState.PRESENT
        val expectedCount = OWNER_COUNT_HEADER_REGEX.find(output)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
        if (expectedCount == null || expectedCount != ownerLines.size) return BlockerState.UNKNOWN
        return BlockerState.ABSENT
    }

    private enum class OwnerValue { NULL, OWN, OTHER, UNKNOWN }

    private fun classifyOwnerValue(raw: String, ownPackage: String): OwnerValue {
        val value = raw.trim().trimEnd(',', ';').trim()
        if (value.isEmpty()) return OwnerValue.UNKNOWN
        if (value.equals("null", ignoreCase = true)) return OwnerValue.NULL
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
        val packages = COMPONENT_REFERENCE_REGEX.findAll(value)
            .map { it.groupValues[1] }
            .toList()
        if (packages.isEmpty()) return OwnerValue.UNKNOWN
        return if (packages.any { it != ownPackage }) OwnerValue.OTHER else OwnerValue.OWN
    }

    private fun parseUserInfoFlags(content: String): Int? {
        val lastColon = content.lastIndexOf(':')
        if (lastColon <= 0) return null
        val beforeFlags = content.substring(0, lastColon)
        val firstColon = beforeFlags.indexOf(':')
        if (firstColon <= 0) return null
        val id = beforeFlags.substring(0, firstColon).trim()
        if (id.isEmpty() || id.any { !it.isDigit() }) return null
        val rawFlags = content.substring(lastColon + 1).trim()
        val hex = rawFlags.removePrefix("0x").removePrefix("0X")
        if (hex.isEmpty() || hex.length > 8 || hex.any { it.digitToIntOrNull(16) == null }) {
            return null
        }
        return hex.toLong(16).toInt()
    }

    private fun isCompleteDpmDump(output: String): Boolean =
        output.contains("Current Device Policy Manager state:") &&
            output.contains("Immutable state:") &&
            output.contains("Encryption Status:") &&
            (output.contains("Keep profiles running:") ||
                output.contains("Other overlayable app resources"))

    private fun extractPackage(value: String): String? {
        COMPONENT_PACKAGE_REGEX.find(value)?.let { return it.groupValues[1] }
        PLAIN_COMPONENT_PACKAGE_REGEX.find(value)?.let { return it.groupValues[1] }
        return PACKAGE_REGEX.find(value)?.value
    }

    private const val MANAGED_PROFILE_FLAG = 0x20
    private const val MANAGED_PROFILE_TYPE_MASK = 0x30
}
