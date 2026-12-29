package me.lucky.wasted.trigger.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import java.util.*
import kotlin.concurrent.timerTask

import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.admin.wipe.WipeStatusPresentation
import me.lucky.wasted.admin.wipe.WipeStatusRefresh
import me.lucky.wasted.admin.wipe.WipeSupportStatus
import me.lucky.wasted.Preferences
import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils

@RequiresApi(Build.VERSION_CODES.N)
class TileService : TileService() {
    private lateinit var prefs: Preferences
    private lateinit var admin: DeviceAdminManager
    private lateinit var utils: Utils
    private var counter = 0
    private var timer: Timer? = null
    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wipeStatusRefresh by lazy {
        WipeStatusRefresh(Dispatchers.IO) { admin.getWipeStatusSnapshot() }
    }
    private var statusRefreshJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        init()
    }

    private fun init() {
        prefs = Preferences.new(this)
        admin = DeviceAdminManager(this)
        utils = Utils(this)
    }

    override fun onStartListening() {
        super.onStartListening()
        statusRefreshJob?.cancel()
        statusRefreshJob = wipeStatusRefresh.launchInto(tileScope) { result ->
            if (!tileScope.isActive) return@launchInto
            applyAvailability(result.getOrNull())
        }
    }

    private fun applyAvailability(status: WipeSupportStatus?) {
        val hasWipeCapability = WipeStatusPresentation.tileAvailable(prefs.isEnabled, status)
        update(if (hasWipeCapability) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE)
    }

    override fun onClick() {
        super.onClick()
        if (!prefs.isWipeData) {
            utils.fire(Trigger.TILE, false)
            return
        }
        val v = counter
        counter++
        when (v) {
            0 -> {
                update(Tile.STATE_ACTIVE)
                timer?.cancel()
                timer = Timer()
                timer?.schedule(timerTask {
                    utils.fire(Trigger.TILE)
                }, prefs.triggerTileDelay)
            }
            else -> {
                timer?.cancel()
                update(Tile.STATE_INACTIVE)
                counter = 0
            }
        }
    }

    override fun onDestroy() {
        statusRefreshJob?.cancel()
        statusRefreshJob = null
        tileScope.cancel()
        timer?.cancel()
        timer = null
        super.onDestroy()
    }

    private fun update(tileState: Int) {
        qsTile.state = tileState
        qsTile.updateTile()
    }
}
