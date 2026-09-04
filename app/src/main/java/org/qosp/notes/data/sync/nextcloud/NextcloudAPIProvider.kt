package org.qosp.notes.data.sync.nextcloud

import android.annotation.SuppressLint
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.TrustSelfSignedCertificate
import retrofit2.Retrofit
import retrofit2.create
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class NextcloudAPIProvider(private val preferenceRepository: PreferenceRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    // Cache keyed by trust mode + timeout so settings changes take effect immediately.
    private val apiCache = mutableMapOf<String, NextcloudAPI>()
    private val cacheMutex = kotlinx.coroutines.sync.Mutex()

    private fun builder(): Retrofit.Builder = Retrofit.Builder()
        .baseUrl("http://localhost/") // Since the URL is configurable by the user we set it later during the request
        .addConverterFactory(
            json.asConverterFactory("application/json".toMediaType())
        )

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun getAPI(): NextcloudAPI {
        val preference = preferenceRepository.get<TrustSelfSignedCertificate>().first()
        val timeout = preferenceRepository.get<org.qosp.notes.preferences.SyncTimeout>().first()
        val key = "${preference.name}|${timeout.name}"
        cacheMutex.withLock {
            apiCache[key]?.let { return it }
        }
        val api: NextcloudAPI = when (preference) {
            TrustSelfSignedCertificate.YES ->
                builder().client(createSelfSignedTrustingClient(timeout.connectSec, timeout.opSec)).build().create()
            TrustSelfSignedCertificate.NO ->
                builder().client(createDefaultClient(timeout.connectSec, timeout.opSec)).build().create()
        }
        cacheMutex.withLock { apiCache[key] = api }
        return api
    }
    private fun createDefaultClient(connectSec: Long, opSec: Long): OkHttpClient {
        val interceptor = HttpLoggingInterceptor()
        interceptor.setLevel(HttpLoggingInterceptor.Level.BASIC)
        interceptor.redactHeader("Authorization")
        interceptor.redactHeader("Cookie")
        interceptor.redactHeader("Set-Cookie")

        return OkHttpClient.Builder().addInterceptor(interceptor)
            .connectTimeout(connectSec, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(opSec, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(opSec, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    @SuppressLint("TrustAllX509TrustManager")
    private fun createSelfSignedTrustingClient(connectSec: Long, opSec: Long): OkHttpClient {
        val interceptor = HttpLoggingInterceptor()
        interceptor.setLevel(HttpLoggingInterceptor.Level.BASIC)
        interceptor.redactHeader("Authorization")
        interceptor.redactHeader("Cookie")
        interceptor.redactHeader("Set-Cookie")

        // Create a trust manager that accepts all certificates
        val trustAllCerts = arrayOf<TrustManager>(
            @SuppressLint("CustomX509TrustManager")
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            })

        // Create SSL context that uses our custom trust manager
        val sslContext = SSLContext.getInstance("SSL")
        sslContext.init(null, trustAllCerts, SecureRandom())

        return OkHttpClient.Builder().addInterceptor(interceptor)
            .sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true } // Accept all hostnames
            .connectTimeout(connectSec, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(opSec, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(opSec, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}
