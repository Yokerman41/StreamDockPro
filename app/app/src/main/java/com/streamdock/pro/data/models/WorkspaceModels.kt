package com.streamdock.pro.data.models

import com.streamdock.pro.data.repository.StreamDockRepository

data class MacroStep(
    val actionType: String = "KEYBOARD_HOTKEY",
    val actionValue: String = "",
    val delayMs: Long = 150L,
)

data class Button(
    val id: String,
    val profileId: String,
    val position: Int,
    val label: String,
    val iconName: String,
    val iconTint: String? = null,
    val backgroundColor: String? = null,
    val fontSize: Int? = null,
    val actionType: String,
    val actionValue: String,
    val isPressed: Boolean = false,
    val isActiveState: Boolean = false,
    val requireConfirmation: Boolean = false,
    val isPushToTalk: Boolean = false,
    val longPressActionType: String? = null,
    val longPressActionValue: String? = null,
    val doubleTapActionType: String? = null,
    val doubleTapActionValue: String? = null,
    val toggleStateEnabled: Boolean = false,
    val toggleLabel: String? = null,
    val toggleColor: String? = null,
    val toggleIcon: String? = null,
    val toggleActionValue: String? = null,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val liveWidget: String? = null,
    val folderAutoReturnSec: Int = 0,
    val macroSteps: List<MacroStep> = emptyList(),
    // Rotary Dial widget fields
    val widgetKind: String = "button",
    val dialMin: Int = 0,
    val dialMax: Int = 100,
    val dialStep: Int = 5,
    val dialValue: Int = 50,
    val dialUnit: String = "%",
    val dialTarget: String = "",
    val dialPressActionType: String? = null,
    val dialPressActionValue: String? = null,
) {
    companion object {
        fun isDestructiveAction(actionType: String?, actionValue: String?): Boolean {
            val type = actionType?.trim()?.uppercase().orEmpty()
            val value = actionValue?.trim()?.uppercase().orEmpty()
            return (type == "SYSTEM_COMMAND" && (value in setOf("SHUTDOWN", "REBOOT", "SLEEP") || value.startsWith("KILL_PROCESS:"))) ||
                (type == "KEYBOARD_HOTKEY" && value == "ALT+F4") ||
                (type == "TIKTOK_LIVE_STUDIO" && value == "LIVE_START_END") ||
                (type == "OBS_SCENE_SWITCH" && value in setOf("START_STREAM", "STOP_STREAM", "TOGGLE_STREAM"))
        }
    }
}

data class CustomVolumeBar(
    val id: String = "",
    val kind: String = "output",
    val target: String = "",
    val label: String = "",
    val color: String = "#3B82F6",
)

data class Profile(
    val id: String,
    val name: String,
    val autoSwitchProcess: String? = null,
    val autoSwitchButtonIds: List<String> = emptyList(),
    val isDefault: Boolean = false,
    val iconName: String,
    val backgroundColor: String,
    val gridRows: Int = StreamDockRepository.DEFAULT_ROWS,
    val gridCols: Int = StreamDockRepository.DEFAULT_COLS,
    val showPcVolumeDock: Boolean = false,
    val showSpotifyVolumeDock: Boolean = false,
    val showVoicemeeterVolumeDock: Boolean = false,
    val voicemeeterDockTarget: String = "STRIP0",
    val pinnedRowEnabled: Boolean = false,
    val autoReturnSeconds: Int = 0,
    val autoReturnProfileId: String? = null,
    val customVolumeBars: List<CustomVolumeBar> = emptyList(),
)

data class Workspace(
    val clientUuid: String,
    val version: Long,
    val activeProfileId: String,
    val gridRows: Int = StreamDockRepository.DEFAULT_ROWS,
    val gridCols: Int = StreamDockRepository.DEFAULT_COLS,
    val profiles: List<Profile>,
    val buttons: List<Button>,
)
