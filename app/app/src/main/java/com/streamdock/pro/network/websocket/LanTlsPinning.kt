package com.streamdock.pro.network.websocket

import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

/**
 * Validación TLS 1.2/1.3 para certificados autofirmados en red LAN mediante
 * pinning de huella SHA-256 (TOFU en primera conexión o huella anunciada en el emparejamiento).
 *
 * Si la huella ya estaba fijada para este servidor y cambia, rechaza el handshake con
 * [CertificateException] (protección frente a ataques MitM).
 */
object LanTlsPinning {

    fun computeSha256Hex(derBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(derBytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.ROOT, "%02x", b))
        }
        return sb.toString()
    }

    fun normalizeFingerprint(raw: String?): String? {
        val cleaned = raw?.trim()?.replace(":", "")?.lowercase(Locale.ROOT).orEmpty()
        if (cleaned.length != 64 || !cleaned.all { it in '0'..'9' || it in 'a'..'f' }) {
            return null
        }
        return cleaned
    }

    @Throws(CertificateException::class)
    fun verifyLeafCertificate(
        cert: X509Certificate,
        pinnedOrExpectedFingerprint: String?,
        onTrustFirstUse: ((String) -> Unit)? = null,
    ): String {
        try {
            cert.checkValidity()
        } catch (e: Exception) {
            throw CertificateException("Server TLS certificate is expired or not yet valid", e)
        }

        val actualFp = computeSha256Hex(cert.encoded)
        val expectedFp = normalizeFingerprint(pinnedOrExpectedFingerprint)

        if (expectedFp != null) {
            val matches = MessageDigest.isEqual(
                actualFp.toByteArray(Charsets.US_ASCII),
                expectedFp.toByteArray(Charsets.US_ASCII),
            )
            if (!matches) {
                throw CertificateException(
                    "TLS SHA-256 fingerprint mismatch (possible MITM): " +
                        "expected=${expectedFp.take(12)}..., actual=${actualFp.take(12)}...",
                )
            }
        } else {
            // Trust-On-First-Use (TOFU): fijar la huella SHA-256 en la primera conexión segura
            onTrustFirstUse?.invoke(actualFp)
        }

        return actualFp
    }

    fun isTlsSecurityFailure(throwable: Throwable?): Boolean {
        var current = throwable
        while (current != null) {
            if (current is CertificateException || current is SSLException) {
                return true
            }
            current = current.cause
        }
        return false
    }

    fun createPinnedOkHttpClient(
        baseClient: OkHttpClient,
        pinnedOrExpectedFingerprint: String?,
        onTrustFirstUse: ((String) -> Unit)? = null,
    ): OkHttpClient {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            @Throws(CertificateException::class)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Server presented an empty certificate chain")
                verifyLeafCertificate(leaf, pinnedOrExpectedFingerprint, onTrustFirstUse)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }

        return baseClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            // La identidad del servidor LAN se verifica criptográficamente por la huella SHA-256
            // del certificado hoja (las IPs LAN cambian por DHCP mientras el certificado del PC permanece fijo).
            .hostnameVerifier { _, _ -> true }
            .build()
    }
}
