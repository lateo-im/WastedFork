package me.lucky.wasted.shizuku

/**
 * Redacts account/profile setup diagnostics before they are written to logcat.
 *
 * Only counts and reduced package identifiers leave the app: raw `dumpsys account list` /
 * `dumpsys user` output (account names, emails, profile names) must never be logged. This does
 * not change the functional return values of the legacy setup helpers (D12).
 */
object AccountDiagnosticsFormatter {
    private val ACCOUNTS_HEADER_REGEX = Regex("""Accounts:\s*(\d+)""")
    private val ACCOUNT_ENTRY_REGEX = Regex("""\bAccount\s*\{""")
    private val TYPE_REGEX = Regex("""type=([a-zA-Z0-9._]+)""")

    fun countAccounts(output: String): Int =
        ACCOUNTS_HEADER_REGEX.find(output)?.groupValues?.get(1)?.toIntOrNull()?.coerceAtLeast(0)
            ?: ACCOUNT_ENTRY_REGEX.findAll(output).count()

    /** Mirrors the legacy account-provider parsing without exposing raw account entries. */
    fun extractAccountProviderPackages(output: String): List<String> {
        val packages = mutableSetOf<String>()
        for (line in output.split("\n")) {
            val trimmed = line.trim()
            when {
                trimmed.contains("Account {") && trimmed.contains("}") -> {
                    TYPE_REGEX.find(trimmed)?.groupValues?.get(1)?.let { packages.add(it) }
                }
                trimmed.startsWith("Authenticator") && trimmed.contains("{") -> {
                    val start = trimmed.indexOf("{") + 1
                    val end = trimmed.indexOf("}")
                    if (start > 0 && end > start) {
                        val pkg = trimmed.substring(start, end)
                        if (pkg.contains(".") && !pkg.contains(" ")) {
                            packages.add(pkg)
                        }
                    }
                }
                trimmed.contains("@") && trimmed.contains("type=") -> {
                    TYPE_REGEX.find(trimmed)?.groupValues?.get(1)?.let { packages.add(it) }
                }
            }
        }
        return packages.filter { it.isNotEmpty() }.sorted()
    }

    fun formatAccountListSummary(output: String): String =
        formatSummary(
            accountCount = countAccounts(output),
            packages = extractAccountProviderPackages(output),
        )

    fun formatProviderPackages(packages: List<String>): String =
        formatSummary(accountCount = null, packages = packages)

    fun redactPackageName(packageName: String): String {
        val segments = packageName.trim().split('.').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return "<redacted>"
        val head = segments.first().take(3)
        val tail = segments.last().take(1)
        return when (segments.size) {
            1 -> "$head***"
            2 -> "$head.${tail}***"
            else -> "$head.***.${tail}***"
        }
    }

    fun redactProfileName(name: String): String =
        if (name.isBlank()) "<empty>" else "<redacted>"

    private fun formatSummary(accountCount: Int?, packages: List<String>): String {
        val redacted = packages
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .map(::redactPackageName)
        return buildString {
            append("account diagnostics:")
            if (accountCount != null) {
                append(" accounts=").append(accountCount).append(',')
            }
            append(" packages=").append(redacted.size)
            if (redacted.isNotEmpty()) {
                append(" [").append(redacted.joinToString(", ")).append(']')
            }
        }
    }
}
