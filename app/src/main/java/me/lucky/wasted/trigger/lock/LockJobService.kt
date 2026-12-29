package me.lucky.wasted.trigger.lock

import android.app.job.JobParameters
import android.app.job.JobService

import java.util.concurrent.atomic.AtomicBoolean

import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils

class LockJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        TimerCoordinator.create(this).onTimerFired()
        val jobParams = params ?: run {
            Utils(this).fire(Trigger.LOCK)
            return false
        }
        val finished = AtomicBoolean(false)
        val finish = {
            if (finished.compareAndSet(false, true)) {
                runCatching { jobFinished(jobParams, false) }
            }
        }
        return try {
            Utils(this).fire(Trigger.LOCK, onComplete = finish)
            // The handoff completes synchronously; keep the job alive only if it did not.
            !finished.get()
        } catch (t: Throwable) {
            finish()
            false
        }
    }

    override fun onStopJob(params: JobParameters?): Boolean { return true }
}
