package com.streamdock.pro.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamdock.pro.data.local.ConnectionSettingsManager
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.data.repository.StreamDockRepository
import com.streamdock.pro.network.discovery.DiscoveryManager
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.AppLanguage
import com.streamdock.pro.ui.i18n.stringsFor
import com.streamdock.pro.ui.theme.AppThemeMode
import com.streamdock.pro.ui.theme.AppUiStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class StreamDockViewModel(
    application: Application,
    private val repository: StreamDockRepository,
) : AndroidViewModel(application) {

    val workspace: StateFlow<Workspace?> = repository.workspace
    val connectionState: StateFlow<WebSocketClient.ConnectionState> = repository.connectionState
    val obsScenes: StateFlow<List<String>> = repository.obsScenes
    val processes = repository.processes
    val audioState = repository.audioState
    val voicemeeterState = repository.voicemeeterState
    val tiktokState = repository.tiktokState
    val systemMetrics = repository.systemMetrics
    val systemMetricsHistory = repository.systemMetricsHistory
    val audioMixerState = repository.audioMixerState
    val liveState = repository.liveState
    val actionResult = repository.actionResult

    private val _toggleStates = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val toggleStates: StateFlow<Map<String, Boolean>> = _toggleStates.asStateFlow()

    private var autoReturnJob: Job? = null

    private val _panelNavigationEvent = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val panelNavigationEvent: SharedFlow<String> = _panelNavigationEvent.asSharedFlow()

    private val settingsManager = ConnectionSettingsManager(application)
    private val discoveryManager = DiscoveryManager(application)

    val discoveredServers = discoveryManager.discoveredServices

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    /** Observable: antes se leía de SharedPreferences en cada composición y la UI no se actualizaba. */
    private val _connectionMode = MutableStateFlow(settingsManager.getConnectionMode())
    val connectionMode: StateFlow<String> = _connectionMode.asStateFlow()

    private val _pairingPin = MutableStateFlow(settingsManager.getPairingPin())
    val pairingPin: StateFlow<String> = _pairingPin.asStateFlow()

    private val _appLanguage = MutableStateFlow(AppLanguage.fromCode(settingsManager.getAppLanguageCode()))
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private val _uiStyle = MutableStateFlow(AppUiStyle.fromCode(settingsManager.getUiStyleCode()))
    val uiStyle: StateFlow<AppUiStyle> = _uiStyle.asStateFlow()

    private val _themeMode = MutableStateFlow(AppThemeMode.fromCode(settingsManager.getThemeModeCode()))
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private var scanTimeoutJob: Job? = null

    init {
        // El ViewModel sobrevive a la recreación de la Activity: se conecta una sola vez.
        connect()
    }

    fun connect() {
        val currentState = connectionState.value
        if (currentState == WebSocketClient.ConnectionState.CONNECTED ||
            currentState == WebSocketClient.ConnectionState.CONNECTING ||
            currentState == WebSocketClient.ConnectionState.REGISTERING
        ) {
            return
        }
        connectForCurrentMode()
    }

    private fun connectForCurrentMode() {
        if (_connectionMode.value == ConnectionSettingsManager.MODE_USB) {
            stopDiscovery()
            repository.connect(pairingPin = _pairingPin.value) // Usa 127.0.0.1 (adb reverse)
        } else {
            settingsManager.getLastKnownIp()?.let { ip ->
                repository.connect(ip, settingsManager.getLastKnownPort(), _pairingPin.value)
            }
            startDiscovery()
        }
    }

    fun refreshScan() {
        if (_connectionMode.value == ConnectionSettingsManager.MODE_USB) {
            // En USB simplemente intentamos reconectar
            connect()
        } else {
            stopDiscovery()
            startDiscovery()
        }
    }

    fun setConnectionMode(mode: String) {
        if (mode == _connectionMode.value) return
        settingsManager.setConnectionMode(mode)
        _connectionMode.value = mode

        // Al cambiar de modo se abandona la conexión anterior (antes una conexión USB activa
        // seguía viva en modo WiFi y viceversa, porque connect() salía si ya estaba conectado).
        if (mode == ConnectionSettingsManager.MODE_WIFI && settingsManager.getLastKnownIp() == null) {
            repository.disconnect()
        }
        connectForCurrentMode()
    }

    fun setPairingPin(pin: String) {
        val trimmed = pin.trim()
        settingsManager.setPairingPin(trimmed)
        _pairingPin.value = trimmed
        if (_connectionMode.value == ConnectionSettingsManager.MODE_WIFI) {
            settingsManager.getLastKnownIp()?.let { ip ->
                repository.connect(ip, settingsManager.getLastKnownPort(), trimmed)
            }
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        if (language == _appLanguage.value) return
        settingsManager.setAppLanguageCode(language.code)
        _appLanguage.value = language
        val effectiveCode = AppLanguage.resolveEffective(language).code
        repository.sendLanguage(effectiveCode)
    }

    fun setUiStyle(style: AppUiStyle) {
        if (style == _uiStyle.value) return
        settingsManager.setUiStyleCode(style.code)
        _uiStyle.value = style
    }

    fun setThemeMode(mode: AppThemeMode) {
        if (mode == _themeMode.value) return
        settingsManager.setThemeModeCode(mode.code)
        _themeMode.value = mode
    }

    fun toggleLightDarkQuick() {
        val next = if (_themeMode.value == AppThemeMode.LIGHT) AppThemeMode.DARK else AppThemeMode.LIGHT
        setThemeMode(next)
    }

    fun connectToWifiServer(ip: String, port: Int) {
        settingsManager.setLastKnownServer(ip, port)
        val discovered = discoveredServers.value.firstOrNull { it.host == ip }
        repository.connect(
            ip = ip,
            port = port,
            pairingPin = _pairingPin.value,
            tlsPort = discovered?.tlsPort,
            tlsFingerprint = discovered?.tlsFingerprint,
        )
    }

    fun connectToUsbServer() {
        repository.connect(pairingPin = _pairingPin.value) // Siempre usa 127.0.0.1
    }

    private fun startDiscovery() {
        discoveryManager.startDiscovery()
        _isScanning.value = true
        // El escaneo se detiene solo; antes el indicador giraba indefinidamente y nunca se
        // mostraba el botón de "volver a buscar" ni el mensaje de "no se encontraron servidores".
        scanTimeoutJob?.cancel()
        scanTimeoutJob = viewModelScope.launch {
            delay(SCAN_DURATION_MS)
            stopDiscovery()
        }
    }

    private fun stopDiscovery() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        _isScanning.value = false
        discoveryManager.stopDiscovery()
    }

    fun fetchObsScenes() {
        repository.requestObsScenes()
    }

    fun fetchProcesses() {
        repository.requestProcesses()
    }

    fun killProcess(pid: Long) {
        repository.killProcess(pid)
    }

    fun fetchAudioState() {
        repository.requestAudioState()
    }

    fun fetchVoicemeeterState() {
        repository.requestVoicemeeterState()
    }

    fun toggleVoicemeeterParam(param: String) {
        repository.toggleVoicemeeterParam(param)
    }

    fun fetchTikTokState() {
        repository.requestTikTokState()
    }

    fun fetchSystemMetrics() {
        repository.requestSystemMetrics()
    }

    fun triggerTikTokAction(actionValue: String) {
        if (connectionState.value != WebSocketClient.ConnectionState.CONNECTED) {
            repository.emitLocalActionResult(
                ActionResultEvent(
                    ok = false,
                    position = null,
                    profileId = "quick_action",
                    actionType = ACTION_TIKTOK_LIVE_STUDIO,
                    actionValue = actionValue,
                    message = stringsFor(_appLanguage.value).offlineActionError,
                ),
            )
            return
        }
        repository.sendAction(
            profileId = "quick_action",
            position = 0,
            actionType = ACTION_TIKTOK_LIVE_STUDIO,
            actionValue = actionValue,
        )
    }

    fun switchToScene(sceneName: String) {
        if (connectionState.value != WebSocketClient.ConnectionState.CONNECTED) {
            repository.emitLocalActionResult(
                ActionResultEvent(
                    ok = false,
                    position = null,
                    profileId = "quick_action",
                    actionType = ACTION_OBS_SCENE_SWITCH,
                    actionValue = sceneName,
                    message = stringsFor(_appLanguage.value).offlineActionError,
                ),
            )
            return
        }
        repository.sendAction(
            profileId = "quick_action",
            position = 0,
            actionType = ACTION_OBS_SCENE_SWITCH,
            actionValue = sceneName,
        )
    }

    fun triggerQuickAction(actionType: String, actionValue: String) {
        repository.sendAction(
            profileId = "quick_action",
            position = 0,
            actionType = actionType,
            actionValue = actionValue,
        )
    }

    fun createNewPage(name: String, rows: Int = DEFAULT_ROWS, cols: Int = DEFAULT_COLS) {
        val safeRows = rows.coerceIn(1, MAX_GRID_SIZE)
        val safeCols = cols.coerceIn(1, MAX_GRID_SIZE)
        val currentWorkspace = workspace.value
        val newProfileId = "prof-${UUID.randomUUID()}"
        val newProfile = Profile(
            id = newProfileId,
            name = name.trim(),
            isDefault = currentWorkspace?.profiles.isNullOrEmpty(),
            iconName = "apps",
            backgroundColor = StreamDockRepository.DEFAULT_PROFILE_BG,
            gridRows = safeRows,
            gridCols = safeCols,
        )

        // Generar botones para el nuevo perfil según las dimensiones elegidas
        val newButtons = (0 until (safeRows * safeCols)).map { pos -> emptyButton(newProfileId, pos) }

        val updatedWorkspace = currentWorkspace?.copy(
            version = currentWorkspace.version + 1,
            activeProfileId = newProfileId,
            gridRows = safeRows,
            gridCols = safeCols,
            profiles = currentWorkspace.profiles + newProfile,
            buttons = currentWorkspace.buttons + newButtons,
        ) ?: Workspace(
            clientUuid = repository.clientUuid,
            version = 1L,
            activeProfileId = newProfileId,
            gridRows = safeRows,
            gridCols = safeCols,
            profiles = listOf(newProfile),
            buttons = newButtons,
        )

        repository.updateWorkspace(updatedWorkspace)
    }

    fun selectPage(profileId: String) {
        repository.selectActiveProfile(profileId)
    }

    fun deleteActiveProfile() {
        val currentWs = workspace.value ?: return
        val profileIdToDelete = currentWs.activeProfileId

        // No permitir borrar si es el único perfil
        if (currentWs.profiles.size <= 1) return

        val updatedProfiles = currentWs.profiles.filter { it.id != profileIdToDelete }
        val updatedButtons = currentWs.buttons.filter { it.profileId != profileIdToDelete }
        val nextProfileId = updatedProfiles.firstOrNull()?.id ?: ""

        val updatedWs = currentWs.copy(
            version = currentWs.version + 1,
            activeProfileId = nextProfileId,
            profiles = updatedProfiles,
            buttons = updatedButtons,
        )

        // Ambas operaciones se encolan en orden en la cola serial de la DB
        repository.deleteProfile(profileIdToDelete)
        repository.updateWorkspace(updatedWs)
    }

    fun updateButton(
        profileId: String,
        position: Int,
        label: String,
        icon: String,
        color: String,
        actionType: String,
        actionValue: String,
    ) {
        val currentWs = workspace.value ?: return
        if (currentWs.profiles.none { it.id == profileId }) return

        val existing = currentWs.buttons.find { it.profileId == profileId && it.position == position }
        val savedButton = (existing ?: emptyButton(profileId, position)).copy(
            label = label,
            iconName = icon,
            backgroundColor = color,
            actionType = actionType,
            actionValue = actionValue,
        )
        val updatedButtons = if (existing != null) {
            currentWs.buttons.map { button ->
                if (button.profileId == profileId && button.position == position) savedButton else button
            }
        } else {
            currentWs.buttons + savedButton
        }

        val updatedWs = currentWs.copy(
            version = currentWs.version + 1,
            buttons = updatedButtons,
        )
        repository.updateSingleButton(updatedWs, savedButton)
    }

    fun updateButtonModel(button: ButtonModel) {
        val currentWs = workspace.value ?: return
        if (currentWs.profiles.none { it.id == button.profileId }) return

        val existing = currentWs.buttons.find {
            it.profileId == button.profileId && it.position == button.position
        }
        val savedButton = if (existing != null) {
            button.copy(id = existing.id)
        } else {
            button
        }
        val updatedButtons = if (existing != null) {
            currentWs.buttons.map { b ->
                if (b.profileId == savedButton.profileId && b.position == savedButton.position) savedButton else b
            }
        } else {
            currentWs.buttons + savedButton
        }

        val updatedWs = currentWs.copy(
            version = currentWs.version + 1,
            buttons = updatedButtons,
        )
        repository.updateSingleButton(updatedWs, savedButton)
    }

    fun toggleProfileVolumeDock(profileId: String, isPc: Boolean) {
        repository.toggleProfileVolumeDock(profileId, isPc)
    }

    fun toggleProfileVoicemeeterDock(profileId: String) {
        repository.toggleProfileVoicemeeterDock(profileId)
    }

    fun cycleProfileVoicemeeterDockTarget(profileId: String) {
        repository.cycleProfileVoicemeeterDockTarget(profileId)
    }

    fun deleteButton(profileId: String, position: Int) {
        repository.deleteButton(profileId, position)
    }

    fun moveButton(profileId: String, fromPosition: Int, toPosition: Int) {
        repository.moveButton(profileId, fromPosition, toPosition)
    }

    fun duplicateButton(profileId: String, fromPosition: Int) {
        val ok = repository.duplicateButton(profileId, fromPosition)
        if (!ok) {
            repository.emitLocalActionResult(
                ActionResultEvent(
                    ok = false,
                    position = fromPosition,
                    profileId = profileId,
                    message = "No hay ranuras vacías en esta página para duplicar",
                ),
            )
        }
    }

    fun onButtonPress(profileId: String, position: Int) {
        val currentWorkspace = workspace.value ?: return
        val targetProfileId = profileId.ifBlank { currentWorkspace.activeProfileId }

        if (targetProfileId != currentWorkspace.activeProfileId &&
            currentWorkspace.profiles.any { it.id == targetProfileId }
        ) {
            selectPage(targetProfileId)
        }

        // Buscar la configuración real del botón en la página visible pulsada (nunca en otra página desincronizada)
        val button = currentWorkspace.buttons.find {
            it.profileId == targetProfileId && it.position == position
        } ?: return

        executeActionForButton(
            workspace = currentWorkspace,
            profileId = targetProfileId,
            position = position,
            actionType = button.actionType,
            actionValue = button.actionValue,
            event = null,
            macroSteps = button.macroSteps.takeIf { it.isNotEmpty() },
        )
    }

    fun onButtonPushToTalk(profileId: String, position: Int, isDown: Boolean) {
        val currentWorkspace = workspace.value ?: return
        val targetProfileId = profileId.ifBlank { currentWorkspace.activeProfileId }

        if (targetProfileId != currentWorkspace.activeProfileId &&
            currentWorkspace.profiles.any { it.id == targetProfileId }
        ) {
            selectPage(targetProfileId)
        }

        val button = currentWorkspace.buttons.find {
            it.profileId == targetProfileId && it.position == position
        } ?: return

        executeActionForButton(
            workspace = currentWorkspace,
            profileId = targetProfileId,
            position = position,
            actionType = button.actionType,
            actionValue = button.actionValue,
            event = if (isDown) "down" else "up",
            macroSteps = null,
        )
    }

    fun onButtonLongPressAction(profileId: String, position: Int) {
        val currentWorkspace = workspace.value ?: return
        val targetProfileId = profileId.ifBlank { currentWorkspace.activeProfileId }

        if (targetProfileId != currentWorkspace.activeProfileId &&
            currentWorkspace.profiles.any { it.id == targetProfileId }
        ) {
            selectPage(targetProfileId)
        }

        val button = currentWorkspace.buttons.find {
            it.profileId == targetProfileId && it.position == position
        } ?: return

        val secType = button.longPressActionType?.takeIf { it.isNotBlank() && it != ACTION_NONE } ?: return
        val secVal = button.longPressActionValue.orEmpty()

        executeActionForButton(
            workspace = currentWorkspace,
            profileId = targetProfileId,
            position = position,
            actionType = secType,
            actionValue = secVal,
            event = null,
            macroSteps = null,
        )
    }

    private fun executeActionForButton(
        workspace: Workspace,
        profileId: String,
        position: Int,
        actionType: String,
        actionValue: String,
        event: String?,
        macroSteps: List<com.streamdock.pro.data.models.MacroStep>?,
    ) {
        when (actionType) {
            ACTION_NONE -> Unit
            // La navegación entre páginas o paneles de la app es local: no se envía al servidor.
            ACTION_NAVIGATE -> {
                val target = actionValue.trim()
                if (target.startsWith("PANEL:", ignoreCase = true)) {
                    _panelNavigationEvent.tryEmit(target.uppercase())
                } else {
                    val profile = workspace.profiles.find { it.id == target }
                        ?: workspace.profiles.find { it.name.equals(target, ignoreCase = true) }
                    profile?.let { selectPage(it.id) }
                }
            }
            else -> {
                if (connectionState.value != WebSocketClient.ConnectionState.CONNECTED) {
                    if (event != "up") {
                        repository.emitLocalActionResult(
                            ActionResultEvent(
                                ok = false,
                                position = position,
                                profileId = profileId,
                                actionType = actionType,
                                actionValue = actionValue,
                                message = stringsFor(_appLanguage.value).offlineActionError,
                            ),
                        )
                    }
                    return
                }
                repository.sendAction(
                    profileId = profileId,
                    position = position,
                    actionType = actionType,
                    actionValue = actionValue,
                    event = event,
                    macroSteps = macroSteps,
                )

                // Auto-activar perfil vinculado al botón pulsado de forma instantánea (independiente de autoSwitchProcess)
                if (event != "up") {
                    val pressedBtn = workspace.buttons.find {
                        it.profileId == profileId && it.position == position
                    }
                    val pressedBtnId = pressedBtn?.id?.takeIf { it.isNotBlank() }
                    if (pressedBtnId != null) {
                        val linkedProfile = workspace.profiles.firstOrNull { prof ->
                            prof.id != profileId && prof.autoSwitchButtonIds.contains(pressedBtnId)
                        }
                        if (linkedProfile != null && linkedProfile.id != workspace.activeProfileId) {
                            selectPageWithAutoReturn(linkedProfile.id)
                        }
                    }
                }
            }
        }
    }

    // ==========================================
    // v3.0: Audio Mixer, Live State, Key Logic Pro, Swipe & QR Pairing
    // ==========================================
    fun requestAudioMixer() = repository.requestAudioMixer()
    fun setAppVolume(processName: String, volumePercent: Int) = repository.setAppVolume(processName, volumePercent)
    fun toggleAppMute(processName: String) = repository.toggleAppMute(processName)
    fun toggleMicMute() = repository.toggleMicMute()
    fun setMicVolume(volumePercent: Int) = repository.setMicVolume(volumePercent)
    fun setAudioOutput(deviceId: String) = repository.setAudioOutput(deviceId)
    fun cycleAudioOutput() = repository.cycleAudioOutput()
    fun setAudioInput(deviceId: String) = repository.setAudioInput(deviceId)
    fun cycleAudioInput() = repository.cycleAudioInput()
    fun setDeviceVolume(deviceId: String, volumePercent: Int) = repository.setDeviceVolume(deviceId, volumePercent)
    fun toggleDeviceMute(deviceId: String) = repository.toggleDeviceMute(deviceId)
    fun removeCustomVolumeBarFromProfile(profileId: String, barId: String) =
        repository.removeCustomVolumeBarFromProfile(profileId, barId)
    fun requestLiveState() = repository.requestLiveState()

    fun switchPageByDelta(delta: Int) {
        val ws = workspace.value ?: return
        if (ws.profiles.size <= 1) return
        val idx = ws.profiles.indexOfFirst { it.id == ws.activeProfileId }.coerceAtLeast(0)
        val nextIdx = (idx + delta + ws.profiles.size) % ws.profiles.size
        selectPageWithAutoReturn(ws.profiles[nextIdx].id)
    }

    fun selectPageWithAutoReturn(profileId: String) {
        selectPage(profileId)
        autoReturnJob?.cancel()
        val prof = workspace.value?.profiles?.find { it.id == profileId } ?: return
        val returnSec = prof.autoReturnSeconds
        val returnTarget = prof.autoReturnProfileId
        if (returnSec > 0 && !returnTarget.isNullOrBlank() && returnTarget != profileId) {
            autoReturnJob = viewModelScope.launch {
                delay(returnSec * 1000L)
                selectPage(returnTarget)
            }
        }
    }

    fun triggerButtonToggleOrAction(button: ButtonModel) {
        val ws = workspace.value ?: return
        if (button.toggleStateEnabled) {
            val key = "${button.profileId}:${button.position}"
            val next = !(_toggleStates.value[key] ?: false)
            _toggleStates.value = _toggleStates.value + (key to next)
            val valToSend = if (next && !button.toggleActionValue.isNullOrBlank()) {
                button.toggleActionValue
            } else {
                button.actionValue
            }
            executeActionForButton(
                workspace = ws,
                profileId = button.profileId,
                position = button.position,
                actionType = button.actionType,
                actionValue = valToSend,
                event = null,
                macroSteps = button.macroSteps.takeIf { it.isNotEmpty() },
            )
        } else {
            onButtonPress(button.profileId, button.position)
        }
    }

    fun triggerButtonDoubleTap(button: ButtonModel): Boolean {
        val ws = workspace.value ?: return false
        val dtType = button.doubleTapActionType?.takeIf { it.isNotBlank() } ?: return false
        executeActionForButton(
            workspace = ws,
            profileId = button.profileId,
            position = button.position,
            actionType = dtType,
            actionValue = button.doubleTapActionValue.orEmpty(),
            event = null,
            macroSteps = null,
        )
        return true
    }

    fun onDialRotate(button: ButtonModel, delta: Int, nextValue: Int) {
        if (connectionState.value != WebSocketClient.ConnectionState.CONNECTED) return
        repository.sendDialRotate(
            buttonId = button.id,
            delta = delta,
            value = nextValue,
            dialTarget = button.dialTarget.ifBlank { "SCRUB" },
        )
    }

    fun onDialPress(button: ButtonModel) {
        if (connectionState.value != WebSocketClient.ConnectionState.CONNECTED) return
        repository.sendDialPress(
            buttonId = button.id,
            dialTarget = button.dialTarget.ifBlank { "SCRUB" },
            actionType = button.dialPressActionType,
            actionValue = button.dialPressActionValue,
        )
    }

    private fun emptyButton(profileId: String, position: Int) = ButtonModel(
        id = UUID.randomUUID().toString(),
        profileId = profileId,
        position = position,
        label = "",
        iconName = "none",
        actionType = ACTION_NONE,
        actionValue = "",
    )

    override fun onCleared() {
        super.onCleared()
        stopDiscovery() // Libera el MulticastLock y detiene los sockets UDP
        repository.close()
    }

    companion object {
        const val ACTION_NONE = "NONE"
        const val ACTION_NAVIGATE = "NAVIGATE"
        const val ACTION_OBS_SCENE_SWITCH = "OBS_SCENE_SWITCH"
        const val ACTION_TIKTOK_LIVE_STUDIO = "TIKTOK_LIVE_STUDIO"
        const val DEFAULT_ROWS = StreamDockRepository.DEFAULT_ROWS
        const val DEFAULT_COLS = StreamDockRepository.DEFAULT_COLS
        const val MAX_GRID_SIZE = 10
        private const val SCAN_DURATION_MS = 15_000L
    }
}
