package me.lucky.wasted.trigger.tile

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

import me.lucky.wasted.admin.wipe.WipeStatusRefresh
import me.lucky.wasted.admin.wipe.WipeSupportStatus

/**
 * Lifecycle seam for the Quick Settings tile status refresh.
 *
 * Starting a refresh while listening cancels any previous refresh. When tile listening stops
 * ([stop]) or the service is destroyed ([destroy]), the in-flight refresh is cancelled and any
 * late result is suppressed. [canApply] lets the Android service guard against applying updates
 * when no tile/lifecycle is active.
 */
class TileStatusRefreshCoordinator(
    private val refresh: WipeStatusRefresh,
    private val onResult: (WipeSupportStatus?) -> Unit,
) {
    private var job: Job? = null
    private var listening = false
    private var destroyed = false
    private var generation = 0L

    fun start(scope: CoroutineScope): Job? {
        if (destroyed) return null
        listening = true
        job?.cancel()
        val token = ++generation
        val launched = refresh.launchInto(scope) { result ->
            if (token != generation || !listening || destroyed) return@launchInto
            onResult(result.getOrNull())
        }
        job = launched
        return launched
    }

    fun stop() {
        listening = false
        generation++
        job?.cancel()
        job = null
    }

    fun destroy() {
        destroyed = true
        listening = false
        generation++
        job?.cancel()
        job = null
    }

    fun canApply(): Boolean = listening && !destroyed
}
