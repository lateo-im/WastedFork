package me.lucky.wasted.remote.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import me.lucky.wasted.Preferences
import me.lucky.wasted.R
import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils
import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.databinding.DialogRemoteConnectionBinding
import me.lucky.wasted.databinding.DialogRemoteFieldBinding
import me.lucky.wasted.databinding.FragmentRemoteManagementBinding
import me.lucky.wasted.remote.RemoteEngine
import me.lucky.wasted.remote.data.RemoteConfigStore
import me.lucky.wasted.remote.data.RemoteCredentialStore
import me.lucky.wasted.remote.data.RemoteDatabase
import me.lucky.wasted.remote.data.RemoteRuntime
import me.lucky.wasted.remote.domain.ClaimEnrollmentParams
import me.lucky.wasted.remote.domain.RemoteConfig
import me.lucky.wasted.remote.domain.RemoteConfigError
import me.lucky.wasted.remote.domain.RemoteConfigField
import me.lucky.wasted.remote.domain.RemoteConfigValidator
import me.lucky.wasted.remote.domain.RemoteError
import me.lucky.wasted.remote.domain.RemoteEvent
import me.lucky.wasted.remote.domain.RemoteEventBus
import me.lucky.wasted.remote.domain.RemoteException
import me.lucky.wasted.remote.domain.RemoteReasonText
import me.lucky.wasted.remote.domain.RemoteSyncStatus
import me.lucky.wasted.remote.domain.SyncOutcome
import me.lucky.wasted.trigger.shared.ForegroundService
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class RemoteManagementFragment : Fragment() {

    private lateinit var binding: FragmentRemoteManagementBinding
    private lateinit var prefs: Preferences
    private lateinit var configStore: RemoteConfigStore
    private lateinit var credentials: RemoteCredentialStore
    private lateinit var adminManager: DeviceAdminManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var defaultDashboardStatusColor = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentRemoteManagementBinding.inflate(inflater, container, false)
        defaultDashboardStatusColor = binding.dashboardStatus.currentTextColor
        prefs = Preferences.new(requireContext())
        configStore = RemoteConfigStore.new(requireContext())
        credentials = RemoteRuntime.repository(requireContext()).credentials
        adminManager = DeviceAdminManager(requireContext())
        init()
        setup()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    RemoteEventBus.events.collect { event ->
                        if (event.kind == RemoteEvent.Kind.DEBUG_MODE_CHANGED ||
                            event.kind == RemoteEvent.Kind.SETTINGS_CHANGED ||
                            event.kind == RemoteEvent.Kind.LOCK_APPLIED
                        ) {
                            refreshState()
                        }
                    }
                }
                launch {
                    RemoteSyncStatus.lastSyncAt.collect { refreshState() }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        scope.cancel()
    }

    private fun init() = with(binding) {
        deviceName.editText?.setText(Build.MODEL ?: "")
        refreshState()
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    private fun setup() = with(binding) {
        setupWizard.setOnClickListener {
            startActivity(Intent(requireContext(), RemoteSetupActivity::class.java))
        }
        editConnection.setOnClickListener { showEditConnectionDialog() }
        editDashboard.setOnClickListener { showEditDashboardDialog() }
        testConnection.setOnClickListener { testConnection() }
        testDashboard.setOnClickListener { testDashboard() }
        openSupabase.setOnClickListener { openUrl("https://supabase.com/dashboard") }
        openWebsite.setOnClickListener { openWebsite() }
        openDeviceOwnerSetup.setOnClickListener {
            (activity as? me.lucky.wasted.MainActivity)?.openHomeScreen()
        }
        enrollmentHelp.setOnClickListener { showEnrollmentHelp() }
        openDashboardFromEnrollment.setOnClickListener { openWebsite() }
        claimEnrollment.setOnClickListener { claimEnrollment() }
        manualSync.setOnClickListener { manualSync() }
        resetEnrollment.setOnClickListener { confirmResetEnrollment() }
        attachListeners()
    }

    private fun attachListeners() = with(binding) {
        enableRemote.setOnCheckedChangeListener { _, checked -> setRemoteEnabled(checked) }
        debugMode.setOnCheckedChangeListener { _, checked -> setDebugMode(checked) }
        notifications.setOnCheckedChangeListener { _, checked ->
            credentials.notificationsEnabled = checked
        }
    }

    private fun detachListeners() = with(binding) {
        enableRemote.setOnCheckedChangeListener(null)
        debugMode.setOnCheckedChangeListener(null)
        notifications.setOnCheckedChangeListener(null)
    }

    private fun refreshState() = with(binding) {
        detachListeners()
        val config = configStore.load()
        val draft = if (config == null) configStore.loadDraft() else null
        enableRemote.isChecked = configStore.remoteEnabled
        debugMode.isChecked = prefs.isDebugMode
        notifications.isChecked = credentials.notificationsEnabled
        enrollmentSection.visibility = if (configStore.remoteEnabled) View.VISIBLE else View.GONE
        val enrolled = credentials.enrolled
        enrollmentTitle.text = getString(
            if (enrolled) {
                R.string.remote_mgmt_device_enrolled_title
            } else {
                R.string.remote_mgmt_enroll_title
            },
        )
        enrollmentHint.text = getString(
            if (enrolled) {
                R.string.remote_mgmt_enroll_hint_enrolled
            } else {
                R.string.remote_mgmt_enroll_hint_not_enrolled
            },
        )
        deviceName.visibility = if (enrolled) View.GONE else View.VISIBLE
        enrollmentToken.visibility = if (enrolled) View.GONE else View.VISIBLE
        claimEnrollment.visibility = if (enrolled) View.GONE else View.VISIBLE
        enrollmentProgress.visibility = View.GONE
        openWebsite.isEnabled = !config?.websiteUrl.isNullOrBlank()
        openDashboardFromEnrollment.isEnabled = !config?.websiteUrl.isNullOrBlank()
        testDashboard.isEnabled = !config?.websiteUrl.isNullOrBlank()

        // The screen renders saved values only; editing happens in the dialogs.
        projectUrlValue.text = config?.projectUrl
            ?: draft?.projectUrl
            ?: getString(R.string.remote_mgmt_not_set)
        val key = config?.publishableKey ?: draft?.publishableKey
        publishableKeyValue.text = if (key.isNullOrBlank()) {
            getString(R.string.remote_mgmt_publishable_not_set)
        } else {
            getString(R.string.remote_mgmt_publishable_masked, maskKey(key))
        }
        websiteUrlValue.text = config?.websiteUrl?.takeIf { it.isNotBlank() }
            ?: getString(R.string.remote_mgmt_not_set)

        val message = buildString {
            if (config == null) {
                if (draft != null) {
                    append(getString(R.string.remote_mgmt_status_draft_saved))
                } else {
                    append(getString(R.string.remote_mgmt_status_not_setup))
                }
            } else {
                append(getString(R.string.remote_mgmt_status_connection_saved))
                if (!credentials.enrolled) {
                    append("\n")
                    append(getString(R.string.remote_mgmt_status_next_enable_claim))
                } else {
                    append("\n")
                    append(getString(R.string.remote_mgmt_status_enrolled))
                }
            }
            val lastSync = credentials.lastSyncAt
            if (lastSync > 0) {
                append("\n")
                append(getString(R.string.remote_mgmt_status_last_sync_prefix))
                append(java.text.DateFormat.getDateTimeInstance()
                    .format(java.util.Date(lastSync)))
            }
            if (configStore.remoteEnabled && credentials.enrolled) {
                append("\n")
                append(getString(R.string.remote_mgmt_status_active_while_unlocked))
            }
        }
        enrollmentStatus.text = message
        refreshDeviceOwnerHint()
        attachListeners()
    }

    private fun refreshDeviceOwnerHint() {
        lifecycleScope.launch {
            val hasFullResetBackend = withContext(Dispatchers.IO) {
                adminManager.getProtectionTier() == me.lucky.wasted.admin.wipe.WipeSupport.TIER_FULL_RESET
            }
            val needsFullResetHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            binding.deviceOwnerHint.visibility =
                if (needsFullResetHint && !hasFullResetBackend) View.VISIBLE else View.GONE
        }
    }

    /**
     * Editing happens in a dialog so the saved configuration is the single source of truth. The
     * screen itself only ever renders saved values, which is what keeps a stale URL from being
     * silently reused: there is no unsaved field to drift out of sync.
     */
    private fun showEditConnectionDialog() {
        val dialogBinding = DialogRemoteConnectionBinding.inflate(layoutInflater)
        val saved = configStore.load()
        val draft = if (saved == null) configStore.loadDraft() else null
        dialogBinding.projectUrl.editText?.setText(saved?.projectUrl ?: draft?.projectUrl.orEmpty())
        dialogBinding.publishableKey.editText?.setText(
            saved?.publishableKey ?: draft?.publishableKey.orEmpty(),
        )

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_supabase_connection_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ui_action_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val projectUrl = dialogBinding.projectUrl.editText?.text?.toString().orEmpty()
                val publishableKey = dialogBinding.publishableKey.editText?.text?.toString().orEmpty()
                dialogBinding.projectUrl.error = null
                dialogBinding.publishableKey.error = null

                val errors = RemoteConfigValidator.validateConnection(projectUrl, publishableKey)
                for (error in errors) {
                    when (error.field) {
                        RemoteConfigField.PROJECT_URL -> dialogBinding.projectUrl.error = error.message
                        RemoteConfigField.PUBLISHABLE_KEY ->
                            dialogBinding.publishableKey.error = error.message
                        RemoteConfigField.WEBSITE_URL -> Unit
                    }
                }
                if (errors.isNotEmpty()) return@setOnClickListener

                val existing = configStore.load()
                val changed = existing == null || existing.projectUrl.trim() != projectUrl.trim()
                val savedOk = if (existing != null) {
                    configStore.save(
                        RemoteConfig(projectUrl, publishableKey, existing.websiteUrl),
                    )
                } else {
                    configStore.saveDraft(projectUrl, publishableKey)
                }
                if (!savedOk) {
                    snackbar(getString(R.string.remote_mgmt_supabase_save_failed))
                    return@setOnClickListener
                }
                RemoteRuntime.reset()
                dialog.dismiss()
                snackbar(getString(R.string.remote_mgmt_supabase_saved))
                // A different project means the saved dashboard URL almost certainly belongs to
                // the previous one, so offer to clear it instead of quietly reusing it.
                if (changed && existing?.websiteUrl?.isNotBlank() == true) {
                    promptClearDashboardUrl()
                }
                // The stored anonymous session belongs to the previous project. Its user id does
                // not exist in the new database, so any claim would fail on the auth.users foreign
                // key. Drop the identity now and let the next sync create a fresh one.
                if (changed) {
                    credentials.clearSession()
                }
                refreshState()
            }
        }
        dialog.show()
    }

    private fun promptClearDashboardUrl() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_clear_url_title)
            .setMessage(R.string.remote_mgmt_clear_url_message)
            .setPositiveButton(R.string.remote_mgmt_clear_it) { _, _ ->
                configStore.clearWebsiteUrl()
                refreshState()
                snackbar(getString(R.string.remote_mgmt_dashboard_url_cleared))
            }
            .setNegativeButton(R.string.remote_mgmt_keep, null)
            .show()
    }

    private fun showEditDashboardDialog() {
        val dialogBinding = DialogRemoteFieldBinding.inflate(layoutInflater)
        val savedUrl = configStore.load()?.websiteUrl.orEmpty()
        dialogBinding.hint.text = getString(R.string.remote_mgmt_dashboard_hint)
        dialogBinding.field.hint = getString(R.string.ui_dashboard_url_label)
        dialogBinding.field.editText?.setText(savedUrl)
        dialogBinding.clear.setOnClickListener {
            dialogBinding.field.editText?.setText("")
        }
        dialogBinding.clear.visibility = if (savedUrl.isBlank()) View.GONE else View.VISIBLE

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ui_dashboard_url_label)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ui_action_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = dialogBinding.field.editText?.text?.toString().orEmpty().trim()
                dialogBinding.field.error = null
                // An empty field is a deliberate clear, not an invalid value.
                if (raw.isEmpty()) {
                    configStore.clearWebsiteUrl()
                    RemoteRuntime.reset()
                    dialog.dismiss()
                    snackbar(getString(R.string.remote_mgmt_dashboard_url_cleared))
                    refreshState()
                    return@setOnClickListener
                }
                val uri = runCatching { java.net.URI(raw) }.getOrNull()
                if (uri?.scheme != "https" || uri.host.isNullOrBlank()) {
                    dialogBinding.field.error =
                        getString(R.string.remote_mgmt_enter_valid_https)
                    return@setOnClickListener
                }
                val existing = configStore.load()
                val draft = if (existing == null) configStore.loadDraft() else null
                if (existing == null && draft == null) {
                    dialogBinding.field.error =
                        getString(R.string.remote_mgmt_save_supabase_first)
                    return@setOnClickListener
                }
                if (!configStore.saveWebsiteUrl(raw)) {
                    dialogBinding.field.error =
                        getString(R.string.remote_mgmt_dashboard_url_save_failed)
                    return@setOnClickListener
                }
                RemoteRuntime.reset()
                dialog.dismiss()
                snackbar(getString(R.string.remote_mgmt_dashboard_url_saved))
                refreshState()
            }
        }
        dialog.show()
    }

    private fun testConnection() {
        val saved = configStore.load()
        val draft = if (saved == null) configStore.loadDraft() else null
        val projectUrl = saved?.projectUrl ?: draft?.projectUrl
        val publishableKey = saved?.publishableKey ?: draft?.publishableKey
        if (projectUrl == null || publishableKey == null) {
            snackbar(getString(R.string.remote_mgmt_save_supabase_first))
            return
        }
        snackbar(getString(R.string.remote_mgmt_testing_supabase))
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val repository = RemoteRuntime.repository(requireContext())
                try {
                    Result.success(repository.testConnection(projectUrl, publishableKey))
                } catch (e: RemoteException) {
                    Result.failure(e)
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            result.fold(
                onSuccess = { anonymousEnabled ->
                    if (anonymousEnabled) {
                        snackbar(getString(R.string.remote_mgmt_test_ok))
                    } else {
                        showAnonymousSignInsDialog()
                    }
                },
                onFailure = { error ->
                    val reason = when (error) {
                        is RemoteException -> connectionErrorMessage(error.error)
                        else -> error.message
                            ?: getString(R.string.remote_mgmt_unknown_error)
                    }
                    snackbar(getString(R.string.remote_mgmt_connection_failed, reason))
                },
            )
        }
    }

    private fun showAnonymousSignInsDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_anon_off_title)
            .setMessage(R.string.remote_mgmt_anon_off_message)
            .setPositiveButton(R.string.remote_mgmt_open_auth_settings) { _, _ ->
                projectAuthUrl()?.let(::openUrl)
                    ?: snackbar(getString(R.string.remote_mgmt_save_valid_project_url))
            }
            .setNegativeButton(R.string.ui_not_now, null)
            .show()
    }

    private fun projectAuthUrl(): String? {
        val config = configStore.load() ?: return null
        val host = Uri.parse(config.projectUrl).host ?: return null
        if (!host.endsWith(".supabase.co")) return null
        val ref = host.removeSuffix(".supabase.co")
        return "https://supabase.com/dashboard/project/$ref/auth/providers"
    }

    private fun testDashboard() {
        val raw = configStore.load()?.websiteUrl?.trim().orEmpty()
        if (raw.isEmpty()) {
            setDashboardTestVisual(false)
            binding.dashboardStatus.text =
                getString(R.string.remote_mgmt_dashboard_set_url_first)
            return
        }
        val uri = runCatching { java.net.URI(raw) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank()) {
            setDashboardTestVisual(false)
            binding.dashboardStatus.text = getString(R.string.remote_mgmt_enter_valid_https)
            return
        }
        setDashboardTestVisual(false)
        binding.dashboardStatus.text = getString(R.string.remote_mgmt_checking)
        scope.launch {
            val code = withContext(Dispatchers.IO) {
                runCatching {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .build()
                    client.newCall(Request.Builder().url(raw).get().build())
                        .execute()
                        .use { it.code }
                }.getOrNull()
            }
            when {
                code == null -> {
                    setDashboardTestVisual(false)
                    binding.dashboardStatus.text =
                        getString(R.string.remote_mgmt_dashboard_unreachable)
                }
                code in 200..299 -> {
                    setDashboardTestVisual(true)
                    binding.dashboardStatus.text =
                        getString(R.string.remote_mgmt_dashboard_reachable, code)
                }
                code == 401 || code == 403 -> {
                    setDashboardTestVisual(false)
                    binding.dashboardStatus.text = getString(
                        R.string.remote_mgmt_dashboard_forbidden,
                        code,
                    )
                }
                code == 404 -> {
                    setDashboardTestVisual(false)
                    binding.dashboardStatus.text =
                        getString(R.string.remote_mgmt_dashboard_404)
                }
                else -> {
                    setDashboardTestVisual(false)
                    binding.dashboardStatus.text =
                        getString(R.string.remote_mgmt_dashboard_http, code)
                }
            }
        }
    }

    private fun setDashboardTestVisual(success: Boolean) {
        val green = ContextCompat.getColor(requireContext(), R.color.green_500)
        binding.dashboardStatus.setTextColor(
            if (success) green else defaultDashboardStatusColor,
        )
    }

    /** Keys identify a project rather than acting as a secret, but the full value is just noise. */
    private fun maskKey(key: String): String =
        if (key.length <= 16) key else "${key.take(12)}…${key.takeLast(4)}"

    private fun connectionErrorMessage(error: RemoteError): String = when (error) {
        RemoteError.Network -> getString(R.string.remote_mgmt_conn_network)
        is RemoteError.RateLimited ->
            getString(R.string.remote_mgmt_conn_rate_limited)
        is RemoteError.Server ->
            getString(R.string.remote_mgmt_conn_server, error.statusCode)
        RemoteError.Authentication ->
            getString(R.string.remote_mgmt_conn_auth)
        RemoteError.RlsDenied ->
            getString(R.string.remote_mgmt_conn_rls)
        RemoteError.Conflict ->
            getString(R.string.remote_mgmt_conn_conflict)
        RemoteError.Validation ->
            getString(R.string.remote_mgmt_conn_validation)
        RemoteError.BackendUnavailable ->
            getString(R.string.remote_mgmt_conn_backend_unavailable)
        is RemoteError.Unknown ->
            getString(R.string.remote_mgmt_conn_unexpected)
    }

    private fun showEnrollmentHelp() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_enrollment_help_title)
            .setMessage(R.string.remote_mgmt_enrollment_help_message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun openWebsite() {
        val url = configStore.load()?.websiteUrl
        if (url.isNullOrBlank()) {
            snackbar(getString(R.string.remote_mgmt_host_dashboard_first))
            return
        }
        openUrl(url)
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            snackbar(getString(R.string.ui_no_browser))
        }
    }

    private fun setRemoteEnabled(enabled: Boolean) {
        if (enabled) {
            if (!configStore.isConfigured) {
                detachListeners()
                binding.enableRemote.isChecked = false
                attachListeners()
                snackbar(getString(R.string.remote_mgmt_save_all_first))
                return
            }
            // First enablement locally forces Debug Mode ON before enrollment.
            if (!persistDebugMode(true)) {
                detachListeners()
                binding.enableRemote.isChecked = false
                attachListeners()
                snackbar(getString(R.string.remote_mgmt_debug_persist_enable_failed))
                return
            }
        }
        // Keep the device's encrypted auth session while sync is disabled. Reset enrollment is
        // the explicit action that removes the device identity.
        configStore.remoteEnabled = enabled
        Utils(requireContext()).updateForegroundRequiredEnabled()
        refreshState()
    }

    private fun setDebugMode(enabled: Boolean) {
        if (enabled) {
            if (!persistDebugMode(true)) {
                snackbar(getString(R.string.remote_mgmt_debug_persist_failed))
            }
            refreshState()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_debug_off_title)
            .setMessage(R.string.remote_mgmt_debug_off_message)
            .setPositiveButton(R.string.remote_mgmt_turn_off) { _, _ ->
                if (!persistDebugMode(false)) {
                    snackbar(getString(R.string.remote_mgmt_debug_persist_failed))
                }
                refreshState()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                refreshState()
            }
            .setCancelable(false)
            .show()
    }

    private fun persistDebugMode(enabled: Boolean): Boolean =
        runCatching { prefs.isDebugMode = enabled }.isSuccess

    private fun claimEnrollment() {
        if (!configStore.remoteEnabled) {
            snackbar(getString(R.string.remote_mgmt_enable_remote_first))
            return
        }
        if (credentials.enrolled) {
            snackbar(getString(R.string.remote_mgmt_already_enrolled))
            return
        }
        val token = binding.enrollmentToken.editText?.text?.toString()?.trim().orEmpty()
        if (token.length != 64 || token.any { it !in "0123456789abcdef" }) {
            binding.enrollmentToken.error =
                getString(R.string.remote_mgmt_token_invalid)
            return
        }
        binding.enrollmentToken.error = null
        val deviceName = binding.deviceName.editText?.text?.toString()?.trim()
            .orEmpty()
            .ifBlank { Build.MODEL ?: getString(R.string.remote_mgmt_android_device) }
            .take(80)
        binding.enrollmentProgress.visibility = View.VISIBLE
        binding.claimEnrollment.isEnabled = false
        snackbar(getString(R.string.remote_mgmt_claiming_enrollment))
        val appContext = requireContext().applicationContext
        scope.launch {
            val wasEnrolled = credentials.enrolled
            val message = withContext(Dispatchers.IO) {
                val repository = RemoteRuntime.repository(appContext)
                try {
                    repository.ensureAnonymousSession()
                    val device = repository.claimEnrollment(
                        ClaimEnrollmentParams(
                            token = token,
                            installationId = credentials.installationId,
                            deviceName = deviceName,
                            lockTimerMinutes = prefs.triggerLockCount,
                            usbTriggerEnabled = prefs.triggers.and(Trigger.USB.value) != 0,
                            lockTriggerEnabled = prefs.triggers.and(Trigger.LOCK.value) != 0,
                        ),
                    )
                    credentials.deviceId = device.id
                    credentials.accountId = device.accountId
                    credentials.enrolled = true
                    credentials.appliedGlobalSettingsRevision = 0
                    credentials.appliedDeviceSettingsRevision = 0
                    appContext.getString(R.string.remote_mgmt_enrolled_as, device.name)
                } catch (e: Exception) {
                    appContext.getString(
                        R.string.remote_mgmt_enrollment_failed,
                        enrollmentFailureReason(e, appContext),
                    )
                }
            }
            binding.enrollmentProgress.visibility = View.GONE
            binding.claimEnrollment.isEnabled = true
            if (!wasEnrolled && credentials.enrolled) {
                binding.enrollmentToken.editText?.setText("")
                ForegroundService.restartRemote(requireContext())
            }
            snackbar(message)
            refreshState()
        }
    }

    /**
     * Turns an enrollment failure into the next action. The sanitized reason alone ("request
     * rejected") does not tell the owner whether to make a new token, reset the device, or retry.
     */
    private fun enrollmentFailureReason(e: Exception, ctx: Context): String {
        val error = (e as? RemoteException)?.error
        return when (error) {
            is RemoteError.Conflict ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_conflict)
            RemoteError.Authentication ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_auth)
            RemoteError.RlsDenied ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_rls)
            RemoteError.Validation ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_validation)
            RemoteError.BackendUnavailable ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_backend)
            is RemoteError.RateLimited ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_rate_limited)
            RemoteError.Network ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_network)
            is RemoteError.Server ->
                ctx.getString(R.string.remote_mgmt_enroll_reason_server)
            else -> e.message
                ?: ctx.getString(R.string.remote_mgmt_enroll_reason_unexpected)
        }
    }

    private fun manualSync() {
        if (!configStore.canStartRemoteWork() || !credentials.enrolled) {
            snackbar(getString(R.string.remote_mgmt_enable_remote_and_enroll_first))
            return
        }
        snackbar(getString(R.string.remote_mgmt_syncing))
        val ctx = requireContext()
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                val engine = RemoteEngine.create(ctx)
                if (engine == null) {
                    ctx.getString(R.string.remote_mgmt_remote_unavailable)
                } else {
                    try {
                        when (val outcome = engine.runSync()) {
                            is SyncOutcome.Success ->
                                ctx.getString(R.string.remote_mgmt_sync_complete)
                            is SyncOutcome.Failed -> if (
                                outcome.reason == "access denied" ||
                                outcome.reason == "authentication failed"
                            ) {
                                ctx.getString(
                                    R.string.remote_mgmt_sync_session_restore_failed,
                                )
                            } else {
                                ctx.getString(
                                    R.string.remote_mgmt_sync_failed_reason,
                                    RemoteReasonText.of(outcome.reason),
                                )
                            }
                            SyncOutcome.NotConfigured ->
                                ctx.getString(R.string.remote_mgmt_not_configured)
                            SyncOutcome.NotEnrolled ->
                                ctx.getString(R.string.remote_mgmt_not_enrolled)
                            SyncOutcome.Coalesced ->
                                ctx.getString(R.string.remote_mgmt_sync_already_running)
                        }
                    } catch (e: Exception) {
                        ctx.getString(
                            R.string.remote_mgmt_sync_failed_reason,
                            e.message.orEmpty(),
                        )
                    } finally {
                        engine.close()
                    }
                }
            }
            snackbar(message)
            refreshState()
        }
    }

    private fun confirmResetEnrollment() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remote_mgmt_reset_enrollment_title)
            .setMessage(R.string.remote_mgmt_reset_enrollment_message)
            .setPositiveButton(R.string.ui_action_reset) { _, _ ->
                credentials.clearSession()
                credentials.rotateInstallationId()
                configStore.remoteEnabled = false
                RemoteRuntime.reset()
                RemoteDatabase.clear(requireContext())
                Utils(requireContext()).updateForegroundRequiredEnabled()
                snackbar(getString(R.string.remote_mgmt_enrollment_reset_done))
                refreshState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun snackbar(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }
}
