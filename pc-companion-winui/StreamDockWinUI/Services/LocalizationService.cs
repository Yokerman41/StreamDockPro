using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Windows;
using Application = System.Windows.Application;

namespace StreamDockWinUI.Services
{
    public sealed record LanguageOption(string Code, string ShortLabel, string DisplayLabel);

    public static class LocalizationService
    {
        private static readonly string LanguagePrefPath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "StreamDockPro",
            "ui_language.txt");

        public static readonly IReadOnlyList<LanguageOption> SupportedOptions = new[]
        {
            new LanguageOption("auto", "Auto", "🌐 Auto"),
            new LanguageOption("es", "ES", "Español"),
            new LanguageOption("en", "EN", "English"),
            new LanguageOption("de", "DE", "Deutsch"),
            new LanguageOption("pt", "PT", "Português"),
            new LanguageOption("fr", "FR", "Français")
        };

        public static string SelectedCode { get; private set; } = "auto";
        public static string EffectiveCode { get; private set; } = "en";

        public static event EventHandler? LanguageChanged;

        public static string ResolveEffectiveCode(string? selectedCode, CultureInfo? culture = null)
        {
            var norm = (selectedCode ?? "auto").Trim().ToLowerInvariant();
            if (norm is "es" or "en" or "de" or "pt" or "fr")
            {
                return norm;
            }

            var sysLang = (culture ?? CultureInfo.CurrentUICulture).TwoLetterISOLanguageName.ToLowerInvariant();
            return sysLang switch
            {
                "es" => "es",
                "de" => "de",
                "pt" => "pt",
                "fr" => "fr",
                _ => "en"
            };
        }

        public static void LoadSavedOrSystemLanguage()
        {
            var saved = "auto";
            try
            {
                if (File.Exists(LanguagePrefPath))
                {
                    saved = File.ReadAllText(LanguagePrefPath).Trim().ToLowerInvariant();
                }
            }
            catch
            {
            }

            ApplyLanguage(saved, persist: false);
        }

        public static void ApplyLanguage(string? selectedCode, bool persist = true)
        {
            var norm = (selectedCode ?? "auto").Trim().ToLowerInvariant();
            if (norm is not ("auto" or "es" or "en" or "de" or "pt" or "fr"))
            {
                norm = "auto";
            }

            SelectedCode = norm;
            EffectiveCode = ResolveEffectiveCode(norm);

            var app = Application.Current;
            if (app != null)
            {
                var merged = app.Resources.MergedDictionaries;
                var newDict = new ResourceDictionary
                {
                    Source = new Uri($"Resources/Strings.{EffectiveCode}.xaml", UriKind.Relative)
                };

                var existingIndex = -1;
                for (int i = 0; i < merged.Count; i++)
                {
                    var src = merged[i].Source?.OriginalString;
                    if (!string.IsNullOrEmpty(src) &&
                        src.Contains("Resources/Strings.", StringComparison.OrdinalIgnoreCase))
                    {
                        existingIndex = i;
                        break;
                    }
                }

                if (existingIndex >= 0)
                {
                    merged[existingIndex] = newDict;
                }
                else
                {
                    merged.Add(newDict);
                }
            }

            if (persist)
            {
                try
                {
                    var dir = Path.GetDirectoryName(LanguagePrefPath);
                    if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
                    File.WriteAllText(LanguagePrefPath, SelectedCode);
                }
                catch
                {
                }
            }

            LanguageChanged?.Invoke(null, EventArgs.Empty);
        }

        public static string Get(string key, string fallback = "")
        {
            try
            {
                if (Application.Current?.TryFindResource(key) is string value && !string.IsNullOrEmpty(value))
                {
                    return value;
                }
            }
            catch
            {
            }

            return string.IsNullOrEmpty(fallback) ? key : fallback;
        }
    }
}
