package org.qosp.notes.data.sync.core

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.qosp.notes.data.sync.fs.StorageBackend
import org.qosp.notes.data.sync.fs.StorageConfig
import org.qosp.notes.data.sync.nextcloud.NextcloudAPIProvider
import org.qosp.notes.data.sync.nextcloud.NextcloudBackend
import org.qosp.notes.data.sync.nextcloud.NextcloudConfig
import org.qosp.notes.data.sync.smb.SmbBackend
import org.qosp.notes.data.sync.smb.SmbConfig
import org.qosp.notes.data.AppDatabase
import org.qosp.notes.data.sync.hub.SyncHubBackend
import org.qosp.notes.data.sync.hub.SyncHubConfig
import org.qosp.notes.data.sync.webdav.WebDavBackend
import org.qosp.notes.data.sync.webdav.WebDavClientProvider
import org.qosp.notes.data.sync.webdav.WebDavConfig
import org.qosp.notes.di.SyncScope
import org.qosp.notes.preferences.AppPreferences
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncPaused
import org.qosp.notes.ui.utils.ConnectionManager

class BackendProvider(
    private val context: Context,
    private val nextcloudApiProvider: NextcloudAPIProvider,
    private val webDavClientProvider: WebDavClientProvider,
    private val database: AppDatabase,
    preferenceRepository: PreferenceRepository,
    syncingScope: SyncScope,
    private val connectionManager: ConnectionManager,
) {
    private val syncService: Flow<CloudService> = preferenceRepository.getAll().map { it.cloudService }
    private val pref: StateFlow<AppPreferences?> =
        preferenceRepository.getAll().stateIn(syncingScope, SharingStarted.Eagerly, null)
    private val allowedSsids: StateFlow<List<String>> =
        ConnectionManager.ssidsFlow(preferenceRepository).stateIn(syncingScope, SharingStarted.Eagerly, emptyList())
    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Quint<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )

    val syncProvider: StateFlow<ISyncBackend?> = combine(
        syncService,
        NextcloudConfig.fromPreferences(preferenceRepository),
        StorageConfig.storageLocation(preferenceRepository),
        WebDavConfig.fromPreferences(preferenceRepository)
    ) { service, nextcloudConfig, storageConfig, webDavConfig ->
        Quad(service, nextcloudConfig, storageConfig, webDavConfig)
    }.combine(SmbConfig.fromPreferences(preferenceRepository)) { quad, smbConfig ->
        val (service, nextcloudConfig, storageConfig, webDavConfig) = quad
        Quint(service, nextcloudConfig, storageConfig, webDavConfig, smbConfig)
    }.combine(SyncHubConfig.fromPreferences(preferenceRepository)) { quint, syncHubConfig ->
        val (service, nextcloudConfig, storageConfig, webDavConfig, smbConfig) = quint
        when (service) {
            CloudService.DISABLED -> null
            CloudService.NEXTCLOUD -> nextcloudConfig?.let { NextcloudBackend(nextcloudApiProvider, it) }
            CloudService.FILE_STORAGE -> storageConfig?.let { StorageBackend(context, it) }
            CloudService.WEBDAV -> webDavConfig?.let { WebDavBackend(it, webDavClientProvider) }
            CloudService.SMB -> smbConfig?.let { SmbBackend(it) }
            CloudService.SYNC_HUB -> syncHubConfig?.let {
                SyncHubBackend(context, it, notebookDao = database.notebookDao)
            }
        }
    }.stateIn(syncingScope, SharingStarted.Eagerly, null)
    val isSyncing: Boolean
        get() = syncProvider.value != null && !isPaused &&
            connectionManager.isConnectionAvailable(
                syncMode = pref.value?.syncMode,
                cloudService = syncProvider.value?.type,
                allowedSsids = allowedSsids.value,
            )

    /** User-requested pause, independent of network/service state. */
    val isPaused: Boolean
        get() = pref.value?.syncPaused == SyncPaused.YES
}
