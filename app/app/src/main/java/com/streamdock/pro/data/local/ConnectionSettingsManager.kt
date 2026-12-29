package com.streamdock.pro.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.streamdock.pro.core.AppConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ConnectionSettingsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("connection_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_MODE = "connection_mode"
        private const val KEY_LAST_IP = "last_known_ip"
        private const val KEY_LAST_PORT = "last_known_port"
        private const val KEY_PAIRING_PIN = "pairing_pin"
        private const val KEY_DEVICE_TOKEN = "approved_device_token"
        private const val KEY_TLS_FP_PREFIX = "tls_pinned_fp_"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_UI_STYLE = "app_ui_style"
        private const val KEY_THEME_MODE = "app_theme_mode"

        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val PIN_KEY_ALIAS = "streamdock_pin_aes_v1"
        private const val ENC_PREFIX = "ks:"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128

        const val MODE_USB = "USB"
        const val MODE_WIFI = "WIFI"

        private fun getOrCreatePinKey(): SecretKey? = runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(PIN_KEY_ALIAS, null) as? SecretKey) ?: run {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    PIN_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }
        }.getOrNull()

        private fun encryptSecret(plain: String): String {
            val clean = plain.trim()
            if (clean.isEmpty()) return ""
            if (clean.startsWith(ENC_PREFIX)) return clean
            val key = getOrCreatePinKey() ?: return clean
            return runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(iv.size + encrypted.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
                ENC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
            }.getOrDefault(clean)
        }

        private fun decryptSecret(stored: String?): Pair<String, Boolean> {
            val clean = stored?.trim().orEmpty()
            if (clean.isEmpty()) return "" to false
            if (!clean.startsWith(ENC_PREFIX)) {
                // Legacy plaintext PIN: return value and flag for transparent migration
                return clean to true
            }
            val key = getOrCreatePinKey() ?: return "" to false
            val plain = runCatching {
                val raw = Base64.decode(clean.removePrefix(ENC_PREFIX), Base64.NO_WRAP)
                if (raw.size <= GCM_IV_LENGTH) return@runCatching ""
                val iv = raw.copyOfRange(0, GCM_IV_LENGTH)
                val ciphertext = raw.copyOfRange(GCM_IV_LENGTH, raw.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8).trim()
            }.getOrDefault("")
            return plain to false
        }
    }

    fun setConnectionMode(mode: String) {
        prefs.edit { putString(KEY_MODE, mode) }
    }

    fun getConnectionMode(): String {
        return prefs.getString(KEY_MODE, MODE_USB) ?: MODE_USB
    }

    fun setLastKnownServer(ip: String, port: Int) {
        prefs.edit {
            putString(KEY_LAST_IP, ip)
            putInt(KEY_LAST_PORT, port)
        }
    }

    fun getLastKnownIp(): String? {
        return prefs.getString(KEY_LAST_IP, null)
    }

    fun getLastKnownPort(): Int {
        return prefs.getInt(KEY_LAST_PORT, AppConfig.SERVER_PORT)
    }

    fun setPairingPin(pin: String) {
        prefs.edit { putString(KEY_PAIRING_PIN, encryptSecret(pin)) }
    }

    fun getPairingPin(): String {
        val (plain, needsMigration) = decryptSecret(prefs.getString(KEY_PAIRING_PIN, ""))
        if (needsMigration && plain.isNotEmpty()) {
            setPairingPin(plain)
        }
        return plain
    }

    /** Guarda el token secreto de 256 bits emitido por el PC tras aprobar este dispositivo (AES-256-GCM en Keystore). */
    fun setDeviceToken(token: String) {
        val clean = token.trim()
        prefs.edit {
            if (clean.isEmpty()) remove(KEY_DEVICE_TOKEN)
            else putString(KEY_DEVICE_TOKEN, encryptSecret(clean))
        }
    }

    /** Lee el token secreto de 256 bits del dispositivo (descifrado con Android Keystore). */
    fun getDeviceToken(): String {
        val (plain, needsMigration) = decryptSecret(prefs.getString(KEY_DEVICE_TOKEN, ""))
        if (needsMigration && plain.isNotEmpty()) {
            setDeviceToken(plain)
        }
        return plain
    }

    /** Guarda la huella SHA-256 fijada (TOFU/pinning) para el certificado TLS del servidor LAN. */
    fun setPinnedCertFingerprint(host: String, sha256Hex: String) {
        val normalizedHost = host.trim().lowercase()
        val normalizedFp = sha256Hex.trim().replace(":", "").lowercase()
        if (normalizedHost.isEmpty() || normalizedFp.length != 64) return
        prefs.edit { putString("$KEY_TLS_FP_PREFIX$normalizedHost", normalizedFp) }
    }

    fun getPinnedCertFingerprint(host: String): String? {
        val normalizedHost = host.trim().lowercase()
        if (normalizedHost.isEmpty()) return null
        return prefs.getString("$KEY_TLS_FP_PREFIX$normalizedHost", null)
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.length == 64 }
    }

    fun clearPinnedCertFingerprint(host: String) {
        val normalizedHost = host.trim().lowercase()
        if (normalizedHost.isEmpty()) return
        prefs.edit { remove("$KEY_TLS_FP_PREFIX$normalizedHost") }
    }

    fun setAppLanguageCode(code: String) {
        prefs.edit { putString(KEY_APP_LANGUAGE, code.trim().lowercase()) }
    }

    fun getAppLanguageCode(): String {
        return prefs.getString(KEY_APP_LANGUAGE, "auto")?.trim()?.lowercase() ?: "auto"
    }

    fun setUiStyleCode(code: String) {
        prefs.edit { putString(KEY_UI_STYLE, code.trim().lowercase()) }
    }

    fun getUiStyleCode(): String {
        return prefs.getString(KEY_UI_STYLE, "mac_studio")?.trim()?.lowercase() ?: "mac_studio"
    }

    fun setThemeModeCode(code: String) {
        prefs.edit { putString(KEY_THEME_MODE, code.trim().lowercase()) }
    }

    fun getThemeModeCode(): String {
        return prefs.getString(KEY_THEME_MODE, "dark")?.trim()?.lowercase() ?: "dark"
    }
}
