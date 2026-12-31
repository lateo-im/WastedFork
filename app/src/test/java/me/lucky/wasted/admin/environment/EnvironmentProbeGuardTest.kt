package me.lucky.wasted.admin.environment

import java.io.File

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Static guards for the read-only/non-prompting environment probe and its separation from the
 * wipe orchestration path (D16/E1).
 */
class EnvironmentProbeGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
    }
    private val sourceRoot = File(repoRoot, "app/src/main/java")
    private val kotlinRoot = File(sourceRoot, "me/lucky/wasted")
    private val environmentRoot = File(kotlinRoot, "admin/environment")

    @Test
    fun `environment sources never prompt bind provision or wipe`() {
        val files = environmentRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue(files.isNotEmpty())
        val forbiddenTokens = listOf(
            "requestPermission",
            "requestRoot",
            "bindShell",
            "bindUserService",
            "unbindUserService",
            "Shizuku.bind",
            "RootService.bind",
            ".bind(",
            "removeActiveAdmin",
            "removeManagedProfile",
            "disablePackage",
            "DeviceOwnerProvisioner",
            ".provision(",
            "wipeData",
            "wipeDevice",
            "ResetExecutor",
            "WipeOrchestrator",
        )
        for (file in files) {
            val text = file.readText()
            for (token in forbiddenTokens) {
                assertFalse(
                    "${file.relativeTo(repoRoot)} must not contain '$token'",
                    text.contains(token),
                )
            }
        }
        val probeFiles = listOf(
            "AndroidEnvironmentProbe.kt",
            "EnvironmentProbe.kt",
            "EnvironmentBlockerParser.kt",
        )
        for (name in probeFiles) {
            val lower = File(environmentRoot, name).readText().lowercase()
            for (token in listOf(
                "requestpermission",
                "requestroot",
                "bind",
                "wipedata",
                "wipedevice",
                "hardreset",
                "manualwipe",
                "wipeorchestrator",
                "resetexecutor",
            )) {
                assertFalse("$name must not contain '$token'", lower.contains(token))
            }
        }
    }

    @Test
    fun `android probe uses only read only diagnostics commands`() {
        val text = File(environmentRoot, "AndroidEnvironmentProbe.kt").readText()
        assertTrue(text.contains("\"dumpsys\", \"account\", \"list\""))
        assertTrue(text.contains("\"dumpsys\", \"user\""))
        assertTrue(text.contains("\"dumpsys\", \"device_policy\""))
        assertTrue(text.contains("\"dpm\", \"list-owners\""))
        val dumpsysCalls = Regex("""listOf\("dumpsys"""").findAll(text).count()
        assertTrue("Only the three read-only dumpsys diagnostics are expected, found $dumpsysCalls", dumpsysCalls == 3)
        val dpmCalls = Regex("""listOf\("dpm"""").findAll(text).count()
        assertTrue("Only the read-only dpm list-owners diagnostic is expected, found $dpmCalls", dpmCalls == 1)
        for (token in listOf(
            "\"pm\"",
            "\"sm\"",
            "\"settings\"",
            "\"am\"",
            "\"cmd\"",
            "set-device-owner",
            "remove-active-admin",
            "set-profile-owner",
        )) {
            assertFalse("AndroidEnvironmentProbe must not execute '$token'", text.contains(token))
        }
    }

    @Test
    fun `orchestrator executor triggers and backends never consult the environment evaluator`() {
        val protectedFiles = listOf(
            "admin/ResetExecutor.kt",
            "admin/wipe/WipeOrchestrator.kt",
            "admin/wipe/WipeBackends.kt",
            "admin/wipe/WipeBackend.kt",
            "admin/wipe/WipeSupport.kt",
            "Utils.kt",
        )
        val forbiddenTokens = listOf(
            "EnvironmentEvaluator",
            "EnvironmentAssessment",
            "EnvironmentSnapshot",
            "EnvironmentProbe",
            "admin.environment",
        )
        for (relative in protectedFiles) {
            val file = File(kotlinRoot, relative)
            assertTrue("Missing $relative", file.isFile)
            val text = file.readText()
            for (token in forbiddenTokens) {
                assertFalse(
                    "$relative must not consult the environment evaluator ('$token')",
                    text.contains(token),
                )
            }
        }
    }

    @Test
    fun `all trigger and backend sources never reference the environment evaluator`() {
        val files = buildList {
            add(File(kotlinRoot, "admin/ResetExecutor.kt"))
            add(File(kotlinRoot, "Utils.kt"))
            addAll(
                File(kotlinRoot, "admin/wipe").walkTopDown()
                    .filter { it.isFile && it.extension == "kt" },
            )
            addAll(
                File(kotlinRoot, "trigger").walkTopDown()
                    .filter { it.isFile && it.extension == "kt" },
            )
        }
        assertTrue(files.isNotEmpty())
        val forbiddenTokens = listOf(
            "EnvironmentEvaluator",
            "EnvironmentAssessment",
            "EnvironmentSnapshot",
            "EnvironmentGuidance",
            "EnvironmentProbe",
            "admin.environment",
        )
        for (file in files) {
            val text = file.readText()
            for (token in forbiddenTokens) {
                assertFalse(
                    "${file.relativeTo(kotlinRoot)} must not consult the environment guide ('$token')",
                    text.contains(token),
                )
            }
        }
    }

    @Test
    fun `android probe logs only redacted account diagnostics`() {
        val text = File(environmentRoot, "AndroidEnvironmentProbe.kt").readText()
        assertTrue(text.contains("AccountDiagnosticsFormatter.formatAccountListSummary("))
        val logLines = text.lines().filter { it.contains("Log.") }
        assertTrue(logLines.isNotEmpty())
        for (line in logLines) {
            for (rawToken in listOf(
                "accountOutput",
                "userOutput",
                "policyOutput",
                "ownersOutput",
                "stdout",
            )) {
                if (line.contains(rawToken)) {
                    assertTrue(
                        "Raw diagnostics logged without redaction: $line",
                        line.contains("formatAccountListSummary("),
                    )
                }
            }
        }
    }

    @Test
    fun `manifest declares package visibility queries for environment detection`() {
        val manifest = File(repoRoot, "app/src/main/AndroidManifest.xml").readText()
        for (packageName in listOf(
            "moe.shizuku.privileged.api",
            "com.rosan.dhizuku",
            "com.topjohnwu.magisk",
            "me.weishu.kernelsu",
            "me.bmax.apatch",
        )) {
            assertTrue(
                "Manifest <queries> must declare $packageName",
                manifest.contains("<package android:name=\"$packageName\" />"),
            )
        }
    }
}
