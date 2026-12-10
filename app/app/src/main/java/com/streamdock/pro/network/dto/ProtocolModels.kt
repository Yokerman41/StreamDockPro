package com.streamdock.pro.network.dto

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import kotlin.math.roundToInt

data class WsEnvelope(
    val type: String,
    val uuid: String?,
    val timestamp: Long? = System.currentTimeMillis(),
    val payload: JsonObject? = null
)

// Tipos de mensaje constantes
object MessageTypes {
    const val REGISTER_CLIENT = "register_client"
    const val REGISTER_ACK = "register_ack"
    const val AUTH_REQUIRED = "auth_required"
    const val ACTION = "action"
    const val DB_SYNC = "db_sync"
    const val DB_SYNC_ACK = "db_sync_ack"
    const val SET_ACTIVE_PROFILE = "set_active_profile"

    // OBS Specific
    const val OBS_GET_SCENES = "obs_get_scenes"
    const val OBS_SCENES_LIST = "obs_scenes_list"

    // Task Manager Specific
    const val GET_PROCESSES = "get_processes"
    const val PROCESS_LIST = "process_list"
    const val KILL_PROCESS = "kill_process"

    // Audio & Voicemeeter Live State
    const val GET_AUDIO_STATE = "get_audio_state"
    const val AUDIO_STATE = "audio_state"
    const val VOICEMEETER_GET_STATE = "voicemeeter_get_state"
    const val VOICEMEETER_STATE = "voicemeeter_state"
    const val VOICEMEETER_SET_PARAM = "voicemeeter_set_param"

    // TikTok LIVE Studio
    const val TIKTOK_GET_STATE = "tiktok_get_state"
    const val TIKTOK_STATE = "tiktok_state"
}

data class ActionTriggerPayload(
    val clientUuid: String,
    val profileId: String,
    val position: Int,
    val actionType: String,
    val actionValue: String
)

data class ProcessItem(
    val pid: Long,
    val name: String,
    @SerializedName("window_title")
    val windowTitle: String? = null,
    @SerializedName("memory_mb")
    val memoryMb: Long = 0,
    @SerializedName("is_app")
    val isApp: Boolean = false
)

data class AudioState(
    @SerializedName("pc_volume_percent")
    val pcVolumePercent: Int = 80,
    @SerializedName("pc_muted")
    val pcMuted: Boolean = false,
    @SerializedName("spotify_volume_percent")
    val spotifyVolumePercent: Int = 85,
    @SerializedName("spotify_muted")
    val spotifyMuted: Boolean = false,
    @SerializedName("spotify_running")
    val spotifyRunning: Boolean = false,
)

data class VoicemeeterStrip(
    val index: Int = 0,
    val name: String = "",
    @SerializedName("is_virtual")
    val isVirtual: Boolean = false,
    @SerializedName("gain_db")
    val gainDb: Float = 0f,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val mono: Boolean = false,
    val a1: Boolean = false,
    val a2: Boolean = false,
    val a3: Boolean = false,
    val b1: Boolean = false,
    val b2: Boolean = false,
) {
    /** Convierte ganancia dB de Voicemeeter (-60..0 dB) a porcentaje 0..100%. */
    fun gainPercent(): Int = ((gainDb + 60f) / 60f * 100f).roundToInt().coerceIn(0, 100)
}

data class VoicemeeterBus(
    val index: Int = 0,
    val name: String = "",
    @SerializedName("is_virtual")
    val isVirtual: Boolean = false,
    @SerializedName("gain_db")
    val gainDb: Float = 0f,
    val mute: Boolean = false,
    val mono: Boolean = false,
    val eq: Boolean = false,
)

data class VoicemeeterState(
    val available: Boolean = false,
    val connected: Boolean = false,
    @SerializedName("type_id")
    val typeId: Int = 0,
    @SerializedName("type_name")
    val typeName: String = "",
    val strips: List<VoicemeeterStrip> = emptyList(),
    val buses: List<VoicemeeterBus> = emptyList(),
)

data class TikTokSource(
    val label: String = "",
    val value: String = "",
    val visible: Boolean = true,
)

data class TikTokScene(
    val name: String = "",
    val sources: List<TikTokSource> = emptyList(),
)

data class TikTokLiveStudioState(
    val running: Boolean = false,
    val connected: Boolean = false,
    val endpoint: String? = null,
    @SerializedName("active_scene")
    val activeScene: String? = null,
    @SerializedName("audio_muted")
    val audioMuted: Boolean = false,
    @SerializedName("mic_muted")
    val micMuted: Boolean = false,
    val recording: Boolean = false,
    @SerializedName("stream_status")
    val streamStatus: Int = 0,
    val scenes: List<TikTokScene> = emptyList(),
    val error: String? = null,
)
