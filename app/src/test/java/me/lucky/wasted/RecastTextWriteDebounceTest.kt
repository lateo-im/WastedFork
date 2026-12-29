package me.lucky.wasted

import java.io.File

import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.settings.KeyedTextWriteDebouncer
import me.lucky.wasted.settings.LocalSettingsApplier
import me.lucky.wasted.settings.LocalSettingsEffects
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecastTextWriteDebounceTest {

    private class FakeScheduler {
        private data class Entry(val dueMs: Long, val order: Long, val runnable: Runnable)

        private val entries = mutableListOf<Entry>()
        private var nowMs = 0L
        private var nextOrder = 0L

        fun postDelayed(runnable: Runnable, delayMs: Long) {
            entries += Entry(nowMs + delayMs, nextOrder++, runnable)
        }

        fun removeCallbacks(runnable: Runnable) {
            entries.removeAll { it.runnable === runnable }
        }

        fun advanceBy(ms: Long) {
            nowMs += ms
            while (true) {
                val due = entries
                    .filter { it.dueMs <= nowMs }
                    .minWithOrNull(compareBy<Entry> { it.dueMs }.thenBy { it.order })
                    ?: break
                entries.remove(due)
                due.runnable.run()
            }
        }

        fun pendingCount(): Int = entries.size
    }

    private class FakeEffects : LocalSettingsEffects {
        override fun setEnabled(enabled: Boolean) = Unit
        override fun setPanicKitEnabled(enabled: Boolean) = Unit
        override fun setTileEnabled(enabled: Boolean) = Unit
        override fun setShortcutEnabled(enabled: Boolean) = Unit
        override fun setBroadcastEnabled(enabled: Boolean) = Unit
        override fun setNotificationEnabled(enabled: Boolean) = Unit
        override fun updateForegroundRequiredEnabled() = Unit
        override fun updateApplicationEnabled() = Unit
        override fun cancelTimer() = Unit
    }

    @Test
    fun `two fields edited within debounce window are both persisted in order`() {
        val scheduler = FakeScheduler()
        val debouncer = KeyedTextWriteDebouncer(250L, scheduler::postDelayed, scheduler::removeCallbacks)
        val events = mutableListOf<String>()

        debouncer.schedule("action") { events += "action" }
        scheduler.advanceBy(50)
        debouncer.schedule("receiver") { events += "receiver" }
        assertEquals(2, debouncer.pendingCount())

        scheduler.advanceBy(199)
        assertTrue(events.isEmpty())
        scheduler.advanceBy(1)
        assertEquals(listOf("action"), events)
        assertEquals(1, debouncer.pendingCount())
        scheduler.advanceBy(50)
        assertEquals(listOf("action", "receiver"), events)
        assertEquals(0, debouncer.pendingCount())
        assertEquals(0, scheduler.pendingCount())
    }

    @Test
    fun `rapid edits of the same field coalesce to the latest write`() {
        val scheduler = FakeScheduler()
        val debouncer = KeyedTextWriteDebouncer(250L, scheduler::postDelayed, scheduler::removeCallbacks)
        val events = mutableListOf<String>()

        debouncer.schedule("action") { events += "first" }
        scheduler.advanceBy(100)
        debouncer.schedule("action") { events += "second" }
        scheduler.advanceBy(250)

        assertEquals(listOf("second"), events)
        assertEquals(0, debouncer.pendingCount())
    }

    @Test
    fun `flush on pause and destroy writes every pending field once in order`() {
        val scheduler = FakeScheduler()
        val debouncer = KeyedTextWriteDebouncer(250L, scheduler::postDelayed, scheduler::removeCallbacks)
        val events = mutableListOf<String>()

        debouncer.schedule("action") { events += "action" }
        scheduler.advanceBy(10)
        debouncer.schedule("receiver") { events += "receiver" }
        debouncer.schedule("extraKey") { events += "extraKey" }

        // onPause flush
        debouncer.flushAll()
        assertEquals(listOf("action", "receiver", "extraKey"), events)
        assertEquals(0, debouncer.pendingCount())
        assertEquals(0, scheduler.pendingCount())

        // Edit then onDestroyView flush; no duplicates on a second flush or late timers.
        debouncer.schedule("extraValue") { events += "extraValue" }
        debouncer.flushAll()
        debouncer.flushAll()
        scheduler.advanceBy(1_000)

        assertEquals(listOf("action", "receiver", "extraKey", "extraValue"), events)
        assertEquals(0, debouncer.pendingCount())
    }

    @Test
    fun `debounced recast writes still write through synchronously to the DPS mirror`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential })
        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)
        val applier = LocalSettingsApplier.createForTest(prefs, bootPolicy, FakeEffects())
        val scheduler = FakeScheduler()
        val debouncer = KeyedTextWriteDebouncer(250L, scheduler::postDelayed, scheduler::removeCallbacks)

        debouncer.schedule("action") { applier.setRecastAction("com.example.ACTION") }
        scheduler.advanceBy(50)
        debouncer.schedule("receiver") { applier.setRecastReceiver("com.example/.Receiver") }
        scheduler.advanceBy(200)

        val lockedAfterAction = Preferences.create(
            false,
            false,
            mirror,
            { error("protected storage must not be opened before unlock") },
        )
        assertEquals("com.example.ACTION", lockedAfterAction.recastAction)
        assertEquals("", lockedAfterAction.recastReceiver)

        scheduler.advanceBy(50)
        val lockedAfterAll = Preferences.create(
            false,
            false,
            mirror,
            { error("protected storage must not be opened before unlock") },
        )
        assertEquals("com.example.ACTION", lockedAfterAll.recastAction)
        assertEquals("com.example/.Receiver", lockedAfterAll.recastReceiver)
        assertEquals("com.example.ACTION", credential.getString("recast_action", null))
        assertEquals("com.example/.Receiver", credential.getString("recast_receiver", null))
    }

    @Test
    fun `recast fragment uses the per field debouncer and flushes on pause and destroy view`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val source = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/fragment/RecastFragment.kt",
        ).readText()

        assertTrue(source.contains("KeyedTextWriteDebouncer"))
        assertFalse(source.contains("private var pendingTextWrite"))
        assertTrue(source.contains("scheduleTextWrite(KEY_ACTION)"))
        assertTrue(source.contains("scheduleTextWrite(KEY_RECEIVER)"))
        assertTrue(source.contains("scheduleTextWrite(KEY_EXTRA_KEY)"))
        assertTrue(source.contains("scheduleTextWrite(KEY_EXTRA_VALUE)"))

        val onPause = source.indexOf("override fun onPause()")
        val onDestroyView = source.indexOf("override fun onDestroyView()")
        assertTrue(onPause >= 0)
        assertTrue(onDestroyView > onPause)
        assertTrue(source.substring(onPause, onDestroyView).contains("flushPendingTextWrite()"))
        assertTrue(source.substring(onDestroyView).contains("flushPendingTextWrite()"))
    }
}
