use super::workspace_engine::{Profile, Workspace};

pub struct ProfileEngine;

impl ProfileEngine {
    pub fn find_profile_for_process<'a>(workspace: &'a Workspace, process_name: &str) -> Option<&'a Profile> {
        workspace.profiles.iter().find(|p| {
            if let Some(ref target) = p.auto_switch_process {
                target.eq_ignore_ascii_case(process_name)
            } else {
                false
            }
        })
    }

    pub fn find_profile_for_button<'a>(workspace: &'a Workspace, button_id: &str) -> Option<&'a Profile> {
        let needle = button_id.trim();
        if needle.is_empty() {
            return None;
        }
        workspace.profiles.iter().find(|p| {
            p.auto_switch_button_ids
                .iter()
                .any(|id| id.trim() == needle)
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_profile_linked_to_button_id() {
        let mut ws = Workspace::new_default("uuid-1".to_string());
        let mut target = ws.profiles[0].clone();
        target.id = "prof-stream".to_string();
        target.name = "Stream".to_string();
        target.is_default = false;
        target.auto_switch_button_ids = vec!["btn-home-2".to_string()];
        ws.profiles.push(target);

        let matched = ProfileEngine::find_profile_for_button(&ws, "btn-home-2");
        assert_eq!(matched.map(|p| p.id.as_str()), Some("prof-stream"));
        assert!(ProfileEngine::find_profile_for_button(&ws, "btn-other").is_none());
    }
}
