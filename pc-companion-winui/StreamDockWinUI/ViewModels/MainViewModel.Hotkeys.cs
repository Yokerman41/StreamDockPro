using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;

namespace StreamDockWinUI.ViewModels
{
    public sealed class WindowsHotkeyPresetItem
    {
        public string Hotkey { get; init; } = string.Empty;
        public string DisplayKeys { get; init; } = string.Empty;
        public string Title { get; init; } = string.Empty;
        public string Group { get; init; } = string.Empty;
        public string Icon { get; init; } = "⌨️";
        public string Color { get; init; } = "#34495E";
    }

    public partial class MainViewModel
    {
        private static readonly List<WindowsHotkeyPresetItem> AllWindowsHotkeys = new()
        {
            // ===== EDICIÓN Y PORTAPAPELES =====
            new() { Group = "Edición", Hotkey = "CTRL+C", DisplayKeys = "Ctrl + C", Title = "Copiar", Icon = "📋", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "CTRL+X", DisplayKeys = "Ctrl + X", Title = "Cortar", Icon = "✂️", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "CTRL+V", DisplayKeys = "Ctrl + V", Title = "Pegar", Icon = "📥", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "CTRL+SHIFT+V", DisplayKeys = "Ctrl + Shift + V", Title = "Pegar sin formato", Icon = "📝", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "WIN+V", DisplayKeys = "Win + V", Title = "Historial portapapeles", Icon = "📑", Color = "#2563EB" },
            new() { Group = "Edición", Hotkey = "CTRL+Z", DisplayKeys = "Ctrl + Z", Title = "Deshacer", Icon = "↩️", Color = "#475569" },
            new() { Group = "Edición", Hotkey = "CTRL+Y", DisplayKeys = "Ctrl + Y", Title = "Rehacer", Icon = "↪️", Color = "#475569" },
            new() { Group = "Edición", Hotkey = "CTRL+A", DisplayKeys = "Ctrl + A", Title = "Seleccionar todo", Icon = "☑️", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "CTRL+S", DisplayKeys = "Ctrl + S", Title = "Guardar", Icon = "💾", Color = "#0D9488" },
            new() { Group = "Edición", Hotkey = "CTRL+SHIFT+S", DisplayKeys = "Ctrl + Shift + S", Title = "Guardar como", Icon = "💾", Color = "#0F766E" },
            new() { Group = "Edición", Hotkey = "CTRL+P", DisplayKeys = "Ctrl + P", Title = "Imprimir", Icon = "🖨️", Color = "#475569" },
            new() { Group = "Edición", Hotkey = "CTRL+F", DisplayKeys = "Ctrl + F", Title = "Buscar", Icon = "🔍", Color = "#2563EB" },
            new() { Group = "Edición", Hotkey = "CTRL+H", DisplayKeys = "Ctrl + H", Title = "Buscar y reemplazar", Icon = "🔁", Color = "#2563EB" },
            new() { Group = "Edición", Hotkey = "CTRL+N", DisplayKeys = "Ctrl + N", Title = "Nuevo archivo/ventana", Icon = "📄", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "CTRL+O", DisplayKeys = "Ctrl + O", Title = "Abrir archivo", Icon = "📂", Color = "#34495E" },
            new() { Group = "Edición", Hotkey = "DELETE", DisplayKeys = "Supr (Del)", Title = "Eliminar", Icon = "🗑️", Color = "#DC2626" },
            new() { Group = "Edición", Hotkey = "SHIFT+DELETE", DisplayKeys = "Shift + Supr", Title = "Eliminar permanente", Icon = "⚠️", Color = "#B91C1C" },
            new() { Group = "Edición", Hotkey = "F2", DisplayKeys = "F2", Title = "Renombrar elemento", Icon = "✏️", Color = "#475569" },

            // ===== VENTANAS Y ESCRITORIOS VIRTUALES =====
            new() { Group = "Ventanas", Hotkey = "ALT+TAB", DisplayKeys = "Alt + Tab", Title = "Cambiar ventana", Icon = "🔄", Color = "#2563EB" },
            new() { Group = "Ventanas", Hotkey = "WIN+TAB", DisplayKeys = "Win + Tab", Title = "Vista de tareas", Icon = "🪟", Color = "#2563EB" },
            new() { Group = "Ventanas", Hotkey = "ALT+F4", DisplayKeys = "Alt + F4", Title = "Cerrar aplicación", Icon = "❌", Color = "#DC2626" },
            new() { Group = "Ventanas", Hotkey = "ALT+ESC", DisplayKeys = "Alt + Esc", Title = "Alternar ventanas", Icon = "🔀", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "ALT+SPACE", DisplayKeys = "Alt + Espacio", Title = "Menú de ventana", Icon = "☰", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+D", DisplayKeys = "Win + D", Title = "Mostrar escritorio", Icon = "🖥️", Color = "#0284C7" },
            new() { Group = "Ventanas", Hotkey = "WIN+M", DisplayKeys = "Win + M", Title = "Minimizar todas", Icon = "➖", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+SHIFT+M", DisplayKeys = "Win + Shift + M", Title = "Restaurar minimizadas", Icon = "🔼", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+HOME", DisplayKeys = "Win + Inicio", Title = "Minimizar otras", Icon = "🏠", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+COMMA", DisplayKeys = "Win + ,", Title = "Vistazo al escritorio", Icon = "👁️", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+LEFT", DisplayKeys = "Win + ⬅️", Title = "Acoplar izquierda", Icon = "⬅️", Color = "#0284C7" },
            new() { Group = "Ventanas", Hotkey = "WIN+RIGHT", DisplayKeys = "Win + ➡️", Title = "Acoplar derecha", Icon = "➡️", Color = "#0284C7" },
            new() { Group = "Ventanas", Hotkey = "WIN+UP", DisplayKeys = "Win + ⬆️", Title = "Maximizar ventana", Icon = "⬆️", Color = "#16A34A" },
            new() { Group = "Ventanas", Hotkey = "WIN+DOWN", DisplayKeys = "Win + ⬇️", Title = "Restaurar / Minimizar", Icon = "⬇️", Color = "#475569" },
            new() { Group = "Ventanas", Hotkey = "WIN+Z", DisplayKeys = "Win + Z", Title = "Diseños Snap", Icon = "⊞", Color = "#2563EB" },
            new() { Group = "Ventanas", Hotkey = "WIN+SHIFT+LEFT", DisplayKeys = "Win + Shift + ⬅️", Title = "Mover monitor izq.", Icon = "🖥️", Color = "#4F46E5" },
            new() { Group = "Ventanas", Hotkey = "WIN+SHIFT+RIGHT", DisplayKeys = "Win + Shift + ➡️", Title = "Mover monitor der.", Icon = "🖥️", Color = "#4F46E5" },
            new() { Group = "Ventanas", Hotkey = "WIN+CTRL+D", DisplayKeys = "Win + Ctrl + D", Title = "Nuevo escritorio", Icon = "➕", Color = "#7C3AED" },
            new() { Group = "Ventanas", Hotkey = "WIN+CTRL+LEFT", DisplayKeys = "Win + Ctrl + ⬅️", Title = "Escritorio anterior", Icon = "◀️", Color = "#7C3AED" },
            new() { Group = "Ventanas", Hotkey = "WIN+CTRL+RIGHT", DisplayKeys = "Win + Ctrl + ➡️", Title = "Escritorio siguiente", Icon = "▶️", Color = "#7C3AED" },
            new() { Group = "Ventanas", Hotkey = "WIN+CTRL+F4", DisplayKeys = "Win + Ctrl + F4", Title = "Cerrar escritorio", Icon = "❎", Color = "#DC2626" },

            // ===== SISTEMA Y HERRAMIENTAS WINDOWS =====
            new() { Group = "Sistema", Hotkey = "WIN", DisplayKeys = "Win", Title = "Menú Inicio", Icon = "⊞", Color = "#2563EB" },
            new() { Group = "Sistema", Hotkey = "WIN+S", DisplayKeys = "Win + S", Title = "Buscar en Windows", Icon = "🔎", Color = "#2563EB" },
            new() { Group = "Sistema", Hotkey = "WIN+E", DisplayKeys = "Win + E", Title = "Explorador archivos", Icon = "📁", Color = "#D97706" },
            new() { Group = "Sistema", Hotkey = "WIN+I", DisplayKeys = "Win + I", Title = "Configuración", Icon = "⚙️", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "WIN+R", DisplayKeys = "Win + R", Title = "Ejecutar (Run)", Icon = "▶️", Color = "#0284C7" },
            new() { Group = "Sistema", Hotkey = "WIN+X", DisplayKeys = "Win + X", Title = "Menú avanzado", Icon = "🛠️", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "WIN+L", DisplayKeys = "Win + L", Title = "Bloquear PC", Icon = "🔒", Color = "#DC2626" },
            new() { Group = "Sistema", Hotkey = "WIN+A", DisplayKeys = "Win + A", Title = "Configuración rápida", Icon = "⚡", Color = "#2563EB" },
            new() { Group = "Sistema", Hotkey = "WIN+N", DisplayKeys = "Win + N", Title = "Notificaciones", Icon = "🔔", Color = "#2563EB" },
            new() { Group = "Sistema", Hotkey = "WIN+W", DisplayKeys = "Win + W", Title = "Panel Widgets", Icon = "📰", Color = "#0284C7" },
            new() { Group = "Sistema", Hotkey = "WIN+C", DisplayKeys = "Win + C", Title = "Copilot / Chat", Icon = "✨", Color = "#7C3AED" },
            new() { Group = "Sistema", Hotkey = "WIN+K", DisplayKeys = "Win + K", Title = "Transmitir (Cast)", Icon = "📡", Color = "#0284C7" },
            new() { Group = "Sistema", Hotkey = "WIN+P", DisplayKeys = "Win + P", Title = "Proyectar pantalla", Icon = "📽️", Color = "#0284C7" },
            new() { Group = "Sistema", Hotkey = "WIN+B", DisplayKeys = "Win + B", Title = "Bandeja del sistema", Icon = "🔽", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "WIN+T", DisplayKeys = "Win + T", Title = "Barra de tareas", Icon = "📌", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "WIN+PAUSE", DisplayKeys = "Win + Pause", Title = "Info del sistema", Icon = "ℹ️", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "CTRL+SHIFT+ESC", DisplayKeys = "Ctrl + Shift + Esc", Title = "Admin. de tareas", Icon = "📊", Color = "#DC2626" },
            new() { Group = "Sistema", Hotkey = "WIN+PERIOD", DisplayKeys = "Win + .", Title = "Panel de Emojis", Icon = "😀", Color = "#EA580C" },
            new() { Group = "Sistema", Hotkey = "WIN+H", DisplayKeys = "Win + H", Title = "Dictado por voz", Icon = "🎙️", Color = "#7C3AED" },
            new() { Group = "Sistema", Hotkey = "WIN+SPACE", DisplayKeys = "Win + Espacio", Title = "Cambiar idioma teclado", Icon = "🌐", Color = "#475569" },
            new() { Group = "Sistema", Hotkey = "WIN+CTRL+SHIFT+B", DisplayKeys = "Win+Ctrl+Shift+B", Title = "Reiniciar driver GPU", Icon = "🎮", Color = "#DC2626" },
            new() { Group = "Sistema", Hotkey = "WIN+1", DisplayKeys = "Win + 1", Title = "App 1 barra tareas", Icon = "1️⃣", Color = "#34495E" },
            new() { Group = "Sistema", Hotkey = "WIN+2", DisplayKeys = "Win + 2", Title = "App 2 barra tareas", Icon = "2️⃣", Color = "#34495E" },
            new() { Group = "Sistema", Hotkey = "WIN+3", DisplayKeys = "Win + 3", Title = "App 3 barra tareas", Icon = "3️⃣", Color = "#34495E" },

            // ===== CAPTURAS, GRABACIÓN Y JUEGOS =====
            new() { Group = "Capturas", Hotkey = "WIN+SHIFT+S", DisplayKeys = "Win + Shift + S", Title = "Recorte de pantalla", Icon = "✂️", Color = "#2563EB" },
            new() { Group = "Capturas", Hotkey = "PRINTSCREEN", DisplayKeys = "Impr Pant", Title = "Capturar pantalla", Icon = "📸", Color = "#0284C7" },
            new() { Group = "Capturas", Hotkey = "WIN+PRINTSCREEN", DisplayKeys = "Win + Impr Pant", Title = "Guardar captura PNG", Icon = "🖼️", Color = "#16A34A" },
            new() { Group = "Capturas", Hotkey = "ALT+PRINTSCREEN", DisplayKeys = "Alt + Impr Pant", Title = "Capturar ventana", Icon = "📷", Color = "#0284C7" },
            new() { Group = "Capturas", Hotkey = "WIN+G", DisplayKeys = "Win + G", Title = "Xbox Game Bar", Icon = "🎮", Color = "#16A34A" },
            new() { Group = "Capturas", Hotkey = "WIN+ALT+R", DisplayKeys = "Win + Alt + R", Title = "Grabar pantalla", Icon = "⏺️", Color = "#DC2626" },
            new() { Group = "Capturas", Hotkey = "WIN+ALT+PRINTSCREEN", DisplayKeys = "Win+Alt+ImprPant", Title = "Captura de juego", Icon = "🕹️", Color = "#16A34A" },

            // ===== NAVEGADOR Y PESTAÑAS =====
            new() { Group = "Navegador", Hotkey = "CTRL+T", DisplayKeys = "Ctrl + T", Title = "Nueva pestaña", Icon = "➕", Color = "#2563EB" },
            new() { Group = "Navegador", Hotkey = "CTRL+W", DisplayKeys = "Ctrl + W", Title = "Cerrar pestaña", Icon = "✖️", Color = "#DC2626" },
            new() { Group = "Navegador", Hotkey = "CTRL+SHIFT+T", DisplayKeys = "Ctrl + Shift + T", Title = "Reabrir pestaña", Icon = "↩️", Color = "#0284C7" },
            new() { Group = "Navegador", Hotkey = "CTRL+TAB", DisplayKeys = "Ctrl + Tab", Title = "Pestaña siguiente", Icon = "⏭️", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "CTRL+SHIFT+TAB", DisplayKeys = "Ctrl + Shift + Tab", Title = "Pestaña anterior", Icon = "⏮️", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "CTRL+SHIFT+N", DisplayKeys = "Ctrl + Shift + N", Title = "Ventana incógnito", Icon = "🕵️", Color = "#334155" },
            new() { Group = "Navegador", Hotkey = "CTRL+L", DisplayKeys = "Ctrl + L", Title = "Barra direcciones", Icon = "🌐", Color = "#2563EB" },
            new() { Group = "Navegador", Hotkey = "CTRL+R", DisplayKeys = "Ctrl + R", Title = "Recargar página", Icon = "🔄", Color = "#0284C7" },
            new() { Group = "Navegador", Hotkey = "CTRL+SHIFT+R", DisplayKeys = "Ctrl + Shift + R", Title = "Recarga forzada", Icon = "⚡", Color = "#D97706" },
            new() { Group = "Navegador", Hotkey = "F5", DisplayKeys = "F5", Title = "Actualizar", Icon = "↻", Color = "#0284C7" },
            new() { Group = "Navegador", Hotkey = "F11", DisplayKeys = "F11", Title = "Pantalla completa", Icon = "⛶", Color = "#4F46E5" },
            new() { Group = "Navegador", Hotkey = "CTRL+D", DisplayKeys = "Ctrl + D", Title = "Añadir favorito", Icon = "⭐", Color = "#D97706" },
            new() { Group = "Navegador", Hotkey = "CTRL+J", DisplayKeys = "Ctrl + J", Title = "Descargas", Icon = "⬇️", Color = "#16A34A" },
            new() { Group = "Navegador", Hotkey = "CTRL+PLUS", DisplayKeys = "Ctrl + +", Title = "Acercar zoom", Icon = "🔎", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "CTRL+MINUS", DisplayKeys = "Ctrl + -", Title = "Alejar zoom", Icon = "🔍", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "CTRL+0", DisplayKeys = "Ctrl + 0", Title = "Zoom 100%", Icon = "🎯", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "ALT+LEFT", DisplayKeys = "Alt + ⬅️", Title = "Página atrás", Icon = "◀️", Color = "#475569" },
            new() { Group = "Navegador", Hotkey = "ALT+RIGHT", DisplayKeys = "Alt + ➡️", Title = "Página adelante", Icon = "▶️", Color = "#475569" },

            // ===== EXPLORADOR DE ARCHIVOS =====
            new() { Group = "Archivos", Hotkey = "CTRL+SHIFT+N", DisplayKeys = "Ctrl + Shift + N", Title = "Nueva carpeta", Icon = "📁", Color = "#D97706" },
            new() { Group = "Archivos", Hotkey = "ALT+UP", DisplayKeys = "Alt + ⬆️", Title = "Subir carpeta", Icon = "⬆️", Color = "#475569" },
            new() { Group = "Archivos", Hotkey = "ALT+ENTER", DisplayKeys = "Alt + Enter", Title = "Propiedades", Icon = "ℹ️", Color = "#0284C7" },
            new() { Group = "Archivos", Hotkey = "CTRL+E", DisplayKeys = "Ctrl + E", Title = "Buscar en carpeta", Icon = "🔍", Color = "#2563EB" },
            new() { Group = "Archivos", Hotkey = "F4", DisplayKeys = "F4", Title = "Barra de ruta", Icon = "📍", Color = "#475569" },
            new() { Group = "Archivos", Hotkey = "SHIFT+F10", DisplayKeys = "Shift + F10", Title = "Menú contextual", Icon = "☰", Color = "#475569" },
            new() { Group = "Archivos", Hotkey = "F1", DisplayKeys = "F1", Title = "Ayuda Windows", Icon = "❓", Color = "#475569" },

            // ===== ACCESIBILIDAD Y COMUNICACIÓN =====
            new() { Group = "Accesibilidad", Hotkey = "WIN+PLUS", DisplayKeys = "Win + +", Title = "Lupa acercar", Icon = "🔎", Color = "#0284C7" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+MINUS", DisplayKeys = "Win + -", Title = "Lupa alejar", Icon = "🔍", Color = "#0284C7" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+ESC", DisplayKeys = "Win + Esc", Title = "Cerrar Lupa", Icon = "✖️", Color = "#475569" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+U", DisplayKeys = "Win + U", Title = "Accesibilidad", Icon = "♿", Color = "#2563EB" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+CTRL+ENTER", DisplayKeys = "Win + Ctrl + Enter", Title = "Narrador", Icon = "🗣️", Color = "#7C3AED" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+CTRL+O", DisplayKeys = "Win + Ctrl + O", Title = "Teclado pantalla", Icon = "⌨️", Color = "#475569" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+CTRL+L", DisplayKeys = "Win + Ctrl + L", Title = "Subtítulos en vivo", Icon = "💬", Color = "#0D9488" },
            new() { Group = "Accesibilidad", Hotkey = "WIN+CTRL+C", DisplayKeys = "Win + Ctrl + C", Title = "Filtros de color", Icon = "🎨", Color = "#9333EA" },
            new() { Group = "Accesibilidad", Hotkey = "CTRL+SHIFT+M", DisplayKeys = "Ctrl + Shift + M", Title = "Silenciar Discord/Teams", Icon = "🎙️", Color = "#5865F2" },
            new() { Group = "Accesibilidad", Hotkey = "CTRL+SHIFT+D", DisplayKeys = "Ctrl + Shift + D", Title = "Ensordecer Discord", Icon = "🎧", Color = "#4752C4" }
        };

        public ObservableCollection<WindowsHotkeyPresetItem> FilteredWindowsHotkeys { get; } = new();

        [ObservableProperty]
        private string _selectedHotkeyGroup = "Todos";

        [ObservableProperty]
        private string _hotkeySearchText = string.Empty;

        partial void OnSelectedHotkeyGroupChanged(string value) => RefreshFilteredWindowsHotkeys();
        partial void OnHotkeySearchTextChanged(string value) => RefreshFilteredWindowsHotkeys();

        private void InitializeWindowsHotkeysCatalog()
        {
            RefreshFilteredWindowsHotkeys();
        }

        private void RefreshFilteredWindowsHotkeys()
        {
            var group = SelectedHotkeyGroup ?? "Todos";
            var query = (HotkeySearchText ?? string.Empty).Trim();

            var matches = AllWindowsHotkeys.Where(item =>
            {
                if (!string.Equals(group, "Todos", StringComparison.OrdinalIgnoreCase) &&
                    !string.Equals(item.Group, group, StringComparison.OrdinalIgnoreCase))
                {
                    return false;
                }
                if (string.IsNullOrEmpty(query)) return true;
                return item.Title.Contains(query, StringComparison.OrdinalIgnoreCase)
                    || item.DisplayKeys.Contains(query, StringComparison.OrdinalIgnoreCase)
                    || item.Hotkey.Contains(query, StringComparison.OrdinalIgnoreCase)
                    || item.Group.Contains(query, StringComparison.OrdinalIgnoreCase);
            });

            FilteredWindowsHotkeys.Clear();
            foreach (var m in matches)
            {
                FilteredWindowsHotkeys.Add(m);
            }
        }

        [RelayCommand]
        public void SelectHotkeyGroup(string? group)
        {
            if (string.IsNullOrWhiteSpace(group)) return;
            SelectedHotkeyGroup = group;
        }

        [RelayCommand]
        public void ApplyWindowsHotkey(WindowsHotkeyPresetItem? item)
        {
            if (SelectedButton == null || item == null) return;
            SelectedButton.ActionType = "KEYBOARD_HOTKEY";
            SelectedButton.ActionValue = item.Hotkey;
            SelectedButton.Label = item.Title;
            SelectedButton.IconName = item.Icon;
            SelectedButton.BackgroundColor = item.Color;
            SelectedButton.LiveWidget = null;
            HasUnsavedChanges = true;
            StatusMessage = $"⌨️ Atajo asignado: {item.Title} ({item.DisplayKeys})";
        }
    }
}
