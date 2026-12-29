package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.CustomVolumeBar
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.AudioMixerState
import com.streamdock.pro.network.dto.AudioState
import com.streamdock.pro.network.dto.LiveStateSnapshot
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.dto.VoicemeeterState
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val SLIDER_REMOTE_SYNC_GRACE_MS = 400L

private data class TileLiveTally(
    val isActive: Boolean = false,
    val isMuted: Boolean = false,
    val isLive: Boolean = false,
)

private fun formatDurationSec(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val sec = s % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private fun resolveLiveWidgetPair(
    button: ButtonModel?,
    liveState: LiveStateSnapshot?,
): Pair<String, String>? {
    val w = button?.liveWidget?.trim()?.uppercase().orEmpty()
    if (w.isEmpty()) return null
    return when (w) {
        "CLOCK" -> (liveState?.localTime?.ifBlank { "--:--" } ?: "--:--") to "Hora PC"
        "STREAM_TIMER" -> when {
            liveState?.obs?.streaming == true -> "🔴 ${formatDurationSec(liveState.obs.streamDurationSec)}" to "EN DIRECTO"
            liveState?.obs?.recording == true -> "⏺ ${formatDurationSec(liveState.obs.recordDurationSec)}" to "GRABANDO"
            else -> "00:00" to "Offline"
        }
        "NOW_PLAYING" -> {
            val np = liveState?.nowPlaying
            val title = np?.title?.ifBlank { "Sin música" } ?: "Sin música"
            val artist = np?.artist?.ifBlank { np.sourceApp.ifBlank { "Media" } } ?: "Media"
            "🎵 $title" to artist
        }
        "CPU_GPU" -> {
            val cpu = liveState?.cpuPercent?.roundToInt() ?: 0
            val ram = liveState?.ramPercent?.roundToInt() ?: 0
            val gpu = liveState?.gpuPercent?.roundToInt() ?: 0
            "CPU $cpu%" to "RAM $ram% · GPU $gpu%"
        }
        "OBS_STATS" -> {
            val scene = liveState?.obs?.currentScene?.ifBlank { "OBS Offline" } ?: "OBS Offline"
            val fps = liveState?.obs?.fps?.roundToInt() ?: 0
            val drop = liveState?.obs?.droppedFrames ?: 0L
            scene to "$fps FPS · Drop $drop"
        }
        "DIAL_VOLUME" -> "🎛️ ${liveState?.masterVolumePercent ?: 80}%" to "Dial Volumen"
        "DIAL_SCRUB" -> "🎞️ Dial" to "Timeline"
        else -> null
    }
}

private fun resolveLiveTally(
    button: ButtonModel?,
    audioState: AudioState?,
    audioMixerState: AudioMixerState?,
    voicemeeterState: VoicemeeterState?,
    tiktokState: TikTokLiveStudioState?,
    liveState: LiveStateSnapshot? = null,
): TileLiveTally {
    if (button == null || button.actionType.isBlank() || button.actionType == "NONE") {
        return TileLiveTally()
    }
    val type = button.actionType.uppercase()
    val value = button.actionValue.trim()
    val upperVal = value.uppercase()

    // 0. Live OBS + StreamElements SE.Live Multi-Canvas & Windows Mic / Audio Hub Tally
    if ((type == "OBS_SCENE_SWITCH" || type == "OBS_CONTROL") && liveState?.obs?.connected == true) {
        val obs = liveState.obs
        if ((upperVal == "START_STREAM" || upperVal == "STOP_STREAM" || upperVal == "TOGGLE_STREAM") && obs.streaming) {
            return TileLiveTally(isLive = true)
        }
        if ((upperVal == "START_RECORD" || upperVal == "STOP_RECORD" || upperVal == "TOGGLE_RECORD") && obs.recording) {
            return TileLiveTally(isLive = true)
        }
        if (upperVal.startsWith("SELIVE_SCENE:")) {
            val parts = value.substringAfter(":").split("|", limit = 2)
            if (parts.size == 2) {
                val canvasName = parts[0].trim()
                val sceneName = parts[1].trim()
                val activeCanvasScene = obs.canvasScenes.entries
                    .firstOrNull { it.key.equals(canvasName, ignoreCase = true) }?.value
                if (!activeCanvasScene.isNullOrBlank() && activeCanvasScene.equals(sceneName, ignoreCase = true)) {
                    return TileLiveTally(isActive = true)
                }
            }
            return TileLiveTally()
        }
        if (upperVal.startsWith("SELIVE_SOURCE_TOGGLE:")) {
            val key = value.substringAfter(":").trim()
            val vis = obs.sourceVisibility.entries
                .firstOrNull { it.key.equals(key, ignoreCase = true) }?.value ?: false
            return TileLiveTally(isActive = vis)
        }
        if (upperVal.startsWith("SOURCE_TOGGLE:")) {
            val key = value.substringAfter(":").trim()
            val exact = obs.sourceVisibility.entries
                .firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
            if (exact != null) return TileLiveTally(isActive = exact)
            val srcTail = "|" + key.substringAfter("|", "").trim()
            if (srcTail.length > 1) {
                val fallback = obs.sourceVisibility.entries
                    .firstOrNull { it.key.endsWith(srcTail, ignoreCase = true) }?.value ?: false
                return TileLiveTally(isActive = fallback)
            }
            return TileLiveTally()
        }
        if (upperVal.startsWith("SELIVE_MULTISTREAM_TOGGLE:")) {
            val target = value.substringAfter(":").trim()
            val enabled = obs.multistreamTargets.entries
                .firstOrNull { it.key.equals(target, ignoreCase = true) }?.value ?: false
            return TileLiveTally(isActive = enabled)
        }
        if (!upperVal.startsWith("SELIVE_") && !upperVal.startsWith("MUTE_INPUT:") && obs.currentScene.isNotBlank()) {
            val sceneName = when {
                upperVal.startsWith("SWITCH_SCENE:") || upperVal.startsWith("SCENE:") ->
                    value.substringAfter(":").trim()
                else -> value.trim()
            }
            if (sceneName.isNotBlank() && sceneName.equals(obs.currentScene, ignoreCase = true)) {
                return TileLiveTally(isActive = true)
            }
        }
    }
    if ((type == "AUDIO_MIXER" || upperVal.startsWith("MIC_MUTE")) &&
        (upperVal == "TOGGLE_MIC_MUTE" || upperVal == "MIC_MUTE_TOGGLE") &&
        (liveState?.micMuted == true || audioMixerState?.micMuted == true)
    ) {
        return TileLiveTally(isMuted = true)
    }
    if (audioMixerState != null) {
        when {
            upperVal.startsWith("DEVICE_MUTE:") -> {
                val target = value.substringAfter(":")
                val dev = (audioMixerState.outputs + audioMixerState.inputs).firstOrNull {
                    it.id.equals(target, ignoreCase = true) || it.name.equals(target, ignoreCase = true)
                }
                if (dev != null) return TileLiveTally(isMuted = dev.muted)
            }
            upperVal.startsWith("APP_MUTE:") -> {
                val target = value.substringAfter(":")
                val sess = audioMixerState.sessions.firstOrNull {
                    it.processName.equals(target, ignoreCase = true) || it.displayName.equals(target, ignoreCase = true)
                }
                if (sess != null) return TileLiveTally(isMuted = sess.muted)
            }
            upperVal.startsWith("SET_AUDIO_OUTPUT:") -> {
                val target = value.substringAfter(":")
                val active = audioMixerState.defaultOutputId.equals(target, ignoreCase = true)
                return TileLiveTally(isActive = active)
            }
            upperVal.startsWith("SET_AUDIO_INPUT:") -> {
                val target = value.substringAfter(":")
                val active = audioMixerState.defaultInputId.equals(target, ignoreCase = true)
                return TileLiveTally(isActive = active)
            }
        }
    }

    // 1. Audio PC & Spotify
    if (type == "MEDIA_CONTROL") {
        if (upperVal == "VOLUME_MUTE") {
            return TileLiveTally(isMuted = audioState?.pcMuted == true)
        }
        if (upperVal == "SPOTIFY_MUTE") {
            return TileLiveTally(isMuted = audioState?.spotifyMuted == true)
        }
    }

    // 2. TikTok LIVE Studio (StreamStatus: 0 = offline, 1 = paused, 2 = living)
    if (type == "TIKTOK_LIVE_STUDIO" && tiktokState != null && tiktokState.connected) {
        return when {
            upperVal == "LIVE_START_END" -> TileLiveTally(isLive = tiktokState.streamStatus == 2)
            upperVal == "LIVE_PAUSE_RESUME" -> TileLiveTally(isActive = tiktokState.streamStatus == 1)
            upperVal == "TOGGLE_RECORD" -> TileLiveTally(isLive = tiktokState.recording)
            upperVal == "TOGGLE_MIC" -> TileLiveTally(isMuted = tiktokState.micMuted)
            upperVal == "TOGGLE_AUDIO" -> TileLiveTally(isMuted = tiktokState.audioMuted)
            upperVal == "VIEWER_WISHES" -> TileLiveTally(isActive = tiktokState.viewerWishesOngoing)
            upperVal.startsWith("SCENE:") || upperVal.startsWith("SWITCH_SCENE:") -> {
                val sceneName = value.substringAfter(":").trim()
                val active = !tiktokState.activeScene.isNullOrBlank() &&
                    tiktokState.activeScene.equals(sceneName, ignoreCase = true)
                TileLiveTally(isActive = active)
            }
            upperVal.startsWith("SOURCE_TOGGLE:") || upperVal.startsWith("TOGGLE_SOURCE:") -> {
                val rest = value.substringAfter(":").trim()
                val parts = rest.split("|")
                val source = if (parts.size >= 2) {
                    val sceneKey = parts[0].trim()
                    val sourceId = parts[1].trim()
                    tiktokState.scenes
                        .firstOrNull { it.name.equals(sceneKey, ignoreCase = true) }
                        ?.sources
                        ?.firstOrNull { it.value.equals(sourceId, ignoreCase = true) }
                } else {
                    tiktokState.scenes
                        .asSequence()
                        .flatMap { it.sources.asSequence() }
                        .firstOrNull { it.value.equals(rest, ignoreCase = true) || it.label.equals(rest, ignoreCase = true) }
                }
                TileLiveTally(isActive = source?.visible == true)
            }
            upperVal.startsWith("MIC_MUTE:") -> {
                val micId = value.substringAfter(":").substringBefore("|").trim()
                val mic = tiktokState.micList.firstOrNull { it.id == micId }
                TileLiveTally(isMuted = mic?.muted == true)
            }
            upperVal.startsWith("AUDIO_MUTE:") -> {
                val audioId = value.substringAfter(":").substringBefore("|").trim()
                val ch = tiktokState.audioList.firstOrNull { it.id == audioId }
                TileLiveTally(isMuted = ch?.muted == true)
            }
            upperVal.startsWith("SOUND_EFFECT:") -> {
                val soundName = value.substringAfter(":").trim()
                val playing = !tiktokState.currentSound.isNullOrBlank() &&
                    tiktokState.currentSound.equals(soundName, ignoreCase = true)
                TileLiveTally(isActive = playing)
            }
            upperVal.startsWith("VIBE:") -> {
                val vibeId = value.substringAfter(":").substringBefore("|").trim()
                val active = !tiktokState.playingVibe.isNullOrBlank() &&
                    tiktokState.playingVibe.equals(vibeId, ignoreCase = true)
                TileLiveTally(isActive = active)
            }
            upperVal.startsWith("CAMERA_EFFECT:") -> {
                val parts = value.substringAfter(":").split("|")
                if (parts.size >= 3) {
                    val camVal = parts[0].trim()
                    val effId = parts[2].trim()
                    val cam = tiktokState.cameraSources.firstOrNull { it.value == camVal }
                    TileLiveTally(isActive = cam != null && cam.activeEffectId.equals(effId, ignoreCase = true))
                } else {
                    TileLiveTally()
                }
            }
            upperVal.startsWith("AUDIO_FILTER:") -> {
                val parts = value.substringAfter(":").split("|")
                if (parts.size >= 3) {
                    val devVal = parts[0].trim()
                    val filterType = parts[1].trim()
                    val preset = parts[2].trim()
                    val current = tiktokState.audioFilters.activeByDevice[devVal]?.get(filterType)
                    TileLiveTally(isActive = !current.isNullOrBlank() && current.equals(preset, ignoreCase = true))
                } else {
                    TileLiveTally()
                }
            }
            else -> TileLiveTally()
        }
    }

    // 3. Voicemeeter Banana
    val isVm = type == "VOICEMEETER" || type == "VOICEMEETER_CONTROL" ||
        upperVal.startsWith("VOICEMEETER_") || upperVal.startsWith("VM_")
    if (isVm && voicemeeterState != null && voicemeeterState.connected) {
        when {
            upperVal.startsWith("VOICEMEETER_OUTPUT_") -> {
                val busIdx = when (upperVal.removePrefix("VOICEMEETER_OUTPUT_")) {
                    "A1" -> 0
                    "A2" -> 1
                    "A3" -> 2
                    "B1" -> 3
                    "B2" -> 4
                    else -> -1
                }
                val bus = voicemeeterState.buses.firstOrNull { it.index == busIdx }
                if (bus != null) return TileLiveTally(isMuted = bus.mute, isActive = !bus.mute)
            }
            upperVal.startsWith("VOICEMEETER_TOGGLE:") -> {
                val param = value.substringAfter(":").trim()
                val stripMatch = Regex("""Strip\[(\d+)]\.(\w+)""", RegexOption.IGNORE_CASE).find(param)
                if (stripMatch != null) {
                    val idx = stripMatch.groupValues[1].toIntOrNull() ?: -1
                    val field = stripMatch.groupValues[2].uppercase()
                    val strip = voicemeeterState.strips.firstOrNull { it.index == idx }
                    if (strip != null) {
                        return when (field) {
                            "MUTE" -> TileLiveTally(isMuted = strip.mute)
                            "SOLO" -> TileLiveTally(isActive = strip.solo)
                            "MONO" -> TileLiveTally(isActive = strip.mono)
                            "A1" -> TileLiveTally(isActive = strip.a1)
                            "A2" -> TileLiveTally(isActive = strip.a2)
                            "A3" -> TileLiveTally(isActive = strip.a3)
                            "B1" -> TileLiveTally(isActive = strip.b1)
                            "B2" -> TileLiveTally(isActive = strip.b2)
                            else -> TileLiveTally()
                        }
                    }
                }
            }
        }
    }

    return TileLiveTally(isActive = button.isActiveState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GridScreen(
    workspace: Workspace?,
    connectionState: WebSocketClient.ConnectionState = WebSocketClient.ConnectionState.CONNECTED,
    isLandscape: Boolean = false,
    isEditMode: Boolean = false,
    isConsoleMode: Boolean = false,
    audioState: AudioState? = null,
    audioMixerState: AudioMixerState? = null,
    onFetchAudioMixer: () -> Unit = {},
    onSetDeviceVolume: (String, Int) -> Unit = { _, _ -> },
    onToggleDeviceMute: (String) -> Unit = {},
    onSetAppVolume: (String, Int) -> Unit = { _, _ -> },
    onToggleAppMute: (String) -> Unit = {},
    onToggleMicMute: () -> Unit = {},
    onRemoveCustomVolumeBar: (profileId: String, barId: String) -> Unit = { _, _ -> },
    voicemeeterState: VoicemeeterState? = null,
    onFetchVoicemeeterState: () -> Unit = {},
    obsScenes: List<String> = emptyList(),
    onFetchObsScenes: () -> Unit = {},
    tiktokState: TikTokLiveStudioState? = null,
    onFetchTikTokState: () -> Unit = {},
    liveState: LiveStateSnapshot? = null,
    toggleStates: Map<String, Boolean> = emptyMap(),
    actionResultFlow: SharedFlow<ActionResultEvent>? = null,
    onButtonPress: (profileId: String, position: Int) -> Unit,
    onButtonToggleOrAction: (ButtonModel) -> Unit = { btn -> onButtonPress(btn.profileId, btn.position) },
    onButtonDoubleTap: (ButtonModel) -> Unit = {},
    onDialRotate: (ButtonModel, Int, Int) -> Unit = { _, _, _ -> },
    onDialPress: (ButtonModel) -> Unit = {},
    onButtonPushToTalk: (profileId: String, position: Int, isDown: Boolean) -> Unit = { _, _, _ -> },
    onButtonLongPressAction: (profileId: String, position: Int) -> Unit = { _, _ -> },
    onSetMicVolume: (Int) -> Unit = {},
    onCreatePage: (String, Int, Int) -> Unit,
    onSelectPage: (String) -> Unit,
    onUpdateButton: (profileId: String, position: Int, label: String, icon: String, color: String, type: String, value: String) -> Unit,
    onUpdateButtonModel: (ButtonModel) -> Unit = {},
    onToggleProfileVolumeDock: (profileId: String, isPc: Boolean) -> Unit = { _, _ -> },
    onToggleProfileVoicemeeterDock: (profileId: String) -> Unit = {},
    onCycleProfileVoicemeeterDockTarget: (profileId: String) -> Unit = {},
    onDeleteButton: (profileId: String, position: Int) -> Unit,
    onMoveButton: (profileId: String, fromPosition: Int, toPosition: Int) -> Unit,
    onDuplicateButton: (profileId: String, fromPosition: Int) -> Unit = { _, _ -> },
    onQuickAction: (actionType: String, actionValue: String) -> Unit = { _, _ -> },
) {
    var showNamingDialog by remember { mutableStateOf(value = false) }
    var rotaryDialMode by remember { mutableStateOf<RotaryDialMode?>(null) }
    var selectedButtonForConfig by remember { mutableStateOf<ButtonModel?>(null) }
    var quickMenuButton by remember { mutableStateOf<ButtonModel?>(null) }
    var movingFromPosition by remember(workspace?.activeProfileId) { mutableStateOf<Int?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val tileFeedbackByPos = remember { mutableStateMapOf<Int, TileFeedback>() }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val isOffline = connectionState != WebSocketClient.ConnectionState.CONNECTED
    val s = LocalAppStrings.current
    val latestActiveProfileId by rememberUpdatedState(workspace?.activeProfileId)

    LaunchedEffect(actionResultFlow) {
        actionResultFlow?.collect { event ->
            val pos = event.position
            val matchesVisibleProfile = event.profileId.isNullOrBlank() ||
                event.profileId == latestActiveProfileId
            if (pos != null && matchesVisibleProfile) {
                tileFeedbackByPos[pos] = if (event.ok) TileFeedback.SUCCESS else TileFeedback.ERROR
                coroutineScope.launch {
                    delay(550L)
                    tileFeedbackByPos.remove(pos)
                }
            }
            if (!event.ok && !event.message.isNullOrBlank()) {
                feedbackBanner = false to event.message
                coroutineScope.launch {
                    delay(2600L)
                    if (feedbackBanner?.second == event.message) {
                        feedbackBanner = null
                    }
                }
            }
        }
    }

    var pcVolumePercent by rememberSaveable { mutableIntStateOf(80) }
    var spotifyVolumePercent by rememberSaveable { mutableIntStateOf(85) }
    var lastPcSendTime by remember { mutableLongStateOf(0L) }
    var lastSpotifySendTime by remember { mutableLongStateOf(0L) }
    val vmSliderPercents = remember { mutableStateMapOf<String, Int>() }
    val lastVmSendTimes = remember { mutableMapOf<String, Long>() }
    val customAudioPercents = remember { mutableStateMapOf<String, Int>() }
    val lastCustomAudioSendTimes = remember { mutableMapOf<String, Long>() }

    // Sincronizar los faders de volumen con el volumen real de Windows y Spotify
    LaunchedEffect(audioState) {
        val state = audioState ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - lastPcSendTime > SLIDER_REMOTE_SYNC_GRACE_MS) {
            pcVolumePercent = state.pcVolumePercent.coerceIn(0, 100)
        }
        if (now - lastSpotifySendTime > SLIDER_REMOTE_SYNC_GRACE_MS) {
            spotifyVolumePercent = state.spotifyVolumePercent.coerceIn(0, 100)
        }
    }

    // Sincronizar faders del Hub de Audio (dispositivos, cables virtuales, micrófonos y apps WASAPI)
    LaunchedEffect(audioMixerState) {
        val mix = audioMixerState ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - (lastCustomAudioSendTimes["mic:DEFAULT_MIC"] ?: 0L) > SLIDER_REMOTE_SYNC_GRACE_MS) {
            customAudioPercents["mic:DEFAULT_MIC"] = mix.micVolumePercent.coerceIn(0, 100)
        }
        (mix.outputs + mix.inputs).forEach { dev ->
            val key = "dev:${dev.id}"
            if (now - (lastCustomAudioSendTimes[key] ?: 0L) > SLIDER_REMOTE_SYNC_GRACE_MS) {
                customAudioPercents[key] = dev.volumePercent.coerceIn(0, 100)
            }
        }
        mix.sessions.forEach { sess ->
            val target = sess.processName.ifBlank { sess.displayName }
            val key = "app:${target.lowercase()}"
            if (now - (lastCustomAudioSendTimes[key] ?: 0L) > SLIDER_REMOTE_SYNC_GRACE_MS) {
                customAudioPercents[key] = sess.volumePercent.coerceIn(0, 100)
            }
        }
    }

    // Sincronizar faders Voicemeeter con las ganancias reales de cada Strip y Bus
    LaunchedEffect(voicemeeterState) {
        val state = voicemeeterState ?: return@LaunchedEffect
        if (!state.connected) return@LaunchedEffect
        val now = System.currentTimeMillis()
        state.strips.forEach { strip ->
            val key = "VOLUME_SLIDER_VM_STRIP${strip.index}"
            val lastSent = lastVmSendTimes[key] ?: 0L
            if (now - lastSent > SLIDER_REMOTE_SYNC_GRACE_MS) {
                vmSliderPercents[key] = strip.gainPercent()
            }
        }
        state.buses.forEach { bus ->
            val targetSuffix = when (bus.index) {
                0 -> "BUSA1"
                1 -> "BUSA2"
                2 -> "BUSA3"
                3 -> "BUSB1"
                4 -> "BUSB2"
                else -> null
            } ?: return@forEach
            val key = "VOLUME_SLIDER_VM_$targetSuffix"
            val lastSent = lastVmSendTimes[key] ?: 0L
            if (now - lastSent > SLIDER_REMOTE_SYNC_GRACE_MS) {
                vmSliderPercents[key] = bus.gainPercent()
            }
        }
    }

    val updatePcVolume: (Int, Boolean) -> Unit = { newPct, forceSend ->
        val clamped = newPct.coerceIn(0, 100)
        pcVolumePercent = clamped
        val now = System.currentTimeMillis()
        if (forceSend || now - lastPcSendTime >= 45L) {
            lastPcSendTime = now
            onQuickAction("MEDIA_CONTROL", "VOLUME_SET:$clamped")
        }
    }

    val updateSpotifyVolume: (Int, Boolean) -> Unit = { newPct, forceSend ->
        val clamped = newPct.coerceIn(0, 100)
        spotifyVolumePercent = clamped
        val now = System.currentTimeMillis()
        if (forceSend || now - lastSpotifySendTime >= 45L) {
            lastSpotifySendTime = now
            onQuickAction("MEDIA_CONTROL", "SPOTIFY_SET_VOL:$clamped")
        }
    }

    val updateVmVolume: (String, Int, Boolean) -> Unit = { actionKey, newPct, forceSend ->
        val clamped = newPct.coerceIn(0, 100)
        vmSliderPercents[actionKey] = clamped
        val now = System.currentTimeMillis()
        val lastSent = lastVmSendTimes[actionKey] ?: 0L
        if (forceSend || now - lastSent >= 45L) {
            lastVmSendTimes[actionKey] = now
            onQuickAction("VOICEMEETER", "$actionKey:$clamped")
        }
    }

    val updateCustomAudioVolume: (String, String, Int, Boolean) -> Unit = { kind, target, newPct, forceSend ->
        val clamped = newPct.coerceIn(0, 100)
        val normKind = kind.lowercase()
        val key = when (normKind) {
            "mic" -> "mic:DEFAULT_MIC"
            "app" -> "app:${target.lowercase()}"
            else -> "dev:$target"
        }
        customAudioPercents[key] = clamped
        val now = System.currentTimeMillis()
        val lastSent = lastCustomAudioSendTimes[key] ?: 0L
        if (forceSend || now - lastSent >= 45L) {
            lastCustomAudioSendTimes[key] = now
            when (normKind) {
                "mic" -> onSetMicVolume(clamped)
                "app" -> onSetAppVolume(target, clamped)
                else -> onSetDeviceVolume(target, clamped)
            }
        }
    }

    if (showNamingDialog) {
        PageNamingDialog(
            onDismiss = { showNamingDialog = false },
            onConfirm = { name, rows, cols ->
                onCreatePage(name, rows, cols)
                showNamingDialog = false
            },
        )
    }

    rotaryDialMode?.let { activeDialMode ->
        RotaryDialOverlay(
            initialMode = activeDialMode,
            initialVolumePercent = if (activeDialMode == RotaryDialMode.MIC) {
                liveState?.micVolumePercent ?: 80
            } else {
                pcVolumePercent
            },
            onSetMasterVolume = { vol -> updatePcVolume(vol, false) },
            onSetMicVolume = onSetMicVolume,
            onSendHotkey = { hk -> onQuickAction("KEYBOARD_HOTKEY", hk) },
            onDismiss = { rotaryDialMode = null },
        )
    }

    selectedButtonForConfig?.let { button ->
        ButtonConfigDialog(
            button = button,
            availableProfiles = workspace?.profiles.orEmpty(),
            obsScenes = obsScenes,
            tiktokState = tiktokState,
            onFetchObsScenes = onFetchObsScenes,
            onFetchTikTokState = onFetchTikTokState,
            onDismiss = { selectedButtonForConfig = null },
            onSave = { updatedButton ->
                onUpdateButtonModel(updatedButton)
                selectedButtonForConfig = null
            },
            onDelete = {
                onDeleteButton(button.profileId, button.position)
                selectedButtonForConfig = null
            },
        )
    }

    quickMenuButton?.let { btn ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val hasAction = btn.actionType.isNotBlank() && btn.actionType != "NONE"
        val titleText = btn.label.ifBlank { "#${btn.position + 1}" }
        val cSheet = LocalStreamDockColors.current
        ModalBottomSheet(
            onDismissRequest = { quickMenuButton = null },
            sheetState = sheetState,
            containerColor = cSheet.cardBg,
            contentColor = cSheet.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "$titleText  •  ${s.quickMenuPosition}${btn.position + 1}",
                    color = Color(0xFF38BDF8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                QuickMenuActionRow(
                    icon = Icons.Default.Edit,
                    label = if (hasAction) s.quickMenuEdit else s.quickMenuConfigure,
                    tint = Color(0xFF38BDF8),
                    onClick = {
                        quickMenuButton = null
                        selectedButtonForConfig = btn
                    },
                )
                if (hasAction) {
                    QuickMenuActionRow(
                        icon = Icons.Default.PlayArrow,
                        label = s.quickMenuTest,
                        tint = Color(0xFF00E676),
                        onClick = {
                            quickMenuButton = null
                            onButtonPress(btn.profileId, btn.position)
                        },
                    )
                    QuickMenuActionRow(
                        icon = Icons.Default.OpenWith,
                        label = s.quickMenuMove,
                        tint = Color(0xFFF59E0B),
                        onClick = {
                            quickMenuButton = null
                            movingFromPosition = btn.position
                        },
                    )
                    QuickMenuActionRow(
                        icon = Icons.Default.ContentCopy,
                        label = s.quickMenuDuplicate,
                        tint = Color(0xFFA855F7),
                        onClick = {
                            quickMenuButton = null
                            onDuplicateButton(btn.profileId, btn.position)
                        },
                    )
                    QuickMenuActionRow(
                        icon = Icons.Default.Delete,
                        label = s.quickMenuClear,
                        tint = Color(0xFFFF453A),
                        onClick = {
                            quickMenuButton = null
                            onDeleteButton(btn.profileId, btn.position)
                        },
                    )
                }
            }
        }
    }

    val cDeck = LocalStreamDockColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cDeck.deckWellBg)
            .padding(
                horizontal = if (isLandscape) 12.dp else 10.dp,
                vertical = if (isConsoleMode) 6.dp else if (isLandscape) 5.dp else 8.dp,
            ),
    ) {
        if (workspace != null && workspace.profiles.isNotEmpty()) {
            val profiles = workspace.profiles
            val activeIndex = profiles.indexOfFirst { it.id == workspace.activeProfileId }.coerceAtLeast(0)
            val activeProfile = profiles[activeIndex]

            val pagerState = rememberPagerState(
                initialPage = activeIndex,
                pageCount = { profiles.size },
            )

            val currentProfiles by rememberUpdatedState(profiles)
            val currentActiveProfileId by rememberUpdatedState(workspace.activeProfileId)
            val currentOnSelectPage by rememberUpdatedState(onSelectPage)

            // Sync external activeProfileId changes (e.g., PC auto-switch or GOTO_PAGE) into pagerState
            LaunchedEffect(activeIndex, profiles.size) {
                if (!pagerState.isScrollInProgress &&
                    pagerState.currentPage != activeIndex &&
                    activeIndex in profiles.indices
                ) {
                    pagerState.animateScrollToPage(activeIndex)
                }
            }

            // Sync user swipe on HorizontalPager back to activeProfileId (using rememberUpdatedState to avoid stale capture!)
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        val targetProfile = currentProfiles.getOrNull(pageIdx)
                        if (targetProfile != null && targetProfile.id != currentActiveProfileId) {
                            movingFromPosition = null
                            currentOnSelectPage(targetProfile.id)
                        }
                    }
            }

            if (!isConsoleMode) {
                val activePageIndex = pagerState.currentPage.coerceIn(0, (profiles.size - 1).coerceAtLeast(0))
                val currentProfile = profiles.getOrNull(activePageIndex) ?: activeProfile
                val currentProfileButtons = remember(workspace.buttons, currentProfile.id) {
                    workspace.buttons
                        .filter { it.profileId == currentProfile.id }
                        .associateBy { it.position }
                }
                val activePcSliderBtn = remember(currentProfileButtons) {
                    currentProfileButtons.values.firstOrNull {
                        it.actionType == "MEDIA_CONTROL" &&
                            it.actionValue.equals("VOLUME_SLIDER_PC", ignoreCase = true)
                    }
                }
                val activeSpotifySliderBtn = remember(currentProfileButtons) {
                    currentProfileButtons.values.firstOrNull {
                        it.actionType == "MEDIA_CONTROL" &&
                            it.actionValue.equals("VOLUME_SLIDER_SPOTIFY", ignoreCase = true)
                    }
                }

                val hasPcDock = currentProfile.showPcVolumeDock || activePcSliderBtn != null
                val hasSpotifyDock = currentProfile.showSpotifyVolumeDock || activeSpotifySliderBtn != null
                val hasVoicemeeterDock = currentProfile.showVoicemeeterVolumeDock
                val needsAudioMixerLive = currentProfile.customVolumeBars.isNotEmpty() ||
                    currentProfileButtons.values.any { b ->
                        b.actionType.equals("AUDIO_MIXER", ignoreCase = true) ||
                            b.actionValue.startsWith("VOLUME_SLIDER_DEVICE:", ignoreCase = true) ||
                            b.actionValue.startsWith("VOLUME_SLIDER_APP:", ignoreCase = true) ||
                            b.actionValue.startsWith("VOLUME_SLIDER_MIC", ignoreCase = true)
                    }

                LaunchedEffect(currentProfile.id, hasVoicemeeterDock, connectionState) {
                    if (hasVoicemeeterDock && connectionState == WebSocketClient.ConnectionState.CONNECTED) {
                        onFetchVoicemeeterState()
                    }
                }

                LaunchedEffect(currentProfile.id, needsAudioMixerLive, connectionState) {
                    if (needsAudioMixerLive && connectionState == WebSocketClient.ConnectionState.CONNECTED) {
                        while (true) {
                            onFetchAudioMixer()
                            delay(2500L)
                        }
                    }
                }

                PageSelector(
                    profiles = profiles,
                    activeProfileId = currentProfile.id,
                    compact = isLandscape,
                    hasPcVolumeBar = hasPcDock,
                    hasSpotifyVolumeBar = hasSpotifyDock,
                    hasVoicemeeterVolumeBar = hasVoicemeeterDock,
                    onSelectPage = { profileId ->
                        movingFromPosition = null
                        val idx = profiles.indexOfFirst { it.id == profileId }
                        if (idx >= 0) {
                            coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                        }
                        onSelectPage(profileId)
                    },
                    onAddClick = { showNamingDialog = true },
                    onTogglePcVolumeBar = {
                        onToggleProfileVolumeDock(currentProfile.id, true)
                    },
                    onToggleSpotifyVolumeBar = {
                        onToggleProfileVolumeDock(currentProfile.id, false)
                    },
                    onToggleVoicemeeterVolumeBar = {
                        onToggleProfileVoicemeeterDock(currentProfile.id)
                    },
                )
            }

            // Banner de Error / Offline discreto
            feedbackBanner?.let { (ok, msg) ->
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = if (ok) Color(0xFF10281E) else Color(0xFF2B1218),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (ok) Color(0xFF00E676).copy(alpha = 0.6f) else Color(0xFFFF453A).copy(alpha = 0.65f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (ok) "✓ $msg" else "⚠️ $msg",
                        color = if (ok) Color(0xFF69F0AE) else Color(0xFFFF8A80),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Banner de Modo Edición rápida
            if (isEditMode && movingFromPosition == null) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = Color(0xFF281F10),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = s.editBanner,
                        color = Color(0xFFFBBF24),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Banner de Modo Mover
            movingFromPosition?.let { fromPos ->
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = Color(0xFF122921),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenWith,
                                contentDescription = null,
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${s.movingBannerPrefix}${fromPos + 1}${s.movingBannerSuffix}",
                                color = Color(0xFF00E676),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(
                            onClick = { movingFromPosition = null },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = s.cancel,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isLandscape || isConsoleMode) 6.dp else 10.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                pageSpacing = 12.dp,
            ) { pageIndex ->
                val pageProfile = profiles.getOrNull(pageIndex) ?: activeProfile
                val pageButtonsByPos = remember(workspace.buttons, pageProfile.id) {
                    workspace.buttons
                        .filter { it.profileId == pageProfile.id }
                        .associateBy { it.position }
                }

                val pcVolumeSliderButton = remember(pageButtonsByPos) {
                    pageButtonsByPos.values.firstOrNull {
                        it.actionType == "MEDIA_CONTROL" &&
                            it.actionValue.equals("VOLUME_SLIDER_PC", ignoreCase = true)
                    }
                }
                val spotifyVolumeSliderButton = remember(pageButtonsByPos) {
                    pageButtonsByPos.values.firstOrNull {
                        it.actionType == "MEDIA_CONTROL" &&
                            it.actionValue.equals("VOLUME_SLIDER_SPOTIFY", ignoreCase = true)
                    }
                }
                val showPcDock = pageProfile.showPcVolumeDock || pcVolumeSliderButton != null
                val showSpotifyDock = pageProfile.showSpotifyVolumeDock || spotifyVolumeSliderButton != null
                val showVoicemeeterDock = pageProfile.showVoicemeeterVolumeDock
                val customBars = pageProfile.customVolumeBars
                val vmDockTarget = com.streamdock.pro.data.repository.StreamDockRepository
                    .normalizeVoicemeeterDockTarget(pageProfile.voicemeeterDockTarget)
                val vmDockActionKey = "VOLUME_SLIDER_VM_$vmDockTarget"
                val hasVolumeBarSpace = showPcDock || showSpotifyDock || showVoicemeeterDock || customBars.isNotEmpty()

                val rawRows = pageProfile.gridRows.coerceAtLeast(1)
                val rawCols = pageProfile.gridCols.coerceAtLeast(1)

                // Adaptabilidad inteligente: en horizontal (Landscape), rotamos perfiles verticales
                val displayCols = if (isLandscape && rawRows > rawCols) rawRows else rawCols
                val displayRows = if (isLandscape && rawRows > rawCols) rawCols else rawRows

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 10.dp else 8.dp),
                ) {
                    // Cuadrícula Principal de Botones del Perfil
                    @Suppress("UnusedBoxWithConstraintsScope")
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val isWideScreen = this.maxWidth >= 600.dp
                        val spacing = if (isWideScreen) 10.dp else 6.dp
                        val cellWidth = ((this.maxWidth - spacing * (displayCols - 1)) / displayCols).coerceAtLeast(44.dp)
                        val fitHeight = ((this.maxHeight - spacing * (displayRows - 1)) / displayRows).coerceAtLeast(44.dp)

                        val tileHeight = minOf(cellWidth, fitHeight).coerceAtLeast(52.dp)
                        val placements = remember(displayRows, displayCols, pageButtonsByPos) {
                            computeDeckGridPlacements(
                                displayRows = displayRows,
                                displayCols = displayCols,
                                buttonsByPos = pageButtonsByPos,
                            )
                        }
                        val totalGridHeight = tileHeight * displayRows + spacing * (displayRows - 1)
                        val needsVerticalScroll = totalGridHeight > this.maxHeight + 1.dp
                        val gridScrollState = rememberScrollState()

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(gridScrollState, enabled = needsVerticalScroll),
                            contentAlignment = if (needsVerticalScroll) Alignment.TopCenter else Alignment.Center,
                        ) {
                            Layout(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(totalGridHeight),
                                content = {
                                    placements.forEach { placement ->
                                        val index = placement.position
                                        key(pageProfile.id, index) {
                                            val spanHeight = tileHeight * placement.rowSpan +
                                                spacing * (placement.rowSpan - 1)
                                val button = pageButtonsByPos[index]
                                val isBeingMoved = movingFromPosition == index
                                val isMoveTarget = movingFromPosition != null && movingFromPosition != index
                                val rawActionVal = button?.actionValue.orEmpty()
                                val isPcSliderTile = rawActionVal.equals("VOLUME_SLIDER_PC", ignoreCase = true)
                                val isSpotifySliderTile = rawActionVal.equals("VOLUME_SLIDER_SPOTIFY", ignoreCase = true)
                                val isVmSliderTile = rawActionVal.startsWith("VOLUME_SLIDER_VM_", ignoreCase = true)
                                val isDeviceSliderTile = rawActionVal.startsWith("VOLUME_SLIDER_DEVICE:", ignoreCase = true)
                                val isAppSliderTile = rawActionVal.startsWith("VOLUME_SLIDER_APP:", ignoreCase = true)
                                val isMicSliderTile = rawActionVal.equals("VOLUME_SLIDER_MIC", ignoreCase = true) ||
                                    rawActionVal.startsWith("VOLUME_SLIDER_MIC:", ignoreCase = true)
                                val vmActionKey = rawActionVal
                                val deviceSliderTarget = if (isDeviceSliderTile) rawActionVal.substringAfter(":") else ""
                                val appSliderTarget = if (isAppSliderTile) rawActionVal.substringAfter(":") else ""
                                val liveTally = resolveLiveTally(button, audioState, audioMixerState, voicemeeterState, tiktokState, liveState)
                                val widgetPair = resolveLiveWidgetPair(button, liveState)
                                val toggleKey = "${pageProfile.id}:$index"
                                val isToggledOn = button?.toggleStateEnabled == true && (toggleStates[toggleKey] == true)
                                val effectiveLabel = if (isToggledOn && !button?.toggleLabel.isNullOrBlank()) {
                                    button!!.toggleLabel!!
                                } else {
                                    button?.label.orEmpty()
                                }
                                val effectiveBg = if (isToggledOn && !button?.toggleColor.isNullOrBlank()) {
                                    button!!.toggleColor
                                } else {
                                    button?.backgroundColor
                                }
                                val effectiveIcon = if (isToggledOn && !button?.toggleIcon.isNullOrBlank()) {
                                    button!!.toggleIcon
                                } else {
                                    button?.iconName
                                }
                                val hasDoubleTap = !button?.doubleTapActionType.isNullOrBlank() &&
                                    button?.doubleTapActionType != "NONE"

                                val hasSecondaryAction = !button?.longPressActionType.isNullOrBlank() &&
                                    button?.longPressActionType != "NONE" &&
                                    !button?.longPressActionValue.isNullOrBlank()
                                val isMultiActionBtn = button?.actionType.equals("MULTI_ACTION", ignoreCase = true)
                                val isRotaryDialTile = button?.widgetKind.equals("dial", ignoreCase = true)

                                ButtonTile(
                                    position = index,
                                    label = effectiveLabel,
                                    iconName = effectiveIcon,
                                    iconTint = button?.iconTint,
                                    backgroundColor = effectiveBg,
                                    fontSize = button?.fontSize,
                                    actionType = button?.actionType,
                                    actionValue = button?.actionValue,
                                    isActive = liveTally.isActive || isToggledOn,
                                    isMutedState = liveTally.isMuted,
                                    isLiveState = liveTally.isLive,
                                    requireConfirmation = button?.requireConfirmation == true,
                                    isPushToTalk = button?.isPushToTalk == true,
                                    hasLongPressAction = hasSecondaryAction,
                                    isMultiAction = isMultiActionBtn,
                                    feedbackStatus = tileFeedbackByPos[index],
                                    isOffline = isOffline,
                                    isEditMode = isEditMode,
                                    isMovingSource = isBeingMoved,
                                    isMoveDestinationCandidate = isMoveTarget,
                                    tileHeight = spanHeight,
                                    isDialTile = isRotaryDialTile,
                                    dialMin = button?.dialMin ?: 0,
                                    dialMax = button?.dialMax ?: 100,
                                    dialStep = button?.dialStep ?: 5,
                                    dialValue = button?.dialValue ?: 50,
                                    dialUnit = button?.dialUnit ?: "%",
                                    onDialRotate = if (isRotaryDialTile && button != null) {
                                        { delta, nextVal -> onDialRotate(button, delta, nextVal) }
                                    } else {
                                        null
                                    },
                                    liveWidgetPrimary = widgetPair?.first,
                                    liveWidgetSecondary = widgetPair?.second,
                                    toggleBadgeText = if (button?.toggleStateEnabled == true) {
                                        if (isToggledOn) "ON" else "OFF"
                                    } else {
                                        null
                                    },
                                    onDoubleClick = if (!isRotaryDialTile && hasDoubleTap) {
                                        button?.let { btn -> { onButtonDoubleTap(btn) } }
                                    } else {
                                        null
                                    },
                                    sliderVolumePercent = when {
                                        isRotaryDialTile -> null
                                        isPcSliderTile -> pcVolumePercent
                                        isSpotifySliderTile -> spotifyVolumePercent
                                        isVmSliderTile -> vmSliderPercents[vmActionKey] ?: 100
                                        isDeviceSliderTile -> customAudioPercents["dev:$deviceSliderTarget"] ?: 80
                                        isAppSliderTile -> customAudioPercents["app:${appSliderTarget.lowercase()}"] ?: 100
                                        isMicSliderTile -> customAudioPercents["mic:DEFAULT_MIC"] ?: (audioMixerState?.micVolumePercent ?: 80)
                                        else -> null
                                    },
                                    onSliderVolumeChange = when {
                                        isRotaryDialTile -> null
                                        isPcSliderTile -> { pct, final -> updatePcVolume(pct, final) }
                                        isSpotifySliderTile -> { pct, final -> updateSpotifyVolume(pct, final) }
                                        isVmSliderTile -> { pct, final -> updateVmVolume(vmActionKey, pct, final) }
                                        isDeviceSliderTile -> { pct, final -> updateCustomAudioVolume("output", deviceSliderTarget, pct, final) }
                                        isAppSliderTile -> { pct, final -> updateCustomAudioVolume("app", appSliderTarget, pct, final) }
                                        isMicSliderTile -> { pct, final -> updateCustomAudioVolume("mic", "DEFAULT_MIC", pct, final) }
                                        else -> null
                                    },
                                    onPushToTalkChange = if (!isRotaryDialTile && button?.isPushToTalk == true) {
                                        { isDown -> onButtonPushToTalk(pageProfile.id, index, isDown) }
                                    } else {
                                        null
                                    },
                                    onRequireConfirmHint = {
                                        val labelName = button?.label.orEmpty().ifBlank { "#${index + 1}" }
                                        val hintMsg = "${s.holdConfirmHintPrefix}: '$labelName'"
                                        feedbackBanner = false to hintMsg
                                        coroutineScope.launch {
                                            delay(2200L)
                                            if (feedbackBanner?.second == hintMsg) {
                                                feedbackBanner = null
                                            }
                                        }
                                    },
                                    onClick = {
                                        val fromPos = movingFromPosition
                                        if (fromPos != null) {
                                            if (fromPos != index) {
                                                onMoveButton(pageProfile.id, fromPos, index)
                                            }
                                            movingFromPosition = null
                                        } else if (isEditMode) {
                                            selectedButtonForConfig = button ?: ButtonModel(
                                                id = "btn-${pageProfile.id}-$index",
                                                profileId = pageProfile.id,
                                                position = index,
                                                label = "",
                                                iconName = "none",
                                                actionType = "NONE",
                                                actionValue = "",
                                            )
                                        } else if (isRotaryDialTile && button != null) {
                                            onDialPress(button)
                                        } else if (button?.liveWidget.equals("DIAL_VOLUME", ignoreCase = true)) {
                                            rotaryDialMode = RotaryDialMode.MASTER
                                        } else if (button?.liveWidget.equals("DIAL_SCRUB", ignoreCase = true)) {
                                            rotaryDialMode = RotaryDialMode.SCRUB
                                        } else if (button != null && button.toggleStateEnabled) {
                                            onButtonToggleOrAction(button)
                                        } else {
                                            onButtonPress(pageProfile.id, index)
                                        }
                                    },
                                    onLongClick = {
                                        if (movingFromPosition != null) {
                                            movingFromPosition = null
                                        } else if (isEditMode) {
                                            movingFromPosition = index
                                        } else if (hasSecondaryAction) {
                                            onButtonLongPressAction(pageProfile.id, index)
                                        } else {
                                            quickMenuButton = button ?: ButtonModel(
                                                id = "btn-${pageProfile.id}-$index",
                                                profileId = pageProfile.id,
                                                position = index,
                                                label = "",
                                                iconName = "none",
                                                actionType = "NONE",
                                                actionValue = "",
                                            )
                                        }
                                    },
                                )
                                        }
                                    }
                                },
                            ) { measurables, constraints ->
                                val spacingPx = spacing.roundToPx()
                                val totalWidthPx = constraints.maxWidth.coerceAtLeast(displayCols)
                                val cellWidthPx = ((totalWidthPx - spacingPx * (displayCols - 1)) / displayCols)
                                    .coerceAtLeast(1)
                                val cellHeightPx = tileHeight.roundToPx().coerceAtLeast(1)
                                val totalHeightPx = (cellHeightPx * displayRows + spacingPx * (displayRows - 1))
                                    .coerceAtLeast(1)

                                val placeables = measurables.mapIndexed { i, measurable ->
                                    val p = placements[i]
                                    val x = p.col * (cellWidthPx + spacingPx)
                                    val endCol = p.col + p.colSpan
                                    val w = if (endCol >= displayCols) {
                                        (totalWidthPx - x).coerceAtLeast(1)
                                    } else {
                                        (p.colSpan * cellWidthPx + (p.colSpan - 1) * spacingPx).coerceAtLeast(1)
                                    }
                                    val h = (p.rowSpan * cellHeightPx + (p.rowSpan - 1) * spacingPx).coerceAtLeast(1)
                                    measurable.measure(Constraints.fixed(w, h))
                                }

                                layout(totalWidthPx, totalHeightPx) {
                                    placeables.forEachIndexed { i, placeable ->
                                        val p = placements[i]
                                        val x = p.col * (cellWidthPx + spacingPx)
                                        val y = p.row * (cellHeightPx + spacingPx)
                                        placeable.placeRelative(x, y)
                                    }
                                }
                            }
                        }
                    }

                    // ESPACIO DEDICADO DE BARRAS DE VOLUMEN DENTRO DEL PERFIL (DESACOPLADO DE LA CUADRÍCULA)
                    if (hasVolumeBarSpace) {
                        val vmDockMuted = remember(voicemeeterState, vmDockTarget) {
                            val st = voicemeeterState ?: return@remember false
                            if (!st.connected) return@remember false
                            when (vmDockTarget) {
                                "STRIP0" -> st.strips.firstOrNull { it.index == 0 }?.mute == true
                                "STRIP3" -> st.strips.firstOrNull { it.index == 3 }?.mute == true
                                "STRIP4" -> st.strips.firstOrNull { it.index == 4 }?.mute == true
                                "BUSA1" -> st.buses.firstOrNull { it.index == 0 }?.mute == true
                                "BUSA2" -> st.buses.firstOrNull { it.index == 1 }?.mute == true
                                "BUSB1" -> st.buses.firstOrNull { it.index == 3 }?.mute == true
                                else -> false
                            }
                        }
                        val vmMuteAction = when (vmDockTarget) {
                            "STRIP0" -> "VOICEMEETER_TOGGLE:Strip[0].Mute"
                            "STRIP3" -> "VOICEMEETER_TOGGLE:Strip[3].Mute"
                            "STRIP4" -> "VOICEMEETER_TOGGLE:Strip[4].Mute"
                            "BUSA1" -> "VOICEMEETER_OUTPUT_A1"
                            "BUSA2" -> "VOICEMEETER_OUTPUT_A2"
                            "BUSB1" -> "VOICEMEETER_OUTPUT_B1"
                            else -> "VOICEMEETER_TOGGLE:Strip[0].Mute"
                        }
                        val vmChannelLabel = when (vmDockTarget) {
                            "STRIP0" -> "MIC"
                            "STRIP3" -> "VAIO"
                            "STRIP4" -> "AUX"
                            "BUSA1" -> "A1"
                            "BUSA2" -> "A2"
                            "BUSB1" -> "B1"
                            else -> "MIC"
                        }

                        ProfileVolumeFaderDock(
                            showPcDock = showPcDock,
                            showSpotifyDock = showSpotifyDock,
                            showVoicemeeterDock = showVoicemeeterDock,
                            customVolumeBars = customBars,
                            audioMixerState = audioMixerState,
                            customAudioPercents = customAudioPercents,
                            pcVolumePercent = pcVolumePercent,
                            spotifyVolumePercent = spotifyVolumePercent,
                            voicemeeterVolumePercent = vmSliderPercents[vmDockActionKey] ?: 80,
                            voicemeeterChannelLabel = vmChannelLabel,
                            voicemeeterMuted = vmDockMuted,
                            isCompact = !isLandscape,
                            isEditMode = isEditMode,
                            onPcVolumeChange = updatePcVolume,
                            onSpotifyVolumeChange = updateSpotifyVolume,
                            onVoicemeeterVolumeChange = { pct, final -> updateVmVolume(vmDockActionKey, pct, final) },
                            onCustomVolumeChange = { bar, pct, final ->
                                updateCustomAudioVolume(bar.kind, bar.target, pct, final)
                            },
                            onMuteCustomBar = { bar ->
                                when (bar.kind.lowercase()) {
                                    "mic" -> onToggleMicMute()
                                    "app" -> onToggleAppMute(bar.target)
                                    else -> onToggleDeviceMute(bar.target)
                                }
                            },
                            onRemoveCustomBar = { bar ->
                                onRemoveCustomVolumeBar(pageProfile.id, bar.id)
                            },
                            onCycleVoicemeeterChannel = { onCycleProfileVoicemeeterDockTarget(pageProfile.id) },
                            onMutePc = { onQuickAction("MEDIA_CONTROL", "VOLUME_MUTE") },
                            onMuteSpotify = { onQuickAction("MEDIA_CONTROL", "SPOTIFY_MUTE") },
                            onMuteVoicemeeter = { onQuickAction("VOICEMEETER", vmMuteAction) },
                            onClosePcDock = { onToggleProfileVolumeDock(pageProfile.id, true) },
                            onCloseSpotifyDock = { onToggleProfileVolumeDock(pageProfile.id, false) },
                            onCloseVoicemeeterDock = { onToggleProfileVoicemeeterDock(pageProfile.id) },
                        )
                    }
                }
            }
        } else {
            EmptyStateView(onCreateClick = { showNamingDialog = true })
        }
    }
}

private fun parseHexColorSafe(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex.trim()))
    } catch (_: Exception) {
        fallback
    }
}

@Composable
private fun ProfileVolumeFaderDock(
    showPcDock: Boolean,
    showSpotifyDock: Boolean,
    showVoicemeeterDock: Boolean,
    customVolumeBars: List<CustomVolumeBar>,
    audioMixerState: AudioMixerState?,
    customAudioPercents: Map<String, Int>,
    pcVolumePercent: Int,
    spotifyVolumePercent: Int,
    voicemeeterVolumePercent: Int,
    voicemeeterChannelLabel: String,
    voicemeeterMuted: Boolean,
    isCompact: Boolean,
    isEditMode: Boolean,
    onPcVolumeChange: (Int, Boolean) -> Unit,
    onSpotifyVolumeChange: (Int, Boolean) -> Unit,
    onVoicemeeterVolumeChange: (Int, Boolean) -> Unit,
    onCustomVolumeChange: (CustomVolumeBar, Int, Boolean) -> Unit,
    onMuteCustomBar: (CustomVolumeBar) -> Unit,
    onRemoveCustomBar: (CustomVolumeBar) -> Unit,
    onCycleVoicemeeterChannel: () -> Unit,
    onMutePc: () -> Unit,
    onMuteSpotify: () -> Unit,
    onMuteVoicemeeter: () -> Unit,
    onClosePcDock: () -> Unit,
    onCloseSpotifyDock: () -> Unit,
    onCloseVoicemeeterDock: () -> Unit,
) {
    val cDock = LocalStreamDockColors.current
    val activeBarCount = listOf(showPcDock, showSpotifyDock, showVoicemeeterDock).count { it } + customVolumeBars.size
    val barWidth = when {
        isCompact && activeBarCount >= 3 -> 46.dp
        isCompact -> 50.dp
        else -> 58.dp
    }
    Surface(
        color = cDock.sidebarBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.75.dp, cDock.subtleBorder),
        modifier = Modifier.fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (isCompact) 5.dp else 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val s = LocalAppStrings.current
            Text(
                text = s.volumeDockTitle,
                color = cDock.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(if (isCompact) 5.dp else 8.dp),
            ) {
                if (showPcDock) {
                    VerticalVolumeFaderBar(
                        title = "PC",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        accentColor = Color(0xFFA855F7),
                        volumePercent = pcVolumePercent,
                        barWidth = barWidth,
                        isEditMode = isEditMode,
                        onVolumeChange = onPcVolumeChange,
                        onMuteClick = onMutePc,
                        onEditClick = onClosePcDock,
                    )
                }

                if (showSpotifyDock) {
                    VerticalVolumeFaderBar(
                        title = "SPO",
                        icon = Icons.Default.MusicNote,
                        accentColor = Color(0xFF1DB954),
                        volumePercent = spotifyVolumePercent,
                        barWidth = barWidth,
                        isEditMode = isEditMode,
                        onVolumeChange = onSpotifyVolumeChange,
                        onMuteClick = onMuteSpotify,
                        onEditClick = onCloseSpotifyDock,
                    )
                }

                if (showVoicemeeterDock) {
                    VerticalVolumeFaderBar(
                        title = "VM",
                        icon = Icons.Default.Tune,
                        accentColor = Color(0xFFFF9F0A),
                        volumePercent = voicemeeterVolumePercent,
                        barWidth = barWidth,
                        isEditMode = isEditMode,
                        channelLabel = voicemeeterChannelLabel,
                        isMuted = voicemeeterMuted,
                        onChannelClick = onCycleVoicemeeterChannel,
                        onVolumeChange = onVoicemeeterVolumeChange,
                        onMuteClick = onMuteVoicemeeter,
                        onEditClick = onCloseVoicemeeterDock,
                    )
                }

                customVolumeBars.forEach { bar ->
                    val kind = bar.kind.lowercase()
                    val key = when (kind) {
                        "mic" -> "mic:DEFAULT_MIC"
                        "app" -> "app:${bar.target.lowercase()}"
                        else -> "dev:${bar.target}"
                    }
                    val muted = when (kind) {
                        "mic" -> audioMixerState?.micMuted == true
                        "app" -> audioMixerState?.sessions?.firstOrNull {
                            it.processName.equals(bar.target, ignoreCase = true) ||
                                it.displayName.equals(bar.target, ignoreCase = true)
                        }?.muted == true
                        else -> (audioMixerState?.outputs.orEmpty() + audioMixerState?.inputs.orEmpty()).firstOrNull {
                            it.id.equals(bar.target, ignoreCase = true) ||
                                it.name.equals(bar.target, ignoreCase = true)
                        }?.muted == true
                    }
                    val pct = customAudioPercents[key] ?: when (kind) {
                        "mic" -> audioMixerState?.micVolumePercent ?: 80
                        "app" -> audioMixerState?.sessions?.firstOrNull {
                            it.processName.equals(bar.target, ignoreCase = true) ||
                                it.displayName.equals(bar.target, ignoreCase = true)
                        }?.volumePercent ?: 100
                        else -> (audioMixerState?.outputs.orEmpty() + audioMixerState?.inputs.orEmpty()).firstOrNull {
                            it.id.equals(bar.target, ignoreCase = true) ||
                                it.name.equals(bar.target, ignoreCase = true)
                        }?.volumePercent ?: 80
                    }
                    val barIcon = when (kind) {
                        "mic", "input" -> Icons.Default.Mic
                        "virtual_cable" -> Icons.Default.Tune
                        "app" -> Icons.Default.GraphicEq
                        else -> Icons.AutoMirrored.Filled.VolumeUp
                    }
                    val shortTitle = bar.label.trim().let { if (it.length > 6) it.take(5) + "…" else it }.ifBlank { "AUD" }
                    VerticalVolumeFaderBar(
                        title = shortTitle,
                        icon = barIcon,
                        accentColor = parseHexColorSafe(bar.color, Color(0xFF3B82F6)),
                        volumePercent = pct.coerceIn(0, 100),
                        barWidth = barWidth,
                        isEditMode = isEditMode,
                        isMuted = muted,
                        onVolumeChange = { newPct, final -> onCustomVolumeChange(bar, newPct, final) },
                        onMuteClick = { onMuteCustomBar(bar) },
                        onEditClick = { if (isEditMode) onRemoveCustomBar(bar) else onMuteCustomBar(bar) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalVolumeFaderBar(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    volumePercent: Int,
    barWidth: androidx.compose.ui.unit.Dp,
    isEditMode: Boolean,
    channelLabel: String? = null,
    isMuted: Boolean = false,
    onChannelClick: (() -> Unit)? = null,
    onVolumeChange: (Int, Boolean) -> Unit,
    onMuteClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var lastHapticStep by remember { mutableIntStateOf(volumePercent / 5) }
    val currentOnVolumeChange by rememberUpdatedState(onVolumeChange)
    val currentOnEditClick by rememberUpdatedState(onEditClick)
    val currentVolumePercent by rememberUpdatedState(volumePercent)

    val cBar = LocalStreamDockColors.current
    Column(
        modifier = Modifier
            .width(barWidth)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(cBar.cardBg)
            .border(
                width = 1.dp,
                color = if (isEditMode) cBar.accentAmber else accentColor.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header: Icon/Title or Edit button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEditClick),
        ) {
            Icon(
                imageVector = if (isEditMode) Icons.Default.Edit else icon,
                contentDescription = title,
                tint = if (isEditMode) cBar.accentAmber else accentColor,
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = title,
                color = cBar.textPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        // Optional Channel Selector Pill (e.g. Voicemeeter MIC / VAIO / AUX / A1 / A2 / B1)
        if (channelLabel != null && onChannelClick != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Surface(
                onClick = onChannelClick,
                color = accentColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "$channelLabel ▾",
                    color = accentColor,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                )
            }
        }

        // Percentage readout
        Text(
            text = "$volumePercent%",
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(vertical = 3.dp),
        )

        // Vertical Touch Slider Track (Deslizar de arriba 100% a abajo 0%)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 5.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(cBar.deckWellBg)
                .border(0.75.dp, cBar.subtleBorder, RoundedCornerShape(10.dp))
                .pointerInput(isEditMode) {
                    detectTapGestures(
                        onTap = { offset ->
                            if (isEditMode) {
                                currentOnEditClick()
                            } else {
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val ratio = 1f - (offset.y / h).coerceIn(0f, 1f)
                                val pct = (ratio * 100f).roundToInt().coerceIn(0, 100)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnVolumeChange(pct, true)
                            }
                        },
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnEditClick()
                        },
                    )
                }
                .pointerInput(Unit) {
                    var currentDragPct = currentVolumePercent
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val ratio = 1f - (offset.y / h).coerceIn(0f, 1f)
                            currentDragPct = (ratio * 100f).roundToInt().coerceIn(0, 100)
                            currentOnVolumeChange(currentDragPct, false)
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val ratio = 1f - (change.position.y / h).coerceIn(0f, 1f)
                            val pct = (ratio * 100f).roundToInt().coerceIn(0, 100)
                            currentDragPct = pct
                            val step = pct / 5
                            if (step != lastHapticStep) {
                                lastHapticStep = step
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnVolumeChange(pct, false)
                        },
                        onDragEnd = {
                            currentOnVolumeChange(currentDragPct, true)
                        },
                    )
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val fillFraction = (volumePercent / 100f).coerceIn(0f, 1f)

            // Filled Level Bar from bottom to current volumePercent
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fillFraction)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                accentColor,
                                accentColor.copy(alpha = 0.45f),
                            ),
                        ),
                    ),
            )

            // Horizontal Fader Cap Indicator line at top of fill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fillFraction)
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White),
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Bottom Quick Mute Button
        Surface(
            onClick = onMuteClick,
            color = if (isMuted) Color(0xFFF43F5E).copy(alpha = 0.25f) else Color(0xFF23283B),
            shape = RoundedCornerShape(8.dp),
            border = if (isMuted) BorderStroke(1.dp, Color(0xFFF43F5E)) else null,
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = "Silenciar $title",
                    tint = Color(0xFFF43F5E),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
fun PageSelector(
    profiles: List<Profile>,
    activeProfileId: String,
    compact: Boolean = false,
    hasPcVolumeBar: Boolean = false,
    hasSpotifyVolumeBar: Boolean = false,
    hasVoicemeeterVolumeBar: Boolean = false,
    onSelectPage: (String) -> Unit,
    onAddClick: () -> Unit,
    onTogglePcVolumeBar: () -> Unit = {},
    onToggleSpotifyVolumeBar: () -> Unit = {},
    onToggleVoicemeeterVolumeBar: () -> Unit = {},
) {
    val c = LocalStreamDockColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        profiles.forEach { profile ->
            val isSelected = profile.id == activeProfileId
            Surface(
                modifier = Modifier
                    .padding(end = 7.dp)
                    .clickable { onSelectPage(profile.id) },
                color = if (isSelected) c.navIndicatorBg else c.cardBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = if (isSelected) 1.dp else 0.75.dp,
                    color = if (isSelected) c.accent else c.subtleBorder,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 10.dp else 13.dp,
                        vertical = if (compact) 5.dp else 7.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(c.accent),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = profile.name,
                        color = if (isSelected) c.textPrimary else c.textSecondary,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${profile.gridRows}×${profile.gridCols}",
                        color = if (isSelected) c.accent else c.textTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .padding(end = 6.dp)
                .clickable(onClick = onAddClick),
            color = c.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(0.75.dp, c.subtleBorder),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 9.dp else 11.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Añadir Página",
                    tint = c.accent,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Página",
                    color = c.accent,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Botón rápido para mostrar/ocultar Barra Vertical de Volumen PC en el Perfil
        Surface(
            modifier = Modifier
                .padding(end = 6.dp)
                .clickable(onClick = onTogglePcVolumeBar),
            color = if (hasPcVolumeBar) c.accentPurple.copy(alpha = 0.18f) else c.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = if (hasPcVolumeBar) 1.dp else 0.75.dp,
                color = if (hasPcVolumeBar) c.accentPurple else c.subtleBorder,
            ),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 9.dp else 11.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hasPcVolumeBar) "🎚️ Vol PC ✓" else "🎚️ +Vol PC",
                    color = if (hasPcVolumeBar) c.accentPurple else c.textSecondary,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Botón rápido para mostrar/ocultar Barra Vertical de Volumen Spotify en el Perfil
        Surface(
            modifier = Modifier
                .padding(end = 6.dp)
                .clickable(onClick = onToggleSpotifyVolumeBar),
            color = if (hasSpotifyVolumeBar) Color(0xFF1DB954).copy(alpha = 0.16f) else c.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = if (hasSpotifyVolumeBar) 1.dp else 0.75.dp,
                color = if (hasSpotifyVolumeBar) Color(0xFF1DB954) else c.subtleBorder,
            ),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 9.dp else 11.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hasSpotifyVolumeBar) "🟢 Vol Spotify ✓" else "🟢 +Spotify",
                    color = if (hasSpotifyVolumeBar) Color(0xFF1DB954) else c.textSecondary,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Botón rápido para mostrar/ocultar Barra Vertical de Volumen Voicemeeter en el Perfil
        Surface(
            modifier = Modifier.clickable(onClick = onToggleVoicemeeterVolumeBar),
            color = if (hasVoicemeeterVolumeBar) Color(0xFFFF9F0A).copy(alpha = 0.16f) else c.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = if (hasVoicemeeterVolumeBar) 1.dp else 0.75.dp,
                color = if (hasVoicemeeterVolumeBar) Color(0xFFFF9F0A) else c.subtleBorder,
            ),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 9.dp else 11.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hasVoicemeeterVolumeBar) "🎛️ VM ✓" else "🎛️ +VM",
                    color = if (hasVoicemeeterVolumeBar) Color(0xFFFF9F0A) else c.textSecondary,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun EmptyStateView(onCreateClick: () -> Unit) {
    val s = LocalAppStrings.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.NoteAdd,
                contentDescription = null,
                tint = Color(0xFF232838),
                modifier = Modifier.size(100.dp),
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = s.emptyDeckTitle,
                color = Color(0xFF9499B0),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onCreateClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2563EB),
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .height(48.dp)
                    .padding(horizontal = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = s.createFirstPage,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickMenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = Color(0xFF1E2232),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFF2B3249)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal data class DeckCellPlacement(
    val position: Int,
    val row: Int,
    val col: Int,
    val colSpan: Int,
    val rowSpan: Int,
)

/**
 * Calcula la ubicación 2D de cada celda de la cuadrícula respetando tanto `colSpan` (ancho)
 * como `rowSpan` (alto) con expansión automática multidireccional:
 * - Cada botón activo conserva su `position` original (al volver a 1×1 regresa a su celda).
 * - Si no cabe hacia la derecha o hacia abajo (por borde o por otro botón configurado), busca
 *   automáticamente espacios libres adyacentes en cualquier dirección (izquierda, arriba o mixto).
 * - Nunca pisa otros botones configurados ni se desborda fuera de la cuadrícula.
 */
internal fun computeDeckGridPlacements(
    displayRows: Int,
    displayCols: Int,
    buttonsByPos: Map<Int, ButtonModel>,
): List<DeckCellPlacement> {
    val rows = displayRows.coerceAtLeast(1)
    val cols = displayCols.coerceAtLeast(1)
    val totalSlots = rows * cols
    val occupied = HashSet<Int>(totalSlots)
    val activePositions = ArrayList<Int>()

    // 1) Reservar las celdas ancla de todos los botones activos (configurados o con tamaño > 1×1)
    for (pos in 0 until totalSlots) {
        val btn = buttonsByPos[pos]
        if (btn != null && isDeckTileActive(btn)) {
            occupied.add(pos)
            activePositions.add(pos)
        }
    }

    val placements = ArrayList<DeckCellPlacement>(totalSlots)

    // 2) Expandir cada botón activo tomando los espacios libres más cercanos en cualquier dirección
    for (pos in activePositions) {
        val btn = buttonsByPos[pos]!!
        val anchorRow = pos / cols
        val anchorCol = pos % cols
        val reqColSpan = btn.colSpan.coerceIn(1, 4)
        val reqRowSpan = btn.rowSpan.coerceIn(1, 4)

        val placement = if (reqColSpan == 1 && reqRowSpan == 1) {
            DeckCellPlacement(
                position = pos,
                row = anchorRow,
                col = anchorCol,
                colSpan = 1,
                rowSpan = 1,
            )
        } else {
            findBestSpanRect(
                anchorRow = anchorRow,
                anchorCol = anchorCol,
                requestedColSpan = reqColSpan,
                requestedRowSpan = reqRowSpan,
                rows = rows,
                cols = cols,
                occupied = occupied,
            )
        }

        for (rr in placement.row until placement.row + placement.rowSpan) {
            for (cc in placement.col until placement.col + placement.colSpan) {
                occupied.add(rr * cols + cc)
            }
        }
        placements.add(placement)
    }

    // 3) Emitir las celdas vacías que no fueron absorbidas por ningún botón expandido
    for (pos in 0 until totalSlots) {
        if (pos !in occupied) {
            placements.add(
                DeckCellPlacement(
                    position = pos,
                    row = pos / cols,
                    col = pos % cols,
                    colSpan = 1,
                    rowSpan = 1,
                ),
            )
        }
    }

    placements.sortBy { it.position }
    return placements
}

private fun isDeckTileActive(btn: ButtonModel): Boolean =
    com.streamdock.pro.data.repository.StreamDockRepository.isButtonConfigured(btn) ||
        btn.colSpan > 1 ||
        btn.rowSpan > 1

private fun findBestSpanRect(
    anchorRow: Int,
    anchorCol: Int,
    requestedColSpan: Int,
    requestedRowSpan: Int,
    rows: Int,
    cols: Int,
    occupied: Set<Int>,
): DeckCellPlacement {
    val maxW = requestedColSpan.coerceIn(1, cols)
    val maxH = requestedRowSpan.coerceIn(1, rows)

    var bestRow = anchorRow
    var bestCol = anchorCol
    var bestW = 1
    var bestH = 1
    var bestArea = 1
    var bestDimDiff = (maxW - 1) + (maxH - 1)
    var bestShiftScore = 0

    for (h in maxH downTo 1) {
        val minStartRow = (anchorRow - h + 1).coerceAtLeast(0)
        val maxStartRow = anchorRow.coerceAtMost(rows - h)
        if (minStartRow > maxStartRow) continue

        for (w in maxW downTo 1) {
            val area = w * h
            if (area < bestArea) continue

            val minStartCol = (anchorCol - w + 1).coerceAtLeast(0)
            val maxStartCol = anchorCol.coerceAtMost(cols - w)
            if (minStartCol > maxStartCol) continue

            val dimDiff = (maxW - w) + (maxH - h)

            for (sr in maxStartRow downTo minStartRow) {
                for (sc in maxStartCol downTo minStartCol) {
                    val shiftScore = (anchorCol - sc) + (anchorRow - sr)
                    val isBetter = when {
                        area > bestArea -> true
                        area < bestArea -> false
                        dimDiff < bestDimDiff -> true
                        dimDiff > bestDimDiff -> false
                        shiftScore < bestShiftScore -> true
                        else -> false
                    }
                    if (!isBetter) continue

                    var fits = true
                    check@ for (rr in sr until sr + h) {
                        for (cc in sc until sc + w) {
                            if (rr == anchorRow && cc == anchorCol) continue
                            if ((rr * cols + cc) in occupied) {
                                fits = false
                                break@check
                            }
                        }
                    }
                    if (fits) {
                        bestRow = sr
                        bestCol = sc
                        bestW = w
                        bestH = h
                        bestArea = area
                        bestDimDiff = dimDiff
                        bestShiftScore = shiftScore
                    }
                }
            }
        }
    }

    return DeckCellPlacement(
        position = anchorRow * cols + anchorCol,
        row = bestRow,
        col = bestCol,
        colSpan = bestW,
        rowSpan = bestH,
    )
}
