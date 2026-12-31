package me.lucky.wasted.ui

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import me.lucky.wasted.R
import me.lucky.wasted.p2p.models.Peer
import me.lucky.wasted.p2p.network.P2PNetwork

/**
 * Fragment showing list of connected P2P devices.
 * Real-time status updates via StateFlow from P2PNetwork.
 */
class ConnectedDevicesFragment : Fragment() {
    
    companion object {
        private const val TAG = "ConnectedDevicesUI"
    }
    
    private lateinit var p2pNetwork: P2PNetwork
    private lateinit var devicesAdapter: DeviceListAdapter
    private lateinit var emptyStateView: TextView
    private lateinit var devicesRecyclerView: RecyclerView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val root = LinearLayout(requireContext()).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        
        val titleView = TextView(requireContext()).apply {
            text = requireContext().getString(R.string.ui_connected_devices_title)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            textSize = 18f
        }
        root.addView(titleView)
        
        emptyStateView = TextView(requireContext()).apply {
            text = requireContext().getString(R.string.ui_no_connected_devices)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            textSize = 14f
        }
        root.addView(emptyStateView)
        
        devicesRecyclerView = RecyclerView(requireContext()).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = LinearLayoutManager(context)
            visibility = View.GONE
        }
        root.addView(devicesRecyclerView)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Initialize adapter
        devicesAdapter = DeviceListAdapter(
            onDeviceClick = { peer -> showDeviceControl(peer) },
            onResetClick = { peer -> initiateRemoteReset(peer) }
        )
        devicesRecyclerView.adapter = devicesAdapter
        
        // Observe connected peers from P2PNetwork
        viewLifecycleOwner.lifecycleScope.launch {
            p2pNetwork.connectedPeers.collect { peers ->
                if (peers.isEmpty()) {
                    devicesRecyclerView.visibility = View.GONE
                    emptyStateView.visibility = View.VISIBLE
                } else {
                    devicesRecyclerView.visibility = View.VISIBLE
                    emptyStateView.visibility = View.GONE
                    devicesAdapter.submitList(peers)
                }
            }
        }
    }
    
    private fun showDeviceControl(peer: Peer) {
        val connectedLabel = if (peer.isConnected) {
            getString(R.string.ui_boolean_true)
        } else {
            getString(R.string.ui_boolean_false)
        }
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.ui_control_device_title, peer.deviceName))
            .setMessage(
                getString(
                    R.string.ui_device_ip_connected,
                    peer.ipAddress,
                    connectedLabel,
                ),
            )
            .setPositiveButton(R.string.ui_close, null)
            .create()
        dialog.show()
    }
    
    private fun initiateRemoteReset(peer: Peer) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.ui_remote_reset)
            .setMessage(getString(R.string.ui_send_reset_command_to, peer.deviceName))
            .setPositiveButton(R.string.ui_send) { _, _ ->
                // Send reset command via RemoteControlManager
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

/**
 * RecyclerView adapter for displaying connected devices list.
 */
class DeviceListAdapter(
    private val onDeviceClick: (Peer) -> Unit,
    private val onResetClick: (Peer) -> Unit
) : ListAdapter<Peer, DeviceViewHolder>(PeerDiffCallback()) {
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LinearLayout(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                120
            )
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 8, 16, 8)
        }
        return DeviceViewHolder(view, onDeviceClick, onResetClick)
    }
    
    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        holder.bind(getItem(position))
    }
}

/**
 * ViewHolder for individual device item.
 */
class DeviceViewHolder(
    private val rootView: LinearLayout,
    private val onDeviceClick: (Peer) -> Unit,
    private val onResetClick: (Peer) -> Unit
) : RecyclerView.ViewHolder(rootView) {
    
    private val deviceName: TextView
    private val connectionStatus: TextView
    private val resetButton: Button
    
    init {
        deviceName = TextView(rootView.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
            textSize = 16f
        }
        
        connectionStatus = TextView(rootView.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            textSize = 12f
        }
        
        resetButton = Button(rootView.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            text = rootView.context.getString(R.string.ui_action_reset)
        }
        
        rootView.addView(deviceName)
        rootView.addView(connectionStatus)
        rootView.addView(resetButton)
    }
    
    fun bind(peer: Peer) {
        deviceName.text = peer.deviceName
        connectionStatus.text = rootView.context.getString(
            if (peer.isConnected) R.string.ui_connected else R.string.ui_offline,
        )
        connectionStatus.setTextColor(
            if (peer.isConnected) Color.GREEN else Color.RED
        )
        
        rootView.setOnClickListener { onDeviceClick(peer) }
        resetButton.setOnClickListener { onResetClick(peer) }
    }
}

/**
 * DiffCallback for efficient RecyclerView updates.
 */
class PeerDiffCallback : DiffUtil.ItemCallback<Peer>() {
    override fun areItemsTheSame(oldItem: Peer, newItem: Peer): Boolean =
        oldItem.deviceId == newItem.deviceId
    
    override fun areContentsTheSame(oldItem: Peer, newItem: Peer): Boolean =
        oldItem == newItem
}
