package me.lucky.wasted.i18n

import java.io.File
import java.util.Locale

import me.lucky.wasted.p2p.protocol.P2PResetCommandHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the keyed localization layer: complete Italian resources, matching placeholders,
 * generated English defaults, and localized safety wording for timeout/partial outcomes.
 */
class LocalizationParityTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/res/values/strings.xml").isFile }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
    }
    private val values: Map<String, String> by lazy {
        parseStrings(File(repoRoot, "app/src/main/res/values/strings.xml"))
    }
    private val valuesIt: Map<String, String> by lazy {
        parseStrings(File(repoRoot, "app/src/main/res/values-it/strings.xml"))
    }
    private val placeholderRegex = Regex("""%(\d+)\$[a-zA-Z]""")

    @Test
    fun `italian resources cover every default string with matching placeholders`() {
        assertTrue(values.isNotEmpty())
        assertEquals(values.keys, valuesIt.keys)
        for ((key, english) in values) {
            val italian = valuesIt.getValue(key)
            assertTrue("$key default must not be blank", english.isNotBlank())
            assertTrue("$key Italian translation must not be blank", italian.isNotBlank())
            assertEquals(
                "$key placeholder mismatch",
                placeholders(english),
                placeholders(italian),
            )
        }
    }

    @Test
    fun `app text defaults cover every resource key`() {
        assertEquals(values.keys, AppTextDefaults.english.keys)
        for ((key, template) in AppTextDefaults.english) {
            assertTrue("$key default template must not be blank", template.isNotBlank())
        }
    }

    @Test
    fun `app text resolver localizes and falls back to default english`() {
        try {
            installItalianResolver()
            assertEquals("Cancella dati", AppText.text("wipe_data_checkbox"))
            val timedOut = AppText.text("wipe_orchestrator_timed_out", 20L)
            assertTrue(timedOut.contains("20"))
            assertTrue(timedOut.contains("scadut", ignoreCase = true))
            assertEquals("missing-key", AppText.text("missing-key"))
        } finally {
            AppText.installResolver(null)
        }
        assertEquals("Wipe data", AppText.text("wipe_data_checkbox"))
    }

    @Test
    fun `italian misleading reason is filtered when timeout outcome is present`() {
        try {
            installItalianResolver()
            val message = P2PResetCommandHandler.resetAckMessage(
                status = "partial",
                deviceName = "Telefono",
                reason = "Il ripristino completo non è stato avviato",
                attempts = listOf("device_owner: timed_out"),
            )
            assertNotNull(message)
            assertFalse(message!!.contains("non è stato avviato", ignoreCase = true))
            assertTrue(message.contains("non è stato confermato", ignoreCase = true))
        } finally {
            AppText.installResolver(null)
        }
    }

    @Test
    fun `italian clean debug blocked ack still reports no destructive work`() {
        try {
            installItalianResolver()
            val message = P2PResetCommandHandler.resetAckMessage(
                status = "debug_blocked",
                deviceName = "Telefono",
            )
            assertNotNull(message)
            assertTrue(message!!.contains("alcuna operazione distruttiva", ignoreCase = true))
        } finally {
            AppText.installResolver(null)
        }
    }

    private fun installItalianResolver() {
        AppText.installResolver { key, args ->
            val template = valuesIt[key] ?: return@installResolver null
            if (args.isEmpty()) {
                template
            } else {
                String.format(Locale.ITALY, template, *args)
            }
        }
    }

    private fun placeholders(value: String): List<String> =
        placeholderRegex.findAll(value).map { it.value }.sorted().toList()

    private fun parseStrings(file: File): Map<String, String> {
        val text = file.readText()
        val regex = Regex(
            """<string name="([^"]+)">(.*?)</string>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val result = LinkedHashMap<String, String>()
        for (match in regex.findAll(text)) {
            val key = match.groupValues[1]
            assertFalse("Duplicate string key '$key' in ${file.name}", result.containsKey(key))
            result[key] = match.groupValues[2]
        }
        return result
    }
}
