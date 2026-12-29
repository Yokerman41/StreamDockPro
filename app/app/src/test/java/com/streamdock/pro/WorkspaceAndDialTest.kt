package com.streamdock.pro

import com.google.gson.JsonParser
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button
import com.streamdock.pro.data.models.CustomVolumeBar
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.data.repository.StreamDockRepository
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.WsEnvelope
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.components.CoherentDialCatalog
import com.streamdock.pro.ui.components.computeDeckGridPlacements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun `parseWorkspaceJson handles v3_1_0 server db_sync missing auto_switch_button_ids and dial fields`() {
        // Exact shape sent by PC Server v3.1.0 when a new profile is created on PC and broadcast over Wi-Fi
        val v310WorkspaceJson = """
            {
              "client_uuid": "bf76f4a0-949e-4937-adf5-2c99b10d19c1",
              "version": 2651,
              "active_profile_id": "prof-new-pc",
              "grid_rows": 5,
              "grid_cols": 4,
              "profiles": [
                {
                  "id": "prof-main",
                  "name": "Principal",
                  "auto_switch_process": "",
                  "is_default": true,
                  "icon_name": "home",
                  "background_color": "#1E1E2E",
                  "grid_rows": 4,
                  "grid_cols": 5,
                  "show_pc_volume_dock": false,
                  "show_spotify_volume_dock": false,
                  "show_voicemeeter_volume_dock": false,
                  "voicemeeter_dock_target": "STRIP0",
                  "pinned_row_enabled": false,
                  "auto_return_seconds": 0,
                  "auto_return_profile_id": "",
                  "custom_volume_bars": []
                },
                {
                  "id": "prof-new-pc",
                  "name": "mns4",
                  "auto_switch_process": null,
                  "is_default": false,
                  "icon_name": "apps",
                  "background_color": "#1E1E2E",
                  "grid_rows": 5,
                  "grid_cols": 4,
                  "show_pc_volume_dock": false,
                  "show_spotify_volume_dock": false,
                  "show_voicemeeter_volume_dock": false,
                  "voicemeeter_dock_target": "STRIP0",
                  "pinned_row_enabled": false,
                  "auto_return_seconds": 0,
                  "auto_return_profile_id": null,
                  "custom_volume_bars": []
                }
              ],
              "buttons": [
                {
                  "id": "btn-prof-new-pc-0",
                  "profile_id": "prof-new-pc",
                  "position": 0,
                  "label": "",
                  "icon_name": "none",
                  "background_color": "#1E1E2E",
                  "action_type": "NONE",
                  "action_value": "",
                  "col_span": 1,
                  "row_span": 1,
                  "macro_steps": []
                }
              ]
            }
        """.trimIndent()

        val parsed = StreamDockRepository.parseWorkspaceJson(
            clientUuid = "bf76f4a0-949e-4937-adf5-2c99b10d19c1",
            json = JsonParser.parseString(v310WorkspaceJson),
        )
        assertNotNull(parsed)
        assertEquals(2651L, parsed!!.version)
        assertEquals("prof-new-pc", parsed.activeProfileId)
        assertEquals(2, parsed.profiles.size)
        assertEquals("mns4", parsed.profiles[1].name)
        assertEquals(emptyList<String>(), parsed.profiles[1].autoSwitchButtonIds)
        assertNull(parsed.profiles[1].autoSwitchProcess)
        assertNull(parsed.profiles[1].autoReturnProfileId)
        assertEquals(1, parsed.buttons.size)
        assertEquals("button", parsed.buttons[0].widgetKind)
        assertEquals("%", parsed.buttons[0].dialUnit)
    }

    @Test
    fun `parseWorkspaceJson tolerates missing optional profile fields and preserves previous grid dimensions`() {
        val previous = Workspace(
            clientUuid = "client-1",
            version = 10,
            activeProfileId = "prof-1",
            gridRows = 4,
            gridCols = 5,
            profiles = listOf(
                Profile(
                    id = "prof-1",
                    name = "Custom",
                    isDefault = true,
                    iconName = "home",
                    backgroundColor = "#1A1B26",
                    gridRows = 3,
                    gridCols = 6,
                ),
            ),
            buttons = emptyList(),
        )
        val minimalServerJson = """
            {
              "client_uuid": null,
              "version": 11,
              "active_profile_id": null,
              "grid_rows": 5,
              "grid_cols": 4,
              "profiles": [
                { "id": "prof-1", "name": "Custom" },
                { "id": "prof-2", "name": "Nuevo desde PC", "grid_rows": 2, "grid_cols": 3 }
              ],
              "buttons": null
            }
        """.trimIndent()

        val parsed = StreamDockRepository.parseWorkspaceJson(
            clientUuid = "client-1",
            json = JsonParser.parseString(minimalServerJson),
            previous = previous,
        )
        assertNotNull(parsed)
        assertEquals("client-1", parsed!!.clientUuid)
        assertEquals("prof-1", parsed.activeProfileId)
        assertEquals(2, parsed.profiles.size)
        assertEquals(3, parsed.profiles[0].gridRows)
        assertEquals(6, parsed.profiles[0].gridCols)
        assertEquals(2, parsed.profiles[1].gridRows)
        assertEquals(3, parsed.profiles[1].gridCols)
        assertEquals("STRIP0", parsed.profiles[1].voicemeeterDockTarget)
        assertTrue(parsed.profiles[1].customVolumeBars.isEmpty())
        assertTrue(parsed.buttons.isEmpty())
    }

    @Test
    fun `parseEnvelopeJson handles client_list array payload without throwing`() {
        val raw = """
            {
              "type": "client_list",
              "uuid": null,
              "timestamp": 1798125585967,
              "payload": [
                {"display_name": "Xiaomi Redmi Note 9S", "status": "Online", "uuid": "bf76f4a0-949e-4937-adf5-2c99b10d19c1"}
              ]
            }
        """.trimIndent()

        val envelope = WebSocketClient.parseEnvelopeJson(raw)
        assertNotNull(envelope)
        assertEquals("client_list", envelope!!.type)
        assertNull(envelope.uuid)
        assertNull(envelope.payload)
    }

    @Test
    fun `computeDeckGridPlacements expands right-edge and bottom-right corner buttons into nearest free cells`() {
        // 4 rows x 5 cols (20 slots: #1..#20, 0-based 0..19)
        // User's exact scenarios:
        // - #10 (pos=9, r=1, c=4) with colSpan=2 -> expands LEFT into #9 (pos=8) + #10 (pos=9)
        // - #20 (pos=19, r=3, c=4) with 2x2 -> expands LEFT & UP into #14 (13), #15 (14), #19 (18), #20 (19)
        val buttons = mapOf(
            9 to Button(
                id = "btn-9",
                profileId = "p1",
                position = 9,
                label = "Right Edge Wide",
                iconName = "none",
                actionType = "HOTKEY",
                actionValue = "F1",
                colSpan = 2,
                rowSpan = 1,
            ),
            19 to Button(
                id = "btn-19",
                profileId = "p1",
                position = 19,
                label = "Corner 2x2",
                iconName = "spotify",
                actionType = "MEDIA_CONTROL",
                actionValue = "VOLUME_SLIDER_SPOTIFY",
                colSpan = 2,
                rowSpan = 2,
            ),
        )

        val placements = computeDeckGridPlacements(
            displayRows = 4,
            displayCols = 5,
            buttonsByPos = buttons,
        )
        val byPos = placements.associateBy { it.position }

        // #10 (pos 9) keeps its original position=9, renders at (r=1, c=3..4), absorbs #9 (pos 8)
        assertEquals(1, byPos[9]?.row)
        assertEquals(3, byPos[9]?.col)
        assertEquals(2, byPos[9]?.colSpan)
        assertEquals(1, byPos[9]?.rowSpan)
        assertNull(byPos[8])

        // #20 (pos 19) keeps its original position=19, renders at (r=2..3, c=3..4), absorbs #14(13), #15(14), #19(18)
        assertEquals(2, byPos[19]?.row)
        assertEquals(3, byPos[19]?.col)
        assertEquals(2, byPos[19]?.colSpan)
        assertEquals(2, byPos[19]?.rowSpan)
        assertNull(byPos[13])
        assertNull(byPos[14])
        assertNull(byPos[18])

        assertEquals(20, placements.sumOf { it.colSpan * it.rowSpan })

        // Shrinking #20 back to 1x1 returns it to its original slot (r=3, c=4) and restores #14, #15, #19
        val reverted = computeDeckGridPlacements(
            displayRows = 4,
            displayCols = 5,
            buttonsByPos = buttons + (19 to buttons[19]!!.copy(colSpan = 1, rowSpan = 1)),
        ).associateBy { it.position }
        assertEquals(3, reverted[19]?.row)
        assertEquals(4, reverted[19]?.col)
        assertEquals(1, reverted[19]?.colSpan)
        assertEquals(1, reverted[19]?.rowSpan)
        assertNotNull(reverted[13])
        assertNotNull(reverted[14])
        assertNotNull(reverted[18])
    }

    @Test
    fun `computeDeckGridPlacements expands around configured neighbors without overwriting them`() {
        val buttons = mapOf(
            // #15 (pos=14, r=2, c=4) asks for 1x3 in 4x5 -> takes rows 1..3 (#10, #15, #20)
            14 to Button(
                id = "btn-14",
                profileId = "p1",
                position = 14,
                label = "Spotify Tall",
                iconName = "spotify",
                actionType = "MEDIA_CONTROL",
                actionValue = "VOLUME_SLIDER_SPOTIFY",
                colSpan = 1,
                rowSpan = 3,
            ),
            // #8 (pos=7, r=1, c=2) asks for 2x1, while #9 (pos=8, r=1, c=3) is configured -> expands LEFT into #7 (pos=6)
            7 to Button(
                id = "btn-7",
                profileId = "p1",
                position = 7,
                label = "Blocked Right",
                iconName = "none",
                actionType = "HOTKEY",
                actionValue = "F2",
                colSpan = 2,
                rowSpan = 1,
            ),
            8 to Button(
                id = "btn-8",
                profileId = "p1",
                position = 8,
                label = "Obstacle",
                iconName = "none",
                actionType = "HOTKEY",
                actionValue = "F3",
                colSpan = 1,
                rowSpan = 1,
            ),
        )

        val placements = computeDeckGridPlacements(
            displayRows = 4,
            displayCols = 5,
            buttonsByPos = buttons,
        )
        val byPos = placements.associateBy { it.position }

        // #15 gets full 1x3 spanning rows 1..3 at col 4
        assertEquals(1, byPos[14]?.row)
        assertEquals(4, byPos[14]?.col)
        assertEquals(1, byPos[14]?.colSpan)
        assertEquals(3, byPos[14]?.rowSpan)
        assertNull(byPos[9])
        assertNull(byPos[19])

        // #8 expands left into #7 (pos=6) without touching #9 (pos=8)
        assertEquals(1, byPos[7]?.row)
        assertEquals(1, byPos[7]?.col)
        assertEquals(2, byPos[7]?.colSpan)
        assertNull(byPos[6])
        assertNotNull(byPos[8])
        assertEquals(1, byPos[8]?.colSpan)

        assertEquals(20, placements.sumOf { it.colSpan * it.rowSpan })
    }
}
