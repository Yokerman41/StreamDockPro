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

    #[test]
    fn ws_origin_validation_blocks_foreign_and_malformed_origins() {
        // Native clients (Desktop Studio, Android OkHttp) omit Origin -> allowed
        assert!(is_allowed_ws_origin(None, Some("127.0.0.1:8081"), Some("192.168.1.50")));

        // Same-origin local & LAN origins -> allowed
        assert!(is_allowed_ws_origin(
            Some("http://127.0.0.1:8081"),
            Some("127.0.0.1:8081"),
            Some("192.168.1.50")
        ));
        assert!(is_allowed_ws_origin(
            Some("http://localhost:8081"),
            Some("localhost:8081"),
            Some("192.168.1.50")
        ));
        assert!(is_allowed_ws_origin(
            Some("http://192.168.1.50:8081"),
            Some("192.168.1.50:8081"),
            Some("192.168.1.50")
        ));

        // Cross-site / malicious / opaque origins -> strictly rejected (Anti-CSWSH)
        for bad in [
            "",
            "null",
            "NULL",
            "file://",
            "https://evil.com",
            "http://evil.com:8081",
            "http://192.168.1.99:8081",
            "http://localhost:3000",
            "http://user@127.0.0.1:8081",
            "http://127.0.0.1:8081/evil",
            "javascript://127.0.0.1:8081",
        ] {
            assert!(
                !is_allowed_ws_origin(Some(bad), Some("127.0.0.1:8081"), Some("192.168.1.50")),
                "Expected Origin '{bad}' to be REJECTED"
            );
        }

        // DNS rebinding attempt where Origin matches attacker Host -> strictly rejected
        assert!(!is_allowed_ws_origin(
            Some("http://evil.com:8081"),
            Some("evil.com:8081"),
            Some("192.168.1.50")
        ));
        assert!(!is_allowed_ws_origin(
            None,
            Some("evil.com:8081"),
            Some("192.168.1.50")
        ));
        // Native client on secondary LAN IP or TLS port 8443 -> allowed
        assert!(is_allowed_ws_origin(
            None,
            Some("192.168.1.99:8443"),
            Some("192.168.1.50")
        ));
        assert!(is_allowed_ws_origin(
            Some("https://192.168.1.50:8443"),
            Some("192.168.1.50:8443"),
            Some("192.168.1.50")
        ));
    }

    #[tokio::test]
    async fn local_admin_token_and_secure_by_default_approval_enforced() {
        use crate::engines::security_engine::WebDeviceConfig;

        let cm = ContextManager::new();
        let default_state = ServerState::new(cm);
        assert!(
            default_state.require_approval.load(Ordering::Acquire),
            "LAN pairing approval must be enabled by default"
        );

        let cm2 = ContextManager::new();
        let state = ServerState::with_security_and_token(
            cm2,
            None,
            WebDeviceConfig::default(),
            Some("secret-token-256bit".to_string()),
            true,
        );
        // Valid token + native client (no Origin) -> admin loopback
        assert!(state.verify_local_admin_token(Some("secret-token-256bit"), false));
        // Browser tab (Origin present) -> NEVER admin, even if token were known
        assert!(!state.verify_local_admin_token(Some("secret-token-256bit"), true));
        // Wrong or missing token -> rejected
        assert!(!state.verify_local_admin_token(Some("wrong-token"), false));
        assert!(!state.verify_local_admin_token(None, false));
    }

    #[test]
    fn resolve_web_viewer_action_enforces_server_workspace_and_blocks_forged_actions() {
        use crate::engines::workspace_engine::{MacroStep, Workspace};

        let mut ws = Workspace::new_default("WEB-DEVICE-MAIN".to_string());
        ws.profiles[0].id = "default".to_string();
        ws.profiles[0].show_pc_volume_dock = true;
        ws.profiles[0].show_spotify_volume_dock = false;

        let mut btn_obs: Button = serde_json::from_value(serde_json::json!({
            "id": "btn-obs",
            "profile_id": "default",
            "position": 0,
            "label": "Escena 1",
            "action_type": "OBS_SCENE_SWITCH",
            "action_value": "Main",
            "toggle_state_enabled": true,
            "toggle_action_value": "BRB",
            "long_press_action_type": "MEDIA_CONTROL",
            "long_press_action_value": "PLAY_PAUSE",
            "double_tap_action_type": "SOUNDBOARD",
            "double_tap_action_value": "horn.mp3"
        }))
        .unwrap();
        btn_obs.is_push_to_talk = false;

        let mut btn_macro: Button = serde_json::from_value(serde_json::json!({
            "id": "btn-macro",
            "profile_id": "default",
            "position": 1,
            "label": "Go Live",
            "action_type": "MULTI_ACTION",
            "action_value": "macro"
        }))
        .unwrap();
        btn_macro.macro_steps = vec![MacroStep {
            action_type: "OBS_SCENE_SWITCH".to_string(),
            action_value: "Starting".to_string(),
            delay_ms: 100,
        }];

        ws.buttons = vec![btn_obs, btn_macro];

        // 1. Valid tap resolves to server action (and ignores any forged client action_type!)
        let (t, v, steps) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": 0,
                "trigger": "tap",
                "action_type": "SYSTEM_COMMAND",
                "action_value": "SHUTDOWN"
            }),
        )
        .expect("tap on configured button should resolve to server action");
        assert_eq!(t, "OBS_SCENE_SWITCH");
        assert_eq!(v, "Main");
        assert!(steps.is_none());

        // 2. Forged action without trigger on existing slot is REJECTED
        assert!(resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": 0,
                "action_type": "LAUNCH_APP",
                "action_value": "cmd.exe"
            })
        )
        .is_err());

        // 3. Action on unconfigured slot is REJECTED
        assert!(resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": 9,
                "action_type": "LAUNCH_APP",
                "action_value": "calc.exe"
            })
        )
        .is_err());

        // 4. Toggle OFF, long_press, and double_tap resolve strictly from server button
        let (t_off, v_off, _) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({ "profile_id": "default", "position": 0, "trigger": "toggle_off" }),
        )
        .unwrap();
        assert_eq!((t_off.as_str(), v_off.as_str()), ("OBS_SCENE_SWITCH", "BRB"));

        let (t_lp, v_lp, _) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({ "profile_id": "default", "position": 0, "trigger": "long_press" }),
        )
        .unwrap();
        assert_eq!((t_lp.as_str(), v_lp.as_str()), ("MEDIA_CONTROL", "PLAY_PAUSE"));

        let (t_dt, v_dt, _) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({ "profile_id": "default", "position": 0, "trigger": "double_tap" }),
        )
        .unwrap();
        assert_eq!((t_dt.as_str(), v_dt.as_str()), ("SOUNDBOARD", "horn.mp3"));

        // 5. MULTI_ACTION always loads macro_steps from server, never forged client steps
        let (mt, _, msteps) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": 1,
                "trigger": "tap",
                "macro_steps": [{ "action_type": "LAUNCH_APP", "action_value": "powershell.exe", "delay_ms": 0 }]
            }),
        )
        .unwrap();
        assert_eq!(mt, "MULTI_ACTION");
        let msteps = msteps.expect("server macro steps must be returned");
        assert_eq!(msteps.len(), 1);
        assert_eq!(msteps[0].action_type, "OBS_SCENE_SWITCH");
        assert_eq!(msteps[0].action_value, "Starting");

        // 6. Enabled PC volume dock (position = -1) allows bounded 0..=100; rejects >100, disabled Spotify dock, and arbitrary commands
        let (dt, dv, _) = resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": -1,
                "action_type": "MEDIA_CONTROL",
                "action_value": "PC_SET_VOL:65"
            }),
        )
        .unwrap();
        assert_eq!((dt.as_str(), dv.as_str()), ("MEDIA_CONTROL", "PC_SET_VOL:65"));

        assert!(resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": -1,
                "action_type": "MEDIA_CONTROL",
                "action_value": "PC_SET_VOL:150"
            })
        )
        .is_err());

        assert!(resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": -1,
                "action_type": "MEDIA_CONTROL",
                "action_value": "SPOTIFY_SET_VOL:50"
            })
        )
        .is_err());

        assert!(resolve_web_viewer_action(
            &ws,
            &serde_json::json!({
                "profile_id": "default",
                "position": -1,
                "action_type": "SYSTEM_COMMAND",
                "action_value": "LOCK_PC"
            })
        )
        .is_err());
    }

    #[test]
    fn approved_device_requires_cryptographic_proof_not_just_uuid() {
        let cm = ContextManager::new();
        let state = ServerState::new(cm);
        let uuid = "android-pixel-9-pro";
        let nonce = "f0e1d2c3b4a5968778695a4b3c2d1e0f";

        // Before approval, any attempt fails
        assert!(!state.verify_approved_device(uuid, None, nonce));

        // Host approves device and server issues a 256-bit secret token
        let token = state.issue_approved_device_token(uuid);
        assert_eq!(token.len(), 64);

        // Copying the UUID alone (no proof or wrong proof) must FAIL
        assert!(!state.verify_approved_device(uuid, None, nonce));
        assert!(!state.verify_approved_device(uuid, Some(""), nonce));
        assert!(!state.verify_approved_device(uuid, Some(&token), nonce)); // plaintext token is rejected!

        // Valid HMAC-SHA256 challenge-response proof passes
        let proof = SecurityEngine::hmac_sha256_hex(&token, &format!("device:{nonce}:{uuid}"));
        assert!(state.verify_approved_device(uuid, Some(&proof), nonce));

        // Replay against a different connection nonce fails
        assert!(!state.verify_approved_device(uuid, Some(&proof), "other-nonce"));
    }
