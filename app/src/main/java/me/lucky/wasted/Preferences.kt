package me.lucky.wasted

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.UserManager
import android.util.Log
import me.lucky.wasted.security.LegacyEncryptedPreferencesReader
import me.lucky.wasted.security.TinkEncryptedSharedPreferences

private data class PreferenceStores(
    val primary: SharedPreferences,
    val mirror: SharedPreferences?,
    val credentialUnavailable: Boolean = false,
    val primaryIsDpsMirror: Boolean = false,
)

data class DebugModeReconciliationResult(
    val success: Boolean,
    val debugMode: Boolean,
    val changed: Boolean = false,
    val reason: String? = null,
)

class Preferences private constructor(
    private val stores: PreferenceStores,
    private val isDebuggable: Boolean,
    private val debugModeMarker: SharedPreferences?,
) {
    private val prefs: SharedPreferences get() = stores.primary
    private val mirror: SharedPreferences? get() = stores.mirror
    private val credentialUnavailable: Boolean get() = stores.credentialUnavailable

    companion object {
        private const val TAG = "Preferences"
        private const val DEFAULT_TRIGGER_LOCK_COUNT = 7 * 24 * 60
        private const val DEFAULT_TRIGGER_TILE_DELAY = 2000L

        private const val ENABLED = "enabled"
        private const val SECRET = "secret"
        private const val WIPE_DATA = "wipe_data"
        private const val WIPE_EMBEDDED_SIM = "wipe_embedded_sim"

        private const val RECAST_ENABLED = "recast_enabled"
        private const val RECAST_ACTION = "recast_action"
        private const val RECAST_RECEIVER = "recast_receiver"
        private const val RECAST_EXTRA_KEY = "recast_extra_key"
        private const val RECAST_EXTRA_VALUE = "recast_extra_value"
        private const val REMOTE_RESET_CONFIRMATION = "remote_reset_confirmation"
        private const val BIOMETRIC_UNLOCK = "biometric_unlock"
        private const val DEBUG_MODE = DebugModePolicy.DEBUG_MODE_KEY
        private const val TIMER_SCHEDULED_AT = "timer_scheduled_at"
        private const val TIMER_DURATION_MINUTES = "timer_duration_minutes"

        private const val P2P_ACTIVE = "p2p_enabled"

        private const val TRIGGERS = "triggers"
        private const val TRIGGER_LOCK_COUNT = "trigger_lock_count"
        private const val TRIGGER_TILE_DELAY = "trigger_tile_delay"
        private const val TRIGGER_APPLICATION_OPTIONS = "trigger_application_options"

        private const val FILE_NAME = "sec_shared_prefs"

        // migration
        private const val AUTHENTICATION_CODE = "authentication_code"
        private const val WIPE_ON_INACTIVITY_COUNT = "wipe_on_inactivity_count"

        private fun openCredential(ctx: Context): SharedPreferences =
            TinkEncryptedSharedPreferences.create(
                ctx,
                FILE_NAME,
                legacyEntriesProvider = {
                    LegacyEncryptedPreferencesReader.readEntries(ctx, FILE_NAME)
                },
            )

        private fun openStoresForContext(ctx: Context, encrypted: Boolean): PreferenceStores {
            val directBoot = DirectBootPreferences.open(ctx)
            if (!encrypted) {
                return PreferenceStores(
                    primary = directBoot,
                    mirror = null,
                    primaryIsDpsMirror = true,
                )
            }
            return try {
                PreferenceStores(
                    primary = openCredential(ctx),
                    mirror = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) directBoot else null,
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Credential store unavailable; using DPS mirror fail-closed")
                PreferenceStores(
                    primary = directBoot,
                    mirror = null,
                    credentialUnavailable = true,
                    primaryIsDpsMirror = true,
                )
            }
        }

        fun new(ctx: Context): Preferences {
            val unlocked = Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
                ctx.getSystemService(UserManager::class.java).isUserUnlocked
            return create(
                isUserUnlocked = unlocked,
                isDebuggable = DebugModePolicy.isDebuggable(ctx),
                directBootPrefs = DirectBootPreferences.open(ctx),
                credentialPrefs = { openCredential(ctx) },
                debugModeMarker = DirectBootPreferences.openDebugModeMarker(ctx),
            )
        }

        /**
         * Storage/user-lock seam: a locked process only opens the device-protected plaintext
         * mirror and never touches the credential-protected provider. When unlocked, writes
         * go through the credential store and the DPS mirror synchronously. If the credential
         * store cannot be opened, reads fall back to the DPS mirror while Debug Mode stays
         * fail-closed (ON) and Debug Mode writes are refused.
         */
        internal fun create(
            isUserUnlocked: Boolean,
            isDebuggable: Boolean,
            directBootPrefs: SharedPreferences,
            credentialPrefs: () -> SharedPreferences,
            debugModeMarker: SharedPreferences? = null,
        ): Preferences {
            val stores = if (isUserUnlocked) {
                try {
                    val credential = credentialPrefs()
                    PreferenceStores(
                        primary = credential,
                        mirror = directBootPrefs.takeIf { it !== credential },
                    )
                } catch (_: Throwable) {
                    Log.e(TAG, "Credential store unavailable; using DPS mirror fail-closed")
                    PreferenceStores(
                        primary = directBootPrefs,
                        mirror = null,
                        credentialUnavailable = true,
                        primaryIsDpsMirror = true,
                    )
                }
            } else {
                PreferenceStores(
                    primary = directBootPrefs,
                    mirror = null,
                    primaryIsDpsMirror = true,
                )
            }
            return Preferences(stores, isDebuggable, debugModeMarker)
        }
    }

    constructor(ctx: Context, encrypted: Boolean = true) : this(
        stores = openStoresForContext(ctx, encrypted),
        isDebuggable = DebugModePolicy.isDebuggable(ctx),
        debugModeMarker = DirectBootPreferences.openDebugModeMarker(ctx),
    )

    private val defaultDebugMode: Boolean = DebugModePolicy.defaultForBuild(isDebuggable)

    /**
     * Visible storage failure hook for callers/tests; production failures are also logged.
     * Debug Mode uses its own verified write path and never reaches this hook.
     */
    internal var onWriteFailure: ((key: String, mirror: Boolean) -> Unit)? = null

    private fun <T> readSafe(key: String, default: T, read: (SharedPreferences) -> T): T {
        return try {
            read(prefs)
        } catch (_: Throwable) {
            Log.e(TAG, "Credential preference read failed for $key; using DPS mirror fallback")
            val target = mirror?.takeIf { it !== prefs } ?: return default
            try {
                read(target)
            } catch (_: Throwable) {
                Log.e(TAG, "DPS mirror preference read failed for $key")
                default
            }
        }
    }

    private fun writeToStores(
        key: String,
        write: (SharedPreferences.Editor) -> Unit,
        verify: (SharedPreferences) -> Boolean,
    ): Boolean {
        var success = true
        fun commit(store: SharedPreferences, isMirror: Boolean) {
            val ok = try {
                val committed = store.edit().also(write).commit()
                committed && verify(store)
            } catch (_: Throwable) {
                false
            }
            if (!ok) {
                success = false
                val label = if (isMirror) "DPS mirror" else "Credential store"
                Log.e(TAG, "$label write failed for $key; configuration may be stale")
                onWriteFailure?.invoke(key, isMirror)
            }
        }
        commit(prefs, stores.primaryIsDpsMirror)
        val target = mirror?.takeIf { it !== prefs }
        if (target != null) commit(target, isMirror = true)
        return success
    }

    private fun putBoolean(key: String, value: Boolean) {
        writeToStores(
            key,
            write = { it.putBoolean(key, value) },
            verify = { store -> store.contains(key) && store.getBoolean(key, !value) == value },
        )
    }

    private fun putInt(key: String, value: Int) {
        writeToStores(
            key,
            write = { it.putInt(key, value) },
            verify = { store ->
                val sentinel = if (value == Int.MAX_VALUE) Int.MIN_VALUE else value + 1
                store.contains(key) && store.getInt(key, sentinel) == value
            },
        )
    }

    private fun putLong(key: String, value: Long) {
        writeToStores(
            key,
            write = { it.putLong(key, value) },
            verify = { store ->
                val sentinel = if (value == Long.MAX_VALUE) Long.MIN_VALUE else value + 1
                store.contains(key) && store.getLong(key, sentinel) == value
            },
        )
    }

    private fun putString(key: String, value: String) {
        writeToStores(
            key,
            write = { it.putString(key, value) },
            verify = { store -> store.contains(key) && store.getString(key, null) == value },
        )
    }

    var isEnabled: Boolean
        get() = readSafe(ENABLED, false) { it.getBoolean(ENABLED, false) }
        set(value) = putBoolean(ENABLED, value)

    var triggers: Int
        get() = readSafe(TRIGGERS, 0) { it.getInt(TRIGGERS, 0) }
        set(value) = putInt(TRIGGERS, value)

    var secret: String
        get() = readSafe(SECRET, "") { store ->
            store.getString(
                SECRET,
                store.getString(AUTHENTICATION_CODE, "") ?: "",
            ) ?: ""
        }
        set(value) = putString(SECRET, value)

    var isWipeData: Boolean
        get() = readSafe(WIPE_DATA, false) { it.getBoolean(WIPE_DATA, false) }
        set(value) = putBoolean(WIPE_DATA, value)

    var isWipeEmbeddedSim: Boolean
        get() = readSafe(WIPE_EMBEDDED_SIM, false) { it.getBoolean(WIPE_EMBEDDED_SIM, false) }
        set(value) = putBoolean(WIPE_EMBEDDED_SIM, value)

    var triggerLockCount: Int
        get() = readSafe(TRIGGER_LOCK_COUNT, DEFAULT_TRIGGER_LOCK_COUNT) { store ->
            store.getInt(
                TRIGGER_LOCK_COUNT,
                store.getInt(WIPE_ON_INACTIVITY_COUNT, DEFAULT_TRIGGER_LOCK_COUNT),
            )
        }
        set(value) = putInt(TRIGGER_LOCK_COUNT, value)

    var triggerTileDelay: Long
        get() = readSafe(TRIGGER_TILE_DELAY, DEFAULT_TRIGGER_TILE_DELAY) {
            it.getLong(TRIGGER_TILE_DELAY, DEFAULT_TRIGGER_TILE_DELAY)
        }
        set(value) = putLong(TRIGGER_TILE_DELAY, value)

    var triggerApplicationOptions: Int
        get() = readSafe(TRIGGER_APPLICATION_OPTIONS, 0) {
            it.getInt(TRIGGER_APPLICATION_OPTIONS, 0)
        }
        set(value) = putInt(TRIGGER_APPLICATION_OPTIONS, value)

    var isRecastEnabled: Boolean
        get() = readSafe(RECAST_ENABLED, false) { it.getBoolean(RECAST_ENABLED, false) }
        set(value) = putBoolean(RECAST_ENABLED, value)

    var recastAction: String
        get() = readSafe(RECAST_ACTION, "") { it.getString(RECAST_ACTION, "") ?: "" }
        set(value) = putString(RECAST_ACTION, value)

    var recastReceiver: String
        get() = readSafe(RECAST_RECEIVER, "") { it.getString(RECAST_RECEIVER, "") ?: "" }
        set(value) = putString(RECAST_RECEIVER, value)

    var recastExtraKey: String
        get() = readSafe(RECAST_EXTRA_KEY, "") { it.getString(RECAST_EXTRA_KEY, "") ?: "" }
        set(value) = putString(RECAST_EXTRA_KEY, value)

    var recastExtraValue: String
        get() = readSafe(RECAST_EXTRA_VALUE, "") { it.getString(RECAST_EXTRA_VALUE, "") ?: "" }
        set(value) = putString(RECAST_EXTRA_VALUE, value)

    var p2pEnabled: Boolean
        get() = readSafe(P2P_ACTIVE, false) { it.getBoolean(P2P_ACTIVE, false) }
        set(value) = putBoolean(P2P_ACTIVE, value)

    var remoteResetConfirmationEnabled: Boolean
        get() = readSafe(REMOTE_RESET_CONFIRMATION, false) {
            it.getBoolean(REMOTE_RESET_CONFIRMATION, false)
        }
        set(value) = putBoolean(REMOTE_RESET_CONFIRMATION, value)

    /** Defaults ON to preserve the existing app-lock behavior. */
    var isBiometricUnlockEnabled: Boolean
        get() = readSafe(BIOMETRIC_UNLOCK, true) { it.getBoolean(BIOMETRIC_UNLOCK, true) }
        set(value) = putBoolean(BIOMETRIC_UNLOCK, value)

    /**
     * Missing value uses the build-type default (debug: ON, release: OFF) only on a fresh
     * install. Stored values win; wrong types, decode/read errors, and initialized-but-lost
     * state fail closed (ON).
     */
    var isDebugMode: Boolean
        get() = readDebugMode()
        set(value) {
            if (!setDebugMode(value)) {
                throw DebugModePersistenceException("Unable to persist Debug Mode=$value")
            }
        }

    /**
     * Verified write-through to both the credential store and the DPS plaintext mirror.
     * Refuses to persist while the credential store is unavailable so fail-closed ON cannot be
     * silently cleared.
     */
    fun setDebugMode(value: Boolean): Boolean {
        if (credentialUnavailable) {
            Log.e(TAG, "Refusing Debug Mode write: credential store unavailable")
            return false
        }
        return DebugModePolicy.writeVerified(prefs, mirror, value, debugModeMarker)
    }

    /**
     * Reconciles credential-protected and DPS mirror Debug Mode state on unlock.
     *
     * Authority order: a valid explicit DPS mirror value wins over a valid explicit credential
     * value because direct-boot writes only reach the DPS mirror; every unlocked write reaches
     * both stores. Corrupt, wrong-type, initialized-empty, or unreadable state in either store
     * fails closed (ON) without overwriting it with a value from the other store.
     */
    fun reconcileDebugMode(): DebugModeReconciliationResult {
        if (credentialUnavailable) {
            return DebugModeReconciliationResult(false, true, reason = "credential_store_unavailable")
        }
        fun failed(reason: String) = DebugModeReconciliationResult(false, true, reason = reason)
        val primary = DebugModePolicy.read(prefs, debugModeMarker)
        val mirrorState = mirror?.takeIf { it !== prefs }
            ?.let { DebugModePolicy.read(it, debugModeMarker) }
        if (primary.readFailed) return failed("credential_store_read_failed")
        if (primary.initialized && primary.stored == null) {
            return failed("credential_store_initialized_empty")
        }
        if (mirrorState != null) {
            if (mirrorState.readFailed) return failed("mirror_read_failed")
            if (mirrorState.initialized && mirrorState.stored == null) {
                return failed("mirror_initialized_empty")
            }
        }
        if (primary.stored == null && mirrorState?.stored == null) {
            val ok = setDebugMode(defaultDebugMode)
            return if (ok) {
                DebugModeReconciliationResult(true, defaultDebugMode, changed = true)
            } else {
                failed("debug_mode_write_failed")
            }
        }
        val chosen = mirrorState?.stored ?: primary.stored!!
        val mirrorMatches = mirrorState == null || mirrorState.stored == chosen
        val consistent = primary.stored == chosen && mirrorMatches
        val initialized = primary.initialized && (mirrorState == null || mirrorState.initialized)
        if (consistent && initialized) {
            return DebugModeReconciliationResult(true, chosen, changed = false)
        }
        val ok = setDebugMode(chosen)
        return if (ok) {
            DebugModeReconciliationResult(true, chosen, changed = true)
        } else {
            failed("debug_mode_write_failed")
        }
    }

    /** Applies an explicit direct-boot Debug Mode snapshot without reviving corrupt state. */
    fun applyDirectBootDebugMode(value: Boolean): Boolean {
        if (credentialUnavailable) return false
        val primary = DebugModePolicy.read(prefs, debugModeMarker)
        if (primary.readFailed || (primary.initialized && primary.stored == null)) {
            Log.e(TAG, "Refusing direct-boot Debug Mode apply over unreadable/corrupt state")
            return false
        }
        if (primary.stored == value && primary.initialized) return true
        return setDebugMode(value)
    }

    fun initializeDebugModeIfMissing(): Boolean = reconcileDebugMode().success

    private fun readDebugMode(): Boolean {
        if (credentialUnavailable) return true
        val primary = DebugModePolicy.read(prefs, debugModeMarker)
        val mirrorState = mirror?.takeIf { it !== prefs }
            ?.let { DebugModePolicy.read(it, debugModeMarker) }
        if (primary.readFailed || mirrorState?.readFailed == true) return true
        if (primary.initialized && primary.stored == null) return true
        if (mirrorState != null) {
            if (mirrorState.initialized && mirrorState.stored == null) return true
            if (!primary.initialized && primary.stored == null && mirrorState.initialized) {
                return mirrorState.stored ?: true
            }
            if (primary.stored != null && mirrorState.stored != null &&
                primary.stored != mirrorState.stored
            ) {
                return true
            }
        }
        val stored = primary.stored ?: mirrorState?.stored
        val initialized = primary.initialized || (mirrorState?.initialized == true)
        return DebugModePolicy.resolve(stored, isDebuggable, initialized = initialized)
    }

    var timerScheduledAtMs: Long
        get() = readSafe(TIMER_SCHEDULED_AT, 0L) { it.getLong(TIMER_SCHEDULED_AT, 0L) }
        set(value) = putLong(TIMER_SCHEDULED_AT, value)

    var timerDurationMinutes: Int
        get() = readSafe(TIMER_DURATION_MINUTES, 0) { it.getInt(TIMER_DURATION_MINUTES, 0) }
        set(value) = putInt(TIMER_DURATION_MINUTES, value)

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
}

enum class Trigger(val value: Int) {
    PANIC_KIT(1),
    TILE(1 shl 1),
    SHORTCUT(1 shl 2),
    BROADCAST(1 shl 3),
    NOTIFICATION(1 shl 4),
    LOCK(1 shl 5),
    USB(1 shl 6),
    APPLICATION(1 shl 7),
}

enum class ApplicationOption(val value: Int) {
    SIGNAL(1),
    TELEGRAM(1 shl 1),
    THREEMA(1 shl 2),
    SESSION(1 shl 3),
}
