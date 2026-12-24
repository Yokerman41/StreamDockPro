use super::*;
use crate::core::context_manager::ContextManager;
use crate::engines::security_engine::DEFAULT_WEB_DEVICE_NAME;
use crate::transport::web_client;

    #[test]
    fn verification_code_is_always_six_digits() {
        for _ in 0..20 {
            let code = generate_verification_code();
            assert_eq!(code.len(), 6);
            assert!(code.chars().all(|c| c.is_ascii_digit()));
        }
    }

    #[test]
    fn web_viewer_command_allowlist_blocks_all_editing_and_admin_commands() {
        // Allowed read/execute commands
        for allowed in [
            "register_web_viewer",
            "get_web_workspaces",
            "get_workspace",
            "action",
            "get_system_metrics",
            "get_audio_state",
            "get_audio_mixer",
            "set_device_volume",
            "toggle_device_mute",
            "set_app_volume",
            "toggle_app_mute",
            "set_mic_volume",
            "toggle_mic_mute",
            "set_audio_output",
            "cycle_audio_output",
            "set_audio_input",
            "cycle_audio_input",
            "voicemeeter_get_state",
            "voicemeeter_set_param",
            "get_live_state",
            "tiktok_get_state",
            "set_language",
        ] {
            assert!(
                is_web_viewer_command_allowed(allowed),
                "Expected '{allowed}' to be allowed for web viewer"
            );
        }

        // Strictly blocked write/edit/admin commands
        for blocked in [
            "db_sync",
            "obs_config",
            "set_pairing_pin",
            "set_pairing_approval_mode",
            "pairing_decision",
            "kill_process",
            "set_active_profile",
            "save_ai_config",
            "save_twitch_config",
            "revoke_web_sessions",
            "register_web_device",
            "update_web_pin",
            "unregister_web_device",
            "get_web_access_info",
            "register_client",
        ] {
            assert!(
                !is_web_viewer_command_allowed(blocked),
                "Expected '{blocked}' to be BLOCKED for web viewer"
            );
        }
    }

    #[tokio::test]
    async fn permanent_web_device_persists_across_browser_disconnect_and_revoke() {
        let manager = ContextManager::new();
        let _real = manager.get_or_create("android-1".to_string(), "Pixel 9".to_string());
        manager.set_status("android-1", ConnectionStatus::Online).await;

        let state = ServerState::new(manager);

        // Before registration, only Android device appears
        let before = state.list_visible_clients().await;
        assert_eq!(before.len(), 1);
        assert_eq!(before[0].uuid, "android-1");

        // Invalid PIN must fail
        assert!(state
            .register_or_update_web_device("1234", None, false)
            .await
            .is_err());
        assert!(state
            .register_or_update_web_device("12ab56", None, false)
            .await
            .is_err());

        // Valid 6-digit PIN registers the permanent Web Device
        let cfg = state
            .register_or_update_web_device("482915", None, false)
            .await
            .expect("6-digit PIN should succeed");
        assert!(cfg.registered);
        assert_eq!(cfg.pin.as_deref(), Some("482915"));
        assert_eq!(cfg.device_name, DEFAULT_WEB_DEVICE_NAME);

        // Visible clients now include WEB-DEVICE-MAIN even with 0 browsers connected
        let after_reg = state.list_visible_clients().await;
        assert_eq!(after_reg.len(), 2);
        let web_dev = after_reg
            .iter()
            .find(|c| c.uuid == PERMANENT_WEB_DEVICE_UUID)
            .expect("permanent web device should be visible");
        assert_eq!(web_dev.display_name, DEFAULT_WEB_DEVICE_NAME);
        assert_eq!(web_dev.status, "Online");

        // Add a custom button to WEB-DEVICE-MAIN
        {
            let ctx = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID).unwrap();
            let mut guard = ctx.write().await;
            let btn: Button = serde_json::from_value(serde_json::json!({
                "id": "btn-1",
                "profile_id": "default",
                "position": 0,
                "label": "Mi Escena OBS",
                "action_type": "OBS_SCENE_SWITCH",
                "action_value": "Escena 1"
            }))
            .expect("valid test button");
            guard.workspace.buttons.push(btn);
        }

        // Simulate browser connect + revoke
        let (conn_id, mut rx, auth_flag, web_flag) = state.register_connection(false, false);
        web_flag.store(true, Ordering::Release);
        auth_flag.store(true, Ordering::Release);
        state.approved_web_sessions.insert(
            "WEBVIEW-1@192.168.1.50".to_string(),
            WebSessionInfo {
                session_key: "WEBVIEW-1@192.168.1.50".to_string(),
                client_id: "WEBVIEW-1".to_string(),
                display_name: "Chrome · Android".to_string(),
                ip: "192.168.1.50".to_string(),
                approved_at_ms: 1,
            },
        );
        state
            .register_web_viewer_connection(conn_id, "WEBVIEW-1@192.168.1.50".to_string())
            .await;
        assert_eq!(state.active_web_viewer_count(), 1);

        while rx.try_recv().is_ok() {}

        // Revoking sessions kicks active browser, but WEB-DEVICE-MAIN & its buttons stay intact!
        let revoked = state.revoke_all_web_sessions().await;
        assert_eq!(revoked, 1);
        assert!(!auth_flag.load(Ordering::Acquire));
        assert_eq!(state.active_web_viewer_count(), 0);
        assert!(state.list_web_sessions().is_empty());

        let visible_after_revoke = state.list_visible_clients().await;
        assert_eq!(visible_after_revoke.len(), 2);
        let ctx = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID).unwrap();
        assert_eq!(ctx.read().await.workspace.buttons[0].label, "Mi Escena OBS");

        let msg_str = rx.try_recv().expect("expected session_revoked message");
        assert!(msg_str.contains("session_revoked"));

        // Updating PIN keeps buttons intact and revokes sessions
        let updated = state
            .register_or_update_web_device("900123", None, false)
            .await
            .expect("PIN update should succeed");
        assert_eq!(updated.pin.as_deref(), Some("900123"));
        assert_eq!(ctx.read().await.workspace.buttons[0].label, "Mi Escena OBS");

        // Unregistering hides WEB-DEVICE-MAIN from visible clients
        state
            .unregister_web_device(false)
            .await
            .expect("unregister should succeed");
        assert!(!state.is_web_device_registered().await);
        let after_unreg = state.list_visible_clients().await;
        assert_eq!(after_unreg.len(), 1);
        assert_eq!(after_unreg[0].uuid, "android-1");
    }

    #[tokio::test]
    async fn embedded_web_assets_serve_200_ok() {
        let index = web_client::index_handler().await;
        let styles = web_client::styles_handler().await;
        let script = web_client::script_handler().await;
        let icon = web_client::icon_handler().await;
        let manifest = web_client::manifest_handler().await;

        assert_eq!(index.status(), axum::http::StatusCode::OK);
        assert_eq!(styles.status(), axum::http::StatusCode::OK);
        assert_eq!(script.status(), axum::http::StatusCode::OK);
        assert_eq!(icon.status(), axum::http::StatusCode::OK);
        assert_eq!(manifest.status(), axum::http::StatusCode::OK);
    }

    #[tokio::test]
    async fn pin_rate_limiter_locks_after_five_failures_and_resets_on_clear() {
        let cm = ContextManager::new();
        let state = ServerState::with_pairing_pin(cm, Some("654321".to_string()));
        let ip = "192.168.1.99";

        assert!(state.check_pin_rate_limit(ip).is_none());
        let expected_pin = state.pairing_pin.read().await.clone().unwrap();
        assert!(!SecurityEngine::verify_pairing_pin("000000", &expected_pin));
        assert!(SecurityEngine::verify_pairing_pin("654321", &expected_pin));

        for attempt in 1..5 {
            let locked = state.record_pin_failure(ip);
            assert!(locked.is_none(), "attempt {attempt} should not lock yet");
        }
        let locked_secs = state
            .record_pin_failure(ip)
            .expect("5th failure must trigger lockout");
        assert!((40..=45).contains(&locked_secs));
        assert!(state.check_pin_rate_limit(ip).is_some());

        // Different IP is unaffected
        assert!(state.check_pin_rate_limit("192.168.1.100").is_none());

        state.clear_pin_failures(ip);
        assert!(state.check_pin_rate_limit(ip).is_none());
    }

    #[test]
    fn pending_pairing_deduplicates_per_ip() {
        let cm = ContextManager::new();
        let state = ServerState::new(cm);
        let auth1 = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let web1 = Arc::new(std::sync::atomic::AtomicBool::new(false));
        state.insert_pending_pairing(PendingPairing {
            conn_id: 1,
            uuid: "dev-1".to_string(),
            display_name: "Phone 1".to_string(),
            peer_ip: "192.168.1.50".to_string(),
            authenticated_flag: auth1,
            is_web_viewer: false,
            is_web_viewer_flag: web1,
            verification_code: "111111".to_string(),
            created_at: std::time::Instant::now(),
        });
        let auth2 = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let web2 = Arc::new(std::sync::atomic::AtomicBool::new(false));
        state.insert_pending_pairing(PendingPairing {
            conn_id: 2,
            uuid: "dev-2".to_string(),
            display_name: "Phone 2".to_string(),
            peer_ip: "192.168.1.50".to_string(),
            authenticated_flag: auth2,
            is_web_viewer: false,
            is_web_viewer_flag: web2,
            verification_code: "222222".to_string(),
            created_at: std::time::Instant::now(),
        });
        assert_eq!(state.pending_pairings.len(), 1);
        assert!(state.pending_pairings.contains_key(&2));
    }

    #[test]
    fn web_viewer_allows_dial_commands() {
        assert!(is_web_viewer_command_allowed("dial_rotate"));
        assert!(is_web_viewer_command_allowed("dial_press"));
        assert!(!is_web_viewer_command_allowed("studio_get_license"));
    }
