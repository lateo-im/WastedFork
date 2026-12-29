package me.lucky.wasted.fragment

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment

import me.lucky.wasted.Preferences
import me.lucky.wasted.databinding.FragmentRecastBinding
import me.lucky.wasted.settings.LocalSettingsApplier

class RecastFragment : Fragment() {
    companion object {
        // Coalesce rapid text edits; each flushed write is still a synchronous write-through to
        // both stores so the DPS mirror stays fresh before returning (D10).
        private const val TEXT_WRITE_DEBOUNCE_MS = 250L
    }

    private lateinit var binding: FragmentRecastBinding
    private lateinit var ctx: Context
    private lateinit var prefs: Preferences
    private val applier by lazy { LocalSettingsApplier.create(ctx) }
    private val writeHandler = Handler(Looper.getMainLooper())
    private var pendingTextWrite: Runnable? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentRecastBinding.inflate(inflater, container, false)
        init()
        setup()
        return binding.root
    }

    override fun onPause() {
        flushPendingTextWrite()
        super.onPause()
    }

    override fun onDestroyView() {
        flushPendingTextWrite()
        writeHandler.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }

    private fun init() {
        ctx = requireContext()
        prefs = Preferences(ctx)
        binding.apply {
            enabled.isChecked = prefs.isRecastEnabled
            action.editText?.setText(prefs.recastAction)
            receiver.editText?.setText(prefs.recastReceiver)
            extraKey.editText?.setText(prefs.recastExtraKey)
            extraValue.editText?.setText(prefs.recastExtraValue)
        }
    }

    private fun setup() = binding.apply {
        enabled.setOnCheckedChangeListener { _, isChecked ->
            applier.setRecastEnabled(isChecked)
        }
        action.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite { applier.setRecastAction(value) }
        }
        receiver.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite { applier.setRecastReceiver(value) }
        }
        extraKey.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite { applier.setRecastExtraKey(value) }
        }
        extraValue.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite { applier.setRecastExtraValue(value) }
        }
    }

    private fun scheduleTextWrite(action: () -> Unit) {
        pendingTextWrite?.let(writeHandler::removeCallbacks)
        val runnable = Runnable {
            pendingTextWrite = null
            action()
        }
        pendingTextWrite = runnable
        writeHandler.postDelayed(runnable, TEXT_WRITE_DEBOUNCE_MS)
    }

    private fun flushPendingTextWrite() {
        val pending = pendingTextWrite ?: return
        writeHandler.removeCallbacks(pending)
        pendingTextWrite = null
        pending.run()
    }
}
