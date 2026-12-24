using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Media;
using Application = System.Windows.Application;

namespace StreamDockWinUI.Services
{
    /// <summary>
    /// Resolves canonical icon keys (and legacy emojis / action types) into crisp 24x24
    /// WPF Geometry resources registered in Resources/Icons.xaml.
    /// </summary>
    public static class VectorIconCatalog
    {
        private static readonly Dictionary<string, string> KeyToResource = new(StringComparer.OrdinalIgnoreCase)
        {
            // Brand Logos (Option 2 Hybrid + 58 Popular Web Presets)
            ["spotify"] = "Icon_Spotify",
            ["obs"] = "Icon_Obs",
            ["tiktok"] = "Icon_TikTok",
            ["voicemeeter"] = "Icon_Voicemeeter",
            ["youtube"] = "Icon_YouTube",
            ["twitch"] = "Icon_Twitch",
            ["whatsapp"] = "Icon_WhatsApp",
            ["google"] = "Icon_Google",
            ["chatgpt"] = "Icon_ChatGPT",
            ["discord"] = "Icon_Discord",
            ["kick"] = "Icon_Kick",
            ["netflix"] = "Icon_Netflix",
            ["primevideo"] = "Icon_PrimeVideo",
            ["disneyplus"] = "Icon_DisneyPlus",
            ["ytmusic"] = "Icon_YtMusic",
            ["instagram"] = "Icon_Instagram",
            ["facebook"] = "Icon_Facebook",
            ["x_twitter"] = "Icon_XTwitter",
            ["twitter"] = "Icon_XTwitter",
            ["reddit"] = "Icon_Reddit",
            ["telegram"] = "Icon_Telegram",
            ["linkedin"] = "Icon_LinkedIn",
            ["pinterest"] = "Icon_Pinterest",
            ["gemini"] = "Icon_Gemini",
            ["claude"] = "Icon_Claude",
            ["perplexity"] = "Icon_Perplexity",
            ["deepseek"] = "Icon_DeepSeek",
            ["copilot"] = "Icon_Copilot",
            ["gmail"] = "Icon_Gmail",
            ["outlook"] = "Icon_Outlook",
            ["gdrive"] = "Icon_GDrive",
            ["gcalendar"] = "Icon_GCalendar",
            ["notion"] = "Icon_Notion",
            ["canva"] = "Icon_Canva",
            ["figma"] = "Icon_Figma",
            ["github"] = "Icon_GitHub",
            ["bing"] = "Icon_Bing",
            ["duckduckgo"] = "Icon_DuckDuckGo",
            ["brave"] = "Icon_Brave",
            ["yahoo"] = "Icon_Yahoo",
            ["wikipedia"] = "Icon_Wikipedia",
            ["translate"] = "Icon_Translate",
            ["deepl"] = "Icon_DeepL",
            ["gmaps"] = "Icon_GMaps",
            ["speedtest"] = "Icon_Speedtest",
            ["steam"] = "Icon_Steam",
            ["epicgames"] = "Icon_EpicGames",
            ["xbox"] = "Icon_Xbox",
            ["playstation"] = "Icon_PlayStation",
            ["nintendo"] = "Icon_Nintendo",
            ["roblox"] = "Icon_Roblox",
            ["gog"] = "Icon_Gog",
            ["geforcenow"] = "Icon_GeForceNow",
            ["amazon"] = "Icon_Amazon",
            ["mercadolibre"] = "Icon_MercadoLibre",
            ["aliexpress"] = "Icon_AliExpress",
            ["temu"] = "Icon_Temu",
            ["ebay"] = "Icon_Ebay",
            ["shein"] = "Icon_Shein",
            ["walmart"] = "Icon_Walmart",
            ["etsy"] = "Icon_Etsy",

            // Audio, Mixer & Soundboard
            ["audio_pc"] = "Icon_AudioPc",
            ["music"] = "Icon_AudioPc",
            ["sliders"] = "Icon_Sliders",
            ["fader"] = "Icon_Sliders",
            ["mixer"] = "Icon_Mixer",
            ["cable"] = "Icon_Cable",
            ["vol_up"] = "Icon_VolUp",
            ["vol_down"] = "Icon_VolDown",
            ["mute"] = "Icon_Mute",
            ["mic"] = "Icon_Mic",
            ["mic_off"] = "Icon_MicOff",
            ["headphones"] = "Icon_Headphones",
            ["soundboard"] = "Icon_Soundboard",
            ["sfx"] = "Icon_Soundboard",
            ["dice"] = "Icon_Dice",
            ["random"] = "Icon_Dice",
            ["cycle"] = "Icon_Cycle",
            ["play"] = "Icon_Play",
            ["pause"] = "Icon_Pause",
            ["play_pause"] = "Icon_PlayPause",
            ["stop"] = "Icon_Stop",
            ["stop_all"] = "Icon_StopCircle",
            ["next"] = "Icon_Next",
            ["prev"] = "Icon_Prev",

            // Streaming, OBS & TikTok LIVE
            ["stream"] = "Icon_Stream",
            ["record"] = "Icon_Record",
            ["layers"] = "Icon_Layers",
            ["scene"] = "Icon_Layers",
            ["replay"] = "Icon_Replay",
            ["camera"] = "Icon_Camera",
            ["star"] = "Icon_Star",
            ["sparkles"] = "Icon_Sparkles",
            ["users"] = "Icon_Users",
            ["gift"] = "Icon_Gift",
            ["chart"] = "Icon_Chart",
            ["poll"] = "Icon_Chart",
            ["monitor"] = "Icon_Chart",
            ["target"] = "Icon_Target",
            ["goal"] = "Icon_Target",
            ["eye"] = "Icon_Eye",

            // Apps, Windows, Hotkeys, Navigation, System & Web
            ["launch"] = "Icon_Launch",
            ["rocket"] = "Icon_Rocket",
            ["apps"] = "Icon_Apps",
            ["window"] = "Icon_Window",
            ["win_min"] = "Icon_WinMin",
            ["win_max"] = "Icon_WinMax",
            ["win_close"] = "Icon_WinClose",
            ["desktop"] = "Icon_Desktop",
            ["computer"] = "Icon_Desktop",
            ["keyboard"] = "Icon_Keyboard",
            ["folder"] = "Icon_Folder",
            ["page"] = "Icon_Page",
            ["home"] = "Icon_Home",
            ["settings"] = "Icon_Settings",
            ["lock"] = "Icon_Lock",
            ["sleep"] = "Icon_Sleep",
            ["reboot"] = "Icon_Reboot",
            ["power"] = "Icon_Power",
            ["bolt"] = "Icon_Bolt",
            ["macro"] = "Icon_Bolt",
            ["web"] = "Icon_Globe",
            ["public"] = "Icon_Globe",
            ["globe"] = "Icon_Globe",
            ["terminal"] = "Icon_Terminal",
            ["chat"] = "Icon_Chat",
            ["game"] = "Icon_Game",
            ["tv"] = "Icon_Tv",
            ["copy"] = "Icon_Copy",
            ["screenshot"] = "Icon_Screenshot",
            ["info"] = "Icon_Info",
            ["warning"] = "Icon_Warning",
            ["error"] = "Icon_Error",
            ["default"] = "Icon_Default",

            // Legacy Emoji Compatibility (auto-upgrade existing profiles seamlessly!)
            ["🔊"] = "Icon_Soundboard",
            ["🔇"] = "Icon_Mute",
            ["🔉"] = "Icon_VolDown",
            ["🎚️"] = "Icon_Sliders",
            ["🎙️"] = "Icon_Mic",
            ["🔌"] = "Icon_Cable",
            ["🎧"] = "Icon_Headphones",
            ["🎵"] = "Icon_AudioPc",
            ["🎲"] = "Icon_Dice",
            ["▶️"] = "Icon_YouTube",
            ["🟣"] = "Icon_Twitch",
            ["🔍"] = "Icon_Google",
            ["💬"] = "Icon_ChatGPT",
            ["📱"] = "Icon_WhatsApp",
            ["🌐"] = "Icon_Globe",
            ["⚡"] = "Icon_Bolt",
            ["📊"] = "Icon_Chart",
            ["🎥"] = "Icon_Obs",
            ["🎬"] = "Icon_Layers",
            ["🔒"] = "Icon_Lock",
            ["🌙"] = "Icon_Sleep",
            ["🔄"] = "Icon_Reboot",
            ["🛑"] = "Icon_Power",
            ["🖥️"] = "Icon_Desktop",
            ["🪟"] = "Icon_Window",
            ["⌨️"] = "Icon_Keyboard",
            ["📄"] = "Icon_Page",
            ["📁"] = "Icon_Folder",
            ["🚀"] = "Icon_Rocket",
        };

        public static Geometry? ResolveGeometry(string? iconName, string? actionType, string? actionValue)
        {
            var raw = (iconName ?? string.Empty).Trim();
            if (raw.StartsWith(IconExtractor.Base64PngPrefix, StringComparison.OrdinalIgnoreCase))
            {
                return null;
            }

            if (string.Equals(raw, "none", StringComparison.OrdinalIgnoreCase))
            {
                return null;
            }

            if (!string.IsNullOrEmpty(raw) &&
                !string.Equals(raw, "default", StringComparison.OrdinalIgnoreCase) &&
                KeyToResource.TryGetValue(raw, out var directKey))
            {
                return LookupResource(directKey);
            }

            var inferred = InferCanonicalKey(actionType, actionValue);
            if (!string.IsNullOrEmpty(inferred) && KeyToResource.TryGetValue(inferred, out var inferredKey))
            {
                return LookupResource(inferredKey);
            }

            if (string.Equals(raw, "default", StringComparison.OrdinalIgnoreCase) &&
                !string.IsNullOrWhiteSpace(actionType) &&
                !string.Equals(actionType, "NONE", StringComparison.OrdinalIgnoreCase))
            {
                return LookupResource("Icon_Default");
            }

            return null;
        }

        public static string? InferCanonicalKey(string? actionType, string? actionValue)
        {
            var type = (actionType ?? string.Empty).Trim().ToUpperInvariant();
            var value = (actionValue ?? string.Empty).Trim().ToUpperInvariant();
            if (string.IsNullOrEmpty(type) || type == "NONE") return null;

            return type switch
            {
                "OPEN_URL" => value switch
                {
                    var v when v.Contains("MUSIC.YOUTUBE") => "ytmusic",
                    var v when v.Contains("YOUTUBE") || v.Contains("YOUTU.BE") => "youtube",
                    var v when v.Contains("TWITCH") => "twitch",
                    var v when v.Contains("KICK.COM") => "kick",
                    var v when v.Contains("NETFLIX") => "netflix",
                    var v when v.Contains("PRIMEVIDEO") => "primevideo",
                    var v when v.Contains("DISNEYPLUS") => "disneyplus",
                    var v when v.Contains("SPOTIFY") => "spotify",
                    var v when v.Contains("TIKTOK") => "tiktok",
                    var v when v.Contains("WHATSAPP") => "whatsapp",
                    var v when v.Contains("INSTAGRAM") => "instagram",
                    var v when v.Contains("FACEBOOK") || v.Contains("FB.COM") => "facebook",
                    var v when v.Contains("TWITTER.COM") || v.Contains("://X.COM") || v.Contains("WWW.X.COM") || v == "X.COM" => "x_twitter",
                    var v when v.Contains("REDDIT") => "reddit",
                    var v when v.Contains("DISCORD") => "discord",
                    var v when v.Contains("TELEGRAM") || v.Contains("T.ME") => "telegram",
                    var v when v.Contains("LINKEDIN") => "linkedin",
                    var v when v.Contains("PINTEREST") => "pinterest",
                    var v when v.Contains("CHATGPT") || v.Contains("OPENAI") => "chatgpt",
                    var v when v.Contains("GEMINI.GOOGLE") => "gemini",
                    var v when v.Contains("CLAUDE.AI") => "claude",
                    var v when v.Contains("PERPLEXITY") => "perplexity",
                    var v when v.Contains("DEEPSEEK") => "deepseek",
                    var v when v.Contains("COPILOT.MICROSOFT") => "copilot",
                    var v when v.Contains("MAIL.GOOGLE") || v.Contains("GMAIL") => "gmail",
                    var v when v.Contains("OUTLOOK.") || v.Contains("HOTMAIL") => "outlook",
                    var v when v.Contains("DRIVE.GOOGLE") => "gdrive",
                    var v when v.Contains("CALENDAR.GOOGLE") => "gcalendar",
                    var v when v.Contains("NOTION.SO") || v.Contains("NOTION.SITE") => "notion",
                    var v when v.Contains("CANVA.COM") => "canva",
                    var v when v.Contains("FIGMA.COM") => "figma",
                    var v when v.Contains("GITHUB.COM") => "github",
                    var v when v.Contains("TRANSLATE.GOOGLE") => "translate",
                    var v when v.Contains("MAPS.GOOGLE") => "gmaps",
                    var v when v.Contains("BING.COM") => "bing",
                    var v when v.Contains("DUCKDUCKGO") => "duckduckgo",
                    var v when v.Contains("SEARCH.BRAVE") || v.Contains("BRAVE.COM") => "brave",
                    var v when v.Contains("YAHOO.") => "yahoo",
                    var v when v.Contains("WIKIPEDIA") => "wikipedia",
                    var v when v.Contains("DEEPL.COM") => "deepl",
                    var v when v.Contains("SPEEDTEST") => "speedtest",
                    var v when v.Contains("STEAMPOWERED") || v.Contains("STEAMCOMMUNITY") => "steam",
                    var v when v.Contains("EPICGAMES") => "epicgames",
                    var v when v.Contains("XBOX.COM") => "xbox",
                    var v when v.Contains("PLAYSTATION") => "playstation",
                    var v when v.Contains("NINTENDO") => "nintendo",
                    var v when v.Contains("ROBLOX") => "roblox",
                    var v when v.Contains("GOG.COM") => "gog",
                    var v when v.Contains("GEFORCENOW") => "geforcenow",
                    var v when v.Contains("AMAZON.") => "amazon",
                    var v when v.Contains("MERCADOLIBRE") || v.Contains("MERCADOLIVRE") => "mercadolibre",
                    var v when v.Contains("ALIEXPRESS") => "aliexpress",
                    var v when v.Contains("TEMU.COM") => "temu",
                    var v when v.Contains("EBAY.") => "ebay",
                    var v when v.Contains("SHEIN.") => "shein",
                    var v when v.Contains("WALMART.") => "walmart",
                    var v when v.Contains("ETSY.COM") => "etsy",
                    var v when v.Contains("GOOGLE") => "google",
                    _ => "globe"
                },
                "AUDIO_MIXER" => value switch
                {
                    "CYCLE_AUDIO_OUTPUT" or "CYCLE_AUDIO_INPUT" => "cycle",
                    "MIC_MUTE_TOGGLE" => "mic_off",
                    "VOLUME_SLIDER_MIC" => "sliders",
                    var v when v.StartsWith("DEVICE_MUTE:") || v.StartsWith("APP_MUTE:") => "mute",
                    var v when v.StartsWith("VOLUME_SLIDER_") => "sliders",
                    var v when v.StartsWith("SET_AUDIO_INPUT:") => "mic",
                    var v when v.StartsWith("SET_AUDIO_OUTPUT:") => "vol_up",
                    _ => "mixer"
                },
                "SOUNDBOARD" => value switch
                {
                    "STOP_ALL" => "stop_all",
                    var v when v.StartsWith("RANDOM:") => "dice",
                    _ => "soundboard"
                },
                "MEDIA_CONTROL" => value switch
                {
                    "VOLUME_SLIDER_PC" or "VOLUME_SLIDER_SPOTIFY" => "sliders",
                    "SPOTIFY_OPEN" => "spotify",
                    "SPOTIFY_PLAY_PAUSE" => "spotify",
                    "PLAY_PAUSE" => "play_pause",
                    "PREV_TRACK" or "SPOTIFY_PREV" => "prev",
                    "NEXT_TRACK" or "SPOTIFY_NEXT" => "next",
                    "VOLUME_UP" or "SPOTIFY_VOL_UP" => "vol_up",
                    "VOLUME_DOWN" or "SPOTIFY_VOL_DOWN" => "vol_down",
                    "VOLUME_MUTE" or "SPOTIFY_MUTE" => "mute",
                    _ => "audio_pc"
                },
                "VOICEMEETER" => value switch
                {
                    var v when v.StartsWith("VOLUME_SLIDER_") => "sliders",
                    "VOICEMEETER_TOGGLE:STRIP[0].MUTE" => "mic_off",
                    var v when v.Contains("MUTE") => "mute",
                    "VOICEMEETER_RESTART" => "reboot",
                    "VOICEMEETER_SHOW" => "voicemeeter",
                    var v when v.Contains(".B1") || v.Contains(".B2") || v.EndsWith("_B1") || v.EndsWith("_B2") => "stream",
                    var v when v.Contains("STRIP[0]") => "mic",
                    _ => "voicemeeter"
                },
                "OBS_SCENE_SWITCH" => value switch
                {
                    "START_STREAM" or "STOP_STREAM" or "TOGGLE_STREAM" => "stream",
                    "START_RECORD" or "STOP_RECORD" or "TOGGLE_RECORD" => "record",
                    "PAUSE_RECORD" or "TOGGLE_RECORD_PAUSE" => "pause",
                    "SAVE_REPLAY" or "TOGGLE_REPLAY" => "replay",
                    "TOGGLE_MUTE" or "SELIVE_MUTE_ALERTS" => "mic_off",
                    "SELIVE_SKIP_ALERT" => "next",
                    "SELIVE_RELOAD_OVERLAYS" => "refresh",
                    "SELIVE_EMPTY_CUP" => "trash",
                    var v when v.StartsWith("SELIVE_SCENE:") => "layers",
                    var v when v.StartsWith("SOURCE_TOGGLE:") || v.StartsWith("SELIVE_SOURCE_TOGGLE:") => "eye",
                    var v when v.StartsWith("SELIVE_SOURCE_LOCK:") => "lock",
                    var v when v.StartsWith("SELIVE_RECORD:") => "record",
                    var v when v.StartsWith("SELIVE_REPLAY:") => "replay",
                    var v when v.StartsWith("SELIVE_MULTISTREAM_TOGGLE:") => "stream",
                    var v when v.StartsWith("MUTE_INPUT:") => "mic_off",
                    _ => "obs"
                },
                "TIKTOK_LIVE_STUDIO" => value switch
                {
                    "LIVE_START_END" => "tiktok",
                    "LIVE_PAUSE_RESUME" => "pause",
                    "TOGGLE_RECORD" => "record",
                    "TOGGLE_MIC" => "mic_off",
                    "TOGGLE_AUDIO" => "mute",
                    "HIGHLIGHT" => "star",
                    "CO_HOST" or "MULTI_GUEST" => "users",
                    "TREASURE_BOX" or "GOODY_BAG" or "VIEWER_WISHES" => "gift",
                    "VOTE" => "chart",
                    "LIVE_GOAL" => "target",
                    "SOUND_EFFECT" => "soundboard",
                    "AUDIO_FILTER" => "sliders",
                    "VIBE" => "audio_pc",
                    "CAMERA_EFFECTS" => "sparkles",
                    var v when v.StartsWith("SCENE:") => "layers",
                    var v when v.StartsWith("SOURCE_TOGGLE:") => "eye",
                    var v when v.StartsWith("MIC_MUTE:") || v.StartsWith("MIC_VOL:") => "mic_off",
                    var v when v.StartsWith("AUDIO_MUTE:") || v.StartsWith("AUDIO_VOL:") => "mute",
                    var v when v.StartsWith("SOUND_EFFECT:") => "soundboard",
                    var v when v.StartsWith("VIBE:") => "audio_pc",
                    var v when v.StartsWith("VOTE:") => "chart",
                    var v when v.StartsWith("CAMERA_EFFECT:") => "sparkles",
                    var v when v.StartsWith("AUDIO_FILTER:") => "sliders",
                    _ => "tiktok"
                },
                "SYSTEM_COMMAND" => value switch
                {
                    "LOCK_WORKSTATION" or "LOCK_PC" => "lock",
                    "SLEEP" => "sleep",
                    "REBOOT" => "reboot",
                    "SHOW_DESKTOP" => "desktop",
                    "SHUTDOWN" => "power",
                    _ => "settings"
                },
                "LAUNCH_APP" or "LAUNCH_SHORTCUT" => value switch
                {
                    "WIN_MINIMIZE" => "win_min",
                    "WIN_MAXIMIZE" => "win_max",
                    "WIN_CLOSE" => "win_close",
                    _ => "rocket"
                },
                "KEYBOARD_HOTKEY" => value switch
                {
                    "CTRL+SHIFT+M" => "mic_off",
                    "CTRL+SHIFT+D" => "discord",
                    "WIN+SHIFT+S" or "PRINTSCREEN" => "screenshot",
                    "CTRL+C" or "CTRL+V" => "copy",
                    "ALT+F4" => "win_close",
                    "WIN+D" => "desktop",
                    _ => "keyboard"
                },
                "NAVIGATE" => value switch
                {
                    "PANEL:QUICK_DECK" => "bolt",
                    "PANEL:PC_MONITOR" => "chart",
                    "PANEL:OBS_STUDIO" or "PANEL:OBS_LIVE" => "obs",
                    "PANEL:TIKTOK_LIVE" => "tiktok",
                    _ => "page"
                },
                "MULTI_ACTION" => "bolt",
                _ => "default"
            };
        }

        private static Geometry? LookupResource(string resourceKey)
        {
            try
            {
                return Application.Current?.TryFindResource(resourceKey) as Geometry;
            }
            catch
            {
                return null;
            }
        }
    }
}
