package me.lucky.wasted.shizuku

import java.io.File

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDiagnosticsFormatterTest {

    private val dumpsysAccountOutput = """
        Accounts: 2
        Account {name=alice@example.com, type=com.google}
        Account {name=bob@work.example, type=com.example.mail}
        Authenticator{com.google.android.gms}
        Accounts: 2
    """.trimIndent()

    @Test
    fun `account list summary logs only counts and redacted package identifiers`() {
        val summary = AccountDiagnosticsFormatter.formatAccountListSummary(dumpsysAccountOutput)

        assertTrue(summary.contains("accounts=2"))
        assertTrue(summary.contains("packages=3"))
        assertTrue(summary.contains("com.g***"))
        assertTrue(summary.contains("com.***.m***"))
        assertTrue(summary.contains("com.***.g***"))
        assertFalse(summary.contains("alice"))
        assertFalse(summary.contains("bob"))
        assertFalse(summary.contains("@"))
        assertFalse(summary.contains("com.google"))
        assertFalse(summary.contains("com.example.mail"))
        assertFalse(summary.contains("com.google.android.gms"))
    }

    @Test
    fun `account count falls back to account entries without header`() {
        val output = """
            Account {name=one@example.com, type=com.example.one}
            Account {name=two@example.com, type=com.example.two}
        """.trimIndent()

        val summary = AccountDiagnosticsFormatter.formatAccountListSummary(output)

        assertTrue(summary.contains("accounts=2"))
        assertTrue(summary.contains("packages=2"))
        assertEquals(2, AccountDiagnosticsFormatter.countAccounts(output))
    }

    @Test
    fun `empty output summarizes as zero accounts and packages`() {
        val summary = AccountDiagnosticsFormatter.formatAccountListSummary("")

        assertEquals("account diagnostics: accounts=0, packages=0", summary)
    }

    @Test
    fun `provider package summary deduplicates and redacts identifiers`() {
        val summary = AccountDiagnosticsFormatter.formatProviderPackages(
            listOf("com.example.mail", "com.example.mail", "org.sample"),
        )

        assertTrue(summary.contains("packages=2"))
        assertTrue(summary.contains("com.***.m***"))
        assertTrue(summary.contains("org.s***"))
        assertFalse(summary.contains("com.example.mail"))
        assertFalse(summary.contains("org.sample"))
    }

    @Test
    fun `profile name and package redaction never include raw identifiers`() {
        assertEquals("<redacted>", AccountDiagnosticsFormatter.redactProfileName("Work Profile"))
        assertEquals("<empty>", AccountDiagnosticsFormatter.redactProfileName(" "))
        assertEquals("com.g***", AccountDiagnosticsFormatter.redactPackageName("com.google"))
        assertEquals(
            "com.***.g***",
            AccountDiagnosticsFormatter.redactPackageName("com.google.android.gms"),
        )
        assertEquals("<redacted>", AccountDiagnosticsFormatter.redactPackageName(" . "))
    }

    @Test
    fun `static guard prevents raw account diagnostics from being logged`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val sourceRoot = File(repoRoot, "app/src/main/java")
        val forbidden = listOf(
            Regex("""Found accounts:\s*${'$'}output"""),
            Regex("""Log\.[a-zA-Z]+\([^\n]*${'$'}\{?\s*output\s*\}"""),
            Regex("""Log\.[a-zA-Z]+\([^\n]*${'$'}\{?\s*combinedOutput\(\)"""),
            Regex("""Log\.[a-zA-Z]+\([^\n]*${'$'}\{?\s*line\s*\}"""),
            Regex("""dumpsys account list[^\n]*\n?[^\n]*${'$'}output"""),
        )
        val violations = mutableListOf<String>()
        sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                for (pattern in forbidden) {
                    if (pattern.containsMatchIn(text)) {
                        violations += "${file.relativeTo(repoRoot)} matches ${pattern.pattern}"
                    }
                }
            }
        assertTrue("Raw account diagnostics logging found: $violations", violations.isEmpty())

        val shizukuManager = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/shizuku/ShizukuManager.kt",
        ).readText()
        assertTrue(shizukuManager.contains("AccountDiagnosticsFormatter.formatAccountListSummary"))
        assertTrue(shizukuManager.contains("AccountDiagnosticsFormatter.formatProviderPackages"))
        assertFalse(shizukuManager.contains("\"Found accounts: \$output\""))
    }
}
