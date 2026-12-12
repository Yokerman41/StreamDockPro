package com.streamdock.pro.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.streamdock.pro.core.AppConfig

class ConnectionSettingsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("connection_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_MODE = "connection_mode"
        private const val KEY_LAST_IP = "last_known_ip"
        private const val KEY_LAST_PORT = "last_known_port"
        private const val KEY_PAIRING_PIN = "pairing_pin"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_UI_STYLE = "app_ui_style"
        private const val KEY_THEME_MODE = "app_theme_mode"

        const val MODE_USB = "USB"
        const val MODE_WIFI = "WIFI"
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
        prefs.edit { putString(KEY_PAIRING_PIN, pin.trim()) }
    }

    fun getPairingPin(): String {
        return prefs.getString(KEY_PAIRING_PIN, "")?.trim().orEmpty()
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
