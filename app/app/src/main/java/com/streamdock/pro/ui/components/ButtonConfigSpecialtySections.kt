package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.data.models.MacroStep
import com.streamdock.pro.data.models.Profile
import com.streamdock.pro.ui.i18n.AppStrings

@Composable
internal fun ButtonConfigUrlCatalogSection(
    selectedUrlGroup: String,
    onUrlGroupChange: (String) -> Unit,
    urlSearchQuery: String,
    onUrlSearchQueryChange: (String) -> Unit,
    actionValue: String,
    presetCols: Int,
    onSelectPreset: (ActionPreset) -> Unit,
) {
    val filteredUrls = remember(selectedUrlGroup, urlSearchQuery) {
        val q = urlSearchQuery.trim()
        urlPresetCatalog.filter { entry ->
            val groupMatch = selectedUrlGroup == "Todos" || entry.group == selectedUrlGroup
            val textMatch = q.isEmpty() ||
                entry.preset.title.contains(q, ignoreCase = true) ||
                entry.preset.subtitle.contains(q, ignoreCase = true) ||
                entry.preset.value.contains(q, ignoreCase = true) ||
                entry.group.contains(q, ignoreCase = true) ||
                entry.keywords.contains(q, ignoreCase = true)
            groupMatch && textMatch
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "PÁGINAS POPULARES",
            color = Color(0xFF9499B0),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "${filteredUrls.size} / ${urlPresetCatalog.size}",
            color = Color(0xFF60A5FA),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
    StyledInput(
        value = urlSearchQuery,
        onValueChange = onUrlSearchQueryChange,
        label = "Buscar página web",
        placeholder = "Ej: youtube, netflix, steam, amazon, ia...",
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        urlPresetGroups.forEach { group ->
            val isGroupSelected = selectedUrlGroup == group
            val groupCount = remember(group) {
                if (group == "Todos") urlPresetCatalog.size
                else urlPresetCatalog.count { it.group == group }
            }
            Surface(
                color = if (isGroupSelected) Color(0xFF2563EB) else Color(0xFF161922),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(
                    1.dp,
                    if (isGroupSelected) Color(0xFF60A5FA) else Color(0xFF282D3E),
                ),
                modifier = Modifier.clickable { onUrlGroupChange(group) },
            ) {
                Text(
                    text = "$group ($groupCount)",
                    color = if (isGroupSelected) Color.White else Color(0xFFCDD6F4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))

    val chunkedUrls = remember(filteredUrls, presetCols) {
        filteredUrls.chunked(presetCols)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chunkedUrls.forEach { rowEntries ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowEntries.forEach { entry ->
                    val preset = entry.preset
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
                            .clickable { onSelectPreset(preset) },
                    ) {
                        PresetCardContent(
                            iconKey = preset.defaultIcon,
                            accentHex = entry.badgeColor,
                            title = preset.title,
                            subtitle = preset.subtitle,
                            isSelected = isActionSelected,
                        )
                    }
                }
                repeat(presetCols - rowEntries.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun ButtonConfigWindowsHotkeySection(
    selectedHotkeyGroup: String,
    onHotkeyGroupChange: (String) -> Unit,
    hotkeySearchQuery: String,
    onHotkeySearchQueryChange: (String) -> Unit,
    actionValue: String,
    presetCols: Int,
    onSelectPreset: (ActionPreset) -> Unit,
) {
    Text(
        text = "CATÁLOGO COMPLETO DE ATAJOS DE WINDOWS",
        color = Color(0xFF9499B0),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    StyledInput(
        value = hotkeySearchQuery,
        onValueChange = onHotkeySearchQueryChange,
        label = "Buscar atajo de Windows",
        placeholder = "Ej: captura, escritorio, copiar, pestaña, win+...",
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        windowsHotkeyGroups.forEach { group ->
            val isGroupSelected = selectedHotkeyGroup == group
            Surface(
                color = if (isGroupSelected) Color(0xFF2563EB) else Color(0xFF161922),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(
                    1.dp,
                    if (isGroupSelected) Color(0xFF60A5FA) else Color(0xFF282D3E),
                ),
                modifier = Modifier.clickable { onHotkeyGroupChange(group) },
            ) {
                Text(
                    text = group,
                    color = if (isGroupSelected) Color.White else Color(0xFFCDD6F4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))

    val filteredHotkeys = remember(selectedHotkeyGroup, hotkeySearchQuery) {
        val q = hotkeySearchQuery.trim()
        windowsHotkeyCatalog.filter { entry ->
            val groupMatch = selectedHotkeyGroup == "Todos" || entry.group == selectedHotkeyGroup
            val textMatch = q.isEmpty() ||
                entry.preset.title.contains(q, ignoreCase = true) ||
                entry.preset.subtitle.contains(q, ignoreCase = true) ||
                entry.preset.value.contains(q, ignoreCase = true) ||
                entry.group.contains(q, ignoreCase = true)
            groupMatch && textMatch
        }
    }
    val chunkedHotkeys = remember(filteredHotkeys, presetCols) {
        filteredHotkeys.chunked(presetCols)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chunkedHotkeys.forEach { rowEntries ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowEntries.forEach { entry ->
                    val preset = entry.preset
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
                            .clickable { onSelectPreset(preset) },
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
                repeat(presetCols - rowEntries.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun ButtonConfigNavigateSection(
    selectedType: String,
    actionValue: String,
    availableProfiles: List<Profile>,
    presetCols: Int,
    onSelectPanel: (ActionPreset) -> Unit,
    onSelectProfile: (Profile) -> Unit,
    s: AppStrings,
) {
    Text(
        text = s.dlgAppPanels,
        color = Color(0xFF9499B0),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    val chunkedPanels = remember(presetCols) { appPanelPresets.chunked(2) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chunkedPanels.forEach { rowPanels ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowPanels.forEach { preset ->
                    val isSelected = selectedType == "NAVIGATE" &&
                        actionValue.equals(preset.value, ignoreCase = true)
                    Surface(
                        color = if (isSelected) Color(0xFF28255A) else Color(0xFF151822),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectPanel(preset) },
                    ) {
                        PresetCardContent(
                            iconKey = preset.defaultIcon,
                            accentHex = preset.defaultColor,
                            title = preset.title,
                            subtitle = preset.subtitle,
                            isSelected = isSelected,
                        )
                    }
                }
                repeat(2 - rowPanels.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
    if (availableProfiles.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = s.dlgTargetPage,
            color = Color(0xFF9499B0),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        val chunkedProfiles = remember(availableProfiles, presetCols) {
            availableProfiles.chunked(presetCols)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chunkedProfiles.forEach { rowProfiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowProfiles.forEach { profile ->
                        val isSelected = actionValue == profile.id || actionValue.equals(profile.name, ignoreCase = true)
                        Surface(
                            color = if (isSelected) Color(0xFF28255A) else Color(0xFF151822),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFF818CF8) else Color(0xFF282D3E),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectProfile(profile) },
                        ) {
                            PresetCardContent(
                                iconKey = "page",
                                accentHex = "#818CF8",
                                title = profile.name,
                                subtitle = s.dlgGoToPage,
                                isSelected = isSelected,
                            )
                        }
                    }
                    repeat(presetCols - rowProfiles.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ButtonConfigMultiActionSection(
    macroSteps: List<MacroStep>,
    newStepType: String,
    onNewStepTypeChange: (String) -> Unit,
    newStepValue: String,
    onNewStepValueChange: (String) -> Unit,
    newStepDelayText: String,
    onNewStepDelayTextChange: (String) -> Unit,
    onApplyTemplate: (title: String, color: String, steps: List<MacroStep>) -> Unit,
    onAddStep: (MacroStep) -> Unit,
    onRemoveStepAt: (Int) -> Unit,
    s: AppStrings,
) {
    Text(
        text = s.dlgMacroTemplates,
        color = Color(0xFF9499B0),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            Triple(
                "🎬 Stream",
                "#FE2C55",
                listOf(
                    MacroStep("OBS_SCENE_SWITCH", "Escena Principal", 200L),
                    MacroStep("MEDIA_CONTROL", "SPOTIFY_MUTE", 150L),
                    MacroStep("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", 150L),
                ),
            ),
            Triple(
                "🔇 BRB",
                "#E67E22",
                listOf(
                    MacroStep("MEDIA_CONTROL", "VOLUME_MUTE", 120L),
                    MacroStep("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC", 120L),
                ),
            ),
            Triple(
                "🎵 Spotify ON",
                "#1DB954",
                listOf(
                    MacroStep("MEDIA_CONTROL", "SPOTIFY_OPEN", 600L),
                    MacroStep("MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE", 150L),
                ),
            ),
        ).forEach { (tplTitle, tplColor, tplSteps) ->
            Surface(
                color = Color(0xFF151822),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF282D3E)),
                modifier = Modifier
                    .weight(1f)
                    .clickable { onApplyTemplate(tplTitle, tplColor, tplSteps) },
            ) {
                Text(
                    text = tplTitle,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        listOf(
            "MEDIA_CONTROL" to "Audio",
            "KEYBOARD_HOTKEY" to "Atajo",
            "OBS_SCENE_SWITCH" to "OBS",
            "TIKTOK_LIVE_STUDIO" to "TikTok",
            "VOICEMEETER" to "Voicemeeter",
            "LAUNCH_APP" to "App",
        ).forEach { (stepCode, stepLabel) ->
            val active = newStepType == stepCode
            Surface(
                color = if (active) Color(0xFF2E2252) else Color(0xFF151822),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (active) Color(0xFFA855F7) else Color(0xFF282D3E)),
                modifier = Modifier.clickable { onNewStepTypeChange(stepCode) },
            ) {
                Text(
                    text = stepLabel,
                    color = if (active) Color.White else Color(0xFF9499B0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
        Box(modifier = Modifier.weight(1.4f)) {
            StyledInput(
                value = newStepValue,
                onValueChange = onNewStepValueChange,
                placeholder = "Comando (ej. PLAY_PAUSE, TOGGLE_MIC)",
                label = "COMANDO DEL PASO",
            )
        }
        Box(modifier = Modifier.weight(0.6f)) {
            StyledInput(
                value = newStepDelayText,
                onValueChange = { onNewStepDelayTextChange(it.filter(Char::isDigit)) },
                placeholder = "200",
                label = "ESPERA MS",
            )
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Button(
        onClick = {
            val cleanVal = newStepValue.trim()
            if (cleanVal.isNotEmpty()) {
                onAddStep(
                    MacroStep(
                        actionType = newStepType,
                        actionValue = cleanVal,
                        delayMs = newStepDelayText.toLongOrNull()?.coerceIn(0L, 60_000L) ?: 150L,
                    ),
                )
            }
        },
        modifier = Modifier.fillMaxWidth().height(36.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5B21B6)),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(s.dlgAddMacroStep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }

    if (macroSteps.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            macroSteps.forEachIndexed { idx, step ->
                Surface(
                    color = Color(0xFF151822),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFF282D3E)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${step.actionValue}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${step.actionType} • espera ${step.delayMs}ms",
                                color = Color(0xFF9499B0),
                                fontSize = 9.5.sp,
                            )
                        }
                        IconButton(
                            onClick = { onRemoveStepAt(idx) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Quitar paso",
                                tint = Color(0xFFFF453A),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
