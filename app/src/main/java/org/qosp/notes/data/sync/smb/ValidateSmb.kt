package org.qosp.notes.data.sync.smb

import org.qosp.notes.data.sync.core.AvailabilityStatus

/**
 * Stateless connection check for SMB settings.
 * Always uses a fresh [SmbBackend] so the 30s [AvailabilityStatus] cache
 * can NEVER mask the current user input.
 */
class ValidateSmb {
    suspend operator fun invoke(config: SmbConfig): AvailabilityStatus {
        return try {
            val backend = SmbBackend(config)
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
            AvailabilityStatus.Unavailable("SMB check failed: ${e.message ?: "Unknown error"}")
        }
    }
}
