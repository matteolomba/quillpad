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
            val backend = WebDavBackend(config, clientProvider)
            when (val status = backend.isAvailable()) {
                is AvailabilityStatus.Unavailable -> status
                is AvailabilityStatus.Available -> {
                    // Reachable is not enough: prove we can write, read back and delete.
                    backend.probePermissions()?.let {
                        AvailabilityStatus.Unavailable(it)
                    } ?: AvailabilityStatus.Available
                }
            }
        } catch (e: Exception) {
            AvailabilityStatus.Unavailable("WebDAV check failed: ${e.message ?: "Unknown error"}")
        }
    }
}
