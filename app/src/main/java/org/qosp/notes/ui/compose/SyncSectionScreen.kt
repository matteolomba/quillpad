package org.qosp.notes.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.qosp.notes.R
import org.qosp.notes.preferences.AppPreferences
import org.qosp.notes.preferences.CloudService

/**
 * Sync section body in Compose.
 *
 * Same rule as [SettingsScreen]: presentation only. The fragment keeps every
 * dialog, permission launcher, export/import and connection-test flow; this
 * screen renders the same cards/rows in the same visibility rules.
 */
@Composable
fun SyncSectionScreen(
    prefs: AppPreferences,
    // Service
    onProvider: () -> Unit,
    // Network
    onPauseToggle: () -> Unit,
    onSyncMode: () -> Unit,
    onSyncSsids: () -> Unit,
    onSyncTimeout: () -> Unit,
    // Options
    onBackgroundSync: () -> Unit,
    onNotesSyncable: () -> Unit,
    onSyncExport: () -> Unit,
    onSyncImport: () -> Unit,
    // Nextcloud
    nextcloudServerSubText: String?,
    nextcloudAccountSubText: String?,
    onNextcloudServer: () -> Unit,
    onNextcloudAccount: () -> Unit,
    onNextcloudTest: () -> Unit,
    onNextcloudClear: () -> Unit,
    onTrustSelfSigned: () -> Unit,
    // File storage
    storageLocationSubText: String?,
    onStorageLocation: () -> Unit,
    onStorageTest: () -> Unit,
    // WebDAV
    webdavUrlSubText: String?,
    webdavUsernameSubText: String?,
    webdavPasswordSubText: String?,
    webdavRemotePathSubText: String?,
    onWebdavUrl: () -> Unit,
    onWebdavUsername: () -> Unit,
    onWebdavPassword: () -> Unit,
    onWebdavRemotePath: () -> Unit,
    onWebdavTrustMode: () -> Unit,
    onWebdavPinnedCert: () -> Unit,
    onWebdavTest: () -> Unit,
    onWebdavClear: () -> Unit,
    // SMB
    smbUrlSubText: String?,
    smbUsernameSubText: String?,
    smbPasswordSubText: String?,
    onSmbUrl: () -> Unit,
    onSmbUsername: () -> Unit,
    onSmbPassword: () -> Unit,
    onSmbTest: () -> Unit,
    onSmbClear: () -> Unit,
    // Sync Hub
    syncHubUrlSubText: String?,
    syncHubTokenSubText: String?,
    onSyncHubUrl: () -> Unit,
    onSyncHubToken: () -> Unit,
    onSyncHubTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val service = prefs.cloudService
    val isNextcloud = service == CloudService.NEXTCLOUD
    val isFileStorage = service == CloudService.FILE_STORAGE
    val isWebDav = service == CloudService.WEBDAV
    val isSmb = service == CloudService.SMB
    val isSyncHub = service == CloudService.SYNC_HUB
    val hasNetworkSettings = isNextcloud || isWebDav || isSmb || isSyncHub
    val paused = prefs.syncPaused == org.qosp.notes.preferences.SyncPaused.YES

    Column(modifier = modifier.fillMaxWidth()) {
        SyncCard(R.string.preferences_sync_section_service) {
            PreferenceRow(
                R.string.preferences_cloud_service,
                R.drawable.ic_sync_settings,
                stringResource(service.nameResource),
                onProvider,
            )
            if (service in setOf(CloudService.WEBDAV, CloudService.SMB)) {
                Text(
                    text = stringResource(R.string.preferences_experimental_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        if (hasNetworkSettings) {
            SyncCard(R.string.preferences_sync_section_network) {
                // Pause is visible only while a backend is active (same rule as XML).
                Button(
                    onClick = onPauseToggle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(
                        painter = painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause),
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        stringResource(
                            if (paused) R.string.preferences_sync_resume else R.string.preferences_sync_paused,
                        ),
                    )
                }
                PreferenceRow(R.string.preferences_sync_when_on, R.drawable.ic_wifi, stringResource(prefs.syncMode.nameResource), onSyncMode)
                if (prefs.syncMode == org.qosp.notes.preferences.SyncMode.WIFI) {
                    PreferenceRow(
                        R.string.preferences_sync_ssids,
                        R.drawable.ic_wifi,
                        stringResource(R.string.preferences_sync_ssids_any),
                        onSyncSsids,
                    )
                }
                PreferenceRow(R.string.preferences_sync_timeout, R.drawable.ic_time, stringResource(prefs.syncTimeout.nameResource), onSyncTimeout)
            }

            SyncCard(R.string.preferences_sync_section_options) {
                PreferenceRow(R.string.preferences_background_sync, R.drawable.ic_sync, stringResource(prefs.backgroundSync.nameResource), onBackgroundSync)
                PreferenceRow(R.string.preferences_new_notes_synchronizable, R.drawable.ic_file, stringResource(prefs.newNotesSyncable.nameResource), onNotesSyncable)
                PreferenceRow(R.string.preferences_sync_export, R.drawable.ic_export_note, stringResource(R.string.preferences_sync_export_hint), onSyncExport)
                PreferenceRow(R.string.preferences_sync_import, R.drawable.ic_restore, stringResource(R.string.preferences_sync_import_hint), onSyncImport)
            }
        }

        if (isNextcloud) {
            SyncCard(R.string.preferences_cloud_service_nextcloud) {
                PreferenceRow(R.string.preferences_nextcloud_instance_url, R.drawable.ic_web, nextcloudServerSubText, onNextcloudServer)
                PreferenceRow(R.string.preferences_nextcloud_account, R.drawable.ic_person, nextcloudAccountSubText, onNextcloudAccount)
                PreferenceRow(R.string.preferences_test_connection, R.drawable.ic_sync, null, onNextcloudTest)
                PreferenceRow(R.string.preference_nextcloud_clear_credentials, R.drawable.ic_logout, null, onNextcloudClear)
                PreferenceRow(
                    R.string.preferences_trust_self_signed_certificate,
                    R.drawable.ic_shield_check,
                    stringResource(prefs.trustSelfSignedCertificate.nameResource),
                    onTrustSelfSigned,
                )
            }
        }

        if (isFileStorage) {
            SyncCard(R.string.preferences_cloud_service_files) {
                PreferenceRow(R.string.preferences_file_storage_select, R.drawable.ic_file, storageLocationSubText, onStorageLocation)
                PreferenceRow(R.string.preferences_test_connection, R.drawable.ic_sync, null, onStorageTest)
            }
        }

        if (isWebDav) {
            SyncCard(R.string.preferences_cloud_service_webdav) {
                PreferenceRow(R.string.preferences_webdav_url, R.drawable.ic_web, webdavUrlSubText, onWebdavUrl)
                PreferenceRow(R.string.preferences_webdav_username, R.drawable.ic_person, webdavUsernameSubText, onWebdavUsername)
                PreferenceRow(R.string.preferences_webdav_password, R.drawable.ic_lock, webdavPasswordSubText, onWebdavPassword)
                PreferenceRow(R.string.preferences_webdav_remote_path, R.drawable.ic_file, webdavRemotePathSubText, onWebdavRemotePath)
                PreferenceRow(R.string.preferences_webdav_trust_mode, R.drawable.ic_shield_check, stringResource(prefs.webDavTrustMode.nameResource), onWebdavTrustMode)
                PreferenceRow(R.string.preferences_webdav_pinned_cert, R.drawable.ic_shield_check, null, onWebdavPinnedCert)
                PreferenceRow(R.string.preferences_test_connection, R.drawable.ic_sync, null, onWebdavTest)
                PreferenceRow(R.string.preference_webdav_clear_credentials, R.drawable.ic_logout, null, onWebdavClear)
            }
        }

        if (isSmb) {
            SyncCard(R.string.preferences_cloud_service_smb) {
                PreferenceRow(R.string.preferences_smb_url, R.drawable.ic_web, smbUrlSubText, onSmbUrl)
                PreferenceRow(R.string.preferences_smb_username, R.drawable.ic_person, smbUsernameSubText, onSmbUsername)
                PreferenceRow(R.string.preferences_smb_password, R.drawable.ic_lock, smbPasswordSubText, onSmbPassword)
                PreferenceRow(R.string.preferences_test_connection, R.drawable.ic_sync, null, onSmbTest)
                PreferenceRow(R.string.preference_smb_clear_credentials, R.drawable.ic_logout, null, onSmbClear)
            }
        }

        if (isSyncHub) {
            SyncCard(R.string.preferences_cloud_service_sync_hub) {
                PreferenceRow(R.string.preferences_sync_hub_base_url, R.drawable.ic_web, syncHubUrlSubText, onSyncHubUrl)
                PreferenceRow(R.string.preferences_sync_hub_token, R.drawable.ic_lock, syncHubTokenSubText, onSyncHubToken)
                PreferenceRow(R.string.preferences_test_connection, R.drawable.ic_sync, null, onSyncHubTest)
            }
        }
    }
}

@Composable
private fun SyncCard(titleRes: Int, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            content()
        }
    }
}
