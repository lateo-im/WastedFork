package me.lucky.wasted.trigger.shared

import java.util.concurrent.Executors

/** Dispatches local trigger work off the caller/main thread. */
fun interface TriggerDispatcher {
    fun dispatch(task: () -> Unit)
}

/**
 * Process-wide background dispatcher for local triggers. The wipe sequence (lock, reset, recast)
 * never runs on the caller/main thread; `ResetExecutor` still enforces the process-wide
 * single-flight lock. No P2P/remote/UI object is constructed or consulted by this path.
 */
object BackgroundTriggerDispatcher : TriggerDispatcher {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "wasted-trigger-action").apply { isDaemon = true }
    }

    override fun dispatch(task: () -> Unit) {
        executor.execute(task)
    }
}
