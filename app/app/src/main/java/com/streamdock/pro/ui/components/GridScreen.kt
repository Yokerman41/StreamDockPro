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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.AudioState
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

private fun resolveLiveTally(
    button: ButtonModel?,
    audioState: AudioState?,
    voicemeeterState: VoicemeeterState?,
    tiktokState: TikTokLiveStudioState?,
): TileLiveTally {
    if (button == null || button.actionType.isBlank() || button.actionType == "NONE") {
        return TileLiveTally()
    }
    val type = button.actionType.uppercase()
    val value = button.actionValue.trim()
    val upperVal = value.uppercase()

    // 1. Audio PC & Spotify
    if (type == "MEDIA_CONTROL") {
        if (upperVal == "VOLUME_MUTE") {
            return TileLiveTally(isMuted = audioState?.pcMuted == true)
        }
        if (upperVal == "SPOTIFY_MUTE") {
            return TileLiveTally(isMuted = audioState?.spotifyMuted == true)
        }
    }

    // 2. TikTok LIVE Studio
    if (type == "TIKTOK_LIVE_STUDIO" && tiktokState != null && tiktokState.connected) {
        return when {
            upperVal == "LIVE_START_END" -> TileLiveTally(isLive = tiktokState.streamStatus == 1)
            upperVal == "TOGGLE_RECORD" -> TileLiveTally(isLive = tiktokState.recording)
            upperVal == "TOGGLE_MIC" -> TileLiveTally(isMuted = tiktokState.micMuted)
            upperVal == "TOGGLE_AUDIO" -> TileLiveTally(isMuted = tiktokState.audioMuted)
            upperVal.startsWith("SWITCH_SCENE:") -> {
                val sceneName = value.substringAfter(":").trim()
                val active = !tiktokState.activeScene.isNullOrBlank() &&
                    tiktokState.activeScene.equals(sceneName, ignoreCase = true)
                TileLiveTally(isActive = active)
            }
            upperVal.startsWith("TOGGLE_SOURCE:") -> {
                val sourceId = value.substringAfter(":").trim()
                val source = tiktokState.scenes
                    .asSequence()
                    .flatMap { it.sources.asSequence() }
                    .firstOrNull { it.value.equals(sourceId, ignoreCase = true) || it.label.equals(sourceId, ignoreCase = true) }
                TileLiveTally(isActive = source?.visible == true)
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
    voicemeeterState: VoicemeeterState? = null,
    obsScenes: List<String> = emptyList(),
    onFetchObsScenes: () -> Unit = {},
    tiktokState: TikTokLiveStudioState? = null,
    onFetchTikTokState: () -> Unit = {},
    actionResultFlow: SharedFlow<ActionResultEvent>? = null,
    onButtonPress: (position: Int) -> Unit,
    onButtonPushToTalk: (position: Int, isDown: Boolean) -> Unit = { _, _ -> },
    onButtonLongPressAction: (position: Int) -> Unit = {},
    onCreatePage: (String, Int, Int) -> Unit,
    onSelectPage: (String) -> Unit,
    onUpdateButton: (profileId: String, position: Int, label: String, icon: String, color: String, type: String, value: String) -> Unit,
    onUpdateButtonModel: (ButtonModel) -> Unit = {},
    onToggleProfileVolumeDock: (profileId: String, isPc: Boolean) -> Unit = { _, _ -> },
    onDeleteButton: (profileId: String, position: Int) -> Unit,
    onMoveButton: (profileId: String, fromPosition: Int, toPosition: Int) -> Unit,
    onDuplicateButton: (profileId: String, fromPosition: Int) -> Unit = { _, _ -> },
    onQuickAction: (actionType: String, actionValue: String) -> Unit = { _, _ -> },
) {
    var showNamingDialog by remember { mutableStateOf(value = false) }
    var selectedButtonForConfig by remember { mutableStateOf<ButtonModel?>(null) }
    var quickMenuButton by remember { mutableStateOf<ButtonModel?>(null) }
    var movingFromPosition by remember(workspace?.activeProfileId) { mutableStateOf<Int?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val tileFeedbackByPos = remember { mutableStateMapOf<Int, TileFeedback>() }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val isOffline = connectionState != WebSocketClient.ConnectionState.CONNECTED
    val s = LocalAppStrings.current

    LaunchedEffect(actionResultFlow) {
        actionResultFlow?.collect { event ->
            val pos = event.position
            if (pos != null) {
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

    // Sincronizar faders Voicemeeter con las ganancias reales de cada Strip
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

    if (showNamingDialog) {
        PageNamingDialog(
            onDismiss = { showNamingDialog = false },
            onConfirm = { name, rows, cols ->
                onCreatePage(name, rows, cols)
                showNamingDialog = false
            },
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
                            onButtonPress(btn.position)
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

            // Sync external activeProfileId changes (e.g., PC auto-switch or GOTO_PAGE) into pagerState
            LaunchedEffect(activeIndex, profiles.size) {
                if (pagerState.currentPage != activeIndex && activeIndex in profiles.indices) {
                    pagerState.animateScrollToPage(activeIndex)
                }
            }

            // Sync user swipe on HorizontalPager back to activeProfileId
            LaunchedEffect(pagerState, profiles) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        val targetProfile = profiles.getOrNull(pageIdx)
                        if (targetProfile != null && targetProfile.id != workspace.activeProfileId) {
                            movingFromPosition = null
                            onSelectPage(targetProfile.id)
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

                PageSelector(
                    profiles = profiles,
                    activeProfileId = currentProfile.id,
                    compact = isLandscape,
                    hasPcVolumeBar = hasPcDock,
                    hasSpotifyVolumeBar = hasSpotifyDock,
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
                val hasVolumeBarSpace = showPcDock || showSpotifyDock

                val rawRows = pageProfile.gridRows.coerceAtLeast(1)
                val rawCols = pageProfile.gridCols.coerceAtLeast(1)

                // Adaptabilidad inteligente: en horizontal (Landscape), rotamos perfiles verticales
                val displayCols = if (isLandscape && rawRows > rawCols) rawRows else rawCols
                val displayRows = if (isLandscape && rawRows > rawCols) rawCols else rawRows
                val totalCells = rawRows * rawCols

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

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(displayCols),
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            verticalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                count = totalCells,
                                key = { index -> "${pageProfile.id}:$index" },
                            ) { index ->
                                val button = pageButtonsByPos[index]
                                val isBeingMoved = movingFromPosition == index
                                val isMoveTarget = movingFromPosition != null && movingFromPosition != index
                                val isPcSliderTile = button?.actionValue.equals("VOLUME_SLIDER_PC", ignoreCase = true)
                                val isSpotifySliderTile = button?.actionValue.equals("VOLUME_SLIDER_SPOTIFY", ignoreCase = true)
                                val isVmSliderTile = button?.actionValue?.startsWith("VOLUME_SLIDER_VM_", ignoreCase = true) == true
                                val vmActionKey = button?.actionValue.orEmpty()
                                val liveTally = resolveLiveTally(button, audioState, voicemeeterState, tiktokState)

                                val hasSecondaryAction = !button?.longPressActionType.isNullOrBlank() &&
                                    button?.longPressActionType != "NONE" &&
                                    !button?.longPressActionValue.isNullOrBlank()
                                val isMultiActionBtn = button?.actionType.equals("MULTI_ACTION", ignoreCase = true)

                                ButtonTile(
                                    position = index,
                                    label = button?.label.orEmpty(),
                                    iconName = button?.iconName,
                                    iconTint = button?.iconTint,
                                    backgroundColor = button?.backgroundColor,
                                    fontSize = button?.fontSize,
                                    actionType = button?.actionType,
                                    actionValue = button?.actionValue,
                                    isActive = liveTally.isActive,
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
                                    tileHeight = tileHeight,
                                    sliderVolumePercent = when {
                                        isPcSliderTile -> pcVolumePercent
                                        isSpotifySliderTile -> spotifyVolumePercent
                                        isVmSliderTile -> vmSliderPercents[vmActionKey] ?: 100
                                        else -> null
                                    },
                                    onSliderVolumeChange = when {
                                        isPcSliderTile -> { pct, final -> updatePcVolume(pct, final) }
                                        isSpotifySliderTile -> { pct, final -> updateSpotifyVolume(pct, final) }
                                        isVmSliderTile -> { pct, final -> updateVmVolume(vmActionKey, pct, final) }
                                        else -> null
                                    },
                                    onPushToTalkChange = if (button?.isPushToTalk == true) {
                                        { isDown -> onButtonPushToTalk(index, isDown) }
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
                                        } else {
                                            onButtonPress(index)
                                        }
                                    },
                                    onLongClick = {
                                        if (movingFromPosition != null) {
                                            movingFromPosition = null
                                        } else if (isEditMode) {
                                            movingFromPosition = index
                                        } else if (hasSecondaryAction) {
                                            onButtonLongPressAction(index)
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
                    }

                    // ESPACIO DEDICADO DE BARRAS DE VOLUMEN DENTRO DEL PERFIL (DESACOPLADO DE LA CUADRÍCULA)
                    if (hasVolumeBarSpace) {
                        ProfileVolumeFaderDock(
                            showPcDock = showPcDock,
                            showSpotifyDock = showSpotifyDock,
                            pcVolumePercent = pcVolumePercent,
                            spotifyVolumePercent = spotifyVolumePercent,
                            isCompact = !isLandscape,
                            isEditMode = isEditMode,
                            onPcVolumeChange = updatePcVolume,
                            onSpotifyVolumeChange = updateSpotifyVolume,
                            onMutePc = { onQuickAction("MEDIA_CONTROL", "VOLUME_MUTE") },
                            onMuteSpotify = { onQuickAction("MEDIA_CONTROL", "SPOTIFY_MUTE") },
                            onClosePcDock = { onToggleProfileVolumeDock(pageProfile.id, true) },
                            onCloseSpotifyDock = { onToggleProfileVolumeDock(pageProfile.id, false) },
                        )
                    }
                }
            }
        } else {
            EmptyStateView(onCreateClick = { showNamingDialog = true })
        }
    }
}

@Composable
private fun ProfileVolumeFaderDock(
    showPcDock: Boolean,
    showSpotifyDock: Boolean,
    pcVolumePercent: Int,
    spotifyVolumePercent: Int,
    isCompact: Boolean,
    isEditMode: Boolean,
    onPcVolumeChange: (Int, Boolean) -> Unit,
    onSpotifyVolumeChange: (Int, Boolean) -> Unit,
    onMutePc: () -> Unit,
    onMuteSpotify: () -> Unit,
    onClosePcDock: () -> Unit,
    onCloseSpotifyDock: () -> Unit,
) {
    val cDock = LocalStreamDockColors.current
    Surface(
        color = cDock.sidebarBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.75.dp, cDock.subtleBorder),
        modifier = Modifier.fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (isCompact) 6.dp else 8.dp, vertical = 8.dp),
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
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp),
            ) {
                if (showPcDock) {
                    VerticalVolumeFaderBar(
                        title = "PC",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        accentColor = Color(0xFFA855F7),
                        volumePercent = pcVolumePercent,
                        barWidth = if (isCompact) 50.dp else 56.dp,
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
                        barWidth = if (isCompact) 50.dp else 56.dp,
                        isEditMode = isEditMode,
                        onVolumeChange = onSpotifyVolumeChange,
                        onMuteClick = onMuteSpotify,
                        onEditClick = onCloseSpotifyDock,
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
            color = Color(0xFF23283B),
            shape = RoundedCornerShape(8.dp),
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
    onSelectPage: (String) -> Unit,
    onAddClick: () -> Unit,
    onTogglePcVolumeBar: () -> Unit = {},
    onToggleSpotifyVolumeBar: () -> Unit = {},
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
            modifier = Modifier.clickable(onClick = onToggleSpotifyVolumeBar),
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
