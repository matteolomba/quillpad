package org.qosp.notes.data.sync.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.qosp.notes.preferences.PreferenceRepository

/**
 * Export/import of sync settings as JSON.
 * Passwords are NEVER exported — the user re-enters them after import.
 */
object SyncSettingsIo {
    const val FORMAT_VERSION = 1

    /** Encrypted-string keys safe to export (no passwords). */
    val exportableStringKeys: Set<String> = setOf(
        PreferenceRepository.NEXTCLOUD_INSTANCE_URL,
        PreferenceRepository.STORAGE_LOCATION,
        PreferenceRepository.WEBDAV_URL_HOME,
        PreferenceRepository.WEBDAV_URL_AWAY,
        PreferenceRepository.WEBDAV_USERNAME,
        PreferenceRepository.WEBDAV_REMOTE_PATH,
        PreferenceRepository.WEBDAV_DETECTION_HOST,
        PreferenceRepository.WEBDAV_PINNED_CERT,
        PreferenceRepository.SMB_URL_HOME,
        PreferenceRepository.SMB_URL_AWAY,
        PreferenceRepository.SMB_DETECTION_HOST,
        PreferenceRepository.SMB_USERNAME,
        PreferenceRepository.SMB_DOMAIN,
        PreferenceRepository.SYNC_WIFI_SSIDS,
    )

    /** Enum preference keys (DataStore) exported by name. */
    val exportableEnumKeys: Set<String> = setOf(
        "cloud_service",
        "sync_mode",
        "background_sync",
        "sync_paused",
        "new_notes_syncable",
        "webdav_trust_mode",
        "trust_self_signed_certificate",
    )

    data class ImportData(
        val strings: Map<String, String>,
        val enums: Map<String, String>,
    )

    fun export(strings: Map<String, String>, enums: Map<String, String>): String {
        val safeStrings = strings.filterKeys { it in exportableStringKeys }
        val safeEnums = enums.filterKeys { it in exportableEnumKeys }
        return Json.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("formatVersion", JsonPrimitive(FORMAT_VERSION))
                put("strings", buildJsonObject {
                    safeStrings.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
                })
                put("enums", buildJsonObject {
                    safeEnums.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
                })
            }
        )
    }

    /** Strict parse: unknown keys or wrong version are rejected, never partially applied. */
    fun parse(json: String): ImportData {
        val root = try {
            Json.parseToJsonElement(json).jsonObject
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid settings file")
        }
        val version = root["formatVersion"]?.jsonPrimitive?.intOrNull
            ?: throw IllegalArgumentException("Missing format version")
        if (version != FORMAT_VERSION) throw IllegalArgumentException("Unsupported version $version")
        val stringsEl = root["strings"]?.jsonObject ?: throw IllegalArgumentException("Missing strings")
        val enumsEl = root["enums"]?.jsonObject ?: throw IllegalArgumentException("Missing enums")
        val strings = stringsEl.mapValues { (_, v) -> v.jsonPrimitive.content }
        val enums = enumsEl.mapValues { (_, v) -> v.jsonPrimitive.content }
        val unknownStrings = strings.keys - exportableStringKeys
        if (unknownStrings.isNotEmpty()) throw IllegalArgumentException("Unknown keys: ${unknownStrings.take(3).joinToString()}")
        val unknownEnums = enums.keys - exportableEnumKeys
        if (unknownEnums.isNotEmpty()) throw IllegalArgumentException("Unknown keys: ${unknownEnums.take(3).joinToString()}")
        if (strings.keys.any { it.contains("PASSWORD", ignoreCase = true) }) {
            throw IllegalArgumentException("Password keys are never imported")
        }
        return ImportData(strings, enums)
    }
}
