package me.lucky.wasted.settings

/**
 * Per-key text-write debounce helper for high-frequency UI edits (R-1).
 *
 * Each key keeps its own pending write, so coalescing rapid edits of one field never cancels a
 * pending write for a different field. [flushAll] runs every pending write in scheduling order
 * and removes its scheduled callback, so the caller can flush safely on pause/destroy. Actions
 * remain synchronous write-through calls supplied by the caller (D10).
 */
class KeyedTextWriteDebouncer(
    private val debounceMs: Long,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val removeCallbacks: (Runnable) -> Unit,
) {
    private class Pending(val action: () -> Unit) {
        lateinit var runnable: Runnable
    }

    private val pending = LinkedHashMap<String, Pending>()

    fun schedule(key: String, action: () -> Unit) {
        pending.remove(key)?.let { removeCallbacks(it.runnable) }
        val entry = Pending(action)
        entry.runnable = Runnable {
            if (pending[key] !== entry) return@Runnable
            pending.remove(key)
            entry.action()
        }
        pending[key] = entry
        postDelayed(entry.runnable, debounceMs)
    }

    fun flushAll() {
        if (pending.isEmpty()) return
        val entries = pending.values.toList()
        pending.clear()
        for (entry in entries) {
            removeCallbacks(entry.runnable)
            entry.action()
        }
    }

    fun cancelAll() {
        if (pending.isEmpty()) return
        val entries = pending.values.toList()
        pending.clear()
        entries.forEach { removeCallbacks(it.runnable) }
    }

    fun pendingCount(): Int = pending.size
}
