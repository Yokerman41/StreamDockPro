package com.streamdock.pro

import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button
import com.streamdock.pro.data.models.CustomVolumeBar
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.data.repository.StreamDockRepository
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.WsEnvelope
import com.streamdock.pro.ui.components.CoherentDialCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceAndDialTest {

    private val gson = GsonProvider.gson

    @Test
    fun `button colSpan 1 through 4 survives Gson roundtrip without truncation`() {
        for (span in 1..4) {
            val btn = Button(
                id = "btn-span-$span",
                profileId = "prof-1",
                position = span - 1,
                label = "Span ${span}x1",
                iconName = "grid",
                actionType = "OBS_SCENE_SWITCH",
                actionValue = "SCENE:Main",
                colSpan = span,
                rowSpan = 1,
            )
            val json = gson.toJson(btn)
            val restored = gson.fromJson(json, Button::class.java)
            assertEquals("colSpan $span must be preserved", span, restored.colSpan)
            assertEquals(1, restored.rowSpan)
        }
    }

    @Test
    fun `workspace with custom volume bars, autoSwitchButtonIds and macros roundtrips cleanly`() {
        val profile = Profile(
            id = "prof-stream",
            name = "Live",
            autoSwitchProcess = "obs64.exe",
            autoSwitchButtonIds = listOf("btn-a", "btn-b"),
            isDefault = true,
            iconName = "stream",
            backgroundColor = "#111827",
            gridRows = 4,
            gridCols = 5,
            customVolumeBars = listOf(
                CustomVolumeBar(
                    id = "vol-1",
                    kind = "app",
                    target = "Discord.exe",
                    label = "Discord",
                    color = "#5865F2",
                ),
            ),
        )
        val macroButton = Button(
            id = "btn-macro",
            profileId = "prof-stream",
            position = 0,
            label = "Go Live",
            iconName = "live",
            actionType = "MACRO",
            actionValue = "",
            colSpan = 3,
            macroSteps = listOf(
                MacroStep(actionType = "OBS_SCENE_SWITCH", actionValue = "SCENE:Intro", delayMs = 200),
                MacroStep(actionType = "OBS_SCENE_SWITCH", actionValue = "START_STREAM", delayMs = 0),
            ),
        )
        val workspace = Workspace(
            clientUuid = "android-1",
            version = 7,
            activeProfileId = "prof-stream",
            gridRows = 4,
            gridCols = 5,
            profiles = listOf(profile),
            buttons = listOf(macroButton),
        )

        val serialized = gson.toJson(workspace)
        val restored = gson.fromJson(serialized, Workspace::class.java)

        assertEquals(7L, restored.version)
        assertEquals(1, restored.profiles.size)
        assertEquals(listOf("btn-a", "btn-b"), restored.profiles[0].autoSwitchButtonIds)
        assertEquals(1, restored.profiles[0].customVolumeBars.size)
        assertEquals("Discord.exe", restored.profiles[0].customVolumeBars[0].target)
        assertEquals(3, restored.buttons[0].colSpan)
        assertEquals(2, restored.buttons[0].macroSteps.size)
        assertEquals(200, restored.buttons[0].macroSteps[0].delayMs)
    }

    @Test
    fun `rate_limited auth_required envelope from Rust server deserializes cleanly`() {
        val raw = """
            {
              "type": "auth_required",
              "uuid": "android-1",
              "timestamp": 1734700000000,
              "payload": {
                "reason": "rate_limited",
                "retry_after_secs": 45
              }
            }
        """.trimIndent()

        val env = gson.fromJson(raw, WsEnvelope::class.java)
        assertEquals("auth_required", env.type)
        val payloadObj = env.payload?.asJsonObject
        assertNotNull(payloadObj)
        assertEquals("rate_limited", payloadObj!!.get("reason").asString)
        assertEquals(45, payloadObj.get("retry_after_secs").asInt)
    }

    @Test
    fun `rotary dial button roundtrips with Rust snake_case JSON fields`() {
        val dial = Button(
            id = "dial-1",
            profileId = "prof-1",
            position = 2,
            label = "Zoom",
            iconName = "zoom_in",
            actionType = "NONE",
            actionValue = "",
            widgetKind = "dial",
            dialMin = 10,
            dialMax = 400,
            dialStep = 10,
            dialValue = 120,
            dialUnit = "%",
            dialTarget = "ZOOM",
            dialPressActionType = "KEYBOARD_HOTKEY",
            dialPressActionValue = "CTRL+0",
        )
        val json = gson.toJson(dial)
        assertTrue(json.contains("\"widget_kind\":\"dial\""))
        assertTrue(json.contains("\"dial_min\":10"))
        assertTrue(json.contains("\"dial_max\":400"))
        assertTrue(json.contains("\"dial_step\":10"))
        assertTrue(json.contains("\"dial_value\":120"))
        assertTrue(json.contains("\"dial_unit\":\"%\""))
        assertTrue(json.contains("\"dial_target\":\"ZOOM\""))
        assertTrue(json.contains("\"dial_press_action_type\":\"KEYBOARD_HOTKEY\""))
        assertTrue(json.contains("\"dial_press_action_value\":\"CTRL+0\""))

        val restored = gson.fromJson(json, Button::class.java)
        assertEquals("dial", restored.widgetKind)
        assertEquals(10, restored.dialMin)
        assertEquals(400, restored.dialMax)
        assertEquals(10, restored.dialStep)
        assertEquals(120, restored.dialValue)
        assertEquals("%", restored.dialUnit)
        assertEquals("ZOOM", restored.dialTarget)
        assertEquals("KEYBOARD_HOTKEY", restored.dialPressActionType)
        assertEquals("CTRL+0", restored.dialPressActionValue)
    }

    @Test
    fun `action-less rotary dial tile counts as configured`() {
        val dialOnly = Button(
            id = "dial-only",
            profileId = "prof-1",
            position = 5,
            label = "",
            iconName = "none",
            backgroundColor = "#1E1E2E",
            actionType = "NONE",
            actionValue = "",
            widgetKind = "dial",
            dialTarget = "SCRUB",
        )
        assertTrue(StreamDockRepository.isButtonConfigured(dialOnly))
        assertFalse(StreamDockRepository.isButtonConfigured(dialOnly.copy(widgetKind = "button")))
    }

    @Test
    fun `coherentDialCatalog only exposes the 5 Editing, Navigation and Design presets`() {
        val keys = CoherentDialCatalog.presets.map { it.key }
        assertEquals(listOf("SCRUB", "ZOOM", "SCROLL", "TAB_SWITCH", "BRUSH_SIZE"), keys)
        assertEquals("SCRUB", CoherentDialCatalog.parsePresetKey(""))
        assertEquals("SCRUB", CoherentDialCatalog.parsePresetKey("SCRUB"))
        assertEquals("ZOOM", CoherentDialCatalog.parsePresetKey("ZOOM"))
        assertEquals("SCROLL", CoherentDialCatalog.parsePresetKey("SCROLL"))
        assertEquals("SCROLL", CoherentDialCatalog.parsePresetKey("MOUSE_SCROLL"))
        assertEquals("TAB_SWITCH", CoherentDialCatalog.parsePresetKey("TAB_SWITCH"))
        assertEquals("BRUSH_SIZE", CoherentDialCatalog.parsePresetKey("BRUSH_SIZE"))
        // Legacy or removed targets fall back cleanly to SCRUB
        assertEquals("SCRUB", CoherentDialCatalog.parsePresetKey("MASTER_VOLUME"))
        assertEquals("SCRUB", CoherentDialCatalog.parsePresetKey("UNDO_REDO"))
        assertEquals("SCRUB", CoherentDialCatalog.parsePresetKey("OBS_VOL:Mic/Aux"))
    }

    @Test
    fun `dial message type constants match Rust WebSocket protocol`() {
        assertEquals("dial_rotate", MessageTypes.DIAL_ROTATE)
        assertEquals("dial_press", MessageTypes.DIAL_PRESS)
        assertEquals("dial_state_update", MessageTypes.DIAL_STATE_UPDATE)
    }
}
