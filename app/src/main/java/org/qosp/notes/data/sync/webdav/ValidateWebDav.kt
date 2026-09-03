package org.qosp.notes.data.sync.webdav

import org.qosp.notes.data.sync.core.AvailabilityStatus

/**
 * Stateless connection check for WebDAV settings.
 * Always uses a fresh [WebDavBackend] so the 30s [AvailabilityStatus] cache
 * can NEVER mask the current user input.
 */
class ValidateWebDav(
    private val clientProvider: WebDavClientProvider,
) {
    suspend operator fun invoke(config: WebDavConfig): AvailabilityStatus {
        return try {
            WebDavBackend(config, clientProvider).isAvailable()
        } catch (e: Exception) {
            AvailabilityStatus.Unavailable("WebDAV check failed: ${e.message ?: "Unknown error"}")
        }
    }
}
