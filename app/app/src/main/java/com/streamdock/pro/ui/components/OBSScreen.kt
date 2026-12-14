package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

private const val STUDIO_OBS = "OBS"
private const val STUDIO_TIKTOK = "TIKTOK"

@Composable
fun OBSScreen(
    connectionState: WebSocketClient.ConnectionState,
    scenes: List<String>,
    onFetchScenes: () -> Unit,
    onSwitchToScene: (String) -> Unit,
    tiktokState: TikTokLiveStudioState? = null,
    onFetchTikTokState: () -> Unit = {},
    onTikTokAction: (String) -> Unit = {},
    actionResultFlow: SharedFlow<ActionResultEvent>? = null,
    initialStudio: String = STUDIO_OBS,
) {
    var activeStudio by rememberSaveable(initialStudio) { mutableStateOf(initialStudio) }
    var customSceneInput by remember { mutableStateOf("") }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val customScenes = remember {
        mutableStateListOf("Escena Principal", "Gameplay", "Charlando / Just Chatting", "BRB / Pausa")
    }

    LaunchedEffect(actionResultFlow) {
        actionResultFlow?.collect { event ->
            val msg = event.message?.takeIf { it.isNotBlank() } ?: return@collect
            if (!event.ok) {
                feedbackBanner = false to msg
                coroutineScope.launch {
                    delay(3200L)
                    if (feedbackBanner?.second == msg) {
                        feedbackBanner = null
                    }
                }
            }
        }
    }

    LaunchedEffect(connectionState, activeStudio) {
        if (connectionState == WebSocketClient.ConnectionState.CONNECTED) {
            if (activeStudio == STUDIO_OBS) {
                onFetchScenes()
            } else {
                onFetchTikTokState()
            }
        }
    }

    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalStreamDockColors.current.deckWellBg),
    ) {
        val isWide = this.maxWidth >= 560.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Segmented Studio Switcher: OBS Studio | TikTok LIVE Studio
            Surface(
                color = Color(0xFF151822),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFF262B3D)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StudioSegmentButton(
                        title = "🎥 OBS Studio",
                        selected = activeStudio == STUDIO_OBS,
                        accentColor = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f),
                        onClick = { activeStudio = STUDIO_OBS },
                    )
                    StudioSegmentButton(
                        title = "📱 TikTok LIVE",
                        selected = activeStudio == STUDIO_TIKTOK,
                        accentColor = Color(0xFFFE2C55),
                        badgeText = if (tiktokState?.connected == true) "ON" else null,
                        modifier = Modifier.weight(1f),
                        onClick = { activeStudio = STUDIO_TIKTOK },
                    )
                }
            }

            feedbackBanner?.let { (ok, msg) ->
                Surface(
                    color = if (ok) Color(0xFF10281E) else Color(0xFF2B1218),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (ok) Color(0xFF00E676).copy(alpha = 0.6f) else Color(0xFFFF453A).copy(alpha = 0.7f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        color = if (ok) Color(0xFF7CF7B8) else Color(0xFFFFB4B4),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (activeStudio == STUDIO_OBS) {
                ObsStudioContent(
                    isConnected = isConnected,
                    isWide = isWide,
                    scenes = scenes,
                    customScenes = customScenes,
                    customSceneInput = customSceneInput,
                    onCustomSceneInputChange = { customSceneInput = it },
                    onAddCustomScene = {
                        val trimmed = customSceneInput.trim()
                        if (trimmed.isNotBlank() && !customScenes.contains(trimmed)) {
                            customScenes.add(0, trimmed)
                            customSceneInput = ""
                        }
                    },
                    onFetchScenes = onFetchScenes,
                    onSwitchToScene = onSwitchToScene,
                )
            } else {
                TikTokLiveStudioContent(
                    isServerConnected = isConnected,
                    isWide = isWide,
                    state = tiktokState,
                    onSync = onFetchTikTokState,
                    onAction = onTikTokAction,
                )
            }
        }
    }
}

@Composable
private fun StudioSegmentButton(
    title: String,
    selected: Boolean,
    accentColor: Color,
    badgeText: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = if (selected) accentColor.copy(alpha = 0.20f) else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(1.dp, accentColor) else null,
        modifier = modifier.height(38.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                color = if (selected) Color.White else Color(0xFF9499B0),
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (badgeText != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF10B981).copy(alpha = 0.25f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = badgeText,
                        color = Color(0xFF34D399),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ObsStudioContent(
    isConnected: Boolean,
    isWide: Boolean,
    scenes: List<String>,
    customScenes: List<String>,
    customSceneInput: String,
    onCustomSceneInputChange: (String) -> Unit,
    onAddCustomScene: () -> Unit,
    onFetchScenes: () -> Unit,
    onSwitchToScene: (String) -> Unit,
) {
    // Top Status & Sync Bar
    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isConnected) Color(0xFF1E3A2F) else Color(0xFF2D313E)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) Color(0xFF00E676) else Color(0xFFFF9800)),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "CENTRO DE CONTROL OBS STUDIO",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = if (isConnected) "Sincronizado con el servidor de tu PC" else "Conecta tu PC para controlar OBS en vivo",
                        color = Color(0xFF9499B0),
                        fontSize = 11.sp,
                    )
                }
            }

            Button(
                onClick = onFetchScenes,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Sincronizar OBS",
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sincronizar",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ObsMasterControlsCard(onSwitchToScene = onSwitchToScene)
            }
            Box(modifier = Modifier.weight(1.2f)) {
                ObsScenesDeckCard(
                    scenes = scenes,
                    customScenes = customScenes,
                    customSceneInput = customSceneInput,
                    onCustomSceneInputChange = onCustomSceneInputChange,
                    onAddCustomScene = onAddCustomScene,
                    onSwitchToScene = onSwitchToScene,
                )
            }
        }
    } else {
        ObsMasterControlsCard(onSwitchToScene = onSwitchToScene)
        ObsScenesDeckCard(
            scenes = scenes,
            customScenes = customScenes,
            customSceneInput = customSceneInput,
            onCustomSceneInputChange = onCustomSceneInputChange,
            onAddCustomScene = onAddCustomScene,
            onSwitchToScene = onSwitchToScene,
        )
    }
}

@Composable
private fun TikTokLiveStudioContent(
    isServerConnected: Boolean,
    isWide: Boolean,
    state: TikTokLiveStudioState?,
    onSync: () -> Unit,
    onAction: (String) -> Unit,
) {
    val isTtConnected = state?.connected == true
    val statusBadgeColor = when {
        !isServerConnected -> Color(0xFFFF9800)
        !isTtConnected -> Color(0xFFEF4444)
        state?.streamStatus == 2 -> Color(0xFFFE2C55)
        state?.streamStatus == 1 -> Color(0xFFF59E0B)
        else -> Color(0xFF00E676)
    }
    val statusSubtitle = when {
        !isServerConnected -> "Conecta tu PC primero para controlar TikTok LIVE Studio"
        isTtConnected -> {
            val liveText = when (state?.streamStatus) {
                2 -> "EN VIVO"
                1 -> "PAUSADO"
                else -> "Listo (Offline)"
            }
            val recText = if (state?.recording == true) " • REC" else ""
            val sceneText = state?.activeScene?.let { " • $it" } ?: ""
            "$liveText$recText$sceneText"
        }
        !state?.error.isNullOrBlank() -> state?.error.orEmpty()
        else -> "Abre TikTok LIVE Studio en tu PC y toca Sincronizar"
    }

    // Top Status & Sync Card
    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isTtConnected) Color(0xFFFE2C55).copy(alpha = 0.45f) else Color(0xFF2D313E)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusBadgeColor),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "TIKTOK LIVE STUDIO",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = statusSubtitle,
                        color = Color(0xFF9499B0),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = onSync,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFE2C55)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Sincronizar TikTok LIVE Studio",
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sincronizar",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TikTokMasterControlsCard(state = state, onAction = onAction)
                TikTokInteractiveToolsCard(onAction = onAction)
            }
            Box(modifier = Modifier.weight(1.2f)) {
                TikTokScenesAndSourcesCard(state = state, onAction = onAction)
            }
        }
    } else {
        TikTokMasterControlsCard(state = state, onAction = onAction)
        TikTokScenesAndSourcesCard(state = state, onAction = onAction)
        TikTokInteractiveToolsCard(onAction = onAction)
    }
}

@Composable
private fun TikTokMasterControlsCard(
    state: TikTokLiveStudioState?,
    onAction: (String) -> Unit,
) {
    val isLive = state?.streamStatus == 2
    val isPaused = state?.streamStatus == 1
    val isRecording = state?.recording == true
    val isMicMuted = state?.micMuted == true
    val isAudioMuted = state?.audioMuted == true

    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF262B3D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "DIRECTO, GRABACIÓN Y AUDIO",
                color = Color(0xFFFE2C55),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = if (isLive) "Finalizar LIVE" else "Iniciar LIVE",
                    subtitle = if (isLive) "EN VIVO AHORA" else "Transmisión",
                    icon = Icons.Default.Sensors,
                    accentColor = Color(0xFFFE2C55),
                    highlighted = isLive,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("LIVE_START_END") },
                )
                ObsDeckActionTile(
                    title = if (isPaused) "Reanudar" else "Pausar LIVE",
                    subtitle = if (isPaused) "EN PAUSA" else "Pausa rápida",
                    icon = Icons.Default.Pause,
                    accentColor = Color(0xFFF59E0B),
                    highlighted = isPaused,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("LIVE_PAUSE_RESUME") },
                )
                ObsDeckActionTile(
                    title = if (isRecording) "Detener REC" else "Grabar",
                    subtitle = if (isRecording) "GRABANDO" else "Local PC",
                    icon = Icons.Default.FiberManualRecord,
                    accentColor = Color(0xFFEF4444),
                    highlighted = isRecording,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("TOGGLE_RECORD") },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = if (isMicMuted) "Mic MUTE" else "Micrófono",
                    subtitle = if (isMicMuted) "Silenciado" else "Activo",
                    icon = if (isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                    accentColor = if (isMicMuted) Color(0xFFEF4444) else Color(0xFF10B981),
                    highlighted = isMicMuted,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("TOGGLE_MIC") },
                )
                ObsDeckActionTile(
                    title = if (isAudioMuted) "Audio MUTE" else "Audio PC",
                    subtitle = if (isAudioMuted) "Silenciado" else "Activo",
                    icon = if (isAudioMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    accentColor = if (isAudioMuted) Color(0xFFF97316) else Color(0xFF25F4EE),
                    highlighted = isAudioMuted,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("TOGGLE_AUDIO") },
                )
                ObsDeckActionTile(
                    title = "Destacado",
                    subtitle = "Crear Clip",
                    icon = Icons.Default.Star,
                    accentColor = Color(0xFFEAB308),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("HIGHLIGHT") },
                )
            }
        }
    }
}

@Composable
private fun TikTokScenesAndSourcesCard(
    state: TikTokLiveStudioState?,
    onAction: (String) -> Unit,
) {
    val scenes = state?.scenes.orEmpty()
    val activeSceneName = state?.activeScene
    val activeSceneObj = scenes.find { it.name == activeSceneName } ?: scenes.firstOrNull()

    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF262B3D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "ESCENAS Y FUENTES EN VIVO",
                color = Color(0xFF25F4EE),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (scenes.isEmpty()) {
                Text(
                    text = "No hay escenas sincronizadas todavía. Abre TikTok LIVE Studio en tu PC y toca Sincronizar.",
                    color = Color(0xFF9499B0),
                    fontSize = 12.sp,
                )
            } else {
                // Escenas (2 columnas)
                val sceneRows = scenes.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sceneRows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { scene ->
                                val isActive = scene.name == activeSceneName
                                Surface(
                                    color = if (isActive) Color(0xFFFE2C55).copy(alpha = 0.22f) else Color(0xFF1E2231),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) Color(0xFFFE2C55) else Color(0xFF334155),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .clickable { onAction("SCENE:${scene.name}") },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Movie,
                                            contentDescription = null,
                                            tint = if (isActive) Color(0xFFFE2C55) else Color(0xFF25F4EE),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = scene.name,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Fuentes de la escena activa
                if (activeSceneObj != null && activeSceneObj.sources.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "FUENTES DE '${activeSceneObj.name.uppercase()}'",
                        color = Color(0xFF9499B0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        activeSceneObj.sources.forEach { src ->
                            Surface(
                                color = if (src.visible) Color(0xFF1C2434) else Color(0xFF161822),
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (src.visible) Color(0xFF25F4EE).copy(alpha = 0.45f) else Color(0xFF2B2F40),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAction("SOURCE_TOGGLE:${activeSceneObj.name}|${src.value}|${src.label}")
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = if (src.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                            contentDescription = if (src.visible) "Visible" else "Oculta",
                                            tint = if (src.visible) Color(0xFF25F4EE) else Color(0xFF64748B),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = src.label,
                                            color = if (src.visible) Color.White else Color(0xFF8C92A8),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = if (src.visible) "VISIBLE" else "OCULTA",
                                        color = if (src.visible) Color(0xFF25F4EE) else Color(0xFF64748B),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TikTokInteractiveToolsCard(
    onAction: (String) -> Unit,
) {
    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF262B3D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "HERRAMIENTAS INTERACTIVAS LIVE",
                color = Color(0xFFA855F7),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = "Co-Host",
                    subtitle = "Anfitriones",
                    icon = Icons.Default.Groups,
                    accentColor = Color(0xFF06B6D4),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("CO_HOST") },
                )
                ObsDeckActionTile(
                    title = "Multi-Guest",
                    subtitle = "Invitados",
                    icon = Icons.Default.Groups,
                    accentColor = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("MULTI_GUEST") },
                )
                ObsDeckActionTile(
                    title = "Cofre",
                    subtitle = "Treasure Box",
                    icon = Icons.Default.AutoAwesome,
                    accentColor = Color(0xFF8B5CF6),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("TREASURE_BOX") },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = "Encuesta",
                    subtitle = "Votación",
                    icon = Icons.Default.Star,
                    accentColor = Color(0xFF10B981),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("VOTE") },
                )
                ObsDeckActionTile(
                    title = "Meta LIVE",
                    subtitle = "Objetivos",
                    icon = Icons.Default.Sensors,
                    accentColor = Color(0xFF6366F1),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("LIVE_GOAL") },
                )
                ObsDeckActionTile(
                    title = "Sonidos",
                    subtitle = "Efectos LIVE",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    accentColor = Color(0xFFEC4899),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction("SOUND_EFFECT") },
                )
            }
        }
    }
}

@Composable
private fun ObsMasterControlsCard(
    onSwitchToScene: (String) -> Unit,
) {
    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF262B3D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "TRANSMISIÓN Y GRABACIÓN (1 TOQUE)",
                color = Color(0xFF38BDF8),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = "Stream ON/OFF",
                    subtitle = "Transmitir",
                    icon = Icons.Default.Sensors,
                    accentColor = Color(0xFFEF4444),
                    modifier = Modifier.weight(1f),
                    onClick = { onSwitchToScene("START_STREAM") },
                )
                ObsDeckActionTile(
                    title = "Grabar ON/OFF",
                    subtitle = "Grabación",
                    icon = Icons.Default.FiberManualRecord,
                    accentColor = Color(0xFFF97316),
                    modifier = Modifier.weight(1f),
                    onClick = { onSwitchToScene("START_RECORD") },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ObsDeckActionTile(
                    title = "Pausar Rec",
                    subtitle = "Pausa/Reanudar",
                    icon = Icons.Default.Pause,
                    accentColor = Color(0xFFF59E0B),
                    modifier = Modifier.weight(1f),
                    onClick = { onSwitchToScene("PAUSE_RECORD") },
                )
                ObsDeckActionTile(
                    title = "Replay Buffer",
                    subtitle = "Guardar Clip",
                    icon = Icons.Default.Replay,
                    accentColor = Color(0xFF10B981),
                    modifier = Modifier.weight(1f),
                    onClick = { onSwitchToScene("SAVE_REPLAY") },
                )
                ObsDeckActionTile(
                    title = "Mute Audio",
                    subtitle = "Mic / Desktop",
                    icon = Icons.AutoMirrored.Filled.VolumeOff,
                    accentColor = Color(0xFFA855F7),
                    modifier = Modifier.weight(1f),
                    onClick = { onSwitchToScene("TOGGLE_MUTE") },
                )
            }
        }
    }
}

@Composable
private fun ObsScenesDeckCard(
    scenes: List<String>,
    customScenes: List<String>,
    customSceneInput: String,
    onCustomSceneInputChange: (String) -> Unit,
    onAddCustomScene: () -> Unit,
    onSwitchToScene: (String) -> Unit,
) {
    val allSceneItems: List<Pair<String, String>> = remember(scenes, customScenes.toList()) {
        val list = mutableListOf<Pair<String, String>>()
        val ignoreCommands = setOf("START_RECORD", "START_STREAM", "TOGGLE_MUTE", "PAUSE_RECORD", "SAVE_REPLAY")
        scenes.filter { it !in ignoreCommands }.forEach { cmd ->
            val label = when {
                cmd.startsWith("SOURCE_TOGGLE:") -> {
                    val parts = cmd.removePrefix("SOURCE_TOGGLE:").split("|", limit = 2)
                    if (parts.size == 2) "👁️ ${parts[1]}" else cmd
                }
                cmd.startsWith("MUTE_INPUT:") -> "🎙️ ${cmd.removePrefix("MUTE_INPUT:")}"
                else -> "🎬 $cmd"
            }
            list.add(label to cmd)
        }
        customScenes.forEach { sceneName ->
            if (list.none { it.second.equals(sceneName, ignoreCase = true) }) {
                list.add("🎬 $sceneName" to sceneName)
            }
        }
        list
    }

    Surface(
        color = Color(0xFF151822),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF262B3D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "CAMBIADOR RÁPIDO DE ESCENAS Y FUENTES",
                color = Color(0xFF38BDF8),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Quick Add Scene Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StyledInput(
                    value = customSceneInput,
                    onValueChange = onCustomSceneInputChange,
                    label = "Añadir Escena de OBS",
                    placeholder = "Ej: Escena Gameplay",
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onAddCustomScene,
                    modifier = Modifier
                        .size(46.dp)
                        .background(Color(0xFF2563EB), RoundedCornerShape(12.dp)),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Añadir Escena",
                        tint = Color.White,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2-Column Chunked Grid (scroll-friendly inside parent verticalScroll)
            val rows = allSceneItems.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { (title, command) ->
                            Surface(
                                color = Color(0xFF1E2231),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF334155)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clickable { onSwitchToScene(command) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Movie,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = title,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ObsDeckActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (highlighted) accentColor.copy(alpha = 0.22f) else Color(0xFF1D202D),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) accentColor else accentColor.copy(alpha = 0.5f),
        ),
        modifier = modifier
            .height(78.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accentColor,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color(0xFF9499B0),
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
