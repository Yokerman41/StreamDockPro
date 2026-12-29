package com.streamdock.pro.data.repository

import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.streamdock.pro.core.AppConfig
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.local.ConnectionSettingsManager
import com.streamdock.pro.data.local.db.AppDatabase
import com.streamdock.pro.data.local.db.ButtonEntity
import com.streamdock.pro.data.local.db.ProfileEntity
import com.streamdock.pro.data.local.db.WorkspaceEntity
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.CustomVolumeBar
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.data.models.Workspace
import com.streamdock.pro.network.dto.ActionResultEvent
import com.streamdock.pro.network.dto.ActionTriggerPayload
import com.streamdock.pro.network.dto.AudioMixerState
import com.streamdock.pro.network.dto.AudioState
import com.streamdock.pro.network.dto.LiveStateSnapshot
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.NowPlayingInfo
import com.streamdock.pro.network.dto.ObsLiveStatus
import com.streamdock.pro.network.dto.ProcessItem
import com.streamdock.pro.network.dto.SystemMetricsState
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.network.dto.VoicemeeterState
import com.streamdock.pro.network.dto.WsEnvelope
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.network.websocket.WebSocketClient.ConnectionState
import com.streamdock.pro.ui.components.IconMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Gson ignora la nulabilidad de Kotlin (instancia con Unsafe sin pasar por el constructor),
 * así que un campo declarado como no nulo puede llegar null desde el servidor o WinUI.
 */
private fun <T> T.asNullable(): T? = this

class StreamDockRepository(
    val clientUuid: String,
    database: AppDatabase,
    private val settingsManager: ConnectionSettingsManager? = null,
) {
    private val _workspace = MutableStateFlow<Workspace?>(null)
    val workspace: StateFlow<Workspace?> = _workspace.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _obsScenes = MutableStateFlow<List<String>>(emptyList())
    val obsScenes: StateFlow<List<String>> = _obsScenes.asStateFlow()

    private val _processes = MutableStateFlow<List<ProcessItem>>(emptyList())
    val processes: StateFlow<List<ProcessItem>> = _processes.asStateFlow()

    /** Caché de iconos de programas (icon_key -> data:image/png;base64,...) recibidos del servidor. */
    private val processIconCache = LinkedHashMap<String, String>()

    private val _audioState = MutableStateFlow<AudioState?>(null)
    val audioState: StateFlow<AudioState?> = _audioState.asStateFlow()

    private val _voicemeeterState = MutableStateFlow<VoicemeeterState?>(null)
    val voicemeeterState: StateFlow<VoicemeeterState?> = _voicemeeterState.asStateFlow()

    private val _tiktokState = MutableStateFlow<TikTokLiveStudioState?>(null)
    val tiktokState: StateFlow<TikTokLiveStudioState?> = _tiktokState.asStateFlow()

    private val _systemMetrics = MutableStateFlow<SystemMetricsState?>(null)
    val systemMetrics: StateFlow<SystemMetricsState?> = _systemMetrics.asStateFlow()

    private val _systemMetricsHistory = MutableStateFlow<List<SystemMetricsState>>(emptyList())
    val systemMetricsHistory: StateFlow<List<SystemMetricsState>> = _systemMetricsHistory.asStateFlow()

    private val _audioMixerState = MutableStateFlow<AudioMixerState?>(null)
    val audioMixerState: StateFlow<AudioMixerState?> = _audioMixerState.asStateFlow()

    private val _liveState = MutableStateFlow<LiveStateSnapshot?>(null)
    val liveState: StateFlow<LiveStateSnapshot?> = _liveState.asStateFlow()

    private val _actionResult = MutableSharedFlow<ActionResultEvent>(extraBufferCapacity = 24)
    val actionResult: SharedFlow<ActionResultEvent> = _actionResult.asSharedFlow()

    private val gson = GsonProvider.gson
    private val dao = database.workspaceDao()

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Error en operación del repositorio", throwable)
    }
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    /** Cola serial para que todas las operaciones en Room se ejecuten en orden. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val dbDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** Se completa cuando termina la carga inicial desde Room, para no competir con `register_ack`. */
    private val initialLoadDone = CompletableDeferred<Unit>()

    @Volatile private var webSocketClient: WebSocketClient? = null
    @Volatile private var connectionGeneration = 0
    @Volatile private var manualDisconnect = false
    @Volatile private var lastIp: String? = null
    @Volatile private var lastPort: Int = AppConfig.SERVER_PORT
    @Volatile private var lastTlsPort: Int? = null
    @Volatile private var lastAdvertisedFingerprint: String? = null
    @Volatile private var lastPairingPin: String = ""
    @Volatile private var fallbackToPlainWs: Boolean = false
    @Volatile private var tlsPinMismatchBlocked: Boolean = false
    @Volatile private var reconnectAttempt = 0
    private var reconnectJob: Job? = null

    init {
        repositoryScope.launch(dbDispatcher) {
            try {
                loadFromDb()
            } finally {
                initialLoadDone.complete(Unit)
            }
        }
    }

    // ==========================================
    // Persistencia local
    // ==========================================
    private suspend fun loadFromDb() {
        val full = dao.getWorkspaceFull(clientUuid) ?: return
        val wsRows = full.workspace.gridRows.takeIf { it > 0 } ?: DEFAULT_ROWS
        val wsCols = full.workspace.gridCols.takeIf { it > 0 } ?: DEFAULT_COLS
        val profiles = full.profiles.map { p ->
            Profile(
                id = p.profile.id,
                name = p.profile.name,
                autoSwitchProcess = p.profile.autoSwitchProcess,
                autoSwitchButtonIds = decodeStringList(p.profile.autoSwitchButtonIdsJson),
                isDefault = p.profile.isDefault,
                iconName = p.profile.iconName,
                backgroundColor = p.profile.backgroundColor,
                gridRows = p.profile.gridRows.takeIf { it > 0 } ?: wsRows,
                gridCols = p.profile.gridCols.takeIf { it > 0 } ?: wsCols,
                showPcVolumeDock = p.profile.showPcVolumeDock,
                showSpotifyVolumeDock = p.profile.showSpotifyVolumeDock,
                showVoicemeeterVolumeDock = p.profile.showVoicemeeterVolumeDock,
                voicemeeterDockTarget = normalizeVoicemeeterDockTarget(p.profile.voicemeeterDockTarget),
                pinnedRowEnabled = p.profile.pinnedRowEnabled,
                autoReturnSeconds = p.profile.autoReturnSeconds,
                autoReturnProfileId = p.profile.autoReturnProfileId,
                customVolumeBars = decodeCustomVolumeBars(p.profile.customVolumeBarsJson),
            )
        }
        val buttons = full.profiles.flatMap { p ->
            p.buttons.map { b ->
                ButtonModel(
                    id = b.id,
                    profileId = b.profileId,
                    position = b.position,
                    label = b.label,
                    iconName = b.iconName,
                    iconTint = b.iconTint,
                    backgroundColor = b.backgroundColor,
                    fontSize = b.fontSize,
                    actionType = b.actionType,
                    actionValue = b.actionValue,
                    isActiveState = b.isActiveState,
                    requireConfirmation = b.requireConfirmation,
                    isPushToTalk = b.isPushToTalk,
                    longPressActionType = b.longPressActionType,
                    longPressActionValue = b.longPressActionValue,
                    doubleTapActionType = b.doubleTapActionType,
                    doubleTapActionValue = b.doubleTapActionValue,
                    toggleStateEnabled = b.toggleStateEnabled,
                    toggleLabel = b.toggleLabel,
                    toggleColor = b.toggleColor,
                    toggleIcon = b.toggleIcon,
                    toggleActionValue = b.toggleActionValue,
                    colSpan = b.colSpan.coerceIn(1, 4),
                    rowSpan = b.rowSpan.coerceIn(1, 4),
                    liveWidget = b.liveWidget,
                    folderAutoReturnSec = b.folderAutoReturnSec,
                    macroSteps = decodeMacroSteps(b.macroStepsJson),
                    widgetKind = b.widgetKind.ifBlank { "button" },
                    dialMin = b.dialMin,
                    dialMax = if (b.dialMax > b.dialMin) b.dialMax else b.dialMin + 100,
                    dialStep = b.dialStep.coerceAtLeast(1),
                    dialValue = b.dialValue,
                    dialUnit = b.dialUnit,
                    dialTarget = b.dialTarget,
                    dialPressActionType = b.dialPressActionType,
                    dialPressActionValue = b.dialPressActionValue,
                )
            }
        }
        val local = sanitize(
            Workspace(
                clientUuid = full.workspace.clientUuid,
                version = full.workspace.version,
                activeProfileId = full.workspace.activeProfileId,
                gridRows = wsRows,
                gridCols = wsCols,
                profiles = profiles,
                buttons = buttons,
            ),
        )
        _workspace.compareAndSet(null, local)
    }

    private fun saveToDb(workspace: Workspace) {
        repositoryScope.launch(dbDispatcher) {
            val profileIds = workspace.profiles.map { it.id }.toSet()
            val workspaceEntity = WorkspaceEntity(
                clientUuid = workspace.clientUuid,
                version = workspace.version,
                activeProfileId = workspace.activeProfileId,
                gridRows = workspace.gridRows,
                gridCols = workspace.gridCols,
            )
            val profileEntities = workspace.profiles.map { p ->
                ProfileEntity(
                    id = p.id,
                    workspaceId = workspace.clientUuid,
                    name = p.name,
                    autoSwitchProcess = p.autoSwitchProcess,
                    autoSwitchButtonIdsJson = if (p.autoSwitchButtonIds.isEmpty()) null else gson.toJson(p.autoSwitchButtonIds),
                    isDefault = p.isDefault,
                    iconName = p.iconName,
                    backgroundColor = p.backgroundColor,
                    gridRows = p.gridRows,
                    gridCols = p.gridCols,
                    showPcVolumeDock = p.showPcVolumeDock,
                    showSpotifyVolumeDock = p.showSpotifyVolumeDock,
                    showVoicemeeterVolumeDock = p.showVoicemeeterVolumeDock,
                    voicemeeterDockTarget = normalizeVoicemeeterDockTarget(p.voicemeeterDockTarget),
                    pinnedRowEnabled = p.pinnedRowEnabled,
                    autoReturnSeconds = p.autoReturnSeconds,
                    autoReturnProfileId = p.autoReturnProfileId,
                    customVolumeBarsJson = if (p.customVolumeBars.isEmpty()) null else gson.toJson(p.customVolumeBars),
                )
            }
            // Filtrar botones huérfanos para no violar la FOREIGN KEY de Room.
            val buttonEntities = workspace.buttons
                .filter { it.profileId in profileIds }
                .map { b -> b.toEntity() }
            dao.saveFullWorkspace(workspaceEntity, profileEntities, buttonEntities)
        }
    }

    fun deleteProfile(profileId: String) {
        repositoryScope.launch(dbDispatcher) {
            dao.deleteProfile(profileId)
        }
    }

    /**
     * Borrado no destructivo: limpia únicamente la ranura indicada sin desplazar
     * las posiciones de los demás botones del perfil (preserva la memoria muscular).
     */
    fun deleteButton(profileId: String, position: Int) {
        val current = _workspace.value ?: return
        val updatedButtons = current.buttons.filterNot {
            it.profileId == profileId && it.position == position
        }
        val updatedWs = current.copy(
            version = current.version + 1,
            buttons = updatedButtons,
        )
        _workspace.value = updatedWs
        repositoryScope.launch(dbDispatcher) {
            dao.deleteButtonAndVersion(clientUuid, updatedWs.version, profileId, position)
        }
        val clearedBtn = ButtonModel(
            id = "btn-$profileId-$position",
            profileId = profileId,
            position = position,
            label = "",
            iconName = "none",
            backgroundColor = "#1E1E2E",
            actionType = "NONE",
            actionValue = "",
        )
        val envelope = WsEnvelope(
            type = MessageTypes.DB_SYNC,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("action", "delete_button")
                add("button", gson.toJsonTree(clearedBtn))
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    /**
     * Activa o desactiva el fader de volumen PC o Spotify a nivel de Perfil
     * sin ocupar ni sobrescribir ninguna celda de la cuadrícula de botones.
     */
    fun toggleProfileVolumeDock(profileId: String, isPc: Boolean) {
        val current = _workspace.value ?: return
        val targetProfile = current.profiles.find { it.id == profileId } ?: return
        val legacyValue = if (isPc) "VOLUME_SLIDER_PC" else "VOLUME_SLIDER_SPOTIFY"
        val hasLegacyBtn = current.buttons.any {
            it.profileId == profileId && it.actionValue.equals(legacyValue, ignoreCase = true)
        }
        val currentlyVisible = (if (isPc) targetProfile.showPcVolumeDock else targetProfile.showSpotifyVolumeDock) || hasLegacyBtn
        val nextVisible = !currentlyVisible

        val updatedProfiles = current.profiles.map { p ->
            if (p.id == profileId) {
                if (isPc) p.copy(showPcVolumeDock = nextVisible) else p.copy(showSpotifyVolumeDock = nextVisible)
            } else {
                p
            }
        }
        // Si el usuario apaga el dock y existía un botón legado de slider en el perfil, limpiarlo en su sitio.
        val updatedButtons = if (!nextVisible && hasLegacyBtn) {
            current.buttons.filterNot {
                it.profileId == profileId && it.actionValue.equals(legacyValue, ignoreCase = true)
            }
        } else {
            current.buttons
        }
        updateWorkspace(
            current.copy(
                version = current.version + 1,
                profiles = updatedProfiles,
                buttons = updatedButtons,
            ),
        )
    }

    /**
     * Activa o desactiva la barra vertical de volumen de Voicemeeter en el dock lateral del Perfil.
     */
    fun toggleProfileVoicemeeterDock(profileId: String) {
        val current = _workspace.value ?: return
        val targetProfile = current.profiles.find { it.id == profileId } ?: return
        val nextVisible = !targetProfile.showVoicemeeterVolumeDock

        val updatedProfiles = current.profiles.map { p ->
            if (p.id == profileId) {
                p.copy(
                    showVoicemeeterVolumeDock = nextVisible,
                    voicemeeterDockTarget = normalizeVoicemeeterDockTarget(p.voicemeeterDockTarget),
                )
            } else {
                p
            }
        }
        updateWorkspace(
            current.copy(
                version = current.version + 1,
                profiles = updatedProfiles,
            ),
        )
        if (nextVisible) {
            requestVoicemeeterState()
        }
    }

    /**
     * Cambia el canal (Mic / VAIO / AUX / A1 / A2 / B1) controlado por el fader vertical de Voicemeeter.
     */
    fun cycleProfileVoicemeeterDockTarget(profileId: String) {
        val current = _workspace.value ?: return
        val targetProfile = current.profiles.find { it.id == profileId } ?: return
        val currentTarget = normalizeVoicemeeterDockTarget(targetProfile.voicemeeterDockTarget)
        val idx = VM_DOCK_TARGETS.indexOf(currentTarget).coerceAtLeast(0)
        val nextTarget = VM_DOCK_TARGETS[(idx + 1) % VM_DOCK_TARGETS.size]

        val updatedProfiles = current.profiles.map { p ->
            if (p.id == profileId) {
                p.copy(voicemeeterDockTarget = nextTarget)
            } else {
                p
            }
        }
        updateWorkspace(
            current.copy(
                version = current.version + 1,
                profiles = updatedProfiles,
            ),
        )
        requestVoicemeeterState()
    }

    fun duplicateButton(profileId: String, fromPosition: Int): Boolean {
        val current = _workspace.value ?: return false
        val profile = current.profiles.find { it.id == profileId } ?: return false
        val source = current.buttons.find { it.profileId == profileId && it.position == fromPosition }
            ?: return false
        val totalCells = (profile.gridRows.coerceAtLeast(1)) * (profile.gridCols.coerceAtLeast(1))
        val byPos = current.buttons.filter { it.profileId == profileId }.associateBy { it.position }
        val targetPos = (0 until totalCells).firstOrNull { pos ->
            val existing = byPos[pos]
            existing == null || !isButtonConfigured(existing)
        } ?: return false

        val copy = source.copy(
            id = "btn-$profileId-$targetPos",
            position = targetPos,
        )
        val updatedButtons = current.buttons.filterNot {
            it.profileId == profileId && it.position == targetPos
        } + copy
        val updatedWs = current.copy(
            version = current.version + 1,
            buttons = updatedButtons,
        )
        updateSingleButton(updatedWs, copy)
        return true
    }

    fun emitLocalActionResult(event: ActionResultEvent) {
        _actionResult.tryEmit(event)
    }

    fun moveButton(profileId: String, fromPosition: Int, toPosition: Int) {
        if (fromPosition == toPosition) return
        val current = _workspace.value ?: return
        val profile = current.profiles.find { it.id == profileId } ?: return
        val totalCells = (profile.gridRows.coerceAtLeast(1)) * (profile.gridCols.coerceAtLeast(1))
        if (fromPosition !in 0 until totalCells || toPosition !in 0 until totalCells) return

        val otherProfilesButtons = current.buttons.filter { it.profileId != profileId }
        val byPos = current.buttons
            .filter { it.profileId == profileId }
            .associateBy { it.position }
            .toMutableMap()

        val sourceBtn = byPos[fromPosition] ?: ButtonModel(
            id = "btn-$profileId-$fromPosition",
            profileId = profileId,
            position = fromPosition,
            label = "",
            iconName = "none",
            backgroundColor = DEFAULT_PROFILE_BG,
            actionType = "NONE",
            actionValue = "",
        )
        val targetBtn = byPos[toPosition]

        byPos[toPosition] = sourceBtn.copy(
            id = "btn-$profileId-$toPosition",
            position = toPosition,
        )
        if (targetBtn != null) {
            byPos[fromPosition] = targetBtn.copy(
                id = "btn-$profileId-$fromPosition",
                position = fromPosition,
            )
        } else {
            byPos.remove(fromPosition)
        }

        val updatedProfileButtons = byPos.values.sortedBy { it.position }
        updateWorkspace(
            current.copy(
                version = current.version + 1,
                buttons = otherProfilesButtons + updatedProfileButtons,
            ),
        )
    }

    /**
     * Elimina el botón en `removedPosition` y reacomoda (compacta) todos los botones configurados
     * del perfil en posiciones consecutivas `0, 1, 2, ...` para que no queden espacios vacíos entre ellos.
     */
    private fun compactProfileButtons(
        workspace: Workspace,
        profileId: String,
        removedPosition: Int? = null,
    ): Workspace {
        val otherProfilesButtons = workspace.buttons.filter { it.profileId != profileId }
        val configuredButtons = workspace.buttons
            .filter { it.profileId == profileId && it.position != removedPosition && isButtonConfigured(it) }
            .sortedBy { it.position }
            .mapIndexed { newPos, btn ->
                btn.copy(
                    id = "btn-$profileId-$newPos",
                    position = newPos,
                )
            }

        return workspace.copy(
            version = workspace.version + 1,
            buttons = otherProfilesButtons + configuredButtons,
        )
    }

    fun updateWorkspace(workspace: Workspace) {
        _workspace.value = workspace
        saveToDb(workspace)
        syncToServer(workspace)
    }

    /**
     * Cambio ligero de página/perfil activo: actualiza solo `activeProfileId` en Room
     * y envía `set_active_profile` sin reenviar todos los botones ni iconos Base64.
     */
    fun selectActiveProfile(profileId: String) {
        val current = _workspace.value ?: return
        if (current.activeProfileId == profileId) return
        if (current.profiles.none { it.id == profileId }) return

        val updated = current.copy(
            version = current.version + 1,
            activeProfileId = profileId,
        )
        _workspace.value = updated
        repositoryScope.launch(dbDispatcher) {
            dao.updateActiveProfile(clientUuid, profileId, updated.version)
        }
        val envelope = WsEnvelope(
            type = MessageTypes.SET_ACTIVE_PROFILE,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("active_profile_id", profileId)
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    /**
     * Actualización incremental de un solo botón: evita borrar/reinsertar toda la tabla
     * `buttons` en Room y evita enviar el workspace completo por WebSocket.
     */
    fun updateSingleButton(updatedWorkspace: Workspace, button: ButtonModel) {
        _workspace.value = updatedWorkspace
        repositoryScope.launch(dbDispatcher) {
            dao.upsertButtonAndVersion(clientUuid, updatedWorkspace.version, button.toEntity())
        }
        val envelope = WsEnvelope(
            type = MessageTypes.DB_SYNC,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("action", "update_button")
                add("button", gson.toJsonTree(button))
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    private fun ButtonModel.toEntity() = ButtonEntity(
        id = id,
        profileId = profileId,
        position = position,
        label = label,
        iconName = iconName,
        iconTint = iconTint,
        backgroundColor = backgroundColor,
        fontSize = fontSize,
        actionType = actionType,
        actionValue = actionValue,
        isActiveState = isActiveState,
        requireConfirmation = requireConfirmation,
        isPushToTalk = isPushToTalk,
        longPressActionType = longPressActionType,
        longPressActionValue = longPressActionValue,
        doubleTapActionType = doubleTapActionType,
        doubleTapActionValue = doubleTapActionValue,
        toggleStateEnabled = toggleStateEnabled,
        toggleLabel = toggleLabel,
        toggleColor = toggleColor,
        toggleIcon = toggleIcon,
        toggleActionValue = toggleActionValue,
        colSpan = colSpan.coerceIn(1, 4),
        rowSpan = rowSpan.coerceIn(1, 4),
        liveWidget = liveWidget,
        folderAutoReturnSec = folderAutoReturnSec,
        macroStepsJson = if (macroSteps.isEmpty()) null else gson.toJson(macroSteps),
        widgetKind = widgetKind.ifBlank { "button" },
        dialMin = dialMin,
        dialMax = if (dialMax > dialMin) dialMax else dialMin + 100,
        dialStep = dialStep.coerceAtLeast(1),
        dialValue = dialValue,
        dialUnit = dialUnit,
        dialTarget = dialTarget,
        dialPressActionType = dialPressActionType,
        dialPressActionValue = dialPressActionValue,
    )

    private fun decodeMacroSteps(json: String?): List<MacroStep> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson(json, Array<MacroStep>::class.java)?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeCustomVolumeBars(json: String?): List<CustomVolumeBar> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson(json, Array<CustomVolumeBar>::class.java)?.toList().orEmpty()
                .filter { it.target.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson(json, Array<String>::class.java)?.toList().orEmpty()
                .mapNotNull { it.asNullable()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun applyRemoteWorkspace(workspace: Workspace) {
        _workspace.value = workspace
        saveToDb(workspace)
    }

    // ==========================================
    // Mensajes entrantes del servidor Rust
    // ==========================================
    private fun handleIncomingMessage(envelope: WsEnvelope) {
        repositoryScope.launch {
            // Esperar a que termine la lectura inicial de Room antes de comparar con lo que envía el servidor.
            initialLoadDone.await()
            processEnvelope(envelope)
        }
    }

    private fun processEnvelope(envelope: WsEnvelope) {
        val type = envelope.type.asNullable() ?: return
        val payload = envelope.payload ?: return

        // Estado global del PC (audio y Voicemeeter): aplica a todos los dispositivos conectados.
        if (type == MessageTypes.AUDIO_STATE) {
            try {
                val parsed = gson.fromJson(payload, AudioState::class.java)
                if (parsed != null) {
                    _audioState.value = parsed.copy(
                        pcVolumePercent = parsed.pcVolumePercent.coerceIn(0, 100),
                        spotifyVolumePercent = parsed.spotifyVolumePercent.coerceIn(0, 100),
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error procesando '$type'", e)
            }
            return
        }

        if (type == MessageTypes.VOICEMEETER_STATE) {
            try {
                val parsed = gson.fromJson(payload, VoicemeeterState::class.java)
                if (parsed != null) {
                    _voicemeeterState.value = parsed.copy(
                        typeName = parsed.typeName.asNullable().orEmpty(),
                        strips = parsed.strips.asNullable().orEmpty(),
                        buses = parsed.buses.asNullable().orEmpty(),
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error procesando '$type'", e)
            }
            return
        }

        if (type == MessageTypes.TIKTOK_STATE) {
            try {
                val parsed = gson.fromJson(payload, TikTokLiveStudioState::class.java)
                if (parsed != null) {
                    val safeScenes = parsed.scenes.asNullable().orEmpty().map { scene ->
                        scene.copy(
                            name = scene.name.asNullable().orEmpty(),
                            sources = scene.sources.asNullable().orEmpty().map { src ->
                                src.copy(
                                    label = src.label.asNullable().orEmpty(),
                                    value = src.value.asNullable().orEmpty(),
                                )
                            },
                        )
                    }
                    val safeAudioList = parsed.audioList.asNullable().orEmpty().map { ch ->
                        ch.copy(
                            id = ch.id.asNullable().orEmpty(),
                            name = ch.name.asNullable().orEmpty(),
                        )
                    }
                    val safeMicList = parsed.micList.asNullable().orEmpty().map { ch ->
                        ch.copy(
                            id = ch.id.asNullable().orEmpty(),
                            name = ch.name.asNullable().orEmpty(),
                        )
                    }
                    val safeSoundEffects = parsed.soundEffects.asNullable().orEmpty()
                        .mapNotNull { it.asNullable()?.takeIf { s -> s.isNotBlank() } }
                    val safeVibes = parsed.vibes.asNullable().orEmpty().map { v ->
                        v.copy(
                            id = v.id.asNullable().orEmpty(),
                            name = v.name.asNullable().orEmpty(),
                        )
                    }
                    val safeVoteTypes = parsed.voteTypes.asNullable().orEmpty()
                        .mapNotNull { it.asNullable()?.takeIf { s -> s.isNotBlank() } }
                    val safeCameraSources = parsed.cameraSources.asNullable().orEmpty().map { cam ->
                        cam.copy(
                            label = cam.label.asNullable().orEmpty(),
                            value = cam.value.asNullable().orEmpty(),
                            activeEffectId = cam.activeEffectId.asNullable().orEmpty(),
                        )
                    }
                    val safeCameraCategories = parsed.cameraEffectCategories.asNullable().orEmpty().map { cat ->
                        cat.copy(
                            key = cat.key.asNullable().orEmpty(),
                            name = cat.name.asNullable().orEmpty(),
                            effects = cat.effects.asNullable().orEmpty().map { eff ->
                                eff.copy(
                                    label = eff.label.asNullable().orEmpty(),
                                    value = eff.value.asNullable().orEmpty(),
                                )
                            },
                        )
                    }
                    val rawFilters = parsed.audioFilters.asNullable()
                    val safeAudioFilters = com.streamdock.pro.network.dto.TikTokAudioFiltersState(
                        devices = rawFilters?.devices.asNullable().orEmpty().map { d ->
                            d.copy(
                                label = d.label.asNullable().orEmpty(),
                                value = d.value.asNullable().orEmpty(),
                            )
                        },
                        categories = rawFilters?.categories.asNullable().orEmpty().map { c ->
                            c.copy(
                                filterType = c.filterType.asNullable().orEmpty(),
                                presets = c.presets.asNullable().orEmpty()
                                    .mapNotNull { it.asNullable()?.takeIf { p -> p.isNotBlank() } },
                            )
                        },
                        activeByDevice = rawFilters?.activeByDevice.asNullable().orEmpty()
                            .mapValues { (_, inner) ->
                                inner.asNullable().orEmpty().mapValues { (_, v) -> v.asNullable().orEmpty() }
                            },
                    )
                    _tiktokState.value = parsed.copy(
                        scenes = safeScenes,
                        audioList = safeAudioList,
                        micList = safeMicList,
                        soundEffects = safeSoundEffects,
                        vibes = safeVibes,
                        voteTypes = safeVoteTypes,
                        cameraSources = safeCameraSources,
                        cameraEffectCategories = safeCameraCategories,
                        audioFilters = safeAudioFilters,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error procesando '$type'", e)
            }
            return
        }

        // El servidor Rust hace broadcast a TODOS los sockets conectados: si el mensaje trae un
        // uuid distinto al nuestro, va dirigido a otro dispositivo y debemos ignorarlo.
        val targetUuid = envelope.uuid.asNullable()
        if (!targetUuid.isNullOrEmpty() && targetUuid != clientUuid) {
            return
        }

        try {
            when (type) {
                MessageTypes.REGISTER_ACK -> {
                    val issuedDeviceToken = payload.get("device_token")
                        ?.takeIf { it.isJsonPrimitive }
                        ?.asString
                        ?.trim()
                        ?.takeIf { it.length == 64 }
                    if (issuedDeviceToken != null) {
                        settingsManager?.setDeviceToken(issuedDeviceToken)
                        Log.i(TAG, "✓ Stored 256-bit approved device token in Android Keystore")
                    }
                    val wsJson = if (payload.has("workspace")) payload.get("workspace") else payload
                    val current = _workspace.value
                    val incoming = parseWorkspace(wsJson, previous = current) ?: return

                    // El servidor Rust guarda en RAM/disco: si el servidor no tiene datos previos
                    // ("Default Profile", version=1, buttons=[]) y nosotros ya tenemos datos en
                    // Room, subimos nuestra copia al servidor en vez de borrarla con el default vacío.
                    val incomingIsFreshServerDefault =
                        incoming.version <= 1L && incoming.buttons.isEmpty() && incoming.profiles.size <= 1
                    val localHasData = current != null && (current.buttons.isNotEmpty() || current.profiles.size > 1)

                    if (current == null) {
                        applyRemoteWorkspace(incoming)
                    } else if (localHasData && (incomingIsFreshServerDefault || current.version > incoming.version)) {
                        syncToServer(current)
                    } else if (incoming.version >= current.version) {
                        applyRemoteWorkspace(pruneReplacedProfiles(current, incoming))
                    } else {
                        syncToServer(current)
                    }

                    // Sincronizar estado real de volumen del PC, Voicemeeter y TikTok LIVE Studio al conectarse
                    requestAudioState()
                    requestVoicemeeterState()
                    requestTikTokState()
                }

                MessageTypes.SET_ACTIVE_PROFILE -> {
                    val profileId = payload.get("active_profile_id")
                        ?.takeIf { it.isJsonPrimitive }
                        ?.asString
                        ?.takeIf { it.isNotBlank() } ?: return
                    val current = _workspace.value ?: return
                    if (current.activeProfileId == profileId) return
                    if (current.profiles.none { it.id == profileId }) return

                    val updated = current.copy(
                        version = current.version + 1,
                        activeProfileId = profileId,
                    )
                    _workspace.value = updated
                    repositoryScope.launch(dbDispatcher) {
                        dao.updateActiveProfile(clientUuid, profileId, updated.version)
                    }
                }

                MessageTypes.DB_SYNC, MessageTypes.DB_SYNC_ACK -> {
                    when {
                        // Caso 1: Workspace completo (enviado por WinUI o retransmitido por Rust)
                        payload.has("workspace") -> {
                            val current = _workspace.value
                            val incoming = parseWorkspace(payload.get("workspace"), previous = current) ?: return
                            // Si es exactamente el eco de nuestro propio envío, no hace falta reescribir la DB.
                            if (current != null && incoming == current) return

                            val merged = if (current != null) {
                                // WinUI envía `version = 1` fijo al crear perfiles: garantizamos que la versión
                                // avance para mantener coherencia con próximas sincronizaciones.
                                val nextVersion = maxOf(incoming.version, current.version)
                                pruneReplacedProfiles(current, incoming.copy(version = nextVersion))
                            } else {
                                incoming
                            }
                            applyRemoteWorkspace(merged)
                        }
                        // Caso 2: Botón individual (actualización o eliminación desde WinUI/Rust)
                        payload.has("button") -> {
                            val updatedBtn = parseButton(payload.get("button")) ?: return
                            val current = _workspace.value ?: return
                            val targetProfileId = updatedBtn.profileId.takeIf { id ->
                                current.profiles.any { it.id == id }
                            } ?: current.activeProfileId

                            val action = payload.get("action")?.takeIf { it.isJsonPrimitive }?.asString
                            val isDeleted = action == "delete_button" ||
                                (updatedBtn.actionType == "NONE" &&
                                    updatedBtn.label.isBlank() &&
                                    updatedBtn.iconName == "none" &&
                                    !updatedBtn.widgetKind.equals("dial", ignoreCase = true))

                            if (isDeleted) {
                                // Borrado no destructivo: limpia solo la ranura eliminada sin compactar
                                val updatedButtons = current.buttons.filterNot {
                                    it.profileId == targetProfileId && it.position == updatedBtn.position
                                }
                                val updatedWs = current.copy(
                                    version = current.version + 1,
                                    buttons = updatedButtons,
                                )
                                _workspace.value = updatedWs
                                repositoryScope.launch(dbDispatcher) {
                                    dao.deleteButtonAndVersion(clientUuid, updatedWs.version, targetProfileId, updatedBtn.position)
                                }
                            } else {
                                val normalizedBtn = updatedBtn.copy(profileId = targetProfileId)
                                val exists = current.buttons.any {
                                    it.profileId == targetProfileId && it.position == normalizedBtn.position
                                }
                                val updatedButtons = if (exists) {
                                    current.buttons.map { b ->
                                        if (b.profileId == targetProfileId && b.position == normalizedBtn.position) {
                                            normalizedBtn
                                        } else {
                                            b
                                        }
                                    }
                                } else {
                                    current.buttons + normalizedBtn
                                }
                                val updatedWs = current.copy(
                                    version = current.version + 1,
                                    buttons = updatedButtons,
                                )
                                _workspace.value = updatedWs
                                repositoryScope.launch(dbDispatcher) {
                                    dao.upsertButtonAndVersion(clientUuid, updatedWs.version, normalizedBtn.toEntity())
                                }
                            }
                        }
                    }
                }

                MessageTypes.OBS_SCENES_LIST -> {
                    val scenesJson = payload.get("scenes")
                    val scenes = if (scenesJson != null && scenesJson.isJsonArray) {
                        gson.fromJson(scenesJson, Array<String?>::class.java)?.filterNotNull()
                    } else {
                        null
                    }
                    _obsScenes.value = scenes.orEmpty()
                }

                MessageTypes.PROCESS_LIST -> {
                    val iconsJson = payload.get("icons")
                    if (iconsJson != null && iconsJson.isJsonObject) {
                        val iconsObj = iconsJson.asJsonObject
                        synchronized(processIconCache) {
                            if (processIconCache.size > 512) {
                                processIconCache.clear()
                            }
                            for ((key, value) in iconsObj.entrySet()) {
                                if (value != null && value.isJsonPrimitive) {
                                    val dataUri = value.asString
                                    if (dataUri.isNotBlank()) {
                                        processIconCache[key] = dataUri
                                    }
                                }
                            }
                        }
                    }

                    val procJson = payload.get("processes")
                    val rawList = if (procJson != null && procJson.isJsonArray) {
                        gson.fromJson(procJson, Array<ProcessItem?>::class.java)?.filterNotNull()
                    } else {
                        null
                    }
                    val enriched = synchronized(processIconCache) {
                        rawList.orEmpty().map { item ->
                            val safeName = item.name.asNullable().orEmpty()
                            val iconData = item.iconKey?.let { processIconCache[it] }
                            item.copy(name = safeName, iconData = iconData)
                        }
                    }
                    _processes.value = enriched
                }

                MessageTypes.ACTION_RESULT -> {
                    val parsed = gson.fromJson(payload, ActionResultEvent::class.java)
                    if (parsed != null) {
                        _actionResult.tryEmit(
                            parsed.copy(
                                actionType = parsed.actionType.asNullable().orEmpty(),
                                actionValue = parsed.actionValue.asNullable().orEmpty(),
                                timestamp = System.currentTimeMillis(),
                            ),
                        )
                    }
                }

                MessageTypes.SYSTEM_METRICS -> {
                    val parsed = gson.fromJson(payload, SystemMetricsState::class.java)
                    if (parsed != null) {
                        val safe = parsed.copy(
                            cpuName = parsed.cpuName.asNullable().orEmpty(),
                            disks = parsed.disks.asNullable().orEmpty(),
                        )
                        _systemMetrics.value = safe
                        val nextHistory = (_systemMetricsHistory.value + safe).takeLast(MAX_METRICS_HISTORY)
                        _systemMetricsHistory.value = nextHistory
                    }
                }

                MessageTypes.AUDIO_MIXER_STATE -> {
                    val parsed = gson.fromJson(payload, AudioMixerState::class.java)
                    if (parsed != null) {
                        _audioMixerState.value = parsed.copy(
                            defaultOutputId = parsed.defaultOutputId.asNullable().orEmpty(),
                            defaultOutputName = parsed.defaultOutputName.asNullable().orEmpty(),
                            defaultInputId = parsed.defaultInputId.asNullable().orEmpty(),
                            defaultInputName = parsed.defaultInputName.asNullable().orEmpty(),
                            outputs = parsed.outputs.asNullable().orEmpty(),
                            inputs = parsed.inputs.asNullable().orEmpty(),
                            virtualCables = parsed.virtualCables.asNullable().orEmpty(),
                            sessions = parsed.sessions.asNullable().orEmpty(),
                        )
                    }
                }

                MessageTypes.LIVE_STATE -> {
                    val parsed = gson.fromJson(payload, LiveStateSnapshot::class.java)
                    if (parsed != null) {
                        val rawObs = parsed.obs.asNullable()
                        val safeObs = if (rawObs != null) {
                            ObsLiveStatus(
                                connected = rawObs.connected,
                                streaming = rawObs.streaming,
                                recording = rawObs.recording,
                                recordPaused = rawObs.recordPaused,
                                streamDurationSec = rawObs.streamDurationSec,
                                recordDurationSec = rawObs.recordDurationSec,
                                currentScene = rawObs.currentScene.asNullable().orEmpty(),
                                fps = rawObs.fps,
                                droppedFrames = rawObs.droppedFrames,
                                seLiveDetected = rawObs.seLiveDetected,
                                canvasScenes = rawObs.canvasScenes.asNullable().orEmpty(),
                                sourceVisibility = rawObs.sourceVisibility.asNullable().orEmpty(),
                                multistreamTargets = rawObs.multistreamTargets.asNullable().orEmpty(),
                            )
                        } else {
                            ObsLiveStatus()
                        }
                        val rawNp = parsed.nowPlaying.asNullable()
                        val safeNp = if (rawNp != null) {
                            NowPlayingInfo(
                                title = rawNp.title.asNullable().orEmpty(),
                                artist = rawNp.artist.asNullable().orEmpty(),
                                sourceApp = rawNp.sourceApp.asNullable().orEmpty(),
                                isPlaying = rawNp.isPlaying,
                            )
                        } else {
                            NowPlayingInfo()
                        }
                        _liveState.value = LiveStateSnapshot(
                            localTime = parsed.localTime.asNullable().orEmpty(),
                            obs = safeObs,
                            nowPlaying = safeNp,
                            masterVolumePercent = parsed.masterVolumePercent,
                            masterMuted = parsed.masterMuted,
                            micVolumePercent = parsed.micVolumePercent,
                            micMuted = parsed.micMuted,
                            defaultOutputName = parsed.defaultOutputName.asNullable().orEmpty(),
                        )
                    }
                }

                MessageTypes.DIAL_STATE_UPDATE -> {
                    val buttonId = payload.get("button_id")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    val value = payload.get("value")?.takeIf { it.isJsonPrimitive }?.asInt
                    if (buttonId.isNotBlank() && value != null) {
                        val current = _workspace.value
                        if (current != null) {
                            var changed = false
                            val updatedButtons = current.buttons.map { btn ->
                                if (btn.id == buttonId) {
                                    val minV = btn.dialMin
                                    val maxV = if (btn.dialMax > minV) btn.dialMax else minV + 100
                                    val clamped = value.coerceIn(minV, maxV)
                                    if (btn.dialValue != clamped) {
                                        changed = true
                                        btn.copy(dialValue = clamped)
                                    } else {
                                        btn
                                    }
                                } else {
                                    btn
                                }
                            }
                            if (changed) {
                                _workspace.value = current.copy(buttons = updatedButtons)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error procesando mensaje '$type'", e)
        }
    }

    /**
     * Si el workspace remoto eliminó perfiles que existían localmente, los borra también de Room
     * (de lo contrario `insertProfiles` con REPLACE dejaría los perfiles viejos en la base de datos).
     */
    private fun pruneReplacedProfiles(previous: Workspace, incoming: Workspace): Workspace {
        val incomingIds = incoming.profiles.map { it.id }.toSet()
        previous.profiles.forEach { old ->
            if (old.id !in incomingIds) deleteProfile(old.id)
        }
        return incoming
    }

    private fun parseWorkspace(json: JsonElement?, previous: Workspace? = null): Workspace? =
        parseWorkspaceJson(clientUuid = clientUuid, json = json, previous = previous, gson = gson)

    private fun parseButton(json: JsonElement?): ButtonModel? {
        if (json == null || !json.isJsonObject) return null
        val raw = gson.fromJson(json, ButtonModel::class.java) ?: return null
        return sanitizeButton(raw)
    }

    /** Normaliza un workspace: rellena nulos, corrige dimensiones inválidas y vincula botones. */
    private fun sanitize(raw: Workspace): Workspace =
        sanitizeWorkspace(clientUuid = clientUuid, raw = raw)

    // ==========================================
    // Mensajes salientes
    // ==========================================
    private fun syncToServer(workspace: Workspace) {
        val envelope = WsEnvelope(
            type = MessageTypes.DB_SYNC,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                add("workspace", gson.toJsonTree(workspace))
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestObsScenes() {
        val envelope = WsEnvelope(
            type = MessageTypes.OBS_GET_SCENES,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject(),
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    private fun buildKnownIconsJsonArray(): JsonArray {
        val arr = JsonArray()
        synchronized(processIconCache) {
            processIconCache.keys.forEach { arr.add(it) }
        }
        return arr
    }

    fun requestProcesses() {
        val envelope = WsEnvelope(
            type = MessageTypes.GET_PROCESSES,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                add("known_icons", buildKnownIconsJsonArray())
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun killProcess(pid: Long) {
        val envelope = WsEnvelope(
            type = MessageTypes.KILL_PROCESS,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("pid", pid)
                add("known_icons", buildKnownIconsJsonArray())
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestAudioState() {
        val envelope = WsEnvelope(
            type = MessageTypes.GET_AUDIO_STATE,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject(),
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestVoicemeeterState() {
        val envelope = WsEnvelope(
            type = MessageTypes.VOICEMEETER_GET_STATE,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject(),
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestTikTokState() {
        val envelope = WsEnvelope(
            type = MessageTypes.TIKTOK_GET_STATE,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject(),
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestSystemMetrics() {
        val envelope = WsEnvelope(
            type = MessageTypes.GET_SYSTEM_METRICS,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject(),
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun requestAudioMixer() {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.GET_AUDIO_MIXER,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject(),
            ),
        )
    }

    fun setAppVolume(processName: String, volumePercent: Int) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.SET_APP_VOLUME,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("process_name", processName)
                    addProperty("volume", volumePercent.coerceIn(0, 100))
                },
            ),
        )
    }

    fun toggleAppMute(processName: String) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.TOGGLE_APP_MUTE,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("process_name", processName)
                },
            ),
        )
    }

    fun toggleMicMute() {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.TOGGLE_MIC_MUTE,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject(),
            ),
        )
    }

    fun setMicVolume(volumePercent: Int) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.SET_MIC_VOLUME,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("volume", volumePercent.coerceIn(0, 100))
                },
            ),
        )
    }

    fun setAudioOutput(deviceId: String) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.SET_AUDIO_OUTPUT,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("device_id", deviceId)
                },
            ),
        )
    }

    fun cycleAudioOutput() {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.CYCLE_AUDIO_OUTPUT,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject(),
            ),
        )
    }

    fun setAudioInput(deviceId: String) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.SET_AUDIO_INPUT,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("device_id", deviceId)
                },
            ),
        )
    }

    fun cycleAudioInput() {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.CYCLE_AUDIO_INPUT,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject(),
            ),
        )
    }

    fun setDeviceVolume(deviceId: String, volumePercent: Int) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.SET_DEVICE_VOLUME,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("device_id", deviceId)
                    addProperty("volume", volumePercent.coerceIn(0, 100))
                },
            ),
        )
    }

    fun toggleDeviceMute(deviceId: String) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.TOGGLE_DEVICE_MUTE,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("device_id", deviceId)
                },
            ),
        )
    }

    fun removeCustomVolumeBarFromProfile(profileId: String, barId: String) {
        val current = _workspace.value ?: return
        val updatedProfiles = current.profiles.map { prof ->
            if (prof.id == profileId) {
                prof.copy(customVolumeBars = prof.customVolumeBars.filterNot { it.id == barId })
            } else {
                prof
            }
        }
        updateWorkspace(current.copy(version = current.version + 1, profiles = updatedProfiles))
    }

    fun requestLiveState() {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.GET_LIVE_STATE,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject(),
            ),
        )
    }

    fun sendLanguage(langCode: String) {
        val envelope = WsEnvelope(
            type = MessageTypes.SET_LANGUAGE,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("lang", langCode)
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun toggleVoicemeeterParam(param: String) {
        val envelope = WsEnvelope(
            type = MessageTypes.VOICEMEETER_SET_PARAM,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("param", param)
                addProperty("action", "toggle")
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun setVoicemeeterParam(param: String, value: Float) {
        val envelope = WsEnvelope(
            type = MessageTypes.VOICEMEETER_SET_PARAM,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = JsonObject().apply {
                addProperty("param", param)
                addProperty("value", value)
            },
        )
        webSocketClient?.sendEnvelope(envelope)
    }

    fun sendAction(
        profileId: String,
        position: Int,
        actionType: String,
        actionValue: String,
        event: String? = null,
        macroSteps: List<MacroStep>? = null,
    ) {
        val payload = ActionTriggerPayload(
            clientUuid = clientUuid,
            profileId = profileId,
            position = position.coerceIn(0, 255),
            actionType = actionType,
            actionValue = actionValue,
            event = event,
            macroSteps = macroSteps?.takeIf { it.isNotEmpty() },
        )
        webSocketClient?.sendAction(payload)
    }

    fun sendDialRotate(
        buttonId: String,
        delta: Int,
        value: Int,
        dialTarget: String,
    ) {
        val current = _workspace.value
        if (current != null && buttonId.isNotBlank()) {
            val updatedButtons = current.buttons.map { btn ->
                if (btn.id == buttonId) btn.copy(dialValue = value) else btn
            }
            _workspace.value = current.copy(buttons = updatedButtons)
        }
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.DIAL_ROTATE,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("button_id", buttonId)
                    addProperty("delta", delta)
                    addProperty("value", value)
                    addProperty("dial_target", dialTarget.ifBlank { "SCRUB" })
                },
            ),
        )
    }

    fun sendDialPress(
        buttonId: String,
        dialTarget: String,
        actionType: String?,
        actionValue: String?,
    ) {
        webSocketClient?.sendEnvelope(
            WsEnvelope(
                type = MessageTypes.DIAL_PRESS,
                uuid = clientUuid,
                timestamp = System.currentTimeMillis(),
                payload = JsonObject().apply {
                    addProperty("button_id", buttonId)
                    addProperty("dial_target", dialTarget.ifBlank { "SCRUB" })
                    addProperty("action_type", actionType.orEmpty())
                    addProperty("action_value", actionValue.orEmpty())
                },
            ),
        )
    }

    // ==========================================
    // Gestión de la conexión
    // ==========================================
    @Synchronized
    fun connect(
        ip: String? = null,
        port: Int = AppConfig.SERVER_PORT,
        pairingPin: String = lastPairingPin,
        tlsPort: Int? = null,
        tlsFingerprint: String? = null,
    ) {
        manualDisconnect = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        reconnectJob = null
        lastIp = ip
        lastPort = port
        lastTlsPort = tlsPort
        lastAdvertisedFingerprint = tlsFingerprint
        lastPairingPin = pairingPin.trim()
        fallbackToPlainWs = false
        tlsPinMismatchBlocked = false
        openConnection()
    }

    private fun isLoopbackTarget(ip: String): Boolean {
        val clean = ip.trim().lowercase()
        return clean == "127.0.0.1" || clean == "localhost" || clean == "::1"
    }

    @Synchronized
    private fun openConnection() {
        webSocketClient?.disconnect()

        val generation = ++connectionGeneration
        val targetIp = lastIp ?: AppConfig.SERVER_IP
        val isLoopback = isLoopbackTarget(targetIp)
        val pinnedFp = settingsManager?.getPinnedCertFingerprint(targetIp)
        val effectiveExpectedFp = pinnedFp ?: lastAdvertisedFingerprint

        // En Wi-Fi LAN preferimos siempre TLS (`wss://:<tlsPort>/ws`) para cifrar PIN,
        // token de dispositivo y tráfico JSON. En USB loopback (127.0.0.1) usamos `ws://`.
        val useTls = !isLoopback && !fallbackToPlainWs
        val effectivePort = if (useTls) {
            lastTlsPort ?: if (lastPort == AppConfig.SERVER_PORT) AppConfig.SERVER_TLS_PORT else lastPort
        } else {
            lastPort
        }
        val scheme = if (useTls) "wss" else "ws"
        val serverUrl = "$scheme://$targetIp:$effectivePort/ws"

        val client = WebSocketClient(
            clientUuid = clientUuid,
            pairingPin = lastPairingPin,
            deviceToken = settingsManager?.getDeviceToken().orEmpty(),
            tlsPinnedFingerprint = effectiveExpectedFp,
            onTlsFingerprintPinned = { fp ->
                settingsManager?.setPinnedCertFingerprint(targetIp, fp)
                Log.i(TAG, "✓ Pinned LAN TLS SHA-256 fingerprint for $targetIp (${fp.take(16)}...)")
            },
            onTlsFailure = { err ->
                if (generation != connectionGeneration) return@WebSocketClient
                val isCertOrSslFailure =
                    com.streamdock.pro.network.websocket.LanTlsPinning.isTlsSecurityFailure(err)
                if (isCertOrSslFailure || pinnedFp != null) {
                    // Protección anti-downgrade: si el certificado ya estaba fijado o falló la
                    // verificación criptográfica (posible MitM), NUNCA degradar a `ws://` sin cifrar.
                    tlsPinMismatchBlocked = true
                    Log.e(TAG, "TLS verification failed for $targetIp; blocking plaintext fallback: ${err.message}")
                } else if (!fallbackToPlainWs && lastPort != effectivePort) {
                    // Compatibilidad única con servidores antiguos sin listener TLS :8443
                    Log.w(TAG, "TLS port $effectivePort unreachable on unpinned host $targetIp; falling back to ws://:$lastPort")
                    fallbackToPlainWs = true
                }
            },
            onConnectionStateChanged = { state ->
                if (generation == connectionGeneration) onClientStateChanged(state)
            },
            onMessageReceived = { envelope ->
                if (generation == connectionGeneration) handleIncomingMessage(envelope)
            },
        )
        webSocketClient = client
        client.connect(serverUrl)
    }

    private fun onClientStateChanged(state: ConnectionState) {
        _connectionState.value = state
        when (state) {
            ConnectionState.CONNECTED -> {
                reconnectAttempt = 0
                tlsPinMismatchBlocked = false
            }
            ConnectionState.AUTH_REQUIRED -> {
                // No reconectar en bucle si el PIN LAN es requerido o incorrecto
                reconnectJob?.cancel()
                reconnectJob = null
            }
            ConnectionState.ERROR, ConnectionState.DISCONNECTED -> {
                if (!manualDisconnect && !tlsPinMismatchBlocked) {
                    scheduleReconnect()
                }
            }
            else -> Unit
        }
    }

    @Synchronized
    private fun scheduleReconnect() {
        if (reconnectJob?.isActive == true) return
        val generation = connectionGeneration
        val shift = reconnectAttempt.coerceAtMost(3)
        val delayMs = (INITIAL_RECONNECT_DELAY_MS shl shift).coerceAtMost(MAX_RECONNECT_DELAY_MS)
        reconnectAttempt++
        reconnectJob = repositoryScope.launch {
            delay(delayMs)
            if (!manualDisconnect && generation == connectionGeneration) {
                openConnection()
            }
        }
    }

    @Synchronized
    fun disconnect() {
        manualDisconnect = true
        reconnectAttempt = 0
        reconnectJob?.cancel()
        reconnectJob = null
        connectionGeneration++
        webSocketClient?.disconnect()
        webSocketClient = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    fun close() {
        disconnect()
        repositoryScope.cancel()
    }

    companion object {
        private const val TAG = "StreamDockRepository"
        /** Coincide con `Workspace::new_default` en Rust y con la cuadrícula de 20 botones (5x4) de WinUI. */
        const val DEFAULT_ROWS = 5
        const val DEFAULT_COLS = 4
        const val DEFAULT_PROFILE_BG = "#1A1B26"
        val VM_DOCK_TARGETS = listOf("STRIP0", "STRIP3", "STRIP4", "BUSA1", "BUSA2", "BUSB1")
        private const val INITIAL_RECONNECT_DELAY_MS = 1_500L
        private const val MAX_RECONNECT_DELAY_MS = 10_000L
        private const val MAX_METRICS_HISTORY = 40

        fun normalizeVoicemeeterDockTarget(raw: String?): String {
            val norm = raw?.trim()?.uppercase()
            return if (norm in VM_DOCK_TARGETS) norm!! else "STRIP0"
        }

        fun isButtonConfigured(b: ButtonModel): Boolean {
            val hasAction = b.actionType.isNotBlank() && b.actionType != "NONE"
            val hasLabel = b.label.isNotBlank()
            val hasIcon = b.iconName.isNotBlank() && b.iconName != "none" && b.iconName != "default"
            val bg = b.backgroundColor?.uppercase()
            val hasCustomColor = !bg.isNullOrBlank() && bg != "#1A1B26" && bg != "#1E1E2E"
            val isDial = b.widgetKind.equals("dial", ignoreCase = true)
            return hasAction || hasLabel || hasIcon || hasCustomColor || isDial
        }

        private fun JsonArray.getOrNull(index: Int): JsonElement? =
            if (index in 0 until size()) get(index) else null

        /**
         * Parsea un JSON `workspace` tolerando campos faltantes o nulos provenientes de servidores
         * anteriores (p. ej. PC v3.1.0 sin `auto_switch_button_ids` ni campos de dial).
         * Nunca invoca `.copy(...)` sobre objetos crudos instanciados por Gson via Unsafe.
         */
        fun parseWorkspaceJson(
            clientUuid: String,
            json: JsonElement?,
            previous: Workspace? = null,
            gson: com.google.gson.Gson = GsonProvider.gson,
        ): Workspace? {
            if (json == null || !json.isJsonObject) return null
            val obj = json.asJsonObject
            val raw = gson.fromJson(obj, Workspace::class.java) ?: return null
            val profilesJson = obj.get("profiles")?.takeIf { it.isJsonArray }?.asJsonArray
            return sanitizeWorkspace(
                clientUuid = clientUuid,
                raw = raw,
                profilesJson = profilesJson,
                previous = previous,
            )
        }

        fun sanitizeWorkspace(
            clientUuid: String,
            raw: Workspace,
            profilesJson: JsonArray? = null,
            previous: Workspace? = null,
        ): Workspace {
            val wsRows = raw.gridRows.takeIf { it > 0 } ?: DEFAULT_ROWS
            val wsCols = raw.gridCols.takeIf { it > 0 } ?: DEFAULT_COLS
            val previousById = previous?.profiles?.associateBy { it.id }.orEmpty()

            val profiles = raw.profiles.asNullable().orEmpty().mapIndexedNotNull { index, rawProfile ->
                val p = rawProfile.asNullable() ?: return@mapIndexedNotNull null
                val id = p.id.asNullable()?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val pObj = profilesJson?.getOrNull(index)?.takeIf { it.isJsonObject }?.asJsonObject
                val prev = previousById[id]
                val resolvedRows = when {
                    pObj != null -> if (pObj.has("grid_rows") && p.gridRows > 0) p.gridRows else (prev?.gridRows ?: wsRows)
                    else -> p.gridRows.takeIf { it > 0 } ?: (prev?.gridRows ?: wsRows)
                }
                val resolvedCols = when {
                    pObj != null -> if (pObj.has("grid_cols") && p.gridCols > 0) p.gridCols else (prev?.gridCols ?: wsCols)
                    else -> p.gridCols.takeIf { it > 0 } ?: (prev?.gridCols ?: wsCols)
                }
                Profile(
                    id = id,
                    name = p.name.asNullable()?.takeIf { it.isNotBlank() } ?: "Página",
                    autoSwitchProcess = p.autoSwitchProcess.asNullable()?.takeIf { it.isNotBlank() },
                    autoSwitchButtonIds = p.autoSwitchButtonIds.asNullable().orEmpty()
                        .mapNotNull { it.asNullable()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        .distinct(),
                    isDefault = p.isDefault,
                    iconName = p.iconName.asNullable()?.takeIf { it.isNotBlank() } ?: "home",
                    backgroundColor = p.backgroundColor.asNullable()?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_BG,
                    gridRows = resolvedRows,
                    gridCols = resolvedCols,
                    showPcVolumeDock = p.showPcVolumeDock,
                    showSpotifyVolumeDock = p.showSpotifyVolumeDock,
                    showVoicemeeterVolumeDock = p.showVoicemeeterVolumeDock,
                    voicemeeterDockTarget = normalizeVoicemeeterDockTarget(p.voicemeeterDockTarget.asNullable()),
                    pinnedRowEnabled = p.pinnedRowEnabled,
                    autoReturnSeconds = p.autoReturnSeconds.coerceAtLeast(0),
                    autoReturnProfileId = p.autoReturnProfileId.asNullable()?.takeIf { it.isNotBlank() },
                    customVolumeBars = p.customVolumeBars.asNullable().orEmpty()
                        .mapNotNull { bar ->
                            val b = bar.asNullable() ?: return@mapNotNull null
                            val tgt = b.target.asNullable()?.trim().orEmpty()
                            if (tgt.isBlank()) return@mapNotNull null
                            CustomVolumeBar(
                                id = b.id.asNullable()?.takeIf { it.isNotBlank() } ?: "bar-${tgt.hashCode()}",
                                kind = b.kind.asNullable()?.takeIf { it.isNotBlank() } ?: "output",
                                target = tgt,
                                label = b.label.asNullable()?.takeIf { it.isNotBlank() } ?: tgt,
                                color = b.color.asNullable()?.takeIf { it.isNotBlank() } ?: "#3B82F6",
                            )
                        },
                )
            }
            val profileIds = profiles.map { it.id }.toSet()
            val fallbackProfileId = profiles.firstOrNull()?.id

            val buttons = raw.buttons.asNullable().orEmpty()
                .mapNotNull { b -> b.asNullable()?.let { sanitizeButton(it, fallbackProfileId) } }
                .filter { it.profileId in profileIds }

            val activeProfileId = raw.activeProfileId.asNullable()
                ?.takeIf { id -> id in profileIds }
                ?: fallbackProfileId
                ?: ""

            return Workspace(
                clientUuid = clientUuid,
                version = raw.version.coerceAtLeast(1L),
                activeProfileId = activeProfileId,
                gridRows = wsRows,
                gridCols = wsCols,
                profiles = profiles,
                buttons = buttons,
            )
        }

        fun sanitizeButton(b: ButtonModel, fallbackProfileId: String? = null): ButtonModel? {
            val pos = b.position.coerceIn(0, 255) // En Rust `position` es `u8` (0..255)
            val profileId = b.profileId.asNullable()?.takeIf { it.isNotBlank() }
                ?: fallbackProfileId
                ?: return null
            val id = b.id.asNullable()?.takeIf { it.isNotBlank() } ?: "btn-$profileId-$pos"
            val actionType = b.actionType.asNullable()?.takeIf { it.isNotBlank() } ?: "NONE"
            val actionValue = b.actionValue.asNullable() ?: ""
            val rawIcon = b.iconName.asNullable()?.trim().orEmpty()
            val resolvedIcon = if (rawIcon.isEmpty() || rawIcon == "default" || rawIcon == "none") {
                IconMapper.inferIconNameForAction(actionType, actionValue) ?: rawIcon.ifEmpty { "none" }
            } else {
                rawIcon
            }
            val safeSteps = b.macroSteps.asNullable().orEmpty().map { step ->
                MacroStep(
                    actionType = step.actionType.asNullable()?.takeIf { it.isNotBlank() } ?: "KEYBOARD_HOTKEY",
                    actionValue = step.actionValue.asNullable() ?: "",
                    delayMs = step.delayMs.coerceIn(0L, 60_000L),
                )
            }
            return ButtonModel(
                id = id,
                profileId = profileId,
                position = pos,
                label = b.label.asNullable() ?: "",
                iconName = resolvedIcon,
                iconTint = b.iconTint,
                backgroundColor = b.backgroundColor,
                fontSize = b.fontSize?.coerceIn(1, 255), // En Rust `font_size` es `Option<u8>`
                actionType = actionType,
                actionValue = actionValue,
                isActiveState = b.isActiveState,
                requireConfirmation = b.requireConfirmation,
                isPushToTalk = b.isPushToTalk,
                longPressActionType = b.longPressActionType.asNullable()?.takeIf { it.isNotBlank() },
                longPressActionValue = b.longPressActionValue.asNullable()?.takeIf { it.isNotBlank() },
                doubleTapActionType = b.doubleTapActionType.asNullable()?.takeIf { it.isNotBlank() },
                doubleTapActionValue = b.doubleTapActionValue.asNullable()?.takeIf { it.isNotBlank() },
                toggleStateEnabled = b.toggleStateEnabled,
                toggleLabel = b.toggleLabel.asNullable()?.takeIf { it.isNotBlank() },
                toggleColor = b.toggleColor.asNullable()?.takeIf { it.isNotBlank() },
                toggleIcon = b.toggleIcon.asNullable()?.takeIf { it.isNotBlank() },
                toggleActionValue = b.toggleActionValue.asNullable()?.takeIf { it.isNotBlank() },
                colSpan = b.colSpan.coerceIn(1, 4),
                rowSpan = b.rowSpan.coerceIn(1, 4),
                liveWidget = b.liveWidget.asNullable()?.takeIf { it.isNotBlank() },
                folderAutoReturnSec = b.folderAutoReturnSec.coerceAtLeast(0),
                macroSteps = safeSteps,
                widgetKind = b.widgetKind.asNullable()?.takeIf { it.isNotBlank() } ?: "button",
                dialMin = b.dialMin,
                dialMax = if (b.dialMax > b.dialMin) b.dialMax else b.dialMin + 100,
                dialStep = b.dialStep.coerceAtLeast(1),
                dialValue = b.dialValue,
                dialUnit = b.dialUnit.asNullable() ?: "%",
                dialTarget = b.dialTarget.asNullable().orEmpty(),
                dialPressActionType = b.dialPressActionType.asNullable()?.takeIf { it.isNotBlank() },
                dialPressActionValue = b.dialPressActionValue.asNullable()?.takeIf { it.isNotBlank() },
            )
        }
    }
}
