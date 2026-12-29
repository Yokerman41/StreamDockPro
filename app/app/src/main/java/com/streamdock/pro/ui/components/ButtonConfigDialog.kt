package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.toColorInt
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.ui.i18n.LocalAppStrings

@Composable
fun ButtonConfigDialog(
    button: ButtonModel,
    availableProfiles: List<Profile> = emptyList(),
    obsScenes: List<String> = emptyList(),
    tiktokState: TikTokLiveStudioState? = null,
    onFetchObsScenes: () -> Unit = {},
    onFetchTikTokState: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (ButtonModel) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var label by remember(button) { mutableStateOf(button.label) }
    var selectedIcon by remember(button) { mutableStateOf(button.iconName) }
    var selectedColor by remember(button) { mutableStateOf(button.backgroundColor ?: "#1A1B26") }
    var selectedType by remember(button) { mutableStateOf(button.actionType) }
    var actionValue by remember(button) { mutableStateOf(button.actionValue) }
    var requireConfirmation by remember(button) { mutableStateOf(button.requireConfirmation) }
    var isPushToTalk by remember(button) { mutableStateOf(button.isPushToTalk) }
    var longPressType by remember(button) { mutableStateOf(button.longPressActionType.orEmpty()) }
    var longPressValue by remember(button) { mutableStateOf(button.longPressActionValue.orEmpty()) }
    var doubleTapType by remember(button) { mutableStateOf(button.doubleTapActionType.orEmpty()) }
    var doubleTapValue by remember(button) { mutableStateOf(button.doubleTapActionValue.orEmpty()) }
    var toggleStateEnabled by remember(button) { mutableStateOf(button.toggleStateEnabled) }
    var toggleLabel by remember(button) { mutableStateOf(button.toggleLabel.orEmpty()) }
    var toggleColor by remember(button) { mutableStateOf(button.toggleColor.orEmpty()) }
    var colSpan by remember(button) { mutableStateOf(button.colSpan.coerceIn(1, 4)) }
    var rowSpan by remember(button) { mutableStateOf(button.rowSpan.coerceIn(1, 4)) }
    var liveWidget by remember(button) { mutableStateOf(button.liveWidget.orEmpty()) }
    var widgetKind by remember(button) { mutableStateOf(button.widgetKind.ifBlank { "button" }) }
    var dialTarget by remember(button) { mutableStateOf(button.dialTarget.ifBlank { "SCRUB" }) }
    var dialMinText by remember(button) { mutableStateOf(button.dialMin.toString()) }
    var dialMaxText by remember(button) { mutableStateOf(button.dialMax.toString()) }
    var dialStepText by remember(button) { mutableStateOf(button.dialStep.toString()) }
    var dialUnit by remember(button) { mutableStateOf(button.dialUnit) }
    var macroSteps by remember(button) { mutableStateOf(button.macroSteps) }
    var newStepType by remember { mutableStateOf("MEDIA_CONTROL") }
    var newStepValue by remember { mutableStateOf("") }
    var newStepDelayText by remember { mutableStateOf("200") }
    var selectedCategory by remember(button) {
        mutableStateOf(inferInitialCategory(button.actionType, button.actionValue))
    }
    var hotkeySearchQuery by remember { mutableStateOf("") }
    var selectedHotkeyGroup by remember { mutableStateOf("Todos") }
    var urlSearchQuery by remember { mutableStateOf("") }
    var selectedUrlGroup by remember { mutableStateOf("Todos") }
    var obsLiveSubTab by remember(button) {
        mutableStateOf(
            if (button.actionType == "TIKTOK_LIVE_STUDIO" ||
                button.actionValue.equals("PANEL:TIKTOK_LIVE", ignoreCase = true)
            ) {
                "TIKTOK"
            } else {
                "OBS"
            },
        )
    }

    LaunchedEffect(selectedCategory, obsLiveSubTab) {
        if (selectedCategory == "OBS_LIVE") {
            if (obsLiveSubTab == "OBS" && obsScenes.isEmpty()) {
                onFetchObsScenes()
            } else if (obsLiveSubTab == "TIKTOK" && tiktokState == null) {
                onFetchTikTokState()
            }
        }
    }

    val colors = listOf("#1A1B26", "#2196F3", "#1DB954", "#9B59B6", "#E74C3C", "#E67E22", "#4F46E5", "#34495E")
    val s = LocalAppStrings.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0F0F14),
            border = BorderStroke(1.dp, Color(0xFF262B3D)),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f),
        ) {
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints {
                val isWideDialog = this.maxWidth >= 520.dp
                val gridColumnsCount = if (isWideDialog) 4 else 2

                Column(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxHeight(),
                ) {
                    // Encabezado fijo con botón cerrar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${s.dlgConfigureKey}${button.position + 1}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = s.cancel,
                                tint = Color(0xFF9499B0),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Contenido desplazable adaptable
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SectionHeader(text = s.dlgStep1Category)

                        // Cuadrícula adaptable: 4 columnas en Horizontal/Tablet, 2 en Vertical
                        val chunkedCategories = remember(gridColumnsCount) {
                            categoryTabs.chunked(gridColumnsCount)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            chunkedCategories.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { cat ->
                                        val isSelected = selectedCategory == cat.id
                                        Surface(
                                            color = if (isSelected) cat.accentColor.copy(alpha = 0.18f) else Color(0xFF161922),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) cat.accentColor else Color(0xFF282D3E),
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    selectedCategory = cat.id
                                                    if (selectedType == "NONE" || selectedType.isBlank() || cat.id == "OPEN_URL") {
                                                        selectedType = cat.protocolActionType
                                                    }
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                VectorIconBadge(
                                                    iconKey = cat.iconKey,
                                                    accentColor = cat.accentColor,
                                                    size = 20.dp,
                                                    iconSize = 12.dp,
                                                )
                                                Text(
                                                    text = localizedCategoryTitle(cat.id, s),
                                                    color = if (isSelected) Color.White else Color(0xFFCDD6F4),
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Catálogo de Tarjetas de la Categoría Seleccionada (Adaptable 2 o 3 columnas)
                        val presetCols = if (isWideDialog) 3 else 2
                        val categoryPresets = presetsByCategory[selectedCategory]
                        if (!categoryPresets.isNullOrEmpty()) {
                            Text(
                                text = s.dlgSelectFunction,
                                color = Color(0xFF9499B0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            val chunkedPresets = remember(selectedCategory, presetCols) {
                                categoryPresets.chunked(presetCols)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunkedPresets.forEach { rowPresets ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowPresets.forEach { preset ->
                                            val isActionSelected = actionValue.equals(preset.value, ignoreCase = true)
                                            Surface(
                                                color = if (isActionSelected) Color(0xFF202A44) else Color(0xFF151822),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    width = if (isActionSelected) 1.5.dp else 1.dp,
                                                    color = if (isActionSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedType = preset.protocolActionType
                                                        actionValue = preset.value
                                                        label = preset.title
                                                        selectedIcon = preset.defaultIcon
                                                        selectedColor = preset.defaultColor
                                                        requireConfirmation = ButtonModel.isDestructiveAction(
                                                            preset.protocolActionType,
                                                            preset.value,
                                                        )
                                                    },
                                            ) {
                                                PresetCardContent(
                                                    iconKey = preset.defaultIcon,
                                                    accentHex = preset.defaultColor,
                                                    title = preset.title,
                                                    subtitle = preset.subtitle,
                                                    isSelected = isActionSelected,
                                                )
                                            }
                                        }
                                        repeat(presetCols - rowPresets.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedCategory == "OPEN_URL") {
                            ButtonConfigUrlCatalogSection(
                                selectedUrlGroup = selectedUrlGroup,
                                onUrlGroupChange = { selectedUrlGroup = it },
                                urlSearchQuery = urlSearchQuery,
                                onUrlSearchQueryChange = { urlSearchQuery = it },
                                actionValue = actionValue,
                                presetCols = presetCols,
                                onSelectPreset = { preset ->
                                    selectedType = preset.protocolActionType
                                    actionValue = preset.value
                                    label = preset.title
                                    selectedIcon = preset.defaultIcon
                                    selectedColor = preset.defaultColor
                                    requireConfirmation = ButtonModel.isDestructiveAction(
                                        preset.protocolActionType,
                                        preset.value,
                                    )
                                },
                            )
                        }

                        if (selectedCategory == "KEYBOARD_HOTKEY") {
                            ButtonConfigWindowsHotkeySection(
                                selectedHotkeyGroup = selectedHotkeyGroup,
                                onHotkeyGroupChange = { selectedHotkeyGroup = it },
                                hotkeySearchQuery = hotkeySearchQuery,
                                onHotkeySearchQueryChange = { hotkeySearchQuery = it },
                                actionValue = actionValue,
                                presetCols = presetCols,
                                onSelectPreset = { preset ->
                                    selectedType = preset.protocolActionType
                                    actionValue = preset.value
                                    label = preset.title
                                    selectedIcon = preset.defaultIcon
                                    selectedColor = preset.defaultColor
                                    requireConfirmation = ButtonModel.isDestructiveAction(
                                        preset.protocolActionType,
                                        preset.value,
                                    )
                                },
                            )
                        }

                        if (selectedCategory == "OBS_LIVE") {
                            ButtonConfigObsLiveSection(
                                obsLiveSubTab = obsLiveSubTab,
                                onSubTabChange = { obsLiveSubTab = it },
                                selectedType = selectedType,
                                actionValue = actionValue,
                                presetCols = presetCols,
                                obsScenes = obsScenes,
                                tiktokState = tiktokState,
                                onFetchObsScenes = onFetchObsScenes,
                                onFetchTikTokState = onFetchTikTokState,
                                onApplySelection = { type, value, title, icon, color, confirm ->
                                    selectedType = type
                                    actionValue = value
                                    label = title
                                    selectedIcon = icon
                                    selectedColor = color
                                    requireConfirmation = confirm
                                },
                                s = s,
                            )
                        }

                        if (selectedCategory == "NAVIGATE") {
                            ButtonConfigNavigateSection(
                                selectedType = selectedType,
                                actionValue = actionValue,
                                availableProfiles = availableProfiles,
                                presetCols = presetCols,
                                onSelectPanel = { preset ->
                                    selectedType = "NAVIGATE"
                                    actionValue = preset.value
                                    label = preset.title
                                    selectedIcon = preset.defaultIcon
                                    selectedColor = preset.defaultColor
                                    requireConfirmation = false
                                },
                                onSelectProfile = { profile ->
                                    selectedType = "NAVIGATE"
                                    actionValue = profile.id
                                    label = profile.name
                                    selectedIcon = "page"
                                    selectedColor = "#4F46E5"
                                },
                                s = s,
                            )
                        }

                        if (selectedCategory == "MULTI_ACTION") {
                            ButtonConfigMultiActionSection(
                                macroSteps = macroSteps,
                                newStepType = newStepType,
                                onNewStepTypeChange = { newStepType = it },
                                newStepValue = newStepValue,
                                onNewStepValueChange = { newStepValue = it },
                                newStepDelayText = newStepDelayText,
                                onNewStepDelayTextChange = { newStepDelayText = it },
                                onApplyTemplate = { tplTitle, tplColor, tplSteps ->
                                    selectedType = "MULTI_ACTION"
                                    macroSteps = tplSteps
                                    actionValue = GsonProvider.gson.toJson(tplSteps)
                                    label = tplTitle
                                    selectedIcon = "stream"
                                    selectedColor = tplColor
                                },
                                onAddStep = { step ->
                                    val next = macroSteps + step
                                    macroSteps = next
                                    selectedType = "MULTI_ACTION"
                                    actionValue = GsonProvider.gson.toJson(next)
                                    if (label.isBlank()) {
                                        label = "Multi-Acción"
                                        selectedIcon = "stream"
                                        selectedColor = "#4F46E5"
                                    }
                                    newStepValue = ""
                                },
                                onRemoveStepAt = { idx ->
                                    val updated = macroSteps.filterIndexed { i, _ -> i != idx }
                                    macroSteps = updated
                                    actionValue = GsonProvider.gson.toJson(updated)
                                },
                                s = s,
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        StyledInput(
                            value = actionValue,
                            onValueChange = {
                                actionValue = it
                                if (selectedCategory == "OPEN_URL") {
                                    selectedType = "OPEN_URL"
                                } else if (selectedType == "NONE" || selectedType.isBlank()) {
                                    selectedType = categoryTabs.find { c -> c.id == selectedCategory }?.protocolActionType ?: "LAUNCH_APP"
                                }
                            },
                            label = if (selectedCategory == "OPEN_URL") "Dirección web (URL)" else s.dlgCommandAssigned,
                            placeholder = if (selectedCategory == "OPEN_URL") "https://www.youtube.com" else s.dlgCommandPlaceholder,
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        SectionHeader(text = s.dlgStep2Appearance)

                        StyledInput(
                            value = label,
                            onValueChange = { label = it },
                            label = s.dlgLabelVisible,
                            placeholder = s.dlgLabelPlaceholder,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(text = s.dlgButtonColor, color = Color(0xFF9499B0), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            colors.forEach { hex ->
                                val color = Color(hex.toColorInt())
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = 2.dp,
                                            color = if (selectedColor.equals(hex, ignoreCase = true)) Color.White else Color.Transparent,
                                            shape = CircleShape,
                                        )
                                        .clickable { selectedColor = hex },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(text = s.dlgIcon, color = Color(0xFF9499B0), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(modifier = Modifier.height(100.dp)) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (isWideDialog) 8 else 5),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    IconItem(
                                        name = "none",
                                        isSelected = selectedIcon == "none",
                                        onClick = { selectedIcon = "none" },
                                    )
                                }
                                items(IconMapper.getAllIconNames()) { name ->
                                    IconItem(
                                        name = name,
                                        isSelected = selectedIcon == name,
                                        onClick = { selectedIcon = name },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        SectionHeader(text = s.dlgStep4Security)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (requireConfirmation) Color(0xFFF59E0B).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            requireConfirmation = !requireConfirmation
                                            if (requireConfirmation) isPushToTalk = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.dlgConfirmHold,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = s.dlgConfirmHoldDesc,
                                            color = Color(0xFF9499B0),
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Switch(
                                        checked = requireConfirmation,
                                        onCheckedChange = {
                                            requireConfirmation = it
                                            if (it) isPushToTalk = false
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFFF59E0B),
                                        ),
                                    )
                                }
                            }

                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isPushToTalk) Color(0xFF00E676).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            isPushToTalk = !isPushToTalk
                                            if (isPushToTalk) requireConfirmation = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.dlgPtt,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = s.dlgPttDesc,
                                            color = Color(0xFF9499B0),
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Switch(
                                        checked = isPushToTalk,
                                        onCheckedChange = {
                                            isPushToTalk = it
                                            if (it) requireConfirmation = false
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFF00C853),
                                        ),
                                    )
                                }
                            }

                            Surface(
                                color = Color(0xFF151822),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (longPressValue.isNotBlank()) Color(0xFF38BDF8).copy(alpha = 0.7f) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = s.dlgLongPress,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        listOf(
                                            Triple("Mute PC", "MEDIA_CONTROL", "VOLUME_MUTE"),
                                            Triple("Mic TikTok", "TIKTOK_LIVE_STUDIO", "TOGGLE_MIC"),
                                            Triple("Play/Pause", "MEDIA_CONTROL", "PLAY_PAUSE"),
                                            Triple("Spotify Mute", "MEDIA_CONTROL", "SPOTIFY_MUTE"),
                                            Triple(s.delete, "", ""),
                                        ).forEach { (chipLabel, chipType, chipVal) ->
                                            val isChipSelected = chipVal.isNotEmpty() && longPressValue == chipVal
                                            Surface(
                                                color = if (isChipSelected) Color(0xFF1B334D) else Color(0xFF1C202E),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isChipSelected) Color(0xFF38BDF8) else Color(0xFF2E364F),
                                                ),
                                                modifier = Modifier.clickable {
                                                    longPressType = chipType
                                                    longPressValue = chipVal
                                                },
                                            ) {
                                                Text(
                                                    text = chipLabel,
                                                    color = if (chipVal.isEmpty()) Color(0xFFFF8A80) else Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                    StyledInput(
                                        value = longPressValue,
                                        onValueChange = {
                                            longPressValue = it
                                            if (it.isNotBlank() && longPressType.isBlank()) {
                                                longPressType = "MEDIA_CONTROL"
                                            }
                                        },
                                        placeholder = s.dlgCommandPlaceholder,
                                        label = if (longPressType.isBlank()) "—" else longPressType,
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("⇄ Toggle 2 estados (ON / OFF)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Switch(checked = toggleStateEnabled, onCheckedChange = { toggleStateEnabled = it })
                                    }
                                    if (toggleStateEnabled) {
                                        StyledInput(
                                            value = toggleLabel,
                                            onValueChange = { toggleLabel = it },
                                            placeholder = "Etiqueta cuando está ON (ej. Activo)",
                                            label = "Etiqueta ON",
                                        )
                                        StyledInput(
                                            value = toggleColor,
                                            onValueChange = { toggleColor = it },
                                            placeholder = "Color hex ON (ej. #16A34A)",
                                            label = "Color ON",
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    StyledInput(
                                        value = doubleTapValue,
                                        onValueChange = {
                                            doubleTapValue = it
                                            if (it.isNotBlank() && doubleTapType.isBlank()) {
                                                doubleTapType = selectedType.takeIf { t -> t != "NONE" } ?: "MEDIA_CONTROL"
                                            }
                                        },
                                        placeholder = "Valor opcional para Doble Toque",
                                        label = "Doble Toque (2T)",
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Ancho:", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                                        (1..4).forEach { spanVal ->
                                            Surface(
                                                color = if (colSpan == spanVal) Color(0xFF2563EB) else Color(0xFF1A1B26),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.clickable { colSpan = spanVal },
                                            ) {
                                                Text(
                                                    text = "${spanVal}×",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Alto:", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                                        (1..4).forEach { spanVal ->
                                            Surface(
                                                color = if (rowSpan == spanVal) Color(0xFF2563EB) else Color(0xFF1A1B26),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.clickable { rowSpan = spanVal },
                                            ) {
                                                Text(
                                                    text = "${spanVal}×",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    val isDialActive = widgetKind.equals("dial", ignoreCase = true)
                                    val activeDialPresetKey = remember(dialTarget) { CoherentDialCatalog.parsePresetKey(dialTarget) }
                                    val activeDialPreset = remember(activeDialPresetKey) { CoherentDialCatalog.findPreset(activeDialPresetKey) }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "🎛️ Dial Rotativo",
                                            color = if (isDialActive) Color(0xFF38BDF8) else Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Switch(
                                            checked = isDialActive,
                                            onCheckedChange = { enabled ->
                                                if (enabled) {
                                                    widgetKind = "dial"
                                                    val preset = CoherentDialCatalog.findPreset(
                                                        CoherentDialCatalog.parsePresetKey(dialTarget),
                                                    )
                                                    dialTarget = preset.target
                                                    dialMinText = preset.defaultMin.toString()
                                                    dialMaxText = preset.defaultMax.toString()
                                                    dialStepText = preset.defaultStep.toString()
                                                    dialUnit = preset.defaultUnit
                                                    if (label.isBlank()) label = preset.defaultLabel
                                                    if (selectedIcon.isBlank() || selectedIcon.equals("none", ignoreCase = true)) {
                                                        selectedIcon = preset.defaultIcon
                                                    }
                                                } else {
                                                    widgetKind = "button"
                                                }
                                            },
                                        )
                                    }
                                    Text(
                                        text = if (isDialActive) {
                                            activeDialPreset.hint
                                        } else {
                                            "Actívalo en cualquier botón para elegir entre Edición, Navegación o Diseño."
                                        },
                                        color = if (isDialActive) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                    )
                                    if (isDialActive) {
                                        DialDropdownField(
                                            label = "Acción del Dial (giro ↺ / ↻)",
                                            selectedKey = activeDialPresetKey,
                                            options = CoherentDialCatalog.dropdownOptions,
                                            onSelect = { newKey ->
                                                val preset = CoherentDialCatalog.findPreset(newKey)
                                                val isDefaultOrBlankLabel = label.isBlank() ||
                                                    CoherentDialCatalog.presets.any { it.defaultLabel.equals(label.trim(), ignoreCase = true) }
                                                dialTarget = preset.target
                                                dialMinText = preset.defaultMin.toString()
                                                dialMaxText = preset.defaultMax.toString()
                                                dialStepText = preset.defaultStep.toString()
                                                dialUnit = preset.defaultUnit
                                                if (isDefaultOrBlankLabel) label = preset.defaultLabel
                                                if (selectedIcon.isBlank() || selectedIcon.equals("none", ignoreCase = true)) {
                                                    selectedIcon = preset.defaultIcon
                                                }
                                            },
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialMinText,
                                                    onValueChange = { dialMinText = it },
                                                    placeholder = "-100",
                                                    label = "Mín",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialMaxText,
                                                    onValueChange = { dialMaxText = it },
                                                    placeholder = "100",
                                                    label = "Máx",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialStepText,
                                                    onValueChange = { dialStepText = it },
                                                    placeholder = "1",
                                                    label = "Paso",
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                StyledInput(
                                                    value = dialUnit,
                                                    onValueChange = { dialUnit = it },
                                                    placeholder = "%",
                                                    label = "Unidad",
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // Barra inferior fija compacta en una sola fila (ideal para Vertical y Horizontal)
                    HorizontalDivider(color = Color(0xFF262B3D), thickness = 1.dp)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1E2231),
                                contentColor = Color(0xFFCDD6F4),
                            ),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = s.cancel.uppercase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }

                        if (onDelete != null) {
                            Button(
                                onClick = onDelete,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(42.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = s.delete,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = s.delete.uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val normalizedValue = if (selectedType == "OPEN_URL") {
                                    val trimmed = actionValue.trim()
                                    if (trimmed.isNotEmpty() &&
                                        !trimmed.contains('|') &&
                                        !trimmed.startsWith("http://", ignoreCase = true) &&
                                        !trimmed.startsWith("https://", ignoreCase = true)
                                    ) {
                                        "https://$trimmed"
                                    } else {
                                        trimmed
                                    }
                                } else {
                                    actionValue
                                }
                                val resolvedActionValue = if (selectedType == "MULTI_ACTION" && macroSteps.isNotEmpty()) {
                                    GsonProvider.gson.toJson(macroSteps)
                                } else {
                                    normalizedValue
                                }
                                val inferredWidget = liveWidget.trim().takeIf { it.isNotEmpty() }
                                val parsedMin = dialMinText.trim().toIntOrNull() ?: 0
                                val parsedMax = (dialMaxText.trim().toIntOrNull() ?: 100).let {
                                    if (it > parsedMin) it else parsedMin + 100
                                }
                                val parsedStep = (dialStepText.trim().toIntOrNull() ?: 5).coerceIn(1, 100)
                                val saveAsDial = widgetKind.equals("dial", ignoreCase = true)
                                val normalizedDialTarget = if (saveAsDial) {
                                    CoherentDialCatalog.findPreset(CoherentDialCatalog.parsePresetKey(dialTarget)).target
                                } else {
                                    dialTarget.trim().ifBlank { "SCRUB" }
                                }
                                onSave(
                                    button.copy(
                                        label = label,
                                        iconName = selectedIcon,
                                        backgroundColor = selectedColor,
                                        actionType = selectedType,
                                        actionValue = resolvedActionValue,
                                        requireConfirmation = requireConfirmation,
                                        isPushToTalk = isPushToTalk,
                                        longPressActionType = longPressType.trim().takeIf { it.isNotEmpty() && longPressValue.isNotBlank() },
                                        longPressActionValue = longPressValue.trim().takeIf { it.isNotEmpty() },
                                        doubleTapActionType = doubleTapType.trim().takeIf { it.isNotEmpty() && doubleTapValue.isNotBlank() },
                                        doubleTapActionValue = doubleTapValue.trim().takeIf { it.isNotEmpty() },
                                        toggleStateEnabled = toggleStateEnabled,
                                        toggleLabel = toggleLabel.trim().takeIf { it.isNotEmpty() },
                                        toggleColor = toggleColor.trim().takeIf { it.isNotEmpty() },
                                        colSpan = colSpan,
                                        rowSpan = rowSpan,
                                        liveWidget = inferredWidget,
                                        macroSteps = if (selectedType == "MULTI_ACTION") macroSteps else emptyList(),
                                        widgetKind = if (saveAsDial) "dial" else "button",
                                        dialMin = parsedMin,
                                        dialMax = parsedMax,
                                        dialStep = parsedStep,
                                        dialValue = button.dialValue.coerceIn(parsedMin, parsedMax),
                                        dialUnit = dialUnit,
                                        dialTarget = normalizedDialTarget,
                                        dialPressActionType = if (saveAsDial) null else button.dialPressActionType,
                                        dialPressActionValue = if (saveAsDial) null else button.dialPressActionValue,
                                    ),
                                )
                            },
                            modifier = Modifier
                                .weight(1.2f)
                                .height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2563EB),
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = s.save.uppercase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
