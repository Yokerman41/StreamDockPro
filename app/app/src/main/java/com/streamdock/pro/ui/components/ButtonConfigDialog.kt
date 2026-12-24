package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.toColorInt
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.ui.i18n.AppStrings
import com.streamdock.pro.ui.i18n.LocalAppStrings

private fun localizedCategoryTitle(id: String, s: AppStrings): String = when (id) {
    "QUICK_DECK" -> s.catQuickDeck
    "OBS_LIVE" -> s.catObsLive
    "AUDIO_PC" -> s.catAudioPc
    "SPOTIFY" -> s.catSpotify
    "VOICEMEETER" -> s.catVoicemeeter
    "LAUNCH_APP" -> s.catLaunchApp
    "WINDOWS" -> s.catWindows
    "KEYBOARD_HOTKEY" -> s.catHotkey
    "NAVIGATE" -> s.catNavigate
    "SYSTEM_COMMAND" -> s.catSystem
    "SOUNDBOARD" -> "Soundboard"
    "OPEN_URL" -> "Abrir URL"
    else -> id
}

private data class ActionCategoryTab(
    val id: String,
    val title: String,
    val protocolActionType: String,
    val accentColor: Color,
    val iconKey: String,
)

private data class ActionPreset(
    val protocolActionType: String,
    val value: String,
    val title: String,
    val subtitle: String,
    val defaultIcon: String,
    val defaultColor: String,
)

private data class WindowsHotkeyEntry(
    val group: String,
    val preset: ActionPreset,
)

private data class UrlPresetEntry(
    val group: String,
    val preset: ActionPreset,
    val badgeColor: String = preset.defaultColor,
    val keywords: String = "",
)

private val urlPresetGroups = listOf(
    "Todos",
    "Streaming",
    "Redes",
    "IA",
    "Productividad",
    "Buscadores",
    "Gaming",
    "Compras",
)

private val urlPresetCatalog: List<UrlPresetEntry> = listOf(
    // 1. Streaming, Video y Música (8)
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://www.youtube.com", "YouTube", "youtube.com", "youtube", "#DC2626"), "#FF453A", "video musica streaming"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://www.twitch.tv", "Twitch", "twitch.tv", "twitch", "#9146FF"), "#A855F7", "directo live gaming streaming"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://kick.com", "Kick", "kick.com", "kick", "#16A34A"), "#22C55E", "directo live streaming"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://www.netflix.com", "Netflix", "netflix.com", "netflix", "#E50914"), "#EF4444", "peliculas series cine"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://www.primevideo.com", "Prime Video", "primevideo.com", "primevideo", "#00A8E1"), "#0EA5E9", "amazon peliculas series"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://www.disneyplus.com", "Disney+", "disneyplus.com", "disneyplus", "#113CCF"), "#3B82F6", "peliculas series marvel star wars"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://open.spotify.com", "Spotify Web", "open.spotify.com", "spotify", "#1DB954"), "#1DB954", "musica audio podcast"),
    UrlPresetEntry("Streaming", ActionPreset("OPEN_URL", "https://music.youtube.com", "YouTube Music", "music.youtube.com", "ytmusic", "#FF0033"), "#F43F5E", "musica canciones audio"),

    // 2. Redes Sociales y Mensajería (10)
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.tiktok.com", "TikTok", "tiktok.com", "tiktok", "#FE2C55"), "#FE2C55", "videos cortos live redes"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://web.whatsapp.com", "WhatsApp Web", "web.whatsapp.com", "whatsapp", "#16A34A"), "#22C55E", "chat mensajeria"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.instagram.com", "Instagram", "instagram.com", "instagram", "#E1306C"), "#EC4899", "fotos reels stories redes"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.facebook.com", "Facebook", "facebook.com", "facebook", "#1877F2"), "#3B82F6", "meta redes social"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://x.com", "X (Twitter)", "x.com", "x_twitter", "#18181B"), "#A1A1AA", "twitter x noticias redes"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.reddit.com", "Reddit", "reddit.com", "reddit", "#FF4500"), "#F97316", "foros comunidades"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://discord.com/app", "Discord Web", "discord.com", "discord", "#5865F2"), "#6366F1", "chat voz servidores gaming"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://web.telegram.org", "Telegram Web", "web.telegram.org", "telegram", "#26A5E4"), "#38BDF8", "chat mensajeria canales"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.linkedin.com", "LinkedIn", "linkedin.com", "linkedin", "#0A66C2"), "#3B82F6", "trabajo empleo profesional"),
    UrlPresetEntry("Redes", ActionPreset("OPEN_URL", "https://www.pinterest.com", "Pinterest", "pinterest.com", "pinterest", "#E60023"), "#EF4444", "ideas diseno imagenes"),

    // 3. Inteligencia Artificial (6)
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://chatgpt.com", "ChatGPT", "chatgpt.com", "chatgpt", "#10A37F"), "#10B981", "openai ia asistente"),
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://gemini.google.com", "Google Gemini", "gemini.google.com", "gemini", "#4285F4"), "#60A5FA", "google ia bard asistente"),
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://claude.ai", "Claude", "claude.ai", "claude", "#D97757"), "#FB923C", "anthropic ia asistente"),
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://www.perplexity.ai", "Perplexity", "perplexity.ai", "perplexity", "#20808D"), "#2DD4BF", "ia buscador investigacion"),
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://chat.deepseek.com", "DeepSeek", "chat.deepseek.com", "deepseek", "#4D6BFE"), "#60A5FA", "ia chat codigo"),
    UrlPresetEntry("IA", ActionPreset("OPEN_URL", "https://copilot.microsoft.com", "Copilot", "copilot.microsoft.com", "copilot", "#0078D4"), "#38BDF8", "microsoft bing ia"),

    // 4. Correo, Productividad y Creatividad (8)
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://mail.google.com", "Gmail", "mail.google.com", "gmail", "#EA4335"), "#EF4444", "correo email google"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://outlook.live.com", "Outlook", "outlook.live.com", "outlook", "#0078D4"), "#38BDF8", "correo email hotmail microsoft"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://drive.google.com", "Google Drive", "drive.google.com", "gdrive", "#1A73E8"), "#3B82F6", "nube archivos documentos"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://calendar.google.com", "Google Calendar", "calendar.google.com", "gcalendar", "#1A73E8"), "#60A5FA", "calendario agenda citas"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://www.notion.so", "Notion", "notion.so", "notion", "#27272A"), "#A1A1AA", "notas wiki tareas proyectos"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://www.canva.com", "Canva", "canva.com", "canva", "#00C4CC"), "#22D3EE", "diseno grafico miniaturas"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://www.figma.com", "Figma", "figma.com", "figma", "#A259FF"), "#C084FC", "diseno ui ux prototipos"),
    UrlPresetEntry("Productividad", ActionPreset("OPEN_URL", "https://github.com", "GitHub", "github.com", "github", "#24292F"), "#A1A1AA", "codigo git desarrollo"),

    // 5. Buscadores y Utilidades (10)
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.google.com", "Google", "google.com", "google", "#2563EB"), "#3B82F6", "buscador web buscar"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.bing.com", "Bing", "bing.com", "bing", "#008373"), "#14B8A6", "buscador microsoft"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://duckduckgo.com", "DuckDuckGo", "duckduckgo.com", "duckduckgo", "#DE5833"), "#FB923C", "buscador privado privacidad"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://search.brave.com", "Brave Search", "search.brave.com", "brave", "#FB542B"), "#F97316", "buscador privado"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.yahoo.com", "Yahoo", "yahoo.com", "yahoo", "#6001D2"), "#A855F7", "buscador noticias correo"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.wikipedia.org", "Wikipedia", "wikipedia.org", "wikipedia", "#334155"), "#94A3B8", "enciclopedia informacion"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://translate.google.com", "Google Traductor", "translate.google.com", "translate", "#4285F4"), "#60A5FA", "traducir idiomas diccionario"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.deepl.com", "DeepL", "deepl.com", "deepl", "#0F2B46"), "#38BDF8", "traductor idiomas ia"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://maps.google.com", "Google Maps", "maps.google.com", "gmaps", "#34A853"), "#22C55E", "mapas rutas ubicacion"),
    UrlPresetEntry("Buscadores", ActionPreset("OPEN_URL", "https://www.speedtest.net", "Speedtest", "speedtest.net", "speedtest", "#141526"), "#38BDF8", "velocidad internet ping ookla"),

    // 6. Gaming (8)
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://store.steampowered.com", "Steam", "store.steampowered.com", "steam", "#1B2838"), "#60A5FA", "juegos pc tienda valve"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://store.epicgames.com", "Epic Games", "store.epicgames.com", "epicgames", "#2A2A2E"), "#A1A1AA", "juegos gratis fortnite tienda"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://www.xbox.com", "Xbox / Game Pass", "xbox.com", "xbox", "#107C10"), "#22C55E", "microsoft cloud gaming"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://store.playstation.com", "PlayStation", "store.playstation.com", "playstation", "#003791"), "#3B82F6", "ps5 ps4 sony tienda"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://www.nintendo.com", "Nintendo", "nintendo.com", "nintendo", "#E60012"), "#EF4444", "switch eshop juegos"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://www.roblox.com", "Roblox", "roblox.com", "roblox", "#27272A"), "#A1A1AA", "juegos online"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://www.gog.com", "GOG", "gog.com", "gog", "#86328A"), "#C084FC", "juegos pc drm free"),
    UrlPresetEntry("Gaming", ActionPreset("OPEN_URL", "https://play.geforcenow.com", "GeForce NOW", "play.geforcenow.com", "geforcenow", "#76B900"), "#84CC16", "nvidia cloud gaming"),

    // 7. Compras (8)
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.amazon.com", "Amazon", "amazon.com", "amazon", "#D97706"), "#F59E0B", "tienda compras envios"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.mercadolibre.com", "Mercado Libre", "mercadolibre.com", "mercadolibre", "#CA8A04"), "#FACC15", "tienda compras latam"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.aliexpress.com", "AliExpress", "aliexpress.com", "aliexpress", "#E62E04"), "#F97316", "tienda china compras"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.temu.com", "Temu", "temu.com", "temu", "#EA580C"), "#FB923C", "tienda ofertas compras"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.ebay.com", "eBay", "ebay.com", "ebay", "#E53238"), "#EF4444", "subastas compras tienda"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.shein.com", "Shein", "shein.com", "shein", "#18181B"), "#A1A1AA", "ropa moda compras"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.walmart.com", "Walmart", "walmart.com", "walmart", "#0071DC"), "#3B82F6", "supermercado tienda compras"),
    UrlPresetEntry("Compras", ActionPreset("OPEN_URL", "https://www.etsy.com", "Etsy", "etsy.com", "etsy", "#F1641E"), "#FB923C", "artesania regalos tienda"),
)

private val windowsHotkeyGroups = listOf(
    "Todos",
    "Edición",
    "Ventanas",
    "Sistema",
    "Capturas",
    "Navegador",
    "Archivos",
    "Accesibilidad",
)

private val windowsHotkeyCatalog: List<WindowsHotkeyEntry> = listOf(
    // Edición y Portapapeles
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+C", "Copiar", "Ctrl + C", "copy", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+X", "Cortar", "Ctrl + X", "copy", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+V", "Pegar", "Ctrl + V", "copy", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+V", "Pegar sin formato", "Ctrl + Shift + V", "copy", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "WIN+V", "Historial portapapeles", "Win + V", "copy", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+Z", "Deshacer", "Ctrl + Z", "prev", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+Y", "Rehacer", "Ctrl + Y", "next", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+A", "Seleccionar todo", "Ctrl + A", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+S", "Guardar", "Ctrl + S", "page", "#0D9488")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+S", "Guardar como", "Ctrl + Shift + S", "page", "#0F766E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+P", "Imprimir", "Ctrl + P", "keyboard", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+F", "Buscar", "Ctrl + F", "target", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+H", "Reemplazar", "Ctrl + H", "cycle", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+N", "Nuevo", "Ctrl + N", "page", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+O", "Abrir archivo", "Ctrl + O", "folder", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "DELETE", "Eliminar", "Supr (Del)", "win_close", "#DC2626")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "SHIFT+DELETE", "Eliminar perm.", "Shift + Supr", "warning", "#B91C1C")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "F2", "Renombrar", "F2", "keyboard", "#475569")),

    // Ventanas y Escritorios Virtuales
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+TAB", "Cambiar ventana", "Alt + Tab", "window", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+TAB", "Vista de tareas", "Win + Tab", "layers", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+F4", "Cerrar app", "Alt + F4", "win_close", "#DC2626")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+ESC", "Alternar ventanas", "Alt + Esc", "cycle", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+SPACE", "Menú ventana", "Alt + Espacio", "window", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+D", "Mostrar escritorio", "Win + D", "desktop", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+M", "Minimizar todas", "Win + M", "win_min", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+M", "Restaurar todas", "Win + Shift + M", "win_max", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+HOME", "Minimizar otras", "Win + Inicio", "home", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+COMMA", "Vistazo escritorio", "Win + ,", "eye", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+LEFT", "Acoplar izquierda", "Win + Izq.", "prev", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+RIGHT", "Acoplar derecha", "Win + Der.", "next", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+UP", "Maximizar", "Win + Arriba", "win_max", "#16A34A")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+DOWN", "Restaurar/Min.", "Win + Abajo", "win_min", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+Z", "Diseños Snap", "Win + Z", "apps", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+LEFT", "Monitor izq.", "Win + Shift + Izq.", "desktop", "#4F46E5")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+RIGHT", "Monitor der.", "Win + Shift + Der.", "desktop", "#4F46E5")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+D", "Nuevo escritorio", "Win + Ctrl + D", "desktop", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+LEFT", "Escritorio ant.", "Win + Ctrl + Izq.", "prev", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+RIGHT", "Escritorio sig.", "Win + Ctrl + Der.", "next", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+F4", "Cerrar escritorio", "Win + Ctrl + F4", "win_close", "#DC2626")),

    // Sistema y Herramientas Windows
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN", "Menú Inicio", "Win", "apps", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+S", "Buscar Windows", "Win + S", "target", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+E", "Explorador", "Win + E", "folder", "#D97706")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+I", "Configuración", "Win + I", "settings", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+R", "Ejecutar (Run)", "Win + R", "terminal", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+X", "Menú avanzado", "Win + X", "settings", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+L", "Bloquear PC", "Win + L", "lock", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+A", "Config. rápida", "Win + A", "bolt", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+N", "Notificaciones", "Win + N", "info", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+W", "Panel Widgets", "Win + W", "apps", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+C", "Copilot / Chat", "Win + C", "sparkles", "#7C3AED")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+K", "Transmitir Cast", "Win + K", "tv", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+P", "Proyectar", "Win + P", "tv", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+B", "Bandeja sistema", "Win + B", "apps", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+T", "Barra tareas", "Win + T", "window", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+PAUSE", "Info sistema", "Win + Pause", "info", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+ESC", "Admin. tareas", "Ctrl + Shift + Esc", "chart", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+PERIOD", "Panel Emojis", "Win + .", "star", "#EA580C")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+H", "Dictado voz", "Win + H", "mic", "#7C3AED")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+SPACE", "Idioma teclado", "Win + Espacio", "globe", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+SHIFT+B", "Reiniciar GPU", "Win+Ctrl+Shift+B", "reboot", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+1", "App 1 barra", "Win + 1", "apps", "#34495E")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+2", "App 2 barra", "Win + 2", "apps", "#34495E")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+3", "App 3 barra", "Win + 3", "apps", "#34495E")),

    // Capturas, Grabación y Juegos
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+S", "Recorte pantalla", "Win + Shift + S", "screenshot", "#2563EB")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "PRINTSCREEN", "Captura pantalla", "Impr Pant", "camera", "#0284C7")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+PRINTSCREEN", "Guardar captura", "Win + Impr Pant", "camera", "#16A34A")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "ALT+PRINTSCREEN", "Captura ventana", "Alt + Impr Pant", "screenshot", "#0284C7")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+G", "Xbox Game Bar", "Win + G", "game", "#16A34A")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+ALT+R", "Grabar pantalla", "Win + Alt + R", "record", "#DC2626")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+ALT+PRINTSCREEN", "Captura juego", "Win+Alt+ImprPant", "game", "#16A34A")),

    // Navegador y Pestañas
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+T", "Nueva pestaña", "Ctrl + T", "globe", "#2563EB")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+W", "Cerrar pestaña", "Ctrl + W", "win_close", "#DC2626")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+T", "Reabrir pestaña", "Ctrl + Shift + T", "replay", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+TAB", "Pestaña sig.", "Ctrl + Tab", "next", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+TAB", "Pestaña ant.", "Ctrl + Shift + Tab", "prev", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+N", "Incógnito", "Ctrl + Shift + N", "lock", "#334155")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+L", "Barra URL", "Ctrl + L", "globe", "#2563EB")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+R", "Recargar", "Ctrl + R", "reboot", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+R", "Recarga forzada", "Ctrl + Shift + R", "bolt", "#D97706")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "F5", "Actualizar", "F5", "cycle", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "F11", "Pantalla compl.", "F11", "win_max", "#4F46E5")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+D", "Favorito", "Ctrl + D", "star", "#D97706")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+J", "Descargas", "Ctrl + J", "folder", "#16A34A")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+PLUS", "Acercar zoom", "Ctrl + +", "win_max", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+MINUS", "Alejar zoom", "Ctrl + -", "win_min", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+0", "Zoom 100%", "Ctrl + 0", "target", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "ALT+LEFT", "Página atrás", "Alt + Izq.", "prev", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "ALT+RIGHT", "Página adelante", "Alt + Der.", "next", "#475569")),

    // Explorador de Archivos
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+N", "Nueva carpeta", "Ctrl + Shift + N", "folder", "#D97706")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "ALT+UP", "Subir carpeta", "Alt + Arriba", "folder", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "ALT+ENTER", "Propiedades", "Alt + Enter", "info", "#0284C7")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "CTRL+E", "Buscar carpeta", "Ctrl + E", "folder", "#2563EB")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "F4", "Barra ruta", "F4", "folder", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "SHIFT+F10", "Menú contextual", "Shift + F10", "apps", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "F1", "Ayuda Windows", "F1", "info", "#475569")),

    // Accesibilidad y Comunicación
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+PLUS", "Lupa acercar", "Win + +", "win_max", "#0284C7")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+MINUS", "Lupa alejar", "Win + -", "win_min", "#0284C7")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+ESC", "Cerrar Lupa", "Win + Esc", "win_close", "#475569")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+U", "Accesibilidad", "Win + U", "settings", "#2563EB")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+ENTER", "Narrador", "Win + Ctrl + Enter", "vol_up", "#7C3AED")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+O", "Teclado pantalla", "Win + Ctrl + O", "keyboard", "#475569")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+L", "Subtítulos vivo", "Win + Ctrl + L", "chat", "#0D9488")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+C", "Filtros color", "Win + Ctrl + C", "sparkles", "#9333EA")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+M", "Mute Discord", "Ctrl + Shift + M", "discord", "#5865F2")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+D", "Deafen Discord", "Ctrl + Shift + D", "discord", "#4752C4")),
)

private val categoryTabs = listOf(
    ActionCategoryTab("QUICK_DECK", "Quick Deck", "NAVIGATE", Color(0xFF38BDF8), "bolt"),
    ActionCategoryTab("OBS_LIVE", "OBS / LIVE", "OBS_SCENE_SWITCH", Color(0xFFFE2C55), "obs"),
    ActionCategoryTab("AUDIO_PC", "Audio PC", "MEDIA_CONTROL", Color(0xFFCBA6F7), "audio_pc"),
    ActionCategoryTab("SPOTIFY", "Spotify", "MEDIA_CONTROL", Color(0xFF1DB954), "spotify"),
    ActionCategoryTab("VOICEMEETER", "Voicemeeter", "VOICEMEETER", Color(0xFFFFB86C), "voicemeeter"),
    ActionCategoryTab("SOUNDBOARD", "Soundboard", "SOUNDBOARD", Color(0xFF9333EA), "soundboard"),
    ActionCategoryTab("OPEN_URL", "Abrir URL", "OPEN_URL", Color(0xFF2563EB), "globe"),
    ActionCategoryTab("LAUNCH_APP", "Abrir App", "LAUNCH_APP", Color(0xFF89B4FA), "rocket"),
    ActionCategoryTab("WINDOWS", "Ventanas", "LAUNCH_APP", Color(0xFF38BDF8), "window"),
    ActionCategoryTab("KEYBOARD_HOTKEY", "Atajo Teclado", "KEYBOARD_HOTKEY", Color(0xFFF9E2AF), "keyboard"),
    ActionCategoryTab("NAVIGATE", "Ir a Página", "NAVIGATE", Color(0xFF818CF8), "page"),
    ActionCategoryTab("SYSTEM_COMMAND", "Sistema PC", "SYSTEM_COMMAND", Color(0xFFF38BA8), "settings"),
)

private val appPanelPresets = listOf(
    ActionPreset("NAVIGATE", "PANEL:QUICK_DECK", "Quick Deck", "Abrir panel completo Quick Deck", "bolt", "#2196F3"),
    ActionPreset("NAVIGATE", "PANEL:PC_MONITOR", "Monitor PC", "CPU, GPU, Temp, RAM y Red", "chart", "#10B981"),
    ActionPreset("NAVIGATE", "PANEL:OBS_STUDIO", "Panel OBS", "Abrir consola OBS Studio", "obs", "#4F46E5"),
    ActionPreset("NAVIGATE", "PANEL:TIKTOK_LIVE", "TikTok LIVE", "Abrir consola TikTok LIVE", "tiktok", "#FE2C55"),
)

private val presetsByCategory: Map<String, List<ActionPreset>> = mapOf(
    "QUICK_DECK" to listOf(
        ActionPreset("NAVIGATE", "PANEL:QUICK_DECK", "Quick Deck", "Abrir panel Quick Deck", "bolt", "#2196F3"),
        ActionPreset("NAVIGATE", "PANEL:PC_MONITOR", "Monitor PC", "Temp GPU, CPU, RAM y Red", "chart", "#10B981"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", "Spotify Play", "Play / Pausa Spotify", "spotify", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_MUTE", "Spotify Mute", "Silenciar solo Spotify", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute", "Mute Mic VM", "Voicemeeter Micrófono", "mic_off", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A1", "Salida A1", "Voicemeeter Altavoces A1", "voicemeeter", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B1", "Salida OBS B1", "Voicemeeter Bus B1", "stream", "#E67E22"),
        ActionPreset("LAUNCH_APP", "WIN_MINIMIZE", "Minimizar", "Oculta ventana activa", "win_min", "#3498DB"),
        ActionPreset("LAUNCH_APP", "WIN_MAXIMIZE", "Maximizar", "Pantalla completa", "win_max", "#2ECC71"),
        ActionPreset("SYSTEM_COMMAND", "SHOW_DESKTOP", "Escritorio", "Minimiza todo (Win+D)", "desktop", "#3498DB"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_MUTE", "Silenciar PC", "Mutea todo Windows", "mute", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "LOCK_WORKSTATION", "Bloquear PC", "Pantalla de bloqueo", "lock", "#E74C3C"),
    ),
    "AUDIO_PC" to listOf(
        ActionPreset("MEDIA_CONTROL", "VOLUME_SLIDER_PC", "Barra Vol. PC", "Deslizar arriba/abajo en perfil", "sliders", "#7C3AED"),
        ActionPreset("MEDIA_CONTROL", "PLAY_PAUSE", "Play / Pausa", "Audio global PC", "play", "#9B59B6"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_MUTE", "Silenciar PC", "Mutea todo Windows", "mute", "#E74C3C"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_UP", "Subir Vol.", "Volumen maestro +", "vol_up", "#2ECC71"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_DOWN", "Bajar Vol.", "Volumen maestro -", "vol_down", "#E67E22"),
        ActionPreset("MEDIA_CONTROL", "PREV_TRACK", "Anterior", "Canción previa", "prev", "#9B59B6"),
        ActionPreset("MEDIA_CONTROL", "NEXT_TRACK", "Siguiente", "Siguiente pista", "next", "#9B59B6"),
    ),
    "SPOTIFY" to listOf(
        ActionPreset("MEDIA_CONTROL", "VOLUME_SLIDER_SPOTIFY", "Barra Spotify", "Deslizar arriba/abajo en perfil", "sliders", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", "Spotify Play", "Solo Spotify 2do plano", "spotify", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_OPEN", "Abrir Spotify", "Mostrar ventana", "spotify", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PREV", "Spotify Ant.", "Canción previa", "prev", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_NEXT", "Spotify Sig.", "Siguiente pista", "next", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_VOL_UP", "Spotify Vol+", "No sube juegos/PC", "vol_up", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_VOL_DOWN", "Spotify Vol-", "No baja juegos/PC", "vol_down", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_MUTE", "Spotify Mute", "Silencia solo Spotify", "mute", "#E74C3C"),
    ),
    "VOICEMEETER" to listOf(
        // Salidas Master (Outputs A1..B2)
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A1", "Salida Master A1", "Altavoces Realtek (ON/MUTE)", "headphones", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A2", "Salida Master A2", "GPM27Q NVIDIA (ON/MUTE)", "headphones", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A3", "Salida Master A3", "Altavoces F998 (ON/MUTE)", "headphones", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B1", "Salida Master B1", "Canal Virtual OBS/Stream", "stream", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B2", "Salida Master B2", "Canal Virtual AUX", "stream", "#E67E22"),

        // Entradas (Inputs) - Micrófono (Hardware 1)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute", "Activar/Mute Mic", "Micrófono Realtek", "mic_off", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A1", "Mic -> Salida A1", "Altavoces Realtek", "mic", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A2", "Mic -> Salida A2", "GPM27Q NVIDIA", "mic", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A3", "Mic -> Salida A3", "Altavoces F998", "mic", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B1", "Mic -> Salida B1", "OBS Studio / Discord", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B2", "Mic -> Salida B2", "Virtual AUX Out", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP0", "Fader Micrófono", "Ganancia Mic en perfil", "sliders", "#FFB86C"),

        // Entradas (Inputs) - PC / Juegos (Voicemeeter VAIO - Strip 3)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].Mute", "Activar/Mute VAIO", "Audio PC / Juegos", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A1", "VAIO -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A2", "VAIO -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A3", "VAIO -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B1", "VAIO -> Salida B1", "Audio PC a OBS", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B2", "VAIO -> Salida B2", "Audio PC a AUX B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP3", "Fader VAIO PC", "Volumen Voicemeeter Input", "sliders", "#FFB86C"),

        // Entradas (Inputs) - Música / Chat (Voicemeeter AUX - Strip 4)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].Mute", "Activar/Mute AUX", "Discord / Spotify", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A1", "AUX -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A2", "AUX -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A3", "AUX -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B1", "AUX -> Salida B1", "AUX a OBS Studio", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B2", "AUX -> Salida B2", "AUX a B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP4", "Fader AUX", "Volumen Voicemeeter AUX", "sliders", "#FFB86C"),

        // Utilidades
        ActionPreset("VOICEMEETER", "VOICEMEETER_RESTART", "Reiniciar Audio", "Reiniciar motor Voicemeeter", "reboot", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_SHOW", "Abrir Interfaz", "Mostrar ventana Banana", "voicemeeter", "#3498DB"),
    ),
    "WINDOWS" to listOf(
        ActionPreset("LAUNCH_APP", "WIN_MINIMIZE", "Minimizar", "Oculta ventana activa", "win_min", "#3498DB"),
        ActionPreset("LAUNCH_APP", "WIN_MAXIMIZE", "Maximizar", "Pantalla completa", "win_max", "#2ECC71"),
        ActionPreset("LAUNCH_APP", "WIN_CLOSE", "Cerrar Ventana", "Cierra ventana activa", "win_close", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "SHOW_DESKTOP", "Escritorio", "Minimiza todo (Win+D)", "desktop", "#3498DB"),
    ),
    "SOUNDBOARD" to listOf(
        ActionPreset("SOUNDBOARD", "STOP_ALL", "Stop SFX", "Detener todos los efectos", "stop_all", "#DC2626"),
        ActionPreset("SOUNDBOARD", "C:\\Sonidos\\aplausos.mp3|vol=85|mode=cut", "Aplausos", "Configura ruta .mp3/.wav", "soundboard", "#7C3AED"),
        ActionPreset("SOUNDBOARD", "RANDOM:C:\\Sonidos|vol=85|mode=cut", "Aleatorio", "Clip random de carpeta", "dice", "#9333EA"),
    ),
    "OBS_SCENE_SWITCH" to listOf(
        ActionPreset("OBS_SCENE_SWITCH", "START_STREAM", "Stream OBS", "Iniciar / Detener directo", "stream", "#2ECC71"),
        ActionPreset("OBS_SCENE_SWITCH", "START_RECORD", "Grabar OBS", "Iniciar / Detener grabación", "record", "#E74C3C"),
        ActionPreset("OBS_SCENE_SWITCH", "TOGGLE_MUTE", "Mute Mic OBS", "Silenciar micro en OBS", "mic_off", "#E67E22"),
        ActionPreset("OBS_SCENE_SWITCH", "Escena Principal", "Escena OBS", "Cambiar a escena", "layers", "#3498DB"),
    ),
    "TIKTOK_LIVE_STUDIO" to listOf(
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_START_END", "Iniciar / Fin LIVE", "Transmisión TikTok LIVE", "tiktok", "#FE2C55"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_PAUSE_RESUME", "Pausar LIVE", "Pausar / Reanudar directo", "pause", "#F59E0B"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_RECORD", "Grabar TikTok", "Grabación local en PC", "record", "#E11D48"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", "Mute Mic LIVE", "Silenciar micrófono", "mic_off", "#EF4444"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_AUDIO", "Mute Audio LIVE", "Silenciar audio escritorio", "mute", "#F97316"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "HIGHLIGHT", "Destacado", "Guardar clip destacado", "star", "#EAB308"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "CO_HOST", "Co-Host", "Abrir panel Co-Host", "users", "#06B6D4"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "MULTI_GUEST", "Multi-Guest", "Invitados en directo", "users", "#3B82F6"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TREASURE_BOX", "Cofre", "Abrir Treasure Box", "gift", "#8B5CF6"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "VOTE", "Encuesta", "Lanzar votación LIVE", "chart", "#10B981"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_GOAL", "Meta LIVE", "Objetivo de regalos", "target", "#6366F1"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "SOUND_EFFECT", "Efecto Sonido", "Efectos de sonido LIVE", "soundboard", "#EC4899"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "VIEWER_WISHES", "Deseos LIVE", "Deseos de espectadores", "gift", "#FE2C55"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "VIBE", "Vibe", "Ambiente / música LIVE", "audio_pc", "#9333EA"),
    ),
    "SYSTEM_COMMAND" to listOf(
        ActionPreset("SYSTEM_COMMAND", "LOCK_WORKSTATION", "Bloquear PC", "Pantalla de bloqueo", "lock", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "SLEEP", "Suspender PC", "Modo reposo", "sleep", "#9B59B6"),
        ActionPreset("SYSTEM_COMMAND", "REBOOT", "Reiniciar PC", "Reinicio del sistema", "reboot", "#E67E22"),
        ActionPreset("SYSTEM_COMMAND", "SHUTDOWN", "Apagar PC", "Apagado seguro", "power", "#E74C3C"),
    ),
    "LAUNCH_APP" to listOf(
        ActionPreset("LAUNCH_APP", "notepad.exe", "Bloc de Notas", "Abrir Notepad", "page", "#60A5FA"),
        ActionPreset("LAUNCH_APP", "calc.exe", "Calculadora", "Abrir Calculadora", "apps", "#60A5FA"),
        ActionPreset("LAUNCH_APP", "explorer.exe", "Explorador", "Abrir Archivos", "folder", "#F59E0B"),
        ActionPreset("LAUNCH_APP", "cmd.exe", "Terminal", "Símbolo del sistema", "terminal", "#38BDF8"),
    ),
)

private fun inferInitialCategory(actionType: String, actionValue: String): String = when {
    actionType == "NAVIGATE" && actionValue.equals("PANEL:QUICK_DECK", ignoreCase = true) -> "QUICK_DECK"
    actionType == "NAVIGATE" && (
        actionValue.equals("PANEL:OBS_STUDIO", ignoreCase = true) ||
            actionValue.equals("PANEL:TIKTOK_LIVE", ignoreCase = true) ||
            actionValue.equals("PANEL:OBS_LIVE", ignoreCase = true)
        ) -> "OBS_LIVE"
    actionType == "SOUNDBOARD" -> "SOUNDBOARD"
    actionType == "OPEN_URL" -> "OPEN_URL"
    actionType == "VOICEMEETER" ||
        actionValue.startsWith("VOICEMEETER_", ignoreCase = true) ||
        actionValue.startsWith("VM_", ignoreCase = true) ||
        actionValue.startsWith("VOLUME_SLIDER_VM_", ignoreCase = true) -> "VOICEMEETER"
    actionType == "MEDIA_CONTROL" && (
        actionValue.startsWith("SPOTIFY_", ignoreCase = true) ||
            actionValue.startsWith("VOLUME_SLIDER_SPOTIFY", ignoreCase = true)
        ) -> "SPOTIFY"
    actionType == "MEDIA_CONTROL" -> "AUDIO_PC"
    actionType == "LAUNCH_APP" && (
        actionValue.startsWith("WIN_MINIMIZE", ignoreCase = true) ||
            actionValue.startsWith("WIN_MAXIMIZE", ignoreCase = true) ||
            actionValue.startsWith("WIN_CLOSE", ignoreCase = true)
        ) -> "WINDOWS"
    actionType == "SYSTEM_COMMAND" && actionValue.equals("SHOW_DESKTOP", ignoreCase = true) -> "WINDOWS"
    actionType == "LAUNCH_APP" || actionType == "LAUNCH_SHORTCUT" -> "LAUNCH_APP"
    actionType == "OBS_SCENE_SWITCH" || actionType == "TIKTOK_LIVE_STUDIO" -> "OBS_LIVE"
    actionType == "KEYBOARD_HOTKEY" -> "KEYBOARD_HOTKEY"
    actionType == "NAVIGATE" -> "NAVIGATE"
    actionType == "SYSTEM_COMMAND" -> "SYSTEM_COMMAND"
    else -> "QUICK_DECK"
}

@Composable
fun ButtonConfigDialog(
    button: ButtonModel,
    availableProfiles: List<Profile> = emptyList(),
    obsScenes: List<String> = emptyList(),
    tiktokState: TikTokLiveStudioState? = null,
    onFetchObsScenes: () -> Unit = {},
    onFetchTikTokState: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (ButtonModel) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var label by remember(button) { mutableStateOf(button.label) }
    var selectedIcon by remember(button) { mutableStateOf(button.iconName) }
    var selectedColor by remember(button) { mutableStateOf(button.backgroundColor ?: "#1A1B26") }
    var selectedType by remember(button) { mutableStateOf(button.actionType) }
    var actionValue by remember(button) { mutableStateOf(button.actionValue) }
    var requireConfirmation by remember(button) { mutableStateOf(button.requireConfirmation) }
    var isPushToTalk by remember(button) { mutableStateOf(button.isPushToTalk) }
    var longPressType by remember(button) { mutableStateOf(button.longPressActionType.orEmpty()) }
    var longPressValue by remember(button) { mutableStateOf(button.longPressActionValue.orEmpty()) }
    var doubleTapType by remember(button) { mutableStateOf(button.doubleTapActionType.orEmpty()) }
    var doubleTapValue by remember(button) { mutableStateOf(button.doubleTapActionValue.orEmpty()) }
    var toggleStateEnabled by remember(button) { mutableStateOf(button.toggleStateEnabled) }
    var toggleLabel by remember(button) { mutableStateOf(button.toggleLabel.orEmpty()) }
    var toggleColor by remember(button) { mutableStateOf(button.toggleColor.orEmpty()) }
    var colSpan by remember(button) { mutableStateOf(button.colSpan.coerceIn(1, 2)) }
    var liveWidget by remember(button) { mutableStateOf(button.liveWidget.orEmpty()) }
    var widgetKind by remember(button) { mutableStateOf(button.widgetKind.ifBlank { "button" }) }
    var dialTarget by remember(button) { mutableStateOf(button.dialTarget.ifBlank { "SCRUB" }) }
    var dialMinText by remember(button) { mutableStateOf(button.dialMin.toString()) }
    var dialMaxText by remember(button) { mutableStateOf(button.dialMax.toString()) }
    var dialStepText by remember(button) { mutableStateOf(button.dialStep.toString()) }
    var dialUnit by remember(button) { mutableStateOf(button.dialUnit) }
    var macroSteps by remember(button) { mutableStateOf(button.macroSteps) }
    var newStepType by remember { mutableStateOf("MEDIA_CONTROL") }
    var newStepValue by remember { mutableStateOf("") }
    var newStepDelayText by remember { mutableStateOf("200") }
    var selectedCategory by remember(button) {
        mutableStateOf(inferInitialCategory(button.actionType, button.actionValue))
    }
    var hotkeySearchQuery by remember { mutableStateOf("") }
    var selectedHotkeyGroup by remember { mutableStateOf("Todos") }
    var urlSearchQuery by remember { mutableStateOf("") }
    var selectedUrlGroup by remember { mutableStateOf("Todos") }
    var obsLiveSubTab by remember(button) {
        mutableStateOf(
            if (button.actionType == "TIKTOK_LIVE_STUDIO" ||
                button.actionValue.equals("PANEL:TIKTOK_LIVE", ignoreCase = true)
            ) {
                "TIKTOK"
            } else {
                "OBS"
            },
        )
    }

    LaunchedEffect(selectedCategory, obsLiveSubTab) {
        if (selectedCategory == "OBS_LIVE") {
            if (obsLiveSubTab == "OBS" && obsScenes.isEmpty()) {
                onFetchObsScenes()
            } else if (obsLiveSubTab == "TIKTOK" && tiktokState == null) {
                onFetchTikTokState()
            }
        }
    }

    val colors = listOf("#1A1B26", "#2196F3", "#1DB954", "#9B59B6", "#E74C3C", "#E67E22", "#4F46E5", "#34495E")
    val s = LocalAppStrings.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0F0F14),
            border = BorderStroke(1.dp, Color(0xFF262B3D)),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f),
        ) {
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints {
                val isWideDialog = this.maxWidth >= 520.dp
                val gridColumnsCount = if (isWideDialog) 4 else 2

                Column(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxHeight(),
                ) {
                    // Encabezado fijo con botón cerrar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${s.dlgConfigureKey}${button.position + 1}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = s.cancel,
                                tint = Color(0xFF9499B0),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Contenido desplazable adaptable
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SectionHeader(text = s.dlgStep1Category)

                        // Cuadrícula adaptable: 4 columnas en Horizontal/Tablet, 2 en Vertical
                        val chunkedCategories = remember(gridColumnsCount) {
                            categoryTabs.chunked(gridColumnsCount)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            chunkedCategories.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { cat ->
                                        val isSelected = selectedCategory == cat.id
                                        Surface(
                                            color = if (isSelected) cat.accentColor.copy(alpha = 0.18f) else Color(0xFF161922),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) cat.accentColor else Color(0xFF282D3E),
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    selectedCategory = cat.id
                                                    if (selectedType == "NONE" || selectedType.isBlank() || cat.id == "OPEN_URL") {
                                                        selectedType = cat.protocolActionType
                                                    }
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                VectorIconBadge(
                                                    iconKey = cat.iconKey,
                                                    accentColor = cat.accentColor,
                                                    size = 20.dp,
                                                    iconSize = 12.dp,
                                                )
                                                Text(
                                                    text = localizedCategoryTitle(cat.id, s),
                                                    color = if (isSelected) Color.White else Color(0xFFCDD6F4),
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Catálogo de Tarjetas de la Categoría Seleccionada (Adaptable 2 o 3 columnas)
                        val presetCols = if (isWideDialog) 3 else 2
                        val categoryPresets = presetsByCategory[selectedCategory]
                        if (!categoryPresets.isNullOrEmpty()) {
                            Text(
                                text = s.dlgSelectFunction,
                                color = Color(0xFF9499B0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            val chunkedPresets = remember(selectedCategory, presetCols) {
                                categoryPresets.chunked(presetCols)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunkedPresets.forEach { rowPresets ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowPresets.forEach { preset ->
                                            val isActionSelected = actionValue.equals(preset.value, ignoreCase = true)
                                            Surface(
                                                color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    width = if (isActionSelected) 1.5.dp else 1.dp,
                                                    color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedType = preset.protocolActionType
                                                        actionValue = preset.value
                                                        label = preset.title
                                                        selectedIcon = preset.defaultIcon
                                                        selectedColor = preset.defaultColor
                                                        requireConfirmation = ButtonModel.isDestructiveAction(
                                                            preset.protocolActionType,
                                                            preset.value,
                                                        )
                                                    },
                                            ) {
                                                PresetCardContent(
                                                    iconKey = preset.defaultIcon,
                                                    accentHex = preset.defaultColor,
                                                    title = preset.title,
                                                    subtitle = preset.subtitle,
                                                    isSelected = isActionSelected,
                                                )
                                            }
                                        }
                                        repeat(presetCols - rowPresets.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // Catálogo completo de Páginas Populares (58 sitios con buscador y filtro por categoría)
                        if (selectedCategory == "OPEN_URL") {
                            val filteredUrls = remember(selectedUrlGroup, urlSearchQuery) {
                                val q = urlSearchQuery.trim()
                                urlPresetCatalog.filter { entry ->
                                    val groupMatch = selectedUrlGroup == "Todos" || entry.group == selectedUrlGroup
                                    val textMatch = q.isEmpty() ||
                                        entry.preset.title.contains(q, ignoreCase = true) ||
                                        entry.preset.subtitle.contains(q, ignoreCase = true) ||
                                        entry.preset.value.contains(q, ignoreCase = true) ||
                                        entry.group.contains(q, ignoreCase = true) ||
                                        entry.keywords.contains(q, ignoreCase = true)
                                    groupMatch && textMatch
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "PÁGINAS POPULARES",
                                    color = Color(0xFF9499B0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${filteredUrls.size} / ${urlPresetCatalog.size}",
                                    color = Color(0xFF60A5FA),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            StyledInput(
                                value = urlSearchQuery,
                                onValueChange = { urlSearchQuery = it },
                                label = "Buscar página web",
                                placeholder = "Ej: youtube, netflix, steam, amazon, ia...",
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                urlPresetGroups.forEach { group ->
                                    val isGroupSelected = selectedUrlGroup == group
                                    val groupCount = remember(group) {
                                        if (group == "Todos") urlPresetCatalog.size
                                        else urlPresetCatalog.count { it.group == group }
                                    }
                                    Surface(
                                        color = if (isGroupSelected) Color(0xFF2563EB) else Color(0xFF161922),
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGroupSelected) Color(0xFF60A5FA) else Color(0xFF282D3E),
                                        ),
                                        modifier = Modifier.clickable { selectedUrlGroup = group },
                                    ) {
                                        Text(
                                            text = "$group ($groupCount)",
                                            color = if (isGroupSelected) Color.White else Color(0xFFCDD6F4),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            val chunkedUrls = remember(filteredUrls, presetCols) {
                                filteredUrls.chunked(presetCols)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunkedUrls.forEach { rowEntries ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowEntries.forEach { entry ->
                                            val preset = entry.preset
                                            val isActionSelected = actionValue.equals(preset.value, ignoreCase = true)
                                            Surface(
                                                color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    width = if (isActionSelected) 1.5.dp else 1.dp,
                                                    color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedType = preset.protocolActionType
                                                        actionValue = preset.value
                                                        label = preset.title
                                                        selectedIcon = preset.defaultIcon
                                                        selectedColor = preset.defaultColor
                                                        requireConfirmation = ButtonModel.isDestructiveAction(
                                                            preset.protocolActionType,
                                                            preset.value,
                                                        )
                                                    },
                                            ) {
                                                PresetCardContent(
                                                    iconKey = preset.defaultIcon,
                                                    accentHex = entry.badgeColor,
                                                    title = preset.title,
                                                    subtitle = preset.subtitle,
                                                    isSelected = isActionSelected,
                                                )
                                            }
                                        }
                                        repeat(presetCols - rowEntries.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // Catálogo completo de Atajos de Teclado de Windows con buscador y filtro por grupo
                        if (selectedCategory == "KEYBOARD_HOTKEY") {
                            Text(
                                text = "CATÁLOGO COMPLETO DE ATAJOS DE WINDOWS",
                                color = Color(0xFF9499B0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            StyledInput(
                                value = hotkeySearchQuery,
                                onValueChange = { hotkeySearchQuery = it },
                                label = "Buscar atajo de Windows",
                                placeholder = "Ej: captura, escritorio, copiar, pestaña, win+...",
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                windowsHotkeyGroups.forEach { group ->
                                    val isGroupSelected = selectedHotkeyGroup == group
                                    Surface(
                                        color = if (isGroupSelected) Color(0xFF2563EB) else Color(0xFF161922),
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGroupSelected) Color(0xFF60A5FA) else Color(0xFF282D3E),
                                        ),
                                        modifier = Modifier.clickable { selectedHotkeyGroup = group },
                                    ) {
                                        Text(
                                            text = group,
                                            color = if (isGroupSelected) Color.White else Color(0xFFCDD6F4),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            val filteredHotkeys = remember(selectedHotkeyGroup, hotkeySearchQuery) {
                                val q = hotkeySearchQuery.trim()
                                windowsHotkeyCatalog.filter { entry ->
                                    val groupMatch = selectedHotkeyGroup == "Todos" || entry.group == selectedHotkeyGroup
                                    val textMatch = q.isEmpty() ||
                                        entry.preset.title.contains(q, ignoreCase = true) ||
                                        entry.preset.subtitle.contains(q, ignoreCase = true) ||
                                        entry.preset.value.contains(q, ignoreCase = true) ||
                                        entry.group.contains(q, ignoreCase = true)
                                    groupMatch && textMatch
                                }
                            }
                            val chunkedHotkeys = remember(filteredHotkeys, presetCols) {
                                filteredHotkeys.chunked(presetCols)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunkedHotkeys.forEach { rowEntries ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowEntries.forEach { entry ->
                                            val preset = entry.preset
                                            val isActionSelected = actionValue.equals(preset.value, ignoreCase = true)
                                            Surface(
                                                color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    width = if (isActionSelected) 1.5.dp else 1.dp,
                                                    color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedType = preset.protocolActionType
                                                        actionValue = preset.value
                                                        label = preset.title
                                                        selectedIcon = preset.defaultIcon
                                                        selectedColor = preset.defaultColor
                                                        requireConfirmation = ButtonModel.isDestructiveAction(
                                                            preset.protocolActionType,
                                                            preset.value,
                                                        )
                                                    },
                                            ) {
                                                PresetCardContent(
                                                    iconKey = preset.defaultIcon,
                                                    accentHex = preset.defaultColor,
                                                    title = preset.title,
                                                    subtitle = preset.subtitle,
                                                    isSelected = isActionSelected,
                                                )
                                            }
                                        }
                                        repeat(presetCols - rowEntries.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // Selector dedicado para la categoría OBS / LIVE (Paneles + Escenas/Fuentes en vivo + Presets)
                        if (selectedCategory == "OBS_LIVE") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    Triple("OBS", "OBS Studio", Color(0xFF38BDF8)),
                                    Triple("TIKTOK", "TikTok LIVE", Color(0xFFFE2C55)),
                                ).forEach { (tabId, tabTitle, tabAccent) ->
                                    val active = obsLiveSubTab == tabId
                                    val subIconKey = if (tabId == "OBS") "obs" else "tiktok"
                                    Surface(
                                        color = if (active) tabAccent.copy(alpha = 0.22f) else Color(0xFF151822),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            width = if (active) 1.5.dp else 1.dp,
                                            color = if (active) tabAccent else Color(0xFF282D3E),
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { obsLiveSubTab = tabId },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            VectorIconBadge(
                                                iconKey = subIconKey,
                                                accentColor = tabAccent,
                                                size = 20.dp,
                                                iconSize = 12.dp,
                                            )
                                            Text(
                                                text = tabTitle,
                                                color = if (active) Color.White else Color(0xFF9499B0),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val featuredPanel = if (obsLiveSubTab == "OBS") {
                                ActionPreset(
                                    "NAVIGATE",
                                    "PANEL:OBS_STUDIO",
                                    s.dlgOpenPanelObs,
                                    s.dlgOpenPanelObsSub,
                                    "obs",
                                    "#4F46E5",
                                )
                            } else {
                                ActionPreset(
                                    "NAVIGATE",
                                    "PANEL:TIKTOK_LIVE",
                                    s.dlgOpenPanelTikTok,
                                    s.dlgOpenPanelTikTokSub,
                                    "tiktok",
                                    "#FE2C55",
                                )
                            }
                            val isFeaturedSelected = selectedType == "NAVIGATE" &&
                                actionValue.equals(featuredPanel.value, ignoreCase = true)
                            Surface(
                                color = if (isFeaturedSelected) Color(0xFF202A44) else Color(0xFF171E30),
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(
                                    width = if (isFeaturedSelected) 1.6.dp else 1.dp,
                                    color = if (isFeaturedSelected) Color(0xFF00E676) else Color(0xFF38BDF8).copy(alpha = 0.55f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedType = featuredPanel.protocolActionType
                                        actionValue = featuredPanel.value
                                        label = if (obsLiveSubTab == "OBS") "Panel OBS" else "TikTok LIVE"
                                        selectedIcon = featuredPanel.defaultIcon
                                        selectedColor = featuredPanel.defaultColor
                                        requireConfirmation = false
                                    },
                            ) {
                                PresetCardContent(
                                    iconKey = featuredPanel.defaultIcon,
                                    accentHex = featuredPanel.defaultColor,
                                    title = featuredPanel.title,
                                    subtitle = featuredPanel.subtitle,
                                    isSelected = isFeaturedSelected,
                                    horizontalPadding = 12.dp,
                                    verticalPadding = 8.dp,
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (obsLiveSubTab == "OBS") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = s.dlgObsLiveScenes,
                                        color = Color(0xFF9499B0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Surface(
                                        color = Color(0xFF151822),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, Color(0xFF282D3E)),
                                        modifier = Modifier.clickable { onFetchObsScenes() },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = s.refresh,
                                                tint = Color(0xFF38BDF8),
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = s.refresh,
                                                color = Color(0xFF38BDF8),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                if (obsScenes.isNotEmpty()) {
                                    val chunkedScenes = remember(obsScenes, presetCols) {
                                        obsScenes.chunked(presetCols)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        chunkedScenes.forEach { rowScenes ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                rowScenes.forEach { sceneCmd ->
                                                    val isSceneSelected = selectedType == "OBS_SCENE_SWITCH" &&
                                                        actionValue.equals(sceneCmd, ignoreCase = true)
                                                    val (displayTitle, displaySub, cardIcon, cardColor) = when {
                                                        sceneCmd.startsWith("SELIVE_SCENE:") -> {
                                                            val p = sceneCmd.removePrefix("SELIVE_SCENE:").split("|", limit = 2)
                                                            listOf(p.getOrElse(1) { sceneCmd }, "${p.getOrElse(0) { "Vertical" }} · SE.Live", "layers", "#8E44AD")
                                                        }
                                                        sceneCmd.startsWith("SELIVE_SOURCE_TOGGLE:") -> {
                                                            val p = sceneCmd.removePrefix("SELIVE_SOURCE_TOGGLE:").split("|", limit = 3)
                                                            listOf(p.getOrElse(2) { sceneCmd }, "${p.getOrElse(0) { "SE.Live" }} · ${p.getOrElse(1) { "" }}", "eye", "#6C3483")
                                                        }
                                                        sceneCmd.startsWith("SELIVE_RECORD:") -> {
                                                            val c = sceneCmd.removePrefix("SELIVE_RECORD:")
                                                            listOf("Rec $c", "Grabar $c · SE.Live", "record", "#C0392B")
                                                        }
                                                        sceneCmd.startsWith("SELIVE_REPLAY:") -> {
                                                            val c = sceneCmd.removePrefix("SELIVE_REPLAY:")
                                                            listOf("Clip $c", "Replay $c · SE.Live", "replay", "#7D3C98")
                                                        }
                                                        sceneCmd.startsWith("SELIVE_MULTISTREAM_TOGGLE:") -> {
                                                            val t = sceneCmd.removePrefix("SELIVE_MULTISTREAM_TOGGLE:")
                                                            listOf(t, "Multi-Streaming SE.Live", "stream", "#1F618D")
                                                        }
                                                        sceneCmd == "SELIVE_MUTE_ALERTS" -> listOf("Mute Alertas", "Alertas SE.Live", "mic_off", "#D35400")
                                                        sceneCmd == "SELIVE_SKIP_ALERT" -> listOf("Saltar Alerta", "Alertas SE.Live", "next", "#B7950B")
                                                        sceneCmd == "SELIVE_RELOAD_OVERLAYS" -> listOf("Reload SE", "Overlays SE.Live", "refresh", "#2E86C1")
                                                        sceneCmd.startsWith("SOURCE_TOGGLE:") -> {
                                                            val p = sceneCmd.removePrefix("SOURCE_TOGGLE:").split("|", limit = 2)
                                                            listOf(p.getOrElse(1) { sceneCmd }, "Fuente OBS · ${p.getOrElse(0) { "" }}", "eye", "#16A085")
                                                        }
                                                        else -> listOf(sceneCmd, "Cambiar escena OBS", "layers", "#2196F3")
                                                    }
                                                    Surface(
                                                        color = if (isSceneSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(
                                                            width = if (isSceneSelected) 1.5.dp else 1.dp,
                                                            color = if (isSceneSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable {
                                                                selectedType = "OBS_SCENE_SWITCH"
                                                                actionValue = sceneCmd
                                                                label = displayTitle
                                                                selectedIcon = cardIcon
                                                                selectedColor = cardColor
                                                                requireConfirmation = false
                                                            },
                                                    ) {
                                                        PresetCardContent(
                                                            iconKey = cardIcon,
                                                            accentHex = cardColor,
                                                            title = displayTitle,
                                                            subtitle = displaySub,
                                                            isSelected = isSceneSelected,
                                                        )
                                                    }
                                                }
                                                repeat(presetCols - rowScenes.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                } else {
                                    Text(
                                        text = "Sin escenas cargadas aún (pulsa Refrescar si OBS está abierto).",
                                        color = Color(0xFF6E7690),
                                        fontSize = 10.sp,
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                val obsPresets = presetsByCategory["OBS_SCENE_SWITCH"].orEmpty()
                                Text(
                                    text = s.dlgObsControls,
                                    color = Color(0xFF9499B0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val chunkedObs = remember(presetCols) { obsPresets.chunked(presetCols) }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    chunkedObs.forEach { rowPresets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            rowPresets.forEach { preset ->
                                                val isActionSelected = selectedType == preset.protocolActionType &&
                                                    actionValue.equals(preset.value, ignoreCase = true)
                                                Surface(
                                                    color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(
                                                        width = if (isActionSelected) 1.5.dp else 1.dp,
                                                        color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable {
                                                            selectedType = preset.protocolActionType
                                                            actionValue = preset.value
                                                            label = preset.title
                                                            selectedIcon = preset.defaultIcon
                                                            selectedColor = preset.defaultColor
                                                            requireConfirmation = ButtonModel.isDestructiveAction(
                                                                preset.protocolActionType,
                                                                preset.value,
                                                            )
                                                        },
                                                ) {
                                                    PresetCardContent(
                                                        iconKey = preset.defaultIcon,
                                                        accentHex = preset.defaultColor,
                                                        title = preset.title,
                                                        subtitle = preset.subtitle,
                                                        isSelected = isActionSelected,
                                                    )
                                                }
                                            }
                                            repeat(presetCols - rowPresets.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = s.dlgTikTokLiveScenes,
                                        color = Color(0xFF9499B0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Surface(
                                        color = Color(0xFF151822),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, Color(0xFF282D3E)),
                                        modifier = Modifier.clickable { onFetchTikTokState() },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = s.refresh,
                                                tint = Color(0xFFFE2C55),
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = s.refresh,
                                                color = Color(0xFFFE2C55),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                val ttScenes = tiktokState?.scenes.orEmpty()
                                if (ttScenes.isNotEmpty()) {
                                    val chunkedTtScenes = remember(ttScenes, presetCols) {
                                        ttScenes.chunked(presetCols)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        chunkedTtScenes.forEach { rowScenes ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                rowScenes.forEach { scene ->
                                                    val cmd = "SCENE:${scene.name}"
                                                    val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                                                        actionValue.equals(cmd, ignoreCase = true)
                                                    Surface(
                                                        color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(
                                                            width = if (isSel) 1.5.dp else 1.dp,
                                                            color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable {
                                                                selectedType = "TIKTOK_LIVE_STUDIO"
                                                                actionValue = cmd
                                                                label = scene.name
                                                                selectedIcon = "layers"
                                                                selectedColor = "#FE2C55"
                                                                requireConfirmation = false
                                                            },
                                                    ) {
                                                        PresetCardContent(
                                                            iconKey = "layers",
                                                            accentHex = "#FE2C55",
                                                            title = scene.name,
                                                            subtitle = "Escena TikTok LIVE",
                                                            isSelected = isSel,
                                                        )
                                                    }
                                                }
                                                repeat(presetCols - rowScenes.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }

                                    val activeSceneObj = ttScenes.firstOrNull {
                                        it.name.equals(tiktokState?.activeScene, ignoreCase = true)
                                    } ?: ttScenes.firstOrNull()
                                    val ttSources = activeSceneObj?.sources.orEmpty()
                                    if (activeSceneObj != null && ttSources.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "Fuentes de '${activeSceneObj.name}':",
                                            color = Color(0xFF9499B0),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val chunkedSources = remember(ttSources, presetCols) {
                                            ttSources.chunked(presetCols)
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            chunkedSources.forEach { rowSources ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    rowSources.forEach { src ->
                                                        val cmd = "SOURCE_TOGGLE:${activeSceneObj.name}|${src.value}|${src.label}"
                                                        val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                                                            actionValue.equals(cmd, ignoreCase = true)
                                                        Surface(
                                                            color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                                                            shape = RoundedCornerShape(10.dp),
                                                            border = BorderStroke(
                                                                width = if (isSel) 1.5.dp else 1.dp,
                                                                color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                                                            ),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .clickable {
                                                                    selectedType = "TIKTOK_LIVE_STUDIO"
                                                                    actionValue = cmd
                                                                    label = src.label.ifBlank { src.value }
                                                                    selectedIcon = "eye"
                                                                    selectedColor = "#E74C3C"
                                                                    requireConfirmation = false
                                                                },
                                                        ) {
                                                            PresetCardContent(
                                                                iconKey = "eye",
                                                                accentHex = "#E74C3C",
                                                                title = src.label.ifBlank { src.value },
                                                                subtitle = "Mostrar / ocultar fuente",
                                                                isSelected = isSel,
                                                            )
                                                        }
                                                    }
                                                    repeat(presetCols - rowSources.size) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                } else {
                                    Text(
                                        text = "Sin escenas de TikTok LIVE cargadas (pulsa Refrescar si está abierto).",
                                        color = Color(0xFF6E7690),
                                        fontSize = 10.sp,
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                // Canales dinámicos de TikTok LIVE Studio 1.41.2 (Mics, Audio, Soundboard, Vibes, Encuestas, Efectos y Filtros)
                                val dynamicTikTokPresets = remember(tiktokState) {
                                    buildList {
                                        tiktokState?.micList.orEmpty().forEach { ch ->
                                            add(
                                                ActionPreset(
                                                    "TIKTOK_LIVE_STUDIO",
                                                    "MIC_MUTE:${ch.id}|${ch.name}",
                                                    ch.name.ifBlank { ch.id },
                                                    "Mute Mic • ${ch.volume}%",
                                                    "mic_off",
                                                    "#DC2626",
                                                ),
                                            )
                                        }
                                        tiktokState?.audioList.orEmpty().forEach { ch ->
                                            add(
                                                ActionPreset(
                                                    "TIKTOK_LIVE_STUDIO",
                                                    "AUDIO_MUTE:${ch.id}|${ch.name}",
                                                    ch.name.ifBlank { ch.id },
                                                    "Mute Audio • ${ch.volume}%",
                                                    "mute",
                                                    "#EA580C",
                                                ),
                                            )
                                        }
                                        tiktokState?.soundEffects.orEmpty().forEach { sfx ->
                                            add(
                                                ActionPreset(
                                                    "TIKTOK_LIVE_STUDIO",
                                                    "SOUND_EFFECT:$sfx",
                                                    sfx,
                                                    "Soundboard TikTok",
                                                    "soundboard",
                                                    "#CA8A04",
                                                ),
                                            )
                                        }
                                        tiktokState?.vibes.orEmpty().forEach { v ->
                                            add(
                                                ActionPreset(
                                                    "TIKTOK_LIVE_STUDIO",
                                                    "VIBE:${v.id}|${v.name}",
                                                    v.name.ifBlank { v.id },
                                                    "Vibe LIVE",
                                                    "audio_pc",
                                                    "#7E22CE",
                                                ),
                                            )
                                        }
                                        tiktokState?.voteTypes.orEmpty().forEach { vt ->
                                            add(
                                                ActionPreset(
                                                    "TIKTOK_LIVE_STUDIO",
                                                    "VOTE:$vt",
                                                    vt,
                                                    "Encuesta TikTok",
                                                    "chart",
                                                    "#15803D",
                                                ),
                                            )
                                        }
                                        val defaultCam = tiktokState?.cameraSources?.firstOrNull { it.isDefault }
                                            ?: tiktokState?.cameraSources?.firstOrNull()
                                        if (defaultCam != null) {
                                            tiktokState?.cameraEffectCategories.orEmpty()
                                                .flatMap { cat ->
                                                    cat.effects.take(12).map { eff ->
                                                        ActionPreset(
                                                            "TIKTOK_LIVE_STUDIO",
                                                            "CAMERA_EFFECT:${defaultCam.value}|${cat.key}|${eff.value}|${eff.label}",
                                                            eff.label.ifBlank { eff.value },
                                                            "Cámara • ${cat.name}",
                                                            "sparkles",
                                                            "#BE185D",
                                                        )
                                                    }
                                                }
                                                .take(18)
                                                .forEach { add(it) }
                                        }
                                        val firstFilterDev = tiktokState?.audioFilters?.devices?.firstOrNull()
                                        if (firstFilterDev != null) {
                                            tiktokState?.audioFilters?.categories.orEmpty()
                                                .flatMap { cat ->
                                                    cat.presets.take(12).map { p ->
                                                        ActionPreset(
                                                            "TIKTOK_LIVE_STUDIO",
                                                            "AUDIO_FILTER:${firstFilterDev.value}|${cat.filterType}|$p",
                                                            p,
                                                            "Filtro • ${cat.filterType}",
                                                            "sliders",
                                                            "#0369A1",
                                                        )
                                                    }
                                                }
                                                .take(18)
                                                .forEach { add(it) }
                                        }
                                    }
                                }
                                if (dynamicTikTokPresets.isNotEmpty()) {
                                    Text(
                                        text = "Audio, Soundboard, Vibes y Efectos detectados:",
                                        color = Color(0xFF9499B0),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val chunkedDyn = remember(dynamicTikTokPresets, presetCols) {
                                        dynamicTikTokPresets.chunked(presetCols)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        chunkedDyn.forEach { rowItems ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                rowItems.forEach { preset ->
                                                    val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                                                        actionValue.equals(preset.value, ignoreCase = true)
                                                    Surface(
                                                        color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(
                                                            width = if (isSel) 1.5.dp else 1.dp,
                                                            color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable {
                                                                selectedType = preset.protocolActionType
                                                                actionValue = preset.value
                                                                label = preset.title
                                                                selectedIcon = preset.defaultIcon
                                                                selectedColor = preset.defaultColor
                                                                requireConfirmation = false
                                                            },
                                                    ) {
                                                        PresetCardContent(
                                                            iconKey = preset.defaultIcon,
                                                            accentHex = preset.defaultColor,
                                                            title = preset.title,
                                                            subtitle = preset.subtitle,
                                                            isSelected = isSel,
                                                        )
                                                    }
                                                }
                                                repeat(presetCols - rowItems.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                val ttPresets = presetsByCategory["TIKTOK_LIVE_STUDIO"].orEmpty()
                                Text(
                                    text = s.dlgTikTokControls,
                                    color = Color(0xFF9499B0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val chunkedTt = remember(presetCols) { ttPresets.chunked(presetCols) }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    chunkedTt.forEach { rowPresets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            rowPresets.forEach { preset ->
                                                val isActionSelected = selectedType == preset.protocolActionType &&
                                                    actionValue.equals(preset.value, ignoreCase = true)
                                                Surface(
                                                    color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(
                                                        width = if (isActionSelected) 1.5.dp else 1.dp,
                                                        color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable {
                                                            selectedType = preset.protocolActionType
                                                            actionValue = preset.value
                                                            label = preset.title
                                                            selectedIcon = preset.defaultIcon
                                                            selectedColor = preset.defaultColor
                                                            requireConfirmation = ButtonModel.isDestructiveAction(
                                                                preset.protocolActionType,
                                                                preset.value,
                                                            )
                                                        },
                                                ) {
                                                    PresetCardContent(
                                                        iconKey = preset.defaultIcon,
                                                        accentHex = preset.defaultColor,
                                                        title = preset.title,
                                                        subtitle = preset.subtitle,
                                                        isSelected = isActionSelected,
                                                    )
                                                }
                                            }
                                            repeat(presetCols - rowPresets.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Selector de paneles de la app y páginas cuando la categoría es NAVIGATE
                        if (selectedCategory == "NAVIGATE") {
                            Text(
                                text = s.dlgAppPanels,
                                color = Color(0xFF9499B0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val chunkedPanels = remember(presetCols) { appPanelPresets.chunked(2) }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunkedPanels.forEach { rowPanels ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowPanels.forEach { preset ->
                                            val isSelected = selectedType == "NAVIGATE" &&
                                                actionValue.equals(preset.value, ignoreCase = true)
                                            Surface(
                                                color = if (isSelected) Color(0xFF28255A) else Color(0xFF151822),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedType = "NAVIGATE"
                                                        actionValue = preset.value
                                                        label = preset.title
                                                        selectedIcon = preset.defaultIcon
                                                        selectedColor = preset.defaultColor
                                                        requireConfirmation = false
                                                    },
                                            ) {
                                                PresetCardContent(
                                                    iconKey = preset.defaultIcon,
                                                    accentHex = preset.defaultColor,
                                                    title = preset.title,
                                                    subtitle = preset.subtitle,
                                                    isSelected = isSelected,
                                                )
                                            }
                                        }
                                        repeat(2 - rowPanels.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                            if (availableProfiles.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = s.dlgTargetPage,
                                    color = Color(0xFF9499B0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val chunkedProfiles = remember(availableProfiles, presetCols) {
                                    availableProfiles.chunked(presetCols)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    chunkedProfiles.forEach { rowProfiles ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            rowProfiles.forEach { profile ->
                                                val isSelected = actionValue == profile.id || actionValue.equals(profile.name, ignoreCase = true)
                                                Surface(
                                                    color = if (isSelected) Color(0xFF28255A) else Color(0xFF151822),
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = if (isSelected) Color(0xFF818CF8) else Color(0xFF282D3E),
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable {
                                                            selectedType = "NAVIGATE"
                                                            actionValue = profile.id
                                                            label = profile.name
                                                            selectedIcon = "page"
                                                            selectedColor = "#4F46E5"
                                                        },
                                                ) {
                                                    PresetCardContent(
                                                        iconKey = "page",
                                                        accentHex = "#818CF8",
                                                        title = profile.name,
                                                        subtitle = s.dlgGoToPage,
                                                        isSelected = isSelected,
                                                    )
                                                }
                                            }
                                            repeat(presetCols - rowProfiles.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Constructor visual de Multi-Acción (Macro secuencial)
                        if (selectedCategory == "MULTI_ACTION") {
                            Text(
                                text = s.dlgMacroTemplates,
                                color = Color(0xFF9499B0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    Triple(
                                        "🎬 Stream",
                                        "#FE2C55",
                                        listOf(
                                            MacroStep("OBS_SCENE_SWITCH", "Escena Principal", 200L),
                                            MacroStep("MEDIA_CONTROL", "SPOTIFY_MUTE", 150L),
                                            MacroStep("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", 150L),
                                        ),
                                    ),
                                    Triple(
                                        "🔇 BRB",
                                        "#E67E22",
                                        listOf(
                                            MacroStep("MEDIA_CONTROL", "VOLUME_MUTE", 120L),
                                            MacroStep("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", 120L),
                                        ),
                                    ),
                                    Triple(
                                        "🎵 Spotify ON",
                                        "#1DB954",
                                        listOf(
                                            MacroStep("MEDIA_CONTROL", "SPOTIFY_OPEN", 600L),
                                            MacroStep("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", 150L),
                                        ),
                                    ),
                                ).forEach { (tplTitle, tplColor, tplSteps) ->
                                    Surface(
                                        color = Color(0xFF151822),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFF282D3E)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                selectedType = "MULTI_ACTION"
                                                macroSteps = tplSteps
                                                actionValue = GsonProvider.gson.toJson(tplSteps)
                                                label = tplTitle
                                                selectedIcon = "stream"
                                                selectedColor = tplColor
                                            },
                                    ) {
                                        Text(
                                            text = tplTitle,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Selector rápido de tipo de paso + valor + delay
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                listOf(
                                    "MEDIA_CONTROL" to "Audio",
                                    "KEYBOARD_HOTKEY" to "Atajo",
                                    "OBS_SCENE_SWITCH" to "OBS",
                                    "TIKTOK_LIVE_STUDIO" to "TikTok",
                                    "VOICEMEETER" to "Voicemeeter",
                                    "LAUNCH_APP" to "App",
                                ).forEach { (stepCode, stepLabel) ->
                                    val active = newStepType == stepCode
                                    Surface(
                                        color = if (active) Color(0xFF2E2252) else Color(0xFF151822),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, if (active) Color(0xFFA855F7) else Color(0xFF282D3E)),
                                        modifier = Modifier.clickable { newStepType = stepCode },
                                    ) {
                                        Text(
                                            text = stepLabel,
                                            color = if (active) Color.White else Color(0xFF9499B0),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1.4f)) {
                                    StyledInput(
                                        value = newStepValue,
                                        onValueChange = { newStepValue = it },
                                        placeholder = "Comando (ej. PLAY_PAUSE, TOGGLE_MIC)",
                                        label = "COMANDO DEL PASO",
                                    )
                                }
                                Box(modifier = Modifier.weight(0.6f)) {
                                    StyledInput(
                                        value = newStepDelayText,
                                        onValueChange = { newStepDelayText = it.filter(Char::isDigit) },
                                        placeholder = "200",
                                        label = "ESPERA MS",
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    val cleanVal = newStepValue.trim()
                                    if (cleanVal.isNotEmpty()) {
                                        val next = macroSteps + MacroStep(
                                            actionType = newStepType,
                                            actionValue = cleanVal,
                                            delayMs = newStepDelayText.toLongOrNull()?.coerceIn(0L, 60_000L) ?: 150L,
                                        )
                                        macroSteps = next
                                        selectedType = "MULTI_ACTION"
                                        actionValue = GsonProvider.gson.toJson(next)
                                        if (label.isBlank()) {
                                            label = "Multi-Acción"
                                            selectedIcon = "stream"
                                            selectedColor = "#4F46E5"
                                        }
                                        newStepValue = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(36.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5B21B6)),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(s.dlgAddMacroStep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            if (macroSteps.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    macroSteps.forEachIndexed { idx, step ->
                                        Surface(
                                            color = Color(0xFF151822),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, Color(0xFF282D3E)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${idx + 1}. ${step.actionValue}",
                                                        color = Color.White,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = "${step.actionType} • espera ${step.delayMs}ms",
                                                        color = Color(0xFF9499B0),
                                                        fontSize = 9.5.sp,
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val updated = macroSteps.filterIndexed { i, _ -> i != idx }
                                                        macroSteps = updated
                                                        actionValue = GsonProvider.gson.toJson(updated)
                                                    },
                                                    modifier = Modifier.size(26.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Quitar paso",
                                                        tint = Color(0xFFFF453A),
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        StyledInput(
                            value = actionValue,
                            onValueChange = {
                                actionValue = it
                                if (selectedCategory == "OPEN_URL") {
                                    selectedType = "OPEN_URL"
                                } else if (selectedType == "NONE" || selectedType.isBlank()) {
                                    selectedType = categoryTabs.find { c -> c.id == selectedCategory }?.protocolActionType ?: "LAUNCH_APP"
                                }
                            },
                            label = if (selectedCategory == "OPEN_URL") "Dirección web (URL)" else s.dlgCommandAssigned,
                            placeholder = if (selectedCategory == "OPEN_URL") "https://www.youtube.com" else s.dlgCommandPlaceholder,
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        SectionHeader(text = s.dlgStep2Appearance)

                        StyledInput(
                            value = label,
                            onValueChange = { label = it },
                            label = s.dlgLabelVisible,
                            placeholder = s.dlgLabelPlaceholder,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(text = s.dlgButtonColor, color = Color(0xFF9499B0), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            colors.forEach { hex ->
                                val color = Color(hex.toColorInt())
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = 2.dp,
                                            color = if (selectedColor.equals(hex, ignoreCase = true)) Color.White else Color.Transparent,
                                            shape = CircleShape,
                                        )
                                        .clickable { selectedColor = hex },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(text = s.dlgIcon, color = Color(0xFF9499B0), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(modifier = Modifier.height(100.dp)) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (isWideDialog) 8 else 5),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    IconItem(
                                        name = "none",
                                        isSelected = selectedIcon == "none",
                                        onClick = { selectedIcon = "none" },
                                    )
                                }
                                items(IconMapper.getAllIconNames()) { name ->
                                    IconItem(
                                        name = name,
                                        isSelected = selectedIcon == name,
                                        onClick = { selectedIcon = name },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        SectionHeader(text = s.dlgStep4Security)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (requireConfirmation) Color(0xFFF59E0B).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            requireConfirmation = !requireConfirmation
                                            if (requireConfirmation) isPushToTalk = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.dlgConfirmHold,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = s.dlgConfirmHoldDesc,
                                            color = Color(0xFF9499B0),
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Switch(
                                        checked = requireConfirmation,
                                        onCheckedChange = {
                                            requireConfirmation = it
                                            if (it) isPushToTalk = false
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFFF59E0B),
                                        ),
                                    )
                                }
                            }

                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isPushToTalk) Color(0xFF00E676).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            isPushToTalk = !isPushToTalk
                                            if (isPushToTalk) requireConfirmation = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.dlgPtt,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = s.dlgPttDesc,
                                            color = Color(0xFF9499B0),
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Switch(
                                        checked = isPushToTalk,
                                        onCheckedChange = {
                                            isPushToTalk = it
                                            if (it) requireConfirmation = false
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFF00C853),
                                        ),
                                    )
                                }
                            }

                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (longPressValue.isNotBlank()) Color(0xFF38BDF8).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = s.dlgLongPress,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        listOf(
                                            Triple("Mute PC", "MEDIA_CONTROL", "VOLUME_MUTE"),
                                            Triple("Mic TikTok", "TIKTOK_LIVE_STUDIO", "TOGGLE_MIC"),
                                            Triple("Play/Pause", "MEDIA_CONTROL", "PLAY_PAUSE"),
                                            Triple("Spotify Mute", "MEDIA_CONTROL", "SPOTIFY_MUTE"),
                                            Triple(s.delete, "", ""),
                                        ).forEach { (chipLabel, chipType, chipVal) ->
                                            val isChipSelected = chipVal.isNotEmpty() && longPressValue == chipVal
                                            Surface(
                                                color = if (isChipSelected) Color(0xFF1B334D) else Color(0xFF1C202E),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isChipSelected) Color(0xFF38BDF8) else Color(0xFF2E364F),
                                                ),
                                                modifier = Modifier.clickable {
                                                    longPressType = chipType
                                                    longPressValue = chipVal
                                                },
                                            ) {
                                                Text(
                                                    text = chipLabel,
                                                    color = if (chipVal.isEmpty()) Color(0xFFFF8A80) else Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                    StyledInput(
                                        value = longPressValue,
                                        onValueChange = {
                                            longPressValue = it
                                            if (it.isNotBlank() && longPressType.isBlank()) {
                                                longPressType = "MEDIA_CONTROL"
                                            }
                                        },
                                        placeholder = s.dlgCommandPlaceholder,
                                        label = if (longPressType.isBlank()) "—" else longPressType,
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("⇄ Toggle 2 estados (ON / OFF)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Switch(checked = toggleStateEnabled, onCheckedChange = { toggleStateEnabled = it })
                                    }
                                    if (toggleStateEnabled) {
                                        StyledInput(
                                            value = toggleLabel,
                                            onValueChange = { toggleLabel = it },
                                            placeholder = "Etiqueta cuando está ON (ej. Activo)",
                                            label = "Etiqueta ON",
                                        )
                                        StyledInput(
                                            value = toggleColor,
                                            onValueChange = { toggleColor = it },
                                            placeholder = "Color hex ON (ej. #16A34A)",
                                            label = "Color ON",
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    StyledInput(
                                        value = doubleTapValue,
                                        onValueChange = {
                                            doubleTapValue = it
                                            if (it.isNotBlank() && doubleTapType.isBlank()) {
                                                doubleTapType = selectedType.takeIf { t -> t != "NONE" } ?: "MEDIA_CONTROL"
                                            }
                                        },
                                        placeholder = "Valor opcional para Doble Toque",
                                        label = "Doble Toque (2T)",
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Tamaño:", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                                        listOf(1 to "1×1 Normal", 2 to "2×1 Ancho").forEach { (spanVal, spanLbl) ->
                                            Surface(
                                                color = if (colSpan == spanVal) Color(0xFF2563EB) else Color(0xFF1A1B26),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.clickable { colSpan = spanVal },
                                            ) {
                                                Text(
                                                    text = spanLbl,
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    val isDialActive = widgetKind.equals("dial", ignoreCase = true)
                                    val activeDialPresetKey = remember(dialTarget) { CoherentDialCatalog.parsePresetKey(dialTarget) }
                                    val activeDialPreset = remember(activeDialPresetKey) { CoherentDialCatalog.findPreset(activeDialPresetKey) }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "🎛️ Dial Rotativo",
                                            color = if (isDialActive) Color(0xFF38BDF8) else Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Switch(
                                            checked = isDialActive,
                                            onCheckedChange = { enabled ->
                                                if (enabled) {
                                                    widgetKind = "dial"
                                                    val preset = CoherentDialCatalog.findPreset(
                                                        CoherentDialCatalog.parsePresetKey(dialTarget),
                                                    )
                                                    dialTarget = preset.target
                                                    dialMinText = preset.defaultMin.toString()
                                                    dialMaxText = preset.defaultMax.toString()
                                                    dialStepText = preset.defaultStep.toString()
                                                    dialUnit = preset.defaultUnit
                                                    if (label.isBlank()) label = preset.defaultLabel
                                                    if (selectedIcon.isBlank() || selectedIcon.equals("none", ignoreCase = true)) {
                                                        selectedIcon = preset.defaultIcon
                                                    }
                                                } else {
                                                    widgetKind = "button"
                                                }
                                            },
                                        )
                                    }
                                    Text(
                                        text = if (isDialActive) {
                                            activeDialPreset.hint
                                        } else {
                                            "Actívalo en cualquier botón para elegir entre Edición, Navegación o Diseño."
                                        },
                                        color = if (isDialActive) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                    )
                                    if (isDialActive) {
                                        DialDropdownField(
                                            label = "Acción del Dial (giro ↺ / ↻)",
                                            selectedKey = activeDialPresetKey,
                                            options = CoherentDialCatalog.dropdownOptions,
                                            onSelect = { newKey ->
                                                val preset = CoherentDialCatalog.findPreset(newKey)
                                                val isDefaultOrBlankLabel = label.isBlank() ||
                                                    CoherentDialCatalog.presets.any { it.defaultLabel.equals(label.trim(), ignoreCase = true) }
                                                dialTarget = preset.target
                                                dialMinText = preset.defaultMin.toString()
                                                dialMaxText = preset.defaultMax.toString()
                                                dialStepText = preset.defaultStep.toString()
                                                dialUnit = preset.defaultUnit
                                                if (isDefaultOrBlankLabel) label = preset.defaultLabel
                                                if (selectedIcon.isBlank() || selectedIcon.equals("none", ignoreCase = true)) {
                                                    selectedIcon = preset.defaultIcon
                                                }
                                            },
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialMinText,
                                                    onValueChange = { dialMinText = it },
                                                    placeholder = "-100",
                                                    label = "Mín",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialMaxText,
                                                    onValueChange = { dialMaxText = it },
                                                    placeholder = "100",
                                                    label = "Máx",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialStepText,
                                                    onValueChange = { dialStepText = it },
                                                    placeholder = "1",
                                                    label = "Paso",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialUnit,
                                                    onValueChange = { dialUnit = it },
                                                    placeholder = "%",
                                                    label = "Unidad",
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // Barra inferior fija compacta en una sola fila (ideal para Vertical y Horizontal)
                    HorizontalDivider(color = Color(0xFF262B3D), thickness = 1.dp)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1E2231),
                                contentColor = Color(0xFFCDD6F4),
                            ),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = s.cancel.uppercase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }

                        if (onDelete != null) {
                            Button(
                                onClick = onDelete,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(42.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = s.delete,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = s.delete.uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val normalizedValue = if (selectedType == "OPEN_URL") {
                                    val trimmed = actionValue.trim()
                                    if (trimmed.isNotEmpty() &&
                                        !trimmed.contains('|') &&
                                        !trimmed.startsWith("http://", ignoreCase = true) &&
                                        !trimmed.startsWith("https://", ignoreCase = true)
                                    ) {
                                        "https://$trimmed"
                                    } else {
                                        trimmed
                                    }
                                } else {
                                    actionValue
                                }
                                val resolvedActionValue = if (selectedType == "MULTI_ACTION" && macroSteps.isNotEmpty()) {
                                    GsonProvider.gson.toJson(macroSteps)
                                } else {
                                    normalizedValue
                                }
                                val inferredWidget = liveWidget.trim().takeIf { it.isNotEmpty() }
                                val parsedMin = dialMinText.trim().toIntOrNull() ?: 0
                                val parsedMax = (dialMaxText.trim().toIntOrNull() ?: 100).let {
                                    if (it > parsedMin) it else parsedMin + 100
                                }
                                val parsedStep = (dialStepText.trim().toIntOrNull() ?: 5).coerceIn(1, 100)
                                val saveAsDial = widgetKind.equals("dial", ignoreCase = true)
                                val normalizedDialTarget = if (saveAsDial) {
                                    CoherentDialCatalog.findPreset(CoherentDialCatalog.parsePresetKey(dialTarget)).target
                                } else {
                                    dialTarget.trim().ifBlank { "SCRUB" }
                                }
                                onSave(
                                    button.copy(
                                        label = label,
                                        iconName = selectedIcon,
                                        backgroundColor = selectedColor,
                                        actionType = selectedType,
                                        actionValue = resolvedActionValue,
                                        requireConfirmation = requireConfirmation,
                                        isPushToTalk = isPushToTalk,
                                        longPressActionType = longPressType.trim().takeIf { it.isNotEmpty() && longPressValue.isNotBlank() },
                                        longPressActionValue = longPressValue.trim().takeIf { it.isNotEmpty() },
                                        doubleTapActionType = doubleTapType.trim().takeIf { it.isNotEmpty() && doubleTapValue.isNotBlank() },
                                        doubleTapActionValue = doubleTapValue.trim().takeIf { it.isNotEmpty() },
                                        toggleStateEnabled = toggleStateEnabled,
                                        toggleLabel = toggleLabel.trim().takeIf { it.isNotEmpty() },
                                        toggleColor = toggleColor.trim().takeIf { it.isNotEmpty() },
                                        colSpan = colSpan,
                                        liveWidget = inferredWidget,
                                        macroSteps = if (selectedType == "MULTI_ACTION") macroSteps else emptyList(),
                                        widgetKind = if (saveAsDial) "dial" else "button",
                                        dialMin = parsedMin,
                                        dialMax = parsedMax,
                                        dialStep = parsedStep,
                                        dialValue = button.dialValue.coerceIn(parsedMin, parsedMax),
                                        dialUnit = dialUnit,
                                        dialTarget = normalizedDialTarget,
                                        dialPressActionType = if (saveAsDial) null else button.dialPressActionType,
                                        dialPressActionValue = if (saveAsDial) null else button.dialPressActionValue,
                                    ),
                                )
                            },
                            modifier = Modifier
                                .weight(1.2f)
                                .height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2563EB),
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = s.save.uppercase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VectorIconBadge(
    iconKey: String,
    accentColor: Color,
    size: Dp = 24.dp,
    iconSize: Dp = 14.dp,
) {
    val vector = IconMapper.getIcon(iconKey) ?: IconMapper.getIcon("default")
    Surface(
        modifier = Modifier.size(size),
        color = accentColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (vector != null) {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

@Composable
private fun PresetCardContent(
    iconKey: String,
    accentHex: String,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    horizontalPadding: Dp = 9.dp,
    verticalPadding: Dp = 7.dp,
) {
    val accent = remember(accentHex) {
        try {
            Color(accentHex.toColorInt())
        } catch (_: Throwable) {
            Color(0xFF60A5FA)
        }
    }
    Row(
        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VectorIconBadge(
            iconKey = iconKey,
            accentColor = accent,
            size = 24.dp,
            iconSize = 14.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isSelected) Color(0xFF00E676) else Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color(0xFF9499B0),
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun IconItem(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick),
        color = if (isSelected) Color(0xFF2563EB) else Color(0xFF1A1B26),
        shape = RoundedCornerShape(8.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (name == "none") {
                Text("X", color = Color.White, fontSize = 12.sp)
            } else {
                IconMapper.getIcon(name)?.let {
                    Icon(
                        imageVector = it,
                        contentDescription = name,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

internal data class DialActionPreset(
    val key: String,
    val display: String,
    val target: String,
    val defaultMin: Int,
    val defaultMax: Int,
    val defaultStep: Int,
    val defaultUnit: String,
    val defaultLabel: String,
    val defaultIcon: String,
    val hint: String,
)

internal object CoherentDialCatalog {
    val presets: List<DialActionPreset> = listOf(
        DialActionPreset("SCRUB", "🎬 Edición — Línea de tiempo / Scrub (◀ ↔ ▶)", "SCRUB", -100, 100, 1, "", "Timeline", "fast_forward", "Gira ↺ / ↻ para moverte por la línea de tiempo"),
        DialActionPreset("ZOOM", "🔍 Edición — Zoom (Alejar ↔ Acercar)", "ZOOM", 10, 400, 10, "%", "Zoom", "zoom_in", "Gira ↺ / ↻ para alejar o acercar (Ctrl − / +)"),
        DialActionPreset("SCROLL", "🖱️ Navegación — Scroll vertical (Arriba ↔ Abajo)", "SCROLL", 0, 100, 2, "", "Scroll", "swap_vert", "Gira ↺ / ↻ para desplazarte verticalmente"),
        DialActionPreset("TAB_SWITCH", "🗂️ Navegación — Cambiar pestañas (Ctrl+Tab)", "TAB_SWITCH", 0, 100, 1, "", "Pestañas", "tab", "Gira ↺ / ↻ para cambiar entre pestañas"),
        DialActionPreset("BRUSH_SIZE", "🖌️ Diseño — Tamaño de pincel ([ ↔ ])", "BRUSH_SIZE", 1, 500, 5, "px", "Pincel", "brush", "Gira ↺ / ↻ para ajustar el tamaño del pincel"),
    )

    val dropdownOptions: List<Pair<String, String>> = presets.map { it.key to it.display }

    fun parsePresetKey(target: String?): String = when (target.orEmpty().trim().uppercase()) {
        "ZOOM" -> "ZOOM"
        "SCROLL", "MOUSE_SCROLL" -> "SCROLL"
        "TAB_SWITCH" -> "TAB_SWITCH"
        "BRUSH_SIZE" -> "BRUSH_SIZE"
        else -> "SCRUB"
    }

    fun findPreset(key: String?): DialActionPreset =
        presets.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: presets.first()
}

@Composable
private fun DialDropdownField(
    label: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = options.firstOrNull { it.first.equals(selectedKey, ignoreCase = true) }?.second
        ?: options.firstOrNull()?.second.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = Color(0xFF94A3B8),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                color = Color(0xFF1A1E2E),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (expanded) Color(0xFF38BDF8) else Color(0xFF2E364F)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedTitle,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .background(Color(0xFF1B2030))
                    .border(1.dp, Color(0xFF2E364F), RoundedCornerShape(8.dp)),
            ) {
                options.forEach { (key, title) ->
                    val isSel = key.equals(selectedKey, ignoreCase = true)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = title,
                                color = if (isSel) Color(0xFF38BDF8) else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            onSelect(key)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}
