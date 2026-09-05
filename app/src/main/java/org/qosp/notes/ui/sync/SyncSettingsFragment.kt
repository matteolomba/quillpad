package org.qosp.notes.ui.sync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.qosp.notes.R
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.SyncSettingsIo
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.data.sync.fs.toFriendlyString
import org.qosp.notes.databinding.FragmentSyncSettingsBinding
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
import org.qosp.notes.ui.sync.smb.SmbDetectionHostDialog
import org.qosp.notes.ui.sync.smb.SmbUrlAwayDialog
import org.qosp.notes.ui.sync.smb.SmbUrlHomeDialog
import org.qosp.notes.ui.sync.smb.SmbPasswordDialog
import org.qosp.notes.ui.sync.smb.SmbUsernameDialog
import org.qosp.notes.ui.sync.smb.SmbViewModel
import org.qosp.notes.ui.sync.webdav.WebDavDetectionHostDialog
import org.qosp.notes.ui.sync.webdav.WebDavFullUrlDialog
import org.qosp.notes.ui.sync.webdav.WebDavPasswordDialog
import org.qosp.notes.ui.sync.webdav.WebDavPinnedCertDialog
import org.qosp.notes.ui.sync.webdav.WebDavRemotePathDialog
import org.qosp.notes.ui.sync.webdav.WebDavUrlAwayDialog
import org.qosp.notes.ui.sync.webdav.WebDavUrlHomeDialog
import org.qosp.notes.ui.sync.webdav.WebDavUsernameDialog
import org.qosp.notes.ui.sync.webdav.WebDavViewModel
import org.qosp.notes.ui.utils.StorageLocationContract
import org.qosp.notes.ui.utils.collect
import org.qosp.notes.ui.utils.liftAppBarOnScroll
import org.qosp.notes.ui.utils.viewBinding
class SyncSettingsFragment : BaseFragment(R.layout.fragment_sync_settings) {
    private val binding by viewBinding(FragmentSyncSettingsBinding::bind)
    private val model: SettingsViewModel by activityViewModel()
    private val nextcloudModel: NextcloudViewModel by viewModel()
    private val webDavModel: WebDavViewModel by viewModel()
    private val smbModel: SmbViewModel by viewModel()
    private val statusTracker by inject<SyncStatusTracker>()
    override val hasMenu = false
    override val toolbar: Toolbar
        get() = binding.layoutAppBar.toolbar
    override val toolbarTitle: String
        get() = getString(R.string.preferences_header_syncing)

    private var appPreferences = AppPreferences()
    private var nextcloudUrl = ""
    private var storageLocation: Uri? = null
    private var webDavHomeUrl = ""
    private var webDavAwayUrl = ""
    private var webDavDetectionHost = ""
    private var webDavRemotePath = ""
    private var webDavPinnedCert = ""
    private var webDavUsername = ""
    private var smbHomeUrl = ""
    private var smbAwayUrl = ""
    private var smbDetectionHost = ""
    private var smbUsername = ""
    private var syncSsids = ""
    private var lastNextcloudTest: AvailabilityStatus? = null
    private var lastStorageTest: AvailabilityStatus? = null
    private var lastWebDavTest: AvailabilityStatus? = null
    private var lastSmbTest: AvailabilityStatus? = null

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

    private fun doExport(uri: Uri) {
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

    private fun doImport(uri: Uri) {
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
            // Unknown enum value from another app version: skip, keep current.
        }
    }
    private val locationListener = registerForActivityResult(StorageLocationContract) { uri ->
        uri?.let {
            // Get the previous location before setting the new one
            val previousLocation = storageLocation?.toString() ?: ""
            val newLocation = it.toString()
            // Set the new location
            model.setEncryptedString(PreferenceRepository.STORAGE_LOCATION, newLocation)
            Log.i(TAG, "Storing location: $it")

            // Remove IdMappings if needed
            model.removeFileStorageIdMappingsIfNeeded(newLocation, previousLocation)

            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context?.contentResolver?.takePersistableUriPermission(it, takeFlags)
            model.testStorage()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.scrollView.liftAppBarOnScroll(
            binding.layoutAppBar.appBar,
            requireContext().resources.getDimension(R.dimen.app_bar_elevation)
        )
        setupPreferenceObservers()
        setupSyncServiceListener()
        setupSyncModeListener()
        setupSyncSsidsListener()
        setupSyncPausedListener()
        setupSyncTimeoutListener()
        setupBackgroundSyncListener()
        setupNewNotesSyncableListener()
        setupSyncExportListener()
        setupSyncImportListener()
        setupNextcloudServerListener()
        setupNextcloudAccountListener()
        setupNextcloudTestListener()
        setupClearNextcloudCredentialsListener()
        setupTrustCertificatesListener()
        setupLocalLocationListener()
        setupWebDavListeners()
        setupSmbListeners()
    }

    private fun View.show(visible: Boolean) = if (visible) visibility = View.VISIBLE else visibility = View.GONE
    private fun setupPreferenceObservers() {
        model.appPreferences.collect(viewLifecycleOwner) { prefs ->
            appPreferences = prefs

            // Update visibility of layouts based on cloud service
            val isNextcloud = prefs.cloudService == CloudService.NEXTCLOUD
            val isFileStorage = prefs.cloudService == CloudService.FILE_STORAGE
            val isWebDav = prefs.cloudService == CloudService.WEBDAV
            val isSmb = prefs.cloudService == CloudService.SMB
            binding.layoutGenericSettings.show(isNextcloud || isWebDav || isSmb)
            binding.layoutNetworkSettings.show(isNextcloud || isWebDav || isSmb)
            binding.layoutNextcloudSettings.show(isNextcloud)
            binding.layoutStorageSettings.show(isFileStorage)
            binding.layoutWebdavSettings.show(isWebDav)
            binding.layoutSmbSettings.show(isSmb)
            binding.settingSyncMode.show(isNextcloud || isWebDav || isSmb)
            binding.settingSyncSsids.show(prefs.syncMode == SyncMode.WIFI)
            binding.settingBackgroundSync.show(isNextcloud || isWebDav || isSmb)
            binding.settingNotesSyncableByDefault.show(isNextcloud || isWebDav || isSmb)
            binding.settingTrustSelfSignedCertificate.show(isNextcloud)
            // WebDAV trust mode visibility handled via layoutWebdavSettings
            binding.settingSyncProvider.subText = getString(prefs.cloudService.nameResource)
            binding.settingSyncMode.subText = getString(prefs.syncMode.nameResource)
            binding.settingSyncTimeout.subText = getString(prefs.syncTimeout.nameResource)
            val paused = prefs.syncPaused == SyncPaused.YES
            binding.buttonSyncPause.text = getString(if (paused) R.string.preferences_sync_resume else R.string.preferences_sync_paused)
            binding.buttonSyncPause.setIconResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause)
            binding.settingBackgroundSync.subText = getString(prefs.backgroundSync.nameResource)
            binding.settingNotesSyncableByDefault.subText = getString(prefs.newNotesSyncable.nameResource)
            binding.settingTrustSelfSignedCertificate.subText = getString(prefs.trustSelfSignedCertificate.nameResource)
            binding.settingWebdavTrustMode.subText = getString(prefs.webDavTrustMode.nameResource)
        }

        // ENCRYPTED - Nextcloud
        model.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).collect(viewLifecycleOwner) {
            nextcloudUrl = it
            binding.settingNextcloudServer.subText =
                nextcloudUrl.ifEmpty { getString(R.string.preferences_nextcloud_set_server_url) }
        }

        model.loggedInUsername.collect(viewLifecycleOwner) {
            binding.settingNextcloudAccount.subText = if (it != null) {
                getString(R.string.indicator_nextcloud_currently_logged_in_as, it)
            } else {
                getString(R.string.preferences_nextcloud_set_your_credentials)
            }
        }
        nextcloudModel.testState.collect(viewLifecycleOwner) { state ->
            if (state !== lastNextcloudTest) {
                lastNextcloudTest = state
                when (state) {
                    null -> binding.settingNextcloudTest.subText = getString(R.string.preferences_test_connection_testing)
                    is AvailabilityStatus.Available -> {
                        binding.settingNextcloudTest.subText = getString(R.string.preferences_test_connection_success)
                        Toast.makeText(requireContext(), getString(R.string.preferences_test_connection_success), Toast.LENGTH_SHORT).show()
                    }
                    is AvailabilityStatus.Unavailable -> {
                        binding.settingNextcloudTest.subText = state.reason
                        Toast.makeText(requireContext(), state.reason, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        model.getEncryptedString(PreferenceRepository.STORAGE_LOCATION).collect(viewLifecycleOwner) { u ->
            val uri = u.toUri()
            storageLocation = uri
            val appName = if (u.isNotBlank()) context?.let { uri.toFriendlyString(it) } else null
            binding.settingStorageLocation.subText = appName ?: getString(R.string.preferences_file_storage_select)
        }
        model.storageTestState.collect(viewLifecycleOwner) { state ->
            if (state !== lastStorageTest) {
                lastStorageTest = state
                when (state) {
                    null -> binding.settingStorageTest.subText = getString(R.string.preferences_test_connection_testing)
                    is AvailabilityStatus.Available -> {
                        binding.settingStorageTest.subText = getString(R.string.preferences_test_connection_success)
                        Toast.makeText(requireContext(), getString(R.string.preferences_test_connection_success), Toast.LENGTH_SHORT).show()
                    }
                    is AvailabilityStatus.Unavailable -> {
                        binding.settingStorageTest.subText = state.reason
                        Toast.makeText(requireContext(), state.reason, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        // ENCRYPTED - WebDAV
        webDavModel.homeUrl.collect(viewLifecycleOwner) {
            webDavHomeUrl = it
            binding.settingWebdavUrlHome.subText = it.ifEmpty { getString(R.string.preferences_webdav_set_url_home) }
        }
        webDavModel.awayUrl.collect(viewLifecycleOwner) {
            webDavAwayUrl = it
            binding.settingWebdavUrlAway.subText = it.ifEmpty { getString(R.string.preferences_webdav_set_url_away) }
        }
        webDavModel.detectionHost.collect(viewLifecycleOwner) {
            webDavDetectionHost = it
            binding.settingWebdavDetectionHost.subText = it.ifEmpty { getString(R.string.preferences_webdav_set_detection_host) }
        }
        webDavModel.remotePath.collect(viewLifecycleOwner) {
            webDavRemotePath = it
            binding.settingWebdavRemotePath.subText = it.ifEmpty { getString(R.string.preferences_webdav_set_remote_path) }
        }
        // WebDAV username display (password value NEVER shown)
        webDavModel.username.collect(viewLifecycleOwner) { u ->
            webDavUsername = u
            binding.settingWebdavUsername.subText = u.ifEmpty { getString(R.string.preferences_webdav_set_username) }
        }
        webDavModel.password.collect(viewLifecycleOwner) { p ->
            binding.settingWebdavPassword.subText = if (p.isNotEmpty()) {
                getString(R.string.preferences_webdav_password_is_set)
            } else {
                getString(R.string.preferences_webdav_set_password)
            }
        }
        webDavModel.testState.collect(viewLifecycleOwner) { state ->
            if (state !== lastWebDavTest) {
                lastWebDavTest = state
                when (state) {
                    null -> binding.settingWebdavTest.subText = getString(R.string.preferences_test_connection_testing)
                    is AvailabilityStatus.Available -> {
                        binding.settingWebdavTest.subText = getString(R.string.preferences_test_connection_success)
                        Toast.makeText(requireContext(), getString(R.string.preferences_test_connection_success), Toast.LENGTH_SHORT).show()
                    }
                    is AvailabilityStatus.Unavailable -> {
                        binding.settingWebdavTest.subText = state.reason
                        Toast.makeText(requireContext(), state.reason, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        smbModel.homeUrl.collect(viewLifecycleOwner) {
            smbHomeUrl = it
            binding.settingSmbUrlHome.subText = it.ifEmpty { getString(R.string.preferences_smb_set_url_home) }
        }
        smbModel.awayUrl.collect(viewLifecycleOwner) {
            smbAwayUrl = it
            binding.settingSmbUrlAway.subText = it.ifEmpty { getString(R.string.preferences_smb_set_url_away) }
        }
        smbModel.detectionHost.collect(viewLifecycleOwner) {
            smbDetectionHost = it
            binding.settingSmbDetectionHost.subText = it.ifEmpty { getString(R.string.preferences_smb_set_detection_host) }
        }
        smbModel.username.collect(viewLifecycleOwner) { u ->
            smbUsername = u
            binding.settingSmbUsername.subText = u.ifEmpty { getString(R.string.preferences_smb_set_username) }
        }
        smbModel.password.collect(viewLifecycleOwner) { p ->
            binding.settingSmbPassword.subText = if (p.isNotEmpty()) {
                getString(R.string.preferences_smb_password_is_set)
            } else {
                getString(R.string.preferences_smb_set_password)
            }
        }
        smbModel.testState.collect(viewLifecycleOwner) { state ->
            if (state !== lastSmbTest) {
                lastSmbTest = state
                when (state) {
                    null -> binding.settingSmbTest.subText = getString(R.string.preferences_test_connection_testing)
                    is AvailabilityStatus.Available -> {
                        binding.settingSmbTest.subText = getString(R.string.preferences_test_connection_success)
                        Toast.makeText(requireContext(), getString(R.string.preferences_test_connection_success), Toast.LENGTH_SHORT).show()
                    }
                    is AvailabilityStatus.Unavailable -> {
                        binding.settingSmbTest.subText = state.reason
                        Toast.makeText(requireContext(), state.reason, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun setupWebDavListeners() {
        binding.settingWebdavUrlFull.setOnClickListener {
            WebDavFullUrlDialog().show(childFragmentManager, null)
        }
        binding.settingWebdavUrlHome.setOnClickListener {
            WebDavUrlHomeDialog.build(webDavHomeUrl).show(childFragmentManager, null)
        }
        binding.settingWebdavUrlAway.setOnClickListener {
            WebDavUrlAwayDialog.build(webDavAwayUrl).show(childFragmentManager, null)
        }
        binding.settingWebdavDetectionHost.setOnClickListener {
            WebDavDetectionHostDialog.build(webDavDetectionHost).show(childFragmentManager, null)
        }
        binding.settingWebdavUsername.setOnClickListener {
            WebDavUsernameDialog.build(webDavUsername).show(childFragmentManager, null)
        }
        binding.settingWebdavPassword.setOnClickListener {
            WebDavPasswordDialog().show(childFragmentManager, null)
        }
        binding.settingWebdavRemotePath.setOnClickListener {
            WebDavRemotePathDialog.build(webDavRemotePath).show(childFragmentManager, null)
        }
        binding.settingWebdavTrustMode.setOnClickListener {
            showPreferenceDialog(R.string.preferences_webdav_trust_mode, appPreferences.webDavTrustMode) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingWebdavPinnedCert.setOnClickListener {
            WebDavPinnedCertDialog.build(webDavPinnedCert).show(childFragmentManager, null)
        }
        binding.settingWebdavTest.setOnClickListener {
            webDavModel.testConnection()
        }
        binding.settingWebdavClearCredentials.setOnClickListener {
            webDavModel.clearCredentials()
        }
    }

    private fun setupSmbListeners() {
        binding.settingSmbUrlHome.setOnClickListener {
            SmbUrlHomeDialog.build(smbHomeUrl).show(childFragmentManager, null)
        }
        binding.settingSmbUrlAway.setOnClickListener {
            SmbUrlAwayDialog.build(smbAwayUrl).show(childFragmentManager, null)
        }
        binding.settingSmbDetectionHost.setOnClickListener {
            SmbDetectionHostDialog.build(smbDetectionHost).show(childFragmentManager, null)
        }
        binding.settingSmbUsername.setOnClickListener {
            SmbUsernameDialog.build(smbUsername).show(childFragmentManager, null)
        }
        binding.settingSmbPassword.setOnClickListener {
            SmbPasswordDialog().show(childFragmentManager, null)
        }
        binding.settingSmbTest.setOnClickListener {
            smbModel.testConnection()
        }
        binding.settingSmbClearCredentials.setOnClickListener {
            smbModel.clear()
        }
    }

    private fun setupNextcloudTestListener() = binding.settingNextcloudTest.setOnClickListener {
        nextcloudModel.testConnection()
    }

    private fun setupStorageTestListener() = binding.settingStorageTest.setOnClickListener {
        model.testStorage()
    }

    private fun setupLocalLocationListener() = binding.settingStorageLocation.setOnClickListener {
    }

    private fun setupNextcloudServerListener() = binding.settingNextcloudServer.setOnClickListener {
        NextcloudServerDialog.build(nextcloudUrl).show(childFragmentManager, null)
    }

    private fun setupNextcloudAccountListener() = binding.settingNextcloudAccount.setOnClickListener {
        NextcloudAccountDialog().show(childFragmentManager, null)
    }

    private fun setupSyncServiceListener() = binding.settingSyncProvider.setOnClickListener {
        showPreferenceDialog(R.string.preferences_cloud_service, appPreferences.cloudService) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupSyncModeListener() = binding.settingSyncMode.setOnClickListener {
        showPreferenceDialog(R.string.preferences_sync_when_on, appPreferences.syncMode) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupSyncTimeoutListener() = binding.settingSyncTimeout.setOnClickListener {
        showPreferenceDialog(R.string.preferences_sync_timeout, appPreferences.syncTimeout) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupSyncSsidsListener() = binding.settingSyncSsids.setOnClickListener {
        if (hasLocationPermission()) {
            openSsidDialog()
        } else {
            ssidPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun setupSyncPausedListener() = binding.buttonSyncPause.setOnClickListener {
        val next = if (appPreferences.syncPaused == SyncPaused.YES) SyncPaused.NO else SyncPaused.YES
        model.setPreference(next)
    }

    private fun setupSyncExportListener() = binding.settingSyncExport.setOnClickListener {
        exportLauncher.launch("quillpad-sync-settings.json")
    }

    private fun setupSyncImportListener() = binding.settingSyncImport.setOnClickListener {
        importLauncher.launch(arrayOf("application/json"))
    }

    private fun setupBackgroundSyncListener() = binding.settingBackgroundSync.setOnClickListener {
        showPreferenceDialog(R.string.preferences_background_sync, appPreferences.backgroundSync) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupNewNotesSyncableListener() = binding.settingNotesSyncableByDefault.setOnClickListener {
        showPreferenceDialog(
            R.string.preferences_new_notes_synchronizable,
            appPreferences.newNotesSyncable
        ) { selected ->
            model.setPreference(selected)
        }
    }
    private fun setupTrustCertificatesListener() = binding.settingTrustSelfSignedCertificate.setOnClickListener {
        showPreferenceDialog(
            R.string.preferences_trust_self_signed_certificate,
            appPreferences.trustSelfSignedCertificate
        ) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupClearNextcloudCredentialsListener() = binding.settingNextcloudClearCredentials.setOnClickListener {
        model.clearNextcloudCredentials()
    }
}
