package me.lucky.wasted.trigger.broadcast

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

import java.util.concurrent.atomic.AtomicBoolean

import me.lucky.wasted.Preferences
import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils

class BroadcastReceiver : BroadcastReceiver() {
    companion object {
        const val KEY = "code"
        const val ACTION = "me.lucky.wasted.action.TRIGGER"

        fun panic(
            context: Context,
            intent: Intent?,
            trigger: Trigger,
            onComplete: () -> Unit = {},
        ): Boolean {
            if (intent?.action != ACTION) {
                onComplete()
                return false
            }
            val secret = Preferences.new(context).secret
            // Fail closed: an empty stored secret must never match an empty/absent extra,
            // otherwise any app could fire a lock/wipe broadcast. `assert` is a no-op in
            // release builds, so this is an explicit guard.
            if (secret.isEmpty()) {
                onComplete()
                return false
            }
            if (intent.getStringExtra(KEY)?.trim() != secret) {
                onComplete()
                return false
            }
            return try {
                Utils(context).fire(trigger, onComplete = onComplete)
                true
            } catch (t: Throwable) {
                onComplete()
                throw t
            }
        }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val finish = {
            if (finished.compareAndSet(false, true)) {
                runCatching { pending.finish() }
            }
        }
        try {
            if (!panic(ctx, intent, Trigger.BROADCAST, finish)) finish()
        } catch (t: Throwable) {
            finish()
            throw t
        }
    }
}
