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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
    "SOUNDBOARD" -> "🔊 Soundboard"
    "OPEN_URL" -> "🌐 Abrir URL"
    else -> id
}

private data class ActionCategoryTab(
    val id: String,
    val title: String,
    val protocolActionType: String,
    val accentColor: Color,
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
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+C", "📋 Copiar", "Ctrl + C", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+X", "✂️ Cortar", "Ctrl + X", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+V", "📥 Pegar", "Ctrl + V", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+V", "📝 Pegar sin formato", "Ctrl + Shift + V", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "WIN+V", "📑 Historial portapapeles", "Win + V", "apps", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+Z", "↩️ Deshacer", "Ctrl + Z", "prev", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+Y", "↪️ Rehacer", "Ctrl + Y", "next", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+A", "☑️ Seleccionar todo", "Ctrl + A", "keyboard", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+S", "💾 Guardar", "Ctrl + S", "apps", "#0D9488")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+S", "💾 Guardar como", "Ctrl + Shift + S", "apps", "#0F766E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+P", "🖨️ Imprimir", "Ctrl + P", "keyboard", "#475569")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+F", "🔍 Buscar", "Ctrl + F", "apps", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+H", "🔁 Reemplazar", "Ctrl + H", "apps", "#2563EB")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+N", "📄 Nuevo", "Ctrl + N", "apps", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "CTRL+O", "📂 Abrir archivo", "Ctrl + O", "folder", "#34495E")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "DELETE", "🗑️ Eliminar", "Supr (Del)", "error", "#DC2626")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "SHIFT+DELETE", "⚠️ Eliminar perm.", "Shift + Supr", "error", "#B91C1C")),
    WindowsHotkeyEntry("Edición", ActionPreset("KEYBOARD_HOTKEY", "F2", "✏️ Renombrar", "F2", "keyboard", "#475569")),

    // Ventanas y Escritorios Virtuales
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+TAB", "🔄 Cambiar ventana", "Alt + Tab", "apps", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+TAB", "🪟 Vista de tareas", "Win + Tab", "apps", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+F4", "❌ Cerrar app", "Alt + F4", "error", "#DC2626")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+ESC", "🔀 Alternar ventanas", "Alt + Esc", "apps", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "ALT+SPACE", "☰ Menú ventana", "Alt + Espacio", "apps", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+D", "🖥️ Mostrar escritorio", "Win + D", "computer", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+M", "➖ Minimizar todas", "Win + M", "computer", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+M", "🔼 Restaurar todas", "Win + Shift + M", "computer", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+HOME", "🏠 Minimizar otras", "Win + Inicio", "computer", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+COMMA", "👁️ Vistazo escritorio", "Win + ,", "computer", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+LEFT", "⬅️ Acoplar izquierda", "Win + ⬅️", "prev", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+RIGHT", "➡️ Acoplar derecha", "Win + ➡️", "next", "#0284C7")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+UP", "⬆️ Maximizar", "Win + ⬆️", "apps", "#16A34A")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+DOWN", "⬇️ Restaurar/Min.", "Win + ⬇️", "apps", "#475569")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+Z", "⊞ Diseños Snap", "Win + Z", "apps", "#2563EB")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+LEFT", "🖥️ Monitor izq.", "Win + Shift + ⬅️", "computer", "#4F46E5")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+RIGHT", "🖥️ Monitor der.", "Win + Shift + ➡️", "computer", "#4F46E5")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+D", "➕ Nuevo escritorio", "Win + Ctrl + D", "apps", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+LEFT", "◀️ Escritorio ant.", "Win + Ctrl + ⬅️", "prev", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+RIGHT", "▶️ Escritorio sig.", "Win + Ctrl + ➡️", "next", "#7C3AED")),
    WindowsHotkeyEntry("Ventanas", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+F4", "❎ Cerrar escritorio", "Win + Ctrl + F4", "error", "#DC2626")),

    // Sistema y Herramientas Windows
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN", "⊞ Menú Inicio", "Win", "apps", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+S", "🔎 Buscar Windows", "Win + S", "apps", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+E", "📁 Explorador", "Win + E", "folder", "#D97706")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+I", "⚙️ Configuración", "Win + I", "apps", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+R", "▶️ Ejecutar (Run)", "Win + R", "terminal", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+X", "🛠️ Menú avanzado", "Win + X", "apps", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+L", "🔒 Bloquear PC", "Win + L", "lock", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+A", "⚡ Config. rápida", "Win + A", "apps", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+N", "🔔 Notificaciones", "Win + N", "apps", "#2563EB")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+W", "📰 Panel Widgets", "Win + W", "apps", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+C", "✨ Copilot / Chat", "Win + C", "star", "#7C3AED")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+K", "📡 Transmitir Cast", "Win + K", "tv", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+P", "📽️ Proyectar", "Win + P", "tv", "#0284C7")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+B", "🔽 Bandeja sistema", "Win + B", "apps", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+T", "📌 Barra tareas", "Win + T", "apps", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+PAUSE", "ℹ️ Info sistema", "Win + Pause", "computer", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+ESC", "📊 Admin. tareas", "Ctrl + Shift + Esc", "computer", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+PERIOD", "😀 Panel Emojis", "Win + .", "star", "#EA580C")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+H", "🎙️ Dictado voz", "Win + H", "mic", "#7C3AED")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+SPACE", "🌐 Idioma teclado", "Win + Espacio", "keyboard", "#475569")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+SHIFT+B", "🎮 Reiniciar GPU", "Win+Ctrl+Shift+B", "computer", "#DC2626")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+1", "1️⃣ App 1 barra", "Win + 1", "apps", "#34495E")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+2", "2️⃣ App 2 barra", "Win + 2", "apps", "#34495E")),
    WindowsHotkeyEntry("Sistema", ActionPreset("KEYBOARD_HOTKEY", "WIN+3", "3️⃣ App 3 barra", "Win + 3", "apps", "#34495E")),

    // Capturas, Grabación y Juegos
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+SHIFT+S", "✂️ Recorte pantalla", "Win + Shift + S", "computer", "#2563EB")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "PRINTSCREEN", "📸 Captura pantalla", "Impr Pant", "computer", "#0284C7")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+PRINTSCREEN", "🖼️ Guardar captura", "Win + Impr Pant", "computer", "#16A34A")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "ALT+PRINTSCREEN", "📷 Captura ventana", "Alt + Impr Pant", "computer", "#0284C7")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+G", "🎮 Xbox Game Bar", "Win + G", "apps", "#16A34A")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+ALT+R", "⏺️ Grabar pantalla", "Win + Alt + R", "record", "#DC2626")),
    WindowsHotkeyEntry("Capturas", ActionPreset("KEYBOARD_HOTKEY", "WIN+ALT+PRINTSCREEN", "🕹️ Captura juego", "Win+Alt+ImprPant", "computer", "#16A34A")),

    // Navegador y Pestañas
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+T", "➕ Nueva pestaña", "Ctrl + T", "apps", "#2563EB")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+W", "✖️ Cerrar pestaña", "Ctrl + W", "error", "#DC2626")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+T", "↩️ Reabrir pestaña", "Ctrl + Shift + T", "prev", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+TAB", "⏭️ Pestaña sig.", "Ctrl + Tab", "next", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+TAB", "⏮️ Pestaña ant.", "Ctrl + Shift + Tab", "prev", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+N", "🕵️ Incógnito", "Ctrl + Shift + N", "lock", "#334155")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+L", "🌐 Barra URL", "Ctrl + L", "apps", "#2563EB")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+R", "🔄 Recargar", "Ctrl + R", "apps", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+R", "⚡ Recarga forzada", "Ctrl + Shift + R", "apps", "#D97706")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "F5", "↻ Actualizar", "F5", "apps", "#0284C7")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "F11", "⛶ Pantalla compl.", "F11", "tv", "#4F46E5")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+D", "⭐ Favorito", "Ctrl + D", "star", "#D97706")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+J", "⬇️ Descargas", "Ctrl + J", "folder", "#16A34A")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+PLUS", "🔎 Acercar zoom", "Ctrl + +", "apps", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+MINUS", "🔍 Alejar zoom", "Ctrl + -", "apps", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "CTRL+0", "🎯 Zoom 100%", "Ctrl + 0", "apps", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "ALT+LEFT", "◀️ Página atrás", "Alt + ⬅️", "prev", "#475569")),
    WindowsHotkeyEntry("Navegador", ActionPreset("KEYBOARD_HOTKEY", "ALT+RIGHT", "▶️ Página adelante", "Alt + ➡️", "next", "#475569")),

    // Explorador de Archivos
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+N", "📁 Nueva carpeta", "Ctrl + Shift + N", "folder", "#D97706")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "ALT+UP", "⬆️ Subir carpeta", "Alt + ⬆️", "folder", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "ALT+ENTER", "ℹ️ Propiedades", "Alt + Enter", "apps", "#0284C7")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "CTRL+E", "🔍 Buscar carpeta", "Ctrl + E", "folder", "#2563EB")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "F4", "📍 Barra ruta", "F4", "folder", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "SHIFT+F10", "☰ Menú contextual", "Shift + F10", "apps", "#475569")),
    WindowsHotkeyEntry("Archivos", ActionPreset("KEYBOARD_HOTKEY", "F1", "❓ Ayuda Windows", "F1", "apps", "#475569")),

    // Accesibilidad y Comunicación
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+PLUS", "🔎 Lupa acercar", "Win + +", "apps", "#0284C7")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+MINUS", "🔍 Lupa alejar", "Win + -", "apps", "#0284C7")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+ESC", "✖️ Cerrar Lupa", "Win + Esc", "apps", "#475569")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+U", "♿ Accesibilidad", "Win + U", "apps", "#2563EB")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+ENTER", "🗣️ Narrador", "Win + Ctrl + Enter", "vol_up", "#7C3AED")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+O", "⌨️ Teclado pantalla", "Win + Ctrl + O", "keyboard", "#475569")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+L", "💬 Subtítulos vivo", "Win + Ctrl + L", "apps", "#0D9488")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "WIN+CTRL+C", "🎨 Filtros color", "Win + Ctrl + C", "apps", "#9333EA")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+M", "🎙️ Mute Discord", "Ctrl + Shift + M", "mic_off", "#5865F2")),
    WindowsHotkeyEntry("Accesibilidad", ActionPreset("KEYBOARD_HOTKEY", "CTRL+SHIFT+D", "🎧 Deafen Discord", "Ctrl + Shift + D", "mute", "#4752C4")),
)

private val categoryTabs = listOf(
    ActionCategoryTab("QUICK_DECK", "⚡ Quick Deck", "NAVIGATE", Color(0xFF38BDF8)),
    ActionCategoryTab("OBS_LIVE", "🎥 OBS / LIVE", "OBS_SCENE_SWITCH", Color(0xFFFE2C55)),
    ActionCategoryTab("AUDIO_PC", "🎵 Audio PC", "MEDIA_CONTROL", Color(0xFFCBA6F7)),
    ActionCategoryTab("SPOTIFY", "🟢 Spotify", "MEDIA_CONTROL", Color(0xFF1DB954)),
    ActionCategoryTab("VOICEMEETER", "🎛️ Voicemeeter", "VOICEMEETER", Color(0xFFFFB86C)),
    ActionCategoryTab("SOUNDBOARD", "🔊 Soundboard", "SOUNDBOARD", Color(0xFF9333EA)),
    ActionCategoryTab("OPEN_URL", "🌐 Abrir URL", "OPEN_URL", Color(0xFF2563EB)),
    ActionCategoryTab("LAUNCH_APP", "🚀 Abrir App", "LAUNCH_APP", Color(0xFF89B4FA)),
    ActionCategoryTab("WINDOWS", "🪟 Ventanas", "LAUNCH_APP", Color(0xFF38BDF8)),
    ActionCategoryTab("KEYBOARD_HOTKEY", "⌨️ Atajo Teclado", "KEYBOARD_HOTKEY", Color(0xFFF9E2AF)),
    ActionCategoryTab("NAVIGATE", "📄 Ir a Página", "NAVIGATE", Color(0xFF818CF8)),
    ActionCategoryTab("SYSTEM_COMMAND", "⚙️ Sistema PC", "SYSTEM_COMMAND", Color(0xFFF38BA8)),
)

private val appPanelPresets = listOf(
    ActionPreset("NAVIGATE", "PANEL:QUICK_DECK", "Quick Deck", "Abrir panel completo Quick Deck", "apps", "#2196F3"),
    ActionPreset("NAVIGATE", "PANEL:PC_MONITOR", "Monitor PC", "CPU, GPU, Temp, RAM y Red", "computer", "#10B981"),
    ActionPreset("NAVIGATE", "PANEL:OBS_STUDIO", "Panel OBS", "Abrir consola OBS Studio", "tv", "#4F46E5"),
    ActionPreset("NAVIGATE", "PANEL:TIKTOK_LIVE", "TikTok LIVE", "Abrir consola TikTok LIVE", "stream", "#FE2C55"),
)

private val presetsByCategory: Map<String, List<ActionPreset>> = mapOf(
    "QUICK_DECK" to listOf(
        ActionPreset("NAVIGATE", "PANEL:QUICK_DECK", "⚡ Quick Deck", "Abrir panel Quick Deck", "apps", "#2196F3"),
        ActionPreset("NAVIGATE", "PANEL:PC_MONITOR", "📊 Monitor PC", "Temp GPU, CPU, RAM y Red", "computer", "#10B981"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", "Spotify Play", "Play / Pausa Spotify", "play", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_MUTE", "Spotify Mute", "Silenciar solo Spotify", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute", "Mute Mic VM", "Voicemeeter Micrófono", "mic_off", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A1", "Salida A1", "Voicemeeter Altavoces A1", "vol_up", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B1", "Salida OBS B1", "Voicemeeter Bus B1", "stream", "#E67E22"),
        ActionPreset("LAUNCH_APP", "WIN_MINIMIZE", "Minimizar", "Oculta ventana activa", "computer", "#3498DB"),
        ActionPreset("LAUNCH_APP", "WIN_MAXIMIZE", "Maximizar", "Pantalla completa", "apps", "#2ECC71"),
        ActionPreset("SYSTEM_COMMAND", "SHOW_DESKTOP", "Escritorio", "Minimiza todo (Win+D)", "computer", "#3498DB"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_MUTE", "Silenciar PC", "Mutea todo Windows", "mute", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "LOCK_WORKSTATION", "Bloquear PC", "Pantalla de bloqueo", "lock", "#E74C3C"),
    ),
    "AUDIO_PC" to listOf(
        ActionPreset("MEDIA_CONTROL", "VOLUME_SLIDER_PC", "🎚️ Barra Vol. PC", "Deslizar arriba/abajo en perfil", "vol_up", "#7C3AED"),
        ActionPreset("MEDIA_CONTROL", "PLAY_PAUSE", "Play / Pausa", "Audio global PC", "play", "#9B59B6"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_MUTE", "Silenciar PC", "Mutea todo Windows", "mute", "#E74C3C"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_UP", "Subir Vol.", "Volumen maestro +", "vol_up", "#2ECC71"),
        ActionPreset("MEDIA_CONTROL", "VOLUME_DOWN", "Bajar Vol.", "Volumen maestro -", "vol_down", "#E67E22"),
        ActionPreset("MEDIA_CONTROL", "PREV_TRACK", "Anterior", "Canción previa", "prev", "#9B59B6"),
        ActionPreset("MEDIA_CONTROL", "NEXT_TRACK", "Siguiente", "Siguiente pista", "next", "#9B59B6"),
    ),
    "SPOTIFY" to listOf(
        ActionPreset("MEDIA_CONTROL", "VOLUME_SLIDER_SPOTIFY", "🎚️ Barra Spotify", "Deslizar arriba/abajo en perfil", "vol_up", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", "Spotify Play", "Solo Spotify 2do plano", "play", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_OPEN", "Abrir Spotify", "Mostrar ventana", "play", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_PREV", "Spotify Ant.", "Canción previa", "prev", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_NEXT", "Spotify Sig.", "Siguiente pista", "next", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_VOL_UP", "Spotify Vol+", "No sube juegos/PC", "vol_up", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_VOL_DOWN", "Spotify Vol-", "No baja juegos/PC", "vol_down", "#1DB954"),
        ActionPreset("MEDIA_CONTROL", "SPOTIFY_MUTE", "Spotify Mute", "Silencia solo Spotify", "mute", "#E74C3C"),
    ),
    "VOICEMEETER" to listOf(
        // Salidas Master (Outputs A1..B2)
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A1", "Salida Master A1", "Altavoces Realtek (ON/MUTE)", "vol_up", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A2", "Salida Master A2", "GPM27Q NVIDIA (ON/MUTE)", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_A3", "Salida Master A3", "Altavoces F998 (ON/MUTE)", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B1", "Salida Master B1", "Canal Virtual OBS/Stream", "stream", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_OUTPUT_B2", "Salida Master B2", "Canal Virtual AUX", "stream", "#E67E22"),

        // Entradas (Inputs) - Micrófono (Hardware 1)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute", "Activar/Mute Mic", "Micrófono Realtek", "mic_off", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A1", "Mic -> Salida A1", "Altavoces Realtek", "mic", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A2", "Mic -> Salida A2", "GPM27Q NVIDIA", "mic", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].A3", "Mic -> Salida A3", "Altavoces F998", "mic", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B1", "Mic -> Salida B1", "OBS Studio / Discord", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].B2", "Mic -> Salida B2", "Virtual AUX Out", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP0", "🎚️ Fader Micrófono", "Ganancia Mic en perfil", "vol_up", "#FFB86C"),

        // Entradas (Inputs) - PC / Juegos (Voicemeeter VAIO - Strip 3)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].Mute", "Activar/Mute VAIO", "Audio PC / Juegos", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A1", "VAIO -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A2", "VAIO -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].A3", "VAIO -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B1", "VAIO -> Salida B1", "Audio PC a OBS", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[3].B2", "VAIO -> Salida B2", "Audio PC a AUX B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP3", "🎚️ Fader VAIO PC", "Volumen Voicemeeter Input", "vol_up", "#FFB86C"),

        // Entradas (Inputs) - Música / Chat (Voicemeeter AUX - Strip 4)
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].Mute", "Activar/Mute AUX", "Discord / Spotify", "mute", "#E74C3C"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A1", "AUX -> Salida A1", "Altavoces Realtek", "vol_up", "#9B59B6"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A2", "AUX -> Salida A2", "Auriculares NVIDIA", "vol_up", "#3498DB"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].A3", "AUX -> Salida A3", "Altavoces F998", "vol_up", "#CBA6F7"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B1", "AUX -> Salida B1", "AUX a OBS Studio", "stream", "#2ECC71"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[4].B2", "AUX -> Salida B2", "AUX a B2", "stream", "#A6E3A1"),
        ActionPreset("VOICEMEETER", "VOLUME_SLIDER_VM_STRIP4", "🎚️ Fader AUX", "Volumen Voicemeeter AUX", "vol_up", "#FFB86C"),

        // Utilidades
        ActionPreset("VOICEMEETER", "VOICEMEETER_RESTART", "Reiniciar Audio", "Reiniciar motor Voicemeeter", "power", "#E67E22"),
        ActionPreset("VOICEMEETER", "VOICEMEETER_SHOW", "Abrir Interfaz", "Mostrar ventana Banana", "apps", "#3498DB"),
    ),
    "WINDOWS" to listOf(
        ActionPreset("LAUNCH_APP", "WIN_MINIMIZE", "Minimizar", "Oculta ventana activa", "computer", "#3498DB"),
        ActionPreset("LAUNCH_APP", "WIN_MAXIMIZE", "Maximizar", "Pantalla completa", "apps", "#2ECC71"),
        ActionPreset("LAUNCH_APP", "WIN_CLOSE", "Cerrar Ventana", "Cierra ventana activa", "error", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "SHOW_DESKTOP", "Escritorio", "Minimiza todo (Win+D)", "computer", "#3498DB"),
    ),
    "SOUNDBOARD" to listOf(
        ActionPreset("SOUNDBOARD", "STOP_ALL", "🔇 Stop SFX", "Detener todos los efectos", "mute", "#DC2626"),
        ActionPreset("SOUNDBOARD", "C:\\Sonidos\\aplausos.mp3|vol=85|mode=overlap", "👏 Aplausos", "Configura ruta .mp3/.wav", "vol_up", "#7C3AED"),
        ActionPreset("SOUNDBOARD", "RANDOM:C:\\Sonidos|vol=85|mode=overlap", "🎲 Aleatorio", "Clip random de carpeta", "apps", "#9333EA"),
    ),
    "OPEN_URL" to listOf(
        ActionPreset("OPEN_URL", "https://www.youtube.com", "▶️ YouTube", "Abrir YouTube en navegador", "play", "#DC2626"),
        ActionPreset("OPEN_URL", "https://www.twitch.tv", "🟣 Twitch", "Abrir Twitch en navegador", "stream", "#9146FF"),
        ActionPreset("OPEN_URL", "https://www.tiktok.com", "🎵 TikTok", "Abrir TikTok en navegador", "stream", "#FE2C55"),
        ActionPreset("OPEN_URL", "https://www.google.com", "🔍 Google", "Abrir Google en navegador", "apps", "#2563EB"),
        ActionPreset("OPEN_URL", "https://chatgpt.com", "💬 ChatGPT", "Abrir ChatGPT en navegador", "star", "#10A37F"),
        ActionPreset("OPEN_URL", "https://web.whatsapp.com", "📱 WhatsApp", "Abrir WhatsApp Web", "apps", "#16A34A"),
    ),
    "OBS_SCENE_SWITCH" to listOf(
        ActionPreset("OBS_SCENE_SWITCH", "START_STREAM", "Stream OBS", "Iniciar / Detener directo", "stream", "#2ECC71"),
        ActionPreset("OBS_SCENE_SWITCH", "START_RECORD", "Grabar OBS", "Iniciar / Detener grabación", "record", "#E74C3C"),
        ActionPreset("OBS_SCENE_SWITCH", "TOGGLE_MUTE", "Mute Mic OBS", "Silenciar micro en OBS", "mic_off", "#E67E22"),
        ActionPreset("OBS_SCENE_SWITCH", "Escena Principal", "Escena OBS", "Cambiar a escena", "tv", "#3498DB"),
    ),
    "TIKTOK_LIVE_STUDIO" to listOf(
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_START_END", "Iniciar / Fin LIVE", "Transmisión TikTok LIVE", "stream", "#FE2C55"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_PAUSE_RESUME", "Pausar LIVE", "Pausar / Reanudar directo", "play", "#F59E0B"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_RECORD", "Grabar TikTok", "Grabación local en PC", "record", "#E11D48"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", "Mute Mic LIVE", "Silenciar micrófono", "mic_off", "#EF4444"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TOGGLE_AUDIO", "Mute Audio LIVE", "Silenciar audio escritorio", "mute", "#F97316"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "HIGHLIGHT", "Destacado", "Guardar clip destacado", "tv", "#EAB308"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "CO_HOST", "Co-Host", "Abrir panel Co-Host", "stream", "#06B6D4"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "MULTI_GUEST", "Multi-Guest", "Invitados en directo", "apps", "#3B82F6"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "TREASURE_BOX", "Cofre", "Abrir Treasure Box", "apps", "#8B5CF6"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "VOTE", "Encuesta", "Lanzar votación LIVE", "apps", "#10B981"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "LIVE_GOAL", "Meta LIVE", "Objetivo de regalos", "stream", "#6366F1"),
        ActionPreset("TIKTOK_LIVE_STUDIO", "SOUND_EFFECT", "Efecto Sonido", "Efectos de sonido LIVE", "vol_up", "#EC4899"),
    ),
    "SYSTEM_COMMAND" to listOf(
        ActionPreset("SYSTEM_COMMAND", "LOCK_WORKSTATION", "Bloquear PC", "Pantalla de bloqueo", "lock", "#E74C3C"),
        ActionPreset("SYSTEM_COMMAND", "SLEEP", "Suspender PC", "Modo reposo", "power", "#9B59B6"),
        ActionPreset("SYSTEM_COMMAND", "REBOOT", "Reiniciar PC", "Reinicio del sistema", "power", "#E67E22"),
        ActionPreset("SYSTEM_COMMAND", "SHUTDOWN", "Apagar PC", "Apagado seguro", "power", "#E74C3C"),
    ),
    "LAUNCH_APP" to listOf(
        ActionPreset("LAUNCH_APP", "notepad.exe", "Bloc de Notas", "Abrir Notepad", "launch", "#2A2A3C"),
        ActionPreset("LAUNCH_APP", "calc.exe", "Calculadora", "Abrir Calculadora", "launch", "#2A2A3C"),
        ActionPreset("LAUNCH_APP", "explorer.exe", "Explorador", "Abrir Archivos", "folder", "#2A2A3C"),
        ActionPreset("LAUNCH_APP", "cmd.exe", "Terminal", "Símbolo del sistema", "terminal", "#2A2A3C"),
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
    var macroSteps by remember(button) { mutableStateOf(button.macroSteps) }
    var newStepType by remember { mutableStateOf("MEDIA_CONTROL") }
    var newStepValue by remember { mutableStateOf("") }
    var newStepDelayText by remember { mutableStateOf("200") }
    var selectedCategory by remember(button) {
        mutableStateOf(inferInitialCategory(button.actionType, button.actionValue))
    }
    var hotkeySearchQuery by remember { mutableStateOf("") }
    var selectedHotkeyGroup by remember { mutableStateOf("Todos") }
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
                                            Text(
                                                text = localizedCategoryTitle(cat.id, s),
                                                color = if (isSelected) Color.White else Color(0xFFCDD6F4),
                                                fontSize = 11.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                            )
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
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                    Text(
                                                        text = preset.title,
                                                        color = if (isActionSelected) Color(0xFF00E676) else Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = preset.subtitle,
                                                        color = Color(0xFF9499B0),
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        repeat(presetCols - rowPresets.size) {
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
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                    Text(
                                                        text = preset.title,
                                                        color = if (isActionSelected) Color(0xFF00E676) else Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = preset.subtitle,
                                                        color = Color(0xFF9499B0),
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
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
                                    Triple("OBS", "🎥 OBS Studio", Color(0xFF38BDF8)),
                                    Triple("TIKTOK", "📱 TikTok LIVE", Color(0xFFFE2C55)),
                                ).forEach { (tabId, tabTitle, tabAccent) ->
                                    val active = obsLiveSubTab == tabId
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
                                        Text(
                                            text = tabTitle,
                                            color = if (active) Color.White else Color(0xFF9499B0),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        )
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
                                    "tv",
                                    "#4F46E5",
                                )
                            } else {
                                ActionPreset(
                                    "NAVIGATE",
                                    "PANEL:TIKTOK_LIVE",
                                    s.dlgOpenPanelTikTok,
                                    s.dlgOpenPanelTikTokSub,
                                    "stream",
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
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = featuredPanel.title,
                                        color = if (isFeaturedSelected) Color(0xFF00E676) else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                    Text(
                                        text = featuredPanel.subtitle,
                                        color = Color(0xFF9499B0),
                                        fontSize = 10.sp,
                                    )
                                }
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
                                                rowScenes.forEach { sceneName ->
                                                    val isSceneSelected = selectedType == "OBS_SCENE_SWITCH" &&
                                                        actionValue.equals(sceneName, ignoreCase = true)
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
                                                                actionValue = sceneName
                                                                label = sceneName
                                                                selectedIcon = "tv"
                                                                selectedColor = "#2196F3"
                                                                requireConfirmation = false
                                                            },
                                                    ) {
                                                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                            Text(
                                                                text = "🎬 $sceneName",
                                                                color = if (isSceneSelected) Color(0xFF00E676) else Color.White,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                text = "Cambiar escena OBS",
                                                                color = Color(0xFF9499B0),
                                                                fontSize = 9.5.sp,
                                                            )
                                                        }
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
                                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                        Text(
                                                            text = preset.title,
                                                            color = if (isActionSelected) Color(0xFF00E676) else Color.White,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = preset.subtitle,
                                                            color = Color(0xFF9499B0),
                                                            fontSize = 10.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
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
                                                                selectedIcon = "tv"
                                                                selectedColor = "#FE2C55"
                                                                requireConfirmation = false
                                                            },
                                                    ) {
                                                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                            Text(
                                                                text = "🎬 ${scene.name}",
                                                                color = if (isSel) Color(0xFF00E676) else Color.White,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                text = "Escena TikTok LIVE",
                                                                color = Color(0xFF9499B0),
                                                                fontSize = 9.5.sp,
                                                            )
                                                        }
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
                                                                    selectedIcon = "apps"
                                                                    selectedColor = "#E74C3C"
                                                                    requireConfirmation = false
                                                                },
                                                        ) {
                                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                                Text(
                                                                    text = "👁️ ${src.label.ifBlank { src.value }}",
                                                                    color = if (isSel) Color(0xFF00E676) else Color.White,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                                Text(
                                                                    text = "Mostrar / ocultar fuente",
                                                                    color = Color(0xFF9499B0),
                                                                    fontSize = 9.5.sp,
                                                                )
                                                            }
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
                                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                        Text(
                                                            text = preset.title,
                                                            color = if (isActionSelected) Color(0xFF00E676) else Color.White,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = preset.subtitle,
                                                            color = Color(0xFF9499B0),
                                                            fontSize = 10.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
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
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                    Text(
                                                        text = preset.title,
                                                        color = if (isSelected) Color(0xFF00E676) else Color.White,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = preset.subtitle,
                                                        color = Color(0xFF9499B0),
                                                        fontSize = 9.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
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
                                                            selectedIcon = "folder"
                                                            selectedColor = "#4F46E5"
                                                        },
                                                ) {
                                                    Column(modifier = Modifier.padding(10.dp)) {
                                                        Text(
                                                            text = "📄 ${profile.name}",
                                                            color = Color.White,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = s.dlgGoToPage,
                                                            color = Color(0xFF9499B0),
                                                            fontSize = 10.sp,
                                                        )
                                                    }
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
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}
