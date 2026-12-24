use serde::{Deserialize, Serialize};

fn default_grid_rows() -> u8 {
    5
}

fn default_grid_cols() -> u8 {
    4
}

fn default_span() -> u8 {
    1
}

fn default_macro_delay_ms() -> u64 {
    150
}

pub fn default_voicemeeter_dock_target() -> String {
    "STRIP0".to_string()
}

pub fn default_volume_bar_color() -> String {
    "#3B82F6".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CustomVolumeBar {
    pub id: String,
    /// "output" | "input" | "virtual_cable" | "app" | "mic"
    pub kind: String,
    /// MMDevice ID for output/input/virtual_cable, process/app name for app, "DEFAULT_MIC" for mic
    pub target: String,
    pub label: String,
    #[serde(default = "default_volume_bar_color")]
    pub color: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct MacroStep {
    pub action_type: String,
    pub action_value: String,
    #[serde(default = "default_macro_delay_ms")]
    pub delay_ms: u64,
}

fn default_widget_kind() -> String {
    "button".to_string()
}

fn default_dial_max() -> i32 {
    100
}

fn default_dial_step() -> i32 {
    5
}

fn default_dial_value() -> i32 {
    50
}

fn default_dial_unit() -> String {
    "%".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Button {
    pub id: String,
    pub profile_id: String,
    pub position: u8,
    pub label: String,
    #[serde(default)]
    pub icon_name: String,
    #[serde(default)]
    pub icon_tint: Option<String>,
    #[serde(default)]
    pub background_color: Option<String>,
    #[serde(default)]
    pub font_size: Option<u8>,
    pub action_type: String,
    pub action_value: String,
    #[serde(default)]
    pub is_pressed: bool,
    #[serde(default)]
    pub is_active_state: bool,
    #[serde(default)]
    pub require_confirmation: bool,
    #[serde(default)]
    pub is_push_to_talk: bool,
    #[serde(default)]
    pub long_press_action_type: Option<String>,
    #[serde(default)]
    pub long_press_action_value: Option<String>,
    #[serde(default)]
    pub double_tap_action_type: Option<String>,
    #[serde(default)]
    pub double_tap_action_value: Option<String>,
    #[serde(default)]
    pub toggle_state_enabled: bool,
    #[serde(default)]
    pub toggle_label: Option<String>,
    #[serde(default)]
    pub toggle_color: Option<String>,
    #[serde(default)]
    pub toggle_icon: Option<String>,
    #[serde(default)]
    pub toggle_action_value: Option<String>,
    #[serde(default = "default_span")]
    pub col_span: u8,
    #[serde(default = "default_span")]
    pub row_span: u8,
    #[serde(default)]
    pub live_widget: Option<String>,
    #[serde(default)]
    pub folder_auto_return_sec: u16,
    #[serde(default)]
    pub macro_steps: Vec<MacroStep>,
    // Rotary Dial Widget (100% backward compatible)
    #[serde(default = "default_widget_kind")]
    pub widget_kind: String,
    #[serde(default)]
    pub dial_min: i32,
    #[serde(default = "default_dial_max")]
    pub dial_max: i32,
    #[serde(default = "default_dial_step")]
    pub dial_step: i32,
    #[serde(default = "default_dial_value")]
    pub dial_value: i32,
    #[serde(default = "default_dial_unit")]
    pub dial_unit: String,
    #[serde(default)]
    pub dial_target: String,
    #[serde(default)]
    pub dial_press_action_type: Option<String>,
    #[serde(default)]
    pub dial_press_action_value: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Profile {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub auto_switch_process: Option<String>,
    #[serde(default)]
    pub auto_switch_button_ids: Vec<String>,
    #[serde(default)]
    pub is_default: bool,
    #[serde(default)]
    pub icon_name: String,
    #[serde(default)]
    pub background_color: String,
    #[serde(default = "default_grid_rows")]
    pub grid_rows: u8,
    #[serde(default = "default_grid_cols")]
    pub grid_cols: u8,
    #[serde(default)]
    pub show_pc_volume_dock: bool,
    #[serde(default)]
    pub show_spotify_volume_dock: bool,
    #[serde(default)]
    pub show_voicemeeter_volume_dock: bool,
    #[serde(default = "default_voicemeeter_dock_target")]
    pub voicemeeter_dock_target: String,
    #[serde(default)]
    pub pinned_row_enabled: bool,
    #[serde(default)]
    pub auto_return_seconds: u16,
    #[serde(default)]
    pub auto_return_profile_id: Option<String>,
    #[serde(default)]
    pub custom_volume_bars: Vec<CustomVolumeBar>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Workspace {
    pub client_uuid: String,
    pub version: u64,
    pub active_profile_id: String,
    #[serde(default = "default_grid_rows")]
    pub grid_rows: u8,
    #[serde(default = "default_grid_cols")]
    pub grid_cols: u8,
    pub profiles: Vec<Profile>,
    pub buttons: Vec<Button>,
}

impl Workspace {
    pub fn new_default(client_uuid: String) -> Self {
        let default_profile_id = format!("prof-default-{}", uuid::Uuid::new_v4());
        let default_profile = Profile {
            id: default_profile_id.clone(),
            name: "Default Profile".to_string(),
            auto_switch_process: None,
            auto_switch_button_ids: Vec::new(),
            is_default: true,
            icon_name: "home".to_string(),
            background_color: "#1E1E2E".to_string(),
            grid_rows: default_grid_rows(),
            grid_cols: default_grid_cols(),
            show_pc_volume_dock: false,
            show_spotify_volume_dock: false,
            show_voicemeeter_volume_dock: false,
            voicemeeter_dock_target: default_voicemeeter_dock_target(),
            pinned_row_enabled: false,
            auto_return_seconds: 0,
            auto_return_profile_id: None,
            custom_volume_bars: Vec::new(),
        };

        Self {
            client_uuid,
            version: 1,
            active_profile_id: default_profile_id,
            grid_rows: default_grid_rows(),
            grid_cols: default_grid_cols(),
            profiles: vec![default_profile],
            buttons: Vec::new(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn android_and_winui_workspace_json_deserializes_with_defaults() {
        let json = r##"{
            "client_uuid": "uuid-test",
            "version": 3,
            "active_profile_id": "prof-1",
            "grid_rows": 5,
            "grid_cols": 4,
            "profiles": [
                {
                    "id": "prof-1",
                    "name": "Nueva Página",
                    "is_default": true,
                    "icon_name": "apps",
                    "background_color": "#1E1E2E"
                }
            ],
            "buttons": [
                {
                    "id": "btn-prof-1-0",
                    "profile_id": "prof-1",
                    "position": 0,
                    "label": "Play",
                    "icon_name": "play",
                    "action_type": "MEDIA_CONTROL",
                    "action_value": "PLAY_PAUSE",
                    "background_color": "#9B59B6"
                }
            ]
        }"##;

        let ws: Workspace = serde_json::from_str(json).expect("Valid workspace JSON");
        assert_eq!(ws.client_uuid, "uuid-test");
        assert_eq!(ws.version, 3);
        assert_eq!(ws.profiles.len(), 1);
        assert_eq!(ws.profiles[0].grid_rows, 5);
        assert_eq!(ws.profiles[0].grid_cols, 4);
        assert!(!ws.profiles[0].show_pc_volume_dock);
        assert!(!ws.profiles[0].show_spotify_volume_dock);
        assert!(!ws.profiles[0].show_voicemeeter_volume_dock);
        assert_eq!(ws.profiles[0].voicemeeter_dock_target, "STRIP0");
        assert_eq!(ws.buttons.len(), 1);
        assert_eq!(ws.buttons[0].action_value, "PLAY_PAUSE");
        assert!(!ws.buttons[0].require_confirmation);
        assert!(!ws.buttons[0].is_push_to_talk);
        assert!(ws.buttons[0].macro_steps.is_empty());
    }

    #[test]
    fn pro_fields_and_volume_dock_flags_roundtrip() {
        let json = r##"{
            "client_uuid": "uuid-pro",
            "version": 5,
            "active_profile_id": "prof-1",
            "profiles": [
                {
                    "id": "prof-1",
                    "name": "Stream",
                    "show_pc_volume_dock": true,
                    "show_spotify_volume_dock": true,
                    "show_voicemeeter_volume_dock": true,
                    "voicemeeter_dock_target": "BUSA1",
                    "custom_volume_bars": [
                        {
                            "id": "bar-vc-1",
                            "kind": "virtual_cable",
                            "target": "{0.0.0.00000000}.{11111111}",
                            "label": "CABLE Input",
                            "color": "#A855F7"
                        },
                        {
                            "id": "bar-app-discord",
                            "kind": "app",
                            "target": "Discord",
                            "label": "Discord"
                        }
                    ]
                }
            ],
            "buttons": [
                {
                    "id": "btn-prof-1-2",
                    "profile_id": "prof-1",
                    "position": 2,
                    "label": "Go Live",
                    "action_type": "MULTI_ACTION",
                    "action_value": "",
                    "require_confirmation": true,
                    "is_push_to_talk": false,
                    "long_press_action_type": "MEDIA_CONTROL",
                    "long_press_action_value": "VOLUME_MUTE",
                    "macro_steps": [
                        {"action_type": "OBS_SCENE_SWITCH", "action_value": "Intro", "delay_ms": 250},
                        {"action_type": "TIKTOK_LIVE_STUDIO", "action_value": "TOGGLE_MIC", "delay_ms": 100}
                    ]
                }
            ]
        }"##;
        let ws: Workspace = serde_json::from_str(json).expect("Valid pro workspace JSON");
        assert!(ws.profiles[0].show_pc_volume_dock);
        assert!(ws.profiles[0].show_spotify_volume_dock);
        assert!(ws.profiles[0].show_voicemeeter_volume_dock);
        assert_eq!(ws.profiles[0].voicemeeter_dock_target, "BUSA1");
        assert_eq!(ws.profiles[0].custom_volume_bars.len(), 2);
        assert_eq!(ws.profiles[0].custom_volume_bars[0].kind, "virtual_cable");
        assert_eq!(ws.profiles[0].custom_volume_bars[0].color, "#A855F7");
        assert_eq!(ws.profiles[0].custom_volume_bars[1].color, "#3B82F6");
        assert!(ws.buttons[0].require_confirmation);
        assert_eq!(ws.buttons[0].long_press_action_type.as_deref(), Some("MEDIA_CONTROL"));
        assert_eq!(ws.buttons[0].macro_steps.len(), 2);
        assert_eq!(ws.buttons[0].macro_steps[0].delay_ms, 250);
    }

    #[test]
    fn custom_profile_grid_dimensions_roundtrip() {
        let json = r##"{
            "client_uuid": "WEB-DEVICE-MAIN",
            "version": 8,
            "active_profile_id": "prof-compact",
            "grid_rows": 4,
            "grid_cols": 5,
            "profiles": [
                {
                    "id": "prof-compact",
                    "name": "Atajos 3x3",
                    "grid_rows": 3,
                    "grid_cols": 3
                },
                {
                    "id": "prof-wide",
                    "name": "Estudio 5x6",
                    "grid_rows": 5,
                    "grid_cols": 6
                }
            ],
            "buttons": []
        }"##;
        let ws: Workspace = serde_json::from_str(json).expect("Valid custom grid workspace JSON");
        assert_eq!(ws.profiles[0].grid_rows, 3);
        assert_eq!(ws.profiles[0].grid_cols, 3);
        assert_eq!(ws.profiles[1].grid_rows, 5);
        assert_eq!(ws.profiles[1].grid_cols, 6);

        let reserialized = serde_json::to_string(&ws).expect("serialize");
        let reparsed: Workspace = serde_json::from_str(&reserialized).expect("reparse");
        assert_eq!(reparsed.profiles[0].grid_rows, 3);
        assert_eq!(reparsed.profiles[0].grid_cols, 3);
        assert_eq!(reparsed.profiles[1].grid_rows, 5);
        assert_eq!(reparsed.profiles[1].grid_cols, 6);
    }

    #[test]
    fn auto_switch_button_ids_defaults_and_roundtrips() {
        let json = r##"{
            "client_uuid": "uuid-btn-trigger",
            "version": 9,
            "active_profile_id": "prof-home",
            "profiles": [
                {
                    "id": "prof-home",
                    "name": "Inicio"
                },
                {
                    "id": "prof-stream",
                    "name": "Stream",
                    "auto_switch_button_ids": ["btn-prof-home-0", "btn-prof-home-4"]
                }
            ],
            "buttons": []
        }"##;
        let ws: Workspace = serde_json::from_str(json).expect("Valid auto_switch_button_ids JSON");
        assert!(ws.profiles[0].auto_switch_button_ids.is_empty());
        assert_eq!(
            ws.profiles[1].auto_switch_button_ids,
            vec!["btn-prof-home-0".to_string(), "btn-prof-home-4".to_string()]
        );

        let reserialized = serde_json::to_string(&ws).expect("serialize");
        let reparsed: Workspace = serde_json::from_str(&reserialized).expect("reparse");
        assert_eq!(reparsed.profiles[1].auto_switch_button_ids.len(), 2);
        assert_eq!(reparsed.profiles[1].auto_switch_button_ids[0], "btn-prof-home-0");
    }

    #[test]
    fn rotary_dial_fields_default_and_roundtrip() {
        let json = r##"{
            "client_uuid": "uuid-dial",
            "version": 10,
            "active_profile_id": "prof-1",
            "profiles": [
                { "id": "prof-1", "name": "Edición" }
            ],
            "buttons": [
                {
                    "id": "btn-prof-1-0",
                    "profile_id": "prof-1",
                    "position": 0,
                    "label": "Timeline",
                    "action_type": "NONE",
                    "action_value": "",
                    "widget_kind": "dial",
                    "dial_min": 0,
                    "dial_max": 100,
                    "dial_step": 5,
                    "dial_value": 40,
                    "dial_unit": "%",
                    "dial_target": "SCRUB"
                },
                {
                    "id": "btn-prof-1-1",
                    "profile_id": "prof-1",
                    "position": 1,
                    "label": "Normal",
                    "action_type": "HOTKEY",
                    "action_value": "CTRL+S"
                }
            ]
        }"##;
        let ws: Workspace = serde_json::from_str(json).expect("Valid dial workspace JSON");
        assert_eq!(ws.buttons[0].widget_kind, "dial");
        assert_eq!(ws.buttons[0].dial_target, "SCRUB");
        assert_eq!(ws.buttons[0].dial_value, 40);
        assert_eq!(ws.buttons[0].dial_step, 5);
        assert_eq!(ws.buttons[1].widget_kind, "button");
        assert_eq!(ws.buttons[1].dial_max, 100);
        assert_eq!(ws.buttons[1].dial_value, 50);
        assert_eq!(ws.buttons[1].dial_unit, "%");

        let reserialized = serde_json::to_string(&ws).expect("serialize");
        let reparsed: Workspace = serde_json::from_str(&reserialized).expect("reparse");
        assert_eq!(reparsed.buttons[0].widget_kind, "dial");
        assert_eq!(reparsed.buttons[0].dial_target, "SCRUB");
        assert_eq!(reparsed.buttons[0].dial_value, 40);
    }
}

