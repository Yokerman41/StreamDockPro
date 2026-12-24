package com.streamdock.pro

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.streamdock.pro.ui.components.MainScreen
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.i18n.stringsFor
import com.streamdock.pro.ui.theme.StreamDockTheme
import com.streamdock.pro.ui.viewmodel.StreamDockViewModel
import com.streamdock.pro.ui.viewmodel.StreamDockViewModelFactory

class MainActivity : ComponentActivity() {

    private val viewModel: StreamDockViewModel by viewModels {
        StreamDockViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // targetSdk 35 fuerza edge-to-edge en Android 15+: se activa en todas las versiones
        // para un comportamiento uniforme (la app es siempre oscura → iconos claros).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Mantener la pantalla siempre encendida para que el teléfono funcione como un Stream Deck
        // físico sobre el escritorio sin apagarse por inactividad.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Usar todo el panel físico de la pantalla (incluida la zona del recorte/cámara)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        enterImmersiveMode()

        setContent {
            val uiStyle by viewModel.uiStyle.collectAsState()
            val themeMode by viewModel.themeMode.collectAsState()

            StreamDockTheme(
                uiStyle = uiStyle,
                themeMode = themeMode,
            ) {
                val workspace by viewModel.workspace.collectAsState()
                val connectionState by viewModel.connectionState.collectAsState()
                val connectionMode by viewModel.connectionMode.collectAsState()
                val discoveredServers by viewModel.discoveredServers.collectAsState()
                val isScanning by viewModel.isScanning.collectAsState()
                val obsScenes by viewModel.obsScenes.collectAsState()
                val processes by viewModel.processes.collectAsState()
                val audioState by viewModel.audioState.collectAsState()
                val voicemeeterState by viewModel.voicemeeterState.collectAsState()
                val tiktokState by viewModel.tiktokState.collectAsState()
                val systemMetrics by viewModel.systemMetrics.collectAsState()
                val systemMetricsHistory by viewModel.systemMetricsHistory.collectAsState()
                val audioMixerState by viewModel.audioMixerState.collectAsState()
                val liveState by viewModel.liveState.collectAsState()
                val toggleStates by viewModel.toggleStates.collectAsState()
                val pairingPin by viewModel.pairingPin.collectAsState()
                val appLanguage by viewModel.appLanguage.collectAsState()
                val appStrings = remember(appLanguage) { stringsFor(appLanguage) }

                CompositionLocalProvider(LocalAppStrings provides appStrings) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MainScreen(
                            workspace = workspace,
                            connectionState = connectionState,
                            onButtonPress = viewModel::onButtonPress,
                            onButtonPushToTalk = viewModel::onButtonPushToTalk,
                            onButtonLongPressAction = viewModel::onButtonLongPressAction,
                            onCreatePage = viewModel::createNewPage,
                            onSelectPage = viewModel::selectPageWithAutoReturn,
                            onUpdateButton = viewModel::updateButton,
                            onUpdateButtonModel = viewModel::updateButtonModel,
                            onToggleProfileVolumeDock = viewModel::toggleProfileVolumeDock,
                            onToggleProfileVoicemeeterDock = viewModel::toggleProfileVoicemeeterDock,
                            onCycleProfileVoicemeeterDockTarget = viewModel::cycleProfileVoicemeeterDockTarget,
                            onDeleteButton = viewModel::deleteButton,
                            onMoveButton = viewModel::moveButton,
                            onDuplicateButton = viewModel::duplicateButton,
                            actionResultFlow = viewModel.actionResult,
                            panelNavigationFlow = viewModel.panelNavigationEvent,
                            currentConnectionMode = connectionMode,
                            onModeSelected = viewModel::setConnectionMode,
                            isScanning = isScanning,
                            onRefreshScan = viewModel::refreshScan,
                            discoveredServers = discoveredServers,
                            onConnectToServer = viewModel::connectToWifiServer,
                            onUsbSelected = viewModel::connectToUsbServer,
                            onDeleteProfile = viewModel::deleteActiveProfile,
                            obsScenes = obsScenes,
                            onFetchObsScenes = viewModel::fetchObsScenes,
                            onSwitchToScene = viewModel::switchToScene,
                            tiktokState = tiktokState,
                            onFetchTikTokState = viewModel::fetchTikTokState,
                            onTikTokAction = viewModel::triggerTikTokAction,
                            onQuickAction = viewModel::triggerQuickAction,
                            processes = processes,
                            onFetchProcesses = viewModel::fetchProcesses,
                            onKillProcess = viewModel::killProcess,
                            audioState = audioState,
                            voicemeeterState = voicemeeterState,
                            onFetchVoicemeeterState = viewModel::fetchVoicemeeterState,
                            onToggleVoicemeeterParam = viewModel::toggleVoicemeeterParam,
                            systemMetrics = systemMetrics,
                            systemMetricsHistory = systemMetricsHistory,
                            onFetchSystemMetrics = viewModel::fetchSystemMetrics,
                            pairingPin = pairingPin,
                            onPairingPinChanged = viewModel::setPairingPin,
                            appLanguage = appLanguage,
                            onAppLanguageChanged = viewModel::setAppLanguage,
                            uiStyle = uiStyle,
                            onUiStyleChanged = viewModel::setUiStyle,
                            themeMode = themeMode,
                            onThemeModeChanged = viewModel::setThemeMode,
                            onQuickToggleTheme = viewModel::toggleLightDarkQuick,
                            audioMixerState = audioMixerState,
                            liveState = liveState,
                            toggleStates = toggleStates,
                            onFetchAudioMixer = viewModel::requestAudioMixer,
                            onSetAppVolume = viewModel::setAppVolume,
                            onToggleAppMute = viewModel::toggleAppMute,
                            onToggleMicMute = viewModel::toggleMicMute,
                            onSetMicVolume = viewModel::setMicVolume,
                            onSelectAudioOutput = viewModel::setAudioOutput,
                            onCycleAudioOutput = viewModel::cycleAudioOutput,
                            onSetDeviceVolume = viewModel::setDeviceVolume,
                            onToggleDeviceMute = viewModel::toggleDeviceMute,
                            onRemoveCustomVolumeBar = viewModel::removeCustomVolumeBarFromProfile,
                            onButtonToggleOrAction = viewModel::triggerButtonToggleOrAction,
                            onButtonDoubleTap = { btn -> viewModel.triggerButtonDoubleTap(btn) },
                            onDialRotate = viewModel::onDialRotate,
                            onDialPress = viewModel::onDialPress,
                        )
                    }
                }
            }
        }

        window.decorView.post { enterImmersiveMode() }
    }

    override fun onResume() {
        super.onResume()
        enterImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enterImmersiveMode()
        }
    }

    /**
     * Oculta la barra de estado (notificaciones) y la barra de navegación para aprovechar
     * toda la pantalla. Al deslizar desde cualquier borde hacia adentro, las barras aparecen
     * temporalmente superpuestas y vuelven a ocultarse automáticamente.
     */
    private fun enterImmersiveMode() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
