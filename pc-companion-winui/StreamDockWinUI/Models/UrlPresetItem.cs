using System;
using System.Collections.Generic;
using System.Windows.Media;
using StreamDockWinUI.Services;
using Brush = System.Windows.Media.Brush;
using Color = System.Windows.Media.Color;
using ColorConverter = System.Windows.Media.ColorConverter;
using SolidColorBrush = System.Windows.Media.SolidColorBrush;

using CommunityToolkit.Mvvm.ComponentModel;

namespace StreamDockWinUI.Models
{
    public sealed partial class UrlCategoryOption : ObservableObject
    {
        public string Name { get; }
        public int Count { get; }

        public string LocalizedName => Name switch
        {
            "Todos" => LocalizationService.Get("Str_UrlCatAll", "All"),
            "Streaming" => LocalizationService.Get("Str_UrlCatStreaming", "Streaming"),
            "Redes" => LocalizationService.Get("Str_UrlCatSocial", "Social"),
            "IA" => LocalizationService.Get("Str_UrlCatAi", "AI"),
            "Productividad" => LocalizationService.Get("Str_UrlCatProductivity", "Productivity"),
            "Buscadores" => LocalizationService.Get("Str_UrlCatSearch", "Search"),
            "Gaming" => LocalizationService.Get("Str_UrlCatGaming", "Gaming"),
            "Compras" => LocalizationService.Get("Str_UrlCatShopping", "Shopping"),
            _ => Name
        };

        public string DisplayLabel => $"{LocalizedName} ({Count})";

        [ObservableProperty]
        private bool _isSelected;

        public UrlCategoryOption(string name, int count, bool isSelected = false)
        {
            Name = name;
            Count = count;
            _isSelected = isSelected;
        }

        public void RefreshLocalizedLabel()
        {
            OnPropertyChanged(nameof(LocalizedName));
            OnPropertyChanged(nameof(DisplayLabel));
        }
    }

    public sealed class UrlPresetItem
    {
        public string Key { get; }
        public string Title { get; }
        public string Category { get; }
        public string Url { get; }
        public string IconKey { get; }
        public string BrandColor { get; }
        public string BadgeColor { get; }
        public string Keywords { get; }
        public string ShortHost { get; }
        public string TooltipText => $"{Title} — {Url}";

        public Geometry? IconGeometry => VectorIconCatalog.ResolveGeometry(IconKey, "OPEN_URL", Url);
        public Brush AccentBrush { get; }
        public Brush TintBrush { get; }

        public UrlPresetItem(
            string key,
            string title,
            string category,
            string url,
            string iconKey,
            string brandColor,
            string? badgeColor = null,
            string keywords = "")
        {
            Key = key;
            Title = title;
            Category = category;
            Url = url;
            IconKey = iconKey;
            BrandColor = brandColor;
            BadgeColor = string.IsNullOrWhiteSpace(badgeColor) ? brandColor : badgeColor;
            Keywords = keywords;

            try
            {
                var uri = new Uri(url);
                ShortHost = uri.Host.StartsWith("www.", StringComparison.OrdinalIgnoreCase)
                    ? uri.Host[4..]
                    : uri.Host;
            }
            catch
            {
                ShortHost = url;
            }

            var accent = ParseColor(BadgeColor, Color.FromRgb(0x3B, 0x82, 0xF6));
            var accentBrush = new SolidColorBrush(accent);
            accentBrush.Freeze();
            AccentBrush = accentBrush;

            var tintBrush = new SolidColorBrush(Color.FromArgb(0x2E, accent.R, accent.G, accent.B));
            tintBrush.Freeze();
            TintBrush = tintBrush;
        }

        private static Color ParseColor(string hex, Color fallback)
        {
            try
            {
                if (ColorConverter.ConvertFromString(hex) is Color c) return c;
            }
            catch
            {
                // fallback
            }
            return fallback;
        }
    }

    public static class UrlPresetCatalog
    {
        public const string CatAll = "Todos";
        public const string CatStreaming = "Streaming";
        public const string CatSocial = "Redes";
        public const string CatAi = "IA";
        public const string CatProductivity = "Productividad";
        public const string CatSearch = "Buscadores";
        public const string CatGaming = "Gaming";
        public const string CatShopping = "Compras";

        public static IReadOnlyList<string> Categories { get; } = new[]
        {
            CatAll,
            CatStreaming,
            CatSocial,
            CatAi,
            CatProductivity,
            CatSearch,
            CatGaming,
            CatShopping
        };

        public static IReadOnlyList<UrlPresetItem> All { get; } = new[]
        {
            // 1. Streaming, Video y Música (8)
            new UrlPresetItem("URL_YOUTUBE", "YouTube", CatStreaming, "https://www.youtube.com", "youtube", "#DC2626", "#FF453A", "video musica streaming"),
            new UrlPresetItem("URL_TWITCH", "Twitch", CatStreaming, "https://www.twitch.tv", "twitch", "#9146FF", "#A855F7", "directo live gaming streaming"),
            new UrlPresetItem("URL_KICK", "Kick", CatStreaming, "https://kick.com", "kick", "#16A34A", "#22C55E", "directo live streaming"),
            new UrlPresetItem("URL_NETFLIX", "Netflix", CatStreaming, "https://www.netflix.com", "netflix", "#E50914", "#EF4444", "peliculas series cine"),
            new UrlPresetItem("URL_PRIMEVIDEO", "Prime Video", CatStreaming, "https://www.primevideo.com", "primevideo", "#00A8E1", "#0EA5E9", "amazon peliculas series"),
            new UrlPresetItem("URL_DISNEYPLUS", "Disney+", CatStreaming, "https://www.disneyplus.com", "disneyplus", "#113CCF", "#3B82F6", "peliculas series marvel star wars"),
            new UrlPresetItem("URL_SPOTIFY", "Spotify Web", CatStreaming, "https://open.spotify.com", "spotify", "#1DB954", "#1DB954", "musica audio podcast"),
            new UrlPresetItem("URL_YTMUSIC", "YouTube Music", CatStreaming, "https://music.youtube.com", "ytmusic", "#FF0033", "#F43F5E", "musica canciones audio"),

            // 2. Redes Sociales y Mensajería (10)
            new UrlPresetItem("URL_TIKTOK", "TikTok", CatSocial, "https://www.tiktok.com", "tiktok", "#FE2C55", "#FE2C55", "videos cortos live redes"),
            new UrlPresetItem("URL_WHATSAPP", "WhatsApp Web", CatSocial, "https://web.whatsapp.com", "whatsapp", "#16A34A", "#22C55E", "chat mensajeria"),
            new UrlPresetItem("URL_INSTAGRAM", "Instagram", CatSocial, "https://www.instagram.com", "instagram", "#E1306C", "#EC4899", "fotos reels stories redes"),
            new UrlPresetItem("URL_FACEBOOK", "Facebook", CatSocial, "https://www.facebook.com", "facebook", "#1877F2", "#3B82F6", "meta redes social"),
            new UrlPresetItem("URL_X", "X (Twitter)", CatSocial, "https://x.com", "x_twitter", "#18181B", "#A1A1AA", "twitter x noticias redes"),
            new UrlPresetItem("URL_REDDIT", "Reddit", CatSocial, "https://www.reddit.com", "reddit", "#FF4500", "#F97316", "foros comunidades"),
            new UrlPresetItem("URL_DISCORD", "Discord Web", CatSocial, "https://discord.com/app", "discord", "#5865F2", "#6366F1", "chat voz servidores gaming"),
            new UrlPresetItem("URL_TELEGRAM", "Telegram Web", CatSocial, "https://web.telegram.org", "telegram", "#26A5E4", "#38BDF8", "chat mensajeria canales"),
            new UrlPresetItem("URL_LINKEDIN", "LinkedIn", CatSocial, "https://www.linkedin.com", "linkedin", "#0A66C2", "#3B82F6", "trabajo empleo profesional"),
            new UrlPresetItem("URL_PINTEREST", "Pinterest", CatSocial, "https://www.pinterest.com", "pinterest", "#E60023", "#EF4444", "ideas diseno imagenes"),

            // 3. Inteligencia Artificial (6)
            new UrlPresetItem("URL_CHATGPT", "ChatGPT", CatAi, "https://chatgpt.com", "chatgpt", "#10A37F", "#10B981", "openai ia asistente"),
            new UrlPresetItem("URL_GEMINI", "Google Gemini", CatAi, "https://gemini.google.com", "gemini", "#4285F4", "#60A5FA", "google ia bard asistente"),
            new UrlPresetItem("URL_CLAUDE", "Claude", CatAi, "https://claude.ai", "claude", "#D97757", "#FB923C", "anthropic ia asistente"),
            new UrlPresetItem("URL_PERPLEXITY", "Perplexity", CatAi, "https://www.perplexity.ai", "perplexity", "#20808D", "#2DD4BF", "ia buscador investigacion"),
            new UrlPresetItem("URL_DEEPSEEK", "DeepSeek", CatAi, "https://chat.deepseek.com", "deepseek", "#4D6BFE", "#60A5FA", "ia chat codigo"),
            new UrlPresetItem("URL_COPILOT", "Copilot", CatAi, "https://copilot.microsoft.com", "copilot", "#0078D4", "#38BDF8", "microsoft bing ia"),

            // 4. Correo, Productividad y Creatividad (8)
            new UrlPresetItem("URL_GMAIL", "Gmail", CatProductivity, "https://mail.google.com", "gmail", "#EA4335", "#EF4444", "correo email google"),
            new UrlPresetItem("URL_OUTLOOK", "Outlook", CatProductivity, "https://outlook.live.com", "outlook", "#0078D4", "#38BDF8", "correo email hotmail microsoft"),
            new UrlPresetItem("URL_GDRIVE", "Google Drive", CatProductivity, "https://drive.google.com", "gdrive", "#1A73E8", "#3B82F6", "nube archivos documentos"),
            new UrlPresetItem("URL_GCALENDAR", "Google Calendar", CatProductivity, "https://calendar.google.com", "gcalendar", "#1A73E8", "#60A5FA", "calendario agenda citas"),
            new UrlPresetItem("URL_NOTION", "Notion", CatProductivity, "https://www.notion.so", "notion", "#27272A", "#A1A1AA", "notas wiki tareas proyectos"),
            new UrlPresetItem("URL_CANVA", "Canva", CatProductivity, "https://www.canva.com", "canva", "#00C4CC", "#22D3EE", "diseno grafico miniaturas"),
            new UrlPresetItem("URL_FIGMA", "Figma", CatProductivity, "https://www.figma.com", "figma", "#A259FF", "#C084FC", "diseno ui ux prototipos"),
            new UrlPresetItem("URL_GITHUB", "GitHub", CatProductivity, "https://github.com", "github", "#24292F", "#A1A1AA", "codigo git desarrollo"),

            // 5. Buscadores y Utilidades (10)
            new UrlPresetItem("URL_GOOGLE", "Google", CatSearch, "https://www.google.com", "google", "#2563EB", "#3B82F6", "buscador web buscar"),
            new UrlPresetItem("URL_BING", "Bing", CatSearch, "https://www.bing.com", "bing", "#008373", "#14B8A6", "buscador microsoft"),
            new UrlPresetItem("URL_DUCKDUCKGO", "DuckDuckGo", CatSearch, "https://duckduckgo.com", "duckduckgo", "#DE5833", "#FB923C", "buscador privado privacidad"),
            new UrlPresetItem("URL_BRAVE", "Brave Search", CatSearch, "https://search.brave.com", "brave", "#FB542B", "#F97316", "buscador privado"),
            new UrlPresetItem("URL_YAHOO", "Yahoo", CatSearch, "https://www.yahoo.com", "yahoo", "#6001D2", "#A855F7", "buscador noticias correo"),
            new UrlPresetItem("URL_WIKIPEDIA", "Wikipedia", CatSearch, "https://www.wikipedia.org", "wikipedia", "#334155", "#94A3B8", "enciclopedia informacion"),
            new UrlPresetItem("URL_TRANSLATE", "Google Traductor", CatSearch, "https://translate.google.com", "translate", "#4285F4", "#60A5FA", "traducir idiomas diccionario"),
            new UrlPresetItem("URL_DEEPL", "DeepL", CatSearch, "https://www.deepl.com", "deepl", "#0F2B46", "#38BDF8", "traductor idiomas ia"),
            new UrlPresetItem("URL_GMAPS", "Google Maps", CatSearch, "https://maps.google.com", "gmaps", "#34A853", "#22C55E", "mapas rutas ubicacion"),
            new UrlPresetItem("URL_SPEEDTEST", "Speedtest", CatSearch, "https://www.speedtest.net", "speedtest", "#141526", "#38BDF8", "velocidad internet ping ookla"),

            // 6. Gaming (8)
            new UrlPresetItem("URL_STEAM", "Steam", CatGaming, "https://store.steampowered.com", "steam", "#1B2838", "#60A5FA", "juegos pc tienda valve"),
            new UrlPresetItem("URL_EPICGAMES", "Epic Games", CatGaming, "https://store.epicgames.com", "epicgames", "#2A2A2E", "#A1A1AA", "juegos gratis fortnite tienda"),
            new UrlPresetItem("URL_XBOX", "Xbox / Game Pass", CatGaming, "https://www.xbox.com", "xbox", "#107C10", "#22C55E", "microsoft cloud gaming"),
            new UrlPresetItem("URL_PLAYSTATION", "PlayStation", CatGaming, "https://store.playstation.com", "playstation", "#003791", "#3B82F6", "ps5 ps4 sony tienda"),
            new UrlPresetItem("URL_NINTENDO", "Nintendo", CatGaming, "https://www.nintendo.com", "nintendo", "#E60012", "#EF4444", "switch eshop juegos"),
            new UrlPresetItem("URL_ROBLOX", "Roblox", CatGaming, "https://www.roblox.com", "roblox", "#27272A", "#A1A1AA", "juegos online"),
            new UrlPresetItem("URL_GOG", "GOG", CatGaming, "https://www.gog.com", "gog", "#86328A", "#C084FC", "juegos pc drm free"),
            new UrlPresetItem("URL_GEFORCENOW", "GeForce NOW", CatGaming, "https://play.geforcenow.com", "geforcenow", "#76B900", "#84CC16", "nvidia cloud gaming"),

            // 7. Compras (8)
            new UrlPresetItem("URL_AMAZON", "Amazon", CatShopping, "https://www.amazon.com", "amazon", "#D97706", "#F59E0B", "tienda compras envios"),
            new UrlPresetItem("URL_MERCADOLIBRE", "Mercado Libre", CatShopping, "https://www.mercadolibre.com", "mercadolibre", "#CA8A04", "#FACC15", "tienda compras latam"),
            new UrlPresetItem("URL_ALIEXPRESS", "AliExpress", CatShopping, "https://www.aliexpress.com", "aliexpress", "#E62E04", "#F97316", "tienda china compras"),
            new UrlPresetItem("URL_TEMU", "Temu", CatShopping, "https://www.temu.com", "temu", "#EA580C", "#FB923C", "tienda ofertas compras"),
            new UrlPresetItem("URL_EBAY", "eBay", CatShopping, "https://www.ebay.com", "ebay", "#E53238", "#EF4444", "subastas compras tienda"),
            new UrlPresetItem("URL_SHEIN", "Shein", CatShopping, "https://www.shein.com", "shein", "#18181B", "#A1A1AA", "ropa moda compras"),
            new UrlPresetItem("URL_WALMART", "Walmart", CatShopping, "https://www.walmart.com", "walmart", "#0071DC", "#3B82F6", "supermercado tienda compras"),
            new UrlPresetItem("URL_ETSY", "Etsy", CatShopping, "https://www.etsy.com", "etsy", "#F1641E", "#FB923C", "artesania regalos tienda")
        };

        public static UrlPresetItem? FindMatchForUrl(string? url)
        {
            if (string.IsNullOrWhiteSpace(url)) return null;
            var inferredKey = VectorIconCatalog.InferCanonicalKey("OPEN_URL", url);
            if (!string.IsNullOrWhiteSpace(inferredKey) &&
                !string.Equals(inferredKey, "globe", StringComparison.OrdinalIgnoreCase))
            {
                foreach (var item in All)
                {
                    if (string.Equals(item.IconKey, inferredKey, StringComparison.OrdinalIgnoreCase))
                        return item;
                }
            }
            return null;
        }
    }
}
