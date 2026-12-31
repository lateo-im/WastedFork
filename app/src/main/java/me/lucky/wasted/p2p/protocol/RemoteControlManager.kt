package me.lucky.wasted.p2p.protocol

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.*
import me.lucky.wasted.R
import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.admin.ResetExecutor
import me.lucky.wasted.p2p.database.WastedP2PDatabase
import me.lucky.wasted.p2p.models.Message
import me.lucky.wasted.p2p.models.MessageType
import me.lucky.wasted.p2p.network.P2PNetwork
import me.lucky.wasted.p2p.models.Peer

/**
 * Manages remote device control via P2P network.
 * Handles remote reset commands, device locking, and wipe operations.
 *
 * Reset commands reaching this class have already passed the paired-peer/auth ingress gate in
 * P2PController. They execute immediately without a local confirmation dialog, and RESET_ACK is
 * sent best-effort after the local attempt.
 *
 * Log pattern:
 * INFO: "Reset command sent to [peer]"
 * DEBUG: "Reset command received from [peer]"
 * INFO: "Device lock triggered"
 * ERROR: "Device Admin not active" (if applicable)
 */
class RemoteControlManager(
    private val context: Context,
    private val p2pNetwork: P2PNetwork,
    private val scope: CoroutineScope
) : CoroutineScope by scope {

    companion object {
        private const val TAG = "RemoteControl"
    }

    private val gson = Gson()
    private val adminManager = DeviceAdminManager(context)
    private val peerDao = WastedP2PDatabase.getInstance(context).peerDao()

    /**
     * Send reset command to remote peer.
     * After the paired-peer/auth gate the peer executes it immediately.
     */
    fun sendRemoteReset(peer: Peer) {
        Log.d(TAG, "Local action requested")
        
        scope.launch {
            try {
                val payload = mapOf(
                    "action" to "reset",
                    "timestamp" to System.currentTimeMillis(),
                    "deviceId" to getDeviceId(),
                    "deviceName" to getDeviceName()
                )
                
                val message = Message(
                    fromDeviceId = getDeviceId(),
                    toDeviceId = peer.deviceId,
                    type = MessageType.RESET_COMMAND,
                    payload = gson.toJson(payload),
                    timestamp = System.currentTimeMillis(),
                    requiresAck = true
                )

                val success = p2pNetwork.sendToPeerWithRetry(peer, message)
                if (success) {
                    Log.i(TAG, "P2P command sent")
                } else {
                    Log.e(TAG, "P2P command send failed")
                }
            } catch (e: Exception) {
                Log.e(TAG, "P2P command send failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Execute local reset for this device (manual local action or paired P2P command).
     *
     * Blocking; UI callers must run it off the main thread (the P2P screen uses
     * `P2PLocalResetRunner` with lifecycle-aware main-thread delivery).
     */
    fun executeLocalReset(): P2PResetCommandHandler.ExecutionResult {
        Log.d(TAG, "Local action requested")
        val result = P2PResetCommandHandler.mapResult(ResetExecutor.create(context).execute())
        if (!result.success) Log.i(TAG, "Local reset did not complete: ${result.ackStatus}")
        return result
    }

    /**
     * Handle incoming reset command from a paired peer. Executes immediately; mandatory local
     * confirmation and the legacy confirmation preference are intentionally not consulted.
     */
    suspend fun handleResetCommandMessage(message: Message) {
        try {
            val payload = gson.fromJson(message.payload, Map::class.java)
            Log.d(TAG, "P2P command received")

            val peerName = payload["deviceName"] as? String
                ?: context.getString(R.string.device_name_remote_title_fallback)
            val handler = P2PResetCommandHandler(
                execute = { ResetExecutor.create(context).execute() },
                ack = { result ->
                    sendResetAckBestEffort(message.fromDeviceId, peerName, result)
                },
                onAckError = { exc ->
                    Log.e(TAG, "P2P acknowledgment failed: ${exc.javaClass.simpleName}")
                },
            )
            handler.handle()
        } catch (e: Exception) {
            Log.e(TAG, "P2P action failed: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Lock device locally.
     */
    fun lockDeviceLocally(): Boolean {
        Log.d(TAG, "lockNow() called")
        
        try {
            if (adminManager.isActive()) {
                Log.d(TAG, "DevicePolicyManager.lockNow() invoked")
                adminManager.lockNow()
                Log.i(TAG, "Device lock triggered")
                return true
            } else {
                Log.e(TAG, "Device Admin not active")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to lock device: ${e.javaClass.simpleName}")
        }
        return false
    }

    /**
     * Get device ID for identifying source.
     */
    private fun getDeviceId(): String {
        return android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID
        )
    }

    /**
     * Get device name.
     */
    private fun getDeviceName(): String {
        return android.os.Build.MODEL
            ?: context.getString(R.string.device_name_unknown)
    }

    private fun sendResetAckBestEffort(
        peerId: String,
        peerName: String,
        result: P2PResetCommandHandler.ExecutionResult,
    ) {
        scope.launch {
            try {
                sendResetAck(peerId, peerName, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "P2P acknowledgment failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private suspend fun sendResetAck(
        peerId: String,
        peerName: String,
        result: P2PResetCommandHandler.ExecutionResult,
    ) {
        val peer = peerDao.getPeerById(peerId) ?: return
        val payload = mapOf(
            "status" to result.ackStatus,
            "deviceName" to getDeviceName(),
            "deviceId" to getDeviceId(),
            "reason" to result.ackReason,
            "attempts" to result.attemptSummaries,
            "possiblyDestructiveAttempt" to result.possiblyDestructiveAttempt,
        )
        val message = Message(
            fromDeviceId = getDeviceId(),
            toDeviceId = peer.deviceId,
            type = MessageType.RESET_ACK,
            payload = gson.toJson(payload),
            timestamp = System.currentTimeMillis(),
            requiresAck = false,
        )
        val delivered = p2pNetwork.sendToPeerWithRetry(peer, message)
        if (delivered) {
            Log.i(TAG, "P2P acknowledgment sent")
        }
    }
}
