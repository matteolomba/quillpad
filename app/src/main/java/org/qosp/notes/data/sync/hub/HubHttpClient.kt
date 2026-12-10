package org.qosp.notes.data.sync.hub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** HTTP failure from sync-hub; [status] is the HTTP status or 0 for transport errors. */
open class HubHttpException(
    val status: Int,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** 409 from sync-hub; [documentJson] is the current server document, if any. */
class HubConflictException(
    documentJson: String?,
) : HubHttpException(409, "conflict_revision") {
    val documentJson: String? = documentJson
}

/**
 * Minimal OkHttp wrapper for the sync-hub v1 API. Every call has explicit
 * timeouts; writes carry a caller-supplied Idempotency-Key.
 */
class HubHttpClient(
    private val config: SyncHubConfig,
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun get(path: String): String = execute(
        Request.Builder()
            .url(config.baseUrl + path)
            .header("Authorization", config.authHeader)
            .get()
            .build()
    )

    suspend fun head(path: String): Boolean {
        val request = Request.Builder()
            .url(config.baseUrl + path)
            .header("Authorization", config.authHeader)
            .head()
            .build()
        return try {
            withContext(Dispatchers.IO) { client.newCall(request).execute().use { it.code == 200 } }
        } catch (e: IOException) {
            throw HubHttpException(0, "network error: ${e.message}", e)
        }
    }

    suspend fun putJson(path: String, body: String, idempotencyKey: String): String = execute(
        Request.Builder()
            .url(config.baseUrl + path)
            .header("Authorization", config.authHeader)
            .header("Idempotency-Key", idempotencyKey)
            .put(body.toRequestBody("application/json".toMediaType()))
            .build()
    )

    suspend fun deleteJson(path: String, body: String, idempotencyKey: String): String = execute(
        Request.Builder()
            .url(config.baseUrl + path)
            .header("Authorization", config.authHeader)
            .header("Idempotency-Key", idempotencyKey)
            .delete(body.toRequestBody("application/json".toMediaType()))
            .build()
    )

    suspend fun putBytes(path: String, bytes: ByteArray, idempotencyKey: String) {
        execute(
            Request.Builder()
                .url(config.baseUrl + path)
                .header("Authorization", config.authHeader)
                .header("Idempotency-Key", idempotencyKey)
                .put(bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build(),
            throwOnConflict = false,
        )
    }

    suspend fun getBytes(path: String): ByteArray? {
        val request = Request.Builder()
            .url(config.baseUrl + path)
            .header("Authorization", config.authHeader)
            .get()
            .build()
        return try {
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use { response ->
                    if (response.code == 404) null else response.body?.bytes()
                }
            }
        } catch (e: IOException) {
            throw HubHttpException(0, "network error: ${e.message}", e)
        }
    }

    private suspend fun execute(request: Request, throwOnConflict: Boolean = true): String {
        return try {
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    when {
                        response.code in 200..299 -> body
                        response.code == 409 && throwOnConflict -> throw HubConflictException(body)
                        else -> throw HubHttpException(response.code, "HTTP ${response.code}: $body")
                    }
                }
            }
        } catch (e: HubHttpException) {
            throw e
        } catch (e: IOException) {
            throw HubHttpException(0, "network error: ${e.message}", e)
        }
    }

    companion object {
        const val TIMEOUT_SECONDS = 30L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
