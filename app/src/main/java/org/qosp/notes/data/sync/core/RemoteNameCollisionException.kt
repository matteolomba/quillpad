package org.qosp.notes.data.sync.core

/**
 * A remote file with this name already holds a different note.
 *
 * The file name is the title, so two notes titled the same would target the
 * same path. Overwriting would destroy the first note's remote copy. Instead we
 * refuse the destructive write and let the caller surface it: the local note is
 * never lost, it simply has not found a home remotely yet.
 */
class RemoteNameCollisionException(
    val fileName: String,
    val existingSyncId: String?,
) : Exception("A different note already uses '$fileName' remotely")