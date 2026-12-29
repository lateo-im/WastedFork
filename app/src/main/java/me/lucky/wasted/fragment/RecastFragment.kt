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
import me.lucky.wasted.settings.KeyedTextWriteDebouncer
import me.lucky.wasted.settings.LocalSettingsApplier

class RecastFragment : Fragment() {
    companion object {
        // Coalesce rapid text edits per field so editing one field cannot cancel another field's
        // pending write; each flushed write is still a synchronous write-through to both stores so
        // the DPS mirror stays fresh before returning (D10, R-1).
        private const val TEXT_WRITE_DEBOUNCE_MS = 250L
        private const val KEY_ACTION = "action"
        private const val KEY_RECEIVER = "receiver"
        private const val KEY_EXTRA_KEY = "extraKey"
        private const val KEY_EXTRA_VALUE = "extraValue"
    }

    private lateinit var binding: FragmentRecastBinding
    private lateinit var ctx: Context
    private lateinit var prefs: Preferences
    private val applier by lazy { LocalSettingsApplier.create(ctx) }
    private val writeHandler = Handler(Looper.getMainLooper())
    private val textWriteDebouncer = KeyedTextWriteDebouncer(
        debounceMs = TEXT_WRITE_DEBOUNCE_MS,
        postDelayed = { runnable, delayMs -> writeHandler.postDelayed(runnable, delayMs) },
        removeCallbacks = { runnable -> writeHandler.removeCallbacks(runnable) },
    )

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
            scheduleTextWrite(KEY_ACTION) { applier.setRecastAction(value) }
        }
        receiver.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite(KEY_RECEIVER) { applier.setRecastReceiver(value) }
        }
        extraKey.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite(KEY_EXTRA_KEY) { applier.setRecastExtraKey(value) }
        }
        extraValue.editText?.doAfterTextChanged {
            val value = it?.toString() ?: return@doAfterTextChanged
            scheduleTextWrite(KEY_EXTRA_VALUE) { applier.setRecastExtraValue(value) }
        }
    }

    private fun scheduleTextWrite(key: String, action: () -> Unit) =
        textWriteDebouncer.schedule(key, action)

    private fun flushPendingTextWrite() = textWriteDebouncer.flushAll()
}
