package me.lucky.wasted.trigger.shared

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

import me.lucky.wasted.R

/**
 * Dedicated process-important anchor for the local-trigger destructive sequence (F18/NEW-02).
 *
 * It intentionally contains no P2P, remote, or UI dependency. [onStartCommand] promotes the
 * service to foreground synchronously before taking the single prepared trigger task, then runs
 * that task on a service worker thread. Broadcast/USB receivers and the lock JobService complete
 * their handoff callbacks as soon as this service start is requested, so they never hold
 * `goAsync()`/`jobFinished` for the multi-minute backend timeout budget.
 */
class TriggerExecutionService : Service() {
    companion object {
        private const val TAG = "TriggerExecutionService"
        private const val ACTION_EXECUTE = "me.lucky.wasted.action.EXECUTE_TRIGGER"
        private const val EXTRA_TOKEN = "trigger_token"
        private const val NOTIFICATION_ID = 1002

        internal val registry = TriggerTaskRegistry()
        private val nextToken = AtomicLong(0L)

        /** Production dispatcher that hands local trigger work to this foreground anchor. */
        fun dispatcher(ctx: Context): TriggerDispatcher {
            val appCtx = ctx.applicationContext ?: ctx
            return AnchoredTriggerDispatcher(
                registry = registry,
                nextToken = { nextToken.incrementAndGet() },
                launch = { token ->
                    ContextCompat.startForegroundService(
                        appCtx,
                        Intent(appCtx, TriggerExecutionService::class.java)
                            .setAction(ACTION_EXECUTE)
                            .putExtra(EXTRA_TOKEN, token),
                    )
                },
                fallback = BackgroundTriggerDispatcher,
                onFallback = { exc ->
                    Log.w(
                        TAG,
                        "Foreground anchor unavailable (${exc.javaClass.simpleName}); " +
                            "using background fallback",
                    )
                },
            )
        }
    }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "wasted-trigger-anchor")
    }
    private val runner = TriggerServiceRunner(registry, executor) { stopSelf(lastStartId) }

    @Volatile
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        runCatching { NotificationManager(this).createNotificationChannels() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        if (intent?.action != ACTION_EXECUTE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // Promote to foreground immediately, before touching the task or any other work.
        promoteToForeground()
        val token = intent.getLongExtra(EXTRA_TOKEN, -1L)
        val submitted = token >= 0L && runCatching { runner.submit(token) }.getOrElse { exc ->
            Log.e(TAG, "Trigger submit failed: ${exc.javaClass.simpleName}", exc)
            false
        }
        if (!submitted) {
            Log.w(TAG, "Trigger start without a pending handoff")
            if (!runner.hasActiveTasks()) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground() {
        try {
            val notification = NotificationCompat.Builder(this, NotificationManager.CHANNEL_DEFAULT_ID)
                .setContentTitle(getString(R.string.trigger_service_notification_title))
                .setSmallIcon(android.R.drawable.ic_delete)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build()
            val mask = ForegroundTypes.triggerMask(Build.VERSION.SDK_INT)
            if (mask != 0) {
                startForeground(NOTIFICATION_ID, notification, mask)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            // Never crash the trigger path; the registered task still runs as best effort.
            Log.e(TAG, "startForeground failed: ${t.javaClass.simpleName}")
        }
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        executor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
