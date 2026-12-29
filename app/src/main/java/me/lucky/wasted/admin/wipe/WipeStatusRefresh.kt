package me.lucky.wasted.admin.wipe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Threading seam for UI/tile support+tier refreshes.
 *
 * [evaluate] runs exactly once per [load] call on [ioDispatcher] (never on the caller/main
 * thread). [launchInto] ties a refresh to a lifecycle/service [scope]: cancellation while the
 * evaluation is in flight suppresses [onResult], so destroyed views/services never receive a
 * stale snapshot.
 */
class WipeStatusRefresh(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val evaluate: () -> WipeSupportStatus,
) {
    suspend fun load(): WipeSupportStatus = withContext(ioDispatcher) { evaluate() }

    fun launchInto(
        scope: CoroutineScope,
        onResult: (Result<WipeSupportStatus>) -> Unit,
    ): Job = scope.launch {
        val result = try {
            Result.success(load())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (t: Throwable) {
            Result.failure(t)
        }
        coroutineContext.ensureActive()
        onResult(result)
    }
}
