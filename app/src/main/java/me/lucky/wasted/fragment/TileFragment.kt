package me.lucky.wasted.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment

import me.lucky.wasted.Preferences
import me.lucky.wasted.databinding.FragmentTileBinding
import me.lucky.wasted.settings.LocalSettingsApplier

class TileFragment : Fragment() {
    private lateinit var binding: FragmentTileBinding
    private lateinit var ctx: Context
    private lateinit var prefs: Preferences
    private val applier by lazy { LocalSettingsApplier.create(ctx) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentTileBinding.inflate(inflater, container, false)
        init()
        setup()
        return binding.root
    }

    private fun init() {
        ctx = requireContext()
        prefs = Preferences(ctx)
        binding.apply {
            delay.value = prefs.triggerTileDelay.toFloat() / 1000
        }
    }

    private fun setup() = binding.apply {
        delay.setLabelFormatter {
            String.format("%.1f", it)
        }
        delay.addOnChangeListener { _, value, _ ->
            applier.setTileDelay((value * 1000).toLong())
        }
    }
}
