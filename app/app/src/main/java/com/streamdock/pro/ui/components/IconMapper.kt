package com.streamdock.pro.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

object IconMapper {
    const val BASE64_IMAGE_PREFIX = "data:image/"

    /** Presupuesto máximo de caché LRU en KiB (16 MiB) para bitmaps decodificados. */
    private const val MAX_BITMAP_CACHE_KB = 16 * 1024

    private val bitmapCache = object : LruCache<String, ImageBitmap>(MAX_BITMAP_CACHE_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            val bytes = value.width.toLong() * value.height.toLong() * 4L
            return (bytes / 1024L).toInt().coerceAtLeast(1)
        }
    }

    /**
     * Catálogo híbrido (Opción 2):
     * - 10 logos vectoriales de marca (Spotify, OBS, TikTok, Voicemeeter, YouTube, Twitch, WhatsApp, Google, ChatGPT, Discord)
     * - Vectores limpios de acción para categorías, subcategorías y botones.
     */
    private val iconMap: Map<String, ImageVector?> by lazy {
        mapOf(
            "none" to null,
            "default" to Icons.Default.RadioButtonChecked,
            "home" to Icons.Default.Home,

            // Brand Vector Logos (Option 2 Hybrid + 58 Popular Web Presets)
            "spotify" to BrandVectorIcons.Spotify,
            "obs" to BrandVectorIcons.Obs,
            "tiktok" to BrandVectorIcons.TikTok,
            "voicemeeter" to BrandVectorIcons.Voicemeeter,
            "youtube" to BrandVectorIcons.YouTube,
            "twitch" to BrandVectorIcons.Twitch,
            "whatsapp" to BrandVectorIcons.WhatsApp,
            "google" to BrandVectorIcons.Google,
            "chatgpt" to BrandVectorIcons.ChatGPT,
            "discord" to BrandVectorIcons.Discord,
            "kick" to BrandVectorIcons.Kick,
            "netflix" to BrandVectorIcons.Netflix,
            "primevideo" to BrandVectorIcons.PrimeVideo,
            "disneyplus" to BrandVectorIcons.DisneyPlus,
            "ytmusic" to BrandVectorIcons.YtMusic,
            "instagram" to BrandVectorIcons.Instagram,
            "facebook" to BrandVectorIcons.Facebook,
            "x_twitter" to BrandVectorIcons.XTwitter,
            "twitter" to BrandVectorIcons.XTwitter,
            "reddit" to BrandVectorIcons.Reddit,
            "telegram" to BrandVectorIcons.Telegram,
            "linkedin" to BrandVectorIcons.LinkedIn,
            "pinterest" to BrandVectorIcons.Pinterest,
            "gemini" to BrandVectorIcons.Gemini,
            "claude" to BrandVectorIcons.Claude,
            "perplexity" to BrandVectorIcons.Perplexity,
            "deepseek" to BrandVectorIcons.DeepSeek,
            "copilot" to BrandVectorIcons.Copilot,
            "gmail" to BrandVectorIcons.Gmail,
            "outlook" to BrandVectorIcons.Outlook,
            "gdrive" to BrandVectorIcons.GDrive,
            "gcalendar" to BrandVectorIcons.GCalendar,
            "notion" to BrandVectorIcons.Notion,
            "canva" to BrandVectorIcons.Canva,
            "figma" to BrandVectorIcons.Figma,
            "github" to BrandVectorIcons.GitHub,
            "bing" to BrandVectorIcons.Bing,
            "duckduckgo" to BrandVectorIcons.DuckDuckGo,
            "brave" to BrandVectorIcons.Brave,
            "yahoo" to BrandVectorIcons.Yahoo,
            "wikipedia" to BrandVectorIcons.Wikipedia,
            "translate" to BrandVectorIcons.Translate,
            "deepl" to BrandVectorIcons.DeepL,
            "gmaps" to BrandVectorIcons.GMaps,
            "speedtest" to BrandVectorIcons.Speedtest,
            "steam" to BrandVectorIcons.Steam,
            "epicgames" to BrandVectorIcons.EpicGames,
            "xbox" to BrandVectorIcons.Xbox,
            "playstation" to BrandVectorIcons.PlayStation,
            "nintendo" to BrandVectorIcons.Nintendo,
            "roblox" to BrandVectorIcons.Roblox,
            "gog" to BrandVectorIcons.Gog,
            "geforcenow" to BrandVectorIcons.GeForceNow,
            "amazon" to BrandVectorIcons.Amazon,
            "mercadolibre" to BrandVectorIcons.MercadoLibre,
            "aliexpress" to BrandVectorIcons.AliExpress,
            "temu" to BrandVectorIcons.Temu,
            "ebay" to BrandVectorIcons.Ebay,
            "shein" to BrandVectorIcons.Shein,
            "walmart" to BrandVectorIcons.Walmart,
            "etsy" to BrandVectorIcons.Etsy,

            // Audio / Mixer / Soundboard
            "audio_pc" to Icons.Default.MusicNote,
            "music" to Icons.Default.MusicNote,
            "sliders" to Icons.Default.Tune,
            "fader" to Icons.Default.Tune,
            "mixer" to Icons.Default.Equalizer,
            "cable" to Icons.Default.Cable,
            "vol_up" to Icons.AutoMirrored.Filled.VolumeUp,
            "vol_down" to Icons.AutoMirrored.Filled.VolumeDown,
            "mute" to Icons.AutoMirrored.Filled.VolumeOff,
            "mic" to Icons.Default.Mic,
            "mic_off" to Icons.Default.MicOff,
            "headphones" to Icons.Default.Headphones,
            "soundboard" to Icons.Default.GraphicEq,
            "sfx" to Icons.Default.GraphicEq,
            "dice" to Icons.Default.Casino,
            "random" to Icons.Default.Casino,
            "cycle" to Icons.Default.Sync,

            // Multimedia
            "play" to Icons.Default.PlayArrow,
            "pause" to Icons.Default.Pause,
            "play_pause" to Icons.Default.PlayArrow,
            "stop" to Icons.Default.Stop,
            "stop_all" to Icons.Default.StopCircle,
            "next" to Icons.Default.SkipNext,
            "prev" to Icons.Default.SkipPrevious,

            // Streaming / OBS / TikTok LIVE
            "stream" to Icons.Default.Stream,
            "record" to Icons.Default.FiberManualRecord,
            "layers" to Icons.Default.Layers,
            "scene" to Icons.Default.Layers,
            "replay" to Icons.Default.Replay,
            "camera" to Icons.Default.CameraAlt,
            "star" to Icons.Default.Star,
            "sparkles" to Icons.Default.AutoAwesome,
            "users" to Icons.Default.Group,
            "gift" to Icons.Default.CardGiftcard,
            "chart" to Icons.Default.BarChart,
            "poll" to Icons.Default.BarChart,
            "monitor" to Icons.Default.BarChart,
            "target" to Icons.Default.TrackChanges,
            "goal" to Icons.Default.TrackChanges,
            "eye" to Icons.Default.Visibility,
            "tv" to Icons.Default.Tv,

            // Apps / Ventanas / Teclado / Navegación
            "launch" to Icons.AutoMirrored.Filled.Launch,
            "rocket" to Icons.Default.RocketLaunch,
            "apps" to Icons.Default.Apps,
            "window" to Icons.Default.WebAsset,
            "win_min" to Icons.Default.Minimize,
            "win_max" to Icons.Default.OpenInFull,
            "win_close" to Icons.Default.Close,
            "desktop" to Icons.Default.DesktopWindows,
            "computer" to Icons.Default.Computer,
            "keyboard" to Icons.Default.Keyboard,
            "folder" to Icons.Default.Folder,
            "page" to Icons.Default.Description,

            // Sistema / Macros / Utilidades
            "settings" to Icons.Default.Settings,
            "lock" to Icons.Default.Lock,
            "sleep" to Icons.Default.Bedtime,
            "reboot" to Icons.Default.RestartAlt,
            "power" to Icons.Default.PowerSettingsNew,
            "bolt" to Icons.Default.Bolt,
            "macro" to Icons.Default.Bolt,
            "globe" to Icons.Default.Language,
            "web" to Icons.Default.Language,
            "public" to Icons.Default.Public,
            "terminal" to Icons.Default.Terminal,
            "chat" to Icons.AutoMirrored.Filled.Chat,
            "game" to Icons.Default.VideogameAsset,
            "copy" to Icons.Default.ContentCopy,
            "screenshot" to Icons.Default.Crop,
            "info" to Icons.Default.Info,
            "warning" to Icons.Default.Warning,
            "error" to Icons.Default.Error,
        )
    }

    /** Compatibilidad hacia atrás para botones antiguos que guardaron emojis crudos como iconName. */
    private val legacyEmojiAliases: Map<String, String> = mapOf(
        "🔊" to "vol_up",
        "🔉" to "vol_down",
        "🔇" to "mute",
        "🎚" to "sliders",
        "🎚️" to "sliders",
        "🎛" to "voicemeeter",
        "🎛️" to "voicemeeter",
        "🎙" to "mic",
        "🎙️" to "mic",
        "🎧" to "headphones",
        "🔌" to "cable",
        "🎲" to "dice",
        "🎵" to "audio_pc",
        "🟢" to "spotify",
        "🎥" to "obs",
        "🔴" to "record",
        "▶" to "play",
        "▶️" to "play",
        "⏯" to "play",
        "⏯️" to "play",
        "⏸" to "pause",
        "⏸️" to "pause",
        "⏹" to "stop",
        "⏹️" to "stop",
        "⏭" to "next",
        "⏭️" to "next",
        "⏮" to "prev",
        "⏮️" to "prev",
        "🟣" to "twitch",
        "🔍" to "google",
        "💬" to "chatgpt",
        "📱" to "whatsapp",
        "🌐" to "globe",
        "🚀" to "rocket",
        "🪟" to "window",
        "⌨" to "keyboard",
        "⌨️" to "keyboard",
        "📄" to "page",
        "📁" to "folder",
        "📂" to "folder",
        "⚙" to "settings",
        "⚙️" to "settings",
        "🔒" to "lock",
        "🌙" to "sleep",
        "🔄" to "reboot",
        "⚡" to "bolt",
        "🖥️" to "desktop",
        "🖥" to "desktop",
        "📊" to "chart",
        "⭐" to "star",
        "🎁" to "gift",
        "🎯" to "target",
        "👁" to "eye",
        "👁️" to "eye",
        "👏" to "soundboard",
        "🎬" to "layers",
    )

    /** Lista ordenada y curada para el selector manual de iconos (sin alias duplicados). */
    private val curatedIconNames: List<String> = listOf(
        // Logos de marca primero
        "spotify", "obs", "tiktok", "voicemeeter", "youtube", "twitch", "whatsapp", "google", "chatgpt", "discord",
        // Audio, Mixer y Soundboard
        "audio_pc", "sliders", "mixer", "cable", "vol_up", "vol_down", "mute", "mic", "mic_off", "headphones",
        "soundboard", "dice", "cycle",
        // Reproducción
        "play", "pause", "stop", "stop_all", "prev", "next",
        // Streaming y LIVE
        "stream", "record", "layers", "replay", "camera", "star", "sparkles", "users", "gift", "chart", "target", "eye",
        // Apps, Ventanas y Navegación
        "bolt", "rocket", "launch", "apps", "window", "win_min", "win_max", "win_close", "desktop", "computer",
        "keyboard", "folder", "page", "home",
        // Web y Sistema
        "globe", "terminal", "settings", "lock", "sleep", "reboot", "power", "game", "tv", "chat",
        "copy", "screenshot", "info", "warning", "error",
    )

    fun isBase64Icon(iconName: String?): Boolean {
        if (iconName.isNullOrBlank()) return false
        return iconName.startsWith(BASE64_IMAGE_PREFIX, ignoreCase = true)
    }

    private fun cacheKeyFor(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    /** Consulta rápida solo en memoria (no decodifica en el hilo principal). */
    fun getCachedBitmap(iconName: String?): ImageBitmap? {
        if (!isBase64Icon(iconName)) return null
        return bitmapCache.get(cacheKeyFor(iconName!!))
    }

    /**
     * Decodifica un icono Base64 fuera del hilo principal (`Dispatchers.Default`)
     * y lo guarda en la caché LRU acotada por memoria.
     */
    suspend fun decodeBitmapAsync(iconName: String?): ImageBitmap? {
        if (!isBase64Icon(iconName)) return null
        val raw = iconName!!
        val key = cacheKeyFor(raw)
        bitmapCache.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            decodeAndCache(raw, key)
        }
    }

    /**
     * Decodifica un icono PNG/WebP en Base64 enviado por el servidor o el editor de PC
     * (p.ej. iconos extraídos de ejecutables `.exe`) y lo almacena en caché LRU.
     */
    fun getBitmap(iconName: String?): ImageBitmap? {
        if (!isBase64Icon(iconName)) return null
        val raw = iconName!!
        val key = cacheKeyFor(raw)
        bitmapCache.get(key)?.let { return it }
        return decodeAndCache(raw, key)
    }

    private fun decodeAndCache(raw: String, cacheKey: String): ImageBitmap? {
        bitmapCache.get(cacheKey)?.let { return it }
        return try {
            val base64Part = raw.substringAfter("base64,", missingDelimiterValue = raw)
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val trimmed = trimTransparentBorder(decoded)
            if (trimmed !== decoded) {
                decoded.recycle()
            }
            val bmp = trimmed.asImageBitmap()
            bitmapCache.put(cacheKey, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Si el icono PNG enviado desde Windows trae márgenes transparentes alrededor
     * (típico de iconos Win32 dentro de un lienzo mayor), recorta el área útil para que
     * el icono se vea grande y aproveche todo el espacio del botón en la app.
     */
    private fun trimTransparentBorder(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 16 || height <= 16) return source

        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        var top = height
        var left = width
        var right = -1
        var bottom = -1

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 12) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }

        if (right < left || bottom < top) return source
        val croppedW = right - left + 1
        val croppedH = bottom - top + 1
        if (croppedW >= width * 0.92f && croppedH >= height * 0.92f) return source

        return Bitmap.createBitmap(source, left, top, croppedW, croppedH)
    }

    fun getIcon(name: String?): ImageVector? {
        if (name.isNullOrBlank() || isBase64Icon(name)) return null
        val trimmed = name.trim()
        val key = legacyEmojiAliases[trimmed] ?: trimmed.lowercase()
        return iconMap[key]
    }

    /**
     * Resuelve el icono vectorial de un botón: usa `iconName` si está definido y, cuando
     * el servidor o el editor envía `"default"` / `"none"` con una acción configurada,
     * infiere automáticamente el icono adecuado según `actionType` y `actionValue`.
     */
    fun getIconForButton(
        iconName: String?,
        actionType: String? = null,
        actionValue: String? = null,
    ): ImageVector? {
        if (isBase64Icon(iconName)) return null
        val trimmed = iconName?.trim().orEmpty()
        val normalized = (legacyEmojiAliases[trimmed] ?: trimmed.lowercase())
        if (normalized.isNotEmpty() && normalized != "none" && normalized != "default") {
            iconMap[normalized]?.let { return it }
        }
        val inferredName = inferIconNameForAction(actionType, actionValue)
        if (inferredName != null) {
            return iconMap[inferredName]
        }
        return if (normalized == "default") iconMap["default"] else null
    }

    fun inferIconNameForAction(actionType: String?, actionValue: String?): String? {
        val type = actionType?.trim()?.uppercase() ?: return null
        val rawValue = actionValue?.trim().orEmpty()
        val value = rawValue.uppercase()
        return when (type) {
            "MEDIA_CONTROL" -> when {
                value.startsWith("VOLUME_SLIDER_") -> if (value.contains("SPOTIFY")) "spotify" else "sliders"
                value == "SPOTIFY_OPEN" || value == "SPOTIFY_PLAY_PAUSE" -> "spotify"
                value == "PLAY_PAUSE" -> "play"
                value == "NEXT_TRACK" || value == "SPOTIFY_NEXT" -> "next"
                value == "PREV_TRACK" || value == "SPOTIFY_PREV" -> "prev"
                value == "VOLUME_UP" || value == "SPOTIFY_VOL_UP" -> "vol_up"
                value == "VOLUME_DOWN" || value == "SPOTIFY_VOL_DOWN" -> "vol_down"
                value == "VOLUME_MUTE" || value == "SPOTIFY_MUTE" -> "mute"
                value == "SPOTIFY_STOP" -> "stop"
                value.startsWith("SPOTIFY_") -> "spotify"
                else -> "audio_pc"
            }
            "OPEN_URL" -> {
                val lower = rawValue.lowercase()
                when {
                    lower.contains("music.youtube") -> "ytmusic"
                    lower.contains("youtube.com") || lower.contains("youtu.be") -> "youtube"
                    lower.contains("twitch.tv") -> "twitch"
                    lower.contains("kick.com") -> "kick"
                    lower.contains("netflix.com") -> "netflix"
                    lower.contains("primevideo.com") -> "primevideo"
                    lower.contains("disneyplus.com") -> "disneyplus"
                    lower.contains("spotify.com") -> "spotify"
                    lower.contains("tiktok.com") -> "tiktok"
                    lower.contains("whatsapp.com") -> "whatsapp"
                    lower.contains("instagram.com") -> "instagram"
                    lower.contains("facebook.com") || lower.contains("fb.com") -> "facebook"
                    lower.contains("twitter.com") || lower.contains("://x.com") || lower.contains("www.x.com") || lower == "x.com" -> "x_twitter"
                    lower.contains("reddit.com") -> "reddit"
                    lower.contains("discord.com") || lower.contains("discord.gg") -> "discord"
                    lower.contains("telegram.org") || lower.contains("t.me") -> "telegram"
                    lower.contains("linkedin.com") -> "linkedin"
                    lower.contains("pinterest.com") -> "pinterest"
                    lower.contains("chatgpt.com") || lower.contains("openai.com") -> "chatgpt"
                    lower.contains("gemini.google") -> "gemini"
                    lower.contains("claude.ai") -> "claude"
                    lower.contains("perplexity.ai") -> "perplexity"
                    lower.contains("deepseek.com") -> "deepseek"
                    lower.contains("copilot.microsoft") -> "copilot"
                    lower.contains("mail.google") || lower.contains("gmail.com") -> "gmail"
                    lower.contains("outlook.") || lower.contains("hotmail.") -> "outlook"
                    lower.contains("drive.google") -> "gdrive"
                    lower.contains("calendar.google") -> "gcalendar"
                    lower.contains("notion.so") || lower.contains("notion.site") -> "notion"
                    lower.contains("canva.com") -> "canva"
                    lower.contains("figma.com") -> "figma"
                    lower.contains("github.com") -> "github"
                    lower.contains("translate.google") -> "translate"
                    lower.contains("maps.google") -> "gmaps"
                    lower.contains("bing.com") -> "bing"
                    lower.contains("duckduckgo.com") -> "duckduckgo"
                    lower.contains("search.brave") || lower.contains("brave.com") -> "brave"
                    lower.contains("yahoo.") -> "yahoo"
                    lower.contains("wikipedia.org") -> "wikipedia"
                    lower.contains("deepl.com") -> "deepl"
                    lower.contains("speedtest.net") -> "speedtest"
                    lower.contains("steampowered.com") || lower.contains("steamcommunity.com") -> "steam"
                    lower.contains("epicgames.com") -> "epicgames"
                    lower.contains("xbox.com") -> "xbox"
                    lower.contains("playstation.com") -> "playstation"
                    lower.contains("nintendo.com") -> "nintendo"
                    lower.contains("roblox.com") -> "roblox"
                    lower.contains("gog.com") -> "gog"
                    lower.contains("geforcenow.com") -> "geforcenow"
                    lower.contains("amazon.") -> "amazon"
                    lower.contains("mercadolibre") || lower.contains("mercadolivre") -> "mercadolibre"
                    lower.contains("aliexpress.") -> "aliexpress"
                    lower.contains("temu.com") -> "temu"
                    lower.contains("ebay.") -> "ebay"
                    lower.contains("shein.") -> "shein"
                    lower.contains("walmart.") -> "walmart"
                    lower.contains("etsy.com") -> "etsy"
                    lower.contains("google.com") -> "google"
                    else -> "globe"
                }
            }
            "AUDIO_MIXER" -> when {
                value.startsWith("SLIDER:") -> "sliders"
                value.startsWith("CYCLE_DEFAULT_OUTPUT") -> "cycle"
                value.startsWith("SET_DEFAULT_INPUT") -> "mic"
                value.startsWith("SET_DEFAULT_OUTPUT") -> if (value.contains("CABLE") || value.contains("VB-AUDIO")) "cable" else "headphones"
                value.contains("MUTE") -> "mute"
                value.contains("VOL_UP") -> "vol_up"
                value.contains("VOL_DOWN") -> "vol_down"
                else -> "mixer"
            }
            "SOUNDBOARD" -> when {
                value == "STOP_ALL" -> "stop_all"
                value.startsWith("RANDOM:") -> "dice"
                else -> "soundboard"
            }
            "VOICEMEETER" -> when {
                value.startsWith("VOLUME_SLIDER_VM_") -> "sliders"
                value.contains("RESTART") -> "reboot"
                value.contains("MUTE") && value.contains("STRIP[0]") -> "mic_off"
                value.contains("MUTE") -> "mute"
                value.contains("STRIP[0]") -> "mic"
                value.contains("OUTPUT_B") || value.contains(".B1") || value.contains(".B2") -> "stream"
                else -> "voicemeeter"
            }
            "SYSTEM_COMMAND" -> when (value) {
                "LOCK_WORKSTATION" -> "lock"
                "SHOW_DESKTOP" -> "desktop"
                "SLEEP" -> "sleep"
                "REBOOT" -> "reboot"
                "SHUTDOWN" -> "power"
                else -> "settings"
            }
            "KEYBOARD_HOTKEY" -> when (value) {
                "CTRL+SHIFT+M" -> "mic_off"
                "CTRL+SHIFT+D" -> "mute"
                "WIN+SHIFT+S", "PRINTSCREEN", "WIN+PRINTSCREEN", "ALT+PRINTSCREEN" -> "screenshot"
                "CTRL+C", "CTRL+V", "CTRL+X" -> "copy"
                else -> if (value.isNotEmpty()) "keyboard" else null
            }
            "OBS_SCENE_SWITCH" -> when {
                value == "START_RECORD" || value == "STOP_RECORD" || value == "TOGGLE_RECORD" || value.startsWith("SELIVE_RECORD:") -> "record"
                value == "START_STREAM" || value == "STOP_STREAM" || value == "TOGGLE_STREAM" || value.startsWith("SELIVE_MULTISTREAM_TOGGLE:") -> "stream"
                value == "PAUSE_RECORD" || value == "TOGGLE_RECORD_PAUSE" -> "pause"
                value == "TOGGLE_MUTE" || value == "SELIVE_MUTE_ALERTS" || value.contains("MUTE") -> "mic_off"
                value == "SELIVE_SKIP_ALERT" -> "next"
                value == "SELIVE_RELOAD_OVERLAYS" -> "refresh"
                value.startsWith("SOURCE_TOGGLE:") || value.startsWith("SELIVE_SOURCE_TOGGLE:") -> "eye"
                value.startsWith("SELIVE_SOURCE_LOCK:") -> "lock"
                value.startsWith("SELIVE_SCENE:") -> "layers"
                value.contains("REPLAY") -> "replay"
                value.contains("STUDIO") -> "obs"
                else -> "layers"
            }
            "TIKTOK_LIVE_STUDIO" -> when {
                value == "LIVE_START_END" -> "tiktok"
                value == "LIVE_PAUSE_RESUME" -> "pause"
                value == "TOGGLE_RECORD" -> "record"
                value == "TOGGLE_MIC" -> "mic_off"
                value == "TOGGLE_AUDIO" -> "mute"
                value == "HIGHLIGHT" -> "star"
                value == "CO_HOST" || value == "MULTI_GUEST" -> "users"
                value == "TREASURE_BOX" || value == "GOODY_BAG" || value == "VIEWER_WISHES" -> "gift"
                value == "VOTE" || value.startsWith("VOTE:") -> "chart"
                value == "LIVE_GOAL" -> "target"
                value == "SOUND_EFFECT" || value.startsWith("SOUND_EFFECT:") -> "soundboard"
                value == "VIBE" || value.startsWith("VIBE:") -> "audio_pc"
                value == "CAMERA_EFFECTS" || value.startsWith("CAMERA_EFFECT:") -> "sparkles"
                value == "AUDIO_FILTER" || value.startsWith("AUDIO_FILTER:") -> "sliders"
                value.startsWith("MIC_MUTE:") || value.startsWith("MIC_VOL:") -> "mic_off"
                value.startsWith("AUDIO_MUTE:") || value.startsWith("AUDIO_VOL:") -> "mute"
                value.startsWith("SCENE:") -> "layers"
                value.startsWith("SOURCE_TOGGLE:") -> "eye"
                else -> "tiktok"
            }
            "LAUNCH_APP", "LAUNCH_SHORTCUT" -> when {
                value.startsWith("WIN_MINIMIZE") -> "win_min"
                value.startsWith("WIN_MAXIMIZE") -> "win_max"
                value.startsWith("WIN_CLOSE") -> "win_close"
                value.contains("SPOTIFY") -> "spotify"
                value.contains("OBS") -> "obs"
                value.contains("TIKTOK") -> "tiktok"
                value.contains("DISCORD") -> "discord"
                value.contains("VOICEMEETER") -> "voicemeeter"
                value.contains("CMD") || value.contains("POWERSHELL") || value.contains("WT.EXE") -> "terminal"
                value.contains("EXPLORER") -> "folder"
                value.isNotEmpty() -> "launch"
                else -> null
            }
            "MULTI_ACTION" -> "bolt"
            "STREAMER_BOT_ACTION" -> "stream"
            "NAVIGATE" -> when {
                value == "PANEL:QUICK_DECK" -> "bolt"
                value == "PANEL:OBS_STUDIO" || value == "PANEL:OBS_LIVE" -> "obs"
                value == "PANEL:TIKTOK_LIVE" -> "tiktok"
                value == "PANEL:PC_MONITOR" -> "chart"
                value.isNotEmpty() -> "page"
                else -> null
            }
            else -> null
        }
    }

    fun getAllIconNames(): List<String> = curatedIconNames
}
