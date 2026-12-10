package com.streamdock.pro

import com.google.gson.JsonParser
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.data.repository.StreamDockRepository
import com.streamdock.pro.network.dto.ActionTriggerPayload
import com.streamdock.pro.network.dto.AudioState
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.dto.VoicemeeterState
import com.streamdock.pro.network.dto.WsEnvelope
import com.streamdock.pro.ui.components.IconMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(vm.buses[1].mute)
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
}
