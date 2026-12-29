package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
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
import com.streamdock.pro.data.models.Button as ButtonModel
import com.streamdock.pro.network.dto.TikTokLiveStudioState
import com.streamdock.pro.ui.i18n.AppStrings

@Composable
internal fun ButtonConfigObsLiveSection(
    obsLiveSubTab: String,
    onSubTabChange: (String) -> Unit,
    selectedType: String,
    actionValue: String,
    presetCols: Int,
    obsScenes: List<String>,
    tiktokState: TikTokLiveStudioState?,
    onFetchObsScenes: () -> Unit,
    onFetchTikTokState: () -> Unit,
    onApplySelection: (
        type: String,
        value: String,
        label: String,
        icon: String,
        color: String,
        requireConfirmation: Boolean,
    ) -> Unit,
    s: AppStrings,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            Triple("OBS", "OBS Studio", Color(0xFF38BDF8)),
            Triple("TIKTOK", "TikTok LIVE", Color(0xFFFE2C55)),
        ).forEach { (tabId, tabTitle, tabAccent) ->
            val active = obsLiveSubTab == tabId
            val subIconKey = if (tabId == "OBS") "obs" else "tiktok"
            Surface(
                color = if (active) tabAccent.copy(alpha = 0.22f) else Color(0xFF151822),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = if (active) 1.5.dp else 1.dp,
                    color = if (active) tabAccent else Color(0xFF282D3E),
                ),
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSubTabChange(tabId) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    VectorIconBadge(
                        iconKey = subIconKey,
                        accentColor = tabAccent,
                        size = 20.dp,
                        iconSize = 12.dp,
                    )
                    Text(
                        text = tabTitle,
                        color = if (active) Color.White else Color(0xFF9499B0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    val featuredPanel = if (obsLiveSubTab == "OBS") {
        ActionPreset(
            "NAVIGATE",
            "PANEL:OBS_STUDIO",
            s.dlgOpenPanelObs,
            s.dlgOpenPanelObsSub,
            "obs",
            "#4F46E5",
        )
    } else {
        ActionPreset(
            "NAVIGATE",
            "PANEL:TIKTOK_LIVE",
            s.dlgOpenPanelTikTok,
            s.dlgOpenPanelTikTokSub,
            "tiktok",
            "#FE2C55",
        )
    }
    val isFeaturedSelected = selectedType == "NAVIGATE" &&
        actionValue.equals(featuredPanel.value, ignoreCase = true)
    Surface(
        color = if (isFeaturedSelected) Color(0xFF202A44) else Color(0xFF171E30),
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(
            width = if (isFeaturedSelected) 1.6.dp else 1.dp,
            color = if (isFeaturedSelected) Color(0xFF00E676) else Color(0xFF38BDF8).copy(alpha = 0.55f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onApplySelection(
                    featuredPanel.protocolActionType,
                    featuredPanel.value,
                    if (obsLiveSubTab == "OBS") "Panel OBS" else "TikTok LIVE",
                    featuredPanel.defaultIcon,
                    featuredPanel.defaultColor,
                    false,
                )
            },
    ) {
        PresetCardContent(
            iconKey = featuredPanel.defaultIcon,
            accentHex = featuredPanel.defaultColor,
            title = featuredPanel.title,
            subtitle = featuredPanel.subtitle,
            isSelected = isFeaturedSelected,
            horizontalPadding = 12.dp,
            verticalPadding = 8.dp,
        )
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (obsLiveSubTab == "OBS") {
        ObsLiveObsTabContent(
            selectedType = selectedType,
            actionValue = actionValue,
            presetCols = presetCols,
            obsScenes = obsScenes,
            onFetchObsScenes = onFetchObsScenes,
            onApplySelection = onApplySelection,
            s = s,
        )
    } else {
        ObsLiveTikTokTabContent(
            selectedType = selectedType,
            actionValue = actionValue,
            presetCols = presetCols,
            tiktokState = tiktokState,
            onFetchTikTokState = onFetchTikTokState,
            onApplySelection = onApplySelection,
            s = s,
        )
    }
}

@Composable
private fun ObsLiveObsTabContent(
    selectedType: String,
    actionValue: String,
    presetCols: Int,
    obsScenes: List<String>,
    onFetchObsScenes: () -> Unit,
    onApplySelection: (String, String, String, String, String, Boolean) -> Unit,
    s: AppStrings,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = s.dlgObsLiveScenes,
            color = Color(0xFF9499B0),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Surface(
            color = Color(0xFF151822),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFF282D3E)),
            modifier = Modifier.clickable { onFetchObsScenes() },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = s.refresh,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = s.refresh,
                    color = Color(0xFF38BDF8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
    if (obsScenes.isNotEmpty()) {
        val chunkedScenes = remember(obsScenes, presetCols) {
            obsScenes.chunked(presetCols)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chunkedScenes.forEach { rowScenes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowScenes.forEach { sceneCmd ->
                        val isSceneSelected = selectedType == "OBS_SCENE_SWITCH" &&
                            actionValue.equals(sceneCmd, ignoreCase = true)
                        val (displayTitle, displaySub, cardIcon, cardColor) = when {
                            sceneCmd.startsWith("SELIVE_SCENE:") -> {
                                val p = sceneCmd.removePrefix("SELIVE_SCENE:").split("|", limit = 2)
                                listOf(p.getOrElse(1) { sceneCmd }, "${p.getOrElse(0) { "Vertical" }} · SE.Live", "layers", "#8E44AD")
                            }
                            sceneCmd.startsWith("SELIVE_SOURCE_TOGGLE:") -> {
                                val p = sceneCmd.removePrefix("SELIVE_SOURCE_TOGGLE:").split("|", limit = 3)
                                listOf(p.getOrElse(2) { sceneCmd }, "${p.getOrElse(0) { "SE.Live" }} · ${p.getOrElse(1) { "" }}", "eye", "#6C3483")
                            }
                            sceneCmd.startsWith("SELIVE_RECORD:") -> {
                                val c = sceneCmd.removePrefix("SELIVE_RECORD:")
                                listOf("Rec $c", "Grabar $c · SE.Live", "record", "#C0392B")
                            }
                            sceneCmd.startsWith("SELIVE_REPLAY:") -> {
                                val c = sceneCmd.removePrefix("SELIVE_REPLAY:")
                                listOf("Clip $c", "Replay $c · SE.Live", "replay", "#7D3C98")
                            }
                            sceneCmd.startsWith("SELIVE_MULTISTREAM_TOGGLE:") -> {
                                val t = sceneCmd.removePrefix("SELIVE_MULTISTREAM_TOGGLE:")
                                listOf(t, "Multi-Streaming SE.Live", "stream", "#1F618D")
                            }
                            sceneCmd == "SELIVE_MUTE_ALERTS" -> listOf("Mute Alertas", "Alertas SE.Live", "mic_off", "#D35400")
                            sceneCmd == "SELIVE_SKIP_ALERT" -> listOf("Saltar Alerta", "Alertas SE.Live", "next", "#B7950B")
                            sceneCmd == "SELIVE_RELOAD_OVERLAYS" -> listOf("Reload SE", "Overlays SE.Live", "refresh", "#2E86C1")
                            sceneCmd.startsWith("SOURCE_TOGGLE:") -> {
                                val p = sceneCmd.removePrefix("SOURCE_TOGGLE:").split("|", limit = 2)
                                listOf(p.getOrElse(1) { sceneCmd }, "Fuente OBS · ${p.getOrElse(0) { "" }}", "eye", "#16A085")
                            }
                            else -> listOf(sceneCmd, "Cambiar escena OBS", "layers", "#2196F3")
                        }
                        Surface(
                            color = if (isSceneSelected) Color(0xFF202A44) else Color(0xFF151822),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isSceneSelected) 1.5.dp else 1.dp,
                                color = if (isSceneSelected) Color(0xFF00E676) else Color(0xFF282D3E),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onApplySelection(
                                        "OBS_SCENE_SWITCH",
                                        sceneCmd,
                                        displayTitle,
                                        cardIcon,
                                        cardColor,
                                        false,
                                    )
                                },
                        ) {
                            PresetCardContent(
                                iconKey = cardIcon,
                                accentHex = cardColor,
                                title = displayTitle,
                                subtitle = displaySub,
                                isSelected = isSceneSelected,
                            )
                        }
                    }
                    repeat(presetCols - rowScenes.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    } else {
        Text(
            text = "Sin escenas cargadas aún (pulsa Refrescar si OBS está abierto).",
            color = Color(0xFF6E7690),
            fontSize = 10.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }

    val obsPresets = presetsByCategory["OBS_SCENE_SWITCH"].orEmpty()
    Text(
        text = s.dlgObsControls,
        color = Color(0xFF9499B0),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    val chunkedObs = remember(presetCols) { obsPresets.chunked(presetCols) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chunkedObs.forEach { rowPresets ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowPresets.forEach { preset ->
                    val isActionSelected = selectedType == preset.protocolActionType &&
                        actionValue.equals(preset.value, ignoreCase = true)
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
                                onApplySelection(
                                    preset.protocolActionType,
                                    preset.value,
                                    preset.title,
                                    preset.defaultIcon,
                                    preset.defaultColor,
                                    ButtonModel.isDestructiveAction(preset.protocolActionType, preset.value),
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

@Composable
private fun ObsLiveTikTokTabContent(
    selectedType: String,
    actionValue: String,
    presetCols: Int,
    tiktokState: TikTokLiveStudioState?,
    onFetchTikTokState: () -> Unit,
    onApplySelection: (String, String, String, String, String, Boolean) -> Unit,
    s: AppStrings,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = s.dlgTikTokLiveScenes,
            color = Color(0xFF9499B0),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Surface(
            color = Color(0xFF151822),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFF282D3E)),
            modifier = Modifier.clickable { onFetchTikTokState() },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = s.refresh,
                    tint = Color(0xFFFE2C55),
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = s.refresh,
                    color = Color(0xFFFE2C55),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
    val ttScenes = tiktokState?.scenes.orEmpty()
    if (ttScenes.isNotEmpty()) {
        val chunkedTtScenes = remember(ttScenes, presetCols) {
            ttScenes.chunked(presetCols)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chunkedTtScenes.forEach { rowScenes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowScenes.forEach { scene ->
                        val cmd = "SCENE:${scene.name}"
                        val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                            actionValue.equals(cmd, ignoreCase = true)
                        Surface(
                            color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onApplySelection(
                                        "TIKTOK_LIVE_STUDIO",
                                        cmd,
                                        scene.name,
                                        "layers",
                                        "#FE2C55",
                                        false,
                                    )
                                },
                        ) {
                            PresetCardContent(
                                iconKey = "layers",
                                accentHex = "#FE2C55",
                                title = scene.name,
                                subtitle = "Escena TikTok LIVE",
                                isSelected = isSel,
                            )
                        }
                    }
                    repeat(presetCols - rowScenes.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        val activeSceneObj = ttScenes.firstOrNull {
            it.name.equals(tiktokState?.activeScene, ignoreCase = true)
        } ?: ttScenes.firstOrNull()
        val ttSources = activeSceneObj?.sources.orEmpty()
        if (activeSceneObj != null && ttSources.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Fuentes de '${activeSceneObj.name}':",
                color = Color(0xFF9499B0),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val chunkedSources = remember(ttSources, presetCols) {
                ttSources.chunked(presetCols)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chunkedSources.forEach { rowSources ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowSources.forEach { src ->
                            val cmd = "SOURCE_TOGGLE:${activeSceneObj.name}|${src.value}|${src.label}"
                            val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                                actionValue.equals(cmd, ignoreCase = true)
                            Surface(
                                color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        onApplySelection(
                                            "TIKTOK_LIVE_STUDIO",
                                            cmd,
                                            src.label.ifBlank { src.value },
                                            "eye",
                                            "#E74C3C",
                                            false,
                                        )
                                    },
                            ) {
                                PresetCardContent(
                                    iconKey = "eye",
                                    accentHex = "#E74C3C",
                                    title = src.label.ifBlank { src.value },
                                    subtitle = "Mostrar / ocultar fuente",
                                    isSelected = isSel,
                                )
                            }
                        }
                        repeat(presetCols - rowSources.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    } else {
        Text(
            text = "Sin escenas de TikTok LIVE cargadas (pulsa Refrescar si está abierto).",
            color = Color(0xFF6E7690),
            fontSize = 10.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }

    val dynamicTikTokPresets = remember(tiktokState) {
        buildList {
            tiktokState?.micList.orEmpty().forEach { ch ->
                add(
                    ActionPreset(
                        "TIKTOK_LIVE_STUDIO",
                        "MIC_MUTE:${ch.id}|${ch.name}",
                        ch.name.ifBlank { ch.id },
                        "Mute Mic • ${ch.volume}%",
                        "mic_off",
                        "#DC2626",
                    ),
                )
            }
            tiktokState?.audioList.orEmpty().forEach { ch ->
                add(
                    ActionPreset(
                        "TIKTOK_LIVE_STUDIO",
                        "AUDIO_MUTE:${ch.id}|${ch.name}",
                        ch.name.ifBlank { ch.id },
                        "Mute Audio • ${ch.volume}%",
                        "mute",
                        "#EA580C",
                    ),
                )
            }
            tiktokState?.soundEffects.orEmpty().forEach { sfx ->
                add(
                    ActionPreset(
                        "TIKTOK_LIVE_STUDIO",
                        "SOUND_EFFECT:$sfx",
                        sfx,
                        "Soundboard TikTok",
                        "soundboard",
                        "#CA8A04",
                    ),
                )
            }
            tiktokState?.vibes.orEmpty().forEach { v ->
                add(
                    ActionPreset(
                        "TIKTOK_LIVE_STUDIO",
                        "VIBE:${v.id}|${v.name}",
                        v.name.ifBlank { v.id },
                        "Vibe LIVE",
                        "audio_pc",
                        "#7E22CE",
                    ),
                )
            }
            tiktokState?.voteTypes.orEmpty().forEach { vt ->
                add(
                    ActionPreset(
                        "TIKTOK_LIVE_STUDIO",
                        "VOTE:$vt",
                        vt,
                        "Encuesta TikTok",
                        "chart",
                        "#15803D",
                    ),
                )
            }
            val defaultCam = tiktokState?.cameraSources?.firstOrNull { it.isDefault }
                ?: tiktokState?.cameraSources?.firstOrNull()
            if (defaultCam != null) {
                tiktokState?.cameraEffectCategories.orEmpty()
                    .flatMap { cat ->
                        cat.effects.take(12).map { eff ->
                            ActionPreset(
                                "TIKTOK_LIVE_STUDIO",
                                "CAMERA_EFFECT:${defaultCam.value}|${cat.key}|${eff.value}|${eff.label}",
                                eff.label.ifBlank { eff.value },
                                "Cámara • ${cat.name}",
                                "sparkles",
                                "#BE185D",
                            )
                        }
                    }
                    .take(18)
                    .forEach { add(it) }
            }
            val firstFilterDev = tiktokState?.audioFilters?.devices?.firstOrNull()
            if (firstFilterDev != null) {
                tiktokState?.audioFilters?.categories.orEmpty()
                    .flatMap { cat ->
                        cat.presets.take(12).map { p ->
                            ActionPreset(
                                "TIKTOK_LIVE_STUDIO",
                                "AUDIO_FILTER:${firstFilterDev.value}|${cat.filterType}|$p",
                                p,
                                "Filtro • ${cat.filterType}",
                                "sliders",
                                "#0369A1",
                            )
                        }
                    }
                    .take(18)
                    .forEach { add(it) }
            }
        }
    }
    if (dynamicTikTokPresets.isNotEmpty()) {
        Text(
            text = "Audio, Soundboard, Vibes y Efectos detectados:",
            color = Color(0xFF9499B0),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        val chunkedDyn = remember(dynamicTikTokPresets, presetCols) {
            dynamicTikTokPresets.chunked(presetCols)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chunkedDyn.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowItems.forEach { preset ->
                        val isSel = selectedType == "TIKTOK_LIVE_STUDIO" &&
                            actionValue.equals(preset.value, ignoreCase = true)
                        Surface(
                            color = if (isSel) Color(0xFF2E1624) else Color(0xFF151822),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) Color(0xFF00E676) else Color(0xFF282D3E),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onApplySelection(
                                        preset.protocolActionType,
                                        preset.value,
                                        preset.title,
                                        preset.defaultIcon,
                                        preset.defaultColor,
                                        false,
                                    )
                                },
                        ) {
                            PresetCardContent(
                                iconKey = preset.defaultIcon,
                                accentHex = preset.defaultColor,
                                title = preset.title,
                                subtitle = preset.subtitle,
                                isSelected = isSel,
                            )
                        }
                    }
                    repeat(presetCols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    val ttPresets = presetsByCategory["TIKTOK_LIVE_STUDIO"].orEmpty()
    Text(
        text = s.dlgTikTokControls,
        color = Color(0xFF9499B0),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    val chunkedTt = remember(presetCols) { ttPresets.chunked(presetCols) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chunkedTt.forEach { rowPresets ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowPresets.forEach { preset ->
                    val isActionSelected = selectedType == preset.protocolActionType &&
                        actionValue.equals(preset.value, ignoreCase = true)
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
                                onApplySelection(
                                    preset.protocolActionType,
                                    preset.value,
                                    preset.title,
                                    preset.defaultIcon,
                                    preset.defaultColor,
                                    ButtonModel.isDestructiveAction(preset.protocolActionType, preset.value),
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
