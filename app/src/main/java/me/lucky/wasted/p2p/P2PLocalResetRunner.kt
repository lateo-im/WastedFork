package me.lucky.wasted.p2p

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs the explicit local reset from the P2P screen off the caller/main thread and delivers the
 * result on the caller's coroutine dispatcher (main for the fragment), only while [isActive]
 * still reports that the UI host is attached (F18/NEW-03). The confirmation dialog and user
 * messages stay in [P2PNetworkFragment]; this seam is framework-free and JVM-testable.
 */
object P2PLocalResetRunner {
    suspend fun <T> runOffMain(
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        isActive: () -> Boolean,
        execute: () -> T,
        deliver: (T) -> Unit,
    ) {
        val result = withContext(ioDispatcher) { execute() }
        if (isActive()) deliver(result)
    }
}
