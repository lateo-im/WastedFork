package me.lucky.wasted.p2p

import android.app.Activity
import android.content.Intent
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.ApplicationOption
import me.lucky.wasted.MainActivity
import me.lucky.wasted.Preferences
import me.lucky.wasted.R
import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils
import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.admin.DeviceOwnerProvisioner
import me.lucky.wasted.admin.ProvisioningResult
import me.lucky.wasted.admin.environment.AndroidEnvironmentProbe
import me.lucky.wasted.admin.environment.EnvironmentEvaluator
import me.lucky.wasted.admin.environment.EnvironmentGuideAction
import me.lucky.wasted.admin.environment.EnvironmentGuideRefresh
import me.lucky.wasted.admin.environment.EnvironmentGuidancePresenter
import me.lucky.wasted.databinding.FragmentP2pNetworkBinding
import me.lucky.wasted.p2p.database.WastedP2PDatabase
import me.lucky.wasted.p2p.models.DeviceSettingsSnapshot
import me.lucky.wasted.p2p.models.PairingState
import me.lucky.wasted.p2p.models.Peer
import me.lucky.wasted.shizuku.ShizukuManager
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.regex.Pattern

class P2PNetworkFragment : Fragment() {

    companion object {
        private const val TAG = "P2PNetworkFragment"
        private const val MODIFIER_DAYS = 'd'
        private const val MODIFIER_HOURS = 'h'
        private const val MODIFIER_MINUTES = 'm'
    }

    private var _binding: FragmentP2pNetworkBinding? = null
    private val binding get() = _binding!!

    private lateinit var controller: P2PController
    private lateinit var adminManager: DeviceAdminManager
    private var p2pSetupRefreshJob: Job? = null
    private val environmentProbe by lazy {
        AndroidEnvironmentProbe(requireContext().applicationContext)
    }
    private val environmentRefresh by lazy {
        EnvironmentGuideRefresh {
            EnvironmentEvaluator.evaluate(environmentProbe.load())
        }
    }
    private var renderedPeers: List<Peer> = emptyList()
    private var peerSettingsSnapshots: Map<String, DeviceSettingsSnapshot> = emptyMap()
    private val lockCountPattern by lazy {
        Pattern.compile("^[1-9]\\d*[$MODIFIER_DAYS$MODIFIER_HOURS$MODIFIER_MINUTES]$")
    }

    private val deviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateLocalDeviceActionsState()
        controller.announceCurrentSettings()
        if (it.resultCode == Activity.RESULT_OK && adminManager.isActive()) {
            showMessage(getString(R.string.p2p_admin_enabled_message))
        } else if (!adminManager.isActive()) {
            showMessage(getString(R.string.p2p_admin_still_disabled_message))
        }
    }

    private val scanQrLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents ?: return@registerForActivityResult
        viewLifecycleOwner.lifecycleScope.launch {
            val actionResult = controller.pairFromQrPayload(contents)
            showMessage(actionResult.message)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentP2pNetworkBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val controllerResult = P2PController.tryGetInstance(requireContext())
        if (controllerResult.isFailure) {
            showP2PStorageUnavailableDialog()
            return
        }
        controller = controllerResult.getOrThrow()
        adminManager = DeviceAdminManager(requireContext())
        if (controller.isRevocationBlocked()) {
            showP2PStorageUnavailableDialog()
            return
        }
        // Only start P2P network if the user has explicitly enabled it
        if (Preferences.new(requireContext()).p2pEnabled) {
            controller.start()
        }
        setupUi()
        observeState()
        updateLocalDeviceActionsState()
    }

    private fun showP2PStorageUnavailableDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.p2p_storage_unavailable_title)
            .setMessage(R.string.p2p_storage_unavailable_message)
            .setCancelable(false)
            .setNegativeButton(R.string.ui_not_now, null)
            .setPositiveButton(R.string.p2p_reset_p2p_data) { _, _ ->
                val reset = WastedP2PDatabase.resetLocalState(requireContext())
                if (reset) {
                    P2PController.resetInstance()
                    showMessage(getString(R.string.p2p_data_reset_reopening))
                    requireActivity().recreate()
                } else {
                    showMessage(getString(R.string.p2p_data_reset_failed))
                }
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (this::adminManager.isInitialized) {
            updateLocalDeviceActionsState()
            refreshP2pSetupCard()
        }
    }

    override fun onDestroyView() {
        p2pSetupRefreshJob?.cancel()
        p2pSetupRefreshJob = null
        super.onDestroyView()
        _binding = null
    }

    private fun setupUi() = with(binding) {
        // ── P2P enabled toggle ──────────────────────────────────────────────────
        val prefs = Preferences.new(requireContext())
        p2pEnabledSwitch.isChecked = prefs.p2pEnabled
        setP2pContentEnabled(prefs.p2pEnabled)
        p2pEnabledSwitch.setOnCheckedChangeListener { _, isChecked ->
            // Update visual state immediately on main thread
            setP2pContentEnabled(isChecked)
            // Dispatch I/O work off main thread to avoid ANR
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                Preferences.new(requireContext()).p2pEnabled = isChecked
                Utils(requireContext()).updateForegroundRequiredEnabled()
                withContext(Dispatchers.Main) {
                    if (isChecked) controller.start() else controller.stop()
                }
            }
        }
        // ───────────────────────────────────────────────────────────────────────
        helpButton.setOnClickListener { showHelpDialog() }
        pairingHelpButton.setOnClickListener { showPairingHelpDialog() }
        settingsInfoButton.setOnClickListener { showSettingsHelpDialog() }
        localActionsInfoButton.setOnClickListener { showLocalActionsHelpDialog() }
        enableAdminButton.setOnClickListener { requestDeviceAdmin() }
        p2pSetupAction.setOnClickListener { jumpToMainTab() }

        localTimeoutEditText.doAfterTextChanged {
            validateLocalTimeoutInput()
        }

        localTileDelaySlider.addOnChangeListener { _, value, _ ->
            localTileDelayValue.text = formatTileDelayLabel((value * 1000).toLong())
        }

        localWipeDataSwitch.setOnCheckedChangeListener { _, isChecked ->
            localWipeEmbeddedSimSwitch.isEnabled = isChecked
            if (!isChecked) {
                localWipeEmbeddedSimSwitch.isChecked = false
            }
        }

        localApplicationSwitch.setOnCheckedChangeListener { _, isChecked ->
            updateLocalApplicationOptionsState(isChecked)
        }

        localRecastSwitch.setOnCheckedChangeListener { _, isChecked ->
            updateLocalRecastInputsState(isChecked)
        }

        generatePinButton.setOnClickListener {
            val pin = controller.generatePairingPin()
            pairingPinValue.text = pin.chunked(3).joinToString(" ")
            pairingStatusText.text = getString(R.string.p2p_pin_share_status)
            val currentView = view ?: return@setOnClickListener
            Snackbar.make(
                currentView,
                getString(R.string.p2p_pairing_pin_ready),
                Snackbar.LENGTH_LONG,
            )
                .setAction(R.string.cancel) { controller.cancelPairing() }
                .show()
        }

        showQrButton.setOnClickListener {
            val pin = controller.getOrCreatePairingPin()
            pairingPinValue.text = pin.chunked(3).joinToString(" ")
            showQrDialog(controller.buildPairingQrPayload(pin))
        }

        scanQrButton.setOnClickListener {
            val options = ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt(getString(R.string.p2p_scan_prompt))
                .setBeepEnabled(true)
                .setOrientationLocked(true)
                .setCaptureActivity(PortraitCaptureActivity::class.java)
            scanQrLauncher.launch(options)
        }

        applySettingsButton.setOnClickListener {
            val currentSnapshot = controller.localSettings.value
            val updatedSettings = buildSettingsSnapshot(
                baseSnapshot = currentSnapshot,
                appEnabled = localAppEnabledSwitch.isChecked,
                wipeDataEnabled = localWipeDataSwitch.isChecked,
                wipeEmbeddedSimEnabled = localWipeEmbeddedSimSwitch.isChecked,
                remoteResetConfirmationEnabled = currentSnapshot.remoteResetConfirmationEnabled,
                timeoutInput = localTimeoutEditText.text?.toString()?.trim().orEmpty(),
                panicKitEnabled = localPanicKitSwitch.isChecked,
                tileEnabled = localTileSwitch.isChecked,
                tileDelayMs = (localTileDelaySlider.value * 1000).toLong(),
                shortcutEnabled = localShortcutSwitch.isChecked,
                broadcastEnabled = localBroadcastSwitch.isChecked,
                notificationEnabled = localNotificationSwitch.isChecked,
                usbEnabled = localUsbSwitch.isChecked,
                inactivityEnabled = localLockSwitch.isChecked,
                applicationEnabled = localApplicationSwitch.isChecked,
                signalEnabled = localSignalSwitch.isChecked,
                telegramEnabled = localTelegramSwitch.isChecked,
                threemaEnabled = localThreemaSwitch.isChecked,
                sessionEnabled = localSessionSwitch.isChecked,
                recastEnabled = localRecastSwitch.isChecked,
                recastAction = localRecastActionEditText.text?.toString()?.trim().orEmpty(),
                recastReceiver = localRecastReceiverEditText.text?.toString()?.trim().orEmpty(),
                recastExtraKey = localRecastExtraKeyEditText.text?.toString()?.trim().orEmpty(),
                recastExtraValue = localRecastExtraValueEditText.text?.toString()?.trim().orEmpty(),
            )
            if (updatedSettings == null) {
                localTimeoutInputLayout.error = getString(R.string.trigger_lock_time_error)
                showMessage(getString(R.string.trigger_lock_time_error))
                return@setOnClickListener
            }

            controller.saveLocalSettings(updatedSettings)
            showMessage(getString(R.string.p2p_settings_saved_shared))
        }

        lockDeviceButton.setOnClickListener {
            if (!adminManager.isActive()) {
                showAdminRequiredDialog(getString(R.string.p2p_lock_this_device))
                return@setOnClickListener
            }
            val locked = controller.remoteControlManager.lockDeviceLocally()
            showMessage(
                getString(
                    if (locked) R.string.p2p_lock_requested else R.string.p2p_admin_not_active,
                ),
            )
        }

        localResetButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val resetSupport = withContext(Dispatchers.IO) {
                    adminManager.getResetSupport()
                }
                if (!resetSupport.isSupported) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.p2p_reset_unavailable)
                        .setMessage(resetSupport.userMessage)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    return@launch
                }

                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.p2p_reset_this_device_title)
                    .setMessage(R.string.p2p_reset_this_device_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.ui_action_reset) { _, _ ->
                        runLocalReset()
                    }
                    .show()
            }
        }
    }

    /**
     * Explicit local reset runs off the main thread (multi-minute backend budget) and only updates
     * the UI on the main thread while this fragment is still added.
     */
    private fun runLocalReset() {
        val resetController = controller
        viewLifecycleOwner.lifecycleScope.launch {
            P2PLocalResetRunner.runOffMain(
                isActive = { isAdded && view != null },
                execute = { resetController.remoteControlManager.executeLocalReset() },
                deliver = { result ->
                    showMessage(result.userMessage)
                },
            )
        }
    }

    /**
     * Enables or disables all P2P content cards (everything below the header toggle card).
     * Uses recursive alpha + isEnabled so every leaf view responds correctly.
     */
    private fun setP2pContentEnabled(enabled: Boolean) {
        val cards = binding.p2pContentCards
        for (i in 1 until cards.childCount) { // index 0 = header card (always active)
            setViewTreeEnabled(cards.getChildAt(i), enabled)
        }
    }

    private fun setViewTreeEnabled(view: View, enabled: Boolean) {
        view.alpha = if (enabled) 1.0f else 0.38f
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                setViewTreeEnabled(view.getChildAt(i), enabled)
            }
        }
    }

    private fun observeState() {
        // repeatOnLifecycle(STARTED): all collectors pause when the fragment is not visible
        // (app backgrounded / screen off). This stops the 5-second heartbeat DB updates
        // from triggering renderPeers() on the main thread in the background, which was
        // a primary cause of the ANR.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    controller.connectedPeers.collectLatest { peers ->
                        val approvedPeers = peers.filter { it.pairedAt > 0L }
                        binding.statusHeadline.text = when (approvedPeers.size) {
                            0 -> getString(R.string.p2p_no_approved_connected)
                            1 -> getString(R.string.p2p_one_approved_connected)
                            else -> getString(
                                R.string.p2p_n_approved_connected,
                                approvedPeers.size,
                            )
                        }
                        binding.statusDetail.text = when (approvedPeers.size) {
                            0 -> getString(R.string.p2p_status_detail_empty)
                            else -> getString(R.string.p2p_status_detail_peers)
                        }
                    }
                }
                launch {
                    controller.allPeers.collectLatest { peers ->
                        renderedPeers = peers
                        renderPeers(peers)
                    }
                }
                launch {
                    controller.peerSettings.collectLatest { snapshots ->
                        peerSettingsSnapshots = snapshots
                        renderPeers(renderedPeers)
                    }
                }
                launch {
                    controller.currentPin.collectLatest { pin ->
                        binding.pairingPinValue.text = pin?.chunked(3)?.joinToString(" ")
                            ?: getString(R.string.p2p_pin_not_generated)
                    }
                }
                launch {
                    controller.pairingState.collectLatest { state ->
                        binding.pairingStatusText.text = getString(
                            when (state) {
                                PairingState.UNPAIRED -> R.string.p2p_state_unpaired
                                PairingState.PAIRING -> R.string.p2p_state_pairing
                                PairingState.PAIRED -> R.string.p2p_state_paired
                                PairingState.PAIRING_FAILED -> R.string.p2p_state_pairing_failed
                            },
                        )
                    }
                }
                launch {
                    controller.pairingError.collectLatest { error ->
                        if (!error.isNullOrBlank()) {
                            showMessage(error)
                        }
                    }
                }
                launch {
                    controller.uiMessages.collectLatest { message ->
                        showMessage(message)
                    }
                }
                launch {
                    controller.localSettings.collectLatest { snapshot ->
                        renderLocalSettings(snapshot)
                    }
                }
                launch {
                    controller.settingsSyncManager.lastSyncTime.collectLatest { timestamp ->
                        binding.lastSyncText.text = if (timestamp == 0L) {
                            getString(R.string.p2p_no_device_status_shared)
                        } else {
                            getString(
                                R.string.p2p_last_sync_shared_at,
                                DateFormat.getTimeInstance(DateFormat.SHORT)
                                    .format(Date(timestamp)),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun renderPeers(peers: List<Peer>) {
        binding.peerContainer.removeAllViews()
        binding.peerEmptyState.isVisible = peers.isEmpty()

        peers.forEach { peer ->
            val card = com.google.android.material.card.MaterialCardView(requireContext()).apply {
                radius = 20f
                cardElevation = 1f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = 12.dp
                }
            }

            val content = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18.dp, 18.dp, 18.dp, 18.dp)
            }

            val title = TextView(requireContext()).apply {
                text = peer.deviceName
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
            }
            content.addView(title)

            val subtitle = TextView(requireContext()).apply {
                val approved = getString(
                    if (peer.pairedAt > 0L) {
                        R.string.p2p_peer_approved
                    } else {
                        R.string.p2p_peer_not_paired
                    },
                )
                val status = getString(
                    if (peer.isConnected) {
                        R.string.p2p_peer_reachable
                    } else {
                        R.string.ui_offline
                    },
                )
                text = getString(
                    R.string.p2p_peer_subtitle_format,
                    approved,
                    status,
                    peer.ipAddress,
                    peer.port,
                )
                textSize = 13f
            }
            content.addView(subtitle)

            val detail = TextView(requireContext()).apply {
                if (peer.pairedAt > 0L && peer.isConnected && peerSettingsSnapshots[peer.deviceId] == null) {
                    controller.requestPeerSettings(peer)
                }

                text = if (peer.pairedAt > 0L) {
                    buildPeerSettingsText(peer)
                } else {
                    getString(R.string.p2p_pair_first_message)
                }
                textSize = 13f
                setPadding(0, 10.dp, 0, 0)
            }
            content.addView(detail)

            val buttonRow = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 14.dp, 0, 0)
                weightSum = 3f
            }

            if (peer.pairedAt <= 0L) {
                val pairButton = createPeerActionButton(
                    getString(R.string.p2p_enter_code),
                ).apply {
                    text = getString(R.string.p2p_enter_code)
                    setOnClickListener { showManualPairDialog(peer) }
                }
                buttonRow.addView(pairButton)

                val scanButton = createPeerActionButton(
                    getString(R.string.p2p_scan_qr),
                ).apply {
                    text = getString(R.string.p2p_scan_qr)
                    setOnClickListener { launchQrScanner() }
                }
                buttonRow.addView(scanButton)
            } else {
                val editSettingsButton = createPeerActionButton(
                    getString(R.string.p2p_edit_settings),
                ).apply {
                    setOnClickListener {
                        val snapshot = peerSettingsSnapshots[peer.deviceId]
                        if (snapshot == null) {
                            controller.requestPeerSettings(peer, force = true)
                            showMessage(
                                getString(
                                    R.string.p2p_requesting_settings,
                                    peer.deviceName,
                                ),
                            )
                        } else {
                            showPeerSettingsDialog(peer, snapshot)
                        }
                    }
                }
                buttonRow.addView(editSettingsButton)

                val refreshButton = createPeerActionButton(
                    getString(R.string.p2p_refresh),
                ).apply {
                    setOnClickListener {
                        controller.requestPeerSettings(peer, force = true)
                        showMessage(
                            getString(
                                R.string.p2p_refreshing_settings,
                                peer.deviceName,
                            ),
                        )
                    }
                }
                buttonRow.addView(refreshButton)
            }

            val peerSnapshot = peerSettingsSnapshots[peer.deviceId]
            val resetButton = createPeerActionButton(
                getString(R.string.ui_remote_reset),
            ).apply {
                text = getString(R.string.ui_remote_reset)
                isEnabled = peer.pairedAt > 0L
                setOnClickListener {
                    val resetMessage = getString(
                        R.string.p2p_remote_reset_message,
                        peer.deviceName,
                    )
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(
                            getString(R.string.p2p_remote_reset_title, peer.deviceName),
                        )
                        .setMessage(resetMessage)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.ui_send) { _, _ ->
                            controller.remoteControlManager.sendRemoteReset(peer)
                            showMessage(
                                getString(
                                    R.string.p2p_reset_request_queued,
                                    peer.deviceName,
                                ),
                            )
                        }
                        .show()
                }
            }
            buttonRow.addView(resetButton)
            normalizeButtonRow(buttonRow)

            content.addView(buttonRow)

            if (peer.pairedAt > 0L) {
                val secondaryRow = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 10.dp, 0, 0)
                }
                val unpairButton = createWideActionButton(
                    getString(R.string.p2p_unpair_named, peer.deviceName),
                ).apply {
                    setOnClickListener {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(
                                getString(R.string.p2p_unpair_title, peer.deviceName),
                            )
                            .setMessage(
                                getString(R.string.p2p_unpair_message, peer.deviceName),
                            )
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.p2p_unpair) { _, _ ->
                                controller.unpairPeer(peer)
                            }
                            .show()
                    }
                }
                secondaryRow.addView(unpairButton)
                content.addView(secondaryRow)
            }

            card.addView(content)
            binding.peerContainer.addView(card)
        }
    }

    private fun showPeerSettingsDialog(peer: Peer, snapshot: DeviceSettingsSnapshot) {
        val header = TextView(requireContext()).apply {
            text = getString(R.string.p2p_peer_edit_header, peer.deviceName)
            textSize = 14f
        }

        val appEnabledSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_wasted)
            isChecked = snapshot.appEnabled
        }

        val wipeDataSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_wipe_data_on_trigger)
            isChecked = snapshot.wipeDataEnabled
        }

        val wipeEmbeddedSimSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_wipe_esim)
            isChecked = snapshot.wipeEmbeddedSimEnabled
            isEnabled = snapshot.wipeDataEnabled
        }
        wipeDataSwitch.setOnCheckedChangeListener { _, isChecked ->
            wipeEmbeddedSimSwitch.isEnabled = isChecked
            if (!isChecked) {
                wipeEmbeddedSimSwitch.isChecked = false
            }
        }

        val timeoutInputLayout = TextInputLayout(requireContext()).apply {
            helperText = getString(R.string.trigger_lock_time_helper_text)
            isHelperTextEnabled = true
            isErrorEnabled = true
            setPadding(0, 8.dp, 0, 0)
        }

        val timeoutInput = TextInputEditText(timeoutInputLayout.context).apply {
            hint = getString(R.string.trigger_lock_time_hint)
            setText(formatTimeoutInput((snapshot.inactivityTimeout / 60_000L).toInt().coerceAtLeast(1)))
        }
        timeoutInputLayout.addView(timeoutInput)
        timeoutInput.doAfterTextChanged {
            timeoutInputLayout.error = if (isValidTimeoutInput(it?.toString().orEmpty())) null else getString(R.string.trigger_lock_time_error)
        }

        val usbSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_usb)
            isChecked = snapshot.usbDetectionEnabled
        }

        val lockSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_inactivity)
            isChecked = snapshot.autoLockEnabled
        }

        val panicKitSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_panickit)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.PANIC_KIT.value)
        }

        val tileSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_tile)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.TILE.value)
        }

        val tileDelayLabel = TextView(requireContext()).apply {
            text = formatTileDelayLabel(snapshot.tileDelayMs)
            setPadding(0, 8.dp, 0, 0)
        }

        val tileDelaySlider = Slider(requireContext()).apply {
            valueFrom = 0f
            valueTo = 3f
            stepSize = 0.5f
            value = (snapshot.tileDelayMs / 1000f).coerceIn(0f, 3f)
            addOnChangeListener { _, value, _ ->
                tileDelayLabel.text = formatTileDelayLabel((value * 1000).toLong())
            }
        }

        val shortcutSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_shortcut)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.SHORTCUT.value)
        }

        val broadcastSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_broadcast)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.BROADCAST.value)
        }

        val notificationSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_notification)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.NOTIFICATION.value)
        }

        val applicationSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_fake_application)
            isChecked = hasFlag(snapshot.triggerMask, Trigger.APPLICATION.value)
        }

        val signalSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.signal)
            isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.SIGNAL.value)
        }

        val telegramSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.telegram)
            isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.TELEGRAM.value)
        }

        val threemaSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.threema)
            isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.THREEMA.value)
        }

        val sessionSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.session)
            isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.SESSION.value)
        }

        val appOptionSwitches = listOf(signalSwitch, telegramSwitch, threemaSwitch, sessionSwitch)
        appOptionSwitches.forEach { it.isEnabled = applicationSwitch.isChecked }
        applicationSwitch.setOnCheckedChangeListener { _, isChecked ->
            appOptionSwitches.forEach { option -> option.isEnabled = isChecked }
        }

        val recastSwitch = SwitchMaterial(requireContext()).apply {
            text = getString(R.string.p2p_enable_recast)
            isChecked = snapshot.recastEnabled
        }

        val recastActionInput = EditText(requireContext()).apply {
            hint = getString(R.string.p2p_hint_action)
            setText(snapshot.recastAction)
        }

        val recastReceiverInput = EditText(requireContext()).apply {
            hint = getString(R.string.p2p_hint_receiver)
            setText(snapshot.recastReceiver)
        }

        val recastExtraKeyInput = EditText(requireContext()).apply {
            hint = getString(R.string.p2p_hint_extra_key)
            setText(snapshot.recastExtraKey)
        }

        val recastExtraValueInput = EditText(requireContext()).apply {
            hint = getString(R.string.p2p_hint_extra_value)
            setText(snapshot.recastExtraValue)
        }

        val recastInputs = listOf(recastActionInput, recastReceiverInput, recastExtraKeyInput, recastExtraValueInput)
        recastInputs.forEach { it.isEnabled = recastSwitch.isChecked }
        recastSwitch.setOnCheckedChangeListener { _, isChecked ->
            recastInputs.forEach { input -> input.isEnabled = isChecked }
        }

        val adminState = TextView(requireContext()).apply {
            text = if (snapshot.deviceAdminActive) {
                getString(R.string.p2p_peer_admin_active, peer.deviceName)
            } else {
                getString(R.string.p2p_peer_admin_inactive, peer.deviceName)
            }
            setPadding(0, 12.dp, 0, 0)
        }

        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp, 8.dp, 20.dp, 0)
            addView(header)
            addView(appEnabledSwitch)
            addView(wipeDataSwitch)
            addView(wipeEmbeddedSimSwitch)
            addView(createSectionLabel(getString(R.string.p2p_trigger_settings_heading)))
            addView(timeoutInputLayout)
            addView(panicKitSwitch)
            addView(tileSwitch)
            addView(tileDelayLabel)
            addView(tileDelaySlider)
            addView(shortcutSwitch)
            addView(broadcastSwitch)
            addView(notificationSwitch)
            addView(usbSwitch)
            addView(lockSwitch)
            addView(applicationSwitch)
            addView(signalSwitch)
            addView(telegramSwitch)
            addView(threemaSwitch)
            addView(sessionSwitch)
            addView(createSectionLabel(getString(R.string.recast)))
            addView(recastSwitch)
            addView(recastActionInput)
            addView(recastReceiverInput)
            addView(recastExtraKeyInput)
            addView(recastExtraValueInput)
            addView(adminState)
        }

        val scrollView = ScrollView(requireContext()).apply {
            addView(content)
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.p2p_edit_peer_settings_title, peer.deviceName))
            .setView(scrollView)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ui_action_save, null)
            .show()

        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val updatedSettings = buildSettingsSnapshot(
                baseSnapshot = snapshot,
                appEnabled = appEnabledSwitch.isChecked,
                wipeDataEnabled = wipeDataSwitch.isChecked,
                wipeEmbeddedSimEnabled = wipeEmbeddedSimSwitch.isChecked,
                remoteResetConfirmationEnabled = snapshot.remoteResetConfirmationEnabled,
                timeoutInput = timeoutInput.text?.toString()?.trim().orEmpty(),
                panicKitEnabled = panicKitSwitch.isChecked,
                tileEnabled = tileSwitch.isChecked,
                tileDelayMs = (tileDelaySlider.value * 1000).toLong(),
                shortcutEnabled = shortcutSwitch.isChecked,
                broadcastEnabled = broadcastSwitch.isChecked,
                notificationEnabled = notificationSwitch.isChecked,
                usbEnabled = usbSwitch.isChecked,
                inactivityEnabled = lockSwitch.isChecked,
                applicationEnabled = applicationSwitch.isChecked,
                signalEnabled = signalSwitch.isChecked,
                telegramEnabled = telegramSwitch.isChecked,
                threemaEnabled = threemaSwitch.isChecked,
                sessionEnabled = sessionSwitch.isChecked,
                recastEnabled = recastSwitch.isChecked,
                recastAction = recastActionInput.text?.toString()?.trim().orEmpty(),
                recastReceiver = recastReceiverInput.text?.toString()?.trim().orEmpty(),
                recastExtraKey = recastExtraKeyInput.text?.toString()?.trim().orEmpty(),
                recastExtraValue = recastExtraValueInput.text?.toString()?.trim().orEmpty(),
            )
            if (updatedSettings == null) {
                timeoutInputLayout.error = getString(R.string.trigger_lock_time_error)
                return@setOnClickListener
            }

            controller.updatePeerSettings(peer = peer, settings = updatedSettings)
            dialog.dismiss()
        }
    }

    private fun showManualPairDialog(peer: Peer) {
        val copy = TextView(requireContext()).apply {
            text = getString(R.string.p2p_manual_pair_copy, peer.deviceName)
            textSize = 14f
        }

        val input = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.p2p_enter_pin_hint)
        }

        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp, 8.dp, 20.dp, 0)
            addView(copy)
            addView(input)
        }

        val scrollView = ScrollView(requireContext()).apply {
            addView(content)
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.p2p_pair_with_title, peer.deviceName))
            .setView(scrollView)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.p2p_scan_qr) { _, _ ->
                launchQrScanner()
            }
            .setPositiveButton(R.string.p2p_send_request, null)
            .show()

        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pin = input.text?.toString()?.trim().orEmpty()
            if (pin.length != 6) {
                showMessage(getString(R.string.p2p_pin_must_be_6))
            } else {
                val result = controller.sendPairingRequest(peer, pin)
                showMessage(result.message)
                if (result.ok) {
                    dialog.dismiss()
                }
            }
        }
    }

    private fun showQrDialog(payload: String) {
        val size = (resources.displayMetrics.widthPixels * 0.72f).toInt().coerceAtLeast(260.dp)
        val imageView = ImageView(requireContext()).apply {
            layoutParams = FrameLayout.LayoutParams(size, size)
            setImageBitmap(renderQrCode(payload, size))
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        val pinText = TextView(requireContext()).apply {
            text = getString(
                R.string.p2p_qr_code_label,
                controller.getOrCreatePairingPin().chunked(3).joinToString(" "),
            )
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 12.dp, 0, 0)
        }

        val bodyText = TextView(requireContext()).apply {
            text = getString(R.string.p2p_qr_instructions)
            textSize = 14f
            setPadding(0, 12.dp, 0, 0)
        }

        val dialog = BottomSheetDialog(requireContext())
        val cancelButton = MaterialButton(requireContext()).apply {
            text = getString(R.string.p2p_cancel_pairing)
            setOnClickListener {
                controller.cancelPairing()
                dialog.dismiss()
            }
        }

        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp, 20.dp, 20.dp, 28.dp)
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            addView(imageView)
            addView(pinText)
            addView(bodyText)
            addView(cancelButton)
        }

        dialog.setContentView(content)
        dialog.show()
    }

    private fun renderQrCode(content: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    private fun showHelpDialog() {
        showScrollableInfoDialog(
            title = getString(R.string.p2p_help_title),
            body = getString(R.string.p2p_help_body),
        )
    }

    private fun showPairingHelpDialog() {
        showScrollableInfoDialog(
            title = getString(R.string.p2p_pairing_help_title),
            body = getString(R.string.p2p_pairing_help_body),
        )
    }

    private fun showSettingsHelpDialog() {
        showScrollableInfoDialog(
            title = getString(R.string.p2p_device_settings_title),
            body = getString(R.string.p2p_settings_help_body),
        )
    }

    private fun showLocalActionsHelpDialog() {
        showScrollableInfoDialog(
            title = getString(R.string.p2p_local_actions_help_title),
            body = getString(R.string.p2p_local_actions_help_body),
        )
    }

    private fun requestDeviceAdmin() {
        deviceAdminLauncher.launch(adminManager.makeRequestIntent())
    }

    private fun showAdminRequiredDialog(actionLabel: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.p2p_enable_device_admin)
            .setMessage(getString(R.string.p2p_enable_admin_message, actionLabel))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.enable) { _, _ -> requestDeviceAdmin() }
            .show()
    }

    private fun updateLocalDeviceActionsState() {
        // isActive/getResetSupport/getManagementSummary all do DPM + PackageManager IPC;
        // each call can take 100-500ms on slow devices — MUST NOT run on Main thread.
        viewLifecycleOwner.lifecycleScope.launch {
            val (active, resetSupport, summary) = withContext(Dispatchers.IO) {
                Log.d(TAG, "updateLocalDeviceActionsState: querying DPM/PM on IO")
                Triple(
                    adminManager.isActive(),
                    adminManager.getResetSupport(),
                    adminManager.getManagementSummary(),
                )
            }
            binding.localAdminStatusText.text = summary
            binding.enableAdminButton.isVisible = !active
            binding.localActionsDescription.text = when {
                active && resetSupport.isSupported ->
                    getString(R.string.p2p_local_actions_description_default)
                active ->
                    getString(
                        R.string.p2p_local_actions_active_no_reset,
                        resetSupport.userMessage,
                    )
                resetSupport.isSupported ->
                    getString(
                        R.string.p2p_local_actions_no_admin_reset_available,
                        resetSupport.userMessage,
                    )
                else ->
                    getString(
                        R.string.p2p_local_actions_no_admin_no_reset,
                        resetSupport.userMessage,
                    )
            }
        }
    }

    private fun renderLocalSettings(snapshot: DeviceSettingsSnapshot) = with(binding) {
        localAppEnabledSwitch.isChecked = snapshot.appEnabled
        localWipeDataSwitch.isChecked = snapshot.wipeDataEnabled
        localWipeEmbeddedSimSwitch.isChecked = snapshot.wipeEmbeddedSimEnabled
        localWipeEmbeddedSimSwitch.isEnabled = snapshot.wipeDataEnabled
        localTimeoutEditText.setTextIfChanged(formatTimeoutInput((snapshot.inactivityTimeout / 60_000L).toInt().coerceAtLeast(1)))
        localTimeoutInputLayout.error = null
        localPanicKitSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.PANIC_KIT.value)
        localTileSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.TILE.value)
        localTileDelayValue.text = formatTileDelayLabel(snapshot.tileDelayMs)
        val tileDelaySeconds = (snapshot.tileDelayMs / 1000f).coerceIn(0f, 3f)
        if (localTileDelaySlider.value != tileDelaySeconds) {
            localTileDelaySlider.value = tileDelaySeconds
        }
        localShortcutSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.SHORTCUT.value)
        localBroadcastSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.BROADCAST.value)
        localNotificationSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.NOTIFICATION.value)
        localUsbSwitch.isChecked = snapshot.usbDetectionEnabled
        localLockSwitch.isChecked = snapshot.autoLockEnabled
        localApplicationSwitch.isChecked = hasFlag(snapshot.triggerMask, Trigger.APPLICATION.value)
        localSignalSwitch.isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.SIGNAL.value)
        localTelegramSwitch.isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.TELEGRAM.value)
        localThreemaSwitch.isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.THREEMA.value)
        localSessionSwitch.isChecked = hasFlag(snapshot.applicationOptionsMask, ApplicationOption.SESSION.value)
        updateLocalApplicationOptionsState(localApplicationSwitch.isChecked)
        localRecastSwitch.isChecked = snapshot.recastEnabled
        updateLocalRecastInputsState(snapshot.recastEnabled)
        localRecastActionEditText.setTextIfChanged(snapshot.recastAction)
        localRecastReceiverEditText.setTextIfChanged(snapshot.recastReceiver)
        localRecastExtraKeyEditText.setTextIfChanged(snapshot.recastExtraKey)
        localRecastExtraValueEditText.setTextIfChanged(snapshot.recastExtraValue)
    }

    private fun updateLocalApplicationOptionsState(enabled: Boolean) = with(binding) {
        localSignalSwitch.isEnabled = enabled
        localTelegramSwitch.isEnabled = enabled
        localThreemaSwitch.isEnabled = enabled
        localSessionSwitch.isEnabled = enabled
    }

    private fun updateLocalRecastInputsState(enabled: Boolean) = with(binding) {
        localRecastActionEditText.isEnabled = enabled
        localRecastReceiverEditText.isEnabled = enabled
        localRecastExtraKeyEditText.isEnabled = enabled
        localRecastExtraValueEditText.isEnabled = enabled
    }

    private fun validateLocalTimeoutInput(): Boolean {
        val input = binding.localTimeoutEditText.text?.toString().orEmpty()
        val isValid = isValidTimeoutInput(input)
        binding.localTimeoutInputLayout.error = if (isValid || input.isBlank()) null else getString(R.string.trigger_lock_time_error)
        return isValid
    }

    // ─── P2P Setup Card ──────────────────────────────────────────────────────

    /**
     * Show setup card only on Android 14+; on older versions Device Admin is sufficient.
     * Uses the same read-only environment assessment and presenter as the Home setup guide so
     * both screens stay consistent (Device Owner first, no impossible provisioning action).
     */
    fun refreshP2pSetupCard() {
        // Device Owner is only required on Android 14+ for factory reset capability
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            binding.p2pSetupCard.visibility = View.GONE
            return
        }
        if (!isAdded || view == null) return
        p2pSetupRefreshJob?.cancel()
        p2pSetupRefreshJob = environmentRefresh.launchInto(viewLifecycleOwner.lifecycleScope) { result ->
            if (!isAdded || view == null || _binding == null) return@launchInto
            val assessment = result.getOrNull()
            val guidance = try {
                assessment?.let { EnvironmentGuidancePresenter.present(it) }
            } catch (_: Throwable) {
                null
            }
            val deviceOwner = guidance?.deviceOwner
            if (guidance == null || deviceOwner == null) {
                binding.p2pSetupCard.visibility = View.VISIBLE
                binding.p2pSetupTitle.text = getString(R.string.p2p_setup_title)
                binding.p2pSetupBody.text = getString(R.string.p2p_setup_check_unreadable)
                binding.p2pSetupAction.apply {
                    visibility = View.VISIBLE
                    isEnabled = true
                    text = getString(R.string.p2p_open_home_setup_guide)
                    setOnClickListener { (activity as? MainActivity)?.openHomeScreen() }
                }
                return@launchInto
            }
            binding.p2pSetupCard.visibility = View.VISIBLE
            val finalityWarning = deviceOwner.warnings.firstOrNull().orEmpty()
            binding.p2pSetupBody.text = buildString {
                append(guidance.deviceOwnerCallout)
                append("\n\n")
                append(deviceOwner.summary)
                if (finalityWarning.isNotBlank()) {
                    append("\n\n")
                    append(finalityWarning)
                }
            }
            val ready = deviceOwner.state ==
                me.lucky.wasted.admin.environment.EnvironmentCapabilityState.READY
            binding.p2pSetupTitle.text = getString(
                when {
                    ready -> R.string.p2p_do_active
                    deviceOwner.action == EnvironmentGuideAction.NONE ->
                        R.string.p2p_do_unavailable
                    else -> R.string.p2p_setup_recommended_title
                },
            )
            binding.p2pSetupAction.apply {
                visibility = View.VISIBLE
                when {
                    ready -> {
                        isEnabled = false
                        text = getString(R.string.p2p_do_active)
                        setOnClickListener(null)
                    }
                    deviceOwner.action == EnvironmentGuideAction.NONE -> {
                        isEnabled = true
                        text = getString(R.string.p2p_open_home_setup_guide)
                        setOnClickListener { (activity as? MainActivity)?.openHomeScreen() }
                    }
                    else -> {
                        isEnabled = true
                        text = getString(R.string.p2p_setup_action)
                        setOnClickListener { jumpToMainTab() }
                    }
                }
            }
        }
    }

    /** Show Device Owner setup in a bottom sheet dialog. */
    private fun jumpToMainTab() {
        val ctx = requireContext()
        val admin = DeviceAdminManager(ctx)
        val shizuku = try { WastedApp.shizuku } catch (_: Exception) { null }

        // Create bottom sheet
        val bottomSheet = BottomSheetDialog(ctx)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(24.dp, 24.dp, 24.dp, 12.dp)
        }

        val title = TextView(ctx).apply {
            text = ctx.getString(R.string.p2p_bottom_sheet_title)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16.dp }
        }
        container.addView(title)

        val body = TextView(ctx).apply {
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16.dp }
        }
        container.addView(body)

        val button = MaterialButton(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(button)

        // State machine
        when {
            admin.isDeviceOwner() || admin.isOrgOwnedProfileOwner() -> {
                title.text = ctx.getString(R.string.p2p_do_active_title)
                body.text = EnvironmentGuidancePresenter.DEVICE_OWNER_READY_NOTE +
                    "\n\n" +
                    ctx.getString(R.string.p2p_do_active_body_extra)
                button.visibility = View.GONE
                bottomSheet.setOnDismissListener { 
                    refreshP2pSetupCard()
                    bottomSheet.dismiss()
                }
            }

            shizuku == null || !shizuku.isInstalled() -> {
                title.text = ctx.getString(R.string.p2p_step1_title)
                body.text = ctx.getString(R.string.p2p_step1_body)
                button.apply {
                    text = ctx.getString(R.string.p2p_download_shizuku)
                    setOnClickListener { 
                        openShizukuGitHub()
                        bottomSheet.dismiss()
                    }
                }
            }

            !shizuku.isRunning() -> {
                title.text = ctx.getString(R.string.p2p_step2_title)
                body.text = ctx.getString(R.string.p2p_step2_body)
                button.apply {
                    text = ctx.getString(R.string.p2p_open_shizuku)
                    setOnClickListener { 
                        val intent = ctx.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                        if (intent != null) startActivity(intent) else openShizukuGitHub()
                        bottomSheet.dismiss()
                    }
                }
            }

            !shizuku.hasPermission() -> {
                title.text = ctx.getString(R.string.p2p_step3_title)
                body.text = ctx.getString(R.string.p2p_step3_body)
                button.apply {
                    text = ctx.getString(R.string.p2p_grant_permission)
                    setOnClickListener { 
                        shizuku.requestPermission()
                        bottomSheet.dismiss()
                    }
                }
            }

            !shizuku.isConnected() -> {
                title.text = ctx.getString(R.string.p2p_connecting_shell_title)
                body.text = ctx.getString(R.string.p2p_connecting_shell_body)
                button.visibility = View.GONE
                
                // Live update: poll until shell connects, then auto-refresh the dialog
                Thread {
                    var elapsed = 0
                    while (elapsed < 15000 && !shizuku.isConnected()) { // max 15 sec
                        Thread.sleep(500)
                        elapsed += 500
                        
                        val act = activity ?: return@Thread
                        act.runOnUiThread {
                            if (!isAdded) return@runOnUiThread
                            body.text = getString(
                                R.string.p2p_connecting_shell_elapsed,
                                elapsed / 1000,
                            )
                        }
                    }
                    
                    // If connected, auto-proceed to next step
                    if (shizuku.isConnected()) {
                        val act = activity ?: return@Thread
                        act.runOnUiThread {
                            if (!isAdded) return@runOnUiThread
                            bottomSheet.dismiss()
                            jumpToMainTab() // Re-show with next step
                        }
                    } else {
                        // Still not connected, show error
                        val act = activity ?: return@Thread
                        act.runOnUiThread {
                            if (!isAdded) return@runOnUiThread
                            title.text = getString(R.string.p2p_connection_timeout_title)
                            body.text = getString(R.string.p2p_connection_timeout_body)
                            button.apply {
                                visibility = View.VISIBLE
                                text = getString(R.string.p2p_retry)
                                setOnClickListener { 
                                    bottomSheet.dismiss()
                                    jumpToMainTab()
                                }
                            }
                        }
                    }
                }.start()
            }

            else -> {
                title.text = getString(R.string.p2p_setup_action)
                body.text = EnvironmentGuidancePresenter.DEVICE_OWNER_SETUP_BRIDGE_NOTE +
                    "\n\n" +
                    getString(R.string.p2p_setup_do_body)
                button.apply {
                    text = getString(R.string.p2p_check_accounts_first)
                    setOnClickListener { 
                        showCheckAccountsDialog(shizuku)
                        bottomSheet.dismiss()
                    }
                }

                val setDeviceOwnerBtn = MaterialButton(ctx).apply {
                    text = getString(R.string.p2p_setup_action)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 8.dp }
                    setOnClickListener { 
                        showDeviceOwnerConfirmDialog(shizuku)
                        bottomSheet.dismiss()
                    }
                }
                container.addView(setDeviceOwnerBtn)
            }
        }

        bottomSheet.setContentView(container)
        bottomSheet.show()
    }

    private fun openShizukuGitHub() {
        val url = "https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0"
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun showCheckAccountsDialog(shizuku: ShizukuManager) {
        val checkingDialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.p2p_checking_accounts_title)
            .setMessage(R.string.p2p_checking_accounts_message)
            .show()

        Thread {
            val result = shizuku.checkHiddenAccounts()
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                checkingDialog.dismiss()  // Dismiss the "Checking..." dialog
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.ui_account_check_result_title)
                    .setMessage(result)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        if (ShizukuManager.isNoAccountsResult(result)) {
                            jumpToMainTab()
                        }
                    }
                    .show()
            }
        }.start()
    }

    private fun showDeviceOwnerConfirmDialog(shizuku: ShizukuManager) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.p2p_do_confirm_title)
            .setMessage(R.string.p2p_do_confirm_message)
            .setPositiveButton(R.string.main_understand_continue) { _, _ ->
                doBecomeDeviceOwner(shizuku)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun doBecomeDeviceOwner(shizuku: ShizukuManager) {
        val appContext = requireContext().applicationContext
        showMessage(getString(R.string.p2p_checking_device_configuration))
        Thread {
            var checkError: String? = null
            var managedProfiles: List<Pair<Int, String>>? = null
            val provisioner = DeviceOwnerProvisioner.create(appContext)

            // Recover any pending setup-state snapshot from an interrupted run before prechecks.
            val recoveryFailure = provisioner.recoverPendingSnapshot()
            if (recoveryFailure is ProvisioningResult.Failed) {
                val act = activity ?: return@Thread
                act.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_do_recovery_failed_title)
                        .setMessage(recoveryFailure.message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
                return@Thread
            }

            // First check for managed profiles (Work Profile blocks Device Owner)
            try {
                managedProfiles = shizuku.getManagedProfiles()
                if (managedProfiles.isNotEmpty()) {
                    checkError = "MANAGED_PROFILES"
                }
            } catch (e: Exception) {
                Log.w("P2PNetworkFragment", "Could not check managed profiles: ${e.javaClass.simpleName}")
            }

            if (checkError == null) {
                // No managed profiles, proceed with the typed Device Owner provisioner
                val result = try {
                    provisioner.provision()
                } catch (e: Throwable) {
                    ProvisioningResult.Failed(
                        ProvisioningResult.FailureReason.UNEXPECTED_ERROR,
                        e.message ?: appContext.getString(R.string.main_unknown_error),
                    )
                }
                val success = result !is ProvisioningResult.Failed
                val title = appContext.getString(
                    when (result) {
                        ProvisioningResult.AlreadyDeviceOwner ->
                            R.string.p2p_do_already_active_title
                        is ProvisioningResult.Provisioned -> R.string.p2p_do_set_title
                        is ProvisioningResult.Failed -> R.string.p2p_failed
                    },
                )
                val message = when (result) {
                    ProvisioningResult.AlreadyDeviceOwner ->
                        appContext.getString(R.string.main_do_already_active_message)
                    is ProvisioningResult.Provisioned -> result.message
                    is ProvisioningResult.Failed -> result.message
                }

                val act = activity ?: return@Thread
                act.runOnUiThread {
                    if (!isAdded) return@runOnUiThread

                    val hasAccountError = message.contains("account", ignoreCase = true)
                    val builder = AlertDialog.Builder(requireContext())
                        .setTitle(title)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            if (success) {
                                refreshP2pSetupCard()
                            }
                        }

                    // Show "Fix Accounts" button if account error
                    if (hasAccountError) {
                        builder.setNegativeButton(R.string.p2p_fix_accounts) { _, _ ->
                            showAccountFixDialog(shizuku)
                        }
                    }

                    builder.show()
                }
            } else {
                // Managed profile detected
                val act = activity ?: return@Thread
                act.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    
                    val profiles = managedProfiles ?: emptyList()
                    val profileList = profiles.joinToString("\n") { (id, name) ->
                        getString(R.string.p2p_profile_user_id_format, name, id)
                    }
                    
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_work_profile_title)
                        .setMessage(
                            getString(R.string.p2p_work_profile_message, profileList),
                        )
                        .setPositiveButton(R.string.p2p_remove_profile_optional) { _, _ ->
                            showRemoveProfileConfirmDialog(shizuku, profiles)
                        }
                        .setNegativeButton(R.string.p2p_cancel_remove_manually, null)
                        .show()
                }
            }
        }.start()
    }

    private fun showRemoveProfileConfirmDialog(shizuku: ShizukuManager, profiles: List<Pair<Int, String>>) {
        val profileNames = profiles.map { it.second }.joinToString(", ")
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.p2p_remove_profile_title)
            .setMessage(
                getString(R.string.p2p_remove_profile_message, profileNames),
            )
            .setPositiveButton(R.string.p2p_remove_profile_confirm) { _, _ ->
                removeProfileAndRetry(shizuku, profiles)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun removeProfileAndRetry(shizuku: ShizukuManager, profiles: List<Pair<Int, String>>) {
        val appContext = requireContext().applicationContext
        showMessage(getString(R.string.p2p_removing_managed_profile))
        Thread {
            var success = false
            var errorMsg: String? = null

            for ((userId, _) in profiles) {
                try {
                    success = shizuku.removeManagedProfile(userId)
                    if (success) {
                        Log.i("P2PNetworkFragment", "Profile removed successfully")
                        break
                    } else {
                        errorMsg = appContext.getString(
                            R.string.p2p_remove_profile_failed,
                            userId,
                        )
                    }
                } catch (e: Exception) {
                    errorMsg = e.message
                        ?: appContext.getString(R.string.p2p_unknown_error_plain)
                    Log.e("P2PNetworkFragment", "Remove profile failed: ${e.javaClass.simpleName}")
                }
            }

            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread

                if (success) {
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_profile_removed_title)
                        .setMessage(R.string.p2p_profile_removed_message)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            // Don't auto-retry; let user do it manually
                        }
                        .show()
                } else {
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_removal_failed_title)
                        .setMessage(
                            errorMsg
                                ?: getString(R.string.p2p_remove_profile_failed_message),
                        )
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            }
        }.start()
    }

    private fun showAccountFixDialog(shizuku: ShizukuManager) {
        showMessage(getString(R.string.p2p_discovering_accounts))
        Thread {
            val (packages, error) = try {
                val pkgs = shizuku.getAccountProviderPackages()
                Pair(pkgs, null)
            } catch (e: Exception) {
                Pair(emptyList(), e.message)
            }

            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread

                if (error != null) {
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_discovery_failed_title)
                        .setMessage(
                            getString(R.string.p2p_discovery_failed_message, error),
                        )
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    showManualPackageDisableDialog(shizuku)
                } else if (packages.isEmpty()) {
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.p2p_no_accounts_found_title)
                        .setMessage(R.string.p2p_no_accounts_found_message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                } else {
                    showPackageSelectionDialog(shizuku, packages)
                }
            }
        }.start()
    }

    private fun showPackageSelectionDialog(shizuku: ShizukuManager, packages: List<String>) {
        val ctx = requireContext()
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.p2p_disable_packages_title)
            .setMessage(R.string.p2p_disable_packages_message)
            .setItems(packages.toTypedArray()) { _, which ->
                showPackageDisableConfirmDialog(shizuku, packages[which])
            }
            .setNegativeButton(R.string.p2p_manual_entry) { _, _ ->
                showManualPackageDisableDialog(shizuku)
            }
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun showPackageDisableConfirmDialog(shizuku: ShizukuManager, packageName: String) {
        val ctx = requireContext()
        AlertDialog.Builder(ctx)
            .setTitle(R.string.p2p_disable_package_title)
            .setMessage(
                getString(R.string.p2p_disable_package_message, packageName),
            )
            .setPositiveButton(R.string.p2p_disable_and_reboot) { _, _ ->
                disablePackageAndShowInstructions(shizuku, packageName)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun disablePackageAndShowInstructions(shizuku: ShizukuManager, packageName: String) {
        showMessage(getString(R.string.p2p_disabling_package, packageName))
        Thread {
            val success = try {
                shizuku.disablePackage(packageName)
            } catch (e: Exception) {
                Log.e("P2PNetworkFragment", "Disable failed: ${e.javaClass.simpleName}")
                false
            }

            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                AlertDialog.Builder(requireContext())
                    .setTitle(
                        if (success) {
                            R.string.p2p_package_disabled_title
                        } else {
                            R.string.p2p_failed
                        },
                    )
                    .setMessage(
                        if (success) {
                            getString(R.string.p2p_package_disabled_message)
                        } else {
                            getString(R.string.p2p_package_disable_failed_message)
                        },
                    )
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }.start()
    }

    private fun showManualPackageDisableDialog(shizuku: ShizukuManager) {
        val ctx = requireContext()
        val input = android.widget.EditText(ctx).apply {
            hint = "com.example.package"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setPadding(20.dp, 12.dp, 20.dp, 8.dp)
        }

        AlertDialog.Builder(ctx)
            .setTitle(R.string.p2p_enter_package_title)
            .setMessage(R.string.p2p_enter_package_message)
            .setView(input)
            .setPositiveButton(R.string.p2p_disable) { _, _ ->
                val pkg = input.text.toString().trim()
                if (pkg.isNotEmpty() && pkg.contains(".")) {
                    showPackageDisableConfirmDialog(shizuku, pkg)
                } else {
                    AlertDialog.Builder(ctx)
                        .setTitle(R.string.p2p_invalid_package_title)
                        .setMessage(R.string.p2p_invalid_package_message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showScrollableInfoDialog(title: String, body: String) {
        val messageView = TextView(requireContext()).apply {
            text = body
            textSize = 14f
            setPadding(20.dp, 12.dp, 20.dp, 8.dp)
        }

        val scrollView = ScrollView(requireContext()).apply {
            addView(messageView)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(scrollView)
            .setPositiveButton(R.string.ui_close, null)
            .show()
    }

    private fun launchQrScanner() {
        val options = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(getString(R.string.p2p_scan_prompt))
            .setBeepEnabled(true)
            .setOrientationLocked(true)
            .setCaptureActivity(PortraitCaptureActivity::class.java)
        scanQrLauncher.launch(options)
    }

    private fun showMessage(message: String) {
        val currentView = view ?: return
        Snackbar.make(currentView, message, Snackbar.LENGTH_SHORT).show()
    }

    private fun createPeerActionButton(label: String): MaterialButton {
        return MaterialButton(requireContext()).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            insetTop = 0
            insetBottom = 0
            setPadding(12.dp, 10.dp, 12.dp, 10.dp)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 8.dp
            }
        }
    }

    private fun createWideActionButton(label: String): MaterialButton {
        return MaterialButton(requireContext()).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            insetTop = 0
            insetBottom = 0
            setPadding(12.dp, 10.dp, 12.dp, 10.dp)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    private fun createSectionLabel(label: String): TextView {
        return TextView(requireContext()).apply {
            text = label
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 16.dp, 0, 6.dp)
        }
    }

    private fun normalizeButtonRow(buttonRow: LinearLayout) {
        val lastIndex = buttonRow.childCount - 1
        for (index in 0..lastIndex) {
            val params = buttonRow.getChildAt(index).layoutParams as? LinearLayout.LayoutParams ?: continue
            params.marginEnd = if (index == lastIndex) 0 else 8.dp
            buttonRow.getChildAt(index).layoutParams = params
        }
    }

    private fun buildSettingsSnapshot(
        baseSnapshot: DeviceSettingsSnapshot,
        appEnabled: Boolean,
        wipeDataEnabled: Boolean,
        wipeEmbeddedSimEnabled: Boolean,
        remoteResetConfirmationEnabled: Boolean,
        timeoutInput: String,
        panicKitEnabled: Boolean,
        tileEnabled: Boolean,
        tileDelayMs: Long,
        shortcutEnabled: Boolean,
        broadcastEnabled: Boolean,
        notificationEnabled: Boolean,
        usbEnabled: Boolean,
        inactivityEnabled: Boolean,
        applicationEnabled: Boolean,
        signalEnabled: Boolean,
        telegramEnabled: Boolean,
        threemaEnabled: Boolean,
        sessionEnabled: Boolean,
        recastEnabled: Boolean,
        recastAction: String,
        recastReceiver: String,
        recastExtraKey: String,
        recastExtraValue: String,
    ): DeviceSettingsSnapshot? {
        val timeoutMinutes = parseTimeoutMinutes(timeoutInput) ?: return null

        var triggerMask = 0
        triggerMask = Utils.setFlag(triggerMask, Trigger.PANIC_KIT.value, panicKitEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.TILE.value, tileEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.SHORTCUT.value, shortcutEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.BROADCAST.value, broadcastEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.NOTIFICATION.value, notificationEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.USB.value, usbEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.LOCK.value, inactivityEnabled)
        triggerMask = Utils.setFlag(triggerMask, Trigger.APPLICATION.value, applicationEnabled)

        var applicationOptions = 0
        applicationOptions = Utils.setFlag(applicationOptions, ApplicationOption.SIGNAL.value, signalEnabled && applicationEnabled)
        applicationOptions = Utils.setFlag(applicationOptions, ApplicationOption.TELEGRAM.value, telegramEnabled && applicationEnabled)
        applicationOptions = Utils.setFlag(applicationOptions, ApplicationOption.THREEMA.value, threemaEnabled && applicationEnabled)
        applicationOptions = Utils.setFlag(applicationOptions, ApplicationOption.SESSION.value, sessionEnabled && applicationEnabled)

        return baseSnapshot.copy(
            appEnabled = appEnabled,
            wipeDataEnabled = wipeDataEnabled,
            wipeEmbeddedSimEnabled = wipeDataEnabled && wipeEmbeddedSimEnabled,
            remoteResetConfirmationEnabled = remoteResetConfirmationEnabled,
            triggerMask = triggerMask,
            inactivityTimeout = timeoutMinutes * 60_000L,
            tileDelayMs = tileDelayMs,
            applicationOptionsMask = applicationOptions,
            recastEnabled = recastEnabled,
            recastAction = recastAction,
            recastReceiver = recastReceiver,
            recastExtraKey = recastExtraKey,
            recastExtraValue = recastExtraValue,
            usbDetectionEnabled = usbEnabled,
            autoLockEnabled = inactivityEnabled,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private fun buildPeerSettingsText(peer: Peer): String {
        val snapshot = peerSettingsSnapshots[peer.deviceId]
        if (snapshot == null) {
            return if (peer.isConnected) {
                getString(R.string.p2p_current_settings_waiting, peer.deviceName)
            } else {
                getString(R.string.p2p_current_settings_offline, peer.deviceName)
            }
        }

        val updatedAt = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snapshot.updatedAt))
        val adminState = getString(
            if (snapshot.deviceAdminActive) R.string.p2p_admin_on else R.string.p2p_admin_off,
        )
        val resetState = getString(
            if (snapshot.resetSupported) {
                R.string.p2p_reset_ready
            } else {
                R.string.p2p_reset_unavailable
            },
        )
        val supportLine = if (snapshot.resetSupported) {
            null
        } else {
            snapshot.resetSupportMessage
        }
        val baseText = getString(
            R.string.p2p_current_settings_line,
            buildSettingsSummary(snapshot),
            adminState,
            resetState,
            updatedAt,
        )
        return if (supportLine.isNullOrBlank()) baseText else "$baseText\n$supportLine"
    }

    private fun buildSettingsSummary(snapshot: DeviceSettingsSnapshot): String {
        val triggerNames = buildList {
            if (hasFlag(snapshot.triggerMask, Trigger.PANIC_KIT.value)) {
                add(getString(R.string.trigger_panic_kit))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.TILE.value)) {
                add(getString(R.string.trigger_tile))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.SHORTCUT.value)) {
                add(getString(R.string.trigger_shortcut))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.BROADCAST.value)) {
                add(getString(R.string.trigger_broadcast))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.NOTIFICATION.value)) {
                add(getString(R.string.trigger_notification))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.LOCK.value)) {
                add(getString(R.string.p2p_trigger_inactivity_short))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.USB.value)) {
                add(getString(R.string.trigger_usb))
            }
            if (hasFlag(snapshot.triggerMask, Trigger.APPLICATION.value)) {
                add(getString(R.string.trigger_application))
            }
        }.ifEmpty { listOf(getString(R.string.p2p_trigger_none)) }

        val timeoutMinutes = (snapshot.inactivityTimeout / 60_000L).toInt().coerceAtLeast(1)
        val wipeLabel = if (snapshot.wipeDataEnabled) {
            getString(
                if (snapshot.wipeEmbeddedSimEnabled) {
                    R.string.p2p_wipe_plus_esim
                } else {
                    R.string.p2p_wipe_on
                },
            )
        } else {
            getString(R.string.p2p_wipe_off)
        }
        val tileLabel = formatTileDelaySummary(snapshot.tileDelayMs)
        val recastLabel = getString(
            if (snapshot.recastEnabled) R.string.p2p_recast_on else R.string.p2p_recast_off,
        )
        val enabledLabel = getString(
            if (snapshot.appEnabled) R.string.p2p_enabled else R.string.p2p_disabled,
        )
        val resetLabel = getString(
            if (snapshot.resetSupported) {
                R.string.p2p_reset_ready
            } else {
                R.string.p2p_reset_blocked
            },
        )
        return getString(
            R.string.p2p_settings_summary_format,
            enabledLabel,
            formatTimeoutSummary(timeoutMinutes),
            wipeLabel,
            triggerNames.joinToString(", "),
            tileLabel,
            recastLabel,
            resetLabel,
        )
    }

    private fun formatTileDelayLabel(delayMs: Long): String {
        return getString(
            R.string.p2p_tile_delay_label_format,
            formatTileDelaySummary(delayMs),
        )
    }

    private fun formatTileDelaySummary(delayMs: Long): String {
        return getString(
            R.string.p2p_seconds_format,
            String.format("%.1f", delayMs / 1000f),
        )
    }

    private fun hasFlag(mask: Int, flag: Int): Boolean = mask.and(flag) != 0

    private fun parseTimeoutMinutes(input: String): Int? {
        val normalized = input.trim().lowercase()
        if (!isValidTimeoutInput(normalized)) {
            return null
        }
        val modifier = normalized.last()
        val value = normalized.dropLast(1).toIntOrNull() ?: return null
        return when (modifier) {
            MODIFIER_DAYS -> value * 24 * 60
            MODIFIER_HOURS -> value * 60
            MODIFIER_MINUTES -> value
            else -> null
        }
    }

    private fun isValidTimeoutInput(input: String): Boolean {
        return lockCountPattern.matcher(input.trim().lowercase()).matches()
    }

    private fun formatTimeoutInput(minutes: Int): String {
        return when {
            minutes % (24 * 60) == 0 -> "${minutes / 24 / 60}$MODIFIER_DAYS"
            minutes % 60 == 0 -> "${minutes / 60}$MODIFIER_HOURS"
            else -> "${minutes}$MODIFIER_MINUTES"
        }
    }

    private fun formatTimeoutSummary(minutes: Int): String {
        val days = minutes / (24 * 60)
        val hours = (minutes % (24 * 60)) / 60
        val mins = minutes % 60
        return buildList {
            if (days > 0) add("${days}d")
            if (hours > 0) add("${hours}h")
            if (mins > 0 || isEmpty()) add("${mins}m")
        }.joinToString(" ")
    }

    private fun formatTimeoutLabel(minutes: Int): String {
        val days = minutes / (24 * 60)
        val hours = (minutes % (24 * 60)) / 60
        val mins = minutes % 60
        val parts = buildList {
            if (days > 0) {
                add(
                    if (days == 1) {
                        getString(R.string.p2p_days_one)
                    } else {
                        getString(R.string.p2p_days_many, days)
                    },
                )
            }
            if (hours > 0) {
                add(
                    if (hours == 1) {
                        getString(R.string.p2p_hours_one)
                    } else {
                        getString(R.string.p2p_hours_many, hours)
                    },
                )
            }
            if (mins > 0 || isEmpty()) {
                add(
                    if (mins == 1) {
                        getString(R.string.p2p_minutes_one)
                    } else {
                        getString(R.string.p2p_minutes_many, mins)
                    },
                )
            }
        }
        return getString(R.string.p2p_timeout_label_format, parts.joinToString(" "))
    }

    private fun EditText.setTextIfChanged(value: String) {
        if (text?.toString() != value) {
            setText(value)
        }
    }

    private val Int.dp: Int
        get() = (this * resources.displayMetrics.density).toInt()
}
