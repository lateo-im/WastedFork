package me.lucky.wasted.admin

import java.io.File

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Static guard for D12/MED-05: legacy profile/package setup helpers stay optional and setup-only.
 * DeviceOwnerProvisioner, trigger paths, P2P/remote reset paths, and wipe backends must never call
 * them (or issue equivalent shell commands).
 */
class SetupHelperPolicyGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
    }
    private val sourceRoot = File(repoRoot, "app/src/main/java/me/lucky/wasted")

    private fun protectedSourceFiles(): List<File> = buildList {
        add(File(sourceRoot, "admin/DeviceOwnerProvisioner.kt"))
        add(File(sourceRoot, "admin/DeviceOwnerBinderBridge.kt"))
        add(File(sourceRoot, "admin/ResetExecutor.kt"))
        add(File(sourceRoot, "admin/DeviceAdminManager.kt"))
        add(File(sourceRoot, "Utils.kt"))
        addAll(File(sourceRoot, "admin/wipe").walkTopDown().filter { it.isFile && it.extension == "kt" })
        addAll(File(sourceRoot, "trigger").walkTopDown().filter { it.isFile && it.extension == "kt" })
        add(File(sourceRoot, "p2p/protocol/P2PResetCommandHandler.kt"))
        add(File(sourceRoot, "p2p/protocol/RemoteControlManager.kt"))
        add(File(sourceRoot, "p2p/P2PController.kt"))
        add(File(sourceRoot, "remote/domain/RemoteCommandProcessor.kt"))
        add(File(sourceRoot, "remote/RemoteEngine.kt"))
    }

    @Test
    fun `provisioner trigger p2p-reset remote and wipe paths never call legacy cleanup helpers`() {
        val files = protectedSourceFiles()
        assertTrue(files.all { it.isFile })
        val forbiddenTokens = listOf(
            "removeManagedProfile",
            "disablePackage",
            "remove-user",
            "disable-user",
            "pm remove",
            "pm disable",
            "deletePackage",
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
    }

    @Test
    fun `legacy helper call sites are confined to explicit setup UI`() {
        val callRegex = Regex("""\.\s*(removeManagedProfile|disablePackage)\s*\(""")
        val callSites = File(sourceRoot.path).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                callRegex.findAll(file.readText()).map {
                    file.name to it.groupValues[1]
                }
            }
            .toList()
        assertTrue("Expected legacy helpers to stay in explicit P2P setup UI", callSites.isNotEmpty())
        assertTrue(
            "Legacy helper calls found outside P2PNetworkFragment: $callSites",
            callSites.all { (fileName, _) -> fileName == "P2PNetworkFragment.kt" },
        )
        assertTrue(callSites.any { it.second == "removeManagedProfile" })
        assertTrue(callSites.any { it.second == "disablePackage" })
    }

    @Test
    fun `legacy setup UI copy includes manual Settings alternative and destructive warnings`() {
        val fragment = File(sourceRoot, "p2p/P2PNetworkFragment.kt").readText()
        val resources = File(repoRoot, "app/src/main/res/values/strings.xml")
            .readText()
            .replace("&amp;", "&")
        val p2pResources = Regex(
            """<string name="p2p_[^"]+">(.*?)</string>""",
            RegexOption.DOT_MATCHES_ALL,
        ).findAll(resources).joinToString("\n") { it.groupValues[1] }
        val text = fragment + "\n" + p2pResources
        assertTrue(text.contains("Optional setup-only", ignoreCase = true))
        assertTrue(text.contains("Passwords & accounts", ignoreCase = true))
        assertTrue(text.contains("Settings", ignoreCase = true))
        assertTrue(text.contains("WARNING", ignoreCase = true))
        assertTrue(text.contains("delete", ignoreCase = true))
        assertTrue(text.contains("REBOOT", ignoreCase = true))
        assertTrue(text.contains("manual", ignoreCase = true))
    }
}
