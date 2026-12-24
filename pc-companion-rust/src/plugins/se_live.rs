use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::{HashMap, HashSet};
use std::fs;
use std::path::PathBuf;
use std::sync::{OnceLock, RwLock};
use std::time::{Duration, Instant};
use tracing::info;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SeLiveSource {
    pub name: String,
    pub class: String,
    pub visible: bool,
    pub locked: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SeLiveScene {
    pub name: String,
    pub active: bool,
    pub sources: Vec<SeLiveSource>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SeLiveCanvas {
    pub id: String,
    pub name: String,
    pub scenes: Vec<SeLiveScene>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SeLiveMultistreamTarget {
    pub name: String,
    pub enabled: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct SeLiveSnapshot {
    pub detected: bool,
    pub canvases: Vec<SeLiveCanvas>,
    pub multistream_targets: Vec<SeLiveMultistreamTarget>,
    /// OBS Main scene name -> linked SE.Live scene names
    pub scene_links: HashMap<String, Vec<String>>,
}

#[derive(Debug, Clone, Default)]
struct OptimisticCache {
    /// canvas_name (lowercase) -> (scene_name, timestamp)
    active_scenes: HashMap<String, (String, Instant)>,
    /// "canvas|scene|source" (lowercase) -> (visible, timestamp)
    source_visibility: HashMap<String, (bool, Instant)>,
    /// target_name (lowercase) -> (enabled, timestamp)
    multistream_targets: HashMap<String, (bool, Instant)>,
    /// Last detected OBS main scene name (to detect scene-link changes)
    last_main_scene: String,
    /// Last UIA live poll cache to keep live_state polling fast (<10ms average)
    last_uia_poll: Option<(Instant, UiaLivePoll)>,
}

#[derive(Debug, Clone, Default)]
struct UiaLivePoll {
    /// canvas_name -> (scene_name, source_name, visible)
    visible_sources: Vec<(String, String, String, bool)>,
    multistream_targets: Vec<SeLiveMultistreamTarget>,
}

static CACHE: OnceLock<RwLock<OptimisticCache>> = OnceLock::new();

fn cache() -> &'static RwLock<OptimisticCache> {
    CACHE.get_or_init(|| RwLock::new(OptimisticCache::default()))
}

pub struct SeLivePlugin;

impl SeLivePlugin {
    /// Returns the base directory for StreamElements SE.Live multi-streaming configs.
    fn multistream_dir() -> Option<PathBuf> {
        let appdata = std::env::var("APPDATA").ok()?;
        let dir = PathBuf::from(appdata)
            .join("obs-studio")
            .join("plugin_config")
            .join("obs-streamelements-core")
            .join("scoped_config_storage")
            .join("streamelements_multi-streaming");
        if dir.exists() {
            Some(dir)
        } else {
            None
        }
    }

    pub fn is_installed() -> bool {
        if Self::multistream_dir().is_some() {
            return true;
        }
        if let Ok(appdata) = std::env::var("APPDATA") {
            let core_dir = PathBuf::from(appdata)
                .join("obs-studio")
                .join("plugin_config")
                .join("obs-streamelements-core");
            if core_dir.exists() {
                return true;
            }
        }
        false
    }

    /// Reads all custom SE.Live compositions (e.g. Vertical Canvas) from disk + live UIA state.
    pub fn discover() -> SeLiveSnapshot {
        let mut snap = Self::read_disk_config();

        #[cfg(windows)]
        {
            if let Some(uia) = win_uia::poll_live_uia(&snap.canvases) {
                snap.detected = snap.detected || !uia.multistream_targets.is_empty() || !uia.visible_sources.is_empty();
                // Merge live UIA visibility into discovered scenes
                for (canvas_name, scene_name, src_name, visible) in &uia.visible_sources {
                    if let Some(canvas) = snap
                        .canvases
                        .iter_mut()
                        .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                    {
                        if let Some(scene) = canvas
                            .scenes
                            .iter_mut()
                            .find(|s| s.name.eq_ignore_ascii_case(scene_name))
                        {
                            if let Some(src) = scene
                                .sources
                                .iter_mut()
                                .find(|sr| sr.name.eq_ignore_ascii_case(src_name))
                            {
                                src.visible = *visible;
                            } else {
                                scene.sources.push(SeLiveSource {
                                    name: src_name.clone(),
                                    class: "se_live".to_string(),
                                    visible: *visible,
                                    locked: false,
                                });
                            }
                        }
                    }
                }
                snap.multistream_targets = uia.multistream_targets.clone();
                if let Ok(mut guard) = cache().write() {
                    guard.last_uia_poll = Some((Instant::now(), uia));
                }
            }
        }

        // Apply recent optimistic active scene if set
        if let Ok(guard) = cache().read() {
            for canvas in &mut snap.canvases {
                let key = canvas.name.to_lowercase();
                if let Some((active_name, ts)) = guard.active_scenes.get(&key) {
                    if ts.elapsed() < Duration::from_secs(300) {
                        for scene in &mut canvas.scenes {
                            scene.active = scene.name.eq_ignore_ascii_case(active_name);
                        }
                    }
                }
            }
        }

        snap
    }

    pub fn read_disk_config() -> SeLiveSnapshot {
        let mut snap = SeLiveSnapshot {
            detected: Self::is_installed(),
            ..Default::default()
        };

        let Some(base_dir) = Self::multistream_dir() else {
            return snap;
        };

        // 1. Read compositions/*.json
        let comps_dir = base_dir.join("compositions");
        if let Ok(entries) = fs::read_dir(&comps_dir) {
            let mut paths: Vec<PathBuf> = entries
                .filter_map(|e| e.ok().map(|de| de.path()))
                .filter(|p| p.extension().and_then(|e| e.to_str()) == Some("json"))
                .collect();
            paths.sort();

            for path in paths {
                if let Ok(raw) = fs::read_to_string(&path) {
                    let clean = raw.trim_start_matches('\u{feff}').trim();
                    if let Ok(val) = serde_json::from_str::<Value>(clean) {
                        let is_native = val
                            .get("isObsNativeComposition")
                            .and_then(|v| v.as_bool())
                            .unwrap_or(false);
                        if is_native {
                            continue;
                        }
                        let id = val
                            .get("id")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim()
                            .to_string();
                        let name = val
                            .get("name")
                            .and_then(|v| v.as_str())
                            .unwrap_or("Vertical")
                            .trim()
                            .to_string();
                        if id.is_empty() && name.is_empty() {
                            continue;
                        }

                        let mut scenes = Vec::new();
                        if let Some(arr) = val.get("scenes").and_then(|v| v.as_array()) {
                            for s in arr {
                                let s_name = s
                                    .get("name")
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("")
                                    .trim()
                                    .to_string();
                                if s_name.is_empty() {
                                    continue;
                                }
                                let active = s
                                    .get("active")
                                    .and_then(|v| v.as_bool())
                                    .unwrap_or(false);
                                let mut sources = Vec::new();
                                if let Some(s_arr) = s.get("sources").and_then(|v| v.as_array()) {
                                    // Preserve top-to-bottom display order (highest order first in SE.Live)
                                    let mut ordered: Vec<(i64, SeLiveSource)> = Vec::new();
                                    for src in s_arr {
                                        let src_name = src
                                            .get("name")
                                            .and_then(|v| v.as_str())
                                            .unwrap_or("")
                                            .trim()
                                            .to_string();
                                        if src_name.is_empty() {
                                            continue;
                                        }
                                        let src_class = src
                                            .get("class")
                                            .and_then(|v| v.as_str())
                                            .unwrap_or("")
                                            .to_string();
                                        let visible = src
                                            .get("visible")
                                            .and_then(|v| v.as_bool())
                                            .unwrap_or(true);
                                        let locked = src
                                            .get("locked")
                                            .and_then(|v| v.as_bool())
                                            .unwrap_or(false);
                                        let order = src
                                            .get("order")
                                            .and_then(|v| v.as_i64())
                                            .unwrap_or(0);
                                        ordered.push((
                                            order,
                                            SeLiveSource {
                                                name: src_name,
                                                class: src_class,
                                                visible,
                                                locked,
                                            },
                                        ));
                                    }
                                    ordered.sort_by(|a, b| b.0.cmp(&a.0));
                                    for (_, src) in ordered {
                                        sources.push(src);
                                    }
                                }
                                scenes.push(SeLiveScene {
                                    name: s_name,
                                    active,
                                    sources,
                                });
                            }
                        }

                        if !scenes.is_empty() {
                            snap.detected = true;
                            snap.canvases.push(SeLiveCanvas { id, name, scenes });
                        }
                    }
                }
            }
        }

        // 2. Read scene-links.json
        let links_path = base_dir.join("scene-links.json");
        if let Ok(raw) = fs::read_to_string(&links_path) {
            let clean = raw.trim_start_matches('\u{feff}').trim();
            if let Ok(map) = serde_json::from_str::<HashMap<String, Vec<String>>>(clean) {
                snap.scene_links = map;
            }
        }

        snap
    }

    /// Returns a list of OBS action strings (`SELIVE_*`) for `obs_get_scenes` (Android & Web Deck).
    pub fn fetch_action_items() -> Vec<String> {
        let snap = Self::discover();
        if !snap.detected {
            return Vec::new();
        }
        let mut items = Vec::new();
        for canvas in &snap.canvases {
            for scene in &canvas.scenes {
                items.push(format!("SELIVE_SCENE:{}|{}", canvas.name, scene.name));
            }
            for scene in &canvas.scenes {
                for src in &scene.sources {
                    items.push(format!(
                        "SELIVE_SOURCE_TOGGLE:{}|{}|{}",
                        canvas.name, scene.name, src.name
                    ));
                }
            }
            items.push(format!("SELIVE_RECORD:{}", canvas.name));
            items.push(format!("SELIVE_REPLAY:{}", canvas.name));
        }
        for target in &snap.multistream_targets {
            items.push(format!("SELIVE_MULTISTREAM_TOGGLE:{}", target.name));
        }
        items.push("SELIVE_MUTE_ALERTS".to_string());
        items.push("SELIVE_SKIP_ALERT".to_string());
        items.push("SELIVE_RELOAD_OVERLAYS".to_string());
        items
    }

    /// Returns whether `action_value` is a StreamElements SE.Live command.
    pub fn is_se_live_action(action_value: &str) -> bool {
        let upper = action_value.trim().to_uppercase();
        upper.starts_with("SELIVE_")
    }

    /// Executes an SE.Live UIA action (scene switch, source toggle/lock, vertical record/replay, multistream toggle).
    /// Note: Alert hotkeys (`SELIVE_MUTE_ALERTS`, `SELIVE_SKIP_ALERT`, `SELIVE_RELOAD_OVERLAYS`, `SELIVE_EMPTY_CUP`)
    /// are handled directly via OBS WebSocket `TriggerHotkeyByName` in `ObsWebsocketPlugin`.
    pub fn execute_uia_action(action_value: &str) -> Result<String, String> {
        let val = action_value.trim();
        let disk = Self::read_disk_config();

        if let Some(rest) = strip_prefix_ci(val, "SELIVE_SCENE:") {
            let (canvas_name, scene_name) = rest
                .split_once('|')
                .ok_or_else(|| format!("Formato inválido en '{val}'. Usa SELIVE_SCENE:Lienzo|Escena"))?;
            let canvas_name = canvas_name.trim();
            let scene_name = scene_name.trim();
            let comp_id = disk
                .canvases
                .iter()
                .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                .map(|c| c.id.as_str());

            #[cfg(windows)]
            {
                win_uia::switch_canvas_scene(canvas_name, comp_id, scene_name)?;
            }
            #[cfg(not(windows))]
            {
                let _ = comp_id;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            }

            if let Ok(mut guard) = cache().write() {
                guard
                    .active_scenes
                    .insert(canvas_name.to_lowercase(), (scene_name.to_string(), Instant::now()));
                guard.last_uia_poll = None;
            }
            info!("SE.Live: Escena cambiada a '{scene_name}' en lienzo '{canvas_name}'");
            return Ok(format!("Escena SE.Live '{scene_name}' activada ({canvas_name})"));
        }

        if let Some(rest) = strip_prefix_ci(val, "SELIVE_SOURCE_TOGGLE:") {
            let parts: Vec<&str> = rest.splitn(3, '|').collect();
            if parts.len() != 3 {
                return Err(format!(
                    "Formato inválido en '{val}'. Usa SELIVE_SOURCE_TOGGLE:Lienzo|Escena|Fuente"
                ));
            }
            let (canvas_name, scene_name, source_name) =
                (parts[0].trim(), parts[1].trim(), parts[2].trim());
            let comp_id = disk
                .canvases
                .iter()
                .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                .map(|c| c.id.as_str());

            #[cfg(windows)]
            let new_visible =
                win_uia::toggle_canvas_source(canvas_name, comp_id, scene_name, source_name, false)?;
            #[cfg(not(windows))]
            let new_visible = {
                let _ = comp_id;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            };

            if let Ok(mut guard) = cache().write() {
                let key = format!(
                    "{}|{}|{}",
                    canvas_name.to_lowercase(),
                    scene_name.to_lowercase(),
                    source_name.to_lowercase()
                );
                guard.source_visibility.insert(key, (new_visible, Instant::now()));
                guard.last_uia_poll = None;
            }
            info!(
                "SE.Live: Fuente '{source_name}' en '{canvas_name}/{scene_name}' -> visible={new_visible}"
            );
            return Ok(format!(
                "Fuente '{source_name}' {} ({canvas_name})",
                if new_visible { "mostrada" } else { "ocultada" }
            ));
        }

        if let Some(rest) = strip_prefix_ci(val, "SELIVE_SOURCE_LOCK:") {
            let parts: Vec<&str> = rest.splitn(3, '|').collect();
            if parts.len() != 3 {
                return Err(format!(
                    "Formato inválido en '{val}'. Usa SELIVE_SOURCE_LOCK:Lienzo|Escena|Fuente"
                ));
            }
            let (canvas_name, scene_name, source_name) =
                (parts[0].trim(), parts[1].trim(), parts[2].trim());
            let comp_id = disk
                .canvases
                .iter()
                .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                .map(|c| c.id.as_str());

            #[cfg(windows)]
            let locked =
                win_uia::toggle_canvas_source(canvas_name, comp_id, scene_name, source_name, true)?;
            #[cfg(not(windows))]
            let locked = {
                let _ = comp_id;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            };

            return Ok(format!(
                "Fuente '{source_name}' {} ({canvas_name})",
                if locked { "bloqueada" } else { "desbloqueada" }
            ));
        }

        if let Some(canvas_name) = strip_prefix_ci(val, "SELIVE_RECORD:") {
            let canvas_name = canvas_name.trim();
            let comp_id = disk
                .canvases
                .iter()
                .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                .map(|c| c.id.as_str());
            #[cfg(windows)]
            {
                win_uia::invoke_canvas_footer_button(canvas_name, comp_id, true)?;
            }
            #[cfg(not(windows))]
            {
                let _ = comp_id;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            }
            return Ok(format!("Grabación alternada en lienzo '{canvas_name}'"));
        }

        if let Some(canvas_name) = strip_prefix_ci(val, "SELIVE_REPLAY:") {
            let canvas_name = canvas_name.trim();
            let comp_id = disk
                .canvases
                .iter()
                .find(|c| c.name.eq_ignore_ascii_case(canvas_name))
                .map(|c| c.id.as_str());
            #[cfg(windows)]
            {
                win_uia::invoke_canvas_footer_button(canvas_name, comp_id, false)?;
            }
            #[cfg(not(windows))]
            {
                let _ = comp_id;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            }
            return Ok(format!("Replay/Clip disparado en lienzo '{canvas_name}'"));
        }

        if let Some(target_name) = strip_prefix_ci(val, "SELIVE_MULTISTREAM_TOGGLE:") {
            let target_name = target_name.trim();
            #[cfg(windows)]
            let enabled = win_uia::toggle_multistream_target(target_name)?;
            #[cfg(not(windows))]
            let enabled = {
                let _ = target_name;
                return Err("SE.Live UIA solo está disponible en Windows".to_string());
            };
            if let Ok(mut guard) = cache().write() {
                guard
                    .multistream_targets
                    .insert(target_name.to_lowercase(), (enabled, Instant::now()));
                guard.last_uia_poll = None;
            }
            return Ok(format!(
                "Destino '{target_name}' {}",
                if enabled { "activado" } else { "desactivado" }
            ));
        }

        Err(format!("Acción SE.Live no reconocida: {val}"))
    }

    /// Fallback: if a legacy `SOURCE_TOGGLE:<scene>|<source>` fails in OBS Main canvas,
    /// check if `<source>` exists in any SE.Live custom canvas and toggle it there!
    pub fn try_toggle_source_fallback(source_name: &str) -> Result<String, String> {
        let snap = Self::read_disk_config();
        let active_map = cache()
            .read()
            .ok()
            .map(|g| {
                g.active_scenes
                    .iter()
                    .map(|(k, (v, _))| (k.clone(), v.clone()))
                    .collect::<HashMap<String, String>>()
            })
            .unwrap_or_default();

        // Prefer the currently active scene of a canvas first
        for canvas in &snap.canvases {
            let preferred_scene = active_map
                .get(&canvas.name.to_lowercase())
                .cloned()
                .or_else(|| canvas.scenes.iter().find(|s| s.active).map(|s| s.name.clone()));

            if let Some(ref pref) = preferred_scene {
                if let Some(scene) = canvas.scenes.iter().find(|s| s.name.eq_ignore_ascii_case(pref)) {
                    if scene.sources.iter().any(|sr| sr.name.eq_ignore_ascii_case(source_name)) {
                        return Self::execute_uia_action(&format!(
                            "SELIVE_SOURCE_TOGGLE:{}|{}|{}",
                            canvas.name, scene.name, source_name
                        ));
                    }
                }
            }
            for scene in &canvas.scenes {
                if scene.sources.iter().any(|sr| sr.name.eq_ignore_ascii_case(source_name)) {
                    return Self::execute_uia_action(&format!(
                        "SELIVE_SOURCE_TOGGLE:{}|{}|{}",
                        canvas.name, scene.name, source_name
                    ));
                }
            }
        }
        Err(format!("Fuente '{source_name}' no encontrada en SE.Live"))
    }

    /// Returns unique probe sources per (canvas_name, scene_name) so ObsWebsocketPlugin can
    /// query `GetSourceActive` via OBS WebSocket to detect manual vertical scene changes!
    pub fn get_scene_probe_sources() -> (SeLiveSnapshot, Vec<(String, String, String)>) {
        let snap = Self::read_disk_config();
        let mut probes = Vec::new();
        for canvas in &snap.canvases {
            // Count how many scenes each source appears in within this canvas
            let mut counts: HashMap<String, usize> = HashMap::new();
            for scene in &canvas.scenes {
                let mut seen = HashSet::new();
                for src in &scene.sources {
                    let key = src.name.to_lowercase();
                    if seen.insert(key.clone()) {
                        *counts.entry(key).or_insert(0) += 1;
                    }
                }
            }
            for scene in &canvas.scenes {
                // Pick the first visible source unique to this scene
                if let Some(unique_src) = scene
                    .sources
                    .iter()
                    .find(|s| counts.get(&s.name.to_lowercase()).copied().unwrap_or(0) == 1)
                {
                    probes.push((canvas.name.clone(), scene.name.clone(), unique_src.name.clone()));
                }
            }
        }
        (snap, probes)
    }

    /// Builds live tally maps (`canvas_scenes`, `source_visibility`, `multistream_targets`)
    /// combining disk config, `scene-links.json`, live `GetSourceActive` probe results,
    /// throttled UIA polling (~1.5s), and instant optimistic cache!
    pub fn collect_live_maps(
        main_scene: &str,
        obs_active_probes: &HashMap<(String, String), bool>,
    ) -> (
        bool,
        HashMap<String, String>,
        HashMap<String, bool>,
        HashMap<String, bool>,
    ) {
        let snap = Self::read_disk_config();
        if !snap.detected {
            return (false, HashMap::new(), HashMap::new(), HashMap::new());
        }

        let mut canvas_scenes: HashMap<String, String> = HashMap::new();
        let mut source_visibility: HashMap<String, bool> = HashMap::new();
        let mut multistream_targets: HashMap<String, bool> = HashMap::new();

        // Update linked vertical scene if OBS main scene changed
        if !main_scene.is_empty() {
            if let Ok(mut guard) = cache().write() {
                if !guard.last_main_scene.is_empty()
                    && !guard.last_main_scene.eq_ignore_ascii_case(main_scene)
                {
                    if let Some(linked_list) = snap
                        .scene_links
                        .iter()
                        .find(|(k, _)| k.eq_ignore_ascii_case(main_scene))
                        .map(|(_, v)| v)
                    {
                        for canvas in &snap.canvases {
                            if let Some(matched) = canvas
                                .scenes
                                .iter()
                                .find(|sc| linked_list.iter().any(|l| l.eq_ignore_ascii_case(&sc.name)))
                            {
                                guard.active_scenes.insert(
                                    canvas.name.to_lowercase(),
                                    (matched.name.clone(), Instant::now()),
                                );
                            }
                        }
                    }
                }
                guard.last_main_scene = main_scene.to_string();
            }
        }

        // Throttled UIA live poll (every 3500ms max) for live visibility & multistream switches
        let mut uia_poll = UiaLivePoll::default();
        #[cfg(windows)]
        {
            let cached = cache().read().ok().and_then(|g| {
                g.last_uia_poll
                    .as_ref()
                    .filter(|(ts, _)| ts.elapsed() < Duration::from_millis(3500))
                    .map(|(_, data)| data.clone())
            });
            if let Some(data) = cached {
                uia_poll = data;
            } else if let Some(fresh) = win_uia::poll_live_uia(&snap.canvases) {
                uia_poll = fresh.clone();
                if let Ok(mut guard) = cache().write() {
                    guard.last_uia_poll = Some((Instant::now(), fresh));
                }
            }
        }

        // Populate initial visibility from disk
        for canvas in &snap.canvases {
            for scene in &canvas.scenes {
                for src in &scene.sources {
                    source_visibility.insert(
                        format!("{}|{}|{}", canvas.name, scene.name, src.name),
                        src.visible,
                    );
                }
            }
        }

        // Overlay live UIA visibility (overrides stale disk JSON!)
        for (canvas_name, scene_name, src_name, visible) in &uia_poll.visible_sources {
            source_visibility.insert(
                format!("{canvas_name}|{scene_name}|{src_name}"),
                *visible,
            );
        }

        // Populate multistream targets
        for t in &uia_poll.multistream_targets {
            multistream_targets.insert(t.name.clone(), t.enabled);
        }

        // Determine active scene per canvas:
        // Priority:
        // 1) Recent optimistic switch (< 4s) for zero-lag tactile feedback
        // 2) Live OBS `GetSourceActive` probe showing videoShowing == true on a unique source
        // 3) Cached optimistic scene (< 300s)
        // 4) Disk JSON `active == true`
        let opt_snapshot = cache().read().ok().map(|g| g.clone()).unwrap_or_default();

        for canvas in &snap.canvases {
            let key = canvas.name.to_lowercase();
            let recent_opt = opt_snapshot
                .active_scenes
                .get(&key)
                .filter(|(_, ts)| ts.elapsed() < Duration::from_secs(4))
                .map(|(name, _)| name.clone());

            let probe_active = canvas.scenes.iter().find_map(|sc| {
                let showing = obs_active_probes
                    .get(&(canvas.name.clone(), sc.name.clone()))
                    .copied()
                    .unwrap_or(false);
                if showing {
                    Some(sc.name.clone())
                } else {
                    None
                }
            });

            let active_scene = recent_opt
                .or(probe_active)
                .or_else(|| {
                    opt_snapshot
                        .active_scenes
                        .get(&key)
                        .map(|(name, _)| name.clone())
                })
                .or_else(|| {
                    canvas
                        .scenes
                        .iter()
                        .find(|s| s.active)
                        .map(|s| s.name.clone())
                })
                .or_else(|| canvas.scenes.first().map(|s| s.name.clone()));

            if let Some(scene_name) = active_scene {
                canvas_scenes.insert(canvas.name.clone(), scene_name);
            }
        }

        // Overlay very recent optimistic source toggles (< 3s)
        for (k, (vis, ts)) in &opt_snapshot.source_visibility {
            if ts.elapsed() < Duration::from_secs(3) {
                if let Some((existing_key, _)) = source_visibility
                    .iter()
                    .find(|(sk, _)| sk.to_lowercase() == *k)
                    .map(|(sk, v)| (sk.clone(), *v))
                {
                    source_visibility.insert(existing_key, *vis);
                }
            }
        }

        // Overlay very recent optimistic multistream toggles (< 3s)
        for (k, (en, ts)) in &opt_snapshot.multistream_targets {
            if ts.elapsed() < Duration::from_secs(3) {
                if let Some((existing_key, _)) = multistream_targets
                    .iter()
                    .find(|(tk, _)| tk.to_lowercase() == *k)
                    .map(|(tk, v)| (tk.clone(), *v))
                {
                    multistream_targets.insert(existing_key, *en);
                }
            }
        }

        (true, canvas_scenes, source_visibility, multistream_targets)
    }
}

fn strip_prefix_ci<'a>(s: &'a str, prefix: &str) -> Option<&'a str> {
    if s.len() >= prefix.len() && s[..prefix.len()].eq_ignore_ascii_case(prefix) {
        Some(&s[prefix.len()..])
    } else {
        None
    }
}

#[cfg(windows)]
mod win_uia {
    use super::{SeLiveCanvas, SeLiveMultistreamTarget, UiaLivePoll};
    use std::ffi::c_void;
    use std::thread;
    use std::time::Duration;
    use tracing::warn;

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct Guid {
        data1: u32,
        data2: u16,
        data3: u16,
        data4: [u8; 8],
    }

    #[repr(C)]
    #[derive(Clone, Copy, Default)]
    struct Rect {
        left: i32,
        top: i32,
        right: i32,
        bottom: i32,
    }

    const COINIT_APARTMENTTHREADED: u32 = 0x2;
    const COINIT_MULTITHREADED: u32 = 0x0;
    const CLSCTX_INPROC_SERVER: u32 = 0x1;
    const TREESCOPE_CHILDREN: i32 = 2;
    const TREESCOPE_DESCENDANTS: i32 = 4;

    const UIA_INVOKE_PATTERN_ID: i32 = 10000;
    const UIA_EXPAND_COLLAPSE_PATTERN_ID: i32 = 10005;
    const UIA_TOGGLE_PATTERN_ID: i32 = 10015;

    const UIA_BUTTON_CONTROL_TYPE_ID: i32 = 50000;
    const UIA_LIST_ITEM_CONTROL_TYPE_ID: i32 = 50007;
    const UIA_TEXT_CONTROL_TYPE_ID: i32 = 50020;
    const UIA_GROUP_CONTROL_TYPE_ID: i32 = 50026;

    const EXPAND_COLLAPSE_STATE_COLLAPSED: i32 = 0;

    // Verified directly from Windows SDK 10.0.26100.0 UIAutomationClient.h
    const CLSID_CUIAUTOMATION: Guid = Guid {
        data1: 0xff48dba4,
        data2: 0x60ef,
        data3: 0x4201,
        data4: [0xaa, 0x87, 0x54, 0x10, 0x3e, 0xef, 0x59, 0x4e],
    };
    const IID_IUIAUTOMATION: Guid = Guid {
        data1: 0x30cbe57d,
        data2: 0xd9d0,
        data3: 0x452a,
        data4: [0xab, 0x13, 0x7a, 0xc5, 0xac, 0x48, 0x25, 0xee],
    };
    const IID_INVOKE_PATTERN: Guid = Guid {
        data1: 0xfb377fbe,
        data2: 0x8ea6,
        data3: 0x46d5,
        data4: [0x9c, 0x73, 0x64, 0x99, 0x64, 0x2d, 0x30, 0x59],
    };
    const IID_EXPAND_COLLAPSE_PATTERN: Guid = Guid {
        data1: 0x619be086,
        data2: 0x1f4e,
        data3: 0x4ee4,
        data4: [0xba, 0xfa, 0x21, 0x01, 0x28, 0x73, 0x87, 0x30],
    };
    const IID_TOGGLE_PATTERN: Guid = Guid {
        data1: 0x94cf8058,
        data2: 0x9b8d,
        data3: 0x4ab9,
        data4: [0x8b, 0xfd, 0x4c, 0xd0, 0xa3, 0x3c, 0x8c, 0x70],
    };

    #[link(name = "ole32")]
    extern "system" {
        fn CoInitializeEx(pvReserved: *mut c_void, dwCoInit: u32) -> i32;
        fn CoUninitialize();
        fn CoCreateInstance(
            rclsid: *const Guid,
            pUnkOuter: *mut c_void,
            dwClsContext: u32,
            riid: *const Guid,
            ppv: *mut *mut c_void,
        ) -> i32;
    }

    #[link(name = "oleaut32")]
    extern "system" {
        fn SysFreeString(bstr: *mut u16);
        fn SysStringLen(bstr: *mut u16) -> u32;
    }

    #[link(name = "user32")]
    extern "system" {
        fn EnumWindows(
            lpEnumFunc: unsafe extern "system" fn(isize, isize) -> i32,
            lParam: isize,
        ) -> i32;
        fn GetWindowThreadProcessId(hWnd: isize, lpdwProcessId: *mut u32) -> u32;
        fn IsWindowVisible(hWnd: isize) -> i32;
        fn GetWindowTextW(hWnd: isize, lpString: *mut u16, nMaxCount: i32) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn OpenProcess(dwDesiredAccess: u32, bInheritHandle: i32, dwProcessId: u32) -> isize;
        fn CloseHandle(hObject: isize) -> i32;
        fn QueryFullProcessImageNameW(
            hProcess: isize,
            dwFlags: u32,
            lpExeName: *mut u16,
            lpdwSize: *mut u32,
        ) -> i32;
    }

    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;

    struct ComPtr(*mut c_void);

    impl ComPtr {
        fn is_null(&self) -> bool {
            self.0.is_null()
        }
    }

    impl Drop for ComPtr {
        fn drop(&mut self) {
            if !self.0.is_null() {
                unsafe {
                    let vtbl = *(self.0 as *mut *mut usize);
                    let release: unsafe extern "system" fn(*mut c_void) -> u32 =
                        std::mem::transmute(*vtbl.add(2));
                    release(self.0);
                }
                self.0 = std::ptr::null_mut();
            }
        }
    }

    struct ComGuard(bool);
    impl ComGuard {
        fn init() -> Self {
            unsafe {
                let hr = CoInitializeEx(std::ptr::null_mut(), COINIT_MULTITHREADED);
                if hr >= 0 {
                    return Self(true);
                }
                let hr2 = CoInitializeEx(std::ptr::null_mut(), COINIT_APARTMENTTHREADED);
                Self(hr2 >= 0)
            }
        }
    }
    impl Drop for ComGuard {
        fn drop(&mut self) {
            if self.0 {
                unsafe { CoUninitialize() };
            }
        }
    }

    unsafe fn bstr_to_string(bstr: *mut u16) -> String {
        if bstr.is_null() {
            return String::new();
        }
        let len = SysStringLen(bstr) as usize;
        let slice = std::slice::from_raw_parts(bstr, len);
        let s = String::from_utf16_lossy(slice);
        SysFreeString(bstr);
        s
    }

    fn process_is_obs(pid: u32) -> bool {
        unsafe {
            let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if h == 0 {
                return false;
            }
            let mut buf = [0u16; 512];
            let mut size = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(h, 0, buf.as_mut_ptr(), &mut size);
            CloseHandle(h);
            if ok == 0 || size == 0 {
                return false;
            }
            let path = String::from_utf16_lossy(&buf[..size as usize]).to_lowercase();
            path.ends_with("\\obs64.exe") || path.ends_with("\\obs32.exe")
        }
    }

    fn find_obs_main_hwnd() -> Option<isize> {
        struct Search {
            best_hwnd: isize,
            fallback_hwnd: isize,
        }
        unsafe extern "system" fn cb(hwnd: isize, lparam: isize) -> i32 {
            let ctx = &mut *(lparam as *mut Search);
            if IsWindowVisible(hwnd) == 0 {
                return 1;
            }
            let mut pid = 0u32;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid == 0 || !process_is_obs(pid) {
                return 1;
            }
            let mut title_buf = [0u16; 256];
            let len = GetWindowTextW(hwnd, title_buf.as_mut_ptr(), title_buf.len() as i32);
            let title = if len > 0 {
                String::from_utf16_lossy(&title_buf[..len as usize])
            } else {
                String::new()
            };
            if title.starts_with("OBS ") || title.contains("OBS Studio") {
                ctx.best_hwnd = hwnd;
                return 0;
            }
            if ctx.fallback_hwnd == 0 && !title.is_empty() {
                ctx.fallback_hwnd = hwnd;
            }
            1
        }
        let mut search = Search {
            best_hwnd: 0,
            fallback_hwnd: 0,
        };
        unsafe {
            EnumWindows(cb, &mut search as *mut Search as isize);
        }
        if search.best_hwnd != 0 {
            Some(search.best_hwnd)
        } else if search.fallback_hwnd != 0 {
            Some(search.fallback_hwnd)
        } else {
            None
        }
    }

    struct UiaCtx {
        _com: ComGuard,
        uia: ComPtr,
        true_cond: ComPtr,
        raw_walker: ComPtr,
        obs_root: ComPtr,
    }

    impl UiaCtx {
        fn open_obs() -> Result<Self, String> {
            let hwnd = find_obs_main_hwnd()
                .ok_or_else(|| "OBS Studio no está abierto o visible".to_string())?;
            let com = ComGuard::init();
            unsafe {
                let mut uia_raw: *mut c_void = std::ptr::null_mut();
                let hr = CoCreateInstance(
                    &CLSID_CUIAUTOMATION,
                    std::ptr::null_mut(),
                    CLSCTX_INPROC_SERVER,
                    &IID_IUIAUTOMATION,
                    &mut uia_raw,
                );
                if hr < 0 || uia_raw.is_null() {
                    return Err(format!("No se pudo inicializar UIAutomation (0x{:08x})", hr as u32));
                }
                let uia = ComPtr(uia_raw);
                let uia_vtbl = *(uia.0 as *mut *mut usize);

                // [6] ElementFromHandle
                let elem_from_hwnd: unsafe extern "system" fn(
                    *mut c_void,
                    isize,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*uia_vtbl.add(6));
                let mut root_raw: *mut c_void = std::ptr::null_mut();
                if elem_from_hwnd(uia.0, hwnd, &mut root_raw) < 0 || root_raw.is_null() {
                    return Err("No se pudo adjuntar UIA a la ventana de OBS".to_string());
                }
                let obs_root = ComPtr(root_raw);

                // [21] CreateTrueCondition
                let create_true: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*uia_vtbl.add(21));
                let mut cond_raw: *mut c_void = std::ptr::null_mut();
                if create_true(uia.0, &mut cond_raw) < 0 || cond_raw.is_null() {
                    return Err("Error creando TrueCondition UIA".to_string());
                }
                let true_cond = ComPtr(cond_raw);

                // [16] get_RawViewWalker
                let get_walker: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*uia_vtbl.add(16));
                let mut walker_raw: *mut c_void = std::ptr::null_mut();
                if get_walker(uia.0, &mut walker_raw) < 0 || walker_raw.is_null() {
                    return Err("Error obteniendo RawViewWalker UIA".to_string());
                }
                let raw_walker = ComPtr(walker_raw);

                Ok(Self {
                    _com: com,
                    uia,
                    true_cond,
                    raw_walker,
                    obs_root,
                })
            }
        }

        fn find_by_scope(&self, parent: &ComPtr, scope: i32) -> Vec<ComPtr> {
            let mut out = Vec::new();
            unsafe {
                let vtbl = *(parent.0 as *mut *mut usize);
                // [6] FindAll
                let find_all: unsafe extern "system" fn(
                    *mut c_void,
                    i32,
                    *mut c_void,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*vtbl.add(6));
                let mut arr_raw: *mut c_void = std::ptr::null_mut();
                if find_all(parent.0, scope, self.true_cond.0, &mut arr_raw) < 0
                    || arr_raw.is_null()
                {
                    return out;
                }
                let arr = ComPtr(arr_raw);
                let arr_vtbl = *(arr.0 as *mut *mut usize);
                // [3] get_Length
                let get_len: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                    std::mem::transmute(*arr_vtbl.add(3));
                // [4] GetElement
                let get_elem: unsafe extern "system" fn(
                    *mut c_void,
                    i32,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*arr_vtbl.add(4));
                let mut len = 0i32;
                if get_len(arr.0, &mut len) < 0 || len <= 0 {
                    return out;
                }
                out.reserve(len as usize);
                for i in 0..len {
                    let mut el_raw: *mut c_void = std::ptr::null_mut();
                    if get_elem(arr.0, i, &mut el_raw) >= 0 && !el_raw.is_null() {
                        out.push(ComPtr(el_raw));
                    }
                }
            }
            out
        }

        fn find_all_descendants(&self, parent: &ComPtr) -> Vec<ComPtr> {
            self.find_by_scope(parent, TREESCOPE_DESCENDANTS)
        }

        fn raw_children(&self, parent: &ComPtr) -> Vec<ComPtr> {
            let mut out = Vec::new();
            unsafe {
                let w_vtbl = *(self.raw_walker.0 as *mut *mut usize);
                // [4] GetFirstChildElement
                let first_child: unsafe extern "system" fn(
                    *mut c_void,
                    *mut c_void,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*w_vtbl.add(4));
                // [6] GetNextSiblingElement
                let next_sib: unsafe extern "system" fn(
                    *mut c_void,
                    *mut c_void,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*w_vtbl.add(6));

                let mut cur_raw: *mut c_void = std::ptr::null_mut();
                if first_child(self.raw_walker.0, parent.0, &mut cur_raw) < 0 || cur_raw.is_null() {
                    return out;
                }
                while !cur_raw.is_null() {
                    let cur = ComPtr(cur_raw);
                    let mut next_raw: *mut c_void = std::ptr::null_mut();
                    let _ = next_sib(self.raw_walker.0, cur.0, &mut next_raw);
                    out.push(cur);
                    cur_raw = next_raw;
                }
            }
            out
        }

        fn find_dock(&self, expected_aid_sub: Option<&str>, expected_name: &str) -> Option<ComPtr> {
            // Fast path: QDockWidgets are direct children of OBSBasic (~15 elements vs 500+ descendants!)
            for scope in [TREESCOPE_CHILDREN, TREESCOPE_DESCENDANTS] {
                let candidates = self.find_by_scope(&self.obs_root, scope);
                for el in candidates {
                    let cls = elem_class_name(&el);
                    if cls != "QDockWidget" {
                        continue;
                    }
                    let aid = elem_automation_id(&el);
                    let name = elem_name(&el);
                    if let Some(sub) = expected_aid_sub {
                        if !sub.is_empty() && aid.to_lowercase().contains(&sub.to_lowercase()) {
                            return Some(el);
                        }
                    }
                    if name.eq_ignore_ascii_case(expected_name)
                        || name.to_lowercase().contains(&expected_name.to_lowercase())
                    {
                        return Some(el);
                    }
                }
            }
            None
        }

        fn find_canvas_dock(&self, canvas_name: &str, comp_id: Option<&str>) -> Option<ComPtr> {
            let aid_hint = comp_id
                .filter(|id| !id.is_empty())
                .map(|id| format!("streamelements_selive_multistreaming_canvas_{id}"));
            let title_hint = format!("{canvas_name} - StreamElements Canvas");
            self.find_dock(aid_hint.as_deref(), &title_hint)
        }
    }

    fn elem_control_type(el: &ComPtr) -> i32 {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let f: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*vtbl.add(21));
            let mut val = 0i32;
            if f(el.0, &mut val) >= 0 { val } else { 0 }
        }
    }

    fn elem_name(el: &ComPtr) -> String {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let f: unsafe extern "system" fn(*mut c_void, *mut *mut u16) -> i32 =
                std::mem::transmute(*vtbl.add(23));
            let mut bstr: *mut u16 = std::ptr::null_mut();
            if f(el.0, &mut bstr) >= 0 {
                bstr_to_string(bstr)
            } else {
                String::new()
            }
        }
    }

    fn elem_automation_id(el: &ComPtr) -> String {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let f: unsafe extern "system" fn(*mut c_void, *mut *mut u16) -> i32 =
                std::mem::transmute(*vtbl.add(29));
            let mut bstr: *mut u16 = std::ptr::null_mut();
            if f(el.0, &mut bstr) >= 0 {
                bstr_to_string(bstr)
            } else {
                String::new()
            }
        }
    }

    fn elem_class_name(el: &ComPtr) -> String {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let f: unsafe extern "system" fn(*mut c_void, *mut *mut u16) -> i32 =
                std::mem::transmute(*vtbl.add(30));
            let mut bstr: *mut u16 = std::ptr::null_mut();
            if f(el.0, &mut bstr) >= 0 {
                bstr_to_string(bstr)
            } else {
                String::new()
            }
        }
    }

    fn elem_rect(el: &ComPtr) -> Rect {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let f: unsafe extern "system" fn(*mut c_void, *mut Rect) -> i32 =
                std::mem::transmute(*vtbl.add(43));
            let mut r = Rect::default();
            let _ = f(el.0, &mut r);
            r
        }
    }

    fn elem_invoke(el: &ComPtr) -> Result<(), String> {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            // [14] GetCurrentPatternAs
            let get_pat: unsafe extern "system" fn(
                *mut c_void,
                i32,
                *const Guid,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*vtbl.add(14));
            let mut pat_raw: *mut c_void = std::ptr::null_mut();
            let hr = get_pat(el.0, UIA_INVOKE_PATTERN_ID, &IID_INVOKE_PATTERN, &mut pat_raw);
            if hr < 0 || pat_raw.is_null() {
                return Err("El elemento SE.Live no soporta InvokePattern".to_string());
            }
            let pat = ComPtr(pat_raw);
            let p_vtbl = *(pat.0 as *mut *mut usize);
            let invoke: unsafe extern "system" fn(*mut c_void) -> i32 =
                std::mem::transmute(*p_vtbl.add(3));
            let ihr = invoke(pat.0);
            if ihr < 0 {
                return Err(format!("Invoke falló (0x{:08x})", ihr as u32));
            }
            Ok(())
        }
    }

    fn elem_toggle_state(el: &ComPtr) -> Option<bool> {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let get_pat: unsafe extern "system" fn(
                *mut c_void,
                i32,
                *const Guid,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*vtbl.add(14));
            let mut pat_raw: *mut c_void = std::ptr::null_mut();
            if get_pat(el.0, UIA_TOGGLE_PATTERN_ID, &IID_TOGGLE_PATTERN, &mut pat_raw) < 0
                || pat_raw.is_null()
            {
                return None;
            }
            let pat = ComPtr(pat_raw);
            let p_vtbl = *(pat.0 as *mut *mut usize);
            // [4] get_CurrentToggleState (0=Off, 1=On, 2=Indeterminate)
            let get_state: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*p_vtbl.add(4));
            let mut state = 0i32;
            if get_state(pat.0, &mut state) >= 0 {
                Some(state == 1)
            } else {
                None
            }
        }
    }

    fn elem_toggle(el: &ComPtr) -> Result<bool, String> {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let get_pat: unsafe extern "system" fn(
                *mut c_void,
                i32,
                *const Guid,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*vtbl.add(14));
            let mut pat_raw: *mut c_void = std::ptr::null_mut();
            let hr = get_pat(el.0, UIA_TOGGLE_PATTERN_ID, &IID_TOGGLE_PATTERN, &mut pat_raw);
            if hr < 0 || pat_raw.is_null() {
                return Err("El elemento SE.Live no soporta TogglePattern".to_string());
            }
            let pat = ComPtr(pat_raw);
            let p_vtbl = *(pat.0 as *mut *mut usize);
            let get_state: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*p_vtbl.add(4));
            let mut before = 0i32;
            let _ = get_state(pat.0, &mut before);

            // [3] Toggle
            let toggle: unsafe extern "system" fn(*mut c_void) -> i32 =
                std::mem::transmute(*p_vtbl.add(3));
            let thr = toggle(pat.0);
            if thr < 0 {
                return Err(format!("Toggle falló (0x{:08x})", thr as u32));
            }
            Ok(before != 1)
        }
    }

    fn elem_expand_if_collapsed(el: &ComPtr) -> bool {
        unsafe {
            let vtbl = *(el.0 as *mut *mut usize);
            let get_pat: unsafe extern "system" fn(
                *mut c_void,
                i32,
                *const Guid,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*vtbl.add(14));
            let mut pat_raw: *mut c_void = std::ptr::null_mut();
            if get_pat(
                el.0,
                UIA_EXPAND_COLLAPSE_PATTERN_ID,
                &IID_EXPAND_COLLAPSE_PATTERN,
                &mut pat_raw,
            ) < 0
                || pat_raw.is_null()
            {
                return false;
            }
            let pat = ComPtr(pat_raw);
            let p_vtbl = *(pat.0 as *mut *mut usize);
            let get_state: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*p_vtbl.add(5));
            let mut state = -1i32;
            if get_state(pat.0, &mut state) >= 0 && state == EXPAND_COLLAPSE_STATE_COLLAPSED {
                let expand: unsafe extern "system" fn(*mut c_void) -> i32 =
                    std::mem::transmute(*p_vtbl.add(3));
                return expand(pat.0) >= 0;
            }
            false
        }
    }

    fn matches_scene_row(row_name: &str, scene_name: &str) -> bool {
        let double_name = format!("{scene_name} {scene_name}");
        row_name.eq_ignore_ascii_case(&double_name) || row_name.eq_ignore_ascii_case(scene_name)
    }

    pub fn switch_canvas_scene(
        canvas_name: &str,
        comp_id: Option<&str>,
        scene_name: &str,
    ) -> Result<(), String> {
        let ctx = UiaCtx::open_obs()?;
        let dock = ctx.find_canvas_dock(canvas_name, comp_id).ok_or_else(|| {
            format!("No se encontró el panel '{canvas_name} - StreamElements Canvas' en OBS (asegúrate de tener el panel abierto)")
        })?;

        let all = ctx.find_all_descendants(&dock);
        for el in &all {
            if elem_control_type(el) == UIA_TEXT_CONTROL_TYPE_ID {
                let n = elem_name(el);
                if matches_scene_row(&n, scene_name) {
                    for child in ctx.raw_children(el) {
                        if elem_control_type(&child) == UIA_GROUP_CONTROL_TYPE_ID {
                            return elem_invoke(&child);
                        }
                    }
                }
            }
        }
        Err(format!(
            "No se encontró la escena '{scene_name}' en el panel '{canvas_name}' de SE.Live"
        ))
    }

    pub fn toggle_canvas_source(
        canvas_name: &str,
        comp_id: Option<&str>,
        scene_name: &str,
        source_name: &str,
        lock_mode: bool,
    ) -> Result<bool, String> {
        let ctx = UiaCtx::open_obs()?;
        let dock = ctx.find_canvas_dock(canvas_name, comp_id).ok_or_else(|| {
            format!("No se encontró el panel '{canvas_name} - StreamElements Canvas' en OBS")
        })?;

        // 1. Locate the target scene row and expand it if collapsed
        let scene_row = {
            let all = ctx.find_all_descendants(&dock);
            all.into_iter().find(|el| {
                elem_control_type(el) == UIA_TEXT_CONTROL_TYPE_ID
                    && matches_scene_row(&elem_name(el), scene_name)
            })
        };

        if let Some(ref row) = scene_row {
            let row_desc = ctx.find_all_descendants(row);
            for el in &row_desc {
                if elem_control_type(el) == UIA_BUTTON_CONTROL_TYPE_ID
                    && elem_expand_if_collapsed(el)
                {
                    thread::sleep(Duration::from_millis(120));
                    break;
                }
            }
        }

        // 2. Search inside the target scene row first, then fallback to whole dock
        let expected_list_item = format!("Scene item: {source_name}.");
        let target_btn_names = if lock_mode {
            vec![
                format!("Lock {source_name}"),
                format!("Unlock {source_name}"),
            ]
        } else {
            vec![
                format!("Hide {source_name}"),
                format!("Show {source_name}"),
            ]
        };

        let search_roots: Vec<&ComPtr> = match scene_row.as_ref() {
            Some(row) => vec![row, &dock],
            None => vec![&dock],
        };

        for root in search_roots {
            let all = ctx.find_all_descendants(root);
            // Match exact button name first (fastest & most accurate)
            for el in &all {
                if elem_control_type(el) == UIA_BUTTON_CONTROL_TYPE_ID {
                    let n = elem_name(el);
                    if target_btn_names.iter().any(|t| n.eq_ignore_ascii_case(t)) {
                        return elem_toggle(el);
                    }
                }
            }
            // Fallback: locate ListItem "Scene item: <source>." and find toggle button inside it
            for el in &all {
                if elem_control_type(el) == UIA_LIST_ITEM_CONTROL_TYPE_ID
                    && elem_name(el).eq_ignore_ascii_case(&expected_list_item)
                {
                    let inner = ctx.find_all_descendants(el);
                    let toggle_btns: Vec<&ComPtr> = inner
                        .iter()
                        .filter(|b| {
                            elem_control_type(b) == UIA_BUTTON_CONTROL_TYPE_ID
                                && elem_toggle_state(b).is_some()
                        })
                        .collect();
                    let idx = if lock_mode { 1 } else { 0 };
                    if let Some(btn) = toggle_btns.get(idx) {
                        return elem_toggle(btn);
                    }
                }
            }
        }

        Err(format!(
            "No se encontró la fuente '{source_name}' en la escena '{scene_name}' ({canvas_name})"
        ))
    }

    pub fn invoke_canvas_footer_button(
        canvas_name: &str,
        comp_id: Option<&str>,
        is_record_button: bool,
    ) -> Result<(), String> {
        let ctx = UiaCtx::open_obs()?;
        let dock = ctx.find_canvas_dock(canvas_name, comp_id).ok_or_else(|| {
            format!("No se encontró el panel '{canvas_name} - StreamElements Canvas' en OBS")
        })?;
        let dock_rect = elem_rect(&dock);
        let footer_threshold = dock_rect.bottom - 58;

        let all = ctx.find_all_descendants(&dock);
        let mut footer_btns: Vec<(i32, ComPtr)> = Vec::new();
        for el in all {
            if elem_control_type(&el) == UIA_BUTTON_CONTROL_TYPE_ID {
                let r = elem_rect(&el);
                let w = r.right - r.left;
                let h = r.bottom - r.top;
                // Footer icon buttons are small (~24x24) near the bottom edge of the dock
                if r.top >= footer_threshold && w > 8 && w <= 48 && h > 8 && h <= 48 {
                    let aid = elem_automation_id(&el);
                    if !aid.contains("qt_dockwidget") {
                        footer_btns.push((r.left, el));
                    }
                }
            }
        }
        footer_btns.sort_by_key(|(left, _)| *left);
        if footer_btns.len() < 2 {
            return Err(format!(
                "No se encontraron los botones de grabación/replay en el pie del lienzo '{canvas_name}'"
            ));
        }
        // Layout left-to-right: [+], [Settings], [Replay/Clip], [Record]
        let target_idx = if is_record_button {
            footer_btns.len() - 1
        } else {
            footer_btns.len() - 2
        };
        elem_invoke(&footer_btns[target_idx].1)
    }

    pub fn toggle_multistream_target(target_name: &str) -> Result<bool, String> {
        let ctx = UiaCtx::open_obs()?;
        let dock = ctx
            .find_dock(
                Some("streamelements_obslive_widgets_multistreaming"),
                "StreamElements Multi-Streaming",
            )
            .ok_or_else(|| {
                "No se encontró el panel 'StreamElements Multi-Streaming' abierto en OBS"
                    .to_string()
            })?;

        let all = ctx.find_all_descendants(&dock);
        let target_lower = target_name.to_lowercase();
        for el in &all {
            if elem_control_type(el) == UIA_LIST_ITEM_CONTROL_TYPE_ID {
                let n = elem_name(el);
                if n.eq_ignore_ascii_case(target_name) || n.to_lowercase().contains(&target_lower) {
                    let inner = ctx.find_all_descendants(el);
                    for btn in &inner {
                        if elem_control_type(btn) == UIA_BUTTON_CONTROL_TYPE_ID
                            && elem_toggle_state(btn).is_some()
                        {
                            return elem_toggle(btn);
                        }
                    }
                }
            }
        }
        Err(format!(
            "No se encontró el destino Multi-Streaming '{target_name}' en SE.Live"
        ))
    }

    pub fn poll_live_uia(canvases: &[SeLiveCanvas]) -> Option<UiaLivePoll> {
        let ctx = match UiaCtx::open_obs() {
            Ok(c) => c,
            Err(_) => return None,
        };
        let mut poll = UiaLivePoll::default();

        // 1. Poll each SE.Live canvas dock for live source visibility (Hide/Show toggle buttons)
        for canvas in canvases {
            if let Some(dock) = ctx.find_canvas_dock(&canvas.name, Some(&canvas.id)) {
                let all = ctx.find_all_descendants(&dock);
                let mut current_scene_name = String::new();
                for el in &all {
                    let ct = elem_control_type(el);
                    if ct == UIA_TEXT_CONTROL_TYPE_ID {
                        let n = elem_name(el);
                        if let Some(sc) = canvas.scenes.iter().find(|s| matches_scene_row(&n, &s.name))
                        {
                            current_scene_name = sc.name.clone();
                        }
                    } else if ct == UIA_BUTTON_CONTROL_TYPE_ID && !current_scene_name.is_empty() {
                        let n = elem_name(el);
                        if let Some(src_name) = n.strip_prefix("Hide ") {
                            let vis = elem_toggle_state(el).unwrap_or(true);
                            poll.visible_sources.push((
                                canvas.name.clone(),
                                current_scene_name.clone(),
                                src_name.trim().to_string(),
                                vis,
                            ));
                        } else if let Some(src_name) = n.strip_prefix("Show ") {
                            let vis = elem_toggle_state(el).unwrap_or(false);
                            poll.visible_sources.push((
                                canvas.name.clone(),
                                current_scene_name.clone(),
                                src_name.trim().to_string(),
                                vis,
                            ));
                        }
                    }
                }
            }
        }

        // 2. Poll StreamElements Multi-Streaming dock for targets
        if let Some(ms_dock) = ctx.find_dock(
            Some("streamelements_obslive_widgets_multistreaming"),
            "StreamElements Multi-Streaming",
        ) {
            let all = ctx.find_all_descendants(&ms_dock);
            let mut seen_idx = 0usize;
            for el in &all {
                if elem_control_type(el) == UIA_LIST_ITEM_CONTROL_TYPE_ID {
                    let raw_name = elem_name(el);
                    if raw_name.is_empty() {
                        continue;
                    }
                    let inner = ctx.find_all_descendants(el);
                    for btn in &inner {
                        if elem_control_type(btn) == UIA_BUTTON_CONTROL_TYPE_ID {
                            if let Some(enabled) = elem_toggle_state(btn) {
                                // Disambiguate duplicate target names if needed
                                let name = if poll
                                    .multistream_targets
                                    .iter()
                                    .any(|t| t.name.eq_ignore_ascii_case(&raw_name))
                                {
                                    seen_idx += 1;
                                    format!("{raw_name} #{seen_idx}")
                                } else {
                                    raw_name.clone()
                                };
                                poll.multistream_targets
                                    .push(SeLiveMultistreamTarget { name, enabled });
                                break;
                            }
                        }
                    }
                }
            }
        }

        if poll.visible_sources.is_empty() && poll.multistream_targets.is_empty() {
            warn!("SE.Live UIA poll returned empty (docks may be closed or minimized)");
        }
        Some(poll)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_is_se_live_action() {
        assert!(SeLivePlugin::is_se_live_action("SELIVE_SCENE:Vertical|Chat 1"));
        assert!(SeLivePlugin::is_se_live_action("selive_source_toggle:Vertical|Gameplay 1|like"));
        assert!(SeLivePlugin::is_se_live_action("SELIVE_MUTE_ALERTS"));
        assert!(!SeLivePlugin::is_se_live_action("SOURCE_TOGGLE:Gameplay|Cam"));
        assert!(!SeLivePlugin::is_se_live_action("Gameplay"));
    }

    #[test]
    fn test_strip_prefix_ci() {
        assert_eq!(
            strip_prefix_ci("selive_scene:Vertical|Chat 1", "SELIVE_SCENE:"),
            Some("Vertical|Chat 1")
        );
        assert_eq!(strip_prefix_ci("START_STREAM", "SELIVE_SCENE:"), None);
    }

    #[test]
    #[ignore]
    fn live_discover_se_live_from_running_obs() {
        let t0 = Instant::now();
        let snap = SeLivePlugin::discover();
        let elapsed = t0.elapsed();
        println!("SE.Live discover in {:?}: detected={}", elapsed, snap.detected);
        for c in &snap.canvases {
            println!("  Canvas '{}' ({}): {} scenes", c.name, c.id, c.scenes.len());
            for s in &c.scenes {
                println!("    Scene '{}' active={} sources={}", s.name, s.active, s.sources.len());
            }
        }
        println!("  Multistream targets: {:?}", snap.multistream_targets);
        assert!(snap.detected);
        assert!(!snap.canvases.is_empty());
    }
}
