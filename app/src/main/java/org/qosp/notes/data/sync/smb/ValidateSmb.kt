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
            SmbBackend(config).isAvailable()
        } catch (e: Exception) {
            AvailabilityStatus.Unavailable("SMB check failed: ${e.message ?: "Unknown error"}")
        }
    }
}
