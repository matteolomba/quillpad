package org.qosp.notes.data.sync.webdav

import android.annotation.SuppressLint
import kotlinx.coroutines.flow.first
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.WebDavTrustMode
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class WebDavClientProvider(
    private val preferenceRepository: PreferenceRepository
) {

    private val systemClient: OkHttpClient by lazy { buildSystemClient() }
    private val trustAllClient: OkHttpClient by lazy { buildTrustAllClient() }

    // Cache for pinned clients keyed by pin value
    private val pinnedCache = mutableMapOf<String, OkHttpClient>()

    suspend fun getClient(): OkHttpClient {
        val mode = preferenceRepository.get<WebDavTrustMode>().first()
        val pin = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PINNED_CERT).first().trim()
        return getClientFor(mode, pin)
    }

    fun getClientFor(mode: WebDavTrustMode, pinnedHash: String?): OkHttpClient {
        return when (mode) {
            WebDavTrustMode.TRUST_ALL -> trustAllClient
            WebDavTrustMode.PINNED -> {
                val pin = pinnedHash?.trim().orEmpty()
                if (pin.isEmpty()) {
                    systemClient
                } else if (pin.startsWith("sha256/")) {
                    getOrCreatePinnerClient(pin)
                } else {
                    getOrCreateFingerprintClient(pin)
                }
            }
            WebDavTrustMode.SYSTEM -> systemClient
        }
    }

    private fun buildSystemClient(): OkHttpClient {
        val interceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
            redactHeader("Cookie")
        }
        return OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @SuppressLint("TrustAllX509TrustManager", "CustomX509TrustManager")
    private fun buildTrustAllClient(): OkHttpClient {
        val interceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
        }
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        })
        val sslContext = SSLContext.getInstance("SSL")
        sslContext.init(null, trustAll, SecureRandom())
        return OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun getOrCreatePinnerClient(pin: String): OkHttpClient {
        return pinnedCache.getOrPut("pinner:$pin") {
            val interceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization")
            }
            // pin is like "sha256/AAAAAAAA..." — need domain; use wildcard pinner that matches any host
            // Extract host later? For now apply to all hosts via pattern "**"
            // Actually CertificatePinner needs host pattern; we add pin for "**" not valid — so we add for any host by using
            // pinner that will be checked manually. Simpler: use pinner with common pattern and also trustAll fallback?
            // Approach: build pinner for "*" and rely on OkHttp checking; if host doesn't match pattern, it won't check.
            // Workaround: use custom TrustManager that verifies pin instead, to avoid host pattern issue.
            // So delegate to fingerprint logic after converting base64 to hex
            val hex = try {
                val b64 = pin.removePrefix("sha256/")
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                bytes.joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                pin
            }
            buildFingerprintClient(hex)
        }
    }

    private fun getOrCreateFingerprintClient(hexPin: String): OkHttpClient {
        return pinnedCache.getOrPut("fp:$hexPin") {
            buildFingerprintClient(hexPin)
        }
    }

    @SuppressLint("TrustAllX509TrustManager", "CustomX509TrustManager")
    private fun buildFingerprintClient(hexPin: String): OkHttpClient {
        val normalizedPin = hexPin.replace(":", "").replace(" ", "").lowercase()
        val interceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
        }

        val pinningTrustManager = object : X509TrustManager {
            private val systemTm: X509TrustManager by lazy {
                val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
                tmf.init(null as java.security.KeyStore?)
                tmf.trustManagers.first { it is X509TrustManager } as X509TrustManager
            }

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                systemTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                // First validate with system trust; if fails due to self-signed, still check pin
                var systemError: CertificateException? = null
                try {
                    systemTm.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    systemError = e
                }
                // Check pin against leaf cert
                val leaf = chain.firstOrNull() ?: throw systemError ?: CertificateException("Empty chain")
                val digest = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                val hex = digest.joinToString("") { "%02x".format(it) }
                if (hex.lowercase() == normalizedPin) {
                    return // pin matches, accept even if system trust failed
                }
                // Also try SPKI pin (like OkHttp): hash of SubjectPublicKeyInfo
                try {
                    val spki = MessageDigest.getInstance("SHA-256").digest(leaf.publicKey.encoded)
                    val spkiHex = spki.joinToString("") { "%02x".format(it) }
                    if (spkiHex.lowercase() == normalizedPin) return
                    val spkiB64 = android.util.Base64.encodeToString(spki, android.util.Base64.NO_WRAP)
                    // If pin was base64 originally, comparison already handled; no need
                } catch (_: Exception) { }
                // Pin mismatch → throw original error or pin error
                throw CertificateException("Certificate pin mismatch. Expected $normalizedPin, got $hex")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(pinningTrustManager), SecureRandom())
        return OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .sslSocketFactory(sslContext.socketFactory, pinningTrustManager)
            .hostnameVerifier { _, _ -> true } // pinning covers hostname verification; keep permissive for self-signed
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
