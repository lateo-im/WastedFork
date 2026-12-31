package me.lucky.wasted.admin.environment

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Lifecycle-safe refresh seam for the in-app environment and setup guide (D16/E2).
 *
 * The [load] lambda is expected to use the off-main Android environment probe (which switches to
 * the IO dispatcher). [launchInto] ties delivery to a lifecycle [scope]: cancellation suppresses
 * [onResult], so destroyed views never receive a stale assessment.
 */
class EnvironmentGuideRefresh(
    private val loadAssessment: suspend () -> EnvironmentAssessment,
) {
    suspend fun load(): EnvironmentAssessment = loadAssessment()

    fun launchInto(
        scope: CoroutineScope,
        onResult: (Result<EnvironmentAssessment>) -> Unit,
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
