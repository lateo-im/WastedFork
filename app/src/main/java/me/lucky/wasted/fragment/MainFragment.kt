package me.lucky.wasted.fragment

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.*

import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.Preferences
import me.lucky.wasted.R
import me.lucky.wasted.UnlockReconciliationWarning
import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.admin.DeviceOwnerProvisioner
import me.lucky.wasted.admin.ProvisioningResult
import me.lucky.wasted.admin.environment.AndroidEnvironmentProbe
import me.lucky.wasted.admin.environment.EnvironmentEvaluator
import me.lucky.wasted.admin.environment.EnvironmentGuideAction
import me.lucky.wasted.admin.environment.EnvironmentGuideRefresh
import me.lucky.wasted.admin.environment.EnvironmentGuidance
import me.lucky.wasted.admin.environment.EnvironmentGuidancePresenter
import me.lucky.wasted.admin.environment.EnvironmentPathGuidance
import me.lucky.wasted.admin.privilege.RootAccess
import me.lucky.wasted.admin.wipe.DhizukuSetup
import me.lucky.wasted.admin.wipe.WipeStatusPresentation
import me.lucky.wasted.admin.wipe.WipeStatusRefresh
import me.lucky.wasted.admin.wipe.WipeSupportStatus
import me.lucky.wasted.databinding.FragmentMainBinding
import me.lucky.wasted.databinding.ItemEnvironmentPathBinding
import me.lucky.wasted.settings.LocalSettingsApplier
import me.lucky.wasted.shizuku.ShizukuManager

class MainFragment : Fragment() {
    private lateinit var binding: FragmentMainBinding
    private lateinit var ctx: Context
    private lateinit var prefs: Preferences
    private val admin by lazy { DeviceAdminManager(ctx) }
    private val applier by lazy { LocalSettingsApplier.create(ctx) }
    private val wipeStatusRefresh by lazy {
        WipeStatusRefresh(Dispatchers.IO) { admin.getWipeStatusSnapshot() }
    }
    private val environmentProbe by lazy { AndroidEnvironmentProbe(ctx) }
    private val environmentRefresh by lazy {
        EnvironmentGuideRefresh {
            EnvironmentEvaluator.evaluate(environmentProbe.load())
        }
    }
    private var protectionRefreshJob: Job? = null
    private var environmentRefreshJob: Job? = null
    private var lastEnvironmentGuidance: EnvironmentGuidance? = null
    private var shownUnlockWarning: String? = null
    private var provisioningInProgress = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "triggers") {
            binding.root.post { refreshSecretColor() }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentMainBinding.inflate(inflater, container, false)
        init()
        setup()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                shizuku()?.state?.collect { refreshProtectionUI() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        prefs.registerListener(prefsListener)
    }

    override fun onResume() {
        super.onResume()
        // Refresh whenever we return to screen — covers returning from:
        // Shizuku app (after starting/granting permission), Settings (after removing accounts/granting files access)
        refreshSecretColor()
        refreshProtectionUI()
        showUnlockReconciliationWarning()
    }

    private fun showUnlockReconciliationWarning() {
        val result = (ctx.applicationContext as? WastedApp)?.lastUnlockReconciliation ?: return
        if (result.success) return
        val key = "${result.debugModeReconciled}|${result.debugMode}|" +
            result.errors.joinToString("|")
        if (key == shownUnlockWarning) return
        shownUnlockWarning = key
        val message = UnlockReconciliationWarning.message(result) ?: return
        Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
    }

    private fun refreshSecretColor() {
        binding.secret.setBackgroundColor(
            ctx.getColor(if (prefs.triggers != 0) R.color.secret_1 else R.color.secret_0),
        )
    }

    override fun onStop() {
        super.onStop()
        prefs.unregisterListener(prefsListener)
    }

    override fun onDestroyView() {
        protectionRefreshJob?.cancel()
        protectionRefreshJob = null
        environmentRefreshJob?.cancel()
        environmentRefreshJob = null
        lastEnvironmentGuidance = null
        provisioningInProgress = false
        super.onDestroyView()
    }

    private fun init() {
        ctx = requireContext()
        prefs = Preferences(ctx)
        if (prefs.secret.isEmpty()) prefs.secret = makeSecret()
        binding.apply {
            secret.text = prefs.secret
            refreshSecretColor()
            wipeData.isChecked = prefs.isWipeData
            wipeEmbeddedSim.isChecked = prefs.isWipeEmbeddedSim
            wipeEmbeddedSim.isEnabled = wipeData.isChecked
            toggle.isChecked = prefs.isEnabled
            guideAdvisory.text = EnvironmentGuidancePresenter.ADVISORY_NOTE
            guideDeviceOwnerCallout.text =
                EnvironmentGuidancePresenter.DEVICE_OWNER_PREFERRED_NOTE
            guideError.visibility = View.GONE
            guideDeviceOwnerAction.visibility = View.GONE
            guideDeviceOwnerDetails.visibility = View.GONE
        }
    }

    private fun setup() = binding.apply {
        homeHelp.setOnClickListener { showHomeHelp() }
        guideRefreshAction.setOnClickListener { refreshProtectionUI() }
        guideDeviceOwnerAction.setOnClickListener {
            lastEnvironmentGuidance?.deviceOwner?.let { handleGuideAction(it.action) }
        }
        guideDeviceOwnerDetails.setOnClickListener {
            lastEnvironmentGuidance?.let { showPathDetailsDialog(it.deviceOwner) }
        }
        wipeData.setOnCheckedChangeListener { _, isChecked ->
            applier.setWipeData(isChecked)
            wipeEmbeddedSim.isEnabled = isChecked
            refreshProtectionUI()
        }
        wipeEmbeddedSim.setOnCheckedChangeListener { _, isChecked ->
            applier.setWipeEmbeddedSim(isChecked)
        }
        toggle.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) requestAdmin() else setOff()
        }
    }

    private fun setOn() {
        applier.setMasterEnabled(true)
        binding.toggle.isChecked = true
        // Prompt for All Files Access (API 30+) or legacy storage permission (API 24-29)
        // right after enabling — needed for Tier 3 (file deletion).
        if (!admin.hasManageExternalStoragePermission()) {
            requestFilesAccess()
        } else {
            refreshProtectionUI()
        }
    }

    private fun setOff() {
        applier.setMasterEnabled(false)
        try { admin.remove() } catch (exc: SecurityException) {}
        binding.toggle.isChecked = false
        refreshProtectionUI()
    }

    private fun showHomeHelp() {
        val padding = (24 * resources.displayMetrics.density).toInt()
        val body = android.widget.TextView(ctx).apply {
            text = getString(R.string.home_help_body)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(0f, 1.1f)
            setPadding(padding, padding / 2, padding, padding / 2)
        }
        val scroll = android.widget.ScrollView(ctx).apply { addView(body) }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.home_help_title)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private val registerForDeviceAdmin =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == Activity.RESULT_OK) setOn() else setOff()
        }

    private fun requestAdmin() = registerForDeviceAdmin.launch(admin.makeRequestIntent())

    // ─── All Files Access (MANAGE_EXTERNAL_STORAGE for Tier 3 wipe) ──────────

    private val filesAccessLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refreshProtectionUI() // re-check permission state after user returns from Settings
        }

    private val legacyStoragePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshProtectionUI()
        }

    private fun requestFilesAccess() {
        if (!isAdded || view == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${ctx.packageName}")
            )
            filesAccessLauncher.launch(intent)
        } else {
            val permissions = arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            )
            val missing = permissions.filter {
                ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) {
                refreshProtectionUI()
            } else {
                legacyStoragePermissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    // ─── Protection level + setup guide ──────────────────────────────────────

    private fun refreshProtectionUI() {
        if (!isAdded || view == null) return
        protectionRefreshJob?.cancel()
        protectionRefreshJob = wipeStatusRefresh.launchInto(viewLifecycleOwner.lifecycleScope) { result ->
            if (!isAdded || view == null) return@launchInto
            applyProtectionSnapshot(result.getOrNull())
        }
        refreshEnvironmentGuide()
    }

    private fun applyProtectionSnapshot(status: WipeSupportStatus?) {
        val showProtection = WipeStatusPresentation.showProtectionCard(prefs.isWipeData, status)
        binding.protectionCard.visibility = if (showProtection) View.VISIBLE else View.GONE
        if (showProtection) {
            binding.protectionStatus.text = when (WipeStatusPresentation.protectionTier(status)) {
                1 -> getString(R.string.protection_tier_1)
                2 -> getString(R.string.protection_tier_2)
                3 -> getString(R.string.protection_tier_3)
                else -> getString(R.string.protection_tier_4)
            }
        }
    }

    private fun refreshEnvironmentGuide() {
        if (!isAdded || view == null) return
        environmentRefreshJob?.cancel()
        binding.guideError.visibility = View.GONE
        binding.guideLoading.setText(R.string.environment_guide_loading)
        binding.guideLoading.visibility =
            if (lastEnvironmentGuidance == null) View.VISIBLE else View.GONE
        environmentRefreshJob = environmentRefresh.launchInto(viewLifecycleOwner.lifecycleScope) { result ->
            if (!isAdded || view == null) return@launchInto
            binding.guideLoading.visibility = View.GONE
            val assessment = result.getOrNull()
            if (assessment == null) {
                binding.guideError.visibility = View.VISIBLE
                return@launchInto
            }
            val guidance = try {
                EnvironmentGuidancePresenter.present(assessment)
            } catch (_: Throwable) {
                binding.guideError.visibility = View.VISIBLE
                return@launchInto
            }
            lastEnvironmentGuidance = guidance
            applyEnvironmentGuidance(guidance)
        }
    }

    private fun applyEnvironmentGuidance(guidance: EnvironmentGuidance) {
        val deviceOwner = guidance.deviceOwner
        binding.guideDeviceOwnerTitle.text = deviceOwner.title
        binding.guideDeviceOwnerStatus.text = formatStatus(deviceOwner)
        binding.guideDeviceOwnerCallout.text = guidance.deviceOwnerCallout
        binding.guideDeviceOwnerSummary.text = deviceOwner.summary
        binding.guideDeviceOwnerRecommendation.text = getString(
            R.string.environment_guide_recommendation,
            deviceOwner.recommendedAction,
        )
        bindOptionalSection(
            binding.guideDeviceOwnerBlockers,
            getString(R.string.environment_section_blockers),
            deviceOwner.blockers,
        )
        bindOptionalSection(
            binding.guideDeviceOwnerSteps,
            getString(R.string.environment_section_steps),
            deviceOwner.steps,
        )
        bindOptionalSection(
            binding.guideDeviceOwnerWarnings,
            getString(R.string.environment_section_warnings),
            deviceOwner.warnings,
        )
        if (deviceOwner.action != EnvironmentGuideAction.NONE &&
            !deviceOwner.actionLabel.isNullOrBlank()
        ) {
            binding.guideDeviceOwnerAction.visibility = View.VISIBLE
            binding.guideDeviceOwnerAction.isEnabled = !provisioningInProgress
            binding.guideDeviceOwnerAction.text = deviceOwner.actionLabel
        } else {
            binding.guideDeviceOwnerAction.visibility = View.GONE
            binding.guideDeviceOwnerAction.text = ""
        }
        binding.guideDeviceOwnerDetails.visibility = View.VISIBLE
        renderOtherPaths(guidance.otherPaths)
    }

    private fun renderOtherPaths(paths: List<EnvironmentPathGuidance>) {
        binding.guidePathsContainer.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        for (path in paths) {
            val item = ItemEnvironmentPathBinding.inflate(
                inflater,
                binding.guidePathsContainer,
                false,
            )
            item.pathTitle.text = path.title
            item.pathStatus.text = formatStatus(path)
            item.pathSummary.text = path.summary
            item.pathRecommendation.text = getString(
                R.string.environment_guide_recommendation,
                path.recommendedAction,
            )
            if (path.action != EnvironmentGuideAction.NONE && !path.actionLabel.isNullOrBlank()) {
                item.pathAction.visibility = View.VISIBLE
                item.pathAction.text = path.actionLabel
                item.pathAction.setOnClickListener { handleGuideAction(path.action) }
            } else {
                item.pathAction.visibility = View.GONE
            }
            item.pathDetails.setOnClickListener { showPathDetailsDialog(path) }
            binding.guidePathsContainer.addView(item.root)
        }
    }

    private fun formatStatus(path: EnvironmentPathGuidance): String = getString(
        R.string.environment_guide_status_format,
        path.stateLabel,
        path.possibilityLabel,
    )

    private fun bindOptionalSection(
        view: android.widget.TextView,
        title: String,
        items: List<String>,
    ) {
        val text = EnvironmentGuidancePresenter.formatListSection(title, items)
        if (text.isBlank()) {
            view.visibility = View.GONE
            view.text = ""
        } else {
            view.visibility = View.VISIBLE
            view.text = text
        }
    }

    private fun handleGuideAction(action: EnvironmentGuideAction) {
        when (action) {
            EnvironmentGuideAction.NONE -> Unit
            EnvironmentGuideAction.DEVICE_OWNER_PROVISION -> showDeviceOwnerConfirmDialog()
            EnvironmentGuideAction.DEVICE_OWNER_SHIZUKU_PREREQ -> showDeviceOwnerPrereqDialog()
            EnvironmentGuideAction.SHIZUKU_DOWNLOAD -> openShizukuGitHub()
            EnvironmentGuideAction.SHIZUKU_OPEN -> launchShizuku()
            EnvironmentGuideAction.SHIZUKU_GRANT_PERMISSION ->
                shizuku()?.requestPermission() ?: openShizukuGitHub()
            EnvironmentGuideAction.SHIZUKU_RECHECK -> refreshProtectionUI()
            EnvironmentGuideAction.DHIZUKU_GRANT_PERMISSION,
            EnvironmentGuideAction.DHIZUKU_CHECK -> handleDhizukuAction()
            EnvironmentGuideAction.ROOT_ACTION -> requestRootAccess()
            EnvironmentGuideAction.FILES_ACCESS_REQUEST -> requestFilesAccess()
        }
    }

    private fun showPathDetailsDialog(path: EnvironmentPathGuidance) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle(path.title)
            .setMessage(EnvironmentGuidancePresenter.formatDetails(path))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showDeviceOwnerPrereqDialog() {
        val guidance = lastEnvironmentGuidance
        val message = if (guidance != null) {
            EnvironmentGuidancePresenter.deviceOwnerPreconditionMessage(guidance)
        } else {
            EnvironmentGuidancePresenter.DEVICE_OWNER_SETUP_BRIDGE_NOTE
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.environment_device_owner_prereq_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ─── Optional privilege backends (root / Dhizuku) ────────────────────────

    private fun requestRootAccess() {
        if (!isAdded || view == null) return
        val appContext = ctx.applicationContext
        Thread {
            val alreadyGranted = RootAccess.isGranted()
            val granted = alreadyGranted || RootAccess.requestRoot()
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                refreshProtectionUI()
                AlertDialog.Builder(ctx)
                    .setTitle(if (granted) "Root access ready" else "Root access not granted")
                    .setMessage(
                        if (granted) {
                            "The root backend is armed for best-effort app data clears, " +
                                "external storage cleanup and TRIM. It never prompts during a wipe."
                        } else {
                            "Root was not granted. Optional root fallback stays unavailable; " +
                                "other wipe backends are unaffected."
                        },
                    )
                    .setPositiveButton("OK", null)
                    .show()
            }
        }.start()
    }

    private fun handleDhizukuAction() {
        if (!isAdded || view == null) return
        val appContext = ctx.applicationContext
        Thread {
            val status = DhizukuSetup.status(appContext)
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                when (status) {
                    DhizukuSetup.Status.PERMISSION_MISSING -> {
                        DhizukuSetup.requestPermission(appContext) { granted ->
                            activity?.runOnUiThread {
                                if (!isAdded || view == null) return@runOnUiThread
                                refreshProtectionUI()
                                AlertDialog.Builder(ctx)
                                    .setTitle(
                                        if (granted) "Dhizuku permission granted"
                                        else "Dhizuku permission not granted",
                                    )
                                    .setMessage(
                                        if (granted) {
                                            "The Dhizuku full-reset backend is armed as a " +
                                                "fallback after Device Owner and legacy admin."
                                        } else {
                                            "Dhizuku permission was not granted. Other wipe " +
                                                "backends are unaffected."
                                        },
                                    )
                                    .setPositiveButton("OK", null)
                                    .show()
                            }
                        }
                    }
                    DhizukuSetup.Status.READY -> {
                        refreshProtectionUI()
                        AlertDialog.Builder(ctx)
                            .setTitle("Dhizuku ready")
                            .setMessage(
                                "Dhizuku is initialized and permitted. Its full factory reset " +
                                    "backend is available without prompting during a wipe.",
                            )
                            .setPositiveButton("OK", null)
                            .show()
                    }
                    else -> {
                        refreshProtectionUI()
                        AlertDialog.Builder(ctx)
                            .setTitle("Dhizuku unavailable")
                            .setMessage(
                                "Install and activate Dhizuku as Device Owner through its own " +
                                    "external setup, then grant Wasted permission from this " +
                                    "screen. Installing Dhizuku alone does not make Wasted " +
                                    "Device Owner or grant privileges. Dhizuku requires Android " +
                                    "8.0 or newer.",
                            )
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }.start()
    }

    // ─── Device Owner command flow ────────────────────────────────────────────

    private fun showDeviceOwnerConfirmDialog() {
        if (provisioningInProgress) return
        AlertDialog.Builder(ctx)
            .setTitle("Make Wasted Device Owner — This Is Final")
            .setMessage(
                "THIS IS FINAL FOR THIS PHONE.\n\n" +
                    "While Wasted is Device Owner, Android blocks uninstalling it. You cannot remove Device Owner from Settings, and the app cannot be uninstalled. The only normal way to remove ownership or uninstall Wasted is a factory reset.\n\n" +
                    "This enables FULL factory reset capability. Once Wasted is Device Owner, a trigger uses Android's DevicePolicyManager directly and works on Android 14+ without Shizuku, Dhizuku, or root.\n\n" +
                    "Shizuku is used only during this setup as a setup bridge. Do not continue unless Shizuku is running, permitted, and connected.\n\n" +
                    "Prerequisites (MUST be done first):\n\n" +
                    "• Settings → Accounts → remove every account\n" +
                    "• Settings → Apps → open Gmail, Samsung Account, Google\n" +
                    "  → Account & sync → remove all accounts\n" +
                    "• Reboot the phone\n\n" +
                    "Not sure if accounts are hidden? Use 'Check Accounts' to verify.\n\n" +
                    "Then Wasted will execute:\n" +
                    "  dpm set-device-owner me.lucky.wasted/.admin.DeviceAdminReceiver"
            )
            .setNeutralButton("Check Accounts") { _, _ -> showCheckAccountsDialog() }
            .setPositiveButton("I understand — continue") { _, _ -> doBecomeDeviceOwner() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCheckAccountsDialog() {
        if (!isAdded || view == null) return
        val s = shizuku() ?: run {
            AlertDialog.Builder(ctx)
                .setTitle("Shizuku Not Ready")
                .setMessage("Shizuku shell is not connected yet. Wait a moment and try again.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        binding.guideLoading.setText(R.string.environment_checking_accounts)
        binding.guideLoading.visibility = View.VISIBLE
        Thread {
            val result = s.checkHiddenAccounts()
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                binding.guideLoading.visibility = View.GONE
                binding.guideLoading.setText(R.string.environment_guide_loading)
                AlertDialog.Builder(ctx)
                    .setTitle("Account Check Result")
                    .setMessage(result)
                    .setPositiveButton("OK") { _, _ ->
                        if (result.contains("✓ No accounts")) {
                            // If no accounts, show Device Owner dialog again
                            showDeviceOwnerConfirmDialog()
                        }
                    }
                    .show()
                refreshProtectionUI()
            }
        }.start()
    }

    private fun doBecomeDeviceOwner() {
        if (!isAdded || view == null || provisioningInProgress) return
        provisioningInProgress = true
        val appContext = ctx.applicationContext
        binding.guideDeviceOwnerAction.isEnabled = false
        binding.guideLoading.setText(R.string.environment_provisioning_busy)
        binding.guideLoading.visibility = View.VISIBLE

        Thread {
            val result = try {
                DeviceOwnerProvisioner.create(appContext).provision()
            } catch (e: Throwable) {
                ProvisioningResult.Failed(
                    ProvisioningResult.FailureReason.UNEXPECTED_ERROR,
                    e.message ?: "Unknown error.",
                )
            }

            val act = activity ?: run {
                provisioningInProgress = false
                return@Thread
            }
            act.runOnUiThread {
                provisioningInProgress = false
                if (!isAdded || view == null) return@runOnUiThread
                binding.guideDeviceOwnerAction.isEnabled = true
                binding.guideLoading.visibility = View.GONE
                binding.guideLoading.setText(R.string.environment_guide_loading)
                val (title, message) = when (result) {
                    ProvisioningResult.AlreadyDeviceOwner -> "Device Owner Already Active" to
                        "Wasted is already the Device Owner on this phone. Full factory reset is armed."
                    is ProvisioningResult.Provisioned -> "Device Owner Set" to result.message
                    is ProvisioningResult.Failed -> "Device Owner Setup Failed" to result.message
                }
                AlertDialog.Builder(ctx)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("OK", null)
                    .show()
                refreshProtectionUI()
            }
        }.start()
    }

    // ─── Shizuku launch helpers ───────────────────────────────────────────────

    private fun openShizukuGitHub() {
        val url = "https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0"
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun launchShizuku() {
        val intent = ctx.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        if (intent != null) startActivity(intent) else openShizukuGitHub()
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    /** Safely retrieve the app-wide ShizukuManager. Null if Application not initialized. */
    private fun shizuku(): ShizukuManager? = try {
        WastedApp.shizuku
    } catch (_: UninitializedPropertyAccessException) { null }

    private fun makeSecret() = UUID.randomUUID().toString()
}
