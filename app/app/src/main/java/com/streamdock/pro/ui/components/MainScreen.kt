package com.streamdock.pro.ui.components

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.network.discovery.DiscoveryManager
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.AudioMixerState
import com.streamdock.pro.network.dto.AudioState
import com.streamdock.pro.network.dto.LiveStateSnapshot
import com.streamdock.pro.network.dto.SystemMetricsState
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.dto.VoicemeeterState
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.AppLanguage
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.AppThemeMode
import com.streamdock.pro.ui.theme.AppUiStyle
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.flow.SharedFlow

@Composable
fun MainScreen(
    workspace: Workspace?,
    connectionState: WebSocketClient.ConnectionState,
    onButtonPress: (profileId: String, position: Int) -> Unit,
    onButtonPushToTalk: (profileId: String, position: Int, isDown: Boolean) -> Unit = { _, _, _ -> },
    onButtonLongPressAction: (profileId: String, position: Int) -> Unit = { _, _ -> },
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
    actionResultFlow: SharedFlow<ActionResultEvent>? = null,
    panelNavigationFlow: SharedFlow<String>? = null,
    currentConnectionMode: String,
    onModeSelected: (String) -> Unit,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    discoveredServers: List<DiscoveryManager.DiscoveredServer>,
    onConnectToServer: (String, Int) -> Unit,
    onUsbSelected: () -> Unit,
    onDeleteProfile: () -> Unit,
    obsScenes: List<String>,
    onFetchObsScenes: () -> Unit,
    onSwitchToScene: (String) -> Unit,
    tiktokState: TikTokLiveStudioState? = null,
    onFetchTikTokState: () -> Unit = {},
    onTikTokAction: (String) -> Unit = {},
    onQuickAction: (actionType: String, actionValue: String) -> Unit = { _, _ -> },
    processes: List<com.streamdock.pro.network.dto.ProcessItem> = emptyList(),
    onFetchProcesses: () -> Unit = {},
    onKillProcess: (Long) -> Unit = {},
    audioState: AudioState? = null,
    voicemeeterState: VoicemeeterState? = null,
    onFetchVoicemeeterState: () -> Unit = {},
    onToggleVoicemeeterParam: (String) -> Unit = {},
    systemMetrics: SystemMetricsState? = null,
    systemMetricsHistory: List<SystemMetricsState> = emptyList(),
    onFetchSystemMetrics: () -> Unit = {},
    pairingPin: String = "",
    onPairingPinChanged: (String) -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.AUTO,
    onAppLanguageChanged: (AppLanguage) -> Unit = {},
    uiStyle: AppUiStyle = AppUiStyle.MAC_STUDIO,
    onUiStyleChanged: (AppUiStyle) -> Unit = {},
    themeMode: AppThemeMode = AppThemeMode.DARK,
    onThemeModeChanged: (AppThemeMode) -> Unit = {},
    onQuickToggleTheme: () -> Unit = {},
    audioMixerState: AudioMixerState? = null,
    liveState: LiveStateSnapshot? = null,
    toggleStates: Map<String, Boolean> = emptyMap(),
    onFetchAudioMixer: () -> Unit = {},
    onSetAppVolume: (String, Int) -> Unit = { _, _ -> },
    onToggleAppMute: (String) -> Unit = {},
    onToggleMicMute: () -> Unit = {},
    onSetMicVolume: (Int) -> Unit = {},
    onSelectAudioOutput: (String) -> Unit = {},
    onCycleAudioOutput: () -> Unit = {},
    onSetDeviceVolume: (String, Int) -> Unit = { _, _ -> },
    onToggleDeviceMute: (String) -> Unit = {},
    onRemoveCustomVolumeBar: (String, String) -> Unit = { _, _ -> },
    onButtonToggleOrAction: (ButtonModel) -> Unit = { btn -> onButtonPress(btn.profileId, btn.position) },
    onButtonDoubleTap: (ButtonModel) -> Unit = {},
    onDialRotate: (ButtonModel, Int, Int) -> Unit = { _, _, _ -> },
    onDialPress: (ButtonModel) -> Unit = {},
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    var selectedRoute by rememberSaveable { mutableStateOf(NavItem.Panel.route) }
    var initialObsStudio by rememberSaveable { mutableStateOf("OBS") }
    var isEditMode by rememberSaveable { mutableStateOf(false) }
    var isConsoleMode by rememberSaveable { mutableStateOf(false) }
    val isPanelRoute = selectedRoute == NavItem.Panel.route
    val isSubPanelRoute = selectedRoute == NavItem.Aplicaciones.route || selectedRoute == NavItem.OBS.route
    val canDeleteProfile = isPanelRoute && (workspace?.profiles?.size ?: 0) > 1
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val activeProfileName = workspace?.profiles
        ?.find { it.id == workspace.activeProfileId }
        ?.name ?: "Stream Dock"

    LaunchedEffect(panelNavigationFlow) {
        panelNavigationFlow?.collect { target ->
            when (target.uppercase()) {
                "PANEL:QUICK_DECK" -> {
                    isConsoleMode = false
                    selectedRoute = NavItem.Aplicaciones.route
                }
                "PANEL:OBS_STUDIO" -> {
                    isConsoleMode = false
                    initialObsStudio = "OBS"
                    selectedRoute = NavItem.OBS.route
                }
                "PANEL:TIKTOK_LIVE" -> {
                    isConsoleMode = false
                    initialObsStudio = "TIKTOK"
                    selectedRoute = NavItem.OBS.route
                }
                "PANEL:OBS_LIVE" -> {
                    isConsoleMode = false
                    selectedRoute = NavItem.OBS.route
                }
                "PANEL:PC_MONITOR" -> {
                    isConsoleMode = false
                    selectedRoute = NavItem.Monitor.route
                }
            }
        }
    }

    BackHandler(enabled = isSubPanelRoute) {
        selectedRoute = NavItem.Panel.route
    }

    val navItem = when (selectedRoute) {
        NavItem.Panel.route -> NavItem.Panel
        NavItem.Monitor.route -> NavItem.Monitor
        NavItem.Aplicaciones.route -> NavItem.Aplicaciones
        NavItem.OBS.route -> NavItem.OBS
        NavItem.Tareas.route -> NavItem.Tareas
        NavItem.Config.route -> NavItem.Config
        else -> NavItem.Panel
    }

    val onStatusPillClick: () -> Unit = {
        if (selectedRoute != NavItem.Config.route) {
            isConsoleMode = false
            selectedRoute = NavItem.Config.route
        } else {
            onRefreshScan()
        }
    }

    val screenContent: @Composable () -> Unit = {
        when (selectedRoute) {
            NavItem.Panel.route -> {
                GridScreen(
                    workspace = workspace,
                    connectionState = connectionState,
                    isLandscape = isLandscape,
                    isEditMode = isEditMode,
                    isConsoleMode = isConsoleMode,
                    audioState = audioState,
                    audioMixerState = audioMixerState,
                    onFetchAudioMixer = onFetchAudioMixer,
                    onSetDeviceVolume = onSetDeviceVolume,
                    onToggleDeviceMute = onToggleDeviceMute,
                    onSetAppVolume = onSetAppVolume,
                    onToggleAppMute = onToggleAppMute,
                    onToggleMicMute = onToggleMicMute,
                    onRemoveCustomVolumeBar = onRemoveCustomVolumeBar,
                    voicemeeterState = voicemeeterState,
                    onFetchVoicemeeterState = onFetchVoicemeeterState,
                    obsScenes = obsScenes,
                    onFetchObsScenes = onFetchObsScenes,
                    tiktokState = tiktokState,
                    onFetchTikTokState = onFetchTikTokState,
                    liveState = liveState,
                    toggleStates = toggleStates,
                    actionResultFlow = actionResultFlow,
                    onButtonPress = onButtonPress,
                    onButtonToggleOrAction = onButtonToggleOrAction,
                    onButtonDoubleTap = onButtonDoubleTap,
                    onDialRotate = onDialRotate,
                    onDialPress = onDialPress,
                    onButtonPushToTalk = onButtonPushToTalk,
                    onButtonLongPressAction = onButtonLongPressAction,
                    onSetMicVolume = onSetMicVolume,
                    onCreatePage = onCreatePage,
                    onSelectPage = onSelectPage,
                    onUpdateButton = onUpdateButton,
                    onUpdateButtonModel = onUpdateButtonModel,
                    onToggleProfileVolumeDock = onToggleProfileVolumeDock,
                    onToggleProfileVoicemeeterDock = onToggleProfileVoicemeeterDock,
                    onCycleProfileVoicemeeterDockTarget = onCycleProfileVoicemeeterDockTarget,
                    onDeleteButton = onDeleteButton,
                    onMoveButton = onMoveButton,
                    onDuplicateButton = onDuplicateButton,
                    onQuickAction = onQuickAction,
                )
            }
            NavItem.Monitor.route -> {
                SystemMonitorScreen(
                    connectionState = connectionState,
                    metrics = systemMetrics,
                    history = systemMetricsHistory,
                    onFetchMetrics = onFetchSystemMetrics,
                )
            }
            NavItem.Aplicaciones.route -> {
                ApplicationsScreen(
                    connectionState = connectionState,
                    voicemeeterState = voicemeeterState,
                    audioMixerState = audioMixerState,
                    onFetchVoicemeeterState = onFetchVoicemeeterState,
                    onToggleVoicemeeterParam = onToggleVoicemeeterParam,
                    onFetchAudioMixer = onFetchAudioMixer,
                    onSetAppVolume = onSetAppVolume,
                    onToggleAppMute = onToggleAppMute,
                    onToggleMicMute = onToggleMicMute,
                    onSelectAudioOutput = onSelectAudioOutput,
                    onCycleAudioOutput = onCycleAudioOutput,
                    onQuickAction = onQuickAction,
                )
            }
            NavItem.OBS.route -> {
                OBSScreen(
                    connectionState = connectionState,
                    scenes = obsScenes,
                    onFetchScenes = onFetchObsScenes,
                    onSwitchToScene = onSwitchToScene,
                    tiktokState = tiktokState,
                    onFetchTikTokState = onFetchTikTokState,
                    onTikTokAction = onTikTokAction,
                    actionResultFlow = actionResultFlow,
                    initialStudio = initialObsStudio,
                )
            }
            NavItem.Tareas.route -> {
                TaskManagerScreen(
                    connectionState = connectionState,
                    processes = processes,
                    onFetchProcesses = onFetchProcesses,
                    onKillProcess = onKillProcess,
                )
            }
            NavItem.Config.route -> {
                ConfigurationScreen(
                    currentMode = currentConnectionMode,
                    connectionState = connectionState,
                    onModeSelected = onModeSelected,
                    isScanning = isScanning,
                    onRefreshScan = onRefreshScan,
                    discoveredServers = discoveredServers,
                    onServerSelected = onConnectToServer,
                    onUsbSelected = onUsbSelected,
                    pairingPin = pairingPin,
                    onPairingPinChanged = onPairingPinChanged,
                    appLanguage = appLanguage,
                    onAppLanguageChanged = onAppLanguageChanged,
                    uiStyle = uiStyle,
                    onUiStyleChanged = onUiStyleChanged,
                    themeMode = themeMode,
                    onThemeModeChanged = onThemeModeChanged,
                )
            }
        }
    }

    if (isConsoleMode && isPanelRoute) {
        // Modo Consola Pantalla Completa (100% Stream Deck Hardware View)
        val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.deckWellBg)
                .displayCutoutPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) c.accentGreen else c.accentAmber),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$activeProfileName  •  ${s.consoleSwipeHint}",
                        color = c.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = { isConsoleMode = false },
                        color = c.cardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.75.dp, c.subtleBorder),
                        modifier = Modifier.height(26.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = s.consoleMenuBtn,
                                tint = c.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = s.consoleMenuBtn,
                                color = c.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    screenContent()
                }
            }
        }
    } else if (uiStyle == AppUiStyle.GRAPHITE_ZEN) {
        // OPCIÓN 5 — Minimal Graphite Zen: barra única superior, ~90% de pantalla para el contenido
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.windowBg)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            ZenCommandBar(
                selectedRoute = selectedRoute,
                activeProfileName = activeProfileName,
                connectionState = connectionState,
                showBackButton = isSubPanelRoute,
                showEditButton = isPanelRoute,
                isEditMode = isEditMode,
                showConsoleButton = isPanelRoute,
                showDeleteButton = canDeleteProfile,
                isLandscape = isLandscape,
                onRouteSelected = { selectedRoute = it },
                onBackClick = { selectedRoute = NavItem.Panel.route },
                onToggleEditMode = { isEditMode = !isEditMode },
                onEnterConsoleMode = { isConsoleMode = true },
                onStatusClick = onStatusPillClick,
                onQuickToggleTheme = onQuickToggleTheme,
                onDeleteClick = onDeleteProfile,
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                screenContent()
            }
        }
    } else if (isLandscape) {
        // OPCIÓN 1 — macOS Studio Mirror (Horizontal: Sidebar estilo Mac + Barra superior)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(c.windowBg)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            SideNavRail(
                selectedRoute = selectedRoute,
                onRouteSelected = { selectedRoute = it },
            )
            Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                CommandHeader(
                    title = navItem.localizedLabel(s),
                    icon = navItem.icon,
                    connectionState = connectionState,
                    showBackButton = isSubPanelRoute,
                    onBackClick = { selectedRoute = NavItem.Panel.route },
                    showDeleteButton = canDeleteProfile,
                    showEditButton = isPanelRoute,
                    isEditMode = isEditMode,
                    onToggleEditMode = { isEditMode = !isEditMode },
                    showConsoleButton = isPanelRoute,
                    onEnterConsoleMode = { isConsoleMode = true },
                    onStatusClick = onStatusPillClick,
                    onQuickToggleTheme = onQuickToggleTheme,
                    compact = true,
                    onDeleteClick = onDeleteProfile,
                )
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    screenContent()
                }
            }
        }
    } else {
        // OPCIÓN 1 — macOS Studio Mirror (Vertical: Barra superior Mac + Barra inferior compacta)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.windowBg),
        ) {
            CommandHeader(
                title = navItem.localizedLabel(s),
                icon = navItem.icon,
                connectionState = connectionState,
                showBackButton = isSubPanelRoute,
                onBackClick = { selectedRoute = NavItem.Panel.route },
                showDeleteButton = canDeleteProfile,
                showEditButton = isPanelRoute,
                isEditMode = isEditMode,
                onToggleEditMode = { isEditMode = !isEditMode },
                showConsoleButton = isPanelRoute,
                onEnterConsoleMode = { isConsoleMode = true },
                onStatusClick = onStatusPillClick,
                onQuickToggleTheme = onQuickToggleTheme,
                compact = false,
                onDeleteClick = onDeleteProfile,
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                screenContent()
            }
            BottomNavBar(
                selectedRoute = selectedRoute,
                onRouteSelected = { selectedRoute = it },
            )
        }
    }
}
