package org.qosp.notes.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.qosp.notes.R
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.SyncSettingsIo
import org.qosp.notes.data.sync.fs.toFriendlyString
import org.qosp.notes.databinding.FragmentSettingsBinding
import org.qosp.notes.preferences.AppPreferences
import org.qosp.notes.preferences.BackgroundSync
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.DarkThemeMode
import org.qosp.notes.preferences.DateFormat
import org.qosp.notes.preferences.LayoutMode
import org.qosp.notes.preferences.NewNotesSyncable
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncMode
import org.qosp.notes.preferences.SyncPaused
import org.qosp.notes.preferences.ThemeMode
import org.qosp.notes.preferences.TimeFormat
import org.qosp.notes.preferences.TrustSelfSignedCertificate
import org.qosp.notes.preferences.WebDavTrustMode
import org.qosp.notes.ui.MainActivity
import org.qosp.notes.ui.common.BaseFragment
import org.qosp.notes.ui.sync.ConnectionTestDialog
import org.qosp.notes.ui.sync.SyncSsidDialog
import org.qosp.notes.ui.sync.smb.SmbEndpointDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudAccountDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudServerDialog
import org.qosp.notes.ui.sync.nextcloud.NextcloudViewModel
import org.qosp.notes.ui.sync.smb.SmbPasswordDialog
import org.qosp.notes.ui.sync.smb.SmbUsernameDialog
import org.qosp.notes.ui.sync.smb.SmbViewModel
import org.qosp.notes.ui.sync.webdav.WebDavEndpointDialog
import org.qosp.notes.ui.sync.webdav.WebDavPasswordDialog
import org.qosp.notes.ui.sync.webdav.WebDavPinnedCertDialog
import org.qosp.notes.ui.sync.webdav.WebDavRemotePathDialog
import org.qosp.notes.ui.sync.webdav.WebDavUsernameDialog
import org.qosp.notes.ui.sync.webdav.WebDavViewModel
import org.qosp.notes.ui.utils.ConnectionManager
import org.qosp.notes.ui.utils.RestoreNotesContract
import org.qosp.notes.ui.utils.StorageLocationContract
import org.qosp.notes.ui.utils.collect
import org.qosp.notes.ui.utils.liftAppBarOnScroll
import org.qosp.notes.ui.utils.viewBinding
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsFragment : BaseFragment(resId = R.layout.fragment_settings) {
    private val binding by viewBinding(FragmentSettingsBinding::bind)
    private val model: SettingsViewModel by viewModel()
    private val nextcloudModel: NextcloudViewModel by viewModel()
    private val webDavModel: WebDavViewModel by viewModel()
    private val smbModel: SmbViewModel by viewModel()
    private val connectionManager by inject<ConnectionManager>()

    private var appPreferences = AppPreferences()
    private var nextcloudUrl = ""
    private var storageLocation: android.net.Uri? = null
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

    override val hasMenu = false
    override val toolbar: Toolbar
        get() = binding.layoutAppBar.toolbar
    override val toolbarTitle: String
        get() = getString(R.string.nav_settings)

    private val loadBackupLauncher = registerForActivityResult(RestoreNotesContract) { uri ->
        if (uri == null) return@registerForActivityResult
        (activity as MainActivity).restoreNotes(uri)
    }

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
        setupPreferenceObservers()
        setupColorSchemeListener()
        setupThemeModeListener()
        setupDarkThemeModeListener()
        setupLayoutModeListener()
        setupSortMethodListener()
        setupSortTagsMethodListener()
        setupSortNavdrawerMethodListener()
        setupGroupNotesWithoutNotebookListener()
        setupMoveCheckedItemsListener()
        setupOpenMediaInListener()
        setupNoteDeletionTimeListener()
        setupBackupStrategyListener()
        setupShowDateListener()
        setupShowFontSizeListener()
        setupShowFabChangeModeListener()
        setupDefaultEditorModeListener()
        setupDateFormatListener()
        setupTimeFormatListener()
        setupSyncSection()

        binding.scrollView.liftAppBarOnScroll(
            binding.layoutAppBar.appBar,
            requireContext().resources.getDimension(R.dimen.app_bar_elevation)
        )

        binding.settingRestoreNotes.setOnClickListener { loadBackupLauncher.launch(null) }

        binding.settingBackupNotes.setOnClickListener {
            activityModel.notesToBackup = null
            exportNotesLauncher.launch(null)
        }
    }

    private fun setupPreferenceObservers() {
        observeSyncPrefs()
        model.appPreferences.collect(viewLifecycleOwner) {
            appPreferences = it

            with(appPreferences) {
                // Pause visible only when a sync backend is active.
                val syncActive = cloudService == CloudService.NEXTCLOUD ||
                    cloudService == CloudService.FILE_STORAGE ||
                    cloudService == CloudService.WEBDAV ||
                    cloudService == CloudService.SMB
                val paused = syncPaused == SyncPaused.YES
                binding.buttonSyncPause.isVisible = syncActive
                binding.buttonSyncPause.text =
                    getString(if (paused) R.string.preferences_sync_resume else R.string.preferences_sync_paused)
                binding.buttonSyncPause.setIconResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause)

                val isNextcloud = cloudService == CloudService.NEXTCLOUD
                val isFileStorage = cloudService == CloudService.FILE_STORAGE
                val isWebDav = cloudService == CloudService.WEBDAV
                val isSmb = cloudService == CloudService.SMB
                binding.layoutGenericSettings.isVisible = isNextcloud || isWebDav || isSmb
                binding.layoutNetworkSettings.isVisible = isNextcloud || isWebDav || isSmb
                binding.layoutNextcloudSettings.isVisible = isNextcloud
                binding.layoutStorageSettings.isVisible = isFileStorage
                binding.layoutWebdavSettings.isVisible = isWebDav
                binding.layoutSmbSettings.isVisible = isSmb
                binding.settingSyncMode.isVisible = isNextcloud || isWebDav || isSmb
                binding.settingSyncSsids.isVisible = (isNextcloud || isWebDav || isSmb) && syncMode == SyncMode.WIFI
                binding.settingBackgroundSync.isVisible = isNextcloud || isWebDav || isSmb
                binding.settingNotesSyncableByDefault.isVisible = isNextcloud || isWebDav || isSmb
                binding.settingTrustSelfSignedCertificate.isVisible = isNextcloud
                binding.settingSyncProvider.subText = getString(cloudService.nameResource)
                binding.settingSectionSync.subText = when (cloudService) {
                    CloudService.DISABLED -> getString(R.string.preferences_currently_not_syncing)
                    else -> getString(R.string.preferences_currently_syncing_with, getString(cloudService.nameResource))
                }
                binding.settingSyncMode.subText = getString(syncMode.nameResource)
                binding.settingSyncTimeout.subText = getString(syncTimeout.nameResource)
                binding.settingBackgroundSync.subText = getString(backgroundSync.nameResource)
                binding.settingNotesSyncableByDefault.subText = getString(newNotesSyncable.nameResource)
                binding.settingTrustSelfSignedCertificate.subText =
                    getString(trustSelfSignedCertificate.nameResource)
                binding.settingWebdavTrustMode.subText = getString(webDavTrustMode.nameResource)
                binding.settingLayoutMode.setIcon(
                    when (layoutMode) {
                        LayoutMode.GRID -> R.drawable.ic_grid
                        LayoutMode.LIST -> R.drawable.ic_list
                    }
                )
                binding.settingSortMethod.subText = getString(sortMethod.nameResource)
                binding.settingSortTagsMethod.subText = getString(sortTagsMethod.nameResource)
                binding.settingSortNavdrawerMethod.subText = getString(sortNavdrawerNotebooksMethod.nameResource)
                binding.settingBackupStrategy.subText = getString(backupStrategy.nameResource)
                binding.settingOpenMedia.subText = getString(openMediaIn.nameResource)
                binding.settingNoteDeletion.subText = getString(noteDeletionTime.nameResource)

                binding.settingGroupNotesWithoutNotebook.subText = getString(groupNotesWithoutNotebook.nameResource)
                binding.settingMoveCheckedItems.subText = getString(moveCheckedItems.nameResource)
                binding.settingShowDate.subText = getString(showDate.nameResource)
                binding.settingFontSize.subText = getString(editorFontSize.nameResource)
                binding.settingShowFab.subText = getString(showFabChangeMode.nameResource)
                binding.settingDefaultEditorMode.subText = getString(defaultEditorMode.nameResource)
                with(DateTimeFormatter.ofPattern(getString(dateFormat.patternResource))) {
                    binding.settingDateFormat.subText = format(LocalDate.now())
                }
                with(DateTimeFormatter.ofPattern(getString(timeFormat.patternResource))) {
                    binding.settingTimeFormat.subText = format(LocalTime.now())
                }

                binding.settingThemeMode.subText = getString(themeMode.nameResource)
                binding.settingDarkThemeMode.subText = getString(darkThemeMode.nameResource)
                binding.settingColorScheme.subText = getString(colorScheme.nameResource)
                binding.settingLayoutMode.subText = getString(layoutMode.nameResource)

            }
        }
    }

    // Sync section, moved inside Settings (single settings screen).

    private fun observeSyncPrefs() {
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
        nextcloudModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("nextcloud", it) }
        model.getEncryptedString(PreferenceRepository.STORAGE_LOCATION).collect(viewLifecycleOwner) { u ->
            val uri = u.toUri()
            storageLocation = uri
            val appName = if (u.isNotBlank()) context?.let { uri.toFriendlyString(it) } else null
            binding.settingStorageLocation.subText =
                appName ?: getString(R.string.preferences_file_storage_select)
        }
        model.storageTestState.collect(viewLifecycleOwner) { showTestDialogIfOpen("storage", it) }
        webDavModel.homeUrl.collect(viewLifecycleOwner) {
            webDavHomeUrl = it
            refreshWebDavUrlRow()
        }
        webDavModel.awayUrl.collect(viewLifecycleOwner) {
            webDavAwayUrl = it
            refreshWebDavUrlRow()
        }
        webDavModel.detectionHost.collect(viewLifecycleOwner) {
            webDavDetectionHost = it
            refreshWebDavUrlRow()
        }
        webDavModel.remotePath.collect(viewLifecycleOwner) {
            webDavRemotePath = it
            binding.settingWebdavRemotePath.subText =
                it.ifEmpty { getString(R.string.preferences_webdav_set_remote_path) }
        }
        webDavModel.username.collect(viewLifecycleOwner) { u ->
            webDavUsername = u
            binding.settingWebdavUsername.subText =
                u.ifEmpty { getString(R.string.preferences_webdav_set_username) }
        }
        webDavModel.password.collect(viewLifecycleOwner) { p ->
            binding.settingWebdavPassword.subText = if (p.isNotEmpty()) {
                getString(R.string.preferences_webdav_password_is_set)
            } else {
                getString(R.string.preferences_webdav_set_password)
            }
        }
        webDavModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("webdav", it) }
        smbModel.homeUrl.collect(viewLifecycleOwner) {
            smbHomeUrl = it
            refreshSmbUrlRow()
        }
        smbModel.awayUrl.collect(viewLifecycleOwner) {
            smbAwayUrl = it
            refreshSmbUrlRow()
        }
        smbModel.detectionHost.collect(viewLifecycleOwner) {
            smbDetectionHost = it
            refreshSmbUrlRow()
        }
        smbModel.username.collect(viewLifecycleOwner) { u ->
            smbUsername = u
            binding.settingSmbUsername.subText =
                u.ifEmpty { getString(R.string.preferences_smb_set_username) }
        }
        smbModel.password.collect(viewLifecycleOwner) { p ->
            binding.settingSmbPassword.subText = if (p.isNotEmpty()) {
                getString(R.string.preferences_smb_password_is_set)
            } else {
                getString(R.string.preferences_smb_set_password)
            }
        }
        smbModel.testState.collect(viewLifecycleOwner) { showTestDialogIfOpen("smb", it) }
        model.getEncryptedString(PreferenceRepository.SYNC_WIFI_SSIDS).collect(viewLifecycleOwner) { raw ->
            syncSsids = raw
            val list = ConnectionManager.parseSsids(raw)
            binding.settingSyncSsids.subText = if (list.isEmpty()) {
                getString(R.string.preferences_sync_ssids_any)
            } else {
                list.joinToString(", ")
            }
        }
    }

    private fun refreshSmbUrlRow() {
        val home = smbHomeUrl.ifBlank { getString(R.string.preferences_smb_set_url) }
        val away = if (smbAwayUrl.isNotBlank() || smbDetectionHost.isNotBlank()) {
            " · " + (smbAwayUrl.ifBlank { getString(R.string.preferences_smb_set_url_away) })
        } else {
            ""
        }
        binding.settingSmbUrl.subText = home + away
    }
    private fun refreshWebDavUrlRow() {
        val home = webDavHomeUrl.ifBlank { getString(R.string.preferences_webdav_set_url) }
        val away = if (webDavAwayUrl.isNotBlank() || webDavDetectionHost.isNotBlank()) {
            " · " + (webDavAwayUrl.ifBlank { getString(R.string.preferences_webdav_set_url_away) })
        } else {
            ""
        }
        binding.settingWebdavUrl.subText = home + away
    }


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

    private fun setupSyncSection() {
        binding.settingSectionSync.setOnClickListener {
            binding.layoutSyncSection.isVisible = !binding.layoutSyncSection.isVisible
        }
        binding.settingSyncProvider.setOnClickListener {
            showPreferenceDialog(R.string.preferences_cloud_service, appPreferences.cloudService) { selected ->
                model.setPreference(selected)
            }
        }
        binding.buttonSyncPause.setOnClickListener {
            val next = if (appPreferences.syncPaused == SyncPaused.YES) SyncPaused.NO else SyncPaused.YES
            model.setPreference(next)
        }
        binding.settingSyncMode.setOnClickListener {
            showPreferenceDialog(R.string.preferences_sync_when_on, appPreferences.syncMode) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingSyncSsids.setOnClickListener {
            if (hasLocationPermission()) {
                openSsidDialog()
            } else {
                ssidPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        binding.settingSyncTimeout.setOnClickListener {
            showPreferenceDialog(R.string.preferences_sync_timeout, appPreferences.syncTimeout) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingBackgroundSync.setOnClickListener {
            showPreferenceDialog(R.string.preferences_background_sync, appPreferences.backgroundSync) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingNotesSyncableByDefault.setOnClickListener {
            showPreferenceDialog(
                R.string.preferences_new_notes_synchronizable,
                appPreferences.newNotesSyncable
            ) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingTrustSelfSignedCertificate.setOnClickListener {
            showPreferenceDialog(
                R.string.preferences_trust_self_signed_certificate,
                appPreferences.trustSelfSignedCertificate
            ) { selected ->
                model.setPreference(selected)
            }
        }
        binding.settingSyncExport.setOnClickListener {
            exportLauncher.launch("quillpad-sync-settings.json")
        }
        binding.settingSyncImport.setOnClickListener {
            importLauncher.launch(arrayOf("application/json"))
        }
        binding.settingNextcloudServer.setOnClickListener {
            NextcloudServerDialog.build(nextcloudUrl).show(childFragmentManager, null)
        }
        binding.settingNextcloudAccount.setOnClickListener {
            NextcloudAccountDialog().show(childFragmentManager, null)
        }
        binding.settingNextcloudTest.setOnClickListener {
            startTest("nextcloud", R.string.preferences_test_connection) { nextcloudModel.testConnection() }
        }
        binding.settingNextcloudClearCredentials.setOnClickListener {
            model.clearNextcloudCredentials()
        }
        binding.settingStorageLocation.setOnClickListener {
            locationListener.launch(null)
        }
        binding.settingStorageTest.setOnClickListener {
            startTest("storage", R.string.preferences_test_connection) { model.testStorage() }
        }
        binding.settingWebdavUrl.setOnClickListener {
            WebDavEndpointDialog.build(webDavHomeUrl, webDavAwayUrl, webDavDetectionHost)
                .show(childFragmentManager, null)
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
            startTest("webdav", R.string.preferences_test_connection) { webDavModel.testConnection() }
        }
        binding.settingWebdavClearCredentials.setOnClickListener {
            webDavModel.clearCredentials()
        }
        binding.settingSmbUrl.setOnClickListener {
            SmbEndpointDialog.build(smbHomeUrl, smbAwayUrl, smbDetectionHost).show(childFragmentManager, null)
        }
        binding.settingSmbUsername.setOnClickListener {
            SmbUsernameDialog.build(smbUsername).show(childFragmentManager, null)
        }
        binding.settingSmbPassword.setOnClickListener {
            SmbPasswordDialog().show(childFragmentManager, null)
        }
        binding.settingSmbTest.setOnClickListener {
            startTest("smb", R.string.preferences_test_connection) { smbModel.testConnection() }
        }
        binding.settingSmbClearCredentials.setOnClickListener {
            smbModel.clear()
        }
    }

    private fun setupColorSchemeListener() = binding.settingColorScheme.setOnClickListener {
        showPreferenceDialog(R.string.preferences_color_scheme, appPreferences.colorScheme) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                activity?.recreate()
            }
        }
    }

    private fun setupThemeModeListener() = binding.settingThemeMode.setOnClickListener {
        showPreferenceDialog(R.string.preferences_theme_mode, appPreferences.themeMode) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                if (selected.mode != AppCompatDelegate.getDefaultNightMode()) {
                    AppCompatDelegate.setDefaultNightMode(selected.mode)

                    if (selected != ThemeMode.LIGHT && appPreferences.darkThemeMode == DarkThemeMode.BLACK) {
                        activity?.recreate()
                    }
                }
            }
        }
    }

    private fun setupDarkThemeModeListener() = binding.settingDarkThemeMode.setOnClickListener {
        showPreferenceDialog(R.string.preferences_dark_theme_mode, appPreferences.darkThemeMode) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                activity?.recreate()
            }
        }
    }

    private fun setupLayoutModeListener() = binding.settingLayoutMode.setOnClickListener {
        showPreferenceDialog(R.string.preferences_layout_mode, appPreferences.layoutMode) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupSortMethodListener() = binding.settingSortMethod.setOnClickListener {
        showPreferenceDialog(R.string.preferences_sort_method, appPreferences.sortMethod) { selected ->
            model.setPreference(selected)
        }
    }

    /* Changes the sorting method of tags list. */
    private fun setupSortTagsMethodListener() = binding.settingSortTagsMethod.setOnClickListener {
        showPreferenceDialog(R.string.preferences_sort_tags_method, appPreferences.sortTagsMethod) { selected ->
            model.setPreference(selected)
        }
    }

    /* Changes the sorting method of notebooks list in the navigation drawer. */
    private fun setupSortNavdrawerMethodListener() = binding.settingSortNavdrawerMethod.setOnClickListener {
        showPreferenceDialog(R.string.preferences_sort_navdrawer_method, appPreferences.sortNavdrawerNotebooksMethod) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupBackupStrategyListener() = binding.settingBackupStrategy.setOnClickListener {
        showPreferenceDialog(R.string.preferences_backup_strategy, appPreferences.backupStrategy) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupGroupNotesWithoutNotebookListener() = binding.settingGroupNotesWithoutNotebook.setOnClickListener {
        showPreferenceDialog(
            R.string.preferences_group_notes_without_notebook,
            appPreferences.groupNotesWithoutNotebook
        ) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupMoveCheckedItemsListener() = binding.settingMoveCheckedItems.setOnClickListener {
        showPreferenceDialog(R.string.preferences_move_checked_items, appPreferences.moveCheckedItems) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupOpenMediaInListener() = binding.settingOpenMedia.setOnClickListener {
        showPreferenceDialog(R.string.preferences_open_media_in, appPreferences.openMediaIn) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupNoteDeletionTimeListener() = binding.settingNoteDeletion.setOnClickListener {
        showPreferenceDialog(R.string.preferences_note_deletion_time, appPreferences.noteDeletionTime) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupShowDateListener() = binding.settingShowDate.setOnClickListener {
        showPreferenceDialog(R.string.preferences_show_date, appPreferences.showDate) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupShowFontSizeListener() = binding.settingFontSize.setOnClickListener {
        showPreferenceDialog(R.string.preferences_font_size, appPreferences.editorFontSize) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupShowFabChangeModeListener() = binding.settingShowFab.setOnClickListener {
        showPreferenceDialog(R.string.preferences_show_fab_change_mode, appPreferences.showFabChangeMode) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupDefaultEditorModeListener() = binding.settingDefaultEditorMode.setOnClickListener {
        showPreferenceDialog(R.string.preferences_default_editor_mode, appPreferences.defaultEditorMode) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupTimeFormatListener() = binding.settingTimeFormat.setOnClickListener {
        val localTime = LocalTime.now()
        val items = TimeFormat.entries
            .map {
                DateTimeFormatter.ofPattern(getString(it.patternResource)).format(localTime)
            }
            .toTypedArray()

        showPreferenceDialog(R.string.preferences_time_format, appPreferences.timeFormat, items = items) { selected ->
            model.setPreference(selected)
        }
    }

    private fun setupDateFormatListener() = binding.settingDateFormat.setOnClickListener {
        val localDate = LocalDate.now()
        val items = DateFormat.entries
            .map {
                DateTimeFormatter.ofPattern(getString(it.patternResource)).format(localDate)
            }
            .toTypedArray()

        showPreferenceDialog(R.string.preferences_date_format, appPreferences.dateFormat, items = items) { selected ->
            model.setPreference(selected)
        }
    }
}
