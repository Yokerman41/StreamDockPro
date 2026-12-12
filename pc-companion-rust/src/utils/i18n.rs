use std::sync::OnceLock;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Lang {
    Es,
    En,
    De,
    Pt,
    Fr,
}

impl Lang {
    pub fn from_code(code: &str) -> Option<Self> {
        let norm = code.trim().to_lowercase();
        let prefix = norm.split(['-', '_']).next().unwrap_or("");
        match prefix {
            "es" => Some(Self::Es),
            "en" => Some(Self::En),
            "de" => Some(Self::De),
            "pt" => Some(Self::Pt),
            "fr" => Some(Self::Fr),
            _ => None,
        }
    }

    pub fn code(self) -> &'static str {
        match self {
            Self::Es => "es",
            Self::En => "en",
            Self::De => "de",
            Self::Pt => "pt",
            Self::Fr => "fr",
        }
    }
}

#[cfg(windows)]
#[link(name = "kernel32")]
extern "system" {
    fn GetUserDefaultUILanguage() -> u16;
}

/// Detecta automáticamente el idioma de Windows (fallback: Inglés).
pub fn detect_system_lang() -> Lang {
    static SYSTEM_LANG: OnceLock<Lang> = OnceLock::new();
    *SYSTEM_LANG.get_or_init(|| {
        #[cfg(windows)]
        {
            let lang_id = unsafe { GetUserDefaultUILanguage() };
            let primary = lang_id & 0x03FF;
            match primary {
                0x0A => Lang::Es, // Spanish
                0x07 => Lang::De, // German
                0x16 => Lang::Pt, // Portuguese
                0x0C => Lang::Fr, // French
                _ => Lang::En,
            }
        }
        #[cfg(not(windows))]
        {
            std::env::var("LANG")
                .ok()
                .and_then(|v| Lang::from_code(&v))
                .unwrap_or(Lang::En)
        }
    })
}

/// Traduce mensajes de error conocidos del servidor al idioma del cliente conectado.
pub fn localize_server_error(lang: Lang, raw: &str) -> String {
    if lang == Lang::Es {
        return raw.to_string();
    }
    let lower = raw.to_lowercase();

    if lower.contains("multi-acción no tiene pasos") {
        return match lang {
            Lang::En => "Multi-action has no configured steps".to_string(),
            Lang::De => "Multi-Aktion hat keine konfigurierten Schritte".to_string(),
            Lang::Pt => "A multi-ação não possui passos configurados".to_string(),
            Lang::Fr => "La multi-action n'a aucune étape configurée".to_string(),
            Lang::Es => raw.to_string(),
        };
    }
    if lower.contains("formato de macro inválido") {
        return match lang {
            Lang::En => "Invalid macro format".to_string(),
            Lang::De => "Ungültiges Makroformat".to_string(),
            Lang::Pt => "Formato de macro inválido".to_string(),
            Lang::Fr => "Format de macro invalide".to_string(),
            Lang::Es => raw.to_string(),
        };
    }
    if lower.contains("tiktok") && (lower.contains("no está abierto") || lower.contains("no conectado") || lower.contains("no se pudo conectar")) {
        return match lang {
            Lang::En => "TikTok LIVE Studio is not open or connected".to_string(),
            Lang::De => "TikTok LIVE Studio ist nicht geöffnet oder nicht verbunden".to_string(),
            Lang::Pt => "TikTok LIVE Studio não está aberto ou conectado".to_string(),
            Lang::Fr => "TikTok LIVE Studio n'est pas ouvert ou connecté".to_string(),
            Lang::Es => raw.to_string(),
        };
    }
    if lower.contains("obs") && (lower.contains("no se pudo conectar") || lower.contains("rechazada") || lower.contains("error")) {
        return match lang {
            Lang::En => format!("OBS Studio connection error: {raw}"),
            Lang::De => format!("OBS Studio Verbindungsfehler: {raw}"),
            Lang::Pt => format!("Erro de conexão com OBS Studio: {raw}"),
            Lang::Fr => format!("Erreur de connexion OBS Studio : {raw}"),
            Lang::Es => raw.to_string(),
        };
    }
    if lower.contains("voicemeeter") {
        return match lang {
            Lang::En => "Voicemeeter is not running or DLL not found".to_string(),
            Lang::De => "Voicemeeter läuft nicht oder DLL nicht gefunden".to_string(),
            Lang::Pt => "Voicemeeter não está em execução ou DLL não encontrada".to_string(),
            Lang::Fr => "Voicemeeter n'est pas lancé ou DLL introuvable".to_string(),
            Lang::Es => raw.to_string(),
        };
    }
    if lower.contains("sendinput falló") {
        return match lang {
            Lang::En => "Failed to send keyboard shortcut".to_string(),
            Lang::De => "Tastenkombination konnte nicht gesendet werden".to_string(),
            Lang::Pt => "Falha ao enviar atalho de teclado".to_string(),
            Lang::Fr => "Échec de l'envoi du raccourci clavier".to_string(),
            Lang::Es => raw.to_string(),
        };
    }

    raw.to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_language_codes_with_region() {
        assert_eq!(Lang::from_code("de-DE"), Some(Lang::De));
        assert_eq!(Lang::from_code("es_ES"), Some(Lang::Es));
        assert_eq!(Lang::from_code("pt-BR"), Some(Lang::Pt));
        assert_eq!(Lang::from_code("fr"), Some(Lang::Fr));
        assert_eq!(Lang::from_code("en-US"), Some(Lang::En));
        assert_eq!(Lang::from_code("ja-JP"), None);
    }

    #[test]
    fn localizes_common_server_errors() {
        let msg_de = localize_server_error(Lang::De, "La multi-acción no tiene pasos configurados");
        assert!(msg_de.contains("Multi-Aktion"));
        let msg_en = localize_server_error(Lang::En, "TikTok LIVE Studio no conectado");
        assert!(msg_en.contains("not open or connected"));
    }
}
