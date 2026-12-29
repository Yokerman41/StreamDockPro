package com.streamdock.pro.ui.components

import androidx.compose.ui.graphics.Color
import com.streamdock.pro.ui.i18n.AppStrings

internal fun localizedCategoryTitle(id: String, s: AppStrings): String = when (id) {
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

internal data class ActionCategoryTab(
    val id: String,
    val title: String,
    val protocolActionType: String,
    val accentColor: Color,
    val iconKey: String,
)

internal data class ActionPreset(
    val protocolActionType: String,
    val value: String,
    val title: String,
    val subtitle: String,
    val defaultIcon: String,
    val defaultColor: String,
)

internal data class WindowsHotkeyEntry(
    val group: String,
    val preset: ActionPreset,
)

internal data class UrlPresetEntry(
    val group: String,
    val preset: ActionPreset,
    val badgeColor: String = preset.defaultColor,
    val keywords: String = "",
)

internal val urlPresetGroups = listOf(
    "Todos",
    "Streaming",
    "Redes",
    "IA",
    "Productividad",
    "Buscadores",
    "Gaming",
    "Compras",
)

internal val urlPresetCatalog: List<UrlPresetEntry> = listOf(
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

internal val windowsHotkeyGroups = listOf(
    "Todos",
    "Edición",
    "Ventanas",
    "Sistema",
    "Capturas",
    "Navegador",
    "Archivos",
    "Accesibilidad",
)

internal val windowsHotkeyCatalog: List<WindowsHotkeyEntry> = listOf(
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

internal val categoryTabs = listOf(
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

internal val appPanelPresets = listOf(
    ActionPreset("NAVIGATE", "PANEL:QUICK_DECK", "Quick Deck", "Abrir panel completo Quick Deck", "bolt", "#2196F3"),
    ActionPreset("NAVIGATE", "PANEL:PC_MONITOR", "Monitor PC", "CPU, GPU, Temp, RAM y Red", "chart", "#10B981"),
    ActionPreset("NAVIGATE", "PANEL:OBS_STUDIO", "Panel OBS", "Abrir consola OBS Studio", "obs", "#4F46E5"),
    ActionPreset("NAVIGATE", "PANEL:TIKTOK_LIVE", "TikTok LIVE", "Abrir consola TikTok LIVE", "tiktok", "#FE2C55"),
)

internal val presetsByCategory: Map<String, List<ActionPreset>> = mapOf(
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
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A1", "Salida Master A1", "Altavoces Realtek (ON/MUTE)", "headphones", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A2", "Salida Master A2", "GPM27Q NVIDIA (ON/MUTE)", "headphones", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A3", "Salida Master A3", "Altavoces F998 (ON/MUTE)", "headphones", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B1", "Salida Master B1", "Canal Virtual OBS/Stream", "stream", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B2", "Salida Master B2", "Canal Virtual AUX", "stream", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute", "Activar/Mute Mic", "Micrófono Realtek", "mic_off", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A1", "Mic -> Salida A1", "Altavoces Realtek", "mic", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A2", "Mic -> Salida A2", "GPM27Q NVIDIA", "mic", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A3", "Mic -> Salida A3", "Altavoces F998", "mic", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B1", "Mic -> Salida B1", "OBS Studio / Discord", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B2", "Mic -> Salida B2", "Virtual AUX Out", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP0", "Fader Micrófono", "Ganancia Mic en perfil", "sliders", "#FFB86C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].Mute", "Activar/Mute VAIO", "Audio PC / Juegos", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A1", "VAIO -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A2", "VAIO -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A3", "VAIO -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B1", "VAIO -> Salida B1", "Audio PC a OBS", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B2", "VAIO -> Salida B2", "Audio PC a AUX B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP3", "Fader VAIO PC", "Volumen Voicemeeter Input", "sliders", "#FFB86C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].Mute", "Activar/Mute AUX", "Discord / Spotify", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A1", "AUX -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A2", "AUX -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A3", "AUX -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B1", "AUX -> Salida B1", "AUX a OBS Studio", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B2", "AUX -> Salida B2", "AUX a B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP4", "Fader AUX", "Volumen Voicemeeter AUX", "sliders", "#FFB86C"),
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

internal fun inferInitialCategory(actionType: String, actionValue: String): String = when {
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
