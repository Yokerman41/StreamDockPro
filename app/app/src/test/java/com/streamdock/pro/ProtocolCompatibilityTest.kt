package com.streamdock.pro

import com.google.gson.JsonParser
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.data.repository.StreamDockRepository
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.ActionTriggerPayload
import com.streamdock.pro.network.dto.AudioMixerState
import com.streamdock.pro.network.dto.AudioState
import com.streamdock.pro.network.dto.LiveStateSnapshot
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.ProcessItem
import com.streamdock.pro.network.dto.SystemMetricsState
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.dto.VoicemeeterState
import com.streamdock.pro.network.dto.WsEnvelope
import com.streamdock.pro.ui.components.HardwareBrand
import com.streamdock.pro.ui.components.IconMapper
import com.streamdock.pro.ui.components.cleanProcessDisplayTitle
import com.streamdock.pro.ui.components.detectHardwareBrand
import com.streamdock.pro.ui.components.formatKillConfirmation
import com.streamdock.pro.ui.components.formatMemoryMb
import com.streamdock.pro.ui.components.processMonogram
import com.streamdock.pro.ui.i18n.AppLanguage
import com.streamdock.pro.ui.i18n.stringsFor
import com.streamdock.pro.ui.theme.AppThemeMode
import com.streamdock.pro.ui.theme.AppUiStyle
import com.streamdock.pro.ui.theme.streamDockColorsFor
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolCompatibilityTest {

    private val gson = GsonProvider.gson

    @Test
    fun `action payload serializes to snake_case expected by Rust ws_server`() {
        val payload = ActionTriggerPayload(
            clientUuid = "uuid-123",
            profileId = "prof-1",
            position = 3,
            actionType = "MEDIA_CONTROL",
            actionValue = "PLAY_PAUSE",
        )
        val json = gson.toJsonTree(payload).asJsonObject

        // ws_server.rs reads payload["action_type"] and payload["action_value"]
        assertEquals("MEDIA_CONTROL", json.get("action_type").asString)
        assertEquals("PLAY_PAUSE", json.get("action_value").asString)
        assertEquals("uuid-123", json.get("client_uuid").asString)
        assertEquals("prof-1", json.get("profile_id").asString)
        assertEquals(3, json.get("position").asInt)
    }

    @Test
    fun `rust register_ack default workspace deserializes cleanly`() {
        // Exact JSON structure produced by Workspace::new_default in pc-companion-rust
        val rustJson = """
            {
              "type": "register_ack",
              "uuid": "client-uuid-1",
              "timestamp": 1700000000000,
              "payload": {
                "client_uuid": "client-uuid-1",
                "version": 1,
                "active_profile_id": "prof-default-1",
                "grid_rows": 5,
                "grid_cols": 4,
                "profiles": [
                  {
                    "id": "prof-default-1",
                    "name": "Default Profile",
                    "auto_switch_process": null,
                    "is_default": true,
                    "icon_name": "home",
                    "background_color": "#1E1E2E",
                    "grid_rows": 5,
                    "grid_cols": 4
                  }
                ],
                "buttons": []
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.REGISTER_ACK, envelope.type)
        assertEquals("client-uuid-1", envelope.uuid)
        assertNotNull(envelope.payload)

        val ws = gson.fromJson(envelope.payload, Workspace::class.java)
        assertEquals("client-uuid-1", ws.clientUuid)
        assertEquals(1L, ws.version)
        assertEquals("prof-default-1", ws.activeProfileId)
        assertEquals(5, ws.gridRows)
        assertEquals(4, ws.gridCols)
        assertEquals(1, ws.profiles.size)
        assertEquals("Default Profile", ws.profiles[0].name)
        assertEquals("home", ws.profiles[0].iconName)
        assertTrue(ws.buttons.isEmpty())
    }

    @Test
    fun `android workspace serializes to snake_case compatible with Rust serde`() {
        val profile = Profile(
            id = "prof-1",
            name = "Streaming",
            isDefault = true,
            iconName = "stream",
            backgroundColor = "#1A1B26",
            gridRows = StreamDockRepository.DEFAULT_ROWS,
            gridCols = StreamDockRepository.DEFAULT_COLS,
        )
        val button = Button(
            id = "btn-prof-1-0",
            profileId = "prof-1",
            position = 0,
            label = "OBS",
            iconName = "tv",
            backgroundColor = "#3498DB",
            actionType = "OBS_SCENE_SWITCH",
            actionValue = "Escena Principal",
        )
        val ws = Workspace(
            clientUuid = "uuid-abc",
            version = 2L,
            activeProfileId = "prof-1",
            gridRows = 5,
            gridCols = 4,
            profiles = listOf(profile),
            buttons = listOf(button),
        )

        val jsonObj = JsonParser.parseString(gson.toJson(ws)).asJsonObject
        assertEquals("uuid-abc", jsonObj.get("client_uuid").asString)
        assertEquals("prof-1", jsonObj.get("active_profile_id").asString)
        assertEquals(5, jsonObj.get("grid_rows").asInt)
        assertEquals(4, jsonObj.get("grid_cols").asInt)

        val btnObj = jsonObj.getAsJsonArray("buttons").get(0).asJsonObject
        assertEquals("prof-1", btnObj.get("profile_id").asString)
        assertEquals("OBS_SCENE_SWITCH", btnObj.get("action_type").asString)
        assertEquals("Escena Principal", btnObj.get("action_value").asString)
    }

    @Test
    fun `icon mapper resolves server default icons and returns null for none`() {
        assertNull(IconMapper.getIcon("none"))
        assertNull(IconMapper.getIcon(null))
        assertNotNull(IconMapper.getIcon("home"))
        assertNotNull(IconMapper.getIcon("default"))
        assertNotNull(IconMapper.getIcon("play"))
        assertNotNull(IconMapper.getIcon("vol_up"))
        assertNotNull(IconMapper.getIcon("lock"))
        assertNotNull(IconMapper.getIcon("record"))
        assertNotNull(IconMapper.getIcon("keyboard"))
        assertTrue("none" !in IconMapper.getAllIconNames())

        // Inferencia cuando el servidor o WinUI envía "default"/"none" con una acción configurada
        assertEquals("play", IconMapper.inferIconNameForAction("MEDIA_CONTROL", "PLAY_PAUSE"))
        assertEquals("vol_up", IconMapper.inferIconNameForAction("MEDIA_CONTROL", "VOLUME_UP"))
        assertEquals("lock", IconMapper.inferIconNameForAction("SYSTEM_COMMAND", "LOCK_WORKSTATION"))
        assertEquals("record", IconMapper.inferIconNameForAction("OBS_SCENE_SWITCH", "START_RECORD"))
        assertEquals("launch", IconMapper.inferIconNameForAction("LAUNCH_APP", "C:\\Windows\\notepad.exe"))
        assertEquals("youtube", IconMapper.inferIconNameForAction("OPEN_URL", "https://www.youtube.com"))
        assertEquals("ytmusic", IconMapper.inferIconNameForAction("OPEN_URL", "https://music.youtube.com"))
        assertEquals("twitch", IconMapper.inferIconNameForAction("OPEN_URL", "https://www.twitch.tv"))
        assertEquals("netflix", IconMapper.inferIconNameForAction("OPEN_URL", "https://www.netflix.com"))
        assertEquals("gemini", IconMapper.inferIconNameForAction("OPEN_URL", "https://gemini.google.com"))
        assertEquals("gmail", IconMapper.inferIconNameForAction("OPEN_URL", "https://mail.google.com"))
        assertEquals("steam", IconMapper.inferIconNameForAction("OPEN_URL", "https://store.steampowered.com"))
        assertEquals("geforcenow", IconMapper.inferIconNameForAction("OPEN_URL", "https://play.geforcenow.com"))
        assertEquals("amazon", IconMapper.inferIconNameForAction("OPEN_URL", "https://www.amazon.com"))
        assertEquals("mercadolibre", IconMapper.inferIconNameForAction("OPEN_URL", "https://www.mercadolibre.com"))
        assertEquals("duckduckgo", IconMapper.inferIconNameForAction("OPEN_URL", "https://duckduckgo.com"))
        assertEquals("spotify", IconMapper.inferIconNameForAction("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE"))
        assertEquals("sliders", IconMapper.inferIconNameForAction("AUDIO_MIXER", "SLIDER:APP:spotify.exe"))
        assertEquals("dice", IconMapper.inferIconNameForAction("SOUNDBOARD", "RANDOM:C:\\SFX"))
        // Logos vectoriales de marca (Opción 2 Híbrida + 50 sitios populares) y compatibilidad con emojis heredados
        listOf(
            "spotify", "obs", "tiktok", "voicemeeter", "youtube", "twitch", "whatsapp", "google", "chatgpt", "discord",
            "kick", "netflix", "primevideo", "disneyplus", "ytmusic", "instagram", "facebook", "x_twitter", "twitter",
            "reddit", "telegram", "linkedin", "pinterest", "gemini", "claude", "perplexity", "deepseek", "copilot",
            "gmail", "outlook", "gdrive", "gcalendar", "notion", "canva", "figma", "github", "bing", "duckduckgo",
            "brave", "yahoo", "wikipedia", "translate", "deepl", "gmaps", "speedtest", "steam", "epicgames", "xbox",
            "playstation", "nintendo", "roblox", "gog", "geforcenow", "amazon", "mercadolibre", "aliexpress", "temu",
            "ebay", "shein", "walmart", "etsy",
        ).forEach { brand ->
            assertNotNull("Expected brand vector for $brand", IconMapper.getIcon(brand))
        }
        assertNotNull(IconMapper.getIcon("🎚️"))
        assertTrue(IconMapper.isBase64Icon("data:image/png;base64,iVBORw0KGgo="))
    }

    @Test
    fun `audio_state envelope from Rust server deserializes accurately`() {
        val rustJson = """
            {
              "type": "audio_state",
              "uuid": "client-uuid-1",
              "timestamp": 1700000001000,
              "payload": {
                "pc_volume_percent": 62,
                "pc_muted": true,
                "spotify_volume_percent": 45,
                "spotify_muted": false,
                "spotify_running": true
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.AUDIO_STATE, envelope.type)
        val audio = gson.fromJson(envelope.payload, AudioState::class.java)
        assertEquals(62, audio.pcVolumePercent)
        assertTrue(audio.pcMuted)
        assertEquals(45, audio.spotifyVolumePercent)
        assertFalse(audio.spotifyMuted)
        assertTrue(audio.spotifyRunning)
    }

    @Test
    fun `voicemeeter_state envelope deserializes and maps gain_db to percent`() {
        val rustJson = """
            {
              "type": "voicemeeter_state",
              "uuid": "client-uuid-1",
              "timestamp": 1700000002000,
              "payload": {
                "available": true,
                "connected": true,
                "type_id": 2,
                "type_name": "Voicemeeter Banana",
                "strips": [
                  { "index": 0, "name": "Mic", "is_virtual": false, "gain_db": -30.0, "mute": true, "a1": false, "a2": false, "a3": false, "b1": true, "b2": false },
                  { "index": 3, "name": "VAIO", "is_virtual": true, "gain_db": 0.0, "mute": false, "a1": true, "a2": true, "a3": false, "b1": false, "b2": false },
                  { "index": 4, "name": "AUX", "is_virtual": true, "gain_db": -60.0, "mute": false, "a1": true, "a2": false, "a3": false, "b1": false, "b2": false }
                ],
                "buses": [
                  { "index": 0, "name": "A1", "is_virtual": false, "gain_db": 0.0, "mute": false, "mono": false, "eq": false },
                  { "index": 3, "name": "B1", "is_virtual": true, "gain_db": -6.0, "mute": true, "mono": false, "eq": false }
                ]
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.VOICEMEETER_STATE, envelope.type)
        val vm = gson.fromJson(envelope.payload, VoicemeeterState::class.java)
        assertTrue(vm.available)
        assertTrue(vm.connected)
        assertEquals(2, vm.typeId)
        assertEquals("Voicemeeter Banana", vm.typeName)
        assertEquals(3, vm.strips.size)
        assertEquals(50, vm.strips[0].gainPercent())
        assertTrue(vm.strips[0].mute)
        assertTrue(vm.strips[0].b1)
        assertEquals(100, vm.strips[1].gainPercent())
        assertEquals(0, vm.strips[2].gainPercent())
        assertEquals(2, vm.buses.size)
        assertFalse(vm.buses[0].mute)
        assertEquals(100, vm.buses[0].gainPercent())
        assertTrue(vm.buses[1].mute)
        assertEquals(90, vm.buses[1].gainPercent())
    }

    @Test
    fun `profile voicemeeter volume dock flags serialize with snake_case for Rust and PC`() {
        val profile = Profile(
            id = "prof-vm",
            name = "Streaming",
            iconName = "apps",
            backgroundColor = "#1E1E2E",
            showPcVolumeDock = true,
            showSpotifyVolumeDock = false,
            showVoicemeeterVolumeDock = true,
            voicemeeterDockTarget = "BUSA1",
        )
        val jsonObj = JsonParser.parseString(gson.toJson(profile)).asJsonObject
        assertTrue(jsonObj.get("show_pc_volume_dock").asBoolean)
        assertFalse(jsonObj.get("show_spotify_volume_dock").asBoolean)
        assertTrue(jsonObj.get("show_voicemeeter_volume_dock").asBoolean)
        assertEquals("BUSA1", jsonObj.get("voicemeeter_dock_target").asString)

        val decoded = gson.fromJson(jsonObj, Profile::class.java)
        assertTrue(decoded.showVoicemeeterVolumeDock)
        assertEquals("BUSA1", decoded.voicemeeterDockTarget)
    }

    @Test
    fun `set_active_profile envelope preserves lightweight payload contract`() {
        val raw = """
            {
              "type": "set_active_profile",
              "uuid": "client-uuid-1",
              "timestamp": 1700000003000,
              "payload": {
                "active_profile_id": "prof-gaming"
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(raw, WsEnvelope::class.java)
        assertEquals(MessageTypes.SET_ACTIVE_PROFILE, envelope.type)
        assertEquals("prof-gaming", envelope.payload?.get("active_profile_id")?.asString)
    }

    @Test
    fun `auth_required envelope from Rust server deserializes cleanly`() {
        val raw = """
            {
              "type": "auth_required",
              "uuid": "client-uuid-1",
              "timestamp": 1700000004000,
              "payload": {
                "reason": "invalid_pin"
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(raw, WsEnvelope::class.java)
        assertEquals(MessageTypes.AUTH_REQUIRED, envelope.type)
        assertEquals("invalid_pin", envelope.payload?.get("reason")?.asString)
    }

    @Test
    fun `tiktok_state envelope from Rust server deserializes scenes sources and live flags`() {
        val rustJson = """
            {
              "type": "tiktok_state",
              "uuid": "client-uuid-1",
              "timestamp": 1700000005000,
              "payload": {
                "running": true,
                "connected": true,
                "endpoint": "ws://127.0.0.1:28189",
                "active_scene": "Gameplay",
                "audio_muted": false,
                "mic_muted": true,
                "recording": true,
                "stream_status": 2,
                "scenes": [
                  {
                    "name": "Gameplay",
                    "sources": [
                      {"label": "Camara", "value": "src-cam-1", "visible": true},
                      {"label": "Alertas", "value": "src-alert-2", "visible": false}
                    ]
                  }
                ],
                "error": null
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.TIKTOK_STATE, envelope.type)
        val tt = gson.fromJson(envelope.payload, TikTokLiveStudioState::class.java)
        assertTrue(tt.running)
        assertTrue(tt.connected)
        assertEquals("ws://127.0.0.1:28189", tt.endpoint)
        assertEquals("Gameplay", tt.activeScene)
        assertFalse(tt.audioMuted)
        assertTrue(tt.micMuted)
        assertTrue(tt.recording)
        assertEquals(2, tt.streamStatus)
        assertEquals(1, tt.scenes.size)
        assertEquals(2, tt.scenes[0].sources.size)
        assertTrue(tt.scenes[0].sources[0].visible)
        assertFalse(tt.scenes[0].sources[1].visible)
    }

    @Test
    fun `tiktok_state v141 full payload deserializes mixer soundboard vibes votes camera effects and audio filters`() {
        val rustJson = """
            {
              "type": "tiktok_state",
              "uuid": "client-uuid-1",
              "timestamp": 1700000005500,
              "payload": {
                "running": true,
                "connected": true,
                "active_scene": "Gaming",
                "stream_status": 2,
                "audio_list": [
                  {"id": "aud-1", "name": "Game Audio", "volume": 85, "muted": false, "audio_type": 1}
                ],
                "mic_list": [
                  {"id": "mic-1", "name": "Shure MV7", "volume": 92, "muted": true, "audio_type": 2}
                ],
                "sound_effects": ["Applause", "Airhorn"],
                "current_sound": "Applause",
                "vibes": [{"id": "v1", "name": "Lo-Fi Chill"}],
                "playing_vibe": "v1",
                "vote_types": ["Yes/No", "Custom"],
                "camera_sources": [
                  {"label": "Cam 1", "value": "cam-1", "is_default": true, "active_effect_id": "fx-blur"}
                ],
                "camera_effect_categories": [
                  {"key": "background", "name": "Fondo", "effects": [{"label": "Blur", "value": "fx-blur"}]}
                ],
                "audio_filters": {
                  "devices": [{"label": "Mic Principal", "value": "dev-1"}],
                  "categories": [{"filter_type": "Equalizer", "presets": ["Warm", "Radio"]}],
                  "active_by_device": {"dev-1": {"Equalizer": "Warm"}}
                },
                "highlight_able": true,
                "live_replay_able": true,
                "viewer_wishes_ongoing": true
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        val tt = gson.fromJson(envelope.payload, TikTokLiveStudioState::class.java)
        assertEquals(1, tt.audioList.size)
        assertEquals("Game Audio", tt.audioList[0].name)
        assertEquals(85, tt.audioList[0].volume)
        assertEquals(1, tt.micList.size)
        assertTrue(tt.micList[0].muted)
        assertEquals(listOf("Applause", "Airhorn"), tt.soundEffects)
        assertEquals("Applause", tt.currentSound)
        assertEquals("v1", tt.playingVibe)
        assertEquals(listOf("Yes/No", "Custom"), tt.voteTypes)
        assertEquals("fx-blur", tt.cameraSources[0].activeEffectId)
        assertEquals("Blur", tt.cameraEffectCategories[0].effects[0].label)
        assertEquals("Warm", tt.audioFilters.activeByDevice["dev-1"]?.get("Equalizer"))
        assertTrue(tt.highlightAble)
        assertTrue(tt.liveReplayAble)
        assertTrue(tt.viewerWishesOngoing)
    }

    @Test
    fun `action_result envelope from Rust server deserializes feedback fields`() {
        val rustJson = """
            {
              "type": "action_result",
              "uuid": "client-uuid-1",
              "timestamp": 1700000006000,
              "payload": {
                "ok": false,
                "position": 4,
                "profile_id": "prof-1",
                "action_type": "TIKTOK_LIVE_STUDIO",
                "action_value": "TOGGLE_MIC",
                "message": "TikTok LIVE Studio no conectado"
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.ACTION_RESULT, envelope.type)
        val result = gson.fromJson(envelope.payload, ActionResultEvent::class.java)
        assertFalse(result.ok)
        assertEquals(4, result.position)
        assertEquals("prof-1", result.profileId)
        assertEquals("TIKTOK_LIVE_STUDIO", result.actionType)
        assertEquals("TikTok LIVE Studio no conectado", result.message)
    }

    @Test
    fun `pro fields macro steps ptt and decoupled volume docks serialize in snake_case`() {
        val profile = Profile(
            id = "prof-stream",
            name = "Stream",
            iconName = "stream",
            backgroundColor = "#1A1B26",
            showPcVolumeDock = true,
            showSpotifyVolumeDock = true,
        )
        val button = Button(
            id = "btn-prof-stream-1",
            profileId = "prof-stream",
            position = 1,
            label = "Modo Stream",
            iconName = "stream",
            actionType = "MULTI_ACTION",
            actionValue = "",
            requireConfirmation = true,
            isPushToTalk = false,
            longPressActionType = "MEDIA_CONTROL",
            longPressActionValue = "VOLUME_MUTE",
            macroSteps = listOf(
                MacroStep("OBS_SCENE_SWITCH", "Escena Principal", 200L),
                MacroStep("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", 150L),
            ),
        )
        val ws = Workspace(
            clientUuid = "uuid-pro",
            version = 6L,
            activeProfileId = "prof-stream",
            profiles = listOf(profile),
            buttons = listOf(button),
        )

        val jsonObj = JsonParser.parseString(gson.toJson(ws)).asJsonObject
        val profObj = jsonObj.getAsJsonArray("profiles").get(0).asJsonObject
        assertTrue(profObj.get("show_pc_volume_dock").asBoolean)
        assertTrue(profObj.get("show_spotify_volume_dock").asBoolean)

        val btnObj = jsonObj.getAsJsonArray("buttons").get(0).asJsonObject
        assertTrue(btnObj.get("require_confirmation").asBoolean)
        assertFalse(btnObj.get("is_push_to_talk").asBoolean)
        assertEquals("MEDIA_CONTROL", btnObj.get("long_press_action_type").asString)
        assertEquals("VOLUME_MUTE", btnObj.get("long_press_action_value").asString)
        val stepsArr = btnObj.getAsJsonArray("macro_steps")
        assertEquals(2, stepsArr.size())
        assertEquals(200L, stepsArr.get(0).asJsonObject.get("delay_ms").asLong)

        val pttPayload = ActionTriggerPayload(
            clientUuid = "uuid-pro",
            profileId = "prof-stream",
            position = 2,
            actionType = "TIKTOK_LIVE_STUDIO",
            actionValue = "TOGGLE_MIC",
            event = "down",
            macroSteps = button.macroSteps,
        )
        val pttJson = gson.toJsonTree(pttPayload).asJsonObject
        assertEquals("down", pttJson.get("event").asString)
        assertEquals(2, pttJson.getAsJsonArray("macro_steps").size())

        assertTrue(Button.isDestructiveAction("SYSTEM_COMMAND", "SHUTDOWN"))
        assertTrue(Button.isDestructiveAction("TIKTOK_LIVE_STUDIO", "LIVE_START_END"))
        assertTrue(Button.isDestructiveAction("KEYBOARD_HOTKEY", "ALT+F4"))
        assertFalse(Button.isDestructiveAction("MEDIA_CONTROL", "PLAY_PAUSE"))
    }

    @Test
    fun `system_metrics envelope from Rust server deserializes CPU GPU RAM Net and Disks`() {
        val rustJson = """
            {
              "type": "system_metrics",
              "uuid": "client-uuid-1",
              "timestamp": 1700000007000,
              "payload": {
                "cpu_name": "AMD Ryzen 7 7800X3D",
                "cpu_usage_percent": 34.5,
                "cpu_temp_c": 57.2,
                "cpu_temp_source": "HWiNFO64",
                "cpu_cores": 16,
                "cpu_freq_mhz": 4200,
                "ram_used_mb": 16384,
                "ram_total_mb": 32768,
                "ram_usage_percent": 50.0,
                "gpu_available": true,
                "gpu_name": "NVIDIA GeForce RTX 5060 Ti",
                "gpu_usage_percent": 42.0,
                "gpu_temp_c": 61.0,
                "gpu_vram_used_mb": 4800,
                "gpu_vram_total_mb": 16384,
                "gpu_fan_percent": 45,
                "gpu_power_watts": 135.4,
                "gpu_clock_mhz": 2550,
                "net_download_kbps": 2450.5,
                "net_upload_kbps": 320.2,
                "disks": [
                  { "mount": "C:", "used_gb": 410.5, "total_gb": 931.5, "usage_percent": 44.1 }
                ],
                "uptime_seconds": 7325,
                "process_count": 190,
                "timestamp_ms": 1700000007000
              }
            }
        """.trimIndent()

        val envelope = gson.fromJson(rustJson, WsEnvelope::class.java)
        assertEquals(MessageTypes.SYSTEM_METRICS, envelope.type)
        val m = gson.fromJson(envelope.payload, SystemMetricsState::class.java)
        assertEquals("AMD Ryzen 7 7800X3D", m.cpuName)
        assertEquals(34.5f, m.cpuUsagePercent, 0.01f)
        assertEquals(57.2f, m.cpuTempC!!, 0.01f)
        assertEquals("HWiNFO64", m.cpuTempSource)
        assertEquals(16, m.cpuCores)
        assertEquals(16384L, m.ramUsedMb)
        assertEquals(32768L, m.ramTotalMb)
        assertTrue(m.gpuAvailable)
        assertEquals("NVIDIA GeForce RTX 5060 Ti", m.gpuName)
        assertEquals(61.0f, m.gpuTempC!!, 0.01f)
        assertEquals(45, m.gpuFanPercent)
        assertEquals(135.4f, m.gpuPowerWatts!!, 0.01f)
        assertEquals(2550, m.gpuClockMhz)
        assertEquals(1, m.disks.size)
        assertEquals("C:", m.disks[0].mount)
        assertEquals(7325L, m.uptimeSeconds)
        assertEquals(190, m.processCount)
    }

    @Test
    fun `app language auto detection resolves ES DE PT FR and falls back to EN`() {
        assertEquals(AppLanguage.DE, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale.GERMANY))
        assertEquals(AppLanguage.ES, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale("es", "ES")))
        assertEquals(AppLanguage.PT, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale("pt", "BR")))
        assertEquals(AppLanguage.FR, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale.FRANCE))
        assertEquals(AppLanguage.EN, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.resolveEffective(AppLanguage.AUTO, Locale.JAPAN))

        // Explicit manual override wins over system locale
        assertEquals(AppLanguage.DE, AppLanguage.resolveEffective(AppLanguage.DE, Locale("es", "ES")))

        // Strings match each target language
        assertEquals("de", stringsFor(AppLanguage.AUTO, Locale.GERMANY).languageCode)
        assertEquals("PC-Monitor", stringsFor(AppLanguage.DE).navMonitor)
        assertEquals("Monitor PC", stringsFor(AppLanguage.ES).navMonitor)
        assertEquals("PC Monitor", stringsFor(AppLanguage.EN).navMonitor)
        assertEquals("Moniteur PC", stringsFor(AppLanguage.FR).navMonitor)
        assertEquals("Monitor PC", stringsFor(AppLanguage.PT).navMonitor)
    }

    @Test
    fun `hardware brand detector maps NVIDIA green AMD red and Intel blue`() {
        assertEquals(HardwareBrand.NVIDIA, detectHardwareBrand("NVIDIA GeForce RTX 5060 Ti"))
        assertEquals(HardwareBrand.AMD, detectHardwareBrand("AMD Ryzen 7 7800X3D 8-Core Processor"))
        assertEquals(HardwareBrand.AMD, detectHardwareBrand("AMD Radeon RX 7900 XTX"))
        assertEquals(HardwareBrand.INTEL, detectHardwareBrand("Intel(R) Core(TM) i9-14900K"))
        assertEquals(HardwareBrand.INTEL, detectHardwareBrand("Intel Arc B580"))
        assertEquals(HardwareBrand.GENERIC, detectHardwareBrand("Unknown Device"))
    }

    @Test
    fun `process item deserializes icon_key and task formatting helpers work`() {
        val json = """
            {
                "pid": 4820,
                "name": "chrome.exe",
                "window_title": "StreamDockPro - Chrome",
                "memory_mb": 1536,
                "is_app": true,
                "icon_key": "chrome.exe#1a2b3c4d"
            }
        """.trimIndent()
        val item = gson.fromJson(json, ProcessItem::class.java)
        assertEquals(4820L, item.pid)
        assertEquals("chrome.exe", item.name)
        assertEquals("StreamDockPro - Chrome", item.windowTitle)
        assertEquals(1536L, item.memoryMb)
        assertTrue(item.isApp)
        assertEquals("chrome.exe#1a2b3c4d", item.iconKey)
        assertNull(item.iconData)

        assertEquals("StreamDockPro - Chrome", cleanProcessDisplayTitle(item))
        assertEquals("svchost", cleanProcessDisplayTitle(ProcessItem(pid = 900, name = "svchost.exe")))
        assertEquals("CH", processMonogram("chrome.exe"))
        assertEquals("<1 MB", formatMemoryMb(0L))
        assertEquals("420 MB", formatMemoryMb(420L))
        assertEquals("1.5 GB", formatMemoryMb(1536L))
        assertEquals(
            "¿Seguro que quieres cerrar 'chrome.exe' (PID 4820)?",
            formatKillConfirmation(stringsFor(AppLanguage.ES).tasksKillBody, "chrome.exe", 4820L),
        )
    }

    @Test
    fun `appearance ui styles and dark light theme modes resolve distinct palettes`() {
        assertEquals(AppUiStyle.MAC_STUDIO, AppUiStyle.fromCode("mac_studio"))
        assertEquals(AppUiStyle.GRAPHITE_ZEN, AppUiStyle.fromCode("graphite_zen"))
        assertEquals(AppUiStyle.MAC_STUDIO, AppUiStyle.fromCode("unknown"))

        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode("dark"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromCode("light"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromCode("system"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode(null))

        assertTrue(AppThemeMode.resolveIsDark(AppThemeMode.DARK, systemIsDark = false))
        assertFalse(AppThemeMode.resolveIsDark(AppThemeMode.LIGHT, systemIsDark = true))
        assertTrue(AppThemeMode.resolveIsDark(AppThemeMode.SYSTEM, systemIsDark = true))
        assertFalse(AppThemeMode.resolveIsDark(AppThemeMode.SYSTEM, systemIsDark = false))

        val macDark = streamDockColorsFor(AppUiStyle.MAC_STUDIO, isDark = true)
        val macLight = streamDockColorsFor(AppUiStyle.MAC_STUDIO, isDark = false)
        val zenDark = streamDockColorsFor(AppUiStyle.GRAPHITE_ZEN, isDark = true)
        val zenLight = streamDockColorsFor(AppUiStyle.GRAPHITE_ZEN, isDark = false)

        assertTrue(macDark.isDark)
        assertFalse(macLight.isDark)
        assertTrue(zenDark.isDark)
        assertFalse(zenLight.isDark)

        // Distinct palettes between Option 1 (macOS Studio) and Option 5 (Graphite Zen)
        assertNotEquals(macDark.windowBg, zenDark.windowBg)
        assertNotEquals(macDark.windowBg, macLight.windowBg)
        assertNotEquals(zenDark.windowBg, zenLight.windowBg)
    }

    @Test
    fun `v3 audio mixer and live state payloads deserialize from Rust snake_case`() {
        val mixerJson = """
            {
                "master_volume_percent": 72,
                "master_muted": false,
                "mic_volume_percent": 90,
                "mic_muted": true,
                "default_output_name": "Speakers (Realtek)",
                "outputs": [
                    {"id": "dev-1", "name": "Speakers (Realtek)", "is_default": true},
                    {"id": "dev-2", "name": "Headset (USB)", "is_default": false}
                ],
                "sessions": [
                    {
                        "pid": 1234,
                        "process_name": "Discord.exe",
                        "display_name": "Discord",
                        "volume_percent": 65,
                        "muted": false,
                        "peak_level": 0.42
                    }
                ]
            }
        """.trimIndent()
        val mixer = gson.fromJson(mixerJson, AudioMixerState::class.java)
        assertEquals(72, mixer.masterVolumePercent)
        assertFalse(mixer.masterMuted)
        assertEquals(90, mixer.micVolumePercent)
        assertTrue(mixer.micMuted)
        assertEquals("Speakers (Realtek)", mixer.defaultOutputName)
        assertEquals(2, mixer.outputs.size)
        assertTrue(mixer.outputs[0].isDefault)
        assertEquals(1, mixer.sessions.size)
        assertEquals("Discord.exe", mixer.sessions[0].processName)
        assertEquals(65, mixer.sessions[0].volumePercent)
        assertEquals(0.42f, mixer.sessions[0].peakLevel, 0.001f)

        val liveJson = """
            {
                "local_time": "21:15:09",
                "obs": {
                    "connected": true,
                    "streaming": true,
                    "recording": false,
                    "record_paused": false,
                    "stream_duration_sec": 3665,
                    "record_duration_sec": 0,
                    "current_scene": "Gameplay",
                    "fps": 60.0,
                    "dropped_frames": 2
                },
                "now_playing": {
                    "title": "Midnight City",
                    "artist": "M83",
                    "source_app": "Spotify",
                    "is_playing": true
                },
                "master_volume_percent": 72,
                "master_muted": false,
                "mic_volume_percent": 90,
                "mic_muted": true,
                "default_output_name": "Speakers (Realtek)",
                "cpu_percent": 24.5,
                "ram_percent": 51.2,
                "gpu_percent": 33.8
            }
        """.trimIndent()
        val live = gson.fromJson(liveJson, LiveStateSnapshot::class.java)
        assertEquals("21:15:09", live.localTime)
        assertTrue(live.obs.connected)
        assertTrue(live.obs.streaming)
        assertEquals("Gameplay", live.obs.currentScene)
        assertEquals(3665L, live.obs.streamDurationSec)
        assertEquals("Midnight City", live.nowPlaying.title)
        assertEquals("M83", live.nowPlaying.artist)
        assertTrue(live.nowPlaying.isPlaying)
        assertTrue(live.micMuted)
        assertEquals(33.8f, live.gpuPercent, 0.01f)
    }

    @Test
    fun `v3 button and profile fields round-trip in snake_case`() {
        val profile = Profile(
            id = "p-pro",
            name = "Live Pro",
            iconName = "live",
            backgroundColor = "#12151C",
            pinnedRowEnabled = true,
            autoReturnSeconds = 15,
            autoReturnProfileId = "p-main",
        )
        val button = Button(
            id = "b-pro",
            profileId = "p-pro",
            position = 0,
            label = "Mic",
            iconName = "mic",
            actionType = "AUDIO_MIXER",
            actionValue = "MIC_MUTE_TOGGLE",
            doubleTapActionType = "SOUNDBOARD",
            doubleTapActionValue = "STOP_ALL",
            toggleStateEnabled = true,
            toggleLabel = "Mic OFF",
            toggleColor = "#FF3B30",
            toggleIcon = "mic_off",
            toggleActionValue = "MIC_MUTE_OFF",
            colSpan = 2,
            rowSpan = 1,
            liveWidget = "OBS_STATS",
            folderAutoReturnSec = 10,
        )

        val wsJson = gson.toJson(
            Workspace(
                clientUuid = "uuid-v3",
                version = 30L,
                activeProfileId = "p-pro",
                profiles = listOf(profile),
                buttons = listOf(button),
            ),
        )

        assertTrue(wsJson.contains("\"pinned_row_enabled\":true"))
        assertTrue(wsJson.contains("\"auto_return_seconds\":15"))
        assertTrue(wsJson.contains("\"double_tap_action_type\":\"SOUNDBOARD\""))
        assertTrue(wsJson.contains("\"toggle_state_enabled\":true"))
        assertTrue(wsJson.contains("\"col_span\":2"))
        assertTrue(wsJson.contains("\"live_widget\":\"OBS_STATS\""))

        val decoded = gson.fromJson(wsJson, Workspace::class.java)
        assertEquals(1, decoded.profiles.size)
        assertTrue(decoded.profiles[0].pinnedRowEnabled)
        assertEquals(15, decoded.profiles[0].autoReturnSeconds)
        assertEquals("p-main", decoded.profiles[0].autoReturnProfileId)

        val decodedBtn = decoded.buttons[0]
        assertEquals("SOUNDBOARD", decodedBtn.doubleTapActionType)
        assertEquals("STOP_ALL", decodedBtn.doubleTapActionValue)
        assertTrue(decodedBtn.toggleStateEnabled)
        assertEquals("Mic OFF", decodedBtn.toggleLabel)
        assertEquals("#FF3B30", decodedBtn.toggleColor)
        assertEquals(2, decodedBtn.colSpan)
        assertEquals("OBS_STATS", decodedBtn.liveWidget)
        assertEquals(10, decodedBtn.folderAutoReturnSec)
    }

    @Test
    fun profileAutoSwitchButtonIds_roundTripAndBackwardsCompatible() {
        val profile = Profile(
            id = "p-stream",
            name = "Stream",
            autoSwitchProcess = null,
            autoSwitchButtonIds = listOf("btn-home-0", "btn-home-3"),
            iconName = "live_tv",
            backgroundColor = "#1E1E2E",
        )
        val ws = Workspace(
            clientUuid = "uuid-btn-switch",
            version = 31L,
            activeProfileId = "p-stream",
            profiles = listOf(profile),
            buttons = emptyList(),
        )
        val json = gson.toJson(ws)
        assertTrue(json.contains("\"auto_switch_button_ids\":[\"btn-home-0\",\"btn-home-3\"]"))

        val decoded = gson.fromJson(json, Workspace::class.java)
        assertEquals(listOf("btn-home-0", "btn-home-3"), decoded.profiles[0].autoSwitchButtonIds)
    }

    @Test
    fun pinProof_hmacSha256_matchesRustAndWebServerFormat() {
        // Verify MessageTypes.AUTH_CHALLENGE matches server protocol
        assertEquals("auth_challenge", MessageTypes.AUTH_CHALLENGE)

        // Verify deterministic HMAC-SHA256(key = pin.trim(), msg = "$nonce:$clientUuid")
        val proof = com.streamdock.pro.network.websocket.WebSocketClient.computePinProof(
            pin = "482915",
            nonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
            clientUuid = "android-uuid-123",
        )
        assertEquals(64, proof.length)
        // Trimmed PIN must produce identical proof
        val proofWithSpaces = com.streamdock.pro.network.websocket.WebSocketClient.computePinProof(
            pin = " 482915 ",
            nonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
            clientUuid = "android-uuid-123",
        )
        assertEquals(proof, proofWithSpaces)

        // Different PIN, nonce, or client UUID must produce a different digest
        val wrongPinProof = com.streamdock.pro.network.websocket.WebSocketClient.computePinProof(
            pin = "000000",
            nonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
            clientUuid = "android-uuid-123",
        )
        assertNotEquals(proof, wrongPinProof)
    }

    @Test
    fun deviceProof_hmacSha256_isDomainSeparatedAndMatchesRustFormat() {
        val token = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val nonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val clientUuid = "android-uuid-123"

        val deviceProof = com.streamdock.pro.network.websocket.WebSocketClient.computeDeviceProof(
            deviceToken = token,
            nonce = nonce,
            clientUuid = clientUuid,
        )
        assertEquals(64, deviceProof.length)

        // Must be domain-separated from pin_proof even if the same secret key is passed
        val pinProofSameKey = com.streamdock.pro.network.websocket.WebSocketClient.computePinProof(
            pin = token,
            nonce = nonce,
            clientUuid = clientUuid,
        )
        assertNotEquals(deviceProof, pinProofSameKey)

        // Different nonce or client UUID produces a different proof
        val differentNonceProof = com.streamdock.pro.network.websocket.WebSocketClient.computeDeviceProof(
            deviceToken = token,
            nonce = "ffffffffffffffffffffffffffffffff",
            clientUuid = clientUuid,
        )
        assertNotEquals(deviceProof, differentNonceProof)
    }

    @Test
    fun lanTlsPinning_normalizesAndDetectsSecurityFailures() {
        val rawColon = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:" +
            "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        val normalized = com.streamdock.pro.network.websocket.LanTlsPinning.normalizeFingerprint(rawColon)
        assertEquals(64, normalized?.length)
        assertEquals("aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899", normalized)
        assertNull(com.streamdock.pro.network.websocket.LanTlsPinning.normalizeFingerprint("not-hex"))
        assertNull(com.streamdock.pro.network.websocket.LanTlsPinning.normalizeFingerprint("1234"))

        val digest = com.streamdock.pro.network.websocket.LanTlsPinning.computeSha256Hex("hello".toByteArray())
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", digest)

        assertTrue(
            com.streamdock.pro.network.websocket.LanTlsPinning.isTlsSecurityFailure(
                RuntimeException(java.security.cert.CertificateException("mismatch")),
            ),
        )
        assertFalse(
            com.streamdock.pro.network.websocket.LanTlsPinning.isTlsSecurityFailure(
                java.net.ConnectException("Connection refused"),
            ),
        )
    }
}
