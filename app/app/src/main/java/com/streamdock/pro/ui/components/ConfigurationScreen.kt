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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.core.AppConfig
import com.streamdock.pro.data.local.ConnectionSettingsManager
import com.streamdock.pro.network.discovery.DiscoveryManager
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.AppLanguage
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.AppThemeMode
import com.streamdock.pro.ui.theme.AppUiStyle
import com.streamdock.pro.ui.theme.LocalStreamDockColors

@Composable
fun ConfigurationScreen(
    currentMode: String,
    connectionState: WebSocketClient.ConnectionState = WebSocketClient.ConnectionState.DISCONNECTED,
    onModeSelected: (String) -> Unit,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    discoveredServers: List<DiscoveryManager.DiscoveredServer>,
    onServerSelected: (String, Int) -> Unit,
    onUsbSelected: () -> Unit,
    pairingPin: String = "",
    onPairingPinChanged: (String) -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.AUTO,
    onAppLanguageChanged: (AppLanguage) -> Unit = {},
    uiStyle: AppUiStyle = AppUiStyle.MAC_STUDIO,
    onUiStyleChanged: (AppUiStyle) -> Unit = {},
    themeMode: AppThemeMode = AppThemeMode.DARK,
    onThemeModeChanged: (AppThemeMode) -> Unit = {},
) {
    var ip by remember { mutableStateOf("") }
    var pinInput by remember(pairingPin) { mutableStateOf(pairingPin) }
    val clipboardManager = LocalClipboardManager.current
    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED
    val isAuthRequired = connectionState == WebSocketClient.ConnectionState.AUTH_REQUIRED
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(c.deckWellBg),
    ) {
        val isWide = this.maxWidth >= 560.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live Connection Status Banner
            val bannerBg = when {
                isConnected -> if (c.isDark) Color(0xFF0E231A) else Color(0xFFE9FBF1)
                isAuthRequired -> if (c.isDark) Color(0xFF2B1418) else Color(0xFFFFEEF0)
                else -> c.cardBg
            }
            val bannerBorder = when {
                isConnected -> c.accentGreen.copy(alpha = 0.6f)
                isAuthRequired -> c.accentRed.copy(alpha = 0.7f)
                else -> c.subtleBorder
            }
            Surface(
                color = bannerBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, bannerBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isConnected -> c.accentGreen
                                    isAuthRequired -> c.accentRed
                                    else -> c.accentAmber
                                },
                            ),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = when {
                                isConnected -> s.statusOnline
                                isAuthRequired -> s.statusPinRequired
                                else -> s.statusOffline
                            },
                            color = when {
                                isConnected -> c.accentGreen
                                isAuthRequired -> c.accentRed
                                else -> c.textPrimary
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = when {
                                isConnected -> "$currentMode • ${s.cfgWifiDesc}"
                                isAuthRequired -> s.cfgPinDesc
                                else -> "${s.cfgWifiTitle} / ${s.cfgUsbTitle}"
                            },
                            color = c.textSecondary,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            // Appearance & Theme Selector (Option 1 macOS Studio vs Option 5 Graphite Zen + Dark/Light/Auto)
            AppearanceSelectorCard(
                uiStyle = uiStyle,
                onUiStyleChanged = onUiStyleChanged,
                themeMode = themeMode,
                onThemeModeChanged = onThemeModeChanged,
            )

            // Language Selector Card (Auto + 5 languages, live instant switch)
            LanguageSelectorCard(
                selectedLanguage = appLanguage,
                onLanguageSelected = onAppLanguageChanged,
            )

            if (isWide) {
                // Adaptive 2-Column Layout for Landscape & Tablets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ConnectionModeSelectorCard(
                            currentMode = currentMode,
                            onModeSelected = onModeSelected,
                        )
                        AutoDiscoveryCard(
                            currentMode = currentMode,
                            isScanning = isScanning,
                            onRefreshScan = onRefreshScan,
                            discoveredServers = discoveredServers,
                            onServerSelected = onServerSelected,
                            onUsbSelected = onUsbSelected,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ManualIpConnectionCard(
                            ip = ip,
                            onIpChange = { ip = it },
                            onPasteIp = {
                                val clip = clipboardManager.getText()?.text?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    ip = clip
                                }
                            },
                            onConnectIp = { rawIp ->
                                onPairingPinChanged(pinInput)
                                val parts = rawIp.trim().split(":", limit = 2)
                                val host = parts[0].trim()
                                val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: AppConfig.SERVER_PORT
                                if (host.isNotBlank()) {
                                    onServerSelected(host, port)
                                }
                            },
                            pinInput = pinInput,
                            onPinInputChange = { pinInput = it },
                            onSavePin = { onPairingPinChanged(pinInput) },
                            isAuthRequired = isAuthRequired,
                        )
                    }
                }
            } else {
                // Portrait Single Column Layout
                ConnectionModeSelectorCard(
                    currentMode = currentMode,
                    onModeSelected = onModeSelected,
                )
                AutoDiscoveryCard(
                    currentMode = currentMode,
                    isScanning = isScanning,
                    onRefreshScan = onRefreshScan,
                    discoveredServers = discoveredServers,
                    onServerSelected = onServerSelected,
                    onUsbSelected = onUsbSelected,
                )
                ManualIpConnectionCard(
                    ip = ip,
                    onIpChange = { ip = it },
                    onPasteIp = {
                        val clip = clipboardManager.getText()?.text?.trim().orEmpty()
                        if (clip.isNotBlank()) {
                            ip = clip
                        }
                    },
                    onConnectIp = { rawIp ->
                        onPairingPinChanged(pinInput)
                        val parts = rawIp.trim().split(":", limit = 2)
                        val host = parts[0].trim()
                        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: AppConfig.SERVER_PORT
                        if (host.isNotBlank()) {
                            onServerSelected(host, port)
                        }
                    },
                    pinInput = pinInput,
                    onPinInputChange = { pinInput = it },
                    onSavePin = { onPairingPinChanged(pinInput) },
                    isAuthRequired = isAuthRequired,
                )
            }
        }
    }
}

@Composable
private fun AppearanceSelectorCard(
    uiStyle: AppUiStyle,
    onUiStyleChanged: (AppUiStyle) -> Unit,
    themeMode: AppThemeMode,
    onThemeModeChanged: (AppThemeMode) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current

    Surface(
        color = c.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = s.cfgThemeSection,
                        color = c.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = s.cfgUiStyleLabel,
                        color = c.textSecondary,
                        fontSize = 10.5.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2 Visual Style Cards: Option 1 (macOS Studio) vs Option 5 (Graphite Zen)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                UiStylePreviewOptionCard(
                    title = s.cfgStyleMacName,
                    subtitle = s.cfgStyleMacDesc,
                    isSelected = uiStyle == AppUiStyle.MAC_STUDIO,
                    isZenSchematic = false,
                    onClick = { onUiStyleChanged(AppUiStyle.MAC_STUDIO) },
                    modifier = Modifier.weight(1f),
                )
                UiStylePreviewOptionCard(
                    title = s.cfgStyleZenName,
                    subtitle = s.cfgStyleZenDesc,
                    isSelected = uiStyle == AppUiStyle.GRAPHITE_ZEN,
                    isZenSchematic = true,
                    onClick = { onUiStyleChanged(AppUiStyle.GRAPHITE_ZEN) },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = s.cfgColorModeLabel,
                color = c.textSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))

            // 3-Way Segmented Theme Mode Selector (Dark / Light / Auto)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.controlBg)
                    .border(1.dp, c.subtleBorder, RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ThemeModePill(
                    label = s.cfgThemeDark,
                    icon = Icons.Default.DarkMode,
                    isSelected = themeMode == AppThemeMode.DARK,
                    onClick = { onThemeModeChanged(AppThemeMode.DARK) },
                    modifier = Modifier.weight(1f),
                )
                ThemeModePill(
                    label = s.cfgThemeLight,
                    icon = Icons.Default.LightMode,
                    isSelected = themeMode == AppThemeMode.LIGHT,
                    onClick = { onThemeModeChanged(AppThemeMode.LIGHT) },
                    modifier = Modifier.weight(1f),
                )
                ThemeModePill(
                    label = s.cfgThemeSystem,
                    icon = Icons.Default.BrightnessAuto,
                    isSelected = themeMode == AppThemeMode.SYSTEM,
                    onClick = { onThemeModeChanged(AppThemeMode.SYSTEM) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun UiStylePreviewOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isZenSchematic: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalStreamDockColors.current
    val previewWindowBg = if (c.isDark) {
        if (isZenSchematic) Color(0xFF0A0A0C) else Color(0xFF141416)
    } else {
        if (isZenSchematic) Color(0xFFFBFBFC) else Color(0xFFECEEF1)
    }
    val previewBarBg = if (c.isDark) {
        if (isZenSchematic) Color(0xFF111114) else Color(0xFF202024)
    } else {
        if (isZenSchematic) Color(0xFFFFFFFF) else Color(0xFFE1E3E8)
    }
    val previewTileBg = if (c.isDark) {
        if (isZenSchematic) Color(0xFF161619) else Color(0xFF26262B)
    } else {
        Color(0xFFFFFFFF)
    }
    val previewBorder = if (c.isDark) Color(0xFF34343B) else Color(0xFFD0D4DC)

    Surface(
        color = if (isSelected) c.accentTint else c.controlBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) c.accent else c.subtleBorder,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // Mini UI Schematic Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(previewWindowBg)
                    .border(1.dp, previewBorder, RoundedCornerShape(8.dp)),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Mini Top Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(13.dp)
                            .background(previewBarBg)
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (!isZenSchematic) {
                            // 3 macOS dots
                            Box(Modifier.size(4.dp).clip(CircleShape).background(Color(0xFFFF5F57)))
                            Box(Modifier.size(4.dp).clip(CircleShape).background(Color(0xFFFEBC2E)))
                            Box(Modifier.size(4.dp).clip(CircleShape).background(Color(0xFF28C840)))
                        } else {
                            // Zen inline pills
                            Box(Modifier.width(14.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.accent))
                            Box(Modifier.width(10.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(previewBorder))
                            Box(Modifier.width(10.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(previewBorder))
                        }
                    }

                    // Mini Body (Sidebar + Grid for Mac Studio, Full-Bleed Grid for Graphite Zen)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        if (!isZenSchematic) {
                            Column(
                                modifier = Modifier
                                    .width(18.dp)
                                    .fillMaxHeight()
                                    .background(previewBarBg)
                                    .padding(3.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(c.accent))
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(previewBorder))
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(previewBorder))
                            }
                        }
                        // Mini 2x4 Deck Grid
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            repeat(2) { rowIdx ->
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    repeat(if (isZenSchematic) 4 else 3) { colIdx ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(
                                                    if (rowIdx == 0 && colIdx == 0) {
                                                        c.accent.copy(alpha = 0.85f)
                                                    } else {
                                                        previewTileBg
                                                    },
                                                )
                                                .border(0.5.dp, previewBorder, RoundedCornerShape(3.dp)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    color = if (isSelected) c.accent else c.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = c.textTertiary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ThemeModePill(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalStreamDockColors.current
    Surface(
        color = if (isSelected) c.accent else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) Color.White else c.textSecondary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = if (isSelected) Color.White else c.textSecondary,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LanguageSelectorCard(
    selectedLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    Surface(
        color = c.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = s.cfgLanguageSection,
                        color = c.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = s.cfgLanguageHint,
                        color = c.textSecondary,
                        fontSize = 10.5.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = lang == selectedLanguage
                    val label = if (lang == AppLanguage.AUTO) s.cfgLanguageAuto else lang.nativeName
                    Surface(
                        color = if (isSelected) c.accentTint else c.controlBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) c.accent else c.subtleBorder,
                        ),
                        modifier = Modifier.clickable { onLanguageSelected(lang) },
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) c.accent else c.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionModeSelectorCard(
    currentMode: String,
    onModeSelected: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    Surface(
        color = c.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ConnectionTypeItem(
                title = s.cfgWifiTitle,
                icon = Icons.Default.Wifi,
                isSelected = currentMode == ConnectionSettingsManager.MODE_WIFI,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ConnectionSettingsManager.MODE_WIFI) },
            )
            ConnectionTypeItem(
                title = s.cfgUsbTitle,
                icon = Icons.Default.Usb,
                isSelected = currentMode == ConnectionSettingsManager.MODE_USB,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ConnectionSettingsManager.MODE_USB) },
            )
        }
    }
}

@Composable
private fun AutoDiscoveryCard(
    currentMode: String,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    discoveredServers: List<DiscoveryManager.DiscoveredServer>,
    onServerSelected: (String, Int) -> Unit,
    onUsbSelected: () -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    Surface(
        color = c.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (currentMode == ConnectionSettingsManager.MODE_USB) s.cfgUsbTitle.uppercase() else s.cfgServersSection.uppercase(),
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )

                if (currentMode == ConnectionSettingsManager.MODE_WIFI) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = c.accent,
                        )
                    } else {
                        IconButton(onClick = onRefreshScan, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Search, contentDescription = s.refresh, tint = c.accent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (currentMode == ConnectionSettingsManager.MODE_USB) {
                Text(
                    text = s.cfgUsbDesc,
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(modifier = Modifier.height(14.dp))
                PrimaryActionButton(
                    text = "${s.cfgConnect.uppercase()} (${s.cfgUsbTitle})",
                    onClick = onUsbSelected,
                    containerColor = c.accent,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (discoveredServers.isEmpty() && !isScanning) {
                        item {
                            Text(
                                text = s.cfgNoServers,
                                color = c.textTertiary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    items(
                        items = discoveredServers,
                        key = { "${it.host}:${it.port}" },
                    ) { server ->
                        ServerItem(
                            name = server.name,
                            host = server.host,
                            port = server.port,
                            onClick = { onServerSelected(server.host, server.port) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualIpConnectionCard(
    ip: String,
    onIpChange: (String) -> Unit,
    onPasteIp: () -> Unit,
    onConnectIp: (String) -> Unit,
    pinInput: String,
    onPinInputChange: (String) -> Unit,
    onSavePin: () -> Unit,
    isAuthRequired: Boolean,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    Surface(
        color = c.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (isAuthRequired) c.accentRed.copy(alpha = 0.6f) else c.subtleBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s.cfgManualIpSection.uppercase(),
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )

                Button(
                    onClick = onPasteIp,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accentTint),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "IP",
                        color = c.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            StyledInput(
                value = ip,
                onValueChange = onIpChange,
                label = "IP (:Port)",
                placeholder = "192.168.1.15:8081",
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(10.dp))

            StyledInput(
                value = pinInput,
                onValueChange = onPinInputChange,
                label = s.cfgPinSection,
                placeholder = s.cfgPinPlaceholder,
                modifier = Modifier.fillMaxWidth(),
            )

            if (isAuthRequired) {
                Spacer(modifier = Modifier.height(8.dp))
                PrimaryActionButton(
                    text = s.save.uppercase(),
                    onClick = onSavePin,
                    containerColor = c.accentRed,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            PrimaryActionButton(
                text = s.cfgConnect.uppercase(),
                onClick = { onConnectIp(ip) },
                containerColor = c.accent,
            )
        }
    }
}

@Composable
fun ServerItem(name: String, host: String, port: Int, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    Surface(
        color = c.controlBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, c.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Computer, contentDescription = null, tint = c.accent)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = name, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(text = "$host:$port", color = c.textSecondary, fontSize = 12.sp)
            }
            Text(
                text = "${s.cfgConnect.uppercase()} →",
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun ConnectionTypeItem(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = LocalStreamDockColors.current
    Box(
        modifier = modifier
            .height(64.dp)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) c.accent else c.subtleBorder,
                shape = RoundedCornerShape(12.dp),
            )
            .background(
                color = if (isSelected) c.accentTint else c.controlBg,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) c.accent else c.textSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = if (isSelected) c.accent else c.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
