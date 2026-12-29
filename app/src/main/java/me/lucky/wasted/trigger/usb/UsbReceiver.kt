package me.lucky.wasted.trigger.usb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager

import java.util.concurrent.atomic.AtomicBoolean

import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils

class UsbReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED &&
            intent?.action != UsbManager.ACTION_USB_ACCESSORY_ATTACHED) return
        val utils = Utils(ctx)
        if (!utils.isDeviceLocked()) return
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val finish = {
            if (finished.compareAndSet(false, true)) {
                runCatching { pending.finish() }
            }
        }
        try {
            utils.fire(Trigger.USB, onComplete = finish)
        } catch (t: Throwable) {
            finish()
            throw t
        }
    }
}
