package me.lucky.wasted

import android.app.Application
import android.os.UserManager
import android.util.Log
import com.google.android.material.color.DynamicColors

import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.shizuku.ShizukuManager

class Application : Application() {

    companion object {
        private const val TAG = "Application"

        /**
         * App-wide ShizukuManager singleton. Initialized in onCreate() before any component starts.
         * Access safely: `(context.applicationContext as? Application)?.shizuku`
         */
        lateinit var shizuku: ShizukuManager
            private set
    }

    private var unlockedInitialized = false

    @Volatile
    var lastUnlockReconciliation: UnlockReconciliationResult? = null
        private set

    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        shizuku = ShizukuManager(this)
        initializeAfterUnlock()
    }

    /**
     * Runs the shared unlock reconciliation once per unlocked process. The result is returned to
     * callers and cached for UI/status inspection; failures are logged and never throw.
     */
    fun initializeAfterUnlock(): UnlockReconciliationResult? {
        if (!getSystemService(UserManager::class.java).isUserUnlocked) return null
        if (unlockedInitialized) return lastUnlockReconciliation
        val result = try {
            shizuku.init()
            val preferences = Preferences.new(this)
            val policy = RemoteBootPolicy.new(this)
            UnlockReconciliation.reconcile(preferences, policy) { message ->
                Log.e(TAG, message)
            }
        } catch (t: Throwable) {
            val message = "Unlock initialization failed: ${t.javaClass.simpleName}"
            Log.e(TAG, message)
            UnlockReconciliationResult(
                debugModeReconciled = false,
                debugMode = true,
                directBootSnapshotApplied = false,
                mirrorSynced = false,
                errors = listOf(message),
            )
        }
        unlockedInitialized = true
        lastUnlockReconciliation = result
        if (!result.success) {
            Log.e(TAG, "Unlock reconciliation completed with errors: ${result.errors.joinToString("; ")}")
        }
        return result
    }
}
