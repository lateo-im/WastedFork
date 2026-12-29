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
import android.widget.Toast
import android.view.View
import android.view.ViewGroup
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
import me.lucky.wasted.admin.privilege.RootAccess
import me.lucky.wasted.admin.wipe.DhizukuSetup
import me.lucky.wasted.admin.wipe.WipeStatusPresentation
import me.lucky.wasted.admin.wipe.WipeStatusRefresh
import me.lucky.wasted.admin.wipe.WipeSupportStatus
import me.lucky.wasted.settings.LocalSettingsApplier
import me.lucky.wasted.databinding.FragmentMainBinding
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
    private var protectionRefreshJob: Job? = null
    private var shownUnlockWarning: String? = null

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
        }
    }

    private fun setup() = binding.apply {
        homeHelp.setOnClickListener { showHomeHelp() }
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

    // ─── Protection level + Setup cards ──────────────────────────────────────

    /**
     * Refresh both cards.
     *
     * The protection card only matters while wiping is armed, but the setup card does not: it is
     * how the user gets Shizuku and Device Owner ready in the first place, and the Remote
     * Management screen sends them here. Hiding it until wipe is enabled would hide the very steps
     * the user was told to follow.
     */
    private fun refreshProtectionUI() {
        updateSetupCard()
        updatePrivilegeCard()
        if (!isAdded || view == null) return
        protectionRefreshJob?.cancel()
        protectionRefreshJob = wipeStatusRefresh.launchInto(viewLifecycleOwner.lifecycleScope) { result ->
            if (!isAdded || view == null) return@launchInto
            applyProtectionSnapshot(result.getOrNull())
        }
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

    // ─── Optional privilege backends (root / Dhizuku) ────────────────────────

    private fun updatePrivilegeCard() {
        val appContext = ctx.applicationContext
        Thread {
            val rootGranted = RootAccess.isGranted()
            val dhizukuStatus = DhizukuSetup.status(appContext)
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                binding.rootStatus.text = getString(
                    if (rootGranted) R.string.root_status_granted
                    else R.string.root_status_not_granted,
                )
                binding.rootAction.text = getString(
                    if (rootGranted) R.string.root_action_recheck
                    else R.string.root_action_grant,
                )
                binding.rootAction.isEnabled = true
                binding.rootAction.setOnClickListener { requestRootAccess() }

                binding.dhizukuStatus.text = when (dhizukuStatus) {
                    DhizukuSetup.Status.READY ->
                        getString(R.string.dhizuku_status_ready)
                    DhizukuSetup.Status.PERMISSION_MISSING ->
                        getString(R.string.dhizuku_status_permission)
                    else -> getString(R.string.dhizuku_status_unavailable)
                }
                binding.dhizukuAction.text = getString(
                    if (dhizukuStatus == DhizukuSetup.Status.PERMISSION_MISSING) {
                        R.string.dhizuku_action_grant
                    } else {
                        R.string.dhizuku_action_check
                    },
                )
                binding.dhizukuAction.isEnabled = true
                binding.dhizukuAction.setOnClickListener { handleDhizukuAction() }
            }
        }.start()
    }

    private fun requestRootAccess() {
        val appContext = ctx.applicationContext
        binding.rootAction.isEnabled = false
        Thread {
            val alreadyGranted = RootAccess.isGranted()
            val granted = alreadyGranted || RootAccess.requestRoot()
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                binding.rootAction.isEnabled = true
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
        val appContext = ctx.applicationContext
        binding.dhizukuAction.isEnabled = false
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
                                binding.dhizukuAction.isEnabled = true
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
                        binding.dhizukuAction.isEnabled = true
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
                        binding.dhizukuAction.isEnabled = true
                        refreshProtectionUI()
                        AlertDialog.Builder(ctx)
                            .setTitle("Dhizuku unavailable")
                            .setMessage(
                                "Install and activate Dhizuku as Device Owner, then grant " +
                                    "Wasted permission from this screen. Dhizuku requires " +
                                    "Android 8.0 or newer.",
                            )
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }.start()
    }

    /**
     * Show the correct setup step based on Shizuku state and Device Owner state.
     *
     * States (in order):
     *   DO active                → success banner, nothing more to do
     *   Shizuku not installed    → Step 1: install from Play Store
     *   Shizuku installed, off   → Step 2: start via Wireless Debugging
     *   Running, no permission   → Step 3: grant permission
     *   Running, shell pending   → "connecting…" placeholder
     *   Shell ready              → optional Device Owner button
     */
    private fun updateSetupCard() {
        val shizuku = shizuku() ?: run {
            binding.setupCard.visibility = View.GONE
            return
        }
        binding.setupCard.visibility = View.VISIBLE

        when {
            admin.isDeviceOwner() || admin.isOrgOwnedProfileOwner() -> {
                binding.setupTitle.text = "✓ Device Owner Active"
                binding.setupBody.text =
                    "Wasted is enrolled as Device Owner.\n" +
                    "A full factory reset will fire on trigger.\n\n" +
                    "Android blocks uninstalling Wasted while it owns this device. A factory reset is required to remove ownership."
                binding.setupAction.visibility = View.GONE
                binding.filesAccessDivider.visibility = View.GONE
                binding.filesAccessRow.visibility = View.GONE
            }

            !shizuku.isInstalled() -> {
                binding.setupTitle.text = "Step 1 — Install Shizuku"
                binding.setupBody.text =
                    "Shizuku lets Wasted clear all app data and TRIM flash storage " +
                    "before wiping — making deleted data forensically unrecoverable.\n\n" +
                    "Download Shizuku v13.6.0 from GitHub and install it.\n" +
                    "After installing, open it and follow its setup instructions."
                binding.setupAction.apply {
                    text = "Download Shizuku"
                    visibility = View.VISIBLE
                    setOnClickListener { openShizukuGitHub() }
                }
                showFilesAccessRowIfNeeded()
            }

            !shizuku.isRunning() -> {
                binding.setupTitle.text = "Step 2 — Start Shizuku"
                binding.setupBody.text =
                    "Shizuku is installed but not running.\n\n" +
                    "1. Enable Developer Options (if not already):\n" +
                    "   Settings → About Phone → tap Build Number 7 times\n\n" +
                    "2. Enable Wireless Debugging:\n" +
                    "   Settings → Developer Options → Wireless Debugging → On\n\n" +
                    "3. Open Shizuku → tap \"Start via Wireless Debugging\"\n" +
                    "   → follow the on-screen pairing steps\n\n" +
                    "No PC needed — a second Android phone running Termux works too."
                binding.setupAction.apply {
                    text = "Open Shizuku"
                    visibility = View.VISIBLE
                    setOnClickListener { launchShizuku() }
                }
                showFilesAccessRowIfNeeded()
            }

            !shizuku.hasPermission() -> {
                binding.setupTitle.text = "Step 3 — Grant Shizuku Permission"
                binding.setupBody.text =
                    "Shizuku is running! Wasted needs permission to use it.\n\n" +
                    "Tap Grant Permission — a dialog from Shizuku will appear.\n" +
                    "Tap Allow."
                binding.setupAction.apply {
                    text = "Grant Permission"
                    visibility = View.VISIBLE
                    setOnClickListener { shizuku.requestPermission() }
                }
                showFilesAccessRowIfNeeded()
            }

            !shizuku.isConnected() -> {
                binding.setupTitle.text = "Shizuku — Connecting…"
                binding.setupBody.text =
                    "Permission granted. The shell is connecting — usually takes 1–2 seconds.\n\n" +
                    "If this persists: open Shizuku, force-stop it, and restart it."
                binding.setupAction.visibility = View.GONE
                showFilesAccessRowIfNeeded()
            }

            else -> {
                binding.setupTitle.text = "🔒 Set up Device Owner"
                binding.setupBody.text =
                    "Shizuku is active — TRIM + app data clear is armed.\n\n" +
                    "For FULL factory-reset capability, make Wasted the Device Owner:\n\n" +
                    "✓ Full data destruction guaranteed\n" +
                    "✓ Most reliable wipe on Android 14+\n\n" +
                    "⚠️ THIS IS FINAL:\n" +
                    "While Wasted is Device Owner, Android blocks uninstalling it. You cannot remove ownership from Settings. The normal way to remove Wasted or its ownership is a factory reset.\n\n" +
                    "Prerequisites — BEFORE tapping the button:\n" +
                    "1. Settings → Accounts → remove every account\n" +
                    "2. Settings → Apps → open Gmail, Samsung Account, Google → remove accounts\n" +
                    "3. Reboot the phone\n" +
                    "4. Come back and tap 'Set up Device Owner'"
                binding.setupAction.apply {
                    text = "Set up Device Owner"
                    visibility = View.VISIBLE
                    setOnClickListener { showDeviceOwnerConfirmDialog() }
                }
                showFilesAccessRowIfNeeded()
            }
        }
    }

    private fun showFilesAccessRowIfNeeded() {
        val granted = admin.hasManageExternalStoragePermission()
        binding.filesAccessDivider.visibility = if (!granted) View.VISIBLE else View.GONE
        binding.filesAccessRow.visibility = if (!granted) View.VISIBLE else View.GONE
        if (!granted) {
            binding.filesAccessAction.setOnClickListener { requestFilesAccess() }
        }
    }

    // ─── Device Owner command flow ────────────────────────────────────────────

    private fun showDeviceOwnerConfirmDialog() {
        AlertDialog.Builder(ctx)
            .setTitle("⚠️ Make Wasted Device Owner — This Is Final")
            .setMessage(
                "⚠️ THIS IS FINAL FOR THIS PHONE.\n\n" +
                "While Wasted is Device Owner, Android blocks uninstalling it. You cannot remove Device Owner from Settings, and the app cannot be uninstalled. The only normal way to remove ownership or uninstall Wasted is a factory reset.\n\n" +
                "✓ This enables FULL data destruction capability.\n" +
                "✓ Wasted will format the device on trigger.\n\n" +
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
        val s = shizuku() ?: run {
            AlertDialog.Builder(ctx)
                .setTitle("Shizuku Not Ready")
                .setMessage("Shizuku shell is not connected yet. Wait a moment and try again.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        binding.setupBody.text = "Checking for hidden accounts…"
        Thread {
            val result = s.checkHiddenAccounts()
            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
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
        val appContext = ctx.applicationContext
        binding.setupAction.isEnabled = false
        binding.setupBody.text = "Setting up Device Owner via Shizuku…"

        Thread {
            val result = try {
                DeviceOwnerProvisioner.create(appContext).provision()
            } catch (e: Throwable) {
                ProvisioningResult.Failed(
                    ProvisioningResult.FailureReason.UNEXPECTED_ERROR,
                    e.message ?: "Unknown error.",
                )
            }

            val act = activity ?: return@Thread
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                binding.setupAction.isEnabled = true
                val (success, title, message) = when (result) {
                    ProvisioningResult.AlreadyDeviceOwner -> Triple(
                        true,
                        "✓ Device Owner Already Active",
                        "Wasted is already the Device Owner on this phone. Full factory reset is armed.",
                    )
                    is ProvisioningResult.Provisioned -> Triple(
                        true,
                        "✓ Device Owner Set",
                        result.message,
                    )
                    is ProvisioningResult.Failed -> Triple(
                        false,
                        "Device Owner Setup Failed",
                        result.message,
                    )
                }
                if (success) refreshProtectionUI()
                AlertDialog.Builder(ctx)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> if (success) refreshProtectionUI() }
                    .show()
                if (!success) updateSetupCard() // restore card text on failure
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