package me.lucky.wasted.trigger.shared

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Dispatches local trigger work off the caller/main thread. */
fun interface TriggerDispatcher {
    /**
     * Hands [task] to the execution anchor. Returns once the task has been accepted; throws only
     * if the task was not accepted anywhere (so the caller can fail closed without losing it).
     */
    fun dispatch(task: () -> Unit)
}

/**
 * Fallback background dispatcher for local triggers. Production local triggers use the dedicated
 * foreground [TriggerExecutionService] anchor; this executor is only used when the platform
 * refuses the foreground launch (for example Android 12+ background FGS restrictions), so an
 * emergency trigger is never silently dropped. No P2P/remote/UI object is constructed or
 * consulted by this path.
 */
object BackgroundTriggerDispatcher : TriggerDispatcher {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "wasted-trigger-action").apply { isDaemon = true }
    }

    override fun dispatch(task: () -> Unit) {
        executor.execute(task)
    }
}

/**
 * Process-wide single-flight gate for local trigger dispatch (F18/NEW-04). A second local trigger
 * arriving while another action is still active is rejected/coalesced at dispatch, never queued
 * behind the first one. The gate is released when the active action finishes.
 */
class TriggerFlightGate {
    private val inFlight = AtomicBoolean(false)

    fun tryAcquire(): Boolean = inFlight.compareAndSet(false, true)

    fun release() {
        inFlight.set(false)
    }

    companion object {
        val shared = TriggerFlightGate()
    }
}

/** Single-use task handoff table between the dispatcher and the foreground service anchor. */
class TriggerTaskRegistry {
    private val tasks = ConcurrentHashMap<Long, () -> Unit>()

    fun register(token: Long, task: () -> Unit) {
        check(tasks.putIfAbsent(token, task) == null) { "Duplicate trigger token: $token" }
    }

    /** Removes and returns the registered task; a token can be consumed exactly once. */
    fun take(token: Long): (() -> Unit)? = tasks.remove(token)

    fun remove(token: Long) {
        tasks.remove(token)
    }

    fun size(): Int = tasks.size
}

/**
 * Registers the trigger task and launches the foreground anchor exactly once. If the launch fails
 * (platform foreground-service restriction, SecurityException, ...), the task is removed from the
 * anchor registry and handed to [fallback] instead, so it can never run twice. Framework-free so
 * the dispatcher/service handoff is JVM-testable.
 */
class AnchoredTriggerDispatcher(
    private val registry: TriggerTaskRegistry,
    private val nextToken: () -> Long,
    private val launch: (Long) -> Unit,
    private val fallback: TriggerDispatcher = BackgroundTriggerDispatcher,
    private val onFallback: (Throwable) -> Unit = {},
) : TriggerDispatcher {
    override fun dispatch(task: () -> Unit) {
        val token = nextToken()
        registry.register(token, task)
        try {
            launch(token)
        } catch (exc: Throwable) {
            registry.remove(token)
            runCatching { onFallback(exc) }
            try {
                fallback.dispatch(task)
            } catch (fallbackExc: Throwable) {
                fallbackExc.addSuppressed(exc)
                throw fallbackExc
            }
        }
    }
}

/**
 * Service-side execution queue: consumes a registered task exactly once, runs tasks sequentially
 * on [executor], and invokes [onIdle] when the last active task finishes so the host service can
 * stop itself. Framework-free for JVM tests of the dispatcher/service seam.
 */
class TriggerServiceRunner(
    private val registry: TriggerTaskRegistry,
    private val executor: Executor,
    private val onIdle: () -> Unit,
) {
    private val lock = Any()
    private var active = 0

    fun hasActiveTasks(): Boolean = synchronized(lock) { active > 0 }

    fun submit(token: Long): Boolean {
        val task = registry.take(token) ?: return false
        synchronized(lock) { active++ }
        try {
            executor.execute {
                try {
                    task()
                } finally {
                    val idle = synchronized(lock) {
                        active--
                        active == 0
                    }
                    if (idle) onIdle()
                }
            }
        } catch (exc: Throwable) {
            val idle = synchronized(lock) {
                active--
                active == 0
            }
            if (idle) onIdle()
            throw exc
        }
        return true
    }
}
