package org.qosp.notes.ui.sync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.SyncSettingsIo
import org.qosp.notes.data.sync.fs.toFriendlyString
import org.qosp.notes.databinding.FragmentSyncSectionBinding
import org.qosp.notes.preferences.AppPreferences
import org.qosp.notes.preferences.BackgroundSync
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.NewNotesSyncable
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncMode
import org.qosp.notes.preferences.SyncPaused
import org.qosp.notes.preferences.TrustSelfSignedCertificate
import org.qosp.notes.preferences.WebDavTrustMode
import org.qosp.notes.ui.common.BaseFragment
import org.qosp.notes.ui.settings.SettingsViewModel
import org.qosp.notes.ui.settings.showPreferenceDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudAccountDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudServerDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudViewModel
import org.qosp.notes.ui.sync.smb.SmbEndpointDialog
import org.qosp.notes.ui.sync.smb.SmbViewModel
import org.qosp.notes.ui.sync.webdav.WebDavEndpointDialog
import org.qosp.notes.ui.sync.webdav.WebDavPinnedCertDialog
import org.qosp.notes.ui.sync.webdav.WebDavRemotePathDialog
import org.qosp.notes.ui.sync.webdav.WebDavViewModel
import org.qosp.notes.ui.sync.hub.SyncHubTokenDialog
import org.qosp.notes.ui.sync.hub.SyncHubUrlDialog
import org.qosp.notes.ui.sync.hub.SyncHubViewModel
import org.qosp.notes.ui.utils.ConnectionManager
import org.qosp.notes.ui.utils.StorageLocationContract
import org.qosp.notes.ui.utils.collect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.qosp.notes.ui.compose.SyncSectionScreen
import org.qosp.notes.ui.theme.QuillpadTheme
import org.qosp.notes.ui.utils.viewBinding

/** Sync section embedded at the bottom of the Settings page. */
class SyncSettingsFragment : BaseFragment(R.layout.fragment_sync_section) {
    private val binding by viewBinding(FragmentSyncSectionBinding::bind)
    private val model: SettingsViewModel by activityViewModel()
    private val nextcloudModel: NextcloudViewModel by activityViewModel()
    private val webDavModel: WebDavViewModel by activityViewModel()
    private val smbModel: SmbViewModel by activityViewModel()
    private val syncHubModel: SyncHubViewModel by activityViewModel()

    private var appPreferences = AppPreferences()
    private var nextcloudUrl = ""
    private var storageLocation: android.net.Uri? = null
    private var webDavHomeUrl = ""
    private var webDavAwayUrl = ""
    private var webDavDetectionHost = ""
    private var webDavRemotePath = ""
    private var webDavPinnedCert = ""
    private var webDavUsername = ""
    private var syncHubBaseUrl = ""
    private var smbHomeUrl = ""
    private var smbAwayUrl = ""
    private var smbDetectionHost = ""
    private var smbUsername = ""
    private var syncSsids = ""

    override val hasMenu = false

    /** The host Settings page owns the app bar; this section only fills its body. */
    override fun setupToolbar() = Unit

    private val ssidPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { openSsidDialog() }

    private fun openSsidDialog() {
        SyncSsidDialog.build(syncSsids).show(childFragmentManager, null)
    }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) doExport(uri)
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) doImport(uri)
        }

    private fun hasLocationPermission(): Boolean = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    private fun doExport(uri: android.net.Uri) {
        lifecycleScope.launch {
            try {
                val strings = SyncSettingsIo.exportableStringKeys.associateWith { key ->
                    model.getEncryptedString(key).first()
                }
                val prefs = model.appPreferences.first()
                val enums = mapOf(
                    "cloud_service" to prefs.cloudService.name,
                    "sync_mode" to prefs.syncMode.name,
                    "background_sync" to prefs.backgroundSync.name,
                    "sync_paused" to prefs.syncPaused.name,
                    "new_notes_syncable" to prefs.newNotesSyncable.name,
                    "webdav_trust_mode" to prefs.webDavTrustMode.name,
                    "trust_self_signed_certificate" to prefs.trustSelfSignedCertificate.name,
                )
                val json = SyncSettingsIo.export(strings, enums)
                requireContext().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray())
                } ?: throw IllegalStateException("Cannot open file")
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.message_sync_import_failed, e.message ?: "?"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun doImport(uri: android.net.Uri) {
        lifecycleScope.launch {
            try {
                val json = requireContext().contentResolver.openInputStream(uri)?.use { ins ->
                    ins.bufferedReader().readText()
                } ?: throw IllegalStateException("Cannot open file")
                val data = SyncSettingsIo.parse(json)
                model.putEncryptedStrings(*data.strings.map { (k, v) -> k to v }.toTypedArray())
                data.enums.forEach { (k, v) -> applyImportedEnum(k, v) }
                Toast.makeText(
                    requireContext(),
                    getString(R.string.message_sync_imported, data.strings.size + data.enums.size),
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.message_sync_import_failed, e.message ?: "?"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private suspend fun applyImportedEnum(key: String, value: String) {
        try {
            when (key) {
                "cloud_service" -> model.setPreferenceSuspending(CloudService.valueOf(value))
                "sync_mode" -> model.setPreferenceSuspending(SyncMode.valueOf(value))
                "background_sync" -> model.setPreferenceSuspending(BackgroundSync.valueOf(value))
                "sync_paused" -> model.setPreferenceSuspending(SyncPaused.valueOf(value))
                "new_notes_syncable" -> model.setPreferenceSuspending(NewNotesSyncable.valueOf(value))
                "webdav_trust_mode" -> model.setPreferenceSuspending(WebDavTrustMode.valueOf(value))
                "trust_self_signed_certificate" ->
                    model.setPreferenceSuspending(TrustSelfSignedCertificate.valueOf(value))
            }
        } catch (_: IllegalArgumentException) {
        }
    }

    private val locationListener = registerForActivityResult(StorageLocationContract) { uri ->
        uri?.let {
            val previousLocation = storageLocation?.toString() ?: ""
            val newLocation = it.toString()
            model.setEncryptedString(PreferenceRepository.STORAGE_LOCATION, newLocation)
            model.removeFileStorageIdMappingsIfNeeded(newLocation, previousLocation)
            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context?.contentResolver?.takePersistableUriPermission(it, takeFlags)
            model.testStorage()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        installComposeBody()
    }

    private fun installComposeBody() {
        val composeView = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                QuillpadTheme {
                    val prefs by model.appPreferences.collectAsState(initial = appPreferences)
                    val nextcloudUrlState by model.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).collectAsState(initial = "")
                    val loggedIn by model.loggedInUsername.collectAsState(initial = null)
                    val storageRaw by model.getEncryptedString(PreferenceRepository.STORAGE_LOCATION).collectAsState(initial = "")
                    val webdavHome by webDavModel.homeUrl.collectAsState(initial = "")
                    val webdavAway by webDavModel.awayUrl.collectAsState(initial = "")
                    val webdavDetect by webDavModel.detectionHost.collectAsState(initial = "")
                    val webdavUser by webDavModel.username.collectAsState(initial = "")
                    val webdavPass by webDavModel.password.collectAsState(initial = "")
                    val webdavPath by webDavModel.remotePath.collectAsState(initial = "")
                    val webdavPin by webDavModel.pinnedCert.collectAsState(initial = "")
                    val smbHome by smbModel.homeUrl.collectAsState(initial = "")
                    val smbAway by smbModel.awayUrl.collectAsState(initial = "")
                    val smbDetect by smbModel.detectionHost.collectAsState(initial = "")
                    val smbUser by smbModel.username.collectAsState(initial = "")
                    val smbPass by smbModel.password.collectAsState(initial = "")
                    val hubUrl by syncHubModel.baseUrl.collectAsState(initial = "")
                    val hubToken by syncHubModel.token.collectAsState(initial = "")
                    val ssidsRaw by model.getEncryptedString(PreferenceRepository.SYNC_WIFI_SSIDS).collectAsState(initial = "")

                    fun urlPair(home: String, away: String, detect: String, setRes: Int, awayRes: Int): String {
                        val homeText = home.ifBlank { getString(setRes) }
                        val awayText = if (away.isNotBlank() || detect.isNotBlank()) {
                            " \u00b7 " + away.ifBlank { getString(awayRes) }
                        } else {
                            ""
                        }
                        return homeText + awayText
                    }

                    SyncSectionScreen(
                        prefs = prefs,
                        onProvider = { pickProvider() },
                        onPauseToggle = {
                            val next = if (prefs.syncPaused == SyncPaused.YES) SyncPaused.NO else SyncPaused.YES
                            model.setPreference(next)
                        },
                        onSyncMode = { pickSyncMode() },
                        onSyncSsids = { requestSsids() },
                        onSyncTimeout = { pickSyncTimeout() },
                        onBackgroundSync = { pickBackgroundSync() },
                        onNotesSyncable = { pickNotesSyncable() },
                        onSyncExport = { exportLauncher.launch("quillpad-sync-settings.json") },
                        onSyncImport = { importLauncher.launch(arrayOf("application/json")) },
                        nextcloudServerSubText = nextcloudUrlState.ifEmpty { getString(R.string.preferences_nextcloud_set_server_url) },
                        nextcloudAccountSubText = loggedIn?.let {
                            getString(R.string.indicator_nextcloud_currently_logged_in_as, it)
                        } ?: getString(R.string.preferences_nextcloud_set_your_credentials),
                        onNextcloudServer = { NextcloudServerDialog.build(nextcloudUrlState).show(childFragmentManager, null) },
                        onNextcloudAccount = { NextcloudAccountDialog().show(childFragmentManager, null) },
                        onNextcloudTest = { startTest("nextcloud", R.string.preferences_test_connection) { nextcloudModel.testConnection() } },
                        onNextcloudClear = { model.clearNextcloudCredentials() },
                        onTrustSelfSigned = { pickTrustSelfSigned() },
                        storageLocationSubText = storageLocationText(storageRaw),
                        onStorageLocation = { locationListener.launch(null) },
                        onStorageTest = { startTest("storage", R.string.preferences_test_connection) { model.testStorage() } },
                        webdavUrlSubText = urlPair(webdavHome, webdavAway, webdavDetect, R.string.preferences_webdav_set_url, R.string.preferences_webdav_set_url_away),
                        webdavUsernameSubText = webdavUser.ifEmpty { getString(R.string.preferences_webdav_set_username) },
                        webdavPasswordSubText = if (webdavPass.isNotEmpty()) getString(R.string.preferences_webdav_password_is_set) else getString(R.string.preferences_webdav_set_password),
                        webdavRemotePathSubText = webdavPath.ifEmpty { getString(R.string.preferences_webdav_set_remote_path) },
                        onWebdavUrl = { WebDavEndpointDialog.build(webdavHome, webdavAway, webdavDetect).show(childFragmentManager, null) },
                        onWebdavUsername = {
                            TextValueDialog.build(KEY_WEBDAV_USERNAME, R.string.preferences_webdav_username, R.string.hint_username, initialValue = webdavUser)
                                .show(childFragmentManager, null)
                        },
                        onWebdavPassword = {
                            TextValueDialog.build(KEY_WEBDAV_PASSWORD, R.string.preferences_webdav_password, R.string.hint_password, isPassword = true, trimValue = false)
                                .show(childFragmentManager, null)
                        },
                        onWebdavRemotePath = { WebDavRemotePathDialog.build(webdavPath).show(childFragmentManager, null) },
                        onWebdavTrustMode = { pickWebdavTrustMode() },
                        onWebdavPinnedCert = { WebDavPinnedCertDialog.build(webdavPin).show(childFragmentManager, null) },
                        onWebdavTest = { startTest("webdav", R.string.preferences_test_connection) { webDavModel.testConnection() } },
                        onWebdavClear = { webDavModel.clearCredentials() },
                        smbUrlSubText = urlPair(smbHome, smbAway, smbDetect, R.string.preferences_smb_set_url, R.string.preferences_smb_set_url_away),
                        smbUsernameSubText = smbUser.ifEmpty { getString(R.string.preferences_smb_set_username) },
                        smbPasswordSubText = if (smbPass.isNotEmpty()) getString(R.string.preferences_smb_password_is_set) else getString(R.string.preferences_smb_set_password),
                        onSmbUrl = { SmbEndpointDialog.build(smbHome, smbAway, smbDetect).show(childFragmentManager, null) },
                        onSmbUsername = {
                            TextValueDialog.build(KEY_SMB_USERNAME, R.string.preferences_smb_username, R.string.hint_username, initialValue = smbUser)
                                .show(childFragmentManager, null)
                        },
                        onSmbPassword = {
                            TextValueDialog.build(KEY_SMB_PASSWORD, R.string.preferences_smb_password, R.string.hint_password, isPassword = true, trimValue = false)
                                .show(childFragmentManager, null)
                        },
                        onSmbTest = { startTest("smb", R.string.preferences_test_connection) { smbModel.testConnection() } },
                        onSmbClear = { smbModel.clear() },
                        syncHubUrlSubText = hubUrl.ifEmpty { getString(R.string.preferences_sync_hub_set_url) },
                        syncHubTokenSubText = if (hubToken.isNotEmpty()) getString(R.string.preferences_sync_hub_token_is_set) else getString(R.string.preferences_sync_hub_set_token),
                        onSyncHubUrl = { SyncHubUrlDialog.build(hubUrl).show(childFragmentManager, null) },
                        onSyncHubToken = { SyncHubTokenDialog().show(childFragmentManager, null) },
                        onSyncHubTest = { startTest("sync_hub", R.string.preferences_test_connection) { syncHubModel.testConnection() } },
                    )
                }
            }
        }
        binding.composeContainer.removeAllViews()
        binding.composeContainer.addView(composeView)
        observeTestStates()
        observeCredentialResults()
    }

    private fun storageLocationText(raw: String): String {
        if (raw.isBlank()) return getString(R.string.preferences_file_storage_select)
        val uri = raw.toUri()
        return context?.let { uri.toFriendlyString(it) } ?: getString(R.string.preferences_file_storage_select)
    }

    private fun requestSsids() {
        if (hasLocationPermission()) {
            openSsidDialog()
        } else {
            ssidPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun observeTestStates() {
        nextcloudModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("nextcloud", it) }
        model.storageTestState.collect(viewLifecycleOwner) { showTestDialogIfOpen("storage", it) }
        webDavModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("webdav", it) }
        smbModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("smb", it) }
        syncHubModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("sync_hub", it) }
    }

    private fun observeCredentialResults() {
        childFragmentManager.setFragmentResultListener(KEY_WEBDAV_USERNAME, viewLifecycleOwner) { _, bundle ->
            webDavModel.setUsername(bundle.getString(TextValueDialog.RESULT_VALUE).orEmpty())
        }
        childFragmentManager.setFragmentResultListener(KEY_WEBDAV_PASSWORD, viewLifecycleOwner) { _, bundle ->
            webDavModel.setPassword(bundle.getString(TextValueDialog.RESULT_VALUE).orEmpty())
        }
        childFragmentManager.setFragmentResultListener(KEY_SMB_USERNAME, viewLifecycleOwner) { _, bundle ->
            smbModel.setUsername(bundle.getString(TextValueDialog.RESULT_VALUE).orEmpty())
        }
        childFragmentManager.setFragmentResultListener(KEY_SMB_PASSWORD, viewLifecycleOwner) { _, bundle ->
            smbModel.setPassword(bundle.getString(TextValueDialog.RESULT_VALUE).orEmpty())
        }
    }

    private fun pickProvider() {
        val items = CloudService.entries.map {
            val name = getString(it.nameResource)
            if (it in EXPERIMENTAL_SERVICES) "$name ($EXPERIMENTAL_SUFFIX)" else name
        }.toTypedArray()
        showPreferenceDialog(R.string.preferences_cloud_service, appPreferences.cloudService, items = items) { selected ->
            model.setPreference(selected)
        }
    }

    private fun pickSyncMode() = showPreferenceDialog(R.string.preferences_sync_when_on, appPreferences.syncMode) { model.setPreference(it) }
    private fun pickSyncTimeout() = showPreferenceDialog(R.string.preferences_sync_timeout, appPreferences.syncTimeout) { model.setPreference(it) }
    private fun pickBackgroundSync() = showPreferenceDialog(R.string.preferences_background_sync, appPreferences.backgroundSync) { model.setPreference(it) }
    private fun pickNotesSyncable() = showPreferenceDialog(R.string.preferences_new_notes_synchronizable, appPreferences.newNotesSyncable) { model.setPreference(it) }
    private fun pickTrustSelfSigned() = showPreferenceDialog(R.string.preferences_trust_self_signed_certificate, appPreferences.trustSelfSignedCertificate) { model.setPreference(it) }
    private fun pickWebdavTrustMode() = showPreferenceDialog(R.string.preferences_webdav_trust_mode, appPreferences.webDavTrustMode) { model.setPreference(it) }

    private fun showTestDialogIfOpen(tag: String, state: AvailabilityStatus?) {
        val fm = childFragmentManager
        val dialog = fm.findFragmentByTag("test_$tag") as? ConnectionTestDialog ?: return
        if (state == null) dialog.showTesting() else dialog.showResult(state)
    }

    private fun startTest(tag: String, titleRes: Int, probe: () -> Unit) {
        ConnectionTestDialog.show(
            childFragmentManager,
            "test_$tag",
            getString(titleRes)
        ).showTesting()
        probe()
    }

    companion object {
        /** Providers kept for compatibility but not fully proven: shown with a warning. */
        private val EXPERIMENTAL_SERVICES = setOf(CloudService.WEBDAV, CloudService.SMB)
        private const val EXPERIMENTAL_SUFFIX = "sperimentale"
        private const val KEY_WEBDAV_USERNAME = "webdav_username"
        private const val KEY_WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_SMB_USERNAME = "smb_username"
        private const val KEY_SMB_PASSWORD = "smb_password"
    }
}
