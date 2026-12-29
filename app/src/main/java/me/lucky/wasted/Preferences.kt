package me.lucky.wasted

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.UserManager
import me.lucky.wasted.security.LegacyEncryptedPreferencesReader
import me.lucky.wasted.security.TinkEncryptedSharedPreferences

class Preferences private constructor(
    private val prefs: SharedPreferences,
    private val mirror: SharedPreferences?,
    private val isDebuggable: Boolean,
    private val debugModeMarker: SharedPreferences?,
) {
    companion object {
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

        fun new(ctx: Context): Preferences {
            val unlocked = Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
                ctx.getSystemService(UserManager::class.java).isUserUnlocked
            return create(
                isUserUnlocked = unlocked,
                isDebuggable = DebugModePolicy.isDebuggable(ctx),
                directBootPrefs = DirectBootPreferences.open(ctx),
                credentialPrefs = {
                    TinkEncryptedSharedPreferences.create(
                        ctx,
                        FILE_NAME,
                        legacyEntriesProvider = {
                            LegacyEncryptedPreferencesReader.readEntries(ctx, FILE_NAME)
                        },
                    )
                },
                debugModeMarker = DirectBootPreferences.openDebugModeMarker(ctx),
            )
        }

        /**
         * Storage/user-lock seam: a locked process only opens the device-protected plaintext
         * mirror and never touches the credential-protected provider. When unlocked, writes
         * go through the credential store and the DPS mirror synchronously.
         */
        internal fun create(
            isUserUnlocked: Boolean,
            isDebuggable: Boolean,
            directBootPrefs: SharedPreferences,
            credentialPrefs: () -> SharedPreferences,
            debugModeMarker: SharedPreferences? = null,
        ): Preferences = if (isUserUnlocked) {
            Preferences(credentialPrefs(), directBootPrefs, isDebuggable, debugModeMarker)
        } else {
            Preferences(directBootPrefs, null, isDebuggable, debugModeMarker)
        }
    }

    constructor(ctx: Context, encrypted: Boolean = true) : this(
        prefs = if (encrypted) {
            TinkEncryptedSharedPreferences.create(
                ctx,
                FILE_NAME,
                legacyEntriesProvider = {
                    LegacyEncryptedPreferencesReader.readEntries(ctx, FILE_NAME)
                },
            )
        } else {
            DirectBootPreferences.open(ctx)
        },
        mirror = if (encrypted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            DirectBootPreferences.open(ctx)
        } else {
            null
        },
        isDebuggable = DebugModePolicy.isDebuggable(ctx),
        debugModeMarker = DirectBootPreferences.openDebugModeMarker(ctx),
    )

    private val defaultDebugMode: Boolean = DebugModePolicy.defaultForBuild(isDebuggable)

    private fun writeToStores(action: (SharedPreferences.Editor) -> Unit) {
        runCatching { prefs.edit().also(action).commit() }
        val target = mirror?.takeIf { it !== prefs } ?: return
        runCatching { target.edit().also(action).commit() }
    }

    private fun putBoolean(key: String, value: Boolean) =
        writeToStores { it.putBoolean(key, value) }

    private fun putInt(key: String, value: Int) =
        writeToStores { it.putInt(key, value) }

    private fun putLong(key: String, value: Long) =
        writeToStores { it.putLong(key, value) }

    private fun putString(key: String, value: String) =
        writeToStores { it.putString(key, value) }

    var isEnabled: Boolean
        get() = prefs.getBoolean(ENABLED, false)
        set(value) = putBoolean(ENABLED, value)

    var triggers: Int
        get() = prefs.getInt(TRIGGERS, 0)
        set(value) = putInt(TRIGGERS, value)

    var secret: String
        get() = prefs.getString(
            SECRET,
            prefs.getString(AUTHENTICATION_CODE, "") ?: "",
        ) ?: ""
        set(value) = putString(SECRET, value)

    var isWipeData: Boolean
        get() = prefs.getBoolean(WIPE_DATA, false)
        set(value) = putBoolean(WIPE_DATA, value)

    var isWipeEmbeddedSim: Boolean
        get() = prefs.getBoolean(WIPE_EMBEDDED_SIM, false)
        set(value) = putBoolean(WIPE_EMBEDDED_SIM, value)

    var triggerLockCount: Int
        get() = prefs.getInt(
            TRIGGER_LOCK_COUNT,
            prefs.getInt(WIPE_ON_INACTIVITY_COUNT, DEFAULT_TRIGGER_LOCK_COUNT),
        )
        set(value) = putInt(TRIGGER_LOCK_COUNT, value)

    var triggerTileDelay: Long
        get() = prefs.getLong(TRIGGER_TILE_DELAY, DEFAULT_TRIGGER_TILE_DELAY)
        set(value) = putLong(TRIGGER_TILE_DELAY, value)

    var triggerApplicationOptions: Int
        get() = prefs.getInt(TRIGGER_APPLICATION_OPTIONS, 0)
        set(value) = putInt(TRIGGER_APPLICATION_OPTIONS, value)

    var isRecastEnabled: Boolean
        get() = prefs.getBoolean(RECAST_ENABLED, false)
        set(value) = putBoolean(RECAST_ENABLED, value)

    var recastAction: String
        get() = prefs.getString(RECAST_ACTION, "") ?: ""
        set(value) = putString(RECAST_ACTION, value)

    var recastReceiver: String
        get() = prefs.getString(RECAST_RECEIVER, "") ?: ""
        set(value) = putString(RECAST_RECEIVER, value)

    var recastExtraKey: String
        get() = prefs.getString(RECAST_EXTRA_KEY, "") ?: ""
        set(value) = putString(RECAST_EXTRA_KEY, value)

    var recastExtraValue: String
        get() = prefs.getString(RECAST_EXTRA_VALUE, "") ?: ""
        set(value) = putString(RECAST_EXTRA_VALUE, value)

    var p2pEnabled: Boolean
        get() = prefs.getBoolean(P2P_ACTIVE, false)
        set(value) = putBoolean(P2P_ACTIVE, value)

    var remoteResetConfirmationEnabled: Boolean
        get() = prefs.getBoolean(REMOTE_RESET_CONFIRMATION, false)
        set(value) = putBoolean(REMOTE_RESET_CONFIRMATION, value)

    /** Defaults ON to preserve the existing app-lock behavior. */
    var isBiometricUnlockEnabled: Boolean
        get() = runCatching { prefs.getBoolean(BIOMETRIC_UNLOCK, true) }.getOrDefault(true)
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

    /** Verified write-through to both the credential store and the DPS plaintext mirror. */
    fun setDebugMode(value: Boolean): Boolean =
        DebugModePolicy.writeVerified(prefs, mirror, value, debugModeMarker)

    fun initializeDebugModeIfMissing(): Boolean = try {
        val primary = DebugModePolicy.read(prefs, debugModeMarker)
        val mirrorState = mirror?.takeIf { it !== prefs }
            ?.let { DebugModePolicy.read(it, debugModeMarker) }
        if (primary.readFailed || mirrorState?.readFailed == true) {
            false
        } else if (primary.initialized && primary.stored == null) {
            false
        } else if (mirrorState?.initialized == true && mirrorState.stored == null) {
            false
        } else {
            val stored = primary.stored ?: mirrorState?.stored
            when {
                stored != null -> setDebugMode(stored)
                primary.initialized || mirrorState?.initialized == true -> false
                else -> setDebugMode(defaultDebugMode)
            }
        }
    } catch (_: Throwable) {
        false
    }

    private fun readDebugMode(): Boolean {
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
        get() = prefs.getLong(TIMER_SCHEDULED_AT, 0L)
        set(value) = putLong(TIMER_SCHEDULED_AT, value)

    var timerDurationMinutes: Int
        get() = prefs.getInt(TIMER_DURATION_MINUTES, 0)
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
