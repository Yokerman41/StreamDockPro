package com.streamdock.pro.network.dto

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import com.streamdock.pro.data.models.MacroStep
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
    const val AUTH_CHALLENGE = "auth_challenge"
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

    // Action execution feedback
    const val ACTION_RESULT = "action_result"

    // System Hardware Monitor
    const val GET_SYSTEM_METRICS = "get_system_metrics"
    const val SYSTEM_METRICS = "system_metrics"

    // Localization
    const val SET_LANGUAGE = "set_language"

    // v3.0 Per-App Audio Mixer, Live State & Pairing
    const val GET_AUDIO_MIXER = "get_audio_mixer"
    const val AUDIO_MIXER_STATE = "audio_mixer_state"
    const val SET_APP_VOLUME = "set_app_volume"
    const val TOGGLE_APP_MUTE = "toggle_app_mute"
    const val TOGGLE_MIC_MUTE = "toggle_mic_mute"
    const val SET_MIC_VOLUME = "set_mic_volume"
    const val SET_AUDIO_OUTPUT = "set_audio_output"
    const val CYCLE_AUDIO_OUTPUT = "cycle_audio_output"
    const val SET_AUDIO_INPUT = "set_audio_input"
    const val CYCLE_AUDIO_INPUT = "cycle_audio_input"
    const val SET_DEVICE_VOLUME = "set_device_volume"
    const val TOGGLE_DEVICE_MUTE = "toggle_device_mute"
    const val GET_LIVE_STATE = "get_live_state"
    const val LIVE_STATE = "live_state"
    const val PAIRING_PENDING = "pairing_pending"

    // Rotary Dial widgets
    const val DIAL_ROTATE = "dial_rotate"
    const val DIAL_PRESS = "dial_press"
    const val DIAL_STATE_UPDATE = "dial_state_update"
}

data class ActionResultEvent(
    val ok: Boolean = true,
    val position: Int? = null,
    @SerializedName("profile_id")
    val profileId: String? = null,
    @SerializedName("action_type")
    val actionType: String = "",
    @SerializedName("action_value")
    val actionValue: String = "",
    val message: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

data class ActionTriggerPayload(
    val clientUuid: String,
    val profileId: String,
    val position: Int,
    val actionType: String,
    val actionValue: String,
    val event: String? = null,
    @SerializedName("macro_steps")
    val macroSteps: List<MacroStep>? = null,
)

data class ProcessItem(
    val pid: Long,
    val name: String,
    @SerializedName("window_title")
    val windowTitle: String? = null,
    @SerializedName("memory_mb")
    val memoryMb: Long = 0,
    @SerializedName("is_app")
    val isApp: Boolean = false,
    @SerializedName("icon_key")
    val iconKey: String? = null,
    @Transient
    val iconData: String? = null,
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
) {
    /** Convierte ganancia dB de Voicemeeter (-60..0 dB) a porcentaje 0..100%. */
    fun gainPercent(): Int = ((gainDb + 60f) / 60f * 100f).roundToInt().coerceIn(0, 100)
}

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

data class TikTokAudioChannel(
    val id: String = "",
    val name: String = "",
    val volume: Int = 0,
    val muted: Boolean = false,
    @SerializedName("audio_type")
    val audioType: Int = 0,
)

data class TikTokVibeItem(
    val id: String = "",
    val name: String = "",
)

data class TikTokCameraSource(
    val label: String = "",
    val value: String = "",
    @SerializedName("is_default")
    val isDefault: Boolean = false,
    @SerializedName("active_effect_id")
    val activeEffectId: String = "",
)

data class TikTokCameraEffectOption(
    val label: String = "",
    val value: String = "",
)

data class TikTokCameraEffectCategory(
    val key: String = "",
    val name: String = "",
    val effects: List<TikTokCameraEffectOption> = emptyList(),
)

data class TikTokAudioFilterDevice(
    val label: String = "",
    val value: String = "",
)

data class TikTokAudioFilterCategory(
    @SerializedName("filter_type")
    val filterType: String = "",
    val presets: List<String> = emptyList(),
)

data class TikTokAudioFiltersState(
    val devices: List<TikTokAudioFilterDevice> = emptyList(),
    val categories: List<TikTokAudioFilterCategory> = emptyList(),
    @SerializedName("active_by_device")
    val activeByDevice: Map<String, Map<String, String>> = emptyMap(),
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
    @SerializedName("audio_list")
    val audioList: List<TikTokAudioChannel> = emptyList(),
    @SerializedName("mic_list")
    val micList: List<TikTokAudioChannel> = emptyList(),
    @SerializedName("sound_effects")
    val soundEffects: List<String> = emptyList(),
    @SerializedName("current_sound")
    val currentSound: String? = null,
    val vibes: List<TikTokVibeItem> = emptyList(),
    @SerializedName("playing_vibe")
    val playingVibe: String? = null,
    @SerializedName("vote_types")
    val voteTypes: List<String> = emptyList(),
    @SerializedName("camera_sources")
    val cameraSources: List<TikTokCameraSource> = emptyList(),
    @SerializedName("camera_effect_categories")
    val cameraEffectCategories: List<TikTokCameraEffectCategory> = emptyList(),
    @SerializedName("audio_filters")
    val audioFilters: TikTokAudioFiltersState = TikTokAudioFiltersState(),
    @SerializedName("highlight_able")
    val highlightAble: Boolean = false,
    @SerializedName("live_replay_able")
    val liveReplayAble: Boolean = false,
    @SerializedName("viewer_wishes_ongoing")
    val viewerWishesOngoing: Boolean = false,
    val error: String? = null,
)

data class DiskMetric(
    val mount: String = "",
    @SerializedName("used_gb")
    val usedGb: Double = 0.0,
    @SerializedName("total_gb")
    val totalGb: Double = 0.0,
    @SerializedName("usage_percent")
    val usagePercent: Float = 0f,
)

data class SystemMetricsState(
    @SerializedName("cpu_name")
    val cpuName: String = "",
    @SerializedName("cpu_usage_percent")
    val cpuUsagePercent: Float = 0f,
    @SerializedName("cpu_temp_c")
    val cpuTempC: Float? = null,
    @SerializedName("cpu_temp_source")
    val cpuTempSource: String? = null,
    @SerializedName("cpu_cores")
    val cpuCores: Int = 0,
    @SerializedName("cpu_freq_mhz")
    val cpuFreqMhz: Int = 0,
    @SerializedName("ram_used_mb")
    val ramUsedMb: Long = 0,
    @SerializedName("ram_total_mb")
    val ramTotalMb: Long = 0,
    @SerializedName("ram_usage_percent")
    val ramUsagePercent: Float = 0f,
    @SerializedName("gpu_available")
    val gpuAvailable: Boolean = false,
    @SerializedName("gpu_name")
    val gpuName: String? = null,
    @SerializedName("gpu_usage_percent")
    val gpuUsagePercent: Float? = null,
    @SerializedName("gpu_temp_c")
    val gpuTempC: Float? = null,
    @SerializedName("gpu_vram_used_mb")
    val gpuVramUsedMb: Long? = null,
    @SerializedName("gpu_vram_total_mb")
    val gpuVramTotalMb: Long? = null,
    @SerializedName("gpu_fan_percent")
    val gpuFanPercent: Int? = null,
    @SerializedName("gpu_power_watts")
    val gpuPowerWatts: Float? = null,
    @SerializedName("gpu_clock_mhz")
    val gpuClockMhz: Int? = null,
    @SerializedName("net_download_kbps")
    val netDownloadKbps: Double = 0.0,
    @SerializedName("net_upload_kbps")
    val netUploadKbps: Double = 0.0,
    val disks: List<DiskMetric> = emptyList(),
    @SerializedName("uptime_seconds")
    val uptimeSeconds: Long = 0,
    @SerializedName("process_count")
    val processCount: Int = 0,
    @SerializedName("timestamp_ms")
    val timestampMs: Long = 0,
)

data class AudioSessionItem(
    val pid: Long = 0,
    @SerializedName("process_name")
    val processName: String = "",
    @SerializedName("display_name")
    val displayName: String = "",
    @SerializedName("volume_percent")
    val volumePercent: Int = 100,
    val muted: Boolean = false,
    @SerializedName("peak_level")
    val peakLevel: Float = 0f,
    @SerializedName("peak_percent")
    val peakPercent: Int = 0,
    @SerializedName("device_id")
    val deviceId: String = "",
    @SerializedName("device_name")
    val deviceName: String = "",
)

data class AudioOutputDevice(
    val id: String = "",
    val name: String = "",
    @SerializedName("is_default")
    val isDefault: Boolean = false,
    val flow: String = "output",
    @SerializedName("volume_percent")
    val volumePercent: Int = 100,
    val muted: Boolean = false,
    @SerializedName("peak_percent")
    val peakPercent: Int = 0,
    @SerializedName("is_virtual")
    val isVirtual: Boolean = false,
    @SerializedName("device_kind")
    val deviceKind: String = "physical_output",
)

data class AudioMixerState(
    @SerializedName("master_volume_percent")
    val masterVolumePercent: Int = 80,
    @SerializedName("master_muted")
    val masterMuted: Boolean = false,
    @SerializedName("mic_volume_percent")
    val micVolumePercent: Int = 100,
    @SerializedName("mic_muted")
    val micMuted: Boolean = false,
    @SerializedName("default_output_id")
    val defaultOutputId: String = "",
    @SerializedName("default_output_name")
    val defaultOutputName: String = "",
    @SerializedName("default_input_id")
    val defaultInputId: String = "",
    @SerializedName("default_input_name")
    val defaultInputName: String = "",
    val outputs: List<AudioOutputDevice> = emptyList(),
    val inputs: List<AudioOutputDevice> = emptyList(),
    @SerializedName("virtual_cables")
    val virtualCables: List<AudioOutputDevice> = emptyList(),
    val sessions: List<AudioSessionItem> = emptyList(),
)

data class ObsLiveStatus(
    val connected: Boolean = false,
    val streaming: Boolean = false,
    val recording: Boolean = false,
    @SerializedName("record_paused")
    val recordPaused: Boolean = false,
    @SerializedName("stream_duration_sec")
    val streamDurationSec: Long = 0,
    @SerializedName("record_duration_sec")
    val recordDurationSec: Long = 0,
    @SerializedName("current_scene")
    val currentScene: String = "",
    val fps: Double = 0.0,
    @SerializedName("dropped_frames")
    val droppedFrames: Long = 0,
    @SerializedName("se_live_detected")
    val seLiveDetected: Boolean = false,
    @SerializedName("canvas_scenes")
    val canvasScenes: Map<String, String> = emptyMap(),
    @SerializedName("source_visibility")
    val sourceVisibility: Map<String, Boolean> = emptyMap(),
    @SerializedName("multistream_targets")
    val multistreamTargets: Map<String, Boolean> = emptyMap(),
)

data class NowPlayingInfo(
    val title: String = "",
    val artist: String = "",
    @SerializedName("source_app")
    val sourceApp: String = "",
    @SerializedName("is_playing")
    val isPlaying: Boolean = false,
)

data class LiveStateSnapshot(
    @SerializedName("local_time")
    val localTime: String = "",
    val obs: ObsLiveStatus = ObsLiveStatus(),
    @SerializedName("now_playing")
    val nowPlaying: NowPlayingInfo = NowPlayingInfo(),
    @SerializedName("master_volume_percent")
    val masterVolumePercent: Int = 80,
    @SerializedName("master_muted")
    val masterMuted: Boolean = false,
    @SerializedName("mic_volume_percent")
    val micVolumePercent: Int = 100,
    @SerializedName("mic_muted")
    val micMuted: Boolean = false,
    @SerializedName("default_output_name")
    val defaultOutputName: String = "",
    @SerializedName("cpu_percent")
    val cpuPercent: Float = 0f,
    @SerializedName("ram_percent")
    val ramPercent: Float = 0f,
    @SerializedName("gpu_percent")
    val gpuPercent: Float = 0f,
)

